package com.finderx.app.data.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CommandPaletteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `fuzzy matcher ranks prefix match higher than scattered match`() {
        val prefix = FuzzyMatcher.match("doc", "Documents")
        val scattered = FuzzyMatcher.match("doc", "MyDataOfCode")

        assertNotNull(prefix)
        assertNotNull(scattered)
        assertTrue(
            "Expected prefix score (${prefix!!.score}) > scattered score (${scattered!!.score})",
            prefix.score > scattered.score
        )
        assertEquals(listOf(0, 1, 2), prefix.matchedIndices)
    }

    @Test
    fun `fuzzy matcher gives case match bonus`() {
        val exactCase = FuzzyMatcher.match("PDF", "PDF Report")
        val lowerCase = FuzzyMatcher.match("pdf", "PDF Report")

        assertNotNull(exactCase)
        assertNotNull(lowerCase)
        assertTrue(
            "Expected exact case (${exactCase!!.score}) > wrong case (${lowerCase!!.score})",
            exactCase.score > lowerCase.score
        )
    }

    @Test
    fun `fuzzy matcher returns null when query is not a subsequence`() {
        assertNull(FuzzyMatcher.match("xyz", "Documents"))
        assertNull(FuzzyMatcher.match("abc", "ab"))
        assertNull(FuzzyMatcher.match("z", ""))
    }

    @Test
    fun `fuzzy matcher prefers word boundaries and consecutive runs`() {
        val boundary = FuzzyMatcher.match("nf", "New Folder")
        val midWord = FuzzyMatcher.match("nf", "Configuration")

        assertNotNull(boundary)
        assertNotNull(midWord)
        assertTrue(boundary!!.score > midWord!!.score)
        assertEquals(listOf(0, 4), boundary.matchedIndices)
    }

    @Test
    fun `command registry filters disabled commands and refuses to execute them`() {
        val registry = CommandRegistry()
        var ranEnabled = false
        var ranDisabled = false

        registry.register(
            PaletteCommand(
                id = "cmd_enabled",
                title = "Organize This Folder",
                icon = CommandIconKey.ORGANIZE,
                isEnabled = { true },
                onExecute = { ranEnabled = true }
            )
        )
        registry.register(
            PaletteCommand(
                id = "cmd_disabled",
                title = "Organize Protected Root",
                icon = CommandIconKey.ORGANIZE,
                isEnabled = { false },
                onExecute = { ranDisabled = true }
            )
        )

        val matches = registry.searchCommands("org")
        assertEquals(1, matches.size)
        assertEquals("cmd_enabled", matches.first().command.id)

        assertFalse(registry.execute("cmd_disabled"))
        assertFalse(ranDisabled)

        assertTrue(registry.execute("cmd_enabled"))
        assertTrue(ranEnabled)
    }

    @Test
    fun `command registry remembers last 10 commands in MRU order and surfaces them on empty query`() {
        val registry = CommandRegistry(maxRecent = 10)
        for (i in 1..12) {
            registry.register(
                PaletteCommand(
                    id = "cmd_$i",
                    title = "Command $i",
                    icon = CommandIconKey.REFRESH,
                    onExecute = {}
                )
            )
        }

        for (i in 1..12) {
            registry.execute("cmd_$i")
        }

        val recent = registry.recentCommandIds()
        assertEquals(10, recent.size)
        assertEquals("cmd_12", recent.first())
        assertEquals("cmd_3", recent.last())
        assertFalse("cmd_1" in recent)
        assertFalse("cmd_2" in recent)

        val emptyQueryResults = registry.searchCommands("")
        assertEquals(10, emptyQueryResults.size)
        assertTrue(emptyQueryResults.all { it.isRecent })
        assertEquals("cmd_12", emptyQueryResults.first().command.id)
    }

    @Test
    fun `search orders favorites and recents ahead of generic subfolder matches and deduplicates paths`() {
        val registry = CommandRegistry()
        registry.register(
            PaletteCommand(
                id = "nav_settings",
                title = "Settings",
                icon = CommandIconKey.SETTINGS,
                onExecute = {}
            )
        )

        val candidates = listOf(
            PalettePathCandidate(
                name = "Reports",
                path = "/storage/emulated/0/Work/Sub/Reports",
                isDirectory = true,
                source = PaletteResultSource.SUBFOLDER
            ),
            PalettePathCandidate(
                name = "Reports",
                path = "/storage/emulated/0/Documents/Reports",
                isDirectory = true,
                source = PaletteResultSource.FAVORITE
            ),
            // Duplicate of favorite path with lower source should be deduplicated keeping FAVORITE
            PalettePathCandidate(
                name = "Reports",
                path = "/storage/emulated/0/Documents/Reports/",
                isDirectory = true,
                source = PaletteResultSource.CURRENT_FOLDER
            ),
            PalettePathCandidate(
                name = "report.pdf",
                path = "/storage/emulated/0/Archive/Old/report.pdf",
                isDirectory = false,
                source = PaletteResultSource.SUBFOLDER
            ),
            PalettePathCandidate(
                name = "report.pdf",
                path = "/storage/emulated/0/Download/report.pdf",
                isDirectory = false,
                source = PaletteResultSource.RECENT
            )
        )

        val results = registry.search(query = "rep", candidates = candidates)
        assertEquals(2, results.folders.size)
        assertEquals("/storage/emulated/0/Documents/Reports", results.folders.first().candidate.path)
        assertEquals(PaletteResultSource.FAVORITE, results.folders.first().candidate.source)

        assertEquals(2, results.files.size)
        assertEquals("/storage/emulated/0/Download/report.pdf", results.files.first().candidate.path)
        assertEquals(PaletteResultSource.RECENT, results.files.first().candidate.source)
    }

    @Test
    fun `shallow path scanner respects maxDepth maxItems and hidden file flag`() {
        val root = tempFolder.root
        File(root, "visible.txt").writeText("a")
        File(root, ".hidden.txt").writeText("h")
        val level1 = File(root, "Level1").apply { mkdirs() }
        File(level1, "inside1.pdf").writeText("b")
        val level2 = File(level1, "Level2").apply { mkdirs() }
        File(level2, "deep.pdf").writeText("c")

        val scanned = PalettePathScanner.scanShallow(
            rootDir = root,
            showHidden = false,
            maxDepth = 2,
            maxItems = 100
        )

        val names = scanned.map { it.name }.toSet()
        assertTrue("visible.txt" in names)
        assertTrue("Level1" in names)
        assertTrue("inside1.pdf" in names)
        assertTrue("Level2" in names)
        assertFalse(".hidden.txt" in names)
        assertFalse("deep.pdf" in names)
    }
}
