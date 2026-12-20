package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.ProgrammeTrackerStore
import com.example.ui.theme.*
import com.example.util.SubtitleAutoMatcher
import com.example.util.UserSignalsAndRegionManager
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun PersonalizationSettingsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val region by UserSignalsAndRegionManager.regionFlow.collectAsState()
    val tracked by ProgrammeTrackerStore.trackedFlow.collectAsState()

    var autoSubs by remember { mutableStateOf(SubtitleAutoMatcher.isAutoMatchEnabled(context)) }
    var showCountryDialog by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var showTrackedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        UserSignalsAndRegionManager.init(context)
        ProgrammeTrackerStore.ensureLoaded(context)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "PERSONALIZATION & TRACKER",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = CyanAccent,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(start = 4.dp)
        )

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                // Auto-location toggle
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.MyLocation, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Auto-Detect Region", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("${region.countryName} (${region.source})", color = TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                    Switch(
                        checked = region.autoDetect,
                        onCheckedChange = { checked ->
                            UserSignalsAndRegionManager.setAutoDetect(context, checked)
                            if (checked) {
                                scope.launch { UserSignalsAndRegionManager.detectRegion(context, forceGps = true) }
                            }
                        }
                    )
                }

                HorizontalDivider(color = BorderGlow.copy(alpha = 0.25f))

                // Manual Country override
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCountryDialog = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_country_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Country & Live TV Region", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("${region.countryCode} ›", color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = BorderGlow.copy(alpha = 0.25f))

                // Language override
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLangDialog = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_language_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Translate, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Preferred Language & Subs", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("${region.languageCode.uppercase(Locale.US)} ›", color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = BorderGlow.copy(alpha = 0.25f))

                // Auto-match subtitles & lyrics toggle
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.ClosedCaption, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Auto-Match Subtitles & Lyrics", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Cache matched .srt/.vtt & .lrc locally", color = TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                    Switch(
                        checked = autoSubs,
                        onCheckedChange = {
                            autoSubs = it
                            SubtitleAutoMatcher.setAutoMatchEnabled(context, it)
                        }
                    )
                }

                HorizontalDivider(color = BorderGlow.copy(alpha = 0.25f))

                // Tracked releases & TV reminders
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTrackedDialog = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_tracked_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Tracked Releases & TV Alerts", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("${tracked.size} active reminders", color = TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
                }

                HorizontalDivider(color = BorderGlow.copy(alpha = 0.25f))

                // Download Directory info
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Download Directory", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Internal Storage / Downloads / DMXplay", color = TextSecondary, fontSize = 11.5.sp)
                    }
                }

                HorizontalDivider(color = BorderGlow.copy(alpha = 0.25f))

                // Reset For-You Recommendations
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            UserSignalsAndRegionManager.resetRecommendations(context)
                            Toast.makeText(context, "For-You recommendations reset", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("settings_reset_recs_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Reset For-You Recommendations", color = Color(0xFFFFB74D), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showCountryDialog) {
        AlertDialog(
            onDismissRequest = { showCountryDialog = false },
            containerColor = ObsidianCard,
            title = { Text("Select Country", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(UserSignalsAndRegionManager.supportedRegions) { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    UserSignalsAndRegionManager.setManualRegion(context, r.code, r.defaultLang)
                                    showCountryDialog = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(r.name, color = if (r.code == region.countryCode) CyanAccent else TextPrimary)
                            Text(r.code, color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCountryDialog = false }) { Text("Close", color = CyanAccent) } }
        )
    }

    if (showLangDialog) {
        AlertDialog(
            onDismissRequest = { showLangDialog = false },
            containerColor = ObsidianCard,
            title = { Text("Preferred Language", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(UserSignalsAndRegionManager.supportedLanguages) { (code, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    UserSignalsAndRegionManager.setLanguage(context, code)
                                    showLangDialog = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, color = if (code == region.languageCode) CyanAccent else TextPrimary)
                            Text(code.uppercase(Locale.US), color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLangDialog = false }) { Text("Close", color = CyanAccent) } }
        )
    }

    if (showTrackedDialog) {
        AlertDialog(
            onDismissRequest = { showTrackedDialog = false },
            containerColor = ObsidianCard,
            title = { Text("Tracked Releases & TV Alerts", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                if (tracked.isEmpty()) {
                    Text("No active trackers yet. Tap Track Release on any movie/series or Remind Me in the Live TV Guide.", color = TextSecondary, fontSize = 13.sp)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tracked, key = { it.id }) { item ->
                            Surface(shape = RoundedCornerShape(14.dp), color = SapphireElevated) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            item.targetType.replace("_", " ") + (item.channelName.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    IconButton(onClick = { ProgrammeTrackerStore.removeTracked(context, item.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = Color(0xFFFF8A80))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTrackedDialog = false }) { Text("Done", color = CyanAccent) } }
        )
    }
}
