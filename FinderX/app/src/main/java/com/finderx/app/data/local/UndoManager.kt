package com.finderx.app.data.local

import com.finderx.app.data.model.RecycleBinItem
import com.finderx.app.data.tools.FolderOrganizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs

interface UndoRecyclePort {
    suspend fun moveToRecycleBin(source: File): RecycleBinItem
    suspend fun restoreExact(item: RecycleBinItem): Result<File>
}

data class UndoState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val undoCount: Int = 0,
    val redoCount: Int = 0
)

sealed class UndoActionResult {
    data class Success(val message: String) : UndoActionResult()
    data class Conflict(val message: String) : UndoActionResult()
    data class Empty(val message: String) : UndoActionResult()
}

data class RenameEntry(
    val parentDirPath: String,
    val oldName: String,
    val newName: String,
    val isDirectory: Boolean,
    val expectedSize: Long,
    val expectedModifiedMs: Long
)

data class CopyEntry(
    val sourcePath: String,
    val targetPath: String,
    val isDirectory: Boolean,
    val expectedSize: Long,
    val expectedModifiedMs: Long
)

data class MoveEntry(
    val originalPath: String,
    val destinationPath: String,
    val isDirectory: Boolean,
    val expectedSize: Long,
    val expectedModifiedMs: Long
)

data class ExtractEntry(
    val targetPath: String,
    val isDirectory: Boolean,
    val expectedSize: Long,
    val expectedModifiedMs: Long
)

sealed class UndoableOperation {
    abstract val label: String

    data class Create(
        val createdPath: String,
        val isDirectory: Boolean,
        val expectedSize: Long,
        val expectedModifiedMs: Long
    ) : UndoableOperation() {
        override val label: String
            get() = "Create ${File(createdPath).name}"
    }

    data class Rename(
        val entries: List<RenameEntry>
    ) : UndoableOperation() {
        override val label: String
            get() = if (entries.size == 1) {
                "Rename ${entries.first().oldName}"
            } else {
                "Rename ${entries.size} items"
            }
    }

    data class Copy(
        val entries: List<CopyEntry>
    ) : UndoableOperation() {
        override val label: String
            get() = if (entries.size == 1) {
                "Copy ${File(entries.first().targetPath).name}"
            } else {
                "Copy ${entries.size} items"
            }
    }

    data class Move(
        val entries: List<MoveEntry>
    ) : UndoableOperation() {
        override val label: String
            get() = if (entries.size == 1) {
                "Move ${File(entries.first().destinationPath).name}"
            } else {
                "Move ${entries.size} items"
            }
    }

    data class RecycleDelete(
        val items: List<RecycleBinItem>
    ) : UndoableOperation() {
        override val label: String
            get() = if (items.size == 1) {
                "Delete ${items.first().originalName}"
            } else {
                "Delete ${items.size} items"
            }
    }

    data class Extract(
        val archivePath: String,
        val destinationDir: String,
        val extractToSubfolder: Boolean,
        val entries: List<ExtractEntry>,
        val redoExtractor: (suspend () -> List<ExtractEntry>)? = null
    ) : UndoableOperation() {
        override val label: String
            get() = "Extract ${File(archivePath).name}"
    }

    data class Organize(
        val targetDirPath: String,
        val entries: List<MoveEntry>,
        val createdDirs: List<String>
    ) : UndoableOperation() {
        override val label: String
            get() = if (entries.size == 1) {
                "Organize 1 file"
            } else {
                "Organize ${entries.size} files"
            }
    }
}

