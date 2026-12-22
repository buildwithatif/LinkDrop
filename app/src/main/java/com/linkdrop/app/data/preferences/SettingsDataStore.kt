package com.linkdrop.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.linkdrop.app.domain.model.AppThemeMode
import com.linkdrop.app.domain.model.DefaultAudioFormat
import com.linkdrop.app.domain.model.DefaultVideoQuality
import com.linkdrop.app.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.linkDropDataStore: DataStore<Preferences> by preferencesDataStore(name = "linkdrop_settings")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_VIDEO_QUALITY = stringPreferencesKey("default_video_quality")
        val DEFAULT_AUDIO_FORMAT = stringPreferencesKey("default_audio_format")
        val FAST_DOWNLOAD_ENABLED = booleanPreferencesKey("fast_download_enabled")
        val AUTO_DOWNLOAD_MODE = booleanPreferencesKey("auto_download_mode")
        val AUTO_UPDATE_YTDLP = booleanPreferencesKey("auto_update_ytdlp")
        val CHECK_APP_UPDATES = booleanPreferencesKey("check_app_updates")
        val SMART_FOLDERS = booleanPreferencesKey("smart_folders")
        val TURBO_ARIA2C_ENABLED = booleanPreferencesKey("turbo_aria2c_enabled")
        val CONCURRENT_FRAGMENTS = intPreferencesKey("concurrent_fragments")
        val MAX_CONCURRENT_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        val INCLUDE_PLAYLISTS = booleanPreferencesKey("include_playlists")
        val COBALT_API_URL = stringPreferencesKey("cobalt_api_url")
        val COBALT_API_KEY = stringPreferencesKey("cobalt_api_key")
        val YTDLP_VERSION = stringPreferencesKey("ytdlp_version")
        val YTDLP_LAST_UPDATED = longPreferencesKey("ytdlp_last_updated")
    }

    val preferencesFlow: Flow<UserPreferences> = context.linkDropDataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs ->
            UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]
                    ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?: AppThemeMode.OLED_DARK,
                defaultVideoQuality = prefs[Keys.DEFAULT_VIDEO_QUALITY]
                    ?.let { runCatching { DefaultVideoQuality.valueOf(it) }.getOrNull() }
                    ?: DefaultVideoQuality.Q_1080P,
                defaultAudioFormat = prefs[Keys.DEFAULT_AUDIO_FORMAT]
                    ?.let { runCatching { DefaultAudioFormat.valueOf(it) }.getOrNull() }
                    ?: DefaultAudioFormat.MP3_320,
                fastDownloadEnabled = prefs[Keys.FAST_DOWNLOAD_ENABLED] ?: false,
                autoDownloadMode = prefs[Keys.AUTO_DOWNLOAD_MODE] ?: false,
                autoUpdateYtDlp = prefs[Keys.AUTO_UPDATE_YTDLP] ?: true,
                checkAppUpdates = prefs[Keys.CHECK_APP_UPDATES] ?: true,
                smartFolders = prefs[Keys.SMART_FOLDERS] ?: true,
                turboAria2cEnabled = prefs[Keys.TURBO_ARIA2C_ENABLED] ?: false,
                concurrentFragments = (prefs[Keys.CONCURRENT_FRAGMENTS] ?: 8).coerceIn(1, 16),
                maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT_DOWNLOADS] ?: 2).coerceIn(1, 4),
                includePlaylists = prefs[Keys.INCLUDE_PLAYLISTS] ?: true,
                cobaltApiUrl = prefs[Keys.COBALT_API_URL].orEmpty(),
                cobaltApiKey = prefs[Keys.COBALT_API_KEY].orEmpty(),
                ytDlpVersion = prefs[Keys.YTDLP_VERSION] ?: "Bundled",
                ytDlpLastUpdated = prefs[Keys.YTDLP_LAST_UPDATED] ?: 0L
            )
        }

    suspend fun current(): UserPreferences = preferencesFlow.first()

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.linkDropDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultVideoQuality(quality: DefaultVideoQuality) {
        context.linkDropDataStore.edit { it[Keys.DEFAULT_VIDEO_QUALITY] = quality.name }
    }

    suspend fun setDefaultAudioFormat(format: DefaultAudioFormat) {
        context.linkDropDataStore.edit { it[Keys.DEFAULT_AUDIO_FORMAT] = format.name }
    }

    suspend fun setFastDownloadEnabled(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.FAST_DOWNLOAD_ENABLED] = enabled }
    }

    suspend fun setAutoDownloadMode(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.AUTO_DOWNLOAD_MODE] = enabled }
    }

    suspend fun setAutoUpdateYtDlp(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.AUTO_UPDATE_YTDLP] = enabled }
    }

    suspend fun setCheckAppUpdates(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.CHECK_APP_UPDATES] = enabled }
    }

    suspend fun setSmartFolders(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.SMART_FOLDERS] = enabled }
    }

    suspend fun setTurboAria2cEnabled(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.TURBO_ARIA2C_ENABLED] = enabled }
    }

    suspend fun setConcurrentFragments(count: Int) {
        context.linkDropDataStore.edit { it[Keys.CONCURRENT_FRAGMENTS] = count.coerceIn(1, 16) }
    }

    suspend fun setMaxConcurrentDownloads(count: Int) {
        context.linkDropDataStore.edit { it[Keys.MAX_CONCURRENT_DOWNLOADS] = count.coerceIn(1, 4) }
    }

    suspend fun setIncludePlaylists(enabled: Boolean) {
        context.linkDropDataStore.edit { it[Keys.INCLUDE_PLAYLISTS] = enabled }
    }

    suspend fun setCobaltConfig(url: String, apiKey: String) {
        context.linkDropDataStore.edit {
            it[Keys.COBALT_API_URL] = url.trim()
            it[Keys.COBALT_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setYtDlpVersionInfo(version: String, updatedAtMillis: Long) {
        context.linkDropDataStore.edit {
            it[Keys.YTDLP_VERSION] = version
            it[Keys.YTDLP_LAST_UPDATED] = updatedAtMillis
        }
    }
}
