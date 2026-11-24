package com.finderx.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.InstalledAppInfo
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.ApkManagerEngine
import com.finderx.app.data.tools.LocalApkFileInfo
import com.finderx.app.ui.theme.LocalFinderColors
import kotlinx.coroutines.launch

private enum class ApkManagerTab(val label: String) {
    APK_FILES("Install APKs"),
    INSTALLED("Installed Apps")
}

@Composable
fun ApkManagerScreen(
    apkManager: ApkManagerEngine,
    canInstallApps: Boolean,
    onRequestInstallPermission: () -> Unit,
    onInstallApkFile: (FileItem) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(ApkManagerTab.APK_FILES) }
    var includeSystem by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var localApks by remember { mutableStateOf<List<LocalApkFileInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadNonce by remember { mutableStateOf(0) }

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

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("APK Installer & Manager", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Install .apk / .apks / .xapk packages, backup installed APKs, or uninstall apps",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            IconButton(onClick = { reloadNonce++ }) {
                Icon(Icons.Outlined.Refresh, "Refresh")
            }
        }

        // Install Unknown Apps Permission Card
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
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (canInstallApps) "Installing Apps Allowed" else "Install Unknown Apps Permission Needed",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canInstallApps) Color(0xFF28A745) else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (canInstallApps)
                            "Tap any .apk, .apks, or .xapk file here or in the file browser to install."
                        else
                            "Enable 'Allow from this source' so FinderX can install APK apps directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                }
                if (canInstallApps) {
                    OutlinedButton(onClick = onRequestInstallPermission) { Text("Manage") }
                } else {
                    Button(onClick = onRequestInstallPermission) { Text("Allow") }
                }
            }
        }

        // Tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ApkManagerTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) }
                )
            }
        }

        // Search + System toggle
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(if (activeTab == ApkManagerTab.APK_FILES) "Filter APK files..." else "Filter installed apps...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (activeTab == ApkManagerTab.INSTALLED) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        "No .apk, .apks, or .xapk files found in Downloads or Documents. You can also tap any APK directly in the Files browser.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = finderColors.secondaryText
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredApks, key = { it.file.absolutePath }) { apk ->
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Outlined.Android, null, tint = Color(0xFF34C759), modifier = Modifier.size(36.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(apk.displayName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${apk.packageName} • v${apk.versionName}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${formatFileSize(apk.sizeBytes)} • ${apk.file.parentFile?.name ?: ""}", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(onClick = {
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
                                }) {
                                    Icon(Icons.Outlined.InstallMobile, null, modifier = Modifier.size(16.dp))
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
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val iconBmp = remember(app.packageName) { app.icon?.toBitmap(96) }
                            if (iconBmp != null) {
                                Image(bitmap = iconBmp.asImageBitmap(), contentDescription = app.appName, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${app.packageName} • v${app.versionName}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatFileSize(app.apkSizeBytes), style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    apkManager.backupApk(app).fold(
                                        onSuccess = { onMessage("Backed up to ${it.name}") },
                                        onFailure = { onMessage("Backup failed: ${it.message}") }
                                    )
                                }
                            }) { Icon(Icons.Outlined.Download, "Backup APK", tint = MaterialTheme.colorScheme.primary) }
                            if (!app.isSystemApp) {
                                IconButton(onClick = {
                                    runCatching { context.startActivity(apkManager.buildUninstallIntent(app.packageName)) }
                                }) { Icon(Icons.Outlined.DeleteOutline, "Uninstall", tint = Color(0xFFFF3B30)) }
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
