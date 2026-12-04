package com.finderx.app.data.tools

import com.finderx.app.data.model.DownloadGroup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderOrganizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `buildPlan maps PDFs into flat PDF folder directly inside target folder`() = runBlocking {
        val target = tempFolder.newFolder("Documents")
        val now = 2_000_000_000L

        File(target, "report.pdf").apply {
            writeText("pdf content")
            setLastModified(now - 30_000L)
        }
        File(target, "notes.docx").apply {
            writeText("word content")
            setLastModified(now - 30_000L)
        }

        val plan = FolderOrganizer.buildPlan(targetDir = target, nowMs = now)
        assertEquals(2, plan.items.size)
        assertEquals(2, plan.folderCount)

        val pdfItem = plan.items.first { it.file.name == "report.pdf" }
        assertEquals(DownloadGroup.PDF, pdfItem.group)
        assertEquals(File(target, "PDF").absolutePath, pdfItem.destinationDir)

        val wordItem = plan.items.first { it.file.name == "notes.docx" }
        assertEquals(DownloadGroup.WORD, wordItem.group)
        assertEquals(File(target, "Word").absolutePath, wordItem.destinationDir)
    }

    @Test
    fun `applyPlan only creates category folders that have files to move`() = runBlocking {
        val target = tempFolder.newFolder("Projects")
        val now = 2_000_000_000L

        File(target, "photo.jpg").apply {
            writeText("img")
            setLastModified(now - 30_000L)
        }

        val plan = FolderOrganizer.buildPlan(targetDir = target, nowMs = now)
        val result = FolderOrganizer.applyPlan(plan)

        assertEquals(1, result.entries.size)
        assertEquals(0, result.failedCount)
        assertTrue(File(target, "Images").isDirectory)
        assertTrue(File(target, "Images/photo.jpg").isFile)
        assertFalse(File(target, "PDF").exists())
        assertFalse(File(target, "Videos").exists())
        assertFalse(File(target, "Archives").exists())
        assertFalse(File(target, "Other").exists())
    }

    @Test
    fun `subfolders are ignored by default and included when includeSubfolders is true without descending into category folders`() = runBlocking {
        val target = tempFolder.newFolder("Workspace")
        val now = 2_000_000_000L

        val rootPdf = File(target, "top.pdf").apply {
            writeText("top")
            setLastModified(now - 30_000L)
        }
        val nestedDir = File(target, "ClientA").apply { mkdirs() }
        val nestedImg = File(nestedDir, "mockup.png").apply {
            writeText("png")
            setLastModified(now - 30_000L)
        }
        // Existing top-level category folder should never be descended into
        val existingImagesDir = File(target, "Images").apply { mkdirs() }
        val alreadyOrganized = File(existingImagesDir, "already.jpg").apply {
            writeText("jpg")
            setLastModified(now - 30_000L)
        }

        val defaultPlan = FolderOrganizer.buildPlan(targetDir = target, includeSubfolders = false, nowMs = now)
        assertEquals(1, defaultPlan.items.size)
        assertEquals(rootPdf.absolutePath, defaultPlan.items.first().file.path)

        val recursivePlan = FolderOrganizer.buildPlan(targetDir = target, includeSubfolders = true, nowMs = now)
        assertEquals(2, recursivePlan.items.size)
        val plannedPaths = recursivePlan.items.map { it.file.path }.toSet()
        assertTrue(rootPdf.absolutePath in plannedPaths)
        assertTrue(nestedImg.absolutePath in plannedPaths)
        assertFalse(alreadyOrganized.absolutePath in plannedPaths)
        assertEquals(
            File(target, "Images").absolutePath,
            recursivePlan.items.first { it.file.path == nestedImg.absolutePath }.destinationDir
        )
    }

    @Test
    fun `buildPlan skips hidden incomplete and recently modified files under 10 seconds`() = runBlocking {
        val target = tempFolder.newFolder("Mixed")
        val now = 2_000_000_000L

        val eligible = File(target, "ready.pdf").apply {
            writeText("ok")
            setLastModified(now - 15_000L) // 15s old -> eligible
        }
        File(target, ".secret.pdf").apply {
            writeText("hidden")
            setLastModified(now - 30_000L)
        }
        File(target, "movie.mp4.crdownload").apply {
            writeText("partial")
            setLastModified(now - 30_000L)
        }
        File(target, "archive.zip.part").apply {
            writeText("partial")
            setLastModified(now - 30_000L)
        }
        File(target, "draft.tmp").apply {
            writeText("tmp")
            setLastModified(now - 30_000L)
        }
        File(target, "app.apk.download").apply {
            writeText("dl")
            setLastModified(now - 30_000L)
        }
        File(target, "just_saved.pdf").apply {
            writeText("fresh")
            setLastModified(now - 4_000L) // 4s old -> skipped as recent
        }

        val plan = FolderOrganizer.buildPlan(targetDir = target, nowMs = now)
        assertEquals(1, plan.items.size)
        assertEquals(eligible.absolutePath, plan.items.first().file.path)
        assertEquals(1, plan.skippedRecentCount)
    }

    @Test
    fun `applyPlan keeps both files on name conflict and never overwrites`() = runBlocking {
        val target = tempFolder.newFolder("Conflicts")
        val now = 2_000_000_000L

        val pdfDir = File(target, "PDF").apply { mkdirs() }
        val existing = File(pdfDir, "report.pdf").apply { writeText("original") }
        val incoming = File(target, "report.pdf").apply {
            writeText("newer copy")
            setLastModified(now - 30_000L)
        }

        val plan = FolderOrganizer.buildPlan(targetDir = target, nowMs = now)
        val result = FolderOrganizer.applyPlan(plan)

        assertEquals(1, result.entries.size)
        assertTrue(existing.exists())
        assertEquals("original", existing.readText())

        val renamed = File(pdfDir, "report (1).pdf")
        assertTrue(renamed.exists())
        assertEquals("newer copy", renamed.readText())
        assertFalse(incoming.exists())
    }

    @Test
    fun `other files stay untouched by default and move to Other when includeOther is true`() = runBlocking {
        val target = tempFolder.newFolder("Others")
        val now = 2_000_000_000L

        val unknown = File(target, "mystery.xyz").apply {
            writeText("unknown")
            setLastModified(now - 30_000L)
        }

        val defaultPlan = FolderOrganizer.buildPlan(targetDir = target, includeOther = false, nowMs = now)
        assertTrue(defaultPlan.isEmpty)

        val withOtherPlan = FolderOrganizer.buildPlan(targetDir = target, includeOther = true, nowMs = now)
        assertEquals(1, withOtherPlan.items.size)
        assertEquals(DownloadGroup.OTHER, withOtherPlan.items.first().group)
        assertEquals(File(target, "Other").absolutePath, withOtherPlan.items.first().destinationDir)

        val result = FolderOrganizer.applyPlan(withOtherPlan)
        assertEquals(1, result.entries.size)
        assertFalse(unknown.exists())
        assertTrue(File(target, "Other/mystery.xyz").isFile)
    }

    @Test
    fun `undoOrganize restores original paths removes empty created folders and skips modified files`() = runBlocking {
        val target = tempFolder.newFolder("UndoCase")
        val now = 2_000_000_000L

        // Pre-existing Images folder should NOT be deleted on undo
        val preexistingImages = File(target, "Images").apply { mkdirs() }

        val pdfFile = File(target, "invoice.pdf").apply {
            writeText("invoice data")
            setLastModified(now - 30_000L)
        }
        val imgFile = File(target, "banner.png").apply {
            writeText("png data")
            setLastModified(now - 30_000L)
        }
        val editedArchive = File(target, "bundle.zip").apply {
            writeText("zip v1")
            setLastModified(now - 30_000L)
        }

        val plan = FolderOrganizer.buildPlan(targetDir = target, nowMs = now)
        val applyResult = FolderOrganizer.applyPlan(plan)

        assertEquals(3, applyResult.entries.size)
        assertTrue(File(target, "PDF/invoice.pdf").isFile)
        assertTrue(File(target, "Images/banner.png").isFile)
        assertTrue(File(target, "Archives/bundle.zip").isFile)

        // Modify one moved file after organize so undo safely skips it
        File(target, "Archives/bundle.zip").writeText("zip v2 modified after organize")

        val undoResult = FolderOrganizer.undoOrganize(
            entries = applyResult.entries,
            createdDirs = applyResult.createdDirs
        )

        assertEquals(2, undoResult.restoredCount)
        assertEquals(1, undoResult.skippedCount)

        // Restored files are back at original paths
        assertTrue(pdfFile.isFile)
        assertEquals("invoice data", pdfFile.readText())
        assertTrue(imgFile.isFile)
        assertEquals("png data", imgFile.readText())

        // Newly created PDF folder is now empty and removed
        assertFalse(File(target, "PDF").exists())
        // Pre-existing Images folder is preserved even though empty
        assertTrue(preexistingImages.isDirectory)
        // Modified file stayed in Archives and Archives folder was not deleted
        assertFalse(editedArchive.exists())
        assertTrue(File(target, "Archives/bundle.zip").isFile)
    }

    @Test
    fun `checkEligibility blocks roots Android archives SAF and remote paths while allowing local folders`() {
        val roots = listOf("/storage/emulated/0", "/storage/ABCD-1234")

        assertTrue(FolderOrganizer.checkEligibility("/storage/emulated/0/Documents", roots) is OrganizeEligibility.Allowed)
        assertTrue(FolderOrganizer.checkEligibility("/storage/ABCD-1234/Work", roots) is OrganizeEligibility.Allowed)

        assertTrue(FolderOrganizer.checkEligibility("/", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("/storage/emulated/0", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("/storage/ABCD-1234", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("/storage/emulated/0/Android", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("/storage/emulated/0/Android/data/com.example", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("content://com.android.externalstorage.documents/tree/primary", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("/storage/emulated/0/Download/test.zip!/inner", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("cloud://acc1/folder", roots) is OrganizeEligibility.Blocked)
        assertTrue(FolderOrganizer.checkEligibility("sftp://host/home", roots) is OrganizeEligibility.Blocked)
    }
}
