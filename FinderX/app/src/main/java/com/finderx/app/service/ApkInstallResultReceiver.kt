package com.finderx.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.finderx.app.data.model.ApkInstallStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class ApkInstallOutcome(
    val id: String = UUID.randomUUID().toString(),
    val transferId: String?,
    val appName: String,
    val status: ApkInstallStatus,
    val reason: String = ""
)

class ApkInstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val transferId = intent.getStringExtra(EXTRA_TRANSFER_ID)?.takeIf { it.isNotBlank() }
        val appName = intent.getStringExtra(EXTRA_APP_NAME)?.takeIf { it.isNotBlank() } ?: "App"

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }
                        .onFailure { err ->
                            _installEvent.value = "Unable to launch installer: ${err.message}"
                            if (transferId != null) {
                                _installOutcomes.tryEmit(
                                    ApkInstallOutcome(
                                        transferId = transferId,
                                        appName = appName,
                                        status = ApkInstallStatus.FAILED,
                                        reason = err.message ?: "Unable to launch installer prompt"
                                    )
                                )
                            }
                        }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                _installEvent.value = "$appName installed successfully"
                if (transferId != null) {
                    _installOutcomes.tryEmit(
                        ApkInstallOutcome(
                            transferId = transferId,
                            appName = appName,
                            status = ApkInstallStatus.INSTALLED,
                            reason = "Installed on TV"
                        )
                    )
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                _installEvent.value = "$appName installation cancelled"
                if (transferId != null) {
                    _installOutcomes.tryEmit(
                        ApkInstallOutcome(
                            transferId = transferId,
                            appName = appName,
                            status = ApkInstallStatus.USER_CANCELLED,
                            reason = "User cancelled"
                        )
                    )
                }
            }
            else -> {
                val reason = message.takeIf { it.isNotBlank() } ?: failureReasonForCode(status)
                _installEvent.value = reason
                if (transferId != null) {
                    _installOutcomes.tryEmit(
                        ApkInstallOutcome(
                            transferId = transferId,
                            appName = appName,
                            status = ApkInstallStatus.FAILED,
                            reason = reason
                        )
                    )
                }
            }
        }
    }

    private fun failureReasonForCode(status: Int): String = when (status) {
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Install blocked by system policy"
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflicts with existing signature or package"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "App is incompatible with this TV"
        PackageInstaller.STATUS_FAILURE_INVALID -> "Invalid or corrupted APK package"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Insufficient storage space on TV"
        else -> "App installation failed (code $status)"
    }

    companion object {
        const val EXTRA_TRANSFER_ID = "com.finderx.app.EXTRA_TRANSFER_ID"
        const val EXTRA_APP_NAME = "com.finderx.app.EXTRA_APP_NAME"

        private val _installEvent = MutableStateFlow<String?>(null)
        val installEvent: StateFlow<String?> = _installEvent.asStateFlow()

        private val _installOutcomes = MutableSharedFlow<ApkInstallOutcome>(extraBufferCapacity = 32)
        val installOutcomes: SharedFlow<ApkInstallOutcome> = _installOutcomes.asSharedFlow()

        fun consumeEvent() {
            _installEvent.value = null
        }
    }
}
