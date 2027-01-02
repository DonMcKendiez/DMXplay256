package com.example.ui.screens

import android.content.Intent
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.network.DownloadFormatKind
import com.example.data.network.MediaResolveResult
import com.example.data.network.VideoPoolFeedService
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import com.example.music.MusicPlayerController
import com.example.ui.theme.*
import com.example.util.MediaSourceRouter
import com.example.util.ShortsLaunchPayload
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Ultra-stylish TikTok-style full-screen vertical Shorts streaming experience.
 * - Snapping VerticalPager with real MP4 playback (ExoPlayer) + seamless embed fallback.
 * - Obsidian-blue neon glass overlays, floating category pills, double-tap heart burst.
 * - Right-side floating rail: Like, Sound Mute/Unmute, Download (YouTube only), Open Card, Share.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsPlayerScreen(
    payload: ShortsLaunchPayload,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedCategory by remember { mutableStateOf(payload.initialCategory) }
    var shortsList by remember { mutableStateOf(payload.items) }
    var isLoadingCategory by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    val likedIds = remember { mutableStateMapOf<String, Boolean>() }

    // Pause background music while inside Shorts
    DisposableEffect(Unit) {
        MusicPlayerController.pauseForVideo()
        onDispose { MusicPlayerController.resumeAfterVideo() }
    }

    LaunchedEffect(selectedCategory) {
        if (selectedCategory == payload.initialCategory && shortsList.isNotEmpty()) return@LaunchedEffect
        isLoadingCategory = true
        val fetched = VideoPoolFeedService.fetchShortsForCategory(selectedCategory)
        if (fetched.isNotEmpty()) {
            shortsList = fetched
        }
        isLoadingCategory = false
    }

    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (shortsList.isEmpty() && !isLoadingCategory) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(10.dp))
                Text("Loading fresh Shorts…", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        scope.launch {
                            isLoadingCategory = true
                            shortsList = VideoPoolFeedService.fetchShortsForCategory(selectedCategory, forceRefresh = true)
                            isLoadingCategory = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    Text("Retry", color = Color.White)
                }
            }
        } else if (shortsList.isNotEmpty()) {
            val pagerState = rememberPagerState(
                initialPage = payload.initialIndex.coerceIn(0, (shortsList.size - 1).coerceAtLeast(0)),
                pageCount = { shortsList.size }
            )

            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { idx -> "${selectedCategory}_${shortsList.getOrNull(idx)?.videoId ?: idx}" }
            ) { page ->
                val item = shortsList[page]
                val isActive = pagerState.currentPage == page
                ShortPageItem(
                    item = item,
                    isActive = isActive,
                    isMuted = isMuted,
                    isLiked = likedIds[item.videoId] == true,
                    onToggleLike = {
                        likedIds[item.videoId] = !(likedIds[item.videoId] == true)
                    },
                    onToggleMute = { isMuted = !isMuted },
                    onDownload = { MediaSourceRouter.requestYouTubeDownload(item) },
                    onOpenCard = {
                        onClose()
                        MediaSourceRouter.openMusicCard(
                            item = item,
                            playlistLabel = "Shorts • $selectedCategory",
                            relatedItems = shortsList.filter { it.videoId != item.videoId }.take(10)
                        )
                    },
                    onShare = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.url}")
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, "Share Short")) }
                    }
                )
            }
        }

        // Top Floating Glass Chrome: Back + Category Pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(top = 8.dp, bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onClose,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.48f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("shorts_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(VideoPoolFeedService.SHORTS_CATEGORIES) { cat ->
                        val selected = selectedCategory == cat
                        Surface(
                            onClick = { selectedCategory = cat },
                            shape = RoundedCornerShape(50),
                            color = if (selected) ElectricBlue.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) CyanAccent else Color.White.copy(alpha = 0.24f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("shorts_cat_${cat.lowercase().replace(" ", "_")}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = cat,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isLoadingCategory) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(20.dp)
            ) {
                CircularProgressIndicator(color = CyanAccent)
            }
        }
    }
}

