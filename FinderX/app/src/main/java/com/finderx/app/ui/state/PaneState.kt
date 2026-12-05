package com.finderx.app.ui.state

import com.finderx.app.data.model.CloudBreadcrumbEntry
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.SavedServer
import com.finderx.app.data.model.SearchQuery
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.ViewMode
import com.finderx.app.data.network.ReceivedApkEvent
import com.finderx.app.data.tools.ApkSafetyReport
import java.io.File
import java.util.UUID

enum class PaneId { LEFT, RIGHT }

enum class AppSection(val label: String) {
    TV_HOME("Home"), FILES("Files"), RECENTS("Recents"), DOWNLOADS_BY_TYPE("Downloads by type"),
    TAG_FILTER("Tagged"), STORAGE_ANALYZER("Storage Analyzer"),
    RECYCLE_BIN("Recycle Bin"), WIFI_SHARE("Wi-Fi Share"), FTP_SERVER("FTP Server"), WEBFS_SERVER("WebFS Server"),
    NETWORK("Network"), TOOLS("Tools"), APK_MANAGER("APK Manager"), SECURE_VAULT("Secure Vault"), SETTINGS("Settings")
}

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val path: String,
    val title: String,
    val backStack: List<String> = emptyList(),
    val forwardStack: List<String> = emptyList(),
    val archiveContainerPath: String? = null,
    val archiveInternalPrefix: String = "",
    val archivePassword: String? = null,
    val remoteServer: SavedServer? = null,
    val cloudAccountId: String? = null,
    val cloudFolderId: String? = null,
    val cloudDisplayPath: String = "/",
    val cloudBreadcrumbs: List<CloudBreadcrumbEntry> = emptyList()
) {
    val isCloud: Boolean get() = cloudAccountId != null
}

data class PaneState(
    val paneId: PaneId, val tabs: List<BrowserTab>, val activeTabIndex: Int = 0,
    val items: List<FileItem> = emptyList(), val selectedPaths: Set<String> = emptySet(),
    val viewMode: ViewMode = ViewMode.LIST, val sortField: SortField = SortField.NAME,
    val sortOrder: SortOrder = SortOrder.ASCENDING, val filterText: String = "",
    val activeSearch: SearchQuery? = null, val isLoading: Boolean = false, val errorMessage: String? = null
) {
    val activeTab: BrowserTab get() = tabs.getOrElse(activeTabIndex) { tabs.first() }
    val selectedItems: List<FileItem> get() = items.filter { it.path in selectedPaths }
    val displayedItems: List<FileItem> get() = if (filterText.isBlank()) items else items.filter { it.name.contains(filterText.trim(), true) }
    val isSelectionMode: Boolean get() = selectedPaths.isNotEmpty()

    fun toggleSelection(path: String): PaneState =
        copy(selectedPaths = if (path in selectedPaths) selectedPaths - path else selectedPaths + path)

    fun selectAll(): PaneState =
        copy(selectedPaths = displayedItems.map(FileItem::path).toSet())

    fun invertSelection(): PaneState {
        val visiblePaths = displayedItems.map(FileItem::path).toSet()
        return copy(selectedPaths = visiblePaths - selectedPaths)
    }

    fun clearSelection(): PaneState =
        if (selectedPaths.isEmpty()) this else copy(selectedPaths = emptySet())

    fun replaceActiveTabClearingSelection(updatedTab: BrowserTab): PaneState {
        val nextTabs = tabs.toMutableList()
        if (activeTabIndex in nextTabs.indices) {
            nextTabs[activeTabIndex] = updatedTab
        }
        return copy(tabs = nextTabs, selectedPaths = emptySet())
    }
}

object PaneSelectionLogic {
    fun normalizeDirPath(path: String): String {
        val trimmed = path.trim().trimEnd('/').ifEmpty { "/" }
        return when {
            trimmed == "/sdcard" -> "/storage/emulated/0"
            trimmed.startsWith("/sdcard/") -> "/storage/emulated/0/" + trimmed.removePrefix("/sdcard/")
            trimmed == "/mnt/sdcard" -> "/storage/emulated/0"
            trimmed.startsWith("/mnt/sdcard/") -> "/storage/emulated/0/" + trimmed.removePrefix("/mnt/sdcard/")
            else -> trimmed
        }
    }

    private fun canonicalOrNormalizedDirPath(path: String): String {
        val norm = normalizeDirPath(path)
        if (norm.startsWith("content://") || norm.startsWith("cloud://") || norm.contains("!/")) {
            return norm
        }
        return runCatching {
            val f = File(norm)
            if (f.exists()) normalizeDirPath(f.canonicalPath) else norm
        }.getOrDefault(norm)
    }

    fun parentDirOf(path: String): String {
        val cleaned = normalizeDirPath(path)
        val idx = cleaned.lastIndexOf('/')
        return if (idx <= 0) "/" else cleaned.substring(0, idx)
    }

    fun isSameFolderDrop(sourcePaths: List<String>, targetDirPath: String): Boolean {
        if (sourcePaths.isEmpty()) return true
        val normTarget = normalizeDirPath(targetDirPath)
        val canonTarget = canonicalOrNormalizedDirPath(targetDirPath)
        return sourcePaths.all { src ->
            val normSrc = normalizeDirPath(src)
            val normParent = parentDirOf(normSrc)
            val canonSrc = canonicalOrNormalizedDirPath(src)
            val canonParent = parentDirOf(canonSrc)
            normSrc == normTarget ||
                normParent == normTarget ||
                canonSrc == canonTarget ||
                canonParent == canonTarget
        }
    }

    fun isSamePaneOrSameFolderDrop(
        sourcePaneName: String?,
        targetPaneName: String,
        sourcePaths: List<String>,
        targetDirPath: String,
        dualPaneEnabled: Boolean = true
    ): Boolean {
        if (!dualPaneEnabled) return true
        if (!sourcePaneName.isNullOrBlank() && sourcePaneName == targetPaneName) return true
        return isSameFolderDrop(sourcePaths, targetDirPath)
    }
}

data class PendingDropRequest(
    val sourcePaths: List<String>,
    val targetDirPath: String,
    val targetTitle: String
)

data class ClipboardState(val items: List<FileItem>, val isCut: Boolean)
enum class ViewerType { AUTO, HTML, CODE_EDITOR, IMAGE, MEDIA, PDF, MARKDOWN, HEX }
data class ViewerRequest(val file: FileItem, val viewerType: ViewerType = ViewerType.AUTO, val siblingImages: List<FileItem> = emptyList())
data class PendingArchivePrompt(
    val archivePath: String,
    val paneId: PaneId,
    val isExtraction: Boolean,
    val destinationDir: String? = null,
    val internalPrefix: String = "",
    val pendingApkItem: FileItem? = null
)
data class TagFilterState(val tagColor: TagColor? = null, val items: List<FileItem> = emptyList())
data class IncomingExternalFile(
    val stagedPath: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)
data class IncomingFileRequest(
    val files: List<IncomingExternalFile>,
    val preferSaveAs: Boolean
)
data class SnackbarNotice(
    val id: String = UUID.randomUUID().toString(),
    val message: String,
    val actionLabel: String? = null,
    val isUndoAction: Boolean = false,
    val durationMs: Long = 4000L
)

data class PendingApkInstallRequest(
    val item: FileItem,
    val transferId: String? = null,
    val appName: String = item.name
)

data class ReceivedApkReviewState(
    val event: ReceivedApkEvent,
    val isInspecting: Boolean = true,
    val report: ApkSafetyReport? = null,
    val isPairedSender: Boolean = false,
    val isSenderTrusted: Boolean = false
)

