package com.finderx.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shortcut
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.finderx.app.data.cloud.CloudOAuthHelper
import com.finderx.app.data.model.CloudBreadcrumbEntry
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.ViewMode
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.state.PaneSelectionLogic
import com.finderx.app.ui.state.PaneState
import com.finderx.app.ui.state.ViewerType
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvItemKeys
import com.finderx.app.ui.tv.tvScaled
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilePaneView(
    pane: PaneState,
    isActive: Boolean,
    dualPaneEnabled: Boolean,
    showHiddenFiles: Boolean,
    showSelectionCheckboxes: Boolean = true,
    folderIconScale: Float = 1.0f,
    onActivate: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    onNavigatePath: (String) -> Unit,
    onClearSearch: () -> Unit,
    onItemClick: (FileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onQuickLook: (FileItem) -> Unit,
    onProperties: (FileItem) -> Unit,
    onDeleteSelected: () -> Unit,
    onRenameSingle: (FileItem) -> Unit,
    onCompressSelected: (List<FileItem>) -> Unit,
    onExtractArchive: (FileItem, Boolean) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onWifiShareItems: (List<FileItem>) -> Unit = {},
    onInstallApk: (FileItem) -> Unit = {},
    onOpenWith: (FileItem) -> Unit,
    onOpenAs: (FileItem, ViewerType) -> Unit,
    onCreateShortcut: (FileItem) -> Unit,
    onSetTag: (FileItem, TagColor?) -> Unit,
    canOrganizeFolder: (FileItem) -> Boolean = { false },
    onOrganizeFolder: (FileItem) -> Unit = {},
    onDropPathsHere: (List<String>) -> Unit,
    onListDirectorySync: suspend (String) -> List<FileItem>,
    modifier: Modifier = Modifier
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val haptic = LocalHapticFeedback.current
    var isDragHovering by remember { mutableStateOf(false) }

    val effectiveScale = if (isTv) folderIconScale * TvDimensions.ICON_SCALE else folderIconScale
    val paneKeyPrefix = pane.paneId.name
    val isSelectionMode = pane.selectedPaths.isNotEmpty()
    val showCheckboxesInPane = showSelectionCheckboxes || isSelectionMode
    val currentSelectedPaths by rememberUpdatedState(pane.selectedPaths)
    val currentTargetDir by rememberUpdatedState(pane.activeTab.path)
    val currentDualPaneEnabled by rememberUpdatedState(dualPaneEnabled)
    val latestOnDropPathsHere by rememberUpdatedState(onDropPathsHere)

    val dropTarget = remember(pane.paneId) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                if (currentDualPaneEnabled) isDragHovering = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHovering = false
                if (!currentDualPaneEnabled) return false
                val clip = event.toAndroidDragEvent().clipData ?: return false
                if (clip.itemCount == 0) return false
                val label = clip.description?.label?.toString().orEmpty()
                val sourcePaneName = label.substringAfter("finderx_paths:", "")
                val raw = clip.getItemAt(0).text?.toString().orEmpty()
                val paths = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
                if (paths.isEmpty()) return false
                if (PaneSelectionLogic.isSamePaneOrSameFolderDrop(
                        sourcePaneName = sourcePaneName,
                        targetPaneName = paneKeyPrefix,
                        sourcePaths = paths,
                        targetDirPath = currentTargetDir,
                        dualPaneEnabled = currentDualPaneEnabled
                    )
                ) {
                    return false
                }
                latestOnDropPathsHere(paths)
                return true
            }
        }
    }

    val borderColor = when {
        isDragHovering && dualPaneEnabled -> MaterialTheme.colorScheme.primary
        dualPaneEnabled && isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        else -> finderColors.hairline
    }

    val paneInteractionModifier = when {
        isTv -> Modifier.onFocusChanged { if (it.hasFocus) onActivate() }
        dualPaneEnabled -> Modifier
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN) },
                target = dropTarget
            )
            .clickable(onClick = onActivate)
        else -> Modifier.clickable(onClick = onActivate)
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(if (isDragHovering || (dualPaneEnabled && isActive)) 1.5.dp else 0.5.dp, borderColor, RoundedCornerShape(12.dp))
            .then(paneInteractionModifier),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Browser Tabs Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(finderColors.chromeSurface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = if (isTv) 12.dp else 8.dp, vertical = if (isTv) 7.dp else 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp)
            ) {
                pane.tabs.forEachIndexed { idx, tab ->
                    val selected = idx == pane.activeTabIndex
                    val tabShape = RoundedCornerShape(7.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(tabShape)
                                .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                                .border(
                                    width = if (selected) 0.5.dp else 0.dp,
                                    color = if (selected) finderColors.hairline else Color.Transparent,
                                    shape = tabShape
                                )
                                .tvFocusRing(
                                    shape = tabShape,
                                    area = TvFocusArea.CONTENT,
                                    focusKey = "${paneKeyPrefix}_tab_$idx"
                                )
                                .clickable { onActivate(); onSelectTab(idx) }
                                .padding(horizontal = if (isTv) 12.dp else 10.dp, vertical = if (isTv) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else finderColors.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pane.tabs.size > 1 && !isTv) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close tab",
                                    tint = finderColors.secondaryText,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { onCloseTab(idx) }
                                )
                            }
                        }
                        if (pane.tabs.size > 1 && isTv) {
                            IconButton(
                                onClick = { onCloseTab(idx) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .tvFocusRing(
                                        shape = RoundedCornerShape(7.dp),
                                        area = TvFocusArea.CONTENT,
                                        focusKey = "${paneKeyPrefix}_tab_close_$idx"
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close tab",
                                    tint = finderColors.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = { onActivate(); onAddTab() },
                    modifier = Modifier
                        .size(if (isTv) 38.dp else 26.dp)
                        .tvFocusRing(
                            shape = RoundedCornerShape(8.dp),
                            area = TvFocusArea.CONTENT,
                            focusKey = "${paneKeyPrefix}_tab_add"
                        )
                ) {
                    Icon(Icons.Outlined.Add, "New Tab", modifier = Modifier.size(16.dp.tvScaled(isTv)), tint = finderColors.secondaryText)
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

            // macOS Breadcrumb Path Bar
            BreadcrumbBar(
                paneKeyPrefix = paneKeyPrefix,
                currentPath = pane.activeTab.path,
                isArchive = pane.activeTab.archiveContainerPath != null,
                isRemote = pane.activeTab.remoteServer != null,
                cloudAccountId = pane.activeTab.cloudAccountId,
                cloudBreadcrumbs = pane.activeTab.cloudBreadcrumbs,
                isTv = isTv,
                onNavigatePath = { onActivate(); onNavigatePath(it) }
            )

            // Active search banner
            if (pane.activeSearch != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Search results (${pane.displayedItems.size}): ${pane.activeSearch.query.ifBlank { pane.activeSearch.extensionFilter }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    TextButton(
                        onClick = onClearSearch,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp), area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_clear_search")
                    ) {
                        Text("Clear")
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

            // Main Content Area
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    pane.isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp.tvScaled(isTv)))
                        }
                    }
                    pane.errorMessage != null -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(pane.errorMessage, color = finderColors.secondaryText, textAlign = TextAlign.Center)
                        }
                    }
                    pane.displayedItems.isEmpty() -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("This folder is empty", style = MaterialTheme.typography.bodyMedium, color = finderColors.secondaryText)
                        }
                    }
                    pane.viewMode == ViewMode.COLUMNS && !pane.activeTab.path.startsWith("content://") && pane.activeTab.remoteServer == null && !pane.activeTab.isCloud && pane.activeTab.archiveContainerPath == null -> {
                        MillerColumnsView(
                            rootPath = pane.activeTab.path,
                            listDirectory = onListDirectorySync,
                            onOpenFile = { onActivate(); onItemClick(it) },
                            onQuickLook = onQuickLook,
                            onNavigateToFolder = { onActivate(); onNavigatePath(it) },
                            folderIconScale = folderIconScale
                        )
                    }
                    pane.viewMode == ViewMode.ICONS -> {
                        val gridMinSize = (104f * effectiveScale).toInt().coerceIn(74, 220).dp
                        val gridIconDp = (52f * effectiveScale).toInt().coerceIn(34, 120)
                        val pad = if (isTv) 14.dp else 10.dp
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = gridMinSize),
                            contentPadding = PaddingValues(start = pad, top = pad, end = pad, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(pane.displayedItems, key = { it.path }) { item ->
                                val selected = item.path in pane.selectedPaths
                                FileGridCell(
                                    paneKeyPrefix = paneKeyPrefix,
                                    item = item,
                                    selected = selected,
                                    showCheckbox = showCheckboxesInPane,
                                    dualPaneEnabled = dualPaneEnabled,
                                    isTv = isTv,
                                    iconSizeDp = gridIconDp,
                                    provideDragPaths = {
                                        val latest = currentSelectedPaths
                                        if (item.path in latest) latest.toList() else listOf(item.path)
                                    },
                                    onClick = { onActivate(); onItemClick(item) },
                                    onLongClickPhone = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onActivate()
                                        onToggleSelect(item.path)
                                    },
                                    onToggleSelect = { onActivate(); onToggleSelect(item.path) },
                                    onQuickLook = { onQuickLook(item) },
                                    onProperties = { onProperties(item) },
                                    onRename = { onRenameSingle(item) },
                                    onDelete = {
                                        if (!selected) onToggleSelect(item.path)
                                        onDeleteSelected()
                                    },
                                    onCompress = { onCompressSelected(listOf(item)) },
                                    onExtract = { sub -> onExtractArchive(item, sub) },
                                    onShare = { onShareItems(listOf(item)) },
                                    onWifiShare = { onWifiShareItems(listOf(item)) },
                                    onInstallApk = { onInstallApk(item) },
                                    onOpenWith = { onOpenWith(item) },
                                    onOpenAs = { t -> onOpenAs(item, t) },
                                    onCreateShortcut = { onCreateShortcut(item) },
                                    onSetTag = { tag -> onSetTag(item, tag) },
                                    showOrganizeFolder = item.isDirectory && canOrganizeFolder(item),
                                    onOrganizeFolder = { onOrganizeFolder(item) }
                                )
                            }
                        }
                    }
                    else -> {
                        val listIconDp = (36f * effectiveScale).toInt().coerceIn(24, 78)
                        val rowVertPadDp = (8f * effectiveScale).toInt().coerceIn(5, 16)
                        val dividerStartDp = (if (showCheckboxesInPane) 48 else 0) + listIconDp + 22
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)
                        ) {
                            items(pane.displayedItems, key = { it.path }) { item ->
                                val selected = item.path in pane.selectedPaths
                                FileListRow(
                                    paneKeyPrefix = paneKeyPrefix,
                                    item = item,
                                    selected = selected,
                                    showCheckbox = showCheckboxesInPane,
                                    dualPaneEnabled = dualPaneEnabled,
                                    isTv = isTv,
                                    iconSizeDp = listIconDp,
                                    verticalPaddingDp = rowVertPadDp,
                                    provideDragPaths = {
                                        val latest = currentSelectedPaths
                                        if (item.path in latest) latest.toList() else listOf(item.path)
                                    },
                                    onClick = { onActivate(); onItemClick(item) },
                                    onLongClickPhone = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onActivate()
                                        onToggleSelect(item.path)
                                    },
                                    onToggleSelect = { onActivate(); onToggleSelect(item.path) },
                                    onQuickLook = { onQuickLook(item) },
                                    onProperties = { onProperties(item) },
                                    onRename = { onRenameSingle(item) },
                                    onDelete = {
                                        if (!selected) onToggleSelect(item.path)
                                        onDeleteSelected()
                                    },
                                    onCompress = { onCompressSelected(listOf(item)) },
                                    onExtract = { sub -> onExtractArchive(item, sub) },
                                    onShare = { onShareItems(listOf(item)) },
                                    onWifiShare = { onWifiShareItems(listOf(item)) },
                                    onInstallApk = { onInstallApk(item) },
                                    onOpenWith = { onOpenWith(item) },
                                    onOpenAs = { t -> onOpenAs(item, t) },
                                    onCreateShortcut = { onCreateShortcut(item) },
                                    onSetTag = { tag -> onSetTag(item, tag) },
                                    showOrganizeFolder = item.isDirectory && canOrganizeFolder(item),
                                    onOrganizeFolder = { onOrganizeFolder(item) }
                                )
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = finderColors.hairline.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(start = dividerStartDp.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Status footer
            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(finderColors.chromeSurface)
                    .padding(horizontal = 12.dp, vertical = if (isTv) 6.dp else 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val itemCount = pane.displayedItems.size
                val folderCount = pane.displayedItems.count { it.isDirectory }
                Text(
                    text = "$itemCount items ($folderCount folders)${if (showHiddenFiles) " • Hidden visible" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
                if (isDragHovering && dualPaneEnabled) {
                    Text("Drop here to copy or move", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                } else if (isTv) {
                    Text(
                        "OK opens • Space/X selects • Hold OK or Menu for options",
                        style = MaterialTheme.typography.labelSmall,
                        color = finderColors.secondaryText
                    )
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    paneKeyPrefix: String,
    currentPath: String,
    isArchive: Boolean,
    isRemote: Boolean,
    cloudAccountId: String?,
    cloudBreadcrumbs: List<CloudBreadcrumbEntry>,
    isTv: Boolean,
    onNavigatePath: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val segments = remember(currentPath, cloudAccountId, cloudBreadcrumbs) {
        if (cloudAccountId != null && cloudBreadcrumbs.isNotEmpty()) {
            cloudBreadcrumbs.map { entry ->
                CloudOAuthHelper.buildCloudUri(cloudAccountId, entry.folderId, entry.displayPath) to entry.label
            }
        } else if (currentPath.startsWith("content://") || isArchive || isRemote || cloudAccountId != null) {
            listOf(currentPath to currentPath.substringAfterLast('/').ifBlank { currentPath })
        } else {
            val parts = currentPath.split("/").filter { it.isNotBlank() }
            val result = mutableListOf("/" to "Root")
            var acc = ""
            for (part in parts) {
                acc += "/$part"
                val label = if (acc == "/storage/emulated/0") "Internal" else part
                result += acc to label
            }
            result
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = if (isTv) 8.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, (fullPath, label) ->
            val isLast = idx == segments.lastIndex
            val clickableEnabled = !isLast && !isArchive && (cloudAccountId != null || !isRemote)
            val segShape = RoundedCornerShape(6.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isLast) MaterialTheme.colorScheme.onSurface else finderColors.secondaryText,
                modifier = Modifier
                    .clip(segShape)
                    .then(
                        if (isTv && clickableEnabled) {
                            Modifier.tvFocusRing(
                                shape = segShape,
                                area = TvFocusArea.CONTENT,
                                focusKey = "${paneKeyPrefix}_bc_$idx"
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable(enabled = clickableEnabled) { onNavigatePath(fullPath) }
                    .padding(horizontal = if (isTv) 8.dp else 5.dp, vertical = if (isTv) 4.dp else 2.dp)
            )
            if (!isLast) {
                Icon(Icons.Outlined.ChevronRight, null, tint = finderColors.secondaryText, modifier = Modifier.size(14.dp.tvScaled(isTv)))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    paneKeyPrefix: String,
    item: FileItem,
    selected: Boolean,
    showCheckbox: Boolean,
    dualPaneEnabled: Boolean,
    isTv: Boolean,
    iconSizeDp: Int,
    verticalPaddingDp: Int,
    provideDragPaths: () -> List<String>,
    onClick: () -> Unit,
    onLongClickPhone: () -> Unit,
    onToggleSelect: () -> Unit,
    onQuickLook: () -> Unit,
    onProperties: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onCompress: () -> Unit,
    onExtract: (Boolean) -> Unit,
    onShare: () -> Unit,
    onWifiShare: () -> Unit,
    onInstallApk: () -> Unit,
    onOpenWith: () -> Unit,
    onOpenAs: (ViewerType) -> Unit,
    onCreateShortcut: () -> Unit,
    onSetTag: (TagColor?) -> Unit,
    showOrganizeFolder: Boolean = false,
    onOrganizeFolder: () -> Unit = {}
) {
    val finderColors = LocalFinderColors.current
    var showMenu by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }
    val latestProvideDragPaths by rememberUpdatedState(provideDragPaths)

    val canDrag = dualPaneEnabled && selected && !isTv && !item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")
    val dragTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)

    val rowShape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isTv) Modifier.heightIn(min = 56.dp) else Modifier.heightIn(min = 48.dp))
            .clip(if (isTv) rowShape else RoundedCornerShape(0.dp))
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .tvFocusRing(
                shape = rowShape,
                area = TvFocusArea.CONTENT,
                focusKey = "${paneKeyPrefix}_row_${item.path}",
                scaleOnFocus = 1.01f
            )
            .tvItemKeys(
                isTv = isTv,
                onOpenMenu = { showMenu = true },
                onQuickLook = onQuickLook,
                onToggleSelect = onToggleSelect
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (isTv) showMenu = true else onLongClickPhone() }
            )
            .padding(
                start = if (showCheckbox) 4.dp else (if (isTv) 16.dp else 12.dp),
                end = if (isTv) 16.dp else 12.dp,
                top = verticalPaddingDp.dp,
                bottom = verticalPaddingDp.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 8.dp)
    ) {
        if (showCheckbox) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .tvFocusRing(
                        shape = RoundedCornerShape(8.dp),
                        area = TvFocusArea.CONTENT,
                        focusKey = "${paneKeyPrefix}_chk_${item.path}"
                    )
                    .semantics {
                        contentDescription = "Select ${item.name}"
                        role = Role.Checkbox
                    }
                    .clickable(onClick = onToggleSelect),
                contentAlignment = Alignment.Center
            ) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary,
                        uncheckedColor = finderColors.secondaryText.copy(alpha = 0.7f)
                    )
                )
            }
        }

        FileThumbnailOrIcon(item = item, sizeDp = iconSizeDp)

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                item.tagColor?.let { tag ->
                    Box(modifier = Modifier.size(8.dp.tvScaled(isTv)).clip(CircleShape).background(Color(tag.colorHex)))
                }
            }
            val dateLabel = if (item.lastModified > 0L) dateFmt.format(Date(item.lastModified)) else ""
            val meta = if (item.isDirectory) {
                when {
                    item.isRemote && dateLabel.isNotEmpty() -> "Folder • $dateLabel"
                    item.isRemote -> "Folder"
                    dateLabel.isNotEmpty() -> "${item.childCount} items • $dateLabel"
                    else -> "${item.childCount} items"
                }
            } else {
                if (dateLabel.isNotEmpty()) "${formatFileSize(item.size)} • $dateLabel" else formatFileSize(item.size)
            }
            Text(meta, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1)
        }

        if (canDrag) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .semantics {
                        contentDescription = "Drag selected items"
                    }
                    .dragAndDropSource(
                        drawDragDecoration = {
                            drawRoundRect(color = dragTint, cornerRadius = CornerRadius(18f, 18f))
                        }
                    ) {
                        detectDragGestures(
                            onDragStart = {
                                val payloadPaths = latestProvideDragPaths()
                                if (payloadPaths.isNotEmpty()) {
                                    startTransfer(
                                        DragAndDropTransferData(
                                            clipData = ClipData.newPlainText(
                                                "finderx_paths:$paneKeyPrefix",
                                                payloadPaths.joinToString("\n")
                                            )
                                        )
                                    )
                                }
                            },
                            onDrag = { change, _ -> change.consume() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.DragIndicator,
                    contentDescription = "Drag selected items",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        } else if (!selected && !isTv) {
            IconButton(onClick = onQuickLook, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.RemoveRedEye, "Quick Look", tint = finderColors.secondaryText, modifier = Modifier.size(18.dp))
            }
            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.MoreHoriz, "Actions", tint = finderColors.secondaryText, modifier = Modifier.size(18.dp))
                }
                ItemContextMenu(
                    expanded = showMenu,
                    item = item,
                    selected = selected,
                    isTv = isTv,
                    onDismiss = { showMenu = false },
                    onToggleSelect = onToggleSelect,
                    onQuickLook = onQuickLook,
                    onProperties = onProperties,
                    onRename = onRename,
                    onDelete = onDelete,
                    onCompress = onCompress,
                    onExtract = onExtract,
                    onShare = onShare,
                    onWifiShare = onWifiShare,
                    onInstallApk = onInstallApk,
                    onOpenWith = onOpenWith,
                    onOpenAs = onOpenAs,
                    onCreateShortcut = onCreateShortcut,
                    onSetTag = onSetTag,
                    showOrganizeFolder = showOrganizeFolder,
                    onOrganizeFolder = onOrganizeFolder
                )
            }
        }

        if (isTv) {
            Box {
                ItemContextMenu(
                    expanded = showMenu,
                    item = item,
                    selected = selected,
                    isTv = true,
                    onDismiss = { showMenu = false },
                    onToggleSelect = onToggleSelect,
                    onQuickLook = onQuickLook,
                    onProperties = onProperties,
                    onRename = onRename,
                    onDelete = onDelete,
                    onCompress = onCompress,
                    onExtract = onExtract,
                    onShare = onShare,
                    onWifiShare = onWifiShare,
                    onInstallApk = onInstallApk,
                    onOpenWith = onOpenWith,
                    onOpenAs = onOpenAs,
                    onCreateShortcut = onCreateShortcut,
                    onSetTag = onSetTag,
                    showOrganizeFolder = showOrganizeFolder,
                    onOrganizeFolder = onOrganizeFolder
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCell(
    paneKeyPrefix: String,
    item: FileItem,
    selected: Boolean,
    showCheckbox: Boolean,
    dualPaneEnabled: Boolean,
    isTv: Boolean,
    iconSizeDp: Int,
    provideDragPaths: () -> List<String>,
    onClick: () -> Unit,
    onLongClickPhone: () -> Unit,
    onToggleSelect: () -> Unit,
    onQuickLook: () -> Unit,
    onProperties: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onCompress: () -> Unit,
    onExtract: (Boolean) -> Unit,
    onShare: () -> Unit,
    onWifiShare: () -> Unit,
    onInstallApk: () -> Unit,
    onOpenWith: () -> Unit,
    onOpenAs: (ViewerType) -> Unit,
    onCreateShortcut: () -> Unit,
    onSetTag: (TagColor?) -> Unit,
    showOrganizeFolder: Boolean = false,
    onOrganizeFolder: () -> Unit = {}
) {
    val finderColors = LocalFinderColors.current
    var showMenu by remember { mutableStateOf(false) }
    val latestProvideDragPaths by rememberUpdatedState(provideDragPaths)

    val canDrag = dualPaneEnabled && selected && !isTv && !item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")
    val dragTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)

    val cellShape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(cellShape)
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .border(if (selected) 1.5.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, cellShape)
            .tvFocusRing(
                shape = cellShape,
                area = TvFocusArea.CONTENT,
                focusKey = "${paneKeyPrefix}_grid_${item.path}",
                scaleOnFocus = 1.03f
            )
            .tvItemKeys(
                isTv = isTv,
                onOpenMenu = { showMenu = true },
                onQuickLook = onQuickLook,
                onToggleSelect = onToggleSelect
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (isTv) showMenu = true else onLongClickPhone() }
            )
            .padding(if (isTv) 12.dp else 8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.align(Alignment.Center).padding(top = 6.dp)) {
                    FileThumbnailOrIcon(item = item, sizeDp = iconSizeDp)
                }

                if (showCheckbox) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(if (isTv) 32.dp else 28.dp)
                            .clip(CircleShape)
                            .tvFocusRing(
                                shape = CircleShape,
                                area = TvFocusArea.CONTENT,
                                focusKey = "${paneKeyPrefix}_grid_chk_${item.path}"
                            )
                            .semantics {
                                contentDescription = "Select ${item.name}"
                                role = Role.Checkbox
                            }
                            .clickable(onClick = onToggleSelect),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isTv) 22.dp else 18.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                )
                                .border(
                                    width = 1.4.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else finderColors.secondaryText.copy(alpha = 0.65f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(if (isTv) 14.dp else 12.dp)
                                )
                            }
                        }
                    }
                }

                if (canDrag) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .semantics {
                                contentDescription = "Drag selected items"
                            }
                            .dragAndDropSource(
                                drawDragDecoration = {
                                    drawRoundRect(color = dragTint, cornerRadius = CornerRadius(20f, 20f))
                                }
                            ) {
                                detectDragGestures(
                                    onDragStart = {
                                        val payloadPaths = latestProvideDragPaths()
                                        if (payloadPaths.isNotEmpty()) {
                                            startTransfer(
                                                DragAndDropTransferData(
                                                    clipData = ClipData.newPlainText(
                                                        "finderx_paths:$paneKeyPrefix",
                                                        payloadPaths.joinToString("\n")
                                                    )
                                                )
                                            )
                                        }
                                    },
                                    onDrag = { change, _ -> change.consume() }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DragIndicator,
                            contentDescription = "Drag selected items",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else if (!isTv) {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.align(Alignment.TopEnd).size(24.dp)) {
                        Icon(Icons.Outlined.MoreHoriz, "Actions", tint = finderColors.secondaryText, modifier = Modifier.size(16.dp))
                    }
                }

                ItemContextMenu(
                    expanded = showMenu,
                    item = item,
                    selected = selected,
                    isTv = isTv,
                    onDismiss = { showMenu = false },
                    onToggleSelect = onToggleSelect,
                    onQuickLook = onQuickLook,
                    onProperties = onProperties,
                    onRename = onRename,
                    onDelete = onDelete,
                    onCompress = onCompress,
                    onExtract = onExtract,
                    onShare = onShare,
                    onWifiShare = onWifiShare,
                    onInstallApk = onInstallApk,
                    onOpenWith = onOpenWith,
                    onOpenAs = onOpenAs,
                    onCreateShortcut = onCreateShortcut,
                    onSetTag = onSetTag,
                    showOrganizeFolder = showOrganizeFolder,
                    onOrganizeFolder = onOrganizeFolder
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!item.isDirectory) {
                Text(formatFileSize(item.size), style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
            }
        }
    }
}

