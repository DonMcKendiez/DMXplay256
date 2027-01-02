package com.example.data.network

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.data.preferences.PreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class DownloadFormatKind(val id: String, val label: String, val extension: String, val isAudio: Boolean) {
    MP3_128("mp3_128", "MP3 • 128 kbps", "mp3", true),
    MP3_192("mp3_192", "MP3 • 192 kbps", "mp3", true),
    MP3_320("mp3_320", "MP3 • 320 kbps", "mp3", true),
    M4A_BEST("m4a_best", "M4A • Best Audio", "m4a", true),
    MP4_360("mp4_360", "MP4 • 360p (Data Saver)", "mp4", false),
    MP4_480("mp4_480", "MP4 • 480p (SD)", "mp4", false),
    MP4_720("mp4_720", "MP4 • 720p (HD)", "mp4", false),
    MP4_1080("mp4_1080", "MP4 • 1080p (Full HD)", "mp4", false);

    val audioBitrate: String
        get() = when (this) {
            MP3_128 -> "128"
            MP3_192 -> "192"
            else -> "320"
        }

    val videoQuality: String
        get() = when (this) {
            MP4_360 -> "360"
            MP4_480 -> "480"
            MP4_720 -> "720"
            MP4_1080 -> "1080"
            else -> "720"
        }
}

data class YouTubeSearchResult(
    val videoId: String,
    val title: String,
    val channel: String,
    val durationText: String = "",
    val viewCountText: String = "",
    val thumbnailUrl: String = "",
    val url: String = "https://www.youtube.com/watch?v=$videoId",
    val isShort: Boolean = false
)

data class ResolvedMediaStream(
    val directUrl: String,
    val engineLabel: String, // "Cobalt", "yt-dlp", or "Direct"
    val fileName: String = "",
    val extension: String = "mp3",
    val mimeType: String = "audio/mpeg",
    val referer: String? = null,
    val userAgent: String? = null,
    val fallbackUrl: String? = null
)

sealed interface MediaResolveResult {
    data class Success(val stream: ResolvedMediaStream) : MediaResolveResult
    data class NotConfigured(val message: String) : MediaResolveResult
    data class Failed(val message: String) : MediaResolveResult
}

/**
 * Dual-engine YouTube downloader & search adapter:
 * - Primary extractor: self-hosted Cobalt API (compatible with DonMcKendiez/cobalt-youtube)
 * - Fallback extractor: self-hosted yt-dlp FastAPI (compatible with DonMcKendiez/youtube-downloader-ytdlp-api)
 * - Search & suggestions: no-key YouTube InnerTube web API
 */
object YouTubeMediaExtractor {
    private const val TAG = "YtMediaExtractor"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val cobaltFlavorCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val ytdlpSchemaCache = java.util.concurrent.ConcurrentHashMap<String, List<Pair<String, String>>>()

    private const val DEFAULT_WORKER_URL = "https://api.dmxplay.site"

    private val PIPED_INSTANCES = listOf(
        "https://pipedapi.kavin.rocks",
        "https://api.piped.yt",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee"
    )

