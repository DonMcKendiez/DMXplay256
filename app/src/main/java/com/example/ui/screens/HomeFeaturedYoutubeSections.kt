package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.network.LinkedTrailerCard
import com.example.data.network.YouTubeMediaExtractor
import com.example.data.network.YouTubeSearchResult
import com.example.ui.theme.*
import com.example.util.MediaSourceRouter

/**
 * Reuses the exact Home "Featured Picks" 16:9 widescreen card template (284dp x 172dp,
 * RoundedCornerShape(20.dp), ObsidianCard, BorderGlow, bottom gradient scrim) for
 * YouTube-powered Home genre shelves (Nollywood, Music Videos, Mixtapes & Non-Stops,
 * Comedy, Sports).
 */
@Composable
fun HomeFeaturedYouTubeShelf(
    title: String,
    badgeLabel: String,
    items: List<YouTubeSearchResult>,
    isMusicCardDestination: Boolean = true,
    onItemClick: (YouTubeSearchResult) -> Unit
) {
    if (items.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = badgeLabel,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = CyanAccent,
                letterSpacing = 0.8.sp
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { "home_yt_${title}_${it.videoId}" }) { item ->
                Surface(
                    onClick = {
                        if (isMusicCardDestination) {
                            MediaSourceRouter.openMusicCard(
                                item = item,
                                playlistLabel = title,
                                relatedItems = items
                            )
                        } else {
                            onItemClick(item)
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(284.dp)
                        .height(172.dp)
                        .testTag("home_yt_card_${item.videoId}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = item.thumbnailUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(item.videoId) },
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.1f),
                                            Color.Transparent,
                                            ObsidianDark.copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                        IconButton(
                            onClick = { MediaSourceRouter.requestYouTubeDownload(item) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .testTag("home_yt_dl_${item.videoId}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.48f))
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download ${item.title}",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = listOf(item.channel, item.durationText)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                        .ifBlank { "Video Pool" },
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ElectricBlue.copy(alpha = 0.92f)
                                ) {
                                    Text(
                                        text = if (isMusicCardDestination) "MUSIC" else "YOUTUBE",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

/**
 * Home Featured Picks shelf for Upcoming Release & Hitting Trailers.
 * Each trailer card opens its linked Movie Card with the YouTube trailer attached!
 */
@Composable
fun HomeLinkedTrailersShelf(
    title: String,
    badgeLabel: String,
    trailers: List<LinkedTrailerCard>,
    onOpenMovieCard: (LinkedTrailerCard) -> Unit
) {
    if (trailers.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = badgeLabel,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = CyanAccent,
                letterSpacing = 0.8.sp
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(trailers, key = { "home_tr_${it.id}" }) { card ->
                Surface(
                    onClick = { onOpenMovieCard(card) },
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(284.dp)
                        .height(172.dp)
                        .testTag("home_trailer_${card.trailerVideoId}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = card.backdropUrl,
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.1f),
                                            Color.Transparent,
                                            ObsidianDark.copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ElectricBlue.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = card.releaseLabel,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                MediaSourceRouter.requestYouTubeDownload(
                                    id = card.trailerVideoId,
                                    title = "${card.title} (Trailer)",
                                    subtitle = card.subtitle,
                                    url = card.trailerUrl,
                                    thumbnailUrl = card.backdropUrl
                                )
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = "Download Trailer",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Text(
                                text = card.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${card.subtitle} • Watch on Movie Card",
                                color = CyanAccent.copy(alpha = 0.92f),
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

/**
 * Vertical TikTok-style Shorts entry shelf on Home launching ShortsPlayerScreen.
 */
@Composable
fun HomeShortsShelf(
    shorts: List<YouTubeSearchResult>
) {
    if (shorts.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Shorts",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Surface(
                onClick = { MediaSourceRouter.openShorts(shorts, 0, "For You") },
                shape = RoundedCornerShape(50),
                color = ElectricBlue.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WATCH ALL", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(shorts, key = { _, s -> "home_short_${s.videoId}" }) { idx, sh ->
                Surface(
                    onClick = { MediaSourceRouter.openShorts(shorts, idx, "For You") },
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .width(136.dp)
                        .height(220.dp)
                        .testTag("home_short_${sh.videoId}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = sh.thumbnailUrl.ifBlank { YouTubeMediaExtractor.fallbackThumbnailUrl(sh.videoId) },
                            contentDescription = sh.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.2f), ObsidianDark.copy(alpha = 0.92f))
                                    )
                                )
                        )
                        Text(
                            text = sh.title,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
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
