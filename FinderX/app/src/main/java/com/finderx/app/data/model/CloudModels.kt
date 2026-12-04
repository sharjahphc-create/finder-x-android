package com.finderx.app.data.model

enum class CloudProviderType(
    val id: String,
    val displayName: String,
    val description: String,
    val authEndpoint: String,
    val tokenEndpoint: String,
    val redirectUri: String,
    val scopes: List<String>,
    val rootFolderId: String
) {
    GOOGLE_DRIVE(
        id = "google",
        displayName = "Google Drive",
        description = "Browse, upload, and download Google Drive folders via OAuth 2.0 PKCE",
        authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth",
        tokenEndpoint = "https://oauth2.googleapis.com/token",
        redirectUri = "com.finderx.app:/oauth/google",
        scopes = listOf(
            "https://www.googleapis.com/auth/drive",
            "https://www.googleapis.com/auth/userinfo.email",
            "https://www.googleapis.com/auth/userinfo.profile"
        ),
        rootFolderId = "root"
    ),
    DROPBOX(
        id = "dropbox",
        displayName = "Dropbox",
        description = "Browse, upload, and download Dropbox files via OAuth 2.0 PKCE",
        authEndpoint = "https://www.dropbox.com/oauth2/authorize",
        tokenEndpoint = "https://api.dropboxapi.com/oauth2/token",
        redirectUri = "com.finderx.app://oauth/dropbox",
        scopes = listOf(
            "account_info.read",
            "files.metadata.read",
            "files.metadata.write",
            "files.content.read",
            "files.content.write"
        ),
        rootFolderId = ""
    ),
    ONEDRIVE(
        id = "onedrive",
        displayName = "OneDrive",
        description = "Browse, upload, and download OneDrive files via Microsoft Graph PKCE",
        authEndpoint = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
        tokenEndpoint = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
        redirectUri = "com.finderx.app://oauth/onedrive",
        scopes = listOf(
            "offline_access",
            "User.Read",
            "Files.ReadWrite"
        ),
        rootFolderId = "root"
    );

    companion object {
        fun fromId(id: String): CloudProviderType? =
            entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }
}

data class CloudAccount(
    val id: String,
    val provider: CloudProviderType,
    val displayName: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val usedBytes: Long = -1L,
    val totalBytes: Long = -1L,
    val connectedAtMs: Long = System.currentTimeMillis()
) {
    fun isTokenExpiringSoon(nowMs: Long = System.currentTimeMillis(), skewMs: Long = 120_000L): Boolean =
        expiresAtEpochMs > 0L && nowMs + skewMs >= expiresAtEpochMs
}

data class CloudAccountProfile(
    val displayName: String,
    val email: String,
    val usedBytes: Long = -1L,
    val totalBytes: Long = -1L
)

data class CloudNode(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val mimeType: String = "*/*",
    val parentId: String = "",
    val pathDisplay: String = "/"
)

data class CloudAuthSession(
    val provider: CloudProviderType,
    val state: String,
    val codeVerifier: String,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis(), ttlMs: Long = 10L * 60L * 1000L): Boolean =
        nowMs - createdAtMs > ttlMs
}

data class CloudAuthCallback(
    val provider: CloudProviderType,
    val code: String?,
    val state: String?,
    val error: String?,
    val errorDescription: String?
)

data class CloudUriRef(
    val accountId: String,
    val nodeId: String,
    val displayPath: String
)

data class CloudBreadcrumbEntry(
    val folderId: String,
    val label: String,
    val displayPath: String
)
