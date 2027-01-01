package com.example.data.network

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.example.data.model.PlayInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class ResolvedStreamHeaders(
    val userAgent: String,
    val requestHeaders: Map<String, String>
)

/**
 * Shared stream reliability utilities used across ExoPlayer playback,
 * secondary-provider failover, and MP4/HLS/subtitle downloads.
 */
object StreamReliabilityHelper {
    private const val TAG = "StreamReliability"

    private val TRAP_PATTERNS = listOf(
        "notice.mp4",
        "macdn.aoneroom.com",
        "please_update",
        "update_app",
        "1c7de0bd3393702d9191801f15f88f8d",
        "9a0461bc39da389663bf3dbb17091d3f",
        "80da52722ee7de7a4303290af6783424",
        "b164fbfb43"
    )

    val sharedStreamOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectionPool(AppDohDns.registerConnectionPool(ConnectionPool(20, 5, TimeUnit.MINUTES)))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val sharedDownloadOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectionPool(AppDohDns.registerConnectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES)))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    internal val openWatchdogExecutor: java.util.concurrent.ScheduledExecutorService by lazy {
        java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "dmx-open-watchdog").apply { isDaemon = true }
        }
    }

    fun isTrapOrNoticeUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return true
        return TRAP_PATTERNS.any { lower.contains(it) }
    }

    fun isUsableStreamUrl(url: String?): Boolean = !isTrapOrNoticeUrl(url)

    fun isAniFamStreamUrl(url: String, isAniFamHint: Boolean = false): Boolean {
        if (isAniFamHint) return true
        val lower = url.lowercase()
        return lower.contains("zokoanime") ||
            lower.contains("dramahot") ||
            lower.contains("anifam") ||
            lower.contains("shiora") ||
            lower.contains("embermeadow") ||
            lower.contains("megaplay") ||
            lower.contains("laggedduringcutscene") ||
            lower.contains("anipixcdn")
    }

    fun inferMimeType(url: String): String? {
        val lower = url.lowercase().substringBefore('#')
        val path = lower.substringBefore('?')
        return when {
            path.endsWith(".m3u8") || lower.contains(".m3u8?") || lower.contains("m3u8") || lower.contains("index_preview") || lower.contains("/hls/") ->
                MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") || lower.contains(".mpd?") || lower.contains("/dash/") ->
                MimeTypes.APPLICATION_MPD
            path.endsWith(".mp4") || path.endsWith(".m4v") ->
                MimeTypes.VIDEO_MP4
            path.endsWith(".mkv") ->
                MimeTypes.APPLICATION_MATROSKA
            path.endsWith(".webm") ->
                MimeTypes.VIDEO_WEBM
            else -> null
        }
    }

    fun subtitleRefererForUrl(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("megaplay") || lower.contains("shiora") -> "https://megaplay.buzz/"
            lower.contains("opensubtitles") -> "https://www.opensubtitles.org/"
            lower.contains("mxplay") || lower.contains("mxplayer") || lower.contains("cloudfront.net") -> "https://www.mxplayer.in/"
            lower.contains("fcxmb") || lower.contains("castlemov") || lower.contains("hwnou") || lower.contains("flucn") -> "https://api.hwnou.com/"
            lower.contains("moviebox") || lower.contains("aoneroom") || lower.contains("hakunaymatata") -> "https://moviebox.ph/"
            else -> {
                val uri = try { Uri.parse(url) } catch (_: Exception) { null }
                if (uri?.scheme != null && uri.authority != null) "${uri.scheme}://${uri.authority}/" else "https://moviebox.ph/"
            }
        }
    }

    fun buildStreamRequestHeaders(
        streamUrl: String,
        rawCookie: String,
        isAniFam: Boolean,
        isCastle: Boolean,
        fallbackAttempt: Int = 0
    ): ResolvedStreamHeaders {
        val lowerUrl = streamUrl.lowercase()
        val isMovieBoxCdn = lowerUrl.contains("hakunaymatata") ||
            lowerUrl.contains("aoneroom") ||
            lowerUrl.contains("moviebox") ||
            lowerUrl.contains("macdn.")
        val isMegaPlayHost = lowerUrl.contains("shiora") ||
            lowerUrl.contains("embermeadow") ||
            lowerUrl.contains("megaplay") ||
            lowerUrl.contains("laggedduringcutscene")
        val isAnipixHost = lowerUrl.contains("anipixcdn")
        val isZokoHost = lowerUrl.contains("dramahot.top") || lowerUrl.contains("zokoanime")
        val isMxHost = lowerUrl.contains("mxplay") || lowerUrl.contains("d3sgzbosmwirao.cloudfront.net")
        val isCastleHost = isCastle || lowerUrl.contains("fcxmb.com")

        val chromeUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        val defaultUa = when {
            isMegaPlayHost || isMxHost -> chromeUa
            isAnipixHost -> "okhttp/4.12.0"
            isCastleHost -> "okhttp/4.9.0"
            isZokoHost || (isAniFam && !isMovieBoxCdn) -> "okhttp/4.12.0"
            else -> MovieBoxClientConfig.defaultUserAgent()
        }
        var defaultReferer: String? = null
        var defaultOrigin: String? = null

        when {
            isMegaPlayHost -> {
                defaultReferer = "https://megaplay.buzz/"
                defaultOrigin = "https://megaplay.buzz"
            }
            isMxHost -> {
                defaultReferer = "https://www.mxplayer.in/"
                defaultOrigin = "https://www.mxplayer.in"
            }
            isZokoHost || (isAniFam && !isMovieBoxCdn && !isAnipixHost) -> {
                defaultReferer = "https://zokoanime.video/"
                defaultOrigin = "https://zokoanime.video"
            }
        }

        var customUa: String? = null
        var customReferer: String? = null
        var customOrigin: String? = null
        val actualCookies = mutableListOf<String>()

        if (rawCookie.isNotBlank()) {
            rawCookie.split(";").forEach { rawPair ->
                val pair = rawPair.trim()
                if (pair.contains("=")) {
                    val parts = pair.split("=", limit = 2)
                    val k = parts[0].trim()
                    val v = parts[1].trim()
                    when {
                        k.equals("User-Agent", ignoreCase = true) -> if (v.isNotBlank()) customUa = v
                        k.equals("Referer", ignoreCase = true) -> if (v.isNotBlank()) customReferer = v
                        k.equals("Origin", ignoreCase = true) -> if (v.isNotBlank()) customOrigin = v
                        // Never forward global JWT Authorization onto CDN stream requests (causes CloudFront 403)
                        k.equals("Authorization", ignoreCase = true) -> Unit
                        k.equals("Cookie", ignoreCase = true) -> if (v.isNotBlank()) actualCookies.add(v)
                        else -> actualCookies.add("$k=$v")
                    }
                } else if (pair.isNotEmpty()) {
                    actualCookies.add(pair)
                }
            }
        }

        val headers = mutableMapOf<String, String>()
        val finalUa: String
        val finalReferer: String?
        val finalOrigin: String?
        val hasUrlSign = lowerUrl.contains("?sign=") || lowerUrl.contains("&sign=")

        when (fallbackAttempt) {
            1 -> {
                finalUa = if (isMovieBoxCdn) "ExoPlayerLib/2.19.1" else chromeUa
                val uri = try { Uri.parse(streamUrl) } catch (_: Exception) { null }
                val selfOrigin = if (uri?.scheme != null && uri.authority != null) "${uri.scheme}://${uri.authority}" else null
                finalReferer = if (isMovieBoxCdn) "https://moviebox.ph/" else (customReferer ?: defaultReferer ?: selfOrigin?.let { "$it/" })
                finalOrigin = if (isMovieBoxCdn) "https://moviebox.ph" else (customOrigin ?: defaultOrigin ?: selfOrigin)
            }
            2 -> {
                finalUa = if (isMovieBoxCdn) chromeUa else "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                finalReferer = if (isMovieBoxCdn) "https://api6.aoneroom.com/" else null
                finalOrigin = if (isMovieBoxCdn) "https://api6.aoneroom.com" else null
            }
            3 -> {
                finalUa = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                finalReferer = null
                finalOrigin = null
            }
            else -> {
                finalUa = customUa ?: defaultUa
                finalReferer = customReferer ?: defaultReferer
                finalOrigin = customOrigin ?: defaultOrigin
            }
        }

        headers["Accept"] = "*/*"
        headers["Accept-Language"] = "en-US,en;q=0.9"
        if (!finalReferer.isNullOrBlank()) headers["Referer"] = finalReferer
        if (!finalOrigin.isNullOrBlank()) headers["Origin"] = finalOrigin
        // Signed URLs carrying sign= often fail with 403 if unrelated cookies are injected,
        // but Edge-Cache-Cookie / CloudFront-Policy cookies are explicitly required for playback.
        val hasSignedPolicyCookie = actualCookies.any { c ->
            c.contains("Edge-Cache-Cookie", ignoreCase = true) ||
                c.contains("CloudFront-Policy", ignoreCase = true) ||
                c.contains("CloudFront-Signature", ignoreCase = true) ||
                c.contains("CloudFront-Key-Pair-Id", ignoreCase = true)
        }
        if (actualCookies.isNotEmpty() && (hasSignedPolicyCookie || (fallbackAttempt < 3 && !(hasUrlSign && fallbackAttempt == 0)))) {
            headers["Cookie"] = actualCookies.joinToString("; ")
        }
        return ResolvedStreamHeaders(userAgent = finalUa, requestHeaders = headers)
    }

    private fun normalizeTitle(raw: String): String {
        return raw
            .replace(Regex("""\s*\([^)]*\)\s*"""), " ")
            .replace(Regex("""\s*\[[^]]*]\s*"""), " ")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun pickBestTitleMatch(
        candidates: List<com.example.data.model.MovieSubject>,
        normTarget: String,
        isTv: Boolean
    ): com.example.data.model.MovieSubject? {
        if (candidates.isEmpty() || normTarget.isBlank()) return null
        val sameType = candidates.filter { it.isTvShow == isTv }
        val pool = sameType.ifEmpty { candidates }
        return pool.firstOrNull { normalizeTitle(it.name) == normTarget }
            ?: pool.firstOrNull {
                val n = normalizeTitle(it.name)
                n.isNotBlank() && (n.contains(normTarget) || normTarget.contains(n))
            }
            ?: candidates.firstOrNull { normalizeTitle(it.name) == normTarget }
    }

    /**
     * Fails over strictly to Castle when MovieBox returns no usable stream
     * (MovieBox and Castle are the sole approved movie/series providers).
     */
    suspend fun findSecondaryPlayInfoFailover(
        subjectTitle: String,
        isTvShow: Boolean,
        season: Int,
        episode: Int,
        excludeCastle: Boolean = false,
        excludeMxPlayer: Boolean = true,
        excludePikaShow: Boolean = true
    ): PlayInfo? = withContext(Dispatchers.IO) {
        val cleanQuery = subjectTitle
            .replace(Regex("""\s*\([^)]*\)\s*"""), " ")
            .replace(Regex("""\s*\[[^]]*]\s*"""), " ")
            .replace(Regex("""(?i)\s*[-:]\s*(season|part|vol(?:ume)?|hindi|dubbed|subbed|hd|cam|4k).*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val normTarget = normalizeTitle(cleanQuery)
        if (cleanQuery.isBlank() || normTarget.isBlank()) return@withContext null

        val tasks = mutableListOf<Pair<String, suspend () -> PlayInfo?>>()

        if (!excludeCastle) {
            tasks.add("Castle" to {
                val hits = CastleNetworkClient.search(cleanQuery)
                val match = pickBestTitleMatch(hits, normTarget, isTvShow)
                if (match != null) {
                    val info = CastleNetworkClient.getPlayInfo(
                        movieId = match.id,
                        episodeNumber = if (isTvShow) episode.coerceAtLeast(1) else 1,
                        seasonNumber = if (isTvShow) season.coerceAtLeast(1) else 1
                    )
                    val usable = info.streamList.filter { isUsableStreamUrl(it.url) }
                    if (usable.isNotEmpty()) info.copy(streamList = usable) else null
                } else null
            })
        }

        if (tasks.isEmpty()) return@withContext null

        val resultChannel = Channel<Pair<String, PlayInfo?>>(capacity = tasks.size)
        var winner: PlayInfo? = null
        try {
            withTimeoutOrNull(9_000L) {
                coroutineScope {
                    val jobs = tasks.map { (name, providerTask) ->
                        launch {
                            val resolved = try {
                                providerTask()
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                Log.w(TAG, "$name failover skipped: ${e.message}")
                                null
                            }
                            resultChannel.trySend(name to resolved)
                        }
                    }
                    for (i in tasks.indices) {
                        val (winnerName, candidate) = resultChannel.receive()
                        if (candidate != null) {
                            Log.i(TAG, "Parallel failover won by $winnerName (${candidate.streamList.size} streams) for '$cleanQuery'")
                            winner = candidate
                            jobs.forEach { it.cancel() }
                            break
                        }
                    }
                }
            }
        } finally {
            resultChannel.close()
        }
        winner
    }
}

/**
 * Lightweight Media3 HttpDataSource backed by OkHttpClient + AppDohDns.
 * Ensures ExoPlayer uses the app's configured DNS-over-HTTPS resolver,
 * proper redirects, Range headers, and reports HTTP status codes cleanly.
 */
@OptIn(UnstableApi::class)
class OkHttpStreamDataSourceFactory(
    private val client: OkHttpClient,
    private val userAgent: String,
    private val defaultRequestProperties: Map<String, String> = emptyMap()
) : HttpDataSource.Factory {

    private val extraProps = HttpDataSource.RequestProperties()

    init {
        if (defaultRequestProperties.isNotEmpty()) {
            extraProps.set(defaultRequestProperties)
        }
    }

    override fun createDataSource(): HttpDataSource {
        return OkHttpStreamDataSource(client, userAgent, extraProps.snapshot)
    }

    override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): HttpDataSource.Factory {
        extraProps.clearAndSet(defaultRequestProperties)
        return this
    }
}

@OptIn(UnstableApi::class)
private class OkHttpStreamDataSource(
    private val client: OkHttpClient,
    private val userAgent: String,
    private val defaultHeaders: Map<String, String>
) : BaseDataSource(/* isNetwork = */ true), HttpDataSource {

    private val requestProperties = HttpDataSource.RequestProperties()
    private var dataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseByteStream: InputStream? = null
    private var opened = false
    private var openedAtMs = 0L
    private var bytesToRead = C.LENGTH_UNSET.toLong()
    private var bytesRead = 0L

    override fun getUri(): Uri? = response?.request?.url?.toString()?.let(Uri::parse) ?: dataSpec?.uri

    override fun getResponseCode(): Int = response?.code ?: -1

    override fun getResponseHeaders(): Map<String, List<String>> = response?.headers?.toMultimap() ?: emptyMap()

    override fun setRequestProperty(name: String, value: String) {
        requestProperties.set(name, value)
    }

    override fun clearRequestProperty(name: String) {
        requestProperties.remove(name)
    }

    override fun clearAllRequestProperties() {
        requestProperties.clear()
    }

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        bytesRead = 0L
        bytesToRead = 0L
        transferInitializing(dataSpec)

        val url = dataSpec.uri.toString()
        val reqBuilder = Request.Builder().url(url)

        val mergedHeaders = LinkedHashMap<String, String>()
        mergedHeaders.putAll(defaultHeaders)
        mergedHeaders.putAll(requestProperties.snapshot)
        mergedHeaders.putAll(dataSpec.httpRequestHeaders)

        var hasUserAgent = false
        for ((k, v) in mergedHeaders) {
            if (k.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            // Strip Authorization header from CDN media requests
            if (k.equals("Authorization", ignoreCase = true)) continue
            reqBuilder.header(k, v)
        }
        if (!hasUserAgent && userAgent.isNotBlank()) {
            reqBuilder.header("User-Agent", userAgent)
        }

        if (dataSpec.position != 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
            val rangeBuilder = StringBuilder("bytes=").append(dataSpec.position).append('-')
            if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                rangeBuilder.append(dataSpec.position + dataSpec.length - 1L)
            }
            reqBuilder.header("Range", rangeBuilder.toString())
        }

        val call = client.newCall(reqBuilder.build())
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
        val watchdogFuture = StreamReliabilityHelper.openWatchdogExecutor.schedule({
            timedOut.set(true)
            try { call.cancel() } catch (_: Exception) {}
        }, 16, TimeUnit.SECONDS)
        val resp = try {
            call.execute()
        } catch (e: IOException) {
            val wrapped = if (timedOut.get()) {
                java.net.SocketTimeoutException("Timed out waiting for stream headers (16s)")
            } else e
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                wrapped, dataSpec, HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        } finally {
            watchdogFuture.cancel(false)
        }
        this.response = resp

        val code = resp.code
        val headersMap = resp.headers.toMultimap()
        if (!resp.isSuccessful) {
            val bodyBytes = try { resp.body?.bytes() ?: ByteArray(0) } catch (_: Exception) { ByteArray(0) }
            closeConnectionQuietly()
            throw HttpDataSource.InvalidResponseCodeException(
                code, resp.message, null, headersMap, dataSpec, bodyBytes
            )
        }

        val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
        val isPlaylist = url.lowercase().contains(".m3u8") ||
            contentType.contains("mpegurl") ||
            contentType.contains("dash+xml") ||
            url.lowercase().contains(".mpd")
        if (!isPlaylist && (contentType.contains("text/html") || contentType.contains("application/json") || contentType.contains("text/xml"))) {
            val preview = try { resp.body?.bytes() ?: ByteArray(0) } catch (_: Exception) { ByteArray(0) }
            closeConnectionQuietly()
            throw HttpDataSource.InvalidResponseCodeException(
                403, "Unexpected non-media response ($contentType)", null, headersMap, dataSpec, preview
            )
        }

        val body = resp.body ?: run {
            closeConnectionQuietly()
            throw HttpDataSource.HttpDataSourceException(
                "Empty response body",
                dataSpec,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }
        responseByteStream = body.byteStream()
        opened = true
        openedAtMs = System.currentTimeMillis()
        transferStarted(dataSpec)

        val contentLength = body.contentLength()
        bytesToRead = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else if (contentLength >= 0L) {
            contentLength
        } else {
            C.LENGTH_UNSET.toLong()
        }
        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val remaining = bytesToRead - bytesRead
            if (remaining <= 0L) return C.RESULT_END_OF_INPUT
            val readLen = minOf(length.toLong(), remaining).toInt()
            return readInternal(buffer, offset, readLen)
        }
        return readInternal(buffer, offset, length)
    }

    private fun readInternal(buffer: ByteArray, offset: Int, readLength: Int): Int {
        val stream = responseByteStream ?: return C.RESULT_END_OF_INPUT
        val read = try {
            stream.read(buffer, offset, readLength)
        } catch (e: IOException) {
            val spec = dataSpec ?: throw e
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e, spec, HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        }
        if (read == -1) return C.RESULT_END_OF_INPUT
        bytesRead += read
        bytesTransferred(read)
        return read
    }

    override fun close() {
        try {
            closeConnectionQuietly()
        } finally {
            if (opened) {
                val elapsed = System.currentTimeMillis() - openedAtMs
                NetworkSpeedAdvisor.recordThroughput(bytesRead, elapsed)
                opened = false
                transferEnded()
            }
            dataSpec = null
        }
    }

    private fun closeConnectionQuietly() {
        try { responseByteStream?.close() } catch (_: Exception) {}
        responseByteStream = null
        try { response?.close() } catch (_: Exception) {}
        response = null
    }
}
