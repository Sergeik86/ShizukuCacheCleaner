package com.cleaner.shizuku

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class AutoCleanWorker(
    context: Context,
    workerParams: WorkerParameters
) : Worker(context, workerParams) {

    override fun doWork(): Result {
        // Вызываем синхронную очистку с уведомлением, но без Toast на экране
        CacheCleaner.cleanSync(applicationContext, showToast = false)
        return Result.success()
    }
}
