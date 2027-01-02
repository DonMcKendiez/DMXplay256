package com.example.util

import com.example.data.model.MovieSubject
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MusicCardPayload(
    val track: MusicTrack,
    val youtubeItem: YouTubeSearchResult? = null,
    val playlistLabel: String = "Video Pool",
    val relatedTracks: List<MusicTrack> = emptyList(),
    val relatedYouTubeItems: List<YouTubeSearchResult> = emptyList()
)

data class ShortsLaunchPayload(
    val items: List<YouTubeSearchResult>,
    val initialIndex: Int = 0,
    val initialCategory: String = "For You"
)

data class YtDownloadPickerPayload(
    val videoId: String,
    val title: String,
    val subtitle: String,
    val sourceUrl: String,
    val thumbnailUrl: String
)

/**
 * Centralized source-sensitivity router and lightweight UI bus:
 * - Ensures every YouTube / Music / Nollywood / Trailer / Short item is strictly
 *   identified and routed ONLY to the YouTube downloader & format picker.
 * - Lets any screen (Home, Search, Video Pool, Shorts, Movie Card) seamlessly open
 *   the Music Card, full-screen Shorts player, or YouTube-only download picker.
 */
object MediaSourceRouter {

    fun isYouTubeSource(
        id: String = "",
        url: String = "",
        source: MusicSource? = null,
        groupId: String = ""
    ): Boolean {
        if (source == MusicSource.YTMUSIC) return true
        val lowerUrl = url.lowercase()
        if (lowerUrl.contains("youtube.com") || lowerUrl.contains("youtu.be") ||
            lowerUrl.contains("music.youtube.com") || lowerUrl.contains("ytimg.com")
        ) {
            return true
        }
        val cleanId = id.trim()
        if (cleanId.startsWith("yt_", ignoreCase = true) ||
            cleanId.startsWith("yt_trailer_", ignoreCase = true) ||
            groupId.startsWith("nolly_", ignoreCase = true)
        ) {
            return true
        }
        if (cleanId.matches(Regex("^[A-Za-z0-9_-]{11}$"))) return true
        return YouTubeMediaExtractor.extractVideoId(url) != null
    }

    fun extractYouTubeVideoId(id: String = "", url: String = ""): String? {
        val stripped = id.removePrefix("yt_trailer_").removePrefix("yt_").trim()
        if (stripped.matches(Regex("^[A-Za-z0-9_-]{11}$"))) return stripped
        return YouTubeMediaExtractor.extractVideoId(url)
            ?: YouTubeMediaExtractor.extractVideoId(id)
    }

    fun isMusicMixOrVideo(title: String, channel: String = ""): Boolean {
        val t = "$title $channel".lowercase()
        val keywords = listOf(
            "official video", "official music video", "music video", "official audio",
            "lyric video", "lyrics", "mixtape", "nonstop", "non stop", "non-stop",
            "dj mix", "afrobeats mix", "amapiano mix", "hiphop mix", "playlist",
            "feat.", "ft.", "vevo", "remix", "acoustic", "live session", "mashup"
        )
        return keywords.any { t.contains(it) }
    }

