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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.rounded.*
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt


import com.example.ui.player.*
import com.example.firebase.authStateFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SplashScreen(
    isReady: Boolean,
    livePosterUrls: List<String> = emptyList(),
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    var startAnimation by remember { mutableStateOf(false) }
    val cachedPosters = remember(livePosterUrls) {
        val stored = com.example.util.SplashPosterCache.getCachedPosters(context)
        (livePosterUrls + stored).filter { it.startsWith("http") }.distinct().take(12)
    }

    val alphaAnim by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 360),
        label = "splash_fade_in"
    )
    val scaleAnim by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.88f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.78f,
            stiffness = 220f
        ),
        label = "splash_scale"
    )
    val driftTransition = rememberInfiniteTransition(label = "splash_poster_drift")
    val driftY by driftTransition.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "splash_drift_y"
    )
    val pulseAlpha by driftTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "splash_halo_pulse"
    )

    LaunchedEffect(Unit) {
        startAnimation = true
    }

    LaunchedEffect(isReady) {
        val startTime = System.currentTimeMillis()
        val minDisplayTimeMs = 950L
        val maxWaitTimeMs = 2100L

        while (isActive) {
            val elapsed = System.currentTimeMillis() - startTime
            if (isReady && elapsed >= minDisplayTimeMs) {
                onFinish()
                break
            }
            if (elapsed >= maxWaitTimeMs) {
                onFinish()
                break
            }
            delay(40L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1B3D),
                        ObsidianDark,
                        Color(0xFF030711)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Dynamic angled wall of latest cached Movie & Series poster cards
        val tileFallbacks = listOf(
            listOf(Color(0xFF17356B), Color(0xFF0B1C3A)),
            listOf(Color(0xFF0F2D54), Color(0xFF081830)),
            listOf(Color(0xFF1E3F78), Color(0xFF0D2144))
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .rotate(-8f)
                .scale(1.26f)
                .offset(y = driftY.dp)
                .alpha(0.62f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(4) { rowIdx ->
                val rowShift = if (rowIdx % 2 == 0) -14.dp else 14.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .offset(x = rowShift),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    repeat(3) { colIdx ->
                        val cardIdx = rowIdx * 3 + colIdx
                        val posterUrl = cachedPosters.takeIf { it.isNotEmpty() }?.get(cardIdx % cachedPosters.size)
                        val pair = tileFallbacks[(rowIdx + colIdx) % tileFallbacks.size]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(pair))
                                .border(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.18f),
                                            RoyalBlueGlow.copy(alpha = 0.25f),
                                            Color.Transparent
                                        )
                                    ),
                                    shape = RoundedCornerShape(22.dp)
                                )
                        ) {
                            if (!posterUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(context)
                                        .data(posterUrl)
                                        .crossfade(true)
                                        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                                        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                                        .build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Black.copy(alpha = 0.12f),
                                                    Color(0xFF060B16).copy(alpha = 0.42f)
                                                )
                                            )
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Deep obsidian frosted vignette + central electric-blue aura
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF060B16).copy(alpha = 0.72f),
                            Color(0xFF060B16).copy(alpha = 0.90f),
                            Color(0xFF040812).copy(alpha = 0.96f)
                        )
                    )
                )
        )

        // Centered frosted glass emblem badge (Logo ONLY — no DMXplay wordmark)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .alpha(alphaAnim)
                .scale(scaleAnim)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .alpha(pulseAlpha)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    ElectricBlue.copy(alpha = 0.42f),
                                    CyanAccent.copy(alpha = 0.16f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .obsidianGlassSurface(
                            shape = RoundedCornerShape(32.dp),
                            alpha = 0.72f,
                            borderWidth = 1.25.dp,
                            glowAccent = CyanAccent
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(id = R.drawable.ic_app_logo),
                        contentDescription = "DMXplay Logo",
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(22.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            // New official slogan pill
            ObsidianGlassPill(
                glowAccent = RoyalBlueGlow,
                alpha = 0.68f
            ) {
                Text(
                    text = APP_SLOGAN,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    color = TextPrimary.copy(alpha = 0.95f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Sleek thin glowing progress bar
            LinearProgressIndicator(
                modifier = Modifier
                    .width(116.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50)),
                color = CyanAccent,
                trackColor = Color.White.copy(alpha = 0.14f)
            )
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MovieBoxApp(viewModel: MovieViewModel) {
    val context = LocalContext.current
    val trending by viewModel.trendingMovies.collectAsState()
    val categoryMovies by viewModel.categoryMovies.collectAsState()

    val livePosterUrls = remember(trending, categoryMovies) {
        (trending + categoryMovies)
            .mapNotNull { it.poster.takeIf { url -> url.startsWith("http") } ?: it.backdrop?.takeIf { url -> url.startsWith("http") } }
            .distinct()
            .take(18)
    }

    // Automatically cache latest movies & series thumbnails every time fresh feeds load
    LaunchedEffect(livePosterUrls) {
        if (livePosterUrls.isNotEmpty()) {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.util.SplashPosterCache.updateAndPrefetch(context, livePosterUrls)
            }
        }
    }

    val isContentReady = remember(trending, categoryMovies, viewModel.isDashboardLoading) {
        (trending.isNotEmpty() || categoryMovies.isNotEmpty()) && !viewModel.isDashboardLoading
    }

    var showSplash by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val appPrefs = remember(context) { com.example.data.preferences.PreferencesManager(context) }
    var guestModeAccepted by remember { mutableStateOf(appPrefs.guestModeAccepted) }
    var authRefreshTick by remember { mutableIntStateOf(0) }
    val launchAuthUser by remember {
        com.google.firebase.auth.FirebaseAuth.getInstance().authStateFlow()
    }.collectAsStateWithLifecycle(
        initialValue = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
    )
    val effectiveAuthUser = remember(launchAuthUser, authRefreshTick) {
        launchAuthUser ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
    }

    LaunchedEffect(effectiveAuthUser?.uid) {
        if (effectiveAuthUser != null && guestModeAccepted) {
            appPrefs.guestModeAccepted = false
            guestModeAccepted = false
        } else if (effectiveAuthUser != null && appPrefs.guestModeAccepted) {
            appPrefs.guestModeAccepted = false
        }
    }

    val launchDestination = when {
        showSplash -> "splash"
        effectiveAuthUser != null -> "main_${effectiveAuthUser.uid}"
        guestModeAccepted -> "main_${com.example.data.preferences.PreferencesManager.GUEST_USER_ID}"
        else -> "auth"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Invisible background YouTube Music embed controller synced to the existing audio player UI
            com.example.music.YouTubeAudioBridgeHost()

            AnimatedContent(
                targetState = launchDestination,
                transitionSpec = {
                    fadeIn(animationSpec = tween(420)) with
                    fadeOut(animationSpec = tween(420))
                },
                label = "splash_auth_main_transition"
            ) { dest ->
                when {
                    dest == "splash" -> {
                        SplashScreen(
                            isReady = isContentReady,
                            livePosterUrls = livePosterUrls,
                            onFinish = { showSplash = false }
                        )
                    }
                    dest == "auth" -> {
                        AuthSheet(
                            viewModel = viewModel,
                            initialRegisterMode = false,
                            isMandatoryLanding = true,
                            onDismiss = {
                                val signedIn = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                                if (signedIn != null) {
                                    appPrefs.guestModeAccepted = false
                                    guestModeAccepted = false
                                    authRefreshTick++
                                }
                            },
                            onContinueAsGuest = {
                                appPrefs.activeUserId = com.example.data.preferences.PreferencesManager.GUEST_USER_ID
                                appPrefs.guestModeAccepted = true
                                guestModeAccepted = true
                            }
                        )
                    }
                    else -> {
                        val uid = effectiveAuthUser?.uid ?: com.example.data.preferences.PreferencesManager.GUEST_USER_ID
                        key(uid) {
                            MainContent(viewModel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockoutScreen(viewModel: MovieViewModel) {
    var passwordInput by remember { mutableStateOf("") }
    var loginError by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1733),
                        ObsidianDark
                    )
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            // Earth/Globe Icon that represents geofencing
            Icon(
                imageVector = Icons.Filled.PublicOff,
                contentDescription = "Geofenced",
                tint = CinematicRed,
                modifier = Modifier
                    .size(96.dp)
                    .padding(bottom = 16.dp)
            )

            Text(
                text = "Service Restriction",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // Clickable text to unlock developer mode
            Text(
                text = "This application is not available in your current region.",
                fontSize = 15.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .clickable(onClick = {
                        viewModel.passwordAttempts++
                        if (viewModel.passwordAttempts >= 10) {
                            viewModel.showPasswordDialog = true
                        }
                    })
                    .testTag("lockout_message")
            )

            Spacer(modifier = Modifier.height(40.dp))

            // User friendly help block for development environments
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "STUDIO EMULATOR MODE ACTIVE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentAmber,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "To bypass geographic carrier restrictions, tap the message above 10 times and enter security access key or use the Auto-Bypass below.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            viewModel.submitDeveloperPassword("or666")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auto_bypass_button")
                    ) {
                        Icon(Icons.Filled.Terminal, contentDescription = "Bypass", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Auto-Bypass Lockout", fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        // Lab password popup dialog
        if (viewModel.showPasswordDialog) {
            AlertDialog(
                onDismissRequest = { viewModel.showPasswordDialog = false },
                title = { Text("Laboratory Security Gateway", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Enter decryption or bypass developer credentials:", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 12.dp))
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Gateway Key") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedBorderColor = CinematicRed,
                                unfocusedBorderColor = TextSecondary
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("password_input")
                        )
                        if (loginError) {
                            Text("Invalid security key. Hint: 'or666'", color = CinematicRed, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val success = viewModel.submitDeveloperPassword(passwordInput)
                            if (success) {
                                loginError = false
                            } else {
                                loginError = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                    ) {
                        Text("Verify Key")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.showPasswordDialog = false }) {
                        Text("Cancel", color = TextSecondary)
                    }
                },
                containerColor = ObsidianCard
            )
        }
    }
}

@Composable
fun WhatsAppJoinDialog(
    onDismiss: () -> Unit,
    whatsAppUrl: String = com.example.data.preferences.PreferencesManager.WHATSAPP_CHANNEL_URL
) {
    val context = LocalContext.current

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceVariantDark)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = "DMXplay Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(76.dp)
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = buildAnnotatedString {
                        append("Join the DMX")
                        withStyle(SpanStyle(color = CyanAccent)) {
                            append("play")
                        }
                        append(" Community")
                    },
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Follow our official WhatsApp Channel for new releases, title requests, app updates, and direct community announcements.",
                    color = TextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(whatsAppUrl))
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Could not open WhatsApp: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(ElectricBlue, CyanAccent)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .testTag("join_whatsapp_channel_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    contentPadding = PaddingValues()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forum,
                            contentDescription = "WhatsApp Channel",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Join WhatsApp Channel",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Maybe later",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun ForceUpdateFullScreen(
    updateInfo: com.example.ui.viewmodel.AppUpdateInfo,
    isDownloading: Boolean,
    progress: Int,
    statusText: String,
    onUpdateClick: () -> Unit,
    onGoToDownloads: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            // Standalone App Logo sitting cleanly on dark background
            Image(
                painter = painterResource(id = R.drawable.ic_app_logo),
                contentDescription = "DMXplay",
                modifier = Modifier.size(100.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Update Required to Continue",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Version ${updateInfo.latestVersionName} is now available",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = CinematicRed
            )

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "What's New in this update:",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = updateInfo.changelog.ifEmpty { "Critical improvements, stream playback fixes, and security updates." },
                        color = Color(0xFFB0B3B8),
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            if (isDownloading) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LinearProgressIndicator(
                        progress = { if (progress > 0) progress / 100f else 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = CinematicRed,
                        trackColor = Color(0xFF333338)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (statusText.isNotEmpty()) "Downloading: $statusText" else "Downloading update...",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                Button(
                    onClick = onUpdateClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Download",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Update Now",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                val updateSiteContext = LocalContext.current
                OutlinedButton(
                    onClick = {
                        try {
                            val intent = android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://www.dmxplay.site/")
                            ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
                            updateSiteContext.startActivity(intent)
                        } catch (_: Exception) {}
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF3A3B40))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = "Website",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Download from Website",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onGoToDownloads,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF3A3B40))
                ) {
                    Icon(
                        imageVector = Icons.Filled.DownloadDone,
                        contentDescription = "Offline Downloads",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Watch Offline Downloads",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun AppUpdateDialog(
    updateInfo: com.example.ui.viewmodel.AppUpdateInfo,
    isDownloading: Boolean,
    progress: Int,
    statusText: String,
    onUpdateClick: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = {
            if (!isDownloading) onDismiss()
        },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = SapphireElevated),
            elevation = CardDefaults.cardElevation(defaultElevation = 14.dp),
            border = BorderStroke(1.dp, BorderGlow)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // App Logo / Update Icon
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(CyanAccent.copy(alpha = 0.16f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = "Update",
                        tint = CyanAccent,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "New Version Available",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Version ${updateInfo.latestVersionName}",
                    color = CinematicRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (updateInfo.changelog.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = updateInfo.changelog,
                            color = Color(0xFFB0B3B8),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "A new update is available with improvements and fixes.",
                        color = Color(0xFFB0B3B8),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                if (isDownloading) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LinearProgressIndicator(
                            progress = { if (progress > 0) progress / 100f else 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = CinematicRed,
                            trackColor = Color(0xFF333338)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (statusText.isNotEmpty()) "Downloading: $statusText" else "Downloading update...",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Button(
                        onClick = onUpdateClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = "Download",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Download & Install",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val updateSiteContext = LocalContext.current
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://www.dmxplay.site/")
                                ).apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }
                                updateSiteContext.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF3A3B40))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = "Website",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Download from Website",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Later",
                            color = Color(0xFF8E8E93),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MainContent(viewModel: MovieViewModel) {
    val context = LocalContext.current
    val navPrefs = remember(context) { com.example.data.preferences.PreferencesManager(context) }
    var isAdultModeEnabled by remember { mutableStateOf(navPrefs.adultModeEnabled) }
    var isKidModeActive by remember { mutableStateOf(navPrefs.isKidMode) }
    val isVaultUnlocked by com.example.vault.IncognitoVaultManager.isUnlocked.collectAsStateWithLifecycle()
    var activeTab by remember {
        mutableStateOf(if (isAdultModeEnabled && !isKidModeActive) "adult_mode" else "home")
    } // home, search, adult_mode, watchlist, history, account, chats
    var pendingChatRoomId by remember { mutableStateOf<String?>(null) }
    var unreadChatAlerts by remember { mutableIntStateOf(0) }
    var liveChatBannerAlert by remember { mutableStateOf<com.example.firebase.ChatAlertDoc?>(null) }
    val seenAlertIds = remember { mutableStateListOf<String>() }
    val updateInfo = viewModel.availableUpdateInfo
    val isForceUpdateActive = updateInfo?.isForceUpdate == true
    var forceUpdateAllowDownloadsOnly by remember { mutableStateOf(false) }

    val chatAuthUser by remember { com.google.firebase.auth.FirebaseAuth.getInstance().authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser)

    LaunchedEffect(isKidModeActive, isAdultModeEnabled) {
        if (isKidModeActive && isAdultModeEnabled) {
            navPrefs.adultModeEnabled = false
            isAdultModeEnabled = false
            if (activeTab == "adult_mode") activeTab = "home"
        }
    }

    LaunchedEffect(chatAuthUser?.uid) {
        val uid = chatAuthUser?.uid
        unreadChatAlerts = 0
        liveChatBannerAlert = null
        seenAlertIds.clear()
        if (uid.isNullOrBlank()) return@LaunchedEffect
        val repo = com.example.firebase.SocialChatRepository(context.applicationContext)
        repo.ensurePublicProfile(
            tierLabel = if (viewModel.isPremiumUnlocked) "PREMIUM" else "FREE"
        )
        var initialLoad = true
        repo.observeMyAlerts(uid).collect { list ->
            unreadChatAlerts = list.count { !it.readState }
            if (initialLoad) {
                list.forEach { if (it.id.isNotBlank()) seenAlertIds.add(it.id) }
                initialLoad = false
            } else {
                val newest = list.firstOrNull { !it.readState && it.id.isNotBlank() && it.id !in seenAlertIds }
                if (newest != null) {
                    seenAlertIds.add(newest.id)
                    if (activeTab != "chats") {
                        liveChatBannerAlert = newest
                    }
                    com.example.util.AppNotificationHelper.showChatAlertNotification(
                        context = context,
                        notificationId = 9200 + (newest.id.hashCode() and 0x3FF),
                        title = newest.title,
                        message = newest.preview,
                        roomId = newest.roomId
                    )
                }
            }
        }
    }
    val prefs = remember(context) { context.getSharedPreferences("app_settings_prefs", android.content.Context.MODE_PRIVATE) }
    val lastShownMillis = remember { prefs.getLong("last_whatsapp_prompt_timestamp", 0L) }
    val cooldownPeriodMillis = 168L * 60 * 60 * 1000 // 168 hours (7 days)
    val shouldPromptWhatsApp = remember { (System.currentTimeMillis() - lastShownMillis) >= cooldownPeriodMillis }
    var showWhatsAppDialog by rememberSaveable { mutableStateOf(shouldPromptWhatsApp) }
    var lastBackPressTime by remember { mutableStateOf(0L) }
    var isBottomBarVisible by remember { mutableStateOf(true) }

    val coroutineScopeMain = rememberCoroutineScope()
    val locationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        coroutineScopeMain.launch {
            com.example.util.UserSignalsAndRegionManager.detectRegion(context, forceGps = granted)
        }
    }

    LaunchedEffect(Unit) {
        com.example.data.repository.ProgrammeTrackerStore.ensureLoaded(context)
        com.example.util.UserSignalsAndRegionManager.init(context)
        if (com.example.util.UserSignalsAndRegionManager.shouldPromptGpsOnFirstLaunch(context)) {
            com.example.util.UserSignalsAndRegionManager.markGpsPromptShown(context)
            locationPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        } else {
            com.example.util.UserSignalsAndRegionManager.detectRegion(context, forceGps = false)
        }
    }

    LaunchedEffect(activeTab) {
        isBottomBarVisible = true
    }

    val nestedScrollConnection = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
            ): Offset {
                if (available.y < -12f) {
                    isBottomBarVisible = false
                } else if (available.y > 12f) {
                    isBottomBarVisible = true
                }
                return Offset.Zero
            }
        }
    }

    // Back navigation across tabs
    BackHandler(enabled = activeTab == "manage_categories" || activeTab == "history" || activeTab == "inbox" || activeTab == "watchlist" || activeTab == "ai_key_billing") {
        activeTab = "settings"
    }

    BackHandler(enabled = activeTab == "yt_downloader") {
        activeTab = "home"
    }

    BackHandler(enabled = activeTab == "download" && !isForceUpdateActive) {
        activeTab = "settings"
    }

    BackHandler(enabled = activeTab == "adult_mode") {
        activeTab = if (isAdultModeEnabled) "home" else "incognito_vault"
    }

    BackHandler(
        enabled = activeTab != "home" &&
            activeTab != "manage_categories" &&
            activeTab != "history" &&
            activeTab != "inbox" &&
            activeTab != "watchlist" &&
            activeTab != "download" &&
            activeTab != "adult_mode"
    ) {
        activeTab = "home"
    }

    // Cancel loading stream links on back
    BackHandler(enabled = viewModel.isPlaybackLoading) {
        viewModel.isPlaybackLoading = false
        viewModel.playInfo = null
    }

    // Double-tap back on home screen to exit app safely
    BackHandler(
        enabled = activeTab == "home" &&
            viewModel.selectedSubject == null &&
            viewModel.playInfo == null &&
            viewModel.playingDownloadedFile == null &&
            !viewModel.showSubscriptionScreen &&
            !viewModel.isPlaybackLoading
    ) {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastBackPressTime < 2000L) {
            (context as? android.app.Activity)?.finish()
        } else {
            lastBackPressTime = currentTime
            android.widget.Toast.makeText(context, "Press back again to exit", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    var showFloatingAiButton by remember { mutableStateOf(navPrefs.showFloatingAiButton) }

    val setAdultModeEnabled: (Boolean) -> Unit = { enabled ->
        isAdultModeEnabled = enabled && !isKidModeActive
        navPrefs.adultModeEnabled = isAdultModeEnabled
        if (isAdultModeEnabled) {
            activeTab = "adult_mode"
        } else if (activeTab == "adult_mode") {
            if (viewModel.isMusic) viewModel.switchProvider(navPrefs.lastVideoProvider)
            activeTab = "home"
        }
    }

    val musicViewModel: com.example.ui.viewmodel.MusicViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    var showGlobalMusicFullPlayer by remember { mutableStateOf(false) }
    var globalTrackForPlaylistSheet by remember { mutableStateOf<com.example.data.model.MusicTrack?>(null) }
    var showGlobalCreatePlaylistDialog by remember { mutableStateOf(false) }
    var globalPendingTrackAfterCreate by remember { mutableStateOf<com.example.data.model.MusicTrack?>(null) }

    val currentMusicTrack by com.example.music.MusicPlayerController.currentTrack.collectAsState()
    val isMusicPlaying by com.example.music.MusicPlayerController.isPlaying.collectAsState()
    val isMusicBuffering by com.example.music.MusicPlayerController.isBuffering.collectAsState()
    val musicPositionMs by com.example.music.MusicPlayerController.positionMs.collectAsState()
    val musicDurationMs by com.example.music.MusicPlayerController.durationMs.collectAsState()
    val requestedArtistName by com.example.music.MusicPlayerController.requestedArtist.collectAsState()
    val autoSkipNotice by com.example.music.MusicPlayerController.autoSkipNotice.collectAsState()

    LaunchedEffect(Unit) {
        com.example.ai.UnifiedAiService.initialize(context)
        com.example.firebase.SocialEngagementRepository.ensureLoaded(context)
        com.example.data.repository.RewardsRepository.ensureLoaded(context)
    }

    LaunchedEffect(chatAuthUser?.uid) {
        if (!chatAuthUser?.uid.isNullOrBlank()) {
            com.example.ai.UnifiedAiService.resetBannerForNewSignup(context)
            com.example.firebase.SocialEngagementRepository.ensureLoaded(context)
            com.example.data.repository.RewardsRepository.ensureLoaded(context)
        }
    }

    LaunchedEffect(autoSkipNotice) {
        val msg = autoSkipNotice ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        com.example.music.MusicPlayerController.clearAutoSkipNotice()
    }

    val musicUserPlaylists by musicViewModel.userPlaylists.collectAsState()
    val musicAllPlaylistTracks by musicViewModel.allPlaylistTracks.collectAsState()
    val musicLikedTracks by musicViewModel.likedTracks.collectAsState()

    val isCurrentMusicLiked = remember(currentMusicTrack, musicLikedTracks) {
        val t = currentMusicTrack ?: return@remember false
        val dbId = "${t.source.id}_${t.id}"
        musicLikedTracks.any { it.trackId == dbId }
    }

    LaunchedEffect(currentMusicTrack) {
        if (currentMusicTrack == null) {
            showGlobalMusicFullPlayer = false
        }
    }

    LaunchedEffect(viewModel.activeProvider) {
        if (viewModel.activeProvider == com.example.data.preferences.PreferencesManager.PROVIDER_MUSIC && !isAdultModeEnabled) {
            activeTab = "music"
        } else if (viewModel.activeProvider.isNotBlank()) {
            navPrefs.lastVideoProvider = viewModel.activeProvider
        }
    }

    val openMusicMode: () -> Unit = {
        activeTab = "music"
    }
    val handleTabSelection: (String) -> Unit = { tabId ->
        if (tabId == "adult_mode") {
            if (!isKidModeActive) activeTab = tabId
        } else if (tabId == "music") {
            activeTab = "music"
        } else {
            if ((tabId == "home" || tabId == "search" || tabId == "livetv") && viewModel.isMusic) {
                viewModel.switchProvider(navPrefs.lastVideoProvider)
            }
            activeTab = tabId
        }
    }

    val historyItems by viewModel.historyList.collectAsState()
    val isTelevisionDevice = remember(context) { com.example.util.DeviceFormFactor.isTelevision(context) }
    val isWatchDevice = remember(context) { com.example.util.DeviceFormFactor.isWatch(context) }
    var forceFullUiOnWatch by rememberSaveable { mutableStateOf(false) }

    if (isWatchDevice && !forceFullUiOnWatch &&
        viewModel.selectedSubject == null &&
        viewModel.playInfo == null &&
        viewModel.playingDownloadedFile == null &&
        !viewModel.isLiveTvPlaying
    ) {
        WatchCompanionScreen(
            viewModel = viewModel,
            onOpenLiveTv = {
                forceFullUiOnWatch = true
                handleTabSelection("livetv")
            },
            onOpenMusic = {
                forceFullUiOnWatch = true
                openMusicMode()
            },
            onOpenFullApp = {
                forceFullUiOnWatch = true
            }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianDark)) {
        val isWideScreen = isTelevisionDevice || maxWidth >= 600.dp
        val canShowNav = !showGlobalMusicFullPlayer &&
            viewModel.playInfo == null &&
            viewModel.playingDownloadedFile == null &&
            !viewModel.isLiveTvPlaying &&
            !viewModel.showSubscriptionScreen &&
            activeTab != "ai" &&
            activeTab != "inbox" &&
            activeTab != "chats" &&
            activeTab != "incognito_vault" &&
            !(activeTab == "adult_mode" && !isVaultUnlocked)

        Row(modifier = Modifier.fillMaxSize()) {
            // PrimeVision-inspired dark-sapphire sidebar for tablets & wide displays
            if (isWideScreen && canShowNav) {
                TabletSidebarRail(
                    activeTab = activeTab,
                    isForceUpdateActive = isForceUpdateActive,
                    isAdultModeEnabled = isAdultModeEnabled,
                    isKidModeActive = isKidModeActive,
                    unreadChatAlerts = unreadChatAlerts,
                    historyItems = historyItems,
                    onSelectTab = handleTabSelection,
                    onResumeItem = { entry ->
                        viewModel.selectSubject(
                            MovieSubject(
                                id = entry.subjectId,
                                name = entry.name,
                                poster = entry.poster,
                                isTvShow = entry.isTvShow
                            )
                        )
                    }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .nestedScroll(nestedScrollConnection)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (activeTab) {
                        "home" -> HomeScreen(
                            viewModel = viewModel,
                            onNavigateToLiveTv = { activeTab = "livetv" },
                            onNavigateToAi = { activeTab = "ai" },
                            onNavigateToSearch = { activeTab = "search" },
                            onNavigateToHistory = { activeTab = "history" },
                            onNavigateToWatchlist = { activeTab = "watchlist" },
                            onNavigateToMusic = openMusicMode,
                            onNavigateToPlaylists = { activeTab = "playlists" },
                            onNavigateToScheduled = { activeTab = "scheduled" },
                            onNavigateToWhatsNew = { activeTab = "whats_new" },
                            onNavigateToGenres = { activeTab = "genres" },
                            onNavigateToNotifications = { activeTab = "notifications" },
                            onNavigateToStats = { activeTab = "stats" },
                            onNavigateToDownloader = { activeTab = "yt_downloader" },
                            onNavigateToAiKey = { activeTab = "ai_key_billing" },
                            isKidMode = isKidModeActive
                        )
                        "playlists" -> com.example.ui.screens.hubs.PlaylistsHubScreen(
                            viewModel = viewModel,
                            onOpenMusicTab = openMusicMode,
                            onOpenWatchlist = { activeTab = "watchlist" },
                            onBack = { activeTab = "home" }
                        )
                        "scheduled" -> com.example.ui.screens.hubs.ScheduledScreen(
                            viewModel = viewModel,
                            onOpenLiveTv = { activeTab = "livetv" },
                            onBack = { activeTab = "home" }
                        )
                        "whats_new" -> com.example.ui.screens.hubs.WhatsNewReleasesScreen(
                            viewModel = viewModel,
                            onBack = { activeTab = "home" }
                        )
                        "genres" -> com.example.ui.screens.hubs.GenresMoodsScreen(
                            viewModel = viewModel,
                            onOpenSearchWithQuery = { activeTab = "search" },
                            onOpenMusicTab = openMusicMode,
                            onBack = { activeTab = "home" }
                        )
                        "notifications" -> com.example.ui.screens.hubs.NotificationsRemindersScreen(
                            viewModel = viewModel,
                            onOpenDownloads = { activeTab = "settings" },
                            onOpenScheduled = { activeTab = "scheduled" },
                            onBack = { activeTab = "home" }
                        )
                        "stats" -> com.example.ui.screens.hubs.ContinueWatchingStatsScreen(
                            viewModel = viewModel,
                            onOpenHistory = { activeTab = "history" },
                            onOpenDownloads = { activeTab = "settings" },
                            onBack = { activeTab = "home" }
                        )
                        "search" -> SearchScreen(viewModel)
                        "music" -> com.example.ui.music.MusicPage(
                            onOpenSettings = { activeTab = "settings" },
                            onExitToHome = { handleTabSelection("home") },
                            onRequestAddToPlaylist = { globalTrackForPlaylistSheet = it },
                            onRequestCreatePlaylist = { pending ->
                                globalPendingTrackAfterCreate = pending
                                showGlobalCreatePlaylistDialog = true
                            },
                            isBlockedByOverlay = showGlobalMusicFullPlayer ||
                                viewModel.selectedSubject != null ||
                                viewModel.playInfo != null ||
                                viewModel.playingDownloadedFile != null ||
                                viewModel.showSubscriptionScreen,
                            musicViewModel = musicViewModel
                        )
                        "ai" -> AiAssistantScreen(
                            onSearchTitle = { q ->
                                viewModel.searchQuery = q
                                viewModel.searchMovies(q, immediate = true)
                                activeTab = "search"
                            },
                            onOpenMusicQuery = { _ ->
                                openMusicMode()
                            },
                            onBack = { activeTab = "home" },
                            onOpenAiKeyPage = { activeTab = "ai_key_billing" }
                        )
                        "livetv" -> LiveTvScreen(viewModel)
                        "watchlist" -> WatchlistScreen(
                            viewModel,
                            onBack = { activeTab = "settings" }
                        )
                        "download" -> DownloadScreen(
                            viewModel = viewModel,
                            onBack = if (isForceUpdateActive) null else ({ activeTab = "settings" })
                        )
                        "yt_downloader" -> YtDownloaderScreen(
                            onPlayVideo = { ytItem ->
                                val subject = com.example.util.MediaSourceRouter.toMovieSubject(ytItem)
                                viewModel.openTrailerPlayer(subject, ytItem.url)
                            },
                            onOpenMovieCard = { movieSubject ->
                                viewModel.selectSubject(movieSubject)
                            }
                        )
                        "ai_key_billing" -> AiKeyBillingScreen(
                            onBack = { activeTab = "settings" }
                        )
                        "inbox" -> EncryptedInboxScreen(
                            onBack = { activeTab = "settings" }
                        )
                        "chats" -> {
                            val trending by viewModel.trendingMovies.collectAsStateWithLifecycle()
                            val favs by viewModel.favoritesList.collectAsStateWithLifecycle()
                            val mentionCatalog = remember(trending, favs, historyItems) {
                                val out = mutableListOf<com.example.firebase.MentionSuggestion>()
                                (trending + favs.map {
                                    MovieSubject(id = it.id, name = it.name, poster = it.poster, isTvShow = it.isTvShow)
                                }).distinctBy { it.id }.take(40).forEach { m ->
                                    val isAnime = m.genres.any { it.contains("anim", true) }
                                    val cat = when {
                                        isAnime -> com.example.firebase.MentionCategory.ANIME
                                        m.isTvShow -> com.example.firebase.MentionCategory.SERIES
                                        else -> com.example.firebase.MentionCategory.MOVIE
                                    }
                                    out += com.example.firebase.MentionSuggestion(
                                        category = cat,
                                        targetId = m.id,
                                        displayTitle = m.name,
                                        subtitle = listOfNotNull(m.year, m.rating?.let { "★ $it" }).joinToString(" • ").ifBlank { cat.label }
                                    )
                                    out += com.example.firebase.MentionSuggestion(
                                        category = com.example.firebase.MentionCategory.RATING,
                                        targetId = m.id,
                                        displayTitle = "${m.name} (${m.rating ?: "4.8"}★)",
                                        subtitle = "User Ratings & Reviews"
                                    )
                                }
                                out += com.example.firebase.MentionSuggestion(
                                    category = com.example.firebase.MentionCategory.IPTV,
                                    targetId = "live_tv",
                                    displayTitle = "DMXplay Live TV",
                                    subtitle = "Live IPTV Channels & Guide"
                                )
                                out += com.example.firebase.MentionSuggestion(
                                    category = com.example.firebase.MentionCategory.MUSIC,
                                    targetId = "music_hub",
                                    displayTitle = "DMXplay Music Player",
                                    subtitle = "Stream Songs & Radio"
                                )
                                out
                            }
                            com.example.ui.screens.chat.SocialChatsScreen(
                                tierLabel = if (viewModel.isPremiumUnlocked) "PREMIUM" else "FREE",
                                catalogSuggestions = mentionCatalog,
                                initialRoomId = pendingChatRoomId,
                                onBack = {
                                    pendingChatRoomId = null
                                    activeTab = "home"
                                },
                                onOpenSupportInbox = { activeTab = "inbox" },
                                onMentionTap = { cat, targetId, label ->
                                    when (cat) {
                                        com.example.firebase.MentionCategory.IPTV -> activeTab = "livetv"
                                        com.example.firebase.MentionCategory.MUSIC -> openMusicMode()
                                        com.example.firebase.MentionCategory.MOVIE,
                                        com.example.firebase.MentionCategory.SERIES,
                                        com.example.firebase.MentionCategory.ANIME,
                                        com.example.firebase.MentionCategory.RATING -> {
                                            viewModel.selectSubject(
                                                MovieSubject(
                                                    id = targetId,
                                                    name = label.substringBefore(" ("),
                                                    poster = "",
                                                    isTvShow = cat == com.example.firebase.MentionCategory.SERIES
                                                )
                                            )
                                        }
                                        com.example.firebase.MentionCategory.USER -> Unit
                                    }
                                }
                            )
                        }
                        "settings" -> SettingsScreen(
                            viewModel,
                            onNavigateToHistory = { activeTab = "history" },
                            onNavigateToWatchlist = { activeTab = "watchlist" },
                            onNavigateToDownloads = { activeTab = "download" },
                            onNavigateToManageCategories = { activeTab = "manage_categories" },
                            onNavigateToInbox = { activeTab = "inbox" },
                            onNavigateToAiKey = { activeTab = "ai_key_billing" },
                            onNavigateToDownloader = { activeTab = "yt_downloader" },
                            onNavigateToIncognitoVault = { activeTab = "incognito_vault" },
                            onKidModeChanged = { enabled ->
                                isKidModeActive = enabled
                                if (enabled) setAdultModeEnabled(false)
                            },
                            showFloatingAiButton = showFloatingAiButton,
                            onToggleFloatingAiButton = { enabled ->
                                showFloatingAiButton = enabled
                                navPrefs.showFloatingAiButton = enabled
                            }
                        )
                        "incognito_vault" -> IncognitoVaultScreen(
                            onBack = { activeTab = "settings" },
                            isKidModeActive = isKidModeActive,
                            onOpenAdultMode = {
                                if (!isKidModeActive) activeTab = "adult_mode"
                            }
                        )
                        "adult_mode" -> if (isVaultUnlocked) {
                            AdultVideosScreen(
                                isKidModeActive = isKidModeActive,
                                isAdultModeEnabled = isAdultModeEnabled,
                                onEnableAdultMode = { setAdultModeEnabled(true) },
                                onDisableAdultMode = { setAdultModeEnabled(false) },
                                onBack = {
                                    activeTab = if (isAdultModeEnabled) "home" else "incognito_vault"
                                }
                            )
                        } else {
                            IncognitoVaultScreen(
                                onBack = { activeTab = "home" },
                                isKidModeActive = isKidModeActive,
                                onOpenAdultMode = { activeTab = "adult_mode" }
                            )
                        }
                        "manage_categories" -> ManageCategoriesScreen(
                            viewModel,
                            onBack = { activeTab = "settings" }
                        )
                        "history" -> HistoryScreen(
                            viewModel,
                            onBack = { activeTab = "settings" }
                        )
                    }
                }

                // Compact Kid Mode indicator pill when family-friendly filtering is enabled
                if (isKidModeActive && activeTab != "incognito_vault") {
                    Surface(
                        color = Color(0xFF065F46).copy(alpha = 0.92f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.55f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 8.dp, end = 14.dp)
                            .testTag("kid_mode_active_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ChildCare,
                                contentDescription = "Kid Mode active",
                                tint = Color(0xFFA7F3D0),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "KID MODE",
                                color = Color(0xFFECFDF5),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }

                // Floating Spotify-style glassy mini-player + pill bottom bar for phones (auto-hides on scroll)
                if (!isWideScreen) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = canShowNav && isBottomBarVisible,
                        enter = slideInVertically(initialOffsetY = { it + 64 }, animationSpec = tween(220)) + fadeIn(tween(180)),
                        exit = slideOutVertically(targetOffsetY = { it + 64 }, animationSpec = tween(220)) + fadeOut(tween(180)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            currentMusicTrack?.let { ct ->
                                val progress = if (musicDurationMs > 0) {
                                    musicPositionMs.toFloat() / musicDurationMs.toFloat()
                                } else 0f
                                com.example.ui.music.MusicMiniPlayer(
                                    track = ct,
                                    isPlaying = isMusicPlaying,
                                    isBuffering = isMusicBuffering,
                                    isLiked = isCurrentMusicLiked,
                                    progress = progress,
                                    onTogglePlay = { com.example.music.MusicPlayerController.togglePlayPause(context) },
                                    onToggleLike = { com.example.music.MusicPlayerController.toggleLike(context, ct, isCurrentMusicLiked) },
                                    onClick = { showGlobalMusicFullPlayer = true },
                                    modifier = Modifier.testTag("global_music_mini_player")
                                )
                            }
                            com.example.ads.AdMobBannerView(
                                isPremium = viewModel.isPremiumUnlocked
                            )
                            FloatingPillBottomBar(
                                activeTab = activeTab,
                                isForceUpdateActive = isForceUpdateActive,
                                isAdultModeEnabled = isAdultModeEnabled,
                                isKidModeActive = isKidModeActive,
                                unreadChatAlerts = unreadChatAlerts,
                                onSelectTab = handleTabSelection
                            )
                        }
                    }
                }
                liveChatBannerAlert?.let { bannerAlert ->
                    com.example.ui.screens.chat.LiveChatAlertBanner(
                        alert = bannerAlert,
                        onOpen = {
                            liveChatBannerAlert = null
                            if (!bannerAlert.roomId.isNullOrBlank()) {
                                pendingChatRoomId = bannerAlert.roomId
                                activeTab = "chats"
                            } else if (!bannerAlert.subjectId.isNullOrBlank()) {
                                viewModel.selectSubject(
                                    MovieSubject(
                                        id = bannerAlert.subjectId,
                                        name = "Mentioned Title",
                                        poster = "",
                                        isTvShow = false
                                    )
                                )
                            } else {
                                activeTab = "chats"
                            }
                        },
                        onDismiss = { liveChatBannerAlert = null },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                    )
                }
                if (isWideScreen) {
                    // Tablet floating glassy mini-player (auto-hides on scroll)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = canShowNav && isBottomBarVisible && currentMusicTrack != null,
                        enter = slideInVertically(initialOffsetY = { it + 48 }, animationSpec = tween(220)) + fadeIn(tween(180)),
                        exit = slideOutVertically(targetOffsetY = { it + 48 }, animationSpec = tween(220)) + fadeOut(tween(180)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                    ) {
                        currentMusicTrack?.let { ct ->
                            val progress = if (musicDurationMs > 0) {
                                musicPositionMs.toFloat() / musicDurationMs.toFloat()
                            } else 0f
                            com.example.ui.music.MusicMiniPlayer(
                                track = ct,
                                isPlaying = isMusicPlaying,
                                isBuffering = isMusicBuffering,
                                isLiked = isCurrentMusicLiked,
                                progress = progress,
                                onTogglePlay = { com.example.music.MusicPlayerController.togglePlayPause(context) },
                                onToggleLike = { com.example.music.MusicPlayerController.toggleLike(context, ct, isCurrentMusicLiked) },
                                onClick = { showGlobalMusicFullPlayer = true },
                                modifier = Modifier.testTag("global_music_mini_player")
                            )
                        }
                    }
                }

                // Movable, auto-dimming floating AI shortcut (hidden when disabled or inside overlays)
                if (canShowNav && showFloatingAiButton && !isForceUpdateActive && viewModel.selectedSubject == null) {
                    DraggableFloatingAiButton(
                        prefs = navPrefs,
                        bottomSafeDp = if (currentMusicTrack != null) 160.dp else 88.dp,
                        onOpenAi = { activeTab = "ai" }
                    )
                }
            }
        }



        // Detail screen slide-up overlay
        AnimatedVisibility(
            visible = viewModel.selectedSubject != null,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(300)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(300))
        ) {
            DetailScreen(viewModel)
        }

        // Simulated Video Player overlay
        AnimatedVisibility(
            visible = viewModel.playInfo != null,
            enter = fadeIn(animationSpec = tween(250)),
            exit = fadeOut(animationSpec = tween(250))
        ) {
            PlayerScreen(viewModel)
        }

        // Offline Download Video Player overlay
        AnimatedVisibility(
            visible = viewModel.playingDownloadedFile != null,
            enter = fadeIn(animationSpec = tween(250)),
            exit = fadeOut(animationSpec = tween(250))
        ) {
            val file = viewModel.playingDownloadedFile
            if (file != null) {
                OfflinePlayerScreen(
                    fileToPlay = file,
                    viewModel = viewModel,
                    onDismiss = { viewModel.playingDownloadedFile = null }
                )
            }
        }

        // Subscription Screen overlay
        AnimatedVisibility(
            visible = viewModel.showSubscriptionScreen,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(280)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(260))
        ) {
            SubscriptionScreen(
                viewModel = viewModel,
                onBack = { viewModel.showSubscriptionScreen = false }
            )
        }

        // Global Full-Screen Music Player overlay
        AnimatedVisibility(
            visible = showGlobalMusicFullPlayer && currentMusicTrack != null,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(280)) + fadeIn(tween(200)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(260)) + fadeOut(tween(180))
        ) {
            BackHandler(enabled = showGlobalMusicFullPlayer) {
                showGlobalMusicFullPlayer = false
            }
            com.example.ui.music.MusicFullPlayerScreen(
                isLiked = isCurrentMusicLiked,
                onCollapse = { showGlobalMusicFullPlayer = false },
                onAddToPlaylist = { globalTrackForPlaylistSheet = it },
                onOpenMusicVideo = { tr, url ->
                    showGlobalMusicFullPlayer = false
                    if (url.contains("youtube.com", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true)) {
                        val mvSubject = com.example.data.model.MovieSubject(
                            id = "ytmv_${tr.id}",
                            name = tr.title,
                            poster = tr.artworkUrl,
                            backdrop = tr.artworkUrl,
                            description = tr.artist,
                            isTvShow = false,
                            trailerUrl = url
                        )
                        viewModel.openTrailerPlayer(mvSubject, url)
                    } else {
                        viewModel.openMusicVideo(tr, url)
                    }
                }
            )
        }

        // Global Spotify-style Artist Profile overlay (reachable from every music player & Artists tab)
        AnimatedVisibility(
            visible = !requestedArtistName.isNullOrBlank(),
            enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(260)) + fadeIn(tween(180)),
            exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(240)) + fadeOut(tween(160))
        ) {
            val artist = requestedArtistName
            if (!artist.isNullOrBlank()) {
                com.example.ui.music.ArtistProfileScreen(
                    artistName = artist,
                    onBack = { com.example.music.MusicPlayerController.clearRequestedArtist() },
                    onAddToPlaylist = { globalTrackForPlaylistSheet = it },
                    onOpenPlaylist = { pl ->
                        com.example.music.MusicPlayerController.clearRequestedArtist()
                        musicViewModel.openPlaylist(pl)
                        activeTab = "music"
                    },
                    onOpenAiKeyPage = {
                        com.example.music.MusicPlayerController.clearRequestedArtist()
                        activeTab = "ai_key_billing"
                    }
                )
            }
        }

        globalTrackForPlaylistSheet?.let { tr ->
            com.example.ui.music.AddToPlaylistSheet(
                track = tr,
                playlists = musicUserPlaylists,
                allPlaylistTracks = musicAllPlaylistTracks,
                onDismiss = { globalTrackForPlaylistSheet = null },
                onCreateNew = {
                    globalPendingTrackAfterCreate = tr
                    showGlobalCreatePlaylistDialog = true
                }
            )
        }

        if (showGlobalCreatePlaylistDialog) {
            com.example.ui.music.CreatePlaylistDialog(
                onDismiss = { showGlobalCreatePlaylistDialog = false },
                onConfirm = { name ->
                    com.example.music.MusicPlayerController.createPlaylist(context, name, globalPendingTrackAfterCreate)
                    globalPendingTrackAfterCreate = null
                    showGlobalCreatePlaylistDialog = false
                }
            )
        }

        // Provider Unlock Dialog (3 rewarded ads for 6-hour pass, free for Premium)
        if (viewModel.showSupportDialog) {
            SupportUnlockDialog(
                viewModel = viewModel,
                onDismiss = {
                    viewModel.showSupportDialog = false
                    viewModel.pendingProviderSwitch = null
                },
                onUnlocked = {
                    viewModel.showSupportDialog = false
                    val pending = viewModel.pendingProviderSwitch
                    if (pending != null) {
                        viewModel.switchProvider(pending)
                        viewModel.pendingProviderSwitch = null
                    }
                }
            )
        }

        // In-App Smart/Force Update Screen
        val updateInfo = viewModel.availableUpdateInfo
        if (updateInfo != null && viewModel.playInfo == null) {
            if (updateInfo.isForceUpdate) {
                if (activeTab != "download") {
                    ForceUpdateFullScreen(
                        updateInfo = updateInfo,
                        isDownloading = viewModel.isDownloadingUpdate,
                        progress = viewModel.updateDownloadProgress,
                        statusText = viewModel.updateStatusMessage,
                        onUpdateClick = {
                            viewModel.downloadAndInstallUpdate(context, updateInfo.downloadUrl)
                        },
                        onGoToDownloads = {
                            activeTab = "download"
                        }
                    )
                }
            } else {
                AppUpdateDialog(
                    updateInfo = updateInfo,
                    isDownloading = viewModel.isDownloadingUpdate,
                    progress = viewModel.updateDownloadProgress,
                    statusText = viewModel.updateStatusMessage,
                    onUpdateClick = {
                        viewModel.downloadAndInstallUpdate(context, updateInfo.downloadUrl)
                    },
                    onDismiss = {
                        android.preference.PreferenceManager.getDefaultSharedPreferences(context)
                            .edit()
                            .putLong("last_update_dismissed_timestamp", System.currentTimeMillis())
                            .apply()
                        viewModel.availableUpdateInfo = null
                    }
                )
            }
        }

        // Global Music Card Overlay (for music videos, mixtapes, non-stops)
        val activeMusicCard by com.example.util.MediaSourceRouter.activeMusicCard.collectAsState()
        activeMusicCard?.let { cardPayload ->
            MusicCardScreen(
                payload = cardPayload,
                onPlayVideo = { ytItem ->
                    com.example.util.MediaSourceRouter.closeMusicCard()
                    viewModel.openTrailerPlayer(
                        com.example.util.MediaSourceRouter.toMovieSubject(ytItem),
                        ytItem.url
                    )
                },
                onBack = { com.example.util.MediaSourceRouter.closeMusicCard() }
            )
        }

        // Global TikTok-Style Full-Screen Shorts Streaming Player
        val activeShorts by com.example.util.MediaSourceRouter.activeShorts.collectAsState()
        activeShorts?.let { shortsPayload ->
            ShortsPlayerScreen(
                payload = shortsPayload,
                onClose = { com.example.util.MediaSourceRouter.closeShorts() }
            )
        }

        // Global YouTube-Exclusive Format Picker / Smart Downloader Sheet
        val activeDlPicker by com.example.util.MediaSourceRouter.activeDownloadPicker.collectAsState()
        activeDlPicker?.let { dlPayload ->
            MediaFormatPickerSheet(
                title = dlPayload.title,
                subtitle = dlPayload.subtitle,
                thumbnailUrl = dlPayload.thumbnailUrl,
                onSelectFormat = { fmt ->
                    com.example.downloads.SmartDownloadManager.enqueueDownload(
                        context = context,
                        videoId = dlPayload.videoId,
                        title = dlPayload.title,
                        subtitle = dlPayload.subtitle,
                        sourceUrl = dlPayload.sourceUrl,
                        thumbnailUrl = dlPayload.thumbnailUrl,
                        format = fmt
                    )
                    android.widget.Toast.makeText(
                        context,
                        "Added ${fmt.label} to Download",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                },
                onDismiss = { com.example.util.MediaSourceRouter.closeDownloadPicker() }
            )
        }

        // WhatsApp Channel Welcome Popup on App Open (168-hour cooldown)
        if (showWhatsAppDialog && viewModel.playInfo == null && updateInfo == null && !viewModel.showSubscriptionScreen) {
            WhatsAppJoinDialog(
                onDismiss = {
                    prefs.edit().putLong("last_whatsapp_prompt_timestamp", System.currentTimeMillis()).apply()
                    showWhatsAppDialog = false
                },
                whatsAppUrl = com.example.data.preferences.PreferencesManager.WHATSAPP_CHANNEL_URL
            )
        }
    }
}

fun Modifier.shimmerEffect(): Modifier = composed {
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val startOffsetX by transition.animateFloat(
        initialValue = -2 * size.width.toFloat(),
        targetValue = 2 * size.width.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )

    background(
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF0C1629),
                Color(0xFF1A2F52),
                Color(0xFF0C1629),
            ),
            start = Offset(startOffsetX, 0f),
            end = Offset(startOffsetX + size.width.toFloat(), size.height.toFloat())
        )
    ).onGloballyPositioned {
        size = it.size
    }
}

@Composable
fun DashboardShimmerScreen() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Shimmer Hero Banner Placeholder
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(350.dp)
                    .shimmerEffect()
            ) {
                // Bottom shading gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, ObsidianDark)
                            )
                        )
                )
                
                // Text lines placeholders
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .padding(20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(80.dp)
                            .height(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmerEffect()
                    )
                }
            }
        }

        // Horizontal Row Placeholder 1
        item {
            Column(modifier = Modifier.padding(top = 16.dp)) {
                Box(
                    modifier = Modifier
                        .padding(start = 16.dp, bottom = 12.dp)
                        .width(140.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .shimmerEffect()
                )
                
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(6) {
                        Column(modifier = Modifier.width(110.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(165.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .shimmerEffect()
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.8f)
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .shimmerEffect()
                            )
                        }
                    }
                }
            }
        }

        // Category Filter Chips placeholder
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(4) {
                    Box(
                        modifier = Modifier
                            .width(90.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .shimmerEffect()
                    )
                }
            }
        }

        // Grid items placeholder
        items(3) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(3) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .shimmerEffect()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .shimmerEffect()
                        )
                    }
                }
            }
        }
    }
}

