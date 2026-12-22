package com.linkdrop.app.ui.screens.home

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.UserPreferences
import com.linkdrop.app.service.DownloadService
import com.linkdrop.app.ui.components.SheetUiState
import com.linkdrop.app.util.Formatters
import com.linkdrop.app.util.UrlParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LinkDropApplication

    val recentDownloads: StateFlow<List<DownloadItem>> = app.downloadRepository
        .recentDownloads(3)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val preferences: StateFlow<UserPreferences> = app.settingsDataStore
        .preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _clipboardUrl = MutableStateFlow<String?>(null)
    val clipboardUrl: StateFlow<String?> = _clipboardUrl.asStateFlow()

    private val _sheetState = MutableStateFlow<SheetUiState>(SheetUiState.Idle)
    val sheetState: StateFlow<SheetUiState> = _sheetState.asStateFlow()

    private val _isSheetVisible = MutableStateFlow(false)
    val isSheetVisible: StateFlow<Boolean> = _isSheetVisible.asStateFlow()

    private var fetchJob: Job? = null
    private var lastDismissedClipboardUrl: String? = null

    fun onUrlInputChange(value: String) {
        _urlInput.value = value
    }

    fun onClipboardDetected(rawText: String?) {
        val url = UrlParser.extractFirstUrl(rawText)
        if (url != null && url != lastDismissedClipboardUrl) {
            _clipboardUrl.value = url
        }
    }

    fun dismissClipboardCard() {
        lastDismissedClipboardUrl = _clipboardUrl.value
        _clipboardUrl.value = null
    }

    fun clearInput() {
        _urlInput.value = ""
    }

    fun fetchUrl(raw: String) {
        val cleaned = UrlParser.extractFirstUrl(raw)
        if (cleaned == null) {
            Toast.makeText(app, "Enter a valid http/https link", Toast.LENGTH_SHORT).show()
            return
        }
        _urlInput.value = cleaned
        _isSheetVisible.value = true
        _sheetState.value = SheetUiState.Loading(cleaned)
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val result = app.extractorRouter.resolve(cleaned)
            result.onSuccess { meta ->
                _sheetState.value = SheetUiState.Ready(meta)
            }.onFailure { err ->
                _sheetState.value = SheetUiState.Error(
                    url = cleaned,
                    message = Formatters.humanReadableError(err.message)
                )
            }
        }
    }

    fun dismissSheet() {
        fetchJob?.cancel()
        _isSheetVisible.value = false
        _sheetState.value = SheetUiState.Idle
    }

    fun setFastDownloadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.settingsDataStore.setFastDownloadEnabled(enabled)
        }
    }

    fun enqueueFormat(metadata: MediaMetadata, option: MediaFormatOption) {
        viewModelScope.launch {
            val id = app.downloadRepository.enqueue(metadata, option)
            DownloadService.enqueue(app, id)
            Toast.makeText(app, "Downloading ${option.label}...", Toast.LENGTH_SHORT).show()
            dismissSheet()
        }
    }
}
