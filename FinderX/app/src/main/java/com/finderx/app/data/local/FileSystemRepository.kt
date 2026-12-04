package com.finderx.app.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.finderx.app.MainActivity
import com.finderx.app.R
import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.FileProperties
import com.finderx.app.data.model.RecycleBinItem
import com.finderx.app.data.model.SearchQuery
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.StorageVolumeInfo
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.VolumeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.Locale

data class TransferOutcome(
    val sourcePath: String,
    val targetPath: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val skipped: Boolean,
    val replacedExisting: Boolean,
    val usesShizuku: Boolean = false
)

data class DeleteOutcome(
    val totalDeleted: Int,
    val recycledItems: List<RecycleBinItem>,
    val permanentCount: Int
)

class FileSystemRepository(
    private val context: Context,
    private val safFileHelper: SafFileHelper,
    private val rootShellHelper: RootShellHelper,
    private val shizukuFileHelper: ShizukuFileHelper,
    private val recycleBinManager: RecycleBinManager
) {
    fun getPrimaryStoragePath(): String = Environment.getExternalStorageDirectory().absolutePath

    suspend fun getStorageVolumes(rootEnabled: Boolean, shizukuEnabled: Boolean = false): List<StorageVolumeInfo> = withContext(Dispatchers.IO) {
        val result = mutableListOf<StorageVolumeInfo>()
        val primaryPath = getPrimaryStoragePath()
        val primaryStats = statPath(primaryPath)
        result += StorageVolumeInfo("internal", "Internal Storage", primaryPath, VolumeType.INTERNAL, primaryStats.first, primaryStats.second)

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        for (vol in storageManager.storageVolumes) {
            if (vol.isPrimary) continue
            val volDir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) vol.directory
            else vol.uuid?.let { File("/storage/$it") }
            if (volDir != null && volDir.exists()) {
                val stats = statPath(volDir.absolutePath)
                val desc = vol.getDescription(context) ?: volDir.name
                val type = if (desc.contains("USB", true) || desc.contains("OTG", true)) VolumeType.USB_OTG else VolumeType.SD_CARD
                result += StorageVolumeInfo("vol_${volDir.name}", desc, volDir.absolutePath, type, stats.first, stats.second)
            }
        }

        safFileHelper.getPersistedTrees().forEach { treeUri ->
            result += StorageVolumeInfo(
                "saf_${treeUri.hashCode()}", "${safFileHelper.getTreeDisplayName(treeUri)} (SAF)",
                treeUri.toString(), VolumeType.SAF_TREE, 0L, 0L, treeUri
            )
        }

        if (shizukuEnabled) {
            result += StorageVolumeInfo(
                "shizuku_android_data", "Android/data", shizukuFileHelper.getAndroidDataPath(),
                VolumeType.SHIZUKU_DATA, 0L, 0L
            )
            result += StorageVolumeInfo(
                "shizuku_android_obb", "Android/obb", shizukuFileHelper.getAndroidObbPath(),
                VolumeType.SHIZUKU_DATA, 0L, 0L
            )
        }

        if (rootEnabled) {
            val rootStats = statPath("/")
            result += StorageVolumeInfo("root_fs", "Root (/)", "/", VolumeType.ROOT, rootStats.first, rootStats.second)
        }
        result
    }

    suspend fun listDirectory(
        path: String, showHidden: Boolean, sortField: SortField, sortOrder: SortOrder,
        tags: Map<String, TagColor>, rootEnabled: Boolean, shizukuEnabled: Boolean = false
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (path.startsWith("content://")) {
                return@runCatching sortItems(safFileHelper.listChildren(Uri.parse(path), showHidden, tags), sortField, sortOrder)
            }
            val isRestricted = shizukuFileHelper.isRestrictedAndroidPath(path)
            if (isRestricted && shizukuEnabled) {
                val shizukuItems = shizukuFileHelper.listDirectory(path, showHidden, tags, ::guessMimeType).getOrThrow()
                return@runCatching sortItems(shizukuItems, sortField, sortOrder)
            }
            val dir = File(path)
            val rawFiles = dir.listFiles()
            val items = if (rawFiles != null && (!isRestricted || rawFiles.isNotEmpty())) {
                rawFiles.filter { showHidden || !it.name.startsWith(".") }.map { toFileItem(it, tags[it.absolutePath]) }
            } else if (shizukuEnabled) {
                shizukuFileHelper.listDirectory(path, showHidden, tags, ::guessMimeType).getOrThrow()
            } else if (rootEnabled && rootShellHelper.isRootAvailable()) {
                rootShellHelper.listDirectory(path, showHidden).map { it.copy(tagColor = tags[it.path]) }
            } else if (isRestricted) {
                throw SecurityException("Android restricts /Android/data and /Android/obb. Enable Shizuku Access in Settings to browse app data.")
            } else {
                throw SecurityException("Permission denied or directory unreadable: $path")
            }
            sortItems(items, sortField, sortOrder)
        }
    }

    fun sortItems(items: List<FileItem>, field: SortField, order: SortOrder): List<FileItem> {
        val comparator: Comparator<FileItem> = when (field) {
            SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.SIZE -> compareBy<FileItem> { it.size }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.TYPE -> compareBy<FileItem> { it.category.name }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.extension }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val directed = if (order == SortOrder.ASCENDING) comparator else comparator.reversed()
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(directed))
    }

    suspend fun searchFiles(rootPath: String, query: SearchQuery, showHidden: Boolean, tags: Map<String, TagColor>): List<FileItem> = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists()) return@withContext emptyList()
        val matches = mutableListOf<FileItem>()
        val nameNeedle = query.query.trim().lowercase(Locale.ROOT)
        val extNeedle = query.extensionFilter.trim().trimStart('.').lowercase(Locale.ROOT)
        fun visit(dir: File, depth: Int) {
            if (matches.size >= 500) return
            dir.listFiles()?.forEach { child ->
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
                    matches += toFileItem(child, tags[child.absolutePath])
                }
                if (child.isDirectory && query.recursive && depth < 16) visit(child, depth + 1)
            }
        }
        visit(root, 0)
        matches
    }

    suspend fun getRecentFiles(limit: Int = 80, tags: Map<String, TagColor>): List<FileItem> = withContext(Dispatchers.IO) {
        val root = File(getPrimaryStoragePath())
        val collected = mutableListOf<FileItem>()
        fun scan(dir: File, depth: Int) {
            if (depth > 3 || collected.size > 600) return
            dir.listFiles()?.forEach { f ->
                if (!f.name.startsWith(".")) {
                    if (f.isFile) collected += toFileItem(f, tags[f.absolutePath])
                    else if (f.isDirectory) scan(f, depth + 1)
                }
            }
        }
        listOf("Download", "Documents", "Pictures", "DCIM", "Music", "Movies")
            .map { File(root, it) }.filter { it.exists() && it.isDirectory }.forEach { scan(it, 0) }
        collected.sortedByDescending { it.lastModified }.take(limit)
    }

    suspend fun createFolder(parentPath: String, name: String, rootEnabled: Boolean, shizukuEnabled: Boolean = false): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = name.trim().replace("/", "_")
            require(safeName.isNotEmpty()) { "Folder name cannot be empty" }
            if (parentPath.startsWith("content://")) return@runCatching safFileHelper.createDirectory(Uri.parse(parentPath), safeName) ?: error("Unable to create SAF folder")
            val target = File(parentPath, safeName)
            if (shizukuEnabled && shizukuFileHelper.isRestrictedAndroidPath(target.absolutePath)) {
                if (!shizukuFileHelper.mkdirs(target.absolutePath)) error("Failed to create folder via Shizuku")
                return@runCatching FileItem(target.absolutePath, safeName, true, 0L, System.currentTimeMillis(), mimeType = "inode/directory")
            }
            if (target.exists()) error("'$safeName' already exists")
            if (!(target.mkdirs() || (shizukuEnabled && shizukuFileHelper.mkdirs(target.absolutePath)) || (rootEnabled && rootShellHelper.mkdir(target.absolutePath)))) error("Failed to create folder")
            toFileItem(target, null)
        }
    }

    suspend fun createFile(parentPath: String, name: String, initialContent: String = "", shizukuEnabled: Boolean = false): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = name.trim().replace("/", "_")
            require(safeName.isNotEmpty()) { "File name cannot be empty" }
            if (parentPath.startsWith("content://")) return@runCatching safFileHelper.createFile(Uri.parse(parentPath), safeName, guessMimeType(safeName), initialContent.toByteArray()) ?: error("Unable to create SAF file")
            val target = File(parentPath, safeName)
            if (shizukuEnabled && shizukuFileHelper.isRestrictedAndroidPath(target.absolutePath)) {
                val created = if (initialContent.isEmpty()) {
                    shizukuFileHelper.createEmptyFile(target.absolutePath)
                } else {
                    val tmp = File(context.cacheDir, "shizuku_new_${System.currentTimeMillis()}").apply { writeText(initialContent) }
                    try { shizukuFileHelper.writeLocalFileToShizuku(tmp, target.absolutePath) } finally { tmp.delete() }
                }
                if (!created) error("Failed to create file via Shizuku")
                return@runCatching FileItem(target.absolutePath, safeName, false, initialContent.length.toLong(), System.currentTimeMillis(), mimeType = guessMimeType(safeName))
            }
            if (target.exists()) error("'$safeName' already exists")
            target.writeText(initialContent)
            toFileItem(target, null)
        }
    }

    suspend fun renameItem(item: FileItem, newName: String, rootEnabled: Boolean, shizukuEnabled: Boolean = false): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = newName.trim().replace("/", "_")
            require(safeName.isNotEmpty()) { "Name cannot be empty" }
            if (item.safUri != null) return@runCatching safFileHelper.rename(item.safUri, safeName) ?: error("Failed to rename SAF item")
            val src = File(item.path)
            val dest = File(src.parentFile, safeName)
            if (shizukuEnabled && shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
                if (!shizukuFileHelper.rename(src.absolutePath, dest.absolutePath)) error("Failed to rename via Shizuku")
                return@runCatching item.copy(path = dest.absolutePath, name = safeName)
            }
            if (dest.exists()) error("'$safeName' already exists")
            if (!(src.renameTo(dest) || (shizukuEnabled && shizukuFileHelper.rename(src.absolutePath, dest.absolutePath)) || (rootEnabled && rootShellHelper.move(src.absolutePath, dest.absolutePath)))) error("Failed to rename")
            toFileItem(dest, item.tagColor)
        }
    }

    suspend fun deleteItems(items: List<FileItem>, useRecycleBin: Boolean, rootEnabled: Boolean, shizukuEnabled: Boolean = false): Result<Int> =
        deleteItemsDetailed(items, useRecycleBin, rootEnabled, shizukuEnabled).map { it.totalDeleted }

    suspend fun deleteItemsDetailed(items: List<FileItem>, useRecycleBin: Boolean, rootEnabled: Boolean, shizukuEnabled: Boolean = false): Result<DeleteOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            var permanentCount = 0
            val recycled = mutableListOf<RecycleBinItem>()
            for (item in items) {
                if (item.safUri != null) {
                    if (safFileHelper.delete(item.safUri)) {
                        count++
                        permanentCount++
                    }
                } else if (shizukuEnabled && shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
                    if (shizukuFileHelper.delete(item.path)) {
                        count++
                        permanentCount++
                    }
                } else {
                    val file = File(item.path)
                    if (!file.exists()) continue
                    if (useRecycleBin) {
                        recycled += recycleBinManager.moveToRecycleBin(file)
                        count++
                    } else if (file.deleteRecursively() || (shizukuEnabled && shizukuFileHelper.delete(file.absolutePath)) || (rootEnabled && rootShellHelper.delete(file.absolutePath))) {
                        count++
                        permanentCount++
                    }
                }
            }
            DeleteOutcome(totalDeleted = count, recycledItems = recycled, permanentCount = permanentCount)
        }
    }

    suspend fun copyOrMoveSingle(
        source: File, destDir: File, isMove: Boolean,
        conflictResolver: suspend (String, String) -> ConflictResolution,
        onBytesCopied: (Long) -> Unit, isCancelled: () -> Boolean, waitWhilePaused: suspend () -> Unit,
        shizukuEnabled: Boolean = false
    ): TransferOutcome = withContext(Dispatchers.IO) {
        if (shizukuEnabled && (shizukuFileHelper.isRestrictedAndroidPath(source.absolutePath) || shizukuFileHelper.isRestrictedAndroidPath(destDir.absolutePath))) {
            val targetPath = File(destDir, source.name).absolutePath
            if (!shizukuFileHelper.copyInternal(source.absolutePath, targetPath, isMove)) {
                error("Shizuku transfer failed for ${source.name}")
            }
            val size = if (source.isFile) source.length() else 0L
            onBytesCopied(size)
            return@withContext TransferOutcome(
                sourcePath = source.absolutePath,
                targetPath = targetPath,
                isDirectory = source.isDirectory,
                size = size,
                lastModified = System.currentTimeMillis(),
                skipped = false,
                replacedExisting = false,
                usesShizuku = true
            )
        }
        val wasDirectory = source.isDirectory
        var replacedExisting = false
        var target = File(destDir, source.name)
        if (target.exists() && target.canonicalPath != source.canonicalPath) {
            when (conflictResolver(source.name, target.absolutePath)) {
                ConflictResolution.SKIP -> return@withContext TransferOutcome(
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
            if (isMove) return@withContext TransferOutcome(
                sourcePath = source.absolutePath,
                targetPath = target.absolutePath,
                isDirectory = wasDirectory,
                size = 0L,
                lastModified = 0L,
                skipped = true,
                replacedExisting = false
            )
            target = resolveUniqueFile(destDir, source.name)
        }
        if (isMove && source.renameTo(target)) {
            val size = if (target.isFile) target.length() else 0L
            onBytesCopied(size)
            return@withContext TransferOutcome(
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
            return@withContext TransferOutcome(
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
        TransferOutcome(
            sourcePath = source.absolutePath,
            targetPath = target.absolutePath,
            isDirectory = target.isDirectory,
            size = if (target.isFile) target.length() else 0L,
            lastModified = target.lastModified(),
            skipped = false,
            replacedExisting = replacedExisting
        )
    }

    private suspend fun copyRecursive(src: File, dst: File, onBytesCopied: (Long) -> Unit, isCancelled: () -> Boolean, waitWhilePaused: suspend () -> Unit) {
        if (isCancelled()) return
        waitWhilePaused()
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child -> if (!isCancelled()) copyRecursive(child, File(dst, child.name), onBytesCopied, isCancelled, waitWhilePaused) }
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

    suspend fun getFileProperties(item: FileItem, computeChecksums: Boolean = true, shizukuEnabled: Boolean = false): FileProperties = withContext(Dispatchers.IO) {
        if (shizukuEnabled && shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
            shizukuFileHelper.getFileProperties(item)?.let { return@withContext it }
        }
        val file = File(item.path)
        var totalSize = 0L; var count = 0
        if (file.isDirectory) {
            fun measure(d: File) { d.listFiles()?.forEach { c -> count++; if (c.isDirectory) measure(c) else totalSize += c.length() } }
            measure(file)
        } else { totalSize = file.length(); count = 1 }
        val createdMs = runCatching { Files.readAttributes(file.toPath(), BasicFileAttributes::class.java).creationTime().toMillis() }.getOrDefault(file.lastModified())
        val posix = runCatching { PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())) }.getOrElse {
            buildString { append(if (file.isDirectory) 'd' else '-'); append(if (file.canRead()) 'r' else '-'); append(if (file.canWrite()) 'w' else '-'); append(if (file.canExecute()) 'x' else '-'); append("------") }
        }
        val md5 = if (computeChecksums && file.isFile && file.length() <= 512L * 1024L * 1024L) computeDigest(file, "MD5") else null
        val sha256 = if (computeChecksums && file.isFile && file.length() <= 512L * 1024L * 1024L) computeDigest(file, "SHA-256") else null
        FileProperties(item, file.absolutePath, totalSize, count, file.lastModified(), createdMs, posix, md5, sha256, item.mimeType)
    }

    suspend fun resolveReadableLocalFile(item: FileItem, shizukuEnabled: Boolean): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val direct = File(item.path)
            if (direct.exists() && direct.canRead() && !shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
                direct
            } else if (shizukuEnabled) {
                shizukuFileHelper.copyToLocalCache(item.path).getOrThrow()
            } else if (direct.exists() && direct.canRead()) {
                direct
            } else {
                error("Cannot read ${item.name}. Enable Shizuku Access in Settings to open files inside /Android/data.")
            }
        }
    }

    fun computeDigest(file: File, algorithm: String): String {
        val md = MessageDigest.getInstance(algorithm)
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input -> while (true) { val r = input.read(buf); if (r <= 0) break; md.update(buf, 0, r) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun buildOpenWithIntent(item: FileItem): Intent? {
        val uri = item.safUri ?: getFileProviderUri(File(item.path)) ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }

    fun buildShareIntent(items: List<FileItem>): Intent? {
        val uris = ArrayList<Uri>()
        items.filter { !it.isDirectory }.forEach { item -> (item.safUri ?: getFileProviderUri(File(item.path)))?.let { uris += it } }
        if (uris.isEmpty()) return null
        return if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
            type = items.first().mimeType.ifBlank { "*/*" }; putExtra(Intent.EXTRA_STREAM, uris.first()); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun pinHomeShortcut(item: FileItem): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW; putExtra(MainActivity.EXTRA_SHORTCUT_PATH, item.path); putExtra(MainActivity.EXTRA_SHORTCUT_IS_DIR, item.isDirectory)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "finderx_${item.path.hashCode()}")
            .setShortLabel(item.name.take(20)).setLongLabel(item.name)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher)).setIntent(launchIntent).build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    fun getFileProviderUri(file: File): Uri? = runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }.getOrNull()

    fun toFileItem(file: File, tagColor: TagColor?): FileItem {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.extension.lowercase(Locale.ROOT)
        return FileItem(
            path = file.absolutePath, name = file.name.ifEmpty { file.absolutePath }, isDirectory = isDir,
            size = if (isDir) 0L else file.length(), lastModified = file.lastModified(),
            isHidden = file.name.startsWith("."), extension = ext,
            mimeType = if (isDir) "inode/directory" else guessMimeType(file.name),
            childCount = if (isDir) file.list()?.size ?: 0 else 0,
            isReadable = file.canRead(), isWritable = file.canWrite(), tagColor = tagColor
        )
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "md", "kt", "kts", "py", "rs", "go", "yaml", "yml", "toml", "log" -> "text/plain"
            "json" -> "application/json"
            "apk" -> "application/vnd.android.package-archive"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/vnd.rar"
            else -> "application/octet-stream"
        }
    }

    fun resolveUniqueFile(dir: File, originalName: String): File {
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var index = 1; var candidate = File(dir, "$base ($index)$ext")
        while (candidate.exists()) { index++; candidate = File(dir, "$base ($index)$ext") }
        return candidate
    }

    private fun statPath(path: String): Pair<Long, Long> = runCatching {
        val stat = StatFs(path); stat.totalBytes to stat.availableBytes
    }.getOrDefault(0L to 0L)
}
