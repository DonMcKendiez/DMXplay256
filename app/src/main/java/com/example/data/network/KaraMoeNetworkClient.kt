package com.example.data.network

import com.example.data.model.MusicHomeSection
import com.example.data.model.MusicTrack

/** Disabled legacy provider — YouTube Music is the sole active music provider. */
object KaraMoeNetworkClient {
    suspend fun getHomeSections(): List<MusicHomeSection> = emptyList()
    suspend fun resolveStreamUrl(@Suppress("UNUSED_PARAMETER") kid: String): String? = null
    suspend fun search(
        @Suppress("UNUSED_PARAMETER") query: String,
        @Suppress("UNUSED_PARAMETER") order: String? = null,
        @Suppress("UNUSED_PARAMETER") size: Int = 25,
        @Suppress("UNUSED_PARAMETER") random: Int? = null
    ): List<MusicTrack> = emptyList()
}
