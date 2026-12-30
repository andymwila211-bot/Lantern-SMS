package com.lantern.sms.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageStatus
import android.provider.Telephony

/** Dispatches a durable queued SMS after the short Undo window. */
class SmsDispatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_MESSAGE_ID, -1L)
        if (id <= 0L) return Result.failure()
        val app = applicationContext as LanternApp
        val dao = app.database.messageDao()
        val message = dao.getById(id) ?: return Result.success()
        if (dao.claimQueuedDispatch(id, System.currentTimeMillis()) == 0) return Result.success()
        val claimedMessage = dao.getById(id) ?: return Result.success()

        return try {
            val parts = app.smsBridge.smsManager(claimedMessage.smsSubscriptionId).divideMessage(claimedMessage.body)
            app.database.smsSendPartDao().prepare(id, parts.size.coerceAtLeast(1))
            app.smsBridge.sendSms(
                claimedMessage.address,
                claimedMessage.body,
                id,
                claimedMessage.smsSubscriptionId,
                claimedMessage.dispatchAttemptNumber
            )
            dao.markDispatchAccepted(id)
            Result.success()
        } catch (error: Exception) {
            val detail = error.message ?: "SMS dispatch call failed"
            if (error is SecurityException || error is IllegalArgumentException) {
                // These errors reject the request before a valid carrier dispatch.
                dao.markFailedUnlessDelivered(id, detail)
                app.smsBridge.updateOutgoingSmsType(claimedMessage.providerMessageId, Telephony.Sms.MESSAGE_TYPE_FAILED)
            } else {
                // For an unexpected exception after the dispatch claim, avoid a blind retry:
                // the modem may have accepted some/all parts before the exception surfaced.
                dao.markDispatchUncertain(id, "Dispatch result unknown: $detail. Check before retrying.")
            }
            Result.success()
        }
    }

    companion object {
        private const val KEY_MESSAGE_ID = "local_message_id"
        fun input(id: Long) = androidx.work.workDataOf(KEY_MESSAGE_ID to id)
    }
}
