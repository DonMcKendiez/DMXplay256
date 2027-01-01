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
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.preferences.PreferencesManager
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.ObsidianCard
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Google AdMob Native Android Ad Manager.
 *
 * Configuration:
 * - Reads BuildConfig.ADMOB_* values populated from the AI Studio Secrets panel / `.env`.
 * - Falls back automatically to Google's official sample/test Ad Unit IDs whenever a real ID is
 *   missing ("NOT_CONFIGURED") or Test Ads mode is enabled, so the app never crashes or risks
 *   invalid traffic during development.
 */
object AdMobManager {
    private const val TAG = "AdMobManager"
    private const val INTERSTITIAL_COOLDOWN_MS = 90_000L

    // Official Google AdMob test IDs (safe for development & unconfigured builds)
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    private const val TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
    private const val TEST_INTERSTITIAL_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"
    private const val TEST_REWARDED_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    /** Custom UA token appended to in-app WebViews so dmxplay.site disables web ads inside the app. */
    const val ANDROID_WEBVIEW_UA_TOKEN = "DMXplayAndroidApp"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val initialized = AtomicBoolean(false)
    private val isLoadingInterstitial = AtomicBoolean(false)
    private val isLoadingRewarded = AtomicBoolean(false)

    private var cachedInterstitial: InterstitialAd? = null
    private var cachedRewarded: RewardedAd? = null
    private var lastInterstitialShownAtMs: Long = 0L

    private val _isReady = mutableStateOf(false)
    val isReady: Boolean get() = _isReady.value

    private val APP_ID_REGEX = Regex("^ca-app-pub-\\d+~\\d+$")
    private val UNIT_ID_REGEX = Regex("^ca-app-pub-\\d+/\\d+$")

