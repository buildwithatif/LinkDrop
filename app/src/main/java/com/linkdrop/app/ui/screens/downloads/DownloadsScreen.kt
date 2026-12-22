package com.linkdrop.app.ui.screens.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            .padding(top = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Downloads",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f)
            )
            if (filter == DownloadsFilter.FAILED && failedCount > 0) {
                TextButton(onClick = viewModel::clearFailed) {
                    Text("Clear all")
                }
            }
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            DownloadsFilter.entries.forEachIndexed { index, option ->
                val count = when (option) {
                    DownloadsFilter.ACTIVE -> activeCount
                    DownloadsFilter.COMPLETED -> completedCount
                    DownloadsFilter.FAILED -> failedCount
                }
                SegmentedButton(
                    selected = filter == option,
                    onClick = { viewModel.selectFilter(option) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = DownloadsFilter.entries.size
                    ),
                    label = {
                        Text(if (count > 0) "${option.label} ($count)" else option.label)
                    }
                )
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = when (filter) {
                            DownloadsFilter.ACTIVE -> "No active downloads"
                            DownloadsFilter.COMPLETED -> "No completed downloads yet"
                            DownloadsFilter.FAILED -> "No failed downloads"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.size(2.dp))
                    Text(
                        text = "Share any link from YouTube, Instagram, X, or Chrome to LinkDrop.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
