package com.cleaner.shizuku

import android.content.Context
import android.content.Intent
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

    var lastDebugInfo: String = "Ожидание..."

    fun ensureBinder(context: Context): Boolean {
        if (Shizuku.pingBinder()) {
            lastDebugInfo = "Биндер уже активен"
            return true
        }

        val log = StringBuilder()

        // 1. Отправляем стандартный широковещательный запрос биндера в провайдер приложения
        try {
            val intent = Intent("rikka.shizuku.intent.action.REQUEST_BINDER").apply {
                setPackage("moe.shizuku.privileged.api")
            }
            context.sendBroadcast(intent)
            ShizukuProvider.requestBinderForNonProviderProcess(context)
            if (Shizuku.pingBinder()) {
                lastDebugInfo = "Подключено через стандартный провайдер"
                return true
            }
        } catch (e: Throwable) {
            log.append("StdErr: ${e.message}\n")
        }

        // 2. Ищем пакеты и провайдеры Shizuku-Next
        val pm = context.packageManager
        val authorities = mutableListOf<Pair<String, String>>() // auth to pkgName

        try {
            val packages = pm.getInstalledPackages(PackageManager.GET_PROVIDERS)
            for (pkg in packages) {
                val isShizuku = pkg.packageName.contains("shizuku", ignoreCase = true)
                if (isShizuku) {
                    log.append("Найден пакет: ${pkg.packageName}\n")
                }
                val providers = pkg.providers ?: continue
                for (provider in providers) {
                    val auth = provider.authority ?: continue
                    if (isShizuku || auth.contains("shizuku", ignoreCase = true)) {
                        if (pkg.packageName != context.packageName) {
                            authorities.add(auth to pkg.packageName)
                            log.append("Провайдер: $auth\n")
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            log.append("PkgErr: ${e.message}\n")
        }

        if (authorities.isEmpty()) {
            log.append("Провайдеры не найдены")
        }

        for ((auth, pkgName) in authorities) {
            try {
                val uri = Uri.parse("content://$auth")
                val reply: Bundle? = context.contentResolver.call(uri, "getBinder", null, Bundle())
                if (reply == null) {
                    log.append("$auth -> reply=null\n")
                    continue
                }
                val binder: IBinder? = reply.getBinder("binder")
                if (binder == null) {
                    log.append("$auth -> binder=null (keys=${reply.keySet()})\n")
                    continue
                }
                log.append("$auth -> binder OK, ping=${binder.pingBinder()}\n")

                // Перебираем все перегрузки onBinderReceived
                var invoked = false
                for (m in Shizuku::class.java.declaredMethods) {
                    if (m.name == "onBinderReceived") {
                        m.isAccessible = true
                        if (m.parameterTypes.size == 2) {
                            m.invoke(null, binder, pkgName)
                            invoked = true
                            break
                        } else if (m.parameterTypes.size == 1) {
                            m.invoke(null, binder)
                            invoked = true
                            break
                        }
                    }
                }
                log.append("invoke=$invoked, Shizuku.ping=${Shizuku.pingBinder()}\n")
                if (Shizuku.pingBinder()) {
                    lastDebugInfo = log.toString()
                    return true
                }
            } catch (e: Throwable) {
                log.append("CallErr($auth): ${e.cause?.message ?: e.message}\n")
            }
        }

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
