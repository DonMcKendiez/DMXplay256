package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiOff
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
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
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.example.ads.AdMobBannerView
import com.example.data.network.OttPlatform
import com.example.data.network.TmdbOttService
import com.example.data.model.CategorySection
import com.example.data.model.MovieSubject
import com.example.data.model.RankingCategory
import com.example.ui.components.DashboardShimmerScreen
import com.example.ui.components.MovieGridItem
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    viewModel: MovieViewModel,
    onNavigateToLiveTv: () -> Unit = {},
    onNavigateToAi: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToHistory: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToMusic: () -> Unit = {}
) {
    val trending by viewModel.trendingMovies.collectAsState()
    val categoryMovies by viewModel.categoryMovies.collectAsState()
    val categorySections by viewModel.categorySections.collectAsState()
    val favorites by viewModel.favoritesList.collectAsState()
    val historyList by viewModel.historyList.collectAsState()
    val playlists by com.example.data.repository.ProgrammeTrackerStore.playlistsFlow.collectAsState()
    val signalsVersion by com.example.util.UserSignalsAndRegionManager.signalsVersion.collectAsState()

    var selectedCatalogSection by remember { mutableStateOf<CategorySection?>(null) }
    var selectedOttPlatform by remember { mutableStateOf<OttPlatform?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val validSections = remember(categorySections) {
        categorySections.filter { sec ->
            sec.items.isNotEmpty() &&
            !sec.type.contains("BANNER", ignoreCase = true) &&
            !sec.title.contains("Banner", ignoreCase = true) &&
            !sec.type.contains("SPOTLIGHT", ignoreCase = true) &&
            !sec.title.contains("Spotlight", ignoreCase = true) &&
            !sec.title.equals("Categories", ignoreCase = true) &&
            !sec.title.contains("Star", ignoreCase = true) &&
            !sec.title.contains("Actor", ignoreCase = true) &&
            !sec.title.contains("Short", ignoreCase = true) &&
            !sec.title.contains("Join Us", ignoreCase = true) &&
            !sec.title.contains("Watch on TV", ignoreCase = true) &&
            !sec.title.contains("Get Free Premium", ignoreCase = true) &&
            !sec.title.contains("Diwali", ignoreCase = true) &&
            !sec.title.contains("Offer", ignoreCase = true) &&
            !sec.type.contains("SINGLE_IMAGE", ignoreCase = true) &&
            !sec.type.contains("FILTER", ignoreCase = true) &&
            !sec.type.contains("ACTOR", ignoreCase = true) &&
            !sec.type.contains("STAR", ignoreCase = true)
        }
    }

    val bannerMovies = remember(categorySections, categoryMovies, validSections) {
        val bannerSec = categorySections.firstOrNull { 
            it.type.contains("BANNER", ignoreCase = true) || it.title.contains("Banner", ignoreCase = true) ||
            it.type.contains("SPOTLIGHT", ignoreCase = true) || it.title.contains("Spotlight", ignoreCase = true)
        }
        val filteredBannerItems = bannerSec?.items?.filter { b ->
            b.id.isNotBlank() && b.id != "0" &&
            !b.name.contains("Diwali", ignoreCase = true) &&
            !b.name.contains("Offer", ignoreCase = true) &&
            !b.name.contains("Premium", ignoreCase = true) &&
            !b.name.contains("TV", ignoreCase = true) &&
            !b.name.contains("Join", ignoreCase = true)
        } ?: emptyList()

        if (filteredBannerItems.isNotEmpty()) {
            filteredBannerItems
        } else if (categoryMovies.isNotEmpty()) {
            categoryMovies.take(5)
        } else if (validSections.isNotEmpty()) {
            validSections.first().items.take(5)
        } else {
            emptyList()
        }
    }

    if (selectedCatalogSection != null) {
        AllCatalogScreen(
            section = selectedCatalogSection,
            viewModel = viewModel,
            onBack = { selectedCatalogSection = null }
        )
    } else if (selectedOttPlatform != null) {
        OttHubScreen(
            platform = selectedOttPlatform!!,
            viewModel = viewModel,
            onBack = { selectedOttPlatform = null }
        )
    } else if (viewModel.isDashboardLoading || (viewModel.isCategoryLoading && bannerMovies.isEmpty() && validSections.isEmpty() && categoryMovies.isEmpty())) {
        DashboardShimmerScreen()
    } else {
        val homeContext = LocalContext.current
        val firebaseUser = remember {
            try { FirebaseAuth.getInstance().currentUser } catch (_: Exception) { null }
        }
        val greetingName = remember(firebaseUser, viewModel.currentUserProfile) {
            firebaseUser?.displayName?.substringBefore(" ")?.takeIf { it.isNotBlank() }
                ?: viewModel.currentUserProfile?.nickname?.takeIf { it.isNotBlank() }
                ?: "Viewer"
        }
        val greetingAvatar = firebaseUser?.photoUrl?.toString()
            ?: viewModel.currentUserProfile?.avatar?.takeIf { it.isNotBlank() }

        LaunchedEffect(Unit) {
            com.example.data.repository.ProgrammeTrackerStore.ensureLoaded(homeContext)
            com.example.util.UserSignalsAndRegionManager.init(homeContext)
        }

        val spotlightLandscape = remember(validSections, bannerMovies, categoryMovies, signalsVersion) {
            val animSec = validSections.firstOrNull {
                it.title.contains("Anim", ignoreCase = true) ||
                it.title.contains("Cartoon", ignoreCase = true) ||
                it.title.contains("Featured", ignoreCase = true)
            }
            val pool = when {
                animSec != null && animSec.items.isNotEmpty() -> animSec.items
                validSections.isNotEmpty() -> validSections.first().items
                categoryMovies.isNotEmpty() -> categoryMovies
                else -> bannerMovies
            }
            com.example.util.UserSignalsAndRegionManager.rankForYou(homeContext, pool.distinctBy { it.id }).take(8)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0A1733), ObsidianDark, ObsidianDark)
                    )
                )
        ) {
            // Top ANIMA-style Greeting Header + Circular Action Buttons
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = SapphireElevated,
                                border = BorderStroke(1.5.dp, CyanAccent.copy(alpha = 0.5f)),
                                modifier = Modifier.size(44.dp)
                            ) {
                                if (!greetingAvatar.isNullOrBlank()) {
                                    AsyncImage(
                                        model = greetingAvatar,
                                        contentDescription = greetingName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Text(
                                            text = greetingName.firstOrNull()?.uppercase() ?: "D",
                                            color = CyanAccent,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 18.sp
                                        )
                                    }
                                }
                            }
                            Column {
                                Text(
                                    text = "Welcome back,",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = greetingName,
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                onClick = onNavigateToSearch,
                                shape = CircleShape,
                                color = GlassPillSurface,
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_search_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = "Search",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    viewModel.checkForUpdates(isManualCheck = true) { hasUpdate, msg ->
                                        android.widget.Toast.makeText(
                                            homeContext,
                                            if (hasUpdate) "Update available!" else msg.ifBlank { "You're up to date" },
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                shape = CircleShape,
                                color = GlassPillSurface,
                                border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_notifications_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Notifications,
                                        contentDescription = "Check Updates",
                                        tint = CyanAccent,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "DIVE INTO ENDLESS\nSTORIES",
                        color = TextPrimary,
                        fontSize = 23.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp
                    )
                }
            }

            // Hero Slider/Banner Section (Auto-cycling Carousel)
            if (bannerMovies.isNotEmpty()) {
                item {
                    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { bannerMovies.size })

                    LaunchedEffect(pagerState, bannerMovies) {
                        while (bannerMovies.isNotEmpty()) {
                            kotlinx.coroutines.delay(4500)
                            val nextPage = (pagerState.currentPage + 1) % bannerMovies.size
                            pagerState.animateScrollToPage(nextPage)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .height(340.dp)
                            .clip(RoundedCornerShape(28.dp))
                    ) {
                        androidx.compose.foundation.pager.HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val heroMovie = bannerMovies[page]
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable { viewModel.selectSubject(heroMovie) }
                            ) {
                                val optimalHeroUrl = androidx.compose.runtime.remember(heroMovie.backdrop, heroMovie.poster) {
                                    val sourceUrl = heroMovie.backdrop?.ifBlank { null } ?: heroMovie.poster
                                    com.example.util.ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
                                }
                                val heroAmbient = androidx.compose.runtime.remember(heroMovie.averageHue) {
                                    com.example.util.ImageOptimizer.parseAverageHue(heroMovie.averageHue)
                                }
                                val heroPlaceholder = androidx.compose.runtime.remember(heroMovie.blurHash, heroAmbient) {
                                    com.example.util.ImageOptimizer.getBlurHashPainter(heroMovie.blurHash, 30, 20)
                                        ?: androidx.compose.ui.graphics.painter.ColorPainter(heroAmbient)
                                }

                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(LocalContext.current)
                                        .data(optimalHeroUrl)
                                        .precision(coil.size.Precision.EXACT)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = heroMovie.name,
                                    placeholder = heroPlaceholder,
                                    error = heroPlaceholder,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Multi-stop gradient: soft top vignette + deep bottom fade
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Black.copy(alpha = 0.45f),
                                                    Color.Transparent,
                                                    Color.Transparent,
                                                    ObsidianDark.copy(alpha = 0.5f),
                                                    ObsidianDark.copy(alpha = 0.85f),
                                                    ObsidianDark
                                                )
                                            )
                                        )
                                )

                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
                                ) {
                                    // Metadata Row (Year & Rating, without distracting red badge)
                                    val hasMetadata = !heroMovie.year.isNullOrBlank() || !heroMovie.rating.isNullOrBlank()
                                    if (hasMetadata) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (!heroMovie.year.isNullOrBlank()) {
                                                Text(
                                                    text = heroMovie.year,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = TextSecondary
                                                )
                                            }

                                            if (!heroMovie.year.isNullOrBlank() && !heroMovie.rating.isNullOrBlank()) {
                                                Text(text = "•", fontSize = 12.sp, color = TextSecondary)
                                            }

                                            if (!heroMovie.rating.isNullOrBlank()) {
                                                Text(
                                                    text = "★ ${heroMovie.rating}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFFFC107)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }

                                    // Hero Title
                                    Text(
                                        text = heroMovie.name,
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    // Genre Row
                                    if (heroMovie.genres.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = heroMovie.genres.joinToString(" • "),
                                            fontSize = 13.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    // Dual Action Buttons (Play + Watchlist)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        // Primary Play Button
                                        Button(
                                            onClick = { viewModel.selectSubject(heroMovie) },
                                            colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                                            shape = RoundedCornerShape(24.dp),
                                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PlayArrow,
                                                contentDescription = "Play",
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Play", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        }

                                        // Secondary Watchlist Button
                                        val isFav = favorites.any {
                                            it.id == heroMovie.id || it.id == "moviebox_${heroMovie.id}" ||
                                            it.id.removePrefix("moviebox_") == heroMovie.id.removePrefix("moviebox_")
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.toggleFavorite(heroMovie) },
                                            shape = RoundedCornerShape(24.dp),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = Color.White.copy(alpha = 0.12f),
                                                contentColor = Color.White
                                            ),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isFav) Icons.Filled.Check else Icons.Filled.Add,
                                                contentDescription = if (isFav) "In Watchlist" else "Add to Watchlist",
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isFav) "In Watchlist" else "Watchlist",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick action pills (PrimeVision / One UI style)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onNavigateToLiveTv,
                        shape = RoundedCornerShape(24.dp),
                        color = SapphireElevated,
                        border = BorderStroke(1.dp, BorderGlow),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.LiveTv, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Live TV", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        onClick = onNavigateToAi,
                        shape = RoundedCornerShape(24.dp),
                        color = ElectricBlue.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("DMX AI Guide", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 2. OTT Platform Icons row (MovieBox & Castle separated)
            if (viewModel.isMovieBox) {
                item {
                    OttPlatformRow(
                        platforms = TmdbOttService.movieBoxPlatforms,
                        onPlatformClick = { platform ->
                            selectedOttPlatform = platform
                        }
                    )
                }
            } else if (viewModel.isCastle) {
                item {
                    OttPlatformRow(
                        platforms = TmdbOttService.castlePlatforms,
                        onPlatformClick = { platform ->
                            selectedOttPlatform = platform
                        }
                    )
                }
            }

            // Horizontal Category filter chips (Immediately beneath OTT Row)
            item {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    val categories by viewModel.activeCategories.collectAsState()

                    LaunchedEffect(categories) {
                        if (categories.isNotEmpty() && categories.none { it.first == viewModel.selectedCategoryTab }) {
                            viewModel.loadCategoryList(categories.first().first)
                        }
                    }

                    // Hide category tab row when only 1 category exists
                    if (categories.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = if (categories.size <= 4) Arrangement.SpaceBetween else Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            items(categories) { cat ->
                                FilterChip(
                                    selected = viewModel.selectedCategoryTab == cat.first,
                                    onClick = { viewModel.loadCategoryList(cat.first) },
                                    label = { Text(cat.second, fontWeight = FontWeight.SemiBold) },
                                    shape = RoundedCornerShape(20.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ElectricBlue,
                                        selectedLabelColor = Color.White,
                                        containerColor = ObsidianCard,
                                        labelColor = TextSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = viewModel.selectedCategoryTab == cat.first,
                                        borderColor = BorderGlow.copy(alpha = 0.5f),
                                        selectedBorderColor = CyanAccent.copy(alpha = 0.6f)
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // ANIMA-style Featured / Animation Landscape Cards (24.dp corners, heart button, rating, FREE/HD/SERIES badge)
            if (spotlightLandscape.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Featured Worlds",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "FREE • HD",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CyanAccent,
                                letterSpacing = 0.8.sp
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(spotlightLandscape, key = { "land_${it.id}" }) { movie ->
                                val isFav = favorites.any {
                                    it.id == movie.id || it.id == "moviebox_${movie.id}" ||
                                    it.id.removePrefix("moviebox_") == movie.id.removePrefix("moviebox_")
                                }
                                Surface(
                                    onClick = { viewModel.selectSubject(movie) },
                                    shape = RoundedCornerShape(24.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .width(292.dp)
                                        .height(188.dp)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        val imgUrl = remember(movie.backdrop, movie.poster) {
                                            val src = movie.backdrop?.ifBlank { null } ?: movie.poster
                                            com.example.util.ImageOptimizer.getOptimalUrl(src, 720)
                                        }
                                        AsyncImage(
                                            model = imgUrl,
                                            contentDescription = movie.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(
                                                            Color.Black.copy(alpha = 0.12f),
                                                            Color.Transparent,
                                                            ObsidianDark.copy(alpha = 0.85f)
                                                        )
                                                    )
                                                )
                                        )
                                        // Top-right circular Heart button (48.dp touch target)
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                        ) {
                                            IconButton(
                                                onClick = { viewModel.toggleFavorite(movie) },
                                                modifier = Modifier.testTag("featured_fav_${movie.id}")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.45f))
                                                ) {
                                                    Icon(
                                                        imageVector = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                                        contentDescription = if (isFav) "Remove from favorites" else "Add to favorites",
                                                        tint = if (isFav) Color(0xFFFF5C8A) else Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                        // Bottom title, star rating, and status badge (NO pricing)
                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .padding(14.dp)
                                        ) {
                                            val yearSuffix = movie.year?.takeIf { it.isNotBlank() && it != "Not available" }?.let { " ($it)" } ?: ""
                                            Text(
                                                text = movie.name + yearSuffix,
                                                color = Color.White,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Star,
                                                        contentDescription = null,
                                                        tint = Color(0xFFFFD54F),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = movie.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "$it/10" } ?: "HD Ready",
                                                        color = Color.White.copy(alpha = 0.9f),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = ElectricBlue.copy(alpha = 0.9f)
                                                ) {
                                                    Text(
                                                        text = if (movie.isTvShow) "SERIES" else "FREE HD",
                                                        color = Color.White,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Conditional Continue Watching (History) — only shown after user starts watching
            if (historyList.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Continue Watching",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onNavigateToHistory() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_history_view_all")
                            ) {
                                Text("VIEW ALL", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(historyList.take(8), key = { "hist_${it.subjectId}" }) { h ->
                                val progress = if (h.totalTime > 0L) (h.seeTime.toFloat() / h.totalTime.toFloat()).coerceIn(0f, 1f) else 0.1f
                                Surface(
                                    onClick = {
                                        viewModel.selectSubject(
                                            MovieSubject(
                                                id = h.subjectId,
                                                name = h.name,
                                                poster = h.poster,
                                                isTvShow = h.isTvShow
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(20.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
                                    modifier = Modifier.width(156.dp)
                                ) {
                                    Column {
                                        Box(modifier = Modifier.fillMaxWidth().height(94.dp)) {
                                            AsyncImage(
                                                model = h.poster,
                                                contentDescription = h.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.5.dp),
                                                color = CyanAccent,
                                                trackColor = Color.Black.copy(alpha = 0.5f)
                                            )
                                        }
                                        Text(
                                            text = h.name,
                                            color = TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Conditional Favourites — only shown after user marks a favourite
            if (favorites.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Favourites",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onNavigateToWatchlist() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_favorites_view_all")
                            ) {
                                Text("VIEW ALL", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CyanAccent)
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(favorites.take(8), key = { "fav_${it.id}" }) { fav ->
                                MovieGridItem(
                                    movie = MovieSubject(
                                        id = fav.id,
                                        name = fav.name,
                                        poster = fav.poster,
                                        isTvShow = fav.isTvShow,
                                        rating = fav.rating
                                    ),
                                    showRating = true
                                ) {
                                    viewModel.selectSubject(
                                        MovieSubject(
                                            id = fav.id,
                                            name = fav.name,
                                            poster = fav.poster,
                                            isTvShow = fav.isTvShow,
                                            rating = fav.rating
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Music Hub & Playlist Link Import Banner + Custom Playlists
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onNavigateToMusic,
                        shape = RoundedCornerShape(24.dp),
                        color = SapphireElevated,
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().testTag("home_music_import_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(ElectricBlue.copy(alpha = 0.35f), SapphireElevated)
                                    )
                                )
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Music Hub & Link Import",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Import Spotify & YouTube Music links, local audio, synced lyrics & 10-band EQ",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Surface(
                                shape = CircleShape,
                                color = ElectricBlue,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Open Music", tint = Color.White)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Your Playlists", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { showCreatePlaylistDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Create Playlist", color = CyanAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (playlists.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(playlists, key = { it.id }) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                                    modifier = Modifier.widthIn(min = 136.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(pl.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${pl.items.size} items • ${pl.description.ifBlank { "Custom" }}", color = TextSecondary, fontSize = 10.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // AdMob Banner slot (automatically hidden for Premium subscribers)
            item {
                AdMobBannerView(
                    isPremium = viewModel.isPaidPremium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            // Category Content & Thematic Sections
            if (validSections.size > 1) {
                // Multi-section feed (e.g. Home with Trending, Latest, Popular, etc.): horizontal shelves
                validSections.forEachIndexed { index, section ->
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (index == 0) 4.dp else 20.dp)
                        ) {
                            val showSectionTitle = index > 0 && section.title.isNotBlank()
                            if (showSectionTitle) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = section.title,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    // "ALL" button shown on sections after the first section (index > 0)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { selectedCatalogSection = section }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "ALL",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextSecondary
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(
                                            imageVector = Icons.Filled.ChevronRight,
                                            contentDescription = "All",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val rankedItems = com.example.util.UserSignalsAndRegionManager
                                    .rankForYou(homeContext, section.items.distinctBy { it.id })
                                    .take(8)
                                items(rankedItems, key = { "${section.title}_${it.id}" }) { movie ->
                                    MovieGridItem(movie, showRating = true) {
                                        viewModel.selectSubject(movie)
                                    }
                                }
                                // Trailing stylized View All thumbnail card opening infinite-scroll genre page
                                item(key = "view_all_${section.title}") {
                                    Surface(
                                        onClick = { selectedCatalogSection = section },
                                        shape = RoundedCornerShape(22.dp),
                                        color = SapphireElevated,
                                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .width(110.dp)
                                            .aspectRatio(2f / 3f)
                                            .testTag("view_all_card_${section.title}")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(ElectricBlue.copy(alpha = 0.42f), ObsidianCard)
                                                    )
                                                )
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = ElectricBlue,
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Filled.ChevronRight, contentDescription = "View All", tint = Color.White)
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "View All",
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "More →",
                                                color = CyanAccent,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val singleList = if (validSections.size == 1) validSections[0].items else categoryMovies
                if (singleList.isNotEmpty()) {
                    val chunked = singleList.chunked(3)
                    items(chunked) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { movie ->
                                Box(modifier = Modifier.weight(1f)) {
                                    MovieGridItem(movie, modifier = Modifier.fillMaxWidth()) {
                                        viewModel.selectSubject(movie)
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else if (viewModel.isCategoryLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = CinematicRed,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                } else {
                    item {
                        Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 80.dp, bottom = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WifiOff,
                                contentDescription = "Connection issue",
                                tint = TextSecondary,
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Unable to load feed",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Check network or switch provider in Settings",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { viewModel.refreshAllTabs(forceNetwork = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Retry", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

            // Bottom space padding
            item {
                Spacer(modifier = Modifier.height(92.dp))
            }
        }

        if (showCreatePlaylistDialog) {
            AlertDialog(
                onDismissRequest = { showCreatePlaylistDialog = false },
                containerColor = ObsidianCard,
                title = { Text("Create Playlist", color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        placeholder = { Text("e.g. Weekend Sci-Fi", color = TextSecondary) },
                        shape = RoundedCornerShape(16.dp)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                com.example.data.repository.ProgrammeTrackerStore.createPlaylist(homeContext, newPlaylistName)
                                newPlaylistName = ""
                                showCreatePlaylistDialog = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                    ) { Text("Create") }
                },
                dismissButton = {
                    TextButton(onClick = { showCreatePlaylistDialog = false }) {
                        Text("Cancel", color = TextSecondary)
                    }
                }
            )
        }
    }
}

/**
 * Sleek OTT Platform Row placed directly below Hero Banner
 */
@Composable
fun OttPlatformRow(
    platforms: List<OttPlatform>,
    onPlatformClick: (OttPlatform) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 4.dp)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(platforms, key = { it.id }) { platform ->
                Surface(
                    onClick = { onPlatformClick(platform) },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    Image(
                        painter = painterResource(id = platform.iconRes),
                        contentDescription = platform.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}



@Composable
fun AllCatalogScreen(
    section: CategorySection? = null,
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val coroutineScope = rememberCoroutineScope()
    var catalogItems by remember(section) { mutableStateOf<List<com.example.data.model.MovieSubject>>(emptyList()) }
    var rankingCategories by remember(section) { mutableStateOf<List<RankingCategory>>(emptyList()) }
    var selectedRankingCatType by remember(section) {
        val dl = section?.deepLink ?: ""
        val initial = when {
            dl.contains("category=") -> dl.substringAfter("category=").substringBefore("&")
            dl.contains("categoryType=") -> dl.substringAfter("categoryType=").substringBefore("&")
            else -> null
        }
        mutableStateOf(initial)
    }
    var isLoadingCatalog by remember(section) { mutableStateOf(false) }
    var isAppendingPage by remember(section) { mutableStateOf(false) }
    var currentPage by remember(section) { mutableStateOf(1) }
    var canLoadMore by remember(section) { mutableStateOf(true) }

    val isAniFamBrowse = remember(section, viewModel.isAniFam) {
        viewModel.isAniFam && section?.deepLink?.startsWith("anifam://browse") == true
    }

    val isMovieBoxPlaylist = remember(section, viewModel.isAniFam) {
        section != null && !viewModel.isAniFam && (
            section.deepLink.contains("playlist", ignoreCase = true) ||
            section.deepLink.contains("label=", ignoreCase = true) ||
            section.deepLink.contains("recType=", ignoreCase = true)
        )
    }

    val isMovieBoxGenreTop = remember(section, viewModel.isAniFam, isMovieBoxPlaylist) {
        section != null && !viewModel.isAniFam && !isMovieBoxPlaylist && (
            section.deepLink.contains("/home/category", ignoreCase = true) ||
            section.deepLink.contains("categoryType=", ignoreCase = true)
        )
    }

    val isMovieBoxRanking = remember(section, viewModel.isAniFam, isMovieBoxGenreTop, isMovieBoxPlaylist) {
        section != null && !viewModel.isAniFam && !isMovieBoxGenreTop && !isMovieBoxPlaylist && (
            section.deepLink.contains("/rank/all", ignoreCase = true) ||
            section.deepLink.contains("rank_all", ignoreCase = true) ||
            section.type.equals("RANKING", ignoreCase = true) ||
            section.type.equals("RANKING_LIST_MULTI_TAB", ignoreCase = true)
        )
    }

    LaunchedEffect(section) {
        currentPage = 1
        canLoadMore = true
        if (isAniFamBrowse && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getAniFamBrowseForSection(section, page = 1)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                    if (fullList.size < 10) {
                        canLoadMore = false
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        } else if (isMovieBoxPlaylist && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getPlaylistContentForSection(section)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        } else if (isMovieBoxGenreTop && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getGenreTopForSection(section)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        } else if (isMovieBoxRanking && section != null) {
            isLoadingCatalog = true
            try {
                val (fullList, cats) = viewModel.getRankingListWithCategoriesForSection(section)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                }
                if (cats.isNotEmpty()) {
                    rankingCategories = cats
                    if (selectedRankingCatType.isNullOrBlank() || cats.none { it.type == selectedRankingCatType }) {
                        selectedRankingCatType = cats.first().type
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        }
    }

    val displayList = remember(section, catalogItems) {
        if (catalogItems.isNotEmpty()) {
            catalogItems.distinctBy { it.id }
        } else {
            section?.items?.distinctBy { it.id } ?: emptyList()
        }
    }

    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()

    // Smooth, reliable infinite scroll trigger using snapshotFlow without cancellation loops
    LaunchedEffect(gridState, isAniFamBrowse, section) {
        if (!isAniFamBrowse || section == null) return@LaunchedEffect

        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisibleIndex >= totalItems - 6
        }
        .distinctUntilChanged()
        .collect { shouldLoad ->
            if (shouldLoad && canLoadMore && !isAppendingPage && !isLoadingCatalog) {
                isAppendingPage = true
                try {
                    val nextPage = currentPage + 1
                    val moreItems = viewModel.getAniFamBrowseForSection(section, page = nextPage)
                    if (moreItems.isNotEmpty()) {
                        currentPage = nextPage
                        val currentList = if (catalogItems.isNotEmpty()) catalogItems else (section.items ?: emptyList())
                        catalogItems = (currentList + moreItems).distinctBy { it.id }
                        if (moreItems.size < 10) {
                            canLoadMore = false
                        }
                    } else {
                        canLoadMore = false
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    canLoadMore = false
                } finally {
                    isAppendingPage = false
                }
            }
        }
    }

    val screenTitle = section?.title?.ifBlank { "All Content" } ?: "All Content"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = screenTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isLoadingCatalog || isAppendingPage) {
                Spacer(modifier = Modifier.width(10.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = CinematicRed,
                    strokeWidth = 2.dp
                )
            }
        }

        // MovieBox-style Ranking split layout when categories are present, otherwise 3-column grid
        if (rankingCategories.isNotEmpty() && section != null) {
            val activeCatName = rankingCategories.firstOrNull { it.type == selectedRankingCatType }?.name ?: screenTitle
            Row(modifier = Modifier.fillMaxSize()) {
                // Left category sidebar
                LazyColumn(
                    modifier = Modifier
                        .width(104.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF141418)),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(rankingCategories, key = { it.type }) { cat ->
                        val isSelected = cat.type == selectedRankingCatType
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) ObsidianDark else Color.Transparent)
                                .clickable {
                                    if (cat.type != selectedRankingCatType) {
                                        selectedRankingCatType = cat.type
                                        coroutineScope.launch {
                                            isLoadingCatalog = true
                                            try {
                                                val (items, _) = viewModel.getRankingListWithCategoriesForSection(section, cat.type)
                                                catalogItems = items
                                            } finally {
                                                isLoadingCatalog = false
                                            }
                                        }
                                    }
                                }
                                .padding(vertical = 14.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .background(
                                        if (isSelected) CyanAccent else Color.Transparent,
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = cat.name,
                                color = if (isSelected) CyanAccent else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Right ranked cards list
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = activeCatName,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    if (isLoadingCatalog && displayList.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = CinematicRed)
                        }
                    } else if (displayList.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No items found", color = TextSecondary, fontSize = 14.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 80.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(displayList, key = { _, m -> m.id }) { idx, movie ->
                                val rankNum = (idx + 1).toString().padStart(2, '0')
                                val badgeColor = when (idx) {
                                    0 -> Color(0xFFEC4899)
                                    1 -> Color(0xFFEA580C)
                                    2 -> Color(0xFFF59E0B)
                                    else -> Color(0xFF2563EB)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.selectSubject(movie) },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(86.dp)
                                            .height(120.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(ObsidianCard)
                                    ) {
                                        AsyncImage(
                                            model = com.example.util.ImageOptimizer.getOptimalUrl(movie.poster, 360),
                                            contentDescription = movie.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .background(
                                                    badgeColor,
                                                    RoundedCornerShape(bottomEnd = 8.dp)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = if (idx < 3) "TOP\n$rankNum" else rankNum,
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                lineHeight = 10.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(120.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = movie.name,
                                            color = TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (!movie.rating.isNullOrBlank() && movie.rating != "0" && movie.rating != "0.0") {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Star,
                                                        contentDescription = null,
                                                        tint = AccentAmber,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = movie.rating,
                                                        color = AccentAmber,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.width(1.dp))
                                            }
                                            Button(
                                                onClick = { viewModel.selectSubject(movie) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = ElectricBlue
                                                ),
                                                shape = RoundedCornerShape(20.dp),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                modifier = Modifier.heightIn(min = 36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PlayArrow,
                                                    contentDescription = "Play",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Play",
                                                    color = Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if ((isMovieBoxGenreTop || isMovieBoxPlaylist) && displayList.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                    ) {
                        AsyncImage(
                            model = com.example.util.ImageOptimizer.getOptimalUrl(displayList.first().poster, 720),
                            contentDescription = screenTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.2f), ObsidianDark)
                                    )
                                )
                        )
                        Text(
                            text = screenTitle,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 16.dp)
                        )
                    }
                }
                itemsIndexed(displayList, key = { _, m -> m.id }) { idx, movie ->
                    val rankNum = (idx + 1).toString().padStart(2, '0')
                    val badgeColor = when (idx) {
                        0 -> Color(0xFFEC4899)
                        1 -> Color(0xFFEA580C)
                        2 -> Color(0xFFF59E0B)
                        else -> Color(0xFF2563EB)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectSubject(movie) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .height(130.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianCard)
                        ) {
                            AsyncImage(
                                model = com.example.util.ImageOptimizer.getOptimalUrl(movie.poster, 360),
                                contentDescription = movie.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .background(badgeColor, RoundedCornerShape(bottomEnd = 8.dp))
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (idx < 3) "TOP\n$rankNum" else rankNum,
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = movie.name,
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!movie.rating.isNullOrBlank() && movie.rating != "0" && movie.rating != "0.0") {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = null,
                                            tint = AccentAmber,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = movie.rating,
                                            color = AccentAmber,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            if (movie.description.isNotBlank()) {
                                Text(
                                    text = movie.description,
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = { viewModel.selectSubject(movie) },
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Play",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        } else if (displayList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 100.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                if (isLoadingCatalog) {
                    CircularProgressIndicator(color = CinematicRed)
                } else {
                    Text("No titles found", color = TextSecondary, fontSize = 14.sp)
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = displayList,
                    key = { it.id }
                ) { movie ->
                    MovieGridItem(movie = movie, modifier = Modifier.fillMaxWidth()) {
                        viewModel.selectSubject(movie)
                    }
                }

                if ((isLoadingCatalog || isAppendingPage) && displayList.isNotEmpty()) {
                    item(
                        key = "anifam_catalog_loading_indicator",
                        span = { androidx.compose.foundation.lazy.grid.GridItemSpan(3) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = CinematicRed,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
            }
        }
    }
}



