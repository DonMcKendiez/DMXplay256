package com.example.ai

import android.content.Context
import android.util.Log
import com.example.data.network.AppDohDns
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class AiKeyMode(val label: String) {
    PERSONAL_KEY("Personal Gemini Key"),
    BUILT_IN_FALLBACK("Built-in AI Fallback")
}

enum class AiKeyStatus(val label: String) {
    UNSET("Not Set"),
    VALIDATING("Checking Key…"),
    ACTIVE("Active"),
    QUOTA_OR_BILLING("Billing / Quota Needed"),
    INVALID("Invalid Key")
}

data class AiKeyUiState(
    val hasKey: Boolean = false,
    val maskedKey: String = "",
    val mode: AiKeyMode = AiKeyMode.BUILT_IN_FALLBACK,
    val status: AiKeyStatus = AiKeyStatus.UNSET,
    val statusMessage: String = "Using built-in AI fallback until you add your personal Gemini API key.",
    val lastCheckedAtMs: Long = 0L,
    val personalRequestsCount: Int = 0,
    val fallbackRequestsCount: Int = 0,
    val bannerDismissed: Boolean = false
)

data class AiTextResult(
    val text: String,
    val usedPersonalKey: Boolean,
    val modelUsed: String
)

/**
 * Unified AI router for all DMXplay AI features (Artist bios, Nollywood synopses,
 * AI discovery chat, lyrics fallback, IPTV summaries).
 *
 * When a user configures their own Google AI Studio Gemini API key, requests are sent
 * directly to Gemini with that key so developer quota is preserved. When unset (or when
 * a personal key encounters a quota/auth failure), requests seamlessly fall back to
 * Firebase AI Logic (gemini-4-hydrogen / gemini-3.5-flash-lite).
 */
