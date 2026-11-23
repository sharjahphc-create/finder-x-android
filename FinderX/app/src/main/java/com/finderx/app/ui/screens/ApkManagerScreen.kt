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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.finderx.app.data.model.InstalledAppInfo
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.ApkManagerEngine
import com.finderx.app.ui.theme.LocalFinderColors
import kotlinx.coroutines.launch

@Composable
fun ApkManagerScreen(
    apkManager: ApkManagerEngine,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()
    var includeSystem by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(includeSystem) {
        isLoading = true
        apps = apkManager.listInstalledApps(includeSystem)
        isLoading = false
    }

    val filtered = remember(apps, search) {
        if (search.isBlank()) apps
        else apps.filter { it.appName.contains(search, true) || it.packageName.contains(search, true) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("APK Manager", style = MaterialTheme.typography.headlineMedium)
        Text("Backup installed APKs to Downloads/FinderX_APK_Backups or uninstall apps", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Filter apps...") }, singleLine = true, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("System", style = MaterialTheme.typography.bodySmall)
                Switch(checked = includeSystem, onCheckedChange = { includeSystem = it })
            }
        }

        Spacer(Modifier.height(10.dp))

        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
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
