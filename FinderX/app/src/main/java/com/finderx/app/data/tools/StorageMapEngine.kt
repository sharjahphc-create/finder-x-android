package com.finderx.app.data.tools

import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class StorageMapViewMode(val label: String) {
    TREEMAP("Treemap"),
    SUNBURST("Sunburst")
}

enum class StorageMapColorMode(val label: String) {
    FILE_TYPE("File Type"),
    AGE("Age")
}

enum class CleanupSuggestionKind(val title: String, val subtitle: String) {
    LARGEST_FILES("Largest Files", "Biggest files using space"),
    OLD_LARGE_FILES("Old Large Files", "Files ≥ 10 MB untouched for 180+ days"),
    CACHES("Caches & Temp", "Cache folders, thumbnails, and temp files")
}

data class StorageMapNode(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val fileCount: Int,
    val lastModifiedMs: Long,
    val dominantCategory: FileCategory,
    val children: List<StorageMapNode> = emptyList(),
    val isOtherAggregate: Boolean = false,
    val mergedItemCount: Int = 0,
    val mergedPaths: List<String> = emptyList()
)

data class StorageMapItemRef(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val category: FileCategory,
    val reason: String
)

data class StorageMapScanSnapshot(
    val rootPath: String,
    val rootNode: StorageMapNode,
    val totalScannedFiles: Int,
    val totalScannedBytes: Long,
    val isScanning: Boolean,
    val isEstimated: Boolean,
    val completedAtMs: Long,
    val largestFiles: List<StorageMapItemRef>,
    val oldLargeFiles: List<StorageMapItemRef>,
    val cacheItems: List<StorageMapItemRef>
)

data class TreemapRect(
    val node: StorageMapNode,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val fractionOfParent: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
}

data class SunburstArc(
    val node: StorageMapNode,
    val depth: Int,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float,
    val fractionOfParent: Float
)

/**
 * Pure-JVM storage map scanner, squarified treemap layout engine, sunburst arc builder,
 * color mappers, and bounded in-memory snapshot cache.
 */
object StorageMapEngine {

    private const val MAX_KEEP_CHILDREN_PER_DIR = 40
    private const val MAX_RETAINED_TREE_DEPTH = 8
    private const val MAX_WALK_DEPTH = 24
    private const val MAX_SUGGESTIONS_PER_KIND = 35
    private const val OLD_FILE_AGE_MS = 180L * 24L * 60L * 60L * 1000L
    private const val OLD_LARGE_MIN_BYTES = 10L * 1024L * 1024L
    private const val PROGRESS_EMIT_INTERVAL_MS = 240L
    private const val MAX_CACHED_SNAPSHOTS = 8

    private val CACHE_DIR_NAMES = setOf(
        "cache", ".cache", "caches", ".thumbnails", "thumbnails",
        "tmp", "temp", ".trash", "crashreports", "code_cache"
    )

    private val CACHE_FILE_EXTENSIONS = setOf(
        "tmp", "temp", "bak", "old", "log", "cache", "chk", "dmp"
    )

    private val cacheLock = Any()
    private val snapshotCache = LinkedHashMap<String, StorageMapScanSnapshot>()

    fun getCachedSnapshot(rootPath: String): StorageMapScanSnapshot? {
        val key = FolderPickerLogic.normalizePath(rootPath)
        return synchronized(cacheLock) { snapshotCache[key] }
    }

    fun putCachedSnapshot(snapshot: StorageMapScanSnapshot) {
        val key = FolderPickerLogic.normalizePath(snapshot.rootPath)
        synchronized(cacheLock) {
            snapshotCache.remove(key)
            snapshotCache[key] = snapshot
            while (snapshotCache.size > MAX_CACHED_SNAPSHOTS) {
                val oldestKey = snapshotCache.keys.firstOrNull() ?: break
                snapshotCache.remove(oldestKey)
            }
        }
    }

