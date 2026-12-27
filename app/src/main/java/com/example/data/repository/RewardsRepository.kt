package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RewardRedeemTier(
    val id: String,
    val label: String,
    val days: Int,
    val costPoints: Int
)

data class WatchMilestone(
    val minutes: Int,
    val points: Int
)

data class RewardsWalletState(
    val points: Int = 0,
    val checkInStreak: Int = 0,
    val lastCheckInDate: String = "",
    val watchMinutesToday: Int = 0,
    val watchDate: String = "",
    val claimedMilestones: List<Int> = emptyList(),
    val adRewardsToday: Int = 0,
    val premiumBonusUntilMs: Long = 0L,
    val redeemedCodes: List<String> = emptyList()
) {
    val hasActiveRewardPremium: Boolean get() = premiumBonusUntilMs > System.currentTimeMillis()
    val rewardPremiumDaysLeft: Int
        get() {
            val diff = premiumBonusUntilMs - System.currentTimeMillis()
            if (diff <= 0L) return 0
            return ((diff + 86_399_999L) / 86_400_000L).toInt().coerceAtLeast(1)
        }
}

/**
 * Points & Rewards engine powering Daily Check-In, Watch & Earn,
 * Watch Rewarded Ad, Promo Code redemption, and Premium-day redemption.
 * Persists locally and mirrors to Firestore `users/{uid}/rewards/wallet`.
 */
object RewardsRepository {
    private const val TAG = "RewardsRepository"
    private const val PREFS = "dmx_rewards_wallet"

    val REDEEM_TIERS = listOf(
        RewardRedeemTier("redeem_1d", "1 day", 1, 5),
        RewardRedeemTier("redeem_7d", "7 day", 7, 15),
        RewardRedeemTier("redeem_30d", "30 day", 30, 45)
    )

    val WATCH_MILESTONES = listOf(
        WatchMilestone(30, 1),
        WatchMilestone(60, 2),
        WatchMilestone(90, 3),
        WatchMilestone(120, 4)
    )

    private val PROMO_CODES = mapOf(
        "DMXFREE" to (10 to 0),
        "NOLLYWOOD" to (8 to 0),
        "DMX7DAYS" to (0 to 7),
        "WELCOME256" to (5 to 1)
    )

    private val _wallet = MutableStateFlow(RewardsWalletState())
    val wallet: StateFlow<RewardsWalletState> = _wallet.asStateFlow()

