package com.linkdrop.app.data.repository

import com.linkdrop.app.data.local.DownloadDao
import com.linkdrop.app.data.local.DownloadEntity
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepository(private val dao: DownloadDao) {

    val allDownloads: Flow<List<DownloadItem>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    fun recentDownloads(limit: Int = 3): Flow<List<DownloadItem>> =
        dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    suspend fun getById(id: Long): DownloadItem? = dao.getById(id)?.toDomain()

    suspend fun enqueue(metadata: MediaMetadata, format: MediaFormatOption): Long {
        // Use fast direct OkHttp streaming whenever a real direct stream URL is available
        // (progressive video or M4A audio). Only MP3 transcoding and adaptive DASH merges need yt-dlp/FFmpeg.
        val needsTranscodeToMp3 = format.kind == MediaKind.AUDIO && format.extension.equals("mp3", ignoreCase = true)
        val useDirect = !format.directUrl.isNullOrBlank() && !needsTranscodeToMp3

        val now = System.currentTimeMillis()
        val entity = DownloadEntity(
            sourceUrl = metadata.cleanedUrl,
            title = metadata.title,
            platform = metadata.platform.name,
            thumbnailUrl = metadata.thumbnailUrl,
            formatLabel = format.label,
            formatExtension = format.extension,
            mediaKind = format.kind.name,
            ytDlpFormatSelector = format.ytDlpFormatSelector,
            directDownloadUrl = format.directUrl,
            useDirectStream = useDirect,
            status = DownloadStatus.QUEUED.name,
            progress = 0f,
            downloadedBytes = 0L,
            totalBytes = format.fileSizeBytes ?: 0L,
            speedText = "",
            etaSeconds = -1L,
            filePath = null,
            errorMessage = null,
            rawErrorLog = null,
            createdAt = now,
            updatedAt = now
        )
        return dao.insert(entity)
    }

    suspend fun enqueueQuick(item: DownloadItem): Long {
        return dao.insert(DownloadEntity.fromDomain(item))
    }

    suspend fun updateProgress(
        id: Long,
        status: DownloadStatus,
        progress: Float,
        downloadedBytes: Long,
        totalBytes: Long,
        speedText: String,
        etaSeconds: Long
    ) {
        dao.updateProgress(
            id = id,
            status = status.name,
            progress = progress.coerceIn(0f, 1f),
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speedText = speedText,
            etaSeconds = etaSeconds
        )
    }

    suspend fun updateStatus(
        id: Long,
        status: DownloadStatus,
        errorMessage: String? = null,
        rawErrorLog: String? = null
    ) {
        dao.updateStatus(
            id = id,
            status = status.name,
            errorMessage = errorMessage,
            rawErrorLog = rawErrorLog
        )
    }

    suspend fun markCompleted(id: Long, filePath: String, fileSize: Long) {
        dao.markCompleted(id = id, filePath = filePath, fileSize = fileSize)
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearFailed() {
        dao.clearFailed()
    }
}
