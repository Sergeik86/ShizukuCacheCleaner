package com.cleaner.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.StatFs
import android.text.format.Formatter
import android.widget.Toast
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import rikka.shizuku.ShizukuRemoteProcess

object CacheCleaner {

    fun ensureBinder(context: Context): Boolean {
        if (Shizuku.pingBinder()) return true

        try {
            ShizukuProvider.requestBinderForNonProviderProcess(context)
            if (Shizuku.pingBinder()) return true
        } catch (_: Throwable) {}

        val pm = context.packageManager
        val authorities = mutableListOf<String>()
        var foundPkgName = "moe.shizuku.privileged.api"

        // Находим все установленные пакеты и проверяем их провайдеров
        try {
            val packages = pm.getInstalledPackages(PackageManager.GET_PROVIDERS)
            for (pkg in packages) {
                val isShizukuPkg = pkg.packageName.contains("shizuku", ignoreCase = true)
                val providers = pkg.providers
                if (providers != null) {
                    for (provider in providers) {
                        val auth = provider.authority ?: continue
                        if (isShizukuPkg || auth.contains("shizuku", ignoreCase = true)) {
                            if (pkg.packageName != context.packageName) {
                                authorities.add(auth)
                                foundPkgName = pkg.packageName
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {}

        // Пробуем получить биндер из каждого найденного провайдера
        for (auth in authorities) {
            try {
                val uri = Uri.parse("content://$auth")
                val reply: Bundle? = context.contentResolver.call(uri, "getBinder", null, Bundle())
                val binder: IBinder? = reply?.getBinder("binder")
                if (binder != null && binder.pingBinder()) {
                    val method = Shizuku::class.java.getDeclaredMethod(
                        "onBinderReceived",
                        IBinder::class.java,
                        String::class.java
                    )
                    method.isAccessible = true
                    method.invoke(null, binder, foundPkgName)
                    if (Shizuku.pingBinder()) return true
                }
            } catch (_: Throwable) {}
        }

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
