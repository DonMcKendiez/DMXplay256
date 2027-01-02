package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.FavoriteEntity
import com.example.data.local.HistoryEntity
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.StreamItem
import com.example.data.model.SubtitleItem
import com.example.ui.theme.*
import com.example.ui.components.SupportUnlockDialog
import com.example.ui.viewmodel.MovieViewModel
import com.example.ui.viewmodel.ActiveDownload
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.net.Uri
import android.content.Intent
import com.example.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt


import com.example.ui.player.*

@Composable
fun MovieGridItem(
    movie: MovieSubject,
    modifier: Modifier = Modifier.width(110.dp),
    showRating: Boolean = false,
    titleMaxLines: Int = 1,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
        ) {
            val optimalPosterUrl = androidx.compose.runtime.remember(movie.poster) {
                com.example.util.ImageOptimizer.getOptimalUrl(movie.poster, 360)
            }
            val placeholderColor = androidx.compose.runtime.remember(movie.averageHue) {
                com.example.util.ImageOptimizer.parseAverageHue(movie.averageHue)
            }
            val placeholderPainter = androidx.compose.runtime.remember(movie.blurHash, placeholderColor) {
                com.example.util.ImageOptimizer.getBlurHashPainter(movie.blurHash, 20, 20)
                    ?: androidx.compose.ui.graphics.painter.ColorPainter(placeholderColor)
            }

            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current)
                    .data(optimalPosterUrl)
                    .memoryCacheKey(optimalPosterUrl)
                    .diskCacheKey(optimalPosterUrl)
                    .size(width = 330, height = 480) // Decode at exact 110dp x 160dp card resolution (~3x density) like Vega
                    .precision(coil.size.Precision.INEXACT) // Fast decoding without full uncompressed bitmap in RAM
                    .crossfade(false)
                    .build(),
                contentDescription = movie.name,
                contentScale = ContentScale.Crop,
                placeholder = placeholderPainter,
                error = placeholderPainter,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = movie.name,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
            maxLines = titleMaxLines,
            overflow = TextOverflow.Ellipsis
        )
        if (!movie.year.isNullOrBlank() && movie.year != "Not available") {
            Text(
                text = movie.year,
                fontSize = 11.sp,
                color = TextSecondary
            )
        }
    }
}

private sealed class VideoPoolSearchItem {
    abstract val keyId: String
    abstract val title: String
    abstract val subtitle: String
    abstract val thumbUrl: String
    abstract val sourceBadge: String

    data class YouTubeItem(val yt: com.example.data.network.YouTubeSearchResult) : VideoPoolSearchItem() {
        override val keyId: String get() = "yt_${yt.videoId}"
        override val title: String get() = yt.title
        override val subtitle: String get() = listOf(yt.channel, yt.durationText).filter { it.isNotBlank() }.joinToString(" • ")
        override val thumbUrl: String get() = yt.thumbnailUrl
        override val sourceBadge: String get() = if (yt.isShort) "SHORT" else "YOUTUBE"
    }

    data class MusicItem(val track: com.example.data.model.MusicTrack) : VideoPoolSearchItem() {
        override val keyId: String get() = "mus_${track.id}"
        override val title: String get() = track.title
        override val subtitle: String get() = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" • ")
        override val thumbUrl: String get() = track.artworkUrl
        override val sourceBadge: String get() = "MUSIC"
    }
}

