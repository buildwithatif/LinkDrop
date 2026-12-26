package com.linkdrop.app.ui.share

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.linkdrop.app.util.Formatters
import com.linkdrop.app.util.UrlParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ShareViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LinkDropApplication

    val preferences: StateFlow<UserPreferences> = app.settingsDataStore
        .preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    private val _sheetState = MutableStateFlow<SheetUiState>(SheetUiState.Idle)
    val sheetState: StateFlow<SheetUiState> = _sheetState.asStateFlow()

    private val _finishEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finishEvent: SharedFlow<Unit> = _finishEvent.asSharedFlow()

    private var fetchJob: Job? = null

    fun processSharedText(rawText: String?) {
        val cleaned = UrlParser.extractFirstUrl(rawText)
        if (cleaned == null) {
            Toast.makeText(app, "No valid link found", Toast.LENGTH_SHORT).show()
            _finishEvent.tryEmit(Unit)
            return
        }

        viewModelScope.launch {
            val prefs = app.settingsDataStore.current()
            if (prefs.autoDownloadMode) {
                enqueueQuickDownload(cleaned, prefs.defaultVideoQuality)
                return@launch
            }
            resolveForSheet(cleaned, prefs.fastDownloadEnabled, prefs.defaultVideoQuality)
        }
    }

    fun retry(url: String) {
        viewModelScope.launch {
            val prefs = app.settingsDataStore.current()
            resolveForSheet(url, prefs.fastDownloadEnabled, prefs.defaultVideoQuality)
        }
    }

    fun quickDownload(url: String) {
        fetchJob?.cancel()
        viewModelScope.launch {
            val prefs = app.settingsDataStore.current()
            enqueueQuickDownload(url, prefs.defaultVideoQuality)
        }
    }

    fun updateEngine() {
        viewModelScope.launch {
            val res = app.updateYoutubeDlNow(silent = false)
            res.onSuccess { msg ->
                Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(app, err.localizedMessage ?: "Update failed", Toast.LENGTH_LONG).show()
            }
        }
    }

    private suspend fun enqueueQuickDownload(url: String, quality: DefaultVideoQuality) {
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
        _finishEvent.tryEmit(Unit)
    }

    private fun resolveForSheet(
        url: String,
        fastDownloadEnabled: Boolean,
        preferredQuality: DefaultVideoQuality
    ) {
        _sheetState.value = SheetUiState.Loading(url, "Starting…")
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val result = app.extractorRouter.resolve(url) { step ->
                if (_sheetState.value is SheetUiState.Loading) {
                    _sheetState.value = SheetUiState.Loading(url, step)
                }
            }
            result.onSuccess { meta ->
                if (fastDownloadEnabled && !meta.isPlaylist) {
                    val match = pickPreferredFormat(meta, preferredQuality)
                    if (match != null) {
                        enqueueAndFinish(meta, match, DownloadOptions())
                        return@onSuccess
                    }
                }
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
                    url = url,
                    message = Formatters.humanReadableError(rawErr),
                    rawLog = rawErr,
                    showUpdateEngine = Formatters.isOutdatedEngineError(rawErr) && !isIgWall,
                    showCobaltHint = isIgWall
                )
            }
        }
    }

    private fun pickPreferredFormat(
        metadata: MediaMetadata,
        preferredQuality: DefaultVideoQuality
    ): MediaFormatOption? {
        val videoFormats = metadata.formats.filter { it.kind == MediaKind.VIDEO }
        if (videoFormats.isEmpty()) return metadata.formats.firstOrNull()
        val maxH = preferredQuality.maxHeight ?: return videoFormats.maxByOrNull { it.height ?: 0 }
        return videoFormats.firstOrNull { it.height != null && it.height == maxH }
            ?: videoFormats.filter { (it.height ?: 0) <= maxH }.maxByOrNull { it.height ?: 0 }
            ?: videoFormats.firstOrNull()
    }

    fun setFastDownloadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.settingsDataStore.setFastDownloadEnabled(enabled)
        }
    }

    fun enqueueAndFinish(metadata: MediaMetadata, option: MediaFormatOption, options: DownloadOptions) {
        viewModelScope.launch {
            val id = app.downloadRepository.enqueue(metadata, option, options)
            DownloadService.enqueue(app, id)
            Toast.makeText(app, "Downloading ${option.label}", Toast.LENGTH_SHORT).show()
            _finishEvent.tryEmit(Unit)
        }
    }

    fun enqueuePlaylistAndFinish(
        metadata: MediaMetadata,
        entries: List<PlaylistEntry>,
        option: MediaFormatOption,
        options: DownloadOptions
    ) {
        viewModelScope.launch {
            val ids = app.downloadRepository.enqueuePlaylistEntries(metadata, entries, option, options)
            DownloadService.enqueueAll(app, ids)
            Toast.makeText(app, "Queued ${ids.size} items", Toast.LENGTH_SHORT).show()
            _finishEvent.tryEmit(Unit)
        }
    }
}
