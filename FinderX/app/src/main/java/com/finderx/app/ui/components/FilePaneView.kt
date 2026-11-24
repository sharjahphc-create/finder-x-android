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
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.TagColor
import com.finderx.app.data.model.ViewMode
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.state.PaneState
import com.finderx.app.ui.state.ViewerType
import com.finderx.app.ui.theme.LocalFinderColors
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
    val haptic = LocalHapticFeedback.current
    var isDragHovering by remember { mutableStateOf(false) }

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

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(if (isDragHovering || (dualPaneEnabled && isActive)) 1.5.dp else 0.5.dp, borderColor, RoundedCornerShape(12.dp))
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN) },
                target = dropTarget
            )
            .clickable(onClick = onActivate),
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
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pane.tabs.forEachIndexed { idx, tab ->
                    val selected = idx == pane.activeTabIndex
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .border(
                                width = if (selected) 0.5.dp else 0.dp,
                                color = if (selected) finderColors.hairline else Color.Transparent,
                                shape = RoundedCornerShape(7.dp)
                            )
                            .clickable { onActivate(); onSelectTab(idx) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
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
                        if (pane.tabs.size > 1) {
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
                }
                IconButton(onClick = { onActivate(); onAddTab() }, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Outlined.Add, "New Tab", modifier = Modifier.size(16.dp), tint = finderColors.secondaryText)
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

            // macOS Breadcrumb Path Bar
            BreadcrumbBar(
                currentPath = pane.activeTab.path,
                isArchive = pane.activeTab.archiveContainerPath != null,
                isRemote = pane.activeTab.remoteServer != null,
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
                    TextButton(onClick = onClearSearch, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(finderColors.selectionTint)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "${pane.selectedPaths.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(onClick = onSelectAll, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.SelectAll, "Select all", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = onCopySelected, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.ContentCopy, "Copy", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = onCutSelected, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.ContentCut, "Cut", modifier = Modifier.size(18.dp)) }
                    if (dualPaneEnabled) {
                        TextButton(onClick = onCopyToOtherPane, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Outlined.SwapHoriz, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy to Other", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = onMoveToOtherPane, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Move to Other", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(onClick = { onCompressSelected(selectedItems) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Archive, "Compress", modifier = Modifier.size(18.dp)) }
                    if (selectedItems.size == 1) {
                        IconButton(onClick = { onRenameSingle(selectedItems.first()) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.DriveFileRenameOutline, "Rename", modifier = Modifier.size(18.dp)) }
                        IconButton(onClick = { onProperties(selectedItems.first()) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Info, "Properties", modifier = Modifier.size(18.dp)) }
                    } else if (selectedItems.size > 1) {
                        IconButton(onClick = { onBatchRename(selectedItems) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.DriveFileRenameOutline, "Batch rename", modifier = Modifier.size(18.dp)) }
                    }
                    IconButton(onClick = { onWifiShareItems(selectedItems) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.WifiTethering, "Wi-Fi Share", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = { onShareItems(selectedItems) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Share, "Share", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = onDeleteSelected, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color(0xFFFF3B30), modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = onClearSelection, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, "Cancel selection", modifier = Modifier.size(18.dp)) }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

            // Main Content Area
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    pane.isLoading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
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
                    pane.viewMode == ViewMode.COLUMNS && !pane.activeTab.path.startsWith("content://") && pane.activeTab.remoteServer == null && pane.activeTab.archiveContainerPath == null -> {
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
                        val gridMinSize = (104f * folderIconScale).toInt().coerceIn(74, 196).dp
                        val gridIconDp = (52f * folderIconScale).toInt().coerceIn(34, 108)
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = gridMinSize),
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(pane.displayedItems, key = { it.path }) { item ->
                                val selected = item.path in pane.selectedPaths
                                FileGridCell(
                                    item = item,
                                    selected = selected,
                                    iconSizeDp = gridIconDp,
                                    dragPaths = if (selected) pane.selectedPaths.toList() else listOf(item.path),
                                    onClick = { onActivate(); onItemClick(item) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onActivate()
                                        if (pane.selectedPaths.isEmpty()) onToggleSelect(item.path) else onQuickLook(item)
                                    },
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
                        val listIconDp = (36f * folderIconScale).toInt().coerceIn(24, 68)
                        val rowVertPadDp = (8f * folderIconScale).toInt().coerceIn(5, 14)
                        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
                            items(pane.displayedItems, key = { it.path }) { item ->
                                val selected = item.path in pane.selectedPaths
                                FileListRow(
                                    item = item,
                                    selected = selected,
                                    iconSizeDp = listIconDp,
                                    verticalPaddingDp = rowVertPadDp,
                                    dragPaths = if (selected) pane.selectedPaths.toList() else listOf(item.path),
                                    onClick = { onActivate(); onItemClick(item) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onActivate()
                                        onToggleSelect(item.path)
                                    },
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
                    .padding(horizontal = 12.dp, vertical = 4.dp),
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
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    currentPath: String,
    isArchive: Boolean,
    isRemote: Boolean,
    onNavigatePath: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val segments = remember(currentPath) {
        if (currentPath.startsWith("content://") || isArchive || isRemote) {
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
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { idx, (fullPath, label) ->
            val isLast = idx == segments.lastIndex
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isLast) MaterialTheme.colorScheme.onSurface else finderColors.secondaryText,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .clickable(enabled = !isLast && !isArchive && !isRemote) { onNavigatePath(fullPath) }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
            if (!isLast) {
                Icon(Icons.Outlined.ChevronRight, null, tint = finderColors.secondaryText, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    item: FileItem,
    selected: Boolean,
    iconSizeDp: Int,
    verticalPaddingDp: Int,
    dragPaths: List<String>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
    val dragModifier = if (!item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")) {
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(dragModifier)
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = verticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(tag.colorHex)))
                }
            }
            val meta = if (item.isDirectory) {
                "${item.childCount} items • ${dateFmt.format(Date(item.lastModified))}"
            } else {
                "${formatFileSize(item.size)} • ${dateFmt.format(Date(item.lastModified))}"
            }
            Text(meta, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1)
        }

        if (selected) {
            Icon(Icons.Outlined.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        } else {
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
                    onDismiss = { showMenu = false },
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
    item: FileItem,
    selected: Boolean,
    iconSizeDp: Int,
    dragPaths: List<String>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
    val dragModifier = if (!item.isRemote && !item.isArchiveEntry && !item.path.startsWith("content://")) {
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

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .then(dragModifier)
            .background(if (selected) finderColors.selectionTint else Color.Transparent)
            .border(if (selected) 1.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.align(Alignment.Center)) {
                    FileThumbnailOrIcon(item = item, sizeDp = iconSizeDp)
                }
                IconButton(onClick = { showMenu = true }, modifier = Modifier.align(Alignment.TopEnd).size(22.dp)) {
                    Icon(Icons.Outlined.MoreHoriz, "Actions", tint = finderColors.secondaryText, modifier = Modifier.size(16.dp))
                }
                ItemContextMenu(
                    expanded = showMenu,
                    item = item,
                    onDismiss = { showMenu = false },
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
    onDismiss: () -> Unit,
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
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (item.category == FileCategory.APK) {
            DropdownMenuItem(
                text = { Text("Install App", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                leadingIcon = { Icon(Icons.Outlined.Android, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onInstallApk() }
            )
        }
        DropdownMenuItem(text = { Text("Quick Look") }, leadingIcon = { Icon(Icons.Outlined.RemoveRedEye, null) }, onClick = { onDismiss(); onQuickLook() })
        if (!item.isDirectory) {
            DropdownMenuItem(text = { Text("Open With...") }, leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) }, onClick = { onDismiss(); onOpenWith() })
            DropdownMenuItem(text = { Text("Edit as Text / Code") }, onClick = { onDismiss(); onOpenAs(ViewerType.CODE_EDITOR) })
            DropdownMenuItem(text = { Text("Inspect in Hex Viewer") }, onClick = { onDismiss(); onOpenAs(ViewerType.HEX) })
            if (item.category == FileCategory.HTML) {
                DropdownMenuItem(text = { Text("Open HTML Viewer") }, onClick = { onDismiss(); onOpenAs(ViewerType.HTML) })
            }
        }
        if (item.isArchiveFile) {
            DropdownMenuItem(text = { Text("Extract Here") }, leadingIcon = { Icon(Icons.Outlined.Unarchive, null) }, onClick = { onDismiss(); onExtract(false) })
            DropdownMenuItem(text = { Text("Extract to Folder") }, leadingIcon = { Icon(Icons.Outlined.FolderZip, null) }, onClick = { onDismiss(); onExtract(true) })
        }
        DropdownMenuItem(text = { Text("Compress...") }, leadingIcon = { Icon(Icons.Outlined.Archive, null) }, onClick = { onDismiss(); onCompress() })
        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { onDismiss(); onRename() })
        DropdownMenuItem(text = { Text("Get Info / Checksums") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { onDismiss(); onProperties() })
        DropdownMenuItem(text = { Text("Send via Wi-Fi Share") }, leadingIcon = { Icon(Icons.Outlined.WifiTethering, null) }, onClick = { onDismiss(); onWifiShare() })
        DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { onDismiss(); onShare() })
        DropdownMenuItem(text = { Text("Create Home Shortcut") }, leadingIcon = { Icon(Icons.Outlined.Shortcut, null) }, onClick = { onDismiss(); onCreateShortcut() })
        DropdownMenuItem(
            text = { Text(if (item.tagColor != null) "Clear Color Tag" else "Tag Blue") },
            onClick = { onDismiss(); onSetTag(if (item.tagColor != null) null else TagColor.BLUE) }
        )
        DropdownMenuItem(
            text = { Text("Delete", color = Color(0xFFFF3B30)) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFFF3B30)) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}
