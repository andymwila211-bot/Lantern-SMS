package com.lantern.sms.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID
import java.util.concurrent.TimeUnit

object AutoReplyScheduler {
    fun uniqueWorkName(threadId: Long): String = "lantern_auto_reply_thread_$threadId"

    /**
     * Enqueues a one-time delayed WorkManager job for the conversation.
     * Uses ExistingWorkPolicy.KEEP so additional unanswered messages from the same
     * contact do NOT reset the timer started by the first unanswered message.
     */
    fun scheduleIfNotPending(
        context: Context,
        threadId: Long,
        delayMinutes: Int
    ): String {
        val delay = delayMinutes.coerceIn(1, 1440).toLong()
        val request = OneTimeWorkRequestBuilder<AutoReplyWorker>()
            .setInitialDelay(delay, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(AutoReplyWorker.KEY_THREAD_ID to threadId))
            .addTag("auto_reply")
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(threadId),
            ExistingWorkPolicy.KEEP,
            request
        )
        return request.id.toString()
    }

    fun cancel(context: Context, threadId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(threadId))
    }

    fun isValidUuid(id: String?): Boolean = runCatching {
        if (id.isNullOrBlank()) false else {
            UUID.fromString(id)
            true
        }
    }.getOrDefault(false)
}