    fun invalidateCache(rootPath: String? = null) {
        synchronized(cacheLock) {
            if (rootPath == null) {
                snapshotCache.clear()
            } else {
                val norm = FolderPickerLogic.normalizePath(rootPath)
                snapshotCache.entries.removeAll { (k, _) ->
                    k == norm || norm.startsWith("$k/") || k.startsWith("$norm/")
                }
            }
        }
    }

    fun colorHexForFileType(
        category: FileCategory,
        isDirectory: Boolean = false,
        isOtherAggregate: Boolean = false
    ): Long {
        if (isOtherAggregate) return 0xFF636366L
        return when (category) {
            FileCategory.IMAGE -> 0xFF34C759L
            FileCategory.VIDEO -> 0xFFAF52DEL
            FileCategory.AUDIO -> 0xFFFF2D55L
            FileCategory.DOCUMENT -> 0xFF007AFFL
            FileCategory.PDF -> 0xFFFF3B30L
            FileCategory.ARCHIVE -> 0xFFFF9500L
            FileCategory.APK -> 0xFF30B0C7L
            FileCategory.CODE -> 0xFF5856D6L
            FileCategory.HTML -> 0xFF0A84FFL
            FileCategory.FOLDER -> if (isDirectory) 0xFF4A90E2L else 0xFF8E8E93L
            FileCategory.OTHER -> if (isDirectory) 0xFF5E7CE2L else 0xFF8E8E93L
        }
    }

    fun colorHexForAge(lastModifiedMs: Long, nowMs: Long = System.currentTimeMillis()): Long {
        if (lastModifiedMs <= 0L) return 0xFF8E8E93L
        val ageDays = ((nowMs - lastModifiedMs).coerceAtLeast(0L)) / (24L * 60L * 60L * 1000L)
        return when {
            ageDays < 7L -> 0xFF34C759L     // < 7 days: fresh green
            ageDays < 30L -> 0xFF30B0C7L    // < 30 days: teal
            ageDays < 90L -> 0xFF007AFFL    // < 90 days: blue
            ageDays < 365L -> 0xFFFF9500L   // < 1 year: amber/orange
            else -> 0xFFFF3B30L             // 1+ year: red
        }
    }

    fun ageBucketLabel(lastModifiedMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (lastModifiedMs <= 0L) return "Unknown age"
        val ageDays = ((nowMs - lastModifiedMs).coerceAtLeast(0L)) / (24L * 60L * 60L * 1000L)
        return when {
            ageDays < 1L -> "Today"
            ageDays < 7L -> "${ageDays}d ago"
            ageDays < 30L -> "${ageDays / 7L}w ago"
            ageDays < 365L -> "${ageDays / 30L}mo ago"
            else -> "${ageDays / 365L}y+ ago"
        }
    }

    /**
     * Sorts children biggest-first and merges very small tail items into a single
     * "Other (N items)" block when 2+ tiny items would otherwise clutter the canvas.
     */
    fun mergeSmallChildren(
        children: List<StorageMapNode>,
        parentPath: String = "",
        minFraction: Double = 0.018,
        maxVisibleItems: Int = 14
    ): List<StorageMapNode> {
        val positive = children
            .filter { it.sizeBytes > 0L }
            .sortedByDescending { it.sizeBytes }
        if (positive.isEmpty()) return emptyList()

        val total = positive.sumOf { it.sizeBytes }.coerceAtLeast(1L)
        val kept = ArrayList<StorageMapNode>()
        val small = ArrayList<StorageMapNode>()

        for (node in positive) {
            val fraction = node.sizeBytes.toDouble() / total.toDouble()
            if (kept.isEmpty() || (kept.size < maxVisibleItems && fraction >= minFraction && !node.isOtherAggregate)) {
                kept.add(node)
            } else {
                small.add(node)
            }
        }

        if (small.size == 1 && !small.first().isOtherAggregate) {
            kept.add(small.first())
            return kept
        }

        if (small.isNotEmpty()) {
            val totalMergedCount = small.sumOf { if (it.isOtherAggregate) it.mergedItemCount.coerceAtLeast(1) else 1 }
            val mergedPaths = small.flatMap { if (it.isOtherAggregate) it.mergedPaths else listOf(it.path) }
            val mergedBytes = small.sumOf { it.sizeBytes }
            val mergedFileCount = small.sumOf { it.fileCount }
            val latestMod = small.maxOf { it.lastModifiedMs }
            kept.add(
                StorageMapNode(
                    path = "$parentPath/__other__",
                    name = "Other ($totalMergedCount items)",
                    isDirectory = false,
                    sizeBytes = mergedBytes,
                    fileCount = mergedFileCount,
                    lastModifiedMs = latestMod,
                    dominantCategory = FileCategory.OTHER,
                    isOtherAggregate = true,
                    mergedItemCount = totalMergedCount,
                    mergedPaths = mergedPaths
                )
            )
        }

        return kept
    }

