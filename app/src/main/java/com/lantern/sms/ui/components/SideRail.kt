package com.lantern.sms.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lantern.sms.ui.skins.woodBeam
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.ChartBar
import compose.icons.tablericons.History
import compose.icons.tablericons.Plus
import compose.icons.tablericons.Settings

@Composable
fun SideRail(
    onNewMessage: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalLanternPalette.current
    Column(
        modifier = Modifier
            .width(72.dp)
            .fillMaxHeight()
            .background(palette.surfaceDim)
            .woodBeam(31)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlassIconButton(
            icon = TablerIcons.Plus,
            contentDescription = "New message",
            tint = palette.lampAmber,
            accentTint = palette.lampAmber,
            size = 48.dp,
            iconSize = 22.dp,
            onClick = onNewMessage
        )
        Spacer(Modifier.weight(1f))
        GlassIconButton(TablerIcons.History, "Open AI activity log", onOpenActivityLog, tint = palette.textSecondary, size = 44.dp, iconSize = 19.dp)
        Spacer(Modifier.height(8.dp))
        GlassIconButton(TablerIcons.ChartBar, "Open analytics", onOpenAnalytics, tint = palette.textSecondary, size = 44.dp, iconSize = 19.dp)
        Spacer(Modifier.height(8.dp))
        GlassIconButton(TablerIcons.Settings, "Open settings", onOpenSettings, tint = palette.textSecondary, size = 44.dp, iconSize = 19.dp)
    }
}
