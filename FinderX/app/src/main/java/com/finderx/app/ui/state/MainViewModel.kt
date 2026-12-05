package com.finderx.app.ui.state

import android.media.MediaScannerConnection
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.finderx.app.data.cloud.CloudOAuthHelper
import com.finderx.app.data.local.CopyEntry
import com.finderx.app.data.local.ExtractEntry
import com.finderx.app.data.local.FileSystemCore
import com.finderx.app.data.local.MoveEntry
import com.finderx.app.data.local.RenameEntry
import com.finderx.app.data.local.ShizukuStatus
import com.finderx.app.data.local.TransferOutcome
import com.finderx.app.data.local.UndoActionResult
import com.finderx.app.data.local.UndoState
import com.finderx.app.data.local.UndoableOperation
import com.finderx.app.data.model.AppSettings
import com.finderx.app.data.model.ApkInstallStatus
import com.finderx.app.data.model.ArchiveFormat
import com.finderx.app.data.model.BatchRenamePreview
import com.finderx.app.data.model.BookmarkItem
import com.finderx.app.data.model.CloudAccount
import com.finderx.app.data.model.CloudBreadcrumbEntry
import com.finderx.app.data.model.CloudProviderType
import com.finderx.app.data.model.ConflictRequest
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.FileOperationProgress
import com.finderx.app.data.model.FileOperationType
import com.finderx.app.data.model.FileProperties
import com.finderx.app.data.model.InstalledAppInfo
import com.finderx.app.data.model.PairedDevice
import com.finderx.app.data.model.SavedServer
import com.finderx.app.data.model.SearchQuery
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.StorageVolumeInfo
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.ViewMode
import com.finderx.app.data.network.ReceivedApkEvent
import com.finderx.app.data.network.ShareQueueItem
import com.finderx.app.data.network.WifiShareState
import com.finderx.app.data.tools.ApkSafetyValidator
import com.finderx.app.data.tools.BundleValidationResult
import com.finderx.app.data.tools.CommandCategory
import com.finderx.app.data.tools.CommandIconKey
import com.finderx.app.data.tools.CommandRegistry
import com.finderx.app.data.tools.DownloadOrganizer
import com.finderx.app.data.tools.FolderOrganizer
import com.finderx.app.data.tools.LocalApkFileInfo
import com.finderx.app.data.tools.OrganizeDownloadsState
import com.finderx.app.data.tools.OrganizeEligibility
import com.finderx.app.data.tools.OrganizePlan
import com.finderx.app.data.tools.OrganizeState
import com.finderx.app.data.tools.PaletteCommand
import com.finderx.app.data.tools.PalettePathCandidate
import com.finderx.app.data.tools.PalettePathScanner
import com.finderx.app.data.tools.PaletteResultSource
import com.finderx.app.data.tools.PaletteSearchResults
import com.finderx.app.di.AppContainer
import com.finderx.app.service.ApkInstallResultReceiver
import com.finderx.app.service.FileOperationService
import com.finderx.app.ui.tv.DeviceProfile
import com.finderx.app.ui.viewers.BuiltInViewerPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

class MainViewModel(val container: AppContainer) : ViewModel() {

    private val primaryRoot = container.fileSystemRepository.getPrimaryStoragePath()
    val isTv: Boolean = DeviceProfile.isTv(container.appContext)

