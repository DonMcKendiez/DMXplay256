package com.example.data.network

import android.util.Log
import com.example.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Direct HTTPS client for the DMXplay Cloudflare Worker edge API (https://api.dmxplay.site).
 * Provides fast 1-hour edge-cached /trending, /movie/{id}, and normalized /api/search
 * with short timeouts and graceful null/empty returns so callers fall back seamlessly.
 */
object DmxWorkerApiClient {
    private const val TAG = "DmxWorkerApiClient"
    const val BASE_URL = "https://api.dmxplay.site"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    data class WorkerSearchResult(
        val items: List<MovieSubject>,
        val page: Int,
        val limit: Int,
        val total: Int,
        val hasMore: Boolean,
        val cacheStatus: String
    )

    suspend fun fetchTrending(region: String? = null, limit: Int = 24): List<MovieSubject> =
        withContext(Dispatchers.IO) {
            try {
                val urlBuilder = "$BASE_URL/trending".toHttpUrl().newBuilder()
                if (!region.isNullOrBlank()) {
                    urlBuilder.addQueryParameter("region", region.trim().uppercase().take(2))
                }
                val req = Request.Builder()
                    .url(urlBuilder.build())
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay-Android/1.0")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "/trending HTTP ${resp.code}")
                        return@withContext emptyList()
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@withContext emptyList()
                    val json = JSONObject(body)
                    if (!json.optBoolean("ok", false)) return@withContext emptyList()

                    val normalized = json.optJSONArray("results")
                    val fromNormalized = parseNormalizedArray(normalized)
                    if (fromNormalized.isNotEmpty()) {
                        return@withContext fromNormalized.take(limit)
                    }

                    val dataObj = json.optJSONObject("data")
                    val rawArr = dataObj?.optJSONArray("items")
                        ?: dataObj?.optJSONArray("list")
                        ?: dataObj?.optJSONArray("subjectList")
                    parseNormalizedArray(rawArr).take(limit)
                }
            } catch (e: Exception) {
                Log.w(TAG, "/trending failed: ${e.message}")
                emptyList()
            }
        }

    suspend fun fetchMovieDetail(subjectId: String, region: String? = null): MovieSubject? =
        withContext(Dispatchers.IO) {
            val cleanId = subjectId.trim()
            if (cleanId.isBlank() || !cleanId.matches(Regex("^[A-Za-z0-9_-]{1,64}$"))) {
                return@withContext null
            }
            try {
                val urlBuilder = "$BASE_URL/movie/$cleanId".toHttpUrl().newBuilder()
                if (!region.isNullOrBlank()) {
                    urlBuilder.addQueryParameter("region", region.trim().uppercase().take(2))
                }
                val req = Request.Builder()
                    .url(urlBuilder.build())
                    .header("Accept", "application/json")
                    .header("User-Agent", "DMXplay-Android/1.0")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "/movie/$cleanId HTTP ${resp.code}")
                        return@withContext null
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@withContext null
                    val json = JSONObject(body)
                    if (!json.optBoolean("ok", false)) return@withContext null

                    val dataObj = json.optJSONObject("data")
                    val movieObj = json.optJSONObject("movie")
                    val parsed = parseNormalizedItem(movieObj)
                    val fromData = parseRawDetail(cleanId, dataObj)
                    when {
                        fromData != null && fromData.description.isNotBlank() -> fromData.copy(
                            poster = fromData.poster.ifBlank { parsed?.poster.orEmpty() },
                            rating = fromData.rating ?: parsed?.rating,
                            year = fromData.year ?: parsed?.year
                        )
                        fromData != null -> fromData
                        else -> parsed
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "/movie/$cleanId failed: ${e.message}")
                null
            }
        }

    suspend fun search(
        query: String,
        genre: String? = null,
        year: Int? = null,
        sort: String = "popularity",
        page: Int = 1,
        limit: Int = 24,
        region: String? = null
    ): WorkerSearchResult? = withContext(Dispatchers.IO) {
        try {
            val safeSort = if (sort.equals("latest", ignoreCase = true)) "latest" else "popularity"
            val urlBuilder = "$BASE_URL/api/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query.trim().take(100))
                .addQueryParameter("sort", safeSort)
                .addQueryParameter("page", page.coerceIn(1, 50).toString())
                .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
            if (!genre.isNullOrBlank()) {
                urlBuilder.addQueryParameter("genre", genre.trim().take(40))
            }
            if (year != null && year in 1900..2100) {
                urlBuilder.addQueryParameter("year", year.toString())
            }
            if (!region.isNullOrBlank()) {
                urlBuilder.addQueryParameter("region", region.trim().uppercase().take(2))
            }

            val req = Request.Builder()
                .url(urlBuilder.build())
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay-Android/1.0")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "/api/search HTTP ${resp.code}")
                    return@withContext null
                }
                val cacheHeader = resp.header("X-DMX-Cache").orEmpty()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) return@withContext null

                val items = parseNormalizedArray(json.optJSONArray("results"))
                WorkerSearchResult(
                    items = items,
                    page = json.optInt("page", page),
                    limit = json.optInt("limit", limit),
                    total = json.optInt("total", items.size),
                    hasMore = json.optBoolean("hasMore", false),
                    cacheStatus = cacheHeader
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "/api/search failed: ${e.message}")
            null
        }
    }

    suspend fun fetchRegion(): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$BASE_URL/api/region")
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay-Android/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("region").takeIf { it.length == 2 }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchYouTubeSearchJson(
        query: String,
        limit: Int = 20,
        type: String = "video",
        region: String? = null
    ): JSONObject? = withContext(Dispatchers.IO) {
        val cleanQ = query.trim().take(120)
        if (cleanQ.isBlank()) return@withContext null
        try {
            val urlBuilder = "$BASE_URL/api/yt/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", cleanQ)
                .addQueryParameter("limit", limit.coerceIn(1, 40).toString())
                .addQueryParameter("type", type.lowercase().take(20))
            if (!region.isNullOrBlank()) {
                urlBuilder.addQueryParameter("region", region.trim().uppercase().take(2))
            }
            val req = Request.Builder()
                .url(urlBuilder.build())
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay-Android/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        } catch (e: Exception) {
            Log.w(TAG, "/api/yt/search failed: ${e.message}")
            null
        }
    }

    suspend fun fetchLyricsJson(query: String): JSONArray? = withContext(Dispatchers.IO) {
        val cleanQ = query.trim().take(120)
        if (cleanQ.isBlank()) return@withContext null
        try {
            val url = "$BASE_URL/api/lyrics".toHttpUrl().newBuilder()
                .addQueryParameter("q", cleanQ)
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay-Android/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.startsWith("[")) JSONArray(body) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchIptvChannelsJson(region: String? = null): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val urlBuilder = "$BASE_URL/api/iptv/channels".toHttpUrl().newBuilder()
            if (!region.isNullOrBlank()) {
                urlBuilder.addQueryParameter("region", region.trim().lowercase().take(2))
            }
            val req = Request.Builder()
                .url(urlBuilder.build())
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay-Android/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseNormalizedArray(arr: JSONArray?): List<MovieSubject> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<MovieSubject>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val item = parseNormalizedItem(obj) ?: continue
            out.add(item)
        }
        return out
    }

    private fun parseNormalizedItem(obj: JSONObject?): MovieSubject? {
        if (obj == null) return null
        val id = obj.optString("id")
            .ifBlank { obj.optString("subjectId") }
            .ifBlank { obj.optString("videoId") }
            .trim()
        val title = obj.optString("title")
            .ifBlank { obj.optString("name") }
            .ifBlank { obj.optString("l") }
            .trim()
        if (id.isBlank() || title.isBlank()) return null

        val rawPoster = obj.optString("poster_url")
            .ifBlank { obj.optString("poster") }
            .ifBlank { obj.optJSONObject("cover")?.optString("url").orEmpty() }
            .ifBlank { obj.optJSONObject("i")?.optString("imageUrl").orEmpty() }
            .replaceFirst("http://", "https://")
        val ratingNum = obj.optDouble("rating", obj.optDouble("imdbRatingValue", 0.0))
        val ratingStr = if (ratingNum.isFinite() && ratingNum > 0.0) {
            String.format(java.util.Locale.US, "%.1f", ratingNum)
        } else {
            null
        }
        val yearNum = obj.optInt("release_year", 0)
        val yearStr = if (yearNum in 1900..2100) yearNum.toString() else null
        val rawGenre = obj.optString("genre")
        val genres = rawGenre
            .split(",", "/")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val type = obj.optString("type").lowercase()
        val isTv = type == "series" || type == "tv" || obj.optInt("subjectType", 0) == 2

        return MovieSubject(
            id = id,
            name = title,
            poster = rawPoster,
            backdrop = rawPoster.takeIf { it.isNotBlank() },
            rating = ratingStr,
            year = yearStr,
            genres = genres,
            isTvShow = isTv,
            releaseDate = yearStr.orEmpty()
        )
    }

    private fun parseRawDetail(fallbackId: String, data: JSONObject?): MovieSubject? {
        if (data == null) return null
        val subjectObj = data.optJSONObject("subject") ?: data
        val id = subjectObj.optString("subjectId")
            .ifBlank { subjectObj.optString("id") }
            .ifBlank { fallbackId }
        val title = subjectObj.optString("title")
            .ifBlank { subjectObj.optString("name") }
            .ifBlank { subjectObj.optString("l") }
            .trim()
        if (title.isBlank()) return null

        val poster = subjectObj.optJSONObject("cover")?.optString("url").orEmpty()
            .ifBlank { subjectObj.optString("poster_url") }
            .ifBlank { subjectObj.optString("poster") }
            .ifBlank { subjectObj.optJSONObject("i")?.optString("imageUrl").orEmpty() }
            .replaceFirst("http://", "https://")
        val desc = subjectObj.optString("description")
            .ifBlank { subjectObj.optString("overview") }
            .ifBlank { subjectObj.optString("synopsis") }
            .trim()
        val ratingVal = subjectObj.optDouble("imdbRatingValue", subjectObj.optDouble("rating", 0.0))
        val ratingStr = if (ratingVal.isFinite() && ratingVal > 0.0) {
            String.format(java.util.Locale.US, "%.1f", ratingVal)
        } else null
        val releaseDate = subjectObj.optString("releaseDate")
            .ifBlank { subjectObj.optString("y") }
        val yearStr = Regex("(19|20)\\d{2}").find(releaseDate)?.value
        val genres = subjectObj.optString("genre")
            .split(",", "/")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val durationSec = subjectObj.optInt("duration", 0)
        val durationText = when {
            durationSec > 0 -> "${(durationSec / 60).coerceAtLeast(1)} min"
            subjectObj.optString("durationText").isNotBlank() -> subjectObj.optString("durationText")
            else -> null
        }
        val isTv = subjectObj.optInt("subjectType", 0) == 2 ||
            subjectObj.optString("qid").equals("tvSeries", ignoreCase = true)

        return MovieSubject(
            id = id,
            name = title,
            poster = poster,
            backdrop = poster.takeIf { it.isNotBlank() },
            description = desc,
            rating = ratingStr,
            year = yearStr,
            genres = genres,
            isTvShow = isTv,
            duration = durationText,
            releaseDate = releaseDate
        )
    }
}
