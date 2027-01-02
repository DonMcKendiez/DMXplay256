package com.example.ui.music

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MusicTrack
import com.example.data.network.PlaylistLinkImporter
import com.example.data.repository.ProgrammeTrackerStore
import com.example.music.AudioEqualizerManager
import com.example.music.LocalFolderGroup
import com.example.music.LocalMediaScanner
import com.example.music.LocalVideoItem
import com.example.music.MusicPlayerController
import com.example.music.RepeatMode as MusicRepeatMode
import com.example.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Lark-inspired 10-band Equalizer dialog/panel styled in DMXplay Deep Sapphire / Electric Blue / Cyan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val enabled by AudioEqualizerManager.enabled.collectAsState()
    val bands by AudioEqualizerManager.bandValues.collectAsState()
    val activePresetId by AudioEqualizerManager.activePresetId.collectAsState()

    LaunchedEffect(Unit) {
        AudioEqualizerManager.init(context)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BorderGlow) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Equalizer",
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = { AudioEqualizerManager.setEnabled(context, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ElectricBlue,
                        uncheckedTrackColor = SapphireElevated
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 10-band vertical equalizer sliders (31 Hz .. 16 kHz)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AudioEqualizerManager.frequencyLabels.forEachIndexed { idx, freq ->
                    val db = bands.getOrElse(idx) { 0 }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (db > 0) "+$db" else "$db",
                            color = if (enabled) CyanAccent else TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        // Compact stepped vertical bar control (touch-friendly)
                        Box(
                            modifier = Modifier
                                .height(126.dp)
                                .width(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SapphireElevated)
                                .clickable {
                                    val next = when {
                                        db >= 6 -> -6
                                        else -> db + 3
                                    }
                                    AudioEqualizerManager.setBand(context, idx, next)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val norm = ((db + 12f) / 24f).coerceIn(0.08f, 1f)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .fillMaxHeight(norm)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (enabled) Brush.verticalGradient(listOf(CyanAccent, ElectricBlue))
                                        else Brush.verticalGradient(listOf(TextSecondary, TextSecondary.copy(alpha = 0.5f)))
                                    )
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(freq, color = TextSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Presets", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.heightIn(max = 260.dp)
            ) {
                items(AudioEqualizerManager.presets, key = { it.id }) { preset ->
                    val selected = activePresetId == preset.id
                    val icon: ImageVector = when (preset.id) {
                        "custom" -> Icons.Filled.Equalizer
                        "bass" -> Icons.Filled.Speaker
                        "vocal" -> Icons.Filled.Mic
                        "treble" -> Icons.Filled.GraphicEq
                        "normal" -> Icons.Filled.SentimentSatisfied
                        "pop" -> Icons.Filled.MusicNote
                        "hiphop" -> Icons.Filled.Headphones
                        else -> Icons.Filled.Album
                    }
                    Surface(
                        onClick = {
                            if (!enabled) AudioEqualizerManager.setEnabled(context, true)
                            AudioEqualizerManager.selectPreset(context, preset)
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = if (selected) ElectricBlue.copy(alpha = 0.34f) else SapphireElevated,
                        border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlow.copy(alpha = 0.55f)),
                        modifier = Modifier.heightIn(min = 66.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = if (selected) CyanAccent else TextPrimary, modifier = Modifier.size(20.dp))
                            Text(
                                text = preset.label,
                                color = if (selected) Color.White else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

/**
 * Interactive Queue bottom sheet with animated visualizer bars + Repeat/Shuffle pill controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicQueueBottomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val queue by MusicPlayerController.queue.collectAsState()
    val currentIndex by MusicPlayerController.currentIndex.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()
    val shuffle by MusicPlayerController.shuffleEnabled.collectAsState()
    val repeat by MusicPlayerController.repeatMode.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BorderGlow) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Queue (${queue.size})", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = shuffle,
                        onClick = { MusicPlayerController.toggleShuffle() },
                        label = { Text("Shuffle", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = repeat != MusicRepeatMode.OFF,
                        onClick = { MusicPlayerController.cycleRepeatMode() },
                        label = {
                            Text(
                                when (repeat) {
                                    MusicRepeatMode.ONE -> "Repeat 1"
                                    MusicRepeatMode.ALL -> "Repeat All"
                                    MusicRepeatMode.OFF -> "Repeat"
                                },
                                fontSize = 11.sp
                            )
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            val queueCacheBadges by com.example.downloads.SmartDownloadManager.cacheBadges.collectAsState()
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(queue, key = { idx, tr -> "${idx}_${tr.id}" }) { idx, track ->
                    val isCurrent = idx == currentIndex
                    val isNextTwo = idx == currentIndex + 1 || idx == currentIndex + 2
                    Surface(
                        onClick = {
                            MusicPlayerController.playQueueIndex(context, idx)
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCurrent) ElectricBlue.copy(alpha = 0.25f) else Color.Transparent,
                        border = if (isCurrent) BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCurrent && isPlaying) {
                                LiveMiniEqualizerBars()
                                Spacer(modifier = Modifier.width(10.dp))
                            } else {
                                Text(
                                    text = "${idx + 1}",
                                    color = if (isCurrent) CyanAccent else TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    color = if (isCurrent) CyanAccent else TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        track.artist,
                                        color = TextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clickable {
                                                onDismiss()
                                                MusicPlayerController.requestOpenArtist(track.artist)
                                            }
                                    )
                                    val badge = queueCacheBadges[track.id]
                                    if (badge != null) {
                                        TrackCacheStatusPill(badge = badge)
                                    } else if (isNextTwo) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = RoyalBlueGlow.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = "Up next",
                                                color = RoyalBlueGlow,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            // Queue reorder controls (48dp touch targets)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (idx > 0) {
                                    IconButton(
                                        onClick = { MusicPlayerController.moveQueueItem(idx, idx - 1) },
                                        modifier = Modifier.testTag("queue_up_${track.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (idx < queue.lastIndex) {
                                    IconButton(
                                        onClick = { MusicPlayerController.moveQueueItem(idx, idx + 1) },
                                        modifier = Modifier.testTag("queue_down_${track.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { MusicPlayerController.removeQueueItem(idx) },
                                    modifier = Modifier.testTag("queue_remove_${track.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove from queue",
                                        tint = TextSecondary.copy(alpha = 0.8f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LiveMiniEqualizerBars() {
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val b1 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "b1")
    val b2 by transition.animateFloat(0.95f, 0.2f, infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse), label = "b2")
    val b3 by transition.animateFloat(0.3f, 0.85f, infiniteRepeatable(tween(510, easing = LinearEasing), RepeatMode.Reverse), label = "b3")
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(16.dp)
    ) {
        listOf(b1, b2, b3).forEach { h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(CyanAccent)
            )
        }
    }
}

/**
 * Lark-style Local Device Media Hub + Spotify/YouTube Music Public Link Importer.
 */
@Composable
fun LocalMediaAndImportHub(
    onPlayAudioTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember { mutableStateOf(LocalMediaScanner.hasMediaPermission(context)) }
    var subTab by remember { mutableIntStateOf(0) } // 0=Songs, 1=Videos, 2=Playlists, 3=Folders, 4=Artists
    var localAudio by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var localVideos by remember { mutableStateOf<List<LocalVideoItem>>(emptyList()) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    val playlists by ProgrammeTrackerStore.playlistsFlow.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasPermission = grants.values.any { it }
    }

    LaunchedEffect(hasPermission) {
        ProgrammeTrackerStore.ensureLoaded(context)
        if (hasPermission) {
            localAudio = LocalMediaScanner.scanAudioFiles(context)
            localVideos = LocalMediaScanner.scanVideoFiles(context)
        }
    }

    val folders: List<LocalFolderGroup> = remember(localAudio, localVideos) {
        LocalMediaScanner.groupFolders(localAudio, localVideos)
    }

    val artists = remember(localAudio) {
        localAudio.groupBy { it.artist }.entries.sortedByDescending { it.value.size }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Top Action Bar: Import Link + EQ + Queue
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { showImportDialog = true },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("music_import_link_button")
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import Link", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { showEqSheet = true },
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f)),
                modifier = Modifier.heightIn(min = 46.dp).testTag("music_eq_button")
            ) {
                Icon(Icons.Filled.Equalizer, contentDescription = "EQ", tint = CyanAccent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("EQ", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(
                onClick = { showQueueSheet = true },
                modifier = Modifier.size(46.dp).clip(CircleShape).background(SapphireElevated)
            ) {
                Icon(Icons.Filled.QueueMusic, contentDescription = "Queue", tint = TextPrimary)
            }
        }

        // Lark-style Pill Tabs: Songs | Videos | Playlists | Folders | Artists
        val labels = listOf("Songs", "Videos", "Playlists", "Folders", "Artists")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            itemsIndexed(labels) { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(18.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = Color.White,
                        containerColor = ObsidianCard,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        if (!hasPermission && subTab in listOf(0, 1, 3, 4)) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, BorderGlow),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(36.dp))
                    Text("Play Device Audio & Videos", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Grant media access to scan and play songs, music videos, and downloads stored on your phone.",
                        color = TextSecondary,
                        fontSize = 12.5.sp
                    )
                    Button(
                        onClick = { permissionLauncher.launch(LocalMediaScanner.requiredMediaPermissions()) },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                    ) {
                        Text("Allow Media Access", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 164.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (subTab) {
                    0 -> { // Songs
                        if (localAudio.isEmpty()) {
                            item { Text("No local audio files found yet.", color = TextSecondary, modifier = Modifier.padding(16.dp)) }
                        } else {
                            items(localAudio, key = { it.id }) { track ->
                                Surface(
                                    onClick = { onPlayAudioTrack(track, localAudio) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(shape = CircleShape, color = ElectricBlue.copy(alpha = 0.25f), modifier = Modifier.size(42.dp)) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(track.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(track.artist, color = TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Surface(shape = RoundedCornerShape(8.dp), color = SapphireElevated) {
                                            Text("LYRICS", color = CyanAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> { // Videos (with MV -> Audio switch)
                        if (localVideos.isEmpty()) {
                            item { Text("No local videos found yet.", color = TextSecondary, modifier = Modifier.padding(16.dp)) }
                        } else {
                            items(localVideos, key = { "vid_${it.id}" }) { vid ->
                                Surface(
                                    onClick = {
                                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(vid.contentUri, "video/*")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        try { context.startActivity(viewIntent) } catch (_: Exception) {}
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(shape = RoundedCornerShape(10.dp), color = SapphireElevated, modifier = Modifier.size(44.dp)) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Filled.Videocam, contentDescription = null, tint = CyanAccent)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(vid.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${vid.folderName} • ${vid.sizeBytes / (1024 * 1024)} MB", color = TextSecondary, fontSize = 11.sp)
                                        }
                                        IconButton(onClick = {
                                            // Play music video as audio-only inside MusicPlayerController
                                            val audioWrapper = MusicTrack(
                                                id = "local_mv_${vid.id}",
                                                source = com.example.data.model.MusicSource.YTMUSIC,
                                                title = vid.title,
                                                artist = vid.folderName,
                                                durationSec = vid.durationSec,
                                                streamUrl = vid.contentUri.toString(),
                                                subtitleText = "MV Audio Mode"
                                            )
                                            onPlayAudioTrack(audioWrapper, listOf(audioWrapper))
                                            Toast.makeText(context, "Playing video as audio", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Filled.Headphones, contentDescription = "Play as Audio", tint = CyanAccent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> { // Playlists (Custom + Imported Links)
                        if (playlists.isEmpty()) {
                            item { Text("No playlists yet. Tap Import Link above to import Spotify or YouTube Music.", color = TextSecondary, modifier = Modifier.padding(16.dp)) }
                        } else {
                            items(playlists, key = { it.id }) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text("${pl.items.size} tracks/items • ${pl.description.ifBlank { "Custom" }}", color = TextSecondary, fontSize = 11.5.sp)
                                        }
                                        Icon(Icons.Filled.PlaylistPlay, contentDescription = null, tint = CyanAccent)
                                    }
                                }
                            }
                        }
                    }
                    3 -> { // Folders
                        items(folders, key = { it.folderName }) { fg ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ObsidianCard,
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Folder, contentDescription = null, tint = CyanAccent)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(fg.folderName, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("${fg.audioCount} audio • ${fg.videoCount} video", color = TextSecondary, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                    4 -> { // Artists
                        items(artists, key = { it.key }) { (artist, tracks) ->
                            Surface(
                                onClick = { if (tracks.isNotEmpty()) onPlayAudioTrack(tracks.first(), tracks) },
                                shape = RoundedCornerShape(16.dp),
                                color = ObsidianCard,
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Person, contentDescription = null, tint = CyanAccent)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(artist, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("${tracks.size} songs", color = TextSecondary, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { if (!isImporting) showImportDialog = false },
            containerColor = ObsidianCard,
            title = { Text("Import Public Playlist Link", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste a public Spotify or YouTube Music playlist/track URL. Private library OAuth requires separate registered client credentials.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = importUrl,
                        onValueChange = { importUrl = it },
                        placeholder = { Text("https://open.spotify.com/playlist/...", color = TextSecondary, fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isImporting) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = CyanAccent, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Matching tracks...", color = CyanAccent, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isImporting && importUrl.isNotBlank(),
                    onClick = {
                        scope.launch {
                            isImporting = true
                            val res = PlaylistLinkImporter.importPublicLink(importUrl)
                            isImporting = false
                            res.onSuccess { imported ->
                                val pl = ProgrammeTrackerStore.createPlaylist(
                                    context = context,
                                    name = imported.playlistTitle,
                                    description = imported.sourceLabel
                                )
                                imported.tracks.forEach { t ->
                                    ProgrammeTrackerStore.toggleItemInPlaylist(
                                        context,
                                        pl.id,
                                        com.example.data.model.MovieSubject(
                                            id = t.id,
                                            name = t.title,
                                            poster = t.artworkUrl,
                                            description = t.artist,
                                            isTvShow = false
                                        )
                                    )
                                }
                                onPlayAudioTrack(imported.tracks.first(), imported.tracks)
                                Toast.makeText(context, "Imported ${imported.tracks.size} tracks!", Toast.LENGTH_LONG).show()
                                importUrl = ""
                                showImportDialog = false
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(enabled = !isImporting, onClick = { showImportDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showEqSheet) {
        EqualizerBottomSheet(onDismiss = { showEqSheet = false })
    }

    if (showQueueSheet) {
        MusicQueueBottomSheet(onDismiss = { showQueueSheet = false })
    }
}