    fun toMusicTrack(item: YouTubeSearchResult): MusicTrack {
        return MusicTrack(
            id = item.videoId,
            source = MusicSource.YTMUSIC,
            title = item.title,
            artist = item.channel.ifBlank { "Video Pool" },
            album = if (item.title.contains("mix", true) || item.title.contains("nonstop", true) || item.title.contains("non stop", true)) {
                "Mixtape • Non-Stop"
            } else {
                "YouTube"
            },
            artworkUrl = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(item.videoId) },
            durationSec = parseDurationToSeconds(item.durationText),
            streamUrl = null,
            subtitleText = listOf(item.durationText, item.viewCountText).filter { it.isNotBlank() }.joinToString(" • ")
        )
    }

    fun toMovieSubject(item: YouTubeSearchResult, isUpcoming: Boolean = false): MovieSubject {
        return MovieSubject(
            id = "yt_${item.videoId}",
            name = item.title,
            poster = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(item.videoId) },
            backdrop = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(item.videoId) },
            description = listOf(item.channel, item.durationText, item.viewCountText)
                .filter { it.isNotBlank() }
                .joinToString(" • "),
            isTvShow = false,
            trailerUrl = item.url.ifBlank { "https://www.youtube.com/watch?v=${item.videoId}" },
            releaseStatus = if (isUpcoming) "upcoming" else "released"
        )
    }

    fun parseDurationToSeconds(text: String): Long {
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
    }

    // --- Global Navigation Overlay StateFlows ---
    private val _activeMusicCard = MutableStateFlow<MusicCardPayload?>(null)
    val activeMusicCard: StateFlow<MusicCardPayload?> = _activeMusicCard.asStateFlow()

    private val _activeShorts = MutableStateFlow<ShortsLaunchPayload?>(null)
    val activeShorts: StateFlow<ShortsLaunchPayload?> = _activeShorts.asStateFlow()

    private val _activeDownloadPicker = MutableStateFlow<YtDownloadPickerPayload?>(null)
    val activeDownloadPicker: StateFlow<YtDownloadPickerPayload?> = _activeDownloadPicker.asStateFlow()

    fun openMusicCard(
        track: MusicTrack,
        playlistLabel: String = "Video Pool",
        relatedTracks: List<MusicTrack> = emptyList(),
        youtubeItem: YouTubeSearchResult? = null,
        relatedYouTubeItems: List<YouTubeSearchResult> = emptyList()
    ) {
        _activeMusicCard.value = MusicCardPayload(
            track = track,
            youtubeItem = youtubeItem,
            playlistLabel = playlistLabel,
            relatedTracks = relatedTracks,
            relatedYouTubeItems = relatedYouTubeItems
        )
    }

    fun openMusicCard(
        item: YouTubeSearchResult,
        playlistLabel: String = "Video Pool",
        relatedItems: List<YouTubeSearchResult> = emptyList()
    ) {
        openMusicCard(
            track = toMusicTrack(item),
            playlistLabel = playlistLabel,
            relatedTracks = relatedItems.map(::toMusicTrack),
            youtubeItem = item,
            relatedYouTubeItems = relatedItems
        )
    }

    fun closeMusicCard() {
        _activeMusicCard.value = null
    }

    fun openShorts(
        items: List<YouTubeSearchResult>,
        initialIndex: Int = 0,
        initialCategory: String = "For You"
    ) {
        _activeShorts.value = ShortsLaunchPayload(
            items = items,
            initialIndex = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
            initialCategory = initialCategory
        )
    }

    fun closeShorts() {
        _activeShorts.value = null
    }

    /**
     * Opens the YouTube-exclusive format picker/downloader for any YouTube-sourced media.
     * Returns true if routed to YouTube downloader, false if the item is NOT a YouTube source.
     */
    fun requestYouTubeDownload(
        id: String = "",
        title: String,
        subtitle: String = "YouTube",
        url: String = "",
        thumbnailUrl: String = "",
        source: MusicSource? = null
    ): Boolean {
        if (!isYouTubeSource(id = id, url = url, source = source)) return false
        val vid = extractYouTubeVideoId(id = id, url = url) ?: return false
        val cleanUrl = if (url.startsWith("http", true)) url else "https://www.youtube.com/watch?v=$vid"
        val cleanThumb = thumbnailUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(vid) }
        _activeDownloadPicker.value = YtDownloadPickerPayload(
            videoId = vid,
            title = title,
            subtitle = subtitle.ifBlank { "YouTube" },
            sourceUrl = cleanUrl,
            thumbnailUrl = cleanThumb
        )
        return true
    }

    fun requestYouTubeDownload(item: YouTubeSearchResult) {
        requestYouTubeDownload(
            id = item.videoId,
            title = item.title,
            subtitle = item.channel,
            url = item.url,
            thumbnailUrl = item.thumbnailUrl,
            source = MusicSource.YTMUSIC
        )
    }

    fun closeDownloadPicker() {
        _activeDownloadPicker.value = null
    }
}
