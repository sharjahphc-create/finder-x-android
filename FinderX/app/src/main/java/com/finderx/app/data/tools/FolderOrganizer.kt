package com.finderx.app.data.tools

import android.content.Context
import android.media.MediaScannerConnection
import com.finderx.app.data.local.FileSystemCore
import com.finderx.app.data.local.MoveEntry
import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.DownloadGroup
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.classifyDownloadGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

data class OrganizePlanItem(
    val file: FileItem,
    val group: DownloadGroup,
    val destinationDir: String
)

data class OrganizePlan(
    val items: List<OrganizePlanItem>,
    val targetDirPath: String = "",
    val skippedRecentCount: Int = 0,
    val includeOther: Boolean = false,
    val includeSubfolders: Boolean = false,
    val nestedDocuments: Boolean = false
) {
    val summary: Map<DownloadGroup, Int>
        get() = items.groupingBy { it.group }.eachCount()

    val folderCount: Int
        get() = items.map { it.destinationDir }.distinct().size

    val isEmpty: Boolean get() = items.isEmpty()
}

data class OrganizeApplyResult(
    val entries: List<MoveEntry>,
    val createdDirs: List<String>,
    val failedCount: Int,
    val cancelled: Boolean = false
)

data class OrganizeUndoResult(
    val restoredCount: Int,
    val skippedCount: Int,
    val removedDirsCount: Int
)

sealed class OrganizeEligibility {
    data object Allowed : OrganizeEligibility()
    data class Blocked(val reason: String) : OrganizeEligibility()
}

sealed class OrganizeState {
    data object Idle : OrganizeState()
    data class Previewing(
        val targetDirPath: String,
        val plan: OrganizePlan,
        val includeOther: Boolean = false,
        val includeSubfolders: Boolean = false,
        val isLoading: Boolean = false
    ) : OrganizeState()

    data class Running(
        val targetDirPath: String,
        val processed: Int,
        val total: Int
    ) : OrganizeState()

    data class Done(
        val targetDirPath: String,
        val movedCount: Int,
        val failedCount: Int = 0
    ) : OrganizeState()
}

object FolderOrganizer {

    const val DEFAULT_RECENT_THRESHOLD_MS = 10_000L
    const val DOWNLOADS_RECENT_THRESHOLD_MS = 60_000L
    private const val TIMESTAMP_TOLERANCE_MS = 2_000L
    private const val MAX_RECURSION_DEPTH = 16

    private val INCOMPLETE_SUFFIXES = listOf(".crdownload", ".part", ".tmp", ".download")

    private val REMOTE_SCHEMES = listOf(
        "cloud://",
        "ftp://",
        "ftps://",
        "ftpes://",
        "sftp://",
        "smb://",
        "webdav://",
        "http://",
        "https://"
    )

    private val PROTECTED_SYSTEM_PREFIXES = listOf(
        "/system",
        "/vendor",
        "/product",
        "/apex",
        "/proc",
        "/sys",
        "/dev",
        "/data",
        "/root",
        "/sbin"
    )

    private val STORAGE_ANDROID_REGEX = Regex("^/storage/(?:emulated/\\d+|[^/]+)/android(?:/.*)?$", RegexOption.IGNORE_CASE)

    val FLAT_FOLDER_MAPPINGS: Map<DownloadGroup, String> = mapOf(
        DownloadGroup.PDF to "PDF",
        DownloadGroup.WORD to "Word",
        DownloadGroup.EXCEL to "Excel",
        DownloadGroup.POWERPOINT to "PowerPoint",
        DownloadGroup.EBOOKS to "eBooks",
        DownloadGroup.TEXT to "Text",
        DownloadGroup.IMAGES to "Images",
        DownloadGroup.VIDEOS to "Videos",
        DownloadGroup.AUDIO to "Audio",
        DownloadGroup.ARCHIVES to "Archives",
        DownloadGroup.APKS to "APKs",
        DownloadGroup.OTHER to "Other"
    )

    val NESTED_FOLDER_MAPPINGS: Map<DownloadGroup, String> = mapOf(
        DownloadGroup.PDF to "Documents/PDF",
        DownloadGroup.WORD to "Documents/Word",
        DownloadGroup.EXCEL to "Documents/Excel",
        DownloadGroup.POWERPOINT to "Documents/PowerPoint",
        DownloadGroup.EBOOKS to "Documents/eBooks",
        DownloadGroup.TEXT to "Documents/Text",
        DownloadGroup.IMAGES to "Images",
        DownloadGroup.VIDEOS to "Videos",
        DownloadGroup.AUDIO to "Audio",
        DownloadGroup.ARCHIVES to "Archives",
        DownloadGroup.APKS to "APKs",
        DownloadGroup.OTHER to "Other"
    )

