package com.example.util

import android.content.Context
import com.example.data.model.SubtitleItem
import com.example.data.network.AppDohDns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

object SubtitleAutoMatcher {
    private const val PREFS = "dmxplay_media_prefs"
    private const val KEY_AUTO_SUBS = "auto_match_subtitles_enabled"

    private val client = OkHttpClient.Builder()
        .dns(AppDohDns)
        .connectionPool(ConnectionPool(3, 2, TimeUnit.MINUTES))
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun ensureHttps(url: String): String =
        if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

    private fun toOpenSubtitlesLang(code: String): String = when (code.lowercase(Locale.ROOT).take(2)) {
        "hi" -> "hin"
        "es" -> "spa"
        "fr" -> "fre"
        "de" -> "ger"
        "pt" -> "por"
        "ar" -> "ara"
        "ta" -> "tam"
        "te" -> "tel"
        "ja" -> "jpn"
        "ko" -> "kor"
        "sw" -> "swa"
        "tr" -> "tur"
        "ru" -> "rus"
        else -> "eng"
    }

    fun isAutoMatchEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_SUBS, true)

    fun setAutoMatchEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_SUBS, enabled)
            .apply()
    }

    /**
     * Picks the best subtitle matching the user's preferred language (or English fallback).
     */
    fun pickBestSubtitle(context: Context, available: List<SubtitleItem>): SubtitleItem? {
        if (available.isEmpty()) return null
        val prefLang = UserSignalsAndRegionManager.regionFlow.value.languageCode.lowercase(Locale.ROOT)
        val langName = UserSignalsAndRegionManager.supportedLanguages
            .firstOrNull { it.first == prefLang }?.second?.lowercase(Locale.ROOT) ?: "english"

        return available.firstOrNull {
            it.language.lowercase(Locale.ROOT).contains(prefLang) ||
                it.language.lowercase(Locale.ROOT).contains(langName)
        } ?: available.firstOrNull {
            it.language.lowercase(Locale.ROOT).contains("en") ||
                it.language.lowercase(Locale.ROOT).contains("english")
        } ?: available.firstOrNull()
    }

    /**
     * Downloads a subtitle file (.srt / .vtt) into the app cache so playback stays instant offline.
     * Transparently decompresses gzipped archives (e.g., OpenSubtitles .gz downloads).
     */
    suspend fun cacheSubtitleLocally(context: Context, subtitle: SubtitleItem): File? = withContext(Dispatchers.IO) {
        val rawUrl = subtitle.url.trim()
        if (rawUrl.isBlank()) return@withContext null
        val targetUrl = ensureHttps(rawUrl)
        try {
            val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
            val ext = if (subtitle.format.contains("vtt", ignoreCase = true) || targetUrl.contains(".vtt", ignoreCase = true)) "vtt" else "srt"
            val safeHash = targetUrl.hashCode().toString().replace("-", "n")
            val target = File(dir, "sub_$safeHash.$ext")
            if (target.exists() && target.length() > 32) return@withContext target

            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "DMXplay/4.9 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val rawBytes = resp.body?.bytes() ?: return@withContext null
                if (rawBytes.size < 16) return@withContext null
                val isGzip = (rawBytes.size >= 2 && rawBytes[0] == 0x1f.toByte() && rawBytes[1] == 0x8b.toByte()) ||
                    targetUrl.endsWith(".gz", ignoreCase = true)
                val finalBytes = if (isGzip) {
                    try {
                        GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() }
                    } catch (_: Exception) {
                        return@withContext null
                    }
                } else {
                    rawBytes
                }
                if (finalBytes.size < 16) return@withContext null
                target.writeBytes(finalBytes)
                target
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Best-effort public subtitle fallback search by title when a provider returns no subtitle tracks.
     */
    suspend fun searchExternalSubtitles(
        title: String,
        preferredLang: String = "en"
    ): List<SubtitleItem> = withContext(Dispatchers.IO) {
        val clean = title.trim()
        if (clean.isBlank()) return@withContext emptyList()
        return@withContext try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val subLang = toOpenSubtitlesLang(preferredLang)
            val url = "https://rest.opensubtitles.org/search/query-$encoded/sublanguageid-$subLang"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "DMXplay v4.9")
                .header("X-User-Agent", "DMXplay v4.9")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string().orEmpty()
                if (!body.trimStart().startsWith("[")) return@withContext emptyList()
                val arr = JSONArray(body)
                val out = mutableListOf<SubtitleItem>()
                for (i in 0 until minOf(arr.length(), 6)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val dlUrl = obj.optString("SubDownloadLink").takeIf { it.isNotBlank() }?.let(::ensureHttps) ?: continue
                    val lang = obj.optString("LanguageName", preferredLang)
                    val subFmt = obj.optString("SubFormat", "")
                    val fmt = if (subFmt.contains("vtt", true) || dlUrl.contains(".vtt", true)) "vtt" else "srt"
                    out.add(
                        SubtitleItem(
                            language = lang,
                            url = dlUrl,
                            format = fmt
                        )
                    )
                }
                out
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
