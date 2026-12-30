package com.lantern.sms.network

import com.lantern.sms.data.local.ProviderProfileEntity
import com.lantern.sms.data.local.SecurePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * HTTPS OpenAI-compatible chat completions client with:
 * - Encrypted API key lookup (never logged)
 * - Custom extra headers per profile
 * - 1 retry with exponential backoff on transient failure / 429 / 5xx
 * - Optional fallback profile execution
 * - Gemini `gemini-4-carbon` high thinking support (`reasoning_effort: "high"`, omitting `max_tokens`)
 * - Function-calling / tool-calling with strict JSON fallback support
 */
class LlmClient(private val securePrefs: SecurePreferences) {

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(true)
        .build()

    suspend fun testConnection(profile: ProviderProfileEntity): Result<String> {
        val testTurns = listOf(
            ChatTurn("system", "Respond with a brief greeting confirming the connection works."),
            ChatTurn("user", "Say 'Lantern connection verified.' in one short line.")
        )
        return callWithRetry(
            profile = profile,
            turns = testTurns,
            enableTools = false,
            highThinking = false,
            modelOverride = ""
        ).map { resp ->
            val preview = resp.text.trim().ifEmpty { "(Empty text response received)" }
            "Connected to ${resp.modelUsed}: $preview"
        }
    }

    suspend fun completeAutoReply(
        primary: ProviderProfileEntity,
        fallback: ProviderProfileEntity?,
        turns: List<ChatTurn>
    ): Result<LlmResponse> {
        val primaryResult = callWithRetry(
            profile = primary,
            turns = turns,
            enableTools = false,
            highThinking = false,
            modelOverride = ""
        )
        if (primaryResult.isSuccess) return primaryResult

        if (fallback != null && fallback.id != primary.id) {
            val fbRes = callWithRetry(
                profile = fallback,
                turns = turns,
                enableTools = false,
                highThinking = false,
                modelOverride = ""
            )
            if (fbRes.isSuccess) {
                return fbRes.map { it.copy(usedFallbackProfile = true) }
            }
            return Result.failure(
                IOException("Primary failed (${primaryResult.exceptionOrNull()?.message}); fallback failed (${fbRes.exceptionOrNull()?.message}).")
            )
        }
        return primaryResult
    }

    suspend fun completeAssistant(
        primary: ProviderProfileEntity,
        fallback: ProviderProfileEntity?,
        turns: List<ChatTurn>,
        highThinking: Boolean,
        modelOverride: String
    ): Result<LlmResponse> {
        val effectiveModel = when {
            highThinking -> "gemini-4-carbon"
            modelOverride.isNotBlank() -> modelOverride.trim()
            else -> primary.modelName
        }
        val primaryResult = callWithRetry(
            profile = primary,
            turns = turns,
            enableTools = primary.supportsToolCalling,
            highThinking = highThinking,
            modelOverride = effectiveModel
        )
        if (primaryResult.isSuccess) return primaryResult

        if (fallback != null && fallback.id != primary.id && !highThinking) {
            val fbRes = callWithRetry(
                profile = fallback,
                turns = turns,
                enableTools = fallback.supportsToolCalling,
                highThinking = false,
                modelOverride = ""
            )
            if (fbRes.isSuccess) {
                return fbRes.map { it.copy(usedFallbackProfile = true) }
            }
        }
        return primaryResult
    }

