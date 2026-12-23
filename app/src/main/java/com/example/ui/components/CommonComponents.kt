package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MovieSubject
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SapphireElevated
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.CinematicRed
import com.example.ui.theme.ObsidianCard
import com.example.ui.viewmodel.MovieViewModel
import com.example.R
import android.widget.Toast
import androidx.compose.ui.text.style.TextAlign
import java.util.Locale

fun Modifier.shimmerEffect(): Modifier = composed {
    var size by remember { mutableStateOf(IntSize.Zero) }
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
                            .clip(RoundedCornerShape(6.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .shimmerEffect()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row {
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .shimmerEffect()
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .shimmerEffect()
                        )
                    }
                }
            }
        }

        // Shimmer Category Row Placeholders (3 Rows)
        items(3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                // Category Title placeholder
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .width(140.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .shimmerEffect()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Horizontal scroll of card placeholders
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(5) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .width(110.dp)
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .shimmerEffect()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .width(90.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .shimmerEffect()
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(50.dp)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .shimmerEffect()
                            )
                        }
                    }
                }
            }
        }
    }
}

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
                .clip(RoundedCornerShape(22.dp))
                .background(ObsidianCard)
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

            var isImgLoaded by remember(optimalPosterUrl) { mutableStateOf(false) }

            if (!isImgLoaded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shimmerEffect()
                )
            }

            AsyncImage(
                model = coil.request.ImageRequest.Builder(LocalContext.current)
                    .data(optimalPosterUrl)
                    .memoryCacheKey(optimalPosterUrl)
                    .diskCacheKey(optimalPosterUrl)
                    .size(width = 330, height = 480)
                    .precision(coil.size.Precision.INEXACT)
                    .crossfade(180)
                    .build(),
                contentDescription = movie.name,
                contentScale = ContentScale.Crop,
                error = placeholderPainter,
                onSuccess = { isImgLoaded = true },
                onError = { isImgLoaded = true },
                modifier = Modifier.fillMaxSize()
            )
            if (showRating && !movie.rating.isNullOrBlank() && movie.rating != "0" && movie.rating != "0.0") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = AccentAmber,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = movie.rating,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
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

