package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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

    var showAccountSwitcherSheet by remember { mutableStateOf(false) }
    val historyItems by viewModel.historyList.collectAsStateWithLifecycle(initialValue = emptyList())
    val offlineMusic by com.example.downloads.AutoResumeDownloadManager.offlineMusic.collectAsStateWithLifecycle()

    val accountHandle = remember(firebaseUser) {
        val raw = firebaseUser?.email?.substringBefore("@")
            ?: firebaseUser?.displayName?.lowercase()?.replace(Regex("[^a-z0-9]"), "")
            ?: "guest"
        "@${raw.take(22)}"
    }

    LaunchedEffect(Unit) {
        com.example.downloads.AutoResumeDownloadManager.refreshOfflineMusic(context)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ─── YouTube-Style Account Header (Obsidian Frosted Glass) ───────────────
        ObsidianGlassCard(
            shape = RoundedCornerShape(26.dp),
            glowAccent = if (isPaid) AccentAmber else ElectricBlue,
            alpha = 0.86f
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAccountSwitcherSheet = true }
                        .testTag("yt_account_header")
                ) {
                    // Large circular avatar (YouTube "You" style)
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(ElectricBlue.copy(alpha = 0.50f), CyanAccent.copy(alpha = 0.28f))
                                )
                            ),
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
                                    fontSize = 22.sp,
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
                                    ?: "Sign in to DMXplay",
                                fontSize = 18.sp,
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (firebaseUser != null) "$accountHandle • View account" else "Sync history, playlists & chats",
                                fontSize = 12.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = gradeAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, gradeAccent.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = if (isPaid) "PREMIUM" else "FREE",
                            color = gradeAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Inline Auth Error
                if (!authInlineError.isNullOrBlank()) {
                    Text(
                        text = authInlineError!!,
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp
                    )
                }

                // Email & Password Primary Quick-Action Row
                if (firebaseUser == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onOpenAuth(false) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dashboard_signin_button")
                        ) {
                            Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Email Sign In", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onOpenAuth(true) },
                            shape = RoundedCornerShape(50),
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
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Account", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                    GoogleSignInButton(
                        label = "Or continue with Google",
                        onAuthSuccess = {
                            authInlineError = null
                            Toast.makeText(context, "Signed in with Google!", Toast.LENGTH_SHORT).show()
                        },
                        onAuthError = { msg ->
                            authInlineError = msg
                        },
                        modifier = Modifier.heightIn(max = 48.dp)
                    )
                } else {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item {
                            AccountActionPill(
                                icon = Icons.Filled.SwitchAccount,
                                label = "Switch account",
                                testTag = "yt_switch_account_pill",
                                onClick = { showAccountSwitcherSheet = true }
                            )
                        }
                        item {
                            AccountActionPill(
                                icon = Icons.Filled.AccountCircle,
                                label = "Google Account",
                                testTag = "yt_google_account_pill",
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/")))
                                    } catch (_: Exception) {}
                                }
                            )
                        }
                        item {
                            AccountActionPill(
                                icon = if (isPaid) Icons.Filled.WorkspacePremium else Icons.Filled.AutoAwesome,
                                label = if (isPaid) "Manage plan" else "Upgrade",
                                accent = gradeAccent,
                                testTag = "yt_membership_pill",
                                onClick = onOpenSubscription
                            )
                        }
                        item {
                            AccountActionPill(
                                icon = Icons.AutoMirrored.Filled.Logout,
                                label = "Sign out",
                                accent = Color(0xFFF87171),
                                testTag = "dashboard_signout_button",
                                onClick = {
                                    signOutFromGoogle(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onSignOutComplete = {
                                            Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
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
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isPaid) Icons.Filled.WorkspacePremium else Icons.Filled.AutoAwesome,
                            contentDescription = "Membership grade",
                            tint = gradeAccent,
                            modifier = Modifier.size(20.dp)
                        )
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
            }
        }

        // ─── YouTube-Style History Shelf (Horizontal Scroll + Progress Bar) ──────
        if (historyItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "History",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Surface(
                        onClick = onNavigateToHistory,
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.40f))
                    ) {
                        Text(
                            text = "View all",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CyanAccent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(historyItems.take(12), key = { it.id }) { entry ->
                        val frac = if (entry.totalTime > 0L) {
                            (entry.seeTime.toFloat() / entry.totalTime.toFloat()).coerceIn(0.05f, 1f)
                        } else 0.18f
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    viewModel.selectSubject(
                                        com.example.data.model.MovieSubject(
                                            id = entry.subjectId,
                                            name = entry.name,
                                            poster = entry.poster,
                                            isTvShow = entry.isTvShow
                                        )
                                    )
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianCard)
                            ) {
                                AsyncImage(
                                    model = entry.poster,
                                    contentDescription = entry.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .background(Color.White.copy(alpha = 0.25f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(frac)
                                            .background(CyanAccent)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = entry.name,
                                color = TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (entry.isTvShow) {
                                Text(
                                    text = "S${entry.season} • E${entry.episode}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // ─── Library & Offline Strip (Watchlist / Unified Downloads / optional History) ────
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
            if (historyItems.isEmpty()) {
                DashboardStatTile(
                    icon = Icons.Filled.History,
                    label = "History",
                    count = historyCount,
                    accent = RoyalBlueGlow,
                    modifier = Modifier.weight(1f),
                    onClick = onNavigateToHistory
                )
            }
            val dashboardLinkDownloads by com.example.downloads.SmartDownloadManager.downloads.collectAsState()
            DashboardStatTile(
                icon = Icons.Filled.DownloadDone,
                label = "Download",
                count = downloadsCount + offlineMusic.size + dashboardLinkDownloads.size,
                accent = AccentAmber,
                modifier = Modifier.weight(1f),
                onClick = onNavigateToDownloads
            )
        }
    }

    // ─── YouTube-Style Account Switcher Modal Sheet ──────────────────────────────
    if (showAccountSwitcherSheet) {
        @OptIn(ExperimentalMaterial3Api::class)
        ModalBottomSheet(
            onDismissRequest = { showAccountSwitcherSheet = false },
            containerColor = ObsidianCard,
            contentColor = TextPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Accounts",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                if (firebaseUser != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ElectricBlue.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Active", tint = CyanAccent, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = firebaseUser?.displayName?.ifBlank { null } ?: "DMXplay Member",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = firebaseUser?.email ?: accountHandle,
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = if (isPaid) "PREMIUM" else "FREE",
                                color = gradeAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
                GoogleSignInButton(
                    label = if (firebaseUser != null) "Switch Google Account" else "Sign in with Google",
                    onAuthSuccess = {
                        showAccountSwitcherSheet = false
                        authInlineError = null
                        Toast.makeText(context, "Account updated!", Toast.LENGTH_SHORT).show()
                    },
                    onAuthError = { msg ->
                        authInlineError = msg
                        showAccountSwitcherSheet = false
                    }
                )
                if (firebaseUser != null) {
                    OutlinedButton(
                        onClick = {
                            showAccountSwitcherSheet = false
                            signOutFromGoogle(
                                credentialManager = credentialManager,
                                scope = scope,
                                onSignOutComplete = {
                                    Toast.makeText(context, "Switched to Guest mode", Toast.LENGTH_SHORT).show()
                                }
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign out (Guest mode)", color = Color(0xFFF87171), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(
                        onClick = {
                            showAccountSwitcherSheet = false
                            onOpenAuth(false)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Use email & password instead", color = CyanAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun AccountActionPill(
    icon: ImageVector,
    label: String,
    accent: Color = TextPrimary,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(label, color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                OfficialDataRow(
                    icon = Icons.Filled.Policy,
                    tint = CyanAccent,
                    title = "Open-Source License",
                    subtitle = "GNU Affero General Public License v3.0",
                    onClick = { onOpenLegalDoc(LegalDocType.LICENSE) }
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
