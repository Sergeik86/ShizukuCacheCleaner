package com.cleaner.shizuku

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val requestCode = 1001
    private var statusText: TextView? = null

    private val prefsName = "auto_clean_prefs"
    private val keyEnabled = "auto_clean_enabled"
    private val keyIntervalIndex = "auto_clean_interval_index"
    private val workName = "ShizukuAutoCleanWork"

    // Варианты интервалов (название и значение в минутах)
    private val intervals = listOf(
        "Каждые 15 минут" to 15L,
        "Каждый 1 час" to 60L,
        "Каждые 3 часа" to 180L,
        "Каждые 6 часов" to 360L,
        "Каждые 12 часов" to 720L,
        "Раз в 24 часа" to 1440L,
        "Раз в 3 дня" to 4320L
    )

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

        val prefs = getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val isAutoCleanEnabled = prefs.getBoolean(keyEnabled, false)
        val savedIntervalIndex = prefs.getInt(keyIntervalIndex, 5) // По умолчанию "Раз в 24 часа"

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

        // --- Блок настроек автоочистки ---
        val autoCleanContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 64 }
            layoutParams = params
        }

        val intervalSpinner = Spinner(this).apply {
            val adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                intervals.map { it.first }
            )
            this.adapter = adapter
            setSelection(savedIntervalIndex)
            isEnabled = isAutoCleanEnabled
        }

        val autoCleanSwitch = Switch(this).apply {
            text = "Автоочистка по расписанию  "
            textSize = 16f
            isChecked = isAutoCleanEnabled
            setPadding(0, 0, 0, 24)
        }

        autoCleanSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(keyEnabled, isChecked).apply()
            intervalSpinner.isEnabled = isChecked
            if (isChecked) {
                val minutes = intervals[intervalSpinner.selectedItemPosition].second
                scheduleAutoClean(minutes)
                Toast.makeText(this, "Автоочистка включена", Toast.LENGTH_SHORT).show()
            } else {
                cancelAutoClean()
                Toast.makeText(this, "Автоочистка отключена", Toast.LENGTH_SHORT).show()
            }
        }

        intervalSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val oldIndex = prefs.getInt(keyIntervalIndex, 5)
                if (oldIndex != position) {
                    prefs.edit().putInt(keyIntervalIndex, position).apply()
                    if (autoCleanSwitch.isChecked) {
                        scheduleAutoClean(intervals[position].second)
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        autoCleanContainer.addView(autoCleanSwitch)
        autoCleanContainer.addView(intervalSpinner)
        layout.addView(autoCleanContainer)
        // ---------------------------------

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val tileButton = Button(this).apply {
                text = "Добавить кнопку в шторку"
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 64 }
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

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        initShizuku()
    }

    private fun scheduleAutoClean(intervalMinutes: Long) {
        val workRequest = PeriodicWorkRequestBuilder<AutoCleanWorker>(
            intervalMinutes, TimeUnit.MINUTES
        ).setInitialDelay(intervalMinutes, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            workName,
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )
    }

    private fun cancelAutoClean() {
        WorkManager.getInstance(this).cancelUniqueWork(workName)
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
