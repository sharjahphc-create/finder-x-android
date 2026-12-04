package com.finderx.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.CloudProviderStub
import com.finderx.app.data.model.NetworkProtocol
import com.finderx.app.data.model.SavedServer
import com.finderx.app.data.network.RemoteFileClient
import com.finderx.app.data.preferences.SecureCredentialStore
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun NetworkClientScreen(
    credentialStore: SecureCredentialStore,
    remoteClient: RemoteFileClient,
    cloudStubs: List<CloudProviderStub>,
    onConnectServer: (SavedServer) -> Unit,
    onMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()
    val servers by credentialStore.servers.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    val btnShape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Network Connections", style = MaterialTheme.typography.headlineMedium)
                Text("FTP, FTPS, SFTP, SMB/CIFS & WebDAV • Credentials encrypted", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            Button(
                onClick = { showAddDialog = true },
                modifier = Modifier.tvFocusRing(btnShape, area = TvFocusArea.CONTENT, focusKey = "net_add")
            ) {
                Icon(Icons.Outlined.Add, null)
                Text("Add Server")
            }
        }

        if (servers.isEmpty()) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Dns, null, tint = MaterialTheme.colorScheme.primary)
                    Text("No saved network servers", style = MaterialTheme.typography.titleMedium)
                    Text("Add an FTP, SFTP, Windows SMB share, or WebDAV server to browse it like a local folder.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                }
            }
        } else {
            servers.forEach { server ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(server.displayName, style = MaterialTheme.typography.titleMedium)
                            Text("${server.protocol.label} • ${server.host}:${server.port}${server.basePath}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    onMessage("Testing ${server.displayName}...")
                                    remoteClient.testConnection(server).fold(
                                        onSuccess = { onMessage("Connection successful: ${server.displayName}") },
                                        onFailure = { onMessage("Connection failed: ${it.message}") }
                                    )
                                }
                            },
                            modifier = Modifier.tvFocusRing(btnShape)
                        ) { Text("Test") }
                        Button(
                            onClick = { onConnectServer(server) },
                            modifier = Modifier.tvFocusRing(btnShape)
                        ) { Text("Browse") }
                        IconButton(
                            onClick = {
                                credentialStore.deleteServer(server.id)
                                onMessage("Removed ${server.displayName}")
                            },
                            modifier = Modifier.tvFocusRing(btnShape)
                        ) { Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color(0xFFFF3B30)) }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("Cloud Storage Connectors", style = MaterialTheme.typography.titleMedium)
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cloudStubs.forEachIndexed { idx, stub ->
                    Column(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                        Text(stub.name, fontWeight = FontWeight.SemiBold)
                        Text(stub.description, style = MaterialTheme.typography.bodySmall)
                        Text(stub.status, style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
                    }
                    if (idx < cloudStubs.lastIndex) HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                }
            }
        }
    }

    if (showAddDialog) {
        AddNetworkServerDialog(
            onDismiss = { showAddDialog = false },
            onSave = { srv ->
                credentialStore.saveServer(srv)
                showAddDialog = false
                onMessage("Saved ${srv.displayName} (credentials encrypted)")
            }
        )
    }
}

@Composable
private fun AddNetworkServerDialog(
    onDismiss: () -> Unit,
    onSave: (SavedServer) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(NetworkProtocol.SFTP) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(NetworkProtocol.SFTP.defaultPort.toString()) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var basePath by remember { mutableStateOf("/") }
    var smbDomain by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Network Server") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    NetworkProtocol.entries.forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p; port = p.defaultPort.toString() },
                            label = { Text(p.name) },
                            modifier = Modifier.tvFocusRing(shape)
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().tvDialogInitialFocus().tvFocusRing(shape)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(2f).tvFocusRing(shape)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f).tvFocusRing(shape)
                    )
                }
                OutlinedTextField(
                    value = basePath,
                    onValueChange = { basePath = it },
                    label = { Text(if (protocol == NetworkProtocol.SMB) "Share Path (e.g. /Users)" else "Remote Path") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().tvFocusRing(shape)
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().tvFocusRing(shape)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().tvFocusRing(shape)
                )
                if (protocol == NetworkProtocol.SMB) {
                    OutlinedTextField(
                        value = smbDomain,
                        onValueChange = { smbDomain = it },
                        label = { Text("SMB Domain (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().tvFocusRing(shape)
                    )
                }
                if (protocol == NetworkProtocol.WEBDAV) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .tvFocusRing(shape)
                            .clickable { useHttps = !useHttps }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Use HTTPS")
                        Switch(checked = useHttps, onCheckedChange = { useHttps = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = host.isNotBlank(),
                onClick = {
                    onSave(
                        SavedServer(
                            id = UUID.randomUUID().toString(),
                            displayName = name.ifBlank { "${protocol.label} (${host.trim()})" },
                            protocol = protocol,
                            host = host.trim(),
                            port = port.toIntOrNull() ?: protocol.defaultPort,
                            username = username.trim(),
                            password = password,
                            basePath = basePath.ifBlank { "/" },
                            smbDomain = smbDomain.trim(),
                            useHttps = useHttps
                        )
                    )
                },
                modifier = Modifier.tvFocusRing(shape)
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusRing(shape)) { Text("Cancel") }
        }
    )
}
