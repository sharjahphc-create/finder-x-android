package com.finderx.app.data.archive

import com.finderx.app.data.model.ArchiveEntryItem
import com.finderx.app.data.model.ArchiveFormat
import com.finderx.app.data.model.ArchiveProgress
import com.finderx.app.data.model.FileItem
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

class ArchiveManager {

    fun detectFormat(file: File): ArchiveFormat? {
        val lower = file.name.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveFormat.TAR_GZ
            lower.endsWith(".zip") || lower.endsWith(".jar") -> ArchiveFormat.ZIP
            lower.endsWith(".rar") -> ArchiveFormat.RAR
            lower.endsWith(".7z") -> ArchiveFormat.SEVEN_Z
            lower.endsWith(".tar") -> ArchiveFormat.TAR
            lower.endsWith(".gz") -> ArchiveFormat.GZ
            lower.endsWith(".bz2") -> ArchiveFormat.BZ2
            lower.endsWith(".xz") -> ArchiveFormat.XZ
            else -> null
        }
    }

    suspend fun listAllEntries(archiveFile: File, password: String? = null): Result<List<ArchiveEntryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            when (detectFormat(archiveFile)) {
                ArchiveFormat.ZIP -> listZipEntries(archiveFile, password)
                ArchiveFormat.RAR -> listRarEntries(archiveFile, password)
                ArchiveFormat.SEVEN_Z -> listSevenZEntries(archiveFile, password)
                ArchiveFormat.TAR -> listTarEntries(archiveFile, false)
                ArchiveFormat.TAR_GZ -> listTarEntries(archiveFile, true)
                ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
                    val inner = archiveFile.name.substringBeforeLast('.')
                    listOf(ArchiveEntryItem(inner, inner, false, archiveFile.length(), archiveFile.lastModified(), false))
                }
                null -> error("Unsupported archive format: ${archiveFile.name}")
            }
        }
    }

    suspend fun listVirtualDirectory(archiveFile: File, internalPrefix: String, password: String? = null): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        listAllEntries(archiveFile, password).map { entries ->
            val cleanPrefix = internalPrefix.trim('/').let { if (it.isEmpty()) "" else "$it/" }
            val folderNames = linkedSetOf<String>()
            val filesHere = mutableListOf<FileItem>()
            for (entry in entries) {
                val normalized = entry.fullPath.replace('\\', '/').trimStart('/')
                if (cleanPrefix.isNotEmpty() && !normalized.startsWith(cleanPrefix)) continue
                val relative = normalized.removePrefix(cleanPrefix).trimEnd('/')
                if (relative.isEmpty()) continue
                val slashIndex = relative.indexOf('/')
                if (slashIndex >= 0) folderNames += relative.substring(0, slashIndex)
                else if (entry.isDirectory) folderNames += relative
                else filesHere += FileItem(
                    path = "${archiveFile.absolutePath}!/$normalized", name = relative, isDirectory = false,
                    size = entry.uncompressedSize, lastModified = entry.lastModified,
                    extension = relative.substringAfterLast('.', "").lowercase(Locale.ROOT),
                    isArchiveEntry = true, archiveContainerPath = archiveFile.absolutePath, archiveInternalPath = normalized
                )
            }
            val folderItems = folderNames.sorted().map { folderName ->
                val fullInternal = "$cleanPrefix$folderName"
                FileItem("${archiveFile.absolutePath}!/$fullInternal", folderName, true, 0L, archiveFile.lastModified(), isArchiveEntry = true, archiveContainerPath = archiveFile.absolutePath, archiveInternalPath = fullInternal)
            }
            folderItems + filesHere.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
    }

    suspend fun extractArchive(
        archiveFile: File, destinationDir: File, password: String? = null,
        selectedInternalPaths: Set<String>? = null, onProgress: (ArchiveProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destinationDir.mkdirs()
            val canonicalDest = destinationDir.canonicalFile
            when (detectFormat(archiveFile)) {
                ArchiveFormat.ZIP -> extractZip(archiveFile, canonicalDest, password, selectedInternalPaths, onProgress, isCancelled)
                ArchiveFormat.RAR -> extractRar(archiveFile, canonicalDest, password, selectedInternalPaths, onProgress, isCancelled)
                ArchiveFormat.SEVEN_Z -> extractSevenZ(archiveFile, canonicalDest, password, selectedInternalPaths, onProgress, isCancelled)
                ArchiveFormat.TAR -> extractTar(archiveFile, canonicalDest, false, selectedInternalPaths, onProgress, isCancelled)
                ArchiveFormat.TAR_GZ -> extractTar(archiveFile, canonicalDest, true, selectedInternalPaths, onProgress, isCancelled)
                ArchiveFormat.GZ -> extractSingleStream(archiveFile, canonicalDest, ArchiveFormat.GZ, onProgress)
                ArchiveFormat.BZ2 -> extractSingleStream(archiveFile, canonicalDest, ArchiveFormat.BZ2, onProgress)
                ArchiveFormat.XZ -> extractSingleStream(archiveFile, canonicalDest, ArchiveFormat.XZ, onProgress)
                null -> error("Unsupported archive format: ${archiveFile.name}")
            }
            destinationDir
        }
    }

    suspend fun extractSingleEntryToCache(archiveFile: File, internalPath: String, cacheDir: File, password: String? = null): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedInternal = internalPath.replace('\\', '/').trimStart('/')
            if (normalizedInternal.isBlank()) error("Archive entry path is missing")
            if (!archiveFile.isFile) error("Archive file not found: ${archiveFile.name}")
            val previewBase = File(cacheDir, "archive_preview").apply { mkdirs() }
            val archiveKey = Integer.toHexString(archiveFile.absolutePath.hashCode())
            val cutoffMs = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            runCatching {
                previewBase.listFiles()?.forEach { child ->
                    if (child.name != archiveKey && child.lastModified() < cutoffMs) {
                        child.deleteRecursively()
                    }
                }
            }
            val previewRoot = File(previewBase, archiveKey).apply { mkdirs() }
            val canonicalRoot = previewRoot.canonicalFile
            val extracted = safeChildFile(canonicalRoot, normalizedInternal)
            if (extracted.isFile) {
                runCatching { extracted.delete() }
            }
            extractArchive(archiveFile, canonicalRoot, password, setOf(normalizedInternal)).getOrThrow()
            if (!extracted.isFile) error("Could not extract $internalPath from archive")
            runCatching { previewRoot.setLastModified(System.currentTimeMillis()) }
            extracted
        }
    }

    suspend fun createArchive(
        sources: List<File>, outputFile: File, format: ArchiveFormat, password: String? = null,
        onProgress: (ArchiveProgress) -> Unit = {}, isCancelled: () -> Boolean = { false }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (format == ArchiveFormat.RAR) {
                throw UnsupportedOperationException("RAR archive creation is not possible due to the proprietary format. Select ZIP (with AES-256), 7z, or TAR.GZ instead.")
            }
            outputFile.parentFile?.mkdirs()
            when (format) {
                ArchiveFormat.ZIP -> createZip(sources, outputFile, password, onProgress, isCancelled)
                ArchiveFormat.SEVEN_Z -> createSevenZ(sources, outputFile, onProgress, isCancelled)
                ArchiveFormat.TAR -> createTar(sources, outputFile, false, onProgress, isCancelled)
                ArchiveFormat.TAR_GZ -> createTar(sources, outputFile, true, onProgress, isCancelled)
                ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
                    val single = sources.firstOrNull { it.isFile } ?: error("Single-stream formats require a single file.")
                    compressSingleStream(single, outputFile, format, onProgress)
                }
                ArchiveFormat.RAR -> error("Unsupported")
            }
            outputFile
        }
    }

    suspend fun addToExistingZip(zipFileTarget: File, filesToAdd: List<File>, password: String? = null): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val zip = if (!password.isNullOrEmpty()) ZipFile(zipFileTarget, password.toCharArray()) else ZipFile(zipFileTarget)
            val params = buildZipParams(password)
            filesToAdd.forEach { if (it.isDirectory) zip.addFolder(it, params) else zip.addFile(it, params) }
            zipFileTarget
        }
    }

    private fun listZipEntries(file: File, password: String?): List<ArchiveEntryItem> {
        val zip = if (!password.isNullOrEmpty()) ZipFile(file, password.toCharArray()) else ZipFile(file)
        return zip.fileHeaders.map { h ->
            ArchiveEntryItem(h.fileName, h.fileName.trimEnd('/').substringAfterLast('/'), h.isDirectory, h.uncompressedSize, h.lastModifiedTimeEpoch, h.isEncrypted)
        }
    }

    private fun listRarEntries(file: File, password: String?): List<ArchiveEntryItem> {
        val archive = if (!password.isNullOrEmpty()) Archive(file, null, password) else Archive(file)
        archive.use { rar ->
            return rar.fileHeaders.map { h ->
                val norm = h.fileName.replace('\\', '/')
                ArchiveEntryItem(norm, norm.trimEnd('/').substringAfterLast('/'), h.isDirectory, h.fullUnpackSize, h.getMTime()?.time ?: file.lastModified(), h.isEncrypted)
            }
        }
    }

    private fun listSevenZEntries(file: File, password: String?): List<ArchiveEntryItem> {
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        builder.get().use { sz ->
            val list = mutableListOf<ArchiveEntryItem>()
            var entry = sz.nextEntry
            while (entry != null) {
                val norm = entry.name.replace('\\', '/')
                val modified = if (entry.getHasLastModifiedDate()) {
                    entry.getLastModifiedDate()?.time ?: file.lastModified()
                } else {
                    file.lastModified()
                }
                list += ArchiveEntryItem(norm, norm.trimEnd('/').substringAfterLast('/'), entry.isDirectory, entry.size, modified, false)
                entry = sz.nextEntry
            }
            return list
        }
    }

    private fun listTarEntries(file: File, gzip: Boolean): List<ArchiveEntryItem> {
        val base = BufferedInputStream(FileInputStream(file))
        TarArchiveInputStream(if (gzip) GzipCompressorInputStream(base) else base).use { tar ->
            val list = mutableListOf<ArchiveEntryItem>()
            var entry = tar.nextEntry
            while (entry != null) {
                list += ArchiveEntryItem(entry.name, entry.name.trimEnd('/').substringAfterLast('/'), entry.isDirectory, entry.size, entry.lastModifiedDate?.time ?: file.lastModified(), false)
                entry = tar.nextEntry
            }
            return list
        }
    }

    private fun extractZip(file: File, dest: File, password: String?, selected: Set<String>?, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        val zip = if (!password.isNullOrEmpty()) ZipFile(file, password.toCharArray()) else ZipFile(file)
        if (zip.isEncrypted && password.isNullOrEmpty()) throw SecurityException("This ZIP archive is password-protected. Please enter a password.")
        val headers = zip.fileHeaders.filter { selected == null || matchesSelection(it.fileName, selected) }
        val total = headers.size.coerceAtLeast(1)
        headers.forEachIndexed { idx, h ->
            if (isCancelled()) return
            onProgress(ArchiveProgress(h.fileName, idx, total))
            val out = safeChildFile(dest, h.fileName)
            if (h.isDirectory) out.mkdirs()
            else { out.parentFile?.mkdirs(); zip.getInputStream(h).use { inp -> FileOutputStream(out).use { inp.copyTo(it, 64 * 1024) } } }
            onProgress(ArchiveProgress(h.fileName, idx + 1, total))
        }
    }

    private fun extractRar(file: File, dest: File, password: String?, selected: Set<String>?, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        val archive = if (!password.isNullOrEmpty()) Archive(file, null, password) else Archive(file)
        archive.use { rar ->
            val headers = rar.fileHeaders.filter { selected == null || matchesSelection(it.fileName.replace('\\', '/'), selected) }
            val total = headers.size.coerceAtLeast(1)
            headers.forEachIndexed { idx, h ->
                if (isCancelled()) return
                val norm = h.fileName.replace('\\', '/')
                onProgress(ArchiveProgress(norm, idx, total))
                val out = safeChildFile(dest, norm)
                if (h.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); FileOutputStream(out).use { rar.extractFile(h, it) } }
                onProgress(ArchiveProgress(norm, idx + 1, total))
            }
        }
    }

    private fun extractSevenZ(file: File, dest: File, password: String?, selected: Set<String>?, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        builder.get().use { sz ->
            val total = sz.entries.count().coerceAtLeast(1); var idx = 0; val buf = ByteArray(64 * 1024); var entry = sz.nextEntry
            while (entry != null) {
                if (isCancelled()) return
                val norm = entry.name.replace('\\', '/')
                if (selected == null || matchesSelection(norm, selected)) {
                    onProgress(ArchiveProgress(norm, idx, total.coerceAtLeast(idx + 1)))
                    val out = safeChildFile(dest, norm)
                    if (entry.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { o -> while (true) { val r = sz.read(buf); if (r <= 0) break; o.write(buf, 0, r) } }
                    }
                    idx++
                    onProgress(ArchiveProgress(norm, idx, total.coerceAtLeast(idx)))
                }
                entry = sz.nextEntry
            }
        }
    }

    private fun extractTar(file: File, dest: File, gzip: Boolean, selected: Set<String>?, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        val base = BufferedInputStream(FileInputStream(file))
        TarArchiveInputStream(if (gzip) GzipCompressorInputStream(base) else base).use { tar ->
            var count = 0; var entry = tar.nextEntry
            while (entry != null) {
                if (isCancelled()) return
                val norm = entry.name.replace('\\', '/')
                if (selected == null || matchesSelection(norm, selected)) {
                    onProgress(ArchiveProgress(norm, count, (count + 1).coerceAtLeast(1)))
                    val out = safeChildFile(dest, norm)
                    if (entry.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); FileOutputStream(out).use { tar.copyTo(it, 64 * 1024) } }
                    count++
                    onProgress(ArchiveProgress(norm, count, count))
                }
                entry = tar.nextEntry
            }
        }
    }

    private fun extractSingleStream(file: File, dest: File, format: ArchiveFormat, onProgress: (ArchiveProgress) -> Unit) {
        val outName = file.name.substringBeforeLast('.').ifBlank { "${file.name}.extracted" }
        onProgress(ArchiveProgress(outName, 0, 1))
        val outFile = safeChildFile(dest, outName)
        BufferedInputStream(FileInputStream(file)).use { raw ->
            val dec = when (format) { ArchiveFormat.GZ -> GzipCompressorInputStream(raw); ArchiveFormat.BZ2 -> BZip2CompressorInputStream(raw); ArchiveFormat.XZ -> XZCompressorInputStream(raw); else -> raw }
            dec.use { inp -> FileOutputStream(outFile).use { inp.copyTo(it, 64 * 1024) } }
        }
        onProgress(ArchiveProgress(outName, 1, 1))
    }

    private fun createZip(sources: List<File>, outputFile: File, password: String?, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        if (outputFile.exists()) outputFile.delete()
        val zip = if (!password.isNullOrEmpty()) ZipFile(outputFile, password.toCharArray()) else ZipFile(outputFile)
        val params = buildZipParams(password)
        val total = sources.size.coerceAtLeast(1)
        sources.forEachIndexed { idx, src ->
            if (isCancelled()) return
            onProgress(ArchiveProgress(src.name, idx, total))
            if (src.isDirectory) zip.addFolder(src, params) else zip.addFile(src, params)
            onProgress(ArchiveProgress(src.name, idx + 1, total))
        }
    }

    private fun buildZipParams(password: String?) = ZipParameters().apply {
        compressionMethod = CompressionMethod.DEFLATE
        if (!password.isNullOrEmpty()) { isEncryptFiles = true; encryptionMethod = EncryptionMethod.AES; aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256 }
    }

    private fun createSevenZ(sources: List<File>, outputFile: File, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        val all = collectFilesWithRelativeNames(sources)
        val total = all.size.coerceAtLeast(1)
        SevenZOutputFile(outputFile).use { szOut ->
            val buf = ByteArray(64 * 1024)
            all.forEachIndexed { idx, (file, rel) ->
                if (isCancelled()) return
                onProgress(ArchiveProgress(rel, idx, total))
                szOut.putArchiveEntry(szOut.createArchiveEntry(file, rel))
                if (file.isFile) FileInputStream(file).use { inp -> while (true) { val r = inp.read(buf); if (r <= 0) break; szOut.write(buf, 0, r) } }
                szOut.closeArchiveEntry()
                onProgress(ArchiveProgress(rel, idx + 1, total))
            }
        }
    }

    private fun createTar(sources: List<File>, outputFile: File, gzip: Boolean, onProgress: (ArchiveProgress) -> Unit, isCancelled: () -> Boolean) {
        val all = collectFilesWithRelativeNames(sources)
        val total = all.size.coerceAtLeast(1)
        val fos = BufferedOutputStream(FileOutputStream(outputFile))
        TarArchiveOutputStream(if (gzip) GzipCompressorOutputStream(fos) else fos).use { tarOut ->
            tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            all.forEachIndexed { idx, (file, rel) ->
                if (isCancelled()) return
                onProgress(ArchiveProgress(rel, idx, total))
                tarOut.putArchiveEntry(TarArchiveEntry(file, rel))
                if (file.isFile) FileInputStream(file).use { it.copyTo(tarOut, 64 * 1024) }
                tarOut.closeArchiveEntry()
                onProgress(ArchiveProgress(rel, idx + 1, total))
            }
        }
    }

    private fun compressSingleStream(source: File, outputFile: File, format: ArchiveFormat, onProgress: (ArchiveProgress) -> Unit) {
        onProgress(ArchiveProgress(source.name, 0, 1))
        BufferedOutputStream(FileOutputStream(outputFile)).use { raw ->
            val comp = when (format) { ArchiveFormat.GZ -> GzipCompressorOutputStream(raw); ArchiveFormat.BZ2 -> BZip2CompressorOutputStream(raw); ArchiveFormat.XZ -> XZCompressorOutputStream(raw); else -> raw }
            comp.use { out -> FileInputStream(source).use { it.copyTo(out, 64 * 1024) } }
        }
        onProgress(ArchiveProgress(source.name, 1, 1))
    }

    private fun collectFilesWithRelativeNames(sources: List<File>): List<Pair<File, String>> {
        val out = mutableListOf<Pair<File, String>>()
        fun add(file: File, prefix: String) {
            val rel = if (prefix.isEmpty()) file.name else "$prefix/${file.name}"
            out += file to rel
            if (file.isDirectory) file.listFiles()?.forEach { add(it, rel) }
        }
        sources.forEach { add(it, "") }
        return out
    }

    private fun matchesSelection(entryPath: String, selected: Set<String>): Boolean {
        val norm = entryPath.replace('\\', '/').trimStart('/')
        return selected.any { sel ->
            val clean = sel.replace('\\', '/').trimStart('/').trimEnd('/')
            norm == clean || norm.startsWith("$clean/")
        }
    }

    internal fun safeChildFile(canonicalDest: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/').trimStart('/')
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) {
            throw SecurityException("Blocked unsafe archive path traversal: $entryName")
        }
        val target = File(canonicalDest, normalized).canonicalFile
        val destPath = canonicalDest.canonicalPath
        val destPrefix = if (destPath.endsWith(File.separator)) destPath else destPath + File.separator
        if (target.path != destPath && !target.path.startsWith(destPrefix)) {
            throw SecurityException("Blocked unsafe archive path traversal: $entryName")
        }
        return target
    }
}
