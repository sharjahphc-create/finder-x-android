package com.finderx.app.data.local

import com.finderx.app.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale

class RootShellHelper {

    @Volatile private var cachedRootAvailable: Boolean? = null

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        cachedRootAvailable?.let { return@withContext it }
        val available = runCatching {
            val proc = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor() == 0 && out.contains("uid=0")
        }.getOrDefault(false)
        cachedRootAvailable = available
        available
    }

    suspend fun listDirectory(path: String, showHidden: Boolean): List<FileItem> = withContext(Dispatchers.IO) {
        val lines = execRoot("ls ${if (showHidden) "-la" else "-l"} ${shellQuote(path)}")
        val parent = if (path == "/") "" else path.trimEnd('/')
        val results = mutableListOf<FileItem>()
        for (line in lines) {
            if (line.startsWith("total ") || line.length < 10) continue
            val first = line[0]
            if (first != 'd' && first != '-' && first != 'l') continue
            val parts = line.trim().split(Regex("\\s+"), limit = 8)
            if (parts.size < 8) continue
            val name = parts[7].substringBefore(" -> ")
            if (name == "." || name == "..") continue
            val isDir = first == 'd'
            results += FileItem(
                path = "$parent/$name", name = name, isDirectory = isDir,
                size = if (isDir) 0L else parts[4].toLongOrNull() ?: 0L,
                lastModified = System.currentTimeMillis(), isHidden = name.startsWith("."),
                extension = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT),
                mimeType = if (isDir) "inode/directory" else "*/*"
            )
        }
        results
    }

    suspend fun mkdir(path: String): Boolean = execRootStatus("mkdir -p ${shellQuote(path)}")
    suspend fun move(src: String, dst: String): Boolean = execRootStatus("mv ${shellQuote(src)} ${shellQuote(dst)}")
    suspend fun copy(src: String, dst: String): Boolean = execRootStatus("cp -r ${shellQuote(src)} ${shellQuote(dst)}")
    suspend fun delete(path: String): Boolean = execRootStatus("rm -rf ${shellQuote(path)}")

    private suspend fun execRoot(command: String): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val proc = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
            val lines = BufferedReader(InputStreamReader(proc.inputStream)).readLines()
            proc.waitFor(); lines
        }.getOrDefault(emptyList())
    }

    private suspend fun execRootStatus(command: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { ProcessBuilder("su", "-c", command).redirectErrorStream(true).start().waitFor() == 0 }.getOrDefault(false)
    }

    private fun shellQuote(arg: String): String = "'${arg.replace("'", "'\\''")}'"
}
