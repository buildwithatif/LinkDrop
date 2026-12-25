package com.linkdrop.app.data.repository

import com.linkdrop.app.data.local.DownloadDao
import com.linkdrop.app.data.local.DownloadEntity
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadOptions
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.PlaylistEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepository(private val dao: DownloadDao) {

    val allDownloads: Flow<List<DownloadItem>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    fun recentDownloads(limit: Int = 3): Flow<List<DownloadItem>> =
        dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    suspend fun getById(id: Long): DownloadItem? = dao.getById(id)?.toDomain()

    suspend fun enqueue(
        metadata: MediaMetadata,
        format: MediaFormatOption,
        options: DownloadOptions = DownloadOptions()
    ): Long {
        val trimSection = options.toYtDlpSection()
        val needsYtDlp = trimSection != null ||
            options.embedSubtitles ||
            (format.kind == MediaKind.AUDIO && format.extension.equals("mp3", ignoreCase = true))
        val useDirect = !format.directUrl.isNullOrBlank() && !needsYtDlp

        val now = System.currentTimeMillis()
        val entity = DownloadEntity(
            sourceUrl = metadata.cleanedUrl,
            title = metadata.title,
            platform = metadata.platform.name,
            thumbnailUrl = metadata.thumbnailUrl,
            formatLabel = if (trimSection != null) "${format.label} • Cut" else format.label,
            formatExtension = format.extension,
            mediaKind = format.kind.name,
            ytDlpFormatSelector = format.ytDlpFormatSelector,
            directDownloadUrl = format.directUrl,
            useDirectStream = useDirect,
            embedSubtitles = options.embedSubtitles,
            trimSection = trimSection,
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

    suspend fun enqueuePlaylistEntries(
        metadata: MediaMetadata,
        entries: List<PlaylistEntry>,
        format: MediaFormatOption,
        options: DownloadOptions = DownloadOptions()
    ): List<Long> {
        val ids = mutableListOf<Long>()
        val now = System.currentTimeMillis()
        entries.forEachIndexed { idx, entry ->
            val entity = DownloadEntity(
                sourceUrl = entry.url,
                title = entry.title,
                platform = metadata.platform.name,
                thumbnailUrl = entry.thumbnailUrl ?: metadata.thumbnailUrl,
                formatLabel = format.label,
                formatExtension = format.extension,
                mediaKind = format.kind.name,
                ytDlpFormatSelector = format.ytDlpFormatSelector,
                directDownloadUrl = null,
                useDirectStream = false,
                embedSubtitles = options.embedSubtitles,
                trimSection = null,
                status = DownloadStatus.QUEUED.name,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = 0L,
                speedText = "",
                etaSeconds = -1L,
                filePath = null,
                errorMessage = null,
                rawErrorLog = null,
                createdAt = now + idx,
                updatedAt = now + idx
            )
            ids += dao.insert(entity)
        }
        return ids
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

    suspend fun findCompletedByUrl(url: String): DownloadItem? =
        dao.findCompletedByUrl(url)?.toDomain()

    suspend fun resetStuckActiveToPaused() {
        dao.resetStuckActiveToPaused()
    }

    suspend fun restore(item: DownloadItem): Long {
        return dao.insert(DownloadEntity.fromDomain(item))
    }
}
