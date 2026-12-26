package com.linkdrop.app.ui.screens.home

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linkdrop.app.EngineUpdateState
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.model.DefaultVideoQuality
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadOptions
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.PlaylistEntry
import com.linkdrop.app.domain.model.SourcePlatform
import com.linkdrop.app.domain.model.UserPreferences
import com.linkdrop.app.service.DownloadService
import com.linkdrop.app.ui.components.SheetUiState
import com.linkdrop.app.util.AppReleaseInfo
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
        .recentDownloads(4)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val preferences: StateFlow<UserPreferences> = app.settingsDataStore
        .preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val engineUpdateState: StateFlow<EngineUpdateState> = app.engineUpdateState
    val availableAppUpdate: StateFlow<AppReleaseInfo?> = app.availableAppUpdate
    val appUpdateState: StateFlow<com.linkdrop.app.AppUpdateState> = app.appUpdateState

    fun startAppUpdateDownload(info: AppReleaseInfo) = app.startAppUpdateDownload(info)
    fun cancelAppUpdateDownload() = app.cancelAppUpdateDownload()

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
            Toast.makeText(app, "Enter a valid link", Toast.LENGTH_SHORT).show()
            return
        }
        _urlInput.value = cleaned
        _isSheetVisible.value = true
        _sheetState.value = SheetUiState.Loading(cleaned, "Starting…")
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val result = app.extractorRouter.resolve(cleaned) { step ->
                if (_sheetState.value is SheetUiState.Loading) {
                    _sheetState.value = SheetUiState.Loading(cleaned, step)
                }
            }
            result.onSuccess { meta ->
                val duplicate = app.downloadRepository.findCompletedByUrl(meta.cleanedUrl)
                val showDuplicate = duplicate != null &&
                    com.linkdrop.app.util.FileActions.mediaExists(app, duplicate.filePath)
                _sheetState.value = SheetUiState.Ready(
                    metadata = meta,
                    alreadySavedPath = if (showDuplicate) duplicate?.filePath else null
                )
            }.onFailure { err ->
                val rawErr = err.message.orEmpty()
                val isIgWall = Formatters.isInstagramLoginWall(rawErr)
                _sheetState.value = SheetUiState.Error(
                    url = cleaned,
                    message = Formatters.humanReadableError(rawErr),
                    rawLog = rawErr,
                    showUpdateEngine = Formatters.isOutdatedEngineError(rawErr) && !isIgWall,
                    showCobaltHint = isIgWall
                )
            }
        }
    }

    fun removeFromDbOnly(item: DownloadItem) {
        viewModelScope.launch {
            app.downloadRepository.deleteById(item.id)
        }
    }

    fun deleteFileNow(item: DownloadItem) {
        if (item.status == DownloadStatus.COMPLETED) {
            viewModelScope.launch {
                com.linkdrop.app.util.FileActions.deleteFileQuietly(app, item.filePath)
            }
        }
    }

    fun restoreItem(item: DownloadItem) {
        viewModelScope.launch {
            app.downloadRepository.restore(item)
        }
    }

    fun quickDownload(url: String) {
        fetchJob?.cancel()
        viewModelScope.launch {
            val prefs = app.settingsDataStore.current()
            val quality = prefs.defaultVideoQuality
            val platform = SourcePlatform.fromUrl(url)
            val selector = when (quality) {
                DefaultVideoQuality.Q_360P -> "bestvideo[height<=360][ext=mp4]+bestaudio[ext=m4a]/best[height<=360]/best"
                DefaultVideoQuality.Q_480P -> "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/best[height<=480]/best"
                DefaultVideoQuality.Q_720P -> "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720]/best"
                DefaultVideoQuality.Q_1080P -> "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080]/best"
                DefaultVideoQuality.Q_BEST -> "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
            }
            val item = DownloadItem(
                sourceUrl = url,
                title = "${platform.displayName} Video",
                platform = platform,
                formatLabel = quality.label,
                formatExtension = "mp4",
                mediaKind = MediaKind.VIDEO,
                ytDlpFormatSelector = selector,
                status = DownloadStatus.QUEUED
            )
            val id = app.downloadRepository.enqueueQuick(item)
            DownloadService.enqueue(app, id)
            Toast.makeText(app, "Started ${quality.label}", Toast.LENGTH_SHORT).show()
            dismissSheet()
        }
    }

    fun updateEngineFromSheet() {
        viewModelScope.launch {
            val res = app.updateYoutubeDlNow(silent = false)
            res.onSuccess { msg ->
                Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(app, err.localizedMessage ?: "Update failed", Toast.LENGTH_LONG).show()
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

    fun enqueueFormat(metadata: MediaMetadata, option: MediaFormatOption, options: DownloadOptions) {
        viewModelScope.launch {
            val id = app.downloadRepository.enqueue(metadata, option, options)
            DownloadService.enqueue(app, id)
            Toast.makeText(app, "Downloading ${option.label}", Toast.LENGTH_SHORT).show()
            dismissSheet()
        }
    }

    fun enqueuePlaylist(
        metadata: MediaMetadata,
        entries: List<PlaylistEntry>,
        option: MediaFormatOption,
        options: DownloadOptions
    ) {
        viewModelScope.launch {
            val ids = app.downloadRepository.enqueuePlaylistEntries(metadata, entries, option, options)
            DownloadService.enqueueAll(app, ids)
            Toast.makeText(app, "Queued ${ids.size} items", Toast.LENGTH_SHORT).show()
            dismissSheet()
        }
    }
}