    /**
     * Squarified treemap layout (Bruls, Huizing, van Wijk).
     * Guarantees:
     * - Rectangles never overlap.
     * - Total area of output rectangles fills width * height.
     * - Biggest items are placed first.
     */
    fun layoutSquarifiedTreemap(
        nodes: List<StorageMapNode>,
        width: Float,
        height: Float,
        left: Float = 0f,
        top: Float = 0f
    ): List<TreemapRect> {
        if (width <= 0f || height <= 0f) return emptyList()
        val sorted = nodes.filter { it.sizeBytes > 0L }.sortedByDescending { it.sizeBytes }
        if (sorted.isEmpty()) return emptyList()

        val totalSize = sorted.sumOf { it.sizeBytes }.toDouble()
        if (totalSize <= 0.0) return emptyList()

        val totalArea = width.toDouble() * height.toDouble()
        val result = ArrayList<TreemapRect>(sorted.size)

        var rx = left.toDouble()
        var ry = top.toDouble()
        var rw = width.toDouble()
        var rh = height.toDouble()

        val remaining = ArrayList<Pair<StorageMapNode, Double>>(sorted.size)
        for (node in sorted) {
            val scaledArea = (node.sizeBytes.toDouble() / totalSize) * totalArea
            remaining.add(node to scaledArea)
        }

        fun worstAspectRatio(rowAreas: List<Double>, shortSide: Double): Double {
            if (rowAreas.isEmpty() || shortSide <= 0.0) return Double.POSITIVE_INFINITY
            val sum = rowAreas.sum()
            if (sum <= 0.0) return Double.POSITIVE_INFINITY
            val maxA = rowAreas.max()
            val minA = rowAreas.min()
            val s2 = shortSide * shortSide
            val sum2 = sum * sum
            return max((s2 * maxA) / sum2, sum2 / (s2 * minA))
        }

        var idx = 0
        while (idx < remaining.size) {
            val shortSide = min(rw, rh)
            val row = ArrayList<Pair<StorageMapNode, Double>>()
            val rowAreas = ArrayList<Double>()

            row.add(remaining[idx])
            rowAreas.add(remaining[idx].second)
            idx++

            var currentWorst = worstAspectRatio(rowAreas, shortSide)
            while (idx < remaining.size) {
                val next = remaining[idx]
                rowAreas.add(next.second)
                val nextWorst = worstAspectRatio(rowAreas, shortSide)
                if (nextWorst <= currentWorst) {
                    row.add(next)
                    currentWorst = nextWorst
                    idx++
                } else {
                    rowAreas.removeAt(rowAreas.lastIndex)
                    break
                }
            }

            val isLastStrip = idx >= remaining.size
            val rowSum = rowAreas.sum()
            val horizontalStrip = rw >= rh

            if (horizontalStrip) {
                // Place a vertical column on the left side of remaining rect
                val stripWidth = if (isLastStrip) rw else (rowSum / rh).coerceIn(0.0, rw)
                var curY = ry
                for (i in row.indices) {
                    val (node, areaVal) = row[i]
                    val isLastInRow = i == row.lastIndex
                    val rectH = if (isLastInRow) {
                        (ry + rh - curY).coerceAtLeast(0.0)
                    } else if (stripWidth > 0.0) {
                        (areaVal / stripWidth).coerceIn(0.0, (ry + rh - curY).coerceAtLeast(0.0))
                    } else {
                        0.0
                    }
                    result.add(
                        TreemapRect(
                            node = node,
                            left = rx.toFloat(),
                            top = curY.toFloat(),
                            right = (rx + stripWidth).toFloat(),
                            bottom = (curY + rectH).toFloat(),
                            fractionOfParent = (node.sizeBytes.toDouble() / totalSize).toFloat()
                        )
                    )
                    curY += rectH
                }
                rx += stripWidth
                rw = (rw - stripWidth).coerceAtLeast(0.0)
            } else {
                // Place a horizontal row on the top side of remaining rect
                val stripHeight = if (isLastStrip) rh else (rowSum / rw).coerceIn(0.0, rh)
                var curX = rx
                for (i in row.indices) {
                    val (node, areaVal) = row[i]
                    val isLastInRow = i == row.lastIndex
                    val rectW = if (isLastInRow) {
                        (rx + rw - curX).coerceAtLeast(0.0)
                    } else if (stripHeight > 0.0) {
                        (areaVal / stripHeight).coerceIn(0.0, (rx + rw - curX).coerceAtLeast(0.0))
                    } else {
                        0.0
                    }
                    result.add(
                        TreemapRect(
                            node = node,
                            left = curX.toFloat(),
                            top = ry.toFloat(),
                            right = (curX + rectW).toFloat(),
                            bottom = (ry + stripHeight).toFloat(),
                            fractionOfParent = (node.sizeBytes.toDouble() / totalSize).toFloat()
                        )
                    )
                    curX += rectW
                }
                ry += stripHeight
                rh = (rh - stripHeight).coerceAtLeast(0.0)
            }
        }

        return result
    }

