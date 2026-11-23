package com.finderx.app.data.network

import com.finderx.app.data.model.FtpServerConfig
import com.finderx.app.data.model.ServerLogEntry
import com.finderx.app.data.model.ServerRuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

class FtpServerEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val activeClients = AtomicInteger(0)

    private val _state = MutableStateFlow(ServerRuntimeState())
    val state: StateFlow<ServerRuntimeState> = _state.asStateFlow()

    fun start(config: FtpServerConfig) {
        if (_state.value.isRunning) return
        val rootDir = File(config.rootPath).canonicalFile
        if (!rootDir.exists() || !rootDir.isDirectory) {
            _state.update { it.copy(errorMessage = "Invalid FTP root directory: ${config.rootPath}") }
            return
        }
        try {
            val socket = ServerSocket(config.port)
            serverSocket = socket
            val ip = resolveLocalIpAddress()
            val url = "ftp://$ip:${config.port}"
            _state.value = ServerRuntimeState(
                isRunning = true, addressUrl = url, activeConnections = 0,
                logs = listOf(ServerLogEntry(clientAddress = "server", message = "FTP server listening on $url (root: ${rootDir.path})"))
            )
            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = try { socket.accept() } catch (_: Exception) { break }
                    launch { handleClient(client, config, rootDir, ip) }
                }
            }
        } catch (e: Exception) {
            _state.update { it.copy(isRunning = false, errorMessage = "Failed to start FTP server: ${e.message}") }
        }
    }

    fun stop() {
        acceptJob?.cancel(); acceptJob = null
        runCatching { serverSocket?.close() }; serverSocket = null
        activeClients.set(0)
        appendLog("server", "FTP server stopped")
        _state.update { it.copy(isRunning = false, activeConnections = 0) }
    }

    fun clearLogs() { _state.update { it.copy(logs = emptyList()) } }

    private fun handleClient(socket: Socket, config: FtpServerConfig, rootDir: File, serverIp: String) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        _state.update { it.copy(activeConnections = activeClients.incrementAndGet()) }
        appendLog(remoteIp, "Connected")

        var passiveServer: ServerSocket? = null
        var activeTarget: Pair<String, Int>? = null
        var pendingUser = ""; var authenticated = false; var currentRelPath = "/"
        var renameFrom: File? = null; var restartOffset = 0L

        try {
            socket.soTimeout = 180_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            fun reply(code: Int, text: String) { writer.write("$code $text\r\n"); writer.flush() }
            fun openDataSocket(): Socket? {
                passiveServer?.let { ps -> ps.soTimeout = 20_000; val d = ps.accept(); runCatching { ps.close() }; passiveServer = null; return d }
                activeTarget?.let { (h, p) -> activeTarget = null; return Socket(h, p) }
                return null
            }

            reply(220, "FinderX FTP Server ready")
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val sp = line.indexOf(' ')
                val cmd = (if (sp > 0) line.substring(0, sp) else line).uppercase(Locale.ROOT)
                val arg = if (sp > 0) line.substring(sp + 1).trim() else ""
                if (!authenticated && cmd !in setOf("USER", "PASS", "QUIT", "FEAT", "SYST", "OPTS", "NOOP")) {
                    reply(530, "Please login with USER and PASS"); continue
                }
                when (cmd) {
                    "USER" -> { pendingUser = arg; reply(331, "Password required for $arg") }
                    "PASS" -> {
                        val anonOk = config.allowAnonymous && (pendingUser.equals("anonymous", true) || pendingUser.equals("ftp", true))
                        if (anonOk || (pendingUser == config.username && arg == config.password)) {
                            authenticated = true; appendLog(remoteIp, "Logged in as $pendingUser"); reply(230, "User $pendingUser logged in")
                        } else { appendLog(remoteIp, "Failed login for $pendingUser", true); reply(530, "Login incorrect") }
                    }
                    "SYST" -> reply(215, "UNIX Type: L8")
                    "FEAT" -> { writer.write("211-Features:\r\n UTF8\r\n SIZE\r\n MDTM\r\n REST STREAM\r\n MLSD\r\n PASV\r\n211 End\r\n"); writer.flush() }
                    "OPTS" -> reply(200, "UTF8 enabled")
                    "TYPE" -> reply(200, "Type set to $arg")
                    "NOOP" -> reply(200, "OK")
                    "PWD", "XPWD" -> reply(257, "\"$currentRelPath\" is current directory")
                    "CWD" -> {
                        val t = resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.exists() && t.isDirectory) { currentRelPath = toVirtualPath(rootDir, t); reply(250, "Directory changed to $currentRelPath") }
                        else reply(550, "Directory not found")
                    }
                    "CDUP" -> {
                        val parent = (resolveSafe(rootDir, currentRelPath, ".") ?: rootDir).parentFile
                        if (parent != null && parent.canonicalPath.startsWith(rootDir.canonicalPath)) currentRelPath = toVirtualPath(rootDir, parent)
                        reply(250, "Directory changed to $currentRelPath")
                    }
                    "PASV" -> {
                        runCatching { passiveServer?.close() }
                        val ps = ServerSocket(0); passiveServer = ps
                        val port = ps.localPort
                        reply(227, "Entering Passive Mode (${serverIp.replace('.', ',')},${port / 256},${port % 256})")
                    }
                    "PORT" -> {
                        val p = arg.split(",")
                        if (p.size == 6) {
                            activeTarget = "${p[0]}.${p[1]}.${p[2]}.${p[3]}" to ((p[4].toIntOrNull() ?: 0) * 256 + (p[5].toIntOrNull() ?: 0))
                            reply(200, "PORT command successful")
                        } else reply(501, "Invalid PORT")
                    }
                    "REST" -> { restartOffset = arg.toLongOrNull()?.coerceAtLeast(0L) ?: 0L; reply(350, "Restarting at $restartOffset") }
                    "SIZE" -> {
                        val t = resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.isFile) reply(213, t.length().toString()) else reply(550, "File not found")
                    }
                    "MDTM" -> {
                        val t = resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.exists()) {
                            val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                            reply(213, fmt.format(Date(t.lastModified())))
                        } else reply(550, "File not found")
                    }
                    "LIST", "NLST", "MLSD" -> {
                        val dir = resolveSafe(rootDir, currentRelPath, if (arg.startsWith("-")) "." else arg.ifBlank { "." })
                        if (dir == null || !dir.exists()) reply(550, "Not found")
                        else {
                            reply(150, "Opening data connection")
                            val data = openDataSocket()
                            if (data == null) reply(425, "Cannot open data connection")
                            else {
                                data.use { ds ->
                                    val out = BufferedWriter(OutputStreamWriter(ds.getOutputStream(), Charsets.UTF_8))
                                    val children = (if (dir.isDirectory) dir.listFiles()?.toList() else listOf(dir)) ?: emptyList()
                                    val dateFmt = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                    val mlsdFmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                                    for (f in children.sortedBy { it.name.lowercase(Locale.ROOT) }) {
                                        val entryLine = when (cmd) {
                                            "NLST" -> f.name
                                            "MLSD" -> "type=${if (f.isDirectory) "dir" else "file"};size=${if (f.isDirectory) 0 else f.length()};modify=${mlsdFmt.format(Date(f.lastModified()))}; ${f.name}"
                                            else -> "${if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"} 1 owner group ${(if (f.isDirectory) 0L else f.length()).toString().padStart(10)} ${dateFmt.format(Date(f.lastModified()))} ${f.name}"
                                        }
                                        out.write("$entryLine\r\n")
                                    }
                                    out.flush()
                                }
                                reply(226, "Transfer complete")
                            }
                        }
                    }
                    "RETR" -> {
                        val target = resolveSafe(rootDir, currentRelPath, arg)
                        if (target == null || !target.isFile) reply(550, "File not found")
                        else {
                            reply(150, "Opening binary data connection")
                            val data = openDataSocket()
                            if (data == null) reply(425, "Cannot open data connection")
                            else {
                                appendLog(remoteIp, "DOWNLOAD ${target.name} (${target.length()} B)")
                                data.use { ds ->
                                    val out = ds.getOutputStream()
                                    if (restartOffset > 0L) {
                                        RandomAccessFile(target, "r").use { raf ->
                                            raf.seek(restartOffset); val buf = ByteArray(64 * 1024)
                                            while (true) { val r = raf.read(buf); if (r <= 0) break; out.write(buf, 0, r) }
                                        }
                                        restartOffset = 0L
                                    } else FileInputStream(target).use { it.copyTo(out, 64 * 1024) }
                                    out.flush()
                                }
                                reply(226, "Transfer complete")
                            }
                        }
                    }
                    "STOR", "APPE" -> {
                        if (config.readOnly) reply(550, "Server is in read-only mode")
                        else {
                            val target = resolveSafe(rootDir, currentRelPath, arg)
                            if (target == null) reply(550, "Invalid path")
                            else {
                                reply(150, "Ok to send data")
                                val data = openDataSocket()
                                if (data == null) reply(425, "Cannot open data connection")
                                else {
                                    target.parentFile?.mkdirs()
                                    data.use { ds -> FileOutputStream(target, cmd == "APPE").use { ds.getInputStream().copyTo(it, 64 * 1024) } }
                                    appendLog(remoteIp, "UPLOAD ${target.name} (${target.length()} B)")
                                    reply(226, "Transfer complete")
                                }
                            }
                        }
                    }
                    "MKD", "XMKD" -> {
                        val t = if (config.readOnly) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.mkdirs()) { appendLog(remoteIp, "MKDIR ${t.name}"); reply(257, "\"${toVirtualPath(rootDir, t)}\" created") }
                        else reply(550, "Could not create directory")
                    }
                    "RMD", "XRMD", "DELE" -> {
                        val t = if (config.readOnly) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.exists() && t != rootDir && t.deleteRecursively()) { appendLog(remoteIp, "DELETE ${t.name}"); reply(250, "Deleted") }
                        else reply(550, "Delete failed")
                    }
                    "RNFR" -> {
                        val src = if (config.readOnly) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (src != null && src.exists()) { renameFrom = src; reply(350, "Ready for RNTO") } else reply(550, "Source not found")
                    }
                    "RNTO" -> {
                        val src = renameFrom; renameFrom = null
                        val dst = if (config.readOnly || src == null) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (src != null && dst != null && src.renameTo(dst)) { appendLog(remoteIp, "RENAME ${src.name} -> ${dst.name}"); reply(250, "Renamed") }
                        else reply(550, "Rename failed")
                    }
                    "QUIT" -> { reply(221, "Goodbye"); break }
                    else -> reply(502, "Command '$cmd' not implemented")
                }
            }
        } catch (e: Exception) {
            appendLog(remoteIp, "Session closed: ${e.message ?: "disconnected"}")
        } finally {
            runCatching { passiveServer?.close() }; runCatching { socket.close() }
            _state.update { it.copy(activeConnections = activeClients.decrementAndGet().coerceAtLeast(0)) }
        }
    }

    private fun resolveSafe(root: File, currentVirtual: String, pathArg: String): File? {
        val combined = when { pathArg.isBlank() || pathArg == "." -> currentVirtual; pathArg.startsWith("/") -> pathArg; else -> if (currentVirtual == "/") "/$pathArg" else "$currentVirtual/$pathArg" }
        val candidate = File(root, combined.trimStart('/')).canonicalFile
        return if (candidate.path == root.path || candidate.path.startsWith(root.path + File.separator)) candidate else null
    }

    private fun toVirtualPath(root: File, file: File): String {
        val rel = file.canonicalPath.removePrefix(root.canonicalPath).replace('\\', '/')
        return if (rel.isEmpty()) "/" else if (rel.startsWith("/")) rel else "/$rel"
    }

    private fun appendLog(client: String, message: String, isError: Boolean = false) {
        val entry = ServerLogEntry(clientAddress = client, message = message, isError = isError)
        _state.update { cur -> cur.copy(logs = (listOf(entry) + cur.logs).take(200)) }
    }

    companion object {
        fun resolveLocalIpAddress(): String = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
