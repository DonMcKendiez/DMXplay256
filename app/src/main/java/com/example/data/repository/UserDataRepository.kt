package com.example.data.repository

import com.example.data.local.PaymentRecordEntity
import com.example.data.local.RewardAccessEntity
import com.example.data.local.SubscriptionDao
import com.example.data.local.UserAccountEntity
import com.example.data.local.UserSubscriptionEntity
import com.example.data.preferences.PreferencesManager
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

data class SubscriptionPlan(
    val id: String,
    val name: String,
    val priceUgx: Int,
    val durationLabel: String,
    val durationDays: Int?, // null for lifetime
    val badge: String? = null,
    val description: String
)

enum class PaymentMethod(val id: String, val label: String) {
    MTN_MOMO("mtn_momo", "MTN MoMo"),
    AIRTEL_MONEY("airtel_money", "Airtel Money"),
    CARD("card", "Bank Card")
}

object SubscriptionPlans {
    const val WEEKLY_ID = "weekly"
    const val MONTHLY_ID = "monthly"
    const val SIX_MONTHS_ID = "six_months"
    const val LIFETIME_ID = "lifetime"

    val ALL = listOf(
        SubscriptionPlan(
            id = WEEKLY_ID,
            name = "Weekly Pass",
            priceUgx = 3000,
            durationLabel = "7 days",
            durationDays = 7,
            description = "Ad-free streaming, HD/4K quality above 460p, and all providers unlocked."
        ),
        SubscriptionPlan(
            id = MONTHLY_ID,
            name = "Monthly Plan",
            priceUgx = 8000,
            durationLabel = "30 days",
            durationDays = 30,
            badge = "Popular",
            description = "Full month of uninterrupted HD/4K streaming across every provider."
        ),
        SubscriptionPlan(
            id = SIX_MONTHS_ID,
            name = "6-Month Bundle",
            priceUgx = 35000,
            durationLabel = "180 days",
            durationDays = 180,
            badge = "Save 27%",
            description = "Six months of ad-free access, full resolution playback, and private history."
        ),
        SubscriptionPlan(
            id = LIFETIME_ID,
            name = "Lifetime Access",
            priceUgx = 50000,
            durationLabel = "One-time",
            durationDays = null,
            badge = "Best Value",
            description = "Permanent ad-free streaming, unlimited quality above 460p, and instant provider access."
        )
    )

    fun findById(planId: String?): SubscriptionPlan? = ALL.firstOrNull { it.id == planId }

    fun formatUgx(amount: Int): String {
        val formatted = "%,d".format(amount)
        return "$formatted UGX"
    }
}

sealed class AuthResult {
    data class Success(val account: UserAccountEntity) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

class UserDataRepository(
    private val subscriptionDao: SubscriptionDao,
    private val prefs: PreferencesManager
) {
    private val random = SecureRandom()

    fun getCurrentUserId(): String = prefs.activeUserId

    fun observeAccount(userId: String): Flow<UserAccountEntity?> =
        subscriptionDao.observeAccountById(userId)

    fun observeSubscription(userId: String): Flow<UserSubscriptionEntity?> =
        subscriptionDao.observeSubscription(userId)

    fun observePayments(userId: String): Flow<List<PaymentRecordEntity>> =
        subscriptionDao.observePaymentsForUser(userId)

    fun observeRewardAccess(userId: String): Flow<RewardAccessEntity?> =
        subscriptionDao.observeRewardAccess(userId)

    suspend fun signUpLocal(displayName: String, email: String, password: String): AuthResult {
        val cleanName = displayName.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanName.length < 2) return AuthResult.Error("Please enter your full name.")
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return AuthResult.Error("Please enter a valid email address.")
        }
        if (password.length < 6) {
            return AuthResult.Error("Password must be at least 6 characters.")
        }
        if (subscriptionDao.getAccountByEmail(cleanEmail) != null) {
            return AuthResult.Error("An account with this email already exists on this device.")
        }

