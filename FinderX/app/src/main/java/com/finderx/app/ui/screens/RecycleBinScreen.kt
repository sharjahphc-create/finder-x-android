package com.finderx.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.local.RecycleBinManager
import com.finderx.app.data.model.RecycleBinItem
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvFocusRing
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecycleBinScreen(
    recycleBinManager: RecycleBinManager,
    retentionDays: Int,
    onMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<RecycleBinItem>>(emptyList()) }
    val fmt = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }

    fun reload() {
        scope.launch { items = recycleBinManager.listItems() }
    }

    LaunchedEffect(Unit) { reload() }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Recycle Bin", style = MaterialTheme.typography.headlineMedium)
                Text("Auto-clean after $retentionDays days • ${formatFileSize(items.sumOf { it.sizeBytes })}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText)
            }
            if (items.isNotEmpty()) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30)),
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp), area = TvFocusArea.CONTENT, focusKey = "recycle_empty"),
                    onClick = {
                        scope.launch {
                            recycleBinManager.emptyBin()
                            reload()
                            onMessage("Recycle Bin emptied")
                        }
                    }
                ) { Text("Empty Bin") }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Recycle Bin is empty", color = finderColors.secondaryText)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { item ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.originalName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Original: ${item.originalPath}", style = MaterialTheme.typography.bodySmall, color = finderColors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${formatFileSize(item.sizeBytes)} • Deleted ${fmt.format(Date(item.deletedAtMs))}", style = MaterialTheme.typography.labelSmall, color = finderColors.secondaryText)
                            }
                            IconButton(
                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "recycle_restore_${item.id}"),
                                onClick = {
                                    scope.launch {
                                        recycleBinManager.restoreItem(item).fold(
                                            onSuccess = { reload(); onMessage("Restored ${item.originalName}") },
                                            onFailure = { onMessage("Restore failed: ${it.message}") }
                                        )
                                    }
                                }
                            ) { Icon(Icons.Outlined.RestoreFromTrash, "Restore", tint = MaterialTheme.colorScheme.primary) }
                            IconButton(
                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(8.dp), area = TvFocusArea.CONTENT, focusKey = "recycle_delete_${item.id}"),
                                onClick = {
                                    scope.launch {
                                        recycleBinManager.deletePermanently(item)
                                        reload()
                                        onMessage("Permanently deleted ${item.originalName}")
                                    }
                                }
                            ) { Icon(Icons.Outlined.DeleteForever, "Delete forever", tint = Color(0xFFFF3B30)) }
                        }
                    }
                }
            }
        }
    }
}
