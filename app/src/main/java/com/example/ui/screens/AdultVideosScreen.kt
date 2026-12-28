package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.network.AdultVideoApiClient
import com.example.data.network.AdultVideoItem
import com.example.data.network.AdultVideoPlayback
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.vault.IncognitoVaultManager
import kotlinx.coroutines.launch

@Composable
fun AdultVideosScreen(
    isKidModeActive: Boolean,
    isAdultModeEnabled: Boolean,
    onEnableAdultMode: () -> Unit,
    onDisableAdultMode: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var ageConfirmed by rememberSaveable { mutableStateOf(isAdultModeEnabled) }
    var query by rememberSaveable { mutableStateOf("") }
    var videos by remember { mutableStateOf<List<AdultVideoItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var downloadingUrl by remember { mutableStateOf<String?>(null) }
    var playback by remember { mutableStateOf<AdultVideoPlayback?>(null) }

    LaunchedEffect(isKidModeActive) {
        if (isKidModeActive) onBack()
    }
    BackHandler(onBack = onBack)

    if (!ageConfirmed) {
        AlertDialog(
            onDismissRequest = onBack,
            title = { Text("18+ Adult Mode", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This area contains adult content. Confirm that you are at least 18 and understand that only legal content featuring consenting adults may be accessed. Downloads are encrypted in your private vault.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ageConfirmed = true
                        onEnableAdultMode()
                    }
                ) {
                    Text("Enable Adult Mode (18+)", color = CyanAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = onBack) {
                    Text("Cancel", color = TextSecondary)
                }
            },
            containerColor = ObsidianCard
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Column {
                    Text("Adult Mode", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Private vault · 18+", color = CyanAccent, fontSize = 11.sp)
                }
            }
            if (isAdultModeEnabled) {
                TextButton(onClick = onDisableAdultMode) {
                    Text("Turn off", color = TextSecondary)
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search videos") },
            enabled = !isSearching,
            trailingIcon = {
                IconButton(
                    enabled = !isSearching && query.trim().length >= 2,
                    onClick = {
                        isSearching = true
                        searchError = null
                        playback = null
                        scope.launch {
                            try {
                                videos = AdultVideoApiClient.search(query)
                            } catch (e: Exception) {
                                searchError = e.message ?: "Video search failed."
                                videos = emptyList()
                            } finally {
                                isSearching = false
                            }
                        }
                    }
                ) {
                    Icon(Icons.Filled.Search, contentDescription = "Search", tint = CyanAccent)
                }
            }
        )

        if (isSearching) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp),
                color = CyanAccent,
                strokeWidth = 2.dp
            )
        }
        searchError?.let {
            Text(it, color = Color(0xFFF87171), fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp))
        }
        playback?.let { current ->
            Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text(current.title, color = TextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AdultVideoPlayer(playback = current)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(videos, key = { it.id }) { video ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier.size(104.dp, 68.dp),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                video.title,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOf(video.length, video.views.takeIf { it.isNotBlank() }?.let { "$it views" })
                                    .filterNotNull()
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    enabled = downloadingUrl != video.url,
                                    onClick = {
                                        scope.launch {
                                            searchError = null
                                            try {
                                                playback = AdultVideoApiClient.resolve(video.url)
                                            } catch (e: Exception) {
                                                searchError = e.message ?: "Playback could not be started."
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                    Text("Play", color = CyanAccent)
                                }
                                TextButton(
                                    enabled = downloadingUrl == null,
                                    onClick = {
                                        downloadingUrl = video.url
                                        searchError = null
                                        scope.launch {
                                            try {
                                                AdultVideoApiClient.downloadToVault(context, video)
                                                IncognitoVaultManager.refreshItems(context)
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Saved encrypted in Incognito Vault.",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            } catch (e: Exception) {
                                                searchError = e.message ?: "Private download failed."
                                            } finally {
                                                downloadingUrl = null
                                            }
                                        }
                                    }
                                ) {
                                    if (downloadingUrl == video.url) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = CyanAccent, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Download, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                    }
                                    Text("Private", color = CyanAccent, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (videos.isEmpty() && !isSearching && searchError == null) {
            Text(
                "Search to browse. Downloads are saved only to the encrypted private vault.",
                color = TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun AdultVideoPlayer(playback: AdultVideoPlayback) {
    val context = LocalContext.current
    val player = remember(playback.url, playback.referer) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(mapOf("Referer" to playback.referer))
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(playback.url))
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    AndroidView(
        factory = { viewContext -> PlayerView(viewContext).apply { this.player = player } },
        update = { it.player = player },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .padding(top = 8.dp)
    )
}
