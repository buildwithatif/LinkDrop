package com.linkdrop.app.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.linkdrop.app.BuildConfig
import com.linkdrop.app.EngineUpdateState
import com.linkdrop.app.domain.model.AppThemeMode
import com.linkdrop.app.domain.model.DefaultAudioFormat
import com.linkdrop.app.domain.model.DefaultVideoQuality
import com.linkdrop.app.ui.theme.TabularLabelStyle
import com.linkdrop.app.util.Formatters
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsState()
    val engineState by viewModel.engineUpdateState.collectAsState()
    val appUpdate by viewModel.availableAppUpdate.collectAsState()
    val appUpdateState by viewModel.appUpdateState.collectAsState()
    val isCheckingApp by viewModel.isCheckingAppUpdate.collectAsState()
    val isUpdating = engineState is EngineUpdateState.Checking
    var showUpdateSheet by remember { mutableStateOf(false) }

    var cobaltUrlDraft by remember { mutableStateOf(prefs.cobaltApiUrl) }
    var cobaltKeyDraft by remember { mutableStateOf(prefs.cobaltApiKey) }

    LaunchedEffect(prefs.cobaltApiUrl, prefs.cobaltApiKey) {
        if (cobaltUrlDraft.isEmpty() && prefs.cobaltApiUrl.isNotEmpty()) {
            cobaltUrlDraft = prefs.cobaltApiUrl
        }
        if (cobaltKeyDraft.isEmpty() && prefs.cobaltApiKey.isNotEmpty()) {
            cobaltKeyDraft = prefs.cobaltApiKey
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium
            )
        }

        // Engine & Updates
        item {
            SectionHeader("ENGINE")
            SettingActionRow(
                title = "yt-dlp",
                subtitle = "Checked ${Formatters.formatDate(prefs.ytDlpLastUpdated)}",
                trailing = if (isUpdating) "Updating…" else prefs.ytDlpVersion,
                onClick = { if (!isUpdating) viewModel.updateYtDlpEngine() }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingToggle(
                title = "Auto-update yt-dlp",
                subtitle = "Nightly check every 24h",
                checked = prefs.autoUpdateYtDlp,
                onCheckedChange = viewModel::setAutoUpdateYtDlp
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val appSubtitle = when (val st = appUpdateState) {
                is com.linkdrop.app.AppUpdateState.Downloading ->
                    "Downloading ${st.info.tagName} (${(st.progress * 100).toInt()}%)"
                is com.linkdrop.app.AppUpdateState.ReadyToInstall ->
                    "${st.info.tagName} ready to install"
                is com.linkdrop.app.AppUpdateState.Error ->
                    st.message
                is com.linkdrop.app.AppUpdateState.UpToDate ->
                    "v${BuildConfig.VERSION_NAME} · Up to date"
                else -> appUpdate?.let { "New release ${it.tagName} available" } ?: "v${BuildConfig.VERSION_NAME}"
            }
            val appTrailing = when {
                isCheckingApp || appUpdateState is com.linkdrop.app.AppUpdateState.Checking -> "Checking…"
                appUpdateState is com.linkdrop.app.AppUpdateState.Downloading -> "View"
                appUpdateState is com.linkdrop.app.AppUpdateState.ReadyToInstall -> "Install →"
                appUpdate != null -> "Update →"
                else -> "Check"
            }
            SettingActionRow(
                title = "LinkDrop app",
                subtitle = appSubtitle,
                trailing = appTrailing,
                onClick = {
                    val info = appUpdate
                    if (info != null) {
                        showUpdateSheet = true
                    } else {
                        viewModel.checkForAppUpdate()
                    }
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingToggle(
                title = "Check app updates",
                subtitle = "Query GitHub Releases on launch",
                checked = prefs.checkAppUpdates,
                onCheckedChange = viewModel::setCheckAppUpdates
            )
        }

        // Theme
        item {
            SectionHeader("APPEARANCE")
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                AppThemeMode.entries.forEach { mode ->
                    MinimalOption(
                        label = mode.label,
                        selected = prefs.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) }
                    )
                }
            }
        }

        // Defaults & Storage
        item {
            SectionHeader("DEFAULTS")
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                DefaultVideoQuality.entries.forEach { quality ->
                    MinimalOption(
                        label = quality.label,
                        selected = prefs.defaultVideoQuality == quality,
                        onClick = { viewModel.setDefaultVideoQuality(quality) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                DefaultAudioFormat.entries.forEach { format ->
                    MinimalOption(
                        label = format.label,
                        selected = prefs.defaultAudioFormat == format,
                        onClick = { viewModel.setDefaultAudioFormat(format) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingToggle(
                title = "Smart folders",
                subtitle = "Movies/LinkDrop & Music/LinkDrop",
                checked = prefs.smartFolders,
                onCheckedChange = viewModel::setSmartFolders
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingToggle(
                title = "Auto-download on share",
                subtitle = "Skip picker and save ${prefs.defaultVideoQuality.label}",
                checked = prefs.autoDownloadMode,
                onCheckedChange = viewModel::setAutoDownloadMode
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingToggle(
                title = "Playlist picker",
                subtitle = "Show track checklist for playlists",
                checked = prefs.includePlaylists,
                onCheckedChange = viewModel::setIncludePlaylists
            )
        }

        // Performance
        item {
            SectionHeader("SPEED")
            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Concurrent fragments (-N)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (prefs.concurrentFragments > 1) {
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.setConcurrentFragments(prefs.concurrentFragments - 1)
                            }
                        },
                        enabled = prefs.concurrentFragments > 1
                    ) { Text("−", style = MaterialTheme.typography.titleMedium) }
                    Text(
                        "${prefs.concurrentFragments}",
                        style = TabularLabelStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = {
                            if (prefs.concurrentFragments < 16) {
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.setConcurrentFragments(prefs.concurrentFragments + 1)
                            }
                        },
                        enabled = prefs.concurrentFragments < 16
                    ) { Text("+", style = MaterialTheme.typography.titleMedium) }
                }
                Slider(
                    value = prefs.concurrentFragments.toFloat(),
                    onValueChange = { viewModel.setConcurrentFragments(it.roundToInt()) },
                    valueRange = 1f..16f,
                    steps = 14
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Parallel downloads",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (prefs.maxConcurrentDownloads > 1) {
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.setMaxConcurrentDownloads(prefs.maxConcurrentDownloads - 1)
                            }
                        },
                        enabled = prefs.maxConcurrentDownloads > 1
                    ) { Text("−", style = MaterialTheme.typography.titleMedium) }
                    Text(
                        "${prefs.maxConcurrentDownloads}",
                        style = TabularLabelStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = {
                            if (prefs.maxConcurrentDownloads < 4) {
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.setMaxConcurrentDownloads(prefs.maxConcurrentDownloads + 1)
                            }
                        },
                        enabled = prefs.maxConcurrentDownloads < 4
                    ) { Text("+", style = MaterialTheme.typography.titleMedium) }
                }
                Slider(
                    value = prefs.maxConcurrentDownloads.toFloat(),
                    onValueChange = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
                    valueRange = 1f..4f,
                    steps = 2
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingToggle(
                title = "External aria2c",
                subtitle = "On by default · auto-falls back to -N on error",
                checked = prefs.turboAria2cEnabled,
                onCheckedChange = viewModel::setTurboAria2c
            )
        }

        // Optional Cobalt Fallback
        item {
            SectionHeader("COBALT FALLBACK (OPTIONAL)")
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = cobaltUrlDraft,
                    onValueChange = { cobaltUrlDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API URL") },
                    placeholder = { Text("https://your-cobalt.example/") },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )
                OutlinedTextField(
                    value = cobaltKeyDraft,
                    onValueChange = { cobaltKeyDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(8.dp)
                )
                OutlinedButton(
                    onClick = { viewModel.saveCobaltConfig(cobaltUrlDraft, cobaltKeyDraft) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Save", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item {
            Text(
                text = "LinkDrop ${BuildConfig.VERSION_NAME} · GPL-3.0 · Zero-login · Zero ads",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(bottom = 8.dp)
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

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = com.linkdrop.app.ui.theme.SectionLabelStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun SettingActionRow(
    title: String,
    subtitle: String,
    trailing: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        TextButton(onClick = onClick) {
            Text(text = trailing, style = TabularLabelStyle, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MinimalOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        color = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
    )
}
