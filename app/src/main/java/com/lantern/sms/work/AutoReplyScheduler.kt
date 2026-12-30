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

        return runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName(threadId),
                ExistingWorkPolicy.KEEP,
                request
            )
            request.id.toString()
        }.getOrElse { err ->
            android.util.Log.w("AutoReplyScheduler", "Failed to schedule auto-reply", err)
            ""
        }
    }

    /**
     * Replaces a currently running/delayed worker when a newer incoming message
     * arrives while the previous worker is generating a reply. KEEP would retain
     * the old worker and could leave the newer message without a follow-up job.
     */
    fun rescheduleAfterNewIncoming(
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
        return runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName(threadId),
                ExistingWorkPolicy.REPLACE,
                request
            )
            request.id.toString()
        }.getOrElse { err ->
            android.util.Log.w("AutoReplyScheduler", "Failed to reschedule auto-reply", err)
            ""
        }
    }

    fun cancel(context: Context, threadId: Long) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(threadId))
        }.onFailure { err ->
            android.util.Log.w("AutoReplyScheduler", "Failed to cancel auto-reply", err)
        }
    }

    fun isValidUuid(id: String?): Boolean = runCatching {
        if (id.isNullOrBlank()) false else {
            UUID.fromString(id)
            true
        }
    }.getOrDefault(false)
}
