package com.example.data.network

import com.example.data.model.MusicHomeSection
import com.example.data.model.MusicPlaylist
import com.example.data.model.MusicTrack

/** Disabled legacy provider — YouTube Music is the sole active music provider. */
object GaanaNetworkClient {
    fun decryptLink(@Suppress("UNUSED_PARAMETER") encryptedData: String): String? = null
    suspend fun getHomeSections(): List<MusicHomeSection> = emptyList()
    suspend fun searchSongs(@Suppress("UNUSED_PARAMETER") query: String, @Suppress("UNUSED_PARAMETER") limit: Int = 20): List<MusicTrack> = emptyList()
    suspend fun getPlaylistDetails(@Suppress("UNUSED_PARAMETER") seokey: String): MusicPlaylist? = null
    suspend fun resolveStreamUrl(@Suppress("UNUSED_PARAMETER") seokey: String): String? = null
}
