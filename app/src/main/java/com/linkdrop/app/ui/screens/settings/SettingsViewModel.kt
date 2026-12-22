package com.linkdrop.app.ui.screens.settings

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.model.DefaultAudioFormat
import com.linkdrop.app.domain.model.DefaultVideoQuality
import com.linkdrop.app.domain.model.UserPreferences
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LinkDropApplication

    val preferences: StateFlow<UserPreferences> = app.settingsDataStore
        .preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _engineStatusMessage = MutableStateFlow<String?>(null)
    val engineStatusMessage: StateFlow<String?> = _engineStatusMessage.asStateFlow()

    fun updateYtDlpEngine() {
        if (_isUpdatingEngine.value) return
        _isUpdatingEngine.value = true
        _engineStatusMessage.value = "Checking NIGHTLY channel..."
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val status = YoutubeDL.getInstance().updateYoutubeDL(
                        app,
                        YoutubeDL.UpdateChannel.NIGHTLY
                    )
                    val version = runCatching { YoutubeDL.getInstance().version(app) }
                        .getOrNull()
                        .orEmpty()
                    status to version
                }
            }
            result.onSuccess { (status, version) ->
                val displayVersion = version.ifBlank { "Updated (${status?.name ?: "OK"})" }
                app.settingsDataStore.setYtDlpVersionInfo(
                    version = displayVersion,
                    updatedAtMillis = System.currentTimeMillis()
                )
                val msg = when (status) {
                    YoutubeDL.UpdateStatus.DONE -> "Updated yt-dlp to $displayVersion"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp is already up to date ($displayVersion)"
                    else -> "Engine status: ${status?.name ?: "OK"}"
                }
                _engineStatusMessage.value = msg
                Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                val msg = "Update failed: ${err.localizedMessage ?: "Unknown error"}"
                _engineStatusMessage.value = msg
                Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
            }
            _isUpdatingEngine.value = false
        }
    }

    fun setDefaultVideoQuality(quality: DefaultVideoQuality) {
        viewModelScope.launch { app.settingsDataStore.setDefaultVideoQuality(quality) }
    }

    fun setDefaultAudioFormat(format: DefaultAudioFormat) {
        viewModelScope.launch { app.settingsDataStore.setDefaultAudioFormat(format) }
    }

    fun setTurboAria2c(enabled: Boolean) {
        viewModelScope.launch { app.settingsDataStore.setTurboAria2cEnabled(enabled) }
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
            Toast.makeText(app, "Fallback API settings saved", Toast.LENGTH_SHORT).show()
        }
    }
}
