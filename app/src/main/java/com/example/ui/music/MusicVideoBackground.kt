package com.example.ui.music

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.MusicLyrics
import com.example.data.model.MusicTrack
import com.example.ui.theme.CyanAccent
import kotlin.math.abs

/**
 * Muted, full-bleed TikTok-style 9:16 cover-cropped background video using YouTube IFrame API.
 * Mirrors the active audio track's play/pause state and position without duplicating audio output.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FullBleedMusicVideoBackground(
    videoId: String,
    isPlaying: Boolean,
    positionMs: Long,
    modifier: Modifier = Modifier
) {
    val safeId = remember(videoId) { videoId.replace(Regex("[^A-Za-z0-9_-]"), "") }
    val html = remember(safeId) {
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
          <meta name="referrer" content="strict-origin-when-cross-origin">
          <style>
            * { margin: 0; padding: 0; box-sizing: border-box; }
            html, body {
              width: 100%;
              height: 100%;
              overflow: hidden;
              background: #000;
            }
            /* Cover-scale 16:9 video to fill full 9:16 portrait screen like TikTok */
            #bg-wrap {
              position: fixed;
              inset: 0;
              overflow: hidden;
              pointer-events: none;
            }
            #dmx-bg-mv {
              position: absolute;
              top: 50%;
              left: 50%;
              width: 320vh;
              height: 180vh;
              min-width: 180vw;
              min-height: 105vh;
              transform: translate(-50%, -50%) scale(1.06);
              border: 0;
              pointer-events: none;
            }
          </style>
        </head>
        <body>
          <div id="bg-wrap">
            <div id="dmx-bg-mv"></div>
          </div>
          <script>
            var bgPlayer = null;
            var bgReady = false;
            window.onYouTubeIframeAPIReady = function() {
              bgPlayer = new YT.Player('dmx-bg-mv', {
                videoId: '$safeId',
                host: 'https://www.youtube-nocookie.com',
                playerVars: {
                  autoplay: 1,
                  mute: 1,
                  controls: 0,
                  disablekb: 1,
                  fs: 0,
                  playsinline: 1,
                  rel: 0,
                  modestbranding: 1,
                  loop: 1,
                  playlist: '$safeId',
                  enablejsapi: 1,
                  origin: 'https://dmxplay.site'
                },
                events: {
                  onReady: function(ev) {
                    bgReady = true;
                    try {
                      ev.target.mute();
                      ev.target.setPlaybackQuality('hd720');
                      ev.target.playVideo();
                    } catch (e) {}
                  }
                }
              });
            };
            window.dmxBgSyncPlay = function(playing) {
              if (!bgReady || !bgPlayer) return;
              try {
                bgPlayer.mute();
                if (playing) bgPlayer.playVideo(); else bgPlayer.pauseVideo();
              } catch (e) {}
            };
            window.dmxBgSyncSeek = function(sec) {
              if (!bgReady || !bgPlayer) return;
              try {
                var cur = bgPlayer.getCurrentTime ? (bgPlayer.getCurrentTime() || 0) : 0;
                if (Math.abs(cur - sec) > 2.8) {
                  bgPlayer.seekTo(sec, true);
                }
              } catch (e) {}
            };
          </script>
          <script src="https://www.youtube.com/iframe_api"></script>
        </body>
        </html>
        """.trimIndent()
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastSyncMs by remember(safeId) { mutableLongStateOf(-10_000L) }

    LaunchedEffect(isPlaying, webViewRef) {
        webViewRef?.evaluateJavascript("if(window.dmxBgSyncPlay){window.dmxBgSyncPlay($isPlaying);}", null)
    }

    LaunchedEffect(positionMs / 2500L, webViewRef) {
        if (abs(positionMs - lastSyncMs) > 2500L) {
            lastSyncMs = positionMs
            val sec = (positionMs.coerceAtLeast(0L) / 1000.0)
            webViewRef?.evaluateJavascript("if(window.dmxBgSyncSeek){window.dmxBgSyncSeek($sec);}", null)
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadDataWithBaseURL("https://dmxplay.site/", html, "text/html", "UTF-8", null)
                webViewRef = this
            }
        },
        onRelease = { view ->
            if (webViewRef === view) webViewRef = null
            view.destroy()
        }
    )
}

/**
 * Full-screen 9:16 animated synced lyrics overlay that fills the player after idle seconds
 * while the music video keeps playing full-bleed behind it. Tap anywhere to restore controls.
 */
@Composable
fun FullScreenLyrics916Overlay(
    track: MusicTrack,
    lyrics: MusicLyrics?,
    positionMs: Long,
    syncOffsetMs: Long,
    onSeekTo: (Long) -> Unit,
    onTapRevealControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val syncedLines = lyrics?.syncedLines.orEmpty()
    val plainLines = remember(lyrics?.plainText) {
        lyrics?.plainText?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
    }

    val activeIdx = remember(syncedLines, positionMs, syncOffsetMs) {
        if (syncedLines.isEmpty()) -1
        else {
            val effPos = (positionMs - syncOffsetMs).coerceAtLeast(0L)
            syncedLines.indexOfLast { it.timeMs <= effPos }.coerceAtLeast(0)
        }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.62f),
                        0.30f to Color(0xFF040914).copy(alpha = 0.44f),
                        0.70f to Color(0xFF040914).copy(alpha = 0.56f),
                        1.0f to Color.Black.copy(alpha = 0.80f)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapRevealControls
            )
            .testTag("music_fullscreen_lyrics_916")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = track.title.uppercase(),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist} • Tap anywhere for controls",
                color = CyanAccent.copy(alpha = 0.88f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(20.dp))

            when {
                syncedLines.isNotEmpty() -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(vertical = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(syncedLines, key = { idx, line -> "${line.timeMs}_$idx" }) { idx, line ->
                            val isActive = idx == activeIdx
                            val isNear = abs(idx - activeIdx) == 1
                            val scale by animateFloatAsState(
                                targetValue = if (isActive) 1.12f else if (isNear) 0.98f else 0.92f,
                                animationSpec = tween(280),
                                label = "lyric_scale"
                            )
                            val alpha by animateFloatAsState(
                                targetValue = when {
                                    isActive -> 1f
                                    isNear -> 0.62f
                                    else -> 0.34f
                                },
                                animationSpec = tween(280),
                                label = "lyric_alpha"
                            )
                            Text(
                                text = line.text.ifBlank { "♪" },
                                color = if (isActive) Color.White else CyanAccent.copy(alpha = 0.90f),
                                fontSize = if (isActive) 24.sp else 19.sp,
                                lineHeight = if (isActive) 31.sp else 26.sp,
                                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .alpha(alpha)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSeekTo((line.timeMs + syncOffsetMs).coerceAtLeast(0L)) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                plainLines.isNotEmpty() -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(vertical = 48.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(plainLines) { _, line ->
                            Text(
                                text = line,
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "♪",
                                color = CyanAccent,
                                fontSize = 48.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = track.artist,
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}
