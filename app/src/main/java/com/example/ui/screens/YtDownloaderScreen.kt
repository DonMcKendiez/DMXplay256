package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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
import com.example.data.model.MovieSubject
import com.example.data.network.DownloadFormatKind
import com.example.data.network.LinkedTrailerCard
import com.example.data.network.VideoPoolFeedBundle
import com.example.data.network.VideoPoolFeedService
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import com.example.downloads.SmartDownloadManager
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.*
import com.example.util.MediaSourceRouter
import kotlinx.coroutines.launch

/**
 * Reusable frosted blue format/quality picker sheet used exclusively for YouTube-sourced media
 * across Home, Unified Search, Video Pool, Music Card, Movie Card trailers, and Shorts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaFormatPickerSheet(
    title: String,
    subtitle: String,
    thumbnailUrl: String,
    onSelectFormat: (DownloadFormatKind) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SapphireElevated)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = CyanAccent,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = BorderGlow.copy(alpha = 0.6f))

            Text(
                text = "Audio (Offline Music)",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            FormatOptionGrid(
                options = DownloadFormatKind.entries.filter { it.isAudio },
                onSelect = {
                    onSelectFormat(it)
                    onDismiss()
                }
            )

            Text(
                text = "Video (Music Video / Movie)",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            FormatOptionGrid(
                options = DownloadFormatKind.entries.filter { !it.isAudio },
                onSelect = {
                    onSelectFormat(it)
                    onDismiss()
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun FormatOptionGrid(
    options: List<DownloadFormatKind>,
    onSelect: (DownloadFormatKind) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { opt ->
                    Surface(
                        onClick = { onSelect(opt) },
                        shape = RoundedCornerShape(16.dp),
                        color = SapphireElevated,
                        border = BorderStroke(
                            1.dp,
                            if (opt.isAudio) CyanAccent.copy(alpha = 0.4f) else RoyalBlueGlow.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("format_${opt.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (opt.isAudio) Icons.Filled.MusicNote else Icons.Filled.Videocam,
                                contentDescription = null,
                                tint = if (opt.isAudio) CyanAccent else RoyalBlueGlow,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = opt.label,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

private val VIDEO_POOL_CATEGORIES = listOf(
    "All",
    "Music Videos",
    "Mixtapes",
    "Nollywood",
    "Comedy",
    "Sports",
    "Trailers"
)

/**
 * Video Pool Hub — intentionally search-free curated discovery space for YouTube-powered
 * Music Videos, Mixtapes & Non-Stops, Nollywood, Comedy, Sports, Trailers, and Shorts.
 * All searching lives exclusively in the unified Search page.
 */
