package com.finderx.app.ui.screens

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.CloudProviderType
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.OrganizeState
import com.finderx.app.service.ApkInstallResultReceiver
import com.finderx.app.service.FileOperationService
import com.finderx.app.ui.components.ApkInstallReviewDialog
import com.finderx.app.ui.components.ArchivePasswordDialog
import com.finderx.app.ui.components.BatchRenameDialog
import com.finderx.app.ui.components.CommandPaletteDialog
import com.finderx.app.ui.components.ConfirmDeleteDialog
import com.finderx.app.ui.components.ConflictResolutionDialog
import com.finderx.app.ui.components.CreateArchiveDialog
import com.finderx.app.ui.components.CreateItemDialog
import com.finderx.app.ui.components.DropConfirmationDialog
import com.finderx.app.ui.components.FilePaneView
import com.finderx.app.ui.components.FinderSidebar
import com.finderx.app.ui.components.FinderTopBar
import com.finderx.app.ui.components.FloatingOperationProgressWheel
import com.finderx.app.ui.components.IncomingFileDialog
import com.finderx.app.ui.components.OrganizeFolderDialogs
import com.finderx.app.ui.components.PropertiesDialog
import com.finderx.app.ui.components.QuickLookDialog
import com.finderx.app.ui.components.RenameDialog
import com.finderx.app.ui.components.SearchFilterDialog
import com.finderx.app.ui.components.SpeedDialFab
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.state.AppSection
import com.finderx.app.ui.state.MainViewModel
import com.finderx.app.ui.state.PaneId
import com.finderx.app.ui.state.PaneState
import com.finderx.app.ui.state.PendingApkInstallRequest
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.LocalTvFocusController
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.TvFocusController
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import com.finderx.app.ui.viewers.ViewerRouterScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun MainFinderScreen(
    viewModel: MainViewModel,
    onOpenSafPicker: () -> Unit,
    onShareFiles: (List<FileItem>) -> Unit,
    onOpenWith: (FileItem) -> Unit,
    onCreateShortcut: (FileItem) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    canInstallApps: Boolean,
    onInstallApk: (PendingApkInstallRequest) -> Unit,
    onRequestInstallAppsPermission: () -> Unit,
    onConnectCloudProvider: (CloudProviderType) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val finderColors = LocalFinderColors.current
    val config = LocalConfiguration.current
    val isTv = LocalIsTv.current
    val tvFocusController = remember { TvFocusController() }

    val settings by viewModel.settings.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()
    val volumes by viewModel.storageVolumes.collectAsState()
    val savedServers by viewModel.savedServers.collectAsState()
    val cloudAccounts by viewModel.cloudAccounts.collectAsState()
    val currentSection by viewModel.currentSection.collectAsState()
    val dualPaneEnabled by viewModel.dualPaneEnabled.collectAsState()
    val activePaneId by viewModel.activePaneId.collectAsState()
    val leftPane by viewModel.leftPane.collectAsState()
    val rightPane by viewModel.rightPane.collectAsState()
    val clipboard by viewModel.clipboard.collectAsState()
    val quickLookItem by viewModel.quickLookItem.collectAsState()
    val properties by viewModel.properties.collectAsState()
    val viewerRequest by viewModel.viewerRequest.collectAsState()
    val pendingArchivePassword by viewModel.pendingArchivePassword.collectAsState()
    val operationProgress by viewModel.operationProgress.collectAsState()
    val conflictRequest by viewModel.conflictRequest.collectAsState()
    val recentItems by viewModel.recentItems.collectAsState()
    val tagFilter by viewModel.tagFilter.collectAsState()
    val snackbarNotice by viewModel.snackbarNotice.collectAsState()
    val undoState by viewModel.undoState.collectAsState()
    val shizukuStatus by viewModel.shizukuStatus.collectAsState()
    val pendingApkInstall by viewModel.pendingApkInstall.collectAsState()
    val openWithRequest by viewModel.openWithRequest.collectAsState()
    val receivedApkQueue by viewModel.receivedApkQueue.collectAsState()
    val activeReceivedApkReview by viewModel.activeReceivedApkReview.collectAsState()
    val pairedDevices by viewModel.pairedDevices.collectAsState()
    val wifiShareState by viewModel.wifiShareState.collectAsState()
    val incomingFileRequest by viewModel.incomingFileRequest.collectAsState()
    val pendingNewConnection by viewModel.pendingNewConnection.collectAsState()
    val pendingDropRequest by viewModel.pendingDropRequest.collectAsState()
    val organizeDownloadsState by viewModel.organizeDownloadsState.collectAsState()
    val organizeState by viewModel.organizeState.collectAsState()
    val commandPaletteOpen by viewModel.commandPaletteOpen.collectAsState()
    val commandPaletteQuery by viewModel.commandPaletteQuery.collectAsState()
    val commandPaletteResults by viewModel.commandPaletteResults.collectAsState()
    val pendingCreateDialogRequest by viewModel.pendingCreateDialogRequest.collectAsState()
    val storageMapInitialPath by viewModel.storageMapInitialPath.collectAsState()
    val wifiSharePreferReceive by viewModel.wifiSharePreferReceive.collectAsState()
    val ftpState by viewModel.container.ftpServerEngine.state.collectAsState()
    val webFsState by viewModel.container.webFsServerEngine.state.collectAsState()
    val apkInstallEvent by ApkInstallResultReceiver.installEvent.collectAsState()

    val activePane: PaneState = if (activePaneId == PaneId.LEFT) leftPane else rightPane
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var showCreateDialog by remember { mutableStateOf(false) }
    var createDialogInitialIsFolder by remember { mutableStateOf(true) }
    var speedDialExpanded by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Pair<PaneId, FileItem>?>(null) }
    var deleteTarget by remember { mutableStateOf<Pair<PaneId, List<FileItem>>?>(null) }
    var compressTarget by remember { mutableStateOf<Pair<PaneId, List<FileItem>>?>(null) }
    var batchRenameTarget by remember { mutableStateOf<Pair<PaneId, List<FileItem>>?>(null) }

    LaunchedEffect(pendingCreateDialogRequest) {
        val isFolder = pendingCreateDialogRequest ?: return@LaunchedEffect
        createDialogInitialIsFolder = isFolder
        showCreateDialog = true
        viewModel.consumePendingCreateDialogRequest()
    }

    val isInsideArchive = activePane.activeTab.archiveContainerPath != null
    val isBrowsingRemoteOrCloud = activePane.activeTab.remoteServer != null || activePane.activeTab.isCloud
    val canOrganizeActiveFolder = currentSection == AppSection.FILES &&
        viewModel.canOrganizePath(
            path = activePane.activeTab.path,
            isArchive = isInsideArchive,
            isRemoteOrCloud = isBrowsingRemoteOrCloud
        )
    val showSpeedDialFab = currentSection == AppSection.FILES &&
        !isInsideArchive &&
        activePane.selectedPaths.isEmpty()

    LaunchedEffect(showSpeedDialFab) {
        if (!showSpeedDialFab && speedDialExpanded) {
            speedDialExpanded = false
        }
    }

    val hasAnyModal = showCreateDialog || showSearchDialog || renameTarget != null ||
        deleteTarget != null || compressTarget != null || batchRenameTarget != null ||
        quickLookItem != null || properties != null || pendingArchivePassword != null ||
        conflictRequest != null || incomingFileRequest != null || activeReceivedApkReview != null ||
        pendingDropRequest != null || organizeState !is OrganizeState.Idle || commandPaletteOpen

    LaunchedEffect(snackbarNotice?.id) {
        val notice = snackbarNotice ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val dismissJob = if (notice.actionLabel != null) {
            launch {
                delay(notice.durationMs)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
        } else null
        val result = snackbarHostState.showSnackbar(
            message = notice.message,
            actionLabel = notice.actionLabel,
            withDismissAction = notice.isUndoAction,
            duration = if (notice.actionLabel != null) SnackbarDuration.Indefinite else SnackbarDuration.Short
        )
        dismissJob?.cancel()
        if (result == SnackbarResult.ActionPerformed && notice.isUndoAction) {
            viewModel.undoLastOperation()
        }
        viewModel.consumeSnackbarNotice(notice.id)
    }

    LaunchedEffect(pendingApkInstall) {
        pendingApkInstall?.let { apkItem ->
            onInstallApk(apkItem)
            viewModel.consumePendingApkInstall()
        }
    }

    LaunchedEffect(openWithRequest) {
        openWithRequest?.let { file ->
            onOpenWith(file)
            viewModel.consumeOpenWithRequest()
        }
    }

    LaunchedEffect(apkInstallEvent) {
        apkInstallEvent?.let { msg ->
            viewModel.showMessage(msg)
            ApkInstallResultReceiver.consumeEvent()
        }
    }

    // Full-screen built-in viewer overlay
    viewerRequest?.let { req ->
        BackHandler { viewModel.closeViewer() }
        ViewerRouterScreen(
            request = req,
            onClose = { viewModel.closeViewer() },
            onSwitchViewer = { nextType -> viewModel.openViewer(req.file, nextType, req.siblingImages) },
            onMessage = { viewModel.showMessage(it) }
        )
        return
    }

    if (isTv) {
        val handleTvBack = !hasAnyModal && (
            speedDialExpanded ||
                activePane.selectedPaths.isNotEmpty() ||
                (currentSection == AppSection.FILES && activePane.activeTab.backStack.isNotEmpty()) ||
                tvFocusController.currentArea != TvFocusArea.SIDEBAR ||
                currentSection != AppSection.TV_HOME
            )
        BackHandler(enabled = handleTvBack) {
            when {
                speedDialExpanded -> speedDialExpanded = false
                activePane.selectedPaths.isNotEmpty() -> viewModel.clearSelection(activePaneId)
                currentSection == AppSection.FILES && activePane.activeTab.backStack.isNotEmpty() -> viewModel.goBack(activePaneId)
                tvFocusController.currentArea != TvFocusArea.SIDEBAR -> {
                    val moved = tvFocusController.requestAreaFocus(TvFocusArea.SIDEBAR)
                    if (!moved && currentSection != AppSection.TV_HOME) {
                        viewModel.selectSection(AppSection.TV_HOME)
                    }
                }
                currentSection != AppSection.TV_HOME -> viewModel.selectSection(AppSection.TV_HOME)
            }
        }
    } else {
        BackHandler(
            enabled = speedDialExpanded ||
                activePane.selectedPaths.isNotEmpty() ||
                currentSection != AppSection.FILES ||
                activePane.activeTab.backStack.isNotEmpty()
        ) {
            when {
                speedDialExpanded -> speedDialExpanded = false
                activePane.selectedPaths.isNotEmpty() -> viewModel.clearSelection(activePaneId)
                currentSection != AppSection.FILES -> viewModel.selectSection(AppSection.FILES)
                else -> viewModel.goBack(activePaneId)
            }
        }
    }

    val triggerDeleteForPane: (PaneId) -> Unit = { paneId ->
        val pane = if (paneId == PaneId.LEFT) leftPane else rightPane
        val sel = pane.selectedItems
        if (sel.isNotEmpty()) {
            if (settings.confirmBeforeDelete) deleteTarget = paneId to sel
            else viewModel.deleteItems(paneId, sel, false)
        }
    }

    CompositionLocalProvider(LocalTvFocusController provides tvFocusController) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .then(
                    if (isTv) {
                        Modifier
                            .padding(
                                horizontal = TvDimensions.overscanHorizontal,
                                vertical = TvDimensions.overscanVertical
                            )
                            .onKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown && !hasAnyModal) {
                                    val code = keyEvent.nativeKeyEvent.keyCode
                                    val isYToggle = code == KeyEvent.KEYCODE_BUTTON_Y ||
                                        (code == KeyEvent.KEYCODE_Y && !keyEvent.nativeKeyEvent.isCtrlPressed)
                                    if (isYToggle) {
                                        viewModel.toggleDualPane()
                                        if (currentSection == AppSection.TV_HOME) {
                                            viewModel.selectSection(AppSection.FILES)
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                } else {
                                    false
                                }
                            }
                    } else {
                        Modifier
                    }
                )
        ) {
            val isWideScreen = isTv || maxWidth >= 780.dp
            val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

            val sidebarContent: @Composable () -> Unit = {
                FinderSidebar(
                    currentSection = currentSection,
                    activePath = activePane.activeTab.path,
                    activeCloudAccountId = activePane.activeTab.cloudAccountId,
                    activeTag = tagFilter.tagColor,
                    bookmarks = bookmarks,
                    volumes = volumes,
                    savedServers = savedServers,
                    cloudAccounts = cloudAccounts,
                    onSelectSection = {
                        viewModel.selectSection(it)
                        if (!isWideScreen) scope.launch { drawerState.close() }
                    },
                    onNavigatePath = {
                        viewModel.navigateActivePane(it)
                        if (!isWideScreen) scope.launch { drawerState.close() }
                    },
                    onSelectServer = {
                        viewModel.openRemoteServerInPane(it)
                        if (!isWideScreen) scope.launch { drawerState.close() }
                    },
                    onSelectCloudAccount = {
                        viewModel.openCloudAccountInPane(it)
                        if (!isWideScreen) scope.launch { drawerState.close() }
                    },
                    onSelectTag = {
                        viewModel.openTagFilter(it)
                        if (!isWideScreen) scope.launch { drawerState.close() }
                    },
                    onMountSaf = {
                        onOpenSafPicker()
                        if (!isWideScreen) scope.launch { drawerState.close() }
                    },
                    modifier = Modifier.width(if (isTv) TvDimensions.sidebarWidth else 248.dp)
                )
            }

            val mainContent: @Composable () -> Unit = {
                Scaffold(
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.padding(bottom = if (showSpeedDialFab) 72.dp else 0.dp)
                        ) { data ->
                            Snackbar(
                                modifier = Modifier.padding(12.dp),
                                action = data.visuals.actionLabel?.let { label ->
                                    {
                                        TextButton(
                                            onClick = { data.performAction() },
                                            modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                                        ) {
                                            Text(label, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                },
                                dismissAction = if (data.visuals.withDismissAction) {
                                    {
                                        IconButton(
                                            onClick = { data.dismiss() },
                                            modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                                        ) {
                                            Icon(Icons.Outlined.Close, "Dismiss")
                                        }
                                    }
                                } else null
                            ) {
                                Text(data.visuals.message)
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.background
                ) { innerPadding ->
                    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        FinderTopBar(
                            title = if (currentSection == AppSection.FILES) activePane.activeTab.title else currentSection.label,
                            showMenuButton = !isWideScreen,
                            canGoBack = currentSection == AppSection.FILES && activePane.activeTab.backStack.isNotEmpty(),
                            canGoForward = currentSection == AppSection.FILES && activePane.activeTab.forwardStack.isNotEmpty(),
                            viewMode = activePane.viewMode,
                            dualPaneEnabled = dualPaneEnabled,
                            showHiddenFiles = settings.showHiddenFiles,
                            hasClipboard = clipboard != null,
                            sortField = activePane.sortField,
                            sortOrder = activePane.sortOrder,
                            folderIconScale = settings.folderIconScale,
                            undoState = undoState,
                            selectedItems = if (currentSection == AppSection.FILES) activePane.selectedItems else emptyList(),
                            onClearSelection = { viewModel.clearSelection(activePaneId) },
                            onSelectAll = { viewModel.selectAll(activePaneId) },
                            onInvertSelection = { viewModel.invertSelection(activePaneId) },
                            onCopySelected = {
                                viewModel.copyToClipboard(activePane.selectedItems, false)
                                viewModel.clearSelection(activePaneId)
                            },
                            onCutSelected = {
                                viewModel.copyToClipboard(activePane.selectedItems, true)
                                viewModel.clearSelection(activePaneId)
                            },
                            onDeleteSelected = { triggerDeleteForPane(activePaneId) },
                            onShareSelected = onShareFiles,
                            onCompressSelected = { compressTarget = activePaneId to it },
                            onRenameSingle = { renameTarget = activePaneId to it },
                            onBatchRenameSelected = { batchRenameTarget = activePaneId to it },
                            onPropertiesSingle = { viewModel.showProperties(it) },
                            onQuickLookSingle = { viewModel.showQuickLook(it) },
                            onOpenWithSingle = onOpenWith,
                            onWifiShareSelected = { viewModel.startWifiShareWithItems(it) },
                            onCopyToOtherPane = { viewModel.copyOrMoveSelectedToOtherPane(activePaneId, false) },
                            onMoveToOtherPane = { viewModel.copyOrMoveSelectedToOtherPane(activePaneId, true) },
                            onUndo = { viewModel.undoLastOperation() },
                            onRedo = { viewModel.redoLastOperation() },
                            onToggleSidebar = { scope.launch { drawerState.open() } },
                            onBack = { viewModel.goBack(activePaneId) },
                            onForward = { viewModel.goForward(activePaneId) },
                            onViewModeChange = { viewModel.setViewMode(activePaneId, it) },
                            onToggleDualPane = { viewModel.toggleDualPane() },
                            onOpenSearch = { showSearchDialog = true },
                            onOpenCommandPalette = { viewModel.openCommandPalette() },
                            onCreateNew = {
                                createDialogInitialIsFolder = true
                                showCreateDialog = true
                            },
                            onPaste = { viewModel.pasteIntoPane(activePaneId) },
                            onToggleHidden = { viewModel.toggleHiddenFiles() },
                            onSortChange = { field, order -> viewModel.setSort(activePaneId, field, order) },
                            onFolderIconScaleChange = { viewModel.setFolderIconScale(it) },
                            showOrganizeFolder = canOrganizeActiveFolder,
                            onOrganizeFolder = { viewModel.prepareOrganizeFolder(activePaneId) },
                            onBookmarkCurrent = { viewModel.toggleBookmark(activePane.activeTab.path, activePane.activeTab.title) },
                            onRefresh = { viewModel.refreshAllPanes() }
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                        // Active Section Router
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (currentSection) {
                                AppSection.TV_HOME -> TvHomeScreen(
                                    volumes = volumes,
                                    savedServersCount = savedServers.size,
                                    pairedPhonesCount = pairedDevices.size,
                                    ftpRunning = ftpState.isRunning,
                                    webFsRunning = webFsState.isRunning,
                                    dualPaneEnabled = dualPaneEnabled,
                                    onOpenStorage = { viewModel.openPrimaryStorage() },
                                    onOpenDownloads = { viewModel.openDownloadsFolder() },
                                    onOpenReceiveApps = { viewModel.openWifiShareReceive() },
                                    onOpenFtpServer = { viewModel.selectSection(AppSection.FTP_SERVER) },
                                    onOpenWebFsServer = { viewModel.selectSection(AppSection.WEBFS_SERVER) },
                                    onOpenNetwork = { viewModel.selectSection(AppSection.NETWORK) },
                                    onOpenRecent = { viewModel.selectSection(AppSection.RECENTS) }
                                )
                                AppSection.FILES -> {
                                    val renderPane: @Composable (PaneState, Modifier) -> Unit = { pane, mod ->
                                        FilePaneView(
                                            pane = pane,
                                            isActive = activePaneId == pane.paneId,
                                            dualPaneEnabled = dualPaneEnabled,
                                            showHiddenFiles = settings.showHiddenFiles,
                                            showSelectionCheckboxes = settings.showSelectionCheckboxes,
                                            folderIconScale = settings.folderIconScale,
                                            onActivate = { viewModel.setActivePane(pane.paneId) },
                                            onSelectTab = { viewModel.selectTab(pane.paneId, it) },
                                            onAddTab = { viewModel.addTab(pane.paneId) },
                                            onCloseTab = { viewModel.closeTab(pane.paneId, it) },
                                            onNavigatePath = { viewModel.navigatePane(pane.paneId, it) },
                                            onClearSearch = { viewModel.clearSearch(pane.paneId) },
                                            onItemClick = { viewModel.onItemClicked(pane.paneId, it) },
                                            onToggleSelect = { viewModel.toggleSelection(pane.paneId, it) },
                                            onQuickLook = { viewModel.showQuickLook(it) },
                                            onProperties = { viewModel.showProperties(it) },
                                            onDeleteSelected = { triggerDeleteForPane(pane.paneId) },
                                            onRenameSingle = { renameTarget = pane.paneId to it },
                                            onCompressSelected = { compressTarget = pane.paneId to it },
                                            onExtractArchive = { item, toSub -> viewModel.extractArchive(pane.paneId, item.path, toSub) },
                                            onShareItems = onShareFiles,
                                            onWifiShareItems = { viewModel.startWifiShareWithItems(it) },
                                            onInstallApk = { viewModel.requestApkInstall(it) },
                                            onOpenWith = onOpenWith,
                                            onOpenAs = { item, vType -> viewModel.openViewer(item, vType) },
                                            onCreateShortcut = onCreateShortcut,
                                            onSetTag = { item, tag -> viewModel.setTag(item.path, tag) },
                                            canOrganizeFolder = { item ->
                                                item.isDirectory &&
                                                    !item.isArchiveEntry &&
                                                    !item.isRemote &&
                                                    viewModel.canOrganizePath(item.path)
                                            },
                                            onOrganizeFolder = { item ->
                                                viewModel.prepareOrganizeFolderPath(item.path)
                                            },
                                            onDropPathsHere = { paths -> viewModel.requestDropPaths(paths, pane.paneId) },
                                            onListDirectorySync = { path ->
                                                viewModel.container.fileSystemRepository.listDirectory(
                                                    path, settings.showHiddenFiles, pane.sortField, pane.sortOrder,
                                                    viewModel.fileTags.value, settings.rootExplorerEnabled, settings.shizukuEnabled
                                                ).getOrDefault(emptyList())
                                            },
                                            modifier = mod
                                        )
                                    }

                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (dualPaneEnabled) {
                                            if (isWideScreen || isLandscape) {
                                                Row(
                                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    renderPane(leftPane, Modifier.weight(1f).fillMaxHeight())
                                                    renderPane(rightPane, Modifier.weight(1f).fillMaxHeight())
                                                }
                                            } else {
                                                Column(
                                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    renderPane(leftPane, Modifier.weight(1f).fillMaxWidth())
                                                    renderPane(rightPane, Modifier.weight(1f).fillMaxWidth())
                                                }
                                            }
                                        } else {
                                            Box(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                                                renderPane(leftPane, Modifier.fillMaxSize())
                                            }
                                        }

                                        // Dimming scrim behind expanded SpeedDialFab
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = showSpeedDialFab && speedDialExpanded,
                                            enter = fadeIn(),
                                            exit = fadeOut(),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            val scrimInteraction = remember { MutableInteractionSource() }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.34f))
                                                    .clickable(
                                                        interactionSource = scrimInteraction,
                                                        indication = null
                                                    ) {
                                                        speedDialExpanded = false
                                                    }
                                            )
                                        }

                                        if (showSpeedDialFab) {
                                            SpeedDialFab(
                                                expanded = speedDialExpanded,
                                                showNewFile = !isBrowsingRemoteOrCloud,
                                                showOrganizeFolder = canOrganizeActiveFolder,
                                                onToggleExpanded = { speedDialExpanded = !speedDialExpanded },
                                                onNewFolder = {
                                                    speedDialExpanded = false
                                                    createDialogInitialIsFolder = true
                                                    showCreateDialog = true
                                                },
                                                onNewFile = {
                                                    speedDialExpanded = false
                                                    createDialogInitialIsFolder = false
                                                    showCreateDialog = true
                                                },
                                                onNewConnection = {
                                                    speedDialExpanded = false
                                                    viewModel.requestNewConnection()
                                                },
                                                onOrganizeFolder = {
                                                    speedDialExpanded = false
                                                    viewModel.prepareOrganizeFolder(activePaneId)
                                                },
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(
                                                        end = if (isTv) 24.dp else 18.dp,
                                                        bottom = if (isTv) 24.dp else 18.dp
                                                    )
                                            )
                                        }
                                    }
                                }
                                AppSection.RECENTS -> SimpleFileCollectionScreen(
                                    title = "Recent Files",
                                    subtitle = "Recently modified and opened documents",
                                    items = recentItems,
                                    onOpenItem = { viewModel.openFileFromPath(it.path) },
                                    onQuickLook = { viewModel.showQuickLook(it) }
                                )
                                AppSection.DOWNLOADS_BY_TYPE -> DownloadsByTypeScreen(
                                    onBack = {
                                        viewModel.selectSection(if (isTv) AppSection.TV_HOME else AppSection.FILES)
                                    },
                                    onOpenFile = { viewModel.openFileFromPath(it.path) },
                                    organizeState = organizeDownloadsState,
                                    onPrepareOrganize = { viewModel.prepareOrganizePlan() },
                                    onConfirmOrganize = { viewModel.confirmOrganize(it) },
                                    onDismissOrganize = { viewModel.cancelOrganizePlan() }
                                )
                                AppSection.TAG_FILTER -> SimpleFileCollectionScreen(
                                    title = "${tagFilter.tagColor?.label ?: "Tagged"} Files",
                                    subtitle = "Files tagged with this Finder color",
                                    items = tagFilter.items,
                                    onOpenItem = {
                                        if (it.isDirectory) viewModel.navigateActivePane(it.path)
                                        else viewModel.openFileFromPath(it.path)
                                    },
                                    onQuickLook = { viewModel.showQuickLook(it) }
                                )
                                AppSection.STORAGE_ANALYZER -> StorageAnalyzerScreen(
                                    analyzer = viewModel.container.storageAnalyzer,
                                    rootPath = viewModel.container.fileSystemRepository.getPrimaryStoragePath(),
                                    volumes = volumes,
                                    initialPath = storageMapInitialPath,
                                    onOpenFile = { viewModel.openFileFromPath(it.path) },
                                    onRevealInFiles = { viewModel.revealInFiles(it) },
                                    onShareFiles = onShareFiles,
                                    onDeleteToRecycleBin = { paths, done ->
                                        viewModel.deletePathsToRecycleBin(paths, done)
                                    },
                                    onShowMessage = { viewModel.showMessage(it) }
                                )
                                AppSection.RECYCLE_BIN -> RecycleBinScreen(
                                    recycleBinManager = viewModel.container.recycleBinManager,
                                    retentionDays = settings.recycleBinRetentionDays,
                                    onMessage = { viewModel.showMessage(it); viewModel.refreshAllPanes() }
                                )
                                AppSection.WIFI_SHARE -> WifiShareScreen(
                                    engine = viewModel.container.wifiShareEngine,
                                    toolsEngine = viewModel.container.fileToolsEngine,
                                    currentFolderPath = activePane.activeTab.path,
                                    preferReceiveTab = wifiSharePreferReceive,
                                    onConsumePreferReceive = { viewModel.consumeWifiSharePreferReceive() },
                                    onOpenFolder = { viewModel.navigateActivePane(it) },
                                    onOpenFile = { viewModel.openFileFromPath(it) },
                                    onMessage = { viewModel.showMessage(it) }
                                )
                                AppSection.FTP_SERVER -> FtpServerScreen(
                                    ftpEngine = viewModel.container.ftpServerEngine,
                                    toolsEngine = viewModel.container.fileToolsEngine,
                                    settings = settings,
                                    defaultRootPath = viewModel.container.fileSystemRepository.getPrimaryStoragePath(),
                                    onSaveConfig = { cfg ->
                                        viewModel.updateSettings {
                                            it.copy(
                                                ftpPort = cfg.port,
                                                ftpUsername = cfg.username,
                                                ftpPassword = cfg.password,
                                                ftpAnonymous = cfg.allowAnonymous,
                                                ftpReadOnly = cfg.readOnly,
                                                ftpRootPath = cfg.rootPath,
                                                ftpEnableFtps = cfg.enableExplicitFtps,
                                                ftpRequireTls = cfg.requireTls,
                                                ftpPassivePortStart = cfg.passivePortStart,
                                                ftpPassivePortEnd = cfg.passivePortEnd,
                                                ftpMaxConnections = cfg.maxConnections,
                                                ftpIdleTimeoutSeconds = cfg.idleTimeoutSeconds,
                                                ftpIpAllowList = cfg.ipAllowList
                                            )
                                        }
                                    },
                                    onMessage = { viewModel.showMessage(it) }
                                )
                                AppSection.WEBFS_SERVER -> WebFsServerScreen(
                                    webFsEngine = viewModel.container.webFsServerEngine,
                                    toolsEngine = viewModel.container.fileToolsEngine,
                                    settings = settings,
                                    defaultRootPath = viewModel.container.fileSystemRepository.getPrimaryStoragePath(),
                                    onSaveConfig = { port, auth, user, pass, ro, root ->
                                        viewModel.updateSettings {
                                            it.copy(webFsPort = port, webFsRequireAuth = auth, webFsUsername = user, webFsPassword = pass, webFsReadOnly = ro, webFsRootPath = root)
                                        }
                                    },
                                    onMessage = { viewModel.showMessage(it) }
                                )
                                AppSection.NETWORK -> NetworkClientScreen(
                                    credentialStore = viewModel.container.secureCredentialStore,
                                    remoteClient = viewModel.container.remoteFileClient,
                                    configuredCloudProviders = viewModel.configuredCloudProviders,
                                    cloudAccounts = cloudAccounts,
                                    onConnectServer = { viewModel.openRemoteServerInPane(it) },
                                    onConnectCloudProvider = onConnectCloudProvider,
                                    onBrowseCloudAccount = { viewModel.openCloudAccountInPane(it) },
                                    onDisconnectCloudAccount = { viewModel.disconnectCloudAccount(it.id) },
                                    onMessage = { viewModel.showMessage(it) },
                                    openAddDialogRequest = pendingNewConnection,
                                    onAddDialogRequestConsumed = { viewModel.consumeNewConnectionRequest() }
                                )
                                AppSection.TOOLS -> ToolsHubScreen(
                                    toolsEngine = viewModel.container.fileToolsEngine,
                                    rootPath = viewModel.container.fileSystemRepository.getPrimaryStoragePath(),
                                    onOpenFile = { viewModel.openFileFromPath(it.path) },
                                    onMessage = { viewModel.showMessage(it); viewModel.refreshAllPanes() },
                                    onOpenDownloadsByType = { viewModel.selectSection(AppSection.DOWNLOADS_BY_TYPE) }
                                )
                                AppSection.APK_MANAGER -> ApkManagerScreen(
                                    apkManager = viewModel.container.apkManagerEngine,
                                    canInstallApps = canInstallApps,
                                    pairedTvs = pairedDevices,
                                    onlinePairedDeviceIds = wifiShareState.onlinePairedDeviceIds,
                                    onRequestInstallPermission = onRequestInstallAppsPermission,
                                    onInstallApkFile = { onInstallApk(PendingApkInstallRequest(it)) },
                                    onSendToTv = { installedApps, localApks, targetTv ->
                                        viewModel.sendAppsToTv(installedApps, localApks, targetTv)
                                    },
                                    onMessage = { viewModel.showMessage(it) }
                                )
                                AppSection.SECURE_VAULT -> SecureVaultScreen(
                                    vaultEngine = viewModel.container.secureVaultEngine,
                                    defaultExportDir = File(viewModel.container.fileSystemRepository.getPrimaryStoragePath(), "Download/FinderX_Vault_Export"),
                                    onPreviewFile = { viewModel.openFileFromPath(it.absolutePath) },
                                    onMessage = { viewModel.showMessage(it) }
                                )
                                AppSection.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    shizukuStatus = shizukuStatus,
                                    rootShellHelper = viewModel.container.rootShellHelper,
                                    onUpdateSettings = { viewModel.updateSettings(it) },
                                    onToggleShizuku = { viewModel.setShizukuEnabled(it) },
                                    onAuthorizeShizuku = { viewModel.authorizeShizuku() },
                                    onRefreshShizukuStatus = { viewModel.refreshShizukuStatus() },
                                    onOpenAndroidData = { viewModel.openAndroidDataFolder(obb = false) },
                                    onOpenAndroidObb = { viewModel.openAndroidDataFolder(obb = true) },
                                    canInstallApps = canInstallApps,
                                    onRequestInstallAppsPermission = onRequestInstallAppsPermission,
                                    onRequestAllFilesAccess = onRequestAllFilesAccess,
                                    onMountSaf = onOpenSafPicker,
                                    allowTvPairing = wifiShareState.allowPairing,
                                    onToggleAllowTvPairing = { viewModel.container.wifiShareEngine.setAllowPairing(it) },
                                    onMessage = { viewModel.showMessage(it) }
                                )
                            }

                            // Floating circular progress wheel with percentage inside for Copy, Move, Delete, Compress & Extract
                            operationProgress?.takeIf { !it.isCancelled }?.let { prog ->
                                FloatingOperationProgressWheel(
                                    progress = prog,
                                    onTogglePause = { FileOperationService.togglePause(context) },
                                    onCancel = { FileOperationService.cancel(context) },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(
                                            start = 16.dp,
                                            end = 16.dp,
                                            bottom = if (isTv) 28.dp else 20.dp
                                        )
                                )
                            }
                        }
                    }
                }
            }

            if (isWideScreen) {
                Row(modifier = Modifier.fillMaxSize()) {
                    sidebarContent()
                    VerticalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { mainContent() }
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(drawerContainerColor = finderColors.sidebarSurface) {
                            sidebarContent()
                        }
                    }
                ) {
                    mainContent()
                }
            }
        }
    }

    // Modal Dialogs
    quickLookItem?.let { item ->
        QuickLookDialog(
            item = item,
            onDismiss = { viewModel.dismissQuickLook() },
            onOpenFull = { target ->
                if (target.category == FileCategory.APK) {
                    viewModel.requestApkInstall(target)
                } else {
                    viewModel.openViewer(target)
                }
            }
        )
    }

    properties?.let { prop ->
        PropertiesDialog(
            properties = prop,
            onDismiss = { viewModel.dismissProperties() },
            onCopiedMessage = { viewModel.showMessage(it) }
        )
    }

    conflictRequest?.let { req -> ConflictResolutionDialog(req) }

    pendingArchivePassword?.let { prompt ->
        ArchivePasswordDialog(
            archiveName = File(prompt.archivePath).name,
            onDismiss = { viewModel.dismissArchivePasswordPrompt() },
            onSubmit = { viewModel.submitArchivePassword(it) }
        )
    }

    pendingDropRequest?.let { dropReq ->
        DropConfirmationDialog(
            itemCount = dropReq.sourcePaths.size,
            targetFolderTitle = dropReq.targetTitle,
            targetFolderPath = dropReq.targetDirPath,
            onCopy = { viewModel.confirmPendingDrop(isMove = false) },
            onMove = { viewModel.confirmPendingDrop(isMove = true) },
            onDismiss = { viewModel.dismissPendingDrop() }
        )
    }

    if (showCreateDialog) {
        CreateItemDialog(
            initialIsFolder = createDialogInitialIsFolder,
            allowCreateFile = !isBrowsingRemoteOrCloud,
            onDismiss = { showCreateDialog = false },
            onCreateFolder = { viewModel.createFolder(activePaneId, it) },
            onCreateFile = { viewModel.createFile(activePaneId, it) }
        )
    }

    if (showSearchDialog) {
        SearchFilterDialog(
            onDismiss = { showSearchDialog = false },
            onSearch = { viewModel.runSearch(activePaneId, it) }
        )
    }

    renameTarget?.let { (paneId, item) ->
        RenameDialog(
            item = item,
            onDismiss = { renameTarget = null },
            onConfirm = { viewModel.renameItem(paneId, item, it) }
        )
    }

    deleteTarget?.let { (paneId, items) ->
        ConfirmDeleteDialog(
            items = items,
            useRecycleBin = settings.useRecycleBin,
            onDismiss = { deleteTarget = null },
            onConfirm = { permanent -> viewModel.deleteItems(paneId, items, permanent) }
        )
    }

    compressTarget?.let { (paneId, items) ->
        CreateArchiveDialog(
            items = items,
            onDismiss = { compressTarget = null },
            onCreate = { name, fmt, pwd -> viewModel.createArchiveFromSelection(paneId, items, name, fmt, pwd) }
        )
    }

    batchRenameTarget?.let { (paneId, items) ->
        BatchRenameDialog(
            items = items,
            previewProvider = { list, rule -> viewModel.container.fileToolsEngine.previewBatchRename(list, rule) },
            onDismiss = { batchRenameTarget = null },
            onApply = { previews -> viewModel.applyBatchRename(paneId, previews) }
        )
    }

    incomingFileRequest?.let { req ->
        IncomingFileDialog(
            request = req,
            currentFolderPath = activePane.activeTab.path,
            primaryRoot = viewModel.container.fileSystemRepository.getPrimaryStoragePath(),
            onDismiss = { viewModel.dismissIncomingFiles() },
            onSaveAs = { destDir, customName -> viewModel.saveIncomingFiles(req, destDir, customName) },
            onOpenFile = { viewModel.openIncomingFile(it) },
            onWifiShare = { viewModel.wifiShareIncomingFiles(it) }
        )
    }

    activeReceivedApkReview?.let { reviewState ->
        ApkInstallReviewDialog(
            state = reviewState,
            remainingInQueue = receivedApkQueue.size.coerceAtLeast(1),
            onInstall = { viewModel.acceptReceivedApkInstall(it) },
            onCancel = { viewModel.declineReceivedApkInstall(it) },
            onToggleTrustSender = { deviceId, trusted -> viewModel.setPairedSenderTrusted(deviceId, trusted) },
            onCopiedMessage = { viewModel.showMessage(it) }
        )
    }

    OrganizeFolderDialogs(
        state = organizeState,
        onToggleIncludeOther = { includeOther ->
            val currentSub = (organizeState as? OrganizeState.Previewing)?.includeSubfolders ?: false
            viewModel.updateOrganizeOptions(includeOther = includeOther, includeSubfolders = currentSub)
        },
        onToggleIncludeSubfolders = { includeSubfolders ->
            val currentOther = (organizeState as? OrganizeState.Previewing)?.includeOther ?: false
            viewModel.updateOrganizeOptions(includeOther = currentOther, includeSubfolders = includeSubfolders)
        },
        onConfirm = { plan, includeOther, includeSubfolders ->
            viewModel.confirmOrganize(plan, includeOther, includeSubfolders)
        },
        onCancel = { viewModel.cancelOrganize() }
    )

    if (commandPaletteOpen) {
        CommandPaletteDialog(
            query = commandPaletteQuery,
            results = commandPaletteResults,
            onQueryChange = { viewModel.updateCommandPaletteQuery(it) },
            onExecuteCommand = { viewModel.executePaletteCommand(it) },
            onOpenFolder = { viewModel.openPaletteFolder(it) },
            onOpenFile = { viewModel.openPaletteFile(it) },
            onDismiss = { viewModel.closeCommandPalette() }
        )
    }
}

@Composable
private fun SimpleFileCollectionScreen(
    title: String,
    subtitle: String,
    items: List<FileItem>,
    onOpenItem: (FileItem) -> Unit,
    onQuickLook: (FileItem) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val rowShape = RoundedCornerShape(10.dp)
    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No items found", color = finderColors.secondaryText)
            }
        } else {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(items, key = { it.path }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .tvFocusRing(shape = rowShape, area = TvFocusArea.CONTENT, focusKey = "coll_${item.path}")
                                .clickable { onOpenItem(item) }
                                .padding(horizontal = if (isTv) 16.dp else 14.dp, vertical = if (isTv) 12.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FinderItemIcon(item = item, size = 34.dp.tvScaled(isTv))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.path, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatFileSize(item.size), style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    }
                }
            }
        }
    }
}
