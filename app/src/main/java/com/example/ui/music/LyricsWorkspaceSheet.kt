package com.example.ui.music

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.data.model.MusicLyrics
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.music.LyricsStorageAndParser
import com.example.music.MusicPlayerController
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.Locale

private val LyricsCoralActive = Color(0xFFFF5E5B)
private val LyricsCyanAccent = Color(0xFF22D3EE)

private enum class LyricsSheetMode {
    VIEW,
    GOOGLE_BROWSER,
    IMPORT_EDITOR
}

/**
 * Full-featured Lyrics workspace inside the Music Player bottom sheet:
 * - Full-volume Mic Lyrics (overrides transient OS/WebView audio-focus pauses)
 * - In-app Google Lyrics search browser with one-tap extraction & external handoff
 * - Quick Paste / Preview editor with live format detection (LRC, SRT, VTT, TXT)
 * - Zero-permission SAF file upload saved persistently per track
 * - Live sync offset adjuster (-10s to +10s) for synced lyrics
 */
@Composable
fun LyricsWorkspaceSheetContent(
    track: MusicTrack,
    positionMs: Long,
    titleTint: Color,
    subtitleTint: Color,
    lyrics: MusicLyrics?,
    isLyricsLoading: Boolean
) {
    val context = LocalContext.current
    val syncOffsetMs by MusicPlayerController.syncOffsetMs.collectAsState()
    val hasCustomLyrics by MusicPlayerController.hasCustomLyrics.collectAsState()

    var mode by remember(track.id) { mutableStateOf(LyricsSheetMode.VIEW) }
    var isListeningMic by remember(track.id) { mutableStateOf(false) }
    var statusMessage by remember(track.id) { mutableStateOf<String?>(null) }
    val transcribedLines = remember(track.id) { mutableStateListOf<String>() }
    var speechRecognizer by remember(track.id) { mutableStateOf<SpeechRecognizer?>(null) }

    var draftText by remember(track.id) { mutableStateOf("") }
    var draftSourceLabel by remember(track.id) { mutableStateOf("Pasted Lyrics") }
    var draftFileName by remember(track.id) { mutableStateOf("") }
    var draftOffsetMs by remember(track.id) { mutableStateOf(syncOffsetMs) }
    var showOffsetControls by remember(track.id) { mutableStateOf(false) }
    var showImportChooser by remember(track.id) { mutableStateOf(false) }

    LaunchedEffect(syncOffsetMs) {
        if (mode != LyricsSheetMode.IMPORT_EDITOR) draftOffsetMs = syncOffsetMs
    }

    fun stopMicTranscription() {
        isListeningMic = false
        MusicPlayerController.setMicListeningActive(false)
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    fun startMicTranscription() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            statusMessage = "Speech-to-Text isn't available on this device."
            isListeningMic = false
            return
        }
        statusMessage = "Starting live mic (music stays at full volume)..."
        isListeningMic = true
        // Arm full-volume coexistence BEFORE SpeechRecognizer requests audio focus
        MusicPlayerController.setMicListeningActive(true)
        try {
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    statusMessage = "Listening alongside full-volume music..."
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (isListeningMic && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                        try {
                            MusicPlayerController.setMicListeningActive(true)
                            recognizer.startListening(intent)
                        } catch (_: Exception) {
                            stopMicTranscription()
                        }
                    } else {
                        statusMessage = "Mic paused (code $error). Tap Mic Lyrics to retry."
                        stopMicTranscription()
                    }
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    if (!spoken.isNullOrBlank()) {
                        transcribedLines.add(spoken)
                        MusicPlayerController.setLiveTranscribedLyrics(transcribedLines.toList())
                    }
                    if (isListeningMic) {
                        try {
                            MusicPlayerController.setMicListeningActive(true)
                            recognizer.startListening(intent)
                        } catch (_: Exception) {
                            stopMicTranscription()
                        }
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    if (!partial.isNullOrBlank()) statusMessage = partial
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            speechRecognizer = recognizer
            recognizer.startListening(intent)
        } catch (e: Exception) {
            statusMessage = "Could not start Speech-to-Text: ${e.message}"
            stopMicTranscription()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startMicTranscription()
        else statusMessage = "Microphone permission is required for live transcription."
    }

    // Zero-permission Storage Access Framework picker (.lrc, .srt, .vtt, .txt)
    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val loaded = LyricsStorageAndParser.readLyricsFromUri(context, uri)
        if (loaded == null) {
            statusMessage = "Could not read that file. Choose a UTF-8 .lrc, .srt, .vtt, or .txt file."
            return@rememberLauncherForActivityResult
        }
        val (fileName, content) = loaded
        val parsed = LyricsStorageAndParser.parseAny(content, fileName)
        draftFileName = fileName
        draftText = content
        draftSourceLabel = "File (${fileName.substringAfterLast('.', "txt").uppercase()})"
        draftOffsetMs = if (parsed.embeddedOffsetMs != 0L) parsed.embeddedOffsetMs else syncOffsetMs
        statusMessage = "Loaded $fileName (${parsed.lineCount} lines, ${parsed.format.label}). Tap Save."
        mode = LyricsSheetMode.IMPORT_EDITOR
    }

    DisposableEffect(track.id) {
        onDispose { stopMicTranscription() }
    }

    BackHandler(enabled = mode != LyricsSheetMode.VIEW) {
        mode = LyricsSheetMode.VIEW
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.84f)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        when (mode) {
            LyricsSheetMode.GOOGLE_BROWSER -> {
                GoogleLyricsBrowserView(
                    track = track,
                    titleTint = titleTint,
                    subtitleTint = subtitleTint,
                    onBack = { mode = LyricsSheetMode.VIEW },
                    onLyricsGrabbed = { grabbed ->
                        draftFileName = ""
                        draftText = grabbed
                        draftSourceLabel = "Google Lyrics"
                        draftOffsetMs = syncOffsetMs
                        statusMessage = "Imported from Google. Review and tap Save to Track."
                        mode = LyricsSheetMode.IMPORT_EDITOR
                    }
                )
            }

            LyricsSheetMode.IMPORT_EDITOR -> {
                LyricsImportEditorView(
                    track = track,
                    draftText = draftText,
                    onDraftChange = { draftText = it },
                    draftFileName = draftFileName,
                    sourceLabel = draftSourceLabel,
                    offsetMs = draftOffsetMs,
                    onOffsetChange = { draftOffsetMs = it },
                    titleTint = titleTint,
                    subtitleTint = subtitleTint,
                    onBack = { mode = LyricsSheetMode.VIEW },
                    onPickFile = { filePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                    onSave = {
                        val parsed = MusicPlayerController.saveCustomLyrics(
                            context = context,
                            track = track,
                            rawContent = draftText,
                            sourceLabel = draftSourceLabel,
                            fileName = draftFileName,
                            syncOffsetMs = draftOffsetMs
                        )
                        statusMessage = "Saved ${parsed.lineCount} lines (${parsed.format.label}) for this track."
                        mode = LyricsSheetMode.VIEW
                    }
                )
            }

            LyricsSheetMode.VIEW -> {
                LyricsMainHeaderAndActions(
                    track = track,
                    lyrics = lyrics,
                    hasCustomLyrics = hasCustomLyrics,
                    isListeningMic = isListeningMic,
                    showOffsetControls = showOffsetControls,
                    syncOffsetMs = syncOffsetMs,
                    titleTint = titleTint,
                    subtitleTint = subtitleTint,
                    onToggleMic = {
                        if (isListeningMic) {
                            stopMicTranscription()
                            statusMessage = "Mic stopped."
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) startMicTranscription()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onOpenGoogle = { mode = LyricsSheetMode.GOOGLE_BROWSER },
                    onOpenImport = { showImportChooser = true },
                    onToggleOffset = { showOffsetControls = !showOffsetControls },
                    onResetCustom = {
                        MusicPlayerController.resetCustomLyrics(context, track)
                        statusMessage = "Reset to automatic LRCLIB lyrics."
                    }
                )

                if (showOffsetControls) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LyricsOffsetBar(
                        offsetMs = syncOffsetMs,
                        onOffsetChange = { MusicPlayerController.updateSyncOffset(context, track, it) }
                    )
                }

                if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusMessage!!,
                        color = LyricsCyanAccent.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                LyricsBodyContent(
                    lyrics = lyrics,
                    isLyricsLoading = isLyricsLoading,
                    effectivePositionMs = (positionMs - syncOffsetMs).coerceAtLeast(0L),
                    syncOffsetMs = syncOffsetMs,
                    subtitleTint = subtitleTint,
                    onSeekLine = { lineTimeMs -> MusicPlayerController.seekTo((lineTimeMs + syncOffsetMs).coerceAtLeast(0L)) }
                )
            }
        }
    }

    if (showImportChooser) {
        AlertDialog(
            onDismissRequest = { showImportChooser = false },
            containerColor = Color(0xFF101824),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFCBD5E1),
            title = { Text("Import Lyrics", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Add synced or plain lyrics saved permanently for \"${track.title}\".",
                        fontSize = 13.5.sp
                    )
                    Button(
                        onClick = {
                            showImportChooser = false
                            filePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("upload_lyrics_file_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = LyricsCyanAccent, contentColor = Color(0xFF041016))
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Upload File (.lrc, .srt, .vtt, .txt)", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            showImportChooser = false
                            draftFileName = ""
                            draftSourceLabel = "Pasted Lyrics"
                            draftText = lyrics?.plainText.orEmpty()
                            draftOffsetMs = syncOffsetMs
                            mode = LyricsSheetMode.IMPORT_EDITOR
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("paste_lyrics_button"),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Paste or Edit Lyrics", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showImportChooser = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = Color(0xFF94A3B8))
                }
            }
        )
    }
}

@Composable
private fun LyricsMainHeaderAndActions(
    track: MusicTrack,
    lyrics: MusicLyrics?,
    hasCustomLyrics: Boolean,
    isListeningMic: Boolean,
    showOffsetControls: Boolean,
    syncOffsetMs: Long,
    titleTint: Color,
    subtitleTint: Color,
    onToggleMic: () -> Unit,
    onOpenGoogle: () -> Unit,
    onOpenImport: () -> Unit,
    onToggleOffset: () -> Unit,
    onResetCustom: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Lyrics", color = titleTint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                val meta = buildString {
                    append(lyrics?.sourceLabel ?: "Auto LRCLIB")
                    if (syncOffsetMs != 0L) {
                        append(" • ")
                        append(formatOffsetLabel(syncOffsetMs))
                    }
                }
                Text(meta, color = subtitleTint.copy(alpha = 0.78f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (track.source != MusicSource.RADIO) {
                LyricsActionPill(
                    label = if (isListeningMic) "Stop Mic" else "Mic Lyrics",
                    icon = if (isListeningMic) Icons.Filled.MicOff else Icons.Filled.Mic,
                    active = isListeningMic,
                    activeColor = LyricsCoralActive,
                    testTag = "mic_lyrics_button",
                    onClick = onToggleMic
                )
            }
            LyricsActionPill(
                label = "Google",
                icon = Icons.Filled.Search,
                active = false,
                activeColor = LyricsCyanAccent,
                testTag = "google_lyrics_button",
                onClick = onOpenGoogle
            )
            LyricsActionPill(
                label = "Import",
                icon = Icons.Filled.UploadFile,
                active = hasCustomLyrics,
                activeColor = LyricsCyanAccent,
                testTag = "import_lyrics_button",
                onClick = onOpenImport
            )
            if (lyrics?.syncedLines?.isNotEmpty() == true || syncOffsetMs != 0L) {
                LyricsActionPill(
                    label = if (syncOffsetMs == 0L) "Sync" else formatOffsetLabel(syncOffsetMs),
                    icon = Icons.Filled.Tune,
                    active = showOffsetControls || syncOffsetMs != 0L,
                    activeColor = LyricsCyanAccent,
                    testTag = "lyrics_sync_toggle",
                    onClick = onToggleOffset
                )
            }
            if (hasCustomLyrics) {
                LyricsActionPill(
                    label = "Reset",
                    icon = Icons.Filled.Restore,
                    active = false,
                    activeColor = LyricsCyanAccent,
                    testTag = "reset_lyrics_button",
                    onClick = onResetCustom
                )
            }
        }
    }
}

