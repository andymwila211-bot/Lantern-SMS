package com.lantern.sms.network

import org.json.JSONArray
import org.json.JSONObject

data class ChatTurn(
    val role: String, // "system", "user", "assistant", "tool"
    val content: String,
    val toolCallId: String? = null,
    val name: String? = null,
    val toolCalls: List<AssistantToolCall> = emptyList()
)

data class AssistantToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmResponse(
    val text: String,
    val toolCalls: List<AssistantToolCall> = emptyList(),
    val modelUsed: String = "",
    val thinkingLevelUsed: String = "",
    val usedFallbackProfile: Boolean = false
)

object LlmValidation {
    fun validateProfileInput(
        name: String,
        baseUrl: String,
        modelName: String,
        temperatureText: String,
        maxTokensText: String,
        timeoutText: String,
        contextCountText: String
    ): String? {
        if (name.trim().isEmpty()) return "Profile name cannot be empty."
        val url = baseUrl.trim()
        if (!url.startsWith("https://")) return "API base URL must start with https://."
        if (url.contains(' ')) return "API base URL cannot contain spaces."
        if (modelName.trim().isEmpty()) return "Model name cannot be empty."

        val temp = temperatureText.toFloatOrNull()
        if (temp == null || temp !in 0f..2f) return "Temperature must be between 0.0 and 2.0."

        val maxTok = maxTokensText.toIntOrNull()
        if (maxTok == null || maxTok !in 16..16384) return "Max output tokens must be between 16 and 16384."

        val timeout = timeoutText.toIntOrNull()
        if (timeout == null || timeout !in 5..180) return "Request timeout must be between 5 and 180 seconds."

        val ctx = contextCountText.toIntOrNull()
        if (ctx == null || ctx !in 1..50) return "Context message count must be between 1 and 50."

        return null
    }

    /** Exact 8 OpenAI-compatible function tool declarations permitted for the in-app assistant. */
    fun buildAssistantToolsJson(): JSONArray {
        val arr = JSONArray()
        arr.put(
            toolSpec(
                "search_messages",
                "Search the owner's SMS messages using a keyword or phrase.",
                JSONObject().apply {
                    put("query", prop("string", "Search query"))
                },
                listOf("query")
            )
        )
        arr.put(
            toolSpec(
                "read_conversation",
                "Read recent messages from a specific contact name or phone number.",
                JSONObject().apply {
                    put("contact", prop("string", "Contact name or phone number"))
                    put("limit", prop("integer", "Number of recent messages (1-25)"))
                },
                listOf("contact")
            )
        )
        arr.put(
            toolSpec(
                "draft_reply",
                "Draft or rewrite a reply message for the owner without sending it.",
                JSONObject().apply {
                    put("contact", prop("string", "Recipient name or number"))
                    put("text", prop("string", "Drafted reply text"))
                    put("tone", prop("string", "Optional tone label"))
                },
                listOf("text")
            )
        )
        arr.put(
            toolSpec(
                "send_sms",
                "Propose sending an SMS message. The app always asks the owner to confirm unless trusted in settings.",
                JSONObject().apply {
                    put("to", prop("string", "Recipient contact name or phone number"))
                    put("body", prop("string", "Exact SMS text to send"))
                },
                listOf("to", "body")
            )
        )
        arr.put(
            toolSpec(
                "add_to_allow_list",
                "Add a contact or phone number to the AI auto-reply allow-list (owner confirms).",
                JSONObject().apply {
                    put("name", prop("string", "Display name"))
                    put("number", prop("string", "Phone number"))
                },
                listOf("number")
            )
        )
        arr.put(
            toolSpec(
                "remove_from_allow_list",
                "Remove a contact or phone number from the AI auto-reply allow-list (owner confirms).",
                JSONObject().apply {
                    put("number_or_name", prop("string", "Phone number or contact name"))
                },
                listOf("number_or_name")
            )
        )
        arr.put(
            toolSpec(
                "pause_auto_reply",
                "Pause or resume auto-reply for a specific conversation.",
                JSONObject().apply {
                    put("contact", prop("string", "Contact name or phone number"))
                    put("paused", prop("boolean", "True to pause, false to resume"))
                },
                listOf("contact", "paused")
            )
        )
        arr.put(
            toolSpec(
                "list_waiting",
                "List people who are waiting for the owner's reply, longest first. Service senders are excluded.",
                JSONObject().apply {
                    put("min_hours", prop("integer", "Only people waiting at least this many hours; 0 for everyone"))
                },
                listOf("min_hours")
            )
        )
        arr.put(
            toolSpec(
                "set_reminder",
                "Schedule a local notification reminder for the owner.",
                JSONObject().apply {
                    put("title", prop("string", "Reminder text"))
                    put("minutes_from_now", prop("integer", "Minutes until the reminder fires"))
                },
                listOf("title", "minutes_from_now")
            )
        )
        return arr
    }

    private fun toolSpec(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject {
        return JSONObject().apply {
            put("type", "function")
            put("function", JSONObject().apply {
                put("name", name)
                put("description", description)
                put("parameters", JSONObject().apply {
                    put("type", "object")
                    put("properties", properties)
                    put("required", JSONArray(required))
                    put("additionalProperties", false)
                })
            })
        }
    }

    private fun prop(type: String, description: String): JSONObject {
        return JSONObject().apply {
            put("type", type)
            put("description", description)
            if (type == "string") {
                put("minLength", 1)
                put("maxLength", 2048)
            }
            if (type == "integer") {
                put("minimum", 1)
                put("maximum", 43_200)
            }
        }
    }
}
