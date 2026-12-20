package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.firebase.*
import com.example.ui.theme.*
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun EncryptedInboxScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    var authError by remember { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A162E), ObsidianDark, Color(0xFF050912)))
            )
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("inbox_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ElectricBlue.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Lock, contentDescription = "End-to-end encrypted", tint = CyanAccent)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Encrypted Support Inbox", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("AES-256-GCM • WhatsApp +256707756855", color = CyanAccent, fontSize = 11.sp)
            }
            if (currentUser != null) {
                val cm = remember(context) { CredentialManager.create(context) }
                IconButton(onClick = { signOutFromGoogle(cm, scope) }) {
                    Icon(Icons.Filled.Logout, contentDescription = "Sign out", tint = TextSecondary)
                }
            }
        }

        val user = currentUser
        if (user == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(48.dp))
                        Text(
                            "Private Encrypted Support",
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Sign in with Google to send private requests and receive end-to-end encrypted replies linked to WhatsApp Business (+256707756855).",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        if (authError != null) {
                            Text(authError!!, color = Color(0xFFFCA5A5), fontSize = 12.sp)
                        }
                        GoogleSignInButton(
                            onAuthSuccess = { authError = null },
                            onAuthError = { authError = it }
                        )
                        OutlinedButton(
                            onClick = {
                                val url = E2eeCrypto.buildWhatsAppSupportUrl(subject = "DMXplay Request")
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                } catch (_: Exception) {}
                            },
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Chat, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Message WhatsApp Directly", color = CyanAccent)
                        }
                    }
                }
            }
        } else {
            key(user.uid) {
                AuthenticatedEncryptedInbox(
                    uid = user.uid,
                    userEmail = user.email,
                    emailVerified = user.isEmailVerified
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedEncryptedInbox(
    uid: String,
    userEmail: String?,
    emailVerified: Boolean
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isSupport = emailVerified && userEmail.equals(SUPPORT_ADMIN_EMAIL, ignoreCase = true)

    val repo = remember(context) {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        CloudRepository(FirebaseFirestore.getInstance(dbId))
    }

    var threads by remember { mutableStateOf<List<CloudEncryptedThread>>(emptyList()) }
    var threadsError by remember { mutableStateOf<String?>(null) }
    var selectedThread by remember { mutableStateOf<CloudEncryptedThread?>(null) }
    var showComposer by remember { mutableStateOf(false) }

    LaunchedEffect(uid, isSupport) {
        val flow = if (isSupport) repo.observeAllThreadsForSupport() else repo.observeUserThreads(uid)
        flow
            .map { list -> list.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L } }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                threadsError = error.cause?.localizedMessage ?: error.localizedMessage ?: "Unable to load encrypted threads."
            }
            .collect {
                threadsError = null
                threads = it
            }
    }

    val activeThread = selectedThread
    if (activeThread != null) {
        EncryptedThreadDetail(
            thread = activeThread,
            currentUid = uid,
            isSupport = isSupport,
            repo = repo,
            onBack = { selectedThread = null }
        )
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            // Action bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showComposer = !showComposer },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("new_encrypted_request_button")
                ) {
                    Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("New Encrypted Request", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        val url = E2eeCrypto.buildWhatsAppSupportUrl("DMXplay Support")
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        } catch (_: Exception) {}
                    },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.Chat, contentDescription = "WhatsApp", tint = CyanAccent, modifier = Modifier.size(18.dp))
                }
            }

            if (showComposer) {
                var subject by remember { mutableStateOf("") }
                var message by remember { mutableStateOf("") }
                var isSending by remember { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create E2EE Support Thread", color = TextPrimary, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text("Topic (e.g., Movie request, Payment)") },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            label = { Text("Encrypted message") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (subject.isBlank() || message.isBlank()) return@Button
                                    isSending = true
                                    scope.launch {
                                        val res = repo.createEncryptedThread(
                                            context = context,
                                            subject = subject,
                                            initialMessage = message,
                                            whatsappLinked = true
                                        )
                                        isSending = false
                                        res.onSuccess { (threadId, keyBytes) ->
                                            val waUrl = E2eeCrypto.buildWhatsAppSupportUrl(
                                                subject = subject,
                                                threadId = threadId,
                                                keyBytes = keyBytes,
                                                messagePreview = "Sent inside DMXplay Encrypted Inbox"
                                            )
                                            clipboard.setText(AnnotatedString(E2eeCrypto.buildEncryptedReplyLink(threadId, keyBytes)))
                                            Toast.makeText(context, "Encrypted! Reply link copied.", Toast.LENGTH_SHORT).show()
                                            showComposer = false
                                            subject = ""
                                            message = ""
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                })
                                            } catch (_: Exception) {}
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.localizedMessage ?: "Failed to send", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                enabled = !isSending && subject.isNotBlank() && message.isNotBlank(),
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(if (isSending) "Encrypting..." else "Encrypt & Open WhatsApp")
                            }
                        }
                    }
                }
            }

            if (threadsError != null) {
                Text(
                    threadsError!!,
                    color = Color(0xFFFCA5A5),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (threads.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = ObsidianCard,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.LockOpen, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(32.dp))
                                Text("No encrypted threads yet", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Tap \"New Encrypted Request\" above to start an AES-256-GCM encrypted thread linked to WhatsApp.",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
                items(threads, key = { it.id }) { thread ->
                    Surface(
                        onClick = { selectedThread = thread },
                        shape = RoundedCornerShape(22.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = CyanAccent)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(thread.subject, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    "Key ID: ${thread.keyFingerprint} • ${thread.status}",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Open thread", tint = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EncryptedThreadDetail(
    thread: CloudEncryptedThread,
    currentUid: String,
    isSupport: Boolean,
    repo: CloudRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var keyBytes by remember(thread.id) { mutableStateOf(E2eeCrypto.loadThreadKey(context, thread.id)) }
    var importLinkInput by remember { mutableStateOf("") }
    var replyText by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<CloudEncryptedMessage>>(emptyList()) }
    var isSending by remember { mutableStateOf(false) }

    LaunchedEffect(thread.id, thread.ownerUid, isSupport) {
        repo.observeThreadMessages(thread.id, thread.ownerUid, isSupport)
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
            }
            .collect { messages = it }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to threads", tint = TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(thread.subject, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Key ID: ${thread.keyFingerprint}", color = CyanAccent, fontSize = 11.sp)
            }
            if (keyBytes != null) {
                IconButton(
                    onClick = {
                        val link = E2eeCrypto.buildEncryptedReplyLink(thread.id, keyBytes!!)
                        clipboard.setText(AnnotatedString(link))
                        Toast.makeText(context, "Encrypted link copied!", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "Copy E2EE link", tint = CyanAccent)
                }
            }
        }

        if (keyBytes == null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Import Thread Key", color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        "Paste the E2EE reply link fragment received on WhatsApp to unlock and decrypt this conversation on this device.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = importLinkInput,
                        onValueChange = { importLinkInput = it },
                        placeholder = { Text("https://www.dmxplay.site/inbox#t=...&k=...") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val parsed = E2eeCrypto.parseThreadKeyFromLink(importLinkInput)
                            if (parsed != null && E2eeCrypto.fingerprint(parsed.second) == thread.keyFingerprint) {
                                E2eeCrypto.saveThreadKey(context, thread.id, parsed.second)
                                keyBytes = parsed.second
                                importLinkInput = ""
                                Toast.makeText(context, "Thread decrypted!", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Key fingerprint does not match this thread.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Unlock Thread")
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderUid == currentUid
                val decrypted = keyBytes?.let { E2eeCrypto.decrypt(msg.ciphertext, msg.iv, it) }
                    ?: "Encrypted message (import key to read)"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isMine) ElectricBlue else ObsidianCard,
                        modifier = Modifier.widthIn(max = 300.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = if (msg.senderRole == "SUPPORT") "DMXplay Support" else "You",
                                color = if (isMine) Color.White.copy(alpha = 0.78f) else CyanAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(decrypted, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp)
                        }
                    }
                }
            }
        }

        if (keyBytes != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    placeholder = { Text("Write an encrypted reply...") },
                    singleLine = true,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                FilledIconButton(
                    onClick = {
                        val txt = replyText.trim()
                        if (txt.isEmpty() || isSending) return@FilledIconButton
                        isSending = true
                        scope.launch {
                            val res = repo.sendEncryptedMessage(
                                threadId = thread.id,
                                threadOwnerUid = thread.ownerUid,
                                keyBytes = keyBytes!!,
                                plaintext = txt,
                                senderRole = if (isSupport) "SUPPORT" else "USER"
                            )
                            isSending = false
                            res.onSuccess { replyText = "" }
                                .onFailure { err ->
                                    Toast.makeText(context, err.localizedMessage ?: "Send failed", Toast.LENGTH_SHORT).show()
                                }
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ElectricBlue),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send encrypted reply", tint = Color.White)
                }
            }
        }
    }
}