    val settings: StateFlow<AppSettings> = container.settingsRepository.settingsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val bookmarks: StateFlow<List<BookmarkItem>> = container.settingsRepository.bookmarksFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val fileTags: StateFlow<Map<String, TagColor>> = container.settingsRepository.tagsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val savedServers: StateFlow<List<SavedServer>> = container.secureCredentialStore.servers
    val cloudAccounts: StateFlow<List<CloudAccount>> = container.cloudManager.accounts
    val configuredCloudProviders: List<CloudProviderType> = container.cloudManager.configuredProviders
    val pairedDevices: StateFlow<List<PairedDevice>> = container.wifiShareEngine.pairedDevices
    val wifiShareState: StateFlow<WifiShareState> = container.wifiShareEngine.state
    private val _localOperationProgress = MutableStateFlow<FileOperationProgress?>(null)
    val operationProgress: StateFlow<FileOperationProgress?> = combine(
        FileOperationService.progress,
        _localOperationProgress
    ) { serviceProg, localProg ->
        serviceProg ?: localProg
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val conflictRequest: StateFlow<ConflictRequest?> = FileOperationService.conflictRequest
    val shizukuStatus: StateFlow<ShizukuStatus> = container.shizukuFileHelper.status
    val undoState: StateFlow<UndoState> = container.undoManager.state

    private val _storageVolumes = MutableStateFlow<List<StorageVolumeInfo>>(emptyList())
    val storageVolumes: StateFlow<List<StorageVolumeInfo>> = _storageVolumes.asStateFlow()

    private val _currentSection = MutableStateFlow(if (isTv) AppSection.TV_HOME else AppSection.FILES)
    val currentSection: StateFlow<AppSection> = _currentSection.asStateFlow()

    private val _wifiSharePreferReceive = MutableStateFlow(false)
    val wifiSharePreferReceive: StateFlow<Boolean> = _wifiSharePreferReceive.asStateFlow()

    private val _dualPaneEnabled = MutableStateFlow(false)
    val dualPaneEnabled: StateFlow<Boolean> = _dualPaneEnabled.asStateFlow()

    private val _activePaneId = MutableStateFlow(PaneId.LEFT)
    val activePaneId: StateFlow<PaneId> = _activePaneId.asStateFlow()

    private val _leftPane = MutableStateFlow(PaneState(PaneId.LEFT, listOf(BrowserTab(path = primaryRoot, title = "Internal"))))
    val leftPane: StateFlow<PaneState> = _leftPane.asStateFlow()

    private val _rightPane = MutableStateFlow(PaneState(PaneId.RIGHT, listOf(BrowserTab(path = "$primaryRoot/Download", title = "Download"))))
    val rightPane: StateFlow<PaneState> = _rightPane.asStateFlow()

    private val _clipboard = MutableStateFlow<ClipboardState?>(null)
    val clipboard: StateFlow<ClipboardState?> = _clipboard.asStateFlow()

    private val _quickLookItem = MutableStateFlow<FileItem?>(null)
    val quickLookItem: StateFlow<FileItem?> = _quickLookItem.asStateFlow()

    private val _properties = MutableStateFlow<FileProperties?>(null)
    val properties: StateFlow<FileProperties?> = _properties.asStateFlow()

    private val _viewerRequest = MutableStateFlow<ViewerRequest?>(null)
    val viewerRequest: StateFlow<ViewerRequest?> = _viewerRequest.asStateFlow()

    private val _openWithRequest = MutableStateFlow<FileItem?>(null)
    val openWithRequest: StateFlow<FileItem?> = _openWithRequest.asStateFlow()

    private val _pendingArchivePassword = MutableStateFlow<PendingArchivePrompt?>(null)
    val pendingArchivePassword: StateFlow<PendingArchivePrompt?> = _pendingArchivePassword.asStateFlow()

    private val _recentItems = MutableStateFlow<List<FileItem>>(emptyList())
    val recentItems: StateFlow<List<FileItem>> = _recentItems.asStateFlow()

    private val _tagFilter = MutableStateFlow(TagFilterState())
    val tagFilter: StateFlow<TagFilterState> = _tagFilter.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _snackbarNotice = MutableStateFlow<SnackbarNotice?>(null)
    val snackbarNotice: StateFlow<SnackbarNotice?> = _snackbarNotice.asStateFlow()

    private val _pendingApkInstall = MutableStateFlow<PendingApkInstallRequest?>(null)
    val pendingApkInstall: StateFlow<PendingApkInstallRequest?> = _pendingApkInstall.asStateFlow()

    private val _receivedApkQueue = MutableStateFlow<List<ReceivedApkEvent>>(emptyList())
    val receivedApkQueue: StateFlow<List<ReceivedApkEvent>> = _receivedApkQueue.asStateFlow()

    private val _activeReceivedApkReview = MutableStateFlow<ReceivedApkReviewState?>(null)
    val activeReceivedApkReview: StateFlow<ReceivedApkReviewState?> = _activeReceivedApkReview.asStateFlow()

    @Volatile
    private var awaitingReceivedInstallTransferId: String? = null

    private val _incomingFileRequest = MutableStateFlow<IncomingFileRequest?>(null)
    val incomingFileRequest: StateFlow<IncomingFileRequest?> = _incomingFileRequest.asStateFlow()

    private val _pendingNewConnection = MutableStateFlow(false)
    val pendingNewConnection: StateFlow<Boolean> = _pendingNewConnection.asStateFlow()

    private val _pendingDropRequest = MutableStateFlow<PendingDropRequest?>(null)
    val pendingDropRequest: StateFlow<PendingDropRequest?> = _pendingDropRequest.asStateFlow()

    private val _organizeDownloadsState = MutableStateFlow<OrganizeDownloadsState>(OrganizeDownloadsState.Idle)
    val organizeDownloadsState: StateFlow<OrganizeDownloadsState> = _organizeDownloadsState.asStateFlow()

    private val _organizeState = MutableStateFlow<OrganizeState>(OrganizeState.Idle)
    val organizeState: StateFlow<OrganizeState> = _organizeState.asStateFlow()

    val commandRegistry = CommandRegistry()

    private val _commandPaletteOpen = MutableStateFlow(false)
    val commandPaletteOpen: StateFlow<Boolean> = _commandPaletteOpen.asStateFlow()

    private val _commandPaletteQuery = MutableStateFlow("")
    val commandPaletteQuery: StateFlow<String> = _commandPaletteQuery.asStateFlow()

    private val _commandPaletteResults = MutableStateFlow(
        PaletteSearchResults(emptyList(), emptyList(), emptyList(), isEmptyQuery = true)
    )
    val commandPaletteResults: StateFlow<PaletteSearchResults> = _commandPaletteResults.asStateFlow()

    private val _pendingCreateDialogRequest = MutableStateFlow<Boolean?>(null)
    val pendingCreateDialogRequest: StateFlow<Boolean?> = _pendingCreateDialogRequest.asStateFlow()

    private val _storageMapInitialPath = MutableStateFlow<String?>(null)
    val storageMapInitialPath: StateFlow<String?> = _storageMapInitialPath.asStateFlow()

    private var organizePreviewJob: Job? = null
    private var organizeJob: Job? = null
    private var paletteScanJob: Job? = null
    private var paletteShallowCandidates: List<PalettePathCandidate> = emptyList()
    private var lastOrganizedScanPaths: List<String> = emptyList()

    init {
        FileOperationService.onOperationFinishedCallback = { refreshAllPanes() }
        FileOperationService.onTransferCompletedCallback = { isMove, outcomes ->
            viewModelScope.launch { onTransferCompleted(isMove, outcomes) }
        }
        FileOperationService.onCloudTransferFinishedCallback = { msg ->
            showMessage(msg)
        }
        viewModelScope.launch {
            container.wifiShareEngine.apkReceived.collect { evt ->
                _receivedApkQueue.update { cur ->
                    if (cur.any { it.transferId == evt.transferId }) cur else cur + evt
                }
                if (_activeReceivedApkReview.value == null && awaitingReceivedInstallTransferId == null) {
                    inspectNextReceivedApk()
                }
            }
        }
        viewModelScope.launch {
            ApkInstallResultReceiver.installOutcomes.collect { outcome ->
                val tid = outcome.transferId ?: return@collect
                container.wifiShareEngine.reportApkInstallStatus(
                    transferId = tid,
                    status = outcome.status,
                    reason = outcome.reason
                )
                if (awaitingReceivedInstallTransferId == tid) {
                    awaitingReceivedInstallTransferId = null
                    if (_activeReceivedApkReview.value == null && _receivedApkQueue.value.isNotEmpty()) {
                        inspectNextReceivedApk()
                    }
                }
            }
        }
        viewModelScope.launch {
            val s = container.settingsRepository.settingsFlow.first()
            _dualPaneEnabled.value = if (isTv) false else s.dualPaneDefault
            val leftStart = s.lastLeftPanePath.takeIf { it.isNotBlank() && (it.startsWith("content://") || File(it).exists()) } ?: primaryRoot
            val rightStart = s.lastRightPanePath.takeIf { it.isNotBlank() && (it.startsWith("content://") || File(it).exists()) }
                ?: File(primaryRoot, "Download").takeIf { it.exists() }?.absolutePath ?: primaryRoot

            _leftPane.update { it.copy(tabs = listOf(BrowserTab(path = leftStart, title = folderTitle(leftStart))), viewMode = s.defaultViewMode, sortField = s.defaultSortField, sortOrder = s.defaultSortOrder) }
            _rightPane.update { it.copy(tabs = listOf(BrowserTab(path = rightStart, title = folderTitle(rightStart))), viewMode = s.defaultViewMode, sortField = s.defaultSortField, sortOrder = s.defaultSortOrder) }
            container.recycleBinManager.autoCleanExpired(s.recycleBinRetentionDays)
            container.shizukuFileHelper.refreshStatus()
            _storageVolumes.value = container.fileSystemRepository.getStorageVolumes(s.rootExplorerEnabled, s.shizukuEnabled)
            loadPane(PaneId.LEFT)
            loadPane(PaneId.RIGHT)

            // Keep discovery active for paired TV "TV online" status and auto-reconnect
            container.wifiShareEngine.startRadar()
            if (isTv) {
                container.wifiShareEngine.ensureTvBackgroundHostIfPaired()
            } else {
                container.wifiShareEngine.refreshPairedOnlineStatus()
            }
        }
        registerDefaultCommands()
    }

    fun selectSection(section: AppSection) {
        if (section != AppSection.WIFI_SHARE) _wifiSharePreferReceive.value = false
        if (section != AppSection.NETWORK) _pendingNewConnection.value = false
        _currentSection.value = section
        if (section == AppSection.RECENTS) loadRecents()
    }
    fun requestNewConnection() {
        _pendingNewConnection.value = true
        _currentSection.value = AppSection.NETWORK
    }
    fun consumeNewConnectionRequest() {
        _pendingNewConnection.value = false
    }
    fun openPrimaryStorage() { navigateActivePane(primaryRoot) }
    fun openDownloadsFolder() {
        val dir = File(primaryRoot, "Download").takeIf { it.exists() }?.absolutePath ?: primaryRoot
        navigateActivePane(dir)
    }
    fun openWifiShareReceive() {
        _wifiSharePreferReceive.value = true
        _currentSection.value = AppSection.WIFI_SHARE
    }
    fun consumeWifiSharePreferReceive() { _wifiSharePreferReceive.value = false }
    fun openTagFilter(tag: TagColor) {
        _currentSection.value = AppSection.TAG_FILTER
        viewModelScope.launch {
            val tagged = fileTags.value.filterValues { it == tag }.keys.mapNotNull { p -> File(p).takeIf { it.exists() }?.let { container.fileSystemRepository.toFileItem(it, tag) } }
            _tagFilter.value = TagFilterState(tag, tagged)
        }
    }
    fun toggleDualPane() { val next = !_dualPaneEnabled.value; _dualPaneEnabled.value = next; if (next) loadPane(PaneId.RIGHT) }
    fun setActivePane(paneId: PaneId) {
        if (_activePaneId.value != paneId) {
            clearSelection(otherPane(paneId))
        }
        _activePaneId.value = paneId
    }
    private fun paneMutable(paneId: PaneId) = if (paneId == PaneId.LEFT) _leftPane else _rightPane
    fun otherPane(paneId: PaneId) = if (paneId == PaneId.LEFT) PaneId.RIGHT else PaneId.LEFT
    fun refreshVolumes() {
        viewModelScope.launch {
            val s = settings.value
            _storageVolumes.value = container.fileSystemRepository.getStorageVolumes(s.rootExplorerEnabled, s.shizukuEnabled)
        }
    }
    fun onSafTreeAdded(uri: Uri) { refreshVolumes(); navigatePane(_activePaneId.value, uri.toString()); showMessage("External volume mounted via SAF") }
    fun refreshAllPanes() { refreshVolumes(); loadPane(PaneId.LEFT); if (_dualPaneEnabled.value) loadPane(PaneId.RIGHT) }
    fun navigateActivePane(path: String) { _currentSection.value = AppSection.FILES; navigatePane(_activePaneId.value, path) }

    fun beginCloudSignIn(provider: CloudProviderType): Result<String> =
        container.cloudManager.beginAuthorization(provider)

    fun handleCloudOAuthRedirect(uriString: String) {
        showMessage("Completing cloud sign-in...")
        viewModelScope.launch {
            container.cloudManager.handleAuthRedirect(uriString).fold(
                onSuccess = { account ->
                    val label = account.email.ifBlank { account.displayName }
                    showMessage("Connected ${account.provider.displayName} ($label)")
                    openCloudAccountInPane(account)
                },
                onFailure = { err ->
                    showMessage(err.message ?: "Cloud sign-in failed")
                }
            )
        }
    }

    fun disconnectCloudAccount(accountId: String) {
        val account = container.cloudManager.getAccount(accountId)
        container.cloudManager.disconnectAccount(accountId)
        listOf(PaneId.LEFT, PaneId.RIGHT).forEach { pid ->
            if (paneMutable(pid).value.activeTab.cloudAccountId == accountId) {
                navigatePane(pid, primaryRoot)
            }
        }
        showMessage("Disconnected ${account?.provider?.displayName ?: "cloud account"}")
    }

    fun openCloudAccountInPane(account: CloudAccount) {
        _currentSection.value = AppSection.FILES
        openCloudFolderInPane(
            paneId = _activePaneId.value,
            account = account,
            folderId = account.provider.rootFolderId,
            displayPath = "/",
            breadcrumbs = listOf(
                CloudBreadcrumbEntry(
                    folderId = account.provider.rootFolderId,
                    label = account.provider.displayName,
                    displayPath = "/"
                )
            )
        )
    }

    private fun openCloudFolderInPane(
        paneId: PaneId,
        account: CloudAccount,
        folderId: String,
        displayPath: String,
        breadcrumbs: List<CloudBreadcrumbEntry>
    ) {
        val tab = paneMutable(paneId).value.activeTab
        val normDisplay = CloudOAuthHelper.normalizeDisplayPath(displayPath)
        val cloudUri = CloudOAuthHelper.buildCloudUri(account.id, folderId, normDisplay)
        val title = if (normDisplay == "/") {
            account.provider.displayName
        } else {
            "${account.provider.displayName}: ${normDisplay.substringAfterLast('/')}"
        }
        replaceActiveTab(
            paneId,
            tab.copy(
                path = cloudUri,
                title = title,
                backStack = if (tab.path != cloudUri) tab.backStack + tab.path else tab.backStack,
                forwardStack = emptyList(),
                archiveContainerPath = null,
                archiveInternalPrefix = "",
                remoteServer = null,
                cloudAccountId = account.id,
                cloudFolderId = folderId,
                cloudDisplayPath = normDisplay,
                cloudBreadcrumbs = breadcrumbs
            )
        )
        loadPane(paneId)
    }

    fun navigatePane(paneId: PaneId, newPath: String) {
        if (CloudOAuthHelper.isCloudUri(newPath)) {
            val ref = CloudOAuthHelper.parseCloudUri(newPath) ?: return
            val account = container.cloudManager.getAccount(ref.accountId)
            if (account == null) {
                showMessage("Cloud account is no longer connected")
                return
            }
            val currentTab = paneMutable(paneId).value.activeTab
            val existingIdx = currentTab.cloudBreadcrumbs.indexOfFirst {
                it.folderId == ref.nodeId && currentTab.cloudAccountId == account.id
            }
            val crumbs = if (existingIdx >= 0) {
                currentTab.cloudBreadcrumbs.take(existingIdx + 1)
            } else {
                buildCloudBreadcrumbsFallback(account, ref.nodeId, ref.displayPath)
            }
            openCloudFolderInPane(paneId, account, ref.nodeId, ref.displayPath, crumbs)
            return
        }
        val tab = paneMutable(paneId).value.activeTab
        replaceActiveTab(
            paneId,
            tab.copy(
                path = newPath,
                title = folderTitle(newPath),
                backStack = if (tab.path != newPath) tab.backStack + tab.path else tab.backStack,
                forwardStack = emptyList(),
                archiveContainerPath = null,
                archiveInternalPrefix = "",
                remoteServer = null,
                cloudAccountId = null,
                cloudFolderId = null,
                cloudDisplayPath = "/",
                cloudBreadcrumbs = emptyList()
            )
        )
        persistLastPath(paneId, newPath)
        loadPane(paneId)
    }

    fun openRemoteServerInPane(server: SavedServer, remotePath: String = server.basePath.ifBlank { "/" }) {
        val paneId = _activePaneId.value; _currentSection.value = AppSection.FILES
        val tab = paneMutable(paneId).value.activeTab
        replaceActiveTab(
            paneId,
            tab.copy(
                path = remotePath,
                title = "${server.displayName}: ${remotePath.substringAfterLast('/').ifEmpty { "/" }}",
                backStack = tab.backStack + tab.path,
                forwardStack = emptyList(),
                archiveContainerPath = null,
                archiveInternalPrefix = "",
                remoteServer = server,
                cloudAccountId = null,
                cloudFolderId = null,
                cloudDisplayPath = "/",
                cloudBreadcrumbs = emptyList()
            )
        )
        loadPane(paneId)
    }

    fun openArchiveInPane(paneId: PaneId, archivePath: String, internalPrefix: String = "", password: String? = null) {
        val tab = paneMutable(paneId).value.activeTab
        val title = if (internalPrefix.isBlank()) File(archivePath).name else internalPrefix.substringAfterLast('/')
        replaceActiveTab(
            paneId,
            tab.copy(
                path = if (internalPrefix.isBlank()) archivePath else "$archivePath!/$internalPrefix",
                title = title,
                backStack = tab.backStack + tab.path,
                forwardStack = emptyList(),
                archiveContainerPath = archivePath,
                archiveInternalPrefix = internalPrefix,
                archivePassword = password ?: tab.archivePassword,
                remoteServer = null,
                cloudAccountId = null,
                cloudFolderId = null,
                cloudDisplayPath = "/",
                cloudBreadcrumbs = emptyList()
            )
        )
        loadPane(paneId)
    }

    fun goBack(paneId: PaneId): Boolean {
        val tab = paneMutable(paneId).value.activeTab
        if (tab.backStack.isEmpty()) return false
        val prev = tab.backStack.last()
        val prevCloud = CloudOAuthHelper.parseCloudUri(prev)
        val prevAccount = prevCloud?.let { container.cloudManager.getAccount(it.accountId) }
        val prevCrumbs = if (prevCloud != null && prevAccount != null) {
            val idx = tab.cloudBreadcrumbs.indexOfFirst { it.folderId == prevCloud.nodeId && tab.cloudAccountId == prevAccount.id }
            if (idx >= 0) tab.cloudBreadcrumbs.take(idx + 1) else buildCloudBreadcrumbsFallback(prevAccount, prevCloud.nodeId, prevCloud.displayPath)
        } else emptyList()

        replaceActiveTab(
            paneId,
            tab.copy(
                path = prev,
                title = folderTitle(prev),
                backStack = tab.backStack.dropLast(1),
                forwardStack = listOf(tab.path) + tab.forwardStack,
                archiveContainerPath = if (prev.contains("!/")) prev.substringBefore("!/") else null,
                archiveInternalPrefix = if (prev.contains("!/")) prev.substringAfter("!/") else "",
                remoteServer = if (tab.remoteServer != null && prev.startsWith("/")) tab.remoteServer else null,
                cloudAccountId = prevAccount?.id,
                cloudFolderId = if (prevAccount != null) prevCloud.nodeId else null,
                cloudDisplayPath = if (prevAccount != null) prevCloud.displayPath else "/",
                cloudBreadcrumbs = prevCrumbs
            )
        )
        loadPane(paneId); return true
    }

    fun goForward(paneId: PaneId) {
        val tab = paneMutable(paneId).value.activeTab
        if (tab.forwardStack.isEmpty()) return
        val next = tab.forwardStack.first()
        val nextCloud = CloudOAuthHelper.parseCloudUri(next)
        val nextAccount = nextCloud?.let { container.cloudManager.getAccount(it.accountId) }
        val nextCrumbs = if (nextCloud != null && nextAccount != null) {
            buildCloudBreadcrumbsFallback(nextAccount, nextCloud.nodeId, nextCloud.displayPath)
        } else emptyList()

        replaceActiveTab(
            paneId,
            tab.copy(
                path = next,
                title = folderTitle(next),
                backStack = tab.backStack + tab.path,
                forwardStack = tab.forwardStack.drop(1),
                archiveContainerPath = if (next.contains("!/")) next.substringBefore("!/") else null,
                archiveInternalPrefix = if (next.contains("!/")) next.substringAfter("!/") else "",
                remoteServer = if (tab.remoteServer != null && next.startsWith("/")) tab.remoteServer else null,
                cloudAccountId = nextAccount?.id,
                cloudFolderId = if (nextAccount != null) nextCloud.nodeId else null,
                cloudDisplayPath = if (nextAccount != null) nextCloud.displayPath else "/",
                cloudBreadcrumbs = nextCrumbs
            )
        )
        loadPane(paneId)
    }

    private fun buildCloudBreadcrumbsFallback(
        account: CloudAccount,
        folderId: String,
        displayPath: String
    ): List<CloudBreadcrumbEntry> {
        val norm = CloudOAuthHelper.normalizeDisplayPath(displayPath)
        val root = CloudBreadcrumbEntry(account.provider.rootFolderId, account.provider.displayName, "/")
        if (norm == "/" || folderId == account.provider.rootFolderId) return listOf(root)
        return listOf(
            root,
            CloudBreadcrumbEntry(folderId, norm.substringAfterLast('/'), norm)
        )
    }

    fun addTab(paneId: PaneId) {
        val flow = paneMutable(paneId)
        val cur = flow.value.activeTab
        val path = cur.path.takeUnless { it.contains("!/") || CloudOAuthHelper.isCloudUri(it) || cur.remoteServer != null } ?: primaryRoot
        flow.update { s -> val next = s.tabs + BrowserTab(path = path, title = folderTitle(path)); s.copy(tabs = next, activeTabIndex = next.lastIndex, selectedPaths = emptySet()) }
        loadPane(paneId)
    }

    fun selectTab(paneId: PaneId, index: Int) {
        paneMutable(paneId).update { s -> s.copy(activeTabIndex = index.coerceIn(0, s.tabs.lastIndex), selectedPaths = emptySet(), activeSearch = null) }
        loadPane(paneId)
    }

    fun closeTab(paneId: PaneId, index: Int) {
        val flow = paneMutable(paneId); if (flow.value.tabs.size <= 1) return
        flow.update { s -> val next = s.tabs.filterIndexed { i, _ -> i != index }; s.copy(tabs = next, activeTabIndex = s.activeTabIndex.coerceAtMost(next.lastIndex), selectedPaths = emptySet()) }
        loadPane(paneId)
    }

    fun loadPane(paneId: PaneId) {
        val flow = paneMutable(paneId); val state = flow.value; val tab = state.activeTab
        flow.update { it.copy(isLoading = true, errorMessage = null, activeSearch = null) }
        viewModelScope.launch {
            val s = settings.value
            val result = when {
                tab.archiveContainerPath != null -> container.archiveManager.listVirtualDirectory(File(tab.archiveContainerPath), tab.archiveInternalPrefix, tab.archivePassword)
                tab.cloudAccountId != null -> container.cloudManager.listDirectory(
                    accountId = tab.cloudAccountId,
                    folderId = tab.cloudFolderId.orEmpty(),
                    displayPath = tab.cloudDisplayPath
                ).map { list -> container.fileSystemRepository.sortItems(list, state.sortField, state.sortOrder) }
                tab.remoteServer != null -> container.remoteFileClient.listDirectory(tab.remoteServer, tab.path)
                else -> container.fileSystemRepository.listDirectory(tab.path, s.showHiddenFiles, state.sortField, state.sortOrder, fileTags.value, s.rootExplorerEnabled, s.shizukuEnabled)
            }
            result.fold(
                onSuccess = { list -> flow.update { it.copy(items = list, isLoading = false, errorMessage = null, selectedPaths = it.selectedPaths.intersect(list.map(FileItem::path).toSet())) } },
                onFailure = { err ->
                    val msg = err.message ?: "Unable to read location"
                    if (tab.archiveContainerPath != null && msg.contains("password", true)) _pendingArchivePassword.value = PendingArchivePrompt(tab.archiveContainerPath, paneId, false)
                    flow.update { it.copy(isLoading = false, errorMessage = msg) }
                }
            )
        }
    }

    fun onItemClicked(paneId: PaneId, item: FileItem) {
        setActivePane(paneId)
        val state = paneMutable(paneId).value
        if (state.selectedPaths.isNotEmpty()) { toggleSelection(paneId, item.path); return }
        val tab = state.activeTab
        when {
            item.isArchiveEntry && item.isDirectory -> {
                val containerPath = item.archiveContainerPath
                if (containerPath.isNullOrBlank()) {
                    showMessage("Could not open archive folder: archive path is missing")
                    return
                }
                openArchiveInPane(paneId, containerPath, item.archiveInternalPath.orEmpty(), tab.archivePassword)
            }
            item.isArchiveEntry && item.category == FileCategory.APK -> {
                requestApkInstall(item)
            }
            item.isArchiveEntry -> {
                val containerPath = item.archiveContainerPath
                val internalPath = item.archiveInternalPath
                if (containerPath.isNullOrBlank() || internalPath.isNullOrBlank()) {
                    showMessage("Could not open archive entry: archive path is missing")
                    return
                }
                viewModelScope.launch {
                    container.archiveManager.extractSingleEntryToCache(
                        File(containerPath),
                        internalPath,
                        container.appContext.cacheDir,
                        tab.archivePassword
                    ).fold(
                        onSuccess = { extracted ->
                            val localItem = container.fileSystemRepository.toFileItem(extracted, null).copy(name = item.name)
                            openViewer(localItem)
                        },
                        onFailure = { err ->
                            val reason = err.message ?: "Unknown error"
                            showMessage("Archive preview failed: $reason")
                            if (reason.contains("password", ignoreCase = true) || reason.contains("encrypted", ignoreCase = true)) {
                                _pendingArchivePassword.value = PendingArchivePrompt(
                                    archivePath = containerPath,
                                    paneId = paneId,
                                    isExtraction = false,
                                    internalPrefix = tab.archiveInternalPrefix
                                )
                            }
                        }
                    )
                }
            }
            CloudOAuthHelper.isCloudUri(item.path) && item.isDirectory -> {
                val ref = CloudOAuthHelper.parseCloudUri(item.path) ?: return
                val account = container.cloudManager.getAccount(ref.accountId) ?: run {
                    showMessage("Cloud account disconnected")
                    return
                }
                val baseCrumbs = tab.cloudBreadcrumbs.ifEmpty {
                    listOf(CloudBreadcrumbEntry(account.provider.rootFolderId, account.provider.displayName, "/"))
                }
                val nextCrumbs = baseCrumbs + CloudBreadcrumbEntry(ref.nodeId, item.name, ref.displayPath)
                openCloudFolderInPane(paneId, account, ref.nodeId, ref.displayPath, nextCrumbs)
            }
            CloudOAuthHelper.isCloudUri(item.path) -> viewModelScope.launch {
                val ref = CloudOAuthHelper.parseCloudUri(item.path) ?: return@launch
                showMessage("Downloading ${item.name} from cloud...")
                val safeName = CloudOAuthHelper.sanitizeLocalFileName(item.name)
                val previewDir = File(container.appContext.cacheDir, "cloud_preview")
                val targetFile = File(previewDir, safeName)
                container.cloudManager.downloadFile(ref.accountId, ref.nodeId, targetFile).fold(
                    onSuccess = { downloaded ->
                        val localItem = container.fileSystemRepository.toFileItem(downloaded, null).copy(name = item.name)
                        if (localItem.category == FileCategory.APK) {
                            requestApkInstall(localItem)
                        } else {
                            openViewer(localItem, siblingList = listOf(localItem))
                        }
                    },
                    onFailure = { showMessage("Cloud download failed: ${it.message}") }
                )
            }
            item.isRemote && item.isDirectory -> openRemoteServerInPane(tab.remoteServer ?: return, item.path)
            item.isRemote -> viewModelScope.launch {
                val srv = tab.remoteServer ?: return@launch
                showMessage("Downloading ${item.name}...")
                container.remoteFileClient.downloadFile(srv, item.path, File(container.appContext.cacheDir, "remote_preview/${item.name}"))
                    .fold(onSuccess = { openViewer(container.fileSystemRepository.toFileItem(it, null)) }, onFailure = { showMessage("Download failed: ${it.message}") })
            }
            item.isDirectory -> navigatePane(paneId, item.path)
            item.category == FileCategory.APK -> requestApkInstall(item)
            item.isArchiveFile -> {
                if (container.shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
                    viewModelScope.launch {
                        container.fileSystemRepository.resolveReadableLocalFile(item, settings.value.shizukuEnabled).fold(
                            onSuccess = { staged -> openArchiveInPane(paneId, staged.absolutePath) },
                            onFailure = { showMessage(it.message ?: "Unable to read archive via Shizuku") }
                        )
                    }
                } else {
                    openArchiveInPane(paneId, item.path)
                }
            }
            else -> {
                viewModelScope.launch { container.settingsRepository.recordRecentPath(item.path) }
                if (container.shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
                    viewModelScope.launch {
                        container.fileSystemRepository.resolveReadableLocalFile(item, settings.value.shizukuEnabled).fold(
                            onSuccess = { staged -> openViewer(container.fileSystemRepository.toFileItem(staged, item.tagColor).copy(name = item.name)) },
                            onFailure = { showMessage(it.message ?: "Unable to open file via Shizuku") }
                        )
                    }
                } else {
                    openViewer(item, siblingList = state.items.filter { it.category == FileCategory.IMAGE })
                }
            }
        }
    }

    private fun findArchivePasswordFor(containerPath: String): String? {
        val activeTab = paneMutable(_activePaneId.value).value.activeTab
        if (activeTab.archiveContainerPath == containerPath && !activeTab.archivePassword.isNullOrEmpty()) {
            return activeTab.archivePassword
        }
        val otherPane = if (_activePaneId.value == PaneId.LEFT) PaneId.RIGHT else PaneId.LEFT
        val otherTab = paneMutable(otherPane).value.activeTab
        if (otherTab.archiveContainerPath == containerPath && !otherTab.archivePassword.isNullOrEmpty()) {
            return otherTab.archivePassword
        }
        return activeTab.archivePassword
    }

    fun requestApkInstall(item: FileItem, transferId: String? = null, appName: String = item.name) {
        if (item.isArchiveEntry) {
            val containerPath = item.archiveContainerPath
            val internalPath = item.archiveInternalPath
            if (containerPath.isNullOrBlank() || internalPath.isNullOrBlank()) {
                val reason = "archive path is missing"
                if (!transferId.isNullOrBlank()) {
                    container.wifiShareEngine.reportApkInstallStatus(transferId, ApkInstallStatus.FAILED, "Could not extract APK: $reason")
                }
                showMessage("Could not extract APK: $reason")
                return
            }
            val activePane = _activePaneId.value
            val activeTab = paneMutable(activePane).value.activeTab
            val archivePassword = findArchivePasswordFor(containerPath)
            showMessage("Extracting ${item.name}...")
            viewModelScope.launch {
                container.archiveManager.extractSingleEntryToCache(
                    archiveFile = File(containerPath),
                    internalPath = internalPath,
                    cacheDir = container.appContext.cacheDir,
                    password = archivePassword
                ).fold(
                    onSuccess = { extracted ->
                        val resolved = container.fileSystemRepository.toFileItem(extracted, item.tagColor).copy(name = item.name)
                        _pendingApkInstall.value = PendingApkInstallRequest(resolved, transferId, appName)
                    },
                    onFailure = { err ->
                        val reason = err.message ?: "Unknown error"
                        if (!transferId.isNullOrBlank()) {
                            container.wifiShareEngine.reportApkInstallStatus(
                                transferId,
                                ApkInstallStatus.FAILED,
                                "Could not extract APK: $reason"
                            )
                        }
                        showMessage("Could not extract APK: $reason")
                        if (reason.contains("password", ignoreCase = true) || reason.contains("encrypted", ignoreCase = true)) {
                            _pendingArchivePassword.value = PendingArchivePrompt(
                                archivePath = containerPath,
                                paneId = activePane,
                                isExtraction = false,
                                internalPrefix = activeTab.archiveInternalPrefix,
                                pendingApkItem = item
                            )
                        }
                    }
                )
            }
            return
        }
        if (container.shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
            viewModelScope.launch {
                container.fileSystemRepository.resolveReadableLocalFile(item, settings.value.shizukuEnabled).fold(
                    onSuccess = { staged ->
                        val resolved = container.fileSystemRepository.toFileItem(staged, item.tagColor).copy(name = item.name)
                        _pendingApkInstall.value = PendingApkInstallRequest(resolved, transferId, appName)
                    },
                    onFailure = {
                        if (!transferId.isNullOrBlank()) {
                            container.wifiShareEngine.reportApkInstallStatus(
                                transferId,
                                ApkInstallStatus.FAILED,
                                it.message ?: "Unable to read APK"
                            )
                        }
                        showMessage(it.message ?: "Unable to read APK via Shizuku")
                    }
                )
            }
        } else {
            _pendingApkInstall.value = PendingApkInstallRequest(item, transferId, appName)
        }
    }

    fun consumePendingApkInstall() {
        _pendingApkInstall.value = null
    }

    fun consumeOpenWithRequest() {
        _openWithRequest.value = null
    }

    private fun inspectNextReceivedApk() {
        val next = _receivedApkQueue.value.firstOrNull()
        if (next == null) {
            _activeReceivedApkReview.value = null
            return
        }
        val paired = next.senderDeviceId?.let { id -> pairedDevices.value.firstOrNull { it.id == id } }
        val isPaired = paired != null
        val isTrusted = paired?.trustForApkInstalls == true

        _activeReceivedApkReview.value = ReceivedApkReviewState(
            event = next,
            isInspecting = true,
            report = null,
            isPairedSender = isPaired,
            isSenderTrusted = isTrusted
        )

        viewModelScope.launch {
            val report = container.apkSafetyInspector.inspect(next.file)
            // Ensure this event is still the active head item
            if (_activeReceivedApkReview.value?.event?.transferId != next.transferId) return@launch

            if (report.isBlocked) {
                container.wifiShareEngine.reportApkInstallStatus(
                    next.transferId,
                    ApkInstallStatus.FAILED,
                    report.validationError ?: "Invalid package archive"
                )
                _activeReceivedApkReview.value = ReceivedApkReviewState(
                    event = next,
                    isInspecting = false,
                    report = report,
                    isPairedSender = isPaired,
                    isSenderTrusted = isTrusted
                )
                return@launch
            }

            val validationStub = BundleValidationResult.Valid(
                isSplitBundle = report.isSplitBundle,
                apkEntries = emptyList(),
                totalUncompressedBytes = report.fileSizeBytes,
                baseApkEntryName = null
            )
            val requiresReview = ApkSafetyValidator.shouldRequireReviewScreen(
                isTrustedPairedSender = isTrusted,
                validation = validationStub,
                assessment = report.signatureAssessment,
                isMinSdkUnsupported = report.isMinSdkUnsupported
            )

            if (!requiresReview) {
                showMessage("Trusted device ${next.senderName}: installing ${report.appName}")
                acceptReceivedApkInstall(next, resolvedAppName = report.appName)
            } else {
                _activeReceivedApkReview.value = ReceivedApkReviewState(
                    event = next,
                    isInspecting = false,
                    report = report,
                    isPairedSender = isPaired,
                    isSenderTrusted = isTrusted
                )
            }
        }
    }

    fun setPairedSenderTrusted(deviceId: String, trusted: Boolean) {
        container.wifiShareEngine.setPairedDeviceTrustForApkInstalls(deviceId, trusted)
        _activeReceivedApkReview.update { cur ->
            if (cur != null && cur.event.senderDeviceId == deviceId) {
                cur.copy(isSenderTrusted = trusted)
            } else cur
        }
        showMessage(
            if (trusted) "Trusted phone enabled (signature changes will still ask)"
            else "Trusted phone disabled — all installs will show review"
        )
    }

    fun acceptReceivedApkInstall(event: ReceivedApkEvent, resolvedAppName: String? = null) {
        val currentReport = _activeReceivedApkReview.value?.takeIf { it.event.transferId == event.transferId }?.report
        if (currentReport?.isBlocked == true) {
            declineReceivedApkInstall(event, alreadyReportedFailure = true)
            return
        }
        _receivedApkQueue.update { it.filterNot { q -> q.transferId == event.transferId } }
        _activeReceivedApkReview.value = null
        if (!event.file.exists()) {
            container.wifiShareEngine.reportApkInstallStatus(
                event.transferId,
                ApkInstallStatus.FAILED,
                "Received APK file missing on device"
            )
            showMessage("Received APK missing: ${event.fileName}")
            inspectNextReceivedApk()
            return
        }
        val finalAppName = resolvedAppName?.takeIf { it.isNotBlank() }
            ?: currentReport?.appName?.takeIf { it.isNotBlank() }
            ?: event.fileName
        container.wifiShareEngine.reportApkInstallStatus(
            event.transferId,
            ApkInstallStatus.INSTALLING,
            "Installing $finalAppName..."
        )
        val item = container.fileSystemRepository.toFileItem(event.file, null).copy(
            name = event.fileName,
            mimeType = "application/vnd.android.package-archive"
        )
        awaitingReceivedInstallTransferId = event.transferId
        requestApkInstall(item, transferId = event.transferId, appName = finalAppName)
    }

    fun onHostActivityResumed() {
        if (awaitingReceivedInstallTransferId != null && _pendingApkInstall.value == null) {
            awaitingReceivedInstallTransferId = null
            if (_activeReceivedApkReview.value == null && _receivedApkQueue.value.isNotEmpty()) {
                inspectNextReceivedApk()
            }
        }
    }

    fun onReceivedApkInstallLaunchFailed(transferId: String?) {
        if (transferId != null && awaitingReceivedInstallTransferId == transferId) {
            awaitingReceivedInstallTransferId = null
            if (_activeReceivedApkReview.value == null && _receivedApkQueue.value.isNotEmpty()) {
                inspectNextReceivedApk()
            }
        }
    }

    fun declineReceivedApkInstall(event: ReceivedApkEvent, alreadyReportedFailure: Boolean = false) {
        val wasBlocked = _activeReceivedApkReview.value?.takeIf { it.event.transferId == event.transferId }?.report?.isBlocked == true
        _receivedApkQueue.update { it.filterNot { q -> q.transferId == event.transferId } }
        _activeReceivedApkReview.value = null
        if (!alreadyReportedFailure && !wasBlocked) {
            container.wifiShareEngine.reportApkInstallStatus(
                event.transferId,
                ApkInstallStatus.USER_CANCELLED,
                "User cancelled on device"
            )
            showMessage("Skipped ${event.fileName}")
        } else {
            showMessage("Blocked invalid package: ${event.fileName}")
        }
        inspectNextReceivedApk()
    }

    fun sendAppsToTv(
        installedApps: List<InstalledAppInfo>,
        localApks: List<LocalApkFileInfo>,
        targetPairedTv: PairedDevice? = null
    ) {
        if (installedApps.isEmpty() && localApks.isEmpty()) return
        viewModelScope.launch {
            showMessage("Preparing ${installedApps.size + localApks.size} app(s) for TV transfer...")
            val queueItems = mutableListOf<ShareQueueItem>()
            installedApps.forEach { app ->
                container.apkManagerEngine.exportForTransfer(app).fold(
                    onSuccess = { file ->
                        queueItems += ShareQueueItem(
                            name = file.name,
                            path = file.absolutePath,
                            isDirectory = false,
                            sizeBytes = file.length(),
                            isAppPackage = true,
                            packageName = app.packageName
                        )
                    },
                    onFailure = { err ->
                        showMessage("Could not bundle ${app.appName}: ${err.message}")
                    }
                )
            }
            localApks.forEach { apk ->
                if (apk.file.exists()) {
                    queueItems += ShareQueueItem(
                        name = apk.file.name,
                        path = apk.file.absolutePath,
                        isDirectory = false,
                        sizeBytes = apk.sizeBytes,
                        isAppPackage = true,
                        packageName = apk.packageName
                    )
                }
            }
            if (queueItems.isEmpty()) {
                showMessage("No apps could be prepared for transfer")
                return@launch
            }
            container.wifiShareEngine.enqueueAppTransferFiles(queueItems, replaceExisting = true)
            _wifiSharePreferReceive.value = false
            _currentSection.value = AppSection.WIFI_SHARE

            val tvTarget = targetPairedTv ?: container.wifiShareEngine.firstOnlinePairedTv()
            if (tvTarget != null) {
                showMessage("Sending ${queueItems.size} app(s) to ${tvTarget.displayName}...")
                container.wifiShareEngine.sendQueueToPairedDevice(tvTarget).fold(
                    onSuccess = { count -> showMessage("Sent $count app(s) to ${tvTarget.displayName}") },
                    onFailure = { err -> showMessage("Send to TV failed: ${err.message}") }
                )
            } else {
                container.wifiShareEngine.startSending()
                showMessage("Prepared ${queueItems.size} app(s) — select a TV receiver or pair your TV")
            }
        }
    }

    fun presentIncomingFiles(request: IncomingFileRequest) {
        if (request.files.isEmpty()) return
        _currentSection.value = AppSection.FILES
        _incomingFileRequest.value = request
    }

    fun dismissIncomingFiles() {
        _incomingFileRequest.value = null
    }

    fun openIncomingFile(incoming: IncomingExternalFile) {
        _incomingFileRequest.value = null
        val staged = File(incoming.stagedPath)
        if (!staged.exists()) {
            showMessage("Incoming file is no longer available")
            return
        }
        val effectiveMime = incoming.mimeType.ifBlank { container.fileSystemRepository.guessMimeType(incoming.displayName) }
        val item = container.fileSystemRepository.toFileItem(staged, null).copy(
            name = incoming.displayName,
            mimeType = effectiveMime
        )
        val ext = incoming.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when {
            ext in setOf("apk", "apks", "xapk", "apkm") -> requestApkInstall(item)
            item.isArchiveFile -> {
                _currentSection.value = AppSection.FILES
                openArchiveInPane(_activePaneId.value, staged.absolutePath)
            }
            else -> openViewer(item, siblingList = listOf(item))
        }
    }

    fun wifiShareIncomingFiles(files: List<IncomingExternalFile>) {
        _incomingFileRequest.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val items = files.mapNotNull { inc ->
                val f = File(inc.stagedPath)
                if (!f.exists()) return@mapNotNull null
                container.fileSystemRepository.toFileItem(f, null).copy(
                    name = inc.displayName,
                    mimeType = inc.mimeType.ifBlank { container.fileSystemRepository.guessMimeType(inc.displayName) }
                )
            }
            withContext(Dispatchers.Main) {
                if (items.isEmpty()) {
                    showMessage("No incoming files available to share")
                    return@withContext
                }
                startWifiShareWithItems(items)
            }
        }
    }

