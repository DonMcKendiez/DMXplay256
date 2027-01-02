package com.example.data.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class GuideChannel(
    val number: Int,
    val id: String,
    val name: String,
    val logo: String,
    val group: String,
    val countryCode: String,
    val streamUrl: String
)

data class ProgrammeSlot(
    val id: String,
    val channelId: String,
    val title: String,
    val description: String,
    val startMs: Long,
    val endMs: Long,
    val isFallback: Boolean = false
)

object IptvOrgRepository {
    private const val TAG = "IptvOrgRepository"

    private val client = OkHttpClient.Builder()
        .dns(AppDohDns)
        .connectionPool(AppDohDns.registerConnectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES)))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private data class CachedGuide(
        val channels: List<GuideChannel>,
        val epgByChannel: Map<String, List<ProgrammeSlot>>,
        val fetchedAtMs: Long,
        val hasPartialOrEmptyData: Boolean
    )

    private val cache = ConcurrentHashMap<String, CachedGuide>()
    private const val CACHE_TTL_MS = 20L * 60 * 1000L
    private const val EMPTY_RETRY_TTL_MS = 2L * 60 * 1000L

    suspend fun loadRegionGuide(
        countryCode: String,
        forceRefresh: Boolean = false
    ): Pair<List<GuideChannel>, Map<String, List<ProgrammeSlot>>> = withContext(Dispatchers.IO) {
        val cc = countryCode.lowercase(Locale.US).ifBlank { "ug" }
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cache[cc]?.let { entry ->
                val ttl = if (entry.hasPartialOrEmptyData) EMPTY_RETRY_TTL_MS else CACHE_TTL_MS
                if (now - entry.fetchedAtMs < ttl) {
                    return@withContext entry.channels to entry.epgByChannel
                }
            }
        }

        val workerChannels = fetchChannelsFromWorker(cc)
        val finalChannels = if (workerChannels.size >= 12) {
            workerChannels
        } else {
            val m3uUrl = "https://iptv-org.github.io/iptv/countries/$cc.m3u"
            val channels = fetchAndParseM3u(m3uUrl, cc)

            // Merge international general, news, and English feeds if regional list is sparse or unavailable
            val combined = if (channels.size < 12 && cc != "int") {
                val general = fetchAndParseM3u("https://iptv-org.github.io/iptv/categories/general.m3u", cc).take(24)
                val news = if (general.size < 12) {
                    fetchAndParseM3u("https://iptv-org.github.io/iptv/categories/news.m3u", cc).take(16)
                } else {
                    emptyList()
                }
                val engFallback = if ((channels.size + general.size + news.size) < 12) {
                    fetchAndParseM3u("https://iptv-org.github.io/iptv/languages/eng.m3u", cc).take(30)
                } else {
                    emptyList()
                }
                (workerChannels + channels + general + news + engFallback)
                    .distinctBy { it.streamUrl }
                    .take(120)
                    .mapIndexed { i, ch -> ch.copy(number = 101 + i) }
            } else {
                (workerChannels + channels)
                    .distinctBy { it.streamUrl }
                    .take(120)
                    .mapIndexed { i, ch -> ch.copy(number = 101 + i) }
            }
            combined
        }

        val epgMap = if (finalChannels.isNotEmpty()) fetchCountryEpg(cc, finalChannels) else emptyMap()
        val partial = finalChannels.isEmpty() || epgMap.isEmpty()
        cache[cc] = CachedGuide(finalChannels, epgMap, now, hasPartialOrEmptyData = partial)
        finalChannels to epgMap
    }

    private suspend fun fetchChannelsFromWorker(countryCode: String): List<GuideChannel> {
        val json = DmxWorkerApiClient.fetchIptvChannelsJson(countryCode) ?: return emptyList()
        val arr = json.optJSONArray("channels") ?: return emptyList()
        val out = ArrayList<GuideChannel>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("title").trim()
            val streamUrl = obj.optString("streamUrl").trim()
            if (name.isBlank() || !streamUrl.startsWith("https://", ignoreCase = true)) continue
            out.add(
                GuideChannel(
                    number = 101 + out.size,
                    id = obj.optString("id").ifBlank { "iptv_${out.size + 1}" },
                    name = name,
                    logo = obj.optString("poster").replaceFirst("http://", "https://"),
                    group = obj.optString("group").ifBlank { "Live TV" },
                    countryCode = obj.optString("country").ifBlank { countryCode.uppercase(Locale.US) },
                    streamUrl = streamUrl
                )
            )
        }
        return out
    }

    private fun fetchAndParseM3u(url: String, countryCode: String): List<GuideChannel> {
        val result = mutableListOf<GuideChannel>()
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                resp.body?.string() ?: return emptyList()
            }

            var currentId = ""
            var currentName = ""
            var currentLogo = ""
            var currentGroup = "General"

            val idRegex = Regex("""tvg-id="([^"]*)"""")
            val logoRegex = Regex("""tvg-logo="([^"]*)"""")
            val groupRegex = Regex("""group-title="([^"]*)"""")

            body.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.startsWith("#EXTINF")) {
                    currentId = idRegex.find(line)?.groupValues?.get(1).orEmpty()
                    currentLogo = logoRegex.find(line)?.groupValues?.get(1).orEmpty()
                    currentGroup = groupRegex.find(line)?.groupValues?.get(1)?.ifBlank { "General" } ?: "General"
                    currentName = line.substringAfterLast(",").trim()
                } else if (line.startsWith("http://") || line.startsWith("https://")) {
                    if (currentName.isNotBlank()) {
                        val safeId = currentId.ifBlank { currentName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
                        val safeLogo = currentLogo.replace("http://", "https://")
                        result.add(
                            GuideChannel(
                                number = 101 + result.size,
                                id = safeId,
                                name = currentName,
                                logo = safeLogo,
                                group = currentGroup.substringBefore(";").trim(),
                                countryCode = countryCode.uppercase(Locale.US),
                                streamUrl = line
                            )
                        )
                    }
                    currentId = ""
                    currentName = ""
                    currentLogo = ""
                    currentGroup = "General"
                }
            }
            result.take(120)
        } catch (e: Exception) {
            Log.w(TAG, "Failed M3U fetch $url: ${e.message}")
            emptyList()
        }
    }

    private fun fetchCountryEpg(
        countryCode: String,
        channels: List<GuideChannel>
    ): Map<String, List<ProgrammeSlot>> {
        val epgCandidates = listOf(
            "https://iptv-epg.org/files/epg-$countryCode.xml.gz",
            "https://epgshare01.online/epgshare01/epg_ripper_${countryCode.uppercase(Locale.US)}1.xml.gz"
        )
        for (epgUrl in epgCandidates) {
            val result = parseXmlTvEpg(epgUrl, channels)
            if (result.isNotEmpty()) return result
        }
        return emptyMap()
    }

    private fun parseXmlTvEpg(
        epgUrl: String,
        channels: List<GuideChannel>
    ): Map<String, List<ProgrammeSlot>> {
        val channelIds = channels.map { it.id.lowercase(Locale.ROOT) }.toSet()
        val parsed = mutableMapOf<String, MutableList<ProgrammeSlot>>()

        try {
            val req = Request.Builder()
                .url(epgUrl)
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyMap()
                val rawStream = resp.body?.byteStream() ?: return emptyMap()
                GZIPInputStream(rawStream).bufferedReader().use { reader ->
                    val now = System.currentTimeMillis()
                    val windowEnd = now + 24L * 60 * 60 * 1000L
                    val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val factory = XmlPullParserFactory.newInstance()
                    val parser = factory.newPullParser()
                    parser.setInput(reader)

                    var event = parser.eventType
                    var activeCh = ""
                    var activeStart = 0L
                    var activeEnd = 0L
                    var activeTitle = ""
                    var activeDesc = ""
                    var insideTag = ""
                    var matchedCount = 0
                    var eventsScanned = 0

                    // Scan full feed safely without truncating early before target channels appear
                    while (event != XmlPullParser.END_DOCUMENT && matchedCount < 600 && eventsScanned < 200_000) {
                        eventsScanned++
                        when (event) {
                            XmlPullParser.START_TAG -> {
                                when (parser.name) {
                                    "programme" -> {
                                        val ch = parser.getAttributeValue(null, "channel")?.lowercase(Locale.ROOT).orEmpty()
                                        if (ch in channelIds && (parsed[ch]?.size ?: 0) < 8) {
                                            activeCh = ch
                                            activeStart = parseXmlTvTime(parser.getAttributeValue(null, "start"), fmt)
                                            activeEnd = parseXmlTvTime(parser.getAttributeValue(null, "stop"), fmt)
                                            activeTitle = ""
                                            activeDesc = ""
                                        } else {
                                            activeCh = ""
                                        }
                                    }
                                    "title", "desc" -> if (activeCh.isNotEmpty()) insideTag = parser.name
                                }
                            }
                            XmlPullParser.TEXT -> {
                                if (activeCh.isNotEmpty()) {
                                    when (insideTag) {
                                        "title" -> activeTitle += parser.text
                                        "desc" -> activeDesc += parser.text
                                    }
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                if (parser.name == "title" || parser.name == "desc") insideTag = ""
                                if (parser.name == "programme" && activeCh.isNotEmpty() && activeEnd > now && activeStart < windowEnd && activeTitle.isNotBlank()) {
                                    val slot = ProgrammeSlot(
                                        id = "${activeCh}_${activeStart}",
                                        channelId = activeCh,
                                        title = activeTitle.trim(),
                                        description = activeDesc.trim(),
                                        startMs = activeStart,
                                        endMs = activeEnd
                                    )
                                    parsed.getOrPut(activeCh) { mutableListOf() }.add(slot)
                                    matchedCount++
                                    activeCh = ""
                                }
                            }
                        }
                        event = parser.next()
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "EPG parse skipped for $epgUrl: ${e.message}")
        }

        return parsed.mapValues { (_, list) -> list.sortedBy { it.startMs }.take(8) }
    }

    private fun parseXmlTvTime(raw: String?, fmt: SimpleDateFormat): Long {
        if (raw.isNullOrBlank()) return 0L
        return try {
            fmt.parse(raw.trim())?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
