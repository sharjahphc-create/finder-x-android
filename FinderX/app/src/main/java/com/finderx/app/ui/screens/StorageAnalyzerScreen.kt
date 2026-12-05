package com.finderx.app.ui.screens

import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finderx.app.data.local.FileSystemCore
import com.finderx.app.data.local.StorageAnalyzer
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.StorageVolumeInfo
import com.finderx.app.data.model.VolumeType
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.CleanupSuggestionKind
import com.finderx.app.data.tools.FolderPickerLogic
import com.finderx.app.data.tools.StorageMapColorMode
import com.finderx.app.data.tools.StorageMapEngine
import com.finderx.app.data.tools.StorageMapItemRef
import com.finderx.app.data.tools.StorageMapNode
import com.finderx.app.data.tools.StorageMapScanSnapshot
import com.finderx.app.data.tools.StorageMapViewMode
import com.finderx.app.data.tools.SunburstArc
import com.finderx.app.data.tools.TreemapRect
import com.finderx.app.ui.components.FolderPickerDialog
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

private data class VolumeCapacity(val totalBytes: Long, val usedBytes: Long, val freeBytes: Long)

private data class MapActionTarget(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StorageAnalyzerScreen(
    analyzer: StorageAnalyzer,
    rootPath: String,
    volumes: List<StorageVolumeInfo> = emptyList(),
    initialPath: String? = null,
    onOpenFile: (FileItem) -> Unit,
    onRevealInFiles: (String) -> Unit = {},
    onShareFiles: (List<FileItem>) -> Unit = {},
    onDeleteToRecycleBin: (List<String>, () -> Unit) -> Unit = { _, done -> done() },
    onShowMessage: (String) -> Unit = {}
) {
    // Keep analyzer parameter referenced cleanly for API compatibility with existing callers
    remember(analyzer) { analyzer }

    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()

    val startRoot = remember(initialPath, rootPath) {
        val candidate = initialPath?.takeIf { it.isNotBlank() && File(it).isDirectory }
        FolderPickerLogic.normalizePath(candidate ?: rootPath)
    }

    var selectedRootPath by remember(startRoot) { mutableStateOf(startRoot) }
    var snapshot by remember { mutableStateOf<StorageMapScanSnapshot?>(null) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var drillPathStack by remember { mutableStateOf<List<String>>(listOf(startRoot)) }

    var viewMode by remember { mutableStateOf(StorageMapViewMode.TREEMAP) }
    var colorMode by remember { mutableStateOf(StorageMapColorMode.FILE_TYPE) }
    var showCleanupPanel by remember { mutableStateOf(false) }
    var selectedCleanupKind by remember { mutableStateOf(CleanupSuggestionKind.LARGEST_FILES) }
    var selectedCleanupPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showFolderPicker by remember { mutableStateOf(false) }

    var actionMenuTarget by remember { mutableStateOf<MapActionTarget?>(null) }
    var otherExpandNode by remember { mutableStateOf<StorageMapNode?>(null) }
    var pendingDeleteTargets by remember { mutableStateOf<List<MapActionTarget>>(emptyList()) }

    // Treemap zoom/pan state (reset whenever root or drill level changes)
    var treemapZoom by remember { mutableFloatStateOf(1f) }
    var treemapPan by remember { mutableStateOf(Offset.Zero) }

    val capacity = remember(selectedRootPath) {
        runCatching {
            val stat = StatFs(selectedRootPath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            VolumeCapacity(total, (total - free).coerceAtLeast(0L), free)
        }.getOrNull()
    }

    fun startScan(path: String, forceRescan: Boolean) {
        scanJob?.cancel()
        val normPath = FolderPickerLogic.normalizePath(path)
        selectedRootPath = normPath
        drillPathStack = listOf(normPath)
        treemapZoom = 1f
        treemapPan = Offset.Zero
        selectedCleanupPaths = emptySet()

        if (!forceRescan) {
            val cached = StorageMapEngine.getCachedSnapshot(normPath)
            if (cached != null) {
                snapshot = cached
                return
            }
        } else {
            StorageMapEngine.invalidateCache(normPath)
        }

        scanJob = scope.launch {
            val finalSnap = StorageMapEngine.scanDirectory(
                rootDir = File(normPath),
                isCancelled = { !isActive },
                onProgress = { partial ->
                    if (isActive) snapshot = partial
                }
            )
            snapshot = finalSnap
        }
    }

    LaunchedEffect(startRoot) {
        startScan(startRoot, forceRescan = false)
    }

    DisposableEffect(Unit) {
        onDispose { scanJob?.cancel() }
    }

    // Resolve the currently drilled node from the snapshot tree
    val currentNode: StorageMapNode? = remember(snapshot, drillPathStack) {
        val root = snapshot?.rootNode ?: return@remember null
        var node = root
        for (i in 1 until drillPathStack.size) {
            val nextPath = drillPathStack[i]
            val found = node.children.firstOrNull { it.path == nextPath }
            if (found != null) {
                node = found
            } else {
                break
            }
        }
        node
    }

    val effectiveDrillStack = remember(snapshot, drillPathStack) {
        val root = snapshot?.rootNode ?: return@remember listOf(selectedRootPath)
        val valid = mutableListOf(root.path)
        var node = root
        for (i in 1 until drillPathStack.size) {
            val nextPath = drillPathStack[i]
            val found = node.children.firstOrNull { it.path == nextPath } ?: break
            valid += found.path
            node = found
        }
        valid
    }

    fun navigateUp() {
        if (effectiveDrillStack.size > 1) {
            drillPathStack = effectiveDrillStack.dropLast(1)
            treemapZoom = 1f
            treemapPan = Offset.Zero
        }
    }

    fun drillInto(node: StorageMapNode) {
        when {
            node.isOtherAggregate -> otherExpandNode = node
            node.isDirectory -> {
                if (node.children.isEmpty()) {
                    // Rescan this deeper folder as a fresh root if tree depth was compacted
                    startScan(node.path, forceRescan = false)
                } else {
                    drillPathStack = effectiveDrillStack + node.path
                    treemapZoom = 1f
                    treemapPan = Offset.Zero
                }
            }
            else -> {
                val f = File(node.path)
                if (f.exists()) {
                    onOpenFile(FileSystemCore.toFileItem(f))
                } else {
                    onShowMessage("File no longer exists")
                }
            }
        }
    }

    BackHandler(enabled = effectiveDrillStack.size > 1 || showCleanupPanel) {
        if (showCleanupPanel) {
            showCleanupPanel = false
        } else {
            navigateUp()
        }
    }

    val isScanning = snapshot?.isScanning == true
    val isEstimated = snapshot?.isEstimated == true
    val nowMs = remember(snapshot?.completedAtMs) { System.currentTimeMillis() }

    val mergedDisplayChildren = remember(currentNode) {
        val node = currentNode ?: return@remember emptyList()
        StorageMapEngine.mergeSmallChildren(
            children = node.children,
            parentPath = node.path,
            minFraction = 0.018,
            maxVisibleItems = 14
        )
    }

    val localVolumes = remember(volumes, rootPath) {
        val eligible = volumes.filter {
            it.type == VolumeType.INTERNAL || it.type == VolumeType.SD_CARD || it.type == VolumeType.USB_OTG
        }
        if (eligible.isNotEmpty()) {
            eligible.map { it.label to it.path }
        } else {
            listOf("Internal" to rootPath)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Controls
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Visual Storage Map", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = if (isEstimated) "Scanning in background — sizes are estimated" else "Interactive treemap & sunburst breakdown",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showFolderPicker = true },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(10.dp), area = TvFocusArea.CONTENT, focusKey = "smap_pick_folder")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Folder")
                        }
                        if (isScanning) {
                            OutlinedButton(
                                onClick = { scanJob?.cancel() },
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(10.dp), area = TvFocusArea.CONTENT, focusKey = "smap_cancel_scan")
                            ) {
                                Icon(Icons.Outlined.Close, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel")
                            }
                        } else {
                            Button(
                                onClick = { startScan(selectedRootPath, forceRescan = true) },
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(10.dp), area = TvFocusArea.CONTENT, focusKey = "smap_rescan")
                            ) {
                                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rescan")
                            }
                        }
                    }
                }
            }

            // Volume & Quick Folder Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    localVolumes.forEach { (label, path) ->
                        val norm = FolderPickerLogic.normalizePath(path)
                        val selected = selectedRootPath == norm
                        FilterChip(
                            selected = selected,
                            onClick = { startScan(norm, forceRescan = false) },
                            label = { Text(label) },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_vol_$norm")
                        )
                    }
                    val downloadsDir = File(rootPath, "Download")
                    if (downloadsDir.isDirectory) {
                        val normDl = FolderPickerLogic.normalizePath(downloadsDir.absolutePath)
                        FilterChip(
                            selected = selectedRootPath == normDl,
                            onClick = { startScan(normDl, forceRescan = false) },
                            label = { Text("Downloads") },
                            modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_vol_dl")
                        )
                    }
                    FilterChip(
                        selected = showCleanupPanel,
                        onClick = { showCleanupPanel = !showCleanupPanel },
                        leadingIcon = { Icon(Icons.Outlined.AutoDelete, null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Free Up Space") },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_cleanup_toggle")
                    )
                }
            }

            // Capacity bar + View/Color toggles
            item {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        capacity?.let { cap ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Volume Used: ${formatFileSize(cap.usedBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Free: ${formatFileSize(cap.freeBytes)} / ${formatFileSize(cap.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = finderColors.secondaryText
                                )
                            }
                            val frac = if (cap.totalBytes > 0L) (cap.usedBytes.toFloat() / cap.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                            )
                        }

                        if (isScanning) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Scanned ${snapshot?.totalScannedFiles ?: 0} files (${formatFileSize(snapshot?.totalScannedBytes ?: 0L)}, estimated)...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // Segmented View Mode & Color Mode Switches
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = viewMode == StorageMapViewMode.TREEMAP,
                                    onClick = { viewMode = StorageMapViewMode.TREEMAP },
                                    leadingIcon = { Icon(Icons.Outlined.GridView, null, modifier = Modifier.size(16.dp)) },
                                    label = { Text("Treemap") },
                                    modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_mode_tree")
                                )
                                FilterChip(
                                    selected = viewMode == StorageMapViewMode.SUNBURST,
                                    onClick = { viewMode = StorageMapViewMode.SUNBURST },
                                    leadingIcon = { Icon(Icons.Outlined.DonutLarge, null, modifier = Modifier.size(16.dp)) },
                                    label = { Text("Sunburst") },
                                    modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_mode_sun")
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = colorMode == StorageMapColorMode.FILE_TYPE,
                                    onClick = { colorMode = StorageMapColorMode.FILE_TYPE },
                                    label = { Text("By Type") },
                                    modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_col_type")
                                )
                                FilterChip(
                                    selected = colorMode == StorageMapColorMode.AGE,
                                    onClick = { colorMode = StorageMapColorMode.AGE },
                                    label = { Text("By Age") },
                                    modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_col_age")
                                )
                            }
                        }

                        ColorLegendBar(colorMode = colorMode)
                    }
                }
            }

            // Free Up Space Suggestions Panel (Select-only!)
            if (showCleanupPanel && snapshot != null) {
                val snap = snapshot!!
                val activeSuggestions = when (selectedCleanupKind) {
                    CleanupSuggestionKind.LARGEST_FILES -> snap.largestFiles
                    CleanupSuggestionKind.OLD_LARGE_FILES -> snap.oldLargeFiles
                    CleanupSuggestionKind.CACHES -> snap.cacheItems
                }
                item {
                    FreeUpSpaceCard(
                        selectedKind = selectedCleanupKind,
                        items = activeSuggestions,
                        selectedPaths = selectedCleanupPaths,
                        isTv = isTv,
                        onSelectKind = { selectedCleanupKind = it },
                        onToggleSelectPath = { path ->
                            selectedCleanupPaths = if (path in selectedCleanupPaths) {
                                selectedCleanupPaths - path
                            } else {
                                selectedCleanupPaths + path
                            }
                        },
                        onSelectAllInKind = {
                            selectedCleanupPaths = selectedCleanupPaths + activeSuggestions.map { it.path }
                        },
                        onClearSelection = { selectedCleanupPaths = emptySet() },
                        onOpenItem = { ref ->
                            if (ref.isDirectory) {
                                onRevealInFiles(ref.path)
                            } else {
                                val f = File(ref.path)
                                if (f.exists()) onOpenFile(FileSystemCore.toFileItem(f))
                            }
                        }
                    )
                }
            }

            // Breadcrumb Trail + Interactive Canvas
            currentNode?.let { activeNode ->
                val rootTotal = snapshot?.rootNode?.sizeBytes?.coerceAtLeast(1L) ?: 1L
                val pctOfRoot = ((activeNode.sizeBytes.toDouble() / rootTotal.toDouble()) * 100.0).coerceIn(0.0, 100.0)
                val sizeTag = if (isEstimated) "${formatFileSize(activeNode.sizeBytes)} (estimated)" else formatFileSize(activeNode.sizeBytes)

                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Breadcrumb Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                effectiveDrillStack.forEachIndexed { idx, path ->
                                    val isLast = idx == effectiveDrillStack.lastIndex
                                    val label = if (idx == 0) {
                                        File(path).name.ifBlank { path }
                                    } else {
                                        File(path).name
                                    }
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .tvFocusRing(RoundedCornerShape(6.dp), area = TvFocusArea.CONTENT, focusKey = "smap_bc_$idx")
                                            .clickable(enabled = !isLast) {
                                                drillPathStack = effectiveDrillStack.take(idx + 1)
                                                treemapZoom = 1f
                                                treemapPan = Offset.Zero
                                            }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                    if (!isLast) {
                                        Icon(
                                            Icons.Outlined.ChevronRight,
                                            null,
                                            tint = finderColors.secondaryText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$sizeTag • ${String.format(Locale.US, "%.1f%%", pctOfRoot)} of root • ${activeNode.fileCount} files",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = finderColors.secondaryText
                                )
                                if (viewMode == StorageMapViewMode.TREEMAP) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                treemapZoom = (treemapZoom - 0.5f).coerceAtLeast(1f)
                                                if (treemapZoom <= 1f) treemapPan = Offset.Zero
                                            },
                                            modifier = Modifier.size(28.dp).tvFocusRing(RoundedCornerShape(6.dp))
                                        ) {
                                            Icon(Icons.Outlined.Remove, "Zoom out", modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = String.format(Locale.US, "%.1fx", treemapZoom),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = finderColors.secondaryText
                                        )
                                        IconButton(
                                            onClick = { treemapZoom = (treemapZoom + 0.5f).coerceAtMost(4f) },
                                            modifier = Modifier.size(28.dp).tvFocusRing(RoundedCornerShape(6.dp))
                                        ) {
                                            Icon(Icons.Outlined.Add, "Zoom in", modifier = Modifier.size(16.dp))
                                        }
                                        if (treemapZoom > 1f || treemapPan != Offset.Zero) {
                                            IconButton(
                                                onClick = { treemapZoom = 1f; treemapPan = Offset.Zero },
                                                modifier = Modifier.size(28.dp).tvFocusRing(RoundedCornerShape(6.dp))
                                            ) {
                                                Icon(Icons.Outlined.RestartAlt, "Reset zoom", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            // Canvas Visualization
                            if (mergedDisplayChildren.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(finderColors.chromeSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isScanning) "Scanning folder..." else "No sized items in this folder",
                                        color = finderColors.secondaryText
                                    )
                                }
                            } else if (viewMode == StorageMapViewMode.TREEMAP) {
                                ZoomableTreemapCanvas(
                                    nodes = mergedDisplayChildren,
                                    colorMode = colorMode,
                                    nowMs = nowMs,
                                    isEstimated = isEstimated,
                                    zoom = treemapZoom,
                                    pan = treemapPan,
                                    onTransform = { newZoom, newPan ->
                                        treemapZoom = newZoom
                                        treemapPan = newPan
                                    },
                                    onTapNode = { drillInto(it) },
                                    onLongPressNode = { node ->
                                        if (node.isOtherAggregate) {
                                            otherExpandNode = node
                                        } else {
                                            actionMenuTarget = MapActionTarget(
                                                path = node.path,
                                                name = node.name,
                                                isDirectory = node.isDirectory,
                                                sizeBytes = node.sizeBytes
                                            )
                                        }
                                    }
                                )
                            } else {
                                SunburstCanvas(
                                    rootNode = activeNode,
                                    canGoUp = effectiveDrillStack.size > 1,
                                    colorMode = colorMode,
                                    nowMs = nowMs,
                                    isEstimated = isEstimated,
                                    onGoUp = { navigateUp() },
                                    onTapNode = { drillInto(it) },
                                    onLongPressNode = { node ->
                                        if (node.isOtherAggregate) {
                                            otherExpandNode = node
                                        } else {
                                            actionMenuTarget = MapActionTarget(
                                                path = node.path,
                                                name = node.name,
                                                isDirectory = node.isDirectory,
                                                sizeBytes = node.sizeBytes
                                            )
                                        }
                                    }
                                )
                            }

                            Text(
                                text = "Tap a block to drill in • Long-press for Open, Reveal, Delete, or Share",
                                style = MaterialTheme.typography.labelSmall,
                                color = finderColors.secondaryText
                            )
                        }
                    }
                }

                // Biggest-first Breakdown List (also full TV D-pad accessible)
                item {
                    Text(
                        text = "Items in ${activeNode.name} (largest first)",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                val parentBytes = activeNode.sizeBytes.coerceAtLeast(1L)
                items(mergedDisplayChildren, key = { it.path }) { child ->
                    val pct = (child.sizeBytes.toDouble() / parentBytes.toDouble()) * 100.0
                    val dotColor = Color(
                        if (colorMode == StorageMapColorMode.FILE_TYPE) {
                            StorageMapEngine.colorHexForFileType(
                                category = child.dominantCategory,
                                isDirectory = child.isDirectory,
                                isOtherAggregate = child.isOtherAggregate
                            )
                        } else {
                            StorageMapEngine.colorHexForAge(child.lastModifiedMs, nowMs)
                        }
                    )
                    var rowMenuExpanded by remember { mutableStateOf(false) }

                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .tvFocusRing(RoundedCornerShape(10.dp), area = TvFocusArea.CONTENT, focusKey = "smap_item_${child.path}")
                                .combinedClickable(
                                    onClick = { drillInto(child) },
                                    onLongClick = {
                                        if (child.isOtherAggregate) {
                                            otherExpandNode = child
                                        } else {
                                            rowMenuExpanded = true
                                        }
                                    }
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            if (child.isDirectory) {
                                Icon(
                                    Icons.Outlined.Folder,
                                    null,
                                    tint = dotColor,
                                    modifier = Modifier.size(22.dp.tvScaled(isTv))
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = child.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val detail = buildString {
                                    append(String.format(Locale.US, "%.1f%% of parent", pct))
                                    if (child.isDirectory) {
                                        append(" • ${child.fileCount} files")
                                    } else if (!child.isOtherAggregate && child.lastModifiedMs > 0L) {
                                        append(" • ${StorageMapEngine.ageBucketLabel(child.lastModifiedMs, nowMs)}")
                                    }
                                }
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = finderColors.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (isEstimated) "~${formatFileSize(child.sizeBytes)}" else formatFileSize(child.sizeBytes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (!child.isOtherAggregate) {
                                Box {
                                    IconButton(
                                        onClick = { rowMenuExpanded = true },
                                        modifier = Modifier.size(30.dp).tvFocusRing(RoundedCornerShape(8.dp))
                                    ) {
                                        Icon(Icons.Outlined.MoreVert, "Actions", modifier = Modifier.size(18.dp))
                                    }
                                    NodeActionDropdown(
                                        expanded = rowMenuExpanded,
                                        target = MapActionTarget(child.path, child.name, child.isDirectory, child.sizeBytes),
                                        onDismiss = { rowMenuExpanded = false },
                                        onOpen = {
                                            rowMenuExpanded = false
                                            drillInto(child)
                                        },
                                        onRevealInFiles = {
                                            rowMenuExpanded = false
                                            onRevealInFiles(child.path)
                                        },
                                        onDelete = {
                                            rowMenuExpanded = false
                                            pendingDeleteTargets = listOf(
                                                MapActionTarget(child.path, child.name, child.isDirectory, child.sizeBytes)
                                            )
                                        },
                                        onShare = {
                                            rowMenuExpanded = false
                                            val f = File(child.path)
                                            if (f.exists() && !f.isDirectory) {
                                                onShareFiles(listOf(FileSystemCore.toFileItem(f)))
                                            } else {
                                                onShowMessage("Only individual files can be shared")
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Selection Bar for Free Up Space (always requires confirmation before deleting)
        if (selectedCleanupPaths.isNotEmpty() && snapshot != null) {
            val allRefs = (snapshot!!.largestFiles + snapshot!!.oldLargeFiles + snapshot!!.cacheItems)
                .associateBy { it.path }
            val selectedRefs = selectedCleanupPaths.mapNotNull { allRefs[it] }
            val totalSelectedBytes = selectedRefs.sumOf { it.sizeBytes }

            HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(finderColors.chromeSurface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${selectedCleanupPaths.size} selected (${formatFileSize(totalSelectedBytes)})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Moves to Recycle Bin after confirmation",
                        style = MaterialTheme.typography.labelSmall,
                        color = finderColors.secondaryText
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { selectedCleanupPaths = emptySet() },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                    ) {
                        Text("Clear")
                    }
                    Button(
                        onClick = {
                            pendingDeleteTargets = selectedCleanupPaths.map { path ->
                                val ref = allRefs[path]
                                val f = File(path)
                                MapActionTarget(
                                    path = path,
                                    name = ref?.name ?: f.name,
                                    isDirectory = ref?.isDirectory ?: f.isDirectory,
                                    sizeBytes = ref?.sizeBytes ?: if (f.isFile) f.length() else 0L
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Recycle Bin")
                    }
                }
            }
        }
    }

    // Long-press action dialog from Treemap / Sunburst Canvas
    actionMenuTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionMenuTarget = null },
            title = { Text(target.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${formatFileSize(target.sizeBytes)} • ${FolderPickerLogic.ellipsizePathMiddle(target.path, 46)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = finderColors.secondaryText
                    )
                    Spacer(Modifier.height(6.dp))
                    CanvasActionOption(
                        label = if (target.isDirectory) "Open / Drill In" else "Open",
                        icon = Icons.Outlined.OpenInNew,
                        focusFirst = true,
                        onClick = {
                            actionMenuTarget = null
                            val found = currentNode?.children?.firstOrNull { it.path == target.path }
                            if (found != null) {
                                drillInto(found)
                            } else if (target.isDirectory) {
                                startScan(target.path, forceRescan = false)
                            } else {
                                val f = File(target.path)
                                if (f.exists()) onOpenFile(FileSystemCore.toFileItem(f))
                            }
                        }
                    )
                    CanvasActionOption(
                        label = "Reveal in Files",
                        icon = Icons.Outlined.FolderOpen,
                        onClick = {
                            actionMenuTarget = null
                            onRevealInFiles(target.path)
                        }
                    )
                    if (!target.isDirectory) {
                        CanvasActionOption(
                            label = "Share",
                            icon = Icons.Outlined.Share,
                            onClick = {
                                actionMenuTarget = null
                                val f = File(target.path)
                                if (f.exists()) onShareFiles(listOf(FileSystemCore.toFileItem(f)))
                            }
                        )
                    }
                    CanvasActionOption(
                        label = "Delete to Recycle Bin",
                        icon = Icons.Outlined.DeleteOutline,
                        tint = Color(0xFFFF3B30),
                        onClick = {
                            actionMenuTarget = null
                            pendingDeleteTargets = listOf(target)
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { actionMenuTarget = null },
                    modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                ) { Text("Close") }
            }
        )
    }

    // "Other (N items)" expansion dialog
    otherExpandNode?.let { otherNode ->
        AlertDialog(
            onDismissRequest = { otherExpandNode = null },
            title = { Text(otherNode.name) },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(otherNode.mergedPaths.take(60)) { path ->
                        val f = File(path)
                        val name = f.name.ifBlank { path }
                        val sizeText = if (f.isFile) formatFileSize(f.length()) else "Folder"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusRing(RoundedCornerShape(8.dp))
                                .clickable {
                                    otherExpandNode = null
                                    if (f.isDirectory) {
                                        startScan(path, forceRescan = false)
                                    } else if (f.exists()) {
                                        onOpenFile(FileSystemCore.toFileItem(f))
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(sizeText, style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { otherExpandNode = null },
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(8.dp))
                ) { Text("Close") }
            }
        )
    }

    // Mandatory Delete Confirmation Dialog (always moves to Recycle Bin)
    if (pendingDeleteTargets.isNotEmpty()) {
        val totalDelBytes = pendingDeleteTargets.sumOf { it.sizeBytes }
        val count = pendingDeleteTargets.size
        AlertDialog(
            onDismissRequest = { pendingDeleteTargets = emptyList() },
            title = { Text("Move to Recycle Bin?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val label = if (count == 1) {
                        "\"${pendingDeleteTargets.first().name}\""
                    } else {
                        "$count selected items"
                    }
                    Text("Move $label (${formatFileSize(totalDelBytes)}) to the Recycle Bin? You can undo or restore it later.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pathsToDelete = pendingDeleteTargets.map { it.path }
                        pendingDeleteTargets = emptyList()
                        selectedCleanupPaths = selectedCleanupPaths - pathsToDelete.toSet()
                        onDeleteToRecycleBin(pathsToDelete) {
                            StorageMapEngine.invalidateCache(selectedRootPath)
                            startScan(selectedRootPath, forceRescan = true)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                ) { Text("Move to Recycle Bin") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteTargets = emptyList() },
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(8.dp))
                ) { Text("Cancel") }
            }
        )
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = selectedRootPath,
            onDismiss = { showFolderPicker = false },
            onSelect = { picked ->
                showFolderPicker = false
                startScan(picked, forceRescan = false)
            }
        )
    }
}

@Composable
private fun ZoomableTreemapCanvas(
    nodes: List<StorageMapNode>,
    colorMode: StorageMapColorMode,
    nowMs: Long,
    isEstimated: Boolean,
    zoom: Float,
    pan: Offset,
    onTransform: (Float, Offset) -> Unit,
    onTapNode: (StorageMapNode) -> Unit,
    onLongPressNode: (StorageMapNode) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val rects: List<TreemapRect> = remember(nodes, canvasSize) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) {
            emptyList()
        } else {
            StorageMapEngine.layoutSquarifiedTreemap(
                nodes = nodes,
                width = canvasSize.width.toFloat(),
                height = canvasSize.height.toFloat()
            )
        }
    }

    fun hitTest(tap: Offset): StorageMapNode? {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return null
        val cx = canvasSize.width / 2f
        val cy = canvasSize.height / 2f
        val localX = ((tap.x - cx - pan.x) / zoom) + cx
        val localY = ((tap.y - cy - pan.y) / zoom) + cy
        return rects.firstOrNull { r ->
            localX >= r.left && localX <= r.right && localY >= r.top && localY <= r.bottom
        }?.node
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(276.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1C1C1E))
            .onSizeChanged { canvasSize = it }
            .pointerInput(zoom, pan, canvasSize) {
                detectTransformGestures { _, gesturePan, gestureZoom, _ ->
                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                    if (nextZoom <= 1.01f) {
                        onTransform(1f, Offset.Zero)
                    } else {
                        val maxX = (canvasSize.width * (nextZoom - 1f)) / 2f
                        val maxY = (canvasSize.height * (nextZoom - 1f)) / 2f
                        val nextPan = Offset(
                            x = (pan.x + gesturePan.x).coerceIn(-maxX, maxX),
                            y = (pan.y + gesturePan.y).coerceIn(-maxY, maxY)
                        )
                        onTransform(nextZoom, nextPan)
                    }
                }
            }
            .pointerInput(rects, zoom, pan, canvasSize) {
                detectTapGestures(
                    onTap = { offset -> hitTest(offset)?.let(onTapNode) },
                    onLongPress = { offset -> hitTest(offset)?.let(onLongPressNode) }
                )
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                }
        ) {
            val gap = 2.dp.toPx()
            val radius = 6.dp.toPx()
            val titleStyle = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            val subStyle = TextStyle(color = Color.White.copy(alpha = 0.88f), fontSize = 10.sp)

            for (rect in rects) {
                val insetL = rect.left + gap / 2f
                val insetT = rect.top + gap / 2f
                val insetW = (rect.width - gap).coerceAtLeast(1f)
                val insetH = (rect.height - gap).coerceAtLeast(1f)

                val fillHex = if (colorMode == StorageMapColorMode.FILE_TYPE) {
                    StorageMapEngine.colorHexForFileType(
                        category = rect.node.dominantCategory,
                        isDirectory = rect.node.isDirectory,
                        isOtherAggregate = rect.node.isOtherAggregate
                    )
                } else {
                    StorageMapEngine.colorHexForAge(rect.node.lastModifiedMs, nowMs)
                }
                val baseColor = Color(fillHex)

                drawRoundRect(
                    color = baseColor,
                    topLeft = Offset(insetL, insetT),
                    size = Size(insetW, insetH),
                    cornerRadius = CornerRadius(radius, radius)
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(insetL, insetT),
                    size = Size(insetW, insetH),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = 1.dp.toPx())
                )

                val pad = 6.dp.toPx()
                val availW = (insetW - pad * 2).toInt()
                val availH = (insetH - pad * 2).toInt()

                if (availW >= 46 && availH >= 20) {
                    val titleLayout = textMeasurer.measure(
                        text = rect.node.name,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = availW)
                    )
                    drawText(
                        textLayoutResult = titleLayout,
                        topLeft = Offset(insetL + pad, insetT + pad)
                    )

                    if (availH >= 38) {
                        val sizeStr = if (isEstimated) "~${formatFileSize(rect.node.sizeBytes)}" else formatFileSize(rect.node.sizeBytes)
                        val pctStr = String.format(Locale.US, "%.0f%%", rect.fractionOfParent * 100f)
                        val subLayout = textMeasurer.measure(
                            text = "$sizeStr • $pctStr",
                            style = subStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            constraints = Constraints(maxWidth = availW)
                        )
                        drawText(
                            textLayoutResult = subLayout,
                            topLeft = Offset(insetL + pad, insetT + pad + titleLayout.size.height + 2f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SunburstCanvas(
    rootNode: StorageMapNode,
    canGoUp: Boolean,
    colorMode: StorageMapColorMode,
    nowMs: Long,
    isEstimated: Boolean,
    onGoUp: () -> Unit,
    onTapNode: (StorageMapNode) -> Unit,
    onLongPressNode: (StorageMapNode) -> Unit
) {
    val finderColors = LocalFinderColors.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val arcs: List<SunburstArc> = remember(rootNode) { StorageMapEngine.layoutSunburst(rootNode, maxDepth = 2) }

    fun hitTestSunburst(tap: Offset): Pair<Boolean, StorageMapNode?> {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return false to null
        val cx = canvasSize.width / 2f
        val cy = canvasSize.height / 2f
        val maxR = min(cx, cy) * 0.92f
        val innerR = maxR * 0.36f
        val ring1Outer = maxR * 0.68f

        val dx = tap.x - cx
        val dy = tap.y - cy
        val dist = hypot(dx, dy)

        if (dist <= innerR) return true to null
        if (dist > maxR) return false to null

        val targetDepth = if (dist <= ring1Outer) 1 else 2
        var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        if (deg < -90f) deg += 360f

        val hit = arcs.firstOrNull { arc ->
            arc.depth == targetDepth && deg >= arc.startAngleDeg && deg <= (arc.startAngleDeg + arc.sweepAngleDeg)
        }
        return false to hit?.node
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(276.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(finderColors.chromeSurface)
            .onSizeChanged { canvasSize = it }
            .pointerInput(arcs, canvasSize, canGoUp) {
                detectTapGestures(
                    onTap = { offset ->
                        val (centerHit, node) = hitTestSunburst(offset)
                        if (centerHit && canGoUp) onGoUp()
                        else if (node != null) onTapNode(node)
                    },
                    onLongPress = { offset ->
                        val (_, node) = hitTestSunburst(offset)
                        if (node != null) onLongPressNode(node)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxR = min(cx, cy) * 0.92f
            val innerR = maxR * 0.36f
            val ring1Outer = maxR * 0.68f
            val ring1Width = ring1Outer - innerR
            val ring2Width = maxR - ring1Outer - 3.dp.toPx()

            for (arc in arcs) {
                val colorHex = if (colorMode == StorageMapColorMode.FILE_TYPE) {
                    StorageMapEngine.colorHexForFileType(
                        category = arc.node.dominantCategory,
                        isDirectory = arc.node.isDirectory,
                        isOtherAggregate = arc.node.isOtherAggregate
                    )
                } else {
                    StorageMapEngine.colorHexForAge(arc.node.lastModifiedMs, nowMs)
                }
                val baseColor = Color(colorHex).copy(alpha = if (arc.depth == 1) 0.95f else 0.72f)
                val midRadius = if (arc.depth == 1) {
                    innerR + ring1Width / 2f
                } else {
                    ring1Outer + 3.dp.toPx() + ring2Width / 2f
                }
                val strokeW = if (arc.depth == 1) ring1Width - 2.dp.toPx() else ring2Width - 2.dp.toPx()
                val topLeft = Offset(cx - midRadius, cy - midRadius)
                val arcSize = Size(midRadius * 2f, midRadius * 2f)
                val adjustedSweep = (arc.sweepAngleDeg - 0.8f).coerceAtLeast(0.5f)

                drawArc(
                    color = baseColor,
                    startAngle = arc.startAngleDeg,
                    sweepAngle = adjustedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW.coerceAtLeast(2f))
                )
            }
        }

        // Center Hub Text
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(
                text = rootNode.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isEstimated) "~${formatFileSize(rootNode.sizeBytes)}" else formatFileSize(rootNode.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            if (canGoUp) {
                Text(
                    text = "Tap to go up",
                    style = MaterialTheme.typography.labelSmall,
                    color = finderColors.secondaryText
                )
            }
        }
    }
}

@Composable
private fun ColorLegendBar(colorMode: StorageMapColorMode) {
    val finderColors = LocalFinderColors.current
    val legendItems = remember(colorMode) {
        if (colorMode == StorageMapColorMode.FILE_TYPE) {
            listOf(
                "Images" to 0xFF34C759L,
                "Videos" to 0xFFAF52DEL,
                "Audio" to 0xFFFF2D55L,
                "Docs" to 0xFF007AFFL,
                "PDF" to 0xFFFF3B30L,
                "Archives" to 0xFFFF9500L,
                "APKs" to 0xFF30B0C7L,
                "Other" to 0xFF636366L
            )
        } else {
            listOf(
                "< 7d" to 0xFF34C759L,
                "< 30d" to 0xFF30B0C7L,
                "< 90d" to 0xFF007AFFL,
                "< 1y" to 0xFFFF9500L,
                "1y+" to 0xFFFF3B30L
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        legendItems.forEach { (label, hex) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(hex)))
                Text(label, style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
            }
        }
    }
}

@Composable
private fun FreeUpSpaceCard(
    selectedKind: CleanupSuggestionKind,
    items: List<StorageMapItemRef>,
    selectedPaths: Set<String>,
    isTv: Boolean,
    onSelectKind: (CleanupSuggestionKind) -> Unit,
    onToggleSelectPath: (String) -> Unit,
    onSelectAllInKind: () -> Unit,
    onClearSelection: () -> Unit,
    onOpenItem: (StorageMapItemRef) -> Unit
) {
    val finderColors = LocalFinderColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Free Up Space Suggestions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Suggestions only select items. Nothing is deleted until you confirm.",
                        style = MaterialTheme.typography.labelSmall,
                        color = finderColors.secondaryText
                    )
                }
                if (items.isNotEmpty()) {
                    TextButton(
                        onClick = onSelectAllInKind,
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))
                    ) { Text("Select All") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CleanupSuggestionKind.entries.forEach { kind ->
                    FilterChip(
                        selected = kind == selectedKind,
                        onClick = { onSelectKind(kind) },
                        label = { Text(kind.title) },
                        modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_clean_${kind.name}")
                    )
                }
            }

            if (items.isEmpty()) {
                Text(
                    text = "No suggestions found for \"${selectedKind.title}\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.take(15).forEach { ref ->
                        val checked = ref.path in selectedPaths
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (checked) finderColors.selectionTint else Color.Transparent)
                                .tvFocusRing(RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "smap_sug_${ref.path}")
                                .clickable { onToggleSelectPath(ref.path) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleSelectPath(ref.path) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ref.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${ref.reason} • ${FolderPickerLogic.ellipsizePathMiddle(ref.path, 42)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = finderColors.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatFileSize(ref.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = { onOpenItem(ref) },
                                modifier = Modifier.size(if (isTv) 34.dp else 28.dp).tvFocusRing(RoundedCornerShape(6.dp))
                            ) {
                                Icon(Icons.Outlined.OpenInNew, "Inspect", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            if (selectedPaths.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClearSelection) { Text("Clear selection") }
                }
            }
        }
    }
}

@Composable
private fun NodeActionDropdown(
    expanded: Boolean,
    target: MapActionTarget,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRevealInFiles: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(if (target.isDirectory) "Open Folder" else "Open") },
            leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) },
            onClick = onOpen,
            modifier = Modifier.tvDialogInitialFocus().tvFocusRing(RoundedCornerShape(6.dp))
        )
        DropdownMenuItem(
            text = { Text("Reveal in Files") },
            leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
            onClick = onRevealInFiles,
            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
        )
        if (!target.isDirectory) {
            DropdownMenuItem(
                text = { Text("Share") },
                leadingIcon = { Icon(Icons.Outlined.Share, null) },
                onClick = onShare,
                modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
            )
        }
        DropdownMenuItem(
            text = { Text("Delete to Recycle Bin", color = Color(0xFFFF3B30)) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Color(0xFFFF3B30)) },
            onClick = onDelete,
            modifier = Modifier.tvFocusRing(RoundedCornerShape(6.dp))
        )
    }
}

@Composable
private fun CanvasActionOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    focusFirst: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (focusFirst) Modifier.tvDialogInitialFocus() else Modifier)
            .tvFocusRing(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}
