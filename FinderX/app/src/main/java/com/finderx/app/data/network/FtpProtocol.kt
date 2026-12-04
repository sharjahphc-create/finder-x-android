package com.finderx.app.data.network

import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-JVM FTP / Explicit FTPS protocol helpers (RFC 959, RFC 2428, RFC 3659, RFC 4217).
 * Kept free of Android framework dependencies so every parser, formatter, and network rule
 * is directly verifiable under JUnit on JVM.
 */
object FtpProtocol {

    const val DEFAULT_PASSIVE_PORT_START = 50000
    const val DEFAULT_PASSIVE_PORT_END = 50100
    const val DEFAULT_MAX_CONNECTIONS = 5
    const val DEFAULT_IDLE_TIMEOUT_SEC = 300

    val SUPPORTED_MLST_FACTS: List<String> = listOf("type", "size", "modify", "perm", "unix.mode")

    data class ParsedCommand(
        val command: String,
        val argument: String
    )

    data class ActiveEndpoint(
        val host: String,
        val port: Int,
        val protocolFamily: Int // 1 = IPv4, 2 = IPv6
    )

    data class MfmtRequest(
        val timestampMillis: Long,
        val formattedTimestamp: String,
        val path: String
    )

    data class SiteChmodRequest(
        val mode: String,
        val path: String
    )

    data class PassivePortRange(
        val start: Int,
        val end: Int
    ) {
        val count: Int get() = (end - start + 1).coerceAtLeast(1)
    }

    fun parseCommand(rawLine: String): ParsedCommand? {
        // Ignore leading whitespace too, otherwise "  mfmt <time> <path>" has its first space at index 0
        // and the whole line is wrongly treated as one command with no argument.
        val line = rawLine.trimEnd('\r', '\n').trimStart()
        if (line.isBlank()) return null
        val sp = line.indexOf(' ')
        return if (sp > 0) {
            ParsedCommand(
                command = line.substring(0, sp).trim().uppercase(Locale.ROOT),
                argument = line.substring(sp + 1).trimStart()
            )
        } else {
            ParsedCommand(command = line.trim().uppercase(Locale.ROOT), argument = "")
        }
    }

    /**
     * Parses RFC 959 PORT h1,h2,h3,h4,p1,p2.
     */
    fun parsePortArg(arg: String): ActiveEndpoint? {
        val parts = arg.trim().split(',')
        if (parts.size != 6) return null
        val nums = parts.map { it.trim().toIntOrNull() ?: return null }
        if (nums.any { it !in 0..255 }) return null
        val port = nums[4] * 256 + nums[5]
        if (port !in 1..65535) return null
        val host = "${nums[0]}.${nums[1]}.${nums[2]}.${nums[3]}"
        return ActiveEndpoint(host = host, port = port, protocolFamily = 1)
    }

    /**
     * Formats RFC 959 PASV 227 response body.
     */
    fun formatPasvReply(ipv4: String, port: Int): String {
        val safeIp = if (ipv4.count { it == '.' } == 3) ipv4 else "127.0.0.1"
        val p1 = (port ushr 8) and 0xFF
        val p2 = port and 0xFF
        return "Entering Passive Mode (${safeIp.replace('.', ',')},$p1,$p2)"
    }

    /**
     * Formats RFC 2428 EPSV 229 response body: Entering Extended Passive Mode (|||port|)
     */
    fun formatEpsvReply(port: Int): String = "Entering Extended Passive Mode (|||$port|)"

    /**
     * Validates an optional EPSV argument: empty, "ALL", "1" (IPv4), or "2" (IPv6).
     */
    fun isValidEpsvArg(arg: String): Boolean {
        val trimmed = arg.trim()
        return trimmed.isEmpty() || trimmed.equals("ALL", ignoreCase = true) || trimmed == "1" || trimmed == "2"
    }

