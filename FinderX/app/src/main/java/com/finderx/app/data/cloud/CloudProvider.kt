package com.finderx.app.data.cloud

import com.finderx.app.data.model.CloudAccount
import com.finderx.app.data.model.CloudAccountProfile
import com.finderx.app.data.model.CloudNode
import com.finderx.app.data.model.CloudProviderType
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

class CloudHttpException(
    val statusCode: Int,
    override val message: String
) : IOException(message)

interface CloudProvider {
    val type: CloudProviderType
    val clientId: String
    val isConfigured: Boolean
        get() = CloudOAuthHelper.isValidClientId(clientId)

    suspend fun exchangeAuthCode(code: String, codeVerifier: String): Result<CloudAccount>
    suspend fun refreshAccessToken(account: CloudAccount): Result<CloudAccount>
    suspend fun getAccountProfile(accessToken: String): Result<CloudAccountProfile>

    suspend fun listChildren(account: CloudAccount, folderId: String, displayPath: String = "/"): Result<List<CloudNode>>
    suspend fun createFolder(account: CloudAccount, parentFolderId: String, name: String): Result<CloudNode>
    suspend fun renameItem(account: CloudAccount, itemId: String, newName: String): Result<CloudNode>
    suspend fun deleteItem(account: CloudAccount, itemId: String): Result<Unit>

    suspend fun downloadFile(
        account: CloudAccount,
        itemId: String,
        targetFile: File,
        onBytesProgress: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        waitWhilePaused: suspend () -> Unit = {}
    ): Result<File>

    suspend fun uploadFile(
        account: CloudAccount,
        parentFolderId: String,
        localFile: File,
        remoteName: String = localFile.name,
        onBytesProgress: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        waitWhilePaused: suspend () -> Unit = {}
    ): Result<CloudNode>
}

/**
 * Streams a contiguous byte slice `[offset, offset + length)` of a local [File] to OkHttp
 * without buffering the full chunk in memory, reporting bytes written and honoring cancellation.
 */
internal class FileSliceRequestBody(
    private val file: File,
    private val offset: Long,
    private val length: Long,
    private val mediaType: MediaType,
    private val onBytesProgress: (Long) -> Unit,
    private val isCancelled: () -> Boolean
) : RequestBody() {

    override fun contentType(): MediaType = mediaType

    override fun contentLength(): Long = length

    override fun writeTo(sink: BufferedSink) {
        if (length <= 0L) return
        val buffer = ByteArray(64 * 1024)
        var remaining = length
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            while (remaining > 0L) {
                if (isCancelled()) throw IOException("Transfer cancelled")
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = raf.read(buffer, 0, toRead)
                if (read <= 0) break
                sink.write(buffer, 0, read)
                remaining -= read
                onBytesProgress(read.toLong())
            }
        }
    }
}
