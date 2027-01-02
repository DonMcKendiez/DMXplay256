package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.FavoriteEntity
import com.example.data.local.HistoryEntity
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.StreamItem
import com.example.data.model.SubtitleItem
import com.example.ui.theme.*
import com.example.ui.components.SupportUnlockDialog
import com.example.ui.viewmodel.MovieViewModel
import com.example.ui.viewmodel.ActiveDownload
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.net.Uri
import android.content.Intent
import com.example.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt


import com.example.ui.player.*

object PosterDownloadTracker {
    val downloadingOrDownloadedShows: MutableSet<String> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    fun shouldDownload(showPrefix: String): Boolean {
        if (showPrefix.isBlank()) return false
        return downloadingOrDownloadedShows.add(showPrefix)
    }

    fun markFailed(showPrefix: String) {
        downloadingOrDownloadedShows.remove(showPrefix)
    }
}

fun downloadVideo(
    context: android.content.Context,
    url: String,
    title: String,
    posterUrl: String = "",
    showToast: Boolean = true,
    safeShowPrefixOverride: String? = null,
    subtitles: List<com.example.data.model.SubtitleItem> = emptyList()
): Long {
    val postToast: (String) -> Unit = { msg ->
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            } catch (_: Throwable) {}
        }
    }

    if (url.isEmpty()) {
        if (showToast) postToast("Stream URL is empty")
        return -1L
    }
    try {
        val safeTitle = title.replace(Regex("[^a-zA-Z0-9.-]"), "_")
        val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager

        val safeShowName = safeShowPrefixOverride?.ifBlank { null }
            ?: Regex("(?i)(.*?)(?:[\\s._-]*S\\d+E\\d+.*|$)").find(title)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            ?: Regex("(.*?)(_S\\d+E\\d+.*|$)").find(safeTitle)?.groupValues?.get(1)?.replace("_", " ")?.trim()
            ?: safeTitle
        val safeShowPrefix = safeShowName.replace(Regex("[^a-zA-Z0-9.-]"), "_")

        val pubMoviesDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
        val appMoviesDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: context.filesDir
        val canWritePublic = try {
            val testBase = java.io.File(pubMoviesDir, "DMXplay")
            (testBase.exists() || testBase.mkdirs()) && testBase.canWrite()
        } catch (_: Throwable) {
            false
        }
        val baseDir = if (canWritePublic) java.io.File(pubMoviesDir, "DMXplay") else java.io.File(appMoviesDir, "DMXplay")
        val showDir = java.io.File(baseDir, safeShowPrefix)
        if (!showDir.exists()) showDir.mkdirs()
        val epDir = java.io.File(showDir, safeTitle)
        if (!epDir.exists()) epDir.mkdirs()

        // 1. Download show poster ONLY ONCE into showDir/poster.jpg
        if (posterUrl.isNotEmpty()) {
            val showPoster = java.io.File(showDir, "poster.jpg")
            val namedPoster = java.io.File(showDir, "$safeShowPrefix.jpg")
            if (!showPoster.exists() && PosterDownloadTracker.shouldDownload(safeShowPrefix)) {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    try {
                        val referer = when {
                            posterUrl.contains("tmdb.org", ignoreCase = true) -> "https://www.themoviedb.org/"
                            posterUrl.contains("media-amazon", ignoreCase = true) || posterUrl.contains("imdb", ignoreCase = true) -> "https://www.imdb.com/"
                            else -> "https://moviebox.ph/"
                        }
                        val client = com.example.data.network.StreamReliabilityHelper.sharedDownloadOkHttpClient
                        val req = okhttp3.Request.Builder()
                            .url(posterUrl)
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                            .header("Referer", referer)
                            .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val bytes = resp.body?.bytes()
                                if (bytes != null && bytes.isNotEmpty()) {
                                    if (!showPoster.exists()) showPoster.writeBytes(bytes)
                                    try { if (!namedPoster.exists()) namedPoster.writeBytes(bytes) } catch (_: Throwable) {}
                                }
                            } else {
                                PosterDownloadTracker.markFailed(safeShowPrefix)
                            }
                        }
                    } catch (_: Exception) {
                        PosterDownloadTracker.markFailed(safeShowPrefix)
                    }
                }
            }
        }

        // 2. Download all subtitles into epDir
        if (subtitles.isNotEmpty()) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                val client = com.example.data.network.StreamReliabilityHelper.sharedDownloadOkHttpClient

                val uniqueSubs = mutableListOf<com.example.data.model.SubtitleItem>()
                val seenUrls = mutableSetOf<String>()

                for (sub in subtitles) {
                    val cleanUrl = sub.url.trim()
                    if (cleanUrl.isEmpty()) continue
                    if (seenUrls.add(cleanUrl.lowercase())) {
                        uniqueSubs.add(sub.copy(url = cleanUrl))
                    }
                }

                val subArray = org.json.JSONArray()
                val usedFileNames = mutableSetOf<String>()
                val jobs = mutableListOf<kotlinx.coroutines.Job>()

                for (sub in uniqueSubs) {
                    val job = launch {
                        try {
                            val ext = if (sub.url.contains(".vtt", ignoreCase = true) || sub.format.equals("vtt", ignoreCase = true)) "vtt" else "srt"
                            val displayLang = mapLanguageCodeToName(sub.language.trim().ifBlank { "Unknown" })
                            val safeLang = displayLang.replace(Regex("[/\\\\:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().ifBlank { "Track" }

                            var finalLangLabel = displayLang
                            var fileName = "$safeLang.$ext"
                            synchronized(usedFileNames) {
                                var suffix = 2
                                while (!usedFileNames.add(fileName.lowercase())) {
                                    finalLangLabel = "$displayLang ($suffix)"
                                    fileName = "$safeLang ($suffix).$ext"
                                    suffix++
                                }
                            }

                            val subFile = java.io.File(epDir, fileName)

                            if (!subFile.exists() || subFile.length() == 0L) {
                                val referer = com.example.data.network.StreamReliabilityHelper.subtitleRefererForUrl(sub.url)
                                val req = okhttp3.Request.Builder()
                                    .url(sub.url)
                                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                                    .header("Referer", referer)
                                    .build()
                                client.newCall(req).execute().use { resp ->
                                    if (resp.isSuccessful) {
                                        val bytes = resp.body?.bytes()
                                        if (bytes != null && bytes.isNotEmpty()) {
                                            subFile.writeBytes(bytes)
                                        }
                                    }
                                }
                            }

                            if (subFile.exists() && subFile.length() > 0) {
                                synchronized(subArray) {
                                    val item = org.json.JSONObject()
                                    item.put("language", finalLangLabel)
                                    item.put("fileName", fileName)
                                    subArray.put(item)
                                }
                            }
                        } catch (_: Throwable) {}
                    }
                    jobs.add(job)
                }

                jobs.forEach { it.join() }

                if (subArray.length() > 0) {
                    try {
                        val jsonFile = java.io.File(epDir, "subtitles.json")
                        jsonFile.writeText(subArray.toString())
                    } catch (_: Exception) {}
                }
            }
        }

        val request = android.app.DownloadManager.Request(android.net.Uri.parse(url))
        val fileName = "$safeTitle.mp4"
        val resolvedHeaders = com.example.data.network.StreamReliabilityHelper.buildStreamRequestHeaders(
            streamUrl = url,
            rawCookie = "",
            isAniFam = com.example.data.network.StreamReliabilityHelper.isAniFamStreamUrl(url),
            isCastle = url.contains("fcxmb", ignoreCase = true) || url.contains("hwnou", ignoreCase = true),
            fallbackAttempt = 0
        )
        request.addRequestHeader("User-Agent", resolvedHeaders.userAgent)
        resolvedHeaders.requestHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) request.addRequestHeader(k, v)
        }
        request.setAllowedOverMetered(true)
        request.setAllowedOverRoaming(true)
        request.setTitle(title)
        request.setDescription("Downloading...")
        request.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        val useSdCard = com.example.data.preferences.PreferencesManager(context).downloadStorageMode == "sdcard"
        val sdExtDirs = context.getExternalFilesDirs(android.os.Environment.DIRECTORY_MOVIES)
        val sdRoot = if (useSdCard && sdExtDirs != null && sdExtDirs.size > 1) {
            (1 until sdExtDirs.size).mapNotNull { sdExtDirs[it] }.firstOrNull {
                android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED
            }
        } else null
        if (sdRoot != null) {
            val destFile = java.io.File(java.io.File(sdRoot, "DMXplay/$safeShowPrefix/$safeTitle"), fileName)
            destFile.parentFile?.mkdirs()
            request.setDestinationUri(android.net.Uri.fromFile(destFile))
        } else if (canWritePublic) {
            request.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_MOVIES, "DMXplay/$safeShowPrefix/$safeTitle/$fileName")
        } else {
            val appDest = java.io.File(epDir, fileName)
            appDest.parentFile?.mkdirs()
            request.setDestinationUri(android.net.Uri.fromFile(appDest))
        }
        val enqueuedId = manager.enqueue(request)
        if (showToast) {
            postToast("Download started...")
        }
        return enqueuedId
    } catch (e: Exception) {
        if (showToast) {
            postToast("Failed to start download: ${e.message}")
        }
        return -1L
    }
}