    /**
     * Parses RFC 2428 EPRT <d><net-prt><d><net-addr><d><tcp-port><d>, e.g.:
     *   EPRT |1|192.168.1.50|51234|
     *   EPRT |2|::1|51234|
     */
    fun parseEprtArg(arg: String): ActiveEndpoint? {
        val trimmed = arg.trim()
        if (trimmed.length < 7) return null
        val delim = trimmed[0]
        if (delim.code !in 33..126) return null
        if (!trimmed.endsWith(delim)) return null
        val inner = trimmed.substring(1, trimmed.length - 1)
        val tokens = inner.split(delim)
        if (tokens.size != 3) return null
        val family = tokens[0].toIntOrNull() ?: return null
        if (family != 1 && family != 2) return null
        val host = tokens[1].trim()
        if (host.isEmpty()) return null
        if (family == 1 && !isValidIpv4Literal(host)) return null
        if (family == 2 && !host.contains(':')) return null
        val port = tokens[2].toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return ActiveEndpoint(host = host, port = port, protocolFamily = family)
    }

    /**
     * Parses RFC draft MFMT YYYYMMDDHHMMSS <pathname> (optional fractional seconds stripped).
     */
    fun parseMfmtArg(arg: String): MfmtRequest? {
        val trimmed = arg.trim()
        val sp = trimmed.indexOf(' ')
        if (sp <= 0) return null
        val timeValRaw = trimmed.substring(0, sp).trim()
        val path = trimmed.substring(sp + 1).trim()
        if (path.isEmpty()) return null

        val baseTime = timeValRaw.substringBefore('.')
        if (baseTime.length != 14 || !baseTime.all { it.isDigit() }) return null

        val parsedMs = parseUtcTimestamp(baseTime) ?: return null
        return MfmtRequest(
            timestampMillis = parsedMs,
            formattedTimestamp = baseTime,
            path = path
        )
    }

    fun parseUtcTimestamp(yyyyMMddHHmmss: String): Long? {
        if (yyyyMMddHHmmss.length != 14 || !yyyyMMddHHmmss.all { it.isDigit() }) return null
        return runCatching {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            fmt.parse(yyyyMMddHHmmss)?.time
        }.getOrNull()
    }