class UndoManager(
    private val recyclePort: UndoRecyclePort,
    private val maxHistory: Int = DEFAULT_MAX_HISTORY
) {
    private val mutex = Mutex()
    private val undoStack = ArrayDeque<UndoableOperation>()
    private val redoStack = ArrayDeque<UndoableOperation>()

    private val _state = MutableStateFlow(UndoState())
    val state: StateFlow<UndoState> = _state.asStateFlow()

    suspend fun record(operation: UndoableOperation) {
        mutex.withLock {
            pushBounded(undoStack, operation)
            redoStack.clear()
            publishState()
        }
    }

    suspend fun clear() {
        mutex.withLock {
            undoStack.clear()
            redoStack.clear()
            publishState()
        }
    }

    suspend fun undo(): UndoActionResult = mutex.withLock {
        val op = undoStack.removeLastOrNull() ?: return@withLock UndoActionResult.Empty("Nothing to undo")
        val result = withContext(Dispatchers.IO) { executeUndo(op) }
        return@withLock when (result) {
            is InternalOutcome.Ok -> {
                pushBounded(redoStack, result.nextOp)
                publishState()
                UndoActionResult.Success(result.message)
            }
            is InternalOutcome.Conflict -> {
                publishState()
                UndoActionResult.Conflict(result.message)
            }
        }
    }

    suspend fun redo(): UndoActionResult = mutex.withLock {
        val op = redoStack.removeLastOrNull() ?: return@withLock UndoActionResult.Empty("Nothing to redo")
        val result = withContext(Dispatchers.IO) { executeRedo(op) }
        return@withLock when (result) {
            is InternalOutcome.Ok -> {
                pushBounded(undoStack, result.nextOp)
                publishState()
                UndoActionResult.Success(result.message)
            }
            is InternalOutcome.Conflict -> {
                publishState()
                UndoActionResult.Conflict(result.message)
            }
        }
    }

    private fun pushBounded(stack: ArrayDeque<UndoableOperation>, op: UndoableOperation) {
        if (stack.size >= maxHistory) {
            stack.removeFirst()
        }
        stack.addLast(op)
    }

    private fun publishState() {
        _state.value = UndoState(
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            undoLabel = undoStack.lastOrNull()?.label,
            redoLabel = redoStack.lastOrNull()?.label,
            undoCount = undoStack.size,
            redoCount = redoStack.size
        )
    }

    private sealed class InternalOutcome {
        data class Ok(val nextOp: UndoableOperation, val message: String) : InternalOutcome()
        data class Conflict(val message: String) : InternalOutcome()
    }

    private suspend fun executeUndo(op: UndoableOperation): InternalOutcome = when (op) {
        is UndoableOperation.Create -> undoCreate(op)
        is UndoableOperation.Rename -> undoRename(op)
        is UndoableOperation.Copy -> undoCopy(op)
        is UndoableOperation.Move -> undoMove(op)
        is UndoableOperation.RecycleDelete -> undoRecycleDelete(op)
        is UndoableOperation.Extract -> undoExtract(op)
        is UndoableOperation.Organize -> undoOrganize(op)
    }

    private suspend fun executeRedo(op: UndoableOperation): InternalOutcome = when (op) {
        is UndoableOperation.Create -> redoCreate(op)
        is UndoableOperation.Rename -> redoRename(op)
        is UndoableOperation.Copy -> redoCopy(op)
        is UndoableOperation.Move -> redoMove(op)
        is UndoableOperation.RecycleDelete -> redoRecycleDelete(op)
        is UndoableOperation.Extract -> redoExtract(op)
        is UndoableOperation.Organize -> redoOrganize(op)
    }

    private fun undoCreate(op: UndoableOperation.Create): InternalOutcome {
        val file = File(op.createdPath)
        if (!file.exists()) {
            return InternalOutcome.Conflict("Cannot undo create: '${file.name}' no longer exists")
        }
        if (op.isDirectory) {
            if (!file.isDirectory) {
                return InternalOutcome.Conflict("Cannot undo create: '${file.name}' is no longer a folder")
            }
            val children = file.list()
            if (children != null && children.isNotEmpty()) {
                return InternalOutcome.Conflict("Cannot undo create: folder '${file.name}' is no longer empty")
            }
        } else {
            if (!file.isFile) {
                return InternalOutcome.Conflict("Cannot undo create: '${file.name}' is no longer a file")
            }
            if (hasFileChanged(file, op.expectedSize, op.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot undo create: '${file.name}' was modified after creation")
            }
        }
        if (!file.deleteRecursively() || file.exists()) {
            return InternalOutcome.Conflict("Cannot undo create: unable to remove '${file.name}'")
        }
        return InternalOutcome.Ok(op, "Undid ${op.label}")
    }

    private fun redoCreate(op: UndoableOperation.Create): InternalOutcome {
        val file = File(op.createdPath)
        if (file.exists()) {
            return InternalOutcome.Conflict("Cannot redo create: '${file.name}' already exists")
        }
        val ok = if (op.isDirectory) {
            file.mkdirs()
        } else {
            file.parentFile?.mkdirs()
            runCatching { file.createNewFile() }.getOrDefault(false)
        }
        if (!ok || !file.exists()) {
            return InternalOutcome.Conflict("Cannot redo create: failed to recreate '${file.name}'")
        }
        val refreshed = op.copy(
            expectedSize = if (file.isFile) file.length() else 0L,
            expectedModifiedMs = file.lastModified()
        )
        return InternalOutcome.Ok(refreshed, "Redid ${op.label}")
    }

    private fun undoRename(op: UndoableOperation.Rename): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to undo")
        // Verify all first so partial failure doesn't corrupt batch
        for (entry in op.entries) {
            val current = File(entry.parentDirPath, entry.newName)
            val original = File(entry.parentDirPath, entry.oldName)
            if (!current.exists()) {
                return InternalOutcome.Conflict("Cannot undo rename: '${entry.newName}' no longer exists")
            }
            if (original.exists()) {
                return InternalOutcome.Conflict("Cannot undo rename: '${entry.oldName}' already exists")
            }
            if (!entry.isDirectory && hasFileChanged(current, entry.expectedSize, entry.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot undo rename: '${entry.newName}' was modified after rename")
            }
        }
        val updatedEntries = mutableListOf<RenameEntry>()
        for (entry in op.entries.asReversed()) {
            val current = File(entry.parentDirPath, entry.newName)
            val original = File(entry.parentDirPath, entry.oldName)
            if (!current.renameTo(original)) {
                return InternalOutcome.Conflict("Cannot undo rename: failed renaming '${entry.newName}' back to '${entry.oldName}'")
            }
            updatedEntries += entry.copy(
                expectedSize = if (entry.isDirectory) 0L else original.length(),
                expectedModifiedMs = original.lastModified()
            )
        }
        return InternalOutcome.Ok(UndoableOperation.Rename(updatedEntries.asReversed()), "Undid ${op.label}")
    }

    private fun redoRename(op: UndoableOperation.Rename): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to redo")
        for (entry in op.entries) {
            val original = File(entry.parentDirPath, entry.oldName)
            val target = File(entry.parentDirPath, entry.newName)
            if (!original.exists()) {
                return InternalOutcome.Conflict("Cannot redo rename: '${entry.oldName}' no longer exists")
            }
            if (target.exists()) {
                return InternalOutcome.Conflict("Cannot redo rename: '${entry.newName}' already exists")
            }
            if (!entry.isDirectory && hasFileChanged(original, entry.expectedSize, entry.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot redo rename: '${entry.oldName}' was modified")
            }
        }
        val updatedEntries = mutableListOf<RenameEntry>()
        for (entry in op.entries) {
            val original = File(entry.parentDirPath, entry.oldName)
            val target = File(entry.parentDirPath, entry.newName)
            if (!original.renameTo(target)) {
                return InternalOutcome.Conflict("Cannot redo rename: failed renaming '${entry.oldName}' to '${entry.newName}'")
            }
            updatedEntries += entry.copy(
                expectedSize = if (entry.isDirectory) 0L else target.length(),
                expectedModifiedMs = target.lastModified()
            )
        }
        return InternalOutcome.Ok(UndoableOperation.Rename(updatedEntries), "Redid ${op.label}")
    }

    private fun undoCopy(op: UndoableOperation.Copy): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to undo")
        for (entry in op.entries) {
            val target = File(entry.targetPath)
            if (!target.exists()) {
                return InternalOutcome.Conflict("Cannot undo copy: '${target.name}' was already removed")
            }
            if (!entry.isDirectory && hasFileChanged(target, entry.expectedSize, entry.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot undo copy: '${target.name}' was modified after copying")
            }
        }
        for (entry in op.entries) {
            val target = File(entry.targetPath)
            if (!target.deleteRecursively() || target.exists()) {
                return InternalOutcome.Conflict("Cannot undo copy: failed deleting '${target.name}'")
            }
        }
        return InternalOutcome.Ok(op, "Undid ${op.label}")
    }

    private fun redoCopy(op: UndoableOperation.Copy): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to redo")
        for (entry in op.entries) {
            val src = File(entry.sourcePath)
            val dst = File(entry.targetPath)
            if (!src.exists()) {
                return InternalOutcome.Conflict("Cannot redo copy: source '${src.name}' no longer exists")
            }
            if (dst.exists()) {
                return InternalOutcome.Conflict("Cannot redo copy: '${dst.name}' already exists at destination")
            }
        }
        val updated = mutableListOf<CopyEntry>()
        for (entry in op.entries) {
            val src = File(entry.sourcePath)
            val dst = File(entry.targetPath)
            if (!copyRecursive(src, dst) || !dst.exists()) {
                return InternalOutcome.Conflict("Cannot redo copy: failed copying '${src.name}'")
            }
            updated += entry.copy(
                expectedSize = if (dst.isFile) dst.length() else 0L,
                expectedModifiedMs = dst.lastModified()
            )
        }
        return InternalOutcome.Ok(UndoableOperation.Copy(updated), "Redid ${op.label}")
    }

    private fun undoMove(op: UndoableOperation.Move): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to undo")
        for (entry in op.entries) {
            val movedFile = File(entry.destinationPath)
            val origFile = File(entry.originalPath)
            if (!movedFile.exists()) {
                return InternalOutcome.Conflict("Cannot undo move: '${movedFile.name}' is no longer at destination")
            }
            if (origFile.exists()) {
                return InternalOutcome.Conflict("Cannot undo move: '${origFile.name}' already exists at original location")
            }
            if (!entry.isDirectory && hasFileChanged(movedFile, entry.expectedSize, entry.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot undo move: '${movedFile.name}' was modified after moving")
            }
        }
        val updated = mutableListOf<MoveEntry>()
        for (entry in op.entries) {
            val movedFile = File(entry.destinationPath)
            val origFile = File(entry.originalPath)
            if (!moveFileOrDir(movedFile, origFile) || !origFile.exists()) {
                return InternalOutcome.Conflict("Cannot undo move: failed moving '${movedFile.name}' back")
            }
            updated += entry.copy(
                expectedSize = if (origFile.isFile) origFile.length() else 0L,
                expectedModifiedMs = origFile.lastModified()
            )
        }
        return InternalOutcome.Ok(UndoableOperation.Move(updated), "Undid ${op.label}")
    }

    private fun redoMove(op: UndoableOperation.Move): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to redo")
        for (entry in op.entries) {
            val origFile = File(entry.originalPath)
            val destFile = File(entry.destinationPath)
            if (!origFile.exists()) {
                return InternalOutcome.Conflict("Cannot redo move: '${origFile.name}' no longer exists")
            }
            if (destFile.exists()) {
                return InternalOutcome.Conflict("Cannot redo move: '${destFile.name}' already exists at destination")
            }
            if (!entry.isDirectory && hasFileChanged(origFile, entry.expectedSize, entry.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot redo move: '${origFile.name}' was modified")
            }
        }
        val updated = mutableListOf<MoveEntry>()
        for (entry in op.entries) {
            val origFile = File(entry.originalPath)
            val destFile = File(entry.destinationPath)
            if (!moveFileOrDir(origFile, destFile) || !destFile.exists()) {
                return InternalOutcome.Conflict("Cannot redo move: failed moving '${origFile.name}'")
            }
            updated += entry.copy(
                expectedSize = if (destFile.isFile) destFile.length() else 0L,
                expectedModifiedMs = destFile.lastModified()
            )
        }
        return InternalOutcome.Ok(UndoableOperation.Move(updated), "Redid ${op.label}")
    }

    private suspend fun undoRecycleDelete(op: UndoableOperation.RecycleDelete): InternalOutcome {
        if (op.items.isEmpty()) return InternalOutcome.Conflict("Nothing to undo")
        for (item in op.items) {
            val stored = File(item.storedPath)
            val orig = File(item.originalPath)
            if (!stored.exists()) {
                return InternalOutcome.Conflict("Cannot undo delete: '${item.originalName}' is no longer in Recycle Bin")
            }
            if (orig.exists()) {
                return InternalOutcome.Conflict("Cannot undo delete: '${item.originalName}' already exists at original location")
            }
        }
        for (item in op.items) {
            val res = recyclePort.restoreExact(item)
            if (res.isFailure) {
                return InternalOutcome.Conflict("Cannot undo delete: ${res.exceptionOrNull()?.message ?: "restore failed"}")
            }
        }
        return InternalOutcome.Ok(op, "Restored ${op.items.size} item(s)")
    }

    private suspend fun redoRecycleDelete(op: UndoableOperation.RecycleDelete): InternalOutcome {
        if (op.items.isEmpty()) return InternalOutcome.Conflict("Nothing to redo")
        for (item in op.items) {
            val orig = File(item.originalPath)
            if (!orig.exists()) {
                return InternalOutcome.Conflict("Cannot redo delete: '${item.originalName}' no longer exists")
            }
        }
        val recycledAgain = mutableListOf<RecycleBinItem>()
        for (item in op.items) {
            val orig = File(item.originalPath)
            val next = runCatching { recyclePort.moveToRecycleBin(orig) }.getOrElse { err ->
                return InternalOutcome.Conflict("Cannot redo delete: ${err.message ?: "failed moving to Recycle Bin"}")
            }
            recycledAgain += next
        }
        return InternalOutcome.Ok(UndoableOperation.RecycleDelete(recycledAgain), "Moved ${recycledAgain.size} item(s) to Recycle Bin")
    }

    private fun undoExtract(op: UndoableOperation.Extract): InternalOutcome {
        if (op.entries.isEmpty()) return InternalOutcome.Conflict("Nothing to undo")
        val existingEntries = op.entries.filter { File(it.targetPath).exists() }
        if (existingEntries.isEmpty()) {
            return InternalOutcome.Conflict("Cannot undo extract: extracted files were already removed")
        }
        for (entry in existingEntries) {
            val target = File(entry.targetPath)
            if (!entry.isDirectory && hasFileChanged(target, entry.expectedSize, entry.expectedModifiedMs)) {
                return InternalOutcome.Conflict("Cannot undo extract: '${target.name}' was modified after extraction")
            }
        }
        for (entry in existingEntries) {
            val target = File(entry.targetPath)
            if (!target.deleteRecursively() || target.exists()) {
                return InternalOutcome.Conflict("Cannot undo extract: failed deleting '${target.name}'")
            }
        }
        return InternalOutcome.Ok(op, "Undid ${op.label}")
    }

    private suspend fun redoExtract(op: UndoableOperation.Extract): InternalOutcome {
        val archive = File(op.archivePath)
        if (!archive.exists()) {
            return InternalOutcome.Conflict("Cannot redo extract: archive '${archive.name}' no longer exists")
        }
        val extractor = op.redoExtractor
            ?: return InternalOutcome.Conflict("Cannot redo extract for password-protected or unsupported archive")
        val collision = op.entries.firstOrNull { File(it.targetPath).exists() }
        if (collision != null) {
            return InternalOutcome.Conflict("Cannot redo extract: '${File(collision.targetPath).name}' already exists")
        }
        val created = runCatching { extractor.invoke() }.getOrElse { err ->
            return InternalOutcome.Conflict("Cannot redo extract: ${err.message ?: "extraction failed"}")
        }
        if (created.isEmpty()) {
            return InternalOutcome.Conflict("Cannot redo extract: no files extracted")
        }
        return InternalOutcome.Ok(op.copy(entries = created), "Redid ${op.label}")
    }

    private suspend fun undoOrganize(op: UndoableOperation.Organize): InternalOutcome {
        val result = FolderOrganizer.undoOrganize(
            entries = op.entries,
            createdDirs = op.createdDirs,
            context = null
        )
        if (result.restoredCount == 0) {
            val skippedLabel = if (result.skippedCount == 1) "1 file" else "${result.skippedCount} files"
            return InternalOutcome.Conflict("$skippedLabel could not be restored")
        }
        val restoredLabel = if (result.restoredCount == 1) "1 file" else "${result.restoredCount} files"
        val message = if (result.skippedCount > 0) {
            val skippedLabel = if (result.skippedCount == 1) "1 file" else "${result.skippedCount} files"
            "Restored $restoredLabel. $skippedLabel could not be restored"
        } else {
            "Restored $restoredLabel"
        }
        return InternalOutcome.Ok(op, message)
    }

    private fun redoOrganize(op: UndoableOperation.Organize): InternalOutcome {
        val refreshed = mutableListOf<MoveEntry>()
        val recreatedDirs = LinkedHashSet<String>()
        var skipped = 0
        for (entry in op.entries) {
            val original = File(entry.originalPath)
            val destination = File(entry.destinationPath)
            if (!original.exists() || !original.isFile || destination.exists()) {
                skipped++
                continue
            }
            if (hasFileChanged(original, entry.expectedSize, entry.expectedModifiedMs)) {
                skipped++
                continue
            }
            val destParent = destination.parentFile
            val parentExisted = destParent?.exists() == true
            if (!moveFileOrDir(original, destination)) {
                skipped++
                continue
            }
            if (!parentExisted && destParent != null && destParent.exists()) {
                recreatedDirs += destParent.absolutePath
            }
            refreshed += entry.copy(
                expectedSize = if (destination.isFile) destination.length() else 0L,
                expectedModifiedMs = destination.lastModified()
            )
        }
        if (refreshed.isEmpty()) {
            return InternalOutcome.Conflict("Cannot redo organize: files were moved or modified")
        }
        val mergedDirs = (op.createdDirs + recreatedDirs).distinct()
        val msg = if (skipped > 0) {
            "Re-organized ${refreshed.size} files ($skipped skipped)"
        } else {
            "Re-organized ${refreshed.size} ${if (refreshed.size == 1) "file" else "files"}"
        }
        return InternalOutcome.Ok(op.copy(entries = refreshed, createdDirs = mergedDirs), msg)
    }

    private fun hasFileChanged(file: File, expectedSize: Long, expectedModifiedMs: Long): Boolean {
        if (expectedSize >= 0L && file.length() != expectedSize) return true
        if (expectedModifiedMs > 0L && abs(file.lastModified() - expectedModifiedMs) > TIMESTAMP_TOLERANCE_MS) {
            return true
        }
        return false
    }

    private fun moveFileOrDir(src: File, dst: File): Boolean {
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return true
        if (!copyRecursive(src, dst)) return false
        return src.deleteRecursively()
    }

    private fun copyRecursive(src: File, dst: File): Boolean {
        return runCatching {
            if (src.isDirectory) {
                dst.mkdirs()
                src.listFiles()?.forEach { child ->
                    if (!copyRecursive(child, File(dst, child.name))) return false
                }
                true
            } else {
                dst.parentFile?.mkdirs()
                val buf = ByteArray(64 * 1024)
                FileInputStream(src).use { inp ->
                    FileOutputStream(dst).use { out ->
                        while (true) {
                            val r = inp.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                        }
                    }
                }
                true
            }
        }.getOrDefault(false)
    }

    companion object {
        const val DEFAULT_MAX_HISTORY = 20
        private const val TIMESTAMP_TOLERANCE_MS = 2_000L
    }
}
