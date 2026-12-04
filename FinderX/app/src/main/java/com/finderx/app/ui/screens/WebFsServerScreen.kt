package com.finderx.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.WebFsServerConfig
import com.finderx.app.data.network.WebFsServerEngine
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.service.WebFsServerService
import com.finderx.app.ui.components.FolderPickerDialog
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WebFsServerScreen(
    webFsEngine: WebFsServerEngine,
    toolsEngine: FileToolsEngine,
    settings: AppSettings,
    defaultRootPath: String,
    onSaveConfig: (port: Int, requireAuth: Boolean, user: String, pass: String, readOnly: Boolean, root: String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val focusManager = LocalFocusManager.current
    val monoStyle = if (isTv) FinderTvMono else FinderMono
    val state by webFsEngine.state.collectAsState()

    var portText by remember(settings.webFsPort) { mutableStateOf(settings.webFsPort.toString()) }
    var requireAuth by remember(settings.webFsRequireAuth) { mutableStateOf(settings.webFsRequireAuth) }
    var username by remember(settings.webFsUsername) { mutableStateOf(settings.webFsUsername) }
    var password by remember(settings.webFsPassword) { mutableStateOf(settings.webFsPassword) }
    var readOnly by remember(settings.webFsReadOnly) { mutableStateOf(settings.webFsReadOnly) }
    var rootPath by remember(settings.webFsRootPath) { mutableStateOf(settings.webFsRootPath.ifBlank { defaultRootPath }) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var rootPathError by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LaunchedEffect(rootPath) {
        val trimmed = rootPath.trim()
        rootPathError = withContext(Dispatchers.IO) {
            when {
                trimmed.isEmpty() -> "Folder path cannot be empty"
                else -> {
                    val dir = File(trimmed)
                    when {
                        !dir.exists() -> "Folder does not exist"
                        !dir.isDirectory -> "Path is not a folder"
                        else -> null
                    }
                }
            }
        }
    }

    val qrBitmap = remember(state.addressUrl) {
        if (state.isRunning && state.addressUrl.isNotBlank()) toolsEngine.generateQrCode(state.addressUrl, 400) else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("WebFS & WebDAV Server", style = MaterialTheme.typography.headlineMedium)
                Text("Open in any desktop browser or mount as a network drive", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = if (state.isRunning) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary),
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_start_stop"),
                onClick = {
                    if (state.isRunning) {
                        WebFsServerService.stop(context)
                        onMessage("WebFS Server stopped")
                    } else {
                        val port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 8080
                        onSaveConfig(port, requireAuth, username, password, readOnly, rootPath)
                        WebFsServerService.start(context, WebFsServerConfig(port, requireAuth, username, password, readOnly, rootPath))
                        onMessage("Starting WebFS & WebDAV on port $port")
                    }
                }
            ) { Text(if (state.isRunning) "Stop Server" else "Start Server") }
        }

        if (state.isRunning) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    qrBitmap?.let { bmp ->
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = "WebFS QR Code", modifier = Modifier.size(if (isTv) 156.dp else 120.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        Text("WebFS Online", color = Color(0xFF34C759), fontWeight = FontWeight.SemiBold)
                        Text("Browser UI: ${state.addressUrl}", style = monoStyle, fontWeight = FontWeight.SemiBold)
                        Text("WebDAV Drive: ${state.webDavUrl}", style = monoStyle, color = MaterialTheme.colorScheme.primary)
                        Text("Supports upload, folder ZIP download, rename, delete & WebDAV mount.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                    }
                }
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Server Settings", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    label = { Text("HTTP Port") },
                    singleLine = true,
                    enabled = !state.isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                    modifier = Modifier.fillMaxWidth().tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_port")
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = rootPath,
                            onValueChange = { rootPath = it },
                            label = { Text("Root Directory") },
                            textStyle = monoStyle,
                            singleLine = true,
                            enabled = !state.isRunning,
                            isError = rootPathError != null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                            modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_root")
                        )
                        OutlinedButton(
                            onClick = { showFolderPicker = true },
                            enabled = !state.isRunning,
                            modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_choose_root")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Choose folder", maxLines = 1)
                        }
                    }
                    rootPathError?.let { err ->
                        Text(
                            text = err,
                            color = Color(0xFFFF3B30),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (state.isRunning) {
                        Text(
                            text = "Restart the server to apply the new folder",
                            color = finderColors.secondaryText,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.isRunning) { requireAuth = !requireAuth }
                        .tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_auth")
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Require Basic Auth (Username & Password)")
                    Switch(checked = requireAuth, onCheckedChange = if (isTv) null else ({ requireAuth = it }), enabled = !state.isRunning)
                }
                if (requireAuth) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            singleLine = true,
                            enabled = !state.isRunning,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                            modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_user")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !state.isRunning,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_pass")
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.isRunning) { readOnly = !readOnly }
                        .tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "webfs_readonly")
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Read-Only Mode")
                    Switch(checked = readOnly, onCheckedChange = if (isTv) null else ({ readOnly = it }), enabled = !state.isRunning)
                }
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Activity Log", style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                if (state.logs.isEmpty()) {
                    Text("Waiting for HTTP / WebDAV requests...", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                } else {
                    state.logs.take(40).forEach { entry ->
                        Text(
                            "[${timeFmt.format(Date(entry.timestamp))}] ${entry.clientAddress} — ${entry.message}",
                            style = monoStyle,
                            color = if (entry.isError) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = rootPath,
            onDismiss = { showFolderPicker = false },
            onSelect = { selected ->
                rootPath = selected
                showFolderPicker = false
            }
        )
    }
}
