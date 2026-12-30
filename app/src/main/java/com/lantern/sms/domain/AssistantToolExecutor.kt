package com.lantern.sms.domain

import com.lantern.sms.data.local.LanternDatabase
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.data.repository.MessagingRepository
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.work.AutoReplyScheduler
import org.json.JSONObject

sealed class ToolExecutionOutcome {
    data class Immediate(val summary: String, val quotedContext: String? = null) : ToolExecutionOutcome()
    data class NeedsConfirmation(val pendingAction: PendingToolConfirmation) : ToolExecutionOutcome()
    data class Blocked(val reason: String) : ToolExecutionOutcome()
}

data class PendingToolConfirmation(
    val toolName: String,
    val title: String,
    val targetDisplay: String,
    val bodyText: String?,
    val rawArgsJson: String
)

/**
 * Executes ONLY the 8 explicitly permitted assistant tools, enforcing:
 * 1. Provenance guard (origin must be an owner command, never incoming SMS data)
 * 2. Rust allow-list tool validation
 * 3. Owner confirmation for `send_sms` (unless contact is explicitly trusted),
 *    `add_to_allow_list`, and `remove_from_allow_list`.
 */
class AssistantToolExecutor(
    private val db: LanternDatabase,
    private val repository: MessagingRepository,
    private val reminderManager: ReminderManager
) {
    suspend fun handleToolCall(
        toolName: String,
        argsJson: String,
        originIsOwnerCommand: Boolean,
        allowListOnly: Boolean
    ): ToolExecutionOutcome {
        val validationRaw = LanternNative.validateToolCall(toolName, argsJson, originIsOwnerCommand)
        val validation = runCatching { JSONObject(validationRaw) }.getOrNull()
            ?: return ToolExecutionOutcome.Blocked("Tool validation returned an unreadable response.")
        if (!validation.optBoolean("allowed", false)) {
            return ToolExecutionOutcome.Blocked(
                validation.optString("reason", "Tool call blocked by safety guard.")
            )
        }

        val normalizedTool = validation.optString("tool")
        val args = runCatching { JSONObject(argsJson) }.getOrDefault(JSONObject())

        return when (normalizedTool) {
            "search_messages" -> {
                val query = args.optString("query").trim()
                if (query.isEmpty()) return ToolExecutionOutcome.Immediate("Search query was empty.")
                val allowList = db.allowListDao().getAll()
                val convs = db.conversationDao().getAll().associateBy { it.threadId }
                val msgs = db.messageDao().getRecentAll(500).filter { msg ->
                    !allowListOnly || AutoReplyRules.isAllowListed(msg.address, allowList)
                }
                val hits = AnalyticsEngine.search(msgs, convs, allowList, query, limit = 8)
                if (hits.isEmpty()) {
                    ToolExecutionOutcome.Immediate("No matching messages found for \"$query\".")
                } else {
                    val byId = msgs.associateBy { it.id }
                    val quoted = buildString {
                        for (h in hits) {
                            val m = byId[h.id] ?: continue
                            val name = convs[m.threadId]?.displayName ?: m.address
                            append(LanternNative.quoteUntrustedSms(name, m.body, m.timestampMs.toString()))
                            append('\n')
                        }
                    }
                    ToolExecutionOutcome.Immediate(
                        summary = "Found ${hits.size} matching message(s) for \"$query\".",
                        quotedContext = quoted
                    )
                }
            }

            "read_conversation" -> {
                val contact = args.optString("contact").trim()
                val limit = args.optInt("limit", 10).coerceIn(1, 25)
                val conv = repository.findConversationByContactQuery(contact)
                    ?: return ToolExecutionOutcome.Immediate("No conversation found matching \"$contact\".")
                if (allowListOnly && !AutoReplyRules.isAllowListed(conv.address, db.allowListDao().getAll())) {
                    return ToolExecutionOutcome.Blocked("Assistant is restricted to allow-listed contacts in settings.")
                }
                val msgs = db.messageDao().getRecentInThread(conv.threadId, limit).reversed()
                val quoted = buildString {
                    for (m in msgs) {
                        if (m.isIncoming) {
                            append(LanternNative.quoteUntrustedSms(conv.displayName, m.body, m.timestampMs.toString()))
                        } else {
                            append("[OWNER]: ${m.body.take(400)}")
                        }
                        append('\n')
                    }
                }
                ToolExecutionOutcome.Immediate(
                    summary = "Read ${msgs.size} recent message(s) from ${conv.displayName}.",
                    quotedContext = quoted
                )
            }

            "draft_reply" -> {
                val contact = args.optString("contact").trim().ifEmpty { "recipient" }
                val text = args.optString("text").trim()
                ToolExecutionOutcome.Immediate("Draft for $contact:\n\"$text\"")
            }

            "send_sms" -> {
                val toQuery = args.optString("to").trim()
                val body = args.optString("body").trim()
                if (toQuery.isEmpty() || body.isEmpty()) {
                    return ToolExecutionOutcome.Immediate("Missing recipient or message text.")
                }
                val conv = repository.findConversationByContactQuery(toQuery)
                val targetAddress = conv?.address ?: toQuery
                val targetLabel = conv?.let { "${it.displayName} (${it.address})" } ?: toQuery

                if (conv?.assistantCanSendWithoutAsking == true) {
                    val res = repository.sendSms(targetAddress, body, source = MessageSource.ASSISTANT_REQUEST)
                    return if (res.isSuccess) {
                        ToolExecutionOutcome.Immediate("Sent via assistant to $targetLabel: \"$body\"")
                    } else {
                        ToolExecutionOutcome.Immediate("Failed to send SMS: ${res.exceptionOrNull()?.message}")
                    }
                }

                ToolExecutionOutcome.NeedsConfirmation(
                    PendingToolConfirmation(
                        toolName = "send_sms",
                        title = "Confirm SMS send",
                        targetDisplay = targetLabel,
                        bodyText = body,
                        rawArgsJson = JSONObject().apply {
                            put("to", targetAddress)
                            put("body", body)
                        }.toString()
                    )
                )
            }

            "add_to_allow_list" -> {
                val name = args.optString("name").trim()
                val number = args.optString("number").trim()
                if (number.isEmpty()) return ToolExecutionOutcome.Immediate("Missing phone number.")
                ToolExecutionOutcome.NeedsConfirmation(
                    PendingToolConfirmation(
                        toolName = "add_to_allow_list",
                        title = "Add to allow-list?",
                        targetDisplay = if (name.isNotEmpty()) "$name ($number)" else number,
                        bodyText = "This contact will be eligible for AI auto-replies when unanswered.",
                        rawArgsJson = argsJson
                    )
                )
            }

            "remove_from_allow_list" -> {
                val target = args.optString("number_or_name").trim()
                if (target.isEmpty()) return ToolExecutionOutcome.Immediate("Missing contact name or number.")
                ToolExecutionOutcome.NeedsConfirmation(
                    PendingToolConfirmation(
                        toolName = "remove_from_allow_list",
                        title = "Remove from allow-list?",
                        targetDisplay = target,
                        bodyText = "This contact will no longer receive AI auto-replies.",
                        rawArgsJson = argsJson
                    )
                )
            }

            "pause_auto_reply" -> {
                val contact = args.optString("contact").trim()
                val paused = args.optBoolean("paused", true)
                val conv = repository.findConversationByContactQuery(contact)
                    ?: return ToolExecutionOutcome.Immediate("No conversation found matching \"$contact\".")
                db.conversationDao().setPaused(conv.threadId, paused)
                if (paused) {
                    db.conversationDao().setPendingWorkId(conv.threadId, null)
                }
                ToolExecutionOutcome.Immediate(
                    if (paused) "Paused auto-reply for ${conv.displayName}."
                    else "Resumed auto-reply for ${conv.displayName}."
                )
            }

            "set_reminder" -> {
                val title = args.optString("title").trim().ifEmpty { "Check messages" }
                val mins = args.optInt("minutes_from_now", 60).coerceIn(1, 43_200)
                reminderManager.scheduleReminder(title, mins)
                ToolExecutionOutcome.Immediate("Reminder set: \"$title\" in $mins minute(s).")
            }

            else -> ToolExecutionOutcome.Blocked("Unrecognized tool.")
        }
    }

    suspend fun confirmAndExecute(pending: PendingToolConfirmation): String {
        val args = runCatching { JSONObject(pending.rawArgsJson) }.getOrDefault(JSONObject())
        return when (pending.toolName) {
            "send_sms" -> {
                val to = args.optString("to").trim()
                val body = args.optString("body").trim()
                val res = repository.sendSms(to, body, source = MessageSource.ASSISTANT_REQUEST)
                if (res.isSuccess) "Sent at your request to ${pending.targetDisplay}."
                else "Send failed: ${res.exceptionOrNull()?.message}"
            }
            "add_to_allow_list" -> {
                val name = args.optString("name").trim()
                val number = args.optString("number").trim()
                repository.addToAllowList(name, number)
                "Added ${pending.targetDisplay} to the allow-list."
            }
            "remove_from_allow_list" -> {
                val target = args.optString("number_or_name").trim()
                val removed = repository.removeFromAllowListByQuery(target)
                if (removed) "Removed $target from the allow-list."
                else "No matching allow-list entry found for \"$target\"."
            }
            else -> "Action cancelled."
        }
    }

    companion object {
        val ALLOWED_TOOLS = setOf(
            "search_messages", "read_conversation", "draft_reply", "send_sms",
            "add_to_allow_list", "remove_from_allow_list", "pause_auto_reply", "set_reminder"
        )

        internal fun validateToolFallback(
            toolName: String,
            argsJson: String,
            originIsOwnerCommand: Boolean
        ): String {
            val norm = toolName.trim().lowercase()
            val (allowed, reason) = when {
                !originIsOwnerCommand -> false to "Blocked: tool calls may only originate from an owner command, never from incoming message content."
                norm !in ALLOWED_TOOLS -> false to "Blocked: unrecognized tool name."
                else -> true to ""
            }
            val requiresConfirm = norm in setOf("send_sms", "add_to_allow_list", "remove_from_allow_list")
            val parsedArgs = runCatching { JSONObject(argsJson) }.getOrDefault(JSONObject())
            return JSONObject().apply {
                put("tool", norm)
                put("arguments", parsedArgs)
                put("requires_confirmation", requiresConfirm)
                put("allowed", allowed)
                put("reason", reason)
            }.toString()
        }

        internal fun parseFallbackJson(rawContent: String, originIsOwnerCommand: Boolean): String {
            val trimmed = rawContent.trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) {
                val sub = trimmed.substring(start, end + 1)
                runCatching {
                    val obj = JSONObject(sub)
                    val tc = obj.optJSONObject("tool_call")
                    val name = tc?.optString("name") ?: obj.optString("tool").takeIf { it.isNotBlank() }
                    val args = tc?.optJSONObject("arguments") ?: obj.optJSONObject("arguments") ?: JSONObject()
                    val msg = obj.optString("message", "")
                    if (!name.isNullOrBlank()) {
                        val validated = JSONObject(validateToolFallback(name, args.toString(), originIsOwnerCommand))
                        return JSONObject().apply {
                            put("message", msg)
                            put("tool_call", validated)
                        }.toString()
                    }
                    if (msg.isNotBlank()) {
                        return JSONObject().apply {
                            put("message", msg)
                            put("tool_call", JSONObject.NULL)
                        }.toString()
                    }
                }
            }
            return JSONObject().apply {
                put("message", trimmed)
                put("tool_call", JSONObject.NULL)
            }.toString()
        }
    }
}
