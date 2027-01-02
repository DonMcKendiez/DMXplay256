package com.example.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.DownloadMediaType
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadTaskStatus
import com.example.data.local.MovieDatabase
import com.example.data.model.MusicTrack
import com.example.music.LocalMediaScanner
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Persists audio and video download queue state in Room and automatically
 * resumes interrupted (non-user-paused) downloads on app launch and reconnect.
 */
object AutoResumeDownloadManager {
    private const val TAG = "AutoResumeDL"

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val initialized = AtomicBoolean(false)
    private val activeAudioJobs = ConcurrentHashMap<String, Job>()

    private val _audioTasks = MutableStateFlow<List<DownloadTaskEntity>>(emptyList())
    val audioTasks: StateFlow<List<DownloadTaskEntity>> = _audioTasks.asStateFlow()

    private val _offlineMusic = MutableStateFlow<List<MusicTrack>>(emptyList())
    val offlineMusic: StateFlow<List<MusicTrack>> = _offlineMusic.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    @Volatile
    private var videoResumer: ((DownloadTaskEntity) -> Unit)? = null

    fun setVideoResumer(callback: (DownloadTaskEntity) -> Unit) {
        videoResumer = callback
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    private fun currentOwnerUid(): String {
        return try {
            FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
        } catch (_: Exception) {
            "guest"
        }
    }

    private fun isNetworkConnected(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        if (!initialized.compareAndSet(false, true)) return

        val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
        scope.launch {
            dao.observeTasksByType(DownloadMediaType.AUDIO).collect { list ->
                _audioTasks.value = list
            }
        }
        refreshOfflineMusic(appCtx)
        SmartDownloadManager.ensureInitialized(appCtx)

        // Register ConnectivityManager network callback to auto-resume on reconnect
        try {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    Log.i(TAG, "Network available — checking pending downloads to auto-resume")
                    resumePendingDownloads(appCtx, "Network reconnected")
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "Could not register network callback: ${e.message}")
        }

        // Sweep interrupted tasks right on app launch
        resumePendingDownloads(appCtx, "App launch")
    }

