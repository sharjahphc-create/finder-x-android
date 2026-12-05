package com.finderx.app.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Splitscreen
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.data.tools.CommandIconKey
import com.finderx.app.data.tools.FolderPickerLogic
import com.finderx.app.data.tools.PaletteResultSource
import com.finderx.app.data.tools.PaletteSearchResults
import com.finderx.app.data.tools.ScoredCommand
import com.finderx.app.data.tools.ScoredPathResult
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.LocalTvFocusController
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled

private sealed class PaletteListRow {
    data class SectionHeader(val id: String, val title: String) : PaletteListRow()
    data class CommandRow(val item: ScoredCommand, val flatIndex: Int) : PaletteListRow()
    data class FolderRow(val item: ScoredPathResult, val flatIndex: Int) : PaletteListRow()
    data class FileRow(val item: ScoredPathResult, val flatIndex: Int) : PaletteListRow()
}

private sealed class PaletteSelectableAction {
    data class RunCommand(val commandId: String) : PaletteSelectableAction()
    data class OpenFolder(val path: String) : PaletteSelectableAction()
    data class OpenFile(val path: String) : PaletteSelectableAction()
}

@Composable
fun CommandPaletteDialog(
    query: String,
    results: PaletteSearchResults,
    onQueryChange: (String) -> Unit,
    onExecuteCommand: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val tvFocusController = LocalTvFocusController.current
    val inputFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val (rows, actions) = remember(results) {
        val outRows = ArrayList<PaletteListRow>()
        val outActions = ArrayList<PaletteSelectableAction>()

        if (results.commands.isNotEmpty()) {
            val hasRecent = results.isEmptyQuery && results.commands.any { it.isRecent }
            outRows += PaletteListRow.SectionHeader(
                id = "hdr_commands",
                title = if (hasRecent) "RECENT COMMANDS" else "COMMANDS"
            )
            results.commands.forEach { cmd ->
                val idx = outActions.size
                outActions += PaletteSelectableAction.RunCommand(cmd.command.id)
                outRows += PaletteListRow.CommandRow(cmd, idx)
            }
        }

        if (results.folders.isNotEmpty()) {
            outRows += PaletteListRow.SectionHeader(
                id = "hdr_folders",
                title = if (results.isEmptyQuery) "FAVORITE FOLDERS" else "FOLDERS"
            )
            results.folders.forEach { folder ->
                val idx = outActions.size
                outActions += PaletteSelectableAction.OpenFolder(folder.candidate.path)
                outRows += PaletteListRow.FolderRow(folder, idx)
            }
        }

        if (results.files.isNotEmpty()) {
            outRows += PaletteListRow.SectionHeader(
                id = "hdr_files",
                title = if (results.isEmptyQuery) "RECENT FILES" else "FILES"
            )
            results.files.forEach { file ->
                val idx = outActions.size
                outActions += PaletteSelectableAction.OpenFile(file.candidate.path)
                outRows += PaletteListRow.FileRow(file, idx)
            }
        }

        outRows to outActions
    }

    var selectedIndex by remember { mutableIntStateOf(0) }
    var hasNavigatedList by remember { mutableStateOf(false) }

    LaunchedEffect(actions.size, query) {
        selectedIndex = if (actions.isEmpty()) -1 else selectedIndex.coerceIn(0, actions.lastIndex)
        hasNavigatedList = false
    }

    LaunchedEffect(Unit) {
        runCatching { inputFocusRequester.requestFocus() }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isTv) {
                tvFocusController?.requestAreaFocus(TvFocusArea.CONTENT)
            }
        }
    }

    LaunchedEffect(selectedIndex, rows) {
        if (selectedIndex >= 0) {
            val lazyIdx = rows.indexOfFirst { row ->
                when (row) {
                    is PaletteListRow.CommandRow -> row.flatIndex == selectedIndex
                    is PaletteListRow.FolderRow -> row.flatIndex == selectedIndex
                    is PaletteListRow.FileRow -> row.flatIndex == selectedIndex
                    is PaletteListRow.SectionHeader -> false
                }
            }
            if (lazyIdx >= 0) {
                listState.animateScrollToItem(lazyIdx)
            }
        }
    }

    fun triggerSelected() {
        val action = actions.getOrNull(selectedIndex) ?: return
        when (action) {
            is PaletteSelectableAction.RunCommand -> onExecuteCommand(action.commandId)
            is PaletteSelectableAction.OpenFolder -> onOpenFolder(action.path)
            is PaletteSelectableAction.OpenFile -> onOpenFile(action.path)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val native = keyEvent.nativeKeyEvent
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_ESCAPE -> {
                            onDismiss()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_TAB -> {
                            if (actions.isNotEmpty()) {
                                selectedIndex = (selectedIndex + 1) % actions.size
                                hasNavigatedList = true
                            }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (actions.isNotEmpty()) {
                                selectedIndex = if (selectedIndex <= 0) actions.lastIndex else selectedIndex - 1
                                hasNavigatedList = true
                            }
                            true
                        }
                        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (actions.isNotEmpty()) {
                                triggerSelected()
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER -> {
                            if (isTv && hasNavigatedList && actions.isNotEmpty()) {
                                triggerSelected()
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }
                .padding(
                    top = if (isTv) 44.dp else 48.dp,
                    start = if (isTv) 48.dp else 16.dp,
                    end = if (isTv) 48.dp else 16.dp,
                    bottom = 24.dp
                ),
            contentAlignment = Alignment.TopCenter
        ) {
            val cardShape = RoundedCornerShape(16.dp)
            Surface(
                shape = cardShape,
                color = finderColors.chromeSurface.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .shadow(18.dp, cardShape)
                    .clip(cardShape)
                    .border(1.dp, finderColors.hairline, cardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Spotlight Search Input Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .padding(
                                horizontal = if (isTv) 18.dp else 14.dp,
                                vertical = if (isTv) 14.dp else 12.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Command Palette Search",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp.tvScaled(isTv))
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search commands, folders, and files...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = finderColors.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { triggerSelected() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(inputFocusRequester)
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier
                                    .size(if (isTv) 36.dp else 28.dp)
                                    .tvFocusRing(RoundedCornerShape(8.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear search",
                                    tint = finderColors.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(finderColors.chromeSurface)
                                    .border(0.5.dp, finderColors.hairline, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isTv) "BACK" else "ESC",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = finderColors.secondaryText
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                    // Sectioned Results List
                    if (rows.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (query.isBlank()) {
                                    "Type to search commands, folders, or files"
                                } else {
                                    "No matching commands, folders, or files"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = finderColors.secondaryText
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = if (isTv) 420.dp else 390.dp)
                        ) {
                            itemsIndexed(
                                items = rows,
                                key = { _, row ->
                                    when (row) {
                                        is PaletteListRow.SectionHeader -> row.id
                                        is PaletteListRow.CommandRow -> "cmd_${row.item.command.id}"
                                        is PaletteListRow.FolderRow -> "dir_${row.item.candidate.path}"
                                        is PaletteListRow.FileRow -> "file_${row.item.candidate.path}"
                                    }
                                }
                            ) { _, row ->
                                when (row) {
                                    is PaletteListRow.SectionHeader -> {
                                        Text(
                                            text = row.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = finderColors.secondaryText,
                                            modifier = Modifier.padding(
                                                start = 16.dp,
                                                end = 16.dp,
                                                top = 8.dp,
                                                bottom = 4.dp
                                            )
                                        )
                                    }

                                    is PaletteListRow.CommandRow -> {
                                        val cmd = row.item.command
                                        PaletteResultRow(
                                            icon = commandIconVector(cmd.icon),
                                            iconTint = MaterialTheme.colorScheme.primary,
                                            title = buildHighlightedText(
                                                text = cmd.title,
                                                matchedIndices = row.item.matchedTitleIndices,
                                                highlightColor = MaterialTheme.colorScheme.primary
                                            ),
                                            subtitle = if (cmd.subtitle.isNotBlank()) {
                                                AnnotatedString(cmd.subtitle)
                                            } else {
                                                null
                                            },
                                            badge = cmd.shortcutHint ?: if (row.item.isRecent && results.isEmptyQuery) "Recent" else null,
                                            isSelected = row.flatIndex == selectedIndex,
                                            isTv = isTv,
                                            focusKey = "pal_cmd_${cmd.id}",
                                            onClick = { onExecuteCommand(cmd.id) }
                                        )
                                    }

                                    is PaletteListRow.FolderRow -> {
                                        val cand = row.item.candidate
                                        val displayPath = FolderPickerLogic.ellipsizePathMiddle(cand.path, 52)
                                        val pathAnnotated = if (displayPath == cand.path && row.item.matchedPathIndices.isNotEmpty()) {
                                            buildHighlightedText(
                                                text = cand.path,
                                                matchedIndices = row.item.matchedPathIndices,
                                                highlightColor = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            AnnotatedString(displayPath)
                                        }
                                        PaletteResultRow(
                                            icon = Icons.Outlined.Folder,
                                            iconTint = Color(0xFF007AFF),
                                            title = buildHighlightedText(
                                                text = cand.name,
                                                matchedIndices = row.item.matchedNameIndices,
                                                highlightColor = MaterialTheme.colorScheme.primary
                                            ),
                                            subtitle = pathAnnotated,
                                            badge = sourceBadgeLabel(cand.source),
                                            isSelected = row.flatIndex == selectedIndex,
                                            isTv = isTv,
                                            focusKey = "pal_dir_${cand.path}",
                                            onClick = { onOpenFolder(cand.path) }
                                        )
                                    }

                                    is PaletteListRow.FileRow -> {
                                        val cand = row.item.candidate
                                        val parentPath = cand.path.substringBeforeLast('/', "")
                                        val meta = buildString {
                                            if (cand.sizeBytes > 0L) {
                                                append(formatFileSize(cand.sizeBytes))
                                                if (parentPath.isNotEmpty()) append(" • ")
                                            }
                                            if (parentPath.isNotEmpty()) {
                                                append(FolderPickerLogic.ellipsizePathMiddle(parentPath, 44))
                                            }
                                        }
                                        PaletteResultRow(
                                            icon = Icons.Outlined.Description,
                                            iconTint = finderColors.secondaryText,
                                            title = buildHighlightedText(
                                                text = cand.name,
                                                matchedIndices = row.item.matchedNameIndices,
                                                highlightColor = MaterialTheme.colorScheme.primary
                                            ),
                                            subtitle = if (meta.isNotEmpty()) AnnotatedString(meta) else null,
                                            badge = sourceBadgeLabel(cand.source),
                                            isSelected = row.flatIndex == selectedIndex,
                                            isTv = isTv,
                                            focusKey = "pal_file_${cand.path}",
                                            onClick = { onOpenFile(cand.path) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Footer Hint Bar
                    HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isTv) "Up/Down navigate • OK run • Back close" else "↑↓ navigate • Enter run • Esc close",
                            style = MaterialTheme.typography.labelSmall,
                            color = finderColors.secondaryText
                        )
                        val totalHits = actions.size
                        Text(
                            text = "$totalHits ${if (totalHits == 1) "result" else "results"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = finderColors.secondaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteResultRow(
    icon: ImageVector,
    iconTint: Color,
    title: AnnotatedString,
    subtitle: AnnotatedString?,
    badge: String?,
    isSelected: Boolean,
    isTv: Boolean,
    focusKey: String,
    onClick: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val rowShape = RoundedCornerShape(10.dp)
    val bgColor = if (isSelected) finderColors.selectionTint else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(rowShape)
            .background(bgColor)
            .tvFocusRing(
                shape = rowShape,
                area = TvFocusArea.CONTENT,
                focusKey = focusKey,
                scaleOnFocus = 1.01f
            )
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (isTv) 12.dp else 10.dp,
                vertical = if (isTv) 10.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp.tvScaled(isTv))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = finderColors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (badge != null) {
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                    .border(0.5.dp, finderColors.hairline, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = finderColors.secondaryText
                )
            }
        }
    }
}

private fun buildHighlightedText(
    text: String,
    matchedIndices: List<Int>,
    highlightColor: Color
): AnnotatedString {
    if (matchedIndices.isEmpty()) return AnnotatedString(text)
    val matchSet = matchedIndices.toHashSet()
    return buildAnnotatedString {
        append(text)
        val style = SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)
        for (idx in matchSet) {
            if (idx in text.indices) {
                addStyle(style, idx, idx + 1)
            }
        }
    }
}

private fun sourceBadgeLabel(source: PaletteResultSource): String? = when (source) {
    PaletteResultSource.FAVORITE -> "Favorite"
    PaletteResultSource.RECENT -> "Recent"
    PaletteResultSource.CURRENT_FOLDER -> "Here"
    PaletteResultSource.SUBFOLDER -> null
}

private fun commandIconVector(icon: CommandIconKey): ImageVector = when (icon) {
    CommandIconKey.HOME -> Icons.Outlined.Home
    CommandIconKey.DOWNLOADS -> Icons.Outlined.Download
    CommandIconKey.DOWNLOADS_BY_TYPE -> Icons.Outlined.Download
    CommandIconKey.RECENTS -> Icons.Outlined.Schedule
    CommandIconKey.STORAGE_ANALYZER -> Icons.Outlined.PieChart
    CommandIconKey.STORAGE_MAP -> Icons.Outlined.DonutLarge
    CommandIconKey.RECYCLE_BIN -> Icons.Outlined.DeleteOutline
    CommandIconKey.WIFI_SHARE -> Icons.Outlined.WifiTethering
    CommandIconKey.FTP_SERVER -> Icons.Outlined.Storage
    CommandIconKey.WEBFS_SERVER -> Icons.Outlined.Language
    CommandIconKey.NETWORK -> Icons.Outlined.Dns
    CommandIconKey.TOOLS -> Icons.Outlined.Build
    CommandIconKey.APK_MANAGER -> Icons.Outlined.Android
    CommandIconKey.SECURE_VAULT -> Icons.Outlined.Lock
    CommandIconKey.SETTINGS -> Icons.Outlined.Settings
    CommandIconKey.NEW_FOLDER -> Icons.Outlined.CreateNewFolder
    CommandIconKey.NEW_FILE -> Icons.Outlined.NoteAdd
    CommandIconKey.NEW_CONNECTION -> Icons.Outlined.Dns
    CommandIconKey.ORGANIZE -> Icons.AutoMirrored.Outlined.DriveFileMove
    CommandIconKey.HIDDEN_FILES -> Icons.Outlined.Visibility
    CommandIconKey.DUAL_PANE -> Icons.Outlined.Splitscreen
    CommandIconKey.VIEW_ICONS -> Icons.Outlined.GridView
    CommandIconKey.VIEW_LIST -> Icons.AutoMirrored.Outlined.ViewList
    CommandIconKey.VIEW_COLUMNS -> Icons.Outlined.ViewColumn
    CommandIconKey.SORT -> Icons.AutoMirrored.Outlined.Sort
    CommandIconKey.UNDO -> Icons.AutoMirrored.Outlined.Undo
    CommandIconKey.REDO -> Icons.AutoMirrored.Outlined.Redo
    CommandIconKey.BOOKMARK -> Icons.Outlined.BookmarkBorder
    CommandIconKey.REFRESH -> Icons.Outlined.Refresh
    CommandIconKey.HISTORY -> Icons.Outlined.History
}
