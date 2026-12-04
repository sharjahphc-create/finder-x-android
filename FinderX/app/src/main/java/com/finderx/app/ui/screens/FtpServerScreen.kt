package com.finderx.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.FtpServerConfig
import com.finderx.app.data.network.FtpProtocol
import com.finderx.app.data.network.FtpServerEngine
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.service.FtpServerService
import com.finderx.app.ui.components.FolderPickerDialog
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FtpServerScreen(
    ftpEngine: FtpServerEngine,
    toolsEngine: FileToolsEngine,
    settings: AppSettings,
    defaultRootPath: String,
    onSaveConfig: (FtpServerConfig) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val monoStyle = if (isTv) FinderTvMono else FinderMono
    val state by ftpEngine.state.collectAsState()

    var portText by remember(settings.ftpPort) { mutableStateOf(settings.ftpPort.toString()) }
    var username by remember(settings.ftpUsername) { mutableStateOf(settings.ftpUsername) }
    var password by remember(settings.ftpPassword) { mutableStateOf(settings.ftpPassword) }
    var allowAnonymous by remember(settings.ftpAnonymous) { mutableStateOf(settings.ftpAnonymous) }
    var readOnly by remember(settings.ftpReadOnly) { mutableStateOf(settings.ftpReadOnly) }
    var rootPath by remember(settings.ftpRootPath) { mutableStateOf(settings.ftpRootPath.ifBlank { defaultRootPath }) }
    var enableExplicitFtps by remember(settings.ftpEnableFtps) { mutableStateOf(settings.ftpEnableFtps) }
    var requireTls by remember(settings.ftpRequireTls) { mutableStateOf(settings.ftpRequireTls) }
    var passiveStartText by remember(settings.ftpPassivePortStart) { mutableStateOf(settings.ftpPassivePortStart.toString()) }
    var passiveEndText by remember(settings.ftpPassivePortEnd) { mutableStateOf(settings.ftpPassivePortEnd.toString()) }
    var maxConnText by remember(settings.ftpMaxConnections) { mutableStateOf(settings.ftpMaxConnections.toString()) }
    var idleTimeoutText by remember(settings.ftpIdleTimeoutSeconds) { mutableStateOf(settings.ftpIdleTimeoutSeconds.toString()) }
    var ipAllowList by remember(settings.ftpIpAllowList) { mutableStateOf(settings.ftpIpAllowList) }
    var certBusy by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var rootPathError by remember { mutableStateOf<String?>(null) }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val controlShape = RoundedCornerShape(8.dp)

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

    // Pre-generate or load the local FTPS certificate fingerprint when user turns on Explicit FTPS
    LaunchedEffect(enableExplicitFtps) {
        if (enableExplicitFtps && state.tlsCertFingerprintSha256.isBlank()) {
            certBusy = true
            withContext(Dispatchers.IO) {
                ftpEngine.ensureTlsCertificateFingerprint()
            }.onFailure { err ->
                onMessage("Could not prepare FTPS certificate: ${err.message}")
            }
            certBusy = false
        }
    }

    val qrBitmap = remember(state.addressUrl) {
        if (state.isRunning && state.addressUrl.isNotBlank()) toolsEngine.generateQrCode(state.addressUrl, 400) else null
    }

    fun buildConfig(): FtpServerConfig {
        val port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 2121
        val rawStart = passiveStartText.toIntOrNull() ?: FtpProtocol.DEFAULT_PASSIVE_PORT_START
        val rawEnd = passiveEndText.toIntOrNull() ?: FtpProtocol.DEFAULT_PASSIVE_PORT_END
        val range = FtpProtocol.normalizePassivePortRange(rawStart, rawEnd)
        val maxConn = maxConnText.toIntOrNull()?.coerceIn(1, 32) ?: FtpProtocol.DEFAULT_MAX_CONNECTIONS
        val idleSec = idleTimeoutText.toIntOrNull()?.coerceIn(30, 3600) ?: FtpProtocol.DEFAULT_IDLE_TIMEOUT_SEC
        return FtpServerConfig(
            port = port,
            username = username,
            password = password,
            allowAnonymous = allowAnonymous,
            readOnly = readOnly,
            rootPath = rootPath.ifBlank { defaultRootPath },
            enableExplicitFtps = enableExplicitFtps,
            requireTls = enableExplicitFtps && requireTls,
            passivePortStart = range.start,
            passivePortEnd = range.end,
            maxConnections = maxConn,
            idleTimeoutSeconds = idleSec,
            ipAllowList = ipAllowList.trim()
        )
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
                Text("FTP / FTPS Server", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "RFC 2428/3659/4217 compatible • FileZilla, WinSCP, macOS Finder & Quick Settings Tile",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = if (state.isRunning) Color(0xFFFF3B30) else MaterialTheme.colorScheme.primary),
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "ftp_start_stop"),
                onClick = {
                    if (state.isRunning) {
                        FtpServerService.stop(context)
                        onMessage("FTP Server stopped")
                    } else {
                        val cfg = buildConfig()
                        onSaveConfig(cfg)
                        FtpServerService.start(context, cfg)
                        onMessage(
                            if (cfg.enableExplicitFtps) "Starting Explicit FTPS Server on port ${cfg.port}"
                            else "Starting FTP Server on port ${cfg.port}"
                        )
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
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Server Online", color = Color(0xFF34C759), fontWeight = FontWeight.SemiBold)
                            if (state.ftpsEnabled) {
                                Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFF34C759).copy(alpha = 0.14f)) {
                                    Text(
                                        if (state.tlsRequired) "TLS REQUIRED" else "EXPLICIT FTPS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF28A745),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(state.addressUrl, style = monoStyle, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Active clients: ${state.activeConnections}/${state.maxConnections} • Passive ports: ${state.passivePortRange}",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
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

        // Core Server Configuration
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Server Configuration", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    enabled = !state.isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                    modifier = Modifier.fillMaxWidth().tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_port")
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
                            modifier = Modifier.weight(1f).tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_root")
                        )
                        OutlinedButton(
                            onClick = { showFolderPicker = true },
                            enabled = !state.isRunning,
                            modifier = Modifier.tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_choose_root")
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        enabled = !state.isRunning && !allowAnonymous,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_user")
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !state.isRunning && !allowAnonymous,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_pass")
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(controlShape)
                        .clickable(enabled = !state.isRunning) { allowAnonymous = !allowAnonymous }
                        .tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_anon")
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
                        .clip(controlShape)
                        .clickable(enabled = !state.isRunning) { readOnly = !readOnly }
                        .tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_readonly")
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Read-Only Mode")
                    Switch(checked = readOnly, onCheckedChange = if (isTv) null else ({ readOnly = it }), enabled = !state.isRunning)
                }
            }
        }

        // Security, Explicit FTPS & Network Limits
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text("Explicit FTPS (TLS) & Network Limits", style = MaterialTheme.typography.titleMedium)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(controlShape)
                        .clickable(enabled = !state.isRunning) {
                            enableExplicitFtps = !enableExplicitFtps
                            if (!enableExplicitFtps) requireTls = false
                        }
                        .tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_enable_ftps")
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Enable Explicit FTPS (AUTH TLS / PBSZ / PROT P)")
                        Text(
                            "Advertises AUTH TLS in FEAT using a local self-signed RSA-2048 certificate",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                    Switch(
                        checked = enableExplicitFtps,
                        onCheckedChange = if (isTv) null else ({
                            enableExplicitFtps = it
                            if (!it) requireTls = false
                        }),
                        enabled = !state.isRunning
                    )
                }

                if (enableExplicitFtps) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(controlShape)
                            .clickable(enabled = !state.isRunning) { requireTls = !requireTls }
                            .tvFocusRing(shape = controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_require_tls")
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Require TLS Before Login")
                            Text(
                                "Reject plaintext USER/PASS until client negotiates AUTH TLS",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        }
                        Switch(checked = requireTls, onCheckedChange = if (isTv) null else ({ requireTls = it }), enabled = !state.isRunning)
                    }

                    // Self-Signed Certificate Fingerprint Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.background)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Self-Signed TLS Certificate (SHA-256 Fingerprint)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = when {
                                certBusy -> "Generating RSA-2048 self-signed certificate..."
                                state.tlsCertFingerprintSha256.isNotBlank() -> state.tlsCertFingerprintSha256
                                else -> "Will be generated automatically on start"
                            },
                            style = monoStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Compare this SHA-256 fingerprint when FileZilla, WinSCP, or Cyberduck asks to trust the certificate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = state.tlsCertFingerprintSha256.isNotBlank(),
                                onClick = {
                                    clipboard.setText(AnnotatedString(state.tlsCertFingerprintSha256))
                                    onMessage("Copied FTPS certificate SHA-256 fingerprint")
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_copy_fp")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Fingerprint")
                            }
                            OutlinedButton(
                                enabled = !state.isRunning && !certBusy,
                                onClick = {
                                    certBusy = true
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) { ftpEngine.regenerateTlsCertificate() }
                                        certBusy = false
                                        res.fold(
                                            onSuccess = { onMessage("Generated new FTPS certificate") },
                                            onFailure = { onMessage(it.message ?: "Certificate regeneration failed") }
                                        )
                                    }
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_regen_cert")
                            ) {
                                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Regenerate Cert")
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = passiveStartText,
                        onValueChange = { passiveStartText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Passive Port Start") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_pasv_start")
                    )
                    OutlinedTextField(
                        value = passiveEndText,
                        onValueChange = { passiveEndText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Passive Port End") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_pasv_end")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = maxConnText,
                        onValueChange = { maxConnText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Max Connections (1–32)") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_max_conn")
                    )
                    OutlinedTextField(
                        value = idleTimeoutText,
                        onValueChange = { idleTimeoutText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Idle Timeout (sec)") },
                        singleLine = true,
                        enabled = !state.isRunning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                        modifier = Modifier.weight(1f).tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_idle_timeout")
                    )
                }

                OutlinedTextField(
                    value = ipAllowList,
                    onValueChange = { ipAllowList = it },
                    label = { Text("IP Allow-List (optional, blank = allow all LAN)") },
                    placeholder = { Text("e.g. 192.168.1.0/24, 192.168.1.42, 10.0.0.*") },
                    singleLine = true,
                    enabled = !state.isRunning,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_allowlist")
                )
            }
        }

        // Protocol Verification & Client Compatibility Notes
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Protocol Compatibility & Client Verification", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Supported extensions: EPSV, EPRT, PASV, PORT, MLSD, MLST (with OPTS MLST), MFMT (timestamp preservation), MDTM, SIZE, REST STREAM (resumable upload/download), UTF8, TVFS, SITE CHMOD (safe Android no-op), and optional Explicit FTPS (AUTH TLS / PBSZ 0 / PROT P).",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
                Text(
                    "• FileZilla / WinSCP / Cyberduck: Choose \"Require explicit FTP over TLS\" when FTPS is enabled, verify the SHA-256 fingerprint above, and use Passive mode (EPSV/PASV).",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
                Text(
                    "• macOS Finder (Cmd+K): Connects read-only over plain FTP (keep \"Require TLS\" off for macOS Finder; use Cyberduck/FileZilla for write + FTPS).",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
        }

        // Live Connection & Transfer Log with TLS State Badges
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Connection & Transfer Log", style = MaterialTheme.typography.titleMedium)
                    if (state.logs.isNotEmpty()) {
                        TextButton(
                            onClick = { ftpEngine.clearLogs() },
                            modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ftp_clear_log")
                        ) { Text("Clear") }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                if (state.logs.isEmpty()) {
                    Text("No FTP activity yet.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                } else {
                    state.logs.take(50).forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (entry.tlsState.isNotBlank()) {
                                val badgeColor = when (entry.tlsState) {
                                    "TLS+P", "TLS", "FTPS" -> Color(0xFF28A745)
                                    "BLOCKED", "LIMIT", "TLS-ERR" -> Color(0xFFFF3B30)
                                    else -> finderColors.secondaryText
                                }
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        entry.tlsState,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                "[${timeFmt.format(Date(entry.timestamp))}] ${entry.clientAddress} — ${entry.message}",
                                style = monoStyle,
                                color = if (entry.isError) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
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
