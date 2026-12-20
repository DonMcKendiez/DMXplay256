package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FavoriteEntity::class,
        HistoryEntity::class,
        MusicPlaylistEntity::class,
        MusicPlaylistTrackEntity::class,
        MusicLikedTrackEntity::class,
        MusicHistoryEntity::class,
        UserAccountEntity::class,
        UserSubscriptionEntity::class,
        PaymentRecordEntity::class,
        RewardAccessEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class MovieDatabase : RoomDatabase() {
    abstract fun movieDao(): MovieDao
    abstract fun musicDao(): MusicDao
    abstract fun subscriptionDao(): SubscriptionDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `music_playlists` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `music_playlist_tracks` (
                        `playlistId` INTEGER NOT NULL,
                        `trackId` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `artworkUrl` TEXT NOT NULL,
                        `durationSec` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `trackId`)
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `music_liked_tracks` (
                        `trackId` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `artworkUrl` TEXT NOT NULL,
                        `durationSec` INTEGER NOT NULL,
                        `likedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `music_history` (
                        `trackId` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `artworkUrl` TEXT NOT NULL,
                        `durationSec` INTEGER NOT NULL,
                        `playedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )"""
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `favorites` ADD COLUMN `ownerUserId` TEXT NOT NULL DEFAULT 'guest'")
                db.execSQL("ALTER TABLE `watch_history` ADD COLUMN `ownerUserId` TEXT NOT NULL DEFAULT 'guest'")
                db.execSQL("ALTER TABLE `music_playlists` ADD COLUMN `ownerUserId` TEXT NOT NULL DEFAULT 'guest'")
                db.execSQL("ALTER TABLE `music_liked_tracks` ADD COLUMN `ownerUserId` TEXT NOT NULL DEFAULT 'guest'")
                db.execSQL("ALTER TABLE `music_history` ADD COLUMN `ownerUserId` TEXT NOT NULL DEFAULT 'guest'")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `user_accounts` (
                        `userId` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `passwordSalt` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `lastLoginAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )"""
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_user_accounts_email` ON `user_accounts` (`email`)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `user_subscriptions` (
                        `userId` TEXT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `planName` TEXT NOT NULL,
                        `priceUgx` INTEGER NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER,
                        `isActive` INTEGER NOT NULL,
                        `isLifetime` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        PRIMARY KEY(`userId`)
                    )"""
                )

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `payment_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `amountUgx` INTEGER NOT NULL,
                        `method` TEXT NOT NULL,
                        `referenceCode` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )"""
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_payment_records_userId` ON `payment_records` (`userId`)")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `reward_access` (
                        `userId` TEXT NOT NULL,
                        `adsWatched` INTEGER NOT NULL,
                        `unlockedUntil` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )"""
                )
            }
        }

        @Volatile
        private var INSTANCE: MovieDatabase? = null

        fun getDatabase(context: Context): MovieDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    MovieDatabase::class.java,
                    "moviebox_database"
                )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
