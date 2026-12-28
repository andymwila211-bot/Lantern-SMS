package com.lantern.sms.receivers

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import com.lantern.sms.LanternApp
import com.lantern.sms.data.local.MessageStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val localMsgId = intent.getLongExtra(EXTRA_LOCAL_MSG_ID, -1L)
        if (localMsgId <= 0L) return

        val isLastPart = intent.getBooleanExtra(EXTRA_IS_LAST_PART, true)
        val pendingResult = goAsync()
        val app = context.applicationContext as LanternApp

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_SMS_SENT -> {
                        if (resultCode == Activity.RESULT_OK) {
                            if (isLastPart) {
                                app.database.messageDao().updateStatus(localMsgId, MessageStatus.SENT)
                            }
                        } else {
                            val err = when (resultCode) {
                                SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
                                SmsManager.RESULT_ERROR_RADIO_OFF -> "Radio is off / airplane mode"
                                SmsManager.RESULT_ERROR_NULL_PDU -> "Null PDU"
                                else -> "SMS send failed (code $resultCode)"
                            }
                            app.database.messageDao().updateStatus(localMsgId, MessageStatus.FAILED, err)
                        }
                    }

                    ACTION_SMS_DELIVERED -> {
                        if (resultCode == Activity.RESULT_OK && isLastPart) {
                            app.database.messageDao().updateStatus(localMsgId, MessageStatus.DELIVERED)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SMS_SENT = "com.lantern.sms.ACTION_SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.lantern.sms.ACTION_SMS_DELIVERED"
        const val EXTRA_LOCAL_MSG_ID = "extra_local_msg_id"
        const val EXTRA_IS_LAST_PART = "extra_is_last_part"
    }
}
