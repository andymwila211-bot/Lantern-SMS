package com.lantern.sms.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Durable MMS pre-dispatch window. Cancellation is only guaranteed before worker claim. */
object MmsDispatchScheduler {
    const val UNDO_WINDOW_SECONDS = 5L
    fun enqueue(context: Context, messageId: Long) {
        val request = OneTimeWorkRequestBuilder<MmsDispatchWorker>()
            .setInputData(MmsDispatchWorker.input(messageId))
            .setInitialDelay(UNDO_WINDOW_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("mms-dispatch-$messageId", ExistingWorkPolicy.KEEP, request)
    }
    fun cancel(context: Context, messageId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("mms-dispatch-$messageId")
    }
}
