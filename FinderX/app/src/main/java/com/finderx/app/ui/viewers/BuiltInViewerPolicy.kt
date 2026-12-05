package com.finderx.app.ui.viewers

import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.state.ViewerType
import java.util.Locale

/**
 * Pure-JVM policy deciding which files have a built-in FinderX viewer under ViewerType.AUTO
 * versus which files should be handed to the system "Open with" chooser.
 */
object BuiltInViewerPolicy {

    fun resolveBuiltInViewerType(category: FileCategory, extension: String = ""): ViewerType? =
        when (category) {
            FileCategory.HTML -> ViewerType.HTML
            FileCategory.IMAGE -> ViewerType.IMAGE
            FileCategory.VIDEO, FileCategory.AUDIO -> ViewerType.MEDIA
            FileCategory.PDF -> ViewerType.PDF
            FileCategory.CODE -> {
                val ext = extension.lowercase(Locale.ROOT)
                if (ext == "md" || ext == "markdown") ViewerType.MARKDOWN else ViewerType.CODE_EDITOR
            }
            FileCategory.FOLDER,
            FileCategory.DOCUMENT,
            FileCategory.ARCHIVE,
            FileCategory.APK,
            FileCategory.OTHER -> null
        }

    fun hasBuiltInViewer(category: FileCategory): Boolean =
        resolveBuiltInViewerType(category) != null

    fun hasBuiltInViewer(item: FileItem): Boolean =
        resolveBuiltInViewerType(item.category, item.extension) != null

    fun resolveViewerTypeForRequest(item: FileItem, requestedType: ViewerType): ViewerType? =
        if (requestedType != ViewerType.AUTO) {
            requestedType
        } else {
            resolveBuiltInViewerType(item.category, item.extension)
        }
}
