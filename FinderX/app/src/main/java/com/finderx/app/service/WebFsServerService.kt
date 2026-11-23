package com.finderx.app.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.finderx.app.FinderXApp
import com.finderx.app.MainActivity
import com.finderx.app.R
import com.finderx.app.data.model.WebFsServerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WebFsServerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopWebFsAndSelf(); return START_NOT_STICKY }
        val app = application as FinderXApp
        scope.launch {
            val s = app.container.settingsRepository.settingsFlow.first()
            val config = WebFsServerConfig(
                port = intent?.getIntExtra(EXTRA_PORT, s.webFsPort) ?: s.webFsPort,
                requireAuth = intent?.getBooleanExtra(EXTRA_AUTH, s.webFsRequireAuth) ?: s.webFsRequireAuth,
                username = intent?.getStringExtra(EXTRA_USER) ?: s.webFsUsername,
                password = intent?.getStringExtra(EXTRA_PASS) ?: s.webFsPassword,
                readOnly = intent?.getBooleanExtra(EXTRA_RO, s.webFsReadOnly) ?: s.webFsReadOnly,
                rootPath = intent?.getStringExtra(EXTRA_ROOT) ?: s.webFsRootPath
            )
            acquireLocks()
            app.container.webFsServerEngine.start(config)
            postNotification(app.container.webFsServerEngine.state.value.addressUrl.ifBlank { "Port ${config.port}" })
        }
        return START_STICKY
    }

    private fun postNotification(address: String) {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val notif = NotificationCompat.Builder(this, FinderXApp.CHANNEL_SERVERS)
            .setSmallIcon(R.drawable.ic_qs_ftp).setContentTitle("FinderX WebFS & WebDAV Running")
            .setContentText(address).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags))
            .addAction(0, "Stop", PendingIntent.getService(this, 1, Intent(this, WebFsServerService::class.java).setAction(ACTION_STOP), flags))
            .build()
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notif, fgType)
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock == null) wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FinderX:WebFsWakeLock").apply { setReferenceCounted(false); acquire(12 * 3600_000L) }
        if (wifiLock == null) {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
            wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createWifiLock(mode, "FinderX:WebFsWifiLock").apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wakeLock = null; wifiLock = null
    }

    private fun stopWebFsAndSelf() {
        (application as FinderXApp).container.webFsServerEngine.stop()
        releaseLocks(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    override fun onDestroy() { super.onDestroy(); (application as FinderXApp).container.webFsServerEngine.stop(); releaseLocks(); scope.cancel() }

    companion object {
        private const val NOTIFICATION_ID = 4202
        const val ACTION_START = "com.finderx.app.WEBFS_START"; const val ACTION_STOP = "com.finderx.app.WEBFS_STOP"
        const val EXTRA_PORT = "extra_port"; const val EXTRA_AUTH = "extra_auth"; const val EXTRA_USER = "extra_user"
        const val EXTRA_PASS = "extra_pass"; const val EXTRA_RO = "extra_ro"; const val EXTRA_ROOT = "extra_root"

        fun start(context: Context, config: WebFsServerConfig) {
            context.startForegroundService(Intent(context, WebFsServerService::class.java).apply {
                action = ACTION_START; putExtra(EXTRA_PORT, config.port); putExtra(EXTRA_AUTH, config.requireAuth)
                putExtra(EXTRA_USER, config.username); putExtra(EXTRA_PASS, config.password)
                putExtra(EXTRA_RO, config.readOnly); putExtra(EXTRA_ROOT, config.rootPath)
            })
        }
        fun stop(context: Context) { context.startService(Intent(context, WebFsServerService::class.java).setAction(ACTION_STOP)) }
    }
}
