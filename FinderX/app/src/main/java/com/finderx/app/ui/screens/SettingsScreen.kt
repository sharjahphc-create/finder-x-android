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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import com.finderx.app.data.local.ShizukuStatus
import com.finderx.app.data.model.AccentPreset
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.ThemeMode
import com.finderx.app.data.model.ViewMode
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    shizukuStatus: ShizukuStatus,
    rootShellHelper: RootShellHelper,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleShizuku: (Boolean) -> Unit,
    onAuthorizeShizuku: () -> Unit,
    onRefreshShizukuStatus: () -> Unit,
    onOpenAndroidData: () -> Unit,
    onOpenAndroidObb: () -> Unit,
    canInstallApps: Boolean,
    onRequestInstallAppsPermission: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onMountSaf: () -> Unit,
    allowTvPairing: Boolean = false,
    onToggleAllowTvPairing: (Boolean) -> Unit = {},
    onMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val controlShape = RoundedCornerShape(8.dp)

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
                            label = { Text(mode.label) },
                            modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "set_theme_${mode.name}")
                        )
                    }
                }
                Text("Accent Color", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        val selected = settings.accentColorHex == preset.hex
                        Box(
                            modifier = Modifier
                                .size(if (isTv) 42.dp else 30.dp)
                                .clip(CircleShape)
                                .background(Color(preset.hex))
                                .border(if (selected) 2.5.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                .tvFocusRing(CircleShape, area = TvFocusArea.CONTENT, focusKey = "set_accent_${preset.name}")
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
                            label = { Text(vm.label) },
                            modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "set_vm_${vm.name}")
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Folder & Icon Size (${(settings.folderIconScale * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                        Text("Resize folders and thumbnails in Grid, List & Columns", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                    }
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = "Folder size preview",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size((32f * settings.folderIconScale).toInt().coerceIn(22, 56).dp.tvScaled(isTv))
                    )
                }
                if (!isTv) {
                    Slider(
                        value = settings.folderIconScale,
                        onValueChange = { v -> onUpdateSettings { it.copy(folderIconScale = v.coerceIn(0.65f, 1.85f)) } },
                        valueRange = 0.65f..1.85f
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Small" to 0.75f, "Normal" to 1.0f, "Large" to 1.35f, "XL" to 1.7f).forEach { (label, preset) ->
                        FilterChip(
                            selected = kotlin.math.abs(settings.folderIconScale - preset) < 0.08f,
                            onClick = { onUpdateSettings { it.copy(folderIconScale = preset) } },
                            label = { Text(label) },
                            modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "set_scale_$label")
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                if (!isTv) {
                    SettingsToggle("Start in Dual-Pane Mode", settings.dualPaneDefault) { v -> onUpdateSettings { it.copy(dualPaneDefault = v) } }
                }
                SettingsToggle("Show selection checkboxes", settings.showSelectionCheckboxes) { v -> onUpdateSettings { it.copy(showSelectionCheckboxes = v) } }
                SettingsToggle("Show Hidden Files (dotfiles)", settings.showHiddenFiles) { v -> onUpdateSettings { it.copy(showHiddenFiles = v) } }
                SettingsToggle("Confirm Before Delete", settings.confirmBeforeDelete) { v -> onUpdateSettings { it.copy(confirmBeforeDelete = v) } }
                SettingsToggle("Use Recycle Bin", settings.useRecycleBin) { v -> onUpdateSettings { it.copy(useRecycleBin = v) } }
                if (isTv) {
                    SettingsToggle("Allow pairing (TV Wi-Fi Share)", allowTvPairing) { onToggleAllowTvPairing(it) }
                }
            }
        }

        // Storage, Shizuku & Root Card
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Storage, Shizuku & Root", style = MaterialTheme.typography.titleMedium)

                SettingsToggle("Read /Android/data & /Android/obb via Shizuku", settings.shizukuEnabled) { enable ->
                    onToggleShizuku(enable)
                }
                Text(
                    text = "Status: ${shizukuStatus.summaryLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (shizukuStatus.isReady) Color(0xFF28A745) else finderColors.secondaryText
                )
                Text(
                    text = "Uses Shizuku (ADB wireless debugging or root) to browse, open, copy, rename, and manage files inside /Android/data and /Android/obb on Android 11–14+.",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAuthorizeShizuku, modifier = Modifier.tvFocusRing(controlShape)) {
                        Text(if (shizukuStatus.hasPermission) "Connect Shizuku" else "Authorize Shizuku")
                    }
                    OutlinedButton(onClick = onRefreshShizukuStatus, modifier = Modifier.tvFocusRing(controlShape)) {
                        Text("Refresh Status")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAndroidData, modifier = Modifier.tvFocusRing(controlShape)) { Text("Open /Android/data") }
                    OutlinedButton(onClick = onOpenAndroidObb, modifier = Modifier.tvFocusRing(controlShape)) { Text("Open /Android/obb") }
                }

                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRequestAllFilesAccess, modifier = Modifier.tvFocusRing(controlShape)) { Text("All Files Access") }
                    OutlinedButton(onClick = onMountSaf, modifier = Modifier.tvFocusRing(controlShape)) { Text("Mount SD / USB") }
                }

                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Install Apps (Unknown Sources)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (canInstallApps) "Allowed — tap any .apk / .apks / .xapk to install" else "Not allowed — enable to install APK apps from FinderX",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (canInstallApps) Color(0xFF28A745) else finderColors.secondaryText
                        )
                    }
                    if (canInstallApps) {
                        OutlinedButton(onClick = onRequestInstallAppsPermission, modifier = Modifier.tvFocusRing(controlShape)) { Text("Manage") }
                    } else {
                        Button(onClick = onRequestInstallAppsPermission, modifier = Modifier.tvFocusRing(controlShape)) { Text("Allow") }
                    }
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
                            label = { Text(label) },
                            modifier = Modifier.tvFocusRing(controlShape)
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(com.finderx.app.R.drawable.app_icon),
                        contentDescription = "FinderX Logo",
                        modifier = Modifier.size(42.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val rowShape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .tvFocusRing(shape = rowShape, area = TvFocusArea.CONTENT, focusKey = "set_toggle_$label")
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
