package com.cleaner.shizuku

import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class CleanTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Очистить кэш"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Очистка..."
            updateTile()
        }

        CacheCleaner.clean(this) {
            Handler(Looper.getMainLooper()).post {
                qsTile?.apply {
                    state = Tile.STATE_INACTIVE
                    label = "Очистить кэш"
                    updateTile()
                }
            }
        }
    }
}
