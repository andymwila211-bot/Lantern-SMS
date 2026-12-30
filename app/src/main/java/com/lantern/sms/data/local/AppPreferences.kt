package com.lantern.sms.data.local

import android.content.Context
import android.content.SharedPreferences
import com.lantern.sms.R
import com.lantern.sms.ui.lantern.BubbleStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { DARK, LIGHT, AUTO }
enum class LayoutMode { AUTO, SINGLE_PANE, SPLIT_VIEW }
enum class LampRowMode { ORBS, PLAIN_LIST }

data class AppSettingsState(
    val masterAutoReplyEnabled: Boolean = false,
    val autoReplyDelayMinutes: Int = 240,
    val ownerName: String = "the owner",
    val disclosureTemplate: String = "",
    val systemPrompt: String = "",
    val assistantSystemPrompt: String = "",
    val assistantAllowListOnly: Boolean = false,
    val assistantSpeechInputEnabled: Boolean = true,
    val assistantTtsEnabled: Boolean = false,
    val assistantHighThinking: Boolean = false,
    val assistantModelOverride: String = "", // empty = active profile model
    val appLockEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColorEnabled: Boolean = false,
    val lockNightScene: Boolean = false,
    val layoutMode: LayoutMode = LayoutMode.AUTO,
    val lampRowMode: LampRowMode = LampRowMode.ORBS,
    val bubbleStyle: BubbleStyle = BubbleStyle.JELLY,
    val cobwebsEnabled: Boolean = true,
    val dustMotesEnabled: Boolean = true,
    val flickerEnabled: Boolean = true,
    val lampFixed: Boolean = false,
    val realBlurEnabled: Boolean = false,
    val highContrastMode: Boolean = false,
    val reducedMotion: Boolean = false,
    val soundEnabled: Boolean = true,
    val soundVolume: Float = 0.6f,
    val hapticsEnabled: Boolean = true,
    val historyImported: Boolean = false
) {
    fun resolvedDisclosureTag(): String {
        val raw = disclosureTemplate.trim()
        val fallback = "(Automated reply: this was written by an AI assistant for ${ownerName.ifBlank { "the owner" }} because they haven't answered yet.)"
        return raw.ifEmpty { fallback }
    }
}

