package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckStatus {
    @Volatile var mode: String = "Not initialized"
    @Volatile var hasInjectedDebugToken: Boolean = false
    @Volatile var debugTokenHint: String = ""
    @Volatile var lastInitError: String = ""
    @Volatile var configSource: String = "default"
}

private fun initializeFirebaseFromSecrets(context: Context) {
    val apiKey = BuildConfig.FIREBASE_API_KEY.trim()
    val appId = BuildConfig.FIREBASE_APP_ID.trim()
    val projectId = BuildConfig.FIREBASE_PROJECT_ID.trim()
    if (apiKey.isNotBlank() && appId.isNotBlank() && projectId.isNotBlank()) {
        val builder = FirebaseOptions.Builder()
            .setApiKey(apiKey)
            .setApplicationId(appId)
            .setProjectId(projectId)
        BuildConfig.FIREBASE_STORAGE_BUCKET.trim().takeIf { it.isNotBlank() }?.let {
            builder.setStorageBucket(it)
        }
        BuildConfig.FIREBASE_MESSAGING_SENDER_ID.trim().takeIf { it.isNotBlank() }?.let {
            builder.setGcmSenderId(it)
        }
        BuildConfig.FIREBASE_MEASUREMENT_ID.trim().takeIf { it.isNotBlank() }?.let {
            builder.setGaTrackingId(it)
        }
        FirebaseApp.initializeApp(context, builder.build())
        AppCheckStatus.configSource = "BuildConfig Secrets"
        Log.i(TAG, "Firebase initialized from BuildConfig Secrets ($projectId).")
    } else {
        FirebaseApp.initializeApp(context)
        AppCheckStatus.configSource = "Default config (add FIREBASE_* secrets to override)"
        Log.w(TAG, "FIREBASE_* BuildConfig secrets empty — using default Firebase initialization.")
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            initializeFirebaseFromSecrets(context)
        }

        if (BuildConfig.DEBUG) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                // Must commit synchronously so DebugAppCheckProviderFactory reads the token immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                AppCheckStatus.hasInjectedDebugToken = true
                AppCheckStatus.debugTokenHint = debugToken.take(8) + "…"
                AppCheckStatus.mode = "Debug (intent token)"
                Log.d(TAG, "App Check debug secret configured.")
            } else {
                val existingSecret = prefs.getString(DEBUG_SECRET_KEY, null).orEmpty()
                AppCheckStatus.hasInjectedDebugToken = false
                AppCheckStatus.debugTokenHint = if (existingSecret.isNotBlank()) {
                    existingSecret.take(8) + "…"
                } else {
                    "Generated on first token request"
                }
                AppCheckStatus.mode = "Debug (device token — register in Firebase Console if enforced)"
                Log.w(TAG, "No debug token found in Intent extra; using persisted/generated debug secret.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0 && context.getString(resId).isNotBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance()
                )
                AppCheckStatus.mode = "reCAPTCHA Enterprise"
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                AppCheckStatus.mode = "Missing recaptcha_site_key"
                AppCheckStatus.lastInitError = "recaptcha_site_key string resource missing or blank"
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in package.")
            }
        }
    } catch (e: Exception) {
        AppCheckStatus.mode = "Init failed"
        AppCheckStatus.lastInitError = "${e.javaClass.simpleName}: ${e.message ?: "unknown"}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

