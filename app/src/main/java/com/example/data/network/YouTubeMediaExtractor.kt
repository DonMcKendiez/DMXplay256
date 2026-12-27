package com.example.data.network

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.data.preferences.PreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val url: String = "https://www.youtube.com/watch?v=$videoId"
)

data class ResolvedMediaStream(
    val directUrl: String,
    val engineLabel: String, // "Cobalt", "yt-dlp", or "Direct"
    val fileName: String = "",
    val extension: String = "mp3",
    val mimeType: String = "audio/mpeg",
    val referer: String? = null,
    val userAgent: String? = null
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

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(28, TimeUnit.SECONDS)
            .callTimeout(32, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun getCobaltBaseUrl(context: Context): String {
        val custom = PreferencesManager(context).customCobaltApiUrl
        if (custom.startsWith("http://", true) || custom.startsWith("https://", true)) {
            return custom.trimEnd('/')
        }
        val fromBuild = runCatching { BuildConfig.COBALT_API_URL.trim() }.getOrDefault("")
        return if (
            fromBuild.isNotBlank() &&
            !fromBuild.equals("NOT_CONFIGURED", ignoreCase = true) &&
            (fromBuild.startsWith("http://", true) || fromBuild.startsWith("https://", true))
        ) {
            fromBuild.trimEnd('/')
        } else ""
    }

    fun getYtdlpBaseUrl(context: Context): String {
        val custom = PreferencesManager(context).customYtdlpApiUrl
        if (custom.startsWith("http://", true) || custom.startsWith("https://", true)) {
            return custom.trimEnd('/')
        }
        val fromBuild = runCatching { BuildConfig.YTDLP_API_URL.trim() }.getOrDefault("")
        return if (
            fromBuild.isNotBlank() &&
            !fromBuild.equals("NOT_CONFIGURED", ignoreCase = true) &&
            (fromBuild.startsWith("http://", true) || fromBuild.startsWith("https://", true))
        ) {
            fromBuild.trimEnd('/')
        } else ""
    }

    fun hasAnyExtractorConfigured(context: Context): Boolean =
        getCobaltBaseUrl(context).isNotBlank() || getYtdlpBaseUrl(context).isNotBlank()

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

    suspend fun testExtractorEndpoint(rawUrl: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val clean = rawUrl.trim().trimEnd('/')
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) {
            return@withContext false to "Enter a valid http:// or https:// URL."
        }
        return@withContext try {
            val req = Request.Builder()
                .url(clean)
                .header("Accept", "application/json,*/*")
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code in 200..405) {
                    true to "Reachable (HTTP ${resp.code})"
                } else {
                    false to "Server responded HTTP ${resp.code}"
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            false to (e.message ?: "Connection failed")
        }
    }

    /**
     * Resolves a direct downloadable audio/video stream URL using Cobalt first,
     * falling back to yt-dlp API, and finally attempting a best-effort direct
     * InnerTube progressive lookup so non-ciphered links can still download.
     */
    suspend fun resolveMediaStream(
        context: Context,
        videoOrUrl: String,
        format: DownloadFormatKind
    ): MediaResolveResult = withContext(Dispatchers.IO) {
        val cobaltUrl = getCobaltBaseUrl(context)
        val ytdlpUrl = getYtdlpBaseUrl(context)

        val targetUrl = if (videoOrUrl.startsWith("http://", true) || videoOrUrl.startsWith("https://", true)) {
            videoOrUrl.trim()
        } else {
            val id = extractVideoId(videoOrUrl) ?: videoOrUrl.trim()
            "https://www.youtube.com/watch?v=$id"
        }

        var lastError = ""

        // 1. Primary: Cobalt API (v10/v11 JSON spec)
        if (cobaltUrl.isNotBlank()) {
            val cobaltRes = tryCobalt(cobaltUrl, targetUrl, format)
            if (cobaltRes.isSuccess) {
                return@withContext MediaResolveResult.Success(cobaltRes.getOrThrow())
            }
            lastError = cobaltRes.exceptionOrNull()?.message.orEmpty()
            Log.w(TAG, "Cobalt primary extractor failed, trying yt-dlp fallback: $lastError")
        }

        // 2. Fallback: yt-dlp FastAPI adapter
        if (ytdlpUrl.isNotBlank()) {
            val ytdlpRes = tryYtdlp(ytdlpUrl, targetUrl, format)
            if (ytdlpRes.isSuccess) {
                return@withContext MediaResolveResult.Success(ytdlpRes.getOrThrow())
            }
            val ytErr = ytdlpRes.exceptionOrNull()?.message.orEmpty()
            lastError = if (lastError.isNotBlank()) "$lastError | yt-dlp: $ytErr" else ytErr
            Log.w(TAG, "yt-dlp fallback failed: $ytErr")
        }

        // 3. Best-effort no-key direct InnerTube progressive fallback (non-ciphered formats)
        val videoId = extractVideoId(targetUrl)
        if (videoId != null) {
            val directRes = tryInnerTubeProgressive(videoId, format)
            if (directRes.isSuccess) {
                return@withContext MediaResolveResult.Success(directRes.getOrThrow())
            }
            val dErr = directRes.exceptionOrNull()?.message.orEmpty()
            Log.w(TAG, "Direct InnerTube fallback unavailable: $dErr")
        }

        if (cobaltUrl.isBlank() && ytdlpUrl.isBlank()) {
            return@withContext MediaResolveResult.NotConfigured(
                "Add your Cobalt or yt-dlp API URL in Downloader Settings (API tune icon) for full MP3/1080p downloads."
            )
        }

        MediaResolveResult.Failed(lastError.ifBlank { "Unable to extract stream from configured downloaders." })
    }

    private fun tryInnerTubeProgressive(
        videoId: String,
        format: DownloadFormatKind
    ): Result<ResolvedMediaStream> {
        val clients = listOf(
            Triple("ANDROID", "19.29.37", "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip"),
            Triple("IOS", "19.29.1", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X;)"),
            Triple("TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", DESKTOP_UA)
        )
        val targetH = format.videoQuality.toIntOrNull() ?: 720
        for ((name, ver, ua) in clients) {
            try {
                val clientObj = JSONObject()
                    .put("clientName", name)
                    .put("clientVersion", ver)
                    .put("hl", "en")
                    .put("gl", "US")
                val payload = JSONObject()
                    .put("context", JSONObject().put("client", clientObj))
                    .put("videoId", videoId)
                    .put("contentCheckOk", true)
                    .put("racyCheckOk", true)
                val req = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("User-Agent", ua)
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_TYPE))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val streamingData = root.optJSONObject("streamingData") ?: return@use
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
                        } else if (mime.startsWith("video/mp4") && f.has("audioQuality")) {
                            val fit = if (height in 1..targetH) height * 1000 else (10_000 - kotlin.math.abs(height - targetH))
                            if (fit > bestScore) {
                                bestScore = fit
                                bestUrl = direct
                                bestMime = "video/mp4"
                                bestExt = "mp4"
                            }
                        }
                    }
                    if (bestUrl != null) {
                        return Result.success(
                            ResolvedMediaStream(
                                directUrl = bestUrl,
                                engineLabel = "Direct",
                                fileName = title,
                                extension = bestExt,
                                mimeType = bestMime,
                                userAgent = ua
                            )
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {}
        }
        return Result.failure(IllegalStateException("No unencrypted progressive YouTube stream available"))
    }

    private fun tryCobalt(
        baseUrl: String,
        targetUrl: String,
        format: DownloadFormatKind
    ): Result<ResolvedMediaStream> {
        return try {
            val body = JSONObject().apply {
                put("url", targetUrl)
                put("downloadMode", if (format.isAudio) "audio" else "auto")
                if (format.isAudio) {
                    put("audioFormat", if (format == DownloadFormatKind.M4A_BEST) "m4a" else "mp3")
                    put("audioBitrate", format.audioBitrate)
                } else {
                    put("videoQuality", format.videoQuality)
                    put("filenameStyle", "pretty")
                }
            }

            val req = Request.Builder()
                .url("$baseUrl/")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException("Cobalt HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                val status = json.optString("status", "")
                when (status) {
                    "tunnel", "redirect", "stream" -> {
                        val url = json.optString("url", "")
                        if (url.startsWith("http")) {
                            Result.success(
                                ResolvedMediaStream(
                                    directUrl = url,
                                    engineLabel = "Cobalt",
                                    fileName = json.optString("filename", ""),
                                    extension = format.extension,
                                    mimeType = if (format.isAudio) "audio/${if (format.extension == "m4a") "mp4" else "mpeg"}" else "video/mp4"
                                )
                            )
                        } else Result.failure(IllegalStateException("Cobalt returned empty URL"))
                    }
                    "picker" -> {
                        val pick = json.optJSONArray("picker")?.optJSONObject(0)
                        val pickUrl = pick?.optString("url", "") ?: json.optString("audio", "")
                        if (pickUrl.startsWith("http")) {
                            Result.success(
                                ResolvedMediaStream(
                                    directUrl = pickUrl,
                                    engineLabel = "Cobalt",
                                    extension = format.extension,
                                    mimeType = if (format.isAudio) "audio/mpeg" else "video/mp4"
                                )
                            )
                        } else Result.failure(IllegalStateException("Cobalt picker had no media URL"))
                    }
                    else -> {
                        val err = json.optJSONObject("error")?.optString("code", status)
                            ?: json.optString("text", "status=$status")
                        Result.failure(IllegalStateException("Cobalt error: $err"))
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun tryYtdlp(
        baseUrl: String,
        targetUrl: String,
        format: DownloadFormatKind
    ): Result<ResolvedMediaStream> {
        // Probe common FastAPI yt-dlp wrapper endpoints used by youtube-downloader-ytdlp-api
        val encUrl = URLEncoder.encode(targetUrl, "UTF-8")
        val fmtParam = if (format.isAudio) format.extension else "mp4"
        val qualityParam = if (format.isAudio) format.audioBitrate else format.videoQuality

        val candidates: List<Pair<String, Request>> = listOf(
            "POST /download" to Request.Builder()
                .url("$baseUrl/download")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(
                    JSONObject().apply {
                        put("url", targetUrl)
                        put("format", fmtParam)
                        put("quality", qualityParam)
                        put("audio_only", format.isAudio)
                    }.toString().toRequestBody(JSON_TYPE)
                )
                .build(),
            "POST /api/download" to Request.Builder()
                .url("$baseUrl/api/download")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(
                    JSONObject().apply {
                        put("url", targetUrl)
                        put("type", if (format.isAudio) "audio" else "video")
                        put("format", fmtParam)
                        put("quality", qualityParam)
                    }.toString().toRequestBody(JSON_TYPE)
                )
                .build(),
            "GET /api/download" to Request.Builder()
                .url("$baseUrl/api/download?url=$encUrl&format=$fmtParam&quality=$qualityParam&audio_only=${format.isAudio}")
                .header("Accept", "application/json,*/*")
                .get()
                .build(),
            "POST /extract" to Request.Builder()
                .url("$baseUrl/extract")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(
                    JSONObject().apply {
                        put("url", targetUrl)
                        put("format", fmtParam)
                        put("quality", qualityParam)
                    }.toString().toRequestBody(JSON_TYPE)
                )
                .build(),
            "GET /api/info" to Request.Builder()
                .url("$baseUrl/api/info?url=$encUrl&format=$fmtParam&quality=$qualityParam")
                .header("Accept", "application/json")
                .get()
                .build(),
            "GET /info" to Request.Builder()
                .url("$baseUrl/info?url=$encUrl")
                .header("Accept", "application/json")
                .get()
                .build()
        )

        var lastErr = "No compatible yt-dlp response"
        for ((label, req) in candidates) {
            try {
                client.newCall(req).execute().use { resp ->
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (!resp.isSuccessful) {
                        lastErr = "$label HTTP ${resp.code}"
                        return@use
                    }
                    // If endpoint streams binary directly, use its URL directly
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
                    val direct = extractBestYtdlpUrl(json, format)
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
            val candidate = json.optString(key, "").takeIf { it.startsWith("http") }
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

    suspend fun searchYouTubeVideos(query: String, limit: Int = 20): List<YouTubeSearchResult> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) return@withContext emptyList()
            val clients = listOf(
                Triple("WEB", "2.20250301.00.00", DESKTOP_UA),
                Triple("MWEB", "2.20250301.00.00", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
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
                    }
                    val req = Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                        .header("User-Agent", ua)
                        .header("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody(JSON_TYPE))
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val out = mutableListOf<YouTubeSearchResult>()
                        collectVideoRenderers(root, out, limit)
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
            emptyList()
        }

    private fun collectVideoRenderers(node: Any?, out: MutableList<YouTubeSearchResult>, limit: Int) {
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
                                thumbnailUrl = thumb
                            )
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    val k = keys.next()
                    collectVideoRenderers(node.opt(k), out, limit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectVideoRenderers(node.opt(i), out, limit)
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
        val u = Uri.parse(text.trim())
        val host = u.host?.lowercase().orEmpty()
        return host.contains("youtube.com") || host.contains("youtu.be")
    }
}
