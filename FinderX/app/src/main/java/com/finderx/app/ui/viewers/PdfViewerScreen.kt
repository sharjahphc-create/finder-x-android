package com.finderx.app.ui.viewers

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.MacTrafficLights
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfViewerScreen(
    file: FileItem,
    onClose: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var zoom by remember { mutableFloatStateOf(1f) }
    val renderMutex = remember { Mutex() }

    val pdfSession = remember(file.path) {
        runCatching {
            val pfd = ParcelFileDescriptor.open(File(file.path), ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pfd to renderer
        }.getOrNull()
    }

    DisposableEffect(pdfSession) {
        onDispose {
            runCatching { pdfSession?.second?.close() }
            runCatching { pdfSession?.first?.close() }
        }
    }

    val pageCount = pdfSession?.second?.pageCount ?: 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (isTv) Modifier.padding(horizontal = TvDimensions.overscanHorizontal, vertical = TvDimensions.overscanVertical)
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(finderColors.chromeSurface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isTv) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.tvDialogInitialFocus().tvFocusRing(shape = RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.Outlined.Close, "Close")
                }
            } else {
                MacTrafficLights(onClose = onClose)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$pageCount page(s) • ${(zoom * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            if (pageCount > 1) {
                IconButton(
                    enabled = listState.firstVisibleItemIndex > 0,
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                    onClick = {
                        val target = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                        scope.launch { listState.animateScrollToItem(target) }
                    }
                ) { Icon(Icons.Outlined.ChevronLeft, "Previous page") }
                IconButton(
                    enabled = listState.firstVisibleItemIndex < pageCount - 1,
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                    onClick = {
                        val target = (listState.firstVisibleItemIndex + 1).coerceAtMost(pageCount - 1)
                        scope.launch { listState.animateScrollToItem(target) }
                    }
                ) { Icon(Icons.Outlined.ChevronRight, "Next page") }
            }
            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { zoom = (zoom - 0.2f).coerceAtLeast(0.6f) }
            ) { Icon(Icons.Outlined.ZoomOut, "Zoom out") }
            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { zoom = (zoom + 0.2f).coerceAtMost(2.4f) }
            ) { Icon(Icons.Outlined.ZoomIn, "Zoom in") }
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        if (pdfSession == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Unable to open PDF (file may be password-protected or corrupt).", color = finderColors.secondaryText)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(pageCount) { index ->
                    PdfPageCard(
                        renderer = pdfSession.second,
                        pageIndex = index,
                        mutex = renderMutex,
                        zoom = zoom
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    renderer: PdfRenderer,
    pageIndex: Int,
    mutex: Mutex,
    zoom: Float
) {
    var bitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pageIndex) {
        bitmap = withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        val scale = 2
                        Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888).also { bmp ->
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }.getOrNull()
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(scaleX = zoom, scaleY = zoom)
            )
        } else {
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                Text("Rendering page ${pageIndex + 1}...")
            }
        }
    }
}
