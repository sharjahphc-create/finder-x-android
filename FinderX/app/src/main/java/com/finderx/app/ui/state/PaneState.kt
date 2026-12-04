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
import java.util.UUID

enum class PaneId { LEFT, RIGHT }

enum class AppSection(val label: String) {
    TV_HOME("Home"), FILES("Files"), RECENTS("Recents"), TAG_FILTER("Tagged"), STORAGE_ANALYZER("Storage Analyzer"),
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
}

data class ClipboardState(val items: List<FileItem>, val isCut: Boolean)
enum class ViewerType { AUTO, HTML, CODE_EDITOR, IMAGE, MEDIA, PDF, MARKDOWN, HEX }
data class ViewerRequest(val file: FileItem, val viewerType: ViewerType = ViewerType.AUTO, val siblingImages: List<FileItem> = emptyList())
data class PendingArchivePrompt(val archivePath: String, val paneId: PaneId, val isExtraction: Boolean, val destinationDir: String? = null)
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
