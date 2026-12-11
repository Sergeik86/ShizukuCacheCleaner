package com.cleaner.shizuku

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
        CacheCleaner.clean(this)
    }
}
