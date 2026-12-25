package com.example.data.network

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Handles MovieBox API request signing (HMAC-MD5 / X-Client-Token),
 * regional guest token bootstrapping, JWT expiration checks, and response caching.
 */
class MovieBoxTokenSigner(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val responseCache: ConcurrentHashMap<String, Pair<Long, String>>,
    private val diskCachePrefs: SharedPreferences,
    private val regionalGuestTokens: ConcurrentHashMap<String, String>,
    private val tokenLocks: ConcurrentHashMap<String, Any>
) {

    companion object {
        private const val STOCK_CERT_SHA256 = "03d4b741632d136bc23e2de4c6adcdb7712f1980b619c183221801730bbd0410"
        private const val BUILD_TAG_SALT = "oneroom"
        private const val CLIENT_VERSION_NAME = MovieBoxClientConfig.VERSION_NAME
        private const val CLIENT_VERSION_CODE = MovieBoxClientConfig.VERSION_CODE

        private data class DeviceProfile(
            val brand: String,
            val model: String,
            val osVersion: String,
            val buildId: String,
            val gaid: String
        )

        private val DEVICE_MODELS = listOf(
            "Samsung" to "SM-S918B",
            "Samsung" to "SM-A546E",
            "Samsung" to "SM-M346B",
            "Google" to "Pixel 7",
            "Google" to "Pixel 8",
            "OnePlus" to "CPH2449",
            "OnePlus" to "NE2215",
            "Xiaomi" to "23049PCD8G",
            "Redmi" to "23078RKD5C",
            "Redmi" to "22101316G",
            "POCO" to "2311DRK48G",
            "Nothing" to "A065",
            "realme" to "RMX3741",
            "motorola" to "XT2343-2"
        )

        private val ANDROID_BUILDS = listOf(
            "11" to "RP1A.200720.011",
            "12" to "SP1A.210812.016",
            "13" to "TQ2A.230405.003",
            "13" to "TQ3A.230805.001",
            "14" to "UP1A.231005.007",
            "14" to "AP2A.240805.005",
            "15" to "AP3A.241005.015"
        )

        private val RETRY_STATUS_CODES = setOf(403, 404, 405, 406, 407, 408, 429, 500, 502, 503, 504)
        private const val BOOTSTRAP_RETRY_COOLDOWN_MS = 30_000L
        private const val HOST_CIRCUIT_BREAKER_MS = 30_000L
        private const val MAX_MEM_CACHE_ENTRIES = 256
        private const val MAX_DISK_ENTRY_CHARS = 65_536
        private const val SHORT_CACHE_TTL_MS = 90_000L
        private const val LONG_CACHE_TTL_MS = 600_000L
        private const val HEDGE_DELAY_MS = 900L

        @Volatile
        private var activeHostUrl: String? = null

        private val lastBootstrapFailureMs = ConcurrentHashMap<String, Long>()
        private val hostFailureUntilMs = ConcurrentHashMap<String, Long>()
        private val inFlightRequests = ConcurrentHashMap<String, CompletableFuture<String>>()
        private val hedgeExecutor = java.util.concurrent.Executors.newCachedThreadPool { r ->
            Thread(r, "mb-hedge-worker").apply { isDaemon = true }
        }
    }

    private fun getOrCreateDeviceProfile(prefs: SharedPreferences): DeviceProfile {
        val savedBrand = prefs.getString("mb_profile_brand", null)
        val savedModel = prefs.getString("mb_profile_model", null)
        val savedOs = prefs.getString("mb_profile_os", null)
        val savedBuild = prefs.getString("mb_profile_build", null)
        var savedGaid = prefs.getString("mb_profile_gaid", null)
        if (savedGaid.isNullOrBlank()) {
            savedGaid = java.util.UUID.randomUUID().toString()
            prefs.edit().putString("mb_profile_gaid", savedGaid).apply()
        }
        if (!savedBrand.isNullOrBlank() && !savedModel.isNullOrBlank() &&
            !savedOs.isNullOrBlank() && !savedBuild.isNullOrBlank()
        ) {
            return DeviceProfile(savedBrand, savedModel, savedOs, savedBuild, savedGaid)
        }
        val (brand, model) = DEVICE_MODELS.random()
        val (osVer, buildId) = ANDROID_BUILDS.random()
        prefs.edit()
            .putString("mb_profile_brand", brand)
            .putString("mb_profile_model", model)
            .putString("mb_profile_os", osVer)
            .putString("mb_profile_build", buildId)
            .apply()
        return DeviceProfile(brand, model, osVer, buildId, savedGaid)
    }

    private fun generateXClientBuild(timestampMs: Long): String {
        val randPart = (0..999).random()
        val sec = timestampMs / 1000L
        val ms = (timestampMs % 1000L).toString().padStart(3, '0')
        val stamp = "${sec}${ms}000$randPart"
        val tagHash = md5("$STOCK_CERT_SHA256$BUILD_TAG_SALT$stamp")
        return "$stamp.$tagHash"
    }

    fun makeOfficialRequest(
        method: String,
        endpoint: String,
        queryParams: Map<String, String> = emptyMap(),
        bodyString: String = "",
        targetRegion: String = "",
        bypassCache: Boolean = false
    ): String = makeOfficialRequestInternal(
        method = method,
        endpoint = endpoint,
        queryParams = queryParams,
        bodyString = bodyString,
        targetRegion = targetRegion,
        retryDepth = 0,
        skipSpoofedIp = false,
        bypassCache = bypassCache
    )

    private fun makeOfficialRequestInternal(
        method: String,
        endpoint: String,
        queryParams: Map<String, String> = emptyMap(),
        bodyString: String = "",
        targetRegion: String = "",
        retryDepth: Int = 0,
        skipSpoofedIp: Boolean = false,
        bypassCache: Boolean = false
    ): String {
        val prefs = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)
        val spCode = prefs.getString("sp_code", "")?.takeIf { it.isNotEmpty() } ?: "404"
        val region = if (targetRegion.isNotEmpty()) targetRegion.uppercase() else (prefs.getString("custom_local_iso", "")?.takeIf { it.isNotEmpty() }?.uppercase() ?: "IN")
        val timezone = MovieBoxClientConfig.timezoneForRegion(region)

        val isCacheable = (method == "GET" && !endpoint.contains("profile") && !endpoint.contains("see-list-v2")) ||
                endpoint.contains("/subject-api/get") ||
                endpoint.contains("/subject-api/trending") ||
                endpoint.contains("/subject-api/top-rec") ||
                endpoint.contains("/subject-api/search") ||
                endpoint.contains("/subject-api/search-rank") ||
                endpoint.contains("/subject-api/season-info") ||
                endpoint.contains("/subject-api/play-info") ||
                endpoint.contains("/subject-api/get-ext-captions")

        val cacheTtlMs = if (endpoint.contains("play-info") || endpoint.contains("resource-position") || endpoint.contains("resource/v2")) {
            SHORT_CACHE_TTL_MS
        } else {
            LONG_CACHE_TTL_MS
        }
        val cacheKey = "$method|$endpoint|${queryParams.entries.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }}|$bodyString|$region|$spCode"

        if (isCacheable && !bypassCache) {
            val now = System.currentTimeMillis()
            val cached = responseCache[cacheKey]
            if (cached != null) {
                if ((now - cached.first) < cacheTtlMs && isValidCacheableResponse(cached.second)) {
                    return cached.second
                } else if (!isValidCacheableResponse(cached.second)) {
                    responseCache.remove(cacheKey)
                }
            }

            val cachedDiskStr = diskCachePrefs.getString(cacheKey, null)
            if (cachedDiskStr != null) {
                val pipeIndex = cachedDiskStr.indexOf('|')
                if (pipeIndex != -1) {
                    val timeVal = cachedDiskStr.substring(0, pipeIndex).toLongOrNull() ?: 0L
                    val body = cachedDiskStr.substring(pipeIndex + 1)
                    if (!isValidCacheableResponse(body)) {
                        diskCachePrefs.edit().remove(cacheKey).apply()
                    } else if ((now - timeVal) < cacheTtlMs) {
                        if (responseCache.size < MAX_MEM_CACHE_ENTRIES) {
                            responseCache[cacheKey] = Pair(timeVal, body)
                        }
                        return body
                    }
                } else {
                    diskCachePrefs.edit().remove(cacheKey).apply()
                }
            }
        } else if (isCacheable && bypassCache && retryDepth == 0) {
            responseCache.remove(cacheKey)
            diskCachePrefs.edit().remove(cacheKey).apply()
        }

        // Coalesce concurrent identical cacheable requests so only 1 upstream HTTP call executes
        var ownsInFlight = false
        var inFlightFuture: CompletableFuture<String>? = null
        var coalescedResult = ""
        if (isCacheable && retryDepth == 0 && !bypassCache) {
            val freshFuture = CompletableFuture<String>()
            val existing = inFlightRequests.putIfAbsent(cacheKey, freshFuture)
            if (existing != null) {
                return try {
                    existing.get(12, java.util.concurrent.TimeUnit.SECONDS)
                } catch (_: Exception) {
                    ""
                }
            }
            ownsInFlight = true
            inFlightFuture = freshFuture
        }

        try {

        val nowMs = System.currentTimeMillis()
        val timestamp = nowMs.toString()
        val reversed = timestamp.reversed()
        val clientToken = "$timestamp,${md5(reversed)}"
        val clientBuild = generateXClientBuild(nowMs)

        var actualBodyLength = ""
        var bodyHash = ""
        if (bodyString.isNotEmpty()) {
            val bytes = bodyString.toByteArray(Charsets.UTF_8)
            actualBodyLength = bytes.size.toString()
            val limit = minOf(bytes.size, 102400)
            val subBytes = bytes.copyOfRange(0, limit)
            bodyHash = md5Bytes(subBytes)
        }

        val accept = "application/json"
        // Per IkuzaDev/MovieBox-api & solo12345689/moviebox-internal-api:
        // canonical Content-Type MUST be strictly "application/json" (no charset suffix) or "" on GET.
        val hasBody = method == "POST" || method == "PUT"
        val contentType = if (hasBody) "application/json" else ""
        val mediaType = "application/json".toMediaTypeOrNull()
        val requestBody = if (hasBody) {
            RequestBody.create(mediaType, bodyString)
        } else null

        val lang = MovieBoxClientConfig.languageForRegion(region)

        val deviceProfile = getOrCreateDeviceProfile(prefs)
        val userAgent = MovieBoxClientConfig.defaultUserAgent(
            osVersion = deviceProfile.osVersion,
            model = deviceProfile.model,
            buildId = deviceProfile.buildId
        )

        val clientInfoMap = mapOf(
            "package_name" to "com.community.oneroom",
            "version_name" to CLIENT_VERSION_NAME,
            "version_code" to CLIENT_VERSION_CODE,
            "os" to "android",
            "os_version" to deviceProfile.osVersion,
            "install_ch" to "ps",
            "device_id" to getDeviceId(region),
            "install_store" to "ps",
            "gaid" to deviceProfile.gaid,
            "brand" to deviceProfile.brand,
            "model" to deviceProfile.model,
            "system_language" to lang,
            "net" to "NETWORK_WIFI",
            "region" to region,
            "timezone" to timezone,
            "sp_code" to spCode,
            "X-Play-Mode" to "2",
            "X-Client-Build" to clientBuild
        )

        val clientInfoJson = LocalServerJsonUtils.toJsonString(clientInfoMap)

        val acceptLanguage = when (region) {
            "IN" -> "en-IN,hi-IN;q=0.9,en;q=0.8"
            "AU" -> "en-AU,en;q=0.9"
            "DE" -> "de-DE,de;q=0.9,en;q=0.8"
            "NL" -> "nl-NL,nl;q=0.9,en;q=0.8"
            "FR" -> "fr-FR,fr;q=0.9,en;q=0.8"
            "IT" -> "it-IT,it;q=0.9,en;q=0.8"
            "MX" -> "es-MX,es;q=0.9,en;q=0.8"
            "ID" -> "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7"
            "PH" -> "en-PH,fil-PH;q=0.9,en;q=0.8"
            "MY" -> "ms-MY,ms;q=0.9,en;q=0.8"
            "BR" -> "pt-BR,pt;q=0.9,en;q=0.8"
            "RU" -> "ru-RU,ru;q=0.9,en;q=0.8"
            "KE" -> "en-KE,sw-KE;q=0.9,en;q=0.8"
            "NG" -> "en-NG,en;q=0.9"
            "CI" -> "fr-CI,fr;q=0.9,en;q=0.8"
            "DZ" -> "ar-DZ,fr-DZ;q=0.9,en;q=0.8"
            "PK" -> "ur-PK,en-PK;q=0.9,en;q=0.8"
            "BD" -> "bn-BD,en-BD;q=0.9,en;q=0.8"
            else -> "en-US,en;q=0.9"
        }

        val userToken = prefs.getString("user_auth_token", null)
        val isUserLoggedIn = !userToken.isNullOrEmpty() && !isTokenExpired(userToken)
        var activeToken = if (isUserLoggedIn) userToken else (regionalGuestTokens[region] ?: prefs.getString("visitor_token_$region", null))

        val isVisitorLoginEndpoint = endpoint == MovieBoxClientConfig.VISITOR_LOGIN_MOBILE ||
            endpoint == MovieBoxClientConfig.VISITOR_LOGIN_TV ||
            endpoint.contains("visitor-login")

        if (activeToken.isNullOrEmpty() || isTokenExpired(activeToken)) {
            if (!isVisitorLoginEndpoint) {
                regionalGuestTokens.remove(region)
                prefs.edit().remove("visitor_token_$region").apply()
                if (!isInBootstrapCooldown(region)) {
                    bootstrapGuestToken(region)
                }
                activeToken = regionalGuestTokens[region] ?: prefs.getString("visitor_token_$region", null)
            } else {
                activeToken = null
            }
        }

        val regionalIp = if (skipSpoofedIp) "" else getRegionalIp(region)
        var finalResBody = ""
        var lastResponseCode = 0

        val nowCheckMs = System.currentTimeMillis()
        var hostPool = MovieBoxClientConfig.dynamicHostPool()
        val hasHealthyHost = hostPool.any { (hostFailureUntilMs[it] ?: 0L) <= nowCheckMs }
        if (!hasHealthyHost && !isVisitorLoginEndpoint) {
            hostPool = MovieBoxClientConfig.refreshMirrorsViaGslb(
                okHttpClient = okHttpClient,
                deviceId = getDeviceId(region),
                region = region,
                model = deviceProfile.model
            )
        }
        val preferred = activeHostUrl
        val orderedHosts = if (preferred != null && preferred in hostPool) {
            buildList {
                add(preferred)
                hostPool.forEach { if (it != preferred) add(it) }
            }
        } else {
            hostPool
        }

        val healedAltEndpoint = if (endpoint.startsWith("/wefeed-mobile-bff/")) {
            endpoint.removePrefix("/wefeed-mobile-bff")
        } else if (!endpoint.startsWith("/wefeed-")) {
            "/wefeed-mobile-bff$endpoint"
        } else null

        fun buildSignedRequest(baseUrl: String, targetEndpoint: String): Request {
            val fullUrlWithoutQuery = "$baseUrl$targetEndpoint"
            val urlBuilder = fullUrlWithoutQuery.toHttpUrl().newBuilder()
            val hostNetloc = baseUrl.removePrefix("https://").removePrefix("http://")

            if (!queryParams.containsKey("host")) {
                urlBuilder.addQueryParameter("host", hostNetloc)
            }
            queryParams.forEach { (k, v) ->
                urlBuilder.addQueryParameter(k, v)
            }

            val httpUrl = urlBuilder.build()
            val sortedQueryString = httpUrl.queryParameterNames.sorted().joinToString("&") { name ->
                val value = httpUrl.queryParameter(name) ?: ""
                "$name=$value"
            }
            val canonicalPathAndQuery = httpUrl.encodedPath + if (sortedQueryString.isNotEmpty()) "?$sortedQueryString" else ""
            val canonicalString = "$method\n$accept\n$contentType\n$actualBodyLength\n$timestamp\n$bodyHash\n$canonicalPathAndQuery"

            var signatureHeader = ""
            try {
                val keyStr = MovieBoxClientConfig.SIGN_KEY
                val keyBytes = try {
                    Base64.decode(keyStr, Base64.DEFAULT)
                } catch (_: Exception) {
                    keyStr.toByteArray()
                }
                val signatureDigest = hmacMd5(keyBytes, canonicalString.toByteArray(Charsets.UTF_8))
                val base64Sig = Base64.encodeToString(signatureDigest, Base64.NO_WRAP)
                signatureHeader = "$timestamp|2|$base64Sig"
            } catch (e: Exception) {
                Log.e("MovieBoxTokenSigner", "Error generating signature", e)
            }

            val reqBuilder = Request.Builder()
                .url(httpUrl)
                .header("User-Agent", userAgent)
                .header("Accept", accept)
                .header("Accept-Language", acceptLanguage)
                .apply {
                    if (contentType.isNotEmpty()) header("Content-Type", contentType)
                }
                .header("X-M-Version", CLIENT_VERSION_NAME)
                .header("X-Sign-Version", "2.0")
                .header("appid", MovieBoxClientConfig.APP_ID)
                .header("region", region)
                .header("lang", lang)
                .header("os", "android")
                .header("X-Timestamp", timestamp)
                .header("Referer", "$baseUrl/")
                .header("X-Client-Token", clientToken)
                .header("X-Client-Build", clientBuild)
                .header("x-tr-signature", signatureHeader)
                .header("X-Play-Mode", "2")
                .header("X-Family-Mode", "0")
                .header("X-Idle-Data", "1")
                .header("X-Client-Info", clientInfoJson)

            // Do NOT send CF-Connecting-IP (triggers Cloudflare WAF 403 Error 1000 from clients).
            if (regionalIp.isNotEmpty()) {
                reqBuilder.header("X-Forwarded-For", regionalIp)
            }

            if (!activeToken.isNullOrEmpty()) {
                reqBuilder.header("Authorization", "Bearer $activeToken")
                reqBuilder.header("X-Client-Status", "0")
            } else {
                reqBuilder.header("X-Client-Status", "1")
            }

            reqBuilder.method(method, requestBody)
            return reqBuilder.build()
        }

        fun captureXUserHeader(response: okhttp3.Response) {
            val xUser = response.header("x-user") ?: response.header("X-User")
            if (!xUser.isNullOrEmpty()) {
                try {
                    val uData = LocalServerJsonUtils.parseJsonToMap(xUser)
                    val t = uData["token"]?.toString()
                    if (!t.isNullOrEmpty()) {
                        if (isUserLoggedIn) {
                            prefs.edit().putString("user_auth_token", t).putString("auth_token", t).apply()
                        } else {
                            regionalGuestTokens[region] = t
                            prefs.edit().putString("visitor_token_$region", t).putString("visitor_token", t).putString("auth_token", t).apply()
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        val healthyHosts = if (hasHealthyHost) {
            orderedHosts.filter { (hostFailureUntilMs[it] ?: 0L) <= nowCheckMs }
        } else {
            orderedHosts
        }
        val raceBatch = healthyHosts.take(3)
        val remainingHosts = healthyHosts.drop(3)

        fun executeOnHost(baseUrl: String): Triple<String, Int, String> {
            val activeCallRef = java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>(null)
            return try {
                var responseCode = 0
                var resBody = ""
                val call = okHttpClient.newCall(buildSignedRequest(baseUrl, endpoint))
                activeCallRef.set(call)
                call.execute().use { response ->
                    responseCode = response.code
                    resBody = response.body?.string() ?: ""
                    captureXUserHeader(response)
                }

                // Smart Path Healing from DonMcKendiez/2moviebox-internal-api on HTTP 404
                if (healedAltEndpoint != null && (responseCode == 404 || resBody.contains("404 page not found"))) {
                    val altCall = okHttpClient.newCall(buildSignedRequest(baseUrl, healedAltEndpoint))
                    activeCallRef.set(altCall)
                    altCall.execute().use { altResp ->
                        val altBody = altResp.body?.string() ?: ""
                        if (altResp.code !in RETRY_STATUS_CODES && altBody.isNotBlank()) {
                            responseCode = altResp.code
                            resBody = altBody
                            captureXUserHeader(altResp)
                        }
                    }
                }
                Triple(baseUrl, responseCode, resBody)
            } catch (e: Exception) {
                Triple(baseUrl, 0, "")
            }
        }

        // Hedged race: fire primary immediately; if slow (>900ms) or failing, hedge up to 2 backup mirrors in parallel.
        var raceWon = false
        if (raceBatch.isNotEmpty()) {
            val doneLatch = java.util.concurrent.CountDownLatch(raceBatch.size)
            val winningTriple = java.util.concurrent.atomic.AtomicReference<Triple<String, Int, String>?>(null)
            val lastSeenBody = java.util.concurrent.atomic.AtomicReference("")
            val lastSeenCode = java.util.concurrent.atomic.AtomicInteger(0)
            val startedCount = java.util.concurrent.atomic.AtomicInteger(0)
            val firstDone = java.util.concurrent.CountDownLatch(1)

            fun launchHost(host: String) {
                startedCount.incrementAndGet()
                hedgeExecutor.execute {
                    val res = executeOnHost(host)
                    val (bUrl, code, body) = res
                    if (body.isNotBlank()) lastSeenBody.set(body)
                    if (code != 0) lastSeenCode.set(code)
                    if (code !in RETRY_STATUS_CODES && code != 0 && body.isNotBlank()) {
                        if (winningTriple.compareAndSet(null, res)) {
                            activeHostUrl = bUrl
                            MovieBoxClientConfig.promoteFastestHost(bUrl)
                            hostFailureUntilMs.remove(bUrl)
                        }
                        firstDone.countDown()
                    } else {
                        hostFailureUntilMs[bUrl] = System.currentTimeMillis() + HOST_CIRCUIT_BREAKER_MS
                        val reason = if (code == 0) "network error" else if (body.isBlank()) "empty body (HTTP $code)" else "HTTP $code"
                        Log.w("MovieBoxTokenSigner", "Host $bUrl returned $reason, failing over...")
                    }
                    doneLatch.countDown()
                    if (doneLatch.count == 0L) firstDone.countDown()
                }
            }

            // Launch primary immediately
            launchHost(raceBatch[0])
            if (raceBatch.size > 1) {
                val primaryReady = try {
                    firstDone.await(HEDGE_DELAY_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) { false }
                if (!primaryReady && winningTriple.get() == null) {
                    // Primary either slow or failed: fire backup mirrors concurrently
                    for (i in 1 until raceBatch.size) {
                        launchHost(raceBatch[i])
                    }
                } else {
                    // Primary succeeded or finished early; count unstarted backups down
                    val unstarted = raceBatch.size - startedCount.get()
                    repeat(unstarted) { doneLatch.countDown() }
                }
            }
            if (winningTriple.get() == null) {
                try {
                    val waitMs = if (isVisitorLoginEndpoint) 8_000L else 9_500L
                    val winnerArrived = firstDone.await(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (!winnerArrived && doneLatch.count > 0L) {
                        doneLatch.await(1_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                } catch (_: InterruptedException) {}
            }

            val win = winningTriple.get()
            if (win != null) {
                lastResponseCode = win.second
                finalResBody = win.third
                raceWon = true
            } else {
                lastResponseCode = lastSeenCode.get()
                if (lastSeenBody.get().isNotBlank()) finalResBody = lastSeenBody.get()
            }
        }

        if (!raceWon) {
            for (baseUrl in remainingHosts) {
                val (_, code, body) = executeOnHost(baseUrl)
                lastResponseCode = code
                if (body.isNotBlank()) finalResBody = body
                if (code !in RETRY_STATUS_CODES && code != 0 && body.isNotBlank()) {
                    activeHostUrl = baseUrl
                    MovieBoxClientConfig.promoteFastestHost(baseUrl)
                    hostFailureUntilMs.remove(baseUrl)
                    break
                }
                hostFailureUntilMs[baseUrl] = System.currentTimeMillis() + HOST_CIRCUIT_BREAKER_MS
            }
        }

        var resBody = finalResBody

        // Auto-recover from 401/403 JWT expiry, or HTTP-200 error/empty bodies caused by spoofed X-Forwarded-For
        val isTokenError = lastResponseCode == 401 || lastResponseCode == 403 ||
            resBody.contains("JWT token has expired") ||
            resBody.contains("\"code\":401") || resBody.contains("\"code\": 401") ||
            resBody.contains("\"code\":403") || resBody.contains("\"code\": 403")
        val isEmptyOrErrorBody = !isVisitorLoginEndpoint && !isValidCacheableResponse(resBody)

        if (retryDepth == 0 && !isVisitorLoginEndpoint && (isTokenError || (isEmptyOrErrorBody && !skipSpoofedIp))) {
            if (isTokenError && !isInBootstrapCooldown(region)) {
                Log.w("MovieBoxTokenSigner", "$lastResponseCode expired/rejected token for $region: bootstrapping a fresh guest token...")
                if (isUserLoggedIn) {
                    prefs.edit().remove("user_auth_token").remove("user_info_json").apply()
                }
                regionalGuestTokens.remove(region)
                prefs.edit().remove("visitor_token_$region").remove("visitor_token").remove("auth_token").apply()
                bootstrapGuestToken(region)
            }
            val freshBody = makeOfficialRequestInternal(
                method = method,
                endpoint = endpoint,
                queryParams = queryParams,
                bodyString = bodyString,
                targetRegion = region,
                retryDepth = 1,
                skipSpoofedIp = true,
                bypassCache = bypassCache
            )
            if (freshBody.isNotBlank() && (isValidCacheableResponse(freshBody) || resBody.isBlank())) {
                resBody = freshBody
            }
        }

        if (isCacheable && isValidCacheableResponse(resBody)) {
            val now = System.currentTimeMillis()
            if (responseCache.size >= MAX_MEM_CACHE_ENTRIES) {
                responseCache.clear()
            }
            responseCache[cacheKey] = Pair(now, resBody)
            if (resBody.length <= MAX_DISK_ENTRY_CHARS) {
                diskCachePrefs.edit()
                    .putString(cacheKey, "$now|$resBody")
                    .apply()
            }
        } else if (isCacheable && resBody.isNotEmpty()) {
            // Never keep poisoned or empty responses in cache
            responseCache.remove(cacheKey)
            diskCachePrefs.edit().remove(cacheKey).apply()
        }

        coalescedResult = resBody
        return resBody
        } finally {
            if (ownsInFlight && inFlightFuture != null) {
                inFlightFuture.complete(coalescedResult)
                inFlightRequests.remove(cacheKey, inFlightFuture)
            }
        }
    }

    private fun isValidCacheableResponse(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return false
        if (trimmed.contains("Internal Server Error", ignoreCase = true) ||
            trimmed.contains("JWT token has expired", ignoreCase = true) ||
            trimmed.contains("<html", ignoreCase = true) ||
            trimmed.contains("404 page not found", ignoreCase = true)
        ) return false
        return try {
            val root = org.json.JSONObject(trimmed)
            if (root.has("code")) {
                val code = root.optInt("code", -1)
                if (code != 0 && code != 200) return false
            }
            val dataOpt = root.opt("data") ?: return false
            if (dataOpt == org.json.JSONObject.NULL) return false
            when (dataOpt) {
                is org.json.JSONArray -> dataOpt.length() > 0
                is org.json.JSONObject -> {
                    if (dataOpt.length() == 0) return false
                    // Reject envelopes whose only collection fields are empty arrays
                    val collectionKeys = listOf("items", "list", "sections", "subjects", "operatingList")
                    val presentKeys = collectionKeys.filter { dataOpt.has(it) }
                    if (presentKeys.isNotEmpty()) {
                        val anyNonEmpty = presentKeys.any { k ->
                            val arr = dataOpt.optJSONArray(k)
                            arr != null && arr.length() > 0
                        }
                        if (!anyNonEmpty) {
                            // Allow detail responses that carry non-empty metadata fields (e.g., subject/subjectId/seasons)
                            val hasDetailObject = dataOpt.has("subject") || dataOpt.has("subjectId") || dataOpt.has("seasons") || dataOpt.has("streams")
                            if (!hasDetailObject) return false
                        }
                    }
                    true
                }
                else -> true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun refreshMirrorsForce(region: String = "IN") {
        val prefs = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)
        val profile = getOrCreateDeviceProfile(prefs)
        MovieBoxClientConfig.refreshMirrorsViaGslb(
            okHttpClient = okHttpClient,
            deviceId = getDeviceId(region),
            region = region,
            model = profile.model,
            forceRefresh = true
        )
        hostFailureUntilMs.clear()
        lastBootstrapFailureMs.remove(region)
    }

    fun isTokenExpired(jwt: String?): Boolean {
        if (jwt.isNullOrEmpty()) return true
        if (jwt == "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJ1aWQiOjcwNjU5NDg0MTAyMTM4MTYyMzIsInV0cCI6MSwiZXhwIjoxNzkxNzMyMjMzLCJpYXQiOjE3ODM5NTU5MzN9.7iyEzTj4vWAbOF0oXwNnZ0p3Nc1QaO6K9eMiGFyVfGs") return true
        return try {
            val parts = jwt.split(".")
            if (parts.size < 2) return true
            val payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val payload = String(payloadBytes, Charsets.UTF_8)
            val expIdx = payload.indexOf("\"exp\":")
            if (expIdx != -1) {
                val start = expIdx + 6
                val end = payload.indexOfAny(charArrayOf(',', '}'), start)
                val expSec = payload.substring(start, if (end != -1) end else payload.length).trim().toLongOrNull()
                if (expSec != null) {
                    (expSec * 1000) <= (System.currentTimeMillis() + 60000)
                } else false
            } else false
        } catch (_: Exception) {
            true
        }
    }

    private fun getRegionalIp(region: String): String {
        val r1 = (1..254).random()
        val r2 = (1..254).random()
        return when (region.uppercase()) {
            "IN" -> "49.36.$r1.$r2"
            "AU", "US" -> "101.160.$r1.$r2"
            "DE" -> "85.214.$r1.$r2"
            "NL" -> "145.14.$r1.$r2"
            "FR" -> "51.15.$r1.$r2"
            "IT" -> "151.15.$r1.$r2"
            "MX" -> "189.130.$r1.$r2"
            "ID" -> "103.10.$r1.$r2"
            "PH" -> "112.198.$r1.$r2"
            "MY" -> "175.136.$r1.$r2"
            "BR" -> "177.136.$r1.$r2"
            "RU" -> "95.173.$r1.$r2"
            "KE" -> "197.237.$r1.$r2"
            "NG" -> "102.89.$r1.$r2"
            "CI" -> "160.154.$r1.$r2"
            "DZ" -> "197.112.$r1.$r2"
            "PK" -> "111.119.$r1.$r2"
            "BD" -> "103.242.$r1.$r2"
            else -> "49.36.$r1.$r2"
        }
    }

    private fun isInBootstrapCooldown(region: String): Boolean {
        val lastFail = lastBootstrapFailureMs[region] ?: return false
        return (System.currentTimeMillis() - lastFail) < BOOTSTRAP_RETRY_COOLDOWN_MS
    }

    private fun extractTokenFromResponse(rawResponse: String): String? {
        if (rawResponse.isBlank()) return null
        return try {
            val map = LocalServerJsonUtils.parseJsonToMap(rawResponse)
            val data = map["data"] as? Map<*, *>
            val nestedUser = data?.get("user") as? Map<*, *>
            listOf(
                data?.get("token"),
                data?.get("accessToken"),
                data?.get("authToken"),
                nestedUser?.get("token"),
                map["token"],
                map["accessToken"]
            ).firstNotNullOfOrNull { candidate ->
                candidate?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun bootstrapGuestToken(targetRegion: String = "") {
        val prefs = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)
        val region = if (targetRegion.isNotEmpty()) targetRegion.uppercase() else (prefs.getString("custom_local_iso", "")?.takeIf { it.isNotEmpty() }?.uppercase() ?: "IN")
        val lock = tokenLocks.computeIfAbsent(region) { Any() }

        synchronized(lock) {
            val existing = regionalGuestTokens[region] ?: prefs.getString("visitor_token_$region", null)
            if (!existing.isNullOrEmpty() && !isTokenExpired(existing)) {
                regionalGuestTokens[region] = existing
                return
            }

            if (isInBootstrapCooldown(region)) {
                return
            }

            try {
                Log.i("MovieBoxTokenSigner", "Bootstrapping dynamic guest token via visitor-login for region $region...")
                val devId = getDeviceId(region)
                val devicePayload = LocalServerJsonUtils.toJsonString(mapOf("device_id" to devId, "deviceId" to devId))

                // Try documented mobile + TV BFF visitor-login routes and payloads
                val loginAttempts = listOf(
                    Triple(MovieBoxClientConfig.VISITOR_LOGIN_MOBILE, "{}", false),
                    Triple(MovieBoxClientConfig.VISITOR_LOGIN_MOBILE, devicePayload, true),
                    Triple(MovieBoxClientConfig.VISITOR_LOGIN_TV, "{}", true)
                )

                var resolvedToken: String? = null
                var lastRawResponse = ""
                for ((loginEndpoint, loginBody, skipIp) in loginAttempts) {
                    val rawResponse = makeOfficialRequestInternal(
                        method = "POST",
                        endpoint = loginEndpoint,
                        queryParams = emptyMap(),
                        bodyString = loginBody,
                        targetRegion = region,
                        retryDepth = 1,
                        skipSpoofedIp = skipIp
                    )
                    lastRawResponse = rawResponse
                    val candidate = regionalGuestTokens[region]?.takeIf { it.isNotBlank() && !isTokenExpired(it) }
                        ?: extractTokenFromResponse(rawResponse)
                    if (!candidate.isNullOrEmpty()) {
                        resolvedToken = candidate
                        Log.i("MovieBoxTokenSigner", "Bootstrapped visitor token for $region via $loginEndpoint")
                        break
                    }
                }

                if (!resolvedToken.isNullOrEmpty()) {
                    lastBootstrapFailureMs.remove(region)
                    regionalGuestTokens[region] = resolvedToken
                    prefs.edit()
                        .putString("visitor_token_$region", resolvedToken)
                        .putString("visitor_token", resolvedToken)
                        .apply()

                    if (prefs.getString("user_auth_token", null).isNullOrEmpty()) {
                        prefs.edit().putString("auth_token", resolvedToken).apply()
                    }
                } else {
                    lastBootstrapFailureMs[region] = System.currentTimeMillis()
                    val detail = if (lastRawResponse.isBlank()) "empty response (backing off 45s)" else lastRawResponse.take(180)
                    Log.w("MovieBoxTokenSigner", "visitor-login unavailable for $region: $detail")
                }
            } catch (e: Exception) {
                lastBootstrapFailureMs[region] = System.currentTimeMillis()
                Log.w("MovieBoxTokenSigner", "visitor-login failed for $region (${e.message}), backing off 45s")
            }
        }
    }

    private fun getDeviceId(targetRegion: String = ""): String {
        val prefs = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)
        val region = if (targetRegion.isNotEmpty()) targetRegion.uppercase() else (prefs.getString("custom_local_iso", "")?.takeIf { it.isNotEmpty() }?.uppercase() ?: "IN")
        val key = if (region == "IN") "device_id" else "device_id_$region"
        var deviceId = prefs.getString(key, null)
        if (deviceId.isNullOrEmpty()) {
            deviceId = java.util.UUID.randomUUID().toString().replace("-", "")
            prefs.edit().putString(key, deviceId).apply()
        }
        return deviceId
    }

    private fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format("%02x", it) }
    }

    private fun md5Bytes(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(bytes)
        return digest.joinToString("") { String.format("%02x", it) }
    }

    private fun hmacMd5(keyBytes: ByteArray, dataBytes: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacMD5")
        val secretKey = SecretKeySpec(keyBytes, "HmacMD5")
        mac.init(secretKey)
        return mac.doFinal(dataBytes)
    }
}
