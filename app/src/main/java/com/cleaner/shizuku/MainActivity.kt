package com.cleaner.shizuku

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private val requestCode = 1001

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, grantResult ->
        if (code == requestCode && grantResult == PackageManager.PERMISSION_GRANTED) {
            CacheCleaner.clean(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        val cleanButton = Button(this).apply {
            text = "ОЧИСТИТЬ КЭШ"
            textSize = 20f
            setPadding(64, 48, 64, 48)
            setOnClickListener {
                checkAndClean()
            }
        }

        layout.addView(cleanButton)

        // Кнопка для быстрого добавления тайла в шторку (для Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val tileButton = Button(this).apply {
                text = "Добавить кнопку в шторку"
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 48 }
                layoutParams = params
                setOnClickListener {
                    requestAddTile()
                }
            }
            layout.addView(tileButton)
        }

        setContentView(layout)
    }

    private fun checkAndClean() {
        if (!Shizuku.pingBinder()) {
            Toast.makeText(this, "Сначала запустите Shizuku!", Toast.LENGTH_SHORT).show()
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            CacheCleaner.clean(this)
        } else {
            Shizuku.requestPermission(requestCode)
        }
    }

    private fun requestAddTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusBarManager = getSystemService(StatusBarManager::class.java)
            val componentName = ComponentName(this, CleanTileService::class.java)
            statusBarManager.requestAddTileService(
                componentName,
                "Очистить кэш",
                Icon.createWithResource(this, android.R.drawable.ic_menu_delete),
                mainExecutor
            ) { }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(permissionListener)
    }
}
