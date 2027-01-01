package com.example.ui.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.local.MusicPlaylistEntity
import com.example.data.local.MusicPlaylistTrackEntity
import com.example.data.model.MusicBrowseItem
import com.example.data.model.MusicPlaylist
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.preferences.PreferencesManager
import com.example.music.MusicPlayerController
import com.example.ui.viewmodel.MovieViewModel
import com.example.ui.viewmodel.MusicViewModel
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.RoyalBlueGlow
import com.example.ui.theme.SapphireElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class MusicPillTab(
    val index: Int,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tag: String
)

@Composable
fun MusicPage(
    onOpenSettings: () -> Unit,
    onExitToHome: () -> Unit,
    onRequestAddToPlaylist: (MusicTrack) -> Unit,
    onRequestCreatePlaylist: (MusicTrack?) -> Unit,
    isBlockedByOverlay: Boolean = false,
    musicViewModel: MusicViewModel = viewModel()
) {
    val context = LocalContext.current
    var currentTab by remember { mutableIntStateOf(0) } // 0=Discover, 1=Search, 2=Library, 3=Device
    var activeUserPlaylistId by remember { mutableStateOf<Long?>(null) }
    var showLikedSongs by remember { mutableStateOf(false) }
    var showRecentlyPlayed by remember { mutableStateOf(false) }

    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val userPlaylists by musicViewModel.userPlaylists.collectAsState()
    val allPlaylistTracks by musicViewModel.allPlaylistTracks.collectAsState()
    val likedTracks by musicViewModel.likedTracks.collectAsState()
    val recentHistory by musicViewModel.recentHistory.collectAsState()

    val isDetailOpen = musicViewModel.selectedPlaylist != null ||
        musicViewModel.selectedMoodCategory != null ||
        activeUserPlaylistId != null ||
        showLikedSongs ||
        showRecentlyPlayed

    BackHandler(enabled = !isBlockedByOverlay && (isDetailOpen || currentTab != 0)) {
        when {
            musicViewModel.selectedPlaylist != null -> musicViewModel.closePlaylist()
            musicViewModel.selectedMoodCategory != null -> musicViewModel.closeMoodCategory()
            activeUserPlaylistId != null -> activeUserPlaylistId = null
            showLikedSongs -> showLikedSongs = false
            showRecentlyPlayed -> showRecentlyPlayed = false
            currentTab != 0 -> currentTab = 0
            else -> onExitToHome()
        }
    }

    val tabs = remember {
        listOf(
            MusicPillTab(0, "Discover", Icons.Filled.Explore, "music_tab_discover"),
            MusicPillTab(1, "Search", Icons.Filled.Search, "music_tab_search"),
            MusicPillTab(5, "Artists", Icons.Filled.Person, "music_tab_artists"),
            MusicPillTab(2, "Library", Icons.Filled.LibraryMusic, "music_tab_library"),
            MusicPillTab(3, "Device", Icons.Filled.FolderOpen, "music_tab_device")
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0B162C), ObsidianDark, ObsidianDark)
                )
            )
    ) {
        val remotePlaylist = musicViewModel.selectedPlaylist
        val activeUserPl = userPlaylists.firstOrNull { it.id == activeUserPlaylistId }

        when {
            remotePlaylist != null -> {
                MusicPlaylistDetailView(
                    playlist = remotePlaylist,
                    isLoading = musicViewModel.isPlaylistLoading,
                    currentTrackId = currentTrack?.id,
                    onBack = { musicViewModel.closePlaylist() },
                    onPlayAll = { shuffle ->
                        val list = remotePlaylist.tracks
                        if (list.isNotEmpty()) {
                            if (shuffle && !MusicPlayerController.shuffleEnabled.value) {
                                MusicPlayerController.toggleShuffle()
                            }
                            val first = if (shuffle) list.random() else list.first()
                            MusicPlayerController.playTrack(context, first, list, remotePlaylist.title)
                        }
                    },
                    onTrackClick = { track ->
                        MusicPlayerController.playTrack(context, track, remotePlaylist.tracks, remotePlaylist.title)
                    },
                    onAddToPlaylist = onRequestAddToPlaylist
                )
            }
            musicViewModel.selectedMoodCategory != null -> {
                val cat = musicViewModel.selectedMoodCategory!!
                MusicCategoryDetailView(
                    title = cat.title,
                    sections = musicViewModel.moodCategorySections,
                    isLoading = musicViewModel.isMoodCategoryLoading,
                    currentTrackId = currentTrack?.id,
                    onBack = { musicViewModel.closeMoodCategory() },
                    onPlayTrack = { track, list, label ->
                        MusicPlayerController.playTrack(context, track, list, label)
                    },
                    onOpenPlaylist = { musicViewModel.openPlaylist(it) }
                )
            }
            showRecentlyPlayed -> {
                val tracks = recentHistory.map {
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
                MusicPlaylistDetailView(
                    playlist = MusicPlaylist(
                        id = "recently_played",
                        source = MusicSource.YTMUSIC,
                        title = "Recently Played",
                        subtitle = "${tracks.size} songs",
                        artworkUrl = tracks.firstOrNull()?.artworkUrl ?: "",
                        trackCount = tracks.size,
                        tracks = tracks
                    ),
                    isLoading = false,
                    currentTrackId = currentTrack?.id,
                    onBack = { showRecentlyPlayed = false },
                    onPlayAll = { shuffle ->
                        if (tracks.isNotEmpty()) {
                            val first = if (shuffle) tracks.random() else tracks.first()
                            MusicPlayerController.playTrack(context, first, tracks, "Recently Played")
                        }
                    },
                    onTrackClick = { track ->
                        MusicPlayerController.playTrack(context, track, tracks, "Recently Played")
                    },
                    onAddToPlaylist = onRequestAddToPlaylist,
                    removeFromPlaylist = { track ->
                        MusicPlayerController.removeFromHistory(context, track)
                    },
                    removeActionLabel = "Remove from Recently Played"
                )
            }
            showLikedSongs -> {
                val tracks = likedTracks.map {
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
                MusicPlaylistDetailView(
                    playlist = MusicPlaylist(
                        id = "liked",
                        source = MusicSource.YTMUSIC,
                        title = "Liked Songs",
                        subtitle = "${tracks.size} songs",
                        artworkUrl = tracks.firstOrNull()?.artworkUrl ?: "",
                        trackCount = tracks.size,
                        tracks = tracks
                    ),
                    isLoading = false,
                    currentTrackId = currentTrack?.id,
                    onBack = { showLikedSongs = false },
                    onPlayAll = { shuffle ->
                        if (tracks.isNotEmpty()) {
                            val first = if (shuffle) tracks.random() else tracks.first()
                            MusicPlayerController.playTrack(context, first, tracks, "Liked Songs")
                        }
                    },
                    onTrackClick = { track ->
                        MusicPlayerController.playTrack(context, track, tracks, "Liked Songs")
                    },
                    onAddToPlaylist = onRequestAddToPlaylist
                )
            }
            activeUserPl != null -> {
                val plTracks = allPlaylistTracks
                    .filter { it.playlistId == activeUserPl.id }
                    .map {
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
                var showRenameDialog by remember { mutableStateOf(false) }
                if (showRenameDialog) {
                    CreatePlaylistDialog(
                        initialTitle = activeUserPl.name,
                        confirmLabel = "Save",
                        dialogTitle = "Rename Playlist",
                        onDismiss = { showRenameDialog = false },
                        onConfirm = { newName ->
                            MusicPlayerController.renamePlaylist(context, activeUserPl.id, newName)
                            showRenameDialog = false
                        }
                    )
                }
                MusicPlaylistDetailView(
                    playlist = MusicPlaylist(
                        id = activeUserPl.id.toString(),
                        source = MusicSource.YTMUSIC,
                        title = activeUserPl.name,
                        subtitle = "${plTracks.size} songs",
                        artworkUrl = plTracks.firstOrNull()?.artworkUrl ?: "",
                        trackCount = plTracks.size,
                        tracks = plTracks
                    ),
                    isLoading = false,
                    currentTrackId = currentTrack?.id,
                    onBack = { activeUserPlaylistId = null },
                    onPlayAll = { shuffle ->
                        if (plTracks.isNotEmpty()) {
                            val first = if (shuffle) plTracks.random() else plTracks.first()
                            MusicPlayerController.playTrack(context, first, plTracks, activeUserPl.name)
                        }
                    },
                    onTrackClick = { track ->
                        MusicPlayerController.playTrack(context, track, plTracks, activeUserPl.name)
                    },
                    onAddToPlaylist = onRequestAddToPlaylist,
                    onRenamePlaylist = { showRenameDialog = true },
                    onDeletePlaylist = {
                        MusicPlayerController.deletePlaylist(context, activeUserPl.id)
                        activeUserPlaylistId = null
                    },
                    removeFromPlaylist = { track ->
                        MusicPlayerController.toggleTrackInPlaylist(context, activeUserPl.id, track, alreadyIn = true)
                    }
                )
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .let { if (currentTab == 0) it else it.statusBarsPadding() }
                ) {
                    if (currentTab != 0) {
                        // Compact header on secondary music tabs (Search, Radio, Library, Device)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MusicNote,
                                        contentDescription = "Music",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Music",
                                    color = TextPrimary,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("music_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Open Settings",
                                    tint = TextSecondary
                                )
                            }
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(tabs, key = { it.index }) { tab ->
                                val selected = currentTab == tab.index
                                Surface(
                                    onClick = { currentTab = tab.index },
                                    shape = RoundedCornerShape(24.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (selected) CyanAccent.copy(alpha = 0.65f) else BorderGlow.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag(tab.tag)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .background(
                                                if (selected) {
                                                    Brush.linearGradient(listOf(ElectricBlue, CyanAccent))
                                                } else {
                                                    Brush.linearGradient(listOf(GlassPillSurface, ObsidianCard))
                                                }
                                            )
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = null,
                                            tint = if (selected) Color.White else TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = tab.label,
                                            color = if (selected) Color.White else TextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (currentTab) {
                            0 -> MusicHomeTab(
                                viewModel = musicViewModel,
                                tabs = tabs,
                                currentTab = currentTab,
                                onSelectTab = { currentTab = it },
                                onOpenSettings = onOpenSettings,
                                onAddToPlaylist = onRequestAddToPlaylist,
                                currentTrackId = currentTrack?.id,
                                recentHistory = recentHistory,
                                onPlayTrack = { track, list, label ->
                                    MusicPlayerController.playTrack(context, track, list, label)
                                },
                                onOpenPlaylist = { musicViewModel.openPlaylist(it) },
                                onOpenRecentlyPlayed = { showRecentlyPlayed = true }
                            )
                            1 -> MusicSearchTab(
                                viewModel = musicViewModel,
                                currentTrackId = currentTrack?.id,
                                onPlayTrack = { track, list ->
                                    MusicPlayerController.playTrack(context, track, list, "Search")
                                },
                                onOpenPlaylist = { musicViewModel.openPlaylist(it) },
                                onAddToPlaylist = onRequestAddToPlaylist
                            )
                            4 -> RadioGardenTab(
                                currentTrackId = currentTrack?.id,
                                onPlayStation = { track, list, label ->
                                    MusicPlayerController.playTrack(context, track, list, label)
                                }
                            )
                            3 -> LocalMediaAndImportHub(
                                onPlayAudioTrack = { track, queue ->
                                    MusicPlayerController.playTrack(context, track, queue, "Device & Import")
                                }
                            )
                            5 -> {
                                val knownArtists = remember(recentHistory, likedTracks, musicViewModel.homeSections) {
                                    val map = linkedMapOf<String, String>()
                                    fun addArtist(raw: String, art: String) {
                                        val clean = raw.substringBefore("•").substringBefore(",").substringBefore("feat.").trim()
                                        if (clean.length >= 2 && !clean.equals("Unknown Artist", true) && !map.containsKey(clean)) {
                                            map[clean] = art
                                        }
                                    }
                                    recentHistory.forEach { addArtist(it.artist, it.artworkUrl) }
                                    likedTracks.forEach { addArtist(it.artist, it.artworkUrl) }
                                    musicViewModel.homeSections.forEach { sec ->
                                        sec.items.filterIsInstance<MusicBrowseItem.TrackItem>().forEach {
                                            addArtist(it.track.artist, it.track.artworkUrl)
                                        }
                                    }
                                    if (map.isEmpty()) {
                                        listOf("Burna Boy", "Wizkid", "Rema", "Davido", "Tems", "Ayra Starr", "Asake", "The Weeknd", "Drake", "Taylor Swift")
                                            .forEach { map[it] = "" }
                                    }
                                    map.entries.map { it.key to it.value }
                                }
                                MusicArtistsDirectoryTab(
                                    knownArtists = knownArtists,
                                    onSelectArtist = { name -> MusicPlayerController.requestOpenArtist(name) }
                                )
                            }
                            else -> MusicLibraryTab(
                                playlists = userPlaylists,
                                allPlaylistTracks = allPlaylistTracks,
                                likedCount = likedTracks.size,
                                onCreatePlaylist = { onRequestCreatePlaylist(null) },
                                onOpenLikedSongs = { showLikedSongs = true },
                                onOpenUserPlaylist = { activeUserPlaylistId = it.id }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicHomeTab(
    viewModel: MusicViewModel,
    tabs: List<MusicPillTab>,
    currentTab: Int,
    onSelectTab: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    currentTrackId: String?,
    recentHistory: List<com.example.data.local.MusicHistoryEntity>,
    onPlayTrack: (MusicTrack, List<MusicTrack>, String) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onOpenRecentlyPlayed: () -> Unit
) {
    val platforms = listOf(
        Triple(MusicSource.YTMUSIC, "YouTube Music", R.drawable.ic_provider_music)
    )

    val latestHeroItems = remember(viewModel.homeSections, viewModel.activeSource, recentHistory) {
        val items = mutableListOf<com.example.ui.components.HeroShowcaseItem>()
        viewModel.homeSections.flatMap { it.items }.take(6).forEach { browse ->
            when (browse) {
                is MusicBrowseItem.TrackItem -> {
                    val tr = browse.track
                    items.add(
                        com.example.ui.components.HeroShowcaseItem(
                            id = tr.id,
                            title = tr.title,
                            imageUrl = tr.artworkUrl,
                            localArtworkSource = tr.streamUrl,
                            badgePrefix = "NEW",
                            badgeValue = "RELEASE",
                            badgeColor = CyanAccent,
                            badgeFilled = false,
                            metadataItems = listOf(
                                viewModel.activeSource.displayName,
                                if (tr.durationSec > 0) formatDurationMs(tr.durationSec * 1000L) else "Single",
                                "Hi-Fi"
                            ),
                            synopsis = "${tr.artist}${if (tr.album.isNotBlank()) " • ${tr.album}" else ""} — tap Play Now to listen or open More for playlists.",
                            primaryLabel = "Play Now",
                            secondaryIcon = Icons.Filled.PlaylistAdd,
                            secondaryContentDescription = "Add ${tr.title} to playlist",
                            onPrimaryClick = { onPlayTrack(tr, listOf(tr), "Latest Release") },
                            onSecondaryClick = { onAddToPlaylist(tr) },
                            onMoreClick = { onPlayTrack(tr, listOf(tr), "Latest Release") },
                            onCardClick = { onPlayTrack(tr, listOf(tr), "Latest Release") }
                        )
                    )
                }
                is MusicBrowseItem.PlaylistItem -> {
                    val pl = browse.playlist
                    items.add(
                        com.example.ui.components.HeroShowcaseItem(
                            id = pl.id,
                            title = pl.title,
                            imageUrl = pl.artworkUrl,
                            badgePrefix = "NEW",
                            badgeValue = "ALBUM",
                            badgeColor = CyanAccent,
                            badgeFilled = false,
                            metadataItems = listOf(
                                viewModel.activeSource.displayName,
                                if (pl.trackCount > 0) "${pl.trackCount} tracks" else "Playlist",
                                "Hi-Fi"
                            ),
                            synopsis = pl.subtitle.ifBlank { "Fresh featured collection curated on ${viewModel.activeSource.displayName}." },
                            primaryLabel = "Play Now",
                            secondaryIcon = Icons.Filled.QueueMusic,
                            secondaryContentDescription = "Open ${pl.title}",
                            onPrimaryClick = { onOpenPlaylist(pl) },
                            onSecondaryClick = { onOpenPlaylist(pl) },
                            onMoreClick = { onOpenPlaylist(pl) },
                            onCardClick = { onOpenPlaylist(pl) }
                        )
                    )
                }
            }
        }
        if (items.isEmpty() && recentHistory.isNotEmpty()) {
            val h = recentHistory.first()
            val tr = MusicTrack(
                id = h.trackId.removePrefix("${h.source}_"),
                source = MusicSource.fromId(h.source),
                title = h.title,
                artist = h.artist,
                album = h.album,
                artworkUrl = h.artworkUrl,
                durationSec = h.durationSec
            )
            items.add(
                com.example.ui.components.HeroShowcaseItem(
                    id = tr.id,
                    title = tr.title,
                    imageUrl = tr.artworkUrl,
                    badgePrefix = "RECENT",
                    badgeValue = "PLAY",
                    badgeColor = ElectricBlue,
                    badgeFilled = false,
                    metadataItems = listOf(tr.source.displayName, "Hi-Fi"),
                    synopsis = "${tr.artist} — jump right back into your latest listening session.",
                    primaryLabel = "Play Now",
                    secondaryIcon = Icons.Filled.PlaylistAdd,
                    secondaryContentDescription = "Add to playlist",
                    onPrimaryClick = { onPlayTrack(tr, listOf(tr), "Recently Played") },
                    onSecondaryClick = { onAddToPlaylist(tr) },
                    onMoreClick = { onOpenRecentlyPlayed() }
                )
            )
        }
        items
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 176.dp)
    ) {
        // Unified Movie-Style Rounded-Bottom Hero showcasing Latest Release
        item {
            if (latestHeroItems.isNotEmpty()) {
                com.example.ui.components.CinematicHeroShowcase(
                    items = latestHeroItems,
                    heroHeight = 360.dp,
                    testTagPrefix = "music_hero",
                    topRightActions = {
                        com.example.ui.components.GlassCircleActionButton(
                            icon = Icons.Filled.Search,
                            contentDescription = "Search Music",
                            onClick = { onSelectTab(1) },
                            modifier = Modifier.testTag("music_hero_search_button")
                        )
                        com.example.ui.components.GlassCircleActionButton(
                            icon = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("music_settings_button")
                        )
                    }
                )
            } else {
                Spacer(modifier = Modifier.statusBarsPadding().height(8.dp))
            }
        }

        // Mode Pills styled identically to Home quick-hub shortcuts
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(tabs, key = { it.index }) { tab ->
                    val selected = currentTab == tab.index
                    Surface(
                        onClick = { onSelectTab(tab.index) },
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Transparent,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) CyanAccent.copy(alpha = 0.65f) else BorderGlow.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(tab.tag)
                    ) {
                        Row(
                            modifier = Modifier
                                .background(
                                    if (selected) {
                                        Brush.linearGradient(listOf(ElectricBlue, CyanAccent))
                                    } else {
                                        Brush.linearGradient(listOf(GlassPillSurface, ObsidianCard))
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = null,
                                tint = if (selected) Color.White else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = tab.label,
                                color = if (selected) Color.White else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Music OTT Platforms row
        item {
            Text(
                text = "Music Platforms",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(platforms) { (src, label, iconRes) ->
                    val selected = viewModel.activeSource == src
                    Surface(
                        onClick = { viewModel.selectSource(src) },
                        shape = RoundedCornerShape(24.dp),
                        color = if (selected) ElectricBlue.copy(alpha = 0.24f) else ObsidianCard,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) CyanAccent.copy(alpha = 0.85f) else BorderGlow.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = iconRes),
                                contentDescription = label,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                color = if (selected) CyanAccent else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Trending Artists circular portrait rail (tapping opens Artist Profile Screen)
        item {
            val trendingArtists = remember(recentHistory, viewModel.homeSections) {
                val liveArt = linkedMapOf<String, String>()
                fun record(raw: String, art: String) {
                    val clean = raw.substringBefore("•").substringBefore(",").substringBefore("feat.").trim().lowercase()
                    if (clean.isNotBlank() && art.isNotBlank() && !liveArt.containsKey(clean)) {
                        liveArt[clean] = art
                    }
                }
                recentHistory.forEach { record(it.artist, it.artworkUrl) }
                viewModel.homeSections.forEach { sec ->
                    sec.items.filterIsInstance<MusicBrowseItem.TrackItem>().forEach {
                        record(it.track.artist, it.track.artworkUrl)
                    }
                }
                com.example.ui.components.DiscoveryCatalog.TRENDING_ARTISTS.map { artist ->
                    val art = liveArt[artist.name.lowercase()].orEmpty()
                    if (art.isNotBlank()) artist.copy(imageUrl = art) else artist
                }
            }
            com.example.ui.components.TrendingPeopleRow(
                title = "Trending Artists",
                items = trendingArtists,
                isMusic = true,
                testTagPrefix = "trending_artist",
                onSelectPerson = { artist ->
                    MusicPlayerController.requestOpenArtist(artist.name)
                }
            )
            com.example.ui.components.DiscoveryFilterRail(
                title = "Genres & Moods",
                chips = com.example.ui.components.DiscoveryCatalog.MUSIC_GENRE_MOODS,
                testTagPrefix = "music_mood_chip",
                onSelectChip = { chip ->
                    viewModel.performSearch(chip)
                    onSelectTab(1)
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Recently Played
        if (recentHistory.isNotEmpty() && viewModel.activeSource == MusicSource.YTMUSIC) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recently Played",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "All",
                        color = MusicAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenRecentlyPlayed)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                val historyTracks = recentHistory.take(12).map {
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
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(historyTracks) { tr ->
                        Column(
                            modifier = Modifier
                                .width(124.dp)
                                .clickable { onPlayTrack(tr, historyTracks, "Recently Played") }
                        ) {
                            MusicArtwork(
                                url = tr.artworkUrl,
                                title = tr.title,
                                modifier = Modifier
                                    .size(128.dp)
                                    .border(1.dp, BorderGlow.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                                cornerRadius = 14
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = tr.title,
                                color = if (tr.id == currentTrackId) MusicAccent else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr.artist,
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        if (viewModel.isHomeLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MusicAccent)
                }
            }
        } else if (viewModel.homeSections.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Could not load ${viewModel.activeSource.displayName} catalog.", color = Color.White.copy(alpha = 0.7f))
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { viewModel.loadHome(forceRefresh = true) },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White)
                    ) {
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            items(viewModel.homeSections) { section ->
                Text(
                    text = section.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
                val sectionTracks = section.items.filterIsInstance<MusicBrowseItem.TrackItem>().map { it.track }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(section.items) { item ->
                        when (item) {
                            is MusicBrowseItem.PlaylistItem -> {
                                val pl = item.playlist
                                Column(
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clickable { onOpenPlaylist(pl) }
                                ) {
                                    MusicArtwork(
                                        url = pl.artworkUrl,
                                        title = pl.title,
                                        modifier = Modifier
                                            .size(148.dp)
                                            .border(1.dp, BorderGlow.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                                        cornerRadius = 14
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = pl.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (pl.subtitle.isNotBlank()) {
                                        Text(
                                            text = pl.subtitle,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            is MusicBrowseItem.TrackItem -> {
                                val tr = item.track
                                Column(
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clickable {
                                            val q = if (sectionTracks.isNotEmpty()) sectionTracks else listOf(tr)
                                            onPlayTrack(tr, q, section.title)
                                        }
                                ) {
                                    MusicArtwork(
                                        url = tr.artworkUrl,
                                        title = tr.title,
                                        modifier = Modifier
                                            .size(148.dp)
                                            .border(1.dp, BorderGlow.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                                        cornerRadius = 14
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = tr.title,
                                        color = if (tr.id == currentTrackId) MusicAccent else Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tr.artist,
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun MusicSearchTab(
    viewModel: MusicViewModel,
    currentTrackId: String?,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(viewModel.searchQuery) }
    var ytSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var ytExtraResults by remember { mutableStateOf<List<com.example.data.network.YouTubeSearchResult>>(emptyList()) }
    var ytDownloadTarget by remember { mutableStateOf<com.example.data.network.YouTubeSearchResult?>(null) }

    LaunchedEffect(input) {
        val q = input.trim()
        if (q.length < 2) {
            ytSuggestions = emptyList()
            if (q.isBlank()) ytExtraResults = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(250L)
        ytSuggestions = com.example.data.network.YouTubeMediaExtractor.searchSuggestions(q)
    }

    val runMusicSearch: (String) -> Unit = { raw ->
        val q = raw.trim()
        if (q.isNotBlank()) {
            focusManager.clearFocus()
            ytSuggestions = emptyList()
            viewModel.performSearch(q)
            scope.launch {
                ytExtraResults = com.example.data.network.YouTubeMediaExtractor.searchYouTubeVideos("$q music", limit = 10)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .heightIn(min = 50.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ObsidianCard)
                .border(1.dp, BorderGlow.copy(alpha = 0.75f), RoundedCornerShape(24.dp))
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = CyanAccent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = "Songs, artists, or moods...",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        runMusicSearch(input)
                    }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (input.isNotBlank()) {
                IconButton(
                    onClick = {
                        input = ""
                        ytSuggestions = emptyList()
                        ytExtraResults = emptyList()
                        viewModel.performSearch("")
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (ytSuggestions.isNotEmpty() && !viewModel.isSearching) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianCard)
                    .border(1.dp, BorderGlow.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            ) {
                ytSuggestions.take(5).forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                input = s
                                runMusicSearch(s)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Search, null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(s, color = TextPrimary, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        ytDownloadTarget?.let { target ->
            com.example.ui.screens.MediaFormatPickerSheet(
                title = target.title,
                subtitle = target.channel.ifBlank { "YouTube Music" },
                thumbnailUrl = target.thumbnailUrl,
                onSelectFormat = { fmt ->
                    com.example.downloads.SmartDownloadManager.enqueueDownload(
                        context = context,
                        videoId = target.videoId,
                        title = target.title,
                        subtitle = target.channel,
                        sourceUrl = target.url,
                        thumbnailUrl = target.thumbnailUrl,
                        format = fmt
                    )
                    android.widget.Toast.makeText(context, "Added ${fmt.label} to Downloads", android.widget.Toast.LENGTH_SHORT).show()
                },
                onDismiss = { ytDownloadTarget = null }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (ytExtraResults.isNotEmpty() && !viewModel.isSearching && input.isNotBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(ytExtraResults, key = { it.videoId }) { yt ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .width(172.dp)
                            .clickable {
                                val tr = MusicTrack(
                                    id = yt.videoId,
                                    source = com.example.data.model.MusicSource.YTMUSIC,
                                    title = yt.title,
                                    artist = yt.channel,
                                    artworkUrl = yt.thumbnailUrl
                                )
                                onPlayTrack(tr, listOf(tr))
                            }
                    ) {
                        Column {
                            Box(modifier = Modifier.fillMaxWidth().height(92.dp)) {
                                MusicArtwork(yt.thumbnailUrl, yt.title, Modifier.fillMaxSize(), 0)
                                IconButton(
                                    onClick = { ytDownloadTarget = yt },
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = "Download", tint = Color.White)
                                }
                            }
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(yt.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(yt.channel, color = TextSecondary, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (viewModel.isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MusicAccent)
            }
        } else if (input.isBlank() && viewModel.searchTracks.isEmpty() && viewModel.searchPlaylists.isEmpty() && viewModel.searchGroupedTracks.isEmpty()) {
            val groups = viewModel.moodCategoryGroups
            if (groups.isEmpty()) {
                LaunchedEffect(Unit) { viewModel.loadMoodCategories() }
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MusicAccent)
                }
            } else {
                val blueCardGradients = remember {
                    listOf(
                        listOf(ElectricBlue.copy(alpha = 0.42f), SapphireElevated),
                        listOf(CyanAccent.copy(alpha = 0.34f), Color(0xFF0E2242)),
                        listOf(RoyalBlueGlow.copy(alpha = 0.36f), ObsidianCard),
                        listOf(Color(0xFF1A3A70), Color(0xFF0D1D38))
                    )
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 164.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    groups.forEach { (groupTitle, cats) ->
                        item {
                            Text(
                                text = groupTitle,
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                            )
                        }
                        items(cats.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                pair.forEachIndexed { idx, cat ->
                                    val grad = blueCardGradients[(kotlin.math.abs(cat.title.hashCode()) + idx) % blueCardGradients.size]
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Brush.linearGradient(grad))
                                            .border(1.dp, BorderGlow.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                                            .clickable {
                                                focusManager.clearFocus()
                                                viewModel.openMoodCategory(cat)
                                            }
                                    ) {
                                        Text(
                                            text = cat.title,
                                            color = TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(14.dp)
                                                .fillMaxWidth(0.78f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .align(Alignment.BottomEnd)
                                                .offset(x = 12.dp, y = 14.dp)
                                                .rotate(22f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(CyanAccent.copy(alpha = 0.16f))
                                        )
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 164.dp)) {
                if (viewModel.searchPlaylists.isNotEmpty()) {
                    item {
                        Text(
                            text = "Playlists & Albums",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(viewModel.searchPlaylists) { pl ->
                                Column(
                                    modifier = Modifier
                                        .width(132.dp)
                                        .clickable { onOpenPlaylist(pl) }
                                ) {
                                    MusicArtwork(pl.artworkUrl, pl.title, Modifier.size(132.dp), 14)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(pl.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                if (viewModel.searchGroupedTracks.isNotEmpty()) {
                    viewModel.searchGroupedTracks.forEach { (src, tracks) ->
                        item {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = com.example.ui.icons.SmoothIcons.YouTubeMusicMark,
                                    contentDescription = "YouTube Music",
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "YouTube Music",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(tracks, key = { "${it.source.id}_${it.id}" }) { tr ->
                                    Column(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .clickable { onPlayTrack(tr, tracks) }
                                    ) {
                                        MusicArtwork(tr.artworkUrl, tr.title, Modifier.size(136.dp), 14)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = tr.title,
                                            color = if (tr.id == currentTrackId) MusicAccent else Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = tr.artist,
                                            color = Color.White.copy(alpha = 0.6f),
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

                if (viewModel.searchTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = "Songs",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    items(viewModel.searchTracks, key = { "${it.source.id}_${it.id}" }) { tr ->
                        MusicTrackRow(
                            track = tr,
                            isCurrent = tr.id == currentTrackId,
                            onClick = { onPlayTrack(tr, viewModel.searchTracks) },
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicLibraryTab(
    playlists: List<MusicPlaylistEntity>,
    allPlaylistTracks: List<MusicPlaylistTrackEntity>,
    likedCount: Int,
    onCreatePlaylist: () -> Unit,
    onOpenLikedSongs: () -> Unit,
    onOpenUserPlaylist: (MusicPlaylistEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 164.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Your Library", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Surface(
                    onClick = onCreatePlaylist,
                    shape = RoundedCornerShape(20.dp),
                    color = ElectricBlue.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.55f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Create Playlist", tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Text("New", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Liked Songs pinned row
        item {
            Surface(
                onClick = onOpenLikedSongs,
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text("Liked Songs", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Playlist • $likedCount songs", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }

        // User-created playlists
        items(playlists, key = { it.id }) { pl ->
            val tracks = allPlaylistTracks.filter { it.playlistId == pl.id }
            val ctx = LocalContext.current
            var menuExpanded by remember { mutableStateOf(false) }
            var showRename by remember { mutableStateOf(false) }

            if (showRename) {
                CreatePlaylistDialog(
                    initialTitle = pl.name,
                    confirmLabel = "Save",
                    dialogTitle = "Rename Playlist",
                    onDismiss = { showRename = false },
                    onConfirm = { newName ->
                        MusicPlayerController.renamePlaylist(ctx, pl.id, newName)
                        showRename = false
                    }
                )
            }

            Surface(
                onClick = { onOpenUserPlaylist(pl) },
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtwork(
                        url = tracks.firstOrNull()?.artworkUrl ?: "",
                        title = pl.name,
                        modifier = Modifier.size(56.dp),
                        cornerRadius = 14
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pl.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Playlist • ${tracks.size} songs", color = TextSecondary, fontSize = 13.sp)
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Playlist options", tint = TextSecondary)
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = ObsidianCard,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f))
                        ) {
                        DropdownMenuItem(
                            text = { Text("Rename", color = Color.White) },
                            leadingIcon = { Icon(Icons.Filled.Edit, null, tint = Color.White) },
                            onClick = {
                                menuExpanded = false
                                showRename = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = Color(0xFFFF6B6B)) },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = Color(0xFFFF6B6B)) },
                            onClick = {
                                menuExpanded = false
                                MusicPlayerController.deletePlaylist(ctx, pl.id)
                            }
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MusicPlaylistDetailView(
    playlist: MusicPlaylist,
    isLoading: Boolean,
    currentTrackId: String?,
    onBack: () -> Unit,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onTrackClick: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onRenamePlaylist: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    removeFromPlaylist: ((MusicTrack) -> Unit)? = null,
    removeActionLabel: String = "Remove from playlist"
) {
    var menuExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(SapphireElevated, ElectricBlue.copy(alpha = 0.16f), ObsidianDark, ObsidianDark)
                )
            )
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 164.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                if (onRenamePlaylist != null || onDeletePlaylist != null) {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Playlist options", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = ObsidianCard,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f))
                        ) {
                            onRenamePlaylist?.let { rename ->
                                DropdownMenuItem(
                                    text = { Text("Rename playlist", color = Color.White) },
                                    onClick = {
                                        menuExpanded = false
                                        rename()
                                    }
                                )
                            }
                            onDeletePlaylist?.let { del ->
                                DropdownMenuItem(
                                    text = { Text("Delete playlist", color = Color(0xFFFF6B6B)) },
                                    onClick = {
                                        menuExpanded = false
                                        del()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MusicArtwork(
                    url = playlist.artworkUrl,
                    title = playlist.title,
                    modifier = Modifier
                        .size(204.dp)
                        .border(1.dp, BorderGlow.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
                    cornerRadius = 18
                )
                Spacer(modifier = Modifier.height(16.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = playlist.title,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (playlist.tracks.isNotEmpty()) "${playlist.tracks.size} songs" else playlist.subtitle,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { playlist.tracks.firstOrNull()?.let(onAddToPlaylist) }) {
                            Icon(Icons.Filled.PlaylistAdd, contentDescription = "Add", tint = Color.White)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onPlayAll(true) }) {
                            Icon(com.example.ui.icons.SmoothIcons.ShuffleLoop, contentDescription = "Shuffle Play", tint = MusicAccent, modifier = Modifier.size(26.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                                .clickable { onPlayAll(false) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(com.example.ui.icons.SmoothIcons.Play, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (isLoading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MusicAccent)
                }
            }
        } else {
            items(playlist.tracks, key = { "${it.source.id}_${it.id}" }) { tr ->
                MusicTrackRow(
                    track = tr,
                    isCurrent = tr.id == currentTrackId,
                    onClick = { onTrackClick(tr) },
                    onAddToPlaylist = onAddToPlaylist,
                    extraMenuAction = removeFromPlaylist?.let { fn -> removeActionLabel to { fn(tr) } }
                )
            }
        }
    }
}

@Composable
private fun MusicCategoryDetailView(
    title: String,
    sections: List<com.example.data.model.MusicHomeSection>,
    isLoading: Boolean,
    currentTrackId: String?,
    onBack: () -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>, String) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(ElectricBlue.copy(alpha = 0.3f), ObsidianCard, ObsidianDark)
                )
            )
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 164.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MusicAccent)
                }
            }
        } else if (sections.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No playlists found for $title.", color = Color.White.copy(alpha = 0.7f))
                }
            }
        } else {
            items(sections) { section ->
                Text(
                    text = section.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
                val sectionTracks = section.items.filterIsInstance<MusicBrowseItem.TrackItem>().map { it.track }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(section.items) { item ->
                        when (item) {
                            is MusicBrowseItem.PlaylistItem -> {
                                val pl = item.playlist
                                Column(
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clickable { onOpenPlaylist(pl) }
                                ) {
                                    MusicArtwork(pl.artworkUrl, pl.title, Modifier.size(148.dp), 14)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(pl.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (pl.subtitle.isNotBlank()) {
                                        Text(pl.subtitle, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            is MusicBrowseItem.TrackItem -> {
                                val tr = item.track
                                Column(
                                    modifier = Modifier
                                        .width(148.dp)
                                        .clickable {
                                            val q = if (sectionTracks.isNotEmpty()) sectionTracks else listOf(tr)
                                            onPlayTrack(tr, q, section.title)
                                        }
                                ) {
                                    MusicArtwork(tr.artworkUrl, tr.title, Modifier.size(148.dp), 14)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = tr.title,
                                        color = if (tr.id == currentTrackId) MusicAccent else Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(tr.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}
