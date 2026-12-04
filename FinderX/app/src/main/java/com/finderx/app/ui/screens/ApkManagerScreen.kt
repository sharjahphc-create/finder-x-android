package com.finderx.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.InstalledAppInfo
import com.finderx.app.data.model.PairedDevice
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.ApkManagerEngine
import com.finderx.app.data.tools.LocalApkFileInfo
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.launch

private enum class ApkManagerTab(val label: String) {
    APK_FILES("Install APKs"),
    INSTALLED("Installed Apps")
}

@Composable
fun ApkManagerScreen(
    apkManager: ApkManagerEngine,
    canInstallApps: Boolean,
    pairedTvs: List<PairedDevice> = emptyList(),
    onlinePairedDeviceIds: Set<String> = emptySet(),
    onRequestInstallPermission: () -> Unit,
    onInstallApkFile: (FileItem) -> Unit,
    onSendToTv: (List<InstalledAppInfo>, List<LocalApkFileInfo>, PairedDevice?) -> Unit = { _, _, _ -> },
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(ApkManagerTab.APK_FILES) }
    var includeSystem by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var localApks by remember { mutableStateOf<List<LocalApkFileInfo>>(emptyList()) }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedApkPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadNonce by remember { mutableStateOf(0) }
    val shape = RoundedCornerShape(8.dp)

    val onlinePairedTv = remember(pairedTvs, onlinePairedDeviceIds) {
        pairedTvs.firstOrNull { it.isTv && it.id in onlinePairedDeviceIds }
    }

    LaunchedEffect(activeTab, includeSystem, reloadNonce) {
        isLoading = true
        if (activeTab == ApkManagerTab.INSTALLED) {
            apps = apkManager.listInstalledApps(includeSystem)
        } else {
            localApks = apkManager.scanLocalApkFiles()
        }
        isLoading = false
    }

    val filteredApps = remember(apps, search) {
        if (search.isBlank()) apps
        else apps.filter { it.appName.contains(search, true) || it.packageName.contains(search, true) }
    }

    val filteredApks = remember(localApks, search) {
        if (search.isBlank()) localApks
        else localApks.filter {
            it.displayName.contains(search, true) ||
                it.packageName.contains(search, true) ||
                it.file.name.contains(search, true)
        }
    }

    val selectedInstalledItems = remember(apps, selectedPackages) {
        apps.filter { it.packageName in selectedPackages }
    }
    val selectedLocalItems = remember(localApks, selectedApkPaths) {
        localApks.filter { it.file.absolutePath in selectedApkPaths }
    }
    val totalSelected = selectedInstalledItems.size + selectedLocalItems.size

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("APK Installer & Manager", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Install .apk / .apks / .xapk packages, backup installed APKs, or beam multi-app queues to TV",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            if (!isTv && onlinePairedTv != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF34C759).copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34C759))
                        )
                        Text(
                            "TV online: ${onlinePairedTv.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF28A745),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            IconButton(
                onClick = { reloadNonce++ },
                modifier = Modifier.tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "apk_refresh")
            ) {
                Icon(Icons.Outlined.Refresh, "Refresh")
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (canInstallApps) Icons.Outlined.CheckCircle else Icons.Outlined.Security,
                    contentDescription = null,
                    tint = if (canInstallApps) Color(0xFF34C759) else Color(0xFFFF9500),
                    modifier = Modifier.size(22.dp.tvScaled(isTv))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (canInstallApps) "Installing Apps Allowed" else "Install Unknown Apps Permission Needed",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canInstallApps) Color(0xFF28A745) else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (canInstallApps)
                            "Select any .apk, .apks, or .xapk file here or in the file browser to install."
                        else
                            "Enable 'Allow from this source' so FinderX can install APK apps directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                }
                if (canInstallApps) {
                    OutlinedButton(onClick = onRequestInstallPermission, modifier = Modifier.tvFocusRing(shape)) { Text("Manage") }
                } else {
                    Button(onClick = onRequestInstallPermission, modifier = Modifier.tvFocusRing(shape)) { Text("Allow") }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ApkManagerTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "apk_tab_${tab.name}")
                )
            }
            Spacer(Modifier.weight(1f))
            if (!isTv && totalSelected > 0) {
                TextButton(
                    onClick = {
                        selectedPackages = emptySet()
                        selectedApkPaths = emptySet()
                    },
                    modifier = Modifier.tvFocusRing(shape)
                ) { Text("Clear ($totalSelected)") }
            }
        }

        // Batch Multi-App Send Bar
        if (!isTv && totalSelected > 0) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        if (onlinePairedTv != null) Icons.Outlined.CastConnected else Icons.Outlined.Tv,
                        null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "$totalSelected app(s) queued",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            onlinePairedTv?.let { "One-tap send to ${it.displayName} (no PIN needed)" }
                                ?: "Split APKs auto-bundle to .apks for transfer",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                    Button(
                        onClick = {
                            onSendToTv(selectedInstalledItems, selectedLocalItems, onlinePairedTv)
                            selectedPackages = emptySet()
                            selectedApkPaths = emptySet()
                        },
                        modifier = Modifier.tvFocusRing(shape)
                    ) {
                        Icon(Icons.Outlined.Tv, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (onlinePairedTv != null) "Send ($totalSelected) to TV" else "Prepare ($totalSelected) for TV")
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(if (activeTab == ApkManagerTab.APK_FILES) "Filter APK files..." else "Filter installed apps...") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f).tvFocusRing(shape)
            )
            if (activeTab == ApkManagerTab.INSTALLED) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(shape)
                        .tvFocusRing(shape)
                        .clickable { includeSystem = !includeSystem }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text("System", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = includeSystem, onCheckedChange = { includeSystem = it })
                }
            }
        }

        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (activeTab == ApkManagerTab.APK_FILES) {
            if (filteredApks.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No .apk, .apks, or .xapk files found in Downloads or Documents. You can also select any APK directly in the Files browser.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = finderColors.secondaryText
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredApks, key = { it.file.absolutePath }) { apk ->
                        val isChecked = apk.file.absolutePath in selectedApkPaths
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (!isTv) Modifier.clickable {
                                            selectedApkPaths = if (isChecked) selectedApkPaths - apk.file.absolutePath else selectedApkPaths + apk.file.absolutePath
                                        } else Modifier
                                    )
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!isTv) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = {
                                            selectedApkPaths = if (it) selectedApkPaths + apk.file.absolutePath else selectedApkPaths - apk.file.absolutePath
                                        }
                                    )
                                }
                                Icon(Icons.Outlined.Android, null, tint = Color(0xFF34C759), modifier = Modifier.size(36.dp.tvScaled(isTv)))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(apk.displayName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${apk.packageName} • v${apk.versionName}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${formatFileSize(apk.sizeBytes)} • ${apk.file.parentFile?.name ?: ""}", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (!isTv) {
                                    IconButton(
                                        onClick = { onSendToTv(emptyList(), listOf(apk), onlinePairedTv) },
                                        modifier = Modifier.tvFocusRing(shape)
                                    ) {
                                        Icon(Icons.Outlined.Tv, "Send to TV", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Button(
                                    onClick = {
                                        onInstallApkFile(
                                            FileItem(
                                                path = apk.file.absolutePath,
                                                name = apk.file.name,
                                                isDirectory = false,
                                                size = apk.sizeBytes,
                                                lastModified = apk.file.lastModified(),
                                                mimeType = "application/vnd.android.package-archive"
                                            )
                                        )
                                    },
                                    modifier = Modifier.tvFocusRing(shape)
                                ) {
                                    Icon(Icons.Outlined.InstallMobile, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Install")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filteredApps, key = { it.packageName }) { app ->
                    val isChecked = app.packageName in selectedPackages
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (!isTv) Modifier.clickable {
                                        selectedPackages = if (isChecked) selectedPackages - app.packageName else selectedPackages + app.packageName
                                    } else Modifier
                                )
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!isTv) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = {
                                        selectedPackages = if (it) selectedPackages + app.packageName else selectedPackages - app.packageName
                                    }
                                )
                            }
                            val iconBmp = remember(app.packageName) { app.icon?.toBitmap(96) }
                            if (iconBmp != null) {
                                Image(bitmap = iconBmp.asImageBitmap(), contentDescription = app.appName, modifier = Modifier.size(40.dp.tvScaled(isTv)).clip(RoundedCornerShape(10.dp)))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${app.packageName} • v${app.versionName}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatFileSize(app.apkSizeBytes), style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
                            }
                            if (!isTv) {
                                OutlinedButton(
                                    onClick = { onSendToTv(listOf(app), emptyList(), onlinePairedTv) },
                                    modifier = Modifier.tvFocusRing(shape)
                                ) {
                                    Icon(Icons.Outlined.Tv, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("TV")
                                }
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        apkManager.backupApk(app).fold(
                                            onSuccess = { onMessage("Backed up to ${it.name}") },
                                            onFailure = { onMessage("Backup failed: ${it.message}") }
                                        )
                                    }
                                },
                                modifier = Modifier.tvFocusRing(shape)
                            ) { Icon(Icons.Outlined.Download, "Backup APK", tint = MaterialTheme.colorScheme.primary) }
                            if (!app.isSystemApp) {
                                IconButton(
                                    onClick = {
                                        runCatching { context.startActivity(apkManager.buildUninstallIntent(app.packageName)) }
                                    },
                                    modifier = Modifier.tvFocusRing(shape)
                                ) { Icon(Icons.Outlined.DeleteOutline, "Uninstall", tint = Color(0xFFFF3B30)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Drawable.toBitmap(sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}
