package com.example.data.network

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.ai.UnifiedAiService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class NollywoodChannelConfig(
    val id: String,
    val label: String,
    val searchQuery: String
)

data class NollywoodEpisodeItem(
    val videoId: String,
    val rawTitle: String,
    val partNumber: Int,
    val channelName: String,
    val durationText: String,
    val viewCountText: String,
    val highResThumbnailUrl: String,
    val fallbackThumbnailUrl: String,
    val description: String = "",
    val publishDate: String = ""
) {
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$videoId"
}

data class NollywoodSeriesGroup(
    val groupId: String,
    val title: String,
    val channelName: String,
    val highResThumbnailUrl: String,
    val fallbackThumbnailUrl: String,
    val episodes: List<NollywoodEpisodeItem>,
    val isSeries: Boolean = episodes.size > 1
) {
    val primaryEpisode: NollywoodEpisodeItem get() = episodes.first()
}

data class NollywoodSynopsisResult(
    val synopsis: String,
    val sourceLabel: String,
    val commentsUsed: Int
)

/**
 * Fetches official Nollywood movies & series from YouTube:
 * - Official providers: Uchenna Mbunabo TV, Clinton Joshua TV, Sunny Richie (SUNYRICHY NOLLYTV / NOLLYMOVIES2 / TEK).
 * - Uses YouTube Data API v3 when YOUTUBE_API_KEY is configured; automatically falls back to no-key InnerTube.
 * - Groups multi-part/episode uploads under Series cards.
 * - Synthesizes movie synopses from real video descriptions + top viewer comments via UnifiedAiService.
 */
object NollywoodYouTubeService {
    private const val TAG = "NollywoodYtService"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    val OFFICIAL_CHANNELS = listOf(
        NollywoodChannelConfig("uchenna", "Uchenna Mbunabo TV", "Uchenna Mbunabo TV full nollywood movie"),
        NollywoodChannelConfig("clinton", "Clinton Joshua TV", "Clinton Joshua TV full nollywood movie"),
        NollywoodChannelConfig("uche_nancy", "Uche Nancy TV", "Uche Nancy TV full nollywood movie"),
        NollywoodChannelConfig("sunyrichy", "Sunny Richie TV", "SUNYRICHY NOLLYTV full nollywood movie"),
        NollywoodChannelConfig("sunyrichy2", "SunyRichy Movies 2", "SUNYRICHY NOLLYMOVIES2 full movie"),
        NollywoodChannelConfig("uchenna_classics", "Uchenna Classics", "Uchenna Mbunabo Classics nollywood movie")
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(24, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    @Volatile
    private var cachedGroups: List<NollywoodSeriesGroup> = emptyList()
    @Volatile
    private var cachedAtMs: Long = 0L

    private fun configuredApiKey(): String {
        val raw = runCatching { BuildConfig.YOUTUBE_API_KEY.trim() }.getOrDefault("")
        return if (raw.isNotBlank() && !raw.equals("NOT_CONFIGURED", ignoreCase = true)) raw else ""
    }

    private fun synopsisCacheFile(context: Context) = File(context.cacheDir, "dmx_nollywood_synopses.json")

    suspend fun fetchNollywoodGroups(
        channelFilterId: String? = null,
        forceRefresh: Boolean = false
    ): List<NollywoodSeriesGroup> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedGroups.isNotEmpty() && (now - cachedAtMs) < 15 * 60 * 1000L) {
            return@withContext filterGroups(cachedGroups, channelFilterId)
        }

        val apiKey = configuredApiKey()
        val fetchedEpisodes = coroutineScope {
            OFFICIAL_CHANNELS.map { cfg ->
                async {
                    val items = if (apiKey.isNotBlank()) {
                        fetchViaDataApiV3(apiKey, cfg.searchQuery, cfg.label)
                            .ifEmpty { fetchViaInnerTube(cfg.searchQuery, cfg.label) }
                    } else {
                        fetchViaInnerTube(cfg.searchQuery, cfg.label)
                    }
                    items
                }
            }.awaitAll().flatten()
        }.distinctBy { it.videoId }

        val grouped = groupIntoSeries(fetchedEpisodes)
        if (grouped.isNotEmpty()) {
            cachedGroups = grouped
            cachedAtMs = now
        }
        filterGroups(grouped, channelFilterId).sortedByDescending { grp ->
            val followBoost = if (com.example.firebase.SocialEngagementRepository.isChannelBoosted(grp.channelName)) 1000 else 0
            followBoost + (if (grp.isSeries) 100 + grp.episodes.size else 1)
        }
    }

