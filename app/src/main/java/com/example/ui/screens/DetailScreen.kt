package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ads.AdMobBannerView
import com.example.data.model.CastMember
import com.example.data.model.Episode
import com.example.ui.components.DownloadQualityPickerSheet
import com.example.ui.components.MovieGridItem
import com.example.ui.components.MovieReviewsSection
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.ImageOptimizer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(viewModel: MovieViewModel) {
    val subject = viewModel.selectedSubject ?: return
    val isFav by viewModel.isFavoriteFlow(subject.id).collectAsState(false)
    val context = LocalContext.current

    var showMovieDownloadQualitySheet by remember { mutableStateOf(false) }
    var episodeForDownload by remember { mutableStateOf<Episode?>(null) }
    var showAiGuideSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var selectedActor by remember { mutableStateOf<CastMember?>(null) }
    val trackedItems by com.example.data.repository.ProgrammeTrackerStore.trackedFlow.collectAsState()
    val followedSet by com.example.util.UserSignalsAndRegionManager.followedFlow.collectAsState()
    val isTracked = trackedItems.any { it.targetId == subject.id }

    LaunchedEffect(subject.id) {
        com.example.data.repository.ProgrammeTrackerStore.ensureLoaded(context)
        com.example.util.UserSignalsAndRegionManager.init(context)
        com.example.util.UserSignalsAndRegionManager.recordWatch(context, subject, completionFraction = 0.15f)
    }

    BackHandler {
        if (selectedActor != null) {
            selectedActor = null
        } else {
            viewModel.selectedSubject = null
        }
    }

    if (selectedActor != null) {
        ActorScreen(
            actor = selectedActor!!,
            viewModel = viewModel,
            onOpenMovie = { movie ->
                selectedActor = null
                viewModel.selectSubject(movie)
            },
            onBack = { selectedActor = null }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 36.dp)
        ) {
            // 1. Tall Hero Artwork matching ANIMA & PrimeVision snapshots
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                ) {
                    val optimalBackdropUrl = remember(subject.backdrop, subject.poster) {
                        val sourceUrl = subject.backdrop?.ifBlank { null } ?: subject.poster
                        ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
                    }
                    val ambientColor = remember(subject.averageHue) {
                        ImageOptimizer.parseAverageHue(subject.averageHue)
                    }
                    val placeholderPainter = remember(subject.blurHash, ambientColor) {
                        ImageOptimizer.getBlurHashPainter(subject.blurHash, 30, 20)
                            ?: ColorPainter(ambientColor)
                    }

                    AsyncImage(
                        model = coil.request.ImageRequest.Builder(context)
                            .data(optimalBackdropUrl)
                            .memoryCacheKey(optimalBackdropUrl)
                            .diskCacheKey(optimalBackdropUrl)
                            .precision(coil.size.Precision.EXACT)
                            .crossfade(true)
                            .build(),
                        contentDescription = subject.name,
                        contentScale = ContentScale.Crop,
                        placeholder = placeholderPainter,
                        error = placeholderPainter,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.42f),
                                        Color.Transparent,
                                        ObsidianDark.copy(alpha = 0.55f),
                                        ObsidianDark
                                    )
                                )
                            )
                    )

                    // Floating circular Back & Share buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { viewModel.selectedSubject = null },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("detail_close_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                        }

                        Surface(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Watch ${subject.name} on DMXplay: https://www.dmxplay.site/"
                                    )
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share ${subject.name}"))
                            },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("detail_share_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    // Frosted quality pills along the bottom edge (matching ANIMA snapshot)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        listOf("460p Free", "HD 720p", "Full HD 1080p", "4K Ultra HD").forEachIndexed { idx, label ->
                            if (idx > 0) Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (idx == 0) ElectricBlue.copy(alpha = 0.35f) else GlassPillSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (idx == 0) CyanAccent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.16f)
                                )
                            ) {
                                Text(
                                    text = label,
                                    color = if (idx == 0) CyanAccent else Color.White.copy(alpha = 0.92f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Frosted 26.dp Info Card (Title, year, circle badge, synopsis, star rating, FREE/AD-FREE badge — NO price)
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.78f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = subject.name,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextPrimary,
                                        lineHeight = 29.sp
                                    )
                                    val metaText = listOfNotNull(
                                        subject.year?.takeIf { it.isNotBlank() && it != "Not available" },
                                        subject.duration?.takeIf { it.isNotBlank() && it != "Not available" }
                                    ).joinToString(" • ")
                                    if (metaText.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(metaText, color = TextSecondary, fontSize = 13.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = SapphireElevated,
                                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.55f)),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (subject.isTvShow) "TV" else "HD",
                                            color = CyanAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            Text(
                                text = subject.description.ifEmpty { "No description available for this title." },
                                fontSize = 13.5.sp,
                                color = TextSecondary,
                                lineHeight = 20.sp
                            )

                            if (subject.genres.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    subject.genres.forEach { genre ->
                                        val isFollowing = genre.trim().lowercase() in followedSet
                                        Surface(
                                            onClick = {
                                                val nowFollowing = com.example.util.UserSignalsAndRegionManager.toggleFollow(context, genre, genre)
                                                android.widget.Toast.makeText(
                                                    context,
                                                    if (nowFollowing) "Following $genre" else "Unfollowed $genre",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isFollowing) ElectricBlue.copy(alpha = 0.35f) else SapphireElevated,
                                            border = BorderStroke(1.dp, if (isFollowing) CyanAccent else BorderGlow.copy(alpha = 0.6f))
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(
                                                    text = if (isFollowing) "✓ $genre" else "+ $genre",
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isFollowing) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isFollowing) CyanAccent else TextPrimary.copy(alpha = 0.85f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Audio language metadata
                            val audioDisplay = when {
                                subject.dubs.isNotEmpty() -> subject.dubs.joinToString(", ")
                                subject.resourceDetectors.isNotEmpty() -> subject.resourceDetectors.joinToString(", ") { it.name }
                                else -> "Standard Audio"
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Audio", tint = TextSecondary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Audio: $audioDisplay", fontSize = 12.sp, color = TextSecondary)
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                            // Bottom row of glass card: IMDb/TMDB Star rating + status badge (NO price!)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Rating: ", color = TextSecondary, fontSize = 13.sp)
                                    Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (!subject.rating.isNullOrBlank() && subject.rating != "0" && subject.rating != "0.0" && subject.rating != "Not available") {
                                            "${subject.rating}/10"
                                        } else {
                                            "New"
                                        },
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                }
                                val cardIsUpcoming = remember(subject.id, subject.releaseDate, subject.year, subject.releaseStatus) {
                                    com.example.util.ReleaseStateHelper.isFutureRelease(
                                        releaseDate = subject.releaseDate,
                                        year = subject.year,
                                        releaseStatus = subject.releaseStatus
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = when {
                                        cardIsUpcoming -> CyanAccent.copy(alpha = 0.22f)
                                        viewModel.isPaidPremium -> CyanAccent.copy(alpha = 0.2f)
                                        else -> ElectricBlue.copy(alpha = 0.22f)
                                    },
                                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = if (cardIsUpcoming) 0.7f else 0.45f))
                                ) {
                                    Text(
                                        text = when {
                                            cardIsUpcoming -> "COMING SOON"
                                            viewModel.isPaidPremium -> "AD-FREE HD"
                                            else -> "FREE TO WATCH"
                                        },
                                        color = CyanAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 3. ANIMA-style Primary Pill CTA + Circular Action Buttons
                    val isUpcomingRelease = remember(subject.id, subject.releaseDate, subject.year, subject.releaseStatus, subject.trailerUrl) {
                        com.example.util.ReleaseStateHelper.isFutureRelease(
                            releaseDate = subject.releaseDate,
                            year = subject.year,
                            releaseStatus = subject.releaseStatus
                        )
                    }
                    val hasPlayableTrailer = subject.trailerUrl.startsWith("http", ignoreCase = true)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isUpcomingRelease) {
                            val releaseLabel = com.example.util.ReleaseStateHelper.formatReleaseDateLabel(
                                subject.releaseDate,
                                subject.year
                            )
                            Button(
                                onClick = {
                                    if (hasPlayableTrailer) {
                                        viewModel.openTrailerPlayer(subject, subject.trailerUrl)
                                    }
                                },
                                enabled = hasPlayableTrailer,
                                shape = RoundedCornerShape(28.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyanAccent,
                                    contentColor = Color(0xFF060B16),
                                    disabledContainerColor = SapphireElevated,
                                    disabledContentColor = TextSecondary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("watch_trailer_button")
                            ) {
                                Icon(
                                    if (hasPlayableTrailer) Icons.Filled.PlayCircle else Icons.Filled.Schedule,
                                    contentDescription = if (hasPlayableTrailer) "Watch Trailer" else "Coming Soon"
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (hasPlayableTrailer) "WATCH TRAILER" else releaseLabel.uppercase(),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp,
                                    letterSpacing = 0.5.sp,
                                    maxLines = 1
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                        viewModel.showSupportDialog = true
                                    } else if (!subject.isTvShow) {
                                        viewModel.selectMovieDirect()
                                    } else {
                                        viewModel.episodesList.firstOrNull()?.let { viewModel.selectEpisode(it) }
                                    }
                                },
                                shape = RoundedCornerShape(28.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF060B16)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("play_movie_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Watch Now")
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (subject.isTvShow) "WATCH EP 1" else "WATCH NOW",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    letterSpacing = 0.6.sp
                                )
                            }

                            if (!subject.isTvShow) {
                                Surface(
                                    onClick = {
                                        if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                            viewModel.showSupportDialog = true
                                        } else {
                                            showMovieDownloadQualitySheet = true
                                            viewModel.fetchMovieDownloadQualities(subject)
                                        }
                                    },
                                    shape = CircleShape,
                                    color = SapphireElevated,
                                    border = BorderStroke(1.dp, BorderGlow),
                                    modifier = Modifier
                                        .size(52.dp)
                                        .testTag("download_movie_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.Download, contentDescription = "Download", tint = TextPrimary)
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = { showAiGuideSheet = true },
                            shape = CircleShape,
                            color = ElectricBlue.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("detail_ai_guide_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = "Spoiler-Free AI Guide", tint = CyanAccent)
                            }
                        }

                        Surface(
                            onClick = {
                                viewModel.toggleFavorite(subject)
                                com.example.util.UserSignalsAndRegionManager.recordLike(context, subject, !isFav)
                            },
                            shape = CircleShape,
                            color = if (isFav) ElectricBlue else SapphireElevated,
                            border = BorderStroke(1.dp, if (isFav) CyanAccent else BorderGlow),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("detail_favorite_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Track Release Reminder & Add to Playlist pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val added = com.example.data.repository.ProgrammeTrackerStore.toggleTrackTitle(
                                    context = context,
                                    subject = subject
                                )
                                android.widget.Toast.makeText(
                                    context,
                                    if (added) "Tracking new releases & episodes" else "Stopped tracking",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, if (isTracked) CyanAccent else BorderGlow.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isTracked) ElectricBlue.copy(alpha = 0.25f) else ObsidianCard,
                                contentColor = if (isTracked) CyanAccent else TextPrimary
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_track_button")
                        ) {
                            Icon(
                                imageVector = if (isTracked) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                contentDescription = "Track",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isTracked) "Tracking" else "Track Release", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { showPlaylistSheet = true },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianCard,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail_add_playlist_button")
                        ) {
                            Icon(Icons.Filled.PlaylistAdd, contentDescription = "Add to Playlist", modifier = Modifier.size(18.dp), tint = CyanAccent)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add to Playlist", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (showPlaylistSheet) {
                        val playlists by com.example.data.repository.ProgrammeTrackerStore.playlistsFlow.collectAsState()
                        var newName by remember { mutableStateOf("") }
                        AlertDialog(
                            onDismissRequest = { showPlaylistSheet = false },
                            containerColor = ObsidianCard,
                            title = { Text("Add to Playlist", color = TextPrimary, fontWeight = FontWeight.Bold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    playlists.forEach { pl ->
                                        val contains = pl.items.any { it.id == subject.id }
                                        Surface(
                                            onClick = {
                                                com.example.data.repository.ProgrammeTrackerStore.toggleItemInPlaylist(context, pl.id, subject)
                                                android.widget.Toast.makeText(
                                                    context,
                                                    if (!contains) "Added to ${pl.name}" else "Removed from ${pl.name}",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (contains) ElectricBlue.copy(alpha = 0.3f) else SapphireElevated
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(pl.name, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                                Icon(
                                                    imageVector = if (contains) Icons.Filled.Check else Icons.Filled.Add,
                                                    contentDescription = null,
                                                    tint = CyanAccent
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = newName,
                                        onValueChange = { newName = it },
                                        singleLine = true,
                                        placeholder = { Text("New playlist name...", color = TextSecondary) },
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        if (newName.isNotBlank()) {
                                            com.example.data.repository.ProgrammeTrackerStore.createPlaylist(
                                                context = context,
                                                name = newName,
                                                initialItem = subject
                                            )
                                            newName = ""
                                        }
                                        showPlaylistSheet = false
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                                ) { Text(if (newName.isNotBlank()) "Create & Add" else "Done") }
                            }
                        )
                    }

                    // 4. Cast / Characters (tappable -> opens ActorScreen!)
                    if (subject.cast.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (viewModel.isAniFam) "Characters" else "Cast & Crew",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text("Tap for bio", color = CyanAccent, fontSize = 12.sp)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(subject.cast) { actor ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(84.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { selectedActor = actor }
                                        .padding(vertical = 4.dp)
                                        .testTag("cast_member_${actor.name.replace(" ", "_").lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(66.dp)
                                            .clip(CircleShape)
                                            .background(SapphireElevated)
                                    ) {
                                        if (actor.avatar.isNotEmpty()) {
                                            AsyncImage(
                                                model = actor.avatar,
                                                contentDescription = actor.name,
                                                contentScale = ContentScale.Crop,
                                                placeholder = ColorPainter(SapphireElevated),
                                                error = ColorPainter(SapphireElevated),
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Icon(Icons.Filled.Person, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(30.dp))
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = actor.name,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = actor.role.ifEmpty { if (viewModel.isAniFam) "Character" else "Cast" },
                                        fontSize = 10.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    // 5. TV Seasons chips
                    if (subject.isTvShow && !viewModel.isAniFam && viewModel.seasonsList.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(22.dp))
                        Text(
                            text = "Seasons",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(viewModel.seasonsList) { s ->
                                FilterChip(
                                    selected = viewModel.selectedSeason == s,
                                    onClick = { viewModel.loadEpisodesForSeason(s) },
                                    label = { Text("Season $s", fontWeight = FontWeight.SemiBold) },
                                    shape = RoundedCornerShape(20.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ElectricBlue,
                                        selectedLabelColor = Color.White,
                                        containerColor = ObsidianCard,
                                        labelColor = TextSecondary
                                    ),
                                    border = null,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 6. TV Show Episodes List (rounded 24.dp cards + quality/size download picker!)
            if (subject.isTvShow) {
                if (viewModel.isLoadingEpisodes) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CyanAccent, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                        }
                    }
                } else if (viewModel.episodesList.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No episodes available for this season", color = TextSecondary, fontSize = 14.sp)
                        }
                    }
                } else {
                    items(viewModel.episodesList) { ep ->
                        Surface(
                            onClick = {
                                if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                    viewModel.showSupportDialog = true
                                } else {
                                    viewModel.selectEpisode(ep)
                                }
                            },
                            shape = RoundedCornerShape(22.dp),
                            color = ObsidianCard,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = ep.stillPath.ifEmpty { subject.poster },
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    placeholder = ColorPainter(SapphireElevated),
                                    error = ColorPainter(SapphireElevated),
                                    modifier = Modifier
                                        .size(width = 92.dp, height = 58.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Episode ${ep.episodeNumber}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CyanAccent
                                    )
                                    Text(
                                        text = ep.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val epIsUpcoming = com.example.util.ReleaseStateHelper.isFutureRelease(
                                    releaseDate = subject.releaseDate,
                                    year = subject.year,
                                    releaseStatus = subject.releaseStatus
                                )
                                if (!epIsUpcoming) {
                                    IconButton(
                                        onClick = {
                                            if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                                viewModel.showSupportDialog = true
                                            } else {
                                                episodeForDownload = ep
                                                viewModel.fetchEpisodeDownloadQualities(subject, ep)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = "Download Episode",
                                            tint = TextPrimary
                                        )
                                    }
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(ElectricBlue)
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 7. More Like This
            if (viewModel.detailRecommendations.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.padding(top = 22.dp, start = 16.dp, end = 16.dp)) {
                        Text(
                            text = "You Might Also Like",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(viewModel.detailRecommendations) { movie ->
                                MovieGridItem(movie) { viewModel.selectSubject(movie) }
                            }
                        }
                    }
                }
            }

            // 8. Play Store-style Ratings, Stars & Threaded Comments
            item {
                Spacer(modifier = Modifier.height(26.dp))
                MovieReviewsSection(
                    titleId = subject.id,
                    fallbackScoreLabel = subject.rating,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // 9. AdMob Banner (free users only; hidden for Premium)
            item {
                Spacer(modifier = Modifier.height(18.dp))
                AdMobBannerView(
                    isPremium = viewModel.isPaidPremium,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // Movie Download Quality + Size + Rewarded-Ad HD Unlock
        if (showMovieDownloadQualitySheet) {
            DownloadQualityPickerSheet(
                title = "Download Movie",
                subtitle = subject.name,
                qualities = viewModel.downloadQualitiesList,
                isLoading = viewModel.isFetchingDownloadQualities,
                errorMessage = viewModel.downloadQualityError,
                isPaidPremium = viewModel.isPaidPremium,
                durationHint = subject.duration,
                onRequirePremium = {
                    showMovieDownloadQualitySheet = false
                    viewModel.showSubscriptionScreen = true
                },
                onSelectQuality = { stream ->
                    showMovieDownloadQualitySheet = false
                    viewModel.downloadMovieDirect(context, subject, stream.quality)
                },
                onDismiss = { showMovieDownloadQualitySheet = false }
            )
        }

        // Episode Download Quality + Size + Rewarded-Ad HD Unlock
        if (episodeForDownload != null) {
            val ep = episodeForDownload!!
            DownloadQualityPickerSheet(
                title = "Download Episode ${ep.episodeNumber}",
                subtitle = "${subject.name} • S${ep.seasonNumber}E${ep.episodeNumber}",
                qualities = viewModel.downloadQualitiesList,
                isLoading = viewModel.isFetchingDownloadQualities,
                errorMessage = viewModel.downloadQualityError,
                isPaidPremium = viewModel.isPaidPremium,
                durationHint = ep.duration,
                onRequirePremium = {
                    episodeForDownload = null
                    viewModel.showSubscriptionScreen = true
                },
                onSelectQuality = { stream ->
                    episodeForDownload = null
                    viewModel.downloadSingleEpisode(context, subject, ep, stream.quality)
                },
                onDismiss = { episodeForDownload = null }
            )
        }

        if (showAiGuideSheet) {
            SpoilerFreeGuideSheet(
                title = subject.name,
                isTvShow = subject.isTvShow,
                year = subject.year,
                synopsis = subject.description,
                onDismiss = { showAiGuideSheet = false }
            )
        }
    }
}
