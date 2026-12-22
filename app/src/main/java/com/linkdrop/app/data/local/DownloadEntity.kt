package com.linkdrop.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.SourcePlatform

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sourceUrl: String,
    val title: String,
    val platform: String,
    val thumbnailUrl: String?,
    val formatLabel: String,
    val formatExtension: String,
    val mediaKind: String,
    val ytDlpFormatSelector: String?,
    val directDownloadUrl: String?,
    val useDirectStream: Boolean,
    val embedSubtitles: Boolean = false,
    val trimSection: String? = null,
    val status: String,
    val progress: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedText: String,
    val etaSeconds: Long,
    val filePath: String?,
    val errorMessage: String?,
    val rawErrorLog: String? = null,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): DownloadItem = DownloadItem(
        id = id,
        sourceUrl = sourceUrl,
        title = title,
        platform = runCatching { SourcePlatform.valueOf(platform) }.getOrDefault(SourcePlatform.OTHER),
        thumbnailUrl = thumbnailUrl,
        formatLabel = formatLabel,
        formatExtension = formatExtension,
        mediaKind = runCatching { MediaKind.valueOf(mediaKind) }.getOrDefault(MediaKind.VIDEO),
        ytDlpFormatSelector = ytDlpFormatSelector,
        directDownloadUrl = directDownloadUrl,
        useDirectStream = useDirectStream,
        embedSubtitles = embedSubtitles,
        trimSection = trimSection,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED),
        progress = progress,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        speedText = speedText,
        etaSeconds = etaSeconds,
        filePath = filePath,
        errorMessage = errorMessage,
        rawErrorLog = rawErrorLog,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(item: DownloadItem): DownloadEntity = DownloadEntity(
            id = item.id,
            sourceUrl = item.sourceUrl,
            title = item.title,
            platform = item.platform.name,
            thumbnailUrl = item.thumbnailUrl,
            formatLabel = item.formatLabel,
            formatExtension = item.formatExtension,
            mediaKind = item.mediaKind.name,
            ytDlpFormatSelector = item.ytDlpFormatSelector,
            directDownloadUrl = item.directDownloadUrl,
            useDirectStream = item.useDirectStream,
            embedSubtitles = item.embedSubtitles,
            trimSection = item.trimSection,
            status = item.status.name,
            progress = item.progress,
            downloadedBytes = item.downloadedBytes,
            totalBytes = item.totalBytes,
            speedText = item.speedText,
            etaSeconds = item.etaSeconds,
            filePath = item.filePath,
            errorMessage = item.errorMessage,
            rawErrorLog = item.rawErrorLog,
            createdAt = item.createdAt,
            updatedAt = item.updatedAt
        )
    }
}
