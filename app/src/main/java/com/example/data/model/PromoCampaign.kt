package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class PromoCampaign(
    @DocumentId
    val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val badge: String = "PROMO",
    val imageUrl: String = "",
    val accentHex: String = "#38BDF8",
    val placement: String = "ALL", // HERO, BANNER, MODAL, ALL
    val priority: Int = 50,
    val ctaLabel: String = "Explore",
    val ctaTarget: String = "explore", // subscription, download_apk, watch_party, explore, live_tv, music, play_title:<id>, https://...
    val promoCode: String = "",
    val active: Boolean = true,
    val platform: String = "all", // all, android, web
    val startsAtMillis: Long = 0L,
    val endsAtMillis: Long = 0L,
    val updatedAt: Timestamp? = null,
    val isBuiltIn: Boolean = false
) {
    fun matchesPlacement(target: String): Boolean {
        val p = placement.uppercase()
        return p == "ALL" || p == target.uppercase()
    }

    fun isEligible(currentPlatform: String, nowMillis: Long): Boolean {
        if (!active) return false
        val plat = platform.lowercase()
        if (plat != "all" && plat != currentPlatform.lowercase()) return false
        if (startsAtMillis > 0L && nowMillis < startsAtMillis) return false
        if (endsAtMillis > 0L && nowMillis > endsAtMillis) return false
        return title.isNotBlank() && ctaLabel.isNotBlank()
    }

    val versionKey: String
        get() = "${id}_${updatedAt?.seconds ?: 1L}_$priority"
}
