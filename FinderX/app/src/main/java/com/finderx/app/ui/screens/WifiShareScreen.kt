package com.finderx.app.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.WifiTethering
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.network.NearbyShareDevice
import com.finderx.app.data.network.WifiShareEngine
import com.finderx.app.data.network.WifiShareMode
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.LocalFinderColors
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ShareTab(val label: String) {
    SEND("Send"),
    RECEIVE("Receive"),
    HISTORY("History")
}

@Composable
fun WifiShareScreen(
    engine: WifiShareEngine,
    toolsEngine: FileToolsEngine,
    currentFolderPath: String,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()
    val state by engine.state.collectAsState()

    var activeTab by remember { mutableStateOf(if (state.queue.isNotEmpty() || state.mode == WifiShareMode.SENDING) ShareTab.SEND else ShareTab.RECEIVE) }
    var deviceNameInput by remember(state.deviceName) { mutableStateOf(state.deviceName) }
    var manualAddress by remember { mutableStateOf("") }
    var manualPin by remember { mutableStateOf("") }
    var addPathInput by remember { mutableStateOf(currentFolderPath) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        engine.startRadar()
    }
    DisposableEffect(Unit) {
        onDispose {
            engine.stopRadar()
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
                    "High-speed local transfer over Wi-Fi or Mobile Hotspot — zero internet, works with phones & PCs",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            if (state.mode != WifiShareMode.IDLE) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    onClick = {
                        engine.stopServer()
                        onMessage("Wi-Fi Share session stopped")
                    }
                ) { Text("Stop") }
            }
        }

        // Mode Switch Tabs (Send / Receive / History)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShareTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = {
                        val badge = when (tab) {
                            ShareTab.SEND -> if (state.queue.isNotEmpty()) " (${state.queue.size})" else ""
                            ShareTab.RECEIVE -> if (state.nearbyDevices.isNotEmpty()) " (${state.nearbyDevices.size})" else ""
                            ShareTab.HISTORY -> if (state.history.isNotEmpty()) " (${state.history.size})" else ""
                        }
                        Text("${tab.label}$badge")
                    },
                    leadingIcon = {
                        val icon = when (tab) {
                            ShareTab.SEND -> Icons.Outlined.Send
                            ShareTab.RECEIVE -> Icons.Outlined.Download
                            ShareTab.HISTORY -> Icons.Outlined.History
                        }
                        Icon(icon, null, modifier = Modifier.size(16.dp))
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

        // Active Session QR & Connection Card (shown when SENDING or RECEIVING_HOST is live)
        if (state.mode != WifiShareMode.IDLE && state.localUrl.isNotBlank()) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    qrBitmap?.let { bmp ->
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = "Wi-Fi Share QR", modifier = Modifier.size(132.dp))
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
                                "Scan QR from any phone/PC browser to send files straight into Download/FinderX_Received.",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                }
            }
        }

        when (activeTab) {
            ShareTab.SEND -> {
                // Device Identity & Security Card
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Send Queue (${state.queue.size} items • ${formatFileSize(state.queue.sumOf { it.sizeBytes })})", style = MaterialTheme.typography.titleMedium)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = addPathInput,
                                onValueChange = { addPathInput = it },
                                label = { Text("File or Folder Path") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = {
                                val f = File(addPathInput.trim())
                                if (f.exists()) {
                                    engine.enqueuePaths(listOf(f.absolutePath))
                                    onMessage("Added ${f.name} to share queue")
                                } else {
                                    onMessage("Path not found: $addPathInput")
                                }
                            }) {
                                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val f = File(currentFolderPath)
                                if (f.exists()) {
                                    engine.enqueuePaths(listOf(f.absolutePath))
                                    onMessage("Added folder ${f.name}")
                                }
                            }) { Text("+ Current Folder") }
                            if (state.queue.isNotEmpty()) {
                                OutlinedButton(onClick = { engine.clearQueue() }) {
                                    Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear")
                                }
                            }
                        }

                        if (state.queue.isEmpty()) {
                            Text(
                                "Tip: Select any files or folders in the Files tab and tap the Wi-Fi Share icon in the toolbar to beam them instantly, or add a path above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        } else {
                            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                            state.queue.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (item.isDirectory) "Folder (auto-zipped) • ${formatFileSize(item.sizeBytes)}" else formatFileSize(item.sizeBytes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = finderColors.secondaryText
                                        )
                                    }
                                    IconButton(onClick = { engine.removeQueueItem(item.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Outlined.Close, "Remove", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Protect with 4-digit PIN", style = MaterialTheme.typography.bodyMedium)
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
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.WifiTethering, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.mode == WifiShareMode.SENDING) "Restart Sender" else "Start Sending (QR + Radar)")
                            }
                        }
                    }
                }

                // Nearby Receivers detected on Radar (1-tap push)
                val receivers = state.nearbyDevices.filter { it.mode == "RECEIVE" }
                if (receivers.isNotEmpty() && state.queue.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Nearby Receivers Ready", style = MaterialTheme.typography.titleMedium)
                            receivers.forEach { peer ->
                                NearbyPeerRow(
                                    peer = peer,
                                    actionLabel = "Send Now",
                                    onAction = {
                                        scope.launch {
                                            engine.sendQueueToPeer(peer.baseUrl, manualPin).fold(
                                                onSuccess = { c -> onMessage("Sent $c item(s) to ${peer.deviceName}") },
                                                onFailure = { onMessage("Send failed: ${it.message}") }
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            ShareTab.RECEIVE -> {
                // Live Nearby Radar Card
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Radar, null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Nearby Devices Radar", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (state.isRadarScanning) "Scanning local Wi-Fi / Hotspot automatically..." else "Radar paused",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = finderColors.secondaryText
                                    )
                                }
                            }
                            IconButton(onClick = { engine.stopRadar(); engine.startRadar(); onMessage("Refreshing nearby radar...") }) {
                                Icon(Icons.Outlined.Refresh, "Refresh Radar")
                            }
                        }

                        val senders = state.nearbyDevices.filter { it.mode == "SEND" }
                        if (senders.isEmpty()) {
                            Text(
                                "No nearby FinderX senders found yet. Make sure both phones are on the same Wi-Fi network or Mobile Hotspot and the sender tapped 'Start Sending'.",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        } else {
                            senders.forEach { peer ->
                                NearbyPeerRow(
                                    peer = peer,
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

                // Receive Dropzone Host (accept files from ANY phone / iPhone / PC via QR)
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Receive from Any Device (QR Dropzone)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Start a local receive hotspot page so an iPhone, Android, or PC browser can beam files directly into Download/FinderX_Received.",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                engine.setDeviceName(deviceNameInput)
                                engine.startReceivingHost().fold(
                                    onSuccess = { url -> onMessage("Receive Dropzone open at $url") },
                                    onFailure = { onMessage(it.message ?: "Unable to start receiver") }
                                )
                            }) {
                                Text(if (state.mode == WifiShareMode.RECEIVING_HOST) "Restart Dropzone" else "Open Receive QR")
                            }
                            OutlinedButton(onClick = {
                                File(state.receiveDirPath).mkdirs()
                                onOpenFolder(state.receiveDirPath)
                            }) {
                                Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp))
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
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = manualPin,
                                onValueChange = { manualPin = it },
                                label = { Text("PIN (opt)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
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
                            }
                        ) { Text("Connect & Download All") }
                    }
                }
            }

            ShareTab.HISTORY -> {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Transfer History", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = {
                                File(state.receiveDirPath).mkdirs()
                                onOpenFolder(state.receiveDirPath)
                            }) { Text("Open Received Folder") }
                        }
                        if (state.history.isEmpty()) {
                            Text("No transfers yet in this session.", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                        } else {
                            state.history.forEach { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { if (File(entry.filePath).isFile) onOpenFile(entry.filePath) }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(if (entry.direction == "Received") Color(0xFF34C759).copy(alpha = 0.14f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (entry.direction == "Received") Icons.Outlined.Download else Icons.Outlined.Send,
                                            null,
                                            tint = if (entry.direction == "Received") Color(0xFF34C759) else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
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
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = {
                    engine.setDeviceName(deviceNameInput)
                    onMessage("Device name updated")
                }) { Text("Save") }
            }
        }
    }
}

@Composable
private fun NearbyPeerRow(
    peer: NearbyShareDevice,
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
        Icon(Icons.Outlined.Smartphone, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(peer.deviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = if (peer.mode == "SEND") {
                "${peer.fileCount} item(s) • ${formatFileSize(peer.totalBytes)} • ${peer.ipAddress}${if (peer.pinRequired) " • PIN" else ""}"
            } else {
                "Waiting to receive • ${peer.ipAddress}"
            }
            Text(details, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = onAction) { Text(actionLabel) }
    }
}
