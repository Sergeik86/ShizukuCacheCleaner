package com.cleaner.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.text.format.Formatter
import android.widget.Toast
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess

object CacheCleaner {

    fun clean(context: Context) {
        if (!Shizuku.pingBinder()) {
            showToast(context, "Ошибка: Служба Shizuku не запущена")
            return
        }

        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            showToast(context, "Откройте приложение и выдайте доступ Shizuku")
            return
        }

        Thread {
            try {
                val beforeBytes = getAvailableInternalMemorySize()

                // Вызов скрытого метода newProcess через рефлексию
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val process = method.invoke(
                    null,
                    arrayOf("sh", "-c", "pm trim-caches 999999999999999999"),
                    null,
                    null
                ) as ShizukuRemoteProcess

                process.waitFor()

                // Пауза для обновления данных файловой системы
                Thread.sleep(600)

                val afterBytes = getAvailableInternalMemorySize()
                val freedBytes = if (afterBytes > beforeBytes) afterBytes - beforeBytes else 0L
                val formattedSize = Formatter.formatFileSize(context, freedBytes)

                val message = if (freedBytes > 0) {
                    "Очищено кэша: $formattedSize"
                } else {
                    "Кэш уже чист (освобождено 0 Б)"
                }
                showToast(context, message)

            } catch (e: Exception) {
                showToast(context, "Ошибка очистки: ${e.localizedMessage}")
            }
        }.start()
    }

    private fun getAvailableInternalMemorySize(): Long {
        val path = Environment.getDataDirectory()
        val stat = StatFs(path.path)
        return stat.availableBlocksLong * stat.blockSizeLong
    }

    private fun showToast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show()
        }
    }
}
