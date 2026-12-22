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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LinkDropApplication

    val preferences: StateFlow<UserPreferences> = app.settingsDataStore
        .preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val engineUpdateState: StateFlow<EngineUpdateState> = app.engineUpdateState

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
            Toast.makeText(app, "Fallback API saved", Toast.LENGTH_SHORT).show()
        }
    }
}
