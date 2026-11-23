package com.finderx.app.data.tools

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import com.finderx.app.data.model.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ApkManagerEngine(private val context: Context) {

    suspend fun listInstalledApps(includeSystemApps: Boolean = false): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        pm.getInstalledPackages(PackageManager.GET_META_DATA).mapNotNull { pkg ->
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystemApps && isSystem) return@mapNotNull null
            val apk = File(appInfo.sourceDir)
            InstalledAppInfo(
                pkg.packageName, pm.getApplicationLabel(appInfo).toString(), pkg.versionName ?: "1.0",
                appInfo.sourceDir, if (apk.exists()) apk.length() else 0L, isSystem, pkg.firstInstallTime,
                runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
            )
        }.sortedBy { it.appName.lowercase() }
    }

    suspend fun backupApk(app: InstalledAppInfo): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FinderX_APK_Backups").apply { mkdirs() }
            val dest = File(dir, "${app.appName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}_v${app.versionName}.apk")
            File(app.apkPath).copyTo(dest, overwrite = true)
            dest
        }
    }

    fun buildInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildUninstallIntent(packageName: String): Intent =
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}