    fun saveIncomingFiles(
        request: IncomingFileRequest,
        destDirPath: String,
        customSingleName: String? = null
    ) {
        val cleanDest = destDirPath.trim()
        if (cleanDest.isBlank() || cleanDest.startsWith("content://") || cleanDest.contains("!/")) {
            showMessage("Choose a local storage folder to save")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val destDir = File(cleanDest)
                    if (!destDir.exists() && !destDir.mkdirs()) {
                        error("Cannot create destination folder: $cleanDest")
                    }
                    if (!destDir.isDirectory) {
                        error("Destination is not a folder")
                    }
                    val destCanonical = destDir.canonicalFile
                    var savedCount = 0
                    var lastSavedName = ""
                    for (incoming in request.files) {
                        val staged = File(incoming.stagedPath)
                        if (!staged.exists()) continue
                        val rawName = if (request.files.size == 1 && !customSingleName.isNullOrBlank()) {
                            customSingleName
                        } else {
                            incoming.displayName
                        }
                        val safeName = sanitizeIncomingFileName(rawName)
                        var target = File(destCanonical, safeName)
                        val destPrefix = if (destCanonical.canonicalPath.endsWith(File.separator)) {
                            destCanonical.canonicalPath
                        } else {
                            destCanonical.canonicalPath + File.separator
                        }
                        if (!target.canonicalPath.startsWith(destPrefix)) {
                            error("Invalid file name")
                        }
                        if (target.exists()) {
                            target = container.fileSystemRepository.resolveUniqueFile(destCanonical, safeName)
                        }
                        staged.inputStream().use { input ->
                            target.outputStream().use { output ->
                                input.copyTo(output, 64 * 1024)
                            }
                        }
                        savedCount++
                        lastSavedName = target.name
                    }
                    require(savedCount > 0) { "No incoming files could be saved" }
                    Triple(savedCount, lastSavedName, destDir.absolutePath)
                }
            }
            result.fold(
                onSuccess = { (count, lastName, savedDir) ->
                    _incomingFileRequest.value = null
                    navigateActivePane(savedDir)
                    refreshAllPanes()
                    val folderLabel = File(savedDir).name.ifBlank { savedDir }
                    showMessage(if (count == 1) "Saved \"$lastName\" to $folderLabel" else "Saved $count files to $folderLabel")
                },
                onFailure = { err ->
                    showMessage("Save failed: ${err.message ?: "Check storage permission"}")
                }
            )
        }
    }

    private fun sanitizeIncomingFileName(raw: String): String {
        val cleaned = raw
            .replace('/', '_')
            .replace('\\', '_')
            .replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "downloaded_file" else cleaned.take(200)
    }

    fun openFileFromPath(path: String) {
        val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext in setOf("apk", "apks", "xapk", "apkm")) {
            val stub = FileItem(
                path = path,
                name = path.substringAfterLast('/'),
                isDirectory = false,
                size = File(path).takeIf { it.exists() }?.length() ?: 0L,
                lastModified = File(path).takeIf { it.exists() }?.lastModified() ?: 0L,
                mimeType = "application/vnd.android.package-archive"
            )
            requestApkInstall(stub)
            return
        }
        if (container.shizukuFileHelper.isRestrictedAndroidPath(path)) {
            val stub = FileItem(
                path = path,
                name = path.substringAfterLast('/'),
                isDirectory = false,
                size = 0L,
                lastModified = 0L,
                mimeType = container.fileSystemRepository.guessMimeType(path)
            )
            viewModelScope.launch {
                container.fileSystemRepository.resolveReadableLocalFile(stub, settings.value.shizukuEnabled).fold(
                    onSuccess = { staged -> openViewer(container.fileSystemRepository.toFileItem(staged, fileTags.value[path]).copy(name = stub.name)) },
                    onFailure = { showMessage(it.message ?: "Unable to open file via Shizuku") }
                )
            }
            return
        }
        File(path).takeIf { it.exists() }?.let { openViewer(container.fileSystemRepository.toFileItem(it, fileTags.value[path])) }
    }
    fun openViewer(item: FileItem, type: ViewerType = ViewerType.AUTO, siblingList: List<FileItem> = emptyList()) {
        if (item.isArchiveEntry) {
            val containerPath = item.archiveContainerPath
            val internalPath = item.archiveInternalPath
            if (containerPath.isNullOrBlank() || internalPath.isNullOrBlank()) {
                showMessage("Could not open archive entry: archive path is missing")
                return
            }
            val password = findArchivePasswordFor(containerPath)
            viewModelScope.launch {
                container.archiveManager.extractSingleEntryToCache(
                    File(containerPath),
                    internalPath,
                    container.appContext.cacheDir,
                    password
                ).fold(
                    onSuccess = { extracted ->
                        val localItem = container.fileSystemRepository.toFileItem(extracted, item.tagColor).copy(name = item.name)
                        openViewer(localItem, type, listOf(localItem))
                    },
                    onFailure = { showMessage("Archive preview failed: ${it.message}") }
                )
            }
            return
        }
        if (container.shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
            viewModelScope.launch {
                container.fileSystemRepository.resolveReadableLocalFile(item, settings.value.shizukuEnabled).fold(
                    onSuccess = { staged ->
                        val localItem = container.fileSystemRepository.toFileItem(staged, item.tagColor).copy(name = item.name)
                        if (type == ViewerType.AUTO && !BuiltInViewerPolicy.hasBuiltInViewer(localItem)) {
                            _openWithRequest.value = localItem
                        } else {
                            _viewerRequest.value = ViewerRequest(localItem, type, listOf(localItem))
                        }
                    },
                    onFailure = { showMessage(it.message ?: "Unable to open file via Shizuku") }
                )
            }
            return
        }
        if (type == ViewerType.AUTO && !BuiltInViewerPolicy.hasBuiltInViewer(item)) {
            _openWithRequest.value = item
            return
        }
        val siblings = siblingList.ifEmpty {
            File(item.path).parentFile?.listFiles()?.filter { it.isFile && FileItem.classifyCategory(false, it.extension.lowercase(Locale.ROOT)) == FileCategory.IMAGE }
                ?.map { container.fileSystemRepository.toFileItem(it, null) } ?: listOf(item)
        }
        _viewerRequest.value = ViewerRequest(item, type, siblings)
    }
    fun closeViewer() { _viewerRequest.value = null }
    fun showQuickLook(item: FileItem) {
        if (!item.isDirectory && container.shizukuFileHelper.isRestrictedAndroidPath(item.path)) {
            viewModelScope.launch {
                container.fileSystemRepository.resolveReadableLocalFile(item, settings.value.shizukuEnabled).fold(
                    onSuccess = { staged -> _quickLookItem.value = container.fileSystemRepository.toFileItem(staged, item.tagColor).copy(name = item.name) },
                    onFailure = { _quickLookItem.value = item }
                )
            }
        } else {
            _quickLookItem.value = item
        }
    }
    fun dismissQuickLook() { _quickLookItem.value = null }
    fun showProperties(item: FileItem) {
        viewModelScope.launch {
            _properties.value = container.fileSystemRepository.getFileProperties(item, true, settings.value.shizukuEnabled)
        }
    }
    fun dismissProperties() { _properties.value = null }
    fun toggleSelection(paneId: PaneId, path: String) {
        setActivePane(paneId)
        paneMutable(paneId).update { s -> s.toggleSelection(path) }
    }
    fun selectAll(paneId: PaneId) {
        setActivePane(paneId)
        paneMutable(paneId).update { s -> s.selectAll() }
    }
    fun invertSelection(paneId: PaneId) {
        setActivePane(paneId)
        paneMutable(paneId).update { s -> s.invertSelection() }
    }
    fun clearSelection(paneId: PaneId) { paneMutable(paneId).update { it.clearSelection() } }
    fun setViewMode(paneId: PaneId, mode: ViewMode) { paneMutable(paneId).update { it.copy(viewMode = mode) } }
    fun setSort(paneId: PaneId, field: SortField, order: SortOrder) { paneMutable(paneId).update { s -> s.copy(sortField = field, sortOrder = order, items = container.fileSystemRepository.sortItems(s.items, field, order)) } }
    fun runSearch(paneId: PaneId, query: SearchQuery) {
        val flow = paneMutable(paneId); val root = flow.value.activeTab.path
        flow.update { it.copy(isLoading = true, activeSearch = query) }
        viewModelScope.launch { flow.update { it.copy(items = container.fileSystemRepository.searchFiles(root, query, settings.value.showHiddenFiles, fileTags.value), isLoading = false) } }
    }
    fun clearSearch(paneId: PaneId) { paneMutable(paneId).update { it.copy(activeSearch = null, filterText = "") }; loadPane(paneId) }
    fun copyToClipboard(items: List<FileItem>, isCut: Boolean) { if (items.isNotEmpty()) { _clipboard.value = ClipboardState(items, isCut); showMessage("${if (isCut) "Cut" else "Copied"} ${items.size} item(s)") } }
    fun pasteIntoPane(paneId: PaneId) {
        val clip = _clipboard.value ?: return
        val destTab = paneMutable(paneId).value.activeTab
        val dest = destTab.path
        if (dest.startsWith("content://") || dest.contains("!/") || destTab.remoteServer != null) {
            showMessage("Direct paste requires a local or cloud folder")
            return
        }
        val validItems = clip.items.filterNot { item ->
            PaneSelectionLogic.isSameFolderDrop(listOf(item.path), dest)
        }
        if (validItems.isEmpty()) {
            showMessage("Items are already in this folder")
            return
        }
        FileOperationService.startItemTransfer(container.appContext, validItems, dest, clip.isCut)
        if (clip.isCut) _clipboard.value = null
        clearSelection(PaneId.LEFT); clearSelection(PaneId.RIGHT)
    }
    fun copyOrMoveSelectedToOtherPane(sourcePane: PaneId, isMove: Boolean) {
        val sel = paneMutable(sourcePane).value.selectedItems
        if (sel.isEmpty()) { showMessage("Select files first"); return }
        val targetTab = paneMutable(otherPane(sourcePane)).value.activeTab
        val targetPath = targetTab.path
        if (targetPath.startsWith("content://") || targetPath.contains("!/") || targetTab.remoteServer != null) {
            showMessage("Target pane must be a local or cloud folder")
            return
        }
        val validItems = sel.filterNot { item ->
            PaneSelectionLogic.isSameFolderDrop(listOf(item.path), targetPath)
        }
        if (validItems.isEmpty()) {
            showMessage("Target pane is open to the same folder")
            return
        }
        FileOperationService.startItemTransfer(container.appContext, validItems, targetPath, isMove)
        clearSelection(sourcePane)
    }
    fun requestDropPaths(sourcePaths: List<String>, targetPaneId: PaneId) {
        if (!_dualPaneEnabled.value) return
        val targetTab = paneMutable(targetPaneId).value.activeTab
        val targetDirPath = targetTab.path
        val distinctSources = sourcePaths.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (distinctSources.isEmpty()) return
        if (PaneSelectionLogic.isSameFolderDrop(distinctSources, targetDirPath)) {
            return
        }
        if (targetDirPath.startsWith("content://") || targetDirPath.contains("!/") || targetTab.remoteServer != null) {
            showMessage("Target pane must be a local or cloud folder")
            return
        }
        val filteredSources = distinctSources.filterNot { src ->
            PaneSelectionLogic.isSameFolderDrop(listOf(src), targetDirPath)
        }
        if (filteredSources.isEmpty()) return
        _pendingDropRequest.value = PendingDropRequest(
            sourcePaths = filteredSources,
            targetDirPath = targetDirPath,
            targetTitle = targetTab.title
        )
    }
    fun confirmPendingDrop(isMove: Boolean) {
        val req = _pendingDropRequest.value ?: return
        _pendingDropRequest.value = null
        transferPathsToPath(req.sourcePaths, req.targetDirPath, isMove)
        clearSelection(PaneId.LEFT)
        clearSelection(PaneId.RIGHT)
    }
    fun dismissPendingDrop() {
        _pendingDropRequest.value = null
    }
    fun transferPathsToPath(sourcePaths: List<String>, targetDirPath: String, isMove: Boolean) {
        if (sourcePaths.isEmpty() || targetDirPath.startsWith("content://") || targetDirPath.contains("!/")) {
            showMessage("Target pane must be a local or cloud folder")
            return
        }
        val filteredSources = sourcePaths.filterNot { src ->
            PaneSelectionLogic.isSameFolderDrop(listOf(src), targetDirPath)
        }
        if (filteredSources.isEmpty()) return
        FileOperationService.startTransfer(container.appContext, filteredSources, targetDirPath, isMove)
    }
    fun createFolder(paneId: PaneId, name: String) {
        val tab = paneMutable(paneId).value.activeTab
        viewModelScope.launch {
            when {
                tab.cloudAccountId != null -> {
                    container.cloudManager.createFolder(tab.cloudAccountId, tab.cloudFolderId.orEmpty(), name).fold(
                        { loadPane(paneId); showMessage("Created cloud folder ${it.name}") },
                        { showMessage("Cloud error: ${it.message}") }
                    )
                }
                tab.remoteServer != null -> {
                    container.remoteFileClient.createDirectory(tab.remoteServer, tab.path, name).fold(
                        { loadPane(paneId); showMessage("Created remote folder") },
                        { showMessage("Error: ${it.message}") }
                    )
                }
                else -> {
                    container.fileSystemRepository.createFolder(tab.path, name, settings.value.rootExplorerEnabled, settings.value.shizukuEnabled).fold(
                        { created ->
                            loadPane(paneId)
                            val isUndoableLocal = !tab.path.startsWith("content://") && !container.shizukuFileHelper.isRestrictedAndroidPath(created.path)
                            if (isUndoableLocal) {
                                container.undoManager.record(
                                    UndoableOperation.Create(created.path, isDirectory = true, expectedSize = 0L, expectedModifiedMs = created.lastModified)
                                )
                                showUndoSnackbar("Created folder ${created.name}")
                            } else {
                                showMessage("Created folder ${created.name}")
                            }
                        },
                        { showMessage("Error: ${it.message}") }
                    )
                }
            }
        }
    }

    fun createFile(paneId: PaneId, name: String) {
        val tab = paneMutable(paneId).value.activeTab
        if (tab.cloudAccountId != null) {
            showMessage("Upload a file or create a folder inside cloud storage")
            return
        }
        val parentPath = tab.path
        viewModelScope.launch {
            container.fileSystemRepository.createFile(parentPath, name, shizukuEnabled = settings.value.shizukuEnabled).fold(
                { created ->
                    loadPane(paneId)
                    val isUndoableLocal = !parentPath.startsWith("content://") && !container.shizukuFileHelper.isRestrictedAndroidPath(created.path)
                    if (isUndoableLocal) {
                        container.undoManager.record(
                            UndoableOperation.Create(created.path, isDirectory = false, expectedSize = created.size, expectedModifiedMs = created.lastModified)
                        )
                        showUndoSnackbar("Created ${created.name}")
                    } else {
                        showMessage("Created ${created.name}")
                    }
                },
                { showMessage("Error: ${it.message}") }
            )
        }
    }

    fun renameItem(paneId: PaneId, item: FileItem, newName: String) {
        viewModelScope.launch {
            if (CloudOAuthHelper.isCloudUri(item.path)) {
                val ref = CloudOAuthHelper.parseCloudUri(item.path)
                if (ref == null) {
                    showMessage("Invalid cloud item")
                    return@launch
                }
                container.cloudManager.renameItem(ref.accountId, ref.nodeId, newName).fold(
                    { renamed -> loadPane(paneId); showMessage("Renamed to ${renamed.name}") },
                    { showMessage("Cloud rename failed: ${it.message}") }
                )
                return@launch
            }
            container.fileSystemRepository.renameItem(item, newName, settings.value.rootExplorerEnabled, settings.value.shizukuEnabled).fold(
                { renamed ->
                    loadPane(paneId)
                    val isUndoableLocal = item.safUri == null && !container.shizukuFileHelper.isRestrictedAndroidPath(item.path)
                    if (isUndoableLocal) {
                        val parentDir = File(renamed.path).parentFile?.absolutePath ?: File(item.path).parentFile?.absolutePath.orEmpty()
                        container.undoManager.record(
                            UndoableOperation.Rename(
                                listOf(
                                    RenameEntry(
                                        parentDirPath = parentDir,
                                        oldName = item.name,
                                        newName = renamed.name,
                                        isDirectory = renamed.isDirectory,
                                        expectedSize = renamed.size,
                                        expectedModifiedMs = renamed.lastModified
                                    )
                                )
                            )
                        )
                        showUndoSnackbar("Renamed to ${renamed.name}")
                    } else {
                        showMessage("Renamed to ${renamed.name}")
                    }
                },
                { showMessage("Rename failed: ${it.message}") }
            )
        }
    }

    fun applyBatchRename(paneId: PaneId, previews: List<BatchRenamePreview>) {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) {
                val renamedEntries = mutableListOf<RenameEntry>()
                previews.forEach { p ->
                    if (p.original.name != p.newName && !container.shizukuFileHelper.isRestrictedAndroidPath(p.original.path)) {
                        val src = File(p.original.path)
                        val parent = src.parentFile ?: return@forEach
                        val dst = File(parent, p.newName)
                        if (src.exists() && !dst.exists() && src.renameTo(dst)) {
                            renamedEntries += RenameEntry(
                                parentDirPath = parent.absolutePath,
                                oldName = p.original.name,
                                newName = dst.name,
                                isDirectory = dst.isDirectory,
                                expectedSize = if (dst.isFile) dst.length() else 0L,
                                expectedModifiedMs = dst.lastModified()
                            )
                        }
                    }
                }
                renamedEntries
            }
            clearSelection(paneId)
            loadPane(paneId)
            if (entries.isNotEmpty()) {
                container.undoManager.record(UndoableOperation.Rename(entries))
                showUndoSnackbar("Batch renamed ${entries.size} item(s)")
            } else {
                showMessage("No items were renamed")
            }
        }
    }

    fun deleteItems(paneId: PaneId, items: List<FileItem>, forcePermanent: Boolean = false) {
        if (items.isEmpty()) return
        val tab = paneMutable(paneId).value.activeTab
        val opId = UUID.randomUUID().toString()
        val total = items.size.coerceAtLeast(1)
        viewModelScope.launch {
            _localOperationProgress.value = FileOperationProgress(
                id = opId,
                type = FileOperationType.DELETE,
                currentFileName = items.first().name,
                processedItems = 0,
                totalItems = total,
                processedBytes = 0L,
                totalBytes = 0L
            )
            try {
                when {
                    tab.cloudAccountId != null -> {
                        var ok = 0
                        var lastErr: String? = null
                        items.forEachIndexed { idx, item ->
                            _localOperationProgress.value = FileOperationProgress(
                                id = opId,
                                type = FileOperationType.DELETE,
                                currentFileName = item.name,
                                processedItems = idx,
                                totalItems = total,
                                processedBytes = 0L,
                                totalBytes = 0L
                            )
                            val ref = CloudOAuthHelper.parseCloudUri(item.path)
                            if (ref != null) {
                                container.cloudManager.deleteItem(ref.accountId, ref.nodeId).fold(
                                    onSuccess = { ok++ },
                                    onFailure = { lastErr = it.message }
                                )
                            }
                            _localOperationProgress.value = FileOperationProgress(
                                id = opId,
                                type = FileOperationType.DELETE,
                                currentFileName = item.name,
                                processedItems = idx + 1,
                                totalItems = total,
                                processedBytes = 0L,
                                totalBytes = 0L
                            )
                        }
                        clearSelection(paneId)
                        loadPane(paneId)
                        if (ok > 0) {
                            showMessage("Removed $ok cloud item(s)")
                        } else {
                            showMessage("Cloud delete failed: ${lastErr ?: "Unknown error"}")
                        }
                    }
                    tab.remoteServer != null -> {
                        var ok = 0
                        items.forEachIndexed { idx, item ->
                            _localOperationProgress.value = FileOperationProgress(
                                id = opId,
                                type = FileOperationType.DELETE,
                                currentFileName = item.name,
                                processedItems = idx,
                                totalItems = total,
                                processedBytes = 0L,
                                totalBytes = 0L
                            )
                            if (container.remoteFileClient.delete(tab.remoteServer, item.path, item.isDirectory).isSuccess) ok++
                            _localOperationProgress.value = FileOperationProgress(
                                id = opId,
                                type = FileOperationType.DELETE,
                                currentFileName = item.name,
                                processedItems = idx + 1,
                                totalItems = total,
                                processedBytes = 0L,
                                totalBytes = 0L
                            )
                        }
                        clearSelection(paneId); loadPane(paneId); showMessage("Deleted $ok remote item(s)")
                    }
                    else -> {
                        val useBin = settings.value.useRecycleBin && !forcePermanent
                        container.fileSystemRepository.deleteItemsDetailed(
                            items = items,
                            useRecycleBin = useBin,
                            rootEnabled = settings.value.rootExplorerEnabled,
                            shizukuEnabled = settings.value.shizukuEnabled,
                            onProgress = { currentName, done, totalCount ->
                                _localOperationProgress.value = FileOperationProgress(
                                    id = opId,
                                    type = FileOperationType.DELETE,
                                    currentFileName = currentName,
                                    processedItems = done,
                                    totalItems = totalCount,
                                    processedBytes = 0L,
                                    totalBytes = 0L
                                )
                            }
                        ).fold(
                            { outcome ->
                                clearSelection(paneId)
                                refreshAllPanes()
                                if (outcome.recycledItems.isNotEmpty()) {
                                    container.undoManager.record(UndoableOperation.RecycleDelete(outcome.recycledItems))
                                    showUndoSnackbar("Moved ${outcome.totalDeleted} item(s) to Recycle Bin")
                                } else {
                                    showMessage("Permanently deleted ${outcome.totalDeleted} item(s)")
                                }
                            },
                            { showMessage("Delete failed: ${it.message}") }
                        )
                    }
                }
            } finally {
                delay(550)
                if (_localOperationProgress.value?.id == opId) {
                    _localOperationProgress.value = null
                }
            }
        }
    }

    fun createArchiveFromSelection(paneId: PaneId, items: List<FileItem>, archiveName: String, format: ArchiveFormat, password: String?) {
        if (items.isEmpty()) return
        val parent = paneMutable(paneId).value.activeTab.path
        val opId = UUID.randomUUID().toString()
        viewModelScope.launch {
            val clean = if (archiveName.endsWith(".${format.extension}", true)) archiveName else "$archiveName.${format.extension}"
            _localOperationProgress.value = FileOperationProgress(
                id = opId,
                type = FileOperationType.COMPRESS,
                currentFileName = clean,
                processedItems = 0,
                totalItems = items.size.coerceAtLeast(1),
                processedBytes = 0L,
                totalBytes = 0L
            )
            try {
                container.archiveManager.createArchive(
                    sources = items.map { File(it.path) },
                    outputFile = File(parent, clean),
                    format = format,
                    password = password?.ifBlank { null },
                    onProgress = { ap ->
                        val entryLabel = ap.currentEntry.trimEnd('/').substringAfterLast('/').ifBlank { clean }
                        _localOperationProgress.value = FileOperationProgress(
                            id = opId,
                            type = FileOperationType.COMPRESS,
                            currentFileName = entryLabel,
                            processedItems = ap.completedCount,
                            totalItems = ap.totalCount.coerceAtLeast(1),
                            processedBytes = 0L,
                            totalBytes = 0L
                        )
                    }
                ).fold(
                    {
                        val current = _localOperationProgress.value
                        if (current != null && current.id == opId) {
                            _localOperationProgress.value = current.copy(processedItems = current.totalItems)
                        }
                        clearSelection(paneId)
                        refreshAllPanes()
                        showMessage("Created ${it.name}")
                    },
                    { showMessage(it.message ?: "Archive creation failed") }
                )
            } finally {
                delay(550)
                if (_localOperationProgress.value?.id == opId) {
                    _localOperationProgress.value = null
                }
            }
        }
    }

    fun extractArchive(paneId: PaneId, archivePath: String, extractToSubfolder: Boolean, password: String? = null, selectedInternalPaths: Set<String>? = null) {
        val af = File(archivePath); val parent = af.parentFile ?: File(primaryRoot)
        val dest = if (extractToSubfolder) File(parent, af.nameWithoutExtension) else parent
        val opId = UUID.randomUUID().toString()
        viewModelScope.launch {
            _localOperationProgress.value = FileOperationProgress(
                id = opId,
                type = FileOperationType.EXTRACT,
                currentFileName = af.name,
                processedItems = 0,
                totalItems = 1,
                processedBytes = 0L,
                totalBytes = 0L
            )
            try {
                val beforeSnapshot = withContext(Dispatchers.IO) {
                    dest.exists() to dest.list()?.toSet().orEmpty()
                }
                container.archiveManager.extractArchive(
                    archiveFile = af,
                    destinationDir = dest,
                    password = password?.ifBlank { null },
                    selectedInternalPaths = selectedInternalPaths,
                    onProgress = { ap ->
                        val entryLabel = ap.currentEntry.trimEnd('/').substringAfterLast('/').ifBlank { af.name }
                        _localOperationProgress.value = FileOperationProgress(
                            id = opId,
                            type = FileOperationType.EXTRACT,
                            currentFileName = entryLabel,
                            processedItems = ap.completedCount,
                            totalItems = ap.totalCount.coerceAtLeast(1),
                            processedBytes = 0L,
                            totalBytes = 0L
                        )
                    }
                ).fold(
                    {
                        val current = _localOperationProgress.value
                        if (current != null && current.id == opId) {
                            _localOperationProgress.value = current.copy(processedItems = current.totalItems)
                        }
                        val entries = withContext(Dispatchers.IO) {
                            collectExtractedEntries(dest, extractToSubfolder, beforeSnapshot.first, beforeSnapshot.second)
                        }
                        refreshAllPanes()
                        if (entries.isNotEmpty()) {
                            val redoFn: (suspend () -> List<ExtractEntry>)? = if (password.isNullOrBlank()) {
                                suspend {
                                    val preExisted = dest.exists()
                                    val preNames = dest.list()?.toSet().orEmpty()
                                    container.archiveManager.extractArchive(af, dest, null, selectedInternalPaths).getOrThrow()
                                    collectExtractedEntries(dest, extractToSubfolder, preExisted, preNames)
                                }
                            } else null
                            container.undoManager.record(
                                UndoableOperation.Extract(
                                    archivePath = archivePath,
                                    destinationDir = dest.absolutePath,
                                    extractToSubfolder = extractToSubfolder,
                                    entries = entries,
                                    redoExtractor = redoFn
                                )
                            )
                            showUndoSnackbar("Extracted to ${dest.name}")
                        } else {
                            showMessage("Extracted to ${dest.name}")
                        }
                    },
                    { err ->
                        val m = err.message ?: "Extraction failed"
                        if (m.contains("password", true) || m.contains("encrypt", true)) _pendingArchivePassword.value = PendingArchivePrompt(archivePath, paneId, true, dest.absolutePath)
                        showMessage(m)
                    }
                )
            } finally {
                delay(550)
                if (_localOperationProgress.value?.id == opId) {
                    _localOperationProgress.value = null
                }
            }
        }
    }

    private fun collectExtractedEntries(
        dest: File,
        extractToSubfolder: Boolean,
        destExistedBefore: Boolean,
        beforeNames: Set<String>
    ): List<ExtractEntry> {
        if (extractToSubfolder && !destExistedBefore && dest.exists()) {
            return listOf(
                ExtractEntry(
                    targetPath = dest.absolutePath,
                    isDirectory = true,
                    expectedSize = 0L,
                    expectedModifiedMs = dest.lastModified()
                )
            )
        }
        return dest.listFiles()
            ?.filter { it.name !in beforeNames }
            ?.map { f ->
                ExtractEntry(
                    targetPath = f.absolutePath,
                    isDirectory = f.isDirectory,
                    expectedSize = if (f.isFile) f.length() else 0L,
                    expectedModifiedMs = f.lastModified()
                )
            }.orEmpty()
    }

    private suspend fun onTransferCompleted(isMove: Boolean, outcomes: List<TransferOutcome>) {
        val reversible = outcomes.filter { !it.skipped && !it.replacedExisting && !it.usesShizuku }
        if (reversible.isEmpty()) {
            val doneCount = outcomes.count { !it.skipped }
            if (doneCount > 0) {
                showMessage(if (isMove) "Moved $doneCount item(s)" else "Copied $doneCount item(s)")
            }
            return
        }
        if (isMove) {
            val entries = reversible.map {
                MoveEntry(
                    originalPath = it.sourcePath,
                    destinationPath = it.targetPath,
                    isDirectory = it.isDirectory,
                    expectedSize = it.size,
                    expectedModifiedMs = it.lastModified
                )
            }
            container.undoManager.record(UndoableOperation.Move(entries))
            showUndoSnackbar(if (entries.size == 1) "Moved ${File(entries.first().destinationPath).name}" else "Moved ${entries.size} item(s)")
        } else {
            val entries = reversible.map {
                CopyEntry(
                    sourcePath = it.sourcePath,
                    targetPath = it.targetPath,
                    isDirectory = it.isDirectory,
                    expectedSize = it.size,
                    expectedModifiedMs = it.lastModified
                )
            }
            container.undoManager.record(UndoableOperation.Copy(entries))
            showUndoSnackbar(if (entries.size == 1) "Copied ${File(entries.first().targetPath).name}" else "Copied ${entries.size} item(s)")
        }
    }

    fun undoLastOperation() {
        viewModelScope.launch {
            when (val res = container.undoManager.undo()) {
                is UndoActionResult.Success -> {
                    val scanPaths = lastOrganizedScanPaths
                    if (scanPaths.isNotEmpty()) {
                        lastOrganizedScanPaths = emptyList()
                        runCatching {
                            MediaScannerConnection.scanFile(
                                container.appContext,
                                scanPaths.distinct().toTypedArray(),
                                null,
                                null
                            )
                        }
                    }
                    refreshAllPanes()
                    showMessage(res.message)
                }
                is UndoActionResult.Conflict -> {
                    refreshAllPanes()
                    showMessage(res.message)
                }
                is UndoActionResult.Empty -> showMessage(res.message)
            }
        }
    }

    fun redoLastOperation() {
        viewModelScope.launch {
            when (val res = container.undoManager.redo()) {
                is UndoActionResult.Success -> {
                    refreshAllPanes()
                    showMessage(res.message)
                }
                is UndoActionResult.Conflict -> {
                    refreshAllPanes()
                    showMessage(res.message)
                }
                is UndoActionResult.Empty -> showMessage(res.message)
            }
        }
    }
    fun submitArchivePassword(password: String) {
        val p = _pendingArchivePassword.value ?: return
        _pendingArchivePassword.value = null
        if (p.isExtraction) {
            extractArchive(p.paneId, p.archivePath, true, password)
        } else {
            openArchiveInPane(p.paneId, p.archivePath, p.internalPrefix, password)
            p.pendingApkItem?.let { apkItem ->
                requestApkInstall(apkItem)
            }
        }
    }
    fun dismissArchivePasswordPrompt() { _pendingArchivePassword.value = null }
    fun toggleBookmark(path: String, label: String = folderTitle(path)) {
        viewModelScope.launch {
            val cur = bookmarks.value; val exists = cur.any { it.path == path }
            container.settingsRepository.saveBookmarks(if (exists) cur.filterNot { it.path == path } else cur + BookmarkItem(UUID.randomUUID().toString(), label, path))
            showMessage(if (exists) "Removed from Favorites" else "Added $label to Favorites")
        }
    }
    fun setTag(path: String, color: TagColor?) { viewModelScope.launch { container.settingsRepository.setFileTag(path, color); refreshAllPanes() } }
    fun toggleHiddenFiles() { viewModelScope.launch { container.settingsRepository.updateSettings { it.copy(showHiddenFiles = !it.showHiddenFiles) }; refreshAllPanes() } }
    fun setFolderIconScale(scale: Float) {
        val clamped = scale.coerceIn(0.65f, 1.85f)
        viewModelScope.launch {
            container.settingsRepository.updateSettings { it.copy(folderIconScale = clamped) }
        }
    }
    fun startWifiShareWithItems(items: List<FileItem>) {
        _wifiSharePreferReceive.value = false
        if (items.isEmpty()) {
            _currentSection.value = AppSection.WIFI_SHARE
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            container.wifiShareEngine.enqueueFileItems(items, replaceExisting = true)
            val res = container.wifiShareEngine.startSending()
            withContext(Dispatchers.Main) {
                res.fold(
                    onSuccess = { url -> showMessage("Wi-Fi Share ready at $url") },
                    onFailure = { showMessage(it.message ?: "Unable to start Wi-Fi Share") }
                )
                clearSelection(PaneId.LEFT)
                clearSelection(PaneId.RIGHT)
                _currentSection.value = AppSection.WIFI_SHARE
            }
        }
    }
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsRepository.updateSettings(transform)
            refreshVolumes()
        }
    }

    fun refreshShizukuStatus() {
        val st = container.shizukuFileHelper.refreshStatus()
        showMessage("Shizuku: ${st.summaryLabel}")
    }

    fun setShizukuEnabled(enabled: Boolean) {
        if (!enabled) {
            container.shizukuFileHelper.unbind()
            viewModelScope.launch {
                container.settingsRepository.updateSettings { it.copy(shizukuEnabled = false) }
                refreshAllPanes()
                showMessage("Shizuku access disabled")
            }
            return
        }
        val st = container.shizukuFileHelper.refreshStatus()
        if (!st.isBinderAlive) {
            showMessage("Start the Shizuku service first, then enable Shizuku access.")
            return
        }
        if (st.hasPermission) {
            viewModelScope.launch {
                container.settingsRepository.updateSettings { it.copy(shizukuEnabled = true) }
                val bound = container.shizukuFileHelper.ensureBound() != null
                refreshAllPanes()
                showMessage(if (bound) "Shizuku connected for /Android/data" else "Shizuku enabled — open /Android/data to connect")
            }
        } else {
            val launched = container.shizukuFileHelper.requestPermission { granted ->
                viewModelScope.launch {
                    if (granted) {
                        container.settingsRepository.updateSettings { it.copy(shizukuEnabled = true) }
                        val bound = container.shizukuFileHelper.ensureBound() != null
                        refreshAllPanes()
                        showMessage(if (bound) "Shizuku authorized & connected for /Android/data" else "Shizuku authorized for /Android/data")
                    } else {
                        showMessage("Shizuku permission denied")
                    }
                }
            }
            if (!launched) showMessage("Unable to prompt Shizuku permission. Ensure Shizuku v11+ is running.")
        }
    }

    fun authorizeShizuku() {
        val st = container.shizukuFileHelper.refreshStatus()
        if (!st.isBinderAlive) {
            showMessage(if (st.isAppInstalled) "Open the Shizuku app and start the service first." else "Install and start the Shizuku app to read /Android/data without root.")
            return
        }
        if (st.hasPermission) {
            viewModelScope.launch {
                container.settingsRepository.updateSettings { it.copy(shizukuEnabled = true) }
                val bound = container.shizukuFileHelper.ensureBound() != null
                refreshAllPanes()
                showMessage(if (bound) "Shizuku service connected" else "Shizuku permission already granted")
            }
            return
        }
        val launched = container.shizukuFileHelper.requestPermission { granted ->
            viewModelScope.launch {
                if (granted) {
                    container.settingsRepository.updateSettings { it.copy(shizukuEnabled = true) }
                    container.shizukuFileHelper.ensureBound()
                    refreshAllPanes()
                    showMessage("Shizuku permission granted")
                } else {
                    showMessage("Shizuku permission denied")
                }
            }
        }
        if (!launched) showMessage("Unable to request Shizuku permission")
    }

    fun openAndroidDataFolder(obb: Boolean = false) {
        val targetPath = if (obb) container.shizukuFileHelper.getAndroidObbPath() else container.shizukuFileHelper.getAndroidDataPath()
        if (!settings.value.shizukuEnabled) {
            val st = container.shizukuFileHelper.refreshStatus()
            if (st.isReady) {
                viewModelScope.launch {
                    container.settingsRepository.updateSettings { it.copy(shizukuEnabled = true) }
                    refreshVolumes()
                    navigateActivePane(targetPath)
                }
                return
            }
        }
        navigateActivePane(targetPath)
    }

    fun loadRecents() { viewModelScope.launch { _recentItems.value = container.fileSystemRepository.getRecentFiles(80, fileTags.value) } }
    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
        _snackbarNotice.value = SnackbarNotice(message = msg)
    }

    fun showUndoSnackbar(msg: String) {
        _snackbarMessage.value = msg
        _snackbarNotice.value = SnackbarNotice(
            message = msg,
            actionLabel = "Undo",
            isUndoAction = true,
            durationMs = UNDO_SNACKBAR_DURATION_MS
        )
    }

    fun consumeMessage() { _snackbarMessage.value = null }
    fun consumeSnackbarNotice(id: String) {
        if (_snackbarNotice.value?.id == id) {
            _snackbarNotice.value = null
            _snackbarMessage.value = null
        }
    }

    private fun currentStorageRoots(): List<String> =
        (_storageVolumes.value.map { it.path } + primaryRoot).distinct()

    fun checkOrganizeEligibility(
        path: String,
        isArchive: Boolean = false,
        isRemoteOrCloud: Boolean = false
    ): OrganizeEligibility = FolderOrganizer.checkEligibility(
        path = path,
        storageRoots = currentStorageRoots(),
        isArchive = isArchive,
        isRemoteOrCloud = isRemoteOrCloud || CloudOAuthHelper.isCloudUri(path)
    )

    fun canOrganizePath(
        path: String,
        isArchive: Boolean = false,
        isRemoteOrCloud: Boolean = false
    ): Boolean = checkOrganizeEligibility(path, isArchive, isRemoteOrCloud) is OrganizeEligibility.Allowed

    fun prepareOrganizeFolder(paneId: PaneId) {
        val tab = paneMutable(paneId).value.activeTab
        val eligibility = checkOrganizeEligibility(
            path = tab.path,
            isArchive = tab.archiveContainerPath != null,
            isRemoteOrCloud = tab.remoteServer != null || tab.isCloud
        )
        when (eligibility) {
            is OrganizeEligibility.Blocked -> showMessage(eligibility.reason)
            is OrganizeEligibility.Allowed -> prepareOrganizeFolderPath(tab.path)
        }
    }

    fun prepareOrganizeFolderPath(
        folderPath: String,
        includeOther: Boolean = false,
        includeSubfolders: Boolean = false
    ) {
        when (val eligibility = checkOrganizeEligibility(folderPath)) {
            is OrganizeEligibility.Blocked -> {
                showMessage(eligibility.reason)
                return
            }
            is OrganizeEligibility.Allowed -> Unit
        }
        val targetDir = File(folderPath)
        if (!targetDir.exists() || !targetDir.isDirectory) {
            showMessage("Folder is not accessible.")
            return
        }
        organizePreviewJob?.cancel()
        _organizeState.value = OrganizeState.Previewing(
            targetDirPath = folderPath,
            plan = OrganizePlan(
                items = emptyList(),
                targetDirPath = folderPath,
                includeOther = includeOther,
                includeSubfolders = includeSubfolders
            ),
            includeOther = includeOther,
            includeSubfolders = includeSubfolders,
            isLoading = true
        )
        organizePreviewJob = viewModelScope.launch {
            val plan = FolderOrganizer.buildPlan(
                targetDir = targetDir,
                nestedDocuments = false,
                includeOther = includeOther,
                includeSubfolders = includeSubfolders
            )
            if (isActive && _organizeState.value is OrganizeState.Previewing) {
                _organizeState.value = OrganizeState.Previewing(
                    targetDirPath = folderPath,
                    plan = plan,
                    includeOther = includeOther,
                    includeSubfolders = includeSubfolders,
                    isLoading = false
                )
            }
        }
    }

    fun updateOrganizeOptions(includeOther: Boolean, includeSubfolders: Boolean) {
        val current = _organizeState.value as? OrganizeState.Previewing ?: return
        prepareOrganizeFolderPath(
            folderPath = current.targetDirPath,
            includeOther = includeOther,
            includeSubfolders = includeSubfolders
        )
    }

    fun confirmOrganize(
        plan: OrganizePlan,
        includeOther: Boolean,
        includeSubfolders: Boolean
    ) {
        organizePreviewJob?.cancel()
        if (plan.items.isEmpty()) {
            _organizeState.value = OrganizeState.Idle
            showMessage("Nothing to organize")
            return
        }
        val targetPath = plan.targetDirPath
        organizeJob?.cancel()
        organizeJob = viewModelScope.launch {
            val effectivePlan = if (plan.includeOther == includeOther && plan.includeSubfolders == includeSubfolders) {
                plan
            } else {
                FolderOrganizer.buildPlan(
                    targetDir = File(targetPath),
                    nestedDocuments = plan.nestedDocuments,
                    includeOther = includeOther,
                    includeSubfolders = includeSubfolders
                )
            }
            if (effectivePlan.items.isEmpty()) {
                _organizeState.value = OrganizeState.Idle
                showMessage("Nothing to organize")
                return@launch
            }

            _organizeState.value = OrganizeState.Running(
                targetDirPath = targetPath,
                processed = 0,
                total = effectivePlan.items.size
            )
            val result = FolderOrganizer.applyPlan(
                plan = effectivePlan,
                context = container.appContext,
                isCancelled = { !isActive }
            ) { done, total ->
                if (_organizeState.value is OrganizeState.Running) {
                    _organizeState.value = OrganizeState.Running(
                        targetDirPath = targetPath,
                        processed = done,
                        total = total
                    )
                }
            }

            _organizeState.value = OrganizeState.Done(
                targetDirPath = targetPath,
                movedCount = result.entries.size,
                failedCount = result.failedCount
            )
            if (result.entries.isNotEmpty()) {
                lastOrganizedScanPaths = result.entries.flatMap { listOf(it.originalPath, it.destinationPath) }
                container.undoManager.record(
                    UndoableOperation.Organize(
                        targetDirPath = targetPath,
                        entries = result.entries,
                        createdDirs = result.createdDirs
                    )
                )
                val movedLabel = if (result.entries.size == 1) "1 file" else "${result.entries.size} files"
                val suffix = when {
                    result.cancelled -> " (cancelled)"
                    result.failedCount > 0 -> " (${result.failedCount} failed)"
                    else -> ""
                }
                showUndoSnackbar("Organized $movedLabel$suffix")
                refreshAllPanes()
            } else if (result.cancelled) {
                showMessage("Organize cancelled")
            } else if (result.failedCount > 0) {
                showMessage("Could not organize files (${result.failedCount} failed)")
            } else {
                showMessage("No files were moved")
            }
            delay(350)
            if (_organizeState.value is OrganizeState.Done) {
                _organizeState.value = OrganizeState.Idle
            }
        }
    }

    fun cancelOrganize() {
        organizePreviewJob?.cancel()
        organizePreviewJob = null
        organizeJob?.cancel()
        organizeJob = null
        _organizeState.value = OrganizeState.Idle
    }

    fun undoLastOrganize() {
        undoLastOperation()
    }

    fun prepareOrganizePlan() {
        viewModelScope.launch {
            val plan = DownloadOrganizer.buildPlan()
            _organizeDownloadsState.value = OrganizeDownloadsState.Previewing(plan)
        }
    }

    fun confirmOrganize(plan: OrganizePlan) {
        if (plan.items.isEmpty()) {
            _organizeDownloadsState.value = OrganizeDownloadsState.Idle
            showMessage("Nothing to organize")
            return
        }
        viewModelScope.launch {
            _organizeDownloadsState.value = OrganizeDownloadsState.Running(0, plan.items.size)
            val result = FolderOrganizer.applyPlan(plan, context = container.appContext) { done, total ->
                _organizeDownloadsState.value = OrganizeDownloadsState.Running(done, total)
            }
            _organizeDownloadsState.value = OrganizeDownloadsState.Done(result.entries.size)
            if (result.entries.isNotEmpty()) {
                lastOrganizedScanPaths = result.entries.flatMap { listOf(it.originalPath, it.destinationPath) }
                container.undoManager.record(
                    UndoableOperation.Organize(
                        targetDirPath = plan.targetDirPath,
                        entries = result.entries,
                        createdDirs = result.createdDirs
                    )
                )
                showUndoSnackbar(
                    if (result.entries.size == 1) "Organized 1 file" else "Organized ${result.entries.size} files"
                )
                refreshAllPanes()
            } else {
                showMessage("No files were moved")
            }
            delay(500)
            _organizeDownloadsState.value = OrganizeDownloadsState.Idle
        }
    }

    fun cancelOrganizePlan() {
        _organizeDownloadsState.value = OrganizeDownloadsState.Idle
    }

    private fun registerDefaultCommands() {
        commandRegistry.registerAll(
            listOf(
                // Navigation
                PaletteCommand(
                    id = "nav_home",
                    title = "Go to Home / Internal Storage",
                    subtitle = "Open primary internal storage",
                    keywords = listOf("internal", "storage", "home", "root", "files"),
                    icon = CommandIconKey.HOME,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { openPrimaryStorage() }
                ),
                PaletteCommand(
                    id = "nav_downloads",
                    title = "Go to Downloads",
                    subtitle = "Open Downloads folder",
                    keywords = listOf("download", "dl", "folder"),
                    icon = CommandIconKey.DOWNLOADS,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { openDownloadsFolder() }
                ),
                PaletteCommand(
                    id = "nav_downloads_by_type",
                    title = "Downloads by Type",
                    subtitle = "Browse downloads grouped by file type",
                    keywords = listOf("downloads", "pdf", "documents", "categories"),
                    icon = CommandIconKey.DOWNLOADS_BY_TYPE,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.DOWNLOADS_BY_TYPE) }
                ),
                PaletteCommand(
                    id = "nav_recents",
                    title = "Go to Recents",
                    subtitle = "View recently modified and opened files",
                    keywords = listOf("recent", "latest", "history"),
                    icon = CommandIconKey.RECENTS,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.RECENTS) }
                ),
                PaletteCommand(
                    id = "nav_storage_analyzer",
                    title = "Storage Analyzer",
                    subtitle = "Inspect storage usage and large files",
                    keywords = listOf("space", "disk", "usage", "cleanup", "analyzer"),
                    icon = CommandIconKey.STORAGE_ANALYZER,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { openStorageMap() }
                ),
                PaletteCommand(
                    id = "nav_storage_map",
                    title = "Open Storage Map",
                    subtitle = "Visual treemap & sunburst of storage usage",
                    keywords = listOf("treemap", "sunburst", "map", "storage", "space", "free up", "visual"),
                    icon = CommandIconKey.STORAGE_MAP,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { openStorageMap() }
                ),
                PaletteCommand(
                    id = "nav_recycle_bin",
                    title = "Recycle Bin",
                    subtitle = "View or restore deleted files",
                    keywords = listOf("trash", "deleted", "restore", "bin"),
                    icon = CommandIconKey.RECYCLE_BIN,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.RECYCLE_BIN) }
                ),
                PaletteCommand(
                    id = "nav_wifi_share",
                    title = "Wi-Fi Share",
                    subtitle = "Send or receive files over local Wi-Fi",
                    keywords = listOf("share", "quickshare", "transfer", "tv", "wireless"),
                    icon = CommandIconKey.WIFI_SHARE,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.WIFI_SHARE) }
                ),
                PaletteCommand(
                    id = "nav_ftp_server",
                    title = "FTP Server",
                    subtitle = "Start or configure local FTP / FTPS server",
                    keywords = listOf("ftp", "ftps", "server", "host"),
                    icon = CommandIconKey.FTP_SERVER,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.FTP_SERVER) }
                ),
                PaletteCommand(
                    id = "nav_webfs_server",
                    title = "WebFS Server",
                    subtitle = "Start browser file server and WebDAV",
                    keywords = listOf("web", "webfs", "webdav", "http", "browser"),
                    icon = CommandIconKey.WEBFS_SERVER,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.WEBFS_SERVER) }
                ),
                PaletteCommand(
                    id = "nav_network",
                    title = "Network Connections",
                    subtitle = "FTP, SFTP, SMB, WebDAV, and Cloud",
                    keywords = listOf("smb", "sftp", "ftp", "webdav", "cloud", "server", "remote"),
                    icon = CommandIconKey.NETWORK,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.NETWORK) }
                ),
                PaletteCommand(
                    id = "nav_tools",
                    title = "Tools",
                    subtitle = "Duplicates, checksums, and file utilities",
                    keywords = listOf("utilities", "duplicates", "hash", "checksum", "tools"),
                    icon = CommandIconKey.TOOLS,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.TOOLS) }
                ),
                PaletteCommand(
                    id = "nav_apk_manager",
                    title = "APK Manager",
                    subtitle = "Browse installed apps and local APK packages",
                    keywords = listOf("apk", "apps", "packages", "install"),
                    icon = CommandIconKey.APK_MANAGER,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.APK_MANAGER) }
                ),
                PaletteCommand(
                    id = "nav_secure_vault",
                    title = "Secure Vault",
                    subtitle = "Encrypted private file vault",
                    keywords = listOf("vault", "encrypt", "private", "lock", "safe"),
                    icon = CommandIconKey.SECURE_VAULT,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.SECURE_VAULT) }
                ),
                PaletteCommand(
                    id = "nav_settings",
                    title = "Settings",
                    subtitle = "Appearance, defaults, Shizuku, and preferences",
                    keywords = listOf("preferences", "theme", "options", "config"),
                    icon = CommandIconKey.SETTINGS,
                    category = CommandCategory.NAVIGATION,
                    onExecute = { selectSection(AppSection.SETTINGS) }
                ),
                // Actions
                PaletteCommand(
                    id = "action_new_folder",
                    title = "New Folder",
                    subtitle = "Create a new folder in the active pane",
                    keywords = listOf("mkdir", "create", "directory", "folder"),
                    icon = CommandIconKey.NEW_FOLDER,
                    category = CommandCategory.ACTION,
                    isEnabled = {
                        val tab = paneMutable(_activePaneId.value).value.activeTab
                        tab.archiveContainerPath == null
                    },
                    onExecute = {
                        selectSection(AppSection.FILES)
                        _pendingCreateDialogRequest.value = true
                    }
                ),
                PaletteCommand(
                    id = "action_new_file",
                    title = "New File",
                    subtitle = "Create an empty file in the active pane",
                    keywords = listOf("touch", "create", "document", "text"),
                    icon = CommandIconKey.NEW_FILE,
                    category = CommandCategory.ACTION,
                    isEnabled = {
                        val tab = paneMutable(_activePaneId.value).value.activeTab
                        tab.archiveContainerPath == null && tab.remoteServer == null && !tab.isCloud
                    },
                    onExecute = {
                        selectSection(AppSection.FILES)
                        _pendingCreateDialogRequest.value = false
                    }
                ),
                PaletteCommand(
                    id = "action_new_connection",
                    title = "New Connection",
                    subtitle = "Add FTP, SFTP, SMB, or WebDAV server",
                    keywords = listOf("connect", "server", "add", "network", "smb", "sftp", "ftp"),
                    icon = CommandIconKey.NEW_CONNECTION,
                    category = CommandCategory.ACTION,
                    onExecute = { requestNewConnection() }
                ),
                PaletteCommand(
                    id = "action_organize_folder",
                    title = "Organize This Folder",
                    subtitle = "Sort loose files into category folders",
                    keywords = listOf("sort", "tidy", "clean", "categorize", "organize"),
                    icon = CommandIconKey.ORGANIZE,
                    category = CommandCategory.ACTION,
                    isEnabled = {
                        val tab = paneMutable(_activePaneId.value).value.activeTab
                        _currentSection.value == AppSection.FILES && canOrganizePath(
                            path = tab.path,
                            isArchive = tab.archiveContainerPath != null,
                            isRemoteOrCloud = tab.remoteServer != null || tab.isCloud
                        )
                    },
                    onExecute = { prepareOrganizeFolder(_activePaneId.value) }
                ),
                PaletteCommand(
                    id = "action_toggle_hidden",
                    title = "Toggle Hidden Files",
                    subtitle = "Show or hide dotfiles",
                    keywords = listOf("dotfiles", "hidden", "invisible", "show", "hide"),
                    icon = CommandIconKey.HIDDEN_FILES,
                    category = CommandCategory.ACTION,
                    onExecute = { toggleHiddenFiles() }
                ),
                PaletteCommand(
                    id = "action_toggle_dual_pane",
                    title = "Toggle Dual Pane",
                    subtitle = "Switch between single and split-pane layout",
                    keywords = listOf("split", "pane", "dual", "two", "side"),
                    icon = CommandIconKey.DUAL_PANE,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        toggleDualPane()
                        if (_currentSection.value == AppSection.TV_HOME) {
                            selectSection(AppSection.FILES)
                        }
                    }
                ),
                PaletteCommand(
                    id = "action_view_icons",
                    title = "Switch to Icons View",
                    subtitle = "Display files in a grid",
                    keywords = listOf("grid", "icons", "thumbnails", "view"),
                    icon = CommandIconKey.VIEW_ICONS,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        selectSection(AppSection.FILES)
                        setViewMode(_activePaneId.value, ViewMode.ICONS)
                    }
                ),
                PaletteCommand(
                    id = "action_view_list",
                    title = "Switch to List View",
                    subtitle = "Display files as rows with details",
                    keywords = listOf("list", "rows", "details", "view"),
                    icon = CommandIconKey.VIEW_LIST,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        selectSection(AppSection.FILES)
                        setViewMode(_activePaneId.value, ViewMode.LIST)
                    }
                ),
                PaletteCommand(
                    id = "action_view_columns",
                    title = "Switch to Columns View",
                    subtitle = "Display macOS Miller columns browser",
                    keywords = listOf("miller", "columns", "browser", "view"),
                    icon = CommandIconKey.VIEW_COLUMNS,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        selectSection(AppSection.FILES)
                        setViewMode(_activePaneId.value, ViewMode.COLUMNS)
                    }
                ),
                PaletteCommand(
                    id = "action_sort_name",
                    title = "Sort by Name",
                    subtitle = "Order active folder alphabetically",
                    keywords = listOf("sort", "name", "alpha", "az"),
                    icon = CommandIconKey.SORT,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        selectSection(AppSection.FILES)
                        setSort(_activePaneId.value, SortField.NAME, SortOrder.ASCENDING)
                    }
                ),
                PaletteCommand(
                    id = "action_sort_size",
                    title = "Sort by Size",
                    subtitle = "Order active folder largest first",
                    keywords = listOf("sort", "size", "largest", "bytes"),
                    icon = CommandIconKey.SORT,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        selectSection(AppSection.FILES)
                        setSort(_activePaneId.value, SortField.SIZE, SortOrder.DESCENDING)
                    }
                ),
                PaletteCommand(
                    id = "action_sort_date",
                    title = "Sort by Date Modified",
                    subtitle = "Order active folder newest first",
                    keywords = listOf("sort", "date", "time", "modified", "newest"),
                    icon = CommandIconKey.SORT,
                    category = CommandCategory.ACTION,
                    onExecute = {
                        selectSection(AppSection.FILES)
                        setSort(_activePaneId.value, SortField.DATE, SortOrder.DESCENDING)
                    }
                ),
                PaletteCommand(
                    id = "action_undo",
                    title = "Undo",
                    subtitle = "Revert last file operation",
                    keywords = listOf("undo", "revert", "back"),
                    icon = CommandIconKey.UNDO,
                    category = CommandCategory.ACTION,
                    shortcutHint = "Ctrl+Z",
                    isEnabled = { undoState.value.canUndo },
                    onExecute = { undoLastOperation() }
                ),
                PaletteCommand(
                    id = "action_redo",
                    title = "Redo",
                    subtitle = "Reapply last undone operation",
                    keywords = listOf("redo", "repeat"),
                    icon = CommandIconKey.REDO,
                    category = CommandCategory.ACTION,
                    shortcutHint = "Ctrl+Shift+Z",
                    isEnabled = { undoState.value.canRedo },
                    onExecute = { redoLastOperation() }
                ),
                PaletteCommand(
                    id = "action_bookmark_current",
                    title = "Add Current Folder to Favorites",
                    subtitle = "Pin or unpin the active folder in sidebar",
                    keywords = listOf("bookmark", "favorite", "star", "pin"),
                    icon = CommandIconKey.BOOKMARK,
                    category = CommandCategory.ACTION,
                    isEnabled = {
                        val tab = paneMutable(_activePaneId.value).value.activeTab
                        tab.archiveContainerPath == null
                    },
                    onExecute = {
                        val tab = paneMutable(_activePaneId.value).value.activeTab
                        toggleBookmark(tab.path, tab.title)
                    }
                ),
                PaletteCommand(
                    id = "action_refresh",
                    title = "Refresh",
                    subtitle = "Reload files and storage volumes",
                    keywords = listOf("reload", "refresh", "sync", "update"),
                    icon = CommandIconKey.REFRESH,
                    category = CommandCategory.ACTION,
                    onExecute = { refreshAllPanes() }
                )
            )
        )
    }

    fun openCommandPalette() {
        paletteScanJob?.cancel()
        paletteShallowCandidates = emptyList()
        _commandPaletteQuery.value = ""
        _commandPaletteOpen.value = true
        recomputePaletteResults("")

        if (_recentItems.value.isEmpty()) {
            loadRecents()
        }

        val activeTab = paneMutable(_activePaneId.value).value.activeTab
        val isLocalPath = activeTab.archiveContainerPath == null &&
            activeTab.remoteServer == null &&
            !activeTab.isCloud &&
            !activeTab.path.startsWith("content://")

        if (isLocalPath) {
            val targetDir = File(activeTab.path)
            val showHidden = settings.value.showHiddenFiles
            paletteScanJob = viewModelScope.launch(Dispatchers.IO) {
                val scanned = PalettePathScanner.scanShallow(
                    rootDir = targetDir,
                    showHidden = showHidden,
                    maxDepth = 2,
                    maxItems = 250,
                    maxDurationMs = 350L
                )
                if (isActive && _commandPaletteOpen.value) {
                    withContext(Dispatchers.Main) {
                        paletteShallowCandidates = scanned
                        recomputePaletteResults(_commandPaletteQuery.value)
                    }
                }
            }
        }
    }

    fun closeCommandPalette() {
        paletteScanJob?.cancel()
        paletteScanJob = null
        _commandPaletteOpen.value = false
    }

    fun toggleCommandPalette() {
        if (_commandPaletteOpen.value) {
            closeCommandPalette()
        } else {
            openCommandPalette()
        }
    }

    fun updateCommandPaletteQuery(query: String) {
        _commandPaletteQuery.value = query
        recomputePaletteResults(query)
    }

    fun executePaletteCommand(commandId: String) {
        closeCommandPalette()
        commandRegistry.execute(commandId)
    }

    fun openPaletteFolder(path: String) {
        closeCommandPalette()
        navigateActivePane(path)
    }

    fun openPaletteFile(path: String) {
        closeCommandPalette()
        openFileFromPath(path)
    }

    fun consumePendingCreateDialogRequest() {
        _pendingCreateDialogRequest.value = null
    }

    fun openStorageMap(path: String? = null) {
        val target = path ?: run {
            val tab = paneMutable(_activePaneId.value).value.activeTab
            val isLocal = tab.archiveContainerPath == null &&
                tab.remoteServer == null &&
                !tab.isCloud &&
                !tab.path.startsWith("content://")
            if (isLocal && File(tab.path).isDirectory) tab.path else primaryRoot
        }
        _storageMapInitialPath.value = target
        selectSection(AppSection.STORAGE_ANALYZER)
    }

    fun revealInFiles(path: String) {
        val file = File(path)
        val folderPath = when {
            file.isDirectory -> file.absolutePath
            file.parentFile?.isDirectory == true -> file.parentFile!!.absolutePath
            else -> primaryRoot
        }
        navigateActivePane(folderPath)
    }

    fun deletePathsToRecycleBin(paths: List<String>, onCompleted: () -> Unit = {}) {
        val items = paths.distinct()
            .map { File(it) }
            .filter { it.exists() }
            .map { FileSystemCore.toFileItem(it) }
        if (items.isEmpty()) {
            showMessage("Selected items no longer exist")
            onCompleted()
            return
        }
        val opId = UUID.randomUUID().toString()
        viewModelScope.launch {
            _localOperationProgress.value = FileOperationProgress(
                id = opId,
                type = FileOperationType.DELETE,
                currentFileName = items.first().name,
                processedItems = 0,
                totalItems = items.size,
                processedBytes = 0L,
                totalBytes = 0L
            )
            try {
                container.fileSystemRepository.deleteItemsDetailed(
                    items = items,
                    useRecycleBin = true,
                    rootEnabled = settings.value.rootExplorerEnabled,
                    shizukuEnabled = settings.value.shizukuEnabled,
                    onProgress = { currentName, done, totalCount ->
                        _localOperationProgress.value = FileOperationProgress(
                            id = opId,
                            type = FileOperationType.DELETE,
                            currentFileName = currentName,
                            processedItems = done,
                            totalItems = totalCount,
                            processedBytes = 0L,
                            totalBytes = 0L
                        )
                    }
                ).fold(
                    onSuccess = { outcome ->
                        refreshAllPanes()
                        if (outcome.recycledItems.isNotEmpty()) {
                            container.undoManager.record(UndoableOperation.RecycleDelete(outcome.recycledItems))
                            showUndoSnackbar("Moved ${outcome.totalDeleted} item(s) to Recycle Bin")
                        } else {
                            showMessage("Removed ${outcome.totalDeleted} item(s)")
                        }
                        onCompleted()
                    },
                    onFailure = {
                        showMessage("Move to Recycle Bin failed: ${it.message}")
                        onCompleted()
                    }
                )
            } finally {
                delay(450)
                if (_localOperationProgress.value?.id == opId) {
                    _localOperationProgress.value = null
                }
            }
        }
    }

    private fun recomputePaletteResults(query: String) {
        val candidates = ArrayList<PalettePathCandidate>()

        // Favorites (highest boost)
        bookmarks.value.forEach { bm ->
            candidates += PalettePathCandidate(
                name = bm.label.ifBlank { folderTitle(bm.path) },
                path = bm.path,
                isDirectory = true,
                source = PaletteResultSource.FAVORITE
            )
        }

        // Recents
        _recentItems.value.forEach { item ->
            candidates += PalettePathCandidate(
                name = item.name,
                path = item.path,
                isDirectory = item.isDirectory,
                source = PaletteResultSource.RECENT,
                sizeBytes = item.size,
                lastModified = item.lastModified
            )
        }

        // Active pane current listing
        val activePane = paneMutable(_activePaneId.value).value
        activePane.items.forEach { item ->
            candidates += PalettePathCandidate(
                name = item.name,
                path = item.path,
                isDirectory = item.isDirectory,
                source = PaletteResultSource.CURRENT_FOLDER,
                sizeBytes = item.size,
                lastModified = item.lastModified
            )
        }

        // Shallow recursive scan of current local directory
        candidates.addAll(paletteShallowCandidates)

        _commandPaletteResults.value = commandRegistry.search(
            query = query,
            candidates = candidates
        )
    }

    override fun onCleared() {
        super.onCleared()
        organizePreviewJob?.cancel()
        organizeJob?.cancel()
        paletteScanJob?.cancel()
        FileOperationService.onTransferCompletedCallback = null
        FileOperationService.onCloudTransferFinishedCallback = null
    }

    private fun replaceActiveTab(paneId: PaneId, updatedTab: BrowserTab) {
        paneMutable(paneId).update { s -> s.replaceActiveTabClearingSelection(updatedTab) }
    }
    private fun persistLastPath(paneId: PaneId, path: String) {
        viewModelScope.launch { container.settingsRepository.updateSettings { s -> if (paneId == PaneId.LEFT) s.copy(lastLeftPanePath = path) else s.copy(lastRightPanePath = path) } }
    }
    private fun folderTitle(path: String): String = when {
        CloudOAuthHelper.isCloudUri(path) -> {
            val ref = CloudOAuthHelper.parseCloudUri(path)
            val acc = ref?.let { container.cloudManager.getAccount(it.accountId) }
            val leaf = ref?.displayPath?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            when {
                acc != null && leaf != null -> "${acc.provider.displayName}: $leaf"
                acc != null -> acc.provider.displayName
                leaf != null -> leaf
                else -> "Cloud"
            }
        }
        path == primaryRoot -> "Internal"
        path == "/" -> "Root"
        path.startsWith("content://") -> "External"
        else -> path.trimEnd('/').substringAfterLast('/').ifBlank { "Storage" }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(container) as T
    }

    companion object {
        const val UNDO_SNACKBAR_DURATION_MS = 8_000L
    }
}
