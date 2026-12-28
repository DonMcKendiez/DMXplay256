package com.example.ui.screens

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.example.data.preferences.PreferencesManager
import com.example.ui.theme.*
import com.example.vault.IncognitoVaultManager
import com.example.vault.VaultVideoItem
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun Context.findFragmentActivity(): FragmentActivity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is FragmentActivity) return cur
        cur = cur.baseContext
    }
    return null
}

fun launchBiometricPrompt(
    context: Context,
    title: String = "Unlock Incognito Mode",
    subtitle: String = "Verify with fingerprint or face scan",
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val activity = context.findFragmentActivity()
    if (activity == null) {
        onError("Biometric prompt requires an active screen.")
        return
    }
    val bm = BiometricManager.from(context)
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
    if (bm.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
        onError("No fingerprint or face biometric enrolled on this device. Use your 6-digit PIN.")
        return
    }
    val executor = ContextCompat.getMainExecutor(context)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errString.toString())
            }
            override fun onAuthenticationFailed() {
                onError("Biometric not recognized. Try again or enter your 6-digit PIN.")
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(authenticators)
        .setNegativeButtonText("Use 6-Digit PIN")
        .build()
    prompt.authenticate(info)
}

@Composable
fun IncognitoPinDialog(
    title: String,
    subtitle: String,
    setupMode: Boolean = false,
    allowBiometric: Boolean = false,
    onVerifyPin: (String) -> Boolean = { true },
    onPinConfirmed: (String) -> Unit,
    onBiometricUnlocked: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var entered by remember { mutableStateOf("") }
    var firstEntry by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf("") }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var cooldownUntilMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        if (!setupMode && allowBiometric && onBiometricUnlocked != null) {
            launchBiometricPrompt(
                context = context,
                title = title,
                subtitle = "Use your fingerprint or face to continue",
                onSuccess = { onBiometricUnlocked() },
                onError = { /* Fallback gracefully to PIN pad */ }
            )
        }
    }

    val headerText = when {
        setupMode && firstEntry == null -> title
        setupMode -> "Confirm 6-Digit PIN"
        else -> title
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040712)),
        color = Color(0xFF040712)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("pin_close_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel", tint = TextPrimary)
                }
                Text("Incognito Security", color = CyanAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(ElectricBlue.copy(alpha = 0.18f))
                    .border(1.dp, CyanAccent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(28.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(headerText, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(6.dp))
            Text(subtitle, color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)

            Spacer(modifier = Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(6) { idx ->
                    val filled = idx < entered.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) CyanAccent else Color.White.copy(alpha = 0.16f))
                            .border(1.dp, if (filled) CyanAccent else Color.White.copy(alpha = 0.30f), CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = errorMsg.ifBlank { " " },
                color = Color(0xFFF87171),
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))
            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf(if (!setupMode && allowBiometric) "BIO" else "", "0", "DEL")
            )
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                keys.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        row.forEach { key ->
                            when (key) {
                                "" -> Spacer(modifier = Modifier.size(72.dp))
                                "BIO" -> Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(ElectricBlue.copy(alpha = 0.18f))
                                        .clickable {
                                            launchBiometricPrompt(
                                                context = context,
                                                onSuccess = { onBiometricUnlocked?.invoke() },
                                                onError = { msg -> errorMsg = msg }
                                            )
                                        }
                                        .testTag("pin_biometric_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Fingerprint, contentDescription = "Biometric unlock", tint = CyanAccent, modifier = Modifier.size(30.dp))
                                }
                                "DEL" -> Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .clickable { if (entered.isNotEmpty()) entered = entered.dropLast(1) }
                                        .testTag("pin_backspace_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Backspace, contentDescription = "Delete digit", tint = TextPrimary, modifier = Modifier.size(24.dp))
                                }
                                else -> Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                        .clickable {
                                            val now = System.currentTimeMillis()
                                            if (now < cooldownUntilMs) {
                                                errorMsg = "Too many attempts. Wait ${(cooldownUntilMs - now) / 1000 + 1}s."
                                                return@clickable
                                            }
                                            if (entered.length < 6) {
                                                entered += key
                                                errorMsg = ""
                                                if (entered.length == 6) {
                                                    if (setupMode) {
                                                        if (firstEntry == null) {
                                                            firstEntry = entered
                                                            entered = ""
                                                        } else if (firstEntry == entered) {
                                                            onPinConfirmed(entered)
                                                        } else {
                                                            errorMsg = "PINs did not match. Try again."
                                                            firstEntry = null
                                                            entered = ""
                                                        }
                                                    } else {
                                                        if (onVerifyPin(entered)) {
                                                            failedAttempts = 0
                                                            onPinConfirmed(entered)
                                                        } else {
                                                            failedAttempts++
                                                            entered = ""
                                                            if (failedAttempts >= 5) {
                                                                cooldownUntilMs = System.currentTimeMillis() + 30_000L
                                                                errorMsg = "Locked for 30s after 5 wrong tries."
                                                            } else {
                                                                errorMsg = "Incorrect PIN ($failedAttempts/5)."
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(key, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IncognitoVaultScreen(
    onBack: () -> Unit,
    onOpenAdultMode: () -> Unit = {},
    isKidModeActive: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferencesManager(context) }
    val unlocked by IncognitoVaultManager.isUnlocked.collectAsStateWithLifecycle()
    val items by IncognitoVaultManager.items.collectAsStateWithLifecycle()

    var showPinSetup by remember { mutableStateOf(!prefs.hasIncognitoPin()) }
    var isImporting by remember { mutableStateOf(false) }
    var playingItem by remember { mutableStateOf<VaultVideoItem?>(null) }
    var playingTempFile by remember { mutableStateOf<File?>(null) }

    BackHandler {
        playingItem = null
        playingTempFile?.delete()
        playingTempFile = null
        IncognitoVaultManager.wipeTempPlaybackCache(context)
        onBack()
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            isImporting = true
            val title = queryDisplayName(context, uri) ?: "Private Video"
            scope.launch {
                val res = IncognitoVaultManager.importVideoUri(context, uri, title)
                isImporting = false
                res.onSuccess {
                    Toast.makeText(context, "Encrypted & saved as .dmxv", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Import failed", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    if (!unlocked) {
        IncognitoPinDialog(
            title = if (showPinSetup) "Create 6-Digit Vault PIN" else "Unlock Incognito Mode",
            subtitle = if (showPinSetup)
                "18+ Private Mode notice: keep your isolated AES-256-GCM .dmxv video vault protected."
            else
                "Enter your 6-digit PIN or use fingerprint / face unlock.",
            setupMode = showPinSetup,
            allowBiometric = !showPinSetup && prefs.incognitoBiometricEnabled,
            onVerifyPin = { prefs.verifyIncognitoPin(it) },
            onPinConfirmed = { pin ->
                if (showPinSetup) {
                    prefs.saveIncognitoPin(pin)
                    showPinSetup = false
                }
                IncognitoVaultManager.unlock(context)
            },
            onBiometricUnlocked = { IncognitoVaultManager.unlock(context) },
            onDismiss = onBack
        )
        return
    }

    // In-app encrypted playback overlay
    if (playingItem != null && playingTempFile != null) {
        VaultInAppPlayerOverlay(
            title = playingItem!!.title,
            tempFile = playingTempFile!!,
            onClose = {
                playingItem = null
                try { playingTempFile?.delete() } catch (_: Exception) {}
                playingTempFile = null
                IncognitoVaultManager.wipeTempPlaybackCache(context)
            }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1432), Color(0xFF040712)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("vault_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                    Column {
                        Text("Incognito Vault", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Isolated AES-256-GCM (.dmxv)", color = CyanAccent, fontSize = 11.5.sp)
                    }
                }
                Button(
                    onClick = {
                        IncognitoVaultManager.wipeTempPlaybackCache(context)
                        IncognitoVaultManager.lock()
                        onBack()
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.testTag("vault_lock_button")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanAccent)
                    Spacer(Modifier.width(6.dp))
                    Text("Lock", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                },
                enabled = !isImporting,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("vault_import_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Encrypting to .dmxv...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import Private Video (Zero-Permission Picker)", fontWeight = FontWeight.Bold)
                }
            }

            if (!isKidModeActive) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenAdultMode,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFFF472B6).copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vault_adult_mode_button")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color(0xFFF472B6))
                    Spacer(Modifier.width(8.dp))
                    Text("Browse Adult Mode (18+)", color = Color(0xFFFBCFE8), fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
            if (items.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = CyanAccent.copy(alpha = 0.65f), modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Your Incognito Vault is empty", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Imported videos are encrypted into app-private .dmxv files. They never appear in your Gallery or normal Downloads.",
                            color = TextSecondary,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ObsidianCard.copy(alpha = 0.9f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.22f)),
                            modifier = Modifier.fillMaxWidth().clickable {
                                scope.launch {
                                    runCatching { IncognitoVaultManager.decryptToTempPlaybackFile(context, item) }
                                        .onSuccess { tf ->
                                            playingTempFile = tf
                                            playingItem = item
                                        }
                                        .onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Unable to decrypt", Toast.LENGTH_LONG).show()
                                        }
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(ElectricBlue.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play encrypted video", tint = CyanAccent)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val dateStr = remember(item.addedAtMs) {
                                        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.addedAtMs))
                                    }
                                    Text(
                                        "${item.sizeBytes / (1024 * 1024)} MB • .dmxv • $dateStr",
                                        color = TextSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                                IconButton(
                                    onClick = { scope.launch { IncognitoVaultManager.deleteVaultItem(context, item) } },
                                    modifier = Modifier.testTag("vault_delete_${item.id}")
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFF87171))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VaultInAppPlayerOverlay(
    title: String,
    tempFile: File,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(tempFile) {
        ExoPlayer.Builder(context).build().apply {
            val dsFactory = DefaultDataSource.Factory(context)
            val source = ProgressiveMediaSource.Factory(dsFactory).createMediaSource(MediaItem.fromUri(Uri.fromFile(tempFile)))
            setMediaSource(source)
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            player.release()
            try { tempFile.delete() } catch (_: Exception) {}
        }
    }
    BackHandler(onBack = onClose)

    Box(modifier = Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
            modifier = Modifier.fillMaxSize()
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close player", tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }
}
