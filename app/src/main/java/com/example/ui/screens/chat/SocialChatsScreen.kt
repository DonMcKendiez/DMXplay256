package com.example.ui.screens.chat

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.firebase.*
import com.example.ui.theme.*
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun SocialChatsScreen(
    tierLabel: String,
    catalogSuggestions: List<MentionSuggestion>,
    initialRoomId: String? = null,
    onBack: () -> Unit,
    onOpenSupportInbox: () -> Unit,
    onMentionTap: (MentionCategory, String, String) -> Unit
) {
    val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    val user = currentUser

    if (user == null) {
        BackHandler(onBack = onBack)
        ChatsSignedOutView(onBack = onBack, onOpenSupportInbox = onOpenSupportInbox)
        return
    }

    key(user.uid) {
        val context = LocalContext.current
        val vm: SocialChatsViewModel = viewModel(
            key = "social_chats_${user.uid}",
            factory = viewModelFactory {
                initializer {
                    SocialChatsViewModel(
                        appContext = context.applicationContext,
                        uid = user.uid,
                        tierLabel = tierLabel
                    )
                }
            }
        )
        SocialChatsAuthenticatedContent(
            vm = vm,
            myUid = user.uid,
            catalogSuggestions = catalogSuggestions,
            initialRoomId = initialRoomId,
            onBack = onBack,
            onOpenSupportInbox = onOpenSupportInbox,
            onMentionTap = onMentionTap
        )
    }
}

@Composable
private fun ChatsSignedOutView(
    onBack: () -> Unit,
    onOpenSupportInbox: () -> Unit
) {
    var authError by remember { mutableStateOf<String?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1B3D), ObsidianDark)))
            .padding(20.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        ObsidianGlassCard(
            shape = RoundedCornerShape(26.dp),
            glowAccent = CyanAccent,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .align(Alignment.Center)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(ElectricBlue, Color(0xFF9333EA))))
                ) {
                    Icon(Icons.Filled.Forum, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text("DMXplay Encrypted Chats", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Join public fan lounges, create WhatsApp-style groups, send private DMs, drop @movie/@anime/@music/@rating pills, and share photos securely with end-to-end encryption.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                if (!authError.isNullOrBlank()) {
                    Text(authError!!, color = AccentAmber, fontSize = 12.sp)
                }
                GoogleSignInButton(
                    label = "Sign in with Google to Chat",
                    onAuthSuccess = { authError = null },
                    onAuthError = { authError = it }
                )
                TextButton(onClick = onOpenSupportInbox) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Support Inbox", color = CyanAccent)
                }
            }
        }
    }
}

