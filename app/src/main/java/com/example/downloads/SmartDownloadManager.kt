package com.example.downloads

import android.content.Context
import android.os.Environment
import android.util.Log
import com.example.data.model.MusicTrack
import com.example.data.network.AppDohDns
import com.example.data.network.DownloadFormatKind
import com.example.data.network.MediaResolveResult
import com.example.data.network.YouTubeMediaExtractor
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

enum class SmartDownloadStatus {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    RETRYING,
    COMPLETED,
    FAILED,
    CONFIG_REQUIRED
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
    val createdAtMs: Long = System.currentTimeMillis()
)

data class TrackCacheBadge(
    val state: TrackCacheState,
    val progress: Int = 0,
    val attempt: Int = 0,
    val localPath: String = ""
)

/**
 * Coordinates:
 * 1. Offline MP3 / M4A / Music Video downloads into DMXplay's offline directory via
 *    Cobalt API (primary) -> yt-dlp API (fallback).
 * 2. Next-2-track background pre-download LRU cache with exponential auto-retry so
 *    queued songs transition seamlessly without buffering pauses.
 */
object SmartDownloadManager {
    private const val TAG = "SmartDownloadMgr"
    private const val MAX_CACHE_FILES = 6
    private val RETRY_DELAYS_MS = longArrayOf(3_000L, 8_000L, 20_000L, 45_000L)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeDownloadJobs = ConcurrentHashMap<String, Job>()
    private val activeCacheJobs = ConcurrentHashMap<String, Job>()
    private val failedPermanentlyIds = ConcurrentHashMap.newKeySet<String>()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .followRedirects(true)
            .build()
    }

    private val _downloads = MutableStateFlow<List<SmartDownloadItem>>(emptyList())
    val downloads: StateFlow<List<SmartDownloadItem>> = _downloads.asStateFlow()

    private val _cacheBadges = MutableStateFlow<Map<String, TrackCacheBadge>>(emptyMap())
    val cacheBadges: StateFlow<Map<String, TrackCacheBadge>> = _cacheBadges.asStateFlow()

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
     * Auto-retries transient download failures until completed.
     */
    fun scheduleNextTwoCache(context: Context, queue: List<MusicTrack>, currentIndex: Int) {
        if (queue.isEmpty()) return
        val appCtx = context.applicationContext
        if (!YouTubeMediaExtractor.hasAnyExtractorConfigured(appCtx)) return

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
                while (attempt < RETRY_DELAYS_MS.size + 1) {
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
                        format = DownloadFormatKind.MP3_192
                    )
                    if (resolved is MediaResolveResult.Success) {
                        val ext = resolved.stream.extension.ifBlank { "mp3" }
                        val dest = File(cacheDir(appCtx), "${safeFileName(track.id)}.$ext")
                        val tmp = File(cacheDir(appCtx), "${safeFileName(track.id)}.$ext.part")
                        val ok = downloadFileToDisk(
                            url = resolved.stream.directUrl,
                            destFile = tmp,
                            referer = resolved.stream.referer,
                            userAgent = resolved.stream.userAgent,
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
                        if (ok && tmp.length() > 16_384L) {
                            if (dest.exists()) dest.delete()
                            tmp.renameTo(dest)
                            trimCacheDir(appCtx)
                            updateCacheBadge(
                                track.id,
                                TrackCacheBadge(
                                    state = TrackCacheState.CACHED,
                                    progress = 100,
                                    attempt = attempt,
                                    localPath = dest.absolutePath
                                )
                            )
                            return@launch
                        } else {
                            tmp.delete()
                        }
                    } else if (resolved is MediaResolveResult.NotConfigured) {
                        updateCacheBadge(track.id, TrackCacheBadge(TrackCacheState.NONE))
                        return@launch
                    }

                    if (attempt <= RETRY_DELAYS_MS.size) {
                        delay(RETRY_DELAYS_MS[attempt - 1])
                    }
                }
                failedPermanentlyIds.add(track.id)
                updateCacheBadge(track.id, TrackCacheBadge(TrackCacheState.FAILED, attempt = attempt))
            }
            activeCacheJobs[track.id] = job
        }
    }

    /**
     * Enqueues a user-requested offline MP3, M4A, or MP4 download into DMXplay's offline directory.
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
        val item = SmartDownloadItem(
            videoId = videoId,
            title = title,
            subtitle = subtitle,
            sourceUrl = sourceUrl,
            thumbnailUrl = thumbnailUrl,
            format = format,
            status = SmartDownloadStatus.QUEUED
        )
        _downloads.value = listOf(item) + _downloads.value
        startDownloadJob(appCtx, item)
        return item.id
    }

    fun retryDownload(context: Context, downloadId: String) {
        val existing = _downloads.value.firstOrNull { it.id == downloadId } ?: return
        val reset = existing.copy(
            status = SmartDownloadStatus.QUEUED,
            progress = 0,
            errorMessage = ""
        )
        updateDownloadItem(reset)
        startDownloadJob(context.applicationContext, reset)
    }

    fun removeDownload(downloadId: String, deleteFile: Boolean = false) {
        activeDownloadJobs.remove(downloadId)?.cancel()
        val item = _downloads.value.firstOrNull { it.id == downloadId }
        if (deleteFile && item != null && item.outputPath.isNotBlank()) {
            runCatching { File(item.outputPath).delete() }
        }
        _downloads.value = _downloads.value.filterNot { it.id == downloadId }
    }

    private fun startDownloadJob(appCtx: Context, item: SmartDownloadItem) {
        activeDownloadJobs[item.id]?.cancel()
        val job = scope.launch {
            updateDownloadItem(item.copy(status = SmartDownloadStatus.RESOLVING, errorMessage = ""))
            when (val resolved = YouTubeMediaExtractor.resolveMediaStream(appCtx, item.sourceUrl, item.format)) {
                is MediaResolveResult.NotConfigured -> {
                    updateDownloadItem(
                        item.copy(
                            status = SmartDownloadStatus.CONFIG_REQUIRED,
                            errorMessage = resolved.message
                        )
                    )
                }
                is MediaResolveResult.Failed -> {
                    updateDownloadItem(
                        item.copy(
                            status = SmartDownloadStatus.FAILED,
                            errorMessage = resolved.message
                        )
                    )
                }
                is MediaResolveResult.Success -> {
                    val stream = resolved.stream
                    val dir = if (item.format.isAudio) offlineMusicDir(appCtx) else offlineVideoDir(appCtx)
                    val safeTitle = safeFileName(item.title)
                    val safeId = safeFileName(item.videoId)
                    val finalExt = stream.extension.ifBlank { item.format.extension }
                    val target = File(dir, "$safeTitle [$safeId].$finalExt")
                    val tmp = File(dir, "$safeTitle [$safeId].$finalExt.part")

                    var succeeded = false
                    for (attempt in 1..3) {
                        updateDownloadItem(
                            item.copy(
                                status = if (attempt == 1) SmartDownloadStatus.DOWNLOADING else SmartDownloadStatus.RETRYING,
                                engineLabel = stream.engineLabel,
                                errorMessage = if (attempt > 1) "Retrying ($attempt/3)…" else ""
                            )
                        )
                        succeeded = downloadFileToDisk(
                            url = stream.directUrl,
                            destFile = tmp,
                            referer = stream.referer,
                            userAgent = stream.userAgent,
                            onProgress = { pct, read, total ->
                                updateDownloadItem(
                                    item.copy(
                                        status = SmartDownloadStatus.DOWNLOADING,
                                        progress = pct,
                                        downloadedBytes = read,
                                        totalBytes = total,
                                        engineLabel = stream.engineLabel
                                    )
                                )
                            }
                        )
                        if (succeeded && tmp.length() > 8_192L) break
                        delay(2_000L * attempt)
                    }

                    if (succeeded && tmp.exists() && tmp.length() > 8_192L) {
                        if (target.exists()) target.delete()
                        tmp.renameTo(target)
                        updateDownloadItem(
                            item.copy(
                                status = SmartDownloadStatus.COMPLETED,
                                progress = 100,
                                downloadedBytes = target.length(),
                                totalBytes = target.length(),
                                engineLabel = stream.engineLabel,
                                outputPath = target.absolutePath,
                                errorMessage = ""
                            )
                        )
                        if (item.format.isAudio) {
                            updateCacheBadge(
                                item.videoId,
                                TrackCacheBadge(
                                    state = TrackCacheState.SAVED_OFFLINE,
                                    progress = 100,
                                    localPath = target.absolutePath
                                )
                            )
                            AutoResumeDownloadManager.refreshOfflineMusic(appCtx)
                        }
                    } else {
                        tmp.delete()
                        updateDownloadItem(
                            item.copy(
                                status = SmartDownloadStatus.FAILED,
                                engineLabel = stream.engineLabel,
                                errorMessage = "Download interrupted after 3 attempts. Tap retry to resume."
                            )
                        )
                    }
                }
            }
        }
        activeDownloadJobs[item.id] = job
    }

    private fun downloadFileToDisk(
        url: String,
        destFile: File,
        referer: String? = null,
        userAgent: String? = null,
        onProgress: (percent: Int, readBytes: Long, totalBytes: Long) -> Unit
    ): Boolean {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    userAgent?.takeIf { it.isNotBlank() }
                        ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "*/*")
                .get()
            if (!referer.isNullOrBlank()) {
                reqBuilder.header("Referer", referer)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Download HTTP ${resp.code} for $url")
                    return false
                }
                val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                if (contentType.contains("text/html") || contentType.contains("application/json") || contentType.contains("text/xml")) {
                    Log.w(TAG, "Rejecting non-media download response: $contentType")
                    return false
                }
                val body = resp.body ?: return false
                val total = body.contentLength()
                var readTotal = 0L
                var lastEmitMs = 0L
                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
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
                true
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Stream write failed: ${e.message}")
            false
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

    private fun updateDownloadItem(updated: SmartDownloadItem) {
        _downloads.value = _downloads.value.map { if (it.id == updated.id) updated else it }
    }

    private fun updateCacheBadge(trackId: String, badge: TrackCacheBadge) {
        _cacheBadges.value = _cacheBadges.value.toMutableMap().apply {
            put(trackId, badge)
        }
    }
}