object UnifiedAiService {
    private const val TAG = "UnifiedAiService"
    private const val PREFS_NAME = "dmxplay_ai_key_prefs"
    private const val KEY_USER_GEMINI_KEY = "user_gemini_api_key"
    private const val KEY_STATUS = "user_gemini_key_status"
    private const val KEY_MESSAGE = "user_gemini_key_message"
    private const val KEY_CHECKED_AT = "user_gemini_key_checked_at"
    private const val KEY_PERSONAL_COUNT = "user_gemini_personal_count"
    private const val KEY_FALLBACK_COUNT = "user_gemini_fallback_count"
    private const val KEY_BANNER_DISMISSED = "user_gemini_banner_dismissed"

    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(28, TimeUnit.SECONDS)
            .callTimeout(32, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val _state = MutableStateFlow(AiKeyUiState())
    val state: StateFlow<AiKeyUiState> = _state.asStateFlow()

    @Volatile
    private var hydrated = false

    fun initialize(context: Context) {
        if (hydrated) return
        synchronized(this) {
            if (hydrated) return
            refreshState(context.applicationContext)
            hydrated = true
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getUserApiKey(context: Context): String =
        prefs(context).getString(KEY_USER_GEMINI_KEY, "")?.trim().orEmpty()

    fun maskKey(raw: String): String {
        val k = raw.trim()
        if (k.length <= 10) return if (k.isBlank()) "" else "••••••"
        return "${k.take(6)}••••${k.takeLast(4)}"
    }

    fun refreshState(context: Context) {
        val p = prefs(context)
        val key = p.getString(KEY_USER_GEMINI_KEY, "")?.trim().orEmpty()
        val statusName = p.getString(KEY_STATUS, if (key.isBlank()) AiKeyStatus.UNSET.name else AiKeyStatus.ACTIVE.name)
        val status = runCatching { AiKeyStatus.valueOf(statusName ?: AiKeyStatus.UNSET.name) }
            .getOrDefault(if (key.isBlank()) AiKeyStatus.UNSET else AiKeyStatus.ACTIVE)
        val msg = p.getString(KEY_MESSAGE, "").orEmpty().ifBlank {
            if (key.isNotBlank()) "Personal Gemini key is saved and active for all AI features."
            else "Using built-in AI fallback until you add your personal Gemini API key."
        }
        _state.value = AiKeyUiState(
            hasKey = key.isNotBlank(),
            maskedKey = maskKey(key),
            mode = if (key.isNotBlank() && status != AiKeyStatus.INVALID) AiKeyMode.PERSONAL_KEY else AiKeyMode.BUILT_IN_FALLBACK,
            status = status,
            statusMessage = msg,
            lastCheckedAtMs = p.getLong(KEY_CHECKED_AT, 0L),
            personalRequestsCount = p.getInt(KEY_PERSONAL_COUNT, 0),
            fallbackRequestsCount = p.getInt(KEY_FALLBACK_COUNT, 0),
            bannerDismissed = p.getBoolean(KEY_BANNER_DISMISSED, false)
        )
    }

    fun dismissBanner(context: Context) {
        prefs(context).edit().putBoolean(KEY_BANNER_DISMISSED, true).apply()
        _state.value = _state.value.copy(bannerDismissed = true)
    }

    fun resetBannerForNewSignup(context: Context) {
        if (getUserApiKey(context).isBlank()) {
            prefs(context).edit().putBoolean(KEY_BANNER_DISMISSED, false).apply()
            _state.value = _state.value.copy(bannerDismissed = false)
        }
    }

    fun clearUserKey(context: Context) {
        prefs(context).edit()
            .remove(KEY_USER_GEMINI_KEY)
            .putString(KEY_STATUS, AiKeyStatus.UNSET.name)
            .putString(KEY_MESSAGE, "Personal key removed. Switched back to built-in AI fallback.")
            .putLong(KEY_CHECKED_AT, System.currentTimeMillis())
            .apply()
        refreshState(context)
    }

    suspend fun validateAndSaveKey(context: Context, rawKey: String): Result<String> =
        withContext(Dispatchers.IO) {
            val clean = rawKey.trim()
            if (clean.length < 20) {
                return@withContext Result.failure(IllegalArgumentException("Please paste a valid Google AI Studio Gemini API key."))
            }
            _state.value = _state.value.copy(
                status = AiKeyStatus.VALIDATING,
                statusMessage = "Verifying your Gemini API key with Google AI Studio…"
            )

            val check = callGeminiRest(
                apiKey = clean,
                model = FALLBACK_MODEL,
                prompt = "Reply with OK only.",
                systemInstruction = null,
                maxOutputTokens = 8,
                jsonMode = false
            )

            val now = System.currentTimeMillis()
            val p = prefs(context)
            when (check) {
                is RestCallResult.Success -> {
                    p.edit()
                        .putString(KEY_USER_GEMINI_KEY, clean)
                        .putString(KEY_STATUS, AiKeyStatus.ACTIVE.name)
                        .putString(KEY_MESSAGE, "Verified! All DMXplay AI tasks now use your personal Gemini key.")
                        .putLong(KEY_CHECKED_AT, now)
                        .putBoolean(KEY_BANNER_DISMISSED, true)
                        .apply()
                    refreshState(context)
                    Result.success("Personal Gemini key verified and enabled.")
                }
                is RestCallResult.QuotaOrBilling -> {
                    // Save key so user can complete billing in the built-in browser and retry
                    p.edit()
                        .putString(KEY_USER_GEMINI_KEY, clean)
                        .putString(KEY_STATUS, AiKeyStatus.QUOTA_OR_BILLING.name)
                        .putString(KEY_MESSAGE, "Key saved, but quota or billing needs attention: ${check.message}")
                        .putLong(KEY_CHECKED_AT, now)
                        .apply()
                    refreshState(context)
                    Result.failure(IllegalStateException("Saved, but billing/quota is required: ${check.message}"))
                }
                is RestCallResult.InvalidKey -> {
                    p.edit()
                        .putString(KEY_STATUS, AiKeyStatus.INVALID.name)
                        .putString(KEY_MESSAGE, check.message)
                        .putLong(KEY_CHECKED_AT, now)
                        .apply()
                    refreshState(context)
                    Result.failure(IllegalArgumentException(check.message))
                }
                is RestCallResult.TransientError -> {
                    p.edit()
                        .putString(KEY_STATUS, AiKeyStatus.INVALID.name)
                        .putString(KEY_MESSAGE, "Could not verify key right now: ${check.message}")
                        .putLong(KEY_CHECKED_AT, now)
                        .apply()
                    refreshState(context)
                    Result.failure(IllegalStateException("Network/API error: ${check.message}"))
                }
            }
        }

    suspend fun generateText(
        context: Context,
        prompt: String,
        systemInstruction: String? = null,
        maxOutputTokens: Int = 512,
        jsonMode: Boolean = false
    ): AiTextResult? = withContext(Dispatchers.IO) {
        initialize(context)
        val userKey = getUserApiKey(context)

        // 1. Prefer user's own Gemini API key when configured
        if (userKey.isNotBlank()) {
            val models = listOf(PRIMARY_MODEL, FALLBACK_MODEL)
            for (model in models) {
                val res = callGeminiRest(
                    apiKey = userKey,
                    model = model,
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    maxOutputTokens = maxOutputTokens,
                    jsonMode = jsonMode
                )
                when (res) {
                    is RestCallResult.Success -> {
                        incrementCounter(context, personal = true)
                        markKeyStatus(context, AiKeyStatus.ACTIVE, "Personal Gemini key is active.")
                        return@withContext AiTextResult(res.text, usedPersonalKey = true, modelUsed = model)
                    }
                    is RestCallResult.QuotaOrBilling -> {
                        Log.w(TAG, "Personal key hit quota/billing on $model: ${res.message}")
                        markKeyStatus(context, AiKeyStatus.QUOTA_OR_BILLING, "Quota/billing reached on your key. Falling back temporarily.")
                        break
                    }
                    is RestCallResult.InvalidKey -> {
                        Log.w(TAG, "Personal key rejected: ${res.message}")
                        markKeyStatus(context, AiKeyStatus.INVALID, "Key rejected by Google AI Studio. Using fallback until updated.")
                        break
                    }
                    is RestCallResult.TransientError -> {
                        Log.w(TAG, "Personal key transient failure on $model: ${res.message}")
                    }
                }
            }
        }

        // 2. Graceful fallback to built-in Firebase AI Logic
        val firebaseModels = listOf(
            PRIMARY_MODEL to ThinkingLevel.LOW,
            FALLBACK_MODEL to ThinkingLevel.MINIMAL
        )
        for ((modelName, level) in firebaseModels) {
            try {
                val sys = systemInstruction?.takeIf { it.isNotBlank() }?.let {
                    content { text(it) }
                }
                val model = Firebase.ai.generativeModel(
                    modelName = modelName,
                    systemInstruction = sys,
                    generationConfig = generationConfig {
                        this.maxOutputTokens = maxOutputTokens
                        if (jsonMode) responseMimeType = "application/json"
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = level
                        }
                    }
                )
                val out = withTimeout(22_000L) {
                    model.generateContent(prompt).text?.trim().orEmpty()
                }
                if (out.isNotBlank()) {
                    incrementCounter(context, personal = false)
                    return@withContext AiTextResult(out, usedPersonalKey = false, modelUsed = modelName)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Firebase AI fallback failed on $modelName: ${e.message}")
            }
        }
        null
    }

    private fun incrementCounter(context: Context, personal: Boolean) {
        val p = prefs(context)
        val key = if (personal) KEY_PERSONAL_COUNT else KEY_FALLBACK_COUNT
        val next = p.getInt(key, 0) + 1
        p.edit().putInt(key, next).apply()
        val cur = _state.value
        _state.value = if (personal) cur.copy(personalRequestsCount = next) else cur.copy(fallbackRequestsCount = next)
    }

    private fun markKeyStatus(context: Context, status: AiKeyStatus, message: String) {
        prefs(context).edit()
            .putString(KEY_STATUS, status.name)
            .putString(KEY_MESSAGE, message)
            .putLong(KEY_CHECKED_AT, System.currentTimeMillis())
            .apply()
        refreshState(context)
    }

    private sealed interface RestCallResult {
        data class Success(val text: String) : RestCallResult
        data class QuotaOrBilling(val message: String) : RestCallResult
        data class InvalidKey(val message: String) : RestCallResult
        data class TransientError(val message: String) : RestCallResult
    }

    private fun callGeminiRest(
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String?,
        maxOutputTokens: Int,
        jsonMode: Boolean
    ): RestCallResult {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val body = JSONObject().apply {
                if (!systemInstruction.isNullOrBlank()) {
                    put(
                        "systemInstruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemInstruction))
                        )
                    )
                }
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("maxOutputTokens", maxOutputTokens)
                        if (jsonMode) put("responseMimeType", "application/json")
                    }
                )
            }

            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val text = runCatching {
                        JSONObject(raw)
                            .optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.optJSONObject(0)
                            ?.optString("text", "")
                            ?.trim()
                            .orEmpty()
                    }.getOrDefault("")
                    if (text.isNotBlank()) RestCallResult.Success(text)
                    else RestCallResult.TransientError("Empty response from $model")
                } else {
                    val errMsg = runCatching {
                        JSONObject(raw).optJSONObject("error")?.optString("message", "").orEmpty()
                    }.getOrDefault("").ifBlank { "HTTP ${resp.code}" }
                    when {
                        resp.code == 429 || errMsg.contains("quota", true) || errMsg.contains("billing", true) ->
                            RestCallResult.QuotaOrBilling(errMsg)
                        resp.code == 400 && errMsg.contains("API key", true) ||
                            resp.code == 401 || resp.code == 403 ->
                            RestCallResult.InvalidKey(errMsg)
                        else -> RestCallResult.TransientError(errMsg)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            RestCallResult.TransientError(e.message ?: "Request failed")
        }
    }
}
