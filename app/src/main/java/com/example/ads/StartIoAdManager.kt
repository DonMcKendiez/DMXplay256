package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.Gravity
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.example.data.preferences.PreferencesManager
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.ObsidianCard
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.ads.banner.BannerListener
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Start.io (formerly StartApp) Native Android Ad Manager.
 *
 * Security:
 * - Never hardcodes the Start.io App ID in tracked source files.
 * - Reads BuildConfig.STARTAPP_APP_ID populated from the untracked `.env` file / AI Studio Secrets panel.
 * - Gracefully no-ops when STARTAPP_APP_ID is blank or "NOT_CONFIGURED".
 */
object StartIoAdManager {
    private const val TAG = "StartIoAdManager"
    private const val INTERSTITIAL_COOLDOWN_MS = 90_000L // 90 seconds between interstitials

    /** Custom UA token appended to in-app WebViews so dmxplay.site disables ExoClick web ads inside the app. */
    const val ANDROID_WEBVIEW_UA_TOKEN = "DMXplayAndroidApp"

    private val initialized = AtomicBoolean(false)
    private var lastInterstitialShownAtMs: Long = 0L

    private val _isReady = mutableStateOf(false)
    val isReady: Boolean get() = _isReady.value

    val appId: String
        get() {
            val raw = BuildConfig.STARTAPP_APP_ID.trim()
            return if (raw.isBlank() || raw.equals("NOT_CONFIGURED", ignoreCase = true)) "" else raw
        }

    fun isConfigured(): Boolean = appId.isNotBlank()

    fun isTestModeEnabled(context: Context): Boolean {
        val prefs = PreferencesManager(context)
        val envDefault = BuildConfig.DEBUG || BuildConfig.STARTAPP_TEST_MODE.equals("true", ignoreCase = true)
        return prefs.startIoTestModeOverride ?: envDefault
    }

    fun setTestMode(context: Context, enabled: Boolean) {
        PreferencesManager(context).startIoTestModeOverride = enabled
        runCatching {
            StartAppSDK.setTestAdsEnabled(enabled)
        }.onFailure {
            Log.w(TAG, "Unable to toggle Start.io test ads: ${it.message}")
        }
    }

    fun initialize(context: Context) {
        if (initialized.get()) return
        val id = appId
        if (id.isBlank()) {
            Log.i(TAG, "Start.io App ID not configured in .env / Secrets panel; native ads remain inactive.")
            return
        }
        if (!initialized.compareAndSet(false, true)) return
        runCatching {
            val testMode = isTestModeEnabled(context)
            StartAppSDK.setTestAdsEnabled(testMode)
            StartAppSDK.initParams(context.applicationContext, id)
                .setReturnAdsEnabled(false) // Prevent disruptive splash return ads
                .init()
            _isReady.value = true
            Log.i(TAG, "Start.io initialized (testMode=$testMode)")
        }.onFailure { err ->
            initialized.set(false)
            _isReady.value = false
            Log.w(TAG, "Start.io initialization failed: ${err.message}")
        }
    }

    /**
     * Shows a Start.io Interstitial at natural transition points (e.g., before starting a download
     * or switching into video playback) while enforcing a strict cooldown timer so users are never spammed.
     */
    fun showInterstitialIfReady(
        context: Context,
        isPremium: Boolean = false,
        reason: String = "transition",
        onContinue: () -> Unit = {}
    ) {
        if (isPremium || !isConfigured() || !_isReady.value) {
            onContinue()
            return
        }
        val now = System.currentTimeMillis()
        if ((now - lastInterstitialShownAtMs) < INTERSTITIAL_COOLDOWN_MS) {
            onContinue()
            return
        }
        val activity = context as? Activity
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onContinue()
            return
        }
        lastInterstitialShownAtMs = now
        runCatching {
            val ad = StartAppAd(activity)
            val shown = ad.showAd()
            Log.d(TAG, "Start.io interstitial ($reason) shown=$shown")
        }.onFailure {
            Log.w(TAG, "Start.io interstitial failed ($reason): ${it.message}")
        }
        onContinue()
    }
}

/**
 * Clean native Start.io bottom Banner slot placed outside any WebView so it never covers navigation.
 * Renders nothing for Premium users or when STARTAPP_APP_ID is not yet configured.
 */
@Composable
fun StartIoBannerView(
    isPremium: Boolean,
    modifier: Modifier = Modifier
) {
    if (isPremium || !StartIoAdManager.isConfigured() || !StartIoAdManager.isReady) return
    val context = LocalContext.current
    var adLoaded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (adLoaded) {
                    Modifier
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianCard)
                        .border(0.8.dp, BorderGlow.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .height(54.dp)
                } else {
                    Modifier.height(0.dp)
                }
            )
            .testTag("startio_banner_slot"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    val banner = Banner(ctx, object : BannerListener {
                        override fun onReceiveAd(banner: android.view.View?) {
                            adLoaded = true
                        }

                        override fun onFailedToReceiveAd(banner: android.view.View?) {
                            adLoaded = false
                        }

                        override fun onImpression(banner: android.view.View?) {}
                        override fun onClick(banner: android.view.View?) {}
                    })
                    val lp = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                    addView(banner, lp)
                }
            }
        )
        if (adLoaded) {
            Text(
                text = "AD",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
