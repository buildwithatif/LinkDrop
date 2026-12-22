package com.linkdrop.app.domain.model

data class DownloadItem(
    val id: Long = 0L,
    val sourceUrl: String,
    val title: String,
    val platform: SourcePlatform,
    val thumbnailUrl: String? = null,
    val formatLabel: String,
    val formatExtension: String,
    val mediaKind: MediaKind,
    val ytDlpFormatSelector: String? = null,
    val directDownloadUrl: String? = null,
    val useDirectStream: Boolean = false,
    val embedSubtitles: Boolean = false,
    val trimSection: String? = null,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedText: String = "",
    val etaSeconds: Long = -1L,
    val filePath: String? = null,
    val errorMessage: String? = null,
    val rawErrorLog: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
