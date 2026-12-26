package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ai.AiKeyMode
import com.example.ai.AiKeyStatus
import com.example.ai.UnifiedAiService
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private data class BillingPortalLink(
    val id: String,
    val label: String,
    val url: String
)

private val BILLING_PORTALS = listOf(
    BillingPortalLink("keys", "AI Studio Keys", "https://aistudio.google.com/apikey"),
    BillingPortalLink("billing", "Cloud Billing", "https://console.cloud.google.com/billing"),
    BillingPortalLink("pricing", "Gemini Pricing", "https://ai.google.dev/pricing"),
    BillingPortalLink("usage", "Usage & Quotas", "https://aistudio.google.com/usage")
)

/**
 * Compact notification banner inviting users to configure their personal Gemini API key
 * so developer quotas remain available for everyone.
 */
@Composable
fun AiKeySetupBanner(
    onOpenKeyPage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyState by UnifiedAiService.state.collectAsState()
    if (keyState.hasKey && keyState.status == AiKeyStatus.ACTIVE) return
    if (keyState.bannerDismissed && keyState.status == AiKeyStatus.UNSET) return

    val accent = when (keyState.status) {
        AiKeyStatus.QUOTA_OR_BILLING -> AccentAmber
        AiKeyStatus.INVALID -> Color(0xFFEF4444)
        else -> CyanAccent
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SapphireElevated.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.48f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenKeyPage)
            .testTag("ai_key_setup_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = "Gemini API Key",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (keyState.status) {
                        AiKeyStatus.QUOTA_OR_BILLING -> "Add Billing to Your Gemini Key"
                        AiKeyStatus.INVALID -> "Update Your Gemini API Key"
                        else -> "Connect Your Personal Gemini Key"
                    },
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Optional: route AI bios, synopses & chat through your Google account.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onOpenKeyPage) {
                Text("Setup", color = accent, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss banner",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun AiKeyBillingScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        UnifiedAiService.initialize(context)
        UnifiedAiService.refreshState(context)
    }

    val keyState by UnifiedAiService.state.collectAsState()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Setup & Info, 1 = Billing Browser
    var keyInput by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var currentBrowserUrl by remember { mutableStateOf(BILLING_PORTALS.first().url) }
    var browserProgress by remember { mutableIntStateOf(0) }
    var browserTitle by remember { mutableStateOf("Google AI Studio") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        if (activeTab == 1 && webViewRef?.canGoBack() == true) {
            webViewRef?.goBack()
        } else if (activeTab == 1) {
            activeTab = 0
        } else {
            onBack()
        }
    }

    val openPortal: (String) -> Unit = { url ->
        currentBrowserUrl = url
        activeTab = 1
        webViewRef?.loadUrl(url)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1B3D), ObsidianDark, Color(0xFF040812)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("ai_key_back_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Gemini AI Key & Billing",
                    color = TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = keyState.mode.label,
                    color = if (keyState.mode == AiKeyMode.PERSONAL_KEY) CyanAccent else TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Mode switcher tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(
                0 to ("Key & Guide" to Icons.Filled.Key),
                1 to ("Billing Browser" to Icons.Filled.Language)
            ).forEach { (idx, meta) ->
                val selected = activeTab == idx
                Surface(
                    onClick = { activeTab = idx },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) ElectricBlue else ObsidianCard,
                    border = BorderStroke(1.dp, if (selected) CyanAccent.copy(alpha = 0.7f) else BorderGlow),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("ai_key_tab_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = meta.second,
                            contentDescription = meta.first,
                            tint = if (selected) Color.White else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = meta.first,
                            color = if (selected) Color.White else TextSecondary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (activeTab == 0) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Status Hero Card
                item {
                    val statusAccent = when (keyState.status) {
                        AiKeyStatus.ACTIVE -> Color(0xFF10B981)
                        AiKeyStatus.VALIDATING -> CyanAccent
                        AiKeyStatus.QUOTA_OR_BILLING -> AccentAmber
                        AiKeyStatus.INVALID -> Color(0xFFEF4444)
                        AiKeyStatus.UNSET -> RoyalBlueGlow
                    }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SapphireElevated,
                        border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = statusAccent.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = keyState.status.label,
                                        color = statusAccent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                if (keyState.hasKey) {
                                    Text(
                                        text = keyState.maskedKey,
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Text(
                                text = keyState.statusMessage,
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StatMiniTile(
                                    label = "Personal Calls",
                                    value = keyState.personalRequestsCount.toString(),
                                    accent = CyanAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                StatMiniTile(
                                    label = "Fallback Calls",
                                    value = keyState.fallbackRequestsCount.toString(),
                                    accent = RoyalBlueGlow,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (keyState.lastCheckedAtMs > 0L) {
                                val fmt = remember(keyState.lastCheckedAtMs) {
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(keyState.lastCheckedAtMs))
                                }
                                Text(
                                    text = "Last checked: $fmt",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                // Key Entry Card
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Enter Your Gemini API Key",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Google does not let apps silently generate an API key during sign-in. Create or copy your key from Google AI Studio, then paste and verify it below.",
                                color = TextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                            OutlinedTextField(
                                value = keyInput,
                                onValueChange = { keyInput = it },
                                label = { Text("AIza… Gemini API Key") },
                                singleLine = true,
                                visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { showKeyText = !showKeyText }) {
                                            Icon(
                                                imageVector = if (showKeyText) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Toggle key visibility",
                                                tint = TextSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val clip = clipboard.getText()?.text?.trim().orEmpty()
                                                if (clip.isNotBlank()) {
                                                    keyInput = clip
                                                } else {
                                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentPaste,
                                                contentDescription = "Paste API key",
                                                tint = CyanAccent
                                            )
                                        }
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    focusedBorderColor = CyanAccent,
                                    unfocusedBorderColor = BorderGlow,
                                    focusedLabelColor = CyanAccent,
                                    unfocusedLabelColor = TextSecondary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_api_key_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    enabled = keyInput.isNotBlank() && keyState.status != AiKeyStatus.VALIDATING,
                                    onClick = {
                                        scope.launch {
                                            val result = UnifiedAiService.validateAndSaveKey(context, keyInput)
                                            result.onSuccess { msg ->
                                                keyInput = ""
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }.onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Key check failed", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("save_gemini_key_button")
                                ) {
                                    if (keyState.status == AiKeyStatus.VALIDATING) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Icon(Icons.Filled.VerifiedUser, null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save & Verify", fontWeight = FontWeight.Bold)
                                    }
                                }

                                if (keyState.hasKey) {
                                    OutlinedButton(
                                        onClick = {
                                            UnifiedAiService.clearUserKey(context)
                                            Toast.makeText(context, "Removed personal key. Using built-in AI fallback.", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("remove_gemini_key_button")
                                    ) {
                                        Text("Remove", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Browser Launchers
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, BorderGlow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Open in Built-In Billing Browser",
                                color = TextPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Create your key, monitor quota, or attach a Google Cloud billing account without leaving DMXplay.",
                                color = TextSecondary,
                                fontSize = 12.5.sp
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(BILLING_PORTALS) { portal ->
                                    Button(
                                        onClick = { openPortal(portal.url) },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = SapphireElevated),
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.OpenInBrowser, null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(portal.label, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                // All Information & Guide Cards
                item {
                    InfoSectionCard(
                        icon = Icons.Filled.AutoAwesome,
                        title = "What Uses Your Gemini Key",
                        body = "When saved, your personal key automatically powers Artist Biographies, Nollywood Movie Synopses (from YouTube descriptions & comments), AI Discovery Chat, Lyrics Fallback, and Live TV Channel About summaries. If unset or temporarily out of quota, DMXplay falls back smoothly to built-in AI."
                    )
                }
                item {
                    InfoSectionCard(
                        icon = Icons.Filled.Payments,
                        title = "Free Tier vs Paid Billing",
                        body = "Google AI Studio offers a generous free tier for personal testing. For higher daily request limits, faster throughput, and uninterrupted synopses/bios across heavy sessions, link a payment method in Google Cloud Billing directly inside the Billing Browser tab. You pay Google directly at published rates — DMXplay adds zero markup."
                    )
                }
                item {
                    InfoSectionCard(
                        icon = Icons.Filled.Shield,
                        title = "Privacy & Key Safety",
                        body = "Your API key stays locally on this device inside DMXplay app storage and is sent only over HTTPS directly to Google's official Gemini API endpoint. Never share your key publicly, and you can revoke or rotate it anytime inside Google AI Studio."
                    )
                }
                item {
                    InfoSectionCard(
                        icon = Icons.Filled.Checklist,
                        title = "Quick 4-Step Setup",
                        body = "1. Tap AI Studio Keys above and sign in with your Google account.\n" +
                            "2. Tap 'Create API key' and copy the key.\n" +
                            "3. (Optional) Open Cloud Billing to link a payment method and raise quotas.\n" +
                            "4. Return to Key & Guide, paste your key, and tap Save & Verify."
                    )
                }
            }
        } else {
            // Built-in Billing Browser Tab
            Column(modifier = Modifier.fillMaxSize()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(BILLING_PORTALS) { portal ->
                        val active = currentBrowserUrl.startsWith(portal.url.substringBefore("?"), ignoreCase = true)
                        FilterChip(
                            selected = active,
                            onClick = { openPortal(portal.url) },
                            label = { Text(portal.label, fontSize = 12.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                // Compact browser toolbar
                Surface(
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { webViewRef?.goBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back page", tint = TextSecondary)
                        }
                        IconButton(onClick = { webViewRef?.goForward() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward page", tint = TextSecondary)
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(
                                text = browserTitle,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentBrowserUrl,
                                color = TextSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Filled.Refresh, "Reload page", tint = CyanAccent)
                        }
                        IconButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(currentBrowserUrl))
                                    )
                                }
                            }
                        ) {
                            Icon(Icons.Filled.OpenInNew, "Open in external browser", tint = TextSecondary)
                        }
                    }
                }

                if (browserProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { browserProgress / 100f },
                        color = CyanAccent,
                        trackColor = ObsidianCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                }

                @SuppressLint("SetJavaScriptEnabled")
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    browserProgress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) browserTitle = title
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrBlank()) currentBrowserUrl = url
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val target = request?.url?.toString().orEmpty()
                                    if (target.startsWith("http://") || target.startsWith("https://")) {
                                        currentBrowserUrl = target
                                        return false
                                    }
                                    return true
                                }
                            }
                            loadUrl(currentBrowserUrl)
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun StatMiniTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianCard.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(text = value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text(text = label, color = TextSecondary, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun InfoSectionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ElectricBlue.copy(alpha = 0.18f))
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Text(text = body, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
            }
        }
    }
}
