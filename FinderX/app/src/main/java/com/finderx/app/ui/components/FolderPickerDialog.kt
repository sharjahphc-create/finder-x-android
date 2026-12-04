package com.finderx.app.ui.components

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.finderx.app.FinderXApp
import com.finderx.app.data.model.VolumeType
import com.finderx.app.data.tools.FolderPickerLogic
import com.finderx.app.data.tools.isStorageRoot
import com.finderx.app.data.tools.parentOf
import com.finderx.app.ui.icons.OriginalFolderGlyph
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class FolderShortcut(
    val label: String,
    val path: String,
    val icon: ImageVector
)

private data class SubfolderEntry(
    val name: String,
    val path: String,
    val canRead: Boolean
)

private val pickerControlShape = RoundedCornerShape(8.dp)

@Composable
fun FolderPickerDialog(
    initialPath: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val monoStyle = if (isTv) FinderTvMono else FinderMono
    val scope = rememberCoroutineScope()

    val primaryRoot = remember {
        FolderPickerLogic.normalizePath(Environment.getExternalStorageDirectory().absolutePath)
    }

    var currentPath by remember(initialPath) {
        mutableStateOf(FolderPickerLogic.normalizePath(initialPath).ifBlank { primaryRoot })
    }
    var volumeRoots by remember { mutableStateOf(listOf(primaryRoot)) }
    var shortcuts by remember { mutableStateOf<List<FolderShortcut>>(emptyList()) }
    var subfolders by remember { mutableStateOf<List<SubfolderEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadCounter by remember { mutableIntStateOf(0) }

    var showRootWarning by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }

    // Load storage volumes, shortcut chips, and resolve initialPath on IO
    LaunchedEffect(initialPath) {
        val loaded = withContext(Dispatchers.IO) {
            val resolvedInitial = FolderPickerLogic.resolveInitialPath(
                initialPath = initialPath,
                primaryRoot = primaryRoot
            ) { candidate ->
                val f = File(candidate)
                f.exists() && f.isDirectory
            }
            val (roots, chips) = loadRootsAndShortcuts(context, primaryRoot)
            Triple(resolvedInitial, roots, chips)
        }
        currentPath = loaded.first
        volumeRoots = loaded.second
        shortcuts = loaded.third
    }

    // Load visible subfolders of currentPath on IO
    LaunchedEffect(currentPath, reloadCounter) {
        isLoading = true
        subfolders = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(currentPath)
                dir.listFiles()
                    .orEmpty()
                    .asSequence()
                    .filter { child ->
                        child.isDirectory && !child.isHidden && !child.name.startsWith(".")
                    }
                    .map { child ->
                        SubfolderEntry(
                            name = child.name,
                            path = FolderPickerLogic.normalizePath(child.absolutePath),
                            canRead = child.canRead()
                        )
                    }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                    .toList()
            }.getOrDefault(emptyList())
        }
        isLoading = false
    }

    val parentPath = remember(currentPath, volumeRoots) {
        parentOf(currentPath, volumeRoots)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(if (isTv) 0.78f else 0.94f)
                .fillMaxHeight(if (isTv) 0.86f else 0.82f)
                .border(0.5.dp, finderColors.hairline, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header: title + New folder button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Choose folder",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = { showNewFolderDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.tvFocusRing(pickerControlShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp.tvScaled(isTv))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("New folder", maxLines = 1)
                    }
                }

                // Current path bar + Up button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { parentPath?.let { currentPath = it } },
                        enabled = parentPath != null,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.tvFocusRing(pickerControlShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ArrowUpward,
                            contentDescription = "Up",
                            modifier = Modifier.size(18.dp.tvScaled(isTv))
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Up", maxLines = 1)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(pickerControlShape)
                            .background(finderColors.chromeSurface)
                            .border(0.5.dp, finderColors.hairline, pickerControlShape)
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = FolderPickerLogic.ellipsizePathMiddle(
                                path = currentPath,
                                maxLength = if (isTv) 54 else 38
                            ),
                            style = monoStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Shortcut chips
                if (shortcuts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        shortcuts.forEach { shortcut ->
                            val isSelected = FolderPickerLogic.normalizePath(currentPath) ==
                                FolderPickerLogic.normalizePath(shortcut.path)
                            FilterChip(
                                selected = isSelected,
                                onClick = { currentPath = shortcut.path },
                                label = { Text(shortcut.label, maxLines = 1) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = shortcut.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp.tvScaled(isTv))
                                    )
                                },
                                modifier = Modifier.tvFocusRing(pickerControlShape)
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                // Subfolders list
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when {
                        isLoading -> {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(30.dp.tvScaled(isTv))
                            )
                        }

                        subfolders.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    tint = finderColors.secondaryText,
                                    modifier = Modifier.size(32.dp.tvScaled(isTv))
                                )
                                Text(
                                    text = "No subfolders",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = finderColors.secondaryText
                                )
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(subfolders, key = { it.path }) { entry ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(pickerControlShape)
                                            .then(
                                                if (entry.canRead) {
                                                    Modifier
                                                        .tvFocusRing(pickerControlShape)
                                                        .clickable { currentPath = entry.path }
                                                } else {
                                                    Modifier.alpha(0.45f)
                                                }
                                            )
                                            .padding(
                                                horizontal = if (isTv) 12.dp else 10.dp,
                                                vertical = if (isTv) 10.dp else 9.dp
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OriginalFolderGlyph(
                                            size = if (isTv) 30.dp else 26.dp,
                                            tint = if (entry.canRead) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                finderColors.secondaryText
                                            }
                                        )
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!entry.canRead) {
                                            Icon(
                                                imageVector = Icons.Outlined.Lock,
                                                contentDescription = "Cannot read folder",
                                                tint = finderColors.secondaryText,
                                                modifier = Modifier.size(16.dp.tvScaled(isTv))
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.ChevronRight,
                                                contentDescription = null,
                                                tint = finderColors.secondaryText,
                                                modifier = Modifier.size(18.dp.tvScaled(isTv))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.tvFocusRing(pickerControlShape)
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (isStorageRoot(currentPath, volumeRoots)) {
                                showRootWarning = true
                            } else {
                                onSelect(currentPath)
                            }
                        },
                        modifier = Modifier
                            .tvDialogInitialFocus()
                            .tvFocusRing(pickerControlShape)
                    ) {
                        Text("Select this folder")
                    }
                }
            }
        }
    }

    if (showRootWarning) {
        AlertDialog(
            onDismissRequest = { showRootWarning = false },
            title = { Text("Share entire storage?") },
            text = { Text("This shares ALL files on this storage. Continue?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    onClick = {
                        showRootWarning = false
                        onSelect(currentPath)
                    },
                    modifier = Modifier.tvFocusRing(pickerControlShape)
                ) {
                    Text("Share everything")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRootWarning = false },
                    modifier = Modifier
                        .tvDialogInitialFocus()
                        .tvFocusRing(pickerControlShape)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showNewFolderDialog) {
        NewSubfolderDialog(
            onDismiss = { showNewFolderDialog = false },
            onCreate = { folderName, onError ->
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val target = File(currentPath, folderName)
                            when {
                                target.exists() -> error("A file or folder with that name already exists")
                                target.mkdir() -> FolderPickerLogic.normalizePath(target.absolutePath)
                                else -> error("Could not create folder here")
                            }
                        }
                    }
                    result.fold(
                        onSuccess = { createdPath ->
                            showNewFolderDialog = false
                            currentPath = createdPath
                            reloadCounter++
                        },
                        onFailure = { err ->
                            onError(err.message ?: "Could not create folder")
                        }
                    )
                }
            }
        )
    }
}

