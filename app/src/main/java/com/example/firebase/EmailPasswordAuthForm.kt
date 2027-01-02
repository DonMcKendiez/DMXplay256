package com.example.firebase

import android.util.Patterns
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.PreferencesManager
import com.example.ui.theme.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private fun mapEmailAuthError(error: Exception): String {
    if (error is FirebaseAuthException) {
        return when (error.errorCode) {
            "ERROR_INVALID_EMAIL" -> "Please enter a valid email address."
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> "Incorrect email or password."
            "ERROR_USER_NOT_FOUND" -> "No account found for that email. Try Create an account."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "An account already exists with this email. Try Sign in."
            "ERROR_WEAK_PASSWORD" -> "Password must be at least 6 characters."
            "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a moment and try again."
            "ERROR_NETWORK_REQUEST_FAILED" -> "Network error. Check your connection and try again."
            else -> error.localizedMessage ?: "Authentication failed (${error.errorCode})."
        }
    }
    return error.localizedMessage ?: "Unable to complete sign-in right now."
}

/**
 * GitHub-structured Email & Password form keeping DMXplay's obsidian rounded-pill
 * inputs with leading cyan icons. Labels sit above each field and "Forgot password?"
 * sits right-aligned beside the Password label.
 */
@Composable
fun EmailPasswordAuthForm(
    isRegister: Boolean,
    onAuthSuccess: (isNewAccount: Boolean) -> Unit,
    onAuthError: (String) -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isSendingReset by remember { mutableStateOf(false) }

    val pillShape = RoundedCornerShape(50)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CyanAccent,
        unfocusedBorderColor = BorderGlow.copy(alpha = 0.42f),
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedPlaceholderColor = TextSecondary.copy(alpha = 0.65f),
        unfocusedPlaceholderColor = TextSecondary.copy(alpha = 0.55f),
        cursorColor = CyanAccent,
        focusedContainerColor = ObsidianDark.copy(alpha = 0.65f),
        unfocusedContainerColor = ObsidianDark.copy(alpha = 0.48f)
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Optional Full Name (Create Account mode)
        AnimatedVisibility(visible = isRegister) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Full name",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp)
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    placeholder = { Text("Enter your name", fontSize = 13.5.sp) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(19.dp)
                        )
                    },
                    singleLine = true,
                    shape = pillShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_name_input")
                )
            }
        }

        // Email address label + pill input
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Email address",
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp)
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                placeholder = { Text("you@example.com", fontSize = 13.5.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Email,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(19.dp)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = pillShape,
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_email_input")
            )
        }

        // Password label with Forgot password? beside it + pill input
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Password",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!isRegister) {
                    TextButton(
                        enabled = !isSendingReset && !isSubmitting,
                        onClick = {
                            val cleanEmail = email.trim()
                            if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
                                onAuthError("Enter your email address first to receive a password reset link.")
                                return@TextButton
                            }
                            isSendingReset = true
                            onAuthError("")
                            scope.launch {
                                try {
                                    Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
                                    onStatusMessage("Password reset link sent to $cleanEmail.")
                                } catch (e: Exception) {
                                    onAuthError(mapEmailAuthError(e))
                                } finally {
                                    isSendingReset = false
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("auth_forgot_password_button")
                    ) {
                        Text(
                            text = if (isSendingReset) "Sending…" else "Forgot password?",
                            color = CyanAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = { Text(if (isRegister) "At least 6 characters" else "Enter your password", fontSize = 13.5.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(19.dp)
                    )
                },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                            tint = TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = pillShape,
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auth_password_input")
            )
        }

        // Confirm Password (Create Account mode)
        AnimatedVisibility(visible = isRegister) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Confirm password",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp)
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    placeholder = { Text("Re-enter your password", fontSize = 13.5.sp) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.LockReset,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(19.dp)
                        )
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = pillShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_confirm_password_input")
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Primary Electric Blue Pill Action Button
        Button(
            enabled = !isSubmitting,
            onClick = {
                val cleanEmail = email.trim()
                val cleanPass = password
                val cleanName = displayName.trim()
                if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
                    onAuthError("Please enter a valid email address.")
                    return@Button
                }
                if (cleanPass.length < 6) {
                    onAuthError("Password must be at least 6 characters.")
                    return@Button
                }
                if (isRegister && cleanPass != confirmPassword) {
                    onAuthError("Passwords do not match.")
                    return@Button
                }
                isSubmitting = true
                onAuthError("")
                onStatusMessage(if (isRegister) "Creating your account…" else "Signing you in…")
                scope.launch {
                    try {
                        if (isRegister) {
                            val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, cleanPass).await()
                            if (cleanName.isNotBlank()) {
                                val req = UserProfileChangeRequest.Builder()
                                    .setDisplayName(cleanName)
                                    .build()
                                result.user?.updateProfile(req)?.await()
                            }
                        } else {
                            Firebase.auth.signInWithEmailAndPassword(cleanEmail, cleanPass).await()
                        }
                        PreferencesManager(context).guestModeAccepted = false
                        onAuthSuccess(isRegister)
                    } catch (e: Exception) {
                        onStatusMessage("")
                        onAuthError(mapEmailAuthError(e))
                    } finally {
                        isSubmitting = false
                    }
                }
            },
            shape = pillShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = ElectricBlue,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("auth_email_submit_button")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isRegister) "Creating account…" else "Signing in…",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = if (isRegister) "Create account" else "Sign in",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
