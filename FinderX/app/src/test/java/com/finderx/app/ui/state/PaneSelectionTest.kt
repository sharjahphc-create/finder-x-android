package com.finderx.app.ui.state

import com.finderx.app.data.model.FileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaneSelectionTest {

    private fun sampleItem(name: String, dir: String = "/storage/emulated/0/Documents", isDir: Boolean = false): FileItem =
        FileItem(
            path = "$dir/$name",
            name = name,
            isDirectory = isDir,
            size = if (isDir) 0L else 1024L,
            lastModified = 1700000000000L,
            mimeType = if (isDir) "inode/directory" else "text/plain"
        )

    private fun initialPane(items: List<FileItem>): PaneState =
        PaneState(
            paneId = PaneId.LEFT,
            tabs = listOf(BrowserTab(path = "/storage/emulated/0/Documents", title = "Documents")),
            items = items
        )

    @Test
    fun `toggleSelection adds and removes items and updates isSelectionMode`() {
        val a = sampleItem("a.txt")
        val b = sampleItem("b.txt")
        var pane = initialPane(listOf(a, b))
        assertFalse(pane.isSelectionMode)

        pane = pane.toggleSelection(a.path)
        assertTrue(pane.isSelectionMode)
        assertEquals(setOf(a.path), pane.selectedPaths)

        pane = pane.toggleSelection(b.path)
        assertEquals(setOf(a.path, b.path), pane.selectedPaths)

        pane = pane.toggleSelection(a.path)
        assertEquals(setOf(b.path), pane.selectedPaths)
        assertTrue(pane.isSelectionMode)

        pane = pane.toggleSelection(b.path)
        assertTrue(pane.selectedPaths.isEmpty())
        assertFalse(pane.isSelectionMode)
    }

    @Test
    fun `selectAll selects all currently displayed items`() {
        val a = sampleItem("alpha.txt")
        val b = sampleItem("beta.txt")
        val c = sampleItem("gamma.log")
        val pane = initialPane(listOf(a, b, c)).selectAll()

        assertEquals(setOf(a.path, b.path, c.path), pane.selectedPaths)
        assertEquals(3, pane.selectedItems.size)
    }

    @Test
    fun `selectAll respects active filterText`() {
        val a = sampleItem("report_2025.pdf")
        val b = sampleItem("report_2026.pdf")
        val c = sampleItem("notes.txt")
        val pane = initialPane(listOf(a, b, c))
            .copy(filterText = "report")
            .selectAll()

        assertEquals(setOf(a.path, b.path), pane.selectedPaths)
    }

    @Test
    fun `invertSelection flips selected and unselected items`() {
        val a = sampleItem("a.txt")
        val b = sampleItem("b.txt")
        val c = sampleItem("c.txt")
        val pane = initialPane(listOf(a, b, c))
            .toggleSelection(a.path)
            .invertSelection()

        assertEquals(setOf(b.path, c.path), pane.selectedPaths)

        val invertedBack = pane.invertSelection()
        assertEquals(setOf(a.path), invertedBack.selectedPaths)
    }

    @Test
    fun `clearSelection empties selection and exits selection mode`() {
        val a = sampleItem("a.txt")
        val b = sampleItem("b.txt")
        val pane = initialPane(listOf(a, b))
            .selectAll()
            .clearSelection()

        assertTrue(pane.selectedPaths.isEmpty())
        assertFalse(pane.isSelectionMode)
    }

    @Test
    fun `replaceActiveTabClearingSelection clears selection on folder navigation`() {
        val a = sampleItem("a.txt")
        val b = sampleItem("b.txt")
        val pane = initialPane(listOf(a, b)).selectAll()
        assertEquals(2, pane.selectedPaths.size)

        val nextTab = pane.activeTab.copy(
            path = "/storage/emulated/0/Download",
            title = "Download",
            backStack = listOf(pane.activeTab.path)
        )
        val navigatedPane = pane.replaceActiveTabClearingSelection(nextTab)

        assertEquals("/storage/emulated/0/Download", navigatedPane.activeTab.path)
        assertTrue(navigatedPane.selectedPaths.isEmpty())
        assertFalse(navigatedPane.isSelectionMode)
    }

    @Test
    fun `isSameFolderDrop detects same-directory, sdcard symlink aliases, and cross-directory drops`() {
        val sources = listOf(
            "/storage/emulated/0/Documents/a.txt",
            "/storage/emulated/0/Documents/b.txt"
        )
        assertTrue(PaneSelectionLogic.isSameFolderDrop(sources, "/storage/emulated/0/Documents"))
        assertTrue(PaneSelectionLogic.isSameFolderDrop(sources, "/storage/emulated/0/Documents/"))
        assertTrue(PaneSelectionLogic.isSameFolderDrop(sources, "/sdcard/Documents"))
        assertTrue(PaneSelectionLogic.isSameFolderDrop(listOf("/sdcard/Documents/a.txt"), "/storage/emulated/0/Documents"))
        assertFalse(PaneSelectionLogic.isSameFolderDrop(sources, "/storage/emulated/0/Download"))
    }

    @Test
    fun `isSamePaneOrSameFolderDrop blocks same-pane drops and single-pane drops`() {
        val sources = listOf("/storage/emulated/0/Documents/a.txt")
        // Same pane (LEFT -> LEFT) is always blocked even if targetDirPath differs
        assertTrue(
            PaneSelectionLogic.isSamePaneOrSameFolderDrop(
                sourcePaneName = "LEFT",
                targetPaneName = "LEFT",
                sourcePaths = sources,
                targetDirPath = "/storage/emulated/0/Download",
                dualPaneEnabled = true
            )
        )
        // Single-pane mode (dualPaneEnabled = false) is always blocked
        assertTrue(
            PaneSelectionLogic.isSamePaneOrSameFolderDrop(
                sourcePaneName = "LEFT",
                targetPaneName = "RIGHT",
                sourcePaths = sources,
                targetDirPath = "/storage/emulated/0/Download",
                dualPaneEnabled = false
            )
        )
        // Cross-pane (LEFT -> RIGHT) to a different folder in dual-pane mode is allowed
        assertFalse(
            PaneSelectionLogic.isSamePaneOrSameFolderDrop(
                sourcePaneName = "LEFT",
                targetPaneName = "RIGHT",
                sourcePaths = sources,
                targetDirPath = "/storage/emulated/0/Download",
                dualPaneEnabled = true
            )
        )
    }
}
