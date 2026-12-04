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

class DropboxProvider(
    override val clientId: String,
    private val httpClient: OkHttpClient
) : CloudProvider {

    override val type: CloudProviderType = CloudProviderType.DROPBOX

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
                val expiresInSec = tokenJson.optLong("expires_in", 14_400L)
                val expiresAt = System.currentTimeMillis() + expiresInSec * 1000L

                val profile = getAccountProfile(accessToken).getOrDefault(
                    CloudAccountProfile(displayName = "Dropbox", email = "")
                )
                val accountId = buildAccountId(profile.email)

                CloudAccount(
                    id = accountId,
                    provider = type,
                    displayName = profile.displayName.ifBlank { "Dropbox" },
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
                    throw CloudHttpException(401, "Dropbox session expired — reconnect account")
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
                val expiresInSec = tokenJson.optLong("expires_in", 14_400L)

                account.copy(
                    accessToken = accessToken,
                    expiresAtEpochMs = System.currentTimeMillis() + expiresInSec * 1000L
                )
            }
        }

    override suspend fun getAccountProfile(accessToken: String): Result<CloudAccountProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val accountReq = authorizedBuilder("$API_BASE/users/get_current_account", accessToken)
                    .post(ByteArray(0).toRequestBody(null))
                    .build()
                val accJson = executeJson(accountReq)
                val displayName = accJson.optJSONObject("name")?.optString("display_name", "Dropbox")
                    .orEmpty().ifBlank { "Dropbox" }
                val email = accJson.optString("email", "")

                var used = -1L
                var total = -1L
                runCatching {
                    val spaceReq = authorizedBuilder("$API_BASE/users/get_space_usage", accessToken)
                        .post(ByteArray(0).toRequestBody(null))
                        .build()
                    val spaceJson = executeJson(spaceReq)
                    used = spaceJson.optLong("used", -1L)
                    total = spaceJson.optJSONObject("allocation")?.optLong("allocated", -1L) ?: -1L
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
            val dbxPath = normalizeDropboxFolderPath(folderId)
            val initPayload = JSONObject().apply {
                put("path", dbxPath)
                put("recursive", false)
                put("include_deleted", false)
                put("limit", 200)
            }
            var pageJson = executeJson(
                authorizedBuilder("$API_BASE/files/list_folder", account.accessToken)
                    .post(initPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
            val nodes = mutableListOf<CloudNode>()
            while (true) {
                val entries = pageJson.optJSONArray("entries") ?: JSONArray()
                for (i in 0 until entries.length()) {
                    val entry = entries.getJSONObject(i)
                    val tag = entry.optString(".tag", "")
                    if (tag != "file" && tag != "folder") continue
                    val pathDisplay = entry.optString("path_display", "")
                    val pathLower = entry.optString("path_lower", pathDisplay)
                    val name = entry.optString("name", pathDisplay.substringAfterLast('/'))
                    val isDir = tag == "folder"
                    nodes += CloudNode(
                        id = pathDisplay.ifBlank { pathLower },
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else entry.optLong("size", 0L),
                        modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(entry.optString("server_modified", "")),
                        mimeType = if (isDir) "inode/directory" else "*/*",
                        parentId = dbxPath,
                        pathDisplay = CloudOAuthHelper.normalizeDisplayPath(pathDisplay.ifBlank { "/$name" })
                    )
                }
                if (!pageJson.optBoolean("has_more", false)) break
                val cursor = pageJson.optString("cursor", "")
                if (cursor.isBlank()) break
                val contPayload = JSONObject().put("cursor", cursor)
                pageJson = executeJson(
                    authorizedBuilder("$API_BASE/files/list_folder/continue", account.accessToken)
                        .post(contPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )
            }
            nodes.sortedWith(compareByDescending<CloudNode> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    override suspend fun createFolder(account: CloudAccount, parentFolderId: String, name: String): Result<CloudNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetPath = joinDropboxPath(parentFolderId, name.trim())
                val payload = JSONObject().apply {
                    put("path", targetPath)
                    put("autorename", false)
                }
                val json = executeJson(
                    authorizedBuilder("$API_BASE/files/create_folder_v2", account.accessToken)
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )
                val meta = json.optJSONObject("metadata") ?: JSONObject()
                val pathDisplay = meta.optString("path_display", targetPath)
                CloudNode(
                    id = pathDisplay,
                    name = meta.optString("name", name.trim()),
                    isDirectory = true,
                    parentId = normalizeDropboxFolderPath(parentFolderId),
                    pathDisplay = CloudOAuthHelper.normalizeDisplayPath(pathDisplay)
                )
            }
        }

    override suspend fun renameItem(account: CloudAccount, itemId: String, newName: String): Result<CloudNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanFrom = normalizeDropboxItemPath(itemId)
                val parent = cleanFrom.substringBeforeLast('/', "")
                val targetPath = joinDropboxPath(parent, newName.trim())
                val payload = JSONObject().apply {
                    put("from_path", cleanFrom)
                    put("to_path", targetPath)
                    put("autorename", false)
                }
                val json = executeJson(
                    authorizedBuilder("$API_BASE/files/move_v2", account.accessToken)
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )
                val meta = json.optJSONObject("metadata") ?: JSONObject()
                val isDir = meta.optString(".tag", "") == "folder"
                val pathDisplay = meta.optString("path_display", targetPath)
                CloudNode(
                    id = pathDisplay,
                    name = meta.optString("name", newName.trim()),
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else meta.optLong("size", 0L),
                    modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(meta.optString("server_modified", "")),
                    pathDisplay = CloudOAuthHelper.normalizeDisplayPath(pathDisplay)
                )
            }
        }

    override suspend fun deleteItem(account: CloudAccount, itemId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("path", normalizeDropboxItemPath(itemId))
                executeJson(
                    authorizedBuilder("$API_BASE/files/delete_v2", account.accessToken)
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )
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
            val argJson = JSONObject().put("path", normalizeDropboxItemPath(itemId)).toString()
            val req = authorizedBuilder("$CONTENT_BASE/files/download", account.accessToken)
                .header("Dropbox-API-Arg", CloudOAuthHelper.escapeDropboxHeaderJson(argJson))
                .post(ByteArray(0).toRequestBody(null))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw CloudHttpException(resp.code, extractError(resp.code, resp.body?.string()))
                }
                val inp = resp.body?.byteStream() ?: error("Empty Dropbox download stream")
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
            val destPath = joinDropboxPath(parentFolderId, remoteName.trim().ifBlank { localFile.name })
            val totalLen = localFile.length()

            if (totalLen <= SIMPLE_UPLOAD_LIMIT_BYTES) {
                waitWhilePaused()
                if (isCancelled()) throw IOException("Upload cancelled")
                val argJson = JSONObject().apply {
                    put("path", destPath)
                    put("mode", "overwrite")
                    put("autorename", true)
                    put("mute", false)
                }.toString()
                val body = FileSliceRequestBody(
                    file = localFile,
                    offset = 0L,
                    length = totalLen,
                    mediaType = OCTET_STREAM,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled
                )
                val req = authorizedBuilder("$CONTENT_BASE/files/upload", account.accessToken)
                    .header("Dropbox-API-Arg", CloudOAuthHelper.escapeDropboxHeaderJson(argJson))
                    .post(body)
                    .build()
                val meta = executeJson(req)
                return@runCatching parseUploadedMeta(meta, destPath, parentFolderId)
            }

            // Chunked upload session for large files
            val firstChunkLen = minOf(SESSION_CHUNK_BYTES, totalLen)
            val startArg = JSONObject().put("close", false).toString()
            val startBody = FileSliceRequestBody(
                file = localFile,
                offset = 0L,
                length = firstChunkLen,
                mediaType = OCTET_STREAM,
                onBytesProgress = onBytesProgress,
                isCancelled = isCancelled
            )
            val startResp = executeJson(
                authorizedBuilder("$CONTENT_BASE/files/upload_session/start", account.accessToken)
                    .header("Dropbox-API-Arg", CloudOAuthHelper.escapeDropboxHeaderJson(startArg))
                    .post(startBody)
                    .build()
            )
            val sessionId = startResp.getString("session_id")
            var offset = firstChunkLen

            while (offset < totalLen) {
                waitWhilePaused()
                if (isCancelled()) throw IOException("Upload cancelled")
                val remaining = totalLen - offset
                val chunkLen = minOf(SESSION_CHUNK_BYTES, remaining)
                val isLast = offset + chunkLen >= totalLen
                val chunkBody = FileSliceRequestBody(
                    file = localFile,
                    offset = offset,
                    length = chunkLen,
                    mediaType = OCTET_STREAM,
                    onBytesProgress = onBytesProgress,
                    isCancelled = isCancelled
                )
                if (!isLast) {
                    val appendArg = JSONObject().apply {
                        put("cursor", JSONObject().put("session_id", sessionId).put("offset", offset))
                        put("close", false)
                    }.toString()
                    executeJson(
                        authorizedBuilder("$CONTENT_BASE/files/upload_session/append_v2", account.accessToken)
                            .header("Dropbox-API-Arg", CloudOAuthHelper.escapeDropboxHeaderJson(appendArg))
                            .post(chunkBody)
                            .build()
                    )
                    offset += chunkLen
                } else {
                    val finishArg = JSONObject().apply {
                        put("cursor", JSONObject().put("session_id", sessionId).put("offset", offset))
                        put(
                            "commit",
                            JSONObject().apply {
                                put("path", destPath)
                                put("mode", "overwrite")
                                put("autorename", true)
                                put("mute", false)
                            }
                        )
                    }.toString()
                    val meta = executeJson(
                        authorizedBuilder("$CONTENT_BASE/files/upload_session/finish", account.accessToken)
                            .header("Dropbox-API-Arg", CloudOAuthHelper.escapeDropboxHeaderJson(finishArg))
                            .post(chunkBody)
                            .build()
                    )
                    return@runCatching parseUploadedMeta(meta, destPath, parentFolderId)
                }
            }

            error("Dropbox chunked upload did not complete")
        }
    }

    private fun parseUploadedMeta(meta: JSONObject, fallbackPath: String, parentFolderId: String): CloudNode {
        val pathDisplay = meta.optString("path_display", fallbackPath)
        return CloudNode(
            id = pathDisplay,
            name = meta.optString("name", pathDisplay.substringAfterLast('/')),
            isDirectory = false,
            sizeBytes = meta.optLong("size", 0L),
            modifiedAtMs = CloudOAuthHelper.parseIso8601ToEpochMs(meta.optString("server_modified", "")),
            parentId = normalizeDropboxFolderPath(parentFolderId),
            pathDisplay = CloudOAuthHelper.normalizeDisplayPath(pathDisplay)
        )
    }

    private fun normalizeDropboxFolderPath(folderId: String): String {
        val trimmed = folderId.trim()
        if (trimmed.isEmpty() || trimmed == "/") return ""
        val clean = trimmed.trimEnd('/')
        return if (clean.startsWith("/")) clean else "/$clean"
    }

    private fun normalizeDropboxItemPath(itemId: String): String {
        val trimmed = itemId.trim().trimEnd('/')
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    private fun joinDropboxPath(parentFolderId: String, name: String): String {
        val parent = normalizeDropboxFolderPath(parentFolderId)
        val cleanName = name.trim().replace('/', '_')
        return if (parent.isEmpty()) "/$cleanName" else "$parent/$cleanName"
    }

    private fun authorizedBuilder(url: String, accessToken: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $accessToken")

    private fun executeJson(request: Request): JSONObject {
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw CloudHttpException(resp.code, extractError(resp.code, raw))
            }
            return if (raw.isBlank() || raw.trim() == "null") JSONObject() else JSONObject(raw)
        }
    }

    private fun extractError(code: Int, rawBody: String?): String {
        val parsed = runCatching {
            val root = JSONObject(rawBody.orEmpty())
            root.optString("error_summary").takeIf { it.isNotBlank() }
                ?: root.optString("error_description").takeIf { it.isNotBlank() }
                ?: root.optString("error").takeIf { it.isNotBlank() }
        }.getOrNull()
        return parsed ?: "Dropbox request failed (HTTP $code)"
    }

    private fun buildAccountId(email: String): String =
        if (email.isNotBlank()) "dropbox:${email.trim().lowercase(Locale.ROOT)}"
        else "dropbox:${UUID.randomUUID().toString().take(8)}"

    companion object {
        private const val API_BASE = "https://api.dropboxapi.com/2"
        private const val CONTENT_BASE = "https://content.dropboxapi.com/2"
        private const val SIMPLE_UPLOAD_LIMIT_BYTES = 8L * 1024L * 1024L
        private const val SESSION_CHUNK_BYTES = 4L * 1024L * 1024L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}
