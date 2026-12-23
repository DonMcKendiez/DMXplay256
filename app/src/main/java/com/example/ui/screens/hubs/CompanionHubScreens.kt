package com.example.ui.screens.hubs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.MovieDatabase
import com.example.data.network.NetworkSpeedAdvisor
import com.example.data.repository.ProgrammeTrackerStore
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WhatsNewReleasesScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    LaunchedEffect(Unit) { ProgrammeTrackerStore.ensureLoaded(context) }

    val sections by viewModel.categorySections.collectAsState()
    val trending by viewModel.trendingMovies.collectAsState()
    val tracked by ProgrammeTrackerStore.trackedFlow.collectAsState()
    var filter by remember { mutableStateOf("All") }

    val releases = remember(sections, trending, filter) {
        val pool = (trending + sections.flatMap { it.items }).distinctBy { it.id }
        val filtered = when (filter) {
            "Movies" -> pool.filter { !it.isTvShow }
            "Series" -> pool.filter { it.isTvShow }
            "Anime" -> pool.filter {
                it.genres.any { g -> g.contains("Anim", ignoreCase = true) } ||
                    it.name.contains("Anime", ignoreCase = true)
            }
            else -> pool
        }
        filtered.sortedByDescending { it.year?.toIntOrNull() ?: 0 }.take(30)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
    ) {
        HubTopBar(
            title = "What's New & Releases",
            subtitle = "Latest movies, series & trending drops",
            onBack = onBack
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(listOf("All", "Movies", "Series", "Anime")) { item ->
                val selected = filter == item
                Surface(
                    onClick = { filter = item },
                    shape = RoundedCornerShape(22.dp),
                    color = if (selected) ElectricBlue else GlassPillSurface,
                    border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(item, color = if (selected) Color.White else TextPrimary, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(releases, key = { it.id }) { movie ->
                val isReminded = tracked.any { it.targetId == movie.id }
                Surface(
                    onClick = { viewModel.selectSubject(movie) },
                    shape = RoundedCornerShape(20.dp),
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
                            model = movie.poster,
                            contentDescription = movie.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 64.dp, height = 90.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ElectricBlue.copy(alpha = 0.24f)
                            ) {
                                Text(
                                    text = listOfNotNull(
                                        if (movie.isTvShow) "SERIES" else "MOVIE",
                                        movie.year?.takeIf { it.isNotBlank() }
                                    ).joinToString(" • "),
                                    color = CyanAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text(movie.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = movie.description.takeIf { it.isNotBlank() }
                                    ?: movie.genres.joinToString(" • ").ifBlank { "Fresh release on DMXplay" },
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { ProgrammeTrackerStore.toggleTrackTitle(context, movie) }) {
                            Icon(
                                imageVector = if (isReminded) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                contentDescription = "Remind me",
                                tint = if (isReminded) CyanAccent else TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class GenreMoodTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val gradient: List<Color>,
    val query: String
)

@Composable
fun GenresMoodsScreen(
    viewModel: MovieViewModel,
    onOpenSearchWithQuery: (String) -> Unit,
    onOpenMusicTab: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val tiles = remember {
        listOf(
            GenreMoodTile("Action", "Explosive hits & stunts", Icons.Filled.LocalFireDepartment, listOf(Color(0xFF1A3A7A), Color(0xFF0D1D42)), "Action"),
            GenreMoodTile("Sci-Fi", "Space, tech & futures", Icons.Filled.RocketLaunch, listOf(Color(0xFF0F4C81), Color(0xFF0A1D3D)), "Sci-Fi"),
            GenreMoodTile("Thriller", "Suspense & mystery", Icons.Filled.Visibility, listOf(Color(0xFF1E325C), Color(0xFF0B142B)), "Thriller"),
            GenreMoodTile("Comedy", "Laugh-out-loud picks", Icons.Filled.SentimentVerySatisfied, listOf(Color(0xFF155E75), Color(0xFF092536)), "Comedy"),
            GenreMoodTile("Romance", "Love stories & drama", Icons.Filled.Favorite, listOf(Color(0xFF283593), Color(0xFF0E1842)), "Romance"),
            GenreMoodTile("Horror", "Late-night chills", Icons.Filled.NightsStay, listOf(Color(0xFF192440), Color(0xFF080D1C)), "Horror"),
            GenreMoodTile("Documentary", "Real-world stories", Icons.Filled.Public, listOf(Color(0xFF164E63), Color(0xFF0A2233)), "Documentary"),
            GenreMoodTile("Anime", "Top series & films", Icons.Filled.AutoAwesome, listOf(Color(0xFF1D4ED8), Color(0xFF0E2154)), "Anime"),
            GenreMoodTile("Family", "Watch together", Icons.Filled.FamilyRestroom, listOf(Color(0xFF0369A1), Color(0xFF0A2540)), "Family"),
            GenreMoodTile("Chill Beats", "Relaxing music & radio", Icons.Filled.Headphones, listOf(Color(0xFF0E7490), Color(0xFF092338)), "MUSIC_MODE")
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
    ) {
        HubTopBar(
            title = "Genres & Moods",
            subtitle = "Browse curated vibes across video & music",
            onBack = onBack
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(tiles, key = { it.title }) { tile ->
                Surface(
                    onClick = {
                        if (tile.query == "MUSIC_MODE") {
                            onOpenMusicTab()
                        } else {
                            viewModel.searchQuery = tile.query
                            viewModel.searchMovies(tile.query, immediate = true)
                            onOpenSearchWithQuery(tile.query)
                        }
                    },
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.height(118.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(tile.gradient))
                            .padding(16.dp)
                    ) {
                        Icon(
                            imageVector = tile.icon,
                            contentDescription = null,
                            tint = CyanAccent.copy(alpha = 0.85f),
                            modifier = Modifier
                                .size(30.dp)
                                .align(Alignment.TopEnd)
                        )
                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            Text(tile.title, color = TextPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                            Text(tile.subtitle, color = TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationsRemindersScreen(
    viewModel: MovieViewModel,
    onOpenDownloads: () -> Unit,
    onOpenScheduled: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    LaunchedEffect(Unit) { ProgrammeTrackerStore.ensureLoaded(context) }

    val tracked by ProgrammeTrackerStore.trackedFlow.collectAsState()
    val timeFmt = remember { SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
    ) {
        HubTopBar(
            title = "Notifications & Reminders",
            subtitle = "${tracked.size} active reminders",
            onBack = onBack,
            action = {
                IconButton(
                    onClick = {
                        viewModel.checkForUpdates(isManualCheck = true) { hasUpdate, msg ->
                            android.widget.Toast.makeText(
                                context,
                                if (hasUpdate) "Update available!" else msg.ifBlank { "You're up to date" },
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Check updates", tint = CyanAccent)
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = onOpenDownloads,
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.DownloadDone, contentDescription = null, tint = CyanAccent)
                            Text("Downloads", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        onClick = onOpenScheduled,
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = CyanAccent)
                            Text("Schedule", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Text("Saved Reminders", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }

            if (tracked.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.NotificationsNone, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(36.dp))
                            Text("No reminders yet", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Tap the bell icon on any Live TV channel, movie, or scheduled event to receive reminders here.",
                                color = TextSecondary,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            } else {
                items(tracked, key = { it.id }) { rem ->
                    Surface(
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
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(ElectricBlue.copy(alpha = 0.2f))
                            ) {
                                Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rem.title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(rem.subtitle.ifBlank { rem.channelName }, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (rem.airTimeMs > 0L) {
                                    Text(timeFmt.format(Date(rem.airTimeMs)), color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            IconButton(onClick = { ProgrammeTrackerStore.removeTracked(context, rem.id) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove reminder", tint = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContinueWatchingStatsScreen(
    viewModel: MovieViewModel,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val history by viewModel.historyList.collectAsState()
    val favorites by viewModel.favoritesList.collectAsState()
    val musicDao = remember { MovieDatabase.getDatabase(context).musicDao() }
    val musicHistory by musicDao.getRecentHistory().collectAsState(initial = emptyList())
    val musicLikes by musicDao.getAllLikedTracks().collectAsState(initial = emptyList())

    val totalMinutesWatched = remember(history) {
        (history.sumOf { it.seeTime.coerceAtLeast(0L) } / 60_000L).toInt()
    }
    val downloadedBytes = remember {
        try {
            val dirs = listOfNotNull(context.getExternalFilesDir(null), File(context.filesDir, "downloads"))
            dirs.flatMap { d -> d.walkTopDown().filter { it.isFile && (it.name.endsWith(".mp4") || it.name.endsWith(".mkv")) }.toList() }
                .sumOf { it.length() }
        } catch (_: Exception) {
            0L
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)))
    ) {
        HubTopBar(
            title = "Continue Watching & Stats",
            subtitle = "Your viewing, listening & storage overview",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StatTile(
                        label = "Watch Time",
                        value = if (totalMinutesWatched >= 60) "${totalMinutesWatched / 60}h ${totalMinutesWatched % 60}m" else "${totalMinutesWatched}m",
                        icon = Icons.Filled.Schedule,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Titles Played",
                        value = history.size.toString(),
                        icon = Icons.Filled.Movie,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StatTile(
                        label = "Music Tracks",
                        value = musicHistory.size.toString(),
                        icon = Icons.Filled.MusicNote,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Saved Offline",
                        value = NetworkSpeedAdvisor.formatFileSize(downloadedBytes).ifBlank { "0 MB" },
                        icon = Icons.Filled.Storage,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenDownloads() }
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StatTile(
                        label = "Watchlist",
                        value = favorites.size.toString(),
                        icon = Icons.Filled.Favorite,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Liked Songs",
                        value = musicLikes.size.toString(),
                        icon = Icons.Filled.LibraryMusic,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Resume Watching", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onOpenHistory) {
                        Text("Full History", color = CyanAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (history.isEmpty()) {
                item {
                    Text("Start watching a movie or series to see your progress here.", color = TextSecondary, fontSize = 13.sp)
                }
            } else {
                items(history.take(15), key = { it.id }) { item ->
                    val progress = if (item.totalTime > 0L) (item.seeTime.toFloat() / item.totalTime.toFloat()).coerceIn(0f, 1f) else 0.1f
                    val remainingMin = if (item.totalTime > item.seeTime) ((item.totalTime - item.seeTime) / 60_000L).toInt() else 0
                    Surface(
                        onClick = {
                            viewModel.selectSubject(
                                com.example.data.model.MovieSubject(
                                    id = item.subjectId,
                                    name = item.name,
                                    poster = item.poster,
                                    isTvShow = item.isTvShow
                                )
                            )
                        },
                        shape = RoundedCornerShape(20.dp),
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
                                    .size(width = 60.dp, height = 84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.name, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = buildString {
                                        if (item.isTvShow) append("S${item.season} E${item.episode} • ")
                                        if (remainingMin > 0) append("${remainingMin}m left") else append("${(progress * 100).toInt()}% watched")
                                    },
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = CyanAccent,
                                    trackColor = SurfaceVariantDark,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Resume", tint = CyanAccent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(22.dp))
            Text(value, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = TextSecondary, fontSize = 11.5.sp)
        }
    }
}
