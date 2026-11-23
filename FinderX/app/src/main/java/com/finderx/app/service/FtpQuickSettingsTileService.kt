package com.finderx.app.service

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.finderx.app.FinderXApp

class FtpQuickSettingsTileService : TileService() {

    override fun onStartListening() { super.onStartListening(); refreshTile() }

    override fun onClick() {
        super.onClick()
        val engine = (application as FinderXApp).container.ftpServerEngine
        if (engine.state.value.isRunning) FtpServerService.stop(this)
        else startForegroundService(Intent(this, FtpServerService::class.java).setAction(FtpServerService.ACTION_START))
        qsTile?.apply {
            state = if (engine.state.value.isRunning) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            updateTile()
        }
    }

    private fun refreshTile() {
        val running = (application as FinderXApp).container.ftpServerEngine.state.value.isRunning
        qsTile?.apply { state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = if (running) "FTP On" else "FinderX FTP"; updateTile() }
    }
}