    private fun filterGroups(groups: List<NollywoodSeriesGroup>, filterId: String?): List<NollywoodSeriesGroup> {
        if (filterId.isNullOrBlank() || filterId == "all") return groups
        val target = OFFICIAL_CHANNELS.firstOrNull { it.id == filterId }?.label ?: return groups
        val token = target.substringBefore(" ").lowercase(Locale.US)
        return groups.filter { it.channelName.lowercase(Locale.US).contains(token) }
    }

    private fun fetchViaDataApiV3(apiKey: String, query: String, fallbackLabel: String): List<NollywoodEpisodeItem> {
        return try {
            val encQ = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoDuration=long&maxResults=12&q=$encQ&key=$apiKey"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return emptyList()
                buildList {
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val vid = obj.optJSONObject("id")?.optString("videoId", "").orEmpty()
                        val sn = obj.optJSONObject("snippet") ?: continue
                        val title = sn.optString("title", "").trim()
                        if (vid.isBlank() || title.isBlank()) continue
                        val thumbs = sn.optJSONObject("thumbnails")
                        val fallback = thumbs?.optJSONObject("high")?.optString("url", "")
                            ?.takeIf { it.startsWith("http") }
                            ?: YouTubeMediaExtractor.fallbackThumbnailUrl(vid)
                        add(
                            NollywoodEpisodeItem(
                                videoId = vid,
                                rawTitle = title,
                                partNumber = extractPartNumber(title),
                                channelName = sn.optString("channelTitle", fallbackLabel).ifBlank { fallbackLabel },
                                durationText = "Full Movie",
                                viewCountText = "",
                                highResThumbnailUrl = YouTubeMediaExtractor.bestThumbnailUrl(vid),
                                fallbackThumbnailUrl = fallback,
                                description = sn.optString("description", ""),
                                publishDate = sn.optString("publishedAt", "").take(10)
                            )
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "YouTube Data API v3 Nollywood fetch failed: ${e.message}")
            emptyList()
        }
    }

    private suspend fun fetchViaInnerTube(query: String, fallbackLabel: String): List<NollywoodEpisodeItem> {
        val raw = YouTubeMediaExtractor.searchYouTubeVideos(query, limit = 14, searchType = "nollywood")
        if (raw.isNotEmpty()) {
            return raw.map { r ->
                NollywoodEpisodeItem(
                    videoId = r.videoId,
                    rawTitle = r.title,
                    partNumber = extractPartNumber(r.title),
                    channelName = r.channel.ifBlank { fallbackLabel },
                    durationText = r.durationText,
                    viewCountText = r.viewCountText,
                    highResThumbnailUrl = YouTubeMediaExtractor.bestThumbnailUrl(r.videoId),
                    fallbackThumbnailUrl = r.thumbnailUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(r.videoId) }
                )
            }
        }
        return fetchViaWorkerNollywood(query, fallbackLabel)
    }

