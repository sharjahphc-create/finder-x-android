package com.finderx.app.data.local

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.finderx.app.BuildConfig
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.FileProperties
import com.finderx.app.data.model.TagColor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.util.Locale

data class ShizukuStatus(
    val isAppInstalled: Boolean = false,
    val isBinderAlive: Boolean = false,
    val hasPermission: Boolean = false,
    val isServiceConnected: Boolean = false,
    val privilegedUid: Int = -1
) {
    val isReady: Boolean get() = isBinderAlive && hasPermission
    val summaryLabel: String
        get() = when {
            !isAppInstalled && !isBinderAlive -> "Shizuku app not installed"
            !isBinderAlive -> "Shizuku service not running"
            !hasPermission -> "Permission not granted"
            isServiceConnected && privilegedUid == 0 -> "Connected • Root (UID 0)"
            isServiceConnected && privilegedUid == 2000 -> "Connected • ADB Shell (UID 2000)"
            isServiceConnected -> "Connected • UID $privilegedUid"
            else -> "Authorized • Ready for /Android/data"
        }
}

class ShizukuFileHelper(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var service: IShizukuFileService? = null
    private val bindMutex = Mutex()
    private var pendingBind: CompletableDeferred<IShizukuFileService?>? = null
    private var onPermissionCallback: ((Boolean) -> Unit)? = null

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuFileUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_fs")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = if (binder != null && binder.pingBinder()) {
                IShizukuFileService.Stub.asInterface(binder)
            } else null
            service = svc
            val uid = runCatching { svc?.getUid() ?: -1 }.getOrDefault(-1)
            refreshStatus(connected = svc != null, uid = uid)
            pendingBind?.complete(svc)
            pendingBind = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            refreshStatus(connected = false, uid = -1)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        pendingBind?.complete(null)
        pendingBind = null
        refreshStatus(connected = false, uid = -1)
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            refreshStatus()
            onPermissionCallback?.invoke(granted)
            onPermissionCallback = null
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshStatus()
    }

    fun refreshStatus(
        connected: Boolean = service?.asBinder()?.pingBinder() == true,
        uid: Int = if (connected) _status.value.privilegedUid else -1
    ): ShizukuStatus {
        val installed = isShizukuPackageInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = binderAlive && runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val resolvedUid = if (connected && uid < 0) runCatching { service?.getUid() ?: -1 }.getOrDefault(-1) else uid
        val next = ShizukuStatus(
            isAppInstalled = installed,
            isBinderAlive = binderAlive,
            hasPermission = granted,
            isServiceConnected = connected && binderAlive && granted,
            privilegedUid = if (connected) resolvedUid else -1
        )
        _status.value = next
        return next
    }

    fun requestPermission(onResult: ((Boolean) -> Unit)? = null): Boolean {
        val cur = refreshStatus()
        if (!cur.isBinderAlive) return false
        if (cur.hasPermission) {
            onResult?.invoke(true)
            return true
        }
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(true)) return false
        onPermissionCallback = onResult
        return runCatching {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            true
        }.getOrDefault(false)
    }

    suspend fun ensureBound(): IShizukuFileService? = withContext(Dispatchers.IO) {
        val current = service
        if (current != null && runCatching { current.asBinder().pingBinder() }.getOrDefault(false)) {
            return@withContext current
        }
        val st = refreshStatus()
        if (!st.isReady) return@withContext null

        bindMutex.withLock {
            val again = service
            if (again != null && runCatching { again.asBinder().pingBinder() }.getOrDefault(false)) {
                return@withLock again
            }
            val deferred = CompletableDeferred<IShizukuFileService?>()
            pendingBind = deferred
            val bindStarted = runCatching {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
                true
            }.getOrDefault(false)
            if (!bindStarted) {
                pendingBind = null
                return@withLock null
            }
            withTimeoutOrNull(6_000L) { deferred.await() }
        }
    }

    fun unbind() {
        runCatching {
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
        }
        service = null
        refreshStatus(connected = false, uid = -1)
    }

    fun isRestrictedAndroidPath(path: String): Boolean {
        val normalized = path.replace('\\', '/').trimEnd('/')
        val primary = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        val targets = listOf(
            "$primary/Android/data",
            "$primary/Android/obb",
            "/sdcard/Android/data",
            "/sdcard/Android/obb",
            "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/obb"
        )
        return targets.any { t ->
            normalized.equals(t, ignoreCase = true) ||
                normalized.startsWith("$t/", ignoreCase = true)
        }
    }

    fun getAndroidDataPath(): String = "${Environment.getExternalStorageDirectory().absolutePath}/Android/data"
    fun getAndroidObbPath(): String = "${Environment.getExternalStorageDirectory().absolutePath}/Android/obb"

    suspend fun listDirectory(
        path: String,
        showHidden: Boolean,
        tags: Map<String, TagColor>,
        guessMime: (String) -> String
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val svc = ensureBound() ?: error("Shizuku service is not connected. Start Shizuku and authorize FinderX in Settings.")
            val raw = svc.listDirectoryJson(path, showHidden)
            if (raw.startsWith("ERROR:")) error(raw.removePrefix("ERROR:"))
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val itemPath = obj.getString("path")
                val name = obj.getString("name")
                val isDir = obj.getBoolean("isDirectory")
                val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                FileItem(
                    path = itemPath,
                    name = name,
                    isDirectory = isDir,
                    size = obj.optLong("size", 0L),
                    lastModified = obj.optLong("lastModified", 0L),
                    isHidden = name.startsWith("."),
                    extension = ext,
                    mimeType = if (isDir) "inode/directory" else guessMime(name),
                    childCount = obj.optInt("childCount", 0),
                    isReadable = obj.optBoolean("isReadable", true),
                    isWritable = obj.optBoolean("isWritable", true),
                    tagColor = tags[itemPath]
                )
            }
        }
    }

    suspend fun mkdirs(path: String): Boolean = withContext(Dispatchers.IO) {
        ensureBound()?.let { runCatching { it.mkdirs(path) }.getOrDefault(false) } ?: false
    }

    suspend fun createEmptyFile(path: String): Boolean = withContext(Dispatchers.IO) {
        ensureBound()?.let { runCatching { it.createEmptyFile(path) }.getOrDefault(false) } ?: false
    }

    suspend fun rename(srcPath: String, destPath: String): Boolean = withContext(Dispatchers.IO) {
        ensureBound()?.let { runCatching { it.rename(srcPath, destPath) }.getOrDefault(false) } ?: false
    }

    suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        ensureBound()?.let { runCatching { it.deletePath(path) }.getOrDefault(false) } ?: false
    }

    suspend fun copyInternal(srcPath: String, destPath: String, isMove: Boolean): Boolean = withContext(Dispatchers.IO) {
        ensureBound()?.let { runCatching { it.copyInternal(srcPath, destPath, isMove) }.getOrDefault(false) } ?: false
    }

    suspend fun copyToLocalCache(shizukuPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val svc = ensureBound() ?: error("Shizuku service not connected")
            val name = shizukuPath.substringAfterLast('/').ifBlank { "shizuku_file" }
            val cacheDir = File(context.cacheDir, "shizuku_preview/${shizukuPath.hashCode().toUInt()}").apply { mkdirs() }
            val outFile = File(cacheDir, name)
            val pfd = ParcelFileDescriptor.open(
                outFile,
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY
            )
            val ok = try {
                svc.readFileToFd(shizukuPath, pfd)
            } finally {
                runCatching { pfd.close() }
            }
            if (!ok || !outFile.exists()) error("Unable to read file via Shizuku: $name")
            outFile
        }
    }

    suspend fun writeLocalFileToShizuku(localFile: File, destPath: String): Boolean = withContext(Dispatchers.IO) {
        val svc = ensureBound() ?: return@withContext false
        runCatching {
            val pfd = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                svc.writeFdToFile(pfd, destPath)
            } finally {
                runCatching { pfd.close() }
            }
        }.getOrDefault(false)
    }

    suspend fun getFileProperties(item: FileItem): FileProperties? = withContext(Dispatchers.IO) {
        val svc = ensureBound() ?: return@withContext null
        runCatching {
            val raw = svc.getFileInfoJson(item.path)
            val obj = JSONObject(raw)
            if (obj.length() == 0) return@runCatching null
            FileProperties(
                file = item,
                absolutePath = item.path,
                sizeBytes = obj.optLong("sizeBytes", item.size),
                itemCount = obj.optInt("itemCount", 1),
                lastModified = obj.optLong("lastModified", item.lastModified),
                createdTime = obj.optLong("createdTime", item.lastModified),
                permissionsPosix = obj.optString("permissionsPosix", "----------"),
                md5 = null,
                sha256 = null,
                mimeType = item.mimeType
            )
        }.getOrNull()
    }

    private fun isShizukuPackageInstalled(): Boolean = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    }.getOrDefault(false)

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 8421
    }
}
