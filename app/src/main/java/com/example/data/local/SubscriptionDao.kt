package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    // User accounts (private local records)
    @Query("SELECT * FROM user_accounts WHERE email = :email LIMIT 1")
    suspend fun getAccountByEmail(email: String): UserAccountEntity?

    @Query("SELECT * FROM user_accounts WHERE userId = :userId LIMIT 1")
    suspend fun getAccountById(userId: String): UserAccountEntity?

    @Query("SELECT * FROM user_accounts WHERE userId = :userId LIMIT 1")
    fun observeAccountById(userId: String): Flow<UserAccountEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccount(account: UserAccountEntity)

    @Query("UPDATE user_accounts SET lastLoginAt = :timestamp WHERE userId = :userId")
    suspend fun updateLastLogin(userId: String, timestamp: Long)

    // Private per-user subscriptions
    @Query("SELECT * FROM user_subscriptions WHERE userId = :userId LIMIT 1")
    fun observeSubscription(userId: String): Flow<UserSubscriptionEntity?>

    @Query("SELECT * FROM user_subscriptions WHERE userId = :userId LIMIT 1")
    suspend fun getSubscription(userId: String): UserSubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubscription(subscription: UserSubscriptionEntity)

    @Query("DELETE FROM user_subscriptions WHERE userId = :userId")
    suspend fun deleteSubscription(userId: String)

    // Private per-user payment records
    @Query("SELECT * FROM payment_records WHERE userId = :userId ORDER BY createdAt DESC")
    fun observePaymentsForUser(userId: String): Flow<List<PaymentRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(record: PaymentRecordEntity): Long

    // Rewarded ad 6-hour provider access
    @Query("SELECT * FROM reward_access WHERE userId = :userId LIMIT 1")
    fun observeRewardAccess(userId: String): Flow<RewardAccessEntity?>

    @Query("SELECT * FROM reward_access WHERE userId = :userId LIMIT 1")
    suspend fun getRewardAccess(userId: String): RewardAccessEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRewardAccess(access: RewardAccessEntity)
}
