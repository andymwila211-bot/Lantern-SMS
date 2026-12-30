package com.lantern.sms.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lantern.sms.LanternApp
import java.util.concurrent.TimeUnit

/** Marks long-running sends with missing callbacks as ambiguous; never blindly resends them. */
class SmsOutboxWatchdogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LanternApp
        return runCatching {
            app.database.messageDao().markOldInterruptedDispatchesUncertain(
                System.currentTimeMillis() - 10 * 60_000L
            )
            Result.success()
        }.getOrElse { Result.retry() }
    }
}

object SmsOutboxWatchdogScheduler {
    private const val UNIQUE_NAME = "sms-outbox-watchdog"

    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<SmsOutboxWatchdogWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
