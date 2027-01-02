package com.dmxplay.wear

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText

private val ObsidianDark = Color(0xFF060B16)
private val ObsidianCard = Color(0xFF0C1528)
private val ElectricBlue = Color(0xFF2563EB)
private val CyanAccent = Color(0xFF06B6D4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                DMXplayWearApp()
            }
        }
    }
}

@Composable
fun DMXplayWearApp() {
    val context = LocalContext.current

    fun openPortal(path: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://dmxplay.site$path"))
        context.startActivity(intent)
    }

    Scaffold(
        timeText = { TimeText() },
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        ScalingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianDark)
                .padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Text(
                    text = "DMXplay",
                    color = CyanAccent,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            item {
                Chip(
                    label = { Text("Watch Trending") },
                    secondaryLabel = { Text("Movies & Series") },
                    onClick = { openPortal("/movies.html") },
                    colors = ChipDefaults.primaryChipColors(backgroundColor = ElectricBlue),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Chip(
                    label = { Text("Live TV") },
                    secondaryLabel = { Text("Global Channels") },
                    onClick = { openPortal("/live-tv.html") },
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = ObsidianCard),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Chip(
                    label = { Text("Music & Lyrics") },
                    secondaryLabel = { Text("YouTube Music") },
                    onClick = { openPortal("/music.html") },
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = ObsidianCard),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Chip(
                    label = { Text("Nollywood Hub") },
                    secondaryLabel = { Text("Official Releases") },
                    onClick = { openPortal("/nollywood.html") },
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = ObsidianCard),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
