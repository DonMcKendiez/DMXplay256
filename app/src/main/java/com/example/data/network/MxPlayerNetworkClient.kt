package com.example.data.network

import android.content.Context
import com.example.data.model.CategorySection
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.PlayInfo
import com.example.data.model.ResourceDetector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Disabled legacy provider — only MovieBox and Castle are active video providers. */
object MxPlayerNetworkClient {
    private val _episodeUpdates = MutableSharedFlow<Triple<String, Int, List<Episode>>>(extraBufferCapacity = 1)
    val episodeUpdates: SharedFlow<Triple<String, Int, List<Episode>>> = _episodeUpdates.asSharedFlow()

    private val _ratingUpdates = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 1)
    val ratingUpdates: SharedFlow<Pair<String, String>> = _ratingUpdates.asSharedFlow()

    fun init(@Suppress("UNUSED_PARAMETER") context: Context) {}
    fun getAudioDetectors(@Suppress("UNUSED_PARAMETER") subjectId: String): List<ResourceDetector> = emptyList()
    fun parseRawId(subjectId: String): String = subjectId.removePrefix("mx_").removePrefix("mxplayer_")
    suspend fun getHomeSections(): List<CategorySection> = emptyList()
    suspend fun search(@Suppress("UNUSED_PARAMETER") query: String): List<MovieSubject> = emptyList()
    suspend fun getRecommendations(@Suppress("UNUSED_PARAMETER") subjectId: String): List<MovieSubject> = emptyList()
    suspend fun getDetail(@Suppress("UNUSED_PARAMETER") subjectId: String): MovieSubject? = null
    suspend fun getEpisodes(@Suppress("UNUSED_PARAMETER") subjectId: String, @Suppress("UNUSED_PARAMETER") season: Int): List<Episode> = emptyList()
    suspend fun getPlayInfo(
        @Suppress("UNUSED_PARAMETER") subjectId: String,
        @Suppress("UNUSED_PARAMETER") episode: Int,
        @Suppress("UNUSED_PARAMETER") season: Int
    ): PlayInfo = PlayInfo()
}
