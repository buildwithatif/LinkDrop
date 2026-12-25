package com.linkdrop.app.ui.screens.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.ui.components.ActiveDownloadCard
import com.linkdrop.app.ui.components.CompletedDownloadCard
import com.linkdrop.app.ui.components.FailedDownloadCard
import com.linkdrop.app.util.FileActions

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val filter by viewModel.filter.collectAsState()
    val items by viewModel.filteredDownloads.collectAsState()
    val allItems by viewModel.allDownloads.collectAsState()

    val activeCount = allItems.count { it.status.isActive }
    val completedCount = allItems.count { it.status == DownloadStatus.COMPLETED }
    val failedCount = allItems.count { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 24.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Downloads",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f)
            )
            if (filter == DownloadsFilter.FAILED && failedCount > 0) {
                TextButton(onClick = viewModel::clearFailed) {
                    Text(
                        "Clear",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            DownloadsFilter.entries.forEach { option ->
                val count = when (option) {
                    DownloadsFilter.ACTIVE -> activeCount
                    DownloadsFilter.COMPLETED -> completedCount
                    DownloadsFilter.FAILED -> failedCount
                }
                val selected = filter == option
                val label = if (count > 0) "${option.label} $count" else option.label
                Column(
                    modifier = Modifier
                        .clickable { viewModel.selectFilter(option) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val indicatorWidth by androidx.compose.animation.core.animateDpAsState(
                        targetValue = if (selected) 28.dp else 0.dp,
                        animationSpec = androidx.compose.animation.core.spring(
                            stiffness = 500f,
                            dampingRatio = 0.8f
                        ),
                        label = "tabIndicator"
                    )
                    Box(
                        modifier = Modifier
                            .width(indicatorWidth)
                            .height(1.5.dp)
                            .background(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when (filter) {
                        DownloadsFilter.ACTIVE -> "Nothing active"
                        DownloadsFilter.COMPLETED -> "No saved files"
                        DownloadsFilter.FAILED -> "No errors"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 4.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    when (filter) {
                        DownloadsFilter.ACTIVE -> ActiveDownloadCard(
                            item = item,
                            onPauseResume = viewModel::pauseOrResume,
                            onCancel = viewModel::cancel
                        )

                        DownloadsFilter.COMPLETED -> CompletedDownloadCard(
                            item = item,
                            onOpen = { FileActions.openFile(context, it.filePath) },
                            onShare = { FileActions.shareFile(context, it.filePath) },
                            onDelete = viewModel::delete
                        )

                        DownloadsFilter.FAILED -> FailedDownloadCard(
                            item = item,
                            onRetry = viewModel::retry,
                            onDelete = viewModel::delete
                        )
                    }
                }
            }
        }
    }
}
