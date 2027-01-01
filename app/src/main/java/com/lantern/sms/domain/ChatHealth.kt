package com.lantern.sms.domain

import com.lantern.sms.data.local.ConversationEntity

/** Who is on the other end, and how long a chat has been left alone. Pure rules, no Android. */
object ChatHealth {
    private const val DAY = 86_400_000L

    // wording that automated senders use and people rarely do
    private val SERVICE_WORDING = Regex(
        "do not reply|don'?t reply|no[- ]reply|\\botp\\b|one[- ]time (pin|password|code)|verification code|" +
            "your (code|pin) is|unsubscribe|\\bstop to\\b|opt[- ]?out|transaction (id|ref)|\\btxn\\b|" +
            "you have (received|sent|paid|withdrawn) (k|zmw|usd|\\$) ?\\d|(new|available|your) balance|data bundle",
        RegexOption.IGNORE_CASE
    )

    /** Named senders such as "MTN" cannot receive a reply at all. */
    fun cannotReceive(address: String): Boolean = address.any { it.isLetter() }

    /** True for senders that inform and expect no answer. */
    fun isService(conversation: ConversationEntity, ownerHasWritten: Boolean): Boolean {
        if (PhoneNormalizer.isShortCodeOrAlphaFallback(conversation.address)) return true
        // someone you have written to, or saved as a contact, is a person
        if (ownerHasWritten || conversation.displayName.any { it.isLetter() }) return false
        return conversation.lastMessageIsIncoming && SERVICE_WORDING.containsMatchIn(conversation.snippet)
    }

    /** How long the other person has been waiting on an answer, or null if nobody is. */
    fun waitingMs(conversation: ConversationEntity, service: Boolean, nowMs: Long): Long? {
        val since = conversation.unansweredSinceMs ?: return null
        if (service || !conversation.lastMessageIsIncoming) return null
        return (nowMs - since).coerceAtLeast(0L)
    }

    /** How long since you last dealt with this chat: opened it, or wrote or received something read. */
    fun unopenedMs(conversation: ConversationEntity, openedAtMs: Long, nowMs: Long): Long {
        val since = if (conversation.unreadCount > 0) {
            conversation.unansweredSinceMs ?: conversation.lastTimestampMs
        } else maxOf(openedAtMs, conversation.lastTimestampMs)
        return (nowMs - since).coerceAtLeast(0L)
    }

    /** 0 is clean; each step is visibly more derelict. */
    fun decayStage(unopenedMs: Long): Int = when {
        unopenedMs < 2 * DAY -> 0
        unopenedMs < 7 * DAY -> 1
        unopenedMs < 14 * DAY -> 2
        unopenedMs < 30 * DAY -> 3
        else -> 4
    }

    fun age(ms: Long): String = when {
        ms < 3_600_000L -> "${(ms / 60_000L).coerceAtLeast(1)}m"
        ms < DAY -> "${ms / 3_600_000L}h"
        else -> "${ms / DAY}d"
    }
}
