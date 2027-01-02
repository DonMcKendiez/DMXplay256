package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.DownloadTaskStatus
import com.example.data.local.FavoriteEntity
import com.example.data.local.HistoryEntity
import com.example.data.model.MusicTrack
import com.example.data.network.NetworkSpeedAdvisor
import com.example.downloads.SmartDownloadItem
import com.example.downloads.SmartDownloadStatus
import com.example.ui.icons.SmoothIcons
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CinematicRed
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.SapphireElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.ActiveDownload
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Unified row model for the single newest-first Download page combining
 * offline movies/series, offline music queue/library, and link-downloader items.
 */
sealed class UnifiedDownloadEntry(
    val uniqueKey: String,
    val sortTimestampMs: Long
) {
    class ActiveVideo(
        val active: ActiveDownload,
        timestampMs: Long
    ) : UnifiedDownloadEntry("active_vid_${active.id}", timestampMs)

    class AudioQueue(
        val task: DownloadTaskEntity
    ) : UnifiedDownloadEntry("audio_q_${task.taskId}", task.updatedAt)

    class LinkItem(
        val item: SmartDownloadItem
    ) : UnifiedDownloadEntry("link_${item.id}", item.createdAtMs)

    class SavedVideoGroup(
        val showName: String,
        val files: List<File>,
        timestampMs: Long
    ) : UnifiedDownloadEntry(
        "saved_vid_${showName}_${files.firstOrNull()?.absolutePath.orEmpty()}",
        timestampMs
    )

    class SavedMusic(
        val track: MusicTrack,
        val filePath: String,
        timestampMs: Long
    ) : UnifiedDownloadEntry("saved_mus_${track.id}", timestampMs)
}

