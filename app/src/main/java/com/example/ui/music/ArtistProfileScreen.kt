package com.example.ui.music

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ai.UnifiedAiService
import com.example.data.model.MusicPlaylist
import com.example.data.model.MusicTrack
import com.example.data.network.DownloadFormatKind
import com.example.data.network.YtMusicNetworkClient
import com.example.downloads.SmartDownloadManager
import com.example.downloads.TrackCacheBadge
import com.example.downloads.TrackCacheState
import com.example.music.MusicPlayerController
import com.example.ui.icons.SmoothIcons
import com.example.ui.screens.MediaFormatPickerSheet
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale

private object ArtistBioCache {
    private fun cacheFile(context: Context) = File(context.cacheDir, "dmx_artist_bios.json")

    private fun key(name: String) = name.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")

    fun load(context: Context, artistName: String): Pair<String, String>? = runCatching {
        val f = cacheFile(context)
        if (!f.exists()) return@runCatching null
        val root = JSONObject(f.readText())
        val entry = root.optJSONObject(key(artistName)) ?: return@runCatching null
        val text = entry.optString("bio", "").takeIf { it.isNotBlank() } ?: return@runCatching null
        val source = entry.optString("source", "Gemini AI")
        text to source
    }.getOrNull()

    fun save(context: Context, artistName: String, bio: String, source: String) = runCatching {
        val f = cacheFile(context)
        val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
        root.put(
            key(artistName),
            JSONObject().put("bio", bio).put("source", source).put("ts", System.currentTimeMillis())
        )
        f.writeText(root.toString())
    }
}

/**
 * Reusable compact cache/offline indicator chip shown across Track rows, Queue, and Artist lists.
 */
