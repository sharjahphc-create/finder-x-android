package com.finderx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.finderx.app.data.model.FileProperties
import com.finderx.app.data.model.formatFileSize
import com.finderx.app.ui.icons.FinderItemIcon
import com.finderx.app.ui.theme.FinderMono
import com.finderx.app.ui.theme.FinderTvMono
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.LocalIsTv
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import com.finderx.app.ui.tv.tvScaled
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PropertiesDialog(
    properties: FileProperties,
    onDismiss: () -> Unit,
    onCopiedMessage: (String) -> Unit
) {
    val finderColors = LocalFinderColors.current
    val isTv = LocalIsTv.current
    val clipboard = LocalClipboardManager.current
    val fmt = remember { SimpleDateFormat("MMM d, yyyy 'at' HH:mm:ss", Locale.getDefault()) }
    val btnShape = RoundedCornerShape(8.dp)

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(finderColors.chromeSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isTv) MacTrafficLights(onClose = onDismiss)
                    Text("Get Info", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.tvDialogInitialFocus().tvFocusRing(btnShape)
                    ) { Text("Done") }
                }
                HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FinderItemIcon(item = properties.file, size = 48.dp.tvScaled(isTv))
                        Column {
                            Text(properties.file.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${properties.file.category.displayName} • ${formatFileSize(properties.sizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                    PropRow("Location", properties.absolutePath)
                    PropRow("Size", "${formatFileSize(properties.sizeBytes)} (${properties.sizeBytes} bytes)")
                    if (properties.file.isDirectory) PropRow("Contains", "${properties.itemCount} item(s)")
                    PropRow("MIME Type", properties.mimeType)
                    PropRow("Modified", fmt.format(Date(properties.lastModified)))
                    PropRow("Created", fmt.format(Date(properties.createdTime)))
                    PropRow("Permissions", properties.permissionsPosix)

                    properties.md5?.let { md5 ->
                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)
                        ChecksumRow("MD5", md5, isTv) {
                            clipboard.setText(AnnotatedString(md5))
                            onCopiedMessage("Copied MD5 checksum")
                        }
                    }
                    properties.sha256?.let { sha ->
                        ChecksumRow("SHA-256", sha, isTv) {
                            clipboard.setText(AnnotatedString(sha))
                            onCopiedMessage("Copied SHA-256 checksum")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun PropRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalFinderColors.current.secondaryText)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ChecksumRow(label: String, hash: String, isTv: Boolean, onCopy: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = LocalFinderColors.current.secondaryText)
            TextButton(onClick = onCopy, modifier = Modifier.tvFocusRing(RoundedCornerShape(8.dp))) { Text("Copy") }
        }
        Text(hash, style = if (isTv) FinderTvMono else FinderMono)
    }
}