@Composable
fun SearchScreen(viewModel: MovieViewModel) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    val catalogResults by viewModel.searchResults.collectAsState()
    val suggestions by viewModel.searchSuggestions.collectAsState()

    var searchInput by remember { mutableStateOf(viewModel.searchQuery) }
    var isSearchSubmitted by remember { mutableStateOf(viewModel.searchQuery.isNotBlank() && catalogResults.isNotEmpty()) }

    var ytSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var videoPoolResults by remember { mutableStateOf<List<VideoPoolSearchItem>>(emptyList()) }
    var nollywoodResults by remember { mutableStateOf<List<com.example.data.network.YouTubeSearchResult>>(emptyList()) }
    var shortsResults by remember { mutableStateOf<List<com.example.data.network.YouTubeSearchResult>>(emptyList()) }

    var videoPoolLoading by remember { mutableStateOf(false) }
    var nollywoodLoading by remember { mutableStateOf(false) }
    var shortsLoading by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val runUnifiedSearch: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.isNotBlank()) {
            focusManager.clearFocus()
            ytSuggestions = emptyList()

            // Sensitive auto-detection: pasted YouTube URLs go straight to YouTube downloader
            val directYtId = com.example.data.network.YouTubeMediaExtractor.extractVideoId(clean)
            if (com.example.data.network.YouTubeMediaExtractor.isYouTubeUrl(clean) && directYtId != null) {
                com.example.util.MediaSourceRouter.requestYouTubeDownload(
                    id = directYtId,
                    title = "YouTube Media ($directYtId)",
                    subtitle = "Direct Link",
                    url = clean,
                    thumbnailUrl = com.example.data.network.YouTubeMediaExtractor.bestThumbnailUrl(directYtId)
                )
            } else {
                isSearchSubmitted = true
                // Fire ALL search APIs simultaneously in parallel
                viewModel.searchMovies(clean, immediate = true)

                searchJob?.cancel()
                searchJob = scope.launch {
                    videoPoolLoading = true
                    nollywoodLoading = true
                    shortsLoading = true

                    val ytDef = launch {
                        val ytFuture = launch {
                            val ytRes = runCatching {
                                com.example.data.network.YouTubeMediaExtractor.searchYouTubeVideos(clean, limit = 16)
                            }.getOrDefault(emptyList())
                            val musRes = runCatching {
                                com.example.data.network.YtMusicNetworkClient.search(clean).first
                            }.getOrDefault(emptyList())
                            val combined = buildList {
                                val maxLen = maxOf(ytRes.size, musRes.size)
                                val seenVid = mutableSetOf<String>()
                                for (i in 0 until maxLen) {
                                    musRes.getOrNull(i)?.let { tr ->
                                        if (seenVid.add(tr.id)) add(VideoPoolSearchItem.MusicItem(tr))
                                    }
                                    ytRes.getOrNull(i)?.let { yt ->
                                        if (seenVid.add(yt.videoId)) add(VideoPoolSearchItem.YouTubeItem(yt))
                                    }
                                }
                            }
                            videoPoolResults = combined
                            videoPoolLoading = false
                        }
                        ytFuture.join()
                    }

                    val nollyDef = launch {
                        val q = if (clean.contains("nollywood", true)) clean else "$clean nollywood full movie"
                        nollywoodResults = runCatching {
                            com.example.data.network.YouTubeMediaExtractor.searchYouTubeVideos(
                                q,
                                limit = 10,
                                searchType = "nollywood"
                            )
                        }.getOrDefault(emptyList())
                        nollywoodLoading = false
                    }

                    val shortsDef = launch {
                        shortsResults = runCatching {
                            com.example.data.network.YouTubeMediaExtractor.searchYouTubeShorts(clean, limit = 10)
                        }.getOrDefault(emptyList())
                        shortsLoading = false
                    }

                    ytDef.join()
                    nollyDef.join()
                    shortsDef.join()
                }
            }
        }
    }

    // Live YouTube suggestions alongside catalog suggestions when typing
    LaunchedEffect(searchInput) {
        val q = searchInput.trim()
        if (q.length < 2 || com.example.data.network.YouTubeMediaExtractor.isYouTubeUrl(q)) {
            ytSuggestions = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(250L)
        ytSuggestions = com.example.data.network.YouTubeMediaExtractor.searchSuggestions(q)
    }

    LaunchedEffect(viewModel.customCountryIso) {
        viewModel.loadSearchSuggestions()
    }

    BackHandler(enabled = searchInput.isNotEmpty()) {
        searchJob?.cancel()
        searchInput = ""
        isSearchSubmitted = false
        videoPoolResults = emptyList()
        nollywoodResults = emptyList()
        shortsResults = emptyList()
        ytSuggestions = emptyList()
        viewModel.searchMovies("")
        focusManager.clearFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(vertical = 12.dp)
    ) {
        // Unified Search Bar (single entry point for ALL sources + YouTube link auto-detect)
        OutlinedTextField(
            value = searchInput,
            onValueChange = {
                searchInput = it
                isSearchSubmitted = false
                if (it.isBlank()) {
                    searchJob?.cancel()
                    viewModel.searchMovies("")
                    videoPoolResults = emptyList()
                    nollywoodResults = emptyList()
                    shortsResults = emptyList()
                    ytSuggestions = emptyList()
                } else {
                    viewModel.loadSearchSuggestions(it)
                }
            },
            placeholder = {
                Text(
                    "Search movies, series, Video Pool, music or paste link…",
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.5.sp
                )
            },
            leadingIcon = {
                IconButton(onClick = { runUnifiedSearch(searchInput) }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = if (searchInput.isNotBlank()) CyanAccent else TextSecondary
                    )
                }
            },
            trailingIcon = {
                if (searchInput.isNotEmpty()) {
                    IconButton(onClick = {
                        searchJob?.cancel()
                        searchInput = ""
                        isSearchSubmitted = false
                        videoPoolResults = emptyList()
                        nollywoodResults = emptyList()
                        shortsResults = emptyList()
                        ytSuggestions = emptyList()
                        viewModel.searchMovies("")
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { runUnifiedSearch(searchInput) }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedContainerColor = ObsidianCard,
                unfocusedContainerColor = ObsidianCard,
                focusedBorderColor = CyanAccent,
                unfocusedBorderColor = BorderGlow.copy(alpha = 0.45f)
            ),
            shape = RoundedCornerShape(24.dp),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("search_text_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Instant YouTube URL detection chip when user pastes a link
        val typedYtId = remember(searchInput) {
            if (com.example.data.network.YouTubeMediaExtractor.isYouTubeUrl(searchInput)) {
                com.example.data.network.YouTubeMediaExtractor.extractVideoId(searchInput)
            } else null
        }
        if (typedYtId != null) {
            Surface(
                onClick = { runUnifiedSearch(searchInput) },
                shape = RoundedCornerShape(16.dp),
                color = SapphireElevated,
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("search_yt_link_detected")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Link, contentDescription = null, tint = CyanAccent)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("YouTube link detected", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("Tap to open YouTube Downloader formats", color = CyanAccent, fontSize = 11.sp)
                    }
                    Icon(Icons.Filled.Download, contentDescription = "Open Downloader", tint = CyanAccent)
                }
            }
        }

        if (!isSearchSubmitted || searchInput.isBlank()) {
            // Merged Trending + Live Suggestions
            val mergedSuggestions = remember(suggestions, ytSuggestions, searchInput) {
                (suggestions + ytSuggestions).distinctBy { it.lowercase() }.take(14)
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (mergedSuggestions.isNotEmpty()) {
                    item {
                        Text(
                            text = if (searchInput.isEmpty()) "Trending Across DMXplay" else "Suggestions",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                }
                itemsIndexed(mergedSuggestions) { index, suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianCard)
                            .clickable {
                                searchInput = suggestion
                                runUnifiedSearch(suggestion)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (searchInput.isEmpty()) {
                            Text(
                                text = "${index + 1}",
                                color = if (index < 3) CyanAccent else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.width(28.dp)
                            )
                        } else {
                            Icon(Icons.Filled.Search, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(suggestion, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Filled.NorthWest, contentDescription = null, tint = TextSecondary.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                    }
                }
            }
        } else {
            val allDone = !viewModel.isSearching && !videoPoolLoading && !nollywoodLoading && !shortsLoading
            val hasAnyResults = catalogResults.isNotEmpty() || videoPoolResults.isNotEmpty() ||
                nollywoodResults.isNotEmpty() || shortsResults.isNotEmpty()

            if (allDone && !hasAnyResults) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Filled.SearchOff, contentDescription = "No Results", tint = TextSecondary, modifier = Modifier.size(60.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("No results found for \"$searchInput\"", color = TextSecondary, fontSize = 15.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { runUnifiedSearch(searchInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                        ) {
                            Text("Retry All Sources", color = Color.White)
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 128.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // ROW 1: Movies & Series (Catalog — ungrouped own row)
                    if (viewModel.isSearching || catalogResults.isNotEmpty()) {
                        item(key = "row_catalog") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SearchSourceRowHeader(
                                    title = "Movies & Series",
                                    badge = if (viewModel.isSearching) "SEARCHING…" else "${catalogResults.size} RESULTS",
                                    accent = CinematicRed
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (viewModel.isSearching && catalogResults.isEmpty()) {
                                    SearchShimmerRow()
                                } else {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(catalogResults, key = { "cat_${it.id}" }) { movie ->
                                            MovieGridItem(
                                                movie = movie,
                                                modifier = Modifier.width(124.dp),
                                                titleMaxLines = 2,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    viewModel.selectSubject(movie)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ROW 2: Video Pool (YouTube + Music grouped together as requested)
                    if (videoPoolLoading || videoPoolResults.isNotEmpty()) {
                        item(key = "row_video_pool") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SearchSourceRowHeader(
                                    title = "Video Pool",
                                    badge = if (videoPoolLoading) "SEARCHING…" else "YOUTUBE • MUSIC",
                                    accent = CyanAccent
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (videoPoolLoading && videoPoolResults.isEmpty()) {
                                    SearchShimmerRow(wide = true)
                                } else {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(videoPoolResults, key = { it.keyId }) { entry ->
                                            VideoPoolResultTile(
                                                entry = entry,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    when (entry) {
                                                        is VideoPoolSearchItem.MusicItem -> {
                                                            val related = videoPoolResults.filterIsInstance<VideoPoolSearchItem.MusicItem>().map { it.track }
                                                            com.example.util.MediaSourceRouter.openMusicCard(
                                                                track = entry.track,
                                                                playlistLabel = "Video Pool • Music",
                                                                relatedTracks = related
                                                            )
                                                        }
                                                        is VideoPoolSearchItem.YouTubeItem -> {
                                                            if (entry.yt.isShort) {
                                                                val sList = videoPoolResults.filterIsInstance<VideoPoolSearchItem.YouTubeItem>().map { it.yt }
                                                                com.example.util.MediaSourceRouter.openShorts(
                                                                    items = sList,
                                                                    initialIndex = sList.indexOfFirst { it.videoId == entry.yt.videoId }.coerceAtLeast(0),
                                                                    initialCategory = "For You"
                                                                )
                                                            } else {
                                                                val relatedYt = videoPoolResults.filterIsInstance<VideoPoolSearchItem.YouTubeItem>().map { it.yt }
                                                                com.example.util.MediaSourceRouter.openMusicCard(
                                                                    item = entry.yt,
                                                                    playlistLabel = "Video Pool • YouTube",
                                                                    relatedItems = relatedYt
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                                onDownload = {
                                                    when (entry) {
                                                        is VideoPoolSearchItem.MusicItem -> {
                                                            com.example.util.MediaSourceRouter.requestYouTubeDownload(
                                                                id = entry.track.id,
                                                                title = entry.track.title,
                                                                subtitle = entry.track.artist,
                                                                url = "https://www.youtube.com/watch?v=${entry.track.id}",
                                                                thumbnailUrl = entry.track.artworkUrl,
                                                                source = entry.track.source
                                                            )
                                                        }
                                                        is VideoPoolSearchItem.YouTubeItem -> {
                                                            com.example.util.MediaSourceRouter.requestYouTubeDownload(entry.yt)
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ROW 3: Nollywood (own ungrouped labeled row)
                    if (nollywoodLoading || nollywoodResults.isNotEmpty()) {
                        item(key = "row_nollywood") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SearchSourceRowHeader(
                                    title = "Nollywood",
                                    badge = if (nollywoodLoading) "SEARCHING…" else "FULL MOVIES",
                                    accent = AccentAmber
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (nollywoodLoading && nollywoodResults.isEmpty()) {
                                    SearchShimmerRow(wide = true)
                                } else {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(nollywoodResults, key = { "nolly_${it.videoId}" }) { item ->
                                            VideoPoolResultTile(
                                                entry = VideoPoolSearchItem.YouTubeItem(item),
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    viewModel.openTrailerPlayer(
                                                        com.example.util.MediaSourceRouter.toMovieSubject(item),
                                                        item.url
                                                    )
                                                },
                                                onDownload = { com.example.util.MediaSourceRouter.requestYouTubeDownload(item) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ROW 4: Shorts (vertical cards opening TikTok-style Shorts player)
                    if (shortsLoading || shortsResults.isNotEmpty()) {
                        item(key = "row_shorts") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SearchSourceRowHeader(
                                    title = "Shorts",
                                    badge = if (shortsLoading) "SEARCHING…" else "VERTICAL FEED",
                                    accent = RoyalBlueGlow
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (shortsLoading && shortsResults.isEmpty()) {
                                    SearchShimmerRow()
                                } else {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(shortsResults, key = { _, s -> "sh_${s.videoId}" }) { idx, sh ->
                                            Surface(
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    com.example.util.MediaSourceRouter.openShorts(
                                                        items = shortsResults,
                                                        initialIndex = idx,
                                                        initialCategory = "For You"
                                                    )
                                                },
                                                shape = RoundedCornerShape(16.dp),
                                                color = ObsidianCard,
                                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                                                modifier = Modifier
                                                    .width(128.dp)
                                                    .height(210.dp)
                                                    .testTag("search_short_${sh.videoId}")
                                            ) {
                                                Box(modifier = Modifier.fillMaxSize()) {
                                                    AsyncImage(
                                                        model = sh.thumbnailUrl,
                                                        contentDescription = sh.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(Brush.verticalGradient(listOf(Color.Transparent, ObsidianDark.copy(alpha = 0.9f))))
                                                    )
                                                    Text(
                                                        text = sh.title,
                                                        color = Color.White,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(10.dp)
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
            }
        }
    }
}

@Composable
private fun SearchSourceRowHeader(
    title: String,
    badge: String,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(badge, color = accent, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
    }
}

@Composable
private fun SearchShimmerRow(wide: Boolean = false) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(4) {
            Box(
                modifier = Modifier
                    .width(if (wide) 220.dp else 124.dp)
                    .height(if (wide) 136.dp else 184.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianCard)
            )
        }
    }
}

@Composable
private fun VideoPoolResultTile(
    entry: VideoPoolSearchItem,
    onClick: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
        modifier = Modifier
            .width(236.dp)
            .height(148.dp)
            .testTag("search_vp_${entry.keyId}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = entry.thumbUrl,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.15f), Color.Transparent, ObsidianDark.copy(alpha = 0.92f))
                        )
                    )
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = if (entry is VideoPoolSearchItem.MusicItem) ElectricBlue.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = entry.sourceBadge,
                    color = if (entry is VideoPoolSearchItem.MusicItem) Color.White else CyanAccent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            IconButton(
                onClick = onDownload,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .testTag("search_vp_dl_${entry.keyId}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Filled.Download, contentDescription = "Download", tint = CyanAccent, modifier = Modifier.size(16.dp))
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp)
            ) {
                Text(
                    text = entry.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

