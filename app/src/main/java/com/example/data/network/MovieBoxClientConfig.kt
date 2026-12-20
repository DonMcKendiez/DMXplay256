package com.example.data.network

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Centralized MovieBox Android client metadata shared across token signing,
 * search, Retrofit interceptors, playback, and downloads so upstream requests
 * stay aligned with DonMcKendiez/2moviebox-internal-api (mobile, TV & H5 BFFs + GSLB).
 */
object MovieBoxClientConfig {
    const val PACKAGE_NAME = "com.community.oneroom"
    const val VERSION_NAME = "4.0.05.1217.02"
    const val VERSION_CODE = 50020145
    const val CRONET_VERSION = "135.0.7012.3"
    const val APP_ID = "4U01pxRu278GqCZKY9"
    const val SIGN_KEY = "76iRl07s0xSN9jqmEWAt79EBJZulIQIsV64FZr2O"

    const val VISITOR_LOGIN_MOBILE = "/wefeed-mobile-bff/user-api/visitor-login"
    const val VISITOR_LOGIN_TV = "/wefeed-tv-bff/user/visitor-login"
    const val GSLB_CONVERT_URL = "https://gslb.shalltry.com/gslb/domain/convert"
    private const val GSLB_CACHE_TTL_MS = 6L * 60 * 60_000L
    private const val GSLB_RETRY_COOLDOWN_MS = 5L * 60_000L
    private val JSON_MEDIA = "application/json".toMediaType()

    val HOST_POOL = listOf(
        "https://apig.inmoviebox.com",
        "https://api6.aoneroom.com",
        "https://api5.aoneroom.com",
        "https://api4.aoneroom.com",
        "https://api4sg.aoneroom.com",
        "https://api3.aoneroom.com",
        "https://api.inmoviebox.com"
    )

    @Volatile
    private var dynamicHosts: List<String> = HOST_POOL

    @Volatile
    private var lastGslbAttemptMs: Long = 0L

    @Volatile
    private var lastGslbSuccessMs: Long = 0L

    fun dynamicHostPool(): List<String> = dynamicHosts

    fun promoteFastestHost(hostUrl: String) {
        val clean = hostUrl.trimEnd('/')
        if (!clean.startsWith("https://")) return
        val current = dynamicHosts
        if (current.firstOrNull() == clean) return
        val reordered = buildList {
            add(clean)
            current.forEach { if (it != clean) add(it) }
        }
        dynamicHosts = reordered
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Exact X-Gslb-Sign formula from DonMcKendiez/2moviebox-internal-api:
     * sha256(packageName + sha256(deviceId))
     */
    fun generateGslbSign(packageName: String = PACKAGE_NAME, deviceId: String): String {
        val key = sha256Hex(deviceId)
        return sha256Hex(packageName + key)
    }

    /**
     * Queries MovieBox's Global Server Load Balancer to discover live regional mirror domains.
     * Cached for 6 hours with a 5-minute failure cooldown so calls never stall playback/search.
     */
    fun refreshMirrorsViaGslb(
        okHttpClient: OkHttpClient,
        deviceId: String,
        region: String = "IN",
        model: String = "Pixel 7",
        forceRefresh: Boolean = false
    ): List<String> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && lastGslbSuccessMs > 0L && (now - lastGslbSuccessMs) < GSLB_CACHE_TTL_MS) {
            return dynamicHosts
        }
        val cooldownMs = if (forceRefresh) 15_000L else GSLB_RETRY_COOLDOWN_MS
        if (lastGslbAttemptMs > 0L && (now - lastGslbAttemptMs) < cooldownMs) {
            return dynamicHosts
        }
        lastGslbAttemptMs = now
        return try {
            val domains = JSONArray().apply {
                listOf("apig.inmoviebox.com", "api6.aoneroom.com", "api5.aoneroom.com", "api4.aoneroom.com").forEach(::put)
            }
            val payload = JSONObject()
                .put("appId", PACKAGE_NAME)
                .put("key", sha256Hex(deviceId))
                .put("oldKey", "")
                .put("domains", domains)
                .put("mcc", if (region.equals("IN", ignoreCase = true)) "404" else "310")
                .put("locale", region.uppercase())
                .put("language", languageForRegion(region))
                .put("model", model)
                .toString()

            val gslbClient = okHttpClient.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.SECONDS)
                .build()

