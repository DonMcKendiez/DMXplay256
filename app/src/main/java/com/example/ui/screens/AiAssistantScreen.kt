package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.*
import com.example.ui.theme.*

private enum class AiHubMode(val label: String) {
    CHAT("Chat"),
    MOOD("Mood Search"),
    GUIDE("Spoiler-Free"),
    MUSIC("Music Mix")
}

@Composable
fun AiAssistantScreen(
    onSearchTitle: (String) -> Unit,
    onOpenMusicQuery: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenAiKeyPage: () -> Unit = {},
    aiViewModel: GeminiDiscoveryViewModel = viewModel()
) {
    val aiCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        aiViewModel.attachContext(aiCtx)
    }
    var mode by remember { mutableStateOf(AiHubMode.CHAT) }
    var inputText by remember { mutableStateOf("") }
    var guideTitleInput by remember { mutableStateOf("") }

    val chatMessages by aiViewModel.chatMessages.collectAsStateWithLifecycle()
    val chatState by aiViewModel.chatState.collectAsStateWithLifecycle()
    val moodState by aiViewModel.moodState.collectAsStateWithLifecycle()
    val guideState by aiViewModel.guideState.collectAsStateWithLifecycle()
    val musicState by aiViewModel.musicState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A162E), ObsidianDark, Color(0xFF050912))
                )
            )
            .statusBarsPadding()
    ) {
        // One UI-inspired header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("ai_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(ElectricBlue, CyanAccent))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = "DMXplay AI",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DMXplay AI Guide",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Powered by Gemini",
                    color = CyanAccent,
                    fontSize = 12.sp
                )
            }
            IconButton(
                onClick = onOpenAiKeyPage,
                modifier = Modifier.testTag("ai_open_key_button")
            ) {
                Icon(Icons.Filled.Key, contentDescription = "Personal Gemini API Key & Billing", tint = CyanAccent)
            }
            if (mode == AiHubMode.CHAT && chatMessages.isNotEmpty()) {
                IconButton(onClick = { aiViewModel.clearChat() }) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear chat", tint = TextSecondary)
                }
            }
        }
        AiKeySetupBanner(
            onOpenKeyPage = onOpenAiKeyPage,
            onDismiss = { com.example.ai.UnifiedAiService.dismissBanner(aiCtx) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        // Mode selector capsule chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            items(AiHubMode.entries) { item ->
                val selected = mode == item
                Surface(
                    onClick = { mode = item },
                    shape = RoundedCornerShape(24.dp),
                    color = if (selected) ElectricBlue else Color(0xFF101C33),
                    border = BorderStroke(
                        1.dp,
                        if (selected) CyanAccent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.1f)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ai_mode_${item.name.lowercase()}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.label,
                            color = if (selected) Color.White else TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Main interactive body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (mode) {
                AiHubMode.CHAT -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (chatMessages.isEmpty() && chatState is AiTextState.Idle) {
                            item {
                                AiWelcomeCard(
                                    title = "Ask for Movies, Shows & Anime",
                                    subtitle = "Try: \"Sci-fi thrillers like Interstellar\" or \"Best African cinema from 2023–2025\"",
                                    suggestions = listOf(
                                        "Top action movies with high ratings",
                                        "Short bingeable sci-fi series",
                                        "Cozy weekend family animated films"
                                    ),
                                    onPick = { aiViewModel.sendChatMessage(it) }
                                )
                            }
                        }
                        items(chatMessages) { msg ->
                            ChatBubble(msg)
                        }
                        when (val s = chatState) {
                            is AiTextState.Loading -> item { AiLoadingPill("Thinking with Gemini...") }
                            is AiTextState.Streaming -> item { ChatBubble(AiChatMessage(false, s.text)) }
                            is AiTextState.Error -> item { AiErrorBanner(s.message) }
                            else -> Unit
                        }
                    }
                }

                AiHubMode.MOOD -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (moodState is MoodSearchState.Idle) {
                            item {
                                AiWelcomeCard(
                                    title = "Natural-Language Mood Search",
                                    subtitle = "Describe how you feel and jump straight to matching titles.",
                                    suggestions = listOf(
                                        "Rainy night mystery with smart twists",
                                        "High-energy heist movie under 2 hours",
                                        "Emotional anime about friendship"
                                    ),
                                    onPick = {
                                        inputText = it
                                        aiViewModel.searchByMood(it)
                                    }
                                )
                            }
                        }
                        when (val s = moodState) {
                            is MoodSearchState.Loading -> item { AiLoadingPill("Matching titles to your mood...") }
                            is MoodSearchState.Error -> item { AiErrorBanner(s.message) }
                            is MoodSearchState.Success -> {
                                items(s.items) { rec ->
                                    Surface(
                                        onClick = { onSearchTitle(rec.title) },
                                        shape = RoundedCornerShape(22.dp),
                                        color = ObsidianCard,
                                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.25f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = rec.title,
                                                        color = TextPrimary,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 15.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (rec.year.isNotBlank()) {
                                                        Text(
                                                            text = rec.year,
                                                            color = CyanAccent,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = rec.reason,
                                                    color = TextSecondary,
                                                    fontSize = 13.sp,
                                                    lineHeight = 18.sp
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "${rec.type} • Tap to search DMXplay",
                                                    color = ElectricBlue,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            Icon(
                                                Icons.Filled.Search,
                                                contentDescription = "Search title",
                                                tint = CyanAccent
                                            )
                                        }
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                }

                AiHubMode.GUIDE -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = ObsidianCard,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Spoiler-Free Plot Guide",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        text = "Enter any movie or series title to get a clean, spoiler-free overview, pacing notes, and similar picks.",
                                        color = TextSecondary,
                                        fontSize = 13.sp
                                    )
                                    OutlinedTextField(
                                        value = guideTitleInput,
                                        onValueChange = { guideTitleInput = it },
                                        placeholder = { Text("e.g., Dune: Part Two") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("ai_guide_input")
                                    )
                                    Button(
                                        onClick = {
                                            aiViewModel.generateSpoilerFreeGuide(guideTitleInput, isTvShow = false, year = null, synopsis = null)
                                        },
                                        enabled = guideTitleInput.isNotBlank() && guideState !is AiTextState.Loading,
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Generate Guide", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        when (val s = guideState) {
                            is AiTextState.Loading -> item { AiLoadingPill("Preparing spoiler-free guide...") }
                            is AiTextState.Streaming -> item { GuideOutputCard(s.text) }
                            is AiTextState.Success -> item { GuideOutputCard(s.text) }
                            is AiTextState.Error -> item { AiErrorBanner(s.message) }
                            else -> Unit
                        }
                    }
                }

                AiHubMode.MUSIC -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (musicState is MusicSuggestState.Idle) {
                            item {
                                AiWelcomeCard(
                                    title = "AI Music Playlist Builder",
                                    subtitle = "Describe a mood, workout, or genre for instant track picks.",
                                    suggestions = listOf(
                                        "Late night Afrobeats chill drive",
                                        "High-tempo Kampala gym energy mix",
                                        "Calm acoustic focus playlist"
                                    ),
                                    onPick = {
                                        inputText = it
                                        aiViewModel.suggestMusicPlaylist(it)
                                    }
                                )
                            }
                        }
                        when (val s = musicState) {
                            is MusicSuggestState.Loading -> item { AiLoadingPill("Curating tracks for your vibe...") }
                            is MusicSuggestState.Error -> item { AiErrorBanner(s.message) }
                            is MusicSuggestState.Success -> {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(24.dp),
                                        color = ElectricBlue.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(
                                                text = s.playlist.playlistName,
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp
                                            )
                                            if (s.playlist.moodSummary.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(s.playlist.moodSummary, color = TextSecondary, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                                items(s.playlist.tracks) { track ->
                                    Surface(
                                        onClick = { onOpenMusicQuery("${track.title} ${track.artist}") },
                                        shape = RoundedCornerShape(20.dp),
                                        color = ObsidianCard,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(CircleShape)
                                                    .background(ElectricBlue.copy(alpha = 0.22f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = CyanAccent)
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(track.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                Text(track.artist, color = CyanAccent, fontSize = 12.sp)
                                                if (track.reason.isNotBlank()) {
                                                    Text(track.reason, color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                            Icon(Icons.Filled.PlayArrow, contentDescription = "Find track", tint = TextPrimary)
                                        }
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }

        // Bottom prompt composer for Chat / Mood / Music
        if (mode != AiHubMode.GUIDE) {
            Surface(
                color = Color(0xFF0B1426),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                when (mode) {
                                    AiHubMode.CHAT -> "Ask about any movie or series..."
                                    AiHubMode.MOOD -> "Describe your mood or vibe..."
                                    else -> "Describe a playlist vibe..."
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(26.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = ObsidianCard,
                            unfocusedContainerColor = ObsidianCard
                        ),
                        modifier = Modifier.weight(1f).testTag("ai_prompt_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            val prompt = inputText.trim()
                            if (prompt.isNotEmpty()) {
                                inputText = ""
                                when (mode) {
                                    AiHubMode.CHAT -> aiViewModel.sendChatMessage(prompt)
                                    AiHubMode.MOOD -> aiViewModel.searchByMood(prompt)
                                    AiHubMode.MUSIC -> aiViewModel.suggestMusicPlaylist(prompt)
                                    else -> Unit
                                }
                            }
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = ElectricBlue),
                        modifier = Modifier.size(48.dp).testTag("ai_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiWelcomeCard(
    title: String,
    subtitle: String,
    suggestions: List<String>,
    onPick: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            suggestions.forEach { suggestion ->
                Surface(
                    onClick = { onPick(suggestion) },
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF12213D),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(suggestion, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(msg: AiChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (msg.isUser) ElectricBlue else ObsidianCard,
            border = if (msg.isUser) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Text(
                text = msg.text,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun GuideOutputCard(text: String) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            color = TextPrimary,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            modifier = Modifier.padding(18.dp)
        )
    }
}

@Composable
private fun AiLoadingPill(label: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF10203A),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = CyanAccent, strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Text(label, color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun AiErrorBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF2B1722),
        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = Color(0xFFFCA5A5))
            Spacer(modifier = Modifier.width(10.dp))
            Text(message, color = Color(0xFFFEE2E2), fontSize = 13.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpoilerFreeGuideSheet(
    title: String,
    isTvShow: Boolean,
    year: String?,
    synopsis: String?,
    onDismiss: () -> Unit,
    aiViewModel: GeminiDiscoveryViewModel = viewModel()
) {
    val state by aiViewModel.guideState.collectAsStateWithLifecycle()

    LaunchedEffect(title) {
        aiViewModel.generateSpoilerFreeGuide(title, isTvShow, year, synopsis)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A1426),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CyanAccent)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Spoiler-Free AI Guide: $title",
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            when (val s = state) {
                is AiTextState.Loading -> AiLoadingPill("Writing spoiler-free guide...")
                is AiTextState.Streaming -> GuideOutputCard(s.text)
                is AiTextState.Success -> GuideOutputCard(s.text)
                is AiTextState.Error -> AiErrorBanner(s.message)
                else -> Unit
            }
        }
    }
}
