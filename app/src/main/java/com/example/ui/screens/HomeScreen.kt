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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.scale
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
    onNavigateToMusic: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onNavigateToScheduled: () -> Unit = {},
    onNavigateToWhatsNew: () -> Unit = {},
    onNavigateToGenres: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToStats: () -> Unit = {},
    onNavigateToDownloader: () -> Unit = {},
    onNavigateToAiKey: () -> Unit = {},
    isKidMode: Boolean = false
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

    var selectedNollywoodChannel by remember { mutableStateOf<NollywoodChannelCardModel?>(null) }
    var popularChannels by remember { mutableStateOf<List<NollywoodChannelCardModel>>(emptyList()) }
    var videoPoolBundle by remember { mutableStateOf(com.example.data.network.VideoPoolFeedBundle()) }
    LaunchedEffect(isKidMode) {
        if (!isKidMode) {
            videoPoolBundle = runCatching {
                com.example.data.network.VideoPoolFeedService.loadCuratedFeeds()
            }.getOrDefault(com.example.data.network.VideoPoolFeedBundle())
            popularChannels = runCatching {
                NollywoodChannelDirectory.loadPopularChannels()
            }.getOrDefault(emptyList())
        }
    }

    val validSections = remember(categorySections, isKidMode) {
        val base = categorySections.filter { sec ->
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
        com.example.ui.components.KidModeFilter.filterSections(base, isKidMode)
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

        val rawBanners = if (filteredBannerItems.isNotEmpty()) {
            filteredBannerItems
        } else if (categoryMovies.isNotEmpty()) {
            categoryMovies.take(5)
        } else if (validSections.isNotEmpty()) {
            validSections.first().items.take(5)
        } else {
            emptyList()
        }
        com.example.ui.components.KidModeFilter.filterMovies(rawBanners, isKidMode)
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
    } else if (selectedNollywoodChannel != null) {
        NollywoodChannelDetailScreen(
            channel = selectedNollywoodChannel!!,
            onPlayMovieGroup = { group ->
                val ep = group.primaryEpisode
                val movie = MovieSubject(
                    id = group.groupId,
                    name = group.title,
                    poster = group.highResThumbnailUrl.ifBlank { group.fallbackThumbnailUrl },
                    backdrop = group.highResThumbnailUrl.ifBlank { group.fallbackThumbnailUrl },
                    description = group.channelName,
                    isTvShow = group.isSeries,
                    genres = listOf(if (group.isSeries) "Episode" else "Full Movie", "Nollywood"),
                    trailerUrl = ep.watchUrl
                )
                viewModel.openTrailerPlayer(movie, ep.watchUrl)
            },
            onBack = { selectedNollywoodChannel = null }
        )
    } else if (viewModel.isDashboardLoading || (viewModel.isCategoryLoading && bannerMovies.isEmpty() && validSections.isEmpty() && categoryMovies.isEmpty())) {
        DashboardShimmerScreen()
    } else {
        val homeContext = LocalContext.current
        val firebaseAuth = remember {
            try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
        }
        val firebaseUser by androidx.compose.runtime.produceState<com.google.firebase.auth.FirebaseUser?>(
            initialValue = firebaseAuth?.currentUser,
            key1 = firebaseAuth
        ) {
            if (firebaseAuth == null) return@produceState
            val listener = FirebaseAuth.AuthStateListener { a -> value = a.currentUser }
            firebaseAuth.addAuthStateListener(listener)
            awaitDispose { firebaseAuth.removeAuthStateListener(listener) }
        }
        val greetingName = remember(firebaseUser, viewModel.currentUserProfile) {
            firebaseUser?.displayName?.substringBefore(" ")?.takeIf { it.isNotBlank() }
                ?: viewModel.currentUserProfile?.nickname?.takeIf { it.isNotBlank() }
                ?: "Viewer"
        }
        val greetingAvatar = firebaseUser?.photoUrl?.toString()
            ?: viewModel.currentUserProfile?.avatar?.takeIf { it.isNotBlank() }

        val promosList by com.example.data.repository.PromoRepository.promosFlow.collectAsState()
        val dismissedPromos by com.example.data.repository.PromoRepository.dismissedKeysFlow.collectAsState()
        var activePromoModal by remember { mutableStateOf<com.example.data.model.PromoCampaign?>(null) }
        var didAutoCheckModal by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            com.example.data.repository.ProgrammeTrackerStore.ensureLoaded(homeContext)
            com.example.util.UserSignalsAndRegionManager.init(homeContext)
            com.example.util.UserSignalsAndRegionManager.refreshRegionFromWorker(homeContext)
            com.example.data.repository.PromoRepository.ensureStarted(homeContext)
        }

        val activeHeroPromos = remember(promosList, dismissedPromos) {
            promosList.filter {
                it.matchesPlacement("HERO") && !com.example.data.repository.PromoRepository.isDismissed(it, dismissedPromos)
            }
        }
        val activeBannerPromos = remember(promosList, dismissedPromos) {
            promosList.filter {
                it.matchesPlacement("BANNER") && !com.example.data.repository.PromoRepository.isDismissed(it, dismissedPromos)
            }
        }
        val activeModalPromo = remember(promosList, dismissedPromos) {
            promosList.firstOrNull {
                it.matchesPlacement("MODAL") && !com.example.data.repository.PromoRepository.isDismissed(it, dismissedPromos)
            }
        }

        LaunchedEffect(activeModalPromo?.versionKey) {
            if (!didAutoCheckModal && activeModalPromo != null && !viewModel.isPaidPremium) {
                didAutoCheckModal = true
                kotlinx.coroutines.delay(2400L)
                if (activePromoModal == null && viewModel.selectedSubject == null && !viewModel.showSubscriptionScreen) {
                    activePromoModal = activeModalPromo
                }
            }
        }

        val runPromoCta: (com.example.data.model.PromoCampaign) -> Unit = { promo ->
            com.example.ui.components.handlePromoCta(
                context = homeContext,
                promo = promo,
                onSubscription = { viewModel.showSubscriptionScreen = true },
                onLiveTv = onNavigateToLiveTv,
                onMusic = onNavigateToMusic,
                onExplore = onNavigateToSearch,
                onWatchTitleId = { titleId ->
                    val hit = (bannerMovies + categoryMovies + trending).firstOrNull { it.id == titleId }
                    if (hit != null) viewModel.selectSubject(hit) else onNavigateToSearch()
                }
            )
        }

        activePromoModal?.let { modalPromo ->
            com.example.ui.components.PromoOfferModal(
                promo = modalPromo,
                onActionClick = {
                    com.example.data.repository.PromoRepository.dismissPromo(homeContext, modalPromo)
                    activePromoModal = null
                    runPromoCta(modalPromo)
                },
                onDismiss = {
                    com.example.data.repository.PromoRepository.dismissPromo(homeContext, modalPromo)
                    activePromoModal = null
                }
            )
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

        val top10Movies = remember(trending, validSections, categoryMovies, isKidMode) {
            val base = (trending + validSections.flatMap { it.items } + categoryMovies)
                .filter { it.id.isNotBlank() && it.poster.isNotBlank() }
                .distinctBy { it.id }
            com.example.ui.components.KidModeFilter.filterMovies(base, isKidMode).take(10)
        }
        val leadSections = remember(validSections) { validSections.take(2) }
        val tailSections = remember(validSections) { validSections.drop(2) }
        val greetingLabel = remember {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            when (hour) {
                in 5..11 -> "Good morning"
                in 12..17 -> "Good afternoon"
                else -> "Good evening"
            }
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
            // 1. Unified Cinematic Hero Carousel with welcoming top-left glass badge
            if (bannerMovies.isNotEmpty()) {
                item(key = "home_hero_showcase") {
                    val heroItems = remember(bannerMovies, favorites, activeHeroPromos) {
                        val movieHeroes = bannerMovies.map { heroMovie ->
                            val optimalHeroUrl = com.example.util.ImageOptimizer.getOptimalUrl(
                                heroMovie.backdrop?.ifBlank { null } ?: heroMovie.poster,
                                1080
                            )
                            val isFav = favorites.any {
                                it.id == heroMovie.id || it.id == "moviebox_${heroMovie.id}" ||
                                    it.id.removePrefix("moviebox_") == heroMovie.id.removePrefix("moviebox_")
                            }
                            val meta = buildList {
                                heroMovie.year?.takeIf { it.isNotBlank() }?.let { add(it) }
                                heroMovie.duration?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    ?: add(if (heroMovie.isTvShow) "${heroMovie.totalSeasons}S" else "Feature")
                                add("HD")
                            }
                            com.example.ui.components.HeroShowcaseItem(
                                id = heroMovie.id,
                                title = heroMovie.name,
                                imageUrl = optimalHeroUrl,
                                badgePrefix = if (!heroMovie.rating.isNullOrBlank()) "IMDb" else "DMX",
                                badgeValue = heroMovie.rating?.takeIf { it.isNotBlank() } ?: "HD",
                                badgeColor = AccentAmber,
                                badgeFilled = true,
                                metadataItems = meta,
                                synopsis = heroMovie.description.ifBlank {
                                    heroMovie.genres.joinToString(" • ")
                                },
                                primaryLabel = "Play Now",
                                secondaryIcon = if (isFav) Icons.Rounded.Check else Icons.Rounded.Add,
                                secondaryContentDescription = if (isFav) "In Watchlist" else "Add to Watchlist",
                                onPrimaryClick = { viewModel.selectSubject(heroMovie) },
                                onSecondaryClick = { viewModel.toggleFavorite(heroMovie) },
                                onMoreClick = { viewModel.selectSubject(heroMovie) },
                                onCardClick = { viewModel.selectSubject(heroMovie) },
                                borderTint = CyanAccent
                            )
                        }
                        val promoHeroes = activeHeroPromos.take(2).mapIndexed { idx, promo ->
                            val fallbackArt = movieHeroes.getOrNull(idx)?.imageUrl
                            val accent = com.example.ui.components.parsePromoAccent(promo.accentHex, CyanAccent)
                            com.example.ui.components.HeroShowcaseItem(
                                id = "promo_${promo.id}",
                                title = promo.title,
                                imageUrl = promo.imageUrl.ifBlank { fallbackArt },
                                badgePrefix = promo.badge.uppercase(),
                                badgeValue = promo.promoCode.takeIf { it.isNotBlank() },
                                badgeColor = accent,
                                badgeFilled = true,
                                metadataItems = listOfNotNull("DMXplay Promo", promo.promoCode.takeIf { it.isNotBlank() }?.let { "Code: $it" }),
                                synopsis = promo.subtitle,
                                primaryLabel = promo.ctaLabel,
                                secondaryIcon = Icons.Rounded.LocalOffer,
                                secondaryContentDescription = "View offer details",
                                onPrimaryClick = { runPromoCta(promo) },
                                onSecondaryClick = { activePromoModal = promo },
                                onMoreClick = { activePromoModal = promo },
                                onCardClick = { activePromoModal = promo },
                                borderTint = accent,
                                isPromo = true
                            )
                        }
                        buildList {
                            movieHeroes.forEachIndexed { i, item ->
                                add(item)
                                if (i == 1 && promoHeroes.isNotEmpty()) add(promoHeroes[0])
                                if (i == 3 && promoHeroes.size > 1) add(promoHeroes[1])
                            }
                            if (movieHeroes.size < 2) addAll(promoHeroes)
                        }
                    }

                    com.example.ui.components.CinematicHeroShowcase(
                        items = heroItems,
                        heroHeight = 400.dp,
                        testTagPrefix = "home_hero",
                        topRightActions = {
                            com.example.ui.components.GlassCircleActionButton(
                                icon = Icons.Rounded.Search,
                                contentDescription = "Search",
                                onClick = onNavigateToSearch,
                                modifier = Modifier.testTag("home_search_button")
                            )
                            com.example.ui.components.GlassCircleActionButton(
                                icon = Icons.Rounded.Notifications,
                                contentDescription = "Notifications and Reminders",
                                tint = CyanAccent,
                                onClick = onNavigateToNotifications,
                                modifier = Modifier.testTag("home_notifications_button")
                            )
                        }
                    )
                }
            } else {
                item(key = "home_fallback_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("DMXplay", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            Text("$greetingLabel, $greetingName", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            com.example.ui.components.GlassCircleActionButton(
                                icon = Icons.Rounded.Search,
                                contentDescription = "Search",
                                onClick = onNavigateToSearch,
                                modifier = Modifier.testTag("home_search_button")
                            )
                            com.example.ui.components.GlassCircleActionButton(
                                icon = Icons.Rounded.Notifications,
                                contentDescription = "Notifications and Reminders",
                                tint = CyanAccent,
                                onClick = onNavigateToNotifications,
                                modifier = Modifier.testTag("home_notifications_button")
                            )
                        }
                    }
                }
            }

            // Welcoming greeting line neatly tucked below the unchanged Hero
            item(key = "home_welcome_strip") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!greetingAvatar.isNullOrBlank()) {
                        AsyncImage(
                            model = greetingAvatar,
                            contentDescription = greetingName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(CyanAccent)
                        )
                    }
                    Text(
                        text = "$greetingLabel, $greetingName",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Picked for you",
                        color = CyanAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 2. Primary Netflix-style Category Filter Row right below Greeting
            item(key = "home_category_pills") {
                val categories by viewModel.activeCategories.collectAsState()
                LaunchedEffect(categories) {
                    if (categories.isNotEmpty() && categories.none { it.first == viewModel.selectedCategoryTab }) {
                        viewModel.loadCategoryList(categories.first().first)
                    }
                }
                if (categories.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(categories) { cat ->
                            val selected = viewModel.selectedCategoryTab == cat.first
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.loadCategoryList(cat.first) },
                                label = { Text(cat.second, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricBlue,
                                    selectedLabelColor = Color.White,
                                    containerColor = Color.White.copy(alpha = 0.06f),
                                    labelColor = TextPrimary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = BorderGlow.copy(alpha = 0.45f),
                                    selectedBorderColor = CyanAccent.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            // 3. Continue Watching — High-Retention Loop directly under the fold (Netflix / Prime Video pattern)
            if (historyList.isNotEmpty()) {
                item(key = "home_continue_watching") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 10.dp)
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
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onNavigateToHistory() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_history_view_all")
                            ) {
                                Text("See all", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CyanAccent)
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(historyList.take(10), key = { "hist_${it.subjectId}" }) { h ->
                                val progress = if (h.totalTime > 0L) (h.seeTime.toFloat() / h.totalTime.toFloat()).coerceIn(0.06f, 1f) else 0.14f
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
                                    shape = RoundedCornerShape(16.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.45f)),
                                    modifier = Modifier.width(196.dp)
                                ) {
                                    Column {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                        ) {
                                            AsyncImage(
                                                model = h.poster,
                                                contentDescription = h.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.verticalGradient(
                                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                                                        )
                                                    )
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = ObsidianDark.copy(alpha = 0.72f),
                                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.65f)),
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(38.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = Color.White, modifier = Modifier.size(22.dp))
                                                }
                                            }
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .height(3.5.dp),
                                                color = CyanAccent,
                                                trackColor = Color.White.copy(alpha = 0.25f)
                                            )
                                        }
                                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                            Text(
                                                text = h.name,
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (h.isTvShow) "Resume S${h.season} • E${h.episode}" else "Resume • ${(progress * 100).toInt()}%",
                                                color = CyanAccent,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Top 10 Today (Signature Netflix Rank Carousel in Obsidian-Blue & Cyan)
            if (top10Movies.size >= 4) {
                item(key = "home_top_10_rail") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = ElectricBlue
                                ) {
                                    Text(
                                        text = "TOP 10",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.6.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = "Trending Today",
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TextPrimary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedCatalogSection = CategorySection(
                                            title = "Ranking",
                                            type = "RANKING",
                                            deepLink = "/rank/all"
                                        )
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_top10_see_all")
                            ) {
                                Text("See all", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CyanAccent)
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(top10Movies, key = { _, m -> "top10_${m.id}" }) { idx, movie ->
                                Top10RankPosterCard(
                                    rank = idx + 1,
                                    movie = movie,
                                    onClick = { viewModel.selectSubject(movie) }
                                )
                            }
                        }
                    }
                }
            }

            // 5. Featured Worlds — 16:9 Widescreen Editorial Carousel (aspect-ratio rhythm)
            if (spotlightLandscape.isNotEmpty()) {
                item(key = "home_featured_worlds") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Featured Picks",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "CURATED HD",
                                fontSize = 10.5.sp,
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
                                    shape = RoundedCornerShape(20.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .width(284.dp)
                                        .height(172.dp)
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
                                                            Color.Black.copy(alpha = 0.1f),
                                                            Color.Transparent,
                                                            ObsidianDark.copy(alpha = 0.9f)
                                                        )
                                                    )
                                                )
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                        ) {
                                            IconButton(
                                                onClick = { viewModel.toggleFavorite(movie) },
                                                modifier = Modifier.testTag("featured_fav_${movie.id}")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.45f))
                                                ) {
                                                    Icon(
                                                        imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                        contentDescription = if (isFav) "Remove from favorites" else "Add to favorites",
                                                        tint = if (isFav) Color(0xFFFF5C8A) else Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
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
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Star,
                                                        contentDescription = null,
                                                        tint = AccentAmber,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = movie.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "$it/10" } ?: "HD Ready",
                                                        color = Color.White.copy(alpha = 0.92f),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = ElectricBlue.copy(alpha = 0.92f)
                                                ) {
                                                    Text(
                                                        text = if (movie.isTvShow) "SERIES" else "FREE HD",
                                                        color = Color.White,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

            // 6. Browse by Service / OTT Platforms Row
            if (viewModel.isMovieBox) {
                item(key = "home_ott_moviebox") {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        Text(
                            text = "Browse by Studio",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        OttPlatformRow(
                            platforms = TmdbOttService.movieBoxPlatforms,
                            onPlatformClick = { platform -> selectedOttPlatform = platform }
                        )
                    }
                }
            } else if (viewModel.isCastle) {
                item(key = "home_ott_castle") {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        Text(
                            text = "Browse by Studio",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        OttPlatformRow(
                            platforms = TmdbOttService.castlePlatforms,
                            onPlatformClick = { platform -> selectedOttPlatform = platform }
                        )
                    }
                }
            }

            // 7. Lead Editorial Catalog Shelves (first 2 shelves immediately accessible)
            if (validSections.size > 1) {
                leadSections.forEachIndexed { index, section ->
                    item(key = "lead_sec_${index}_${section.title}") {
                        HomeSectionShelf(
                            section = section,
                            homeContext = homeContext,
                            onSelectMovie = { viewModel.selectSubject(it) },
                            onSeeAll = { selectedCatalogSection = section }
                        )
                    }
                }
            }

            // 7b. YouTube Featured Picks Mixed into Genres (Music Videos, Nollywood, Trailers, Shorts)
            if (!isKidMode && videoPoolBundle.shorts.isNotEmpty()) {
                item(key = "home_yt_shorts") {
                    HomeShortsShelf(shorts = videoPoolBundle.shorts)
                }
            }
            if (!isKidMode && videoPoolBundle.musicVideos.isNotEmpty()) {
                item(key = "home_yt_music_videos") {
                    HomeFeaturedYouTubeShelf(
                        title = "Trending Music Videos",
                        badgeLabel = "MUSIC CARD",
                        items = videoPoolBundle.musicVideos,
                        isMusicCardDestination = true,
                        onItemClick = { item ->
                            com.example.util.MediaSourceRouter.openMusicCard(
                                item = item,
                                playlistLabel = "Trending Music Videos",
                                relatedItems = videoPoolBundle.musicVideos
                            )
                        }
                    )
                }
            }
            if (!isKidMode && popularChannels.isNotEmpty()) {
                item(key = "home_popular_nollywood_channels") {
                    HomePopularChannelsShelf(
                        channels = popularChannels,
                        onChannelClick = { ch -> selectedNollywoodChannel = ch }
                    )
                }
            }
            if (!isKidMode && videoPoolBundle.upcomingTrailers.isNotEmpty()) {
                item(key = "home_yt_upcoming_trailers") {
                    HomeLinkedTrailersShelf(
                        title = "Upcoming Release Trailers",
                        badgeLabel = "COMING SOON",
                        trailers = videoPoolBundle.upcomingTrailers,
                        onOpenMovieCard = { card -> viewModel.selectSubject(card.movieSubject) }
                    )
                }
            }

            // 8. Clean 4-pill Quick Actions Row (replaces 7 stacked top pills!)
            item(key = "home_quick_hub_actions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = onNavigateToLiveTv,
                            shape = RoundedCornerShape(18.dp),
                            color = SapphireElevated,
                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Live TV", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            onClick = onNavigateToAi,
                            shape = RoundedCornerShape(18.dp),
                            color = ElectricBlue.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("DMX AI Guide", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item { HomeHubShortcutPill("Genres", "home_genres_button", onNavigateToGenres) }
                        item { HomeHubShortcutPill("What's New", "home_whats_new_button", onNavigateToWhatsNew) }
                        item { HomeHubShortcutPill("Scheduled", "home_scheduled_button", onNavigateToScheduled) }
                        item { HomeHubShortcutPill("Playlists", "home_playlists_button", onNavigateToPlaylists) }
                        item { HomeHubShortcutPill("My Stats", "home_stats_button", onNavigateToStats) }
                    }
                }
            }

            // 9. Your Watchlist (Conditional Favourites row)
            if (favorites.isNotEmpty()) {
                item(key = "home_watchlist_row") {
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
                                text = "My Watchlist",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onNavigateToWatchlist() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("home_favorites_view_all")
                            ) {
                                Text("See all", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = CyanAccent)
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                            }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(favorites.take(10), key = { "fav_${it.id}" }) { fav ->
                                val subj = MovieSubject(
                                    id = fav.id,
                                    name = fav.name,
                                    poster = fav.poster,
                                    isTvShow = fav.isTvShow,
                                    rating = fav.rating
                                )
                                MovieGridItem(movie = subj, showRating = true) {
                                    viewModel.selectSubject(subj)
                                }
                            }
                        }
                    }
                }
            }

            // 10. Official Nollywood YouTube Cinema Shelf
            item(key = "home_nollywood_shelf") {
                NollywoodHomeShelf(
                    onWatchEpisode = { ep ->
                        val subject = MovieSubject(
                            id = "nolly_${ep.videoId}",
                            name = ep.rawTitle,
                            poster = ep.fallbackThumbnailUrl,
                            backdrop = ep.highResThumbnailUrl,
                            description = ep.channelName,
                            isTvShow = false,
                            trailerUrl = ep.watchUrl
                        )
                        viewModel.openTrailerPlayer(subject, ep.watchUrl)
                    },
                    onOpenAiKeyPage = onNavigateToAiKey,
                    onOpenRanking = {
                        selectedCatalogSection = CategorySection(
                            title = "Ranking",
                            type = "RANKING",
                            deepLink = "/rank/all?category=nollywood"
                        )
                    }
                )
            }

            // 11. Dismissible In-App Promo Banner + Cards (tucked below core catalog!)
            if (activeBannerPromos.isNotEmpty()) {
                item(key = "home_dismissible_promo_banner") {
                    val topBanner = activeBannerPromos.first()
                    com.example.ui.components.DismissiblePromoBanner(
                        promo = topBanner,
                        onActionClick = { activePromoModal = topBanner },
                        onDismiss = {
                            com.example.data.repository.PromoRepository.dismissPromo(homeContext, topBanner)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                if (activeBannerPromos.size > 1) {
                    item(key = "home_promo_cards_strip") {
                        com.example.ui.components.PromoCardsStrip(
                            promos = activeBannerPromos.drop(1),
                            onPromoClick = { promo -> activePromoModal = promo }
                        )
                    }
                }
            }

            // 12. Remaining Catalog Shelves (or grid fallback) mixed with YouTube Featured Picks
            if (validSections.size > 1) {
                tailSections.forEachIndexed { index, section ->
                    item(key = "tail_sec_${index}_${section.title}") {
                        HomeSectionShelf(
                            section = section,
                            homeContext = homeContext,
                            onSelectMovie = { viewModel.selectSubject(it) },
                            onSeeAll = { selectedCatalogSection = section }
                        )
                    }
                    if (!isKidMode && index == 0 && videoPoolBundle.nollywood.isNotEmpty()) {
                        item(key = "home_yt_nollywood") {
                            HomeFeaturedYouTubeShelf(
                                title = "Nollywood Movies",
                                badgeLabel = "FULL MOVIES",
                                items = videoPoolBundle.nollywood,
                                isMusicCardDestination = false,
                                onItemClick = { item ->
                                    viewModel.selectSubject(com.example.util.MediaSourceRouter.toMovieSubject(item))
                                }
                            )
                        }
                    }
                    if (!isKidMode && index == 1 && videoPoolBundle.mixtapes.isNotEmpty()) {
                        item(key = "home_yt_mixtapes") {
                            HomeFeaturedYouTubeShelf(
                                title = "Mixtapes & Non-Stops",
                                badgeLabel = "AUDIO / VIDEO",
                                items = videoPoolBundle.mixtapes,
                                isMusicCardDestination = true,
                                onItemClick = { item ->
                                    com.example.util.MediaSourceRouter.openMusicCard(
                                        item = item,
                                        playlistLabel = "Mixtapes & Non-Stops",
                                        relatedItems = videoPoolBundle.mixtapes
                                    )
                                }
                            )
                        }
                    }
                    if (!isKidMode && index == 2 && videoPoolBundle.hittingTrailers.isNotEmpty()) {
                        item(key = "home_yt_hitting_trailers") {
                            HomeLinkedTrailersShelf(
                                title = "Hitting Trailers",
                                badgeLabel = "TRENDING",
                                trailers = videoPoolBundle.hittingTrailers,
                                onOpenMovieCard = { card -> viewModel.selectSubject(card.movieSubject) }
                            )
                        }
                    }
                }
                if (!isKidMode && videoPoolBundle.comedy.isNotEmpty()) {
                    item(key = "home_yt_comedy") {
                        HomeFeaturedYouTubeShelf(
                            title = "Comedy",
                            badgeLabel = "VIDEO POOL",
                            items = videoPoolBundle.comedy,
                            isMusicCardDestination = false,
                            onItemClick = { item ->
                                viewModel.openTrailerPlayer(
                                    com.example.util.MediaSourceRouter.toMovieSubject(item),
                                    item.url
                                )
                            }
                        )
                    }
                }
                if (!isKidMode && videoPoolBundle.sports.isNotEmpty()) {
                    item(key = "home_yt_sports") {
                        HomeFeaturedYouTubeShelf(
                            title = "Sports",
                            badgeLabel = "HIGHLIGHTS",
                            items = videoPoolBundle.sports,
                            isMusicCardDestination = false,
                            onItemClick = { item ->
                                viewModel.openTrailerPlayer(
                                    com.example.util.MediaSourceRouter.toMovieSubject(item),
                                    item.url
                                )
                            }
                        )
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
                            CircularProgressIndicator(color = CinematicRed, modifier = Modifier.size(36.dp))
                        }
                    }
                } else {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 60.dp, bottom = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.WifiOff, contentDescription = "Connection issue", tint = TextSecondary, modifier = Modifier.size(54.dp))
                                Spacer(modifier = Modifier.height(14.dp))
                                Text("Unable to load feed", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Check network or switch provider in Settings", color = TextSecondary, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { viewModel.refreshAllTabs(forceNetwork = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Retry", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 13. Trending Actors circular portrait rail
            item(key = "home_trending_actors_row") {
                val trendingActors = remember(trending, categorySections) {
                    val liveAvatars = linkedMapOf<String, String>()
                    val allMovies = trending + categorySections.flatMap { it.items }
                    allMovies.forEach { m ->
                        m.cast.forEach { c ->
                            if (c.name.isNotBlank() && c.avatar.isNotBlank() && !liveAvatars.containsKey(c.name.lowercase())) {
                                liveAvatars[c.name.lowercase()] = c.avatar
                            }
                        }
                    }
                    com.example.ui.components.DiscoveryCatalog.TRENDING_ACTORS.map { person ->
                        val live = liveAvatars[person.name.lowercase()].orEmpty()
                        if (live.isNotBlank()) person.copy(imageUrl = live) else person
                    }
                }
                com.example.ui.components.TrendingPeopleRow(
                    title = "Trending Actors",
                    items = trendingActors,
                    isMusic = false,
                    testTagPrefix = "trending_actor",
                    onSelectPerson = { actor ->
                        viewModel.searchMovies(actor.name, immediate = true)
                        onNavigateToSearch()
                    }
                )
            }

            // 14. Music Hub & Custom Playlists
            item(key = "home_music_and_playlists") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onNavigateToMusic,
                        shape = RoundedCornerShape(22.dp),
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
                                Text("Music Hub & Link Import", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    "YouTube Music tracks, local audio, synced lyrics & 10-band EQ",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Surface(shape = CircleShape, color = ElectricBlue, modifier = Modifier.size(48.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(com.example.ui.icons.SmoothIcons.Play, contentDescription = "Open Music", tint = Color.White, modifier = Modifier.size(22.dp))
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
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Create", color = CyanAccent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (playlists.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(playlists, key = { it.id }) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.5f)),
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

            // 15. Deep Discovery Explorer (Genres, Moods, Decades, Regional — moved neatly below content)
            item(key = "home_expanded_discovery_rails") {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp)) {
                    com.example.ui.components.DiscoveryFilterRail(
                        title = if (isKidMode) "Kid-Safe Genres" else "Browse All Genres",
                        chips = com.example.ui.components.KidModeFilter.movieGenres(isKidMode),
                        testTagPrefix = "home_genre_chip",
                        onSelectChip = { genre ->
                            viewModel.searchMovies(genre, immediate = true)
                            onNavigateToSearch()
                        }
                    )
                    com.example.ui.components.DiscoveryFilterRail(
                        title = "Moods & Vibes",
                        chips = com.example.ui.components.KidModeFilter.moods(isKidMode),
                        testTagPrefix = "home_mood_chip",
                        onSelectChip = { mood ->
                            val q = when (mood) {
                                "Feel-Good" -> "comedy family"
                                "Weekend Binge" -> "top series"
                                "Mind-Bending" -> "sci-fi mystery"
                                "Adrenaline Rush" -> "action"
                                "Heartwarming" -> "family drama"
                                "Epic Adventure" -> "adventure fantasy"
                                "Laugh Out Loud" -> "comedy"
                                "Late Night Chill" -> "romance drama"
                                "Bedtime Stories" -> "animation kids"
                                "Science & Wonder" -> "documentary family"
                                else -> mood
                            }
                            viewModel.searchMovies(q, immediate = true)
                            onNavigateToSearch()
                        }
                    )
                    com.example.ui.components.DiscoveryFilterRail(
                        title = "By Decade",
                        chips = com.example.ui.components.DiscoveryCatalog.DECADE_CHIPS,
                        testTagPrefix = "home_decade_chip",
                        onSelectChip = { decade ->
                            val q = when (decade) {
                                "2020s" -> "2024"
                                "2010s" -> "2016"
                                "2000s" -> "2006"
                                "1990s" -> "1997"
                                else -> "classic"
                            }
                            viewModel.searchMovies(q, immediate = true)
                            onNavigateToSearch()
                        }
                    )
                    com.example.ui.components.DiscoveryFilterRail(
                        title = "Regional Spotlight",
                        chips = com.example.ui.components.DiscoveryCatalog.REGIONAL_CHIPS,
                        testTagPrefix = "home_region_chip",
                        onSelectChip = { region ->
                            viewModel.searchMovies(region, immediate = true)
                            onNavigateToSearch()
                        }
                    )
                }
            }

            // 16. Subtle AI Key Setup Banner + Ad Slot
            item(key = "home_ai_key_banner") {
                AiKeySetupBanner(
                    onOpenKeyPage = onNavigateToAiKey,
                    onDismiss = { com.example.ai.UnifiedAiService.dismissBanner(homeContext) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            item(key = "home_admob_banner") {
                AdMobBannerView(
                    isPremium = viewModel.isPaidPremium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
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
private fun HomeSectionShelf(
    section: CategorySection,
    homeContext: android.content.Context,
    onSelectMovie: (MovieSubject) -> Unit,
    onSeeAll: () -> Unit
) {
    val rankedItems = remember(section.items) {
        com.example.util.UserSignalsAndRegionManager.rankForYou(homeContext, section.items)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = section.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("see_all_${section.title}")
            ) {
                Text(
                    text = "See all",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CyanAccent
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "See all ${section.title}",
                    tint = CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(rankedItems, key = { "${section.title}_${it.id}" }) { movie ->
                MovieGridItem(movie = movie, showRating = true) {
                    onSelectMovie(movie)
                }
            }
            item(key = "view_all_${section.title}") {
                Surface(
                    onClick = onSeeAll,
                    shape = UnifiedPosterShape,
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(116.dp)
                        .height(174.dp)
                        .testTag("view_all_card_${section.title}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        ElectricBlue.copy(alpha = 0.14f),
                                        ObsidianCard
                                    )
                                )
                            )
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = ElectricBlue.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.5f)),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "View all ${section.title}",
                                    tint = CyanAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "View All",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${section.items.size}+ titles",
                            color = TextSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Top10RankPosterCard(
    rank: Int,
    movie: MovieSubject,
    onClick: () -> Unit
) {
    val posterUrl = remember(movie.poster) {
        com.example.util.ImageOptimizer.getOptimalUrl(movie.poster, 400)
    }

    Box(
        modifier = Modifier
            .width(148.dp)
            .height(182.dp)
            .clip(UnifiedPosterShape)
            .clickable(onClick = onClick)
            .testTag("top10_card_$rank")
    ) {
        // Poster shifted right so the bold rank numeral overlaps its bottom-left edge
        Surface(
            shape = UnifiedPosterShape,
            color = ObsidianCard,
            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(116.dp)
                .height(174.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = movie.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Transparent,
                                    ObsidianDark.copy(alpha = 0.85f)
                                )
                            )
                        )
                )
                val badgeLabel = movie.rating?.takeIf { it.isNotBlank() && it != "0" }
                if (badgeLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = ObsidianDark.copy(alpha = 0.78f),
                        border = BorderStroke(0.8.dp, CyanAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = AccentAmber,
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = badgeLabel,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = movie.name,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, bottom = 7.dp)
                )
            }
        }

        // Stylized Netflix-inspired rank numeral in DMXplay obsidian-blue & cyan
        val rankStyle = androidx.compose.ui.text.TextStyle(
            fontSize = if (rank >= 10) 64.sp else 78.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-4).sp,
            lineHeight = 70.sp
        )
        Text(
            text = rank.toString(),
            style = rankStyle.copy(
                color = ObsidianDark,
                drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 10f,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round
                )
            ),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = if (rank >= 10) (-4).dp else 0.dp, y = 4.dp)
        )
        Text(
            text = rank.toString(),
            style = rankStyle.copy(
                brush = Brush.verticalGradient(
                    listOf(
                        CyanAccent,
                        ElectricBlue,
                        ObsidianDark
                    )
                )
            ),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = if (rank >= 10) (-4).dp else 0.dp, y = 4.dp)
        )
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

    val curatedRankingCategories = remember {
        listOf(
            RankingCategory("Popular", "popular"),
            RankingCategory("TOP 100", "top_100"),
            RankingCategory("Nollywood", "nollywood"),
            RankingCategory("Anime", "anime"),
            RankingCategory("K-Drama", "k_drama"),
            RankingCategory("Black Drama", "black_drama"),
            RankingCategory("SA Drama", "sa_drama"),
            RankingCategory("C-Drama", "c_drama"),
            RankingCategory("Thai-Drama", "thai_drama"),
            RankingCategory("New", "new"),
            RankingCategory("Returning", "returning"),
            RankingCategory("Action", "action"),
            RankingCategory("Fantasy", "fantasy"),
            RankingCategory("Sci-Fi", "sci_fi"),
            RankingCategory("Superhero", "superhero"),
            RankingCategory("Romance", "romance"),
            RankingCategory("Comedy", "comedy"),
            RankingCategory("Period", "period"),
            RankingCategory("Teen Romance", "teen_romance")
        )
    }

    val effectiveRankingCategories = remember(rankingCategories, curatedRankingCategories) {
        if (rankingCategories.isEmpty()) curatedRankingCategories
        else {
            val seen = rankingCategories.map { it.name.lowercase() }.toSet()
            rankingCategories + curatedRankingCategories.filterNot { seen.contains(it.name.lowercase()) }
        }
    }

    val rankingContext = LocalContext.current
    val likedIds by com.example.firebase.SocialEngagementRepository.likedIds.collectAsStateWithLifecycle()
    val likeCounts by com.example.firebase.SocialEngagementRepository.likeCounts.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        com.example.firebase.SocialEngagementRepository.ensureLoaded(rankingContext)
    }

    val loadRankingCategory: (RankingCategory) -> Unit = { cat ->
        selectedRankingCatType = cat.type
        coroutineScope.launch {
            isLoadingCatalog = true
            try {
                if (cat.type.equals("nollywood", ignoreCase = true)) {
                    val groups = com.example.data.network.NollywoodYouTubeService.fetchNollywoodGroups()
                    catalogItems = groups.map { grp ->
                        val ep = grp.primaryEpisode
                        MovieSubject(
                            id = "nolly_${ep.videoId}",
                            name = grp.title,
                            poster = ep.fallbackThumbnailUrl,
                            backdrop = ep.highResThumbnailUrl,
                            description = ep.channelName,
                            genres = listOf("Nollywood", if (grp.isSeries) "Series" else "Movie"),
                            dubs = listOf("ENG"),
                            isTvShow = grp.isSeries,
                            trailerUrl = ep.watchUrl
                        )
                    }
                } else {
                    val hasBackendCat = rankingCategories.any { it.type == cat.type }
                    if (hasBackendCat && section != null) {
                        val (items, _) = viewModel.getRankingListWithCategoriesForSection(section, cat.type)
                        catalogItems = items
                    } else {
                        val searchQuery = when (cat.type) {
                            "popular" -> "popular movies 2025"
                            "top_100" -> "top rated movies"
                            "k_drama" -> "korean drama"
                            "black_drama" -> "black drama movie"
                            "sa_drama" -> "south african drama"
                            "c_drama" -> "chinese drama"
                            "thai_drama" -> "thai drama"
                            "new" -> "new release 2025"
                            "returning" -> "season 2 series"
                            "sci_fi" -> "sci fi movie"
                            "teen_romance" -> "teen romance"
                            "period" -> "period drama"
                            else -> cat.name
                        }
                        val fetched = viewModel.searchCatalogDirect(searchQuery)
                        catalogItems = fetched.ifEmpty { section?.items.orEmpty() }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        }
    }

    LaunchedEffect(section) {
        currentPage = 1
        canLoadMore = true
        val dl = section?.deepLink.orEmpty()
        val startCategory = when {
            dl.contains("category=") -> dl.substringAfter("category=").substringBefore("&")
            dl.contains("categoryType=") -> dl.substringAfter("categoryType=").substringBefore("&")
            else -> null
        }

        if (isAniFamBrowse && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getAniFamBrowseForSection(section, page = 1)
                if (fullList.isNotEmpty()) {
                    catalogItems = fullList
                    if (fullList.size < 10) canLoadMore = false
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        } else if (startCategory.equals("nollywood", ignoreCase = true)) {
            selectedRankingCatType = "nollywood"
            loadRankingCategory(RankingCategory("Nollywood", "nollywood"))
        } else if (isMovieBoxPlaylist && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getPlaylistContentForSection(section)
                if (fullList.isNotEmpty()) catalogItems = fullList
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        } else if (isMovieBoxGenreTop && section != null) {
            isLoadingCatalog = true
            try {
                val fullList = viewModel.getGenreTopForSection(section)
                if (fullList.isNotEmpty()) catalogItems = fullList
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                isLoadingCatalog = false
            }
        } else if (isMovieBoxRanking && section != null) {
            isLoadingCatalog = true
            try {
                val (fullList, cats) = viewModel.getRankingListWithCategoriesForSection(section)
                if (fullList.isNotEmpty()) catalogItems = fullList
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
        } else {
            if (selectedRankingCatType.isNullOrBlank()) {
                selectedRankingCatType = "popular"
            }
            if (!section?.items.isNullOrEmpty()) {
                catalogItems = section?.items.orEmpty()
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
                        if (moreItems.size < 10) canLoadMore = false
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

    val screenTitle = section?.title?.ifBlank { "Ranking" } ?: "Ranking"
    val useSplitRanking = !isAniFamBrowse

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .testTag("ranking_catalog_screen")
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("ranking_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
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
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isLoadingCatalog || isAppendingPage) {
                Spacer(modifier = Modifier.width(10.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = CyanAccent,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
        }

        // Split-pane MovieBox-style Ranking layout in DMXplay obsidian-blue + cyan/gold accents
        if (useSplitRanking) {
            val activeCatType = selectedRankingCatType ?: effectiveRankingCategories.first().type
            val activeCatName = effectiveRankingCategories.firstOrNull { it.type == activeCatType }?.name ?: screenTitle
            Row(modifier = Modifier.fillMaxSize()) {
                // Left category sidebar rail
                LazyColumn(
                    modifier = Modifier
                        .width(108.dp)
                        .fillMaxHeight()
                        .background(ObsidianCard),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(effectiveRankingCategories, key = { it.type }) { cat ->
                        val isSelected = cat.type == activeCatType
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(if (isSelected) ObsidianDark else Color.Transparent)
                                .clickable {
                                    if (cat.type != activeCatType) {
                                        loadRankingCategory(cat)
                                    }
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                                .testTag("ranking_cat_${cat.type}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .background(
                                        if (isSelected) CyanAccent else Color.Transparent,
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = cat.name,
                                color = if (isSelected) CyanAccent else TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = activeCatName,
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (displayList.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = SapphireElevated,
                                border = BorderStroke(1.dp, BorderGlow)
                            ) {
                                Text(
                                    text = "${displayList.size} titles",
                                    color = CyanAccent,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (isLoadingCatalog && displayList.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = CyanAccent)
                        }
                    } else if (displayList.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("No titles found for $activeCatName", color = TextSecondary, fontSize = 14.sp)
                                OutlinedButton(
                                    onClick = {
                                        loadRankingCategory(RankingCategory(activeCatName, activeCatType))
                                    },
                                    border = BorderStroke(1.dp, CyanAccent),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Retry", color = CyanAccent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(displayList, key = { _, m -> m.id }) { idx, movie ->
                                val rankNum = (idx + 1).toString().padStart(2, '0')
                                val badgeColor = when (idx) {
                                    0 -> Color(0xFFEC4899) // TOP 01 magenta
                                    1 -> Color(0xFFEA580C) // TOP 02 orange
                                    2 -> Color(0xFFF59E0B) // TOP 03 gold
                                    else -> ElectricBlue
                                }
                                val isNollyItem = movie.id.startsWith("nolly_") && movie.trailerUrl.contains("youtube", ignoreCase = true)
                                val likeKey = com.example.firebase.SocialEngagementRepository.sanitizeDocId(movie.id)
                                val isLiked = likedIds.contains(likeKey)
                                val likeCount = likeCounts[likeKey] ?: 0L
                                LaunchedEffect(likeKey) {
                                    com.example.firebase.SocialEngagementRepository.observeLikeCount(rankingContext, likeKey)
                                }
                                val heartScale by animateFloatAsState(
                                    targetValue = if (isLiked) 1.2f else 1.0f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "rank_heart_$likeKey"
                                )
                                val onPlayMovie: () -> Unit = {
                                    if (isNollyItem) {
                                        viewModel.openTrailerPlayer(movie, movie.trailerUrl)
                                    } else {
                                        viewModel.selectSubject(movie)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ObsidianCard,
                                    border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = onPlayMovie)
                                        .testTag("ranking_item_${movie.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(84.dp)
                                                .height(116.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(SapphireElevated)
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
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 116.dp),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = movie.name,
                                                    color = TextPrimary,
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val pillLabel = if (isNollyItem) {
                                                        movie.description.ifBlank { "Nollywood" }
                                                    } else {
                                                        movie.dubs.firstOrNull()?.take(10)
                                                            ?: movie.genres.firstOrNull()?.take(12)
                                                            ?: movie.year.orEmpty()
                                                    }
                                                    if (pillLabel.isNotBlank()) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = SapphireElevated,
                                                            border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.6f))
                                                        ) {
                                                            Text(
                                                                text = pillLabel,
                                                                color = CyanAccent,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                    if (!movie.rating.isNullOrBlank() && movie.rating != "0" && movie.rating != "0.0") {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Star,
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
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Inline TikTok-style Like heart + live count
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable {
                                                            coroutineScope.launch {
                                                                com.example.firebase.SocialEngagementRepository.toggleLike(
                                                                    context = rankingContext,
                                                                    rawContentId = movie.id,
                                                                    title = movie.name,
                                                                    channelName = if (isNollyItem) movie.description else "",
                                                                    contentType = if (movie.isTvShow) "series" else "movie"
                                                                )
                                                            }
                                                        }
                                                        .padding(horizontal = 4.dp, vertical = 6.dp)
                                                        .testTag("ranking_like_${movie.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                        contentDescription = if (isLiked) "Unlike ${movie.name}" else "Like ${movie.name}",
                                                        tint = if (isLiked) Color(0xFFFF3B6B) else TextSecondary,
                                                        modifier = Modifier
                                                            .size(18.dp)
                                                            .scale(heartScale)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = com.example.firebase.SocialEngagementRepository.formatCompactCount(likeCount),
                                                        color = if (isLiked) Color(0xFFFF3B6B) else TextSecondary,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Button(
                                                    onClick = onPlayMovie,
                                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                                                    shape = RoundedCornerShape(50),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("ranking_play_${movie.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = com.example.ui.icons.SmoothIcons.Play,
                                                        contentDescription = "Play ${movie.name}",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "Play",
                                                        color = Color.White,
                                                        fontSize = 12.5.sp,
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
                                            imageVector = Icons.Rounded.Star,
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
                                    imageVector = com.example.ui.icons.SmoothIcons.Play,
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

@Composable
private fun HomeHubShortcutPill(
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = GlassPillSurface,
        border = BorderStroke(1.dp, BorderGlow.copy(alpha = 0.65f)),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = CyanAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