    private val DEFAULT_INVIDIOUS_INSTANCES = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://invidious.privacyredirect.com",
        "https://yt.artemislena.eu"
    )

    @Volatile
    private var cachedInvidiousInstances: List<String> = emptyList()
    @Volatile
    private var invidiousCacheTimeMs: Long = 0L

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun isValidApiBaseUrl(raw: String?): Boolean {
        val clean = raw?.trim()?.trimEnd('/').orEmpty()
        if (clean.isBlank() || clean.equals("NOT_CONFIGURED", ignoreCase = true)) return false
        val lower = clean.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val blockedHosts = listOf("github.com", "githubusercontent.com", "gitlab.com", "youtube.com", "youtu.be")
        return blockedHosts.none { lower.contains("://$it") || lower.contains("://www.$it") }
    }

    fun isMediaContentType(contentType: String?): Boolean {
        val ct = contentType?.lowercase().orEmpty()
        if (ct.isBlank()) return true // Some CDNs omit Content-Type on binary streams
        if (ct.contains("text/html") || ct.contains("application/json") || ct.contains("text/xml") || ct.contains("application/xml") || ct.contains("text/plain")) {
            return false
        }
        return true
    }

    fun getCobaltBaseUrl(context: Context): String {
        val custom = PreferencesManager(context).customCobaltApiUrl
        if (isValidApiBaseUrl(custom)) return custom.trimEnd('/')
        val fromBuild = runCatching { BuildConfig.COBALT_API_URL.trim() }.getOrDefault("")
        return if (isValidApiBaseUrl(fromBuild)) fromBuild.trimEnd('/') else ""
    }

    fun getYtdlpBaseUrl(context: Context): String {
        val custom = PreferencesManager(context).customYtdlpApiUrl
        if (isValidApiBaseUrl(custom)) return custom.trimEnd('/')
        val fromBuild = runCatching { BuildConfig.YTDLP_API_URL.trim() }.getOrDefault("")
        return if (isValidApiBaseUrl(fromBuild)) fromBuild.trimEnd('/') else ""
    }

    /** Built-in Worker + InnerTube + Piped + Invidious engines are always ready with zero user setup. */
    fun hasAnyExtractorConfigured(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = true

    fun extractVideoId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) return trimmed
        val patterns = listOf(
            Regex("""(?:v=|/videos/|embed/|youtu\.be/|/shorts/|/live/)([a-zA-Z0-9_-]{11})"""),
            Regex("""[?&]v=([a-zA-Z0-9_-]{11})""")
        )
        for (p in patterns) {
            p.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    fun bestThumbnailUrl(videoId: String): String =
        "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"

    fun fallbackThumbnailUrl(videoId: String): String =
        "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    /**
     * Races direct device InnerTube extraction concurrently against the Cloudflare Worker
     * (and any configured Cobalt/yt-dlp server), returning the fastest valid media URL
     * and canceling all losing calls immediately.
     */
    suspend fun resolveMediaStream(
        context: Context,
        videoOrUrl: String,
        format: DownloadFormatKind,
        attemptIndex: Int = 0
    ): MediaResolveResult = withContext(Dispatchers.IO) {
        val cobaltUrl = getCobaltBaseUrl(context)
        val ytdlpUrl = getYtdlpBaseUrl(context)

        val videoId = extractVideoId(videoOrUrl)
        val targetUrl = when {
            videoId != null -> "https://www.youtube.com/watch?v=$videoId"
            videoOrUrl.startsWith("http://", true) || videoOrUrl.startsWith("https://", true) -> videoOrUrl.trim()
            else -> "https://www.youtube.com/watch?v=${videoOrUrl.trim()}"
        }

        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())

        suspend fun raceTasks(
            tasks: List<Pair<String, suspend () -> Result<ResolvedMediaStream>>>,
            timeoutMs: Long
        ): ResolvedMediaStream? {
            if (tasks.isEmpty()) return null
            val channel = Channel<Pair<String, Result<ResolvedMediaStream>>>(capacity = tasks.size)
            var winner: ResolvedMediaStream? = null
            try {
                withTimeoutOrNull(timeoutMs) {
                    coroutineScope {
                        val jobs = tasks.map { (label, runner) ->
                            launch {
                                val res = try {
                                    runner()
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (e: Exception) {
                                    Result.failure(e)
                                }
                                channel.trySend(label to res)
                            }
                        }
                        for (i in tasks.indices) {
                            val (label, res) = channel.receive()
                            if (res.isSuccess) {
                                winner = res.getOrThrow()
                                jobs.forEach { it.cancel() }
                                break
                            }
                            val errMsg = res.exceptionOrNull()?.message.orEmpty().take(80)
                            if (errMsg.isNotBlank()) {
                                errors += "$label: $errMsg"
                                Log.w(TAG, "$label race failed (attempt=${attemptIndex + 1}): $errMsg")
                            }
                        }
                    }
                }
            } finally {
                channel.close()
            }
            return winner
        }

        // Phase 1: Race direct device InnerTube profiles + Worker + optional custom servers concurrently
        val primaryRace = mutableListOf<Pair<String, suspend () -> Result<ResolvedMediaStream>>>()
        if (videoId != null) {
            primaryRace += "Direct" to { tryInnerTubeRace(videoId, format, clientOffset = attemptIndex) }
        }
        primaryRace += "Worker" to { tryWorkerResolver(targetUrl, videoId, format) }
        if (cobaltUrl.isNotBlank()) {
            primaryRace += "Cobalt" to { tryCobalt(cobaltUrl, targetUrl, format) }
        }
        if (ytdlpUrl.isNotBlank()) {
            primaryRace += "yt-dlp" to { tryYtdlp(ytdlpUrl, targetUrl, format) }
        }

        raceTasks(primaryRace, timeoutMs = 8_500L)?.let { winner ->
            return@withContext MediaResolveResult.Success(winner)
        }

        // Phase 2: Fast parallel fallback across Piped & Invidious pools only if Phase 1 failed
        if (videoId != null) {
            val fallbackRace = listOf<Pair<String, suspend () -> Result<ResolvedMediaStream>>>(
                "Piped" to { tryPipedInstances(videoId, format, instanceOffset = attemptIndex) },
                "Invidious" to { tryInvidiousInstances(videoId, format, instanceOffset = attemptIndex) }
            )
            raceTasks(fallbackRace, timeoutMs = 6_500L)?.let { winner ->
                return@withContext MediaResolveResult.Success(winner)
            }
        }

        val summary = errors.take(2).joinToString(" | ")
            .ifBlank { "All stream engines timed out. Check your connection and retry." }
        MediaResolveResult.Failed(summary)
    }

    private fun tryWorkerResolver(
        targetUrl: String,
        videoId: String?,
        format: DownloadFormatKind
    ): Result<ResolvedMediaStream> {
        val shortClient = client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .build()
        val payload = JSONObject().apply {
            put("url", targetUrl)
            if (!videoId.isNullOrBlank()) put("videoId", videoId)
            put("downloadMode", if (format.isAudio) "audio" else "auto")
            put("audioFormat", if (format == DownloadFormatKind.M4A_BEST) "best" else "mp3")
            put("audioBitrate", format.audioBitrate)
            put("videoQuality", format.videoQuality)
            put("filenameStyle", "pretty")
            put("youtubeVideoCodec", "h264")
        }
        val req = Request.Builder()
            .url("$DEFAULT_WORKER_URL/api/cobalt")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("User-Agent", "DMXplay/4.9 (Android; Cobalt-v10)")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .build()
        var lastErr = "No stream URL"
        val outcome = runCatching {
            shortClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    lastErr = "HTTP ${resp.code}"
                    return@use null
                }
                val json = JSONObject(raw)
                val status = json.optString("status", "")
                if (status == "tunnel" || status == "redirect" || status == "stream" || json.optBoolean("ok", false)) {
                    val rawDirect = json.optString("directUrl", "")
                    val rawTunnel = json.optString("tunnelUrl", "").ifBlank { json.optString("url", "") }
                    val directAbs = if (rawDirect.startsWith("/")) "$DEFAULT_WORKER_URL$rawDirect" else rawDirect
                    val tunnelAbs = if (rawTunnel.startsWith("/")) "$DEFAULT_WORKER_URL$rawTunnel" else rawTunnel
                    val finalUrl = tunnelAbs.ifBlank { directAbs }
                    val altUrl = directAbs.takeIf { it.startsWith("http") && it != finalUrl }
                    if (finalUrl.startsWith("http")) {
                        val ext = json.optString("extension", format.extension).ifBlank { format.extension }
                        val mime = json.optString(
                            "mimeType",
                            if (format.isAudio) (if (ext == "m4a") "audio/mp4" else "audio/mpeg") else "video/mp4"
                        )
                        val title = json.optString("title", "")
                            .ifBlank { json.optString("filename", "").substringBeforeLast('.') }
                        return@use ResolvedMediaStream(
                            directUrl = finalUrl,
                            engineLabel = json.optString("engine", "Cobalt Edge").ifBlank { "Cobalt Edge" },
                            fileName = title,
                            extension = ext,
                            mimeType = mime,
                            userAgent = json.optString("userAgent").takeIf { it.isNotBlank() },
                            fallbackUrl = altUrl
                        )
                    }
                } else if (status == "picker") {
                    val pickerArr = json.optJSONArray("picker")
                    val firstUrl = pickerArr?.optJSONObject(0)?.optString("url", "").orEmpty()
                    if (firstUrl.startsWith("http")) {
                        return@use ResolvedMediaStream(
                            directUrl = firstUrl,
                            engineLabel = "Cobalt Edge",
                            fileName = json.optString("filename", "").substringBeforeLast('.'),
                            extension = format.extension,
                            mimeType = if (format.isAudio) "audio/mpeg" else "video/mp4"
                        )
                    }
                }
                lastErr = parseErrorDetail(raw).ifBlank { "No stream URL" }
                null
            }
        }.getOrElse { e ->
            lastErr = e.message.orEmpty().ifBlank { "Worker timeout" }
            null
        }
        return if (outcome != null) Result.success(outcome) else Result.failure(IllegalStateException(lastErr))
    }

    private data class InnerTubeClientProfile(
        val name: String,
        val version: String,
        val userAgent: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null
    )

    private suspend fun tryInnerTubeRace(
        videoId: String,
        format: DownloadFormatKind,
        clientOffset: Int = 0
    ): Result<ResolvedMediaStream> {
        val baseClients = listOf(
            InnerTubeClientProfile(
                name = "ANDROID_VR",
                version = "1.65.10",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "12"
            ),
            InnerTubeClientProfile(
                name = "IOS",
                version = "20.11.6",
                userAgent = "com.google.ios.youtube/20.11.6 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iOS",
                osVersion = "18.2.0.22C152"
            ),
            InnerTubeClientProfile(
                name = "ANDROID",
                version = "19.29.37",
                userAgent = "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip",
                osName = "Android",
                osVersion = "14"
            ),
            InnerTubeClientProfile(
                name = "MWEB",
                version = "2.20260205.04.01",
                userAgent = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
            ),
            InnerTubeClientProfile(
                name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                version = "2.0",
                userAgent = DESKTOP_UA
            )
        )
        val rot = if (clientOffset > 0) clientOffset % baseClients.size else 0
        val clients = baseClients.drop(rot) + baseClients.take(rot)
        val targetH = format.videoQuality.toIntOrNull() ?: 720
        val shortClient = client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(5500, TimeUnit.MILLISECONDS)
            .build()

        val channel = Channel<ResolvedMediaStream?>(capacity = clients.size)
        var winner: ResolvedMediaStream? = null
        try {
            withTimeoutOrNull(6_000L) {
                coroutineScope {
                    val jobs = clients.take(4).map { prof ->
                        launch {
                            val res = try {
                                val clientObj = JSONObject()
                                    .put("clientName", prof.name)
                                    .put("clientVersion", prof.version)
                                    .put("hl", "en")
                                    .put("gl", "US")
                                prof.deviceMake?.let { clientObj.put("deviceMake", it) }
                                prof.deviceModel?.let { clientObj.put("deviceModel", it) }
                                prof.osName?.let { clientObj.put("osName", it) }
                                prof.osVersion?.let { clientObj.put("osVersion", it) }
                                val ctx = JSONObject().put("client", clientObj)
                                if (prof.name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER") {
                                    ctx.put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))
                                }
                                val payload = JSONObject()
                                    .put("context", ctx)
                                    .put("videoId", videoId)
                                    .put("contentCheckOk", true)
                                    .put("racyCheckOk", true)
                                val req = Request.Builder()
                                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                                    .header("User-Agent", prof.userAgent)
                                    .header("Content-Type", "application/json")
                                    .header("X-YouTube-Client-Version", prof.version)
                                    .post(payload.toString().toRequestBody(JSON_TYPE))
                                    .build()
                                shortClient.newCall(req).execute().use { resp ->
                                    if (!resp.isSuccessful) return@use null
                                    val root = JSONObject(resp.body?.string().orEmpty())
                                    val streamingData = root.optJSONObject("streamingData") ?: return@use null
                                    val title = root.optJSONObject("videoDetails")?.optString("title", "").orEmpty()
                                    val pool = JSONArray()
                                    streamingData.optJSONArray("formats")?.let { arr ->
                                        for (i in 0 until arr.length()) pool.put(arr.get(i))
                                    }
                                    if (format.isAudio) {
                                        streamingData.optJSONArray("adaptiveFormats")?.let { arr ->
                                            for (i in 0 until arr.length()) pool.put(arr.get(i))
                                        }
                                    }
                                    var bestUrl: String? = null
                                    var bestMime = if (format.isAudio) "audio/mp4" else "video/mp4"
                                    var bestExt = if (format.isAudio) "m4a" else "mp4"
                                    var bestScore = -1
                                    for (i in 0 until pool.length()) {
                                        val f = pool.optJSONObject(i) ?: continue
                                        val direct = f.optString("url", "").takeIf { it.startsWith("http") } ?: continue
                                        val mime = f.optString("mimeType", "").lowercase()
                                        val height = f.optInt("height", 0)
                                        val bitrate = f.optInt("bitrate", 0)
                                        if (format.isAudio) {
                                            if (mime.startsWith("audio/")) {
                                                val score = (if (mime.contains("mp4")) 500_000 else 0) + bitrate
                                                if (score > bestScore) {
                                                    bestScore = score
                                                    bestUrl = direct
                                                    bestMime = mime.substringBefore(';')
                                                    bestExt = if (mime.contains("webm")) "webm" else "m4a"
                                                }
                                            }
                                        } else if (mime.startsWith("video/mp4") && (f.has("audioQuality") || f.optString("mimeType", "").contains("mp4a"))) {
                                            val fit = if (height in 1..targetH) height * 1000 else (10_000 - kotlin.math.abs(height - targetH))
                                            if (fit > bestScore) {
                                                bestScore = fit
                                                bestUrl = direct
                                                bestMime = "video/mp4"
                                                bestExt = "mp4"
                                            }
                                        }
                                    }
                                    bestUrl?.let { url ->
                                        val tunnelFallback = "$DEFAULT_WORKER_URL/api/yt/tunnel?url=${URLEncoder.encode(url, "UTF-8")}&ua=${URLEncoder.encode(prof.userAgent, "UTF-8")}"
                                        ResolvedMediaStream(
                                            directUrl = url,
                                            engineLabel = "Direct (${prof.name.lowercase()})",
                                            fileName = title,
                                            extension = bestExt,
                                            mimeType = bestMime,
                                            userAgent = prof.userAgent,
                                            fallbackUrl = tunnelFallback
                                        )
                                    }
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                null
                            }
                            channel.trySend(res)
                        }
                    }
                    repeat(clients.take(4).size) {
                        val candidate = channel.receive()
                        if (candidate != null) {
                            winner = candidate
                            jobs.forEach { it.cancel() }
                            return@coroutineScope
                        }
                    }
                }
            }
        } finally {
            channel.close()
        }
        return if (winner != null) Result.success(winner!!)
        else Result.failure(IllegalStateException("No direct stream returned"))
    }

    private fun tryPipedInstances(
        videoId: String,
        format: DownloadFormatKind,
        instanceOffset: Int = 0
    ): Result<ResolvedMediaStream> {
        val rot = if (instanceOffset > 0) instanceOffset % PIPED_INSTANCES.size else 0
        val pool = PIPED_INSTANCES.drop(rot) + PIPED_INSTANCES.take(rot)
        val targetH = format.videoQuality.toIntOrNull() ?: 720
        val shortClient = client.newBuilder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
        var lastErr = "Piped unavailable"
        for (base in pool) {
            try {
                val req = Request.Builder()
                    .url("$base/streams/$videoId")
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .get()
                    .build()
                shortClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastErr = "HTTP ${resp.code}"
                        return@use
                    }
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val title = root.optString("title", "")
                    if (format.isAudio) {
                        val audioArr = root.optJSONArray("audioStreams") ?: return@use
                        var bestUrl: String? = null
                        var bestScore = -1
                        var bestMime = "audio/mp4"
                        var bestExt = "m4a"
                        for (i in 0 until audioArr.length()) {
                            val s = audioArr.optJSONObject(i) ?: continue
                            val u = s.optString("url", "").takeIf { it.startsWith("http") } ?: continue
                            val mime = s.optString("mimeType", "").lowercase()
                            val br = s.optInt("bitrate", 0)
                            val score = (if (mime.contains("mp4") || mime.contains("m4a")) 500_000 else 0) + br
                            if (score > bestScore) {
                                bestScore = score
                                bestUrl = u
                                bestMime = mime.ifBlank { "audio/mp4" }
                                bestExt = if (mime.contains("webm")) "webm" else "m4a"
                            }
                        }
                        if (bestUrl != null) {
                            return Result.success(
                                ResolvedMediaStream(
                                    directUrl = bestUrl,
                                    engineLabel = "Piped",
                                    fileName = title,
                                    extension = bestExt,
                                    mimeType = bestMime
                                )
                            )
                        }
                    } else {
                        val videoArr = root.optJSONArray("videoStreams") ?: return@use
                        var bestUrl: String? = null
                        var bestScore = -1
                        for (i in 0 until videoArr.length()) {
                            val s = videoArr.optJSONObject(i) ?: continue
                            if (s.optBoolean("videoOnly", false)) continue
                            val u = s.optString("url", "").takeIf { it.startsWith("http") } ?: continue
                            val mime = s.optString("mimeType", "").lowercase()
                            val h = s.optInt("height", 0)
                            val isMp4 = mime.contains("mp4") || s.optString("format", "").contains("MPEG_4", true)
                            val score = (if (isMp4) 100_000 else 0) +
                                (if (h in 1..targetH) h * 10 else (5_000 - kotlin.math.abs(h - targetH)))
                            if (score > bestScore) {
                                bestScore = score
                                bestUrl = u
                            }
                        }
                        if (bestUrl != null) {
                            return Result.success(
                                ResolvedMediaStream(
                                    directUrl = bestUrl,
                                    engineLabel = "Piped",
                                    fileName = title,
                                    extension = "mp4",
                                    mimeType = "video/mp4"
                                )
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastErr = e.message ?: "error"
            }
        }
        return Result.failure(IllegalStateException(lastErr))
    }

    private fun getInvidiousPool(): List<String> {
        val now = System.currentTimeMillis()
        if (cachedInvidiousInstances.isNotEmpty() && now - invidiousCacheTimeMs < 30 * 60_000L) {
            return cachedInvidiousInstances
        }
        val discovered = mutableListOf<String>()
        try {
            val probe = client.newBuilder().callTimeout(7, TimeUnit.SECONDS).build()
            val req = Request.Builder()
                .url("https://api.invidious.io/instances.json?sort_by=type,users")
                .header("Accept", "application/json")
                .get()
                .build()
            probe.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    for (i in 0 until arr.length()) {
                        if (discovered.size >= 6) break
                        val pair = arr.optJSONArray(i) ?: continue
                        val meta = pair.optJSONObject(1) ?: continue
                        if (meta.optString("type") == "https" && meta.optBoolean("api", false)) {
                            val uri = meta.optString("uri", "").trimEnd('/')
                            if (uri.startsWith("https://")) discovered.add(uri)
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        val merged = (discovered + DEFAULT_INVIDIOUS_INSTANCES).distinct()
        cachedInvidiousInstances = merged
        invidiousCacheTimeMs = now
        return merged
    }

    private fun tryInvidiousInstances(
        videoId: String,
        format: DownloadFormatKind,
        instanceOffset: Int = 0
    ): Result<ResolvedMediaStream> {
        val basePool = getInvidiousPool()
        val rot = if (instanceOffset > 0 && basePool.isNotEmpty()) instanceOffset % basePool.size else 0
        val pool = basePool.drop(rot) + basePool.take(rot)
        val targetH = format.videoQuality.toIntOrNull() ?: 720
        val shortClient = client.newBuilder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
        var lastErr = "Invidious unavailable"
        for (base in pool.take(3)) {
            try {
                val req = Request.Builder()
                    .url("$base/api/v1/videos/$videoId")
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .get()
                    .build()
                shortClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastErr = "HTTP ${resp.code}"
                        return@use
                    }
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val title = root.optString("title", "")
                    if (format.isAudio) {
                        val adapt = root.optJSONArray("adaptiveFormats") ?: JSONArray()
                        var bestUrl: String? = null
                        var bestScore = -1
                        var bestExt = "m4a"
                        var bestMime = "audio/mp4"
                        for (i in 0 until adapt.length()) {
                            val f = adapt.optJSONObject(i) ?: continue
                            val type = f.optString("type", "").lowercase()
                            if (!type.startsWith("audio/")) continue
                            val u = f.optString("url", "").takeIf { it.startsWith("http") } ?: continue
                            val br = f.optString("bitrate", "0").toIntOrNull() ?: 0
                            val score = (if (type.contains("mp4")) 500_000 else 0) + br
                            if (score > bestScore) {
                                bestScore = score
                                bestUrl = u
                                bestMime = type.substringBefore(';')
                                bestExt = if (type.contains("webm")) "webm" else "m4a"
                            }
                        }
                        if (bestUrl != null) {
                            return Result.success(
                                ResolvedMediaStream(
                                    directUrl = bestUrl,
                                    engineLabel = "Invidious",
                                    fileName = title,
                                    extension = bestExt,
                                    mimeType = bestMime
                                )
                            )
                        }
                    } else {
                        val fmts = root.optJSONArray("formatStreams") ?: JSONArray()
                        var bestUrl: String? = null
                        var bestScore = -1
                        for (i in 0 until fmts.length()) {
                            val f = fmts.optJSONObject(i) ?: continue
                            val type = f.optString("type", "").lowercase()
                            if (!type.contains("mp4")) continue
                            val u = f.optString("url", "").takeIf { it.startsWith("http") } ?: continue
                            val qLabel = f.optString("qualityLabel", f.optString("resolution", "360"))
                            val h = Regex("(\\d{3,4})").find(qLabel)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 360
                            val score = if (h in 1..targetH) h * 10 else (5_000 - kotlin.math.abs(h - targetH))
                            if (score > bestScore) {
                                bestScore = score
                                bestUrl = u
                            }
                        }
                        if (bestUrl != null) {
                            return Result.success(
                                ResolvedMediaStream(
                                    directUrl = bestUrl,
                                    engineLabel = "Invidious",
                                    fileName = title,
                                    extension = "mp4",
                                    mimeType = "video/mp4"
                                )
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastErr = e.message ?: "error"
            }
        }
        return Result.failure(IllegalStateException(lastErr))
    }

    private fun parseErrorDetail(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return try {
            val obj = JSONObject(rawBody)
            val errObj = obj.optJSONObject("error")
            val code = errObj?.optString("code").orEmpty()
            val ctx = errObj?.optJSONObject("context")?.toString().orEmpty()
            val text = obj.optString("text").ifBlank { obj.optString("message") }.ifBlank { obj.optString("detail") }
            listOf(code, text, ctx).filter { it.isNotBlank() }.joinToString(" ").take(140)
        } catch (_: Exception) {
            rawBody.replace(Regex("\\s+"), " ").trim().take(120)
        }
    }

    private fun tryCobalt(
        baseUrl: String,
        targetUrl: String,
        format: DownloadFormatKind
    ): Result<ResolvedMediaStream> {
        val defaultOrder = listOf("v10_minimal", "v10_full", "v7_json")
        val cached = cobaltFlavorCache[baseUrl]
        val attempts = if (cached != null) listOf(cached) + defaultOrder.filter { it != cached } else defaultOrder
        var lastError = "Cobalt request failed"

        for (flavor in attempts) {
            try {
                val isV7 = flavor == "v7_json"
                val endpoint = if (isV7) "$baseUrl/api/json" else "$baseUrl/"
                val cobaltAudioFmt = when {
                    format == DownloadFormatKind.M4A_BEST -> "best"
                    else -> "mp3"
                }
                val body = JSONObject().apply {
                    put("url", targetUrl)
                    when (flavor) {
                        "v10_minimal" -> {
                            put("downloadMode", if (format.isAudio) "audio" else "auto")
                            if (format.isAudio) {
                                put("audioFormat", cobaltAudioFmt)
                            } else {
                                put("videoQuality", format.videoQuality)
                            }
                        }
                        "v10_full" -> {
                            put("downloadMode", if (format.isAudio) "audio" else "auto")
                            if (format.isAudio) {
                                put("audioFormat", cobaltAudioFmt)
                                put("audioBitrate", format.audioBitrate)
                            } else {
                                put("videoQuality", format.videoQuality)
                                put("filenameStyle", "pretty")
                            }
                        }
                        else -> { // v7_json
                            put("vCodec", "h264")
                            put("vQuality", format.videoQuality)
                            put("aFormat", cobaltAudioFmt)
                            put("isAudioOnly", format.isAudio)
                            put("isTTFullAudio", true)
                            put("dubLang", false)
                        }
                    }
                }

                val req = Request.Builder()
                    .url(endpoint)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .post(body.toString().toRequestBody(JSON_TYPE))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val detail = parseErrorDetail(raw)
                        lastError = if (detail.isNotBlank()) "Cobalt HTTP ${resp.code} ($flavor): $detail"
                        else "Cobalt HTTP ${resp.code} ($flavor)"
                        Log.w(TAG, lastError)
                        // Continue trying alternate schema on 400/404/405/415/422
                        if (resp.code in listOf(400, 404, 405, 415, 422)) return@use
                        return Result.failure(IllegalStateException(lastError))
                    }
                    val json = JSONObject(raw)
                    val status = json.optString("status", "")
                    when (status) {
                        "tunnel", "redirect", "stream" -> {
                            val rawUrl = json.optString("url", "")
                            val url = if (rawUrl.startsWith("/")) "$baseUrl$rawUrl" else rawUrl
                            if (url.startsWith("http")) {
                                cobaltFlavorCache[baseUrl] = flavor
                                return Result.success(
                                    ResolvedMediaStream(
                                        directUrl = url,
                                        engineLabel = "Cobalt",
                                        fileName = json.optString("filename", ""),
                                        extension = format.extension,
                                        mimeType = if (format.isAudio) "audio/${if (format.extension == "m4a") "mp4" else "mpeg"}" else "video/mp4"
                                    )
                                )
                            } else {
                                lastError = "Cobalt returned empty URL ($flavor)"
                            }
                        }
                        "picker" -> {
                            val pick = json.optJSONArray("picker")?.optJSONObject(0)
                            val rawPick = pick?.optString("url", "").orEmpty().ifBlank { json.optString("audio", "") }
                            val pickUrl = if (rawPick.startsWith("/")) "$baseUrl$rawPick" else rawPick
                            if (pickUrl.startsWith("http")) {
                                cobaltFlavorCache[baseUrl] = flavor
                                return Result.success(
                                    ResolvedMediaStream(
                                        directUrl = pickUrl,
                                        engineLabel = "Cobalt",
                                        extension = format.extension,
                                        mimeType = if (format.isAudio) "audio/mpeg" else "video/mp4"
                                    )
                                )
                            } else {
                                lastError = "Cobalt picker had no media URL"
                            }
                        }
                        else -> {
                            val detail = parseErrorDetail(raw).ifBlank { "status=$status" }
                            lastError = "Cobalt error ($flavor): $detail"
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = "Cobalt ($flavor): ${e.message}"
            }
        }
        return Result.failure(IllegalStateException(lastError))
    }

    private fun discoverYtdlpOpenApiRoutes(baseUrl: String): List<Pair<String, String>> {
        ytdlpSchemaCache[baseUrl]?.let { return it }
        val discovered = mutableListOf<Pair<String, String>>()
        try {
            val probeClient = client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
            val req = Request.Builder()
                .url("$baseUrl/openapi.json")
                .header("Accept", "application/json")
                .get()
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val root = JSONObject(resp.body?.string().orEmpty())
                val paths = root.optJSONObject("paths") ?: return@use
                val keywords = listOf("download", "audio", "video", "extract", "stream", "resolve", "yt", "media", "info", "url")
                val keys = paths.keys()
                while (keys.hasNext()) {
                    val path = keys.next()
                    if (path.contains("health", true) || path.contains("docs", true) || path.contains("openapi", true)) continue
                    val lowerPath = path.lowercase()
                    if (lowerPath == "/" || keywords.any { lowerPath.contains(it) }) {
                        val spec = paths.optJSONObject(path) ?: continue
                        if (spec.has("post")) discovered.add("POST" to path)
                        if (spec.has("get")) discovered.add("GET" to path)
                    }
                }
            }
        } catch (_: Exception) {}
        val prioritized = discovered.sortedBy { (_, path) ->
            when {
                path.contains("download", true) -> 0
                path.contains("extract", true) -> 1
                path.contains("stream", true) || path.contains("resolve", true) -> 2
                path.contains("audio", true) || path.contains("video", true) -> 3
                else -> 4
            }
        }.distinct()
        ytdlpSchemaCache[baseUrl] = prioritized
        return prioritized
    }

    private fun buildYtdlpRequest(
        baseUrl: String,
        method: String,
        path: String,
        targetUrl: String,
        encUrl: String,
        format: DownloadFormatKind,
        fmtParam: String,
        qualityParam: String
    ): Request {
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return if (method == "POST") {
            Request.Builder()
                .url("$baseUrl$cleanPath")
                .header("Accept", "application/json,*/*")
                .header("Content-Type", "application/json")
                .post(
                    JSONObject().apply {
                        put("url", targetUrl)
                        put("format", fmtParam)
                        put("type", if (format.isAudio) "audio" else "video")
                        put("quality", qualityParam)
                        put("audio_only", format.isAudio)
                    }.toString().toRequestBody(JSON_TYPE)
                )
                .build()
        } else {
            val sep = if (cleanPath.contains("?")) "&" else "?"
            Request.Builder()
                .url("$baseUrl$cleanPath${sep}url=$encUrl&format=$fmtParam&quality=$qualityParam&audio_only=${format.isAudio}&type=${if (format.isAudio) "audio" else "video"}")
                .header("Accept", "application/json,*/*")
                .get()
                .build()
        }
    }

    private fun tryYtdlp(
        baseUrl: String,
        targetUrl: String,
        format: DownloadFormatKind
    ): Result<ResolvedMediaStream> {
        val encUrl = URLEncoder.encode(targetUrl, "UTF-8")
        val fmtParam = if (format.isAudio) format.extension else "mp4"
        val qualityParam = if (format.isAudio) format.audioBitrate else format.videoQuality

        val discovered = discoverYtdlpOpenApiRoutes(baseUrl)
        val staticFallbacks = listOf(
            "POST" to "/download",
            "POST" to "/api/download",
            "GET" to "/api/download",
            "GET" to "/download",
            "POST" to "/extract",
            "POST" to "/api/extract",
            "GET" to "/extract",
            "GET" to "/api/extract",
            "GET" to if (format.isAudio) "/audio" else "/video",
            "GET" to if (format.isAudio) "/api/audio" else "/api/video",
            "POST" to if (format.isAudio) "/audio" else "/video",
            "GET" to "/stream",
            "GET" to "/api/stream",
            "GET" to "/resolve",
            "GET" to "/api/resolve",
            "GET" to "/get-url",
            "GET" to "/yt-dlp",
            "GET" to "/api/info",
            "GET" to "/info",
            "POST" to "/"
        )
        val routeQueue = (discovered + staticFallbacks).distinct()

        val shortYtdlp = client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
        var lastErr = "No compatible yt-dlp response"
        for ((method, path) in routeQueue.take(6)) {
            val label = "$method $path"
            val req = buildYtdlpRequest(baseUrl, method, path, targetUrl, encUrl, format, fmtParam, qualityParam)
            try {
                shortYtdlp.newCall(req).execute().use { resp ->
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (!resp.isSuccessful) {
                        val detail = if (resp.code == 422 || resp.code == 400) parseErrorDetail(resp.body?.string().orEmpty()) else ""
                        lastErr = if (detail.isNotBlank()) "$label HTTP ${resp.code}: $detail" else "$label HTTP ${resp.code}"
                        return@use
                    }
                    if (contentType.startsWith("audio/") || contentType.startsWith("video/") || contentType.contains("octet-stream")) {
                        return Result.success(
                            ResolvedMediaStream(
                                directUrl = req.url.toString(),
                                engineLabel = "yt-dlp",
                                extension = format.extension,
                                mimeType = if (format.isAudio) "audio/mpeg" else "video/mp4"
                            )
                        )
                    }
                    val raw = resp.body?.string().orEmpty()
                    val json = JSONObject(raw)
                    val rawDirect = extractBestYtdlpUrl(json, format)
                    val direct = if (rawDirect != null && rawDirect.startsWith("/")) "$baseUrl$rawDirect" else rawDirect
                    if (direct != null && direct.startsWith("http")) {
                        return Result.success(
                            ResolvedMediaStream(
                                directUrl = direct,
                                engineLabel = "yt-dlp",
                                fileName = json.optString("title", ""),
                                extension = format.extension,
                                mimeType = if (format.isAudio) "audio/${if (format.extension == "m4a") "mp4" else "mpeg"}" else "video/mp4"
                            )
                        )
                    }
                    lastErr = "$label returned no direct URL"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastErr = "$label: ${e.message}"
            }
        }
        return Result.failure(IllegalStateException(lastErr))
    }

    private fun extractBestYtdlpUrl(json: JSONObject, format: DownloadFormatKind): String? {
        for (key in listOf("download_url", "downloadUrl", "audio_url", "video_url", "stream_url", "url")) {
            val candidate = json.optString(key, "").takeIf { it.startsWith("http") || it.startsWith("/") }
            if (candidate != null) {
                if (key == "audio_url" && format.isAudio) return candidate
                if (key == "video_url" && !format.isAudio) return candidate
                if (key != "audio_url" && key != "video_url") return candidate
            }
        }
        val formats = json.optJSONArray("formats") ?: return null
        val targetH = format.videoQuality.toIntOrNull() ?: 720
        var bestUrl: String? = null
        var bestScore = -1
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val u = f.optString("url", "").takeIf { it.startsWith("http") } ?: continue
            val vcodec = f.optString("vcodec", "")
            val acodec = f.optString("acodec", "")
            val height = f.optInt("height", 0)
            val abr = f.optDouble("abr", 0.0).toInt()
            val score = if (format.isAudio) {
                if (vcodec == "none" || acodec != "none") 1000 + abr else abr
            } else {
                val hasBoth = vcodec != "none" && acodec != "none"
                val heightFit = if (height in 1..targetH) height else 0
                (if (hasBoth) 2000 else 0) + heightFit
            }
            if (score > bestScore) {
                bestScore = score
                bestUrl = u
            }
        }
        return bestUrl
    }

    suspend fun searchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        return@withContext try {
            val enc = URLEncoder.encode(clean, "UTF-8")
            val req = Request.Builder()
                .url("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=$enc")
                .header("User-Agent", DESKTOP_UA)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONArray(resp.body?.string().orEmpty())
                val items = arr.optJSONArray(1) ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until minOf(items.length(), 8)) {
                        items.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun searchYouTubeShorts(query: String, limit: Int = 20): List<YouTubeSearchResult> =
        searchYouTubeVideos(
            query = if (query.contains("short", true)) query else "$query #shorts",
            limit = limit,
            searchType = "shorts"
        ).map { it.copy(isShort = true, url = "https://www.youtube.com/shorts/${it.videoId}") }

    suspend fun searchYouTubeVideos(
        query: String,
        limit: Int = 20,
        searchType: String = "video"
    ): List<YouTubeSearchResult> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) return@withContext emptyList()
            val isShortsQuery = searchType.equals("short", true) || searchType.equals("shorts", true)

            // 1. Primary: Cloudflare Worker normalized YouTube search proxy
            tryWorkerSearch(clean, limit, searchType)?.takeIf { it.isNotEmpty() }?.let {
                return@withContext it.distinctBy { item -> item.videoId }.take(limit)
            }

            // 2. Fallback: Refreshed multi-profile local InnerTube search
            val clients = listOf(
                Triple("WEB", "2.20260205.04.01", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"),
                Triple("MWEB", "2.20260205.04.01", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"),
                Triple("ANDROID", "19.29.37", "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip")
            )
            for ((clientName, clientVersion, ua) in clients) {
                try {
                    val payload = JSONObject().apply {
                        put(
                            "context",
                            JSONObject().put(
                                "client",
                                JSONObject()
                                    .put("clientName", clientName)
                                    .put("clientVersion", clientVersion)
                                    .put("hl", "en")
                                    .put("gl", "US")
                            )
                        )
                        put("query", clean)
                        when {
                            isShortsQuery -> put("params", "EgIYAQ%3D%3D")
                            searchType.equals("nollywood", true) -> put("params", "EgIYAg%3D%3D")
                        }
                    }
                    val req = Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                        .header("User-Agent", ua)
                        .header("Content-Type", "application/json")
                        .header("Origin", "https://www.youtube.com")
                        .header("Referer", "https://www.youtube.com/")
                        .post(payload.toString().toRequestBody(JSON_TYPE))
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val out = mutableListOf<YouTubeSearchResult>()
                        collectVideoRenderers(root, out, limit, isShortsQuery)
                        if (out.isNotEmpty()) {
                            return@withContext out.distinctBy { it.videoId }.take(limit)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "InnerTube search ($clientName) failed: ${e.message}")
                }
            }

            // 3. Fallback: Piped public API search
            tryPipedSearch(clean, limit, isShortsQuery)?.takeIf { it.isNotEmpty() }?.let {
                return@withContext it.distinctBy { item -> item.videoId }.take(limit)
            }

            // 4. Fallback: Invidious public API search
            tryInvidiousSearch(clean, limit, isShortsQuery)?.takeIf { it.isNotEmpty() }?.let {
                return@withContext it.distinctBy { item -> item.videoId }.take(limit)
            }

            emptyList()
        }

    private fun tryWorkerSearch(query: String, limit: Int, searchType: String): List<YouTubeSearchResult>? {
        return try {
            val encQ = URLEncoder.encode(query, "UTF-8")
            val encType = URLEncoder.encode(searchType, "UTF-8")
            val shortClient = client.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()
            val req = Request.Builder()
                .url("$DEFAULT_WORKER_URL/api/yt/search?q=$encQ&limit=$limit&type=$encType")
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .get()
                .build()
            shortClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return null
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val vid = obj.optString("videoId", "")
                        val title = obj.optString("title", "")
                        if (vid.isBlank() || title.isBlank()) continue
                        add(
                            YouTubeSearchResult(
                                videoId = vid,
                                title = title,
                                channel = obj.optString("channel", "YouTube"),
                                durationText = obj.optString("durationText", ""),
                                viewCountText = obj.optString("viewCountText", ""),
                                thumbnailUrl = obj.optString("thumbnailUrl", fallbackThumbnailUrl(vid))
                                    .ifBlank { fallbackThumbnailUrl(vid) },
                                url = obj.optString("url", "https://www.youtube.com/watch?v=$vid"),
                                isShort = obj.optBoolean("isShort", false)
                            )
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Worker YT search failed: ${e.message}")
            null
        }
    }

    private fun tryPipedSearch(query: String, limit: Int, isShorts: Boolean): List<YouTubeSearchResult>? {
        val encQ = URLEncoder.encode(query, "UTF-8")
        val shortClient = client.newBuilder().callTimeout(9, TimeUnit.SECONDS).build()
        for (base in PIPED_INSTANCES) {
            try {
                val req = Request.Builder()
                    .url("$base/search?q=$encQ&filter=videos")
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .get()
                    .build()
                shortClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return@use
                    val out = buildList {
                        for (i in 0 until items.length()) {
                            if (size >= limit) break
                            val obj = items.optJSONObject(i) ?: continue
                            val urlPath = obj.optString("url", "")
                            val vid = extractVideoId(urlPath) ?: continue
                            val title = obj.optString("title", "")
                            if (title.isBlank()) continue
                            val durSec = obj.optLong("duration", 0L)
                            val durText = if (durSec > 0) formatDurationSeconds(durSec) else ""
                            add(
                                YouTubeSearchResult(
                                    videoId = vid,
                                    title = title,
                                    channel = obj.optString("uploaderName", "YouTube"),
                                    durationText = durText,
                                    viewCountText = formatCompactViews(obj.optLong("views", 0L)),
                                    thumbnailUrl = obj.optString("thumbnail", fallbackThumbnailUrl(vid))
                                        .ifBlank { fallbackThumbnailUrl(vid) },
                                    url = if (isShorts) "https://www.youtube.com/shorts/$vid" else "https://www.youtube.com/watch?v=$vid",
                                    isShort = isShorts || obj.optBoolean("isShort", false)
                                )
                            )
                        }
                    }
                    if (out.isNotEmpty()) return out
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {}
        }
        return null
    }

    private fun tryInvidiousSearch(query: String, limit: Int, isShorts: Boolean): List<YouTubeSearchResult>? {
        val encQ = URLEncoder.encode(query, "UTF-8")
        val shortClient = client.newBuilder().callTimeout(9, TimeUnit.SECONDS).build()
        for (base in getInvidiousPool().take(4)) {
            try {
                val req = Request.Builder()
                    .url("$base/api/v1/search?q=$encQ&type=video")
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .get()
                    .build()
                shortClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val out = buildList {
                        for (i in 0 until arr.length()) {
                            if (size >= limit) break
                            val obj = arr.optJSONObject(i) ?: continue
                            val vid = obj.optString("videoId", "")
                            val title = obj.optString("title", "")
                            if (vid.isBlank() || title.isBlank()) continue
                            val thumbs = obj.optJSONArray("videoThumbnails")
                            val thumb = thumbs?.optJSONObject(0)?.optString("url", "")
                                ?.takeIf { it.startsWith("http") } ?: fallbackThumbnailUrl(vid)
                            val durSec = obj.optLong("lengthSeconds", 0L)
                            add(
                                YouTubeSearchResult(
                                    videoId = vid,
                                    title = title,
                                    channel = obj.optString("author", "YouTube"),
                                    durationText = if (durSec > 0) formatDurationSeconds(durSec) else "",
                                    viewCountText = formatCompactViews(obj.optLong("viewCount", 0L)),
                                    thumbnailUrl = thumb,
                                    url = if (isShorts) "https://www.youtube.com/shorts/$vid" else "https://www.youtube.com/watch?v=$vid",
                                    isShort = isShorts
                                )
                            )
                        }
                    }
                    if (out.isNotEmpty()) return out
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {}
        }
        return null
    }

    private fun formatDurationSeconds(sec: Long): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
    }

    private fun formatCompactViews(views: Long): String = when {
        views >= 1_000_000L -> String.format("%.1fM views", views / 1_000_000.0)
        views >= 1_000L -> String.format("%.0fK views", views / 1_000.0)
        views > 0L -> "$views views"
        else -> ""
    }

    private fun collectVideoRenderers(
        node: Any?,
        out: MutableList<YouTubeSearchResult>,
        limit: Int,
        defaultShort: Boolean = false
    ) {
        if (out.size >= limit || node == null) return
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer")
                if (vr != null) {
                    val videoId = vr.optString("videoId", "")
                    val title = readText(vr.optJSONObject("title"))
                    if (videoId.isNotBlank() && title.isNotBlank()) {
                        val channel = readText(vr.optJSONObject("ownerText"))
                            .ifBlank { readText(vr.optJSONObject("longBylineText")) }
                        val duration = readText(vr.optJSONObject("lengthText"))
                        val views = readText(vr.optJSONObject("shortViewCountText"))
                            .ifBlank { readText(vr.optJSONObject("viewCountText")) }
                        val thumbArr = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        val thumb = thumbArr?.optJSONObject(thumbArr.length() - 1)?.optString("url", "")
                            ?.takeIf { it.startsWith("http") } ?: fallbackThumbnailUrl(videoId)
                        out.add(
                            YouTubeSearchResult(
                                videoId = videoId,
                                title = title,
                                channel = channel,
                                durationText = duration,
                                viewCountText = views,
                                thumbnailUrl = thumb,
                                isShort = defaultShort || title.contains("#short", true)
                            )
                        )
                    }
                }
                val reel = node.optJSONObject("reelItemRenderer")
                if (reel != null && out.size < limit) {
                    val videoId = reel.optString("videoId", "")
                    val title = readText(reel.optJSONObject("headline")).ifBlank { "Short Video" }
                    if (videoId.isNotBlank()) {
                        out.add(
                            YouTubeSearchResult(
                                videoId = videoId,
                                title = title,
                                channel = "YouTube Shorts",
                                durationText = "Short",
                                viewCountText = readText(reel.optJSONObject("viewCountText")),
                                thumbnailUrl = fallbackThumbnailUrl(videoId),
                                url = "https://www.youtube.com/shorts/$videoId",
                                isShort = true
                            )
                        )
                    }
                }
                val lockup = node.optJSONObject("shortsLockupViewModel")
                if (lockup != null && out.size < limit) {
                    val entityId = lockup.optString("entityId", "")
                    val videoId = Regex("([a-zA-Z0-9_-]{11})$").find(entityId)?.groupValues?.getOrNull(1).orEmpty()
                    if (videoId.isNotBlank()) {
                        val meta = lockup.optJSONObject("overlayMetadata")
                        val title = meta?.optJSONObject("primaryText")?.optString("content", "")
                            ?.ifBlank { lockup.optString("accessibilityText", "Short Video") }
                            ?.ifBlank { "Short Video" } ?: "Short Video"
                        val views = meta?.optJSONObject("secondaryText")?.optString("content", "").orEmpty()
                        out.add(
                            YouTubeSearchResult(
                                videoId = videoId,
                                title = title,
                                channel = "YouTube Shorts",
                                durationText = "Short",
                                viewCountText = views,
                                thumbnailUrl = fallbackThumbnailUrl(videoId),
                                url = "https://www.youtube.com/shorts/$videoId",
                                isShort = true
                            )
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    val k = keys.next()
                    collectVideoRenderers(node.opt(k), out, limit, defaultShort)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectVideoRenderers(node.opt(i), out, limit, defaultShort)
                }
            }
        }
    }

    private fun readText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText", "")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
            }
        }
    }

    fun isYouTubeUrl(text: String): Boolean {
        val trimmed = text.trim()
        val u = Uri.parse(trimmed)
        val host = u.host?.lowercase().orEmpty()
        return host.contains("youtube.com") || host.contains("youtu.be") ||
            trimmed.contains("music.youtube.com", ignoreCase = true)
    }
}
