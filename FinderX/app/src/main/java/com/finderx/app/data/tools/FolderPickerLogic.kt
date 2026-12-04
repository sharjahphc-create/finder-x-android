package com.finderx.app.data.tools

private val MULTIPLE_SLASHES = Regex("/+")

/**
 * Pure Kotlin path helpers for the in-app [com.finderx.app.ui.components.FolderPickerDialog].
 * Contains no Android framework dependencies so it can be unit tested directly on the JVM.
 */
object FolderPickerLogic {

    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""
        val collapsed = trimmed.replace(MULTIPLE_SLASHES, "/")
        return if (collapsed.length > 1) collapsed.trimEnd('/') else collapsed
    }

    fun isStorageRoot(path: String, roots: Collection<String>): Boolean {
        val normalized = normalizePath(path)
        if (normalized.isEmpty()) return false
        return roots.any { root ->
            val normalizedRoot = normalizePath(root)
            normalizedRoot.isNotEmpty() && normalizedRoot == normalized
        }
    }

    fun parentOf(path: String, roots: Collection<String>): String? {
        val normalized = normalizePath(path)
        if (normalized.isEmpty() || normalized == "/") return null
        if (isStorageRoot(normalized, roots)) return null
        val lastSlash = normalized.lastIndexOf('/')
        if (lastSlash < 0) return null
        return if (lastSlash == 0) "/" else normalized.substring(0, lastSlash)
    }

    fun isValidFolderName(name: String): Boolean = folderNameError(name) == null

    fun folderNameError(name: String): String? {
        if (name.isEmpty() || name.isBlank()) return "Folder name cannot be empty"
        if (name != name.trim()) return "Folder name cannot start or end with spaces"
        if (name == "." || name == "..") return "Invalid folder name"
        if (name.contains('/') || name.contains('\\')) return "Folder name cannot contain slashes"
        if (name.any { it.code < 0x20 }) return "Folder name contains invalid characters"
        return null
    }

    fun ellipsizePathMiddle(path: String, maxLength: Int = 44): String {
        if (maxLength < 5 || path.length <= maxLength) return path
        val headLen = ((maxLength - 1) * 0.4f).toInt().coerceAtLeast(1)
        val tailLen = (maxLength - 1 - headLen).coerceAtLeast(1)
        return "${path.take(headLen)}…${path.takeLast(tailLen)}"
    }

    fun resolveInitialPath(
        initialPath: String,
        primaryRoot: String,
        isExistingDirectory: (String) -> Boolean
    ): String {
        val candidate = normalizePath(initialPath)
        if (candidate.isNotEmpty() && isExistingDirectory(candidate)) {
            return candidate
        }
        return normalizePath(primaryRoot)
    }
}

fun isStorageRoot(path: String, roots: Collection<String>): Boolean =
    FolderPickerLogic.isStorageRoot(path, roots)

fun parentOf(path: String, roots: Collection<String>): String? =
    FolderPickerLogic.parentOf(path, roots)

fun isValidFolderName(name: String): Boolean =
    FolderPickerLogic.isValidFolderName(name)
