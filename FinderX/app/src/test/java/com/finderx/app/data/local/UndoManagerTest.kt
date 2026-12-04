package com.finderx.app.data.local

import com.finderx.app.data.model.RecycleBinItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class UndoManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var workDir: File
    private lateinit var recycleDir: File
    private lateinit var recyclePort: FakeRecyclePort
    private lateinit var undoManager: UndoManager

    @Before
    fun setUp() {
        workDir = tempFolder.newFolder("work")
        recycleDir = tempFolder.newFolder("recycle")
        recyclePort = FakeRecyclePort(recycleDir)
        undoManager = UndoManager(recyclePort, maxHistory = 20)
    }

    @Test
    fun undoAndRedoCreateFileAndFolder() = runTest {
        val createdFile = File(workDir, "notes.txt").apply { writeText("") }
        undoManager.record(
            UndoableOperation.Create(
                createdPath = createdFile.absolutePath,
                isDirectory = false,
                expectedSize = createdFile.length(),
                expectedModifiedMs = createdFile.lastModified()
            )
        )
        assertTrue(undoManager.state.value.canUndo)

        val undoRes = undoManager.undo()
        assertTrue(undoRes is UndoActionResult.Success)
        assertFalse(createdFile.exists())
        assertTrue(undoManager.state.value.canRedo)

        val redoRes = undoManager.redo()
        assertTrue(redoRes is UndoActionResult.Success)
        assertTrue(createdFile.exists())
    }

    @Test
    fun undoCopyDeletesCopiedFilesWithoutAffectingSource() = runTest {
        val src = File(workDir, "photo.jpg").apply { writeText("image-bytes") }
        val copyDir = File(workDir, "dest").apply { mkdirs() }
        val copied = File(copyDir, "photo.jpg").apply { writeText("image-bytes") }

        undoManager.record(
            UndoableOperation.Copy(
                listOf(
                    CopyEntry(
                        sourcePath = src.absolutePath,
                        targetPath = copied.absolutePath,
                        isDirectory = false,
                        expectedSize = copied.length(),
                        expectedModifiedMs = copied.lastModified()
                    )
                )
            )
        )

        val undoRes = undoManager.undo()
        assertTrue(undoRes is UndoActionResult.Success)
        assertFalse(copied.exists())
        assertTrue(src.exists())

        val redoRes = undoManager.redo()
        assertTrue(redoRes is UndoActionResult.Success)
        assertTrue(copied.exists())
        assertEquals("image-bytes", copied.readText())
    }

    @Test
    fun undoMoveMovesFileBackToOriginalPath() = runTest {
        val original = File(workDir, "report.pdf")
        val destDir = File(workDir, "archive").apply { mkdirs() }
        val moved = File(destDir, "report.pdf").apply { writeText("pdf-data") }

        undoManager.record(
            UndoableOperation.Move(
                listOf(
                    MoveEntry(
                        originalPath = original.absolutePath,
                        destinationPath = moved.absolutePath,
                        isDirectory = false,
                        expectedSize = moved.length(),
                        expectedModifiedMs = moved.lastModified()
                    )
                )
            )
        )

        val undoRes = undoManager.undo()
        assertTrue(undoRes is UndoActionResult.Success)
        assertTrue(original.exists())
        assertFalse(moved.exists())
        assertEquals("pdf-data", original.readText())

        val redoRes = undoManager.redo()
        assertTrue(redoRes is UndoActionResult.Success)
        assertFalse(original.exists())
        assertTrue(moved.exists())
    }

    @Test
    fun undoRenameRestoresOldNameAndRedoReappliesNewName() = runTest {
        val renamed = File(workDir, "new_name.md").apply { writeText("# Hello") }
        undoManager.record(
            UndoableOperation.Rename(
                listOf(
                    RenameEntry(
                        parentDirPath = workDir.absolutePath,
                        oldName = "old_name.md",
                        newName = "new_name.md",
                        isDirectory = false,
                        expectedSize = renamed.length(),
                        expectedModifiedMs = renamed.lastModified()
                    )
                )
            )
        )

        val undoRes = undoManager.undo()
        assertTrue(undoRes is UndoActionResult.Success)
        val oldFile = File(workDir, "old_name.md")
        assertTrue(oldFile.exists())
        assertFalse(renamed.exists())

        val redoRes = undoManager.redo()
        assertTrue(redoRes is UndoActionResult.Success)
        assertFalse(oldFile.exists())
        assertTrue(renamed.exists())
    }

    @Test
    fun undoRecycleDeleteRestoresFileAndRedoMovesBackToRecycleBin() = runTest {
        val target = File(workDir, "temp.log").apply { writeText("log-content") }
        val recycled = recyclePort.moveToRecycleBin(target)
        assertFalse(target.exists())

        undoManager.record(UndoableOperation.RecycleDelete(listOf(recycled)))

        val undoRes = undoManager.undo()
        assertTrue(undoRes is UndoActionResult.Success)
        assertTrue(target.exists())
        assertEquals("log-content", target.readText())

        val redoRes = undoManager.redo()
        assertTrue(redoRes is UndoActionResult.Success)
        assertFalse(target.exists())
    }

    @Test
    fun undoExtractRemovesExtractedItemsAndSupportsRedo() = runTest {
        val fakeArchive = File(workDir, "bundle.zip").apply { writeText("zip") }
        val extractDir = File(workDir, "bundle").apply { mkdirs() }
        val extractedFile = File(extractDir, "readme.txt").apply { writeText("hello") }

        val entry = ExtractEntry(
            targetPath = extractDir.absolutePath,
            isDirectory = true,
            expectedSize = 0L,
            expectedModifiedMs = extractDir.lastModified()
        )
        undoManager.record(
            UndoableOperation.Extract(
                archivePath = fakeArchive.absolutePath,
                destinationDir = extractDir.absolutePath,
                extractToSubfolder = true,
                entries = listOf(entry),
                redoExtractor = {
                    extractDir.mkdirs()
                    File(extractDir, "readme.txt").writeText("hello")
                    listOf(entry)
                }
            )
        )

        val undoRes = undoManager.undo()
        assertTrue(undoRes is UndoActionResult.Success)
        assertFalse(extractDir.exists())
        assertFalse(extractedFile.exists())

        val redoRes = undoManager.redo()
        assertTrue(redoRes is UndoActionResult.Success)
        assertTrue(extractDir.exists())
        assertTrue(extractedFile.exists())
    }

    @Test
    fun undoConflictReportedWhenFileWasModifiedExternally() = runTest {
        val copied = File(workDir, "copied.txt").apply { writeText("initial") }
        undoManager.record(
            UndoableOperation.Copy(
                listOf(
                    CopyEntry(
                        sourcePath = File(workDir, "source.txt").absolutePath,
                        targetPath = copied.absolutePath,
                        isDirectory = false,
                        expectedSize = copied.length(),
                        expectedModifiedMs = copied.lastModified()
                    )
                )
            )
        )

        copied.writeText("edited-after-copy-with-different-length")

        val res = undoManager.undo()
        assertTrue(res is UndoActionResult.Conflict)
        assertTrue((res as UndoActionResult.Conflict).message.contains("modified", ignoreCase = true))
        assertTrue(copied.exists())
    }

    @Test
    fun undoConflictReportedWhenOriginalDestinationIsOccupied() = runTest {
        val original = File(workDir, "doc.txt").apply { writeText("replacement-file") }
        val destDir = File(workDir, "sub").apply { mkdirs() }
        val moved = File(destDir, "doc.txt").apply { writeText("moved-file") }

        undoManager.record(
            UndoableOperation.Move(
                listOf(
                    MoveEntry(
                        originalPath = original.absolutePath,
                        destinationPath = moved.absolutePath,
                        isDirectory = false,
                        expectedSize = moved.length(),
                        expectedModifiedMs = moved.lastModified()
                    )
                )
            )
        )

        val res = undoManager.undo()
        assertTrue(res is UndoActionResult.Conflict)
        assertTrue((res as UndoActionResult.Conflict).message.contains("already exists", ignoreCase = true))
        assertTrue(moved.exists())
        assertEquals("replacement-file", original.readText())
    }

    @Test
    fun stackIsCappedAt20AndNewRecordClearsRedoStack() = runTest {
        repeat(25) { idx ->
            val f = File(workDir, "file_$idx.txt").apply { writeText("") }
            undoManager.record(
                UndoableOperation.Create(
                    createdPath = f.absolutePath,
                    isDirectory = false,
                    expectedSize = 0L,
                    expectedModifiedMs = f.lastModified()
                )
            )
        }
        assertEquals(20, undoManager.state.value.undoCount)

        assertTrue(undoManager.undo() is UndoActionResult.Success)
        assertTrue(undoManager.state.value.canRedo)

        val extra = File(workDir, "extra.txt").apply { writeText("") }
        undoManager.record(
            UndoableOperation.Create(
                createdPath = extra.absolutePath,
                isDirectory = false,
                expectedSize = 0L,
                expectedModifiedMs = extra.lastModified()
            )
        )
        assertFalse(undoManager.state.value.canRedo)
        assertEquals(0, undoManager.state.value.redoCount)
    }

    private class FakeRecyclePort(private val binRoot: File) : UndoRecyclePort {
        override suspend fun moveToRecycleBin(source: File): RecycleBinItem {
            val id = UUID.randomUUID().toString()
            val container = File(binRoot, id).apply { mkdirs() }
            val stored = File(container, source.name)
            if (!source.renameTo(stored)) {
                source.copyRecursively(stored, overwrite = true)
                source.deleteRecursively()
            }
            return RecycleBinItem(
                id = id,
                originalPath = source.absolutePath,
                originalName = source.name,
                storedPath = stored.absolutePath,
                isDirectory = stored.isDirectory,
                sizeBytes = if (stored.isFile) stored.length() else 0L,
                deletedAtMs = System.currentTimeMillis()
            )
        }

        override suspend fun restoreExact(item: RecycleBinItem): Result<File> = runCatching {
            val stored = File(item.storedPath)
            if (!stored.exists()) error("Recycled file missing")
            val target = File(item.originalPath)
            if (target.exists()) error("'${target.name}' already exists at original location")
            target.parentFile?.mkdirs()
            if (!stored.renameTo(target)) {
                stored.copyRecursively(target, overwrite = false)
                stored.deleteRecursively()
            }
            stored.parentFile?.deleteRecursively()
            target
        }
    }
}
