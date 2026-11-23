package com.finderx.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.finderx.app.di.AppContainer

class FinderXApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        container = AppContainer(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)

            val fileOpsChannel = NotificationChannel(
                CHANNEL_FILE_OPS,
                getString(R.string.notif_channel_file_ops),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background copy, move, delete, and archive progress notifications"
                setShowBadge(false)
            }

            val serversChannel = NotificationChannel(
                CHANNEL_SERVERS,
                getString(R.string.notif_channel_servers),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent notifications while FTP or WebFS servers are running"
                setShowBadge(false)
            }

            manager.createNotificationChannels(listOf(fileOpsChannel, serversChannel))
        }
    }

    companion object {
        const val CHANNEL_FILE_OPS = "finderx_file_ops"
        const val CHANNEL_SERVERS = "finderx_servers"
    }
}
