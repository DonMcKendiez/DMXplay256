package com.example.data.network

import android.util.Log
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class RadioPlace(
    val id: String,
    val title: String,
    val country: String,
    val size: Int = 0
)

data class RadioStation(
    val id: String,
    val title: String,
    val subtitle: String,
    val country: String = "",
    val placeId: String = ""
) {
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = id,
        source = MusicSource.RADIO,
        title = title,
        artist = subtitle.ifBlank { country.ifBlank { "Live Radio" } },
        album = "Radio Garden • LIVE",
        artworkUrl = "",
        durationSec = 0L,
        streamUrl = "https://radio.garden/api/ara/content/listen/$id/channel.mp3",
        subtitleText = "LIVE • ${subtitle.ifBlank { country }}"
    )
}

object RadioGardenClient {
    private const val TAG = "RadioGardenClient"
    private const val BASE = "https://radio.garden/api"

    private val client = OkHttpClient.Builder()
        .dns(AppDohDns)
        .connectionPool(AppDohDns.registerConnectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES)))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // Non-redirecting client to read the broadcaster Icecast/Shoutcast Location header from HTTP 302
    private val redirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    @Volatile
    private var cachedPlaces: List<RadioPlace>? = null
    @Volatile
    private var cachedPlacesAt = 0L
    private val placeStationsCache = ConcurrentHashMap<String, List<RadioStation>>()

    suspend fun getPlaces(forceRefresh: Boolean = false): Result<List<RadioPlace>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cachedPlaces
        if (!forceRefresh && existing != null && (now - cachedPlacesAt < 30L * 60 * 1000L)) {
            return@withContext Result.success(existing)
        }
        try {
            val req = Request.Builder()
                .url("$BASE/ara/content/places")
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Radio Garden places error (${resp.code})"))
                }
                resp.body?.string() ?: return@withContext Result.failure(IllegalStateException("Empty Radio Garden response"))
            }
            val listArr = JSONObject(body).optJSONObject("data")?.optJSONArray("list")
                ?: return@withContext Result.success(emptyList())
            val places = buildList {
                for (i in 0 until listArr.length()) {
                    val obj = listArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val title = obj.optString("title").trim()
                    if (id.isEmpty() || title.isEmpty()) continue
                    add(
                        RadioPlace(
                            id = id,
                            title = title,
                            country = obj.optString("country").trim(),
                            size = obj.optInt("size", 0)
                        )
                    )
                }
            }.sortedByDescending { it.size }
            cachedPlaces = places
            cachedPlacesAt = now
            Result.success(places)
        } catch (e: Exception) {
            Log.w(TAG, "getPlaces failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getStationsForPlace(placeId: String, placeLabel: String = ""): Result<List<RadioStation>> =
        withContext(Dispatchers.IO) {
            placeStationsCache[placeId]?.let { return@withContext Result.success(it) }
            try {
                val req = Request.Builder()
                    .url("$BASE/ara/content/page/$placeId/channels")
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .build()
                val body = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Stations unavailable (${resp.code})"))
                    }
                    resp.body?.string() ?: return@withContext Result.failure(IllegalStateException("Empty station list"))
                }
                val content = JSONObject(body).optJSONObject("data")?.optJSONArray("content")
                    ?: return@withContext Result.success(emptyList())
                val stations = mutableListOf<RadioStation>()
                for (i in 0 until content.length()) {
                    val section = content.optJSONObject(i) ?: continue
                    val items = section.optJSONArray("items") ?: continue
                    for (j in 0 until items.length()) {
                        val item = items.optJSONObject(j) ?: continue
                        val href = item.optString("href")
                        val chId = href.substringAfterLast("/").takeIf { it.isNotBlank() } ?: continue
                        val title = item.optString("title").trim()
                        if (title.isEmpty()) continue
                        val subtitle = item.optString("subtitle").ifBlank { placeLabel }
                        stations.add(
                            RadioStation(
                                id = chId,
                                title = title,
                                subtitle = subtitle,
                                country = placeLabel,
                                placeId = placeId
                            )
                        )
                    }
                }
                val distinct = stations.distinctBy { it.id }
                placeStationsCache[placeId] = distinct
                Result.success(distinct)
            } catch (e: Exception) {
                Log.w(TAG, "getStationsForPlace($placeId) failed: ${e.message}")
                Result.failure(e)
            }
        }

    suspend fun search(query: String): Result<List<RadioStation>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val req = Request.Builder()
                .url("$BASE/search?q=$encoded")
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Radio search failed (${resp.code})"))
                }
                resp.body?.string() ?: return@withContext Result.failure(IllegalStateException("Empty search response"))
            }
            val hits = JSONObject(body).optJSONObject("hits")?.optJSONArray("hits")
                ?: return@withContext Result.success(emptyList())
            val stations = mutableListOf<RadioStation>()
            for (i in 0 until hits.length()) {
                val src = hits.optJSONObject(i)?.optJSONObject("_source") ?: continue
                val type = src.optString("type")
                if (type != "channel") continue
                val url = src.optString("url")
                val id = url.substringAfterLast("/").takeIf { it.isNotBlank() } ?: continue
                val title = src.optString("title").trim()
                val subtitle = src.optString("subtitle").trim()
                if (title.isEmpty()) continue
                stations.add(
                    RadioStation(
                        id = id,
                        title = title,
                        subtitle = subtitle,
                        country = subtitle.substringAfterLast(",").trim()
                    )
                )
            }
            Result.success(stations.distinctBy { it.id })
        } catch (e: Exception) {
            Log.w(TAG, "search($trimmed) failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun resolveLiveStreamUrl(channelId: String): String = withContext(Dispatchers.IO) {
        val endpoint = "$BASE/ara/content/listen/$channelId/channel.mp3"
        return@withContext try {
            val req = Request.Builder()
                .url(endpoint)
                .head()
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .build()
            redirectClient.newCall(req).execute().use { resp ->
                val loc = resp.header("Location")
                if (!loc.isNullOrBlank()) loc else endpoint
            }
        } catch (_: Exception) {
            endpoint
        }
    }
}
