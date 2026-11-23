package com.finderx.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.WebFsServerConfig
import com.finderx.app.data.network.WebFsServerEngine
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.service.WebFsServerService
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.LocalFinderColors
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
    val state by webFsEngine.state.collectAsState()

    var portText by remember(settings.webFsPort) { mutableStateOf(settings.webFsPort.toString()) }
    var requireAuth by remember(settings.webFsRequireAuth) { mutableStateOf(settings.webFsRequireAuth) }
    var username by remember(settings.webFsUsername) { mutableStateOf(settings.webFsUsername) }
    var password by remember(settings.webFsPassword) { mutableStateOf(settings.webFsPassword) }
    var readOnly by remember(settings.webFsReadOnly) { mutableStateOf(settings.webFsReadOnly) }
    var rootPath by remember(settings.webFsRootPath) { mutableStateOf(settings.webFsRootPath.ifBlank { defaultRootPath }) }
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
            Column {
                Text("WebFS & WebDAV Server", style = MaterialTheme.typography.headlineMedium)
                Text("Open in any desktop browser or mount as a network drive", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = if (state.isRunning) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary),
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
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = "WebFS QR Code", modifier = Modifier.size(120.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        Text("WebFS Online", color = Color(0xFF34C759), fontWeight = FontWeight.SemiBold)
                        Text("Browser UI: ${state.addressUrl}", style = FinderMono, fontWeight = FontWeight.SemiBold)
                        Text("WebDAV Drive: ${state.webDavUrl}", style = FinderMono, color = MaterialTheme.colorScheme.primary)
                        Text("Supports upload, folder ZIP download, rename, delete & WebDAV mount.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                    }
                }
            }
        }

        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Server Settings", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = portText, onValueChange = { portText = it }, label = { Text("HTTP Port") }, singleLine = true, enabled = !state.isRunning, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = rootPath, onValueChange = { rootPath = it }, label = { Text("Root Directory") }, singleLine = true, enabled = !state.isRunning, modifier = Modifier.weight(2f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Require Basic Auth (Username & Password)")
                    Switch(checked = requireAuth, onCheckedChange = { requireAuth = it }, enabled = !state.isRunning)
                }
                if (requireAuth) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, enabled = !state.isRunning, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !state.isRunning, modifier = Modifier.weight(1f))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Read-Only Mode")
                    Switch(checked = readOnly, onCheckedChange = { readOnly = it }, enabled = !state.isRunning)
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
                            style = FinderMono,
                            color = if (entry.isError) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