@Composable
private fun NewSubfolderDialog(
    onDismiss: () -> Unit,
    onCreate: (folderName: String, onError: (String) -> Unit) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var hasEdited by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    val validationError = remember(name) { FolderPickerLogic.folderNameError(name) }
    val displayedError = createError ?: if (hasEdited) validationError else null

    val submit = {
        hasEdited = true
        val err = FolderPickerLogic.folderNameError(name)
        if (err == null) {
            onCreate(name) { createError = it }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        hasEdited = true
                        createError = null
                    },
                    label = { Text("Folder name") },
                    singleLine = true,
                    isError = displayedError != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvDialogInitialFocus()
                        .tvFocusRing(pickerControlShape)
                )
                if (displayedError != null) {
                    Text(
                        text = displayedError,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF3B30)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = submit,
                enabled = validationError == null,
                modifier = Modifier.tvFocusRing(pickerControlShape)
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusRing(pickerControlShape)
            ) {
                Text("Cancel")
            }
        }
    )
}

private suspend fun loadRootsAndShortcuts(
    context: Context,
    primaryRoot: String
): Pair<List<String>, List<FolderShortcut>> {
    val roots = linkedSetOf<String>()
    val chips = mutableListOf<FolderShortcut>()
    val seenChipPaths = linkedSetOf<String>()

    fun addShortcutIfExists(label: String, path: String, icon: ImageVector) {
        val normalized = FolderPickerLogic.normalizePath(path)
        if (normalized.isEmpty() || normalized in seenChipPaths) return
        val dir = File(normalized)
        if (dir.exists() && dir.isDirectory) {
            seenChipPaths += normalized
            chips += FolderShortcut(label = label, path = normalized, icon = icon)
        }
    }

    if (primaryRoot.isNotEmpty()) {
        roots += primaryRoot
        addShortcutIfExists("Internal storage", primaryRoot, Icons.Outlined.Smartphone)
    }

    val repo = (context.applicationContext as? FinderXApp)?.container?.fileSystemRepository
    if (repo != null) {
        val volumes = runCatching {
            repo.getStorageVolumes(rootEnabled = false, shizukuEnabled = false)
        }.getOrDefault(emptyList())

        volumes.forEach { vol ->
            if (vol.type == VolumeType.INTERNAL || vol.type == VolumeType.SD_CARD || vol.type == VolumeType.USB_OTG) {
                val normalized = FolderPickerLogic.normalizePath(vol.path)
                if (normalized.isNotEmpty()) {
                    roots += normalized
                    val icon = when (vol.type) {
                        VolumeType.INTERNAL -> Icons.Outlined.Smartphone
                        VolumeType.USB_OTG -> Icons.Outlined.Usb
                        else -> Icons.Outlined.SdStorage
                    }
                    val label = if (vol.type == VolumeType.INTERNAL) "Internal storage" else vol.label
                    addShortcutIfExists(label, normalized, icon)
                }
            }
        }
    } else {
        runCatching {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            storageManager?.storageVolumes?.forEach { vol ->
                if (vol.isPrimary) return@forEach
                val volDir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    vol.directory
                } else {
                    vol.uuid?.let { File("/storage/$it") }
                }
                if (volDir != null && volDir.exists() && volDir.isDirectory) {
                    val normalized = FolderPickerLogic.normalizePath(volDir.absolutePath)
                    roots += normalized
                    val desc = vol.getDescription(context) ?: volDir.name
                    val icon = if (desc.contains("USB", true) || desc.contains("OTG", true)) {
                        Icons.Outlined.Usb
                    } else {
                        Icons.Outlined.SdStorage
                    }
                    addShortcutIfExists(desc, normalized, icon)
                }
            }
        }
    }

    val standardFolders = listOf(
        Triple("Downloads", Environment.DIRECTORY_DOWNLOADS, Icons.Outlined.Download),
        Triple("Documents", Environment.DIRECTORY_DOCUMENTS, Icons.Outlined.Description),
        Triple("DCIM", Environment.DIRECTORY_DCIM, Icons.Outlined.PhotoCamera),
        Triple("Pictures", Environment.DIRECTORY_PICTURES, Icons.Outlined.Image)
    )
    standardFolders.forEach { (label, dirType, icon) ->
        val dir = Environment.getExternalStoragePublicDirectory(dirType)
        addShortcutIfExists(label, dir.absolutePath, icon)
    }

    return roots.toList() to chips
}
