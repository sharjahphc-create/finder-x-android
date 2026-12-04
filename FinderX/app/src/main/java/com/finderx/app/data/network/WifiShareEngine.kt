package com.finderx.app.data.network

import android.content.Context
import android.os.Build
import android.os.Environment
import android.webkit.MimeTypeMap
import com.finderx.app.data.model.ApkInstallStatus
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.PairedDevice
import com.finderx.app.data.preferences.SecureCredentialStore
import com.finderx.app.ui.tv.DeviceProfile
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

enum class WifiShareMode(val label: String) {
    IDLE("Idle"),
    SENDING("Sending"),
    RECEIVING_HOST("Receiving")
}

enum class QueueTransferState(val label: String) {
    QUEUED("Queued"),
    PREPARING("Preparing"),
    UPLOADING("Sending"),
    SENT("Sent"),
    FAILED("Failed")
}

data class ShareQueueItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val isAppPackage: Boolean = false,
    val packageName: String = ""
)

data class ShareQueueItemProgress(
    val itemId: String,
    val name: String,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val state: QueueTransferState = QueueTransferState.QUEUED,
    val installStatus: ApkInstallStatus? = null,
    val statusDetail: String = ""
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class NearbyShareDevice(
    val id: String,
    val deviceName: String,
    val ipAddress: String,
    val port: Int,
    val mode: String,
    val fileCount: Int,
    val totalBytes: Long,
    val pinRequired: Boolean,
    val isTv: Boolean = false,
    val allowPairing: Boolean = false,
    val lastSeenMs: Long
) {
    val baseUrl: String get() = "http://$ipAddress:$port"
}

data class ReceivedApkEvent(
    val transferId: String,
    val batchId: String,
    val file: File,
    val fileName: String,
    val senderName: String,
    val senderDeviceId: String?,
    val receivedAtMs: Long = System.currentTimeMillis()
)

data class ShareTransferStatus(
    val isActive: Boolean = false,
    val direction: String = "",
    val currentFileName: String = "",
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val errorMessage: String? = null
) {
    val fraction: Float
        get() = when {
            totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalFiles > 0 -> (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class ShareHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val direction: String,
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val peerName: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val transferId: String = "",
    val isApk: Boolean = false,
    val installStatus: ApkInstallStatus? = null,
    val installReason: String = ""
)

data class WifiShareState(
    val mode: WifiShareMode = WifiShareMode.IDLE,
    val deviceName: String = defaultDeviceName(),
    val localUrl: String = "",
    val pinCode: String = "",
    val requirePin: Boolean = false,
    val port: Int = DEFAULT_PORT,
    val queue: List<ShareQueueItem> = emptyList(),
    val itemProgress: Map<String, ShareQueueItemProgress> = emptyMap(),
    val nearbyDevices: List<NearbyShareDevice> = emptyList(),
    val onlinePairedDeviceIds: Set<String> = emptySet(),
    val isRadarScanning: Boolean = false,
    val transfer: ShareTransferStatus = ShareTransferStatus(),
    val history: List<ShareHistoryEntry> = emptyList(),
    val receiveDirPath: String = defaultReceiveDir().absolutePath,
    val statusMessage: String? = null,
    val isTvDevice: Boolean = false,
    val allowPairing: Boolean = false,
    val pairingCode: String = "",
    val pairingQrUri: String = "",
    val lastPairedPeerName: String? = null
) {
    companion object {
        const val DEFAULT_PORT = 48920
        const val DISCOVERY_PORT = 48921

        fun defaultDeviceName(): String {
            val mfg = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            return if (model.startsWith(mfg, ignoreCase = true)) model.ifBlank { "Android Device" }
            else "$mfg $model".trim().ifBlank { "Android Device" }
        }

        fun defaultReceiveDir(): File {
            val downloads = File(Environment.getExternalStorageDirectory(), "Download")
            return File(downloads, "FinderX_Received")
        }
    }
}

class WifiShareEngine(
    private val context: Context,
    private val credentialStore: SecureCredentialStore
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deviceId: String = credentialStore.getOrCreateWifiShareDeviceId()
    val isTvDevice: Boolean = DeviceProfile.isTv(context)

    val pairedDevices: StateFlow<List<PairedDevice>> = credentialStore.pairedDevices

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val replayProtector = PairingAuthCrypto.ReplayProtector()
    private val lastPingAttemptMs = ConcurrentHashMap<String, Long>()
    private val activePingJobs = ConcurrentHashMap<String, Job>()

    private data class ServerTransferStatusRecord(
        val transferId: String,
        val batchId: String,
        val fileName: String,
        val status: ApkInstallStatus,
        val reason: String,
        val updatedAtMs: Long = System.currentTimeMillis()
    )

    private val serverTransferStatuses = ConcurrentHashMap<String, ServerTransferStatusRecord>()
    private val serverBatchTransferIds = ConcurrentHashMap<String, MutableSet<String>>()
    private val activeStatusStreams = ConcurrentHashMap<String, MutableList<BatchStatusStream>>()

    private val _state = MutableStateFlow(WifiShareState(isTvDevice = isTvDevice))
    val state: StateFlow<WifiShareState> = _state.asStateFlow()

    private val _apkReceived = MutableSharedFlow<ReceivedApkEvent>(extraBufferCapacity = 32)
    val apkReceived: SharedFlow<ReceivedApkEvent> = _apkReceived.asSharedFlow()

    private var httpd: ShareHttpServer? = null
    private var beaconJob: Job? = null
    private var radarJob: Job? = null
    private var pairingCodeCreatedAtMs: Long = 0L
    private var pairingFailedAttempts: Int = 0

    fun setDeviceName(name: String) {
        val clean = name.trim().ifBlank { WifiShareState.defaultDeviceName() }
        _state.update { cur ->
            val updatedQr = if (cur.allowPairing && cur.localUrl.isNotBlank() && cur.pairingCode.isNotBlank()) {
                buildPairingUriFromUrl(cur.localUrl, clean, cur.pairingCode)
            } else cur.pairingQrUri
            cur.copy(deviceName = clean, pairingQrUri = updatedQr)
        }
    }

    fun setRequirePin(enabled: Boolean) {
        _state.update { cur ->
            val pin = if (enabled && cur.pinCode.isBlank()) generatePin() else cur.pinCode
            cur.copy(requirePin = enabled, pinCode = pin)
        }
    }

    fun regeneratePin() {
        _state.update { it.copy(pinCode = generatePin()) }
    }

    fun setAllowPairing(enabled: Boolean) {
        if (!enabled) {
            _state.update {
                it.copy(
                    allowPairing = false,
                    pairingCode = "",
                    pairingQrUri = "",
                    lastPairedPeerName = null
                )
            }
            return
        }
        openPairingMode()
    }

    fun openPairingMode(): Result<String> {
        val code = PairingAuthCrypto.generateSixDigitCode()
        pairingCodeCreatedAtMs = System.currentTimeMillis()
        pairingFailedAttempts = 0
        val serverResult = if (_state.value.mode == WifiShareMode.IDLE || httpd == null) {
            startReceivingHost()
        } else {
            Result.success(_state.value.localUrl)
        }
        return serverResult.map { url ->
            val qrUri = buildPairingUriFromUrl(url, _state.value.deviceName, code)
            _state.update {
                it.copy(
                    allowPairing = true,
                    pairingCode = code,
                    pairingQrUri = qrUri,
                    lastPairedPeerName = null,
                    statusMessage = "Pairing ready — Code $code"
                )
            }
            qrUri
        }
    }

    fun regeneratePairingCode() {
        if (!_state.value.allowPairing) {
            openPairingMode()
            return
        }
        val code = PairingAuthCrypto.generateSixDigitCode()
        pairingCodeCreatedAtMs = System.currentTimeMillis()
        pairingFailedAttempts = 0
        _state.update { cur ->
            val qr = if (cur.localUrl.isNotBlank()) buildPairingUriFromUrl(cur.localUrl, cur.deviceName, code) else ""
            cur.copy(pairingCode = code, pairingQrUri = qr, lastPairedPeerName = null)
        }
    }

    fun renamePairedDevice(deviceId: String, newName: String) {
        credentialStore.renamePairedDevice(deviceId, newName)
    }

    fun removePairedDevice(deviceId: String) {
        credentialStore.removePairedDevice(deviceId)
        _state.update { cur ->
            cur.copy(onlinePairedDeviceIds = cur.onlinePairedDeviceIds - deviceId)
        }
    }

    fun setPairedDeviceTrustForApkInstalls(deviceId: String, trusted: Boolean) {
        val existing = credentialStore.getPairedDevice(deviceId) ?: return
        credentialStore.savePairedDevice(existing.copy(trustForApkInstalls = trusted))
    }

    fun isPairedDeviceOnline(deviceId: String): Boolean =
        deviceId in _state.value.onlinePairedDeviceIds ||
            _state.value.nearbyDevices.any { it.id == deviceId && it.mode == "RECEIVE" }

    fun firstOnlinePairedTv(): PairedDevice? {
        val paired = credentialStore.pairedDevices.value.filter { it.isTv }
        val onlineIds = _state.value.onlinePairedDeviceIds
        return paired.firstOrNull { it.id in onlineIds }
            ?: paired.firstOrNull { dev -> _state.value.nearbyDevices.any { it.id == dev.id && it.mode == "RECEIVE" } }
    }

    fun refreshPairedOnlineStatus() {
        val paired = credentialStore.pairedDevices.value
        if (paired.isEmpty()) return
        paired.forEach { dev ->
            val nearby = _state.value.nearbyDevices.firstOrNull { it.id == dev.id }
            val host = nearby?.ipAddress ?: dev.lastIp
            val port = nearby?.port ?: dev.lastPort
            if (host.isNotBlank()) {
                probePairedDeviceAsync(dev, host, port, force = true)
            }
        }
    }

    fun ensureTvBackgroundHostIfPaired() {
        if (!isTvDevice) return
        if (credentialStore.pairedDevices.value.isNotEmpty() && _state.value.mode == WifiShareMode.IDLE) {
            scope.launch {
                startReceivingHost()
            }
        }
    }

    fun enqueueFileItems(items: List<FileItem>, replaceExisting: Boolean = false) {
        val mapped = items.mapNotNull { item ->
            val f = File(item.path)
            if (!f.exists()) return@mapNotNull null
            ShareQueueItem(
                name = item.name,
                path = f.absolutePath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) computeDirectorySize(f) else f.length(),
                isAppPackage = !f.isDirectory && isApkPackageName(item.name)
            )
        }
        mergeQueue(mapped, replaceExisting)
    }

    fun enqueueAppTransferFiles(items: List<ShareQueueItem>, replaceExisting: Boolean = false) {
        val valid = items.filter { File(it.path).exists() }
        mergeQueue(valid, replaceExisting)
    }

    fun enqueuePaths(paths: List<String>) {
        val mapped = paths.mapNotNull { p ->
            val f = File(p)
            if (!f.exists()) return@mapNotNull null
            ShareQueueItem(
                name = f.name,
                path = f.absolutePath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) computeDirectorySize(f) else f.length(),
                isAppPackage = !f.isDirectory && isApkPackageName(f.name)
            )
        }
        mergeQueue(mapped, replaceExisting = false)
    }

    private fun mergeQueue(mapped: List<ShareQueueItem>, replaceExisting: Boolean) {
        _state.update { cur ->
            val merged = if (replaceExisting) mapped else {
                val existingPaths = cur.queue.map(ShareQueueItem::path).toSet()
                cur.queue + mapped.filterNot { it.path in existingPaths }
            }
            val progressMap = merged.associate { item ->
                val existingProg = cur.itemProgress[item.id]
                item.id to (existingProg ?: ShareQueueItemProgress(
                    itemId = item.id,
                    name = item.name,
                    totalBytes = item.sizeBytes,
                    state = QueueTransferState.QUEUED
                ))
            }
            cur.copy(queue = merged, itemProgress = progressMap)
        }
    }

    fun removeQueueItem(id: String) {
        _state.update { cur ->
            cur.copy(
                queue = cur.queue.filterNot { it.id == id },
                itemProgress = cur.itemProgress - id
            )
        }
    }

    fun clearQueue() {
        _state.update { it.copy(queue = emptyList(), itemProgress = emptyMap()) }
    }

    fun startSending(): Result<String> {
        val current = _state.value
        if (current.queue.isEmpty()) {
            return Result.failure(IllegalStateException("Add at least one file or folder before starting Wi-Fi Share."))
        }
        stopServer()
        val pin = if (current.requirePin) current.pinCode.ifBlank { generatePin() } else ""
        return startHttpServer(WifiShareMode.SENDING, pin)
    }

    fun startReceivingHost(): Result<String> {
        stopServer()
        val dir = WifiShareState.defaultReceiveDir().apply { mkdirs() }
        val current = _state.value
        val pin = if (current.requirePin) current.pinCode.ifBlank { generatePin() } else ""
        _state.update { it.copy(receiveDirPath = dir.absolutePath) }
        return startHttpServer(WifiShareMode.RECEIVING_HOST, pin)
    }

    fun stopServer() {
        beaconJob?.cancel()
        beaconJob = null
        activeStatusStreams.values.flatten().forEach { runCatching { it.close() } }
        activeStatusStreams.clear()
        runCatching {
            runBlocking(Dispatchers.IO) {
                httpd?.stop()
            }
        }
        httpd = null
        _state.update {
            it.copy(
                mode = WifiShareMode.IDLE,
                localUrl = "",
                allowPairing = false,
                pairingCode = "",
                pairingQrUri = "",
                statusMessage = null
            )
        }
    }

    fun startRadar() {
        if (radarJob?.isActive == true) return
        _state.update { it.copy(isRadarScanning = true) }
        radarJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1500
                    bind(java.net.InetSocketAddress(WifiShareState.DISCOVERY_PORT))
                }
                val buf = ByteArray(4096)
                while (isActive) {
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val payload = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val json = JSONObject(payload)
                        if (json.optString("app") == "FinderXShare") {
                            val peerId = json.optString("id")
                            if (peerId.isNotBlank() && peerId != deviceId) {
                                val resolvedIp = packet.address?.hostAddress ?: json.optString("ip")
                                val peerPort = json.optInt("port", WifiShareState.DEFAULT_PORT)
                                val peer = NearbyShareDevice(
                                    id = peerId,
                                    deviceName = json.optString("deviceName", "FinderX Device"),
                                    ipAddress = resolvedIp,
                                    port = peerPort,
                                    mode = json.optString("mode", "SEND"),
                                    fileCount = json.optInt("fileCount", 0),
                                    totalBytes = json.optLong("totalBytes", 0L),
                                    pinRequired = json.optBoolean("pinRequired", false),
                                    isTv = json.optBoolean("isTv", false),
                                    allowPairing = json.optBoolean("allowPairing", false),
                                    lastSeenMs = System.currentTimeMillis()
                                )
                                handleDiscoveredPeer(peer)
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        pruneStalePeers()
                    } catch (_: Exception) {
                        pruneStalePeers()
                    }
                }
            } catch (_: Exception) {
                // Socket may be unavailable when Wi-Fi is off
            } finally {
                runCatching { socket?.close() }
                _state.update { it.copy(isRadarScanning = false) }
            }
        }
    }

    private fun handleDiscoveredPeer(peer: NearbyShareDevice) {
        val now = System.currentTimeMillis()
        val paired = credentialStore.getPairedDevice(peer.id)
        if (paired != null) {
            credentialStore.updatePairedDeviceEndpoint(peer.id, peer.ipAddress, peer.port, now)
            if (peer.mode == "RECEIVE") {
                probePairedDeviceAsync(paired, peer.ipAddress, peer.port, force = false)
            }
        }
        _state.update { cur ->
            val filtered = cur.nearbyDevices.filter { it.id != peer.id && now - it.lastSeenMs < 7000L }
            val nextOnline = if (paired != null && peer.mode == "RECEIVE") {
                cur.onlinePairedDeviceIds + peer.id
            } else {
                cur.onlinePairedDeviceIds
            }
            cur.copy(
                nearbyDevices = listOf(peer) + filtered,
                onlinePairedDeviceIds = nextOnline
            )
        }
    }

    private fun probePairedDeviceAsync(
        paired: PairedDevice,
        host: String,
        port: Int,
        force: Boolean
    ) {
        val now = System.currentTimeMillis()
        val last = lastPingAttemptMs[paired.id] ?: 0L
        if (!force && now - last < 5000L) return
        if (activePingJobs[paired.id]?.isActive == true) return
        lastPingAttemptMs[paired.id] = now

        activePingJobs[paired.id] = scope.launch {
            val baseUrl = "http://$host:$port"
            val ok = runCatching {
                val req = Request.Builder()
                    .url("$baseUrl/api/pair/ping")
                    .applyPairedHmacAuth(paired, "GET", "/api/pair/ping")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp -> resp.isSuccessful }
            }.getOrDefault(false)

            if (ok) {
                credentialStore.updatePairedDeviceEndpoint(paired.id, host, port)
                _state.update { it.copy(onlinePairedDeviceIds = it.onlinePairedDeviceIds + paired.id) }
            } else if (force) {
                _state.update { it.copy(onlinePairedDeviceIds = it.onlinePairedDeviceIds - paired.id) }
            }
        }
    }

    fun stopRadar() {
        radarJob?.cancel()
        radarJob = null
        _state.update { it.copy(isRadarScanning = false) }
    }

    suspend fun pairWithQrUri(qrRaw: String): Result<PairedDevice> = withContext(Dispatchers.IO) {
        val parsed = PairingAuthCrypto.parsePairingQrUri(qrRaw)
            ?: return@withContext Result.failure(IllegalArgumentException("Unrecognized FinderX pairing QR code"))
        pairWithTv(parsed.host, parsed.port, parsed.pairingCode, parsed.deviceName)
    }

    suspend fun pairWithTv(
        rawHostOrUrl: String,
        portOverride: Int? = null,
        pairingCode: String,
        fallbackName: String = "FinderX TV"
    ): Result<PairedDevice> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanCode = pairingCode.filter { it.isDigit() }
            require(cleanCode.length == 6) { "Enter the 6-digit pairing code displayed on the TV" }
            val baseUrl = normalizeBaseUrl(rawHostOrUrl, portOverride)
            val parsedUri = java.net.URI(baseUrl)
            val targetHost = parsedUri.host ?: error("Invalid TV IP address")
            val targetPort = if (parsedUri.port > 0) parsedUri.port else WifiShareState.DEFAULT_PORT

            val localKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
            val reqJson = JSONObject().apply {
                put("senderId", deviceId)
                put("senderName", _state.value.deviceName)
                put("isTv", isTvDevice)
                put("code", cleanCode)
                put("clientPublicKey", PairingAuthCrypto.encodePublicKeyBase64(localKp))
            }

            val req = Request.Builder()
                .url("$baseUrl/api/pair/exchange")
                .post(reqJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val respJson = httpClient.newCall(req).execute().use { resp ->
                val bodyText = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(bodyText).optString("error") }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: bodyText.ifBlank { "Pairing failed (HTTP ${resp.code})" }
                    error(errMsg)
                }
                JSONObject(bodyText)
            }

            val tvId = respJson.getString("tvDeviceId")
            val tvName = respJson.optString("tvDeviceName", fallbackName).ifBlank { fallbackName }
            val tvIsTv = respJson.optBoolean("isTv", true)
            val serverPort = respJson.optInt("serverPort", targetPort)
            val serverPubKey = respJson.getString("serverPublicKey")
            val serverProof = respJson.getString("proof")

            val sharedSecret = PairingAuthCrypto.deriveSharedSecretBase64(
                localKeyPair = localKp,
                remotePublicKeyBase64 = serverPubKey,
                pairingCode = cleanCode,
                tvDeviceId = tvId,
                senderDeviceId = deviceId
            )

            val expectedProof = PairingAuthCrypto.computePairingProof(sharedSecret, tvId, deviceId, cleanCode)
            if (!PairingAuthCrypto.constantTimeEquals(expectedProof, serverProof)) {
                error("Pairing verification failed — please retry pairing")
            }

            val device = PairedDevice(
                id = tvId,
                displayName = tvName,
                lastIp = targetHost,
                lastPort = serverPort,
                isTv = tvIsTv,
                sharedSecretBase64 = sharedSecret,
                pairedAtMs = System.currentTimeMillis(),
                lastSeenMs = System.currentTimeMillis()
            )
            credentialStore.savePairedDevice(device)
            _state.update {
                it.copy(
                    onlinePairedDeviceIds = it.onlinePairedDeviceIds + device.id,
                    statusMessage = "Paired with ${device.displayName}"
                )
            }
            device
        }
    }

    suspend fun receiveFromPeer(rawUrl: String, pin: String = ""): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(rawUrl)
            val pinQuery = if (pin.isNotBlank()) "?pin=${URLEncoder.encode(pin.trim(), "UTF-8")}" else ""
            val manifestReq = Request.Builder()
                .url("$baseUrl/api/manifest$pinQuery")
                .apply { if (pin.isNotBlank()) header("X-Share-Pin", pin.trim()) }
                .get()
                .build()

            val manifestJson = httpClient.newCall(manifestReq).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) error("Invalid PIN for this sender")
                if (!resp.isSuccessful) error("Could not connect to sender (HTTP ${resp.code})")
                JSONObject(resp.body?.string().orEmpty())
            }

            val peerName = manifestJson.optString("deviceName", baseUrl)
            val filesArr = manifestJson.optJSONArray("files") ?: JSONArray()
            if (filesArr.length() == 0) error("Sender has no files queued")

            val destDir = WifiShareState.defaultReceiveDir().apply { mkdirs() }
            var totalBytes = 0L
            for (i in 0 until filesArr.length()) {
                totalBytes += filesArr.getJSONObject(i).optLong("size", 0L)
            }

            var transferredSoFar = 0L
            val startedAt = System.currentTimeMillis()
            var receivedCount = 0

            for (i in 0 until filesArr.length()) {
                val obj = filesArr.getJSONObject(i)
                val id = obj.getString("id")
                val origName = obj.getString("name")
                val isDir = obj.optBoolean("isDirectory", false)
                val saveName = if (isDir && !origName.endsWith(".zip", true)) "$origName.zip" else origName
                val targetFile = resolveUniqueFile(destDir, saveName)

                updateTransfer(
                    isActive = true,
                    direction = "Receiving",
                    currentFileName = saveName,
                    completedFiles = i,
                    totalFiles = filesArr.length(),
                    transferredBytes = transferredSoFar,
                    totalBytes = totalBytes,
                    startedAtMs = startedAt
                )

                val dlReq = Request.Builder()
                    .url("$baseUrl/api/download/$id$pinQuery")
                    .apply { if (pin.isNotBlank()) header("X-Share-Pin", pin.trim()) }
                    .get()
                    .build()

                httpClient.newCall(dlReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("Failed to download $saveName (HTTP ${resp.code})")
                    val bodyStream = resp.body?.byteStream() ?: error("Empty response stream for $saveName")
                    val buf = ByteArray(64 * 1024)
                    var lastReport = 0L
                    FileOutputStream(targetFile).use { out ->
                        bodyStream.use { inp ->
                            while (true) {
                                val read = inp.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                transferredSoFar += read
                                val now = System.currentTimeMillis()
                                if (now - lastReport >= 150L) {
                                    lastReport = now
                                    updateTransfer(
                                        isActive = true,
                                        direction = "Receiving",
                                        currentFileName = saveName,
                                        completedFiles = i,
                                        totalFiles = filesArr.length(),
                                        transferredBytes = transferredSoFar,
                                        totalBytes = totalBytes,
                                        startedAtMs = startedAt
                                    )
                                }
                            }
                        }
                    }
                }

                receivedCount++
                appendHistory(
                    ShareHistoryEntry(
                        direction = "Received",
                        fileName = targetFile.name,
                        filePath = targetFile.absolutePath,
                        sizeBytes = targetFile.length(),
                        peerName = peerName,
                        isApk = isApkPackageName(targetFile.name)
                    )
                )
            }

            _state.update {
                it.copy(
                    receiveDirPath = destDir.absolutePath,
                    transfer = ShareTransferStatus(
                        isActive = false,
                        direction = "Received",
                        currentFileName = "Completed $receivedCount item(s)",
                        completedFiles = receivedCount,
                        totalFiles = filesArr.length(),
                        transferredBytes = transferredSoFar,
                        totalBytes = totalBytes.coerceAtLeast(transferredSoFar),
                        speedBytesPerSec = 0L
                    ),
                    statusMessage = "Saved $receivedCount file(s) to Download/FinderX_Received"
                )
            }
            receivedCount
        }.onFailure { err ->
            _state.update {
                it.copy(
                    transfer = it.transfer.copy(isActive = false, errorMessage = err.message),
                    statusMessage = "Receive failed: ${err.message}"
                )
            }
        }
    }

    suspend fun sendQueueToPairedDevice(pairedDevice: PairedDevice): Result<Int> {
        val nearby = _state.value.nearbyDevices.firstOrNull { it.id == pairedDevice.id }
        val host = nearby?.ipAddress?.takeIf { it.isNotBlank() } ?: pairedDevice.lastIp
        val port = nearby?.port ?: pairedDevice.lastPort
        if (host.isBlank()) {
            return Result.failure(IllegalStateException("${pairedDevice.displayName} address is unknown — open FinderX on TV first"))
        }
        return sendQueueToPeer(
            rawUrl = "http://$host:$port",
            pin = "",
            pairedDevice = pairedDevice
        )
    }

    suspend fun sendQueueToPeer(
        rawUrl: String,
        pin: String = "",
        pairedDevice: PairedDevice? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        var installStreamJob: Job? = null
        val batchId = UUID.randomUUID().toString().replace("-", "").take(12)
        runCatching {
            val items = _state.value.queue
            if (items.isEmpty()) error("Queue is empty — add files or apps to send first.")
            val baseUrl = normalizeBaseUrl(rawUrl)
            val peerLabel = pairedDevice?.displayName ?: baseUrl.removePrefix("http://")
            val totalBytes = items.sumOf { it.sizeBytes }
            val startedAt = System.currentTimeMillis()
            var transferred = 0L
            var sentCount = 0

            val apkItemIds = items.filter { it.isAppPackage || (!it.isDirectory && isApkPackageName(it.name)) }
                .map { it.id }
                .toMutableSet()

            _state.update { cur ->
                cur.copy(
                    itemProgress = items.associate { item ->
                        item.id to ShareQueueItemProgress(
                            itemId = item.id,
                            name = item.name,
                            totalBytes = item.sizeBytes,
                            transferredBytes = 0L,
                            state = QueueTransferState.QUEUED,
                            installStatus = null
                        )
                    }
                )
            }

            if (apkItemIds.isNotEmpty()) {
                installStreamJob = startInstallFeedbackListener(
                    baseUrl = baseUrl,
                    batchId = batchId,
                    expectedTransferIds = apkItemIds,
                    pin = pin,
                    pairedDevice = pairedDevice
                )
            }

            items.forEachIndexed { idx, item ->
                val rawFile = File(item.path)
                val fileToUpload = if (rawFile.isDirectory) zipDirectoryToCache(rawFile) else rawFile
                val uploadName = if (rawFile.isDirectory) "${rawFile.name}.zip" else rawFile.name
                val itemIsApk = item.isAppPackage || (!rawFile.isDirectory && isApkPackageName(uploadName))
                val uploadTotal = fileToUpload.length().coerceAtLeast(item.sizeBytes)

                updateItemProgress(item.id) {
                    it.copy(
                        totalBytes = uploadTotal,
                        transferredBytes = 0L,
                        state = QueueTransferState.UPLOADING,
                        statusDetail = "Sending..."
                    )
                }

                updateTransfer(
                    isActive = true,
                    direction = "Sending",
                    currentFileName = uploadName,
                    completedFiles = idx,
                    totalFiles = items.size,
                    transferredBytes = transferred,
                    totalBytes = totalBytes,
                    startedAtMs = startedAt
                )

                var itemUploaded = 0L
                val body = object : RequestBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength(): Long = fileToUpload.length()
                    override fun writeTo(sink: BufferedSink) {
                        val buf = ByteArray(64 * 1024)
                        var lastReport = 0L
                        FileInputStream(fileToUpload).use { inp ->
                            while (true) {
                                val read = inp.read(buf)
                                if (read <= 0) break
                                sink.write(buf, 0, read)
                                transferred += read
                                itemUploaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastReport >= 120L) {
                                    lastReport = now
                                    updateItemProgress(item.id) {
                                        it.copy(transferredBytes = itemUploaded, state = QueueTransferState.UPLOADING)
                                    }
                                    updateTransfer(
                                        isActive = true,
                                        direction = "Sending",
                                        currentFileName = uploadName,
                                        completedFiles = idx,
                                        totalFiles = items.size,
                                        transferredBytes = transferred,
                                        totalBytes = totalBytes,
                                        startedAtMs = startedAt
                                    )
                                }
                            }
                        }
                    }
                }

                val encodedName = URLEncoder.encode(uploadName, "UTF-8")
                val encodedPeer = URLEncoder.encode(_state.value.deviceName, "UTF-8")
                val pinParam = if (pairedDevice == null && pin.isNotBlank()) "&pin=${URLEncoder.encode(pin.trim(), "UTF-8")}" else ""
                val isApkFlag = if (itemIsApk) "1" else "0"
                val url = "$baseUrl/api/upload?filename=$encodedName&peer=$encodedPeer&batchId=$batchId&transferId=${item.id}&isApk=$isApkFlag$pinParam"

                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(body)
                if (pairedDevice != null) {
                    reqBuilder.applyPairedHmacAuth(
                        pairedDevice = pairedDevice,
                        method = "POST",
                        path = "/api/upload",
                        extraContext = "${item.id}|$batchId"
                    )
                } else if (pin.isNotBlank()) {
                    reqBuilder.header("X-Share-Pin", pin.trim())
                }

                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        val err = if (pairedDevice != null) "Paired authentication rejected — try re-pairing with ${pairedDevice.displayName}" else "Invalid PIN for receiver"
                        updateItemProgress(item.id) { it.copy(state = QueueTransferState.FAILED, statusDetail = err) }
                        error(err)
                    }
                    if (!resp.isSuccessful) {
                        val err = "Peer rejected $uploadName (HTTP ${resp.code})"
                        updateItemProgress(item.id) { it.copy(state = QueueTransferState.FAILED, statusDetail = err) }
                        error(err)
                    }
                }

                sentCount++
                updateItemProgress(item.id) { curProg ->
                    curProg.copy(
                        transferredBytes = uploadTotal,
                        totalBytes = uploadTotal,
                        state = QueueTransferState.SENT,
                        installStatus = if (itemIsApk && curProg.installStatus == null) ApkInstallStatus.WAITING_CONFIRMATION else curProg.installStatus,
                        statusDetail = if (itemIsApk) (curProg.installStatus?.label ?: "Sent • Waiting on TV") else "Sent"
                    )
                }

                appendHistory(
                    ShareHistoryEntry(
                        direction = "Sent",
                        fileName = uploadName,
                        filePath = item.path,
                        sizeBytes = fileToUpload.length(),
                        peerName = peerLabel,
                        transferId = item.id,
                        isApk = itemIsApk,
                        installStatus = if (itemIsApk) ApkInstallStatus.WAITING_CONFIRMATION else null,
                        installReason = if (itemIsApk) "Waiting on TV" else ""
                    )
                )
            }

            if (pairedDevice != null) {
                val parsedUri = runCatching { java.net.URI(baseUrl) }.getOrNull()
                if (parsedUri?.host != null) {
                    credentialStore.updatePairedDeviceEndpoint(
                        pairedDevice.id,
                        parsedUri.host,
                        if (parsedUri.port > 0) parsedUri.port else pairedDevice.lastPort
                    )
                }
                _state.update { it.copy(onlinePairedDeviceIds = it.onlinePairedDeviceIds + pairedDevice.id) }
            }

            _state.update {
                it.copy(
                    transfer = ShareTransferStatus(
                        isActive = false,
                        direction = "Sent",
                        currentFileName = "Sent $sentCount item(s)",
                        completedFiles = sentCount,
                        totalFiles = items.size,
                        transferredBytes = transferred,
                        totalBytes = totalBytes.coerceAtLeast(transferred),
                        speedBytesPerSec = 0L
                    ),
                    statusMessage = "Sent $sentCount item(s) to $peerLabel"
                )
            }
            sentCount
        }.onFailure { err ->
            installStreamJob?.cancel()
            _state.update {
                it.copy(
                    transfer = it.transfer.copy(isActive = false, errorMessage = err.message),
                    statusMessage = "Send failed: ${err.message}"
                )
            }
        }
    }

    private fun startInstallFeedbackListener(
        baseUrl: String,
        batchId: String,
        expectedTransferIds: Set<String>,
        pin: String,
        pairedDevice: PairedDevice?
    ): Job = scope.launch {
        val remaining = expectedTransferIds.toMutableSet()
        val pinQuery = if (pairedDevice == null && pin.isNotBlank()) "&pin=${URLEncoder.encode(pin.trim(), "UTF-8")}" else ""
        val url = "$baseUrl/api/install-stream?batchId=$batchId$pinQuery"
        val reqBuilder = Request.Builder().url(url).get()
        if (pairedDevice != null) {
            reqBuilder.applyPairedHmacAuth(
                pairedDevice = pairedDevice,
                method = "GET",
                path = "/api/install-stream",
                extraContext = batchId
            )
        } else if (pin.isNotBlank()) {
            reqBuilder.header("X-Share-Pin", pin.trim())
        }

        val call = httpClient.newCall(reqBuilder.build())
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body ?: return@use
                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    while (isActive && remaining.isNotEmpty()) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        val json = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        if (json.optString("type") == "ping") continue
                        val transferId = json.optString("transferId")
                        val statusStr = json.optString("status")
                        val reason = json.optString("reason", "")
                        val status = runCatching { ApkInstallStatus.valueOf(statusStr) }.getOrNull() ?: continue
                        applyRemoteInstallFeedback(transferId, status, reason)
                        if (status == ApkInstallStatus.INSTALLED ||
                            status == ApkInstallStatus.FAILED ||
                            status == ApkInstallStatus.USER_CANCELLED
                        ) {
                            remaining.remove(transferId)
                        }
                    }
                }
            }
        } catch (_: CancellationException) {
            call.cancel()
        } catch (_: Exception) {
            // Connection closed when TV stops or times out
        } finally {
            call.cancel()
        }
    }

    private fun applyRemoteInstallFeedback(
        transferId: String,
        status: ApkInstallStatus,
        reason: String
    ) {
        if (transferId.isBlank()) return
        val detail = when (status) {
            ApkInstallStatus.WAITING_CONFIRMATION -> "Waiting on TV"
            ApkInstallStatus.INSTALLING -> "Installing on TV..."
            ApkInstallStatus.INSTALLED -> "Installed on TV"
            ApkInstallStatus.USER_CANCELLED -> "User cancelled"
            ApkInstallStatus.FAILED -> reason.ifBlank { "Install failed" }
        }
        _state.update { cur ->
            val updatedProgress = cur.itemProgress[transferId]?.let { existing ->
                cur.itemProgress + (transferId to existing.copy(
                    installStatus = status,
                    statusDetail = detail
                ))
            } ?: cur.itemProgress

            val updatedHistory = cur.history.map { entry ->
                if (entry.transferId == transferId) {
                    entry.copy(installStatus = status, installReason = detail)
                } else entry
            }
            cur.copy(itemProgress = updatedProgress, history = updatedHistory)
        }
    }

    fun reportApkInstallStatus(
        transferId: String,
        status: ApkInstallStatus,
        reason: String = ""
    ) {
        if (transferId.isBlank()) return
        val existing = serverTransferStatuses[transferId]
        val batchId = existing?.batchId ?: "default"
        val fileName = existing?.fileName ?: ""
        val updated = ServerTransferStatusRecord(
            transferId = transferId,
            batchId = batchId,
            fileName = fileName,
            status = status,
            reason = reason
        )
        serverTransferStatuses[transferId] = updated

        val payload = JSONObject().apply {
            put("transferId", transferId)
            put("batchId", batchId)
            put("fileName", fileName)
            put("status", status.name)
            put("reason", reason)
        }.toString() + "\n"
        val bytes = payload.toByteArray(Charsets.UTF_8)

        val streams = activeStatusStreams[batchId].orEmpty()
        streams.forEach { it.offerBytes(bytes) }

        val batchIds = serverBatchTransferIds[batchId].orEmpty()
        val allTerminal = batchIds.isNotEmpty() && batchIds.all { tid ->
            val st = serverTransferStatuses[tid]?.status
            st == ApkInstallStatus.INSTALLED || st == ApkInstallStatus.FAILED || st == ApkInstallStatus.USER_CANCELLED
        }
        if (allTerminal) {
            streams.forEach { it.finishAfterDrain() }
        }
    }

    private fun startHttpServer(mode: WifiShareMode, pin: String): Result<String> = runCatching {
        runBlocking(Dispatchers.IO) {
            var chosenPort = WifiShareState.DEFAULT_PORT
            var startedServer: ShareHttpServer? = null
            for (candidate in listOf(WifiShareState.DEFAULT_PORT, 48922, 48925, 0)) {
                try {
                    val srv = ShareHttpServer(candidate)
                    srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                    chosenPort = srv.listeningPort
                    startedServer = srv
                    break
                } catch (_: Exception) {
                    // try next port
                }
            }
            val srv = startedServer ?: error("Unable to bind local Wi-Fi Share port")
            httpd = srv
            val ip = FtpServerEngine.resolveLocalIpAddress()
            val url = "http://$ip:$chosenPort"
            _state.update { cur ->
                val updatedQr = if (cur.allowPairing && cur.pairingCode.isNotBlank()) {
                    buildPairingUriFromUrl(url, cur.deviceName, cur.pairingCode)
                } else cur.pairingQrUri
                cur.copy(
                    mode = mode,
                    port = chosenPort,
                    localUrl = url,
                    pinCode = pin,
                    pairingQrUri = updatedQr,
                    statusMessage = if (mode == WifiShareMode.SENDING) "Ready to send on $url" else "Ready to receive on $url"
                )
            }
            startBeaconBroadcast(mode, chosenPort, ip)
            url
        }
    }

    private fun startBeaconBroadcast(mode: WifiShareMode, port: Int, ip: String) {
        beaconJob?.cancel()
        beaconJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (isActive) {
                    val cur = _state.value
                    val payload = JSONObject().apply {
                        put("app", "FinderXShare")
                        put("id", deviceId)
                        put("deviceName", cur.deviceName)
                        put("ip", ip)
                        put("port", port)
                        put("mode", if (mode == WifiShareMode.SENDING) "SEND" else "RECEIVE")
                        put("fileCount", cur.queue.size)
                        put("totalBytes", cur.queue.sumOf { it.sizeBytes })
                        put("pinRequired", cur.requirePin && cur.pinCode.isNotBlank())
                        put("isTv", isTvDevice)
                        put("allowPairing", cur.allowPairing)
                    }.toString().toByteArray(Charsets.UTF_8)

                    val targets = resolveBroadcastAddresses()
                    for (addr in targets) {
                        runCatching {
                            socket.send(DatagramPacket(payload, payload.size, addr, WifiShareState.DISCOVERY_PORT))
                        }
                    }
                    delay(1200L)
                }
            } catch (_: Exception) {
                // ignore beacon errors when network switches
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private fun pruneStalePeers() {
        val now = System.currentTimeMillis()
        _state.update { cur ->
            val fresh = cur.nearbyDevices.filter { now - it.lastSeenMs < 7000L }
            val stillOnlineIds = fresh.filter { it.mode == "RECEIVE" }.map { it.id }.toSet()
            val updatedOnline = cur.onlinePairedDeviceIds.intersect(stillOnlineIds)
            if (fresh.size == cur.nearbyDevices.size && updatedOnline == cur.onlinePairedDeviceIds) {
                cur
            } else {
                cur.copy(nearbyDevices = fresh, onlinePairedDeviceIds = updatedOnline)
            }
        }
    }

    private fun updateItemProgress(itemId: String, transform: (ShareQueueItemProgress) -> ShareQueueItemProgress) {
        _state.update { cur ->
            val existing = cur.itemProgress[itemId] ?: return@update cur
            cur.copy(itemProgress = cur.itemProgress + (itemId to transform(existing)))
        }
    }

    private fun updateTransfer(
        isActive: Boolean,
        direction: String,
        currentFileName: String,
        completedFiles: Int,
        totalFiles: Int,
        transferredBytes: Long,
        totalBytes: Long,
        startedAtMs: Long
    ) {
        val elapsedSec = ((System.currentTimeMillis() - startedAtMs).coerceAtLeast(200L)) / 1000.0
        val speed = (transferredBytes / elapsedSec).toLong().coerceAtLeast(0L)
        _state.update {
            it.copy(
                transfer = ShareTransferStatus(
                    isActive = isActive,
                    direction = direction,
                    currentFileName = currentFileName,
                    completedFiles = completedFiles,
                    totalFiles = totalFiles,
                    transferredBytes = transferredBytes,
                    totalBytes = totalBytes,
                    speedBytesPerSec = speed
                )
            )
        }
    }

    private fun appendHistory(entry: ShareHistoryEntry) {
        _state.update { cur -> cur.copy(history = (listOf(entry) + cur.history).take(100)) }
    }

    private inner class BatchStatusStream(private val batchId: String) {
        private val queue = LinkedBlockingQueue<ByteArray>()
        private val closed = AtomicBoolean(false)

        fun offerBytes(bytes: ByteArray) {
            if (!closed.get()) queue.offer(bytes)
        }

        fun finishAfterDrain() {
            if (closed.compareAndSet(false, true)) {
                queue.offer(ByteArray(0))
            }
        }

        fun close() {
            if (closed.compareAndSet(false, true)) {
                queue.offer(ByteArray(0))
            }
            activeStatusStreams[batchId]?.remove(this)
        }

        fun asInputStream(): InputStream = object : InputStream() {
            private var currentChunk: ByteArray? = null
            private var offset = 0
            private val startedMs = System.currentTimeMillis()

            override fun read(): Int {
                val single = ByteArray(1)
                val r = read(single, 0, 1)
                return if (r == -1) -1 else (single[0].toInt() and 0xFF)
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (currentChunk == null || offset >= currentChunk!!.size) {
                    if (closed.get() && queue.isEmpty()) return -1
                    val polled = queue.poll(15, TimeUnit.SECONDS)
                    if (polled == null) {
                        if (closed.get()) return -1
                        if (System.currentTimeMillis() - startedMs > 10L * 60L * 1000L) {
                            close()
                            return -1
                        }
                        currentChunk = "{\"type\":\"ping\"}\n".toByteArray(Charsets.UTF_8)
                        offset = 0
                    } else if (polled.isEmpty()) {
                        closed.set(true)
                        return -1
                    } else {
                        currentChunk = polled
                        offset = 0
                    }
                }
                val avail = currentChunk!!.size - offset
                val count = minOf(len, avail)
                System.arraycopy(currentChunk!!, offset, b, off, count)
                offset += count
                return count
            }

            override fun close() {
                this@BatchStatusStream.close()
            }
        }
    }

    private inner class ShareHttpServer(port: Int) : NanoHTTPD(port) {
        override fun serve(session: IHTTPSession): Response {
            val uri = session.uri ?: "/"
            val method = session.method
            val cur = _state.value

            if (uri == "/api/pair/exchange" && method == Method.POST) {
                return handlePairExchange(session, cur)
            }

            var authenticatedPairedPeer: PairedDevice? = null
            if (uri.startsWith("/api/")) {
                val claimedSenderId = session.headers["x-finderx-device-id"]?.trim().orEmpty()
                if (claimedSenderId.isNotBlank()) {
                    val pairedDev = credentialStore.getPairedDevice(claimedSenderId)
                        ?: return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Device is not paired")
                    val tsHeader = session.headers["x-finderx-timestamp"]
                    val nonceHeader = session.headers["x-finderx-nonce"]
                    val sigHeader = session.headers["x-finderx-signature"]
                    val extraContext = when (uri) {
                        "/api/upload" -> {
                            val tid = session.parameters["transferId"]?.firstOrNull().orEmpty()
                            val bid = session.parameters["batchId"]?.firstOrNull().orEmpty()
                            "$tid|$bid"
                        }
                        "/api/install-stream", "/api/install-status" -> {
                            session.parameters["batchId"]?.firstOrNull().orEmpty()
                        }
                        else -> ""
                    }
                    val validSig = replayProtector.validateAndVerify(
                        deviceId = pairedDev.id,
                        sharedSecretBase64 = pairedDev.sharedSecretBase64,
                        method = method.name,
                        path = uri,
                        timestampHeader = tsHeader,
                        nonceHeader = nonceHeader,
                        signatureHeader = sigHeader,
                        extraContext = extraContext
                    )
                    if (!validSig) {
                        return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Invalid or replayed device HMAC signature")
                    }
                    authenticatedPairedPeer = pairedDev
                    session.remoteIpAddress?.takeIf { it.isNotBlank() }?.let { remoteIp ->
                        credentialStore.updatePairedDeviceEndpoint(pairedDev.id, remoteIp, pairedDev.lastPort)
                    }
                } else if (cur.requirePin && cur.pinCode.isNotBlank()) {
                    val supplied = session.headers["x-share-pin"] ?: session.parameters["pin"]?.firstOrNull() ?: ""
                    if (supplied != cur.pinCode) {
                        return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "PIN required")
                    }
                }
            }

            return try {
                when {
                    uri == "/" || uri == "/index.html" -> serveShareWebPage(cur)
                    uri == "/api/pair/ping" && method == Method.GET -> {
                        if (authenticatedPairedPeer == null) {
                            newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Pairing auth required")
                        } else {
                            val payload = JSONObject().apply {
                                put("ok", true)
                                put("deviceId", deviceId)
                                put("deviceName", cur.deviceName)
                                put("isTv", isTvDevice)
                            }.toString()
                            newFixedLengthResponse(Response.Status.OK, "application/json", payload)
                        }
                    }
                    uri == "/api/manifest" && method == Method.GET -> serveManifest(cur)
                    uri.startsWith("/api/download/") && method == Method.GET -> {
                        val id = uri.removePrefix("/api/download/").trim()
                        serveSingleItem(cur, id, authenticatedPairedPeer?.displayName ?: session.remoteIpAddress ?: "Peer")
                    }
                    uri == "/api/download-all" && method == Method.GET -> {
                        serveAllAsZip(cur, authenticatedPairedPeer?.displayName ?: session.remoteIpAddress ?: "Peer")
                    }
                    uri == "/api/upload" && method == Method.POST -> handleUpload(session, authenticatedPairedPeer)
                    uri == "/api/install-stream" && method == Method.GET -> handleInstallStream(session)
                    uri == "/api/install-status" && method == Method.GET -> handleInstallStatusSnapshot(session)
                    else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                }
            } catch (e: Exception) {
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.message ?: "Share error")
            }
        }

        private fun handlePairExchange(session: IHTTPSession, cur: WifiShareState): Response {
            if (!cur.allowPairing) {
                return jsonError(Response.Status.FORBIDDEN, "Pairing is turned off on this TV. Open Pair Phone on the TV first.")
            }
            val now = System.currentTimeMillis()
            if (cur.pairingCode.length != 6 || now - pairingCodeCreatedAtMs > 10L * 60L * 1000L) {
                val fresh = PairingAuthCrypto.generateSixDigitCode()
                pairingCodeCreatedAtMs = now
                pairingFailedAttempts = 0
                val freshQr = if (cur.localUrl.isNotBlank()) buildPairingUriFromUrl(cur.localUrl, cur.deviceName, fresh) else ""
                _state.update { it.copy(pairingCode = fresh, pairingQrUri = freshQr) }
                return jsonError(Response.Status.UNAUTHORIZED, "Pairing code expired — use the new code shown on TV")
            }

            val bodyMap = HashMap<String, String>()
            session.parseBody(bodyMap)
            val rawJson = bodyMap["postData"]?.takeIf { it.isNotBlank() } ?: run {
                val contentLength = session.headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
                if (contentLength > 0) {
                    val buf = ByteArray(contentLength)
                    val read = session.inputStream.read(buf)
                    if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
                } else ""
            }
            val reqJson = runCatching { JSONObject(rawJson) }.getOrNull()
                ?: return jsonError(Response.Status.BAD_REQUEST, "Malformed pairing payload")

            val suppliedCode = reqJson.optString("code", "").filter { it.isDigit() }
            if (!PairingAuthCrypto.constantTimeEquals(suppliedCode, cur.pairingCode)) {
                pairingFailedAttempts++
                if (pairingFailedAttempts >= 5) {
                    val rotated = PairingAuthCrypto.generateSixDigitCode()
                    pairingCodeCreatedAtMs = now
                    pairingFailedAttempts = 0
                    val rotatedQr = if (cur.localUrl.isNotBlank()) buildPairingUriFromUrl(cur.localUrl, cur.deviceName, rotated) else ""
                    _state.update { it.copy(pairingCode = rotated, pairingQrUri = rotatedQr) }
                    return jsonError(Response.Status.TOO_MANY_REQUESTS, "Too many invalid attempts — generated a new pairing code on TV")
                }
                return jsonError(Response.Status.UNAUTHORIZED, "Incorrect 6-digit pairing code")
            }

            val senderId = reqJson.optString("senderId", "").trim()
            val senderName = reqJson.optString("senderName", "FinderX Phone").trim().ifBlank { "FinderX Phone" }
            val senderIsTv = reqJson.optBoolean("isTv", false)
            val clientPubKey = reqJson.optString("clientPublicKey", "").trim()
            if (senderId.isBlank() || clientPubKey.isBlank()) {
                return jsonError(Response.Status.BAD_REQUEST, "Missing sender key or identifier")
            }

            val tvKp = PairingAuthCrypto.generateEphemeralEcKeyPair()
            val sharedSecret = runCatching {
                PairingAuthCrypto.deriveSharedSecretBase64(
                    localKeyPair = tvKp,
                    remotePublicKeyBase64 = clientPubKey,
                    pairingCode = cur.pairingCode,
                    tvDeviceId = deviceId,
                    senderDeviceId = senderId
                )
            }.getOrElse {
                return jsonError(Response.Status.BAD_REQUEST, "Invalid client public key")
            }

            val proof = PairingAuthCrypto.computePairingProof(sharedSecret, deviceId, senderId, cur.pairingCode)
            val pairedPeer = PairedDevice(
                id = senderId,
                displayName = senderName,
                lastIp = session.remoteIpAddress ?: "",
                lastPort = WifiShareState.DEFAULT_PORT,
                isTv = senderIsTv,
                sharedSecretBase64 = sharedSecret,
                pairedAtMs = now,
                lastSeenMs = now
            )
            credentialStore.savePairedDevice(pairedPeer)

            // Rotate single-use pairing code immediately after successful exchange
            val nextCode = PairingAuthCrypto.generateSixDigitCode()
            pairingCodeCreatedAtMs = now
            pairingFailedAttempts = 0
            val nextQr = if (cur.localUrl.isNotBlank()) buildPairingUriFromUrl(cur.localUrl, cur.deviceName, nextCode) else ""
            _state.update {
                it.copy(
                    pairingCode = nextCode,
                    pairingQrUri = nextQr,
                    lastPairedPeerName = senderName,
                    statusMessage = "Paired with $senderName"
                )
            }

            val respJson = JSONObject().apply {
                put("tvDeviceId", deviceId)
                put("tvDeviceName", cur.deviceName)
                put("isTv", isTvDevice)
                put("serverPort", cur.port)
                put("serverPublicKey", PairingAuthCrypto.encodePublicKeyBase64(tvKp))
                put("proof", proof)
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", respJson.toString())
        }

        private fun jsonError(status: Response.Status, message: String): Response =
            newFixedLengthResponse(status, "application/json", JSONObject().apply { put("error", message) }.toString())

        private fun serveManifest(cur: WifiShareState): Response {
            val arr = JSONArray()
            cur.queue.forEach { item ->
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("isDirectory", item.isDirectory)
                    put("size", item.sizeBytes)
                })
            }
            val payload = JSONObject().apply {
                put("app", "FinderXShare")
                put("deviceName", cur.deviceName)
                put("mode", cur.mode.name)
                put("files", arr)
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", payload.toString())
        }

        private fun serveSingleItem(cur: WifiShareState, id: String, peerName: String): Response {
            val item = cur.queue.find { it.id == id }
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Item not found")
            val raw = File(item.path)
            if (!raw.exists()) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File missing")
            val fileToServe = if (raw.isDirectory) zipDirectoryToCache(raw) else raw
            val downloadName = if (raw.isDirectory) "${raw.name}.zip" else raw.name
            val mime = guessMime(downloadName)
            appendHistory(
                ShareHistoryEntry(
                    direction = "Sent",
                    fileName = downloadName,
                    filePath = raw.absolutePath,
                    sizeBytes = fileToServe.length(),
                    peerName = peerName
                )
            )
            val safeHeaderName = downloadName.replace("\"", "_")
            return newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(fileToServe), fileToServe.length()).apply {
                addHeader("Content-Disposition", "attachment; filename=\"$safeHeaderName\"")
            }
        }

        private fun serveAllAsZip(cur: WifiShareState, peerName: String): Response {
            if (cur.queue.isEmpty()) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Queue empty")
            val zipFile = File(context.cacheDir, "finderx_share_bundle_${System.currentTimeMillis()}.zip")
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                cur.queue.forEach { item ->
                    val f = File(item.path)
                    if (f.exists()) addFileToZip(zos, f, f.name)
                }
            }
            appendHistory(
                ShareHistoryEntry(
                    direction = "Sent",
                    fileName = "FinderX-Share.zip (${cur.queue.size} items)",
                    filePath = zipFile.absolutePath,
                    sizeBytes = zipFile.length(),
                    peerName = peerName
                )
            )
            return newFixedLengthResponse(Response.Status.OK, "application/zip", FileInputStream(zipFile), zipFile.length()).apply {
                addHeader("Content-Disposition", "attachment; filename=\"FinderX-Share.zip\"")
            }
        }

        private fun handleInstallStream(session: IHTTPSession): Response {
            val batchId = session.parameters["batchId"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "default"
            val stream = BatchStatusStream(batchId)
            val list = activeStatusStreams.getOrPut(batchId) { java.util.Collections.synchronizedList(mutableListOf()) }
            list.add(stream)

            // Replay any already-recorded status updates for this batch (avoids race if upload completed before stream poll)
            serverBatchTransferIds[batchId]?.forEach { tid ->
                serverTransferStatuses[tid]?.let { rec ->
                    val line = JSONObject().apply {
                        put("transferId", rec.transferId)
                        put("batchId", rec.batchId)
                        put("fileName", rec.fileName)
                        put("status", rec.status.name)
                        put("reason", rec.reason)
                    }.toString() + "\n"
                    stream.offerBytes(line.toByteArray(Charsets.UTF_8))
                }
            }

            return newChunkedResponse(Response.Status.OK, "application/x-ndjson", stream.asInputStream())
        }

        private fun handleInstallStatusSnapshot(session: IHTTPSession): Response {
            val batchId = session.parameters["batchId"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "default"
            val arr = JSONArray()
            serverBatchTransferIds[batchId]?.forEach { tid ->
                serverTransferStatuses[tid]?.let { rec ->
                    arr.put(JSONObject().apply {
                        put("transferId", rec.transferId)
                        put("batchId", rec.batchId)
                        put("fileName", rec.fileName)
                        put("status", rec.status.name)
                        put("reason", rec.reason)
                    })
                }
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", arr.toString())
        }

        private fun handleUpload(session: IHTTPSession, authenticatedPairedPeer: PairedDevice?): Response {
            val destDir = WifiShareState.defaultReceiveDir().apply { mkdirs() }
            val peerName = authenticatedPairedPeer?.displayName
                ?: session.parameters["peer"]?.firstOrNull()?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?: session.remoteIpAddress
                ?: "Browser"
            val transferId = session.parameters["transferId"]?.firstOrNull()?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString().take(8)
            val batchId = session.parameters["batchId"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "default"
            val isApkHint = session.parameters["isApk"]?.firstOrNull() == "1"
            val contentType = session.headers["content-type"] ?: ""

            if (contentType.contains("multipart/form-data", ignoreCase = true)) {
                val filesMap = HashMap<String, String>()
                session.parseBody(filesMap)
                var count = 0
                filesMap.forEach { (field, tempPath) ->
                    val tmp = File(tempPath)
                    if (tmp.exists()) {
                        val rawName = session.parameters[field]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "received_${System.currentTimeMillis()}"
                        val safeName = sanitizeReceivedFileName(rawName)
                        val target = resolveUniqueFile(destDir, safeName)
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                        count++
                        val isApk = isApkPackageName(target.name)
                        appendHistory(
                            ShareHistoryEntry(
                                direction = "Received",
                                fileName = target.name,
                                filePath = target.absolutePath,
                                sizeBytes = target.length(),
                                peerName = peerName,
                                transferId = transferId,
                                isApk = isApk
                            )
                        )
                        if (isApk) {
                            notifyReceivedApk(transferId, batchId, target, peerName, authenticatedPairedPeer?.id)
                        }
                    }
                }
                return newFixedLengthResponse(Response.Status.OK, "application/json", "{\"saved\":$count}")
            }

            val rawName = session.parameters["filename"]?.firstOrNull()?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?: "received_${System.currentTimeMillis()}.bin"
            val safeName = sanitizeReceivedFileName(rawName)
            val target = resolveUniqueFile(destDir, safeName)
            val contentLength = session.headers["content-length"]?.toLongOrNull() ?: 0L
            val startedAt = System.currentTimeMillis()
            var remaining = contentLength
            var written = 0L
            val buf = ByteArray(64 * 1024)
            FileOutputStream(target).use { out ->
                val inp = session.inputStream
                while (remaining > 0L) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val r = inp.read(buf, 0, toRead)
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    remaining -= r
                    written += r
                }
            }
            val isApk = isApkHint || isApkPackageName(target.name)
            updateTransfer(false, "Received", target.name, 1, 1, written, written, startedAt)
            appendHistory(
                ShareHistoryEntry(
                    direction = "Received",
                    fileName = target.name,
                    filePath = target.absolutePath,
                    sizeBytes = target.length(),
                    peerName = peerName,
                    transferId = transferId,
                    isApk = isApk,
                    installStatus = if (isApk) ApkInstallStatus.WAITING_CONFIRMATION else null
                )
            )
            _state.update { it.copy(statusMessage = "Received ${target.name} from $peerName") }
            if (isApk) {
                notifyReceivedApk(transferId, batchId, target, peerName, authenticatedPairedPeer?.id)
            }
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                JSONObject().apply {
                    put("saved", 1)
                    put("name", target.name)
                    put("transferId", transferId)
                    put("batchId", batchId)
                }.toString()
            )
        }

        private fun notifyReceivedApk(
            transferId: String,
            batchId: String,
            target: File,
            senderName: String,
            senderDeviceId: String?
        ) {
            serverBatchTransferIds.getOrPut(batchId) { java.util.Collections.synchronizedSet(mutableSetOf()) }.add(transferId)
            serverTransferStatuses[transferId] = ServerTransferStatusRecord(
                transferId = transferId,
                batchId = batchId,
                fileName = target.name,
                status = ApkInstallStatus.WAITING_CONFIRMATION,
                reason = "Waiting on TV"
            )
            _apkReceived.tryEmit(
                ReceivedApkEvent(
                    transferId = transferId,
                    batchId = batchId,
                    file = target,
                    fileName = target.name,
                    senderName = senderName,
                    senderDeviceId = senderDeviceId
                )
            )
        }

        private fun serveShareWebPage(cur: WifiShareState): Response {
            val pinParam = if (cur.requirePin && cur.pinCode.isNotBlank()) "?pin=${cur.pinCode}" else ""
            val isReceivingHost = cur.mode == WifiShareMode.RECEIVING_HOST
            val rowsHtml = if (cur.queue.isEmpty()) {
                "<p style='color:#6b7280'>No files queued on sender.</p>"
            } else {
                cur.queue.joinToString("") { item ->
                    val dlUrl = "/api/download/${item.id}$pinParam"
                    val label = if (item.isDirectory) "${escapeHtml(item.name)} (Folder ZIP)" else escapeHtml(item.name)
                    val sizeMb = String.format(Locale.US, "%.2f MB", item.sizeBytes / (1024.0 * 1024.0))
                    "<div class='row'><div><strong>$label</strong><div class='sub'>$sizeMb</div></div><a class='btn' href='$dlUrl'>Download</a></div>"
                }
            }
            val downloadAllHtml = if (!isReceivingHost && cur.queue.isNotEmpty()) {
                "<div style='margin:14px 0'><a class='btn' href='/api/download-all$pinParam'>Download All (${cur.queue.size} items as ZIP)</a></div>$rowsHtml"
            } else ""
            val pinQuerySuffix = if (pinParam.isNotEmpty()) "&pin=${cur.pinCode}" else ""
            val html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8"/>
                  <meta name="viewport" content="width=device-width,initial-scale=1"/>
                  <title>FinderX Wi-Fi Share — ${escapeHtml(cur.deviceName)}</title>
                  <style>
                    body{font-family:-apple-system,BlinkMacSystemFont,sans-serif;background:#f4f5f7;color:#111827;margin:0;padding:20px}
                    .card{max-width:640px;margin:0 auto;background:#fff;border-radius:16px;padding:22px;box-shadow:0 8px 28px rgba(0,0,0,.08)}
                    h1{margin:0 0 6px;font-size:20px} .sub{font-size:13px;color:#6b7280}
                    .row{display:flex;justify-content:space-between;align-items:center;padding:12px 0;border-bottom:1px solid #eceef2;gap:12px}
                    .btn{display:inline-block;background:#007AFF;color:#fff;text-decoration:none;padding:9px 14px;border-radius:10px;font-size:13px;font-weight:600;border:0;cursor:pointer}
                    .drop{margin-top:16px;padding:18px;border:2px dashed #cbd5e1;border-radius:12px;text-align:center}
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h1>FinderX Wi-Fi Share</h1>
                    <div class="sub">Device: ${escapeHtml(cur.deviceName)} • High-speed local LAN transfer</div>
                    $downloadAllHtml
                    <div class="drop">
                      <h3 style="margin:0 0 8px">Send Files to ${escapeHtml(cur.deviceName)}</h3>
                      <input id="picker" type="file" multiple style="margin-bottom:10px"/><br/>
                      <button class="btn" onclick="uploadFiles()">Send Selected Files</button>
                      <div id="status" class="sub" style="margin-top:10px"></div>
                    </div>
                  </div>
                  <script>
                    async function uploadFiles(){
                      const input=document.getElementById('picker');
                      const st=document.getElementById('status');
                      if(!input.files.length){st.textContent='Select one or more files first.';return;}
                      let done=0;
                      for(const f of input.files){
                        st.textContent='Sending '+f.name+'...';
                        const url='/api/upload?filename='+encodeURIComponent(f.name)+'&peer=WebBrowser$pinQuerySuffix';
                        const res=await fetch(url,{method:'POST',body:f});
                        if(!res.ok){st.textContent='Failed: '+res.status;return;}
                        done++;
                      }
                      st.textContent='Sent '+done+' file(s) to Download/FinderX_Received!';
                      input.value='';
                    }
                  </script>
                </body>
                </html>
            """.trimIndent()
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
        }
    }

    private fun Request.Builder.applyPairedHmacAuth(
        pairedDevice: PairedDevice,
        method: String,
        path: String,
        extraContext: String = ""
    ): Request.Builder {
        val ts = System.currentTimeMillis()
        val nonce = PairingAuthCrypto.generateNonce()
        val sig = PairingAuthCrypto.computeRequestSignature(
            sharedSecretBase64 = pairedDevice.sharedSecretBase64,
            method = method,
            path = path,
            deviceId = deviceId,
            timestampMs = ts,
            nonce = nonce,
            extraContext = extraContext
        )
        return header("X-FinderX-Device-Id", deviceId)
            .header("X-FinderX-Timestamp", ts.toString())
            .header("X-FinderX-Nonce", nonce)
            .header("X-FinderX-Signature", sig)
    }

    private fun buildPairingUriFromUrl(localUrl: String, deviceName: String, code: String): String {
        val uri = runCatching { java.net.URI(localUrl) }.getOrNull()
        val host = uri?.host ?: FtpServerEngine.resolveLocalIpAddress()
        val port = uri?.port?.takeIf { it > 0 } ?: _state.value.port
        return PairingAuthCrypto.buildPairingQrUri(
            deviceId = deviceId,
            deviceName = deviceName,
            host = host,
            port = port,
            pairingCode = code
        )
    }

    private fun resolveBroadcastAddresses(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        runCatching { result += InetAddress.getByName("255.255.255.255") }
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                iface.interfaceAddresses.forEach { ia ->
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) result += bcast
                }
            }
        }
        return result.toList()
    }

    private fun normalizeBaseUrl(raw: String, portOverride: Int? = null): String {
        val trimmed = raw.trim().trimEnd('/')
        val base = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed
        else if (trimmed.contains(":")) "http://$trimmed"
        else "http://$trimmed:${portOverride ?: WifiShareState.DEFAULT_PORT}"
        return base
    }

    private fun zipDirectoryToCache(dir: File): File {
        val out = File(context.cacheDir, "share_dir_${dir.name}_${dir.lastModified()}.zip")
        ZipOutputStream(FileOutputStream(out)).use { zos -> addFileToZip(zos, dir, dir.name) }
        return out
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, entryName: String) {
        if (file.isDirectory) {
            val children = file.listFiles().orEmpty()
            if (children.isEmpty()) {
                zos.putNextEntry(ZipEntry("$entryName/"))
                zos.closeEntry()
            } else {
                children.forEach { child -> addFileToZip(zos, child, "$entryName/${child.name}") }
            }
        } else {
            zos.putNextEntry(ZipEntry(entryName))
            FileInputStream(file).use { it.copyTo(zos, 64 * 1024) }
            zos.closeEntry()
        }
    }

    private fun computeDirectorySize(dir: File, depth: Int = 0): Long {
        if (depth > 12) return 0L
        var total = 0L
        runCatching {
            dir.listFiles()?.forEach { c ->
                total += if (c.isDirectory) computeDirectorySize(c, depth + 1) else c.length()
            }
        }
        return total
    }

    private fun sanitizeReceivedFileName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "received_${System.currentTimeMillis()}.bin" else cleaned.take(200)
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($i)$ext")
            i++
        }
        return candidate
    }

    private fun guessMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun isApkPackageName(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("apk", "apks", "xapk", "apkm")
    }

    private fun generatePin(): String = Random.nextInt(1000, 10000).toString()

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
