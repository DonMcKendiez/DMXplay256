package com.example.data.network

import android.content.Context
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.PlayInfo

/** Disabled legacy provider — only MovieBox and Castle are active video providers. */
object PikaShowNetworkClient {
    fun init(@Suppress("UNUSED_PARAMETER") context: Context) {}
    suspend fun getSeriesCatalog(@Suppress("UNUSED_PARAMETER") forceRefresh: Boolean = false): List<MovieSubject> = emptyList()
    suspend fun getBollywoodCatalog(@Suppress("UNUSED_PARAMETER") forceRefresh: Boolean = false): List<MovieSubject> = emptyList()
    suspend fun getHollywoodCatalog(@Suppress("UNUSED_PARAMETER") forceRefresh: Boolean = false): List<MovieSubject> = emptyList()
    fun prefetchSearchCatalogsInBackground() {}
    suspend fun search(@Suppress("UNUSED_PARAMETER") query: String, @Suppress("UNUSED_PARAMETER") isTvShow: Boolean? = null): List<MovieSubject> = emptyList()
    suspend fun searchSeries(@Suppress("UNUSED_PARAMETER") query: String): List<MovieSubject> = emptyList()
    suspend fun getDetail(@Suppress("UNUSED_PARAMETER") subjectId: String): MovieSubject? = null
    suspend fun getEpisodes(@Suppress("UNUSED_PARAMETER") subjectId: String, @Suppress("UNUSED_PARAMETER") season: Int): List<Episode> = emptyList()
    suspend fun getPlayInfo(
        @Suppress("UNUSED_PARAMETER") subjectId: String,
        @Suppress("UNUSED_PARAMETER") season: Int,
        @Suppress("UNUSED_PARAMETER") episode: Int,
        @Suppress("UNUSED_PARAMETER") resourceId: String? = null
    ): PlayInfo = PlayInfo()
}
