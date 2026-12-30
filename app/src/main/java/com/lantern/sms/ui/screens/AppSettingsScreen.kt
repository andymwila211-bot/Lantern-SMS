package com.lantern.sms.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.LampRowMode
import com.lantern.sms.ui.lantern.BubbleStyle
import com.lantern.sms.data.local.LayoutMode
import com.lantern.sms.data.local.ThemeMode
import com.lantern.sms.ui.components.GlassIconButton
import com.lantern.sms.ui.components.GlassSectionHeader
import com.lantern.sms.ui.components.GlassSurface
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.ArrowLeft
import compose.icons.tablericons.ChevronRight
import compose.icons.tablericons.Palette
import compose.icons.tablericons.ShieldCheck
import compose.icons.tablericons.Stars
import compose.icons.tablericons.Volume

@Composable
fun AppSettingsScreen(
    settings: AppSettingsState,
    onUpdateSettings: ((AppSettingsState) -> AppSettingsState) -> Unit,
    onOpenAllowList: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sceneBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                icon = TablerIcons.ArrowLeft,
                contentDescription = "Back",
                onClick = onBack,
                size = 42.dp,
                iconSize = 19.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary
                )
                Text(
                    text = "Make Lantern work the way you prefer",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true,
            label = { Text("Search settings", color = palette.textSecondary) },
            placeholder = { Text("Try “bubble”, “SIM”, “AI” or “sound”") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                focusedBorderColor = palette.lampAmber,
                unfocusedBorderColor = palette.hairline,
                focusedLabelColor = palette.lampAmber,
                unfocusedLabelColor = palette.textSecondary,
                cursorColor = palette.lampAmber
            )
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Auto-reply master control
            SectionHeading("Auto-reply", TablerIcons.Stars, query)
            ToggleRow(
                title = "Master auto-reply switch",
                subtitle = if (settings.masterAutoReplyEnabled) "Active for allow-listed contacts" else "Off",
                checked = settings.masterAutoReplyEnabled,
                query = query,
                onCheckedChange = { on -> onUpdateSettings { it.copy(masterAutoReplyEnabled = on) } }
            )

            if (query.isEmpty() || "delay minutes timer schedule auto reply".contains(query, ignoreCase = true)) OutlinedTextField(
                value = settings.autoReplyDelayMinutes.toString(),
                onValueChange = { raw ->
                    val parsed = raw.filter { it.isDigit() }.toIntOrNull()
                    if (parsed != null) {
                        onUpdateSettings { it.copy(autoReplyDelayMinutes = parsed.coerceIn(1, 1440)) }
                    }
                },
                label = { Text("Delay in minutes (default 240 = 4h; set 1 to test)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            NavRow("Allow-list", "Choose contacts eligible for auto-reply", onOpenAllowList, query)
            NavRow("AI settings", "Provider profiles, API key, prompts, test connection", onOpenAiSettings, query)
            NavRow("Activity log", "Sent, failed, and skipped auto-replies", onOpenActivityLog, query)
            NavRow("Analytics & ML", "On-device Rust insights and recommendations", onOpenAnalytics, query)

            SectionHeading("Personal assistant", TablerIcons.Stars, query)
            ToggleRow(
                title = "Limit assistant to allow-listed contacts",
                checked = settings.assistantAllowListOnly,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(assistantAllowListOnly = v) } }
            )
            ToggleRow(
                title = "Voice input (SpeechRecognizer)",
                checked = settings.assistantSpeechInputEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(assistantSpeechInputEnabled = v) } }
            )
            ToggleRow(
                title = "Spoken replies (TextToSpeech)",
                checked = settings.assistantTtsEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(assistantTtsEnabled = v) } }
            )

            SectionHeading("Security", TablerIcons.ShieldCheck, query)
            ToggleRow(
                title = "App lock (Biometric / PIN)",
                checked = settings.appLockEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(appLockEnabled = v) } }
            )
            NavRow(
                "Diagnostics & error log",
                "Crash reports, startup warnings, and encryption status",
                onOpenDiagnostics,
                query
            )

            SectionHeading("Lantern scene & display", TablerIcons.Palette, query)
            if (query.isEmpty() || listOf("theme", "light", "dark", "auto").any { it.contains(query, true) } || query.contains("theme")) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.values().forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
            if (query.isEmpty() || "layout split pane screen".contains(query, true)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LayoutMode.values().forEach { mode ->
                    FilterChip(
                        selected = settings.layoutMode == mode,
                        onClick = { onUpdateSettings { it.copy(layoutMode = mode) } },
                        label = { Text(mode.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
            if (query.isEmpty() || "lamp row orbs list".contains(query, true)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LampRowMode.values().forEach { mode ->
                    FilterChip(
                        selected = settings.lampRowMode == mode,
                        onClick = { onUpdateSettings { it.copy(lampRowMode = mode) } },
                        label = { Text(if (mode == LampRowMode.ORBS) "Lamp orbs" else "Plain list") }
                    )
                }
            }
            if (query.isEmpty() || listOf("bubble", "material", "jelly", "wood", "stamp", "rock", "frosted", "bubbles").any { it.contains(query, true) || query.contains(it, true) }) Text(
                text = "Message bubble material",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (query.isEmpty() || listOf("bubble", "material", "jelly", "wood", "stamp", "rock", "frosted", "bubbles").any { it.contains(query, true) || query.contains(it, true) }) Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BubbleStyle.values().forEach { style ->
                    FilterChip(
                        selected = settings.bubbleStyle == style,
                        onClick = { onUpdateSettings { it.copy(bubbleStyle = style) } },
                        label = { Text(style.label) }
                    )
                }
            }

            ToggleRow(
                title = "Dynamic wallpaper accent (Material You)",
                checked = settings.dynamicColorEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(dynamicColorEnabled = v) } }
            )
            ToggleRow(
                title = "Lock scene to night",
                checked = settings.lockNightScene,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(lockNightScene = v) } }
            )
            ToggleRow(
                title = "Cobwebs on neglected lamps",
                checked = settings.cobwebsEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(cobwebsEnabled = v) } }
            )
            ToggleRow(
                title = "Dust motes inside cone",
                checked = settings.dustMotesEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(dustMotesEnabled = v) } }
            )
            ToggleRow(
                title = "Subtle filament flicker",
                checked = settings.flickerEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(flickerEnabled = v) } }
            )
            ToggleRow(
                title = "Keep lamp fixed",
                checked = settings.lampFixed,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(lampFixed = v) } }
            )
            ToggleRow(
                title = "Real blur (off by default for 2 GB RAM)",
                checked = settings.realBlurEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(realBlurEnabled = v) } }
            )

            SectionHeading("Accessibility", query = query)
            ToggleRow(
                title = "High-contrast solid surfaces",
                checked = settings.highContrastMode,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(highContrastMode = v) } }
            )
            ToggleRow(
                title = "Reduced motion",
                checked = settings.reducedMotion,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(reducedMotion = v) } }
            )

            SectionHeading("Sound & haptics", TablerIcons.Volume, query)
            ToggleRow(
                title = "Lantern sounds",
                checked = settings.soundEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(soundEnabled = v) } }
            )
            if (query.isEmpty() || "sound volume".contains(query, true)) Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text(
                    "Sound volume ${(settings.soundVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
                Slider(
                    value = settings.soundVolume,
                    onValueChange = { vol -> onUpdateSettings { it.copy(soundVolume = vol) } }
                )
            }
            ToggleRow(
                title = "Haptic feedback",
                checked = settings.hapticsEnabled,
                query = query,
                onCheckedChange = { v -> onUpdateSettings { it.copy(hapticsEnabled = v) } }
            )
            if (query.isNotEmpty() && !query.split(Regex("\\s+")).all { token ->
                    listOf(
                        "auto-reply", "delay", "allow-list", "activity log", "analytics", "assistant",
                        "voice", "spoken", "security", "diagnostics", "theme", "layout", "lamp",
                        "bubble", "material", "wallpaper", "web", "dust", "blur", "contrast",
                        "motion", "sound", "volume", "haptic", "api", "provider", "profile",
                        "prompt", "encryption", "lock", "master", "switch", "dynamic", "accent", "flicker", "filament", "ai", "feedback", "webs", "fixed", "reduced"
                    ).any { it.contains(token, ignoreCase = true) }
                }) {
                Text(
                    "No settings found for “$query”. Try a different keyword.",
                    color = palette.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionHeading(text: String, icon: ImageVector? = null, query: String = "") {
    val aliases = when (text) {
        "Auto-reply" -> "delay schedule allow-list activity log"
        "Personal assistant" -> "voice speech spoken tts"
        "Security" -> "diagnostics encryption permissions"
        "Lantern scene & display" -> "bubble bubbles material jelly wood stamp rock frosted wallpaper lamp web webs dust blur theme layout dynamic accent flicker filament"
        "Accessibility" -> "contrast reduced motion"
        "Sound & haptics" -> "volume vibration feedback"
        else -> ""
    }
    if (query.isNotBlank() && !query.split(Regex("\\s+")).all { token ->
            text.contains(token, ignoreCase = true) || aliases.contains(token, ignoreCase = true)
        }) return
    GlassSectionHeader(
        title = text,
        icon = icon,
        modifier = Modifier.padding(top = 10.dp)
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    query: String = "",
    onCheckedChange: (Boolean) -> Unit
) {
    if (query.isNotBlank() && !query.split(Regex("\\s+")).all { token -> listOf(title, subtitle.orEmpty()).any { it.contains(token, ignoreCase = true) } }) return
    val palette = LocalLanternPalette.current
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceElevated, RoundedCornerShape(16.dp))
            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                }
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit, query: String = "") {
    if (query.isNotBlank() && !query.split(Regex("\\s+")).all { token -> listOf(title, subtitle).any { it.contains(token, ignoreCase = true) } }) return
    val palette = LocalLanternPalette.current
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceElevated, RoundedCornerShape(16.dp))
            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
            }
            Icon(
                imageVector = TablerIcons.ChevronRight,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
