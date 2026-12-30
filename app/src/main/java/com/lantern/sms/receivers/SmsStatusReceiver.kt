package com.lantern.sms.receivers

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.SmsManager
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Tracks single-part and multipart SMS send & carrier delivery reports.
 * - Maps all Android SmsManager error codes + optional modem errorCode extras.
 * - Protects against out-of-order multipart broadcasts so DELIVERED is never
 *   overwritten by a late SENT report, and any failed part marks the message FAILED.
 * - Records clear failure reasons shown directly on the message bubble for retry.
 */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val localMsgId = intent.getLongExtra(EXTRA_LOCAL_MSG_ID, -1L)
        if (localMsgId <= 0L) return

        val isLastPart = intent.getBooleanExtra(EXTRA_IS_LAST_PART, true)
        val partIndex = intent.getIntExtra(EXTRA_PART_INDEX, 0)
        val partCount = intent.getIntExtra(EXTRA_PART_COUNT, 1)
        val attemptNumber = intent.getIntExtra(EXTRA_ATTEMPT_NUMBER, 0)
        val errorCodeExtra = intent.getIntExtra("errorCode", -1)
        val pendingResult = goAsync()
        val app = context.applicationContext as LanternApp

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = app.database.messageDao()
                val existing = dao.getById(localMsgId) ?: return@launch
                // Ignore callbacks from an earlier retry attempt; they must not mutate
                // the part rows or terminal state belonging to the current attempt.
                if (attemptNumber != existing.dispatchAttemptNumber) return@launch
                when (intent.action) {
                    ACTION_SMS_SENT -> {
                        val partsDao = app.database.smsSendPartDao()
                        val trackedParts = partsDao.getForMessage(localMsgId)
                        if (trackedParts.isEmpty()) {
                            // Compatibility path for broadcasts created before per-part tracking.
                            if (resultCode == Activity.RESULT_OK) {
                                if (isLastPart && dao.markSentIfSending(localMsgId) > 0) {
                                    app.smsBridge.updateOutgoingSmsType(
                                        existing.providerMessageId,
                                        android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                    )
                                    if (existing.source == com.lantern.sms.data.local.MessageSource.AI_AUTO_REPLY) {
                                        app.database.conversationDao().markAutoReplySent(
                                            existing.threadId, System.currentTimeMillis()
                                        )
                                    }
                                }
                            } else {
                                val err = formatSendError(resultCode, errorCodeExtra, partIndex, partCount)
                                val failed = if (resultCode == SmsManager.RESULT_ERROR_LIMIT_EXCEEDED) {
                                    dao.markRateLimitedFailure(localMsgId, err, System.currentTimeMillis() + 60_000L)
                                } else dao.markFailedUnlessDelivered(localMsgId, err)
                                if (failed > 0) {
                                    app.smsBridge.updateOutgoingSmsType(
                                        existing.providerMessageId,
                                        android.provider.Telephony.Sms.MESSAGE_TYPE_FAILED
                                    )
                                }
                            }
                        } else {
                            val error = if (resultCode == Activity.RESULT_OK) null
                                else formatSendError(resultCode, errorCodeExtra, partIndex, partCount)
                            partsDao.updateSent(
                                localMsgId, partIndex,
                                if (error == null) 1 else 2,
                                error
                            )
                            val updatedParts = partsDao.getForMessage(localMsgId)
                            when {
                                // A failure callback can arrive before successful callbacks for
                                // other parts. Wait for every expected callback before deciding
                                // whether the whole message failed or was partially accepted.
                                updatedParts.size == partCount && updatedParts.all { it.sentState != 0 } && updatedParts.any { it.sentState == 2 } -> {
                                    val reason = updatedParts.firstNotNullOfOrNull { it.errorDetail }
                                        ?: "One or more SMS parts failed"
                                    val acceptedParts = updatedParts.count { it.sentState == 1 }
                                    if (acceptedParts > 0) {
                                        dao.markPartiallySentUncertain(
                                            localMsgId,
                                            "$reason; $acceptedParts of $partCount parts were accepted. Retrying may duplicate partial text."
                                        )
                                        app.smsBridge.updateOutgoingSmsType(
                                            existing.providerMessageId,
                                            android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                        )
                                    } else {
                                        val failed = if (updatedParts.any { it.errorDetail?.contains("rate limit", true) == true }) {
                                            dao.markRateLimitedFailure(localMsgId, reason, System.currentTimeMillis() + 60_000L)
                                        } else dao.markFailedUnlessDelivered(localMsgId, reason)
                                        if (failed > 0) app.smsBridge.updateOutgoingSmsType(
                                            existing.providerMessageId,
                                            android.provider.Telephony.Sms.MESSAGE_TYPE_FAILED
                                        )
                                    }
                                }
                                updatedParts.isNotEmpty() && updatedParts.all { it.sentState == 1 } -> {
                                    if (dao.markSentIfSending(localMsgId) > 0) {
                                        app.smsBridge.updateOutgoingSmsType(
                                            existing.providerMessageId,
                                            android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                        )
                                        if (existing.source == com.lantern.sms.data.local.MessageSource.AI_AUTO_REPLY) {
                                            app.database.conversationDao().markAutoReplySent(
                                                existing.threadId, System.currentTimeMillis()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ACTION_SMS_DELIVERED -> {
                        val partsDao = app.database.smsSendPartDao()
                        val trackedParts = partsDao.getForMessage(localMsgId)
                        if (trackedParts.isEmpty()) {
                            if (resultCode == Activity.RESULT_OK) {
                                if ((isLastPart || partCount <= 1) && dao.markDeliveredUnlessFailed(localMsgId) > 0) {
                                    app.smsBridge.updateOutgoingSmsType(
                                        existing.providerMessageId,
                                        android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                    )
                                    if (existing.source == com.lantern.sms.data.local.MessageSource.AI_AUTO_REPLY) {
                                        app.database.conversationDao().markAutoReplySent(
                                            existing.threadId, System.currentTimeMillis()
                                        )
                                    }
                                }
                            } else {
                                val suffix = if (errorCodeExtra >= 0) " (error $errorCodeExtra)" else " (code $resultCode)"
                                if (dao.markDeliveryFailedUnlessDelivered(localMsgId, "SMS was sent but carrier did not confirm delivery$suffix") > 0) {
                                    // Keep the system provider row as SENT: delivery failure is not send failure.
                                    app.smsBridge.updateOutgoingSmsType(
                                        existing.providerMessageId,
                                        android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                    )
                                }
                            }
                        } else {
                            val error = if (resultCode == Activity.RESULT_OK) null
                                else if (errorCodeExtra >= 0) "Not delivered (error $errorCodeExtra)"
                                else "Not delivered (code $resultCode)"
                            partsDao.updateDelivered(
                                localMsgId, partIndex,
                                if (error == null) 1 else 2,
                                error
                            )
                            val updatedParts = partsDao.getForMessage(localMsgId)
                            when {
                                updatedParts.size == partCount && updatedParts.all { it.deliveredState != 0 } && updatedParts.any { it.deliveredState == 2 } -> {
                                    val reason = updatedParts.firstNotNullOfOrNull { it.errorDetail }
                                        ?: "One or more SMS parts were not delivered"
                                    if (dao.markDeliveryFailedUnlessDelivered(
                                            localMsgId,
                                            "SMS was sent but one or more parts were not confirmed delivered: $reason"
                                        ) > 0) {
                                        app.smsBridge.updateOutgoingSmsType(
                                            existing.providerMessageId,
                                            android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                        )
                                    }
                                }
                                updatedParts.isNotEmpty() && updatedParts.all { it.deliveredState == 1 } -> {
                                    if (dao.markDeliveredUnlessFailed(localMsgId) > 0) {
                                        app.smsBridge.updateOutgoingSmsType(
                                            existing.providerMessageId,
                                            android.provider.Telephony.Sms.MESSAGE_TYPE_SENT
                                        )
                                        if (existing.source == com.lantern.sms.data.local.MessageSource.AI_AUTO_REPLY) {
                                            app.database.conversationDao().markAutoReplySent(
                                                existing.threadId, System.currentTimeMillis()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("SmsStatusReceiver", "Failed to update SMS status", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun formatSendError(resultCode: Int, errorCodeExtra: Int, partIndex: Int, partCount: Int): String {
        val base = when (resultCode) {
            SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Airplane mode / radio off"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Network PDU error"
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Carrier rejected message"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "SMS rate limit exceeded"
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "Short code blocked"
            SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED -> "Short code disabled"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && resultCode == SmsManager.RESULT_NETWORK_REJECT) {
                "Rejected by network"
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && resultCode == SmsManager.RESULT_MODEM_ERROR) {
                "Modem error"
            } else {
                "Send failed (code $resultCode)"
            }
        }
        val partNote = if (partCount > 1) " [part ${partIndex + 1}/$partCount]" else ""
        val extraNote = if (errorCodeExtra >= 0) " #$errorCodeExtra" else ""
        return "$base$partNote$extraNote"
    }

    companion object {
        const val ACTION_SMS_SENT = "com.lantern.sms.ACTION_SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.lantern.sms.ACTION_SMS_DELIVERED"
        const val EXTRA_LOCAL_MSG_ID = "extra_local_msg_id"
        const val EXTRA_IS_LAST_PART = "extra_is_last_part"
        const val EXTRA_PART_INDEX = "extra_part_index"
        const val EXTRA_PART_COUNT = "extra_part_count"
        const val EXTRA_ATTEMPT_NUMBER = "extra_attempt_number"
    }
}
