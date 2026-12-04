package com.finderx.app.data.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPickerLogicTest {

    private val sampleRoots = listOf(
        "/storage/emulated/0",
        "/storage/ABCD-1234"
    )

    @Test
    fun `isStorageRoot returns true for matching storage root`() {
        assertTrue(isStorageRoot("/storage/emulated/0", sampleRoots))
        assertTrue(isStorageRoot("/storage/emulated/0/", sampleRoots))
        assertTrue(isStorageRoot("/storage/ABCD-1234", sampleRoots))
    }

    @Test
    fun `isStorageRoot returns false for subfolders and unknown paths`() {
        assertFalse(isStorageRoot("/storage/emulated/0/Download", sampleRoots))
        assertFalse(isStorageRoot("/storage/emulated/0/DCIM/Camera", sampleRoots))
        assertFalse(isStorageRoot("/storage/ABCD-1234/Music", sampleRoots))
        assertFalse(isStorageRoot("", sampleRoots))
    }

    @Test
    fun `parentOf returns null at top of a storage volume`() {
        assertNull(parentOf("/storage/emulated/0", sampleRoots))
        assertNull(parentOf("/storage/emulated/0/", sampleRoots))
        assertNull(parentOf("/storage/ABCD-1234", sampleRoots))
    }

    @Test
    fun `parentOf returns parent path for nested folders`() {
        assertEquals(
            "/storage/emulated/0/Documents",
            parentOf("/storage/emulated/0/Documents/Reports", sampleRoots)
        )
        assertEquals(
            "/storage/emulated/0",
            parentOf("/storage/emulated/0/Documents", sampleRoots)
        )
        assertEquals(
            "/storage/ABCD-1234",
            parentOf("/storage/ABCD-1234/Backups/", sampleRoots)
        )
    }

    @Test
    fun `isValidFolderName accepts valid name Photos`() {
        assertTrue(isValidFolderName("Photos"))
        assertTrue(isValidFolderName("Vacation 2026"))
    }

    @Test
    fun `isValidFolderName rejects empty string`() {
        assertFalse(isValidFolderName(""))
    }

    @Test
    fun `isValidFolderName rejects slash in name`() {
        assertFalse(isValidFolderName("a/b"))
    }

    @Test
    fun `isValidFolderName rejects double dot`() {
        assertFalse(isValidFolderName(".."))
    }

    @Test
    fun `isValidFolderName rejects whitespace only`() {
        assertFalse(isValidFolderName("  "))
    }

    @Test
    fun `isValidFolderName rejects name with trailing space`() {
        assertFalse(isValidFolderName("Photos "))
    }

    @Test
    fun `ellipsizePathMiddle preserves start and end of long paths`() {
        val longPath = "/storage/emulated/0/Documents/Projects/FinderX/Backups/2026"
        val shortened = FolderPickerLogic.ellipsizePathMiddle(longPath, maxLength = 32)
        assertTrue(shortened.length <= 32)
        assertTrue(shortened.contains("…"))
        assertTrue(shortened.startsWith("/storage"))
        assertTrue(shortened.endsWith("2026"))
    }

    @Test
    fun `resolveInitialPath falls back to primary root when blank or missing`() {
        assertEquals(
            "/storage/emulated/0",
            FolderPickerLogic.resolveInitialPath("", "/storage/emulated/0") { false }
        )
        assertEquals(
            "/storage/emulated/0",
            FolderPickerLogic.resolveInitialPath("/does/not/exist", "/storage/emulated/0") { false }
        )
        assertEquals(
            "/storage/emulated/0/Download",
            FolderPickerLogic.resolveInitialPath("/storage/emulated/0/Download/", "/storage/emulated/0") { true }
        )
    }
}