@Composable
fun TrackCacheStatusPill(
    badge: TrackCacheBadge?,
    modifier: Modifier = Modifier
) {
    if (badge == null || badge.state == TrackCacheState.NONE) return
    val (label, color) = when (badge.state) {
        TrackCacheState.SAVED_OFFLINE -> "Offline" to Color(0xFF10B981)
        TrackCacheState.CACHED -> "Cached" to CyanAccent
        TrackCacheState.CACHING -> (if (badge.progress > 0) "${badge.progress}%" else "Caching") to RoyalBlueGlow
        TrackCacheState.RETRYING -> "Retry ${badge.attempt}" to AccentAmber
        TrackCacheState.FAILED -> "Skip" to Color(0xFFEF4444)
        TrackCacheState.NONE -> return
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(0.8.dp, color.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * YouTube Music mobile-inspired Artist screen styled in DMXplay's deep sapphire & cyan glass aesthetic:
 * - Full-bleed edge-to-edge portrait hero art dissolving into sapphire backdrop
 * - Action row: frosted glass Subscribe pill, Artist Radio icon, large Electric Blue/Cyan Play button
 * - Two-tab underline switcher: MUSIC | ABOUT (Gemini AI biography + personal key badge)
 * - Featured "Sample this" glass card with fanned 3-card tilted cover art stack
 * - "Top songs" header with "Play all" pill + crisp HQ artwork rows & Albums/Playlists carousel
 */
@Composable
fun ArtistProfileScreen(
    artistName: String,
    onBack: () -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit = {},
    onOpenAiKeyPage: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { com.example.data.preferences.PreferencesManager(context) }
    val currentTrack by MusicPlayerController.currentTrack.collectAsState()
    val cacheBadges by SmartDownloadManager.cacheBadges.collectAsState()

    var tracks by remember(artistName) { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var playlists by remember(artistName) { mutableStateOf<List<MusicPlaylist>>(emptyList()) }
    var isLoadingTracks by remember(artistName) { mutableStateOf(true) }
    var bioText by remember(artistName) { mutableStateOf<String?>(null) }
    var bioSource by remember(artistName) { mutableStateOf("Gemini AI") }
    var isBioLoading by remember(artistName) { mutableStateOf(false) }
    var isSubscribed by remember(artistName) { mutableStateOf(prefs.isArtistSubscribed(artistName)) }
    var selectedTab by remember(artistName) { mutableIntStateOf(0) } // 0 = MUSIC, 1 = ABOUT
    var headerMenuOpen by remember { mutableStateOf(false) }
    var trackMenuId by remember { mutableStateOf<String?>(null) }
    var trackForFormatSheet by remember { mutableStateOf<MusicTrack?>(null) }

    BackHandler(onBack = onBack)

    val loadBio: (Boolean) -> Unit = { force ->
        scope.launch {
            if (!force) {
                val cached = withContext(Dispatchers.IO) { ArtistBioCache.load(context, artistName) }
                if (cached != null) {
                    bioText = cached.first
                    bioSource = cached.second
                    return@launch
                }
            }
            isBioLoading = true
            val prompt = "Write a concise, engaging artist biography (3-4 sentences) for \"$artistName\". " +
                "Include their musical style, origin/scene if widely known, signature sound, and cultural impact. " +
                "Keep it factual and avoid inventing dates or sales numbers. No markdown headings or bullet points."
            val res = UnifiedAiService.generateText(
                context = context,
                prompt = prompt,
                maxOutputTokens = 280
            )
            isBioLoading = false
            if (res != null && res.text.isNotBlank()) {
                val label = if (res.usedPersonalKey) "Gemini (Your Key)" else "Gemini AI"
                bioText = res.text
                bioSource = label
                withContext(Dispatchers.IO) { ArtistBioCache.save(context, artistName, res.text, label) }
            }
        }
    }

    LaunchedEffect(artistName) {
        isLoadingTracks = true
        val (foundTracks, foundPlaylists) = withContext(Dispatchers.IO) {
            YtMusicNetworkClient.search(artistName)
        }
        tracks = foundTracks
        playlists = foundPlaylists
        isLoadingTracks = false
        loadBio(false)
    }

    val heroArt = remember(tracks, playlists) {
        val raw = tracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl
            ?: playlists.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl
            ?: ""
        com.example.util.ImageOptimizer.getOptimalUrl(raw, 1080)
    }
    val sampleArts = remember(tracks, heroArt) {
        tracks.mapNotNull { it.artworkUrl.takeIf(String::isNotBlank) }
            .distinct()
            .take(3)
            .map { com.example.util.ImageOptimizer.getOptimalUrl(it, 540) }
            .ifEmpty { if (heroArt.isNotBlank()) listOf(heroArt) else emptyList() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF061124), ObsidianDark, Color(0xFF040812))
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 160.dp)
        ) {
            // ── Full-bleed edge-to-edge portrait hero matching YouTube Music screenshot ──
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(355.dp)
                ) {
                    if (heroArt.isNotBlank()) {
                        AsyncImage(
                            model = heroArt,
                            contentDescription = artistName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF134092), SapphireElevated, ObsidianDark)
                                    )
                                )
                        )
                    }
                    // Smooth deep-sapphire gradient melt at bottom + subtle top legibility scrim
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.42f),
                                        0.38f to Color.Transparent,
                                        0.72f to ObsidianDark.copy(alpha = 0.62f),
                                        0.94f to Color(0xFF061124).copy(alpha = 0.94f),
                                        1.0f to Color(0xFF061124)
                                    )
                                )
                            )
                    )

                    // Top bar: Back (left), Share/Radio-Forward & More (right)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("artist_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            android.content.Intent.EXTRA_TEXT,
                                            "Listen to $artistName on DMXplay: https://www.dmxplay.site/"
                                        )
                                    }
                                    runCatching {
                                        context.startActivity(android.content.Intent.createChooser(shareIntent, "Share $artistName"))
                                    }
                                },
                                modifier = Modifier.testTag("artist_share_button")
                            ) {
                                Icon(Icons.Filled.Share, "Share artist", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Box {
                                IconButton(
                                    onClick = { headerMenuOpen = true },
                                    modifier = Modifier.testTag("artist_more_button")
                                ) {
                                    Icon(Icons.Filled.MoreVert, "More options", tint = Color.White, modifier = Modifier.size(24.dp))
                                }
                                DropdownMenu(
                                    expanded = headerMenuOpen,
                                    onDismissRequest = { headerMenuOpen = false },
                                    containerColor = SapphireElevated
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Download top 3 MP3s", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Filled.Download, null, tint = CyanAccent) },
                                        onClick = {
                                            headerMenuOpen = false
                                            tracks.take(3).forEach { tr ->
                                                SmartDownloadManager.enqueueDownload(
                                                    context = context,
                                                    videoId = tr.id,
                                                    title = tr.title,
                                                    subtitle = tr.artist,
                                                    thumbnailUrl = tr.artworkUrl,
                                                    format = DownloadFormatKind.MP3_192
                                                )
                                            }
                                            if (tracks.isNotEmpty()) {
                                                Toast.makeText(context, "Queued top tracks for offline MP3", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Refresh AI Biography", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Filled.Refresh, null, tint = CyanAccent) },
                                        onClick = {
                                            headerMenuOpen = false
                                            selectedTab = 1
                                            loadBio(true)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Bottom-left Artist Name & Audience Subtitle
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = artistName,
                            color = Color.White,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 40.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isLoadingTracks) "Loading artist catalog…" else "${tracks.size} songs • ${playlists.size} collections • DMXplay Music",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // ── Action Row: Subscribe Glass Pill (left) | Artist Radio + Electric Play Circle (right) ──
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        onClick = {
                            isSubscribed = prefs.toggleArtistSubscribed(artistName)
                            Toast.makeText(
                                context,
                                if (isSubscribed) "Subscribed to $artistName" else "Unsubscribed from $artistName",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(50),
                        color = if (isSubscribed) ElectricBlue.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSubscribed) CyanAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.32f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("artist_subscribe_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                        ) {
                            if (isSubscribed) {
                                Icon(Icons.Filled.Check, null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = if (isSubscribed) "Subscribed" else "Subscribe",
                                color = if (isSubscribed) CyanAccent else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    if (!MusicPlayerController.shuffleEnabled.value) {
                                        MusicPlayerController.toggleShuffle()
                                    }
                                    MusicPlayerController.playTrack(context, tracks.random(), tracks.shuffled(), "$artistName Radio")
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("artist_radio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sensors,
                                contentDescription = "Start Artist Radio",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        // Large Filled Circular Play Button (DMXplay Electric Blue -> Cyan Glass)
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(ElectricBlue, CyanAccent)
                                    )
                                )
                                .clickable {
                                    if (tracks.isNotEmpty()) {
                                        MusicPlayerController.playTrack(context, tracks.first(), tracks, artistName)
                                    }
                                }
                                .testTag("artist_play_all"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = SmoothIcons.Play,
                                contentDescription = "Play $artistName",
                                tint = Color(0xFF031022),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }

            // ── Two-Tab Underline Switcher: MUSIC | ABOUT ──
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("MUSIC", "ABOUT").forEachIndexed { idx, label ->
                            val isActive = selectedTab == idx
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable { selectedTab = idx }
                                    .testTag("artist_tab_${label.lowercase(Locale.US)}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = label,
                                    color = if (isActive) Color.White else TextSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(if (isActive) CyanAccent else Color.White.copy(alpha = 0.12f))
                                )
                            }
                        }
                    }
                }
            }

            if (selectedTab == 1) {
                // ── ABOUT / BIO Tab (Gemini AI Biography) ──
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SapphireElevated.copy(alpha = 0.76f),
                        border = BorderStroke(1.dp, BorderGlow),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AutoAwesome, null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "About $artistName",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = ElectricBlue.copy(alpha = 0.24f),
                                    border = BorderStroke(0.8.dp, CyanAccent.copy(alpha = 0.45f)),
                                    modifier = Modifier.clickable(onClick = onOpenAiKeyPage)
                                ) {
                                    Text(
                                        text = bioSource,
                                        color = CyanAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                IconButton(onClick = { loadBio(true) }) {
                                    Icon(Icons.Filled.Refresh, "Refresh bio", tint = TextSecondary, modifier = Modifier.size(20.dp))
                                }
                            }
                            if (isBioLoading) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    Text("Generating artist biography…", color = TextSecondary, fontSize = 13.sp)
                                }
                            } else {
                                Text(
                                    text = bioText ?: "Biography unavailable right now. Tap refresh to generate with Gemini AI.",
                                    color = Color.White.copy(alpha = 0.90f),
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp
                                )
                            }
                        }
                    }
                }
            } else {
                // ── MUSIC Tab: "Sample this" Blue Glass Card + Fanned Cover Art Stack ──
                item {
                    Surface(
                        onClick = {
                            if (tracks.isNotEmpty()) {
                                MusicPlayerController.playTrack(context, tracks.random(), tracks.shuffled(), "$artistName Samples")
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = SapphireElevated.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("artist_sample_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Sample this",
                                    color = CyanAccent.copy(alpha = 0.85f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Tap to preview artist and find your favourites",
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 21.sp
                                )
                            }
                            // Fanned 3-card tilted cover art stack matching reference screenshot
                            Box(
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(74.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val cardColors = listOf(Color(0xFF1D4ED8), Color(0xFF0E7490), Color(0xFF1E3A8A))
                                (2 downTo 0).forEach { layer ->
                                    val art = sampleArts.getOrNull(layer) ?: sampleArts.firstOrNull()
                                    val rotDeg = when (layer) {
                                        2 -> 14f
                                        1 -> 4f
                                        else -> -6f
                                    }
                                    val offX = when (layer) {
                                        2 -> 14.dp
                                        1 -> 4.dp
                                        else -> (-6).dp
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = cardColors[layer % cardColors.size],
                                        shadowElevation = (6 - layer * 2).dp,
                                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f)),
                                        modifier = Modifier
                                            .size(width = 50.dp, height = 64.dp)
                                            .offset(x = offX)
                                            .graphicsLayer { rotationZ = rotDeg }
                                    ) {
                                        if (!art.isNullOrBlank()) {
                                            AsyncImage(
                                                model = art,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── "Top songs" header row + "Play all" frosted pill ──
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Top songs",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Surface(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    MusicPlayerController.playTrack(context, tracks.first(), tracks, artistName)
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("artist_top_songs_play_all")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Play all",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                if (isLoadingTracks) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CyanAccent)
                        }
                    }
                } else {
                    itemsIndexed(tracks, key = { idx, t -> "${t.id}_$idx" }) { _, tr ->
                        val isCurrent = currentTrack?.id == tr.id
                        val badge = cacheBadges[tr.id]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    MusicPlayerController.playTrack(context, tr, tracks, artistName)
                                }
                                .padding(start = 16.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtwork(
                                url = com.example.util.ImageOptimizer.getOptimalUrl(tr.artworkUrl, 540),
                                title = tr.title,
                                modifier = Modifier.size(54.dp),
                                cornerRadius = 10,
                                localSourceUri = tr.streamUrl
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr.title,
                                    color = if (isCurrent) CyanAccent else Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = tr.artist,
                                        color = TextSecondary,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    TrackCacheStatusPill(badge = badge)
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { trackMenuId = tr.id },
                                    modifier = Modifier.testTag("artist_track_more_${tr.id}")
                                ) {
                                    Icon(Icons.Filled.MoreVert, "Track options", tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(20.dp))
                                }
                                DropdownMenu(
                                    expanded = trackMenuId == tr.id,
                                    onDismissRequest = { trackMenuId = null },
                                    containerColor = SapphireElevated
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Download MP3 / MV", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Filled.Download, null, tint = CyanAccent) },
                                        onClick = {
                                            trackMenuId = null
                                            trackForFormatSheet = tr
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Add to playlist", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Filled.PlaylistAdd, null, tint = CyanAccent) },
                                        onClick = {
                                            trackMenuId = null
                                            onAddToPlaylist(tr)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Albums & Singles Carousel
                if (playlists.isNotEmpty()) {
                    item {
                        Text(
                            text = "Albums & Collections",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 12.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(playlists, key = { it.id }) { pl ->
                                Column(
                                    modifier = Modifier
                                        .width(142.dp)
                                        .clickable { onOpenPlaylist(pl) }
                                ) {
                                    MusicArtwork(
                                        url = com.example.util.ImageOptimizer.getOptimalUrl(pl.artworkUrl, 540),
                                        title = pl.title,
                                        modifier = Modifier.size(142.dp),
                                        cornerRadius = 14
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = pl.title,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pl.subtitle.ifBlank { if (pl.isAlbum) "Album" else "Playlist" },
                                        color = TextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    trackForFormatSheet?.let { tr ->
        MediaFormatPickerSheet(
            title = tr.title,
            subtitle = tr.artist,
            thumbnailUrl = tr.artworkUrl,
            onSelectFormat = { fmt ->
                SmartDownloadManager.enqueueDownload(
                    context = context,
                    videoId = tr.id,
                    title = tr.title,
                    subtitle = tr.artist,
                    thumbnailUrl = tr.artworkUrl,
                    format = fmt
                )
                Toast.makeText(context, "Downloading ${tr.title} (${fmt.label})", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { trackForFormatSheet = null }
        )
    }
}

@Composable
fun MusicArtistsDirectoryTab(
    knownArtists: List<Pair<String, String>>, // Pair(artistName, artworkUrl)
    onSelectArtist: (String) -> Unit
) {
    var filterQuery by remember { mutableStateOf("") }
    val filtered = remember(knownArtists, filterQuery) {
        val q = filterQuery.trim()
        if (q.isBlank()) knownArtists
        else knownArtists.filter { it.first.contains(q, ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 156.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("Search any artist for songs & AI bio…", color = TextSecondary, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = CyanAccent) },
                trailingIcon = {
                    if (filterQuery.isNotBlank()) {
                        IconButton(onClick = { onSelectArtist(filterQuery.trim()) }) {
                            Icon(Icons.Filled.ArrowForward, "Open artist", tint = CyanAccent)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = CyanAccent,
                    unfocusedBorderColor = BorderGlow,
                    focusedContainerColor = SapphireElevated,
                    unfocusedContainerColor = ObsidianCard
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("music_artists_search_input")
            )
        }

        if (filterQuery.trim().length >= 2) {
            item {
                Surface(
                    onClick = { onSelectArtist(filterQuery.trim()) },
                    shape = RoundedCornerShape(16.dp),
                    color = ElectricBlue.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AutoAwesome, null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Open Artist Page for \"${filterQuery.trim()}\"",
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Filled.ChevronRight, null, tint = CyanAccent)
                    }
                }
            }
        }

        item {
            Text(
                text = "Artists in Your Listening & Charts",
                color = TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(filtered, key = { it.first }) { (name, art) ->
            Surface(
                onClick = { onSelectArtist(name) },
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtwork(
                        url = art,
                        title = name,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape),
                        cornerRadius = 26
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Songs • Albums • Gemini AI Bio", color = TextSecondary, fontSize = 11.5.sp)
                    }
                    Icon(Icons.Filled.ChevronRight, "Open $name", tint = CyanAccent)
                }
            }
        }
    }
}

