package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.SapphireElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val SUPPORT_ADMIN_EMAIL = "donmckenz20@gmail.com"
private const val FALLBACK_WEB_CLIENT_ID = "576582588380-9jumsp7p2rao9aaanvt7csgjufmgtltd.apps.googleusercontent.com"

data class AuthDiagnosticInfo(
    val lastStage: String = "",
    val lastMethod: String = "",
    val lastErrorClass: String = "",
    val lastErrorCode: String = "",
    val lastRawMessage: String = "",
    val lastTimestampMs: Long = 0L
)

object AuthDiagnostics {
    private val _state = MutableStateFlow(AuthDiagnosticInfo())
    val state: StateFlow<AuthDiagnosticInfo> = _state.asStateFlow()

    fun recordError(method: String, stage: String, error: Throwable) {
        val code = when (error) {
            is FirebaseAuthException -> error.errorCode
            is GetCredentialException -> error.type
            else -> ""
        }
        _state.value = AuthDiagnosticInfo(
            lastStage = stage,
            lastMethod = method,
            lastErrorClass = error.javaClass.simpleName,
            lastErrorCode = code,
            lastRawMessage = error.message.orEmpty().take(280),
            lastTimestampMs = System.currentTimeMillis()
        )
    }

    fun recordSuccess(method: String) {
        _state.value = AuthDiagnosticInfo(
            lastStage = "success",
            lastMethod = method,
            lastTimestampMs = System.currentTimeMillis()
        )
    }
}

fun resolveWebClientId(context: Context): Pair<String, Boolean> {
    val fromRes = try {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId).trim() else ""
    } catch (_: Exception) {
        ""
    }
    return if (fromRes.isNotBlank()) fromRes to true else FALLBACK_WEB_CLIENT_ID to false
}

@Suppress("DEPRECATION")
fun getAppSigningSha1(context: Context): String {
    return try {
        val pm = context.packageManager
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val sig = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners.firstOrNull()
            } else {
                signingInfo?.signingCertificateHistory?.firstOrNull()
            }
            sig?.toByteArray()
        } else {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return "Unavailable"
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { "%02X".format(it) }
    } catch (e: Exception) {
        "Error (${e.javaClass.simpleName})"
    }
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    trySend(currentUser)
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private fun friendlyAuthError(e: Exception): String {
    val raw = "${e.javaClass.simpleName} ${e.message.orEmpty()}"
    val lower = raw.lowercase()
    return when {
        lower.contains("app check") ||
            lower.contains("attestation") ||
            lower.contains("invalid_app_credential") ||
            lower.contains("missing_app_identifier") ||
            lower.contains("appcheck") ->
            "Firebase App Check rejected this sign-in attempt. Register your debug token in Firebase Console → App Check → Apps → Manage debug tokens, or disable App Check enforcement while testing."
        lower.contains("developer_error") ||
            lower.contains("developer error") ||
            Regex("""\b10:\s""").containsMatchIn(raw) ||
            lower.contains("[10]") ->
            "Google Sign-In rejected this APK's signing fingerprint (Error 10). Open Sign-In Diagnostics below, copy the SHA-1 fingerprint, and add it to Firebase Console → Project settings → Your Android app."
        lower.contains("12500") ->
            "Google Sign-In failed (code 12500). Verify the OAuth consent screen & support email in Google Cloud Console."
        e is NoCredentialException ->
            "No eligible Google account found. Add a Google account in Android Settings (or check this APK's SHA-1 in Sign-In Diagnostics below) and try again."
        e is GetCredentialUnsupportedException ->
            "Google Sign-In isn't supported on this device configuration (Google Play Services required)."
        e is GetCredentialProviderConfigurationException ->
            "Google Sign-In provider is temporarily unavailable. Update or enable Google Play Services and retry."
        e is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_NETWORK_REQUEST_FAILED" -> "Network error during Google Sign-In. Check your internet connection."
            "ERROR_INVALID_CREDENTIAL" -> "Google credential expired or could not be verified. Please try again."
            "ERROR_OPERATION_NOT_ALLOWED" -> "Google Sign-In isn't enabled in Firebase Console → Authentication → Sign-in method."
            "ERROR_USER_DISABLED" -> "This Google account has been disabled."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Firebase Sign-In failed (${e.errorCode})."
        }
        e is GetCredentialException ->
            e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                ?: "Could not complete Google Sign-In (${e.type}). Open Sign-In Diagnostics below for details."
        else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Sign in failed. Please try again."
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    if (activity.isFinishing || activity.isDestroyed) {
        onUnauthenticated()
        return
    }
    val (clientId, _) = resolveWebClientId(context)
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                AuthDiagnostics.recordSuccess("google_auto")
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("Auth", "Silent auto sign-in skipped: ${e.javaClass.simpleName}: ${e.message}")
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        val err = IllegalStateException("Unable to launch Google Sign-In without an Activity context.")
        AuthDiagnostics.recordError("google", "context_lookup", err)
        onAuthError(err.message ?: "Unable to launch Google Sign-In.")
        return
    }
    if (activity.isFinishing || activity.isDestroyed) {
        onAuthCancelled()
        return
    }
    val (clientId, _) = resolveWebClientId(context)
    scope.launch {
        var stage = "credential_primary"
        try {
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(
                    GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
                )
                .build()

            val credential = try {
                credentialManager.getCredential(activity, primaryRequest).credential
            } catch (cancel: GetCredentialCancellationException) {
                throw cancel
            } catch (ce: CancellationException) {
                throw ce
            } catch (primaryError: Exception) {
                Log.w("Auth", "Primary Google Sign-In failed (${primaryError.javaClass.simpleName}: ${primaryError.message}), trying fallback option...")
                stage = "credential_fallback"
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                try {
                    credentialManager.getCredential(activity, fallbackRequest).credential
                } catch (cancel: GetCredentialCancellationException) {
                    throw cancel
                } catch (ce: CancellationException) {
                    throw ce
                } catch (fallbackError: Exception) {
                    // Preserve whichever error carries more actionable detail
                    throw if (primaryError is FirebaseAuthException || primaryError.message?.contains("10") == true) {
                        primaryError
                    } else {
                        fallbackError
                    }
                }
            }

            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                stage = "firebase_exchange"
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                AuthDiagnostics.recordSuccess("google")
                onAuthSuccess()
            } else {
                val err = IllegalStateException("Unexpected credential type: ${credential.type}")
                AuthDiagnostics.recordError("google", stage, err)
                onAuthError("Unexpected credential type returned by Google Sign-In.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed at $stage: ${e.javaClass.simpleName}: ${e.message}", e)
            AuthDiagnostics.recordError("google", stage, e)
            onAuthError(friendlyAuthError(e))
        }
    }
}

