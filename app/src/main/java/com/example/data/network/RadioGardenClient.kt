package com.example.data.network

import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack

data class RadioPlace(
    val id: String,
    val title: String,
    val country: String,
    val size: Int = 0
)

data class RadioStation(
    val id: String,
    val title: String,
    val subtitle: String,
    val country: String = "",
    val placeId: String = ""
) {
    fun toMusicTrack(): MusicTrack = MusicTrack(
        id = id,
        source = MusicSource.RADIO,
        title = title,
        artist = subtitle.ifBlank { country.ifBlank { "Live Radio" } },
        album = "Disabled",
        artworkUrl = "",
        durationSec = 0L,
        streamUrl = "",
        subtitleText = subtitle.ifBlank { country }
    )
}

/** Disabled legacy provider — YouTube Music is the sole active music provider. */
object RadioGardenClient {
    suspend fun getPlaces(@Suppress("UNUSED_PARAMETER") forceRefresh: Boolean = false): Result<List<RadioPlace>> = Result.success(emptyList())
    suspend fun getStationsForPlace(
        @Suppress("UNUSED_PARAMETER") placeId: String,
        @Suppress("UNUSED_PARAMETER") placeLabel: String = ""
    ): Result<List<RadioStation>> = Result.success(emptyList())
    suspend fun search(@Suppress("UNUSED_PARAMETER") query: String): Result<List<RadioStation>> = Result.success(emptyList())
    suspend fun resolveLiveStreamUrl(@Suppress("UNUSED_PARAMETER") channelId: String): String = ""
}