    private fun sanitizeAdId(raw: String?, isAppId: Boolean = false): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("NOT_CONFIGURED", ignoreCase = true)) return ""
        val regex = if (isAppId) APP_ID_REGEX else UNIT_ID_REGEX
        return if (regex.matches(clean)) clean else ""
    }

    val appId: String
        get() = sanitizeAdId(
            runCatching { BuildConfig.ADMOB_APP_ID }.getOrDefault(""),
            isAppId = true
        )

    fun hasRealAppId(): Boolean = appId.isNotBlank() && appId != TEST_APP_ID

    fun hasRealUnitIds(): Boolean {
        return sanitizeAdId(BuildConfig.ADMOB_BANNER_UNIT_ID).isNotBlank() ||
            sanitizeAdId(BuildConfig.ADMOB_INTERSTITIAL_UNIT_ID).isNotBlank() ||
            sanitizeAdId(BuildConfig.ADMOB_REWARDED_UNIT_ID).isNotBlank()
    }

    fun isConfigured(): Boolean = hasRealAppId() || hasRealUnitIds()

    fun isTestModeEnabled(context: Context): Boolean {
        val prefs = PreferencesManager(context)
        val envDefault = BuildConfig.DEBUG || BuildConfig.ADMOB_TEST_MODE.equals("true", ignoreCase = true)
        return prefs.adMobTestModeOverride ?: envDefault
    }

    fun setTestMode(context: Context, enabled: Boolean) {
        PreferencesManager(context).adMobTestModeOverride = enabled
        // Clear cached ads so subsequent loads use the updated unit ID selection
        cachedInterstitial = null
        cachedRewarded = null
        if (_isReady.value) {
            preloadInterstitial(context)
            preloadRewarded(context)
        }
    }

    fun resolveBannerUnitId(context: Context): String {
        if (isTestModeEnabled(context)) return TEST_BANNER_UNIT_ID
        return sanitizeAdId(BuildConfig.ADMOB_BANNER_UNIT_ID).ifBlank { TEST_BANNER_UNIT_ID }
    }

    fun resolveInterstitialUnitId(context: Context): String {
        if (isTestModeEnabled(context)) return TEST_INTERSTITIAL_UNIT_ID
        return sanitizeAdId(BuildConfig.ADMOB_INTERSTITIAL_UNIT_ID).ifBlank { TEST_INTERSTITIAL_UNIT_ID }
    }

    fun resolveRewardedUnitId(context: Context): String {
        if (isTestModeEnabled(context)) return TEST_REWARDED_UNIT_ID
        return sanitizeAdId(BuildConfig.ADMOB_REWARDED_UNIT_ID).ifBlank { TEST_REWARDED_UNIT_ID }
    }

    fun initialize(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        // Initialize MobileAds on a background thread as recommended by Google
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                MobileAds.initialize(appContext) {
                    scope.launch {
                        _isReady.value = true
                        Log.i(
                            TAG,
                            "AdMob initialized (realConfig=${isConfigured()}, testMode=${isTestModeEnabled(appContext)})"
                        )
                        val isPremium = runCatching {
                            PreferencesManager(appContext).isPremiumUnlocked()
                        }.getOrDefault(false)
                        if (!isPremium) {
                            preloadInterstitial(appContext)
                            preloadRewarded(appContext)
                        }
                    }
                }
            }.onFailure { err ->
                initialized.set(false)
                _isReady.value = false
                Log.w(TAG, "AdMob initialization failed: ${err.message}")
            }
        }
    }

    fun preloadInterstitial(context: Context) {
        if (cachedInterstitial != null || !isLoadingInterstitial.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val isPremium = runCatching {
            PreferencesManager(appContext).isPremiumUnlocked()
        }.getOrDefault(false)
        if (isPremium) {
            isLoadingInterstitial.set(false)
            return
        }
        val unitId = resolveInterstitialUnitId(appContext)
        scope.launch {
            InterstitialAd.load(
                appContext,
                unitId,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        cachedInterstitial = ad
                        isLoadingInterstitial.set(false)
                        Log.d(TAG, "Interstitial preloaded ($unitId)")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        cachedInterstitial = null
                        isLoadingInterstitial.set(false)
                        Log.w(TAG, "Interstitial failed to load: ${error.message}")
                    }
                }
            )
        }
    }

    fun preloadRewarded(context: Context) {
        if (cachedRewarded != null || !isLoadingRewarded.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val unitId = resolveRewardedUnitId(appContext)
        scope.launch {
            RewardedAd.load(
                appContext,
                unitId,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        cachedRewarded = ad
                        isLoadingRewarded.set(false)
                        Log.d(TAG, "Rewarded ad preloaded ($unitId)")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        cachedRewarded = null
                        isLoadingRewarded.set(false)
                        Log.w(TAG, "Rewarded ad failed to load: ${error.message}")
                    }
                }
            )
        }
    }

    /**
     * Shows a preloaded AdMob Interstitial at natural transition points while enforcing a
     * strict cooldown timer. Always calls [onContinue] so playback/navigation never hangs.
     */
    fun showInterstitialIfReady(
        context: Context,
        isPremium: Boolean = false,
        reason: String = "transition",
        onContinue: () -> Unit = {}
    ) {
        if (isPremium || !_isReady.value) {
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
        val ad = cachedInterstitial
        if (ad == null) {
            preloadInterstitial(activity)
            onContinue()
            return
        }
        cachedInterstitial = null
        lastInterstitialShownAtMs = now
        val resumed = AtomicBoolean(false)
        val finishOnce = {
            if (resumed.compareAndSet(false, true)) {
                preloadInterstitial(activity)
                onContinue()
            }
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                finishOnce()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "Interstitial failed to show ($reason): ${adError.message}")
                finishOnce()
            }
        }
        runCatching {
            ad.show(activity)
        }.onFailure { err ->
            Log.w(TAG, "Interstitial show threw ($reason): ${err.message}")
            finishOnce()
        }
    }

    fun showInterstitialAd(
        activity: Activity,
        onFinished: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        val now = System.currentTimeMillis()
        if (!_isReady.value || (now - lastInterstitialShownAtMs) < INTERSTITIAL_COOLDOWN_MS) {
            onUnavailable()
            return
        }
        val ad = cachedInterstitial
        if (ad == null) {
            preloadInterstitial(activity)
            onUnavailable()
            return
        }
        cachedInterstitial = null
        lastInterstitialShownAtMs = now
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(activity)
                onFinished()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "Interstitial show failed: ${adError.message}")
                preloadInterstitial(activity)
                onUnavailable()
            }
        }
        runCatching {
            ad.show(activity)
        }.onFailure {
            preloadInterstitial(activity)
            onUnavailable()
        }
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onAdUnavailable: (String) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onAdUnavailable("Unable to open ad right now.")
            return
        }
        val cached = cachedRewarded
        if (cached != null) {
            cachedRewarded = null
            presentRewardedAd(activity, cached, onRewardEarned, onDismissedWithoutReward, onAdUnavailable)
            return
        }
        // Attempt an immediate on-demand load so the user doesn't have to tap twice
        val unitId = resolveRewardedUnitId(activity)
        RewardedAd.load(
            activity,
            unitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    if (activity.isFinishing || activity.isDestroyed) {
                        cachedRewarded = ad
                        return
                    }
                    presentRewardedAd(activity, ad, onRewardEarned, onDismissedWithoutReward, onAdUnavailable)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.w(TAG, "On-demand rewarded load failed: ${error.message}")
                    onAdUnavailable("Ad isn't ready right now. Please try again in a moment.")
                }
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

    private fun presentRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        onRewardEarned: () -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onAdUnavailable: (String) -> Unit
    ) {
        var rewardEarned = false
        val finished = AtomicBoolean(false)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadRewarded(activity)
                if (finished.compareAndSet(false, true)) {
                    if (rewardEarned) onRewardEarned() else onDismissedWithoutReward()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "Rewarded ad failed to show: ${adError.message}")
                preloadRewarded(activity)
                if (finished.compareAndSet(false, true)) {
                    onAdUnavailable("Unable to play ad right now. Please try again.")
                }
            }
        }
        runCatching {
            ad.show(activity) {
                rewardEarned = true
            }
        }.onFailure { err ->
            Log.w(TAG, "Rewarded ad show threw: ${err.message}")
            preloadRewarded(activity)
            if (finished.compareAndSet(false, true)) {
                onAdUnavailable("Unable to play ad right now. Please try again.")
            }
        }
    }
}

/**
 * Native Google AdMob bottom/inline Banner slot.
 * Renders nothing for Premium users and smoothly collapses to 0.dp until an ad fills.
 */
@Composable
fun AdMobBannerView(
    isPremium: Boolean,
    modifier: Modifier = Modifier
) {
    if (isPremium || !AdMobManager.isReady) return
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val unitId = remember(context) { AdMobManager.resolveBannerUnitId(context) }
    var adLoaded by remember(unitId) { mutableStateOf(false) }

    val adView = remember(context, unitId) {
        AdView(context).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = unitId
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    adLoaded = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    adLoaded = false
                    Log.d("AdMobBannerView", "Banner failed to load: ${error.message}")
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }

    DisposableEffect(lifecycleOwner, adView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> adView.resume()
                Lifecycle.Event.ON_PAUSE -> adView.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            adView.destroy()
        }
    }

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
            .testTag("admob_banner_slot"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    (adView.parent as? FrameLayout)?.removeView(adView)
                    addView(
                        adView,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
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
