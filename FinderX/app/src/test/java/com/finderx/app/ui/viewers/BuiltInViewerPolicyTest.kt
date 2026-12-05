package com.finderx.app.ui.viewers

import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.state.ViewerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInViewerPolicyTest {

    private fun fileItem(name: String, isDir: Boolean = false): FileItem =
        FileItem(
            path = "/storage/emulated/0/Download/$name",
            name = name,
            isDirectory = isDir,
            size = if (isDir) 0L else 2048L,
            lastModified = 1_700_000_000_000L
        )

    @Test
    fun `built-in viewer categories resolve to their dedicated viewers`() {
        assertTrue(BuiltInViewerPolicy.hasBuiltInViewer(FileCategory.HTML))
        assertTrue(BuiltInViewerPolicy.hasBuiltInViewer(FileCategory.IMAGE))
        assertTrue(BuiltInViewerPolicy.hasBuiltInViewer(FileCategory.VIDEO))
        assertTrue(BuiltInViewerPolicy.hasBuiltInViewer(FileCategory.AUDIO))
        assertTrue(BuiltInViewerPolicy.hasBuiltInViewer(FileCategory.PDF))
        assertTrue(BuiltInViewerPolicy.hasBuiltInViewer(FileCategory.CODE))

        assertEquals(ViewerType.HTML, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.HTML, "html"))
        assertEquals(ViewerType.IMAGE, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.IMAGE, "jpg"))
        assertEquals(ViewerType.MEDIA, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.VIDEO, "mp4"))
        assertEquals(ViewerType.MEDIA, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.AUDIO, "mp3"))
        assertEquals(ViewerType.PDF, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.PDF, "pdf"))
        assertEquals(ViewerType.CODE_EDITOR, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.CODE, "txt"))
        assertEquals(ViewerType.MARKDOWN, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.CODE, "md"))
        assertEquals(ViewerType.MARKDOWN, BuiltInViewerPolicy.resolveBuiltInViewerType(FileCategory.CODE, "MARKDOWN"))
    }

    @Test
    fun `unsupported categories never resolve to hex viewer under AUTO`() {
        val externalCategories = listOf(
            FileCategory.DOCUMENT,
            FileCategory.OTHER,
            FileCategory.ARCHIVE,
            FileCategory.APK,
            FileCategory.FOLDER
        )
        for (category in externalCategories) {
            assertFalse("Expected no built-in viewer for $category", BuiltInViewerPolicy.hasBuiltInViewer(category))
            assertNull("Expected null AUTO viewer for $category", BuiltInViewerPolicy.resolveBuiltInViewerType(category))
        }
    }

    @Test
    fun `docx unknown extension and extensionless files use Open With under AUTO`() {
        val docx = fileItem("quarterly_report.docx")
        val xlsx = fileItem("budget.xlsx")
        val unknown = fileItem("mystery.xyz")
        val noExt = fileItem("Makefile")

        assertEquals(FileCategory.DOCUMENT, docx.category)
        assertEquals(FileCategory.DOCUMENT, xlsx.category)
        assertEquals(FileCategory.OTHER, unknown.category)
        assertEquals(FileCategory.OTHER, noExt.category)

        assertFalse(BuiltInViewerPolicy.hasBuiltInViewer(docx))
        assertFalse(BuiltInViewerPolicy.hasBuiltInViewer(xlsx))
        assertFalse(BuiltInViewerPolicy.hasBuiltInViewer(unknown))
        assertFalse(BuiltInViewerPolicy.hasBuiltInViewer(noExt))

        assertNull(BuiltInViewerPolicy.resolveViewerTypeForRequest(docx, ViewerType.AUTO))
        assertNull(BuiltInViewerPolicy.resolveViewerTypeForRequest(unknown, ViewerType.AUTO))
        assertNull(BuiltInViewerPolicy.resolveViewerTypeForRequest(noExt, ViewerType.AUTO))
    }

    @Test
    fun `explicit viewer types are never redirected even for unknown files`() {
        val unknown = fileItem("blob.xyz")
        val docx = fileItem("notes.docx")

        assertEquals(ViewerType.HEX, BuiltInViewerPolicy.resolveViewerTypeForRequest(unknown, ViewerType.HEX))
        assertEquals(ViewerType.CODE_EDITOR, BuiltInViewerPolicy.resolveViewerTypeForRequest(unknown, ViewerType.CODE_EDITOR))
        assertEquals(ViewerType.HEX, BuiltInViewerPolicy.resolveViewerTypeForRequest(docx, ViewerType.HEX))
        assertEquals(ViewerType.CODE_EDITOR, BuiltInViewerPolicy.resolveViewerTypeForRequest(docx, ViewerType.CODE_EDITOR))
    }

    @Test
    fun `common built-in files resolve properly through resolveViewerTypeForRequest`() {
        assertEquals(ViewerType.IMAGE, BuiltInViewerPolicy.resolveViewerTypeForRequest(fileItem("photo.png"), ViewerType.AUTO))
        assertEquals(ViewerType.PDF, BuiltInViewerPolicy.resolveViewerTypeForRequest(fileItem("manual.pdf"), ViewerType.AUTO))
        assertEquals(ViewerType.MEDIA, BuiltInViewerPolicy.resolveViewerTypeForRequest(fileItem("movie.mp4"), ViewerType.AUTO))
        assertEquals(ViewerType.CODE_EDITOR, BuiltInViewerPolicy.resolveViewerTypeForRequest(fileItem("readme.txt"), ViewerType.AUTO))
        assertEquals(ViewerType.MARKDOWN, BuiltInViewerPolicy.resolveViewerTypeForRequest(fileItem("CHANGELOG.md"), ViewerType.AUTO))
        assertEquals(ViewerType.HTML, BuiltInViewerPolicy.resolveViewerTypeForRequest(fileItem("index.html"), ViewerType.AUTO))
    }
}
