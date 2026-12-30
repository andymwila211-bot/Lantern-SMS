package com.lantern.sms.domain

import com.lantern.sms.data.local.AllowListEntity
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.nativebridge.LanternNative
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln

data class SearchResultItem(
    val id: Long,
    val threadId: Long,
    val score: Double
)

data class ContactAnalyticsItem(
    val address: String,
    val displayName: String,
    val incomingCount: Int,
    val outgoingCount: Int,
    val avgResponseMinutes: Double,
    val urgencyScore: Double,
    val sentimentScore: Double,
    val neglectRisk: Double,
    val recommendAllowList: Boolean,
    val recommendationReason: String,
    val suggestedDelayMinutes: Int
)

data class AnalyticsSnapshot(
    val totalMessages: Int = 0,
    val totalIncoming: Int = 0,
    val totalOutgoing: Int = 0,
    val totalAiReplies: Int = 0,
    val unreadCount: Int = 0,
    val medianReplyMinutes: Double = 0.0,
    val peakHourOfDay: Int = 12,
    val hourlyDistribution: List<Int> = List(24) { 0 },
    val topKeywords: List<String> = emptyList(),
    val overallSentiment: Double = 0.0,
    val recommendedGlobalDelayMinutes: Int = 240,
    val contactInsights: List<ContactAnalyticsItem> = emptyList(),
    val actionableRecommendations: List<String> = emptyList(),
    val computedInRust: Boolean = false
)

/**
 * On-device ML / statistical messaging analytics and TF-IDF search facade.
 * Delegates computation to the Rust `lantern_core` engine via JNI.
 */
object AnalyticsEngine {

