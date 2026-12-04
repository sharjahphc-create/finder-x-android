package com.finderx.app.data.model

enum class NetworkProtocol(val label: String, val defaultPort: Int) {
    FTP("FTP", 21), FTPS("FTPS", 990), SFTP("SFTP", 22), SMB("SMB / CIFS", 445), WEBDAV("WebDAV", 8080)
}

data class SavedServer(
    val id: String, val displayName: String, val protocol: NetworkProtocol, val host: String,
    val port: Int, val username: String, val password: String, val basePath: String = "/",
    val smbDomain: String = "", val useHttps: Boolean = false
)

data class FtpServerConfig(
    val port: Int = 2121,
    val username: String = "finderx",
    val password: String = "finderx",
    val allowAnonymous: Boolean = false,
    val readOnly: Boolean = false,
    val rootPath: String = "",
    val enableExplicitFtps: Boolean = false,
    val requireTls: Boolean = false,
    val passivePortStart: Int = 50000,
    val passivePortEnd: Int = 50100,
    val maxConnections: Int = 5,
    val idleTimeoutSeconds: Int = 300,
    val ipAllowList: String = ""
)

data class WebFsServerConfig(
    val port: Int = 8080, val requireAuth: Boolean = false, val username: String = "finderx",
    val password: String = "finderx", val readOnly: Boolean = false, val rootPath: String = ""
)

data class ServerLogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val clientAddress: String,
    val message: String,
    val isError: Boolean = false,
    val tlsState: String = ""
)

data class ServerRuntimeState(
    val isRunning: Boolean = false,
    val addressUrl: String = "",
    val webDavUrl: String = "",
    val activeConnections: Int = 0,
    val logs: List<ServerLogEntry> = emptyList(),
    val errorMessage: String? = null,
    val ftpsEnabled: Boolean = false,
    val tlsRequired: Boolean = false,
    val tlsCertFingerprintSha256: String = "",
    val passivePortRange: String = "",
    val maxConnections: Int = 5
)

enum class ApkInstallStatus(val label: String) {
    WAITING_CONFIRMATION("Waiting on TV"),
    INSTALLING("Installing"),
    INSTALLED("Installed"),
    FAILED("Failed"),
    USER_CANCELLED("User cancelled")
}

data class PairedDevice(
    val id: String,
    val displayName: String,
    val lastIp: String,
    val lastPort: Int,
    val isTv: Boolean,
    val sharedSecretBase64: String,
    val pairedAtMs: Long = System.currentTimeMillis(),
    val lastSeenMs: Long = System.currentTimeMillis(),
    val trustForApkInstalls: Boolean = false
)
