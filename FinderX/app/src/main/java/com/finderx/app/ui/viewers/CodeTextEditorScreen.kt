package com.finderx.app.ui.viewers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.finderx.app.data.editor.ChunkSearchHit
import com.finderx.app.data.editor.ChunkedTextFileReader
import com.finderx.app.data.editor.CodeSyntaxHighlighter
import com.finderx.app.data.editor.SyntaxTokenType
import com.finderx.app.data.editor.TextChunkPage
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
import java.util.Locale
import kotlin.math.roundToInt

private data class SyntaxPalette(
    val keyword: Color,
    val type: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val annotation: Color,
    val tag: Color,
    val property: Color,
    val searchHighlightBg: Color
)

private fun syntaxPaletteFor(isDark: Boolean): SyntaxPalette = if (isDark) {
    SyntaxPalette(
        keyword = Color(0xFFFF7AB2),
        type = Color(0xFF9EF1DD),
        string = Color(0xFFFF8170),
        comment = Color(0xFF7F8C98),
        number = Color(0xFFD0BF69),
        annotation = Color(0xFFFFA14F),
        tag = Color(0xFF6BDFFF),
        property = Color(0xFF83C9BC),
        searchHighlightBg = Color(0x66FFD60A)
    )
} else {
    SyntaxPalette(
        keyword = Color(0xFF9B2393),
        type = Color(0xFF3900A0),
        string = Color(0xFFC41A16),
        comment = Color(0xFF5D6C79),
        number = Color(0xFF1C00CF),
        annotation = Color(0xFF643820),
        tag = Color(0xFF007400),
        property = Color(0xFF326D74),
        searchHighlightBg = Color(0x66FFCC00)
    )
}