@Composable
private fun FileThumbnailOrIcon(item: FileItem, sizeDp: Int) {
    if (!item.isDirectory && item.category == FileCategory.IMAGE && !item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")) {
        AsyncImage(
            model = File(item.path),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(sizeDp.dp).clip(RoundedCornerShape(8.dp))
        )
    } else {
        FinderItemIcon(item = item, size = sizeDp.dp)
    }
}

@Composable
private fun ItemContextMenu(
    expanded: Boolean,
    item: FileItem,
    selected: Boolean,
    isTv: Boolean,
    onDismiss: () -> Unit,
    onToggleSelect: () -> Unit,
    onQuickLook: () -> Unit,
    onProperties: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onCompress: () -> Unit,
    onExtract: (Boolean) -> Unit,
    onShare: () -> Unit,
    onWifiShare: () -> Unit,
    onInstallApk: () -> Unit,
    onOpenWith: () -> Unit,
    onOpenAs: (ViewerType) -> Unit,
    onCreateShortcut: () -> Unit,
    onSetTag: (TagColor?) -> Unit,
    showOrganizeFolder: Boolean = false,
    onOrganizeFolder: () -> Unit = {}
) {
    val itemMod = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (item.category == FileCategory.APK) {
            DropdownMenuItem(
                text = { Text("Install App", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                leadingIcon = { Icon(Icons.Outlined.Android, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onInstallApk() },
                modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(6.dp))
            )
        }
        DropdownMenuItem(
            text = { Text("Quick Look") },
            leadingIcon = { Icon(Icons.Outlined.RemoveRedEye, null) },
            onClick = { onDismiss(); onQuickLook() },
            modifier = Modifier.tvDialogInitialFocus(item.category != FileCategory.APK).tvFocusRing(RoundedCornerShape(6.dp))
        )
        DropdownMenuItem(
            text = { Text(if (selected) "Deselect Item" else "Select Item") },
            leadingIcon = { Icon(Icons.Outlined.SelectAll, null) },
            onClick = { onDismiss(); onToggleSelect() },
            modifier = itemMod
        )
        if (item.isDirectory && showOrganizeFolder) {
            DropdownMenuItem(
                text = { Text("Organize this folder") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                onClick = { onDismiss(); onOrganizeFolder() },
                modifier = itemMod
            )
        }
        if (!item.isDirectory) {
            DropdownMenuItem(text = { Text("Open With...") }, leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) }, onClick = { onDismiss(); onOpenWith() }, modifier = itemMod)
            DropdownMenuItem(text = { Text("Edit as Text / Code") }, onClick = { onDismiss(); onOpenAs(ViewerType.CODE_EDITOR) }, modifier = itemMod)
            DropdownMenuItem(text = { Text("Inspect in Hex Viewer") }, onClick = { onDismiss(); onOpenAs(ViewerType.HEX) }, modifier = itemMod)
            if (item.category == FileCategory.HTML) {
                DropdownMenuItem(text = { Text("Open HTML Viewer") }, onClick = { onDismiss(); onOpenAs(ViewerType.HTML) }, modifier = itemMod)
            }
        }
        if (item.isArchiveFile) {
            DropdownMenuItem(text = { Text("Extract Here") }, leadingIcon = { Icon(Icons.Outlined.Unarchive, null) }, onClick = { onDismiss(); onExtract(false) }, modifier = itemMod)
            DropdownMenuItem(text = { Text("Extract to Folder") }, leadingIcon = { Icon(Icons.Outlined.FolderZip, null) }, onClick = { onDismiss(); onExtract(true) }, modifier = itemMod)
        }
        DropdownMenuItem(text = { Text("Compress...") }, leadingIcon = { Icon(Icons.Outlined.Archive, null) }, onClick = { onDismiss(); onCompress() }, modifier = itemMod)
        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { onDismiss(); onRename() }, modifier = itemMod)
        DropdownMenuItem(text = { Text("Get Info / Checksums") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { onDismiss(); onProperties() }, modifier = itemMod)
        DropdownMenuItem(text = { Text("Send via Wi-Fi Share") }, leadingIcon = { Icon(Icons.Outlined.WifiTethering, null) }, onClick = { onDismiss(); onWifiShare() }, modifier = itemMod)
        DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { onDismiss(); onShare() }, modifier = itemMod)
        if (!isTv) {
            DropdownMenuItem(text = { Text("Create Home Shortcut") }, leadingIcon = { Icon(Icons.Outlined.Shortcut, null) }, onClick = { onDismiss(); onCreateShortcut() })
        }
        DropdownMenuItem(
            text = { Text(if (item.tagColor != null) "Clear Color Tag" else "Tag Blue") },
            onClick = { onDismiss(); onSetTag(if (item.tagColor != null) null else TagColor.BLUE) },
            modifier = itemMod
        )
        DropdownMenuItem(
            text = { Text("Delete", color = Color(0xFFFF3B30)) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFFF3B30)) },
            onClick = { onDismiss(); onDelete() },
            modifier = itemMod
        )
    }
}
