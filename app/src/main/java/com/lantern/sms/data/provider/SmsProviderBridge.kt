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
            (address.hashCode().toLong() and 0x7FFF_FFFFL) + 100_000L
        }
    }

    fun insertIncomingSms(
        address: String,
        body: String,
        timestampMs: Long,
        read: Boolean = false
    ): Long? {
        if (address.isBlank()) return null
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
        if (address.isBlank()) return null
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

    fun sendSms(address: String, body: String, localMessageId: Long) {
        require(address.isNotBlank()) { "Recipient address must not be blank" }
        require(body.isNotEmpty()) { "Message body must not be empty" }

        val manager = smsManager()
        val parts = manager.divideMessage(body)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val baseId = (localMessageId and 0x000F_FFFFL).toInt()

        if (parts.size <= 1) {
            val sentIntent = statusPendingIntent(
                requestCode = (baseId shl 1) or 1,
                action = SmsStatusReceiver.ACTION_SMS_SENT,
                localMessageId = localMessageId,
                isLastPart = true,
                flags = flags
            )
            val deliveredIntent = statusPendingIntent(
                requestCode = (baseId shl 1),
                action = SmsStatusReceiver.ACTION_SMS_DELIVERED,
                localMessageId = localMessageId,
                isLastPart = true,
                flags = flags
            )
            manager.sendTextMessage(address, null, body, sentIntent, deliveredIntent)
        } else {
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            val deliveredIntents = ArrayList<PendingIntent>(parts.size)
            for (idx in parts.indices) {
                val isLast = idx == parts.lastIndex
                val partCode = (baseId * 1024) + (idx and 0x1FF)
                sentIntents.add(
                    statusPendingIntent(
                        requestCode = partCode,
                        action = SmsStatusReceiver.ACTION_SMS_SENT,
                        localMessageId = localMessageId,
                        isLastPart = isLast,
                        flags = flags
                    )
                )
                deliveredIntents.add(
                    statusPendingIntent(
                        requestCode = partCode + 512,
                        action = SmsStatusReceiver.ACTION_SMS_DELIVERED,
                        localMessageId = localMessageId,
                        isLastPart = isLast,
                        flags = flags
                    )
                )
            }
            manager.sendMultipartTextMessage(address, null, parts, sentIntents, deliveredIntents)
        }
    }

    private fun statusPendingIntent(
        requestCode: Int,
        action: String,
        localMessageId: Long,
        isLastPart: Boolean,
        flags: Int
    ): PendingIntent {
        val intent = Intent(context, SmsStatusReceiver::class.java).apply {
            this.action = action
            putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
            putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, isLastPart)
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }
}
