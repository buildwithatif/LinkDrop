package com.linkdrop.app.domain.model

enum class DownloadStatus {
    QUEUED,
    FETCHING,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED;

    val isActive: Boolean
        get() = this == QUEUED || this == FETCHING || this == DOWNLOADING || this == MERGING || this == PAUSED
}
