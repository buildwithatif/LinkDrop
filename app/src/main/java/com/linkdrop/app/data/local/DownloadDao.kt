package com.linkdrop.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'FETCHING', 'DOWNLOADING', 'MERGING') ORDER BY createdAt ASC")
    suspend fun getPendingOrRunning(): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query(
        """
        UPDATE downloads 
        SET status = :status, progress = :progress, downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes, speedText = :speedText, etaSeconds = :etaSeconds,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: Long,
        status: String,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
        speedText: String,
        etaSeconds: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET status = :status, errorMessage = :errorMessage, rawErrorLog = :rawErrorLog, speedText = '', etaSeconds = -1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(
        id: Long,
        status: String,
        errorMessage: String? = null,
        rawErrorLog: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET status = 'COMPLETED', progress = 1.0, filePath = :filePath, totalBytes = CASE WHEN :fileSize > 0 THEN :fileSize ELSE totalBytes END, downloadedBytes = CASE WHEN :fileSize > 0 THEN :fileSize ELSE downloadedBytes END, speedText = '', etaSeconds = 0, errorMessage = NULL, rawErrorLog = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markCompleted(
        id: Long,
        filePath: String,
        fileSize: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status IN ('FAILED', 'CANCELED')")
    suspend fun clearFailed()

    @Query("SELECT * FROM downloads WHERE sourceUrl = :url AND status = 'COMPLETED' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findCompletedByUrl(url: String): DownloadEntity?

    @Query("UPDATE downloads SET status = 'PAUSED', speedText = '', etaSeconds = -1, updatedAt = :updatedAt WHERE status IN ('QUEUED', 'FETCHING', 'DOWNLOADING', 'MERGING')")
    suspend fun resetStuckActiveToPaused(updatedAt: Long = System.currentTimeMillis())
}
