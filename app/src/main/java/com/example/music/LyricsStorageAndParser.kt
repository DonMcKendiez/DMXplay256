package com.example.music

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.LrcLine
import com.example.data.model.MusicLyrics
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

enum class LyricsFormat(val label: String, val extension: String) {
    LRC("LRC Synced", ".lrc"),
    SRT("SRT Subtitles", ".srt"),
    VTT("WebVTT", ".vtt"),
    PLAIN("Plain Text", ".txt")
}

data class ParsedLyrics(
    val format: LyricsFormat,
    val plainText: String,
    val syncedLines: List<LrcLine>,
    val embeddedOffsetMs: Long = 0L
) {
    val lineCount: Int
        get() = if (syncedLines.isNotEmpty()) syncedLines.size else plainText.lines().count { it.isNotBlank() }

    fun toMusicLyrics(sourceLabel: String): MusicLyrics = MusicLyrics(
        plainText = plainText,
        syncedLines = syncedLines,
        sourceLabel = sourceLabel
    )
}

data class SavedCustomLyrics(
    val trackKey: String,
    val rawContent: String,
    val format: LyricsFormat,
    val sourceLabel: String,
    val syncOffsetMs: Long,
    val updatedAtMs: Long
)

/**
 * Multi-format lyrics parser (LRC, SRT, VTT, TXT) and zero-permission
 * app-private per-track persistent lyrics store.
 */
object LyricsStorageAndParser {
    private const val DIR_NAME = "custom_lyrics"
    private const val PREFS_OFFSETS = "dmx_lyrics_offsets"
    private const val MAX_FILE_BYTES = 1_048_576 // 1 MB guard