    fun formatUtcTimestamp(millis: Long): String {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(millis))
    }

    /**
     * Parses `SITE CHMOD <octal-mode> <path>`.
     */
    fun parseSiteChmodArg(siteArg: String): SiteChmodRequest? {
        val trimmed = siteArg.trim()
        val parts = trimmed.split(Regex("\\s+"), limit = 3)
        if (parts.size < 3) return null
        if (!parts[0].equals("CHMOD", ignoreCase = true)) return null
        val mode = parts[1]
        val path = parts[2].trim()
        if (!mode.matches(Regex("^[0-7]{3,4}$")) || path.isEmpty()) return null
        return SiteChmodRequest(mode = mode, path = path)
    }

    /**
     * Strips leading Unix-style option flags from LIST/NLST (e.g. `LIST -la /Movies` -> `/Movies`,
     * `LIST -a` -> `.`, `LIST -la -- -weird-name` -> `-weird-name`).
     */
    fun extractListPathArg(arg: String): String {
        var remaining = arg.trim()
        while (remaining.startsWith("-")) {
            if (remaining == "--") return "."
            if (remaining.startsWith("-- ")) return remaining.substring(3).trim().ifEmpty { "." }
            val sp = remaining.indexOf(' ')
            if (sp < 0) return "."
            val flagToken = remaining.substring(0, sp)
            if (flagToken.length > 1 && flagToken.substring(1).all { it.isLetter() }) {
                remaining = remaining.substring(sp + 1).trimStart()
            } else {
                break
            }
        }
        return remaining.ifEmpty { "." }
    }

    /**
     * Parses `OPTS MLST type;size;modify;perm;` into a normalized subset of supported facts.
     */
    fun parseOptsMlstFacts(factsArg: String): Set<String> {
        if (factsArg.isBlank()) return emptySet()
        return factsArg.split(';')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it in SUPPORTED_MLST_FACTS }
            .toSet()
    }

    /**
     * Formats an RFC 3659 MLSD/MLST entry line (without trailing CRLF).
     */
    fun formatMlsEntry(
        displayName: String,
        isDirectory: Boolean,
        sizeBytes: Long,
        lastModifiedMs: Long,
        readOnly: Boolean,
        enabledFacts: Set<String> = SUPPORTED_MLST_FACTS.toSet(),
        typeOverride: String? = null
    ): String {
        val facts = StringBuilder()
        if ("type" in enabledFacts) {
            val typeVal = typeOverride ?: if (isDirectory) "dir" else "file"
            facts.append("type=").append(typeVal).append(';')
        }
        if ("size" in enabledFacts) {
            facts.append("size=").append(if (isDirectory) 0L else sizeBytes.coerceAtLeast(0L)).append(';')
        }
        if ("modify" in enabledFacts) {
            facts.append("modify=").append(formatUtcTimestamp(lastModifiedMs)).append(';')
        }
        if ("perm" in enabledFacts) {
            val perm = when {
                isDirectory && readOnly -> "el"
                isDirectory -> "cdeflmp"
                readOnly -> "r"
                else -> "adfrw"
            }
            facts.append("perm=").append(perm).append(';')
        }
        if ("unix.mode" in enabledFacts) {
            facts.append("UNIX.mode=").append(if (isDirectory) "0755" else "0644").append(';')
        }
        return "$facts $displayName"
    }

    fun formatMlsEntryForFile(
        file: File,
        displayName: String = file.name,
        readOnly: Boolean,
        enabledFacts: Set<String> = SUPPORTED_MLST_FACTS.toSet(),
        typeOverride: String? = null
    ): String = formatMlsEntry(
        displayName = displayName,
        isDirectory = file.isDirectory,
        sizeBytes = if (file.isDirectory) 0L else file.length(),
        lastModifiedMs = file.lastModified(),
        readOnly = readOnly,
        enabledFacts = enabledFacts,
        typeOverride = typeOverride
    )

    /**
     * Builds the RFC 2389 FEAT response payload matching enabled capabilities.
     */
    fun buildFeatResponse(ftpsEnabled: Boolean, enabledMlstFacts: Set<String> = SUPPORTED_MLST_FACTS.toSet()): String {
        val mlstFactSpec = SUPPORTED_MLST_FACTS.joinToString("") { fact ->
            val label = if (fact == "unix.mode") "UNIX.mode" else fact
            val star = if (fact in enabledMlstFacts) "*" else ""
            "$label$star;"
        }
        return buildString {
            append("211-Features:\r\n")
            if (ftpsEnabled) {
                append(" AUTH TLS\r\n")
                append(" AUTH SSL\r\n")
                append(" PBSZ\r\n")
                append(" PROT\r\n")
            }
            append(" UTF8\r\n")
            append(" SIZE\r\n")
            append(" MDTM\r\n")
            append(" MFMT\r\n")
            append(" REST STREAM\r\n")
            append(" MLST ").append(mlstFactSpec).append("\r\n")
            append(" MLSD\r\n")
            append(" PASV\r\n")
            append(" EPSV\r\n")
            append(" EPRT\r\n")
            append(" TVFS\r\n")
            append(" CLNT\r\n")
            append("211 End\r\n")
        }
    }

    /**
     * Sanitizes and normalizes the passive port range.
     */
    fun normalizePassivePortRange(startPort: Int, endPort: Int): PassivePortRange {
        val clampedStart = startPort.coerceIn(1024, 65535)
        val clampedEnd = endPort.coerceIn(1024, 65535)
        return if (clampedStart <= clampedEnd) {
            PassivePortRange(clampedStart, clampedEnd)
        } else {
            PassivePortRange(clampedEnd, clampedStart)
        }
    }

    /**
     * Evaluates whether [remoteIp] is permitted by [allowListRaw].
     * Empty/blank allow-list permits all clients.
     * Supports comma/semicolon/whitespace-separated entries:
     *   - Exact IPv4 or IPv6 (e.g. `192.168.1.20`, `::1`)
     *   - Wildcard IPv4 (e.g. `192.168.1.*`, `10.0.*.*`)
     *   - IPv4 CIDR (e.g. `192.168.1.0/24`, `10.0.0.0/8`)
     *   - `*` or `any` to explicitly permit all
     */
    fun isIpAllowed(remoteIp: String, allowListRaw: String): Boolean {
        val rules = parseAllowListRules(allowListRaw)
        if (rules.isEmpty()) return true
        val normalizedRemote = normalizeIp(remoteIp)
        if (normalizedRemote.isEmpty()) return false
        return rules.any { rule -> matchesIpRule(normalizedRemote, rule) }
    }

    fun parseAllowListRules(allowListRaw: String): List<String> =
        allowListRaw.split(',', ';', '\n', '\r', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun normalizeIp(raw: String): String {
        val stripped = raw.trim().substringBefore('%')
        // Handle IPv4-mapped IPv6 addresses such as ::ffff:192.168.1.10
        return if (stripped.startsWith("::ffff:", ignoreCase = true)) {
            stripped.substring(7)
        } else {
            stripped
        }
    }

    private fun matchesIpRule(remoteIp: String, rawRule: String): Boolean {
        val rule = normalizeIp(rawRule)
        if (rule == "*" || rule.equals("any", ignoreCase = true)) return true
        if (rule.equals(remoteIp, ignoreCase = true)) return true

        // IPv4 CIDR rule (e.g. 192.168.1.0/24)
        if (rule.contains('/')) {
            val slash = rule.indexOf('/')
            val networkPart = rule.substring(0, slash)
            val prefixLen = rule.substring(slash + 1).toIntOrNull() ?: return false
            if (prefixLen !in 0..32) return false
            val remoteInt = ipv4ToInt(remoteIp) ?: return false
            val networkInt = ipv4ToInt(networkPart) ?: return false
            val mask = if (prefixLen == 0) 0 else (-1 shl (32 - prefixLen))
            return (remoteInt and mask) == (networkInt and mask)
        }

        // IPv4 wildcard rule (e.g. 192.168.1.* or 10.*.*.*)
        if (rule.contains('*')) {
            val ruleOctets = rule.split('.')
            val remoteOctets = remoteIp.split('.')
            if (ruleOctets.size != 4 || remoteOctets.size != 4) return false
            return ruleOctets.indices.all { idx ->
                val r = ruleOctets[idx]
                r == "*" || r == remoteOctets[idx]
            }
        }

        // Fallback canonical InetAddress equality (handles compressed IPv6 forms like 0:0:0:0:0:0:0:1 vs ::1)
        return runCatching {
            val a = InetAddress.getByName(remoteIp)
            val b = InetAddress.getByName(rule)
            a.address.contentEquals(b.address)
        }.getOrDefault(false)
    }

    private fun isValidIpv4Literal(ip: String): Boolean = ipv4ToInt(ip) != null

    private fun ipv4ToInt(ip: String): Int? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        var acc = 0
        for (p in parts) {
            if (p.isEmpty() || p.length > 3 || !p.all { it.isDigit() }) return null
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            acc = (acc shl 8) or v
        }
        return acc
    }

    fun ipv4BytesOrNull(ip: String): ByteArray? {
        val intVal = ipv4ToInt(ip) ?: return null
        return byteArrayOf(
            ((intVal ushr 24) and 0xFF).toByte(),
            ((intVal ushr 16) and 0xFF).toByte(),
            ((intVal ushr 8) and 0xFF).toByte(),
            (intVal and 0xFF).toByte()
        )
    }

    fun isIpv4(address: InetAddress?): Boolean = address is Inet4Address
}
