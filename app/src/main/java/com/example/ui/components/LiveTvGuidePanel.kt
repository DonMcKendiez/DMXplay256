package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.network.GuideChannel
import com.example.data.network.IptvOrgRepository
import com.example.data.network.ProgrammeSlot
import com.example.data.repository.ProgrammeTrackerStore
import com.example.ui.theme.*
import com.example.util.UserSignalsAndRegionManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LiveTvGuidePanel(
    onPlayChannel: (GuideChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val region by UserSignalsAndRegionManager.regionFlow.collectAsState()
    val tracked by ProgrammeTrackerStore.trackedFlow.collectAsState()

    var channels by remember { mutableStateOf<List<GuideChannel>>(emptyList()) }
    var epgMap by remember { mutableStateOf<Map<String, List<ProgrammeSlot>>>(emptyMap()) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf("All") }
    var showRegionPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        ProgrammeTrackerStore.ensureLoaded(context)
        UserSignalsAndRegionManager.init(context)
    }

    LaunchedEffect(region.countryCode) {
        isLoading = true
        val (chs, epg) = IptvOrgRepository.loadRegionGuide(region.countryCode)
        channels = chs
        epgMap = epg
        isLoading = false
    }

    val categories = remember(channels) {
        val dynamic = channels.map { it.group.ifBlank { "General" } }.distinct().sorted()
        listOf("All") + dynamic
    }

    val visibleChannels = remember(channels, selectedCategory) {
        if (selectedCategory == "All") channels
        else channels.filter { it.group.equals(selectedCategory, ignoreCase = true) }
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Region & Language bar + Refresh
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = { showRegionPicker = true },
                shape = RoundedCornerShape(20.dp),
                color = SapphireElevated,
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                modifier = Modifier.heightIn(min = 48.dp).testTag("guide_region_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.Public, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${region.countryName} (${region.countryCode})",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${region.source} • Tap to change",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            IconButton(
                onClick = {
                    scope.launch {
                        isLoading = true
                        val (chs, epg) = IptvOrgRepository.loadRegionGuide(region.countryCode, forceRefresh = true)
                        channels = chs
                        epgMap = epg
                        isLoading = false
                    }
                }
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh Guide", tint = CyanAccent)
            }
        }

        // Category chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            items(categories) { cat ->
                val selected = cat == selectedCategory
                FilterChip(
                    selected = selected,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(18.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricBlue,
                        selectedLabelColor = Color.White,
                        containerColor = ObsidianCard,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = CyanAccent)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Loading live channel schedule...", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
            visibleChannels.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No live channels found for ${region.countryName}. Try another region.",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            else -> {
                val now = System.currentTimeMillis()
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleChannels, key = { "${it.number}_${it.streamUrl}" }) { ch ->
                        val slots = epgMap[ch.id.lowercase(Locale.ROOT)].orEmpty()
                        val currentSlot = slots.firstOrNull { now in it.startMs..it.endMs } ?: slots.firstOrNull()
                        val upcomingSlots = slots.filter { it.startMs > now }.take(3)

                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = ObsidianCard,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                // Channel row + number badge + Watch button
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ElectricBlue.copy(alpha = 0.25f),
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = ch.number.toString(),
                                            color = CyanAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(SapphireElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (ch.logo.isNotBlank()) {
                                            AsyncImage(
                                                model = ch.logo,
                                                contentDescription = ch.name,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize().padding(4.dp)
                                            )
                                        } else {
                                            Text(
                                                text = ch.name.take(2).uppercase(Locale.US),
                                                color = CyanAccent,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ch.name,
                                            color = TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${ch.group} • ${ch.countryCode}",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Button(
                                        onClick = { onPlayChannel(ch) },
                                        shape = RoundedCornerShape(18.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 42.dp)
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("LIVE", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Now Playing timeline bar
                                val nowTitle = currentSlot?.title ?: "Live Broadcast • On Air"
                                val slotProgress = if (currentSlot != null && currentSlot.endMs > currentSlot.startMs) {
                                    ((now - currentSlot.startMs).toFloat() / (currentSlot.endMs - currentSlot.startMs).toFloat()).coerceIn(0f, 1f)
                                } else 0.35f

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "NOW: $nowTitle",
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (currentSlot != null) {
                                        Text(
                                            text = "${timeFmt.format(Date(currentSlot.startMs))}–${timeFmt.format(Date(currentSlot.endMs))}",
                                            color = CyanAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { slotProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                    color = CyanAccent,
                                    trackColor = SapphireElevated
                                )

                                // Upcoming schedule horizontal chips with Remind Me toggle
                                if (upcomingSlots.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(upcomingSlots, key = { it.id }) { slot ->
                                            val isSet = tracked.any { it.targetId == slot.id }
                                            Surface(
                                                onClick = {
                                                    val added = ProgrammeTrackerStore.toggleTrackLiveProgramme(
                                                        context = context,
                                                        programmeId = slot.id,
                                                        title = slot.title,
                                                        channelName = ch.name,
                                                        logoUrl = ch.logo,
                                                        airTimeMs = slot.startMs
                                                    )
                                                    Toast.makeText(
                                                        context,
                                                        if (added) "Reminder set for ${slot.title}" else "Reminder removed",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (isSet) ElectricBlue.copy(alpha = 0.28f) else SapphireElevated,
                                                border = BorderStroke(1.dp, if (isSet) CyanAccent else BorderGlow.copy(alpha = 0.5f))
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isSet) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                                        contentDescription = "Remind me",
                                                        tint = if (isSet) CyanAccent else TextSecondary,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Column {
                                                        Text(
                                                            text = slot.title,
                                                            color = TextPrimary,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.widthIn(max = 150.dp)
                                                        )
                                                        Text(
                                                            text = timeFmt.format(Date(slot.startMs)),
                                                            color = TextSecondary,
                                                            fontSize = 10.sp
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

    if (showRegionPicker) {
        AlertDialog(
            onDismissRequest = { showRegionPicker = false },
            containerColor = ObsidianCard,
            title = { Text("Select TV Region", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(UserSignalsAndRegionManager.supportedRegions) { r ->
                        val active = r.code == region.countryCode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    UserSignalsAndRegionManager.setManualRegion(context, r.code, r.defaultLang)
                                    showRegionPicker = false
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${r.name} (${r.code})",
                                color = if (active) CyanAccent else TextPrimary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            )
                            Text(r.defaultLang.uppercase(Locale.US), color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRegionPicker = false }) {
                    Text("Close", color = CyanAccent)
                }
            }
        )
    }
}