    @Volatile
    private var loaded = false
    private var walletListener: ListenerRegistration? = null

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun db(context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))

    private fun uid(): String? = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val today = todayKey()
            val savedWatchDate = prefs.getString("watchDate", today) ?: today
            val sameDay = savedWatchDate == today
            val claimed = if (sameDay) {
                prefs.getString("claimedMilestones", "")
                    .orEmpty()
                    .split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
            } else emptyList()
            val redeemed = prefs.getString("redeemedCodes", "")
                .orEmpty()
                .split(",")
                .map { it.trim().uppercase(Locale.US) }
                .filter { it.isNotBlank() }

            _wallet.value = RewardsWalletState(
                points = prefs.getInt("points", 0).coerceAtLeast(0),
                checkInStreak = prefs.getInt("checkInStreak", 0).coerceIn(0, 7),
                lastCheckInDate = prefs.getString("lastCheckInDate", "").orEmpty(),
                watchMinutesToday = if (sameDay) prefs.getInt("watchMinutesToday", 0).coerceAtLeast(0) else 0,
                watchDate = today,
                claimedMilestones = claimed,
                adRewardsToday = if (sameDay) prefs.getInt("adRewardsToday", 0).coerceAtLeast(0) else 0,
                premiumBonusUntilMs = prefs.getLong("premiumBonusUntilMs", 0L).coerceAtLeast(0L),
                redeemedCodes = redeemed
            )
            loaded = true
        }
        startListener(context)
    }

    private fun saveLocal(context: Context, state: RewardsWalletState) {
        _wallet.value = state
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("points", state.points)
            .putInt("checkInStreak", state.checkInStreak)
            .putString("lastCheckInDate", state.lastCheckInDate)
            .putInt("watchMinutesToday", state.watchMinutesToday)
            .putString("watchDate", state.watchDate)
            .putString("claimedMilestones", state.claimedMilestones.joinToString(","))
            .putInt("adRewardsToday", state.adRewardsToday)
            .putLong("premiumBonusUntilMs", state.premiumBonusUntilMs)
            .putString("redeemedCodes", state.redeemedCodes.joinToString(","))
            .apply()
    }

    private fun startListener(context: Context) {
        val currentUid = uid() ?: return
        if (walletListener != null) return
        val firestore = runCatching { db(context) }.getOrNull() ?: return
        walletListener = firestore.collection("users")
            .document(currentUid)
            .collection("rewards")
            .document("wallet")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Wallet listen error: ${err.message}")
                    return@addSnapshotListener
                }
                if (snap != null && snap.exists()) {
                    val today = todayKey()
                    val remoteWatchDate = snap.getString("watchDate") ?: today
                    val sameDay = remoteWatchDate == today
                    val claimedRaw = snap.get("claimedMilestones") as? List<*>
                    val claimed = if (sameDay) claimedRaw?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList() else emptyList()
                    val codesRaw = snap.get("redeemedCodes") as? List<*>
                    val codes = codesRaw?.mapNotNull { it as? String } ?: emptyList()
                    val merged = RewardsWalletState(
                        points = (snap.get("points") as? Number)?.toInt()?.coerceAtLeast(0) ?: _wallet.value.points,
                        checkInStreak = (snap.get("checkInStreak") as? Number)?.toInt()?.coerceIn(0, 7) ?: 0,
                        lastCheckInDate = snap.getString("lastCheckInDate").orEmpty(),
                        watchMinutesToday = if (sameDay) (snap.get("watchMinutesToday") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0 else 0,
                        watchDate = today,
                        claimedMilestones = claimed,
                        adRewardsToday = if (sameDay) (snap.get("adRewardsToday") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0 else 0,
                        premiumBonusUntilMs = (snap.get("premiumBonusUntilMs") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
                        redeemedCodes = codes
                    )
                    saveLocal(context, merged)
                }
            }
    }

    private suspend fun syncToFirestore(context: Context, state: RewardsWalletState) {
        val currentUid = uid() ?: return
        runCatching {
            db(context).collection("users")
                .document(currentUid)
                .collection("rewards")
                .document("wallet")
                .set(
                    mapOf(
                        "points" to state.points.coerceAtLeast(0),
                        "checkInStreak" to state.checkInStreak.coerceIn(0, 7),
                        "lastCheckInDate" to state.lastCheckInDate,
                        "watchMinutesToday" to state.watchMinutesToday.coerceAtLeast(0),
                        "watchDate" to state.watchDate,
                        "claimedMilestones" to state.claimedMilestones,
                        "adRewardsToday" to state.adRewardsToday.coerceIn(0, 20),
                        "premiumBonusUntilMs" to state.premiumBonusUntilMs.coerceAtLeast(0L),
                        "redeemedCodes" to state.redeemedCodes.take(30),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
        }.onFailure { err ->
            Log.w(TAG, "syncToFirestore failed (kept locally): ${err.message}")
        }
    }

    suspend fun claimDailyCheckIn(context: Context): Result<String> {
        ensureLoaded(context)
        val today = todayKey()
        val cur = _wallet.value
        if (cur.lastCheckInDate == today) {
            return Result.failure(IllegalStateException("Already checked in today."))
        }
        val nextStreak = if (cur.checkInStreak >= 7) 1 else cur.checkInStreak + 1
        val isDay7 = nextStreak == 7
        val nextPoints = if (isDay7) cur.points else cur.points + 2
        val basePremium = maxOf(cur.premiumBonusUntilMs, System.currentTimeMillis())
        val nextPremiumUntil = if (isDay7) basePremium + 86_400_000L else cur.premiumBonusUntilMs

        val next = cur.copy(
            points = nextPoints,
            checkInStreak = nextStreak,
            lastCheckInDate = today,
            premiumBonusUntilMs = nextPremiumUntil
        )
        saveLocal(context, next)
        syncToFirestore(context, next)
        return Result.success(
            if (isDay7) "Day 7 complete! +1 day Premium unlocked!" else "Day $nextStreak check-in claimed: +2 pts!"
        )
    }

    fun recordWatchMinutes(context: Context, minutes: Int) {
        if (minutes <= 0) return
        ensureLoaded(context)
        val today = todayKey()
        val cur = _wallet.value
        val sameDay = cur.watchDate == today
        val next = cur.copy(
            watchMinutesToday = (if (sameDay) cur.watchMinutesToday else 0) + minutes,
            watchDate = today,
            claimedMilestones = if (sameDay) cur.claimedMilestones else emptyList(),
            adRewardsToday = if (sameDay) cur.adRewardsToday else 0
        )
        saveLocal(context, next)
    }

    suspend fun claimWatchMilestone(context: Context, milestone: WatchMilestone): Result<String> {
        ensureLoaded(context)
        val cur = _wallet.value
        if (cur.claimedMilestones.contains(milestone.minutes)) {
            return Result.failure(IllegalStateException("Already claimed today."))
        }
        if (cur.watchMinutesToday < milestone.minutes) {
            return Result.failure(IllegalStateException("Watch ${milestone.minutes - cur.watchMinutesToday} more mins to unlock."))
        }
        val next = cur.copy(
            points = cur.points + milestone.points,
            claimedMilestones = (cur.claimedMilestones + milestone.minutes).distinct().sorted()
        )
        saveLocal(context, next)
        syncToFirestore(context, next)
        return Result.success("Claimed +${milestone.points} pts for watching ${milestone.minutes} mins!")
    }

    suspend fun grantAdReward(context: Context): Result<String> {
        ensureLoaded(context)
        val today = todayKey()
        val cur = _wallet.value
        val sameDay = cur.watchDate == today
        val used = if (sameDay) cur.adRewardsToday else 0
        if (used >= 10) {
            return Result.failure(IllegalStateException("Daily ad reward limit reached (10/10)."))
        }
        val next = cur.copy(
            points = cur.points + 1,
            adRewardsToday = used + 1,
            watchDate = today,
            watchMinutesToday = if (sameDay) cur.watchMinutesToday else 0,
            claimedMilestones = if (sameDay) cur.claimedMilestones else emptyList()
        )
        saveLocal(context, next)
        syncToFirestore(context, next)
        return Result.success("+1 star point earned!")
    }

    suspend fun redeemTier(context: Context, tier: RewardRedeemTier): Result<String> {
        ensureLoaded(context)
        val cur = _wallet.value
        if (cur.points < tier.costPoints) {
            return Result.failure(IllegalStateException("Need ${tier.costPoints - cur.points} more pts to redeem ${tier.label}."))
        }
        val base = maxOf(cur.premiumBonusUntilMs, System.currentTimeMillis())
        val next = cur.copy(
            points = cur.points - tier.costPoints,
            premiumBonusUntilMs = base + tier.days * 86_400_000L
        )
        saveLocal(context, next)
        syncToFirestore(context, next)
        return Result.success("Redeemed ${tier.label} of ad-free Premium!")
    }

    suspend fun applyPromoCode(context: Context, rawCode: String): Result<String> {
        ensureLoaded(context)
        val code = rawCode.trim().uppercase(Locale.US)
        if (code.isBlank()) return Result.failure(IllegalArgumentException("Enter a promo code."))
        val cur = _wallet.value
        if (cur.redeemedCodes.contains(code)) {
            return Result.failure(IllegalStateException("Promo code already used."))
        }
        val grant = PROMO_CODES[code] ?: return Result.failure(IllegalArgumentException("Invalid or expired promo code."))
        val (pts, days) = grant
        val base = maxOf(cur.premiumBonusUntilMs, System.currentTimeMillis())
        val next = cur.copy(
            points = cur.points + pts,
            premiumBonusUntilMs = if (days > 0) base + days * 86_400_000L else cur.premiumBonusUntilMs,
            redeemedCodes = cur.redeemedCodes + code
        )
        saveLocal(context, next)
        syncToFirestore(context, next)
        val msg = buildString {
            append("Promo $code applied!")
            if (pts > 0) append(" +$pts pts")
            if (days > 0) append(" +$days days Premium")
        }
        return Result.success(msg)
    }

    fun releaseListener() {
        walletListener?.remove()
        walletListener = null
    }
}
