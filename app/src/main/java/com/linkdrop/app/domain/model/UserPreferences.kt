package com.linkdrop.app.domain.model

enum class AppThemeMode(val label: String) {
    OLED_DARK("Black"),
    LIGHT("Light"),
    SYSTEM("System"),
    MATERIAL_YOU("Dynamic")
}

enum class DefaultVideoQuality(val label: String, val maxHeight: Int?) {
    Q_360P("360p", 360),
    Q_480P("480p", 480),
    Q_720P("720p", 720),
    Q_1080P("1080p", 1080),
    Q_BEST("4K Best", null);

    val cobaltQuality: String
        get() = when (this) {
            Q_360P -> "360"
            Q_480P -> "480"
            Q_720P -> "720"
            Q_1080P -> "1080"
            Q_BEST -> "max"
        }
}

enum class DefaultAudioFormat(val label: String, val ext: String) {
    MP3_320("MP3 320k", "mp3"),
    M4A_BEST("M4A Best", "m4a")
}

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.OLED_DARK,
    val defaultVideoQuality: DefaultVideoQuality = DefaultVideoQuality.Q_1080P,
    val defaultAudioFormat: DefaultAudioFormat = DefaultAudioFormat.MP3_320,
    val fastDownloadEnabled: Boolean = false,
    val autoDownloadMode: Boolean = false,
    val autoUpdateYtDlp: Boolean = true,
    val checkAppUpdates: Boolean = true,
    val smartFolders: Boolean = true,
    val turboAria2cEnabled: Boolean = false,
    val concurrentFragments: Int = 8,
    val maxConcurrentDownloads: Int = 2,
    val includePlaylists: Boolean = true,
    val cobaltApiUrl: String = "",
    val cobaltApiKey: String = "",
    val ytDlpVersion: String = "Bundled",
    val ytDlpLastUpdated: Long = 0L
)
