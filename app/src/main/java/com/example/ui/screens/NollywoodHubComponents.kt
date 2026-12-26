package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.network.NollywoodEpisodeItem
import com.example.data.network.NollywoodSeriesGroup
import com.example.data.network.NollywoodSynopsisResult
import com.example.data.network.NollywoodYouTubeService
import com.example.data.preferences.PreferencesManager
import com.example.downloads.SmartDownloadManager
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Blue-cyan DMXplay Home section for official Nollywood YouTube movies & series.
 * Shown automatically for African regions or users who enable "Prefer Nollywood".
 */
@Composable
fun NollywoodHomeShelf(
    onWatchEpisode: (NollywoodEpisodeItem) -> Unit,
    onOpenAiKeyPage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember(context) { PreferencesManager(context) }
    var visibilityTick by remember { mutableIntStateOf(0) }
    val shouldShow = remember(visibilityTick) { prefs.shouldShowNollywoodOnHome() }

    if (!shouldShow) return

    var selectedChannelId by remember { mutableStateOf("all") }
    var groups by remember { mutableStateOf<List<NollywoodSeriesGroup>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var activeDetailGroup by remember { mutableStateOf<NollywoodSeriesGroup?>(null) }

    LaunchedEffect(selectedChannelId) {
        isLoading = true
        groups = NollywoodYouTubeService.fetchNollywoodGroups(
            channelFilterId = selectedChannelId.takeIf { it != "all" }
        )
        isLoading = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 6.dp)
            .testTag("nollywood_home_shelf")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Nollywood Cinema",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Official YouTube Movies & Series",
                    color = CyanAccent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            TextButton(
                onClick = {
                    prefs.preferNollywoodMode = "hide"
                    visibilityTick++
                    Toast.makeText(context, "Hidden Nollywood shelf (re-enable in Settings)", Toast.LENGTH_SHORT).show()
                }
            ) {
                Text("Hide", color = TextSecondary, fontSize = 11.5.sp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Official provider filter chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedChannelId == "all",
                    onClick = { selectedChannelId = "all" },
                    label = { Text("All Official", fontSize = 11.5.sp) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
            items(NollywoodYouTubeService.OFFICIAL_CHANNELS.take(3), key = { it.id }) { ch ->
                FilterChip(
                    selected = selectedChannelId == ch.id,
                    onClick = { selectedChannelId = ch.id },
                    label = { Text(ch.label, fontSize = 11.5.sp) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isLoading) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(4) {
                    Box(
                        modifier = Modifier
                            .size(width = 212.dp, height = 148.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .shimmerEffect()
                    )
                }
            }
        } else if (groups.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(groups, key = { it.groupId }) { group ->
                    NollywoodMovieCard(
                        group = group,
                        onClick = { activeDetailGroup = group }
                    )
                }
            }
        }
    }

    activeDetailGroup?.let { group ->
        NollywoodDetailModal(
            group = group,
            onWatchEpisode = { ep ->
                activeDetailGroup = null
                onWatchEpisode(ep)
            },
            onOpenAiKeyPage = {
                activeDetailGroup = null
                onOpenAiKeyPage()
            },
            onDismiss = { activeDetailGroup = null }
        )
    }
}

@Composable
private fun NollywoodMovieCard(
    group: NollywoodSeriesGroup,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumbUrl by remember(group.groupId) { mutableStateOf(group.highResThumbnailUrl) }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.72f)),
        modifier = Modifier
            .width(216.dp)
            .testTag("nollywood_card_${group.groupId}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .background(SapphireElevated)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(thumbUrl)
                        .crossfade(true)
                        .listener(
                            onError = { _, _ ->
                                if (thumbUrl != group.fallbackThumbnailUrl) {
                                    thumbUrl = group.fallbackThumbnailUrl
                                }
                            }
                        )
                        .build(),
                    contentDescription = group.title,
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
                // Borderless floating Play icon
                Icon(
                    imageVector = SmoothIcons.Play,
                    contentDescription = "Play ${group.title}",
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .size(30.dp)
                        .align(Alignment.Center)
                )
                if (group.isSeries) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ElectricBlue.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "SERIES • ${group.episodes.size} ${if (group.episodes.size == 1) "PART" else "PARTS"}",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = group.title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = group.channelName,
                    color = CyanAccent,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NollywoodDetailModal(
    group: NollywoodSeriesGroup,
    onWatchEpisode: (NollywoodEpisodeItem) -> Unit,
    onOpenAiKeyPage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedEp by remember(group.groupId) { mutableStateOf(group.primaryEpisode) }
    var thumbUrl by remember(selectedEp.videoId) { mutableStateOf(selectedEp.highResThumbnailUrl) }
    var synopsisResult by remember(selectedEp.videoId) { mutableStateOf<NollywoodSynopsisResult?>(null) }
    var isSynopsisLoading by remember(selectedEp.videoId) { mutableStateOf(true) }
    var showFormatPicker by remember { mutableStateOf(false) }

    val loadSynopsis: (Boolean) -> Unit = { force ->
        scope.launch {
            isSynopsisLoading = true
            synopsisResult = NollywoodYouTubeService.getOrGenerateAiSynopsis(context, selectedEp, force)
            isSynopsisLoading = false
        }
    }

    LaunchedEffect(selectedEp.videoId) {
        loadSynopsis(false)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianDark,
        scrimColor = Color.Black.copy(alpha = 0.7f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(SapphireElevated)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbUrl)
                            .crossfade(true)
                            .listener(
                                onError = { _, _ ->
                                    if (thumbUrl != selectedEp.fallbackThumbnailUrl) {
                                        thumbUrl = selectedEp.fallbackThumbnailUrl
                                    }
                                }
                            )
                            .build(),
                        contentDescription = selectedEp.rawTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, ObsidianDark.copy(alpha = 0.85f))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp)
                    ) {
                        Surface(shape = RoundedCornerShape(50), color = ElectricBlue.copy(alpha = 0.9f)) {
                            Text(
                                text = selectedEp.channelName,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = group.title,
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Watch Now + Download Pill Actions
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onWatchEpisode(selectedEp) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(SmoothIcons.Play, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (group.isSeries) "Watch Part ${selectedEp.partNumber}" else "Watch Now",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = { showFormatPicker = true },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.7f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Download, null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download", color = CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // AI Synopsis Blockquote generated from description + comments
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SapphireElevated,
                    border = BorderStroke(1.dp, BorderGlow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI Synopsis", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ElectricBlue.copy(alpha = 0.22f),
                                modifier = Modifier.clickable(onClick = onOpenAiKeyPage)
                            ) {
                                Text(
                                    text = synopsisResult?.sourceLabel ?: "Gemini AI",
                                    color = CyanAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            IconButton(onClick = { loadSynopsis(true) }) {
                                Icon(Icons.Filled.Refresh, "Regenerate synopsis", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (isSynopsisLoading) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Text("Reading video details & comments…", color = TextSecondary, fontSize = 12.5.sp)
                            }
                        } else {
                            Text(
                                text = synopsisResult?.synopsis ?: "Synopsis unavailable right now. Tap refresh to generate with Gemini.",
                                color = TextPrimary.copy(alpha = 0.92f),
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }
            }

            // Series Parts / Episodes Selector
            if (group.episodes.size > 1) {
                item {
                    Text(
                        text = "Parts & Episodes (${group.episodes.size})",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(group.episodes, key = { it.videoId }) { ep ->
                    val isSelected = ep.videoId == selectedEp.videoId
                    Surface(
                        onClick = { selectedEp = ep },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) ElectricBlue.copy(alpha = 0.26f) else ObsidianCard,
                        border = BorderStroke(1.dp, if (isSelected) CyanAccent else BorderGlow.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = ep.fallbackThumbnailUrl,
                                contentDescription = ep.rawTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 86.dp, height = 50.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Part ${ep.partNumber}",
                                    color = if (isSelected) CyanAccent else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = ep.rawTitle,
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onWatchEpisode(ep) }) {
                                Icon(SmoothIcons.Play, "Play Part ${ep.partNumber}", tint = CyanAccent)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFormatPicker) {
        MediaFormatPickerSheet(
            title = selectedEp.rawTitle,
            subtitle = selectedEp.channelName,
            thumbnailUrl = selectedEp.fallbackThumbnailUrl,
            onSelectFormat = { fmt ->
                SmartDownloadManager.enqueueDownload(
                    context = context,
                    videoId = selectedEp.videoId,
                    title = selectedEp.rawTitle,
                    subtitle = selectedEp.channelName,
                    sourceUrl = selectedEp.watchUrl,
                    thumbnailUrl = selectedEp.fallbackThumbnailUrl,
                    format = fmt
                )
                Toast.makeText(context, "Queued ${selectedEp.rawTitle} (${fmt.label})", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showFormatPicker = false }
        )
    }
}
