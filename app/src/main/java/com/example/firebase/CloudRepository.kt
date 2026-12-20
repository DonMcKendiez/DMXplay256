package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google first.")

    private fun isSafeId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return cleaned.ifBlank { UUID.randomUUID().toString().replace("-", "") }
    }

    fun observeUserProfile(userId: String): Flow<CloudUserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(
                    CloudUserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    suspend fun upsertUserProfile(
        displayName: String,
        email: String?,
        photoUrl: String?,
        planId: String,
        planName: String,
        paidPremium: Boolean,
        lifetime: Boolean,
        expiresAtMillis: Long,
        rewardAdsWatched: Long,
        rewardUnlockUntilMillis: Long
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeId = isSafeId(uid)
            val docRef = db.collection("users").document(safeId)
            path = docRef.path
            val existing = docRef.get().await()
            val safeName = displayName.trim().take(80).ifBlank { "DMXplay User" }
            val safePlanId = planId.takeIf {
                it in setOf("free", "weekly", "monthly", "semi_annual", "lifetime")
            } ?: "free"
            val safeAds = rewardAdsWatched.coerceIn(0L, 3L)

            if (!existing.exists()) {
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to email?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
                    "photoUrl" to photoUrl?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                    "planId" to safePlanId,
                    "planName" to planName.trim().take(60).ifBlank { "Free" },
                    "paidPremium" to paidPremium,
                    "lifetime" to lifetime,
                    "expiresAtMillis" to expiresAtMillis.coerceAtLeast(0L),
                    "rewardAdsWatched" to safeAds,
                    "rewardUnlockUntilMillis" to rewardUnlockUntilMillis.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any?>(
                    "displayName" to safeName,
                    "email" to email?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
                    "photoUrl" to photoUrl?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                    "planId" to safePlanId,
                    "planName" to planName.trim().take(60).ifBlank { "Free" },
                    "paidPremium" to paidPremium,
                    "lifetime" to lifetime,
                    "expiresAtMillis" to expiresAtMillis.coerceAtLeast(0L),
                    "rewardAdsWatched" to safeAds,
                    "rewardUnlockUntilMillis" to rewardUnlockUntilMillis.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeFavorites(userId: String): Flow<List<CloudFavoriteItem>> =
        db.collection("users").document(userId).collection("favorites")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudFavoriteItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    suspend fun saveFavorite(item: CloudFavoriteItem): Result<Unit> {
        var path = "users/favorites"
        return try {
            val uid = requireUserId()
            val itemId = isSafeId(item.subjectId)
            val docRef = db.collection("users").document(uid).collection("favorites").document(itemId)
            path = docRef.path
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mutableMapOf<String, Any?>(
                    "subjectId" to item.subjectId.take(128),
                    "title" to item.title.take(200).ifBlank { "Untitled" },
                    "posterUrl" to item.posterUrl.take(600).takeIf { it.isNotBlank() },
                    "tvShow" to item.tvShow,
                    "provider" to item.provider.take(40).ifBlank { "moviebox" },
                    "rating" to item.rating.take(20).takeIf { it.isNotBlank() },
                    "year" to item.year.take(16).takeIf { it.isNotBlank() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any?>(
                    "title" to item.title.take(200).ifBlank { "Untitled" },
                    "posterUrl" to item.posterUrl.take(600).takeIf { it.isNotBlank() },
                    "tvShow" to item.tvShow,
                    "provider" to item.provider.take(40).ifBlank { "moviebox" },
                    "rating" to item.rating.take(20).takeIf { it.isNotBlank() },
                    "year" to item.year.take(16).takeIf { it.isNotBlank() },
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFavorite(subjectId: String): Result<Unit> {
        var path = "users/favorites"
        return try {
            val uid = requireUserId()
            val itemId = isSafeId(subjectId)
            val docRef = db.collection("users").document(uid).collection("favorites").document(itemId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeHistory(userId: String): Flow<List<CloudHistoryItem>> =
        db.collection("users").document(userId).collection("history")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudHistoryItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    suspend fun saveHistory(item: CloudHistoryItem): Result<Unit> {
        var path = "users/history"
        return try {
            val uid = requireUserId()
            val itemId = isSafeId(item.subjectId)
            val docRef = db.collection("users").document(uid).collection("history").document(itemId)
            path = docRef.path
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mutableMapOf<String, Any?>(
                    "subjectId" to item.subjectId.take(128),
                    "title" to item.title.take(200).ifBlank { "Untitled" },
                    "posterUrl" to item.posterUrl.take(600).takeIf { it.isNotBlank() },
                    "tvShow" to item.tvShow,
                    "season" to item.season.coerceIn(0L, 500L),
                    "episode" to item.episode.coerceIn(0L, 5000L),
                    "seeTimeMs" to item.seeTimeMs.coerceAtLeast(0L),
                    "totalTimeMs" to item.totalTimeMs.coerceAtLeast(0L),
                    "provider" to item.provider.take(40).ifBlank { "moviebox" },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any?>(
                    "title" to item.title.take(200).ifBlank { "Untitled" },
                    "posterUrl" to item.posterUrl.take(600).takeIf { it.isNotBlank() },
                    "tvShow" to item.tvShow,
                    "season" to item.season.coerceIn(0L, 500L),
                    "episode" to item.episode.coerceIn(0L, 5000L),
                    "seeTimeMs" to item.seeTimeMs.coerceAtLeast(0L),
                    "totalTimeMs" to item.totalTimeMs.coerceAtLeast(0L),
                    "provider" to item.provider.take(40).ifBlank { "moviebox" },
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observePayments(userId: String): Flow<List<CloudPaymentRecord>> =
        db.collection("users").document(userId).collection("payments")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudPaymentRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    suspend fun addPaymentRecord(record: CloudPaymentRecord): Result<Unit> {
        var path = "users/payments"
        return try {
            val uid = requireUserId()
            val payId = "pay_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val docRef = db.collection("users").document(uid).collection("payments").document(payId)
            path = docRef.path
            val payload = mapOf<String, Any>(
                "planId" to record.planId,
                "planName" to record.planName.take(60).ifBlank { "Plan" },
                "amountUgx" to record.amountUgx.coerceIn(1000L, 500000L),
                "method" to record.method.take(60).ifBlank { "Mobile Money" },
                "referenceCode" to record.referenceCode.trim().take(120).ifBlank { "REF-${System.currentTimeMillis()}" },
                "status" to if (record.status == "PENDING") "PENDING" else "ACTIVE",
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeUserThreads(userId: String): Flow<List<CloudEncryptedThread>> =
        db.collection("encryptedThreads")
            .whereEqualTo("ownerUid", userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudEncryptedThread::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    fun observeAllThreadsForSupport(): Flow<List<CloudEncryptedThread>> =
        db.collection("encryptedThreads")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudEncryptedThread::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

    fun observeThreadMessages(threadId: String, threadOwnerUid: String, isSupport: Boolean): Flow<List<CloudEncryptedMessage>> {
        val base = db.collection("encryptedThreads").document(threadId).collection("messages")
        val query = if (isSupport) base else base.whereEqualTo("ownerUid", threadOwnerUid)
        return query.snapshots().map { snapshot ->
            snapshot.toObjects(
                CloudEncryptedMessage::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedBy { it.createdAt?.toDate()?.time ?: 0L }
        }
    }

    suspend fun createEncryptedThread(
        context: Context,
        subject: String,
        initialMessage: String,
        whatsappLinked: Boolean
    ): Result<Pair<String, ByteArray>> {
        var path = "encryptedThreads"
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Please sign in with Google first.")
            val uid = user.uid
            val threadId = "thr_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val keyBytes = E2eeCrypto.generateThreadKey()
            val fp = E2eeCrypto.fingerprint(keyBytes)
            val encrypted = E2eeCrypto.encrypt(initialMessage.trim(), keyBytes)

            val threadRef = db.collection("encryptedThreads").document(threadId)
            path = threadRef.path
            val threadPayload = mapOf<String, Any>(
                "ownerUid" to uid,
                "ownerName" to (user.displayName?.trim()?.take(80)?.ifBlank { "DMXplay User" } ?: "DMXplay User"),
                "subject" to subject.trim().take(160).ifBlank { "Support Request" },
                "status" to "OPEN",
                "keyFingerprint" to fp,
                "whatsappLinked" to whatsappLinked,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            threadRef.set(threadPayload).await()

            val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val msgRef = threadRef.collection("messages").document(msgId)
            val msgPayload = mapOf<String, Any>(
                "ownerUid" to uid,
                "senderUid" to uid,
                "senderRole" to "USER",
                "ciphertext" to encrypted.ciphertextBase64,
                "iv" to encrypted.ivBase64,
                "keyFingerprint" to fp,
                "createdAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(msgPayload).await()
            E2eeCrypto.saveThreadKey(context, threadId, keyBytes)
            Result.success(threadId to keyBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedMessage(
        threadId: String,
        threadOwnerUid: String,
        keyBytes: ByteArray,
        plaintext: String,
        senderRole: String
    ): Result<Unit> {
        var path = "encryptedThreads/$threadId/messages"
        return try {
            val uid = requireUserId()
            val encrypted = E2eeCrypto.encrypt(plaintext.trim(), keyBytes)
            val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val threadRef = db.collection("encryptedThreads").document(threadId)
            val msgRef = threadRef.collection("messages").document(msgId)
            path = msgRef.path
            val msgPayload = mapOf<String, Any>(
                "ownerUid" to threadOwnerUid,
                "senderUid" to uid,
                "senderRole" to if (senderRole == "SUPPORT") "SUPPORT" else "USER",
                "ciphertext" to encrypted.ciphertextBase64,
                "iv" to encrypted.ivBase64,
                "keyFingerprint" to encrypted.keyFingerprint,
                "createdAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(msgPayload).await()
            threadRef.update(
                mapOf(
                    "status" to if (senderRole == "SUPPORT") "REPLIED" else "OPEN",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
