package com.lantern.sms.data.provider

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import com.lantern.sms.receivers.SmsStatusReceiver

class SmsProviderBridge(private val context: Context) {

    /** Snapshot the system's selected SMS subscription when a message is queued. */
    fun defaultSmsSubscriptionId(): Int? {
        val id = runCatching { SmsManager.getDefaultSmsSubscriptionId() }.getOrNull()
            ?: return null
        return id.takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }
    }

    /** Uses the captured subscription rather than silently following a later SIM-default change. */
    fun smsManager(subscriptionId: Int?): SmsManager {
        require(subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            "No default SMS SIM is selected. Choose a default SMS subscription in Android settings, then retry."
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requireNotNull(context.getSystemService(SmsManager::class.java)) {
                "Android SMS service is unavailable on this device."
            }.createForSubscriptionId(subscriptionId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        }
    }

    fun getOrCreateThreadId(address: String): Long {
        return runCatching {
            Telephony.Threads.getOrCreateThreadId(context, address)
        }.getOrElse {
            (address.hashCode().toLong() and 0x7FFFFFFFL) + 100_000L
        }
    }

    fun insertIncomingSms(
        address: String,
        body: String,
        timestampMs: Long,
        read: Boolean = false
    ): Long? {
        return runCatching {
            val existingId = findIncomingSmsProviderId(address, body, timestampMs)
            if (existingId != null) {
                existingId
            } else {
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
            }
        }.getOrNull()
    }

    private fun findIncomingSmsProviderId(address: String, body: String, timestampMs: Long): Long? {
        return runCatching {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms._ID),
                "${Telephony.Sms.ADDRESS} = ? AND ${Telephony.Sms.BODY} = ? AND ${Telephony.Sms.DATE} = ?",
                arrayOf(address, body, timestampMs.toString()),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else null
            }
        }.getOrNull()
    }

    private fun findOutgoingSmsProviderId(address: String, body: String, timestampMs: Long): Long? {
        return runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID),
                "${Telephony.Sms.ADDRESS} = ? AND ${Telephony.Sms.BODY} = ? AND ${Telephony.Sms.DATE} = ? AND ${Telephony.Sms.TYPE} IN (?, ?, ?)",
                arrayOf(
                    address, body, timestampMs.toString(),
                    Telephony.Sms.MESSAGE_TYPE_OUTBOX.toString(),
                    Telephony.Sms.MESSAGE_TYPE_SENT.toString(),
                    Telephony.Sms.MESSAGE_TYPE_FAILED.toString()
                ),
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
        }.getOrNull()
    }

    fun insertOutgoingSms(
        address: String,
        body: String,
        timestampMs: Long,
        type: Int = Telephony.Sms.MESSAGE_TYPE_OUTBOX
    ): Long? {
        return runCatching {
            findOutgoingSmsProviderId(address, body, timestampMs)?.let { return@runCatching it }
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMs)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, type)
            }
            val target = if (type == Telephony.Sms.MESSAGE_TYPE_OUTBOX) {
                Telephony.Sms.Outbox.CONTENT_URI
            } else {
                Telephony.Sms.Sent.CONTENT_URI
            }
            val uri: Uri? = context.contentResolver.insert(target, values)
            uri?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    /** Removes an OUTBOX mirror when Undo wins before SmsManager dispatch. */
    fun deleteOutgoingSmsRow(providerMessageId: Long?) {
        if (providerMessageId == null || providerMessageId <= 0L) return
        runCatching {
            context.contentResolver.delete(
                Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, providerMessageId.toString()),
                null,
                null
            )
        }.onFailure {
            android.util.Log.w("SmsProviderBridge", "Could not remove cancelled SMS provider row $providerMessageId", it)
        }
    }

    /** Updates the system-provider row after Android reports a terminal send result. */
    fun updateOutgoingSmsType(providerMessageId: Long?, type: Int) {
        if (providerMessageId == null || providerMessageId <= 0L) return
        runCatching {
            val values = ContentValues().apply { put(Telephony.Sms.TYPE, type) }
            context.contentResolver.update(
                Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, providerMessageId.toString()),
                values,
                null,
                null
            )
        }.onFailure {
            android.util.Log.w("SmsProviderBridge", "Could not reconcile SMS provider row $providerMessageId", it)
        }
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
    fun sendSms(
        address: String,
        body: String,
        localMessageId: Long,
        subscriptionId: Int? = null,
        attemptNumber: Int = 0
    ) {
        val manager = smsManager(subscriptionId)
        val parts = manager.divideMessage(body)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun requestCodeFor(msgId: Long, channel: Int, partIdx: Int, attempt: Int): Int {
            val mixed = (msgId * 1009L) + (channel * 503L) + partIdx.toLong() + (attempt.toLong() * 65_537L)
            return (mixed and 0x7FFFFFFFL).toInt()
        }

        if (parts.size <= 1) {
            val sentIntent = PendingIntent.getBroadcast(
                context,
                requestCodeFor(localMessageId, 1, 0, attemptNumber),
                Intent(context, SmsStatusReceiver::class.java).apply {
                    action = SmsStatusReceiver.ACTION_SMS_SENT
                    putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                    putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, true)
                    putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, 0)
                    putExtra(SmsStatusReceiver.EXTRA_PART_COUNT, 1)
                    putExtra(SmsStatusReceiver.EXTRA_ATTEMPT_NUMBER, attemptNumber)
                },
                flags
            )
            val deliveredIntent = PendingIntent.getBroadcast(
                context,
                requestCodeFor(localMessageId, 2, 0, attemptNumber),
                Intent(context, SmsStatusReceiver::class.java).apply {
                    action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                    putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                    putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, true)
                    putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, 0)
                    putExtra(SmsStatusReceiver.EXTRA_PART_COUNT, 1)
                    putExtra(SmsStatusReceiver.EXTRA_ATTEMPT_NUMBER, attemptNumber)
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
                        requestCodeFor(localMessageId, 1, idx, attemptNumber),
                        Intent(context, SmsStatusReceiver::class.java).apply {
                            action = SmsStatusReceiver.ACTION_SMS_SENT
                            putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                            putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, isLast)
                            putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, idx)
                            putExtra(SmsStatusReceiver.EXTRA_PART_COUNT, parts.size)
                            putExtra(SmsStatusReceiver.EXTRA_ATTEMPT_NUMBER, attemptNumber)
                        },
                        flags
                    )
                )
                deliveredIntents.add(
                    PendingIntent.getBroadcast(
                        context,
                        requestCodeFor(localMessageId, 2, idx, attemptNumber),
                        Intent(context, SmsStatusReceiver::class.java).apply {
                            action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                            putExtra(SmsStatusReceiver.EXTRA_LOCAL_MSG_ID, localMessageId)
                            putExtra(SmsStatusReceiver.EXTRA_IS_LAST_PART, isLast)
                            putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, idx)
                            putExtra(SmsStatusReceiver.EXTRA_PART_COUNT, parts.size)
                            putExtra(SmsStatusReceiver.EXTRA_ATTEMPT_NUMBER, attemptNumber)
                        },
                        flags
                    )
                )
            }
            manager.sendMultipartTextMessage(address, null, parts, sentIntents, deliveredIntents)
        }
    }
}
