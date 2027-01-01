package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(context: Context) {
    val context: Context = context.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)

    companion object {
        const val PROVIDER_MOVIEBOX = "moviebox"
        const val PROVIDER_ANIFAM = "anifam"
        const val PROVIDER_CASTLE = "castle"
        const val PROVIDER_MXPLAYER = "mxplayer"
        const val PROVIDER_MUSIC = "music"
        const val KEY_ACTIVE_PROVIDER = "active_provider"
        const val KEY_SP_CODE = "sp_code"
        const val KEY_LOCAL_ISO = "custom_local_iso"
        const val KEY_LOCAL_COUNTRY = "custom_local_country"
        const val KEY_COUNTRY_CODE = "custom_country_code"
        const val KEY_IS_DEVELOPER = "is_developer"
        const val KEY_MOCK_HOST = "mock_host_key"
        const val KEY_SESSION_ID_COOKIE = "session_id_cookie"
        const val KEY_USER_MANUALLY_SET_LOCATION = "user_manually_set_location"
        const val KEY_ANIFAM_AUTH_TOKEN = "anifam_auth_token"
        const val KEY_ANIFAM_USER_INFO = "anifam_user_info"
        const val KEY_CASTLE_AUTH_TOKEN = "castle_auth_token"
        const val KEY_CASTLE_USER_ID = "castle_user_id"
        const val KEY_CASTLE_USER_INFO = "castle_user_info"
        const val KEY_NOTIF_UPDATES_ENABLED = "notif_updates_enabled"
        const val KEY_NOTIF_RECS_ENABLED = "notif_recs_enabled"
        const val KEY_LAST_NOTIFIED_UPDATE_CODE = "last_notified_update_code"
        const val KEY_LAST_REC_NOTIF_TIME = "last_rec_notif_time"
        const val KEY_NOTIFIED_REC_IDS = "notified_rec_ids"
        const val KEY_WELCOME_NOTIF_SENT = "welcome_notif_sent"
        const val KEY_MX_GEO_WARNING_SHOWN = "mx_geo_warning_shown"
        const val KEY_DOH_PROVIDER = "doh_provider"
        const val KEY_DOH_CUSTOM_URL = "doh_custom_url"
        const val DOH_OFF = "off"
        const val DOH_CLOUDFLARE = "cloudflare"
        const val DOH_GOOGLE = "google"
        const val DOH_ADGUARD = "adguard"
        const val DOH_QUAD9 = "quad9"
        const val DOH_CUSTOM = "custom"
        const val WHATSAPP_CHANNEL_URL = "https://whatsapp.com/channel/0029VbBiSUsCnA7n30eNn51i"
        const val PROVIDER_UNLOCK_HOURS = 6
        const val REQUIRED_REWARD_ADS = 3
        const val GUEST_USER_ID = "guest"
        const val KEY_ACTIVE_USER_ID = "active_user_id"
        const val KEY_GUEST_MODE_ACCEPTED = "guest_mode_accepted"
        const val KEY_REWARD_ADS_WATCHED = "reward_ads_watched"
        const val KEY_PAID_PREMIUM_EXPIRES_AT = "paid_premium_expires_at"
        const val KEY_PAID_PREMIUM_PLAN_ID = "paid_premium_plan_id"
        const val KEY_LAST_WHATSAPP_PROMPT_TS = "last_whatsapp_prompt_timestamp"
        const val DEFAULT_FREE_MAX_QUALITY = "460p"
        const val KEY_SHOW_FLOATING_AI_BUTTON = "show_floating_ai_button"
        const val KEY_ADULT_MODE_ENABLED = "adult_mode_enabled"
        const val KEY_FLOATING_AI_X = "floating_ai_x"
        const val KEY_FLOATING_AI_Y = "floating_ai_y"
        const val KEY_LAST_VIDEO_PROVIDER = "last_video_provider"
    }

    var showFloatingAiButton: Boolean
        get() = prefs.getBoolean(KEY_SHOW_FLOATING_AI_BUTTON, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_FLOATING_AI_BUTTON, value).apply()

    var adultModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADULT_MODE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ADULT_MODE_ENABLED, value).apply()

    var floatingAiX: Float
        get() = prefs.getFloat(KEY_FLOATING_AI_X, 0.94f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_FLOATING_AI_X, value.coerceIn(0f, 1f)).apply()

    var floatingAiY: Float
        get() = prefs.getFloat(KEY_FLOATING_AI_Y, 0.72f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat(KEY_FLOATING_AI_Y, value.coerceIn(0f, 1f)).apply()

    var lastVideoProvider: String
        get() {
            val saved = prefs.getString(KEY_LAST_VIDEO_PROVIDER, PROVIDER_MOVIEBOX) ?: PROVIDER_MOVIEBOX
            return if (saved.isBlank() || saved == PROVIDER_MUSIC || saved == PROVIDER_MXPLAYER) PROVIDER_MOVIEBOX else saved
        }
        set(value) {
            if (value.isNotBlank() && value != PROVIDER_MUSIC) {
                prefs.edit().putString(KEY_LAST_VIDEO_PROVIDER, value).apply()
            }
        }

    var dohProvider: String
        get() = prefs.getString(KEY_DOH_PROVIDER, DOH_OFF) ?: DOH_OFF
        set(value) = prefs.edit().putString(KEY_DOH_PROVIDER, value).apply()

    var dohCustomUrl: String
        get() = prefs.getString(KEY_DOH_CUSTOM_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DOH_CUSTOM_URL, value.trim()).apply()

    var mxGeoWarningShown: Boolean
        get() = prefs.getBoolean(KEY_MX_GEO_WARNING_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_MX_GEO_WARNING_SHOWN, value).apply()

    var welcomeNotificationSent: Boolean
        get() = prefs.getBoolean(KEY_WELCOME_NOTIF_SENT, false)
        set(value) = prefs.edit().putBoolean(KEY_WELCOME_NOTIF_SENT, value).apply()

    var notificationsUpdateEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_UPDATES_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_UPDATES_ENABLED, value).apply()

    var notificationsRecommendationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_RECS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_RECS_ENABLED, value).apply()

    var lastNotifiedUpdateVersionCode: Int
        get() = prefs.getInt(KEY_LAST_NOTIFIED_UPDATE_CODE, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_NOTIFIED_UPDATE_CODE, value).apply()

    var lastRecommendationNotificationTime: Long
        get() = prefs.getLong(KEY_LAST_REC_NOTIF_TIME, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_REC_NOTIF_TIME, value).apply()

    fun getNotifiedRecommendationIds(): Set<String> {
        return prefs.getStringSet(KEY_NOTIFIED_REC_IDS, emptySet()) ?: emptySet()
    }

    fun addNotifiedRecommendationId(id: String) {
        val updated = getNotifiedRecommendationIds().toMutableSet()
        updated.add(id)
        if (updated.size > 200) {
            val trimmed = updated.drop(updated.size - 200).toSet()
            prefs.edit().putStringSet(KEY_NOTIFIED_REC_IDS, trimmed).apply()
        } else {
            prefs.edit().putStringSet(KEY_NOTIFIED_REC_IDS, updated).apply()
        }
    }

    var activeProvider: String
        get() {
            val saved = prefs.getString(KEY_ACTIVE_PROVIDER, PROVIDER_MOVIEBOX) ?: PROVIDER_MOVIEBOX
            return when (saved) {
                PROVIDER_CASTLE, PROVIDER_MUSIC, PROVIDER_MOVIEBOX -> saved
                else -> PROVIDER_MOVIEBOX
            }
        }
        set(value) = prefs.edit().putString(
            KEY_ACTIVE_PROVIDER,
            when (value) {
                PROVIDER_CASTLE, PROVIDER_MUSIC, PROVIDER_MOVIEBOX -> value
                else -> PROVIDER_MOVIEBOX
            }
        ).apply()

    val isAniFam: Boolean
        get() = false

    val isCastle: Boolean
        get() = activeProvider == PROVIDER_CASTLE

    val isMxPlayer: Boolean
        get() = false

    val isMusic: Boolean
        get() = activeProvider == PROVIDER_MUSIC

    fun getActiveCategories(provider: String = activeProvider): String? {
        val key = "active_categories_$provider"
        return prefs.getString(key, null) ?: if (provider == PROVIDER_MOVIEBOX) prefs.getString("active_categories", null) else null
    }

    fun setActiveCategories(categories: String?, provider: String = activeProvider) {
        val key = "active_categories_$provider"
        prefs.edit().putString(key, categories).apply()
        if (provider == PROVIDER_MOVIEBOX) {
            prefs.edit().putString("active_categories", categories).apply()
        }
    }

    var anifamAuthToken: String?
        get() = prefs.getString(KEY_ANIFAM_AUTH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_ANIFAM_AUTH_TOKEN, value).apply()

    var anifamUserInfoJson: String?
        get() = prefs.getString(KEY_ANIFAM_USER_INFO, null)
        set(value) = prefs.edit().putString(KEY_ANIFAM_USER_INFO, value).apply()

    var castleAuthToken: String?
        get() = prefs.getString(KEY_CASTLE_AUTH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_CASTLE_AUTH_TOKEN, value).apply()

    var castleUserId: String?
        get() = prefs.getString(KEY_CASTLE_USER_ID, null)
        set(value) = prefs.edit().putString(KEY_CASTLE_USER_ID, value).apply()

    var castleUserInfoJson: String?
        get() = prefs.getString(KEY_CASTLE_USER_INFO, null)
        set(value) = prefs.edit().putString(KEY_CASTLE_USER_INFO, value).apply()

    var spCode: String
        get() = prefs.getString(KEY_SP_CODE, "40401") ?: "40401"
        set(value) = prefs.edit().putString(KEY_SP_CODE, value).apply()

    var localIso: String
        get() = prefs.getString(KEY_LOCAL_ISO, "in") ?: "in"
        set(value) = prefs.edit().putString(KEY_LOCAL_ISO, value).apply()

    var localCountry: String
        get() = prefs.getString(KEY_LOCAL_COUNTRY, "India") ?: "India"
        set(value) = prefs.edit().putString(KEY_LOCAL_COUNTRY, value).apply()
        
    var activeCategories: String?
        get() = getActiveCategories()
        set(value) = setActiveCategories(value)

    var countryCode: String
        get() = prefs.getString(KEY_COUNTRY_CODE, "91") ?: "91"
        set(value) = prefs.edit().putString(KEY_COUNTRY_CODE, value).apply()

    var isDeveloper: Boolean
        get() = prefs.getBoolean(KEY_IS_DEVELOPER, true)
        set(value) = prefs.edit().putBoolean(KEY_IS_DEVELOPER, value).apply()

    var hasUserManuallySetLocation: Boolean
        get() = prefs.getBoolean(KEY_USER_MANUALLY_SET_LOCATION, false)
        set(value) = prefs.edit().putBoolean(KEY_USER_MANUALLY_SET_LOCATION, value).apply()

    var mockHost: String
        get() {
            val saved = prefs.getString(KEY_MOCK_HOST, "http://127.0.0.1:3000") ?: "http://127.0.0.1:3000"
            return if (saved.contains("asia-southeast1.run.app") || saved.contains("ais-dev-") || saved.isEmpty()) {
                "http://127.0.0.1:3000"
            } else {
                saved
            }
        }
        set(value) = prefs.edit().putString(KEY_MOCK_HOST, value).apply()

    var sessionIdCookie: String
        get() = prefs.getString(KEY_SESSION_ID_COOKIE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SESSION_ID_COOKIE, value).apply()

    var defaultStreamQuality: String
        get() = prefs.getString("default_stream_quality", "1080p") ?: "1080p"
        set(value) = prefs.edit().putString("default_stream_quality", value).apply()

    var defaultDownloadQuality: String
        get() = prefs.getString("default_download_quality", "Highest") ?: "Highest"
        set(value) = prefs.edit().putString("default_download_quality", value).apply()

    var maxParallelDownloads: Int
        get() = prefs.getInt("max_parallel_downloads", 3)
        set(value) = prefs.edit().putInt("max_parallel_downloads", value).apply()

    var maxConcurrentConnections: Int
        get() = prefs.getInt("max_concurrent_connections", 10)
        set(value) = prefs.edit().putInt("max_concurrent_connections", value).apply()

    var downloadStorageMode: String
        get() = prefs.getString("download_storage_mode", "internal") ?: "internal"
        set(value) = prefs.edit().putString("download_storage_mode", value).apply()

    var skipIntroEnabled: Boolean
        get() = prefs.getBoolean("player_skip_intro_enabled", true)
        set(value) = prefs.edit().putBoolean("player_skip_intro_enabled", value).apply()

    var nextEpisodeTimingMode: String
        get() = prefs.getString("player_next_ep_timing_mode", "ending_5m") ?: "ending_5m"
        set(value) = prefs.edit().putString("player_next_ep_timing_mode", value).apply()

    var nextEpisodeCustomMinutes: Int
        get() = prefs.getInt("player_next_ep_custom_minutes", 5)
        set(value) = prefs.edit().putInt("player_next_ep_custom_minutes", value).apply()

    // ---- Kid Mode & Incognito Vault Preferences ----
    var appMode: String
        get() = prefs.getString("dmx_app_mode", "STANDARD") ?: "STANDARD"
        set(value) = prefs.edit().putString("dmx_app_mode", value).apply()

    val isKidMode: Boolean
        get() = appMode == "KID"

    var kidModePinProtected: Boolean
        get() = prefs.getBoolean("dmx_kid_pin_protected", true)
        set(value) = prefs.edit().putBoolean("dmx_kid_pin_protected", value).apply()

    var incognitoBiometricEnabled: Boolean
        get() = prefs.getBoolean("dmx_incognito_biometric", true)
        set(value) = prefs.edit().putBoolean("dmx_incognito_biometric", value).apply()

    var incognitoAutoLockEnabled: Boolean
        get() = prefs.getBoolean("dmx_incognito_autolock", true)
        set(value) = prefs.edit().putBoolean("dmx_incognito_autolock", value).apply()

    fun hasIncognitoPin(): Boolean = !prefs.getString("dmx_incognito_pin_hash", null).isNullOrBlank()

    fun saveIncognitoPin(pin: String) {
        val clean = pin.trim()
        require(clean.length == 6 && clean.all { it.isDigit() }) { "PIN must be 6 digits." }
        val saltBytes = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val hashHex = hashPin(clean, saltHex)
        prefs.edit()
            .putString("dmx_incognito_pin_salt", saltHex)
            .putString("dmx_incognito_pin_hash", hashHex)
            .apply()
    }

    fun verifyIncognitoPin(pin: String): Boolean {
        val saltHex = prefs.getString("dmx_incognito_pin_salt", null) ?: return false
        val expectedHash = prefs.getString("dmx_incognito_pin_hash", null) ?: return false
        return hashPin(pin.trim(), saltHex) == expectedHash
    }

    fun clearIncognitoPin() {
        prefs.edit()
            .remove("dmx_incognito_pin_salt")
            .remove("dmx_incognito_pin_hash")
            .apply()
    }

    private fun hashPin(pin: String, saltHex: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("$saltHex:$pin:dmxplay_vault_v1".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    var activeUserId: String
        get() = prefs.getString(KEY_ACTIVE_USER_ID, GUEST_USER_ID) ?: GUEST_USER_ID
        set(value) = prefs.edit().putString(KEY_ACTIVE_USER_ID, value.ifBlank { GUEST_USER_ID }).apply()

    var guestModeAccepted: Boolean
        get() = prefs.getBoolean(KEY_GUEST_MODE_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_GUEST_MODE_ACCEPTED, value).apply()

    var lastWhatsAppPromptTimestamp: Long
        get() = prefs.getLong(KEY_LAST_WHATSAPP_PROMPT_TS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_WHATSAPP_PROMPT_TS, value).apply()

    var paidPremiumExpiresAt: Long
        get() = prefs.getLong("${KEY_PAID_PREMIUM_EXPIRES_AT}_$activeUserId", 0L)
        set(value) = prefs.edit().putLong("${KEY_PAID_PREMIUM_EXPIRES_AT}_$activeUserId", value).apply()

    var paidPremiumPlanId: String?
        get() = prefs.getString("${KEY_PAID_PREMIUM_PLAN_ID}_$activeUserId", null)
        set(value) = prefs.edit().putString("${KEY_PAID_PREMIUM_PLAN_ID}_$activeUserId", value).apply()

    val isPaidPremium: Boolean
        get() {
            val plan = paidPremiumPlanId
            if (plan == "lifetime") return true
            return paidPremiumExpiresAt > System.currentTimeMillis()
        }

    var hdUnlockCredits: Int
        get() = prefs.getInt("hd_unlock_credits_$activeUserId", 0).coerceAtLeast(0)
        set(value) = prefs.edit().putInt("hd_unlock_credits_$activeUserId", value.coerceAtLeast(0)).apply()

    var hdDayPassExpiresAt: Long
        get() = prefs.getLong("hd_day_pass_expires_$activeUserId", 0L)
        set(value) = prefs.edit().putLong("hd_day_pass_expires_$activeUserId", value).apply()

    val hasActiveHdDayPass: Boolean
        get() = hdDayPassExpiresAt > System.currentTimeMillis()

    fun hasInstantHdDownloadAccess(): Boolean = isPaidPremium || hasActiveHdDayPass || hdUnlockCredits > 0

    fun consumeOneHdUnlockCreditIfNeeded(): Boolean {
        if (isPaidPremium || hasActiveHdDayPass) return true
        val credits = hdUnlockCredits
        if (credits > 0) {
            hdUnlockCredits = credits - 1
            return true
        }
        return false
    }

    var rewardAdsWatched: Int
        get() = prefs.getInt("${KEY_REWARD_ADS_WATCHED}_$activeUserId", 0)
        set(value) = prefs.edit().putInt("${KEY_REWARD_ADS_WATCHED}_$activeUserId", value.coerceIn(0, REQUIRED_REWARD_ADS)).apply()

    var premiumUnlockTimestamp: Long
        get() = prefs.getLong("premium_unlock_timestamp_$activeUserId", 0L)
        set(value) = prefs.edit().putLong("premium_unlock_timestamp_$activeUserId", value).apply()

    fun isPremiumUnlocked(durationHours: Int = PROVIDER_UNLOCK_HOURS): Boolean {
        if (isPaidPremium) return true
        val elapsed = System.currentTimeMillis() - premiumUnlockTimestamp
        return premiumUnlockTimestamp > 0L && elapsed < (durationHours * 3600 * 1000L)
    }

    fun unlockPremium() {
        premiumUnlockTimestamp = System.currentTimeMillis()
        rewardAdsWatched = 0
    }

    fun recordRewardAdCompleted(): Boolean {
        val next = (rewardAdsWatched + 1).coerceAtMost(REQUIRED_REWARD_ADS)
        return if (next >= REQUIRED_REWARD_ADS) {
            unlockPremium()
            true
        } else {
            rewardAdsWatched = next
            false
        }
    }

    fun getRemainingUnlockTimeFormatted(durationHours: Int = PROVIDER_UNLOCK_HOURS): String {
        if (isPaidPremium) {
            return if (paidPremiumPlanId == "lifetime") "Lifetime Premium" else "Premium Active"
        }
        val elapsed = System.currentTimeMillis() - premiumUnlockTimestamp
        val totalMs = durationHours * 3600 * 1000L
        val remainingMs = totalMs - elapsed
        if (premiumUnlockTimestamp <= 0L || remainingMs <= 0) return "Expired"
        val hours = remainingMs / (3600 * 1000L)
        val mins = (remainingMs % (3600 * 1000L)) / (60 * 1000L)
        return if (hours > 0) "${hours}h ${mins}m left" else "${mins}m left"
    }

    fun getDeletedAniFamAnimeIds(): MutableSet<String> {
        return prefs.getStringSet("anifam_deleted_history_anime_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun addDeletedAniFamAnimeId(animeId: String) {
        val current = getDeletedAniFamAnimeIds()
        current.add(animeId)
        prefs.edit().putStringSet("anifam_deleted_history_anime_ids", current).apply()
    }

    fun removeDeletedAniFamAnimeId(animeId: String) {
        val current = getDeletedAniFamAnimeIds()
        if (current.remove(animeId)) {
            prefs.edit().putStringSet("anifam_deleted_history_anime_ids", current).apply()
        }
    }

    fun clearDeveloperBypass() {
        prefs.edit()
            .remove(KEY_SP_CODE)
            .remove(KEY_LOCAL_ISO)
            .remove(KEY_LOCAL_COUNTRY)
            .remove(KEY_COUNTRY_CODE)
            .putBoolean(KEY_IS_DEVELOPER, false)
            .apply()
    }

    fun applyDeveloperBypass() {
        val editor = prefs.edit().putBoolean(KEY_IS_DEVELOPER, true)
        if (!prefs.contains(KEY_SP_CODE)) {
            editor.putString(KEY_SP_CODE, "40401")
        }
        if (!prefs.contains(KEY_LOCAL_ISO)) {
            editor.putString(KEY_LOCAL_ISO, "in")
        }
        if (!prefs.contains(KEY_LOCAL_COUNTRY)) {
            editor.putString(KEY_LOCAL_COUNTRY, "India")
        }
        if (!prefs.contains(KEY_COUNTRY_CODE)) {
            editor.putString(KEY_COUNTRY_CODE, "91")
        }
        editor.apply()
    }

    /** Optional user override for Nollywood Home section: null = Auto (Africa), true = Always show, false = Hide */
    var preferNollywoodMode: String
        get() = prefs.getString("prefer_nollywood_mode", "auto") ?: "auto"
        set(value) = prefs.edit().putString("prefer_nollywood_mode", value).apply()

    fun isAfricanRegion(): Boolean {
        val iso = (prefs.getString(KEY_LOCAL_ISO, "")?.takeIf { it.isNotBlank() }
            ?: java.util.Locale.getDefault().country)
            .uppercase(java.util.Locale.US)
        return iso in AFRICAN_ISO_CODES
    }

    fun shouldShowNollywoodOnHome(): Boolean = when (preferNollywoodMode) {
        "show" -> true
        "hide" -> false
        else -> isAfricanRegion()
    }

    private fun sanitizeApiUrl(raw: String?): String {
        val clean = raw?.trim()?.trimEnd('/').orEmpty()
        if (clean.isBlank()) return ""
        val lower = clean.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return ""
        val blockedHosts = listOf("github.com", "githubusercontent.com", "gitlab.com", "youtube.com", "youtu.be")
        if (blockedHosts.any { lower.contains("://$it") || lower.contains("://www.$it") }) return ""
        return clean
    }

    var customCobaltApiUrl: String
        get() {
            val raw = prefs.getString("custom_cobalt_api_url", "")
            val safe = sanitizeApiUrl(raw)
            if (!raw.isNullOrBlank() && safe.isBlank()) {
                prefs.edit().remove("custom_cobalt_api_url").apply()
            }
            return safe
        }
        set(value) {
            val safe = sanitizeApiUrl(value)
            if (safe.isBlank()) prefs.edit().remove("custom_cobalt_api_url").apply()
            else prefs.edit().putString("custom_cobalt_api_url", safe).apply()
        }

    var customYtdlpApiUrl: String
        get() {
            val raw = prefs.getString("custom_ytdlp_api_url", "")
            val safe = sanitizeApiUrl(raw)
            if (!raw.isNullOrBlank() && safe.isBlank()) {
                prefs.edit().remove("custom_ytdlp_api_url").apply()
            }
            return safe
        }
        set(value) {
            val safe = sanitizeApiUrl(value)
            if (safe.isBlank()) prefs.edit().remove("custom_ytdlp_api_url").apply()
            else prefs.edit().putString("custom_ytdlp_api_url", safe).apply()
        }

    /** Plays the muted full-bleed music video behind MusicFullPlayerScreen when a YouTube ID exists. */
    var playMusicVideoInPlayer: Boolean
        get() = prefs.getBoolean("play_music_video_in_player", true)
        set(value) = prefs.edit().putBoolean("play_music_video_in_player", value).apply()

    /** Optional developer override for AdMob test ads mode (null = follow BuildConfig.DEBUG / env). */
    var adMobTestModeOverride: Boolean?
        get() = if (prefs.contains("admob_test_mode_override")) prefs.getBoolean("admob_test_mode_override", true) else null
        set(value) {
            if (value == null) prefs.edit().remove("admob_test_mode_override").apply()
            else prefs.edit().putBoolean("admob_test_mode_override", value).apply()
        }

    fun isArtistSubscribed(artistName: String): Boolean {
        val key = artistName.trim().lowercase(java.util.Locale.US)
        return prefs.getStringSet("subscribed_artists_set", emptySet())?.contains(key) == true
    }

    fun toggleArtistSubscribed(artistName: String): Boolean {
        val key = artistName.trim().lowercase(java.util.Locale.US)
        val updated = (prefs.getStringSet("subscribed_artists_set", emptySet()) ?: emptySet()).toMutableSet()
        val nowSubscribed = if (updated.contains(key)) {
            updated.remove(key)
            false
        } else {
            updated.add(key)
            true
        }
        prefs.edit().putStringSet("subscribed_artists_set", updated).apply()
        return nowSubscribed
    }

    private val AFRICAN_ISO_CODES = setOf(
        "DZ", "AO", "BJ", "BW", "BF", "BI", "CV", "CM", "CF", "TD", "KM", "CG", "CD",
        "CI", "DJ", "EG", "GQ", "ER", "SZ", "ET", "GA", "GM", "GH", "GN", "GW", "KE",
        "LS", "LR", "LY", "MG", "MW", "ML", "MR", "MU", "MA", "MZ", "NA", "NE", "NG",
        "RW", "ST", "SN", "SC", "SL", "SO", "ZA", "SS", "SD", "TZ", "TG", "TN", "UG",
        "ZM", "ZW"
    )
}

