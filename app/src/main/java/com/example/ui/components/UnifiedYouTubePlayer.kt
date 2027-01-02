package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import com.example.data.repository.RewardsRepository
import com.example.downloads.SmartDownloadManager
import com.example.ui.icons.SmoothIcons
import com.example.ui.screens.MediaFormatPickerSheet
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val QUALITY_OPTIONS_ORDER = listOf(
    "auto" to "Auto",
    "hd1080" to "1080p HD",
    "hd720" to "720p HD",
    "large" to "480p",
    "medium" to "360p",
    "small" to "240p",
    "tiny" to "144p"
)

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

private fun sanitizeVideoId(raw: String): String =
    raw.replace(Regex("[^A-Za-z0-9_-]"), "").take(11)

private fun qualityLabel(code: String): String =
    QUALITY_OPTIONS_ORDER.firstOrNull { it.first == code }?.second ?: code.uppercase(Locale.US)

/**
 * Unified Snaptube-style YouTube embed player matching DMXplay's obsidian-blue chrome.
 *
 * Hardens against YouTube Error 153 using loadDataWithBaseURL("https://dmxplay.site/"),
 * strict-origin-when-cross-origin referrer policy, youtube-nocookie host, and bounded
 * automatic video-ID re-lookup on errors 100 / 101 / 150 / 153.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun UnifiedYouTubePlayer(
    initialVideoId: String,
    title: String,
    subtitle: String,
    thumbnailUrl: String,
    badgeLabel: String = "VIDEO",
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSwitchToAudioOnly: (videoId: String, title: String, subtitle: String, thumbnail: String, positionMs: Long) -> Unit,
    onVideoIdReplaced: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeVideoId by remember(initialVideoId) { mutableStateOf(sanitizeVideoId(initialVideoId)) }
    var activeTitle by remember(initialVideoId, title) { mutableStateOf(title) }
    var activeSubtitle by remember(initialVideoId, subtitle) { mutableStateOf(subtitle) }
    var activeThumb by remember(initialVideoId, thumbnailUrl) { mutableStateOf(thumbnailUrl) }

    var isReady by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedFraction by remember { mutableFloatStateOf(0f) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPreviewMs by remember { mutableLongStateOf(0L) }

    var selectedQuality by remember { mutableStateOf("auto") }
    var availableQualities by remember { mutableStateOf<List<String>>(listOf("auto")) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    var controlsVisible by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var isMiniMode by remember { mutableStateOf(false) }
    var autoPlayNext by remember { mutableStateOf(true) }
    var skipFeedback by remember { mutableStateOf<String?>(null) }

    var showQualitySpeedSheet by remember { mutableStateOf(false) }
    var showUpNextSheet by remember { mutableStateOf(false) }
    var showFormatPicker by remember { mutableStateOf(false) }

    var errorCode by remember { mutableStateOf<Int?>(null) }
    var isRecovering by remember { mutableStateOf(false) }
    var triedIds by remember(initialVideoId) { mutableStateOf(setOf(sanitizeVideoId(initialVideoId))) }
    var triedAltHost by remember(initialVideoId) { mutableStateOf(false) }
    var triedMidStreamRetry by remember(initialVideoId) { mutableStateOf(false) }
    var lastHealthyPosSec by remember(initialVideoId) { mutableDoubleStateOf(0.0) }
    var webViewGeneration by remember(initialVideoId) { mutableIntStateOf(0) }
    var recoveryMessage by remember(initialVideoId) { mutableStateOf<String?>(null) }

    var upNextQueue by remember(initialVideoId) { mutableStateOf<List<YouTubeSearchResult>>(emptyList()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }

    val execJs: (String) -> Unit = { script ->
        webViewRef?.evaluateJavascript(script, null)
    }

    val loadQueueVideo: (YouTubeSearchResult) -> Unit = { item ->
        val cleanId = sanitizeVideoId(item.videoId)
        if (cleanId.length == 11) {
            errorCode = null
            recoveryMessage = null
            triedAltHost = false
            triedMidStreamRetry = false
            lastHealthyPosSec = 0.0
            isBuffering = true
            isPlaying = true
            positionMs = 0L
            durationMs = 0L
            activeVideoId = cleanId
            activeTitle = item.title
            activeSubtitle = item.channel.ifBlank { activeSubtitle }
            activeThumb = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(cleanId) }
            triedIds = setOf(cleanId)
            onVideoIdReplaced(cleanId)
            execJs("if(window.dmxYtLoad){window.dmxYtLoad('$cleanId', 0);}")
            showUpNextSheet = false
        }
    }

    val performRelookup: () -> Unit = {
        val cleanedTitle = activeTitle
            .replace(Regex("""(?i)\|.*$"""), " ")
            .replace(Regex("""(?i)\b(official video|full nigerian movie|full nollywood movie|latest \d{4})\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val searchTitle = cleanedTitle.ifBlank { activeTitle.trim() }
        val hint = activeSubtitle.trim().take(60)
        val resumeAt = lastHealthyPosSec.toInt().coerceAtLeast(0)
        if (searchTitle.isNotBlank() && !isRecovering) {
            isRecovering = true
            recoveryMessage = "Switching to a playable copy…"
            scope.launch {
                val query = listOf(searchTitle, hint).filter { it.isNotBlank() }.joinToString(" ")
                val matches = YouTubeMediaExtractor.searchYouTubeVideos(query = query, limit = 10)
                    .ifEmpty { YouTubeMediaExtractor.searchYouTubeVideos(query = searchTitle, limit = 10) }
                val replacement = matches.firstOrNull { !triedIds.contains(sanitizeVideoId(it.videoId)) }
                isRecovering = false
                if (replacement != null) {
                    val nextId = sanitizeVideoId(replacement.videoId)
                    triedIds = triedIds + nextId
                    triedAltHost = false
                    triedMidStreamRetry = false
                    errorCode = null
                    isBuffering = true
                    activeVideoId = nextId
                    onVideoIdReplaced(nextId)
                    recoveryMessage = null
                    Toast.makeText(context, "Switched to playable upload", Toast.LENGTH_SHORT).show()
                    execJs("if(window.dmxYtLoad){window.dmxYtLoad('$nextId', $resumeAt);}")
                } else {
                    recoveryMessage = "Stream restricted by uploader. Try Audio Mode or open on YouTube."
                }
            }
        } else if (searchTitle.isBlank()) {
            recoveryMessage = "Playback restricted by uploader. Open on YouTube."
        }
    }

    // Fetch related Up-Next queue automatically
    LaunchedEffect(activeVideoId) {
        val q = listOf(activeTitle, activeSubtitle).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (q.isNotBlank()) {
            val results = YouTubeMediaExtractor.searchYouTubeVideos(query = q, limit = 10)
            upNextQueue = results.filter { sanitizeVideoId(it.videoId) != activeVideoId }
        }
    }

    // Auto-recover mid-stream errors (2, 5) & embed rejections (100, 101, 150, 152, 153) while preserving position
    LaunchedEffect(errorCode, activeVideoId) {
        val code = errorCode ?: return@LaunchedEffect
        val resumeSec = lastHealthyPosSec.toInt().coerceAtLeast(0)
        when {
            (code == 2 || code == 5) && !triedMidStreamRetry -> {
                triedMidStreamRetry = true
                errorCode = null
                isBuffering = true
                recoveryMessage = "Resuming stream…"
                execJs("if(window.dmxYtSwitchHost){window.dmxYtSwitchHost('https://www.youtube.com', '$activeVideoId', $resumeSec);}")
            }
            (code == 2 || code == 5 || code == 101 || code == 150 || code == 152 || code == 153) && !triedAltHost -> {
                triedAltHost = true
                errorCode = null
                isBuffering = true
                recoveryMessage = "Switching embed mirror…"
                execJs("if(window.dmxYtSwitchHost){window.dmxYtSwitchHost('https://www.youtube-nocookie.com', '$activeVideoId', $resumeSec);}")
            }
            (code == 2 || code == 5 || code == 100 || code == 101 || code == 150 || code == 152 || code == 153) && triedIds.size < 4 -> {
                performRelookup()
            }
        }
    }

    // Auto-hide controls after 3.2 seconds when actively playing
    LaunchedEffect(controlsVisible, isPlaying, interactionTick, controlsLocked, showQualitySpeedSheet, showUpNextSheet) {
        if (controlsVisible && isPlaying && !isBuffering && !controlsLocked && !showQualitySpeedSheet && !showUpNextSheet && errorCode == null) {
            delay(3200L)
            controlsVisible = false
        }
    }

    // Brief double-tap skip indicator fade
    LaunchedEffect(skipFeedback) {
        if (skipFeedback != null) {
            delay(750L)
            skipFeedback = null
        }
    }

    // Watch & Earn rewards ticker (1 min per tick while actively playing)
    LaunchedEffect(activeVideoId, isPlaying, errorCode) {
        if (!isPlaying || errorCode != null) return@LaunchedEffect
        while (true) {
            delay(60_000L)
            RewardsRepository.recordWatchMinutes(context, 1)
        }
    }

    val safeInitId = remember(initialVideoId) { sanitizeVideoId(initialVideoId) }
    val ytHtml = remember(safeInitId) {
        """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <meta name="referrer" content="strict-origin-when-cross-origin">
          <style>
            html, body { margin:0; padding:0; width:100%; height:100%; background:#060B16; overflow:hidden; }
            #dmx-yt-player { position:fixed; inset:0; width:100%; height:100%; border:0; pointer-events:none; }
          </style>
        </head>
        <body>
          <div id="dmx-yt-player"></div>
          <script>
            var p = null;
            var ready = false;
            var timer = null;
            function startPoll() {
              if (timer) clearInterval(timer);
              timer = setInterval(function() {
                if (!ready || !p || !window.DmxYtUnifiedBridge) return;
                try {
                  var t = p.getCurrentTime ? (p.getCurrentTime() || 0) : 0;
                  var d = p.getDuration ? (p.getDuration() || 0) : 0;
                  var b = p.getVideoLoadedFraction ? (p.getVideoLoadedFraction() || 0) : 0;
                  window.DmxYtUnifiedBridge.onProgress(t, d, b);
                  if (p.getAvailableQualityLevels) {
                    var q = p.getAvailableQualityLevels() || [];
                    if (q.length > 0) window.DmxYtUnifiedBridge.onQualities(q.join(','));
                  }
                } catch (e) {}
              }, 350);
            }
            function buildPlayer(hostUrl, vid, startSec) {
              if (p && p.destroy) { try { p.destroy(); } catch (e) {} }
              ready = false;
              var holder = document.getElementById('dmx-yt-player');
              if (!holder) {
                holder = document.createElement('div');
                holder.id = 'dmx-yt-player';
                document.body.appendChild(holder);
              }
              var pVars = {
                autoplay: 1,
                controls: 0,
                disablekb: 1,
                fs: 0,
                playsinline: 1,
                rel: 0,
                iv_load_policy: 3,
                enablejsapi: 1,
                origin: 'https://dmxplay.site',
                widget_referrer: 'https://dmxplay.site/'
              };
              var sec = Math.floor(startSec || 0);
              if (sec > 0) pVars.start = sec;
              p = new YT.Player('dmx-yt-player', {
                videoId: vid,
                host: hostUrl,
                playerVars: pVars,
                events: {
                  onReady: function(ev) {
                    ready = true;
                    startPoll();
                    try {
                      if (sec > 0) ev.target.seekTo(sec, true);
                      ev.target.playVideo();
                    } catch (e) {}
                    if (window.DmxYtUnifiedBridge) window.DmxYtUnifiedBridge.onReady();
                  },
                  onStateChange: function(ev) {
                    if (window.DmxYtUnifiedBridge) window.DmxYtUnifiedBridge.onState(ev.data);
                  },
                  onError: function(ev) {
                    var parsedCode = parseInt(ev.data, 10);
                    if (isNaN(parsedCode)) parsedCode = 153;
                    if (window.DmxYtUnifiedBridge) window.DmxYtUnifiedBridge.onError(parsedCode);
                  }
                }
              });
            }
            window.onYouTubeIframeAPIReady = function() {
              buildPlayer('https://www.youtube.com', '$safeInitId', 0);
            };
            window.dmxYtSwitchHost = function(hostUrl, id, startSec) {
              try {
                if (window.YT && window.YT.Player) {
                  buildPlayer(hostUrl || 'https://www.youtube-nocookie.com', id || '$safeInitId', startSec || 0);
                } else {
                  var s = document.createElement('script');
                  s.src = 'https://www.youtube.com/iframe_api';
                  document.head.appendChild(s);
                }
              } catch (e) {}
            };
            window.dmxYtLoad = function(id, startSec) {
              if (!ready || !p) return;
              try { p.loadVideoById({ videoId: id, startSeconds: Math.floor(startSec || 0) }); } catch (e) {}
            };
            window.dmxYtPlay = function() { if (ready && p) try { p.playVideo(); } catch (e) {} };
            window.dmxYtPause = function() { if (ready && p) try { p.pauseVideo(); } catch (e) {} };
            window.dmxYtSeek = function(sec) { if (ready && p) try { p.seekTo(sec, true); } catch (e) {} };
            window.dmxYtMute = function(m) { if (ready && p) try { if (m) p.mute(); else p.unMute(); } catch (e) {} };
            window.dmxYtSpeed = function(r) { if (ready && p) try { p.setPlaybackRate(r); } catch (e) {} };
            window.dmxYtQuality = function(q) { if (ready && p) try { p.setPlaybackQuality(q); } catch (e) {} };
          </script>
          <script src="https://www.youtube.com/iframe_api"></script>
        </body>
        </html>
        """.trimIndent()
    }

    val bridge = remember(safeInitId) {
        object {
            @JavascriptInterface
            fun onReady() {
                scope.launch(Dispatchers.Main) {
                    isReady = true
                    isBuffering = false
                    execJs("if(window.dmxYtSpeed){window.dmxYtSpeed($playbackSpeed);}")
                }
            }

            @JavascriptInterface
            fun onState(code: Int) {
                scope.launch(Dispatchers.Main) {
                    when (code) {
                        1 -> { // PLAYING
                            isPlaying = true
                            isBuffering = false
                            errorCode = null
                        }
                        2 -> { // PAUSED
                            isPlaying = false
                            isBuffering = false
                        }
                        3 -> { // BUFFERING
                            isBuffering = true
                        }
                        0 -> { // ENDED
                            isPlaying = false
                            isBuffering = false
                            if (autoPlayNext && upNextQueue.isNotEmpty()) {
                                loadQueueVideo(upNextQueue.first())
                            }
                        }
                        -1, 5 -> isBuffering = false
                    }
                }
            }

            @JavascriptInterface
            fun onProgress(curSec: Double, durSec: Double, loaded: Double) {
                scope.launch(Dispatchers.Main) {
                    if (curSec > 0.5 && curSec.isFinite()) {
                        lastHealthyPosSec = curSec
                    }
                    if (!isSeeking) {
                        positionMs = (curSec.coerceAtLeast(0.0) * 1000.0).toLong()
                    }
                    durationMs = (durSec.coerceAtLeast(0.0) * 1000.0).toLong()
                    bufferedFraction = loaded.toFloat().coerceIn(0f, 1f)
                }
            }

            @JavascriptInterface
            fun onQualities(csv: String) {
                val parsed = csv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                if (parsed.isNotEmpty()) {
                    scope.launch(Dispatchers.Main) {
                        val merged = (listOf("auto") + parsed).distinct()
                        if (merged != availableQualities) availableQualities = merged
                    }
                }
            }

            @JavascriptInterface
            fun onError(code: Int) {
                scope.launch(Dispatchers.Main) {
                    isBuffering = false
                    isPlaying = false
                    errorCode = code
                }
            }
        }
    }

    Box(
        modifier = modifier
            .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            .background(ObsidianDark)
            .testTag("unified_yt_player")
    ) {
        // Hardened WebView IFrame Host (recreated safely on render-process crashes)
        key(webViewGeneration) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                scope.launch(Dispatchers.Main) {
                                    isBuffering = true
                                    recoveryMessage = "Recovering video engine…"
                                    webViewGeneration++
                                }
                                return true
                            }
                        }
                        addJavascriptInterface(bridge, "DmxYtUnifiedBridge")
                        setBackgroundColor(AndroidColor.parseColor("#060B16"))
                        tag = safeInitId
                        loadDataWithBaseURL("https://dmxplay.site/", ytHtml, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                },
                update = { webView ->
                    webViewRef = webView
                },
                onRelease = { webView ->
                    if (webViewRef === webView) webViewRef = null
                    webView.removeJavascriptInterface("DmxYtUnifiedBridge")
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.destroy()
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isMiniMode) {
            // Snaptube-style docked floating Mini Player card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianDark.copy(alpha = 0.88f))
                    .padding(12.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isMiniMode = false; controlsVisible = true }
                        .testTag("yt_mini_player_card")
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AsyncImage(
                            model = activeThumb.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(activeVideoId) },
                            contentDescription = activeTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 74.dp, height = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(activeTitle, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(activeSubtitle.ifBlank { badgeLabel }, color = CyanAccent, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(
                            onClick = {
                                val next = !isPlaying
                                isPlaying = next
                                execJs(if (next) "if(window.dmxYtPlay)window.dmxYtPlay();" else "if(window.dmxYtPause)window.dmxYtPause();")
                            },
                            modifier = Modifier.testTag("yt_mini_play_toggle")
                        ) {
                            Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play or pause", tint = Color.White)
                        }
                        if (upNextQueue.isNotEmpty()) {
                            IconButton(
                                onClick = { loadQueueVideo(upNextQueue.first()) },
                                modifier = Modifier.testTag("yt_mini_next")
                            ) {
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next video", tint = CyanAccent)
                            }
                        }
                        IconButton(
                            onClick = { isMiniMode = false; controlsVisible = true },
                            modifier = Modifier.testTag("yt_mini_expand")
                        ) {
                            Icon(Icons.Filled.OpenInFull, contentDescription = "Expand player", tint = Color.White)
                        }
                    }
                }
            }
        } else {
            // Transparent Gesture Catcher (single-tap toggle controls, double-tap ±10s skip)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(controlsLocked, durationMs, positionMs) {
                        detectTapGestures(
                            onTap = {
                                if (!controlsLocked) {
                                    controlsVisible = !controlsVisible
                                    interactionTick++
                                } else {
                                    controlsVisible = true
                                }
                            },
                            onDoubleTap = { offset ->
                                if (controlsLocked) return@detectTapGestures
                                val skipBack = offset.x < (size.width / 2f)
                                val deltaMs = if (skipBack) -10_000L else 10_000L
                                val target = (positionMs + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(positionMs))
                                positionMs = target
                                execJs("if(window.dmxYtSeek)window.dmxYtSeek(${target / 1000.0});")
                                skipFeedback = if (skipBack) "« 10s" else "10s »"
                                interactionTick++
                            }
                        )
                    }
            )

            // Double-tap skip visual pill
            AnimatedVisibility(
                visible = skipFeedback != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ObsidianCard.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, CyanAccent)
                ) {
                    Text(
                        text = skipFeedback.orEmpty(),
                        color = CyanAccent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                }
            }

            // Real buffering spinner
            if (isBuffering && errorCode == null && !isRecovering) {
                CircularProgressIndicator(
                    color = CyanAccent,
                    strokeWidth = 3.dp,
                    modifier = Modifier
                        .size(38.dp)
                        .align(Alignment.Center)
                )
            }

            // Locked mode minimal unlock pill
            if (controlsLocked) {
                IconButton(
                    onClick = { controlsLocked = false; controlsVisible = true; interactionTick++ },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .background(ObsidianCard.copy(alpha = 0.85f), CircleShape)
                        .testTag("yt_unlock_button")
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = "Unlock player controls", tint = CyanAccent)
                }
            } else {
                // DMXplay Obsidian-Blue Custom Controls Overlay
                AnimatedVisibility(
                    visible = controlsVisible && errorCode == null && !isRecovering,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top gradient bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(ObsidianDark.copy(alpha = 0.88f), Color.Transparent)
                                    )
                                )
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("trailer_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PlayingEqualizerBars(
                                        isPlaying = isPlaying,
                                        color = Color.White,
                                        barWidth = 2.5.dp,
                                        maxBarHeight = 12.dp
                                    )
                                    Text(
                                        text = activeTitle,
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.White.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (activeSubtitle.isNotBlank()) {
                                    Text(activeSubtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            IconButton(
                                onClick = {
                                    isMiniMode = true
                                    interactionTick++
                                },
                                modifier = Modifier.testTag("yt_mini_mode_button")
                            ) {
                                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Mini floating player", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = {
                                    execJs("if(window.dmxYtPause)window.dmxYtPause();")
                                    isPlaying = false
                                    onSwitchToAudioOnly(
                                        activeVideoId,
                                        activeTitle,
                                        activeSubtitle.ifBlank { "YouTube Audio" },
                                        activeThumb.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(activeVideoId) },
                                        positionMs
                                    )
                                },
                                modifier = Modifier.testTag("yt_audio_only_button")
                            ) {
                                Icon(Icons.Rounded.Headphones, contentDescription = "Switch to audio-only mode", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { controlsLocked = true; controlsVisible = false },
                                modifier = Modifier.testTag("yt_lock_button")
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Lock controls", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = onToggleFullscreen,
                                modifier = Modifier.testTag("trailer_fullscreen_button")
                            ) {
                                Icon(
                                    if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = "Toggle fullscreen",
                                    tint = Color.White
                                )
                            }
                        }

                        // Center transport controls (pure white Material Rounded icons)
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    val t = (positionMs - 10_000L).coerceAtLeast(0L)
                                    positionMs = t
                                    execJs("if(window.dmxYtSeek)window.dmxYtSeek(${t / 1000.0});")
                                    interactionTick++
                                },
                                modifier = Modifier
                                    .background(ObsidianDark.copy(alpha = 0.55f), CircleShape)
                                    .testTag("yt_rewind_10s")
                            ) {
                                Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White, modifier = Modifier.size(26.dp))
                            }

                            IconButton(
                                onClick = {
                                    val next = !isPlaying
                                    isPlaying = next
                                    execJs(if (next) "if(window.dmxYtPlay)window.dmxYtPlay();" else "if(window.dmxYtPause)window.dmxYtPause();")
                                    interactionTick++
                                },
                                modifier = Modifier
                                    .size(58.dp)
                                    .background(ElectricBlue.copy(alpha = 0.92f), CircleShape)
                                    .testTag("yt_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    val t = (positionMs + 10_000L).coerceAtMost(durationMs.coerceAtLeast(positionMs + 10_000L))
                                    positionMs = t
                                    execJs("if(window.dmxYtSeek)window.dmxYtSeek(${t / 1000.0});")
                                    interactionTick++
                                },
                                modifier = Modifier
                                    .background(ObsidianDark.copy(alpha = 0.55f), CircleShape)
                                    .testTag("yt_forward_10s")
                            ) {
                                Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                        }

                        // Bottom gradient scrub bar + Snaptube quick pills
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, ObsidianDark.copy(alpha = 0.92f))
                                    )
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            val displayPos = if (isSeeking) seekPreviewMs else positionMs
                            val sliderValue = if (durationMs > 0L) (displayPos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

                            Box(modifier = Modifier.fillMaxWidth().height(26.dp), contentAlignment = Alignment.Center) {
                                // Buffered track hint behind slider
                                LinearProgressIndicator(
                                    progress = { bufferedFraction },
                                    color = CyanAccent.copy(alpha = 0.35f),
                                    trackColor = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                                )
                                Slider(
                                    value = sliderValue,
                                    onValueChange = { frac ->
                                        isSeeking = true
                                        seekPreviewMs = (frac * durationMs.toFloat()).toLong()
                                        interactionTick++
                                    },
                                    onValueChangeFinished = {
                                        val commit = seekPreviewMs
                                        positionMs = commit
                                        isSeeking = false
                                        execJs("if(window.dmxYtSeek)window.dmxYtSeek(${commit / 1000.0});")
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = CyanAccent,
                                        activeTrackColor = CyanAccent,
                                        inactiveTrackColor = Color.Transparent
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("yt_seekbar")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${formatPlayerTime(displayPos)} / ${formatPlayerTime(durationMs)}",
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 2.dp, end = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        val next = !isMuted
                                        isMuted = next
                                        execJs("if(window.dmxYtMute)window.dmxYtMute($next);")
                                        interactionTick++
                                    },
                                    modifier = Modifier.testTag("yt_mute_button")
                                ) {
                                    Icon(
                                        if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (isMuted) "Unmute" else "Mute",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                // Quality & Speed pill (white Material Rounded)
                                TextButton(
                                    onClick = { showQualitySpeedSheet = true; interactionTick++ },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("yt_quality_speed_button"),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${qualityLabel(selectedQuality)} • ${if (playbackSpeed == 1.0f) "1x" else "${playbackSpeed}x"}",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                // One-tap Download pill
                                IconButton(
                                    onClick = { showFormatPicker = true; interactionTick++ },
                                    modifier = Modifier.testTag("yt_download_button")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = "Download MP3 or video", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                                // Up-Next Queue pill
                                IconButton(
                                    onClick = { showUpNextSheet = true; interactionTick++ },
                                    modifier = Modifier.testTag("yt_up_next_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Up next queue", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Self-Healing Error Recovery Overlay
            if (isRecovering || errorCode != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianDark.copy(alpha = 0.9f))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isRecovering) {
                            CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        } else {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(36.dp))
                        }
                        Text(
                            text = recoveryMessage ?: "Playback issue (Error ${errorCode ?: 153})",
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        if (!isRecovering) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = performRelookup,
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("yt_relookup_button")
                                ) {
                                    Text("Retry Lookup", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$activeVideoId"))
                                            )
                                        }
                                    },
                                    border = BorderStroke(1.dp, CyanAccent),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("yt_open_external_button")
                                ) {
                                    Text("Open YouTube", color = CyanAccent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Quality & Playback Speed Bottom Sheet
    if (showQualitySpeedSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQualitySpeedSheet = false },
            containerColor = ObsidianCard,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Playback Quality & Speed", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)

                Text("Video Quality", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val offered = QUALITY_OPTIONS_ORDER.filter { (code, _) -> code == "auto" || availableQualities.contains(code) || code == "hd720" || code == "medium" }
                    offered.take(4).forEach { (code, label) ->
                        val active = selectedQuality == code
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedQuality = code
                                execJs("if(window.dmxYtQuality)window.dmxYtQuality('$code');")
                                Toast.makeText(context, "Quality set to $label", Toast.LENGTH_SHORT).show()
                            },
                            label = { Text(label, fontSize = 11.5.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Text("Playback Speed", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SPEED_OPTIONS.forEach { spd ->
                        val active = playbackSpeed == spd
                        FilterChip(
                            selected = active,
                            onClick = {
                                playbackSpeed = spd
                                execJs("if(window.dmxYtSpeed)window.dmxYtSpeed($spd);")
                                Toast.makeText(context, "Speed set to ${spd}x", Toast.LENGTH_SHORT).show()
                            },
                            label = { Text(if (spd == 1.0f) "1x" else "${spd}x", fontSize = 11.sp) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    // Up-Next Queue Sheet
    if (showUpNextSheet) {
        ModalBottomSheet(
            onDismissRequest = { showUpNextSheet = false },
            containerColor = ObsidianCard,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Up Next", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Auto-play", color = TextSecondary, fontSize = 12.sp)
                        Switch(checked = autoPlayNext, onCheckedChange = { autoPlayNext = it })
                    }
                }

                if (upNextQueue.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("Searching related videos…", color = TextSecondary, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(upNextQueue, key = { it.videoId }) { item ->
                            Surface(
                                onClick = { loadQueueVideo(item) },
                                shape = RoundedCornerShape(14.dp),
                                color = SapphireElevated,
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(item.videoId) },
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(width = 88.dp, height = 50.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(item.channel.ifBlank { item.durationText }, color = CyanAccent, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(SmoothIcons.Play, contentDescription = "Play ${item.title}", tint = CyanAccent, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // One-tap Download Format Sheet (reuses Cobalt + yt-dlp engine)
    if (showFormatPicker) {
        MediaFormatPickerSheet(
            title = activeTitle,
            subtitle = activeSubtitle.ifBlank { "DMXplay YouTube" },
            thumbnailUrl = activeThumb.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(activeVideoId) },
            onSelectFormat = { fmt ->
                SmartDownloadManager.enqueueDownload(
                    context = context,
                    videoId = activeVideoId,
                    title = activeTitle,
                    subtitle = activeSubtitle.ifBlank { "YouTube" },
                    sourceUrl = "https://www.youtube.com/watch?v=$activeVideoId",
                    thumbnailUrl = activeThumb.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(activeVideoId) },
                    format = fmt
                )
                Toast.makeText(context, "Queued $activeTitle (${fmt.label})", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showFormatPicker = false }
        )
    }
}
