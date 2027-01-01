package com.example.ui.screens

import android.app.Activity
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdMobManager
import com.example.data.local.PaymentRecordEntity
import com.example.data.repository.PaymentMethod
import com.example.data.repository.RewardRedeemTier
import com.example.data.repository.RewardsRepository
import com.example.data.repository.SubscriptionPlan
import com.example.data.repository.SubscriptionPlans
import com.example.data.repository.WatchMilestone
import com.example.ui.theme.BorderGlow
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.SapphireElevated
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RewardGold = Color(0xFFF5B935)
private val RewardGoldDeep = Color(0xFFD97706)
private val RewardGoldSurface = Color(0xFF1A2236)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val activePlan = viewModel.currentSubscription
    val isPaidPremium = viewModel.isPaidPremium
    val localAccount = viewModel.currentLocalAccount
    val payments = viewModel.paymentHistory
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wallet by RewardsRepository.wallet.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        RewardsRepository.ensureLoaded(context)
    }

    val isEffectivePremium = isPaidPremium || wallet.hasActiveRewardPremium

    val activity = remember(context) {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) break
            ctx = ctx.baseContext
        }
        ctx as? Activity
    }

    var selectedPlanId by remember { mutableStateOf(SubscriptionPlans.MONTHLY_ID) }
    var selectedMethod by remember { mutableStateOf(PaymentMethod.JJUMA) }
    var phoneNumber by remember { mutableStateOf("") }
    var checkoutEmail by remember { mutableStateOf("") }
    var pendingTransactionId by remember { mutableStateOf<String?>(null) }
    var referenceCode by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showSandboxPreviewButton by remember { mutableStateOf(false) }
    var isError by remember { mutableStateOf(false) }

    var showPromoDialog by remember { mutableStateOf(false) }
    var promoInput by remember { mutableStateOf("") }
    var promoFeedback by remember { mutableStateOf<String?>(null) }
    var promoIsError by remember { mutableStateOf(false) }

    var showAuthForm by remember { mutableStateOf(false) }
    var isSignUpMode by remember { mutableStateOf(true) }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val todayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val checkedInToday = wallet.lastCheckInDate == todayKey

    LaunchedEffect(viewModel.paymentStatusMessage) {
        if (!viewModel.paymentStatusMessage.isNullOrBlank()) {
            statusMessage = viewModel.paymentStatusMessage
        }
    }

    Scaffold(
        containerColor = ObsidianDark,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = RewardGold, modifier = Modifier.size(22.dp))
                        Text(
                            text = "Premium & Rewards",
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("subscription_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            promoInput = ""
                            promoFeedback = null
                            promoIsError = false
                            showPromoDialog = true
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("promo_code_button")
                    ) {
                        Icon(Icons.Default.ConfirmationNumber, contentDescription = null, tint = RewardGold, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Promo Code", color = RewardGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianDark)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 600.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp)
        ) {
            // Obsidian-blue + warm gold hero banner with Star Points balance
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.2.dp, RewardGold.copy(alpha = 0.65f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0E234A), Color(0xFF0B1730), Color(0xFF282112))
                                )
                            )
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .background(RewardGold.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isEffectivePremium) Icons.Default.Verified else Icons.Default.WorkspacePremium,
                                            contentDescription = "Membership status",
                                            tint = RewardGold,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = when {
                                                isPaidPremium -> activePlan?.planName ?: "Premium Active"
                                                wallet.hasActiveRewardPremium -> "Reward Premium Active"
                                                else -> localAccount?.displayName ?: "DMXplay Member"
                                            },
                                            color = TextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = when {
                                                isPaidPremium && activePlan?.isLifetime == true -> "Lifetime ad-free access"
                                                isPaidPremium -> "Active until ${activePlan?.expiresAt?.let { formatDate(it) }.orEmpty()}"
                                                wallet.hasActiveRewardPremium -> "${wallet.rewardPremiumDaysLeft} reward day${if (wallet.rewardPremiumDaysLeft == 1) "" else "s"} left"
                                                else -> "Earn points daily for free ad-free Premium"
                                            },
                                            color = RewardGold.copy(alpha = 0.92f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                // Golden Star Points Balance Pill
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = RewardGold.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, RewardGold.copy(alpha = 0.85f)),
                                    modifier = Modifier.testTag("rewards_points_badge")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = "Star points",
                                            tint = RewardGold,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${wallet.points} pts",
                                            color = RewardGold,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = RewardGold.copy(alpha = 0.2f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                BenefitBadge(icon = Icons.Default.Shield, label = "Ad-Free")
                                BenefitBadge(icon = Icons.Default.Hd, label = "HD & 4K")
                                BenefitBadge(icon = Icons.Default.Lock, label = "All Providers")
                            }
                        }
                    }
                }
            }

            // Redeem Premium with Star Points (3-column cards)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Redeem with Points",
                        color = TextPrimary,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "No card needed",
                        color = RewardGold,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RewardsRepository.REDEEM_TIERS.forEach { tier ->
                        RedeemTierCard(
                            tier = tier,
                            currentPoints = wallet.points,
                            onRedeem = {
                                scope.launch {
                                    val res = RewardsRepository.redeemTier(context, tier)
                                    Toast.makeText(
                                        context,
                                        res.getOrElse { it.message ?: "Unable to redeem" },
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Complete tasks to get points
            item {
                Text(
                    text = "Complete tasks to get points",
                    color = TextPrimary,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            // 7-Day Daily Check-In Grid
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RewardGoldSurface,
                    border = BorderStroke(1.dp, BorderGlow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.CalendarToday, contentDescription = null, tint = RewardGold, modifier = Modifier.size(18.dp))
                                Column {
                                    Text("Daily Check-In", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                    Text(
                                        text = "Streak: ${wallet.checkInStreak}/7 days • Day 7 unlocks +1 day Premium",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        val res = RewardsRepository.claimDailyCheckIn(context)
                                        Toast.makeText(
                                            context,
                                            res.getOrElse { it.message ?: "Already checked in" },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                enabled = !checkedInToday,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RewardGold,
                                    contentColor = ObsidianDark,
                                    disabledContainerColor = SurfaceVariantDark,
                                    disabledContentColor = TextSecondary
                                ),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("rewards_checkin_button")
                            ) {
                                Text(
                                    text = if (checkedInToday) "Done" else "Check in",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (day in 1..7) {
                                val claimed = day <= wallet.checkInStreak
                                val isNext = !checkedInToday && (
                                    (wallet.checkInStreak < 7 && day == wallet.checkInStreak + 1) ||
                                        (wallet.checkInStreak >= 7 && day == 1)
                                    )
                                val isDay7 = day == 7
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = when {
                                        claimed -> RewardGold.copy(alpha = 0.22f)
                                        isNext -> ElectricBlue.copy(alpha = 0.35f)
                                        else -> ObsidianCard
                                    },
                                    border = BorderStroke(
                                        width = if (isNext || isDay7) 1.2.dp else 1.dp,
                                        color = when {
                                            claimed -> RewardGold
                                            isNext -> CyanAccent
                                            isDay7 -> RewardGold.copy(alpha = 0.5f)
                                            else -> BorderGlow.copy(alpha = 0.5f)
                                        }
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "D$day",
                                            color = if (claimed) RewardGold else TextSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Icon(
                                            imageVector = when {
                                                claimed -> Icons.Filled.CheckCircle
                                                isDay7 -> Icons.Filled.CardGiftcard
                                                else -> Icons.Filled.Star
                                            },
                                            contentDescription = "Day $day reward",
                                            tint = if (claimed || isDay7) RewardGold else TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isDay7) "1d" else "+2",
                                            color = if (claimed || isDay7) RewardGold else TextPrimary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Watch & Earn milestones (30 / 60 / 90 / 120 mins)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RewardGoldSurface,
                    border = BorderStroke(1.dp, BorderGlow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.PlayCircle, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                Text("Watch & Earn", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                            }
                            Text(
                                text = "${wallet.watchMinutesToday} min watched today",
                                color = CyanAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        RewardsRepository.WATCH_MILESTONES.forEach { milestone ->
                            WatchMilestoneRow(
                                milestone = milestone,
                                currentMinutes = wallet.watchMinutesToday,
                                isClaimed = wallet.claimedMilestones.contains(milestone.minutes),
                                onClaim = {
                                    scope.launch {
                                        val res = RewardsRepository.claimWatchMilestone(context, milestone)
                                        Toast.makeText(
                                            context,
                                            res.getOrElse { it.message ?: "Keep watching to unlock" },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Do & Get: Watch Rewarded Ad (+1 pt) — NO mini-game task
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = RewardGoldSurface,
                    border = BorderStroke(1.dp, RewardGold.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(RewardGold.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SmartDisplay, contentDescription = null, tint = RewardGold, modifier = Modifier.size(24.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Watch a short ad", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = "+1 pt per ad • ${wallet.adRewardsToday}/10 used today",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        Button(
                            onClick = {
                                val act = activity
                                if (act == null) {
                                    Toast.makeText(context, "Unable to open ad right now.", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                AdMobManager.showRewardedAd(
                                    activity = act,
                                    onRewardEarned = {
                                        scope.launch {
                                            val res = RewardsRepository.grantAdReward(context)
                                            Toast.makeText(
                                                context,
                                                res.getOrElse { it.message ?: "Limit reached" },
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    onDismissedWithoutReward = {
                                        Toast.makeText(context, "Watch the full ad to earn +1 pt.", Toast.LENGTH_SHORT).show()
                                    },
                                    onAdUnavailable = { reason ->
                                        Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                                    }
                                )
                            },
                            enabled = wallet.adRewardsToday < 10,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RewardGold,
                                contentColor = ObsidianDark
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("rewards_watch_ad_button")
                        ) {
                            Text("Watch +1", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Private local account card
            item {
                Surface(
                    color = ObsidianCard,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, SurfaceVariantDark)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = "Account",
                                    tint = CyanAccent
                                )
                                Column {
                                    Text(
                                        text = localAccount?.displayName ?: "Guest Profile",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                    Text(
                                        text = localAccount?.email ?: "Private data is isolated per profile",
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            if (localAccount != null) {
                                TextButton(
                                    onClick = { viewModel.signOutLocalAccount() },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sign_out_private_account_button")
                                ) {
                                    Text("Switch", color = CyanAccent)
                                }
                            } else {
                                TextButton(
                                    onClick = { showAuthForm = !showAuthForm },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("toggle_account_form_button")
                                ) {
                                    Text(if (showAuthForm) "Close" else "Sign In", color = CyanAccent)
                                }
                            }
                        }

                        if (showAuthForm && localAccount == null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = isSignUpMode,
                                    onClick = { isSignUpMode = true },
                                    label = { Text("Create Account") }
                                )
                                FilterChip(
                                    selected = !isSignUpMode,
                                    onClick = { isSignUpMode = false },
                                    label = { Text("Sign In") }
                                )
                            }
                            if (isSignUpMode) {
                                OutlinedTextField(
                                    value = displayName,
                                    onValueChange = { displayName = it },
                                    label = { Text("Full Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("account_name_input")
                                )
                            }
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email Address") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("account_email_input")
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth().testTag("account_password_input")
                            )
                            Button(
                                onClick = {
                                    if (isSignUpMode) {
                                        viewModel.signUpLocalAccount(displayName, email, password) { ok, msg ->
                                            isError = !ok
                                            statusMessage = msg
                                            if (ok) showAuthForm = false
                                        }
                                    } else {
                                        viewModel.signInLocalAccount(email, password) { ok, msg ->
                                            isError = !ok
                                            statusMessage = msg
                                            if (ok) showAuthForm = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("submit_account_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                            ) {
                                Text(if (isSignUpMode) "Create Private Profile" else "Sign In")
                            }
                        }
                    }
                }
            }

            // Buy Now — Paid Ad-Free Subscriptions (UGX)
            item {
                Text(
                    text = "Buy Now • Ad-Free Subscriptions",
                    color = TextPrimary,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            items(SubscriptionPlans.ALL, key = { it.id }) { plan ->
                PlanOptionCard(
                    plan = plan,
                    selected = selectedPlanId == plan.id,
                    onClick = {
                        selectedPlanId = plan.id
                        showSandboxPreviewButton = false
                    }
                )
            }

            // HD Download Unlock Passes
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HD Download Unlock Passes",
                        color = TextPrimary,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (viewModel.hasActiveHdDayPass) {
                        Surface(
                            color = CyanAccent.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "24h Pass Active",
                                color = CyanAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else if (viewModel.hdUnlockCredits > 0) {
                        Surface(
                            color = ElectricBlue.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "${viewModel.hdUnlockCredits} Credit${if (viewModel.hdUnlockCredits == 1) "" else "s"} Left",
                                color = CyanAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            items(SubscriptionPlans.HD_PASSES, key = { it.id }) { pass ->
                PlanOptionCard(
                    plan = pass,
                    selected = selectedPlanId == pass.id,
                    onClick = {
                        selectedPlanId = pass.id
                        showSandboxPreviewButton = false
                    }
                )
            }

            // Payment method selector & live checkout
            item {
                Surface(
                    color = ObsidianCard,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, SurfaceVariantDark)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Payment Method (UGX)",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PaymentMethod.entries.forEach { method ->
                                val isSelected = selectedMethod == method
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedMethod = method
                                            showSandboxPreviewButton = false
                                            statusMessage = null
                                        }
                                        .testTag("payment_method_${method.id}"),
                                    color = if (isSelected) ElectricBlue.copy(alpha = 0.24f) else SurfaceVariantDark,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) CyanAccent else SurfaceVariantDark
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = method.label,
                                            color = if (isSelected) TextPrimary else TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        if (selectedMethod == PaymentMethod.JJUMA) {
                            OutlinedTextField(
                                value = phoneNumber,
                                onValueChange = { phoneNumber = it },
                                label = { Text("Phone Number (optional, e.g. +256700000000)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("payment_phone_input")
                            )
                            OutlinedTextField(
                                value = checkoutEmail,
                                onValueChange = { checkoutEmail = it },
                                label = { Text("Receipt Email (optional)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("payment_email_input")
                            )
                            Text(
                                text = "Secure hosted checkout via app.jjuma.com — supports mobile money, cards, bank, and USSD. Your payment is verified server-side.",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        } else {
                            Text(
                                text = "Pay securely with Google Pay via DMXplay's verified backend checkout.",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }

                        val chosen = SubscriptionPlans.findById(selectedPlanId)
                        val busy = viewModel.isProcessingPayment
                        Button(
                            enabled = !busy,
                            onClick = {
                                statusMessage = null
                                isError = false
                                showSandboxPreviewButton = false
                                viewModel.startJjumaCheckout(
                                    planId = selectedPlanId,
                                    method = selectedMethod,
                                    customerName = localAccount?.displayName.orEmpty().ifBlank { "DMXplay Customer" },
                                    customerEmail = checkoutEmail.ifBlank { localAccount?.email.orEmpty() },
                                    customerPhone = phoneNumber,
                                    onCheckoutReady = { txId, paymentUrl ->
                                        pendingTransactionId = txId
                                        runCatching {
                                            val intent = android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(paymentUrl)
                                            ).apply {
                                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }.onFailure {
                                            isError = true
                                            statusMessage = "Could not open browser checkout automatically. URL: $paymentUrl"
                                        }
                                    },
                                    onDone = { ok, unconfigured, msg ->
                                        isError = !ok
                                        showSandboxPreviewButton = unconfigured
                                        statusMessage = msg
                                    }
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("activate_subscription_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = if (busy) {
                                    "Processing Payment..."
                                } else {
                                    "Pay ${SubscriptionPlans.formatUgx(chosen?.priceUgx ?: 0)} • ${selectedMethod.label}"
                                },
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }

                        pendingTransactionId?.let { txId ->
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    viewModel.verifyJjumaCheckout(
                                        planId = selectedPlanId,
                                        method = selectedMethod,
                                        transactionId = txId
                                    ) { paid, unconfigured, msg ->
                                        isError = !paid
                                        showSandboxPreviewButton = unconfigured
                                        statusMessage = msg
                                        if (paid) {
                                            pendingTransactionId = null
                                            phoneNumber = ""
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("verify_jjuma_payment_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.75f))
                            ) {
                                Text(
                                    text = "I've Paid — Verify Status (${txId.take(10)})",
                                    color = CyanAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (showSandboxPreviewButton) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.submitSubscriptionPlan(
                                        planId = selectedPlanId,
                                        method = selectedMethod,
                                        referenceCode = referenceCode
                                    ) { ok, msg ->
                                        isError = !ok
                                        statusMessage = msg
                                        showSandboxPreviewButton = false
                                        if (ok) referenceCode = ""
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("sandbox_preview_unlock_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "Activate in Sandbox Preview Mode",
                                    color = CyanAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (!statusMessage.isNullOrBlank()) {
                            Text(
                                text = statusMessage.orEmpty(),
                                color = if (isError) MaterialTheme.colorScheme.error else CyanAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Private payment history
            if (payments.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ReceiptLong,
                            contentDescription = "Payment history",
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Your Payment Records",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                items(payments, key = { it.id }) { record ->
                    PaymentRecordRow(record)
                }
            }
        }
    }

    if (showPromoDialog) {
        AlertDialog(
            onDismissRequest = { showPromoDialog = false },
            containerColor = SapphireElevated,
            title = {
                Text("Redeem Promo Code", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a DMXplay promo code to claim bonus star points or free ad-free Premium days.",
                        color = TextSecondary,
                        fontSize = 12.5.sp
                    )
                    OutlinedTextField(
                        value = promoInput,
                        onValueChange = { promoInput = it.uppercase(Locale.US) },
                        label = { Text("Promo Code") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("promo_code_input")
                    )
                    if (!promoFeedback.isNullOrBlank()) {
                        Text(
                            text = promoFeedback.orEmpty(),
                            color = if (promoIsError) MaterialTheme.colorScheme.error else RewardGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val res = RewardsRepository.applyPromoCode(context, promoInput)
                            promoIsError = res.isFailure
                            promoFeedback = res.getOrElse { it.message ?: "Invalid code" }
                            if (res.isSuccess) {
                                Toast.makeText(context, promoFeedback, Toast.LENGTH_SHORT).show()
                                showPromoDialog = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RewardGold, contentColor = ObsidianDark),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("promo_apply_button")
                ) {
                    Text("Apply", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPromoDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun RedeemTierCard(
    tier: RewardRedeemTier,
    currentPoints: Int,
    onRedeem: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canAfford = currentPoints >= tier.costPoints
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = RewardGoldSurface,
        border = BorderStroke(1.dp, if (canAfford) RewardGold else BorderGlow),
        modifier = modifier.testTag("redeem_tier_${tier.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = tier.label,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = RewardGold, modifier = Modifier.size(14.dp))
                Text(
                    text = "${tier.costPoints} pts",
                    color = RewardGold,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Button(
                onClick = onRedeem,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (canAfford) RewardGold else SurfaceVariantDark,
                    contentColor = if (canAfford) ObsidianDark else TextSecondary
                ),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("redeem_btn_${tier.id}")
            ) {
                Text("Redeem", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WatchMilestoneRow(
    milestone: WatchMilestone,
    currentMinutes: Int,
    isClaimed: Boolean,
    onClaim: () -> Unit
) {
    val progress = (currentMinutes.toFloat() / milestone.minutes.toFloat()).coerceIn(0f, 1f)
    val unlocked = currentMinutes >= milestone.minutes && !isClaimed

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Watch ${milestone.minutes} mins (+${milestone.points} pts)",
                    color = TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${currentMinutes.coerceAtMost(milestone.minutes)}/${milestone.minutes}m",
                    color = if (isClaimed || unlocked) RewardGold else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (isClaimed || unlocked) RewardGold else CyanAccent,
                trackColor = ObsidianDark
            )
        }
        Button(
            onClick = onClaim,
            enabled = unlocked,
            colors = ButtonDefaults.buttonColors(
                containerColor = RewardGold,
                contentColor = ObsidianDark,
                disabledContainerColor = SurfaceVariantDark,
                disabledContentColor = TextSecondary
            ),
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("watch_claim_${milestone.minutes}")
        ) {
            Text(
                text = when {
                    isClaimed -> "Claimed"
                    unlocked -> "Claim"
                    else -> "Locked"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun BenefitBadge(icon: ImageVector, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = RewardGold,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PlanOptionCard(
    plan: SubscriptionPlan,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("plan_card_${plan.id}"),
        color = if (selected) ElectricBlue.copy(alpha = 0.16f) else ObsidianCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) CyanAccent else SurfaceVariantDark
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = plan.name,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!plan.badge.isNullOrBlank()) {
                        Surface(
                            color = RewardGold.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = plan.badge,
                                color = RewardGold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = plan.description,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = SubscriptionPlans.formatUgx(plan.priceUgx),
                    color = if (selected) CyanAccent else TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = plan.durationLabel,
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                if (selected) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PaymentRecordRow(record: PaymentRecordEntity) {
    Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SurfaceVariantDark)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = SubscriptionPlans.findById(record.planId)?.name ?: record.planId,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${record.method.replace("_", " ").uppercase()} • ${record.referenceCode}",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = formatDate(record.createdAt),
                    color = TextSecondary.copy(alpha = 0.8f),
                    fontSize = 11.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = SubscriptionPlans.formatUgx(record.amountUgx),
                    color = CyanAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = record.status.replace("_", " "),
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }
        }
    }
}

private fun formatDate(timestamp: Long): String {
    return try {
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(timestamp))
    } catch (_: Exception) {
        ""
    }
}
