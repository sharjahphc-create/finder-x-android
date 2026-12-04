package com.finderx.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.local.StorageAnalyzer
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.StorageAnalysisResult
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import kotlinx.coroutines.launch

@Composable
fun StorageAnalyzerScreen(
    analyzer: StorageAnalyzer,
    rootPath: String,
    onOpenFile: (FileItem) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<StorageAnalysisResult?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var scannedCount by remember { mutableIntStateOf(0) }

    fun runAnalysis() {
        scope.launch {
            isScanning = true
            scannedCount = 0
            result = analyzer.analyze(rootPath) { count -> scannedCount = count }
            isScanning = false
        }
    }

    LaunchedEffect(Unit) { runAnalysis() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Storage Analyzer", style = MaterialTheme.typography.headlineMedium)
                    Text("Usage breakdown by file type", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                }
                Button(
                    enabled = !isScanning,
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "storage_rescan"),
                    onClick = { runAnalysis() }
                ) { Text(if (isScanning) "Scanning..." else "Rescan") }
            }
        }

        if (isScanning && result == null) {
            item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator()
                        Text("Scanned $scannedCount files...", color = finderColors.secondaryText)
                    }
                }
            }
        }

        result?.let { data ->
            item {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Used: ${formatFileSize(data.usedStorageBytes)}", fontWeight = FontWeight.SemiBold)
                            Text("Free: ${formatFileSize(data.freeStorageBytes)} of ${formatFileSize(data.totalStorageBytes)}", color = finderColors.secondaryText, style = MaterialTheme.typography.bodySmall)
                        }

                        // macOS-style segmented storage bar
                        val totalCategorized = data.categories.sumOf { it.totalBytes }.coerceAtLeast(1L)
                        Canvas(modifier = Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(6.dp))) {
                            drawRoundRect(Color(0x228E8E93), cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()))
                            var x = 0f
                            data.categories.forEach { stat ->
                                val w = (stat.totalBytes.toFloat() / totalCategorized.toFloat()) * size.width
                                if (w >= 2f) {
                                    drawRect(Color(stat.colorHex), Offset(x, 0f), Size(w, size.height))
                                    x += w + 1.5f
                                }
                            }
                        }

                        data.categories.forEach { stat ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(stat.colorHex)))
                                Text(stat.category.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text("${stat.fileCount} files", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
                                Text(formatFileSize(stat.totalBytes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            if (data.largestFiles.isNotEmpty()) {
                item {
                    Text("Largest Files", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
                }
                items(data.largestFiles, key = { it.path }) { file ->
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenFile(file) }
                                .tvFocusRing(shape = RoundedCornerShape(10.dp), area = TvFocusArea.CONTENT, focusKey = "largest_${file.path}")
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FinderItemIcon(item = file, size = 34.dp.tvScaled(isTv))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.path, style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatFileSize(file.size), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = Color.Transparent)
                }
            }
        }
    }
}
