package com.example.ui.screens

import android.util.Patterns
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.firebase.GoogleSignInButton
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.SplashPosterCache
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.firebase.AppCheckStatus
import com.example.firebase.AuthDiagnostics
import com.example.firebase.getAppSigningSha1
import com.example.firebase.resolveWebClientId
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private fun mapFirebaseEmailError(e: Exception): String {
    val raw = "${e.javaClass.simpleName} ${e.message.orEmpty()}"
    val lower = raw.lowercase()
    return when {
        lower.contains("app check") ||
            lower.contains("attestation") ||
            lower.contains("invalid_app_credential") ||
            lower.contains("missing_app_identifier") ||
            lower.contains("appcheck") ->
            "Firebase App Check rejected this request. Register this debug device's token in Firebase Console → App Check → Apps → Manage debug tokens, or tap Continue with Google."
        e is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_INVALID_EMAIL" -> "Please enter a valid email address."
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> "Incorrect email or password. Please try again."
            "ERROR_USER_NOT_FOUND" -> "No account found for that email. Try Sign Up instead."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "An account with this email already exists. Try Sign In."
            "ERROR_WEAK_PASSWORD" -> "Password is too weak. Use at least 6 characters."
            "ERROR_USER_DISABLED" -> "This account has been disabled. Contact support."
            "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a moment and retry."
            "ERROR_NETWORK_REQUEST_FAILED" -> "Network error. Check your internet connection."
            "ERROR_OPERATION_NOT_ALLOWED" -> "Email/Password sign-in isn't enabled in Firebase Console yet. Enable it under Authentication → Sign-in method, or use Continue with Google."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Authentication failed (${e.errorCode})."
        }
        else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Something went wrong. Please try again."
    }
}

