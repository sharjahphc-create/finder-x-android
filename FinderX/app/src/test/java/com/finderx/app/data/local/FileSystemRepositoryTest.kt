package com.finderx.app.data.local

import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.SearchQuery
import com.finderx.app.data.model.SortField
import com.finderx.app.data.model.SortOrder
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileSystemRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var workDir: File
    private lateinit var destDir: File

    @Before
    fun setUp() {
        workDir = tempFolder.newFolder("work")
        destDir = tempFolder.newFolder("dest")
    }

    @Test
    fun sortItemsKeepsDirectoriesFirstAcrossAllSortFieldsAndOrders() {
        val items = listOf(
            FileItem("/a/zebra.txt", "zebra.txt", false, 300L, 1_000L, extension = "txt"),
            FileItem("/a/Beta", "Beta", true, 0L, 2_000L),
            FileItem("/a/alpha.jpg", "alpha.jpg", false, 100L, 3_000L, extension = "jpg"),
            FileItem("/a/AlphaDir", "AlphaDir", true, 0L, 500L),
            FileItem("/a/middle.mp3", "middle.mp3", false, 200L, 2_500L, extension = "mp3")
        )

        val byNameAsc = FileSystemCore.sortItems(items, SortField.NAME, SortOrder.ASCENDING)
        assertEquals(listOf("AlphaDir", "Beta", "alpha.jpg", "middle.mp3", "zebra.txt"), byNameAsc.map { it.name })

        val byNameDesc = FileSystemCore.sortItems(items, SortField.NAME, SortOrder.DESCENDING)
        assertEquals(listOf("Beta", "AlphaDir", "zebra.txt", "middle.mp3", "alpha.jpg"), byNameDesc.map { it.name })

        val bySizeAsc = FileSystemCore.sortItems(items, SortField.SIZE, SortOrder.ASCENDING)
        assertEquals(listOf("AlphaDir", "Beta", "alpha.jpg", "middle.mp3", "zebra.txt"), bySizeAsc.map { it.name })

        val byDateDesc = FileSystemCore.sortItems(items, SortField.DATE, SortOrder.DESCENDING)
        assertEquals(listOf("Beta", "AlphaDir", "alpha.jpg", "middle.mp3", "zebra.txt"), byDateDesc.map { it.name })
    }

    @Test
    fun resolveUniqueFileIncrementsCounterPreservingExtension() {
        File(workDir, "report.pdf").writeText("v0")
        val first = FileSystemCore.resolveUniqueFile(workDir, "report.pdf")
        assertEquals("report (1).pdf", first.name)
        first.writeText("v1")

        val second = FileSystemCore.resolveUniqueFile(workDir, "report.pdf")
        assertEquals("report (2).pdf", second.name)

        // Extensionless file
        File(workDir, "LICENSE").writeText("mit")
        val lic = FileSystemCore.resolveUniqueFile(workDir, "LICENSE")
        assertEquals("LICENSE (1)", lic.name)
    }

    @Test
    fun guessMimeTypeFallbackMapsCommonCodeMediaAndArchiveFormats() {
        assertEquals("text/plain", FileSystemCore.guessMimeTypeFallback("MainActivity.kt"))
        assertEquals("application/json", FileSystemCore.guessMimeTypeFallback("config.json"))
        assertEquals("application/vnd.android.package-archive", FileSystemCore.guessMimeTypeFallback("FinderX.apk"))
        assertEquals("application/x-7z-compressed", FileSystemCore.guessMimeTypeFallback("backup.7z"))
        assertEquals("video/mp4", FileSystemCore.guessMimeTypeFallback("clip.mp4"))
        assertEquals("application/octet-stream", FileSystemCore.guessMimeTypeFallback("noext"))
    }

    @Test
    fun copyOrMoveLocalHandlesConflictsSkipReplaceKeepBothAndSamePath() = runTest {
        val src = File(workDir, "notes.txt").apply { writeText("new-content") }
        val existing = File(destDir, "notes.txt").apply { writeText("old-content") }

        // SKIP leaves destination intact
        var copiedBytes = 0L
        val skipOut = FileSystemCore.copyOrMoveLocal(
            source = src,
            destDir = destDir,
            isMove = false,
            conflictResolver = { _, _ -> ConflictResolution.SKIP },
            onBytesCopied = { copiedBytes += it },
            isCancelled = { false },
            waitWhilePaused = {}
        )
        assertTrue(skipOut.skipped)
        assertEquals("old-content", existing.readText())
        assertEquals(0L, copiedBytes)

        // KEEP_BOTH creates notes (1).txt alongside existing
        val keepOut = FileSystemCore.copyOrMoveLocal(
            source = src,
            destDir = destDir,
            isMove = false,
            conflictResolver = { _, _ -> ConflictResolution.KEEP_BOTH },
            onBytesCopied = { copiedBytes += it },
            isCancelled = { false },
            waitWhilePaused = {}
        )
        assertFalse(keepOut.skipped)
        assertEquals("notes (1).txt", File(keepOut.targetPath).name)
        assertEquals("new-content", File(keepOut.targetPath).readText())
        assertEquals("old-content", existing.readText())

        // REPLACE overwrites destination
        val replaceOut = FileSystemCore.copyOrMoveLocal(
            source = src,
            destDir = destDir,
            isMove = false,
            conflictResolver = { _, _ -> ConflictResolution.REPLACE },
            onBytesCopied = { copiedBytes += it },
            isCancelled = { false },
            waitWhilePaused = {}
        )
        assertFalse(replaceOut.skipped)
        assertTrue(replaceOut.replacedExisting)
        assertEquals("new-content", existing.readText())

        // Moving a file onto itself is safely skipped
        val sameMove = FileSystemCore.copyOrMoveLocal(
            source = src,
            destDir = workDir,
            isMove = true,
            conflictResolver = { _, _ -> ConflictResolution.REPLACE },
            onBytesCopied = {},
            isCancelled = { false },
            waitWhilePaused = {}
        )
        assertTrue(sameMove.skipped)
        assertTrue(src.exists())

        // Copying a file into its own folder is also safely skipped (never auto-duplicates)
        val sameCopy = FileSystemCore.copyOrMoveLocal(
            source = src,
            destDir = workDir,
            isMove = false,
            conflictResolver = { _, _ -> ConflictResolution.SKIP },
            onBytesCopied = {},
            isCancelled = { false },
            waitWhilePaused = {}
        )
        assertTrue(sameCopy.skipped)
        assertFalse(File(workDir, "notes (1).txt").exists())
    }

    @Test
    fun copyOrMoveLocalSupportsRecursiveFolderMoveAndCancellationCleanup() = runTest {
        val folder = File(workDir, "album").apply { mkdirs() }
        File(folder, "track1.mp3").writeBytes(ByteArray(4096) { 0x11 })
        val sub = File(folder, "covers").apply { mkdirs() }
        File(sub, "front.jpg").writeBytes(ByteArray(1024) { 0x22 })

        val moved = FileSystemCore.copyOrMoveLocal(
            source = folder,
            destDir = destDir,
            isMove = true,
            conflictResolver = { _, _ -> ConflictResolution.REPLACE },
            onBytesCopied = {},
            isCancelled = { false },
            waitWhilePaused = {}
        )
        assertFalse(moved.skipped)
        assertFalse(folder.exists())
        assertTrue(File(destDir, "album/track1.mp3").isFile)
        assertTrue(File(destDir, "album/covers/front.jpg").isFile)

        // Cancelled copy must not leave partial target behind
        val bigSrc = File(workDir, "cancel_me.bin").apply { writeBytes(ByteArray(128 * 1024) { 0x55 }) }
        var cancelFlag = false
        val cancelOut = FileSystemCore.copyOrMoveLocal(
            source = bigSrc,
            destDir = destDir,
            isMove = false,
            conflictResolver = { _, _ -> ConflictResolution.REPLACE },
            onBytesCopied = { cancelFlag = true },
            isCancelled = { cancelFlag },
            waitWhilePaused = {}
        )
        assertTrue(cancelOut.skipped)
        assertFalse(File(destDir, "cancel_me.bin").exists())
    }

    @Test
    fun searchLocalFilesAppliesNameExtensionSizeHiddenAndRecursionFilters() {
        File(workDir, "alpha.kt").writeText("a".repeat(200))
        File(workDir, ".secret.kt").writeText("b".repeat(200))
        val sub = File(workDir, "nested").apply { mkdirs() }
        File(sub, "alpha_sub.kt").writeText("c".repeat(600))
        File(sub, "beta.txt").writeText("d".repeat(50))

        // Recursive search hiding dotfiles
        val ktMatches = FileSystemCore.searchLocalFiles(
            rootPath = workDir.absolutePath,
            query = SearchQuery(query = "alpha", extensionFilter = "kt", recursive = true),
            showHidden = false
        )
        assertEquals(setOf("alpha.kt", "alpha_sub.kt"), ktMatches.map { it.name }.toSet())

        // Non-recursive excludes nested directory
        val flatMatches = FileSystemCore.searchLocalFiles(
            rootPath = workDir.absolutePath,
            query = SearchQuery(query = "alpha", extensionFilter = ".kt", recursive = false),
            showHidden = false
        )
        assertEquals(listOf("alpha.kt"), flatMatches.map { it.name })

        // Show hidden finds .secret.kt
        val hiddenMatches = FileSystemCore.searchLocalFiles(
            rootPath = workDir.absolutePath,
            query = SearchQuery(query = "secret", recursive = true),
            showHidden = true
        )
        assertEquals(listOf(".secret.kt"), hiddenMatches.map { it.name })

        // Size filter finds only files >= 400 bytes
        val largeMatches = FileSystemCore.searchLocalFiles(
            rootPath = workDir.absolutePath,
            query = SearchQuery(minSizeBytes = 400L, recursive = true),
            showHidden = true
        )
        assertEquals(listOf("alpha_sub.kt"), largeMatches.map { it.name })
    }

    @Test
    fun computeDigestMatchesKnownSha256AndMd5Vectors() {
        val sample = File(workDir, "digest.txt").apply { writeBytes("abc".toByteArray()) }
        assertEquals("900150983cd24fb0d6963f7d28e17f72", FileSystemCore.computeDigest(sample, "MD5"))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            FileSystemCore.computeDigest(sample, "SHA-256")
        )
    }
}
