package com.example.data.network

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class IptvChannelMeta(
    val id: String,
    val name: String,
    val network: String = "",
    val owners: List<String> = emptyList(),
    val country: String = "",
    val categories: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val format: String = "",
    val launched: String = "",
    val website: String = ""
) {
    val hasRichFields: Boolean
        get() = network.isNotBlank() || owners.isNotEmpty() || launched.isNotBlank() || website.isNotBlank() || categories.isNotEmpty()
}

sealed interface ChannelAboutState {
    data object Loading : ChannelAboutState
    data class Success(
        val meta: IptvChannelMeta?,
        val summary: String,
        val sourceLabel: String
    ) : ChannelAboutState
    data class Error(val message: String) : ChannelAboutState
}

object IptvChannelMetadataRepository {
    private const val TAG = "IptvMetaRepo"
    private const val PRIMARY_MODEL = "gemini-4-hydrogen"
    private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    private const val CHANNELS_JSON_URL = "https://iptv-org.github.io/api/channels.json"
    private const val FEEDS_JSON_URL = "https://iptv-org.github.io/api/feeds.json"
    private const val REGISTRY_TTL_MS = 24L * 60 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .dns(AppDohDns)
        .connectionPool(AppDohDns.registerConnectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES)))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 320
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 320
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    @Volatile
    private var channelsById: Map<String, IptvChannelMeta>? = null
    @Volatile
    private var channelsByNormName: Map<String, IptvChannelMeta>? = null
    @Volatile
    private var registryLoadedAt = 0L

    private val summaryCache = ConcurrentHashMap<String, Pair<String, String>>()

    private fun norm(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    suspend fun loadChannelAbout(
        context: Context,
        channelId: String,
        channelName: String,
        category: String,
        countryCode: String,
        forceRefresh: Boolean = false
    ): ChannelAboutState = withContext(Dispatchers.IO) {
        val cacheKey = norm(channelId.ifBlank { channelName })
        if (!forceRefresh) {
            loadDiskSummary(context, cacheKey)?.let { (savedSummary, savedSource) ->
                val meta = tryEnsureRegistry(context)?.let { lookupMeta(channelId, channelName) }
                return@withContext ChannelAboutState.Success(meta, savedSummary, savedSource)
            }
        }

        val registryLoaded = tryEnsureRegistry(context) != null
        val meta = if (registryLoaded) lookupMeta(channelId, channelName) else null

        val facts = buildList {
            if (meta != null) {
                if (meta.network.isNotBlank()) add("Network: ${meta.network}")
                if (meta.owners.isNotEmpty()) add("Operated by ${meta.owners.joinToString(", ")}")
                if (meta.country.isNotBlank()) add("Country code: ${meta.country.uppercase(Locale.US)}")
                if (meta.categories.isNotEmpty()) add("Categories: ${meta.categories.joinToString(", ")}")
                if (meta.languages.isNotEmpty()) add("Languages: ${meta.languages.joinToString(", ")}")
                if (meta.format.isNotBlank()) add("Format: ${meta.format}")
                if (meta.launched.isNotBlank()) add("Launched: ${meta.launched}")
                if (meta.website.isNotBlank()) add("Official site: ${meta.website}")
            } else {
                if (category.isNotBlank()) add("Category: $category")
                if (countryCode.isNotBlank()) add("Region: ${countryCode.uppercase(Locale.US)}")
            }
        }

        // Enhance sparse or missing descriptions with Gemini via Firebase AI Logic (App Check secured).
        val aiSummary = tryGenerateAiAbout(channelName, countryCode, category, meta)
        if (!aiSummary.isNullOrBlank()) {
            val sourceLabel = if (meta != null) "iptv-org GitHub + Gemini" else "Gemini AI"
            summaryCache[cacheKey] = aiSummary to sourceLabel
            saveDiskSummary(context, cacheKey, aiSummary, sourceLabel)
            return@withContext ChannelAboutState.Success(meta, aiSummary, sourceLabel)
        }

        if (meta != null && facts.isNotEmpty()) {
            val factual = "${channelName} is a live TV channel listed in the iptv-org directory. ${facts.joinToString(" • ")}."
            summaryCache[cacheKey] = factual to "iptv-org GitHub"
            saveDiskSummary(context, cacheKey, factual, "iptv-org GitHub")
            return@withContext ChannelAboutState.Success(meta, factual, "iptv-org GitHub")
        }

        ChannelAboutState.Error(
            "Could not load channel information from iptv-org or Gemini right now. Tap retry to try again."
        )
    }

    private suspend fun tryGenerateAiAbout(
        channelName: String,
        countryCode: String,
        category: String,
        meta: IptvChannelMeta?
    ): String? {
        val prompt = buildString {
            appendLine("Write a concise, factual 2-3 sentence 'About this TV channel' overview for \"$channelName\".")
            if (countryCode.isNotBlank()) appendLine("Region/Country code: ${countryCode.uppercase(Locale.US)}.")
            if (category.isNotBlank()) appendLine("Listed category: $category.")
            if (meta != null) {
                if (meta.network.isNotBlank()) appendLine("Parent network: ${meta.network}.")
                if (meta.owners.isNotEmpty()) appendLine("Owners: ${meta.owners.joinToString(", ")}.")
                if (meta.launched.isNotBlank()) appendLine("Launched: ${meta.launched}.")
                if (meta.languages.isNotEmpty()) appendLine("Languages: ${meta.languages.joinToString(", ")}.")
                if (meta.website.isNotBlank()) appendLine("Website: ${meta.website}.")
            }
            append("Only state verifiable general facts and typical programming style. No markdown headings or bullet points.")
        }

        suspend fun run(model: GenerativeModel, timeoutMs: Long): String? =
            withTimeout(timeoutMs) {
                model.generateContent(prompt).text?.trim()?.takeIf { it.isNotBlank() }
            }

        return try {
            run(primaryModel, 14_000L)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Primary Gemini channel summary failed: ${e.message}")
            try {
                run(fallbackModel, 18_000L)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e2: Exception) {
                Log.w(TAG, "Fallback Gemini channel summary failed: ${e2.message}")
                null
            }
        }
    }

    private fun lookupMeta(channelId: String, channelName: String): IptvChannelMeta? {
        val byId = channelsById ?: return null
        val byName = channelsByNormName ?: return null
        val idKey = channelId.trim().lowercase(Locale.US)
        if (idKey.isNotBlank()) {
            byId[idKey]?.let { return it }
            val stripped = idKey.substringBefore("@")
            byId[stripped]?.let { return it }
        }
        val n = norm(channelName)
        if (n.isNotBlank()) {
            byName[n]?.let { return it }
            byName.entries.firstOrNull { (k, _) ->
                k.length >= 4 && n.length >= 4 && (k.contains(n) || n.contains(k))
            }?.value?.let { return it }
        }
        return null
    }

    private fun tryEnsureRegistry(context: Context): Boolean? {
        val now = System.currentTimeMillis()
        if (channelsById != null && (now - registryLoadedAt < REGISTRY_TTL_MS)) {
            return true
        }
        val diskFile = File(context.cacheDir, "iptv_org_channels_api.json")
        val channelsJson = try {
            if (diskFile.exists() && diskFile.length() > 100 && (now - diskFile.lastModified() < REGISTRY_TTL_MS)) {
                diskFile.readText()
            } else {
                val req = Request.Builder()
                    .url(CHANNELS_JSON_URL)
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return null
                    val body = resp.body?.string() ?: return null
                    diskFile.writeText(body)
                    body
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed fetching iptv-org channels.json: ${e.message}")
            if (diskFile.exists() && diskFile.length() > 100) diskFile.readText() else return null
        }

        val feedsByChannel = fetchFeedsIndex(context)

        return try {
            val arr = JSONArray(channelsJson)
            val idMap = HashMap<String, IptvChannelMeta>(arr.length())
            val nameMap = HashMap<String, IptvChannelMeta>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() && name.isEmpty()) continue
                val feedInfo = feedsByChannel[id.lowercase(Locale.US)]
                val cats = buildList {
                    val cArr = obj.optJSONArray("categories")
                    if (cArr != null) {
                        for (j in 0 until cArr.length()) {
                            cArr.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
                val owners = buildList {
                    val oArr = obj.optJSONArray("owners")
                    if (oArr != null) {
                        for (j in 0 until oArr.length()) {
                            oArr.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
                val meta = IptvChannelMeta(
                    id = id,
                    name = name,
                    network = obj.optString("network").takeIf { it != "null" }.orEmpty(),
                    owners = owners,
                    country = obj.optString("country").takeIf { it != "null" }.orEmpty(),
                    categories = cats,
                    languages = feedInfo?.first.orEmpty(),
                    format = feedInfo?.second.orEmpty(),
                    launched = obj.optString("launched").takeIf { it != "null" }.orEmpty(),
                    website = obj.optString("website").takeIf { it != "null" }.orEmpty()
                )
                if (id.isNotEmpty()) idMap[id.lowercase(Locale.US)] = meta
                val nn = norm(name)
                if (nn.isNotEmpty() && !nameMap.containsKey(nn)) nameMap[nn] = meta
            }
            channelsById = idMap
            channelsByNormName = nameMap
            registryLoadedAt = now
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing iptv-org channels.json: ${e.message}")
            null
        }
    }

    private fun fetchFeedsIndex(context: Context): Map<String, Pair<List<String>, String>> {
        val diskFile = File(context.cacheDir, "iptv_org_feeds_api.json")
        val now = System.currentTimeMillis()
        val json = try {
            if (diskFile.exists() && diskFile.length() > 100 && (now - diskFile.lastModified() < REGISTRY_TTL_MS)) {
                diskFile.readText()
            } else {
                val req = Request.Builder()
                    .url(FEEDS_JSON_URL)
                    .header("User-Agent", "DMXplay/4.9 (Android)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return emptyMap()
                    val body = resp.body?.string() ?: return emptyMap()
                    diskFile.writeText(body)
                    body
                }
            }
        } catch (_: Exception) {
            return emptyMap()
        }
        return try {
            val arr = JSONArray(json)
            val result = HashMap<String, Pair<List<String>, String>>(arr.length() / 2)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val ch = obj.optString("channel").trim().lowercase(Locale.US)
                if (ch.isEmpty()) continue
                if (!obj.optBoolean("is_main", false) && result.containsKey(ch)) continue
                val langs = buildList {
                    val lArr = obj.optJSONArray("languages")
                    if (lArr != null) {
                        for (j in 0 until lArr.length()) {
                            lArr.optString(j).takeIf { it.isNotBlank() }?.uppercase(Locale.US)?.let { add(it) }
                        }
                    }
                }
                val fmt = obj.optString("format").takeIf { it != "null" }.orEmpty()
                result[ch] = langs to fmt
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun summaryFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, "iptv_about_cache").apply { mkdirs() }
        return File(dir, "${key.take(64)}.txt")
    }

    private fun loadDiskSummary(context: Context, key: String): Pair<String, String>? {
        summaryCache[key]?.let { return it }
        return try {
            val f = summaryFile(context, key)
            if (!f.exists() || (System.currentTimeMillis() - f.lastModified() > 7L * 24 * 60 * 60 * 1000L)) {
                return null
            }
            val raw = f.readText()
            val idx = raw.indexOf('\n')
            if (idx <= 0) return null
            val source = raw.substring(0, idx).trim()
            val body = raw.substring(idx + 1).trim()
            if (body.isBlank()) return null
            (body to source).also { summaryCache[key] = it }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveDiskSummary(context: Context, key: String, summary: String, source: String) {
        try {
            summaryFile(context, key).writeText("$source\n$summary")
        } catch (_: Exception) {}
    }
}
