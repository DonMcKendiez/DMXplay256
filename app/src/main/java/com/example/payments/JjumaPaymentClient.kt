package com.example.payments

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed interface JjumaCheckoutResult {
    data class Ready(
        val transactionId: String,
        val paymentUrl: String,
        val amountUgx: Int,
        val currency: String
    ) : JjumaCheckoutResult

    data class Unconfigured(val message: String) : JjumaCheckoutResult
    data class Failure(val message: String) : JjumaCheckoutResult
}

sealed interface JjumaVerifyResult {
    data class Paid(
        val transactionId: String,
        val status: String,
        val amountUgx: Int,
        val currency: String
    ) : JjumaVerifyResult

    data class Pending(
        val transactionId: String,
        val status: String,
        val message: String
    ) : JjumaVerifyResult

    data class Unconfigured(val message: String) : JjumaVerifyResult
    data class Failure(val message: String) : JjumaVerifyResult
}

/**
 * Client for DMXplay's Cloudflare Worker JJuma & Google Pay backend routes.
 *
 * Security:
 * - Zero merchant secret keys live in the Android APK.
 * - All requests to api.jjuma.com (including Bearer authorization and webhook verification)
 *   are executed server-side inside cloudflare/media-api-worker.js using Worker secrets.
 */
object JjumaPaymentClient {
    private const val DEFAULT_API_BASE = "https://api.dmxplay.site"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(28, TimeUnit.SECONDS)
            .build()
    }

    val apiBaseUrl: String
        get() {
            val fromBuild = runCatching { BuildConfig.PAYMENTS_API_BASE_URL.trim() }.getOrDefault("")
            val clean = fromBuild.trimEnd('/')
            return if (clean.startsWith("https://", ignoreCase = true) && !clean.equals("NOT_CONFIGURED", ignoreCase = true)) {
                clean
            } else {
                DEFAULT_API_BASE
            }
        }

    suspend fun createCheckout(
        planId: String,
        paymentMethodId: String, // "jjuma" or "google_pay"
        customerName: String = "",
        customerEmail: String = "",
        customerPhone: String = "",
        redirectUrl: String = "https://dmxplay.site/account.html?payment=return"
    ): JjumaCheckoutResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("planId", planId)
            put("paymentMethod", paymentMethodId)
            put("source", "android")
            if (customerName.isNotBlank()) put("customerName", customerName.trim())
            if (customerEmail.isNotBlank()) put("customerEmail", customerEmail.trim())
            if (customerPhone.isNotBlank()) put("customerPhone", customerPhone.trim())
            put("redirectUrl", redirectUrl)
        }

        val req = Request.Builder()
            .url("$apiBaseUrl/api/payments/jjuma/create")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                if (resp.code == 503 || json.optBoolean("unconfigured", false)) {
                    return@use JjumaCheckoutResult.Unconfigured(
                        json.optString(
                            "error",
                            "JJuma checkout is not configured in Cloudflare Worker secrets yet (JJUMA_SECRET_KEY)."
                        )
                    )
                }
                val paymentUrl = json.optString("paymentUrl", "")
                val txId = json.optString("transactionId", "")
                if (resp.isSuccessful && json.optBoolean("ok", false) && paymentUrl.startsWith("http")) {
                    return@use JjumaCheckoutResult.Ready(
                        transactionId = txId,
                        paymentUrl = paymentUrl,
                        amountUgx = json.optInt("amountUgx", 0),
                        currency = json.optString("currency", "UGX")
                    )
                }
                JjumaCheckoutResult.Failure(
                    json.optString("error", "Unable to start payment session (HTTP ${resp.code}).")
                )
            }
        }.getOrElse { err ->
            JjumaCheckoutResult.Failure(err.localizedMessage ?: "Network error contacting payment server.")
        }
    }

    suspend fun verifyTransaction(
        transactionId: String,
        planId: String? = null,
        isGooglePay: Boolean = false
    ): JjumaVerifyResult = withContext(Dispatchers.IO) {
        val cleanId = transactionId.trim()
        if (cleanId.isBlank()) {
            return@withContext JjumaVerifyResult.Failure("Missing transaction reference.")
        }

        val req = if (isGooglePay && !planId.isNullOrBlank()) {
            val payload = JSONObject().apply {
                put("transactionId", cleanId)
                put("planId", planId)
            }
            Request.Builder()
                .url("$apiBaseUrl/api/payments/google-pay/verify")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_TYPE))
                .build()
        } else {
            val encodedId = URLEncoder.encode(cleanId, "UTF-8")
            Request.Builder()
                .url("$apiBaseUrl/api/payments/jjuma/verify/$encodedId")
                .header("Accept", "application/json")
                .get()
                .build()
        }

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                if (resp.code == 503 || json.optBoolean("unconfigured", false)) {
                    return@use JjumaVerifyResult.Unconfigured(
                        json.optString(
                            "error",
                            "Payment verification requires JJUMA_SECRET_KEY in Cloudflare Worker secrets."
                        )
                    )
                }
                val status = json.optString("status", "pending").ifBlank { "pending" }
                if (resp.isSuccessful && json.optBoolean("paid", false)) {
                    return@use JjumaVerifyResult.Paid(
                        transactionId = json.optString("transactionId", cleanId),
                        status = status,
                        amountUgx = json.optInt("amountUgx", 0),
                        currency = json.optString("currency", "UGX")
                    )
                }
                if (resp.isSuccessful) {
                    return@use JjumaVerifyResult.Pending(
                        transactionId = json.optString("transactionId", cleanId),
                        status = status,
                        message = "Payment status is currently '$status'. Complete checkout and tap Verify again."
                    )
                }
                JjumaVerifyResult.Failure(
                    json.optString("error", "Verification failed (HTTP ${resp.code}).")
                )
            }
        }.getOrElse { err ->
            JjumaVerifyResult.Failure(err.localizedMessage ?: "Network error verifying payment.")
        }
    }
}
