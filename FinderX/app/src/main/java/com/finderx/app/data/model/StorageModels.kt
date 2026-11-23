package com.finderx.app.data.model

import android.net.Uri

enum class VolumeType(val label: String) {
    INTERNAL("Internal Storage"), SD_CARD("SD Card"), USB_OTG("USB Drive"),
    SAF_TREE("External Volume (SAF)"), SHIZUKU_DATA("Android/data (Shizuku)"), ROOT("Root (/)")
}

data class StorageVolumeInfo(
    val id: String, val label: String, val path: String, val type: VolumeType,
    val totalBytes: Long, val freeBytes: Long, val safUri: Uri? = null
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class StorageCategoryStat(val category: FileCategory, val totalBytes: Long, val fileCount: Int, val colorHex: Long)

data class StorageAnalysisResult(
    val totalStorageBytes: Long, val usedStorageBytes: Long, val freeStorageBytes: Long,
    val categories: List<StorageCategoryStat>, val largestFiles: List<FileItem>, val scannedFilesCount: Int
)

data class RecycleBinItem(
    val id: String, val originalPath: String, val originalName: String,
    val storedPath: String, val isDirectory: Boolean, val sizeBytes: Long, val deletedAtMs: Long
)
