package com.finderx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MillerColumnData(val dirPath: String, val items: List<FileItem>, val selectedPath: String? = null)

@Composable
fun MillerColumnsView(
    rootPath: String,
    listDirectory: suspend (String) -> List<FileItem>,
    onOpenFile: (FileItem) -> Unit,
    onQuickLook: (FileItem) -> Unit,
    onNavigateToFolder: (String) -> Unit,
    folderIconScale: Float = 1.0f
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val effectiveScale = if (isTv) folderIconScale * TvDimensions.ICON_SCALE else folderIconScale
    var columns by remember(rootPath) { mutableStateOf<List<MillerColumnData>>(emptyList()) }
    var previewFile by remember(rootPath) { mutableStateOf<FileItem?>(null) }
    var loadRequest by remember(rootPath) { mutableStateOf<Pair<Int, String>?>(null) }

    LaunchedEffect(rootPath) {
        val rootItems = listDirectory(rootPath)
        columns = listOf(MillerColumnData(rootPath, rootItems, null))
        previewFile = null
    }

    LaunchedEffect(loadRequest) {
        val (colIdx, folderPath) = loadRequest ?: return@LaunchedEffect
        val children = listDirectory(folderPath)
        val trimmed = columns.take(colIdx + 1).toMutableList()
        trimmed[colIdx] = trimmed[colIdx].copy(selectedPath = folderPath)
        trimmed += MillerColumnData(folderPath, children, null)
        columns = trimmed
        previewFile = null
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(rememberScrollState())
    ) {
        val colWidthDp = (220f * effectiveScale.coerceIn(0.8f, 1.45f)).toInt().dp
        val rowIconDp = (22f * effectiveScale.coerceIn(0.65f, 2.0f)).toInt().coerceIn(16, 48).dp
        columns.forEachIndexed { colIndex, column ->
            LazyColumn(
                modifier = Modifier
                    .width(colWidthDp)
                    .fillMaxHeight()
                    .padding(vertical = 6.dp, horizontal = 4.dp)
            ) {
                items(column.items, key = { it.path }) { item ->
                    val isSelected = column.selectedPath == item.path
                    val shape = RoundedCornerShape(7.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (isSelected) finderColors.selectionTint else Color.Transparent)
                            .tvFocusRing(
                                shape = shape,
                                area = TvFocusArea.CONTENT,
                                focusKey = "col_${colIndex}_${item.path}"
                            )
                            .clickable {
                                if (item.isDirectory) {
                                    loadRequest = colIndex to item.path
                                } else {
                                    val trimmed = columns.take(colIndex + 1).toMutableList()
                                    trimmed[colIndex] = trimmed[colIndex].copy(selectedPath = item.path)
                                    columns = trimmed
                                    previewFile = item
                                }
                            }
                            .padding(horizontal = if (isTv) 10.dp else 8.dp, vertical = if (isTv) 10.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinderItemIcon(item = item, size = rowIconDp)
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (item.isDirectory) {
                            Icon(Icons.Outlined.ChevronRight, null, tint = finderColors.secondaryText, modifier = Modifier.size(16.dp.tvScaled(isTv)))
                        }
                    }
                }
            }
            VerticalDivider(thickness = 0.5.dp, color = finderColors.hairline)
        }

        // Finder-style rightmost inspector preview column
        previewFile?.let { file ->
            val fmt = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }
            Column(
                modifier = Modifier
                    .width(if (isTv) 280.dp else 240.dp)
                    .fillMaxHeight()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Spacer(Modifier.height(12.dp))
                FinderItemIcon(item = file, size = 72.dp.tvScaled(isTv))
                Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(file.category.displayName, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                Text("Size: ${formatFileSize(file.size)}", style = MaterialTheme.typography.bodySmall)
                Text("Modified: ${fmt.format(Date(file.lastModified))}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onOpenFile(file) },
                    modifier = Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(10.dp))
                ) { Text("Open") }
                Button(
                    onClick = { onQuickLook(file) },
                    modifier = Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(10.dp))
                ) { Text("Quick Look") }
                file.path.substringBeforeLast('/').takeIf { it.isNotBlank() }?.let { parent ->
                    TextButton(
                        onClick = { onNavigateToFolder(parent) },
                        modifier = Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(10.dp))
                    ) {
                        Text("Open Parent Folder")
                    }
                }
            }
        }
    }
}
