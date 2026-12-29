package com.lantern.sms.data.provider

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.LanternDatabase
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.data.local.MessageStatus
import com.lantern.sms.domain.PhoneNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Imports existing SMS and basic MMS message records from the Android system provider
 * into Room on first run, keeping batch sizes bounded for a 2 GB RAM tablet.
 */
class SmsHistoryImporter(
    private val context: Context,
    private val db: LanternDatabase,
    private val contacts: ContactResolver
) {
    private val importLock = Mutex()

    suspend fun removeDuplicates(): Int = importLock.withLock { db.messageDao().deleteDuplicateImports() }

    suspend fun importIfPermitted(maxMessages: Int = 1500): Int = importLock.withLock { importLocked(maxMessages) }

    private suspend fun importLocked(maxMessages: Int): Int = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext 0
        }

        val conversations = HashMap<Long, ConversationEntity>()
        val batch = ArrayList<MessageEntity>(200)
        var importedCount = 0

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE
        )

        runCatching {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
                val threadIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID)
                val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                val readIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.READ)
                val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)

                while (cursor.moveToNext() && importedCount < maxMessages) {
                    val providerId = cursor.getLong(idIdx)
                    if (db.messageDao().findByProviderId(providerId, isMms = false) != null) continue

                    val address = cursor.getString(addrIdx)?.trim().orEmpty()
                    if (address.isEmpty()) continue
                    val body = cursor.getString(bodyIdx).orEmpty()
                    val dateMs = cursor.getLong(dateIdx)
                    val read = cursor.getInt(readIdx) == 1
                    val type = cursor.getInt(typeIdx)
                    val isIncoming = type == Telephony.Sms.MESSAGE_TYPE_INBOX
                    val threadId = cursor.getLong(threadIdx).takeIf { it > 0L }
                        ?: kotlin.math.abs(address.hashCode().toLong()) + 100_000L

                    val normalized = PhoneNormalizer.normalize(address)
                    val displayName = contacts.resolveName(address)

                    batch.add(
                        MessageEntity(
                            providerMessageId = providerId,
                            threadId = threadId,
                            address = address,
                            body = body,
                            timestampMs = dateMs,
                            isIncoming = isIncoming,
                            isRead = read,
                            status = if (isIncoming) MessageStatus.RECEIVED else MessageStatus.SENT,
                            source = MessageSource.MANUAL,
                            isMms = false
                        )
                    )
                    importedCount++

                    val existingConv = conversations[threadId]
                    val unreadAdd = if (isIncoming && !read) 1 else 0
                    if (existingConv == null) {
                        conversations[threadId] = ConversationEntity(
                            threadId = threadId,
                            address = address,
                            normalizedAddress = normalized,
                            displayName = displayName,
                            snippet = body.take(120),
                            lastTimestampMs = dateMs,
                            unreadCount = unreadAdd,
                            lastMessageIsIncoming = isIncoming,
                            unansweredSinceMs = if (isIncoming && !read) dateMs else null
                        )
                    } else {
                        val updatedUnread = existingConv.unreadCount + unreadAdd
                        val updatedUnanswered = if (existingConv.lastMessageIsIncoming && isIncoming && !read) {
                            minOf(existingConv.unansweredSinceMs ?: dateMs, dateMs)
                        } else {
                            existingConv.unansweredSinceMs
                        }
                        conversations[threadId] = existingConv.copy(
                            unreadCount = updatedUnread,
                            unansweredSinceMs = updatedUnanswered
                        )
                    }

                    if (batch.size >= 200) {
                        db.messageDao().insertAll(batch)
                        batch.clear()
                    }
                }
            }
        }

        if (batch.isNotEmpty()) {
            db.messageDao().insertAll(batch)
            batch.clear()
        }

        // Also import recent MMS text summaries/metadata from system provider
        importRecentMmsSummaries(conversations, limit = 100)

        if (conversations.isNotEmpty()) {
            for (conv in conversations.values) {
                val old = db.conversationDao().getByNormalizedAddress(conv.normalizedAddress)
                if (old == null) {
                    db.conversationDao().upsert(conv)
                } else if (conv.lastTimestampMs > old.lastTimestampMs) {
                    db.conversationDao().upsert(
                        old.copy(
                            snippet = conv.snippet,
                            lastTimestampMs = conv.lastTimestampMs,
                            displayName = conv.displayName
                        )
                    )
                }
            }
        }

        importedCount
    }

    private suspend fun importRecentMmsSummaries(
        conversations: HashMap<Long, ConversationEntity>,
        limit: Int
    ) {
        val mmsUri = Uri.parse("content://mms")
        runCatching {
            context.contentResolver.query(
                mmsUri,
                arrayOf("_id", "thread_id", "date", "msg_box", "read"),
                null,
                null,
                "date DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex("_id")
                val tidIdx = cursor.getColumnIndex("thread_id")
                val dateIdx = cursor.getColumnIndex("date")
                val boxIdx = cursor.getColumnIndex("msg_box")
                val readIdx = cursor.getColumnIndex("read")
                var count = 0
                while (cursor.moveToNext() && count < limit) {
                    if (idIdx < 0 || tidIdx < 0 || dateIdx < 0) break
                    val mmsId = cursor.getLong(idIdx)
                    if (db.messageDao().findByProviderId(mmsId, isMms = true) != null) continue
                    val tid = cursor.getLong(tidIdx)
                    val dateSec = cursor.getLong(dateIdx)
                    val dateMs = if (dateSec < 10_000_000_000L) dateSec * 1000L else dateSec
                    val isIncoming = if (boxIdx >= 0) cursor.getInt(boxIdx) == 1 else true
                    val isRead = if (readIdx >= 0) cursor.getInt(readIdx) == 1 else true
                    val addr = queryMmsAddress(mmsId) ?: continue
                    val bodyText = queryMmsText(mmsId).ifBlank { "[MMS attachment]" }

                    db.messageDao().insert(
                        MessageEntity(
                            providerMessageId = mmsId,
                            threadId = tid,
                            address = addr,
                            body = bodyText,
                            timestampMs = dateMs,
                            isIncoming = isIncoming,
                            isRead = isRead,
                            status = if (isIncoming) MessageStatus.RECEIVED else MessageStatus.SENT,
                            isMms = true
                        )
                    )
                    if (!conversations.containsKey(tid)) {
                        conversations[tid] = ConversationEntity(
                            threadId = tid,
                            address = addr,
                            normalizedAddress = PhoneNormalizer.normalize(addr),
                            displayName = contacts.resolveName(addr),
                            snippet = bodyText.take(120),
                            lastTimestampMs = dateMs,
                            unreadCount = if (isIncoming && !isRead) 1 else 0,
                            lastMessageIsIncoming = isIncoming
                        )
                    }
                    count++
                }
            }
        }
    }

    private fun queryMmsAddress(mmsId: Long): String? {
        return runCatching {
            context.contentResolver.query(
                Uri.parse("content://mms/$mmsId/addr"),
                arrayOf("address", "type"),
                null,
                null,
                null
            )?.use { c ->
                var fallback: String? = null
                while (c.moveToNext()) {
                    val addr = c.getString(0)?.trim()
                    val type = c.getInt(1)
                    if (!addr.isNullOrBlank() && addr != "insert-address-token") {
                        if (type == 137) return@use addr // FROM
                        if (fallback == null) fallback = addr
                    }
                }
                fallback
            }
        }.getOrNull()
    }

    private fun queryMmsText(mmsId: Long): String {
        return runCatching {
            context.contentResolver.query(
                Uri.parse("content://mms/part"),
                arrayOf("ct", "text"),
                "mid = ?",
                arrayOf(mmsId.toString()),
                null
            )?.use { c ->
                val sb = StringBuilder()
                while (c.moveToNext()) {
                    val ct = c.getString(0).orEmpty()
                    if (ct == "text/plain") {
                        val txt = c.getString(1).orEmpty()
                        if (txt.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append(' ')
                            sb.append(txt)
                        }
                    }
                }
                sb.toString().trim()
            }
        }.getOrNull().orEmpty()
    }
}
