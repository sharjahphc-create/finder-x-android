package com.finderx.app.data.editor

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

data class TextChunkPage(
    val chunkIndex: Int,
    val totalChunks: Int,
    val startByteOffset: Long,
    val endByteOffset: Long,
    val fileSizeBytes: Long,
    val startingLineNumber: Long,
    val lines: List<String>,
    val hasPrevious: Boolean,
    val hasNext: Boolean
)

data class ChunkSearchHit(
    val chunkIndex: Int,
    val byteOffset: Long,
    val lineNumber: Long,
    val lineIndexInChunk: Int,
    val preview: String
)

/**
 * Pure-JVM paged/chunked read-only file reader for large text/log/code files (5 MB+).
 *
 * Uses [RandomAccessFile] with UTF-8 continuation-byte boundary alignment so multi-byte characters
 * are never split across chunk boundaries and memory stays O(chunkSize) even on 100 MB+ files.
 */
object ChunkedTextFileReader {

    const val LARGE_FILE_THRESHOLD_BYTES: Long = 5L * 1024L * 1024L
    const val DEFAULT_CHUNK_BYTES: Int = 128 * 1024
    private const val MAX_UTF8_CONTINUATION_LOOKAHEAD = 4

    fun isLargeFile(file: File, thresholdBytes: Long = LARGE_FILE_THRESHOLD_BYTES): Boolean {
        return file.isFile && file.length() >= thresholdBytes
    }

    fun totalChunks(fileSizeBytes: Long, chunkSizeBytes: Int = DEFAULT_CHUNK_BYTES): Int {
        require(chunkSizeBytes >= 16) { "chunkSizeBytes must be at least 16" }
        if (fileSizeBytes <= 0L) return 1
        return ((fileSizeBytes + chunkSizeBytes - 1L) / chunkSizeBytes).toInt().coerceAtLeast(1)
    }

    /**
     * Reads a single UTF-8-aligned page from [file] without loading the whole file into memory.
     */
    fun readChunk(
        file: File,
        chunkIndex: Int,
        chunkSizeBytes: Int = DEFAULT_CHUNK_BYTES,
        knownStartingLine: Long? = null
    ): TextChunkPage {
        require(chunkSizeBytes >= 16) { "chunkSizeBytes must be at least 16" }
        val fileSize = if (file.exists()) file.length() else 0L
        val total = totalChunks(fileSize, chunkSizeBytes)
        val clampedIndex = chunkIndex.coerceIn(0, total - 1)

        if (fileSize == 0L) {
            return TextChunkPage(
                chunkIndex = 0,
                totalChunks = 1,
                startByteOffset = 0L,
                endByteOffset = 0L,
                fileSizeBytes = 0L,
                startingLineNumber = 1L,
                lines = listOf(""),
                hasPrevious = false,
                hasNext = false
            )
        }

        val rawStart = clampedIndex.toLong() * chunkSizeBytes.toLong()
        val rawEnd = ((clampedIndex.toLong() + 1L) * chunkSizeBytes.toLong()).coerceAtMost(fileSize)

        RandomAccessFile(file, "r").use { raf ->
            val alignedStart = alignForwardPastUtf8Continuation(raf, rawStart, fileSize)
            val alignedEnd = if (rawEnd >= fileSize) {
                fileSize
            } else {
                alignForwardPastUtf8Continuation(raf, rawEnd, fileSize)
            }

            val bytesToRead = (alignedEnd - alignedStart).coerceAtLeast(0L).toInt()
            val buffer = ByteArray(bytesToRead)
            if (bytesToRead > 0) {
                raf.seek(alignedStart)
                raf.readFully(buffer)
            }

            val decoded = String(buffer, StandardCharsets.UTF_8)
            val hasNext = clampedIndex < total - 1
            val lines = splitChunkLines(decoded, hasNextChunk = hasNext)
            val startLine = knownStartingLine ?: (countNewlinesBeforeOffset(file, alignedStart) + 1L)

            return TextChunkPage(
                chunkIndex = clampedIndex,
                totalChunks = total,
                startByteOffset = alignedStart,
                endByteOffset = alignedEnd,
                fileSizeBytes = fileSize,
                startingLineNumber = startLine,
                lines = lines,
                hasPrevious = clampedIndex > 0,
                hasNext = hasNext
            )
        }
    }

