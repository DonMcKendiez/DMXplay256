package com.example.data.network

import android.util.Log
import com.example.data.model.CastMember
import com.example.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Fast, keyless public IMDb suggestion/discovery client (v3.sg.media-imdb.com).
 * Powers instant movie/series search before lazy stream resolution via MovieBox
 * and fallback providers.
 */
object ImdbSearchClient {
    private const val TAG = "ImdbSearchClient"
    private const val CACHE_TTL_MS = 10L * 60_000L
    private const val MAX_CACHE_ENTRIES = 120

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private data class CachedEntry(val timestampMs: Long, val items: List<MovieSubject>)

    private val cache = ConcurrentHashMap<String, CachedEntry>()

    fun isImdbSubject(subjectId: String): Boolean = subjectId.startsWith("imdb_")

    fun extractImdbId(subjectId: String): String = subjectId.removePrefix("imdb_")

    suspend fun searchTitles(rawQuery: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        val normalized = rawQuery.trim().lowercase()
        if (normalized.isBlank()) return@withContext emptyList()

        val now = System.currentTimeMillis()
        cache[normalized]?.let { entry ->
            if ((now - entry.timestampMs) < CACHE_TTL_MS) {
                return@withContext entry.items
            }
        }

        val firstChar = normalized.firstOrNull { it.isLetterOrDigit() } ?: return@withContext emptyList()
        val encodedQuery = try {
            URLEncoder.encode(normalized, "UTF-8").replace("+", "%20")
        } catch (_: Exception) {
            normalized.replace(" ", "%20")
        }

        val url = "https://v3.sg.media-imdb.com/suggestion/$firstChar/$encodedQuery.json"
        val fallbackUrl = "https://v2.sg.media-imdb.com/suggestion/$firstChar/$encodedQuery.json"

        val parsed = fetchSuggestionUrl(url) ?: fetchSuggestionUrl(fallbackUrl) ?: emptyList()
        if (parsed.isNotEmpty()) {
            if (cache.size > MAX_CACHE_ENTRIES) {
                val oldestKey = cache.entries.minByOrNull { it.value.timestampMs }?.key
                if (oldestKey != null) cache.remove(oldestKey)
            }
            cache[normalized] = CachedEntry(now, parsed)
        }
        parsed
    }

    suspend fun searchSuggestions(rawQuery: String): List<String> = withContext(Dispatchers.IO) {
        searchTitles(rawQuery).map { it.name }.distinctBy { it.lowercase() }.take(12)
    }

    private fun fetchSuggestionUrl(url: String): List<MovieSubject>? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val rawBody = resp.body?.string()?.trim().orEmpty()
                if (rawBody.isBlank()) return null

                // Strip optional legacy JSONP wrapper e.g. imdb$query({...})
                val jsonText = if (rawBody.startsWith("{")) {
                    rawBody
                } else {
                    val start = rawBody.indexOf('{')
                    val end = rawBody.lastIndexOf('}')
                    if (start >= 0 && end > start) rawBody.substring(start, end + 1) else return null
                }

                val root = JSONObject(jsonText)
                val arr = root.optJSONArray("d") ?: return emptyList()
                val results = mutableListOf<MovieSubject>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id").trim()
                    if (!id.startsWith("tt")) continue // Titles only (skip actors/characters nm...)

                    val title = item.optString("l").trim()
                    if (title.isBlank()) continue

                    val kind = item.optString("q").trim().lowercase()
                    val qid = item.optString("qid").trim().lowercase()
                    // Skip video games / podcasts
                    if (kind.contains("video game") || qid.contains("game") || qid.contains("podcast")) continue

                    val yearInt = item.optInt("y", 0)
                    val yearSpan = item.optString("yr").trim()
                    val yearStr = when {
                        yearInt > 1880 -> yearInt.toString()
                        yearSpan.isNotBlank() -> yearSpan.take(4)
                        else -> null
                    }

                    val isTv = qid.contains("tvseries") ||
                        qid.contains("tvminiseries") ||
                        kind.contains("tv series") ||
                        kind.contains("tv mini") ||
                        kind.contains("mini-series")

                    val rawPoster = item.optJSONObject("i")?.optString("imageUrl")
                        ?.takeIf { it.isNotBlank() }
                        ?: item.optJSONObject("qi")?.optString("imageUrl")
                            ?.takeIf { it.isNotBlank() }
                        ?: ""
                    val posterUrl = upgradeAmazonPoster(rawPoster)

                    val starring = item.optString("s").trim()
                    val castMembers = if (starring.isNotBlank()) {
                        starring.split(",")
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .take(4)
                            .map { CastMember(name = it, role = "Cast") }
                    } else {
                        emptyList()
                    }

                    val genres = buildList {
                        when {
                            kind.contains("tv mini") -> add("Mini-Series")
                            isTv -> add("Series")
                            kind.contains("short") -> add("Short")
                            else -> add("Movie")
                        }
                        add("IMDb")
                    }

                    val desc = buildString {
                        append(if (isTv) "TV Series" else "Feature Film")
                        if (!yearStr.isNullOrBlank()) append(" ($yearStr)")
                        if (starring.isNotBlank()) append(" • Starring $starring")
                        append(" • Tap to stream via MovieBox or fallback servers.")
                    }

                    results += MovieSubject(
                        id = "imdb_$id",
                        name = title,
                        poster = posterUrl,
                        backdrop = posterUrl.takeIf { it.isNotBlank() },
                        description = desc,
                        rating = null,
                        year = yearStr,
                        genres = genres,
                        isTvShow = isTv,
                        cast = castMembers
                    )
                }
                results
            }
        } catch (e: Exception) {
            Log.w(TAG, "IMDb fetch failed for $url: ${e.message}")
            null
        }
    }

    private fun upgradeAmazonPoster(url: String): String {
        if (url.isBlank()) return ""
        return if (url.contains("media-amazon.com/images/") && url.contains("_V1_")) {
            url.replace(Regex("_V1_.*\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE), "_V1_UX600_.jpg")
        } else {
            url
        }
    }
}
