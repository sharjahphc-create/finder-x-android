package com.finderx.app.data.tools

import java.io.File
import java.util.ArrayDeque
import java.util.Locale

enum class CommandIconKey {
    HOME,
    DOWNLOADS,
    DOWNLOADS_BY_TYPE,
    RECENTS,
    STORAGE_ANALYZER,
    STORAGE_MAP,
    RECYCLE_BIN,
    WIFI_SHARE,
    FTP_SERVER,
    WEBFS_SERVER,
    NETWORK,
    TOOLS,
    APK_MANAGER,
    SECURE_VAULT,
    SETTINGS,
    NEW_FOLDER,
    NEW_FILE,
    NEW_CONNECTION,
    ORGANIZE,
    HIDDEN_FILES,
    DUAL_PANE,
    VIEW_ICONS,
    VIEW_LIST,
    VIEW_COLUMNS,
    SORT,
    UNDO,
    REDO,
    BOOKMARK,
    REFRESH,
    HISTORY
}

enum class CommandCategory {
    NAVIGATION,
    ACTION
}

data class PaletteCommand(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val keywords: List<String> = emptyList(),
    val icon: CommandIconKey,
    val category: CommandCategory = CommandCategory.ACTION,
    val shortcutHint: String? = null,
    val isEnabled: () -> Boolean = { true },
    val onExecute: () -> Unit
)

data class ScoredCommand(
    val command: PaletteCommand,
    val score: Int,
    val matchedTitleIndices: List<Int>,
    val isRecent: Boolean = false
)

enum class PaletteResultSource(val rankBoost: Int) {
    FAVORITE(70),
    RECENT(50),
    CURRENT_FOLDER(30),
    SUBFOLDER(0)
}

data class PalettePathCandidate(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val source: PaletteResultSource,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L
)

data class ScoredPathResult(
    val candidate: PalettePathCandidate,
    val score: Int,
    val matchedNameIndices: List<Int>,
    val matchedPathIndices: List<Int>
)

data class PaletteSearchResults(
    val commands: List<ScoredCommand>,
    val folders: List<ScoredPathResult>,
    val files: List<ScoredPathResult>,
    val isEmptyQuery: Boolean
) {
    val isEmpty: Boolean
        get() = commands.isEmpty() && folders.isEmpty() && files.isEmpty()
}

/**
 * Extensible registry for Spotlight-style commands and fuzzy search across commands,
 * folders, and files. Pure JVM so future stages (Storage Map, Folder Version History)
 * can register their commands and unit tests can validate everything directly.
 */
