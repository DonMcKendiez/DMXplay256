package com.example.data.network

import com.example.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LinkedTrailerCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val backdropUrl: String,
    val trailerVideoId: String,
    val trailerUrl: String,
    val releaseLabel: String,
    val isUpcoming: Boolean,
    val movieSubject: MovieSubject
)

data class VideoPoolFeedBundle(
    val nollywood: List<YouTubeSearchResult> = emptyList(),
    val musicVideos: List<YouTubeSearchResult> = emptyList(),
    val mixtapes: List<YouTubeSearchResult> = emptyList(),
    val comedy: List<YouTubeSearchResult> = emptyList(),
    val sports: List<YouTubeSearchResult> = emptyList(),
    val upcomingTrailers: List<LinkedTrailerCard> = emptyList(),
    val hittingTrailers: List<LinkedTrailerCard> = emptyList(),
    val shorts: List<YouTubeSearchResult> = emptyList()
)

/**
 * Fetches curated YouTube-powered Featured Picks shelves, Shorts categories, and
 * TMDB-linked Upcoming Release & Hitting Trailers attached straight to Movie Cards.
 */
object VideoPoolFeedService {
    private const val CACHE_TTL_MS = 12L * 60_000L

    private val TMDB_KEYS = listOf(
        "15d2ea6d0dc1d476efbca3eba2b9bbfb",
        "3e20e76d6d210b6cb128d17d233b64dc",
        "203f18d6bdc16a8e9a1fa73a6c6da6bc"
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    @Volatile
    private var cachedBundle: VideoPoolFeedBundle? = null
    @Volatile
    private var cachedAtMs: Long = 0L

    private val shortsCache = ConcurrentHashMap<String, Pair<Long, List<YouTubeSearchResult>>>()

    val SHORTS_CATEGORIES = listOf("For You", "Music", "Comedy", "Sports", "Nollywood")

    suspend fun loadCuratedFeeds(forceRefresh: Boolean = false): VideoPoolFeedBundle = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cachedBundle
        if (!forceRefresh && existing != null && (now - cachedAtMs) < CACHE_TTL_MS &&
            (existing.musicVideos.isNotEmpty() || existing.nollywood.isNotEmpty() || existing.upcomingTrailers.isNotEmpty())
        ) {
            return@withContext existing
        }

        val bundle = coroutineScope {
            val nollyDef = async {
                runCatching {
                    val groups = NollywoodYouTubeService.fetchNollywoodGroups(forceRefresh = forceRefresh)
                    groups.map { g ->
                        val ep = g.primaryEpisode
                        YouTubeSearchResult(
                            videoId = ep.videoId,
                            title = g.title,
                            channel = g.channelName,
                            durationText = ep.durationText.ifBlank { if (g.isSeries) "${g.episodes.size} Parts" else "Full Movie" },
                            viewCountText = ep.viewCountText,
                            thumbnailUrl = g.highResThumbnailUrl.ifBlank { g.fallbackThumbnailUrl },
                            url = ep.watchUrl
                        )
                    }.take(16)
                }.getOrDefault(emptyList()).ifEmpty {
                    YouTubeMediaExtractor.searchYouTubeVideos("latest full nollywood movie 2026", limit = 14, searchType = "nollywood")
                }
            }
            val musicDef = async {
                YouTubeMediaExtractor.searchYouTubeVideos("trending official music video 2026", limit = 16)
            }
            val mixDef = async {
                YouTubeMediaExtractor.searchYouTubeVideos("dj mixtape nonstop afrobeats hiphop mix 2026", limit = 16)
            }
            val comedyDef = async {
                YouTubeMediaExtractor.searchYouTubeVideos("trending comedy skits stand up funny 2026", limit = 14)
            }
            val sportsDef = async {
                YouTubeMediaExtractor.searchYouTubeVideos("football sports highlights goals trending 2026", limit = 14)
            }
            val upcomingDef = async { fetchLinkedTrailers(isUpcoming = true) }
            val hittingDef = async { fetchLinkedTrailers(isUpcoming = false) }
            val shortsDef = async { fetchShortsForCategory("For You", forceRefresh = forceRefresh) }

            VideoPoolFeedBundle(
                nollywood = nollyDef.await(),
                musicVideos = musicDef.await(),
                mixtapes = mixDef.await(),
                comedy = comedyDef.await(),
                sports = sportsDef.await(),
                upcomingTrailers = upcomingDef.await(),
                hittingTrailers = hittingDef.await(),
                shorts = shortsDef.await()
            )
        }
        cachedBundle = bundle
        cachedAtMs = now
        bundle
    }

