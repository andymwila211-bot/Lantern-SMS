package com.lantern.sms.data.local

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey

object MessageStatus {
    const val RECEIVED = 0
    const val SENDING = 1
    const val SENT = 2
    const val DELIVERED = 3
    const val FAILED = 4
    const val CANCELLED = 5
    const val DELIVERY_FAILED = 6
}

object MessageSource {
    const val MANUAL = 0
    const val AI_AUTO_REPLY = 1
    const val ASSISTANT_REQUEST = 2
}

@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["normalizedAddress"], unique = true),
        Index(value = ["lastTimestampMs"])
    ]
)
data class ConversationEntity(
    @PrimaryKey val threadId: Long,
    val address: String,
    val normalizedAddress: String,
    val displayName: String,
    val snippet: String,
    val lastTimestampMs: Long,
    val unreadCount: Int = 0,
    val lastMessageIsIncoming: Boolean = false,
    val unansweredSinceMs: Long? = null,
    val autoReplyPaused: Boolean = false,
    val pendingAutoReplyWorkId: String? = null,
    val lastAutoReplySentAtMs: Long = 0L,
    val lastAiFlickerMs: Long = 0L,
    val customLampColor: Int? = null,
    val groupName: String? = null,
    val assistantCanSendWithoutAsking: Boolean = false
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["threadId", "timestampMs"]),
        Index(value = ["providerMessageId"]),
        Index(value = ["dedupeKey"], unique = true)
    ]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val providerMessageId: Long? = null,
    val threadId: Long,
    val address: String,
    val body: String,
    val timestampMs: Long,
    val isIncoming: Boolean,
    val isRead: Boolean,
    val status: Int = MessageStatus.RECEIVED,
    val source: Int = MessageSource.MANUAL,
    val isMms: Boolean = false,
    val attachmentUri: String? = null,
    val attachmentMimeType: String? = null,
    val errorDetail: String? = null,
    /** 0=queued, 1=dispatching, 2=accepted by SmsManager, 3=cancelled, 4=uncertain after crash. */
    @ColumnInfo(defaultValue = "0") val dispatchState: Int = 0,
    val dispatchAttemptAtMs: Long? = null,
    @ColumnInfo(defaultValue = "0") val dispatchAttemptNumber: Int = 0,
    val smsSubscriptionId: Int? = null,
    val dedupeKey: String? = null,
    val retryNotBeforeMs: Long? = null
)


@Entity(tableName = "conversation_drafts")
data class ConversationDraftEntity(
    @PrimaryKey val threadId: Long,
    val body: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sms_send_parts",
    indices = [Index(value = ["messageId", "partIndex"], unique = true)]
)
data class SmsSendPartEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val messageId: Long,
    val partIndex: Int,
    val sentState: Int = 0, // 0=pending, 1=accepted, 2=failed
    val deliveredState: Int = 0, // 0=pending, 1=delivered, 2=failed
    val errorDetail: String? = null
)

@Entity(
    tableName = "allow_list",
    indices = [Index(value = ["normalizedNumber"], unique = true)]
)
data class AllowListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val rawNumber: String,
    val normalizedNumber: String,
    val displayName: String,
    val enabled: Boolean = true,
    val groupName: String? = null,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "auto_reply_logs",
    indices = [Index(value = ["timestampMs"])]
)
data class AutoReplyLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val threadId: Long,
    val contactName: String,
    val address: String,
    val incomingSnippet: String,
    val replyText: String,
    val status: String, // "SENT", "FAILED", "SKIPPED"
    val reason: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "provider_profiles")
data class ProviderProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val modelName: String,
    val temperature: Float = 0.4f,
    val maxOutputTokens: Int = 256,
    val timeoutSeconds: Int = 25,
    val contextMessageCount: Int = 10,
    val supportsToolCalling: Boolean = true,
    val isActive: Boolean = false,
    val isFallback: Boolean = false
)

@Entity(tableName = "assistant_messages")
data class AssistantMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val role: String, // "user", "assistant", "error"
    val content: String,
    val modelUsed: String = "",
    val thinkingLevel: String = "",
    val toolSummary: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val threadId: Long? = null,
    val triggerAtMs: Long,
    val completed: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "contact_groups",
    indices = [Index(value = ["name"], unique = true)]
)
data class ContactGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val lampColor: Int
)
