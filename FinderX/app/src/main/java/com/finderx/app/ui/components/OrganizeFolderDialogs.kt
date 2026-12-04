package com.finderx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finderx.app.data.tools.FolderOrganizer
import com.finderx.app.data.tools.OrganizePlan
import com.finderx.app.data.tools.OrganizeState
import com.finderx.app.ui.theme.LocalFinderColors
import com.finderx.app.ui.tv.TvFocusArea
import com.finderx.app.ui.tv.tvDialogInitialFocus
import com.finderx.app.ui.tv.tvFocusRing
import java.io.File

@Composable
fun OrganizeFolderDialogs(
    state: OrganizeState,
    onToggleIncludeOther: (Boolean) -> Unit,
    onToggleIncludeSubfolders: (Boolean) -> Unit,
    onConfirm: (OrganizePlan, Boolean, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    val finderColors = LocalFinderColors.current

    when (state) {
        is OrganizeState.Previewing -> {
            val plan = state.plan
            val folderName = File(state.targetDirPath).name.ifBlank { state.targetDirPath }
            val orderedEntries = plan.summary.entries
                .sortedByDescending { it.value }
            val compactSummary = orderedEntries.joinToString(", ") { (group, count) ->
                val mappedName = FolderOrganizer.FLAT_FOLDER_MAPPINGS[group] ?: group.label
                "$mappedName ($count)"
            }

            AlertDialog(
                onDismissRequest = onCancel,
                title = {
                    Text(
                        text = "Organize \"$folderName\"",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isLoading) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                Text(
                                    text = "Scanning folder...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = finderColors.secondaryText
                                )
                            }
                        } else if (plan.isEmpty) {
                            Text(
                                text = "No loose files to organize in this folder.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = finderColors.secondaryText
                            )
                        } else {
                            val fileWord = if (plan.items.size == 1) "file" else "files"
                            val folderWord = if (plan.folderCount == 1) "folder" else "folders"
                            Text(
                                text = "${plan.items.size} $fileWord → ${plan.folderCount} $folderWord",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = compactSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(finderColors.chromeSurface)
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                orderedEntries.forEach { (group, count) ->
                                    val destName = FolderOrganizer.FLAT_FOLDER_MAPPINGS[group] ?: group.label
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = destName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "$count ${if (count == 1) "file" else "files"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = finderColors.secondaryText
                                        )
                                    }
                                }
                            }
                        }

                        if (!state.isLoading && plan.skippedRecentCount > 0) {
                            val recentLabel = if (plan.skippedRecentCount == 1) {
                                "1 file was just modified and skipped"
                            } else {
                                "${plan.skippedRecentCount} files were just modified and skipped"
                            }
                            Text(
                                text = recentLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = finderColors.secondaryText
                            )
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = finderColors.hairline)

                        // Include subfolders switch
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusRing(
                                    shape = RoundedCornerShape(8.dp),
                                    area = TvFocusArea.CONTENT,
                                    focusKey = "org_toggle_subfolders"
                                )
                                .clickable(enabled = !state.isLoading) {
                                    onToggleIncludeSubfolders(!state.includeSubfolders)
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Include subfolders",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Skips existing category folders",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = finderColors.secondaryText
                                )
                            }
                            Switch(
                                checked = state.includeSubfolders,
                                onCheckedChange = { if (!state.isLoading) onToggleIncludeSubfolders(it) }
                            )
                        }

                        // Also move other files checkbox
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .tvFocusRing(
                                    shape = RoundedCornerShape(8.dp),
                                    area = TvFocusArea.CONTENT,
                                    focusKey = "org_toggle_other"
                                )
                                .clickable(enabled = !state.isLoading) {
                                    onToggleIncludeOther(!state.includeOther)
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = state.includeOther,
                                onCheckedChange = { if (!state.isLoading) onToggleIncludeOther(it) }
                            )
                            Text(
                                text = "Also move other files into an 'Other' folder",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (!state.isLoading && !plan.isEmpty) {
                            Text(
                                text = "Existing files are never overwritten. You can undo this.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                confirmButton = {
                    val canOrganize = !state.isLoading && !plan.isEmpty
                    Button(
                        onClick = { onConfirm(plan, state.includeOther, state.includeSubfolders) },
                        enabled = canOrganize,
                        modifier = Modifier
                            .then(if (canOrganize) Modifier.tvDialogInitialFocus() else Modifier)
                            .tvFocusRing(
                                shape = RoundedCornerShape(8.dp),
                                area = TvFocusArea.CONTENT,
                                focusKey = "org_dialog_confirm"
                            )
                    ) {
                        Text("Organize")
                    }
                },
                dismissButton = {
                    val focusCancelInitially = state.isLoading || plan.isEmpty
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .then(if (focusCancelInitially) Modifier.tvDialogInitialFocus() else Modifier)
                            .tvFocusRing(
                                shape = RoundedCornerShape(8.dp),
                                area = TvFocusArea.CONTENT,
                                focusKey = "org_dialog_cancel"
                            )
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        is OrganizeState.Running -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Organizing folder...") },
                text = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Moving ${state.processed} of ${state.total} files...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .tvDialogInitialFocus()
                            .tvFocusRing(
                                shape = RoundedCornerShape(8.dp),
                                area = TvFocusArea.CONTENT,
                                focusKey = "org_running_cancel"
                            )
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        else -> { /* Idle or Done */ }
    }
}
