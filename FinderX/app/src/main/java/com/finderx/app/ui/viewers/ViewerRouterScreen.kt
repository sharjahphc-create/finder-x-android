package com.finderx.app.ui.viewers

import androidx.compose.runtime.Composable
import com.finderx.app.data.model.FileCategory
import com.finderx.app.ui.state.ViewerRequest
import com.finderx.app.ui.state.ViewerType

@Composable
fun ViewerRouterScreen(
    request: ViewerRequest,
    onClose: () -> Unit,
    onSwitchViewer: (ViewerType) -> Unit,
    onMessage: (String) -> Unit
) {
    val resolvedType = if (request.viewerType != ViewerType.AUTO) {
        request.viewerType
    } else {
        when (request.file.category) {
            FileCategory.HTML -> ViewerType.HTML
            FileCategory.IMAGE -> ViewerType.IMAGE
            FileCategory.VIDEO, FileCategory.AUDIO -> ViewerType.MEDIA
            FileCategory.PDF -> ViewerType.PDF
            FileCategory.CODE -> if (request.file.extension == "md" || request.file.extension == "markdown") ViewerType.MARKDOWN else ViewerType.CODE_EDITOR
            else -> ViewerType.HEX
        }
    }

    when (resolvedType) {
        ViewerType.HTML -> HtmlViewerScreen(
            file = request.file,
            onClose = onClose,
            onEditSource = { onSwitchViewer(ViewerType.CODE_EDITOR) }
        )
        ViewerType.CODE_EDITOR -> CodeTextEditorScreen(
            file = request.file,
            onClose = onClose,
            onMessage = onMessage
        )
        ViewerType.IMAGE -> ImageViewerScreen(
            initialFile = request.file,
            images = request.siblingImages.ifEmpty { listOf(request.file) },
            onClose = onClose
        )
        ViewerType.MEDIA -> MediaPlayerScreen(
            file = request.file,
            onClose = onClose
        )
        ViewerType.PDF -> PdfViewerScreen(
            file = request.file,
            onClose = onClose
        )
        ViewerType.MARKDOWN -> MarkdownPreviewScreen(
            file = request.file,
            onClose = onClose,
            onEditSource = { onSwitchViewer(ViewerType.CODE_EDITOR) }
        )
        ViewerType.HEX, ViewerType.AUTO -> HexViewerScreen(
            file = request.file,
            onClose = onClose
        )
    }
}
