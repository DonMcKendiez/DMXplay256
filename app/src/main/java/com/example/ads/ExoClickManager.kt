package com.example.ads

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Log
import android.util.Xml
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.ElectricBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full ExoClick Ad Network Kit replacing Google AdMob.
 *
 * Configure Zone IDs in the AI Studio Secrets panel (backed by .env.example & BuildConfig):
 *   - EXOCLICK_BANNER_ZONE_ID
 *   - EXOCLICK_NATIVE_ZONE_ID
 *   - EXOCLICK_INTERSTITIAL_ZONE_ID
 *   - EXOCLICK_REWARDED_ZONE_ID
 *   - EXOCLICK_VAST_ZONE_ID
 *   - EXOCLICK_FOOTER_ZONE_ID
 *
 * Google Play Compliance Reminder:
 *   Ensure all ExoClick zones are configured strictly for mainstream / family-safe creatives
 *   (no adult, gambling, or deceptive redirects) and disclose ad measurement in Data Safety.
 */
object ExoClickManager {
    private const val TAG = "ExoClickManager"
    private const val PROVIDER_JS_URL = "https://a.magsrv.com/ad-provider.js"
    private const val VAST_ENDPOINT = "https://s.magsrv.com/v1/vast.php"
    private const val INTERSTITIAL_COOLDOWN_MS = 180_000L // 3 min policy-safe cap

    val bannerZoneId: String get() = sanitizeZone(BuildConfig.EXOCLICK_BANNER_ZONE_ID)
    val nativeZoneId: String get() = sanitizeZone(BuildConfig.EXOCLICK_NATIVE_ZONE_ID)
    val interstitialZoneId: String get() = sanitizeZone(BuildConfig.EXOCLICK_INTERSTITIAL_ZONE_ID)
    val rewardedZoneId: String get() = sanitizeZone(BuildConfig.EXOCLICK_REWARDED_ZONE_ID)
    val vastZoneId: String get() = sanitizeZone(BuildConfig.EXOCLICK_VAST_ZONE_ID)
    val footerZoneId: String get() = sanitizeZone(BuildConfig.EXOCLICK_FOOTER_ZONE_ID)

    private val initialized = AtomicBoolean(false)
    private var lastInterstitialShownAtMs: Long = 0L

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    // Active Compose overlay state driven by static callbacks (compatible with existing callers)
    private var _interstitialRequest = mutableStateOf<InterstitialRequest?>(null)
    val interstitialRequest get() = _interstitialRequest

    private var _rewardedRequest = mutableStateOf<RewardedRequest?>(null)
    val rewardedRequest get() = _rewardedRequest

    data class InterstitialRequest(
        val zoneId: String,
        val onFinished: () -> Unit
    )

    data class RewardedRequest(
        val zoneId: String,
        val onRewardEarned: () -> Unit,
        val onDismissedWithoutReward: () -> Unit
    )

    data class VastAdData(
        val mediaUrl: String,
        val clickThroughUrl: String = "",
        val impressionUrls: List<String> = emptyList(),
        val durationSeconds: Int = 15
    )

