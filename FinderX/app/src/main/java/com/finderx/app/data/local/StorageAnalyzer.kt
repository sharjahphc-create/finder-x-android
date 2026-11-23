package com.finderx.app.data.local

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.StorageAnalysisResult
import com.finderx.app.data.model.StorageCategoryStat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class StorageAnalyzer(private val context: Context) {

    private val categoryColors = mapOf(
        FileCategory.IMAGE to 0xFF34C759L, FileCategory.VIDEO to 0xFFAF52DEL,
        FileCategory.AUDIO to 0xFFFF2D55L, FileCategory.DOCUMENT to 0xFF007AFFL,
        FileCategory.PDF to 0xFFFF3B30L, FileCategory.ARCHIVE to 0xFFFF9500L,
        FileCategory.APK to 0xFF30B0C7L, FileCategory.CODE to 0xFF5856D6L,
        FileCategory.HTML to 0xFF0A84FFL, FileCategory.OTHER to 0xFF8E8E93L
    )

    suspend fun analyze(
        rootPath: String = Environment.getExternalStorageDirectory().absolutePath,
        onProgress: (Int) -> Unit = {}
    ): StorageAnalysisResult = withContext(Dispatchers.IO) {
        val stat = StatFs(rootPath)
        val total = stat.totalBytes; val free = stat.availableBytes; val used = (total - free).coerceAtLeast(0L)
        val sizeByCat = mutableMapOf<FileCategory, Long>()
        val countByCat = mutableMapOf<FileCategory, Int>()
        val largest = mutableListOf<FileItem>()
        var scanned = 0

        fun walk(dir: File, depth: Int) {
            if (depth > 16) return
            dir.listFiles()?.forEach { child ->
                if (child.isDirectory) {
                    if (child.name == "Android" && depth == 0) {
                        File(child, "media").takeIf { it.exists() }?.let { walk(it, depth + 1) }
                        File(child, "obb").takeIf { it.exists() }?.let { walk(it, depth + 1) }
                    } else walk(child, depth + 1)
                } else if (child.isFile) {
                    scanned++; if (scanned % 250 == 0) onProgress(scanned)
                    val len = child.length()
                    val ext = child.extension.lowercase(Locale.ROOT)
                    val cat = FileItem.classifyCategory(false, ext)
                    sizeByCat[cat] = (sizeByCat[cat] ?: 0L) + len
                    countByCat[cat] = (countByCat[cat] ?: 0) + 1
                    if (len >= 5L * 1024L * 1024L) {
                        largest += FileItem(child.absolutePath, child.name, false, len, child.lastModified(), extension = ext, category = cat)
                    }
                }
            }
        }
        walk(File(rootPath), 0); onProgress(scanned)

        val stats = sizeByCat.entries.map { (cat, bytes) ->
            StorageCategoryStat(cat, bytes, countByCat[cat] ?: 0, categoryColors[cat] ?: 0xFF8E8E93L)
        }.sortedByDescending { it.totalBytes }

        StorageAnalysisResult(total, used, free, stats, largest.sortedByDescending { it.size }.take(30), scanned)
    }
}
