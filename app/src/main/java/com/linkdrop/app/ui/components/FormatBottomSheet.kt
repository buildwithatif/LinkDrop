package com.linkdrop.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.linkdrop.app.domain.model.DownloadOptions
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.PlaylistEntry
import com.linkdrop.app.ui.theme.TabularLabelStyle
import com.linkdrop.app.ui.theme.pressScale
import com.linkdrop.app.util.Formatters

sealed interface SheetUiState {
    data object Idle : SheetUiState
    data class Loading(val url: String, val step: String = "Resolving…") : SheetUiState
    data class Ready(
        val metadata: MediaMetadata,
        val alreadySavedPath: String? = null
    ) : SheetUiState
    data class Error(
        val url: String,
        val message: String,
        val rawLog: String = "",
        val showUpdateEngine: Boolean = false,
        val showCobaltHint: Boolean = false
    ) : SheetUiState
}

@Composable
fun FormatSheetContent(
    state: SheetUiState,
    fastDownloadEnabled: Boolean,
    preferredVideoLabel: String,
    onToggleFastDownload: (Boolean) -> Unit,
    onSelectFormat: (MediaMetadata, MediaFormatOption, DownloadOptions) -> Unit,
    onSelectPlaylist: (MediaMetadata, List<PlaylistEntry>, MediaFormatOption, DownloadOptions) -> Unit,
    onQuickDownload: (String) -> Unit,
    onRetry: (String) -> Unit,
    onUpdateEngine: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        // Ultra-minimal header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state is SheetUiState.Ready && state.metadata.isPlaylist) "Playlist" else "LinkDrop",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (state is SheetUiState.Ready) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = state.metadata.extractionTier.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        androidx.compose.animation.AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                androidx.compose.animation.ContentTransform(
                    targetContentEnter = androidx.compose.animation.fadeIn(
                        animationSpec = androidx.compose.animation.core.tween(
                            durationMillis = 180,
                            easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
                        )
                    ) + androidx.compose.animation.scaleIn(
                        initialScale = 0.98f,
                        animationSpec = androidx.compose.animation.core.tween(
                            durationMillis = 180,
                            easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
                        )
                    ),
                    initialContentExit = androidx.compose.animation.fadeOut(
                        animationSpec = androidx.compose.animation.core.tween(durationMillis = 120)
                    )
                )
            },
            label = "sheetStateTransition"
        ) { targetState ->
            when (targetState) {
                SheetUiState.Idle -> Unit

                is SheetUiState.Loading -> {
                    FormatSheetLoading(
                        url = targetState.url,
                        stepText = targetState.step,
                        defaultQualityLabel = preferredVideoLabel,
                        onQuickDownload = { onQuickDownload(targetState.url) }
                    )
                }

                is SheetUiState.Error -> {
                    var showLog by remember(targetState.rawLog) { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = targetState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onRetry(targetState.url) },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Retry", style = MaterialTheme.typography.labelLarge)
                            }
                            TextButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("LinkDrop URL", targetState.url))
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("Copy link", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (targetState.showUpdateEngine) {
                                TextButton(onClick = onUpdateEngine) {
                                    Text("Update yt-dlp", color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            if (targetState.rawLog.isNotBlank()) {
                                Spacer(modifier = Modifier.weight(1f))
                                TextButton(onClick = { showLog = !showLog }) {
                                    Text(
                                        if (showLog) "Hide" else "Details",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = showLog && targetState.rawLog.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = targetState.rawLog,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("LinkDrop Log", targetState.rawLog))
                                        Toast.makeText(context, "Log copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text("Copy log", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (targetState.showCobaltHint) {
                            TextButton(onClick = onOpenSettings) {
                                Text("Configure Cobalt fallback in Settings →", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                is SheetUiState.Ready -> {
                    val meta = targetState.metadata
                    if (meta.isPlaylist && meta.playlistEntries.isNotEmpty()) {
                        PlaylistSheetBody(
                            metadata = meta,
                            preferredVideoLabel = preferredVideoLabel,
                            onDownloadSelected = onSelectPlaylist
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            targetState.alreadySavedPath?.let { existingPath ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable {
                                            com.linkdrop.app.util.FileActions.openFile(context, existingPath)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Already saved on device",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Open →",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            SingleMediaSheetBody(
                                metadata = meta,
                                fastDownloadEnabled = fastDownloadEnabled,
                                preferredVideoLabel = preferredVideoLabel,
                                onToggleFastDownload = onToggleFastDownload,
                                onSelectFormat = onSelectFormat
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleMediaSheetBody(
    metadata: MediaMetadata,
    fastDownloadEnabled: Boolean,
    preferredVideoLabel: String,
    onToggleFastDownload: (Boolean) -> Unit,
    onSelectFormat: (MediaMetadata, MediaFormatOption, DownloadOptions) -> Unit
) {
    val videoOptions = remember(metadata) { metadata.formats.filter { it.kind == MediaKind.VIDEO } }
    val audioOptions = remember(metadata) { metadata.formats.filter { it.kind == MediaKind.AUDIO } }

    var activeKind by remember(metadata) {
        mutableStateOf(if (videoOptions.isNotEmpty()) MediaKind.VIDEO else MediaKind.AUDIO)
    }
    val visibleOptions = if (activeKind == MediaKind.VIDEO) videoOptions else audioOptions

    var selectedOption by remember(metadata, activeKind) {
        val defaultMatch = if (activeKind == MediaKind.VIDEO) {
            visibleOptions.firstOrNull { it.label == preferredVideoLabel }
                ?: visibleOptions.firstOrNull { it.isBestDefault }
                ?: visibleOptions.lastOrNull()
        } else {
            visibleOptions.firstOrNull()
        }
        mutableStateOf(defaultMatch)
    }

    var optionsExpanded by remember { mutableStateOf(false) }
    var embedSubtitles by remember { mutableStateOf(false) }
    var trimStart by remember { mutableStateOf("") }
    var trimEnd by remember { mutableStateOf("") }

    val currentOptions = DownloadOptions(
        embedSubtitles = embedSubtitles && activeKind == MediaKind.VIDEO,
        trimStart = trimStart,
        trimEnd = trimEnd
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
    // Minimal media header
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (!metadata.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = metadata.thumbnailUrl,
                    contentDescription = metadata.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.VideoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (metadata.durationSeconds > 0L) {
                Text(
                    text = Formatters.formatDuration(metadata.durationSeconds),
                    style = TabularLabelStyle,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = metadata.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(metadata.platform.displayName, metadata.uploader?.takeIf { it.isNotBlank() })
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    // Minimal text tabs
    if (videoOptions.isNotEmpty() && audioOptions.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            MinimalTab("Video", activeKind == MediaKind.VIDEO) { activeKind = MediaKind.VIDEO }
            MinimalTab("Audio", activeKind == MediaKind.AUDIO) { activeKind = MediaKind.AUDIO }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }

    // Flat hairline-divided quality rows
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        visibleOptions.forEachIndexed { index, option ->
            val selected = selectedOption?.id == option.id
            val sizeText = option.fileSizeBytes?.let { Formatters.formatBytes(it) }.orEmpty()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        selectedOption = option
                        if (fastDownloadEnabled && !optionsExpanded) {
                            onSelectFormat(metadata, option, currentOptions)
                        }
                    }
                    .padding(vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = option.subLabel.ifBlank { option.extension.uppercase() },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.weight(1f))
                if (sizeText.isNotBlank()) {
                    Text(
                        text = sizeText,
                        style = TabularLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (index < visibleOptions.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
    }

    // Collapsible Trim / Subtitles / Instant-tap options (stays hidden until tapped!)
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = 24.dp)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { optionsExpanded = !optionsExpanded }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val summary = buildList {
            if (embedSubtitles && activeKind == MediaKind.VIDEO) add("Subs")
            if (currentOptions.hasTrim) add("Trim")
            if (fastDownloadEnabled) add("1-tap")
        }.joinToString(" · ").ifBlank { "Trim, subtitles & options" }
        Text(
            text = summary,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (optionsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }

    AnimatedVisibility(visible = optionsExpanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (activeKind == MediaKind.VIDEO) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Embed subtitles (EN)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = embedSubtitles, onCheckedChange = { embedSubtitles = it })
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = trimStart,
                    onValueChange = { trimStart = it },
                    label = { Text("Start") },
                    placeholder = { Text("0:00") },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = trimEnd,
                    onValueChange = { trimEnd = it },
                    label = { Text("End") },
                    placeholder = { Text("1:30") },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Instant download on tap", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = fastDownloadEnabled, onCheckedChange = onToggleFastDownload)
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    val chosen = selectedOption ?: visibleOptions.firstOrNull()
    if (chosen != null) {
        Button(
            onClick = { onSelectFormat(metadata, chosen, currentOptions) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(48.dp)
                .pressScale(0.975f),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = if (currentOptions.hasTrim) "Download Clip · ${chosen.label}" else "Download ${chosen.label}",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
    }
}

@Composable
private fun PlaylistSheetBody(
    metadata: MediaMetadata,
    preferredVideoLabel: String,
    onDownloadSelected: (MediaMetadata, List<PlaylistEntry>, MediaFormatOption, DownloadOptions) -> Unit
) {
    val selectedIds = remember(metadata) {
        mutableStateListOf<String>().apply {
            addAll(metadata.playlistEntries.map { it.id })
        }
    }
    var selectedFormat by remember(metadata) {
        mutableStateOf(
            metadata.formats.firstOrNull { it.label == preferredVideoLabel }
                ?: metadata.formats.firstOrNull { it.isBestDefault }
                ?: metadata.formats.first()
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = metadata.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${selectedIds.size} of ${metadata.playlistEntries.size} selected",
                    style = TabularLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = {
                if (selectedIds.size == metadata.playlistEntries.size) {
                    selectedIds.clear()
                } else {
                    selectedIds.clear()
                    selectedIds.addAll(metadata.playlistEntries.map { it.id })
                }
            }) {
                Text(if (selectedIds.size == metadata.playlistEntries.size) "None" else "All")
            }
        }

        // Format selector row
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            metadata.formats.forEach { fmt ->
                val isSel = selectedFormat.id == fmt.id
                Text(
                    text = fmt.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { selectedFormat = fmt }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
        ) {
            items(metadata.playlistEntries, key = { it.id }) { entry ->
                val checked = entry.id in selectedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (checked) selectedIds.remove(entry.id) else selectedIds.add(entry.id)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            if (checked) selectedIds.remove(entry.id) else selectedIds.add(entry.id)
                        }
                    )
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (entry.durationSeconds > 0L) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = Formatters.formatDuration(entry.durationSeconds),
                            style = TabularLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                val chosen = metadata.playlistEntries.filter { it.id in selectedIds }
                if (chosen.isNotEmpty()) {
                    onDownloadSelected(metadata, chosen, selectedFormat, DownloadOptions())
                }
            },
            enabled = selectedIds.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = "Download ${selectedIds.size} items · ${selectedFormat.label}",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun MinimalTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .pressScale(0.95f)
            .clickable(
                role = androidx.compose.ui.semantics.Role.Tab,
                onClick = {
                    if (!selected) {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                }
            )
            .padding(vertical = 10.dp),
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
            targetValue = if (selected) 32.dp else 0.dp,
            animationSpec = androidx.compose.animation.core.spring(
                stiffness = 500f,
                dampingRatio = 0.8f
            ),
            label = "sheetTabIndicator"
        )
        Box(
            modifier = Modifier
                .width(indicatorWidth)
                .height(1.5.dp)
                .background(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent)
        )
    }
}