    val CATEGORY_FOLDER_NAMES: Set<String> =
        FLAT_FOLDER_MAPPINGS.values.map { it.lowercase(Locale.ROOT) }.toSet()

    fun checkEligibility(
        path: String,
        storageRoots: Collection<String> = emptyList(),
        isArchive: Boolean = false,
        isRemoteOrCloud: Boolean = false
    ): OrganizeEligibility {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) {
            return OrganizeEligibility.Blocked("No folder is open to organize.")
        }
        if (isArchive || trimmed.contains("!/")) {
            return OrganizeEligibility.Blocked("Archives cannot be organized directly.")
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if (isRemoteOrCloud || REMOTE_SCHEMES.any { lower.startsWith(it) }) {
            return OrganizeEligibility.Blocked("Remote and cloud folders cannot be organized.")
        }
        if (lower.startsWith("content://")) {
            return OrganizeEligibility.Blocked("External storage provider folders cannot be organized directly.")
        }

        val normalized = FolderPickerLogic.normalizePath(trimmed)
        if (normalized.isEmpty() || normalized == "/") {
            return OrganizeEligibility.Blocked("Root storage cannot be organized.")
        }
        if (FolderPickerLogic.isStorageRoot(normalized, storageRoots)) {
            return OrganizeEligibility.Blocked("Storage root cannot be organized. Open a subfolder first.")
        }

        val normalizedLower = normalized.lowercase(Locale.ROOT)
        if (normalizedLower == "/storage" || normalizedLower == "/storage/emulated" ||
            normalizedLower.matches(Regex("^/storage/emulated/\\d+$"))
        ) {
            return OrganizeEligibility.Blocked("Storage root cannot be organized. Open a subfolder first.")
        }

        if (normalizedLower == "/android" || normalizedLower.startsWith("/android/") ||
            STORAGE_ANDROID_REGEX.matches(normalized)
        ) {
            return OrganizeEligibility.Blocked("Protected Android system folders cannot be organized.")
        }

        for (root in storageRoots) {
            val normRoot = FolderPickerLogic.normalizePath(root)
            if (normRoot.isNotEmpty() && normRoot != "/") {
                val androidDir = "$normRoot/Android".lowercase(Locale.ROOT)
                if (normalizedLower == androidDir || normalizedLower.startsWith("$androidDir/")) {
                    return OrganizeEligibility.Blocked("Protected Android system folders cannot be organized.")
                }
            }
        }

        if (PROTECTED_SYSTEM_PREFIXES.any { prefix ->
                normalizedLower == prefix || normalizedLower.startsWith("$prefix/")
            }
        ) {
            return OrganizeEligibility.Blocked("System folders cannot be organized.")
        }

        return OrganizeEligibility.Allowed
    }

