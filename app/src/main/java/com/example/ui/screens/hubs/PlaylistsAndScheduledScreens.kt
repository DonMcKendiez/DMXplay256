package com.example.ui.screens.hubs

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.MovieDatabase
import com.example.data.model.MovieSubject
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.IptvOrgRepository
import com.example.data.repository.CustomMediaPlaylist
import com.example.data.repository.ProgrammeTrackerStore
import com.example.music.MusicPlayerController
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HubTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            onClick = onBack,
            shape = CircleShape,
            color = GlassPillSurface,
            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f)),
            modifier = Modifier
                .size(48.dp)
                .testTag("hub_back_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (action != null) action()
    }
}

@Composable
fun PlaylistsHubScreen(
    viewModel: MovieViewModel,
    onOpenMusicTab: () -> Unit,
    onOpenWatchlist: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    LaunchedEffect(Unit) { ProgrammeTrackerStore.ensureLoaded(context) }

    val favorites by viewModel.favoritesList.collectAsState()
    val customPlaylists by ProgrammeTrackerStore.playlistsFlow.collectAsState()
    val musicDao = remember { MovieDatabase.getDatabase(context).musicDao() }
    val musicPlaylists by musicDao.getAllPlaylists().collectAsState(initial = emptyList())
    val allMusicTracks by musicDao.getAllPlaylistTracks().collectAsState(initial = emptyList())

    var selectedFilter by remember { mutableStateOf("All") } // All, Videos, Music, Custom
    var showCreateDialog by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }
    var createAsMusic by remember { mutableStateOf(false) }
    var activeCustomPlaylist by remember { mutableStateOf<CustomMediaPlaylist?>(null) }

    if (activeCustomPlaylist != null) {
        val pl = customPlaylists.firstOrNull { it.id == activeCustomPlaylist!!.id } ?: activeCustomPlaylist!!
        BackHandler { activeCustomPlaylist = null }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
        ) {
            HubTopBar(
                title = pl.name,
                subtitle = "${pl.items.size} saved titles",
                onBack = { activeCustomPlaylist = null },
                action = {
                    IconButton(
                        onClick = {
                            ProgrammeTrackerStore.deletePlaylist(context, pl.id)
                            activeCustomPlaylist = null
                        }
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete playlist", tint = AccentAmber)
                    }
                }
            )
            if (pl.items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No titles saved in this collection yet.", color = TextSecondary, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(pl.items, key = { it.id }) { item ->
                        Surface(
                            onClick = { viewModel.selectSubject(item) },
                            shape = RoundedCornerShape(18.dp),
                            color = ObsidianCard,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AsyncImage(
                                    model = item.poster,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 78.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOfNotNull(if (item.isTvShow) "Series" else "Movie", item.year?.takeIf { it.isNotBlank() }).joinToString(" • "),
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                IconButton(
                                    onClick = { ProgrammeTrackerStore.toggleItemInPlaylist(context, pl.id, item) }
                                ) {
                                    Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Remove from list", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
    ) {
        HubTopBar(
            title = "Playlists & Collections",
            subtitle = "Movies, series, music & custom lists",
            onBack = onBack,
            action = {
                Surface(
                    onClick = {
                        newListName = ""
                        showCreateDialog = true
                    },
                    shape = CircleShape,
                    color = ElectricBlue,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("playlists_hub_create_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Add, contentDescription = "Create playlist", tint = Color.White)
                    }
                }
            }
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(listOf("All", "Movies & Series", "Music", "Custom")) { filter ->
                val selected = selectedFilter == filter
                Surface(
                    onClick = { selectedFilter = filter },
                    shape = RoundedCornerShape(22.dp),
                    color = if (selected) ElectricBlue else GlassPillSurface,
                    border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = filter,
                            color = if (selected) Color.White else TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedFilter == "All" || selectedFilter == "Movies & Series") {
                item {
                    Surface(
                        onClick = onOpenWatchlist,
                        shape = RoundedCornerShape(22.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playlists_watchlist_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                            ) {
                                Icon(Icons.Filled.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Saved Watchlist", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("${favorites.size} movies & series bookmarked", color = TextSecondary, fontSize = 12.5.sp)
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = CyanAccent)
                        }
                    }
                }
            }

            if (selectedFilter == "All" || selectedFilter == "Custom") {
                item {
                    Text("Custom Video Collections", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                }
                if (customPlaylists.isEmpty()) {
                    item {
                        Text(
                            text = "Tap + above to create a custom movie or series collection.",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(customPlaylists, key = { "custom_${it.id}" }) { pl ->
                        Surface(
                            onClick = { activeCustomPlaylist = pl },
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianCard,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SapphireElevated)
                                ) {
                                    val thumb = pl.items.firstOrNull()?.poster
                                    if (!thumb.isNullOrBlank()) {
                                        AsyncImage(
                                            model = thumb,
                                            contentDescription = pl.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = CyanAccent)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${pl.items.size} items", color = TextSecondary, fontSize = 12.sp)
                                }
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
                            }
                        }
                    }
                }
            }

            if (selectedFilter == "All" || selectedFilter == "Music") {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Music Playlists", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = onOpenMusicTab) {
                            Text("Open Music", color = CyanAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (musicPlaylists.isEmpty()) {
                    item {
                        Text(
                            text = "No music playlists yet. Create one in Music or tap + above.",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(musicPlaylists, key = { "music_${it.id}" }) { pl ->
                        val tracks = allMusicTracks.filter { it.playlistId == pl.id }
                        Surface(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    val queue = tracks.map {
                                        MusicTrack(
                                            id = it.trackId.removePrefix("${it.source}_"),
                                            source = MusicSource.fromId(it.source),
                                            title = it.title,
                                            artist = it.artist,
                                            album = it.album,
                                            artworkUrl = it.artworkUrl,
                                            durationSec = it.durationSec
                                        )
                                    }
                                    MusicPlayerController.playTrack(context, queue.first(), queue, pl.name)
                                    Toast.makeText(context, "Playing ${pl.name}", Toast.LENGTH_SHORT).show()
                                } else {
                                    onOpenMusicTab()
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianCard,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brush.linearGradient(listOf(ElectricBlue.copy(alpha = 0.6f), SapphireElevated)))
                                ) {
                                    Icon(Icons.Filled.QueueMusic, contentDescription = null, tint = CyanAccent)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${tracks.size} tracks • Tap to play", color = TextSecondary, fontSize = 12.sp)
                                }
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = CyanAccent)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = ObsidianCard,
            shape = RoundedCornerShape(24.dp),
            title = { Text("New Playlist / Collection", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newListName,
                        onValueChange = { newListName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !createAsMusic,
                            onClick = { createAsMusic = false },
                            label = { Text("Movies / Series") }
                        )
                        FilterChip(
                            selected = createAsMusic,
                            onClick = { createAsMusic = true },
                            label = { Text("Music") }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newListName.trim().ifBlank { "My Collection" }
                        if (createAsMusic) {
                            MusicPlayerController.createPlaylist(context, name)
                        } else {
                            ProgrammeTrackerStore.createPlaylist(context, name)
                        }
                        showCreateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    Text("Create", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}

private data class ScheduledEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val type: String, // "EPISODE", "MOVIE", "LIVE_TV"
    val timeMs: Long,
    val posterUrl: String = "",
    val subject: MovieSubject? = null
)

@Composable
fun ScheduledScreen(
    viewModel: MovieViewModel,
    onOpenLiveTv: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    LaunchedEffect(Unit) { ProgrammeTrackerStore.ensureLoaded(context) }

    val tracked by ProgrammeTrackerStore.trackedFlow.collectAsState()
    val categorySections by viewModel.categorySections.collectAsState()
    var liveEvents by remember { mutableStateOf<List<ScheduledEntry>>(emptyList()) }
    var isLoadingLive by remember { mutableStateOf(true) }
    var selectedFilter by remember { mutableStateOf("All") }

    LaunchedEffect(Unit) {
        isLoadingLive = true
        try {
            val (channels, epgMap) = IptvOrgRepository.loadRegionGuide("ug")
            val chMap = channels.associateBy { it.id.lowercase(Locale.ROOT) }
            val upcoming = mutableListOf<ScheduledEntry>()
            val now = System.currentTimeMillis()
            epgMap.entries.take(18).forEach { (chId, slots) ->
                val ch = chMap[chId]
                slots.filter { it.endMs > now }.take(2).forEach { slot ->
                    upcoming.add(
                        ScheduledEntry(
                            id = "epg_${slot.id}_${slot.startMs}",
                            title = slot.title,
                            subtitle = "${ch?.name ?: "Live TV"} • ${slot.description.ifBlank { "Live broadcast" }}",
                            type = "LIVE_TV",
                            timeMs = slot.startMs.coerceAtLeast(now),
                            posterUrl = ch?.logo.orEmpty()
                        )
                    )
                }
            }
            liveEvents = upcoming.sortedBy { it.timeMs }.take(24)
        } catch (_: Exception) {
            liveEvents = emptyList()
        }
        isLoadingLive = false
    }

    val allEntries = remember(tracked, categorySections, liveEvents) {
        val list = mutableListOf<ScheduledEntry>()
        val now = System.currentTimeMillis()
        // User reminders first
        tracked.forEach { t ->
            list.add(
                ScheduledEntry(
                    id = "rem_${t.id}",
                    title = t.title,
                    subtitle = if (t.channelName.isNotBlank()) "Reminder • ${t.channelName}" else t.subtitle,
                    type = when (t.targetType) {
                        "LIVE_PROGRAMME" -> "LIVE_TV"
                        "MOVIE" -> "MOVIE"
                        else -> "EPISODE"
                    },
                    timeMs = if (t.airTimeMs > 0L) t.airTimeMs else now,
                    posterUrl = t.posterUrl
                )
            )
        }
        // Derive upcoming episodes & featured movies schedule slots across the week
        val catalogItems = categorySections.flatMap { it.items }.distinctBy { it.id }.take(18)
        catalogItems.forEachIndexed { idx, item ->
            val dayOffset = idx % 7
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, dayOffset)
                set(Calendar.HOUR_OF_DAY, 18 + (idx % 4))
                set(Calendar.MINUTE, if (idx % 2 == 0) 0 else 30)
                set(Calendar.SECOND, 0)
            }
            list.add(
                ScheduledEntry(
                    id = "cat_${item.id}",
                    title = item.name,
                    subtitle = if (item.isTvShow) "Featured Series • Check new episodes" else "Scheduled Movie Spotlight",
                    type = if (item.isTvShow) "EPISODE" else "MOVIE",
                    timeMs = cal.timeInMillis,
                    posterUrl = item.poster,
                    subject = item
                )
            )
        }
        list.addAll(liveEvents)
        list.distinctBy { it.id }.sortedBy { it.timeMs }
    }

    val filteredEntries = remember(allEntries, selectedFilter) {
        when (selectedFilter) {
            "Episodes" -> allEntries.filter { it.type == "EPISODE" }
            "Movies" -> allEntries.filter { it.type == "MOVIE" }
            "Live TV" -> allEntries.filter { it.type == "LIVE_TV" }
            else -> allEntries
        }
    }

    val dateHeaderFmt = remember { SimpleDateFormat("EEEE, MMM d", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val dayKeyFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }

    val groupedByDate = remember(filteredEntries) {
        val todayKey = dayKeyFmt.format(Date())
        val tomorrowCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val tomorrowKey = dayKeyFmt.format(tomorrowCal.time)
        filteredEntries.groupBy { entry ->
            val d = Date(entry.timeMs)
            when (dayKeyFmt.format(d)) {
                todayKey -> "Today • ${SimpleDateFormat("MMM d", Locale.getDefault()).format(d)}"
                tomorrowKey -> "Tomorrow • ${SimpleDateFormat("MMM d", Locale.getDefault()).format(d)}"
                else -> dateHeaderFmt.format(d)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
    ) {
        HubTopBar(
            title = "Scheduled",
            subtitle = "Upcoming episodes, movies & Live TV by date",
            onBack = onBack
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(listOf("All", "Episodes", "Movies", "Live TV")) { filter ->
                val selected = selectedFilter == filter
                Surface(
                    onClick = { selectedFilter = filter },
                    shape = RoundedCornerShape(22.dp),
                    color = if (selected) ElectricBlue else GlassPillSurface,
                    border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            text = filter,
                            color = if (selected) Color.White else TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        if (isLoadingLive && groupedByDate.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CyanAccent)
            }
        } else if (groupedByDate.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No scheduled items for this filter yet.", color = TextSecondary, fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groupedByDate.forEach { (dateLabel, itemsForDay) ->
                    item(key = "hdr_$dateLabel") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                        ) {
                            Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            Text(
                                text = dateLabel,
                                color = CyanAccent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    items(itemsForDay, key = { it.id }) { entry ->
                        val isSaved = tracked.any { it.targetId == (entry.subject?.id ?: entry.id) }
                        Surface(
                            onClick = {
                                if (entry.subject != null) {
                                    viewModel.selectSubject(entry.subject)
                                } else if (entry.type == "LIVE_TV") {
                                    onOpenLiveTv()
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianCard,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(62.dp)
                                ) {
                                    Text(
                                        text = timeFmt.format(Date(entry.timeMs)),
                                        color = CyanAccent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ElectricBlue.copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            text = when (entry.type) {
                                                "LIVE_TV" -> "LIVE"
                                                "MOVIE" -> "MOVIE"
                                                else -> "SHOW"
                                            },
                                            color = TextPrimary,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (entry.posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.posterUrl,
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.subtitle, color = TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(
                                    onClick = {
                                        if (entry.subject != null) {
                                            ProgrammeTrackerStore.toggleTrackTitle(context, entry.subject)
                                        } else {
                                            ProgrammeTrackerStore.toggleTrackLiveProgramme(
                                                context = context,
                                                programmeId = entry.id,
                                                title = entry.title,
                                                channelName = entry.subtitle.substringBefore("•").trim(),
                                                logoUrl = entry.posterUrl,
                                                airTimeMs = entry.timeMs
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isSaved) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                        contentDescription = "Toggle reminder",
                                        tint = if (isSaved) CyanAccent else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