@Composable
private fun ShortPageItem(
    item: YouTubeSearchResult,
    isActive: Boolean,
    isMuted: Boolean,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onToggleMute: () -> Unit,
    onDownload: () -> Unit,
    onOpenCard: () -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    var resolvedStreamUrl by remember(item.videoId) { mutableStateOf<String?>(null) }
    var useEmbedFallback by remember(item.videoId) { mutableStateOf(false) }
    var isPaused by remember(item.videoId) { mutableStateOf(false) }
    var showHeartBurst by remember(item.videoId) { mutableStateOf(false) }
    var progress by remember(item.videoId) { mutableFloatStateOf(0f) }

    val heartScale by animateFloatAsState(
        targetValue = if (showHeartBurst) 1.35f else 0.1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "short_heart_scale"
    )

    // Resolve stream when active
    LaunchedEffect(item.videoId, isActive) {
        if (!isActive) return@LaunchedEffect
        isPaused = false
        if (resolvedStreamUrl == null && !useEmbedFallback) {
            val res = kotlinx.coroutines.withTimeoutOrNull(6_500L) {
                YouTubeMediaExtractor.resolveMediaStream(
                    context = context,
                    videoOrUrl = item.videoId,
                    format = DownloadFormatKind.MP4_480
                )
            }
            if (res is MediaResolveResult.Success) {
                resolvedStreamUrl = res.stream.directUrl
            } else {
                useEmbedFallback = true
            }
        }
    }

    // ExoPlayer for smooth direct vertical playback
    val exoPlayer = remember(item.videoId) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
        }
    }

    DisposableEffect(item.videoId) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(resolvedStreamUrl, isActive, isPaused, isMuted) {
        val url = resolvedStreamUrl
        if (url != null && !useEmbedFallback) {
            if (exoPlayer.mediaItemCount == 0) {
                exoPlayer.setMediaItem(MediaItem.fromUri(url))
                exoPlayer.prepare()
            }
            exoPlayer.volume = if (isMuted) 0f else 1f
            exoPlayer.playWhenReady = isActive && !isPaused
        } else {
            exoPlayer.playWhenReady = false
        }
    }

    // Smooth progress bar update
    LaunchedEffect(isActive, isPaused, resolvedStreamUrl) {
        while (isActive && !isPaused && isActive) {
            val dur = exoPlayer.duration
            val pos = exoPlayer.currentPosition
            if (dur > 0L) {
                progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            }
            delay(200)
        }
    }

    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            delay(650)
            showHeartBurst = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .pointerInput(item.videoId) {
                detectTapGestures(
                    onTap = { isPaused = !isPaused },
                    onDoubleTap = {
                        if (!isLiked) onToggleLike()
                        showHeartBurst = true
                    }
                )
            }
    ) {
        // Always show crisp backdrop behind video so transitions are seamless
        AsyncImage(
            model = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(item.videoId) },
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (isActive && resolvedStreamUrl != null && !useEmbedFallback) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        player = exoPlayer
                    }
                },
                update = { pv -> pv.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )
        } else if (isActive && useEmbedFallback) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.domStorageEnabled = true
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        val embedUrl = "https://www.youtube.com/embed/${item.videoId}?autoplay=1&loop=1&playlist=${item.videoId}&controls=0&playsinline=1&mute=${if (isMuted) 1 else 0}"
                        loadUrl(embedUrl)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Bottom neon obsidian gradient scrim for crisp caption readability
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f), ObsidianDark.copy(alpha = 0.94f))
                    )
                )
        )

        // Centered Pause glyph
        AnimatedVisibility(
            visible = isPaused && !useEmbedFallback,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Paused", tint = Color.White, modifier = Modifier.size(38.dp))
                }
            }
        }

        // Double-tap neon heart burst
        AnimatedVisibility(
            visible = showHeartBurst,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = Color(0xFFFF4D8D),
                modifier = Modifier
                    .size(112.dp)
                    .scale(heartScale)
            )
        }

        // Right-side floating glass action rail (48dp touch targets)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShortRailAction(
                icon = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                label = if (isLiked) "Liked" else "Like",
                tint = if (isLiked) Color(0xFFFF4D8D) else Color.White,
                tag = "short_like_${item.videoId}",
                onClick = onToggleLike
            )
            ShortRailAction(
                icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                label = if (isMuted) "Muted" else "Sound",
                tint = Color.White,
                tag = "short_mute_${item.videoId}",
                onClick = onToggleMute
            )
            ShortRailAction(
                icon = Icons.Filled.Download,
                label = "Save",
                tint = CyanAccent,
                tag = "short_dl_${item.videoId}",
                onClick = onDownload
            )
            ShortRailAction(
                icon = Icons.Filled.LibraryMusic,
                label = "Card",
                tint = RoyalBlueGlow,
                tag = "short_card_${item.videoId}",
                onClick = onOpenCard
            )
            ShortRailAction(
                icon = Icons.Filled.Share,
                label = "Share",
                tint = Color.White,
                tag = "short_share_${item.videoId}",
                onClick = onShare
            )
        }

        // Bottom caption & creator pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.78f)
                .navigationBarsPadding()
                .padding(start = 16.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ElectricBlue.copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = item.channel.ifBlank { "Creator" }.take(24),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (item.viewCountText.isNotBlank()) {
                    Text(item.viewCountText, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                }
            }
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpenCard() }
            )
            Text(
                text = "Tap to pause • Double-tap to like • Swipe up for next",
                color = CyanAccent.copy(alpha = 0.78f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // Razor-thin neon progress bar at bottom edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.2f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .background(Brush.horizontalGradient(listOf(ElectricBlue, CyanAccent)))
            )
        }
    }
}

@Composable
private fun ShortRailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.48f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
            modifier = Modifier
                .size(48.dp)
                .testTag(tag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(23.dp))
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}
