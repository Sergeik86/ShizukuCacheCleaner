package com.cleaner.shizuku

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.Locale

class CleanTileService : TileService() {

    private val handler = Handler(Looper.getMainLooper())
    private var isCleaning = false

    private val updateRunnable = object : Runnable {
        override fun run() {
            if (!isCleaning) {
                updateRamInfo()
            }
            // Повторяем обновление каждые 1.5 секунды, пока открыта шторка
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        // Запускаем обновление сразу при открытии шторки
        handler.removeCallbacks(updateRunnable)
        handler.post(updateRunnable)
    }

    override fun onStopListening() {
        super.onStopListening()
        // Останавливаем таймер при закрытии шторки, чтобы не тратить заряд батареи
        handler.removeCallbacks(updateRunnable)
    }

    override fun onClick() {
        super.onClick()
        if (isCleaning) return

        isCleaning = true
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Очистка..."
            updateTile()
        }

        CacheCleaner.clean(this) {
            handler.post {
                isCleaning = false
                updateRamInfo()
            }
        }
    }

    private fun updateRamInfo() {
        val tile = qsTile ?: return
        val actManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager.getMemoryInfo(memInfo)

        // Переводим байты в гигабайты (1024^3)
        val freeGb = memInfo.availMem / 1_073_741_824.0
        val totalGb = memInfo.totalMem / 1_073_741_824.0

        tile.apply {
            state = Tile.STATE_INACTIVE
            // Формат: "RAM: 3.4 / 8.0 ГБ" (если нужно короче, замените на "Своб: %.1f ГБ")
            label = String.format(Locale.US, "RAM: %.1f / %.1f ГБ", freeGb, totalGb)
            updateTile()
        }
    }
}
