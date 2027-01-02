package com.example.data.network

import com.example.data.model.LrcLine
import com.example.data.model.MusicLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object LrcLibClient {
    private val client = OkHttpClient.Builder()
        .dns(AppDohDns)
        .connectionPool(ConnectionPool(4, 3, TimeUnit.MINUTES))
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val lrcRegex = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?\](.*)""")

    suspend fun fetchLyrics(
        trackName: String,
        artistName: String,
        cacheDir: java.io.File? = null,
        durationSec: Long = 0L
    ): MusicLyrics? = withContext(Dispatchers.IO) {
        if (trackName.isBlank()) return@withContext null
        val safeKey = "${trackName}_${artistName}".lowercase().replace(Regex("[^a-z0-9]+"), "_").take(80)
        val cachedFile = try {
            cacheDir?.let { java.io.File(java.io.File(it, "lyrics").apply { mkdirs() }, "$safeKey.lrc") }
        } catch (_: Exception) {
            null
        }
        if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 16) {
            try {
                val raw = cachedFile.readText()
                if (raw.isNotBlank()) {
                    val lines = parseLrc(raw)
                    return@withContext MusicLyrics(
                        plainText = if (lines.isNotEmpty()) lines.joinToString("\n") { it.text } else raw,
                        syncedLines = lines,
                        sourceLabel = "LRCLIB (Cached)"
                    )
                }
            } catch (_: Exception) {
                // Ignore corrupted/unreadable cache file and re-fetch
            }
        }
        try {
            val cleanTitle = trackName
                .replace(Regex("""\s*\([^)]*(official|video|audio|lyrics|remaster|feat)[^)]*\)""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*\|.*"""), "")
                .trim()
            val cleanArtist = artistName.substringBefore(",").substringBefore("&").trim()
            val targetTitle = cleanTitle.ifBlank { trackName }

            fun buildLyricsResult(obj: JSONObject): MusicLyrics? {
                val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                if (synced == null && plain == null) return null
                try {
                    cachedFile?.writeText(synced ?: plain.orEmpty())
                } catch (_: Exception) {
                }
                val lines = if (synced != null) parseLrc(synced) else emptyList()
                return MusicLyrics(
                    plainText = plain ?: lines.joinToString("\n") { it.text },
                    syncedLines = lines,
                    sourceLabel = "LRCLIB"
                )
            }

            fun exactLookup(title: String, artist: String): MusicLyrics? {
                if (artist.isBlank()) return null
                val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                    .addQueryParameter("track_name", title)
                    .addQueryParameter("artist_name", artist)
                    .apply { if (durationSec in 30L..1200L) addQueryParameter("duration", durationSec.toString()) }
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DMXplay/4.9 (https://dmxplay.site)")
                    .header("Lrclib-Client", "DMXplay/4.9 (https://dmxplay.site)")
                    .build()
                return try {
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return null
                        val body = resp.body?.string() ?: return null
                        buildLyricsResult(JSONObject(body))
                    }
                } catch (_: Exception) {
                    null
                }
            }

            fun query(title: String, artist: String?): MusicLyrics? {
                val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("track_name", title)
                    .apply { if (!artist.isNullOrBlank()) addQueryParameter("artist_name", artist) }
                    .build()

                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DMXplay/4.9 (https://dmxplay.site)")
                    .header("Lrclib-Client", "DMXplay/4.9 (https://dmxplay.site)")
                    .build()

                return try {
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return null
                        val body = resp.body?.string() ?: return null
                        val arr = JSONArray(body)
                        if (arr.length() == 0) return null

                        var plainFallback: JSONObject? = null
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                            if (synced != null) {
                                return buildLyricsResult(obj)
                            }
                            if (plainFallback == null) {
                                val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                                if (plain != null) plainFallback = obj
                            }
                        }
                        plainFallback?.let(::buildLyricsResult)
                    }
                } catch (_: Exception) {
                    null
                }
            }

            fun queryFreeText(q: String): MusicLyrics? {
                if (q.isBlank()) return null
                val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", q)
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "DMXplay/4.9 (https://dmxplay.site)")
                    .header("Lrclib-Client", "DMXplay/4.9 (https://dmxplay.site)")
                    .build()
                return try {
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return null
                        val body = resp.body?.string() ?: return null
                        val arr = JSONArray(body)
                        var plainFallback: JSONObject? = null
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                            if (synced != null) return buildLyricsResult(obj)
                            if (plainFallback == null) {
                                val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                                if (plain != null) plainFallback = obj
                            }
                        }
                        plainFallback?.let(::buildLyricsResult)
                    }
                } catch (_: Exception) {
                    null
                }
            }

            // Fast edge-cached Cloudflare Worker lookup first
            val workerQuery = "$targetTitle $cleanArtist".trim()
            val workerArr = DmxWorkerApiClient.fetchLyricsJson(workerQuery)
            if (workerArr != null && workerArr.length() > 0) {
                var workerPlainFallback: JSONObject? = null
                for (i in 0 until workerArr.length()) {
                    val obj = workerArr.optJSONObject(i) ?: continue
                    val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                    if (synced != null) {
                        buildLyricsResult(obj)?.let { return@withContext it }
                    }
                    if (workerPlainFallback == null) {
                        val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
                        if (plain != null) workerPlainFallback = obj
                    }
                }
                workerPlainFallback?.let(::buildLyricsResult)?.let { return@withContext it }
            }

            val exact = exactLookup(targetTitle, cleanArtist)
            if (exact != null && exact.syncedLines.isNotEmpty()) return@withContext exact
            query(targetTitle, cleanArtist)
                ?: exact
                ?: queryFreeText(workerQuery)
                ?: query(targetTitle, null)
        } catch (_: Exception) {
            null
        }
    }

    fun parseLrc(raw: String): List<LrcLine> = com.example.music.LyricsStorageAndParser.parseLrc(raw).syncedLines
}
