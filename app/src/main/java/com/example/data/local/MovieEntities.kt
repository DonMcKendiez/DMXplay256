package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val rating: String? = null,
    val year: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val ownerUserId: String = "guest"
)

@Entity(tableName = "watch_history")
data class HistoryEntity(
    @PrimaryKey val id: String, // format: subjectId or subjectId_S{season}_E{episode}
    val subjectId: String,
    val name: String,
    val poster: String,
    val isTvShow: Boolean,
    val season: Int,
    val episode: Int,
    val seeTime: Long,      // Playback progress position in ms
    val totalTime: Long,    // Total media duration in ms
    val timestamp: Long = System.currentTimeMillis(),
    val ownerUserId: String = "guest"
)

@Entity(tableName = "music_playlists")
data class MusicPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val ownerUserId: String = "guest"
)

@Entity(
    tableName = "music_playlist_tracks",
    primaryKeys = ["playlistId", "trackId"]
)
data class MusicPlaylistTrackEntity(
    val playlistId: Long,
    val trackId: String,
    val source: String, // "ytmusic", "jiosaavn", "gaana", "karamoe"
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "music_liked_tracks")
data class MusicLikedTrackEntity(
    @PrimaryKey val trackId: String,
    val source: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val likedAt: Long = System.currentTimeMillis(),
    val ownerUserId: String = "guest"
)

@Entity(tableName = "music_history")
data class MusicHistoryEntity(
    @PrimaryKey val trackId: String,
    val source: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Long = 0L,
    val playedAt: Long = System.currentTimeMillis(),
    val ownerUserId: String = "guest"
)

@Entity(
    tableName = "user_accounts",
    indices = [Index(value = ["email"], unique = true)]
)
data class UserAccountEntity(
    @PrimaryKey val userId: String,
    val email: String,
    val displayName: String,
    val passwordHash: String,
    val passwordSalt: String,
    val createdAt: Long = System.currentTimeMillis(),
    val lastLoginAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_subscriptions")
data class UserSubscriptionEntity(
    @PrimaryKey val userId: String,
    val planId: String, // "weekly", "monthly", "six_months", "lifetime"
    val planName: String,
    val priceUgx: Int,
    val startedAt: Long,
    val expiresAt: Long?, // null for lifetime
    val isActive: Boolean,
    val isLifetime: Boolean,
    val status: String // "active", "active_preview", "pending_verification", "expired"
)

@Entity(
    tableName = "payment_records",
    indices = [Index(value = ["userId"])]
)
data class PaymentRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val planId: String,
    val amountUgx: Int,
    val method: String, // "mtn_momo", "airtel_money", "card"
    val referenceCode: String,
    val status: String, // "activated_preview", "pending_verification", "confirmed"
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "reward_access")
data class RewardAccessEntity(
    @PrimaryKey val userId: String,
    val adsWatched: Int = 0,
    val unlockedUntil: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)
