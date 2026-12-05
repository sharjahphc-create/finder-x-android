package com.finderx.app.ui.viewers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.finderx.app.ui.state.ViewerRequest
import com.finderx.app.ui.state.ViewerType

@Composable
fun ViewerRouterScreen(
    request: ViewerRequest,
    onClose: () -> Unit,
    onSwitchViewer: (ViewerType) -> Unit,
    onMessage: (String) -> Unit
) {
    val resolvedType = BuiltInViewerPolicy.resolveViewerTypeForRequest(request.file, request.viewerType)
    if (resolvedType == null || resolvedType == ViewerType.AUTO) {
        LaunchedEffect(request) { onClose() }
        return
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
        ViewerType.HEX -> HexViewerScreen(
            file = request.file,
            onClose = onClose
        )
        ViewerType.AUTO -> Unit
    }
}