data class VideoPlayerOption(
    val name: String,
    val packageName: String,
    val activityName: String?,
    val icon: android.graphics.drawable.Drawable?
)

fun getInstalledVideoPlayers(context: android.content.Context): List<VideoPlayerOption> {
    val pm = context.packageManager
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
        setDataAndType(android.net.Uri.parse("content://dummy/video.mp4"), "video/*")
    }
    val resolveInfos = try {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, android.content.pm.PackageManager.ResolveInfoFlags.of(android.content.pm.PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            pm.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }
    } catch (e: Exception) {
        emptyList()
    }
    
    return resolveInfos
        .filter { it.activityInfo != null && it.activityInfo.packageName != context.packageName }
        .distinctBy { it.activityInfo.packageName }
        .map {
            VideoPlayerOption(
                name = it.loadLabel(pm)?.toString() ?: it.activityInfo.packageName,
                packageName = it.activityInfo.packageName,
                activityName = it.activityInfo.name,
                icon = try { it.loadIcon(pm) } catch (e: Exception) { null }
            )
        }
}

fun openInExternalPlayer(context: android.content.Context, file: java.io.File, option: VideoPlayerOption?) {
    try {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            file
        )
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (option != null && option.activityName != null) {
                setClassName(option.packageName, option.activityName)
            }
        }
        if (option != null) {
            context.startActivity(intent)
        } else {
            val chooser = android.content.Intent.createChooser(intent, "Play with...")
            context.startActivity(chooser)
        }
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Unable to play: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
    }
}

