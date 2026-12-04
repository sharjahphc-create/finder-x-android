package com.finderx.app.ui.components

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
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Splitscreen
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.local.UndoState
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import com.finderx.app.data.model.ViewMode
import com.finderx.app.ui.theme.LocalFinderColors

@Composable
fun FinderTopBar(
    title: String, showMenuButton: Boolean, canGoBack: Boolean, canGoForward: Boolean,
    viewMode: ViewMode, dualPaneEnabled: Boolean, showHiddenFiles: Boolean, hasClipboard: Boolean,
    sortField: SortField, sortOrder: SortOrder, folderIconScale: Float = 1.0f,
    undoState: UndoState = UndoState(),
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit, onForward: () -> Unit, onViewModeChange: (ViewMode) -> Unit,
    onToggleDualPane: () -> Unit, onOpenSearch: () -> Unit, onCreateNew: () -> Unit,
    onPaste: () -> Unit, onToggleHidden: () -> Unit, onSortChange: (SortField, SortOrder) -> Unit,
    onFolderIconScaleChange: (Float) -> Unit = {},
    onBookmarkCurrent: () -> Unit, onRefresh: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    var showOverflow by remember { mutableStateOf(false) }
    var showEditMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().background(finderColors.chromeSurface).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showMenuButton) {
            IconButton(onClick = onToggleSidebar, modifier = Modifier.size(34.dp)) { Icon(Icons.Outlined.Menu, "Sidebar", modifier = Modifier.size(20.dp)) }
        } else MacTrafficLights(onExpand = onToggleDualPane, modifier = Modifier.padding(end = 6.dp))

        IconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", modifier = Modifier.size(18.dp)) }
        IconButton(onClick = onForward, enabled = canGoForward, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Forward", modifier = Modifier.size(18.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))

        if (!showMenuButton) {
            Box {
                TextButton(onClick = { showEditMenu = true }) {
                    Text("Edit", fontWeight = FontWeight.Medium)
                }
                DropdownMenu(expanded = showEditMenu, onDismissRequest = { showEditMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (undoState.undoLabel != null) "Undo ${undoState.undoLabel}" else "Undo") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Undo, null) },
                        trailingIcon = { Text("Ctrl+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                        enabled = undoState.canUndo,
                        onClick = { showEditMenu = false; onUndo() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (undoState.redoLabel != null) "Redo ${undoState.redoLabel}" else "Redo") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Redo, null) },
                        trailingIcon = { Text("Ctrl+Shift+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                        enabled = undoState.canRedo,
                        onClick = { showEditMenu = false; onRedo() }
                    )
                    if (hasClipboard) {
                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                        DropdownMenuItem(
                            text = { Text("Paste") },
                            leadingIcon = { Icon(Icons.Outlined.ContentPaste, null) },
                            onClick = { showEditMenu = false; onPaste() }
                        )
                    }
                }
            }
        }

        SegmentedViewControl(viewMode, onViewModeChange)
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onToggleDualPane, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Outlined.Splitscreen, "Toggle Dual Pane", tint = if (dualPaneEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onOpenSearch, modifier = Modifier.size(34.dp)) { Icon(Icons.Outlined.Search, "Search", modifier = Modifier.size(19.dp)) }
        if (hasClipboard) IconButton(onClick = onPaste, modifier = Modifier.size(34.dp)) { Icon(Icons.Outlined.ContentPaste, "Paste", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
        IconButton(onClick = onCreateNew, modifier = Modifier.size(34.dp)) { Icon(Icons.Outlined.Add, "New", modifier = Modifier.size(20.dp)) }

        Box {
            IconButton(onClick = { showOverflow = true }, modifier = Modifier.size(34.dp)) { Icon(Icons.Outlined.MoreVert, "More", modifier = Modifier.size(19.dp)) }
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
                    onClick = { showOverflow = false; onUndo() }
                )
                DropdownMenuItem(
                    text = { Text(if (undoState.redoLabel != null) "Redo ${undoState.redoLabel}" else "Redo") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Redo, null) },
                    trailingIcon = { Text("Ctrl+Shift+Z", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText) },
                    enabled = undoState.canRedo,
                    onClick = { showOverflow = false; onRedo() }
                )
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                DropdownMenuItem(text = { Text(if (showHiddenFiles) "Hide Hidden Files" else "Show Hidden Files") }, leadingIcon = { Icon(if (showHiddenFiles) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null) }, onClick = { showOverflow = false; onToggleHidden() })
                DropdownMenuItem(text = { Text("Bookmark This Folder") }, onClick = { showOverflow = false; onBookmarkCurrent() })
                DropdownMenuItem(text = { Text("Refresh") }, onClick = { showOverflow = false; onRefresh() })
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
                        TextButton(onClick = { onFolderIconScaleChange(preset) }) {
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
                        onClick = { showOverflow = false; onSortChange(field, if (active && sortOrder == SortOrder.ASCENDING) SortOrder.DESCENDING else SortOrder.ASCENDING) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedViewControl(selected: ViewMode, onSelect: (ViewMode) -> Unit) {
    Row(
        modifier = Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.background)
            .border(0.5.dp, LocalFinderColors.current.hairline, RoundedCornerShape(8.dp)).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SegmentButton(Icons.Outlined.GridView, "Icons", selected == ViewMode.ICONS) { onSelect(ViewMode.ICONS) }
        SegmentButton(Icons.AutoMirrored.Outlined.ViewList, "List", selected == ViewMode.LIST) { onSelect(ViewMode.LIST) }
        SegmentButton(Icons.Outlined.ViewColumn, "Columns", selected == ViewMode.COLUMNS) { onSelect(ViewMode.COLUMNS) }
    }
}

@Composable
private fun SegmentButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 7.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = if (selected) MaterialTheme.colorScheme.primary else LocalFinderColors.current.secondaryText, modifier = Modifier.size(16.dp)) }
}