class AppPreferences(private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private val defaultDisclosure: String
        get() = context.getString(R.string.default_disclosure_tag, "the owner")

    private val defaultSystemPrompt: String
        get() = context.getString(R.string.default_system_prompt)

    private val defaultAssistantPrompt: String
        get() = context.getString(R.string.default_assistant_prompt)

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    private fun loadState(): AppSettingsState {
        return AppSettingsState(
            masterAutoReplyEnabled = prefs.getBoolean("master_auto_reply", false),
            autoReplyDelayMinutes = prefs.getInt("delay_minutes", 240).coerceIn(1, 1440),
            ownerName = prefs.getString("owner_name", "the owner") ?: "the owner",
            disclosureTemplate = prefs.getString("disclosure_tag", defaultDisclosure)
                ?.takeIf { it.isNotBlank() } ?: defaultDisclosure,
            systemPrompt = prefs.getString("system_prompt", defaultSystemPrompt)
                ?.takeIf { it.isNotBlank() } ?: defaultSystemPrompt,
            assistantSystemPrompt = prefs.getString("assistant_system_prompt", defaultAssistantPrompt)
                ?.takeIf { it.isNotBlank() } ?: defaultAssistantPrompt,
            assistantAllowListOnly = prefs.getBoolean("assistant_allow_only", false),
            assistantSpeechInputEnabled = prefs.getBoolean("assistant_stt", true),
            assistantTtsEnabled = prefs.getBoolean("assistant_tts", false),
            assistantHighThinking = prefs.getBoolean("assistant_high_thinking", false),
            assistantModelOverride = prefs.getString("assistant_model_override", "") ?: "",
            appLockEnabled = prefs.getBoolean("app_lock", false),
            themeMode = runCatching {
                ThemeMode.valueOf((prefs.getString("theme_mode", ThemeMode.DARK.name) ?: ThemeMode.DARK.name))
            }.getOrDefault(ThemeMode.DARK),
            dynamicColorEnabled = prefs.getBoolean("dynamic_color", false),
            lockNightScene = prefs.getBoolean("lock_night_scene", false),
            layoutMode = runCatching {
                LayoutMode.valueOf((prefs.getString("layout_mode", LayoutMode.AUTO.name) ?: LayoutMode.AUTO.name))
            }.getOrDefault(LayoutMode.AUTO),
            lampRowMode = runCatching {
                LampRowMode.valueOf((prefs.getString("lamp_row_mode", LampRowMode.ORBS.name) ?: LampRowMode.ORBS.name))
            }.getOrDefault(LampRowMode.ORBS),
            bubbleStyle = runCatching {
                BubbleStyle.valueOf((prefs.getString("bubble_style", prefs.getString("bubble_material", null)) ?: BubbleStyle.JELLY.name))
            }.getOrDefault(BubbleStyle.JELLY),
            cobwebsEnabled = prefs.getBoolean("cobwebs", true),
            dustMotesEnabled = prefs.getBoolean("dust_motes", true),
            flickerEnabled = prefs.getBoolean("flicker", true),
            lampFixed = prefs.getBoolean("lamp_fixed", false),
            realBlurEnabled = prefs.getBoolean("real_blur", false),
            highContrastMode = prefs.getBoolean("high_contrast", false),
            reducedMotion = prefs.getBoolean("reduced_motion", false),
            soundEnabled = prefs.getBoolean("sound_enabled", true),
            soundVolume = prefs.getFloat("sound_volume", 0.6f).coerceIn(0f, 1f),
            hapticsEnabled = prefs.getBoolean("haptics_enabled", true),
            historyImported = prefs.getBoolean("history_imported", false)
        )
    }

    fun update(block: (AppSettingsState) -> AppSettingsState) {
        val nextRaw = block(_state.value)
        // Enforce mandatory non-empty disclosure tag.
        val next = nextRaw.copy(
            disclosureTemplate = nextRaw.disclosureTemplate.trim().ifEmpty { defaultDisclosure },
            autoReplyDelayMinutes = nextRaw.autoReplyDelayMinutes.coerceIn(1, 1440),
            soundVolume = nextRaw.soundVolume.coerceIn(0f, 1f)
        )
        prefs.edit()
            .putBoolean("master_auto_reply", next.masterAutoReplyEnabled)
            .putInt("delay_minutes", next.autoReplyDelayMinutes)
            .putString("owner_name", next.ownerName)
            .putString("disclosure_tag", next.disclosureTemplate)
            .putString("system_prompt", next.systemPrompt)
            .putString("assistant_system_prompt", next.assistantSystemPrompt)
            .putBoolean("assistant_allow_only", next.assistantAllowListOnly)
            .putBoolean("assistant_stt", next.assistantSpeechInputEnabled)
            .putBoolean("assistant_tts", next.assistantTtsEnabled)
            .putBoolean("assistant_high_thinking", next.assistantHighThinking)
            .putString("assistant_model_override", next.assistantModelOverride)
            .putBoolean("app_lock", next.appLockEnabled)
            .putString("theme_mode", next.themeMode.name)
            .putBoolean("dynamic_color", next.dynamicColorEnabled)
            .putBoolean("lock_night_scene", next.lockNightScene)
            .putString("layout_mode", next.layoutMode.name)
            .putString("lamp_row_mode", next.lampRowMode.name)
            .putString("bubble_style", next.bubbleStyle.name)
            .putBoolean("cobwebs", next.cobwebsEnabled)
            .putBoolean("dust_motes", next.dustMotesEnabled)
            .putBoolean("flicker", next.flickerEnabled)
            .putBoolean("lamp_fixed", next.lampFixed)
            .putBoolean("real_blur", next.realBlurEnabled)
            .putBoolean("high_contrast", next.highContrastMode)
            .putBoolean("reduced_motion", next.reducedMotion)
            .putBoolean("sound_enabled", next.soundEnabled)
            .putFloat("sound_volume", next.soundVolume)
            .putBoolean("haptics_enabled", next.hapticsEnabled)
            .putBoolean("history_imported", next.historyImported)
            .apply()
        _state.value = next
    }

    fun defaultSystemPromptText(): String = defaultSystemPrompt
    fun defaultDisclosureFor(ownerName: String): String =
        context.getString(R.string.default_disclosure_tag, ownerName.ifBlank { "the owner" })

    companion object {
        private const val FILE_NAME = "lantern_settings"
    }
}