    fun serializeMessagesForRust(
        messages: List<MessageEntity>,
        conversationsById: Map<Long, ConversationEntity>,
        allowList: List<AllowListEntity>
    ): String {
        val arr = JSONArray()
        for (m in messages) {
            val conv = conversationsById[m.threadId]
            val allow = AutoReplyRules.isAllowListed(m.address, allowList)
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("thread_id", m.threadId)
                put("address", m.address)
                put("display_name", conv?.displayName ?: m.address)
                put("body", m.body)
                put("timestamp_ms", m.timestampMs)
                put("is_incoming", m.isIncoming)
                put("is_read", m.isRead)
                put("is_ai_reply", m.source == MessageSource.AI_AUTO_REPLY)
                put("is_allow_listed", allow)
            })
        }
        return arr.toString()
    }

    fun search(
        messages: List<MessageEntity>,
        conversationsById: Map<Long, ConversationEntity>,
        allowList: List<AllowListEntity>,
        query: String,
        limit: Int = 15
    ): List<SearchResultItem> {
        val payload = serializeMessagesForRust(messages, conversationsById, allowList)
        val raw = LanternNative.searchMessagesJson(payload, query, limit)
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                SearchResultItem(
                    id = o.optLong("id"),
                    threadId = o.optLong("thread_id"),
                    score = o.optDouble("score")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun computeReport(
        messages: List<MessageEntity>,
        conversationsById: Map<Long, ConversationEntity>,
        allowList: List<AllowListEntity>,
        configuredDelayMinutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): AnalyticsSnapshot {
        val payload = serializeMessagesForRust(messages, conversationsById, allowList)
        val raw = LanternNative.computeAnalyticsJson(payload, nowMs, configuredDelayMinutes)
        return runCatching {
            val root = JSONObject(raw)
            val hourlyArr = root.optJSONArray("hourly_distribution")
            val hourly = List(24) { idx -> hourlyArr?.optInt(idx, 0) ?: 0 }

            val kwArr = root.optJSONArray("top_keywords")
            val keywords = if (kwArr != null) List(kwArr.length()) { idx -> kwArr.optString(idx) } else emptyList()

            val ciArr = root.optJSONArray("contact_insights")
            val insights = (0 until (ciArr?.length() ?: 0)).mapNotNull { idx ->
                val o = ciArr?.optJSONObject(idx) ?: return@mapNotNull null
                ContactAnalyticsItem(
                    address = o.optString("address"),
                    displayName = o.optString("display_name"),
                    incomingCount = o.optInt("incoming_count"),
                    outgoingCount = o.optInt("outgoing_count"),
                    avgResponseMinutes = o.optDouble("avg_response_minutes"),
                    urgencyScore = o.optDouble("urgency_score"),
                    sentimentScore = o.optDouble("sentiment_score"),
                    neglectRisk = o.optDouble("neglect_risk"),
                    recommendAllowList = o.optBoolean("recommend_allow_list"),
                    recommendationReason = o.optString("recommendation_reason"),
                    suggestedDelayMinutes = o.optInt("suggested_delay_minutes", 240)
                )
            }

            val recArr = root.optJSONArray("actionable_recommendations")
            val recs = if (recArr != null) List(recArr.length()) { idx -> recArr.optString(idx) } else emptyList()

            AnalyticsSnapshot(
                totalMessages = root.optInt("total_messages"),
                totalIncoming = root.optInt("total_incoming"),
                totalOutgoing = root.optInt("total_outgoing"),
                totalAiReplies = root.optInt("total_ai_replies"),
                unreadCount = root.optInt("unread_count"),
                medianReplyMinutes = root.optDouble("median_reply_minutes"),
                peakHourOfDay = root.optInt("peak_hour_of_day", 12),
                hourlyDistribution = hourly,
                topKeywords = keywords,
                overallSentiment = root.optDouble("overall_sentiment"),
                recommendedGlobalDelayMinutes = root.optInt("recommended_global_delay_minutes", 240),
                contactInsights = insights,
                actionableRecommendations = recs,
                computedInRust = LanternNative.isRustActive
            )
        }.getOrDefault(AnalyticsSnapshot(computedInRust = LanternNative.isRustActive))
    }

    // Host-JVM fallback implementations mirroring rust_core/src/analytics.rs
    internal fun urgencyFallback(text: String): Float {
        if (text.isBlank()) return 0f
        val lower = text.lowercase()
        val terms = listOf(
            "urgent" to 0.9, "asap" to 0.95, "emergency" to 1.0,
            "immediately" to 0.85, "hospital" to 0.95, "help" to 0.65,
            "important" to 0.6, "deadline" to 0.75, "call me" to 0.6
        )
        var z = -2.2
        for ((t, w) in terms) if (lower.contains(t)) z += w * 1.9
        z += text.count { it == '!' }.coerceAtMost(3) * 0.35
        return (1.0 / (1.0 + exp(-z))).toFloat()
    }

    internal fun searchFallback(messagesJson: String, query: String, limit: Int): String {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return "[]"
        val arr = JSONArray(messagesJson)
        val qTerms = q.split(Regex("\\W+")).filter { it.length >= 2 }.toSet()
        val hits = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val body = o.optString("body").lowercase()
            val name = o.optString("display_name").lowercase()
            var score = 0.0
            if (body.contains(q)) score += 1.5
            if (name.contains(q)) score += 2.0
            for (t in qTerms) if (body.contains(t)) score += ln(2.0)
            if (score > 0.0) {
                hits.add(JSONObject().apply {
                    put("id", o.optLong("id"))
                    put("thread_id", o.optLong("thread_id"))
                    put("score", score)
                })
            }
        }
        hits.sortByDescending { it.optDouble("score") }
        val out = JSONArray()
        hits.take(limit).forEach { out.put(it) }
        return out.toString()
    }

    internal fun computeFallback(messagesJson: String, nowMs: Long, delayMinutes: Int): String {
        val arr = JSONArray(messagesJson)
        var inc = 0
        var out = 0
        var ai = 0
        var unread = 0
        val hourly = IntArray(24)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optBoolean("is_incoming")) {
                inc++
                if (!o.optBoolean("is_read")) unread++
            } else {
                out++
                if (o.optBoolean("is_ai_reply")) ai++
            }
            val sec = ((o.optLong("timestamp_ms") / 1000L) % 86400L + 86400L) % 86400L
            hourly[(sec / 3600L).toInt().coerceIn(0, 23)]++
        }
        val peak = hourly.indices.maxByOrNull { hourly[it] } ?: 12
        return JSONObject().apply {
            put("total_messages", arr.length())
            put("total_incoming", inc)
            put("total_outgoing", out)
            put("total_ai_replies", ai)
            put("unread_count", unread)
            put("median_reply_minutes", 0.0)
            put("peak_hour_of_day", peak)
            put("hourly_distribution", JSONArray(hourly.toList()))
            put("top_keywords", JSONArray())
            put("overall_sentiment", 0.0)
            put("recommended_global_delay_minutes", delayMinutes.coerceAtLeast(60))
            put("contact_insights", JSONArray())
            put("actionable_recommendations", JSONArray())
        }.toString()
    }
}
