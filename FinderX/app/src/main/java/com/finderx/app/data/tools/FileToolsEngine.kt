package com.finderx.app.data.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Environment
import com.finderx.app.data.model.BatchRenamePreview
import com.finderx.app.data.model.BatchRenameRule
import com.finderx.app.data.model.CaseTransform
import com.finderx.app.data.model.CloudProviderStub
import com.finderx.app.data.model.DuplicateGroup
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.JunkItem
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

class FileToolsEngine(private val context: Context) {

    suspend fun findDuplicates(rootPath: String = Environment.getExternalStorageDirectory().absolutePath, minSizeBytes: Long = 1024L): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val bySize = mutableMapOf<Long, MutableList<File>>()
        fun scan(dir: File, depth: Int) {
            if (depth > 14) return
            dir.listFiles()?.forEach { c ->
                if (c.name == "Android" && depth == 0) return@forEach
                if (c.isDirectory) scan(c, depth + 1) else if (c.isFile && c.length() >= minSizeBytes) bySize.getOrPut(c.length()) { mutableListOf() }.add(c)
            }
        }
        scan(File(rootPath), 0)
        val groups = mutableListOf<DuplicateGroup>()
        for ((size, candidates) in bySize) {
            if (candidates.size < 2) continue
            val byHash = mutableMapOf<String, MutableList<File>>()
            candidates.forEach { f -> runCatching { sha256(f) }.getOrNull()?.let { h -> byHash.getOrPut(h) { mutableListOf() }.add(f) } }
            byHash.forEach { (hash, matches) ->
                if (matches.size >= 2) groups += DuplicateGroup(hash, size, matches.map { f -> FileItem(f.absolutePath, f.name, false, f.length(), f.lastModified(), extension = f.extension.lowercase(Locale.ROOT)) })
            }
        }
        groups.sortedByDescending { it.reclaimableBytes }
    }

    suspend fun findLargeFiles(rootPath: String = Environment.getExternalStorageDirectory().absolutePath, minSizeBytes: Long = 50L * 1024L * 1024L): List<FileItem> = withContext(Dispatchers.IO) {
        val found = mutableListOf<FileItem>()
        fun scan(dir: File, depth: Int) {
            if (depth > 14) return
            dir.listFiles()?.forEach { c ->
                if (c.isDirectory) scan(c, depth + 1)
                else if (c.isFile && c.length() >= minSizeBytes) found += FileItem(c.absolutePath, c.name, false, c.length(), c.lastModified(), extension = c.extension.lowercase(Locale.ROOT))
            }
        }
        scan(File(rootPath), 0)
        found.sortedByDescending { it.size }.take(150)
    }

    suspend fun scanJunkFiles(rootPath: String = Environment.getExternalStorageDirectory().absolutePath): List<JunkItem> = withContext(Dispatchers.IO) {
        val junk = mutableListOf<JunkItem>()
        val junkExts = setOf("tmp", "temp", "log", "bak", "old", "cache")
        context.cacheDir.listFiles()?.forEach { f ->
            val size = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
            if (size > 0L) junk += JunkItem(f.absolutePath, f.name, "FinderX preview & temp cache", size)
        }
        fun scan(dir: File, depth: Int) {
            if (depth > 8 || junk.size > 300) return
            dir.listFiles()?.forEach { c ->
                if (c.name == "Android" && depth == 0) return@forEach
                when {
                    c.isDirectory && c.name == ".thumbnails" -> {
                        val size = c.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                        if (size > 0L) junk += JunkItem(c.absolutePath, ".thumbnails", "Thumbnail cache folder", size)
                    }
                    c.isDirectory && (c.list()?.isEmpty() == true) && depth > 0 -> junk += JunkItem(c.absolutePath, c.name, "Empty folder", 0L)
                    c.isFile && c.extension.lowercase(Locale.ROOT) in junkExts -> junk += JunkItem(c.absolutePath, c.name, "Temporary / log file", c.length())
                    c.isDirectory -> scan(c, depth + 1)
                }
            }
        }
        scan(File(rootPath), 0)
        junk.sortedByDescending { it.sizeBytes }
    }

    suspend fun cleanJunkItems(items: List<JunkItem>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var count = 0; var freed = 0L
        items.forEach { if (File(it.path).deleteRecursively()) { count++; freed += it.sizeBytes } }
        count to freed
    }

    fun previewBatchRename(items: List<FileItem>, rule: BatchRenameRule): List<BatchRenamePreview> = items.mapIndexed { idx, item ->
        val dot = if (item.isDirectory) -1 else item.name.lastIndexOf('.')
        val origBase = if (dot > 0) item.name.substring(0, dot) else item.name
        val ext = if (dot > 0) item.name.substring(dot) else ""
        var base = origBase
        if (rule.findText.isNotEmpty()) {
            base = if (rule.useRegex) runCatching { Regex(rule.findText).replace(base, rule.replaceText) }.getOrDefault(base)
            else base.replace(rule.findText, rule.replaceText)
        }
        base = "${rule.prefix}$base${rule.suffix}"
        if (rule.addCounter) base = "${base}_${(rule.counterStart + idx).toString().padStart(rule.counterPadding.coerceIn(1, 6), '0')}"
        base = when (rule.caseTransform) {
            CaseTransform.NONE -> base
            CaseTransform.LOWERCASE -> base.lowercase(Locale.ROOT)
            CaseTransform.UPPERCASE -> base.uppercase(Locale.ROOT)
            CaseTransform.TITLE -> base.split(" ", "_", "-").joinToString(" ") { p -> p.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) } }
        }
        BatchRenamePreview(item, (base.trim().ifEmpty { origBase }).replace("/", "_") + ext)
    }

    suspend fun applyBatchRename(previews: List<BatchRenamePreview>): Int = withContext(Dispatchers.IO) {
        var renamed = 0
        previews.forEach { p ->
            if (p.original.name != p.newName) {
                val src = File(p.original.path); val dst = File(src.parentFile, p.newName)
                if (src.exists() && !dst.exists() && src.renameTo(dst)) renamed++
            }
        }
        renamed
    }

    fun generateQrCode(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val m = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until sizePx) for (y in 0 until sizePx) setPixel(x, y, if (m[x, y]) Color.BLACK else Color.WHITE)
        }
    }.getOrNull()

    fun getCloudProviderStubs(): List<CloudProviderStub> = listOf(
        CloudProviderStub("gdrive", "Google Drive", "Browse and sync Drive folders via OAuth 2.0"),
        CloudProviderStub("dropbox", "Dropbox", "Access Dropbox files directly in FinderX panes"),
        CloudProviderStub("onedrive", "OneDrive", "Connect Microsoft Graph cloud storage"),
        CloudProviderStub("nextcloud", "Nextcloud / ownCloud", "Use built-in WebDAV client right now for full access!")
    )

    private fun sha256(file: File): String {
        val d = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { inp -> while (true) { val r = inp.read(buf); if (r <= 0) break; d.update(buf, 0, r) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}