    suspend fun buildPlan(
        targetDir: File,
        nestedDocuments: Boolean = false,
        includeOther: Boolean = false,
        includeSubfolders: Boolean = false,
        recentThresholdMs: Long = DEFAULT_RECENT_THRESHOLD_MS,
        nowMs: Long = System.currentTimeMillis()
    ): OrganizePlan = withContext(Dispatchers.IO) {
        val targetPath = targetDir.absolutePath
        if (!targetDir.exists() || !targetDir.isDirectory) {
            return@withContext OrganizePlan(
                items = emptyList(),
                targetDirPath = targetPath,
                skippedRecentCount = 0,
                includeOther = includeOther,
                includeSubfolders = includeSubfolders,
                nestedDocuments = nestedDocuments
            )
        }

        val mappings = if (nestedDocuments) NESTED_FOLDER_MAPPINGS else FLAT_FOLDER_MAPPINGS
        val skipTopLevelDirs = if (nestedDocuments) {
            CATEGORY_FOLDER_NAMES + "documents"
        } else {
            CATEGORY_FOLDER_NAMES
        }

        val planItems = mutableListOf<OrganizePlanItem>()
        var skippedRecentCount = 0
        val visitedDirs = HashSet<String>()

        fun scanDirectory(dir: File, isTopLevel: Boolean, depth: Int) {
            if (depth > MAX_RECURSION_DEPTH) return
            val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
            if (!visitedDirs.add(canonical)) return

            val children = dir.listFiles() ?: return
            for (child in children) {
                val name = child.name
                if (child.isHidden || name.startsWith(".")) continue

                if (child.isDirectory) {
                    if (includeSubfolders) {
                        val lowerDirName = name.lowercase(Locale.ROOT)
                        if (isTopLevel && lowerDirName in skipTopLevelDirs) {
                            continue
                        }
                        scanDirectory(child, isTopLevel = false, depth = depth + 1)
                    }
                    continue
                }

                if (!child.isFile) continue

                val lowerName = name.lowercase(Locale.ROOT)
                if (INCOMPLETE_SUFFIXES.any { lowerName.endsWith(it) }) continue

                val modified = child.lastModified()
                if (recentThresholdMs > 0L && nowMs - modified < recentThresholdMs) {
                    skippedRecentCount++
                    continue
                }

                val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val size = child.length()
                val group = classifyDownloadGroup(ext, size)

                if (group == DownloadGroup.DOCUMENTS) continue
                if (group == DownloadGroup.OTHER && !includeOther) continue

                val relPath = mappings[group] ?: continue
                val destDirFile = File(targetDir, relPath)
                val destCanonical = runCatching { destDirFile.canonicalPath }.getOrElse { destDirFile.absolutePath }
                val parentCanonical = runCatching { child.parentFile?.canonicalPath }.getOrNull()
                if (parentCanonical != null && parentCanonical == destCanonical) continue

                val fileItem = FileItem(
                    path = child.absolutePath,
                    name = name,
                    isDirectory = false,
                    size = size,
                    lastModified = modified,
                    isHidden = false,
                    extension = ext,
                    isReadable = child.canRead(),
                    isWritable = child.canWrite()
                )

                planItems += OrganizePlanItem(
                    file = fileItem,
                    group = group,
                    destinationDir = destDirFile.absolutePath
                )
            }
        }

        scanDirectory(targetDir, isTopLevel = true, depth = 0)

        OrganizePlan(
            items = planItems,
            targetDirPath = targetPath,
            skippedRecentCount = skippedRecentCount,
            includeOther = includeOther,
            includeSubfolders = includeSubfolders,
            nestedDocuments = nestedDocuments
        )
    }

    suspend fun applyPlan(
        plan: OrganizePlan,
        context: Context? = null,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): OrganizeApplyResult = withContext(Dispatchers.IO) {
        val total = plan.items.size
        var doneCount = 0
        var failedCount = 0
        var cancelled = false
        val successfulMoves = mutableListOf<MoveEntry>()
        val createdDirs = LinkedHashSet<String>()
        val targetRoot = plan.targetDirPath.takeIf { it.isNotBlank() }?.let { File(it) }

        for (item in plan.items) {
            if (isCancelled()) {
                cancelled = true
                break
            }

            val src = File(item.file.path)
            if (!src.exists() || !src.isFile) {
                failedCount++
                doneCount++
                onProgress(doneCount, total)
                continue
            }

            val destDir = File(item.destinationDir)
            val dirReady = ensureDirTrackingCreated(targetRoot, destDir, createdDirs)
            if (!dirReady) {
                failedCount++
                doneCount++
                onProgress(doneCount, total)
                continue
            }

            val outcome = runCatching {
                FileSystemCore.copyOrMoveLocal(
                    source = src,
                    destDir = destDir,
                    isMove = true,
                    conflictResolver = { _, _ -> ConflictResolution.KEEP_BOTH },
                    onBytesCopied = {},
                    isCancelled = isCancelled,
                    waitWhilePaused = {}
                )
            }.getOrNull()

            if (isCancelled() && (outcome == null || outcome.skipped)) {
                cancelled = true
                break
            }

            if (outcome != null && !outcome.skipped) {
                val movedFile = File(outcome.targetPath)
                if (movedFile.exists()) {
                    successfulMoves += MoveEntry(
                        originalPath = outcome.sourcePath,
                        destinationPath = outcome.targetPath,
                        isDirectory = outcome.isDirectory,
                        expectedSize = outcome.size,
                        expectedModifiedMs = outcome.lastModified
                    )
                } else {
                    failedCount++
                }
            } else {
                failedCount++
            }

            doneCount++
            onProgress(doneCount, total)
        }

        // Remove any newly created directories that ended up empty (e.g. due to per-file failures or cancellation)
        val remainingCreatedDirs = mutableListOf<String>()
        for (dirPath in createdDirs.sortedByDescending { it.length }) {
            val dir = File(dirPath)
            if (!dir.exists()) continue
            val children = dir.list()
            if (children != null && children.isEmpty()) {
                dir.delete()
            } else {
                remainingCreatedDirs += dirPath
            }
        }

        if (context != null && successfulMoves.isNotEmpty()) {
            val pathsToScan = (successfulMoves.map { it.originalPath } + successfulMoves.map { it.destinationPath })
                .distinct()
                .toTypedArray()
            runCatching {
                MediaScannerConnection.scanFile(context, pathsToScan, null, null)
            }
        }

        OrganizeApplyResult(
            entries = successfulMoves,
            createdDirs = remainingCreatedDirs,
            failedCount = failedCount,
            cancelled = cancelled
        )
    }

