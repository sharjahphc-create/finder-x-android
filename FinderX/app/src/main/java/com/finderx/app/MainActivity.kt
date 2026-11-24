package com.finderx.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.PermissionOnboardingScreen
import com.finderx.app.ui.screens.MainFinderScreen
import com.finderx.app.ui.state.MainViewModel
import com.finderx.app.ui.theme.FinderXTheme
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val appContainer by lazy { (application as FinderXApp).container }
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(appContainer)
    }

    private var hasStorageAccess by mutableStateOf(false)
    private var onboardingBypassed by mutableStateOf(false)
    private var canInstallApps by mutableStateOf(false)
    private var pendingInstallApk: FileItem? = null

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasStorageAccess = checkStoragePermission()
        if (hasStorageAccess) viewModel.refreshAllPanes()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    private val allFilesAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hasStorageAccess = checkStoragePermission()
        if (hasStorageAccess) viewModel.refreshAllPanes()
    }

    private val safTreePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            appContainer.safFileHelper.persistTreeUri(uri)
            viewModel.onSafTreeAdded(uri)
        }
    }

    private val unknownSourcesPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val allowed = appContainer.apkManagerEngine.canRequestPackageInstalls()
        canInstallApps = allowed
        val pending = pendingInstallApk
        pendingInstallApk = null
        if (allowed && pending != null) {
            installApkItem(pending)
        } else if (allowed) {
            viewModel.showMessage("Installing apps is now allowed")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hasStorageAccess = checkStoragePermission()
        canInstallApps = appContainer.apkManagerEngine.canRequestPackageInstalls()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsState()

            LaunchedEffect(settings.languageTag) {
                val desired = if (settings.languageTag == "system") {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(settings.languageTag)
                }
                if (AppCompatDelegate.getApplicationLocales() != desired) {
                    AppCompatDelegate.setApplicationLocales(desired)
                }
            }

            FinderXTheme(
                themeMode = settings.themeMode,
                accentColorHex = settings.accentColorHex
            ) {
                if (!hasStorageAccess && !onboardingBypassed) {
                    PermissionOnboardingScreen(
                        isAndroid11OrHigher = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                        onRequestAllFilesAccess = { requestStorageAccess() },
                        onPickSafFolder = { safTreePickerLauncher.launch(null) },
                        onContinueLimited = {
                            onboardingBypassed = true
                            viewModel.refreshAllPanes()
                        }
                    )
                } else {
                    MainFinderScreen(
                        viewModel = viewModel,
                        onOpenSafPicker = { safTreePickerLauncher.launch(null) },
                        onShareFiles = { files -> shareFiles(files) },
                        onOpenWith = { file -> openWith(file) },
                        onCreateShortcut = { file -> createShortcut(file) },
                        onRequestAllFilesAccess = { requestStorageAccess() },
                        canInstallApps = canInstallApps,
                        onInstallApk = { apk -> installApkItem(apk) },
                        onRequestInstallAppsPermission = { requestInstallAppsPermission() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appContainer.shizukuFileHelper.refreshStatus()
        canInstallApps = appContainer.apkManagerEngine.canRequestPackageInstalls()
        val granted = checkStoragePermission()
        if (granted != hasStorageAccess) {
            hasStorageAccess = granted
            if (granted) viewModel.refreshAllPanes()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val shortcutPath = intent?.getStringExtra(EXTRA_SHORTCUT_PATH) ?: return
        val isDir = intent.getBooleanExtra(EXTRA_SHORTCUT_IS_DIR, true)
        if (isDir) viewModel.navigateActivePane(shortcutPath) else viewModel.openFileFromPath(shortcutPath)
    }

    private fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val read = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            val write = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            read && write
        }
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            try {
                allFilesAccessLauncher.launch(intent)
            } catch (_: Exception) {
                allFilesAccessLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyStoragePermissionLauncher.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            )
        }
    }

    private fun shareFiles(files: List<FileItem>) {
        val intent = appContainer.fileSystemRepository.buildShareIntent(files) ?: return
        startActivity(Intent.createChooser(intent, "Share via"))
    }

    private fun openWith(file: FileItem) {
        val intent = appContainer.fileSystemRepository.buildOpenWithIntent(file) ?: return
        startActivity(Intent.createChooser(intent, "Open ${file.name} with"))
    }

    private fun createShortcut(file: FileItem) {
        val ok = appContainer.fileSystemRepository.pinHomeShortcut(file)
        viewModel.showMessage(if (ok) "Shortcut requested for ${file.name}" else "Launcher does not support pinned shortcuts")
    }

    private fun requestInstallAppsPermission() {
        runCatching {
            unknownSourcesPermissionLauncher.launch(appContainer.apkManagerEngine.buildUnknownSourcesSettingsIntent())
        }.onFailure {
            viewModel.showMessage("Open Android Settings → Apps → FinderX → Install unknown apps")
        }
    }

    private fun installApkItem(item: FileItem) {
        val file = File(item.path)
        if (!file.exists()) {
            viewModel.showMessage("APK file not found: ${item.name}")
            return
        }
        val allowed = appContainer.apkManagerEngine.canRequestPackageInstalls()
        canInstallApps = allowed
        if (!allowed) {
            pendingInstallApk = item
            viewModel.showMessage("Allow 'Install unknown apps' for FinderX to install ${item.name}")
            requestInstallAppsPermission()
            return
        }
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in setOf("apks", "xapk", "apkm")) {
            lifecycleScope.launch {
                viewModel.showMessage("Preparing ${file.name}...")
                appContainer.apkManagerEngine.installSplitBundle(file).fold(
                    onSuccess = { msg -> viewModel.showMessage(msg) },
                    onFailure = { err -> viewModel.showMessage("Split install failed: ${err.message}") }
                )
            }
        } else {
            runCatching {
                startActivity(appContainer.apkManagerEngine.buildInstallApkIntent(file))
            }.onFailure {
                lifecycleScope.launch {
                    appContainer.apkManagerEngine.installApkViaSession(file).fold(
                        onSuccess = { msg -> viewModel.showMessage(msg) },
                        onFailure = { err -> viewModel.showMessage("Unable to install APK: ${err.message}") }
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_SHORTCUT_PATH = "com.finderx.app.EXTRA_SHORTCUT_PATH"
        const val EXTRA_SHORTCUT_IS_DIR = "com.finderx.app.EXTRA_SHORTCUT_IS_DIR"
    }
}
