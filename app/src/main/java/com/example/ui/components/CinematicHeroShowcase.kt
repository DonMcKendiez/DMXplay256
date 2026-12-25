package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * Shared visual contract for the rounded-bottom cinematic hero showcase
 * used uniformly across Home (Movies/Shows), IPTV Live TV, and Music.
 */
data class HeroShowcaseItem(
    val id: String,
    val title: String,
    val imageUrl: String?,
    val localArtworkSource: String? = null,
    val badgePrefix: String? = null, // e.g., "IMDb", "LIVE", "NEW"
    val badgeValue: String? = null,  // e.g., "8.2", "NOW", "RELEASE"
    val badgeColor: Color = AccentAmber,
    val badgeFilled: Boolean = true,
    val metadataItems: List<String> = emptyList(), // e.g., ["2025", "1h 45m", "CC", "HD"]
    val synopsis: String = "",
    val primaryLabel: String = "Play Now",
    val secondaryIcon: ImageVector = Icons.Filled.Download,
    val secondaryContentDescription: String = "Save",
    val onPrimaryClick: () -> Unit = {},
    val onSecondaryClick: () -> Unit = {},
    val onMoreClick: () -> Unit = {},
    val onCardClick: () -> Unit = onMoreClick,
    val borderTint: Color = CyanAccent,
    val isPromo: Boolean = false
)

@Composable
fun GlassCircleActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    containerColor: Color = Color(0xFF0A1733).copy(alpha = 0.52f)
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
        modifier = modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