@Composable
private fun SocialChatsAuthenticatedContent(
    vm: SocialChatsViewModel,
    myUid: String,
    catalogSuggestions: List<MentionSuggestion>,
    initialRoomId: String?,
    onBack: () -> Unit,
    onOpenSupportInbox: () -> Unit,
    onMentionTap: (MentionCategory, String, String) -> Unit
) {
    val context = LocalContext.current
    val myProfile by vm.myProfile.collectAsStateWithLifecycle()
    val allRooms by vm.allRooms.collectAsStateWithLifecycle()
    val profiles by vm.publicProfiles.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val unreadCount by vm.unreadAlertCount.collectAsStateWithLifecycle()
    val activeFilter by vm.activeFilter.collectAsStateWithLifecycle()
    val activeRoom by vm.activeRoom.collectAsStateWithLifecycle()
    val messages by vm.decryptedMessages.collectAsStateWithLifecycle()
    val needsPassphrase by vm.roomNeedsPassphrase.collectAsStateWithLifecycle()
    val replyTarget by vm.replyTarget.collectAsStateWithLifecycle()
    val statusMsg by vm.statusMessage.collectAsStateWithLifecycle()
    val isSending by vm.isSending.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showDmDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var zoomPhotoB64 by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialRoomId, allRooms) {
        if (!initialRoomId.isNullOrBlank() && activeRoom == null && allRooms.isNotEmpty()) {
            vm.openRoomById(initialRoomId)
        }
    }

    LaunchedEffect(statusMsg) {
        if (!statusMsg.isNullOrBlank()) {
            Toast.makeText(context, statusMsg, Toast.LENGTH_SHORT).show()
            vm.clearStatus()
        }
    }

    BackHandler {
        if (activeRoom != null) vm.closeActiveRoom() else onBack()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF08142B), ObsidianDark)))
    ) {
        val wide = maxWidth >= 760.dp

        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.width(340.dp).fillMaxHeight()) {
                    ChatsInboxPane(
                        myProfile = myProfile,
                        rooms = allRooms,
                        alerts = alerts,
                        unreadCount = unreadCount,
                        activeFilter = activeFilter,
                        activeRoomId = activeRoom?.id,
                        resolveRoomName = vm::resolveDisplayNameForRoom,
                        onFilterChange = vm::setFilter,
                        onOpenRoom = vm::openRoom,
                        onOpenAlert = { alert ->
                            vm.markAlertRead(alert.id)
                            if (!alert.roomId.isNullOrBlank()) vm.openRoomById(alert.roomId)
                            else if (!alert.subjectId.isNullOrBlank()) onMentionTap(MentionCategory.RATING, alert.subjectId, "Reviews")
                        },
                        onMarkAllAlertsRead = vm::markAllAlertsRead,
                        onCreateGroup = { showCreateDialog = true },
                        onNewDm = { showDmDialog = true },
                        onOpenSupport = onOpenSupportInbox,
                        onBack = onBack
                    )
                }
                VerticalDivider(color = Color.White.copy(alpha = 0.08f))
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (activeRoom == null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = CyanAccent.copy(alpha = 0.65f), modifier = Modifier.size(40.dp))
                                Text("Select a room or start a DM", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("All messages use AES-256-GCM encryption", color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    } else {
                        ChatThreadPane(
                            vm = vm,
                            room = activeRoom!!,
                            roomDisplayName = vm.resolveDisplayNameForRoom(activeRoom!!),
                            myUid = myUid,
                            messages = messages,
                            needsPassphrase = needsPassphrase,
                            replyTarget = replyTarget,
                            isSending = isSending,
                            showStickers = showStickers,
                            onToggleStickers = { showStickers = !showStickers },
                            catalogSuggestions = catalogSuggestions,
                            onBack = vm::closeActiveRoom,
                            onOpenAddMember = { showAddMemberDialog = true },
                            onOpenLinkDialog = { showLinkDialog = true },
                            onMentionTap = onMentionTap,
                            onZoomPhoto = { zoomPhotoB64 = it }
                        )
                    }
                }
            }
        } else {
            if (activeRoom == null) {
                ChatsInboxPane(
                    myProfile = myProfile,
                    rooms = allRooms,
                    alerts = alerts,
                    unreadCount = unreadCount,
                    activeFilter = activeFilter,
                    activeRoomId = null,
                    resolveRoomName = vm::resolveDisplayNameForRoom,
                    onFilterChange = vm::setFilter,
                    onOpenRoom = vm::openRoom,
                    onOpenAlert = { alert ->
                        vm.markAlertRead(alert.id)
                        if (!alert.roomId.isNullOrBlank()) vm.openRoomById(alert.roomId)
                        else if (!alert.subjectId.isNullOrBlank()) onMentionTap(MentionCategory.RATING, alert.subjectId, "Reviews")
                    },
                    onMarkAllAlertsRead = vm::markAllAlertsRead,
                    onCreateGroup = { showCreateDialog = true },
                    onNewDm = { showDmDialog = true },
                    onOpenSupport = onOpenSupportInbox,
                    onBack = onBack
                )
            } else {
                ChatThreadPane(
                    vm = vm,
                    room = activeRoom!!,
                    roomDisplayName = vm.resolveDisplayNameForRoom(activeRoom!!),
                    myUid = myUid,
                    messages = messages,
                    needsPassphrase = needsPassphrase,
                    replyTarget = replyTarget,
                    isSending = isSending,
                    showStickers = showStickers,
                    onToggleStickers = { showStickers = !showStickers },
                    catalogSuggestions = catalogSuggestions,
                    onBack = vm::closeActiveRoom,
                    onOpenAddMember = { showAddMemberDialog = true },
                    onOpenLinkDialog = { showLinkDialog = true },
                    onMentionTap = onMentionTap,
                    onZoomPhoto = { zoomPhotoB64 = it }
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateRoomDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { type, name, desc, emoji, passphrase ->
                showCreateDialog = false
                vm.createRoom(type, name, desc, emoji, passphrase)
            }
        )
    }
    if (showDmDialog) {
        UserDirectoryDialog(
            title = "Start Private DM",
            profiles = profiles,
            myUid = myUid,
            onDismiss = { showDmDialog = false },
            onSelect = { peer ->
                showDmDialog = false
                vm.startDmWith(peer)
            }
        )
    }
    if (showAddMemberDialog && activeRoom != null) {
        UserDirectoryDialog(
            title = "Add Member to ${activeRoom!!.name}",
            profiles = profiles,
            myUid = myUid,
            excludeUids = activeRoom!!.memberUids.toSet(),
            onDismiss = { showAddMemberDialog = false },
            onSelect = { peer ->
                showAddMemberDialog = false
                vm.addMember(activeRoom!!, peer)
            }
        )
    }
    if (showLinkDialog) {
        LinkAttachmentDialog(
            onDismiss = { showLinkDialog = false },
            onSendLink = { url, label, caption ->
                showLinkDialog = false
                vm.sendLink(url, label, caption)
            }
        )
    }
    if (!zoomPhotoB64.isNullOrBlank()) {
        val bmp = remember(zoomPhotoB64) { SocialChatCrypto.decodeBase64Bitmap(zoomPhotoB64!!) }
        Dialog(onDismissRequest = { zoomPhotoB64 = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Shared photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatsInboxPane(
    myProfile: PublicUserProfile?,
    rooms: List<ChatRoomDoc>,
    alerts: List<ChatAlertDoc>,
    unreadCount: Int,
    activeFilter: ChatInboxFilter,
    activeRoomId: String?,
    resolveRoomName: (ChatRoomDoc) -> String,
    onFilterChange: (ChatInboxFilter) -> Unit,
    onOpenRoom: (ChatRoomDoc) -> Unit,
    onOpenAlert: (ChatAlertDoc) -> Unit,
    onMarkAllAlertsRead: () -> Unit,
    onCreateGroup: () -> Unit,
    onNewDm: () -> Unit,
    onOpenSupport: () -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("chats_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Chats", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = myProfile?.let { "@${it.handle} • E2EE Active" } ?: "Encrypted Rooms & DMs",
                    color = CyanAccent,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onNewDm, modifier = Modifier.testTag("chats_new_dm_btn")) {
                Icon(Icons.Filled.PersonAdd, contentDescription = "New DM", tint = CyanAccent)
            }
            IconButton(onClick = onCreateGroup, modifier = Modifier.testTag("chats_create_group_btn")) {
                Icon(Icons.Filled.GroupAdd, contentDescription = "Create Group", tint = ElectricBlue)
            }
        }

        // Stylish Facebook/Messenger Filter Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatInboxFilter.entries.forEach { filter ->
                val selected = activeFilter == filter
                val label = if (filter == ChatInboxFilter.ALERTS && unreadCount > 0) "Alerts ($unreadCount)" else filter.label
                Surface(
                    onClick = { onFilterChange(filter) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) ElectricBlue else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, if (selected) CyanAccent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }

        if (activeFilter == ChatInboxFilter.ALERTS) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Mention & Invite Alerts", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                if (unreadCount > 0) {
                    TextButton(onClick = onMarkAllAlertsRead) { Text("Mark all read", fontSize = 12.sp) }
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                if (alerts.isEmpty()) {
                    item {
                        EmptyChatsCard("No alerts yet", "When someone @mentions you in chat or inside a rating, you'll be alerted right here.")
                    }
                } else {
                    items(alerts, key = { it.id }) { alert ->
                        Surface(
                            onClick = { onOpenAlert(alert) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (!alert.readState) ElectricBlue.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, if (!alert.readState) CyanAccent.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.1f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = when (alert.alertType) {
                                        "RATING_MENTION" -> Icons.Filled.Star
                                        "GROUP_INVITE" -> Icons.Filled.GroupAdd
                                        "DM" -> Icons.Filled.ChatBubble
                                        else -> Icons.Filled.AlternateEmail
                                    },
                                    contentDescription = null,
                                    tint = if (!alert.readState) CyanAccent else TextSecondary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(alert.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(alert.preview, color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (!alert.readState) {
                                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(CyanAccent))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val filteredRooms = remember(rooms, activeFilter) {
                when (activeFilter) {
                    ChatInboxFilter.PUBLIC -> rooms.filter { it.roomType == "PUBLIC" }
                    ChatInboxFilter.GROUP -> rooms.filter { it.roomType == "GROUP" }
                    ChatInboxFilter.DM -> rooms.filter { it.roomType == "DM" }
                    else -> rooms
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)
            ) {
                item {
                    Surface(
                        onClick = onOpenSupport,
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.05f),
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                            Text("Official Encrypted Support Inbox", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
                        }
                    }
                }
                if (filteredRooms.isEmpty()) {
                    item {
                        EmptyChatsCard(
                            title = "Start your first conversation",
                            subtitle = "Create a fun-base group, launch a public movie room, or tap the person+ icon to send a private DM."
                        )
                    }
                } else {
                    items(filteredRooms, key = { it.id }) { room ->
                        val active = room.id == activeRoomId
                        val roomName = resolveRoomName(room)
                        Surface(
                            onClick = { onOpenRoom(room) },
                            shape = RoundedCornerShape(20.dp),
                            color = if (active) ElectricBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, if (active) CyanAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.fillMaxWidth().testTag("chat_room_item_${room.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                when (room.roomType) {
                                                    "DM" -> listOf(Color(0xFF06B6D4), ElectricBlue)
                                                    "GROUP" -> listOf(Color(0xFF7C3AED), ElectricBlue)
                                                    else -> listOf(ElectricBlue, Color(0xFF2563EB))
                                                }
                                            )
                                        )
                                ) {
                                    Text(room.iconEmoji?.takeIf { it.isNotBlank() } ?: "💬", fontSize = 20.sp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(roomName, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                        if (room.passphraseLocked) {
                                            Icon(Icons.Filled.Lock, contentDescription = "Passphrase locked", tint = Color(0xFFC084FC), modifier = Modifier.size(13.dp))
                                        }
                                    }
                                    Text(
                                        text = room.lastPreview ?: if (room.roomType == "PUBLIC") "Public encrypted lounge" else "Encrypted chat",
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = room.roomType,
                                    color = CyanAccent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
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
private fun EmptyChatsCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White.copy(alpha = 0.04f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun ChatThreadPane(
    vm: SocialChatsViewModel,
    room: ChatRoomDoc,
    roomDisplayName: String,
    myUid: String,
    messages: List<DecryptedChatMessage>,
    needsPassphrase: Boolean,
    replyTarget: DecryptedChatMessage?,
    isSending: Boolean,
    showStickers: Boolean,
    onToggleStickers: () -> Unit,
    catalogSuggestions: List<MentionSuggestion>,
    onBack: () -> Unit,
    onOpenAddMember: () -> Unit,
    onOpenLinkDialog: () -> Unit,
    onMentionTap: (MentionCategory, String, String) -> Unit,
    onZoomPhoto: (String) -> Unit
) {
    val context = LocalContext.current
    var draft by remember(room.id) { mutableStateOf("") }
    var mentionCat by remember { mutableStateOf<MentionCategory?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.sendPhoto(uri, draft)
            draft = ""
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val publicProfiles by vm.publicProfiles.collectAsStateWithLifecycle()
    val activeMentionQuery = remember(draft) { MentionParser.activeQueryAtCursor(draft) }
    val mentionSuggestions = remember(activeMentionQuery, mentionCat, catalogSuggestions, publicProfiles) {
        if (activeMentionQuery != null) vm.buildMentionSuggestions(activeMentionQuery, mentionCat, catalogSuggestions)
        else emptyList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Room Header
        Surface(
            color = Color(0xCC0A152C),
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to chats", tint = Color.White)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(ElectricBlue, CyanAccent)))
                ) {
                    Text(room.iconEmoji?.takeIf { it.isNotBlank() } ?: "💬", fontSize = 18.sp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(roomDisplayName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = buildString {
                            append(if (room.passphraseLocked) "🔒 Locked E2EE" else "🛡️ AES-256 E2EE")
                            if (room.keyFingerprint.isNotBlank()) append(" • #${room.keyFingerprint.take(6)}")
                            if (!room.inviteCode.isNullOrBlank()) append(" • Code: ${room.inviteCode}")
                        },
                        color = CyanAccent,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (room.roomType == "GROUP") {
                    IconButton(onClick = onOpenAddMember) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = "Add member", tint = CyanAccent)
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Room options", tint = Color.White)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (room.ownerUid == myUid) {
                            DropdownMenuItem(
                                text = { Text("Delete Room") },
                                onClick = {
                                    menuExpanded = false
                                    vm.deleteRoom(room.id)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Copy Key Fingerprint") },
                            onClick = {
                                menuExpanded = false
                                Toast.makeText(context, "Key ID: ${room.keyFingerprint}", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }

        if (needsPassphrase) {
            UnlockRoomBanner(
                fingerprint = room.keyFingerprint,
                onUnlock = vm::unlockActiveRoom
            )
        }

        // Messages stream
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 10.dp)
        ) {
            items(messages, key = { it.doc.id }) { msg ->
                ChatBubbleItem(
                    vm = vm,
                    msg = msg,
                    isMine = msg.doc.senderUid == myUid,
                    onReply = { vm.setReplyTarget(msg) },
                    onDelete = { vm.deleteMessage(msg.doc.id) },
                    onMentionTap = onMentionTap,
                    onZoomPhoto = onZoomPhoto
                )
            }
        }

        // @Mention Autocomplete Tray
        if (activeMentionQuery != null) {
            MentionSuggestionTray(
                suggestions = mentionSuggestions,
                selectedCategory = mentionCat,
                onSelectCategory = { mentionCat = it },
                onPick = { item ->
                    draft = MentionParser.replaceActiveQuery(draft, item.toToken())
                }
            )
        }

        // Sticker picker row
        if (showStickers) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xE60B152A))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChatStickers.all.forEach { st ->
                    Surface(
                        onClick = {
                            onToggleStickers()
                            vm.sendSticker(st.id, st.label)
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.28f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(st.emoji, fontSize = 24.sp)
                            Text(st.label, color = TextSecondary, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

        // Reply quote bar
        if (replyTarget != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ElectricBlue.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Replying to ${replyTarget.doc.senderName}", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(MentionParser.previewText(replyTarget.text, 64), color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { vm.setReplyTarget(null) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel reply", tint = TextSecondary)
                }
            }
        }

        // Floating pill composer
        Surface(
            color = Color(0xEE091326),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("chat_attach_photo_btn")
                ) {
                    Icon(Icons.Filled.Image, contentDescription = "Attach photo", tint = CyanAccent)
                }
                IconButton(onClick = onToggleStickers, modifier = Modifier.testTag("chat_sticker_btn")) {
                    Icon(Icons.Filled.EmojiEmotions, contentDescription = "Stickers", tint = Color(0xFFFBBF24))
                }
                IconButton(onClick = onOpenLinkDialog, modifier = Modifier.testTag("chat_link_btn")) {
                    Icon(Icons.Filled.Link, contentDescription = "Share link", tint = ElectricBlue)
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(1600) },
                    placeholder = { Text("Message or @mention...", fontSize = 13.sp) },
                    shape = RoundedCornerShape(999.dp),
                    maxLines = 3,
                    modifier = Modifier.weight(1f).testTag("chat_composer_input")
                )
                IconButton(
                    onClick = {
                        draft = if (draft.isEmpty() || draft.endsWith(" ")) "$draft@" else "$draft @"
                    },
                    modifier = Modifier.testTag("chat_at_trigger_btn")
                ) {
                    Icon(Icons.Filled.AlternateEmail, contentDescription = "Mention", tint = CyanAccent)
                }
                FilledIconButton(
                    onClick = {
                        val toSend = draft
                        draft = ""
                        vm.sendText(toSend)
                    },
                    enabled = draft.isNotBlank() && !isSending && !needsPassphrase,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ElectricBlue),
                    modifier = Modifier.size(48.dp).testTag("chat_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    vm: SocialChatsViewModel,
    msg: DecryptedChatMessage,
    isMine: Boolean,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onMentionTap: (MentionCategory, String, String) -> Unit,
    onZoomPhoto: (String) -> Unit
) {
    val context = LocalContext.current
    var showActions by remember { mutableStateOf(false) }
    val reactionsFlow = remember(msg.doc.id) { vm.observeReactions(msg.doc.id) }
    val reactions by (reactionsFlow?.collectAsStateWithLifecycle(initialValue = emptyList()) ?: remember { mutableStateOf(emptyList()) })
    val groupedReactions = remember(reactions) {
        reactions.groupBy { it.emoji }.mapValues { it.value.size }
    }

    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isMine) 20.dp else 6.dp,
        bottomEnd = if (isMine) 6.dp else 20.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        if (!isMine) {
            Text(
                text = "${msg.doc.senderName} • @${msg.doc.senderHandle}",
                color = CyanAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp)
            )
        }
        Surface(
            shape = bubbleShape,
            color = if (isMine) ElectricBlue.copy(alpha = 0.85f) else Color(0xCC111B30),
            border = BorderStroke(1.dp, if (isMine) CyanAccent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f)),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clickable { showActions = !showActions }
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!msg.doc.replyPreview.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.25f)
                    ) {
                        Text(
                            text = msg.doc.replyPreview!!,
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                when (msg.doc.messageType) {
                    "STICKER" -> {
                        val st = ChatStickers.byId(msg.doc.stickerId)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(st?.emoji ?: "✨", fontSize = 44.sp)
                            Text(st?.label ?: msg.text, color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    "PHOTO" -> {
                        val bmp = remember(msg.photoDataB64) {
                            msg.photoDataB64?.let { SocialChatCrypto.decodeBase64Bitmap(it) }
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Shared encrypted photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { msg.photoDataB64?.let(onZoomPhoto) }
                            )
                        }
                        if (msg.text.isNotBlank()) {
                            RichMentionText(text = msg.text, onMentionTap = onMentionTap)
                        }
                    }
                    "LINK" -> {
                        if (!msg.linkUrl.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(msg.linkUrl)))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = Color.Black.copy(alpha = 0.28f),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.Link, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(msg.linkLabel ?: "Open Media Link", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(msg.linkUrl!!, color = CyanAccent, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        RichMentionText(text = msg.text, onMentionTap = onMentionTap)
                    }
                }
            }
        }

        if (groupedReactions.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                groupedReactions.forEach { (emoji, count) ->
                    Surface(
                        onClick = { vm.toggleReaction(msg.doc.id, emoji) },
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF14223D),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f))
                    ) {
                        Text("$emoji $count", color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
            }
        }

        if (showActions) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xEE0E1A33),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChatStickers.quickReactions.forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 18.sp,
                            modifier = Modifier
                                .clickable {
                                    showActions = false
                                    vm.toggleReaction(msg.doc.id, emoji)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(onClick = { showActions = false; onReply() }) {
                        Icon(Icons.Filled.Reply, contentDescription = "Reply", tint = CyanAccent, modifier = Modifier.size(18.dp))
                    }
                    if (isMine) {
                        IconButton(onClick = { showActions = false; onDelete() }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RichMentionText(
    text: String,
    onMentionTap: (MentionCategory, String, String) -> Unit
) {
    val segments = remember(text) { MentionParser.parseSegments(text) }
    val hasMentions = segments.any { it is MessageSegment.Mention }
    if (!hasMentions) {
        Text(text = text, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val plainCombined = segments.filterIsInstance<MessageSegment.Plain>()
            .joinToString(" ") { it.text.trim() }
            .trim()
        if (plainCombined.isNotBlank()) {
            Text(text = plainCombined, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp)
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            segments.filterIsInstance<MessageSegment.Mention>().forEach { m ->
                MentionPillChip(
                    category = m.category,
                    label = m.label,
                    onClick = { onMentionTap(m.category, m.targetId, m.label) }
                )
            }
        }
    }
}
