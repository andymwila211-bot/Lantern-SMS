package com.lantern.sms.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.ArrowLeft
import compose.icons.tablericons.PlayerPause
import compose.icons.tablericons.PlayerPlay
import compose.icons.tablericons.Settings

/** The conversation's top bar: one slim row, so messages keep the screen. */
@Composable
fun ChatHeader(
    title: String,
    subtitle: String,
    showBackButton: Boolean,
    isPaused: Boolean,
    onBack: () -> Unit,
    onTogglePause: () -> Unit,
    onOptions: () -> Unit
) {
    val palette = LocalLanternPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        if (showBackButton) {
            GlassIconButton(
                icon = TablerIcons.ArrowLeft,
                contentDescription = "Back to conversations",
                onClick = onBack,
                size = 44.dp,
                iconSize = 19.dp
            )
            Spacer(Modifier.width(8.dp))
        }
        WoodAvatar(name = title, size = 42.dp)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank() && subtitle != title) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GlassIconButton(
            icon = TablerIcons.Settings,
            contentDescription = "Conversation options",
            tint = palette.textSecondary,
            onClick = onOptions,
            size = 44.dp,
            iconSize = 18.dp
        )
        Spacer(Modifier.width(8.dp))
        GlassIconButton(
            icon = if (isPaused) TablerIcons.PlayerPlay else TablerIcons.PlayerPause,
            contentDescription = if (isPaused) "Resume auto-reply for this conversation" else "Pause auto-reply for this conversation",
            tint = if (isPaused) palette.lampAmber else palette.textSecondary,
            accentTint = if (isPaused) palette.lampAmber else null,
            onClick = onTogglePause,
            size = 44.dp,
            iconSize = 18.dp
        )
    }
}
