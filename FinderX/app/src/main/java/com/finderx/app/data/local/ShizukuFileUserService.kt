package com.finderx.app.data.local

import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import kotlin.system.exitProcess

@Keep
class ShizukuFileUserService @Keep constructor() : IShizukuFileService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun listDirectoryJson(path: String, showHidden: Boolean): String {
        val dir = File(path)
        val arr = JSONArray()
        val children = dir.listFiles() ?: return "ERROR:Directory unreadable or does not exist: $path"
        for (child in children) {
            val name = child.name
            if (!showHidden && name.startsWith(".")) continue
            val isDir = child.isDirectory
            arr.put(
                JSONObject().apply {
                    put("path", child.absolutePath)
                    put("name", name)
                    put("isDirectory", isDir)
                    put("size", if (isDir) 0L else child.length())
                    put("lastModified", child.lastModified())
                    put("childCount", if (isDir) child.list()?.size ?: 0 else 0)
                    put("isReadable", child.canRead())
                    put("isWritable", child.canWrite())
                }
            )
        }
        return arr.toString()
    }

    override fun exists(path: String): Boolean = File(path).exists()

    override fun isDirectory(path: String): Boolean = File(path).isDirectory

    override fun mkdirs(path: String): Boolean {
        val target = File(path)
        return target.exists() && target.isDirectory || target.mkdirs()
    }

    override fun createEmptyFile(path: String): Boolean = runCatching {
        val target = File(path)
        target.parentFile?.mkdirs()
        target.createNewFile()
    }.getOrDefault(false)

    override fun rename(srcPath: String, destPath: String): Boolean = runCatching {
        val src = File(srcPath)
        val dst = File(destPath)
        if (src.renameTo(dst)) true
        else copyInternal(srcPath, destPath, true)
    }.getOrDefault(false)

    override fun deletePath(path: String): Boolean = runCatching {
        File(path).deleteRecursively()
    }.getOrDefault(false)

    override fun copyInternal(srcPath: String, destPath: String, isMove: Boolean): Boolean = runCatching {
        val src = File(srcPath)
        val dst = File(destPath)
        if (!src.exists()) return@runCatching false
        if (isMove && src.renameTo(dst)) return@runCatching true
        copyRecursive(src, dst)
        if (isMove) src.deleteRecursively()
        true
    }.getOrDefault(false)

    override fun readFileToFd(srcPath: String, destFd: ParcelFileDescriptor?): Boolean {
        if (destFd == null) return false
        return runCatching {
            val src = File(srcPath)
            if (!src.exists() || !src.isFile) {
                destFd.close()
                return@runCatching false
            }
            ParcelFileDescriptor.AutoCloseOutputStream(destFd).use { out ->
                FileInputStream(src).use { inp ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
            true
        }.getOrElse {
            runCatching { destFd.close() }
            false
        }
    }

    override fun writeFdToFile(srcFd: ParcelFileDescriptor?, destPath: String): Boolean {
        if (srcFd == null) return false
        return runCatching {
            val dst = File(destPath)
            dst.parentFile?.mkdirs()
            ParcelFileDescriptor.AutoCloseInputStream(srcFd).use { inp ->
                FileOutputStream(dst).use { out ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
            true
        }.getOrElse {
            runCatching { srcFd.close() }
            false
        }
    }

    override fun getFileInfoJson(path: String): String {
        val file = File(path)
        if (!file.exists()) return "{}"
        var totalSize = 0L
        var count = 0
        if (file.isDirectory) {
            fun measure(d: File) {
                d.listFiles()?.forEach { c ->
                    count++
                    if (c.isDirectory) measure(c) else totalSize += c.length()
                }
            }
            measure(file)
        } else {
            totalSize = file.length()
            count = 1
        }
        val createdMs = runCatching {
            Files.readAttributes(file.toPath(), BasicFileAttributes::class.java).creationTime().toMillis()
        }.getOrDefault(file.lastModified())
        val posix = runCatching {
            PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath()))
        }.getOrElse {
            buildString {
                append(if (file.isDirectory) 'd' else '-')
                append(if (file.canRead()) 'r' else '-')
                append(if (file.canWrite()) 'w' else '-')
                append(if (file.canExecute()) 'x' else '-')
                append("------")
            }
        }
        return JSONObject().apply {
            put("sizeBytes", totalSize)
            put("itemCount", count)
            put("lastModified", file.lastModified())
            put("createdTime", createdMs)
            put("permissionsPosix", posix)
        }.toString()
    }

    private fun copyRecursive(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { inp ->
                FileOutputStream(dst).use { out ->
                    inp.copyTo(out, 64 * 1024)
                }
            }
        }
    }
}
