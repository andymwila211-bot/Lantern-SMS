package com.lantern.sms.network

import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ProviderProfileEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports and imports AI configuration & provider profiles as JSON.
 * API keys are strictly NEVER included in exported JSON.
 */
object SettingsExportImport {

    fun exportToJson(
        settings: AppSettingsState,
        profiles: List<ProviderProfileEntity>
    ): String {
        val root = JSONObject().apply {
            put("format", "lantern_sms_ai_settings_v1")
            put("exportedAtMs", System.currentTimeMillis())
            put("note", "API keys are intentionally excluded from this export.")
            put("settings", JSONObject().apply {
                put("masterAutoReplyEnabled", settings.masterAutoReplyEnabled)
                put("autoReplyDelayMinutes", settings.autoReplyDelayMinutes)
                put("ownerName", settings.ownerName)
                put("disclosureTemplate", settings.disclosureTemplate)
                put("systemPrompt", settings.systemPrompt)
                put("assistantSystemPrompt", settings.assistantSystemPrompt)
                put("assistantAllowListOnly", settings.assistantAllowListOnly)
                put("assistantSpeechInputEnabled", settings.assistantSpeechInputEnabled)
                put("assistantTtsEnabled", settings.assistantTtsEnabled)
                put("assistantHighThinking", settings.assistantHighThinking)
                put("assistantModelOverride", settings.assistantModelOverride)
            })
            val arr = JSONArray()
            for (p in profiles) {
                arr.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("baseUrl", p.baseUrl)
                    put("modelName", p.modelName)
                    put("temperature", p.temperature.toDouble())
                    put("maxOutputTokens", p.maxOutputTokens)
                    put("timeoutSeconds", p.timeoutSeconds)
                    put("contextMessageCount", p.contextMessageCount)
                    put("supportsToolCalling", p.supportsToolCalling)
                    put("isActive", p.isActive)
                    put("isFallback", p.isFallback)
                })
            }
            put("profiles", arr)
        }
        return root.toString(2)
    }

    data class ImportedBundle(
        val settingsPatch: (AppSettingsState) -> AppSettingsState,
        val profiles: List<ProviderProfileEntity>
    )

    fun importFromJson(rawJson: String): Result<ImportedBundle> = runCatching {
        val root = JSONObject(rawJson)
        val s = root.optJSONObject("settings")
        val patch: (AppSettingsState) -> AppSettingsState = { current ->
            if (s == null) current
            else current.copy(
                masterAutoReplyEnabled = s.optBoolean("masterAutoReplyEnabled", current.masterAutoReplyEnabled),
                autoReplyDelayMinutes = s.optInt("autoReplyDelayMinutes", current.autoReplyDelayMinutes).coerceIn(1, 1440),
                ownerName = s.optString("ownerName", current.ownerName),
                disclosureTemplate = s.optString("disclosureTemplate", current.disclosureTemplate)
                    .trim().ifEmpty { current.disclosureTemplate },
                systemPrompt = s.optString("systemPrompt", current.systemPrompt)
                    .trim().ifEmpty { current.systemPrompt },
                assistantSystemPrompt = s.optString("assistantSystemPrompt", current.assistantSystemPrompt)
                    .trim().ifEmpty { current.assistantSystemPrompt },
                assistantAllowListOnly = s.optBoolean("assistantAllowListOnly", current.assistantAllowListOnly),
                assistantSpeechInputEnabled = s.optBoolean("assistantSpeechInputEnabled", current.assistantSpeechInputEnabled),
                assistantTtsEnabled = s.optBoolean("assistantTtsEnabled", current.assistantTtsEnabled),
                assistantHighThinking = s.optBoolean("assistantHighThinking", current.assistantHighThinking),
                assistantModelOverride = s.optString("assistantModelOverride", current.assistantModelOverride)
            )
        }

        val profiles = ArrayList<ProviderProfileEntity>()
        val arr = root.optJSONArray("profiles")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val baseUrl = o.optString("baseUrl").trim()
                if (!baseUrl.startsWith("https://")) continue
                val id = o.optString("id").trim().ifEmpty { "imported_$i" }
                profiles.add(
                    ProviderProfileEntity(
                        id = id,
                        name = o.optString("name", "Imported Profile").trim().ifEmpty { "Imported Profile" },
                        baseUrl = baseUrl,
                        modelName = o.optString("modelName", "gemini-helium").trim().ifEmpty { "gemini-helium" },
                        temperature = o.optDouble("temperature", 0.4).toFloat().coerceIn(0f, 2f),
                        maxOutputTokens = o.optInt("maxOutputTokens", 256).coerceIn(16, 16384),
                        timeoutSeconds = o.optInt("timeoutSeconds", 25).coerceIn(5, 180),
                        contextMessageCount = o.optInt("contextMessageCount", 10).coerceIn(1, 50),
                        supportsToolCalling = o.optBoolean("supportsToolCalling", true),
                        isActive = o.optBoolean("isActive", false),
                        isFallback = o.optBoolean("isFallback", false)
                    )
                )
            }
        }
        ImportedBundle(patch, profiles)
    }
}
