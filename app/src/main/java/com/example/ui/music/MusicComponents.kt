package com.example.ui.music

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import com.example.ui.components.PlayingEqualizerBars
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.MusicPlaylistEntity
import com.example.data.local.MusicPlaylistTrackEntity
import com.example.data.model.MusicTrack
import com.example.music.MusicPlayerController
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

val MusicAccent = CyanAccent
val MusicSurfaceDark = ObsidianDark
val MusicCardDark = ObsidianCard
const val DMXPLAY_DOWNLOAD_URL = "https://www.dmxplay.site/"

fun shareMusicTrack(context: android.content.Context, track: MusicTrack) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(
            Intent.EXTRA_TEXT,
            "Listening to ${track.title} by ${track.artist} on DMXplay\nDownload DMXplay: $DMXPLAY_DOWNLOAD_URL"
        )
    }
    context.startActivity(Intent.createChooser(send, "Share track"))
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

@Composable
fun MusicArtwork(
    url: String,
    title: String,
    modifier: Modifier = Modifier,
    cornerRadius: Int = 8,
    localSourceUri: String? = null
) {
    val context = LocalContext.current
    val resolvedLocalArt by produceState<String?>(
        initialValue = null,
        key1 = url,
        key2 = localSourceUri
    ) {
        value = when {
            url.isNotBlank() && !com.example.music.LocalMediaArtworkExtractor.isLocalSource(url) -> null
            com.example.music.LocalMediaArtworkExtractor.isLocalSource(url) ->
                com.example.music.LocalMediaArtworkExtractor.getOrExtractArtworkUri(context, url)
            com.example.music.LocalMediaArtworkExtractor.isLocalSource(localSourceUri) ->
                com.example.music.LocalMediaArtworkExtractor.getOrExtractArtworkUri(context, localSourceUri)
            else -> null
        }
    }
    val displayUrl = when {
        resolvedLocalArt != null -> resolvedLocalArt!!
        url.isNotBlank() && !com.example.music.LocalMediaArtworkExtractor.isLocalSource(url) -> url
        else -> ""
    }

    if (displayUrl.isNotBlank()) {
        AsyncImage(
            model = displayUrl,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .clip(RoundedCornerShape(cornerRadius.dp))
                .background(MusicCardDark)
        )
    } else {
        val hash = kotlin.math.abs(title.hashCode())
        val fallbackPalettes = listOf(
            listOf(ElectricBlue.copy(alpha = 0.55f), SapphireElevated, ObsidianDark),
            listOf(CyanAccent.copy(alpha = 0.45f), SapphireElevated, ObsidianDark),
            listOf(RoyalBlueGlow.copy(alpha = 0.5f), Color(0xFF0E1D3D), ObsidianDark),
            listOf(SapphireElevated, Color(0xFF16325C), ObsidianDark)
        )
        val palette = fallbackPalettes[hash % fallbackPalettes.size]
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(cornerRadius.dp))
                .background(Brush.linearGradient(palette)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = TextPrimary.copy(alpha = 0.85f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun MusicMiniPlayer(
    track: MusicTrack,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isLiked: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onToggleLike: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = GlassPillSurface,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.85f)),
        shadowElevation = 14.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicArtwork(
                    url = track.artworkUrl,
                    title = track.title,
                    modifier = Modifier.size(44.dp),
                    cornerRadius = 12,
                    localSourceUri = track.streamUrl
                )
                Spacer(modifier = Modifier.width(12.dp))
                val cacheBadges by com.example.downloads.SmartDownloadManager.cacheBadges.collectAsState()
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlayingEqualizerBars(
                            isPlaying = isPlaying,
                            color = Color.White,
                            barWidth = 2.dp,
                            maxBarHeight = 11.dp
                        )
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable { MusicPlayerController.requestOpenArtist(track.artist) }
                        )
                        TrackCacheStatusPill(badge = cacheBadges[track.id])
                    }
                }
                IconButton(onClick = onToggleLike) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isLiked) "Unlike track" else "Like track",
                        tint = if (isLiked) CyanAccent else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onTogglePlay) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            // Glowing blue-to-cyan progress indicator clipped inside rounded pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 5.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BorderGlow.copy(alpha = 0.55f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clampedProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(ElectricBlue, CyanAccent)
                            )
                        )
                )
            }
        }
    }
}

