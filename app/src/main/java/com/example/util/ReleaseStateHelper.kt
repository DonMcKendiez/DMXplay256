package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Unified release-date & trailer classifier shared across cards, DetailScreen,
 * and PlayerScreen so upcoming scheduled releases cleanly swap Stream/Download
 * for in-player Watch Trailer mode (supporting both direct MP4/HLS and YouTube).
 */
object ReleaseStateHelper {

    private val UPCOMING_KEYWORDS = listOf(
        "upcoming",
        "not yet aired",
        "not_yet_aired",
        "not yet released",
        "not_yet_released",
        "coming soon",
        "scheduled",
        "unreleased",
        "announced",
        "pre-release",
        "tba",
        "in production",
        "post-production"
    )

    private val YOUTUBE_PATTERNS = listOf(
        Regex("""(?:youtube\.com/watch\?.*?v=|youtu\.be/|youtube\.com/embed/|youtube-nocookie\.com/embed/|youtube\.com/shorts/)([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE)
    )

    fun extractYouTubeVideoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        for (pattern in YOUTUBE_PATTERNS) {
            val match = pattern.find(trimmed)
            if (match != null && match.groupValues.size > 1) {
                return match.groupValues[1]
            }
        }
        return null
    }

    fun buildPrivacyEnhancedEmbedUrl(videoId: String): String {
        return "https://www.youtube-nocookie.com/embed/$videoId?autoplay=1&playsinline=1&rel=0&modestbranding=1&fs=1"
    }

    fun isFutureRelease(
        releaseDate: String? = null,
        year: String? = null,
        releaseStatus: String? = null
    ): Boolean {
        val statusLower = releaseStatus.orEmpty().trim().lowercase(Locale.US)
        if (statusLower.isNotEmpty() && UPCOMING_KEYWORDS.any { statusLower.contains(it) }) {
            return true
        }

        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentYear = today.get(Calendar.YEAR)

        val rawDate = releaseDate.orEmpty().trim()
        if (rawDate.length >= 10 && Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(rawDate)) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                fmt.parse(rawDate.substring(0, 10))
            }.getOrNull()
            if (parsed != null && parsed.time > today.timeInMillis) {
                return true
            }
        }

        val rawYear = (year.orEmpty().trim().take(4)).toIntOrNull()
            ?: (rawDate.take(4)).toIntOrNull()
        if (rawYear != null && rawYear > currentYear) {
            return true
        }

        return false
    }

    fun formatReleaseDateLabel(releaseDate: String?, year: String?): String {
        val rawDate = releaseDate.orEmpty().trim()
        if (rawDate.length >= 10 && Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(rawDate)) {
            val formatted = runCatching {
                val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                val outFmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
                val parsed = inFmt.parse(rawDate.substring(0, 10))
                if (parsed != null) "Releases ${outFmt.format(parsed)}" else null
            }.getOrNull()
            if (!formatted.isNullOrBlank()) return formatted
        }
        val yr = year.orEmpty().trim()
        return if (yr.isNotEmpty() && yr != "null") "Coming $yr" else "Coming Soon"
    }
}