    suspend fun fetchShortsForCategory(
        category: String,
        forceRefresh: Boolean = false
    ): List<YouTubeSearchResult> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = shortsCache[category]
        if (!forceRefresh && cached != null && (now - cached.first) < CACHE_TTL_MS && cached.second.isNotEmpty()) {
            return@withContext cached.second
        }
        val query = when (category) {
            "Music" -> "trending music video remix dance #shorts"
            "Comedy" -> "viral funny comedy skit #shorts"
            "Sports" -> "amazing football basketball sports highlights #shorts"
            "Nollywood" -> "nollywood funny movie scene clip #shorts"
            else -> "viral trending entertainment #shorts"
        }
        val items = YouTubeMediaExtractor.searchYouTubeShorts(query, limit = 20)
        if (items.isNotEmpty()) {
            shortsCache[category] = now to items
        }
        items
    }

    private suspend fun fetchLinkedTrailers(isUpcoming: Boolean): List<LinkedTrailerCard> = withContext(Dispatchers.IO) {
        val movies = fetchTmdbMovieList(isUpcoming)
        if (movies.isEmpty()) {
            val fallbackQ = if (isUpcoming) "official movie trailer 2026 upcoming" else "trending official movie trailer 4k"
            return@withContext YouTubeMediaExtractor.searchYouTubeVideos(fallbackQ, limit = 12).map { yt ->
                val cleanTitle = yt.title
                    .replace(Regex("(?i)\\b(official\\s+)?(teaser\\s+)?trailer\\b.*"), "")
                    .replace(Regex("[|\\-•–—]+\\s*$"), "")
                    .trim()
                    .ifBlank { yt.title }
                val subj = MovieSubject(
                    id = "yt_trailer_${yt.videoId}",
                    name = cleanTitle,
                    poster = yt.thumbnailUrl,
                    backdrop = yt.thumbnailUrl,
                    description = "Official trailer from ${yt.channel}. Watch or download the trailer directly from this card.",
                    isTvShow = false,
                    trailerUrl = yt.url,
                    releaseStatus = if (isUpcoming) "upcoming" else "released",
                    genres = listOf("Trailer")
                )
                LinkedTrailerCard(
                    id = "tr_${yt.videoId}",
                    title = cleanTitle,
                    subtitle = yt.channel.ifBlank { "Official Trailer" },
                    backdropUrl = yt.thumbnailUrl,
                    trailerVideoId = yt.videoId,
                    trailerUrl = yt.url,
                    releaseLabel = if (isUpcoming) "UPCOMING" else "TRENDING",
                    isUpcoming = isUpcoming,
                    movieSubject = subj
                )
            }
        }

        // Resolve official trailer video keys in parallel for top 10 movies
        coroutineScope {
            movies.take(10).map { m ->
                async {
                    val tmdbId = m.id.removePrefix("tmdb_")
                    val ytKey = fetchTmdbTrailerKey(tmdbId)
                    if (ytKey.isNullOrBlank()) {
                        null
                    } else {
                        val trailerUrl = "https://www.youtube.com/watch?v=$ytKey"
                        val linked = m.copy(
                            trailerUrl = trailerUrl,
                            releaseStatus = if (isUpcoming) "upcoming" else (m.releaseStatus ?: "released")
                        )
                        val relLabel = if (isUpcoming) {
                            linked.releaseDate?.takeIf { it.isNotBlank() }?.let { "Releases $it" } ?: "COMING SOON"
                        } else {
                            linked.year?.takeIf { it.isNotBlank() }?.let { "$it • HIT TRAILER" } ?: "HIT TRAILER"
                        }
                        LinkedTrailerCard(
                            id = "tr_${tmdbId}_$ytKey",
                            title = linked.name,
                            subtitle = relLabel,
                            backdropUrl = linked.backdrop?.takeIf { it.isNotBlank() }
                                ?: YouTubeMediaExtractor.bestThumbnailUrl(ytKey),
                            trailerVideoId = ytKey,
                            trailerUrl = trailerUrl,
                            releaseLabel = if (isUpcoming) "UPCOMING" else "HITTING",
                            isUpcoming = isUpcoming,
                            movieSubject = linked
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun fetchTmdbMovieList(isUpcoming: Boolean): List<MovieSubject> {
        val path = if (isUpcoming) "/movie/upcoming?language=en-US&page=1" else "/trending/movie/week?language=en-US"
        for (key in TMDB_KEYS) {
            try {
                val req = Request.Builder()
                    .url("https://api.themoviedb.org/3$path&api_key=$key")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use
                    return buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val id = obj.optInt("id", 0)
                            val title = obj.optString("title", "").trim()
                            if (id <= 0 || title.isBlank()) continue
                            val posterPath = obj.optString("poster_path", "")
                            val backdropPath = obj.optString("backdrop_path", "")
                            val releaseDate = obj.optString("release_date", "")
                            val vote = obj.optDouble("vote_average", 0.0)
                            add(
                                MovieSubject(
                                    id = "tmdb_$id",
                                    name = title,
                                    poster = if (posterPath.isNotBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else "",
                                    backdrop = if (backdropPath.isNotBlank()) "https://image.tmdb.org/t/p/w1280$backdropPath" else null,
                                    description = obj.optString("overview", ""),
                                    year = releaseDate.take(4),
                                    rating = if (vote > 0.0) String.format("%.1f", vote) else null,
                                    isTvShow = false,
                                    releaseDate = releaseDate,
                                    releaseStatus = if (isUpcoming) "upcoming" else "released"
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        return emptyList()
    }

    private fun fetchTmdbTrailerKey(tmdbId: String): String? {
        for (key in TMDB_KEYS) {
            try {
                val req = Request.Builder()
                    .url("https://api.themoviedb.org/3/movie/$tmdbId/videos?api_key=$key&language=en-US")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use
                    var bestKey: String? = null
                    var bestScore = -1
                    for (i in 0 until arr.length()) {
                        val v = arr.optJSONObject(i) ?: continue
                        if (!v.optString("site").equals("YouTube", true)) continue
                        val vid = v.optString("key", "")
                        if (vid.length != 11) continue
                        val type = v.optString("type", "")
                        val official = v.optBoolean("official", false)
                        val score = when {
                            type.equals("Trailer", true) && official -> 100
                            type.equals("Trailer", true) -> 80
                            type.equals("Teaser", true) && official -> 60
                            type.equals("Teaser", true) -> 40
                            else -> 10
                        }
                        if (score > bestScore) {
                            bestScore = score
                            bestKey = vid
                        }
                    }
                    if (bestKey != null) return bestKey
                }
            } catch (_: Exception) {}
        }
        return null
    }
}