    /**
     * Builds up to 2 concentric rings of proportional sunburst arcs (depth 1 and depth 2).
     */
    fun layoutSunburst(
        root: StorageMapNode,
        maxDepth: Int = 2,
        minChildSweepDeg: Float = 2.5f
    ): List<SunburstArc> {
        val level1 = mergeSmallChildren(root.children, root.path, minFraction = 0.015, maxVisibleItems = 14)
        val total1 = level1.sumOf { it.sizeBytes }.toDouble()
        if (total1 <= 0.0) return emptyList()

        val arcs = ArrayList<SunburstArc>()
        var cursor = -90.0

        for (i in level1.indices) {
            val child = level1[i]
            val fraction = child.sizeBytes.toDouble() / total1
            val sweep = if (i == level1.lastIndex) {
                (270.0 - cursor).coerceAtLeast(0.0)
            } else {
                360.0 * fraction
            }
            if (sweep > 0.0) {
                arcs.add(
                    SunburstArc(
                        node = child,
                        depth = 1,
                        startAngleDeg = cursor.toFloat(),
                        sweepAngleDeg = sweep.toFloat(),
                        fractionOfParent = fraction.toFloat()
                    )
                )

                if (maxDepth >= 2 && child.isDirectory && child.children.isNotEmpty() && sweep >= 12.0) {
                    val level2 = mergeSmallChildren(child.children, child.path, minFraction = 0.05, maxVisibleItems = 8)
                    val total2 = level2.sumOf { it.sizeBytes }.toDouble()
                    if (total2 > 0.0) {
                        var subCursor = cursor
                        val endAngle = cursor + sweep
                        for (j in level2.indices) {
                            val sub = level2[j]
                            val subFrac = sub.sizeBytes.toDouble() / total2
                            val subSweep = if (j == level2.lastIndex) {
                                (endAngle - subCursor).coerceAtLeast(0.0)
                            } else {
                                sweep * subFrac
                            }
                            if (subSweep >= minChildSweepDeg) {
                                arcs.add(
                                    SunburstArc(
                                        node = sub,
                                        depth = 2,
                                        startAngleDeg = subCursor.toFloat(),
                                        sweepAngleDeg = subSweep.toFloat(),
                                        fractionOfParent = subFrac.toFloat()
                                    )
                                )
                            }
                            subCursor += subSweep
                        }
                    }
                }
            }
            cursor += sweep
        }

        return arcs
    }