fun shareVideoFile(context: android.content.Context, file: java.io.File) {
    try {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            file
        )
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = android.content.Intent.createChooser(shareIntent, "Share Video")
        chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Could not share video: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
    }
}

fun saveVideoToCameraRoll(context: android.content.Context, file: java.io.File) {
    if (!file.exists()) {
        android.widget.Toast.makeText(context, "File does not exist", android.widget.Toast.LENGTH_SHORT).show()
        return
    }

    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        try {
            val displayName = file.name
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val contentResolver = context.contentResolver
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Camera")
                    put(android.provider.MediaStore.Video.Media.IS_PENDING, 1)
                }

                val collection = android.provider.MediaStore.Video.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val itemUri = contentResolver.insert(collection, values) ?: throw Exception("Could not create MediaStore entry in DCIM/Camera")

                contentResolver.openOutputStream(itemUri)?.use { outStream ->
                    file.inputStream().use { inStream ->
                        inStream.copyTo(outStream)
                    }
                }

                values.clear()
                values.put(android.provider.MediaStore.Video.Media.IS_PENDING, 0)
                contentResolver.update(itemUri, values, null, null)
            } else {
                val dcimDir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DCIM), "Camera")
                if (!dcimDir.exists()) dcimDir.mkdirs()
                val targetFile = java.io.File(dcimDir, displayName)
                file.copyTo(targetFile, overwrite = true)
                android.media.MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
            }

            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                android.widget.Toast.makeText(context, "Saved!", android.widget.Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                android.widget.Toast.makeText(context, "Failed to save: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
fun DownloadItemOptionsMenu(
    file: java.io.File,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    onDelete: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Options",
                tint = TextSecondary,
                modifier = Modifier.size(iconSize)
            )
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(12.dp),
            containerColor = Color(0xFF222226),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp
        ) {
            DropdownMenuItem(
                text = { Text("Save", color = Color.White, fontSize = 14.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Save",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    saveVideoToCameraRoll(context, file)
                }
            )

            DropdownMenuItem(
                text = { Text("Share", color = Color.White, fontSize = 14.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    shareVideoFile(context, file)
                }
            )

            DropdownMenuItem(
                text = { Text("Delete", color = Color(0xFFEF4444), fontSize = 14.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    onDelete()
                }
            )
        }
    }
}

fun toggleDownloadPauseResume(
    context: android.content.Context,
    viewModel: MovieViewModel,
    active: com.example.ui.viewmodel.ActiveDownload,
    isPaused: Boolean
) {
    if (viewModel.isInAppDownload(active.id)) {
        if (isPaused) {
            viewModel.resumeInAppDownload(active.id)
            android.widget.Toast.makeText(context, "Resuming download...", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            viewModel.pauseInAppDownload(active.id)
            android.widget.Toast.makeText(context, "Download paused", android.widget.Toast.LENGTH_SHORT).show()
        }
        return
    }

    val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager ?: return
    var succeeded = false

    if (isPaused) {
        // --- RESUME ---
        // 1. Try AOSP hidden method: resumeDownload(long... ids)
        try {
            val method = manager.javaClass.getMethod("resumeDownload", LongArray::class.java)
            method.invoke(manager, longArrayOf(active.id))
            succeeded = true
        } catch (_: Throwable) {
            // 2. Try single-primitive method: resumeDownload(long id)
            try {
                val method = manager.javaClass.getMethod("resumeDownload", Long::class.javaPrimitiveType)
                method.invoke(manager, active.id)
                succeeded = true
            } catch (_: Throwable) {}
        }

        // 3. Try direct ContentResolver update (Downloads.Impl CONTROL_RUN = 0)
        if (!succeeded) {
            try {
                val baseUri = android.net.Uri.parse("content://downloads/my_downloads")
                val values = android.content.ContentValues().apply {
                    put("control", 0) // CONTROL_RUN
                    put("status", 190) // STATUS_PENDING
                }
                val updated = context.contentResolver.update(
                    baseUri,
                    values,
                    "_id = ?",
                    arrayOf(active.id.toString())
                )
                if (updated > 0) succeeded = true
            } catch (_: Throwable) {}
        }

        // 4. Try restartDownload(long... ids)
        if (!succeeded) {
            try {
                val method = manager.javaClass.getMethod("restartDownload", LongArray::class.java)
                method.invoke(manager, longArrayOf(active.id))
                succeeded = true
            } catch (_: Throwable) {}
        }

        // 5. Fallback for Android 10+ / vendor-locked ROMs: Cleanly remove old paused task & re-enqueue
        if (!succeeded && active.url.isNotBlank()) {
            try {
                viewModel.markDownloadReplaced(active.id)
                manager.remove(active.id)
                val newId = downloadVideo(context, active.url, active.title, active.posterUrl, showToast = false)
                if (newId > 0L) {
                    val resumedItem = active.copy(
                        id = newId,
                        status = android.app.DownloadManager.STATUS_RUNNING,
                        reason = 0
                    )
                    viewModel.activeDownloads = (listOf(resumedItem) + viewModel.activeDownloads).distinctBy { it.id }
                    succeeded = true
                }
            } catch (_: Throwable) {}
        }

        if (succeeded) {
            android.widget.Toast.makeText(context, "Resuming download...", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            android.widget.Toast.makeText(context, "Could not resume download on this device", android.widget.Toast.LENGTH_SHORT).show()
        }
    } else {
        // --- PAUSE ---
        // 1. Try AOSP hidden method: pauseDownload(long... ids)
        try {
            val method = manager.javaClass.getMethod("pauseDownload", LongArray::class.java)
            method.invoke(manager, longArrayOf(active.id))
            succeeded = true
        } catch (_: Throwable) {
            // 2. Try single-primitive method: pauseDownload(long id)
            try {
                val method = manager.javaClass.getMethod("pauseDownload", Long::class.javaPrimitiveType)
                method.invoke(manager, active.id)
                succeeded = true
            } catch (_: Throwable) {}
        }

        // 3. Try direct ContentResolver update (Downloads.Impl CONTROL_PAUSED = 1)
        if (!succeeded) {
            try {
                val baseUri = android.net.Uri.parse("content://downloads/my_downloads")
                val values = android.content.ContentValues().apply {
                    put("control", 1) // CONTROL_PAUSED
                    put("status", 193) // STATUS_PAUSED_BY_APP
                }
                val updated = context.contentResolver.update(
                    baseUri,
                    values,
                    "_id = ?",
                    arrayOf(active.id.toString())
                )
                if (updated > 0) succeeded = true
            } catch (_: Throwable) {}
        }

        if (succeeded) {
            android.widget.Toast.makeText(context, "Download paused", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            android.widget.Toast.makeText(context, "Pause is not supported on this device", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadScreen(
    viewModel: MovieViewModel,
    onBack: (() -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var hasPermission by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R ||
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }

    val downloadedFiles = viewModel.downloadedFiles
    val activeDownloads = remember(viewModel.inAppDownloads, viewModel.activeDownloads) {
        (viewModel.inAppDownloads + viewModel.activeDownloads).distinctBy { it.id }
    }
    val audioTasks by com.example.downloads.AutoResumeDownloadManager.audioTasks.collectAsState()
    val offlineMusic by com.example.downloads.AutoResumeDownloadManager.offlineMusic.collectAsState()
    val linkDownloads by com.example.downloads.SmartDownloadManager.downloads.collectAsState()
    val autoResumeNotice by com.example.downloads.AutoResumeDownloadManager.statusBanner.collectAsState()
    val isScanLoaded = viewModel.isDownloadScanLoaded
    val historyEntities by viewModel.historyList.collectAsState()
    val favoriteEntities by viewModel.favoritesList.collectAsState()
    var expandedShows by remember { mutableStateOf(setOf<String>()) }
    var playerPickerFile by remember { mutableStateOf<java.io.File?>(null) }
    val activeFirstSeenMs = remember { mutableMapOf<Long, Long>() }

    LaunchedEffect(Unit) {
        com.example.downloads.SmartDownloadManager.ensureInitialized(context)
        com.example.downloads.AutoResumeDownloadManager.refreshOfflineMusic(context)
    }

    LaunchedEffect(hasPermission) {
        if (!hasPermission) {
            val activity = context as? android.app.Activity
            if (activity != null && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
                androidx.core.app.ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE),
                    101
                )
            }
        }

        // Background polling loop on Dispatchers.IO
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
            while (isActive) {
                val currentActive = mutableListOf<ActiveDownload>()
                if (manager != null) {
                    try {
                        val query = android.app.DownloadManager.Query().setFilterByStatus(
                            android.app.DownloadManager.STATUS_RUNNING or
                                android.app.DownloadManager.STATUS_PENDING or
                                android.app.DownloadManager.STATUS_PAUSED
                        )
                        manager.query(query)?.use { cursor ->
                            val idIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_ID)
                            val titleIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE)
                            val soFarIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            val totalIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            val statusIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS)
                            val reasonIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_REASON)
                            val uriIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_URI)
                            while (cursor.moveToNext()) {
                                val id = if (idIdx >= 0) cursor.getLong(idIdx) else 0L
                                val title = if (titleIdx >= 0) cursor.getString(titleIdx) ?: "Downloading..." else "Downloading..."
                                val bytesDownloaded = if (soFarIdx >= 0) cursor.getLong(soFarIdx) else 0L
                                val bytesTotal = if (totalIdx >= 0) cursor.getLong(totalIdx) else 0L
                                val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else android.app.DownloadManager.STATUS_RUNNING
                                val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
                                val uri = if (uriIdx >= 0) cursor.getString(uriIdx) ?: "" else ""
                                val progress = if (bytesTotal > 0) ((bytesDownloaded * 100) / bytesTotal).toInt() else 0
                                currentActive.add(ActiveDownload(id, title, progress, bytesDownloaded, bytesTotal, status, reason, uri))
                            }
                        }
                    } catch (_: Exception) {}
                }

                val candidateDirs = buildList {
                    add(java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "DMXplay"))
                    add(java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES), "DMXplay"))
                    context.getExternalFilesDirs(android.os.Environment.DIRECTORY_DOWNLOADS)?.forEach { extDir ->
                        if (extDir != null) add(java.io.File(extDir, "DMXplay"))
                    }
                    context.getExternalFilesDirs(android.os.Environment.DIRECTORY_MOVIES)?.forEach { extDir ->
                        if (extDir != null) add(java.io.File(extDir, "DMXplay"))
                    }
                    add(java.io.File(context.filesDir, "DMXplay"))
                    add(java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES), "Genga World"))
                }.distinctBy { it.absolutePath }
                val supportedVideoExts = setOf("mp4", "mkv", "webm", "ts")
                val scanned = candidateDirs
                    .filter { it.exists() && it.isDirectory }
                    .flatMap { dir ->
                        dir.walkTopDown()
                            .maxDepth(4)
                            .filter { it.isFile && it.extension.lowercase() in supportedVideoExts }
                            .toList()
                    }
                    .distinctBy { it.absolutePath }
                    .sortedByDescending { it.lastModified() }

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    val scannedNames = scanned.map { it.nameWithoutExtension }.toSet()
                    val filteredCurrent = currentActive.filter { !viewModel.isDownloadCancelled(it.id) }
                    val pendingManual = viewModel.activeDownloads.filter { existing ->
                        existing.id > 0L &&
                            !viewModel.isDownloadCancelled(existing.id) &&
                            filteredCurrent.none { it.id == existing.id } &&
                            !scannedNames.contains(existing.title.replace(Regex("[^a-zA-Z0-9.-]"), "_"))
                    }
                    val combined = (viewModel.inAppDownloads + filteredCurrent + pendingManual).distinctBy { it.id }
                    viewModel.activeDownloads = combined
                    if (viewModel.downloadedFiles.size != scanned.size ||
                        viewModel.downloadedFiles.map { it.absolutePath } != scanned.map { it.absolutePath }
                    ) {
                        viewModel.downloadedFiles = scanned
                    }
                    viewModel.isDownloadScanLoaded = true
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    // Build ONE unified flat list sorted newest first with deduplication across link-downloader outputs
    val unifiedItems = remember(activeDownloads, audioTasks, linkDownloads, downloadedFiles, offlineMusic) {
        val now = System.currentTimeMillis()
        val entries = mutableListOf<UnifiedDownloadEntry>()

        // Track canonical paths of SmartDownloadManager items so completed files are never duplicated
        val smartPaths = linkDownloads.mapNotNull { item ->
            item.outputPath.takeIf { it.isNotBlank() }?.let { path ->
                runCatching { java.io.File(path).canonicalPath }.getOrDefault(path)
            }
        }.toSet()

        // 1. Link downloader items (queued, resolving, downloading, retrying, waiting, failed, completed)
        linkDownloads.forEach { dl ->
            entries.add(UnifiedDownloadEntry.LinkItem(dl))
        }

        // 2. Active / paused / failed offline video transfers
        activeDownloads.forEach { active ->
            val seenAt = activeFirstSeenMs.getOrPut(active.id) { now }
            entries.add(UnifiedDownloadEntry.ActiveVideo(active, seenAt))
        }

        // 3. Active / paused / failed offline music queue tasks
        audioTasks
            .filter { it.status != com.example.data.local.DownloadTaskStatus.COMPLETED }
            .forEach { task ->
                entries.add(UnifiedDownloadEntry.AudioQueue(task))
            }

        // 4. Completed offline music tracks (deduplicated against link-downloader files)
        offlineMusic.forEach { track ->
            val rawPath = track.streamUrl?.removePrefix("file://").orEmpty()
            val canonical = rawPath.takeIf { it.isNotBlank() }?.let {
                runCatching { java.io.File(it).canonicalPath }.getOrDefault(it)
            }
            if (canonical == null || canonical !in smartPaths) {
                val ts = rawPath.takeIf { it.isNotBlank() }?.let {
                    runCatching { java.io.File(it).lastModified() }.getOrDefault(0L)
                } ?: 0L
                entries.add(UnifiedDownloadEntry.SavedMusic(track, rawPath, ts))
            }
        }

        // 5. Completed local movie/series video files (deduplicated against link-downloader files)
        val nonDuplicateVideos = downloadedFiles.filter { file ->
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            canonical !in smartPaths
        }
        val groupedVideos = nonDuplicateVideos.groupBy { file ->
            val name = file.nameWithoutExtension
            val match = Regex("(.*?)(_S\\d+E\\d+.*|$)").find(name)
            match?.groupValues?.get(1)?.replace("_", " ")?.trim() ?: name
        }
        groupedVideos.forEach { (showName, files) ->
            val newestTs = files.maxOfOrNull { it.lastModified() } ?: 0L
            entries.add(UnifiedDownloadEntry.SavedVideoGroup(showName, files.sortedByDescending { it.lastModified() }, newestTs))
        }

        entries.sortedByDescending { it.sortTimestampMs }
    }

    val anyFilmDir = remember {
        val base = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
        val primary = java.io.File(base, "DMXplay")
        if (primary.exists()) primary else java.io.File(base, "Genga World")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
        ) {
            // Single clean page header strictly named "Download"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("download_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Download",
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("download_page_title")
                    )
                    Text(
                        text = if (unifiedItems.isEmpty()) "All offline & link downloads" else "${unifiedItems.size} items · newest first",
                        color = CyanAccent,
                        fontSize = 12.sp
                    )
                }
                TextButton(
                    onClick = {
                        com.example.downloads.AutoResumeDownloadManager.resumePendingDownloads(context, "Manual resume")
                        com.example.downloads.SmartDownloadManager.resumePendingYouTubeDownloads(context)
                    },
                    modifier = Modifier.testTag("downloads_resume_all_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Resume All", tint = CyanAccent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Resume", color = CyanAccent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }

            if (!autoResumeNotice.isNullOrBlank()) {
                Surface(
                    color = ElectricBlue.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanAccent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = autoResumeNotice ?: "",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { com.example.downloads.AutoResumeDownloadManager.clearStatusBanner() }
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (!isScanLoaded && unifiedItems.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CinematicRed, modifier = Modifier.size(36.dp))
                }
            } else if (unifiedItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download",
                        tint = CyanAccent.copy(alpha = 0.7f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (hasPermission) "No Downloads Yet" else "Storage Permission Required",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Movies, episodes, music, and items from the Link Downloader tab all appear here together.",
                        color = TextSecondary,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("unified_download_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(unifiedItems, key = { it.uniqueKey }) { entry ->
                        when (entry) {
                            is UnifiedDownloadEntry.LinkItem -> {
                                val dl = entry.item
                                UnifiedLinkDownloadCard(
                                    item = dl,
                                    onRetry = { com.example.downloads.SmartDownloadManager.retryDownload(context, dl.id) },
                                    onDelete = {
                                        com.example.downloads.SmartDownloadManager.removeDownload(context, dl.id, deleteFile = true)
                                        viewModel.scanDownloadedFiles()
                                        com.example.downloads.AutoResumeDownloadManager.refreshOfflineMusic(context)
                                    },
                                    onOpen = {
                                        val file = java.io.File(dl.outputPath)
                                        if (!file.exists()) {
                                            android.widget.Toast.makeText(context, "File not found on disk", android.widget.Toast.LENGTH_SHORT).show()
                                        } else if (dl.format.isAudio) {
                                            val tr = com.example.data.model.MusicTrack(
                                                id = dl.videoId,
                                                source = com.example.data.model.MusicSource.YTMUSIC,
                                                title = dl.title,
                                                artist = dl.subtitle,
                                                artworkUrl = dl.thumbnailUrl,
                                                streamUrl = "file://${file.absolutePath}"
                                            )
                                            com.example.music.MusicPlayerController.playTrack(context, tr, listOf(tr), "Download")
                                        } else {
                                            com.example.ads.AdMobManager.showInterstitialIfReady(
                                                context = context,
                                                isPremium = com.example.data.preferences.PreferencesManager(context).isPremiumUnlocked(),
                                                reason = "open_downloaded_video"
                                            ) {
                                                viewModel.playingDownloadedFile = file
                                            }
                                        }
                                    },
                                    onShare = {
                                        shareLocalMediaFile(
                                            context = context,
                                            file = java.io.File(dl.outputPath),
                                            mimeType = if (dl.format.isAudio) "audio/*" else "video/*",
                                            title = dl.title
                                        )
                                    }
                                )
                            }
                            is UnifiedDownloadEntry.ActiveVideo -> {
                                val active = entry.active
                                UnifiedActiveVideoCard(
                                    active = active,
                                    onRetry = { viewModel.retryInAppDownload(context, active) },
                                    onTogglePauseResume = { isPaused ->
                                        toggleDownloadPauseResume(context, viewModel, active, isPaused)
                                    },
                                    onCancel = { viewModel.cancelAnyDownload(context, active) }
                                )
                            }
                            is UnifiedDownloadEntry.AudioQueue -> {
                                val task = entry.task
                                val isPausedByUser = task.userPaused || task.status == com.example.data.local.DownloadTaskStatus.PAUSED_USER
                                UnifiedAudioQueueCard(
                                    task = task,
                                    onTogglePause = {
                                        if (isPausedByUser) {
                                            com.example.downloads.AutoResumeDownloadManager.resumeAudioByUser(context, task.taskId)
                                        } else {
                                            com.example.downloads.AutoResumeDownloadManager.pauseAudioByUser(context, task.taskId)
                                        }
                                    },
                                    onCancel = {
                                        com.example.downloads.AutoResumeDownloadManager.deleteTask(context, task.taskId)
                                    }
                                )
                            }
                            is UnifiedDownloadEntry.SavedMusic -> {
                                UnifiedSavedMusicCard(
                                    track = entry.track,
                                    filePath = entry.filePath,
                                    onPlay = {
                                        com.example.music.MusicPlayerController.playTrack(context, entry.track, offlineMusic)
                                    },
                                    onDelete = {
                                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            runCatching { java.io.File(entry.filePath).delete() }
                                            com.example.downloads.AutoResumeDownloadManager.refreshOfflineMusic(context)
                                        }
                                    }
                                )
                            }
                            is UnifiedDownloadEntry.SavedVideoGroup -> {
                                val showName = entry.showName
                                val safeShowPrefix = showName.replace(Regex("[^a-zA-Z0-9.-]"), "_")
                                val isExpanded = expandedShows.contains(showName)
                                UnifiedSavedVideoCard(
                                    showName = showName,
                                    filesForShow = entry.files,
                                    isExpanded = isExpanded,
                                    historyEntities = historyEntities,
                                    favoriteEntities = favoriteEntities,
                                    onToggleExpand = {
                                        expandedShows = if (isExpanded) expandedShows - showName else expandedShows + showName
                                    },
                                    onPlayFile = { file -> playerPickerFile = file },
                                    onDeleteFile = { file, cleanPosters ->
                                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            if (cleanPosters) {
                                                val epPoster = java.io.File(anyFilmDir, "${file.nameWithoutExtension}.jpg")
                                                if (epPoster.exists()) epPoster.delete()
                                                val showPoster = java.io.File(anyFilmDir, "$safeShowPrefix.jpg")
                                                if (showPoster.exists()) showPoster.delete()
                                                anyFilmDir.listFiles()?.filter {
                                                    it.extension.equals("jpg", ignoreCase = true) && it.nameWithoutExtension.startsWith(safeShowPrefix)
                                                }?.forEach { it.delete() }
                                                PosterDownloadTracker.markFailed(safeShowPrefix)
                                            }
                                            file.delete()
                                            viewModel.scanDownloadedFiles()
                                        }
                                    },
                                    onDeleteAll = { filesToDelete, filmDir, prefix ->
                                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            filesToDelete.forEach { it.delete() }
                                            val showPoster = java.io.File(filmDir, "$prefix.jpg")
                                            if (showPoster.exists()) showPoster.delete()
                                            filmDir.listFiles()?.filter {
                                                it.extension.equals("jpg", ignoreCase = true) && it.nameWithoutExtension.startsWith(prefix)
                                            }?.forEach { it.delete() }
                                            PosterDownloadTracker.markFailed(prefix)
                                            viewModel.scanDownloadedFiles()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        
        if (playerPickerFile != null) {
            val fileToPlay = playerPickerFile!!
            val externalPlayers = remember(context) { getInstalledVideoPlayers(context) }
            val appIcon = remember(context) {
                try { context.packageManager.getApplicationIcon(context.packageName) } catch (e: Exception) { null }
            }

            ModalBottomSheet(
                onDismissRequest = { playerPickerFile = null },
                containerColor = com.example.ui.theme.ObsidianCard,
                contentColor = TextPrimary,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 8.dp)
                            .size(width = 40.dp, height = 4.dp)
                            .background(TextSecondary.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
                    )
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp)
                ) {
                    Text(
                        text = "Play With",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val epMatch = Regex("_S(\\d+)E(\\d+)").find(fileToPlay.nameWithoutExtension)
                    val displayName = if (epMatch != null) {
                        val showPrefix = fileToPlay.nameWithoutExtension.substringBefore("_S").replace("_", " ")
                        "$showPrefix • Season ${epMatch.groupValues[1]} Episode ${epMatch.groupValues[2]}"
                    } else {
                        fileToPlay.nameWithoutExtension.replace("_", " ")
                    }
                    Text(
                        text = displayName,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, bottom = 16.dp)
                    )

                    // 1. DMXplay Internal Player
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianDark)
                            .clickable {
                                viewModel.playingDownloadedFile = fileToPlay
                                playerPickerFile = null
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (appIcon != null) {
                            AsyncImage(
                                model = appIcon,
                                contentDescription = "DMXplay",
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(CinematicRed.copy(alpha = 0.2f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = CinematicRed, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "DMXplay Player",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "IN-APP",
                                    color = CinematicRed,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .background(CinematicRed.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "Built-in cinema player with controls",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = CinematicRed)
                    }

                    if (externalPlayers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Other Installed Players",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        externalPlayers.forEach { player ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianDark)
                                    .clickable {
                                        playerPickerFile = null
                                        openInExternalPlayer(context, fileToPlay, player)
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (player.icon != null) {
                                    AsyncImage(
                                        model = player.icon,
                                        contentDescription = player.name,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(com.example.ui.theme.ObsidianCard, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = TextSecondary)
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = player.name,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "External player",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    // System Chooser Option
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianDark)
                            .clickable {
                                playerPickerFile = null
                                openInExternalPlayer(context, fileToPlay, null)
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(com.example.ui.theme.ObsidianCard, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.MoreHoriz, contentDescription = "More", tint = TextPrimary)
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "System Dialog / More Apps...",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Choose from standard Android popup",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        
    }
}
