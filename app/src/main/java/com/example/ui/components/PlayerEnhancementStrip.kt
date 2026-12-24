package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MovieSubject
import com.example.ui.theme.*

/**
 * Compact Visha-inspired Audio-Only overlay shown inside the player surface when Headphone mode is ON.
 */
@Composable
fun AudioOnlyOverlayCard(
    title: String,
    subtitle: String,
    onSwitchBackToVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A1A3A), ObsidianDark, Color(0xFF050A14))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = ElectricBlue.copy(alpha = 0.25f),
                border = BorderStroke(1.5.dp, CyanAccent.copy(alpha = 0.7f)),
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Headphones,
                        contentDescription = "Audio Only Mode",
                        tint = CyanAccent,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Text(
                text = "Audio-Only Mode",
                color = CyanAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onSwitchBackToVideo,
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Return to Video", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * MovieBox-style action pill bar shown right below the embedded 16:9 player surface in portrait mode.
 */
@Composable
fun EmbeddedPlayerQuickBar(
    subject: MovieSubject,
    isAudioOnly: Boolean,
    isTrailerMode: Boolean = false,
    onToggleAudioOnly: () -> Unit,
    onAutoMatchSubtitles: () -> Unit,
    onAddToList: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianDark)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = subject.name,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isTrailerMode) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CyanAccent.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = "TRAILER",
                                color = CyanAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!subject.rating.isNullOrBlank() && subject.rating != "0") {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(13.dp))
                        Text(subject.rating, color = Color(0xFFFFD54F), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    listOfNotNull(
                        subject.year?.takeIf { it.isNotBlank() && it != "Not available" },
                        subject.duration?.takeIf { it.isNotBlank() && it != "Not available" },
                        subject.genres.firstOrNull()
                    ).take(3).forEach { meta ->
                        Text("• $meta", color = TextSecondary, fontSize = 11.5.sp)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isTrailerMode) {
                QuickActionChip(
                    icon = if (isAudioOnly) Icons.Filled.Videocam else Icons.Filled.Headphones,
                    label = if (isAudioOnly) "Video" else "Audio Only",
                    highlighted = isAudioOnly,
                    onClick = onToggleAudioOnly
                )
                QuickActionChip(
                    icon = Icons.Filled.ClosedCaption,
                    label = "Auto CC",
                    highlighted = false,
                    onClick = onAutoMatchSubtitles
                )
            }
            QuickActionChip(
                icon = Icons.Filled.PlaylistAdd,
                label = "Add to list",
                highlighted = false,
                onClick = onAddToList
            )
            QuickActionChip(
                icon = Icons.Filled.Share,
                label = "Share",
                highlighted = false,
                onClick = onShare
            )
            if (!isTrailerMode) {
                QuickActionChip(
                    icon = Icons.Filled.Download,
                    label = "Download",
                    highlighted = false,
                    onClick = onDownload
                )
                QuickActionChip(
                    icon = Icons.Filled.FolderOpen,
                    label = "Downloads",
                    highlighted = false,
                    onClick = onOpenDownloads
                )
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (highlighted) ElectricBlue.copy(alpha = 0.35f) else ObsidianCard,
        border = BorderStroke(1.dp, if (highlighted) CyanAccent else BorderGlow.copy(alpha = 0.5f)),
        modifier = Modifier.heightIn(min = 42.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) CyanAccent else TextPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = if (highlighted) CyanAccent else TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
