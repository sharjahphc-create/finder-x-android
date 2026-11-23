package com.finderx.app.data.model

import android.graphics.drawable.Drawable

data class DuplicateGroup(val hash: String, val sizeBytes: Long, val files: List<FileItem>) {
    val reclaimableBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class JunkItem(val path: String, val name: String, val reason: String, val sizeBytes: Long)

data class InstalledAppInfo(
    val packageName: String, val appName: String, val versionName: String, val apkPath: String,
    val apkSizeBytes: Long, val isSystemApp: Boolean, val installedTimeMs: Long, val icon: Drawable?
)

data class BatchRenameRule(
    val prefix: String = "", val suffix: String = "", val findText: String = "", val replaceText: String = "",
    val useRegex: Boolean = false, val addCounter: Boolean = false, val counterStart: Int = 1,
    val counterPadding: Int = 2, val caseTransform: CaseTransform = CaseTransform.NONE
)

enum class CaseTransform(val label: String) {
    NONE("Keep Original"), LOWERCASE("lowercase"), UPPERCASE("UPPERCASE"), TITLE("Title Case")
}

data class BatchRenamePreview(val original: FileItem, val newName: String)

data class VaultEntry(
    val id: String, val originalName: String, val originalSize: Long,
    val mimeType: String, val addedAtMs: Long, val encryptedFilePath: String
)

data class CloudProviderStub(
    val id: String, val name: String, val description: String,
    val status: String = "Optional connector stub — connect your own OAuth client to enable"
)
