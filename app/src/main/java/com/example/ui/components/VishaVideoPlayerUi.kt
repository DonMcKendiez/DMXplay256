package com.example.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.music.LocalMediaArtworkExtractor
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VishaDrawerMode { NONE, SUBTITLE, MORE }

enum class VishaRepeatMode(val label: String) {
    REPEAT_ALL("Repeat All"),
    PLAY_ONCE("Play Once"),
    REPEAT_ONE("Repeat One"),
    SHUFFLE("Shuffle")
}

data class VishaFilmstripItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val localFile: File? = null,
    val isActive: Boolean = false,
    val onClick: () -> Unit
)

private val VishaGlassScrim = Color(0xE80A0C10)
private val VishaGlassPillTrack = Color(0x33FFFFFF)
private val VishaAmberPill = Color(0xFFFFB020)
private val VishaActiveInk = Color(0xFF0A0C10)

/**
 * Formats milliseconds cleanly as HH:MM:SS (or MM:SS when under an hour).
 */
fun formatVishaTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

/**
 * Live battery level + HH:mm clock badge matching the reference fullscreen top-right bar.
 */
@Composable
fun VishaBatteryClockBadge(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var timeText by remember {
        mutableStateOf(SimpleDateFormat("h:mm", Locale.getDefault()).format(Date()))
    }
    var batteryPct by remember { mutableIntStateOf(100) }

    LaunchedEffect(Unit) {
        while (true) {
            timeText = SimpleDateFormat("h:mm", Locale.getDefault()).format(Date())
            delay(20_000L)
        }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                if (level >= 0 && scale > 0) {
                    batteryPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = context.registerReceiver(receiver, filter)
        sticky?.let {
            val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) {
                batteryPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
            }
        }
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 24.dp, height = 12.dp)) {
            val stroke = 1.4.dp.toPx()
            val bodyW = size.width - 3.dp.toPx()
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(0f, 0.5.dp.toPx()),
                size = Size(bodyW, size.height - 1.dp.toPx()),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                style = Stroke(width = stroke)
            )
            // Positive battery cap
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(bodyW + 1.dp.toPx(), size.height * 0.3f),
                size = Size(2.dp.toPx(), size.height * 0.4f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
            val fillFrac = (batteryPct / 100f).coerceIn(0.08f, 1f)
            val pad = 2.dp.toPx()
            drawRoundRect(
                color = if (batteryPct <= 15) Color(0xFFFF5D5D) else Color.White,
                topLeft = Offset(pad, pad + 0.5.dp.toPx()),
                size = Size((bodyW - pad * 2f) * fillFrac, size.height - pad * 2f - 1.dp.toPx()),
                cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
            )
        }
        Text(
            text = timeText,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Bold smooth-rounded Pause / Play icon matching the crisp screenshot silhouette.
 */
@Composable
fun SmoothRoundedPlayPauseIcon(
    isPlaying: Boolean,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (isPlaying) {
            val barW = size.width * 0.28f
            val barH = size.height * 0.88f
            val topY = (size.height - barH) / 2f
            val gap = size.width * 0.20f
            val startX = (size.width - barW * 2f - gap) / 2f
            val radius = CornerRadius(barW * 0.32f, barW * 0.32f)
            drawRoundRect(
                color = tint,
                topLeft = Offset(startX, topY),
                size = Size(barW, barH),
                cornerRadius = radius
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(startX + barW + gap, topY),
                size = Size(barW, barH),
                cornerRadius = radius
            )
        } else {
            val path = Path().apply {
                moveTo(size.width * 0.20f, size.height * 0.14f)
                lineTo(size.width * 0.86f, size.height * 0.50f)
                lineTo(size.width * 0.20f, size.height * 0.86f)
                close()
            }
            drawPath(
                path = path,
                color = tint
            )
            drawPath(
                path = path,
                color = tint,
                style = Stroke(
                    width = size.minDimension * 0.12f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

/**
 * Thick smooth rounded pure-white progress bar matching Visha Player screenshots.
 */
@Composable
fun VishaThickSeekBar(
    currentPositionMs: Long,
    durationMs: Long,
    onSeekPreview: (Long, Float) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onSeekingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 8.dp
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableIntStateOf(1) }

    val progressFraction = if (isDragging) {
        dragFraction
    } else {
        (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                    val targetMs = (frac * safeDuration).toLong()
                    onSeekPreview(targetMs, frac)
                    onSeekFinished(targetMs)
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        onSeekingChanged(true)
                        onSeekPreview((dragFraction * safeDuration).toLong(), dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        onSeekPreview((dragFraction * safeDuration).toLong(), dragFraction)
                    },
                    onDragEnd = {
                        val targetMs = (dragFraction * safeDuration).toLong()
                        isDragging = false
                        onSeekingChanged(false)
                        onSeekFinished(targetMs)
                    },
                    onDragCancel = {
                        isDragging = false
                        onSeekingChanged(false)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Inactive translucent dark track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.24f))
        )
        // Active pure-white rounded bar
        if (progressFraction > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
            )
        }
    }
}

/**
 * Shared crisp-white & dark-glass Video Player HUD overlay used by Movies, Series,
 * Offline Downloads, Music Videos, and W2G.
 *
 * - Fullscreen: Complete Visha top bar, centered -10/Play/+10, thick white seekbar
 *   with timestamps underneath, full bottom quick-action dock + context filmstrip.
 * - Portrait Embed: Clean matching controls with Fullscreen toggle and NO filmstrip.
 */
@Composable
fun VishaPlayerHudOverlay(
    title: String,
    subtitle: String? = null,
    isFullscreen: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isScreenLocked: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    subtitlesEnabled: Boolean,
    isBackgroundAudio: Boolean,
    playbackSpeed: Float,
    resizeLabel: String,
    isSeeking: Boolean,
    seekPositionMs: Long,
    filmstripItems: List<VishaFilmstripItem>,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBackward10: () -> Unit,
    onSeekForward10: () -> Unit,
    onSeekPreview: (Long, Float) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onSeekingChanged: (Boolean) -> Unit,
    onToggleLock: () -> Unit,
    onVolumeClick: () -> Unit,
    onToggleRotate: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onSpeedClick: () -> Unit,
    onToggleBackgroundAudio: () -> Unit,
    onPipClick: () -> Unit,
    onOpenSubtitleDrawer: () -> Unit,
    onOpenMoreDrawer: () -> Unit,
    topExtraContent: (@Composable RowScope.() -> Unit)? = null,
    seekPreviewContent: (@Composable () -> Unit)? = null,
    floatingOverlayContent: (@Composable BoxScope.() -> Unit)? = null
) {
    if (isFullscreen && isScreenLocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 24.dp)
                    .minimumInteractiveComponentSize()
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A1426).copy(alpha = 0.80f))
                    .border(1.2.dp, Color(0xFF38BDF8).copy(alpha = 0.55f), CircleShape)
                    .clickable(onClick = onToggleLock)
                    .testTag("player_unlock_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = com.example.ui.icons.SmoothIcons.Lock,
                    contentDescription = "Unlock Controls",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle cinematic vignette scrims for crisp readability without darkening video mid-frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isFullscreen) 96.dp else 68.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isFullscreen) 170.dp else 96.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                )
        )

        // ─── TOP BAR ────────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .then(
                    if (!isFullscreen) Modifier.padding(top = 2.dp)
                    else Modifier.statusBarsPadding().displayCutoutPadding()
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = if (isFullscreen) 16.dp else 8.dp, vertical = if (isFullscreen) 8.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("player_collapse_button")
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (isFullscreen) "Exit Fullscreen" else "Back",
                    tint = Color.White,
                    modifier = Modifier.size(if (isFullscreen) 30.dp else 25.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            ) {
                if (isFullscreen) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlayingEqualizerBars(
                            isPlaying = isPlaying,
                            color = Color.White,
                            barWidth = 2.dp,
                            maxBarHeight = 10.dp
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = if (isPlaying) "Playing" else "Paused",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            topExtraContent?.invoke(this)

            if (!isFullscreen) {
                // Clean Snaptube-matched portrait top right: PiP + Overflow
                IconButton(
                    onClick = onPipClick,
                    modifier = Modifier.testTag("portrait_pip_button")
                ) {
                    Icon(
                        imageVector = com.example.ui.icons.SmoothIcons.Pip,
                        contentDescription = "Picture in Picture",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                // Rounded-border "CC" pill button in fullscreen
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onOpenSubtitleDrawer)
                        .testTag("player_cc_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (subtitlesEnabled) Color(0xFF0EA5E9).copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.25f))
                            .border(
                                width = 1.4.dp,
                                color = if (subtitlesEnabled) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "CC",
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp
                        )
                    }
                }
            }

            // Overflow More menu trigger
            IconButton(
                onClick = onOpenMoreDrawer,
                modifier = Modifier.testTag("player_more_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More Controls",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            if (isFullscreen) {
                VishaBatteryClockBadge(modifier = Modifier.padding(start = 2.dp, end = 6.dp))
            }
        }

        // ─── CENTER PLAYBACK ROW (Snaptube ring around Play/Pause + Prev/Next) ───
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 46.dp else 32.dp)
        ) {
            IconButton(
                onClick = onSeekBackward10,
                modifier = Modifier
                    .size(if (isFullscreen) 56.dp else 48.dp)
                    .testTag("player_rewind_10")
            ) {
                Icon(
                    imageVector = if (isFullscreen) com.example.ui.icons.SmoothIcons.Rewind else Icons.Rounded.SkipPrevious,
                    contentDescription = "Rewind 10 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(if (isFullscreen) 34.dp else 30.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(if (isFullscreen) 72.dp else 68.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTogglePlayPause
                    )
                    .testTag("player_play_pause_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        color = Color(0xFF38BDF8),
                        trackColor = Color.White.copy(alpha = 0.22f),
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (!isFullscreen) {
                    // Subtle DMXplay cyan-blue progress halo ring matching Snaptube screenshot
                    CircularProgressIndicator(
                        progress = { 0.78f },
                        color = Color(0xFF38BDF8).copy(alpha = 0.85f),
                        trackColor = Color.White.copy(alpha = 0.16f),
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                SmoothRoundedPlayPauseIcon(
                    isPlaying = isPlaying,
                    tint = Color.White,
                    modifier = Modifier.size(if (isFullscreen) 44.dp else 34.dp)
                )
            }

            IconButton(
                onClick = onSeekForward10,
                modifier = Modifier
                    .size(if (isFullscreen) 56.dp else 48.dp)
                    .testTag("player_forward_10")
            ) {
                Icon(
                    imageVector = if (isFullscreen) com.example.ui.icons.SmoothIcons.FastForward else Icons.Filled.SkipNext,
                    contentDescription = "Forward 10 seconds",
                    tint = Color.White.copy(alpha = if (isFullscreen) 1f else 0.78f),
                    modifier = Modifier.size(if (isFullscreen) 34.dp else 30.dp)
                )
            }
        }

        floatingOverlayContent?.invoke(this)

        // ─── BOTTOM CONTROLS & DOCK ─────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .then(
                    if (isFullscreen) Modifier.navigationBarsPadding().displayCutoutPadding()
                    else Modifier
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = if (isFullscreen) 20.dp else 10.dp)
                .padding(bottom = if (isFullscreen) 10.dp else 4.dp)
        ) {
            if (isSeeking && seekPreviewContent != null) {
                seekPreviewContent()
                Spacer(modifier = Modifier.height(6.dp))
            }

            val displayMs = if (isSeeking) seekPositionMs else currentPositionMs

            if (isFullscreen) {
                // Thick pure-white rounded progress bar in Fullscreen
                VishaThickSeekBar(
                    currentPositionMs = displayMs,
                    durationMs = durationMs,
                    onSeekPreview = onSeekPreview,
                    onSeekFinished = onSeekFinished,
                    onSeekingChanged = onSeekingChanged,
                    trackHeight = 9.dp
                )

                // Timestamps neatly spaced beneath left & right ends
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatVishaTime(displayMs),
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = formatVishaTime(durationMs),
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Fullscreen Bottom Dock: Icon Row + Active Indicator Pill + Context Filmstrip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.Unlock,
                            contentDescription = "Lock Screen",
                            onClick = onToggleLock,
                            testTag = "dock_lock"
                        )
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.VolumeOn,
                            contentDescription = "Volume",
                            onClick = onVolumeClick,
                            testTag = "dock_volume"
                        )
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.RotateDualScreen,
                            contentDescription = "Rotate Orientation",
                            onClick = onToggleRotate,
                            testTag = "dock_rotate"
                        )
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.Fullscreen,
                            contentDescription = "Aspect Ratio ($resizeLabel)",
                            onClick = onCycleAspectRatio,
                            testTag = "dock_aspect"
                        )
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.SpeedPlay,
                            contentDescription = "Playback Speed (${playbackSpeed}x)",
                            onClick = onSpeedClick,
                            testTag = "dock_speed",
                            tint = if (playbackSpeed != 1.0f) VishaAmberPill else Color.White
                        )
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.StackedVideos,
                            contentDescription = "Background Audio",
                            onClick = onToggleBackgroundAudio,
                            testTag = "dock_audio_only",
                            tint = if (isBackgroundAudio) VishaAmberPill else Color.White
                        )
                        VishaDockIconButton(
                            icon = com.example.ui.icons.SmoothIcons.Pip,
                            contentDescription = "Picture in Picture",
                            onClick = onPipClick,
                            testTag = "dock_pip"
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(onClick = onOpenSubtitleDrawer)
                                .padding(horizontal = 24.dp, vertical = 17.dp)
                                .testTag("dock_subtitle_indicator"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (subtitlesEnabled) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.40f)
                                    )
                            )
                        }
                    }

                    if (filmstripItems.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        VishaFullscreenFilmstrip(
                            items = filmstripItems,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                // Portrait Single-Row Snaptube-matched Scrubber: 00:00 | cyan dot seekbar | 55:15 | Expand
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formatVishaTime(displayMs),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    com.example.ui.player.VideoProgressBar(
                        currentPositionMs = displayMs,
                        durationMs = durationMs,
                        onSeek = { target ->
                            val frac = if (durationMs > 0L) (target.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            onSeekPreview(target, frac)
                        },
                        onSeekFinished = onSeekFinished,
                        onSeekingChanged = { seeking, _, _ -> onSeekingChanged(seeking) },
                        activeColor = Color(0xFF38BDF8),
                        inactiveColor = Color.White.copy(alpha = 0.28f),
                        thumbColor = Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatVishaTime(durationMs),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    VishaDockIconButton(
                        icon = com.example.ui.icons.SmoothIcons.Fullscreen,
                        contentDescription = "Enter Fullscreen",
                        onClick = onToggleRotate,
                        iconSize = 23.dp,
                        testTag = "portrait_fullscreen_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun VishaDockIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
    iconSize: Dp = 24.dp,
    testTag: String? = null
) {
    IconButton(
        onClick = onClick,
        modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun VishaFullscreenFilmstrip(
    items: List<VishaFilmstripItem>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val activeIdx = items.indexOfFirst { it.isActive }.coerceAtLeast(0)

    LaunchedEffect(activeIdx, items.size) {
        if (items.isNotEmpty()) {
            try { listState.animateScrollToItem(activeIdx) } catch (_: Exception) {}
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        itemsIndexed(items, key = { idx, it -> "${it.id}_$idx" }) { _, item ->
            var localThumbPath by remember(item.localFile?.absolutePath) { mutableStateOf<String?>(null) }
            LaunchedEffect(item.localFile?.absolutePath) {
                val f = item.localFile
                if (f != null && item.imageUrl.isBlank()) {
                    localThumbPath = LocalMediaArtworkExtractor.getOrExtractArtworkUri(context, f.absolutePath)?.removePrefix("file://")
                }
            }
            val model: Any? = when {
                item.imageUrl.isNotBlank() -> item.imageUrl
                !localThumbPath.isNullOrBlank() -> File(localThumbPath!!)
                else -> null
            }

            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(54.dp)
                    .then(
                        if (item.isActive) {
                            Modifier
                                .border(2.2.dp, Color.White, RoundedCornerShape(14.dp))
                                .padding(3.dp)
                        } else {
                            Modifier
                        }
                    )
                    .clip(RoundedCornerShape(if (item.isActive) 11.dp else 13.dp))
                    .background(Color(0xFF1A1E26))
                    .clickable(onClick = item.onClick)
            ) {
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = com.example.ui.icons.SmoothIcons.Play,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.subtitle.ifBlank { item.title },
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Right-side frosted dark-glass Subtitle Drawer matching Visha Player screenshot 3.
 */
@Composable
fun VishaSubtitleDrawerOverlay(
    visible: Boolean,
    isFullscreen: Boolean,
    currentSubtitleLabel: String,
    onDismiss: () -> Unit,
    onSelectSubtitle: () -> Unit,
    onDownloadSubtitles: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally(initialOffsetX = { it }),
                exit = slideOutHorizontally(targetOffsetX = { it }),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Surface(
                    color = VishaGlassScrim,
                    shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (isFullscreen) 0.48f else 0.78f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (isFullscreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Subtitle",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(22.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onSelectSubtitle)
                                .padding(vertical = 16.dp, horizontal = 4.dp)
                                .testTag("drawer_select_subtitle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Select Subtitle",
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = currentSubtitleLabel,
                                    color = Color.White.copy(alpha = 0.58f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.75f)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 1.dp)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onDownloadSubtitles)
                                .padding(vertical = 18.dp, horizontal = 4.dp)
                                .testTag("drawer_download_subtitles"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Download Subtitles",
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Right-side frosted dark-glass More Menu Drawer matching Visha Player screenshot 4:
 * - Timer segmented pill (Off, 15, 30, 45, 60, Custom)
 * - Repeat segmented pill (Repeat All, Play Once, Repeat One, Shuffle)
 * - 4x2 utility icon grid (Audio Track, Equaliser, Favourite, Share | Info, Gesture, Feedback, Delete)
 */
@Composable
fun VishaMoreDrawerOverlay(
    visible: Boolean,
    isFullscreen: Boolean,
    sleepTimerLabel: String,
    activeTimerMinutes: Int, // 0=Off, 15,30,45,60, -1=Custom
    repeatMode: VishaRepeatMode,
    isEqualizerEnabled: Boolean,
    isFavourite: Boolean,
    gesturesEnabled: Boolean,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSelectTimer: (Int) -> Unit,
    onSelectCustomTimer: () -> Unit,
    onSelectRepeatMode: (VishaRepeatMode) -> Unit,
    onAudioTrack: () -> Unit,
    onEqualiser: () -> Unit,
    onToggleFavourite: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit,
    onToggleGesture: () -> Unit,
    onFeedback: () -> Unit,
    onDelete: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally(initialOffsetX = { it }),
                exit = slideOutHorizontally(targetOffsetX = { it }),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Surface(
                    color = VishaGlassScrim,
                    shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (isFullscreen) 0.50f else 0.84f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (isFullscreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // ── Timer Segmented Pill ──
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Timer",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (sleepTimerLabel.isNotBlank()) {
                                    Text(
                                        text = sleepTimerLabel,
                                        color = VishaAmberPill,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(VishaGlassPillTrack.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                                    .padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val options = listOf(0 to "Off", 15 to "15", 30 to "30", 45 to "45", 60 to "60")
                                options.forEach { (mins, label) ->
                                    val selected = activeTimerMinutes == mins
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (selected) Color.White else Color.Transparent)
                                            .clickable { onSelectTimer(mins) }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) VishaActiveInk else Color.White.copy(alpha = 0.85f),
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                                val customSelected = activeTimerMinutes == -1
                                Box(
                                    modifier = Modifier
                                        .weight(1.35f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (customSelected) Color.White else Color.Transparent)
                                        .clickable(onClick = onSelectCustomTimer)
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Custom",
                                        color = if (customSelected) VishaActiveInk else Color.White.copy(alpha = 0.85f),
                                        fontSize = 11.5.sp,
                                        fontWeight = if (customSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // ── Repeat Segmented Pill ──
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = repeatMode.label,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(VishaGlassPillTrack.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                                    .padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val modeIcons = listOf(
                                    VishaRepeatMode.REPEAT_ALL to Icons.Rounded.Repeat,
                                    VishaRepeatMode.PLAY_ONCE to com.example.ui.icons.SmoothIcons.Play,
                                    VishaRepeatMode.REPEAT_ONE to Icons.Rounded.RepeatOne,
                                    VishaRepeatMode.SHUFFLE to com.example.ui.icons.SmoothIcons.ShuffleLoop
                                )
                                modeIcons.forEach { (mode, icon) ->
                                    val selected = repeatMode == mode
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (selected) Color.White else Color.Transparent)
                                            .clickable { onSelectRepeatMode(mode) }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = mode.label,
                                            tint = if (selected) VishaActiveInk else Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // ── 4 × 2 Action Grid (pure white Material Rounded icons) ──
                        Row(modifier = Modifier.fillMaxWidth()) {
                            VishaGridAction(
                                icon = Icons.Rounded.Mic,
                                label = "Audio Track",
                                onClick = onAudioTrack,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridAction(
                                icon = Icons.Rounded.Tune,
                                label = "Equaliser",
                                onClick = onEqualiser,
                                iconTint = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridAction(
                                icon = if (isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                label = "Favourite",
                                onClick = onToggleFavourite,
                                iconTint = if (isFavourite) Color(0xFFFF5D5D) else Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridAction(
                                icon = Icons.Rounded.Share,
                                label = "Share",
                                onClick = onShare,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth()) {
                            VishaGridAction(
                                icon = Icons.Rounded.Info,
                                label = "Info",
                                onClick = onInfo,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridAction(
                                icon = Icons.Outlined.TouchApp,
                                label = "Gesture",
                                onClick = onToggleGesture,
                                iconTint = if (gesturesEnabled) Color.White else Color.White.copy(alpha = 0.38f),
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridAction(
                                icon = Icons.Outlined.SupportAgent,
                                label = "Feedback",
                                onClick = onFeedback,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridAction(
                                icon = Icons.Outlined.Delete,
                                label = "Delete",
                                onClick = onDelete,
                                iconTint = if (canDelete) Color.White else Color.White.copy(alpha = 0.35f),
                                enabled = canDelete,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VishaGridAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = Color.White,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(26.dp)
        )
        Text(
            text = label,
            color = if (enabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun VishaCustomTimerDialog(
    onDismiss: () -> Unit,
    onConfirmMinutes: (Int) -> Unit
) {
    var text by remember { mutableStateOf("25") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF12161E),
        shape = RoundedCornerShape(26.dp),
        title = { Text("Custom Sleep Timer", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Pause playback automatically after (minutes):",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val mins = text.toIntOrNull()?.coerceIn(1, 360) ?: 25
                    onConfirmMinutes(mins)
                },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = VishaActiveInk)
            ) {
                Text("Set Timer", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.75f))
            }
        }
    )
}

@Composable
fun VishaMediaInfoDialog(
    title: String,
    details: List<Pair<String, String>>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF12161E),
        shape = RoundedCornerShape(26.dp),
        title = { Text("Media Info", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                details.forEach { (k, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(k, color = Color.White.copy(alpha = 0.62f), fontSize = 12.5.sp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            v,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = VishaActiveInk)
            ) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun VishaDeleteOfflineDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF12161E),
        shape = RoundedCornerShape(26.dp),
        title = { Text("Delete Download?", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "Remove \"$fileName\" from offline storage? This cannot be undone.",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 13.5.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Color.White)
            ) {
                Text("Delete", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.75f))
            }
        }
    )
}
