package com.linkdrop.app.ui.screens.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.ui.components.ActiveDownloadCard
import com.linkdrop.app.ui.components.CompletedDownloadCard
import com.linkdrop.app.ui.components.FailedDownloadCard
import com.linkdrop.app.ui.theme.pressScale
import com.linkdrop.app.util.FileActions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val filter by viewModel.filter.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val items by viewModel.filteredDownloads.collectAsState()
    val allItems by viewModel.allDownloads.collectAsState()
    var searchOpen by remember { mutableStateOf(false) }

    val activeCount = allItems.count { it.status.isActive }
    val completedCount = allItems.count { it.status == DownloadStatus.COMPLETED }
    val failedCount = allItems.count { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }

    fun deleteWithUndo(item: DownloadItem) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.removeFromDbOnly(item)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = "Removed ${item.title.take(28)}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.restore(item)
            } else {
                viewModel.deleteFileNow(item)
            }
        }
    }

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
                        "Clear failed",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (allItems.isNotEmpty()) {
                IconButton(
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) viewModel.onSearchQueryChange("")
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .pressScale(0.92f)
                ) {
                    Icon(
                        imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = if (searchOpen) "Close search" else "Search downloads",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = searchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Filter by title, platform, or format…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = viewModel::onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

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
                        .pressScale(0.95f)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (filter != option) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.selectFilter(option)
                                }
                            }
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val indicatorWidth by animateDpAsState(
                        targetValue = if (selected) 28.dp else 0.dp,
                        animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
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

        AnimatedContent(
            targetState = Triple(filter, items.isEmpty(), query.isNotBlank()),
            contentKey = { "${it.first}_${it.second}_${it.third}" },
            transitionSpec = {
                ContentTransform(
                    targetContentEnter = fadeIn(tween(150)),
                    initialContentExit = fadeOut(tween(110))
                )
            },
            label = "downloadsContentTransition"
        ) { (currentFilter, isEmpty, isSearching) ->
            if (isEmpty) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isSearching) "No matching downloads"
                        else when (currentFilter) {
                            DownloadsFilter.ACTIVE -> "Nothing active yet"
                            DownloadsFilter.COMPLETED -> "No saved files yet"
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
                        when (currentFilter) {
                            DownloadsFilter.ACTIVE -> ActiveDownloadCard(
                                item = item,
                                onPauseResume = viewModel::pauseOrResume,
                                onCancel = viewModel::cancel,
                                modifier = Modifier.animateItem()
                            )

                            DownloadsFilter.COMPLETED -> SwipeDeleteWrapper(
                                onDelete = { deleteWithUndo(item) },
                                modifier = Modifier.animateItem()
                            ) {
                                CompletedDownloadCard(
                                    item = item,
                                    onOpen = { FileActions.openFile(context, it.filePath) },
                                    onShare = { FileActions.shareFile(context, it.filePath) },
                                    onDelete = ::deleteWithUndo
                                )
                            }

                            DownloadsFilter.FAILED -> SwipeDeleteWrapper(
                                onDelete = { deleteWithUndo(item) },
                                modifier = Modifier.animateItem()
                            ) {
                                FailedDownloadCard(
                                    item = item,
                                    onRetry = viewModel::retry,
                                    onDelete = ::deleteWithUndo
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeDeleteWrapper(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onDelete()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        content = { content() }
    )
}
