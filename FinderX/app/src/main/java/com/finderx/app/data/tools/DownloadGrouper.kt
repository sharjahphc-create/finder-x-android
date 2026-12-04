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

    suspend fun scanDownloads(
        downloadsDir: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    ): Map<DownloadGroup, List<FileItem>> = withContext(Dispatchers.IO) {
        val rawFiles = downloadsDir.listFiles() ?: return@withContext emptyMap()
        val grouped = LinkedHashMap<DownloadGroup, MutableList<FileItem>>()

        for (file in rawFiles) {
            if (!file.isFile) continue
            val name = file.name
            if (file.isHidden || name.startsWith(".")) continue
            val lowerName = name.lowercase(Locale.ROOT)
            if (INCOMPLETE_SUFFIXES.any { lowerName.endsWith(it) }) continue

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

        grouped.mapValues { (_, list) ->
            list.sortedByDescending { it.lastModified }
        }
    }
}

suspend fun scanDownloads(): Map<DownloadGroup, List<FileItem>> = DownloadGrouper.scanDownloads()
