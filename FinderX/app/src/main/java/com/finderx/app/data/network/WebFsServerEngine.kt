package com.finderx.app.data.network

import android.content.Context
import android.util.Base64
import android.webkit.MimeTypeMap
import com.finderx.app.data.model.ServerLogEntry
import com.finderx.app.data.model.ServerRuntimeState
import com.finderx.app.data.model.WebFsServerConfig
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WebFsServerEngine(private val context: Context) {

    private var server: EmbeddedWebFsHttpd? = null
    private val _state = MutableStateFlow(ServerRuntimeState())
    val state: StateFlow<ServerRuntimeState> = _state.asStateFlow()

    fun start(config: WebFsServerConfig) {
        if (_state.value.isRunning) return
        val rootDir = File(config.rootPath).canonicalFile
        if (!rootDir.exists() || !rootDir.isDirectory) {
            _state.update { it.copy(errorMessage = "Invalid WebFS root folder: ${config.rootPath}") }
            return
        }
        try {
            val httpd = EmbeddedWebFsHttpd(config, rootDir)
            httpd.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            server = httpd
            val ip = FtpServerEngine.resolveLocalIpAddress()
            val url = "http://$ip:${config.port}"
            val davUrl = "$url/dav/"
            _state.value = ServerRuntimeState(
                isRunning = true, addressUrl = url, webDavUrl = davUrl,
                logs = listOf(ServerLogEntry(clientAddress = "server", message = "WebFS started at $url (WebDAV: $davUrl)"))
            )
        } catch (e: Exception) {
            _state.update { it.copy(isRunning = false, errorMessage = "Failed to start WebFS: ${e.message}") }
        }
    }

    fun stop() {
        runCatching { server?.stop() }; server = null
        appendLog("server", "WebFS server stopped")
        _state.update { it.copy(isRunning = false) }
    }

    fun clearLogs() { _state.update { it.copy(logs = emptyList()) } }

    private fun appendLog(client: String, message: String, isError: Boolean = false) {
        val entry = ServerLogEntry(clientAddress = client, message = message, isError = isError)
        _state.update { cur -> cur.copy(logs = (listOf(entry) + cur.logs).take(200)) }
    }

    private inner class EmbeddedWebFsHttpd(private val config: WebFsServerConfig, private val rootDir: File) : NanoHTTPD(config.port) {

        private val httpDateFmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }

        override fun serve(session: IHTTPSession): Response {
            val clientIp = session.remoteIpAddress ?: "client"
            val uri = session.uri ?: "/"
            val method = session.method
            if (config.requireAuth && !isAuthorized(session)) {
                return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Authentication required").apply {
                    addHeader("WWW-Authenticate", "Basic realm=\"FinderX WebFS\"")
                }
            }
            return try {
                when {
                    uri == "/" || uri == "/index.html" -> serveWebUi()
                    uri.startsWith("/api/") -> handleApi(session, uri, method, clientIp)
                    uri == "/dav" || uri.startsWith("/dav/") -> handleWebDav(session, uri, method, clientIp)
                    else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                }
            } catch (e: SecurityException) {
                appendLog(clientIp, "Blocked request: ${e.message}", true)
                newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, e.message ?: "Forbidden")
            } catch (e: Exception) {
                appendLog(clientIp, "Error on $method $uri: ${e.message}", true)
                newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.message ?: "Server error")
            }
        }

        private fun serveWebUi(): Response {
            val html = context.assets.open("webfs/index.html").bufferedReader().use { it.readText() }
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
        }

        private fun handleApi(session: IHTTPSession, uri: String, method: Method, clientIp: String): Response {
            val params = session.parameters
            val relPath = params["path"]?.firstOrNull().orEmpty()
            return when (uri) {
                "/api/list" -> {
                    val dir = resolveSafe(relPath)
                    if (!dir.exists() || !dir.isDirectory) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Directory not found")
                    val arr = JSONArray()
                    dir.listFiles()?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })?.forEach { f ->
                        arr.put(JSONObject().apply { put("name", f.name); put("isDirectory", f.isDirectory); put("size", if (f.isDirectory) 0L else f.length()); put("lastModified", f.lastModified()) })
                    }
                    val payload = JSONObject().apply { put("readOnly", config.readOnly); put("path", relPath); put("items", arr) }
                    appendLog(clientIp, "LIST /$relPath")
                    newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", payload.toString())
                }
                "/api/download" -> {
                    val file = resolveSafe(relPath)
                    if (!file.exists() || !file.isFile) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found")
                    appendLog(clientIp, "DOWNLOAD ${file.name}")
                    newFixedLengthResponse(Response.Status.OK, guessMime(file.name), FileInputStream(file), file.length()).apply {
                        addHeader("Content-Disposition", "attachment; filename=\"${file.name}\"")
                    }
                }
                "/api/zip" -> {
                    val target = resolveSafe(relPath)
                    if (!target.exists()) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Folder not found")
                    val zipTemp = File(context.cacheDir, "webfs_zip_${System.currentTimeMillis()}.zip")
                    ZipOutputStream(FileOutputStream(zipTemp)).use { zos -> zipFolderRecursive(target, target.name.ifBlank { "root" }, zos) }
                    appendLog(clientIp, "ZIP DOWNLOAD ${target.name}.zip")
                    val fis = object : FileInputStream(zipTemp) { override fun close() { super.close(); zipTemp.delete() } }
                    newFixedLengthResponse(Response.Status.OK, "application/zip", fis, zipTemp.length()).apply {
                        addHeader("Content-Disposition", "attachment; filename=\"${target.name.ifBlank { "finderx_root" }}.zip\"")
                    }
                }
                "/api/upload" -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only mode")
                    if (method != Method.POST && method != Method.PUT) return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "POST required")
                    val fileName = params["name"]?.firstOrNull()?.replace("/", "_")?.trim() ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing name")
                    resolveSafe(relPath).mkdirs()
                    val destFile = resolveSafe(if (relPath.isBlank()) fileName else "$relPath/$fileName")
                    val len = session.headers["content-length"]?.toLongOrNull() ?: 0L
                    writeExactBytes(session.inputStream, destFile, len)
                    appendLog(clientIp, "UPLOAD $fileName ($len B)")
                    newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "Uploaded")
                }
                "/api/mkdir" -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only mode")
                    val name = params["name"]?.firstOrNull()?.replace("/", "_")?.trim() ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing name")
                    val target = resolveSafe(if (relPath.isBlank()) name else "$relPath/$name")
                    if (target.mkdirs()) { appendLog(clientIp, "MKDIR $name"); newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "Created") }
                    else newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Could not create folder")
                }
                "/api/rename" -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only mode")
                    val newName = params["newName"]?.firstOrNull()?.replace("/", "_")?.trim() ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing newName")
                    val src = resolveSafe(relPath)
                    val dst = File(src.parentFile, newName).canonicalFile
                    ensureInsideRoot(dst)
                    if (src.renameTo(dst)) { appendLog(clientIp, "RENAME ${src.name} -> $newName"); newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "Renamed") }
                    else newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Rename failed")
                }
                "/api/delete" -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only mode")
                    val target = resolveSafe(relPath)
                    if (target == rootDir) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Cannot delete root")
                    if (target.deleteRecursively()) { appendLog(clientIp, "DELETE ${target.name}"); newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "Deleted") }
                    else newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Delete failed")
                }
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Unknown endpoint")
            }
        }

        private fun handleWebDav(session: IHTTPSession, uri: String, method: Method, clientIp: String): Response {
            val decodedRel = URLDecoder.decode(uri.removePrefix("/dav").trimStart('/'), "UTF-8")
            val target = resolveSafe(decodedRel)
            return when (method) {
                Method.OPTIONS -> newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "").apply {
                    addHeader("DAV", "1, 2"); addHeader("MS-Author-Via", "DAV")
                    addHeader("Allow", "OPTIONS, GET, HEAD, PUT, DELETE, PROPFIND, MKCOL, MOVE, COPY")
                }
                Method.PROPFIND -> {
                    if (!target.exists()) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                    appendLog(clientIp, "WebDAV PROPFIND /$decodedRel")
                    newFixedLengthResponse(Response.Status.MULTI_STATUS, "application/xml; charset=utf-8", buildPropfindXml(target, session.headers["depth"] ?: "1"))
                }
                Method.GET, Method.HEAD -> {
                    if (!target.exists()) return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                    if (target.isDirectory) return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "WebDAV Directory")
                    val mime = guessMime(target.name)
                    if (method == Method.HEAD) newFixedLengthResponse(Response.Status.OK, mime, "").apply { addHeader("Content-Length", target.length().toString()) }
                    else { appendLog(clientIp, "WebDAV GET ${target.name}"); newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(target), target.length()) }
                }
                Method.PUT -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only")
                    target.parentFile?.mkdirs()
                    val len = session.headers["content-length"]?.toLongOrNull() ?: 0L
                    writeExactBytes(session.inputStream, target, len)
                    appendLog(clientIp, "WebDAV PUT ${target.name} ($len B)")
                    newFixedLengthResponse(Response.Status.CREATED, MIME_PLAINTEXT, "Created")
                }
                Method.MKCOL -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only")
                    if (target.mkdirs()) { appendLog(clientIp, "WebDAV MKCOL ${target.name}"); newFixedLengthResponse(Response.Status.CREATED, MIME_PLAINTEXT, "Created") }
                    else newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "Could not create")
                }
                Method.DELETE -> {
                    if (config.readOnly || target == rootDir) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
                    if (target.deleteRecursively()) { appendLog(clientIp, "WebDAV DELETE ${target.name}"); newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "") }
                    else newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Delete failed")
                }
                Method.MOVE, Method.COPY -> {
                    if (config.readOnly) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Read-only")
                    val destHeader = session.headers["destination"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing Destination")
                    val davIdx = destHeader.indexOf("/dav")
                    val destRel = if (davIdx >= 0) URLDecoder.decode(destHeader.substring(davIdx + 4).trimStart('/'), "UTF-8") else return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid Destination")
                    val destFile = resolveSafe(destRel); destFile.parentFile?.mkdirs()
                    val ok = if (method == Method.MOVE) target.renameTo(destFile) else target.copyRecursively(destFile, overwrite = true)
                    if (ok) newFixedLengthResponse(Response.Status.CREATED, MIME_PLAINTEXT, "OK") else newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Failed")
                }
                else -> newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "Not allowed")
            }
        }

        private fun buildPropfindXml(target: File, depth: String): String {
            val entries = mutableListOf(target)
            if (target.isDirectory && depth != "0") target.listFiles()?.forEach { entries += it }
            val sb = StringBuilder("""<?xml version="1.0" encoding="utf-8"?><d:multistatus xmlns:d="DAV:">""")
            for (file in entries) {
                val rel = file.canonicalPath.removePrefix(rootDir.canonicalPath).replace('\\', '/').trimStart('/')
                val encodedHref = "/dav/" + rel.split('/').filter { it.isNotEmpty() }.joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                val href = if (file.isDirectory && !encodedHref.endsWith("/")) "$encodedHref/" else encodedHref
                sb.append("<d:response><d:href>").append(escapeXml(href)).append("</d:href><d:propstat><d:prop>")
                sb.append("<d:displayname>").append(escapeXml(file.name.ifEmpty { "FinderX" })).append("</d:displayname>")
                sb.append("<d:getlastmodified>").append(httpDateFmt.format(Date(file.lastModified()))).append("</d:getlastmodified>")
                if (file.isDirectory) sb.append("<d:resourcetype><d:collection/></d:resourcetype>")
                else sb.append("<d:resourcetype/><d:getcontentlength>").append(file.length()).append("</d:getcontentlength><d:getcontenttype>").append(escapeXml(guessMime(file.name))).append("</d:getcontenttype>")
                sb.append("</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>")
            }
            sb.append("</d:multistatus>")
            return sb.toString()
        }

        private fun writeExactBytes(input: java.io.InputStream, dest: File, contentLength: Long) {
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(64 * 1024); var rem = contentLength
                while (rem > 0L) {
                    val read = input.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                    if (read <= 0) break; out.write(buf, 0, read); rem -= read
                }
            }
        }

        private fun zipFolderRecursive(file: File, entryPath: String, zos: ZipOutputStream) {
            if (file.isDirectory) file.listFiles()?.forEach { zipFolderRecursive(it, "$entryPath/${it.name}", zos) }
            else { zos.putNextEntry(ZipEntry(entryPath)); FileInputStream(file).use { it.copyTo(zos, 32 * 1024) }; zos.closeEntry() }
        }

        private fun isAuthorized(session: IHTTPSession): Boolean {
            val h = session.headers["authorization"] ?: return false
            if (!h.startsWith("Basic ", true)) return false
            val dec = runCatching { String(Base64.decode(h.substring(6).trim(), Base64.DEFAULT), Charsets.UTF_8) }.getOrNull() ?: return false
            return dec == "${config.username}:${config.password}"
        }

        private fun resolveSafe(relPath: String): File = File(rootDir, relPath.trimStart('/')).canonicalFile.also(::ensureInsideRoot)
        private fun ensureInsideRoot(file: File) { if (file.path != rootDir.path && !file.path.startsWith(rootDir.path + File.separator)) throw SecurityException("Path traversal blocked") }
        private fun guessMime(name: String): String = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT)) ?: "application/octet-stream"
        private fun escapeXml(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }
}
