package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import coil.compose.AsyncImage
import com.example.ads.AdMobBannerView
import com.example.data.model.CastMember
import com.example.data.model.MovieSubject
import com.example.data.network.TmdbOttService
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel

@Composable
fun ActorScreen(
    actor: CastMember,
    viewModel: MovieViewModel,
    onOpenMovie: (MovieSubject) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var profile by remember(actor.name) { mutableStateOf<TmdbOttService.TmdbPersonProfile?>(null) }
    var isLoading by remember(actor.name) { mutableStateOf(true) }
    var expandBio by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(actor.name) {
        isLoading = true
        profile = TmdbOttService.fetchPersonProfile(actor.name)
        isLoading = false
    }

    val portraitUrl = profile?.profileUrl?.ifBlank { null } ?: actor.avatar
    val displayName = profile?.name?.ifBlank { null } ?: actor.name
    val knownFor = profile?.knownFor?.ifBlank { null } ?: actor.role.ifBlank { "Actor" }
    val biography = profile?.biography.orEmpty()
    val credits = profile?.credits.orEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 36.dp)
        ) {
            // Hero portrait styled after attached ANIMA / PrimeVision snapshots
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                ) {
                    if (portraitUrl.isNotBlank()) {
                        AsyncImage(
                            model = portraitUrl,
                            contentDescription = displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF163163), ObsidianDark)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = CyanAccent.copy(alpha = 0.7f),
                                modifier = Modifier.size(92.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.35f),
                                        Color.Transparent,
                                        ObsidianDark.copy(alpha = 0.7f),
                                        ObsidianDark
                                    )
                                )
                            )
                    )

                    // Floating circular Back & Share buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier.size(48.dp).testTag("actor_back_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                        }

                        Surface(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Check out $displayName on DMXplay: https://www.dmxplay.site/"
                                    )
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Actor"))
                            },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier.size(48.dp).testTag("actor_share_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    // Frosted pills at bottom of hero
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = GlassPillSurface,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
                        ) {
                            Text(
                                text = knownFor,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        if (credits.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = ElectricBlue.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "${credits.size} Titles",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Frosted 26.dp Info Card matching snapshot styling
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    color = TextPrimary,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                if (actor.role.isNotBlank()) {
                                    Text(
                                        text = "As ${actor.role}",
                                        color = CyanAccent,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = SapphireElevated,
                                border = BorderStroke(1.dp, BorderGlow),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Person, contentDescription = null, tint = CyanAccent)
                                }
                            }
                        }

                        val birthday = profile?.birthday.orEmpty()
                        val birthPlace = profile?.placeOfBirth.orEmpty()
                        if (birthday.isNotBlank() || birthPlace.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (birthday.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Cake, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(birthday, color = TextSecondary, fontSize = 12.sp)
                                    }
                                }
                                if (birthPlace.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(birthPlace, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }

                        when {
                            isLoading -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(color = CyanAccent, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Loading biography & filmography...", color = TextSecondary, fontSize = 13.sp)
                                }
                            }
                            biography.isNotBlank() -> {
                                Text(
                                    text = biography,
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = if (expandBio) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { expandBio = !expandBio }
                                )
                                Text(
                                    text = if (expandBio) "Show less" else "Read more",
                                    color = CyanAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { expandBio = !expandBio }
                                )
                            }
                            else -> {
                                Text(
                                    text = "Featured cast member in this title. Browse similar releases inside DMXplay.",
                                    color = TextSecondary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }
            }

            // Filmography Section (unified 10dp curve & 2:3 poster ratio matching Home)
            if (credits.isNotEmpty()) {
                item {
                    Text(
                        text = "Known For",
                        color = TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 12.dp)
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(credits) { item ->
                            Column(
                                modifier = Modifier
                                    .width(116.dp)
                                    .clickable { onOpenMovie(item) }
                                    .testTag("actor_credit_${item.id}")
                            ) {
                                Surface(
                                    shape = UnifiedPosterShape,
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(UNIFIED_POSTER_ASPECT_RATIO)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AsyncImage(
                                            model = item.poster.ifBlank { item.backdrop },
                                            contentDescription = item.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                                    )
                                                )
                                        )
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .padding(6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Star, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(11.dp))
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(
                                                    text = item.rating?.takeIf { it.isNotBlank() && it != "0" } ?: "HD",
                                                    color = Color.White,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = ElectricBlue.copy(alpha = 0.88f)
                                            ) {
                                                Text(
                                                    text = if (item.isTvShow) "SERIES" else "MOVIE",
                                                    color = Color.White,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.name,
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(18.dp))
                AdMobBannerView(
                    isPremium = viewModel.isPaidPremium,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}
