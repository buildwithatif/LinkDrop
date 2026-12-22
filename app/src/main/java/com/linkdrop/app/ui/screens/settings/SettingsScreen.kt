package com.linkdrop.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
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
    val prefs by viewModel.preferences.collectAsState()
    val engineState by viewModel.engineUpdateState.collectAsState()
    val isUpdating = engineState is EngineUpdateState.Checking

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
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium
            )
        }

        // Engine Section
        item {
            SettingsGroup(title = "ENGINE") {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("yt-dlp version", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Last checked: ${Formatters.formatDate(prefs.ytDlpLastUpdated)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = prefs.ytDlpVersion,
                            style = TabularLabelStyle,
                            fontWeight = FontWeight.Bold,
                            color = if (prefs.ytDlpVersion.startsWith("2025.") || prefs.ytDlpVersion == "Bundled")
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                    }

                    when (val st = engineState) {
                        is EngineUpdateState.Updated -> Text(
                            text = st.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        is EngineUpdateState.Error -> Text(
                            text = st.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        else -> Unit
                    }

                    Button(
                        onClick = viewModel::updateYtDlpEngine,
                        enabled = !isUpdating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Updating NIGHTLY…", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Text("Update yt-dlp Now", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = "Auto-update on launch",
                    subtitle = "Silently refreshes yt-dlp nightly when older than 24h",
                    checked = prefs.autoUpdateYtDlp,
                    onCheckedChange = viewModel::setAutoUpdateYtDlp
                )
            }
        }

        // Appearance Section
        item {
            SettingsGroup(title = "APPEARANCE") {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            OptionPill(
                                label = mode.label,
                                selected = prefs.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) }
                            )
                        }
                    }
                }
            }
        }

        // Defaults Section
        item {
            SettingsGroup(title = "DEFAULTS") {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Video Quality", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DefaultVideoQuality.entries.forEach { quality ->
                            OptionPill(
                                label = quality.label,
                                selected = prefs.defaultVideoQuality == quality,
                                onClick = { viewModel.setDefaultVideoQuality(quality) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Audio Format", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DefaultAudioFormat.entries.forEach { format ->
                            OptionPill(
                                label = format.label,
                                selected = prefs.defaultAudioFormat == format,
                                onClick = { viewModel.setDefaultAudioFormat(format) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = "Auto-download on Share",
                    subtitle = "Skip format picker and download ${prefs.defaultVideoQuality.label} immediately",
                    checked = prefs.autoDownloadMode,
                    onCheckedChange = viewModel::setAutoDownloadMode
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = "Allow Playlists",
                    subtitle = "Off uses --no-playlist for single video links",
                    checked = prefs.includePlaylists,
                    onCheckedChange = viewModel::setIncludePlaylists
                )
            }
        }

        // Speed & Concurrency Section
        item {
            SettingsGroup(title = "SPEED & QUEUE") {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Concurrent fragments (-N)",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${prefs.concurrentFragments}",
                            style = TabularLabelStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.concurrentFragments.toFloat(),
                        onValueChange = { viewModel.setConcurrentFragments(it.roundToInt()) },
                        valueRange = 1f..16f,
                        steps = 14
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Parallel downloads",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${prefs.maxConcurrentDownloads}",
                            style = TabularLabelStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = prefs.maxConcurrentDownloads.toFloat(),
                        onValueChange = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
                        valueRange = 1f..4f,
                        steps = 2
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    title = "External aria2c (experimental)",
                    subtitle = "Off by default — native yt-dlp -N is more reliable on Android 15/16",
                    checked = prefs.turboAria2cEnabled,
                    onCheckedChange = viewModel::setTurboAria2c
                )
            }
        }

        // Optional Cobalt Fallback API
        item {
            SettingsGroup(title = "ADVANCED FALLBACK") {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Optional Cobalt-compatible API endpoint used when Instagram or another site blocks anonymous requests. Blank by default.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = cobaltUrlDraft,
                        onValueChange = { cobaltUrlDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Cobalt API URL") },
                        placeholder = { Text("https://your-cobalt.example/") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = cobaltKeyDraft,
                        onValueChange = { cobaltKeyDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API Key (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedButton(
                        onClick = { viewModel.saveCobaltConfig(cobaltUrlDraft, cobaltKeyDraft) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Save Fallback Config", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item {
            Text(
                text = "LinkDrop v1.1.0 • Ad-free • 100% zero-login",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun OptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.background
    val borderColor = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant

    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}
