package com.lantern.sms.work

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageStatus

/** Dispatches an MMS only once. Any ambiguous post-claim failure is held for user review. */
class MmsDispatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1L)
        if (id <= 0L) return Result.failure()
        val app = applicationContext as LanternApp
        val dao = app.database.messageDao()
        val message = dao.getById(id) ?: return Result.success()
        if (message.isIncoming || !message.isMms || message.status != MessageStatus.SENDING) return Result.success()
        if (dao.claimQueuedMmsDispatch(id, System.currentTimeMillis()) == 0) return Result.success()
        val claimed = dao.getById(id) ?: return Result.success()
        val uri = claimed.attachmentUri?.let { Uri.parse(it) }
            ?: run { dao.markDispatchUncertain(id, "MMS attachment reference is missing after dispatch claim"); return Result.success() }
        return try {
            val text = claimed.body.takeUnless { it == "[Photo attachment]" || it == "[MMS]" }
            val result = app.mmsManager.sendMms(
                recipients = listOf(claimed.address), text = text, attachmentUri = uri,
                localMessageId = id, subscriptionId = claimed.smsSubscriptionId,
                attemptNumber = claimed.dispatchAttemptNumber
            )
            result.fold(
                onSuccess = { dao.markDispatchAccepted(id); Result.success() },
                onFailure = { error ->
                    if (error is IllegalArgumentException || error is SecurityException) {
                        dao.markMmsFailedForRetry(id, error.message ?: "MMS dispatch was rejected before carrier acceptance")
                    } else {
                        // Unexpected failures after claim are ambiguous; never auto-resend.
                        dao.markDispatchUncertain(id, "MMS dispatch outcome unknown: ${error.message ?: "carrier service error"}")
                    }
                    Result.success()
                }
            )
        } catch (error: Throwable) {
            dao.markDispatchUncertain(id, "MMS dispatch outcome unknown: ${error.message ?: error.javaClass.simpleName}")
            Result.success()
        }
    }
    companion object {
        private const val KEY_ID = "local_mms_message_id"
        fun input(id: Long) = workDataOf(KEY_ID to id)
    }
}