class CommandRegistry(
    private val maxRecent: Int = DEFAULT_MAX_RECENT
) {
    private val commands = LinkedHashMap<String, PaletteCommand>()
    private val recentIds = ArrayList<String>()

    fun register(command: PaletteCommand) {
        commands[command.id] = command
    }

    fun registerAll(items: List<PaletteCommand>) {
        items.forEach { register(it) }
    }

    fun unregister(id: String) {
        commands.remove(id)
        recentIds.remove(id)
    }

    fun allCommands(): List<PaletteCommand> = commands.values.toList()

    fun enabledCommands(): List<PaletteCommand> = commands.values.filter { it.isEnabled() }

    fun recentCommandIds(): List<String> = recentIds.toList()

    fun recordExecution(commandId: String) {
        if (!commands.containsKey(commandId)) return
        recentIds.remove(commandId)
        recentIds.add(0, commandId)
        while (recentIds.size > maxRecent) {
            recentIds.removeAt(recentIds.lastIndex)
        }
    }

    fun execute(commandId: String): Boolean {
        val cmd = commands[commandId] ?: return false
        if (!cmd.isEnabled()) return false
        recordExecution(commandId)
        cmd.onExecute()
        return true
    }

    fun searchCommands(query: String, limit: Int = DEFAULT_COMMAND_LIMIT): List<ScoredCommand> {
        val enabled = enabledCommands()
        val trimmed = query.trim()

        if (trimmed.isEmpty()) {
            val byId = enabled.associateBy { it.id }
            val recent = recentIds.mapNotNull { id ->
                byId[id]?.let { cmd ->
                    ScoredCommand(
                        command = cmd,
                        score = 1_000,
                        matchedTitleIndices = emptyList(),
                        isRecent = true
                    )
                }
            }
            if (recent.isNotEmpty()) {
                return recent.take(limit)
            }
            return enabled.take(limit).map { cmd ->
                ScoredCommand(
                    command = cmd,
                    score = 0,
                    matchedTitleIndices = emptyList(),
                    isRecent = false
                )
            }
        }

        val recentRankMap = recentIds.withIndex().associate { (idx, id) -> id to idx }
        val scored = ArrayList<ScoredCommand>()

        for (cmd in enabled) {
            val titleMatch = FuzzyMatcher.match(trimmed, cmd.title)
            var bestScore = titleMatch?.score ?: Int.MIN_VALUE
            val matchedIndices = titleMatch?.matchedIndices ?: emptyList()

            if (cmd.subtitle.isNotBlank()) {
                val subMatch = FuzzyMatcher.match(trimmed, cmd.subtitle)
                if (subMatch != null) {
                    val weighted = (subMatch.score * 75) / 100
                    if (weighted > bestScore) bestScore = weighted
                }
            }

            for (kw in cmd.keywords) {
                val kwMatch = FuzzyMatcher.match(trimmed, kw)
                if (kwMatch != null) {
                    val weighted = (kwMatch.score * 85) / 100
                    if (weighted > bestScore) bestScore = weighted
                }
            }

            if (bestScore != Int.MIN_VALUE) {
                val recentPos = recentRankMap[cmd.id]
                val recencyBoost = if (recentPos != null) (maxRecent - recentPos) * 2 else 0
                scored.add(
                    ScoredCommand(
                        command = cmd,
                        score = bestScore + recencyBoost,
                        matchedTitleIndices = matchedIndices,
                        isRecent = recentPos != null
                    )
                )
            }
        }

        return scored
            .sortedWith(
                compareByDescending<ScoredCommand> { it.score }
                    .thenByDescending { it.isRecent }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.command.title }
            )
            .take(limit)
    }

    fun search(
        query: String,
        candidates: List<PalettePathCandidate>,
        commandLimit: Int = DEFAULT_COMMAND_LIMIT,
        folderLimit: Int = DEFAULT_FOLDER_LIMIT,
        fileLimit: Int = DEFAULT_FILE_LIMIT
    ): PaletteSearchResults {
        val trimmed = query.trim()
        val deduped = deduplicateCandidates(candidates)

        if (trimmed.isEmpty()) {
            val commandsOut = searchCommands("", limit = commandLimit)
            val foldersOut = deduped
                .asSequence()
                .filter { it.isDirectory && it.source == PaletteResultSource.FAVORITE }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .take(folderLimit)
                .map {
                    ScoredPathResult(
                        candidate = it,
                        score = it.source.rankBoost,
                        matchedNameIndices = emptyList(),
                        matchedPathIndices = emptyList()
                    )
                }
                .toList()
            val filesOut = deduped
                .asSequence()
                .filter { !it.isDirectory && (it.source == PaletteResultSource.RECENT || it.source == PaletteResultSource.FAVORITE) }
                .sortedWith(
                    compareByDescending<PalettePathCandidate> { it.source.rankBoost }
                        .thenByDescending { it.lastModified }
                )
                .take(fileLimit)
                .map {
                    ScoredPathResult(
                        candidate = it,
                        score = it.source.rankBoost,
                        matchedNameIndices = emptyList(),
                        matchedPathIndices = emptyList()
                    )
                }
                .toList()

            return PaletteSearchResults(
                commands = commandsOut,
                folders = foldersOut,
                files = filesOut,
                isEmptyQuery = true
            )
        }

        val commandsOut = searchCommands(trimmed, limit = commandLimit)
        val folders = ArrayList<ScoredPathResult>()
        val files = ArrayList<ScoredPathResult>()

        for (candidate in deduped) {
            val nameMatch = FuzzyMatcher.match(trimmed, candidate.name)
            val pathMatch = FuzzyMatcher.match(trimmed, candidate.path)
            if (nameMatch == null && pathMatch == null) continue

            val nameScore = nameMatch?.score ?: Int.MIN_VALUE
            val pathScore = pathMatch?.let { (it.score * 70) / 100 } ?: Int.MIN_VALUE
            val bestBase = maxOf(nameScore, pathScore)
            val totalScore = bestBase + candidate.source.rankBoost

            val result = ScoredPathResult(
                candidate = candidate,
                score = totalScore,
                matchedNameIndices = nameMatch?.matchedIndices ?: emptyList(),
                matchedPathIndices = if (nameMatch == null) pathMatch?.matchedIndices ?: emptyList() else emptyList()
            )
            if (candidate.isDirectory) {
                folders.add(result)
            } else {
                files.add(result)
            }
        }

        val comparator = compareByDescending<ScoredPathResult> { it.score }
            .thenByDescending { it.candidate.source.rankBoost }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.candidate.name }

        return PaletteSearchResults(
            commands = commandsOut,
            folders = folders.sortedWith(comparator).take(folderLimit),
            files = files.sortedWith(comparator).take(fileLimit),
            isEmptyQuery = false
        )
    }

    private fun deduplicateCandidates(candidates: List<PalettePathCandidate>): List<PalettePathCandidate> {
        val byPath = LinkedHashMap<String, PalettePathCandidate>()
        for (c in candidates) {
            val key = FolderPickerLogic.normalizePath(c.path).ifEmpty { c.path.trim() }
            val existing = byPath[key]
            if (existing == null || c.source.rankBoost > existing.source.rankBoost) {
                byPath[key] = c
            }
        }
        return byPath.values.toList()
    }

    companion object {
        const val DEFAULT_MAX_RECENT = 10
        const val DEFAULT_COMMAND_LIMIT = 10
        const val DEFAULT_FOLDER_LIMIT = 8
        const val DEFAULT_FILE_LIMIT = 10
    }
}

