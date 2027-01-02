package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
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
import com.example.ui.components.FrostedDownloadProgressDialog
import com.example.ui.components.MovieGridItem
import com.example.ui.components.MovieReviewsSection
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.ImageOptimizer
import com.example.util.ReleaseReminderManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

/**
 * Reusable frosted blue-cyan blockquote card revealed as the user scrolls
 * below the full-screen Movie Card hero.
 */
@Composable
private fun MovieBlockquoteCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color(0xBD0A1B34),
        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.22f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(viewModel: MovieViewModel) {
    val subject = viewModel.selectedSubject ?: return
    val isFav by viewModel.isFavoriteFlow(subject.id).collectAsState(false)
    val context = LocalContext.current

    var showMovieDownloadQualitySheet by remember { mutableStateOf(false) }
    var showFrostedDownloadDialog by remember { mutableStateOf(false) }
    var episodeForDownload by remember { mutableStateOf<Episode?>(null) }
    var showAiGuideSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var selectedActor by remember { mutableStateOf<CastMember?>(null) }
    var showHeroBannerPill by remember { mutableStateOf(true) }
    val trackedItems by com.example.data.repository.ProgrammeTrackerStore.trackedFlow.collectAsState()
    val followedSet by com.example.util.UserSignalsAndRegionManager.followedFlow.collectAsState()
    val isTracked = trackedItems.any { it.targetId == subject.id }
    val reminderScope = rememberCoroutineScope()
    var isReminded by remember(subject.id) {
        mutableStateOf(ReleaseReminderManager.isReminded(context, subject.id))
    }

    val openDeviceCalendarFallback: (Long, String) -> Unit = { dateMillis, label ->
        val calIntent = ReleaseReminderManager.createDeviceCalendarIntent(
            title = subject.name,
            releaseDateMillis = dateMillis,
            description = "${subject.name} releases on DMXplay ($label). Open DMXplay to stream it!"
        )
        runCatching { context.startActivity(calIntent) }
    }

    val calendarConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val token = ReleaseReminderManager.extractAccessTokenFromIntent(context, result.data)
        reminderScope.launch {
            val outcome = ReleaseReminderManager.enableReminder(
                context = context,
                subjectId = subject.id,
                title = subject.name,
                releaseDate = subject.releaseDate,
                year = subject.year,
                explicitAccessToken = token
            )
            isReminded = true
            if (outcome.googleCalendarSynced) {
                val msg = if (outcome.firedImmediately) {
                    "Release alert sent and synced to Google Calendar"
                } else {
                    "Reminder set and synced to Google Calendar"
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(
                    context,
                    "Release alert set! Opening calendar to save task.",
                    Toast.LENGTH_LONG
                ).show()
                openDeviceCalendarFallback(outcome.reminder.releaseDateMillis, outcome.reminder.releaseLabel)
            }
        }
    }

    val activateReminder: () -> Unit = {
        reminderScope.launch {
            when (val auth = ReleaseReminderManager.authorizeGoogleCalendar(context)) {
                is ReleaseReminderManager.CalendarAuthResult.NeedsResolution -> {
                    val req = IntentSenderRequest.Builder(auth.pendingIntent).build()
                    runCatching { calendarConsentLauncher.launch(req) }.onFailure {
                        val outcome = ReleaseReminderManager.enableReminder(
                            context = context,
                            subjectId = subject.id,
                            title = subject.name,
                            releaseDate = subject.releaseDate,
                            year = subject.year
                        )
                        isReminded = true
                        Toast.makeText(context, "Release alert set! Opening calendar to save task.", Toast.LENGTH_LONG).show()
                        openDeviceCalendarFallback(outcome.reminder.releaseDateMillis, outcome.reminder.releaseLabel)
                    }
                }
                is ReleaseReminderManager.CalendarAuthResult.Authorized -> {
                    val outcome = ReleaseReminderManager.enableReminder(
                        context = context,
                        subjectId = subject.id,
                        title = subject.name,
                        releaseDate = subject.releaseDate,
                        year = subject.year,
                        explicitAccessToken = auth.accessToken
                    )
                    isReminded = true
                    val message = if (outcome.googleCalendarSynced) {
                        if (outcome.firedImmediately) "Release alert sent and synced to Google Calendar"
                        else "Reminder set and synced to Google Calendar"
                    } else {
                        "Release alert set! Opening calendar to save task."
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    if (!outcome.googleCalendarSynced) {
                        openDeviceCalendarFallback(outcome.reminder.releaseDateMillis, outcome.reminder.releaseLabel)
                    }
                }
                is ReleaseReminderManager.CalendarAuthResult.Unavailable -> {
                    val accountEmail = runCatching { Firebase.auth.currentUser?.email }.getOrNull()
                    val outcome = ReleaseReminderManager.enableReminder(
                        context = context,
                        subjectId = subject.id,
                        title = subject.name,
                        releaseDate = subject.releaseDate,
                        year = subject.year,
                        accountEmail = accountEmail
                    )
                    isReminded = true
                    val message = if (outcome.firedImmediately) {
                        "Release alert sent! Add to your calendar."
                    } else {
                        "Release alert set! Opening calendar to save task."
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    openDeviceCalendarFallback(outcome.reminder.releaseDateMillis, outcome.reminder.releaseLabel)
                }
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        activateReminder()
    }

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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        val viewportHeight = maxHeight

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 40.dp)
        ) {
            // 1. TRUE FULL-SCREEN Movie Card Hero matching mockup in DMXplay blue-cyan tint
            item {
                val optimalBackdropUrl = remember(subject.backdrop, subject.poster) {
                    val sourceUrl = subject.poster.ifBlank { subject.backdrop.orEmpty() }
                    ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
                }
                val ambientColor = remember(subject.averageHue) {
                    ImageOptimizer.parseAverageHue(subject.averageHue)
                }
                val placeholderPainter = remember(subject.blurHash, ambientColor) {
                    ImageOptimizer.getBlurHashPainter(subject.blurHash, 30, 20)
                        ?: ColorPainter(ambientColor)
                }
                val isUpcomingRelease = remember(subject.id, subject.releaseDate, subject.year, subject.releaseStatus, subject.trailerUrl) {
                    com.example.util.ReleaseStateHelper.isFutureRelease(
                        releaseDate = subject.releaseDate,
                        year = subject.year,
                        releaseStatus = subject.releaseStatus
                    )
                }
                val hasPlayableTrailer = subject.trailerUrl.startsWith("http", ignoreCase = true)
                val ratingRaw = subject.rating?.toDoubleOrNull()
                val ratingOutOfFive = if (ratingRaw != null && ratingRaw > 0.0) {
                    val normalized = if (ratingRaw > 5.0) ratingRaw / 2.0 else ratingRaw
                    String.format(java.util.Locale.US, "%.1f/5", normalized)
                } else {
                    "New"
                }
                val castNames = subject.cast.take(3).map { it.name }.filter { it.isNotBlank() }.joinToString(", ")
                val audioDisplay = when {
                    subject.dubs.isNotEmpty() -> subject.dubs.joinToString(", ")
                    subject.resourceDetectors.isNotEmpty() -> subject.resourceDetectors.joinToString(", ") { it.name }
                    else -> "Original Audio"
                }
                val yearStudioLine = listOfNotNull(
                    subject.year?.takeIf { it.isNotBlank() && it != "Not available" },
                    subject.duration?.takeIf { it.isNotBlank() && it != "Not available" }
                        ?: if (subject.isTvShow) "Series" else "HD Feature"
                ).joinToString("  |  ")

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(viewportHeight)
                        .testTag("movie_card_hero")
                ) {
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
                        modifier = Modifier.matchParentSize()
                    )

                    // Luminous blue-cyan atmospheric gradient matching mockup composition in DMXplay tint
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color(0x6E06142A),
                                        0.20f to Color.Transparent,
                                        0.42f to Color(0x400A2E52),
                                        0.62f to Color(0xB8083052),
                                        0.84f to Color(0xE8062442),
                                        1.0f to ObsidianDark
                                    )
                                )
                            )
                    )

                    // Top bar: Back + sleek optional frosted status pill + Share
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .align(Alignment.TopCenter),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { viewModel.selectedSubject = null },
                                shape = CircleShape,
                                color = Color(0x8806142A),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("detail_close_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = SmoothIcons.Back,
                                        contentDescription = "Back",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "Watch ${subject.name} on DMXplay: https://dmxplay.site/")
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share ${subject.name}"))
                                },
                                shape = CircleShape,
                                color = Color(0x8806142A),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("detail_share_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = SmoothIcons.Share,
                                        contentDescription = "Share",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        if (showHeroBannerPill && viewModel.detailRecommendations.isNotEmpty()) {
                            Surface(
                                onClick = { showHeroBannerPill = false },
                                shape = RoundedCornerShape(22.dp),
                                color = Color(0xCCF1F5F9),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("movie_card_updates_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0A1B34).copy(alpha = 0.1f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Notifications,
                                            contentDescription = null,
                                            tint = Color(0xFF0A1B34),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isUpcomingRelease) "Coming Soon" else "Similar Picks Ready",
                                            color = Color(0xFF0A1628),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${viewModel.detailRecommendations.size} related titles below",
                                            color = Color(0xFF334155),
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text(
                                        text = "Scroll",
                                        color = Color(0xFF475569),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    // Bottom-anchored Movie Detail Blockquote + Sleek Pill Action Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(horizontal = 22.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = subject.name,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            lineHeight = 35.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (yearStudioLine.isNotBlank()) {
                            Text(
                                text = yearStudioLine,
                                color = Color.White.copy(alpha = 0.94f),
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = ratingOutOfFive,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = SmoothIcons.StarRounded,
                                contentDescription = null,
                                tint = Color(0xFFFFC145),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = SmoothIcons.ImdbBadge,
                                contentDescription = "IMDb",
                                tint = Color.Unspecified,
                                modifier = Modifier.height(16.dp)
                            )
                            if (isUpcomingRelease) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "COMING SOON",
                                    color = CyanAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Description",
                            color = CyanAccent,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = subject.description.ifEmpty { "No description available for this title." },
                            fontSize = 13.5.sp,
                            color = Color.White.copy(alpha = 0.92f),
                            lineHeight = 19.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        if (castNames.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Starring:  ",
                                    color = CyanAccent,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = castNames,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Audio:  ",
                                color = CyanAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = audioDisplay,
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (subject.genres.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Genre:  ",
                                    color = CyanAccent,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = subject.genres.joinToString(", "),
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Pill "Watch now" (borderless rounded Play glyph, zero circle!) + Smooth Download Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isUpcomingRelease) {
                                val releaseLabel = com.example.util.ReleaseStateHelper.formatReleaseDateLabel(subject.releaseDate, subject.year)
                                Button(
                                    onClick = { if (hasPlayableTrailer) viewModel.openTrailerPlayer(subject, subject.trailerUrl) },
                                    enabled = hasPlayableTrailer,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xEB050D1E),
                                        contentColor = Color.White,
                                        disabledContainerColor = SapphireElevated,
                                        disabledContentColor = TextSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(58.dp)
                                        .testTag("watch_trailer_button")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (hasPlayableTrailer) "Watch trailer" else releaseLabel,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            maxLines = 1
                                        )
                                        Icon(
                                            imageVector = SmoothIcons.Play,
                                            contentDescription = "Watch Trailer",
                                            tint = CyanAccent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = {
                                        if (isReminded) {
                                            ReleaseReminderManager.removeReminder(context, subject.id)
                                            isReminded = false
                                            Toast.makeText(context, "Reminder removed", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                ) != PackageManager.PERMISSION_GRANTED
                                            if (needsNotifPermission) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                activateReminder()
                                            }
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (isReminded) CyanAccent.copy(alpha = 0.22f) else Color(0xEB050D1E),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isReminded) CyanAccent else CyanAccent.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .size(58.dp)
                                        .testTag("remind_me_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isReminded) {
                                                Icons.Rounded.NotificationsActive
                                            } else {
                                                Icons.Rounded.NotificationsNone
                                            },
                                            contentDescription = if (isReminded) "Remove release reminder" else "Remind me on release",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            } else {
                                Button(
                                    onClick = {
                                        if (viewModel.isCastle && !viewModel.refreshPremiumUnlockStatus()) {
                                            viewModel.showSupportDialog = true
                                        } else if (!subject.isTvShow) {
                                            viewModel.selectMovieDirect()
                                        } else {
                                            viewModel.episodesList.firstOrNull()?.let { viewModel.selectEpisode(it) }
                                        }
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xEB050D1E),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(58.dp)
                                        .testTag("play_movie_button")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (subject.isTvShow) "Watch Ep 1" else "Watch now",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        )
                                        Icon(
                                            imageVector = SmoothIcons.Play,
                                            contentDescription = "Watch now",
                                            tint = CyanAccent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                if (!subject.isTvShow) {
                                    Surface(
                                        onClick = {
                                            if (viewModel.isCastle && !viewModel.refreshPremiumUnlockStatus()) {
                                                viewModel.showSupportDialog = true
                                            } else {
                                                showMovieDownloadQualitySheet = true
                                                viewModel.fetchMovieDownloadQualities(subject)
                                            }
                                        },
                                        shape = CircleShape,
                                        color = Color(0xEB050D1E),
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.30f)),
                                        modifier = Modifier
                                            .size(58.dp)
                                            .testTag("download_movie_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = SmoothIcons.Download,
                                                contentDescription = "Download",
                                                tint = Color.White,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Subtle scroll affordance pointing to below-the-fold blockquotes
                        Text(
                            text = "Swipe up for cast, episodes & actions",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    }
                }
            }

            // 2. Scroll-Revealed Blockquote: Genres + Quick Actions (AI Guide, Favorite, Track, Playlist)
            item {
                MovieBlockquoteCard {
                    val hasCardTrailer = subject.trailerUrl.startsWith("http", ignoreCase = true)
                    if (hasCardTrailer) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { viewModel.openTrailerPlayer(subject, subject.trailerUrl) },
                                shape = RoundedCornerShape(16.dp),
                                color = ElectricBlue.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("movie_card_watch_trailer")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = SmoothIcons.Play,
                                        contentDescription = "Watch Trailer",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Watch Official Trailer",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (com.example.util.MediaSourceRouter.isYouTubeSource(url = subject.trailerUrl)) {
                                Surface(
                                    onClick = {
                                        com.example.util.MediaSourceRouter.requestYouTubeDownload(
                                            title = "${subject.name} (Trailer)",
                                            subtitle = subject.year ?: "Official Trailer",
                                            url = subject.trailerUrl,
                                            thumbnailUrl = subject.backdrop ?: subject.poster
                                        )
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = SapphireElevated,
                                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("movie_card_download_trailer")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download Trailer via YouTube Downloader",
                                            tint = CyanAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Text(
                        text = "Actions & Topics",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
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
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (isFollowing) ElectricBlue.copy(alpha = 0.35f) else SapphireElevated,
                                    border = BorderStroke(1.dp, if (isFollowing) CyanAccent else BorderGlow.copy(alpha = 0.55f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (isFollowing) "✓ $genre" else "+ $genre",
                                            fontSize = 12.sp,
                                            fontWeight = if (isFollowing) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isFollowing) CyanAccent else TextPrimary.copy(alpha = 0.92f),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showAiGuideSheet = true },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ElectricBlue.copy(alpha = 0.2f),
                                contentColor = CyanAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("detail_ai_guide_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guide", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
                                .size(48.dp)
                                .testTag("detail_favorite_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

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
                            border = BorderStroke(1.dp, if (isTracked) CyanAccent else BorderGlow.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isTracked) ElectricBlue.copy(alpha = 0.25f) else ObsidianCard,
                                contentColor = if (isTracked) CyanAccent else TextPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("detail_track_button")
                        ) {
                            Icon(
                                imageVector = if (isTracked) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                                contentDescription = "Track",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isTracked) "Tracking" else "Track Release", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { showPlaylistSheet = true },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianCard,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("detail_add_playlist_button")
                        ) {
                            Icon(SmoothIcons.StackedVideos, contentDescription = "Add to Playlist", modifier = Modifier.size(18.dp), tint = CyanAccent)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Playlist", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 3. Scroll-Revealed Blockquote: Cast & Crew
            if (subject.cast.isNotEmpty()) {
                item {
                    MovieBlockquoteCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cast & Crew",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text("Tap for bio", color = CyanAccent, fontSize = 12.sp)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(subject.cast) { actor ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(82.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { selectedActor = actor }
                                        .padding(vertical = 4.dp)
                                        .testTag("cast_member_${actor.name.replace(" ", "_").lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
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
                                                Icon(Icons.Rounded.Person, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(28.dp))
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
                                        text = actor.role.ifEmpty { "Cast" },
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
                }
            }

            // 4. Scroll-Revealed Blockquote: Seasons & Episodes (for TV shows)
            if (subject.isTvShow) {
                item {
                    MovieBlockquoteCard {
                        Text(
                            text = "Seasons & Episodes",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        if (viewModel.seasonsList.isNotEmpty()) {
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

                        if (viewModel.isLoadingEpisodes) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = CyanAccent, modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                            }
                        } else if (viewModel.episodesList.isEmpty()) {
                            Text(
                                text = "No episodes available for this season",
                                color = TextSecondary,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                viewModel.episodesList.forEach { ep ->
                                    Surface(
                                        onClick = {
                                            if (viewModel.isCastle && !viewModel.refreshPremiumUnlockStatus()) {
                                                viewModel.showSupportDialog = true
                                            } else {
                                                viewModel.selectEpisode(ep)
                                            }
                                        },
                                        shape = RoundedCornerShape(20.dp),
                                        color = ObsidianCard.copy(alpha = 0.85f),
                                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            AsyncImage(
                                                model = ep.stillPath.ifEmpty { subject.poster },
                                                contentDescription = ep.title,
                                                contentScale = ContentScale.Crop,
                                                placeholder = ColorPainter(SapphireElevated),
                                                error = ColorPainter(SapphireElevated),
                                                modifier = Modifier
                                                    .size(width = 88.dp, height = 56.dp)
                                                    .clip(RoundedCornerShape(12.dp))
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
                                                        if (viewModel.isCastle && !viewModel.refreshPremiumUnlockStatus()) {
                                                            viewModel.showSupportDialog = true
                                                        } else {
                                                            episodeForDownload = ep
                                                            viewModel.fetchEpisodeDownloadQualities(subject, ep)
                                                        }
                                                    }
                                                ) {
                                                    Icon(
                                                        SmoothIcons.Download,
                                                        contentDescription = "Download Episode",
                                                        tint = TextPrimary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    SmoothIcons.Play,
                                                    contentDescription = "Play",
                                                    tint = CyanAccent,
                                                    modifier = Modifier.size(20.dp)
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

            // 5. Scroll-Revealed Blockquote: More Like This
            if (viewModel.detailRecommendations.isNotEmpty()) {
                item {
                    MovieBlockquoteCard {
                        Text(
                            text = "You Might Also Like",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(viewModel.detailRecommendations) { movie ->
                                MovieGridItem(movie) { viewModel.selectSubject(movie) }
                            }
                        }
                    }
                }
            }

            // 6. Scroll-Revealed Blockquote: Ratings & Comments
            item {
                MovieBlockquoteCard {
                    MovieReviewsSection(
                        titleId = subject.id,
                        fallbackScoreLabel = subject.rating
                    )
                }
            }

            // 7. Google AdMob Inline Banner Slot
            item {
                AdMobBannerView(
                    isPremium = viewModel.isPaidPremium,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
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
                                        imageVector = if (contains) Icons.Rounded.Check else Icons.Rounded.Add,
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
                    showFrostedDownloadDialog = true
                },
                onDismiss = { showMovieDownloadQualitySheet = false }
            )
        }

        if (showFrostedDownloadDialog) {
            val activeDl = (viewModel.inAppDownloads + viewModel.activeDownloads).firstOrNull {
                it.title.contains(subject.name.take(18), ignoreCase = true)
            } ?: viewModel.inAppDownloads.lastOrNull()
            val progressFrac = if (activeDl != null) (activeDl.progress / 100f).coerceIn(0.03f, 1f) else 0.08f
            val downloadedMb = (activeDl?.downloadedBytes ?: 0L) / (1024.0 * 1024.0)
            val totalMb = (activeDl?.totalBytes ?: 0L) / (1024.0 * 1024.0)
            val sizeLabel = if (totalMb > 0.1) {
                String.format(java.util.Locale.US, "%.0fMB/%.0fMB", downloadedMb, totalMb)
            } else {
                "Starting..."
            }
            val statusLabel = when {
                activeDl == null -> "Preparing stream..."
                activeDl.progress >= 100 -> "Completed"
                else -> "${activeDl.progress}%"
            }
            FrostedDownloadProgressDialog(
                title = subject.name,
                description = subject.description,
                posterUrl = subject.poster,
                progressFraction = progressFrac,
                downloadedLabel = sizeLabel,
                etaLabel = statusLabel,
                onCancelDownload = {
                    if (activeDl != null) {
                        viewModel.cancelAnyDownload(context, activeDl)
                    }
                    showFrostedDownloadDialog = false
                },
                onContinue = { showFrostedDownloadDialog = false },
                onDismiss = { showFrostedDownloadDialog = false }
            )
        }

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
