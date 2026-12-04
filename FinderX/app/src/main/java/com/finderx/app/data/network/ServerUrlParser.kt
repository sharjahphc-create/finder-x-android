package com.finderx.app.data.network

import com.finderx.app.data.model.NetworkProtocol
import java.net.URLDecoder
import java.util.Locale

data class ParsedServer(
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
    val basePath: String = "/",
    val useHttps: Boolean = false,
    val displayName: String = host
)

fun isLocalOrPrivateAddress(host: String): Boolean {
    val clean = host.trim().lowercase(Locale.ROOT).removePrefix("[").removeSuffix("]")
    if (clean == "localhost" || clean == "127.0.0.1" || clean == "::1" || clean.endsWith(".local")) {
        return true
    }
    if (clean.startsWith("10.") || clean.startsWith("192.168.") || clean.startsWith("169.254.")) {
        return true
    }
    if (clean.startsWith("172.")) {
        val parts = clean.split('.')
        if (parts.size >= 2) {
            val second = parts[1].toIntOrNull()
            if (second != null && second in 16..31) return true
        }
    }
    return false
}

fun parseServerUrl(raw: String): Result<ParsedServer> = runCatching {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
        throw IllegalArgumentException("Server URL is empty")
    }

    val schemeSep = trimmed.indexOf("://")
    if (schemeSep <= 0) {
        throw IllegalArgumentException("Invalid URL: missing '://' scheme separator")
    }

    val scheme = trimmed.substring(0, schemeSep).lowercase(Locale.ROOT)
    val (protocol, useHttps) = when (scheme) {
        "ftp" -> NetworkProtocol.FTP to false
        "ftps", "ftpes" -> NetworkProtocol.FTPS to false
        "sftp" -> NetworkProtocol.SFTP to false
        "smb" -> NetworkProtocol.SMB to false
        "http" -> NetworkProtocol.WEBDAV to false
        "https" -> NetworkProtocol.WEBDAV to true
        else -> throw IllegalArgumentException("Unsupported scheme: $scheme")
    }

    val remainder = trimmed.substring(schemeSep + 3)
    val cleanRemainder = remainder.substringBefore('#').substringBefore('?')
    if (cleanRemainder.isEmpty()) {
        throw IllegalArgumentException("URL has no host")
    }

    // Split authority and path
    val pathStart = cleanRemainder.indexOf('/')
    val authority = if (pathStart >= 0) cleanRemainder.substring(0, pathStart) else cleanRemainder
    val rawPath = if (pathStart >= 0) cleanRemainder.substring(pathStart) else ""

    if (authority.isBlank()) {
        throw IllegalArgumentException("Host is empty")
    }

    // Parse user:password@host:port
    val atIdx = authority.lastIndexOf('@')
    val (userInfo, hostPort) = if (atIdx >= 0) {
        authority.substring(0, atIdx) to authority.substring(atIdx + 1)
    } else {
        null to authority
    }

    var username = ""
    var password = ""
    if (userInfo != null) {
        val colonIdx = userInfo.indexOf(':')
        if (colonIdx >= 0) {
            username = userInfo.substring(0, colonIdx)
            password = userInfo.substring(colonIdx + 1)
        } else {
            username = userInfo
        }
        username = runCatching { URLDecoder.decode(username, "UTF-8") }.getOrDefault(username)
        password = runCatching { URLDecoder.decode(password, "UTF-8") }.getOrDefault(password)
    }

    val host: String
    val port: Int

    if (hostPort.startsWith("[")) {
        // IPv6 address literal [::1]:port
        val closing = hostPort.indexOf(']')
        if (closing < 0) {
            throw IllegalArgumentException("Unclosed IPv6 bracket in host: $hostPort")
        }
        host = hostPort.substring(1, closing)
        val afterIpv6 = hostPort.substring(closing + 1)
        if (afterIpv6.startsWith(":")) {
            val portStr = afterIpv6.substring(1)
            val p = portStr.toIntOrNull() ?: throw IllegalArgumentException("Invalid port: $portStr")
            if (p !in 1..65535) throw IllegalArgumentException("Port $p is out of range 1..65535")
            port = p
        } else if (afterIpv6.isEmpty()) {
            port = protocol.defaultPort
        } else {
            throw IllegalArgumentException("Invalid host/port format: $hostPort")
        }
    } else {
        val colonIdx = hostPort.lastIndexOf(':')
        if (colonIdx >= 0) {
            host = hostPort.substring(0, colonIdx)
            val portStr = hostPort.substring(colonIdx + 1)
            val p = portStr.toIntOrNull() ?: throw IllegalArgumentException("Invalid port: $portStr")
            if (p !in 1..65535) throw IllegalArgumentException("Port $p is out of range 1..65535")
            port = p
        } else {
            host = hostPort
            port = protocol.defaultPort
        }
    }

    if (host.isBlank()) {
        throw IllegalArgumentException("Host is empty")
    }

    val basePath = when (protocol) {
        NetworkProtocol.WEBDAV -> {
            if (rawPath.isBlank() || rawPath == "/") "/dav/"
            else if (!rawPath.startsWith("/")) "/$rawPath"
            else rawPath
        }
        NetworkProtocol.SMB -> {
            if (rawPath.isBlank() || rawPath == "/") "/"
            else {
                val firstSegment = rawPath.trim('/').substringBefore('/')
                if (firstSegment.isNotBlank()) "/$firstSegment" else "/"
            }
        }
        else -> {
            if (rawPath.isBlank()) "/"
            else if (!rawPath.startsWith("/")) "/$rawPath"
            else rawPath
        }
    }

    ParsedServer(
        protocol = protocol,
        host = host,
        port = port,
        username = username,
        password = password,
        basePath = basePath,
        useHttps = useHttps,
        displayName = host
    )
}
