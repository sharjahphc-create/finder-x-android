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
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket

class FtpServerEngine(
    private val tlsCertificateManager: FtpTlsCertificateManager = FtpTlsCertificateManager(keystoreFile = null)
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val activeClients = AtomicInteger(0)
    private val passivePortCursor = AtomicInteger(0)
    private val openClientSockets = Collections.synchronizedSet(mutableSetOf<Socket>())

    private val _state = MutableStateFlow(
        ServerRuntimeState(
            tlsCertFingerprintSha256 = tlsCertificateManager.currentFingerprintOrNull().orEmpty()
        )
    )
    val state: StateFlow<ServerRuntimeState> = _state.asStateFlow()

    fun start(config: FtpServerConfig, bindAddress: InetAddress? = null) {
        if (_state.value.isRunning) return
        val rootDir = File(config.rootPath).canonicalFile
        if (!rootDir.exists() || !rootDir.isDirectory) {
            _state.update { it.copy(errorMessage = "Invalid FTP root directory: ${config.rootPath}") }
            return
        }

        val ip = bindAddress?.hostAddress ?: resolveLocalIpAddress()
        val passiveRange = FtpProtocol.normalizePassivePortRange(config.passivePortStart, config.passivePortEnd)
        val maxConnections = config.maxConnections.coerceIn(1, 32)
        val idleTimeoutSec = config.idleTimeoutSeconds.coerceIn(30, 3600)

        val tlsMaterial = if (config.enableExplicitFtps) {
            runCatching { tlsCertificateManager.getOrCreateServerMaterial(localIpv4 = ip) }.getOrElse { err ->
                _state.update {
                    it.copy(
                        isRunning = false,
                        errorMessage = "Failed to initialize FTPS TLS certificate: ${err.message}"
                    )
                }
                return
            }
        } else {
            null
        }

        try {
            val socket = ServerSocket().apply {
                reuseAddress = true
                if (bindAddress != null) {
                    bind(InetSocketAddress(bindAddress, config.port), 32)
                } else {
                    bind(InetSocketAddress(config.port), 32)
                }
            }
            serverSocket = socket
            val actualPort = socket.localPort
            val scheme = if (config.enableExplicitFtps && config.requireTls) "ftpes" else "ftp"
            val url = "$scheme://$ip:$actualPort"
            val tlsSummary = when {
                config.enableExplicitFtps && config.requireTls -> "Explicit FTPS (TLS required)"
                config.enableExplicitFtps -> "FTP + Explicit FTPS (AUTH TLS)"
                else -> "Plain FTP"
            }
            val allowListInfo = if (config.ipAllowList.isBlank()) "any LAN IP" else "${FtpProtocol.parseAllowListRules(config.ipAllowList).size} allow-list rule(s)"

            _state.value = ServerRuntimeState(
                isRunning = true,
                addressUrl = url,
                activeConnections = 0,
                logs = listOf(
                    ServerLogEntry(
                        clientAddress = "server",
                        message = "$tlsSummary listening on $url (root: ${rootDir.path}, PASV: ${passiveRange.start}-${passiveRange.end}, max: $maxConnections, idle: ${idleTimeoutSec}s, access: $allowListInfo)",
                        tlsState = if (config.enableExplicitFtps) "FTPS" else "PLAIN"
                    )
                ),
                errorMessage = null,
                ftpsEnabled = config.enableExplicitFtps,
                tlsRequired = config.enableExplicitFtps && config.requireTls,
                tlsCertFingerprintSha256 = tlsMaterial?.sha256Fingerprint ?: tlsCertificateManager.currentFingerprintOrNull().orEmpty(),
                passivePortRange = "${passiveRange.start}-${passiveRange.end}",
                maxConnections = maxConnections
            )

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch {
                        handleClient(
                            initialSocket = client,
                            config = config,
                            rootDir = rootDir,
                            serverIp = ip,
                            passiveRange = passiveRange,
                            maxConnections = maxConnections,
                            idleTimeoutSec = idleTimeoutSec,
                            tlsMaterial = tlsMaterial
                        )
                    }
                }
            }
        } catch (e: Exception) {
            _state.update { it.copy(isRunning = false, errorMessage = "Failed to start FTP server: ${e.message}") }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        val snapshot = synchronized(openClientSockets) { openClientSockets.toList() }
        snapshot.forEach { runCatching { it.close() } }
        openClientSockets.clear()
        activeClients.set(0)
        appendLog("server", "FTP server stopped")
        _state.update { it.copy(isRunning = false, activeConnections = 0) }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    fun actualListeningPort(): Int = serverSocket?.localPort ?: -1

    fun currentTlsFingerprint(): String =
        _state.value.tlsCertFingerprintSha256.ifBlank { tlsCertificateManager.currentFingerprintOrNull().orEmpty() }

    fun ensureTlsCertificateFingerprint(): Result<String> = runCatching {
        val mat = tlsCertificateManager.getOrCreateServerMaterial(localIpv4 = resolveLocalIpAddress(), forceRegenerate = false)
        _state.update { it.copy(tlsCertFingerprintSha256 = mat.sha256Fingerprint) }
        mat.sha256Fingerprint
    }

    fun regenerateTlsCertificate(): Result<String> {
        if (_state.value.isRunning) {
            return Result.failure(IllegalStateException("Stop the FTP server before regenerating the TLS certificate"))
        }
        return runCatching {
            val mat = tlsCertificateManager.getOrCreateServerMaterial(localIpv4 = resolveLocalIpAddress(), forceRegenerate = true)
            _state.update { it.copy(tlsCertFingerprintSha256 = mat.sha256Fingerprint) }
            appendLog("server", "Regenerated self-signed FTPS certificate (SHA-256: ${mat.sha256Fingerprint.take(23)}...)", tlsState = "FTPS")
            mat.sha256Fingerprint
        }
    }

    private fun handleClient(
        initialSocket: Socket,
        config: FtpServerConfig,
        rootDir: File,
        serverIp: String,
        passiveRange: FtpProtocol.PassivePortRange,
        maxConnections: Int,
        idleTimeoutSec: Int,
        tlsMaterial: FtpTlsCertificateManager.TlsServerMaterial?
    ) {
        val remoteIp = initialSocket.inetAddress?.hostAddress ?: "unknown"

        // 1. IP Allow-List check before allocating a session slot
        if (!FtpProtocol.isIpAllowed(remoteIp, config.ipAllowList)) {
            appendLog(remoteIp, "Rejected by IP allow-list", isError = true, tlsState = "BLOCKED")
            runCatching {
                initialSocket.soTimeout = 5_000
                val w = BufferedWriter(OutputStreamWriter(initialSocket.getOutputStream(), Charsets.UTF_8))
                w.write("421 Connection not allowed from $remoteIp\r\n")
                w.flush()
            }
            runCatching { initialSocket.close() }
            return
        }

        // 2. Concurrent connection limit check
        val currentCount = activeClients.incrementAndGet()
        if (currentCount > maxConnections) {
            activeClients.decrementAndGet()
            appendLog(remoteIp, "Rejected: max connections ($maxConnections) reached", isError = true, tlsState = "LIMIT")
            runCatching {
                initialSocket.soTimeout = 5_000
                val w = BufferedWriter(OutputStreamWriter(initialSocket.getOutputStream(), Charsets.UTF_8))
                w.write("421 Too many connections (max $maxConnections). Try again later.\r\n")
                w.flush()
            }
            runCatching { initialSocket.close() }
            return
        }

        var controlSocket: Socket = initialSocket
        openClientSockets.add(controlSocket)
        _state.update { it.copy(activeConnections = activeClients.get()) }
        appendLog(remoteIp, "Connected", tlsState = "PLAIN")

        var passiveServer: ServerSocket? = null
        var activeTarget: FtpProtocol.ActiveEndpoint? = null
        var pendingUser = ""
        var authenticated = false
        var currentRelPath = "/"
        var renameFrom: File? = null
        var restartOffset = 0L
        var controlTlsActive = false
        var pbszNegotiated = false
        var dataProtectionPrivate = false
        var epsvAllOnly = false
        var enabledMlstFacts = FtpProtocol.SUPPORTED_MLST_FACTS.toSet()

        fun tlsTag(): String = when {
            controlTlsActive && dataProtectionPrivate -> "TLS+P"
            controlTlsActive -> "TLS"
            else -> "PLAIN"
        }

        try {
            controlSocket.soTimeout = idleTimeoutSec * 1000
            var reader = BufferedReader(InputStreamReader(controlSocket.getInputStream(), Charsets.UTF_8))
            var writer = BufferedWriter(OutputStreamWriter(controlSocket.getOutputStream(), Charsets.UTF_8))

            fun reply(code: Int, text: String) {
                writer.write("$code $text\r\n")
                writer.flush()
            }

            fun writeRaw(payload: String) {
                writer.write(payload)
                writer.flush()
            }

            fun openPassiveSocket(): ServerSocket? {
                runCatching { passiveServer?.close() }
                passiveServer = null
                val span = passiveRange.count
                val startOffset = (passivePortCursor.getAndIncrement() and Int.MAX_VALUE) % span
                for (i in 0 until span) {
                    val candidatePort = passiveRange.start + ((startOffset + i) % span)
                    val bound = runCatching {
                        ServerSocket().apply {
                            reuseAddress = true
                            bind(InetSocketAddress(candidatePort), 4)
                            soTimeout = 20_000
                        }
                    }.getOrNull()
                    if (bound != null) {
                        passiveServer = bound
                        return bound
                    }
                }
                return null
            }

            fun openDataSocket(): Socket? {
                val rawData: Socket? = passiveServer?.let { ps ->
                    ps.soTimeout = 20_000
                    val accepted = runCatching { ps.accept() }.getOrNull()
                    runCatching { ps.close() }
                    passiveServer = null
                    accepted
                } ?: activeTarget?.let { endpoint ->
                    activeTarget = null
                    runCatching {
                        Socket().apply {
                            connect(InetSocketAddress(endpoint.host, endpoint.port), 15_000)
                        }
                    }.getOrNull()
                }

                if (rawData == null) return null
                rawData.soTimeout = idleTimeoutSec * 1000

                if (dataProtectionPrivate && tlsMaterial != null) {
                    return try {
                        val sslData = tlsMaterial.sslContext.socketFactory.createSocket(
                            rawData,
                            rawData.inetAddress?.hostAddress ?: serverIp,
                            rawData.port,
                            true
                        ) as SSLSocket
                        sslData.useClientMode = false
                        sslData.enabledProtocols = FtpTlsCertificateManager.preferredTlsProtocols(sslData.supportedProtocols)
                        sslData.soTimeout = idleTimeoutSec * 1000
                        sslData.startHandshake()
                        sslData
                    } catch (e: Exception) {
                        runCatching { rawData.close() }
                        appendLog(remoteIp, "FTPS data TLS handshake failed: ${e.message}", isError = true, tlsState = tlsTag())
                        null
                    }
                }
                return rawData
            }

            reply(220, if (config.enableExplicitFtps) "FinderX FTP/FTPS Server ready" else "FinderX FTP Server ready")

            while (true) {
                val rawLine = try {
                    reader.readLine()
                } catch (_: SocketTimeoutException) {
                    runCatching { reply(421, "Idle timeout (${idleTimeoutSec}s) reached. Goodbye.") }
                    appendLog(remoteIp, "Idle timeout (${idleTimeoutSec}s)", tlsState = tlsTag())
                    break
                } ?: break

                val parsed = FtpProtocol.parseCommand(rawLine) ?: continue
                val cmd = parsed.command
                val arg = parsed.argument

                val preAuthCommands = setOf("USER", "PASS", "QUIT", "FEAT", "SYST", "OPTS", "NOOP", "AUTH", "PBSZ", "PROT", "CLNT", "HELP")
                if (!authenticated && cmd !in preAuthCommands) {
                    reply(530, "Please login with USER and PASS")
                    continue
                }

                when (cmd) {
                    "AUTH" -> {
                        val mech = arg.trim().uppercase(Locale.ROOT)
                        when {
                            !config.enableExplicitFtps || tlsMaterial == null ->
                                reply(504, "Explicit FTPS is disabled on this server")
                            controlTlsActive ->
                                reply(503, "TLS is already active on the control channel")
                            mech !in setOf("TLS", "TLS-C", "TLS-P", "SSL") ->
                                reply(504, "Unsupported AUTH mechanism '$mech'")
                            else -> {
                                reply(234, "AUTH $mech successful, begin TLS negotiation")
                                try {
                                    val sslControl = tlsMaterial.sslContext.socketFactory.createSocket(
                                        controlSocket,
                                        remoteIp,
                                        controlSocket.port,
                                        true
                                    ) as SSLSocket
                                    sslControl.useClientMode = false
                                    sslControl.enabledProtocols = FtpTlsCertificateManager.preferredTlsProtocols(sslControl.supportedProtocols)
                                    sslControl.soTimeout = idleTimeoutSec * 1000
                                    sslControl.startHandshake()

                                    openClientSockets.remove(controlSocket)
                                    controlSocket = sslControl
                                    openClientSockets.add(controlSocket)
                                    reader = BufferedReader(InputStreamReader(sslControl.inputStream, Charsets.UTF_8))
                                    writer = BufferedWriter(OutputStreamWriter(sslControl.outputStream, Charsets.UTF_8))
                                    controlTlsActive = true
                                    appendLog(
                                        remoteIp,
                                        "AUTH $mech upgraded (${sslControl.session.protocol})",
                                        tlsState = tlsTag()
                                    )
                                } catch (e: Exception) {
                                    appendLog(remoteIp, "TLS handshake failed: ${e.message}", isError = true, tlsState = "TLS-ERR")
                                    break
                                }
                            }
                        }
                    }

                    "PBSZ" -> {
                        if (!controlTlsActive) {
                            reply(503, "Issue AUTH TLS before PBSZ")
                        } else {
                            pbszNegotiated = true
                            reply(200, "PBSZ=0")
                        }
                    }

                    "PROT" -> {
                        val level = arg.trim().uppercase(Locale.ROOT)
                        when {
                            !controlTlsActive || !pbszNegotiated ->
                                reply(503, "Issue AUTH TLS and PBSZ 0 before PROT")
                            level == "P" -> {
                                dataProtectionPrivate = true
                                appendLog(remoteIp, "Data channel protection: Private (TLS)", tlsState = tlsTag())
                                reply(200, "Protection level set to P (Private)")
                            }
                            level == "C" -> {
                                dataProtectionPrivate = false
                                appendLog(remoteIp, "Data channel protection: Clear", tlsState = tlsTag())
                                reply(200, "Protection level set to C (Clear)")
                            }
                            else -> reply(536, "Protection level '$level' not supported")
                        }
                    }

                    "CCC" -> reply(533, "Clear Command Channel not permitted")

                    "USER" -> {
                        if (config.enableExplicitFtps && config.requireTls && !controlTlsActive) {
                            appendLog(remoteIp, "Blocked plaintext USER (TLS required)", isError = true, tlsState = "PLAIN")
                            reply(530, "Explicit TLS required. Issue AUTH TLS before login.")
                        } else {
                            pendingUser = arg.trim()
                            reply(331, "Password required for $pendingUser")
                        }
                    }

                    "PASS" -> {
                        if (config.enableExplicitFtps && config.requireTls && !controlTlsActive) {
                            appendLog(remoteIp, "Blocked plaintext PASS (TLS required)", isError = true, tlsState = "PLAIN")
                            reply(530, "Explicit TLS required. Issue AUTH TLS before login.")
                        } else {
                            val anonOk = config.allowAnonymous &&
                                (pendingUser.equals("anonymous", true) || pendingUser.equals("ftp", true))
                            val userMatch = constantTimeEquals(pendingUser, config.username)
                            val passMatch = constantTimeEquals(arg, config.password)
                            if (anonOk || (userMatch && passMatch)) {
                                authenticated = true
                                appendLog(remoteIp, "Logged in as $pendingUser", tlsState = tlsTag())
                                reply(230, "User $pendingUser logged in")
                            } else {
                                appendLog(remoteIp, "Failed login for $pendingUser", isError = true, tlsState = tlsTag())
                                reply(530, "Login incorrect")
                            }
                        }
                    }

                    "SYST" -> reply(215, "UNIX Type: L8")

                    "FEAT" -> writeRaw(FtpProtocol.buildFeatResponse(config.enableExplicitFtps, enabledMlstFacts))

                    "OPTS" -> {
                        val sub = arg.trim()
                        val subUpper = sub.uppercase(Locale.ROOT)
                        when {
                            subUpper.startsWith("UTF8") -> reply(200, "UTF8 mode enabled")
                            subUpper.startsWith("MLST") -> {
                                val factSpec = sub.substring(4).trim()
                                enabledMlstFacts = if (factSpec.isEmpty()) emptySet() else FtpProtocol.parseOptsMlstFacts(factSpec)
                                val summary = enabledMlstFacts.joinToString(";")
                                reply(200, if (summary.isEmpty()) "MLST OPTS" else "MLST OPTS $summary;")
                            }
                            else -> reply(501, "Option '$sub' not supported")
                        }
                    }

                    "CLNT" -> reply(200, "Client '$arg' noted")
                    "HELP" -> reply(214, "FinderX FTP/FTPS supports PASV, EPSV, PORT, EPRT, LIST, MLSD, MLST, MDTM, MFMT, SIZE, REST, SITE CHMOD, AUTH TLS, PBSZ, PROT")
                    "ALLO" -> reply(202, "No storage allocation necessary")
                    "MODE" -> {
                        if (arg.trim().equals("S", ignoreCase = true)) reply(200, "Mode set to S")
                        else reply(504, "Only Stream mode (S) is supported")
                    }
                    "STRU" -> {
                        if (arg.trim().equals("F", ignoreCase = true)) reply(200, "Structure set to F")
                        else reply(504, "Only File structure (F) is supported")
                    }
                    "TYPE" -> {
                        val t = arg.trim().uppercase(Locale.ROOT)
                        if (t.startsWith("I") || t.startsWith("A") || t == "L 8") {
                            reply(200, "Type set to $arg")
                        } else {
                            reply(504, "Unsupported TYPE '$arg'")
                        }
                    }
                    "NOOP" -> reply(200, "OK")
                    "ABOR" -> {
                        runCatching { passiveServer?.close() }
                        passiveServer = null
                        activeTarget = null
                        reply(226, "ABOR command successful")
                    }

                    "PWD", "XPWD" -> {
                        val escaped = currentRelPath.replace("\"", "\"\"")
                        reply(257, "\"$escaped\" is current directory")
                    }

                    "CWD", "XCWD" -> {
                        val t = resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.exists() && t.isDirectory) {
                            currentRelPath = toVirtualPath(rootDir, t)
                            reply(250, "Directory changed to $currentRelPath")
                        } else {
                            reply(550, "Directory not found")
                        }
                    }

                    "CDUP", "XCUP" -> {
                        val parent = (resolveSafe(rootDir, currentRelPath, ".") ?: rootDir).parentFile
                        if (parent != null && isWithinRoot(rootDir, parent.canonicalFile)) {
                            currentRelPath = toVirtualPath(rootDir, parent)
                        }
                        reply(250, "Directory changed to $currentRelPath")
                    }

                    "PASV" -> {
                        if (epsvAllOnly) {
                            reply(501, "PASV disabled after EPSV ALL")
                        } else {
                            activeTarget = null
                            val ps = openPassiveSocket()
                            if (ps == null) {
                                appendLog(remoteIp, "PASV failed: passive port range ${passiveRange.start}-${passiveRange.end} exhausted", isError = true, tlsState = tlsTag())
                                reply(425, "No available passive ports in configured range")
                            } else {
                                reply(227, FtpProtocol.formatPasvReply(serverIp, ps.localPort))
                            }
                        }
                    }

                    "EPSV" -> {
                        val epsvArg = arg.trim()
                        if (!FtpProtocol.isValidEpsvArg(epsvArg)) {
                            reply(522, "Network protocol not supported, use (1,2)")
                        } else if (epsvArg.equals("ALL", ignoreCase = true)) {
                            epsvAllOnly = true
                            reply(200, "EPSV ALL active")
                        } else {
                            activeTarget = null
                            val ps = openPassiveSocket()
                            if (ps == null) {
                                appendLog(remoteIp, "EPSV failed: passive port range ${passiveRange.start}-${passiveRange.end} exhausted", isError = true, tlsState = tlsTag())
                                reply(425, "No available passive ports in configured range")
                            } else {
                                reply(229, FtpProtocol.formatEpsvReply(ps.localPort))
                            }
                        }
                    }

                    "PORT" -> {
                        if (epsvAllOnly) {
                            reply(501, "PORT disabled after EPSV ALL")
                        } else {
                            val ep = FtpProtocol.parsePortArg(arg)
                            if (ep != null) {
                                runCatching { passiveServer?.close() }
                                passiveServer = null
                                activeTarget = ep
                                reply(200, "PORT command successful")
                            } else {
                                reply(501, "Invalid PORT arguments")
                            }
                        }
                    }

                    "EPRT" -> {
                        if (epsvAllOnly) {
                            reply(501, "EPRT disabled after EPSV ALL")
                        } else {
                            val ep = FtpProtocol.parseEprtArg(arg)
                            if (ep != null) {
                                runCatching { passiveServer?.close() }
                                passiveServer = null
                                activeTarget = ep
                                reply(200, "EPRT command successful")
                            } else {
                                reply(501, "Invalid EPRT syntax")
                            }
                        }
                    }

                    "REST" -> {
                        val offset = arg.trim().toLongOrNull()
                        if (offset == null || offset < 0L) {
                            reply(501, "Invalid REST offset")
                        } else {
                            restartOffset = offset
                            reply(350, "Restarting at $restartOffset")
                        }
                    }

                    "SIZE" -> {
                        val t = resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.isFile) reply(213, t.length().toString())
                        else reply(550, "File not found")
                    }

                    "MDTM" -> {
                        val t = resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.exists()) {
                            reply(213, FtpProtocol.formatUtcTimestamp(t.lastModified()))
                        } else {
                            reply(550, "File not found")
                        }
                    }

                    "MFMT" -> {
                        if (config.readOnly) {
                            reply(550, "Server is in read-only mode")
                        } else {
                            val req = FtpProtocol.parseMfmtArg(arg)
                            if (req == null) {
                                reply(501, "Syntax: MFMT YYYYMMDDHHMMSS <pathname>")
                            } else {
                                val target = resolveSafe(rootDir, currentRelPath, req.path)
                                if (target == null || !target.exists()) {
                                    reply(550, "File not found")
                                } else {
                                    target.setLastModified(req.timestampMillis)
                                    val vPath = toVirtualPath(rootDir, target)
                                    appendLog(remoteIp, "MFMT $vPath -> ${req.formattedTimestamp}", tlsState = tlsTag())
                                    reply(213, "Modify=${req.formattedTimestamp}; $vPath")
                                }
                            }
                        }
                    }

                    "SITE" -> {
                        val trimmed = arg.trim()
                        when {
                            trimmed.equals("HELP", ignoreCase = true) ->
                                reply(214, "Supported SITE commands: CHMOD")
                            trimmed.uppercase(Locale.ROOT).startsWith("CHMOD") -> {
                                val req = FtpProtocol.parseSiteChmodArg(trimmed)
                                if (req == null) {
                                    reply(501, "Syntax: SITE CHMOD <mode> <pathname>")
                                } else if (config.readOnly) {
                                    reply(550, "Server is in read-only mode")
                                } else {
                                    val target = resolveSafe(rootDir, currentRelPath, req.path)
                                    if (target == null || !target.exists()) {
                                        reply(550, "File not found")
                                    } else {
                                        appendLog(remoteIp, "SITE CHMOD ${req.mode} ${target.name} (no-op)", tlsState = tlsTag())
                                        reply(200, "SITE CHMOD ${req.mode} okay (no-op on Android storage)")
                                    }
                                }
                            }
                            else -> reply(502, "SITE command not implemented")
                        }
                    }

                    "MLST" -> {
                        val target = resolveSafe(rootDir, currentRelPath, arg.ifBlank { "." })
                        if (target == null || !target.exists()) {
                            reply(550, "Not found")
                        } else {
                            val vPath = toVirtualPath(rootDir, target)
                            val entry = FtpProtocol.formatMlsEntryForFile(
                                file = target,
                                displayName = vPath,
                                readOnly = config.readOnly,
                                enabledFacts = enabledMlstFacts,
                                typeOverride = if (target.isDirectory) "dir" else "file"
                            )
                            writeRaw("250-Listing $vPath\r\n $entry\r\n250 End\r\n")
                        }
                    }

                    "STAT" -> {
                        if (arg.isBlank()) {
                            writeRaw(
                                buildString {
                                    append("211-FinderX FTP Server Status:\r\n")
                                    append(" Connected from $remoteIp\r\n")
                                    append(" Channel security: ${tlsTag()}\r\n")
                                    append(" Passive port range: ${passiveRange.start}-${passiveRange.end}\r\n")
                                    append(" Active clients: ${activeClients.get()}/$maxConnections\r\n")
                                    append("211 End of status\r\n")
                                }
                            )
                        } else {
                            val cleanPath = FtpProtocol.extractListPathArg(arg)
                            val target = resolveSafe(rootDir, currentRelPath, cleanPath)
                            if (target == null || !target.exists()) {
                                reply(550, "Not found")
                            } else {
                                val children = (if (target.isDirectory) target.listFiles()?.toList() else listOf(target)) ?: emptyList()
                                val sb = StringBuilder()
                                sb.append(if (target.isDirectory) "212-Status of $cleanPath:\r\n" else "213-Status of $cleanPath:\r\n")
                                for (f in children.sortedBy { it.name.lowercase(Locale.ROOT) }) {
                                    sb.append(" ").append(formatUnixListLine(f)).append("\r\n")
                                }
                                sb.append(if (target.isDirectory) "212 End of status\r\n" else "213 End of status\r\n")
                                writeRaw(sb.toString())
                            }
                        }
                    }

                    "LIST", "NLST", "MLSD" -> {
                        val pathArg = if (cmd == "MLSD") arg.ifBlank { "." } else FtpProtocol.extractListPathArg(arg)
                        val dir = resolveSafe(rootDir, currentRelPath, pathArg)
                        if (dir == null || !dir.exists()) {
                            reply(550, "Not found")
                        } else if (cmd == "MLSD" && !dir.isDirectory) {
                            reply(501, "MLSD requires a directory path")
                        } else {
                            reply(150, "Opening data connection for $cmd")
                            val data = openDataSocket()
                            if (data == null) {
                                reply(425, "Cannot open data connection")
                            } else {
                                data.use { ds ->
                                    val out = BufferedWriter(OutputStreamWriter(ds.getOutputStream(), Charsets.UTF_8))
                                    val children = (if (dir.isDirectory) dir.listFiles()?.toList() else listOf(dir)) ?: emptyList()
                                    if (cmd == "MLSD") {
                                        out.write(
                                            FtpProtocol.formatMlsEntryForFile(
                                                file = dir,
                                                displayName = ".",
                                                readOnly = config.readOnly,
                                                enabledFacts = enabledMlstFacts,
                                                typeOverride = "cdir"
                                            ) + "\r\n"
                                        )
                                        val parent = dir.parentFile?.canonicalFile
                                        if (parent != null && isWithinRoot(rootDir, parent)) {
                                            out.write(
                                                FtpProtocol.formatMlsEntryForFile(
                                                    file = parent,
                                                    displayName = "..",
                                                    readOnly = config.readOnly,
                                                    enabledFacts = enabledMlstFacts,
                                                    typeOverride = "pdir"
                                                ) + "\r\n"
                                            )
                                        }
                                    }
                                    for (f in children.sortedBy { it.name.lowercase(Locale.ROOT) }) {
                                        val entryLine = when (cmd) {
                                            "NLST" -> f.name
                                            "MLSD" -> FtpProtocol.formatMlsEntryForFile(
                                                file = f,
                                                displayName = f.name,
                                                readOnly = config.readOnly,
                                                enabledFacts = enabledMlstFacts
                                            )
                                            else -> formatUnixListLine(f)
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
                        if (target == null || !target.isFile) {
                            reply(550, "File not found")
                        } else {
                            reply(150, "Opening binary data connection")
                            val data = openDataSocket()
                            if (data == null) {
                                reply(425, "Cannot open data connection")
                            } else {
                                appendLog(remoteIp, "DOWNLOAD ${target.name} (${target.length()} B)", tlsState = tlsTag())
                                data.use { ds ->
                                    val out = ds.getOutputStream()
                                    if (restartOffset > 0L) {
                                        RandomAccessFile(target, "r").use { raf ->
                                            raf.seek(restartOffset.coerceAtMost(target.length()))
                                            val buf = ByteArray(64 * 1024)
                                            while (true) {
                                                val r = raf.read(buf)
                                                if (r <= 0) break
                                                out.write(buf, 0, r)
                                            }
                                        }
                                        restartOffset = 0L
                                    } else {
                                        FileInputStream(target).use { it.copyTo(out, 64 * 1024) }
                                    }
                                    out.flush()
                                }
                                reply(226, "Transfer complete")
                            }
                        }
                    }

                    "STOR", "APPE" -> {
                        if (config.readOnly) {
                            reply(550, "Server is in read-only mode")
                        } else {
                            val target = resolveSafe(rootDir, currentRelPath, arg)
                            if (target == null) {
                                reply(550, "Invalid path")
                            } else {
                                reply(150, "Ok to send data")
                                val data = openDataSocket()
                                if (data == null) {
                                    reply(425, "Cannot open data connection")
                                } else {
                                    target.parentFile?.mkdirs()
                                    data.use { ds ->
                                        if (cmd == "STOR" && restartOffset > 0L) {
                                            RandomAccessFile(target, "rw").use { raf ->
                                                raf.seek(restartOffset)
                                                val buf = ByteArray(64 * 1024)
                                                val input = ds.getInputStream()
                                                while (true) {
                                                    val r = input.read(buf)
                                                    if (r <= 0) break
                                                    raf.write(buf, 0, r)
                                                }
                                                raf.setLength(raf.filePointer)
                                            }
                                            restartOffset = 0L
                                        } else {
                                            FileOutputStream(target, cmd == "APPE").use { out ->
                                                ds.getInputStream().copyTo(out, 64 * 1024)
                                            }
                                        }
                                    }
                                    appendLog(remoteIp, "UPLOAD ${target.name} (${target.length()} B)", tlsState = tlsTag())
                                    reply(226, "Transfer complete")
                                }
                            }
                        }
                    }

                    "MKD", "XMKD" -> {
                        val t = if (config.readOnly) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.mkdirs()) {
                            appendLog(remoteIp, "MKDIR ${t.name}", tlsState = tlsTag())
                            reply(257, "\"${toVirtualPath(rootDir, t)}\" created")
                        } else {
                            reply(550, "Could not create directory")
                        }
                    }

                    "RMD", "XRMD", "DELE" -> {
                        val t = if (config.readOnly) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (t != null && t.exists() && t != rootDir && t.deleteRecursively()) {
                            appendLog(remoteIp, "DELETE ${t.name}", tlsState = tlsTag())
                            reply(250, "Deleted")
                        } else {
                            reply(550, "Delete failed")
                        }
                    }

                    "RNFR" -> {
                        val src = if (config.readOnly) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (src != null && src.exists()) {
                            renameFrom = src
                            reply(350, "Ready for RNTO")
                        } else {
                            reply(550, "Source not found")
                        }
                    }

                    "RNTO" -> {
                        val src = renameFrom
                        renameFrom = null
                        val dst = if (config.readOnly || src == null) null else resolveSafe(rootDir, currentRelPath, arg)
                        if (src != null && dst != null && src.renameTo(dst)) {
                            appendLog(remoteIp, "RENAME ${src.name} -> ${dst.name}", tlsState = tlsTag())
                            reply(250, "Renamed")
                        } else {
                            reply(550, "Rename failed")
                        }
                    }

                    "QUIT" -> {
                        reply(221, "Goodbye")
                        break
                    }

                    else -> reply(502, "Command '$cmd' not implemented")
                }
            }
        } catch (e: Exception) {
            appendLog(remoteIp, "Session closed: ${e.message ?: "disconnected"}", tlsState = tlsTag())
        } finally {
            runCatching { passiveServer?.close() }
            openClientSockets.remove(controlSocket)
            runCatching { controlSocket.close() }
            _state.update { it.copy(activeConnections = activeClients.decrementAndGet().coerceAtLeast(0)) }
        }
    }

    private fun formatUnixListLine(f: File): String {
        val now = System.currentTimeMillis()
        val sixMonthsMs = 180L * 24L * 3600_000L
        val pattern = if (kotlin.math.abs(now - f.lastModified()) > sixMonthsMs) "MMM dd  yyyy" else "MMM dd HH:mm"
        val dateFmt = SimpleDateFormat(pattern, Locale.US)
        val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
        val sizeStr = (if (f.isDirectory) 0L else f.length()).toString().padStart(10)
        return "$perms 1 owner group $sizeStr ${dateFmt.format(Date(f.lastModified()))} ${f.name}"
    }

    private fun isWithinRoot(root: File, candidate: File): Boolean {
        val rootPath = root.canonicalPath
        val candPath = candidate.canonicalPath
        return candPath == rootPath || candPath.startsWith(rootPath + File.separator)
    }

    private fun resolveSafe(root: File, currentVirtual: String, pathArg: String): File? {
        val combined = when {
            pathArg.isBlank() || pathArg == "." -> currentVirtual
            pathArg.startsWith("/") -> pathArg
            else -> if (currentVirtual == "/") "/$pathArg" else "$currentVirtual/$pathArg"
        }
        val candidate = File(root, combined.trimStart('/')).canonicalFile
        return if (isWithinRoot(root, candidate)) candidate else null
    }

    private fun toVirtualPath(root: File, file: File): String {
        val rel = file.canonicalPath.removePrefix(root.canonicalPath).replace('\\', '/')
        return if (rel.isEmpty()) "/" else if (rel.startsWith("/")) rel else "/$rel"
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun appendLog(client: String, message: String, isError: Boolean = false, tlsState: String = "") {
        val entry = ServerLogEntry(clientAddress = client, message = message, isError = isError, tlsState = tlsState)
        _state.update { cur -> cur.copy(logs = (listOf(entry) + cur.logs).take(200)) }
    }

    companion object {
        fun resolveLocalIpAddress(): String = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
