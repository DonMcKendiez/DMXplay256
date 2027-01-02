package com.example

import com.example.util.ReleaseReminderManager
import com.example.util.ReleaseStateHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class DmxCriticalFlowsTest {

    private fun isoOffsetFromToday(days: Int): String {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, days)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    @Test
    fun releaseDateTodayOverridesStaleUpcomingStatus() {
        val todayIso = isoOffsetFromToday(0)
        assertFalse(
            ReleaseStateHelper.isFutureRelease(
                releaseDate = todayIso,
                year = null,
                releaseStatus = "Upcoming"
            )
        )
    }

    @Test
    fun pastReleaseDateOverridesStaleComingSoonStatus() {
        val pastIso = isoOffsetFromToday(-10)
        assertFalse(
            ReleaseStateHelper.isFutureRelease(
                releaseDate = pastIso,
                year = "2027",
                releaseStatus = "Coming Soon"
            )
        )
    }

    @Test
    fun futureReleaseDateReturnsTrue() {
        val futureIso = isoOffsetFromToday(30)
        assertTrue(
            ReleaseStateHelper.isFutureRelease(
                releaseDate = futureIso,
                year = null,
                releaseStatus = "Released"
            )
        )
    }

    @Test
    fun pastYearOverridesStaleUpcomingWhenDateMissing() {
        val lastYear = (Calendar.getInstance().get(Calendar.YEAR) - 1).toString()
        assertFalse(
            ReleaseStateHelper.isFutureRelease(
                releaseDate = null,
                year = lastYear,
                releaseStatus = "Upcoming"
            )
        )
    }

    @Test
    fun statusKeywordUsedWhenDateAndYearMissing() {
        assertTrue(
            ReleaseStateHelper.isFutureRelease(
                releaseDate = "",
                year = "",
                releaseStatus = "Coming Soon"
            )
        )
        assertFalse(
            ReleaseStateHelper.isFutureRelease(
                releaseDate = "",
                year = "",
                releaseStatus = "Released"
            )
        )
    }

    @Test
    fun youtubeVideoIdExtractionHandlesAllFormats() {
        assertEquals("dQw4w9WgXcQ", ReleaseStateHelper.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ReleaseStateHelper.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=12"))
        assertEquals("dQw4w9WgXcQ", ReleaseStateHelper.extractYouTubeVideoId("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ReleaseStateHelper.extractYouTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertNull(ReleaseStateHelper.extractYouTubeVideoId("https://dmxplay.site/not-a-video"))
    }

    @Test
    fun privacyEnhancedEmbedUrlUsesExpectedOriginAndNoModestBranding() {
        val embed = ReleaseStateHelper.buildPrivacyEnhancedEmbedUrl("dQw4w9WgXcQ")
        assertTrue(embed.startsWith("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?"))
        assertTrue(embed.contains("enablejsapi=1"))
        assertTrue(embed.contains("origin=https://dmxplay.site"))
        assertFalse(embed.contains("modestbranding"))
    }

    @Test
    fun reminderTriggerSchedulesAtNineAmOnReleaseDay() {
        val futureIso = isoOffsetFromToday(14)
        val trigger = ReleaseReminderManager.computeTriggerMillis(futureIso, null)
        val cal = Calendar.getInstance().apply { timeInMillis = trigger }
        assertEquals(9, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertNotNull(ReleaseStateHelper.parseReleaseDateMillis(futureIso))
        assertTrue(ReleaseStateHelper.formatReleaseDateLabel(futureIso, null).startsWith("Releases "))
    }
}