    /**
     * Streams a directory walk on Dispatchers.IO without holding File objects in memory.
     * Skips symlink loops and unreadable directories cleanly, emits periodic estimated
     * progress snapshots, and caches the final result for instant reopen.
     */
    suspend fun scanDirectory(
        rootDir: File,
        nowMs: Long = System.currentTimeMillis(),
        isCancelled: () -> Boolean = { false },
        onProgress: (StorageMapScanSnapshot) -> Unit = {}
    ): StorageMapScanSnapshot = withContext(Dispatchers.IO) {
        val rootPath = rootDir.absolutePath
        val rootName = rootDir.name.ifBlank { rootPath }

        if (!rootDir.exists() || !rootDir.isDirectory) {
            val emptyNode = StorageMapNode(
                path = rootPath,
                name = rootName,
                isDirectory = true,
                sizeBytes = 0L,
                fileCount = 0,
                lastModifiedMs = 0L,
                dominantCategory = FileCategory.FOLDER
            )
            return@withContext StorageMapScanSnapshot(
                rootPath = rootPath,
                rootNode = emptyNode,
                totalScannedFiles = 0,
                totalScannedBytes = 0L,
                isScanning = false,
                isEstimated = false,
                completedAtMs = nowMs,
                largestFiles = emptyList(),
                oldLargeFiles = emptyList(),
                cacheItems = emptyList()
            )
        }

        val visitedCanonicalDirs = HashSet<String>()
        val largestFiles = ArrayList<StorageMapItemRef>(MAX_SUGGESTIONS_PER_KIND + 1)
        val oldLargeFiles = ArrayList<StorageMapItemRef>(MAX_SUGGESTIONS_PER_KIND + 1)
        val cacheItems = ArrayList<StorageMapItemRef>(MAX_SUGGESTIONS_PER_KIND + 1)
        val topLevelChildrenSoFar = ArrayList<StorageMapNode>()

        var scannedFiles = 0
        var scannedBytes = 0L
        var lastEmitMs = System.currentTimeMillis()

        fun insertTopBounded(list: MutableList<StorageMapItemRef>, item: StorageMapItemRef) {
            if (item.sizeBytes <= 0L) return
            if (list.size >= MAX_SUGGESTIONS_PER_KIND && item.sizeBytes <= list.last().sizeBytes) {
                return
            }
            val pos = list.indexOfFirst { item.sizeBytes > it.sizeBytes }
            if (pos >= 0) {
                list.add(pos, item)
            } else {
                list.add(item)
            }
            if (list.size > MAX_SUGGESTIONS_PER_KIND) {
                list.removeAt(list.lastIndex)
            }
        }

        fun emitEstimatedProgress(force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmitMs < PROGRESS_EMIT_INTERVAL_MS) return
            lastEmitMs = now
            val partialRoot = StorageMapNode(
                path = rootPath,
                name = rootName,
                isDirectory = true,
                sizeBytes = scannedBytes,
                fileCount = scannedFiles,
                lastModifiedMs = rootDir.lastModified(),
                dominantCategory = FileCategory.FOLDER,
                children = topLevelChildrenSoFar.sortedByDescending { it.sizeBytes }
            )
            onProgress(
                StorageMapScanSnapshot(
                    rootPath = rootPath,
                    rootNode = partialRoot,
                    totalScannedFiles = scannedFiles,
                    totalScannedBytes = scannedBytes,
                    isScanning = true,
                    isEstimated = true,
                    completedAtMs = 0L,
                    largestFiles = largestFiles.toList(),
                    oldLargeFiles = oldLargeFiles.toList(),
                    cacheItems = cacheItems.toList()
                )
            )
        }

        data class WalkAggregate(
            val node: StorageMapNode?,
            val bytes: Long,
            val fileCount: Int,
            val latestModMs: Long,
            val categoryTotals: Map<FileCategory, Long>
        )

        fun dominantCategoryFrom(totals: Map<FileCategory, Long>, isDir: Boolean): FileCategory {
            val best = totals.entries.maxByOrNull { it.value }?.key
            return best ?: if (isDir) FileCategory.FOLDER else FileCategory.OTHER
        }

