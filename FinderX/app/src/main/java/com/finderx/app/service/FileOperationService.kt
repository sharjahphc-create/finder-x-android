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
import com.finderx.app.data.local.TransferOutcome
import com.finderx.app.data.model.ConflictRequest
import com.finderx.app.data.model.ConflictResolution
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
                val sources = intent.getStringArrayListExtra(EXTRA_SOURCES)?.map { File(it) } ?: emptyList()
                val destDir = intent.getStringExtra(EXTRA_DEST_DIR)?.let { File(it) }
                if (sources.isNotEmpty() && destDir != null) runTransferJob(sources, destDir, intent.getBooleanExtra(EXTRA_IS_MOVE, false))
                else stopSelf()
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

        fun startTransfer(context: Context, sources: List<String>, destDir: String, isMove: Boolean) {
            context.startForegroundService(Intent(context, FileOperationService::class.java).apply {
                action = ACTION_EXECUTE_TRANSFER
                putStringArrayListExtra(EXTRA_SOURCES, ArrayList(sources))
                putExtra(EXTRA_DEST_DIR, destDir)
                putExtra(EXTRA_IS_MOVE, isMove)
            })
        }
        fun togglePause(context: Context) { context.startService(Intent(context, FileOperationService::class.java).setAction(ACTION_PAUSE_TOGGLE)) }
        fun cancel(context: Context) { context.startService(Intent(context, FileOperationService::class.java).setAction(ACTION_CANCEL)) }
    }
}
