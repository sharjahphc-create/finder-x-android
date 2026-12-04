package com.finderx.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.finderx.app.data.model.ApkInstallStatus
import com.finderx.app.data.model.PairedDevice
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.network.NearbyShareDevice
import com.finderx.app.data.network.WifiShareEngine
import com.finderx.app.data.network.WifiShareMode
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ShareTab(val label: String) {
    SEND("Send"),
    RECEIVE("Receive"),
    PAIRED("Paired Devices"),
    HISTORY("History")
}

@Composable
fun WifiShareScreen(
    engine: WifiShareEngine,
    toolsEngine: FileToolsEngine,
    currentFolderPath: String,
    preferReceiveTab: Boolean = false,
    onConsumePreferReceive: () -> Unit = {},
    onOpenFolder: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val state by engine.state.collectAsState()
    val pairedDevices by engine.pairedDevices.collectAsState()

    var activeTab by remember {
        mutableStateOf(
            if (preferReceiveTab) ShareTab.RECEIVE
            else if (state.queue.isNotEmpty() || state.mode == WifiShareMode.SENDING) ShareTab.SEND
            else if (isTv) ShareTab.RECEIVE
            else ShareTab.SEND
        )
    }
    var deviceNameInput by remember(state.deviceName) { mutableStateOf(state.deviceName) }
    var manualAddress by remember { mutableStateOf("") }
    var manualPin by remember { mutableStateOf("") }
    var addPathInput by remember { mutableStateOf(currentFolderPath) }

    var showPhonePairDialog by remember { mutableStateOf(false) }
    var showTvPairDialog by remember { mutableStateOf(false) }
    var pairHostInput by remember { mutableStateOf("") }
    var pairCodeInput by remember { mutableStateOf("") }
    var isPairingBusy by remember { mutableStateOf(false) }

    var renameTarget by remember { mutableStateOf<PairedDevice?>(null) }
    var renameText by remember { mutableStateOf("") }
    var removeConfirmTarget by remember { mutableStateOf<PairedDevice?>(null) }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val controlShape = RoundedCornerShape(8.dp)

    val qrScanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            isPairingBusy = true
            scope.launch {
                engine.pairWithQrUri(contents).fold(
                    onSuccess = { paired ->
                        showPhonePairDialog = false
                        onMessage("Paired with ${paired.displayName}")
                    },
                    onFailure = { err ->
                        onMessage("QR pairing failed: ${err.message}")
                    }
                )
                isPairingBusy = false
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val opts = ScanOptions().apply {
                setPrompt("Scan FinderX TV Pairing QR Code")
                setBeepEnabled(true)
                setOrientationLocked(false)
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            }
            qrScanLauncher.launch(opts)
        } else {
            onMessage("Camera permission denied — type the 6-digit TV pairing code instead")
        }
    }

    fun launchQrScanner() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val opts = ScanOptions().apply {
                setPrompt("Scan FinderX TV Pairing QR Code")
                setBeepEnabled(true)
                setOrientationLocked(false)
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            }
            qrScanLauncher.launch(opts)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(preferReceiveTab) {
        if (preferReceiveTab) {
            activeTab = ShareTab.RECEIVE
            onConsumePreferReceive()
        }
    }

    LaunchedEffect(Unit) {
        engine.startRadar()
        engine.refreshPairedOnlineStatus()
    }

    DisposableEffect(Unit) {
        onDispose {
            // Keep radar active across MainFinderScreen if background paired online checks need it; only refresh on re-enter
        }
    }

    val qrUrl = remember(state.localUrl, state.requirePin, state.pinCode) {
        if (state.localUrl.isBlank()) ""
        else if (state.requirePin && state.pinCode.isNotBlank()) "${state.localUrl}/?pin=${state.pinCode}"
        else state.localUrl
    }
    val qrBitmap = remember(qrUrl) {
        if (qrUrl.isNotBlank()) toolsEngine.generateQrCode(qrUrl, 420) else null
    }
    val pairingQrBitmap = remember(state.pairingQrUri) {
        if (state.pairingQrUri.isNotBlank()) toolsEngine.generateQrCode(state.pairingQrUri, 480) else null
    }

    val onlinePairedTvs = remember(pairedDevices, state.onlinePairedDeviceIds, state.nearbyDevices) {
        pairedDevices.filter { dev ->
            dev.isTv && (dev.id in state.onlinePairedDeviceIds || state.nearbyDevices.any { it.id == dev.id && it.mode == "RECEIVE" })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Wi-Fi Share (Quick Share)", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "High-speed local LAN transfer, paired TV one-tap install, and browser dropzone",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            if (!isTv && onlinePairedTvs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF34C759).copy(alpha = 0.14f),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF34C759)))
                        Text(
                            "TV online",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF28A745),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (state.mode != WifiShareMode.IDLE) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    onClick = {
                        engine.stopServer()
                        onMessage("Wi-Fi Share session stopped")
                    },
                    modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_stop")
                ) { Text("Stop") }
            }
        }

        // Mode Switch Tabs (Send / Receive / Paired Devices / History)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShareTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_tab_${tab.name}"),
                    label = {
                        val badge = when (tab) {
                            ShareTab.SEND -> if (state.queue.isNotEmpty()) " (${state.queue.size})" else ""
                            ShareTab.RECEIVE -> if (state.nearbyDevices.isNotEmpty()) " (${state.nearbyDevices.size})" else ""
                            ShareTab.PAIRED -> if (pairedDevices.isNotEmpty()) " (${pairedDevices.size})" else ""
                            ShareTab.HISTORY -> if (state.history.isNotEmpty()) " (${state.history.size})" else ""
                        }
                        Text("${tab.label}$badge")
                    },
                    leadingIcon = {
                        val icon = when (tab) {
                            ShareTab.SEND -> Icons.Outlined.Send
                            ShareTab.RECEIVE -> Icons.Outlined.Download
                            ShareTab.PAIRED -> Icons.Outlined.Tv
                            ShareTab.HISTORY -> Icons.Outlined.History
                        }
                        Icon(icon, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                    }
                )
            }
        }

        // Live Transfer Speed & Progress Banner
        if (state.transfer.isActive || state.transfer.completedFiles > 0 || state.transfer.errorMessage != null) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (state.transfer.isActive) "${state.transfer.direction}: ${state.transfer.currentFileName}"
                            else state.transfer.errorMessage ?: state.transfer.currentFileName,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.transfer.errorMessage != null) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.transfer.speedBytesPerSec > 0L) {
                            Text(
                                "${formatFileSize(state.transfer.speedBytesPerSec)}/s",
                                style = FinderMono,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (state.transfer.isActive) {
                        LinearProgressIndicator(progress = { state.transfer.fraction }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                    }
                    Text(
                        "${state.transfer.completedFiles}/${state.transfer.totalFiles} items • ${formatFileSize(state.transfer.transferredBytes)} / ${formatFileSize(state.transfer.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                }
            }
        }

        // Active Session QR & Connection Card
        if (state.mode != WifiShareMode.IDLE && state.localUrl.isNotBlank()) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    qrBitmap?.let { bmp ->
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = "Wi-Fi Share QR", modifier = Modifier.size(132.dp.tvScaled(isTv)))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = if (state.mode == WifiShareMode.SENDING) "Broadcasting Files (Sender)" else "Receive Dropzone Active",
                            color = Color(0xFF34C759),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(state.localUrl, style = FinderMono, fontWeight = FontWeight.SemiBold)
                        if (state.requirePin && state.pinCode.isNotBlank()) {
                            Text("4-Digit PIN: ${state.pinCode}", style = FinderMono, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = if (state.mode == WifiShareMode.SENDING)
                                "Scan QR with any phone/PC browser, or open FinderX → Wi-Fi Share → Receive on another device on the same Wi-Fi/Hotspot."
                            else
                                "Scan QR from any phone/PC browser, or send one-tap from a paired phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                }
            }
        }

        when (activeTab) {
            ShareTab.SEND -> {
                // One-Tap Paired TV Send Card when paired TV is online
                if (!isTv && pairedDevices.any { it.isTv }) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Paired TVs (One-Tap Send)", style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { engine.refreshPairedOnlineStatus() }) { Text("Ping") }
                            }
                            pairedDevices.filter { it.isTv }.forEach { tv ->
                                val online = engine.isPairedDeviceOnline(tv.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.background)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.Tv, null, tint = if (online) Color(0xFF34C759) else finderColors.secondaryText)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(tv.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (online) {
                                                Text(
                                                    "TV online",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF28A745),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Text(
                                            "${tv.lastIp}:${tv.lastPort} • HMAC authenticated (no PIN)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = finderColors.secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        enabled = state.queue.isNotEmpty() && !state.transfer.isActive,
                                        onClick = {
                                            scope.launch {
                                                engine.sendQueueToPairedDevice(tv).fold(
                                                    onSuccess = { c -> onMessage("Sent $c item(s) to ${tv.displayName}") },
                                                    onFailure = { onMessage("Send to TV failed: ${it.message}") }
                                                )
                                            }
                                        },
                                        modifier = Modifier.tvFocusRing(controlShape)
                                    ) { Text("Send to TV") }
                                }
                            }
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Send Queue (${state.queue.size} items • ${formatFileSize(state.queue.sumOf { it.sizeBytes })})", style = MaterialTheme.typography.titleMedium)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = addPathInput,
                                onValueChange = { addPathInput = it },
                                label = { Text("File or Folder Path") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.weight(1f).tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_add_path")
                            )
                            OutlinedButton(
                                onClick = {
                                    val f = File(addPathInput.trim())
                                    if (f.exists()) {
                                        engine.enqueuePaths(listOf(f.absolutePath))
                                        onMessage("Added ${f.name} to share queue")
                                    } else {
                                        onMessage("Path not found: $addPathInput")
                                    }
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_add_btn")
                            ) {
                                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val f = File(currentFolderPath)
                                    if (f.exists()) {
                                        engine.enqueuePaths(listOf(f.absolutePath))
                                        onMessage("Added folder ${f.name}")
                                    }
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_add_cur")
                            ) { Text("+ Current Folder") }
                            if (state.queue.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { engine.clearQueue() },
                                    modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_clear")
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear")
                                }
                            }
                        }

                        if (state.queue.isEmpty()) {
                            Text(
                                "Tip: Select any files or folders in Files — or select multiple apps in APK Manager — to queue and send them together.",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        } else {
                            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                            state.queue.forEach { item ->
                                val prog = state.itemProgress[item.id]
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            when {
                                                item.isDirectory -> Icons.Outlined.Folder
                                                item.isAppPackage -> Icons.Outlined.Tv
                                                else -> Icons.Outlined.InsertDriveFile
                                            },
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp.tvScaled(isTv))
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val subtitle = buildString {
                                                append(if (item.isDirectory) "Folder (auto-zipped) • ${formatFileSize(item.sizeBytes)}" else formatFileSize(item.sizeBytes))
                                                if (prog != null && prog.statusDetail.isNotBlank()) {
                                                    append(" • ${prog.statusDetail}")
                                                }
                                            }
                                            Text(
                                                subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = when (prog?.installStatus) {
                                                    ApkInstallStatus.INSTALLED -> Color(0xFF28A745)
                                                    ApkInstallStatus.FAILED -> Color(0xFFFF3B30)
                                                    ApkInstallStatus.USER_CANCELLED -> Color(0xFFFF9500)
                                                    ApkInstallStatus.INSTALLING -> MaterialTheme.colorScheme.primary
                                                    else -> finderColors.secondaryText
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = { engine.removeQueueItem(item.id) },
                                            modifier = Modifier.size(if (isTv) 40.dp else 28.dp).tvFocusRing(controlShape)
                                        ) {
                                            Icon(Icons.Outlined.Close, "Remove", modifier = Modifier.size(16.dp.tvScaled(isTv)))
                                        }
                                    }
                                    if (prog != null && (prog.transferredBytes > 0L || prog.state != com.finderx.app.data.network.QueueTransferState.QUEUED)) {
                                        LinearProgressIndicator(
                                            progress = { prog.fraction },
                                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(controlShape)
                                .tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_pin_toggle")
                                .clickable { engine.setRequirePin(!state.requirePin) }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Protect unpaired sessions with 4-digit PIN", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = state.requirePin, onCheckedChange = { engine.setRequirePin(it) })
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    engine.setDeviceName(deviceNameInput)
                                    engine.startSending().fold(
                                        onSuccess = { url -> onMessage("Sharing live at $url") },
                                        onFailure = { onMessage(it.message ?: "Unable to start sharing") }
                                    )
                                },
                                modifier = Modifier.weight(1f).tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_start_send")
                            ) {
                                Icon(Icons.Outlined.WifiTethering, null, modifier = Modifier.size(18.dp.tvScaled(isTv)))
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.mode == WifiShareMode.SENDING) "Restart Sender" else "Start Sending (QR + Radar)")
                            }
                        }
                    }
                }

                // Nearby Receivers detected on Radar
                val receivers = state.nearbyDevices.filter { it.mode == "RECEIVE" }
                if (receivers.isNotEmpty() && state.queue.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Nearby Receivers Ready", style = MaterialTheme.typography.titleMedium)
                            receivers.forEach { peer ->
                                val pairedMatch = pairedDevices.firstOrNull { it.id == peer.id }
                                NearbyPeerRow(
                                    peer = peer,
                                    isPaired = pairedMatch != null,
                                    isTv = isTv,
                                    actionLabel = if (pairedMatch != null) "One-Tap Send" else "Send Now",
                                    onAction = {
                                        scope.launch {
                                            if (pairedMatch != null) {
                                                engine.sendQueueToPairedDevice(pairedMatch).fold(
                                                    onSuccess = { c -> onMessage("Sent $c item(s) to ${peer.deviceName}") },
                                                    onFailure = { onMessage("Send failed: ${it.message}") }
                                                )
                                            } else {
                                                engine.sendQueueToPeer(peer.baseUrl, manualPin).fold(
                                                    onSuccess = { c -> onMessage("Sent $c item(s) to ${peer.deviceName}") },
                                                    onFailure = { onMessage("Send failed: ${it.message}") }
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            ShareTab.RECEIVE -> {
                if (isTv) {
                    // TV Pairing Controls Card ("Allow pairing" off until user opens pairing screen)
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.QrCode2, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp.tvScaled(isTv)))
                                    Column {
                                        Text("Pair a Phone Once", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Paired phones can send apps with one tap and zero PIN retyping",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = finderColors.secondaryText
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(controlShape)
                                    .tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_tv_allow_pair")
                                    .clickable { engine.setAllowPairing(!state.allowPairing) }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Allow pairing", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (state.allowPairing) "Active — pairing code ${state.pairingCode}" else "Off until you open the pairing screen",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (state.allowPairing) Color(0xFF28A745) else finderColors.secondaryText
                                    )
                                }
                                Switch(checked = state.allowPairing, onCheckedChange = { engine.setAllowPairing(it) })
                            }
                            Button(
                                onClick = {
                                    engine.openPairingMode().fold(
                                        onSuccess = { showTvPairDialog = true },
                                        onFailure = { onMessage("Unable to start pairing host: ${it.message}") }
                                    )
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_tv_open_pair")
                            ) {
                                Icon(Icons.Outlined.QrCode2, null, modifier = Modifier.size(18.dp.tvScaled(isTv)))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Pairing Screen (QR + 6-Digit Code)")
                            }
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Radar, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp.tvScaled(isTv)))
                                Column {
                                    Text("Nearby Devices Radar", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (state.isRadarScanning) "Scanning local Wi-Fi / Hotspot automatically..." else "Radar paused",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = finderColors.secondaryText
                                    )
                                }
                            }
                            IconButton(
                                onClick = { engine.stopRadar(); engine.startRadar(); engine.refreshPairedOnlineStatus(); onMessage("Refreshing nearby radar...") },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_refresh_radar")
                            ) {
                                Icon(Icons.Outlined.Refresh, "Refresh Radar")
                            }
                        }

                        val senders = state.nearbyDevices.filter { it.mode == "SEND" }
                        if (senders.isEmpty()) {
                            Text(
                                "No nearby FinderX senders found yet. Make sure both devices are on the same Wi-Fi network or Mobile Hotspot and the sender tapped 'Start Sending'.",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        } else {
                            senders.forEach { peer ->
                                NearbyPeerRow(
                                    peer = peer,
                                    isPaired = pairedDevices.any { it.id == peer.id },
                                    isTv = isTv,
                                    actionLabel = "Receive All",
                                    onAction = {
                                        scope.launch {
                                            engine.receiveFromPeer(peer.baseUrl, manualPin).fold(
                                                onSuccess = { c -> onMessage("Received $c file(s) from ${peer.deviceName}") },
                                                onFailure = { onMessage(it.message ?: "Receive failed") }
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Receive Dropzone Host
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Receive from Any Device (QR Dropzone)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Start a local receive hotspot page so an iPhone, Android, or PC browser can beam files directly into Download/FinderX_Received.",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    engine.setDeviceName(deviceNameInput)
                                    engine.startReceivingHost().fold(
                                        onSuccess = { url -> onMessage("Receive Dropzone open at $url") },
                                        onFailure = { onMessage(it.message ?: "Unable to start receiver") }
                                    )
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_open_qr")
                            ) {
                                Text(if (state.mode == WifiShareMode.RECEIVING_HOST) "Restart Dropzone" else "Open Receive QR")
                            }
                            OutlinedButton(
                                onClick = {
                                    File(state.receiveDirPath).mkdirs()
                                    onOpenFolder(state.receiveDirPath)
                                },
                                modifier = Modifier.tvFocusRing(controlShape, area = TvFocusArea.CONTENT, focusKey = "ws_rec_folder")
                            ) {
                                Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                                Spacer(Modifier.width(4.dp))
                                Text("Received Folder")
                            }
                        }
                    }
                }

                // Direct Connect by IP:Port / URL
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Connect Directly by IP / Link", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = manualAddress,
                                onValueChange = { manualAddress = it },
                                label = { Text("Sender IP or URL (e.g. 192.168.1.25:48920)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.weight(2f).tvFocusRing(controlShape)
                            )
                            OutlinedTextField(
                                value = manualPin,
                                onValueChange = { manualPin = it },
                                label = { Text("PIN (opt)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.weight(1f).tvFocusRing(controlShape)
                            )
                        }
                        Button(
                            onClick = {
                                if (manualAddress.isBlank()) {
                                    onMessage("Enter sender IP address or URL first")
                                } else {
                                    scope.launch {
                                        engine.receiveFromPeer(manualAddress, manualPin).fold(
                                            onSuccess = { c -> onMessage("Downloaded $c item(s) to Download/FinderX_Received") },
                                            onFailure = { onMessage(it.message ?: "Connection failed") }
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.tvFocusRing(controlShape)
                        ) { Text("Connect & Download All") }
                    }
                }
            }

            ShareTab.PAIRED -> {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Paired Devices", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (isTv) "Phones paired with this TV use signed one-tap transfers with no PIN."
                                    else "Pair your Android TV once via QR or 6-digit code for one-tap app installs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = finderColors.secondaryText
                                )
                            }
                            if (isTv) {
                                Button(
                                    onClick = {
                                        engine.openPairingMode().fold(
                                            onSuccess = { showTvPairDialog = true },
                                            onFailure = { onMessage(it.message ?: "Unable to open pairing") }
                                        )
                                    },
                                    modifier = Modifier.tvFocusRing(controlShape)
                                ) {
                                    Icon(Icons.Outlined.QrCode2, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pair Phone")
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { engine.refreshPairedOnlineStatus() },
                                        modifier = Modifier.tvFocusRing(controlShape)
                                    ) { Text("Refresh") }
                                    Button(
                                        onClick = {
                                            val pairingCandidate = state.nearbyDevices.firstOrNull { it.isTv && it.allowPairing }
                                                ?: state.nearbyDevices.firstOrNull { it.isTv }
                                            if (pairingCandidate != null && pairHostInput.isBlank()) {
                                                pairHostInput = "${pairingCandidate.ipAddress}:${pairingCandidate.port}"
                                            }
                                            showPhonePairDialog = true
                                        },
                                        modifier = Modifier.tvFocusRing(controlShape)
                                    ) {
                                        Icon(Icons.Outlined.QrCodeScanner, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pair TV")
                                    }
                                }
                            }
                        }

                        if (isTv) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(controlShape)
                                    .tvFocusRing(controlShape)
                                    .clickable { engine.setAllowPairing(!state.allowPairing) }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Allow pairing", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (state.allowPairing) "Listening for pairing requests (Code: ${state.pairingCode})"
                                        else "Off until you open the pairing screen",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (state.allowPairing) Color(0xFF28A745) else finderColors.secondaryText
                                    )
                                }
                                Switch(checked = state.allowPairing, onCheckedChange = { engine.setAllowPairing(it) })
                            }
                        }

                        if (pairedDevices.isEmpty()) {
                            Text(
                                if (isTv) "No phones paired yet. Select 'Pair Phone' to display a QR code and 6-digit pairing code."
                                else "No paired TVs yet. Open FinderX on your TV -> Pair Phone, then tap 'Pair TV' here to scan or type the 6-digit code.",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        } else {
                            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                            pairedDevices.forEach { dev ->
                                val isOnline = engine.isPairedDeviceOnline(dev.id)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.background)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            if (dev.isTv) Icons.Outlined.Tv else Icons.Outlined.Smartphone,
                                            null,
                                            tint = if (isOnline) Color(0xFF34C759) else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(26.dp.tvScaled(isTv))
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(dev.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (isOnline) {
                                                    Text(
                                                        if (dev.isTv) "TV online" else "Online",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color(0xFF28A745),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            Text(
                                                "${if (dev.lastIp.isNotBlank()) "${dev.lastIp}:${dev.lastPort}" else "Waiting on LAN"} • Paired HMAC key stored",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = finderColors.secondaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!isTv && state.queue.isNotEmpty()) {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        engine.sendQueueToPairedDevice(dev).fold(
                                                            onSuccess = { c -> onMessage("Sent $c item(s) to ${dev.displayName}") },
                                                            onFailure = { onMessage("Send failed: ${it.message}") }
                                                        )
                                                    }
                                                },
                                                modifier = Modifier.tvFocusRing(controlShape)
                                            ) { Text("Send") }
                                        }
                                        IconButton(
                                            onClick = {
                                                renameTarget = dev
                                                renameText = dev.displayName
                                            },
                                            modifier = Modifier.tvFocusRing(controlShape)
                                        ) { Icon(Icons.Outlined.Edit, "Rename") }
                                        IconButton(
                                            onClick = { removeConfirmTarget = dev },
                                            modifier = Modifier.tvFocusRing(controlShape)
                                        ) { Icon(Icons.Outlined.DeleteOutline, "Remove", tint = Color(0xFFFF3B30)) }
                                    }

                                    if (!dev.isTv) {
                                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(controlShape)
                                                .tvFocusRing(controlShape)
                                                .clickable {
                                                    engine.setPairedDeviceTrustForApkInstalls(dev.id, !dev.trustForApkInstalls)
                                                    onMessage(
                                                        if (!dev.trustForApkInstalls) "Trusted ${dev.displayName} for installs (signature changes still confirm)"
                                                        else "Review screen re-enabled for ${dev.displayName}"
                                                    )
                                                }
                                                .padding(vertical = 2.dp, horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text("Trust this phone for app installs", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "Skips safety review for valid apps (always confirms signature changes & downgrades)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = finderColors.secondaryText
                                                )
                                            }
                                            Switch(
                                                checked = dev.trustForApkInstalls,
                                                onCheckedChange = { trusted ->
                                                    engine.setPairedDeviceTrustForApkInstalls(dev.id, trusted)
                                                    onMessage(
                                                        if (trusted) "Trusted ${dev.displayName} for installs (signature changes still confirm)"
                                                        else "Review screen re-enabled for ${dev.displayName}"
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ShareTab.HISTORY -> {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Transfer History", style = MaterialTheme.typography.titleMedium)
                            TextButton(
                                onClick = {
                                    File(state.receiveDirPath).mkdirs()
                                    onOpenFolder(state.receiveDirPath)
                                },
                                modifier = Modifier.tvFocusRing(controlShape)
                            ) { Text("Open Received Folder") }
                        }
                        if (state.history.isEmpty()) {
                            Text("No transfers yet in this session.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                        } else {
                            state.history.forEach { entry ->
                                val rowShape = RoundedCornerShape(8.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .tvFocusRing(shape = rowShape, area = TvFocusArea.CONTENT, focusKey = "ws_hist_${entry.timestampMs}_${entry.fileName}")
                                        .clickable { if (File(entry.filePath).isFile) onOpenFile(entry.filePath) }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp.tvScaled(isTv))
                                            .clip(CircleShape)
                                            .background(if (entry.direction == "Received") Color(0xFF34C759).copy(alpha = 0.14f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (entry.direction == "Received") Icons.Outlined.Download else Icons.Outlined.Send,
                                            null,
                                            tint = if (entry.direction == "Received") Color(0xFF34C759) else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp.tvScaled(isTv))
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${entry.direction} • ${formatFileSize(entry.sizeBytes)} • ${entry.peerName} • ${timeFmt.format(Date(entry.timestampMs))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = finderColors.secondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (entry.isApk && entry.installStatus != null) {
                                            val statusColor = when (entry.installStatus) {
                                                ApkInstallStatus.INSTALLED -> Color(0xFF28A745)
                                                ApkInstallStatus.FAILED -> Color(0xFFFF3B30)
                                                ApkInstallStatus.USER_CANCELLED -> Color(0xFFFF9500)
                                                ApkInstallStatus.INSTALLING -> MaterialTheme.colorScheme.primary
                                                ApkInstallStatus.WAITING_CONFIRMATION -> finderColors.secondaryText
                                            }
                                            val label = if (entry.installReason.isNotBlank() && entry.installStatus == ApkInstallStatus.FAILED) {
                                                "TV Install: Failed (${entry.installReason})"
                                            } else {
                                                "TV Install: ${entry.installStatus.label}"
                                            }
                                            Text(
                                                label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusColor,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                            }
                        }
                    }
                }
            }
        }

        // Device Name Footer Card
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = deviceNameInput,
                    onValueChange = { deviceNameInput = it },
                    label = { Text("Device Display Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f).tvFocusRing(controlShape)
                )
                OutlinedButton(
                    onClick = {
                        engine.setDeviceName(deviceNameInput)
                        onMessage("Device name updated")
                    },
                    modifier = Modifier.tvFocusRing(controlShape)
                ) { Text("Save") }
            }
        }
    }

    // TV Pairing Dialog (shows QR Code & 6-Digit Pairing Code)
    if (showTvPairDialog) {
        val formattedCode = state.pairingCode.chunked(3).joinToString(" ")
        AlertDialog(
            onDismissRequest = {
                showTvPairDialog = false
                engine.setAllowPairing(false)
            },
            title = { Text("Pair a Phone with This TV") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pairingQrBitmap?.let { bmp ->
                        Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "TV Pairing QR",
                                modifier = Modifier.padding(10.dp).size(196.dp.tvScaled(isTv))
                            )
                        }
                    }
                    Text(
                        text = formattedCode.ifBlank { "------" },
                        style = FinderMono.copy(fontSize = 32.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "On your phone, open FinderX → Wi-Fi Share → Paired Devices → Pair TV, then scan this QR code or enter the 6-digit code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                    if (state.localUrl.isNotBlank()) {
                        Text(state.localUrl, style = FinderMono, color = finderColors.secondaryText)
                    }
                    state.lastPairedPeerName?.let { peerName ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.VerifiedUser, null, tint = Color(0xFF34C759))
                            Text("Paired with $peerName!", color = Color(0xFF28A745), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTvPairDialog = false
                        engine.setAllowPairing(false)
                    },
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(controlShape)
                ) { Text("Done & Lock Pairing") }
            },
            dismissButton = {
                TextButton(
                    onClick = { engine.regeneratePairingCode() },
                    modifier = Modifier.tvFocusRing(controlShape)
                ) { Text("New Code") }
            }
        )
    }

    // Phone Pair TV Dialog (QR Scan or 6-Digit Pairing Code)
    if (showPhonePairDialog) {
        val discoverableTvs = state.nearbyDevices.filter { it.isTv && it.mode == "RECEIVE" }
        AlertDialog(
            onDismissRequest = { if (!isPairingBusy) showPhonePairDialog = false },
            title = { Text("Pair a TV Once") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        enabled = !isPairingBusy,
                        onClick = { launchQrScanner() },
                        modifier = Modifier.fillMaxWidth().tvFocusRing(controlShape)
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scan TV QR Code")
                    }

                    if (discoverableTvs.isNotEmpty()) {
                        Text("Nearby TVs", style = MaterialTheme.typography.labelLarge)
                        discoverableTvs.forEach { tvPeer ->
                            FilterChip(
                                selected = pairHostInput == "${tvPeer.ipAddress}:${tvPeer.port}",
                                onClick = { pairHostInput = "${tvPeer.ipAddress}:${tvPeer.port}" },
                                label = {
                                    Text(
                                        tvPeer.deviceName + if (tvPeer.allowPairing) " (Pairing open)" else ""
                                    )
                                }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = pairHostInput,
                        onValueChange = { pairHostInput = it },
                        label = { Text("TV IP Address (e.g. 192.168.1.42)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth().tvFocusRing(controlShape)
                    )
                    OutlinedTextField(
                        value = pairCodeInput,
                        onValueChange = { pairCodeInput = it.filter { ch -> ch.isDigit() }.take(6) },
                        label = { Text("6-Digit Code on TV") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (!isPairingBusy && pairHostInput.isNotBlank() && pairCodeInput.length == 6) {
                                    isPairingBusy = true
                                    scope.launch {
                                        engine.pairWithTv(pairHostInput, pairingCode = pairCodeInput).fold(
                                            onSuccess = { paired ->
                                                showPhonePairDialog = false
                                                pairCodeInput = ""
                                                onMessage("Paired with ${paired.displayName}")
                                            },
                                            onFailure = { onMessage("Pairing failed: ${it.message}") }
                                        )
                                        isPairingBusy = false
                                    }
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth().tvDialogInitialFocus().tvFocusRing(controlShape)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isPairingBusy && pairHostInput.isNotBlank() && pairCodeInput.length == 6,
                    onClick = {
                        isPairingBusy = true
                        scope.launch {
                            engine.pairWithTv(pairHostInput, pairingCode = pairCodeInput).fold(
                                onSuccess = { paired ->
                                    showPhonePairDialog = false
                                    pairCodeInput = ""
                                    onMessage("Paired with ${paired.displayName}")
                                },
                                onFailure = { onMessage("Pairing failed: ${it.message}") }
                            )
                            isPairingBusy = false
                        }
                    },
                    modifier = Modifier.tvFocusRing(controlShape)
                ) { Text(if (isPairingBusy) "Pairing..." else "Pair Device") }
            },
            dismissButton = {
                TextButton(
                    enabled = !isPairingBusy,
                    onClick = { showPhonePairDialog = false },
                    modifier = Modifier.tvFocusRing(controlShape)
                ) { Text("Cancel") }
            }
        )
    }

    // Rename Paired Device Dialog
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Paired Device") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().tvDialogInitialFocus().tvFocusRing(controlShape)
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        engine.renamePairedDevice(target.id, renameText)
                        renameTarget = null
                        onMessage("Renamed to ${renameText.trim()}")
                    },
                    modifier = Modifier.tvFocusRing(controlShape)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }, modifier = Modifier.tvFocusRing(controlShape)) { Text("Cancel") }
            }
        )
    }

    // Remove Paired Device Confirmation
    removeConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeConfirmTarget = null },
            title = { Text("Remove Paired Device?") },
            text = { Text("Remove \"${target.displayName}\"? You will need a PIN or a new pairing code to reconnect later.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        engine.removePairedDevice(target.id)
                        removeConfirmTarget = null
                        onMessage("Removed ${target.displayName}")
                    },
                    modifier = Modifier.tvFocusRing(controlShape)
                ) { Text("Remove", color = Color(0xFFFF3B30)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { removeConfirmTarget = null },
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(controlShape)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun NearbyPeerRow(
    peer: NearbyShareDevice,
    isPaired: Boolean = false,
    isTv: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            if (peer.isTv) Icons.Outlined.Tv else Icons.Outlined.Smartphone,
            null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp.tvScaled(isTv))
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(peer.deviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (isPaired) {
                    Text("Paired", style = MaterialTheme.typography.labelSmall, color = Color(0xFF28A745), fontWeight = FontWeight.Bold)
                }
            }
            val details = if (peer.mode == "SEND") {
                "${peer.fileCount} item(s) • ${formatFileSize(peer.totalBytes)} • ${peer.ipAddress}${if (peer.pinRequired && !isPaired) " • PIN" else ""}"
            } else {
                "Waiting to receive • ${peer.ipAddress}"
            }
            Text(details, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = onAction, modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))) { Text(actionLabel) }
    }
}
