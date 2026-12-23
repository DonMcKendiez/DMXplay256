package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.UnifiedChannel
import com.example.data.network.ChannelAboutState
import com.example.data.network.IptvChannelMetadataRepository
import com.example.data.network.IptvOrgRepository
import com.example.data.network.ProgrammeSlot
import com.example.data.repository.ProgrammeTrackerStore
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IptvChannelDetailScreen(
    channel: UnifiedChannel,
    similarChannels: List<UnifiedChannel>,
    countryCode: String,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onWatchLive: (UnifiedChannel) -> Unit,
    onSelectChannel: (UnifiedChannel) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var aboutState by remember(channel.id, channel.name) { mutableStateOf<ChannelAboutState>(ChannelAboutState.Loading) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var epgSlots by remember(channel.id, countryCode) { mutableStateOf<List<ProgrammeSlot>>(emptyList()) }
    var reminderSetIds by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(channel.id, channel.name, refreshTrigger) {
        aboutState = ChannelAboutState.Loading
        aboutState = IptvChannelMetadataRepository.loadChannelAbout(
            context = context,
            channelId = channel.id,
            channelName = channel.name,
            category = channel.category,
            countryCode = countryCode,
            forceRefresh = refreshTrigger > 0
        )
    }

    LaunchedEffect(channel.id, countryCode) {
        try {
            val (_, epgMap) = IptvOrgRepository.loadRegionGuide(countryCode.ifBlank { "ug" })
            val key = channel.id.lowercase(Locale.ROOT)
            val altKey = channel.name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
            epgSlots = epgMap[key]
                ?: epgMap.entries.firstOrNull { (k, _) -> k.replace(Regex("[^a-z0-9]"), "").contains(altKey) }?.value
                ?: emptyList()
        } catch (_: Exception) {
            epgSlots = emptyList()
        }
    }

    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            // 1. Movie-Style Hero Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF0E224A), SapphireElevated, ObsidianDark)
                            )
                        )
                ) {
                    if (!channel.logo.isNullOrBlank()) {
                        AsyncImage(
                            model = channel.logo,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.22f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.45f),
                                        Color.Transparent,
                                        ObsidianDark.copy(alpha = 0.72f),
                                        ObsidianDark
                                    )
                                )
                            )
                    )

                    // Top bar actions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = GlassPillSurface,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("iptv_detail_back_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                onClick = onToggleFavorite,
                                shape = CircleShape,
                                color = GlassPillSurface,
                                border = BorderStroke(1.dp, if (isFavorite) CyanAccent else Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("iptv_detail_favorite_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                                        tint = if (isFavorite) CyanAccent else Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "Watch ${channel.name} live on DMXplay!")
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share ${channel.name}"))
                                },
                                shape = CircleShape,
                                color = GlassPillSurface,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("iptv_detail_share_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = "Share channel",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Centered channel artwork badge
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(top = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = Color(0xFF0E1B34).copy(alpha = 0.92f),
                            border = BorderStroke(1.5.dp, CyanAccent.copy(alpha = 0.55f)),
                            modifier = Modifier.size(116.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(14.dp)) {
                                if (!channel.logo.isNullOrBlank()) {
                                    AsyncImage(
                                        model = channel.logo,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.LiveTv,
                                        contentDescription = channel.name,
                                        tint = CyanAccent,
                                        modifier = Modifier.size(48.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFFE53935).copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF5252))
                                )
                                Text(
                                    text = "LIVE TV",
                                    color = Color(0xFFFFCDD2),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                    }

                    // Bottom frosted metadata pills (matching Movie DetailScreen)
                    val meta = (aboutState as? ChannelAboutState.Success)?.meta
                    val pills = buildList {
                        add(channel.category.ifBlank { "General" })
                        if (countryCode.isNotBlank()) add(countryCode.uppercase(Locale.US))
                        if (!meta?.format.isNullOrBlank()) add(meta!!.format)
                        if (meta?.languages?.isNotEmpty() == true) add(meta.languages.first())
                        if (channel.directKeyId != null) add("DRM HD") else add("Free Live")
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        pills.forEachIndexed { idx, label ->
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

            // 2. Frosted 26.dp Info Card + Primary Watch Live Button (matches Movie DetailScreen)
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = channel.name,
                                    color = TextPrimary,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = CyanAccent.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = when {
                                            channel.isJioTv -> "JIO TV"
                                            channel.isDirectWorker -> "DIRECT HD"
                                            else -> "IPTV"
                                        },
                                        color = CyanAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = { onWatchLive(channel) },
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("iptv_watch_live_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Watch Live Now",
                                    color = Color.White,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onToggleFavorite,
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, if (isFavorite) CyanAccent else BorderGlow.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        contentDescription = null,
                                        tint = if (isFavorite) CyanAccent else TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isFavorite) "Saved" else "Favorite",
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val nowSlot = epgSlots.firstOrNull { it.endMs > System.currentTimeMillis() }
                                        ProgrammeTrackerStore.toggleTrackLiveProgramme(
                                            context = context,
                                            programmeId = nowSlot?.id ?: "ch_${channel.id}_${System.currentTimeMillis() / 3600000}",
                                            title = nowSlot?.title ?: "${channel.name} Live Broadcast",
                                            channelName = channel.name,
                                            logoUrl = channel.logo.orEmpty(),
                                            airTimeMs = nowSlot?.startMs ?: (System.currentTimeMillis() + 30 * 60_000L)
                                        )
                                        Toast.makeText(context, "Reminder saved for ${channel.name}", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("iptv_detail_remind_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.NotificationsActive,
                                        contentDescription = null,
                                        tint = CyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Remind Me",
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Auto-Generated "About the Channel" (iptv-org GitHub + Gemini AI Logic)
            item {
                Spacer(modifier = Modifier.height(18.dp))
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = CyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "About the Channel",
                                        color = TextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (aboutState is ChannelAboutState.Success) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = ElectricBlue.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = (aboutState as ChannelAboutState.Success).sourceLabel,
                                            color = CyanAccent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            when (val state = aboutState) {
                                is ChannelAboutState.Loading -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(vertical = 6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = CyanAccent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Fetching iptv-org metadata & Gemini summary...",
                                            color = TextSecondary,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                is ChannelAboutState.Success -> {
                                    Text(
                                        text = state.summary,
                                        color = TextPrimary.copy(alpha = 0.92f),
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp
                                    )
                                    val m = state.meta
                                    if (m != null) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 6.dp)
                                        ) {
                                            if (m.network.isNotBlank()) MetaFactRow("Network", m.network)
                                            if (m.owners.isNotEmpty()) MetaFactRow("Owner", m.owners.joinToString(", "))
                                            if (m.launched.isNotBlank()) MetaFactRow("Launched", m.launched)
                                            if (m.categories.isNotEmpty()) MetaFactRow("Genres", m.categories.joinToString(" • "))
                                            if (m.languages.isNotEmpty()) MetaFactRow("Languages", m.languages.joinToString(", "))
                                            if (m.website.isNotBlank()) {
                                                TextButton(
                                                    onClick = {
                                                        try {
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.website)))
                                                        } catch (_: Exception) {}
                                                    },
                                                    contentPadding = PaddingValues(0.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Language,
                                                        contentDescription = null,
                                                        tint = CyanAccent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = m.website,
                                                        color = CyanAccent,
                                                        fontSize = 12.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                is ChannelAboutState.Error -> {
                                    Text(
                                        text = state.message,
                                        color = AccentAmber,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                    OutlinedButton(
                                        onClick = { refreshTrigger++ },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Retry", color = CyanAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Upcoming Program Guide / Schedule
            if (epgSlots.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "Program Schedule",
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                items(epgSlots.take(8), key = { "${it.id}_${it.startMs}" }) { slot ->
                    val isNow = System.currentTimeMillis() in slot.startMs..slot.endMs
                    val isReminded = slot.id in reminderSetIds
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isNow) SapphireElevated else ObsidianCard,
                        border = BorderStroke(
                            1.dp,
                            if (isNow) CyanAccent.copy(alpha = 0.55f) else BorderGlow.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isNow) "NOW • ${timeFmt.format(Date(slot.startMs))} – ${timeFmt.format(Date(slot.endMs))}"
                                    else "${timeFmt.format(Date(slot.startMs))} – ${timeFmt.format(Date(slot.endMs))}",
                                    color = if (isNow) CyanAccent else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = slot.title,
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (slot.description.isNotBlank()) {
                                    Text(
                                        text = slot.description,
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    ProgrammeTrackerStore.toggleTrackLiveProgramme(
                                        context = context,
                                        programmeId = slot.id,
                                        title = slot.title,
                                        channelName = channel.name,
                                        logoUrl = channel.logo.orEmpty(),
                                        airTimeMs = slot.startMs
                                    )
                                    reminderSetIds = if (isReminded) reminderSetIds - slot.id else reminderSetIds + slot.id
                                }
                            ) {
                                Icon(
                                    imageVector = if (isReminded) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                    contentDescription = "Toggle reminder",
                                    tint = if (isReminded) CyanAccent else TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // 5. Similar Channels Carousel
            if (similarChannels.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "Similar Channels",
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(similarChannels.take(14), key = { it.id + it.streamUrl }) { sim ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = ObsidianCard,
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .width(126.dp)
                                    .clickable { onSelectChannel(sim) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFF0E1B34),
                                        modifier = Modifier.size(64.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                            if (!sim.logo.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = sim.logo,
                                                    contentDescription = sim.name,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Filled.LiveTv,
                                                    contentDescription = sim.name,
                                                    tint = CyanAccent
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = sim.name,
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sim.category.ifBlank { "Live" },
                                        color = TextSecondary,
                                        fontSize = 10.sp,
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
}

@Composable
private fun MetaFactRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            color = TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(84.dp)
        )
        Text(
            text = value,
            color = TextPrimary,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
