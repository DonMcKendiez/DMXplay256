package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.PromoCampaign
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unified promo repository combining instant built-in defaults with live Firestore campaigns
 * from the named database (`R.string.firestore_database_id`) and device-local dismissal state.
 */
object PromoRepository {
    private const val TAG = "PromoRepository"
    private const val PREFS_NAME = "dmxplay_promos_prefs_v1"
    private const val KEY_DISMISSED = "dismissed_promo_keys"

    private val _promosFlow = MutableStateFlow<List<PromoCampaign>>(builtInDefaults())
    val promosFlow: StateFlow<List<PromoCampaign>> = _promosFlow.asStateFlow()

    private val _dismissedKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    val dismissedKeysFlow: StateFlow<Set<String>> = _dismissedKeysFlow.asStateFlow()

    @Volatile
    private var loaded = false
    private var listenerRegistration: ListenerRegistration? = null

    fun ensureStarted(context: Context) {
        val appCtx = context.applicationContext
        if (!loaded) {
            loaded = true
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _dismissedKeysFlow.value = prefs.getStringSet(KEY_DISMISSED, emptySet())?.toSet() ?: emptySet()
            _promosFlow.value = mergePromos(emptyList())
        }
        if (listenerRegistration == null) {
            startFirestoreListener(appCtx)
        }
    }

    private fun startFirestoreListener(context: Context) {
        try {
            val dbId = context.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            listenerRegistration = db.collection("promos")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "Promo snapshot unavailable; keeping built-in defaults: ${error.message}")
                        return@addSnapshotListener
                    }
                    val remote = snapshot?.documents?.mapNotNull { doc ->
                        try {
                            doc.toObject(PromoCampaign::class.java)?.copy(id = doc.id, isBuiltIn = false)
                        } catch (_: Exception) {
                            null
                        }
                    }.orEmpty()
                    _promosFlow.value = mergePromos(remote)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Could not attach promos listener; using defaults: ${e.message}")
        }
    }

    fun dismissPromo(context: Context, promo: PromoCampaign) {
        val updated = _dismissedKeysFlow.value + setOf(promo.id, promo.versionKey)
        _dismissedKeysFlow.value = updated
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_DISMISSED, updated)
            .apply()
    }

    fun isDismissed(promo: PromoCampaign, dismissedSet: Set<String>): Boolean {
        return promo.versionKey in dismissedSet || promo.id in dismissedSet
    }

    private fun mergePromos(remote: List<PromoCampaign>): List<PromoCampaign> {
        val now = System.currentTimeMillis()
        val eligibleRemote = remote.filter { it.isEligible("android", now) }
        val byId = LinkedHashMap<String, PromoCampaign>()
        eligibleRemote.forEach { byId[it.id] = it }
        builtInDefaults().forEach { def ->
            if (!byId.containsKey(def.id) && def.isEligible("android", now)) {
                byId[def.id] = def
            }
        }
        return byId.values.sortedByDescending { it.priority }
    }

    fun builtInDefaults(): List<PromoCampaign> = listOf(
        PromoCampaign(
            id = "dmx_hd_pass",
            title = "Unlock Ad-Free HD & Unlimited Downloads",
            subtitle = "Upgrade to DMXplay Premium for 1080p streaming, instant offline saves, and zero interruptions on Android & Web.",
            badge = "SPECIAL OFFER",
            accentHex = "#38BDF8",
            placement = "ALL",
            priority = 120,
            ctaLabel = "View Plans",
            ctaTarget = "subscription",
            promoCode = "DMXHD",
            active = true,
            platform = "all",
            isBuiltIn = true
        ),
        PromoCampaign(
            id = "dmx_live_tv_boost",
            title = "Stream 100+ Global Live TV Channels Free",
            subtitle = "News, sports, music, and entertainment broadcasts live inside DMXplay — no cable box required.",
            badge = "PROMO",
            accentHex = "#22D3EE",
            placement = "BANNER",
            priority = 95,
            ctaLabel = "Watch Live TV",
            ctaTarget = "live_tv",
            active = true,
            platform = "android",
            isBuiltIn = true
        ),
        PromoCampaign(
            id = "dmx_music_offline",
            title = "Your Music, Offline & Zero Data",
            subtitle = "Discover trending tracks, save offline playlists, and switch seamlessly between movies and background audio.",
            badge = "NEW PERK",
            accentHex = "#60A5FA",
            placement = "HERO",
            priority = 80,
            ctaLabel = "Open Music",
            ctaTarget = "music",
            active = true,
            platform = "android",
            isBuiltIn = true
        )
    )
}
