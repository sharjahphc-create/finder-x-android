package com.finderx.app.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.finderx.app.FinderXApp
import com.finderx.app.MainActivity
import com.finderx.app.R
import com.finderx.app.data.cloud.CloudOAuthHelper
import com.finderx.app.data.local.TransferOutcome
import com.finderx.app.data.model.ConflictRequest
import com.finderx.app.data.model.ConflictResolution
import com.finderx.app.data.model.FileItem
import com.finderx.app.data.model.FileOperationProgress
import com.finderx.app.data.model.FileOperationType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class FileOperationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onBind(intent: Intent?): IBinder? = null

    private data class TransferSourceDescriptor(
        val path: String,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_TOGGLE -> {
                val next = !isPaused.get(); isPaused.set(next)
                _progress.update { it?.copy(isPaused = next) }
            }
            ACTION_CANCEL -> {
                isCancelled.set(true); isPaused.set(false); _conflictRequest.value = null
                _progress.update { it?.copy(isCancelled = true) }; stopSelf()
            }
            ACTION_EXECUTE_TRANSFER -> {
                val sourcePaths = intent.getStringArrayListExtra(EXTRA_SOURCES).orEmpty()
                val sourceNames = intent.getStringArrayListExtra(EXTRA_SOURCE_NAMES)
                val sourceIsDirs = intent.getBooleanArrayExtra(EXTRA_SOURCE_IS_DIRS)
                val sourceSizes = intent.getLongArrayExtra(EXTRA_SOURCE_SIZES)
                val destDir = intent.getStringExtra(EXTRA_DEST_DIR)
                val isMove = intent.getBooleanExtra(EXTRA_IS_MOVE, false)

                if (sourcePaths.isEmpty() || destDir.isNullOrBlank()) {
                    stopSelf()
                } else {
                    val descriptors = sourcePaths.mapIndexed { idx, rawPath ->
                        val isCloud = CloudOAuthHelper.isCloudUri(rawPath)
                        val fallbackName = if (isCloud) {
                            CloudOAuthHelper.parseCloudUri(rawPath)?.displayPath?.substringAfterLast('/')
                                ?.ifBlank { "cloud_item" } ?: "cloud_item"
                        } else {
                            File(rawPath).name
                        }
                        val localFile = if (isCloud) null else File(rawPath)
                        TransferSourceDescriptor(
                            path = rawPath,
                            name = sourceNames?.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: fallbackName,
                            isDirectory = sourceIsDirs?.getOrNull(idx) ?: (localFile?.isDirectory == true),
                            sizeBytes = sourceSizes?.getOrNull(idx) ?: (localFile?.takeIf { it.isFile }?.length() ?: 0L)
                        )
                    }
                    val involvesCloud = CloudOAuthHelper.isCloudUri(destDir) || descriptors.any { CloudOAuthHelper.isCloudUri(it.path) }
                    if (involvesCloud) {
                        runCloudTransferJob(descriptors, destDir, isMove)
                    } else {
                        runTransferJob(sourcePaths.map { File(it) }, File(destDir), isMove)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun runTransferJob(sources: List<File>, destDir: File, isMove: Boolean) {
        val opId = UUID.randomUUID().toString()
        val opType = if (isMove) FileOperationType.MOVE else FileOperationType.COPY
        isPaused.set(false); isCancelled.set(false)
        val totalBytes = sources.sumOf { if (it.isFile) it.length() else it.walkTopDown().filter(File::isFile).sumOf(File::length) }
        var processedBytes = 0L; var applyAll: ConflictResolution? = null
        val initial = FileOperationProgress(opId, opType, sources.first().name, 0, sources.size, 0L, totalBytes)
        _progress.value = initial
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(initial), fgType)

        val container = (application as FinderXApp).container
        val repo = container.fileSystemRepository
        serviceScope.launch {
            try {
                val shizukuEnabled = container.settingsRepository.settingsFlow.first().shizukuEnabled
                val outcomes = mutableListOf<TransferOutcome>()
                sources.forEachIndexed { idx, src ->
                    if (isCancelled.get()) return@forEachIndexed
                    updateProgress((_progress.value ?: initial).copy(currentFileName = src.name, processedItems = idx))
                    val outcome = repo.copyOrMoveSingle(
                        source = src, destDir = destDir, isMove = isMove,
                        conflictResolver = { name, dstPath ->
                            applyAll ?: awaitConflict(name, dstPath).also { (dec, all) -> if (all) applyAll = dec }.first
                        },
                        onBytesCopied = { delta ->
                            processedBytes += delta
                            _progress.value?.let { updateProgress(it.copy(processedBytes = processedBytes)) }
                        },
                        isCancelled = { isCancelled.get() },
                        waitWhilePaused = { while (isPaused.get() && !isCancelled.get()) delay(150) },
                        shizukuEnabled = shizukuEnabled
                    )
                    updateProgress((_progress.value ?: initial).copy(currentFileName = src.name, processedItems = idx + 1, processedBytes = processedBytes))
                    if (!outcome.skipped) outcomes += outcome
                }
                _progress.update { it?.copy(processedItems = sources.size, processedBytes = totalBytes, isCompleted = !isCancelled.get(), isCancelled = isCancelled.get()) }
                if (!isCancelled.get() && outcomes.isNotEmpty()) {
                    onTransferCompletedCallback?.invoke(isMove, outcomes)
                }
                onOperationFinishedCallback?.invoke()
            } catch (e: Exception) {
                _progress.update { it?.copy(errorMessage = e.message ?: "Operation failed") }
            } finally {
                delay(1200); if (_progress.value?.id == opId) _progress.value = null
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            }
        }
    }

    private fun runCloudTransferJob(
        sources: List<TransferSourceDescriptor>,
        destDirRaw: String,
        isMove: Boolean
    ) {
        val opId = UUID.randomUUID().toString()
        val opType = if (isMove) FileOperationType.MOVE else FileOperationType.COPY
        isPaused.set(false); isCancelled.set(false)

        val totalBytes = sources.sumOf { src ->
            if (CloudOAuthHelper.isCloudUri(src.path)) {
                src.sizeBytes.coerceAtLeast(0L)
            } else {
                val f = File(src.path)
                if (f.isFile) f.length() else f.walkTopDown().filter(File::isFile).sumOf(File::length)
            }
        }
        var processedBytes = 0L
        var applyAll: ConflictResolution? = null
        val initial = FileOperationProgress(opId, opType, sources.first().name, 0, sources.size, 0L, totalBytes)
        _progress.value = initial
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(initial), fgType)

        val container = (application as FinderXApp).container
        val cloudManager = container.cloudManager
        val repo = container.fileSystemRepository
        val destCloudRef = CloudOAuthHelper.parseCloudUri(destDirRaw)

        serviceScope.launch {
            var completedCount = 0
            var failureMessage: String? = null
            val bridgeRoot = File(cacheDir, "cloud_bridge/$opId")
            try {
                val waitWhilePaused: suspend () -> Unit = {
                    while (isPaused.get() && !isCancelled.get()) delay(150)
                }
                val reportBytes: (Long) -> Unit = { delta ->
                    processedBytes += delta
                    _progress.value?.let { updateProgress(it.copy(processedBytes = processedBytes)) }
                }

                sources.forEachIndexed { idx, src ->
                    if (isCancelled.get()) return@forEachIndexed
                    waitWhilePaused()
                    updateProgress((_progress.value ?: initial).copy(currentFileName = src.name, processedItems = idx))
                    val srcCloudRef = CloudOAuthHelper.parseCloudUri(src.path)

                    when {
                        // Local -> Cloud upload
                        srcCloudRef == null && destCloudRef != null -> {
                            val localSrc = File(src.path)
                            require(localSrc.exists()) { "Source not found: ${localSrc.name}" }
                            if (localSrc.isDirectory) {
                                cloudManager.uploadFolderRecursively(
                                    accountId = destCloudRef.accountId,
                                    parentFolderId = destCloudRef.nodeId,
                                    localDir = localSrc,
                                    onFileStarted = { childName ->
                                        _progress.value?.let { updateProgress(it.copy(currentFileName = childName)) }
                                    },
                                    onBytesProgress = reportBytes,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                            } else {
                                cloudManager.uploadFile(
                                    accountId = destCloudRef.accountId,
                                    parentFolderId = destCloudRef.nodeId,
                                    localFile = localSrc,
                                    remoteName = localSrc.name,
                                    onBytesProgress = reportBytes,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                            }
                            if (isMove && !isCancelled.get()) {
                                localSrc.deleteRecursively()
                            }
                            completedCount++
                        }

                        // Cloud -> Local download
                        srcCloudRef != null && destCloudRef == null -> {
                            val destDir = File(destDirRaw)
                            if (!destDir.exists() && !destDir.mkdirs()) {
                                error("Cannot create destination folder: ${destDir.name}")
                            }
                            val destCanonical = destDir.canonicalFile
                            val destPrefix = if (destCanonical.canonicalPath.endsWith(File.separator)) {
                                destCanonical.canonicalPath
                            } else {
                                destCanonical.canonicalPath + File.separator
                            }
                            val safeName = CloudOAuthHelper.sanitizeLocalFileName(src.name)
                            var target = File(destCanonical, safeName)
                            if (!target.canonicalPath.startsWith(destPrefix)) {
                                throw SecurityException("Unsafe cloud filename blocked: ${src.name}")
                            }
                            if (target.exists()) {
                                val decision = applyAll ?: awaitConflict(safeName, target.absolutePath)
                                    .also { (dec, all) -> if (all) applyAll = dec }.first
                                when (decision) {
                                    ConflictResolution.SKIP -> return@forEachIndexed
                                    ConflictResolution.KEEP_BOTH -> target = repo.resolveUniqueFile(destCanonical, safeName)
                                    ConflictResolution.REPLACE -> target.deleteRecursively()
                                }
                            }
                            if (src.isDirectory) {
                                cloudManager.downloadFolderRecursively(
                                    accountId = srcCloudRef.accountId,
                                    folderId = srcCloudRef.nodeId,
                                    targetDir = target,
                                    onFileStarted = { childName ->
                                        _progress.value?.let { updateProgress(it.copy(currentFileName = childName)) }
                                    },
                                    onBytesProgress = reportBytes,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                            } else {
                                cloudManager.downloadFile(
                                    accountId = srcCloudRef.accountId,
                                    itemId = srcCloudRef.nodeId,
                                    targetFile = target,
                                    onBytesProgress = reportBytes,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                            }
                            if (isMove && !isCancelled.get()) {
                                cloudManager.deleteItem(srcCloudRef.accountId, srcCloudRef.nodeId).getOrThrow()
                            }
                            completedCount++
                        }

                        // Cloud -> Cloud transfer via encrypted-storage cache staging
                        srcCloudRef != null && destCloudRef != null -> {
                            bridgeRoot.mkdirs()
                            val safeName = CloudOAuthHelper.sanitizeLocalFileName(src.name)
                            val staged = File(bridgeRoot, safeName)
                            if (src.isDirectory) {
                                cloudManager.downloadFolderRecursively(
                                    accountId = srcCloudRef.accountId,
                                    folderId = srcCloudRef.nodeId,
                                    targetDir = staged,
                                    onFileStarted = { childName ->
                                        _progress.value?.let { updateProgress(it.copy(currentFileName = "Downloading $childName")) }
                                    },
                                    onBytesProgress = reportBytes,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                                cloudManager.uploadFolderRecursively(
                                    accountId = destCloudRef.accountId,
                                    parentFolderId = destCloudRef.nodeId,
                                    localDir = staged,
                                    onFileStarted = { childName ->
                                        _progress.value?.let { updateProgress(it.copy(currentFileName = "Uploading $childName")) }
                                    },
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                            } else {
                                cloudManager.downloadFile(
                                    accountId = srcCloudRef.accountId,
                                    itemId = srcCloudRef.nodeId,
                                    targetFile = staged,
                                    onBytesProgress = reportBytes,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                                cloudManager.uploadFile(
                                    accountId = destCloudRef.accountId,
                                    parentFolderId = destCloudRef.nodeId,
                                    localFile = staged,
                                    remoteName = src.name,
                                    isCancelled = { isCancelled.get() },
                                    waitWhilePaused = waitWhilePaused
                                ).getOrThrow()
                            }
                            staged.deleteRecursively()
                            if (isMove && !isCancelled.get()) {
                                cloudManager.deleteItem(srcCloudRef.accountId, srcCloudRef.nodeId).getOrThrow()
                            }
                            completedCount++
                        }
                    }
                }

                _progress.update {
                    it?.copy(
                        processedItems = sources.size,
                        processedBytes = maxOf(processedBytes, totalBytes),
                        isCompleted = !isCancelled.get(),
                        isCancelled = isCancelled.get()
                    )
                }
                if (!isCancelled.get() && completedCount > 0) {
                    val verb = when {
                        destCloudRef != null && sources.none { CloudOAuthHelper.isCloudUri(it.path) } ->
                            if (isMove) "Moved to cloud" else "Uploaded"
                        destCloudRef == null ->
                            if (isMove) "Moved from cloud" else "Downloaded"
                        else ->
                            if (isMove) "Moved in cloud" else "Copied in cloud"
                    }
                    onCloudTransferFinishedCallback?.invoke("$verb $completedCount item(s)")
                }
                onOperationFinishedCallback?.invoke()
            } catch (e: Exception) {
                failureMessage = e.message ?: "Cloud transfer failed"
                _progress.update { it?.copy(errorMessage = failureMessage) }
                onCloudTransferFinishedCallback?.invoke("Cloud transfer failed: $failureMessage")
            } finally {
                runCatching { bridgeRoot.deleteRecursively() }
                delay(1200)
                if (_progress.value?.id == opId) _progress.value = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun awaitConflict(name: String, dstPath: String): Pair<ConflictResolution, Boolean> {
        val d = CompletableDeferred<Pair<ConflictResolution, Boolean>>()
        _conflictRequest.value = ConflictRequest(name, dstPath) { res, all -> _conflictRequest.value = null; d.complete(res to all) }
        return d.await()
    }

    private fun updateProgress(progress: FileOperationProgress) {
        _progress.value = progress
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(progress))
    }

    private fun buildNotification(p: FileOperationProgress): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val pause = PendingIntent.getService(this, 1, Intent(this, FileOperationService::class.java).setAction(ACTION_PAUSE_TOGGLE), flags)
        val cancel = PendingIntent.getService(this, 2, Intent(this, FileOperationService::class.java).setAction(ACTION_CANCEL), flags)
        return NotificationCompat.Builder(this, FinderXApp.CHANNEL_FILE_OPS)
            .setSmallIcon(R.drawable.ic_qs_ftp)
            .setContentTitle("${p.type.label} (${p.processedItems}/${p.totalItems})")
            .setContentText(p.currentFileName)
            .setProgress(100, (p.fraction * 100).toInt(), p.totalBytes == 0L)
            .setOngoing(true).setContentIntent(open)
            .addAction(0, if (p.isPaused) "Resume" else "Pause", pause)
            .addAction(0, "Cancel", cancel).build()
    }

    override fun onDestroy() { super.onDestroy(); serviceScope.cancel() }

    companion object {
        private const val NOTIFICATION_ID = 4101
        const val ACTION_EXECUTE_TRANSFER = "com.finderx.app.ACTION_EXECUTE_TRANSFER"
        const val ACTION_PAUSE_TOGGLE = "com.finderx.app.ACTION_PAUSE_TOGGLE"
        const val ACTION_CANCEL = "com.finderx.app.ACTION_CANCEL"
        const val EXTRA_SOURCES = "extra_sources"
        const val EXTRA_SOURCE_NAMES = "extra_source_names"
        const val EXTRA_SOURCE_IS_DIRS = "extra_source_is_dirs"
        const val EXTRA_SOURCE_SIZES = "extra_source_sizes"
        const val EXTRA_DEST_DIR = "extra_dest_dir"
        const val EXTRA_IS_MOVE = "extra_is_move"

        private val isPaused = AtomicBoolean(false)
        private val isCancelled = AtomicBoolean(false)
        private val _progress = MutableStateFlow<FileOperationProgress?>(null)
        val progress: StateFlow<FileOperationProgress?> = _progress.asStateFlow()
        private val _conflictRequest = MutableStateFlow<ConflictRequest?>(null)
        val conflictRequest: StateFlow<ConflictRequest?> = _conflictRequest.asStateFlow()
        var onOperationFinishedCallback: (() -> Unit)? = null
        var onTransferCompletedCallback: ((isMove: Boolean, outcomes: List<TransferOutcome>) -> Unit)? = null
        var onCloudTransferFinishedCallback: ((message: String) -> Unit)? = null

        fun startTransfer(context: Context, sources: List<String>, destDir: String, isMove: Boolean) {
            context.startForegroundService(Intent(context, FileOperationService::class.java).apply {
                action = ACTION_EXECUTE_TRANSFER
                putStringArrayListExtra(EXTRA_SOURCES, ArrayList(sources))
                putExtra(EXTRA_DEST_DIR, destDir)
                putExtra(EXTRA_IS_MOVE, isMove)
            })
        }

        fun startItemTransfer(context: Context, items: List<FileItem>, destDir: String, isMove: Boolean) {
            context.startForegroundService(Intent(context, FileOperationService::class.java).apply {
                action = ACTION_EXECUTE_TRANSFER
                putStringArrayListExtra(EXTRA_SOURCES, ArrayList(items.map(FileItem::path)))
                putStringArrayListExtra(EXTRA_SOURCE_NAMES, ArrayList(items.map(FileItem::name)))
                putExtra(EXTRA_SOURCE_IS_DIRS, items.map(FileItem::isDirectory).toBooleanArray())
                putExtra(EXTRA_SOURCE_SIZES, items.map(FileItem::size).toLongArray())
                putExtra(EXTRA_DEST_DIR, destDir)
                putExtra(EXTRA_IS_MOVE, isMove)
            })
        }

        fun togglePause(context: Context) { context.startService(Intent(context, FileOperationService::class.java).setAction(ACTION_PAUSE_TOGGLE)) }
        fun cancel(context: Context) { context.startService(Intent(context, FileOperationService::class.java).setAction(ACTION_CANCEL)) }
    }
}
