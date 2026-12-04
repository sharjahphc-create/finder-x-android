package com.finderx.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.foundation.layout.Column
import com.finderx.app.data.model.CloudAccount
import com.finderx.app.data.model.CloudProviderType
import com.finderx.app.data.model.NetworkProtocol
import com.finderx.app.data.model.SavedServer
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.network.ParsedServer
import com.finderx.app.data.network.RemoteFileClient
import com.finderx.app.data.network.isLocalOrPrivateAddress
import com.finderx.app.data.network.parseServerUrl
import com.finderx.app.data.preferences.SecureCredentialStore
import com.finderx.app.ui.components.rememberQrScanner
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
    configuredCloudProviders: List<CloudProviderType>,
    cloudAccounts: List<CloudAccount>,
    onConnectServer: (SavedServer) -> Unit,
    onConnectCloudProvider: (CloudProviderType) -> Unit,
    onBrowseCloudAccount: (CloudAccount) -> Unit,
    onDisconnectCloudAccount: (CloudAccount) -> Unit,
    onMessage: (String) -> Unit,
    openAddDialogRequest: Boolean = false,
    onAddDialogRequestConsumed: () -> Unit = {}
) {
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()
    val servers by credentialStore.servers.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var initialParsedServer by remember { mutableStateOf<ParsedServer?>(null) }
    val btnShape = RoundedCornerShape(8.dp)

    val launchOuterQrScanner = rememberQrScanner(
        prompt = "Scan Server QR Code",
        onResult = { contents ->
            parseServerUrl(contents).fold(
                onSuccess = { parsed ->
                    initialParsedServer = parsed
                    showAddDialog = true
                },
                onFailure = { err ->
                    onMessage("Not a valid server QR code: ${err.message ?: "Invalid format"}")
                }
            )
        },
        onMessage = onMessage
    )

    LaunchedEffect(openAddDialogRequest) {
        if (openAddDialogRequest) {
            initialParsedServer = null
            showAddDialog = true
            onAddDialogRequestConsumed()
        }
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
                Text("Network Connections", style = MaterialTheme.typography.headlineMedium)
                Text("FTP, FTPS, SFTP, SMB/CIFS & WebDAV • Credentials encrypted", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = launchOuterQrScanner,
                    modifier = Modifier.tvFocusRing(btnShape, area = TvFocusArea.CONTENT, focusKey = "net_scan_qr")
                ) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan QR")
                }
                Button(
                    onClick = {
                        initialParsedServer = null
                        showAddDialog = true
                    },
                    modifier = Modifier.tvFocusRing(btnShape, area = TvFocusArea.CONTENT, focusKey = "net_add")
                ) {
                    Icon(Icons.Outlined.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Server")
                }
            }
        }

        if (servers.isEmpty()) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Dns, null, tint = MaterialTheme.colorScheme.primary)
                    Text("No saved network servers", style = MaterialTheme.typography.titleMedium)
                    Text("Add an FTP, SFTP, Windows SMB share, or WebDAV server (including Nextcloud / ownCloud) to browse it like a local folder.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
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

        // Cloud Storage section: only shows connected accounts & providers whose BuildConfig OAuth client ID is configured
        if (cloudAccounts.isNotEmpty() || configuredCloudProviders.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("Cloud Storage", style = MaterialTheme.typography.titleMedium)
            Text(
                "OAuth 2.0 PKCE sign-in • Refresh tokens stored encrypted on device",
                style = MaterialTheme.typography.bodySmall,
                color = finderColors.secondaryText
            )

            cloudAccounts.forEach { account ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.CloudDone, null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(account.provider.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    account.email.ifBlank { account.displayName },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = finderColors.secondaryText
                                )
                            }
                            Button(
                                onClick = { onBrowseCloudAccount(account) },
                                modifier = Modifier.tvFocusRing(btnShape, area = TvFocusArea.CONTENT, focusKey = "cloud_browse_${account.id}")
                            ) { Text("Browse") }
                            IconButton(
                                onClick = { onDisconnectCloudAccount(account) },
                                modifier = Modifier.tvFocusRing(btnShape, area = TvFocusArea.CONTENT, focusKey = "cloud_disconnect_${account.id}")
                            ) {
                                Icon(Icons.Outlined.LinkOff, "Disconnect", tint = Color(0xFFFF3B30))
                            }
                        }
                        if (account.usedBytes >= 0L && account.totalBytes > 0L) {
                            val ratio = (account.usedBytes.toFloat() / account.totalBytes.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth().height(5.dp)
                            )
                            Text(
                                "${formatFileSize(account.usedBytes)} used of ${formatFileSize(account.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = finderColors.secondaryText
                            )
                        }
                    }
                }
            }

            if (configuredCloudProviders.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        configuredCloudProviders.forEachIndexed { idx, provider ->
                            val hasAccount = cloudAccounts.any { it.provider == provider }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.CloudQueue, null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(provider.displayName, fontWeight = FontWeight.SemiBold)
                                    Text(provider.description, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                                }
                                OutlinedButton(
                                    onClick = { onConnectCloudProvider(provider) },
                                    modifier = Modifier.tvFocusRing(btnShape, area = TvFocusArea.CONTENT, focusKey = "cloud_connect_${provider.id}")
                                ) {
                                    Text(if (hasAccount) "Add Account" else "Connect")
                                }
                            }
                            if (idx < configuredCloudProviders.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(4.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Optional Cloud Providers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Google Drive, Dropbox, and OneDrive connectors are hidden in builds without OAuth client IDs. To enable them in your own build, configure GOOGLE_DRIVE_CLIENT_ID, DROPBOX_CLIENT_ID, or ONEDRIVE_CLIENT_ID as described in README.md. For Nextcloud or ownCloud, use WebDAV above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddNetworkServerDialog(
            initial = initialParsedServer,
            onDismiss = {
                showAddDialog = false
                initialParsedServer = null
            },
            onSave = { srv ->
                credentialStore.saveServer(srv)
                showAddDialog = false
                initialParsedServer = null
                onMessage("Saved ${srv.displayName} (credentials encrypted)")
            },
            onScanMessage = onMessage
        )
    }
}

@Composable
private fun AddNetworkServerDialog(
    initial: ParsedServer? = null,
    onDismiss: () -> Unit,
    onSave: (SavedServer) -> Unit,
    onScanMessage: (String) -> Unit = {}
) {
    var name by remember(initial) { mutableStateOf(initial?.displayName ?: "") }
    var protocol by remember(initial) { mutableStateOf(initial?.protocol ?: NetworkProtocol.SFTP) }
    var host by remember(initial) { mutableStateOf(initial?.host ?: "") }
    var port by remember(initial) { mutableStateOf(initial?.port?.toString() ?: NetworkProtocol.SFTP.defaultPort.toString()) }
    var username by remember(initial) { mutableStateOf(initial?.username ?: "") }
    var password by remember(initial) { mutableStateOf(initial?.password ?: "") }
    var basePath by remember(initial) { mutableStateOf(initial?.basePath ?: "/") }
    var smbDomain by remember(initial) { mutableStateOf("") }
    var useHttps by remember(initial) { mutableStateOf(initial?.useHttps ?: false) }
    var wasScannedWithoutPassword by remember(initial) { mutableStateOf(initial != null && initial.password.isEmpty()) }
    val shape = RoundedCornerShape(8.dp)

    val launchInnerQrScanner = rememberQrScanner(
        prompt = "Scan Server QR Code",
        onResult = { contents ->
            parseServerUrl(contents).fold(
                onSuccess = { parsed ->
                    name = parsed.displayName
                    protocol = parsed.protocol
                    host = parsed.host
                    port = parsed.port.toString()
                    username = parsed.username
                    password = parsed.password
                    basePath = parsed.basePath
                    useHttps = parsed.useHttps
                    wasScannedWithoutPassword = parsed.password.isEmpty()
                },
                onFailure = { err ->
                    onScanMessage("Not a valid server QR code: ${err.message ?: "Invalid format"}")
                }
            )
        },
        onMessage = onScanMessage
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Add Network Server", modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = launchInnerQrScanner,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.tvFocusRing(shape, area = TvFocusArea.CONTENT, focusKey = "net_dlg_scan_qr")
                ) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Scan QR", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (host.isNotBlank() && !isLocalOrPrivateAddress(host)) {
                    Surface(
                        shape = shape,
                        color = Color(0xFFFF9500).copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFFF9500), modifier = Modifier.size(18.dp))
                            Text(
                                "This address is not on your local network. Only continue if you trust it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFF9500),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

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
                    onValueChange = {
                        password = it
                        if (it.isNotEmpty()) wasScannedWithoutPassword = false
                    },
                    label = { Text("Password") },
                    supportingText = if (wasScannedWithoutPassword && password.isEmpty()) {
                        {
                            Text(
                                "The QR code does not include a password. Enter it to connect.",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else null,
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
