package com.example.music

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Background YouTube IFrame API controller wired directly to the
 * existing DMXplay audio player UI. Plays the exact selected YouTube Music
 * videoId with zero cross-provider mismatch, anti-throttling window visibility,
 * and automatic dual-host failover (youtube-nocookie.com -> www.youtube.com).
 */
object YouTubeAudioBridge {
    interface Listener {
        fun onReady()
        fun onStateChanged(isPlaying: Boolean, isBuffering: Boolean, ended: Boolean)
        fun onProgress(positionMs: Long, durationMs: Long)
        fun onError(code: Int)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var isPlayerReady = false
    private var pendingVideoId: String? = null
    private var pendingAutoPlay: Boolean = true
    private var activeHostIndex: Int = 0
    @Volatile
    internal var keepAliveInBackground: Boolean = false
    private val embedHosts = listOf(
        "https://www.youtube-nocookie.com",
        "https://www.youtube.com"
    )
    var listener: Listener? = null

    private fun runJs(script: String) {
        mainHandler.post {
            try {
                webView?.evaluateJavascript(script, null)
            } catch (_: Exception) {}
        }
    }

    internal fun attach(view: WebView) {
        webView = view
    }

    internal fun detach(view: WebView) {
        if (webView === view) {
            webView = null
            isPlayerReady = false
            keepAliveInBackground = false
        }
    }

    fun switchHostAndReload(): Boolean {
        val nextIndex = activeHostIndex + 1
        if (nextIndex >= embedHosts.size) return false
        activeHostIndex = nextIndex
        isPlayerReady = false
        val targetView = webView ?: return false
        val baseOrigin = if (activeHostIndex == 1) "https://www.youtube.com/" else "https://dmxplay.site/"
        mainHandler.post {
            try {
                targetView.loadDataWithBaseURL(
                    baseOrigin,
                    buildBridgeHtml(embedHosts[activeHostIndex]),
                    "text/html",
                    "UTF-8",
                    null
                )
            } catch (_: Exception) {}
        }
        return true
    }

    fun resetHostPreference() {
        activeHostIndex = 0
    }

    fun loadExactVideoId(videoId: String, autoPlay: Boolean = true) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return
        pendingVideoId = cleanId
        pendingAutoPlay = autoPlay
        keepAliveInBackground = autoPlay
        if (!isPlayerReady) return
        val safeId = cleanId.replace("'", "")
        runJs("if(window.dmxYtLoad){window.dmxYtLoad('$safeId', ${if (autoPlay) "true" else "false"});}")
    }

    fun play() {
        keepAliveInBackground = true
        runJs("if(window.dmxYtPlay){window.dmxYtPlay();}")
    }

    fun pause() {
        keepAliveInBackground = false
        runJs("if(window.dmxYtPause){window.dmxYtPause();}")
    }

    fun stop() {
        pendingVideoId = null
        keepAliveInBackground = false
        runJs("if(window.dmxYtStop){window.dmxYtStop();}")
    }

    fun seekToMs(ms: Long) {
        val sec = (ms.coerceAtLeast(0L) / 1000.0)
        runJs("if(window.dmxYtSeek){window.dmxYtSeek($sec);}")
    }

    fun setVolume(volume0To100: Int) {
        val v = volume0To100.coerceIn(0, 100)
        runJs("if(window.dmxYtVol){window.dmxYtVol($v);}")
    }

    internal fun notifyReady() {
        isPlayerReady = true
        mainHandler.post { listener?.onReady() }
        val vid = pendingVideoId
        if (!vid.isNullOrBlank()) {
            loadExactVideoId(vid, pendingAutoPlay)
        }
    }

    internal fun notifyState(stateCode: Int) {
        // YT.PlayerState: -1 unstarted, 0 ended, 1 playing, 2 paused, 3 buffering, 5 cued
        val isPlaying = stateCode == 1
        val isBuffering = stateCode == 3
        val ended = stateCode == 0
        if (isPlaying || isBuffering) keepAliveInBackground = true
        else if (ended) keepAliveInBackground = false
        mainHandler.post { listener?.onStateChanged(isPlaying, isBuffering, ended) }
    }

    internal fun notifyProgress(currentSec: Double, durationSec: Double) {
        val posMs = (currentSec.coerceAtLeast(0.0) * 1000.0).toLong()
        val durMs = (durationSec.coerceAtLeast(0.0) * 1000.0).toLong()
        mainHandler.post { listener?.onProgress(posMs, durMs) }
    }

    internal fun notifyError(code: Int) {
        mainHandler.post { listener?.onError(code) }
    }

