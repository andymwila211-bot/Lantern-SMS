package com.lantern.sms.domain

import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.local.ConversationEntity

data class AutoReplyEligibility(
    val eligible: Boolean,
    val reason: String
)

object AutoReplyRules {
    /**
     * Checks whether a conversation is eligible for an automated reply right now.
     * Strictly enforces:
     * - global master switch ON
     * - non-short-code / non-alphanumeric sender
     * - sender on allow-list AND enabled
     * - conversation not paused
     * - still has an unanswered incoming message
     * - not already auto-replied inside the current delay window
     */
    fun evaluateEligibility(
        masterEnabled: Boolean,
        address: String,
        conversation: ConversationEntity?,
        allowList: List<AllowListEntity>,
        delayMinutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): AutoReplyEligibility {
        if (!masterEnabled) {
            return AutoReplyEligibility(false, "Global auto-reply switch is off.")
        }
        if (PhoneNormalizer.isShortCodeOrAlpha(address)) {
            return AutoReplyEligibility(false, "Short-code or alphanumeric sender excluded.")
        }
        val matchingEntry = allowList.firstOrNull { entry ->
            PhoneNormalizer.matches(entry.normalizedNumber, address)
        }
        if (matchingEntry == null) {
            return AutoReplyEligibility(false, "Contact is not on the allow-list.")
        }
        if (!matchingEntry.enabled) {
            return AutoReplyEligibility(false, "Auto-reply is disabled for this contact.")
        }
        if (conversation == null) {
            return AutoReplyEligibility(false, "Conversation not found.")
        }
        if (conversation.autoReplyPaused) {
            return AutoReplyEligibility(false, "Auto-reply is paused for this conversation.")
        }
        if (!conversation.lastMessageIsIncoming || conversation.unansweredSinceMs == null) {
            return AutoReplyEligibility(false, "Owner has already replied.")
        }
        val windowMs = delayMinutes.coerceAtLeast(1) * 60_000L
        if (conversation.lastAutoReplySentAtMs > 0L && (nowMs - conversation.lastAutoReplySentAtMs) < windowMs) {
            return AutoReplyEligibility(false, "Already auto-replied once in this window.")
        }
        return AutoReplyEligibility(true, "Eligible for auto-reply.")
    }

    /** Returns true if a number matches an enabled allow-list entry (used for lantern shelf grouping). */
    fun isAllowListed(address: String, allowList: List<AllowListEntity>): Boolean {
        if (PhoneNormalizer.isShortCodeOrAlpha(address)) return false
        return allowList.any { it.enabled && PhoneNormalizer.matches(it.normalizedNumber, address) }
    }
}
