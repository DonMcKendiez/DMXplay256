package com.example.payments

import android.util.Base64
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed class MobileMoneyResult {
    data class Success(val referenceId: String, val statusLabel: String, val message: String) : MobileMoneyResult()
    data class Pending(val referenceId: String, val message: String) : MobileMoneyResult()
    data class Unconfigured(val providerName: String, val message: String) : MobileMoneyResult()
    data class Failure(val message: String) : MobileMoneyResult()
}

private val paymentHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

private fun isSecretSet(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.isNotBlank() &&
        !trimmed.equals("NOT_CONFIGURED", ignoreCase = true) &&
        !trimmed.startsWith("YOUR_", ignoreCase = true)
}

/**
 * Validates and normalizes Ugandan phone numbers into MSISDN format (2567XXXXXXXX).
 */
fun normalizeUgandaMsisdn(rawInput: String): String? {
    val digits = rawInput.filter { it.isDigit() }
    val normalized = when {
        digits.startsWith("256") && digits.length == 12 -> digits
        digits.startsWith("0") && digits.length == 10 -> "256${digits.drop(1)}"
        digits.startsWith("7") && digits.length == 9 -> "256$digits"
        else -> return null
    }
    return if (normalized.matches(Regex("^256[37]\\d{8}$"))) normalized else null
}

/**
 * MTN MoMo Collection API v1.0 client (UGX).
 * Reads credentials strictly from BuildConfig (configured via AI Studio Secrets panel).
 */
object MtnMoMoClient {
    private val subscriptionKey: String get() = BuildConfig.MTN_MOMO_SUBSCRIPTION_KEY.trim()
    private val apiUser: String get() = BuildConfig.MTN_MOMO_API_USER.trim()
    private val apiKey: String get() = BuildConfig.MTN_MOMO_API_KEY.trim()
    private val targetEnv: String get() = BuildConfig.MTN_MOMO_ENV.trim().ifBlank { "sandbox" }
    private val baseUrl: String
        get() = if (targetEnv.equals("sandbox", ignoreCase = true)) {
            "https://sandbox.momodeveloper.mtn.com"
        } else {
            "https://proxy.momoapi.mtn.com"
        }

    val isConfigured: Boolean
        get() = isSecretSet(subscriptionKey) && isSecretSet(apiUser) && isSecretSet(apiKey)

    suspend fun requestToPay(
        rawPhone: String,
        amountUgx: Int,
        productTitle: String,
        onStatus: (String) -> Unit
    ): MobileMoneyResult = withContext(Dispatchers.IO) {
        val msisdn = normalizeUgandaMsisdn(rawPhone)
            ?: return@withContext MobileMoneyResult.Failure("Enter a valid Ugandan MTN number (e.g. 077XXXXXXX or 25677XXXXXXX).")

        if (!isConfigured) {
            return@withContext MobileMoneyResult.Unconfigured(
                providerName = "MTN MoMo",
                message = "MTN MoMo sandbox keys are not set yet. Add MTN_MOMO_SUBSCRIPTION_KEY, MTN_MOMO_API_USER, and MTN_MOMO_API_KEY in AI Studio Secrets, or continue in preview test mode."
            )
        }

        val referenceId = UUID.randomUUID().toString()
        try {
            onStatus("Connecting to MTN MoMo ($targetEnv)...")
            val token = fetchAccessToken()
                ?: return@withContext MobileMoneyResult.Failure("Unable to obtain MTN MoMo access token. Check your sandbox credentials.")

            onStatus("Sending payment prompt to $msisdn...")
            val payload = JSONObject().apply {
                put("amount", amountUgx.toString())
                put("currency", "UGX")
                put("externalId", "DMX-${System.currentTimeMillis().toString().takeLast(8)}")
                put("payer", JSONObject().apply {
                    put("partyIdType", "MSISDN")
                    put("partyId", msisdn)
                })
                put("payerMessage", "DMXplay $productTitle")
                put("payeeNote", "DMXplay order $referenceId")
            }

            val req = Request.Builder()
                .url("$baseUrl/collection/v1_0/requesttopay")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("X-Reference-Id", referenceId)
                .addHeader("X-Target-Environment", targetEnv)
                .addHeader("Ocp-Apim-Subscription-Key", subscriptionKey)
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            paymentHttpClient.newCall(req).execute().use { resp ->
                if (resp.code !in 200..202) {
                    return@withContext MobileMoneyResult.Failure("MTN MoMo rejected the request (HTTP ${resp.code}).")
                }
            }

            onStatus("Waiting for approval on phone...")
            pollStatus(token, referenceId, onStatus)
        } catch (e: Exception) {
            MobileMoneyResult.Failure(e.localizedMessage ?: "Network error contacting MTN MoMo.")
        }
    }

    private fun fetchAccessToken(): String? {
        val creds = "$apiUser:$apiKey"
        val basic = Base64.encodeToString(creds.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val req = Request.Builder()
            .url("$baseUrl/collection/token/")
            .addHeader("Authorization", "Basic $basic")
            .addHeader("Ocp-Apim-Subscription-Key", subscriptionKey)
            .post("".toRequestBody(null))
            .build()
        return paymentHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            JSONObject(body).optString("access_token").takeIf { it.isNotBlank() }
        }
    }