    private fun fetchViaWorkerNollywood(query: String, fallbackLabel: String): List<NollywoodEpisodeItem> {
        return try {
            val encQ = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://api.dmxplay.site/api/nollywood?q=$encQ")
                .header("Accept", "application/json")
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val vid = obj.optString("videoId", "")
                        val title = obj.optString("title", "")
                        if (vid.isBlank() || title.isBlank()) continue
                        add(
                            NollywoodEpisodeItem(
                                videoId = vid,
                                rawTitle = title,
                                partNumber = extractPartNumber(title),
                                channelName = obj.optString("channel", fallbackLabel).ifBlank { fallbackLabel },
                                durationText = obj.optString("duration", "Full Movie"),
                                viewCountText = obj.optString("views", ""),
                                highResThumbnailUrl = obj.optString("backdrop", YouTubeMediaExtractor.bestThumbnailUrl(vid)),
                                fallbackThumbnailUrl = obj.optString("poster", YouTubeMediaExtractor.fallbackThumbnailUrl(vid))
                            )
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Worker Nollywood fallback failed: ${e.message}")
            emptyList()
        }
    }

    private val PART_REGEX = Regex(
        """(?i)(?:part|pt\.?|episode|ep\.?|chapter)\s*(\d{1,3})|[\(\[]\s*(\d{1,2})\s*[\)\]]|\bS(\d+)E(\d+)\b"""
    )
    private val NOISE_REGEX = Regex(
        """(?i)(?:full\s*(?:nigerian\s*)?(?:nollywood\s*)?movie|nollywood\s*(?:movies?|latest|202\d)|uchenna\s*mbunabo\s*(?:tv|classics)?|clinton\s*joshua\s*tv|sunyrichy(?:tek)?\s*(?:nollytv|nollymovies2?|movies)?|latest\s*202\d\s*movie|202\d\s*latest|hd\s*full|official\s*video|premiere|\|\s*.*$)"""
    )

    fun extractPartNumber(title: String): Int {
        val m = PART_REGEX.find(title) ?: return 1
        return m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toIntOrNull() ?: 1
    }

    fun normalizeSeriesTitle(rawTitle: String): String {
        var clean = rawTitle
            .replace(PART_REGEX, " ")
            .replace(NOISE_REGEX, " ")
            .replace(Regex("""[|•–—\-_]+"""), " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        if (clean.length < 3) clean = rawTitle.substringBefore("|").substringBefore("-").trim()
        return clean.ifBlank { rawTitle }
    }

    fun groupIntoSeries(episodes: List<NollywoodEpisodeItem>): List<NollywoodSeriesGroup> {
        val buckets = linkedMapOf<String, MutableList<NollywoodEpisodeItem>>()
        for (ep in episodes) {
            val base = normalizeSeriesTitle(ep.rawTitle)
            val key = base.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(32)
            if (key.isBlank()) continue
            buckets.getOrPut(key) { mutableListOf() }.add(ep)
        }
        return buckets.entries.map { (key, list) ->
            val sorted = list.distinctBy { it.videoId }.sortedBy { it.partNumber }
            val lead = sorted.first()
            val displayTitle = normalizeSeriesTitle(lead.rawTitle)
            val hasExplicitPart = sorted.any { PART_REGEX.containsMatchIn(it.rawTitle) }
            NollywoodSeriesGroup(
                groupId = "nolly_$key",
                title = displayTitle,
                channelName = lead.channelName,
                highResThumbnailUrl = lead.highResThumbnailUrl,
                fallbackThumbnailUrl = lead.fallbackThumbnailUrl,
                episodes = sorted,
                isSeries = sorted.size > 1 || hasExplicitPart
            )
        }.sortedByDescending { if (it.isSeries) 100 + it.episodes.size else 1 }
    }

    /**
     * Fetches raw YouTube description immediately (no AI quota spent) for Raw-First display.
     */
    suspend fun fetchRawDescription(episode: NollywoodEpisodeItem): String = withContext(Dispatchers.IO) {
        episode.description.ifBlank { fetchInnerTubeDescription(episode.videoId) }
    }

    /**
     * Generates (and caches) a spoiler-light Nollywood movie synopsis from the actual
     * YouTube video description and top viewer comments via UnifiedAiService.
     */
    suspend fun getOrGenerateAiSynopsis(
        context: Context,
        episode: NollywoodEpisodeItem,
        forceRefresh: Boolean = false
    ): NollywoodSynopsisResult? = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            loadCachedSynopsis(context, episode.videoId)?.let { return@withContext it }
        }

        val apiKey = configuredApiKey()
        val description = episode.description.ifBlank { fetchInnerTubeDescription(episode.videoId) }
        val comments = if (apiKey.isNotBlank()) {
            fetchCommentsViaDataApi(apiKey, episode.videoId).ifEmpty { emptyList() }
        } else {
            emptyList()
        }

        val prompt = buildString {
            appendLine("Write a compelling, spoiler-free movie synopsis (3-4 sentences) for the Nollywood film/series \"${episode.rawTitle}\" from ${episode.channelName}.")
            if (description.isNotBlank()) {
                appendLine("Official YouTube Description:")
                appendLine(description.take(1200))
            }
            if (comments.isNotEmpty()) {
                appendLine("Viewer Comments (use only to capture themes, vibe, and emotional tone — no spoilers):")
                comments.take(10).forEach { appendLine("- ${it.take(220)}") }
            }
            append("Write in polished streaming-catalog prose. Do NOT mention YouTube comments, hashtags, or subscribe calls. Avoid ending spoilers.")
        }

        val aiRes = UnifiedAiService.generateText(
            context = context,
            prompt = prompt,
            maxOutputTokens = 320
        ) ?: return@withContext null

        val sourceLabel = buildString {
            append(if (aiRes.usedPersonalKey) "Gemini (Your Key)" else "Gemini AI")
            if (comments.isNotEmpty()) append(" • Desc + ${comments.size} Comments")
            else if (description.isNotBlank()) append(" • From Description")
        }
        val result = NollywoodSynopsisResult(
            synopsis = aiRes.text,
            sourceLabel = sourceLabel,
            commentsUsed = comments.size
        )
        saveCachedSynopsis(context, episode.videoId, result)
        result
    }