private fun SyntaxPalette.styleFor(type: SyntaxTokenType): SpanStyle = when (type) {
    SyntaxTokenType.KEYWORD -> SpanStyle(color = keyword, fontWeight = FontWeight.SemiBold)
    SyntaxTokenType.TYPE -> SpanStyle(color = this.type)
    SyntaxTokenType.STRING -> SpanStyle(color = string)
    SyntaxTokenType.COMMENT -> SpanStyle(color = comment)
    SyntaxTokenType.NUMBER -> SpanStyle(color = number)
    SyntaxTokenType.ANNOTATION -> SpanStyle(color = annotation)
    SyntaxTokenType.TAG -> SpanStyle(color = tag, fontWeight = FontWeight.Medium)
    SyntaxTokenType.PROPERTY -> SpanStyle(color = property)
}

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
    val palette = remember(finderColors.isDark) { syntaxPaletteFor(finderColors.isDark) }
    val scope = rememberCoroutineScope()

    var isLoading by remember(file.path) { mutableStateOf(true) }
    var isLargeChunkedMode by remember(file.path) { mutableStateOf(false) }
    var wordWrap by remember(file.path) { mutableStateOf(false) }

    // Normal editable file state (< 5 MB)
    var text by remember(file.path) { mutableStateOf("") }
    var isDirty by remember(file.path) { mutableStateOf(false) }
    var showFindReplace by remember(file.path) { mutableStateOf(false) }
    var findQuery by remember(file.path) { mutableStateOf("") }
    var replaceQuery by remember(file.path) { mutableStateOf("") }
    val undoStack = remember(file.path) { mutableStateListOf<String>() }
    val redoStack = remember(file.path) { mutableStateListOf<String>() }

    // Large chunked read-only state (>= 5 MB)
    var currentChunkPage by remember(file.path) { mutableStateOf<TextChunkPage?>(null) }
    var currentChunkIndex by remember(file.path) { mutableIntStateOf(0) }
    var isSearchingChunks by remember(file.path) { mutableStateOf(false) }
    var chunkSearchHits by remember(file.path) { mutableStateOf<List<ChunkSearchHit>>(emptyList()) }
    var activeHitIndex by remember(file.path) { mutableIntStateOf(-1) }
    var pendingScrollToLineInChunk by remember(file.path) { mutableStateOf<Int?>(null) }

    LaunchedEffect(file.path) {
        isLoading = true
        val targetFile = File(file.path)
        val large = withContext(Dispatchers.IO) { ChunkedTextFileReader.isLargeFile(targetFile) }
        isLargeChunkedMode = large
        if (large) {
            currentChunkIndex = 0
            chunkSearchHits = emptyList()
            activeHitIndex = -1
            currentChunkPage = withContext(Dispatchers.IO) {
                runCatching { ChunkedTextFileReader.readChunk(targetFile, 0) }.getOrNull()
            }
            text = ""
            isDirty = false
        } else {
            currentChunkPage = null
            text = withContext(Dispatchers.IO) {
                runCatching { targetFile.readText() }.getOrDefault("")
            }
            isDirty = false
        }
        isLoading = false
    }

    fun loadChunk(index: Int, scrollToLine: Int? = null) {
        scope.launch {
            isLoading = true
            val page = withContext(Dispatchers.IO) {
                runCatching { ChunkedTextFileReader.readChunk(File(file.path), index) }.getOrNull()
            }
            if (page != null) {
                currentChunkPage = page
                currentChunkIndex = page.chunkIndex
                pendingScrollToLineInChunk = scrollToLine
            } else {
                onMessage("Could not read chunk ${index + 1}")
            }
            isLoading = false
        }
    }

    val lineStartOffsets = remember(text) {
        if (isLargeChunkedMode) IntArray(0) else CodeSyntaxHighlighter.computeLineStartOffsets(text)
    }
    val editableLineCount = if (lineStartOffsets.isEmpty()) 1 else lineStartOffsets.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (isTv) Modifier.padding(horizontal = TvDimensions.overscanHorizontal, vertical = TvDimensions.overscanVertical)
                else Modifier
            )
    ) {
        // Top macOS-styled Chrome Bar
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${file.name}${if (isDirty && !isLargeChunkedMode) " •" else ""}",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isLargeChunkedMode) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = "Read-only large file mode",
                            tint = finderColors.secondaryText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                val subtitle = if (isLargeChunkedMode) {
                    val page = currentChunkPage
                    val sizeMb = String.format(Locale.US, "%.1f MB", (page?.fileSizeBytes ?: file.size) / (1024.0 * 1024.0))
                    val chunkInfo = if (page != null) "Chunk ${page.chunkIndex + 1}/${page.totalChunks}" else "Loading…"
                    "${file.extension.uppercase(Locale.ROOT).ifBlank { "TEXT" }} • Read-Only ($sizeMb) • $chunkInfo"
                } else {
                    "${file.extension.uppercase(Locale.ROOT).ifBlank { "TEXT" }} • $editableLineCount lines"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { wordWrap = !wordWrap }
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.WrapText,
                    contentDescription = "Toggle Word Wrap",
                    tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }

            if (!isLargeChunkedMode) {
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
            }

            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { showFindReplace = !showFindReplace }
            ) {
                Icon(
                    if (isLargeChunkedMode) Icons.Outlined.Search else Icons.Outlined.FindReplace,
                    contentDescription = if (isLargeChunkedMode) "Search File" else "Find and Replace",
                    tint = if (showFindReplace) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }

            if (!isLargeChunkedMode) {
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
                ) {
                    Icon(
                        Icons.Outlined.Save,
                        "Save",
                        tint = if (isDirty) MaterialTheme.colorScheme.primary else finderColors.secondaryText
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        // Find / Replace (editable) or Streaming Search (5MB+ read-only)
        AnimatedVisibility(visible = showFindReplace) {
            if (isLargeChunkedMode) {
                ChunkSearchBar(
                    query = findQuery,
                    onQueryChange = { findQuery = it },
                    isSearching = isSearchingChunks,
                    hits = chunkSearchHits,
                    activeHitIndex = activeHitIndex,
                    onSearch = {
                        if (findQuery.isNotEmpty()) {
                            scope.launch {
                                isSearchingChunks = true
                                val found = withContext(Dispatchers.IO) {
                                    ChunkedTextFileReader.searchStreaming(
                                        file = File(file.path),
                                        query = findQuery,
                                        ignoreCase = true,
                                        maxHits = 200
                                    )
                                }
                                chunkSearchHits = found
                                activeHitIndex = if (found.isNotEmpty()) 0 else -1
                                isSearchingChunks = false
                                if (found.isNotEmpty()) {
                                    val first = found.first()
                                    if (first.chunkIndex == currentChunkIndex) {
                                        pendingScrollToLineInChunk = first.lineIndexInChunk
                                    } else {
                                        loadChunk(first.chunkIndex, first.lineIndexInChunk)
                                    }
                                    onMessage("Found ${found.size} match(es)")
                                } else {
                                    onMessage("No matches found")
                                }
                            }
                        }
                    },
                    onSelectHit = { idx ->
                        val hit = chunkSearchHits.getOrNull(idx) ?: return@ChunkSearchBar
                        activeHitIndex = idx
                        if (hit.chunkIndex == currentChunkIndex) {
                            pendingScrollToLineInChunk = hit.lineIndexInChunk
                        } else {
                            loadChunk(hit.chunkIndex, hit.lineIndexInChunk)
                        }
                    }
                )
            } else {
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
        }

        if (isLoading && currentChunkPage == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    Text("Loading file…", style = MaterialTheme.typography.bodyMedium, color = finderColors.secondaryText)
                }
            }
        } else if (isLargeChunkedMode && currentChunkPage != null) {
            val page = currentChunkPage!!
            ChunkedReadOnlyViewer(
                page = page,
                extension = file.extension,
                monoStyle = monoStyle,
                palette = palette,
                wordWrap = wordWrap,
                findQuery = findQuery,
                isLoadingChunk = isLoading,
                pendingScrollToLine = pendingScrollToLineInChunk,
                onConsumedScroll = { pendingScrollToLineInChunk = null },
                onLoadChunk = { targetIdx -> loadChunk(targetIdx) },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            VirtualizedEditableCodeArea(
                text = text,
                lineStartOffsets = lineStartOffsets,
                extension = file.extension,
                monoStyle = monoStyle,
                palette = palette,
                wordWrap = wordWrap,
                findQuery = findQuery,
                isTv = isTv,
                onTextChange = { updated ->
                    if (updated != text) {
                        if (undoStack.size > 60) undoStack.removeAt(0)
                        undoStack.add(text)
                        redoStack.clear()
                        text = updated
                        isDirty = true
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun VirtualizedEditableCodeArea(
    text: String,
    lineStartOffsets: IntArray,
    extension: String,
    monoStyle: androidx.compose.ui.text.TextStyle,
    palette: SyntaxPalette,
    wordWrap: Boolean,
    findQuery: String,
    isTv: Boolean,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val finderColors = LocalFinderColors.current
    val density = LocalDensity.current
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val lineCount = lineStartOffsets.size.coerceAtLeast(1)
    val lineHeightPx = with(density) { monoStyle.lineHeight.toPx() }.coerceAtLeast(16f)
    val topPaddingPx = with(density) { 12.dp.toPx() }
    val digits = lineCount.toString().length.coerceAtLeast(3)
    val gutterWidth = ((if (isTv) 12 else 9) * digits + 18).dp

    // Exact visible lines for the virtualized gutter (only ~40-80 composables mounted regardless of file size)
    val visibleGutterLines by remember(lineCount, lineHeightPx) {
        derivedStateOf {
            CodeSyntaxHighlighter.computeVisibleLineWindow(
                scrollY = vScroll.value,
                viewportHeightPx = viewportHeightPx,
                lineHeightPx = lineHeightPx,
                totalLines = lineCount,
                overscanLines = 12
            )
        }
    }

    // Quantized visible char window for syntax highlighting so smooth scrolling doesn't re-tokenize every pixel
    val highlightCharRange by remember(lineStartOffsets, text.length, lineHeightPx) {
        derivedStateOf {
            val rawWindow = CodeSyntaxHighlighter.computeVisibleLineWindow(
                scrollY = vScroll.value,
                viewportHeightPx = viewportHeightPx,
                lineHeightPx = lineHeightPx,
                totalLines = lineCount,
                overscanLines = 48
            )
            if (rawWindow.isEmpty()) {
                IntRange.EMPTY
            } else {
                val snappedStart = (rawWindow.first / 20) * 20
                val snappedEnd = (((rawWindow.last / 20) + 1) * 20).coerceAtMost(lineCount - 1)
                CodeSyntaxHighlighter.charRangeForLines(lineStartOffsets, text.length, snappedStart..snappedEnd)
            }
        }
    }

    val visualTransformation = remember(extension, palette, highlightCharRange, findQuery) {
        VisibleRangeSyntaxTransformation(
            extension = extension,
            palette = palette,
            visibleCharRange = highlightCharRange,
            findQuery = findQuery
        )
    }

    Row(
        modifier = modifier.onSizeChanged { viewportHeightPx = it.height }
    ) {
        // Virtualized Line Gutter: renders ONLY the currently visible lines aligned to scroll position
        Box(
            modifier = Modifier
                .width(gutterWidth)
                .fillMaxHeight()
                .background(finderColors.chromeSurface)
                .clipToBounds()
        ) {
            if (!visibleGutterLines.isEmpty()) {
                val layout = textLayoutResult
                for (lineIdx in visibleGutterLines) {
                    val yPx = if (layout != null && lineIdx < lineStartOffsets.size) {
                        val charOffset = lineStartOffsets[lineIdx].coerceIn(0, text.length)
                        val visualLine = runCatching { layout.getLineForOffset(charOffset) }.getOrElse { lineIdx }
                        val safeVisualLine = visualLine.coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
                        (layout.getLineTop(safeVisualLine) + topPaddingPx - vScroll.value).roundToInt()
                    } else {
                        (lineIdx * lineHeightPx + topPaddingPx - vScroll.value).roundToInt()
                    }

                    Text(
                        text = (lineIdx + 1).toString(),
                        style = monoStyle,
                        color = finderColors.secondaryText,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, yPx) }
                            .padding(end = 8.dp)
                    )
                }
            }
        }

        VerticalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(vScroll)
                .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
        ) {
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = monoStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = visualTransformation,
                onTextLayout = { textLayoutResult = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusRing(shape = RoundedCornerShape(6.dp))
                    .padding(12.dp)
            )
        }
    }
}

@Composable
private fun ChunkedReadOnlyViewer(
    page: TextChunkPage,
    extension: String,
    monoStyle: androidx.compose.ui.text.TextStyle,
    palette: SyntaxPalette,
    wordWrap: Boolean,
    findQuery: String,
    isLoadingChunk: Boolean,
    pendingScrollToLine: Int?,
    onConsumedScroll: () -> Unit,
    onLoadChunk: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()

    LaunchedEffect(page.chunkIndex, pendingScrollToLine) {
        val target = pendingScrollToLine
        if (target != null) {
            listState.scrollToItem(target.coerceIn(0, (page.lines.size - 1).coerceAtLeast(0)))
            onConsumedScroll()
        } else {
            listState.scrollToItem(0)
        }
    }

    val maxLineNum = page.startingLineNumber + page.lines.size.toLong()
    val digits = maxLineNum.toString().length.coerceAtLeast(4)
    val gutterWidth = ((if (isTv) 12 else 9) * digits + 18).dp

    Column(modifier = modifier) {
        // Read-only notice banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = "Large file (${formatByteRange(page.startByteOffset, page.endByteOffset, page.fileSizeBytes)}) opened in chunked read-only mode for smooth viewing.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = page.lines,
                    key = { idx, _ -> "${page.chunkIndex}_$idx" }
                ) { idx, line ->
                    val lineNumber = page.startingLineNumber + idx.toLong()
                    val highlightedLine = remember(line, extension, palette, findQuery) {
                        buildHighlightedLine(line, extension, palette, findQuery)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = lineNumber.toString(),
                            style = monoStyle,
                            color = finderColors.secondaryText,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .width(gutterWidth)
                                .background(finderColors.chromeSurface)
                                .padding(horizontal = 8.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = highlightedLine,
                            style = monoStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                            softWrap = wordWrap,
                            maxLines = if (wordWrap) Int.MAX_VALUE else 1,
                            modifier = Modifier
                                .weight(1f)
                                .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                        )
                    }
                }
            }

            if (isLoadingChunk) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                }
            }
        }

        // Chunk Pagination Footer
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(finderColors.chromeSurface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                enabled = page.hasPrevious && !isLoadingChunk,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { onLoadChunk(0) }
            ) { Icon(Icons.Outlined.FirstPage, "First Chunk") }

            IconButton(
                enabled = page.hasPrevious && !isLoadingChunk,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { onLoadChunk((page.chunkIndex - 1).coerceAtLeast(0)) }
            ) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous Chunk") }

            if (page.totalChunks > 1) {
                var sliderPos by remember(page.chunkIndex) { mutableStateOf(page.chunkIndex.toFloat()) }
                Slider(
                    value = sliderPos,
                    onValueChange = { sliderPos = it },
                    onValueChangeFinished = {
                        val target = sliderPos.roundToInt().coerceIn(0, page.totalChunks - 1)
                        if (target != page.chunkIndex) onLoadChunk(target)
                    },
                    valueRange = 0f..(page.totalChunks - 1).toFloat(),
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(Modifier.weight(1f))
            }

            Text(
                text = "${page.chunkIndex + 1} / ${page.totalChunks}",
                style = MaterialTheme.typography.labelMedium,
                color = finderColors.secondaryText
            )

            IconButton(
                enabled = page.hasNext && !isLoadingChunk,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { onLoadChunk((page.chunkIndex + 1).coerceAtMost(page.totalChunks - 1)) }
            ) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next Chunk") }

            IconButton(
                enabled = page.hasNext && !isLoadingChunk,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { onLoadChunk(page.totalChunks - 1) }
            ) { Icon(Icons.Outlined.LastPage, "Last Chunk") }
        }
    }
}

