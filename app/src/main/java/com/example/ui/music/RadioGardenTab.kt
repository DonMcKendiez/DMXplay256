package com.example.ui.music

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MusicTrack
import com.example.data.network.RadioGardenClient
import com.example.data.network.RadioPlace
import com.example.data.network.RadioStation
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RadioGardenTab(
    currentTrackId: String?,
    onPlayStation: (MusicTrack, List<MusicTrack>, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("dmxplay_radio_garden", Context.MODE_PRIVATE) }

    var searchQuery by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<RadioPlace>>(emptyList()) }
    var selectedPlace by remember { mutableStateOf<RadioPlace?>(null) }
    var stations by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var isLoadingPlaces by remember { mutableStateOf(true) }
    var isLoadingStations by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var favoriteStations by remember {
        mutableStateOf(loadFavoriteRadioStations(prefs))
    }
    var retryCounter by remember { mutableIntStateOf(0) }

    // Load global places from Radio Garden
    LaunchedEffect(retryCounter) {
        isLoadingPlaces = true
        errorMessage = null
        RadioGardenClient.getPlaces(forceRefresh = retryCounter > 0)
            .onSuccess { list ->
                places = list.take(40)
                if (selectedPlace == null && places.isNotEmpty()) {
                    selectedPlace = places.first()
                }
            }
            .onFailure { err ->
                errorMessage = err.message ?: "Unable to connect to Radio Garden right now."
            }
        isLoadingPlaces = false
    }

    // Load stations when selected city/place changes
    LaunchedEffect(selectedPlace?.id) {
        val place = selectedPlace ?: return@LaunchedEffect
        isLoadingStations = true
        errorMessage = null
        RadioGardenClient.getStationsForPlace(place.id, "${place.title}, ${place.country}")
            .onSuccess { stations = it }
            .onFailure { err -> errorMessage = err.message ?: "Could not load stations for ${place.title}." }
        isLoadingStations = false
    }

    // Debounced live Radio Garden search
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim()
        if (q.length < 2) {
            searchResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(320)
        RadioGardenClient.search(q)
            .onSuccess {
                searchResults = it
                errorMessage = null
            }
            .onFailure { err ->
                errorMessage = err.message ?: "Radio search failed."
            }
        isSearching = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 164.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Banner
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0E2957), Color(0xFF0A1B3B), SapphireElevated)
                            )
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ElectricBlue.copy(alpha = 0.3f),
                        border = BorderStroke(1.5.dp, CyanAccent),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Radio,
                                contentDescription = "Radio Garden",
                                tint = CyanAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Global Live Radio",
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Powered by Radio Garden • Tune into live stations worldwide",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }

        // Search input
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search cities, countries, or stations...", color = TextSecondary, fontSize = 13.5.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = CyanAccent) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ObsidianCard,
                    unfocusedContainerColor = ObsidianCard,
                    focusedBorderColor = CyanAccent,
                    unfocusedBorderColor = BorderGlow.copy(alpha = 0.6f),
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("radio_search_input")
            )
        }

        // Saved Favorite Stations
        if (favoriteStations.isNotEmpty() && searchQuery.isBlank()) {
            item {
                Text(
                    text = "Saved Radio Stations",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            item {
                val favTracks = favoriteStations.map { it.toMusicTrack() }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(favoriteStations, key = { "fav_${it.id}" }) { station ->
                        val isPlaying = currentTrackId == station.id
                        Surface(
                            onClick = {
                                onPlayStation(station.toMusicTrack(), favTracks, "Saved Radio")
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isPlaying) ElectricBlue.copy(alpha = 0.25f) else ObsidianCard,
                            border = BorderStroke(
                                1.dp,
                                if (isPlaying) CyanAccent else BorderGlow.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.width(164.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isPlaying) "PLAYING" else "LIVE",
                                        color = CyanAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.Favorite,
                                        contentDescription = "Favorite",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = station.title,
                                    color = TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = station.subtitle.ifBlank { station.country },
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // City/Place Selector Pills (when not actively searching)
        if (searchQuery.trim().length < 2) {
            if (isLoadingPlaces) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Loading global places...", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            } else if (places.isNotEmpty()) {
                item {
                    Text(
                        text = "Explore Cities",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(places, key = { it.id }) { place ->
                            val selected = selectedPlace?.id == place.id
                            Surface(
                                onClick = { selectedPlace = place },
                                shape = RoundedCornerShape(22.dp),
                                color = if (selected) ElectricBlue else GlassPillSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) CyanAccent else BorderGlow.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Public,
                                        contentDescription = null,
                                        tint = if (selected) Color.White else CyanAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = place.title,
                                        color = if (selected) Color.White else TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Error state with Retry button
        if (!errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AccentAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(errorMessage!!, color = AccentAmber, fontSize = 12.5.sp)
                        OutlinedButton(
                            onClick = {
                                if (searchQuery.trim().length >= 2) {
                                    scope.launch {
                                        isSearching = true
                                        RadioGardenClient.search(searchQuery.trim())
                                            .onSuccess {
                                                searchResults = it
                                                errorMessage = null
                                            }
                                            .onFailure { errorMessage = it.message }
                                        isSearching = false
                                    }
                                } else {
                                    retryCounter++
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", color = CyanAccent)
                        }
                    }
                }
            }
        }

        // Station List Header
        val activeList = if (searchQuery.trim().length >= 2) searchResults else stations
        val loadingList = if (searchQuery.trim().length >= 2) isSearching else isLoadingStations
        item {
            Text(
                text = if (searchQuery.trim().length >= 2) {
                    "Search Results (${activeList.size})"
                } else {
                    selectedPlace?.let { "Live in ${it.title}, ${it.country}" } ?: "Live Stations"
                },
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (loadingList) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = CyanAccent)
                }
            }
        } else if (activeList.isEmpty() && errorMessage.isNullOrBlank()) {
            item {
                Text(
                    text = if (searchQuery.trim().length >= 2) "No matching radio stations found." else "Select a city above to tune into live stations.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            }
        } else {
            val queueTracks = activeList.map { it.toMusicTrack() }
            val sourceLabel = if (searchQuery.trim().length >= 2) "Radio Search" else (selectedPlace?.title ?: "Radio Garden")
            items(activeList, key = { it.id }) { station ->
                val isPlaying = currentTrackId == station.id
                val isFav = favoriteStations.any { it.id == station.id }
                Surface(
                    onClick = { onPlayStation(station.toMusicTrack(), queueTracks, sourceLabel) },
                    shape = RoundedCornerShape(20.dp),
                    color = if (isPlaying) SapphireElevated else ObsidianCard,
                    border = BorderStroke(
                        1.dp,
                        if (isPlaying) CyanAccent.copy(alpha = 0.7f) else BorderGlow.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("radio_station_${station.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isPlaying) Brush.linearGradient(listOf(ElectricBlue, CyanAccent))
                                    else Brush.linearGradient(listOf(SapphireElevated, Color(0xFF0E1D38)))
                                )
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.Radio,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = station.title,
                                    color = TextPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFE53935).copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        color = Color(0xFFFF8A80),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = station.subtitle.ifBlank { station.country.ifBlank { "Live Broadcast" } },
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = if (isFav) {
                                    favoriteStations.filterNot { it.id == station.id }
                                } else {
                                    listOf(station) + favoriteStations
                                }
                                favoriteStations = next
                                saveFavoriteRadioStations(prefs, next)
                            }
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (isFav) "Remove saved station" else "Save station",
                                tint = if (isFav) CyanAccent else TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun loadFavoriteRadioStations(prefs: android.content.SharedPreferences): List<RadioStation> {
    return try {
        val raw = prefs.getString("fav_stations_json", null) ?: return emptyList()
        val arr = org.json.JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    RadioStation(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        subtitle = o.optString("subtitle"),
                        country = o.optString("country"),
                        placeId = o.optString("placeId")
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveFavoriteRadioStations(prefs: android.content.SharedPreferences, stations: List<RadioStation>) {
    val arr = org.json.JSONArray()
    stations.forEach { s ->
        arr.put(
            org.json.JSONObject()
                .put("id", s.id)
                .put("title", s.title)
                .put("subtitle", s.subtitle)
                .put("country", s.country)
                .put("placeId", s.placeId)
        )
    }
    prefs.edit().putString("fav_stations_json", arr.toString()).apply()
}
