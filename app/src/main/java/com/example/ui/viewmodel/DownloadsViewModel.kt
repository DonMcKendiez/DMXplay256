package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MovieDatabase
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.PlayInfo
import com.example.data.model.ResourceDetector
import com.example.data.model.StreamItem
import com.example.data.model.SubtitleItem
import com.example.data.network.MovieBoxRetrofitClient
import com.example.data.preferences.PreferencesManager
import com.example.data.repository.MovieRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ActiveDownload(
    val id: Long,
    val title: String,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val status: Int = android.app.DownloadManager.STATUS_RUNNING,
    val reason: Int = 0,
    val url: String = "",
    val posterUrl: String = "",
    val errorReason: String = "",
    val retrySubject: MovieSubject? = null,
    val retryCookies: String = "",
    val retrySubtitles: List<SubtitleItem> = emptyList(),
    val retryIsAniFam: Boolean = false,
    val retryTargetQuality: String? = null,
    val retrySeason: Int = 0,
    val retryEpisode: Int = 0,
    val activeConnections: Int = 0
)

class DownloadsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PreferencesManager(application)
    private val database = MovieDatabase.getDatabase(application)
    private val repository = MovieRepository(
        MovieBoxRetrofitClient.getApi(prefs),
        database.movieDao(),
        prefs
    )

    var downloadedFiles by mutableStateOf<List<File>>(emptyList())
    var activeDownloads by mutableStateOf<List<ActiveDownload>>(emptyList())
    var inAppDownloads by mutableStateOf<List<ActiveDownload>>(emptyList())
    private val inAppDownloadJobs = ConcurrentHashMap<Long, Job>()
    private val pausedInAppDownloads = ConcurrentHashMap<Long, Boolean>()
    private val inAppPartFiles = ConcurrentHashMap<Long, File>()
    private val inAppTaskIds = ConcurrentHashMap<Long, String>()
    private val cancelledDownloadIds = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
    private val nextInAppDownloadId = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())

    init {
        com.example.downloads.AutoResumeDownloadManager.setVideoResumer { task ->
            val alreadyActive = inAppDownloads.any { it.title == task.title || it.url == task.streamUrl }
            if (!alreadyActive && !task.userPaused && task.streamUrl.isNotBlank()) {
                val stubSubject = MovieSubject(
                    id = task.subjectId.ifBlank { "resumed_${task.taskId}" },
                    name = task.title,
                    poster = task.posterUrl,
                    isTvShow = task.isTvShow
                )
                viewModelScope.launch(Dispatchers.Main) {
                    startDownload(
                        context = getApplication(),
                        subject = stubSubject,
                        safeTitle = task.title,
                        streamUrl = task.streamUrl,
                        cookies = task.cookies,
                        subtitles = emptyList(),
                        isAniFam = task.subjectId.startsWith("anifam_"),
                        targetQuality = task.targetQuality.takeIf { it.isNotBlank() }
                    )
                }
            }
        }
    }
    var isDownloadScanLoaded by mutableStateOf(false)
    var playingDownloadedFile by mutableStateOf<File?>(null)
    var downloadQualitiesList by mutableStateOf<List<StreamItem>>(emptyList())
    var isFetchingDownloadQualities by mutableStateOf(false)
    var downloadQualityError by mutableStateOf<String?>(null)
    private var fetchDownloadQualitiesJob: Job? = null

    var maxParallelDownloads by mutableStateOf(prefs.maxParallelDownloads)
        private set

    var maxConcurrentConnections by mutableStateOf(prefs.maxConcurrentConnections)
        private set

    var defaultDownloadQuality by mutableStateOf(prefs.defaultDownloadQuality)

    fun setParallelDownloads(value: Int) {
        val clamped = value.coerceIn(1, 10)
        maxParallelDownloads = clamped
        prefs.maxParallelDownloads = clamped
    }

    fun setConcurrentConnections(value: Int) {
        val clamped = value.coerceIn(1, 32)
        maxConcurrentConnections = clamped
        prefs.maxConcurrentConnections = clamped
    }

    fun setDefaultDownloadQualityPref(quality: String) {
        defaultDownloadQuality = quality
        prefs.defaultDownloadQuality = quality
    }

    private fun safeToast(context: Context, msg: String, duration: Int = Toast.LENGTH_SHORT) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                Toast.makeText(context, msg, duration).show()
            } catch (_: Throwable) {}
        }
    }

    fun scanDownloadedFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val candidateDirs = getAllDownloadCandidateDirs(app)
                val supportedExts = setOf("mp4", "mkv", "webm", "ts", "mp3", "m4a", "flac", "wav")
                val files = candidateDirs
                    .filter { it.exists() && it.isDirectory }
                    .flatMap { dir ->
                        dir.walkTopDown()
                            .maxDepth(4)
                            .filter { it.isFile && it.extension.lowercase() in supportedExts }
                            .toList()
                    }
                    .distinctBy { it.absolutePath }
                    .sortedBy { it.name }

                withContext(Dispatchers.Main) {
                    downloadedFiles = files
                    isDownloadScanLoaded = true
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    isDownloadScanLoaded = true
                }
            }
        }
    }

    fun getAllDownloadCandidateDirs(context: Context): List<File> {
        val dirs = mutableListOf<File>()
        dirs.add(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "DMXplay"))
        dirs.add(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "DMXplay/Music"))
        dirs.add(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES), "DMXplay"))
        try {
            context.getExternalFilesDirs(android.os.Environment.DIRECTORY_DOWNLOADS)?.forEach { extDir ->
                if (extDir != null) {
                    dirs.add(File(extDir, "DMXplay"))
                }
            }
            context.getExternalFilesDirs(android.os.Environment.DIRECTORY_MOVIES)?.forEach { extDir ->
                if (extDir != null) {
                    dirs.add(File(extDir, "DMXplay"))
                }
            }
        } catch (_: Throwable) {}
        dirs.add(File(context.filesDir, "DMXplay"))
        dirs.add(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES), "Genga World"))
        return dirs.distinctBy { it.absolutePath }
    }

    fun getSdCardDMXplayDir(context: Context): File? {
        return try {
            val extDirs = context.getExternalFilesDirs(android.os.Environment.DIRECTORY_DOWNLOADS)
            if (extDirs != null && extDirs.size > 1) {
                for (i in 1 until extDirs.size) {
                    val sdRoot = extDirs[i] ?: continue
                    val state = android.os.Environment.getExternalStorageState(sdRoot)
                    if (state == android.os.Environment.MEDIA_MOUNTED) {
                        val sdDir = File(sdRoot, "DMXplay")
                        if (sdDir.exists() || sdDir.mkdirs()) {
                            return sdDir
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun getDownloadStorageDir(context: Context): File {
        if (prefs.downloadStorageMode == "sdcard") {
            val sdDir = getSdCardDMXplayDir(context)
            if (sdDir != null) {
                try {
                    val test = File(sdDir, ".test_${System.currentTimeMillis()}")
                    if (test.createNewFile()) {
                        test.delete()
                        return sdDir
                    }
                } catch (_: Throwable) {}
            }
        }

        try {
            val pubBase = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            val pubDir = File(pubBase, "DMXplay")
            if (pubDir.exists() || pubDir.mkdirs()) {
                val test = File(pubDir, ".test_${System.currentTimeMillis()}")
                if (test.createNewFile()) {
                    test.delete()
                    return pubDir
                }
            }
        } catch (_: Throwable) {}

        try {
            val appExt = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            if (appExt != null) {
                val appDir = File(appExt, "DMXplay")
                if (appDir.exists() || appDir.mkdirs()) {
                    return appDir
                }
            }
        } catch (_: Throwable) {}

        val internalDir = File(context.filesDir, "DMXplay")
        if (!internalDir.exists()) internalDir.mkdirs()
        return internalDir
    }

    fun getEpisodeStorageDir(context: Context, safeShowName: String, safeEpisodeName: String): File {
        val baseDir = getDownloadStorageDir(context)
        val showDir = File(baseDir, safeShowName)
        if (!showDir.exists()) showDir.mkdirs()
        val epDir = File(showDir, safeEpisodeName)
        if (!epDir.exists()) epDir.mkdirs()
        return epDir
    }

    fun downloadShowPosterOnce(safeShowName: String, posterUrl: String, showDir: File) {
        if (posterUrl.isBlank()) return
        val showPoster = File(showDir, "poster.jpg")
        val namedPoster = File(showDir, "$safeShowName.jpg")
        if (showPoster.exists() && showPoster.length() > 0) return
        if (!com.example.ui.screens.PosterDownloadTracker.shouldDownload(safeShowName)) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val referer = when {
                    posterUrl.contains("tmdb.org", ignoreCase = true) -> "https://www.themoviedb.org/"
                    posterUrl.contains("media-amazon", ignoreCase = true) || posterUrl.contains("imdb", ignoreCase = true) -> "https://www.imdb.com/"
                    else -> "https://moviebox.ph/"
                }
                val posterReq = okhttp3.Request.Builder()
                    .url(posterUrl)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                    .header("Referer", referer)
                    .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                    .build()

                val posterClient = com.example.data.network.StreamReliabilityHelper.sharedDownloadOkHttpClient
                    .newBuilder()
                    .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .build()

                posterClient.newCall(posterReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty() && !com.example.data.network.HlsDownloadHelper.isLikelyHtmlOrError(bytes, resp.header("Content-Type"))) {
                            if (!showPoster.exists()) showPoster.writeBytes(bytes)
                            try { if (!namedPoster.exists()) namedPoster.writeBytes(bytes) } catch (_: Throwable) {}
                        } else {
                            com.example.ui.screens.PosterDownloadTracker.markFailed(safeShowName)
                        }
                    } else {
                        com.example.ui.screens.PosterDownloadTracker.markFailed(safeShowName)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("DownloadsViewModel", "Failed to download poster for show $safeShowName", e)
                com.example.ui.screens.PosterDownloadTracker.markFailed(safeShowName)
            }
        }
    }

    fun downloadAllSubtitles(
        targetEpDir: File,
        safeTitle: String,
        subtitles: List<SubtitleItem>
    ) {
        if (subtitles.isEmpty()) return
        if (!targetEpDir.exists()) targetEpDir.mkdirs()
        viewModelScope.launch(Dispatchers.IO) {
            val client = com.example.data.network.StreamReliabilityHelper.sharedDownloadOkHttpClient
                .newBuilder()
                .callTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
                .build()

            val uniqueSubs = mutableListOf<SubtitleItem>()
            val seenUrls = mutableSetOf<String>()

            for (sub in subtitles) {
                val cleanUrl = sub.url.trim()
                if (cleanUrl.isEmpty()) continue
                if (seenUrls.add(cleanUrl.lowercase())) {
                    uniqueSubs.add(sub.copy(url = cleanUrl))
                }
            }

            val subArray = org.json.JSONArray()
            val usedFileNames = mutableSetOf<String>()
            val jobs = mutableListOf<Job>()

            for (sub in uniqueSubs) {
                val job = launch {
                    try {
                        val ext = if (sub.url.contains(".vtt", ignoreCase = true) || sub.format.equals("vtt", ignoreCase = true)) "vtt" else "srt"
                        val displayLang = com.example.ui.screens.mapLanguageCodeToName(sub.language.trim().ifBlank { "Unknown" })
                        val safeLang = displayLang.replace(Regex("[/\\\\:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().ifBlank { "Track" }

                        var finalLangLabel = displayLang
                        var fileName = "$safeLang.$ext"
                        synchronized(usedFileNames) {
                            var suffix = 2
                            while (!usedFileNames.add(fileName.lowercase())) {
                                finalLangLabel = "$displayLang ($suffix)"
                                fileName = "$safeLang ($suffix).$ext"
                                suffix++
                            }
                        }

                        val subFile = File(targetEpDir, fileName)

                        if (!subFile.exists() || subFile.length() == 0L) {
                            val referer = com.example.data.network.StreamReliabilityHelper.subtitleRefererForUrl(sub.url)
                            var saved = false
                            var attempt = 0
                            while (!saved && attempt < 2) {
                                attempt++
                                try {
                                    val reqBuilder = okhttp3.Request.Builder()
                                        .url(sub.url)
                                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                                    if (attempt == 1) reqBuilder.header("Referer", referer)
                                    client.newCall(reqBuilder.build()).execute().use { resp ->
                                        if (resp.isSuccessful) {
                                            val bytes = resp.body?.bytes()
                                            if (com.example.data.network.HlsDownloadHelper.isValidSubtitlePayload(bytes, resp.header("Content-Type"))) {
                                                subFile.writeBytes(bytes!!)
                                                saved = true
                                            }
                                        }
                                    }
                                } catch (_: Exception) {
                                    if (attempt < 2) kotlinx.coroutines.delay(400L)
                                }
                            }
                        }

                        if (subFile.exists() && subFile.length() > 0) {
                            synchronized(subArray) {
                                val item = org.json.JSONObject()
                                item.put("language", finalLangLabel)
                                item.put("fileName", fileName)
                                subArray.put(item)
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("DownloadsViewModel", "Subtitle download failed for ${sub.language}: ${e.message}")
                    }
                }
                jobs.add(job)
            }

            jobs.forEach { it.join() }

            if (subArray.length() > 0) {
                try {
                    val jsonFile = File(targetEpDir, "subtitles.json")
                    jsonFile.writeText(subArray.toString())
                } catch (_: Exception) {}
            }
        }
    }

    private fun resolveBestSubtitles(
        seasonNumber: Int = 0,
        episodeNumber: Int = 0,
        primarySubs: List<SubtitleItem>,
        currentPlayInfo: PlayInfo?,
        currentEpisode: Episode?
    ): List<SubtitleItem> {
        val canMergeCurrent = currentPlayInfo?.subTitleList?.isNotEmpty() == true &&
            (currentEpisode == null || (currentEpisode.seasonNumber == seasonNumber && currentEpisode.episodeNumber == episodeNumber))
        val combined = if (canMergeCurrent) {
            primarySubs + (currentPlayInfo?.subTitleList ?: emptyList())
        } else {
            primarySubs
        }
        return combined
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url.trim().lowercase() }
    }

    fun selectStreamByPreference(streamList: List<StreamItem>, preference: String): StreamItem? {
        if (streamList.isEmpty()) return null
        if (preference.isBlank() || preference.equals("Auto", ignoreCase = true)) {
            val maxDlHeight = com.example.data.network.NetworkSpeedAdvisor.recommendedDownloadMaxHeight(getApplication())
            val numericStreams = streamList
                .filter { streamQualityRank(it.quality) > 0 }
                .sortedBy { streamQualityRank(it.quality) }
            if (numericStreams.isNotEmpty()) {
                return numericStreams.lastOrNull { streamQualityRank(it.quality) <= maxDlHeight }
                    ?: numericStreams.first()
            }
            val autoStream = streamList.find { it.quality.equals("Auto", ignoreCase = true) }
            return autoStream ?: streamList.firstOrNull()
        }
        if (preference.equals("Highest", ignoreCase = true)) {
            return selectHighestQualityStream(streamList)
        }
        val prefDigits = preference.filter { it.isDigit() }.toIntOrNull()
        val exact = streamList.find {
            val qDigits = it.quality.filter { c -> c.isDigit() }.toIntOrNull()
            qDigits == prefDigits
        }
        if (exact != null) return exact
        if (prefDigits != null) {
            val nonAutoStreams = streamList.filter { it.quality.filter { c -> c.isDigit() }.isNotEmpty() }
            if (nonAutoStreams.isNotEmpty()) {
                return nonAutoStreams.minByOrNull {
                    val q = it.quality.filter { c -> c.isDigit() }.toIntOrNull() ?: 1080
                    kotlin.math.abs(q - prefDigits)
                }
            }
        }
        return streamList.firstOrNull()
    }

    private fun streamQualityRank(quality: String): Int {
        val q = quality.lowercase()
        return when {
            q.contains("4k") || q.contains("2160") -> 2160
            q.contains("1080") -> 1080
            q.contains("720") -> 720
            q.contains("480") -> 480
            q.contains("360") -> 360
            else -> q.filter { it.isDigit() }.toIntOrNull() ?: 0
        }
    }

    fun filterDownloadableStreams(streamList: List<StreamItem>): List<StreamItem> {
        val usable = streamList.filter { isUsableStreamUrl(it.url) }
        val explicit = usable
            .filter { !it.quality.equals("Auto", ignoreCase = true) }
            .distinctBy { it.quality.trim().lowercase() }
            .sortedByDescending { streamQualityRank(it.quality) }
        return explicit.ifEmpty {
            usable.distinctBy { it.quality.trim().lowercase() }
        }
    }

    fun selectHighestQualityStream(streamList: List<StreamItem>): StreamItem? {
        if (streamList.isEmpty()) return null
        return streamList.maxByOrNull { stream ->
            streamQualityRank(stream.quality)
        } ?: streamList.firstOrNull()
    }

    private fun isUsableStreamUrl(url: String?): Boolean {
        return com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(url)
    }

    private suspend fun resolveTargetSubjectForDownload(subject: MovieSubject, isAniFam: Boolean): MovieSubject {
        if (!subject.id.startsWith("tmdb_") || isAniFam) return subject
        val searchResults = repository.search(subject.name)
        val matched = searchResults.firstOrNull {
            it.name.equals(subject.name, ignoreCase = true)
        } ?: searchResults.firstOrNull {
            it.name.contains(subject.name, ignoreCase = true) || subject.name.contains(it.name, ignoreCase = true)
        } ?: searchResults.firstOrNull()
        if (matched != null) {
            return repository.getDetail(matched.id) ?: matched
        }
        return subject
    }

    private suspend fun fetchDownloadPlayInfo(
        subjectId: String,
        season: Int,
        episode: Int,
        quality: String,
        resourceId: String?,
        isAniFam: Boolean,
        subjectTitle: String? = null,
        isTvShow: Boolean = season > 0 || episode > 0
    ): PlayInfo {
        val downloadResId = resourceId?.ifBlank { null } ?: "sub"
        val effectiveResId = if (isAniFam) downloadResId else resourceId?.ifBlank { null }
        val primary = repository.getPlayInfo(subjectId, season, episode, quality = quality, resourceId = effectiveResId)
        if (primary.streamList.any { isUsableStreamUrl(it.url) }) {
            return primary
        }
        var bestResult = primary
        if (effectiveResId != null) {
            val fallback = repository.getPlayInfo(subjectId, season, episode, quality = quality, resourceId = null)
            if (fallback.streamList.any { isUsableStreamUrl(it.url) }) {
                return fallback
            }
            if (fallback.subTitleList.size > bestResult.subTitleList.size) bestResult = fallback
        }
        // Silent cross-provider failover for downloads (Castle -> MxPlayer -> PikaShow)
        if (!subjectTitle.isNullOrBlank()) {
            val failover = com.example.data.network.StreamReliabilityHelper.findSecondaryPlayInfoFailover(
                subjectTitle = subjectTitle,
                isTvShow = isTvShow,
                season = season,
                episode = episode,
                excludeCastle = subjectId.startsWith("castle_"),
                excludeMxPlayer = subjectId.startsWith("mxplayer_"),
                excludePikaShow = subjectId.startsWith("pikashow_")
            )
            if (failover != null && failover.streamList.any { isUsableStreamUrl(it.url) }) {
                return failover.copy(
                    subTitleList = failover.subTitleList.ifEmpty { bestResult.subTitleList }
                )
            }
        }
        return bestResult
    }

    private suspend fun resolveMoviePlayInfoForDownload(
        subject: MovieSubject,
        selectedSubject: MovieSubject?,
        currentPlayInfo: PlayInfo?,
        selectedResource: ResourceDetector?,
        defaultStreamQuality: String,
        isAniFam: Boolean
    ): PlayInfo {
        val existingPlayInfo = if (
            selectedSubject?.id == subject.id &&
            currentPlayInfo != null &&
            currentPlayInfo.streamList.any { isUsableStreamUrl(it.url) }
        ) currentPlayInfo else null

        if (existingPlayInfo != null) return existingPlayInfo

        val targetSubject = resolveTargetSubjectForDownload(subject, isAniFam)
        val resId = if (selectedSubject?.id == subject.id) selectedResource?.resourceId else null
        return fetchDownloadPlayInfo(
            subjectId = targetSubject.id,
            season = 0,
            episode = 0,
            quality = defaultStreamQuality,
            resourceId = resId,
            isAniFam = isAniFam,
            subjectTitle = subject.name,
            isTvShow = false
        )
    }

    fun fetchMovieDownloadQualities(
        subject: MovieSubject,
        selectedSubject: MovieSubject?,
        currentPlayInfo: PlayInfo?,
        selectedResource: ResourceDetector?,
        defaultStreamQuality: String,
        isAniFam: Boolean
    ) {
        fetchDownloadQualitiesJob?.cancel()
        downloadQualitiesList = emptyList()
        downloadQualityError = null
        isFetchingDownloadQualities = true

        fetchDownloadQualitiesJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val playInfoResult = resolveMoviePlayInfoForDownload(
                    subject = subject,
                    selectedSubject = selectedSubject,
                    currentPlayInfo = currentPlayInfo,
                    selectedResource = selectedResource,
                    defaultStreamQuality = defaultStreamQuality,
                    isAniFam = isAniFam
                )
                val filtered = filterDownloadableStreams(playInfoResult.streamList)
                withContext(Dispatchers.Main) {
                    downloadQualitiesList = filtered
                    downloadQualityError = if (filtered.isEmpty()) "No downloadable streams found" else null
                    isFetchingDownloadQualities = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    downloadQualitiesList = emptyList()
                    downloadQualityError = "Failed to fetch qualities: ${e.message}"
                    isFetchingDownloadQualities = false
                }
            }
        }
    }

    fun fetchEpisodeDownloadQualities(
        subject: MovieSubject,
        episode: Episode,
        selectedResource: ResourceDetector?,
        defaultStreamQuality: String,
        isAniFam: Boolean
    ) {
        fetchDownloadQualitiesJob?.cancel()
        downloadQualitiesList = emptyList()
        downloadQualityError = null
        isFetchingDownloadQualities = true

        fetchDownloadQualitiesJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val targetSubject = resolveTargetSubjectForDownload(subject, isAniFam)
                val playInfoResult = fetchDownloadPlayInfo(
                    subjectId = targetSubject.id,
                    season = episode.seasonNumber,
                    episode = episode.episodeNumber,
                    quality = defaultStreamQuality,
                    resourceId = selectedResource?.resourceId,
                    isAniFam = isAniFam,
                    subjectTitle = subject.name,
                    isTvShow = true
                )
                val filtered = filterDownloadableStreams(playInfoResult.streamList)
                withContext(Dispatchers.Main) {
                    downloadQualitiesList = filtered
                    downloadQualityError = if (filtered.isEmpty()) "No downloadable streams found" else null
                    isFetchingDownloadQualities = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    downloadQualitiesList = emptyList()
                    downloadQualityError = "Failed to fetch qualities: ${e.message}"
                    isFetchingDownloadQualities = false
                }
            }
        }
    }

    fun downloadMovieDirect(
        context: Context,
        subject: MovieSubject,
        selectedSubject: MovieSubject?,
        currentPlayInfo: PlayInfo?,
        selectedResource: ResourceDetector?,
        selectedStream: StreamItem?,
        defaultStreamQuality: String,
        isAniFam: Boolean,
        targetQuality: String? = null
    ) {
        safeToast(context, "Download started...", Toast.LENGTH_SHORT)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val playInfoResult = resolveMoviePlayInfoForDownload(
                    subject = subject,
                    selectedSubject = selectedSubject,
                    currentPlayInfo = currentPlayInfo,
                    selectedResource = selectedResource,
                    defaultStreamQuality = defaultStreamQuality,
                    isAniFam = isAniFam
                )

                val usableStreams = playInfoResult.streamList.filter { isUsableStreamUrl(it.url) }
                val bestStream = selectHighestQualityStream(usableStreams)
                val usableSelected = selectedStream?.takeIf { selectedSubject?.id == subject.id && isUsableStreamUrl(it.url) }
                val targetStream = if (targetQuality != null) {
                    selectStreamByPreference(usableStreams, targetQuality) ?: bestStream
                } else if (isAniFam) {
                    usableSelected ?: bestStream
                } else {
                    bestStream ?: usableSelected
                } ?: usableStreams.firstOrNull()
                val dlUrl = targetStream?.url?.takeIf { isUsableStreamUrl(it) } ?: ""

                if (dlUrl.isEmpty()) {
                    safeToast(context, "No stream found for download")
                    return@launch
                }

                val cookies = targetStream?.cookie ?: ""
                val resolvedSubs = resolveBestSubtitles(0, 0, playInfoResult.subTitleList, currentPlayInfo, null)
                startDownload(context, subject, subject.name, dlUrl, cookies, resolvedSubs, isAniFam, targetQuality = targetQuality)
            } catch (e: Exception) {
                safeToast(context, "Download failed: ${e.message}")
            }
        }
    }

    fun downloadSingleEpisode(
        context: Context,
        subject: MovieSubject,
        episode: Episode,
        selectedResource: ResourceDetector?,
        currentPlayInfo: PlayInfo?,
        currentEpisode: Episode?,
        defaultStreamQuality: String,
        isAniFam: Boolean,
        targetQuality: String? = null
    ) {
        safeToast(context, "Download started...", Toast.LENGTH_SHORT)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val targetSubject = resolveTargetSubjectForDownload(subject, isAniFam)
                val playInfoResult = fetchDownloadPlayInfo(
                    subjectId = targetSubject.id,
                    season = episode.seasonNumber,
                    episode = episode.episodeNumber,
                    quality = targetQuality ?: defaultStreamQuality,
                    resourceId = selectedResource?.resourceId,
                    isAniFam = isAniFam,
                    subjectTitle = subject.name,
                    isTvShow = true
                )
                val usableStreams = playInfoResult.streamList.filter { isUsableStreamUrl(it.url) }
                val chosenPref = targetQuality ?: defaultStreamQuality
                val stream = selectStreamByPreference(usableStreams, chosenPref)
                    ?: selectHighestQualityStream(usableStreams)
                    ?: usableStreams.firstOrNull()

                val streamUrl = stream?.url?.takeIf { isUsableStreamUrl(it) } ?: ""
                if (streamUrl.isEmpty()) {
                    safeToast(context, "No stream found for download")
                    return@launch
                }

                val safeTitle = "${subject.name} S${episode.seasonNumber}E${episode.episodeNumber.toString().padStart(2, '0')}"
                val cookies = stream?.cookie ?: ""
                val resolvedSubs = resolveBestSubtitles(episode.seasonNumber, episode.episodeNumber, playInfoResult.subTitleList, currentPlayInfo, currentEpisode)
                startDownload(context, subject, safeTitle, streamUrl, cookies, resolvedSubs, isAniFam, targetQuality = targetQuality)
            } catch (e: Exception) {
                safeToast(context, "Download failed: ${e.message}")
            }
        }
    }

    fun startDownload(
        context: Context,
        subject: MovieSubject,
        safeTitle: String,
        streamUrl: String,
        cookies: String = "",
        subtitles: List<SubtitleItem> = emptyList(),
        isAniFam: Boolean = prefs.isAniFam,
        targetQuality: String? = null
    ) {
        val cleanTitle = safeTitle.replace(Regex("[^a-zA-Z0-9.-]"), "_")
        val isAniFamStream = com.example.data.network.StreamReliabilityHelper.isAniFamStreamUrl(streamUrl, isAniFam)

        if (streamUrl.contains(".m3u8", ignoreCase = true) || streamUrl.contains("/hls/", ignoreCase = true) || isAniFamStream) {
            startHlsDownload(context, subject, cleanTitle, streamUrl, cookies, subtitles, isAniFam, targetQuality = targetQuality)
        } else {
            startDirectMp4Download(context, subject, cleanTitle, streamUrl, cookies, subtitles)
        }
    }

    fun startDirectMp4Download(
        context: Context,
        subject: MovieSubject,
        safeTitle: String,
        streamUrl: String,
        cookies: String = "",
        subtitles: List<SubtitleItem> = emptyList()
    ) {
        if (!isUsableStreamUrl(streamUrl)) {
            safeToast(context, "Download failed: stream unavailable")
            return
        }
        val downloadId = nextInAppDownloadId.incrementAndGet()
        val safeShowName = subject.name.trim().replace(Regex("[^a-zA-Z0-9.-]"), "_")
        val cleanTitle = safeTitle.replace(Regex("[^a-zA-Z0-9.-]"), "_")

        val baseDMXplayDir = getDownloadStorageDir(context)
        val showDir = File(baseDMXplayDir, safeShowName)
        if (!showDir.exists()) showDir.mkdirs()
        val epDir = getEpisodeStorageDir(context, safeShowName, cleanTitle)
        val targetFile = File(epDir, "$cleanTitle.mp4")
        val partFile = File(epDir, "$cleanTitle.mp4.part")
        inAppPartFiles[downloadId] = partFile
        val taskId = "video_${subject.id.ifBlank { cleanTitle }}_${cleanTitle}"
        inAppTaskIds[downloadId] = taskId
        com.example.downloads.AutoResumeDownloadManager.recordVideoTask(
            context = context,
            taskId = taskId,
            title = safeTitle,
            posterUrl = subject.poster,
            streamUrl = streamUrl,
            cookies = cookies,
            subjectId = subject.id,
            isTvShow = subject.isTvShow,
            targetQuality = "",
            partFilePath = partFile.absolutePath
        )

        downloadShowPosterOnce(safeShowName, subject.poster, showDir)
        downloadAllSubtitles(epDir, cleanTitle, subtitles)

        val isCastleHint = subject.id.startsWith("castle_")
        val isAniFamHint = subject.id.startsWith("anifam_")

        val job = viewModelScope.launch(Dispatchers.IO) {
            val currentJob = coroutineContext[Job]
            val client = com.example.data.network.StreamReliabilityHelper.sharedDownloadOkHttpClient

            try {
                val epMatchForRetry = Regex("""_S(\d+)E(\d+)""", RegexOption.IGNORE_CASE).find(safeTitle)
                val retrySe = epMatchForRetry?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val retryEp = epMatchForRetry?.groupValues?.get(2)?.toIntOrNull() ?: 0
                val activeItem = ActiveDownload(
                    id = downloadId,
                    title = safeTitle,
                    progress = 1,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    status = android.app.DownloadManager.STATUS_RUNNING,
                    reason = 0,
                    url = streamUrl,
                    posterUrl = subject.poster,
                    retrySubject = subject,
                    retryCookies = cookies,
                    retrySubtitles = subtitles,
                    retryIsAniFam = isAniFamHint,
                    retrySeason = retrySe,
                    retryEpisode = retryEp,
                    activeConnections = 1
                )
                withContext(Dispatchers.Main) {
                    inAppDownloads = inAppDownloads.filter { it.id != downloadId } + activeItem
                }

                var currentUrl = streamUrl
                var currentCookies = cookies
                var hasTriedFailover = false
                var completed = false
                var lastUiUpdateMs = 0L
                var headerProfile = 0
                var transientAttempts = 0
                val maxTransientAttempts = 5
                var disableRangeResume = false

                while (!completed && currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                    while (pausedInAppDownloads[downloadId] == true && currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                        kotlinx.coroutines.delay(250)
                    }
                    if (currentJob?.isActive != true || isDownloadCancelled(downloadId)) break

                    val headers = com.example.data.network.HlsDownloadHelper.buildHeaders(
                        com.example.data.network.StreamReliabilityHelper.buildStreamRequestHeaders(
                            streamUrl = currentUrl,
                            rawCookie = currentCookies,
                            isAniFam = isAniFamHint,
                            isCastle = isCastleHint,
                            fallbackAttempt = headerProfile
                        )
                    )

                    val existingBytes = if (!disableRangeResume && partFile.exists()) partFile.length() else 0L
                    val reqBuilder = okhttp3.Request.Builder()
                        .url(currentUrl)
                        .headers(headers)
                    if (existingBytes > 0L) {
                        reqBuilder.header("Range", "bytes=$existingBytes-")
                    }

                    var pausedDuringStream = false
                    var shouldRetry = false
                    var lastErr: Exception? = null

                    try {
                        client.newCall(reqBuilder.build()).execute().use { resp ->
                            if ((resp.code == 416 || resp.code == 400) && existingBytes > 0L) {
                                // Stale or mismatched .part offset — reset and retry cleanly from byte 0
                                partFile.delete()
                                disableRangeResume = true
                                shouldRetry = true
                                return@use
                            }
                            if (resp.code in listOf(401, 403, 404, 410, 429) && headerProfile < 3) {
                                headerProfile++
                                shouldRetry = true
                                return@use
                            }
                            if (resp.code in listOf(401, 403, 404, 410) && !hasTriedFailover) {
                                hasTriedFailover = true
                                val fb = com.example.data.network.StreamReliabilityHelper.findSecondaryPlayInfoFailover(
                                    subjectTitle = subject.name,
                                    isTvShow = subject.isTvShow,
                                    season = 1,
                                    episode = 1,
                                    excludeCastle = isCastleHint
                                )
                                val fbStream = fb?.streamList?.firstOrNull {
                                    com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(it.url) &&
                                        !it.url.contains(".m3u8", ignoreCase = true)
                                }
                                if (fbStream != null) {
                                    partFile.delete()
                                    currentUrl = fbStream.url
                                    currentCookies = fbStream.cookie.orEmpty()
                                    headerProfile = 0
                                    disableRangeResume = true
                                    shouldRetry = true
                                    return@use
                                }
                            }
                            if (!resp.isSuccessful) {
                                throw Exception("HTTP ${resp.code} downloading video")
                            }

                            val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                            if (contentType.contains("text/html") || contentType.contains("application/json") || contentType.contains("text/xml") || contentType.contains("text/plain")) {
                                if (headerProfile < 3) {
                                    headerProfile++
                                    shouldRetry = true
                                    return@use
                                }
                                if (!hasTriedFailover) {
                                    hasTriedFailover = true
                                    val epMatch = Regex("""_S(\d+)E(\d+)""", RegexOption.IGNORE_CASE).find(safeTitle)
                                    val seasonNum = epMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1
                                    val epNum = epMatch?.groupValues?.get(2)?.toIntOrNull() ?: 1
                                    val fb = com.example.data.network.StreamReliabilityHelper.findSecondaryPlayInfoFailover(
                                        subjectTitle = subject.name,
                                        isTvShow = subject.isTvShow || epMatch != null,
                                        season = seasonNum,
                                        episode = epNum,
                                        excludeCastle = isCastleHint
                                    )
                                    val fbStream = fb?.streamList?.firstOrNull {
                                        com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(it.url) &&
                                            !it.url.contains(".m3u8", ignoreCase = true)
                                    }
                                    if (fbStream != null) {
                                        partFile.delete()
                                        currentUrl = fbStream.url
                                        currentCookies = fbStream.cookie.orEmpty()
                                        headerProfile = 0
                                        disableRangeResume = true
                                        shouldRetry = true
                                        return@use
                                    }
                                }
                                throw Exception("Server returned error page ($contentType)")
                            }

                            val isPartial = resp.code == 206
                            val body = resp.body ?: throw Exception("Empty response body")
                            val contentLen = body.contentLength()
                            val startOffset = if (isPartial) existingBytes else 0L
                            val totalBytes = if (contentLen > 0L) startOffset + contentLen else 0L

                            if (!isPartial && partFile.exists()) {
                                partFile.delete()
                            }
                            if (!partFile.exists()) {
                                partFile.createNewFile()
                            }

                            var downloadedBytes = startOffset
                            var checkedFirstChunk = isPartial && existingBytes > 0L
                            body.byteStream().use { input ->
                                java.io.FileOutputStream(partFile, isPartial).use { out ->
                                    val buffer = ByteArray(32 * 1024)
                                    while (currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                                        if (pausedInAppDownloads[downloadId] == true) {
                                            pausedDuringStream = true
                                            break
                                        }
                                        val read = input.read(buffer)
                                        if (read == -1) {
                                            completed = true
                                            break
                                        }
                                        if (!checkedFirstChunk) {
                                            checkedFirstChunk = true
                                            val sample = buffer.copyOf(minOf(read, 256))
                                            if (com.example.data.network.HlsDownloadHelper.isLikelyHtmlOrError(sample, contentType)) {
                                                throw Exception("Server returned HTML/error page instead of video")
                                            }
                                        }
                                        out.write(buffer, 0, read)
                                        downloadedBytes += read
                                        transientAttempts = 0

                                        val now = System.currentTimeMillis()
                                        if (now - lastUiUpdateMs >= 300L) {
                                            lastUiUpdateMs = now
                                            val progress = if (totalBytes > 0L) {
                                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(1, 99)
                                            } else {
                                                // Avoid stuck-at-0% when Content-Length is omitted
                                                ((downloadedBytes / (1024L * 1024L)).toInt() % 90 + 5).coerceIn(1, 95)
                                            }
                                            withContext(Dispatchers.Main) {
                                                inAppDownloads = inAppDownloads.map {
                                                    if (it.id == downloadId) {
                                                        it.copy(
                                                            progress = progress,
                                                            downloadedBytes = downloadedBytes,
                                                            totalBytes = if (totalBytes > 0L) totalBytes else downloadedBytes + 10_000_000L
                                                        )
                                                    } else it
                                                }
                                            }
                                        }
                                    }
                                    out.flush()
                                }
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastErr = e
                        transientAttempts++
                        if (transientAttempts <= maxTransientAttempts && currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                            if (headerProfile < 2 && transientAttempts % 2 == 0) headerProfile++
                            shouldRetry = true
                            kotlinx.coroutines.delay(500L * transientAttempts)
                        } else {
                            throw lastErr
                        }
                    }

                    if (pausedDuringStream || shouldRetry) {
                        continue
                    }
                }

                if (completed && currentJob?.isActive == true && !isDownloadCancelled(downloadId) && partFile.exists()) {
                    if (partFile.length() < com.example.data.network.HlsDownloadHelper.MIN_VALID_VIDEO_BYTES) {
                        partFile.delete()
                        throw Exception("Downloaded file too small/unplayable")
                    }
                    if (targetFile.exists()) targetFile.delete()
                    val finalLen = partFile.length()
                    partFile.renameTo(targetFile)
                    inAppTaskIds[downloadId]?.let { tid ->
                        com.example.downloads.AutoResumeDownloadManager.markVideoCompleted(context, tid, targetFile.absolutePath, finalLen)
                    }
                    withContext(Dispatchers.Main) {
                        inAppDownloads = inAppDownloads.filter { it.id != downloadId }
                        scanDownloadedFiles()
                        safeToast(context, "Download complete: $safeTitle")
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                val userCancelled = isDownloadCancelled(downloadId)
                if (userCancelled && partFile.exists()) partFile.delete()
                withContext(Dispatchers.Main) {
                    inAppDownloads = if (userCancelled) {
                        inAppDownloads.filter { it.id != downloadId }
                    } else {
                        inAppDownloads.map {
                            if (it.id == downloadId) {
                                it.copy(
                                    status = android.app.DownloadManager.STATUS_PAUSED,
                                    reason = android.app.DownloadManager.PAUSED_WAITING_TO_RETRY,
                                    activeConnections = 0
                                )
                            } else it
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("DownloadsViewModel", "Direct MP4 download failed for $safeTitle", e)
                // Preserve .part file on network/transient failures so AutoResumeDownloadManager resumes from last byte!
                val msg = e.message.orEmpty()
                val isNetworkFailure = e is java.io.IOException ||
                    msg.contains("timeout", true) ||
                    msg.contains("unable to resolve", true) ||
                    msg.contains("reset", true)
                inAppTaskIds[downloadId]?.let { tid ->
                    com.example.downloads.AutoResumeDownloadManager.markVideoFailed(context, tid, msg.ifBlank { "Download interrupted" })
                }
                val friendlyReason = when {
                    isNetworkFailure -> "Connection lost — tap Retry"
                    msg.isNotBlank() -> msg.take(90)
                    else -> "Stream unavailable"
                }
                withContext(Dispatchers.Main) {
                    inAppDownloads = inAppDownloads.map {
                        if (it.id == downloadId) {
                            it.copy(
                                status = android.app.DownloadManager.STATUS_FAILED,
                                reason = android.app.DownloadManager.ERROR_UNKNOWN,
                                errorReason = friendlyReason,
                                activeConnections = 0
                            )
                        } else it
                    }
                    safeToast(
                        context,
                        if (isNetworkFailure) "Download interrupted — tap Retry or wait to auto-resume"
                        else "Download failed: $friendlyReason",
                        Toast.LENGTH_LONG
                    )
                }
            } finally {
                inAppDownloadJobs.remove(downloadId)
                pausedInAppDownloads.remove(downloadId)
                inAppPartFiles.remove(downloadId)
                inAppTaskIds.remove(downloadId)
            }
        }
        inAppDownloadJobs[downloadId] = job
    }

    fun startHlsDownload(
        context: Context,
        subject: MovieSubject,
        safeTitle: String,
        m3u8Url: String,
        cookies: String = "",
        subtitles: List<SubtitleItem> = emptyList(),
        isAniFam: Boolean = prefs.isAniFam,
        targetQuality: String? = null
    ) {
        if (!isUsableStreamUrl(m3u8Url)) {
            safeToast(context, "Download failed: stream unavailable")
            return
        }
        val downloadId = nextInAppDownloadId.incrementAndGet()
        val safeShowName = subject.name.trim().replace(Regex("[^a-zA-Z0-9.-]"), "_")
        val cleanTitle = safeTitle.replace(Regex("[^a-zA-Z0-9.-]"), "_")

        val baseDMXplayDir = getDownloadStorageDir(context)
        val showDir = File(baseDMXplayDir, safeShowName)
        if (!showDir.exists()) showDir.mkdirs()

        val epDir = File(showDir, cleanTitle)
        if (!epDir.exists()) epDir.mkdirs()

        val targetFile = File(epDir, "$cleanTitle.mp4")
        val partFile = File(epDir, "$cleanTitle.mp4.part")
        inAppPartFiles[downloadId] = partFile

        downloadShowPosterOnce(safeShowName, subject.poster, showDir)
        downloadAllSubtitles(epDir, cleanTitle, subtitles)

        val isAniFamStream = com.example.data.network.StreamReliabilityHelper.isAniFamStreamUrl(m3u8Url, isAniFam)
        val isCastleHint = subject.id.startsWith("castle_")

        val taskId = "hls_${subject.id.ifBlank { cleanTitle }}_${cleanTitle}"
        inAppTaskIds[downloadId] = taskId
        com.example.downloads.AutoResumeDownloadManager.recordVideoTask(
            context = context,
            taskId = taskId,
            title = safeTitle,
            posterUrl = subject.poster,
            streamUrl = m3u8Url,
            cookies = cookies,
            subjectId = subject.id,
            isTvShow = subject.isTvShow,
            targetQuality = targetQuality.orEmpty(),
            partFilePath = partFile.absolutePath
        )

        val job = viewModelScope.launch(Dispatchers.IO) {
            val currentJob = coroutineContext[Job]
            val client = com.example.data.network.StreamReliabilityHelper.sharedDownloadOkHttpClient

            try {
                val epMatchForRetry = Regex("""_S(\d+)E(\d+)""", RegexOption.IGNORE_CASE).find(safeTitle)
                val retrySe = epMatchForRetry?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val retryEp = epMatchForRetry?.groupValues?.get(2)?.toIntOrNull() ?: 0
                val activeItem = ActiveDownload(
                    id = downloadId,
                    title = safeTitle,
                    progress = 1,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    status = android.app.DownloadManager.STATUS_RUNNING,
                    reason = 0,
                    url = m3u8Url,
                    posterUrl = subject.poster,
                    retrySubject = subject,
                    retryCookies = cookies,
                    retrySubtitles = subtitles,
                    retryIsAniFam = isAniFamStream,
                    retryTargetQuality = targetQuality,
                    retrySeason = retrySe,
                    retryEpisode = retryEp,
                    activeConnections = maxConcurrentConnections.coerceIn(1, 16)
                )
                withContext(Dispatchers.Main) {
                    inAppDownloads = inAppDownloads.filter { it.id != downloadId } + activeItem
                }

                var activeM3u8Url = m3u8Url
                var activeCookies = cookies
                var activeIsCastle = isCastleHint
                val (m3u8Content, effectivePlaylistUrl, workingProfile) = try {
                    com.example.data.network.HlsDownloadHelper.fetchTextWithHeaderRotation(
                        client = client,
                        url = activeM3u8Url,
                        rawCookie = activeCookies,
                        isAniFam = isAniFamStream,
                        isCastle = activeIsCastle
                    )
                } catch (primaryErr: Exception) {
                    if (!activeIsCastle && subject.name.isNotBlank()) {
                        val epMatch = Regex("""_S(\d+)E(\d+)""", RegexOption.IGNORE_CASE).find(safeTitle)
                        val seasonNum = epMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1
                        val epNum = epMatch?.groupValues?.get(2)?.toIntOrNull() ?: 1
                        val failover = com.example.data.network.StreamReliabilityHelper.findSecondaryPlayInfoFailover(
                            subjectTitle = subject.name,
                            isTvShow = subject.isTvShow || epMatch != null,
                            season = seasonNum,
                            episode = epNum,
                            excludeCastle = false
                        )
                        val fbStream = failover?.streamList?.firstOrNull { isUsableStreamUrl(it.url) }
                        if (fbStream != null && fbStream.url != activeM3u8Url) {
                            if (!fbStream.url.contains(".m3u8", ignoreCase = true) && !fbStream.url.contains("/hls/", ignoreCase = true)) {
                                withContext(Dispatchers.Main) {
                                    inAppDownloads = inAppDownloads.filter { it.id != downloadId }
                                }
                                startDownload(
                                    context = context,
                                    subject = subject,
                                    safeTitle = safeTitle,
                                    streamUrl = fbStream.url,
                                    cookies = fbStream.cookie ?: "",
                                    subtitles = failover.subTitleList.ifEmpty { subtitles },
                                    isAniFam = false,
                                    targetQuality = targetQuality
                                )
                                return@launch
                            }
                            activeM3u8Url = fbStream.url
                            activeCookies = fbStream.cookie ?: ""
                            activeIsCastle = true
                            com.example.data.network.HlsDownloadHelper.fetchTextWithHeaderRotation(
                                client = client,
                                url = activeM3u8Url,
                                rawCookie = activeCookies,
                                isAniFam = false,
                                isCastle = true
                            )
                        } else {
                            throw primaryErr
                        }
                    } else {
                        throw primaryErr
                    }
                }

                var mediaUrl = effectivePlaylistUrl
                var mediaContent = m3u8Content
                var activeProfile = workingProfile
                var separateAudioPlaylistUrl: String? = null

                if (m3u8Content.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                    val variants = com.example.data.network.HlsDownloadHelper.parseMasterVariants(m3u8Content)
                    val selectedVariant = com.example.data.network.HlsDownloadHelper.selectBestVariant(variants, targetQuality)
                    val variantUri = selectedVariant?.uri ?: m3u8Content.lines().firstOrNull { it.trim().isNotEmpty() && !it.startsWith("#") }
                    if (variantUri != null) {
                        mediaUrl = com.example.data.network.HlsDownloadHelper.resolveUri(effectivePlaylistUrl, variantUri)
                        val (vContent, vUrl, vProfile) = com.example.data.network.HlsDownloadHelper.fetchTextWithHeaderRotation(
                            client = client,
                            url = mediaUrl,
                            rawCookie = activeCookies,
                            isAniFam = if (activeIsCastle) false else isAniFamStream,
                            isCastle = activeIsCastle,
                            preferredAttempt = activeProfile
                        )
                        mediaContent = vContent
                        mediaUrl = vUrl
                        activeProfile = vProfile
                    }
                    // Capture separate audio track URI when master playlist splits video and audio
                    val audioRelUri = com.example.data.network.HlsDownloadHelper.parseAudioRenditionUri(
                        m3u8Content,
                        selectedVariant?.audioGroupId
                    )
                    if (!audioRelUri.isNullOrBlank()) {
                        separateAudioPlaylistUrl = com.example.data.network.HlsDownloadHelper.resolveUri(effectivePlaylistUrl, audioRelUri)
                    }
                }

                val parsed = com.example.data.network.HlsDownloadHelper.parseMediaPlaylist(mediaContent, mediaUrl)
                val segments = parsed.segments
                if (segments.isEmpty()) throw Exception("No video segments found in stream")

                val segHeaders = com.example.data.network.HlsDownloadHelper.buildHeaders(
                    com.example.data.network.StreamReliabilityHelper.buildStreamRequestHeaders(
                        streamUrl = mediaUrl,
                        rawCookie = activeCookies,
                        isAniFam = if (activeIsCastle) false else isAniFamStream,
                        isCastle = activeIsCastle,
                        fallbackAttempt = activeProfile
                    )
                )

                val keyCache = ConcurrentHashMap<String, ByteArray>()
                suspend fun resolveKeyBytes(keyInfo: com.example.data.network.HlsKeyInfo?): ByteArray? {
                    if (keyInfo == null || keyInfo.method != "AES-128" || keyInfo.uri.isNullOrBlank()) return null
                    keyCache[keyInfo.uri]?.let { return it }
                    val keyBytes = com.example.data.network.HlsDownloadHelper.fetchBytesWithRetry(client, keyInfo.uri, segHeaders, maxAttempts = 3)
                        ?: throw Exception("Failed to fetch decryption key")
                    keyCache[keyInfo.uri] = keyBytes
                    return keyBytes
                }

                val maxAllowedConcurrency = maxConcurrentConnections.coerceIn(1, 16)
                val adaptiveConcurrency = java.util.concurrent.atomic.AtomicInteger(maxAllowedConcurrency)
                val cleanStreak = java.util.concurrent.atomic.AtomicInteger(0)
                val totalSegments = segments.size
                if (partFile.exists()) partFile.delete()
                partFile.createNewFile()

                var failedSegmentCount = 0
                val maxAllowedFailed = (totalSegments * 0.04).toInt().coerceAtLeast(2)
                var detectedMpegTs = false
                var checkedContainer = !parsed.initMapUri.isNullOrBlank()

                java.io.FileOutputStream(partFile, true).use { out ->
                    var downloadedBytes = 0L

                    // Write fMP4 init segment (#EXT-X-MAP) if present
                    if (!parsed.initMapUri.isNullOrBlank()) {
                        val initBytes = com.example.data.network.HlsDownloadHelper.fetchBytesWithRetry(client, parsed.initMapUri, segHeaders, maxAttempts = 4)
                            ?: throw Exception("Failed to download stream initialization segment")
                        out.write(initBytes)
                        downloadedBytes += initBytes.size
                    }

                    val completed = ConcurrentHashMap<Int, ByteArray>()
                    val failed = ConcurrentHashMap.newKeySet<Int>()
                    val inFlight = mutableMapOf<Int, kotlinx.coroutines.Deferred<Unit>>()
                    val maxWindow = (maxAllowedConcurrency * 2).coerceIn(maxAllowedConcurrency, 32)
                    var nextToLaunch = 0
                    var nextToWrite = 0
                    val dlStartMs = System.currentTimeMillis()
                    var lastUiUpdateMs = 0L

                    coroutineScope {
                        while (nextToWrite < totalSegments) {
                            while (pausedInAppDownloads[downloadId] == true && currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                                kotlinx.coroutines.delay(300)
                            }
                            if (currentJob?.isActive != true || isDownloadCancelled(downloadId)) {
                                inFlight.values.forEach { it.cancel() }
                                break
                            }

                            val activeCap = adaptiveConcurrency.get().coerceIn(2, maxAllowedConcurrency)
                            while (nextToLaunch < totalSegments && inFlight.size < activeCap && (nextToLaunch - nextToWrite) < maxWindow) {
                                val segIndex = nextToLaunch++
                                val seg = segments[segIndex]
                                inFlight[segIndex] = async(Dispatchers.IO) {
                                    while (pausedInAppDownloads[downloadId] == true && currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                                        kotlinx.coroutines.delay(250)
                                    }
                                    if (currentJob?.isActive != true || isDownloadCancelled(downloadId)) {
                                        return@async
                                    }
                                    val fetchRes = com.example.data.network.HlsDownloadHelper.fetchBytesDetailed(
                                        client = client,
                                        url = seg.uri,
                                        headers = segHeaders,
                                        maxAttempts = 4
                                    )
                                    if (fetchRes.throttled || fetchRes.httpCode == 429 || fetchRes.httpCode == 403 || fetchRes.httpCode == 503) {
                                        cleanStreak.set(0)
                                        val cur = adaptiveConcurrency.get()
                                        if (cur > 2) {
                                            adaptiveConcurrency.compareAndSet(cur, (cur / 2).coerceAtLeast(2))
                                        }
                                    } else if (fetchRes.bytes != null) {
                                        if (cleanStreak.incrementAndGet() >= 12) {
                                            cleanStreak.set(0)
                                            val cur = adaptiveConcurrency.get()
                                            if (cur < maxAllowedConcurrency) {
                                                adaptiveConcurrency.compareAndSet(cur, (cur + 2).coerceAtMost(maxAllowedConcurrency))
                                            }
                                        }
                                    }
                                    val rawBytes = fetchRes.bytes
                                    val finalBytes = if (rawBytes != null && seg.key?.method == "AES-128") {
                                        val keyBytes = resolveKeyBytes(seg.key)
                                            ?: throw Exception("Missing AES-128 decryption key")
                                        com.example.data.network.HlsDownloadHelper.decryptAes128(
                                            rawBytes,
                                            keyBytes,
                                            seg.key.ivBytes,
                                            seg.sequenceNumber
                                        )
                                    } else {
                                        rawBytes
                                    }
                                    if (finalBytes != null && finalBytes.isNotEmpty()) {
                                        completed[segIndex] = finalBytes
                                    } else {
                                        failed.add(segIndex)
                                    }
                                }
                            }

                            var progressed = false
                            while (nextToWrite < totalSegments && (completed.containsKey(nextToWrite) || failed.contains(nextToWrite))) {
                                val writeIdx = nextToWrite
                                inFlight.remove(writeIdx)
                                val segBytes = completed.remove(writeIdx)
                                if (segBytes != null) {
                                    if (!checkedContainer) {
                                        checkedContainer = true
                                        detectedMpegTs = com.example.data.network.HlsDownloadHelper.looksLikeMpegTs(segBytes)
                                    }
                                    out.write(segBytes)
                                    downloadedBytes += segBytes.size
                                } else {
                                    failed.remove(writeIdx)
                                    failedSegmentCount++
                                    if (failedSegmentCount > maxAllowedFailed) {
                                        inFlight.values.forEach { it.cancel() }
                                        throw Exception("Too many failed stream segments ($failedSegmentCount/$totalSegments)")
                                    }
                                }
                                nextToWrite++
                                progressed = true
                            }

                            if (progressed) {
                                val nowMs = System.currentTimeMillis()
                                if (nowMs - lastUiUpdateMs >= 250L || nextToWrite >= totalSegments) {
                                    lastUiUpdateMs = nowMs
                                    com.example.data.network.NetworkSpeedAdvisor.recordThroughput(
                                        downloadedBytes,
                                        (nowMs - dlStartMs).coerceAtLeast(1L)
                                    )
                                    val progressPercent = ((nextToWrite * 100) / totalSegments).coerceIn(1, 99)
                                    val estTotal = if (downloadedBytes > 0L) (downloadedBytes / nextToWrite.coerceAtLeast(1)) * totalSegments else 0L
                                    val curConn = adaptiveConcurrency.get()
                                    withContext(Dispatchers.Main) {
                                        inAppDownloads = inAppDownloads.map {
                                            if (it.id == downloadId) it.copy(
                                                progress = progressPercent,
                                                downloadedBytes = downloadedBytes,
                                                totalBytes = estTotal,
                                                activeConnections = curConn
                                            ) else it
                                        }
                                    }
                                }
                            } else {
                                kotlinx.coroutines.delay(40)
                            }
                        }
                    }
                    out.flush()
                }

                // If master playlist had a separate audio track, fetch it as a sidecar track
                if (!separateAudioPlaylistUrl.isNullOrBlank() && currentJob?.isActive == true && !isDownloadCancelled(downloadId)) {
                    try {
                        val (audioContent, audioUrl, _) = com.example.data.network.HlsDownloadHelper.fetchTextWithHeaderRotation(
                            client = client,
                            url = separateAudioPlaylistUrl,
                            rawCookie = activeCookies,
                            isAniFam = if (activeIsCastle) false else isAniFamStream,
                            isCastle = activeIsCastle,
                            preferredAttempt = activeProfile
                        )
                        val parsedAudio = com.example.data.network.HlsDownloadHelper.parseMediaPlaylist(audioContent, audioUrl)
                        if (parsedAudio.segments.isNotEmpty()) {
                            val audioFile = File(epDir, "${cleanTitle}_audio.m4a")
                            val audioHeaders = com.example.data.network.HlsDownloadHelper.buildHeaders(
                                com.example.data.network.StreamReliabilityHelper.buildStreamRequestHeaders(
                                    streamUrl = audioUrl,
                                    rawCookie = activeCookies,
                                    isAniFam = if (activeIsCastle) false else isAniFamStream,
                                    isCastle = activeIsCastle,
                                    fallbackAttempt = activeProfile
                                )
                            )
                            java.io.FileOutputStream(audioFile, false).use { aOut ->
                                if (!parsedAudio.initMapUri.isNullOrBlank()) {
                                    com.example.data.network.HlsDownloadHelper.fetchBytesWithRetry(client, parsedAudio.initMapUri, audioHeaders, 3)?.let { aOut.write(it) }
                                }
                                for (aSeg in parsedAudio.segments) {
                                    if (currentJob?.isActive != true || isDownloadCancelled(downloadId)) break
                                    val bytes = com.example.data.network.HlsDownloadHelper.fetchBytesWithRetry(client, aSeg.uri, audioHeaders, 2) ?: continue
                                    val dec = if (aSeg.key?.method == "AES-128") {
                                        val kb = resolveKeyBytes(aSeg.key)
                                        if (kb != null) com.example.data.network.HlsDownloadHelper.decryptAes128(bytes, kb, aSeg.key.ivBytes, aSeg.sequenceNumber) else bytes
                                    } else bytes
                                    aOut.write(dec)
                                }
                                aOut.flush()
                            }
                            if (audioFile.exists() && audioFile.length() < 8L * 1024L) {
                                audioFile.delete()
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("DownloadsViewModel", "Separate audio track download skipped: ${e.message}")
                    }
                }

                if (currentJob?.isActive == true && !isDownloadCancelled(downloadId) && partFile.exists()) {
                    if (partFile.length() < com.example.data.network.HlsDownloadHelper.MIN_VALID_VIDEO_BYTES) {
                        partFile.delete()
                        throw Exception("Downloaded file too small/unplayable")
                    }
                    val finalTargetFile = if (detectedMpegTs) File(epDir, "$cleanTitle.ts") else targetFile
                    if (finalTargetFile.exists()) finalTargetFile.delete()
                    val finalLen = partFile.length()
                    partFile.renameTo(finalTargetFile)
                    inAppTaskIds[downloadId]?.let { tid ->
                        com.example.downloads.AutoResumeDownloadManager.markVideoCompleted(context, tid, finalTargetFile.absolutePath, finalLen)
                    }
                    withContext(Dispatchers.Main) {
                        inAppDownloads = inAppDownloads.filter { it.id != downloadId }
                        scanDownloadedFiles()
                        safeToast(context, "Download complete: $safeTitle")
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                val userCancelled = isDownloadCancelled(downloadId)
                if (userCancelled && partFile.exists()) partFile.delete()
                withContext(Dispatchers.Main) {
                    inAppDownloads = if (userCancelled) {
                        inAppDownloads.filter { it.id != downloadId }
                    } else {
                        inAppDownloads.map {
                            if (it.id == downloadId) {
                                it.copy(
                                    status = android.app.DownloadManager.STATUS_PAUSED,
                                    reason = android.app.DownloadManager.PAUSED_WAITING_TO_RETRY,
                                    activeConnections = 0
                                )
                            } else it
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("DownloadsViewModel", "HLS download failed for $safeTitle", e)
                if (partFile.exists()) partFile.delete()
                val msg = e.message.orEmpty().ifBlank { "Stream download failed" }.take(90)
                inAppTaskIds[downloadId]?.let { tid ->
                    com.example.downloads.AutoResumeDownloadManager.markVideoFailed(context, tid, msg)
                }
                withContext(Dispatchers.Main) {
                    inAppDownloads = inAppDownloads.map {
                        if (it.id == downloadId) {
                            it.copy(
                                status = android.app.DownloadManager.STATUS_FAILED,
                                reason = android.app.DownloadManager.ERROR_UNKNOWN,
                                errorReason = msg,
                                activeConnections = 0
                            )
                        } else it
                    }
                    safeToast(context, "Download failed: $msg", Toast.LENGTH_LONG)
                }
            } finally {
                inAppDownloadJobs.remove(downloadId)
                pausedInAppDownloads.remove(downloadId)
                inAppPartFiles.remove(downloadId)
                inAppTaskIds.remove(downloadId)
            }
        }
        inAppDownloadJobs[downloadId] = job
    }

    fun isInAppDownload(id: Long): Boolean =
        inAppDownloadJobs.containsKey(id) || inAppDownloads.any { it.id == id }

    fun isDownloadCancelled(id: Long): Boolean = cancelledDownloadIds.contains(id)

    fun pauseInAppDownload(id: Long) {
        pausedInAppDownloads[id] = true
        inAppTaskIds[id]?.let { tid ->
            com.example.downloads.AutoResumeDownloadManager.markVideoPausedByUser(getApplication(), tid)
        }
        inAppDownloads = inAppDownloads.map {
            if (it.id == id) it.copy(status = android.app.DownloadManager.STATUS_PAUSED, reason = 0) else it
        }
    }

    fun resumeInAppDownload(id: Long) {
        pausedInAppDownloads.remove(id)
        inAppDownloads = inAppDownloads.map {
            if (it.id == id) it.copy(status = android.app.DownloadManager.STATUS_RUNNING, reason = 0) else it
        }
    }

    fun retryInAppDownload(context: Context, failed: ActiveDownload) {
        inAppDownloads = inAppDownloads.filter { it.id != failed.id }
        activeDownloads = activeDownloads.filter { it.id != failed.id }
        val subject = failed.retrySubject ?: MovieSubject(
            id = "retry_${failed.id}",
            name = failed.title,
            poster = failed.posterUrl,
            isTvShow = failed.retrySeason > 0 || failed.retryEpisode > 0
        )
        viewModelScope.launch(Dispatchers.IO) {
            var targetUrl = failed.url
            var targetCookies = failed.retryCookies
            var targetSubs = failed.retrySubtitles
            val isTv = subject.isTvShow || failed.retrySeason > 0 || failed.retryEpisode > 0
            if (subject.id.isNotBlank() && !subject.id.startsWith("retry_") && !subject.id.startsWith("resumed_")) {
                try {
                    val fresh = fetchDownloadPlayInfo(
                        subjectId = subject.id,
                        season = if (isTv) failed.retrySeason.coerceAtLeast(1) else 0,
                        episode = if (isTv) failed.retryEpisode.coerceAtLeast(1) else 0,
                        quality = failed.retryTargetQuality ?: defaultDownloadQuality,
                        resourceId = null,
                        isAniFam = failed.retryIsAniFam,
                        subjectTitle = subject.name,
                        isTvShow = isTv
                    )
                    val usable = fresh.streamList.filter { isUsableStreamUrl(it.url) }
                    val picked = (if (failed.retryTargetQuality != null) selectStreamByPreference(usable, failed.retryTargetQuality) else null)
                        ?: selectHighestQualityStream(usable)
                        ?: usable.firstOrNull()
                    if (picked != null) {
                        targetUrl = picked.url
                        targetCookies = picked.cookie.orEmpty()
                        if (fresh.subTitleList.isNotEmpty()) targetSubs = fresh.subTitleList
                    }
                } catch (_: Exception) {}
            }
            if (targetUrl.isBlank()) {
                safeToast(context, "Could not refresh link for ${failed.title}")
                return@launch
            }
            withContext(Dispatchers.Main) {
                startDownload(
                    context = context,
                    subject = subject,
                    safeTitle = failed.title,
                    streamUrl = targetUrl,
                    cookies = targetCookies,
                    subtitles = targetSubs,
                    isAniFam = failed.retryIsAniFam,
                    targetQuality = failed.retryTargetQuality
                )
            }
        }
    }

    fun markDownloadReplaced(oldId: Long) {
        cancelledDownloadIds.add(oldId)
        activeDownloads = activeDownloads.filter { it.id != oldId }
    }

    fun cancelInAppDownload(id: Long) {
        cancelledDownloadIds.add(id)
        pausedInAppDownloads.remove(id)
        inAppTaskIds.remove(id)?.let { tid ->
            com.example.downloads.AutoResumeDownloadManager.deleteTask(getApplication(), tid)
        }
        inAppDownloadJobs[id]?.cancel()
        inAppDownloadJobs.remove(id)
        try { inAppPartFiles.remove(id)?.delete() } catch (_: Exception) {}
        inAppDownloads = inAppDownloads.filter { it.id != id }
        activeDownloads = activeDownloads.filter { it.id != id }
    }

    fun cancelAnyDownload(context: Context, active: ActiveDownload) {
        val id = active.id
        cancelledDownloadIds.add(id)
        pausedInAppDownloads.remove(id)
        inAppDownloadJobs[id]?.cancel()
        inAppDownloadJobs.remove(id)
        try { inAppPartFiles.remove(id)?.delete() } catch (_: Exception) {}
        inAppDownloads = inAppDownloads.filter { it.id != id }
        activeDownloads = activeDownloads.filter { it.id != id }
        if (id > 0L) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
                    manager?.remove(id)
                } catch (_: Exception) {}
            }
        }
    }

    fun downloadEpisodesBatch(
        context: Context,
        subject: MovieSubject,
        episodes: List<Episode>,
        selectedResource: ResourceDetector?,
        currentPlayInfo: PlayInfo?,
        currentEpisode: Episode?,
        targetQuality: String? = null,
        isAniFam: Boolean = prefs.isAniFam,
        onProgressUpdate: ((Int, Int) -> Unit)? = null
    ) {
        if (episodes.isEmpty()) return

        safeToast(context, "Download started...", Toast.LENGTH_SHORT)
        viewModelScope.launch(Dispatchers.IO) {
            val safeShowName = subject.name.trim().replace(Regex("[^a-zA-Z0-9.-]"), "_")
            val baseDir = getDownloadStorageDir(context)
            val showDir = File(baseDir, safeShowName)
            if (!showDir.exists()) showDir.mkdirs()

            downloadShowPosterOnce(safeShowName, subject.poster, showDir)

            val targetSubject = resolveTargetSubjectForDownload(subject, isAniFam)
            var queuedCount = 0
            for (ep in episodes) {
                try {
                    val playInfoResult = fetchDownloadPlayInfo(
                        subjectId = targetSubject.id,
                        season = ep.seasonNumber,
                        episode = ep.episodeNumber,
                        quality = targetQuality ?: "1080p",
                        resourceId = selectedResource?.resourceId,
                        isAniFam = isAniFam,
                        subjectTitle = subject.name,
                        isTvShow = true
                    )
                    val usableStreams = playInfoResult.streamList.filter { isUsableStreamUrl(it.url) }
                    val stream = (if (targetQuality != null) selectStreamByPreference(usableStreams, targetQuality) else null)
                        ?: selectHighestQualityStream(usableStreams)
                        ?: usableStreams.firstOrNull()
                    val streamUrl = stream?.url?.takeIf { isUsableStreamUrl(it) } ?: ""
                    if (streamUrl.isNotEmpty()) {
                        val safeTitle = "${subject.name} S${ep.seasonNumber}E${ep.episodeNumber.toString().padStart(2, '0')}"
                        val cookies = stream?.cookie ?: ""
                        val resolvedSubs = resolveBestSubtitles(ep.seasonNumber, ep.episodeNumber, playInfoResult.subTitleList, currentPlayInfo, currentEpisode)
                        startDownload(context, subject, safeTitle, streamUrl, cookies, resolvedSubs, isAniFam, targetQuality = targetQuality)
                        queuedCount++
                        withContext(Dispatchers.Main) {
                            onProgressUpdate?.invoke(queuedCount, episodes.size)
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("DownloadsViewModel", "Batch download failed for ep: ${ep.episodeNumber}", e)
                }
            }
        }
    }
}
