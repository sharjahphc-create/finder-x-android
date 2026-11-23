package com.finderx.app.data.network

import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.NetworkProtocol
import com.finderx.app.data.model.SavedServer
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import jcifs.context.SingletonContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class RemoteFileClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build()

    suspend fun testConnection(server: SavedServer): Result<Unit> =
        listDirectory(server, server.basePath.ifBlank { "/" }).map { Unit }

    suspend fun listDirectory(server: SavedServer, remotePath: String): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            when (server.protocol) {
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> listFtp(server, remotePath)
                NetworkProtocol.SFTP -> listSftp(server, remotePath)
                NetworkProtocol.SMB -> listSmb(server, remotePath)
                NetworkProtocol.WEBDAV -> listWebDav(server, remotePath)
            }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    suspend fun downloadFile(server: SavedServer, remotePath: String, localTarget: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            localTarget.parentFile?.mkdirs()
            when (server.protocol) {
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtp(server) { ftp -> FileOutputStream(localTarget).use { if (!ftp.retrieveFile(remotePath, it)) error("FTP download failed") } }
                NetworkProtocol.SFTP -> withSftp(server) { sftp -> FileOutputStream(localTarget).use { sftp.get(remotePath, it) } }
                NetworkProtocol.SMB -> smbFile(server, remotePath).inputStream.use { inp -> FileOutputStream(localTarget).use { inp.copyTo(it, 64 * 1024) } }
                NetworkProtocol.WEBDAV -> httpClient.newCall(webDavRequestBuilder(server, remotePath).get().build()).execute().use { res ->
                    if (!res.isSuccessful) error("WebDAV download failed (${res.code})")
                    res.body?.byteStream()?.use { inp -> FileOutputStream(localTarget).use { inp.copyTo(it, 64 * 1024) } }
                }
            }
            localTarget
        }
    }

    suspend fun uploadFile(server: SavedServer, localSource: File, remoteDir: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val targetRemote = joinRemotePath(remoteDir, localSource.name)
            when (server.protocol) {
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtp(server) { ftp -> FileInputStream(localSource).use { if (!ftp.storeFile(targetRemote, it)) error("FTP upload failed") } }
                NetworkProtocol.SFTP -> withSftp(server) { sftp -> FileInputStream(localSource).use { sftp.put(it, targetRemote) } }
                NetworkProtocol.SMB -> FileInputStream(localSource).use { inp -> smbFile(server, targetRemote).outputStream.use { inp.copyTo(it, 64 * 1024) } }
                NetworkProtocol.WEBDAV -> httpClient.newCall(webDavRequestBuilder(server, targetRemote).put(localSource.asRequestBody("application/octet-stream".toMediaType())).build()).execute().use { res ->
                    if (!res.isSuccessful) error("WebDAV upload failed (${res.code})")
                }
            }
            Unit
        }
    }

    suspend fun createDirectory(server: SavedServer, parentPath: String, folderName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val full = joinRemotePath(parentPath, folderName)
            when (server.protocol) {
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtp(server) { it.makeDirectory(full) }
                NetworkProtocol.SFTP -> withSftp(server) { it.mkdir(full) }
                NetworkProtocol.SMB -> smbFile(server, "$full/").mkdirs()
                NetworkProtocol.WEBDAV -> httpClient.newCall(webDavRequestBuilder(server, full).method("MKCOL", ByteArray(0).toRequestBody(null)).build()).execute().use { res ->
                    if (!res.isSuccessful) error("WebDAV MKCOL failed (${res.code})")
                }
            }
            Unit
        }
    }

    suspend fun delete(server: SavedServer, remotePath: String, isDirectory: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (server.protocol) {
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtp(server) { if (isDirectory) it.removeDirectory(remotePath) else it.deleteFile(remotePath) }
                NetworkProtocol.SFTP -> withSftp(server) { if (isDirectory) it.rmdir(remotePath) else it.rm(remotePath) }
                NetworkProtocol.SMB -> smbFile(server, if (isDirectory) "$remotePath/" else remotePath).delete()
                NetworkProtocol.WEBDAV -> httpClient.newCall(webDavRequestBuilder(server, remotePath).delete().build()).execute().use { res ->
                    if (!res.isSuccessful) error("WebDAV DELETE failed (${res.code})")
                }
            }
            Unit
        }
    }

    private fun <T> withFtp(server: SavedServer, block: (FTPClient) -> T): T {
        val client = if (server.protocol == NetworkProtocol.FTPS) FTPSClient("TLS", false) else FTPClient()
        client.connectTimeout = 12_000; client.defaultTimeout = 15_000
        try {
            client.connect(server.host, server.port)
            if (!client.login(server.username.ifBlank { "anonymous" }, if (server.username.isBlank()) "finderx@local" else server.password)) error("FTP auth failed")
            client.enterLocalPassiveMode(); client.setFileType(FTP.BINARY_FILE_TYPE)
            return block(client)
        } finally { runCatching { if (client.isConnected) { client.logout(); client.disconnect() } } }
    }

    private fun listFtp(server: SavedServer, path: String): List<FileItem> = withFtp(server) { ftp ->
        val clean = path.ifBlank { "/" }
        (ftp.listFiles(clean) ?: emptyArray()).filterNotNull().filter { it.name != "." && it.name != ".." }.map { f ->
            FileItem(joinRemotePath(clean, f.name), f.name, f.isDirectory, f.size, f.timestamp?.timeInMillis ?: 0L,
                extension = if (f.isDirectory) "" else f.name.substringAfterLast('.', "").lowercase(Locale.ROOT), isRemote = true, remoteServerId = server.id)
        }
    }

    private fun <T> withSftp(server: SavedServer, block: (ChannelSftp) -> T): T {
        val session = JSch().getSession(server.username, server.host, server.port)
        session.setPassword(server.password); session.setConfig("StrictHostKeyChecking", "no"); session.connect(12_000)
        val channel = session.openChannel("sftp") as ChannelSftp; channel.connect(12_000)
        return try { block(channel) } finally { runCatching { channel.disconnect() }; runCatching { session.disconnect() } }
    }

    private fun listSftp(server: SavedServer, path: String): List<FileItem> = withSftp(server) { sftp ->
        val clean = path.ifBlank { "/" }
        sftp.ls(clean).filterIsInstance<ChannelSftp.LsEntry>().filter { it.filename != "." && it.filename != ".." }.map { e ->
            val isDir = e.attrs.isDir
            FileItem(joinRemotePath(clean, e.filename), e.filename, isDir, e.attrs.size, e.attrs.mTime * 1000L,
                extension = if (isDir) "" else e.filename.substringAfterLast('.', "").lowercase(Locale.ROOT), isRemote = true, remoteServerId = server.id)
        }
    }

    private fun smbFile(server: SavedServer, path: String): SmbFile {
        val url = "smb://${server.host}:${server.port}/${path.trimStart('/')}"
        val ctx = SingletonContext.getInstance().withCredentials(NtlmPasswordAuthenticator(server.smbDomain, server.username, server.password))
        return SmbFile(url, ctx)
    }

    private fun listSmb(server: SavedServer, path: String): List<FileItem> {
        val dir = smbFile(server, if (path.endsWith("/")) path else "$path/")
        return (dir.listFiles() ?: emptyArray()).map { child ->
            val isDir = child.isDirectory; val name = child.name.trimEnd('/')
            FileItem(joinRemotePath(path, name), name, isDir, if (isDir) 0L else child.length(), child.lastModified(),
                extension = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT), isRemote = true, remoteServerId = server.id)
        }
    }

    private fun webDavRequestBuilder(server: SavedServer, remotePath: String): Request.Builder {
        val scheme = if (server.useHttps) "https" else "http"
        val builder = Request.Builder().url("$scheme://${server.host}:${server.port}/${remotePath.trimStart('/')}")
        if (server.username.isNotBlank()) builder.header("Authorization", Credentials.basic(server.username, server.password))
        return builder
    }

    private fun listWebDav(server: SavedServer, remotePath: String): List<FileItem> {
        val cleanPath = remotePath.ifBlank { server.basePath.ifBlank { "/" } }
        val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:allprop/></d:propfind>""".toRequestBody("application/xml; charset=utf-8".toMediaType())
        val xml = httpClient.newCall(webDavRequestBuilder(server, cleanPath).header("Depth", "1").method("PROPFIND", body).build()).execute().use { res ->
            if (!res.isSuccessful && res.code != 207) error("WebDAV PROPFIND failed (${res.code})")
            res.body?.string().orEmpty()
        }
        val items = mutableListOf<FileItem>()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(StringReader(xml))
        var href = ""; var size = 0L; var isCol = false; var inResp = false; var tag = ""
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name.lowercase(Locale.ROOT)
                    if (tag == "response") { inResp = true; href = ""; size = 0L; isCol = false }
                    else if (inResp && tag == "collection") isCol = true
                }
                XmlPullParser.TEXT -> if (inResp) {
                    val t = parser.text.trim()
                    if (t.isNotEmpty()) when (tag) { "href" -> href = URLDecoder.decode(t, "UTF-8"); "getcontentlength" -> size = t.toLongOrNull() ?: 0L }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.lowercase(Locale.ROOT) == "response" && inResp) {
                        inResp = false
                        val normHref = href.trimEnd('/')
                        val normSelf = ("/" + cleanPath.trim('/')).trimEnd('/')
                        if (normHref.isNotEmpty() && normHref != normSelf) {
                            val name = normHref.substringAfterLast('/')
                            if (name.isNotEmpty()) items += FileItem(normHref, name, isCol, if (isCol) 0L else size, System.currentTimeMillis(),
                                extension = if (isCol) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT), isRemote = true, remoteServerId = server.id)
                        }
                    }
                    tag = ""
                }
            }
            ev = parser.next()
        }
        return items
    }

    private fun joinRemotePath(base: String, name: String): String = base.trimEnd('/').let { if (it.isEmpty()) "/$name" else "$it/$name" }
}
