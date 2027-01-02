package com.example.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.util.Log
import com.example.data.local.DownloadMediaType
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadTaskStatus
import com.example.data.local.MovieDatabase
import com.example.data.model.MusicTrack
import com.example.data.network.AppDohDns
import com.example.data.network.DownloadFormatKind
import com.example.data.network.MediaResolveResult
import com.example.data.network.YouTubeMediaExtractor
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class SmartDownloadStatus {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    RETRYING,
    WAITING_NETWORK,
    COMPLETED,
    FAILED
}

enum class TrackCacheState {
    NONE,
    CACHING,
    RETRYING,
    CACHED,
    SAVED_OFFLINE,
    FAILED
}

data class SmartDownloadItem(
    val id: String = UUID.randomUUID().toString(),
    val videoId: String,
    val title: String,
    val subtitle: String,
    val sourceUrl: String,
    val thumbnailUrl: String,
    val format: DownloadFormatKind,
    val status: SmartDownloadStatus = SmartDownloadStatus.QUEUED,
    val progress: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val engineLabel: String = "",
    val outputPath: String = "",
    val errorMessage: String = "",
    val retryAttempt: Int = 0,
    val maxRetries: Int = SmartDownloadManager.MAX_AUTO_RETRIES,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class TrackCacheBadge(
    val state: TrackCacheState,
    val progress: Int = 0,
    val attempt: Int = 0,
    val localPath: String = ""
)

/**
 * Unified, persistent YouTube & YouTube Music download coordinator:
 * - Persists every queued, retrying, waiting, failed, and completed task in Room
 *   so downloads never disappear across tab switches or app restarts.
 * - Uses background multi-engine resolution (Secrets Cobalt/yt-dlp -> DMXplay Edge
 *   Worker -> rotated InnerTube clients -> Piped -> Invidious).
 * - Automatically retries non-network failures up to 5 times while rotating engines.
 * - Pre-caches the next 2 music queue tracks seamlessly in the background.
 */
object SmartDownloadManager {
    private const val TAG = "SmartDownloadMgr"
    private const val MAX_CACHE_FILES = 6
    const val MAX_AUTO_RETRIES = 3
    private val AUTO_RETRY_BACKOFF_MS = longArrayOf(1_000L, 2_500L, 5_000L)
    private val CACHE_RETRY_DELAYS_MS = longArrayOf(4_000L, 10_000L)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val initialized = AtomicBoolean(false)
    private val activeDownloadJobs = ConcurrentHashMap<String, Job>()
    private val activeCacheJobs = ConcurrentHashMap<String, Job>()
    private val explicitlyCancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val failedPermanentlyIds = ConcurrentHashMap.newKeySet<String>()

    private data class TransferOutcome(
        val success: Boolean,
        val detectedExtension: String? = null,
        val errorDetail: String = ""
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .followRedirects(true)
            .build()
    }

    private val _downloads = MutableStateFlow<List<SmartDownloadItem>>(emptyList())
    val downloads: StateFlow<List<SmartDownloadItem>> = _downloads.asStateFlow()

    private val _cacheBadges = MutableStateFlow<Map<String, TrackCacheBadge>>(emptyMap())
    val cacheBadges: StateFlow<Map<String, TrackCacheBadge>> = _cacheBadges.asStateFlow()

    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext
        if (!initialized.compareAndSet(false, true)) return
        scope.launch {
            try {
                val dao = MovieDatabase.getDatabase(appCtx).downloadTaskDao()
                dao.observeTasksByType(DownloadMediaType.YOUTUBE).collect { rows ->
                    val currentMap = _downloads.value.associateBy { it.id }
                    val mapped = rows.map { row -> row.toSmartItem(existing = currentMap[row.taskId]) }
                        .sortedByDescending { it.createdAtMs }
                    _downloads.value = mapped
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not hydrate persisted YT downloads: ${e.message}")
            }
        }
    }

    private fun DownloadTaskEntity.toSmartItem(existing: SmartDownloadItem?): SmartDownloadItem {
        val fmt = DownloadFormatKind.entries.firstOrNull { it.id == targetQuality || it.id == album }
            ?: DownloadFormatKind.MP4_720
        val mappedStatus = when (status) {
            DownloadTaskStatus.QUEUED -> SmartDownloadStatus.QUEUED
            DownloadTaskStatus.RUNNING -> when {
                existing?.status == SmartDownloadStatus.RESOLVING -> SmartDownloadStatus.RESOLVING
                existing?.status == SmartDownloadStatus.RETRYING -> SmartDownloadStatus.RETRYING
                else -> SmartDownloadStatus.DOWNLOADING
            }
            DownloadTaskStatus.WAITING_NETWORK -> SmartDownloadStatus.WAITING_NETWORK
            DownloadTaskStatus.COMPLETED -> SmartDownloadStatus.COMPLETED
            DownloadTaskStatus.FAILED -> SmartDownloadStatus.FAILED
            else -> SmartDownloadStatus.QUEUED
        }
        val pct = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, if (mappedStatus == SmartDownloadStatus.COMPLETED) 100 else 99) else (existing?.progress ?: 0)
        return SmartDownloadItem(
            id = taskId,
            videoId = subjectId,
            title = title,
            subtitle = artist,
            sourceUrl = streamUrl,
            thumbnailUrl = posterUrl,
            format = fmt,
            status = mappedStatus,
            progress = if (mappedStatus == SmartDownloadStatus.COMPLETED) 100 else pct,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            engineLabel = cookies.ifBlank { existing?.engineLabel.orEmpty() },
            outputPath = filePathOrUri,
            errorMessage = errorMessage,
            retryAttempt = existing?.retryAttempt ?: 0,
            createdAtMs = existing?.createdAtMs ?: updatedAt
        )
    }

    private fun SmartDownloadItem.toEntity(partPath: String = ""): DownloadTaskEntity {
        val dbStatus = when (status) {
            SmartDownloadStatus.QUEUED -> DownloadTaskStatus.QUEUED
            SmartDownloadStatus.RESOLVING,
            SmartDownloadStatus.DOWNLOADING,
            SmartDownloadStatus.RETRYING -> DownloadTaskStatus.RUNNING
            SmartDownloadStatus.WAITING_NETWORK -> DownloadTaskStatus.WAITING_NETWORK
            SmartDownloadStatus.COMPLETED -> DownloadTaskStatus.COMPLETED
            SmartDownloadStatus.FAILED -> DownloadTaskStatus.FAILED
        }
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid ?: "guest" }.getOrDefault("guest")
        return DownloadTaskEntity(
            taskId = id,
            mediaType = DownloadMediaType.YOUTUBE,
            title = title,
            artist = subtitle,
            album = format.id,
            posterUrl = thumbnailUrl,
            streamUrl = sourceUrl,
            cookies = engineLabel,
            subjectId = videoId,
            isTvShow = !format.isAudio,
            targetQuality = format.id,
            filePathOrUri = outputPath,
            partFilePath = partPath,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            status = dbStatus,
            userPaused = false,
            errorMessage = errorMessage,
            ownerUid = uid,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, "dmx_audio_cache").apply { mkdirs() }

    fun offlineMusicDir(context: Context): File =
        File(context.applicationContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "DMXplay")
            .apply { mkdirs() }

    fun offlineVideoDir(context: Context): File =
        File(context.applicationContext.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "DMXplay")
            .apply { mkdirs() }

    private fun safeFileName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().take(72).ifBlank { "dmxplay_media" }

    fun getCachedAudioPath(context: Context, trackId: String): String? {
        if (trackId.isBlank()) return null
        val saved = findOfflineAudioFile(context, trackId)
        if (saved != null) return saved.absolutePath
        val mp3 = File(cacheDir(context), "${safeFileName(trackId)}.mp3")
        if (mp3.exists() && mp3.length() > 16_384L) return mp3.absolutePath
        val m4a = File(cacheDir(context), "${safeFileName(trackId)}.m4a")
        if (m4a.exists() && m4a.length() > 16_384L) return m4a.absolutePath
        return null
    }

    fun findOfflineAudioFile(context: Context, trackId: String): File? {
        val cleanId = safeFileName(trackId)
        val dir = offlineMusicDir(context)
        return dir.listFiles()?.firstOrNull { f ->
            f.isFile && f.length() > 16_384L && f.name.contains("[$cleanId]")
        }
    }

    fun isFailedAfterRetries(trackId: String): Boolean = failedPermanentlyIds.contains(trackId)

    /**
     * Proactively caches the next 2 tracks in the queue so playback continues without pauses.
     */
    fun scheduleNextTwoCache(context: Context, queue: List<MusicTrack>, currentIndex: Int) {
        if (queue.isEmpty()) return
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)

        val upcoming = listOf(currentIndex + 1, currentIndex + 2)
            .mapNotNull { idx -> queue.getOrNull(idx) }
            .filter { tr ->
                val url = tr.streamUrl.orEmpty()
                !url.startsWith("file://") && !url.startsWith("content://") && tr.id.isNotBlank()
            }

        upcoming.forEach { track ->
            val existing = getCachedAudioPath(appCtx, track.id)
            if (existing != null) {
                val isOffline = existing.contains(offlineMusicDir(appCtx).absolutePath)
                updateCacheBadge(
                    track.id,
                    TrackCacheBadge(
                        state = if (isOffline) TrackCacheState.SAVED_OFFLINE else TrackCacheState.CACHED,
                        progress = 100,
                        localPath = existing
                    )
                )
                return@forEach
            }
            if (activeCacheJobs[track.id]?.isActive == true) return@forEach

            val job = scope.launch {
                failedPermanentlyIds.remove(track.id)
                var attempt = 0
                while (attempt < CACHE_RETRY_DELAYS_MS.size + 1) {
                    // Always yield bandwidth & sockets to active foreground downloads
                    if (activeDownloadJobs.isNotEmpty()) {
                        delay(3_000L)
                        continue
                    }
                    if (!isNetworkAvailable(appCtx)) {
                        updateCacheBadge(track.id, TrackCacheBadge(TrackCacheState.NONE))
                        return@launch
                    }
                    attempt++
                    updateCacheBadge(
                        track.id,
                        TrackCacheBadge(
                            state = if (attempt == 1) TrackCacheState.CACHING else TrackCacheState.RETRYING,
                            progress = 0,
                            attempt = attempt
                        )
                    )
                    val resolved = YouTubeMediaExtractor.resolveMediaStream(
                        context = appCtx,
                        videoOrUrl = track.id,
                        format = DownloadFormatKind.M4A_BEST,
                        attemptIndex = attempt - 1
                    )
                    if (resolved is MediaResolveResult.Success) {
                        val stream = resolved.stream
                        val ext = stream.extension.ifBlank { "m4a" }
                        val dest = File(cacheDir(appCtx), "${safeFileName(track.id)}.$ext")
                        val tmp = File(cacheDir(appCtx), "${safeFileName(track.id)}.$ext.part")
                        var transfer = downloadFileToDisk(
                            url = stream.directUrl,
                            destFile = tmp,
                            referer = stream.referer,
                            userAgent = stream.userAgent,
                            allowResume = true,
                            onProgress = { pct, _, _ ->
                                updateCacheBadge(
                                    track.id,
                                    TrackCacheBadge(
                                        state = TrackCacheState.CACHING,
                                        progress = pct,
                                        attempt = attempt
                                    )
                                )
                            }
                        )
                        if (!transfer.success && !stream.fallbackUrl.isNullOrBlank()) {
                            transfer = downloadFileToDisk(
                                url = stream.fallbackUrl,
                                destFile = tmp,
                                referer = stream.referer,
                                userAgent = stream.userAgent,
                                allowResume = false,
                                onProgress = { pct, _, _ ->
                                    updateCacheBadge(
                                        track.id,
                                        TrackCacheBadge(
                                            state = TrackCacheState.CACHING,
                                            progress = pct,
                                            attempt = attempt
                                        )
                                    )
                                }
                            )
                        }
                        if (transfer.success && tmp.length() > 16_384L) {
                            val finalExt = transfer.detectedExtension?.takeIf { it.isNotBlank() } ?: ext
                            val finalDest = File(cacheDir(appCtx), "${safeFileName(track.id)}.$finalExt")
                            if (finalDest.exists()) finalDest.delete()
                            tmp.renameTo(finalDest)
                            trimCacheDir(appCtx)
                            updateCacheBadge(
                                track.id,
                                TrackCacheBadge(
                                    state = TrackCacheState.CACHED,
                                    progress = 100,
                                    attempt = attempt,
                                    localPath = finalDest.absolutePath
                                )
                            )
                            return@launch
                        } else {
                            tmp.delete()
                        }
                    }

                    if (attempt <= CACHE_RETRY_DELAYS_MS.size) {
                        delay(CACHE_RETRY_DELAYS_MS[attempt - 1])
                    }
                }
                failedPermanentlyIds.add(track.id)
                updateCacheBadge(track.id, TrackCacheBadge(TrackCacheState.FAILED, attempt = attempt))
            }
            activeCacheJobs[track.id] = job
        }
    }

    /**
     * Enqueues a persisted offline MP3, M4A, or MP4 download into DMXplay's offline directory.
     */
    fun enqueueDownload(
        context: Context,
        videoId: String,
        title: String,
        subtitle: String,
        sourceUrl: String = "https://www.youtube.com/watch?v=$videoId",
        thumbnailUrl: String = YouTubeMediaExtractor.bestThumbnailUrl(videoId),
        format: DownloadFormatKind = DownloadFormatKind.MP3_192
    ): String {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val cleanUrl = sourceUrl.ifBlank { "https://www.youtube.com/watch?v=$videoId" }
        val item = SmartDownloadItem(
            id = "yt_${UUID.randomUUID().toString().take(12)}",
            videoId = videoId,
            title = title,
            subtitle = subtitle,
            sourceUrl = cleanUrl,
            thumbnailUrl = thumbnailUrl,
            format = format,
            status = if (isNetworkAvailable(appCtx)) SmartDownloadStatus.QUEUED else SmartDownloadStatus.WAITING_NETWORK,
            errorMessage = if (isNetworkAvailable(appCtx)) "" else "Waiting for network…"
        )
        _downloads.value = listOf(item) + _downloads.value
        scope.launch {
            runCatching { MovieDatabase.getDatabase(appCtx).downloadTaskDao().upsert(item.toEntity()) }
        }
        startDownloadJob(appCtx, item)
        return item.id
    }

    fun retryDownload(context: Context, downloadId: String) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val existing = _downloads.value.firstOrNull { it.id == downloadId } ?: return
        explicitlyCancelledIds.remove(downloadId)
        val reset = existing.copy(
            status = SmartDownloadStatus.QUEUED,
            progress = 0,
            errorMessage = "",
            retryAttempt = 0
        )
        updateDownloadItem(appCtx, reset)
        startDownloadJob(appCtx, reset)
    }

    fun removeDownload(context: Context, downloadId: String, deleteFile: Boolean = false) {
        val appCtx = context.applicationContext
        explicitlyCancelledIds.add(downloadId)
        activeDownloadJobs.remove(downloadId)?.cancel()
        val item = _downloads.value.firstOrNull { it.id == downloadId }
        if (deleteFile && item != null && item.outputPath.isNotBlank()) {
            runCatching { File(item.outputPath).delete() }
        }
        _downloads.value = _downloads.value.filterNot { it.id == downloadId }
        scope.launch {
            runCatching { MovieDatabase.getDatabase(appCtx).downloadTaskDao().deleteById(downloadId) }
        }
    }

    fun removeDownload(downloadId: String, deleteFile: Boolean = false) {
        explicitlyCancelledIds.add(downloadId)
        activeDownloadJobs.remove(downloadId)?.cancel()
        val item = _downloads.value.firstOrNull { it.id == downloadId }
        if (deleteFile && item != null && item.outputPath.isNotBlank()) {
            runCatching { File(item.outputPath).delete() }
        }
        _downloads.value = _downloads.value.filterNot { it.id == downloadId }
    }

    fun resumePendingYouTubeDownloads(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        if (!isNetworkAvailable(appCtx)) return
        val pending = _downloads.value.filter {
            (it.status == SmartDownloadStatus.WAITING_NETWORK || it.status == SmartDownloadStatus.QUEUED) &&
                activeDownloadJobs[it.id]?.isActive != true &&
                !explicitlyCancelledIds.contains(it.id)
        }
        pending.forEach { item ->
            startDownloadJob(appCtx, item)
        }
    }

    private fun startDownloadJob(appCtx: Context, initialItem: SmartDownloadItem) {
        explicitlyCancelledIds.remove(initialItem.id)
        activeDownloadJobs[initialItem.id]?.cancel()
        val job = scope.launch {
            var currentItem = initialItem
            try {
                var lastErr = "Unable to resolve media stream."
                for (attempt in 1..MAX_AUTO_RETRIES) {
                    if (explicitlyCancelledIds.contains(initialItem.id)) return@launch

                    if (!isNetworkAvailable(appCtx)) {
                        currentItem = currentItem.copy(
                            status = SmartDownloadStatus.WAITING_NETWORK,
                            retryAttempt = attempt - 1,
                            errorMessage = "Waiting for network — will resume automatically"
                        )
                        updateDownloadItem(appCtx, currentItem)
                        return@launch
                    }

                    currentItem = currentItem.copy(
                        status = if (attempt == 1) SmartDownloadStatus.RESOLVING else SmartDownloadStatus.RETRYING,
                        retryAttempt = attempt,
                        errorMessage = if (attempt == 1) "Resolving stream…" else "Auto-retrying ($attempt/$MAX_AUTO_RETRIES) · Switching engine…"
                    )
                    updateDownloadItem(appCtx, currentItem)

                    when (
                        val resolved = YouTubeMediaExtractor.resolveMediaStream(
                            context = appCtx,
                            videoOrUrl = currentItem.sourceUrl.ifBlank { currentItem.videoId },
                            format = currentItem.format,
                            attemptIndex = attempt - 1
                        )
                    ) {
                        is MediaResolveResult.NotConfigured -> {
                            lastErr = resolved.message
                        }
                        is MediaResolveResult.Failed -> {
                            lastErr = resolved.message
                        }
                        is MediaResolveResult.Success -> {
                            val stream = resolved.stream
                            val dir = if (currentItem.format.isAudio) offlineMusicDir(appCtx) else offlineVideoDir(appCtx)
                            val safeTitle = safeFileName(currentItem.title.ifBlank { stream.fileName })
                            val safeId = safeFileName(currentItem.videoId)
                            val plannedExt = stream.extension.ifBlank { currentItem.format.extension }
                            val tmp = File(dir, "$safeTitle [$safeId].$plannedExt.part")

                            currentItem = currentItem.copy(
                                status = SmartDownloadStatus.DOWNLOADING,
                                engineLabel = stream.engineLabel,
                                retryAttempt = attempt,
                                errorMessage = ""
                            )
                            updateDownloadItem(appCtx, currentItem, partPath = tmp.absolutePath)

                            val progressCb: (Int, Long, Long) -> Unit = { pct, read, total ->
                                currentItem = currentItem.copy(
                                    status = SmartDownloadStatus.DOWNLOADING,
                                    progress = pct,
                                    downloadedBytes = read,
                                    totalBytes = if (total > 0L) total else 0L,
                                    engineLabel = stream.engineLabel,
                                    errorMessage = if (total <= 0L && read > 0L) "Downloading…" else ""
                                )
                                updateDownloadItem(appCtx, currentItem, partPath = tmp.absolutePath, persistDb = false)
                            }

                            var transfer = downloadFileToDisk(
                                url = stream.directUrl,
                                destFile = tmp,
                                referer = stream.referer,
                                userAgent = stream.userAgent,
                                allowResume = true,
                                onProgress = progressCb
                            )

                            // If primary URL fails (e.g., IP-bound 403 or Worker timeout), immediately try alternate path
                            if (!transfer.success && !stream.fallbackUrl.isNullOrBlank()) {
                                if (tmp.exists() && tmp.length() < 8_192L) tmp.delete()
                                transfer = downloadFileToDisk(
                                    url = stream.fallbackUrl,
                                    destFile = tmp,
                                    referer = stream.referer,
                                    userAgent = stream.userAgent,
                                    allowResume = false,
                                    onProgress = progressCb
                                )
                            }

                            if (transfer.success && tmp.exists() && tmp.length() > 8_192L) {
                                val finalExt = transfer.detectedExtension?.takeIf { it.isNotBlank() } ?: plannedExt
                                val target = File(dir, "$safeTitle [$safeId].$finalExt")
                                if (target.exists()) target.delete()
                                tmp.renameTo(target)
                                currentItem = currentItem.copy(
                                    status = SmartDownloadStatus.COMPLETED,
                                    progress = 100,
                                    downloadedBytes = target.length(),
                                    totalBytes = target.length(),
                                    engineLabel = stream.engineLabel,
                                    outputPath = target.absolutePath,
                                    errorMessage = "",
                                    retryAttempt = attempt
                                )
                                updateDownloadItem(appCtx, currentItem)
                                if (currentItem.format.isAudio) {
                                    updateCacheBadge(
                                        currentItem.videoId,
                                        TrackCacheBadge(
                                            state = TrackCacheState.SAVED_OFFLINE,
                                            progress = 100,
                                            localPath = target.absolutePath
                                        )
                                    )
                                    AutoResumeDownloadManager.refreshOfflineMusic(appCtx)
                                }
                                return@launch
                            } else {
                                // Only delete tiny corrupt payloads; keep larger .part files to resume if possible
                                if (tmp.exists() && tmp.length() < 8_192L) tmp.delete()
                                lastErr = "${stream.engineLabel}: ${transfer.errorDetail.ifBlank { "stream transfer interrupted" }}"
                            }
                        }
                    }

                    // If we lost connectivity during the attempt, wait for network instead of wasting retries
                    if (!isNetworkAvailable(appCtx)) {
                        currentItem = currentItem.copy(
                            status = SmartDownloadStatus.WAITING_NETWORK,
                            errorMessage = "Waiting for network — will resume automatically"
                        )
                        updateDownloadItem(appCtx, currentItem)
                        return@launch
                    }

                    if (attempt < MAX_AUTO_RETRIES) {
                        val backoff = AUTO_RETRY_BACKOFF_MS[(attempt - 1).coerceIn(0, AUTO_RETRY_BACKOFF_MS.lastIndex)]
                        currentItem = currentItem.copy(
                            status = SmartDownloadStatus.RETRYING,
                            retryAttempt = attempt,
                            errorMessage = "Auto-retrying (${attempt + 1}/$MAX_AUTO_RETRIES) in ${backoff / 1000}s…"
                        )
                        updateDownloadItem(appCtx, currentItem)
                        delay(backoff)
                    }
                }

                // Exhausted all 5 automatic engine-rotating attempts — keep card visible in queue with Retry button
                currentItem = currentItem.copy(
                    status = SmartDownloadStatus.FAILED,
                    retryAttempt = MAX_AUTO_RETRIES,
                    errorMessage = "Failed after $MAX_AUTO_RETRIES auto-retries • ${lastErr.take(90)}"
                )
                updateDownloadItem(appCtx, currentItem)
            } catch (_: CancellationException) {
                if (!explicitlyCancelledIds.contains(initialItem.id)) {
                    // Never drop an in-flight download on non-user cancellation
                    val fallbackStatus = if (isNetworkAvailable(appCtx)) SmartDownloadStatus.QUEUED else SmartDownloadStatus.WAITING_NETWORK
                    updateDownloadItem(appCtx, currentItem.copy(status = fallbackStatus))
                }
            } finally {
                activeDownloadJobs.remove(initialItem.id)
            }
        }
        activeDownloadJobs[initialItem.id] = job
    }

    private fun detectExtensionFromMime(contentType: String?): String? {
        val ct = contentType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        return when (ct) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"
            "audio/webm" -> "webm"
            "audio/ogg", "audio/opus" -> "ogg"
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/x-matroska" -> "mkv"
            else -> null
        }
    }

    private fun downloadFileToDisk(
        url: String,
        destFile: File,
        referer: String? = null,
        userAgent: String? = null,
        allowResume: Boolean = false,
        onProgress: (percent: Int, readBytes: Long, totalBytes: Long) -> Unit
    ): TransferOutcome {
        return try {
            val existingBytes = if (allowResume && destFile.exists() && destFile.length() > 0L) destFile.length() else 0L
            val reqBuilder = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    userAgent?.takeIf { it.isNotBlank() }
                        ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "*/*")
                .get()
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }
            if (!referer.isNullOrBlank()) {
                reqBuilder.header("Referer", referer)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 416 && existingBytes > 8_192L) {
                    return TransferOutcome(success = true)
                }
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Download HTTP ${resp.code} for $url")
                    return TransferOutcome(success = false, errorDetail = "HTTP ${resp.code}")
                }
                val contentType = resp.header("Content-Type")
                if (!YouTubeMediaExtractor.isMediaContentType(contentType)) {
                    Log.w(TAG, "Rejecting non-media download response: $contentType")
                    return TransferOutcome(success = false, errorDetail = "Invalid media type ($contentType)")
                }
                val detectedExt = detectExtensionFromMime(contentType)
                val body = resp.body ?: return TransferOutcome(success = false, errorDetail = "Empty response body")
                val isAppending = existingBytes > 0L && resp.code == 206
                val contentLen = body.contentLength()
                val total = if (contentLen > 0L) {
                    if (isAppending) existingBytes + contentLen else contentLen
                } else -1L
                var readTotal = if (isAppending) existingBytes else 0L
                var lastEmitMs = 0L
                body.byteStream().use { input ->
                    FileOutputStream(destFile, isAppending).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            output.write(buffer, 0, n)
                            readTotal += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 250L) {
                                lastEmitMs = now
                                val pct = if (total > 0L) ((readTotal * 100L) / total).toInt().coerceIn(0, 99) else 0
                                onProgress(pct, readTotal, total)
                            }
                        }
                        output.flush()
                    }
                }
                // Extra guard: verify the downloaded bytes don't start with an HTML/JSON error page
                if (destFile.exists() && destFile.length() > 16L) {
                    val head = ByteArray(64)
                    val read = destFile.inputStream().use { it.read(head) }
                    val prefix = String(head, 0, read.coerceAtLeast(0), Charsets.UTF_8).trimStart().lowercase()
                    if (prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("{\"error\"")) {
                        Log.w(TAG, "Rejecting error payload saved as media file")
                        destFile.delete()
                        return TransferOutcome(success = false, errorDetail = "Source returned an error page")
                    }
                }
                TransferOutcome(success = true, detectedExtension = detectedExt)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Stream write failed: ${e.message}")
            TransferOutcome(success = false, errorDetail = e.message?.take(60) ?: "Connection reset")
        }
    }

    private fun trimCacheDir(context: Context) {
        val files = cacheDir(context).listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") }
            ?.sortedBy { it.lastModified() }
            ?: return
        if (files.size > MAX_CACHE_FILES) {
            files.take(files.size - MAX_CACHE_FILES).forEach { runCatching { it.delete() } }
        }
    }

    private fun updateDownloadItem(
        appCtx: Context,
        updated: SmartDownloadItem,
        partPath: String = "",
        persistDb: Boolean = true
    ) {
        _downloads.value = _downloads.value.map { if (it.id == updated.id) updated else it }
        if (persistDb) {
            scope.launch {
                runCatching {
                    MovieDatabase.getDatabase(appCtx).downloadTaskDao().upsert(updated.toEntity(partPath))
                }
            }
        }
    }

    private fun updateCacheBadge(trackId: String, badge: TrackCacheBadge) {
        _cacheBadges.value = _cacheBadges.value.toMutableMap().apply {
            put(trackId, badge)
        }
    }
}
