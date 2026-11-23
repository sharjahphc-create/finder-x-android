package com.finderx.app.data.model

enum class ArchiveFormat(val extension: String, val supportsCreation: Boolean, val supportsEncryption: Boolean) {
    ZIP("zip", true, true), RAR("rar", false, false), SEVEN_Z("7z", true, false),
    TAR("tar", true, false), TAR_GZ("tar.gz", true, false), GZ("gz", true, false),
    BZ2("bz2", true, false), XZ("xz", true, false)
}

data class ArchiveEntryItem(
    val fullPath: String, val name: String, val isDirectory: Boolean,
    val uncompressedSize: Long, val lastModified: Long, val isEncrypted: Boolean
)

data class ArchiveProgress(val currentEntry: String, val completedCount: Int, val totalCount: Int) {
    val fraction: Float get() = if (totalCount > 0) (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) else 0f
}
