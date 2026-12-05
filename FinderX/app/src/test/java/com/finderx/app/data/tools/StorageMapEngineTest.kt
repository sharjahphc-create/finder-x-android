package com.finderx.app.data.tools

import com.finderx.app.data.model.FileCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.max
import kotlin.math.min

class StorageMapEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakeNode(name: String, bytes: Long, isDir: Boolean = false): StorageMapNode =
        StorageMapNode(
            path = "/mock/$name",
            name = name,
            isDirectory = isDir,
            sizeBytes = bytes,
            fileCount = 1,
            lastModifiedMs = 1_700_000_000_000L,
            dominantCategory = if (isDir) FileCategory.FOLDER else FileCategory.VIDEO
        )

    private fun assertValidTreemapPartition(rects: List<TreemapRect>, width: Float, height: Float) {
        val eps = 0.05f
        val expectedArea = width * height
        var sumArea = 0f

        for (r in rects) {
            assertTrue("left out of bounds: ${r.left}", r.left >= -eps)
            assertTrue("top out of bounds: ${r.top}", r.top >= -eps)
            assertTrue("right out of bounds: ${r.right} > $width", r.right <= width + eps)
            assertTrue("bottom out of bounds: ${r.bottom} > $height", r.bottom <= height + eps)
            assertTrue("non-positive width: ${r.width}", r.width > 0f)
            assertTrue("non-positive height: ${r.height}", r.height > 0f)
            sumArea += r.area
        }

        assertEquals(
            "Treemap rectangles must completely fill parent area",
            expectedArea,
            sumArea,
            expectedArea * 0.002f + 1f
        )

        // Pairwise non-overlap check
        for (i in rects.indices) {
            val a = rects[i]
            for (j in (i + 1) until rects.size) {
                val b = rects[j]
                val overlapX = min(a.right, b.right) - max(a.left, b.left)
                val overlapY = min(a.bottom, b.bottom) - max(a.top, b.top)
                val overlapArea = if (overlapX > eps && overlapY > eps) overlapX * overlapY else 0f
                assertEquals(
                    "Rectangles ${a.node.name} and ${b.node.name} must not overlap",
                    0f,
                    overlapArea,
                    0.01f
                )
            }
        }
    }

    @Test
    fun `squarified treemap rectangles never overlap and fill parent area across varied aspect ratios`() {
        val sizes = listOf(600L, 600L, 400L, 300L, 200L, 200L, 100L, 75L, 50L, 25L)
        val nodes = sizes.mapIndexed { idx, sz -> fakeNode("item_$idx", sz) }

        val landscape = StorageMapEngine.layoutSquarifiedTreemap(nodes, width = 800f, height = 450f)
        assertEquals(nodes.size, landscape.size)
        assertValidTreemapPartition(landscape, 800f, 450f)
        assertEquals("item_0", landscape.first().node.name)

        val portrait = StorageMapEngine.layoutSquarifiedTreemap(nodes, width = 360f, height = 720f)
        assertEquals(nodes.size, portrait.size)
        assertValidTreemapPartition(portrait, 360f, 720f)

        val single = StorageMapEngine.layoutSquarifiedTreemap(listOf(fakeNode("only", 1024L)), width = 500f, height = 300f)
        assertEquals(1, single.size)
        assertValidTreemapPartition(single, 500f, 300f)
    }

    @Test
    fun `mergeSmallChildren merges tiny items into Other while preserving exact byte total`() {
        val children = listOf(
            fakeNode("BigVideo.mp4", 600_000L),
            fakeNode("Photos", 350_000L, isDir = true),
            fakeNode("tiny1.txt", 2_000L),
            fakeNode("tiny2.txt", 1_500L),
            fakeNode("tiny3.txt", 1_000L),
            fakeNode("tiny4.txt", 500L)
        )

        val merged = StorageMapEngine.mergeSmallChildren(children, parentPath = "/mock", minFraction = 0.02)
        assertEquals(3, merged.size)
        assertEquals("BigVideo.mp4", merged[0].name)
        assertEquals("Photos", merged[1].name)

        val other = merged[2]
        assertTrue(other.isOtherAggregate)
        assertEquals("Other (4 items)", other.name)
        assertEquals(4, other.mergedItemCount)
        assertEquals(5_000L, other.sizeBytes)
        assertEquals(4, other.mergedPaths.size)
        assertEquals(children.sumOf { it.sizeBytes }, merged.sumOf { it.sizeBytes })
    }

    @Test
    fun `mergeSmallChildren does not wrap a single small item as Other 1 items`() {
        val children = listOf(
            fakeNode("Huge.iso", 1_000_000L),
            fakeNode("lone_small.txt", 500L)
        )

        val merged = StorageMapEngine.mergeSmallChildren(children, parentPath = "/mock", minFraction = 0.02)
        assertEquals(2, merged.size)
        assertFalse(merged.any { it.isOtherAggregate })
        assertEquals("lone_small.txt", merged[1].name)
    }

    @Test
    fun `scanDirectory aggregates nested folder sizes file counts and cleanup suggestions`() = runBlocking {
        val root = tempFolder.newFolder("StorageRoot")
        val now = 2_000_000_000_000L

        val videos = File(root, "Videos").apply { mkdirs() }
        File(videos, "clip.mp4").apply {
            writeBytes(ByteArray(4_096))
            setLastModified(now - 5_000L)
        }

        val docs = File(root, "Docs").apply { mkdirs() }
        File(docs, "manual.pdf").apply {
            writeBytes(ByteArray(1_024))
            setLastModified(now - 5_000L)
        }

        val cacheDir = File(root, "cache").apply { mkdirs() }
        File(cacheDir, "thumb.tmp").apply {
            writeBytes(ByteArray(512))
            setLastModified(now - 5_000L)
        }

        StorageMapEngine.invalidateCache(root.absolutePath)
        val snap = StorageMapEngine.scanDirectory(rootDir = root, nowMs = now)

        assertFalse(snap.isScanning)
        assertFalse(snap.isEstimated)
        assertEquals(3, snap.totalScannedFiles)
        assertEquals(4_096L + 1_024L + 512L, snap.totalScannedBytes)
        assertEquals(snap.totalScannedBytes, snap.rootNode.sizeBytes)

        // Biggest child first: Videos (4096) > Docs (1024) > cache (512)
        assertEquals("Videos", snap.rootNode.children[0].name)
        assertEquals(4_096L, snap.rootNode.children[0].sizeBytes)
        assertEquals(FileCategory.VIDEO, snap.rootNode.children[0].dominantCategory)
        assertEquals("Docs", snap.rootNode.children[1].name)
        assertEquals(1_024L, snap.rootNode.children[1].sizeBytes)

        // Cache folder and .tmp file detected as cleanup suggestions
        assertTrue(snap.cacheItems.any { it.name == "cache" && it.isDirectory })
        assertTrue(snap.cacheItems.any { it.name == "thumb.tmp" && !it.isDirectory })

        // Cached snapshot available for instant reopen
        val cached = StorageMapEngine.getCachedSnapshot(root.absolutePath)
        assertEquals(snap.totalScannedBytes, cached?.totalScannedBytes)
    }

    @Test
    fun `sunburst layout fills full 360 degrees at depth 1 without overlapping arcs`() {
        val root = StorageMapNode(
            path = "/root",
            name = "Root",
            isDirectory = true,
            sizeBytes = 1000L,
            fileCount = 3,
            lastModifiedMs = 1_700_000_000_000L,
            dominantCategory = FileCategory.FOLDER,
            children = listOf(
                fakeNode("A", 500L),
                fakeNode("B", 300L),
                fakeNode("C", 200L)
            )
        )

        val arcs = StorageMapEngine.layoutSunburst(root, maxDepth = 1)
        assertEquals(3, arcs.size)
        val totalSweep = arcs.sumOf { it.sweepAngleDeg.toDouble() }
        assertEquals(360.0, totalSweep, 0.1)
        assertEquals(-90f, arcs[0].startAngleDeg, 0.01f)
        assertEquals(arcs[0].startAngleDeg + arcs[0].sweepAngleDeg, arcs[1].startAngleDeg, 0.01f)
        assertEquals(arcs[1].startAngleDeg + arcs[1].sweepAngleDeg, arcs[2].startAngleDeg, 0.01f)
    }
}
