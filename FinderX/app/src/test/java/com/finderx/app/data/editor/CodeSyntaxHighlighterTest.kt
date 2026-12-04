package com.finderx.app.data.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeSyntaxHighlighterTest {

    @Test
    fun languageDetectionMapsKnownExtensionsAndFallsBackToPlain() {
        assertEquals(SyntaxLanguage.KOTLIN_JAVA, CodeSyntaxHighlighter.languageForExtension("kt"))
        assertEquals(SyntaxLanguage.KOTLIN_JAVA, CodeSyntaxHighlighter.languageForExtension(".JAVA"))
        assertEquals(SyntaxLanguage.JAVASCRIPT_TS, CodeSyntaxHighlighter.languageForExtension("tsx"))
        assertEquals(SyntaxLanguage.PYTHON, CodeSyntaxHighlighter.languageForExtension("py"))
        assertEquals(SyntaxLanguage.JSON, CodeSyntaxHighlighter.languageForExtension("json"))
        assertEquals(SyntaxLanguage.XML_HTML, CodeSyntaxHighlighter.languageForExtension("xml"))
        assertEquals(SyntaxLanguage.SQL, CodeSyntaxHighlighter.languageForExtension("sql"))
        assertEquals(SyntaxLanguage.SHELL_YAML, CodeSyntaxHighlighter.languageForExtension("yml"))
        assertEquals(SyntaxLanguage.MARKDOWN, CodeSyntaxHighlighter.languageForExtension("md"))
        assertEquals(SyntaxLanguage.C_FAMILY, CodeSyntaxHighlighter.languageForExtension("rs"))
        assertEquals(SyntaxLanguage.PLAIN, CodeSyntaxHighlighter.languageForExtension("txt"))
    }

    @Test
    fun highlightKotlinPrioritizesCommentsAndStringsOverKeywords() {
        val code = """
            @Suppress("UNUSED")
            fun greet(name: String): Int { // return "inside comment"
                val msg = "fun class 123"
                return 42
            }
        """.trimIndent()

        val spans = CodeSyntaxHighlighter.highlightRange(code, 0, code.length, "kt")
        assertTrue(spans.isNotEmpty())

        // Verify spans are strictly sorted and non-overlapping
        for (i in 1 until spans.size) {
            assertTrue(
                "Spans overlapped: ${spans[i - 1]} vs ${spans[i]}",
                spans[i].start >= spans[i - 1].end
            )
        }

        fun tokenOf(substring: String): SyntaxTokenType? {
            val idx = code.indexOf(substring)
            return spans.firstOrNull { idx in it.start until it.end }?.type
        }

        assertEquals(SyntaxTokenType.ANNOTATION, tokenOf("@Suppress"))
        assertEquals(SyntaxTokenType.KEYWORD, tokenOf("fun greet"))
        assertEquals(SyntaxTokenType.TYPE, tokenOf("String"))
        assertEquals(SyntaxTokenType.COMMENT, tokenOf("// return"))
        // Keywords inside comments or strings must stay COMMENT / STRING
        assertEquals(SyntaxTokenType.COMMENT, tokenOf("inside comment"))
        assertEquals(SyntaxTokenType.STRING, tokenOf("fun class 123"))
        assertEquals(SyntaxTokenType.NUMBER, tokenOf("42"))
    }

    @Test
    fun highlightRangeOnlyScansRequestedVisibleWindowAndSnapsToLines() {
        val lines = (1..200).map { i -> "val item$i = $i // line $i" }
        val doc = lines.joinToString("\n")
        val lineStarts = CodeSyntaxHighlighter.computeLineStartOffsets(doc)
        assertEquals(200, lineStarts.size)

        // Request only lines 50..55 (0-based)
        val charRange = CodeSyntaxHighlighter.charRangeForLines(lineStarts, doc.length, 50..55)
        // Deliberately pass a mid-line offset to verify line-snapping
        val spans = CodeSyntaxHighlighter.highlightRange(
            text = doc,
            startOffset = charRange.first + 4,
            endOffset = charRange.last - 3,
            extension = "kt"
        )
        assertTrue(spans.isNotEmpty())
        // Nothing from line 0 or line 199 should be tokenized
        assertTrue(spans.all { it.start >= lineStarts[50] && it.end <= lineStarts[56] })
        // Line 50's leading "val" must still be highlighted because startOffset snapped to line start
        val firstLineVal = spans.first()
        assertEquals(lineStarts[50], firstLineVal.start)
        assertEquals(SyntaxTokenType.KEYWORD, firstLineVal.type)
    }

    @Test
    fun highlightJsonXmlAndSqlProduceExpectedTokenTypes() {
        val json = """{"enabled": true, "count": 99, "label": "ok"}"""
        val jsonSpans = CodeSyntaxHighlighter.highlightLine(json, "json")
        assertTrue(jsonSpans.any { it.type == SyntaxTokenType.PROPERTY && json.substring(it.start, it.end) == "\"enabled\"" })
        assertTrue(jsonSpans.any { it.type == SyntaxTokenType.KEYWORD && json.substring(it.start, it.end) == "true" })
        assertTrue(jsonSpans.any { it.type == SyntaxTokenType.NUMBER && json.substring(it.start, it.end) == "99" })
        assertTrue(jsonSpans.any { it.type == SyntaxTokenType.STRING && json.substring(it.start, it.end) == "\"ok\"" })

        val xml = """<manifest package="com.finderx.app"><!-- ok --></manifest>"""
        val xmlSpans = CodeSyntaxHighlighter.highlightLine(xml, "xml")
        assertTrue(xmlSpans.any { it.type == SyntaxTokenType.TAG })
        assertTrue(xmlSpans.any { it.type == SyntaxTokenType.PROPERTY && xml.substring(it.start, it.end) == "package" })
        assertTrue(xmlSpans.any { it.type == SyntaxTokenType.STRING })
        assertTrue(xmlSpans.any { it.type == SyntaxTokenType.COMMENT })

        val sql = "SELECT id FROM files WHERE size > 1024 -- filter"
        val sqlSpans = CodeSyntaxHighlighter.highlightLine(sql, "sql")
        assertTrue(sqlSpans.any { it.type == SyntaxTokenType.KEYWORD && sql.substring(it.start, it.end) == "SELECT" })
        assertTrue(sqlSpans.any { it.type == SyntaxTokenType.NUMBER && sql.substring(it.start, it.end) == "1024" })
        assertTrue(sqlSpans.any { it.type == SyntaxTokenType.COMMENT })
    }

    @Test
    fun visibleLineWindowClampsAndComputesVirtualRange() {
        val windowTop = CodeSyntaxHighlighter.computeVisibleLineWindow(
            scrollY = 0,
            viewportHeightPx = 500,
            lineHeightPx = 25f,
            totalLines = 10_000,
            overscanLines = 10
        )
        assertEquals(0, windowTop.first)
        assertEquals(32, windowTop.last) // 20 visible + 2 + 10 overscan

        val windowMiddle = CodeSyntaxHighlighter.computeVisibleLineWindow(
            scrollY = 25_000, // line 1000
            viewportHeightPx = 500,
            lineHeightPx = 25f,
            totalLines = 10_000,
            overscanLines = 15
        )
        assertEquals(985, windowMiddle.first)
        assertEquals(1037, windowMiddle.last)

        val empty = CodeSyntaxHighlighter.computeVisibleLineWindow(0, 500, 25f, 0)
        assertTrue(empty.isEmpty())
        assertFalse(windowMiddle.isEmpty())
    }
}
