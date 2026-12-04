package com.finderx.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadGroupTest {

    @Test
    fun `classifyDownloadGroup maps pdf to PDF under DOCUMENTS`() {
        val group = classifyDownloadGroup("pdf")
        assertEquals(DownloadGroup.PDF, group)
        assertEquals(DownloadGroup.DOCUMENTS, group.parent)
    }

    @Test
    fun `classifyDownloadGroup maps docx to WORD under DOCUMENTS`() {
        val group = classifyDownloadGroup("docx")
        assertEquals(DownloadGroup.WORD, group)
        assertEquals(DownloadGroup.DOCUMENTS, group.parent)
        assertEquals(DownloadGroup.WORD, classifyDownloadGroup("doc"))
        assertEquals(DownloadGroup.WORD, classifyDownloadGroup("odt"))
        assertEquals(DownloadGroup.WORD, classifyDownloadGroup("rtf"))
    }

    @Test
    fun `classifyDownloadGroup maps xlsx to EXCEL under DOCUMENTS`() {
        val group = classifyDownloadGroup("xlsx")
        assertEquals(DownloadGroup.EXCEL, group)
        assertEquals(DownloadGroup.DOCUMENTS, group.parent)
        assertEquals(DownloadGroup.EXCEL, classifyDownloadGroup("xls"))
        assertEquals(DownloadGroup.EXCEL, classifyDownloadGroup("csv"))
    }

    @Test
    fun `classifyDownloadGroup maps pptx to POWERPOINT under DOCUMENTS`() {
        val group = classifyDownloadGroup("pptx")
        assertEquals(DownloadGroup.POWERPOINT, group)
        assertEquals(DownloadGroup.DOCUMENTS, group.parent)
        assertEquals(DownloadGroup.POWERPOINT, classifyDownloadGroup("ppt"))
    }

    @Test
    fun `classifyDownloadGroup maps epub and text extensions under DOCUMENTS`() {
        assertEquals(DownloadGroup.EBOOKS, classifyDownloadGroup("epub"))
        assertEquals(DownloadGroup.DOCUMENTS, DownloadGroup.EBOOKS.parent)
        assertEquals(DownloadGroup.TEXT, classifyDownloadGroup("txt"))
        assertEquals(DownloadGroup.TEXT, classifyDownloadGroup("md"))
        assertEquals(DownloadGroup.DOCUMENTS, DownloadGroup.TEXT.parent)
    }

    @Test
    fun `classifyDownloadGroup maps apk to APKS with null parent`() {
        val group = classifyDownloadGroup("apk")
        assertEquals(DownloadGroup.APKS, group)
        assertNull(group.parent)
    }

    @Test
    fun `classifyDownloadGroup maps unknown extension to OTHER`() {
        assertEquals(DownloadGroup.OTHER, classifyDownloadGroup("unknownext"))
        assertEquals(DownloadGroup.OTHER, classifyDownloadGroup(""))
        assertEquals(DownloadGroup.OTHER, classifyDownloadGroup("bin"))
    }

    @Test
    fun `classifyDownloadGroup normalizes uppercase and leading dot extensions`() {
        assertEquals(DownloadGroup.PDF, classifyDownloadGroup("PDF"))
        assertEquals(DownloadGroup.WORD, classifyDownloadGroup("DOCX"))
        assertEquals(DownloadGroup.EXCEL, classifyDownloadGroup("XLSX"))
        assertEquals(DownloadGroup.POWERPOINT, classifyDownloadGroup("PPTX"))
        assertEquals(DownloadGroup.APKS, classifyDownloadGroup("APK"))
        assertEquals(DownloadGroup.PDF, classifyDownloadGroup(".PDF"))
    }

    @Test
    fun `classifyDownloadGroup handles ts extension based on 5 MB threshold and classifyCategory treats ts as CODE`() {
        // <= 5 MB treated as non-video (OTHER)
        assertEquals(DownloadGroup.OTHER, classifyDownloadGroup("ts"))
        assertEquals(DownloadGroup.OTHER, classifyDownloadGroup("ts", 5L * 1024L * 1024L))
        // > 5 MB treated as VIDEOS
        assertEquals(DownloadGroup.VIDEOS, classifyDownloadGroup("ts", 5L * 1024L * 1024L + 1L))
        // Existing classifyCategory classifies TypeScript (.ts) as CODE rather than VIDEO
        assertEquals(FileCategory.CODE, FileItem.classifyCategory(isDirectory = false, ext = "ts"))
    }
}
