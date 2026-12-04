package com.finderx.app.di

import android.content.Context
import com.finderx.app.data.archive.ArchiveManager
import com.finderx.app.data.cloud.CloudManager
import com.finderx.app.data.local.FileSystemRepository
import com.finderx.app.data.local.RecycleBinManager
import com.finderx.app.data.local.RootShellHelper
import com.finderx.app.data.local.SafFileHelper
import com.finderx.app.data.local.ShizukuFileHelper
import com.finderx.app.data.local.StorageAnalyzer
import com.finderx.app.data.local.UndoManager
import com.finderx.app.data.network.FtpServerEngine
import com.finderx.app.data.network.FtpTlsCertificateManager
import com.finderx.app.data.network.RemoteFileClient
import com.finderx.app.data.network.WebFsServerEngine
import com.finderx.app.data.network.WifiShareEngine
import com.finderx.app.data.preferences.SecureCredentialStore
import com.finderx.app.data.preferences.SettingsRepository
import com.finderx.app.data.tools.ApkManagerEngine
import com.finderx.app.data.tools.ApkSafetyInspector
import com.finderx.app.data.tools.FileToolsEngine
import com.finderx.app.data.tools.SecureVaultEngine
import java.io.File

class AppContainer(val appContext: Context) {
    val settingsRepository = SettingsRepository(appContext)
    val secureCredentialStore = SecureCredentialStore(appContext)
    val rootShellHelper = RootShellHelper()
    val safFileHelper = SafFileHelper(appContext)
    val shizukuFileHelper = ShizukuFileHelper(appContext)
    val recycleBinManager = RecycleBinManager(appContext)
    val undoManager = UndoManager(recycleBinManager)
    val fileSystemRepository = FileSystemRepository(appContext, safFileHelper, rootShellHelper, shizukuFileHelper, recycleBinManager)
    val storageAnalyzer = StorageAnalyzer(appContext)
    val archiveManager = ArchiveManager()
    val ftpTlsCertificateManager = FtpTlsCertificateManager(
        keystoreFile = File(appContext.filesDir, "ftp_tls_keystore.p12"),
        keystorePassword = secureCredentialStore.getOrCreateFtpTlsKeystorePassword()
    )
    val ftpServerEngine = FtpServerEngine(ftpTlsCertificateManager)
    val webFsServerEngine = WebFsServerEngine(appContext)
    val wifiShareEngine = WifiShareEngine(appContext, secureCredentialStore)
    val remoteFileClient = RemoteFileClient()
    val cloudManager = CloudManager(secureCredentialStore)
    val fileToolsEngine = FileToolsEngine(appContext)
    val apkManagerEngine = ApkManagerEngine(appContext)
    val apkSafetyInspector = ApkSafetyInspector(appContext)
    val secureVaultEngine = SecureVaultEngine(appContext, secureCredentialStore)
}