    internal fun buildBridgeHtml(host: String = embedHosts[0]): String {
        val originUrl = if (host.contains("youtube-nocookie")) "https://dmxplay.site" else "https://www.youtube.com"
        return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <meta name="referrer" content="strict-origin-when-cross-origin">
          <style>
            html, body { margin: 0; padding: 0; background: #000; width: 200px; height: 200px; overflow: hidden; }
          </style>
        </head>
        <body>
          <div id="dmx-yt-audio"></div>
          <script>
            var ytPlayer = null;
            var ytReady = false;
            var progressTimer = null;

            function startPolling() {
              if (progressTimer) clearInterval(progressTimer);
              progressTimer = setInterval(function() {
                if (ytReady && ytPlayer && typeof ytPlayer.getCurrentTime === 'function') {
                  try {
                    var t = ytPlayer.getCurrentTime() || 0;
                    var d = ytPlayer.getDuration() || 0;
                    AndroidYtBridge.onProgress(t, d);
                  } catch (e) {}
                }
              }, 350);
            }

            window.onYouTubeIframeAPIReady = function() {
              ytPlayer = new YT.Player('dmx-yt-audio', {
                height: '200',
                width: '200',
                host: '$host',
                playerVars: {
                  autoplay: 1,
                  controls: 0,
                  disablekb: 1,
                  fs: 0,
                  playsinline: 1,
                  rel: 0,
                  modestbranding: 1,
                  enablejsapi: 1,
                  origin: '$originUrl',
                  widget_referrer: 'https://dmxplay.site/'
                },
                events: {
                  onReady: function() {
                    ytReady = true;
                    startPolling();
                    AndroidYtBridge.onReady();
                  },
                  onStateChange: function(ev) {
                    AndroidYtBridge.onState(ev.data);
                  },
                  onError: function(ev) {
                    AndroidYtBridge.onError(ev.data || 0);
                  }
                }
              });
            };

            window.dmxYtLoad = function(videoId, autoPlay) {
              if (!ytReady || !ytPlayer) return;
              try {
                if (autoPlay) {
                  ytPlayer.loadVideoById({ videoId: videoId, startSeconds: 0 });
                  setTimeout(function() {
                    try {
                      if (ytPlayer.getPlayerState && ytPlayer.getPlayerState() === -1) {
                        ytPlayer.playVideo();
                      }
                    } catch (e) {}
                  }, 1200);
                } else {
                  ytPlayer.cueVideoById({ videoId: videoId, startSeconds: 0 });
                }
              } catch (e) {}
            };
            window.dmxYtPlay = function() {
              if (ytReady && ytPlayer) try { ytPlayer.playVideo(); } catch (e) {}
            };
            window.dmxYtPause = function() {
              if (ytReady && ytPlayer) try { ytPlayer.pauseVideo(); } catch (e) {}
            };
            window.dmxYtStop = function() {
              if (ytReady && ytPlayer) try { ytPlayer.stopVideo(); } catch (e) {}
            };
            window.dmxYtSeek = function(sec) {
              if (ytReady && ytPlayer) try { ytPlayer.seekTo(sec, true); } catch (e) {}
            };
            window.dmxYtVol = function(v) {
              if (ytReady && ytPlayer) try { ytPlayer.setVolume(v); } catch (e) {}
            };
          </script>
          <script src="https://www.youtube.com/iframe_api"></script>
        </body>
        </html>
        """.trimIndent()
    }
}

private class BackgroundSafeAudioWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility != View.GONE && YouTubeAudioBridge.keepAliveInBackground) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }
}

private class YtBridgeJsInterface {
    @JavascriptInterface
    fun onReady() {
        YouTubeAudioBridge.notifyReady()
    }

    @JavascriptInterface
    fun onState(stateCode: Int) {
        YouTubeAudioBridge.notifyState(stateCode)
    }

    @JavascriptInterface
    fun onProgress(currentSec: Double, durationSec: Double) {
        YouTubeAudioBridge.notifyProgress(currentSec, durationSec)
    }

    @JavascriptInterface
    fun onError(code: Int) {
        YouTubeAudioBridge.notifyError(code)
    }
}

/**
 * Mount once at the root of MovieBoxApp. Keeps a non-zero-alpha, background-safe
 * WebView inside the composition tree so YouTube Music audio plays reliably
 * behind the existing audio UI without Chromium background throttling.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun YouTubeAudioBridgeHost() {
    var createdWebView: WebView? = null
    AndroidView(
        modifier = Modifier
            .size(2.dp)
            .alpha(0.02f),
        factory = { ctx ->
            BackgroundSafeAudioWebView(ctx).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                addJavascriptInterface(YtBridgeJsInterface(), "AndroidYtBridge")
                loadDataWithBaseURL(
                    "https://dmxplay.site/",
                    YouTubeAudioBridge.buildBridgeHtml(),
                    "text/html",
                    "UTF-8",
                    null
                )
                YouTubeAudioBridge.attach(this)
                createdWebView = this
            }
        },
        onRelease = { view ->
            YouTubeAudioBridge.detach(view)
            view.destroy()
        }
    )
    DisposableEffect(Unit) {
        onDispose {
            createdWebView?.let { YouTubeAudioBridge.detach(it) }
        }
    }
}
