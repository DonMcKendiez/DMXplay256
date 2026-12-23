package com.example.ui.screens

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PaymentRecordEntity
import com.example.data.repository.PaymentMethod
import com.example.data.repository.SubscriptionPlan
import com.example.data.repository.SubscriptionPlans
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.SurfaceVariantDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MovieViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val activePlan = viewModel.currentSubscription
    val isPremium = viewModel.isPaidPremium
    val localAccount = viewModel.currentLocalAccount
    val payments = viewModel.paymentHistory
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is android.app.Activity) break
            ctx = ctx.baseContext
        }
        ctx as? android.app.Activity
    }

    var selectedPlanId by remember { mutableStateOf(SubscriptionPlans.MONTHLY_ID) }
    var selectedMethod by remember { mutableStateOf(PaymentMethod.MTN_MOMO) }
    var phoneNumber by remember { mutableStateOf("") }
    var referenceCode by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showSandboxPreviewButton by remember { mutableStateOf(false) }
    var isError by remember { mutableStateOf(false) }

    var showAuthForm by remember { mutableStateOf(false) }
    var isSignUpMode by remember { mutableStateOf(true) }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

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
                    Text(
                        text = "DMXplay Premium",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
        ) {
            // Active status banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(ElectricBlue.copy(alpha = 0.92f), CyanAccent.copy(alpha = 0.78f))
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianDark.copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPremium) Icons.Default.Verified else Icons.Default.WorkspacePremium,
                                    contentDescription = "Plan status",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (isPremium) activePlan?.planName ?: "Premium Active" else "Free Plan",
                                    color = TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (isPremium) {
                                        if (activePlan?.isLifetime == true) {
                                            "Lifetime access active on this profile"
                                        } else {
                                            val exp = activePlan?.expiresAt?.let { formatDate(it) } ?: ""
                                            "Active until $exp"
                                        }
                                    } else {
                                        "Ad-supported • Watch 1 ad per HD download"
                                    },
                                    color = TextPrimary.copy(alpha = 0.9f),
                                    fontSize = 13.sp
                                )
                            }
                        }

                        HorizontalDivider(color = TextPrimary.copy(alpha = 0.2f))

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
                                    modifier = Modifier.testTag("sign_out_private_account_button")
                                ) {
                                    Text("Switch", color = CyanAccent)
                                }
                            } else {
                                TextButton(
                                    onClick = { showAuthForm = !showAuthForm },
                                    modifier = Modifier.testTag("toggle_account_form_button")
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

            // Plan section heading
            item {
                Text(
                    text = "Ad-Free Subscriptions",
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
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
                        fontSize = 17.sp,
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

                        if (selectedMethod == PaymentMethod.MTN_MOMO || selectedMethod == PaymentMethod.AIRTEL_MONEY) {
                            val isConfigured = if (selectedMethod == PaymentMethod.MTN_MOMO) {
                                com.example.payments.MtnMoMoClient.isConfigured
                            } else {
                                com.example.payments.AirtelMoneyClient.isConfigured
                            }
                            OutlinedTextField(
                                value = phoneNumber,
                                onValueChange = { phoneNumber = it },
                                label = {
                                    Text(
                                        if (selectedMethod == PaymentMethod.MTN_MOMO) {
                                            "MTN Mobile Money Number (e.g. 077XXXXXXX)"
                                        } else {
                                            "Airtel Money Number (e.g. 070XXXXXXX)"
                                        }
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("payment_phone_input")
                            )
                            Text(
                                text = if (isConfigured) {
                                    "${selectedMethod.label} API configured • Enter your phone number to receive an instant UGX approval prompt."
                                } else {
                                    "${selectedMethod.label} sandbox keys aren't configured in AI Studio Secrets yet. You can still test the unlock flow in sandbox preview mode."
                                },
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        } else {
                            Text(
                                text = "Google Play Billing checkout handles subscriptions, lifetime access, and HD passes directly via your Google account.",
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
                                if (selectedMethod == PaymentMethod.GOOGLE_PLAY) {
                                    viewModel.launchGooglePlayPurchase(activity, selectedPlanId) { ok, msg ->
                                        isError = !ok
                                        statusMessage = msg
                                    }
                                } else {
                                    viewModel.startMobileMoneyPayment(
                                        planId = selectedPlanId,
                                        method = selectedMethod,
                                        phoneNumber = phoneNumber,
                                        onStatus = { status -> statusMessage = status },
                                        onDone = { ok, unconfigured, msg ->
                                            isError = !ok
                                            showSandboxPreviewButton = unconfigured
                                            statusMessage = msg
                                            if (ok) phoneNumber = ""
                                        }
                                    )
                                }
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
}

@Composable
private fun BenefitBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = TextPrimary,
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
                            color = CyanAccent.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = plan.badge,
                                color = CyanAccent,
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
