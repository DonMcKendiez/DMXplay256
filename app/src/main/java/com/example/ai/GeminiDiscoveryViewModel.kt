package com.example.ai

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiDiscoveryVM"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiTextState {
    data object Idle : AiTextState
    data object Loading : AiTextState
    data class Streaming(val text: String) : AiTextState
    data class Success(val text: String) : AiTextState
    data class Error(val message: String) : AiTextState
}

data class AiChatMessage(
    val isUser: Boolean,
    val text: String
)

data class MoodSearchRecommendation(
    val title: String,
    val year: String,
    val type: String,
    val reason: String
)

data class AiTrackSuggestion(
    val title: String,
    val artist: String,
    val reason: String
)

data class AiPlaylistSuggestion(
    val playlistName: String,
    val moodSummary: String,
    val tracks: List<AiTrackSuggestion>
)

sealed interface MoodSearchState {
    data object Idle : MoodSearchState
    data object Loading : MoodSearchState
    data class Success(val items: List<MoodSearchRecommendation>) : MoodSearchState
    data class Error(val message: String) : MoodSearchState
}

sealed interface MusicSuggestState {
    data object Idle : MusicSuggestState
    data object Loading : MusicSuggestState
    data class Success(val playlist: AiPlaylistSuggestion) : MusicSuggestState
    data class Error(val message: String) : MusicSuggestState
}

class GeminiDiscoveryViewModel : ViewModel() {

    private var appContext: android.content.Context? = null

    fun attachContext(context: android.content.Context) {
        appContext = context.applicationContext
        UnifiedAiService.initialize(context.applicationContext)
    }

    private val chatSystemInstruction = content {
        text(
            "You are DMXplay's cinema and music guide. Recommend movies, series, anime, " +
                "and soundtracks concisely and helpfully. Avoid major plot spoilers unless asked. " +
                "Format lists cleanly with bullet points and release years."
        )
    }