    private fun sanitizeZone(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("NOT_CONFIGURED", ignoreCase = true)) return ""
        return clean.takeIf { it.all { ch -> ch.isDigit() } }.orEmpty()
    }

    fun isConfigured(zoneId: String): Boolean = zoneId.isNotBlank()

    fun hasAnyConfiguredZone(): Boolean = listOf(
        bannerZoneId, nativeZoneId, interstitialZoneId, rewardedZoneId, vastZoneId, footerZoneId
    ).any { it.isNotBlank() }

    fun initialize(context: Context) {
        if (initialized.getAndSet(true)) return
        Log.d(
            TAG,
            "ExoClick initialized | banner=${isConfigured(bannerZoneId)} " +
                "native=${isConfigured(nativeZoneId)} interstitial=${isConfigured(interstitialZoneId)} " +
                "rewarded=${isConfigured(rewardedZoneId)} vast=${isConfigured(vastZoneId)} " +
                "footer=${isConfigured(footerZoneId)}"
        )
    }

    fun preloadRewarded(context: Context) {
        // ExoClick zones load dynamically on demand via WebView / VAST XML
    }

    fun preloadInterstitial(context: Context) {
        // ExoClick zones load dynamically on demand via WebView
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onAdUnavailable: (String) -> Unit
    ) {
        val zone = rewardedZoneId.ifBlank { interstitialZoneId }
        if (!isConfigured(zone)) {
            onAdUnavailable("ExoClick rewarded zone ID is not configured in Secrets yet.")
            return
        }
        _rewardedRequest.value = RewardedRequest(
            zoneId = zone,
            onRewardEarned = {
                _rewardedRequest.value = null
                onRewardEarned()
            },
            onDismissedWithoutReward = {
                _rewardedRequest.value = null
                onDismissedWithoutReward()
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onUnavailableOrFailed: () -> Unit
    ) {
        showRewardedAd(
            activity = activity,
            onRewardEarned = onRewardEarned,
            onDismissedWithoutReward = onUnavailableOrFailed,
            onAdUnavailable = { onUnavailableOrFailed() }
        )
    }

    fun showInterstitialAd(
        activity: Activity,
        onFinished: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        val zone = interstitialZoneId
        val now = System.currentTimeMillis()
        if (!isConfigured(zone) || (now - lastInterstitialShownAtMs) < INTERSTITIAL_COOLDOWN_MS) {
            onUnavailable()
            return
        }
        lastInterstitialShownAtMs = now
        _interstitialRequest.value = InterstitialRequest(
            zoneId = zone,
            onFinished = {
                _interstitialRequest.value = null
                onFinished()
            }
        )
    }

    fun dismissInterstitial() {
        val req = _interstitialRequest.value
        _interstitialRequest.value = null
        req?.onFinished?.invoke()
    }

    fun dismissRewarded(earned: Boolean) {
        val req = _rewardedRequest.value
        _rewardedRequest.value = null
        if (earned) req?.onRewardEarned?.invoke() else req?.onDismissedWithoutReward?.invoke()
    }

    /**
     * Fetches and parses an ExoClick VAST XML pre-roll ad tag for video players.
     */
    suspend fun fetchVastPreRoll(zoneOverride: String? = null): VastAdData? = withContext(Dispatchers.IO) {
        val zone = sanitizeZone(zoneOverride ?: vastZoneId)
        if (!isConfigured(zone)) return@withContext null
        try {
            val url = "$VAST_ENDPOINT?idzone=$zone"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                .build()
            val xmlBody = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.string().orEmpty()
            }
            if (xmlBody.isBlank()) return@withContext null
            parseVastXml(xmlBody)
        } catch (e: Exception) {
            Log.w(TAG, "VAST fetch failed: ${e.message}")
            null
        }
    }

    fun fireTrackingUrls(urls: List<String>) {
        if (urls.isEmpty()) return
        Thread {
            urls.forEach { url ->
                try {
                    if (url.startsWith("http")) {
                        httpClient.newCall(Request.Builder().url(url).build()).execute().close()
                    }
                } catch (_: Exception) {}
            }
        }.start()
    }

    private fun parseVastXml(xml: String): VastAdData? {
        return try {
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            var currentTag = ""
            var mediaUrl = ""
            var clickThrough = ""
            val impressions = mutableListOf<String>()
            var durationSec = 15

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> currentTag = parser.name ?: ""
                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when {
                                currentTag.equals("MediaFile", ignoreCase = true) && mediaUrl.isBlank() && text.startsWith("http") -> {
                                    mediaUrl = text
                                }
                                currentTag.equals("ClickThrough", ignoreCase = true) && clickThrough.isBlank() && text.startsWith("http") -> {
                                    clickThrough = text
                                }
                                currentTag.equals("Impression", ignoreCase = true) && text.startsWith("http") -> {
                                    impressions.add(text)
                                }
                                currentTag.equals("Duration", ignoreCase = true) -> {
                                    durationSec = parseDurationToSeconds(text)
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> currentTag = ""
                }
                event = parser.next()
            }
            if (mediaUrl.isBlank()) null else VastAdData(mediaUrl, clickThrough, impressions, durationSec)
        } catch (e: Exception) {
            Log.w(TAG, "VAST XML parse error: ${e.message}")
            null
        }
    }

    private fun parseDurationToSeconds(raw: String): Int {
        val parts = raw.split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).coerceIn(5, 60)
            2 -> (parts[0] * 60 + parts[1]).coerceIn(5, 60)
            else -> 15
        }
    }

    fun buildZoneHtml(zoneId: String, className: String = "eas6a97888e"): String {
        val safeZone = sanitizeZone(zoneId)
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
              <style>
                * { box-sizing: border-box; margin: 0; padding: 0; }
                html, body { background: transparent; overflow: hidden; display: flex; align-items: center; justify-content: center; width: 100%; height: 100%; }
                ins { display: block; margin: 0 auto; max-width: 100%; }
              </style>
            </head>
            <body>
              <script async type="application/javascript" src="$PROVIDER_JS_URL"></script>
              <ins class="$className" data-zoneid="$safeZone"></ins>
              <script>(AdProvider = window.AdProvider || []).push({"serve": {}});</script>
            </body>
            </html>
        """.trimIndent()
    }

    fun openExternalClick(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExoClickZoneWebView(
    zoneId: String,
    heightDp: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val html = remember(zoneId) { ExoClickManager.buildZoneHtml(zoneId) }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.mediaPlaybackRequiresUserGesture = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString().orEmpty()
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            // Never allow ad clicks to hijack app navigation; open externally
                            if (!url.contains("magsrv.com") && !url.contains("exoclick.com")) {
                                ExoClickManager.openExternalClick(context, url)
                                return true
                            }
                        }
                        return false
                    }
                }
                loadDataWithBaseURL("https://dmxplay.site/", html, "text/html", "UTF-8", null)
            }
        }
    )
}

@Composable
fun ExoClickBannerView(
    isPremium: Boolean,
    modifier: Modifier = Modifier,
    zoneOverride: String? = null,
    heightDp: Int = 56
) {
    if (isPremium) return
    val zone = remember(zoneOverride) {
        if (!zoneOverride.isNullOrBlank()) zoneOverride else ExoClickManager.bannerZoneId
    }
    if (!ExoClickManager.isConfigured(zone)) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A1426))
            .border(1.dp, ElectricBlue.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
    ) {
        ExoClickZoneWebView(zoneId = zone, heightDp = heightDp)
        Text(
            text = "AD",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.72f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun ExoClickFooterBanner(
    isPremium: Boolean,
    modifier: Modifier = Modifier
) {
    val zone = ExoClickManager.footerZoneId.ifBlank { ExoClickManager.bannerZoneId }
    ExoClickBannerView(
        isPremium = isPremium,
        modifier = modifier,
        zoneOverride = zone,
        heightDp = 52
    )
}

@Composable
fun ExoClickNativeCard(
    isPremium: Boolean,
    modifier: Modifier = Modifier
) {
    if (isPremium) return
    val zone = ExoClickManager.nativeZoneId
    if (!ExoClickManager.isConfigured(zone)) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0B162C),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sponsored",
                    color = ElectricBlue.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            ExoClickZoneWebView(zoneId = zone, heightDp = 110)
        }
    }
}

/**
 * Mount once at the root of the Compose hierarchy so ExoClick interstitial and rewarded
 * overlays render cleanly with policy-safe close delays.
 */
@Composable
fun ExoClickOverlayHost() {
    val interstitial = ExoClickManager.interstitialRequest.value
    val rewarded = ExoClickManager.rewardedRequest.value

    if (interstitial != null) {
        var secondsLeft by remember(interstitial) { mutableIntStateOf(3) }
        LaunchedEffect(interstitial) {
            while (secondsLeft > 0) {
                delay(1000)
                secondsLeft--
            }
        }
        Dialog(
            onDismissRequest = { if (secondsLeft <= 0) ExoClickManager.dismissInterstitial() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF0050A14))
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sponsored",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (secondsLeft > 0) {
                        Text(
                            text = "Close in ${secondsLeft}s",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    } else {
                        IconButton(onClick = { ExoClickManager.dismissInterstitial() }) {
                            Icon(
                                imageVector = SmoothIcons.Close,
                                contentDescription = "Close ad",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0B162C))
                ) {
                    ExoClickZoneWebView(zoneId = interstitial.zoneId, heightDp = 320)
                }
            }
        }
    }

    if (rewarded != null) {
        var secondsLeft by remember(rewarded) { mutableIntStateOf(5) }
        LaunchedEffect(rewarded) {
            while (secondsLeft > 0) {
                delay(1000)
                secondsLeft--
            }
        }
        Dialog(
            onDismissRequest = { if (secondsLeft <= 0) ExoClickManager.dismissRewarded(true) },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF5050A14))
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (secondsLeft > 0) "Reward in ${secondsLeft}s" else "Reward unlocked",
                        color = if (secondsLeft > 0) Color.White.copy(alpha = 0.8f) else ElectricBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { ExoClickManager.dismissRewarded(earned = secondsLeft <= 0) }
                    ) {
                        Icon(
                            imageVector = SmoothIcons.Close,
                            contentDescription = "Close rewarded ad",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0B162C))
                ) {
                    ExoClickZoneWebView(zoneId = rewarded.zoneId, heightDp = 320)
                }
                Button(
                    onClick = { ExoClickManager.dismissRewarded(earned = true) },
                    enabled = secondsLeft <= 0,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricBlue,
                        disabledContainerColor = Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                ) {
                    if (secondsLeft > 0) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Please wait ${secondsLeft}s", color = Color.White, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("Claim Reward & Continue", color = Color(0xFF031020), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
