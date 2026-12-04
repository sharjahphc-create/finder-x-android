package com.finderx.app.data.tools

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.finderx.app.data.local.FileSystemCore
import com.finderx.app.data.local.MoveEntry
import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.DownloadGroup
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.classifyDownloadGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class OrganizePlanItem(
    val file: FileItem,
    val group: DownloadGroup,
    val destinationDir: String
)

data class OrganizePlan(
    val items: List<OrganizePlanItem>
) {
    val summary: Map<DownloadGroup, Int>
        get() = items.groupingBy { it.group }.eachCount()

    val isEmpty: Boolean get() = items.isEmpty()
}

sealed class OrganizeDownloadsState {
    data object Idle : OrganizeDownloadsState()
    data class Previewing(val plan: OrganizePlan) : OrganizeDownloadsState()
    data class Running(val processed: Int, val total: Int) : OrganizeDownloadsState()
    data class Done(val movedCount: Int) : OrganizeDownloadsState()
}

object DownloadOrganizer {

    private val INCOMPLETE_SUFFIXES = listOf(".crdownload", ".part", ".tmp", ".download")

    val FOLDER_MAPPINGS: Map<DownloadGroup, String> = mapOf(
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
        DownloadGroup.APKS to "APKs"
    )

    suspend fun buildPlan(
        downloadsDir: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        nowMs: Long = System.currentTimeMillis()
    ): OrganizePlan = withContext(Dispatchers.IO) {
        if (!downloadsDir.exists() || !downloadsDir.isDirectory) {
            return@withContext OrganizePlan(emptyList())
        }

        val rawFiles = downloadsDir.listFiles() ?: return@withContext OrganizePlan(emptyList())
        val planItems = mutableListOf<OrganizePlanItem>()

        for (file in rawFiles) {
            // ONLY files directly inside Environment.DIRECTORY_DOWNLOADS (never subfolders)
            if (!file.isFile) continue

            val name = file.name
            // Skip hidden files
            if (file.isHidden || name.startsWith(".")) continue

            // Skip incomplete downloads
            val lowerName = name.lowercase(Locale.ROOT)
            if (INCOMPLETE_SUFFIXES.any { lowerName.endsWith(it) }) continue

            // Skip files modified in the last 60 seconds
            val modified = file.lastModified()
            if (nowMs - modified < 60_000L) continue

            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val size = file.length()
            val group = classifyDownloadGroup(ext, size)

            // Skip files in the "Other" group (and parent DOCUMENTS)
            if (group == DownloadGroup.OTHER || group == DownloadGroup.DOCUMENTS) continue

            val relPath = FOLDER_MAPPINGS[group] ?: continue
            val destDir = File(downloadsDir, relPath).absolutePath

            val fileItem = FileItem(
                path = file.absolutePath,
                name = name,
                isDirectory = false,
                size = size,
                lastModified = modified,
                isHidden = false,
                extension = ext,
                isReadable = file.canRead(),
                isWritable = file.canWrite()
            )

            planItems += OrganizePlanItem(
                file = fileItem,
                group = group,
                destinationDir = destDir
            )
        }

        OrganizePlan(planItems)
    }

    suspend fun applyPlan(
        plan: OrganizePlan,
        context: Context? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<MoveEntry> = withContext(Dispatchers.IO) {
        val total = plan.items.size
        var doneCount = 0
        val successfulMoves = mutableListOf<MoveEntry>()

        for (item in plan.items) {
            val src = File(item.file.path)
            if (!src.exists() || !src.isFile) {
                doneCount++
                onProgress(doneCount, total)
                continue
            }

            val destDir = File(item.destinationDir)
            destDir.mkdirs()

            val outcome = runCatching {
                FileSystemCore.copyOrMoveLocal(
                    source = src,
                    destDir = destDir,
                    isMove = true,
                    conflictResolver = { _, _ -> ConflictResolution.KEEP_BOTH },
                    onBytesCopied = {},
                    isCancelled = { false },
                    waitWhilePaused = {}
                )
            }.getOrNull()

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
                }
            }

            doneCount++
            onProgress(doneCount, total)
        }

        // Call MediaScannerConnection.scanFile for old paths and new paths so gallery and other apps do not lose files
        if (context != null && successfulMoves.isNotEmpty()) {
            val pathsToScan = (successfulMoves.map { it.originalPath } + successfulMoves.map { it.destinationPath })
                .distinct()
                .toTypedArray()
            runCatching {
                MediaScannerConnection.scanFile(context, pathsToScan, null, null)
            }
        }

        successfulMoves
    }

    suspend fun applyPlan(
        plan: OrganizePlan,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<MoveEntry> = applyPlan(plan = plan, context = null, onProgress = onProgress)
}
