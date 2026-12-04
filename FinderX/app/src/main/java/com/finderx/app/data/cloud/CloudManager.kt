package com.finderx.app.data.cloud

import com.finderx.app.BuildConfig
import com.finderx.app.data.model.CloudAccount
import com.finderx.app.data.model.CloudAuthSession
import com.finderx.app.data.model.CloudNode
import com.finderx.app.data.model.CloudProviderType
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.preferences.SecureCredentialStore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class CloudManager(
    private val credentialStore: SecureCredentialStore,
    googleDriveClientId: String = BuildConfig.GOOGLE_DRIVE_CLIENT_ID,
    dropboxClientId: String = BuildConfig.DROPBOX_CLIENT_ID,
    oneDriveClientId: String = BuildConfig.ONEDRIVE_CLIENT_ID
) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val providers: Map<CloudProviderType, CloudProvider> = mapOf(
        CloudProviderType.GOOGLE_DRIVE to GoogleDriveProvider(googleDriveClientId.trim(), httpClient),
        CloudProviderType.DROPBOX to DropboxProvider(dropboxClientId.trim(), httpClient),
        CloudProviderType.ONEDRIVE to OneDriveProvider(oneDriveClientId.trim(), httpClient)
    )

    private val pendingAuthSession = AtomicReference<CloudAuthSession?>(null)
    private val refreshMutex = Mutex()

    val accounts: StateFlow<List<CloudAccount>> = credentialStore.cloudAccounts

    val configuredProviders: List<CloudProviderType> =
        CloudOAuthHelper.configuredProviders(googleDriveClientId, dropboxClientId, oneDriveClientId)

    fun isProviderConfigured(type: CloudProviderType): Boolean =
        providers[type]?.isConfigured == true

    fun getAccount(accountId: String): CloudAccount? =
        credentialStore.getCloudAccount(accountId)

    fun beginAuthorization(type: CloudProviderType): Result<String> = runCatching {
        val provider = providers[type] ?: error("Unsupported cloud provider")
        require(provider.isConfigured) { "${type.displayName} OAuth client ID is not configured in this build" }

        val verifier = CloudOAuthHelper.generateCodeVerifier()
        val challenge = CloudOAuthHelper.computeCodeChallengeS256(verifier)
        val state = CloudOAuthHelper.generateStateToken()

        pendingAuthSession.set(
            CloudAuthSession(
                provider = type,
                state = state,
                codeVerifier = verifier
            )
        )

        CloudOAuthHelper.buildAuthorizationUrl(
            provider = type,
            clientId = provider.clientId,
            codeChallenge = challenge,
            state = state
        )
    }

    suspend fun handleAuthRedirect(uriString: String): Result<CloudAccount> {
        val callback = CloudOAuthHelper.parseRedirectUri(uriString)
            ?: return Result.failure(IllegalArgumentException("Unrecognized OAuth callback URI"))

        val session = pendingAuthSession.getAndSet(null)
            ?: return Result.failure(IllegalStateException("No active cloud sign-in request"))

        if (session.isExpired()) {
            return Result.failure(IllegalStateException("Sign-in session expired — please try again"))
        }
        if (session.provider != callback.provider) {
            return Result.failure(SecurityException("OAuth provider mismatch"))
        }
        if (!CloudOAuthHelper.isConstantTimeEqual(session.state, callback.state)) {
            return Result.failure(SecurityException("OAuth state verification failed"))
        }
        if (!callback.error.isNullOrBlank()) {
            val detail = callback.errorDescription ?: callback.error
            return Result.failure(IllegalStateException("Sign-in cancelled or denied: $detail"))
        }
        val code = callback.code
            ?: return Result.failure(IllegalStateException("Authorization code missing in callback"))

        val provider = providers[callback.provider]
            ?: return Result.failure(IllegalStateException("Cloud provider unavailable"))

        return provider.exchangeAuthCode(code, session.codeVerifier).onSuccess { account ->
            credentialStore.saveCloudAccount(account)
        }
    }

    fun disconnectAccount(accountId: String) {
        credentialStore.removeCloudAccount(accountId)
    }

    suspend fun listDirectory(
        accountId: String,
        folderId: String,
        displayPath: String = "/"
    ): Result<List<FileItem>> {
        val normalizedDisplay = CloudOAuthHelper.normalizeDisplayPath(displayPath)
        return withValidAccount(accountId) { provider, account ->
            provider.listChildren(account, folderId, normalizedDisplay).map { nodes ->
                nodes.map { node -> nodeToFileItem(account.id, node) }
            }
        }
    }

    suspend fun createFolder(
        accountId: String,
        parentFolderId: String,
        name: String
    ): Result<CloudNode> = withValidAccount(accountId) { provider, account ->
        provider.createFolder(account, parentFolderId, name)
    }

    suspend fun renameItem(
        accountId: String,
        itemId: String,
        newName: String
    ): Result<CloudNode> = withValidAccount(accountId) { provider, account ->
        provider.renameItem(account, itemId, newName)
    }

    suspend fun deleteItem(
        accountId: String,
        itemId: String
    ): Result<Unit> = withValidAccount(accountId) { provider, account ->
        provider.deleteItem(account, itemId)
    }

    suspend fun downloadFile(
        accountId: String,
        itemId: String,
        targetFile: File,
        onBytesProgress: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        waitWhilePaused: suspend () -> Unit = {}
    ): Result<File> = withValidAccount(accountId) { provider, account ->
        provider.downloadFile(account, itemId, targetFile, onBytesProgress, isCancelled, waitWhilePaused)
    }

    suspend fun uploadFile(
        accountId: String,
        parentFolderId: String,
        localFile: File,
        remoteName: String = localFile.name,
        onBytesProgress: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        waitWhilePaused: suspend () -> Unit = {}
    ): Result<CloudNode> = withValidAccount(accountId) { provider, account ->
        provider.uploadFile(account, parentFolderId, localFile, remoteName, onBytesProgress, isCancelled, waitWhilePaused)
    }

    /**
     * Recursively downloads a cloud folder into [targetDir], enforcing strict path confinement.
     */
    suspend fun downloadFolderRecursively(
        accountId: String,
        folderId: String,
        targetDir: File,
        onFileStarted: (String) -> Unit = {},
        onBytesProgress: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        waitWhilePaused: suspend () -> Unit = {}
    ): Result<File> = runCatching {
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Cannot create folder: ${targetDir.name}")
        }
        val baseCanonical = targetDir.canonicalFile
        val basePrefix = if (baseCanonical.canonicalPath.endsWith(File.separator)) {
            baseCanonical.canonicalPath
        } else {
            baseCanonical.canonicalPath + File.separator
        }

        val children = withValidAccount(accountId) { provider, account ->
            provider.listChildren(account, folderId, "/")
        }.getOrThrow()

        for (child in children) {
            waitWhilePaused()
            if (isCancelled()) throw IOException("Download cancelled")
            val safeName = CloudOAuthHelper.sanitizeLocalFileName(child.name)
            val childTarget = File(baseCanonical, safeName)
            if (!childTarget.canonicalPath.startsWith(basePrefix)) {
                throw SecurityException("Unsafe cloud filename blocked: ${child.name}")
            }
            if (child.isDirectory) {
                downloadFolderRecursively(
                    accountId = accountId,
                    folderId = child.id,
                    targetDir = childTarget,
                    onFileStarted = onFileStarted,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled,
                    waitWhilePaused = waitWhilePaused
                ).getOrThrow()
            } else {
                onFileStarted(child.name)
                downloadFile(
                    accountId = accountId,
                    itemId = child.id,
                    targetFile = childTarget,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled,
                    waitWhilePaused = waitWhilePaused
                ).getOrThrow()
            }
        }
        targetDir
    }

    /**
     * Recursively uploads a local folder into [parentFolderId] on the connected cloud account.
     */
    suspend fun uploadFolderRecursively(
        accountId: String,
        parentFolderId: String,
        localDir: File,
        onFileStarted: (String) -> Unit = {},
        onBytesProgress: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        waitWhilePaused: suspend () -> Unit = {}
    ): Result<CloudNode> = runCatching {
        waitWhilePaused()
        if (isCancelled()) throw IOException("Upload cancelled")
        val remoteDir = createFolder(accountId, parentFolderId, localDir.name).getOrThrow()
        val children = localDir.listFiles().orEmpty()
        for (child in children) {
            waitWhilePaused()
            if (isCancelled()) throw IOException("Upload cancelled")
            if (child.isDirectory) {
                uploadFolderRecursively(
                    accountId = accountId,
                    parentFolderId = remoteDir.id,
                    localDir = child,
                    onFileStarted = onFileStarted,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled,
                    waitWhilePaused = waitWhilePaused
                ).getOrThrow()
            } else if (child.isFile) {
                onFileStarted(child.name)
                uploadFile(
                    accountId = accountId,
                    parentFolderId = remoteDir.id,
                    localFile = child,
                    remoteName = child.name,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled,
                    waitWhilePaused = waitWhilePaused
                ).getOrThrow()
            }
        }
        remoteDir
    }

    private suspend fun <T> withValidAccount(
        accountId: String,
        block: suspend (CloudProvider, CloudAccount) -> Result<T>
    ): Result<T> {
        val initial = credentialStore.getCloudAccount(accountId)
            ?: return Result.failure(IllegalStateException("Cloud account is no longer connected"))
        val provider = providers[initial.provider]
            ?: return Result.failure(IllegalStateException("Cloud provider unavailable"))
        if (!provider.isConfigured) {
            return Result.failure(IllegalStateException("${initial.provider.displayName} client ID is not configured in this build"))
        }

        val current = if (initial.isTokenExpiringSoon() && initial.refreshToken.isNotBlank()) {
            refreshAccountToken(provider, initial).getOrElse { initial }
        } else {
            initial
        }

        val firstAttempt = block(provider, current)
        val err = firstAttempt.exceptionOrNull()
        if (err is CloudHttpException && err.statusCode == 401 && current.refreshToken.isNotBlank()) {
            val refreshed = refreshAccountToken(provider, current).getOrElse { return firstAttempt }
            return block(provider, refreshed)
        }
        return firstAttempt
    }

    private suspend fun refreshAccountToken(
        provider: CloudProvider,
        account: CloudAccount
    ): Result<CloudAccount> = refreshMutex.withLock {
        val latest = credentialStore.getCloudAccount(account.id) ?: account
        if (!latest.isTokenExpiringSoon() && latest.accessToken != account.accessToken) {
            return@withLock Result.success(latest)
        }
        provider.refreshAccessToken(latest).onSuccess { updated ->
            credentialStore.saveCloudAccount(updated)
        }
    }

    private fun nodeToFileItem(accountId: String, node: CloudNode): FileItem {
        val ext = if (node.isDirectory) "" else node.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return FileItem(
            path = CloudOAuthHelper.buildCloudUri(accountId, node.id, node.pathDisplay),
            name = node.name,
            isDirectory = node.isDirectory,
            size = node.sizeBytes,
            lastModified = node.modifiedAtMs,
            extension = ext,
            mimeType = node.mimeType,
            isRemote = true,
            remoteServerId = "cloud:$accountId"
        )
    }
}
