package com.linkdrop.app.domain.model

enum class ExtractionTier(val label: String) {
    FAST_PATH("Fast-Path"),
    YT_DLP("yt-dlp"),
    COBALT_API("Cobalt API"),
    PUBLIC_EMBED("Open Graph"),
    WEBVIEW_SNIFF("Public Stream")
}

enum class MediaKind {
    VIDEO,
    AUDIO
}

data class MediaFormatOption(
    val id: String,
    val label: String,
    val subLabel: String = "",
    val kind: MediaKind,
    val extension: String,
    val height: Int? = null,
    val fileSizeBytes: Long? = null,
    val ytDlpFormatSelector: String? = null,
    val directUrl: String? = null,
    val audioOnlyUrl: String? = null,
    val isBestDefault: Boolean = false
)

data class MediaMetadata(
    val originalUrl: String,
    val cleanedUrl: String,
    val title: String,
    val uploader: String? = null,
    val thumbnailUrl: String? = null,
    val durationSeconds: Long = 0L,
    val platform: SourcePlatform,
    val extractionTier: ExtractionTier,
    val formats: List<MediaFormatOption>,
    val isPlaylist: Boolean = false
)