/**
 * Capped breadth-first shallow local directory scanner used by the Command Palette
 * so results include nearby subfolders/files without slowing down or exhausting memory.
 */
object PalettePathScanner {

    fun scanShallow(
        rootDir: File,
        showHidden: Boolean,
        maxDepth: Int = 2,
        maxItems: Int = 250,
        maxDurationMs: Long = 350L
    ): List<PalettePathCandidate> {
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
        val deadlineMs = System.currentTimeMillis() + maxDurationMs
        val results = ArrayList<PalettePathCandidate>(minOf(maxItems, 64))
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<File, Int>>()

        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrElse { rootDir.absolutePath }
        visited.add(rootCanonical)
        queue.addLast(rootDir to 0)

        while (queue.isNotEmpty() && results.size < maxItems && System.currentTimeMillis() <= deadlineMs) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (results.size >= maxItems || System.currentTimeMillis() > deadlineMs) break
                val name = child.name
                if (!showHidden && (child.isHidden || name.startsWith("."))) continue

                val isDir = child.isDirectory
                val source = if (depth == 0) {
                    PaletteResultSource.CURRENT_FOLDER
                } else {
                    PaletteResultSource.SUBFOLDER
                }
                results.add(
                    PalettePathCandidate(
                        name = name,
                        path = child.absolutePath,
                        isDirectory = isDir,
                        source = source,
                        sizeBytes = if (isDir) 0L else child.length(),
                        lastModified = child.lastModified()
                    )
                )

                if (isDir && depth + 1 < maxDepth) {
                    val canon = runCatching { child.canonicalPath }.getOrElse { child.absolutePath }
                    if (visited.add(canon)) {
                        queue.addLast(child to (depth + 1))
                    }
                }
            }
        }
        return results
    }
}
