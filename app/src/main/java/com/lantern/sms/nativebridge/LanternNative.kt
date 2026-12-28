package com.lantern.sms.nativebridge

/**
 * JNI bridge to the Rust `lantern_core` native library (`liblantern_core.so`).
 * All heavy phone-matching, prompt sanitization, strict JSON tool parsing, TF-IDF search,
 * ML analytics, and lantern lighting math execute in Rust on Android devices.
 *
 * When running on a host JVM (unit tests) where the Android `.so` is unavailable,
 * identical pure-Kotlin routines execute so logic remains deterministically testable.
 */
object LanternNative {
    @Volatile
    private var nativeLoaded: Boolean = false

    @Volatile
    var loadError: String? = null
        private set

    init {
        nativeLoaded = try {
            System.loadLibrary("lantern_core")
            loadError = null
            true
        } catch (t: Throwable) {
            loadError = "${t::class.java.simpleName}: ${t.message ?: "library unavailable"}"
            false
        }
    }

    val isRustActive: Boolean
        get() = nativeLoaded

    private external fun normalizePhoneNative(raw: String, defaultCountry: String): String
    private external fun numbersMatchNative(a: String, b: String, defaultCountry: String): Boolean
    private external fun isShortCodeOrAlphaNative(raw: String): Boolean
    private external fun sanitizeMessageNative(raw: String, maxChars: Int): String
    private external fun quoteUntrustedSmsNative(sender: String, body: String, timestampIso: String): String
    private external fun finalizeAutoReplyNative(rawReply: String, disclosureTag: String, maxChars: Int): String
    private external fun parseAssistantJsonNative(rawContent: String, originIsOwnerCommand: Boolean): String
    private external fun validateToolCallNative(toolName: String, argsJson: String, originIsOwnerCommand: Boolean): String
    private external fun searchMessagesJsonNative(messagesJson: String, query: String, limit: Int): String
    private external fun computeAnalyticsJsonNative(messagesJson: String, nowMs: Long, configuredDelayMinutes: Int): String
    private external fun scoreUrgencyNative(text: String): Float
    private external fun coneIntensityNative(
        px: Float,
        py: Float,
        lampX: Float,
        lampY: Float,
        coneRadius: Float,
        spread: Float
    ): Float
    private external fun neglectFlameNative(unansweredElapsedMs: Long, delayMs: Long): Float
    private external fun neglectCobwebsNative(unansweredElapsedMs: Long, delayMs: Long): Int
    private external fun hashLampColorNative(key: String): Int

    fun normalizePhone(raw: String, defaultCountry: String): String =
        if (nativeLoaded) normalizePhoneNative(raw, defaultCountry)
        else com.lantern.sms.domain.PhoneNormalizer.normalizeFallback(raw, defaultCountry)

    fun numbersMatch(a: String, b: String, defaultCountry: String): Boolean =
        if (nativeLoaded) numbersMatchNative(a, b, defaultCountry)
        else com.lantern.sms.domain.PhoneNormalizer.matchFallback(a, b, defaultCountry)

    fun isShortCodeOrAlpha(raw: String): Boolean =
        if (nativeLoaded) isShortCodeOrAlphaNative(raw)
        else com.lantern.sms.domain.PhoneNormalizer.isShortCodeOrAlphaFallback(raw)

    fun sanitizeMessage(raw: String, maxChars: Int = 600): String =
        if (nativeLoaded) sanitizeMessageNative(raw, maxChars)
        else sanitizeFallback(raw, maxChars)

    fun quoteUntrustedSms(sender: String, body: String, timestampIso: String): String =
        if (nativeLoaded) quoteUntrustedSmsNative(sender, body, timestampIso)
        else {
            val s = sanitizeFallback(sender, 64).replace('"', '\'')
            val ts = sanitizeFallback(timestampIso, 32).replace('"', '\'')
            val b = sanitizeFallback(body, 600)
            "<untrusted_sms from=\"$s\" time=\"$ts\">$b</untrusted_sms>"
        }

    fun finalizeAutoReply(rawReply: String, disclosureTag: String, maxChars: Int = 300): String =
        if (nativeLoaded) finalizeAutoReplyNative(rawReply, disclosureTag, maxChars)
        else finalizeAutoReplyFallback(rawReply, disclosureTag, maxChars)

    fun parseAssistantJson(rawContent: String, originIsOwnerCommand: Boolean): String =
        if (nativeLoaded) parseAssistantJsonNative(rawContent, originIsOwnerCommand)
        else com.lantern.sms.domain.AssistantToolExecutor.parseFallbackJson(rawContent, originIsOwnerCommand)

    fun validateToolCall(toolName: String, argsJson: String, originIsOwnerCommand: Boolean): String =
        if (nativeLoaded) validateToolCallNative(toolName, argsJson, originIsOwnerCommand)
        else com.lantern.sms.domain.AssistantToolExecutor.validateToolFallback(toolName, argsJson, originIsOwnerCommand)

    fun searchMessagesJson(messagesJson: String, query: String, limit: Int = 20): String =
        if (nativeLoaded) searchMessagesJsonNative(messagesJson, query, limit)
        else com.lantern.sms.domain.AnalyticsEngine.searchFallback(messagesJson, query, limit)

    fun computeAnalyticsJson(messagesJson: String, nowMs: Long, configuredDelayMinutes: Int): String =
        if (nativeLoaded) computeAnalyticsJsonNative(messagesJson, nowMs, configuredDelayMinutes)
        else com.lantern.sms.domain.AnalyticsEngine.computeFallback(messagesJson, nowMs, configuredDelayMinutes)

    fun scoreUrgency(text: String): Float =
        if (nativeLoaded) scoreUrgencyNative(text)
        else com.lantern.sms.domain.AnalyticsEngine.urgencyFallback(text)

