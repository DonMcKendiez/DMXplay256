package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.PromoCampaign
import com.example.ui.theme.*

fun parsePromoAccent(hex: String?, fallback: Color = CyanAccent): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex.trim()))
    } catch (_: Exception) {
        fallback
    }
}

fun copyPromoCode(context: Context, code: String) {
    val clean = code.trim()
    if (clean.isEmpty()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("DMXplay Promo Code", clean))
    Toast.makeText(context, "Promo code $clean copied", Toast.LENGTH_SHORT).show()
}

fun handlePromoCta(
    context: Context,
    promo: PromoCampaign,
    onSubscription: () -> Unit,
    onLiveTv: () -> Unit,
    onMusic: () -> Unit,
    onExplore: () -> Unit,
    onWatchTitleId: (String) -> Unit = {}
) {
    val target = promo.ctaTarget.trim()
    when {
        target.equals("subscription", ignoreCase = true) -> onSubscription()
        target.equals("live_tv", ignoreCase = true) -> onLiveTv()
        target.equals("music", ignoreCase = true) -> onMusic()
        target.equals("explore", ignoreCase = true) || target.equals("watch_party", ignoreCase = true) -> onExplore()
        target.startsWith("play_title:", ignoreCase = true) -> {
            val id = target.substringAfter("play_title:").trim()
            if (id.isNotEmpty()) onWatchTitleId(id) else onExplore()
        }
        target.startsWith("https://", ignoreCase = true) -> {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
            } catch (_: Exception) {
                Toast.makeText(context, "Unable to open promo link", Toast.LENGTH_SHORT).show()
            }
        }
        else -> onSubscription()
    }
}

@Composable
fun DismissiblePromoBanner(
    promo: PromoCampaign,
    onActionClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accent = parsePromoAccent(promo.accentHex, CyanAccent)

    Surface(
        onClick = onActionClick,
        shape = RoundedCornerShape(22.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("promo_banner_${promo.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.22f),
                                ElectricBlue.copy(alpha = 0.14f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.2f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.Campaign,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = accent.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = promo.badge.uppercase(),
                                color = accent,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (promo.promoCode.isNotBlank()) {
                            Surface(
                                onClick = { copyPromoCode(context, promo.promoCode) },
                                color = Color.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = promo.promoCode,
                                    color = AccentAmber,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = promo.title,
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = promo.subtitle,
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("promo_banner_dismiss_${promo.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss promo",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PromoCardsStrip(
    promos: List<PromoCampaign>,
    onPromoClick: (PromoCampaign) -> Unit,
    modifier: Modifier = Modifier
) {
    if (promos.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(promos, key = { "promo_card_${it.id}" }) { promo ->
            val accent = parsePromoAccent(promo.accentHex, CyanAccent)
            Surface(
                onClick = { onPromoClick(promo) },
                shape = RoundedCornerShape(22.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.52f)),
                modifier = Modifier
                    .width(268.dp)
                    .height(132.dp)
                    .testTag("promo_card_${promo.id}")
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (promo.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(promo.imageUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = promo.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(2.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        accent.copy(alpha = 0.34f),
                                        Color(0xD9081124),
                                        Color(0xE8050A14)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = accent.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = promo.badge.uppercase(),
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            if (promo.promoCode.isNotBlank()) {
                                Text(
                                    text = "CODE: ${promo.promoCode}",
                                    color = AccentAmber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = promo.title,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = promo.subtitle,
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PromoOfferModal(
    promo: PromoCampaign,
    onActionClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = parsePromoAccent(promo.accentHex, CyanAccent)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
                .testTag("promo_offer_modal")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(accent.copy(alpha = 0.45f), ElectricBlue.copy(alpha = 0.35f), ObsidianCard)
                            )
                        )
                ) {
                    if (promo.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(promo.imageUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = promo.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.15f), ObsidianCard.copy(alpha = 0.96f))
                                )
                            )
                    )
                    Surface(
                        color = accent.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.LocalOffer, contentDescription = null, tint = Color(0xFF060B16), modifier = Modifier.size(13.dp))
                            Text(
                                text = promo.badge.uppercase(),
                                color = Color(0xFF060B16),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                            .testTag("promo_modal_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close offer", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = promo.title,
                        color = TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 26.sp
                    )
                    Text(
                        text = promo.subtitle,
                        color = TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )

                    if (promo.promoCode.isNotBlank()) {
                        Surface(
                            onClick = { copyPromoCode(context, promo.promoCode) },
                            shape = RoundedCornerShape(14.dp),
                            color = SapphireElevated,
                            border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("promo_modal_code_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("PROMO CODE", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Text(promo.promoCode, color = AccentAmber, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                                }
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy promo code", tint = AccentAmber, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Button(
                        onClick = onActionClick,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF060B16)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("promo_modal_cta_button")
                    ) {
                        Text(
                            text = promo.ctaLabel,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(min = 48.dp)
                            .testTag("promo_modal_dismiss_button")
                    ) {
                        Text("Maybe Later", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
