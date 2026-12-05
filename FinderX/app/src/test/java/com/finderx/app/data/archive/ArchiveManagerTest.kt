package com.finderx.app.data.archive

import com.finderx.app.data.model.ArchiveFormat
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var archiveManager: ArchiveManager
    private lateinit var sourceDir: File

    @Before
    fun setUp() {
        archiveManager = ArchiveManager()
        sourceDir = tempFolder.newFolder("src")
        File(sourceDir, "readme.txt").writeText("FinderX archive test")
        val nested = File(sourceDir, "docs/sub").apply { mkdirs() }
        File(nested, "spec.md").writeText("# Spec\nVersion 1.0")
    }

    @Test
    fun detectFormatRecognizesAllSupportedExtensions() {
        assertEquals(ArchiveFormat.ZIP, archiveManager.detectFormat(File("bundle.zip")))
        assertEquals(ArchiveFormat.ZIP, archiveManager.detectFormat(File("app.JAR")))
        assertEquals(ArchiveFormat.TAR_GZ, archiveManager.detectFormat(File("backup.tar.gz")))
        assertEquals(ArchiveFormat.TAR_GZ, archiveManager.detectFormat(File("backup.tgz")))
        assertEquals(ArchiveFormat.TAR, archiveManager.detectFormat(File("dump.tar")))
        assertEquals(ArchiveFormat.SEVEN_Z, archiveManager.detectFormat(File("data.7z")))
        assertEquals(ArchiveFormat.RAR, archiveManager.detectFormat(File("media.rar")))
        assertEquals(ArchiveFormat.GZ, archiveManager.detectFormat(File("log.txt.gz")))
        assertEquals(ArchiveFormat.BZ2, archiveManager.detectFormat(File("log.txt.bz2")))
        assertEquals(ArchiveFormat.XZ, archiveManager.detectFormat(File("log.txt.xz")))
        assertNull(archiveManager.detectFormat(File("notes.txt")))
    }

    @Test
    fun createListBrowseAndSelectivelyExtractZip() = runTest {
        val zipOut = File(tempFolder.root, "project.zip")
        val createRes = archiveManager.createArchive(
            sources = listOf(File(sourceDir, "readme.txt"), File(sourceDir, "docs")),
            outputFile = zipOut,
            format = ArchiveFormat.ZIP
        )
        assertTrue(createRes.isSuccess)
        assertTrue(zipOut.isFile)

        val entries = archiveManager.listAllEntries(zipOut).getOrThrow()
        assertTrue(entries.any { it.fullPath == "readme.txt" })
        assertTrue(entries.any { it.fullPath.endsWith("docs/sub/spec.md") })

        // Virtual directory browsing at root and nested folder
        val rootListing = archiveManager.listVirtualDirectory(zipOut, "").getOrThrow()
        assertTrue(rootListing.any { it.isDirectory && it.name == "docs" })
        assertTrue(rootListing.any { !it.isDirectory && it.name == "readme.txt" })

        val nestedListing = archiveManager.listVirtualDirectory(zipOut, "docs/sub").getOrThrow()
        assertEquals(1, nestedListing.size)
        assertEquals("spec.md", nestedListing.first().name)

        // Selective extraction of just docs/sub/spec.md
        val selectiveDir = tempFolder.newFolder("selective_out")
        archiveManager.extractArchive(
            archiveFile = zipOut,
            destinationDir = selectiveDir,
            selectedInternalPaths = setOf("docs/sub/spec.md")
        ).getOrThrow()
        assertTrue(File(selectiveDir, "docs/sub/spec.md").isFile)
        assertEquals("# Spec\nVersion 1.0", File(selectiveDir, "docs/sub/spec.md").readText())
        assertFalse(File(selectiveDir, "readme.txt").exists())

        // Append extra file to existing ZIP
        val extraFile = File(sourceDir, "extra.json").apply { writeText("""{"ok":true}""") }
        archiveManager.addToExistingZip(zipOut, listOf(extraFile)).getOrThrow()
        val updatedEntries = archiveManager.listAllEntries(zipOut).getOrThrow()
        assertTrue(updatedEntries.any { it.fullPath == "extra.json" })
    }

    @Test
    fun encryptedAes256ZipRequiresValidPasswordToExtract() = runTest {
        val secretZip = File(tempFolder.root, "vault.zip")
        archiveManager.createArchive(
            sources = listOf(File(sourceDir, "readme.txt")),
            outputFile = secretZip,
            format = ArchiveFormat.ZIP,
            password = "StrongPassword!42"
        ).getOrThrow()

        val entries = archiveManager.listAllEntries(secretZip).getOrThrow()
        assertTrue(entries.first().isEncrypted)

        val noPassDir = tempFolder.newFolder("no_pass")
        val missingPassRes = archiveManager.extractArchive(secretZip, noPassDir, password = null)
        assertTrue(missingPassRes.isFailure)

        val okDir = tempFolder.newFolder("ok_pass")
        archiveManager.extractArchive(secretZip, okDir, password = "StrongPassword!42").getOrThrow()
        assertEquals("FinderX archive test", File(okDir, "readme.txt").readText())
    }

    @Test
    fun tarAndTarGzRoundTripCorrectly() = runTest {
        for ((name, fmt) in listOf("out.tar" to ArchiveFormat.TAR, "out.tar.gz" to ArchiveFormat.TAR_GZ)) {
            val archiveFile = File(tempFolder.root, name)
            archiveManager.createArchive(
                sources = listOf(File(sourceDir, "readme.txt"), File(sourceDir, "docs")),
                outputFile = archiveFile,
                format = fmt
            ).getOrThrow()

            val entries = archiveManager.listAllEntries(archiveFile).getOrThrow()
            assertTrue("Missing readme.txt in $name", entries.any { it.fullPath.endsWith("readme.txt") })

            val extractDir = tempFolder.newFolder("extract_${fmt.name}")
            archiveManager.extractArchive(archiveFile, extractDir).getOrThrow()
            assertEquals("FinderX archive test", File(extractDir, "readme.txt").readText())
            assertEquals("# Spec\nVersion 1.0", File(extractDir, "docs/sub/spec.md").readText())
        }
    }

    @Test
    fun singleStreamGzipCompressionAndExtractionRoundTrip() = runTest {
        val rawFile = File(sourceDir, "readme.txt")
        val gzFile = File(tempFolder.root, "readme.txt.gz")
        archiveManager.createArchive(listOf(rawFile), gzFile, ArchiveFormat.GZ).getOrThrow()

        val outDir = tempFolder.newFolder("gz_out")
        archiveManager.extractArchive(gzFile, outDir).getOrThrow()
        assertEquals("FinderX archive test", File(outDir, "readme.txt").readText())
    }

    @Test
    fun rarCreationReturnsUnsupportedError() = runTest {
        val res = archiveManager.createArchive(
            sources = listOf(File(sourceDir, "readme.txt")),
            outputFile = File(tempFolder.root, "unsupported.rar"),
            format = ArchiveFormat.RAR
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun zipSlipAndSiblingPrefixPathTraversalAreBlocked() = runTest {
        val destDir = tempFolder.newFolder("safe_dest").canonicalFile
        val siblingPrefixAttack = "../${destDir.name}_evil/pwn.txt"

        // Direct safeChildFile checks
        for (badPath in listOf("../escape.txt", "nested/../../escape.txt", "..\\windows_escape.txt", siblingPrefixAttack)) {
            var blocked = false
            try {
                archiveManager.safeChildFile(destDir, badPath)
            } catch (_: SecurityException) {
                blocked = true
            }
            assertTrue("Expected SecurityException for $badPath", blocked)
        }

        // End-to-end malicious ZIP archive extraction must fail and not write outside destDir
        val evilZip = File(tempFolder.root, "evil_slip.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry(siblingPrefixAttack))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }

        val extractResult = archiveManager.extractArchive(evilZip, destDir)
        assertTrue("Malicious ZIP extraction must fail", extractResult.isFailure)
        assertFalse(File(tempFolder.root, "${destDir.name}_evil/pwn.txt").exists())
    }

    @Test
    fun extractSingleEntryToCacheExtractsApkRepeatedlyAndSupportsPasswordProtectedZip() = runTest {
        val apkBytes = "PK\u0003\u0004fake-apk-payload-bytes".toByteArray()
        val apkDir = File(sourceDir, "apps").apply { mkdirs() }
        val apkFile = File(apkDir, "demo.apk").apply { writeBytes(apkBytes) }

        val plainZip = File(tempFolder.root, "bundle.zip")
        archiveManager.createArchive(listOf(apkDir), plainZip, ArchiveFormat.ZIP).getOrThrow()

        val cacheDir = tempFolder.newFolder("cache")
        val first = archiveManager.extractSingleEntryToCache(plainZip, "apps/demo.apk", cacheDir).getOrThrow()
        assertTrue(first.isFile)
        assertTrue(first.absolutePath.contains("archive_preview"))
        assertEquals(apkBytes.toList(), first.readBytes().toList())

        // Extracting the same entry twice must succeed cleanly without breaking
        val second = archiveManager.extractSingleEntryToCache(plainZip, "apps/demo.apk", cacheDir).getOrThrow()
        assertTrue(second.isFile)
        assertEquals(first.absolutePath, second.absolutePath)
        assertEquals(apkBytes.toList(), second.readBytes().toList())

        // Password-protected ZIP with an APK
        val lockedZip = File(tempFolder.root, "locked_apk.zip")
        archiveManager.createArchive(listOf(apkFile), lockedZip, ArchiveFormat.ZIP, password = "ApkSecret99").getOrThrow()

        val withoutPassword = archiveManager.extractSingleEntryToCache(lockedZip, "demo.apk", cacheDir, password = null)
        assertTrue(withoutPassword.isFailure)

        val withPassword = archiveManager.extractSingleEntryToCache(lockedZip, "demo.apk", cacheDir, password = "ApkSecret99").getOrThrow()
        assertTrue(withPassword.isFile)
        assertEquals(apkBytes.toList(), withPassword.readBytes().toList())

        // Missing internal path fails cleanly
        val blankPathRes = archiveManager.extractSingleEntryToCache(plainZip, "   ", cacheDir)
        assertTrue(blankPathRes.isFailure)
    }
}
