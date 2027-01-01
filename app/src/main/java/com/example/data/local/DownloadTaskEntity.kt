package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

object DownloadTaskStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val WAITING_NETWORK = "WAITING_NETWORK"
    const val PAUSED_USER = "PAUSED_USER"
    const val FAILED = "FAILED"
    const val COMPLETED = "COMPLETED"
}

object DownloadMediaType {
    const val VIDEO = "VIDEO"
    const val AUDIO = "AUDIO"
    const val YOUTUBE = "YOUTUBE"
}

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val taskId: String,
    val mediaType: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val posterUrl: String = "",
    val streamUrl: String,
    val cookies: String = "",
    val subjectId: String = "",
    val isTvShow: Boolean = false,
    val targetQuality: String = "",
    val filePathOrUri: String = "",
    val partFilePath: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val status: String = DownloadTaskStatus.QUEUED,
    val userPaused: Boolean = false,
    val errorMessage: String = "",
    val ownerUid: String = "guest",
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY updatedAt DESC")
    fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE mediaType = :mediaType ORDER BY updatedAt DESC")
    fun observeTasksByType(mediaType: String): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getTask(taskId: String): DownloadTaskEntity?

    @Query(
        """SELECT * FROM download_tasks 
           WHERE userPaused = 0 
             AND status IN ('QUEUED', 'RUNNING', 'WAITING_NETWORK', 'FAILED') 
           ORDER BY updatedAt ASC"""
    )
    suspend fun getResumableTasks(): List<DownloadTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Query(
        """UPDATE download_tasks 
           SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, status = :status, 
               errorMessage = :errorMessage, updatedAt = :updatedAt 
           WHERE taskId = :taskId"""
    )
    suspend fun updateProgress(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        errorMessage: String = "",
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """UPDATE download_tasks 
           SET status = :status, userPaused = :userPaused, errorMessage = :errorMessage, updatedAt = :updatedAt 
           WHERE taskId = :taskId"""
    )
    suspend fun updateStatus(
        taskId: String,
        status: String,
        userPaused: Boolean,
        errorMessage: String = "",
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """UPDATE download_tasks 
           SET status = 'COMPLETED', filePathOrUri = :filePathOrUri, downloadedBytes = :bytes, 
               totalBytes = :bytes, userPaused = 0, errorMessage = '', updatedAt = :updatedAt 
           WHERE taskId = :taskId"""
    )
    suspend fun markCompleted(
        taskId: String,
        filePathOrUri: String,
        bytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM download_tasks WHERE taskId = :taskId")
    suspend fun deleteById(taskId: String)
}
