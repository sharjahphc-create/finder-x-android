package com.finderx.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.DuplicateGroup
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.JunkItem
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ToolsHubScreen(
    toolsEngine: FileToolsEngine,
    rootPath: String,
    onOpenFile: (FileItem) -> Unit,
    onMessage: (String) -> Unit,
    onOpenDownloadsByType: () -> Unit = {}
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Duplicates, 1 = Large Files, 2 = Junk Cleaner
    var isScanning by remember { mutableStateOf(false) }

    var duplicates by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var largeFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var junkItems by remember { mutableStateOf<List<JunkItem>>(emptyList()) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Power Tools", style = MaterialTheme.typography.headlineMedium)
        Text("Duplicate Finder, Large Files Scanner & Junk Cleaner", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
        Spacer(Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .tvFocusRing(
                    shape = RoundedCornerShape(12.dp),
                    area = TvFocusArea.CONTENT,
                    focusKey = "tools_tile_downloads_by_type",
                    scaleOnFocus = 1.01f
                )
                .clickable(onClick = onOpenDownloadsByType)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Downloads by type",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Browse files in your Download folder grouped into a read-only category tree",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = finderColors.secondaryText
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("Duplicates") },
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "tools_tab_dup")
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text("Large Files") },
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "tools_tab_large")
            )
            FilterChip(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                label = { Text("Junk Cleaner") },
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "tools_tab_junk")
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = !isScanning,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "tools_scan"),
                onClick = {
                    scope.launch {
                        isScanning = true
                        when (selectedTab) {
                            0 -> duplicates = toolsEngine.findDuplicates(rootPath)
                            1 -> largeFiles = toolsEngine.findLargeFiles(rootPath)
                            2 -> junkItems = toolsEngine.scanJunkFiles(rootPath)
                        }
                        isScanning = false
                    }
                }
            ) {
                Text(if (isScanning) "Scanning..." else "Run Scan")
            }

            if (selectedTab == 2 && junkItems.isNotEmpty() && !isScanning) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "tools_clean_all"),
                    onClick = {
                        scope.launch {
                            val (count, freed) = toolsEngine.cleanJunkItems(junkItems)
                            junkItems = emptyList()
                            onMessage("Cleaned $count items (${formatFileSize(freed)} freed)")
                        }
                    }
                ) { Text("Clean All (${formatFileSize(junkItems.sumOf { it.sizeBytes })})") }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (isScanning) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (selectedTab) {
                    0 -> {
                        if (duplicates.isEmpty()) {
                            item { Text("Tap Run Scan to find byte-identical files (SHA-256 verified).", color = finderColors.secondaryText) }
                        }
                        items(duplicates, key = { it.hash }) { group ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "${group.files.size} identical copies • ${formatFileSize(group.sizeBytes)} each (Reclaim ${formatFileSize(group.reclaimableBytes)})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    group.files.forEach { file ->
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { onOpenFile(file) }
                                                    .tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "dup_open_${file.path}")
                                                    .padding(4.dp)
                                            ) {
                                                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(file.path, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            IconButton(
                                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "dup_del_${file.path}"),
                                                onClick = {
                                                    if (File(file.path).delete()) {
                                                        duplicates = duplicates.mapNotNull { g ->
                                                            val left = g.files.filterNot { it.path == file.path }
                                                            if (left.size >= 2) g.copy(files = left) else null
                                                        }
                                                        onMessage("Deleted duplicate ${file.name}")
                                                    }
                                                }
                                            ) { Icon(Icons.Outlined.DeleteOutline, "Delete copy", tint = Color(0xFFFF3B30)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (largeFiles.isEmpty()) {
                            item { Text("Tap Run Scan to find files larger than 50 MB.", color = finderColors.secondaryText) }
                        }
                        items(largeFiles, key = { it.path }) { file ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onOpenFile(file) }
                                            .tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "large_open_${file.path}")
                                            .padding(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FinderItemIcon(item = file, size = 34.dp.tvScaled(isTv))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(file.path, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(formatFileSize(file.size), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(
                                        modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "large_del_${file.path}"),
                                        onClick = {
                                            if (File(file.path).delete()) {
                                                largeFiles = largeFiles.filterNot { it.path == file.path }
                                                onMessage("Deleted ${file.name}")
                                            }
                                        }
                                    ) { Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Color(0xFFFF3B30)) }
                                }
                            }
                        }
                    }
                    else -> {
                        if (junkItems.isEmpty()) {
                            item { Text("Tap Run Scan to locate temp files, caches, .thumbnails, and empty folders.", color = finderColors.secondaryText) }
                        }
                        items(junkItems, key = { it.path }) { item ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.reason} • ${item.path}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(formatFileSize(item.sizeBytes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
