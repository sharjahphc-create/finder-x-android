package com.finderx.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shortcut
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.WifiTethering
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
    folderIconScale: Float = 1.0f,
    onActivate: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    onNavigatePath: (String) -> Unit,
    onClearSearch: () -> Unit,
    onItemClick: (FileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onQuickLook: (FileItem) -> Unit,
    onProperties: (FileItem) -> Unit,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onRenameSingle: (FileItem) -> Unit,
    onBatchRename: (List<FileItem>) -> Unit,
    onCompressSelected: (List<FileItem>) -> Unit,
    onExtractArchive: (FileItem, Boolean) -> Unit,
    onShareItems: (List<FileItem>) -> Unit,
    onWifiShareItems: (List<FileItem>) -> Unit = {},
    onInstallApk: (FileItem) -> Unit = {},
    onOpenWith: (FileItem) -> Unit,
    onOpenAs: (FileItem, ViewerType) -> Unit,
    onCreateShortcut: (FileItem) -> Unit,
    onSetTag: (FileItem, TagColor?) -> Unit,
    onCopyToOtherPane: () -> Unit,
    onMoveToOtherPane: () -> Unit,
    onDropPathsHere: (List<String>, Boolean) -> Unit,
    onListDirectorySync: suspend (String) -> List<FileItem>,
    modifier: Modifier = Modifier
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val haptic = LocalHapticFeedback.current
    var isDragHovering by remember { mutableStateOf(false) }

    val effectiveScale = if (isTv) folderIconScale * TvDimensions.ICON_SCALE else folderIconScale
    val paneKeyPrefix = pane.paneId.name

    val dropTarget = remember(pane.activeTab.path) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                isDragHovering = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHovering = false
                val clip = event.toAndroidDragEvent().clipData ?: return false
                if (clip.itemCount == 0) return false
                val raw = clip.getItemAt(0).text?.toString().orEmpty()
                val paths = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                if (paths.isEmpty()) return false
                onDropPathsHere(paths, false)
                return true
            }
        }
    }

    val borderColor = when {
        isDragHovering -> MaterialTheme.colorScheme.primary
        dualPaneEnabled && isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        else -> finderColors.hairline
    }

    val paneInteractionModifier = if (isTv) {
        Modifier.onFocusChanged { if (it.hasFocus) onActivate() }
    } else {
        Modifier
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN) },
                target = dropTarget
            )
            .clickable(onClick = onActivate)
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

            // Selection action toolbar
            AnimatedVisibility(
                visible = pane.selectedPaths.isNotEmpty(),
                enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut()
            ) {
                val selectedItems = pane.selectedItems
                val actionBtnSize = if (isTv) 42.dp else 32.dp
                val actionIconSize = 18.dp.tvScaled(isTv)
                val actionShape = RoundedCornerShape(8.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(finderColors.selectionTint)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = if (isTv) 6.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 6.dp else 2.dp)
                ) {
                    Text(
                        "${pane.selectedPaths.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(onClick = onSelectAll, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_all")) {
                        Icon(Icons.Outlined.SelectAll, "Select all", modifier = Modifier.size(actionIconSize))
                    }
                    IconButton(onClick = onCopySelected, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_copy")) {
                        Icon(Icons.Outlined.ContentCopy, "Copy", modifier = Modifier.size(actionIconSize))
                    }
                    IconButton(onClick = onCutSelected, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_cut")) {
                        Icon(Icons.Outlined.ContentCut, "Cut", modifier = Modifier.size(actionIconSize))
                    }
                    if (dualPaneEnabled) {
                        TextButton(
                            onClick = onCopyToOtherPane,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_copy_other")
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy to Other", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = onMoveToOtherPane,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_move_other")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                            Spacer(Modifier.width(4.dp))
                            Text("Move to Other", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(onClick = { onCompressSelected(selectedItems) }, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_zip")) {
                        Icon(Icons.Outlined.Archive, "Compress", modifier = Modifier.size(actionIconSize))
                    }
                    if (selectedItems.size == 1) {
                        IconButton(onClick = { onRenameSingle(selectedItems.first()) }, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_ren")) {
                            Icon(Icons.Outlined.DriveFileRenameOutline, "Rename", modifier = Modifier.size(actionIconSize))
                        }
                        IconButton(onClick = { onProperties(selectedItems.first()) }, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_info")) {
                            Icon(Icons.Outlined.Info, "Properties", modifier = Modifier.size(actionIconSize))
                        }
                    } else if (selectedItems.size > 1) {
                        IconButton(onClick = { onBatchRename(selectedItems) }, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_bren")) {
                            Icon(Icons.Outlined.DriveFileRenameOutline, "Batch rename", modifier = Modifier.size(actionIconSize))
                        }
                    }
                    IconButton(onClick = { onWifiShareItems(selectedItems) }, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_wifi")) {
                        Icon(Icons.Outlined.WifiTethering, "Wi-Fi Share", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(actionIconSize))
                    }
                    IconButton(onClick = { onShareItems(selectedItems) }, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_share")) {
                        Icon(Icons.Outlined.Share, "Share", modifier = Modifier.size(actionIconSize))
                    }
                    IconButton(onClick = onDeleteSelected, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_del")) {
                        Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color(0xFFFF3B30), modifier = Modifier.size(actionIconSize))
                    }
                    IconButton(onClick = onClearSelection, modifier = Modifier.size(actionBtnSize).tvFocusRing(actionShape, area = TvFocusArea.CONTENT, focusKey = "${paneKeyPrefix}_sel_clear")) {
                        Icon(Icons.Outlined.Close, "Cancel selection", modifier = Modifier.size(actionIconSize))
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
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = gridMinSize),
                            contentPadding = PaddingValues(if (isTv) 14.dp else 10.dp),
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
                                    isTv = isTv,
                                    iconSizeDp = gridIconDp,
                                    dragPaths = if (selected) pane.selectedPaths.toList() else listOf(item.path),
                                    onClick = { onActivate(); onItemClick(item) },
                                    onLongClickPhone = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onActivate()
                                        if (pane.selectedPaths.isEmpty()) onToggleSelect(item.path) else onQuickLook(item)
                                    },
                                    onToggleSelect = { onActivate(); onToggleSelect(item.path) },
                                    onQuickLook = { onQuickLook(item) },
                                    onProperties = { onProperties(item) },
                                    onRename = { onRenameSingle(item) },
                                    onDelete = { onToggleSelect(item.path); onDeleteSelected() },
                                    onCompress = { onCompressSelected(listOf(item)) },
                                    onExtract = { sub -> onExtractArchive(item, sub) },
                                    onShare = { onShareItems(listOf(item)) },
                                    onWifiShare = { onWifiShareItems(listOf(item)) },
                                    onInstallApk = { onInstallApk(item) },
                                    onOpenWith = { onOpenWith(item) },
                                    onOpenAs = { t -> onOpenAs(item, t) },
                                    onCreateShortcut = { onCreateShortcut(item) },
                                    onSetTag = { tag -> onSetTag(item, tag) }
                                )
                            }
                        }
                    }
                    else -> {
                        val listIconDp = (36f * effectiveScale).toInt().coerceIn(24, 78)
                        val rowVertPadDp = (8f * effectiveScale).toInt().coerceIn(5, 16)
                        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                            items(pane.displayedItems, key = { it.path }) { item ->
                                val selected = item.path in pane.selectedPaths
                                FileListRow(
                                    paneKeyPrefix = paneKeyPrefix,
                                    item = item,
                                    selected = selected,
                                    isTv = isTv,
                                    iconSizeDp = listIconDp,
                                    verticalPaddingDp = rowVertPadDp,
                                    dragPaths = if (selected) pane.selectedPaths.toList() else listOf(item.path),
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
                                    onDelete = { onToggleSelect(item.path); onDeleteSelected() },
                                    onCompress = { onCompressSelected(listOf(item)) },
                                    onExtract = { sub -> onExtractArchive(item, sub) },
                                    onShare = { onShareItems(listOf(item)) },
                                    onWifiShare = { onWifiShareItems(listOf(item)) },
                                    onInstallApk = { onInstallApk(item) },
                                    onOpenWith = { onOpenWith(item) },
                                    onOpenAs = { t -> onOpenAs(item, t) },
                                    onCreateShortcut = { onCreateShortcut(item) },
                                    onSetTag = { tag -> onSetTag(item, tag) }
                                )
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = finderColors.hairline.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(start = (listIconDp + 22).dp)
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
                if (isDragHovering) {
                    Text("Drop here to copy", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                } else if (isTv) {
                    Text(
                        "Hold OK or Menu for options • Y for Dual Pane",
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
    isTv: Boolean,
    iconSizeDp: Int,
    verticalPaddingDp: Int,
    dragPaths: List<String>,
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
    onSetTag: (TagColor?) -> Unit
) {
    val finderColors = LocalFinderColors.current
    var showMenu by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }

    val dragTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val dragModifier = if (!isTv && !item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")) {
        Modifier.dragAndDropSource(
            drawDragDecoration = {
                drawRoundRect(color = dragTint, cornerRadius = CornerRadius(18f, 18f))
            }
        ) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    startTransfer(
                        DragAndDropTransferData(
                            clipData = ClipData.newPlainText("finderx_paths", dragPaths.joinToString("\n"))
                        )
                    )
                },
                onDrag = { _, _ -> }
            )
        }
    } else Modifier

    val rowShape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isTv) Modifier.heightIn(min = 56.dp) else Modifier)
            .then(dragModifier)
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
                onQuickLook = onQuickLook
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (isTv) showMenu = true else onLongClickPhone() }
            )
            .padding(horizontal = if (isTv) 16.dp else 12.dp, vertical = verticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp)
    ) {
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

        if (selected) {
            Icon(Icons.Outlined.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp.tvScaled(isTv)))
        } else if (!isTv) {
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
                    onSetTag = onSetTag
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
                    onSetTag = onSetTag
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
    isTv: Boolean,
    iconSizeDp: Int,
    dragPaths: List<String>,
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
    onSetTag: (TagColor?) -> Unit
) {
    val finderColors = LocalFinderColors.current
    var showMenu by remember { mutableStateOf(false) }

    val dragTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val dragModifier = if (!isTv && !item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")) {
        Modifier.dragAndDropSource(
            drawDragDecoration = {
                drawRoundRect(color = dragTint, cornerRadius = CornerRadius(20f, 20f))
            }
        ) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    startTransfer(
                        DragAndDropTransferData(
                            clipData = ClipData.newPlainText("finderx_paths", dragPaths.joinToString("\n"))
                        )
                    )
                },
                onDrag = { _, _ -> }
            )
        }
    } else Modifier

    val cellShape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(cellShape)
            .then(dragModifier)
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .border(if (selected) 1.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, cellShape)
            .tvFocusRing(
                shape = cellShape,
                area = TvFocusArea.CONTENT,
                focusKey = "${paneKeyPrefix}_grid_${item.path}",
                scaleOnFocus = 1.03f
            )
            .tvItemKeys(
                isTv = isTv,
                onOpenMenu = { showMenu = true },
                onQuickLook = onQuickLook
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (isTv) showMenu = true else onLongClickPhone() }
            )
            .padding(if (isTv) 12.dp else 8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.align(Alignment.Center)) {
                    FileThumbnailOrIcon(item = item, sizeDp = iconSizeDp)
                }
                if (!isTv) {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.align(Alignment.TopEnd).size(22.dp)) {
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
                    onSetTag = onSetTag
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
    onSetTag: (TagColor?) -> Unit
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
        if (isTv) {
            DropdownMenuItem(
                text = { Text(if (selected) "Deselect Item" else "Select Item") },
                leadingIcon = { Icon(Icons.Outlined.SelectAll, null) },
                onClick = { onDismiss(); onToggleSelect() },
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