fun signOutFromGoogle(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun GoogleSignInButton(
    modifier: Modifier = Modifier,
    label: String = "Continue with Google",
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            isLoading = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onAuthError(msg)
                },
                scope = scope,
                onAuthCancelled = {
                    isLoading = false
                }
            )
        },
        enabled = !isLoading,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color(0xFF1F1F1F),
            disabledContainerColor = Color.White.copy(alpha = 0.72f),
            disabledContentColor = Color(0xFF1F1F1F).copy(alpha = 0.72f)
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("google_sign_in_button")
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = Color(0xFF4285F4),
                strokeWidth = 2.2.dp
            )
        } else {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_google_g),
                contentDescription = "Google",
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1F1F1F)
            )
        }
    }
}

@Composable
fun GoogleAccountSyncCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
        initialValue = Firebase.auth.currentUser
    )
    var authError by remember { mutableStateOf<String?>(null) }
    var statusNote by remember { mutableStateOf<String?>(null) }

    com.example.ui.theme.ObsidianGlassCard(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        glowAccent = if (currentUser != null) CyanAccent else ElectricBlue
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = SapphireElevated,
                    border = BorderStroke(1.5.dp, if (currentUser != null) CyanAccent else ElectricBlue.copy(alpha = 0.6f)),
                    modifier = Modifier.size(48.dp)
                ) {
                    val photoUrl = currentUser?.photoUrl?.toString()
                    if (!photoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = photoUrl,
                            contentDescription = currentUser?.displayName ?: "Google account",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (currentUser != null) Icons.Filled.CloudDone else Icons.Filled.AccountCircle,
                                contentDescription = "Google Cloud Account",
                                tint = if (currentUser != null) CyanAccent else ElectricBlue,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Google Cloud Sync",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (currentUser != null) {
                            currentUser?.email ?: "Signed in with Google"
                        } else {
                            "Sync preferences, reviews & encrypted inbox via Firebase"
                        },
                        color = if (currentUser != null) CyanAccent else TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!authError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AccentAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = AccentAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = authError!!,
                            color = AccentAmber,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            } else if (!statusNote.isNullOrBlank()) {
                Text(
                    text = statusNote!!,
                    color = CyanAccent,
                    fontSize = 12.sp
                )
            }

            if (currentUser == null) {
                GoogleSignInButton(
                    label = "Sign in with Google",
                    onAuthSuccess = {
                        authError = null
                        statusNote = "Signed in — cloud sync is active."
                    },
                    onAuthError = { err ->
                        statusNote = null
                        authError = err
                    }
                )
            } else {
                OutlinedButton(
                    onClick = {
                        signOutFromGoogle(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = {
                                authError = null
                                statusNote = "Signed out of Google."
                            }
                        )
                    },
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("google_sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign out of Google",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign out of Google",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