        fun compactChildren(rawChildren: MutableList<StorageMapNode>, parentPath: String): List<StorageMapNode> {
            if (rawChildren.size <= MAX_KEEP_CHILDREN_PER_DIR) {
                return rawChildren.sortedByDescending { it.sizeBytes }
            }
            val sorted = rawChildren.sortedByDescending { it.sizeBytes }
            val keep = sorted.take(MAX_KEEP_CHILDREN_PER_DIR - 1)
            val tail = sorted.drop(MAX_KEEP_CHILDREN_PER_DIR - 1)
            val mergedCount = tail.sumOf { if (it.isOtherAggregate) it.mergedItemCount.coerceAtLeast(1) else 1 }
            val mergedPaths = tail.flatMap { if (it.isOtherAggregate) it.mergedPaths else listOf(it.path) }
            val otherNode = StorageMapNode(
                path = "$parentPath/__other__",
                name = "Other ($mergedCount items)",
                isDirectory = false,
                sizeBytes = tail.sumOf { it.sizeBytes },
                fileCount = tail.sumOf { it.fileCount },
                lastModifiedMs = tail.maxOfOrNull { it.lastModifiedMs } ?: 0L,
                dominantCategory = FileCategory.OTHER,
                isOtherAggregate = true,
                mergedItemCount = mergedCount,
                mergedPaths = mergedPaths
            )
            return keep + otherNode
        }