fun CinematicHeroShowcase(
    items: List<HeroShowcaseItem>,
    modifier: Modifier = Modifier,
    heroHeight: Dp = 390.dp,
    autoScrollMillis: Long = 5200L,
    topRightActions: @Composable RowScope.() -> Unit = {},
    topLeftBadge: @Composable (() -> Unit)? = null,
    testTagPrefix: String = "hero"
) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { items.size })

    LaunchedEffect(pagerState, items.size) {
        if (items.size > 1) {
            while (true) {
                delay(autoScrollMillis)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % items.size
                    pagerState.animateScrollToPage(
                        page = next,
                        animationSpec = tween(durationMillis = 820)
                    )
                }
            }
        }
    }

    val currentIndex = pagerState.currentPage.coerceIn(0, items.lastIndex)
    val activeItem = items[currentIndex]
    val rawOffset = pagerState.currentPageOffsetFraction
    val progress = abs(rawOffset).coerceIn(0f, 1f)
    val transitionPulse = if (items.size > 1) sin(progress * PI.toFloat()).coerceIn(0f, 1f) else 0f
    val nextIndex = if (items.size <= 1) {
        currentIndex
    } else if (rawOffset >= 0f) {
        (currentIndex + 1) % items.size
    } else {
        (currentIndex - 1 + items.size) % items.size
    }
    val nextItem = items[nextIndex]
    val nextModel = nextItem.imageUrl?.takeIf { it.isNotBlank() } ?: nextItem.localArtworkSource
    val heroShape = RoundedCornerShape(bottomStart = 38.dp, bottomEnd = 38.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianDark)
    ) {
        // 1) Sculptural rounded-bottom hero card with synchronized blurred-edge blend into the next slide
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
        ) {
            // Outer synchronized blurred thumbnail halo bleeding behind the rounded hero border during transitions
            if (items.size > 1 && !nextModel.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(nextModel)
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(bottomStart = 42.dp, bottomEnd = 42.dp))
                        .blur(26.dp)
                        .graphicsLayer {
                            alpha = (0.18f + 0.72f * transitionPulse).coerceIn(0f, 0.9f)
                            scaleX = 1.03f + 0.04f * transitionPulse
                            scaleY = 1.03f + 0.04f * transitionPulse
                        }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = (if (transitionPulse > 0.02f) 3.dp else 0.dp))
                    .clip(heroShape)
                    .background(ObsidianCard)
            ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items[page]
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                val absPageOffset = abs(pageOffset).coerceIn(0f, 1f)
                val blurAmount = (absPageOffset * 14f).dp
                val model = item.imageUrl?.takeIf { it.isNotBlank() } ?: item.localArtworkSource

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { item.onCardClick() }
                        .graphicsLayer {
                            val scale = 1f + (absPageOffset * 0.06f)
                            scaleX = scale
                            scaleY = scale
                            alpha = (1f - absPageOffset * 0.28f).coerceIn(0.4f, 1f)
                        }
                ) {
                    if (!model.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(model)
                                .crossfade(true)
                                .build(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (blurAmount > 0.5.dp) Modifier.blur(blurAmount) else Modifier)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF0E234A), item.borderTint.copy(alpha = 0.55f), ObsidianCard)
                                    )
                                )
                        )
                    }

                    // Soft edge blend seam merging outgoing and incoming slide edges seamlessly
                    if (absPageOffset > 0.02f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            item.borderTint.copy(alpha = 0.22f * absPageOffset),
                                            Color.Transparent,
                                            nextItem.borderTint.copy(alpha = 0.28f * absPageOffset)
                                        )
                                    )
                                )
                        )
                    }

                    // Soft top vignette + subtle bottom contrast scrim so frosted buttons always read cleanly
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.42f),
                                        0.28f to Color.Transparent,
                                        0.62f to Color.Transparent,
                                        1.0f to Color(0xFF050A14).copy(alpha = 0.78f)
                                    )
                                )
                            )
                    )
                }
            }

            // Synchronized blurred edge thumbnail overlay bleeding across the border frame during transitions
            if (items.size > 1 && transitionPulse > 0.02f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(heroShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = if (rawOffset >= 0f) listOf(
                                    Color.Transparent,
                                    Color.Transparent,
                                    nextItem.borderTint.copy(alpha = 0.30f * transitionPulse)
                                ) else listOf(
                                    nextItem.borderTint.copy(alpha = 0.30f * transitionPulse),
                                    Color.Transparent,
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(heroShape)
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to nextItem.borderTint.copy(alpha = 0.16f * transitionPulse),
                                    0.14f to Color.Transparent,
                                    0.86f to Color.Transparent,
                                    1.0f to nextItem.borderTint.copy(alpha = 0.34f * transitionPulse)
                                )
                            )
                        )
                )
            }

            // Optional floating top-left badge (e.g., LIVE TV / MUSIC)
            if (topLeftBadge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 14.dp, start = 16.dp)
                ) {
                    topLeftBadge()
                }
            }

            // Floating glassy top-right actions (Search, Notifications, Settings, etc.)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 16.dp),
                content = topRightActions
            )

            // Bottom-inside frosted controls matching reference: [ ▶ Play Now ]  ( ↓ )        ( ••• )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = activeItem.onPrimaryClick,
                            shape = RoundedCornerShape(26.dp),
                            color = Color.White.copy(alpha = 0.24f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.36f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("${testTagPrefix}_play_now_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = com.example.ui.icons.SmoothIcons.Play,
                                    contentDescription = activeItem.primaryLabel,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = activeItem.primaryLabel,
                                    color = Color.White,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        GlassCircleActionButton(
                            icon = activeItem.secondaryIcon,
                            contentDescription = activeItem.secondaryContentDescription,
                            onClick = activeItem.onSecondaryClick,
                            containerColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.testTag("${testTagPrefix}_secondary_button")
                        )
                    }

                    GlassCircleActionButton(
                        icon = Icons.Filled.MoreHoriz,
                        contentDescription = "More details for ${activeItem.title}",
                        onClick = activeItem.onMoreClick,
                        containerColor = Color.White.copy(alpha = 0.18f),
                        modifier = Modifier.testTag("${testTagPrefix}_more_button")
                    )
                }

                if (items.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(items.size.coerceAtMost(8)) { idx ->
                            val isSelected = idx == (pagerState.currentPage % items.size.coerceAtMost(8))
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 3.dp)
                                    .height(4.dp)
                                    .width(if (isSelected) 18.dp else 6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (isSelected) CyanAccent else Color.White.copy(alpha = 0.35f)
                                    )
                            )
                        }
                    }
                }
            }
        }
        }

        // 2) Centered metadata strip + Title & Badge + Synopsis beneath the curve
        AnimatedContent(
            targetState = activeItem,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "hero_details_fade"
        ) { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { item.onCardClick() }
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                if (item.metadataItems.isNotEmpty()) {
                    Text(
                        text = item.metadataItems.joinToString("  •  "),
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item.title,
                        color = TextPrimary,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (!item.badgePrefix.isNullOrBlank() || !item.badgeValue.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!item.badgePrefix.isNullOrBlank()) {
                                Surface(
                                    color = if (item.badgeFilled) item.badgeColor else item.badgeColor.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = item.badgePrefix,
                                        color = if (item.badgeFilled) Color(0xFF0A0D14) else item.badgeColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (!item.badgeValue.isNullOrBlank()) {
                                Text(
                                    text = item.badgeValue,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                if (item.synopsis.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.synopsis,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun HeroLandscapeCard(
    title: String,
    subtitle: String?,
    imageUrl: String?,
    badgeText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
        modifier = modifier
            .width(236.dp)
            .height(140.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(ElectricBlue.copy(alpha = 0.45f), ObsidianCard)
                            )
                        )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC060B16))
                        )
                    )
            )

            if (!badgeText.isNullOrBlank()) {
                Surface(
                    color = ElectricBlue.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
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
