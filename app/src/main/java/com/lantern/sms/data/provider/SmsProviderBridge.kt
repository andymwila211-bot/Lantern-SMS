package com.lantern.sms.data.provider

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import com.lantern.sms.receivers.SmsStatusReceiver

class SmsProviderBridge(private val context: Context) {

    fun smsManager(): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
    }

    fun getOrCreateThreadId(address: String): Long {
        return runCatching {
            Telephony.Threads.getOrCreateThreadId(context, address)
        }.getOrElse {
            kotlin.math.abs(address.hashCode().toLong()) + 100_000L
        }
    }

    fun insertIncomingSms(
        address: String,
        body: String,
        timestampMs: Long,
        read: Boolean = false
    ): Long? {
        return runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMs)
                put(Telephony.Sms.READ, if (read) 1 else 0)
                put(Telephony.Sms.SEEN, if (read) 1 else 0)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            }
            val uri: Uri? = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            uri?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    fun insertOutgoingSms(
        address: String,
        body: String,
        timestampMs: Long,
        type: Int = Telephony.Sms.MESSAGE_TYPE_SENT
    ): Long? {
        return runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMs)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, type)
            }
            val uri: Uri? = context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)
            uri?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    fun markThreadReadInProvider(threadId: Long) {
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            context.contentResolver.update(
                Telephony.Sms.Inbox.CONTENT_URI,
                values,
                "${Telephony.Sms.THREAD_ID} = ? AND ${Telephony.Sms.READ} = 0",
                arrayOf(threadId.toString())
            )
        }
    }

    /**
     * Sends single or multipart SMS through SmsManager with PendingIntents tracking
     * both SENT and DELIVERED status for every part.
     */
    fun sendSms(address: String, body: String, localMessageId: Long) {
        val manager = smsManager()
        val parts = manager.divideMessage(body)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        if (parts.size <= 1) {
            val sentIntent = PendingIntent.getBroadcast(
                context,
                (localMessageId.toInt() * 31) + 1,
                Intent(context, SmsStatusReceiver::class.java).apply {
                    action = SmsStatusReceiver.ACTION_SMS_SENT
                    putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                },
                flags
            )
            val deliveredIntent = PendingIntent.getBroadcast(
                context,
                (localMessageId.toInt() * 31) + 2,
                Intent(context, SmsStatusReceiver.ACTION_SMS_DELIVERED).apply {
                    action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                    putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                },
                flags
            )
            manager.sendTextMessage(address, null, body, sentIntent, deliveredIntent)
        } else {
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            val deliveredIntents = ArrayList<PendingIntent>(parts.size)
            for (idx in parts.indices) {
                val isLast = idx == parts.lastIndex
                sentIntents.add(
                    PendingIntent.getBroadcast(
                        context,
                        (localMessageId.toInt() * 100) + idx + 1,
                        Intent(context, SmsStatusReceiver::class.java).apply {
                            action = SmsStatusReceiver.ACTION_SMS_SENT
                            putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                            putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, isLast)
                        },
                        flags
                    )
                )
                deliveredIntents.add(
                    PendingIntent.getBroadcast(
                        context,
                        (localMessageId.toInt() * 100) + 50 + idx + 1,
                        Intent(context, SmsStatusReceiver.ACTION_SMS_DELIVERED).apply {
                            action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                            putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                            putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, isLast)
                        },
                        flags
                    )
                )
            }
            manager.sendMultipartTextMessage(address, null, parts, sentIntents, deliveredIntents)
        }
    }
}
