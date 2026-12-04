package com.finderx.app.data.tools

import android.content.Context
import android.os.Environment
import com.finderx.app.data.local.MoveEntry
import com.finderx.app.data.model.DownloadGroup
import java.io.File

sealed class OrganizeDownloadsState {
    data object Idle : OrganizeDownloadsState()
    data class Previewing(val plan: OrganizePlan) : OrganizeDownloadsState()
    data class Running(val processed: Int, val total: Int) : OrganizeDownloadsState()
    data class Done(val movedCount: Int) : OrganizeDownloadsState()
}

/**
 * Thin compatibility wrapper around [FolderOrganizer] preserving the nested Downloads folder
 * layout (Documents/PDF, Documents/Word, etc.) and 60-second recent-file guard used by
 * DownloadsByTypeScreen and existing DownloadOrganizerTest unit tests.
 */
object DownloadOrganizer {

    val FOLDER_MAPPINGS: Map<DownloadGroup, String> =
        FolderOrganizer.NESTED_FOLDER_MAPPINGS.filterKeys { it != DownloadGroup.OTHER }

    suspend fun buildPlan(
        downloadsDir: File = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        nowMs: Long = System.currentTimeMillis()
    ): OrganizePlan = FolderOrganizer.buildPlan(
        targetDir = downloadsDir,
        nestedDocuments = true,
        includeOther = false,
        includeSubfolders = false,
        recentThresholdMs = FolderOrganizer.DOWNLOADS_RECENT_THRESHOLD_MS,
        nowMs = nowMs
    )

    suspend fun applyPlan(
        plan: OrganizePlan,
        context: Context? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<MoveEntry> = FolderOrganizer.applyPlan(
        plan = plan,
        context = context,
        onProgress = onProgress
    ).entries

    suspend fun applyPlan(
        plan: OrganizePlan,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<MoveEntry> = applyPlan(plan = plan, context = null, onProgress = onProgress)
}
