package com.example.data.network

import android.util.Log
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class HlsVariant(
    val height: Int?,
    val bandwidth: Long,
    val uri: String,
    val audioGroupId: String?
)

data class HlsKeyInfo(
    val method: String,
    val uri: String?,
    val ivBytes: ByteArray?
)

data class HlsSegment(
    val uri: String,
    val sequenceNumber: Long,
    val key: HlsKeyInfo?
)

data class ParsedMediaPlaylist(
    val initMapUri: String?,
    val segments: List<HlsSegment>,
    val targetDurationSec: Double
)

data class SegmentFetchResult(
    val bytes: ByteArray?,
    val httpCode: Int = 0,
    val throttled: Boolean = false,
    val ioError: Boolean = false
)

object HlsDownloadHelper {
    private const val TAG = "HlsDownloadHelper"
    const val MIN_VALID_VIDEO_BYTES = 64L * 1024L

    fun buildHeaders(resolved: ResolvedStreamHeaders): Headers {
        val builder = Headers.Builder()
            .add("User-Agent", resolved.userAgent)
        for ((k, v) in resolved.requestHeaders) {
            if (!k.equals("Authorization", ignoreCase = true) && v.isNotBlank()) {
                builder.set(k, v)
            }
        }
        return builder.build()
    }

    fun isLikelyHtmlOrError(bytes: ByteArray?, contentType: String? = null): Boolean {
        val ct = contentType?.lowercase().orEmpty()
        if (ct.contains("text/html") || ct.contains("application/xhtml") || ct.contains("application/json") || ct.contains("text/xml")) {
            return true
        }
        if (bytes == null || bytes.isEmpty()) return true
        val sampleLen = minOf(bytes.size, 256)
        val prefix = String(bytes, 0, sampleLen, Charsets.UTF_8).trimStart().lowercase()
        return prefix.startsWith("<!doctype html") ||
            prefix.startsWith("<html") ||
            prefix.startsWith("<head") ||
            prefix.startsWith("<?xml") ||
            (prefix.startsWith("{") && (prefix.contains("\"error\"") || prefix.contains("\"message\"") || prefix.contains("\"code\"")))
    }

    fun isValidSubtitlePayload(bytes: ByteArray?, contentType: String? = null): Boolean {
        if (bytes == null || bytes.size < 16) return false
        if (isLikelyHtmlOrError(bytes, contentType)) return false
        val text = String(bytes, 0, minOf(bytes.size, 1024), Charsets.UTF_8)
        return text.contains("-->") || text.contains("WEBVTT", ignoreCase = true)
    }

