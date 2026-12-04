package com.finderx.app.data.editor

import java.util.Locale

enum class SyntaxTokenType {
    KEYWORD,
    TYPE,
    STRING,
    COMMENT,
    NUMBER,
    ANNOTATION,
    TAG,
    PROPERTY
}

enum class SyntaxLanguage {
    KOTLIN_JAVA,
    JAVASCRIPT_TS,
    PYTHON,
    JSON,
    XML_HTML,
    SQL,
    SHELL_YAML,
    MARKDOWN,
    C_FAMILY,
    PLAIN
}

data class SyntaxSpan(
    val start: Int,
    val end: Int,
    val type: SyntaxTokenType
)

/**
 * Pure-JVM visible-range syntax highlighter and virtualization math for [CodeTextEditorScreen].
 *
 * Highlights only the requested character window (snapped to line boundaries) so multi-megabyte
 * files stay responsive during scrolling and typing without scanning the entire document.
 */
object CodeSyntaxHighlighter {

    private val kotlinJavaKeywords = Regex(
        "\\b(abstract|annotation|as|break|by|catch|class|companion|const|constructor|continue|crossinline|data|do|else|enum|expect|external|false|final|finally|for|fun|if|implements|import|in|infix|init|inline|inner|interface|internal|is|lateinit|new|noinline|null|object|open|operator|out|override|package|private|protected|public|reified|return|sealed|static|super|suspend|switch|synchronized|tailrec|this|throw|throws|true|try|typealias|val|var|vararg|void|when|while)\\b"
    )
    private val jsTsKeywords = Regex(
        "\\b(as|async|await|break|case|catch|class|const|continue|debugger|default|delete|do|else|enum|export|extends|false|finally|for|from|function|get|if|implements|import|in|instanceof|interface|let|new|null|of|package|private|protected|public|readonly|return|set|static|super|switch|this|throw|true|try|type|typeof|undefined|var|void|while|with|yield)\\b"
    )
    private val pythonKeywords = Regex(
        "\\b(and|as|assert|async|await|break|class|continue|def|del|elif|else|except|False|finally|for|from|global|if|import|in|is|lambda|None|nonlocal|not|or|pass|raise|return|True|try|while|with|yield)\\b"
    )
    private val sqlKeywords = Regex(
        "\\b(ADD|ALL|ALTER|AND|AS|ASC|BETWEEN|BY|CASE|CHECK|COLUMN|CONSTRAINT|CREATE|DATABASE|DEFAULT|DELETE|DESC|DISTINCT|DROP|ELSE|END|EXISTS|FOREIGN|FROM|FULL|GROUP|HAVING|IN|INDEX|INNER|INSERT|INTO|IS|JOIN|KEY|LEFT|LIKE|LIMIT|NOT|NULL|OFFSET|ON|OR|ORDER|OUTER|PRIMARY|RIGHT|SELECT|SET|TABLE|THEN|UNION|UNIQUE|UPDATE|VALUES|VIEW|WHEN|WHERE)\\b",
        RegexOption.IGNORE_CASE
    )
    private val shellYamlKeywords = Regex(
        "\\b(if|then|else|elif|fi|for|in|do|done|while|until|case|esac|function|return|export|local|readonly|set|unset|shift|exit|true|false|null|yes|no)\\b"
    )
    private val cFamilyKeywords = Regex(
        "\\b(auto|bool|break|case|catch|char|class|const|constexpr|continue|default|delete|do|double|else|enum|explicit|extern|false|float|for|friend|goto|if|inline|int|long|mutable|namespace|new|noexcept|nullptr|operator|override|private|protected|public|register|return|short|signed|sizeof|static|struct|switch|template|this|throw|true|try|typedef|typename|union|unsigned|using|virtual|void|volatile|while)\\b"
    )