            val req = Request.Builder()
                .url(GSLB_CONVERT_URL)
                .post(payload.toRequestBody(JSON_MEDIA))
                .header("accept", "*/*")
                .header("Content-Type", "application/json")
                .header("X-Gslb-Sign", generateGslbSign(PACKAGE_NAME, deviceId))
                .header("User-Agent", "okhttp/4.11.0")
                .build()

            gslbClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return dynamicHosts
                val body = resp.body?.string() ?: return dynamicHosts
                val root = JSONObject(body)
                val code = root.optInt("code", -1)
                if (code != 0 && code != 200) return dynamicHosts
                val data = root.optJSONObject("data") ?: return dynamicHosts
                val domainMap = data.optJSONObject("domainPairs") ?: data
                val discovered = mutableListOf<String>()
                val keys = domainMap.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = domainMap.optString(k, "").trim()
                    if (v.isNotBlank() && v != "null" && v.contains('.') && !v.contains(' ')) {
                        val normalized = if (v.startsWith("http")) v.trimEnd('/') else "https://${v.trimEnd('/')}"
                        if (normalized !in discovered) discovered.add(normalized)
                    }
                }
                if (discovered.isNotEmpty()) {
                    lastGslbSuccessMs = now
                    val merged = buildList {
                        discovered.forEach(::add)
                        HOST_POOL.forEach { if (it !in this) add(it) }
                    }
                    dynamicHosts = merged
                    Log.i("MovieBoxClientConfig", "GSLB promoted ${discovered.size} live mirrors")
                }
                dynamicHosts
            }
        } catch (_: Exception) {
            dynamicHosts
        }
    }

    fun defaultUserAgent(
        osVersion: String = "14",
        model: String = "Pixel 7",
        buildId: String = "UP1A.231005.007"
    ): String {
        return "$PACKAGE_NAME/$VERSION_CODE (Linux; U; Android $osVersion; en_US; $model; Build/$buildId; Cronet/$CRONET_VERSION)"
    }

    fun timezoneForRegion(region: String): String = when (region.uppercase()) {
        "AU" -> "Australia/Sydney"
        "US" -> "America/New_York"
        "GB", "UK" -> "Europe/London"
        "DE" -> "Europe/Berlin"
        "NL" -> "Europe/Amsterdam"
        "FR" -> "Europe/Paris"
        "IT" -> "Europe/Rome"
        "MX" -> "America/Mexico_City"
        "ID" -> "Asia/Jakarta"
        "PH" -> "Asia/Manila"
        "MY" -> "Asia/Kuala_Lumpur"
        "BR" -> "America/Sao_Paulo"
        "RU" -> "Europe/Moscow"
        "UG" -> "Africa/Kampala"
        "KE" -> "Africa/Nairobi"
        "NG" -> "Africa/Lagos"
        "CI" -> "Africa/Abidjan"
        "DZ" -> "Africa/Algiers"
        "PK" -> "Asia/Karachi"
        "BD" -> "Asia/Dhaka"
        else -> "Asia/Kolkata"
    }

    fun languageForRegion(region: String): String = when (region.uppercase()) {
        "BR" -> "pt"
        "RU" -> "ru"
        "FR", "CI" -> "fr"
        "IT" -> "it"
        "MX" -> "es"
        "ID" -> "id"
        "DE" -> "de"
        "NL" -> "nl"
        "MY" -> "ms"
        "DZ" -> "ar"
        "PK" -> "ur"
        "BD" -> "bn"
        else -> "en"
    }
}
