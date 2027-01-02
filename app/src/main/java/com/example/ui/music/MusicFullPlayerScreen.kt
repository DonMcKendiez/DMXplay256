package com.example.ui.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.*
import com.example.ui.components.PlayingStatusPill
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.music.ArtworkPalette
import com.example.music.ArtworkPaletteExtractor
import com.example.music.AudioEqualizerManager
import com.example.music.LocalMediaArtworkExtractor
import com.example.music.LocalMediaScanner
import com.example.music.MusicPlayerController
import com.example.music.RepeatMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private val LarkHeartCoral = Color(0xFFFF5E5B)

/**
 * Full-screen audio player styled after the clean Lark Player reference:
 * - Full-bleed edge-to-edge artwork from stream provider or local file fading smoothly
 *   into an artwork-derived muted dominant backdrop color.
 * - Inline MV badge (opens track in unified video player), Heart, and Overflow menu.
 * - Ultra-sleek thin rounded seekbar with timestamps neatly below left & right ends.
 * - Large custom smooth-rounded Prev / Pause / Next transport shapes tinted from artwork.
 * - Bottom utility bar: Equalizer (with ON indicator), live single-line lyric snippet
 *   (taps open full lyrics sheet with Speech-to-Text + AI fallback), Queue/Repeat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicFullPlayerScreen(
    isLiked: Boolean,
    onCollapse: () -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onOpenMusicVideo: ((MusicTrack, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val track by MusicPlayerController.currentTrack.collectAsState()
    val queue by MusicPlayerController.queue.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val isBuffering by MusicPlayerController.isBuffering.collectAsState()
    val positionMs by MusicPlayerController.positionMs.collectAsState()
    val durationMs by MusicPlayerController.durationMs.collectAsState()
    val repeatMode by MusicPlayerController.repeatMode.collectAsState()
    val lyrics by MusicPlayerController.lyrics.collectAsState()
    val isLyricsLoading by MusicPlayerController.isLyricsLoading.collectAsState()
    val syncOffsetMs by MusicPlayerController.syncOffsetMs.collectAsState()
    val errorMsg by MusicPlayerController.errorMessage.collectAsState()
    val isEqEnabled by AudioEqualizerManager.enabled.collectAsState()

    val current = track ?: return

    var menuExpanded by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showFormatPicker by remember { mutableStateOf(false) }
    var isDownloadingAudio by remember { mutableStateOf(false) }
    var isOpeningMv by remember { mutableStateOf(false) }
    val playerScope = rememberCoroutineScope()
    val cacheBadges by com.example.downloads.SmartDownloadManager.cacheBadges.collectAsState()
    val currentCacheBadge = cacheBadges[current.id]
    val playerPrefs = remember(context) { com.example.data.preferences.PreferencesManager(context) }
    val showBgVideo = remember(current.id) {
        playerPrefs.playMusicVideoInPlayer && MusicPlayerController.isLikelyYouTubeId(current.id)
    }
    var showFullLyrics916 by remember(current.id) { mutableStateOf(false) }
    var interactionTick by remember(current.id) { mutableIntStateOf(0) }

    // Auto-transition to 9:16 full-screen lyrics after 6 idle seconds while playing
    LaunchedEffect(current.id, isPlaying, interactionTick, showEqSheet, showQueueSheet, showLyricsSheet, showFormatPicker, menuExpanded) {
        if (!isPlaying || showEqSheet || showQueueSheet || showLyricsSheet || showFormatPicker || menuExpanded) {
            return@LaunchedEffect
        }
        delay(6000L)
        showFullLyrics916 = true
    }

    // Resolve artwork directly from local file metadata or high-resolution remote stream provider URL
    var localArtPath by remember(current.streamUrl) { mutableStateOf<String?>(null) }
    LaunchedEffect(current.streamUrl) {
        localArtPath = if (!current.streamUrl.isNullOrBlank()) {
            LocalMediaArtworkExtractor.getOrExtractArtworkUri(context, current.streamUrl)?.removePrefix("file://")
        } else null
    }
    val artworkModel: Any? = remember(current.artworkUrl, localArtPath) {
        when {
            !localArtPath.isNullOrBlank() && File(localArtPath!!).exists() -> File(localArtPath!!)
            current.artworkUrl.isNotBlank() -> com.example.util.ImageOptimizer.getOptimalUrl(current.artworkUrl, 1080)
            else -> null
        }
    }

    // Dynamic artwork-derived color palette with silky 450ms crossfade
    var palette by remember(current.id) { mutableStateOf(ArtworkPalette.Default) }
    LaunchedEffect(current.id, current.artworkUrl, current.streamUrl) {
        palette = ArtworkPaletteExtractor.extractPalette(
            context = context,
            artworkUrl = current.artworkUrl,
            localSourceUri = current.streamUrl,
            fallbackKey = current.id
        )
    }
    val bgColor by animateColorAsState(palette.backdropColor, tween(450), label = "lark_bg")
    val bgDeepColor by animateColorAsState(palette.backdropDeepColor, tween(450), label = "lark_bg_deep")
    val titleTint by animateColorAsState(palette.titleTintColor, tween(450), label = "lark_title")
    val controlTint by animateColorAsState(palette.controlTintColor, tween(450), label = "lark_ctrl")
    val subtitleTint by animateColorAsState(palette.subtitleTintColor, tween(450), label = "lark_sub")

    // Active single-line synced lyric snippet for bottom center (respects per-track sync offset)
    val liveLyricSnippet = remember(lyrics, positionMs, syncOffsetMs, isLyricsLoading) {
        when {
            isLyricsLoading -> "Loading lyrics..."
            lyrics == null -> "Tap for lyrics"
            lyrics!!.syncedLines.isNotEmpty() -> {
                val lines = lyrics!!.syncedLines
                val effPos = (positionMs - syncOffsetMs).coerceAtLeast(0L)
                val idx = lines.indexOfLast { it.timeMs <= effPos }.coerceAtLeast(0)
                lines.getOrNull(idx)?.text?.takeIf { it.isNotBlank() } ?: "Tap for lyrics"
            }
            else -> lyrics!!.plainText.lineSequence().firstOrNull { it.isNotBlank() } ?: "Tap for lyrics"
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(current.id) {
                detectTapGestures(onTap = {
                    interactionTick++
                    if (showFullLyrics916) showFullLyrics916 = false
                })
            }
    ) {
        val artworkHeight = (maxHeight * 0.48f).coerceIn(260.dp, 460.dp)

        // Full-bleed TikTok-style background music video when enabled & track has YouTube ID
        if (showBgVideo) {
            FullBleedMusicVideoBackground(
                videoId = current.id,
                isPlaying = isPlaying,
                positionMs = positionMs,
                modifier = Modifier.fillMaxSize()
            )
            // Smooth atmospheric gradient so controls stay legible over moving video frames
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.42f),
                                0.38f to Color.Transparent,
                                0.65f to Color(0xFF050B16).copy(alpha = 0.62f),
                                1.0f to bgColor.copy(alpha = 0.90f)
                            )
                        )
                    )
            )
        } else {
            // Full-bleed edge-to-edge top artwork seamlessly dissolving into dynamic backdrop
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(artworkHeight)
                    .align(Alignment.TopCenter)
            ) {
                if (artworkModel != null) {
                    AsyncImage(
                        model = artworkModel,
                        contentDescription = current.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(bgDeepColor, bgColor))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = controlTint.copy(alpha = 0.35f),
                            modifier = Modifier.size(96.dp)
                        )
                    }
                }
                // Subtle top status-bar readability fade + silky bottom melt into dynamic backdrop
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.22f),
                                    0.20f to Color.Transparent,
                                    0.62f to Color.Transparent,
                                    0.88f to bgColor.copy(alpha = 0.86f),
                                    1.0f to bgColor
                                )
                            )
                        )
                )
            }
        }

        // Full-screen 9:16 animated synced lyrics overlay (auto-activates after 6s idle or via top-right toggle)
        AnimatedVisibility(
            visible = showFullLyrics916,
            enter = fadeIn(tween(420)),
            exit = fadeOut(tween(260))
        ) {
            FullScreenLyrics916Overlay(
                track = current,
                lyrics = lyrics,
                positionMs = positionMs,
                syncOffsetMs = syncOffsetMs,
                onSeekTo = { target ->
                    interactionTick++
                    MusicPlayerController.seekTo(target)
                },
                onTapRevealControls = {
                    interactionTick++
                    showFullLyrics916 = false
                }
            )
        }

        // Subtle floating dismiss chevron + 9:16 lyrics trigger
        AnimatedVisibility(
            visible = !showFullLyrics916,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(280)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier.testTag("music_player_collapse")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Collapse Player",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                IconButton(
                    onClick = {
                        interactionTick++
                        showFullLyrics916 = true
                    },
                    modifier = Modifier.testTag("music_expand_916_lyrics")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lyrics,
                        contentDescription = "Full-screen 9:16 lyrics",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Lower Content Stack (Title/MV/Like/Menu -> Seekbar -> Rounded Controls -> EQ/Lyric/Queue)
        AnimatedVisibility(
            visible = !showFullLyrics916,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(340)),
            modifier = Modifier.fillMaxSize()
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = (artworkHeight - 28.dp).coerceAtLeast(180.dp))
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── Playing animation pill above Track Title + Artist + Controls ──
            Column(modifier = Modifier.fillMaxWidth()) {
                PlayingStatusPill(
                    isPlaying = isPlaying,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                Text(
                    text = current.title.uppercase(),
                    color = titleTint,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onCollapse()
                                MusicPlayerController.requestOpenArtist(current.artist)
                            }
                            .testTag("music_artist_link"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = current.artist,
                            color = subtitleTint,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = "Open artist page",
                            tint = subtitleTint.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        TrackCacheStatusPill(badge = currentCacheBadge)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Crisp rounded-border "MV" pill badge (opens Unified Video Player)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(enabled = !isOpeningMv) {
                                val callback = onOpenMusicVideo
                                if (callback == null) {
                                    Toast.makeText(context, "Video player unavailable here", Toast.LENGTH_SHORT).show()
                                    return@clickable
                                }
                                playerScope.launch {
                                    isOpeningMv = true
                                    val url = MusicPlayerController.resolvePlayableUrl(current)
                                    isOpeningMv = false
                                    if (!url.isNullOrBlank()) {
                                        callback(current, url)
                                    } else {
                                        Toast.makeText(context, "Could not load video stream for this track", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .testTag("music_mv_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.4.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isOpeningMv) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 1.6.dp,
                                    modifier = Modifier.size(11.dp)
                                )
                            } else {
                                Text(
                                    text = "MV",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp
                                )
                            }
                        }
                    }

                    // Inline Download MP3 / Music Video button
                    IconButton(
                        onClick = { showFormatPicker = true },
                        modifier = Modifier.testTag("music_download_button")
                    ) {
                        val isSaved = currentCacheBadge?.state == com.example.downloads.TrackCacheState.SAVED_OFFLINE
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                            contentDescription = "Download MP3 or Music Video",
                            tint = if (isSaved) Color(0xFF10B981) else Color.White,
                            modifier = Modifier.size(23.dp)
                        )
                    }

                    // Heart / Like button (coral red when active, crisp white when inactive)
                    IconButton(
                        onClick = { MusicPlayerController.toggleLike(context, current, isLiked) },
                        modifier = Modifier.testTag("music_like_button")
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isLiked) "Unlike" else "Like",
                            tint = if (isLiked) LarkHeartCoral else Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }

                    // Vertical 3-dot Overflow Menu
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("music_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = bgDeepColor.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            DropdownMenuItem(
                                text = { Text("Add to playlist", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.PlaylistAdd, null, tint = titleTint) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToPlaylist(current)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Go to Artist", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.Person, null, tint = titleTint) },
                                onClick = {
                                    menuExpanded = false
                                    onCollapse()
                                    MusicPlayerController.requestOpenArtist(current.artist)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Download MP3 / Music Video", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.Download, null, tint = titleTint) },
                                onClick = {
                                    menuExpanded = false
                                    showFormatPicker = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Devices / Cast", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.Devices, null, tint = titleTint) },
                                onClick = {
                                    menuExpanded = false
                                    try { context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS)) } catch (_: Exception) {}
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.Share, null, tint = titleTint) },
                                onClick = {
                                    menuExpanded = false
                                    shareMusicTrack(context, current)
                                }
                            )
                        }
                    }
                }
                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMsg!!,
                        color = Color(0xFFFFB4AB),
                        fontSize = 12.sp
                    )
                }
            }

            // ── Sleek Thin Seekbar + Chunky Rounded Transport Controls + Bottom Utility Bar ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Ultra-sleek thin rounded seekbar (no bulky thumb!)
                val safeDuration = durationMs.coerceAtLeast(1L)
                var draggingPos by remember(current.id) { mutableStateOf<Float?>(null) }
                var barWidthPx by remember { mutableIntStateOf(1) }
                val sliderVal = (draggingPos ?: (positionMs.toFloat() / safeDuration.toFloat())).coerceIn(0f, 1f)

                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                            .pointerInput(current.id, safeDuration) {
                                detectTapGestures { offset ->
                                    val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                    MusicPlayerController.seekTo((frac * safeDuration).toLong())
                                }
                            }
                            .pointerInput(current.id, safeDuration) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        draggingPos = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        draggingPos = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = {
                                        draggingPos?.let { MusicPlayerController.seekTo((it * safeDuration).toLong()) }
                                        draggingPos = null
                                    },
                                    onDragCancel = { draggingPos = null }
                                )
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.22f))
                        )
                        if (sliderVal > 0.002f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(sliderVal)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(controlTint)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = (-4).dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(if (draggingPos != null) (draggingPos!! * safeDuration).toLong() else positionMs),
                            color = subtitleTint.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = formatDurationMs(durationMs),
                            color = subtitleTint.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Large smooth-rounded Prev | Pause/Play | Next transport buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { MusicPlayerController.skipPrevious(context) }
                            .testTag("music_prev_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        SoftDoubleArrowIcon(
                            isForward = false,
                            tint = controlTint,
                            modifier = Modifier.size(width = 48.dp, height = 34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .clickable { MusicPlayerController.togglePlayPause(context) }
                            .testTag("music_play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = controlTint,
                                strokeWidth = 3.5.dp,
                                modifier = Modifier.size(34.dp)
                            )
                        } else {
                            SoftPlayPauseIcon(
                                isPlaying = isPlaying,
                                tint = controlTint,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { MusicPlayerController.skipNext(context) }
                            .testTag("music_next_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        SoftDoubleArrowIcon(
                            isForward = true,
                            tint = controlTint,
                            modifier = Modifier.size(width = 48.dp, height = 34.dp)
                        )
                    }
                }

                // Bottom utility row: EQ(ON) | Centered Live Lyric Snippet | Queue/Repeat
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Equalizer with crisp "ON" badge
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showEqSheet = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("music_eq_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Equalizer",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (isEqEnabled) "ON" else "EQ",
                                color = if (isEqEnabled) Color.White else Color.White.copy(alpha = 0.72f),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }

                    // Centered single-line live synced lyric snippet (taps open full lyrics sheet)
                    Text(
                        text = liveLyricSnippet,
                        color = subtitleTint.copy(alpha = 0.92f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showLyricsSheet = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("music_lyrics_snippet")
                    )

                    // Queue + Repeat indicator
                    IconButton(
                        onClick = { showQueueSheet = true },
                        modifier = Modifier.testTag("music_queue_button")
                    ) {
                        Icon(
                            imageVector = when (repeatMode) {
                                RepeatMode.ONE -> Icons.Rounded.RepeatOne
                                else -> Icons.AutoMirrored.Rounded.QueueMusic
                            },
                            contentDescription = "Queue and Repeat",
                            tint = Color.White,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
            }
        }
        }

        if (showEqSheet) {
            EqualizerBottomSheet(onDismiss = { showEqSheet = false })
        }

        if (showQueueSheet) {
            MusicQueueBottomSheet(onDismiss = { showQueueSheet = false })
        }

        if (showLyricsSheet) {
            ModalBottomSheet(
                onDismissRequest = { showLyricsSheet = false },
                containerColor = bgDeepColor,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                LyricsWorkspaceSheetContent(
                    track = current,
                    positionMs = positionMs,
                    titleTint = titleTint,
                    subtitleTint = subtitleTint,
                    lyrics = lyrics,
                    isLyricsLoading = isLyricsLoading
                )
            }
        }

        if (showFormatPicker) {
            com.example.ui.screens.MediaFormatPickerSheet(
                title = current.title,
                subtitle = current.artist,
                thumbnailUrl = current.artworkUrl,
                onSelectFormat = { fmt ->
                    com.example.downloads.SmartDownloadManager.enqueueDownload(
                        context = context,
                        videoId = current.id,
                        title = current.title,
                        subtitle = current.artist,
                        thumbnailUrl = current.artworkUrl,
                        format = fmt
                    )
                    Toast.makeText(context, "Queued ${current.title} (${fmt.label})", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showFormatPicker = false }
            )
        }
    }
}

/**
 * Custom smooth-rounded double-triangle rewind / fast-forward icon matching Lark Player.
 */
