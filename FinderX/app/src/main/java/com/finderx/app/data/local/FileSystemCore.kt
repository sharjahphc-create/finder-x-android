package com.finderx.app.data.local

import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.SearchQuery
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.TagColor
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure-JVM local filesystem engine helpers shared by [FileSystemRepository] and unit tests.
 */
object FileSystemCore {

    fun sortItems(items: List<FileItem>, field: SortField, order: SortOrder): List<FileItem> {
        val comparator: Comparator<FileItem> = when (field) {
            SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.SIZE -> compareBy<FileItem> { it.size }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.TYPE -> compareBy<FileItem> { it.category.name }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.extension }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val directed = if (order == SortOrder.ASCENDING) comparator else comparator.reversed()
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(directed))
    }

    fun resolveUniqueFile(dir: File, originalName: String): File {
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var index = 1
        var candidate = File(dir, "$base ($index)$ext")
        while (candidate.exists()) {
            index++
            candidate = File(dir, "$base ($index)$ext")
        }
        return candidate
    }

    fun guessMimeTypeFallback(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "application/octet-stream"
        return when (ext) {
            "txt", "md", "markdown", "kt", "kts", "java", "py", "rs", "go", "c", "h", "cpp", "cs",
            "swift", "dart", "sh", "bash", "yaml", "yml", "toml", "ini", "conf", "properties", "log", "sql" -> "text/plain"
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs", "ts" -> "application/javascript"
            "json" -> "application/json"
            "xml", "svg" -> "application/xml"
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "zip" -> "application/zip"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/vnd.rar"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }

    fun toFileItem(
        file: File,
        tagColor: TagColor? = null,
        mimeResolver: (String) -> String = ::guessMimeTypeFallback
    ): FileItem {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.extension.lowercase(Locale.ROOT)
        return FileItem(
            path = file.absolutePath,
            name = file.name.ifEmpty { file.absolutePath },
            isDirectory = isDir,
            size = if (isDir) 0L else file.length(),
            lastModified = file.lastModified(),
            isHidden = file.name.startsWith("."),
            extension = ext,
            mimeType = if (isDir) "inode/directory" else mimeResolver(file.name),
            childCount = if (isDir) file.list()?.size ?: 0 else 0,
            isReadable = file.canRead(),
            isWritable = file.canWrite(),
            tagColor = tagColor
        )
    }

    fun searchLocalFiles(
        rootPath: String,
        query: SearchQuery,
        showHidden: Boolean,
        tags: Map<String, TagColor> = emptyMap(),
        maxResults: Int = 500,
        mimeResolver: (String) -> String = ::guessMimeTypeFallback
    ): List<FileItem> {
        val root = File(rootPath)
        if (!root.exists()) return emptyList()
        val matches = mutableListOf<FileItem>()
        val nameNeedle = query.query.trim().lowercase(Locale.ROOT)
        val extNeedle = query.extensionFilter.trim().trimStart('.').lowercase(Locale.ROOT)

        fun visit(dir: File, depth: Int) {
            if (matches.size >= maxResults) return
            dir.listFiles()?.forEach { child ->
                if (matches.size >= maxResults) return
                if (!showHidden && child.name.startsWith(".")) return@forEach
                val ext = if (child.isDirectory) "" else child.extension.lowercase(Locale.ROOT)
                val size = if (child.isDirectory) 0L else child.length()
                val mod = child.lastModified()
                if ((nameNeedle.isEmpty() || child.name.lowercase(Locale.ROOT).contains(nameNeedle)) &&
                    (extNeedle.isEmpty() || ext == extNeedle) &&
                    (query.minSizeBytes == null || (!child.isDirectory && size >= query.minSizeBytes)) &&
                    (query.maxSizeBytes == null || (!child.isDirectory && size <= query.maxSizeBytes)) &&
                    (query.modifiedAfterMs == null || mod >= query.modifiedAfterMs) &&
                    (query.modifiedBeforeMs == null || mod <= query.modifiedBeforeMs)
                ) {
                    matches += toFileItem(child, tags[child.absolutePath], mimeResolver)
                }
                if (child.isDirectory && query.recursive && depth < 16) visit(child, depth + 1)
            }
        }
        visit(root, 0)
        return matches
    }

    suspend fun copyOrMoveLocal(
        source: File,
        destDir: File,
        isMove: Boolean,
        conflictResolver: suspend (String, String) -> ConflictResolution,
        onBytesCopied: (Long) -> Unit,
        isCancelled: () -> Boolean,
        waitWhilePaused: suspend () -> Unit
    ): TransferOutcome {
        val wasDirectory = source.isDirectory
        var replacedExisting = false
        var target = File(destDir, source.name)

        if (target.exists() && target.canonicalPath != source.canonicalPath) {
            when (conflictResolver(source.name, target.absolutePath)) {
                ConflictResolution.SKIP -> return TransferOutcome(
                    sourcePath = source.absolutePath,
                    targetPath = target.absolutePath,
                    isDirectory = wasDirectory,
                    size = 0L,
                    lastModified = 0L,
                    skipped = true,
                    replacedExisting = false
                )
                ConflictResolution.REPLACE -> {
                    target.deleteRecursively()
                    replacedExisting = true
                }
                ConflictResolution.KEEP_BOTH -> target = resolveUniqueFile(destDir, source.name)
            }
        } else if (target.canonicalPath == source.canonicalPath) {
            if (isMove) {
                return TransferOutcome(
                    sourcePath = source.absolutePath,
                    targetPath = target.absolutePath,
                    isDirectory = wasDirectory,
                    size = 0L,
                    lastModified = 0L,
                    skipped = true,
                    replacedExisting = false
                )
            }
            target = resolveUniqueFile(destDir, source.name)
        }

        if (isMove && source.renameTo(target)) {
            val size = if (target.isFile) target.length() else 0L
            onBytesCopied(size)
            return TransferOutcome(
                sourcePath = source.absolutePath,
                targetPath = target.absolutePath,
                isDirectory = target.isDirectory,
                size = size,
                lastModified = target.lastModified(),
                skipped = false,
                replacedExisting = replacedExisting
            )
        }

        copyRecursive(source, target, onBytesCopied, isCancelled, waitWhilePaused)
        if (isCancelled()) {
            return TransferOutcome(
                sourcePath = source.absolutePath,
                targetPath = target.absolutePath,
                isDirectory = wasDirectory,
                size = 0L,
                lastModified = 0L,
                skipped = true,
                replacedExisting = replacedExisting
            )
        }
        if (isMove) source.deleteRecursively()
        return TransferOutcome(
            sourcePath = source.absolutePath,
            targetPath = target.absolutePath,
            isDirectory = target.isDirectory,
            size = if (target.isFile) target.length() else 0L,
            lastModified = target.lastModified(),
            skipped = false,
            replacedExisting = replacedExisting
        )
    }

    private suspend fun copyRecursive(
        src: File,
        dst: File,
        onBytesCopied: (Long) -> Unit,
        isCancelled: () -> Boolean,
        waitWhilePaused: suspend () -> Unit
    ) {
        if (isCancelled()) return
        waitWhilePaused()
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                if (!isCancelled()) {
                    copyRecursive(child, File(dst, child.name), onBytesCopied, isCancelled, waitWhilePaused)
                }
            }
        } else {
            dst.parentFile?.mkdirs()
            val buf = ByteArray(64 * 1024)
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    while (true) {
                        if (isCancelled()) break
                        waitWhilePaused()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        onBytesCopied(read.toLong())
                    }
                }
            }
            if (isCancelled()) dst.delete()
        }
    }

    fun computeDigest(file: File, algorithm: String): String {
        val md = MessageDigest.getInstance(algorithm)
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