fun formatTime(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

enum class SupportDialogState { INITIAL, TOO_EARLY, SUCCESS }

@Composable
fun SupportUnlockDialog(
    viewModel: MovieViewModel,
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is android.app.Activity) break
            ctx = ctx.baseContext
        }
        ctx as? android.app.Activity
    }
    val isPaidPremium = viewModel.isPaidPremium
    var adsWatched by remember { mutableStateOf(viewModel.rewardAdsWatched) }
    var isPlayingAd by remember { mutableStateOf(false) }
    var adSecondsLeft by remember { mutableStateOf(5) }
    var isUnlocked by remember { mutableStateOf(isPaidPremium) }

    LaunchedEffect(isPaidPremium) {
        if (isPaidPremium) {
            isUnlocked = true
        }
    }

    LaunchedEffect(isPlayingAd) {
        if (isPlayingAd) {
            adSecondsLeft = 5
            while (adSecondsLeft > 0) {
                kotlinx.coroutines.delay(1000L)
                adSecondsLeft--
            }
            isPlayingAd = false
            viewModel.recordRewardAdCompleted { newCount, unlocked ->
                adsWatched = newCount
                if (unlocked) {
                    isUnlocked = true
                }
            }
        }
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!isPlayingAd) onDismiss() }) {
        androidx.compose.material3.Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            shape = RoundedCornerShape(22.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ObsidianCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceVariantDark)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                colors = listOf(ElectricBlue, CyanAccent)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isUnlocked) Icons.Default.CheckCircle else Icons.Default.PlayCircle,
                        contentDescription = "Provider pass",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = when {
                        isPaidPremium -> "Included with Premium"
                        isUnlocked -> "6-Hour Pass Unlocked"
                        isPlayingAd -> "Playing Ad ${adsWatched + 1} of ${com.example.data.preferences.PreferencesManager.REQUIRED_REWARD_ADS}"
                        else -> "Unlock Extra Providers"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = when {
                        isPaidPremium -> "Your DMXplay Premium plan includes instant, ad-free access to every provider."
                        isUnlocked -> "You have 6 hours of access to AniFam, Castle, and Music on this profile."
                        isPlayingAd -> "Please stay on this ad slot until the timer finishes (${adSecondsLeft}s remaining). Preview slot ready for ad SDK integration."
                        else -> "Watch 3 short ads to unlock AniFam, Castle, and Music for 6 hours, or upgrade to DMXplay Premium for permanent ad-free access."
                    },
                    fontSize = 13.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                if (!isUnlocked) {
                    Spacer(modifier = Modifier.height(16.dp))
                    // Progress indicator for 3 rewarded ads
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        repeat(com.example.data.preferences.PreferencesManager.REQUIRED_REWARD_ADS) { index ->
                            val filled = index < adsWatched
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (filled) CyanAccent
                                        else if (isPlayingAd && index == adsWatched) ElectricBlue
                                        else SurfaceVariantDark
                                    )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "$adsWatched / ${com.example.data.preferences.PreferencesManager.REQUIRED_REWARD_ADS} ads completed",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CyanAccent
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                if (isUnlocked) {
                    androidx.compose.material3.Button(
                        onClick = onUnlocked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("unlock_continue_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                    ) {
                        Text("Continue", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = onDismiss,
                            enabled = !isPlayingAd,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                        ) {
                            Text("Cancel", fontSize = 14.sp)
                        }

                        androidx.compose.material3.Button(
                            onClick = {
                                if (activity != null) {
                                    com.example.ads.AdMobManager.showRewardedAd(
                                        activity = activity,
                                        onRewardEarned = {
                                            viewModel.recordRewardAdCompleted { newCount, unlocked ->
                                                adsWatched = newCount
                                                if (unlocked) isUnlocked = true
                                            }
                                        },
                                        onUnavailableOrFailed = {
                                            isPlayingAd = true
                                        }
                                    )
                                } else {
                                    isPlayingAd = true
                                }
                            },
                            enabled = !isPlayingAd,
                            modifier = Modifier
                                .weight(1.3f)
                                .height(48.dp)
                                .testTag("watch_reward_ad_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                        ) {
                            Text(
                                text = if (isPlayingAd) "Wait ${adSecondsLeft}s..." else "Watch Ad (${adsWatched + 1}/3)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    androidx.compose.material3.TextButton(
                        onClick = {
                            onDismiss()
                            viewModel.showSubscriptionScreen = true
                        },
                        enabled = !isPlayingAd,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("go_premium_from_unlock_button")
                    ) {
                        Text(
                            text = "Go Premium (Ad-Free & HD/4K)",
                            color = CyanAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PreRollAdOverlay(
    durationSeconds: Int = 5,
    onCompleted: () -> Unit,
    onGoPremium: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is android.app.Activity) break
            ctx = ctx.baseContext
        }
        ctx as? android.app.Activity
    }
    var secondsRemaining by remember { mutableStateOf(durationSeconds) }
    var useFallbackCountdown by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (activity != null) {
            com.example.ads.AdMobManager.showInterstitialAd(
                activity = activity,
                onFinished = onCompleted,
                onUnavailable = { useFallbackCountdown = true }
            )
        } else {
            useFallbackCountdown = true
        }
    }

    LaunchedEffect(useFallbackCountdown) {
        if (useFallbackCountdown) {
            while (secondsRemaining > 0) {
                kotlinx.coroutines.delay(1000L)
                secondsRemaining--
            }
            onCompleted()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            shape = RoundedCornerShape(20.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ObsidianCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceVariantDark)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "SPONSORED PREVIEW",
                    color = CyanAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "Your video starts in ${secondsRemaining}s",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Free streams include a short pre-roll ad and play up to 460p. Upgrade to DMXplay Premium for instant ad-free HD & 4K playback.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )
                LinearProgressIndicator(
                    progress = { (durationSeconds - secondsRemaining).toFloat() / durationSeconds.coerceAtLeast(1) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = CyanAccent,
                    trackColor = SurfaceVariantDark
                )
                Spacer(modifier = Modifier.height(4.dp))
                androidx.compose.material3.Button(
                    onClick = onGoPremium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("preroll_go_premium_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    Text(
                        text = "Remove Ads with Premium",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualityPickerSheet(
    title: String = "Select Download Quality",
    subtitle: String? = null,
    qualities: List<com.example.data.model.StreamItem>,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    isPaidPremium: Boolean = false,
    durationHint: String? = null,
    onRequirePremium: () -> Unit = {},
    onSelectQuality: (com.example.data.model.StreamItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var pendingAdStream by remember { mutableStateOf<com.example.data.model.StreamItem?>(null) }
    var adStatusMessage by remember { mutableStateOf<String?>(null) }
    var isLaunchingAd by remember { mutableStateOf(false) }

    LaunchedEffect(isPaidPremium) {
        if (!isPaidPremium) {
            com.example.ads.AdMobManager.preloadRewarded(context)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 44.dp, height = 4.dp)
                    .background(TextSecondary.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val prefsMgr = remember(context) { com.example.data.preferences.PreferencesManager(context) }
            val hasHdDayPass = prefsMgr.hasActiveHdDayPass
            val hdCredits = prefsMgr.hdUnlockCredits
            val hasInstantHdAccess = isPaidPremium || hasHdDayPass || hdCredits > 0
            if (!isPaidPremium) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ElectricBlue.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanAccent.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = when {
                            hasHdDayPass -> "24-Hour HD Pass active • All HD & 4K downloads are instant & ad-free"
                            hdCredits > 0 -> "$hdCredits HD unlock credit${if (hdCredits == 1) "" else "s"} available • SD (≤460p) is always free"
                            else -> "SD (≤460p) is free • Watch 1 short ad, buy an HD Pass, or go Premium for HD/4K"
                        },
                        color = CyanAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (!adStatusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AccentAmber.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = adStatusMessage!!,
                        color = AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = Color.White.copy(alpha = 0.08f)
            )

            when {
                isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = ElectricBlue,
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Fetching qualities & file sizes...",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
                qualities.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = errorMessage ?: "No downloadable qualities available",
                            color = TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        qualities.forEach { stream ->
                            val height = parseQualityHeightValue(stream.quality)
                            val requiresAd = !hasInstantHdAccess && height > 460
                            val rawSize = formatStreamSizeLabel(stream.size)
                            val sizeLabel = if (rawSize.isNotBlank() &&
                                !rawSize.equals(stream.quality, ignoreCase = true) &&
                                !rawSize.equals("Auto", ignoreCase = true) &&
                                !rawSize.equals("1.2 GB", ignoreCase = true)
                            ) {
                                rawSize
                            } else {
                                estimateDownloadSizeLabel(height, durationHint)
                            }
                            Surface(
                                onClick = {
                                    adStatusMessage = null
                                    if (requiresAd) {
                                        pendingAdStream = stream
                                    } else {
                                        if (height > 460 && !isPaidPremium && !hasHdDayPass) {
                                            prefsMgr.consumeOneHdUnlockCreditIfNeeded()
                                        }
                                        onSelectQuality(stream)
                                    }
                                },
                                color = if (requiresAd) SapphireElevated.copy(alpha = 0.65f) else ObsidianDark,
                                shape = RoundedCornerShape(20.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (requiresAd) CyanAccent.copy(alpha = 0.45f) else BorderGlow.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("download_quality_${height}p")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = formatQualityDisplayName(stream.quality, height),
                                                color = TextPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = when {
                                                    isPaidPremium && height > 460 -> ElectricBlue.copy(alpha = 0.24f)
                                                    requiresAd -> AccentAmber.copy(alpha = 0.2f)
                                                    else -> CyanAccent.copy(alpha = 0.16f)
                                                }
                                            ) {
                                                Text(
                                                    text = when {
                                                        isPaidPremium && height > 460 -> "AD-FREE"
                                                        requiresAd -> "AD TO UNLOCK"
                                                        else -> "FREE"
                                                    },
                                                    color = when {
                                                        isPaidPremium && height > 460 -> CyanAccent
                                                        requiresAd -> AccentAmber
                                                        else -> CyanAccent
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = if (requiresAd) {
                                                "Size: $sizeLabel • Watch 1 short ad to start"
                                            } else {
                                                "Size: $sizeLabel"
                                            },
                                            color = TextSecondary,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (requiresAd) AccentAmber.copy(alpha = 0.18f) else ElectricBlue.copy(alpha = 0.22f)
                                            )
                                    ) {
                                        Icon(
                                            imageVector = if (requiresAd) Icons.Filled.PlayCircleOutline else Icons.Filled.Download,
                                            contentDescription = if (requiresAd) "Watch ad to unlock ${stream.quality}" else "Download ${stream.quality}",
                                            tint = if (requiresAd) AccentAmber else CyanAccent,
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

    val targetStream = pendingAdStream
    if (targetStream != null) {
        val targetHeight = parseQualityHeightValue(targetStream.quality)
        AlertDialog(
            onDismissRequest = { if (!isLaunchingAd) pendingAdStream = null },
            containerColor = ObsidianCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Unlock ${formatQualityDisplayName(targetStream.quality, targetHeight)}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Watch 1 short rewarded ad to download this video in ${formatQualityDisplayName(targetStream.quality, targetHeight)}. Premium members download all HD & 4K titles instantly without ads.",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                    if (!adStatusMessage.isNullOrBlank()) {
                        Text(
                            text = adStatusMessage!!,
                            color = AccentAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isLaunchingAd,
                    onClick = {
                        val activity = context.findActivity()
                        if (activity == null) {
                            adStatusMessage = "Unable to open ad screen right now. Please try again."
                            return@Button
                        }
                        isLaunchingAd = true
                        adStatusMessage = null
                        com.example.ads.AdMobManager.showRewardedAd(
                            activity = activity,
                            onRewardEarned = {
                                isLaunchingAd = false
                                val streamToDownload = targetStream
                                pendingAdStream = null
                                onSelectQuality(streamToDownload)
                            },
                            onDismissedWithoutReward = {
                                isLaunchingAd = false
                                adStatusMessage = "Please finish watching the ad to unlock this HD download."
                            },
                            onAdUnavailable = { reason ->
                                isLaunchingAd = false
                                adStatusMessage = reason.ifBlank { "Ad isn't ready yet. Tap again in a few seconds." }
                            }
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                    modifier = Modifier.testTag("watch_ad_unlock_download_button")
                ) {
                    Text(
                        text = if (isLaunchingAd) "Loading Ad..." else "Watch Ad & Download",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            pendingAdStream = null
                            onRequirePremium()
                        }
                    ) {
                        Text("HD Pass / Go Ad-Free", color = CyanAccent, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { pendingAdStream = null }) {
                        Text("Cancel", color = TextSecondary)
                    }
                }
            }
        )
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun parseQualityHeightValue(quality: String): Int {
    val q = quality.lowercase()
    return when {
        q.contains("4k") || q.contains("2160") -> 2160
        q.contains("2k") || q.contains("1440") -> 1440
        else -> Regex("(\\d{3,4})").find(q)?.groupValues?.get(1)?.toIntOrNull() ?: 460
    }
}

private fun formatQualityDisplayName(raw: String, height: Int): String {
    return when {
        height >= 2160 -> "4K Ultra HD"
        height >= 1440 -> "2K QHD"
        height >= 1080 -> "Full HD 1080p"
        height >= 720 -> "HD 720p"
        height >= 460 -> "${height}p SD"
        height >= 360 -> "${height}p Data Saver"
        else -> raw.ifBlank { "460p SD" }
    }
}

private fun estimateDownloadSizeLabel(height: Int, durationHint: String?): String {
    val minutes = Regex("(\\d+)").find(durationHint ?: "")?.groupValues?.get(1)?.toIntOrNull()
        ?.let { parsed ->
            val d = (durationHint ?: "").lowercase()
            when {
                d.contains("h") -> parsed * 60
                else -> parsed
            }
        }?.coerceIn(20, 240) ?: 95
    val mbPerMin = when {
        height >= 2160 -> 42.0
        height >= 1440 -> 24.0
        height >= 1080 -> 14.5
        height >= 720 -> 7.8
        height >= 480 -> 4.6
        height >= 460 -> 3.6
        height >= 360 -> 2.4
        else -> 1.8
    }
    val totalMb = (minutes * mbPerMin).toInt()
    return if (totalMb >= 1024) {
        String.format(java.util.Locale.US, "~%.2f GB", totalMb / 1024.0)
    } else {
        "~$totalMb MB"
    }
}

/**
 * Formats a numeric byte string (e.g., "1221655803") into a human-readable size
 * (e.g., "1.14 GB", "472 MB"), returning non-numeric labels (e.g., "720p HD") as-is.
 */
internal fun formatStreamSizeLabel(rawSize: String): String {
    val trimmed = rawSize.trim()
    if (trimmed.isEmpty() || !trimmed.all { it.isDigit() }) return trimmed
    val bytes = trimmed.toLongOrNull() ?: return trimmed
    if (bytes <= 0L) return ""

    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

