package com.cleaner.shizuku

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.text.format.Formatter
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess

object CacheCleaner {

    var lastDebugInfo: String = ""
    private const val CHANNEL_ID = "cache_cleaner_channel"

    fun ensureBinder(context: Context): Boolean {
        if (Shizuku.pingBinder()) {
            lastDebugInfo = "Shizuku подключен"
            return true
        }
        for (i in 1..5) {
            try { Thread.sleep(100) } catch (_: InterruptedException) {}
            if (Shizuku.pingBinder()) {
                lastDebugInfo = "Shizuku подключен"
                return true
            }
        }
        lastDebugInfo = "Нет связи с Shizuku (проверьте режим батареи для Shizuku-Next)"
        return false
    }

    fun clean(context: Context, onComplete: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        Thread {
            try {
                if (!ensureBinder(appContext)) {
                    showResult(appContext, "Ошибка очистки", "Служба Shizuku не отвечает")
                    return@Thread
                }

                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    showResult(appContext, "Нет доступа", "Откройте приложение и выдайте доступ Shizuku")
                    return@Thread
                }

                val beforeBytes = getAvailableInternalMemorySize()

                // 1. Системная очистка внутреннего кэша (/data/data/*/cache)
                // 2. Очистка внешнего кэша во внутренней памяти (/storage/emulated/0/Android/data/*/cache)
                val shellCommand = """
                    pm trim-caches 999999999999999999
                    rm -rf /storage/emulated/0/Android/data/*/cache/*
                    rm -rf /storage/emulated/0/Android/data/*/code_cache/*
                """.trimIndent()

                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val process = method.invoke(
                    null,
                    arrayOf("sh", "-c", shellCommand),
                    null,
                    null
                ) as ShizukuRemoteProcess

                process.waitFor()
                Thread.sleep(800)

                val afterBytes = getAvailableInternalMemorySize()
                val freedBytes = if (afterBytes > beforeBytes) afterBytes - beforeBytes else 0L
                val formattedSize = Formatter.formatFileSize(appContext, freedBytes)

                val message = if (freedBytes > 0) {
                    "Очищено кэша: $formattedSize"
                } else {
                    "Кэш уже чист (освобождено 0 Б)"
                }
                showResult(appContext, "Очистка кэша завершена", message)

            } catch (e: Exception) {
                showResult(appContext, "Ошибка очистки", "${e.localizedMessage}")
            } finally {
                onComplete?.invoke()
            }
        }.start()
    }

    private fun getAvailableInternalMemorySize(): Long {
        val path = Environment.getDataDirectory()
        val stat = StatFs(path.path)
        return stat.availableBlocksLong * stat.blockSizeLong
    }

    private fun showResult(context: Context, title: String, text: String) {
        try {
            val canNotify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }

            if (canNotify) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Результаты очистки кэша",
                        NotificationManager.IMPORTANCE_HIGH
                    )
                    manager.createNotificationChannel(channel)
                }

                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_menu_delete)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .build()

                manager.notify(1001, notification)
            }
        } catch (_: Throwable) {}

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}
