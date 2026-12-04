package com.finderx.app.ui.viewers

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.formatFileSize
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
import java.io.RandomAccessFile
import kotlin.math.ceil

@Composable
fun HexViewerScreen(
    file: FileItem,
    onClose: () -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val monoStyle = if (isTv) FinderTvMono else FinderMono
    val pageBytes = 16 * 256 // 4 KB per page
    var pageIndex by remember(file.path) { mutableIntStateOf(0) }
    var rows by remember(file.path) { mutableStateOf<List<String>>(emptyList()) }
    val totalLength = remember(file.path) { File(file.path).length() }
    val totalPages = remember(totalLength) { ceil(totalLength.coerceAtLeast(1L).toDouble() / pageBytes).toInt() }

    LaunchedEffect(file.path, pageIndex) {
        rows = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(file.path)
                val offset = pageIndex.toLong() * pageBytes
                val buf = ByteArray(pageBytes)
                val read = RandomAccessFile(f, "r").use { raf ->
                    raf.seek(offset)
                    raf.read(buf).coerceAtLeast(0)
                }
                val result = mutableListOf<String>()
                var i = 0
                while (i < read) {
                    val lineOffset = offset + i
                    val hexPart = StringBuilder()
                    val asciiPart = StringBuilder()
                    for (j in 0 until 16) {
                        if (i + j < read) {
                            val b = buf[i + j].toInt() and 0xFF
                            hexPart.append("%02X ".format(b))
                            asciiPart.append(if (b in 32..126) b.toChar() else '.')
                        } else {
                            hexPart.append("   ")
                            asciiPart.append(' ')
                        }
                        if (j == 7) hexPart.append(' ')
                    }
                    result += "%08X  %s |%s|".format(lineOffset, hexPart.toString(), asciiPart.toString())
                    i += 16
                }
                result
            }.getOrDefault(listOf("Unable to read binary data."))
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
                Text("Hex Inspector • ${formatFileSize(totalLength)} • Page ${pageIndex + 1}/$totalPages", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            TextButton(
                enabled = pageIndex > 0,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { pageIndex-- }
            ) { Text("Prev") }
            TextButton(
                enabled = pageIndex < totalPages - 1,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp)),
                onClick = { pageIndex++ }
            ) { Text("Next") }
        }
        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items(rows.size) { idx ->
                Text(rows[idx], style = monoStyle)
            }
        }
    }
}
