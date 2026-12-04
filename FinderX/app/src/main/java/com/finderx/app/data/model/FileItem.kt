package com.finderx.app.data.model

import android.net.Uri
import java.util.Locale

enum class FileCategory(val displayName: String) {
    FOLDER("Folder"), IMAGE("Images"), VIDEO("Videos"), AUDIO("Audio"),
    DOCUMENT("Documents"), PDF("PDF"), ARCHIVE("Archives"), CODE("Code & Text"),
    APK("APK"), HTML("Web / HTML"), OTHER("Other")
}

enum class SortField(val label: String) { NAME("Name"), SIZE("Size"), DATE("Date Modified"), TYPE("Kind") }
enum class SortOrder(val label: String) { ASCENDING("Ascending"), DESCENDING("Descending") }
enum class ViewMode(val label: String) { ICONS("Icons"), LIST("List"), COLUMNS("Columns") }
enum class TagColor(val label: String, val colorHex: Long) {
    RED("Red", 0xFFFF3B30), ORANGE("Orange", 0xFFFF9500), YELLOW("Yellow", 0xFFFFCC00),
    GREEN("Green", 0xFF34C759), BLUE("Blue", 0xFF007AFF), PURPLE("Purple", 0xFFAF52DE), GRAY("Gray", 0xFF8E8E93)
}
enum class ConflictResolution { REPLACE, SKIP, KEEP_BOTH }
enum class FileOperationType(val label: String) { COPY("Copying"), MOVE("Moving"), DELETE("Deleting"), EXTRACT("Extracting"), COMPRESS("Compressing") }

enum class DownloadGroup(val label: String, val parent: DownloadGroup?) {
    DOCUMENTS("Documents", null),
    PDF("PDF", DOCUMENTS),
    WORD("Word", DOCUMENTS),
    EXCEL("Excel", DOCUMENTS),
    POWERPOINT("PowerPoint", DOCUMENTS),
    EBOOKS("eBooks", DOCUMENTS),
    TEXT("Text", DOCUMENTS),
    IMAGES("Images", null),
    VIDEOS("Videos", null),
    AUDIO("Audio", null),
    ARCHIVES("Archives", null),
    APKS("APKs", null),
    OTHER("Other", null)
}

fun classifyDownloadGroup(extension: String, sizeBytes: Long = 0L): DownloadGroup {
    val ext = extension.trim().trimStart('.').lowercase(Locale.ROOT)
    return when (ext) {
        "pdf" -> DownloadGroup.PDF
        "doc", "docx", "odt", "rtf" -> DownloadGroup.WORD
        "xls", "xlsx", "csv" -> DownloadGroup.EXCEL
        "ppt", "pptx" -> DownloadGroup.POWERPOINT
        "epub" -> DownloadGroup.EBOOKS
        "txt", "md" -> DownloadGroup.TEXT
        "ts" -> if (sizeBytes > 5L * 1024L * 1024L) DownloadGroup.VIDEOS else DownloadGroup.OTHER
        in FileItem.IMAGE_EXTENSIONS -> DownloadGroup.IMAGES
        in FileItem.VIDEO_EXTENSIONS -> DownloadGroup.VIDEOS
        in FileItem.AUDIO_EXTENSIONS -> DownloadGroup.AUDIO
        in FileItem.ARCHIVE_EXTENSIONS -> DownloadGroup.ARCHIVES
        "apk", "apks", "xapk", "apkm" -> DownloadGroup.APKS
        else -> DownloadGroup.OTHER
    }
}

data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val lastModified: Long = 0L,
    val isHidden: Boolean = name.startsWith("."),
    val extension: String = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT),
    val mimeType: String = "*/*",
    val category: FileCategory = classifyCategory(isDirectory, extension),
    val childCount: Int = 0,
    val isReadable: Boolean = true,
    val isWritable: Boolean = true,
    val safUri: Uri? = null,
    val isArchiveEntry: Boolean = false,
    val archiveContainerPath: String? = null,
    val archiveInternalPath: String? = null,
    val isRemote: Boolean = false,
    val remoteServerId: String? = null,
    val tagColor: TagColor? = null
) {
    val isArchiveFile: Boolean
        get() = !isDirectory && extension in ARCHIVE_EXTENSIONS || name.lowercase(Locale.ROOT).endsWith(".tar.gz")

    companion object {
        val ARCHIVE_EXTENSIONS = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "jar")
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "ico")
        val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "m4v")
        val AUDIO_EXTENSIONS = setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma")
        val CODE_EXTENSIONS = setOf(
            "txt", "json", "xml", "css", "js", "ts", "tsx", "jsx", "kt", "kts", "java",
            "py", "md", "markdown", "log", "sh", "bash", "yaml", "yml", "toml", "ini",
            "conf", "properties", "gradle", "c", "cpp", "h", "hpp", "rs", "go", "sql", "csv"
        )
        val HTML_EXTENSIONS = setOf("html", "htm", "xhtml")
        val DOC_EXTENSIONS = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "rtf", "epub")

        fun classifyCategory(isDirectory: Boolean, ext: String): FileCategory {
            if (isDirectory) return FileCategory.FOLDER
            return when (ext.lowercase(Locale.ROOT)) {
                in IMAGE_EXTENSIONS -> FileCategory.IMAGE
                in VIDEO_EXTENSIONS -> FileCategory.VIDEO
                in AUDIO_EXTENSIONS -> FileCategory.AUDIO
                "pdf" -> FileCategory.PDF
                in HTML_EXTENSIONS -> FileCategory.HTML
                in CODE_EXTENSIONS -> FileCategory.CODE
                in ARCHIVE_EXTENSIONS -> FileCategory.ARCHIVE
                "apk", "apks", "xapk", "apkm" -> FileCategory.APK
                in DOC_EXTENSIONS -> FileCategory.DOCUMENT
                else -> FileCategory.OTHER
            }
        }
    }
}

data class FileProperties(
    val file: FileItem, val absolutePath: String, val sizeBytes: Long, val itemCount: Int,
    val lastModified: Long, val createdTime: Long, val permissionsPosix: String,
    val md5: String?, val sha256: String?, val mimeType: String
)
data class BookmarkItem(val id: String, val label: String, val path: String)
data class SearchQuery(
    val query: String = "", val extensionFilter: String = "",
    val minSizeBytes: Long? = null, val maxSizeBytes: Long? = null,
    val modifiedAfterMs: Long? = null, val modifiedBeforeMs: Long? = null, val recursive: Boolean = true
)
data class ConflictRequest(val sourceName: String, val destinationPath: String, val onDecision: (ConflictResolution, Boolean) -> Unit)
data class FileOperationProgress(
    val id: String, val type: FileOperationType, val currentFileName: String,
    val processedItems: Int, val totalItems: Int, val processedBytes: Long, val totalBytes: Long,
    val isPaused: Boolean = false, val isCancelled: Boolean = false, val isCompleted: Boolean = false,
    val errorMessage: String? = null
) {
    val fraction: Float
        get() = when {
            totalBytes > 0L -> (processedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalItems > 0 -> (processedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 0L) return "—"
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) { value /= 1024.0; unitIndex++ }
    return String.format(Locale.US, "%.1f %s", value, units[unitIndex])
}
