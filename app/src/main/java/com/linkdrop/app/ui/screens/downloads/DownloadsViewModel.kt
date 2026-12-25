package com.linkdrop.app.ui.screens.downloads

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.service.DownloadService
import com.linkdrop.app.util.FileActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadsFilter(val label: String) {
    ACTIVE("Active"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

class DownloadsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LinkDropApplication

    private val _filter = MutableStateFlow(DownloadsFilter.ACTIVE)
    val filter: StateFlow<DownloadsFilter> = _filter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val allDownloads: StateFlow<List<DownloadItem>> = app.downloadRepository
        .allDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredDownloads: StateFlow<List<DownloadItem>> = combine(
        allDownloads,
        _filter,
        _searchQuery
    ) { items, tab, query ->
        val byTab = when (tab) {
            DownloadsFilter.ACTIVE -> items.filter { it.status.isActive }
            DownloadsFilter.COMPLETED -> items.filter { it.status == DownloadStatus.COMPLETED }
            DownloadsFilter.FAILED -> items.filter {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
            }
        }
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) byTab
        else byTab.filter {
            it.title.lowercase().contains(trimmed) ||
                it.platform.displayName.lowercase().contains(trimmed) ||
                it.formatExtension.lowercase().contains(trimmed)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectFilter(filter: DownloadsFilter) {
        _filter.value = filter
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun pauseOrResume(item: DownloadItem) {
        if (item.status == DownloadStatus.PAUSED) {
            DownloadService.resume(app, item.id)
        } else {
            DownloadService.pause(app, item.id)
        }
    }

    fun cancel(item: DownloadItem) {
        DownloadService.cancel(app, item.id)
    }

    fun retry(item: DownloadItem) {
        DownloadService.resume(app, item.id)
    }

    fun removeFromDbOnly(item: DownloadItem) {
        viewModelScope.launch {
            app.downloadRepository.deleteById(item.id)
        }
    }

    fun deleteFileNow(item: DownloadItem) {
        if (item.status == DownloadStatus.COMPLETED) {
            viewModelScope.launch {
                FileActions.deleteFileQuietly(app, item.filePath)
            }
        }
    }

    fun restore(item: DownloadItem) {
        viewModelScope.launch {
            app.downloadRepository.restore(item)
        }
    }

    fun clearFailed() {
        viewModelScope.launch {
            app.downloadRepository.clearFailed()
        }
    }
}
