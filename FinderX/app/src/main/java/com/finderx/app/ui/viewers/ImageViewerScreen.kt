package com.finderx.app.ui.viewers

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.MacTrafficLights
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ImageViewerScreen(
    initialFile: FileItem,
    images: List<FileItem>,
    onClose: () -> Unit
) {
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val startIndex = remember(initialFile.path, images) {
        images.indexOfFirst { it.path == initialFile.path }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { images.size.coerceAtLeast(1) })
    var slideshowPlaying by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(pagerState.currentPage) {
        scale = 1f
        offset = Offset.Zero
    }

    LaunchedEffect(slideshowPlaying, images.size) {
        while (slideshowPlaying && images.size > 1) {
            delay(3_000L)
            val next = (pagerState.currentPage + 1) % images.size
            pagerState.animateScrollToPage(next)
        }
    }

    val currentItem = images.getOrElse(pagerState.currentPage) { initialFile }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
            .then(
                if (isTv) {
                    Modifier
                        .padding(horizontal = TvDimensions.overscanHorizontal, vertical = TvDimensions.overscanVertical)
                        .onKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown && images.size > 1 && scale <= 1.05f) {
                                when (keyEvent.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                        val prev = if (pagerState.currentPage > 0) pagerState.currentPage - 1 else images.lastIndex
                                        scope.launch { pagerState.animateScrollToPage(prev) }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                        val next = (pagerState.currentPage + 1) % images.size
                                        scope.launch { pagerState.animateScrollToPage(next) }
                                        true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xCC1C1C1E))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isTv) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .tvDialogInitialFocus()
                        .tvFocusRing(shape = RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.Outlined.Close, "Close", tint = Color.White)
                }
            } else {
                MacTrafficLights(onClose = onClose)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(currentItem.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${pagerState.currentPage + 1} of ${images.size}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFAEAEB2))
            }
            if (images.size > 1) {
                IconButton(
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                    onClick = {
                        val prev = if (pagerState.currentPage > 0) pagerState.currentPage - 1 else images.lastIndex
                        scope.launch { pagerState.animateScrollToPage(prev) }
                    }
                ) {
                    Icon(Icons.Outlined.ChevronLeft, "Previous image", tint = Color.White)
                }
                IconButton(
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                    onClick = {
                        val next = (pagerState.currentPage + 1) % images.size
                        scope.launch { pagerState.animateScrollToPage(next) }
                    }
                ) {
                    Icon(Icons.Outlined.ChevronRight, "Next image", tint = Color.White)
                }
            }
            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = {
                    val nextScale = (scale - 0.5f).coerceAtLeast(1f)
                    scale = nextScale
                    if (nextScale <= 1.05f) offset = Offset.Zero
                }
            ) {
                Icon(Icons.Outlined.ZoomOut, "Zoom out", tint = Color.White)
            }
            IconButton(
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { scale = (scale + 0.5f).coerceAtMost(5f) }
            ) {
                Icon(Icons.Outlined.ZoomIn, "Zoom in", tint = Color.White)
            }
            if (scale > 1.05f) {
                IconButton(
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                    onClick = { scale = 1f; offset = Offset.Zero }
                ) {
                    Icon(Icons.Outlined.Refresh, "Reset zoom", tint = Color.White)
                }
            }
            if (images.size > 1) {
                IconButton(
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                    onClick = { slideshowPlaying = !slideshowPlaying }
                ) {
                    Icon(if (slideshowPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Slideshow", tint = Color.White)
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isTv && scale <= 1.05f,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (isTv) Modifier.focusable() else Modifier)
        ) { page ->
            val item = images[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (!isTv) {
                            Modifier.pointerInput(page) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                                    scale = newScale
                                    offset = if (newScale > 1f) offset + pan else Offset.Zero
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = File(item.path),
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = if (page == pagerState.currentPage) scale else 1f,
                            scaleY = if (page == pagerState.currentPage) scale else 1f,
                            translationX = if (page == pagerState.currentPage) offset.x else 0f,
                            translationY = if (page == pagerState.currentPage) offset.y else 0f
                        )
                )
            }
        }
    }
}