private data class NavTabItem(
    val id: String,
    val label: String,
    val filledIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val outlinedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val tag: String
)

@Composable
private fun DraggableFloatingAiButton(
    prefs: com.example.data.preferences.PreferencesManager,
    bottomSafeDp: androidx.compose.ui.unit.Dp = 88.dp,
    onOpenAi: () -> Unit
) {
    val density = LocalDensity.current
    val buttonSizeDp = 48.dp
    val edgePadDp = 12.dp
    val topSafeDp = 8.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val btnPx = with(density) { buttonSizeDp.toPx() }
        val padPx = with(density) { edgePadDp.toPx() }
        val topPx = with(density) { topSafeDp.toPx() }
        val bottomPx = with(density) { bottomSafeDp.toPx() }

        val minX = padPx
        val maxX = (maxW - btnPx - padPx).coerceAtLeast(minX)
        val minY = topPx
        val maxY = (maxH - btnPx - bottomPx).coerceAtLeast(minY)
        val rangeX = (maxX - minX).coerceAtLeast(1f)
        val rangeY = (maxY - minY).coerceAtLeast(1f)

        var xFraction by remember { mutableStateOf(prefs.floatingAiX) }
        var yFraction by remember { mutableStateOf(prefs.floatingAiY) }
        var isDragging by remember { mutableStateOf(false) }
        var interactionTick by remember { mutableIntStateOf(0) }
        var isIdleDimmed by remember { mutableStateOf(false) }

        LaunchedEffect(interactionTick, isDragging) {
            if (isDragging) {
                isIdleDimmed = false
            } else {
                isIdleDimmed = false
                delay(3000L)
                isIdleDimmed = true
            }
        }

        val targetAlpha = when {
            isDragging -> 1f
            isIdleDimmed -> 0.30f
            else -> 0.92f
        }
        val animatedAlpha by animateFloatAsState(
            targetValue = targetAlpha,
            animationSpec = tween(durationMillis = if (isIdleDimmed) 450 else 180),
            label = "floating_ai_alpha"
        )

        val currentOffsetX = (minX + xFraction * rangeX).coerceIn(minX, maxX)
        val currentOffsetY = (minY + yFraction * rangeY).coerceIn(minY, maxY)

        Surface(
            shape = CircleShape,
            color = GlassPillSurface.copy(alpha = 0.92f),
            border = BorderStroke(1.2.dp, CyanAccent.copy(alpha = if (isIdleDimmed) 0.45f else 0.9f)),
            shadowElevation = if (isDragging) 14.dp else 8.dp,
            modifier = Modifier
                .offset { IntOffset(currentOffsetX.roundToInt(), currentOffsetY.roundToInt()) }
                .size(buttonSizeDp)
                .alpha(animatedAlpha)
                .pointerInput(rangeX, rangeY) {
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            interactionTick++
                        },
                        onDragEnd = {
                            isDragging = false
                            prefs.floatingAiX = xFraction
                            prefs.floatingAiY = yFraction
                            interactionTick++
                        },
                        onDragCancel = {
                            isDragging = false
                            prefs.floatingAiX = xFraction
                            prefs.floatingAiY = yFraction
                            interactionTick++
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val nextX = (minX + xFraction * rangeX + dragAmount.x).coerceIn(minX, maxX)
                            val nextY = (minY + yFraction * rangeY + dragAmount.y).coerceIn(minY, maxY)
                            xFraction = ((nextX - minX) / rangeX).coerceIn(0f, 1f)
                            yFraction = ((nextY - minY) / rangeY).coerceIn(0f, 1f)
                        }
                    )
                }
                .clickable {
                    interactionTick++
                    onOpenAi()
                }
                .testTag("floating_ai_button")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                ElectricBlue.copy(alpha = 0.85f),
                                CyanAccent.copy(alpha = 0.78f)
                            )
                        )
                    )
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "Open AI Assistant",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun FloatingPillBottomBar(
    activeTab: String,
    isForceUpdateActive: Boolean,
    isAdultModeEnabled: Boolean,
    isKidModeActive: Boolean,
    unreadChatAlerts: Int = 0,
    onSelectTab: (String) -> Unit
) {
    val items = remember(isForceUpdateActive, isAdultModeEnabled, isKidModeActive) {
        if (isForceUpdateActive) {
            listOf(
                NavTabItem("download", "Download", Icons.Rounded.Download, Icons.Rounded.Download, "nav_download")
            )
        } else {
            buildList {
                if (isAdultModeEnabled && !isKidModeActive) {
                    add(NavTabItem("adult_mode", "Adult", Icons.Rounded.Lock, Icons.Rounded.Lock, "nav_adult_mode"))
                }
                addAll(
                    listOf(
                        NavTabItem("home", "Home", Icons.Rounded.Home, Icons.Rounded.Home, "nav_home"),
                        NavTabItem("search", "Search", Icons.Rounded.Search, Icons.Rounded.Search, "nav_search"),
                        NavTabItem("chats", "Chats", Icons.Rounded.Forum, Icons.Rounded.Forum, "nav_chats"),
                        NavTabItem("livetv", "Live TV", Icons.Rounded.LiveTv, Icons.Rounded.LiveTv, "nav_livetv"),
                        NavTabItem("music", "Music", Icons.Rounded.MusicNote, Icons.Rounded.MusicNote, "nav_music"),
                        NavTabItem("yt_downloader", "Video Pool", Icons.Rounded.VideoLibrary, Icons.Rounded.VideoLibrary, "nav_yt_downloader"),
                        NavTabItem("settings", "Settings", Icons.Rounded.Settings, Icons.Rounded.Settings, "nav_settings")
                    )
                )
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = Color.Transparent,
        shadowElevation = 18.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .obsidianGlassSurface(
                shape = RoundedCornerShape(32.dp),
                alpha = 0.80f,
                borderWidth = 1.dp,
                glowAccent = CyanAccent
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = activeTab == item.id
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) {
                                Brush.linearGradient(listOf(ElectricBlue, CyanAccent))
                            } else {
                                Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                            }
                        )
                        .clickable { onSelectTab(item.id) }
                        .testTag(item.tag)
                ) {
                    Icon(
                        imageVector = if (selected) item.filledIcon else item.outlinedIcon,
                        contentDescription = item.label,
                        tint = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(22.dp)
                    )
                    if (item.id == "chats" && unreadChatAlerts > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletSidebarRail(
    activeTab: String,
    isForceUpdateActive: Boolean,
    isAdultModeEnabled: Boolean,
    isKidModeActive: Boolean,
    unreadChatAlerts: Int = 0,
    historyItems: List<HistoryEntity>,
    onSelectTab: (String) -> Unit,
    onResumeItem: (HistoryEntity) -> Unit
) {
    val items = remember(isForceUpdateActive, isAdultModeEnabled, isKidModeActive) {
        if (isForceUpdateActive) {
            listOf(
                NavTabItem("download", "Download", Icons.Rounded.Download, Icons.Rounded.Download, "nav_download")
            )
        } else {
            buildList {
                if (isAdultModeEnabled && !isKidModeActive) {
                    add(NavTabItem("adult_mode", "Adult Mode", Icons.Rounded.Lock, Icons.Rounded.Lock, "nav_adult_mode"))
                }
                addAll(
                    listOf(
                        NavTabItem("home", "Home", Icons.Rounded.Home, Icons.Rounded.Home, "nav_home"),
                        NavTabItem("search", "Explore", Icons.Rounded.Search, Icons.Rounded.Search, "nav_search"),
                        NavTabItem("chats", "Chats", Icons.Rounded.Forum, Icons.Rounded.Forum, "nav_chats"),
                        NavTabItem("livetv", "Live TV", Icons.Rounded.LiveTv, Icons.Rounded.LiveTv, "nav_livetv"),
                        NavTabItem("music", "Music", Icons.Rounded.MusicNote, Icons.Rounded.MusicNote, "nav_music"),
                        NavTabItem("yt_downloader", "Video Pool", Icons.Rounded.VideoLibrary, Icons.Rounded.VideoLibrary, "nav_yt_downloader"),
                        NavTabItem("ai_key_billing", "AI Key & Billing", Icons.Rounded.Key, Icons.Rounded.Key, "nav_ai_key_billing"),
                        NavTabItem("inbox", "Inbox", Icons.Rounded.Lock, Icons.Rounded.Lock, "nav_inbox"),
                        NavTabItem("settings", "Settings", Icons.Rounded.Settings, Icons.Rounded.Settings, "nav_settings")
                    )
                )
            }
        }
    }
    val recentWatching = remember(historyItems) {
        historyItems.distinctBy { it.subjectId }.take(3)
    }

    Surface(
        color = Color(0xFF081122),
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
        modifier = Modifier
            .width(236.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 18.dp)
        ) {
            // Brand header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = "DMXplay Logo",
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = buildAnnotatedString {
                        append("DMX")
                        withStyle(SpanStyle(color = CyanAccent)) { append("play") }
                    },
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary destinations (D-pad focusable for Android TV & remotes)
            items.forEach { item ->
                val selected = activeTab == item.id
                val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val isFocused by interactionSource.collectIsFocusedAsState()
                Surface(
                    onClick = { onSelectTab(item.id) },
                    interactionSource = interactionSource,
                    shape = RoundedCornerShape(16.dp),
                    color = when {
                        isFocused -> ElectricBlue.copy(alpha = 0.34f)
                        selected -> ElectricBlue.copy(alpha = 0.22f)
                        else -> Color.Transparent
                    },
                    border = when {
                        isFocused -> BorderStroke(2.dp, CyanAccent)
                        selected -> BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f))
                        else -> null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(vertical = 2.dp)
                        .testTag(item.tag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (selected) item.filledIcon else item.outlinedIcon,
                            contentDescription = item.label,
                            tint = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = item.label,
                            color = if (selected) TextPrimary else TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        if (item.id == "chats" && unreadChatAlerts > 0) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFFEF4444)
                            ) {
                                Text(
                                    text = unreadChatAlerts.coerceAtMost(99).toString(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // PrimeVision-style Continue Watching mini-list
            if (recentWatching.isNotEmpty() && !isForceUpdateActive) {
                HorizontalDivider(color = BorderGlow.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    text = "Continue Watching",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                )
                recentWatching.forEach { entry ->
                    Surface(
                        onClick = { onResumeItem(entry) },
                        shape = RoundedCornerShape(14.dp),
                        color = SapphireElevated.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = entry.poster,
                                contentDescription = entry.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 40.dp, height = 46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (entry.isTvShow) "S${entry.season} • Ep ${entry.episode}" else "Resume",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = com.example.ui.icons.SmoothIcons.Play,
                                    contentDescription = "Resume ${entry.name}",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