    private val lrcTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val lrcOffsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val srtTimeRegex = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->""")
    private val vttShortTimeRegex = Regex("""(\d{1,2}):(\d{2})\.(\d{1,3})\s*-->""")
    private val htmlTagRegex = Regex("""<[^>]+>""")

    fun trackKey(sourceId: String, trackId: String): String = "${sourceId}_${trackId}"

    private fun hashedFileName(trackKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(trackKey.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32) + ".json"
    }

    private fun lyricsDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun detectFormat(raw: String, fileName: String = ""): LyricsFormat {
        val lowerName = fileName.lowercase()
        val trimmed = raw.trimStart('\uFEFF').trim()
        return when {
            lowerName.endsWith(".lrc") -> LyricsFormat.LRC
            lowerName.endsWith(".srt") -> LyricsFormat.SRT
            lowerName.endsWith(".vtt") -> LyricsFormat.VTT
            trimmed.startsWith("WEBVTT", ignoreCase = true) -> LyricsFormat.VTT
            srtTimeRegex.containsMatchIn(trimmed) -> if (trimmed.contains("-->") && trimmed.contains(",")) LyricsFormat.SRT else LyricsFormat.VTT
            vttShortTimeRegex.containsMatchIn(trimmed) -> LyricsFormat.VTT
            lrcTagRegex.containsMatchIn(trimmed) -> LyricsFormat.LRC
            else -> LyricsFormat.PLAIN
        }
    }

    fun parseAny(raw: String, fileName: String = ""): ParsedLyrics {
        val cleanRaw = raw.replace("\r\n", "\n").replace("\r", "\n").trimStart('\uFEFF').trim()
        if (cleanRaw.isBlank()) {
            return ParsedLyrics(LyricsFormat.PLAIN, "", emptyList(), 0L)
        }
        val detected = detectFormat(cleanRaw, fileName)
        return when (detected) {
            LyricsFormat.LRC -> parseLrc(cleanRaw)
            LyricsFormat.SRT -> parseSrtOrVtt(cleanRaw, isVtt = false)
            LyricsFormat.VTT -> parseSrtOrVtt(cleanRaw, isVtt = true)
            LyricsFormat.PLAIN -> ParsedLyrics(LyricsFormat.PLAIN, cleanRaw, emptyList(), 0L)
        }
    }

    fun parseLrc(raw: String): ParsedLyrics {
        val embeddedOffset = lrcOffsetRegex.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val lines = mutableListOf<LrcLine>()
        val plainFallback = mutableListOf<String>()

        raw.lineSequence().forEach { original ->
            val trimmed = original.trim()
            if (trimmed.isEmpty()) return@forEach
            val matches = lrcTagRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lastEnd = matches.last().range.last + 1
                val text = trimmed.substring(lastEnd).replace(htmlTagRegex, "").trim()
                if (text.isNotEmpty()) {
                    matches.forEach { m ->
                        val min = m.groupValues[1].toLongOrNull() ?: return@forEach
                        val sec = m.groupValues[2].toLongOrNull() ?: return@forEach
                        val ms = parseFractionMs(m.groupValues[3])
                        lines.add(LrcLine(timeMs = (min * 60_000L) + (sec * 1_000L) + ms, text = text))
                    }
                }
            } else if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
                plainFallback.add(trimmed)
            }
        }

        val sorted = lines.sortedBy { it.timeMs }
        val plain = if (sorted.isNotEmpty()) {
            sorted.joinToString("\n") { it.text }
        } else {
            plainFallback.joinToString("\n").ifBlank { raw }
        }
        return ParsedLyrics(
            format = if (sorted.isNotEmpty()) LyricsFormat.LRC else LyricsFormat.PLAIN,
            plainText = plain,
            syncedLines = sorted,
            embeddedOffsetMs = embeddedOffset
        )
    }

    private fun parseSrtOrVtt(raw: String, isVtt: Boolean): ParsedLyrics {
        val blocks = raw.split(Regex("\n\\s*\n"))
        val lines = mutableListOf<LrcLine>()

        for (block in blocks) {
            val rows = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (rows.isEmpty()) continue
            val first = rows.first()
            if (isVtt && (first.startsWith("WEBVTT", true) || first.startsWith("NOTE", true) || first.startsWith("STYLE", true))) {
                continue
            }
            val timeIdx = rows.indexOfFirst { it.contains("-->") }
            if (timeIdx == -1) continue
            val timeLine = rows[timeIdx]
            val timeMs = parseCueStartMs(timeLine) ?: continue
            val text = rows.drop(timeIdx + 1)
                .joinToString(" ") { it.replace(htmlTagRegex, "").trim() }
                .trim()
            if (text.isNotEmpty()) {
                lines.add(LrcLine(timeMs = timeMs, text = text))
            }
        }

        val sorted = lines.sortedBy { it.timeMs }
        return if (sorted.isNotEmpty()) {
            ParsedLyrics(
                format = if (isVtt) LyricsFormat.VTT else LyricsFormat.SRT,
                plainText = sorted.joinToString("\n") { it.text },
                syncedLines = sorted,
                embeddedOffsetMs = 0L
            )
        } else {
            ParsedLyrics(LyricsFormat.PLAIN, raw, emptyList(), 0L)
        }
    }

    private fun parseCueStartMs(line: String): Long? {
        val fullMatch = srtTimeRegex.find(line)
        if (fullMatch != null) {
            val h = fullMatch.groupValues[1].toLongOrNull() ?: 0L
            val m = fullMatch.groupValues[2].toLongOrNull() ?: 0L
            val s = fullMatch.groupValues[3].toLongOrNull() ?: 0L
            val ms = parseFractionMs(fullMatch.groupValues[4])
            return (h * 3_600_000L) + (m * 60_000L) + (s * 1_000L) + ms
        }
        val shortMatch = vttShortTimeRegex.find(line)
        if (shortMatch != null) {
            val m = shortMatch.groupValues[1].toLongOrNull() ?: 0L
            val s = shortMatch.groupValues[2].toLongOrNull() ?: 0L
            val ms = parseFractionMs(shortMatch.groupValues[3])
            return (m * 60_000L) + (s * 1_000L) + ms
        }
        return null
    }

    private fun parseFractionMs(raw: String): Long = when (raw.length) {
        0 -> 0L
        1 -> (raw.toLongOrNull() ?: 0L) * 100L
        2 -> (raw.toLongOrNull() ?: 0L) * 10L
        else -> raw.take(3).toLongOrNull() ?: 0L
    }

    fun saveCustomLyrics(
        context: Context,
        trackKey: String,
        rawContent: String,
        sourceLabel: String,
        fileName: String = "",
        syncOffsetMs: Long = 0L
    ): SavedCustomLyrics {
        val parsed = parseAny(rawContent, fileName)
        val record = SavedCustomLyrics(
            trackKey = trackKey,
            rawContent = rawContent.trim(),
            format = parsed.format,
            sourceLabel = sourceLabel,
            syncOffsetMs = syncOffsetMs.coerceIn(-15_000L, 15_000L),
            updatedAtMs = System.currentTimeMillis()
        )
        val json = JSONObject()
            .put("trackKey", record.trackKey)
            .put("rawContent", record.rawContent)
            .put("format", record.format.name)
            .put("sourceLabel", record.sourceLabel)
            .put("syncOffsetMs", record.syncOffsetMs)
            .put("updatedAtMs", record.updatedAtMs)
            .toString()

        val target = File(lyricsDir(context), hashedFileName(trackKey))
        val tmp = File(lyricsDir(context), target.name + ".tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
        saveSyncOffset(context, trackKey, record.syncOffsetMs)
        return record
    }

    fun loadCustomLyrics(context: Context, trackKey: String): SavedCustomLyrics? {
        val file = File(lyricsDir(context), hashedFileName(trackKey))
        if (!file.exists()) return null
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val raw = obj.optString("rawContent", "")
            if (raw.isBlank()) return null
            val fmtName = obj.optString("format", LyricsFormat.PLAIN.name)
            val fmt = LyricsFormat.entries.firstOrNull { it.name == fmtName } ?: LyricsFormat.PLAIN
            SavedCustomLyrics(
                trackKey = obj.optString("trackKey", trackKey),
                rawContent = raw,
                format = fmt,
                sourceLabel = obj.optString("sourceLabel", "Saved Lyrics"),
                syncOffsetMs = obj.optLong("syncOffsetMs", loadSyncOffset(context, trackKey)),
                updatedAtMs = obj.optLong("updatedAtMs", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clearCustomLyrics(context: Context, trackKey: String) {
        try {
            File(lyricsDir(context), hashedFileName(trackKey)).delete()
        } catch (_: Exception) {}
        saveSyncOffset(context, trackKey, 0L)
    }

    fun saveSyncOffset(context: Context, trackKey: String, offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-15_000L, 15_000L)
        context.getSharedPreferences(PREFS_OFFSETS, Context.MODE_PRIVATE)
            .edit()
            .putLong(trackKey, clamped)
            .apply()
        val file = File(lyricsDir(context), hashedFileName(trackKey))
        if (file.exists()) {
            try {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                obj.put("syncOffsetMs", clamped)
                file.writeText(obj.toString(), Charsets.UTF_8)
            } catch (_: Exception) {}
        }
    }

    fun loadSyncOffset(context: Context, trackKey: String): Long {
        return context.getSharedPreferences(PREFS_OFFSETS, Context.MODE_PRIVATE)
            .getLong(trackKey, 0L)
            .coerceIn(-15_000L, 15_000L)
    }

    /**
     * Reads text from a zero-permission Storage Access Framework URI (.lrc, .srt, .vtt, .txt).
     */
    fun readLyricsFromUri(context: Context, uri: Uri): Pair<String, String>? {
        return try {
            var fileName = "lyrics.txt"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) fileName = c.getString(idx) ?: fileName
                }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) break
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return null
            val content = String(bytes, Charsets.UTF_8)
            if (content.isBlank()) null else (fileName to content)
        } catch (_: Exception) {
            null
        }
    }
}