@Composable
private fun LyricsActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    activeColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(50),
        color = if (active) activeColor.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, if (active) activeColor else Color.White.copy(alpha = 0.26f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LyricsOffsetBar(
    offsetMs: Long,
    onOffsetChange: (Long) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Timing Offset: ${formatOffsetLabel(offsetMs)}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { onOffsetChange((offsetMs - 500L).coerceIn(-10_000L, 10_000L)) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("lyrics_offset_minus")
                    ) { Text("-0.5s", color = LyricsCyanAccent, fontSize = 12.sp) }
                    TextButton(
                        onClick = { onOffsetChange(0L) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("lyrics_offset_reset")
                    ) { Text("0s", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp) }
                    TextButton(
                        onClick = { onOffsetChange((offsetMs + 500L).coerceIn(-10_000L, 10_000L)) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("lyrics_offset_plus")
                    ) { Text("+0.5s", color = LyricsCyanAccent, fontSize = 12.sp) }
                }
            }
            Slider(
                value = offsetMs.toFloat(),
                onValueChange = { onOffsetChange((it / 100f).toLong() * 100L) },
                valueRange = -10_000f..10_000f,
                colors = SliderDefaults.colors(
                    thumbColor = LyricsCyanAccent,
                    activeTrackColor = LyricsCyanAccent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                )
            )
        }
    }
}

