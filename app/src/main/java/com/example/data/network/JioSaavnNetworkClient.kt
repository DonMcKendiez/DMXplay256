package com.example.data.network

import com.example.data.model.MusicHomeSection
import com.example.data.model.MusicLyrics
import com.example.data.model.MusicPlaylist
import com.example.data.model.MusicTrack

/** Disabled legacy provider — YouTube Music is the sole active music provider. */
object JioSaavnNetworkClient {
    fun decryptMediaUrl(@Suppress("UNUSED_PARAMETER") encrypted: String): String? = null
    suspend fun getHomeSections(): List<MusicHomeSection> = emptyList()
    suspend fun searchSongs(@Suppress("UNUSED_PARAMETER") query: String, @Suppress("UNUSED_PARAMETER") limit: Int = 25): List<MusicTrack> = emptyList()
    suspend fun searchPlaylists(@Suppress("UNUSED_PARAMETER") query: String, @Suppress("UNUSED_PARAMETER") limit: Int = 15): List<MusicPlaylist> = emptyList()
    suspend fun getPlaylistDetails(@Suppress("UNUSED_PARAMETER") playlistId: String): MusicPlaylist? = null
    suspend fun resolveStreamUrl(@Suppress("UNUSED_PARAMETER") songId: String): String? = null
    suspend fun getUpNext(@Suppress("UNUSED_PARAMETER") songId: String): List<MusicTrack> = emptyList()
    suspend fun getLyrics(@Suppress("UNUSED_PARAMETER") songId: String): MusicLyrics? = null
}
