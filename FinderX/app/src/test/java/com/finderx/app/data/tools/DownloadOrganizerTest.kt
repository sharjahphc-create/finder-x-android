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

class DownloadOrganizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `buildPlan skips crdownload part tmp and download files`() = runBlocking {
        val root = tempFolder.root
        val now = 1_000_000_000L

        val validFile = File(root, "valid.pdf").apply {
            createNewFile()
            setLastModified(now - 120_000L) // 2 minutes old
        }
        File(root, "partial.pdf.crdownload").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }
        File(root, "stream.mp4.part").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }
        File(root, "temp.tmp").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }
        File(root, "package.apk.download").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }

        val plan = DownloadOrganizer.buildPlan(downloadsDir = root, nowMs = now)
        assertEquals(1, plan.items.size)
        assertEquals(validFile.absolutePath, plan.items.first().file.path)
    }

    @Test
    fun `buildPlan skips files modified in the last 60 seconds`() = runBlocking {
        val root = tempFolder.root
        val now = 1_000_000_000L

        val oldFile = File(root, "old.docx").apply {
            createNewFile()
            setLastModified(now - 90_000L) // 90 seconds old
        }
        File(root, "recent.docx").apply {
            createNewFile()
            setLastModified(now - 30_000L) // 30 seconds old
        }

        val plan = DownloadOrganizer.buildPlan(downloadsDir = root, nowMs = now)
        assertEquals(1, plan.items.size)
        assertEquals(oldFile.absolutePath, plan.items.first().file.path)
    }

    @Test
    fun `buildPlan skips subfolders and only scans root directory`() = runBlocking {
        val root = tempFolder.root
        val now = 1_000_000_000L

        val rootFile = File(root, "root.pdf").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }
        val subDir = tempFolder.newFolder("Subfolder")
        File(subDir, "nested.pdf").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }

        val plan = DownloadOrganizer.buildPlan(downloadsDir = root, nowMs = now)
        assertEquals(1, plan.items.size)
        assertEquals(rootFile.absolutePath, plan.items.first().file.path)
    }

    @Test
    fun `buildPlan maps pdf to Documents PDF`() = runBlocking {
        val root = tempFolder.root
        val now = 1_000_000_000L

        File(root, "sample.pdf").apply {
            createNewFile()
            setLastModified(now - 120_000L)
        }

        val plan = DownloadOrganizer.buildPlan(downloadsDir = root, nowMs = now)
        assertEquals(1, plan.items.size)
        val item = plan.items.first()
        assertEquals(DownloadGroup.PDF, item.group)
        val expectedDest = File(root, "Documents/PDF").absolutePath
        assertEquals(expectedDest, item.destinationDir)
    }

    @Test
    fun `applyPlan handles two files with the same name without overwriting`() = runBlocking {
        val root = tempFolder.root
        val now = 1_000_000_000L

        // Destination folder already has a file named "sample.pdf"
        val destDir = File(root, "Documents/PDF").apply { mkdirs() }
        val existingDestFile = File(destDir, "sample.pdf").apply {
            writeText("existing content")
        }

        // A loose file in root also named "sample.pdf"
        val looseFile = File(root, "sample.pdf").apply {
            writeText("new loose content")
            setLastModified(now - 120_000L)
        }

        val plan = DownloadOrganizer.buildPlan(downloadsDir = root, nowMs = now)
        assertEquals(1, plan.items.size)

        val movedEntries = DownloadOrganizer.applyPlan(plan)
        assertEquals(1, movedEntries.size)

        // Existing file is intact
        assertTrue(existingDestFile.exists())
        assertEquals("existing content", existingDestFile.readText())

        // Moved file was renamed uniquely to "sample (1).pdf"
        val resolvedFile = File(destDir, "sample (1).pdf")
        assertTrue(resolvedFile.exists())
        assertEquals("new loose content", resolvedFile.readText())

        // Original loose file is gone
        assertFalse(looseFile.exists())
    }
}
