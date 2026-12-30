package com.lantern.sms.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Durable pre-dispatch window. Undo is available until the worker atomically claims the row. */
object SmsDispatchScheduler {
    const val UNDO_WINDOW_SECONDS = 5L

    fun enqueue(context: Context, localMessageId: Long) {
        val request = OneTimeWorkRequestBuilder<SmsDispatchWorker>()
            .setInputData(SmsDispatchWorker.input(localMessageId))
            .setInitialDelay(UNDO_WINDOW_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueName(localMessageId), ExistingWorkPolicy.KEEP, request
        )
    }

    fun cancel(context: Context, localMessageId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueName(localMessageId))
    }

    private fun uniqueName(id: Long) = "sms-dispatch-$id"
}
