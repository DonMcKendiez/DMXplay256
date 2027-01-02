package com.example.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.model.MovieSubject
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class RegionPreference(
    val autoDetect: Boolean = true,
    val countryCode: String = "UG",
    val countryName: String = "Uganda",
    val languageCode: String = "en",
    val source: String = "Locale"
)

data class SupportedRegion(
    val code: String,
    val name: String,
    val defaultLang: String
)

object UserSignalsAndRegionManager {
    private const val PREFS = "dmxplay_signals_region_prefs"
    private const val KEY_AUTO_LOC = "auto_location_enabled"
    private const val KEY_COUNTRY = "preferred_country_code"
    private const val KEY_COUNTRY_NAME = "preferred_country_name"
    private const val KEY_LANGUAGE = "preferred_language_code"
    private const val KEY_LOC_SOURCE = "location_source"
    private const val KEY_ASKED_GPS = "asked_gps_permission"
    private const val KEY_GENRE_SCORES = "genre_affinity_json"
    private const val KEY_SEARCH_TERMS = "recent_search_terms_json"
    private const val KEY_FOLLOWED = "followed_entities_json"
    private const val KEY_LIKED = "liked_ids_json"
    private const val KEY_WATCH_COUNT = "watch_events_json"

    val supportedRegions = listOf(
        SupportedRegion("UG", "Uganda", "en"),
        SupportedRegion("KE", "Kenya", "en"),
        SupportedRegion("TZ", "Tanzania", "sw"),
        SupportedRegion("NG", "Nigeria", "en"),
        SupportedRegion("GH", "Ghana", "en"),
        SupportedRegion("ZA", "South Africa", "en"),
        SupportedRegion("RW", "Rwanda", "en"),
        SupportedRegion("ET", "Ethiopia", "am"),
        SupportedRegion("EG", "Egypt", "ar"),
        SupportedRegion("IN", "India", "hi"),
        SupportedRegion("GB", "United Kingdom", "en"),
        SupportedRegion("US", "United States", "en"),
        SupportedRegion("CA", "Canada", "en"),
        SupportedRegion("FR", "France", "fr"),
        SupportedRegion("DE", "Germany", "de"),
        SupportedRegion("BR", "Brazil", "pt")
    )

    val supportedLanguages = listOf(
        "en" to "English",
        "sw" to "Swahili",
        "fr" to "French",
        "ar" to "Arabic",
        "hi" to "Hindi",
        "pt" to "Portuguese",
        "es" to "Spanish",
        "de" to "German",
        "lg" to "Luganda",
        "am" to "Amharic"
    )

    private val _regionFlow = MutableStateFlow(RegionPreference())
    val regionFlow: StateFlow<RegionPreference> = _regionFlow.asStateFlow()

    private val _followedFlow = MutableStateFlow<Set<String>>(emptySet())
    val followedFlow: StateFlow<Set<String>> = _followedFlow.asStateFlow()