@Composable
private fun SoftDoubleArrowIcon(
    isForward: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = h * 0.22f
        val cy = h / 2f

        fun drawRoundedTriangle(startX: Float, tipX: Float) {
            val path = Path().apply {
                moveTo(startX, h * 0.20f)
                lineTo(tipX, cy)
                lineTo(startX, h * 0.80f)
                close()
            }
            drawPath(path = path, color = tint)
            drawPath(
                path = path,
                color = tint,
                style = Stroke(
                    width = strokeW,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        if (isForward) {
            drawRoundedTriangle(startX = w * 0.14f, tipX = w * 0.44f)
            drawRoundedTriangle(startX = w * 0.52f, tipX = w * 0.82f)
        } else {
            drawRoundedTriangle(startX = w * 0.86f, tipX = w * 0.56f)
            drawRoundedTriangle(startX = w * 0.48f, tipX = w * 0.18f)
        }
    }
}

/**
 * Chunky smooth-rounded pill Pause / Play icon matching Lark Player.
 */
@Composable
private fun SoftPlayPauseIcon(
    isPlaying: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (isPlaying) {
            val barW = size.width * 0.27f
            val barH = size.height * 0.82f
            val gap = size.width * 0.20f
            val leftX = (size.width - barW * 2f - gap) / 2f
            val topY = (size.height - barH) / 2f
            val radius = CornerRadius(barW / 2f, barW / 2f)
            drawRoundRect(tint, Offset(leftX, topY), Size(barW, barH), radius)
            drawRoundRect(tint, Offset(leftX + barW + gap, topY), Size(barW, barH), radius)
        } else {
            val path = Path().apply {
                moveTo(size.width * 0.22f, size.height * 0.16f)
                lineTo(size.width * 0.86f, size.height * 0.50f)
                lineTo(size.width * 0.22f, size.height * 0.84f)
                close()
            }
            drawPath(path = path, color = tint)
            drawPath(
                path = path,
                color = tint,
                style = Stroke(
                    width = size.minDimension * 0.16f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

