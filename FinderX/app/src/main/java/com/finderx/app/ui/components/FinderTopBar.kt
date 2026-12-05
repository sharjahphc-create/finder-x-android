package com.finderx.app.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Splitscreen
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.local.UndoState
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.ViewMode
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.LocalTvFocusController
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled

@Composable
fun FinderTopBar(
    title: String, showMenuButton: Boolean, canGoBack: Boolean, canGoForward: Boolean,
    viewMode: ViewMode, dualPaneEnabled: Boolean, showHiddenFiles: Boolean, hasClipboard: Boolean,
    sortField: SortField, sortOrder: SortOrder, folderIconScale: Float = 1.0f,
    undoState: UndoState = UndoState(),
    selectedItems: List<FileItem> = emptyList(),
    onClearSelection: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onInvertSelection: () -> Unit = {},
    onCopySelected: () -> Unit = {},
    onCutSelected: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    onShareSelected: (List<FileItem>) -> Unit = {},
    onCompressSelected: (List<FileItem>) -> Unit = {},
    onRenameSingle: (FileItem) -> Unit = {},
    onBatchRenameSelected: (List<FileItem>) -> Unit = {},
    onPropertiesSingle: (FileItem) -> Unit = {},
    onQuickLookSingle: (FileItem) -> Unit = {},
    onOpenWithSingle: (FileItem) -> Unit = {},
    onWifiShareSelected: (List<FileItem>) -> Unit = {},
    onCopyToOtherPane: () -> Unit = {},
    onMoveToOtherPane: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit, onForward: () -> Unit, onViewModeChange: (ViewMode) -> Unit,
    onToggleDualPane: () -> Unit, onOpenSearch: () -> Unit, onCreateNew: () -> Unit,
    onOpenCommandPalette: () -> Unit = {},
    onPaste: () -> Unit, onToggleHidden: () -> Unit, onSortChange: (SortField, SortOrder) -> Unit,
    onFolderIconScaleChange: (Float) -> Unit = {},
    showOrganizeFolder: Boolean = false,
    onOrganizeFolder: () -> Unit = {},
    onBookmarkCurrent: () -> Unit, onRefresh: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val tvFocusController = LocalTvFocusController.current
    var showOverflow by remember { mutableStateOf(false) }
    var showEditMenu by remember { mutableStateOf(false) }
    var showSelectionOverflow by remember { mutableStateOf(false) }
    var focusedKey by remember { mutableStateOf<String?>(null) }

    val btnSize = if (isTv) 44.dp else 34.dp
    val navBtnSize = if (isTv) 44.dp else 32.dp
    val btnShape = RoundedCornerShape(10.dp)

    if (selectedItems.isNotEmpty()) {
        val selIconSize = 19.dp.tvScaled(isTv)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(finderColors.selectionTint)
                .onPreviewKeyEvent { keyEvent ->
                    if (isTv && keyEvent.type == KeyEventType.KeyDown && tvFocusController != null) {
                        when (keyEvent.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_DOWN -> tvFocusController.requestAreaFocus(TvFocusArea.CONTENT)
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (focusedKey == "tb_sel_close") {
                                    tvFocusController.requestAreaFocus(TvFocusArea.SIDEBAR)
                                } else false
                            }
                            else -> false
                        }
                    } else false
                }
                .padding(horizontal = if (isTv) 16.dp else 10.dp, vertical = if (isTv) 10.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 4.dp)
        ) {
            IconButton(
                onClick = onClearSelection,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_close")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_close" }
            ) {
                Icon(Icons.Outlined.Close, "Clear selection", modifier = Modifier.size(selIconSize))
            }

            Text(
                text = "${selectedItems.size} selected",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
            )

            IconButton(
                onClick = onSelectAll,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_all")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_all" }
            ) {
                Icon(Icons.Outlined.SelectAll, "Select all", modifier = Modifier.size(selIconSize))
            }

            IconButton(
                onClick = onInvertSelection,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_invert")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_invert" }
            ) {
                Icon(Icons.Outlined.Flip, "Invert selection", modifier = Modifier.size(selIconSize))
            }

            IconButton(
                onClick = onCopySelected,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_copy")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_copy" }
            ) {
                Icon(Icons.Outlined.ContentCopy, "Copy", modifier = Modifier.size(selIconSize))
            }

            IconButton(
                onClick = onCutSelected,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_cut")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_cut" }
            ) {
                Icon(Icons.Outlined.ContentCut, "Cut / Move", modifier = Modifier.size(selIconSize))
            }

            IconButton(
                onClick = onDeleteSelected,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_delete")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_delete" }
            ) {
                Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color(0xFFFF3B30), modifier = Modifier.size(selIconSize))
            }

            IconButton(
                onClick = { onShareSelected(selectedItems) },
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_share")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_share" }
            ) {
                Icon(Icons.Outlined.Share, "Share", modifier = Modifier.size(selIconSize))
            }

            IconButton(
                onClick = { onCompressSelected(selectedItems) },
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_compress")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_compress" }
            ) {
                Icon(Icons.Outlined.Archive, "Compress", modifier = Modifier.size(selIconSize))
            }

            Box {
                IconButton(
                    onClick = { showSelectionOverflow = true },
                    modifier = Modifier
                        .size(btnSize)
                        .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_sel_more")
                        .onFocusChanged { if (it.isFocused) focusedKey = "tb_sel_more" }
                ) {
                    Icon(Icons.Outlined.MoreHoriz, "More selection actions", modifier = Modifier.size(selIconSize))
                }
                DropdownMenu(
                    expanded = showSelectionOverflow,
                    onDismissRequest = { showSelectionOverflow = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Select All") },
                        leadingIcon = { Icon(Icons.Outlined.SelectAll, null) },
                        onClick = { showSelectionOverflow = false; onSelectAll() },
                        modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(6.dp))
                    )
                    DropdownMenuItem(
                        text = { Text("Invert Selection") },
                        leadingIcon = { Icon(Icons.Outlined.Flip, null) },
                        onClick = { showSelectionOverflow = false; onInvertSelection() },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    if (dualPaneEnabled) {
                        DropdownMenuItem(
                            text = { Text("Copy to Other Pane") },
                            leadingIcon = { Icon(Icons.Outlined.SwapHoriz, null) },
                            onClick = { showSelectionOverflow = false; onCopyToOtherPane() },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Other Pane") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                            onClick = { showSelectionOverflow = false; onMoveToOtherPane() },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    }
                    if (selectedItems.size == 1) {
                        val single = selectedItems.first()
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                            onClick = { showSelectionOverflow = false; onRenameSingle(single) },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                        DropdownMenuItem(
                            text = { Text("Quick Look") },
                            leadingIcon = { Icon(Icons.Outlined.RemoveRedEye, null) },
                            onClick = { showSelectionOverflow = false; onQuickLookSingle(single) },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                        if (!single.isDirectory) {
                            DropdownMenuItem(
                                text = { Text("Open With...") },
                                leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) },
                                onClick = { showSelectionOverflow = false; onOpenWithSingle(single) },
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Get Info / Checksums") },
                            leadingIcon = { Icon(Icons.Outlined.Info, null) },
                            onClick = { showSelectionOverflow = false; onPropertiesSingle(single) },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Batch Rename...") },
                            leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                            onClick = { showSelectionOverflow = false; onBatchRenameSelected(selectedItems) },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Send via Wi-Fi Share") },
                        leadingIcon = { Icon(Icons.Outlined.WifiTethering, null) },
                        onClick = { showSelectionOverflow = false; onWifiShareSelected(selectedItems) },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    DropdownMenuItem(
                        text = { Text("Clear Selection") },
                        leadingIcon = { Icon(Icons.Outlined.Close, null) },
                        onClick = { showSelectionOverflow = false; onClearSelection() },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                    )
                }
            }
        }
        return
    }

    val leftmostKey = when {
        showMenuButton -> "tb_menu"
        canGoBack -> "tb_back"
        canGoForward -> "tb_forward"
        else -> "tb_edit"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(finderColors.chromeSurface)
            .onPreviewKeyEvent { keyEvent ->
                if (isTv && keyEvent.type == KeyEventType.KeyDown && tvFocusController != null) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> tvFocusController.requestAreaFocus(TvFocusArea.CONTENT)
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (focusedKey == leftmostKey) {
                                tvFocusController.requestAreaFocus(TvFocusArea.SIDEBAR)
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .padding(horizontal = if (isTv) 16.dp else 10.dp, vertical = if (isTv) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 4.dp)
    ) {
        if (showMenuButton) {
            IconButton(
                onClick = onToggleSidebar,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_menu")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_menu" }
            ) { Icon(Icons.Outlined.Menu, "Sidebar", modifier = Modifier.size(20.dp.tvScaled(isTv))) }
        } else if (!isTv) {
            MacTrafficLights(onExpand = onToggleDualPane, modifier = Modifier.padding(end = 6.dp))
        }

        IconButton(
            onClick = onBack,
            enabled = canGoBack,
            modifier = Modifier
                .size(navBtnSize)
                .then(if (canGoBack) Modifier.tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_back") else Modifier)
                .onFocusChanged { if (it.isFocused) focusedKey = "tb_back" }
        ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", modifier = Modifier.size(18.dp.tvScaled(isTv))) }

        IconButton(
            onClick = onForward,
            enabled = canGoForward,
            modifier = Modifier
                .size(navBtnSize)
                .then(if (canGoForward) Modifier.tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_forward") else Modifier)
                .onFocusChanged { if (it.isFocused) focusedKey = "tb_forward" }
        ) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Forward", modifier = Modifier.size(18.dp.tvScaled(isTv))) }

        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
        )

        if (!showMenuButton) {
            Box {
                TextButton(
                    onClick = { showEditMenu = true },
                    modifier = Modifier
                        .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_edit")
                        .onFocusChanged { if (it.isFocused) focusedKey = "tb_edit" }
                ) {
                    Text("Edit", fontWeight = FontWeight.Medium)
                }
                DropdownMenu(expanded = showEditMenu, onDismissRequest = { showEditMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (undoState.undoLabel != null) "Undo ${undoState.undoLabel}" else "Undo") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Undo, null) },
                        trailingIcon = { Text("Ctrl+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                        enabled = undoState.canUndo,
                        onClick = { showEditMenu = false; onUndo() },
                        modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(6.dp))
                    )
                    DropdownMenuItem(
                        text = { Text(if (undoState.redoLabel != null) "Redo ${undoState.redoLabel}" else "Redo") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Redo, null) },
                        trailingIcon = { Text("Ctrl+Shift+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                        enabled = undoState.canRedo,
                        onClick = { showEditMenu = false; onRedo() },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                    )
                    if (hasClipboard) {
                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                        DropdownMenuItem(
                            text = { Text("Paste") },
                            leadingIcon = { Icon(Icons.Outlined.ContentPaste, null) },
                            onClick = { showEditMenu = false; onPaste() },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
        }

        SegmentedViewControl(
            selected = viewMode,
            isTv = isTv,
            onSelect = onViewModeChange,
            onFocusKey = { focusedKey = it }
        )
        Spacer(Modifier.width(if (isTv) 6.dp else 4.dp))
        IconButton(
            onClick = onToggleDualPane,
            modifier = Modifier
                .size(btnSize)
                .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_dual")
                .onFocusChanged { if (it.isFocused) focusedKey = "tb_dual" }
        ) {
            Icon(
                Icons.Outlined.Splitscreen,
                if (isTv) "Toggle Dual Pane (Y)" else "Toggle Dual Pane",
                tint = if (dualPaneEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(19.dp.tvScaled(isTv))
            )
        }
        IconButton(
            onClick = onOpenCommandPalette,
            modifier = Modifier
                .size(btnSize)
                .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_palette")
                .onFocusChanged { if (it.isFocused) focusedKey = "tb_palette" }
        ) {
            Icon(
                Icons.Outlined.Bolt,
                if (isTv) "Command Palette (Search)" else "Command Palette (Ctrl+K)",
                modifier = Modifier.size(19.dp.tvScaled(isTv))
            )
        }
        IconButton(
            onClick = onOpenSearch,
            modifier = Modifier
                .size(btnSize)
                .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_search")
                .onFocusChanged { if (it.isFocused) focusedKey = "tb_search" }
        ) { Icon(Icons.Outlined.Search, "Search", modifier = Modifier.size(19.dp.tvScaled(isTv))) }

        if (hasClipboard) {
            IconButton(
                onClick = onPaste,
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_paste")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_paste" }
            ) { Icon(Icons.Outlined.ContentPaste, "Paste", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp.tvScaled(isTv))) }
        }
        IconButton(
            onClick = onCreateNew,
            modifier = Modifier
                .size(btnSize)
                .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_new")
                .onFocusChanged { if (it.isFocused) focusedKey = "tb_new" }
        ) { Icon(Icons.Outlined.Add, "New", modifier = Modifier.size(20.dp.tvScaled(isTv))) }

        Box {
            IconButton(
                onClick = { showOverflow = true },
                modifier = Modifier
                    .size(btnSize)
                    .tvFocusRing(btnShape, area = TvFocusArea.TOOLBAR, focusKey = "tb_more")
                    .onFocusChanged { if (it.isFocused) focusedKey = "tb_more" }
            ) { Icon(Icons.Outlined.MoreVert, "More", modifier = Modifier.size(19.dp.tvScaled(isTv))) }
            DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                Text(
                    text = "Edit",
                    style = MaterialTheme.typography.labelSmall,
                    color = finderColors.secondaryText,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
                DropdownMenuItem(
                    text = { Text(if (undoState.undoLabel != null) "Undo ${undoState.undoLabel}" else "Undo") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Undo, null) },
                    trailingIcon = { Text("Ctrl+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                    enabled = undoState.canUndo,
                    onClick = { showOverflow = false; onUndo() },
                    modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                )
                DropdownMenuItem(
                    text = { Text(if (undoState.redoLabel != null) "Redo ${undoState.redoLabel}" else "Redo") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Redo, null) },
                    trailingIcon = { Text("Ctrl+Shift+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                    enabled = undoState.canRedo,
                    onClick = { showOverflow = false; onRedo() },
                    modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                )
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                DropdownMenuItem(
                    text = { Text(if (showHiddenFiles) "Hide Hidden Files" else "Show Hidden Files") },
                    leadingIcon = { Icon(if (showHiddenFiles) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null) },
                    onClick = { showOverflow = false; onToggleHidden() },
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(6.dp))
                )
                if (showOrganizeFolder) {
                    DropdownMenuItem(
                        text = { Text("Organize this folder") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                        onClick = { showOverflow = false; onOrganizeFolder() },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                    )
                }
                DropdownMenuItem(
                    text = { Text("Bookmark This Folder") },
                    onClick = { showOverflow = false; onBookmarkCurrent() },
                    modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                )
                DropdownMenuItem(
                    text = { Text("Refresh") },
                    onClick = { showOverflow = false; onRefresh() },
                    modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                )
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                Text(
                    text = "Folder Size (${(folderIconScale * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelSmall,
                    color = finderColors.secondaryText,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("S" to 0.75f, "M" to 1.0f, "L" to 1.35f, "XL" to 1.7f).forEach { (label, preset) ->
                        val active = kotlin.math.abs(folderIconScale - preset) < 0.1f
                        TextButton(
                            onClick = { onFolderIconScaleChange(preset) },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                        ) {
                            Text(
                                label,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                SortField.entries.forEach { field ->
                    val active = field == sortField
                    val arrow = if (active) (if (sortOrder == SortOrder.ASCENDING) " ↑" else " ↓") else ""
                    DropdownMenuItem(
                        text = { Text("Sort by ${field.label}$arrow", fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal) },
                        onClick = { showOverflow = false; onSortChange(field, if (active && sortOrder == SortOrder.ASCENDING) SortOrder.DESCENDING else SortOrder.ASCENDING) },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedViewControl(
    selected: ViewMode,
    isTv: Boolean,
    onSelect: (ViewMode) -> Unit,
    onFocusKey: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .height(if (isTv) 42.dp else 30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.background)
            .border(0.5.dp, LocalFinderColors.current.hairline, RoundedCornerShape(8.dp))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SegmentButton(Icons.Outlined.GridView, "Icons", selected == ViewMode.ICONS, isTv, "tb_vm_icons", onFocusKey) { onSelect(ViewMode.ICONS) }
        SegmentButton(Icons.AutoMirrored.Outlined.ViewList, "List", selected == ViewMode.LIST, isTv, "tb_vm_list", onFocusKey) { onSelect(ViewMode.LIST) }
        SegmentButton(Icons.Outlined.ViewColumn, "Columns", selected == ViewMode.COLUMNS, isTv, "tb_vm_cols", onFocusKey) { onSelect(ViewMode.COLUMNS) }
    }
}

@Composable
private fun SegmentButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    isTv: Boolean,
    focusKey: String,
    onFocusKey: (String) -> Unit,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
            .tvFocusRing(shape = shape, area = TvFocusArea.TOOLBAR, focusKey = focusKey)
            .onFocusChanged { if (it.isFocused) onFocusKey(focusKey) }
            .clickable(onClick = onClick)
            .padding(horizontal = if (isTv) 10.dp else 7.dp, vertical = if (isTv) 6.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            label,
            tint = if (selected) MaterialTheme.colorScheme.primary else LocalFinderColors.current.secondaryText,
            modifier = Modifier.size(16.dp.tvScaled(isTv))
        )
    }
}