    private val _signalsVersion = MutableStateFlow(0)
    val signalsVersion: StateFlow<Int> = _signalsVersion.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val localeCountry = Locale.getDefault().country.uppercase(Locale.US).ifBlank { "UG" }
        val country = p.getString(KEY_COUNTRY, null)?.ifBlank { null } ?: localeCountry
        val countryName = p.getString(KEY_COUNTRY_NAME, null)
            ?: supportedRegions.firstOrNull { it.code.equals(country, true) }?.name
            ?: Locale("", country).displayCountry.ifBlank { country }
        val lang = p.getString(KEY_LANGUAGE, null)?.ifBlank { null }
            ?: Locale.getDefault().language.lowercase(Locale.ROOT).ifBlank { "en" }
        _regionFlow.value = RegionPreference(
            autoDetect = p.getBoolean(KEY_AUTO_LOC, true),
            countryCode = country,
            countryName = countryName,
            languageCode = lang,
            source = p.getString(KEY_LOC_SOURCE, "Locale") ?: "Locale"
        )
        _followedFlow.value = readStringSet(p, KEY_FOLLOWED)
    }

    suspend fun refreshRegionFromWorker(context: Context) {
        init(context)
        val current = _regionFlow.value
        if (!current.autoDetect || current.source == "GPS") return
        val edgeRegion = com.example.data.network.DmxWorkerApiClient.fetchRegion()
            ?.trim()
            ?.uppercase(Locale.US)
            ?.takeIf { it.length == 2 } ?: return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = supportedRegions.firstOrNull { it.code.equals(edgeRegion, true) }?.name
            ?: Locale.Builder().setRegion(edgeRegion).build().displayCountry.ifBlank { edgeRegion }
        val lang = supportedRegions.firstOrNull { it.code.equals(edgeRegion, true) }?.defaultLang
            ?: current.languageCode
        p.edit()
            .putString(KEY_COUNTRY, edgeRegion)
            .putString(KEY_COUNTRY_NAME, name)
            .putString(KEY_LANGUAGE, lang)
            .putString(KEY_LOC_SOURCE, "Edge")
            .apply()
        _regionFlow.value = current.copy(
            countryCode = edgeRegion,
            countryName = name,
            languageCode = lang,
            source = "Edge"
        )
    }

    fun shouldPromptGpsOnFirstLaunch(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getBoolean(KEY_ASKED_GPS, false)) return false
        return !hasLocationPermission(context)
    }

    fun markGpsPromptShown(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ASKED_GPS, true)
            .apply()
    }

    fun hasLocationPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    suspend fun detectRegion(context: Context, forceGps: Boolean = false): RegionPreference = withContext(Dispatchers.IO) {
        init(context)
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!forceGps && !p.getBoolean(KEY_AUTO_LOC, true)) {
            return@withContext _regionFlow.value
        }

        // 1. Try GPS / Network LocationManager when permission granted
        if (hasLocationPermission(context)) {
            val fromGps = resolveViaLocationManager(context)
            if (fromGps != null) {
                saveRegion(context, fromGps)
                return@withContext fromGps
            }
        }

        // 2. Fallback to existing GeoLocationDetector (IP / SIM / timezone)
        val detectedIso = try {
            GeoLocationDetector.detectCountryIso(context).uppercase(Locale.US)
        } catch (_: Exception) {
            Locale.getDefault().country.uppercase(Locale.US).ifBlank { "UG" }
        }
        val regionMeta = supportedRegions.firstOrNull { it.code.equals(detectedIso, true) }
        val lang = regionMeta?.defaultLang ?: Locale.getDefault().language.ifBlank { "en" }
        val name = regionMeta?.name ?: Locale("", detectedIso).displayCountry.ifBlank { detectedIso }
        val pref = RegionPreference(
            autoDetect = true,
            countryCode = detectedIso,
            countryName = name,
            languageCode = lang,
            source = if (hasLocationPermission(context)) "Network/Locale" else "Auto Locale"
        )
        saveRegion(context, pref)
        pref
    }

    @Suppress("DEPRECATION")
    private fun resolveViaLocationManager(context: Context): RegionPreference? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (provider in providers) {
                val loc = try {
                    lm.getLastKnownLocation(provider)
                } catch (_: SecurityException) {
                    null
                }
                if (loc != null && (best == null || loc.time > best.time)) {
                    best = loc
                }
            }
            val location = best ?: return null
            if (!Geocoder.isPresent()) return null
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                @Suppress("BlockingMethodInNonBlockingContext")
                geocoder.getFromLocation(location.latitude, location.longitude, 1)
            } else {
                geocoder.getFromLocation(location.latitude, location.longitude, 1)
            }
            val addr = addresses?.firstOrNull() ?: return null
            val code = addr.countryCode?.uppercase(Locale.US)?.takeIf { it.length == 2 } ?: return null
            val name = addr.countryName?.takeIf { it.isNotBlank() }
                ?: supportedRegions.firstOrNull { it.code == code }?.name
                ?: code
            val lang = supportedRegions.firstOrNull { it.code == code }?.defaultLang
                ?: Locale.getDefault().language.ifBlank { "en" }
            RegionPreference(
                autoDetect = true,
                countryCode = code,
                countryName = name,
                languageCode = lang,
                source = "GPS"
            )
        } catch (_: Exception) {
            null
        }
    }

    fun setManualRegion(context: Context, countryCode: String, languageCode: String? = null) {
        init(context)
        val upper = countryCode.uppercase(Locale.US).ifBlank { "UG" }
        val meta = supportedRegions.firstOrNull { it.code == upper }
        val name = meta?.name ?: Locale("", upper).displayCountry.ifBlank { upper }
        val lang = languageCode?.lowercase(Locale.ROOT)?.ifBlank { null }
            ?: meta?.defaultLang
            ?: _regionFlow.value.languageCode
        saveRegion(
            context,
            RegionPreference(
                autoDetect = false,
                countryCode = upper,
                countryName = name,
                languageCode = lang,
                source = "Manual"
            )
        )
    }

    fun setLanguage(context: Context, languageCode: String) {
        init(context)
        val curr = _regionFlow.value
        saveRegion(context, curr.copy(languageCode = languageCode.lowercase(Locale.ROOT)))
    }

    fun setAutoDetect(context: Context, enabled: Boolean) {
        init(context)
        val curr = _regionFlow.value
        saveRegion(context, curr.copy(autoDetect = enabled))
    }

    private fun saveRegion(context: Context, pref: RegionPreference) {
        _regionFlow.value = pref
        try {
            com.example.data.network.YtMusicNetworkClient.regionCode = pref.countryCode
        } catch (_: Exception) {}
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_LOC, pref.autoDetect)
            .putString(KEY_COUNTRY, pref.countryCode)
            .putString(KEY_COUNTRY_NAME, pref.countryName)
            .putString(KEY_LANGUAGE, pref.languageCode)
            .putString(KEY_LOC_SOURCE, pref.source)
            .apply()
        syncSignalsToFirestore(context)
    }

    /**
     * Applies a Cloudflare Worker CF-IPCountry hint when the user has not locked a manual
     * region and GPS has not already provided a higher-precision location.
     */
    fun applyBackendRegionHint(context: Context, ipCountryCode: String) {
        init(context)
        val clean = ipCountryCode.trim().uppercase(Locale.US)
        if (clean.length != 2 || clean == "XX" || clean == "T1") return
        val current = _regionFlow.value
        if (!current.autoDetect || current.source == "GPS" || current.source == "Manual") return
        val meta = supportedRegions.firstOrNull { it.code == clean }
        val name = meta?.name ?: Locale("", clean).displayCountry.ifBlank { clean }
        val lang = meta?.defaultLang ?: current.languageCode
        saveRegion(
            context,
            RegionPreference(
                autoDetect = true,
                countryCode = clean,
                countryName = name,
                languageCode = lang,
                source = "IP"
            )
        )
    }

    // --- TikTok-style Recommendation Signals ---

    fun recordSearch(context: Context, query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val terms = readStringList(p, KEY_SEARCH_TERMS).toMutableList()
        terms.removeAll { it.equals(clean, ignoreCase = true) }
        terms.add(0, clean)
        writeStringList(p, KEY_SEARCH_TERMS, terms.take(30))
        _signalsVersion.value++
        syncSignalsToFirestore(context)
    }

    fun recordLike(context: Context, subject: MovieSubject, liked: Boolean) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val likedSet = readStringSet(p, KEY_LIKED).toMutableSet()
        if (liked) likedSet.add(subject.id) else likedSet.remove(subject.id)
        writeStringSet(p, KEY_LIKED, likedSet)

        val delta = if (liked) 4.0 else -1.8
        subject.genres.forEach { adjustGenreScore(p, it, delta) }
        _signalsVersion.value++
        syncSignalsToFirestore(context)
    }

    fun recordWatch(context: Context, subject: MovieSubject, completionFraction: Float = 0.5f) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val clamped = completionFraction.coerceIn(0f, 1f)
        val watches = readScoreMap(p, KEY_WATCH_COUNT)
        val priorCount = watches[subject.id] ?: 0.0
        // Replays strongly amplify affinity, just like TikTok's re-watch signal
        val replayBonus = if (priorCount >= 1.0 && clamped >= 0.4f) 2.6 else 0.0
        val completionBoost = if (clamped < 0.12f) -0.8 else (1.2 + clamped * 4.5)
        subject.genres.forEach { adjustGenreScore(p, it, completionBoost + replayBonus) }
        watches[subject.id] = priorCount + 1.0
        writeScoreMap(p, KEY_WATCH_COUNT, watches)
        _signalsVersion.value++
    }

    fun recordSkip(context: Context, subject: MovieSubject) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        subject.genres.forEach { adjustGenreScore(p, it, -1.2) }
        val skips = readScoreMap(p, "skip_events_json")
        skips[subject.id] = (skips[subject.id] ?: 0.0) + 1.0
        writeScoreMap(p, "skip_events_json", skips)
        _signalsVersion.value++
    }

    fun toggleFollow(context: Context, key: String, displayName: String? = null): Boolean {
        val norm = key.trim().lowercase(Locale.ROOT)
        if (norm.isBlank()) return false
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = readStringSet(p, KEY_FOLLOWED).toMutableSet()
        val nowFollowing = if (norm in set) {
            set.remove(norm)
            false
        } else {
            set.add(norm)
            if (!displayName.isNullOrBlank()) adjustGenreScore(p, displayName, 2.8)
            true
        }
        writeStringSet(p, KEY_FOLLOWED, set)
        _followedFlow.value = set
        _signalsVersion.value++
        syncSignalsToFirestore(context)
        return nowFollowing
    }

    fun isFollowing(key: String): Boolean = key.trim().lowercase(Locale.ROOT) in _followedFlow.value

    fun getTopGenres(context: Context, limit: Int = 5): List<String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return readScoreMap(p, KEY_GENRE_SCORES).entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(limit)
    }

    fun getRecentSearches(context: Context, limit: Int = 8): List<String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return readStringList(p, KEY_SEARCH_TERMS).take(limit)
    }

    fun resetRecommendations(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .remove(KEY_GENRE_SCORES)
            .remove(KEY_SEARCH_TERMS)
            .remove(KEY_LIKED)
            .remove(KEY_WATCH_COUNT)
            .remove("skip_events_json")
            .apply()
        _signalsVersion.value++
        syncSignalsToFirestore(context)
    }

    /**
     * TikTok-style hybrid ranker:
     *   Watch completion + replay bonus + likes + follows + search recency
     *   - quick-skip penalty + freshness decay + regional match boost
     *   + diversity exploration slot every 5th card.
     */
    fun rankForYou(context: Context, items: List<MovieSubject>): List<MovieSubject> {
        if (items.size <= 1) return items
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val genreScores = readScoreMap(p, KEY_GENRE_SCORES)
        val watchCounts = readScoreMap(p, KEY_WATCH_COUNT)
        val skipCounts = readScoreMap(p, "skip_events_json")
        val searches = readStringList(p, KEY_SEARCH_TERMS)
        val followed = _followedFlow.value
        val liked = readStringSet(p, KEY_LIKED)
        val regionCountry = _regionFlow.value.countryName.lowercase(Locale.ROOT)
        val regionCode = _regionFlow.value.countryCode.lowercase(Locale.ROOT)
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)

        val scored = items.map { m ->
            var score = 0.0
            // 1. Genre & follow affinity
            m.genres.forEach { g ->
                val gl = g.lowercase(Locale.ROOT)
                score += (genreScores[gl] ?: 0.0) * 1.15
                if (gl in followed) score += 4.5
            }
            // 2. Search intent with recency decay
            val lowerTitle = m.name.lowercase(Locale.ROOT)
            val lowerDesc = m.description.lowercase(Locale.ROOT)
            searches.forEachIndexed { idx, term ->
                val t = term.lowercase(Locale.ROOT)
                val recency = (1.0 - idx * 0.06).coerceAtLeast(0.15)
                if (lowerTitle.contains(t)) score += 6.5 * recency
                else if (lowerDesc.contains(t)) score += 2.4 * recency
            }
            // 3. Re-watch vs early-skip feedback
            val watches = watchCounts[m.id] ?: 0.0
            val skips = skipCounts[m.id] ?: 0.0
            if (watches >= 2.0) score += 2.2
            else if (watches == 1.0 && m.id !in liked) score -= 0.7 // Gentle novelty decay
            score -= skips * 3.0

            // 4. Rating & freshness decay
            score += (m.rating?.toDoubleOrNull() ?: 6.2) * 0.65
            val yearNum = m.year?.take(4)?.toIntOrNull()
            if (yearNum != null) {
                val age = (currentYear - yearNum).coerceAtLeast(0)
                score += (4.0 - age * 0.45).coerceAtLeast(0.0)
            }

            // 5. Location & Followed Channel boost
            if (lowerDesc.contains(regionCountry) || lowerDesc.contains(regionCode) ||
                m.genres.any { it.lowercase(Locale.ROOT).contains(regionCountry) }
            ) {
                score += 4.2
            }
            if (com.example.firebase.SocialEngagementRepository.isChannelBoosted("${m.name} ${m.description}")) {
                score += 7.5
            }
            if (m.id in liked) score += 2.5
            m to score
        }.sortedByDescending { it.second }

        // 6. Diversity exploration: inject a fresh high-rated pick from outside top genre every 5th slot
        val topGenre = genreScores.maxByOrNull { it.value }?.key
        if (topGenre.isNullOrBlank() || scored.size < 6) {
            return scored.map { it.first }
        }
        val primary = mutableListOf<MovieSubject>()
        val explore = mutableListOf<MovieSubject>()
        scored.forEach { (m, _) ->
            val inTop = m.genres.any { it.equals(topGenre, ignoreCase = true) }
            if (inTop) primary.add(m) else explore.add(m)
        }
        val blended = mutableListOf<MovieSubject>()
        var pIdx = 0
        var eIdx = 0
        while (pIdx < primary.size || eIdx < explore.size) {
            if ((blended.size + 1) % 5 == 0 && eIdx < explore.size) {
                blended.add(explore[eIdx++])
            } else if (pIdx < primary.size) {
                blended.add(primary[pIdx++])
            } else if (eIdx < explore.size) {
                blended.add(explore[eIdx++])
            }
        }
        return blended
    }

    private fun adjustGenreScore(p: android.content.SharedPreferences, rawGenre: String, delta: Double) {
        val g = rawGenre.trim().lowercase(Locale.ROOT)
        if (g.isBlank()) return
        val map = readScoreMap(p, KEY_GENRE_SCORES)
        map[g] = ((map[g] ?: 0.0) + delta).coerceIn(0.0, 100.0)
        writeScoreMap(p, KEY_GENRE_SCORES, map)
    }

    private fun readScoreMap(p: android.content.SharedPreferences, key: String): MutableMap<String, Double> {
        val map = mutableMapOf<String, Double>()
        val raw = p.getString(key, null) ?: return map
        try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.optDouble(k, 0.0) }
        } catch (_: Exception) {}
        return map
    }

    private fun writeScoreMap(p: android.content.SharedPreferences, key: String, map: Map<String, Double>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        p.edit().putString(key, obj.toString()).apply()
    }

    private fun readStringList(p: android.content.SharedPreferences, key: String): List<String> {
        val raw = p.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeStringList(p: android.content.SharedPreferences, key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        p.edit().putString(key, arr.toString()).apply()
    }

    private fun readStringSet(p: android.content.SharedPreferences, key: String): Set<String> =
        readStringList(p, key).toSet()

    private fun writeStringSet(p: android.content.SharedPreferences, key: String, set: Set<String>) {
        writeStringList(p, key, set.toList())
    }

    private fun syncSignalsToFirestore(context: Context) {
        try {
            val user = FirebaseAuth.getInstance().currentUser ?: return
            val dbId = context.getString(com.example.R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val payload = hashMapOf(
                "countryCode" to _regionFlow.value.countryCode,
                "languageCode" to _regionFlow.value.languageCode,
                "autoLocation" to _regionFlow.value.autoDetect,
                "topGenres" to getTopGenres(context, 8),
                "followed" to _followedFlow.value.toList(),
                "recentSearches" to getRecentSearches(context, 12),
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
            db.collection("users").document(user.uid)
                .collection("preferences").document("signals")
                .set(payload, SetOptions.merge())
                .addOnFailureListener { e ->
                    android.util.Log.w("UserSignals", "Firestore signal sync failed: ${e.message}")
                }
        } catch (e: Exception) {
            android.util.Log.w("UserSignals", "Firestore signal sync skipped: ${e.message}")
        }
    }
}
