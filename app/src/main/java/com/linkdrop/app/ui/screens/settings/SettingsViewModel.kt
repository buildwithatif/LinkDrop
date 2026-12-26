package com.linkdrop.app.ui.screens.settings

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linkdrop.app.EngineUpdateState
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.model.AppThemeMode
import com.linkdrop.app.domain.model.DefaultAudioFormat
import com.linkdrop.app.domain.model.DefaultVideoQuality
import com.linkdrop.app.domain.model.UserPreferences
import com.linkdrop.app.util.AppReleaseInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LinkDropApplication

    val preferences: StateFlow<UserPreferences> = app.settingsDataStore
        .preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val engineUpdateState: StateFlow<EngineUpdateState> = app.engineUpdateState
    val availableAppUpdate: StateFlow<AppReleaseInfo?> = app.availableAppUpdate
    val appUpdateState: StateFlow<com.linkdrop.app.AppUpdateState> = app.appUpdateState

    private val _isCheckingAppUpdate = MutableStateFlow(false)
    val isCheckingAppUpdate: StateFlow<Boolean> = _isCheckingAppUpdate.asStateFlow()

    fun updateYtDlpEngine() {
        viewModelScope.launch {
            val res = app.updateYoutubeDlNow(silent = false)
            res.onSuccess { msg ->
                Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(app, "Update failed: ${err.localizedMessage ?: "Unknown error"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun checkForAppUpdate() {
        if (_isCheckingAppUpdate.value) return
        _isCheckingAppUpdate.value = true
        viewModelScope.launch {
            when (val res = app.checkForAppUpdate()) {
                is com.linkdrop.app.util.UpdateCheckResult.Available ->
                    Toast.makeText(app, "Update available: ${res.info.tagName}", Toast.LENGTH_SHORT).show()
                com.linkdrop.app.util.UpdateCheckResult.UpToDate ->
                    Toast.makeText(app, "LinkDrop is up to date", Toast.LENGTH_SHORT).show()
                is com.linkdrop.app.util.UpdateCheckResult.Error ->
                    Toast.makeText(app, res.message, Toast.LENGTH_LONG).show()
            }
            _isCheckingAppUpdate.value = false
        }
    }

    fun startAppUpdateDownload(info: AppReleaseInfo) = app.startAppUpdateDownload(info)
    fun cancelAppUpdateDownload() = app.cancelAppUpdateDownload()

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { app.settingsDataStore.setThemeMode(mode) }
    }

    fun setDefaultVideoQuality(quality: DefaultVideoQuality) {
        viewModelScope.launch { app.settingsDataStore.setDefaultVideoQuality(quality) }
    }

    fun setDefaultAudioFormat(format: DefaultAudioFormat) {
        viewModelScope.launch { app.settingsDataStore.setDefaultAudioFormat(format) }
    }

    fun setAutoUpdateYtDlp(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setAutoUpdateYtDlp(enabled) }
    }

    fun setCheckAppUpdates(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setCheckAppUpdates(enabled) }
    }

    fun setSmartFolders(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setSmartFolders(enabled) }
    }

    fun setTurboAria2c(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setTurboAria2cEnabled(enabled) }
    }

    fun setConcurrentFragments(count: Int) {
        viewModelScope.launch { app.settingsDataStore.setConcurrentFragments(count) }
    }

    fun setAutoDownloadMode(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setAutoDownloadMode(enabled) }
    }

    fun setIncludePlaylists(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setIncludePlaylists(enabled) }
    }

    fun setMaxConcurrentDownloads(count: Int) {
        viewModelScope.launch { app.settingsDataStore.setMaxConcurrentDownloads(count) }
    }

    fun saveCobaltConfig(url: String, apiKey: String) {
        viewModelScope.launch {
            app.settingsDataStore.setCobaltConfig(url, apiKey)
            Toast.makeText(app, "Saved", Toast.LENGTH_SHORT).show()
        }
    }
}