    /**
     * Counts `'\n'` bytes strictly before [targetByteOffset] using a small reusable 64 KB buffer.
     */
    fun countNewlinesBeforeOffset(file: File, targetByteOffset: Long): Long {
        if (targetByteOffset <= 0L || !file.isFile) return 0L
        val limit = targetByteOffset.coerceAtMost(file.length())
        var remaining = limit
        var newlines = 0L
        val buffer = ByteArray(64 * 1024)
        BufferedInputStream(FileInputStream(file), 64 * 1024).use { input ->
            while (remaining > 0L) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read <= 0) break
                for (i in 0 until read) {
                    if (buffer[i] == '\n'.code.toByte()) {
                        newlines++
                    }
                }
                remaining -= read.toLong()
            }
        }
        return newlines
    }

    /**
     * Streams through [file] chunk-by-chunk searching for [query] without loading the entire file
     * into memory, returning up to [maxHits] hits with chunk index and 1-based line numbers.
     */
    fun searchStreaming(
        file: File,
        query: String,
        ignoreCase: Boolean = true,
        maxHits: Int = 100,
        chunkSizeBytes: Int = DEFAULT_CHUNK_BYTES,
        isCancelled: () -> Boolean = { false }
    ): List<ChunkSearchHit> {
        if (query.isEmpty() || !file.isFile || maxHits <= 0) return emptyList()
        val fileSize = file.length()
        if (fileSize == 0L) return emptyList()

        val total = totalChunks(fileSize, chunkSizeBytes)
        val hits = ArrayList<ChunkSearchHit>(minOf(maxHits, 32))
        var runningLineNumber = 1L

        RandomAccessFile(file, "r").use { raf ->
            for (chunkIdx in 0 until total) {
                if (isCancelled() || hits.size >= maxHits) break
                val rawStart = chunkIdx.toLong() * chunkSizeBytes.toLong()
                val rawEnd = ((chunkIdx.toLong() + 1L) * chunkSizeBytes.toLong()).coerceAtMost(fileSize)
                val alignedStart = alignForwardPastUtf8Continuation(raf, rawStart, fileSize)
                val alignedEnd = if (rawEnd >= fileSize) {
                    fileSize
                } else {
                    alignForwardPastUtf8Continuation(raf, rawEnd, fileSize)
                }

                val len = (alignedEnd - alignedStart).coerceAtLeast(0L).toInt()
                if (len == 0) continue

                val buffer = ByteArray(len)
                raf.seek(alignedStart)
                raf.readFully(buffer)

                val decoded = String(buffer, StandardCharsets.UTF_8)
                val hasNext = chunkIdx < total - 1
                val lines = splitChunkLines(decoded, hasNextChunk = hasNext)
                var newlineCountInChunk = 0L
                for (b in buffer) {
                    if (b == '\n'.code.toByte()) newlineCountInChunk++
                }

                for (i in lines.indices) {
                    if (isCancelled() || hits.size >= maxHits) break
                    val line = lines[i]
                    if (line.contains(query, ignoreCase = ignoreCase)) {
                        hits += ChunkSearchHit(
                            chunkIndex = chunkIdx,
                            byteOffset = alignedStart,
                            lineNumber = runningLineNumber + i.toLong(),
                            lineIndexInChunk = i,
                            preview = line.trim().take(120)
                        )
                    }
                }
                runningLineNumber += newlineCountInChunk
            }
        }
        return hits
    }

    /**
     * Advances [offset] forward while the byte at [offset] is a UTF-8 continuation byte (`10xxxxxx`),
     * ensuring every chunk begins and ends on a valid UTF-8 codepoint boundary.
     */
    internal fun alignForwardPastUtf8Continuation(
        raf: RandomAccessFile,
        offset: Long,
        fileSize: Long
    ): Long {
        if (offset <= 0L || offset >= fileSize) return offset.coerceIn(0L, fileSize)
        var pos = offset
        var steps = 0
        raf.seek(pos)
        while (pos < fileSize && steps < MAX_UTF8_CONTINUATION_LOOKAHEAD) {
            val b = raf.read()
            if (b < 0) break
            // UTF-8 continuation bytes have binary prefix 10xxxxxx (0x80..0xBF)
            if ((b and 0xC0) == 0x80) {
                pos++
                steps++
            } else {
                break
            }
        }
        return pos
    }

    internal fun splitChunkLines(decoded: String, hasNextChunk: Boolean = false): List<String> {
        if (decoded.isEmpty()) return listOf("")
        val normalized = decoded.replace("\r\n", "\n").replace('\r', '\n')
        val raw = normalized.split('\n')
        return if (hasNextChunk && normalized.endsWith('\n') && raw.size > 1) {
            raw.dropLast(1)
        } else {
            raw
        }
    }
}
