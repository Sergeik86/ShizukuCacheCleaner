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
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider

class MainActivity : AppCompatActivity() {

    private val requestCode = 1001
    private lateinit var statusText: TextView

    private val binderListener = Shizuku.OnBinderReceivedListener {
        updateStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        updateStatus()
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, grantResult ->
        updateStatus()
        if (code == requestCode && grantResult == PackageManager.PERMISSION_GRANTED) {
            CacheCleaner.clean(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Принудительный запрос биндера (критично для Shizuku-Next и Android 15+)
        ShizukuProvider.enableMultiProcessSupport(false)
        ShizukuProvider.requestBinderForNonProviderProcess(this)

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        statusText = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }
        layout.addView(statusText)

        val cleanButton = Button(this).apply {
            text = "ОЧИСТИТЬ КЭШ"
            textSize = 20f
            setPadding(64, 48, 64, 48)
            setOnClickListener {
                checkAndClean()
            }
        }
        layout.addView(cleanButton)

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
        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        if (!Shizuku.pingBinder()) {
            ShizukuProvider.requestBinderForNonProviderProcess(this)
        }
        updateStatus()
    }

    private fun updateStatus() {
        runOnUiThread {
            statusText.text = when {
                !Shizuku.pingBinder() -> "Статус: Shizuku не обнаружен"
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> "Статус: Shizuku активен (нужно разрешение)"
                else -> "Статус: Готово к очистке"
            }
        }
    }

    private fun checkAndClean() {
        if (!Shizuku.pingBinder()) {
            ShizukuProvider.requestBinderForNonProviderProcess(this)
            Toast.makeText(this, "Повторный запрос биндера... Нажмите еще раз через секунду.", Toast.LENGTH_SHORT).show()
            updateStatus()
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
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
    }
}
