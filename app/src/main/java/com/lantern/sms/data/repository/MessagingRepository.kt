package com.lantern.sms.data.repository

import android.content.Context
import android.net.Uri
import android.provider.Telephony
import androidx.room.withTransaction
import androidx.core.content.FileProvider
import java.io.File
import com.lantern.sms.audio.LanternFeedback
import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.local.AppPreferences
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.LanternDatabase
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.data.local.MessageStatus
import com.lantern.sms.data.mms.MmsManager
import com.lantern.sms.data.provider.ContactResolver
import com.lantern.sms.data.provider.SmsProviderBridge
import com.lantern.sms.domain.AutoReplyRules
import com.lantern.sms.domain.PhoneNormalizer
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.work.AutoReplyScheduler
import com.lantern.sms.work.NotificationHelper
import com.lantern.sms.work.SmsDispatchScheduler
import com.lantern.sms.work.MmsDispatchScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MessagingRepository(
    private val context: Context,
    private val db: LanternDatabase,
    private val preferences: AppPreferences,
    private val smsBridge: SmsProviderBridge,
    private val mmsManager: MmsManager,
    private val contacts: ContactResolver,
    private val feedback: LanternFeedback
) {

    private fun incomingSmsDedupeKey(normalizedAddress: String, body: String, timestampMs: Long): String {
        val bytes = "$normalizedAddress\u0000$body\u0000$timestampMs".toByteArray(Charsets.UTF_8)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return "sms:" + digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun handleIncomingSms(
        address: String,
        body: String,
        timestampMs: Long
    ): Long = withContext(Dispatchers.IO) {
        val providerThreadId = smsBridge.getOrCreateThreadId(address)
        val normalized = PhoneNormalizer.normalize(address)
        val displayName = contacts.resolveName(address)

        // Message insertion and conversation counters move together. A crash cannot
        // leave a locally stored SMS without its matching unread/snippet update.
        val persisted = db.withTransaction {
            val existing = db.conversationDao().getByNormalizedAddress(normalized)
                ?: db.conversationDao().getById(providerThreadId)
            val threadId = existing?.threadId ?: providerThreadId
            val localId = db.messageDao().insertIncomingSmsIfAbsent(
                MessageEntity(
                    providerMessageId = null,
                    threadId = threadId,
                    address = address,
                    body = body,
                    timestampMs = timestampMs,
                    isIncoming = true,
                    isRead = false,
                    status = MessageStatus.RECEIVED,
                    source = MessageSource.MANUAL,
                    isMms = false,
                    dedupeKey = incomingSmsDedupeKey(normalized, body, timestampMs)
                )
            ).takeIf { it > 0L } ?: return@withTransaction null

            val unansweredSince = if (existing?.lastMessageIsIncoming == true && existing.unansweredSinceMs != null) {
                existing.unansweredSinceMs
            } else timestampMs

            val updated = (existing ?: ConversationEntity(
                threadId = threadId,
                address = address,
                normalizedAddress = normalized,
                displayName = displayName,
                snippet = body.take(120),
                lastTimestampMs = timestampMs
            )).copy(
                address = address,
                displayName = displayName,
                snippet = body.take(120),
                lastTimestampMs = timestampMs,
                unreadCount = (existing?.unreadCount ?: 0) + 1,
                lastMessageIsIncoming = true,
                unansweredSinceMs = unansweredSince
            )
            db.conversationDao().upsert(updated)
            localId to updated
        }
        if (persisted == null) {
            return@withContext db.conversationDao().getByNormalizedAddress(normalized)?.threadId ?: providerThreadId
        }
        val (localMessageId, updatedConv) = persisted

        // Provider mirroring is best-effort and idempotent by the exact message timestamp.
        smsBridge.insertIncomingSms(address, body, timestampMs, read = false)?.let { providerId ->
            db.messageDao().updateProviderMessageId(localMessageId, providerId)
        }

        val prefs = preferences.state.value
        val allowList = db.allowListDao().getAll()
        val eligible = AutoReplyRules.evaluateEligibility(
            masterEnabled = prefs.masterAutoReplyEnabled,
            address = address,
            conversation = updatedConv,
            allowList = allowList,
            delayMinutes = prefs.autoReplyDelayMinutes
        )

        val workId = if (eligible.eligible) {
            AutoReplyScheduler.scheduleIfNotPending(
                context = context,
                threadId = updatedConv.threadId,
                delayMinutes = prefs.autoReplyDelayMinutes
            )
        } else {
            updatedConv.pendingAutoReplyWorkId
        }

        db.conversationDao().upsert(updatedConv.copy(pendingAutoReplyWorkId = workId))

        val lampColor = updatedConv.customLampColor ?: LanternNative.hashLampColor(updatedConv.displayName)
        feedback.playIncomingChime(lampColor)
        NotificationHelper.showIncomingMessage(
            context = context,
            threadId = updatedConv.threadId,
            contactName = displayName,
            address = address,
            body = body
        )
        updatedConv.threadId
    }

    suspend fun handleIncomingMms(
        address: String,
        body: String,
        attachmentPath: String?,
        mimeType: String?,
        timestampMs: Long,
        dedupeKey: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val cleanAddress = address.trim()
        if (cleanAddress.isEmpty()) return@withContext -1L
        val providerThreadId = smsBridge.getOrCreateThreadId(cleanAddress)
        val normalized = PhoneNormalizer.normalize(cleanAddress)
        val displayName = contacts.resolveName(cleanAddress)
        val snippetText = body.ifBlank { if (attachmentPath != null) "[Photo attachment]" else "[MMS]" }
        val existing = db.conversationDao().getByNormalizedAddress(normalized)
            ?: db.conversationDao().getById(providerThreadId)
        val threadId = existing?.threadId ?: providerThreadId

        val conv = (existing ?: ConversationEntity(
            threadId = threadId,
            address = address,
            normalizedAddress = normalized,
            displayName = displayName,
            snippet = snippetText.take(120),
            lastTimestampMs = timestampMs
        )).copy(
            displayName = displayName,
            snippet = snippetText.take(120),
            lastTimestampMs = timestampMs,
            unreadCount = (existing?.unreadCount ?: 0) + 1,
            lastMessageIsIncoming = true,
            unansweredSinceMs = if (existing?.lastMessageIsIncoming == true) existing.unansweredSinceMs ?: timestampMs else timestampMs
        )
        val insertedId = db.withTransaction {
            val id = db.messageDao().insertIncomingMmsIfAbsent(
                MessageEntity(
                    providerMessageId = null,
                    threadId = threadId,
                    address = cleanAddress,
                    body = snippetText,
                    timestampMs = timestampMs,
                    isIncoming = true,
                    isRead = false,
                    status = MessageStatus.RECEIVED,
                    source = MessageSource.MANUAL,
                    isMms = true,
                    attachmentUri = attachmentPath,
                    attachmentMimeType = mimeType,
                    dedupeKey = dedupeKey ?: "mms:${PhoneNormalizer.normalize(cleanAddress)}:$timestampMs:${snippetText.hashCode()}"
                )
            )
            if (id != -1L) db.conversationDao().upsert(conv)
            id
        }
        if (insertedId == -1L) return@withContext threadId

        val lampColor = conv.customLampColor ?: LanternNative.hashLampColor(conv.displayName)
        feedback.playIncomingChime(lampColor)
        NotificationHelper.showIncomingMessage(context, conv.threadId, displayName, address, snippetText)
        conv.threadId
    }

    suspend fun sendSms(
        address: String,
        body: String,
        source: Int = MessageSource.MANUAL,
        cancelPendingAutoReply: Boolean = true
    ): Result<Long> = withContext(Dispatchers.IO) {
        val cleanAddress = address.trim()
        val cleanBody = body.trim()
        if (cleanAddress.isEmpty() || cleanBody.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Recipient and message cannot be empty."))
        }

        val now = System.currentTimeMillis()
        val normalized = PhoneNormalizer.normalize(cleanAddress)
        val existing = db.conversationDao().getByNormalizedAddress(normalized)
        val threadId = existing?.threadId ?: smsBridge.getOrCreateThreadId(cleanAddress)
        val displayName = existing?.displayName ?: contacts.resolveName(cleanAddress)

        // Owner/assistant replies cancel a pending timer. The auto-reply worker itself
        // must not cancel its currently-running WorkRequest while queueing its own SMS.
        if (cancelPendingAutoReply) AutoReplyScheduler.cancel(context, threadId)

        val localId = db.withTransaction {
            val insertedId = db.messageDao().insert(
                MessageEntity(
                    providerMessageId = null,
                    threadId = threadId,
                    address = cleanAddress,
                    body = cleanBody,
                    timestampMs = now,
                    isIncoming = false,
                    isRead = true,
                    status = MessageStatus.SENDING,
                    source = source,
                    isMms = false,
                    smsSubscriptionId = smsBridge.defaultSmsSubscriptionId()
                )
            )
            db.conversationDao().upsert(
                (existing ?: ConversationEntity(
                    threadId = threadId,
                    address = cleanAddress,
                    normalizedAddress = normalized,
                    displayName = displayName,
                    snippet = cleanBody.take(120),
                    lastTimestampMs = now
                )).copy(
                    snippet = cleanBody.take(120),
                    lastTimestampMs = now,
                    unreadCount = 0,
                    lastMessageIsIncoming = false,
                    unansweredSinceMs = null,
                    pendingAutoReplyWorkId = null
                )
            )
            insertedId
        }

        // Local outbox first: a crash cannot leave a provider OUTBOX row with no
        // corresponding encrypted local message. Provider mirroring is best-effort.
        val providerId = smsBridge.insertOutgoingSms(cleanAddress, cleanBody, now)
        db.messageDao().updateProviderMessageId(localId, providerId)

        // Persist the outbox row before scheduling. The worker's atomic claim is the
        // boundary after which Undo can no longer promise cancellation.
        try {
            SmsDispatchScheduler.enqueue(context, localId)
        } catch (error: Exception) {
            db.messageDao().updateStatus(localId, MessageStatus.FAILED, error.message ?: "Could not schedule SMS dispatch")
            smsBridge.updateOutgoingSmsType(providerId, Telephony.Sms.MESSAGE_TYPE_FAILED)
            return@withContext Result.failure(error)
        }
        feedback.hapticSend()
        Result.success(threadId)
    }

    suspend fun sendMms(
        address: String,
        text: String?,
        attachmentUri: Uri
    ): Result<Long> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cleanAddress = address.trim()
        if (cleanAddress.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Recipient cannot be empty."))
        val normalized = PhoneNormalizer.normalize(cleanAddress)
        val existing = db.conversationDao().getByNormalizedAddress(normalized)
        val threadId = existing?.threadId ?: smsBridge.getOrCreateThreadId(cleanAddress)
        val displayName = existing?.displayName ?: contacts.resolveName(cleanAddress)
        val snippetText = text?.trim()?.takeIf { it.isNotEmpty() } ?: "[Photo attachment]"

        // ACTION_GET_CONTENT grants are temporary. Copy into app-private storage before
        // returning from the picker so a later retry/recovery never depends on that grant.
        val durableAttachment = runCatching {
            val directory = File(context.filesDir, "mms_media").apply { mkdirs() }
            val mime = context.contentResolver.getType(attachmentUri) ?: "application/octet-stream"
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
            val target = File(directory, "out_${now}_${java.util.UUID.randomUUID()}.$extension")
            context.contentResolver.openInputStream(attachmentUri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Cannot read selected attachment.")
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrElse { return@withContext Result.failure(it) }

        AutoReplyScheduler.cancel(context, threadId)

        val localId = db.messageDao().insert(
            MessageEntity(
                providerMessageId = null,
                threadId = threadId,
                address = cleanAddress,
                body = snippetText,
                timestampMs = now,
                isIncoming = false,
                isRead = true,
                status = MessageStatus.SENDING,
                source = MessageSource.MANUAL,
                isMms = true,
                attachmentUri = durableAttachment.toString(),
                attachmentMimeType = context.contentResolver.getType(durableAttachment) ?: "application/octet-stream",
                smsSubscriptionId = smsBridge.defaultSmsSubscriptionId(),
                dispatchState = 0,
                dispatchAttemptAtMs = null
            )
        )

        try {
            MmsDispatchScheduler.enqueue(context, localId)
        } catch (error: Exception) {
            db.messageDao().updateStatus(localId, MessageStatus.FAILED, error.message ?: "Could not schedule MMS dispatch")
            return@withContext Result.failure(error)
        }

        db.conversationDao().upsert(
            (existing ?: ConversationEntity(
                threadId = threadId,
                address = address,
                normalizedAddress = normalized,
                displayName = displayName,
                snippet = snippetText.take(120),
                lastTimestampMs = now
            )).copy(
                snippet = snippetText.take(120),
                lastTimestampMs = now,
                unreadCount = 0,
                lastMessageIsIncoming = false,
                unansweredSinceMs = null,
                pendingAutoReplyWorkId = null
            )
        )
        feedback.hapticSend()
        Result.success(threadId)
    }

    suspend fun markConversationRead(threadId: Long) = withContext(Dispatchers.IO) {
        db.messageDao().markThreadRead(threadId)
        db.conversationDao().clearUnread(threadId)
        smsBridge.markThreadReadInProvider(threadId)
    }

    suspend fun addToAllowList(name: String, number: String, groupName: String? = null) =
        withContext(Dispatchers.IO) {
            val normalized = PhoneNormalizer.normalize(number)
            val resolvedName = name.trim().ifEmpty { contacts.resolveName(number) }
            db.allowListDao().upsert(
                AllowListEntity(
                    rawNumber = number.trim(),
                    normalizedNumber = normalized,
                    displayName = resolvedName,
                    enabled = true,
                    groupName = groupName?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }

    suspend fun removeFromAllowListByQuery(query: String): Boolean = withContext(Dispatchers.IO) {
        val norm = PhoneNormalizer.normalize(query)
        val all = db.allowListDao().getAll()
        val match = all.firstOrNull {
            it.normalizedNumber == norm ||
                PhoneNormalizer.matches(it.normalizedNumber, query) ||
                it.displayName.equals(query.trim(), ignoreCase = true)
        } ?: return@withContext false
        db.allowListDao().delete(match)
        true
    }

    suspend fun findConversationByContactQuery(query: String): ConversationEntity? =
        findConversationMatchesByContactQuery(query).singleOrNull()

    suspend fun findConversationMatchesByContactQuery(query: String): List<ConversationEntity> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext emptyList()
            val all = db.conversationDao().getAll()
            val exactNames = all.filter { it.displayName.equals(q, ignoreCase = true) }
            if (exactNames.isNotEmpty()) return@withContext exactNames
            val exactNumbers = all.filter { PhoneNormalizer.matches(it.address, q) }
            if (exactNumbers.isNotEmpty()) return@withContext exactNumbers
            all.filter { it.displayName.contains(q, ignoreCase = true) }
        }
}
