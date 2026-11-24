package com.finderx.app.data.tools

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.finderx.app.data.model.InstalledAppInfo
import com.finderx.app.service.ApkInstallResultReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.zip.ZipFile

data class LocalApkFileInfo(
    val file: File,
    val displayName: String,
    val packageName: String,
    val versionName: String,
    val sizeBytes: Long,
    val isSplitBundle: Boolean
)

class ApkManagerEngine(private val context: Context) {

    fun canRequestPackageInstalls(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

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

    suspend fun scanLocalApkFiles(): List<LocalApkFileInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val root = Environment.getExternalStorageDirectory()
        val searchDirs = listOf(
            File(root, "Download"),
            File(root, "Download/FinderX_APK_Backups"),
            File(root, "Download/FinderX_Received"),
            File(root, "Documents"),
            root
        ).filter { it.exists() && it.isDirectory }.distinctBy { it.absolutePath }

        val found = linkedMapOf<String, File>()
        fun collect(dir: File, depth: Int) {
            if (depth > 3 || found.size >= 200) return
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith(".")) return@forEach
                if (f.isFile) {
                    val ext = f.extension.lowercase(Locale.ROOT)
                    if (ext in setOf("apk", "apks", "xapk", "apkm")) {
                        found[f.absolutePath] = f
                    }
                } else if (f.isDirectory && dir != root) {
                    collect(f, depth + 1)
                }
            }
        }
        searchDirs.forEach { collect(it, 0) }

        found.values.map { file ->
            val ext = file.extension.lowercase(Locale.ROOT)
            val isSplit = ext != "apk"
            if (!isSplit) {
                val pkgInfo = runCatching {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(file.absolutePath, 0)
                }.getOrNull()
                val label = pkgInfo?.applicationInfo?.let { ai ->
                    ai.sourceDir = file.absolutePath
                    ai.publicSourceDir = file.absolutePath
                    runCatching { pm.getApplicationLabel(ai).toString() }.getOrNull()
                } ?: file.nameWithoutExtension
                LocalApkFileInfo(
                    file = file,
                    displayName = label,
                    packageName = pkgInfo?.packageName ?: file.name,
                    versionName = pkgInfo?.versionName ?: "—",
                    sizeBytes = file.length(),
                    isSplitBundle = false
                )
            } else {
                LocalApkFileInfo(
                    file = file,
                    displayName = file.nameWithoutExtension,
                    packageName = "${ext.uppercase(Locale.ROOT)} split bundle",
                    versionName = "Multi-APK",
                    sizeBytes = file.length(),
                    isSplitBundle = true
                )
            }
        }.sortedByDescending { it.file.lastModified() }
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
        val shareableFile = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            apkFile
        }.getOrElse {
            val stageDir = File(context.cacheDir, "apk_install").apply { mkdirs() }
            val staged = File(stageDir, apkFile.name)
            apkFile.copyTo(staged, overwrite = true)
            staged
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareableFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun installSplitBundle(bundleFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            var apkEntryCount = 0
            try {
                ZipFile(bundleFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (!entry.isDirectory && entry.name.lowercase(Locale.ROOT).endsWith(".apk")) {
                            val safeEntryName = entry.name.substringAfterLast('/').ifBlank { "split_$apkEntryCount.apk" }
                            val size = if (entry.size >= 0L) entry.size else -1L
                            session.openWrite(safeEntryName, 0, size).use { out ->
                                zip.getInputStream(entry).use { inp ->
                                    inp.copyTo(out, 64 * 1024)
                                }
                                session.fsync(out)
                            }
                            apkEntryCount++
                        }
                    }
                }
                if (apkEntryCount == 0) {
                    session.abandon()
                    error("No .apk splits found inside ${bundleFile.name}")
                }
                val callbackIntent = Intent(context, ApkInstallResultReceiver::class.java)
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pendingIntent.intentSender)
                "Preparing install for ${bundleFile.name} ($apkEntryCount APK split(s))..."
            } catch (e: Exception) {
                runCatching { session.abandon() }
                throw e
            } finally {
                runCatching { session.close() }
            }
        }
    }

    suspend fun installApkViaSession(apkFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                session.openWrite(apkFile.name, 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { inp -> inp.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                val callbackIntent = Intent(context, ApkInstallResultReceiver::class.java)
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pendingIntent.intentSender)
                "Launching installer for ${apkFile.name}..."
            } catch (e: Exception) {
                runCatching { session.abandon() }
                throw e
            } finally {
                runCatching { session.close() }
            }
        }
    }

    fun buildUninstallIntent(packageName: String): Intent =
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
}