    private fun buildTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = chatSystemInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val moodSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Official movie or series title"),
                        "year" to Schema.string(description = "4-digit release year"),
                        "type" to Schema.enumeration(listOf("Movie", "Series", "Anime")),
                        "reason" to Schema.string(description = "Short spoiler-free reason it fits the mood")
                    )
                ),
                description = "Up to 6 tailored recommendations"
            )
        )
    )

    private val playlistSchema = Schema.obj(
        properties = mapOf(
            "playlistName" to Schema.string(description = "Catchy playlist name"),
            "moodSummary" to Schema.string(description = "One sentence describing the vibe"),
            "tracks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Song title"),
                        "artist" to Schema.string(description = "Performing artist"),
                        "reason" to Schema.string(description = "Why this track fits")
                    )
                ),
                description = "8 real songs matching the requested vibe"
            )
        )
    )

    private fun buildJsonModel(modelName: String, level: ThinkingLevel, schema: Schema): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryTextModel by lazy { buildTextModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackTextModel by lazy { buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private val primaryMoodModel by lazy { buildJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, moodSchema) }
    private val fallbackMoodModel by lazy { buildJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, moodSchema) }

    private val primaryPlaylistModel by lazy { buildJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, playlistSchema) }
    private val fallbackPlaylistModel by lazy { buildJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, playlistSchema) }

    private val chatHistory = mutableListOf<Content>()

    private val _chatMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<AiChatMessage>> = _chatMessages.asStateFlow()

    private val _chatState = MutableStateFlow<AiTextState>(AiTextState.Idle)
    val chatState: StateFlow<AiTextState> = _chatState.asStateFlow()

    private val _guideState = MutableStateFlow<AiTextState>(AiTextState.Idle)
    val guideState: StateFlow<AiTextState> = _guideState.asStateFlow()

    private val _moodState = MutableStateFlow<MoodSearchState>(MoodSearchState.Idle)
    val moodState: StateFlow<MoodSearchState> = _moodState.asStateFlow()

    private val _musicState = MutableStateFlow<MusicSuggestState>(MusicSuggestState.Idle)
    val musicState: StateFlow<MusicSuggestState> = _musicState.asStateFlow()

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun sendChatMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        _chatMessages.value = _chatMessages.value + AiChatMessage(isUser = true, text = trimmed)
        _chatState.value = AiTextState.Loading

        viewModelScope.launch {
            try {
                val ctx = appContext
                val personalReply = if (ctx != null && UnifiedAiService.getUserApiKey(ctx).isNotBlank()) {
                    val convo = buildString {
                        chatHistory.takeLast(8).forEach { c ->
                            append(if (c.role == "user") "User: " else "Assistant: ")
                            appendLine(c.parts.joinToString("") { (it as? com.google.firebase.ai.type.TextPart)?.text.orEmpty() })
                        }
                        append("User: ").append(trimmed)
                    }
                    UnifiedAiService.generateText(
                        context = ctx,
                        prompt = convo,
                        systemInstruction = "You are DMXplay's cinema and music guide. Recommend movies, series, anime, and soundtracks concisely and helpfully. Avoid major plot spoilers unless asked. Format lists cleanly with bullet points and release years.",
                        maxOutputTokens = 768
                    )?.text
                } else null

                val reply = personalReply ?: runWithFallback(primaryTextModel, fallbackTextModel) { model ->
                    val chat = model.startChat(history = chatHistory.toList())
                    val sb = StringBuilder()
                    chat.sendMessageStream(trimmed).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            _chatState.value = AiTextState.Streaming(sb.toString())
                        }
                    }
                    sb.toString()
                }
                if (reply.isNotBlank()) {
                    chatHistory.add(content("user") { text(trimmed) })
                    chatHistory.add(content("model") { text(reply) })
                    _chatMessages.value = _chatMessages.value + AiChatMessage(isUser = false, text = reply)
                    _chatState.value = AiTextState.Success(reply)
                } else {
                    _chatState.value = AiTextState.Error("Received an empty response. Please try again.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _chatState.value = AiTextState.Error("Response timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat error", e)
                _chatState.value = AiTextState.Error(e.localizedMessage ?: "Unable to reach AI guide.")
            }
        }
    }

    fun clearChat() {
        chatHistory.clear()
        _chatMessages.value = emptyList()
        _chatState.value = AiTextState.Idle
    }

    fun generateSpoilerFreeGuide(title: String, isTvShow: Boolean, year: String?, synopsis: String?) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        val kind = if (isTvShow) "TV series" else "movie"
        val prompt = buildString {
            append("Give me a crisp, completely SPOILER-FREE viewing guide for the $kind \"$cleanTitle\"")
            if (!year.isNullOrBlank()) append(" ($year)")
            append(".\n")
            if (!synopsis.isNullOrBlank()) {
                append("Known synopsis context: ${synopsis.take(500)}\n")
            }
            append(
                "Include these short sections:\n" +
                    "1. What It's About (2-3 sentences, zero spoilers)\n" +
                    "2. Vibe & Pacing\n" +
                    "3. Who Will Love It\n" +
                    "4. Similar Titles to Watch Next (3 picks)"
            )
        }

        _guideState.value = AiTextState.Loading
        viewModelScope.launch {
            try {
                val ctx = appContext
                val personalGuide = if (ctx != null && UnifiedAiService.getUserApiKey(ctx).isNotBlank()) {
                    UnifiedAiService.generateText(context = ctx, prompt = prompt, maxOutputTokens = 768)?.text
                } else null
                val result = personalGuide ?: runWithFallback(primaryTextModel, fallbackTextModel) { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            _guideState.value = AiTextState.Streaming(sb.toString())
                        }
                    }
                    sb.toString()
                }
                if (result.isNotBlank()) {
                    _guideState.value = AiTextState.Success(result)
                } else {
                    _guideState.value = AiTextState.Error("No guide generated. Please retry.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Guide timed out", e)
                _guideState.value = AiTextState.Error("Guide timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Guide error", e)
                _guideState.value = AiTextState.Error(e.localizedMessage ?: "Could not load viewing guide.")
            }
        }
    }

    fun resetGuide() {
        _guideState.value = AiTextState.Idle
    }

    fun searchByMood(moodQuery: String) {
        val trimmed = moodQuery.trim()
        if (trimmed.isEmpty()) return
        _moodState.value = MoodSearchState.Loading
        val prompt = "Recommend 6 movies, series, or anime matching this exact mood/request: \"$trimmed\"."

        viewModelScope.launch {
            try {
                val ctx = appContext
                val personalJson = if (ctx != null && UnifiedAiService.getUserApiKey(ctx).isNotBlank()) {
                    UnifiedAiService.generateText(
                        context = ctx,
                        prompt = "$prompt Return JSON object with key \"items\" containing array of {title, year, type, reason}.",
                        maxOutputTokens = 2048,
                        jsonMode = true
                    )?.text
                } else null
                val jsonText = personalJson ?: runWithFallback(primaryMoodModel, fallbackMoodModel) { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                    sb.toString()
                }
                if (jsonText.isBlank()) {
                    _moodState.value = MoodSearchState.Error("Empty response. Please try again.")
                    return@launch
                }
                val root = JSONObject(jsonText)
                val arr = root.optJSONArray("items")
                val parsed = mutableListOf<MoodSearchRecommendation>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        if (title.isNotEmpty()) {
                            parsed.add(
                                MoodSearchRecommendation(
                                    title = title,
                                    year = obj.optString("year").trim(),
                                    type = obj.optString("type", "Movie").trim(),
                                    reason = obj.optString("reason").trim()
                                )
                            )
                        }
                    }
                }
                if (parsed.isNotEmpty()) {
                    _moodState.value = MoodSearchState.Success(parsed)
                } else {
                    _moodState.value = MoodSearchState.Error("No matching titles found. Try describing the vibe differently.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Mood search timed out", e)
                _moodState.value = MoodSearchState.Error("Mood search timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mood search error", e)
                _moodState.value = MoodSearchState.Error(e.localizedMessage ?: "Mood search failed.")
            }
        }
    }

    fun suggestMusicPlaylist(vibeQuery: String) {
        val trimmed = vibeQuery.trim()
        if (trimmed.isEmpty()) return
        _musicState.value = MusicSuggestState.Loading
        val prompt = "Create a curated 8-track music playlist matching this vibe or occasion: \"$trimmed\"."

        viewModelScope.launch {
            try {
                val ctx = appContext
                val personalJson = if (ctx != null && UnifiedAiService.getUserApiKey(ctx).isNotBlank()) {
                    UnifiedAiService.generateText(
                        context = ctx,
                        prompt = "$prompt Return JSON object with keys playlistName, moodSummary, tracks (array of {title, artist, reason}).",
                        maxOutputTokens = 2048,
                        jsonMode = true
                    )?.text
                } else null
                val jsonText = personalJson ?: runWithFallback(primaryPlaylistModel, fallbackPlaylistModel) { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                    sb.toString()
                }
                if (jsonText.isBlank()) {
                    _musicState.value = MusicSuggestState.Error("Empty response. Please try again.")
                    return@launch
                }
                val root = JSONObject(jsonText)
                val name = root.optString("playlistName", "DMXplay Mix").trim()
                val summary = root.optString("moodSummary", "").trim()
                val tracksArr = root.optJSONArray("tracks")
                val tracks = mutableListOf<AiTrackSuggestion>()
                if (tracksArr != null) {
                    for (i in 0 until tracksArr.length()) {
                        val obj = tracksArr.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        if (title.isNotEmpty()) {
                            tracks.add(
                                AiTrackSuggestion(
                                    title = title,
                                    artist = obj.optString("artist").trim(),
                                    reason = obj.optString("reason").trim()
                                )
                            )
                        }
                    }
                }
                if (tracks.isNotEmpty()) {
                    _musicState.value = MusicSuggestState.Success(
                        AiPlaylistSuggestion(name, summary, tracks)
                    )
                } else {
                    _musicState.value = MusicSuggestState.Error("Could not build playlist tracks. Please retry.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Playlist suggestion timed out", e)
                _musicState.value = MusicSuggestState.Error("Playlist request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Playlist suggestion error", e)
                _musicState.value = MusicSuggestState.Error(e.localizedMessage ?: "Failed to generate playlist.")
            }
        }
    }
}