    private suspend fun callWithRetry(
        profile: ProviderProfileEntity,
        turns: List<ChatTurn>,
        enableTools: Boolean,
        highThinking: Boolean,
        modelOverride: String
    ): Result<LlmResponse> = withContext(Dispatchers.IO) {
        val apiKey = securePrefs.getApiKey(profile.id).trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("API key is empty for profile '${profile.name}'. Add it in AI Settings.")
            )
        }

        val endpoint = buildEndpointUrl(profile.baseUrl)
        // API keys and message contents must never be sent over clear-text HTTP.
        // Enforce this at the transport boundary, not only in the settings UI.
        if (!endpoint.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalArgumentException("Insecure or invalid endpoint for '${profile.name}'. HTTPS is required.")
            )
        }
        val model = modelOverride.trim().ifEmpty { profile.modelName.trim() }
        val timeoutSec = profile.timeoutSeconds.coerceIn(5, 180).toLong()

        val client = baseClient.newBuilder()
            .connectTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .writeTimeout(timeoutSec, TimeUnit.SECONDS)
            .callTimeout(timeoutSec, TimeUnit.SECONDS)
            .build()

        val payload = JSONObject().apply {
            put("model", model)
            val messagesArr = JSONArray()
            for (turn in turns) {
                messagesArr.put(JSONObject().apply {
                    put("role", turn.role)
                    put("content", turn.content)
                    if (!turn.toolCallId.isNullOrBlank()) {
                        put("tool_call_id", turn.toolCallId)
                    }
                    if (!turn.name.isNullOrBlank()) put("name", turn.name)
                    if (turn.toolCalls.isNotEmpty()) {
                        put("tool_calls", JSONArray().apply {
                            turn.toolCalls.forEach { call ->
                                put(JSONObject().apply {
                                    put("id", call.id)
                                    put("type", "function")
                                    put("function", JSONObject().apply {
                                        put("name", call.name)
                                        put("arguments", call.argumentsJson)
                                    })
                                })
                            }
                        })
                    }
                })
            }
            put("messages", messagesArr)

            val isGemini4 = model.startsWith("gemini-4") || model == "gemini-helium"
            if (highThinking && model == "gemini-4-carbon") {
                // High thinking mode on gemini-4-carbon: set HIGH and omit max_tokens.
                put("reasoning_effort", "high")
            } else {
                if (!isGemini4) {
                    put("temperature", profile.temperature.toDouble())
                }
                put("max_tokens", profile.maxOutputTokens.coerceIn(16, 16384))
            }

            if (enableTools) {
                put("tools", LlmValidation.buildAssistantToolsJson())
                put("tool_choice", "auto")
                // Sequential calls keep approval boundaries and tool-result correlation explicit.
                put("parallel_tool_calls", false)
            }
        }

        val extraHeaders = parseHeaders(securePrefs.getExtraHeadersJson(profile.id))

        var lastError: Throwable? = null
        for (attempt in 0..1) {
            if (attempt > 0) delay(1200L)
            try {
                val requestBuilder = Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))

                for ((k, v) in extraHeaders) {
                    if (k.isNotBlank() && v.isNotBlank() && !k.equals("Authorization", ignoreCase = true)) {
                        requestBuilder.addHeader(k, v)
                    }
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    val bodySource = response.body?.source()
                    if (bodySource != null) {
                        bodySource.request(MAX_RESPONSE_BYTES + 1L)
                        if (bodySource.buffer.size > MAX_RESPONSE_BYTES.toLong()) {
                            return@withContext Result.failure(IOException("Provider response exceeded the ${MAX_RESPONSE_BYTES / 1024} KB safety limit."))
                        }
                    }
                    val rawBody = bodySource?.readUtf8().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = extractErrorMessage(rawBody, response.code)
                        if (response.code == 429 || response.code >= 500) {
                            lastError = IOException("HTTP ${response.code}: $msg")
                            return@use
                        }
                        return@withContext Result.failure(IOException("HTTP ${response.code}: $msg"))
                    }
                    return@withContext Result.success(
                        parseCompletionResponse(
                            rawBody = rawBody,
                            modelUsed = model,
                            thinkingLevelUsed = if (highThinking && model == "gemini-4-carbon") "HIGH" else ""
                        )
                    )
                }
            } catch (e: IOException) {
                lastError = e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }
        Result.failure(lastError ?: IOException("Request failed after retry."))
    }

    private fun parseCompletionResponse(
        rawBody: String,
        modelUsed: String,
        thinkingLevelUsed: String
    ): LlmResponse {
        val root = try {
            JSONObject(rawBody)
        } catch (e: org.json.JSONException) {
            throw IOException("Provider returned non-JSON response (check base URL or proxy).", e)
        }
        val choices = root.optJSONArray("choices")
            ?: throw IOException("Response missing 'choices' array.")
        if (choices.length() == 0) {
            throw IOException("Provider returned empty choices.")
        }
        val message = choices.getJSONObject(0).optJSONObject("message")
            ?: throw IOException("Response missing message object.")

        val contentText = when (val c = message.opt("content")) {
            is String -> c
            is JSONArray -> buildString {
                for (i in 0 until c.length()) {
                    val part = c.optJSONObject(i)
                    if (part?.optString("type") == "text") {
                        append(part.optString("text"))
                    }
                }
            }
            else -> ""
        }.trim()

        val toolCalls = ArrayList<AssistantToolCall>()
        val tcArr = message.optJSONArray("tool_calls")
        if (tcArr != null) {
            for (i in 0 until tcArr.length()) {
                val tc = tcArr.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val name = fn.optString("name").trim()
                val argsRaw = fn.opt("arguments")
                val argsJson = when (argsRaw) {
                    is String -> argsRaw
                    is JSONObject -> argsRaw.toString()
                    else -> "{}"
                }
                if (name.isNotEmpty()) {
                    toolCalls.add(
                        AssistantToolCall(
                            id = tc.optString("id", "call_$i"),
                            name = name,
                            argumentsJson = argsJson
                        )
                    )
                }
            }
        }

        return LlmResponse(
            text = contentText,
            toolCalls = toolCalls,
            modelUsed = modelUsed,
            thinkingLevelUsed = thinkingLevelUsed
        )
    }

    private fun buildEndpointUrl(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    private fun parseHeaders(json: String): Map<String, String> {
        return runCatching {
            val obj = JSONObject(json)
            val map = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next().trim()
                val v = obj.optString(k).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun extractErrorMessage(body: String, code: Int): String {
        val parsed = runCatching {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return parsed ?: body.take(220).ifBlank { "Request failed ($code)" }
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
