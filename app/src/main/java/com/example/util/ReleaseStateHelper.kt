package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Unified release-date & trailer classifier shared across cards, DetailScreen,
 * and PlayerScreen. Actual releaseDate always takes priority over stale status
 * strings so movies switch from Trailer to full Movie stream immediately on release.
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
        return "https://www.youtube-nocookie.com/embed/$videoId?autoplay=1&playsinline=1&rel=0&enablejsapi=1&origin=https://dmxplay.site&fs=1"
    }

    fun parseReleaseDateMillis(releaseDate: String?): Long? {
        val rawDate = releaseDate.orEmpty().trim()
        if (rawDate.length >= 10 && Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(rawDate)) {
            return runCatching {
                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                fmt.parse(rawDate.substring(0, 10))?.time
            }.getOrNull()
        }
        return null
    }

    fun isFutureRelease(
        releaseDate: String? = null,
        year: String? = null,
        releaseStatus: String? = null
    ): Boolean {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentYear = today.get(Calendar.YEAR)

        // 1. Concrete release date ALWAYS wins over stale "Upcoming"/"Coming Soon" flags.
        val parsedMillis = parseReleaseDateMillis(releaseDate)
        if (parsedMillis != null) {
            return parsedMillis > today.timeInMillis
        }

        // 2. Fallback to year check if no exact date is present.
        val rawYear = (year.orEmpty().trim().take(4)).toIntOrNull()
            ?: (releaseDate.orEmpty().trim().take(4)).toIntOrNull()
        if (rawYear != null) {
            if (rawYear > currentYear) return true
            if (rawYear < currentYear) return false
        }

        // 3. Only rely on status keywords when no exact date/year already proves release.
        val statusLower = releaseStatus.orEmpty().trim().lowercase(Locale.US)
        if (statusLower.isNotEmpty() && UPCOMING_KEYWORDS.any { statusLower.contains(it) }) {
            return true
        }

        return false
    }

    fun formatReleaseDateLabel(releaseDate: String?, year: String?): String {
        val parsedMillis = parseReleaseDateMillis(releaseDate)
        if (parsedMillis != null) {
            val outFmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
            return "Releases ${outFmt.format(Date(parsedMillis))}"
        }
        val yr = year.orEmpty().trim()
        return if (yr.isNotEmpty() && yr != "null") "Coming $yr" else "Coming Soon"
    }
}
