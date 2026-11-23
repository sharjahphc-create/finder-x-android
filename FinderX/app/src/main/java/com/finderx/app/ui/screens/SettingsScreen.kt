package com.finderx.app.ui.screens

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.finderx.app.data.local.RootShellHelper
import com.finderx.app.data.model.AccentPreset
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.ThemeMode
import com.finderx.app.data.model.ViewMode
import com.finderx.app.ui.theme.LocalFinderColors
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    rootShellHelper: RootShellHelper,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onMountSaf: () -> Unit,
    onMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        // Appearance Card
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Text("Accent Color", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        val selected = settings.accentColorHex == preset.hex
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(preset.hex))
                                .border(if (selected) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .clickable { onUpdateSettings { it.copy(accentColorHex = preset.hex) } }
                        )
                    }
                }
            }
        }

        // Browsing & Behavior Card
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Browsing & Behavior", style = MaterialTheme.typography.titleMedium)
                Text("Default View Mode", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewMode.entries.forEach { vm ->
                        FilterChip(
                            selected = settings.defaultViewMode == vm,
                            onClick = { onUpdateSettings { it.copy(defaultViewMode = vm) } },
                            label = { Text(vm.label) }
                        )
                    }
                }
                SettingsToggle("Start in Dual-Pane Mode", settings.dualPaneDefault) { v -> onUpdateSettings { it.copy(dualPaneDefault = v) } }
                SettingsToggle("Show Hidden Files (dotfiles)", settings.showHiddenFiles) { v -> onUpdateSettings { it.copy(showHiddenFiles = v) } }
                SettingsToggle("Confirm Before Delete", settings.confirmBeforeDelete) { v -> onUpdateSettings { it.copy(confirmBeforeDelete = v) } }
                SettingsToggle("Use Recycle Bin", settings.useRecycleBin) { v -> onUpdateSettings { it.copy(useRecycleBin = v) } }
            }
        }

        // Storage & Root Card
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Storage & Root Explorer", style = MaterialTheme.typography.titleMedium)
                SettingsToggle("Root Explorer Mode (requires su)", settings.rootExplorerEnabled) { enable ->
                    if (enable) {
                        scope.launch {
                            val granted = rootShellHelper.isRootAvailable()
                            if (granted) {
                                onUpdateSettings { it.copy(rootExplorerEnabled = true) }
                                onMessage("Root access verified")
                            } else {
                                onMessage("Root (su) not available on this device")
                            }
                        }
                    } else {
                        onUpdateSettings { it.copy(rootExplorerEnabled = false) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onRequestAllFilesAccess) { Text("Manage All Files Permission") }
                    OutlinedButton(onClick = onMountSaf) { Text("Mount SD / USB (SAF)") }
                }
            }
        }

        // Language & About Card
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Language", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "System", "en" to "English", "es" to "Español", "de" to "Deutsch", "ja" to "日本語").forEach { (tag, label) ->
                        FilterChip(
                            selected = settings.languageTag == tag,
                            onClick = {
                                onUpdateSettings { it.copy(languageTag = tag) }
                                val locales = if (tag == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
                                AppCompatDelegate.setApplicationLocales(locales)
                            },
                            label = { Text(label) }
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                Text("FinderX v1.0.0", fontWeight = FontWeight.SemiBold)
                Text(
                    "Open, privacy-first Android file manager. Zero ads, zero analytics, zero trackers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
        }
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
