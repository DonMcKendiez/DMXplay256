package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdError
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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages Google AdMob banner, interstitial pre-roll, and rewarded unlock ads.
 * Uses Google's official test ad unit IDs by default — replace with live unit IDs
 * from your AdMob console before publishing a production release.
 */
object AdMobManager {
    private const val TAG = "AdMobManager"

    // Official Google AdMob test unit IDs
    const val BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
    const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"
    const val REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    private val initialized = AtomicBoolean(false)
    private var rewardedAd: RewardedAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var isLoadingRewarded = false
    private var isLoadingInterstitial = false

    fun initialize(context: Context) {
        if (initialized.getAndSet(true)) return
        try {
            MobileAds.initialize(context.applicationContext) {
                Log.d(TAG, "AdMob initialized")
                preloadRewarded(context.applicationContext)
                preloadInterstitial(context.applicationContext)
            }
        } catch (e: Exception) {
            initialized.set(false)
            Log.w(TAG, "AdMob init skipped: ${e.message}")
        }
    }

    fun preloadRewarded(context: Context) {
        if (rewardedAd != null || isLoadingRewarded) return
        isLoadingRewarded = true
        try {
            RewardedAd.load(
                context.applicationContext,
                REWARDED_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        isLoadingRewarded = false
                        rewardedAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoadingRewarded = false
                        rewardedAd = null
                        Log.w(TAG, "Rewarded load failed: ${error.message}")
                    }
                }
            )
        } catch (e: Exception) {
            isLoadingRewarded = false
            Log.w(TAG, "Rewarded load exception: ${e.message}")
        }
    }

    fun preloadInterstitial(context: Context) {
        if (interstitialAd != null || isLoadingInterstitial) return
        isLoadingInterstitial = true
        try {
            InterstitialAd.load(
                context.applicationContext,
                INTERSTITIAL_AD_UNIT_ID,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        isLoadingInterstitial = false
                        interstitialAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoadingInterstitial = false
                        interstitialAd = null
                        Log.w(TAG, "Interstitial load failed: ${error.message}")
                    }
                }
            )
        } catch (e: Exception) {
            isLoadingInterstitial = false
            Log.w(TAG, "Interstitial load exception: ${e.message}")
        }
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onAdUnavailable: (String) -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            preloadRewarded(activity)
            onAdUnavailable("Ad is still loading. Please try again in a moment.")
            return
        }
        rewardedAd = null
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadRewarded(activity)
                if (!earned) onDismissedWithoutReward()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                preloadRewarded(activity)
                onAdUnavailable(error.message.ifBlank { "Unable to display ad right now." })
            }
        }
        ad.show(activity) {
            earned = true
            onRewardEarned()
        }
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
        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity)
            onUnavailable()
            return
        }
        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(activity)
                onFinished()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                preloadInterstitial(activity)
                onUnavailable()
            }
        }
        ad.show(activity)
    }
}

@Composable
fun AdMobBannerView(
    isPremium: Boolean,
    modifier: Modifier = Modifier
) {
    if (isPremium) return
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = AdMobManager.BANNER_AD_UNIT_ID
                try {
                    loadAd(AdRequest.Builder().build())
                } catch (_: Exception) {}
            }
        }
    )
}
