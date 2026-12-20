package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val planId: String = "free",
    val planName: String = "Free",
    val paidPremium: Boolean = false,
    val lifetime: Boolean = false,
    val expiresAtMillis: Long = 0L,
    val rewardAdsWatched: Long = 0L,
    val rewardUnlockUntilMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudFavoriteItem(
    @DocumentId val id: String = "",
    val subjectId: String = "",
    val title: String = "",
    val posterUrl: String = "",
    val tvShow: Boolean = false,
    val provider: String = "moviebox",
    val rating: String = "",
    val year: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudHistoryItem(
    @DocumentId val id: String = "",
    val subjectId: String = "",
    val title: String = "",
    val posterUrl: String = "",
    val tvShow: Boolean = false,
    val season: Long = 0L,
    val episode: Long = 0L,
    val seeTimeMs: Long = 0L,
    val totalTimeMs: Long = 0L,
    val provider: String = "moviebox",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudPaymentRecord(
    @DocumentId val id: String = "",
    val planId: String = "",
    val planName: String = "",
    val amountUgx: Long = 0L,
    val method: String = "",
    val referenceCode: String = "",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudEncryptedThread(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerName: String = "",
    val subject: String = "",
    val status: String = "OPEN",
    val keyFingerprint: String = "",
    val whatsappLinked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudEncryptedMessage(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val senderUid: String = "",
    val senderRole: String = "USER",
    val ciphertext: String = "",
    val iv: String = "",
    val keyFingerprint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