@Composable
fun AuthSheet(
    viewModel: MovieViewModel,
    initialRegisterMode: Boolean = false,
    isMandatoryLanding: Boolean = false,
    onDismiss: () -> Unit,
    onOpenEncryptedInbox: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cachedPosters = remember { SplashPosterCache.getCachedPosters(context).take(9) }

    var isRegisterMode by remember { mutableStateOf(initialRegisterMode) }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var acceptedTerms by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("") }

    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var activeLegalDoc by remember { mutableStateOf<LegalDocType?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }

    val auth = remember { Firebase.auth }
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
                Spacer(modifier = Modifier.height(22.dp))
            }

            // Brand Emblem & New Slogan
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .obsidianGlassSurface(
                        shape = RoundedCornerShape(22.dp),
                        alpha = 0.75f,
                        borderWidth = 1.2.dp,
                        glowAccent = CyanAccent
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = "DMXplay Logo",
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            AnimatedContent(
                targetState = isRegisterMode,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                label = "auth_header_swap"
            ) { register ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (register) "Create Your Account" else "Welcome Back",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = APP_SLOGAN,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = CyanAccent,
                        textAlign = TextAlign.Center
                    )
                    if (isMandatoryLanding) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Sign in with Google or Email to start streaming & syncing.",
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Unified Single-Page Obsidian Frosted Glass Auth Card
            ObsidianGlassCard(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .animateContentSize(),
                shape = RoundedCornerShape(26.dp),
                glowAccent = RoyalBlueGlow,
                alpha = 0.84f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Segmented Sign In / Sign Up Switch
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(50))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                            .padding(4.dp)
                    ) {
                        AuthModePill(
                            label = "Sign In",
                            selected = !isRegisterMode,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("auth_tab_signin"),
                            onClick = {
                                isRegisterMode = false
                                errorMessage = ""
                                statusMessage = ""
                            }
                        )
                        AuthModePill(
                            label = "Sign Up",
                            selected = isRegisterMode,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("auth_tab_signup"),
                            onClick = {
                                isRegisterMode = true
                                errorMessage = ""
                                statusMessage = ""
                            }
                        )
                    }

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
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                                Text(errorMessage, color = Color(0xFFFCA5A5), fontSize = 12.5.sp, lineHeight = 17.sp)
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
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                Text(statusMessage, color = TextPrimary, fontSize = 12.5.sp, lineHeight = 17.sp)
                            }
                        }
                    }

                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanAccent,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                        focusedLabelColor = CyanAccent,
                        unfocusedLabelColor = TextSecondary,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLeadingIconColor = CyanAccent,
                        unfocusedLeadingIconColor = TextSecondary,
                        focusedTrailingIconColor = TextPrimary,
                        unfocusedTrailingIconColor = TextSecondary
                    )

                    // Display Name (Sign Up)
                    AnimatedVisibility(visible = isRegisterMode) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Full Name") },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = "Full Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("name_input")
                        )
                    }

                    // Email Field
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email Address") },
                        leadingIcon = { Icon(Icons.Filled.Email, contentDescription = "Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("email_input")
                    )

                    // Password Field
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = "Password") },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_input")
                    )

                    // Forgot Password Link (Sign In Mode)
                    if (!isRegisterMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "Forgot password?",
                                color = CyanAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        errorMessage = ""
                                        statusMessage = ""
                                        showForgotPasswordDialog = true
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("forgot_password_button")
                            )
                        }
                    }

                    // Confirm Password + Terms Checkbox (Sign Up Mode)
                    AnimatedVisibility(visible = isRegisterMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = { confirmPassword = it },
                                label = { Text("Confirm Password") },
                                leadingIcon = { Icon(Icons.Filled.LockOpen, contentDescription = "Confirm Password") },
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                shape = RoundedCornerShape(16.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("confirm_password_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = acceptedTerms,
                                    onCheckedChange = { acceptedTerms = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ElectricBlue,
                                        uncheckedColor = TextSecondary,
                                        checkmarkColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("accept_terms_checkbox")
                                )
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("I agree to the ", color = TextSecondary, fontSize = 12.sp)
                                        Text(
                                            text = "Terms",
                                            color = CyanAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textDecoration = TextDecoration.Underline,
                                            modifier = Modifier.clickable { activeLegalDoc = LegalDocType.TERMS }
                                        )
                                        Text(" & ", color = TextSecondary, fontSize = 12.sp)
                                        Text(
                                            text = "Privacy Policy",
                                            color = CyanAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textDecoration = TextDecoration.Underline,
                                            modifier = Modifier.clickable { activeLegalDoc = LegalDocType.PRIVACY }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Primary Email/Password Submit CTA
                    Button(
                        onClick = {
                            val cleanEmail = email.trim()
                            val cleanName = displayName.trim()
                            errorMessage = ""
                            statusMessage = ""

                            if (cleanEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
                                errorMessage = "Please enter a valid email address."
                                return@Button
                            }
                            if (password.length < 6) {
                                errorMessage = "Password must be at least 6 characters."
                                return@Button
                            }
                            if (isRegisterMode) {
                                if (cleanName.isBlank()) {
                                    errorMessage = "Please enter your full name."
                                    return@Button
                                }
                                if (password != confirmPassword) {
                                    errorMessage = "Passwords do not match."
                                    return@Button
                                }
                                if (!acceptedTerms) {
                                    errorMessage = "Please accept the Terms & Conditions and Privacy Policy to continue."
                                    return@Button
                                }
                            }

                            isBusy = true
                            scope.launch {
                                try {
                                    if (isRegisterMode) {
                                        val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
                                        result.user?.let { created ->
                                            val profileReq = UserProfileChangeRequest.Builder()
                                                .setDisplayName(cleanName)
                                                .build()
                                            try { created.updateProfile(profileReq).await() } catch (_: Exception) {}
                                            try { created.sendEmailVerification().await() } catch (_: Exception) {}
                                        }
                                        AuthDiagnostics.recordSuccess("email_signup")
                                        Toast.makeText(context, "Welcome to DMXplay, $cleanName!", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    } else {
                                        auth.signInWithEmailAndPassword(cleanEmail, password).await()
                                        AuthDiagnostics.recordSuccess("email_signin")
                                        Toast.makeText(context, "Signed in successfully!", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    AuthDiagnostics.recordError(
                                        method = if (isRegisterMode) "email_signup" else "email_signin",
                                        stage = "firebase_email_auth",
                                        error = e
                                    )
                                    errorMessage = mapFirebaseEmailError(e)
                                    showDiagnostics = true
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("auth_submit_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.2.dp,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            Text(
                                text = if (isRegisterMode) "Create Account" else "Sign In",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp
                            )
                        }
                    }

                    // Divider
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.12f))
                        Text(
                            text = "OR",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.12f))
                    }

                    // Official Google Sign-In / Sign-Up Button with 4-color Google "G" icon
                    GoogleSignInButton(
                        label = if (isRegisterMode) "Sign up with Google" else "Continue with Google",
                        onAuthSuccess = {
                            Toast.makeText(context, "Signed in with Google!", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        onAuthError = { msg ->
                            statusMessage = ""
                            errorMessage = msg
                            showDiagnostics = true
                        }
                    )

                    // Expandable Sign-In Diagnostics trigger
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showDiagnostics = !showDiagnostics }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("auth_diagnostics_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BugReport,
                            contentDescription = "Sign-In Diagnostics",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (showDiagnostics) "Hide Sign-In Diagnostics" else "Trouble signing in? View Diagnostics",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    AnimatedVisibility(visible = showDiagnostics) {
                        val clipboard = LocalClipboardManager.current
                        val sha1 = remember(context) { getAppSigningSha1(context) }
                        val (_, clientFromRes) = remember(context) { resolveWebClientId(context) }
                        val projectId = remember(context) {
                            try {
                                FirebaseApp.getInstance().options.projectId ?: "unknown"
                            } catch (_: Exception) {
                                "unavailable"
                            }
                        }
                        val reportText = buildString {
                            appendLine("Package: ${context.packageName}")
                            appendLine("Project: $projectId")
                            appendLine("SHA-1: $sha1")
                            appendLine("WebClientID: ${if (clientFromRes) "generated" else "fallback"}")
                            appendLine("AppCheck: ${AppCheckStatus.mode}")
                            if (AppCheckStatus.debugTokenHint.isNotBlank()) {
                                appendLine("AppCheckHint: ${AppCheckStatus.debugTokenHint}")
                            }
                            if (diagnosticState.lastErrorClass.isNotBlank()) {
                                appendLine("LastError: ${diagnosticState.lastMethod} @ ${diagnosticState.lastStage}")
                                appendLine("Class: ${diagnosticState.lastErrorClass} (${diagnosticState.lastErrorCode})")
                                appendLine("Message: ${diagnosticState.lastRawMessage}")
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
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "Sign-In Diagnostics",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Package: ${context.packageName}\nProject: $projectId\nSHA-1: $sha1\nOAuth Web ID: ${if (clientFromRes) "OK (google-services.json)" else "Fallback"}\nApp Check: ${AppCheckStatus.mode}",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                                if (diagnosticState.lastErrorClass.isNotBlank()) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    Text(
                                        text = "Last error: ${diagnosticState.lastErrorClass}" +
                                            (if (diagnosticState.lastErrorCode.isNotBlank()) " (${diagnosticState.lastErrorCode})" else "") +
                                            " at ${diagnosticState.lastStage}\n${diagnosticState.lastRawMessage}",
                                        color = Color(0xFFFCA5A5),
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
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy SHA-1", fontSize = 11.5.sp, color = CyanAccent)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(reportText))
                                            Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy Report", fontSize = 11.5.sp, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Companion Legal & Support Links Footer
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
                FooterDot()
                FooterLegalLink("DMCA") { activeLegalDoc = LegalDocType.DMCA }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = BRAND_OWNER_STATEMENT,
                fontSize = 11.sp,
                color = TextSecondary.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Forgot Password Dialog
    if (showForgotPasswordDialog) {
        var resetEmail by remember { mutableStateOf(email.trim()) }
        var isSendingReset by remember { mutableStateOf(false) }
        var resetError by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { if (!isSendingReset) showForgotPasswordDialog = false },
            containerColor = ObsidianCard,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text("Reset Password", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter the email address linked to your DMXplay account and we'll send a password reset link.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = resetEmail,
                        onValueChange = { resetEmail = it; resetError = "" },
                        label = { Text("Email Address") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    if (resetError.isNotBlank()) {
                        Text(resetError, color = Color(0xFFF87171), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = resetEmail.trim()
                        if (!Patterns.EMAIL_ADDRESS.matcher(target).matches()) {
                            resetError = "Please enter a valid email address."
                            return@Button
                        }
                        isSendingReset = true
                        scope.launch {
                            try {
                                auth.sendPasswordResetEmail(target).await()
                                showForgotPasswordDialog = false
                                errorMessage = ""
                                statusMessage = "Password reset link sent to $target."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                AuthDiagnostics.recordError("password_reset", "send_reset_email", e)
                                resetError = mapFirebaseEmailError(e)
                            } finally {
                                isSendingReset = false
                            }
                        }
                    },
                    enabled = !isSendingReset,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    if (isSendingReset) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Text("Send Link", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotPasswordDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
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
private fun AuthModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) ElectricBlue else Color.Transparent
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else TextSecondary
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
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun FooterDot() {
    Text("•", color = TextSecondary.copy(alpha = 0.5f), fontSize = 12.sp)
}
