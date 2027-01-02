package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.firebase.AppCheckStatus
import com.example.firebase.AuthDiagnostics
import com.example.firebase.GoogleSignInButton
import com.example.firebase.checkPlayServicesStatus
import com.example.firebase.getAppSigningSha1
import com.example.firebase.getAppSigningSha256
import com.example.firebase.resolveWebClientId
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.SplashPosterCache
import com.google.firebase.FirebaseApp

@Composable
fun AuthSheet(
    viewModel: MovieViewModel,
    initialRegisterMode: Boolean = false,
    isMandatoryLanding: Boolean = false,
    onDismiss: () -> Unit,
    onOpenEncryptedInbox: (() -> Unit)? = null,
    onContinueAsGuest: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val cachedPosters = remember { SplashPosterCache.getCachedPosters(context).take(9) }

    var isRegisterMode by remember(initialRegisterMode) { mutableStateOf(initialRegisterMode) }
    var errorMessage by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("") }
    var activeLegalDoc by remember { mutableStateOf<LegalDocType?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }

    val diagnosticState by AuthDiagnostics.state.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Subtle cached-poster ambient backdrop
        if (cachedPosters.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .rotate(-6f)
                    .scale(1.22f)
                    .alpha(0.22f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(3) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        repeat(3) { col ->
                            val url = cachedPosters[(row * 3 + col) % cachedPosters.size]
                            AsyncImage(
                                model = url,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(18.dp))
                            )
                        }
                    }
                }
            }
        }

        // Deep sapphire radial glow scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0A1D42).copy(alpha = 0.84f),
                            ObsidianDark.copy(alpha = 0.94f),
                            Color(0xFF030711).copy(alpha = 0.98f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Close Action (hidden on mandatory first-launch login screen)
            if (!isMandatoryLanding) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .obsidianGlassSurface(shape = CircleShape, alpha = 0.72f, glowAccent = RoyalBlueGlow)
                            .testTag("auth_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(34.dp))
            }

            // Brand Emblem & Minimal GitHub-style Heading
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .obsidianGlassSurface(
                        shape = RoundedCornerShape(20.dp),
                        alpha = 0.78f,
                        borderWidth = 1.2.dp,
                        glowAccent = CyanAccent
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = "DMXplay Logo",
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (isRegisterMode) "Create your account" else "Sign in to DMXplay",
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Clean Main Obsidian Glass Sign-In Card (GitHub layout)
            ObsidianGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .animateContentSize(),
                shape = RoundedCornerShape(20.dp),
                glowAccent = RoyalBlueGlow,
                alpha = 0.88f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {

                    // Inline Error / Success Feedback
                    AnimatedVisibility(visible = errorMessage.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFEF4444).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.42f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    errorMessage,
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = statusMessage.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CyanAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.42f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    statusMessage,
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }

                    // Primary Email & Password Login / Sign-Up Form
                    com.example.firebase.EmailPasswordAuthForm(
                        isRegister = isRegisterMode,
                        onAuthSuccess = { isNew ->
                            errorMessage = ""
                            statusMessage = if (isNew) "Account created! Opening DMXplay…" else "Signed in! Opening DMXplay…"
                            Toast.makeText(
                                context,
                                if (isNew) "Welcome to DMXplay!" else "Signed in!",
                                Toast.LENGTH_SHORT
                            ).show()
                            onDismiss()
                        },
                        onAuthError = { msg ->
                            errorMessage = msg
                            if (msg.isNotBlank()) statusMessage = ""
                        },
                        onStatusMessage = { msg ->
                            statusMessage = msg
                        }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.12f))
                        Text("or", color = TextSecondary, fontSize = 11.5.sp)
                        HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.12f))
                    }

                    // Secondary compact Google Sign-In option
                    GoogleSignInButton(
                        label = "Continue with Google",
                        onAuthSuccess = {
                            errorMessage = ""
                            statusMessage = "Signed in! Opening DMXplay…"
                            Toast.makeText(context, "Signed in with Google!", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        onAuthError = { msg ->
                            statusMessage = ""
                            errorMessage = msg
                            showDiagnostics = true
                        },
                        onAuthCancelledWithMessage = { msg ->
                            statusMessage = ""
                            errorMessage = msg
                            showDiagnostics = true
                        },
                        modifier = Modifier.heightIn(max = 48.dp)
                    )

                    // Show diagnostics link only when needed or expanded
                    AnimatedVisibility(visible = showDiagnostics || errorMessage.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showDiagnostics = !showDiagnostics }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("auth_diagnostics_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BugReport,
                                contentDescription = "Sign-In Diagnostics",
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (showDiagnostics) "Hide diagnostics" else "View sign-in diagnostics",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    AnimatedVisibility(visible = showDiagnostics) {
                        val clipboard = LocalClipboardManager.current
                        val sha1 = remember(context) { getAppSigningSha1(context) }
                        val sha256 = remember(context) { getAppSigningSha256(context) }
                        val (webClientId, clientFromRes) = remember(context) { resolveWebClientId(context) }
                        val (_, playStatus) = remember(context) { checkPlayServicesStatus(context) }
                        val projectId = remember(context) {
                            try {
                                FirebaseApp.getInstance().options.projectId ?: "unknown"
                            } catch (_: Exception) {
                                "unavailable"
                            }
                        }
                        val webIdLabel = if (clientFromRes) {
                            "OK (…${webClientId.takeLast(28)})"
                        } else {
                            "Missing"
                        }
                        val reportText = buildString {
                            appendLine("Package: ${context.packageName}")
                            appendLine("Project: $projectId")
                            appendLine("PlayServices: $playStatus")
                            appendLine("SHA-1: $sha1")
                            appendLine("SHA-256: $sha256")
                            appendLine("WebClientID: $webIdLabel")
                            appendLine("AppCheck: ${AppCheckStatus.mode}")
                            if (AppCheckStatus.debugTokenHint.isNotBlank()) {
                                appendLine("AppCheckHint: ${AppCheckStatus.debugTokenHint}")
                            }
                            if (AppCheckStatus.lastInitError.isNotBlank()) {
                                appendLine("AppCheckError: ${AppCheckStatus.lastInitError}")
                            }
                            if (diagnosticState.lastStage.isNotBlank()) {
                                appendLine("LastStage: ${diagnosticState.lastMethod} @ ${diagnosticState.lastStage} (${diagnosticState.elapsedMs}ms)")
                            }
                            if (diagnosticState.lastErrorClass.isNotBlank()) {
                                appendLine("Class: ${diagnosticState.lastErrorClass} (${diagnosticState.lastErrorCode})")
                                appendLine("Message: ${diagnosticState.lastRawMessage}")
                            }
                            if (diagnosticState.primaryErrorSummary.isNotBlank()) {
                                appendLine("PrimaryError: ${diagnosticState.primaryErrorSummary}")
                            }
                            if (diagnosticState.fallbackErrorSummary.isNotBlank()) {
                                appendLine("FallbackError: ${diagnosticState.fallbackErrorSummary}")
                            }
                        }.trim()

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Sign-In Diagnostics",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        appendLine("Package: ${context.packageName}")
                                        appendLine("Project: $projectId")
                                        appendLine("Play Services: $playStatus")
                                        appendLine("OAuth Web ID: $webIdLabel")
                                        appendLine("App Check: ${AppCheckStatus.mode}")
                                        if (AppCheckStatus.lastInitError.isNotBlank()) {
                                            appendLine("App Check Error: ${AppCheckStatus.lastInitError}")
                                        }
                                        appendLine("SHA-1: $sha1")
                                        append("SHA-256: ${sha256.take(35)}…")
                                    },
                                    color = TextSecondary,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.5.sp
                                )
                                if (diagnosticState.lastErrorClass.isNotBlank()) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    Text(
                                        text = buildString {
                                            val label = if (diagnosticState.isCancelled) "Cancelled/Rejected" else "Last error"
                                            append("$label: ${diagnosticState.lastErrorClass}")
                                            if (diagnosticState.lastErrorCode.isNotBlank()) {
                                                append(" (${diagnosticState.lastErrorCode})")
                                            }
                                            append(" at ${diagnosticState.lastStage}")
                                            if (diagnosticState.elapsedMs > 0L) {
                                                append(" [${diagnosticState.elapsedMs}ms]")
                                            }
                                            if (diagnosticState.lastRawMessage.isNotBlank()) {
                                                append("\n${diagnosticState.lastRawMessage}")
                                            }
                                            if (diagnosticState.primaryErrorSummary.isNotBlank()) {
                                                append("\nPrimary: ${diagnosticState.primaryErrorSummary}")
                                            }
                                            if (diagnosticState.fallbackErrorSummary.isNotBlank()) {
                                                append("\nFallback: ${diagnosticState.fallbackErrorSummary}")
                                            }
                                        },
                                        color = if (diagnosticState.isCancelled) Color(0xFFFCD34D) else Color(0xFFFCA5A5),
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(sha1))
                                            Toast.makeText(context, "SHA-1 copied", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy SHA-1", fontSize = 11.sp, color = CyanAccent, maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(sha256))
                                            Toast.makeText(context, "SHA-256 copied", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy SHA-256", fontSize = 11.sp, color = CyanAccent, maxLines = 1)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(reportText))
                                        Toast.makeText(context, "Full diagnostics copied", Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Copy Full Report", fontSize = 11.5.sp, color = TextPrimary)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Separate GitHub-style Callout Box to toggle Sign in / Create account
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianCard.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.42f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .heightIn(min = 52.dp)
                    .testTag("auth_mode_callout_box")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            isRegisterMode = !isRegisterMode
                            errorMessage = ""
                            statusMessage = ""
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isRegisterMode) "Already have an account? " else "New to DMXplay? ",
                        color = TextSecondary,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = if (isRegisterMode) "Sign in" else "Create an account",
                        color = CyanAccent,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag(if (isRegisterMode) "auth_switch_signin_link" else "auth_switch_signup_link")
                    )
                }
            }

            // Compact Guest Link below callout box (first-launch landing only)
            if (isMandatoryLanding && onContinueAsGuest != null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        Toast.makeText(
                            context,
                            "Browsing as Guest (local only)",
                            Toast.LENGTH_SHORT
                        ).show()
                        onContinueAsGuest()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("continue_as_guest_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonOutline,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Continue as Guest",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Compact GitHub-style Footer Links
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FooterLegalLink("Terms") { activeLegalDoc = LegalDocType.TERMS }
                FooterDot()
                FooterLegalLink("Privacy") { activeLegalDoc = LegalDocType.PRIVACY }
                FooterDot()
                FooterLegalLink("Help") { activeLegalDoc = LegalDocType.SUPPORT }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = BRAND_OWNER_STATEMENT,
                fontSize = 11.sp,
                color = TextSecondary.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Companion Legal / Support Document Sheet
    activeLegalDoc?.let { doc ->
        LegalDocumentDialog(
            docType = doc,
            onDismiss = { activeLegalDoc = null },
            onOpenEncryptedInbox = onOpenEncryptedInbox
        )
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ElectricBlue.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.25f)),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun FooterLegalLink(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
    )
}

@Composable
private fun FooterDot() {
    Text("•", color = TextSecondary.copy(alpha = 0.5f), fontSize = 12.sp)
}
