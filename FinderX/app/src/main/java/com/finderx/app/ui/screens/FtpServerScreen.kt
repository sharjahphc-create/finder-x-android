package com.finderx.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.finderx.app.data.model.FtpServerConfig
import com.finderx.app.data.network.FtpServerEngine
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.service.FtpServerService
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FtpServerScreen(
    ftpEngine: FtpServerEngine,
    toolsEngine: FileToolsEngine,
    settings: AppSettings,
    defaultRootPath: String,
    onSaveConfig: (port: Int, user: String, pass: String, anon: Boolean, readOnly: Boolean, root: String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val focusManager = LocalFocusManager.current
    val monoStyle = if (isTv) FinderTvMono else FinderMono
    val state by ftpEngine.state.collectAsState()

    var portText by remember(settings.ftpPort) { mutableStateOf(settings.ftpPort.toString()) }
    var username by remember(settings.ftpUsername) { mutableStateOf(settings.ftpUsername) }
    var password by remember(settings.ftpPassword) { mutableStateOf(settings.ftpPassword) }
    var allowAnonymous by remember(settings.ftpAnonymous) { mutableStateOf(settings.ftpAnonymous) }
    var readOnly by remember(settings.ftpReadOnly) { mutableStateOf(settings.ftpReadOnly) }
    var rootPath by remember(settings.ftpRootPath) { mutableStateOf(settings.ftpRootPath.ifBlank { defaultRootPath }) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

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
                Text("FTP Server", style = MaterialTheme.typography.headlineMedium)
                Text("Share storage over Wi-Fi • Quick Settings Tile supported", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = if (state.isRunning) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary),
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_start_stop"),
                onClick = {
                    if (state.isRunning) {
                        FtpServerService.stop(context)
                        onMessage("FTP Server stopped")
                    } else {
                        val port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 2121
                        onSaveConfig(port, username, password, allowAnonymous, readOnly, rootPath)
                        FtpServerService.start(context, FtpServerConfig(port, username, password, allowAnonymous, readOnly, rootPath))
                        onMessage("Starting FTP Server on port $port")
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
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = "FTP QR Code", modifier = Modifier.size(if (isTv) 156.dp else 120.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        Text("Server Online", color = Color(0xFF34C759), fontWeight = FontWeight.SemiBold)
                        Text(state.addressUrl, style = monoStyle, fontWeight = FontWeight.SemiBold)
                        Text("Active clients: ${state.activeConnections}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                        Text(
                            if (allowAnonymous) "Anonymous access enabled" else "Login: $username / ••••",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                }
            }
        }

        state.errorMessage?.let { err ->
            Text("Error: $err", color = Color(0xFFFF3B30), style = MaterialTheme.typography.bodySmall)
        }

        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Configuration", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it },
                        label = { Text("Port") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_port")
                    )
                    OutlinedTextField(
                        value = rootPath,
                        onValueChange = { rootPath = it },
                        label = { Text("Root Directory") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(2f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_root")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        enabled = !state.isRunning && !allowAnonymous,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_user")
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !state.isRunning && !allowAnonymous,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_pass")
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.isRunning) { allowAnonymous = !allowAnonymous }
                        .tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_anon")
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Allow Anonymous Login")
                    Switch(checked = allowAnonymous, onCheckedChange = if (isTv) null else ({ allowAnonymous = it }), enabled = !state.isRunning)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.isRunning) { readOnly = !readOnly }
                        .tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_readonly")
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
                Text("Live Connection & Transfer Log", style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                if (state.logs.isEmpty()) {
                    Text("No FTP activity yet.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                } else {
                    state.logs.take(40).forEach { entry ->
                        Text(
                            "[${timeFmt.format(Date(entry.timestamp))}] ${entry.clientAddress} — ${entry.message}",
                            style = monoStyle,
                            color = if (entry.isError) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
