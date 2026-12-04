package com.finderx.app.data.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

class ChunkedTextFileReaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun utf8MultibyteBoundaryAlignmentReconstructsExactTextAcrossAllChunks() {
        // Mix 1-byte ASCII, 2-byte accented, 3-byte CJK, and 4-byte emoji characters
        val original = buildString {
            repeat(60) { idx ->
                append("line-$idx: café 日本語 🚀 alpha-beta-gamma\n")
            }
        }
        val file = File(tempFolder.root, "utf8_chunks.txt")
        file.writeBytes(original.toByteArray(StandardCharsets.UTF_8))

        // Tiny chunk size (37 bytes) forces dozens of chunk cuts right through multi-byte codepoints
        val chunkSize = 37
        val totalChunks = ChunkedTextFileReader.totalChunks(file.length(), chunkSize)
        assertTrue("Expected multiple chunks", totalChunks > 20)

        val rebuilt = StringBuilder()
        var prevEnd = 0L
        for (i in 0 until totalChunks) {
            val page = ChunkedTextFileReader.readChunk(file, i, chunkSizeBytes = chunkSize)
            assertEquals("Chunks must connect seamlessly without gaps or overlap", prevEnd, page.startByteOffset)
            prevEnd = page.endByteOffset
            assertEquals(i > 0, page.hasPrevious)
            assertEquals(i < totalChunks - 1, page.hasNext)

            // No Unicode replacement characters U+FFFD should appear anywhere
            for (line in page.lines) {
                assertFalse("Corrupted UTF-8 sequence in chunk $i: $line", line.contains('\uFFFD'))
            }

            // Reassemble raw UTF-8 slice using exact page bounds to verify lossless coverage
            val sliceBytes = file.readBytes().copyOfRange(page.startByteOffset.toInt(), page.endByteOffset.toInt())
            rebuilt.append(String(sliceBytes, StandardCharsets.UTF_8))
        }
        assertEquals(file.length(), prevEnd)
        assertEquals(original, rebuilt.toString())
    }

    @Test
    fun chunkLineNumbersAreAccurateAcrossChunkBoundaries() {
        val file = File(tempFolder.root, "numbered.log")
        val content = (1..200).joinToString("\n") { "LOG_ENTRY_${"%04d".format(it)}" } + "\n"
        file.writeText(content, StandardCharsets.UTF_8)

        val page0 = ChunkedTextFileReader.readChunk(file, 0, chunkSizeBytes = 256)
        assertEquals(1L, page0.startingLineNumber)
        assertEquals("LOG_ENTRY_0001", page0.lines.first())

        val page1 = ChunkedTextFileReader.readChunk(file, 1, chunkSizeBytes = 256)
        val expectedLine1 = ChunkedTextFileReader.countNewlinesBeforeOffset(file, page1.startByteOffset) + 1L
        assertEquals(expectedLine1, page1.startingLineNumber)
        assertTrue(page1.startingLineNumber > 1L)
    }

    @Test
    fun largeFiveMegabyteFileEntersChunkedModeAndSupportsStreamingSearch() {
        val bigFile = File(tempFolder.root, "huge_5mb.log")
        val targetLineIndex = 42_000
        val lineTemplate = "2026-04-12 10:15:30 INFO [FinderX] Processing media index block payload=0123456789abcdef0123456789abcdef\n"
        val totalLines = 52_000 // ~5.5 MB

        BufferedWriter(OutputStreamWriter(FileOutputStream(bigFile), StandardCharsets.UTF_8), 64 * 1024).use { writer ->
            for (i in 1..totalLines) {
                if (i == targetLineIndex) {
                    writer.write("2026-04-12 10:15:30 ERROR [FinderX] NEEDLE_FOUND_AT_LINE_$i\n")
                } else {
                    writer.write(lineTemplate)
                }
            }
        }

        assertTrue(
            "Expected file >= 5 MB, got ${bigFile.length()}",
            ChunkedTextFileReader.isLargeFile(bigFile)
        )

        val firstPage = ChunkedTextFileReader.readChunk(bigFile, 0)
        assertTrue(firstPage.totalChunks >= 40)
        assertFalse(firstPage.hasPrevious)
        assertTrue(firstPage.hasNext)
        assertEquals(1L, firstPage.startingLineNumber)

        val lastPage = ChunkedTextFileReader.readChunk(bigFile, firstPage.totalChunks - 1)
        assertTrue(lastPage.hasPrevious)
        assertFalse(lastPage.hasNext)
        assertEquals(bigFile.length(), lastPage.endByteOffset)

        val hits = ChunkedTextFileReader.searchStreaming(
            file = bigFile,
            query = "needle_found_at_line_",
            ignoreCase = true,
            maxHits = 10
        )
        assertEquals(1, hits.size)
        val hit = hits.first()
        assertEquals(targetLineIndex.toLong(), hit.lineNumber)
        assertTrue(hit.preview.contains("NEEDLE_FOUND_AT_LINE_$targetLineIndex"))

        // Jumping directly to the hit's chunk must display that exact line
        val hitPage = ChunkedTextFileReader.readChunk(bigFile, hit.chunkIndex)
        assertTrue(hitPage.lines[hit.lineIndexInChunk].contains("NEEDLE_FOUND_AT_LINE_$targetLineIndex"))
    }

    @Test
    fun emptyFileReturnsSingleEmptyChunkSafely() {
        val empty = File(tempFolder.root, "empty.txt").apply { writeText("") }
        assertFalse(ChunkedTextFileReader.isLargeFile(empty))
        val page = ChunkedTextFileReader.readChunk(empty, 0)
        assertEquals(1, page.totalChunks)
        assertEquals(1L, page.startingLineNumber)
        assertEquals(listOf(""), page.lines)
        assertFalse(page.hasPrevious)
        assertFalse(page.hasNext)
        assertTrue(ChunkedTextFileReader.searchStreaming(empty, "anything").isEmpty())
    }
}
