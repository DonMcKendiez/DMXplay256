package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.music.AudioEqualizerManager
import com.example.ui.components.VishaCustomTimerDialog
import com.example.ui.components.VishaDeleteOfflineDialog
import com.example.ui.components.VishaDrawerMode
import com.example.ui.components.VishaFilmstripItem
import com.example.ui.components.VishaMediaInfoDialog
import com.example.ui.components.VishaMoreDrawerOverlay
import com.example.ui.components.VishaPlayerHudOverlay
import com.example.ui.components.VishaRepeatMode
import com.example.ui.components.VishaSubtitleDrawerOverlay
import com.example.ui.components.formatVishaTime
import com.example.ui.music.EqualizerBottomSheet
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.FavoriteEntity
import com.example.data.local.HistoryEntity
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.StreamItem
import com.example.data.model.SubtitleItem
import com.example.ui.theme.*
import com.example.ui.components.DownloadQualityPickerSheet
import com.example.ui.components.SupportUnlockDialog
import com.example.ui.viewmodel.MovieViewModel
import com.example.ui.viewmodel.ActiveDownload
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.net.Uri
import android.content.Intent
import com.example.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt


import com.example.ui.player.*

fun loadMediaOnCast(
    castSession: com.google.android.gms.cast.framework.CastSession?,
    streamUrl: String,
    subject: MovieSubject,
    viewModel: com.example.ui.viewmodel.MovieViewModel,
    context: android.content.Context? = null
) {
    if (castSession == null || !castSession.isConnected || streamUrl.isEmpty()) return
    try {
        val remoteMediaClient = castSession.remoteMediaClient ?: return

        val isAniFam = viewModel.isAniFam ||
                streamUrl.contains("zokoanime", ignoreCase = true) ||
                streamUrl.contains("dramahot", ignoreCase = true) ||
                streamUrl.contains("megaplay", ignoreCase = true) ||
                streamUrl.contains("shiora", ignoreCase = true) ||
                streamUrl.contains("embermeadow", ignoreCase = true) ||
                streamUrl.contains("laggedduringcutscene", ignoreCase = true) ||
                streamUrl.contains("anipixcdn", ignoreCase = true)

        val streamToCast = if (isAniFam) {
            viewModel.selectedStream ?: viewModel.playInfo?.streamList?.firstOrNull()
        } else {
            val availableStreams = viewModel.playInfo?.streamList ?: emptyList()
            availableStreams.find { s ->
                val u = s.url.lowercase()
                u.isNotEmpty() && !u.contains("b164fbfb43477929") && !u.contains("/h265/") && !u.contains("h265") && !u.contains("hevc")
            } ?: viewModel.selectedStream
        }

        val rawTargetUrl = streamToCast?.url?.ifEmpty { streamUrl } ?: streamUrl
        val targetCookie = streamToCast?.cookie ?: viewModel.selectedStream?.cookie ?: ""

        val effectiveIsAniFam = isAniFam ||
                rawTargetUrl.contains("zokoanime", ignoreCase = true) ||
                rawTargetUrl.contains("dramahot", ignoreCase = true) ||
                rawTargetUrl.contains("megaplay", ignoreCase = true) ||
                rawTargetUrl.contains("shiora", ignoreCase = true) ||
                rawTargetUrl.contains("embermeadow", ignoreCase = true) ||
                rawTargetUrl.contains("laggedduringcutscene", ignoreCase = true) ||
                rawTargetUrl.contains("anipixcdn", ignoreCase = true)

        val isCastle = viewModel.isCastle ||
                rawTargetUrl.contains("fcxmb.com", ignoreCase = true) ||
                rawTargetUrl.contains("hwnou.com", ignoreCase = true)

        // Resolve phone's LAN IP address for Cast receiver
        val wifiIp = com.example.cast.CastForegroundService.getWifiIpAddress()
        val castUrl = if (isCastle && !rawTargetUrl.contains("preview", ignoreCase = true)) {
            // Castle full CDN stream does not require any headers or proxy - stream 100% direct!
            rawTargetUrl
        } else if (wifiIp != "127.0.0.1") {
            context?.let { com.example.data.network.LocalMovieBoxServer.getInstance(it, 3000).start() }
            val encodedTarget = java.net.URLEncoder.encode(rawTargetUrl, "UTF-8")
            val encodedCookie = java.net.URLEncoder.encode(targetCookie, "UTF-8")
            val aniFamParam = if (effectiveIsAniFam) "&isAniFam=true" else ""
            val castleParam = if (isCastle) "&isCastle=true" else ""
            "http://$wifiIp:3000/cast-proxy?url=$encodedTarget&cookie=$encodedCookie$aniFamParam$castleParam"
        } else {
            rawTargetUrl
        }

        // If media is already loaded for this url, don't reload
        val currentMedia = remoteMediaClient.mediaInfo
        if (currentMedia?.contentId == castUrl || currentMedia?.contentUrl == castUrl ||
            currentMedia?.contentId == rawTargetUrl || currentMedia?.contentUrl == rawTargetUrl) {
            return
        }

        val movieMetadata = com.google.android.gms.cast.MediaMetadata(
            if (subject.isTvShow) com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_TV_SHOW
            else com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_MOVIE
        ).apply {
            val title = if (subject.isTvShow) {
                "${subject.name} - S${viewModel.selectedSeason}E${viewModel.currentEpisode?.episodeNumber ?: 1}"
            } else {
                subject.name
            }
            putString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE, title)
            if (subject.isTvShow) {
                putString(com.google.android.gms.cast.MediaMetadata.KEY_SERIES_TITLE, subject.name)
                putInt(com.google.android.gms.cast.MediaMetadata.KEY_SEASON_NUMBER, viewModel.selectedSeason)
                putInt(com.google.android.gms.cast.MediaMetadata.KEY_EPISODE_NUMBER, viewModel.currentEpisode?.episodeNumber ?: 1)
            }
            if (subject.poster.isNotEmpty()) {
                addImage(com.google.android.gms.common.images.WebImage(android.net.Uri.parse(subject.poster)))
            }
        }

        val isM3u8 = rawTargetUrl.contains(".m3u8", ignoreCase = true)
        val isHevc = rawTargetUrl.contains("/h265/", ignoreCase = true) || rawTargetUrl.contains("hevc", ignoreCase = true)
        val mimeType = when {
            isM3u8 -> "application/x-mpegURL"
            isHevc -> "video/mp4; codecs=\"hev1.1.6.L93.B0, mp4a.40.2\""
            else -> "video/mp4"
        }

        val mediaInfo = com.google.android.gms.cast.MediaInfo.Builder(castUrl)
            .setStreamType(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(mimeType)
            .setMetadata(movieMetadata)
            .build()

        val startPosition = viewModel.playbackProgressMs.coerceAtLeast(0L)
        val loadOptions = com.google.android.gms.cast.MediaLoadOptions.Builder()
            .setAutoplay(true)
            .setPlayPosition(startPosition)
            .build()

        val mediaTitle = if (subject.isTvShow) "${subject.name} S${viewModel.selectedSeason}E${viewModel.currentEpisode?.episodeNumber ?: 1}" else subject.name
        if (context != null) {
            com.example.cast.CastForegroundService.start(context, mediaTitle)
        }

        android.util.Log.i("MovieScreens", "Loading media on Cast: url=$castUrl mimeType=$mimeType pos=$startPosition")
        val pendingResult = remoteMediaClient.load(mediaInfo, loadOptions)
        pendingResult.setResultCallback { result ->
            if (result.status.isSuccess) {
                android.util.Log.i("MovieScreens", "Cast media load command acknowledged successfully")
                if (context != null) {
                    com.example.cast.CastForegroundService.start(context, mediaTitle)
                }
            } else {
                android.util.Log.w("MovieScreens", "Cast media load rejected: ${result.status.statusCode} ${result.status.statusMessage}")
            }
        }

        // Pause local player since TV is now playing
        viewModel.isPlaying = false
    } catch (e: Exception) {
        android.util.Log.e("MovieScreens", "Failed to cast media to TV", e)
    }
}

object VideoCacheManager {
    @Volatile
    private var simpleCache: androidx.media3.datasource.cache.SimpleCache? = null

    @Synchronized
    fun getCache(context: android.content.Context): androidx.media3.datasource.cache.SimpleCache {
        if (simpleCache == null) {
            val cacheDir = java.io.File(context.cacheDir, "media_video_cache")
            val evictor = androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(300L * 1024 * 1024) // 300MB fast LRU disk cache
            val databaseProvider = androidx.media3.database.StandaloneDatabaseProvider(context)
            simpleCache = androidx.media3.datasource.cache.SimpleCache(cacheDir, evictor, databaseProvider)
        }
        return simpleCache!!
    }

    /**
     * Token-agnostic cache key matching MovieBox's w.h0(url).
     * Extracts only scheme + authority + path, stripping signed token queries (?Expires, ?Signature, ?sign, ?t).
     * Guarantees 100% cache hits even across session token renewals.
     */
    fun getCacheKey(uri: android.net.Uri): String {
        val path = uri.path ?: ""
        return if (uri.scheme != null && uri.authority != null && path.isNotEmpty()) {
            "${uri.scheme}://${uri.authority}$path"
        } else {
            uri.toString()
        }
    }
}

internal fun buildStreamRequestHeaders(
    streamUrl: String,
    rawCookie: String,
    isAniFam: Boolean,
    isCastle: Boolean,
    fallbackAttempt: Int = 0
): com.example.data.network.ResolvedStreamHeaders {
    return com.example.data.network.StreamReliabilityHelper.buildStreamRequestHeaders(
        streamUrl = streamUrl,
        rawCookie = rawCookie,
        isAniFam = isAniFam,
        isCastle = isCastle,
        fallbackAttempt = fallbackAttempt
    )
}


