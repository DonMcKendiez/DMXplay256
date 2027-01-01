package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MovieDatabase
import com.example.data.local.PaymentRecordEntity
import com.example.data.local.UserAccountEntity
import com.example.data.local.UserSubscriptionEntity
import com.example.data.preferences.PreferencesManager
import com.example.data.repository.AuthResult
import com.example.data.repository.PaymentMethod
import com.example.data.repository.SubscriptionPlan
import com.example.data.repository.SubscriptionPlans
import com.example.data.repository.UserDataRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val changelog: String,
    val downloadUrl: String,
    val isForceUpdate: Boolean
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PreferencesManager(application)
    val userDataRepository = UserDataRepository(
        MovieDatabase.getDatabase(application).subscriptionDao(),
        prefs
    )

    // Private per-user account & subscription state
    var activeUserId by mutableStateOf(prefs.activeUserId)
        private set

    var currentLocalAccount by mutableStateOf<UserAccountEntity?>(null)
        private set

    var currentSubscription by mutableStateOf<UserSubscriptionEntity?>(null)
        private set

    var paymentHistory by mutableStateOf<List<PaymentRecordEntity>>(emptyList())
        private set

    var isPaidPremium by mutableStateOf(prefs.isPaidPremium)
        private set

    var hdUnlockCredits by mutableStateOf(prefs.hdUnlockCredits)
        private set

    var hasActiveHdDayPass by mutableStateOf(prefs.hasActiveHdDayPass)
        private set

    var rewardAdsWatched by mutableStateOf(prefs.rewardAdsWatched)
        private set

    var showSubscriptionScreen by mutableStateOf(false)
    var authStatusMessage by mutableStateOf<String?>(null)
    var paymentStatusMessage by mutableStateOf<String?>(null)
    var isProcessingPayment by mutableStateOf(false)
        private set

    private var userObserverJob: kotlinx.coroutines.Job? = null
    private var playBillingManager: com.example.payments.GooglePlayBillingManager? = null

    init {
        attachUserObservers(prefs.activeUserId)
        playBillingManager = com.example.payments.GooglePlayBillingManager(
            context = application,
            onPurchaseVerified = { plan, ref ->
                viewModelScope.launch(Dispatchers.IO) {
                    val res = userDataRepository.recordVerifiedPayment(
                        userId = activeUserId,
                        planId = plan.id,
                        method = PaymentMethod.GOOGLE_PAY,
                        referenceCode = ref,
                        statusLabel = "play_billing_verified"
                    )
                    withContext(Dispatchers.Main) {
                        isProcessingPayment = false
                        res.onSuccess {
                            refreshEntitlementState()
                            paymentStatusMessage = "${plan.name} unlocked via Google Play!"
                        }.onFailure { err ->
                            paymentStatusMessage = err.message ?: "Failed to record purchase."
                        }
                    }
                }
            },
            onPurchaseMessage = { ok, msg ->
                viewModelScope.launch(Dispatchers.Main) {
                    isProcessingPayment = false
                    paymentStatusMessage = msg
                }
            }
        ).also { it.connectAndRestore() }
    }

    override fun onCleared() {
        super.onCleared()
        playBillingManager?.release()
    }

    fun refreshEntitlementState() {
        isPaidPremium = prefs.isPaidPremium
        hdUnlockCredits = prefs.hdUnlockCredits
        hasActiveHdDayPass = prefs.hasActiveHdDayPass
        refreshPremiumUnlockStatus()
    }

    fun hasInstantHdDownloadAccess(): Boolean = prefs.hasInstantHdDownloadAccess()

    fun consumeHdCreditIfNeeded(): Boolean {
        val ok = prefs.consumeOneHdUnlockCreditIfNeeded()
        refreshEntitlementState()
        return ok
    }

    private fun attachUserObservers(userId: String) {
        userObserverJob?.cancel()
        userObserverJob = viewModelScope.launch {
            userDataRepository.syncEntitlementsToPrefs(userId)
            launch {
                userDataRepository.observeAccount(userId).collectLatest { account ->
                    currentLocalAccount = account
                }
            }
            launch {
                userDataRepository.observeSubscription(userId).collectLatest { sub ->
                    currentSubscription = sub
                    val active = sub != null && sub.isActive &&
                        (sub.isLifetime || (sub.expiresAt ?: 0L) > System.currentTimeMillis())
                    isPaidPremium = active
                    prefs.paidPremiumPlanId = if (active) sub?.planId else null
                    prefs.paidPremiumExpiresAt = if (active) (sub?.expiresAt ?: Long.MAX_VALUE) else 0L
                    refreshPremiumUnlockStatus()
                }
            }
            launch {
                userDataRepository.observePayments(userId).collectLatest { list ->
                    paymentHistory = list
                }
            }
            launch {
                userDataRepository.observeRewardAccess(userId).collectLatest { reward ->
                    if (reward != null) {
                        rewardAdsWatched = reward.adsWatched
                        prefs.rewardAdsWatched = reward.adsWatched
                    } else {
                        rewardAdsWatched = prefs.rewardAdsWatched
                    }
                    refreshPremiumUnlockStatus()
                }
            }
        }
    }

    fun availablePlans(): List<SubscriptionPlan> = SubscriptionPlans.ALL

    fun requiresPreRollAd(): Boolean = !isPaidPremium

    fun maxAllowedQualityHeight(): Int = if (isPaidPremium) 2160 else 460

    fun signUpLocalAccount(displayName: String, email: String, password: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = userDataRepository.signUpLocal(displayName, email, password)
            withContext(Dispatchers.Main) {
                when (result) {
                    is AuthResult.Success -> {
                        activeUserId = result.account.userId
                        attachUserObservers(result.account.userId)
                        authStatusMessage = "Private account created for ${result.account.displayName}"
                        onDone(true, authStatusMessage ?: "Account created")
                    }
                    is AuthResult.Error -> {
                        authStatusMessage = result.message
                        onDone(false, result.message)
                    }
                }
            }
        }
    }

    fun signInLocalAccount(email: String, password: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = userDataRepository.signInLocal(email, password)
            withContext(Dispatchers.Main) {
                when (result) {
                    is AuthResult.Success -> {
                        activeUserId = result.account.userId
                        attachUserObservers(result.account.userId)
                        authStatusMessage = "Signed in as ${result.account.displayName}"
                        onDone(true, authStatusMessage ?: "Signed in")
                    }
                    is AuthResult.Error -> {
                        authStatusMessage = result.message
                        onDone(false, result.message)
                    }
                }
            }
        }
    }

    fun signOutLocalAccount() {
        userDataRepository.signOutToGuest()
        activeUserId = PreferencesManager.GUEST_USER_ID
        currentLocalAccount = null
        attachUserObservers(PreferencesManager.GUEST_USER_ID)
        authStatusMessage = "Switched to guest profile"
    }

    fun launchGooglePlayPurchase(activity: android.app.Activity?, planId: String, onDone: (Boolean, String) -> Unit) {
        val plan = SubscriptionPlans.findById(planId)
        if (plan == null) {
            onDone(false, "Unknown product selected.")
            return
        }
        if (activity == null) {
            onDone(false, "Unable to launch Google Pay checkout right now.")
            return
        }
        val manager = playBillingManager
        if (manager == null) {
            onDone(false, "Google Pay billing is still initializing.")
            return
        }
        isProcessingPayment = true
        paymentStatusMessage = "Opening Google Pay checkout for ${plan.name}..."
        manager.launchPurchase(activity, plan)
        onDone(true, "Connecting to Google Pay...")
    }

    fun startJjumaCheckout(
        planId: String,
        method: PaymentMethod,
        customerName: String,
        customerEmail: String,
        customerPhone: String,
        onCheckoutReady: (transactionId: String, paymentUrl: String) -> Unit,
        onDone: (ok: Boolean, isUnconfigured: Boolean, message: String) -> Unit
    ) {
        val plan = SubscriptionPlans.findById(planId)
        if (plan == null) {
            onDone(false, false, "Unknown plan selected.")
            return
        }
        isProcessingPayment = true
        paymentStatusMessage = "Creating ${method.label} checkout for ${plan.name}..."
        viewModelScope.launch {
            val result = com.example.payments.JjumaPaymentClient.createCheckout(
                planId = plan.id,
                paymentMethodId = method.id,
                customerName = customerName,
                customerEmail = customerEmail,
                customerPhone = customerPhone
            )
            isProcessingPayment = false
            when (result) {
                is com.example.payments.JjumaCheckoutResult.Ready -> {
                    paymentStatusMessage = "Complete checkout in your browser, then tap Verify Status."
                    onCheckoutReady(result.transactionId, result.paymentUrl)
                    onDone(true, false, paymentStatusMessage!!)
                }
                is com.example.payments.JjumaCheckoutResult.Unconfigured -> {
                    paymentStatusMessage = result.message
                    onDone(false, true, result.message)
                }
                is com.example.payments.JjumaCheckoutResult.Failure -> {
                    paymentStatusMessage = result.message
                    onDone(false, false, result.message)
                }
            }
        }
    }

    fun verifyJjumaCheckout(
        planId: String,
        method: PaymentMethod,
        transactionId: String,
        onDone: (paid: Boolean, isUnconfigured: Boolean, message: String) -> Unit
    ) {
        val plan = SubscriptionPlans.findById(planId)
        if (plan == null) {
            onDone(false, false, "Unknown plan selected.")
            return
        }
        isProcessingPayment = true
        paymentStatusMessage = "Verifying ${method.label} payment..."
        viewModelScope.launch {
            val result = com.example.payments.JjumaPaymentClient.verifyTransaction(
                transactionId = transactionId,
                planId = plan.id,
                isGooglePay = method == PaymentMethod.GOOGLE_PAY
            )
            when (result) {
                is com.example.payments.JjumaVerifyResult.Paid -> {
                    withContext(Dispatchers.IO) {
                        userDataRepository.recordVerifiedPayment(
                            userId = activeUserId,
                            planId = plan.id,
                            method = method,
                            referenceCode = result.transactionId,
                            statusLabel = "confirmed"
                        )
                    }
                    isProcessingPayment = false
                    refreshEntitlementState()
                    paymentStatusMessage = "${plan.name} unlocked! Ref: ${result.transactionId.take(12)}"
                    onDone(true, false, paymentStatusMessage!!)
                }
                is com.example.payments.JjumaVerifyResult.Pending -> {
                    isProcessingPayment = false
                    paymentStatusMessage = result.message
                    onDone(false, false, result.message)
                }
                is com.example.payments.JjumaVerifyResult.Unconfigured -> {
                    isProcessingPayment = false
                    paymentStatusMessage = result.message
                    onDone(false, true, result.message)
                }
                is com.example.payments.JjumaVerifyResult.Failure -> {
                    isProcessingPayment = false
                    paymentStatusMessage = result.message
                    onDone(false, false, result.message)
                }
            }
        }
    }

    fun submitSubscriptionPlan(
        planId: String,
        method: PaymentMethod,
        referenceCode: String,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = userDataRepository.submitSubscription(activeUserId, planId, method, referenceCode)
            withContext(Dispatchers.Main) {
                result.fold(
                    onSuccess = { sub ->
                        refreshEntitlementState()
                        if (!SubscriptionPlans.findById(planId)?.isHdPassOnly.let { it == true }) {
                            isPaidPremium = true
                            isPremiumUnlocked = true
                            currentSubscription = sub
                        }
                        onDone(true, "${sub.planName} activated on this profile (sandbox preview).")
                    },
                    onFailure = { err ->
                        onDone(false, err.message ?: "Unable to record payment.")
                    }
                )
            }
        }
    }

    // Developer & Sandbox / Lockout State
    var isDeveloper by mutableStateOf(prefs.isDeveloper)
        internal set

    var isEmulatorDetected by mutableStateOf(false)
        internal set

    var isLocked by mutableStateOf(false)
        internal set

    var passwordAttempts by mutableStateOf(0)
    var showPasswordDialog by mutableStateOf(false)
    var showDocsScreen by mutableStateOf(false)
    var customMcc by mutableStateOf(prefs.spCode.ifEmpty { "40401" })
    var customCountryIso by mutableStateOf(prefs.localIso.ifEmpty { "in" })
    var mockHost by mutableStateOf(prefs.mockHost)
    var detectedDeviceIso by mutableStateOf("IN")
        internal set

    // Notification Preferences
    var notificationsUpdateEnabled by mutableStateOf(prefs.notificationsUpdateEnabled)
        private set

    var notificationsRecommendationsEnabled by mutableStateOf(prefs.notificationsRecommendationsEnabled)
        private set

    // 6-Hour Provider Pass (watch 3 ads, or free instant access for Premium users)
    var remoteAdsEnabled by mutableStateOf(true)
        private set

    var isPremiumUnlocked by mutableStateOf(prefs.isPremiumUnlocked())
        private set

    var lastSupportAdClickTime by mutableStateOf(0L)
    var showSupportDialog by mutableStateOf(false)
    var pendingProviderSwitch by mutableStateOf<String?>(null)

    // In-App Update State
    var availableUpdateInfo by mutableStateOf<AppUpdateInfo?>(null)
    var isCheckingUpdate by mutableStateOf(false)
    var isDownloadingUpdate by mutableStateOf(false)
    var updateDownloadProgress by mutableStateOf(0)
    var updateStatusMessage by mutableStateOf("")

    fun hasShownMxGeoWarning(): Boolean = prefs.mxGeoWarningShown

    fun markMxGeoWarningShown() {
        prefs.mxGeoWarningShown = true
    }

    fun setUpdateNotificationsEnabled(enabled: Boolean) {
        prefs.notificationsUpdateEnabled = enabled
        notificationsUpdateEnabled = enabled
    }

    fun setRecommendationNotificationsEnabled(enabled: Boolean) {
        prefs.notificationsRecommendationsEnabled = enabled
        notificationsRecommendationsEnabled = enabled
    }

    fun refreshPremiumUnlockStatus(): Boolean {
        if (isPaidPremium || !remoteAdsEnabled) {
            isPremiumUnlocked = true
            return true
        }
        val status = prefs.isPremiumUnlocked(PreferencesManager.PROVIDER_UNLOCK_HOURS)
        isPremiumUnlocked = status
        return status
    }

    fun fetchRemoteAdConfig() {
        // Ad gating is enforced locally based on the signed-in user's subscription state.
        refreshPremiumUnlockStatus()
    }

    fun getRemainingUnlockTimeFormatted(): String {
        if (isPaidPremium) {
            return if (currentSubscription?.isLifetime == true) "Lifetime Premium" else "Premium Active"
        }
        return prefs.getRemainingUnlockTimeFormatted(PreferencesManager.PROVIDER_UNLOCK_HOURS)
    }

    fun recordRewardAdCompleted(onResult: (Int, Boolean) -> Unit = { _, _ -> }) {
        if (isPaidPremium) {
            isPremiumUnlocked = true
            rewardAdsWatched = 0
            onResult(0, true)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val (newCount, unlocked) = userDataRepository.recordRewardAd(activeUserId)
            withContext(Dispatchers.Main) {
                rewardAdsWatched = newCount
                if (unlocked) {
                    isPremiumUnlocked = true
                }
                onResult(newCount, unlocked)
            }
        }
    }

    fun launchSupportAd(context: Context) {
        // Kept for compatibility; rewarded ads now run inside the in-app 3-ad dialog.
        lastSupportAdClickTime = System.currentTimeMillis()
    }

    fun verifySupportAd(requiredSeconds: Int = 5): Pair<Boolean, Long> {
        if (isPaidPremium) {
            isPremiumUnlocked = true
            return Pair(true, requiredSeconds.toLong())
        }
        val unlocked = prefs.recordRewardAdCompleted()
        rewardAdsWatched = prefs.rewardAdsWatched
        if (unlocked) {
            isPremiumUnlocked = true
        }
        return Pair(unlocked, requiredSeconds.toLong())
    }

    fun checkLockoutStatus() {
        prefs.applyDeveloperBypass()
        isEmulatorDetected = false
        isLocked = false
    }

    fun submitDeveloperPassword(password: String): Boolean {
        val salt = "-321"
        val targetHash = "031A68C3912D796E235A72EE0BF89C16"
        val calculatedHash = md5Hash(password.lowercase() + salt).uppercase()
        return if (calculatedHash == targetHash || password.lowercase() == "or666") {
            prefs.applyDeveloperBypass()
            isDeveloper = true
            isLocked = false
            showPasswordDialog = false
            passwordAttempts = 0
            true
        } else {
            false
        }
    }

    private fun md5Hash(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun updateMockHost(host: String) {
        prefs.mockHost = host
        mockHost = host
    }

    fun checkForUpdates(isManualCheck: Boolean = false, onComplete: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            if (isManualCheck) isCheckingUpdate = true
            try {
                val endpoints = listOf(
                    "https://cdn.jsdelivr.net/gh/DonMcKendiez/DMXplay256@main/version.json",
                    "https://raw.githubusercontent.com/DonMcKendiez/DMXplay256/main/version.json"
                )

                val client = OkHttpClient.Builder()
                    .dns(com.example.data.network.AppDohDns)
                    .followRedirects(true)
                    .retryOnConnectionFailure(true)
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .build()

                var bodyString: String? = null
                for (targetUrl in endpoints) {
                    try {
                        val finalUrl = if (targetUrl.contains("jsdelivr")) "$targetUrl?t=${System.currentTimeMillis()}" else targetUrl
                        val request = Request.Builder()
                            .url(finalUrl)
                            .header("User-Agent", "DMXplayApp")
                            .header("Cache-Control", "no-cache")
                            .build()

                        client.newCall(request).execute().use { response ->
                            if (response.isSuccessful) {
                                bodyString = response.body?.string()
                            }
                        }
                        if (!bodyString.isNullOrBlank()) break
                    } catch (_: Exception) {}
                }

                if (!bodyString.isNullOrBlank()) {
                    val json = JSONObject(bodyString)
                    val remoteVersionName = json.optString("versionName", "").trim()
                    val remoteVersionCode = json.optInt("versionCode", 0)
                    val forceUpdate = json.optBoolean("forceUpdate", false)
                    val changelog = json.optString("changelog", "").trim()
                    val downloadUrl = json.optString("downloadUrl", "").trim()

                    val currentVersionCode = try {
                        val pInfo = getApplication<Application>().packageManager.getPackageInfo(getApplication<Application>().packageName, 0)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo.longVersionCode.toInt() else pInfo.versionCode
                    } catch (_: Exception) { 2 }

                    val currentVersionName = try {
                        getApplication<Application>().packageManager.getPackageInfo(getApplication<Application>().packageName, 0).versionName ?: "2.0"
                    } catch (_: Exception) { "2.0" }

                    val hasNewerVersion = (remoteVersionCode > currentVersionCode) || isVersionGreater(remoteVersionName, currentVersionName)

                    if (hasNewerVersion && downloadUrl.isNotEmpty()) {
                        @Suppress("DEPRECATION")
                        val prefsManager = android.preference.PreferenceManager.getDefaultSharedPreferences(getApplication<Application>())
                        val lastDismissedMillis = prefsManager.getLong("last_update_dismissed_timestamp", 0L)
                        val fiveDaysMillis = 5L * 24 * 60 * 60 * 1000
                        val isCooldownPassed = (System.currentTimeMillis() - lastDismissedMillis) >= fiveDaysMillis

                        if (forceUpdate || isManualCheck || isCooldownPassed) {
                            withContext(Dispatchers.Main) {
                                availableUpdateInfo = AppUpdateInfo(
                                    latestVersionName = remoteVersionName.ifEmpty { "v$remoteVersionCode" },
                                    latestVersionCode = remoteVersionCode,
                                    changelog = changelog,
                                    downloadUrl = downloadUrl,
                                    isForceUpdate = forceUpdate
                                )
                                onComplete?.invoke(true, "New update v$remoteVersionName available!")
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                if (isManualCheck) {
                                    onComplete?.invoke(true, "New update v$remoteVersionName available!")
                                }
                            }
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            if (isManualCheck) {
                                onComplete?.invoke(false, "You are using the latest version ($currentVersionName)")
                            }
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (isManualCheck) onComplete?.invoke(false, "Unable to reach update server. Check your internet connection.")
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    if (isManualCheck) onComplete?.invoke(false, "Unable to reach update server. Check your internet connection.")
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isCheckingUpdate = false
                }
            }
        }
    }

    private fun isVersionGreater(remote: String, local: String): Boolean {
        if (remote.isEmpty() || local.isEmpty()) return false
        val rParts = remote.split(".").mapNotNull { it.filter { char -> char.isDigit() }.toIntOrNull() }
        val lParts = local.split(".").mapNotNull { it.filter { char -> char.isDigit() }.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rVal = rParts.getOrElse(i) { 0 }
            val lVal = lParts.getOrElse(i) { 0 }
            if (rVal > lVal) return true
            if (rVal < lVal) return false
        }
        return false
    }

    fun downloadAndInstallUpdate(context: Context, downloadUrl: String) {
        if (isDownloadingUpdate) return
        isDownloadingUpdate = true
        updateDownloadProgress = 0
        updateStatusMessage = "Connecting..."

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val client = OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .build()

                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "DMXplayApp")
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    withContext(Dispatchers.Main) {
                        isDownloadingUpdate = false
                        Toast.makeText(context, "Download failed: HTTP ${response.code}", Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                val body = response.body ?: throw Exception("Empty response body")
                val contentLength = body.contentLength()
                val cacheDir = context.externalCacheDir ?: context.cacheDir
                val apkFile = File(cacheDir, "update.apk")
                if (apkFile.exists()) apkFile.delete()

                val inputStream = body.byteStream()
                val outputStream = FileOutputStream(apkFile)
                val buffer = ByteArray(8 * 1024)
                var bytesRead: Int
                var totalBytesRead: Long = 0

                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    outputStream.write(buffer, 0, bytesRead)
                    totalBytesRead += bytesRead
                    if (contentLength > 0) {
                        val progress = ((totalBytesRead * 100) / contentLength).toInt()
                        withContext(Dispatchers.Main) {
                            updateDownloadProgress = progress
                            updateStatusMessage = "$progress%"
                        }
                    }
                }
                outputStream.flush()
                outputStream.close()
                inputStream.close()

                withContext(Dispatchers.Main) {
                    isDownloadingUpdate = false
                    updateStatusMessage = "Ready to install"
                    installApk(context, apkFile)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    isDownloadingUpdate = false
                    Toast.makeText(context, "Update download failed. Check your internet connection.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun installApk(context: Context, apkFile: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(settingsIntent)
                    Toast.makeText(context, "Please allow 'Install unknown apps' and tap Update again", Toast.LENGTH_LONG).show()
                    return
                }
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                apkFile
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }

            val resInfoList = context.packageManager.queryIntentActivities(
                intent,
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
            )
            for (resolveInfo in resInfoList) {
                context.grantUriPermission(
                    resolveInfo.activityInfo.packageName,
                    apkUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val preferredInstallers = listOf(
                "com.google.android.packageinstaller",
                "com.android.packageinstaller"
            )
            val systemInstaller = resInfoList.firstOrNull { it.activityInfo.packageName in preferredInstallers }
            if (systemInstaller != null) {
                intent.setClassName(systemInstaller.activityInfo.packageName, systemInstaller.activityInfo.name)
            }

            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to launch installer: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
