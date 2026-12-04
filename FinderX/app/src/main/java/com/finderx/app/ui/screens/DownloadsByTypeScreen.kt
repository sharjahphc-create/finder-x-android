package com.finderx.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.DownloadGroup
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.DownloadGrouper
import com.finderx.app.data.tools.DownloadOrganizer
import com.finderx.app.data.tools.OrganizeDownloadsState
import com.finderx.app.data.tools.OrganizePlan
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.icons.OriginalFileGlyph
import com.finderx.app.ui.icons.OriginalFolderGlyph
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TOP_LEVEL_GROUPS = listOf(
    DownloadGroup.DOCUMENTS,
    DownloadGroup.IMAGES,
    DownloadGroup.VIDEOS,
    DownloadGroup.AUDIO,
    DownloadGroup.ARCHIVES,
    DownloadGroup.APKS,
    DownloadGroup.OTHER
)

private val DOCUMENT_SUB_GROUPS = listOf(
    DownloadGroup.PDF,
    DownloadGroup.WORD,
    DownloadGroup.EXCEL,
    DownloadGroup.POWERPOINT,
    DownloadGroup.EBOOKS,
    DownloadGroup.TEXT
)

@Composable
fun DownloadsByTypeScreen(
    onBack: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    organizeState: OrganizeDownloadsState = OrganizeDownloadsState.Idle,
    onPrepareOrganize: () -> Unit = {},
    onConfirmOrganize: (OrganizePlan) -> Unit = {},
    onDismissOrganize: () -> Unit = {}
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(true) }
    var groupedDownloads by remember { mutableStateOf<Map<DownloadGroup, List<FileItem>>>(emptyMap()) }
    val expandedGroups = remember { mutableStateMapOf<DownloadGroup, Boolean>() }

    fun reload() {
        scope.launch {
            isLoading = true
            groupedDownloads = DownloadGrouper.scanDownloads()
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        isLoading = true
        groupedDownloads = DownloadGrouper.scanDownloads()
        isLoading = false
    }

    // Refresh when organizing completes
    LaunchedEffect(organizeState) {
        if (organizeState is OrganizeDownloadsState.Done) {
            reload()
        }
    }

    val totalFileCount = remember(groupedDownloads) {
        groupedDownloads.values.sumOf { it.size }
    }
    val totalByteSize = remember(groupedDownloads) {
        groupedDownloads.values.sumOf { list -> list.sumOf { it.size } }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top bar titled "Downloads by type" with a back button and Organize button
        Surface(
            color = finderColors.chromeSurface,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.tvFocusRing(
                        shape = RoundedCornerShape(8.dp),
                        area = TvFocusArea.CONTENT,
                        focusKey = "downloads_by_type_back"
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Downloads by type",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isLoading && totalFileCount > 0) {
                        Text(
                            text = "$totalFileCount ${if (totalFileCount == 1) "file" else "files"} • ${formatFileSize(totalByteSize)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = finderColors.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // "Organize now" button
                Button(
                    onClick = onPrepareOrganize,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.tvFocusRing(
                        shape = RoundedCornerShape(8.dp),
                        area = TvFocusArea.CONTENT,
                        focusKey = "downloads_organize_now"
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.DriveFileMove,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Organize now",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.width(6.dp))

                IconButton(
                    onClick = { reload() },
                    enabled = !isLoading,
                    modifier = Modifier.tvFocusRing(
                        shape = RoundedCornerShape(8.dp),
                        area = TvFocusArea.CONTENT,
                        focusKey = "downloads_by_type_refresh"
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh"
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        when {
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            totalFileCount == 0 -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = finderColors.secondaryText,
                            modifier = Modifier.size(48.dp.tvScaled(isTv))
                        )
                        Text(
                            text = "No downloads found",
                            style = MaterialTheme.typography.titleMedium,
                            color = finderColors.secondaryText
                        )
                    }
                }
            }

            else -> {
                val documentFilesCount = remember(groupedDownloads) {
                    DOCUMENT_SUB_GROUPS.sumOf { groupedDownloads[it]?.size ?: 0 }
                }
                val documentTotalBytes = remember(groupedDownloads) {
                    DOCUMENT_SUB_GROUPS.sumOf { sub ->
                        groupedDownloads[sub]?.sumOf { it.size } ?: 0L
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TOP_LEVEL_GROUPS.forEach { topGroup ->
                        if (topGroup == DownloadGroup.DOCUMENTS) {
                            item(key = "group_${topGroup.name}") {
                                val isDocsExpanded = expandedGroups[DownloadGroup.DOCUMENTS] == true
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        DownloadGroupHeaderRow(
                                            group = DownloadGroup.DOCUMENTS,
                                            fileCount = documentFilesCount,
                                            totalBytes = documentTotalBytes,
                                            expanded = isDocsExpanded,
                                            indentDp = 12.dp,
                                            focusKey = "dl_group_DOCUMENTS",
                                            onClick = {
                                                expandedGroups[DownloadGroup.DOCUMENTS] = !isDocsExpanded
                                            }
                                        )

                                        AnimatedVisibility(visible = isDocsExpanded) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 8.dp)
                                            ) {
                                                DOCUMENT_SUB_GROUPS.forEach { subGroup ->
                                                    val subFiles = groupedDownloads[subGroup].orEmpty()
                                                    val subCount = subFiles.size
                                                    val subBytes = subFiles.sumOf { it.size }
                                                    val isSubExpanded = expandedGroups[subGroup] == true

                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = finderColors.hairline,
                                                        modifier = Modifier.padding(start = 32.dp)
                                                    )
                                                    DownloadGroupHeaderRow(
                                                        group = subGroup,
                                                        fileCount = subCount,
                                                        totalBytes = subBytes,
                                                        expanded = isSubExpanded,
                                                        indentDp = 32.dp,
                                                        focusKey = "dl_subgroup_${subGroup.name}",
                                                        onClick = {
                                                            expandedGroups[subGroup] = !isSubExpanded
                                                        }
                                                    )

                                                    AnimatedVisibility(visible = isSubExpanded) {
                                                        if (subFiles.isEmpty()) {
                                                            Text(
                                                                text = "No files in ${subGroup.label}",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = finderColors.secondaryText,
                                                                modifier = Modifier.padding(
                                                                    start = 56.dp,
                                                                    top = 4.dp,
                                                                    bottom = 8.dp
                                                                )
                                                            )
                                                        } else {
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(bottom = 6.dp)
                                                            ) {
                                                                subFiles.forEach { file ->
                                                                    DownloadFileItemRow(
                                                                        file = file,
                                                                        indentDp = 52.dp,
                                                                        onOpenFile = onOpenFile
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "group_${topGroup.name}") {
                                val files = groupedDownloads[topGroup].orEmpty()
                                val count = files.size
                                val bytes = files.sumOf { it.size }
                                val isExpanded = expandedGroups[topGroup] == true

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        DownloadGroupHeaderRow(
                                            group = topGroup,
                                            fileCount = count,
                                            totalBytes = bytes,
                                            expanded = isExpanded,
                                            indentDp = 12.dp,
                                            focusKey = "dl_group_${topGroup.name}",
                                            onClick = {
                                                expandedGroups[topGroup] = !isExpanded
                                            }
                                        )

                                        AnimatedVisibility(visible = isExpanded) {
                                            if (files.isEmpty()) {
                                                Text(
                                                    text = "No files in ${topGroup.label}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = finderColors.secondaryText,
                                                    modifier = Modifier.padding(
                                                        start = 48.dp,
                                                        top = 4.dp,
                                                        bottom = 10.dp
                                                    )
                                                )
                                            } else {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(bottom = 8.dp)
                                                ) {
                                                    files.forEach { file ->
                                                        HorizontalDivider(
                                                            thickness = 0.5.dp,
                                                            color = finderColors.hairline,
                                                            modifier = Modifier.padding(start = 32.dp)
                                                        )
                                                        DownloadFileItemRow(
                                                            file = file,
                                                            indentDp = 32.dp,
                                                            onOpenFile = onOpenFile
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Organize Preview & Confirmation Dialog
    when (organizeState) {
        is OrganizeDownloadsState.Previewing -> {
            val plan = organizeState.plan
            if (plan.isEmpty) {
                AlertDialog(
                    onDismissRequest = onDismissOrganize,
                    title = { Text("Organize Downloads") },
                    text = { Text("Nothing to organize. All loose files are already organized or in the Other category.") },
                    confirmButton = {
                        TextButton(
                            onClick = onDismissOrganize,
                            modifier = Modifier.tvFocusRing(
                                shape = RoundedCornerShape(8.dp),
                                area = TvFocusArea.CONTENT,
                                focusKey = "dl_org_empty_ok"
                            )
                        ) {
                            Text("OK")
                        }
                    }
                )
            } else {
                AlertDialog(
                    onDismissRequest = onDismissOrganize,
                    title = { Text("Organize Downloads") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Move ${plan.items.size} loose files into category folders:",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    plan.summary.forEach { (group, count) ->
                                        val dest = DownloadOrganizer.FOLDER_MAPPINGS[group] ?: group.label
                                        Text(
                                            text = "${group.label}: $count ${if (count == 1) "file" else "files"} -> $dest",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Files will be moved. You can undo this.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { onConfirmOrganize(plan) },
                            modifier = Modifier.tvFocusRing(
                                shape = RoundedCornerShape(8.dp),
                                area = TvFocusArea.CONTENT,
                                focusKey = "dl_org_confirm"
                            )
                        ) {
                            Text("Organize")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = onDismissOrganize,
                            modifier = Modifier.tvFocusRing(
                                shape = RoundedCornerShape(8.dp),
                                area = TvFocusArea.CONTENT,
                                focusKey = "dl_org_cancel"
                            )
                        ) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }

        is OrganizeDownloadsState.Running -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Organizing Downloads...") },
                text = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Moving ${organizeState.processed} of ${organizeState.total} files...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {}
            )
        }

        else -> { /* Idle or Done */ }
    }
}

@Composable
private fun DownloadGroupHeaderRow(
    group: DownloadGroup,
    fileCount: Int,
    totalBytes: Long,
    expanded: Boolean,
    indentDp: Dp,
    focusKey: String,
    onClick: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .tvFocusRing(
                shape = shape,
                area = TvFocusArea.CONTENT,
                focusKey = focusKey,
                scaleOnFocus = 1.01f
            )
            .clickable(onClick = onClick)
            .padding(start = indentDp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DownloadGroupIcon(group = group, size = 34.dp.tvScaled(isTv))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$fileCount ${if (fileCount == 1) "file" else "files"} • ${formatFileSize(totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = finderColors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = if (expanded) "Collapse ${group.label}" else "Expand ${group.label}",
            tint = finderColors.secondaryText
        )
    }
}

@Composable
private fun DownloadFileItemRow(
    file: FileItem,
    indentDp: Dp,
    onOpenFile: (FileItem) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val shape = RoundedCornerShape(8.dp)
    val dateString = remember(file.lastModified) {
        if (file.lastModified <= 0L) ""
        else SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(file.lastModified))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .tvFocusRing(
                shape = shape,
                area = TvFocusArea.CONTENT,
                focusKey = "dl_file_${file.path}",
                scaleOnFocus = 1.01f
            )
            .clickable { onOpenFile(file) }
            .padding(start = indentDp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FinderItemIcon(item = file, size = 30.dp.tvScaled(isTv))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = if (dateString.isNotEmpty()) {
                "${formatFileSize(file.size)} • $dateString"
            } else {
                formatFileSize(file.size)
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = finderColors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadGroupIcon(group: DownloadGroup, size: Dp) {
    when (group) {
        DownloadGroup.DOCUMENTS -> OriginalFolderGlyph(size = size, tint = Color(0xFF007AFF))
        DownloadGroup.PDF -> OriginalFileGlyph(category = FileCategory.PDF, extension = "PDF", size = size)
        DownloadGroup.WORD -> OriginalFileGlyph(category = FileCategory.DOCUMENT, extension = "DOC", size = size)
        DownloadGroup.EXCEL -> OriginalFileGlyph(category = FileCategory.DOCUMENT, extension = "XLS", size = size)
        DownloadGroup.POWERPOINT -> OriginalFileGlyph(category = FileCategory.DOCUMENT, extension = "PPT", size = size)
        DownloadGroup.EBOOKS -> OriginalFileGlyph(category = FileCategory.DOCUMENT, extension = "EPUB", size = size)
        DownloadGroup.TEXT -> OriginalFileGlyph(category = FileCategory.CODE, extension = "TXT", size = size)
        DownloadGroup.IMAGES -> OriginalFileGlyph(category = FileCategory.IMAGE, extension = "IMG", size = size)
        DownloadGroup.VIDEOS -> OriginalFileGlyph(category = FileCategory.VIDEO, extension = "VID", size = size)
        DownloadGroup.AUDIO -> OriginalFileGlyph(category = FileCategory.AUDIO, extension = "AUD", size = size)
        DownloadGroup.ARCHIVES -> OriginalFileGlyph(category = FileCategory.ARCHIVE, extension = "ZIP", size = size)
        DownloadGroup.APKS -> OriginalFileGlyph(category = FileCategory.APK, extension = "APK", size = size)
        DownloadGroup.OTHER -> OriginalFileGlyph(category = FileCategory.OTHER, extension = "FILE", size = size)
    }
}
