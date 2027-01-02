package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.data.network.NollywoodSeriesGroup
import com.example.data.network.NollywoodYouTubeService
import com.example.data.network.YouTubeMediaExtractor
import com.example.firebase.SocialEngagementRepository
import com.example.ui.theme.*
import com.example.util.MediaSourceRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Shared poster styling spec used across Home and Actor Profile movie grids. */
val UnifiedPosterShape = RoundedCornerShape(10.dp)
const val UNIFIED_POSTER_ASPECT_RATIO = 2f / 3f

data class NollywoodChannelCardModel(
    val id: String,
    val name: String,
    val handle: String,
    val searchQuery: String,
    val avatarUrl: String = "",
    val bannerUrl: String = "",
    val description: String = "",
    val subscriberLabel: String = "",
    val movies: List<NollywoodSeriesGroup> = emptyList()
)

object NollywoodChannelDirectory {
    private val defaultChannels = listOf(
        NollywoodChannelCardModel(
            id = "uchenna",
            name = "Uchenna Mbunabo TV",
            handle = "@UchennaMbunaboTV",
            searchQuery = "Uchenna Mbunabo TV full nollywood movie",
            description = "Blockbuster Nollywood dramas, romance & family movies."
        ),
        NollywoodChannelCardModel(
            id = "clinton",
            name = "Clinton Joshua TV",
            handle = "@ClintonJoshuaTV",
            searchQuery = "Clinton Joshua TV full nollywood movie",
            description = "Trending Nigerian full-length movies & premieres."
        ),
        NollywoodChannelCardModel(
            id = "uche_nancy",
            name = "Uche Nancy TV",
            handle = "@UcheNancyTV",
            searchQuery = "Uche Nancy TV full nollywood movie",
            description = "Royal, village & contemporary Nollywood stories."
        ),
        NollywoodChannelCardModel(
            id = "sunyrichy",
            name = "Sunny Richie Nollywood TV",
            handle = "@SUNYRICHYNOLLYTV",
            searchQuery = "SUNYRICHY NOLLYTV full nollywood movie",
            description = "Official Sunny Richie Nollywood full movies & series."
        ),
        NollywoodChannelCardModel(
            id = "ruth_kadiri",
            name = "Ruth Kadiri 247",
            handle = "@RuthKadiri247",
            searchQuery = "Ruth Kadiri 247 full nollywood movie",
            description = "Popular romantic comedies and modern Nigerian cinema."
        ),
        NollywoodChannelCardModel(
            id = "maurice_sam",
            name = "Maurice Sam TV",
            handle = "@MauriceSamTV",
            searchQuery = "Maurice Sam TV full nollywood movie",
            description = "Hit contemporary Nollywood dramas starring Maurice Sam."
        ),
        NollywoodChannelCardModel(
            id = "sunyrichy2",
            name = "SunyRichy Movies 2",
            handle = "@SUNYRICHYNOLLYMOVIES2",
            searchQuery = "SUNYRICHY NOLLYMOVIES2 full movie",
            description = "Fresh movie uploads and multi-part Nollywood series."
        ),
        NollywoodChannelCardModel(
            id = "uchenna_classics",
            name = "Uchenna Classics",
            handle = "@UchennaMbunaboClassics",
            searchQuery = "Uchenna Mbunabo Classics nollywood movie",
            description = "Fan-favorite classic Nigerian movies & throwback hits."
        )
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var cachedChannels: List<NollywoodChannelCardModel> = emptyList()
    @Volatile
    private var cachedAtMs: Long = 0L

    private fun configuredApiKey(): String {
        val raw = runCatching { BuildConfig.YOUTUBE_API_KEY.trim() }.getOrDefault("")
        return if (raw.isNotBlank() && !raw.equals("NOT_CONFIGURED", ignoreCase = true)) raw else ""
    }

    private fun formatSubscribers(countStr: String): String {
        val count = countStr.toLongOrNull() ?: return ""
        return when {
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM subscribers", count / 1_000_000.0)
            count >= 1_000L -> String.format(Locale.US, "%.0fK subscribers", count / 1_000.0)
            else -> "$count subscribers"
        }
    }

    private fun fetchChannelBrandingFromV3(apiKey: String, queryName: String): Triple<String, String, String>? {
        return try {
            val enc = URLEncoder.encode(queryName, "UTF-8")
            val searchUrl = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=channel&maxResults=1&q=$enc&key=$apiKey"
            val chId = client.newCall(Request.Builder().url(searchUrl).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                JSONObject(resp.body?.string().orEmpty())
                    .optJSONArray("items")?.optJSONObject(0)
                    ?.optJSONObject("id")?.optString("channelId", "").orEmpty()
            }
            if (chId.isBlank()) return null
            val detailUrl = "https://www.googleapis.com/youtube/v3/channels?part=snippet,brandingSettings,statistics&id=$chId&key=$apiKey"
            client.newCall(Request.Builder().url(detailUrl).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val item = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items")?.optJSONObject(0) ?: return null
                val avatar = item.optJSONObject("snippet")?.optJSONObject("thumbnails")
                    ?.optJSONObject("high")?.optString("url", "")
                    .orEmpty()
                val banner = item.optJSONObject("brandingSettings")?.optJSONObject("image")
                    ?.optString("bannerExternalUrl", "")
                    .orEmpty()
                val subs = formatSubscribers(item.optJSONObject("statistics")?.optString("subscriberCount", "").orEmpty())
                Triple(avatar, banner, subs)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadPopularChannels(forceRefresh: Boolean = false): List<NollywoodChannelCardModel> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedChannels.isNotEmpty() && (now - cachedAtMs) < 30 * 60_000L) {
            return@withContext cachedChannels
        }

        val apiKey = configuredApiKey()
        val allGroups = runCatching { NollywoodYouTubeService.fetchNollywoodGroups() }.getOrDefault(emptyList())

        val populated = coroutineScope {
            defaultChannels.map { base ->
                async {
                    val token = base.name.substringBefore(" ").lowercase(Locale.US)
                    val matchedMovies = allGroups.filter { grp ->
                        grp.channelName.lowercase(Locale.US).contains(token) ||
                            (base.id == "sunyrichy" && grp.channelName.lowercase(Locale.US).contains("suny"))
                    }
                    val v3Meta = if (apiKey.isNotBlank()) fetchChannelBrandingFromV3(apiKey, base.name) else null
                    val fallbackThumb = matchedMovies.firstOrNull()?.highResThumbnailUrl.orEmpty()
                    val moviesToUse = if (matchedMovies.isNotEmpty()) matchedMovies else {
                        // Fetch directly for channels not included in the initial default list (e.g. Ruth Kadiri 247, Maurice Sam TV)
                        val extra = runCatching {
                            YouTubeMediaExtractor.searchYouTubeVideos(query = base.searchQuery, limit = 12)
                        }.getOrDefault(emptyList())
                        extra.map { yt ->
                            NollywoodSeriesGroup(
                                groupId = "nolly_${yt.videoId}",
                                title = yt.title,
                                channelName = yt.channel.ifBlank { base.name },
                                highResThumbnailUrl = yt.thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(yt.videoId) },
                                fallbackThumbnailUrl = YouTubeMediaExtractor.fallbackThumbnailUrl(yt.videoId),
                                episodes = listOf(
                                    com.example.data.network.NollywoodEpisodeItem(
                                        videoId = yt.videoId,
                                        rawTitle = yt.title,
                                        partNumber = 1,
                                        channelName = yt.channel.ifBlank { base.name },
                                        durationText = yt.durationText,
                                        viewCountText = yt.viewCountText,
                                        highResThumbnailUrl = yt.thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(yt.videoId) },
                                        fallbackThumbnailUrl = YouTubeMediaExtractor.fallbackThumbnailUrl(yt.videoId)
                                    )
                                ),
                                isSeries = false
                            )
                        }
                    }
                    base.copy(
                        avatarUrl = v3Meta?.first?.takeIf { it.isNotBlank() }
                            ?: moviesToUse.firstOrNull()?.highResThumbnailUrl
                            ?: fallbackThumb,
                        bannerUrl = v3Meta?.second?.takeIf { it.isNotBlank() }
                            ?: moviesToUse.getOrNull(1)?.highResThumbnailUrl
                            ?: moviesToUse.firstOrNull()?.highResThumbnailUrl
                            ?: fallbackThumb,
                        subscriberLabel = v3Meta?.third.orEmpty().ifBlank { "${moviesToUse.size} movies" },
                        movies = moviesToUse
                    )
                }
            }.awaitAll()
        }

        if (populated.any { it.movies.isNotEmpty() }) {
            cachedChannels = populated
            cachedAtMs = now
        }
        populated
    }
}

