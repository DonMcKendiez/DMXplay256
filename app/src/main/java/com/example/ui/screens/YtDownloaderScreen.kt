package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.DownloadFormatKind
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import com.example.data.preferences.PreferencesManager
import com.example.downloads.SmartDownloadItem
import com.example.downloads.SmartDownloadManager
import com.example.downloads.SmartDownloadStatus
import com.example.music.MusicPlayerController
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private val SNAPTUBE_CATEGORIES = listOf(
    "Trending" to "trending music videos 2025",
    "Music" to "official music video afrobeats pop",
    "Nollywood" to "latest nollywood full movie 2025",
    "Afrobeats" to "latest afrobeats songs official video",
    "Trailers" to "official movie trailer 4k",
    "Shorts" to "viral music shorts remix"
)

/**
 * Reusable frosted blue format/quality picker sheet used across the Downloader tab,
 * Music Full Player, Track rows, and Artist pages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaFormatPickerSheet(
    title: String,
    subtitle: String,
    thumbnailUrl: String,
    onSelectFormat: (DownloadFormatKind) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SapphireElevated)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = CyanAccent,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = BorderGlow.copy(alpha = 0.6f))

            Text(
                text = "Audio (Offline Music)",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            FormatOptionGrid(
                options = DownloadFormatKind.entries.filter { it.isAudio },
                onSelect = {
                    onSelectFormat(it)
                    onDismiss()
                }
            )

            Text(
                text = "Video (Music Video / Movie)",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            FormatOptionGrid(
                options = DownloadFormatKind.entries.filter { !it.isAudio },
                onSelect = {
                    onSelectFormat(it)
                    onDismiss()
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun FormatOptionGrid(
    options: List<DownloadFormatKind>,
    onSelect: (DownloadFormatKind) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { opt ->
                    Surface(
                        onClick = { onSelect(opt) },
                        shape = RoundedCornerShape(16.dp),
                        color = SapphireElevated,
                        border = BorderStroke(1.dp, if (opt.isAudio) CyanAccent.copy(alpha = 0.4f) else RoyalBlueGlow.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("format_${opt.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (opt.isAudio) Icons.Filled.MusicNote else Icons.Filled.Videocam,
                                contentDescription = null,
                                tint = if (opt.isAudio) CyanAccent else RoyalBlueGlow,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = opt.label,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun YtDownloaderScreen(
    onOpenOfflineDownloads: () -> Unit = {},
    onPlayOfflineVideo: (File) -> Unit = {},
    onBack: (() -> Unit)? = null,
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { PreferencesManager(context) }

    var activeSection by remember { mutableIntStateOf(0) } // 0 = Discover, 1 = Transfers
    var searchText by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SNAPTUBE_CATEGORIES.first().first) }
    var results by remember { mutableStateOf<List<YouTubeSearchResult>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var detectedClipUrl by remember { mutableStateOf<String?>(null) }
    var selectedForDownload by remember { mutableStateOf<YouTubeSearchResult?>(null) }
    var showEndpointsDialog by remember { mutableStateOf(false) }
    var endpointsTick by remember { mutableIntStateOf(0) }

    val downloads by SmartDownloadManager.downloads.collectAsState()
    val activeCount = remember(downloads) {
        downloads.count {
            it.status == SmartDownloadStatus.QUEUED ||
                it.status == SmartDownloadStatus.RESOLVING ||
                it.status == SmartDownloadStatus.DOWNLOADING ||
                it.status == SmartDownloadStatus.RETRYING
        }
    }
    val hasExtractor = remember(endpointsTick) {
        YouTubeMediaExtractor.hasAnyExtractorConfigured(context)
    }

    if (onBack != null) {
        BackHandler(enabled = activeSection == 1) { activeSection = 0 }
    }

    val runSearch: (String) -> Unit = { q ->
        val clean = q.trim()
        if (clean.isNotBlank()) {
            focusManager.clearFocus()
            suggestions = emptyList()
            val directId = YouTubeMediaExtractor.extractVideoId(clean)
            if (YouTubeMediaExtractor.isYouTubeUrl(clean) && directId != null) {
                selectedForDownload = YouTubeSearchResult(
                    videoId = directId,
                    title = "YouTube Media ($directId)",
                    channel = "Direct Link",
                    thumbnailUrl = YouTubeMediaExtractor.bestThumbnailUrl(directId),
                    url = clean
                )
            } else {
                scope.launch {
                    isLoading = true
                    results = YouTubeMediaExtractor.searchYouTubeVideos(clean, limit = 20)
                    isLoading = false
                }
            }
        }
    }

    // Detect YouTube link on clipboard once on entry
    LaunchedEffect(Unit) {
        val clip = clipboard.getText()?.text?.trim().orEmpty()
        if (clip.isNotBlank() && YouTubeMediaExtractor.isYouTubeUrl(clip)) {
            detectedClipUrl = clip
        }
        isLoading = true
        results = YouTubeMediaExtractor.searchYouTubeVideos(SNAPTUBE_CATEGORIES.first().second, limit = 18)
        isLoading = false
    }

    // Debounced live suggestions
    LaunchedEffect(searchText) {
        val q = searchText.trim()
        if (q.length < 2 || YouTubeMediaExtractor.isYouTubeUrl(q)) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(260L)
        suggestions = YouTubeMediaExtractor.searchSuggestions(q)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1D42), ObsidianDark, Color(0xFF040812)))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (embedded) Modifier else Modifier.statusBarsPadding())
        ) {
            if (embedded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (hasExtractor) "Cobalt + yt-dlp Ready" else "Configure API Endpoints",
                        color = if (hasExtractor) CyanAccent else AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(
                        onClick = { showEndpointsDialog = true },
                        modifier = Modifier.testTag("downloader_endpoints_button")
                    ) {
                        Icon(Icons.Filled.Tune, "Downloader API Settings", tint = CyanAccent)
                    }
                }
            } else {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Filled.ArrowBack, "Back", tint = TextPrimary)
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DMX Downloader",
                            color = TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (hasExtractor) "Cobalt + yt-dlp Ready" else "Configure API Endpoints",
                            color = if (hasExtractor) CyanAccent else AccentAmber,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    IconButton(
                        onClick = { showEndpointsDialog = true },
                        modifier = Modifier.testTag("downloader_endpoints_button")
                    ) {
                        Icon(Icons.Filled.Tune, "Downloader API Settings", tint = CyanAccent)
                    }
                    IconButton(onClick = onOpenOfflineDownloads) {
                        Icon(Icons.Filled.FolderOpen, "Offline Library", tint = TextPrimary)
                    }
                }
            }

            // Section pills: Discover | Transfers Queue
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    0 to "Search & Paste",
                    1 to if (activeCount > 0) "Queue ($activeCount active)" else "Queue (${downloads.size})"
                ).forEach { (idx, label) ->
                    val selected = activeSection == idx
                    Surface(
                        onClick = { activeSection = idx },
                        shape = RoundedCornerShape(50),
                        color = if (selected) ElectricBlue else ObsidianCard,
                        border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlow),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("downloader_tab_$idx")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (activeSection == 0) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .align(Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 148.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Snaptube-style blue search/paste bar
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = SapphireElevated,
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Search, null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                TextField(
                                    value = searchText,
                                    onValueChange = { searchText = it },
                                    placeholder = {
                                        Text(
                                            "Search YouTube or paste link…",
                                            color = TextSecondary,
                                            fontSize = 13.5.sp
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { runSearch(searchText) }),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        cursorColor = CyanAccent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("downloader_search_input")
                                )
                                if (searchText.isNotBlank()) {
                                    IconButton(onClick = { searchText = ""; suggestions = emptyList() }) {
                                        Icon(Icons.Filled.Close, "Clear", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        val clip = clipboard.getText()?.text?.trim().orEmpty()
                                        if (clip.isNotBlank()) {
                                            searchText = clip
                                            runSearch(clip)
                                        } else {
                                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ) {
                                    Icon(Icons.Filled.ContentPaste, "Paste link", tint = CyanAccent)
                                }
                            }
                        }
                    }

                    // Live Suggestions
                    if (suggestions.isNotEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = ObsidianCard,
                                border = BorderStroke(1.dp, BorderGlow),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    suggestions.take(5).forEach { s ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clickable {
                                                    searchText = s
                                                    runSearch(s)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.NorthWest, null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(s, color = TextPrimary, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Clipboard Auto-Detect Banner
                    detectedClipUrl?.let { clipUrl ->
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = ElectricBlue.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runSearch(clipUrl)
                                        detectedClipUrl = null
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Link, null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("YouTube link copied", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text(clipUrl, color = TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    TextButton(onClick = {
                                        runSearch(clipUrl)
                                        detectedClipUrl = null
                                    }) {
                                        Text("Grab", color = CyanAccent, fontWeight = FontWeight.Bold)
                                    }
                                    IconButton(onClick = { detectedClipUrl = null }) {
                                        Icon(Icons.Filled.Close, "Dismiss", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Endpoint Notice if neither Cobalt nor yt-dlp configured yet
                    if (!hasExtractor) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = SapphireElevated.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showEndpointsDialog = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.CloudSync, null, tint = AccentAmber, modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Connect Cobalt / yt-dlp API", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Tap to enter your self-hosted cobalt-youtube or yt-dlp API URL for instant MP3 & MP4 downloads.",
                                            color = TextSecondary,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    Icon(Icons.Filled.ChevronRight, null, tint = AccentAmber)
                                }
                            }
                        }
                    }

                    // Snaptube-style category chips
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SNAPTUBE_CATEGORIES) { (label, query) ->
                                val active = selectedCategory == label
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        selectedCategory = label
                                        runSearch(query)
                                    },
                                    label = { Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ElectricBlue,
                                        selectedLabelColor = Color.White,
                                        containerColor = ObsidianCard,
                                        labelColor = TextSecondary
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    if (isLoading) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = CyanAccent)
                            }
                        }
                    } else if (results.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Search or pick a category above to browse videos.", color = TextSecondary, fontSize = 13.5.sp)
                            }
                        }
                    } else {
                        items(results, key = { it.videoId }) { item ->
                            DownloaderResultCard(
                                item = item,
                                onPlay = {
                                    MusicPlayerController.playTrack(
                                        context = context,
                                        track = MusicTrack(
                                            id = item.videoId,
                                            source = MusicSource.YTMUSIC,
                                            title = item.title,
                                            artist = item.channel,
                                            artworkUrl = item.thumbnailUrl
                                        ),
                                        queueList = listOf(
                                            MusicTrack(
                                                id = item.videoId,
                                                source = MusicSource.YTMUSIC,
                                                title = item.title,
                                                artist = item.channel,
                                                artworkUrl = item.thumbnailUrl
                                            )
                                        ),
                                        fromLabel = "DMX Downloader"
                                    )
                                },
                                onDownload = { selectedForDownload = item }
                            )
                        }
                    }
                }
            } else {
                // Transfers Queue Tab
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .align(Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 148.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (downloads.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 64.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.DownloadForOffline, null, tint = CyanAccent.copy(alpha = 0.65f), modifier = Modifier.size(56.dp))
                                Text("No downloads yet", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("Pick any video or song from Search & Paste to save MP3 or MP4 offline.", color = TextSecondary, fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(downloads, key = { it.id }) { dl ->
                            DownloadQueueCard(
                                item = dl,
                                onRetry = { SmartDownloadManager.retryDownload(context, dl.id) },
                                onDelete = { SmartDownloadManager.removeDownload(dl.id, deleteFile = true) },
                                onOpen = {
                                    val file = File(dl.outputPath)
                                    if (!file.exists()) {
                                        Toast.makeText(context, "File not found on disk", Toast.LENGTH_SHORT).show()
                                    } else if (dl.format.isAudio) {
                                        val tr = MusicTrack(
                                            id = dl.videoId,
                                            source = MusicSource.YTMUSIC,
                                            title = dl.title,
                                            artist = dl.subtitle,
                                            artworkUrl = dl.thumbnailUrl,
                                            streamUrl = "file://${file.absolutePath}"
                                        )
                                        MusicPlayerController.playTrack(context, tr, listOf(tr), "Offline Downloads")
                                    } else {
                                        com.example.ads.StartIoAdManager.showInterstitialIfReady(
                                            context = context,
                                            isPremium = com.example.data.preferences.PreferencesManager(context).isPremiumUnlocked(),
                                            reason = "open_downloaded_video"
                                        ) {
                                            onPlayOfflineVideo(file)
                                        }
                                    }
                                },
                                onShare = {
                                    val file = File(dl.outputPath)
                                    if (file.exists()) {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = if (dl.format.isAudio) "audio/*" else "video/*"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Share ${dl.title}"))
                                        }
                                    }
                                },
                                onConfigure = { showEndpointsDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    selectedForDownload?.let { target ->
        MediaFormatPickerSheet(
            title = target.title,
            subtitle = target.channel.ifBlank { "YouTube Media" },
            thumbnailUrl = target.thumbnailUrl,
            onSelectFormat = { fmt ->
                SmartDownloadManager.enqueueDownload(
                    context = context,
                    videoId = target.videoId,
                    title = target.title,
                    subtitle = target.channel,
                    sourceUrl = target.url,
                    thumbnailUrl = target.thumbnailUrl,
                    format = fmt
                )
                activeSection = 1
                Toast.makeText(context, "Added ${fmt.label} to Queue", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { selectedForDownload = null }
        )
    }

    if (showEndpointsDialog) {
        var cobaltText by remember { mutableStateOf(prefs.customCobaltApiUrl) }
        var ytdlpText by remember { mutableStateOf(prefs.customYtdlpApiUrl) }
        var isTesting by remember { mutableStateOf(false) }
        var testStatus by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showEndpointsDialog = false },
            containerColor = SapphireElevated,
            title = {
                Text("Downloader API Endpoints", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Connect your self-hosted DonMcKendiez/cobalt-youtube (primary) and youtube-downloader-ytdlp-api (fallback) URLs.",
                        color = TextSecondary,
                        fontSize = 12.5.sp
                    )
                    OutlinedTextField(
                        value = cobaltText,
                        onValueChange = { cobaltText = it; testStatus = null },
                        label = { Text("Cobalt API URL (Primary)") },
                        placeholder = { Text("https://cobalt.yourdomain.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ytdlpText,
                        onValueChange = { ytdlpText = it; testStatus = null },
                        label = { Text("yt-dlp API URL (Fallback)") },
                        placeholder = { Text("https://ytdlp.yourdomain.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        enabled = !isTesting && (cobaltText.isNotBlank() || ytdlpText.isNotBlank()),
                        onClick = {
                            scope.launch {
                                isTesting = true
                                val parts = mutableListOf<String>()
                                if (cobaltText.isNotBlank()) {
                                    val (_, msg) = YouTubeMediaExtractor.testExtractorEndpoint(cobaltText)
                                    parts.add("Cobalt: $msg")
                                }
                                if (ytdlpText.isNotBlank()) {
                                    val (_, msg) = YouTubeMediaExtractor.testExtractorEndpoint(ytdlpText)
                                    parts.add("yt-dlp: $msg")
                                }
                                testStatus = parts.joinToString("\n")
                                isTesting = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanAccent)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(if (isTesting) "Testing…" else "Test Connection", color = CyanAccent)
                    }
                    if (!testStatus.isNullOrBlank()) {
                        Text(
                            text = testStatus ?: "",
                            color = TextPrimary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        prefs.customCobaltApiUrl = cobaltText
                        prefs.customYtdlpApiUrl = ytdlpText
                        endpointsTick++
                        showEndpointsDialog = false
                        Toast.makeText(context, "Downloader endpoints saved", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndpointsDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun DownloaderResultCard(
    item: YouTubeSearchResult,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onDownload)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 118.dp, height = 70.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SapphireElevated)
                    .clickable(onClick = onPlay)
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Borderless floating Play icon matching DMXplay style
                Icon(
                    imageVector = SmoothIcons.Play,
                    contentDescription = "Preview ${item.title}",
                    tint = Color.White.copy(alpha = 0.94f),
                    modifier = Modifier
                        .size(28.dp)
                        .align(Alignment.Center)
                )
                if (item.durationText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = item.durationText,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = listOf(item.channel, item.viewCountText).filter { it.isNotBlank() }.joinToString(" • "),
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDownload,
                modifier = Modifier.testTag("download_result_${item.videoId}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Download ${item.title}",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadQueueCard(
    item: SmartDownloadItem,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onConfigure: () -> Unit
) {
    val accent = when (item.status) {
        SmartDownloadStatus.COMPLETED -> Color(0xFF10B981)
        SmartDownloadStatus.FAILED -> Color(0xFFEF4444)
        SmartDownloadStatus.CONFIG_REQUIRED -> AccentAmber
        else -> CyanAccent
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SapphireElevated)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = buildString {
                            append(item.format.label)
                            if (item.engineLabel.isNotBlank()) append(" • ${item.engineLabel}")
                        },
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, "Remove", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }

            if (item.status == SmartDownloadStatus.DOWNLOADING || item.status == SmartDownloadStatus.RESOLVING || item.status == SmartDownloadStatus.RETRYING) {
                LinearProgressIndicator(
                    progress = { (item.progress / 100f).coerceIn(0.02f, 1f) },
                    color = CyanAccent,
                    trackColor = SapphireElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                )
                Text(
                    text = when (item.status) {
                        SmartDownloadStatus.RESOLVING -> "Resolving via Cobalt / yt-dlp…"
                        SmartDownloadStatus.RETRYING -> item.errorMessage.ifBlank { "Retrying download…" }
                        else -> "${item.progress}% • ${formatBytes(item.downloadedBytes)}" +
                            if (item.totalBytes > 0L) " / ${formatBytes(item.totalBytes)}" else ""
                    },
                    color = TextSecondary,
                    fontSize = 11.5.sp
                )
            } else if (item.errorMessage.isNotBlank()) {
                Text(item.errorMessage, color = accent, fontSize = 11.5.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (item.status) {
                    SmartDownloadStatus.COMPLETED -> {
                        Button(
                            onClick = onOpen,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(SmoothIcons.Play, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play Offline", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onShare, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share", fontSize = 12.5.sp)
                        }
                    }
                    SmartDownloadStatus.CONFIG_REQUIRED -> {
                        Button(
                            onClick = onConfigure,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Set API URL", color = ObsidianDark, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                    SmartDownloadStatus.FAILED -> {
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) "%.1f MB".format(mb) else "${bytes / 1024} KB"
}
