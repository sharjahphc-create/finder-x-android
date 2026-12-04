package com.finderx.app.data.local

import android.content.Context
import com.finderx.app.data.model.RecycleBinItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class RecycleBinManager(private val context: Context) : UndoRecyclePort {

    private val binRoot: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "RecycleBin").apply { mkdirs() }
    private val manifestFile: File get() = File(binRoot, "manifest.json")

    override suspend fun moveToRecycleBin(source: File): RecycleBinItem = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val container = File(binRoot, id).apply { mkdirs() }
        val destination = File(container, source.name)
        val size = computeSize(source)
        val isDir = source.isDirectory
        if (!source.renameTo(destination)) {
            source.copyRecursively(destination, overwrite = true)
            source.deleteRecursively()
        }
        val item = RecycleBinItem(id, source.absolutePath, source.name, destination.absolutePath, isDir, size, System.currentTimeMillis())
        saveManifest(listOf(item) + loadManifest())
        item
    }

    suspend fun listItems(): List<RecycleBinItem> = withContext(Dispatchers.IO) {
        val items = loadManifest().filter { File(it.storedPath).exists() }
        saveManifest(items)
        items.sortedByDescending { it.deletedAtMs }
    }

    suspend fun restoreItem(item: RecycleBinItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val stored = File(item.storedPath)
            if (!stored.exists()) error("Recycled file no longer exists")
            var target = File(item.originalPath)
            target.parentFile?.mkdirs()
            if (target.exists()) {
                val ext = target.extension.let { if (it.isNotEmpty()) ".$it" else "" }
                target = File(target.parentFile, "${target.nameWithoutExtension}_restored_${System.currentTimeMillis()}$ext")
            }
            if (!stored.renameTo(target)) {
                stored.copyRecursively(target, overwrite = true)
                stored.deleteRecursively()
            }
            stored.parentFile?.deleteRecursively()
            saveManifest(loadManifest().filterNot { it.id == item.id })
            target
        }
    }

    override suspend fun restoreExact(item: RecycleBinItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val stored = File(item.storedPath)
            if (!stored.exists()) error("Recycled file no longer exists")
            val target = File(item.originalPath)
            if (target.exists()) error("'${target.name}' already exists at original location")
            target.parentFile?.mkdirs()
            if (!stored.renameTo(target)) {
                stored.copyRecursively(target, overwrite = false)
                stored.deleteRecursively()
            }
            stored.parentFile?.deleteRecursively()
            saveManifest(loadManifest().filterNot { it.id == item.id })
            target
        }
    }

    suspend fun deletePermanently(item: RecycleBinItem) = withContext(Dispatchers.IO) {
        File(binRoot, item.id).deleteRecursively()
        saveManifest(loadManifest().filterNot { it.id == item.id })
    }

    suspend fun emptyBin() = withContext(Dispatchers.IO) {
        binRoot.listFiles()?.forEach { if (it.name != "manifest.json") it.deleteRecursively() }
        saveManifest(emptyList())
    }

    suspend fun autoCleanExpired(retentionDays: Int): Int = withContext(Dispatchers.IO) {
        if (retentionDays <= 0) return@withContext 0
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.toLong())
        val (expired, keep) = loadManifest().partition { it.deletedAtMs < cutoff }
        expired.forEach { File(binRoot, it.id).deleteRecursively() }
        if (expired.isNotEmpty()) saveManifest(keep)
        expired.size
    }

    private fun loadManifest(): List<RecycleBinItem> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                RecycleBinItem(o.getString("id"), o.getString("originalPath"), o.getString("originalName"), o.getString("storedPath"), o.getBoolean("isDirectory"), o.getLong("sizeBytes"), o.getLong("deletedAtMs"))
            }
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(items: List<RecycleBinItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id); put("originalPath", item.originalPath); put("originalName", item.originalName)
                put("storedPath", item.storedPath); put("isDirectory", item.isDirectory); put("sizeBytes", item.sizeBytes); put("deletedAtMs", item.deletedAtMs)
            })
        }
        manifestFile.writeText(arr.toString())
    }

    private fun computeSize(file: File): Long = if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
