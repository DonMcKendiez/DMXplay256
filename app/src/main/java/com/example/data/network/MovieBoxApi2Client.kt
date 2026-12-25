package com.example.data.network

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Optional upstream adapter for self-hosted DonMcKendiez/Moviebox-API-2
 * (FastAPI v2.0.0 fork of walterwhite-69/Moviebox-API).
 *
 * Also provides Edge-Cache-Cookie, URLPrefix, and CloudFront-Policy decoding
 * used directly by MovieBoxLocalRouter even when no external server is configured.
 */
object MovieBoxApi2Client {
    private const val TAG = "MovieBoxApi2Client"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    data class Api2StreamResult(
        val streams: List<Map<String, Any?>>,
        val captions: List<Map<String, Any?>>,
        val signCookie: String
    )

    fun configuredBaseUrl(): String {
        val raw = try {
            BuildConfig.MOVIEBOX_API_2_URL.trim()
        } catch (_: Exception) {
            ""
        }
        if (raw.isBlank() || raw.equals("NOT_CONFIGURED", ignoreCase = true)) return ""
        val clean = raw.trimEnd('/')
        return if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
            clean
        } else {
            ""
        }
    }

    fun configuredSpunUrl(): String {
        val raw = try {
            BuildConfig.SPUN_MOVIEBOX_API_URL.trim()
        } catch (_: Exception) {
            ""
        }
        if (raw.isBlank() || raw.equals("NOT_CONFIGURED", ignoreCase = true)) return ""
        val clean = raw.trimEnd('/')
        return if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
            clean
        } else {
            ""
        }
    }

    fun isSpunConfigured(): Boolean = configuredSpunUrl().isNotBlank()

    fun isConfigured(): Boolean = configuredBaseUrl().isNotBlank()

    fun isAnyRelayConfigured(): Boolean = isSpunConfigured() || isConfigured()

    /**
     * Decodes playable manifest/prefix URLs embedded in MovieBox Edge-Cache-Cookie,
     * URLPrefix=..., or CloudFront-Policy=... signed cookies.
     */
    fun decodeSignedPolicyCookieUrl(cookie: String): String? {
        if (cookie.isBlank()) return null

        // 1. Edge-Cache-Cookie / URLPrefix (case-insensitive)
        val prefixMatch = Regex("""(?i)(?:URLPrefix|urlprefix)=([A-Za-z0-9+/=_-]+)""").find(cookie)
        if (prefixMatch != null) {
            val decoded = decodeBase64Flexible(prefixMatch.groupValues[1])
            if (!decoded.isNullOrBlank() && (decoded.startsWith("http://") || decoded.startsWith("https://"))) {
                val clean = decoded.trim().removeSuffix("*")
                return if (clean.endsWith(".m3u8", ignoreCase = true) ||
                    clean.endsWith(".mpd", ignoreCase = true) ||
                    clean.endsWith(".mp4", ignoreCase = true)
                ) {
                    clean
                } else {
                    val normalizedBase = if (clean.endsWith("/")) clean else "$clean/"
                    val manifest = if (normalizedBase.contains("/dash/", ignoreCase = true)) "index.mpd" else "index.m3u8"
                    "$normalizedBase$manifest"
                }
            }
        }

        // 2. CloudFront-Policy JSON statement extraction
        val cfMatch = Regex("""(?i)CloudFront-Policy=([A-Za-z0-9+/_=~-]+)""").find(cookie)
        if (cfMatch != null) {
            val rawCf = cfMatch.groupValues[1]
                .replace('-', '+')
                .replace('_', '=')
                .replace('~', '/')
            val policyJson = decodeBase64Flexible(rawCf)
            if (!policyJson.isNullOrBlank() && policyJson.trimStart().startsWith("{")) {
                try {
                    val obj = JSONObject(policyJson)
                    val stmt = obj.optJSONArray("Statement")?.optJSONObject(0)
                    val resource = stmt?.optString("Resource", "").orEmpty().trim()
                    if (resource.startsWith("http://") || resource.startsWith("https://")) {
                        val cleaned = resource.substringBefore('*')
                        if (cleaned.endsWith(".m3u8", ignoreCase = true) ||
                            cleaned.endsWith(".mpd", ignoreCase = true) ||
                            cleaned.endsWith(".mp4", ignoreCase = true)
                        ) {
                            return cleaned
                        }
                        if (resource.contains('*')) {
                            val normalizedBase = if (cleaned.endsWith("/")) cleaned else "$cleaned/"
                            val manifest = if (normalizedBase.contains("/dash/", ignoreCase = true)) "index.mpd" else "index.m3u8"
                            return "$normalizedBase$manifest"
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        return null
    }

    private fun decodeBase64Flexible(encoded: String): String? {
        val cleaned = encoded.trim()
        if (cleaned.isEmpty()) return null
        val normalized = cleaned.replace('-', '+').replace('_', '/')
        val pad = (4 - normalized.length % 4) % 4
        val padded = normalized + "=".repeat(pad)
        return try {
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            String(bytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Queries an optional byspun/spun-moviebox-api (or DMXplay Cloudflare Worker) endpoint first.
     * Supports /api/moviebox/play?id=&se=&ep= and /api/stream/{id}?se=&ep=.
     */
    fun fetchFromSpunWorker(
        subjectId: String,
        season: Int,
        episode: Int,
        isMovie: Boolean
    ): Api2StreamResult? {
        val base = configuredSpunUrl()
        if (base.isBlank() || subjectId.isBlank()) return null
        val se = if (isMovie) 0 else season.coerceAtLeast(1)
        val ep = if (isMovie) 0 else episode.coerceAtLeast(1)
        val encodedId = java.net.URLEncoder.encode(subjectId, "UTF-8")
        val candidateUrls = listOf(
            "$base/api/moviebox/play?id=$encodedId&se=$se&ep=$ep",
            "$base/api/stream/$encodedId?se=$se&ep=$ep",
            "$base/play?id=$encodedId&se=$se&ep=$ep"
        )
        for (url in candidateUrls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay-Android/4.9")
                    .build()
                val bodyStr = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use ""
                    resp.body?.string().orEmpty()
                }
                if (bodyStr.isNotBlank() && bodyStr.trimStart().startsWith("{")) {
                    val parsed = parseRelayPayload(bodyStr, base, subjectId, se, ep, fetchFallbackCaptions = false)
                    if (parsed != null) return parsed
                }
            } catch (e: Exception) {
                Log.w(TAG, "SPUN relay probe failed for $url: ${e.message}")
            }
        }
        return null
    }

    /**
     * Queries Moviebox-API-2:
     *   GET /api/stream/{subjectId}?se={se}&ep={ep}
     *   GET /api/stream/{subjectId}/captions?se={se}&ep={ep}
     */
    fun fetchStreamAndCaptions(
        subjectId: String,
        season: Int,
        episode: Int,
        isMovie: Boolean
    ): Api2StreamResult? {
        val base = configuredBaseUrl()
        if (base.isBlank() || subjectId.isBlank()) return null

        val se = if (isMovie) 0 else season.coerceAtLeast(1)
        val ep = if (isMovie) 0 else episode.coerceAtLeast(1)
        val streamUrl = "$base/api/stream/${java.net.URLEncoder.encode(subjectId, "UTF-8")}?se=$se&ep=$ep"

        return try {
            val req = Request.Builder()
                .url(streamUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay-Android/4.9")
                .build()
            val bodyStr = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Moviebox-API-2 stream HTTP ${resp.code} for $subjectId")
                    return null
                }
                resp.body?.string().orEmpty()
            }
            if (bodyStr.isBlank() || !bodyStr.trimStart().startsWith("{")) return null
            parseRelayPayload(bodyStr, base, subjectId, se, ep, fetchFallbackCaptions = true)
        } catch (e: Exception) {
            Log.w(TAG, "Moviebox-API-2 unavailable, falling back: ${e.message}")
            null
        }
    }

    private fun parseRelayPayload(
        bodyStr: String,
        base: String,
        subjectId: String,
        se: Int,
        ep: Int,
        fetchFallbackCaptions: Boolean
    ): Api2StreamResult? {
        return try {

            val root = JSONObject(bodyStr)
            val data = root.optJSONObject("data") ?: root
            val signCookie = data.optString("signCookie")
                .ifBlank { data.optString("cookie") }
                .ifBlank { root.optString("signCookie") }

            val extractedStreams = mutableListOf<Map<String, Any?>>()
            fun addCandidate(obj: JSONObject?, fallbackCookie: String) {
                if (obj == null) return
                var rawUrl = obj.optString("url")
                    .ifBlank { obj.optString("playUrl") }
                    .ifBlank { obj.optString("src") }
                    .trim()
                val stCookie = obj.optString("signCookie")
                    .ifBlank { obj.optString("cookie") }
                    .ifBlank { fallbackCookie }
                if (StreamReliabilityHelper.isTrapOrNoticeUrl(rawUrl)) {
                    val decoded = decodeSignedPolicyCookieUrl(stCookie)
                    if (!decoded.isNullOrBlank() && !StreamReliabilityHelper.isTrapOrNoticeUrl(decoded)) {
                        rawUrl = decoded
                    } else {
                        return
                    }
                }
                val resRaw = obj.optString("resolutions")
                    .ifBlank { obj.optString("resolution") }
                    .ifBlank { obj.optString("quality") }
                val resNum = resRaw.filter { it.isDigit() }.toIntOrNull() ?: when {
                    rawUrl.contains("1080") -> 1080
                    rawUrl.contains("720") -> 720
                    rawUrl.contains("480") -> 480
                    else -> 720
                }
                extractedStreams.add(
                    mapOf(
                        "url" to rawUrl,
                        "resolution" to resNum,
                        "quality" to "${resNum}p",
                        "size" to obj.optString("size").ifBlank { "${resNum}p HD" },
                        "signCookie" to stCookie,
                        "id" to obj.optString("id").ifBlank { obj.optString("streamId") },
                        "format" to obj.optString("format").ifBlank { if (rawUrl.contains(".m3u8")) "HLS" else if (rawUrl.contains(".mpd")) "DASH" else "MP4" }
                    )
                )
            }

            listOf("streams", "streamList", "hls", "dash", "list").forEach { key ->
                val arr: JSONArray? = data.optJSONArray(key)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        addCandidate(arr.optJSONObject(i), signCookie)
                    }
                }
            }
            val directUrl = data.optString("url").ifBlank { data.optString("stream_url") }.trim()
            if (extractedStreams.isEmpty() && directUrl.isNotBlank() && !StreamReliabilityHelper.isTrapOrNoticeUrl(directUrl)) {
                extractedStreams.add(
                    mapOf(
                        "url" to directUrl,
                        "resolution" to 1080,
                        "quality" to "1080p",
                        "size" to "Auto",
                        "signCookie" to signCookie,
                        "format" to if (directUrl.contains(".m3u8")) "HLS" else if (directUrl.contains(".mpd")) "DASH" else "MP4"
                    )
                )
            }

            val captions = mutableListOf<Map<String, Any?>>()
            fun parseCaptionArray(arr: JSONArray?) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    val cUrl = c.optString("url").ifBlank { c.optString("src") }.trim()
                    if (cUrl.startsWith("http://") || cUrl.startsWith("https://")) {
                        val lan = c.optString("lan").ifBlank { c.optString("lang") }.ifBlank { "en" }
                        val lanName = c.optString("lanName").ifBlank { c.optString("label") }.ifBlank { lan.uppercase() }
                        captions.add(mapOf("lan" to lan, "lanName" to lanName, "url" to cUrl))
                    }
                }
            }
            parseCaptionArray(data.optJSONArray("captions"))
            parseCaptionArray(data.optJSONArray("subtitles"))
            parseCaptionArray(data.optJSONArray("extCaptions"))

            // Dedicated /captions route from Moviebox-API-2 if inline captions are absent
            if (fetchFallbackCaptions && captions.isEmpty()) {
                try {
                    val capUrl = "$base/api/stream/${java.net.URLEncoder.encode(subjectId, "UTF-8")}/captions?se=$se&ep=$ep"
                    val capReq = Request.Builder()
                        .url(capUrl)
                        .header("Accept", "application/json")
                        .header("User-Agent", "DMXplay-Android/4.9")
                        .build()
                    client.newCall(capReq).execute().use { capResp ->
                        if (capResp.isSuccessful) {
                            val capBody = capResp.body?.string().orEmpty()
                            if (capBody.trimStart().startsWith("{")) {
                                val capObj = JSONObject(capBody)
                                val capData = capObj.optJSONObject("data") ?: capObj
                                parseCaptionArray(capData.optJSONArray("captions"))
                                parseCaptionArray(capData.optJSONArray("extCaptions"))
                                parseCaptionArray(capData.optJSONArray("subtitles"))
                                parseCaptionArray(capData.optJSONArray("list"))
                            } else if (capBody.trimStart().startsWith("[")) {
                                parseCaptionArray(JSONArray(capBody))
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            if (extractedStreams.isEmpty()) return null
            Log.i(TAG, "Relay ($base) returned ${extractedStreams.size} streams & ${captions.size} captions for $subjectId")
            Api2StreamResult(streams = extractedStreams, captions = captions, signCookie = signCookie)
        } catch (e: Exception) {
            Log.w(TAG, "Relay payload parse failed for $base: ${e.message}")
            null
        }
    }
}
