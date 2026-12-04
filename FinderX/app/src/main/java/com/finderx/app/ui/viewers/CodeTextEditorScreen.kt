package com.finderx.app.ui.viewers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.MacTrafficLights
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CodeTextEditorScreen(
    file: FileItem,
    onClose: () -> Unit,
    onMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val focusManager = LocalFocusManager.current
    val monoStyle = if (isTv) FinderTvMono else FinderMono
    val scope = rememberCoroutineScope()
    var text by remember(file.path) { mutableStateOf("") }
    var isDirty by remember(file.path) { mutableStateOf(false) }
    var isLoading by remember(file.path) { mutableStateOf(true) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    val undoStack = remember(file.path) { mutableStateListOf<String>() }
    val redoStack = remember(file.path) { mutableStateListOf<String>() }

    LaunchedEffect(file.path) {
        isLoading = true
        text = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(file.path)
                if (f.length() > 4 * 1024 * 1024) f.inputStream().bufferedReader().use { r -> CharArray(256_000).let { buf -> val n = r.read(buf); if (n > 0) String(buf, 0, n) else "" } }
                else f.readText()
            }.getOrDefault("")
        }
        isDirty = false
        isLoading = false
    }

    val highlightTransformation = remember(file.extension, finderColors.isDark) {
        SyntaxHighlightTransformation(file.extension, finderColors.isDark)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (isTv) Modifier.padding(horizontal = TvDimensions.overscanHorizontal, vertical = TvDimensions.overscanVertical)
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(finderColors.chromeSurface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isTv) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(shape = RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.Outlined.Close, "Close")
                }
            } else {
                MacTrafficLights(onClose = onClose)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${file.name}${if (isDirty) " •" else ""}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${file.extension.uppercase().ifBlank { "TEXT" }} • ${text.lines().size} lines",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            IconButton(
                enabled = undoStack.isNotEmpty(),
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        redoStack.add(text)
                        text = undoStack.removeAt(undoStack.lastIndex)
                        isDirty = true
                    }
                }
            ) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo") }

            IconButton(
                enabled = redoStack.isNotEmpty(),
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = {
                    if (redoStack.isNotEmpty()) {
                        undoStack.add(text)
                        text = redoStack.removeAt(redoStack.lastIndex)
                        isDirty = true
                    }
                }
            ) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo") }

            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { showFindReplace = !showFindReplace }
            ) {
                Icon(Icons.Outlined.FindReplace, "Find and Replace", tint = if (showFindReplace) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(
                enabled = isDirty,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = {
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            runCatching { File(file.path).writeText(text) }.isSuccess
                        }
                        if (saved) {
                            isDirty = false
                            onMessage("Saved ${file.name}")
                        } else {
                            onMessage("Failed to save ${file.name}")
                        }
                    }
                }
            ) { Icon(Icons.Outlined.Save, "Save", tint = if (isDirty) MaterialTheme.colorScheme.primary else finderColors.secondaryText) }
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        AnimatedVisibility(visible = showFindReplace) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(finderColors.chromeSurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = { findQuery = it },
                    label = { Text("Find") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                    modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp))
                )
                OutlinedTextField(
                    value = replaceQuery,
                    onValueChange = { replaceQuery = it },
                    label = { Text("Replace") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp))
                )
                Button(
                    enabled = findQuery.isNotEmpty(),
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp)),
                    onClick = {
                        val count = Regex.escape(findQuery).toRegex().findAll(text).count()
                        if (count > 0) {
                            undoStack.add(text)
                            redoStack.clear()
                            text = text.replace(findQuery, replaceQuery)
                            isDirty = true
                            onMessage("Replaced $count occurrence(s)")
                        } else {
                            onMessage("No matches found")
                        }
                    }
                ) { Text("All") }
            }
        }

        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading file...") }
        } else {
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            val lineCount = remember(text) { text.count { it == '\n' } + 1 }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
            ) {
                // Line numbers gutter
                Column(
                    modifier = Modifier
                        .width(if (isTv) 58.dp else 48.dp)
                        .fillMaxHeight()
                        .background(finderColors.chromeSurface)
                        .padding(vertical = 12.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    val gutterText = remember(lineCount) { (1..lineCount).joinToString("\n") }
                    Text(
                        text = gutterText,
                        style = monoStyle,
                        color = finderColors.secondaryText
                    )
                }
                VerticalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                BasicTextField(
                    value = text,
                    onValueChange = { updated ->
                        if (updated != text) {
                            if (undoStack.size > 60) undoStack.removeAt(0)
                            undoStack.add(text)
                            redoStack.clear()
                            text = updated
                            isDirty = true
                        }
                    },
                    textStyle = monoStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    visualTransformation = highlightTransformation,
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScroll)
                        .tvFocusRing(shape = RoundedCornerShape(6.dp))
                        .padding(12.dp)
                )
            }
        }
    }
}

private class SyntaxHighlightTransformation(private val extension: String, private val isDark: Boolean) : VisualTransformation {
    private val keywordColor = if (isDark) Color(0xFFFF7AB2) else Color(0xFF9B2393)
    private val stringColor = if (isDark) Color(0xFFFF8170) else Color(0xFFC41A16)
    private val commentColor = if (isDark) Color(0xFF6C7986) else Color(0xFF5D6C79)
    private val numberColor = if (isDark) Color(0xFFD0BF69) else Color(0xFF1C00CF)
    private val tagColor = if (isDark) Color(0xFF6BDFFF) else Color(0xFF007400)

    private val keywordRegex = Regex(
        "\\b(fun|val|var|class|interface|object|package|import|return|if|else|when|for|while|try|catch|private|public|internal|override|suspend|data|enum|sealed|def|async|await|const|let|function|export|from|true|false|null|None|True|False)\\b"
    )
    private val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
    private val commentRegex = Regex("//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->")
    private val tagRegex = Regex("</?[a-zA-Z0-9:_-]+|/?>")
    private val numberRegex = Regex("\\b\\d+(\\.\\d+)?\\b")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.length > 60_000) return TransformedText(text, OffsetMapping.Identity)
        val highlighted = buildAnnotatedString {
            append(raw)
            numberRegex.findAll(raw).forEach { addStyle(SpanStyle(color = numberColor), it.range.first, it.range.last + 1) }
            if (extension in setOf("html", "htm", "xml")) {
                tagRegex.findAll(raw).forEach { addStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1) }
            } else {
                keywordRegex.findAll(raw).forEach { addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1) }
            }
            stringRegex.findAll(raw).forEach { addStyle(SpanStyle(color = stringColor), it.range.first, it.range.last + 1) }
            commentRegex.findAll(raw).forEach { addStyle(SpanStyle(color = commentColor), it.range.first, it.range.last + 1) }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}