        val salt = generateSalt()
        val hash = hashPassword(password, salt)
        val now = System.currentTimeMillis()
        val account = UserAccountEntity(
            userId = "usr_${UUID.randomUUID()}",
            email = cleanEmail,
            displayName = cleanName,
            passwordHash = hash,
            passwordSalt = salt,
            createdAt = now,
            lastLoginAt = now
        )
        subscriptionDao.insertAccount(account)
        prefs.activeUserId = account.userId
        syncEntitlementsToPrefs(account.userId)
        return AuthResult.Success(account)
    }

    suspend fun signInLocal(email: String, password: String): AuthResult {
        val cleanEmail = email.trim().lowercase()
        val existing = subscriptionDao.getAccountByEmail(cleanEmail)
            ?: return AuthResult.Error("No local account found for that email.")
        val expectedHash = hashPassword(password, existing.passwordSalt)
        if (!MessageDigest.isEqual(expectedHash.toByteArray(), existing.passwordHash.toByteArray())) {
            return AuthResult.Error("Incorrect password.")
        }
        subscriptionDao.updateLastLogin(existing.userId, System.currentTimeMillis())
        prefs.activeUserId = existing.userId
        syncEntitlementsToPrefs(existing.userId)
        return AuthResult.Success(existing)
    }

    fun signOutToGuest() {
        prefs.activeUserId = PreferencesManager.GUEST_USER_ID
    }

    suspend fun syncEntitlementsToPrefs(userId: String = getCurrentUserId()) {
        val sub = subscriptionDao.getSubscription(userId)
        if (sub != null && sub.isActive && (sub.isLifetime || (sub.expiresAt ?: 0L) > System.currentTimeMillis())) {
            prefs.paidPremiumPlanId = sub.planId
            prefs.paidPremiumExpiresAt = sub.expiresAt ?: Long.MAX_VALUE
        } else {
            prefs.paidPremiumPlanId = null
            prefs.paidPremiumExpiresAt = 0L
        }

        val reward = subscriptionDao.getRewardAccess(userId)
        if (reward != null) {
            prefs.rewardAdsWatched = reward.adsWatched
            if (reward.unlockedUntil > System.currentTimeMillis()) {
                prefs.premiumUnlockTimestamp = reward.unlockedUntil - (PreferencesManager.PROVIDER_UNLOCK_HOURS * 3600 * 1000L)
            }
        }
    }

    /**
     * Records a subscription request and activates it in local preview mode.
     * Production deployments should verify the transaction reference against a server-side
     * mobile money or card payment gateway before setting status = "confirmed".
     */
    suspend fun submitSubscription(
        userId: String = getCurrentUserId(),
        planId: String,
        method: PaymentMethod,
        referenceCode: String
    ): Result<UserSubscriptionEntity> {
        val plan = SubscriptionPlans.findById(planId)
            ?: return Result.failure(IllegalArgumentException("Unknown subscription plan."))
        val sanitizedRef = referenceCode.trim().ifEmpty { "PREVIEW-${System.currentTimeMillis().toString().takeLast(6)}" }
        val now = System.currentTimeMillis()
        val expiresAt = plan.durationDays?.let { now + it * 24L * 3600L * 1000L }

        val payment = PaymentRecordEntity(
            userId = userId,
            planId = plan.id,
            amountUgx = plan.priceUgx,
            method = method.id,
            referenceCode = sanitizedRef,
            status = "activated_preview",
            createdAt = now
        )
        subscriptionDao.insertPayment(payment)

        val subscription = UserSubscriptionEntity(
            userId = userId,
            planId = plan.id,
            planName = plan.name,
            priceUgx = plan.priceUgx,
            startedAt = now,
            expiresAt = expiresAt,
            isActive = true,
            isLifetime = plan.durationDays == null,
            status = "active_preview"
        )
        subscriptionDao.upsertSubscription(subscription)

        if (userId == getCurrentUserId()) {
            prefs.paidPremiumPlanId = subscription.planId
            prefs.paidPremiumExpiresAt = subscription.expiresAt ?: Long.MAX_VALUE
        }

        return Result.success(subscription)
    }

    suspend fun recordRewardAd(userId: String = getCurrentUserId()): Pair<Int, Boolean> {
        val existing = subscriptionDao.getRewardAccess(userId)
        val nextCount = ((existing?.adsWatched ?: 0) + 1).coerceAtMost(PreferencesManager.REQUIRED_REWARD_ADS)
        val now = System.currentTimeMillis()
        val unlocked = nextCount >= PreferencesManager.REQUIRED_REWARD_ADS
        val newEntity = if (unlocked) {
            val unlockedUntil = now + (PreferencesManager.PROVIDER_UNLOCK_HOURS * 3600L * 1000L)
            RewardAccessEntity(
                userId = userId,
                adsWatched = 0,
                unlockedUntil = unlockedUntil,
                updatedAt = now
            )
        } else {
            RewardAccessEntity(
                userId = userId,
                adsWatched = nextCount,
                unlockedUntil = existing?.unlockedUntil ?: 0L,
                updatedAt = now
            )
        }
        subscriptionDao.upsertRewardAccess(newEntity)
        if (userId == getCurrentUserId()) {
            if (unlocked) {
                prefs.unlockPremium()
            } else {
                prefs.rewardAdsWatched = nextCount
            }
        }
        return if (unlocked) Pair(0, true) else Pair(nextCount, false)
    }

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    private fun hashPassword(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt.toByteArray(Charsets.UTF_8))
        val hashed = digest.digest(password.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(hashed)
    }
}
