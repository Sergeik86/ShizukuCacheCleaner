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

class MainActivity : AppCompatActivity() {

    private val requestCode = 1001
    private var statusText: TextView? = null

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

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        val textView = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }
        statusText = textView
        layout.addView(textView)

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
                
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2002)
            }
        }


        // Регистрируем слушатели только после полной инициализации интерфейса
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        initShizuku()
    }

    override fun onResume() {
        super.onResume()
        initShizuku()
    }

    private fun initShizuku() {
        Thread {
            CacheCleaner.ensureBinder(this)
            updateStatus()
        }.start()
    }

    private fun updateStatus() {
        runOnUiThread {
            val baseStatus = when {
                !Shizuku.pingBinder() -> "Статус: Shizuku не обнаружен"
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> "Статус: Shizuku активен (нужно разрешение)"
                else -> "Статус: Готово к очистке"
            }
            statusText?.text = "$baseStatus\n\n${CacheCleaner.lastDebugInfo}"
        }
    }

    private fun checkAndClean() {
        Thread {
            val connected = CacheCleaner.ensureBinder(this)
            runOnUiThread {
                updateStatus()
                if (!connected) {
                    Toast.makeText(this, "Не удалось связаться с Shizuku-Next", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                    CacheCleaner.clean(this)
                } else {
                    Shizuku.requestPermission(requestCode)
                }
            }
        }.start()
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
