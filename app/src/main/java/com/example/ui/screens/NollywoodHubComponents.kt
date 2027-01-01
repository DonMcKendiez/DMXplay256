package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.network.NollywoodEpisodeItem
import com.example.data.network.NollywoodSeriesGroup
import com.example.data.network.NollywoodSynopsisResult
import com.example.data.network.NollywoodYouTubeService
import com.example.data.preferences.PreferencesManager
import com.example.downloads.SmartDownloadManager
import com.example.firebase.SocialEngagementRepository
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Blue-cyan DMXplay Home section for official Nollywood YouTube movies & series.
 * Supports followed-channel boosting, TikTok-style real-time likes, raw-first
 * official descriptions with optional on-demand Gemini AI synopsis, and direct
 * navigation to the split-pane Ranking page.
 */
@Composable
fun NollywoodHomeShelf(
    onWatchEpisode: (NollywoodEpisodeItem) -> Unit,
    onOpenAiKeyPage: () -> Unit = {},
    onOpenRanking: () -> Unit = {},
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

    val likedIds by SocialEngagementRepository.likedIds.collectAsStateWithLifecycle()
    val likeCounts by SocialEngagementRepository.likeCounts.collectAsStateWithLifecycle()
    val followedNames by SocialEngagementRepository.followedChannelNames.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        SocialEngagementRepository.ensureLoaded(context)
    }

    LaunchedEffect(selectedChannelId) {
        isLoading = true
        groups = NollywoodYouTubeService.fetchNollywoodGroups(
            channelFilterId = selectedChannelId.takeIf { it != "all" }
        )
        isLoading = false
    }

    // Live re-ranking so following a channel boosts its movies immediately
    val sortedGroups = remember(groups, followedNames) {
        groups.sortedByDescending { grp ->
            val followBoost = if (SocialEngagementRepository.isChannelBoosted(grp.channelName)) 1000 else 0
            followBoost + (if (grp.isSeries) 100 + grp.episodes.size else 1)
        }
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
                onClick = onOpenRanking,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("nollywood_more_button")
            ) {
                Text("More", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "View all Nollywood rankings",
                    tint = CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
            TextButton(
                onClick = {
                    prefs.preferNollywoodMode = "hide"
                    visibilityTick++
                    Toast.makeText(context, "Hidden Nollywood shelf (re-enable in Settings)", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("nollywood_hide_button")
            ) {
                Text("Hide", color = TextSecondary, fontSize = 11.5.sp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Live YouTube search & suggestions attached to the Nollywood / YouTube hub
        val hubScope = rememberCoroutineScope()
        var hubQuery by remember { mutableStateOf("") }
        var hubSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
        var hubSearchResults by remember { mutableStateOf<List<com.example.data.network.YouTubeSearchResult>>(emptyList()) }
        var hubSearching by remember { mutableStateOf(false) }
        var hubDownloadTarget by remember { mutableStateOf<com.example.data.network.YouTubeSearchResult?>(null) }

        LaunchedEffect(hubQuery) {
            val clean = hubQuery.trim()
            if (clean.length < 2) {
                hubSuggestions = emptyList()
                if (clean.isBlank()) hubSearchResults = emptyList()
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(260L)
            hubSuggestions = com.example.data.network.YouTubeMediaExtractor.searchSuggestions(clean)
        }

        val runHubSearch: (String) -> Unit = { raw ->
            val q = raw.trim()
            if (q.isNotBlank()) {
                hubSuggestions = emptyList()
                hubScope.launch {
                    hubSearching = true
                    hubSearchResults = com.example.data.network.YouTubeMediaExtractor.searchYouTubeVideos("$q nollywood", limit = 12)
                    hubSearching = false
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SapphireElevated.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = hubQuery,
                    onValueChange = { hubQuery = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 13.sp),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { runHubSearch(hubQuery) }),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            if (hubQuery.isEmpty()) {
                                Text("Search YouTube & Nollywood…", color = TextSecondary, fontSize = 12.5.sp)
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nollywood_youtube_search_input")
                )
                if (hubQuery.isNotBlank()) {
                    IconButton(onClick = { hubQuery = ""; hubSuggestions = emptyList(); hubSearchResults = emptyList() }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (hubSuggestions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianCard)
            ) {
                hubSuggestions.take(4).forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                hubQuery = s
                                runHubSearch(s)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Search, null, tint = CyanAccent, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(s, color = TextPrimary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (hubSearching) {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CyanAccent, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        } else if (hubSearchResults.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(hubSearchResults, key = { it.videoId }) { yt ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .width(210.dp)
                            .clickable {
                                onWatchEpisode(
                                    NollywoodEpisodeItem(
                                        videoId = yt.videoId,
                                        rawTitle = yt.title,
                                        partNumber = 1,
                                        channelName = yt.channel.ifBlank { "YouTube" },
                                        durationText = yt.durationText,
                                        viewCountText = yt.viewCountText,
                                        highResThumbnailUrl = com.example.data.network.YouTubeMediaExtractor.bestThumbnailUrl(yt.videoId),
                                        fallbackThumbnailUrl = yt.thumbnailUrl
                                    )
                                )
                            }
                    ) {
                        Column {
                            Box(modifier = Modifier.fillMaxWidth().height(112.dp)) {
                                AsyncImage(
                                    model = yt.thumbnailUrl,
                                    contentDescription = yt.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                IconButton(
                                    onClick = { hubDownloadTarget = yt },
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = "Download", tint = Color.White)
                                }
                            }
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(yt.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(yt.channel, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        hubDownloadTarget?.let { target ->
            MediaFormatPickerSheet(
                title = target.title,
                subtitle = target.channel.ifBlank { "YouTube" },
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
                    Toast.makeText(context, "Added ${fmt.label} to Downloads", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { hubDownloadTarget = null }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // All official provider filter chips (including Uche Nancy TV)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedChannelId == "all",
                    onClick = { selectedChannelId = "all" },
                    label = { Text("All Official", fontSize = 11.5.sp) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nollywood_channel_all")
                )
            }
            items(NollywoodYouTubeService.OFFICIAL_CHANNELS, key = { it.id }) { ch ->
                val isFollowed = SocialEngagementRepository.isChannelFollowed(ch.label)
                FilterChip(
                    selected = selectedChannelId == ch.id,
                    onClick = { selectedChannelId = ch.id },
                    label = { Text(ch.label, fontSize = 11.5.sp) },
                    leadingIcon = if (isFollowed) {
                        {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Following ${ch.label}",
                                tint = CyanAccent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else null,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("nollywood_channel_${ch.id}")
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
                            .size(width = 212.dp, height = 168.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .shimmerEffect()
                    )
                }
            }
        } else if (sortedGroups.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sortedGroups, key = { it.groupId }) { group ->
                    val contentKey = SocialEngagementRepository.sanitizeDocId("nolly_${group.primaryEpisode.videoId}")
                    val isLiked = likedIds.contains(contentKey)
                    val likeCount = likeCounts[contentKey] ?: 0L
                    val isFollowing = SocialEngagementRepository.isChannelFollowed(group.channelName)
                    LaunchedEffect(contentKey) {
                        SocialEngagementRepository.observeLikeCount(context, contentKey)
                    }
                    NollywoodMovieCard(
                        group = group,
                        isLiked = isLiked,
                        likeCount = likeCount,
                        isFollowing = isFollowing,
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
    isLiked: Boolean,
    likeCount: Long,
    isFollowing: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var thumbUrl by remember(group.groupId) { mutableStateOf(group.highResThumbnailUrl) }
    val heartScale by animateFloatAsState(
        targetValue = if (isLiked) 1.18f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "nolly_card_heart"
    )
    val contentKey = "nolly_${group.primaryEpisode.videoId}"

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (isFollowing) CyanAccent.copy(alpha = 0.72f) else BorderGlow.copy(alpha = 0.72f)
        ),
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
                } else if (isFollowing) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CyanAccent.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "FOLLOWING",
                            color = ObsidianDark,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            scope.launch {
                                SocialEngagementRepository.toggleLike(
                                    context = context,
                                    rawContentId = contentKey,
                                    title = group.title,
                                    channelName = group.channelName,
                                    contentType = if (group.isSeries) "series" else "movie"
                                )
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("nollywood_like_card_${group.groupId}")
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isLiked) "Unlike ${group.title}" else "Like ${group.title}",
                        tint = if (isLiked) Color(0xFFFF3B6B) else TextSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .scale(heartScale)
                    )
                    if (likeCount > 0L) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = SocialEngagementRepository.formatCompactCount(likeCount),
                            color = if (isLiked) Color(0xFFFF3B6B) else TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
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
    var rawDescription by remember(selectedEp.videoId) { mutableStateOf("") }
    var isDescLoading by remember(selectedEp.videoId) { mutableStateOf(true) }
    var aiSynopsisResult by remember(selectedEp.videoId) { mutableStateOf<NollywoodSynopsisResult?>(null) }
    var isAiLoading by remember(selectedEp.videoId) { mutableStateOf(false) }
    var showFormatPicker by remember { mutableStateOf(false) }

    val likedIds by SocialEngagementRepository.likedIds.collectAsStateWithLifecycle()
    val likeCounts by SocialEngagementRepository.likeCounts.collectAsStateWithLifecycle()
    val followedIds by SocialEngagementRepository.followedChannelIds.collectAsStateWithLifecycle()
    val followedNames by SocialEngagementRepository.followedChannelNames.collectAsStateWithLifecycle()

    val contentKey = remember(selectedEp.videoId) {
        SocialEngagementRepository.sanitizeDocId("nolly_${selectedEp.videoId}")
    }
    val isLiked = likedIds.contains(contentKey)
    val likeCount = likeCounts[contentKey] ?: 0L
    val isFollowing = remember(selectedEp.channelName, followedIds, followedNames) {
        SocialEngagementRepository.isChannelFollowed(selectedEp.channelName)
    }
    val heartScale by animateFloatAsState(
        targetValue = if (isLiked) 1.24f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "nolly_modal_heart"
    )

    // Raw YouTube description first (zero AI quota spent automatically)
    LaunchedEffect(selectedEp.videoId) {
        SocialEngagementRepository.observeLikeCount(context, contentKey)
        isDescLoading = true
        rawDescription = NollywoodYouTubeService.fetchRawDescription(selectedEp)
        isDescLoading = false
    }

    val generateAiSynopsis: (Boolean) -> Unit = { force ->
        scope.launch {
            isAiLoading = true
            aiSynopsisResult = NollywoodYouTubeService.getOrGenerateAiSynopsis(context, selectedEp, force)
            if (aiSynopsisResult == null) {
                Toast.makeText(context, "AI synopsis unavailable — check Gemini key in Settings.", Toast.LENGTH_SHORT).show()
            }
            isAiLoading = false
        }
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
                            .testTag("nollywood_watch_button")
                    ) {
                        Icon(SmoothIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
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
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nollywood_download_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download", color = CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // TikTok-style Like + Follow Channel bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            scope.launch {
                                SocialEngagementRepository.toggleLike(
                                    context = context,
                                    rawContentId = contentKey,
                                    title = group.title,
                                    channelName = selectedEp.channelName,
                                    contentType = if (group.isSeries) "series" else "movie"
                                )
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = if (isLiked) Color(0xFFFF3B6B).copy(alpha = 0.2f) else ObsidianCard,
                        border = BorderStroke(
                            1.dp,
                            if (isLiked) Color(0xFFFF3B6B).copy(alpha = 0.8f) else BorderGlow
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("nollywood_modal_like_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (isLiked) "Unlike" else "Like",
                                tint = if (isLiked) Color(0xFFFF3B6B) else TextPrimary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .scale(heartScale)
                            )
                            Text(
                                text = "${SocialEngagementRepository.formatCompactCount(likeCount)} ${if (likeCount == 1L) "Like" else "Likes"}",
                                color = if (isLiked) Color(0xFFFF3B6B) else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                val res = SocialEngagementRepository.toggleFollowChannel(
                                    context = context,
                                    channelName = selectedEp.channelName,
                                    source = "youtube"
                                )
                                val nowFollowing = res.getOrDefault(!isFollowing)
                                Toast.makeText(
                                    context,
                                    if (nowFollowing) "Following ${selectedEp.channelName} — boosted in your feed" else "Unfollowed ${selectedEp.channelName}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFollowing) SapphireElevated else CyanAccent,
                            contentColor = if (isFollowing) CyanAccent else ObsidianDark
                        ),
                        border = if (isFollowing) BorderStroke(1.dp, CyanAccent.copy(alpha = 0.7f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("nollywood_follow_channel_button")
                    ) {
                        Icon(
                            imageVector = if (isFollowing) Icons.Filled.Check else Icons.Filled.PersonAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isFollowing) "Following Channel" else "Follow Channel",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Raw YouTube Description First + Optional On-Demand AI Synopsis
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (aiSynopsisResult != null) Icons.Filled.AutoAwesome else Icons.Filled.Description,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (aiSynopsisResult != null) "AI Synopsis" else "Official Description",
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ElectricBlue.copy(alpha = 0.22f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable(onClick = onOpenAiKeyPage)
                            ) {
                                Text(
                                    text = aiSynopsisResult?.sourceLabel ?: "YouTube Official",
                                    color = CyanAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (isDescLoading && aiSynopsisResult == null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Text("Loading official YouTube description…", color = TextSecondary, fontSize = 12.5.sp)
                            }
                        } else if (isAiLoading) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = CyanAccent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Text("Summarizing description & comments with AI…", color = TextSecondary, fontSize = 12.5.sp)
                            }
                        } else {
                            val displayBody = aiSynopsisResult?.synopsis
                                ?: rawDescription.trim().take(900).ifBlank {
                                    "Watch ${group.title} from ${selectedEp.channelName}. Tap \"Summarize with AI\" to generate a spoiler-free overview."
                                }
                            Text(
                                text = displayBody,
                                color = TextPrimary.copy(alpha = 0.92f),
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { generateAiSynopsis(aiSynopsisResult != null) },
                                enabled = !isAiLoading,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("nollywood_summarize_ai_button")
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (aiSynopsisResult != null) "Regenerate AI Synopsis" else "Summarize with AI",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (aiSynopsisResult != null && rawDescription.isNotBlank()) {
                                TextButton(
                                    onClick = { aiSynopsisResult = null },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Show Raw", color = TextSecondary, fontSize = 12.sp)
                                }
                            }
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