/**
 * Home Page horizontal "Popular Channels" showcase row styled after Featured Picks.
 */
@Composable
fun HomePopularChannelsShelf(
    channels: List<NollywoodChannelCardModel>,
    onChannelClick: (NollywoodChannelCardModel) -> Unit
) {
    if (channels.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Popular Channels",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = "NOLLYWOOD TV",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = CyanAccent,
                letterSpacing = 0.8.sp
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(channels, key = { "pop_ch_${it.id}" }) { channel ->
                Surface(
                    onClick = { onChannelClick(channel) },
                    shape = UnifiedPosterShape,
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(268.dp)
                        .height(160.dp)
                        .testTag("popular_channel_card_${channel.id}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (channel.bannerUrl.isNotBlank()) {
                            AsyncImage(
                                model = channel.bannerUrl,
                                contentDescription = channel.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.18f),
                                            ObsidianDark.copy(alpha = 0.58f),
                                            ObsidianDark.copy(alpha = 0.94f)
                                        )
                                    )
                                )
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ElectricBlue.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "${channel.movies.size} TITLES",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = SapphireElevated,
                                border = BorderStroke(2.dp, CyanAccent.copy(alpha = 0.85f)),
                                modifier = Modifier.size(48.dp)
                            ) {
                                AsyncImage(
                                    model = channel.avatarUrl.ifBlank { channel.bannerUrl },
                                    contentDescription = "${channel.name} avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.Verified,
                                        contentDescription = "Verified channel",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = channel.subscriberLabel.ifBlank { channel.handle },
                                    color = Color.White.copy(alpha = 0.82f),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated full-screen Channel Detail Page showing channel banner, avatar, stats,
 * follow toggle, and full movie catalog using unified 10dp / 2:3 poster styling.
 */
@Composable
fun NollywoodChannelDetailScreen(
    channel: NollywoodChannelCardModel,
    onPlayMovieGroup: (NollywoodSeriesGroup) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isFollowed by remember(channel.name) {
        mutableStateOf(SocialEngagementRepository.isChannelFollowed(channel.name))
    }

    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .testTag("nollywood_channel_detail_${channel.id}")
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(bottom = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(span = { GridItemSpan(3) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                    ) {
                        if (channel.bannerUrl.isNotBlank()) {
                            AsyncImage(
                                model = channel.bannerUrl,
                                contentDescription = "${channel.name} banner",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.45f),
                                            Color.Transparent,
                                            ObsidianDark
                                        )
                                    )
                                )
                        )
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(8.dp)
                                .background(ObsidianDark.copy(alpha = 0.65f), CircleShape)
                                .testTag("channel_detail_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = SapphireElevated,
                            border = BorderStroke(2.dp, CyanAccent),
                            modifier = Modifier.size(68.dp)
                        ) {
                            AsyncImage(
                                model = channel.avatarUrl.ifBlank { channel.bannerUrl },
                                contentDescription = channel.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = channel.name,
                                    color = TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(Icons.Filled.Verified, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = listOf(channel.handle, channel.subscriberLabel).filter { it.isNotBlank() }.joinToString(" • "),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val result = SocialEngagementRepository.toggleFollowChannel(context, channel.name, "youtube")
                                    result.onSuccess { nowFollowed -> isFollowed = nowFollowed }
                                }
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isFollowed) SapphireElevated else ElectricBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("channel_follow_button")
                        ) {
                            if (isFollowed) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = if (isFollowed) "Following" else "Follow",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (channel.description.isNotBlank()) {
                        Text(
                            text = channel.description,
                            color = TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }

                    Text(
                        text = "Movies & Series (${channel.movies.size})",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
                    )
                }
            }

            items(channel.movies, key = { it.groupId }) { group ->
                val ep = group.primaryEpisode
                Column(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .clickable { onPlayMovieGroup(group) }
                        .testTag("channel_movie_${ep.videoId}"),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        shape = UnifiedPosterShape,
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(UNIFIED_POSTER_ASPECT_RATIO)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = group.highResThumbnailUrl.ifBlank { group.fallbackThumbnailUrl },
                                contentDescription = group.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = ElectricBlue.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                            ) {
                                Text(
                                    text = if (group.isSeries) "SERIES" else "FULL MOVIE",
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    MediaSourceRouter.requestYouTubeDownload(
                                        id = ep.videoId,
                                        title = group.title,
                                        subtitle = channel.name,
                                        url = ep.watchUrl,
                                        thumbnailUrl = group.highResThumbnailUrl
                                    )
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download ${group.title}",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(30.dp)
                                    .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                                    .padding(4.dp)
                            )
                        }
                    }
                    Text(
                        text = group.title,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}
