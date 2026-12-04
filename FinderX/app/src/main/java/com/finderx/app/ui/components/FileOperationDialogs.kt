package com.finderx.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.ArchiveFormat
import com.finderx.app.data.model.BatchRenamePreview
import com.finderx.app.data.model.BatchRenameRule
import com.finderx.app.data.model.CaseTransform
import com.finderx.app.data.model.ConflictRequest
import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.SearchQuery
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.state.IncomingExternalFile
import com.finderx.app.ui.state.IncomingFileRequest
import java.io.File
import java.util.Locale

@Composable
fun CreateItemDialog(
    onDismiss: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFile: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var isFolder by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = isFolder, onClick = { isFolder = true }, label = { Text("Folder") })
                    FilterChip(selected = !isFolder, onClick = { isFolder = false }, label = { Text("Empty File") })
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isFolder) "Folder name" else "File name (e.g. notes.md)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val trimmed = name.trim()
                    if (isFolder) onCreateFolder(trimmed) else onCreateFile(trimmed)
                    onDismiss()
                }
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun RenameDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(item.path) { mutableStateOf(item.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("New name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && name.trim() != item.name, onClick = { onConfirm(name.trim()); onDismiss() }) {
                Text("Rename")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ConfirmDeleteDialog(
    items: List<FileItem>,
    useRecycleBin: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (forcePermanent: Boolean) -> Unit
) {
    var permanent by remember { mutableStateOf(!useRecycleBin) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (permanent) "Delete Permanently?" else "Move to Recycle Bin?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (items.size == 1) "\"${items.first().name}\" will be ${if (permanent) "permanently removed" else "moved to Recycle Bin"}."
                    else "${items.size} selected items will be ${if (permanent) "permanently removed" else "moved to Recycle Bin"}."
                )
                if (permanent) {
                    Text(
                        "Permanent deletes cannot be undone.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFF3B30)
                    )
                } else {
                    Text(
                        "Items moved to Recycle Bin can be undone or restored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (useRecycleBin) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = permanent, onCheckedChange = { permanent = it })
                        Text("Bypass Recycle Bin (delete immediately)")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(permanent); onDismiss() }) {
                Text(if (permanent) "Delete Forever" else "Move to Bin", color = Color(0xFFFF3B30))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ConflictResolutionDialog(request: ConflictRequest) {
    var applyToAll by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { request.onDecision(ConflictResolution.SKIP, applyToAll) },
        title = { Text("File Already Exists") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("\"${request.sourceName}\" already exists at:\n${request.destinationPath}")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = applyToAll, onCheckedChange = { applyToAll = it })
                    Text("Apply to all remaining conflicts")
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { request.onDecision(ConflictResolution.SKIP, applyToAll) }) { Text("Skip") }
                TextButton(onClick = { request.onDecision(ConflictResolution.KEEP_BOTH, applyToAll) }) { Text("Keep Both") }
                TextButton(onClick = { request.onDecision(ConflictResolution.REPLACE, applyToAll) }) { Text("Replace") }
            }
        }
    )
}

@Composable
fun CreateArchiveDialog(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onCreate: (name: String, format: ArchiveFormat, password: String?) -> Unit
) {
    var archiveName by remember { mutableStateOf(if (items.size == 1) items.first().name.substringBeforeLast('.') else "Archive") }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compress ${items.size} Item(s)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = archiveName,
                    onValueChange = { archiveName = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Format", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(ArchiveFormat.ZIP, ArchiveFormat.SEVEN_Z, ArchiveFormat.TAR_GZ, ArchiveFormat.RAR).forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.extension.uppercase()) }
                        )
                    }
                }
                if (!format.supportsCreation) {
                    Text(
                        "RAR creation is unavailable because RAR is a proprietary closed format. FinderX supports browsing and extracting RAR archives, and creating ZIP, 7Z, TAR, TAR.GZ, GZ, BZ2, and XZ archives.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF3B30)
                    )
                }
                if (format.supportsEncryption) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("AES-256 Password (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = archiveName.isNotBlank() && format.supportsCreation,
                onClick = { onCreate(archiveName.trim(), format, password.ifBlank { null }); onDismiss() }
            ) { Text("Compress") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ArchivePasswordDialog(
    archiveName: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Encrypted Archive") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter password for \"$archiveName\":")
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = password.isNotEmpty(), onClick = { onSubmit(password) }) { Text("Unlock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun SearchFilterDialog(
    onDismiss: () -> Unit,
    onSearch: (SearchQuery) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf("") }
    var minMb by remember { mutableStateOf("") }
    var maxMb by remember { mutableStateOf("") }
    var recursive by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Search Files") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Name contains") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ext, onValueChange = { ext = it }, label = { Text("Extension (e.g. pdf, jpg)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = minMb, onValueChange = { minMb = it }, label = { Text("Min MB") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = maxMb, onValueChange = { maxMb = it }, label = { Text("Max MB") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Search subfolders recursively")
                    Switch(checked = recursive, onCheckedChange = { recursive = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minBytes = minMb.toDoubleOrNull()?.let { (it * 1024 * 1024).toLong() }
                val maxBytes = maxMb.toDoubleOrNull()?.let { (it * 1024 * 1024).toLong() }
                onSearch(SearchQuery(query = query.trim(), extensionFilter = ext.trim(), minSizeBytes = minBytes, maxSizeBytes = maxBytes, recursive = recursive))
                onDismiss()
            }) { Text("Search") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun BatchRenameDialog(
    items: List<FileItem>,
    previewProvider: (List<FileItem>, BatchRenameRule) -> List<BatchRenamePreview>,
    onDismiss: () -> Unit,
    onApply: (List<BatchRenamePreview>) -> Unit
) {
    var rule by remember { mutableStateOf(BatchRenameRule()) }
    val previews = remember(items, rule) { previewProvider(items, rule) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Rename (${items.size} items)") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rule.prefix, onValueChange = { rule = rule.copy(prefix = it) }, label = { Text("Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = rule.suffix, onValueChange = { rule = rule.copy(suffix = it) }, label = { Text("Suffix") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rule.findText, onValueChange = { rule = rule.copy(findText = it) }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = rule.replaceText, onValueChange = { rule = rule.copy(replaceText = it) }, label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rule.useRegex, onCheckedChange = { rule = rule.copy(useRegex = it) })
                    Text("Use Regex")
                    Spacer(Modifier.weight(1f))
                    Checkbox(checked = rule.addCounter, onCheckedChange = { rule = rule.copy(addCounter = it) })
                    Text("Numbering")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaseTransform.entries.forEach { ct ->
                        FilterChip(selected = rule.caseTransform == ct, onClick = { rule = rule.copy(caseTransform = ct) }, label = { Text(ct.label) })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Preview", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                previews.take(6).forEach { p ->
                    Text("${p.original.name}  →  ${p.newName}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(previews); onDismiss() }) { Text("Apply Rename") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun IncomingFileDialog(
    request: IncomingFileRequest,
    currentFolderPath: String,
    primaryRoot: String,
    onDismiss: () -> Unit,
    onSaveAs: (destDirPath: String, customSingleName: String?) -> Unit,
    onOpenFile: (IncomingExternalFile) -> Unit,
    onWifiShare: (List<IncomingExternalFile>) -> Unit
) {
    val singleFile = request.files.singleOrNull()
    val defaultDownloadDir = File(primaryRoot, "Download").absolutePath
    val usableCurrentDir = currentFolderPath.takeIf {
        it.isNotBlank() && !it.startsWith("content://") && !it.contains("!/")
    }
    var showSaveAsForm by remember(request) { mutableStateOf(request.preferSaveAs || request.files.size > 1) }
    var fileName by remember(request) { mutableStateOf(singleFile?.displayName.orEmpty()) }
    var destinationPath by remember(request) {
        mutableStateOf(
            if (request.preferSaveAs) usableCurrentDir ?: defaultDownloadDir
            else defaultDownloadDir
        )
    }

    val quickFolders = remember(primaryRoot, usableCurrentDir) {
        buildList {
            if (usableCurrentDir != null) add("Current" to usableCurrentDir)
            add("Download" to File(primaryRoot, "Download").absolutePath)
            add("Documents" to File(primaryRoot, "Documents").absolutePath)
            add("Pictures" to File(primaryRoot, "Pictures").absolutePath)
            add("Music" to File(primaryRoot, "Music").absolutePath)
            add("Movies" to File(primaryRoot, "Movies").absolutePath)
            add("Internal" to primaryRoot)
        }.distinctBy { it.second }
    }

    val totalBytes = remember(request) { request.files.sumOf { it.sizeBytes } }
    val singleExt = singleFile?.displayName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
    val openButtonLabel = when {
        singleExt in setOf("apk", "apks", "xapk", "apkm") -> "Install App"
        singleExt in FileItem.ARCHIVE_EXTENSIONS || singleFile?.displayName?.lowercase(Locale.ROOT)?.endsWith(".tar.gz") == true -> "Browse Archive"
        else -> "Open in FinderX"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (showSaveAsForm) {
                    if (request.files.size == 1) "Save File As" else "Save ${request.files.size} Files As"
                } else {
                    "Open File with FinderX"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (singleFile != null) {
                    Text(
                        singleFile.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${formatFileSize(singleFile.sizeBytes)} • ${singleFile.mimeType.ifBlank { "File" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "${request.files.size} files (${formatFileSize(totalBytes)})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    request.files.take(4).forEach { f ->
                        Text(
                            "• ${f.displayName} (${formatFileSize(f.sizeBytes)})",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (request.files.size > 4) {
                        Text(
                            "+ ${request.files.size - 4} more file(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (showSaveAsForm) {
                    if (singleFile != null) {
                        OutlinedTextField(
                            value = fileName,
                            onValueChange = { fileName = it },
                            label = { Text("File name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text("Quick folder", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickFolders.forEach { (label, path) ->
                            FilterChip(
                                selected = destinationPath == path,
                                onClick = { destinationPath = path },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = destinationPath,
                        onValueChange = { destinationPath = it },
                        label = { Text("Save to folder") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (singleFile != null) {
                            OutlinedButton(
                                onClick = { onOpenFile(singleFile) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(openButtonLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        OutlinedButton(
                            onClick = { onWifiShare(request.files) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Wi-Fi Share", maxLines = 1)
                        }
                    }
                } else if (singleFile != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onOpenFile(singleFile) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(openButtonLabel)
                        }
                        OutlinedButton(
                            onClick = { showSaveAsForm = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save As to Folder...")
                        }
                        OutlinedButton(
                            onClick = { onWifiShare(request.files) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Send via Wi-Fi Share")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (showSaveAsForm) {
                TextButton(
                    enabled = destinationPath.isNotBlank() && (singleFile == null || fileName.isNotBlank()),
                    onClick = {
                        onSaveAs(destinationPath.trim(), singleFile?.let { fileName.trim() })
                    }
                ) {
                    Text(if (request.files.size == 1) "Save Here" else "Save All")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
