package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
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
import com.example.data.model.MusicTrack
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import com.example.music.MusicPlayerController
import com.example.ui.icons.SmoothIcons
import com.example.ui.music.MusicQueueBottomSheet
import com.example.ui.theme.*
import com.example.util.MediaSourceRouter
import com.example.util.MusicCardPayload
import kotlinx.coroutines.launch

/**
 * Movie-Card-inspired landing card for music videos, mixtapes, and non-stops.
 * - Prompts "Stream Audio" or "Stream Video" EVERY time Play is tapped for online streams.
 * - Routes Download strictly to the YouTube downloader & format picker.
 * - Supports adding the whole playlist to Now Playing and opening the reorderable Queue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicCardScreen(
    payload: MusicCardPayload,
    onPlayVideo: (YouTubeSearchResult) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTrack by remember(payload.track.id) { mutableStateOf(payload.track) }
    var activeYt by remember(payload.track.id) { mutableStateOf(payload.youtubeItem) }
    var playlistTracks by remember(payload.track.id) {
        mutableStateOf(
            (listOf(payload.track) + payload.relatedTracks).distinctBy { it.id }
        )
    }
    var showStreamModePrompt by remember { mutableStateOf(false) }
    var pendingStreamTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var isLiked by remember(activeTrack.id) { mutableStateOf(false) }

    val queue by MusicPlayerController.queue.collectAsState()

    // Hydrate related playlist tracks when opened from a single item
    LaunchedEffect(activeTrack.id) {
        if (playlistTracks.size <= 2) {
            scope.launch {
                val query = "${activeTrack.artist} ${activeTrack.title}".take(60)
                val related = YouTubeMediaExtractor.searchYouTubeVideos(query, limit = 12)
                    .map { MediaSourceRouter.toMusicTrack(it) }
                if (related.isNotEmpty()) {
                    playlistTracks = (listOf(activeTrack) + payload.relatedTracks + related).distinctBy { it.id }
                }
            }
        }
    }

    val isLocalOffline = remember(activeTrack.streamUrl) {
        val u = activeTrack.streamUrl.orEmpty()
        u.startsWith("file://") || u.startsWith("content://") || u.startsWith("/")
    }

    val launchPlayFlow: (MusicTrack) -> Unit = { tr ->
        val local = tr.streamUrl.orEmpty().let {
            it.startsWith("file://") || it.startsWith("content://") || it.startsWith("/")
        }
        if (local) {
            MusicPlayerController.playTrack(context, tr, playlistTracks, payload.playlistLabel)
        } else {
            pendingStreamTrack = tr
            showStreamModePrompt = true
        }
    }

    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Blurred atmospheric backdrop matching Movie Card DNA
        AsyncImage(
            model = activeTrack.artworkUrl.ifBlank { YouTubeMediaExtractor.bestThumbnailUrl(activeTrack.id) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .blur(26.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.4f),
                            ObsidianDark.copy(alpha = 0.72f),
                            ObsidianDark
                        )
                    )
                )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            // Hero Header + Artwork
            item(key = "music_card_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("music_card_back")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ElectricBlue.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = payload.playlistLabel.uppercase(),
                                color = CyanAccent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Widescreen hero thumbnail card
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f)),
                        shadowElevation = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = activeTrack.artworkUrl.ifBlank {
                                    YouTubeMediaExtractor.bestThumbnailUrl(activeTrack.id)
                                },
                                contentDescription = activeTrack.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                                        )
                                    )
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.68f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = if (isLocalOffline) "OFFLINE" else "VIDEO POOL • YT",
                                    color = CyanAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(
                        text = activeTrack.title,
                        color = TextPrimary,
                        fontSize = 23.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = listOf(
                            activeTrack.artist,
                            activeTrack.subtitleText.orEmpty().ifBlank { activeTrack.album }
                        ).filter { it.isNotBlank() }.joinToString(" • "),
                        color = TextSecondary,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Primary pill Play button + YouTube-exclusive Download button (matches Movie Card)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { launchPlayFlow(activeTrack) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("music_card_play_button")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isLocalOffline) "Play Offline" else "Play Now",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Icon(
                                    imageVector = SmoothIcons.Play,
                                    contentDescription = "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                val ytUrl = activeYt?.url
                                    ?: "https://www.youtube.com/watch?v=${activeTrack.id}"
                                val routed = MediaSourceRouter.requestYouTubeDownload(
                                    id = activeTrack.id,
                                    title = activeTrack.title,
                                    subtitle = activeTrack.artist,
                                    url = ytUrl,
                                    thumbnailUrl = activeTrack.artworkUrl,
                                    source = activeTrack.source
                                )
                                if (!routed) {
                                    Toast.makeText(context, "Download is only available for YouTube sources", Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = CircleShape,
                            color = SapphireElevated,
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("music_card_download_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = "Download via YouTube Downloader",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Quick Actions Row: Like, Add Playlist to Now Playing, Queue, Share
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MusicCardQuickAction(
                            icon = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            label = if (isLiked) "Liked" else "Like",
                            tint = if (isLiked) Color(0xFFFF5C8A) else TextPrimary,
                            modifier = Modifier.weight(1f).testTag("music_card_like"),
                            onClick = {
                                isLiked = !isLiked
                                MusicPlayerController.toggleLike(context, activeTrack, !isLiked)
                            }
                        )
                        MusicCardQuickAction(
                            icon = Icons.Filled.PlaylistAdd,
                            label = "Add All",
                            tint = CyanAccent,
                            modifier = Modifier.weight(1f).testTag("music_card_add_playlist"),
                            onClick = {
                                val added = MusicPlayerController.addPlaylistToQueue(
                                    context = context,
                                    tracks = playlistTracks,
                                    fromLabel = payload.playlistLabel
                                )
                                val msg = if (added > 0) "Added $added tracks to Now Playing"
                                else "Playlist is already in Now Playing"
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        )
                        MusicCardQuickAction(
                            icon = Icons.Filled.QueueMusic,
                            label = "Queue (${queue.size})",
                            tint = TextPrimary,
                            modifier = Modifier.weight(1f).testTag("music_card_queue"),
                            onClick = { showQueueSheet = true }
                        )
                        MusicCardQuickAction(
                            icon = Icons.Filled.Share,
                            label = "Share",
                            tint = TextPrimary,
                            modifier = Modifier.weight(1f).testTag("music_card_share"),
                            onClick = {
                                val link = activeYt?.url ?: "https://www.youtube.com/watch?v=${activeTrack.id}"
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "${activeTrack.title} — ${activeTrack.artist}\n$link")
                                }
                                runCatching { context.startActivity(Intent.createChooser(send, "Share Track")) }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Playlist & Up Next",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${playlistTracks.size} tracks",
                            color = CyanAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            // Related / Playlist Track Rows
            itemsIndexed(playlistTracks, key = { idx, tr -> "mc_${idx}_${tr.id}" }) { idx, tr ->
                val isSelected = tr.id == activeTrack.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) ElectricBlue.copy(alpha = 0.22f) else ObsidianCard)
                        .clickable {
                            activeTrack = tr
                            activeYt = payload.relatedYouTubeItems.firstOrNull { it.videoId == tr.id }
                            launchPlayFlow(tr)
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = tr.artworkUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(tr.id) },
                        contentDescription = tr.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 76.dp, height = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SapphireElevated)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr.title,
                            color = if (isSelected) CyanAccent else TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tr.artist,
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            MusicPlayerController.playNext(context, tr)
                            Toast.makeText(context, "Playing next: ${tr.title}", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("mc_play_next_${tr.id}")
                    ) {
                        Icon(Icons.Filled.PlaylistPlay, contentDescription = "Play next", tint = TextSecondary)
                    }
                    IconButton(
                        onClick = {
                            MediaSourceRouter.requestYouTubeDownload(
                                id = tr.id,
                                title = tr.title,
                                subtitle = tr.artist,
                                url = "https://www.youtube.com/watch?v=${tr.id}",
                                thumbnailUrl = tr.artworkUrl,
                                source = tr.source
                            )
                        },
                        modifier = Modifier.testTag("mc_dl_${tr.id}")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = "Download", tint = CyanAccent, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    // Stream Audio vs Stream Video prompt shown EVERY time Play is tapped online
    if (showStreamModePrompt && pendingStreamTrack != null) {
        val chosen = pendingStreamTrack!!
        ModalBottomSheet(
            onDismissRequest = { showStreamModePrompt = false },
            containerColor = ObsidianCard,
            dragHandle = { BottomSheetDefaults.DragHandle(color = BorderGlow) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "How would you like to stream?",
                    color = TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = chosen.title,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        onClick = {
                            showStreamModePrompt = false
                            MusicPlayerController.playTrack(context, chosen, playlistTracks, payload.playlistLabel)
                            Toast.makeText(context, "Streaming Audio", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = SapphireElevated,
                        border = BorderStroke(1.5.dp, CyanAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(104.dp)
                            .testTag("music_mode_audio")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Filled.Headphones, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(30.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Stream Audio", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("Background + Queue", color = TextSecondary, fontSize = 11.sp)
                        }
                    }

                    Surface(
                        onClick = {
                            showStreamModePrompt = false
                            val ytItem = activeYt?.takeIf { it.videoId == chosen.id } ?: YouTubeSearchResult(
                                videoId = chosen.id,
                                title = chosen.title,
                                channel = chosen.artist,
                                thumbnailUrl = chosen.artworkUrl,
                                url = "https://www.youtube.com/watch?v=${chosen.id}"
                            )
                            onPlayVideo(ytItem)
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = SapphireElevated,
                        border = BorderStroke(1.5.dp, RoyalBlueGlow.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(104.dp)
                            .testTag("music_mode_video")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Filled.OndemandVideo, contentDescription = null, tint = RoyalBlueGlow, modifier = Modifier.size(30.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Stream Video", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("Full HD Music Video", color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showQueueSheet) {
        MusicQueueBottomSheet(onDismiss = { showQueueSheet = false })
    }
}

@Composable
private fun MusicCardQuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.35f)),
        modifier = modifier.heightIn(min = 58.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = TextPrimary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
