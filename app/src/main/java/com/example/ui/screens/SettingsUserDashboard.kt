package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.firebase.GoogleSignInButton
import com.example.firebase.authStateFlow
import com.example.firebase.signOutFromGoogle
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsUserDashboardCard(
    viewModel: MovieViewModel,
    watchlistCount: Int,
    historyCount: Int,
    downloadsCount: Int,
    onOpenAuth: (registerMode: Boolean) -> Unit,
    onOpenSubscription: () -> Unit,
    onNavigateToWatchlist: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToDownloads: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val firebaseUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
        initialValue = Firebase.auth.currentUser
    )
    var authInlineError by remember { mutableStateOf<String?>(null) }

    val isPaid = viewModel.isPaidPremium
    val sub = viewModel.currentSubscription
    val gradeAccent = if (isPaid) AccentAmber else CyanAccent
    val gradeLabel = if (isPaid) {
        (sub?.planName?.takeIf { it.isNotBlank() } ?: "PREMIUM").uppercase()
    } else {
        "FREE TIER"
    }
    val gradePerks = if (isPaid) {
        val expiryText = sub?.expiresAt?.takeIf { it > 0L }?.let { ms ->
            if (ms > System.currentTimeMillis() + 10L * 365 * 24 * 60 * 60 * 1000L) "Lifetime access"
            else "Valid until ${SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms))}"
        } ?: "Active membership"
        "Ad-free • HD & 4K • $expiryText"
    } else {
        "Standard up to 460p • Short ads enabled"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Main User Dashboard Card (Obsidian Frosted Glass)
        ObsidianGlassCard(
            shape = RoundedCornerShape(26.dp),
            glowAccent = if (isPaid) AccentAmber else ElectricBlue,
            alpha = 0.84f
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Profile Avatar
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(ElectricBlue.copy(alpha = 0.45f), CyanAccent.copy(alpha = 0.25f))
                                )
                            )
                            .clickable {
                                if (firebaseUser == null) onOpenAuth(false)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val photo = firebaseUser?.photoUrl?.toString()
                        if (!photo.isNullOrBlank()) {
                            AsyncImage(
                                model = photo,
                                contentDescription = firebaseUser?.displayName ?: "Account avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            val initials = firebaseUser?.displayName
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?.split(" ")
                                ?.take(2)
                                ?.mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                ?.joinToString("")
                                ?: firebaseUser?.email?.firstOrNull()?.uppercaseChar()?.toString()
                            if (!initials.isNullOrBlank()) {
                                Text(
                                    text = initials,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_default_avatar),
                                    contentDescription = "Guest Avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = firebaseUser?.displayName?.takeIf { it.isNotBlank() }
                                    ?: firebaseUser?.email?.substringBefore("@")
                                    ?: "Guest Account",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (firebaseUser?.isEmailVerified == true) {
                                Icon(
                                    imageVector = Icons.Filled.Verified,
                                    contentDescription = "Verified account",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = firebaseUser?.email?.takeIf { it.isNotBlank() }
                                ?: "Sign in to sync your account grade & cloud data",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Grade Pill Badge
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = gradeAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, gradeAccent.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPaid) Icons.Filled.WorkspacePremium else Icons.Filled.StarOutline,
                                contentDescription = null,
                                tint = gradeAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isPaid) "PREMIUM" else "FREE",
                                color = gradeAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }

                // Membership Grade Detail Strip
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = gradeAccent.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, gradeAccent.copy(alpha = 0.30f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSubscription() }
                        .testTag("settings_subscription_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(gradeAccent.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPaid) Icons.Filled.WorkspacePremium else Icons.Filled.AutoAwesome,
                                contentDescription = "Membership grade",
                                tint = gradeAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Grade: $gradeLabel",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = gradePerks,
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isPaid) Color.White.copy(alpha = 0.10f) else ElectricBlue
                        ) {
                            Text(
                                text = if (isPaid) "Manage" else "Upgrade",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Inline Auth Error (if Google quick button fails)
                if (!authInlineError.isNullOrBlank()) {
                    Text(
                        text = authInlineError!!,
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp
                    )
                }

                // Auth CTAs (Guest) vs Account Actions (Signed In)
                if (firebaseUser == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onOpenAuth(false) },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_signin_button")
                        ) {
                            Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign In", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        OutlinedButton(
                            onClick = { onOpenAuth(true) },
                            shape = RoundedCornerShape(16.dp),
                            border = glassGlowingBorder(accent = CyanAccent),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White.copy(alpha = 0.05f),
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_signup_button")
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Up", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }

                    GoogleSignInButton(
                        label = "Continue with Google",
                        onAuthSuccess = {
                            authInlineError = null
                            Toast.makeText(context, "Signed in with Google!", Toast.LENGTH_SHORT).show()
                        },
                        onAuthError = { msg ->
                            authInlineError = msg
                        }
                    )
                } else {
                    val providerLabel = when {
                        firebaseUser?.providerData?.any { it.providerId == "google.com" } == true -> "Google Account • Sync Active"
                        else -> "Email Account • Cloud Ready"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(providerLabel, color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        TextButton(
                            onClick = {
                                signOutFromGoogle(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = {
                                        Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            },
                            modifier = Modifier.testTag("dashboard_signout_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign Out",
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sign Out", color = Color(0xFFF87171), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Compact 3-Column Glass Stats Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardStatTile(
                icon = Icons.Filled.Bookmark,
                label = "Watchlist",
                count = watchlistCount,
                accent = CyanAccent,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToWatchlist
            )
            DashboardStatTile(
                icon = Icons.Filled.History,
                label = "History",
                count = historyCount,
                accent = RoyalBlueGlow,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToHistory
            )
            DashboardStatTile(
                icon = Icons.Filled.DownloadDone,
                label = "Downloads",
                count = downloadsCount,
                accent = AccentAmber,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToDownloads
            )
        }
    }
}

@Composable
private fun DashboardStatTile(
    icon: ImageVector,
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .obsidianGlassSurface(shape = RoundedCornerShape(18.dp), alpha = 0.72f, glowAccent = accent)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
            Text(text = "$count", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Text(text = label, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
        }
    }
}

@Composable
fun SettingsOfficialDataCard(
    onOpenLegalDoc: (LegalDocType) -> Unit
) {
    val context = LocalContext.current
    fun openWebsite() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_WEBSITE_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "OFFICIAL DATA",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = TextSecondary.copy(alpha = 0.85f),
            letterSpacing = 1.sp,
            modifier = Modifier.padding(start = 6.dp)
        )

        ObsidianGlassCard(
            shape = RoundedCornerShape(24.dp),
            glowAccent = CyanAccent,
            alpha = 0.80f
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Brand Identity & KendiesData Technologies Inc. Statement
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_app_logo),
                        contentDescription = "DMXplay",
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("DMXplay", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text(APP_SLOGAN, color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = BRAND_OWNER_STATEMENT,
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))

                OfficialDataRow(
                    icon = Icons.Filled.Language,
                    tint = ElectricBlue,
                    title = "Official Website",
                    subtitle = "www.dmxplay.site",
                    onClick = { openWebsite() }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                OfficialDataRow(
                    icon = Icons.Filled.SupportAgent,
                    tint = Color(0xFF22C55E),
                    title = "Help & Support / Contact",
                    subtitle = "WhatsApp Business, Email & Encrypted Inbox",
                    onClick = { onOpenLegalDoc(LegalDocType.SUPPORT) }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                OfficialDataRow(
                    icon = Icons.Filled.Gavel,
                    tint = RoyalBlueGlow,
                    title = "Terms & Conditions",
                    subtitle = "Account, membership & usage terms",
                    onClick = { onOpenLegalDoc(LegalDocType.TERMS) }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                OfficialDataRow(
                    icon = Icons.Filled.PrivacyTip,
                    tint = CyanAccent,
                    title = "Privacy Policy",
                    subtitle = "Data security, encryption & caching",
                    onClick = { onOpenLegalDoc(LegalDocType.PRIVACY) }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                OfficialDataRow(
                    icon = Icons.Filled.Policy,
                    tint = AccentAmber,
                    title = "DMCA & Content Disclaimer",
                    subtitle = "Copyright notice & official brand info",
                    onClick = { onOpenLegalDoc(LegalDocType.DMCA) }
                )
            }
        }
    }
}

@Composable
private fun OfficialDataRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
    }
}