    private fun fetchCommentsViaDataApi(apiKey: String, videoId: String): List<String> {
        return try {
            val url = "https://www.googleapis.com/youtube/v3/commentThreads?part=snippet&videoId=$videoId&maxResults=12&order=relevance&textFormat=plainText&key=$apiKey"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val txt = arr.optJSONObject(i)
                            ?.optJSONObject("snippet")
                            ?.optJSONObject("topLevelComment")
                            ?.optJSONObject("snippet")
                            ?.optString("textDisplay", "")
                            ?.trim()
                            .orEmpty()
                        if (txt.length >= 12) add(txt)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchInnerTubeDescription(videoId: String): String {
        return try {
            val body = JSONObject().apply {
                put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB")
                            .put("clientVersion", "2.20260205.04.01")
                            .put("hl", "en")
                    )
                )
                put("videoId", videoId)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", DESKTOP_UA)
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("videoDetails")
                    ?.optString("shortDescription", "")
                    .orEmpty()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun loadCachedSynopsis(context: Context, videoId: String): NollywoodSynopsisResult? = runCatching {
        val f = synopsisCacheFile(context)
        if (!f.exists()) return@runCatching null
        val obj = JSONObject(f.readText()).optJSONObject(videoId) ?: return@runCatching null
        val text = obj.optString("synopsis", "").takeIf { it.isNotBlank() } ?: return@runCatching null
        NollywoodSynopsisResult(
            synopsis = text,
            sourceLabel = obj.optString("source", "Gemini AI"),
            commentsUsed = obj.optInt("commentsUsed", 0)
        )
    }.getOrNull()

    private fun saveCachedSynopsis(context: Context, videoId: String, result: NollywoodSynopsisResult) = runCatching {
        val f = synopsisCacheFile(context)
        val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        root.put(
            videoId,
            JSONObject()
                .put("synopsis", result.synopsis)
                .put("source", result.sourceLabel)
                .put("commentsUsed", result.commentsUsed)
        )
        f.writeText(root.toString())
    }
}
