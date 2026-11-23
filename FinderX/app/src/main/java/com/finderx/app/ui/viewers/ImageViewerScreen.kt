package com.finderx.app.ui.viewers

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.MacTrafficLights
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun ImageViewerScreen(
    initialFile: FileItem,
    images: List<FileItem>,
    onClose: () -> Unit
) {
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

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0E0E10))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xCC1C1C1E))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MacTrafficLights(onClose = onClose)
            Column(modifier = Modifier.weight(1f)) {
                Text(currentItem.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${pagerState.currentPage + 1} of ${images.size}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFAEAEB2))
            }
            if (scale > 1.05f) {
                IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                    Icon(Icons.Outlined.Refresh, "Reset zoom", tint = Color.White)
                }
            }
            if (images.size > 1) {
                IconButton(onClick = { slideshowPlaying = !slideshowPlaying }) {
                    Icon(if (slideshowPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Slideshow", tint = Color.White)
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = scale <= 1.05f,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { page ->
            val item = images[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(page) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1f) offset + pan else Offset.Zero
                        }
                    },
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
