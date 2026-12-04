package com.finderx.app.data.tools

import android.os.Environment
import com.finderx.app.data.model.DownloadGroup
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.classifyDownloadGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object DownloadGrouper {

    private val INCOMPLETE_SUFFIXES = listOf(".crdownload", ".part", ".tmp", ".download")

    val CATEGORY_SUBDIRECTORIES = listOf(
        "Documents/PDF",
        "Documents/Word",
        "Documents/Excel",
        "Documents/PowerPoint",
        "Documents/eBooks",
        "Documents/Text",
        "Images",
        "Videos",
        "Audio",
        "Archives",
        "APKs"
    )

    suspend fun scanDownloads(
        downloadsDir: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    ): Map<DownloadGroup, List<FileItem>> = withContext(Dispatchers.IO) {
        if (!downloadsDir.exists() || !downloadsDir.isDirectory) return@withContext emptyMap()
        val grouped = LinkedHashMap<DownloadGroup, MutableList<FileItem>>()

        fun processFile(file: File) {
            if (!file.isFile) return
            val name = file.name
            if (file.isHidden || name.startsWith(".")) return
            val lowerName = name.lowercase(Locale.ROOT)
            if (INCOMPLETE_SUFFIXES.any { lowerName.endsWith(it) }) return

            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val size = file.length()
            val item = FileItem(
                path = file.absolutePath,
                name = name,
                isDirectory = false,
                size = size,
                lastModified = file.lastModified(),
                isHidden = false,
                extension = ext,
                isReadable = file.canRead(),
                isWritable = file.canWrite()
            )
            val group = classifyDownloadGroup(ext, size)
            grouped.getOrPut(group) { mutableListOf() }.add(item)
        }

        // 1. Scan direct files in downloadsDir (no subfolders)
        downloadsDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                processFile(file)
            }
        }

        // 2. Scan files inside category folders created above (Download/Documents/PDF, Download/Images, etc.)
        for (subPath in CATEGORY_SUBDIRECTORIES) {
            val subFolder = File(downloadsDir, subPath)
            if (subFolder.isDirectory) {
                subFolder.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        processFile(file)
                    }
                }
            }
        }

        grouped.mapValues { (_, list) ->
            list.sortedByDescending { it.lastModified }
        }
    }
}

suspend fun scanDownloads(): Map<DownloadGroup, List<FileItem>> = DownloadGrouper.scanDownloads()
