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

class GoogleDriveProvider(
    override val clientId: String,
    private val httpClient: OkHttpClient
) : CloudProvider {

    override val type: CloudProviderType = CloudProviderType.GOOGLE_DRIVE

    override suspend fun exchangeAuthCode(code: String, codeVerifier: String): Result<CloudAccount> =
        withContext(Dispatchers.IO) {
            runCatching {
                val form = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("code", code)
                    .add("code_verifier", codeVerifier)
                    .add("grant_type", "authorization_code")
                    .add("redirect_uri", type.redirectUri)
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
                    CloudAccountProfile(displayName = "Google Drive", email = "")
                )
                val accountId = buildAccountId(profile.email)

                CloudAccount(
                    id = accountId,
                    provider = type,
                    displayName = profile.displayName.ifBlank { "Google Drive" },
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
                    throw CloudHttpException(401, "Google Drive session expired — reconnect account")
                }
                val form = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("refresh_token", account.refreshToken)
                    .add("grant_type", "refresh_token")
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
                val url = "$API_BASE/about?fields=" +
                    CloudOAuthHelper.encodeUriComponent("user(displayName,emailAddress),storageQuota(usage,limit)")
                val req = authorizedBuilder(url, accessToken).get().build()
                val json = executeJson(req)
                val user = json.optJSONObject("user")
                val quota = json.optJSONObject("storageQuota")
                CloudAccountProfile(
                    displayName = user?.optString("displayName", "Google Drive").orEmpty().ifBlank { "Google Drive" },
                    email = user?.optString("emailAddress", "").orEmpty(),
                    usedBytes = quota?.optString("usage", "")?.toLongOrNull() ?: -1L,
                    totalBytes = quota?.optString("limit", "")?.toLongOrNull() ?: -1L
                )
            }
        }

    override suspend fun listChildren(
        account: CloudAccount,
        folderId: String,
        displayPath: String
    ): Result<List<CloudNode>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeParent = folderId.ifBlank { type.rootFolderId }
                .replace("\\", "\\\\")
                .replace("'", "\\'")
            val query = "'$safeParent' in parents and trashed = false"
            val fields = "nextPageToken,files(id,name,mimeType,size,modifiedTime,parents)"
            val nodes = mutableListOf<CloudNode>()
            var pageToken: String? = null

            do {
                val url = buildString {
                    append("$API_BASE/files?pageSize=200")
                    append("&q=").append(CloudOAuthHelper.encodeUriComponent(query))
                    append("&fields=").append(CloudOAuthHelper.encodeUriComponent(fields))
                    append("&orderBy=").append(CloudOAuthHelper.encodeUriComponent("folder,name_natural"))
                    if (!pageToken.isNullOrBlank()) {
                        append("&pageToken=").append(CloudOAuthHelper.encodeUriComponent(pageToken!!))
                    }
                }
                val json = executeJson(authorizedBuilder(url, account.accessToken).get().build())
                val files = json.optJSONArray("files") ?: JSONArray()
                for (i in 0 until files.length()) {
                    val obj = files.getJSONObject(i)
                    val id = obj.optString("id", "")
                    val name = obj.optString("name", "")
                    if (id.isBlank() || name.isBlank()) continue
                    val mime = obj.optString("mimeType", "*/*")
                    val isDir = mime == FOLDER_MIME
                    nodes += CloudNode(
                        id = id,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else obj.optString("size", "0").toLongOrNull() ?: 0L,
                        modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("modifiedTime", "")),
                        mimeType = mime,
                        parentId = folderId.ifBlank { type.rootFolderId },
                        pathDisplay = CloudOAuthHelper.joinDisplayPath(displayPath, name)
                    )
                }
                pageToken = json.optString("nextPageToken", "").takeIf { it.isNotBlank() }
            } while (pageToken != null)

            nodes.sortedWith(compareByDescending<CloudNode> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    override suspend fun createFolder(account: CloudAccount, parentFolderId: String, name: String): Result<CloudNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("name", name.trim())
                    put("mimeType", FOLDER_MIME)
                    put("parents", JSONArray().put(parentFolderId.ifBlank { type.rootFolderId }))
                }
                val req = authorizedBuilder(
                    "$API_BASE/files?fields=id,name,mimeType,modifiedTime,parents",
                    account.accessToken
                ).post(payload.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
                val obj = executeJson(req)
                CloudNode(
                    id = obj.getString("id"),
                    name = obj.optString("name", name.trim()),
                    isDirectory = true,
                    sizeBytes = 0L,
                    modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("modifiedTime", "")),
                    mimeType = FOLDER_MIME,
                    parentId = parentFolderId.ifBlank { type.rootFolderId }
                )
            }
        }

    override suspend fun renameItem(account: CloudAccount, itemId: String, newName: String): Result<CloudNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("name", newName.trim())
                val encId = CloudOAuthHelper.encodeUriComponent(itemId)
                val req = authorizedBuilder(
                    "$API_BASE/files/$encId?fields=id,name,mimeType,size,modifiedTime,parents",
                    account.accessToken
                ).patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
                val obj = executeJson(req)
                val mime = obj.optString("mimeType", "*/*")
                val isDir = mime == FOLDER_MIME
                CloudNode(
                    id = obj.getString("id"),
                    name = obj.optString("name", newName.trim()),
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else obj.optString("size", "0").toLongOrNull() ?: 0L,
                    modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("modifiedTime", "")),
                    mimeType = mime
                )
            }
        }

    override suspend fun deleteItem(account: CloudAccount, itemId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Move to Google Drive Trash rather than irreversible permanent purge
                val encId = CloudOAuthHelper.encodeUriComponent(itemId)
                val payload = JSONObject().put("trashed", true)
                val req = authorizedBuilder("$API_BASE/files/$encId", account.accessToken)
                    .patch(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                executeJson(req)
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
            val mediaUrl = "$API_BASE/files/$encId?alt=media"
            val req = authorizedBuilder(mediaUrl, account.accessToken).get().build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 403) {
                    val errText = resp.body?.string().orEmpty()
                    if (errText.contains("fileNotDownloadable", ignoreCase = true)) {
                        // Export native Google Docs/Sheets/Slides as PDF
                        val exportUrl = "$API_BASE/files/$encId/export?mimeType=" +
                            CloudOAuthHelper.encodeUriComponent("application/pdf")
                        val exportReq = authorizedBuilder(exportUrl, account.accessToken).get().build()
                        httpClient.newCall(exportReq).execute().use { expResp ->
                            if (!expResp.isSuccessful) {
                                throw CloudHttpException(expResp.code, extractError(expResp.code, expResp.body?.string()))
                            }
                            streamResponseToFile(expResp, targetFile, onBytesProgress, isCancelled, waitWhilePaused)
                        }
                        return@runCatching targetFile
                    }
                    throw CloudHttpException(403, extractError(403, errText))
                }
                if (!resp.isSuccessful) {
                    throw CloudHttpException(resp.code, extractError(resp.code, resp.body?.string()))
                }
                streamResponseToFile(resp, targetFile, onBytesProgress, isCancelled, waitWhilePaused)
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
            val totalLen = localFile.length()
            val metadata = JSONObject().apply {
                put("name", remoteName.trim().ifBlank { localFile.name })
                put("parents", JSONArray().put(parentFolderId.ifBlank { type.rootFolderId }))
            }
            val initReq = authorizedBuilder(
                "$UPLOAD_BASE/files?uploadType=resumable&fields=id,name,mimeType,size,modifiedTime,parents",
                account.accessToken
            )
                .header("X-Upload-Content-Type", "application/octet-stream")
                .header("X-Upload-Content-Length", totalLen.toString())
                .post(metadata.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val uploadUrl = httpClient.newCall(initReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw CloudHttpException(resp.code, extractError(resp.code, resp.body?.string()))
                }
                resp.header("Location")?.takeIf { it.startsWith("https://") }
                    ?: error("Google Drive did not return a resumable upload URL")
            }

            if (totalLen == 0L) {
                val emptyReq = Request.Builder()
                    .url(uploadUrl)
                    .put(ByteArray(0).toRequestBody(OCTET_STREAM))
                    .build()
                val obj = executeJson(emptyReq)
                return@runCatching parseNode(obj, parentFolderId)
            }

            var offset = 0L
            var finalJson: JSONObject? = null
            while (offset < totalLen) {
                waitWhilePaused()
                if (isCancelled()) throw IOException("Upload cancelled")
                val chunkLen = minOf(RESUMABLE_CHUNK_BYTES, totalLen - offset)
                val endInclusive = offset + chunkLen - 1L
                val body = FileSliceRequestBody(
                    file = localFile,
                    offset = offset,
                    length = chunkLen,
                    mediaType = OCTET_STREAM,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled
                )
                val chunkReq = Request.Builder()
                    .url(uploadUrl)
                    .header("Content-Range", "bytes $offset-$endInclusive/$totalLen")
                    .put(body)
                    .build()

                httpClient.newCall(chunkReq).execute().use { resp ->
                    val respBody = resp.body?.string().orEmpty()
                    when {
                        resp.code == 308 -> {
                            offset += chunkLen
                        }
                        resp.isSuccessful -> {
                            finalJson = runCatching { JSONObject(respBody) }.getOrNull()
                            offset = totalLen
                        }
                        else -> throw CloudHttpException(resp.code, extractError(resp.code, respBody))
                    }
                }
            }

            val obj = finalJson ?: error("Google Drive upload finished without file metadata")
            parseNode(obj, parentFolderId)
        }
    }

    private fun parseNode(obj: JSONObject, parentFolderId: String): CloudNode {
        val mime = obj.optString("mimeType", "*/*")
        val isDir = mime == FOLDER_MIME
        return CloudNode(
            id = obj.getString("id"),
            name = obj.optString("name", ""),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else obj.optString("size", "0").toLongOrNull() ?: 0L,
            modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(obj.optString("modifiedTime", "")),
            mimeType = mime,
            parentId = parentFolderId
        )
    }

    private suspend fun streamResponseToFile(
        resp: okhttp3.Response,
        targetFile: File,
        onBytesProgress: (Long) -> Unit,
        isCancelled: () -> Boolean,
        waitWhilePaused: suspend () -> Unit
    ) {
        val inp = resp.body?.byteStream() ?: error("Empty download response")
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
        return parsed ?: "Google Drive request failed (HTTP $code)"
    }

    private fun buildAccountId(email: String): String =
        if (email.isNotBlank()) "google:${email.trim().lowercase(Locale.ROOT)}"
        else "google:${UUID.randomUUID().toString().take(8)}"

    companion object {
        private const val API_BASE = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private const val RESUMABLE_CHUNK_BYTES = 2L * 1024L * 1024L // Exact multiple of 256 KiB
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}