    private suspend fun pollStatus(
        token: String,
        referenceId: String,
        onStatus: (String) -> Unit
    ): MobileMoneyResult {
        repeat(6) { attempt ->
            delay(2500L)
            onStatus("Checking MTN MoMo status (${attempt + 1}/6)...")
            val req = Request.Builder()
                .url("$baseUrl/collection/v1_0/requesttopay/$referenceId")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("X-Target-Environment", targetEnv)
                .addHeader("Ocp-Apim-Subscription-Key", subscriptionKey)
                .get()
                .build()
            paymentHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val json = JSONObject(resp.body?.string().orEmpty())
                val status = json.optString("status").uppercase()
                when (status) {
                    "SUCCESSFUL" -> {
                        val label = if (targetEnv.equals("sandbox", true)) "momo_sandbox_confirmed" else "momo_confirmed"
                        return MobileMoneyResult.Success(
                            referenceId = referenceId,
                            statusLabel = label,
                            message = "MTN MoMo payment approved!"
                        )
                    }
                    "FAILED", "REJECTED", "TIMEOUT" -> {
                        val reason = json.optString("reason").ifBlank { status }
                        return MobileMoneyResult.Failure("MTN MoMo payment failed ($reason).")
                    }
                }
            }
        }
        return MobileMoneyResult.Pending(
            referenceId = referenceId,
            message = "Prompt sent ($referenceId). Approval is still pending on your phone."
        )
    }
}

/**
 * Airtel Money Africa Open API client (Uganda / UGX).
 * Reads credentials strictly from BuildConfig (configured via AI Studio Secrets panel).
 */
object AirtelMoneyClient {
    private val clientId: String get() = BuildConfig.AIRTEL_CLIENT_ID.trim()
    private val clientSecret: String get() = BuildConfig.AIRTEL_CLIENT_SECRET.trim()
    private val env: String get() = BuildConfig.AIRTEL_ENV.trim().ifBlank { "sandbox" }
    private val baseUrl: String
        get() = if (env.equals("sandbox", ignoreCase = true)) {
            "https://openapiuat.airtel.africa"
        } else {
            "https://openapi.airtel.africa"
        }

    val isConfigured: Boolean
        get() = isSecretSet(clientId) && isSecretSet(clientSecret)

    suspend fun requestPayment(
        rawPhone: String,
        amountUgx: Int,
        productTitle: String,
        onStatus: (String) -> Unit
    ): MobileMoneyResult = withContext(Dispatchers.IO) {
        val msisdn = normalizeUgandaMsisdn(rawPhone)
            ?: return@withContext MobileMoneyResult.Failure("Enter a valid Ugandan Airtel number (e.g. 070XXXXXXX or 075XXXXXXX).")

        if (!isConfigured) {
            return@withContext MobileMoneyResult.Unconfigured(
                providerName = "Airtel Money",
                message = "Airtel Money sandbox keys are not set yet. Add AIRTEL_CLIENT_ID and AIRTEL_CLIENT_SECRET in AI Studio Secrets, or continue in preview test mode."
            )
        }

        val txId = "DMX${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val localNumber = msisdn.removePrefix("256")
        try {
            onStatus("Connecting to Airtel Money ($env)...")
            val token = fetchOAuthToken()
                ?: return@withContext MobileMoneyResult.Failure("Unable to obtain Airtel Money OAuth token. Check your sandbox credentials.")

            onStatus("Sending Airtel Money prompt to $msisdn...")
            val payload = JSONObject().apply {
                put("reference", "DMXplay $productTitle")
                put("subscriber", JSONObject().apply {
                    put("country", "UG")
                    put("currency", "UGX")
                    put("msisdn", localNumber)
                })
                put("transaction", JSONObject().apply {
                    put("amount", amountUgx)
                    put("country", "UG")
                    put("currency", "UGX")
                    put("id", txId)
                })
            }

            val req = Request.Builder()
                .url("$baseUrl/merchant/v1/payments/")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("X-Country", "UG")
                .addHeader("X-Currency", "UGX")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            paymentHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext MobileMoneyResult.Failure("Airtel Money rejected the payment request (HTTP ${resp.code}).")
                }
            }

            onStatus("Waiting for PIN approval on phone...")
            pollStatus(token, txId, onStatus)
        } catch (e: Exception) {
            MobileMoneyResult.Failure(e.localizedMessage ?: "Network error contacting Airtel Money.")
        }
    }

    private fun fetchOAuthToken(): String? {
        val bodyJson = JSONObject().apply {
            put("client_id", clientId)
            put("client_secret", clientSecret)
            put("grant_type", "client_credentials")
        }
        val req = Request.Builder()
            .url("$baseUrl/auth/oauth2/token")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return paymentHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            JSONObject(body).optString("access_token").takeIf { it.isNotBlank() }
        }
    }

    private suspend fun pollStatus(
        token: String,
        txId: String,
        onStatus: (String) -> Unit
    ): MobileMoneyResult {
        repeat(6) { attempt ->
            delay(2500L)
            onStatus("Checking Airtel Money status (${attempt + 1}/6)...")
            val req = Request.Builder()
                .url("$baseUrl/standard/v1/payments/$txId")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("X-Country", "UG")
                .addHeader("X-Currency", "UGX")
                .get()
                .build()
            paymentHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val json = JSONObject(resp.body?.string().orEmpty())
                val status = json.optJSONObject("data")
                    ?.optJSONObject("transaction")
                    ?.optString("status")
                    ?.uppercase()
                    .orEmpty()
                when (status) {
                    "TS", "SUCCESS", "SUCCESSFUL" -> {
                        val label = if (env.equals("sandbox", true)) "airtel_sandbox_confirmed" else "airtel_confirmed"
                        return MobileMoneyResult.Success(
                            referenceId = txId,
                            statusLabel = label,
                            message = "Airtel Money payment approved!"
                        )
                    }
                    "TF", "FAILED", "TIP_FAILED" -> {
                        return MobileMoneyResult.Failure("Airtel Money payment failed ($status).")
                    }
                }
            }
        }
        return MobileMoneyResult.Pending(
            referenceId = txId,
            message = "Prompt sent ($txId). Approval is still pending on your phone."
        )
    }
}
