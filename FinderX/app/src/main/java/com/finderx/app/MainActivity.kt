package com.finderx.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Parcelable
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.KeyEvent
import android.webkit.MimeTypeMap
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.finderx.app.data.cloud.CloudOAuthHelper
import com.finderx.app.data.model.ApkInstallStatus
import com.finderx.app.data.model.CloudProviderType
import com.finderx.app.data.model.FileItem
import com.finderx.app.ui.components.PermissionOnboardingScreen
import com.finderx.app.ui.screens.MainFinderScreen
import com.finderx.app.ui.state.IncomingExternalFile
import com.finderx.app.ui.state.IncomingFileRequest
import com.finderx.app.ui.state.MainViewModel
import com.finderx.app.ui.state.PendingApkInstallRequest
import com.finderx.app.ui.theme.FinderXTheme
import com.finderx.app.ui.tv.DeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private var pendingInstallApk: PendingApkInstallRequest? = null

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
        } else if (!allowed && pending != null && !pending.transferId.isNullOrBlank()) {
            appContainer.wifiShareEngine.reportApkInstallStatus(
                pending.transferId,
                ApkInstallStatus.FAILED,
                "Install unknown apps permission denied on TV"
            )
            viewModel.onReceivedApkInstallLaunchFailed(pending.transferId)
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
            val isTv = remember { DeviceProfile.isTv(this) }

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
                accentColorHex = settings.accentColorHex,
                isTv = isTv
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
                        onInstallApk = { req -> installApkItem(req) },
                        onRequestInstallAppsPermission = { requestInstallAppsPermission() },
                        onConnectCloudProvider = { provider -> launchCloudOAuth(provider) }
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
        viewModel.onHostActivityResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val canHandleGlobalShortcut = (hasStorageAccess || onboardingBypassed) &&
            event.action == KeyEvent.ACTION_DOWN &&
            viewModel.viewerRequest.value == null &&
            viewModel.incomingFileRequest.value == null

        if (canHandleGlobalShortcut) {
            val isCtrlNoAlt = event.isCtrlPressed && !event.isAltPressed
            val isPaletteShortcut = (isCtrlNoAlt && (event.keyCode == KeyEvent.KEYCODE_K || event.keyCode == KeyEvent.KEYCODE_SPACE)) ||
                event.keyCode == KeyEvent.KEYCODE_SEARCH
            if (isPaletteShortcut) {
                viewModel.toggleCommandPalette()
                return true
            }
            if (isCtrlNoAlt &&
                event.keyCode == KeyEvent.KEYCODE_Z &&
                !viewModel.commandPaletteOpen.value
            ) {
                if (event.isShiftPressed) {
                    viewModel.redoLastOperation()
                } else {
                    viewModel.undoLastOperation()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun extractIncomingUris(intent: Intent): List<Uri> {
        val uris = LinkedHashSet<Uri>()

        // 1. ClipData items (standard, carries read permission flags in modern Android)
        runCatching {
            intent.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let { uris.add(it) }
                }
            }
        }

        // 2. EXTRA_STREAM as single Parcelable or Uri (with fallback across API versions)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
        }.getOrNull()?.let { uris.add(it) }

        // 3. EXTRA_STREAM as ParcelableArrayList (Tiramisu typed)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            }
        }.getOrNull()?.forEach { it?.let { uris.add(it) } }

        // 4. EXTRA_STREAM as untyped ArrayList or Parcelable array (handles edge-case share implementations)
        runCatching {
            val raw = intent.extras?.get(Intent.EXTRA_STREAM)
            when (raw) {
                is Uri -> uris.add(raw)
                is Iterable<*> -> {
                    raw.forEach { item ->
                        (item as? Uri)?.let { uris.add(it) }
                            ?: (item as? String)?.let { s -> runCatching { Uri.parse(s) }.getOrNull()?.let { uris.add(it) } }
                    }
                }
                is Array<*> -> {
                    raw.forEach { item ->
                        (item as? Uri)?.let { uris.add(it) }
                    }
                }
                is String -> {
                    runCatching { Uri.parse(raw) }.getOrNull()?.let { uris.add(it) }
                }
            }
        }

        // 5. Intent data fallback
        runCatching {
            intent.data?.let { uris.add(it) }
        }

        return uris.toList()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        runCatching {
            val shortcutPath = runCatching { intent.getStringExtra(EXTRA_SHORTCUT_PATH) }.getOrNull()
            if (!shortcutPath.isNullOrBlank()) {
                onboardingBypassed = true
                val isDir = runCatching { intent.getBooleanExtra(EXTRA_SHORTCUT_IS_DIR, true) }.getOrDefault(true)
                if (isDir) viewModel.navigateActivePane(shortcutPath) else viewModel.openFileFromPath(shortcutPath)
                return
            }

            when (intent.action) {
                Intent.ACTION_VIEW, Intent.ACTION_EDIT -> {
                    val dataUri = intent.data
                    if (dataUri != null && dataUri.scheme.equals(CloudOAuthHelper.OAUTH_CALLBACK_SCHEME, ignoreCase = true)) {
                        onboardingBypassed = true
                        viewModel.handleCloudOAuthRedirect(dataUri.toString())
                        return
                    }
                    val mime = intent.type.orEmpty()
                    if (mime == "resource/folder" || mime == "vnd.android.document/directory") {
                        val dirPath = dataUri?.takeIf { it.scheme == "file" }?.path
                            ?: runCatching { intent.getStringExtra("org.openintents.extra.ABSOLUTE_PATH") }.getOrNull()
                        if (!dirPath.isNullOrBlank() && File(dirPath).isDirectory) {
                            onboardingBypassed = true
                            viewModel.navigateActivePane(dirPath)
                            return
                        }
                    }
                    if (dataUri != null && dataUri.scheme == "file") {
                        val file = dataUri.path?.let { File(it) }
                        if (file != null && file.isDirectory) {
                            onboardingBypassed = true
                            viewModel.navigateActivePane(file.absolutePath)
                            return
                        }
                    }
                    val uris = extractIncomingUris(intent)
                    if (uris.isNotEmpty()) {
                        onboardingBypassed = true
                        stageAndPresentIncomingUris(uris, intent.type, preferSaveAs = false)
                    }
                }

                Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                    val uris = extractIncomingUris(intent)
                    if (uris.isNotEmpty()) {
                        onboardingBypassed = true
                        stageAndPresentIncomingUris(uris, intent.type, preferSaveAs = true)
                    } else if (intent.action == Intent.ACTION_SEND) {
                        val sharedText = runCatching { intent.getStringExtra(Intent.EXTRA_TEXT) }.getOrNull()
                        if (!sharedText.isNullOrBlank()) {
                            onboardingBypassed = true
                            val subject = runCatching { intent.getStringExtra(Intent.EXTRA_SUBJECT) }.getOrNull()
                            stageAndPresentSharedText(sharedText, subject)
                        }
                    }
                }
            }
        }.onFailure { err ->
            android.util.Log.e("MainActivity", "Failed to handle incoming intent", err)
            viewModel.showMessage("Unable to process shared content: ${err.message ?: "Unknown error"}")
        }
    }

    private fun stageAndPresentIncomingUris(
        uris: List<Uri>,
        fallbackMime: String?,
        preferSaveAs: Boolean
    ) {
        lifecycleScope.launch {
            val stagedFiles = withContext(Dispatchers.IO) {
                val batchDir = prepareIncomingStagingDir()
                uris.mapNotNull { uri ->
                    runCatching { stageIncomingUri(uri, batchDir, fallbackMime) }.getOrNull()
                }
            }
            if (stagedFiles.isEmpty()) {
                viewModel.showMessage("Unable to read incoming file(s)")
            } else {
                viewModel.presentIncomingFiles(IncomingFileRequest(stagedFiles, preferSaveAs))
            }
        }
    }

    private fun stageAndPresentSharedText(text: String, subject: String?) {
        lifecycleScope.launch {
            val staged = withContext(Dispatchers.IO) {
                runCatching {
                    val batchDir = prepareIncomingStagingDir()
                    val baseName = sanitizeExternalFileName(subject?.takeIf { it.isNotBlank() } ?: "shared_note")
                    val finalName = if (baseName.endsWith(".txt", ignoreCase = true)) baseName else "$baseName.txt"
                    val outFile = File(batchDir, finalName)
                    outFile.writeText(text)
                    IncomingExternalFile(
                        stagedPath = outFile.absolutePath,
                        displayName = outFile.name,
                        mimeType = "text/plain",
                        sizeBytes = outFile.length()
                    )
                }.getOrNull()
            }
            if (staged == null) {
                viewModel.showMessage("Unable to prepare shared text")
            } else {
                viewModel.presentIncomingFiles(IncomingFileRequest(listOf(staged), preferSaveAs = true))
            }
        }
    }

    private fun prepareIncomingStagingDir(): File {
        val root = File(cacheDir, "incoming_external")
        runCatching {
            if (root.exists()) {
                val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                root.listFiles()?.forEach { child ->
                    if (child.lastModified() < cutoff) child.deleteRecursively()
                }
            }
        }
        val target = File(root, System.currentTimeMillis().toString())
        runCatching { target.mkdirs() }
        return target
    }

    private fun stageIncomingUri(uri: Uri, batchDir: File, fallbackMime: String?): IncomingExternalFile? {
        var displayName: String? = null
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) displayName = cursor.getString(idx)
                    }
                }
            }
        }
        val rawName = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "downloaded_file"

        val resolvedMime = runCatching { contentResolver.getType(uri) }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: fallbackMime?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: appContainer.fileSystemRepository.guessMimeType(rawName)

        var safeName = sanitizeExternalFileName(rawName)
        if (!safeName.contains('.')) {
            val inferredExt = when (resolvedMime.lowercase(Locale.ROOT)) {
                "application/vnd.android.package-archive" -> "apk"
                "application/zip" -> "zip"
                "application/pdf" -> "pdf"
                else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)
            }
            if (!inferredExt.isNullOrBlank()) {
                safeName = "$safeName.$inferredExt"
            }
        }

        var target = File(batchDir, safeName)
        if (target.exists()) {
            target = appContainer.fileSystemRepository.resolveUniqueFile(batchDir, safeName)
        }

        val copied = runCatching {
            if (uri.scheme == "file") {
                val src = uri.path?.let { File(it) }
                if (src != null && src.exists() && src.isFile) {
                    src.inputStream().use { inp -> target.outputStream().use { out -> inp.copyTo(out, 64 * 1024) } }
                    true
                } else false
            } else {
                contentResolver.openInputStream(uri)?.use { inp ->
                    target.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                    true
                } ?: false
            }
        }.getOrDefault(false)

        if (!copied) {
            runCatching { target.delete() }
            return null
        }

        return IncomingExternalFile(
            stagedPath = target.absolutePath,
            displayName = target.name,
            mimeType = resolvedMime,
            sizeBytes = target.length()
        )
    }

    private fun sanitizeExternalFileName(raw: String): String {
        val cleaned = raw
            .replace('/', '_')
            .replace('\\', '_')
            .replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "downloaded_file" else cleaned.take(200)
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
        val intent = appContainer.fileSystemRepository.buildOpenWithIntent(file)
        if (intent == null) {
            viewModel.showMessage("Can't open ${file.name}: the file isn't readable")
            return
        }
        runCatching {
            startActivity(Intent.createChooser(intent, "Open ${file.name} with"))
        }.onFailure {
            viewModel.showMessage("No app found to open ${file.name}. Long-press it and use Edit as Text / Code or Inspect in Hex Viewer.")
        }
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

    private fun launchCloudOAuth(provider: CloudProviderType) {
        viewModel.beginCloudSignIn(provider).fold(
            onSuccess = { authUrl ->
                val uri = Uri.parse(authUrl)
                val launchedCustomTab = runCatching {
                    CustomTabsIntent.Builder()
                        .setShowTitle(true)
                        .build()
                        .launchUrl(this, uri)
                }.isSuccess
                if (!launchedCustomTab) {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }.onFailure {
                        viewModel.showMessage("No browser found to complete ${provider.displayName} sign-in")
                    }
                }
            },
            onFailure = { err ->
                viewModel.showMessage(err.message ?: "Unable to start ${provider.displayName} sign-in")
            }
        )
    }

    private fun installApkItem(request: PendingApkInstallRequest) {
        val item = request.item
        val transferId = request.transferId
        val appName = request.appName
        val file = File(item.path)
        if (!file.exists()) {
            if (!transferId.isNullOrBlank()) {
                appContainer.wifiShareEngine.reportApkInstallStatus(transferId, ApkInstallStatus.FAILED, "APK file not found")
                viewModel.onReceivedApkInstallLaunchFailed(transferId)
            }
            viewModel.showMessage("APK file not found: ${item.name}")
            return
        }
        val allowed = appContainer.apkManagerEngine.canRequestPackageInstalls()
        canInstallApps = allowed
        if (!allowed) {
            pendingInstallApk = request
            viewModel.showMessage("Allow 'Install unknown apps' for FinderX to install ${item.name}")
            requestInstallAppsPermission()
            return
        }
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in setOf("apks", "xapk", "apkm")) {
            lifecycleScope.launch {
                viewModel.showMessage("Preparing ${file.name}...")
                appContainer.apkManagerEngine.installSplitBundle(file, transferId, appName).fold(
                    onSuccess = { msg -> viewModel.showMessage(msg) },
                    onFailure = { err ->
                        if (!transferId.isNullOrBlank()) {
                            appContainer.wifiShareEngine.reportApkInstallStatus(transferId, ApkInstallStatus.FAILED, err.message ?: "Split install failed")
                            viewModel.onReceivedApkInstallLaunchFailed(transferId)
                        }
                        viewModel.showMessage("Split install failed: ${err.message}")
                    }
                )
            }
        } else if (!transferId.isNullOrBlank()) {
            // Use PackageInstaller session for transferred APKs so real install outcome flows back to sender
            lifecycleScope.launch {
                appContainer.apkManagerEngine.installApkViaSession(file, transferId, appName).fold(
                    onSuccess = { msg -> viewModel.showMessage(msg) },
                    onFailure = { err ->
                        appContainer.wifiShareEngine.reportApkInstallStatus(transferId, ApkInstallStatus.FAILED, err.message ?: "Install failed")
                        viewModel.onReceivedApkInstallLaunchFailed(transferId)
                        viewModel.showMessage("Unable to install APK: ${err.message}")
                    }
                )
            }
        } else {
            runCatching {
                startActivity(appContainer.apkManagerEngine.buildInstallApkIntent(file))
            }.onFailure {
                lifecycleScope.launch {
                    appContainer.apkManagerEngine.installApkViaSession(file, null, appName).fold(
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
