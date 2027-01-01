package com.lantern.sms.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY lastTimestampMs DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY lastTimestampMs DESC")
    suspend fun getAll(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE threadId = :threadId LIMIT 1")
    fun observeById(threadId: Long): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE threadId = :threadId LIMIT 1")
    suspend fun getById(threadId: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE normalizedAddress = :normalized LIMIT 1")
    suspend fun getByNormalizedAddress(normalized: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(conversations: List<ConversationEntity>)

    @Query("UPDATE conversations SET unreadCount = 0 WHERE threadId = :threadId")
    suspend fun clearUnread(threadId: Long)

    @Query("UPDATE conversations SET autoReplyPaused = :paused WHERE threadId = :threadId")
    suspend fun setPaused(threadId: Long, paused: Boolean)

    @Query("UPDATE conversations SET pendingAutoReplyWorkId = :workId WHERE threadId = :threadId")
    suspend fun setPendingWorkId(threadId: Long, workId: String?)

    @Query("UPDATE conversations SET unansweredSinceMs = :sinceMs WHERE threadId = :threadId")
    suspend fun setUnansweredSince(threadId: Long, sinceMs: Long?)

    @Query("UPDATE conversations SET lastAutoReplySentAtMs = :ts, lastAiFlickerMs = :ts WHERE threadId = :threadId")
    suspend fun markAutoReplySent(threadId: Long, ts: Long)

    @Query("UPDATE conversations SET customLampColor = :color WHERE threadId = :threadId")
    suspend fun setLampColor(threadId: Long, color: Int?)

    @Query("UPDATE conversations SET groupName = :groupName WHERE threadId = :threadId")
    suspend fun setGroupName(threadId: Long, groupName: String?)

    @Query("UPDATE conversations SET assistantCanSendWithoutAsking = :allowed WHERE threadId = :threadId")
    suspend fun setAssistantTrusted(threadId: Long, allowed: Boolean)

    @Query("SELECT * FROM conversations WHERE unansweredSinceMs IS NOT NULL AND pendingAutoReplyWorkId IS NOT NULL")
    suspend fun getPendingAutoReplies(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE unansweredSinceMs IS NOT NULL AND lastMessageIsIncoming = 1")
    suspend fun getUnansweredConversations(): List<ConversationEntity>

    @Query("SELECT COALESCE(MAX(threadId), 1000) + 1 FROM conversations")
    suspend fun nextSyntheticThreadId(): Long
}

@Dao
interface MessageDao {
    @Query("SELECT DISTINCT threadId FROM messages WHERE isIncoming = 0")
    fun observeThreadIdsOwnerWroteIn(): Flow<List<Long>>

    @Query("SELECT DISTINCT threadId FROM messages WHERE isIncoming = 0")
    suspend fun getThreadIdsOwnerWroteIn(): List<Long>

    @Query("SELECT * FROM (SELECT * FROM messages WHERE threadId = :threadId ORDER BY timestampMs DESC LIMIT 300) ORDER BY timestampMs ASC")
    fun observeThread(threadId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE threadId = :threadId AND (timestampMs < :beforeTimestamp OR (timestampMs = :beforeTimestamp AND id < :beforeId)) ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getOlderPage(threadId: Long, beforeTimestamp: Long, beforeId: Long, limit: Int = 100): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE threadId = :threadId ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecentInThread(threadId: Long, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecentAll(limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE isIncoming = 1 AND isRead = 0 ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getUnreadIncoming(limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE isIncoming = 1 AND isMms = 0 AND providerMessageId IS NULL ORDER BY timestampMs ASC")
    suspend fun getIncomingSmsMissingProviderIds(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE providerMessageId = :providerId AND isMms = :isMms LIMIT 1")
    suspend fun findByProviderId(providerId: Long, isMms: Boolean): MessageEntity?

    /** Unique dedupeKey index is the concurrency boundary; no check-then-insert race. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIncomingSmsIfAbsent(message: MessageEntity): Long {
        return insert(message)
    }

    @Query("UPDATE messages SET providerMessageId = :providerId WHERE id = :localId")
    suspend fun updateProviderMessageId(localId: Long, providerId: Long?)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIncomingMmsIfAbsent(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<MessageEntity>)

    @Query("UPDATE messages SET status = :status, errorDetail = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: Int, error: String? = null)

    @Query("UPDATE messages SET status = 1, errorDetail = NULL, dispatchState = 0, dispatchAttemptAtMs = NULL, retryNotBeforeMs = NULL WHERE id = :id AND status = 4 AND (retryNotBeforeMs IS NULL OR retryNotBeforeMs <= :nowMs)")
    suspend fun claimFailedMessageForRetry(id: Long, nowMs: Long): Int

    @Query("UPDATE messages SET status = 4, errorDetail = :error, retryNotBeforeMs = :retryAtMs WHERE id = :id AND status = 1")
    suspend fun markRateLimitedFailure(id: Long, error: String, retryAtMs: Long): Int

    /** Atomically wins the pre-dispatch race against Undo. */
    @Query("UPDATE messages SET dispatchState = 1, dispatchAttemptAtMs = :now, dispatchAttemptNumber = dispatchAttemptNumber + 1 WHERE id = :id AND dispatchState = 0 AND status = 1")
    suspend fun claimQueuedDispatch(id: Long, now: Long): Int

    @Query("UPDATE messages SET dispatchState = 2 WHERE id = :id AND dispatchState = 1")
    suspend fun markDispatchAccepted(id: Long): Int

    @Query("UPDATE messages SET dispatchState = 4, errorDetail = :error WHERE id = :id AND dispatchState = 1 AND status = 1")
    suspend fun markDispatchUncertain(id: Long, error: String): Int

    /** A multipart send with at least one accepted part has an ambiguous overall outcome. */
    @Query("UPDATE messages SET dispatchState = 4, errorDetail = :error WHERE id = :id AND status = 1 AND dispatchState IN (1, 2)")
    suspend fun markPartiallySentUncertain(id: Long, error: String): Int

    /** Undo succeeds only before the worker claims dispatch. */
    @Query("UPDATE messages SET dispatchState = 3, status = 5, errorDetail = 'Cancelled before carrier dispatch' WHERE id = :id AND dispatchState = 0 AND status = 1")
    suspend fun cancelQueuedDispatch(id: Long): Int

    @Query("UPDATE messages SET dispatchState = 4, errorDetail = 'SMS callback missing or dispatch interrupted; carrier acceptance is unknown. Check the conversation before retrying.' WHERE dispatchState IN (1, 2) AND status = 1 AND dispatchAttemptAtMs < :cutoffMs")
    suspend fun markOldInterruptedDispatchesUncertain(cutoffMs: Long): Int

    @Query("SELECT * FROM messages WHERE isIncoming = 0 AND isMms = 0 AND status = 1 AND dispatchState = 0 ORDER BY timestampMs ASC")
    suspend fun getQueuedSmsForRecovery(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE isIncoming = 0 AND isMms = 1 AND status = 1 AND dispatchState = 0 ORDER BY timestampMs ASC")
    suspend fun getQueuedMmsForRecovery(): List<MessageEntity>

    @Query("UPDATE messages SET dispatchState = 1, dispatchAttemptAtMs = :now, dispatchAttemptNumber = dispatchAttemptNumber + 1 WHERE id = :id AND isMms = 1 AND dispatchState = 0 AND status = 1")
    suspend fun claimQueuedMmsDispatch(id: Long, now: Long): Int

    @Query("UPDATE messages SET status = 1, dispatchState = 0, dispatchAttemptAtMs = NULL, errorDetail = NULL WHERE id = :id AND isMms = 1 AND status = 4 AND dispatchState IN (0, 3)")
    suspend fun claimFailedMmsForRetry(id: Long): Int

    @Query("UPDATE messages SET dispatchState = 3, status = 5, errorDetail = 'Cancelled before MMS carrier dispatch' WHERE id = :id AND isMms = 1 AND dispatchState = 0 AND status = 1")
    suspend fun cancelQueuedMmsDispatch(id: Long): Int

    // Atomic status transitions prevent late/out-of-order callbacks from downgrading a terminal state.
    @Query("UPDATE messages SET status = 2, errorDetail = NULL WHERE id = :id AND status = 1")
    suspend fun markSentIfSending(id: Long): Int

    @Query("UPDATE messages SET status = 3, errorDetail = NULL WHERE id = :id AND status IN (1, 2)")
    suspend fun markDeliveredUnlessFailed(id: Long): Int

    @Query("UPDATE messages SET status = 4, errorDetail = :error WHERE id = :id AND status NOT IN (3, 5, 6)")
    suspend fun markFailedUnlessDelivered(id: Long, error: String): Int

    @Query("UPDATE messages SET status = 4, dispatchState = 0, errorDetail = :error WHERE id = :id AND isMms = 1 AND status NOT IN (3, 5, 6)")
    suspend fun markMmsFailedForRetry(id: Long, error: String): Int

    @Query("SELECT * FROM messages WHERE isIncoming = 0 AND isMms = 0 AND providerMessageId IS NULL AND status IN (1, 2, 3, 4, 6) ORDER BY timestampMs ASC LIMIT 200")
    suspend fun getOutgoingSmsMissingProviderIds(): List<MessageEntity>

    @Query("UPDATE messages SET status = 6, errorDetail = :error WHERE id = :id AND status IN (1, 2)")
    suspend fun markDeliveryFailedUnlessDelivered(id: Long, error: String): Int

    @Query("UPDATE messages SET isRead = 1 WHERE threadId = :threadId AND isRead = 0")
    suspend fun markThreadRead(threadId: Long)

    @Query(
        "DELETE FROM messages WHERE providerMessageId IS NOT NULL AND id NOT IN " +
            "(SELECT MIN(id) FROM messages WHERE providerMessageId IS NOT NULL " +
            "GROUP BY providerMessageId, isMms)"
    )
    suspend fun deleteDuplicateImports(): Int

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun countAll(): Int
}

@Dao
interface ConversationDraftDao {
    @Query("SELECT * FROM conversation_drafts")
    fun observeAll(): Flow<List<ConversationDraftEntity>>

    @Query("SELECT * FROM conversation_drafts WHERE threadId = :threadId LIMIT 1")
    suspend fun get(threadId: Long): ConversationDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: ConversationDraftEntity)

    @Query("DELETE FROM conversation_drafts WHERE threadId = :threadId")
    suspend fun delete(threadId: Long)
}

@Dao
interface SmsSendPartDao {
    @Query("DELETE FROM sms_send_parts WHERE messageId = :messageId")
    suspend fun deleteForMessage(messageId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(parts: List<SmsSendPartEntity>)

    @Transaction
    suspend fun prepare(messageId: Long, partCount: Int) {
        deleteForMessage(messageId)
        insertAll((0 until partCount).map { SmsSendPartEntity(messageId = messageId, partIndex = it) })
    }

    @Query("UPDATE sms_send_parts SET sentState = CASE WHEN sentState = 2 OR :state = 2 THEN 2 ELSE 1 END, errorDetail = CASE WHEN sentState = 2 THEN errorDetail ELSE :error END WHERE messageId = :messageId AND partIndex = :partIndex")
    suspend fun updateSent(messageId: Long, partIndex: Int, state: Int, error: String?): Int

    @Query("UPDATE sms_send_parts SET deliveredState = CASE WHEN deliveredState = 2 OR :state = 2 THEN 2 ELSE 1 END, errorDetail = CASE WHEN deliveredState = 2 THEN errorDetail ELSE :error END WHERE messageId = :messageId AND partIndex = :partIndex")
    suspend fun updateDelivered(messageId: Long, partIndex: Int, state: Int, error: String?): Int

    @Query("SELECT * FROM sms_send_parts WHERE messageId = :messageId ORDER BY partIndex")
    suspend fun getForMessage(messageId: Long): List<SmsSendPartEntity>
}

@Dao
interface AllowListDao {
    @Query("SELECT * FROM allow_list ORDER BY displayName ASC")
    fun observeAll(): Flow<List<AllowListEntity>>

    @Query("SELECT * FROM allow_list")
    suspend fun getAll(): List<AllowListEntity>

    @Query("SELECT * FROM allow_list WHERE enabled = 1")
    suspend fun getEnabled(): List<AllowListEntity>

    @Query("SELECT * FROM allow_list WHERE normalizedNumber = :normalized LIMIT 1")
    suspend fun findByNormalized(normalized: String): AllowListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: AllowListEntity): Long

    @Query("UPDATE allow_list SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Delete
    suspend fun delete(entry: AllowListEntity)

    @Query("DELETE FROM allow_list WHERE normalizedNumber = :normalized")
    suspend fun deleteByNormalized(normalized: String)
}

@Dao
interface AutoReplyLogDao {
    @Query("SELECT * FROM auto_reply_logs ORDER BY timestampMs DESC LIMIT 300")
    fun observeAll(): Flow<List<AutoReplyLogEntity>>

    @Insert
    suspend fun insert(entry: AutoReplyLogEntity): Long

    @Query("DELETE FROM auto_reply_logs")
    suspend fun clearAll()
}

@Dao
interface ProviderProfileDao {
    @Query("SELECT * FROM provider_profiles ORDER BY name ASC")
    fun observeAll(): Flow<List<ProviderProfileEntity>>

    @Query("SELECT * FROM provider_profiles ORDER BY name ASC")
    suspend fun getAll(): List<ProviderProfileEntity>

    @Query("SELECT * FROM provider_profiles WHERE isActive = 1 LIMIT 1")
    suspend fun getActive(): ProviderProfileEntity?

    @Query("SELECT * FROM provider_profiles WHERE isFallback = 1 LIMIT 1")
    suspend fun getFallback(): ProviderProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProviderProfileEntity)

    @Query("UPDATE provider_profiles SET isActive = 0")
    suspend fun clearActiveFlags()

    @Query("UPDATE provider_profiles SET isActive = 1 WHERE id = :id")
    suspend fun markActive(id: String)

    @Query("UPDATE provider_profiles SET isFallback = 0")
    suspend fun clearFallbackFlags()

    @Query("UPDATE provider_profiles SET isFallback = 1 WHERE id = :id")
    suspend fun markFallback(id: String)

    @Delete
    suspend fun delete(profile: ProviderProfileEntity)
}

@Dao
interface AssistantMessageDao {
    @Query("SELECT * FROM assistant_messages ORDER BY timestampMs ASC")
    fun observeAll(): Flow<List<AssistantMessageEntity>>

    @Query("SELECT * FROM assistant_messages ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<AssistantMessageEntity>

    @Insert
    suspend fun insert(msg: AssistantMessageEntity): Long

    @Query("DELETE FROM assistant_messages")
    suspend fun clearAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY triggerAtMs ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Query("UPDATE reminders SET completed = 1 WHERE id = :id")
    suspend fun markCompleted(id: Long)

    @Delete
    suspend fun delete(reminder: ReminderEntity)
}

@Dao
interface ContactGroupDao {
    @Query("SELECT * FROM contact_groups ORDER BY name ASC")
    fun observeAll(): Flow<List<ContactGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: ContactGroupEntity): Long

    @Delete
    suspend fun delete(group: ContactGroupEntity)
}