@Composable
fun YtDownloaderScreen(
    onPlayVideo: ((YouTubeSearchResult) -> Unit)? = null,
    onOpenMovieCard: ((MovieSubject) -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedCategory by remember { mutableStateOf("All") }
    var bundle by remember { mutableStateOf(VideoPoolFeedBundle()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    val loadPool: (Boolean) -> Unit = { force ->
        scope.launch {
            isLoading = true
            loadError = null
            runCatching {
                VideoPoolFeedService.loadCuratedFeeds(forceRefresh = force)
            }.onSuccess { loaded ->
                bundle = loaded
                val hasAny = loaded.musicVideos.isNotEmpty() ||
                    loaded.mixtapes.isNotEmpty() ||
                    loaded.nollywood.isNotEmpty() ||
                    loaded.comedy.isNotEmpty() ||
                    loaded.sports.isNotEmpty() ||
                    loaded.upcomingTrailers.isNotEmpty() ||
                    loaded.hittingTrailers.isNotEmpty()
                if (!hasAny) {
                    loadError = "Video Pool is temporarily unavailable. Check your connection and retry."
                }
            }.onFailure {
                loadError = "Could not load Video Pool feeds right now."
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        SmartDownloadManager.ensureInitialized(context)
        loadPool(false)
    }

    if (onBack != null) {
        BackHandler { onBack() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header — strictly zero search bar
            item(key = "vp_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onBack != null) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("video_pool_back")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                            }
                        }
                        Column {
                            Text(
                                text = "Video Pool",
                                color = TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Curated videos, mixtapes, Nollywood & Shorts",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = { loadPool(true) },
                        modifier = Modifier.testTag("video_pool_refresh")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh Video Pool", tint = CyanAccent)
                    }
                }
            }

            // Prominent Watch Shorts Launcher Banner
            item(key = "vp_shorts_banner") {
                Surface(
                    onClick = {
                        MediaSourceRouter.openShorts(
                            items = bundle.shorts.ifEmpty { bundle.musicVideos.take(10) },
                            initialIndex = 0,
                            initialCategory = "For You"
                        )
                    },
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(92.dp)
                        .testTag("video_pool_shorts_launcher")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF0A244D), ElectricBlue.copy(alpha = 0.72f), Color(0xFF071A38))
                                )
                            )
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "SHORTS",
                                    color = CyanAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.4.sp
                                )
                                Text(
                                    text = "Full-Screen Vertical Feed",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Swipe Music, Comedy, Sports & Nollywood",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.5.sp
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = CyanAccent,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = SmoothIcons.Play,
                                        contentDescription = "Launch Shorts",
                                        tint = ObsidianDark,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Category Pills
            item(key = "vp_categories") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(VIDEO_POOL_CATEGORIES, key = { it }) { cat ->
                        val selected = selectedCategory == cat
                        Surface(
                            onClick = { selectedCategory = cat },
                            shape = RoundedCornerShape(50),
                            color = if (selected) ElectricBlue else ObsidianCard,
                            border = BorderStroke(
                                1.dp,
                                if (selected) CyanAccent else BorderGlow.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("vp_cat_${cat.lowercase().replace(" ", "_")}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = cat,
                                    color = if (selected) Color.White else TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                item(key = "vp_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = CyanAccent)
                    }
                }
            } else if (loadError != null) {
                item(key = "vp_error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.WifiOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(44.dp))
                        Text(loadError!!, color = TextSecondary, fontSize = 14.sp)
                        Button(
                            onClick = { loadPool(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                        ) {
                            Text("Retry", color = Color.White)
                        }
                    }
                }
            } else {
                val showAll = selectedCategory == "All"

                if ((showAll || selectedCategory == "Music Videos") && bundle.musicVideos.isNotEmpty()) {
                    item(key = "vp_music_videos") {
                        VideoPoolShelf(
                            title = "Trending Music Videos",
                            badge = "MUSIC CARD",
                            items = bundle.musicVideos,
                            onItemClick = { item ->
                                MediaSourceRouter.openMusicCard(
                                    item = item,
                                    playlistLabel = "Trending Music Videos",
                                    relatedItems = bundle.musicVideos
                                )
                            },
                            onDownload = { MediaSourceRouter.requestYouTubeDownload(it) }
                        )
                    }
                }

                if ((showAll || selectedCategory == "Mixtapes") && bundle.mixtapes.isNotEmpty()) {
                    item(key = "vp_mixtapes") {
                        VideoPoolShelf(
                            title = "Mixtapes & Non-Stops",
                            badge = "AUDIO / VIDEO",
                            items = bundle.mixtapes,
                            onItemClick = { item ->
                                MediaSourceRouter.openMusicCard(
                                    item = item,
                                    playlistLabel = "Mixtapes & Non-Stops",
                                    relatedItems = bundle.mixtapes
                                )
                            },
                            onDownload = { MediaSourceRouter.requestYouTubeDownload(it) }
                        )
                    }
                }

                if ((showAll || selectedCategory == "Nollywood") && bundle.nollywood.isNotEmpty()) {
                    item(key = "vp_nollywood") {
                        VideoPoolShelf(
                            title = "Nollywood Movies",
                            badge = "FULL LENGTH",
                            items = bundle.nollywood,
                            onItemClick = { item ->
                                if (onPlayVideo != null) onPlayVideo(item)
                                else MediaSourceRouter.openMusicCard(item, "Nollywood Movies", bundle.nollywood)
                            },
                            onDownload = { MediaSourceRouter.requestYouTubeDownload(it) }
                        )
                    }
                }

                if ((showAll || selectedCategory == "Trailers") && bundle.upcomingTrailers.isNotEmpty()) {
                    item(key = "vp_upcoming_trailers") {
                        TrailerLinkedShelf(
                            title = "Upcoming Release Trailers",
                            badge = "COMING SOON",
                            trailers = bundle.upcomingTrailers,
                            onTrailerClick = { card ->
                                if (onOpenMovieCard != null) onOpenMovieCard(card.movieSubject)
                                else onPlayVideo?.invoke(
                                    YouTubeSearchResult(
                                        videoId = card.trailerVideoId,
                                        title = card.title,
                                        channel = card.subtitle,
                                        thumbnailUrl = card.backdropUrl,
                                        url = card.trailerUrl
                                    )
                                )
                            }
                        )
                    }
                }

                if ((showAll || selectedCategory == "Trailers") && bundle.hittingTrailers.isNotEmpty()) {
                    item(key = "vp_hitting_trailers") {
                        TrailerLinkedShelf(
                            title = "Hitting Trailers",
                            badge = "TRENDING",
                            trailers = bundle.hittingTrailers,
                            onTrailerClick = { card ->
                                if (onOpenMovieCard != null) onOpenMovieCard(card.movieSubject)
                                else onPlayVideo?.invoke(
                                    YouTubeSearchResult(
                                        videoId = card.trailerVideoId,
                                        title = card.title,
                                        channel = card.subtitle,
                                        thumbnailUrl = card.backdropUrl,
                                        url = card.trailerUrl
                                    )
                                )
                            }
                        )
                    }
                }

                if ((showAll || selectedCategory == "Comedy") && bundle.comedy.isNotEmpty()) {
                    item(key = "vp_comedy") {
                        VideoPoolShelf(
                            title = "Comedy",
                            badge = "VIDEO POOL",
                            items = bundle.comedy,
                            onItemClick = { item ->
                                if (onPlayVideo != null) onPlayVideo(item)
                                else MediaSourceRouter.openMusicCard(item, "Comedy", bundle.comedy)
                            },
                            onDownload = { MediaSourceRouter.requestYouTubeDownload(it) }
                        )
                    }
                }

                if ((showAll || selectedCategory == "Sports") && bundle.sports.isNotEmpty()) {
                    item(key = "vp_sports") {
                        VideoPoolShelf(
                            title = "Sports Highlights",
                            badge = "VIDEO POOL",
                            items = bundle.sports,
                            onItemClick = { item ->
                                if (onPlayVideo != null) onPlayVideo(item)
                                else MediaSourceRouter.openMusicCard(item, "Sports", bundle.sports)
                            },
                            onDownload = { MediaSourceRouter.requestYouTubeDownload(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoPoolShelf(
    title: String,
    badge: String,
    items: List<YouTubeSearchResult>,
    onItemClick: (YouTubeSearchResult) -> Unit,
    onDownload: (YouTubeSearchResult) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = TextPrimary, fontSize = 18.5.sp, fontWeight = FontWeight.ExtraBold)
            Text(badge, color = CyanAccent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
        }
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { "${title}_${it.videoId}" }) { item ->
                Surface(
                    onClick = { onItemClick(item) },
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(284.dp)
                        .height(172.dp)
                        .testTag("vp_card_${item.videoId}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(item.videoId) },
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.1f), Color.Transparent, ObsidianDark.copy(alpha = 0.92f))
                                    )
                                )
                        )
                        IconButton(
                            onClick = { onDownload(item) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .testTag("vp_dl_${item.videoId}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.52f))
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = "Download", tint = CyanAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = listOf(item.channel, item.durationText).filter { it.isNotBlank() }.joinToString(" • "),
                                color = Color.White.copy(alpha = 0.8f),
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

@Composable
private fun TrailerLinkedShelf(
    title: String,
    badge: String,
    trailers: List<LinkedTrailerCard>,
    onTrailerClick: (LinkedTrailerCard) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = TextPrimary, fontSize = 18.5.sp, fontWeight = FontWeight.ExtraBold)
            Text(badge, color = CyanAccent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
        }
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(trailers, key = { it.id }) { card ->
                Surface(
                    onClick = { onTrailerClick(card) },
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(284.dp)
                        .height(172.dp)
                        .testTag("vp_trailer_${card.trailerVideoId}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = card.backdropUrl,
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.1f), Color.Transparent, ObsidianDark.copy(alpha = 0.92f))
                                    )
                                )
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ElectricBlue.copy(alpha = 0.85f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = card.releaseLabel,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                MediaSourceRouter.requestYouTubeDownload(
                                    id = card.trailerVideoId,
                                    title = "${card.title} (Trailer)",
                                    subtitle = card.subtitle,
                                    url = card.trailerUrl,
                                    thumbnailUrl = card.backdropUrl
                                )
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.52f))
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = "Download Trailer", tint = CyanAccent, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Text(
                                text = card.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${card.subtitle} • Tap for Movie Card",
                                color = CyanAccent.copy(alpha = 0.9f),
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