        fun walkDir(dir: File, depth: Int): WalkAggregate {
            if (isCancelled() || depth > MAX_WALK_DEPTH) {
                return WalkAggregate(null, 0L, 0, 0L, emptyMap())
            }
            val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
            if (!visitedCanonicalDirs.add(canonical)) {
                // Skip symlink loops or already-visited directory targets
                return WalkAggregate(null, 0L, 0, 0L, emptyMap())
            }

            val entries = runCatching { dir.listFiles() }.getOrNull()
            if (entries == null) {
                return WalkAggregate(null, 0L, 0, 0L, emptyMap())
            }

            var totalBytes = 0L
            var totalFiles = 0
            var latestMod = dir.lastModified()
            val catTotals = HashMap<FileCategory, Long>()
            val keepTree = depth < MAX_RETAINED_TREE_DEPTH
            val childrenNodes = if (keepTree) ArrayList<StorageMapNode>() else null

            for (child in entries) {
                if (isCancelled()) break
                val childName = child.name
                val childPath = child.absolutePath
                val childLower = childName.lowercase(Locale.ROOT)

                if (child.isDirectory) {
                    val sub = walkDir(child, depth + 1)
                    totalBytes += sub.bytes
                    totalFiles += sub.fileCount
                    if (sub.latestModMs > latestMod) latestMod = sub.latestModMs
                    sub.categoryTotals.forEach { (k, v) -> catTotals[k] = (catTotals[k] ?: 0L) + v }

                    if (sub.bytes > 0L) {
                        if (childLower in CACHE_DIR_NAMES) {
                            insertTopBounded(
                                cacheItems,
                                StorageMapItemRef(
                                    path = childPath,
                                    name = childName,
                                    isDirectory = true,
                                    sizeBytes = sub.bytes,
                                    lastModifiedMs = sub.latestModMs,
                                    category = FileCategory.FOLDER,
                                    reason = "Cache folder (${sub.fileCount} files)"
                                )
                            )
                        }
                        if (childrenNodes != null) {
                            val dirNode = sub.node ?: StorageMapNode(
                                path = childPath,
                                name = childName,
                                isDirectory = true,
                                sizeBytes = sub.bytes,
                                fileCount = sub.fileCount,
                                lastModifiedMs = sub.latestModMs,
                                dominantCategory = dominantCategoryFrom(sub.categoryTotals, isDir = true)
                            )
                            childrenNodes.add(dirNode)
                            if (depth == 0) {
                                topLevelChildrenSoFar.add(dirNode)
                                emitEstimatedProgress()
                            }
                        }
                    }
                } else if (child.isFile) {
                    val len = child.length().coerceAtLeast(0L)
                    val mod = child.lastModified()
                    val ext = childName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val category = FileItem.classifyCategory(false, ext)

                    scannedFiles++
                    scannedBytes += len
                    totalBytes += len
                    totalFiles++
                    if (mod > latestMod) latestMod = mod
                    catTotals[category] = (catTotals[category] ?: 0L) + len

                    if (len > 0L) {
                        insertTopBounded(
                            largestFiles,
                            StorageMapItemRef(
                                path = childPath,
                                name = childName,
                                isDirectory = false,
                                sizeBytes = len,
                                lastModifiedMs = mod,
                                category = category,
                                reason = category.displayName
                            )
                        )
                        if (len >= OLD_LARGE_MIN_BYTES && mod > 0L && (nowMs - mod) >= OLD_FILE_AGE_MS) {
                            insertTopBounded(
                                oldLargeFiles,
                                StorageMapItemRef(
                                    path = childPath,
                                    name = childName,
                                    isDirectory = false,
                                    sizeBytes = len,
                                    lastModifiedMs = mod,
                                    category = category,
                                    reason = "Untouched ${ageBucketLabel(mod, nowMs)}"
                                )
                            )
                        }
                        if (ext in CACHE_FILE_EXTENSIONS) {
                            insertTopBounded(
                                cacheItems,
                                StorageMapItemRef(
                                    path = childPath,
                                    name = childName,
                                    isDirectory = false,
                                    sizeBytes = len,
                                    lastModifiedMs = mod,
                                    category = category,
                                    reason = "Temporary / log file (.$ext)"
                                )
                            )
                        }
                        if (childrenNodes != null) {
                            val fileNode = StorageMapNode(
                                path = childPath,
                                name = childName,
                                isDirectory = false,
                                sizeBytes = len,
                                fileCount = 1,
                                lastModifiedMs = mod,
                                dominantCategory = category
                            )
                            childrenNodes.add(fileNode)
                            if (depth == 0) {
                                topLevelChildrenSoFar.add(fileNode)
                            }
                        }
                    }

                    if (scannedFiles % 250 == 0) {
                        emitEstimatedProgress()
                    }
                }
            }

            val finalChildren = childrenNodes?.let { compactChildren(it, dir.absolutePath) } ?: emptyList()
            val dirNode = if (keepTree) {
                StorageMapNode(
                    path = dir.absolutePath,
                    name = dir.name.ifBlank { dir.absolutePath },
                    isDirectory = true,
                    sizeBytes = totalBytes,
                    fileCount = totalFiles,
                    lastModifiedMs = latestMod,
                    dominantCategory = dominantCategoryFrom(catTotals, isDir = true),
                    children = finalChildren
                )
            } else {
                null
            }
            return WalkAggregate(dirNode, totalBytes, totalFiles, latestMod, catTotals)
        }

        emitEstimatedProgress(force = true)
        val agg = walkDir(rootDir, depth = 0)
        val wasCancelled = isCancelled()

        val rootNode = agg.node ?: StorageMapNode(
            path = rootPath,
            name = rootName,
            isDirectory = true,
            sizeBytes = agg.bytes,
            fileCount = agg.fileCount,
            lastModifiedMs = agg.latestModMs,
            dominantCategory = dominantCategoryFrom(agg.categoryTotals, isDir = true),
            children = topLevelChildrenSoFar.sortedByDescending { it.sizeBytes }
        )

        val finalSnapshot = StorageMapScanSnapshot(
            rootPath = rootPath,
            rootNode = rootNode,
            totalScannedFiles = scannedFiles,
            totalScannedBytes = agg.bytes,
            isScanning = false,
            isEstimated = wasCancelled,
            completedAtMs = System.currentTimeMillis(),
            largestFiles = largestFiles.toList(),
            oldLargeFiles = oldLargeFiles.toList(),
            cacheItems = cacheItems.toList()
        )

        if (!wasCancelled) {
            putCachedSnapshot(finalSnapshot)
        }
        finalSnapshot
    }
}