    suspend fun undoOrganize(
        entries: List<MoveEntry>,
        createdDirs: List<String>,
        context: Context? = null
    ): OrganizeUndoResult = withContext(Dispatchers.IO) {
        var restoredCount = 0
        var skippedCount = 0
        val scannedPaths = mutableListOf<String>()

        for (entry in entries.asReversed()) {
            val current = File(entry.destinationPath)
            val original = File(entry.originalPath)

            if (!current.exists() || !current.isFile) {
                skippedCount++
                continue
            }
            if (original.exists()) {
                skippedCount++
                continue
            }
            if (hasFileChanged(current, entry.expectedSize, entry.expectedModifiedMs)) {
                skippedCount++
                continue
            }

            val moved = moveFileBack(current, original)
            if (moved && original.exists()) {
                restoredCount++
                scannedPaths += entry.destinationPath
                scannedPaths += entry.originalPath
            } else {
                skippedCount++
            }
        }

        var removedDirsCount = 0
        for (dirPath in createdDirs.distinct().sortedByDescending { it.length }) {
            val dir = File(dirPath)
            if (dir.exists() && dir.isDirectory) {
                val children = dir.list()
                if (children != null && children.isEmpty() && dir.delete()) {
                    removedDirsCount++
                }
            }
        }

        if (context != null && scannedPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(context, scannedPaths.distinct().toTypedArray(), null, null)
            }
        }

        OrganizeUndoResult(
            restoredCount = restoredCount,
            skippedCount = skippedCount,
            removedDirsCount = removedDirsCount
        )
    }

    private fun ensureDirTrackingCreated(
        targetRoot: File?,
        destDir: File,
        createdDirs: MutableSet<String>
    ): Boolean {
        if (destDir.exists()) return destDir.isDirectory

        val missingChain = mutableListOf<File>()
        val rootCanonical = targetRoot?.let { root ->
            runCatching { root.canonicalPath }.getOrElse { root.absolutePath }
        }
        var cursor: File? = destDir
        while (cursor != null && !cursor.exists()) {
            missingChain += cursor
            val parent = cursor.parentFile
            if (rootCanonical != null && parent != null) {
                val parentCanonical = runCatching { parent.canonicalPath }.getOrElse { parent.absolutePath }
                if (parentCanonical == rootCanonical) break
            }
            cursor = parent
        }

        val ok = runCatching { destDir.mkdirs() }.getOrDefault(false) || destDir.isDirectory
        if (ok) {
            for (dir in missingChain) {
                if (dir.exists() && dir.isDirectory) {
                    createdDirs += dir.absolutePath
                }
            }
        }
        return ok && destDir.isDirectory
    }

    private fun hasFileChanged(file: File, expectedSize: Long, expectedModifiedMs: Long): Boolean {
        if (expectedSize >= 0L && file.length() != expectedSize) return true
        if (expectedModifiedMs > 0L && abs(file.lastModified() - expectedModifiedMs) > TIMESTAMP_TOLERANCE_MS) {
            return true
        }
        return false
    }

    private fun moveFileBack(src: File, dst: File): Boolean {
        return runCatching {
            dst.parentFile?.mkdirs()
            if (src.renameTo(dst)) return@runCatching true
            val buf = ByteArray(64 * 1024)
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        output.write(buf, 0, r)
                    }
                }
            }
            src.delete()
        }.getOrDefault(false)
    }
}
