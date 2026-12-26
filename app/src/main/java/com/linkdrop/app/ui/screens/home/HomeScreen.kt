package com.linkdrop.app.ui.screens.home

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.linkdrop.app.EngineUpdateState
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.domain.model.SourcePlatform
import com.linkdrop.app.service.DownloadService
import com.linkdrop.app.ui.components.ActiveDownloadCard
import com.linkdrop.app.ui.components.CompletedDownloadCard
import com.linkdrop.app.ui.components.FailedDownloadCard
import com.linkdrop.app.ui.components.FormatSheetContent
import com.linkdrop.app.ui.theme.SectionLabelStyle
import com.linkdrop.app.ui.theme.StatusLive
import com.linkdrop.app.ui.theme.TabularLabelStyle
import com.linkdrop.app.ui.theme.pressScale
import com.linkdrop.app.util.FileActions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    snackbarHostState: SnackbarHostState,
    onNavigateToDownloads: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val urlInput by viewModel.urlInput.collectAsState()
    val clipboardUrl by viewModel.clipboardUrl.collectAsState()
    val recent by viewModel.recentDownloads.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val engineState by viewModel.engineUpdateState.collectAsState()
    val appUpdate by viewModel.availableAppUpdate.collectAsState()
    val appUpdateState by viewModel.appUpdateState.collectAsState()
    val sheetState by viewModel.sheetState.collectAsState()
    val isSheetVisible by viewModel.isSheetVisible.collectAsState()
    var showUpdateSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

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
                viewModel.restoreItem(item)
            } else {
                viewModel.deleteFileNow(item)
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Ultra-minimal header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LinkDrop",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.weight(1f))
                val isUpdating = engineState is EngineUpdateState.Checking
                Row(
                    modifier = Modifier
                        .pressScale(0.95f)
                        .clickable(onClick = onNavigateToSettings)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isUpdating -> MaterialTheme.colorScheme.onSurfaceVariant
                                    prefs.ytDlpVersion.startsWith("2025.") || prefs.ytDlpVersion == "Bundled" ->
                                        MaterialTheme.colorScheme.error
                                    else -> StatusLive
                                }
                            )
                    )
                    Text(
                        text = if (isUpdating) "updating" else prefs.ytDlpVersion,
                        style = TabularLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Subtle in-app update notice (only shown when newer GitHub release exists)
        appUpdate?.let { release ->
            item {
                val actionLabel = when (val st = appUpdateState) {
                    is com.linkdrop.app.AppUpdateState.Downloading -> "${(st.progress * 100).toInt()}%"
                    is com.linkdrop.app.AppUpdateState.ReadyToInstall -> "Install →"
                    else -> "Update →"
                }
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScale(0.985f)
                            .clickable { showUpdateSheet = true }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Update available · ${release.tagName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = actionLabel,
                            style = TabularLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        // Clean borderless URL composer with generous spacing
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (urlInput.isEmpty()) {
                            Text(
                                text = "Paste a link…",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            )
                        }
                        BasicTextField(
                            value = urlInput,
                            onValueChange = viewModel::onUrlInputChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.fetchUrl(urlInput)
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (urlInput.isNotEmpty()) {
                        IconButton(
                            onClick = viewModel::clearInput,
                            modifier = Modifier
                                .size(44.dp)
                                .pressScale(0.92f)
                        ) {
                            Icon(
                                Icons.Rounded.Clear,
                                contentDescription = "Clear link",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val pasted = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                if (!pasted.isNullOrBlank()) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.onUrlInputChange(pasted.trim())
                                }
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .pressScale(0.92f)
                        ) {
                            Icon(
                                Icons.Rounded.ContentPaste,
                                contentDescription = "Paste link",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (urlInput.isBlank()) {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val pasted = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            if (!pasted.isNullOrBlank()) {
                                viewModel.fetchUrl(pasted)
                            }
                        } else {
                            viewModel.fetchUrl(urlInput)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .pressScale(0.975f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = if (urlInput.isBlank()) "Paste & Fetch" else "Fetch",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                // Quiet clipboard suggestion line
                AnimatedVisibility(
                    visible = clipboardUrl != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    clipboardUrl?.let { detectedUrl ->
                        val platform = SourcePlatform.fromUrl(detectedUrl)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScale(0.985f)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.fetchUrl(detectedUrl)
                                }
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Copied · ${platform.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = detectedUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = viewModel::dismissClipboardCard,
                                modifier = Modifier
                                    .size(40.dp)
                                    .pressScale(0.92f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss clipboard link",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quiet hairline-divided recent list
        if (recent.isNotEmpty()) {
            item {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RECENT",
                            style = SectionLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onNavigateToDownloads) {
                            Text(
                                text = "View all",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            items(recent, key = { it.id }) { item ->
                when {
                    item.status.isActive -> ActiveDownloadCard(
                        item = item,
                        onPauseResume = {
                            if (it.status == DownloadStatus.PAUSED) DownloadService.resume(context, it.id)
                            else DownloadService.pause(context, it.id)
                        },
                        onCancel = { DownloadService.cancel(context, it.id) },
                        modifier = Modifier.animateItem()
                    )

                    item.status == DownloadStatus.COMPLETED -> CompletedDownloadCard(
                        item = item,
                        onOpen = { FileActions.openFile(context, it.filePath) },
                        onShare = { FileActions.shareFile(context, it.filePath) },
                        onDelete = ::deleteWithUndo,
                        modifier = Modifier.animateItem()
                    )

                    else -> FailedDownloadCard(
                        item = item,
                        onRetry = { DownloadService.resume(context, it.id) },
                        onDelete = ::deleteWithUndo,
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    if (isSheetVisible) {
        val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::dismissSheet,
            sheetState = modalState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
        ) {
            FormatSheetContent(
                state = sheetState,
                fastDownloadEnabled = prefs.fastDownloadEnabled,
                preferredVideoLabel = prefs.defaultVideoQuality.label,
                onToggleFastDownload = viewModel::setFastDownloadEnabled,
                onSelectFormat = viewModel::enqueueFormat,
                onSelectPlaylist = viewModel::enqueuePlaylist,
                onQuickDownload = viewModel::quickDownload,
                onRetry = viewModel::fetchUrl,
                onUpdateEngine = viewModel::updateEngineFromSheet,
                onOpenSettings = {
                    viewModel.dismissSheet()
                    onNavigateToSettings()
                },
                onDismiss = viewModel::dismissSheet
            )
        }
    }

    if (showUpdateSheet) {
        appUpdate?.let { release ->
            com.linkdrop.app.ui.components.AppUpdateBottomSheet(
                releaseInfo = release,
                updateState = appUpdateState,
                onStartDownload = viewModel::startAppUpdateDownload,
                onCancelDownload = viewModel::cancelAppUpdateDownload,
                onDismiss = { showUpdateSheet = false }
            )
        }
    }
}
