package com.finderx.app.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.finderx.app.data.model.FileCategory
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun QuickLookDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onOpenFull: (FileItem) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val btnShape = RoundedCornerShape(8.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(if (isTv) 0.78f else 0.92f)
                .height(if (isTv) 580.dp else 520.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(finderColors.chromeSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isTv) MacTrafficLights(onClose = onDismiss, onExpand = { onDismiss(); onOpenFull(item) })
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onDismiss(); onOpenFull(item) },
                        modifier = Modifier.tvDialogInitialFocus().tvFocusRing(btnShape)
                    ) { Text("Open Full") }
                    if (isTv) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.tvFocusRing(btnShape)
                        ) { Text("Close") }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    val file = File(item.path)
                    when {
                        !file.exists() -> Text("Preview requires a local file", color = finderColors.secondaryText)
                        item.category == FileCategory.IMAGE -> {
                            AsyncImage(
                                model = file,
                                contentDescription = item.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                            )
                        }
                        item.category == FileCategory.VIDEO || item.category == FileCategory.AUDIO -> {
                            QuickLookMediaPreview(file)
                        }
                        item.category == FileCategory.PDF -> {
                            QuickLookPdfPreview(file)
                        }
                        item.category == FileCategory.HTML -> {
                            AndroidView(
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.allowFileAccess = true
                                        settings.javaScriptEnabled = false
                                        loadUrl(Uri.fromFile(file).toString())
                                    }
                                }
                            )
                        }
                        item.category == FileCategory.CODE -> {
                            var snippet by remember(item.path) { mutableStateOf("Loading preview...") }
                            LaunchedEffect(item.path) {
                                snippet = withContext(Dispatchers.IO) {
                                    runCatching { file.inputStream().bufferedReader().use { r -> CharArray(12_000).let { buf -> val n = r.read(buf); if (n > 0) String(buf, 0, n) else "(Empty file)" } } }
                                        .getOrDefault("Unable to read text")
                                }
                            }
                            Text(
                                text = snippet,
                                style = if (isTv) FinderTvMono else FinderMono,
                                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            )
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FinderItemIcon(item = item, size = 80.dp.tvScaled(isTv))
                                Spacer(Modifier.height(4.dp))
                                Text(item.name, style = MaterialTheme.typography.titleMedium)
                                Text("${item.category.displayName} • ${formatFileSize(item.size)}", color = finderColors.secondaryText)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLookMediaPreview(file: File) {
    val context = LocalContext.current
    val player = remember(file.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
        factory = { ctx -> PlayerView(ctx).apply { this.player = player } }
    )
}

@Composable
private fun QuickLookPdfPreview(file: File) {
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.absolutePath) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888).also { bmp ->
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        } else null
                    }
                }
            }.getOrNull()
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bitmap = bmp.asImageBitmap(), contentDescription = "PDF Page 1", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    } else {
        Text("Rendering PDF page 1...")
    }
}