@Composable
internal fun DownloadTypePill(label: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = tint.copy(alpha = 0.16f),
        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun UnifiedLinkDownloadCard(
    item: SmartDownloadItem,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit
) {
    val accent = when (item.status) {
        SmartDownloadStatus.COMPLETED -> Color(0xFF10B981)
        SmartDownloadStatus.FAILED -> Color(0xFFEF4444)
        SmartDownloadStatus.WAITING_NETWORK, SmartDownloadStatus.RETRYING -> AccentAmber
        else -> CyanAccent
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.36f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_link_card_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SapphireElevated)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.title,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DownloadTypePill(
                            label = if (item.format.isAudio) "Link MP3" else "Link MP4",
                            tint = CyanAccent
                        )
                        Text(
                            text = buildString {
                                append(item.format.label)
                                if (item.engineLabel.isNotBlank()) append(" • ${item.engineLabel}")
                            },
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("download_link_delete_${item.id}")) {
                    Icon(Icons.Filled.DeleteOutline, "Remove", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }

            if (item.status == SmartDownloadStatus.DOWNLOADING ||
                item.status == SmartDownloadStatus.RESOLVING ||
                item.status == SmartDownloadStatus.RETRYING
            ) {
                LinearProgressIndicator(
                    progress = { (item.progress / 100f).coerceIn(0.02f, 1f) },
                    color = accent,
                    trackColor = SapphireElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                )
                Text(
                    text = when (item.status) {
                        SmartDownloadStatus.RESOLVING -> "Finding best stream…"
                        SmartDownloadStatus.RETRYING -> item.errorMessage.ifBlank {
                            "Auto-retrying (${item.retryAttempt}/${item.maxRetries})…"
                        }
                        else -> "${item.progress}% • ${NetworkSpeedAdvisor.formatFileSize(item.downloadedBytes)}" +
                            if (item.totalBytes > 0L) " / ${NetworkSpeedAdvisor.formatFileSize(item.totalBytes)}" else ""
                    },
                    color = TextSecondary,
                    fontSize = 11.5.sp
                )
            } else if (item.status == SmartDownloadStatus.QUEUED) {
                Text("Queued • waiting to start", color = TextSecondary, fontSize = 11.5.sp)
            } else if (item.errorMessage.isNotBlank()) {
                Text(item.errorMessage, color = accent, fontSize = 11.5.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (item.status) {
                    SmartDownloadStatus.COMPLETED -> {
                        Button(
                            onClick = onOpen,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("download_link_play_${item.id}")
                        ) {
                            Icon(SmoothIcons.Play, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onShare,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("download_link_share_${item.id}")
                        ) {
                            Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share", fontSize = 12.5.sp)
                        }
                    }
                    SmartDownloadStatus.FAILED, SmartDownloadStatus.WAITING_NETWORK -> {
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("download_link_retry_${item.id}")
                        ) {
                            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
internal fun UnifiedAudioQueueCard(
    task: DownloadTaskEntity,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val pct = if (task.totalBytes > 0L) {
        ((task.downloadedBytes * 100L) / task.totalBytes).toInt().coerceIn(0, 100)
    } else 0
    val isPausedByUser = task.userPaused || task.status == DownloadTaskStatus.PAUSED_USER
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(task.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                DownloadTypePill(label = "Music", tint = CyanAccent)
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                    color = CyanAccent,
                    trackColor = ObsidianDark
                )
                val stLabel = when (task.status) {
                    DownloadTaskStatus.WAITING_NETWORK -> "Waiting for network"
                    DownloadTaskStatus.PAUSED_USER -> "Paused by user"
                    DownloadTaskStatus.FAILED -> "Auto-retry on reconnect"
                    else -> "Downloading $pct%"
                }
                Text(stLabel, color = if (isPausedByUser) AccentAmber else TextSecondary, fontSize = 11.sp)
            }
            IconButton(onClick = onTogglePause) {
                Icon(
                    imageVector = if (isPausedByUser) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (isPausedByUser) "Resume audio" else "Pause audio",
                    tint = if (isPausedByUser) Color(0xFF10B981) else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onCancel) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel audio", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun UnifiedActiveVideoCard(
    active: ActiveDownload,
    onRetry: () -> Unit,
    onTogglePauseResume: (Boolean) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val anyFilmDir = remember {
        val base = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
        val primary = File(base, "DMXplay")
        if (primary.exists()) primary else File(base, "Genga World")
    }
    val safeActiveTitle = remember(active.title) { active.title.replace(Regex("[^a-zA-Z0-9.-]"), "_") }
    val safeShowPrefix = remember(active.title) {
        val match = Regex("(.*?)(_S\\d+E\\d+.*|$)").find(safeActiveTitle)
        match?.groupValues?.get(1)?.trim() ?: safeActiveTitle
    }
    val activePosterFile = remember(active.title) {
        val searchDirs = mutableListOf<File>()
        searchDirs.add(anyFilmDir)
        context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)?.let { searchDirs.add(File(it, "DMXplay")) }
        searchDirs.add(File(context.filesDir, "DMXplay"))
        val extensions = listOf("jpg", "webp", "png", "jpeg")
        for (d in searchDirs.distinct()) {
            for (ext in extensions) {
                val tFile = File(d, "$safeActiveTitle.$ext")
                if (tFile.exists() && tFile.length() > 0) return@remember tFile
                val sFile = File(d, "$safeShowPrefix.$ext")
                if (sFile.exists() && sFile.length() > 0) return@remember sFile
            }
        }
        null
    }
    val posterModel: Any? = if (activePosterFile != null && activePosterFile.exists()) {
        activePosterFile
    } else active.posterUrl.takeIf { it.isNotEmpty() }

    val isFailed = active.status == android.app.DownloadManager.STATUS_FAILED
    val isPaused = active.status == android.app.DownloadManager.STATUS_PAUSED

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, (if (isFailed) Color(0xFFEF4444) else ElectricBlue).copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (posterModel != null) {
                AsyncImage(
                    model = posterModel,
                    contentDescription = "Poster",
                    modifier = Modifier.size(56.dp, 46.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp, 46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDark),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Download, contentDescription = "Downloading", tint = CinematicRed, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = active.title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                DownloadTypePill(label = "Video", tint = ElectricBlue)
                LinearProgressIndicator(
                    progress = { if (active.progress > 0) active.progress / 100f else 0f },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                    color = when {
                        isFailed -> Color(0xFFEF4444)
                        isPaused -> AccentAmber
                        else -> CinematicRed
                    },
                    trackColor = ObsidianDark
                )
                val statusText = when (active.status) {
                    android.app.DownloadManager.STATUS_FAILED ->
                        if (active.errorReason.isNotBlank()) "Failed · ${active.errorReason}" else "Failed · Tap retry"
                    android.app.DownloadManager.STATUS_PAUSED ->
                        if (active.reason == android.app.DownloadManager.PAUSED_WAITING_FOR_NETWORK ||
                            active.reason == android.app.DownloadManager.PAUSED_QUEUED_FOR_WIFI
                        ) "Waiting for network..." else "Paused"
                    android.app.DownloadManager.STATUS_PENDING -> "Pending..."
                    else -> {
                        val connSuffix = if (active.activeConnections > 1) " · ${active.activeConnections}x" else ""
                        "Downloading...$connSuffix"
                    }
                }
                Text(
                    text = if (isFailed) statusText else {
                        "${active.progress}% (${NetworkSpeedAdvisor.formatFileSize(active.downloadedBytes)} / ${NetworkSpeedAdvisor.formatFileSize(active.totalBytes)}) • $statusText"
                    },
                    color = when {
                        isFailed -> Color(0xFFF87171)
                        isPaused -> AccentAmber
                        else -> TextSecondary
                    },
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            if (isFailed) {
                IconButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("download_retry_button_${active.id}")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Retry Download", tint = CyanAccent, modifier = Modifier.size(22.dp))
                }
            } else {
                IconButton(onClick = { onTogglePauseResume(isPaused) }) {
                    Icon(
                        imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (isPaused) "Resume" else "Pause",
                        tint = if (isPaused) Color(0xFF10B981) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = onCancel) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = if (isFailed) "Remove Failed Download" else "Cancel Download",
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun UnifiedSavedMusicCard(
    track: MusicTrack,
    filePath: String,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.OfflinePin, contentDescription = "Offline ready", tint = Color(0xFF10B981), modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(track.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DownloadTypePill(label = "Music", tint = Color(0xFF10B981))
                    Text(
                        text = track.artist.ifBlank { "Offline Audio" },
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Play offline", tint = CyanAccent, modifier = Modifier.size(22.dp))
            }
            if (filePath.isNotBlank()) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete music", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
internal fun UnifiedSavedVideoCard(
    showName: String,
    filesForShow: List<File>,
    isExpanded: Boolean,
    historyEntities: List<HistoryEntity>,
    favoriteEntities: List<FavoriteEntity>,
    onToggleExpand: () -> Unit,
    onPlayFile: (File) -> Unit,
    onDeleteFile: (File, Boolean) -> Unit,
    onDeleteAll: (List<File>, File, String) -> Unit
) {
    val context = LocalContext.current
    val anyFilmDir = remember {
        val base = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
        val primary = File(base, "DMXplay")
        if (primary.exists()) primary else File(base, "Genga World")
    }
    val safeShowPrefix = remember(showName) { showName.replace(Regex("[^a-zA-Z0-9.-]"), "_") }

    val posterFile = remember(showName, filesForShow) {
        val searchDirs = mutableListOf<File>()
        filesForShow.firstOrNull()?.parentFile?.let { searchDirs.add(it) }
        filesForShow.firstOrNull()?.parentFile?.parentFile?.let { searchDirs.add(it) }
        searchDirs.add(anyFilmDir)
        File(anyFilmDir, safeShowPrefix).let { if (it.exists()) searchDirs.add(it) }
        context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)?.let { searchDirs.add(File(it, "DMXplay")) }
        searchDirs.add(File(context.filesDir, "DMXplay"))
        val extensions = listOf("jpg", "webp", "png", "jpeg")
        for (d in searchDirs.distinct()) {
            val posterJpg = File(d, "poster.jpg")
            if (posterJpg.exists() && posterJpg.length() > 0) return@remember posterJpg
            for (ext in extensions) {
                val p = File(d, "$safeShowPrefix.$ext")
                if (p.exists() && p.length() > 0) return@remember p
            }
        }
        null
    }

    val matchedPosterUrl = remember(showName, historyEntities, favoriteEntities) {
        val clean = showName.replace(Regex("[^a-zA-Z0-9]"), "").lowercase()
        historyEntities.firstOrNull { h ->
            val hClean = h.name.replace(Regex("[^a-zA-Z0-9]"), "").lowercase()
            hClean.isNotEmpty() && (hClean == clean || clean.contains(hClean) || hClean.contains(clean))
        }?.poster?.takeIf { it.isNotBlank() }
            ?: favoriteEntities.firstOrNull { f ->
                val fClean = f.name.replace(Regex("[^a-zA-Z0-9]"), "").lowercase()
                fClean.isNotEmpty() && (fClean == clean || clean.contains(fClean) || fClean.contains(clean))
            }?.poster?.takeIf { it.isNotBlank() }
    }

    val videoFramePoster = produceState<android.graphics.Bitmap?>(initialValue = null, key1 = showName, key2 = posterFile) {
        if (posterFile != null) {
            value = null
            return@produceState
        }
        val firstVid = filesForShow.firstOrNull { it.extension.lowercase() in listOf("mp4", "mkv", "webm", "ts", "avi") && it.exists() }
        if (firstVid != null) {
            withContext(Dispatchers.IO) {
                try {
                    val r = android.media.MediaMetadataRetriever()
                    r.setDataSource(firstVid.absolutePath)
                    val durMs = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 60000L
                    val timeUs = (durMs * 1000L * 0.15f).toLong().coerceAtLeast(1000000L)
                    val bmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                        r.getScaledFrameAtTime(timeUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 360)
                    } else {
                        r.getFrameAtTime(timeUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                    r.release()
                    value = bmp
                } catch (_: Throwable) {}
            }
        }
    }

    LaunchedEffect(matchedPosterUrl, posterFile) {
        if (posterFile == null && !matchedPosterUrl.isNullOrBlank()) {
            val targetShowDir = filesForShow.firstOrNull()?.parentFile?.parentFile ?: File(anyFilmDir, safeShowPrefix)
            if (!targetShowDir.exists()) targetShowDir.mkdirs()
            withContext(Dispatchers.IO) {
                runCatching {
                    val client = okhttp3.OkHttpClient()
                    val req = okhttp3.Request.Builder().url(matchedPosterUrl).build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val bytes = resp.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val showPoster = File(targetShowDir, "poster.jpg")
                                if (!showPoster.exists()) showPoster.writeBytes(bytes)
                            }
                        }
                    }
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (filesForShow.size == 1) onPlayFile(filesForShow.first()) else onToggleExpand()
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activePosterModel: Any? = posterFile ?: matchedPosterUrl ?: videoFramePoster.value
                if (activePosterModel != null) {
                    AsyncImage(
                        model = activePosterModel,
                        contentDescription = showName,
                        modifier = Modifier.size(56.dp, 80.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier.size(56.dp, 80.dp).clip(RoundedCornerShape(8.dp)).background(ObsidianDark),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = CinematicRed, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = showName,
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DownloadTypePill(
                            label = if (filesForShow.size > 1) "Series" else "Movie",
                            tint = Color(0xFF10B981)
                        )
                        Text(
                            text = if (filesForShow.size > 1) {
                                "${filesForShow.size} Episodes • ${NetworkSpeedAdvisor.formatFileSize(filesForShow.sumOf { it.length() })}"
                            } else {
                                NetworkSpeedAdvisor.formatFileSize(filesForShow.first().length())
                            },
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                if (filesForShow.size > 1) {
                    var showMenuExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { showMenuExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Options", tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = showMenuExpanded,
                            onDismissRequest = { showMenuExpanded = false },
                            shape = RoundedCornerShape(12.dp),
                            containerColor = Color(0xFF222226)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Save All (${filesForShow.size})", color = Color.White, fontSize = 14.sp) },
                                leadingIcon = { Icon(Icons.Filled.Save, "Save All", tint = Color.White, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMenuExpanded = false
                                    filesForShow.forEach { f -> saveVideoToCameraRoll(context, f) }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete All (${filesForShow.size})", color = Color(0xFFEF4444), fontSize = 14.sp) },
                                leadingIcon = { Icon(Icons.Filled.Delete, "Delete All", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showMenuExpanded = false
                                    onDeleteAll(filesForShow, anyFilmDir, safeShowPrefix)
                                }
                            )
                        }
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = "Expand",
                        tint = TextSecondary,
                        modifier = Modifier.padding(4.dp)
                    )
                } else if (filesForShow.isNotEmpty()) {
                    val singleFile = filesForShow.first()
                    DownloadItemOptionsMenu(
                        file = singleFile,
                        iconSize = 20.dp,
                        onDelete = { onDeleteFile(singleFile, true) }
                    )
                }
            }

            if (isExpanded && filesForShow.size > 1) {
                Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                    filesForShow.forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianDark)
                                .clickable { onPlayFile(file) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = CinematicRed, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val epMatch = Regex("_S(\\d+)E(\\d+)").find(file.nameWithoutExtension)
                                val epName = if (epMatch != null) {
                                    "Season ${epMatch.groupValues[1]} Episode ${epMatch.groupValues[2]}"
                                } else file.nameWithoutExtension
                                Text(text = epName, color = TextPrimary, fontSize = 13.sp)
                                Text(text = NetworkSpeedAdvisor.formatFileSize(file.length()), color = TextSecondary, fontSize = 11.sp)
                            }
                            DownloadItemOptionsMenu(
                                file = file,
                                iconSize = 18.dp,
                                onDelete = { onDeleteFile(file, filesForShow.size <= 1) }
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun shareLocalMediaFile(context: Context, file: File, mimeType: String, title: String) {
    if (!file.exists()) {
        Toast.makeText(context, "File not found on disk", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title"))
    }
}
