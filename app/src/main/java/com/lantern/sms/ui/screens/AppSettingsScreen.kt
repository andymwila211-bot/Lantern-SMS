package com.lantern.sms.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Auto-reply master control
            SectionHeading("Auto-reply", TablerIcons.Stars)
            SettingsGroup {
                ToggleRow(
                    title = "Master auto-reply switch",
                    subtitle = if (settings.masterAutoReplyEnabled) "Active for allow-listed contacts" else "Off",
                    checked = settings.masterAutoReplyEnabled,
                    onCheckedChange = { on -> onUpdateSettings { it.copy(masterAutoReplyEnabled = on) } }
                )

                OutlinedTextField(
                    value = settings.autoReplyDelayMinutes.toString(),
                    onValueChange = { raw ->
                        val parsed = raw.filter { it.isDigit() }.toIntOrNull()
                        if (parsed != null) {
                            onUpdateSettings { it.copy(autoReplyDelayMinutes = parsed.coerceIn(1, 1440)) }
                        }
                    },
                    label = { Text("Delay in minutes (default 240 = 4h; set 1 to test)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                )

                NavRow("Allow-list", "Choose contacts eligible for auto-reply", onOpenAllowList)
                NavRow("AI settings", "Provider profiles, API key, prompts, test connection", onOpenAiSettings)
                NavRow("Activity log", "Sent, failed, and skipped auto-replies", onOpenActivityLog)
                NavRow("Analytics", "Insights and suggestions", onOpenAnalytics)
            }

            SectionHeading("Personal assistant", TablerIcons.Stars)
            SettingsGroup {
                ToggleRow(
                    title = "Limit assistant to allow-listed contacts",
                    checked = settings.assistantAllowListOnly,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(assistantAllowListOnly = v) } }
                )
                ToggleRow(
                    title = "Voice input",
                    checked = settings.assistantSpeechInputEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(assistantSpeechInputEnabled = v) } }
                )
                ToggleRow(
                    title = "Spoken replies",
                    checked = settings.assistantTtsEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(assistantTtsEnabled = v) } }
                )
            }

            SectionHeading("Security", TablerIcons.ShieldCheck)
            SettingsGroup {
                ToggleRow(
                    title = "App lock",
                    checked = settings.appLockEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(appLockEnabled = v) } }
                )
                NavRow(
                    "Diagnostics & error log",
                    "Crash reports, startup warnings, and encryption status",
                    onOpenDiagnostics
                )
            }

            SectionHeading("Lantern scene & display", TablerIcons.Palette)
            SettingsGroup {
                Text(
                    "Theme",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.values().forEach { mode ->
                        FilterChip(
                            modifier = Modifier.weight(1f),
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                Text(
                    "Bubble material",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp)
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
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
                Text(
                    "Layout",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LayoutMode.values().forEach { mode ->
                        FilterChip(
                            modifier = Modifier.weight(1f),
                            selected = settings.layoutMode == mode,
                            onClick = { onUpdateSettings { it.copy(layoutMode = mode) } },
                            label = { Text(mode.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }

                ToggleRow(
                    title = "Match wallpaper colour",
                    checked = settings.dynamicColorEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(dynamicColorEnabled = v) } }
                )
                ToggleRow(
                    title = "Lock scene to night",
                    checked = settings.lockNightScene,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(lockNightScene = v) } }
                )
                ToggleRow(
                    title = "Cobwebs on neglected lamps",
                    checked = settings.cobwebsEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(cobwebsEnabled = v) } }
                )
                ToggleRow(
                    title = "Dust motes inside cone",
                    checked = settings.dustMotesEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(dustMotesEnabled = v) } }
                )
                ToggleRow(
                    title = "Subtle filament flicker",
                    checked = settings.flickerEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(flickerEnabled = v) } }
                )
                ToggleRow(
                    title = "Keep lamp fixed",
                    checked = settings.lampFixed,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(lampFixed = v) } }
                )
                ToggleRow(
                    title = "Enhanced blur",
                    checked = settings.realBlurEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(realBlurEnabled = v) } }
                )
            }

            SectionHeading("Accessibility")
            SettingsGroup {
                ToggleRow(
                    title = "High-contrast solid surfaces",
                    checked = settings.highContrastMode,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(highContrastMode = v) } }
                )
                ToggleRow(
                    title = "Reduced motion",
                    checked = settings.reducedMotion,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(reducedMotion = v) } }
                )
            }

            SectionHeading("Sound & haptics", TablerIcons.Volume)
            SettingsGroup {
                ToggleRow(
                    title = "Lantern sounds",
                    checked = settings.soundEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(soundEnabled = v) } }
                )
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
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
                    onCheckedChange = { v -> onUpdateSettings { it.copy(hapticsEnabled = v) } }
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(LocalLanternPalette.current.surfaceElevated)
            .padding(vertical = 8.dp),
        content = content
    )
}

@Composable
private fun SectionHeading(text: String, icon: ImageVector? = null) {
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
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalLanternPalette.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .heightIn(min = 48.dp),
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
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    val palette = LocalLanternPalette.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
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