@Composable
private fun LyricsBodyContent(
    lyrics: MusicLyrics?,
    isLyricsLoading: Boolean,
    effectivePositionMs: Long,
    syncOffsetMs: Long,
    subtitleTint: Color,
    onSeekLine: (Long) -> Unit
) {
    val listState = rememberLazyListState()
    when {
        isLyricsLoading -> {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                Text("Searching LRCLIB & track lyrics...", color = subtitleTint, fontSize = 15.sp)
            }
        }
        lyrics == null -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "No lyrics found automatically yet.",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Tap 'Google' to find and import lyrics in one tap, 'Import' to upload .lrc/.srt/.vtt/.txt or paste lyrics, or 'Mic Lyrics' to transcribe live without pausing the music.",
                    color = subtitleTint.copy(alpha = 0.85f),
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            }
        }
        lyrics.syncedLines.isNotEmpty() -> {
            val activeIdx = lyrics.syncedLines.indexOfLast { it.timeMs <= effectivePositionMs }.coerceAtLeast(0)
            LaunchedEffect(activeIdx, syncOffsetMs) {
                if (activeIdx in lyrics.syncedLines.indices) {
                    listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                }
            }
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(lyrics.syncedLines) { idx, line ->
                    val isCurrent = idx == activeIdx
                    Text(
                        text = line.text,
                        color = if (isCurrent) Color.White else subtitleTint.copy(alpha = 0.48f),
                        fontSize = if (isCurrent) 20.sp else 16.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSeekLine(line.timeMs) }
                            .padding(vertical = 5.dp, horizontal = 4.dp)
                    )
                }
            }
        }
        else -> {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    Text(
                        text = lyrics.plainText,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 16.sp,
                        lineHeight = 25.sp
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GoogleLyricsBrowserView(
    track: MusicTrack,
    titleTint: Color,
    subtitleTint: Color,
    onBack: () -> Unit,
    onLyricsGrabbed: (String) -> Unit
) {
    val context = LocalContext.current
    val cleanArtist = track.artist.substringBefore("•").substringBefore(",").trim()
    val queryUrl = remember(track.id) {
        val q = "${track.title} $cleanArtist lyrics".trim()
        "https://www.google.com/search?q=${URLEncoder.encode(q, "UTF-8")}"
    }
    var browserRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(queryUrl) }
    var grabFeedback by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("google_lyrics_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to lyrics", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Google Lyrics Search", color = titleTint, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("Open any result and tap Grab Lyrics", color = subtitleTint.copy(alpha = 0.8f), fontSize = 11.5.sp, maxLines = 1)
            }
            IconButton(
                onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                    } catch (_: Exception) {}
                },
                modifier = Modifier.testTag("google_lyrics_open_external")
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open externally", tint = Color.White)
            }
        }

        if (!grabFeedback.isNullOrBlank()) {
            Text(grabFeedback!!, color = LyricsCyanAccent, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }

        AndroidView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.userAgentString = settings.userAgentString + " DMXplayLyrics/1.0 DMXplayAndroidApp"
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val u = request?.url?.toString() ?: return false
                            currentUrl = u
                            return !(u.startsWith("https://") || u.startsWith("http://"))
                        }
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) currentUrl = url
                        }
                    }
                    loadUrl(queryUrl)
                    browserRef = this
                }
            },
            onRelease = { view -> view.destroy() }
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    val webView = browserRef ?: return@Button
                    val js = """
                        (function() {
                          var sel = window.getSelection ? String(window.getSelection()).trim() : '';
                          if (sel.length > 30) return sel;
                          var g = document.querySelector('[data-lyricid]');
                          if (g && g.innerText.trim().length > 40) return g.innerText.trim();
                          var gLines = Array.from(document.querySelectorAll('span[jsname="YS01Ge"]')).map(function(n){return n.innerText;}).filter(Boolean);
                          if (gLines.length >= 4) return gLines.join('\n');
                          var genius = Array.from(document.querySelectorAll('[data-lyrics-container="true"]')).map(function(n){return n.innerText;}).filter(Boolean);
                          if (genius.length > 0) return genius.join('\n\n');
                          var az = document.querySelector('.ringtone ~ div');
                          if (az && az.innerText.trim().length > 60) return az.innerText.trim();
                          var mx = Array.from(document.querySelectorAll('.mxm-lyrics__content, .lyrics__content__ok, #lyrics-body-text')).map(function(n){return n.innerText;}).filter(Boolean);
                          if (mx.length > 0) return mx.join('\n\n');
                          return '';
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(js) { rawResult ->
                        val decoded = try {
                            (JSONTokener(rawResult ?: "\"\"").nextValue() as? String).orEmpty().trim()
                        } catch (_: Exception) {
                            ""
                        }
                        if (decoded.length >= 20) {
                            onLyricsGrabbed(decoded)
                        } else {
                            grabFeedback = "Open a lyrics result or select text on the page, then tap Grab Lyrics again."
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("grab_lyrics_button"),
                colors = ButtonDefaults.buttonColors(containerColor = LyricsCyanAccent, contentColor = Color(0xFF041016))
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Grab Lyrics", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LyricsImportEditorView(
    track: MusicTrack,
    draftText: String,
    onDraftChange: (String) -> Unit,
    draftFileName: String,
    sourceLabel: String,
    offsetMs: Long,
    onOffsetChange: (Long) -> Unit,
    titleTint: Color,
    subtitleTint: Color,
    onBack: () -> Unit,
    onPickFile: () -> Unit,
    onSave: () -> Unit
) {
    val previewParsed = remember(draftText, draftFileName) {
        LyricsStorageAndParser.parseAny(draftText, draftFileName)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("import_editor_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column {
                    Text(sourceLabel, color = titleTint, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${previewParsed.format.label} • ${previewParsed.lineCount} lines detected",
                        color = LyricsCyanAccent,
                        fontSize = 11.5.sp
                    )
                }
            }
            TextButton(
                onClick = onPickFile,
                modifier = Modifier.heightIn(min = 48.dp).testTag("editor_pick_file_button")
            ) {
                Text("File", color = LyricsCyanAccent, fontWeight = FontWeight.SemiBold)
            }
        }

        OutlinedTextField(
            value = draftText,
            onValueChange = onDraftChange,
            placeholder = {
                Text(
                    "Paste plain lyrics, LRC ([00:12.00] Line), SRT, or WebVTT...",
                    color = Color(0xFF94A3B8)
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 210.dp, max = 340.dp)
                .testTag("lyrics_paste_input"),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = LyricsCyanAccent,
                unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                focusedContainerColor = Color.White.copy(alpha = 0.06f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
            )
        )

        LyricsOffsetBar(offsetMs = offsetMs, onOffsetChange = onOffsetChange)

        Button(
            onClick = onSave,
            enabled = draftText.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("save_imported_lyrics_button"),
            colors = ButtonDefaults.buttonColors(containerColor = LyricsCyanAccent, contentColor = Color(0xFF041016))
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save to \"${track.title.take(22)}\"", fontWeight = FontWeight.Bold)
        }
    }
}

private fun formatOffsetLabel(offsetMs: Long): String {
    val sec = offsetMs / 1000.0
    val sign = if (offsetMs > 0) "+" else ""
    return String.format(Locale.US, "%s%.1fs", sign, sec)
}