    private val typeRegex = Regex("\\b[A-Z][A-Za-z0-9_]*\\b")
    private val numberRegex = Regex("\\b(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d+)?[fFdDlLuU]?)\\b")
    private val annotationRegex = Regex("@[A-Za-z_][A-Za-z0-9_]*")
    private val cPreprocessorRegex = Regex("(?m)^\\s*#[a-zA-Z_]+")
    private val stringDoubleSingleRegex = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*'")
    private val stringWithTemplateRegex = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*'|`(?:[^`\\\\]|\\\\.)*`")
    private val slashCommentRegex = Regex("//[^\\n]*|/\\*[\\s\\S]*?\\*/")
    private val hashCommentRegex = Regex("#[^\\n]*")
    private val sqlCommentRegex = Regex("--[^\\n]*|/\\*[\\s\\S]*?\\*/")
    private val xmlCommentRegex = Regex("<!--[\\s\\S]*?-->")
    private val xmlTagRegex = Regex("</?[A-Za-z_][A-Za-z0-9:._-]*|/?>")
    private val xmlAttrRegex = Regex("\\b[A-Za-z_:][A-Za-z0-9:._-]*(?=\\s*=)")
    private val jsonPropertyRegex = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"(?=\\s*:)")
    private val jsonLiteralRegex = Regex("\\b(true|false|null)\\b")
    private val yamlKeyRegex = Regex("(?m)^\\s*[A-Za-z0-9_.-]+(?=\\s*:)")
    private val mdHeadingRegex = Regex("(?m)^#{1,6}\\s+.*$")
    private val mdCodeRegex = Regex("`[^`\\n]+`")
    private val mdLinkRegex = Regex("\\[[^\\]\\n]+\\]\\([^)\\n]+\\)")

    fun languageForExtension(extension: String): SyntaxLanguage {
        return when (extension.trim().trimStart('.').lowercase(Locale.ROOT)) {
            "kt", "kts", "java", "groovy", "gradle" -> SyntaxLanguage.KOTLIN_JAVA
            "js", "mjs", "cjs", "jsx", "ts", "tsx" -> SyntaxLanguage.JAVASCRIPT_TS
            "py", "pyw" -> SyntaxLanguage.PYTHON
            "json", "jsonc" -> SyntaxLanguage.JSON
            "xml", "html", "htm", "xhtml", "svg", "plist", "aidl" -> SyntaxLanguage.XML_HTML
            "sql" -> SyntaxLanguage.SQL
            "sh", "bash", "zsh", "yml", "yaml", "toml", "properties", "env", "conf", "ini" -> SyntaxLanguage.SHELL_YAML
            "md", "markdown" -> SyntaxLanguage.MARKDOWN
            "c", "h", "cpp", "cc", "cxx", "hpp", "cs", "go", "rs", "swift", "dart" -> SyntaxLanguage.C_FAMILY
            else -> SyntaxLanguage.PLAIN
        }
    }

    /**
     * Builds an [IntArray] mapping each 0-based logical line index to its starting character offset.
     */
    fun computeLineStartOffsets(text: CharSequence): IntArray {
        var lineCount = 1
        for (i in 0 until text.length) {
            if (text[i] == '\n') lineCount++
        }
        val starts = IntArray(lineCount)
        starts[0] = 0
        var idx = 1
        for (i in 0 until text.length) {
            if (text[i] == '\n' && idx < lineCount) {
                starts[idx++] = i + 1
            }
        }
        return starts
    }

    /**
     * Computes the 0-based inclusive visible line range given a vertical scroll position, viewport
     * height, line height, and overscan padding.
     */
    fun computeVisibleLineWindow(
        scrollY: Int,
        viewportHeightPx: Int,
        lineHeightPx: Float,
        totalLines: Int,
        overscanLines: Int = 24
    ): IntRange {
        if (totalLines <= 0) return IntRange.EMPTY
        val safeLineHeight = lineHeightPx.coerceAtLeast(1f)
        val safeViewport = viewportHeightPx.coerceAtLeast(safeLineHeight.toInt())
        val firstVisible = (scrollY.coerceAtLeast(0) / safeLineHeight).toInt()
        val visibleCount = (safeViewport / safeLineHeight).toInt() + 2
        val start = (firstVisible - overscanLines).coerceIn(0, totalLines - 1)
        val end = (firstVisible + visibleCount + overscanLines).coerceIn(start, totalLines - 1)
        return start..end
    }

    /**
     * Maps a 0-based inclusive [lineRange] to a 0-based inclusive character index range in the
     * underlying document.
     */
    fun charRangeForLines(
        lineStartOffsets: IntArray,
        textLength: Int,
        lineRange: IntRange
    ): IntRange {
        if (textLength <= 0 || lineStartOffsets.isEmpty() || lineRange.isEmpty()) return IntRange.EMPTY
        val firstLine = lineRange.first.coerceIn(0, lineStartOffsets.lastIndex)
        val lastLine = lineRange.last.coerceIn(firstLine, lineStartOffsets.lastIndex)
        val startChar = lineStartOffsets[firstLine].coerceIn(0, textLength - 1)
        val endCharExclusive = if (lastLine + 1 < lineStartOffsets.size) {
            lineStartOffsets[lastLine + 1]
        } else {
            textLength
        }
        val endChar = (endCharExclusive - 1).coerceIn(startChar, textLength - 1)
        return startChar..endChar
    }

    /**
     * Highlights a single line (used by the virtualized LazyColumn chunked reader).
     */
    fun highlightLine(line: String, extension: String): List<SyntaxSpan> {
        if (line.isEmpty()) return emptyList()
        return highlightRange(line, 0, line.length, extension)
    }

    /**
     * Highlights only `[startOffset, endOffset)` (automatically snapped to full line boundaries so
     * tokens at viewport edges are never clipped). Returns non-overlapping spans sorted by start.
     */
    fun highlightRange(
        text: CharSequence,
        startOffset: Int = 0,
        endOffset: Int = text.length,
        extension: String = ""
    ): List<SyntaxSpan> {
        val len = text.length
        if (len == 0) return emptyList()
        val language = languageForExtension(extension)
        if (language == SyntaxLanguage.PLAIN) return emptyList()

        val clampedStart = startOffset.coerceIn(0, len)
        val clampedEnd = endOffset.coerceIn(clampedStart, len)
        if (clampedStart == clampedEnd) return emptyList()

        // Snap to enclosing line boundaries
        var snappedStart = clampedStart
        while (snappedStart > 0 && text[snappedStart - 1] != '\n') {
            snappedStart--
        }
        var snappedEnd = clampedEnd
        while (snappedEnd < len && text[snappedEnd] != '\n') {
            snappedEnd++
        }

        val slice = text.subSequence(snappedStart, snappedEnd).toString()
        val candidates = ArrayList<PrioritizedSpan>(64)

        fun collect(regex: Regex, type: SyntaxTokenType, priority: Int) {
            regex.findAll(slice).forEach { match ->
                val s = snappedStart + match.range.first
                val e = snappedStart + match.range.last + 1
                if (e > s) {
                    candidates += PrioritizedSpan(s, e, type, priority)
                }
            }
        }

        when (language) {
            SyntaxLanguage.KOTLIN_JAVA -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(typeRegex, SyntaxTokenType.TYPE, 2)
                collect(kotlinJavaKeywords, SyntaxTokenType.KEYWORD, 3)
                collect(annotationRegex, SyntaxTokenType.ANNOTATION, 4)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 5)
                collect(slashCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.JAVASCRIPT_TS -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(typeRegex, SyntaxTokenType.TYPE, 2)
                collect(jsTsKeywords, SyntaxTokenType.KEYWORD, 3)
                collect(annotationRegex, SyntaxTokenType.ANNOTATION, 4)
                collect(stringWithTemplateRegex, SyntaxTokenType.STRING, 5)
                collect(slashCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.PYTHON -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(typeRegex, SyntaxTokenType.TYPE, 2)
                collect(pythonKeywords, SyntaxTokenType.KEYWORD, 3)
                collect(annotationRegex, SyntaxTokenType.ANNOTATION, 4)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 5)
                collect(hashCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.JSON -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(jsonLiteralRegex, SyntaxTokenType.KEYWORD, 2)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 4)
                collect(jsonPropertyRegex, SyntaxTokenType.PROPERTY, 5)
                collect(slashCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.XML_HTML -> {
                collect(xmlAttrRegex, SyntaxTokenType.PROPERTY, 2)
                collect(xmlTagRegex, SyntaxTokenType.TAG, 3)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 5)
                collect(xmlCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.SQL -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(sqlKeywords, SyntaxTokenType.KEYWORD, 3)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 5)
                collect(sqlCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.SHELL_YAML -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(shellYamlKeywords, SyntaxTokenType.KEYWORD, 2)
                collect(yamlKeyRegex, SyntaxTokenType.PROPERTY, 3)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 5)
                collect(hashCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.MARKDOWN -> {
                collect(mdLinkRegex, SyntaxTokenType.TAG, 2)
                collect(mdCodeRegex, SyntaxTokenType.STRING, 4)
                collect(mdHeadingRegex, SyntaxTokenType.KEYWORD, 5)
            }
            SyntaxLanguage.C_FAMILY -> {
                collect(numberRegex, SyntaxTokenType.NUMBER, 1)
                collect(typeRegex, SyntaxTokenType.TYPE, 2)
                collect(cFamilyKeywords, SyntaxTokenType.KEYWORD, 3)
                collect(cPreprocessorRegex, SyntaxTokenType.ANNOTATION, 4)
                collect(stringDoubleSingleRegex, SyntaxTokenType.STRING, 5)
                collect(slashCommentRegex, SyntaxTokenType.COMMENT, 6)
            }
            SyntaxLanguage.PLAIN -> Unit
        }

        return resolveNonOverlappingSpans(candidates)
    }

    private data class PrioritizedSpan(
        val start: Int,
        val end: Int,
        val type: SyntaxTokenType,
        val priority: Int
    )

    private fun resolveNonOverlappingSpans(candidates: List<PrioritizedSpan>): List<SyntaxSpan> {
        if (candidates.isEmpty()) return emptyList()
        // Higher priority wins; on tie, earlier start then longer span wins.
        val sortedByPriority = candidates.sortedWith(
            compareByDescending<PrioritizedSpan> { it.priority }
                .thenBy { it.start }
                .thenByDescending { it.end - it.start }
        )
        val accepted = ArrayList<SyntaxSpan>(sortedByPriority.size)
        for (cand in sortedByPriority) {
            var overlaps = false
            for (existing in accepted) {
                if (cand.start < existing.end && existing.start < cand.end) {
                    overlaps = true
                    break
                }
            }
            if (!overlaps) {
                accepted += SyntaxSpan(cand.start, cand.end, cand.type)
            }
        }
        accepted.sortBy { it.start }
        return accepted
    }
}
