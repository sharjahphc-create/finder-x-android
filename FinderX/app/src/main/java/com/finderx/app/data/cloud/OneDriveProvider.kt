package com.finderx.app.data.cloud

import com.finderx.app.data.model.CloudAccount
import com.finderx.app.data.model.CloudAccountProfile
import com.finderx.app.data.model.CloudNode
import com.finderx.app.data.model.CloudProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID

class OneDriveProvider(
    override val clientId: String,
    private val httpClient: OkHttpClient
) : CloudProvider {

    override val type: CloudProviderType = CloudProviderType.ONEDRIVE

    private val noRedirectClient: OkHttpClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    override suspend fun exchangeAuthCode(code: String, codeVerifier: String): Result<CloudAccount> =
        withContext(Dispatchers.IO) {
            runCatching {
                val form = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("code", code)
                    .add("code_verifier", codeVerifier)
                    .add("grant_type", "authorization_code")
                    .add("redirect_uri", type.redirectUri)
                    .add("scope", type.scopes.joinToString(" "))
                    .build()

                val req = Request.Builder()
                    .url(type.tokenEndpoint)
                    .post(form)
                    .build()

                val tokenJson = executeJson(req)
                val accessToken = tokenJson.getString("access_token")
                val refreshToken = tokenJson.optString("refresh_token", "")
                val expiresInSec = tokenJson.optLong("expires_in", 3600L)
                val expiresAt = System.currentTimeMillis() + expiresInSec * 1000L

                val profile = getAccountProfile(accessToken).getOrDefault(
                    CloudAccountProfile(displayName = "OneDrive", email = "")
                )
                val accountId = buildAccountId(profile.email)

                CloudAccount(
                    id = accountId,
                    provider = type,
                    displayName = profile.displayName.ifBlank { "OneDrive" },
                    email = profile.email,
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtEpochMs = expiresAt,
                    usedBytes = profile.usedBytes,
                    totalBytes = profile.totalBytes
                )
            }
        }

    override suspend fun refreshAccessToken(account: CloudAccount): Result<CloudAccount> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (account.refreshToken.isBlank()) {
                    throw CloudHttpException(401, "OneDrive session expired — reconnect account")
                }
                val form = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("refresh_token", account.refreshToken)
                    .add("grant_type", "refresh_token")
                    .add("scope", type.scopes.joinToString(" "))
                    .build()

                val req = Request.Builder()
                    .url(type.tokenEndpoint)
                    .post(form)
                    .build()

                val tokenJson = executeJson(req)
                val accessToken = tokenJson.getString("access_token")
                val newRefresh = tokenJson.optString("refresh_token", "").ifBlank { account.refreshToken }
                val expiresInSec = tokenJson.optLong("expires_in", 3600L)

                account.copy(
                    accessToken = accessToken,
                    refreshToken = newRefresh,
                    expiresAtEpochMs = System.currentTimeMillis() + expiresInSec * 1000L
                )
            }
        }

    override suspend fun getAccountProfile(accessToken: String): Result<CloudAccountProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val meJson = executeJson(
                    authorizedBuilder("$GRAPH_BASE/me?\$select=displayName,mail,userPrincipalName", accessToken)
                        .get()
                        .build()
                )
                val displayName = meJson.optString("displayName", "OneDrive").ifBlank { "OneDrive" }
                val email = meJson.optString("mail", "").ifBlank { meJson.optString("userPrincipalName", "") }

                var used = -1L
                var total = -1L
                runCatching {
                    val driveJson = executeJson(
                        authorizedBuilder("$GRAPH_BASE/me/drive?\$select=quota", accessToken)
                            .get()
                            .build()
                    )
                    val quota = driveJson.optJSONObject("quota")
                    used = quota?.optLong("used", -1L) ?: -1L
                    total = quota?.optLong("total", -1L) ?: -1L
                }

                CloudAccountProfile(
                    displayName = displayName,
                    email = email,
                    usedBytes = used,
                    totalBytes = total
                )
            }
        }

    override suspend fun listChildren(
        account: CloudAccount,
        folderId: String,
        displayPath: String
    ): Result<List<CloudNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanFolder = folderId.ifBlank { type.rootFolderId }
            var nextUrl: String? = if (cleanFolder == type.rootFolderId) {
                "$GRAPH_BASE/me/drive/root/children?\$top=200&\$select=id,name,size,lastModifiedDateTime,folder,file"
            } else {
                val encId = CloudOAuthHelper.encodeUriComponent(cleanFolder)
                "$GRAPH_BASE/me/drive/items/$encId/children?\$top=200&\$select=id,name,size,lastModifiedDateTime,folder,file"
            }

            val nodes = mutableListOf<CloudNode>()
            while (!nextUrl.isNullOrBlank()) {
                val json = executeJson(authorizedBuilder(nextUrl, account.accessToken).get().build())
                val values = json.optJSONArray("value") ?: JSONArray()
                for (i in 0 until values.length()) {
                    val obj = values.getJSONObject(i)
                    val id = obj.optString("id", "")
                    val name = obj.optString("name", "")
                    if (id.isBlank() || name.isBlank()) continue
                    val isDir = obj.has("folder") && !obj.isNull("folder")
                    val mime = if (isDir) "inode/directory" else {
                        obj.optJSONObject("file")?.optString("mimeType", "*/*").orEmpty().ifBlank { "*/*" }
                    }
                    nodes += CloudNode(
                        id = id,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else obj.optLong("size", 0L),
                        modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("lastModifiedDateTime", "")),
                        mimeType = mime,
                        parentId = cleanFolder,
                        pathDisplay = CloudOAuthHelper.joinDisplayPath(displayPath, name)
                    )
                }
                val candidateNext = json.optString("@odata.nextLink", "")
                nextUrl = candidateNext.takeIf { it.startsWith("https://graph.microsoft.com/") }
            }

            nodes.sortedWith(compareByDescending<CloudNode> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    override suspend fun createFolder(account: CloudAccount, parentFolderId: String, name: String): Result<CloudNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanParent = parentFolderId.ifBlank { type.rootFolderId }
                val url = if (cleanParent == type.rootFolderId) {
                    "$GRAPH_BASE/me/drive/root/children"
                } else {
                    "$GRAPH_BASE/me/drive/items/${CloudOAuthHelper.encodeUriComponent(cleanParent)}/children"
                }
                val payload = JSONObject().apply {
                    put("name", name.trim())
                    put("folder", JSONObject())
                    put("@microsoft.graph.conflictBehavior", "rename")
                }
                val obj = executeJson(
                    authorizedBuilder(url, account.accessToken)
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )
                CloudNode(
                    id = obj.getString("id"),
                    name = obj.optString("name", name.trim()),
                    isDirectory = true,
                    modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("lastModifiedDateTime", "")),
                    mimeType = "inode/directory",
                    parentId = cleanParent
                )
            }
        }

    override suspend fun renameItem(account: CloudAccount, itemId: String, newName: String): Result<CloudNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encId = CloudOAuthHelper.encodeUriComponent(itemId)
                val payload = JSONObject().put("name", newName.trim())
                val obj = executeJson(
                    authorizedBuilder("$GRAPH_BASE/me/drive/items/$encId", account.accessToken)
                        .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )
                val isDir = obj.has("folder") && !obj.isNull("folder")
                CloudNode(
                    id = obj.getString("id"),
                    name = obj.optString("name", newName.trim()),
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else obj.optLong("size", 0L),
                    modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("lastModifiedDateTime", ""))
                )
            }
        }

    override suspend fun deleteItem(account: CloudAccount, itemId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encId = CloudOAuthHelper.encodeUriComponent(itemId)
                val req = authorizedBuilder("$GRAPH_BASE/me/drive/items/$encId", account.accessToken)
                    .delete()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 204) {
                        throw CloudHttpException(resp.code, extractError(resp.code, resp.body?.string()))
                    }
                }
                Unit
            }
        }

    override suspend fun downloadFile(
        account: CloudAccount,
        itemId: String,
        targetFile: File,
        onBytesProgress: (Long) -> Unit,
        isCancelled: () -> Boolean,
        waitWhilePaused: suspend () -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            targetFile.parentFile?.mkdirs()
            val encId = CloudOAuthHelper.encodeUriComponent(itemId)
            val contentUrl = "$GRAPH_BASE/me/drive/items/$encId/content"

            // Follow Microsoft Graph 302 redirect manually without forwarding Bearer token to third-party CDN
            val initialReq = authorizedBuilder(contentUrl, account.accessToken).get().build()
            val redirectLocation: String? = noRedirectClient.newCall(initialReq).execute().use { resp ->
                when {
                    resp.code in 300..399 -> {
                        val loc = resp.header("Location")
                        require(!loc.isNullOrBlank() && loc.startsWith("https://")) {
                            "Invalid OneDrive download redirect"
                        }
                        loc
                    }
                    resp.isSuccessful -> {
                        streamBodyToFile(resp, targetFile, onBytesProgress, isCancelled, waitWhilePaused)
                        null
                    }
                    else -> throw CloudHttpException(resp.code, extractError(resp.code, resp.body?.string()))
                }
            }

            if (redirectLocation != null) {
                val cdnReq = Request.Builder().url(redirectLocation).get().build()
                httpClient.newCall(cdnReq).execute().use { cdnResp ->
                    if (!cdnResp.isSuccessful) {
                        throw CloudHttpException(cdnResp.code, extractError(cdnResp.code, cdnResp.body?.string()))
                    }
                    streamBodyToFile(cdnResp, targetFile, onBytesProgress, isCancelled, waitWhilePaused)
                }
            }

            targetFile
        }
    }

    override suspend fun uploadFile(
        account: CloudAccount,
        parentFolderId: String,
        localFile: File,
        remoteName: String,
        onBytesProgress: (Long) -> Unit,
        isCancelled: () -> Boolean,
        waitWhilePaused: suspend () -> Unit
    ): Result<CloudNode> = withContext(Dispatchers.IO) {
        runCatching {
            require(localFile.exists() && localFile.isFile) { "Source file not found: ${localFile.name}" }
            val cleanParent = parentFolderId.ifBlank { type.rootFolderId }
            val cleanName = remoteName.trim().ifBlank { localFile.name }
            val encName = CloudOAuthHelper.encodeUriComponent(cleanName)
            val totalLen = localFile.length()

            if (totalLen <= SIMPLE_UPLOAD_LIMIT_BYTES) {
                waitWhilePaused()
                if (isCancelled()) throw IOException("Upload cancelled")
                val url = if (cleanParent == type.rootFolderId) {
                    "$GRAPH_BASE/me/drive/root:/$encName:/content"
                } else {
                    val encParent = CloudOAuthHelper.encodeUriComponent(cleanParent)
                    "$GRAPH_BASE/me/drive/items/$encParent:/$encName:/content"
                }
                val body = FileSliceRequestBody(
                    file = localFile,
                    offset = 0L,
                    length = totalLen,
                    mediaType = OCTET_STREAM,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled
                )
                val obj = executeJson(authorizedBuilder(url, account.accessToken).put(body).build())
                return@runCatching parseNode(obj, cleanParent)
            }

            // Large file upload session (Microsoft Graph requires chunk multiples of 320 KiB)
            val sessionUrl = if (cleanParent == type.rootFolderId) {
                "$GRAPH_BASE/me/drive/root:/$encName:/createUploadSession"
            } else {
                val encParent = CloudOAuthHelper.encodeUriComponent(cleanParent)
                "$GRAPH_BASE/me/drive/items/$encParent:/$encName:/createUploadSession"
            }
            val sessionPayload = JSONObject().put(
                "item",
                JSONObject().put("@microsoft.graph.conflictBehavior", "replace").put("name", cleanName)
            )
            val sessionJson = executeJson(
                authorizedBuilder(sessionUrl, account.accessToken)
                    .post(sessionPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
            val uploadUrl = sessionJson.optString("uploadUrl", "")
            require(uploadUrl.startsWith("https://")) { "OneDrive did not return a valid upload session URL" }

            var offset = 0L
            var finalObj: JSONObject? = null
            while (offset < totalLen) {
                waitWhilePaused()
                if (isCancelled()) throw IOException("Upload cancelled")
                val chunkLen = minOf(GRAPH_CHUNK_BYTES, totalLen - offset)
                val endInclusive = offset + chunkLen - 1L
                val body = FileSliceRequestBody(
                    file = localFile,
                    offset = offset,
                    length = chunkLen,
                    mediaType = OCTET_STREAM,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled
                )
                // Do NOT send Authorization header to OneDrive pre-authenticated uploadUrl
                val chunkReq = Request.Builder()
                    .url(uploadUrl)
                    .header("Content-Range", "bytes $offset-$endInclusive/$totalLen")
                    .put(body)
                    .build()
                httpClient.newCall(chunkReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful && resp.code != 202) {
                        throw CloudHttpException(resp.code, extractError(resp.code, raw))
                    }
                    if (resp.code == 200 || resp.code == 201) {
                        finalObj = runCatching { JSONObject(raw) }.getOrNull()
                    }
                }
                offset += chunkLen
            }

            val obj = finalObj ?: error("OneDrive upload session completed without item metadata")
            parseNode(obj, cleanParent)
        }
    }

    private fun parseNode(obj: JSONObject, parentId: String): CloudNode {
        val isDir = obj.has("folder") && !obj.isNull("folder")
        return CloudNode(
            id = obj.getString("id"),
            name = obj.optString("name", ""),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else obj.optLong("size", 0L),
            modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("lastModifiedDateTime", "")),
            parentId = parentId
        )
    }

    private suspend fun streamBodyToFile(
        resp: okhttp3.Response,
        targetFile: File,
        onBytesProgress: (Long) -> Unit,
        isCancelled: () -> Boolean,
        waitWhilePaused: suspend () -> Unit
    ) {
        val inp = resp.body?.byteStream() ?: error("Empty OneDrive download stream")
        val buffer = ByteArray(64 * 1024)
        try {
            FileOutputStream(targetFile).use { out ->
                while (true) {
                    waitWhilePaused()
                    if (isCancelled()) throw IOException("Download cancelled")
                    val read = inp.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    onBytesProgress(read.toLong())
                }
            }
        } catch (e: Exception) {
            targetFile.delete()
            throw e
        }
    }

    private fun authorizedBuilder(url: String, accessToken: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $accessToken")

    private fun executeJson(request: Request): JSONObject {
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw CloudHttpException(resp.code, extractError(resp.code, raw))
            }
            return if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }

    private fun extractError(code: Int, rawBody: String?): String {
        val parsed = runCatching {
            val root = JSONObject(rawBody.orEmpty())
            root.optJSONObject("error")?.optString("message")
                ?: root.optString("error_description")
                ?: root.optString("error")
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return parsed ?: "OneDrive request failed (HTTP $code)"
    }

    private fun buildAccountId(email: String): String =
        if (email.isNotBlank()) "onedrive:${email.trim().lowercase(Locale.ROOT)}"
        else "onedrive:${UUID.randomUUID().toString().take(8)}"

    companion object {
        private const val GRAPH_BASE = "https://graph.microsoft.com/v1.0"
        private const val SIMPLE_UPLOAD_LIMIT_BYTES = 4L * 1024L * 1024L
        private const val GRAPH_CHUNK_BYTES = 10L * 320L * 1024L // 3,276,800 bytes (exact multiple of 320 KiB)
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}