@Composable
private fun ChunkSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isSearching: Boolean,
    hits: List<ChunkSearchHit>,
    activeHitIndex: Int,
    onSearch: () -> Unit,
    onSelectHit: (Int) -> Unit
) {
    val finderColors = LocalFinderColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(finderColors.chromeSurface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                label = { Text("Search across entire file") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.weight(1f).tvFocusRing(shape = RoundedCornerShape(8.dp))
            )
            Button(
                enabled = query.isNotEmpty() && !isSearching,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp)),
                onClick = onSearch
            ) {
                Text(if (isSearching) "Searching…" else "Find")
            }
        }
        if (hits.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val displayIdx = if (activeHitIndex in hits.indices) activeHitIndex + 1 else 1
                val activeHit = hits.getOrNull(activeHitIndex.coerceIn(0, hits.lastIndex))
                Text(
                    text = "Match $displayIdx/${hits.size}" + (activeHit?.let { " • Line ${it.lineNumber} (Chunk ${it.chunkIndex + 1})" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = finderColors.secondaryText,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Prev",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .tvFocusRing(shape = RoundedCornerShape(6.dp))
                        .clickable {
                            val prev = if (activeHitIndex <= 0) hits.lastIndex else activeHitIndex - 1
                            onSelectHit(prev)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    text = "Next",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .tvFocusRing(shape = RoundedCornerShape(6.dp))
                        .clickable {
                            val next = if (activeHitIndex + 1 >= hits.size) 0 else activeHitIndex + 1
                            onSelectHit(next)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private class VisibleRangeSyntaxTransformation(
    private val extension: String,
    private val palette: SyntaxPalette,
    private val visibleCharRange: IntRange,
    private val findQuery: String
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty() || visibleCharRange.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val start = visibleCharRange.first.coerceIn(0, raw.length)
        val end = (visibleCharRange.last + 1).coerceIn(start, raw.length)
        if (end <= start) return TransformedText(text, OffsetMapping.Identity)

        val spans = CodeSyntaxHighlighter.highlightRange(
            text = raw,
            startOffset = start,
            endOffset = end,
            extension = extension
        )

        val highlighted = buildAnnotatedString {
            append(raw)
            for (span in spans) {
                addStyle(palette.styleFor(span.type), span.start, span.end)
            }
            if (findQuery.isNotEmpty()) {
                var searchFrom = start
                while (searchFrom < end) {
                    val idx = raw.indexOf(findQuery, startIndex = searchFrom, ignoreCase = true)
                    if (idx < 0 || idx >= end) break
                    val matchEnd = (idx + findQuery.length).coerceAtMost(raw.length)
                    addStyle(SpanStyle(background = palette.searchHighlightBg), idx, matchEnd)
                    searchFrom = matchEnd
                }
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

private fun buildHighlightedLine(
    line: String,
    extension: String,
    palette: SyntaxPalette,
    findQuery: String
): AnnotatedString {
    if (line.isEmpty()) return AnnotatedString("")
    val spans = CodeSyntaxHighlighter.highlightLine(line, extension)
    return buildAnnotatedString {
        append(line)
        for (span in spans) {
            addStyle(palette.styleFor(span.type), span.start, span.end)
        }
        if (findQuery.isNotEmpty()) {
            var from = 0
            while (from < line.length) {
                val idx = line.indexOf(findQuery, startIndex = from, ignoreCase = true)
                if (idx < 0) break
                val end = (idx + findQuery.length).coerceAtMost(line.length)
                addStyle(SpanStyle(background = palette.searchHighlightBg), idx, end)
                from = end
            }
        }
    }
}

private fun formatByteRange(start: Long, end: Long, total: Long): String {
    fun fmt(b: Long): String = when {
        b >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", b / (1024.0 * 1024.0))
        b >= 1024L -> String.format(Locale.US, "%.1f KB", b / 1024.0)
        else -> "$b B"
    }
    return "${fmt(start)}–${fmt(end)} / ${fmt(total)}"
}