    fun resolveUri(baseUrl: String, rawUri: String): String {
        val trimmed = rawUri.trim()
        val resolved = try {
            URI(baseUrl).resolve(trimmed).toString()
        } catch (_: Exception) {
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                baseUrl.substringBefore('?').substringBeforeLast('/') + "/" + trimmed
            }
        }
        val baseQuery = baseUrl.substringAfter('?', "")
        return if (baseQuery.isNotEmpty() && !trimmed.startsWith("http://") && !trimmed.startsWith("https://") && !resolved.contains("?")) {
            "$resolved?$baseQuery"
        } else {
            resolved
        }
    }

    private fun extractAttribute(line: String, key: String): String? {
        val quoted = Regex("""$key="([^"]+)"""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
        if (!quoted.isNullOrBlank()) return quoted.trim()
        return Regex("""$key=([^,\s]+)""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.trim()
    }

    fun parseMasterVariants(content: String): List<HlsVariant> {
        val lines = content.lines()
        val variants = mutableListOf<HlsVariant>()
        val resRegex = Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE)
        val bwRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                val height = resRegex.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                val bw = bwRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val audioGroup = extractAttribute(line, "AUDIO")
                var j = i + 1
                var variantUri: String? = null
                while (j < lines.size) {
                    val nextLine = lines[j].trim()
                    if (nextLine.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) break
                    if (nextLine.isNotEmpty() && !nextLine.startsWith("#")) {
                        variantUri = nextLine
                        break
                    }
                    j++
                }
                if (variantUri != null) {
                    variants.add(HlsVariant(height, bw, variantUri, audioGroup))
                }
                i = j
            } else {
                i++
            }
        }
        return variants
    }

    fun selectBestVariant(variants: List<HlsVariant>, targetQuality: String?): HlsVariant? {
        if (variants.isEmpty()) return null
        val isAuto = targetQuality.isNullOrBlank() || targetQuality.equals("Auto", ignoreCase = true)
        val targetHeight = when {
            isAuto -> NetworkSpeedAdvisor.recommendedDownloadMaxHeight()
            targetQuality.equals("Highest", ignoreCase = true) -> variants.maxOfOrNull { it.height ?: 0 }?.takeIf { it > 0 }
            else -> Regex("""(\d{3,4})p""", RegexOption.IGNORE_CASE).find(targetQuality)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
        val muxedFirstHighest = variants.sortedWith(
            compareByDescending<HlsVariant> { it.audioGroupId.isNullOrBlank() }
                .thenByDescending { it.height ?: 0 }
                .thenByDescending { it.bandwidth }
        )
        if (targetHeight != null && muxedFirstHighest.any { it.height != null }) {
            if (isAuto) {
                val withHeight = muxedFirstHighest.filter { (it.height ?: 0) > 0 }
                // Prefer highest muxed variant <= network-recommended cap; otherwise pick smallest available
                return withHeight.firstOrNull { (it.height ?: Int.MAX_VALUE) <= targetHeight }
                    ?: withHeight.minWithOrNull(
                        compareBy<HlsVariant> { it.height ?: Int.MAX_VALUE }
                            .thenBy { if (it.audioGroupId.isNullOrBlank()) 0 else 1 }
                            .thenBy { it.bandwidth }
                    )
            }
            return muxedFirstHighest.firstOrNull { it.height == targetHeight }
                ?: muxedFirstHighest.filter { it.height != null }
                    .minByOrNull { kotlin.math.abs((it.height ?: 0) - targetHeight) }
        }
        return if (isAuto) {
            variants.minWithOrNull(
                compareBy<HlsVariant> { if (it.audioGroupId.isNullOrBlank()) 0 else 1 }
                    .thenBy { if (it.bandwidth > 0L) it.bandwidth else Long.MAX_VALUE }
            ) ?: muxedFirstHighest.firstOrNull()
        } else {
            muxedFirstHighest.firstOrNull()
        }
    }

    fun parseAudioRenditionUri(masterContent: String, audioGroupId: String?): String? {
        if (audioGroupId.isNullOrBlank()) return null
        var fallbackUri: String? = null
        var defaultUri: String? = null
        for (rawLine in masterContent.lines()) {
            val line = rawLine.trim()
            if (!line.startsWith("#EXT-X-MEDIA:", ignoreCase = true)) continue
            val type = extractAttribute(line, "TYPE") ?: continue
            if (!type.equals("AUDIO", ignoreCase = true)) continue
            val group = extractAttribute(line, "GROUP-ID") ?: continue
            if (group != audioGroupId) continue
            val uri = extractAttribute(line, "URI") ?: continue
            val lang = extractAttribute(line, "LANGUAGE")?.lowercase().orEmpty()
            val isDefault = extractAttribute(line, "DEFAULT")?.equals("YES", ignoreCase = true) == true
            if (lang.startsWith("en")) return uri
            if (isDefault && defaultUri == null) defaultUri = uri
            if (fallbackUri == null) fallbackUri = uri
        }
        return defaultUri ?: fallbackUri
    }

    private fun parseHexIv(rawIv: String?): ByteArray? {
        if (rawIv.isNullOrBlank()) return null
        val hex = rawIv.removePrefix("0x").removePrefix("0X").trim()
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        return try {
            val padded = hex.padStart(32, '0').takeLast(32)
            ByteArray(16) { idx -> padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte() }
        } catch (_: Exception) {
            null
        }
    }

    fun parseMediaPlaylist(content: String, mediaUrl: String): ParsedMediaPlaylist {
        var initMapUri: String? = null
        var currentSeq = 0L
        var currentKey: HlsKeyInfo? = null
        var targetDuration = 6.0
        val segments = mutableListOf<HlsSegment>()

        for (rawLine in content.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-TARGETDURATION:", ignoreCase = true) -> {
                    targetDuration = line.substringAfter(':').trim().toDoubleOrNull() ?: targetDuration
                }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:", ignoreCase = true) -> {
                    currentSeq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val mapUri = extractAttribute(line, "URI")
                    if (!mapUri.isNullOrBlank() && initMapUri == null) {
                        initMapUri = resolveUri(mediaUrl, mapUri)
                    }
                }
                line.startsWith("#EXT-X-KEY:", ignoreCase = true) -> {
                    val method = extractAttribute(line, "METHOD")?.uppercase() ?: "NONE"
                    if (method == "NONE") {
                        currentKey = null
                    } else {
                        val keyUri = extractAttribute(line, "URI")?.let { resolveUri(mediaUrl, it) }
                        val ivBytes = parseHexIv(extractAttribute(line, "IV"))
                        currentKey = HlsKeyInfo(method = method, uri = keyUri, ivBytes = ivBytes)
                    }
                }
                !line.startsWith("#") -> {
                    val segUri = resolveUri(mediaUrl, line)
                    segments.add(HlsSegment(uri = segUri, sequenceNumber = currentSeq, key = currentKey))
                    currentSeq++
                }
            }
        }
        return ParsedMediaPlaylist(initMapUri, segments, targetDuration)
    }

    fun decryptAes128(data: ByteArray, keyBytes: ByteArray, explicitIv: ByteArray?, sequenceNumber: Long): ByteArray {
        val iv = explicitIv ?: ByteBuffer.allocate(16).apply {
            putLong(0L)
            putLong(sequenceNumber)
        }.array()
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    fun fetchTextWithHeaderRotation(
        client: OkHttpClient,
        url: String,
        rawCookie: String,
        isAniFam: Boolean,
        isCastle: Boolean,
        preferredAttempt: Int = 0
    ): Triple<String, String, Int> {
        val attemptOrder = listOf(preferredAttempt, 0, 1, 2, 3).distinct()
        var lastError: Exception? = null
        val callClient = client.newBuilder()
            .callTimeout(25, TimeUnit.SECONDS)
            .build()

        for (attempt in attemptOrder) {
            val headers = buildHeaders(
                StreamReliabilityHelper.buildStreamRequestHeaders(url, rawCookie, isAniFam, isCastle, attempt)
            )
            try {
                val req = Request.Builder().url(url).headers(headers).build()
                callClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bodyStr = resp.body?.string() ?: throw Exception("Empty response body")
                        val contentType = resp.header("Content-Type")
                        if (isLikelyHtmlOrError(bodyStr.toByteArray(Charsets.UTF_8), contentType) && !bodyStr.contains("#EXTM3U")) {
                            lastError = Exception("Invalid playlist payload (HTML/error)")
                        } else {
                            return Triple(bodyStr, resp.request.url.toString(), attempt)
                        }
                    } else {
                        lastError = Exception("HTTP ${resp.code} fetching playlist")
                        if (resp.code !in listOf(400, 401, 403, 404, 410, 429, 500, 502, 503, 504)) {
                            throw lastError!!
                        }
                    }
                }
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Playlist attempt #$attempt failed for $url: ${e.message}")
            }
        }
        throw lastError ?: Exception("Failed to fetch playlist")
    }

    fun looksLikeMpegTs(bytes: ByteArray?): Boolean {
        if (bytes == null || bytes.size < 377) return false
        return bytes[0] == 0x47.toByte() && bytes[188] == 0x47.toByte() && bytes[376] == 0x47.toByte()
    }

    fun fetchBytesDetailed(
        client: OkHttpClient,
        url: String,
        headers: Headers,
        maxAttempts: Int = 3
    ): SegmentFetchResult {
        val callClient = client.newBuilder()
            .callTimeout(28, TimeUnit.SECONDS)
            .build()
        var attempt = 0
        var lastCode = 0
        var sawThrottle = false
        var sawIoError = false
        while (attempt < maxAttempts) {
            attempt++
            try {
                val req = Request.Builder().url(url).headers(headers).build()
                callClient.newCall(req).execute().use { resp ->
                    lastCode = resp.code
                    if (resp.isSuccessful) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty() && !isLikelyHtmlOrError(bytes, resp.header("Content-Type"))) {
                            return SegmentFetchResult(bytes = bytes, httpCode = resp.code, throttled = sawThrottle, ioError = sawIoError)
                        }
                    } else if (resp.code == 429 || resp.code == 403 || resp.code == 503) {
                        sawThrottle = true
                        if (attempt < maxAttempts) {
                            try { Thread.sleep(600L * attempt) } catch (_: InterruptedException) {
                                return SegmentFetchResult(bytes = null, httpCode = lastCode, throttled = true, ioError = sawIoError)
                            }
                        }
                    } else if (resp.code in listOf(404, 410)) {
                        return SegmentFetchResult(bytes = null, httpCode = resp.code, throttled = sawThrottle, ioError = false)
                    }
                }
            } catch (_: Exception) {
                sawIoError = true
                if (attempt < maxAttempts) {
                    try { Thread.sleep(350L * attempt) } catch (_: InterruptedException) {
                        return SegmentFetchResult(bytes = null, httpCode = lastCode, throttled = sawThrottle, ioError = true)
                    }
                }
            }
        }
        return SegmentFetchResult(bytes = null, httpCode = lastCode, throttled = sawThrottle, ioError = sawIoError)
    }

    fun fetchBytesWithRetry(
        client: OkHttpClient,
        url: String,
        headers: Headers,
        maxAttempts: Int = 3
    ): ByteArray? = fetchBytesDetailed(client, url, headers, maxAttempts).bytes
}