    fun refreshOfflineMusic(context: Context) {
        val appCtx = context.applicationContext
        scope.launch {
            _offlineMusic.value = try {
                LocalMediaScanner.listOfflineDmxMusic(appCtx)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun enqueueAudioDownload(
        context: Context,
        track: MusicTrack,
        streamUrl: String
    ): String {
        val appCtx = context.applicationContext
        val taskId = "audio_${track.id.ifBlank { track.title.hashCode().toString() }}"
        val partDir = File(appCtx.cacheDir, "audio_downloads").apply { mkdirs() }
        val safeName = track.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().take(60).ifBlank { "dmx_audio" }
        val partFile = File(partDir, "${safeName}_${taskId.hashCode().toUInt()}.mp3.part")

        scope.launch {
            val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
            val task = DownloadTaskEntity(
                taskId = taskId,
                mediaType = DownloadMediaType.AUDIO,
                title = track.title,
                artist = track.artist,
                album = track.album.ifBlank { "DMXplay Offline" },
                posterUrl = track.artworkUrl,
                streamUrl = streamUrl,
                partFilePath = partFile.absolutePath,
                downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
                status = if (isNetworkConnected(appCtx)) DownloadTaskStatus.QUEUED else DownloadTaskStatus.WAITING_NETWORK,
                userPaused = false,
                ownerUid = currentOwnerUid()
            )
            dao.upsert(task)
            if (isNetworkConnected(appCtx)) {
                launchAudioWorker(appCtx, task)
            } else {
                _statusBanner.value = "Queued offline: ${track.title} will auto-download when connected"
            }
        }
        return taskId
    }

    fun pauseAudioByUser(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        activeAudioJobs.remove(taskId)?.cancel()
        scope.launch {
            MovieDatabase.getDatabase(appCtx).downloadTaskDao().updateStatus(
                taskId = taskId,
                status = DownloadTaskStatus.PAUSED_USER,
                userPaused = true,
                errorMessage = "Paused by user"
            )
        }
    }

    fun resumeAudioByUser(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        scope.launch {
            val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
            val task = dao.getTask(taskId) ?: return@launch
            dao.updateStatus(taskId, DownloadTaskStatus.QUEUED, userPaused = false, errorMessage = "")
            if (isNetworkConnected(appCtx)) {
                launchAudioWorker(appCtx, task.copy(userPaused = false, status = DownloadTaskStatus.QUEUED))
            } else {
                dao.updateStatus(taskId, DownloadTaskStatus.WAITING_NETWORK, userPaused = false, errorMessage = "Waiting for network")
            }
        }
    }

    fun deleteTask(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        activeAudioJobs.remove(taskId)?.cancel()
        scope.launch {
            val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
            val existing = dao.getTask(taskId)
            if (!existing?.partFilePath.isNullOrBlank()) {
                try { File(existing!!.partFilePath).delete() } catch (_: Exception) {}
            }
            dao.deleteById(taskId)
        }
    }

    fun recordVideoTask(
        context: Context,
        taskId: String,
        title: String,
        posterUrl: String,
        streamUrl: String,
        cookies: String,
        subjectId: String,
        isTvShow: Boolean,
        targetQuality: String,
        partFilePath: String
    ) {
        val appCtx = context.applicationContext
        scope.launch {
            MovieDatabase.getDatabase(appCtx).downloadTaskDao().upsert(
                DownloadTaskEntity(
                    taskId = taskId,
                    mediaType = DownloadMediaType.VIDEO,
                    title = title,
                    posterUrl = posterUrl,
                    streamUrl = streamUrl,
                    cookies = cookies,
                    subjectId = subjectId,
                    isTvShow = isTvShow,
                    targetQuality = targetQuality,
                    partFilePath = partFilePath,
                    status = DownloadTaskStatus.RUNNING,
                    userPaused = false,
                    ownerUid = currentOwnerUid()
                )
            )
        }
    }

    fun updateVideoProgress(context: Context, taskId: String, downloadedBytes: Long, totalBytes: Long) {
        val appCtx = context.applicationContext
        scope.launch {
            MovieDatabase.getDatabase(appCtx).downloadTaskDao().updateProgress(
                taskId = taskId,
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                status = DownloadTaskStatus.RUNNING
            )
        }
    }

    fun markVideoPausedByUser(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        scope.launch {
            MovieDatabase.getDatabase(appCtx).downloadTaskDao().updateStatus(
                taskId = taskId,
                status = DownloadTaskStatus.PAUSED_USER,
                userPaused = true,
                errorMessage = "Paused by user"
            )
        }
    }

    fun markVideoCompleted(context: Context, taskId: String, filePath: String, bytes: Long) {
        val appCtx = context.applicationContext
        scope.launch {
            MovieDatabase.getDatabase(appCtx).downloadTaskDao().markCompleted(taskId, filePath, bytes)
        }
    }

    fun markVideoFailed(context: Context, taskId: String, errorMsg: String) {
        val appCtx = context.applicationContext
        val status = if (isNetworkConnected(appCtx)) DownloadTaskStatus.FAILED else DownloadTaskStatus.WAITING_NETWORK
        scope.launch {
            MovieDatabase.getDatabase(appCtx).downloadTaskDao().updateStatus(
                taskId = taskId,
                status = status,
                userPaused = false,
                errorMessage = errorMsg.take(160)
            )
        }
    }

    fun resumePendingDownloads(context: Context, reason: String) {
        val appCtx = context.applicationContext
        if (!isNetworkConnected(appCtx)) return
        scope.launch {
            val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
            val resumable = dao.getResumableTasks()
            if (resumable.isEmpty()) return@launch
            var resumedCount = 0
            for (task in resumable) {
                if (task.userPaused) continue
                if (task.mediaType == DownloadMediaType.AUDIO) {
                    if (!activeAudioJobs.containsKey(task.taskId)) {
                        launchAudioWorker(appCtx, task)
                        resumedCount++
                    }
                } else if (task.mediaType == DownloadMediaType.VIDEO) {
                    val cb = videoResumer
                    if (cb != null) {
                        cb.invoke(task)
                        resumedCount++
                    }
                } else if (task.mediaType == DownloadMediaType.YOUTUBE) {
                    SmartDownloadManager.resumePendingYouTubeDownloads(appCtx)
                }
            }
            if (resumedCount > 0) {
                _statusBanner.value = "Auto-resuming $resumedCount download${if (resumedCount == 1) "" else "s"} ($reason)"
                Log.i(TAG, "Auto-resumed $resumedCount tasks ($reason)")
            }
        }
    }

    private fun launchAudioWorker(appCtx: Context, task: DownloadTaskEntity) {
        val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
        val job = scope.launch {
            try {
                dao.updateStatus(task.taskId, DownloadTaskStatus.RUNNING, userPaused = false, errorMessage = "")
                val partFile = task.partFilePath.takeIf { it.isNotBlank() }?.let { File(it) }
                var res = LocalMediaScanner.downloadAudioToDownloads(
                    context = appCtx,
                    title = task.title,
                    streamUrl = task.streamUrl,
                    artist = task.artist.ifBlank { "DMXplay" },
                    album = task.album.ifBlank { "DMXplay Offline" },
                    partFileOverride = partFile
                ) { downloaded, total ->
                    scope.launch {
                        dao.updateProgress(
                            taskId = task.taskId,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            status = DownloadTaskStatus.RUNNING
                        )
                    }
                }
                // Automatic 5-attempt fallback through the unified YouTube multi-engine resolver
                if (res.isFailure && isNetworkConnected(appCtx)) {
                    val ytCandidate = task.streamUrl.takeIf { it.contains("youtube", true) || it.contains("youtu.be", true) }
                        ?: task.taskId.removePrefix("audio_")
                    if (ytCandidate.isNotBlank()) {
                        for (attempt in 1..SmartDownloadManager.MAX_AUTO_RETRIES) {
                            if (!isNetworkConnected(appCtx)) break
                            dao.updateStatus(
                                task.taskId,
                                DownloadTaskStatus.RUNNING,
                                userPaused = false,
                                errorMessage = "Auto-retrying ($attempt/${SmartDownloadManager.MAX_AUTO_RETRIES})…"
                            )
                            val resolved = com.example.data.network.YouTubeMediaExtractor.resolveMediaStream(
                                context = appCtx,
                                videoOrUrl = ytCandidate,
                                format = com.example.data.network.DownloadFormatKind.M4A_BEST,
                                attemptIndex = attempt - 1
                            )
                            if (resolved is com.example.data.network.MediaResolveResult.Success) {
                                val stream = resolved.stream
                                val onProg: (Long, Long) -> Unit = { downloaded, total ->
                                    scope.launch {
                                        dao.updateProgress(
                                            taskId = task.taskId,
                                            downloadedBytes = downloaded,
                                            totalBytes = total,
                                            status = DownloadTaskStatus.RUNNING
                                        )
                                    }
                                }
                                res = LocalMediaScanner.downloadAudioToDownloads(
                                    context = appCtx,
                                    title = task.title,
                                    streamUrl = stream.directUrl,
                                    artist = task.artist.ifBlank { "DMXplay" },
                                    album = task.album.ifBlank { "DMXplay Offline" },
                                    partFileOverride = partFile,
                                    onProgress = onProg
                                )
                                if (res.isFailure && !stream.fallbackUrl.isNullOrBlank()) {
                                    res = LocalMediaScanner.downloadAudioToDownloads(
                                        context = appCtx,
                                        title = task.title,
                                        streamUrl = stream.fallbackUrl,
                                        artist = task.artist.ifBlank { "DMXplay" },
                                        album = task.album.ifBlank { "DMXplay Offline" },
                                        partFileOverride = partFile,
                                        onProgress = onProg
                                    )
                                }
                                if (res.isSuccess) break
                            }
                            if (attempt < SmartDownloadManager.MAX_AUTO_RETRIES) {
                                kotlinx.coroutines.delay(2_000L * attempt)
                            }
                        }
                    }
                }
                res.onSuccess { savedPath ->
                    val finalBytes = maxOf(task.downloadedBytes, partFile?.length() ?: 0L)
                    dao.markCompleted(task.taskId, savedPath, finalBytes)
                    refreshOfflineMusic(appCtx)
                    _statusBanner.value = "Saved offline: ${task.title} → Music/DMXplay"
                }.onFailure { err ->
                    val nextStatus = if (isNetworkConnected(appCtx)) DownloadTaskStatus.FAILED else DownloadTaskStatus.WAITING_NETWORK
                    dao.updateStatus(
                        taskId = task.taskId,
                        status = nextStatus,
                        userPaused = false,
                        errorMessage = err.message ?: "Download interrupted"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val nextStatus = if (isNetworkConnected(appCtx)) DownloadTaskStatus.FAILED else DownloadTaskStatus.WAITING_NETWORK
                dao.updateStatus(
                    taskId = task.taskId,
                    status = nextStatus,
                    userPaused = false,
                    errorMessage = e.message ?: "Interrupted"
                )
            } finally {
                activeAudioJobs.remove(task.taskId)
            }
        }
        activeAudioJobs[task.taskId] = job
    }
}
