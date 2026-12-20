package com.example.data.repository

import android.content.Context
import com.example.data.model.MovieSubject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TrackedProgramme(
    val id: String = UUID.randomUUID().toString(),
    val targetType: String, // "MOVIE", "SERIES", "EPISODE", "LIVE_PROGRAMME"
    val targetId: String,
    val title: String,
    val subtitle: String = "",
    val channelName: String = "",
    val posterUrl: String = "",
    val airTimeMs: Long = 0L,
    val lastKnownEpisodes: Int = 0,
    val isTvShow: Boolean = false,
    val notified: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class CustomMediaPlaylist(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val items: List<MovieSubject> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

object ProgrammeTrackerStore {
    private const val PREFS = "dmxplay_tracker_playlists_prefs"
    private const val KEY_TRACKED = "tracked_programmes_json"
    private const val KEY_PLAYLISTS = "custom_playlists_json"

    private val _trackedFlow = MutableStateFlow<List<TrackedProgramme>>(emptyList())
    val trackedFlow: StateFlow<List<TrackedProgramme>> = _trackedFlow.asStateFlow()

    private val _playlistsFlow = MutableStateFlow<List<CustomMediaPlaylist>>(emptyList())
    val playlistsFlow: StateFlow<List<CustomMediaPlaylist>> = _playlistsFlow.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _trackedFlow.value = parseTracked(p.getString(KEY_TRACKED, null))
        _playlistsFlow.value = parsePlaylists(p.getString(KEY_PLAYLISTS, null))
    }

    fun isTracked(targetId: String): Boolean =
        _trackedFlow.value.any { it.targetId == targetId }

    fun toggleTrackTitle(
        context: Context,
        subject: MovieSubject,
        knownEpisodeCount: Int = 0
    ): Boolean {
        ensureLoaded(context)
        val existing = _trackedFlow.value.firstOrNull { it.targetId == subject.id }
        val updated = if (existing != null) {
            _trackedFlow.value.filterNot { it.targetId == subject.id }
        } else {
            listOf(
                TrackedProgramme(
                    targetType = if (subject.isTvShow) "SERIES" else "MOVIE",
                    targetId = subject.id,
                    title = subject.name,
                    subtitle = if (subject.isTvShow) "Tracking new episodes & parts" else "Tracking release updates",
                    posterUrl = subject.poster,
                    lastKnownEpisodes = knownEpisodeCount,
                    isTvShow = subject.isTvShow
                )
            ) + _trackedFlow.value
        }
        saveTracked(context, updated)
        return existing == null
    }

    fun toggleTrackLiveProgramme(
        context: Context,
        programmeId: String,
        title: String,
        channelName: String,
        logoUrl: String,
        airTimeMs: Long
    ): Boolean {
        ensureLoaded(context)
        val existing = _trackedFlow.value.firstOrNull { it.targetId == programmeId }
        val updated = if (existing != null) {
            _trackedFlow.value.filterNot { it.targetId == programmeId }
        } else {
            listOf(
                TrackedProgramme(
                    targetType = "LIVE_PROGRAMME",
                    targetId = programmeId,
                    title = title,
                    subtitle = "Scheduled on $channelName",
                    channelName = channelName,
                    posterUrl = logoUrl,
                    airTimeMs = airTimeMs,
                    isTvShow = false
                )
            ) + _trackedFlow.value
        }
        saveTracked(context, updated)
        return existing == null
    }

    fun markNotified(context: Context, targetId: String, updatedEpisodeCount: Int? = null) {
        ensureLoaded(context)
        val updated = _trackedFlow.value.map { item ->
            if (item.targetId == targetId) {
                item.copy(
                    notified = true,
                    lastKnownEpisodes = updatedEpisodeCount ?: item.lastKnownEpisodes
                )
            } else item
        }
        saveTracked(context, updated)
    }

    fun removeTracked(context: Context, id: String) {
        ensureLoaded(context)
        saveTracked(context, _trackedFlow.value.filterNot { it.id == id || it.targetId == id })
    }

    fun createPlaylist(
        context: Context,
        name: String,
        initialItem: MovieSubject? = null,
        description: String = ""
    ): CustomMediaPlaylist {
        ensureLoaded(context)
        val trimmed = name.trim().ifBlank { "My Playlist" }
        val playlist = CustomMediaPlaylist(
            name = trimmed,
            description = description,
            items = if (initialItem != null) listOf(initialItem) else emptyList()
        )
        savePlaylists(context, listOf(playlist) + _playlistsFlow.value)
        return playlist
    }

    fun toggleItemInPlaylist(context: Context, playlistId: String, subject: MovieSubject): Boolean {
        ensureLoaded(context)
        var added = false
        val updated = _playlistsFlow.value.map { pl ->
            if (pl.id != playlistId) pl
            else if (pl.items.any { it.id == subject.id }) {
                pl.copy(items = pl.items.filterNot { it.id == subject.id })
            } else {
                added = true
                pl.copy(items = listOf(subject) + pl.items)
            }
        }
        savePlaylists(context, updated)
        return added
    }

    fun deletePlaylist(context: Context, playlistId: String) {
        ensureLoaded(context)
        savePlaylists(context, _playlistsFlow.value.filterNot { it.id == playlistId })
    }

    private fun saveTracked(context: Context, list: List<TrackedProgramme>) {
        _trackedFlow.value = list
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("targetType", t.targetType)
                    put("targetId", t.targetId)
                    put("title", t.title)
                    put("subtitle", t.subtitle)
                    put("channelName", t.channelName)
                    put("posterUrl", t.posterUrl)
                    put("airTimeMs", t.airTimeMs)
                    put("lastKnownEpisodes", t.lastKnownEpisodes)
                    put("isTvShow", t.isTvShow)
                    put("notified", t.notified)
                    put("createdAtMs", t.createdAtMs)
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TRACKED, arr.toString()).apply()
    }

    private fun savePlaylists(context: Context, list: List<CustomMediaPlaylist>) {
        _playlistsFlow.value = list
        val arr = JSONArray()
        list.forEach { pl ->
            val itemsArr = JSONArray()
            pl.items.forEach { m ->
                itemsArr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("name", m.name)
                        put("poster", m.poster)
                        put("year", m.year ?: "")
                        put("rating", m.rating ?: "")
                        put("isTvShow", m.isTvShow)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    put("description", pl.description)
                    put("createdAtMs", pl.createdAtMs)
                    put("items", itemsArr)
                }
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    private fun parseTracked(raw: String?): List<TrackedProgramme> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                TrackedProgramme(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    targetType = o.optString("targetType", "MOVIE"),
                    targetId = o.optString("targetId", ""),
                    title = o.optString("title", ""),
                    subtitle = o.optString("subtitle", ""),
                    channelName = o.optString("channelName", ""),
                    posterUrl = o.optString("posterUrl", ""),
                    airTimeMs = o.optLong("airTimeMs", 0L),
                    lastKnownEpisodes = o.optInt("lastKnownEpisodes", 0),
                    isTvShow = o.optBoolean("isTvShow", false),
                    notified = o.optBoolean("notified", false),
                    createdAtMs = o.optLong("createdAtMs", 0L)
                )
            }.filter { it.targetId.isNotBlank() && it.title.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parsePlaylists(raw: String?): List<CustomMediaPlaylist> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                val itemsArr = o.optJSONArray("items") ?: JSONArray()
                val items = List(itemsArr.length()) { j ->
                    val m = itemsArr.getJSONObject(j)
                    MovieSubject(
                        id = m.optString("id"),
                        name = m.optString("name"),
                        poster = m.optString("poster"),
                        year = m.optString("year").ifBlank { null },
                        rating = m.optString("rating").ifBlank { null },
                        isTvShow = m.optBoolean("isTvShow", false)
                    )
                }.filter { it.id.isNotBlank() && it.name.isNotBlank() }
                CustomMediaPlaylist(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", "Playlist"),
                    description = o.optString("description", ""),
                    items = items,
                    createdAtMs = o.optLong("createdAtMs", 0L)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
