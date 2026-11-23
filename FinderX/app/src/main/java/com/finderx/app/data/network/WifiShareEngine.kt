package com.finderx.app.data.network

import android.content.Context
import android.os.Build
import android.os.Environment
import android.webkit.MimeTypeMap
import com.finderx.app.data.model.FileItem
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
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
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

enum class WifiShareMode(val label: String) {
    IDLE("Idle"),
    SENDING("Sending"),
    RECEIVING_HOST("Receiving")
}

data class ShareQueueItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

data class NearbyShareDevice(
    val id: String,
    val deviceName: String,
    val ipAddress: String,
    val port: Int,
    val mode: String,
    val fileCount: Int,
    val totalBytes: Long,
    val pinRequired: Boolean,
    val lastSeenMs: Long
) {
    val baseUrl: String get() = "http://$ipAddress:$port"
}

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
    val timestampMs: Long = System.currentTimeMillis()
)

data class WifiShareState(
    val mode: WifiShareMode = WifiShareMode.IDLE,
    val deviceName: String = defaultDeviceName(),
    val localUrl: String = "",
    val pinCode: String = "",
    val requirePin: Boolean = false,
    val port: Int = DEFAULT_PORT,
    val queue: List<ShareQueueItem> = emptyList(),
    val nearbyDevices: List<NearbyShareDevice> = emptyList(),
    val isRadarScanning: Boolean = false,
    val transfer: ShareTransferStatus = ShareTransferStatus(),
    val history: List<ShareHistoryEntry> = emptyList(),
    val receiveDirPath: String = defaultReceiveDir().absolutePath,
    val statusMessage: String? = null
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

class WifiShareEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deviceId = UUID.randomUUID().toString().take(12)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _state = MutableStateFlow(WifiShareState())
    val state: StateFlow<WifiShareState> = _state.asStateFlow()

    private var httpd: ShareHttpServer? = null
    private var beaconJob: Job? = null
    private var radarJob: Job? = null

    fun setDeviceName(name: String) {
        val clean = name.trim().ifBlank { WifiShareState.defaultDeviceName() }
        _state.update { it.copy(deviceName = clean) }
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

    fun enqueueFileItems(items: List<FileItem>, replaceExisting: Boolean = false) {
        val mapped = items.mapNotNull { item ->
            val f = File(item.path)
            if (!f.exists()) return@mapNotNull null
            ShareQueueItem(
                name = item.name,
                path = f.absolutePath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) computeDirectorySize(f) else f.length()
            )
        }
        _state.update { cur ->
            val merged = if (replaceExisting) mapped else {
                val existingPaths = cur.queue.map(ShareQueueItem::path).toSet()
                cur.queue + mapped.filterNot { it.path in existingPaths }
            }
            cur.copy(queue = merged)
        }
    }

    fun enqueuePaths(paths: List<String>) {
        val mapped = paths.mapNotNull { p ->
            val f = File(p)
            if (!f.exists()) return@mapNotNull null
            ShareQueueItem(
                name = f.name,
                path = f.absolutePath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) computeDirectorySize(f) else f.length()
            )
        }
        _state.update { cur ->
            val existingPaths = cur.queue.map(ShareQueueItem::path).toSet()
            cur.copy(queue = cur.queue + mapped.filterNot { it.path in existingPaths })
        }
    }

    fun removeQueueItem(id: String) {
        _state.update { cur -> cur.copy(queue = cur.queue.filterNot { it.id == id }) }
    }

    fun clearQueue() {
        _state.update { it.copy(queue = emptyList()) }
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
        runCatching { httpd?.stop() }
        httpd = null
        _state.update {
            it.copy(
                mode = WifiShareMode.IDLE,
                localUrl = "",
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
                val buf = ByteArray(2048)
                while (isActive) {
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val payload = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val json = JSONObject(payload)
                        if (json.optString("app") == "FinderXShare") {
                            val peerId = json.optString("id")
                            if (peerId.isNotBlank() && peerId != deviceId) {
                                val peer = NearbyShareDevice(
                                    id = peerId,
                                    deviceName = json.optString("deviceName", "FinderX Device"),
                                    ipAddress = packet.address?.hostAddress ?: json.optString("ip"),
                                    port = json.optInt("port", WifiShareState.DEFAULT_PORT),
                                    mode = json.optString("mode", "SEND"),
                                    fileCount = json.optInt("fileCount", 0),
                                    totalBytes = json.optLong("totalBytes", 0L),
                                    pinRequired = json.optBoolean("pinRequired", false),
                                    lastSeenMs = System.currentTimeMillis()
                                )
                                _state.update { cur ->
                                    val now = System.currentTimeMillis()
                                    val filtered = cur.nearbyDevices.filter { it.id != peer.id && now - it.lastSeenMs < 7000L }
                                    cur.copy(nearbyDevices = listOf(peer) + filtered)
                                }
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

    fun stopRadar() {
        radarJob?.cancel()
        radarJob = null
        _state.update { it.copy(isRadarScanning = false) }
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
                        peerName = peerName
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

    suspend fun sendQueueToPeer(rawUrl: String, pin: String = ""): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val items = _state.value.queue
            if (items.isEmpty()) error("Queue is empty — add files to send first.")
            val baseUrl = normalizeBaseUrl(rawUrl)
            val totalBytes = items.sumOf { it.sizeBytes }
            val startedAt = System.currentTimeMillis()
            var transferred = 0L
            var sentCount = 0

            items.forEachIndexed { idx, item ->
                val rawFile = File(item.path)
                val fileToUpload = if (rawFile.isDirectory) zipDirectoryToCache(rawFile) else rawFile
                val uploadName = if (rawFile.isDirectory) "${rawFile.name}.zip" else rawFile.name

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
                                val now = System.currentTimeMillis()
                                if (now - lastReport >= 150L) {
                                    lastReport = now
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
                val pinParam = if (pin.isNotBlank()) "&pin=${URLEncoder.encode(pin.trim(), "UTF-8")}" else ""
                val req = Request.Builder()
                    .url("$baseUrl/api/upload?filename=$encodedName&peer=$encodedPeer$pinParam")
                    .apply { if (pin.isNotBlank()) header("X-Share-Pin", pin.trim()) }
                    .post(body)
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) error("Invalid PIN for receiver")
                    if (!resp.isSuccessful) error("Peer rejected $uploadName (HTTP ${resp.code})")
                }

                sentCount++
                appendHistory(
                    ShareHistoryEntry(
                        direction = "Sent",
                        fileName = uploadName,
                        filePath = item.path,
                        sizeBytes = fileToUpload.length(),
                        peerName = baseUrl.removePrefix("http://")
                    )
                )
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
                    statusMessage = "Sent $sentCount item(s) successfully"
                )
            }
            sentCount
        }.onFailure { err ->
            _state.update {
                it.copy(
                    transfer = it.transfer.copy(isActive = false, errorMessage = err.message),
                    statusMessage = "Send failed: ${err.message}"
                )
            }
        }
    }

    private fun startHttpServer(mode: WifiShareMode, pin: String): Result<String> = runCatching {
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
        _state.update {
            it.copy(
                mode = mode,
                port = chosenPort,
                localUrl = url,
                pinCode = pin,
                statusMessage = if (mode == WifiShareMode.SENDING) "Ready to send on $url" else "Ready to receive on $url"
            )
        }
        startBeaconBroadcast(mode, chosenPort, ip)
        url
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
            if (fresh.size == cur.nearbyDevices.size) cur else cur.copy(nearbyDevices = fresh)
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

    private inner class ShareHttpServer(port: Int) : NanoHTTPD(port) {
        override fun serve(session: IHTTPSession): Response {
            val uri = session.uri ?: "/"
            val method = session.method
            val cur = _state.value

            if (uri.startsWith("/api/") && cur.requirePin && cur.pinCode.isNotBlank()) {
                val supplied = session.headers["x-share-pin"] ?: session.parameters["pin"]?.firstOrNull() ?: ""
                if (supplied != cur.pinCode) {
                    return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "PIN required")
                }
            }

            return try {
                when {
                    uri == "/" || uri == "/index.html" -> serveShareWebPage(cur)
                    uri == "/api/manifest" && method == Method.GET -> serveManifest(cur)
                    uri.startsWith("/api/download/") && method == Method.GET -> {
                        val id = uri.removePrefix("/api/download/").trim()
                        serveSingleItem(cur, id, session.remoteIpAddress ?: "Peer")
                    }
                    uri == "/api/download-all" && method == Method.GET -> serveAllAsZip(cur, session.remoteIpAddress ?: "Peer")
                    uri == "/api/upload" && method == Method.POST -> handleUpload(session)
                    else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                }
            } catch (e: Exception) {
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.message ?: "Share error")
            }
        }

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

        private fun handleUpload(session: IHTTPSession): Response {
            val destDir = WifiShareState.defaultReceiveDir().apply { mkdirs() }
            val peerName = session.parameters["peer"]?.firstOrNull()?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?: session.remoteIpAddress ?: "Browser"
            val contentType = session.headers["content-type"] ?: ""

            if (contentType.contains("multipart/form-data", ignoreCase = true)) {
                val filesMap = HashMap<String, String>()
                session.parseBody(filesMap)
                var count = 0
                filesMap.forEach { (field, tempPath) ->
                    val tmp = File(tempPath)
                    if (tmp.exists()) {
                        val rawName = session.parameters[field]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "received_${System.currentTimeMillis()}"
                        val safeName = rawName.substringAfterLast('/').substringAfterLast('\\')
                        val target = resolveUniqueFile(destDir, safeName)
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                        count++
                        appendHistory(ShareHistoryEntry(direction = "Received", fileName = target.name, filePath = target.absolutePath, sizeBytes = target.length(), peerName = peerName))
                    }
                }
                return newFixedLengthResponse(Response.Status.OK, "application/json", "{\"saved\":$count}")
            }

            val rawName = session.parameters["filename"]?.firstOrNull()?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?: "received_${System.currentTimeMillis()}.bin"
            val safeName = rawName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "received.bin" }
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
            updateTransfer(false, "Received", target.name, 1, 1, written, written, startedAt)
            appendHistory(ShareHistoryEntry(direction = "Received", fileName = target.name, filePath = target.absolutePath, sizeBytes = target.length(), peerName = peerName))
            _state.update { it.copy(statusMessage = "Received ${target.name} from $peerName") }
            return newFixedLengthResponse(Response.Status.OK, "application/json", "{\"saved\":1,\"name\":\"${target.name}\"}")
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

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed
        else if (trimmed.contains(":")) "http://$trimmed"
        else "http://$trimmed:${WifiShareState.DEFAULT_PORT}"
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

    private fun computeDirectorySize(dir: File): Long {
        var total = 0L
        dir.listFiles()?.forEach { c ->
            total += if (c.isDirectory) computeDirectorySize(c) else c.length()
        }
        return total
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

    private fun generatePin(): String = Random.nextInt(1000, 10000).toString()

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