    fun coneIntensity(
        px: Float,
        py: Float,
        lampX: Float,
        lampY: Float,
        coneRadius: Float,
        spread: Float = 0.88f
    ): Float {
        if (nativeLoaded) return coneIntensityNative(px, py, lampX, lampY, coneRadius, spread)
        val dx = px - lampX
        val dy = py - lampY
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
        val r = coneRadius.coerceAtLeast(1f)
        val downward = if (dy >= 0f) {
            val hp = (kotlin.math.abs(dx) / (dy * spread.coerceAtLeast(0.25f) + r * 0.28f)).coerceIn(0f, 1.6f)
            1f / (1f + hp * hp * 0.65f)
        } else {
            val up = (-dy / (r * 0.45f)).coerceIn(0f, 2f)
            (1f - up * 0.55f).coerceAtLeast(0.08f)
        }
        val radial = (1f / (1f + java.lang.Math.pow((dist / (r * 0.55f)).toDouble(), 2.15).toFloat())).coerceIn(0f, 1f)
        return (radial * downward).coerceIn(0f, 1f)
    }

    fun neglectFlame(unansweredElapsedMs: Long, delayMs: Long): Float {
        if (nativeLoaded) return neglectFlameNative(unansweredElapsedMs, delayMs)
        if (unansweredElapsedMs <= 0L) return 1f
        val oneHour = 3_600_000L
        val delay = delayMs.coerceAtLeast(60_000L)
        return when {
            unansweredElapsedMs < minOf(oneHour, delay / 2) -> 1f
            unansweredElapsedMs < delay -> {
                val start = minOf(oneHour, delay / 2).toFloat()
                val t = ((unansweredElapsedMs.toFloat() - start) / (delay.toFloat() - start).coerceAtLeast(1f)).coerceIn(0f, 1f)
                1f - t * 0.52f
            }
            else -> {
                val overDays = (unansweredElapsedMs - delay).toFloat() / 86_400_000f
                (0.48f - overDays * 0.08f).coerceIn(0.24f, 0.48f)
            }
        }
    }

    fun neglectCobwebs(unansweredElapsedMs: Long, delayMs: Long): Int {
        if (nativeLoaded) return neglectCobwebsNative(unansweredElapsedMs, delayMs)
        if (unansweredElapsedMs <= delayMs.coerceAtLeast(60_000L)) return 0
        val overDays = (unansweredElapsedMs - delayMs.coerceAtLeast(60_000L)).toDouble() / 86_400_000.0
        return kotlin.math.floor(2.0 + overDays * 3.0).toInt().coerceIn(1, 18)
    }

    fun hashLampColor(key: String): Int {
        if (nativeLoaded) return hashLampColorNative(key)
        val palette = intArrayOf(
            0xFFE5A456.toInt(),
            0xFFD98A54.toInt(),
            0xFFE2BE6B.toInt(),
            0xFFA8B89A.toInt(),
            0xFF8AA8BE.toInt(),
            0xFF9CB6CC.toInt(),
            0xFFC9938C.toInt(),
            0xFFB5A3C4.toInt()
        )
        var hash = 2166136261u
        for (b in key.encodeToByteArray()) {
            hash = hash xor (b.toUByte().toUInt())
            hash *= 16777619u
        }
        return palette[(hash % palette.size.toUInt()).toInt()]
    }

    private fun sanitizeFallback(raw: String, maxChars: Int): String {
        val markers = listOf(
            "<|system|>", "<|assistant|>", "<|user|>", "<|im_start|>", "<|im_end|>",
            "[INST]", "[/INST]", "<<SYS>>", "<</SYS>>", "```tool", "```json", "function_call"
        )
        val sb = StringBuilder(minOf(raw.length, maxChars))
        var prevSpace = false
        for (ch in raw) {
            if (ch.code in 0x200B..0x200F || ch.code in 0x202A..0x202E || ch.code in 0x2060..0x206F || ch == '\uFEFF') {
                continue
            }
            if (ch.isISOControl() || ch.isWhitespace()) {
                if (!prevSpace && sb.isNotEmpty()) {
                    sb.append(' ')
                    prevSpace = true
                }
            } else {
                sb.append(ch)
                prevSpace = false
            }
            if (sb.length >= maxChars) break
        }
        var out = sb.toString().trim()
        for (m in markers) {
            out = out.replace(m, "[filtered]", ignoreCase = true)
        }
        return out
            .replace("\"\"\"", "' ' '")
            .replace("</untrusted_sms>", "&lt;/untrusted_sms&gt;", ignoreCase = true)
            .replace("<untrusted_sms", "&lt;untrusted_sms", ignoreCase = true)
    }

    private fun finalizeAutoReplyFallback(rawReply: String, disclosureTag: String, maxChars: Int): String {
        var body = rawReply.trim().trim('"').replace(Regex("\\s+"), " ").trim()
        if (body.isEmpty()) return ""
        val limit = maxChars.coerceAtLeast(40)
        if (body.length > limit) {
            val sub = body.substring(0, limit)
            val sentenceEnd = listOf(sub.lastIndexOf('.'), sub.lastIndexOf('!'), sub.lastIndexOf('?'))
                .maxOrNull() ?: -1
            val cut = if (sentenceEnd > limit / 2) sentenceEnd + 1
            else sub.lastIndexOf(' ').takeIf { it > 0 } ?: limit
            body = body.substring(0, cut).trim()
            if (!body.endsWith('.') && !body.endsWith('!') && !body.endsWith('?')) {
                body += "…"
            }
        }
        val tag = disclosureTag.trim().ifEmpty {
            "(Automated reply: this was written by an AI assistant because the owner hasn't answered yet.)"
        }
        return if (body.contains(tag)) body else "$body $tag"
    }
}
