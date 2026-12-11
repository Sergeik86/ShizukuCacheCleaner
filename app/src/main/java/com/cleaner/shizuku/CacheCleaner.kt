package com.cleaner.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.text.format.Formatter
import android.widget.Toast
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import rikka.shizuku.ShizukuRemoteProcess

object CacheCleaner {

    var lastDebugInfo: String = "Ожидание..."

    fun ensureBinder(context: Context): Boolean {
        if (Shizuku.pingBinder()) {
            lastDebugInfo = "Биндер подключен"
            return true
        }

        val log = StringBuilder()

        // 1. Включаем прием биндера в провайдере приложения и отправляем запрос менеджеру
        try {
            ShizukuProvider.enableMultiProcessSupport(false)
            ShizukuProvider.requestBinderForNonProviderProcess(context)
        } catch (e: Throwable) {
            log.append("InitErr: ${e.message}\n")
        }

        // 2. Отправляем явный запрос биндера в Shizuku-Next (moe.shizuku.privileged.api)
        val actions = listOf(
            "moe.shizuku.privileged.api.intent.action.REQUEST_BINDER",
            "rikka.shizuku.intent.action.REQUEST_BINDER"
        )

        for (action in actions) {
            try {
                val intent = Intent(action).apply {
                    setPackage("moe.shizuku.privileged.api")
                    putExtra("moe.shizuku.privileged.api.intent.extra.PACKAGE_NAME", context.packageName)
                    putExtra("rikka.shizuku.intent.extra.PACKAGE_NAME", context.packageName)
                    addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                }
                context.sendBroadcast(intent)
            } catch (e: Throwable) {
                log.append("BcastErr: ${e.message}\n")
            }
        }

        // Даем менеджеру до 800 мс на ответную передачу биндера
        for (i in 1..8) {
            if (Shizuku.pingBinder()) {
                lastDebugInfo = "Успешно подключено за ${i * 100} мс"
                return true
            }
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {}
        }

        log.append("Биндер не получен. Перезапустите службу в Shizuku-Next.")
        lastDebugInfo = log.toString().trim()
        return Shizuku.pingBinder()
    }

    fun clean(context: Context) {
        Thread {
            try {
                if (!ensureBinder(context)) {
                    showToast(context, "Ошибка: Служба Shizuku не отвечает")
                    return@Thread
                }

                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    showToast(context, "Откройте приложение и выдайте доступ Shizuku")
                    return@Thread
                }

                val beforeBytes = getAvailableInternalMemorySize()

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
