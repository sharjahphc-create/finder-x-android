package com.finderx.app.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.TagColor
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

class SafFileHelper(private val context: Context) {

    fun persistTreeUri(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
    }

    fun getPersistedTrees(): List<Uri> =
        context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }

    fun getTreeDisplayName(treeUri: Uri): String =
        DocumentFile.fromTreeUri(context, treeUri)?.name ?: treeUri.lastPathSegment?.substringAfterLast(':') ?: "External Drive"

    fun listChildren(dirUri: Uri, showHidden: Boolean, tags: Map<String, TagColor>): List<FileItem> {
        val doc = DocumentFile.fromTreeUri(context, dirUri) ?: DocumentFile.fromSingleUri(context, dirUri) ?: return emptyList()
        return doc.listFiles().mapNotNull { child ->
            val name = child.name ?: return@mapNotNull null
            if (!showHidden && name.startsWith(".")) return@mapNotNull null
            val isDir = child.isDirectory
            val uriStr = child.uri.toString()
            FileItem(
                path = uriStr, name = name, isDirectory = isDir, size = if (isDir) 0L else child.length(),
                lastModified = child.lastModified(), isHidden = name.startsWith("."),
                extension = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT),
                mimeType = child.type ?: if (isDir) "inode/directory" else "*/*",
                isReadable = child.canRead(), isWritable = child.canWrite(), safUri = child.uri, tagColor = tags[uriStr]
            )
        }
    }

    fun createDirectory(parentUri: Uri, name: String): FileItem? {
        val created = DocumentFile.fromTreeUri(context, parentUri)?.createDirectory(name) ?: return null
        return FileItem(created.uri.toString(), created.name ?: name, true, 0L, created.lastModified(), mimeType = "inode/directory", safUri = created.uri)
    }

    fun createFile(parentUri: Uri, name: String, mimeType: String, content: ByteArray): FileItem? {
        val created = DocumentFile.fromTreeUri(context, parentUri)?.createFile(mimeType, name) ?: return null
        if (content.isNotEmpty()) context.contentResolver.openOutputStream(created.uri)?.use { it.write(content) }
        return FileItem(created.uri.toString(), created.name ?: name, false, content.size.toLong(), created.lastModified(), mimeType = created.type ?: mimeType, safUri = created.uri)
    }

    fun rename(uri: Uri, newName: String): FileItem? {
        val doc = DocumentFile.fromSingleUri(context, uri) ?: DocumentFile.fromTreeUri(context, uri) ?: return null
        if (!doc.renameTo(newName)) return null
        val isDir = doc.isDirectory
        return FileItem(doc.uri.toString(), doc.name ?: newName, isDir, if (isDir) 0L else doc.length(), doc.lastModified(), mimeType = doc.type ?: "*/*", safUri = doc.uri)
    }

    fun delete(uri: Uri): Boolean =
        (DocumentFile.fromSingleUri(context, uri) ?: DocumentFile.fromTreeUri(context, uri))?.delete() ?: false

    fun openInputStream(uri: Uri): InputStream? = context.contentResolver.openInputStream(uri)
    fun openOutputStream(uri: Uri): OutputStream? = context.contentResolver.openOutputStream(uri)
}
