package com.example.ui.screens.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.firebase.*
import com.example.ui.theme.*

fun mentionAccentColor(category: MentionCategory): Color = when (category) {
    MentionCategory.USER -> CyanAccent
    MentionCategory.MOVIE -> ElectricBlue
    MentionCategory.SERIES -> RoyalBlueGlow
    MentionCategory.ANIME -> Color(0xFFA855F7)
    MentionCategory.IPTV -> Color(0xFF10B981)
    MentionCategory.MUSIC -> Color(0xFFEC4899)
    MentionCategory.RATING -> AccentAmber
}

fun mentionEmoji(category: MentionCategory): String = when (category) {
    MentionCategory.USER -> "👤"
    MentionCategory.MOVIE -> "🎬"
    MentionCategory.SERIES -> "📺"
    MentionCategory.ANIME -> "⚡"
    MentionCategory.IPTV -> "📡"
    MentionCategory.MUSIC -> "🎵"
    MentionCategory.RATING -> "⭐"
}

@Composable
fun MentionPillChip(
    category: MentionCategory,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = mentionAccentColor(category)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.20f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("mention_pill_${category.key}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(text = mentionEmoji(category), fontSize = 12.sp)
            Text(
                text = "@$label",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = category.label.uppercase(),
                color = accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun MentionSuggestionTray(
    suggestions: List<MentionSuggestion>,
    selectedCategory: MentionCategory?,
    onSelectCategory: (MentionCategory?) -> Unit,
    onPick: (MentionSuggestion) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xEE0B1426),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("mention_suggestion_tray")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text("All", fontSize = 11.sp) },
                    shape = RoundedCornerShape(999.dp)
                )
                MentionCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text("${mentionEmoji(cat)} ${cat.label}", fontSize = 11.sp) },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
            }
            if (suggestions.isEmpty()) {
                Text(
                    text = "No matches yet. Try another keyword or tab.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(suggestions) { item ->
                        val accent = mentionAccentColor(item.category)
                        Surface(
                            onClick = { onPick(item) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.22f))
                                ) {
                                    Text(mentionEmoji(item.category), fontSize = 15.sp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (item.category == MentionCategory.USER) "@${item.displayTitle}" else item.displayTitle,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.subtitle,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = item.category.label.uppercase(),
                                    color = accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CreateRoomDialog(
    onDismiss: () -> Unit,
    onCreate: (roomType: String, name: String, desc: String, emoji: String, passphrase: String?) -> Unit
) {
    var roomType by remember { mutableStateOf("GROUP") }
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("🎬") }
    var useLock by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    val emojiOptions = listOf("🎬", "🍿", "⚡", "🎵", "📺", "🔥", "💖", "🎮")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0C162A),
        title = { Text("Create Fun-Base Chat", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = roomType == "GROUP",
                        onClick = { roomType = "GROUP" },
                        label = { Text("Invite Group") },
                        shape = RoundedCornerShape(999.dp)
                    )
                    FilterChip(
                        selected = roomType == "PUBLIC",
                        onClick = { roomType = "PUBLIC" },
                        label = { Text("Public Room") },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Group / Room Name") },
                    placeholder = { Text("e.g., Anime Night Squad") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_room_name_input")
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it.take(160) },
                    label = { Text("Topic (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    emojiOptions.forEach { ic ->
                        Surface(
                            onClick = { emoji = ic },
                            shape = CircleShape,
                            color = if (emoji == ic) ElectricBlue.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, if (emoji == ic) CyanAccent else Color.Transparent),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(ic, fontSize = 18.sp)
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { useLock = !useLock }
                        .padding(vertical = 2.dp)
                ) {
                    Switch(checked = useLock, onCheckedChange = { useLock = it })
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Lock with E2EE Passphrase", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Key stays off Firestore — members enter passphrase", color = TextSecondary, fontSize = 11.sp)
                    }
                }
                if (useLock) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it.take(64) },
                        label = { Text("Room Lock Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("create_room_passphrase_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        roomType,
                        name,
                        desc,
                        emoji,
                        if (useLock && passphrase.isNotBlank()) passphrase else null
                    )
                },
                enabled = name.trim().isNotEmpty() && (!useLock || passphrase.trim().length >= 3),
                modifier = Modifier.testTag("create_room_confirm_btn")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun UserDirectoryDialog(
    title: String,
    profiles: List<PublicUserProfile>,
    myUid: String,
    excludeUids: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onSelect: (PublicUserProfile) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(profiles, query, myUid, excludeUids) {
        val q = query.trim().lowercase()
        profiles.filter {
            it.uid != myUid && it.uid !in excludeUids &&
                (q.isEmpty() || it.displayName.lowercase().contains(q) || it.handle.lowercase().contains(q))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0C162A),
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search @handle or name...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = "No other signed-in members found yet. Invite friends to open DMXplay Chats!",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.uid }) { user ->
                            Surface(
                                onClick = { onSelect(user) },
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                                    ) {
                                        Text(
                                            text = user.displayName.take(1).uppercase(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(user.displayName, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("@${user.handle} • ${user.tierLabel}", color = CyanAccent, fontSize = 11.sp)
                                    }
                                    Icon(Icons.Filled.Send, contentDescription = "Message", tint = CyanAccent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun LinkAttachmentDialog(
    onDismiss: () -> Unit,
    onSendLink: (url: String, label: String, caption: String) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0C162A),
        title = { Text("Share Media Link", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("https:// link URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(60) },
                    label = { Text("Link title (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it.take(180) },
                    label = { Text("Message caption (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSendLink(url, label, caption) },
                enabled = url.startsWith("http://", true) || url.startsWith("https://", true)
            ) {
                Text("Send Link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun UnlockRoomBanner(
    fingerprint: String,
    onUnlock: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF1A1533),
        border = BorderStroke(1.dp, Color(0xFFA855F7).copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = Color(0xFFC084FC))
                Text("Passphrase-Locked E2EE Room", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Text(
                text = "Key ID: $fingerprint • Derived locally with PBKDF2-SHA256 (never sent to Firebase).",
                color = TextSecondary,
                fontSize = 11.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    placeholder = { Text("Enter room passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("unlock_room_passphrase_input")
                )
                Button(
                    onClick = { onUnlock(passphrase) },
                    enabled = passphrase.trim().length >= 3,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Unlock")
                }
            }
        }
    }
}

@Composable
fun LiveChatAlertBanner(
    alert: ChatAlertDoc,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xEE0D1D3B),
        border = BorderStroke(1.2.dp, CyanAccent.copy(alpha = 0.65f)),
        shadowElevation = 14.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("live_chat_alert_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(ElectricBlue, Color(0xFF9333EA))))
            ) {
                Icon(
                    imageVector = when (alert.alertType) {
                        "RATING_MENTION" -> Icons.Filled.Star
                        "GROUP_INVITE" -> Icons.Filled.GroupAdd
                        "DM" -> Icons.Filled.ChatBubble
                        else -> Icons.Filled.AlternateEmail
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(alert.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(alert.preview, color = CyanAccent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss alert", tint = TextSecondary)
            }
        }
    }
}