@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(viewModel: MovieViewModel) {
    val playInfo = viewModel.playInfo ?: return
    val subject = viewModel.selectedSubject ?: return
    val context = LocalContext.current

    // Temporarily pause active music when video starts; resume automatically when video exits
    DisposableEffect(subject.id, viewModel.isTrailerMode) {
        com.example.music.MusicPlayerController.pauseForVideo()
        onDispose {
            com.example.music.MusicPlayerController.resumeAfterVideo()
        }
    }

    val selectedStream = viewModel.selectedStream
    val rawUrl = selectedStream?.url ?: ""
    val streamUrl = if (com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(rawUrl)) rawUrl else ""
    val selectedCookie = selectedStream?.cookie ?: ""
    val subtitleUrl = viewModel.selectedSubtitle?.url

    val previewHeaders = remember(rawUrl, selectedCookie, viewModel.isAniFam, viewModel.isCastle) {
        val resolved = buildStreamRequestHeaders(
            streamUrl = rawUrl,
            rawCookie = selectedCookie,
            isAniFam = viewModel.isAniFam,
            isCastle = viewModel.isCastle
        )
        mutableMapOf<String, String>().apply {
            put("User-Agent", resolved.userAgent)
            putAll(resolved.requestHeaders)
        }
    }

    var activeSheet by remember { mutableStateOf<String?>(null) }
    var showPlayerDownloadQualitySheet by remember { mutableStateOf(false) }
    var isDownloadSelectionMode by remember { mutableStateOf(false) }
    var selectedDownloadQuality by remember { mutableStateOf(viewModel.defaultDownloadQuality.ifEmpty { "1080p" }) }
    val selectedDownloadEpisodes = remember { androidx.compose.runtime.mutableStateListOf<com.example.data.model.Episode>() }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp
    val isFullscreen = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val playerHeight = minOf(screenWidth * (9f / 16f), screenHeight * 0.40f)
    var isControllerVisible by remember { mutableStateOf(true) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var isNightMode by remember { mutableStateOf(false) }
    var isAudioOnlyMode by remember { mutableStateOf(false) }
    var isHardwareDecoder by remember { mutableStateOf(true) }
    var currentResizeMode by remember { mutableStateOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var mainPlayerViewRef by remember { mutableStateOf<androidx.media3.ui.PlayerView?>(null) }

    // Unified Visha Player Drawer, Timer, Repeat, EQ & Gesture States
    var vishaDrawerMode by remember { mutableStateOf(VishaDrawerMode.NONE) }
    var vishaRepeatMode by remember { mutableStateOf(VishaRepeatMode.REPEAT_ALL) }
    var vishaTimerMinutes by remember { mutableIntStateOf(0) } // 0=Off, 15/30/45/60, -1=Custom
    var vishaTimerEndMs by remember { mutableLongStateOf(0L) }
    var vishaTimerRemainingLabel by remember { mutableStateOf("") }
    var showVishaCustomTimerDialog by remember { mutableStateOf(false) }
    var showVishaEqualizerSheet by remember { mutableStateOf(false) }
    var showVishaInfoDialog by remember { mutableStateOf(false) }
    var vishaGesturesEnabled by remember { mutableStateOf(true) }
    val isEqEnabled by AudioEqualizerManager.enabled.collectAsState()
    val isCurrentFav by viewModel.isFavoriteFlow(subject.id).collectAsState(initial = false)
    val musicQueueForMv by com.example.music.MusicPlayerController.queue.collectAsState()

    LaunchedEffect(vishaTimerEndMs) {
        if (vishaTimerEndMs <= 0L) {
            vishaTimerRemainingLabel = ""
            return@LaunchedEffect
        }
        while (vishaTimerEndMs > System.currentTimeMillis()) {
            val leftMs = (vishaTimerEndMs - System.currentTimeMillis()).coerceAtLeast(0L)
            vishaTimerRemainingLabel = formatVishaTime(leftMs)
            delay(1000L)
        }
        vishaTimerEndMs = 0L
        vishaTimerMinutes = 0
        vishaTimerRemainingLabel = ""
        viewModel.isPlaying = false
        Toast.makeText(context, "Sleep timer finished — playback paused", Toast.LENGTH_SHORT).show()
    }

    val playerCoroutineScope = rememberCoroutineScope()
    LaunchedEffect(playInfo.subTitleList, subject.id) {
        if (com.example.util.SubtitleAutoMatcher.isAutoMatchEnabled(context)) {
            val best = com.example.util.SubtitleAutoMatcher.pickBestSubtitle(context, playInfo.subTitleList)
            if (best != null && viewModel.selectedSubtitle == null) {
                val cached = com.example.util.SubtitleAutoMatcher.cacheSubtitleLocally(context, best)
                viewModel.selectedSubtitle = if (cached != null) {
                    best.copy(url = android.net.Uri.fromFile(cached).toString())
                } else {
                    best
                }
            }
        }
    }

    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
    }
    var loudnessEnhancer by remember { mutableStateOf<android.media.audiofx.LoudnessEnhancer?>(null) }

    var gestureIndicatorType by remember { mutableStateOf<String?>(null) }
    var gestureIndicatorValue by remember { mutableStateOf(0) }
    var gestureIndicatorDismissTrigger by remember { mutableStateOf(0L) }
    var gestureDragInitialVolume by remember { mutableStateOf(0) }
    var gestureDragInitialBrightness by remember { mutableStateOf(0.5f) }

    LaunchedEffect(gestureIndicatorDismissTrigger) {
        if (gestureIndicatorDismissTrigger > 0L) {
            delay(1000)
            gestureIndicatorType = null
        }
    }

    val effectiveDetectors = remember(subject.resourceDetectors, subject.dubs, viewModel.selectedSubject?.resourceDetectors) {
        val list = mutableListOf<com.example.data.model.ResourceDetector>()
        list.addAll(viewModel.selectedSubject?.resourceDetectors ?: emptyList())
        if (list.isEmpty()) list.addAll(subject.resourceDetectors)
        if (list.isEmpty() && subject.dubs.isNotEmpty()) {
            list.addAll(subject.dubs.map { com.example.data.model.ResourceDetector(it, it) })
        }
        list.distinctBy { it.name }
    }

    // Double-tap Gesture Indicator States
    var doubleTapActionText by remember { mutableStateOf<String?>(null) }
    var doubleTapActionSide by remember { mutableStateOf<String?>(null) } // "left", "center", "right"
    var gestureAnimTrigger by remember { mutableStateOf(0L) }
    var isLongPressFastForwarding by remember { mutableStateOf(false) }
    var speedBeforeLongPress by remember { mutableStateOf(1.0f) }

    BackHandler {
        if (vishaDrawerMode != VishaDrawerMode.NONE) {
            vishaDrawerMode = VishaDrawerMode.NONE
        } else if (activeSheet != null) {
            activeSheet = null
        } else if (isDownloadSelectionMode) {
            isDownloadSelectionMode = false
        } else if (isFullscreen && subject.isTvShow) {
            val activity = context as? android.app.Activity
            if (activity != null) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                com.example.util.SystemBarsHelper.showSystemBars(activity)
            }
        } else {
            if (viewModel.activeW2GRoom != null) {
                viewModel.leaveActiveW2GRoom()
                viewModel.selectedSubject = null
            }
            viewModel.clearTrailerMode()
            viewModel.playInfo = null
            val activity = context as? android.app.Activity
            if (activity != null) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                com.example.util.SystemBarsHelper.showSystemBars(activity)
            }
        }
    }

    // Google Cast Session State & Listener
    var isCastConnected by remember { mutableStateOf(false) }
    var castButtonRef by remember { mutableStateOf<androidx.mediarouter.app.MediaRouteButton?>(null) }
    val castContext = remember {
        try {
            com.google.android.gms.cast.framework.CastContext.getSharedInstance(context)
        } catch (_: Exception) {
            null
        }
    }

    DisposableEffect(castContext, streamUrl) {
        val sessionManager = castContext?.sessionManager
        val castListener = object : com.google.android.gms.cast.framework.SessionManagerListener<com.google.android.gms.cast.framework.CastSession> {
            override fun onSessionStarted(session: com.google.android.gms.cast.framework.CastSession, sessionId: String) {
                isCastConnected = true
                loadMediaOnCast(session, streamUrl, subject, viewModel, context)
            }
            override fun onSessionResumed(session: com.google.android.gms.cast.framework.CastSession, wasSuspended: Boolean) {
                isCastConnected = true
                loadMediaOnCast(session, streamUrl, subject, viewModel, context)
            }
            override fun onSessionEnded(session: com.google.android.gms.cast.framework.CastSession, error: Int) {
                isCastConnected = false
                com.example.cast.CastForegroundService.stop(context)
            }
            override fun onSessionSuspended(session: com.google.android.gms.cast.framework.CastSession, reason: Int) {
                isCastConnected = false
                com.example.cast.CastForegroundService.stop(context)
            }
            override fun onSessionStarting(session: com.google.android.gms.cast.framework.CastSession) {}
            override fun onSessionStartFailed(session: com.google.android.gms.cast.framework.CastSession, error: Int) {
                isCastConnected = false
                com.example.cast.CastForegroundService.stop(context)
            }
            override fun onSessionEnding(session: com.google.android.gms.cast.framework.CastSession) {}
            override fun onSessionResuming(session: com.google.android.gms.cast.framework.CastSession, sessionId: String) {}
            override fun onSessionResumeFailed(session: com.google.android.gms.cast.framework.CastSession, error: Int) {
                isCastConnected = false
                com.example.cast.CastForegroundService.stop(context)
            }
        }

        // Check current session immediately
        val currentSession = sessionManager?.currentCastSession
        if (currentSession != null && currentSession.isConnected) {
            isCastConnected = true
            loadMediaOnCast(currentSession, streamUrl, subject, viewModel, context)
        }

        sessionManager?.addSessionManagerListener(castListener, com.google.android.gms.cast.framework.CastSession::class.java)
        onDispose {
            sessionManager?.removeSessionManagerListener(castListener, com.google.android.gms.cast.framework.CastSession::class.java)
        }
    }

    LaunchedEffect(viewModel.selectedStream, isCastConnected) {
        if (isCastConnected && castContext != null) {
            val session = castContext.sessionManager?.currentCastSession
            if (session != null && session.isConnected && viewModel.selectedStream != null) {
                loadMediaOnCast(session, viewModel.selectedStream?.url ?: streamUrl, subject, viewModel, context)
            }
        }
    }

    // Initialize Media3 ExoPlayer
    val exoPlayer = remember {
        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
            
        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(context).apply {
            setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setEnableDecoderFallback(true)
            setMediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                val decoders = androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(mimeType, requiresSecure, requiresTunneling)
                if (mimeType.startsWith("video/")) {
                    decoders.sortedWith { d1, d2 ->
                        val n1 = d1.name.lowercase()
                        val n2 = d2.name.lowercase()
                        val sw1 = n1.contains("google") || n1.contains("c2.android") || n1.contains("sw")
                        val sw2 = n2.contains("google") || n2.contains("c2.android") || n2.contains("sw")
                        when {
                            !sw1 && sw2 -> -1 // Priority 1: Hardware decoders (Adreno, Exynos, Mali, Tensor)
                            sw1 && !sw2 -> 1  // Priority 2: Software fallback
                            else -> 0
                        }
                    }
                } else {
                    decoders
                }
            }
        }
        
        // Dynamic Hardware-Based Buffering (Vega-Style)
        val activityManager = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val memoryInfo = android.app.ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        
        val totalRamBytes = memoryInfo.totalMem
        val heapLimitBytes = activityManager.memoryClass * 1024L * 1024L
        
        val safeBufferBytes = minOf(
            (heapLimitBytes * 0.35).toLong(),
            (totalRamBytes / 32)
        ).toInt()
        val targetBufferBytes = safeBufferBytes.coerceAtLeast(32 * 1024 * 1024) // Fallback to 32MB min
        
        val allocator = androidx.media3.exoplayer.upstream.DefaultAllocator(true, androidx.media3.common.C.DEFAULT_BUFFER_SEGMENT_SIZE)
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(
                15000,   // minBufferMs (15s minimum buffer for quick stabilization)
                60000,   // maxBufferMs (60s max buffer to avoid wasted bandwidth)
                500,     // bufferForPlaybackMs (fast 0.5s instant start)
                1200     // bufferForPlaybackAfterRebufferMs (1.2s fast recovery)
            )
            .setTargetBufferBytes(targetBufferBytes) // Dynamically calculated safe limit
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(15000, true) // Keep 15 seconds of previous video in RAM
            .build()

        ExoPlayer.Builder(context)
            .setRenderersFactory(renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, false)
            .build().apply {
                volume = 1.0f
                playWhenReady = viewModel.isPlaying
            }
    }
    DisposableEffect(exoPlayer) {
        try {
            val audioSessionId = exoPlayer.audioSessionId
            if (audioSessionId != androidx.media3.common.C.AUDIO_SESSION_ID_UNSET) {
                val enhancer = android.media.audiofx.LoudnessEnhancer(audioSessionId)
                enhancer.enabled = true
                loudnessEnhancer = enhancer
                AudioEqualizerManager.attachToSession(context, audioSessionId)
            }
        } catch (_: Exception) {}
        onDispose {
            try {
                loudnessEnhancer?.release()
            } catch (_: Exception) {}
            loudnessEnhancer = null
        }
    }

    // Dedicated lightweight preview player for live scrubbing thumbnail frames
    val previewPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            playWhenReady = false
            setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
            addListener(object : androidx.media3.common.Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    android.util.Log.w("PlayerScreen", "Preview player skipped frame: ${error.errorCodeName}")
                }
            })
        }
    }
    DisposableEffect(previewPlayer) {
        onDispose {
            try { previewPlayer.release() } catch (_: Throwable) {}
        }
    }

    var currentProgressMs by remember { mutableStateOf(viewModel.playbackProgressMs) }
    var durationMs by remember { mutableStateOf(viewModel.mediaDurationMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPositionMs by remember { mutableStateOf(0L) }
    var seekFraction by remember { mutableStateOf(0f) }
    var lastSeekFinishedTime by remember { mutableStateOf(0L) }

    var headerRetryAttempt by remember(subject.id, viewModel.currentEpisode?.episodeId, streamUrl) { mutableStateOf(0) }
    val failedStreamUrls = remember(subject.id, viewModel.currentEpisode?.episodeId) { androidx.compose.runtime.mutableStateListOf<String>() }
    var hasRefreshedPlayInfo by remember(subject.id, viewModel.currentEpisode?.episodeId) { mutableStateOf(false) }
    var hasTriedSecondaryFailover by remember(subject.id, viewModel.currentEpisode?.episodeId) { mutableStateOf(false) }
    var playbackErrorMessage by remember(subject.id, viewModel.currentEpisode?.episodeId) { mutableStateOf<String?>(null) }
    var recoveryStatusText by remember(subject.id, viewModel.currentEpisode?.episodeId) { mutableStateOf<String?>(null) }
    var previewPreparedForUrl by remember(subject.id, viewModel.currentEpisode?.episodeId) { mutableStateOf<String?>(null) }
    var activeMediaSourceFactory by remember { mutableStateOf<androidx.media3.exoplayer.source.DefaultMediaSourceFactory?>(null) }
    var activeMediaItem by remember { mutableStateOf<MediaItem?>(null) }

    val latestStreamUrl by rememberUpdatedState(streamUrl)
    val latestHeaderRetryAttempt by rememberUpdatedState(headerRetryAttempt)
    val latestPlayInfo by rememberUpdatedState(viewModel.playInfo)

    // Sync native playlist next/prev buttons transitions with ViewModel selections & W2G Live Sync
    DisposableEffect(exoPlayer) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                viewModel.isPlaying = playWhenReady
                // Live Sync: If host, broadcast play/pause state and current position
                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                    val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                    viewModel.syncW2GPlayback(if (playWhenReady) "play" else "pause", posSec)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Live Sync: When video is loaded and ready, set duration and sync initial position
                if (playbackState == androidx.media3.common.Player.STATE_READY) {
                    val dur = exoPlayer.duration
                    if (dur > 0) {
                        durationMs = dur
                    }
                    currentProgressMs = exoPlayer.currentPosition

                    // Prepare read-only preview player only AFTER main player succeeds to avoid duplicate 403/cache races
                    val factory = activeMediaSourceFactory
                    val item = activeMediaItem
                    if (factory != null && item != null && latestStreamUrl.isNotEmpty() && previewPreparedForUrl != latestStreamUrl) {
                        previewPreparedForUrl = latestStreamUrl
                        try {
                            previewPlayer.setMediaSource(factory.createMediaSource(item))
                            previewPlayer.prepare()
                        } catch (e: Throwable) {
                            android.util.Log.w("PlayerScreen", "Failed to prepare preview player: ${e.message}")
                        }
                    }

                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null) {
                        val initialPosMs = (viewModel.activeW2GRoom?.state?.positionSeconds ?: 0) * 1000L
                        if (initialPosMs > 0 && exoPlayer.currentPosition < 1000L) {
                            exoPlayer.seekTo(initialPosMs)
                            currentProgressMs = initialPosMs
                        }
                        if (!viewModel.isHostingW2G) {
                            val hostPlaying = viewModel.activeW2GRoom?.state?.playing == true
                            exoPlayer.playWhenReady = hostPlaying
                            viewModel.isPlaying = hostPlaying
                        }
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val url = latestStreamUrl
                if (url.isBlank()) return
                val cause = error.cause
                val httpCode = (cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
                val isRecoverableError = httpCode == 400 || httpCode == 403 || httpCode == 401 || httpCode == 404 || httpCode == 410 || httpCode == 416 || httpCode == 429 || httpCode == 451 ||
                    (httpCode != null && httpCode >= 500) ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED

                if (!isRecoverableError) {
                    android.util.Log.w("PlayerScreen", "Playback error (${error.errorCodeName}): ${error.message}")
                    return
                }

                // 1. Handle behind-live-window quickly by re-seeking to default position
                if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    return
                }

                val errLabel = httpCode?.let { "HTTP $it" } ?: error.errorCodeName
                // 2. Retry with alternate header/User-Agent profile (bypassing cache)
                if (latestHeaderRetryAttempt < 3) {
                    val nextAttempt = latestHeaderRetryAttempt + 1
                    android.util.Log.w("PlayerScreen", "Stream $errLabel; retrying with header profile #$nextAttempt")
                    recoveryStatusText = "Trying backup connection (${nextAttempt}/3)…"
                    playbackErrorMessage = null
                    viewModel.playbackProgressMs = exoPlayer.currentPosition.coerceAtLeast(viewModel.playbackProgressMs)
                    headerRetryAttempt = nextAttempt
                    return
                }

                // 3. Mark URL as failed and switch to another mirror/quality if available
                if (!failedStreamUrls.contains(url)) {
                    failedStreamUrls.add(url)
                }
                val fallbackStream = latestPlayInfo?.streamList?.firstOrNull { candidate ->
                    com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(candidate.url) &&
                        candidate.url != url &&
                        !failedStreamUrls.contains(candidate.url)
                }
                if (fallbackStream != null) {
                    android.util.Log.w("PlayerScreen", "Switching to fallback stream ${fallbackStream.quality} after $errLabel")
                    recoveryStatusText = "Switching to ${fallbackStream.quality} mirror…"
                    playbackErrorMessage = null
                    viewModel.playbackProgressMs = exoPlayer.currentPosition.coerceAtLeast(viewModel.playbackProgressMs)
                    viewModel.selectedStream = fallbackStream
                    headerRetryAttempt = 0
                    return
                }

                // 4. All current URLs failed — silently refresh signed URLs once, then failover across secondary providers
                val resumePos = exoPlayer.currentPosition.coerceAtLeast(viewModel.playbackProgressMs)
                if (!hasRefreshedPlayInfo) {
                    hasRefreshedPlayInfo = true
                    recoveryStatusText = "Refreshing stream link…"
                    android.util.Log.w("PlayerScreen", "Refreshing signed stream URLs after $errLabel")
                    viewModel.refreshCurrentStream(resumePos) { refreshed ->
                        if (refreshed) {
                            failedStreamUrls.clear()
                            headerRetryAttempt = 0
                            playbackErrorMessage = null
                            recoveryStatusText = null
                        } else if (!hasTriedSecondaryFailover) {
                            hasTriedSecondaryFailover = true
                            recoveryStatusText = "Trying backup server…"
                            viewModel.trySecondaryProviderFailover(resumePos) { switched ->
                                if (switched) {
                                    failedStreamUrls.clear()
                                    headerRetryAttempt = 0
                                    playbackErrorMessage = null
                                    recoveryStatusText = null
                                } else {
                                    val ytFallback = com.example.util.ReleaseStateHelper.extractYouTubeVideoId(url)
                                        ?: com.example.util.ReleaseStateHelper.extractYouTubeVideoId(subject.trailerUrl)
                                    if (ytFallback != null) {
                                        viewModel.openTrailerPlayer(subject, "https://www.youtube.com/watch?v=$ytFallback")
                                    } else {
                                        recoveryStatusText = null
                                        playbackErrorMessage = "Stream unavailable ($errLabel). Try Retry or switch servers."
                                    }
                                }
                            }
                        } else {
                            val ytFallback = com.example.util.ReleaseStateHelper.extractYouTubeVideoId(url)
                                ?: com.example.util.ReleaseStateHelper.extractYouTubeVideoId(subject.trailerUrl)
                            if (ytFallback != null) {
                                viewModel.openTrailerPlayer(subject, "https://www.youtube.com/watch?v=$ytFallback")
                            } else {
                                recoveryStatusText = null
                                playbackErrorMessage = "Stream unavailable ($errLabel). Try Retry or switch servers."
                            }
                        }
                    }
                } else if (!hasTriedSecondaryFailover) {
                    hasTriedSecondaryFailover = true
                    recoveryStatusText = "Trying backup server…"
                    android.util.Log.w("PlayerScreen", "Trying silent secondary provider failover after $errLabel")
                    viewModel.trySecondaryProviderFailover(resumePos) { switched ->
                        if (switched) {
                            failedStreamUrls.clear()
                            headerRetryAttempt = 0
                            playbackErrorMessage = null
                            recoveryStatusText = null
                        } else {
                            val ytFallback = com.example.util.ReleaseStateHelper.extractYouTubeVideoId(url)
                                ?: com.example.util.ReleaseStateHelper.extractYouTubeVideoId(subject.trailerUrl)
                            if (ytFallback != null) {
                                viewModel.openTrailerPlayer(subject, "https://www.youtube.com/watch?v=$ytFallback")
                            } else {
                                recoveryStatusText = null
                                playbackErrorMessage = "Stream unavailable ($errLabel). Try Retry or switch servers."
                            }
                        }
                    }
                } else {
                    val ytFallback = com.example.util.ReleaseStateHelper.extractYouTubeVideoId(url)
                        ?: com.example.util.ReleaseStateHelper.extractYouTubeVideoId(subject.trailerUrl)
                    if (ytFallback != null) {
                        viewModel.openTrailerPlayer(subject, "https://www.youtube.com/watch?v=$ytFallback")
                    } else {
                        recoveryStatusText = null
                        playbackErrorMessage = "Stream unavailable ($errLabel). Try Retry or switch servers."
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                // Live Sync: If host manually seeks, broadcast seek position
                if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) {
                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                        val posSec = (newPosition.positionMs / 1000).toInt().coerceAtLeast(0)
                        viewModel.syncW2GPlayback("seek", posSec)
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem != null && mediaItem.localConfiguration?.uri?.toString() == "http://dummy.mp4") {
                    val targetEpisodeId = mediaItem.mediaId
                    val targetEpisode = viewModel.episodesList.find { it.episodeId == targetEpisodeId }
                    if (targetEpisode != null) {
                        viewModel.selectEpisode(targetEpisode)
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Live Sync: Guest auto-follows host playback state and position drift
    androidx.compose.runtime.LaunchedEffect(viewModel.activeW2GRoom?.state) {
        val state = viewModel.activeW2GRoom?.state ?: return@LaunchedEffect
        if (viewModel.isAniFam && !viewModel.isHostingW2G && !viewModel.isGuestWatchingOnOwn && exoPlayer.playbackState != androidx.media3.common.Player.STATE_IDLE) {
            val hostPlaying = state.playing == true
            val targetPosMs = (state.positionSeconds * 1000L).coerceAtLeast(0L)

            // Match play/pause
            if (exoPlayer.playWhenReady != hostPlaying) {
                exoPlayer.playWhenReady = hostPlaying
                viewModel.isPlaying = hostPlaying
            }

            // Correct position drift if greater than 2.5 seconds (2500ms)
            val currentPos = exoPlayer.currentPosition
            if (kotlin.math.abs(currentPos - targetPosMs) > 2500L) {
                exoPlayer.seekTo(targetPosMs)
            }
        }
    }

    // Update stream and subtitle configuration
    LaunchedEffect(streamUrl, subtitleUrl, viewModel.currentEpisode?.episodeId, headerRetryAttempt) {
        if (streamUrl.isNotEmpty()) {
            val resolvedHeaders = buildStreamRequestHeaders(
                streamUrl = streamUrl,
                rawCookie = selectedCookie,
                isAniFam = viewModel.isAniFam,
                isCastle = viewModel.isCastle,
                fallbackAttempt = headerRetryAttempt
            )
            val httpDataSourceFactory = com.example.data.network.OkHttpStreamDataSourceFactory(
                client = com.example.data.network.StreamReliabilityHelper.sharedStreamOkHttpClient,
                userAgent = resolvedHeaders.userAgent,
                defaultRequestProperties = resolvedHeaders.requestHeaders
            )

            // 1. Wrap base HTTP DataSource with on-disk LRU media cache (bypass cache on header retry attempts)
            val baseUpstreamFactory: androidx.media3.datasource.DataSource.Factory = if (headerRetryAttempt == 0) {
                androidx.media3.datasource.cache.CacheDataSource.Factory()
                    .setCache(VideoCacheManager.getCache(context))
                    .setUpstreamDataSourceFactory(httpDataSourceFactory)
                    .setCacheKeyFactory { VideoCacheManager.getCacheKey(it.uri) }
                    .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            } else {
                httpDataSourceFactory
            }

            // 2. Option B (RAM DataSource): Intercepts preview .m3u8 requests in RAM without touching disk or local proxy
            val effectiveDataSourceFactory = androidx.media3.datasource.DataSource.Factory {
                val upstream = baseUpstreamFactory.createDataSource()
                object : androidx.media3.datasource.DataSource {
                    private var activeSource: androidx.media3.datasource.DataSource = upstream

                    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                        upstream.addTransferListener(transferListener)
                    }

                    override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                        val uriStr = dataSpec.uri.toString()
                        val isPlaylist = uriStr == streamUrl || uriStr.contains(".m3u8") || uriStr.contains("index_preview")
                        val matchedBytes = if (isPlaylist) {
                            com.example.data.network.CastleNetworkClient.getInMemoryPlaylist(uriStr)
                                ?: com.example.data.network.CastleNetworkClient.getInMemoryPlaylist(streamUrl)
                        } else {
                            null
                        }
                        activeSource = if (matchedBytes != null) {
                            androidx.media3.datasource.ByteArrayDataSource(matchedBytes)
                        } else {
                            upstream
                        }
                        return activeSource.open(dataSpec)
                    }

                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        return activeSource.read(buffer, offset, length)
                    }

                    override fun getUri(): android.net.Uri? {
                        return activeSource.uri
                    }

                    override fun getResponseHeaders(): Map<String, List<String>> {
                        return activeSource.responseHeaders
                    }

                    override fun close() {
                        activeSource.close()
                    }
                }
            }

            val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(streamUrl))
            com.example.data.network.StreamReliabilityHelper.inferMimeType(streamUrl)?.let { inferredMime ->
                mediaItemBuilder.setMimeType(inferredMime)
            }
            if (!subtitleUrl.isNullOrEmpty() && !subtitleUrl.startsWith("hls_text:")) {
                val mimeType = if (subtitleUrl.endsWith(".vtt", ignoreCase = true)) {
                    MimeTypes.TEXT_VTT
                } else {
                    MimeTypes.APPLICATION_SUBRIP
                }
                val subtitleConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUrl))
                    .setMimeType(mimeType)
                    .setLanguage(viewModel.selectedSubtitle?.language ?: "en")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                mediaItemBuilder.setSubtitleConfigurations(listOf(subtitleConfig))
            }

            val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                effectiveDataSourceFactory,
                androidx.media3.extractor.DefaultExtractorsFactory()
            )
            val mediaSource = mediaSourceFactory.createMediaSource(mediaItemBuilder.build())
            playbackErrorMessage = null
            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            val startPos = viewModel.playbackProgressMs.coerceAtLeast(0L)
            if (startPos > 0L) {
                exoPlayer.seekTo(startPos)
            }
            currentProgressMs = startPos
            if (viewModel.isPlaying) {
                exoPlayer.play()
            }

            // Store media source factory & item so previewPlayer prepares only after main player reaches STATE_READY
            activeMediaSourceFactory = mediaSourceFactory
            activeMediaItem = mediaItemBuilder.build()
        }
    }

    // Play/Pause sync
    LaunchedEffect(viewModel.isPlaying) {
        if (viewModel.isPlaying != exoPlayer.playWhenReady) {
            exoPlayer.playWhenReady = viewModel.isPlaying
        }
    }



    // Buffering listener + initial sync so streams never spin forever
    var isBuffering by remember { mutableStateOf(false) }
    DisposableEffect(exoPlayer) {
        isBuffering = (exoPlayer.playbackState == androidx.media3.common.Player.STATE_BUFFERING)
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = (state == androidx.media3.common.Player.STATE_BUFFERING)
                if (state == androidx.media3.common.Player.STATE_READY) {
                    playbackErrorMessage = null
                    recoveryStatusText = null
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Automatic silent failover if PlayerScreen opens with no usable stream URL
    LaunchedEffect(subject.id, viewModel.currentEpisode?.episodeId, streamUrl) {
        if (streamUrl.isEmpty() && !viewModel.isPlaybackLoading && !hasTriedSecondaryFailover) {
            val nextCandidate = latestPlayInfo?.streamList?.firstOrNull { candidate ->
                com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(candidate.url) &&
                    !failedStreamUrls.contains(candidate.url)
            }
            if (nextCandidate != null) {
                viewModel.selectedStream = nextCandidate
                headerRetryAttempt = 0
                return@LaunchedEffect
            }
            hasTriedSecondaryFailover = true
            recoveryStatusText = "Trying backup server…"
            viewModel.trySecondaryProviderFailover(viewModel.playbackProgressMs) { switched ->
                if (switched) {
                    failedStreamUrls.clear()
                    headerRetryAttempt = 0
                    playbackErrorMessage = null
                    recoveryStatusText = null
                } else {
                    recoveryStatusText = null
                    playbackErrorMessage = "No stream returned for this title. Tap Retry or switch servers."
                }
            }
        }
    }

    // 6-second buffering stall watchdog: rotate all 4 headers -> mirror -> refresh -> parallel secondary failover -> terminal error UI
    LaunchedEffect(isBuffering, streamUrl, headerRetryAttempt, viewModel.isPlaying, isSeeking, playbackErrorMessage) {
        if (!isBuffering || streamUrl.isBlank() || !viewModel.isPlaying || isSeeking || playbackErrorMessage != null) return@LaunchedEffect
        val startPos = exoPlayer.currentPosition
        delay(6_000L)
        if (!isBuffering || exoPlayer.playbackState != androidx.media3.common.Player.STATE_BUFFERING) return@LaunchedEffect
        if (exoPlayer.currentPosition > startPos + 1500L) return@LaunchedEffect

        if (headerRetryAttempt < 3) {
            android.util.Log.w("PlayerScreen", "Buffering stall >6s; rotating header profile #${headerRetryAttempt + 1}")
            recoveryStatusText = "Trying backup connection (${headerRetryAttempt + 1}/3)…"
            viewModel.playbackProgressMs = exoPlayer.currentPosition.coerceAtLeast(viewModel.playbackProgressMs)
            headerRetryAttempt += 1
            return@LaunchedEffect
        }

        if (!failedStreamUrls.contains(streamUrl)) {
            failedStreamUrls.add(streamUrl)
        }
        val fallbackStream = latestPlayInfo?.streamList?.firstOrNull { candidate ->
            com.example.data.network.StreamReliabilityHelper.isUsableStreamUrl(candidate.url) &&
                candidate.url != streamUrl &&
                !failedStreamUrls.contains(candidate.url)
        }
        if (fallbackStream != null) {
            android.util.Log.w("PlayerScreen", "Buffering stall >6s; switching to mirror ${fallbackStream.quality}")
            recoveryStatusText = "Switching to ${fallbackStream.quality} mirror…"
            viewModel.playbackProgressMs = exoPlayer.currentPosition.coerceAtLeast(viewModel.playbackProgressMs)
            viewModel.selectedStream = fallbackStream
            headerRetryAttempt = 0
            return@LaunchedEffect
        }

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(viewModel.playbackProgressMs)
        if (!hasRefreshedPlayInfo) {
            hasRefreshedPlayInfo = true
            recoveryStatusText = "Refreshing stream link…"
            viewModel.refreshCurrentStream(resumePos) { refreshed ->
                if (refreshed) {
                    failedStreamUrls.clear()
                    headerRetryAttempt = 0
                    playbackErrorMessage = null
                    recoveryStatusText = null
                } else if (!hasTriedSecondaryFailover) {
                    hasTriedSecondaryFailover = true
                    recoveryStatusText = "Trying backup server…"
                    viewModel.trySecondaryProviderFailover(resumePos) { switched ->
                        if (switched) {
                            failedStreamUrls.clear()
                            headerRetryAttempt = 0
                            playbackErrorMessage = null
                            recoveryStatusText = null
                        } else {
                            recoveryStatusText = null
                            isBuffering = false
                            playbackErrorMessage = "Stream timed out. Tap Retry or try another server."
                        }
                    }
                } else {
                    recoveryStatusText = null
                    isBuffering = false
                    playbackErrorMessage = "Stream timed out. Tap Retry or try another server."
                }
            }
        } else if (!hasTriedSecondaryFailover) {
            hasTriedSecondaryFailover = true
            recoveryStatusText = "Trying backup server…"
            viewModel.trySecondaryProviderFailover(resumePos) { switched ->
                if (switched) {
                    failedStreamUrls.clear()
                    headerRetryAttempt = 0
                    playbackErrorMessage = null
                    recoveryStatusText = null
                } else {
                    recoveryStatusText = null
                    isBuffering = false
                    playbackErrorMessage = "Stream timed out. Tap Retry or try another server."
                }
            }
        } else {
            recoveryStatusText = null
            isBuffering = false
            playbackErrorMessage = "Stream timed out. Tap Retry or try another server."
        }
    }

    // Auto-hide controller when playing
    LaunchedEffect(isControllerVisible, viewModel.isPlaying, isSeeking) {
        if (isControllerVisible && viewModel.isPlaying && !isSeeking) {
            delay(4000)
            isControllerVisible = false
        }
    }

    // Speed sync
    var selectedSpeed by remember { mutableStateOf(1.0f) }
    LaunchedEffect(selectedSpeed) {
        exoPlayer.setPlaybackSpeed(selectedSpeed)
    }

    // Dynamic resolution constraint selector
    LaunchedEffect(selectedStream) {
        val q = selectedStream?.quality ?: "Auto"
        val (maxWidth, maxHeight) = when {
            q.contains("4k", ignoreCase = true) || q.contains("2160") -> Pair(3840, 2160)
            q.contains("2k", ignoreCase = true) || q.contains("1440") -> Pair(2560, 1440)
            q.contains("1080") -> Pair(1920, 1080)
            q.contains("720") -> Pair(1280, 720)
            q.contains("480") -> Pair(854, 480)
            q.contains("360") -> Pair(640, 360)
            q.contains("240") -> Pair(426, 240)
            else -> Pair(Integer.MAX_VALUE, Integer.MAX_VALUE)
        }
        try {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, false)
            val resName = viewModel.selectedResource?.name?.lowercase() ?: ""
            val langCode = when {
                resName.contains("hindi") -> "hi"
                resName.contains("english") -> "en"
                resName.contains("tamil") -> "ta"
                resName.contains("telugu") -> "te"
                resName.contains("malayalam") -> "ml"
                resName.contains("kannada") -> "kn"
                resName.contains("marathi") -> "mr"
                resName.contains("punjabi") -> "pa"
                resName.contains("bengali") -> "bn"
                resName.contains("japanese") -> "ja"
                resName.contains("korean") -> "ko"
                resName.contains("chinese") -> "zh"
                resName.contains("dub") -> "en"
                resName.contains("sub") -> "ja"
                else -> null
            }
            if (langCode != null) {
                builder.setPreferredAudioLanguage(langCode)
            }
            if (q == "Auto") {
                builder.clearVideoSizeConstraints()
                builder.setForceHighestSupportedBitrate(false)
            } else {
                builder.setMaxVideoSize(maxWidth, maxHeight)
                // Force ExoPlayer to pick the highest possible quality within this cap immediately
                // instead of waiting for adaptive bandwidth estimation to trigger a switch
                builder.setForceHighestSupportedBitrate(true)
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (e: Exception) {
            // Log fallback or safety
        }
    }

    // Dynamic subtitle track sync (including embedded HLS text tracks for MX Player)
    LaunchedEffect(viewModel.selectedSubtitle) {
        try {
            val sub = viewModel.selectedSubtitle
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            if (sub == null) {
                builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
            } else if (sub.url.startsWith("hls_text:")) {
                val langCode = sub.url.removePrefix("hls_text:")
                builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                if (langCode.isNotBlank()) builder.setPreferredTextLanguage(langCode)
            } else {
                builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (_: Exception) {}
    }

    // Dynamic audio track preference sync for all providers (AniFam, Castle, MovieBox, MX Player)
    LaunchedEffect(viewModel.selectedResource) {
        try {
            val resName = viewModel.selectedResource?.name?.lowercase() ?: ""
            val langCode = when {
                resName.contains("hindi") -> "hi"
                resName.contains("english") -> "en"
                resName.contains("tamil") -> "ta"
                resName.contains("telugu") -> "te"
                resName.contains("malayalam") -> "ml"
                resName.contains("kannada") -> "kn"
                resName.contains("marathi") -> "mr"
                resName.contains("punjabi") -> "pa"
                resName.contains("bengali") -> "bn"
                resName.contains("japanese") -> "ja"
                resName.contains("korean") -> "ko"
                resName.contains("chinese") -> "zh"
                resName.contains("dub") -> "en"
                resName.contains("sub") -> "ja"
                else -> null
            }
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, false)
            if (langCode != null) {
                builder.setPreferredAudioLanguage(langCode)
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (_: Exception) {}
    }

    // Listen to player progress ticking
    LaunchedEffect(viewModel.isPlaying) {
        if (viewModel.isPlaying) {
            while (true) {
                if (!isSeeking && !viewModel.isPlaybackLoading && System.currentTimeMillis() - lastSeekFinishedTime > 1200L) {
                    val pos = exoPlayer.currentPosition
                    val dur = exoPlayer.duration
                    if (dur > 0) {
                        currentProgressMs = pos
                        durationMs = dur
                        viewModel.updatePlaybackProgress(pos, dur)
                    }
                }
                delay(1000)
            }
        }
    }

    var showPreRollAd by remember(subject.id, viewModel.currentEpisode?.episodeNumber, viewModel.isPaidPremium) {
        mutableStateOf(viewModel.requiresPreRollAd())
    }
    val currentConfig = androidx.compose.ui.platform.LocalConfiguration.current

    LaunchedEffect(showPreRollAd, viewModel.isPaidPremium) {
        if (viewModel.isPaidPremium) {
            showPreRollAd = false
        }
        if (showPreRollAd) {
            try { exoPlayer.playWhenReady = false } catch (_: Exception) {}
        }
    }

    LaunchedEffect(currentConfig.orientation) {
        val act = context as? android.app.Activity
        if (currentConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            com.example.util.SystemBarsHelper.enterImmersiveFullscreen(act)
        } else {
            com.example.util.SystemBarsHelper.showSystemBars(act)
        }
    }

    DisposableEffect(Unit) {
        val activity = context as? android.app.Activity
        // Follow the device's system auto-rotate setting by default
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose {
            exoPlayer.release()
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.example.util.SystemBarsHelper.showSystemBars(activity)
        }
    }

    val activity = context as? android.app.Activity
    val isInPip = activity?.isInPictureInPictureMode ?: false

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Invisible MediaRouteButton bridge for native Android Cast dialog triggering
        AndroidView(
            factory = { ctx ->
                val themeCtx = android.view.ContextThemeWrapper(ctx, androidx.appcompat.R.style.Theme_AppCompat)
                androidx.mediarouter.app.MediaRouteButton(themeCtx).apply {
                    com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(themeCtx, this)
                    castButtonRef = this
                    alpha = 0f
                }
            },
            modifier = Modifier.size(1.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
        ) {

            // Top Bar in Portrait W2G Mode (matches AniFam official W2G UI)
            if (!isFullscreen && !isInPip && viewModel.isAniFam && viewModel.activeW2GRoom != null) {
                val room = viewModel.activeW2GRoom!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.leaveActiveW2GRoom()
                            viewModel.selectedSubject = null
                            viewModel.clearTrailerMode()
                            viewModel.playInfo = null
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Leave Watch Party", tint = Color.White)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room.name?.ifEmpty { null } ?: room.host?.name ?: "Watch Party",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val epNumber = room.episode?.episodeNumber ?: viewModel.currentEpisode?.episodeNumber ?: 1
                        val subText = "${room.anime?.title ?: subject.name} - Ep $epNumber"
                        Text(
                            text = subText,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = {
                            viewModel.leaveActiveW2GRoom()
                            viewModel.selectedSubject = null
                            viewModel.clearTrailerMode()
                            viewModel.playInfo = null
                        }
                    ) {
                        Text(
                            text = if (viewModel.isHostingW2G) "End room" else "Leave room",
                            color = Color(0xFFEF4444),
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            // Player Container (Always present in tree at index 0)
        Box(
            modifier = if (isFullscreen || isInPip) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(playerHeight)
            }
        ) {
            val youtubeTrailerId = remember(viewModel.isTrailerMode, viewModel.activeTrailerUrl, streamUrl) {
                if (viewModel.isTrailerMode) {
                    com.example.util.ReleaseStateHelper.extractYouTubeVideoId(viewModel.activeTrailerUrl)
                } else {
                    com.example.util.ReleaseStateHelper.extractYouTubeVideoId(streamUrl)
                }
            }

            if (youtubeTrailerId != null) {
                val badgeLabel = remember(subject.id, subject.name, subject.genres, subject.isTvShow, viewModel.isTrailerMode) {
                    val lowerTitle = subject.name.lowercase()
                    val lowerGenres = subject.genres.joinToString(" ").lowercase()
                    val combined = "$lowerTitle $lowerGenres"
                    when {
                        subject.id.startsWith("ytmv_") || combined.contains("music video") || combined.contains("mixtape") || combined.contains("non stop") || combined.contains("nonstop") -> "MUSIC VIDEO"
                        subject.id.startsWith("nolly_") && (combined.contains("part ") || combined.contains("ep ") || combined.contains("episode") || subject.isTvShow) -> "EPISODE"
                        subject.id.startsWith("nolly_") || combined.contains("full movie") || combined.contains("nollywood") -> "FULL MOVIE"
                        subject.id.startsWith("yt_trailer_") || combined.contains("trailer") || combined.contains("teaser") -> "TRAILER"
                        combined.contains("comedy") || combined.contains("skit") || combined.contains("stand up") -> "COMEDY"
                        combined.contains("sports") || combined.contains("highlight") || combined.contains("goals") -> "SPORTS"
                        subject.isTvShow || combined.contains("episode") -> "EPISODE"
                        combined.contains("full") && combined.contains("movie") -> "FULL MOVIE"
                        else -> "CLIP"
                    }
                }
                com.example.ui.components.UnifiedYouTubePlayer(
                    initialVideoId = youtubeTrailerId,
                    title = subject.name,
                    subtitle = subject.description.ifBlank { subject.genres.firstOrNull().orEmpty() },
                    thumbnailUrl = subject.backdrop ?: subject.poster,
                    badgeLabel = badgeLabel,
                    isFullscreen = isFullscreen,
                    onBack = {
                        val activity = context as? android.app.Activity
                        if (isFullscreen) {
                            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            com.example.util.SystemBarsHelper.showSystemBars(activity)
                        } else {
                            viewModel.clearTrailerMode()
                            viewModel.playInfo = null
                            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            com.example.util.SystemBarsHelper.showSystemBars(activity)
                        }
                    },
                    onToggleFullscreen = {
                        val activity = context as? android.app.Activity
                        if (activity != null) {
                            if (isFullscreen) {
                                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                com.example.util.SystemBarsHelper.showSystemBars(activity)
                            } else {
                                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                com.example.util.SystemBarsHelper.enterImmersiveFullscreen(activity)
                            }
                        }
                    },
                    onSwitchToAudioOnly = { vid, vidTitle, vidSub, vidThumb, posMs ->
                        val track = com.example.data.model.MusicTrack(
                            id = vid,
                            source = com.example.data.model.MusicSource.YTMUSIC,
                            title = vidTitle,
                            artist = vidSub.ifBlank { "DMXplay Audio" },
                            artworkUrl = vidThumb
                        )
                        com.example.music.MusicPlayerController.playTrack(
                            context = context,
                            track = track,
                            queueList = listOf(track),
                            fromLabel = "Background Audio"
                        )
                        if (posMs > 1000L) {
                            com.example.music.MusicPlayerController.seekTo(posMs)
                        }
                        viewModel.clearTrailerMode()
                        viewModel.playInfo = null
                        Toast.makeText(context, "Playing audio in background", Toast.LENGTH_SHORT).show()
                    },
                    onVideoIdReplaced = { newId ->
                        viewModel.replaceActiveTrailerUrl("https://www.youtube.com/watch?v=$newId")
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (streamUrl.isNotEmpty()) {
                AndroidView(
                    factory = { ctx ->
                        val view = android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.texture_player_view, null) as androidx.media3.ui.PlayerView
                        view.keepScreenOn = true
                        view.isHapticFeedbackEnabled = false
                        view.isSoundEffectsEnabled = false
                        view.layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        view.apply {
                            subtitleView?.setViewType(androidx.media3.ui.SubtitleView.VIEW_TYPE_CANVAS)
                            val cleanStyle = androidx.media3.ui.CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                                androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                android.graphics.Color.BLACK,
                                null
                            )
                            subtitleView?.setStyle(cleanStyle)
                        }
                    },
                    update = { view ->
                        mainPlayerViewRef = view
                        view.resizeMode = currentResizeMode
                        val bottomSubPadDp = when {
                            isControllerVisible && isFullscreen -> 88
                            isControllerVisible -> 52
                            else -> 8
                        }
                        val bottomSubPadPx = (bottomSubPadDp * view.resources.displayMetrics.density).toInt()
                        view.subtitleView?.setPadding(0, 0, 0, bottomSubPadPx)
                        if (view.player != exoPlayer) {
                            view.player = exoPlayer
                        }
                    },
                    onRelease = { view ->
                        mainPlayerViewRef = null
                        view.player = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isAudioOnlyMode) {
                com.example.ui.components.AudioOnlyOverlayCard(
                    title = subject.name,
                    subtitle = viewModel.currentEpisode?.title?.ifBlank { subject.genres.joinToString(" • ") }
                        ?: subject.genres.joinToString(" • "),
                    onSwitchBackToVideo = { isAudioOnlyMode = false },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isNightMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f))
                    )
                }



            if (youtubeTrailerId == null) {
                // Universal Gestures Layer (Single tap toggles UI, Double tap Left = -5s, Center = Pause/Play, Right = +10s)
                val density = androidx.compose.ui.platform.LocalDensity.current
                val coroutineScope = rememberCoroutineScope()

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isScreenLocked, youtubeTrailerId) {
                            if (isScreenLocked || youtubeTrailerId != null) return@pointerInput
                            val width = size.width
                            val height = size.height
                            detectVerticalDragGestures(
                                onDragStart = { offset ->
                                    val isLeft = offset.x < width * 0.5f
                                    if (isLeft) {
                                        // Left side: Brightness
                                        val activity = context as? android.app.Activity
                                        val cur = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                                            ?: try {
                                                android.provider.Settings.System.getInt(
                                                    context.contentResolver,
                                                    android.provider.Settings.System.SCREEN_BRIGHTNESS
                                                ) / 255f
                                            } catch (_: Exception) { 0.5f }
                                        gestureDragInitialBrightness = cur
                                        gestureIndicatorType = "brightness"
                                        gestureIndicatorValue = (cur * 100).roundToInt()
                                    } else {
                                        // Right side: Volume (up to 200%)
                                        val curVol = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
                                        val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                                        val currentGain: Int = try { loudnessEnhancer?.targetGain?.toInt() ?: 0 } catch (_: Exception) { 0 }
                                        val initialPct: Int = if (currentGain > 0) {
                                            100 + (currentGain / 10).coerceIn(1, 100)
                                        } else if (maxVol > 0) {
                                            ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                                        } else {
                                            0
                                        }
                                        gestureDragInitialVolume = initialPct
                                        gestureIndicatorType = "volume"
                                        gestureIndicatorValue = initialPct
                                    }
                                    gestureIndicatorDismissTrigger = System.currentTimeMillis()
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    if (gestureIndicatorType == "brightness") {
                                        val activity = context as? android.app.Activity
                                        val delta = -dragAmount / (height * 0.75f)
                                        gestureDragInitialBrightness = (gestureDragInitialBrightness + delta).coerceIn(0.01f, 1.0f)
                                        val lp = activity?.window?.attributes
                                        if (lp != null) {
                                            lp.screenBrightness = gestureDragInitialBrightness
                                            activity.window.attributes = lp
                                        }
                                        gestureIndicatorValue = (gestureDragInitialBrightness * 100).roundToInt()
                                    } else if (gestureIndicatorType == "volume") {
                                        val deltaPct = (-dragAmount / (height * 0.75f)) * 200f
                                        gestureDragInitialVolume = (gestureDragInitialVolume + deltaPct.roundToInt()).coerceIn(0, 200)
                                        val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                                        if (gestureDragInitialVolume <= 100) {
                                            try { loudnessEnhancer?.setTargetGain(0) } catch (_: Exception) {}
                                            val targetSysVol = ((gestureDragInitialVolume / 100f) * maxVol).roundToInt()
                                            audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetSysVol, 0)
                                        } else {
                                            audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, maxVol, 0)
                                            val boostPct = gestureDragInitialVolume - 100
                                            val gainMb = boostPct * 10
                                            try {
                                                loudnessEnhancer?.setTargetGain(gainMb)
                                                loudnessEnhancer?.enabled = true
                                            } catch (_: Exception) {}
                                        }
                                        gestureIndicatorValue = gestureDragInitialVolume
                                    }
                                    gestureIndicatorDismissTrigger = System.currentTimeMillis()
                                },
                                onDragEnd = {
                                    gestureIndicatorDismissTrigger = System.currentTimeMillis()
                                },
                                onDragCancel = {
                                    gestureIndicatorDismissTrigger = System.currentTimeMillis()
                                }
                            )
                        }
                        .pointerInput(isScreenLocked) {
                            if (isScreenLocked) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var isHolding = false
                                var hasMovedOrDragged = false
                                val touchSlop = viewConfiguration.touchSlop

                                try {
                                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                    withTimeout(longPressTimeout) {
                                        // Wait to see if drag or release happens before long press triggers
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) {
                                                hasMovedOrDragged = true
                                                break
                                            }
                                            if ((change.position - down.position).getDistance() > touchSlop ||
                                                event.changes.count { it.pressed } > 1 ||
                                                gestureIndicatorType != null
                                            ) {
                                                hasMovedOrDragged = true
                                                break
                                            }
                                        }
                                    }
                                } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) {
                                    // Long press triggered only if user held still without dragging
                                    if (!hasMovedOrDragged && gestureIndicatorType == null && exoPlayer.isPlaying) {
                                        isHolding = true
                                        speedBeforeLongPress = exoPlayer.playbackParameters.speed
                                        exoPlayer.setPlaybackSpeed(2.0f)
                                        isLongPressFastForwarding = true
                                    }
                                }

                                if (isHolding) {
                                    // Keep playing at 2.0x until pointer is released
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) {
                                            break
                                        }
                                    }
                                    // Pointer released: restore previous playback speed
                                    exoPlayer.setPlaybackSpeed(speedBeforeLongPress)
                                    isLongPressFastForwarding = false
                                }
                            }
                        }
                        .pointerInput(isScreenLocked) {
                            detectTapGestures(
                                onTap = {
                                    isControllerVisible = !isControllerVisible
                                },
                                onDoubleTap = if (isScreenLocked) null else { tapOffset: androidx.compose.ui.geometry.Offset ->
                                    val width = size.width.toFloat()
                                    val x = tapOffset.x
                                    val leftBoundary = width * 0.35f
                                    val rightBoundary = width * 0.65f

                                    // If guest in W2G, mark independent playback (watching on own)
                                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                                        viewModel.isGuestWatchingOnOwn = true
                                    }

                                    when {
                                        x < leftBoundary -> {
                                            // Left side: rewind 10 seconds (matches AniFam official player)
                                            val current = exoPlayer.currentPosition
                                            val target = (current - 10000L).coerceAtLeast(0L)
                                            exoPlayer.seekTo(target)
                                            if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                val posSec = (target / 1000).toInt().coerceAtLeast(0)
                                                viewModel.syncW2GPlayback("seek", posSec)
                                            }
                                            doubleTapActionSide = "left"
                                            doubleTapActionText = "-10s"
                                            gestureAnimTrigger = System.currentTimeMillis()
                                        }
                                        x > rightBoundary -> {
                                            // Right side: forward 10 seconds
                                            val current = exoPlayer.currentPosition
                                            val dur = exoPlayer.duration
                                            val target = if (dur > 0) (current + 10000L).coerceAtMost(dur) else current + 10000L
                                            exoPlayer.seekTo(target)
                                            if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                val posSec = (target / 1000).toInt().coerceAtLeast(0)
                                                viewModel.syncW2GPlayback("seek", posSec)
                                            }
                                            doubleTapActionSide = "right"
                                            doubleTapActionText = "+10s"
                                            gestureAnimTrigger = System.currentTimeMillis()
                                        }
                                        else -> {
                                            // Center: toggle play / pause (stop video)
                                            if (exoPlayer.isPlaying) {
                                                exoPlayer.pause()
                                                viewModel.isPlaying = false
                                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                    val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                                                    viewModel.syncW2GPlayback("pause", posSec)
                                                }
                                                doubleTapActionSide = "center"
                                                doubleTapActionText = "PAUSE"
                                            } else {
                                                exoPlayer.play()
                                                viewModel.isPlaying = true
                                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                    val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                                                    viewModel.syncW2GPlayback("play", posSec)
                                                }
                                                doubleTapActionSide = "center"
                                                doubleTapActionText = "PLAY"
                                            }
                                            gestureAnimTrigger = System.currentTimeMillis()
                                        }
                                    }
                                }
                            )
                        }
                )

                // Double-Tap Animated Feedback Badges
                LaunchedEffect(gestureAnimTrigger) {
                    if (gestureAnimTrigger > 0L) {
                        delay(750)
                        doubleTapActionSide = null
                        doubleTapActionText = null
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = doubleTapActionSide != null,
                    enter = fadeIn(tween(150)) + scaleIn(tween(150)),
                    exit = fadeOut(tween(250)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (doubleTapActionSide) {
                            "left" -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(0.38f)
                                        .align(Alignment.CenterStart)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            Icons.Filled.Replay5,
                                            contentDescription = "Rewind 5s",
                                            tint = Color.White,
                                            modifier = Modifier.size(46.dp)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = doubleTapActionText ?: "-5s",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            "right" -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(0.38f)
                                        .align(Alignment.CenterEnd)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color.Transparent, Color.White.copy(alpha = 0.22f))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            Icons.Filled.Forward10,
                                            contentDescription = "Forward 10s",
                                            tint = Color.White,
                                            modifier = Modifier.size(46.dp)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = doubleTapActionText ?: "+10s",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            "center" -> {
                                Box(
                                    modifier = Modifier
                                        .size(80.dp)
                                        .align(Alignment.Center)
                                        .background(Color.Black.copy(alpha = 0.65f), shape = RoundedCornerShape(20.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            if (viewModel.isPlaying) com.example.ui.icons.SmoothIcons.Play else com.example.ui.icons.SmoothIcons.Pause,
                                            contentDescription = "Play/Pause Toggle",
                                            tint = Color.White,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text(
                                            text = doubleTapActionText ?: "",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Long-Press 2X Speed HUD Pill Overlay (YouTube / MX Player style)
                androidx.compose.animation.AnimatedVisibility(
                    visible = isLongPressFastForwarding,
                    enter = fadeIn(tween(120)) + scaleIn(tween(120)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 28.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.75f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = com.example.ui.icons.SmoothIcons.FastForward,
                                contentDescription = "2x Speed",
                                tint = CyanAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "2X Speed",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }

                // Long-Press 2X Speed HUD Pill Overlay (YouTube / MX Player style)
                androidx.compose.animation.AnimatedVisibility(
                    visible = isLongPressFastForwarding,
                    enter = fadeIn(tween(120)) + scaleIn(tween(120)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 28.dp)
                ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = com.example.ui.icons.SmoothIcons.FastForward,
                        contentDescription = "2x Speed",
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "2X Speed",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        // Swipe Gesture HUD Overlay (Compact top pill: Volume 0-200% & Brightness 0-100%)
                GestureIndicatorHud(
                    gestureIndicatorType = gestureIndicatorType,
                    gestureIndicatorValue = gestureIndicatorValue,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 28.dp)
                )

                PlayerVishaControlsSection(
                    subject = subject,
                    viewModel = viewModel,
                    exoPlayer = exoPlayer,
                    previewPlayer = previewPlayer,
                    streamUrl = streamUrl,
                    isFullscreen = isFullscreen,
                    isInPip = isInPip,
                    isBuffering = isBuffering,
                    playbackErrorMessage = playbackErrorMessage,
                    isScreenLocked = isScreenLocked,
                    onToggleLock = { isScreenLocked = !isScreenLocked },
                    isControllerVisible = isControllerVisible,
                    onSetControllerVisible = { isControllerVisible = it },
                    isAudioOnlyMode = isAudioOnlyMode,
                    onToggleAudioOnly = {
                        isAudioOnlyMode = !isAudioOnlyMode
                        Toast.makeText(
                            context,
                            if (isAudioOnlyMode) "Background audio mode on" else "Video mode restored",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    isHardwareDecoder = isHardwareDecoder,
                    resizeLabel = when (currentResizeMode) {
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
                        else -> "Fit"
                    },
                    onCycleAspectRatio = {
                        currentResizeMode = when (currentResizeMode) {
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        mainPlayerViewRef?.resizeMode = currentResizeMode
                        val label = when (currentResizeMode) {
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
                            else -> "Fit"
                        }
                        Toast.makeText(context, "Aspect: $label", Toast.LENGTH_SHORT).show()
                    },
                    isCastConnected = isCastConnected,
                    onCastClick = {
                        if (castButtonRef != null) {
                            castButtonRef?.performClick()
                        } else {
                            Toast.makeText(context, "Searching for Cast devices...", Toast.LENGTH_SHORT).show()
                        }
                    },
                    audioManager = audioManager,
                    currentProgressMs = currentProgressMs,
                    onSetCurrentProgressMs = { currentProgressMs = it },
                    durationMs = durationMs,
                    isSeeking = isSeeking,
                    onSetSeeking = {
                        isSeeking = it
                        if (it) isControllerVisible = true
                    },
                    seekPositionMs = seekPositionMs,
                    seekFraction = seekFraction,
                    onSeekPreview = { ms, frac ->
                        seekPositionMs = ms
                        seekFraction = frac
                    },
                    onSetLastSeekFinishedTime = { lastSeekFinishedTime = it },
                    vishaDrawerMode = vishaDrawerMode,
                    onSetDrawerMode = { vishaDrawerMode = it },
                    vishaRepeatMode = vishaRepeatMode,
                    onSetRepeatMode = { vishaRepeatMode = it },
                    vishaTimerMinutes = vishaTimerMinutes,
                    vishaTimerRemainingLabel = vishaTimerRemainingLabel,
                    onSetTimer = { mins, endMs ->
                        vishaTimerMinutes = mins
                        vishaTimerEndMs = endMs
                    },
                    showVishaCustomTimerDialog = showVishaCustomTimerDialog,
                    onSetShowCustomTimerDialog = { showVishaCustomTimerDialog = it },
                    showVishaEqualizerSheet = showVishaEqualizerSheet,
                    onSetShowEqualizerSheet = { showVishaEqualizerSheet = it },
                    showVishaInfoDialog = showVishaInfoDialog,
                    onSetShowInfoDialog = { showVishaInfoDialog = it },
                    isEqEnabled = isEqEnabled,
                    isCurrentFav = isCurrentFav,
                    vishaGesturesEnabled = vishaGesturesEnabled,
                    onToggleGestures = { vishaGesturesEnabled = !vishaGesturesEnabled },
                    musicQueueForMv = musicQueueForMv,
                    onOpenActiveSheet = { activeSheet = it }
                )


                // AniFam Floating "Skip Intro" Button (hidden if disabled or if Next Episode button is active to prevent overlap)
                val skipPlayerPrefs = remember { com.example.data.preferences.PreferencesManager(context) }
                val isTvShowForSkip = subject.isTvShow || viewModel.episodesList.isNotEmpty()
                val currentEpForSkip = viewModel.currentEpisode
                val hasNextEpForSkip = remember(currentEpForSkip, viewModel.episodesList) {
                    if (currentEpForSkip != null) {
                        val idx = viewModel.episodesList.indexOfFirst { it.episodeNumber == currentEpForSkip.episodeNumber }
                        idx != -1 && idx < viewModel.episodesList.size - 1
                    } else false
                }
                val remainingMsForSkip = durationMs - currentProgressMs
                val nextEpWindowMs = when (skipPlayerPrefs.nextEpisodeTimingMode) {
                    "from_start" -> Long.MAX_VALUE
                    "custom" -> skipPlayerPrefs.nextEpisodeCustomMinutes.coerceIn(1, 30) * 60_000L
                    else -> 300_000L
                }
                val isNextButtonShowing = isTvShowForSkip && hasNextEpForSkip && durationMs > 0 &&
                    (skipPlayerPrefs.nextEpisodeTimingMode == "from_start" || remainingMsForSkip in 1L..nextEpWindowMs)

                val introStartSec = playInfo.skipIntroStartSec
                val introEndSec = playInfo.skipIntroEndSec
                if (viewModel.isAniFam &&
                    skipPlayerPrefs.skipIntroEnabled &&
                    !isNextButtonShowing &&
                    !isInPip &&
                    !(isFullscreen && isScreenLocked) &&
                    introStartSec != null &&
                    introEndSec != null &&
                    introEndSec > introStartSec &&
                    currentProgressMs in (introStartSec * 1000L) until (introEndSec * 1000L)
                ) {
                    val skipBottomPadding = when {
                        isControllerVisible && isFullscreen -> 96.dp
                        isControllerVisible -> 56.dp
                        else -> 24.dp
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = skipBottomPadding)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black.copy(alpha = 0.85f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                            .clickable {
                                exoPlayer.seekTo(introEndSec * 1000L)
                                currentProgressMs = introEndSec * 1000L
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Skip Intro",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = com.example.ui.icons.SmoothIcons.SkipNext,
                                contentDescription = "Skip Intro",
                                tint = CyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Transparent click catcher overlay on player view when bottom sheet is active
                if (activeSheet != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { activeSheet = null }
                    )
                }
                // Terminal error card with Retry / Switch Server / Next Episode OR bounded loading spinner + recovery label
                if (playbackErrorMessage != null && !viewModel.isPlaybackLoading) {
                    val currentEp = viewModel.currentEpisode
                    val nextEpisodeCandidate = if (subject.isTvShow && currentEp != null) {
                        val idx = viewModel.episodesList.indexOfFirst { it.episodeId == currentEp.episodeId }
                        if (idx >= 0 && idx + 1 < viewModel.episodesList.size) viewModel.episodesList[idx + 1] else null
                    } else null
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 20.dp)
                            .background(Color(0xE60B111C), RoundedCornerShape(16.dp))
                            .border(1.dp, CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Playback Unavailable",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = playbackErrorMessage.orEmpty(),
                            color = Color(0xFF9FB3C8),
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Button(
                                onClick = {
                                    playbackErrorMessage = null
                                    recoveryStatusText = "Refreshing stream…"
                                    failedStreamUrls.clear()
                                    headerRetryAttempt = 0
                                    hasRefreshedPlayInfo = false
                                    hasTriedSecondaryFailover = false
                                    viewModel.refreshCurrentStream(viewModel.playbackProgressMs) { ok ->
                                        recoveryStatusText = null
                                        if (!ok) {
                                            playbackErrorMessage = "Still unable to load stream. Try switching server."
                                        }
                                    }
                                },
                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                    containerColor = CyanAccent,
                                    contentColor = Color(0xFF04101A)
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("player_retry_button")
                            ) {
                                Text("Retry", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    playbackErrorMessage = null
                                    recoveryStatusText = "Switching server…"
                                    failedStreamUrls.clear()
                                    headerRetryAttempt = 0
                                    viewModel.trySecondaryProviderFailover(viewModel.playbackProgressMs) { switched ->
                                        recoveryStatusText = null
                                        if (!switched) {
                                            playbackErrorMessage = "No alternate server had a working link."
                                        }
                                    }
                                },
                                border = androidx.compose.foundation.BorderStroke(1.dp, CyanAccent.copy(alpha = 0.7f)),
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    contentColor = CyanAccent
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("player_switch_server_button")
                            ) {
                                Text("Switch Server", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (nextEpisodeCandidate != null) {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    playbackErrorMessage = null
                                    recoveryStatusText = null
                                    failedStreamUrls.clear()
                                    headerRetryAttempt = 0
                                    hasRefreshedPlayInfo = false
                                    hasTriedSecondaryFailover = false
                                    viewModel.selectEpisode(nextEpisodeCandidate)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("player_next_episode_button")
                            ) {
                                Text(
                                    "Try Next Episode (E${nextEpisodeCandidate.episodeNumber})",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                } else if (!isControllerVisible && (streamUrl.isEmpty() || isBuffering || viewModel.isPlaybackLoading)) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = CyanAccent)
                        if (!recoveryStatusText.isNullOrBlank()) {
                            Text(
                                text = recoveryStatusText.orEmpty(),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .background(Color(0xB30B111C), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Portrait Details panel scroll container at bottom (only in portrait mode)
        if (!isFullscreen && !isInPip) {
            if (activeSheet == null) {
                com.example.ui.components.EmbeddedPlayerQuickBar(
                    subject = subject,
                    isAudioOnly = isAudioOnlyMode,
                    isTrailerMode = viewModel.isTrailerMode,
                    onToggleAudioOnly = { isAudioOnlyMode = !isAudioOnlyMode },
                    onAutoMatchSubtitles = {
                        playerCoroutineScope.launch {
                            val pool = playInfo.subTitleList.ifEmpty {
                                com.example.util.SubtitleAutoMatcher.searchExternalSubtitles(subject.name)
                            }
                            val best = com.example.util.SubtitleAutoMatcher.pickBestSubtitle(context, pool)
                            if (best != null) {
                                val cached = com.example.util.SubtitleAutoMatcher.cacheSubtitleLocally(context, best)
                                viewModel.selectedSubtitle = if (cached != null) {
                                    best.copy(url = android.net.Uri.fromFile(cached).toString())
                                } else {
                                    best
                                }
                                android.widget.Toast.makeText(context, "Matched ${best.language} subtitles", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                android.widget.Toast.makeText(context, "No matching subtitles found", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onAddToList = {
                        viewModel.toggleFavorite(subject)
                        android.widget.Toast.makeText(context, "Updated your list", android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onShare = {
                        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, "Watch ${subject.name} on DMXplay: https://www.dmxplay.site/")
                        }
                        context.startActivity(android.content.Intent.createChooser(sendIntent, "Share ${subject.name}"))
                    },
                    onDownload = {
                        showPlayerDownloadQualitySheet = true
                        viewModel.fetchMovieDownloadQualities(subject)
                    },
                    onOpenDownloads = {
                        android.widget.Toast.makeText(context, "Saved in Downloads/DMXplay", android.widget.Toast.LENGTH_SHORT).show()
                    }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (activeSheet != null) {
                    PlayerPortraitSheetPanel(
                        activeSheet = activeSheet!!,
                        subject = subject,
                        playInfo = playInfo,
                        viewModel = viewModel,
                        exoPlayer = exoPlayer,
                        effectiveDetectors = effectiveDetectors,
                        isCastConnected = isCastConnected,
                        selectedSpeed = selectedSpeed,
                        onCastClick = { castButtonRef?.performClick() },
                        onSelectSpeed = { selectedSpeed = it },
                        onSetActiveSheet = { activeSheet = it }
                    )
                } else if (viewModel.isAniFam && viewModel.activeW2GRoom != null) {
                    // Dedicated W2G Watch Party Screen (matches image 2)
                    W2GPartyPlayerBottomView(
                        room = viewModel.activeW2GRoom!!,
                        viewModel = viewModel,
                        context = context,
                        onSyncWithHost = {
                            viewModel.isGuestWatchingOnOwn = false
                            val state = viewModel.activeW2GRoom?.state
                            val targetPosMs = (state?.positionSeconds ?: 0) * 1000L
                            exoPlayer.seekTo(targetPosMs)
                            val hostPlaying = state?.playing == true
                            exoPlayer.playWhenReady = hostPlaying
                            viewModel.isPlaying = hostPlaying
                        }
                    )
                } else {
                    PlayerPortraitDetailsSection(
                        subject = subject,
                        playInfo = playInfo,
                        selectedStream = selectedStream,
                        viewModel = viewModel,
                        effectiveDetectors = effectiveDetectors,
                        isDownloadSelectionMode = isDownloadSelectionMode,
                        selectedDownloadQuality = selectedDownloadQuality,
                        selectedDownloadEpisodes = selectedDownloadEpisodes,
                        onSetDownloadSelectionMode = { isDownloadSelectionMode = it },
                        onSetSelectedDownloadQuality = { selectedDownloadQuality = it },
                        onShowDownloadQualitySheet = { showPlayerDownloadQualitySheet = true },
                        onSetActiveSheet = { activeSheet = it }
                    )
                }

            // Sticky Bottom Action Bar for Download All / Selected (Always visible on screen, no need to scroll to bottom!)
            if (activeSheet == null && viewModel.activeW2GRoom == null && isDownloadSelectionMode && subject.isTvShow && !viewModel.isTrailerMode) {
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF232328)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Select All toggle
                        val activeSeasonInfoBottom = subject.seasonList.find { it.season == viewModel.selectedSeason }
                        val currentResDigitsBottom = selectedDownloadQuality.filter { it.isDigit() }
                        val maxEpForQualityBottom = activeSeasonInfoBottom?.resolutionEpCounts?.get(currentResDigitsBottom) ?: activeSeasonInfoBottom?.resolutionEpCounts?.get(selectedDownloadQuality.lowercase())
                        val availableEpisodesBottom = if (maxEpForQualityBottom != null && maxEpForQualityBottom > 0) {
                            viewModel.episodesList.filter { it.episodeNumber <= maxEpForQualityBottom }
                        } else {
                            viewModel.episodesList
                        }

                        val allSelected = selectedDownloadEpisodes.size == availableEpisodesBottom.size && availableEpisodesBottom.isNotEmpty()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (allSelected) {
                                        selectedDownloadEpisodes.clear()
                                    } else {
                                        selectedDownloadEpisodes.clear()
                                        selectedDownloadEpisodes.addAll(availableEpisodesBottom)
                                    }
                                }
                                .padding(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (allSelected) CinematicRed else Color.Transparent)
                                    .then(
                                        if (!allSelected) Modifier.border(2.dp, Color(0xFF9CA3AF), CircleShape) else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (allSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "All Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Select All",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Prominent Download Button
                        Button(
                            onClick = {
                                if (selectedDownloadEpisodes.isNotEmpty()) {
                                    val listToDownload = selectedDownloadEpisodes.toList()
                                    viewModel.downloadEpisodesBatch(context, listToDownload, targetQuality = selectedDownloadQuality)
                                    isDownloadSelectionMode = false
                                    selectedDownloadEpisodes.clear()
                                } else {
                                    Toast.makeText(context, "Please select at least 1 episode", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selectedDownloadEpisodes.isNotEmpty()) CinematicRed else Color(0xFF3F3F46)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "Download",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (selectedDownloadEpisodes.isNotEmpty()) "Download (${selectedDownloadEpisodes.size})" else "Download",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

        } // Close screen-wrapping Column


        // Custom Slide-Up 2-Column Grid Bottom Sheet Overlay (Root Level)
        val openSheet = activeSheet
        if (openSheet != null && isFullscreen) {
            PlayerFullscreenSheetOverlay(
                activeSheet = openSheet,
                subject = subject,
                playInfo = playInfo,
                viewModel = viewModel,
                exoPlayer = exoPlayer,
                effectiveDetectors = effectiveDetectors,
                isCastConnected = isCastConnected,
                selectedSpeed = selectedSpeed,
                onSelectSpeed = { selectedSpeed = it },
                onSetActiveSheet = { activeSheet = it }
            )
        }
    }
    if (showPlayerDownloadQualitySheet && !viewModel.isTrailerMode) {
        val playerDownloadQualities = remember(playInfo.streamList) {
            viewModel.filterDownloadableStreams(playInfo.streamList)
        }
        val downloadTitle = if (subject.isTvShow) {
            "${subject.name} S${viewModel.selectedSeason}E${viewModel.currentEpisode?.episodeNumber}"
        } else {
            subject.name
        }
        DownloadQualityPickerSheet(
            title = "Select Download Quality",
            subtitle = downloadTitle,
            qualities = playerDownloadQualities,
            isLoading = false,
            errorMessage = "No downloadable qualities available",
            isPaidPremium = viewModel.isPaidPremium,
            durationHint = if (subject.isTvShow) viewModel.currentEpisode?.duration else subject.duration,
            onRequirePremium = {
                showPlayerDownloadQualitySheet = false
                viewModel.showSubscriptionScreen = true
            },
            onSelectQuality = { selectedItem ->
                showPlayerDownloadQualitySheet = false
                val dlUrl = selectedItem.url.takeIf {
                    it.isNotEmpty() && !it.contains("b164fbfb4347792950bdfbfb563d39d9.mp4")
                } ?: streamUrl
                val cookies = selectedItem.cookie.ifEmpty { viewModel.selectedStream?.cookie ?: "" }
                viewModel.startDownload(
                    context,
                    subject,
                    downloadTitle,
                    dlUrl,
                    cookies,
                    playInfo.subTitleList,
                    targetQuality = selectedItem.quality
                )
            },
            onDismiss = { showPlayerDownloadQualitySheet = false }
        )
    }

    if (showPreRollAd && !viewModel.isPaidPremium) {
        com.example.ui.components.PreRollAdOverlay(
            durationSeconds = 5,
            onCompleted = {
                showPreRollAd = false
                try { exoPlayer.playWhenReady = true } catch (_: Exception) {}
            },
            onGoPremium = {
                viewModel.showSubscriptionScreen = true
            }
        )
    }
}

@Composable
private fun BoxScope.PlayerVishaControlsSection(
    subject: MovieSubject,
    viewModel: MovieViewModel,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    previewPlayer: androidx.media3.exoplayer.ExoPlayer,
    streamUrl: String,
    isFullscreen: Boolean,
    isInPip: Boolean,
    isBuffering: Boolean,
    playbackErrorMessage: String? = null,
    isScreenLocked: Boolean,
    onToggleLock: () -> Unit,
    isControllerVisible: Boolean,
    onSetControllerVisible: (Boolean) -> Unit,
    isAudioOnlyMode: Boolean,
    onToggleAudioOnly: () -> Unit,
    isHardwareDecoder: Boolean,
    resizeLabel: String,
    onCycleAspectRatio: () -> Unit,
    isCastConnected: Boolean,
    onCastClick: () -> Unit,
    audioManager: android.media.AudioManager?,
    currentProgressMs: Long,
    onSetCurrentProgressMs: (Long) -> Unit,
    durationMs: Long,
    isSeeking: Boolean,
    onSetSeeking: (Boolean) -> Unit,
    seekPositionMs: Long,
    seekFraction: Float,
    onSeekPreview: (Long, Float) -> Unit,
    onSetLastSeekFinishedTime: (Long) -> Unit,
    vishaDrawerMode: VishaDrawerMode,
    onSetDrawerMode: (VishaDrawerMode) -> Unit,
    vishaRepeatMode: VishaRepeatMode,
    onSetRepeatMode: (VishaRepeatMode) -> Unit,
    vishaTimerMinutes: Int,
    vishaTimerRemainingLabel: String,
    onSetTimer: (Int, Long) -> Unit,
    showVishaCustomTimerDialog: Boolean,
    onSetShowCustomTimerDialog: (Boolean) -> Unit,
    showVishaEqualizerSheet: Boolean,
    onSetShowEqualizerSheet: (Boolean) -> Unit,
    showVishaInfoDialog: Boolean,
    onSetShowInfoDialog: (Boolean) -> Unit,
    isEqEnabled: Boolean,
    isCurrentFav: Boolean,
    vishaGesturesEnabled: Boolean,
    onToggleGestures: () -> Unit,
    musicQueueForMv: List<com.example.data.model.MusicTrack>,
    onOpenActiveSheet: (String) -> Unit
) {
    val context = LocalContext.current
    val playerCoroutineScope = rememberCoroutineScope()
    val isMusicVideo = subject.id.startsWith("mv_")
    val streamEpisodeSub = if (subject.isTvShow) {
        viewModel.currentEpisode?.let { ep ->
            "S${ep.seasonNumber} E${ep.episodeNumber}${if (ep.title.isNotBlank()) " • ${ep.title}" else ""}"
        } ?: "Season ${viewModel.selectedSeason}"
    } else if (isMusicVideo) {
        subject.description.ifBlank { "Music Video" }
    } else null

    val streamFilmstripItems = remember(
        isFullscreen,
        subject.id,
        subject.isTvShow,
        viewModel.episodesList,
        viewModel.currentEpisode,
        viewModel.detailRecommendations,
        musicQueueForMv
    ) {
        if (!isFullscreen) {
            emptyList()
        } else if (subject.isTvShow && viewModel.episodesList.isNotEmpty()) {
            viewModel.episodesList.map { ep ->
                VishaFilmstripItem(
                    id = "ep_${ep.seasonNumber}_${ep.episodeNumber}",
                    title = ep.title.ifBlank { "Episode ${ep.episodeNumber}" },
                    subtitle = "E${ep.episodeNumber}",
                    imageUrl = ep.stillPath.ifBlank { subject.backdrop ?: subject.poster },
                    isActive = ep.episodeNumber == viewModel.currentEpisode?.episodeNumber,
                    onClick = { viewModel.selectEpisode(ep) }
                )
            }
        } else if (isMusicVideo && musicQueueForMv.isNotEmpty()) {
            musicQueueForMv.map { tr ->
                VishaFilmstripItem(
                    id = "mv_${tr.id}",
                    title = tr.title,
                    subtitle = tr.artist.substringBefore(","),
                    imageUrl = tr.artworkUrl,
                    isActive = subject.id == "mv_${tr.id}",
                    onClick = {
                        playerCoroutineScope.launch {
                            val url = com.example.music.MusicPlayerController.resolvePlayableUrl(tr)
                            if (!url.isNullOrBlank()) {
                                viewModel.openMusicVideo(tr, url)
                            }
                        }
                    }
                )
            }
        } else {
            val currentItem = VishaFilmstripItem(
                id = "cur_${subject.id}",
                title = subject.name,
                subtitle = "Playing",
                imageUrl = subject.backdrop ?: subject.poster,
                isActive = true,
                onClick = {}
            )
            val recItems = viewModel.detailRecommendations
                .filter { it.id != subject.id }
                .take(16)
                .map { rec ->
                    VishaFilmstripItem(
                        id = "rec_${rec.id}",
                        title = rec.name,
                        subtitle = rec.year.orEmpty(),
                        imageUrl = rec.backdrop ?: rec.poster,
                        isActive = false,
                        onClick = { viewModel.selectSubject(rec) }
                    )
                }
            listOf(currentItem) + recItems
        }
    }

    LaunchedEffect(viewModel.isPlaying) {
        if (!viewModel.isPlaying && exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(vishaRepeatMode) {
        exoPlayer.repeatMode = when (vishaRepeatMode) {
            VishaRepeatMode.REPEAT_ONE -> androidx.media3.common.Player.REPEAT_MODE_ONE
            VishaRepeatMode.REPEAT_ALL -> androidx.media3.common.Player.REPEAT_MODE_ALL
            else -> androidx.media3.common.Player.REPEAT_MODE_OFF
        }
    }

    androidx.compose.animation.AnimatedVisibility(
        visible = isControllerVisible && !isInPip && vishaDrawerMode == VishaDrawerMode.NONE &&
            !(viewModel.isTrailerMode && com.example.util.ReleaseStateHelper.extractYouTubeVideoId(viewModel.activeTrailerUrl) != null),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        VishaPlayerHudOverlay(
            title = subject.name,
            subtitle = streamEpisodeSub,
            isFullscreen = isFullscreen,
            isPlaying = viewModel.isPlaying,
            isBuffering = playbackErrorMessage == null && (streamUrl.isEmpty() || isBuffering || viewModel.isPlaybackLoading),
            isScreenLocked = isScreenLocked,
            currentPositionMs = currentProgressMs,
            durationMs = durationMs,
            subtitlesEnabled = viewModel.selectedSubtitle != null,
            isBackgroundAudio = isAudioOnlyMode,
            playbackSpeed = exoPlayer.playbackParameters.speed,
            resizeLabel = resizeLabel,
            isSeeking = isSeeking,
            seekPositionMs = seekPositionMs,
            filmstripItems = streamFilmstripItems,
            onBack = {
                val activity = context as? android.app.Activity
                if (isFullscreen) {
                    activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    com.example.util.SystemBarsHelper.showSystemBars(activity)
                } else {
                    if (viewModel.activeW2GRoom != null) {
                        viewModel.leaveActiveW2GRoom()
                        viewModel.selectedSubject = null
                    }
                    viewModel.clearTrailerMode()
                    viewModel.playInfo = null
                    activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    com.example.util.SystemBarsHelper.showSystemBars(activity)
                }
            },
            onTogglePlayPause = {
                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                    viewModel.isGuestWatchingOnOwn = true
                }
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                    viewModel.isPlaying = false
                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                        val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                        viewModel.syncW2GPlayback("pause", posSec)
                    }
                } else {
                    exoPlayer.play()
                    viewModel.isPlaying = true
                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                        val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                        viewModel.syncW2GPlayback("play", posSec)
                    }
                }
            },
            onSeekBackward10 = {
                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                exoPlayer.seekTo(target)
                onSetCurrentProgressMs(target)
            },
            onSeekForward10 = {
                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(0L))
                exoPlayer.seekTo(target)
                onSetCurrentProgressMs(target)
            },
            onSeekPreview = onSeekPreview,
            onSeekFinished = { targetMs ->
                onSetLastSeekFinishedTime(System.currentTimeMillis())
                onSetCurrentProgressMs(targetMs)
                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                    viewModel.isGuestWatchingOnOwn = true
                }
                exoPlayer.seekTo(targetMs)
                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                    val posSec = (targetMs / 1000).toInt().coerceAtLeast(0)
                    viewModel.syncW2GPlayback("seek", posSec)
                }
            },
            onSeekingChanged = onSetSeeking,
            onToggleLock = onToggleLock,
            onVolumeClick = {
                audioManager?.adjustStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.ADJUST_SAME,
                    android.media.AudioManager.FLAG_SHOW_UI
                )
            },
            onToggleRotate = {
                val activity = context as? android.app.Activity
                if (isFullscreen) {
                    activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    com.example.util.SystemBarsHelper.showSystemBars(activity)
                } else {
                    activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    com.example.util.SystemBarsHelper.enterImmersiveFullscreen(activity)
                }
            },
            onCycleAspectRatio = onCycleAspectRatio,
            onSpeedClick = { onOpenActiveSheet("speed") },
            onToggleBackgroundAudio = onToggleAudioOnly,
            onPipClick = {
                val activity = context as? android.app.Activity
                if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    activity.enterPictureInPictureMode(
                        android.app.PictureInPictureParams.Builder().build()
                    )
                }
            },
            onOpenSubtitleDrawer = {
                onSetDrawerMode(VishaDrawerMode.SUBTITLE)
                onSetControllerVisible(false)
            },
            onOpenMoreDrawer = {
                onSetDrawerMode(VishaDrawerMode.MORE)
                onSetControllerVisible(false)
            },
            topExtraContent = {
                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G && viewModel.isGuestWatchingOnOwn) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFEF4444),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clickable {
                                viewModel.isGuestWatchingOnOwn = false
                                val state = viewModel.activeW2GRoom?.state
                                val targetPosMs = (state?.positionSeconds ?: 0) * 1000L
                                exoPlayer.seekTo(targetPosMs)
                                val hostPlaying = state?.playing == true
                                exoPlayer.playWhenReady = hostPlaying
                                viewModel.isPlaying = hostPlaying
                            }
                    ) {
                        Text(
                            text = "Sync Host",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                if (viewModel.activeW2GRoom == null) {
                    IconButton(onClick = onCastClick) {
                        Icon(
                            imageVector = com.example.ui.icons.SmoothIcons.Cast,
                            contentDescription = "Cast to TV",
                            tint = if (isCastConnected) Color(0xFF10B981) else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            seekPreviewContent = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    SeekPreviewPopup(
                        seekMs = seekPositionMs,
                        fraction = seekFraction,
                        previewPlayer = previewPlayer
                    )
                }
            },
            floatingOverlayContent = {
                val playerPrefs = remember { com.example.data.preferences.PreferencesManager(context) }
                val remainingMs = durationMs - currentProgressMs
                val isTvShow = subject.isTvShow || viewModel.episodesList.isNotEmpty()
                val currentEp = viewModel.currentEpisode
                val hasNextEp = remember(currentEp, viewModel.episodesList) {
                    if (currentEp != null) {
                        val idx = viewModel.episodesList.indexOfFirst { it.episodeNumber == currentEp.episodeNumber }
                        idx != -1 && idx < viewModel.episodesList.size - 1
                    } else false
                }
                val nextEpThresholdMs = when (playerPrefs.nextEpisodeTimingMode) {
                    "from_start" -> Long.MAX_VALUE
                    "custom" -> playerPrefs.nextEpisodeCustomMinutes.coerceIn(1, 30) * 60_000L
                    else -> 300_000L
                }
                val shouldShowNextEp = isFullscreen && isTvShow && hasNextEp && durationMs > 0 &&
                    (playerPrefs.nextEpisodeTimingMode == "from_start" || remainingMs in 1L..nextEpThresholdMs)

                if (shouldShowNextEp) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = 128.dp)
                            .clickable { viewModel.playNextEpisode() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Next Episode", color = Color(0xFF0A0C10), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(com.example.ui.icons.SmoothIcons.SkipNext, contentDescription = "Next Episode", tint = Color(0xFF0A0C10), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        )
    }

    VishaSubtitleDrawerOverlay(
        visible = vishaDrawerMode == VishaDrawerMode.SUBTITLE && !isInPip,
        isFullscreen = isFullscreen,
        currentSubtitleLabel = viewModel.selectedSubtitle?.language ?: "Off",
        onDismiss = { onSetDrawerMode(VishaDrawerMode.NONE) },
        onSelectSubtitle = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            onOpenActiveSheet("subtitle")
        },
        onDownloadSubtitles = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            Toast.makeText(context, "Fetching online subtitles...", Toast.LENGTH_SHORT).show()
            onOpenActiveSheet("subtitle")
        }
    )

    VishaMoreDrawerOverlay(
        visible = vishaDrawerMode == VishaDrawerMode.MORE && !isInPip,
        isFullscreen = isFullscreen,
        sleepTimerLabel = vishaTimerRemainingLabel,
        activeTimerMinutes = vishaTimerMinutes,
        repeatMode = vishaRepeatMode,
        isEqualizerEnabled = isEqEnabled,
        isFavourite = isCurrentFav,
        gesturesEnabled = vishaGesturesEnabled,
        canDelete = false,
        onDismiss = { onSetDrawerMode(VishaDrawerMode.NONE) },
        onSelectTimer = { mins ->
            onSetTimer(mins, if (mins > 0) System.currentTimeMillis() + mins * 60_000L else 0L)
            Toast.makeText(
                context,
                if (mins > 0) "Sleep timer set for $mins min" else "Sleep timer turned off",
                Toast.LENGTH_SHORT
            ).show()
        },
        onSelectCustomTimer = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            onSetShowCustomTimerDialog(true)
        },
        onSelectRepeatMode = { mode ->
            onSetRepeatMode(mode)
            Toast.makeText(context, mode.label, Toast.LENGTH_SHORT).show()
        },
        onAudioTrack = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            onOpenActiveSheet("language")
        },
        onEqualiser = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            onSetShowEqualizerSheet(true)
        },
        onToggleFavourite = { viewModel.toggleFavorite(subject) },
        onShare = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, "Watching ${subject.name} on DMXplay!")
            }
            try { context.startActivity(android.content.Intent.createChooser(shareIntent, "Share via")) } catch (_: Exception) {}
        },
        onInfo = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            onSetShowInfoDialog(true)
        },
        onToggleGesture = {
            onToggleGestures()
            Toast.makeText(
                context,
                if (!vishaGesturesEnabled) "Swipe gestures enabled" else "Swipe gestures disabled",
                Toast.LENGTH_SHORT
            ).show()
        },
        onFeedback = {
            onSetDrawerMode(VishaDrawerMode.NONE)
            Toast.makeText(context, "Thanks! Playback feedback logged for ${subject.name}.", Toast.LENGTH_SHORT).show()
        },
        onDelete = {}
    )

    if (showVishaCustomTimerDialog) {
        VishaCustomTimerDialog(
            onDismiss = { onSetShowCustomTimerDialog(false) },
            onConfirmMinutes = { mins ->
                onSetTimer(-1, System.currentTimeMillis() + mins * 60_000L)
                onSetShowCustomTimerDialog(false)
                Toast.makeText(context, "Sleep timer set for $mins min", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showVishaEqualizerSheet) {
        EqualizerBottomSheet(onDismiss = { onSetShowEqualizerSheet(false) })
    }

    if (showVishaInfoDialog) {
        VishaMediaInfoDialog(
            title = subject.name,
            details = listOf(
                "Type" to (if (subject.isTvShow) "Series" else if (isMusicVideo) "Music Video" else "Movie"),
                "Quality" to (viewModel.selectedStream?.quality?.ifBlank { "Auto" } ?: "Auto"),
                "Subtitle" to (viewModel.selectedSubtitle?.language ?: "Off"),
                "Audio" to (viewModel.selectedResource?.name?.ifBlank { "Default" } ?: "Default"),
                "Decoder" to (if (isHardwareDecoder) "Hardware (HW)" else "Software (SW)"),
                "Duration" to formatVishaTime(durationMs)
            ),
            onDismiss = { onSetShowInfoDialog(false) }
        )
    }
}

@Composable
private fun PlayerFullscreenSheetOverlay(
    activeSheet: String,
    subject: MovieSubject,
    playInfo: com.example.data.model.PlayInfo,
    viewModel: MovieViewModel,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    effectiveDetectors: List<com.example.data.model.ResourceDetector>,
    isCastConnected: Boolean,
    selectedSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onSetActiveSheet: (String?) -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable { onSetActiveSheet(null) }
    ) {
        if (activeSheet == "episodes") {
            Card(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(360.dp)
                    .clickable(enabled = false) {},
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
                shape = RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Episodes",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "${viewModel.episodesList.size}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        IconButton(onClick = { onSetActiveSheet(null) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }

                    if (viewModel.seasonsList.size > 1) {
                        LazyRow(
                            modifier = Modifier.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(viewModel.seasonsList) { seasonNum ->
                                val isSel = viewModel.selectedSeason == seasonNum
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (isSel) CinematicRed else Color(0xFF222228),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { viewModel.loadEpisodesForSeason(seasonNum) }
                                ) {
                                    Text(
                                        text = "Season $seasonNum",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    val epListState = androidx.compose.foundation.lazy.rememberLazyListState()
                    LaunchedEffect(viewModel.selectedSeason) {
                        epListState.scrollToItem(0)
                    }
                    LazyColumn(
                        state = epListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(viewModel.episodesList) { ep ->
                            val isCurrent = viewModel.currentEpisode?.let { cur ->
                                cur.episodeNumber == ep.episodeNumber && cur.seasonNumber == ep.seasonNumber
                            } == true
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isCurrent) Color(0xFF222228) else Color(0xFF19191D),
                                border = if (isCurrent) BorderStroke(1.5.dp, CinematicRed) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        viewModel.selectEpisode(ep)
                                        onSetActiveSheet(null)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 76.dp, height = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF26262E)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val thumbModel = ep.stillPath.ifEmpty { subject.poster }
                                        if (thumbModel.isNotEmpty()) {
                                            AsyncImage(
                                                model = thumbModel,
                                                contentDescription = ep.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        if (isCurrent) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.45f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = com.example.ui.icons.SmoothIcons.Play,
                                                    contentDescription = "Playing",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Episode ${ep.episodeNumber}",
                                            color = if (isCurrent) CinematicRed else AccentAmber,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        val titleText = if (ep.title.isNotBlank()) ep.title else "Episode ${ep.episodeNumber}"
                                        Text(
                                            text = titleText,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isCurrent) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = com.example.ui.icons.SmoothIcons.Play,
                                            contentDescription = "Playing",
                                            tint = CyanAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .fillMaxWidth(0.6f)
                    .fillMaxHeight(0.85f)
                    .clickable(enabled = false) {},
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E20)),
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (activeSheet) {
                                "player_settings" -> "Playback Settings"
                                "language" -> "Select language"
                                "season" -> "${viewModel.seasonsList.size} seasons"
                                "subtitle" -> "Select subtitle"
                                "quality" -> "Select quality"
                                "speed" -> "Playback speed"
                                else -> ""
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE2E8F0)
                        )
                        IconButton(onClick = { onSetActiveSheet(null) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                        }
                    }

                    if (activeSheet == "player_settings") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            var castButton2 by remember { mutableStateOf<androidx.mediarouter.app.MediaRouteButton?>(null) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { castButton2?.performClick() }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Tv, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text("Cast to TV", color = Color.White, fontSize = 14.sp)
                                    AndroidView(
                                        factory = { ctx ->
                                            val themeCtx = android.view.ContextThemeWrapper(ctx, androidx.appcompat.R.style.Theme_AppCompat)
                                            androidx.mediarouter.app.MediaRouteButton(themeCtx).apply {
                                                com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(themeCtx, this)
                                                castButton2 = this
                                                alpha = 0f
                                            }
                                        },
                                        modifier = Modifier.size(1.dp)
                                    )
                                }
                                Text(
                                    text = if (isCastConnected) "Connected (Playing on TV)" else "Not connected",
                                    color = if (isCastConnected) Color(0xFF10B981) else CinematicRed,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            val currentDub = viewModel.selectedResource?.name ?: if (viewModel.isAniFam) "Sub" else "Original"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetActiveSheet("language") }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(com.example.ui.icons.SmoothIcons.VolumeOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text("Audio Dub Language", color = Color.White, fontSize = 14.sp)
                                }
                                Text(currentDub, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }

                            val currentSub = viewModel.selectedSubtitle?.language ?: "Off"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetActiveSheet("subtitle") }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(com.example.ui.icons.SmoothIcons.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text("Subtitles", color = Color.White, fontSize = 14.sp)
                                }
                                Text(currentSub, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetActiveSheet("speed") }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(com.example.ui.icons.SmoothIcons.SpeedPlay, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text("Playback Speed", color = Color.White, fontSize = 14.sp)
                                }
                                Text("${selectedSpeed}x", color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }

                            val currentQuality = viewModel.selectedStream?.quality ?: "Auto"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetActiveSheet("quality") }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(com.example.ui.icons.SmoothIcons.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text("Video Quality", color = Color.White, fontSize = 14.sp)
                                }
                                Text(currentQuality, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }

                            if (subject.isTvShow) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSetActiveSheet("episodes") }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.MenuBook, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Text("Episodes List", color = Color.White, fontSize = 14.sp)
                                    }
                                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    } else {
                        val itemsList = when (activeSheet) {
                            "language" -> effectiveDetectors.ifEmpty { subject.resourceDetectors }
                            "season" -> viewModel.seasonsList
                            "subtitle" -> listOf("None") + playInfo.subTitleList.map { it.language }
                            "quality" -> playInfo.streamList
                            "speed" -> listOf("0.5x", "0.75x", "1.0x (Normal)", "1.25x", "1.5x", "2.0x")
                            else -> emptyList()
                        }
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                        ) {
                            val chunked = itemsList.chunked(2)
                            items(chunked.size) { index ->
                                val rowItems = chunked[index]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        val isSelected = when (activeSheet) {
                                            "language" -> viewModel.selectedResource == item
                                            "season" -> viewModel.selectedSeason == item
                                            "subtitle" -> if (item == "None") viewModel.selectedSubtitle == null else viewModel.selectedSubtitle?.language == item
                                            "quality" -> viewModel.selectedStream?.quality == (item as com.example.data.model.StreamItem).quality
                                            "speed" -> {
                                                val currentSpeed = exoPlayer.playbackParameters.speed
                                                val itemSpeed = when (item as String) {
                                                    "0.5x" -> 0.5f
                                                    "0.75x" -> 0.75f
                                                    "1.0x (Normal)" -> 1.0f
                                                    "1.25x" -> 1.25f
                                                    "1.5x" -> 1.5f
                                                    "2.0x" -> 2.0f
                                                    else -> 1.0f
                                                }
                                                Math.abs(currentSpeed - itemSpeed) < 0.05f
                                            }
                                            else -> false
                                        }
                                        Button(
                                            onClick = {
                                                when (activeSheet) {
                                                    "language" -> viewModel.selectLanguageResource(item as com.example.data.model.ResourceDetector)
                                                    "season" -> viewModel.loadEpisodesForSeason(item as Int)
                                                    "subtitle" -> {
                                                        if (item == "None") {
                                                            viewModel.selectedSubtitle = null
                                                        } else {
                                                            val found = playInfo.subTitleList.find { it.language == item }
                                                            if (found != null) viewModel.selectedSubtitle = found
                                                        }
                                                    }
                                                    "quality" -> {
                                                        val streamItem = item as com.example.data.model.StreamItem
                                                        val qLower = streamItem.quality.lowercase()
                                                        val qHeight = when {
                                                            qLower.contains("4k") || qLower.contains("2160") -> 2160
                                                            qLower.contains("1440") -> 1440
                                                            qLower.contains("1080") -> 1080
                                                            qLower.contains("720") -> 720
                                                            qLower.contains("480") -> 480
                                                            qLower.contains("460") -> 460
                                                            qLower.contains("360") -> 360
                                                            else -> qLower.filter { it.isDigit() }.toIntOrNull() ?: 0
                                                        }
                                                        if (!viewModel.isPaidPremium && qHeight > 460) {
                                                            Toast.makeText(context, "Upgrade to DMXplay Premium for ${streamItem.quality} streaming", Toast.LENGTH_SHORT).show()
                                                            viewModel.showSubscriptionScreen = true
                                                        } else {
                                                            val prevPos = exoPlayer.currentPosition
                                                            if (prevPos > 0) {
                                                                viewModel.playbackProgressMs = prevPos
                                                            }
                                                            viewModel.selectedStream = streamItem
                                                            viewModel.setDefaultStreamQualityPref(streamItem.quality)
                                                            Toast.makeText(context, "Quality: ${streamItem.quality}", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                    "speed" -> {
                                                        val speedVal = when (item as String) {
                                                            "0.5x" -> 0.5f
                                                            "0.75x" -> 0.75f
                                                            "1.0x (Normal)" -> 1.0f
                                                            "1.25x" -> 1.25f
                                                            "1.5x" -> 1.5f
                                                            "2.0x" -> 2.0f
                                                            else -> 1.0f
                                                        }
                                                        onSelectSpeed(speedVal)
                                                    }
                                                }
                                                onSetActiveSheet(null)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isSelected) Color.White else Color(0xFF2D2D30)
                                            ),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Text(
                                                text = when (activeSheet) {
                                                    "language" -> (item as com.example.data.model.ResourceDetector).name
                                                    "season" -> "Season ${(item as Int).toString().padStart(2, '0')}"
                                                    "subtitle" -> item as String
                                                    "quality" -> (item as com.example.data.model.StreamItem).quality
                                                    "speed" -> item as String
                                                    else -> ""
                                                },
                                                color = if (isSelected) Color(0xFF0A0C10) else Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    if (rowItems.size < 2) {
                                        Spacer(modifier = Modifier.weight((2 - rowItems.size).toFloat()))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun mapLanguageCodeToName(raw: String): String {
    val clean = raw.trim().lowercase()
    val code = clean.substringBefore("-").substringBefore("_").trim()
    return when (code) {
        "en", "eng", "english" -> "English"
        "bn", "ben", "bangla", "bengali" -> "বাংলা"
        "ar", "ara", "arabic" -> "العَرَبِيةُ"
        "ur", "urd", "urdu" -> "اُردُو"
        "hi", "hin", "hindi" -> "हिन्दी"
        "pa", "pan", "punjabi" -> "ਪੰਜਾਬੀ"
        "ta", "tam", "tamil" -> "தமிழ்"
        "te", "tel", "telugu" -> "తెలుగు"
        "kn", "kan", "kannada" -> "ಕನ್ನಡ"
        "ml", "mal", "malayalam" -> "മലയാളം"
        "gu", "guj", "gujarati" -> "ગુજરાતી"
        "fil", "tl", "tgl", "tagalog", "filipino" -> "Filipino"
        "fr", "fra", "fre", "french" -> "Français"
        "id", "ind", "indonesian" -> "Indonesian"
        "ms", "may", "msa", "malay" -> "Malay"
        "pt", "por", "portuguese" -> "Português"
        "ru", "rus", "russian" -> "Русский"
        "th", "tha", "thai" -> "ภาษาไทย"
        "vi", "vie", "vietnamese" -> "tiếng Việt"
        "zh", "zho", "chi", "chinese" -> "中文"
        "ja", "jpn", "japanese" -> "日本語"
        "ko", "kor", "korean" -> "한국어"
        "es", "spa", "spanish" -> "Español"
        "de", "deu", "ger", "german" -> "Deutsch"
        "it", "ita", "italian" -> "Italiano"
        "tr", "tur", "turkish" -> "Türkçe"
        "el", "ell", "greek" -> "Ελληνικά"
        "he", "heb", "hebrew" -> "עברית"
        "pl", "pol", "polish" -> "Polski"
        "nl", "nld", "dut", "dutch" -> "Nederlands"
        "in" -> "Indonesian"
        else -> raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}

fun detectSubtitleLanguage(
    file: java.io.File,
    fallbackIndex: Int,
    playInfoList: List<com.example.data.model.SubtitleItem>? = null
): String {
    try {
        if (!playInfoList.isNullOrEmpty()) {
            val name = file.nameWithoutExtension
            val numMatch = Regex("(?i)sub_?(\\d+)").find(name)
            if (numMatch != null) {
                val idx = numMatch.groupValues[1].toIntOrNull()
                if (idx != null && idx < playInfoList.size) {
                    val lang = playInfoList[idx].language.trim()
                    if (lang.isNotBlank()) return lang
                }
            }
        }

        if (!file.exists() || file.length() == 0L) return "Subtitle ${fallbackIndex + 1}"

        val maxBytes = 24576
        val buffer = ByteArray(maxBytes.coerceAtMost(file.length().toInt()))
        file.inputStream().use { it.read(buffer) }
        val text = String(buffer, Charsets.UTF_8)

        val headerMatch = Regex("(?i)(?:Language|lang):\\s*([a-zA-Z\\-_]+)").find(text)
        if (headerMatch != null) {
            val code = headerMatch.groupValues[1].lowercase().trim()
            val mapped = mapLanguageCodeToName(code)
            if (mapped.isNotBlank() && !mapped.equals(code, ignoreCase = true)) return mapped
        }

        var arabicCount = 0
        var bengaliCount = 0
        var punjabiCount = 0
        var devanagariCount = 0
        var tamilCount = 0
        var teluguCount = 0
        var kannadaCount = 0
        var malayalamCount = 0
        var thaiCount = 0
        var cyrillicCount = 0
        var hangulCount = 0
        var kanaCount = 0
        var cjkCount = 0
        var greekCount = 0
        var hebrewCount = 0

        for (ch in text) {
            when (ch.code) {
                in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> arabicCount++
                in 0x0980..0x09FF -> bengaliCount++
                in 0x0A00..0x0A7F -> punjabiCount++
                in 0x0900..0x097F -> devanagariCount++
                in 0x0B80..0x0BFF -> tamilCount++
                in 0x0C00..0x0C7F -> teluguCount++
                in 0x0C80..0x0CFF -> kannadaCount++
                in 0x0D00..0x0D7F -> malayalamCount++
                in 0x0E00..0x0E7F -> thaiCount++
                in 0x0400..0x04FF -> cyrillicCount++
                in 0xAC00..0xD7AF -> hangulCount++
                in 0x3040..0x30FF -> kanaCount++
                in 0x4E00..0x9FFF -> cjkCount++
                in 0x0370..0x03FF -> greekCount++
                in 0x0590..0x05FF -> hebrewCount++
            }
        }

        if (bengaliCount > 10) return "বাংলা"
        if (punjabiCount > 10) return "ਪੰਜਾਬੀ"
        if (devanagariCount > 10) return "हिन्दी"
        if (tamilCount > 10) return "தமிழ்"
        if (teluguCount > 10) return "తెలుగు"
        if (kannadaCount > 10) return "ಕನ್ನಡ"
        if (malayalamCount > 10) return "മലയാളം"
        if (arabicCount > 10) {
            val lower = text.lowercase()
            return if (lower.contains("کو") || lower.contains("کے") || lower.contains("میں") || lower.contains("ہے")) "اُردُو" else "العَرَبِيةُ"
        }
        if (thaiCount > 10) return "ภาษาไทย"
        if (cyrillicCount > 10) return "Русский"
        if (hangulCount > 10) return "한국어"
        if (kanaCount > 10) return "日本語"
        if (cjkCount > 10) return "中文"
        if (greekCount > 10) return "Ελληνικά"
        if (hebrewCount > 10) return "עברית"

        val lower = text.lowercase()
        if (Regex("[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ]").containsMatchIn(lower)) {
            return "tiếng Việt"
        }
        if (lower.contains("¿") || lower.contains("¡") || (lower.contains(" el ") && lower.contains(" que ") && lower.contains(" por "))) {
            return "Español"
        }
        if (lower.contains("ç") || (lower.contains(" vous ") && lower.contains(" dans ") && lower.contains(" pour "))) {
            return "Français"
        }
        if (lower.contains("ß") || (lower.contains(" nicht ") && lower.contains(" und ") && lower.contains(" ich "))) {
            return "Deutsch"
        }
        if (lower.contains("ã") || lower.contains("õ") || (lower.contains(" você ") && lower.contains(" não "))) {
            return "Português"
        }
        if (lower.contains(" yang ") && (lower.contains(" tidak ") || lower.contains(" dengan ") || lower.contains(" mereka "))) {
            return "Indonesian"
        }
        if (lower.contains(" ang ") && (lower.contains(" mga ") || lower.contains(" hindi ") || lower.contains(" para sa "))) {
            return "Filipino"
        }
        if (lower.contains(" the ") || lower.contains(" you ") || lower.contains(" to ") || lower.contains(" that ") || lower.contains(" is ") || lower.contains(" it ")) {
            return "English"
        }
    } catch (_: Exception) {}
    return "Subtitle ${fallbackIndex + 1}"
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OfflinePlayerScreen(
    fileToPlay: java.io.File,
    viewModel: com.example.ui.viewmodel.MovieViewModel? = null,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var activeFileToPlay by remember(fileToPlay) { mutableStateOf(fileToPlay) }

    val nextOfflineEpisodeFile = remember(activeFileToPlay) {
        val parent = activeFileToPlay.parentFile
        val videoFiles = parent?.listFiles { f ->
            f.isFile && (f.extension.equals("mp4", ignoreCase = true) || f.extension.equals("mkv", ignoreCase = true))
        }?.sortedBy { it.name } ?: emptyList()
        val currentIndex = videoFiles.indexOfFirst { it.absolutePath == activeFileToPlay.absolutePath }
        if (currentIndex != -1 && currentIndex < videoFiles.size - 1) {
            videoFiles[currentIndex + 1]
        } else null
    }

    val epMatch = Regex("_S(\\d+)E(\\d+)").find(activeFileToPlay.nameWithoutExtension)
    val displayTitle = if (epMatch != null) {
        val showPrefix = activeFileToPlay.nameWithoutExtension.substringBefore("_S").replace("_", " ")
        "$showPrefix - S${epMatch.groupValues[1]} E${epMatch.groupValues[2]}"
    } else {
        activeFileToPlay.nameWithoutExtension.replace("_", " ")
    }

    // Discover local subtitle files in this episode's folder
    val localSubtitles = remember(activeFileToPlay) {
        val parent = activeFileToPlay.parentFile
        val found = mutableListOf<Pair<java.io.File, String>>()
        val searchDirs = listOfNotNull(parent, parent?.parentFile).distinct()

        // 1. Try reading subtitles.json from episode or show folder
        for (dir in searchDirs) {
            val jsonFile = java.io.File(dir, "subtitles.json")
            if (jsonFile.exists() && jsonFile.length() > 0) {
                try {
                    val content = jsonFile.readText()
                    val arr = org.json.JSONArray(content)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val lang = obj.optString("language", "")
                        val fileName = obj.optString("fileName", "")
                        if (lang.isNotBlank() && fileName.isNotBlank()) {
                            val candidate = java.io.File(dir, fileName)
                            val altCandidate = if (parent != null && parent != dir) java.io.File(parent, fileName) else null
                            val resolvedFile = when {
                                candidate.exists() && candidate.length() > 0 -> candidate
                                altCandidate != null && altCandidate.exists() && altCandidate.length() > 0 -> altCandidate
                                else -> null
                            }
                            if (resolvedFile != null) {
                                found.add(Pair(resolvedFile, lang))
                            }
                        }
                    }
                    if (found.isNotEmpty()) break
                } catch (_: Exception) {}
            }
        }

        // 2. If no subtitles found via subtitles.json, scan subtitle files on disk
        if (found.isEmpty() && parent != null) {
            val files = parent.listFiles { f ->
                f.isFile && (f.extension.equals("vtt", ignoreCase = true) || f.extension.equals("srt", ignoreCase = true))
            }?.sortedBy { it.name } ?: emptyList()

            for ((index, f) in files.withIndex()) {
                val name = f.nameWithoutExtension
                val isLegacyNumeric = name.matches(Regex("(?i)^sub_\\d+$")) || name.matches(Regex("^\\d+$"))

                val display = if (isLegacyNumeric) {
                    detectSubtitleLanguage(f, index, viewModel?.playInfo?.subTitleList)
                } else {
                    val rawLang = if (name.contains("__")) {
                        name.substringAfterLast("__")
                    } else if (name.contains("_") && !name.startsWith("sub_")) {
                        name.substringAfterLast("_")
                    } else {
                        name
                    }
                    mapLanguageCodeToName(rawLang)
                }
                found.add(Pair(f, display))
            }

            // Persist detected subtitles into subtitles.json so future loads are instant
            if (found.isNotEmpty()) {
                try {
                    val arr = org.json.JSONArray()
                    for ((file, lang) in found) {
                        val item = org.json.JSONObject()
                        item.put("language", lang)
                        item.put("fileName", file.name)
                        arr.put(item)
                    }
                    val jsonFile = java.io.File(parent, "subtitles.json")
                    jsonFile.writeText(arr.toString())
                } catch (_: Throwable) {}
            }
        }

        // Make display names unique if duplicates occur, retaining clean names
        val uniqueFound = mutableListOf<Pair<java.io.File, String>>()
        val countMap = mutableMapOf<String, Int>()
        for ((file, lang) in found) {
            val count = countMap.getOrDefault(lang, 0) + 1
            countMap[lang] = count
            val finalName = if (count > 1) "$lang ($count)" else lang
            uniqueFound.add(Pair(file, finalName))
        }
        uniqueFound
    }

    var selectedOfflineSub by remember(activeFileToPlay, localSubtitles) {
        mutableStateOf(
            localSubtitles.find { it.second.contains("eng", ignoreCase = true) } ?: localSubtitles.firstOrNull()
        )
    }
    val latestSelectedOfflineSub by androidx.compose.runtime.rememberUpdatedState(selectedOfflineSub)
    var selectedOfflineSpeed by remember { mutableStateOf(1.0f) }
    var activeOfflineSheet by remember { mutableStateOf<String?>(null) } // "player_settings", "subtitle", "speed"

    // Unified Visha states for Offline Player matching streaming PlayerScreen
    var offlineDrawerMode by remember { mutableStateOf(VishaDrawerMode.NONE) }
    var offlineRepeatMode by remember { mutableStateOf(VishaRepeatMode.REPEAT_ALL) }
    var offlineTimerMinutes by remember { mutableIntStateOf(0) }
    var offlineTimerEndMs by remember { mutableLongStateOf(0L) }
    var offlineTimerRemainingLabel by remember { mutableStateOf("") }
    var showOfflineCustomTimerDialog by remember { mutableStateOf(false) }
    var showOfflineEqualizerSheet by remember { mutableStateOf(false) }
    var showOfflineInfoDialog by remember { mutableStateOf(false) }
    var showOfflineDeleteDialog by remember { mutableStateOf(false) }
    var offlineGesturesEnabled by remember { mutableStateOf(true) }
    var isOfflineAudioOnly by remember { mutableStateOf(false) }
    var isOfflineFavourite by remember { mutableStateOf(false) }
    val isOfflineEqEnabled by AudioEqualizerManager.enabled.collectAsState()

    var isOfflineControllerVisible by remember { mutableStateOf(true) }
    var isOfflinePlaying by remember { mutableStateOf(true) }
    var currentOfflineProgressMs by remember { mutableStateOf(0L) }
    var offlineDurationMs by remember { mutableStateOf(0L) }
    var isOfflineBuffering by remember { mutableStateOf(false) }
    var isOfflineSeeking by remember { mutableStateOf(false) }
    var offlineSeekPositionMs by remember { mutableStateOf(0L) }
    var offlineSeekFraction by remember { mutableStateOf(0f) }
    var lastOfflineSeekFinishedTime by remember { mutableStateOf(0L) }

    val offlinePosterFile = remember(activeFileToPlay) {
        val candidateDirs = listOfNotNull(activeFileToPlay.parentFile, activeFileToPlay.parentFile?.parentFile)
        for (d in candidateDirs) {
            val p = java.io.File(d, "poster.jpg")
            if (p.exists() && p.length() > 0) return@remember p
        }
        null
    }

    // Double-Tap Gesture Indicator States
    var offlineDoubleTapSide by remember { mutableStateOf<String?>(null) }
    var offlineDoubleTapText by remember { mutableStateOf<String?>(null) }
    var offlineGestureTrigger by remember { mutableStateOf(0L) }
    var isOfflineLongPressFastForwarding by remember { mutableStateOf(false) }
    var offlineSpeedBeforeLongPress by remember { mutableStateOf(1.0f) }
    var isOfflineScreenLocked by remember { mutableStateOf(false) }
    var isOfflineNightMode by remember { mutableStateOf(false) }
    var isOfflineHardwareDecoder by remember { mutableStateOf(true) }
    var offlineResizeMode by remember { mutableStateOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var offlinePlayerViewRef by remember { mutableStateOf<androidx.media3.ui.PlayerView?>(null) }

    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
    }
    var loudnessEnhancer by remember { mutableStateOf<android.media.audiofx.LoudnessEnhancer?>(null) }

    var gestureIndicatorType by remember { mutableStateOf<String?>(null) }
    var gestureIndicatorValue by remember { mutableStateOf(0) }
    var gestureIndicatorDismissTrigger by remember { mutableStateOf(0L) }
    var gestureDragInitialVolume by remember { mutableStateOf(0) }
    var gestureDragInitialBrightness by remember { mutableStateOf(0.5f) }

    LaunchedEffect(gestureIndicatorDismissTrigger) {
        if (gestureIndicatorDismissTrigger > 0L) {
            delay(1000)
            gestureIndicatorType = null
        }
    }

    val offlineConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    var manualOfflineFullscreen by remember { mutableStateOf<Boolean?>(null) }
    val isOfflineFullscreen = manualOfflineFullscreen
        ?: (offlineConfiguration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
    val offlineActivity = context as? android.app.Activity
    val isOfflineInPip = offlineActivity?.isInPictureInPictureMode ?: false

    val siblingOfflineFiles = remember(activeFileToPlay) {
        val parent = activeFileToPlay.parentFile
        parent?.listFiles { f ->
            f.isFile && (f.extension.equals("mp4", true) || f.extension.equals("mkv", true) || f.extension.equals("webm", true))
        }?.sortedBy { it.name } ?: listOf(activeFileToPlay)
    }

    fun toggleOfflineFullscreen() {
        val next = !isOfflineFullscreen
        manualOfflineFullscreen = next
        offlineActivity?.requestedOrientation = if (next) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    BackHandler {
        if (offlineDrawerMode != VishaDrawerMode.NONE) {
            offlineDrawerMode = VishaDrawerMode.NONE
        } else if (activeOfflineSheet != null) {
            activeOfflineSheet = null
        } else if (isOfflineFullscreen) {
            manualOfflineFullscreen = false
            offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.example.util.SystemBarsHelper.showSystemBars(offlineActivity)
            onDismiss()
        }
    }

    val offlinePrefs = remember(context) { context.getSharedPreferences("offline_playback_prefs", android.content.Context.MODE_PRIVATE) }
    val progressKey = remember(activeFileToPlay) { "resume_pos_${activeFileToPlay.absolutePath}" }
    val savedPositionMs = remember(activeFileToPlay) { offlinePrefs.getLong(progressKey, 0L) }
    var hasRestoredSavedPosition by remember(activeFileToPlay) { mutableStateOf(false) }

    val exoPlayer = remember(activeFileToPlay) {
        val mediaItemBuilder = androidx.media3.common.MediaItem.Builder()
            .setUri(android.net.Uri.fromFile(activeFileToPlay))

        if (localSubtitles.isNotEmpty()) {
            val defaultSub = localSubtitles.find { it.second.contains("eng", ignoreCase = true) } ?: localSubtitles.firstOrNull()
            val subConfigs = localSubtitles.map { (subFile, display) ->
                val isVttContent = try {
                    subFile.bufferedReader().use { reader ->
                        val firstLine = reader.readLine()?.trimStart('\uFEFF', ' ', '\t') ?: ""
                        firstLine.startsWith("WEBVTT", ignoreCase = true)
                    }
                } catch (_: Exception) { false }
                val mimeType = if (subFile.extension.equals("vtt", ignoreCase = true) || isVttContent) {
                    androidx.media3.common.MimeTypes.TEXT_VTT
                } else {
                    androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
                }
                androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(subFile))
                    .setMimeType(mimeType)
                    .setLanguage(display)
                    .setLabel(display)
                    .setSelectionFlags(if (subFile == defaultSub?.first) androidx.media3.common.C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            mediaItemBuilder.setSubtitleConfigurations(subConfigs)
        }

        androidx.media3.exoplayer.ExoPlayer.Builder(context).build().apply {
            setMediaItem(mediaItemBuilder.build())
            prepare()
            if (savedPositionMs > 5000L) {
                seekTo(savedPositionMs)
            }
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        try {
            val audioSessionId = exoPlayer.audioSessionId
            if (audioSessionId != androidx.media3.common.C.AUDIO_SESSION_ID_UNSET) {
                val enhancer = android.media.audiofx.LoudnessEnhancer(audioSessionId)
                enhancer.enabled = true
                loudnessEnhancer = enhancer
                AudioEqualizerManager.attachToSession(context, audioSessionId)
            }
        } catch (_: Exception) {}
        onDispose {
            try {
                loudnessEnhancer?.release()
            } catch (_: Exception) {}
            loudnessEnhancer = null
        }
    }

    fun applyOfflineSubtitleSelection(
        player: androidx.media3.exoplayer.ExoPlayer,
        target: Pair<java.io.File, String>?
    ) {
        if (target == null) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                .build()
            return
        }
        val paramsBuilder = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
            .setPreferredTextLanguage(target.second)

        val textTracks = player.currentTracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }
        var matched = false
        for (group in textTracks) {
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                if (format.label.equals(target.second, ignoreCase = true) ||
                    format.language.equals(target.second, ignoreCase = true) ||
                    format.id.equals(target.second, ignoreCase = true)
                ) {
                    paramsBuilder.setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, i))
                    matched = true
                    break
                }
            }
            if (matched) break
        }
        if (!matched && textTracks.isNotEmpty()) {
            val targetIdx = localSubtitles.indexOfFirst { it.first.absolutePath == target.first.absolutePath }
            if (targetIdx in textTracks.indices) {
                paramsBuilder.setOverrideForType(androidx.media3.common.TrackSelectionOverride(textTracks[targetIdx].mediaTrackGroup, 0))
            }
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }

    // Default subtitles: automatically enable English or first available subtitle if present
    LaunchedEffect(exoPlayer, localSubtitles) {
        applyOfflineSubtitleSelection(exoPlayer, selectedOfflineSub)
    }

    DisposableEffect(fileToPlay) {
        offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isOfflineBuffering = (state == androidx.media3.common.Player.STATE_BUFFERING)
                if (state == androidx.media3.common.Player.STATE_READY) {
                    val dur = exoPlayer.duration
                    if (dur > 0) offlineDurationMs = dur
                }
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                val dur = exoPlayer.duration
                if (dur > 0) offlineDurationMs = dur
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                applyOfflineSubtitleSelection(exoPlayer, latestSelectedOfflineSub)
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                isOfflinePlaying = playWhenReady
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            try {
                val lastPos = exoPlayer.currentPosition
                val totalDur = exoPlayer.duration
                if (totalDur > 0 && lastPos > 5000L && lastPos < (totalDur - 10000L)) {
                    offlinePrefs.edit().putLong(progressKey, lastPos).apply()
                } else if (totalDur > 0 && lastPos >= (totalDur - 10000L)) {
                    // Cleared if completed/nearly finished
                    offlinePrefs.edit().remove(progressKey).apply()
                }
            } catch (_: Exception) {}
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.example.util.SystemBarsHelper.showSystemBars(offlineActivity)
        }
    }

    // Follow device system auto-rotate setting during offline playback
    LaunchedEffect(Unit) {
        if (offlineActivity != null) {
            offlineActivity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Progress ticker & auto-save playback position
    LaunchedEffect(isOfflinePlaying) {
        if (isOfflinePlaying) {
            var tickerCounter = 0
            while (true) {
                if (!isOfflineSeeking && System.currentTimeMillis() - lastOfflineSeekFinishedTime > 1200L) {
                    val pos = exoPlayer.currentPosition
                    val dur = exoPlayer.duration
                    if (dur > 0) {
                        currentOfflineProgressMs = pos
                        offlineDurationMs = dur
                        // Save progress every 5 seconds
                        tickerCounter++
                        if (tickerCounter % 5 == 0 && pos > 5000L && pos < (dur - 10000L)) {
                            offlinePrefs.edit().putLong(progressKey, pos).apply()
                        }
                    }
                }
                delay(1000)
            }
        }
    }

    // Auto-hide controller
    LaunchedEffect(isOfflineControllerVisible, isOfflinePlaying, isOfflineSeeking) {
        if (isOfflineControllerVisible && isOfflinePlaying && !isOfflineSeeking) {
            delay(4000)
            isOfflineControllerVisible = false
        }
    }

    // Reset gesture animation
    LaunchedEffect(offlineGestureTrigger) {
        if (offlineGestureTrigger > 0L) {
            delay(750)
            offlineDoubleTapSide = null
            offlineDoubleTapText = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianDark)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = if (isOfflineFullscreen || isOfflineInPip) {
                    Modifier.fillMaxSize().background(Color.Black)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .statusBarsPadding()
                        .aspectRatio(16f / 9f)
                }
            ) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        val view = android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.texture_player_view, null) as androidx.media3.ui.PlayerView
                offlinePlayerViewRef = view
                view.keepScreenOn = true
                view.isHapticFeedbackEnabled = false
                view.isSoundEffectsEnabled = false
                view.useController = false
                view.resizeMode = offlineResizeMode
                view.apply {
                    subtitleView?.setViewType(androidx.media3.ui.SubtitleView.VIEW_TYPE_CANVAS)
                    val cleanStyle = androidx.media3.ui.CaptionStyleCompat(
                        android.graphics.Color.WHITE,
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        null
                    )
                    subtitleView?.setStyle(cleanStyle)
                    player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isOfflineNightMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
            )
        }

        // Universal Gestures Layer (Vertical Drag: Left=Brightness, Right=Volume (up to 200%), Tap=Toggle UI, Double tap Left=-5s, Center=Pause/Play, Right=+10s)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isOfflineScreenLocked) {
                    if (isOfflineScreenLocked) return@pointerInput
                    val width = size.width
                    val height = size.height
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val isLeft = offset.x < width * 0.5f
                            if (isLeft) {
                                // Left side: Brightness
                                val activity = context as? android.app.Activity
                                val cur = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                                    ?: try {
                                        android.provider.Settings.System.getInt(
                                            context.contentResolver,
                                            android.provider.Settings.System.SCREEN_BRIGHTNESS
                                        ) / 255f
                                    } catch (_: Exception) { 0.5f }
                                gestureDragInitialBrightness = cur
                                gestureIndicatorType = "brightness"
                                gestureIndicatorValue = (cur * 100).roundToInt()
                            } else {
                                // Right side: Volume (up to 200%)
                                val curVol = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
                                val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                                val currentGain: Int = try { loudnessEnhancer?.targetGain?.toInt() ?: 0 } catch (_: Exception) { 0 }
                                val initialPct: Int = if (currentGain > 0) {
                                    100 + (currentGain / 10).coerceIn(1, 100)
                                } else if (maxVol > 0) {
                                    ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                                } else {
                                    0
                                }
                                gestureDragInitialVolume = initialPct
                                gestureIndicatorType = "volume"
                                gestureIndicatorValue = initialPct
                            }
                            gestureIndicatorDismissTrigger = System.currentTimeMillis()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            if (gestureIndicatorType == "brightness") {
                                val activity = context as? android.app.Activity
                                val delta = -dragAmount / (height * 0.75f)
                                gestureDragInitialBrightness = (gestureDragInitialBrightness + delta).coerceIn(0.01f, 1.0f)
                                val lp = activity?.window?.attributes
                                if (lp != null) {
                                    lp.screenBrightness = gestureDragInitialBrightness
                                    activity.window.attributes = lp
                                }
                                gestureIndicatorValue = (gestureDragInitialBrightness * 100).roundToInt()
                            } else if (gestureIndicatorType == "volume") {
                                val deltaPct = (-dragAmount / (height * 0.75f)) * 200f
                                gestureDragInitialVolume = (gestureDragInitialVolume + deltaPct.roundToInt()).coerceIn(0, 200)
                                val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                                if (gestureDragInitialVolume <= 100) {
                                    try { loudnessEnhancer?.setTargetGain(0) } catch (_: Exception) {}
                                    val targetSysVol = ((gestureDragInitialVolume / 100f) * maxVol).roundToInt()
                                    audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetSysVol, 0)
                                } else {
                                    audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, maxVol, 0)
                                    val boostPct = gestureDragInitialVolume - 100
                                    val gainMb = boostPct * 10
                                    try {
                                        loudnessEnhancer?.setTargetGain(gainMb)
                                        loudnessEnhancer?.enabled = true
                                    } catch (_: Exception) {}
                                }
                                gestureIndicatorValue = gestureDragInitialVolume
                            }
                            gestureIndicatorDismissTrigger = System.currentTimeMillis()
                        },
                        onDragEnd = {
                            gestureIndicatorDismissTrigger = System.currentTimeMillis()
                        },
                        onDragCancel = {
                            gestureIndicatorDismissTrigger = System.currentTimeMillis()
                        }
                    )
                }
                .pointerInput(isOfflineScreenLocked) {
                    if (isOfflineScreenLocked) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var isHolding = false
                        var hasMovedOrDragged = false
                        val touchSlop = viewConfiguration.touchSlop

                        try {
                            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                            withTimeout(longPressTimeout) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || !change.pressed) {
                                        hasMovedOrDragged = true
                                        break
                                    }
                                    if ((change.position - down.position).getDistance() > touchSlop ||
                                        event.changes.count { it.pressed } > 1 ||
                                        gestureIndicatorType != null
                                    ) {
                                        hasMovedOrDragged = true
                                        break
                                    }
                                }
                            }
                        } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) {
                            // Long press triggered only if user held still without dragging
                            if (!hasMovedOrDragged && gestureIndicatorType == null && exoPlayer.isPlaying) {
                                isHolding = true
                                offlineSpeedBeforeLongPress = exoPlayer.playbackParameters.speed
                                exoPlayer.setPlaybackSpeed(2.0f)
                                isOfflineLongPressFastForwarding = true
                            }
                        }

                        if (isHolding) {
                            // Keep playing at 2.0x until pointer is released
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    break
                                }
                            }
                            // Pointer released: restore previous playback speed
                            exoPlayer.setPlaybackSpeed(offlineSpeedBeforeLongPress)
                            isOfflineLongPressFastForwarding = false
                        }
                    }
                }
                .pointerInput(isOfflineScreenLocked) {
                    detectTapGestures(
                        onTap = {
                            isOfflineControllerVisible = !isOfflineControllerVisible
                        },
                        onDoubleTap = if (isOfflineScreenLocked) null else { tapOffset: androidx.compose.ui.geometry.Offset ->
                            val width = size.width.toFloat()
                            val x = tapOffset.x
                            val leftBoundary = width * 0.35f
                            val rightBoundary = width * 0.65f

                            when {
                                x < leftBoundary -> {
                                    // Left: rewind 5s
                                    val current = exoPlayer.currentPosition
                                    val target = (current - 5000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    offlineDoubleTapSide = "left"
                                    offlineDoubleTapText = "-5s"
                                    offlineGestureTrigger = System.currentTimeMillis()
                                }
                                x > rightBoundary -> {
                                    // Right: forward 10s
                                    val current = exoPlayer.currentPosition
                                    val dur = exoPlayer.duration
                                    val target = if (dur > 0) (current + 10000L).coerceAtMost(dur) else current + 10000L
                                    exoPlayer.seekTo(target)
                                    offlineDoubleTapSide = "right"
                                    offlineDoubleTapText = "+10s"
                                    offlineGestureTrigger = System.currentTimeMillis()
                                }
                                else -> {
                                    // Center: toggle play / pause
                                    if (exoPlayer.isPlaying) {
                                        exoPlayer.pause()
                                        isOfflinePlaying = false
                                        offlineDoubleTapSide = "center"
                                        offlineDoubleTapText = "PAUSE"
                                    } else {
                                        exoPlayer.play()
                                        isOfflinePlaying = true
                                        offlineDoubleTapSide = "center"
                                        offlineDoubleTapText = "PLAY"
                                    }
                                    offlineGestureTrigger = System.currentTimeMillis()
                                }
                            }
                        }
                    )
                }
        )

        // Double-Tap Animated Feedback Badges
        androidx.compose.animation.AnimatedVisibility(
            visible = offlineDoubleTapSide != null,
            enter = fadeIn(tween(150)) + scaleIn(tween(150)),
            exit = fadeOut(tween(250)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (offlineDoubleTapSide) {
                    "left" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.38f)
                                .align(Alignment.CenterStart)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                                )
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Replay5, contentDescription = "Rewind 5s", tint = Color.White, modifier = Modifier.size(46.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text = offlineDoubleTapText ?: "-5s", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    "right" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.38f)
                                .align(Alignment.CenterEnd)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.22f))
                                )
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(46.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text = offlineDoubleTapText ?: "+10s", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    "center" -> {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .align(Alignment.Center)
                                .background(Color.Black.copy(alpha = 0.65f), shape = RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    if (isOfflinePlaying) com.example.ui.icons.SmoothIcons.Play else com.example.ui.icons.SmoothIcons.Pause,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = offlineDoubleTapText ?: "",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Long-Press 2X Speed HUD Pill Overlay (YouTube / MX Player style)
        androidx.compose.animation.AnimatedVisibility(
            visible = isOfflineLongPressFastForwarding,
            enter = fadeIn(tween(120)) + scaleIn(tween(120)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = com.example.ui.icons.SmoothIcons.FastForward,
                        contentDescription = "2x Speed",
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "2X Speed",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        // Swipe Gesture HUD Overlay (Compact top pill: Volume 0-200% & Brightness 0-100%)
        GestureIndicatorHud(
            gestureIndicatorType = gestureIndicatorType,
            gestureIndicatorValue = gestureIndicatorValue,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        )

        // Sleep Timer countdown for Offline Player
        LaunchedEffect(offlineTimerEndMs) {
            if (offlineTimerEndMs <= 0L) {
                offlineTimerRemainingLabel = ""
                return@LaunchedEffect
            }
            while (offlineTimerEndMs > System.currentTimeMillis()) {
                val leftMs = (offlineTimerEndMs - System.currentTimeMillis()).coerceAtLeast(0L)
                offlineTimerRemainingLabel = formatVishaTime(leftMs)
                delay(1000L)
            }
            offlineTimerEndMs = 0L
            offlineTimerMinutes = 0
            offlineTimerRemainingLabel = ""
            exoPlayer.pause()
            isOfflinePlaying = false
            Toast.makeText(context, "Sleep timer finished — playback paused", Toast.LENGTH_SHORT).show()
        }

        LaunchedEffect(offlineRepeatMode) {
            exoPlayer.repeatMode = when (offlineRepeatMode) {
                VishaRepeatMode.REPEAT_ONE -> androidx.media3.common.Player.REPEAT_MODE_ONE
                VishaRepeatMode.REPEAT_ALL -> androidx.media3.common.Player.REPEAT_MODE_ALL
                else -> androidx.media3.common.Player.REPEAT_MODE_OFF
            }
        }

        val offlineResizeLabel = when (offlineResizeMode) {
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
            else -> "Fit"
        }

        // Offline context filmstrip (hidden in portrait embed, shown ONLY in fullscreen)
        val offlineFilmstripItems = remember(isOfflineFullscreen, siblingOfflineFiles, activeFileToPlay) {
            if (!isOfflineFullscreen) {
                emptyList()
            } else {
                siblingOfflineFiles.map { f ->
                    val name = f.nameWithoutExtension.replace("_", " ")
                    VishaFilmstripItem(
                        id = f.absolutePath,
                        title = name,
                        subtitle = name,
                        localFile = f,
                        isActive = f.absolutePath == activeFileToPlay.absolutePath,
                        onClick = { activeFileToPlay = f }
                    )
                }
            }
        }

        // Unified Visha-style Crisp-White & Dark-Glass Controls Overlay
        androidx.compose.animation.AnimatedVisibility(
            visible = isOfflineControllerVisible && !isOfflineInPip && offlineDrawerMode == VishaDrawerMode.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            VishaPlayerHudOverlay(
                title = displayTitle,
                subtitle = "Offline • ${activeFileToPlay.extension.uppercase()}",
                isFullscreen = isOfflineFullscreen,
                isPlaying = isOfflinePlaying,
                isBuffering = isOfflineBuffering,
                isScreenLocked = isOfflineScreenLocked,
                currentPositionMs = currentOfflineProgressMs,
                durationMs = offlineDurationMs,
                subtitlesEnabled = selectedOfflineSub != null,
                isBackgroundAudio = isOfflineAudioOnly,
                playbackSpeed = exoPlayer.playbackParameters.speed,
                resizeLabel = offlineResizeLabel,
                isSeeking = isOfflineSeeking,
                seekPositionMs = offlineSeekPositionMs,
                filmstripItems = offlineFilmstripItems,
                onBack = {
                    if (isOfflineFullscreen) {
                        manualOfflineFullscreen = false
                        offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    } else {
                        offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        com.example.util.SystemBarsHelper.showSystemBars(offlineActivity)
                        onDismiss()
                    }
                },
                onTogglePlayPause = {
                    if (exoPlayer.isPlaying) {
                        exoPlayer.pause()
                        isOfflinePlaying = false
                    } else {
                        exoPlayer.play()
                        isOfflinePlaying = true
                    }
                },
                onSeekBackward10 = {
                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                    exoPlayer.seekTo(target)
                    currentOfflineProgressMs = target
                },
                onSeekForward10 = {
                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(offlineDurationMs.coerceAtLeast(0L))
                    exoPlayer.seekTo(target)
                    currentOfflineProgressMs = target
                },
                onSeekPreview = { ms, frac ->
                    offlineSeekPositionMs = ms
                    offlineSeekFraction = frac
                },
                onSeekFinished = { targetMs ->
                    lastOfflineSeekFinishedTime = System.currentTimeMillis()
                    currentOfflineProgressMs = targetMs
                    exoPlayer.seekTo(targetMs)
                },
                onSeekingChanged = { seeking ->
                    isOfflineSeeking = seeking
                    if (seeking) isOfflineControllerVisible = true
                },
                onToggleLock = { isOfflineScreenLocked = !isOfflineScreenLocked },
                onVolumeClick = {
                    audioManager?.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_SAME,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                },
                onToggleRotate = { toggleOfflineFullscreen() },
                onCycleAspectRatio = {
                    offlineResizeMode = when (offlineResizeMode) {
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    offlinePlayerViewRef?.resizeMode = offlineResizeMode
                },
                onSpeedClick = { activeOfflineSheet = "speed" },
                onToggleBackgroundAudio = {
                    isOfflineAudioOnly = !isOfflineAudioOnly
                    Toast.makeText(
                        context,
                        if (isOfflineAudioOnly) "Background audio mode on" else "Video mode restored",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onPipClick = {
                    if (offlineActivity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        offlineActivity.enterPictureInPictureMode(
                            android.app.PictureInPictureParams.Builder().build()
                        )
                    }
                },
                onOpenSubtitleDrawer = {
                    offlineDrawerMode = VishaDrawerMode.SUBTITLE
                    isOfflineControllerVisible = false
                },
                onOpenMoreDrawer = {
                    offlineDrawerMode = VishaDrawerMode.MORE
                    isOfflineControllerVisible = false
                },
                seekPreviewContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        SeekPreviewPopup(
                            seekMs = offlineSeekPositionMs,
                            fraction = offlineSeekFraction,
                            previewSource = activeFileToPlay
                        )
                    }
                },
                floatingOverlayContent = {
                    val offlineRemainingMs = offlineDurationMs - currentOfflineProgressMs
                    if (isOfflineFullscreen && nextOfflineEpisodeFile != null && offlineDurationMs > 0 && offlineRemainingMs in 1L..300_000L) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 24.dp, bottom = 128.dp)
                                .clickable { activeFileToPlay = nextOfflineEpisodeFile }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Next Episode", color = Color(0xFF0A0C10), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next Episode", tint = Color(0xFF0A0C10), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            )
        }

        // Right-Side Frosted Dark-Glass Subtitle Drawer (Visha Screenshot 3)
        VishaSubtitleDrawerOverlay(
            visible = offlineDrawerMode == VishaDrawerMode.SUBTITLE && !isOfflineInPip,
            isFullscreen = isOfflineFullscreen,
            currentSubtitleLabel = selectedOfflineSub?.second ?: "Off",
            onDismiss = { offlineDrawerMode = VishaDrawerMode.NONE },
            onSelectSubtitle = {
                offlineDrawerMode = VishaDrawerMode.NONE
                activeOfflineSheet = "subtitle"
            },
            onDownloadSubtitles = {
                offlineDrawerMode = VishaDrawerMode.NONE
                Toast.makeText(context, "Select local subtitle file from list", Toast.LENGTH_SHORT).show()
                activeOfflineSheet = "subtitle"
            }
        )

        // Right-Side Frosted Dark-Glass More Menu Drawer (Visha Screenshot 4)
        VishaMoreDrawerOverlay(
            visible = offlineDrawerMode == VishaDrawerMode.MORE && !isOfflineInPip,
            isFullscreen = isOfflineFullscreen,
            sleepTimerLabel = offlineTimerRemainingLabel,
            activeTimerMinutes = offlineTimerMinutes,
            repeatMode = offlineRepeatMode,
            isEqualizerEnabled = isOfflineEqEnabled,
            isFavourite = isOfflineFavourite,
            gesturesEnabled = offlineGesturesEnabled,
            canDelete = true,
            onDismiss = { offlineDrawerMode = VishaDrawerMode.NONE },
            onSelectTimer = { mins ->
                offlineTimerMinutes = mins
                offlineTimerEndMs = if (mins > 0) System.currentTimeMillis() + mins * 60_000L else 0L
                Toast.makeText(
                    context,
                    if (mins > 0) "Sleep timer set for $mins min" else "Sleep timer turned off",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onSelectCustomTimer = {
                offlineDrawerMode = VishaDrawerMode.NONE
                showOfflineCustomTimerDialog = true
            },
            onSelectRepeatMode = { mode ->
                offlineRepeatMode = mode
                Toast.makeText(context, mode.label, Toast.LENGTH_SHORT).show()
            },
            onAudioTrack = {
                offlineDrawerMode = VishaDrawerMode.NONE
                Toast.makeText(context, "Audio tracks managed automatically", Toast.LENGTH_SHORT).show()
            },
            onEqualiser = {
                offlineDrawerMode = VishaDrawerMode.NONE
                showOfflineEqualizerSheet = true
            },
            onToggleFavourite = {
                isOfflineFavourite = !isOfflineFavourite
                Toast.makeText(context, if (isOfflineFavourite) "Added to favourites" else "Removed from favourites", Toast.LENGTH_SHORT).show()
            },
            onShare = {
                offlineDrawerMode = VishaDrawerMode.NONE
                val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, "Watching $displayTitle offline on DMXplay!")
                }
                try { context.startActivity(android.content.Intent.createChooser(shareIntent, "Share via")) } catch (_: Exception) {}
            },
            onInfo = {
                offlineDrawerMode = VishaDrawerMode.NONE
                showOfflineInfoDialog = true
            },
            onToggleGesture = {
                offlineGesturesEnabled = !offlineGesturesEnabled
                Toast.makeText(
                    context,
                    if (offlineGesturesEnabled) "Swipe gestures enabled" else "Swipe gestures disabled",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onFeedback = {
                offlineDrawerMode = VishaDrawerMode.NONE
                Toast.makeText(context, "Thanks! Feedback logged for $displayTitle.", Toast.LENGTH_SHORT).show()
            },
            onDelete = {
                offlineDrawerMode = VishaDrawerMode.NONE
                showOfflineDeleteDialog = true
            }
        )

        if (showOfflineCustomTimerDialog) {
            VishaCustomTimerDialog(
                onDismiss = { showOfflineCustomTimerDialog = false },
                onConfirmMinutes = { mins ->
                    offlineTimerMinutes = -1
                    offlineTimerEndMs = System.currentTimeMillis() + mins * 60_000L
                    showOfflineCustomTimerDialog = false
                    Toast.makeText(context, "Sleep timer set for $mins min", Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showOfflineEqualizerSheet) {
            EqualizerBottomSheet(onDismiss = { showOfflineEqualizerSheet = false })
        }

        if (showOfflineInfoDialog) {
            val sizeMb = activeFileToPlay.length() / (1024.0 * 1024.0)
            val sizeStr = if (sizeMb >= 1024.0) String.format(java.util.Locale.US, "%.2f GB", sizeMb / 1024.0) else String.format(java.util.Locale.US, "%.0f MB", sizeMb)
            VishaMediaInfoDialog(
                title = displayTitle,
                details = listOf(
                    "Format" to activeFileToPlay.extension.uppercase(),
                    "File Size" to sizeStr,
                    "Subtitle" to (selectedOfflineSub?.second ?: "Off"),
                    "Decoder" to (if (isOfflineHardwareDecoder) "Hardware (HW)" else "Software (SW)"),
                    "Duration" to formatVishaTime(offlineDurationMs)
                ),
                onDismiss = { showOfflineInfoDialog = false }
            )
        }

        if (showOfflineDeleteDialog) {
            VishaDeleteOfflineDialog(
                fileName = displayTitle,
                onDismiss = { showOfflineDeleteDialog = false },
                onConfirmDelete = {
                    showOfflineDeleteDialog = false
                    try {
                        exoPlayer.stop()
                        activeFileToPlay.delete()
                        Toast.makeText(context, "Deleted $displayTitle", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {}
                    onDismiss()
                }
            )
        }
            } // end video player Box

            // Portrait Embed Mode Details & Offline Queue Panel matching Movie PlayerScreen
            if (!isOfflineFullscreen && !isOfflineInPip) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(ObsidianDark)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        val sizeMb = (activeFileToPlay.length() / (1024.0 * 1024.0))
                        val sizeStr = if (sizeMb >= 1024.0) {
                            String.format(java.util.Locale.US, "%.2f GB", sizeMb / 1024.0)
                        } else {
                            String.format(java.util.Locale.US, "%.0f MB", sizeMb)
                        }
                        Surface(
                            color = ObsidianCard,
                            shape = RoundedCornerShape(22.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = ElectricBlue.copy(alpha = 0.24f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "OFFLINE",
                                            color = CyanAccent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = "${activeFileToPlay.extension.uppercase()} • $sizeStr • ${formatTime(offlineDurationMs)}",
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    text = displayTitle,
                                    color = TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Unified offline playback with full gestures, subtitles, speed control, PiP, and instant embed ↔ fullscreen switching.",
                                    color = TextSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }

                    // Quick Action Strip mirroring stream PlayerScreen
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple("Fullscreen", com.example.ui.icons.SmoothIcons.Fullscreen) { toggleOfflineFullscreen() },
                                Triple("Subtitles", com.example.ui.icons.SmoothIcons.Subtitles) { activeOfflineSheet = "subtitle" },
                                Triple("Speed", com.example.ui.icons.SmoothIcons.SpeedPlay) { activeOfflineSheet = "speed" },
                                Triple("Restart", Icons.Filled.Replay) {
                                    exoPlayer.seekTo(0L)
                                    exoPlayer.playWhenReady = true
                                }
                            ).forEach { (label, icon, action) ->
                                Surface(
                                    onClick = action,
                                    color = ObsidianCard,
                                    shape = RoundedCornerShape(16.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(icon, contentDescription = label, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                        Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    // Sibling Downloaded Episodes / Files Queue with Extracted Video Thumbnails
                    if (siblingOfflineFiles.size > 1) {
                        item {
                            Text(
                                text = "Downloaded Queue (${siblingOfflineFiles.size})",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(siblingOfflineFiles.size) { idx ->
                            val itemFile = siblingOfflineFiles[idx]
                            val isCurrent = itemFile.absolutePath == activeFileToPlay.absolutePath
                            val thumbUri by produceState<String?>(initialValue = null, key1 = itemFile.absolutePath) {
                                value = com.example.music.LocalMediaArtworkExtractor.getOrExtractArtworkUri(
                                    context,
                                    itemFile.absolutePath
                                )
                            }
                            Surface(
                                onClick = {
                                    if (!isCurrent) activeFileToPlay = itemFile
                                },
                                color = if (isCurrent) ElectricBlue.copy(alpha = 0.2f) else ObsidianCard,
                                shape = RoundedCornerShape(16.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isCurrent) CyanAccent.copy(alpha = 0.7f) else BorderGlow.copy(alpha = 0.45f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(92.dp)
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(SapphireElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!thumbUri.isNullOrBlank()) {
                                            coil.compose.AsyncImage(
                                                model = thumbUri,
                                                contentDescription = itemFile.nameWithoutExtension,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Filled.Movie, null, tint = CyanAccent.copy(alpha = 0.7f))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = itemFile.nameWithoutExtension.replace("_", " "),
                                            color = if (isCurrent) CyanAccent else TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val mb = (itemFile.length() / (1024.0 * 1024.0)).toInt()
                                        Text(
                                            text = if (isCurrent) "Playing now • $mb MB" else "$mb MB • ${itemFile.extension.uppercase()}",
                                            color = TextSecondary,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isCurrent) Icons.Filled.Equalizer else Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = if (isCurrent) CyanAccent else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } // end outer Column

        // Offline Playback Settings Sheet (Subtitles & Playback Speed only)
        if (activeOfflineSheet != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { activeOfflineSheet = null }
            ) {
                Card(
                    modifier = Modifier
                        .align(if (isOfflineFullscreen) Alignment.Center else Alignment.BottomCenter)
                        .padding(if (isOfflineFullscreen) 24.dp else 0.dp)
                        .fillMaxWidth(if (isOfflineFullscreen) 0.6f else 1f)
                        .fillMaxHeight(if (isOfflineFullscreen) 0.85f else 0.6f)
                        .clickable(enabled = false) {},
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141820)),
                    shape = if (isOfflineFullscreen) RoundedCornerShape(26.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (!isOfflineFullscreen) Modifier.navigationBarsPadding() else Modifier)
                            .padding(20.dp)
                    ) {
                        // Header row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (activeOfflineSheet) {
                                    "player_settings" -> "Playback Settings"
                                    "subtitle" -> "Select subtitle"
                                    "speed" -> "Playback speed"
                                    else -> ""
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0)
                            )
                            IconButton(onClick = { activeOfflineSheet = null }) {
                                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = Color.Gray.copy(alpha = 0.2f)
                        )

                        if (activeOfflineSheet == "player_settings") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 1. Subtitles
                                val currentSubText = selectedOfflineSub?.second ?: "Off"
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { activeOfflineSheet = "subtitle" }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.ClosedCaption, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Text("Subtitles", color = Color.White, fontSize = 14.sp)
                                    }
                                    Text(currentSubText, color = CinematicRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }

                                // 2. Playback Speed
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { activeOfflineSheet = "speed" }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Text("Playback Speed", color = Color.White, fontSize = 14.sp)
                                    }
                                    Text("${selectedOfflineSpeed}x", color = CinematicRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else if (activeOfflineSheet == "subtitle") {
                            val subtitleOptions = listOf<Pair<java.io.File?, String>>(Pair(null, "None")) + localSubtitles.map { Pair(it.first, it.second) }
                            val chunked = subtitleOptions.chunked(2)
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                            ) {
                                items(chunked.size) { index ->
                                    val rowItems = chunked[index]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowItems.forEach { subItem ->
                                            val isSelected = (subItem.first == selectedOfflineSub?.first)
                                            Button(
                                                onClick = {
                                                    selectedOfflineSub = if (subItem.first == null) null else Pair(subItem.first!!, subItem.second)
                                                    applyOfflineSubtitleSelection(exoPlayer, selectedOfflineSub)
                                                    activeOfflineSheet = null
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Text(
                                                    text = subItem.second,
                                                    color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (rowItems.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else if (activeOfflineSheet == "speed") {
                            val speedOptions = listOf("0.5x", "0.75x", "1.0x (Normal)", "1.25x", "1.5x", "2.0x")
                            val chunked = speedOptions.chunked(2)
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                            ) {
                                items(chunked.size) { index ->
                                    val rowItems = chunked[index]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowItems.forEach { item ->
                                            val speedVal = when (item) {
                                                "0.5x" -> 0.5f
                                                "0.75x" -> 0.75f
                                                "1.0x (Normal)" -> 1.0f
                                                "1.25x" -> 1.25f
                                                "1.5x" -> 1.5f
                                                "2.0x" -> 2.0f
                                                else -> 1.0f
                                            }
                                            val isSelected = Math.abs(selectedOfflineSpeed - speedVal) < 0.05f
                                            Button(
                                                onClick = {
                                                    selectedOfflineSpeed = speedVal
                                                    exoPlayer.setPlaybackSpeed(speedVal)
                                                    activeOfflineSheet = null
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Text(
                                                    text = item,
                                                    color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                        if (rowItems.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun W2GPartyPlayerBottomView(
    room: com.example.data.model.W2GRoomDetail,
    viewModel: MovieViewModel,
    context: android.content.Context,
    onSyncWithHost: () -> Unit = {}
) {
    var chatMessageInput by remember { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    androidx.compose.runtime.LaunchedEffect(viewModel.w2gMessages.size) {
        if (viewModel.w2gMessages.isNotEmpty()) {
            listState.animateScrollToItem(viewModel.w2gMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F12))
    ) {
        // 1. Status Bar directly below video player (matches AniFam official W2G UI)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141418))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // [LIVE] badge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF22C55E))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "LIVE",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (!viewModel.isHostingW2G && viewModel.isGuestWatchingOnOwn) {
                // "Watching on your own" + [Sync with host] button (matches AniFam official app)
                Text(
                    text = "Watching on your own",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.weight(1f))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFEF4444),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSyncWithHost() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Sync with host",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Sync with host",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                // [HOST] or [GUEST] badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (viewModel.isHostingW2G) Color(0xFFEF4444) else Color(0xFF3B82F6))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (viewModel.isHostingW2G) "HOST" else "GUEST",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Playback control description
                Text(
                    text = if (viewModel.isHostingW2G) "You control playback for everyone" else "Playback is synced to the host",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Viewers count
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = "Members",
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${room.members ?: 1}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Host Avatar & Room Code strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Host Avatar with live indicator dot
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(34.dp)) {
                    val hostAvatar = room.host?.fullAvatarUrl ?: ""
                    if (hostAvatar.isNotEmpty()) {
                        AsyncImage(
                            model = hostAvatar,
                            contentDescription = room.host?.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF27272A), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (room.host?.name ?: "H").take(1).uppercase(),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    // Red dot indicator
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(Color(0xFFEF4444), CircleShape)
                            .border(1.5.dp, Color(0xFF0F0F12), CircleShape)
                            .align(Alignment.BottomEnd)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = room.host?.name ?: "Host",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Room Code with Copy
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1E1F24))
                    .clickable {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("Room Code", room.public_id)
                        clipboard?.setPrimaryClip(clip)
                        Toast.makeText(context, "Code copied: ${room.public_id}", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Code: ${room.public_id}",
                    color = Color(0xFFF87171),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy Code",
                    tint = TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.8.dp)

        // 2. Chat messages area (taking full vertical height weight(1f))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (viewModel.w2gMessages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 40.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = "No messages yet. Say hi!",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 13.sp
                    )
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(viewModel.w2gMessages) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            val avatar = msg.user?.fullAvatarUrl ?: ""
                            if (avatar.isNotEmpty()) {
                                AsyncImage(
                                    model = avatar,
                                    contentDescription = msg.user?.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(Color(0xFFEF4444), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (msg.user?.name ?: "U").take(1).uppercase(),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = msg.user?.name ?: "Member",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Surface(
                                    color = Color(0xFF1E1F24),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = msg.body,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Bottom comment bar (pinned right above phone's back / navigation bar)
        Surface(
            color = Color(0xFF0F0F12),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Pill input box
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(Color(0xFF1E1F24), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = chatMessageInput,
                        onValueChange = {
                            if (it.length <= (room.chat?.max_length ?: 200)) {
                                chatMessageInput = it
                            }
                        },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color.White,
                            fontSize = 14.sp
                        ),
                        singleLine = true,
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(CinematicRed),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { innerTextField ->
                            if (chatMessageInput.isEmpty()) {
                                Text(
                                    text = if (viewModel.w2gSlowModeRemaining > 0) "Slow mode (${viewModel.w2gSlowModeRemaining}s)..." else "Message",
                                    color = Color.White.copy(alpha = 0.4f),
                                    fontSize = 14.sp
                                )
                            }
                            innerTextField()
                        }
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Send Button with red paper plane or slow mode countdown
                val isSendEnabled = chatMessageInput.isNotBlank() && viewModel.w2gSlowModeRemaining == 0
                IconButton(
                    onClick = {
                        val toSend = chatMessageInput.trim()
                        if (toSend.isNotEmpty()) {
                            viewModel.sendW2GMessage(
                                text = toSend,
                                onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                            )
                            chatMessageInput = ""
                        }
                    },
                    enabled = isSendEnabled,
                    modifier = Modifier.size(40.dp)
                ) {
                    if (viewModel.w2gSlowModeRemaining > 0) {
                        Text(
                            text = "${viewModel.w2gSlowModeRemaining}s",
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Send,
                            contentDescription = "Send",
                            tint = if (chatMessageInput.isNotBlank()) Color(0xFFEF4444) else Color.White.copy(alpha = 0.25f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPortraitSheetPanel(
    activeSheet: String,
    subject: MovieSubject,
    playInfo: com.example.data.model.PlayInfo,
    viewModel: MovieViewModel,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    effectiveDetectors: List<com.example.data.model.ResourceDetector>,
    isCastConnected: Boolean,
    selectedSpeed: Float,
    onCastClick: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSetActiveSheet: (String?) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (activeSheet) {
                        "player_settings" -> "Playback Settings"
                        "language" -> "Select language"
                        "season" -> "${viewModel.seasonsList.size} seasons"
                        "subtitle" -> "Select subtitle"
                        "quality" -> "Select quality"
                        "speed" -> "Playback speed"
                        "episodes" -> "All episodes"
                        else -> ""
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE2E8F0)
                )
                IconButton(onClick = { onSetActiveSheet(null) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = Color.Gray.copy(alpha = 0.2f)
            )

            if (activeSheet == "player_settings") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCastClick() }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = com.example.ui.icons.SmoothIcons.Cast,
                                contentDescription = null,
                                tint = if (isCastConnected) Color(0xFF10B981) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Cast to TV", color = Color.White, fontSize = 14.sp)
                        }
                        Text(
                            text = if (isCastConnected) "Connected (Playing on TV)" else "Not connected",
                            color = if (isCastConnected) Color(0xFF10B981) else CyanAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val currentDub = viewModel.selectedResource?.name ?: "Original"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetActiveSheet("language") }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(com.example.ui.icons.SmoothIcons.VolumeOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Audio Dub Language", color = Color.White, fontSize = 14.sp)
                        }
                        Text(currentDub, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }

                    val currentSub = viewModel.selectedSubtitle?.language ?: "Off"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetActiveSheet("subtitle") }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(com.example.ui.icons.SmoothIcons.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Subtitles", color = Color.White, fontSize = 14.sp)
                        }
                        Text(currentSub, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetActiveSheet("speed") }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(com.example.ui.icons.SmoothIcons.SpeedPlay, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Playback Speed", color = Color.White, fontSize = 14.sp)
                        }
                        Text("${selectedSpeed}x", color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }

                    val currentQuality = viewModel.selectedStream?.quality ?: "Auto"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetActiveSheet("quality") }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(com.example.ui.icons.SmoothIcons.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Video Quality", color = Color.White, fontSize = 14.sp)
                        }
                        Text(currentQuality, color = CyanAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }

                    if (subject.isTvShow) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetActiveSheet("episodes") }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.MenuBook, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                                Text("Episodes List", color = Color.White, fontSize = 14.sp)
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            } else {
                val itemsList = when (activeSheet) {
                    "language" -> effectiveDetectors.ifEmpty { subject.resourceDetectors }
                    "season" -> viewModel.seasonsList
                    "subtitle" -> listOf("None") + playInfo.subTitleList.map { it.language }
                    "quality" -> playInfo.streamList
                    "speed" -> listOf("0.5x", "0.75x", "1.0x (Normal)", "1.25x", "1.5x", "2.0x")
                    "episodes" -> viewModel.episodesList
                    else -> emptyList()
                }

                val cols = if (activeSheet == "episodes") 4 else 2
                val chunked = itemsList.chunked(cols)
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    chunked.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { item ->
                                val isSelected = when (activeSheet) {
                                    "language" -> viewModel.selectedResource == item
                                    "season" -> viewModel.selectedSeason == item
                                    "subtitle" -> if (item == "None") viewModel.selectedSubtitle == null else viewModel.selectedSubtitle?.language == item
                                    "quality" -> viewModel.selectedStream?.quality == (item as com.example.data.model.StreamItem).quality
                                    "speed" -> {
                                        val currentSpeed = exoPlayer.playbackParameters.speed
                                        val itemSpeed = when (item as String) {
                                            "0.5x" -> 0.5f
                                            "0.75x" -> 0.75f
                                            "1.0x (Normal)" -> 1.0f
                                            "1.25x" -> 1.25f
                                            "1.5x" -> 1.5f
                                            "2.0x" -> 2.0f
                                            else -> 1.0f
                                        }
                                        Math.abs(currentSpeed - itemSpeed) < 0.05f
                                    }
                                    "episodes" -> viewModel.currentEpisode?.episodeId == (item as com.example.data.model.Episode).episodeId
                                    else -> false
                                }

                                Button(
                                    onClick = {
                                        when (activeSheet) {
                                            "language" -> viewModel.selectLanguageResource(item as com.example.data.model.ResourceDetector)
                                            "season" -> viewModel.loadEpisodesForSeason(item as Int)
                                            "subtitle" -> {
                                                if (item == "None") {
                                                    viewModel.selectedSubtitle = null
                                                } else {
                                                    val found = playInfo.subTitleList.find { it.language == item }
                                                    if (found != null) viewModel.selectedSubtitle = found
                                                }
                                            }
                                            "quality" -> {
                                                val streamItem = item as com.example.data.model.StreamItem
                                                val qLower = streamItem.quality.lowercase()
                                                val qHeight = when {
                                                    qLower.contains("4k") || qLower.contains("2160") -> 2160
                                                    qLower.contains("1440") -> 1440
                                                    qLower.contains("1080") -> 1080
                                                    qLower.contains("720") -> 720
                                                    qLower.contains("480") -> 480
                                                    qLower.contains("460") -> 460
                                                    qLower.contains("360") -> 360
                                                    else -> qLower.filter { it.isDigit() }.toIntOrNull() ?: 0
                                                }
                                                if (!viewModel.isPaidPremium && qHeight > 460) {
                                                    android.widget.Toast.makeText(context, "Upgrade to DMXplay Premium for ${streamItem.quality} streaming", android.widget.Toast.LENGTH_SHORT).show()
                                                    viewModel.showSubscriptionScreen = true
                                                } else {
                                                    val prevPos = exoPlayer.currentPosition
                                                    if (prevPos > 0) {
                                                        viewModel.playbackProgressMs = prevPos
                                                    }
                                                    viewModel.selectedStream = streamItem
                                                    viewModel.setDefaultStreamQualityPref(streamItem.quality)
                                                    android.widget.Toast.makeText(context, "Quality: ${streamItem.quality}", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            "speed" -> {
                                                val speedVal = when (item as String) {
                                                    "0.5x" -> 0.5f
                                                    "0.75x" -> 0.75f
                                                    "1.0x (Normal)" -> 1.0f
                                                    "1.25x" -> 1.25f
                                                    "1.5x" -> 1.5f
                                                    "2.0x" -> 2.0f
                                                    else -> 1.0f
                                                }
                                                onSelectSpeed(speedVal)
                                            }
                                            "episodes" -> {
                                                viewModel.selectEpisode(item as com.example.data.model.Episode)
                                            }
                                        }
                                        onSetActiveSheet(null)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text(
                                        text = when (activeSheet) {
                                            "language" -> (item as com.example.data.model.ResourceDetector).name
                                            "season" -> "Season ${(item as Int).toString().padStart(2, '0')}"
                                            "subtitle" -> item as String
                                            "quality" -> (item as com.example.data.model.StreamItem).quality
                                            "speed" -> item as String
                                            "episodes" -> (item as com.example.data.model.Episode).episodeNumber.toString().padStart(2, '0')
                                            else -> ""
                                        },
                                        color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            if (rowItems.size < cols) {
                                Spacer(modifier = Modifier.weight((cols - rowItems.size).toFloat()))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPortraitDetailsSection(
    subject: MovieSubject,
    playInfo: com.example.data.model.PlayInfo,
    selectedStream: com.example.data.model.StreamItem?,
    viewModel: MovieViewModel,
    effectiveDetectors: List<com.example.data.model.ResourceDetector>,
    isDownloadSelectionMode: Boolean,
    selectedDownloadQuality: String,
    selectedDownloadEpisodes: androidx.compose.runtime.snapshots.SnapshotStateList<com.example.data.model.Episode>,
    onSetDownloadSelectionMode: (Boolean) -> Unit,
    onSetSelectedDownloadQuality: (String) -> Unit,
    onShowDownloadQualitySheet: () -> Unit,
    onSetActiveSheet: (String?) -> Unit
) {
    val context = LocalContext.current
    val isFavWatch by viewModel.isFavoriteFlow(subject.id).collectAsState(false)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        var showInfoExpanded by remember(subject.id) { mutableStateOf(false) }
        var showAllEpisodesGrid by remember(subject.id, viewModel.selectedSeason) { mutableStateOf(false) }
        BackHandler(enabled = showInfoExpanded || showAllEpisodesGrid) {
            when {
                showInfoExpanded -> showInfoExpanded = false
                showAllEpisodesGrid -> showAllEpisodesGrid = false
            }
        }

        if (showInfoExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "More details",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { showInfoExpanded = false },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close details",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                verticalAlignment = Alignment.Top
            ) {
                coil.compose.AsyncImage(
                    model = com.example.util.ImageOptimizer.getOptimalUrl(subject.poster, 240),
                    contentDescription = subject.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(78.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianCard)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subject.name,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val detailMeta = buildList {
                        if (!subject.year.isNullOrBlank() && subject.year != "Not available") add(subject.year)
                        subject.genres.take(2).forEach { if (it.isNotBlank()) add(it) }
                        if (subject.isTvShow && viewModel.seasonsList.isNotEmpty()) {
                            val sc = viewModel.seasonsList.size
                            add("$sc ${if (sc == 1) "season" else "seasons"}")
                        } else if (!subject.duration.isNullOrBlank() && subject.duration != "Not available") {
                            add(subject.duration)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!subject.rating.isNullOrBlank() && subject.rating != "Not available" && subject.rating != "0" && subject.rating != "0.0") {
                            Text(
                                text = "★ ${subject.rating}",
                                color = Color(0xFFFACC15),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (detailMeta.isNotEmpty()) {
                            Text(
                                text = detailMeta.joinToString(" | "),
                                color = TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }

            if (subject.description.isNotBlank()) {
                Text(
                    text = "Info",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = subject.description,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(bottom = 22.dp)
                )
            }

            if (subject.cast.isNotEmpty()) {
                Text(
                    text = "Starring (${subject.cast.size})",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    subject.cast.chunked(4).forEach { rowCast ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowCast.forEach { member ->
                                Column(modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.75f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF222227))
                                    ) {
                                        if (member.avatar.isNotBlank()) {
                                            coil.compose.AsyncImage(
                                                model = com.example.util.ImageOptimizer.getOptimalUrl(member.avatar, 240),
                                                contentDescription = member.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = member.name,
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (member.role.isNotBlank()) {
                                        Text(
                                            text = member.role,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rowCast.size < 4) {
                                Spacer(modifier = Modifier.weight((4 - rowCast.size).toFloat()))
                            }
                        }
                    }
                }
            }
        } else if (showAllEpisodesGrid && subject.isTvShow) {
            val allEps = viewModel.episodesList
            val pageSz = 50
            val needsPaging = allEps.size > pageSz
            val numPages = if (needsPaging) ((allEps.size + pageSz - 1) / pageSz) else 1
            var gridPage by remember(subject.id, viewModel.selectedSeason, allEps.size) { mutableIntStateOf(0) }
            val safeGridPage = gridPage.coerceIn(0, (numPages - 1).coerceAtLeast(0))
            val gridEpisodes = if (needsPaging) {
                val start = safeGridPage * pageSz
                val end = minOf(start + pageSz, allEps.size)
                allEps.subList(start, end)
            } else {
                allEps
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (viewModel.seasonsList.size > 1) {
                            onSetActiveSheet("season")
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(
                        text = "Season ${viewModel.selectedSeason.toString().padStart(2, '0')}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (viewModel.seasonsList.size > 1) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("⌄", fontSize = 14.sp)
                    }
                }

                IconButton(
                    onClick = { showAllEpisodesGrid = false },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close All Episodes",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (needsPaging) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    items(numPages) { pageIdx ->
                        val start = pageIdx * pageSz
                        val end = minOf(start + pageSz, allEps.size)
                        val firstNum = allEps[start].episodeNumber
                        val lastNum = allEps[end - 1].episodeNumber
                        val isSelectedPage = safeGridPage == pageIdx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelectedPage) Color(0xFF115E59) else Color(0xFF26262A))
                                .then(
                                    if (isSelectedPage) Modifier.border(1.dp, Color(0xFF2DD4BF), RoundedCornerShape(8.dp)) else Modifier
                                )
                                .clickable { gridPage = pageIdx }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$firstNum–$lastNum",
                                color = if (isSelectedPage) Color(0xFF2DD4BF) else Color(0xFF9CA3AF),
                                fontWeight = if (isSelectedPage) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            val historyEntriesGrid by viewModel.historyList.collectAsState()
            val cleanSubIdGrid = subject.id.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
            val epProgressMapGrid = remember(historyEntriesGrid, subject.id) {
                val map = mutableMapOf<Pair<Int, Int>, Float>()
                for (h in historyEntriesGrid) {
                    if (h.isTvShow && (h.subjectId == subject.id || h.subjectId == cleanSubIdGrid || h.id.contains("_${cleanSubIdGrid}_S"))) {
                        val frac = if (h.totalTime > 0L) (h.seeTime.toFloat() / h.totalTime.toFloat()).coerceIn(0f, 1f) else if (h.seeTime > 5000L) 0.25f else 0f
                        if (frac > 0f) {
                            val key = Pair(h.season, h.episode)
                            val prev = map[key] ?: 0f
                            if (frac > prev) map[key] = frac
                        }
                    }
                }
                map
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                gridEpisodes.chunked(6).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { ep ->
                            val isCurrentEp = viewModel.currentEpisode?.episodeId == ep.episodeId
                            val epProgress = epProgressMapGrid[Pair(ep.seasonNumber, ep.episodeNumber)] ?: 0f
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clickable { viewModel.selectEpisode(ep) },
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrentEp) Color(0xFF115E59) else Color(0xFF222227)
                                )
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ep.episodeNumber.toString().padStart(2, '0'),
                                        color = if (isCurrentEp) Color(0xFF2DD4BF) else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    if (!isCurrentEp && epProgress > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                                .fillMaxWidth(epProgress.coerceIn(0.18f, 1f))
                                                .height(2.5.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(if (epProgress >= 0.85f) Color(0xFF2DD4BF) else CinematicRed)
                                        )
                                    }
                                }
                            }
                        }
                        if (rowItems.size < 6) {
                            Spacer(modifier = Modifier.weight((6 - rowItems.size).toFloat()))
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = subject.name,
                        color = TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Info ›",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showInfoExpanded = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                val curEp = viewModel.currentEpisode
                val epLabel = if (curEp != null) {
                    val sStr = viewModel.selectedSeason.toString().padStart(2, '0')
                    val eStr = curEp.episodeNumber.toString().padStart(2, '0')
                    "S$sStr • E$eStr"
                } else ""
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!subject.rating.isNullOrBlank() && subject.rating != "Not available" && subject.rating != "0" && subject.rating != "0.0") {
                        Text(
                            text = "★ ${subject.rating}",
                            color = Color(0xFFFACC15),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    val restMeta = buildList {
                        if (!subject.year.isNullOrBlank() && subject.year != "Not available") add(subject.year)
                        if (epLabel.isNotEmpty()) add(epLabel)
                        if (subject.isTvShow && viewModel.seasonsList.isNotEmpty()) {
                            val sc = viewModel.seasonsList.size
                            add("$sc ${if (sc == 1) "season" else "seasons"}")
                        }
                    }
                    if (restMeta.isNotEmpty()) {
                        Text(
                            text = restMeta.joinToString("  |  "),
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(ElectricBlue, CyanAccent)
                            )
                        )
                        .clickable {
                            if (subject.isTvShow && viewModel.episodesList.isNotEmpty()) {
                                onSetDownloadSelectionMode(!isDownloadSelectionMode)
                                selectedDownloadEpisodes.clear()
                            } else {
                                onShowDownloadQualitySheet()
                            }
                        }
                        .testTag("portrait_download_pill"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Download",
                            tint = Color(0xFF031022),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isDownloadSelectionMode) "Selecting…" else "Download",
                            color = Color(0xFF031022),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                IconButton(
                    onClick = { viewModel.toggleFavorite(subject) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isFavWatch) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = if (isFavWatch) "In list" else "Add to list",
                        tint = if (isFavWatch) CyanAccent else Color.White,
                        modifier = Modifier.size(23.dp)
                    )
                }

                IconButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Watching ${subject.name} on DMXplay\nDownload DMXplay: https://www.dmxplay.site/"
                            )
                        }
                        context.startActivity(Intent.createChooser(send, "Share"))
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Text(
                text = "Resources",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 14.dp)
            ) {
                if (effectiveDetectors.isNotEmpty()) {
                    Button(
                        onClick = { onSetActiveSheet("language") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        val currentDub = viewModel.selectedResource?.name ?: effectiveDetectors.firstOrNull()?.name ?: if (viewModel.isAniFam) "Sub" else "Audio"
                        Text(
                            text = "$currentDub ▾",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                }

                if (subject.isTvShow && viewModel.seasonsList.isNotEmpty() && !viewModel.isAniFam) {
                    Button(
                        onClick = { onSetActiveSheet("season") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Season ${viewModel.selectedSeason.toString().padStart(2, '0')} ▾",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                }

                if (subject.id.startsWith("pikashow_") && playInfo.streamList.size > 1) {
                    val activeAudioLabel = (selectedStream?.quality ?: playInfo.streamList.firstOrNull()?.quality ?: "Audio")
                        .substringBefore(" • ")
                        .removePrefix("Auto (").removeSuffix(")")
                    Button(
                        onClick = { onSetActiveSheet("quality") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "$activeAudioLabel ▾",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }
                }

                if (viewModel.isAniFam) {
                    var showCreateW2GDialog by remember { mutableStateOf(false) }
                    var showAuthSheet by remember { mutableStateOf(false) }
                    var createdRoomCode by remember { mutableStateOf<String?>(null) }
                    var isCreatingW2G by remember { mutableStateOf(false) }

                    androidx.compose.runtime.LaunchedEffect(viewModel.isLoggedIn) {
                        if (viewModel.isLoggedIn) {
                            showAuthSheet = false
                        }
                    }

                    Button(
                        onClick = {
                            if (!viewModel.isLoggedIn) {
                                showAuthSheet = true
                                return@Button
                            }
                            if (viewModel.activeW2GRoom != null) {
                                Toast.makeText(context, "Already in Watch Party (${viewModel.activeW2GRoom?.public_id})", Toast.LENGTH_SHORT).show()
                            } else {
                                isCreatingW2G = true
                                viewModel.createW2GRoomForCurrentEpisode(
                                    onSuccess = { code ->
                                        isCreatingW2G = false
                                        createdRoomCode = code
                                        showCreateW2GDialog = true
                                    },
                                    onError = { err ->
                                        isCreatingW2G = false
                                        if (err == "AUTH_REQUIRED") {
                                            showAuthSheet = true
                                        } else if (err != "ACTIVE_ROOM_EXISTS") {
                                            Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (viewModel.activeW2GRoom != null) CinematicRed else Color(0xFF2D2D30)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        if (isCreatingW2G) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Groups,
                                contentDescription = "Watch Together",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (viewModel.activeW2GRoom != null) "In Party" else "W2G",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (showAuthSheet) {
                        androidx.compose.ui.window.Dialog(
                            onDismissRequest = { showAuthSheet = false },
                            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = ObsidianDark
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .padding(16.dp)
                                ) {
                                    AuthSheet(
                                        viewModel = viewModel,
                                        onDismiss = { showAuthSheet = false }
                                    )
                                }
                            }
                        }
                    }

                    if (showCreateW2GDialog && createdRoomCode != null) {
                        AlertDialog(
                            onDismissRequest = { showCreateW2GDialog = false },
                            containerColor = ObsidianCard,
                            title = {
                                Text(
                                    text = "Watch Party Created!",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            },
                            text = {
                                Column {
                                    Text(
                                        text = "Share this Room Code with your friends:",
                                        color = TextSecondary,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Surface(
                                        color = ObsidianDark,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = createdRoomCode!!,
                                                color = CinematicRed,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                                letterSpacing = 2.sp
                                            )
                                            IconButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                    val clip = android.content.ClipData.newPlainText("Room Code", createdRoomCode)
                                                    clipboard?.setPrimaryClip(clip)
                                                    Toast.makeText(context, "Room Code copied!", Toast.LENGTH_SHORT).show()
                                                }
                                            ) {
                                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = TextPrimary)
                                            }
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = { showCreateW2GDialog = false },
                                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                                ) {
                                    Text("Start Watching", fontWeight = FontWeight.Bold)
                                }
                            }
                        )
                    }

                    if (viewModel.showActiveRoomDialog && viewModel.activeExistingW2GRoom != null) {
                        val existing = viewModel.activeExistingW2GRoom!!
                        AlertDialog(
                            onDismissRequest = { viewModel.showActiveRoomDialog = false },
                            containerColor = ObsidianCard,
                            title = {
                                Text(
                                    text = "Active Watch Party Found",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "You already have an active room on the server. AniFam requires ending your previous room before creating a new one.",
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontSize = 13.sp
                                    )
                                    Surface(
                                        color = Color(0xFF1E1E24),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = existing.anime?.title ?: existing.name ?: "My Room",
                                                color = CinematicRed,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = "Episode ${existing.episode?.episodeNumber ?: 1} • Code: ${existing.public_id}",
                                                color = Color.White.copy(alpha = 0.6f),
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        viewModel.showActiveRoomDialog = false
                                        isCreatingW2G = true
                                        viewModel.endExistingAndCreateNewW2GRoom(
                                            existingRoomId = existing.public_id,
                                            onSuccess = { code ->
                                                isCreatingW2G = false
                                                createdRoomCode = code
                                                showCreateW2GDialog = true
                                            },
                                            onError = { err ->
                                                isCreatingW2G = false
                                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                                ) {
                                    Text("End Old & Create New")
                                }
                            },
                            dismissButton = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { viewModel.showActiveRoomDialog = false }
                                    ) {
                                        Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.showActiveRoomDialog = false
                                            viewModel.rejoinExistingW2GRoom(
                                                roomId = existing.public_id,
                                                onSuccess = {
                                                    Toast.makeText(context, "Rejoined party as host!", Toast.LENGTH_SHORT).show()
                                                },
                                                onError = { err ->
                                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2D2D30))
                                    ) {
                                        Text("Rejoin Room", color = Color.White)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            if (isDownloadSelectionMode && subject.isTvShow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val activeSeasonInfo = subject.seasonList.find { it.season == viewModel.selectedSeason }
                    val seasonResolutions = activeSeasonInfo?.resolutions?.takeIf { it.isNotEmpty() }?.sorted()?.map { "${it}p" }
                    val downloadQualities = if (viewModel.isAniFam) listOf("360p", "720p", "1080p") else (seasonResolutions ?: listOf("480p", "720p", "1080p"))

                    androidx.compose.runtime.LaunchedEffect(downloadQualities) {
                        if (downloadQualities.isNotEmpty() && !downloadQualities.any { it.equals(selectedDownloadQuality, ignoreCase = true) }) {
                            onSetSelectedDownloadQuality(downloadQualities.last())
                        }
                    }

                    downloadQualities.forEach { q ->
                        val isSelected = selectedDownloadQuality.equals(q, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0xFF115E59) else Color(0xFF26262A))
                                .then(
                                    if (isSelected) Modifier.border(1.dp, Color(0xFF2DD4BF), RoundedCornerShape(8.dp)) else Modifier
                                )
                                .clickable {
                                    if (!selectedDownloadQuality.equals(q, ignoreCase = true)) {
                                        onSetSelectedDownloadQuality(q)
                                        selectedDownloadEpisodes.clear()
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = q.uppercase(),
                                color = if (isSelected) Color(0xFF2DD4BF) else Color(0xFF9CA3AF),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            if (subject.isTvShow) {
                if (isDownloadSelectionMode && viewModel.episodesList.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Select Episodes (${selectedDownloadEpisodes.size})",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF3B1818))
                                .clickable {
                                    onSetDownloadSelectionMode(false)
                                    selectedDownloadEpisodes.clear()
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Cancel",
                                color = Color(0xFFEF4444),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (isDownloadSelectionMode) {
                    val activeSeasonInfo = subject.seasonList.find { it.season == viewModel.selectedSeason }
                    val currentResDigits = selectedDownloadQuality.filter { it.isDigit() }
                    val maxEpForQuality = activeSeasonInfo?.resolutionEpCounts?.get(currentResDigits) ?: activeSeasonInfo?.resolutionEpCounts?.get(selectedDownloadQuality.lowercase())
                    val availableEpisodesForQuality = androidx.compose.runtime.remember(viewModel.episodesList, selectedDownloadQuality, activeSeasonInfo) {
                        if (maxEpForQuality != null && maxEpForQuality > 0) {
                            viewModel.episodesList.filter { it.episodeNumber <= maxEpForQuality }
                        } else {
                            viewModel.episodesList
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
                    ) {
                        availableEpisodesForQuality.forEach { ep ->
                            val isSelected = selectedDownloadEpisodes.any { it.episodeId == ep.episodeId }
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isSelected) {
                                            selectedDownloadEpisodes.removeAll { it.episodeId == ep.episodeId }
                                        } else {
                                            selectedDownloadEpisodes.add(ep)
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) Color(0xFF271B1B) else Color(0xFF1E1E22)
                                ),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, CinematicRed) else null
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Episode ${ep.episodeNumber.toString().padStart(2, '0')}",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )

                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) CinematicRed else Color.Transparent)
                                            .then(
                                                if (!isSelected) {
                                                    Modifier.border(2.dp, Color(0xFF6B7280), CircleShape)
                                                } else {
                                                    Modifier
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Selected",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val allEpisodes = viewModel.episodesList
                    val pageSize = if (allEpisodes.size > 200) 100 else 50
                    val usePaging = allEpisodes.size > 50
                    val totalPages = if (usePaging) (allEpisodes.size + pageSize - 1) / pageSize else 1
                    var selectedEpPage by remember(subject.id, viewModel.selectedSeason, allEpisodes.size) {
                        val curIdx = allEpisodes.indexOfFirst { it.episodeId == viewModel.currentEpisode?.episodeId }
                        mutableStateOf(if (curIdx >= 0 && usePaging) curIdx / pageSize else 0)
                    }
                    androidx.compose.runtime.LaunchedEffect(viewModel.currentEpisode?.episodeId, allEpisodes.size) {
                        if (usePaging) {
                            val curIdx = allEpisodes.indexOfFirst { it.episodeId == viewModel.currentEpisode?.episodeId }
                            if (curIdx >= 0) {
                                selectedEpPage = curIdx / pageSize
                            }
                        }
                    }

                    if (usePaging) {
                        val rangeListState = androidx.compose.foundation.lazy.rememberLazyListState()
                        androidx.compose.runtime.LaunchedEffect(selectedEpPage) {
                            if (selectedEpPage in 0 until totalPages) {
                                rangeListState.animateScrollToItem(selectedEpPage)
                            }
                        }
                        LazyRow(
                            state = rangeListState,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            items(totalPages) { pageIdx ->
                                val start = pageIdx * pageSize
                                val end = minOf(start + pageSize, allEpisodes.size)
                                val firstNum = allEpisodes[start].episodeNumber
                                val lastNum = allEpisodes[end - 1].episodeNumber
                                val isSelectedPage = selectedEpPage == pageIdx
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelectedPage) Color(0xFF115E59) else Color(0xFF26262A))
                                        .then(
                                            if (isSelectedPage) Modifier.border(1.dp, Color(0xFF2DD4BF), RoundedCornerShape(8.dp)) else Modifier
                                        )
                                        .clickable { selectedEpPage = pageIdx }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$firstNum–$lastNum",
                                        color = if (isSelectedPage) Color(0xFF2DD4BF) else Color(0xFF9CA3AF),
                                        fontWeight = if (isSelectedPage) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    val safePage = selectedEpPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
                    val displayedEpisodes = if (usePaging) {
                        val start = safePage * pageSize
                        val end = minOf(start + pageSize, allEpisodes.size)
                        allEpisodes.subList(start, end)
                    } else {
                        allEpisodes
                    }
                    val historyEntries by viewModel.historyList.collectAsState()
                    val cleanSubIdForHistory = subject.id.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
                    val epProgressMap = remember(historyEntries, subject.id) {
                        val map = mutableMapOf<Pair<Int, Int>, Float>()
                        for (h in historyEntries) {
                            if (h.isTvShow && (h.subjectId == subject.id || h.subjectId == cleanSubIdForHistory || h.id.contains("_${cleanSubIdForHistory}_S"))) {
                                val frac = if (h.totalTime > 0L) (h.seeTime.toFloat() / h.totalTime.toFloat()).coerceIn(0f, 1f) else if (h.seeTime > 5000L) 0.25f else 0f
                                if (frac > 0f) {
                                    val key = Pair(h.season, h.episode)
                                    val prev = map[key] ?: 0f
                                    if (frac > prev) map[key] = frac
                                }
                            }
                        }
                        map
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp)
                    ) {
                        item {
                            Card(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(46.dp)
                                    .clickable { showAllEpisodesGrid = true },
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF222227))
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("All", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                        }
                        items(displayedEpisodes, key = { it.episodeId }) { ep ->
                            val isCurrentEp = viewModel.currentEpisode?.episodeId == ep.episodeId
                            val epProgress = epProgressMap[Pair(ep.seasonNumber, ep.episodeNumber)] ?: 0f
                            Card(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(46.dp)
                                    .clickable { viewModel.selectEpisode(ep) },
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrentEp) Color(0xFF115E59) else Color(0xFF222227)
                                )
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = ep.episodeNumber.toString().padStart(2, '0'),
                                        color = if (isCurrentEp) Color(0xFF2DD4BF) else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    if (!isCurrentEp && epProgress > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                                .fillMaxWidth(epProgress.coerceIn(0.18f, 1f))
                                                .height(2.5.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(if (epProgress >= 0.85f) Color(0xFF2DD4BF) else CinematicRed)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val filteredRecs = remember(viewModel.detailRecommendations, subject.id) {
                    viewModel.detailRecommendations.filter { rec ->
                        rec.id != subject.id && !rec.name.equals(subject.name, ignoreCase = true)
                    }
                }
                if (filteredRecs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "More Like This",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 24.dp)
                    ) {
                        items(filteredRecs, key = { it.id }) { recMovie ->
                            MovieGridItem(recMovie, titleMaxLines = 2) {
                                viewModel.playInfo = null
                                viewModel.selectSubject(recMovie)
                            }
                        }
                    }
                }
            }
        }
        if (isDownloadSelectionMode && subject.isTvShow) {
            Spacer(modifier = Modifier.height(92.dp))
        }
        Spacer(modifier = Modifier.navigationBarsPadding())
    }
}