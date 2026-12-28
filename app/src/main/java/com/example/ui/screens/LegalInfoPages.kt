package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.firebase.SUPPORT_ADMIN_EMAIL
import com.example.ui.theme.*

enum class LegalDocType(val title: String, val subtitle: String, val icon: ImageVector) {
    TERMS("Terms & Conditions", "Usage rules, accounts & subscriptions", Icons.Filled.Gavel),
    PRIVACY("Privacy Policy", "Data handling, security & cloud sync", Icons.Filled.PrivacyTip),
    SUPPORT("Help & Support", "Contact us, website & official channels", Icons.Filled.SupportAgent),
    DMCA("DMCA & Content Disclaimer", "Copyright notice & third-party streams", Icons.Filled.Policy),
    LICENSE("Open-Source License", "GNU Affero General Public License v3.0", Icons.Filled.Policy)
}

private data class LegalSection(val heading: String, val body: String)

@Composable
fun LegalDocumentDialog(
    docType: LegalDocType,
    onDismiss: () -> Unit,
    onOpenEncryptedInbox: (() -> Unit)? = null
) {
    val context = LocalContext.current

    fun openExternalUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0A1B3D), ObsidianDark, Color(0xFF040812))
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Glass Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .obsidianGlassSurface(shape = CircleShape, alpha = 0.72f, glowAccent = RoyalBlueGlow)
                            .testTag("legal_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = docType.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = docType.subtitle,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Official Brand Card
                    ObsidianGlassCard(
                        shape = RoundedCornerShape(24.dp),
                        glowAccent = CyanAccent
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_app_logo),
                                contentDescription = "DMXplay Logo",
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "DMXplay",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = APP_SLOGAN,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = CyanAccent
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = BRAND_OWNER_STATEMENT,
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    if (docType == LegalDocType.SUPPORT) {
                        SupportContactActionsCard(
                            onOpenWebsite = { openExternalUrl(OFFICIAL_WEBSITE_URL) },
                            onOpenWhatsApp = { openExternalUrl(OFFICIAL_WHATSAPP_URL) },
                            onOpenChannel = { openExternalUrl(OFFICIAL_WHATSAPP_CHANNEL_URL) },
                            onOpenGitHub = { openExternalUrl(OFFICIAL_GITHUB_URL) },
                            onEmailSupport = {
                                try {
                                    val mail = Intent(Intent.ACTION_SENDTO).apply {
                                        data = Uri.parse("mailto:$SUPPORT_ADMIN_EMAIL")
                                        putExtra(Intent.EXTRA_SUBJECT, "DMXplay Support Request")
                                    }
                                    context.startActivity(mail)
                                } catch (_: Exception) {}
                            },
                            onOpenEncryptedInbox = onOpenEncryptedInbox
                        )
                    }

                    val sections = when (docType) {
                        LegalDocType.TERMS -> termsSections()
                        LegalDocType.PRIVACY -> privacySections()
                        LegalDocType.SUPPORT -> supportFaqSections()
                        LegalDocType.DMCA -> dmcaSections()
                        LegalDocType.LICENSE -> licenseSections()
                    }

                    if (docType == LegalDocType.LICENSE) {
                        OutlinedButton(
                            onClick = { openExternalUrl("https://github.com/DonMcKendiez/DMXplay256/blob/main/LICENSE") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("View GNU AGPL-3.0-only license", color = CyanAccent)
                        }
                    }

                    sections.forEach { sec ->
                        ObsidianGlassCard(
                            shape = RoundedCornerShape(20.dp),
                            glowAccent = RoyalBlueGlow,
                            alpha = 0.72f
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = sec.heading,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = sec.body,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    // Footer Attribution
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = BRAND_OWNER_STATEMENT,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Official Website: www.dmxplay.site  •  Effective 2026",
                            fontSize = 11.sp,
                            color = CyanAccent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { openExternalUrl(OFFICIAL_WEBSITE_URL) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun SupportContactActionsCard(
    onOpenWebsite: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onOpenChannel: () -> Unit,
    onOpenGitHub: () -> Unit,
    onEmailSupport: () -> Unit,
    onOpenEncryptedInbox: (() -> Unit)?
) {
    ObsidianGlassCard(shape = RoundedCornerShape(22.dp), glowAccent = ElectricBlue) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SupportActionRow(
                icon = Icons.Filled.Language,
                tint = CyanAccent,
                title = "Official Website",
                subtitle = "www.dmxplay.site",
                onClick = onOpenWebsite
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            SupportActionRow(
                icon = Icons.Filled.Chat,
                tint = Color(0xFF22C55E),
                title = "WhatsApp Business Support",
                subtitle = OFFICIAL_WHATSAPP_NUMBER,
                onClick = onOpenWhatsApp
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            SupportActionRow(
                icon = Icons.Filled.Campaign,
                tint = AccentAmber,
                title = "Official Updates Channel",
                subtitle = "Follow DMXplay releases & announcements",
                onClick = onOpenChannel
            )
            if (onOpenEncryptedInbox != null) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
                SupportActionRow(
                    icon = Icons.Filled.Lock,
                    tint = ElectricBlue,
                    title = "Encrypted Support Inbox",
                    subtitle = "End-to-end AES-256-GCM support replies",
                    onClick = onOpenEncryptedInbox
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            SupportActionRow(
                icon = Icons.Filled.Email,
                tint = RoyalBlueGlow,
                title = "Email Support",
                subtitle = SUPPORT_ADMIN_EMAIL,
                onClick = onEmailSupport
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), modifier = Modifier.padding(horizontal = 16.dp))
            SupportActionRow(
                icon = Icons.Filled.Code,
                tint = TextPrimary,
                title = "GitHub Repository & Releases",
                subtitle = "github.com/DonMcKendiez/DMXplay256",
                onClick = onOpenGitHub
            )
        }
    }
}

@Composable
private fun SupportActionRow(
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
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(tint.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = title, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
    }
}

private fun termsSections(): List<LegalSection> = listOf(
    LegalSection(
        "1. Acceptance of Terms",
        "By creating an account or using DMXplay — $APP_SLOGAN — you agree to these Terms & Conditions. $BRAND_OWNER_STATEMENT"
    ),
    LegalSection(
        "2. Accounts & Authentication",
        "You may sign in using Google Sign-In or an Email & Password account backed by Firebase Authentication. Keep your credentials private and notify us immediately if you suspect unauthorized access."
    ),
    LegalSection(
        "3. Free & Premium Membership Grades",
        "The Free tier gives access to browsing and standard streaming up to 460p with brief ads. DMXplay Premium unlocks ad-free playback, HD/Full HD/4K streaming, and priority downloads across supported providers via Google Play Billing, MTN MoMo, or Airtel Money."
    ),
    LegalSection(
        "4. Acceptable Use",
        "Do not redistribute, scrape, reverse-engineer, or abuse DMXplay services, APIs, Watch Together rooms, or Encrypted Support channels. Accounts violating these terms may be suspended."
    ),
    LegalSection(
        "5. Updates & Termination",
        "KendiesData Technologies Inc. may update features, pricing, or these terms at any time. Continued use after updates constitutes acceptance of the revised terms."
    )

    private fun licenseSections(): List<LegalSection> = listOf(
        LegalSection(
            "DMXplay",
            "Copyright (C) 2026 DMXplay. This program is free software: you may redistribute it and/or modify it under the terms of the GNU Affero General Public License version 3 only."
        ),
        LegalSection(
            "No warranty",
            "This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the license text for the complete terms."
        ),
        LegalSection(
            "Corresponding source",
            "The corresponding source code and a copy of the license are available from the DMXplay256 repository. Adult Mode also uses the separately licensed unofficial-api-for-xvideos package; attribution and its license are listed in service/THIRD_PARTY_NOTICES.md."
        )
    )
)

private fun privacySections(): List<LegalSection> = listOf(
    LegalSection(
        "1. Information We Collect",
        "When you sign in, we process your display name, email address, profile avatar, and unique user identifier via Firebase Authentication and Cloud Firestore to sync your account grade, preferences, reviews, and support threads."
    ),
    LegalSection(
        "2. Local Device Caching",
        "DMXplay caches movie/series poster thumbnails (including for the launch screen), playback resume points, equalizer presets, and user-initiated offline downloads locally on your device for speed and offline reliability."
    ),
    LegalSection(
        "3. Security & Encryption",
        "Encrypted Support Inbox replies are protected using AES-256-GCM end-to-end encryption. Account access is governed by strict per-user Firestore security rules."
    ),
    LegalSection(
        "4. Payments & Third-Party Services",
        "Subscription transactions are processed securely through Google Play Billing, MTN MoMo, or Airtel Money. DMXplay never stores your mobile money PIN or full payment card numbers."
    ),
    LegalSection(
        "5. Your Choices",
        "You may sign out anytime from the Settings User Dashboard or contact $SUPPORT_ADMIN_EMAIL to request account or data deletion."
    ),
    LegalSection(
        "6. Adult Mode",
        "Adult Mode searches and playback requests are sent to the self-hosted service configured by the device owner. User-requested downloads are streamed directly into the device's encrypted Incognito Vault and are not uploaded to DMXplay cloud storage or saved in public Downloads or Gallery folders."
    )
)

private fun supportFaqSections(): List<LegalSection> = listOf(
    LegalSection(
        "About DMXplay",
        "$APP_SLOGAN. DMXplay brings movies, series, anime, live TV, music, lyrics, and offline downloads together inside one cohesive obsidian-glass interface. $BRAND_OWNER_STATEMENT"
    ),
    LegalSection(
        "Sign-In & Account Grade Issues",
        "If your Premium upgrade or Google account does not immediately refresh, open Settings → User Dashboard, verify your internet connection, or sign out and sign back in. You can also message our WhatsApp Business desk with your receipt."
    ),
    LegalSection(
        "Playback & Subtitles",
        "Use the in-player CC drawer to pick or fetch subtitles, and the More (⋮) drawer for audio track, equalizer, aspect ratio, sleep timer, and repeat controls."
    )
)

private fun dmcaSections(): List<LegalSection> = listOf(
    LegalSection(
        "1. Content Hosting Disclaimer",
        "DMXplay functions as a unified media discovery and player portal. Publicly available streams, metadata, music previews, and IPTV playlists indexed within the app originate from third-party providers and are not hosted directly by KendiesData Technologies Inc."
    ),
    LegalSection(
        "2. Respect for Intellectual Property",
        "KendiesData Technologies Inc. respects the rights of copyright holders and complies with valid Digital Millennium Copyright Act (DMCA) and international takedown notices."
    ),
    LegalSection(
        "3. Submitting a Takedown Notice",
        "Copyright owners or authorized representatives may send notices with proof of ownership and the exact title/link details to $SUPPORT_ADMIN_EMAIL or via our Official Website ($OFFICIAL_WEBSITE_URL). Verified notices are reviewed and acted on promptly."
    ),
    LegalSection(
        "4. Brand Ownership",
        "$BRAND_OWNER_STATEMENT All DMXplay logos, interface designs, and original software components remain the property of $BRAND_OWNER_NAME"
    )
)