@Composable
fun MusicTrackRow(
    track: MusicTrack,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    extraMenuAction: Pair<String, () -> Unit>? = null
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrent) SapphireElevated.copy(alpha = 0.72f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicArtwork(
            url = track.artworkUrl,
            title = track.title,
            modifier = Modifier.size(48.dp),
            cornerRadius = 10,
            localSourceUri = track.streamUrl
        )
        Spacer(modifier = Modifier.width(12.dp))
        val rowCacheBadges by com.example.downloads.SmartDownloadManager.cacheBadges.collectAsState()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrent) MusicAccent else TextPrimary,
                fontSize = 15.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = track.artist,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable { MusicPlayerController.requestOpenArtist(track.artist) }
                )
                TrackCacheStatusPill(badge = rowCacheBadges[track.id])
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More",
                    tint = TextSecondary
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = ObsidianCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f))
            ) {
                DropdownMenuItem(
                    text = { Text("Add to playlist", color = TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.PlaylistAdd, null, tint = Color.White) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist(track)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Play next", color = Color.White) },
                    leadingIcon = { Icon(com.example.ui.icons.SmoothIcons.SkipNext, null, tint = Color.White) },
                    onClick = {
                        menuExpanded = false
                        MusicPlayerController.playNext(context, track)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to queue", color = TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.QueueMusic, null, tint = Color.White) },
                    onClick = {
                        menuExpanded = false
                        MusicPlayerController.addToQueue(track)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Go to Artist", color = TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.Person, null, tint = CyanAccent) },
                    onClick = {
                        menuExpanded = false
                        MusicPlayerController.requestOpenArtist(track.artist)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Download MP3 (Offline)", color = CyanAccent) },
                    leadingIcon = { Icon(Icons.Filled.Download, null, tint = CyanAccent) },
                    onClick = {
                        menuExpanded = false
                        val direct = track.streamUrl
                        val isDirectNonYt = !direct.isNullOrBlank() &&
                            direct.startsWith("http") &&
                            track.source != com.example.data.model.MusicSource.YTMUSIC &&
                            !com.example.data.network.YouTubeMediaExtractor.isYouTubeUrl(direct)
                        if (isDirectNonYt) {
                            com.example.downloads.AutoResumeDownloadManager.enqueueAudioDownload(
                                context = context,
                                track = track,
                                streamUrl = direct!!
                            )
                            android.widget.Toast.makeText(
                                context,
                                "Saving ${track.title} → Music/DMXplay",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            com.example.downloads.SmartDownloadManager.enqueueDownload(
                                context = context,
                                videoId = track.id,
                                title = track.title,
                                subtitle = track.artist,
                                thumbnailUrl = track.artworkUrl,
                                format = com.example.data.network.DownloadFormatKind.MP3_192
                            )
                            android.widget.Toast.makeText(
                                context,
                                "Queued ${track.title} (MP3) for offline download",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
                DropdownMenuItem(
                    text = { Text("Download Music Video (MP4)", color = TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.Videocam, null, tint = RoyalBlueGlow) },
                    onClick = {
                        menuExpanded = false
                        com.example.downloads.SmartDownloadManager.enqueueDownload(
                            context = context,
                            videoId = track.id,
                            title = track.title,
                            subtitle = track.artist,
                            thumbnailUrl = track.artworkUrl,
                            format = com.example.data.network.DownloadFormatKind.MP4_720
                        )
                        android.widget.Toast.makeText(
                            context,
                            "Queued ${track.title} (720p MP4) for offline download",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                )
                if (extraMenuAction != null) {
                    DropdownMenuItem(
                        text = { Text(extraMenuAction.first, color = Color(0xFFFF6B6B)) },
                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = Color(0xFFFF6B6B)) },
                        onClick = {
                            menuExpanded = false
                            extraMenuAction.second()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Share", color = Color.White) },
                    leadingIcon = { Icon(Icons.Filled.Share, null, tint = Color.White) },
                    onClick = {
                        menuExpanded = false
                        shareMusicTrack(context, track)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: MusicTrack,
    playlists: List<MusicPlaylistEntity>,
    allPlaylistTracks: List<MusicPlaylistTrackEntity>,
    onDismiss: () -> Unit,
    onCreateNew: () -> Unit
) {
    val context = LocalContext.current
    val dbTrackId = "${track.source.id}_${track.id}"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = "Add to playlist",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            ListItem(
                headlineContent = { Text("New playlist", color = TextPrimary, fontWeight = FontWeight.SemiBold) },
                leadingContent = {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ElectricBlue.copy(alpha = 0.22f))
                            .border(1.dp, BorderGlow.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Add, null, tint = CyanAccent)
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable {
                    onDismiss()
                    onCreateNew()
                }
            )
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(playlists, key = { it.id }) { pl ->
                    val tracksInPl = allPlaylistTracks.filter { it.playlistId == pl.id }
                    val alreadyIn = tracksInPl.any { it.trackId == dbTrackId }
                    ListItem(
                        headlineContent = { Text(pl.name, color = Color.White) },
                        supportingContent = { Text("${tracksInPl.size} songs", color = Color.White.copy(alpha = 0.6f)) },
                        leadingContent = {
                            MusicArtwork(
                                url = tracksInPl.firstOrNull()?.artworkUrl ?: "",
                                title = pl.name,
                                modifier = Modifier.size(44.dp),
                                cornerRadius = 12
                            )
                        },
                        trailingContent = {
                            Checkbox(
                                checked = alreadyIn,
                                onCheckedChange = {
                                    MusicPlayerController.toggleTrackInPlaylist(context, pl.id, track, alreadyIn)
                                },
                                colors = CheckboxDefaults.colors(checkedColor = MusicAccent)
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            MusicPlayerController.toggleTrackInPlaylist(context, pl.id, track, alreadyIn)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CreatePlaylistDialog(
    initialTitle: String = "",
    confirmLabel: String = "Create",
    dialogTitle: String = "New Playlist",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        shape = RoundedCornerShape(20.dp),
        title = { Text(dialogTitle, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = { Text("My Playlist", color = TextSecondary.copy(alpha = 0.7f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = CyanAccent,
                    unfocusedBorderColor = BorderGlow,
                    cursorColor = CyanAccent
                )
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White)
            ) {
                Text(confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
