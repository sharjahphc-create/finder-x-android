package com.finderx.app.ui.viewers

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Javascript
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.MacTrafficLights
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvDimensions
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlViewerScreen(
    file: FileItem,
    onClose: () -> Unit,
    onEditSource: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    var jsEnabled by remember { mutableStateOf(false) }
    var viewSource by remember { mutableStateOf(false) }
    var textZoom by remember { mutableIntStateOf(100) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var sourceText by remember(file.path) { mutableStateOf("") }

    LaunchedEffect(file.path, viewSource) {
        if (viewSource && sourceText.isEmpty()) {
            sourceText = withContext(Dispatchers.IO) {
                runCatching { File(file.path).readText() }.getOrDefault("Unable to read HTML source.")
            }
        }
    }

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
                Text(
                    "HTML Viewer • JS ${if (jsEnabled) "ON" else "OFF"} • $textZoom%",
                    style = MaterialTheme.typography.bodySmall,
                    color = finderColors.secondaryText
                )
            }
            IconButton(modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)), onClick = { jsEnabled = !jsEnabled; reloadNonce++ }) {
                Icon(
                    Icons.Outlined.Javascript,
                    "Toggle JavaScript",
                    tint = if (jsEnabled) MaterialTheme.colorScheme.primary else finderColors.secondaryText
                )
            }
            IconButton(modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)), onClick = { viewSource = !viewSource }) {
                Icon(
                    Icons.Outlined.Code,
                    "View Source",
                    tint = if (viewSource) MaterialTheme.colorScheme.primary else finderColors.secondaryText
                )
            }
            IconButton(modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)), onClick = { textZoom = (textZoom - 10).coerceAtLeast(50) }) {
                Icon(Icons.Outlined.ZoomOut, "Zoom Out")
            }
            IconButton(modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)), onClick = { textZoom = (textZoom + 10).coerceAtMost(250) }) {
                Icon(Icons.Outlined.ZoomIn, "Zoom In")
            }
            IconButton(modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)), onClick = { reloadNonce++ }) {
                Icon(Icons.Outlined.Refresh, "Reload")
            }
            IconButton(modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)), onClick = onEditSource) {
                Icon(Icons.Outlined.Edit, "Edit HTML")
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (viewSource) {
                Text(
                    text = sourceText,
                    style = if (isTv) FinderTvMono else FinderMono,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)
                )
            } else {
                val localUrl = remember(file.path) { Uri.fromFile(File(file.path)).toString() }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    return false
                                }
                            }
                            settings.allowFileAccess = true
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = true
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.javaScriptEnabled = jsEnabled
                            settings.textZoom = textZoom
                            loadUrl(localUrl)
                        }
                    },
                    update = { webView ->
                        val needsReload = webView.settings.javaScriptEnabled != jsEnabled || webView.tag != reloadNonce
                        webView.settings.javaScriptEnabled = jsEnabled
                        webView.settings.textZoom = textZoom
                        if (needsReload) {
                            webView.tag = reloadNonce
                            webView.loadUrl(localUrl)
                        }
                    }
                )
            }
        }
    }
}
