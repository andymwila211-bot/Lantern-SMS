package com.lantern.sms.ui.lantern

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.lantern.sms.ui.components.GlassIconButton
import compose.icons.TablerIcons
import compose.icons.tablericons.ChartBar
import compose.icons.tablericons.Settings
import compose.icons.tablericons.Stars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.ui.theme.LocalLanternPalette

@Composable
fun LampOrbButton(
    conv: ConversationEntity,
    isSelected: Boolean,
    isAllowListed: Boolean,
    delayMinutes: Int,
    cobwebsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val baseArgb = conv.customLampColor ?: LanternNative.hashLampColor(conv.displayName)
    val now = remember(conv.lastTimestampMs, conv.unansweredSinceMs, conv.lastAiFlickerMs) {
        System.currentTimeMillis()
    }
    val recentAiFlicker = (now - conv.lastAiFlickerMs) in 0L..8_000L
    val lampColor = if (recentAiFlicker) palette.aiGlassEdge else Color(baseArgb)

    val unansweredMs = if (conv.lastMessageIsIncoming && conv.unansweredSinceMs != null) {
        (now - conv.unansweredSinceMs).coerceAtLeast(0L)
    } else 0L
    val delayMs = delayMinutes.coerceAtLeast(1) * 60_000L
    val flame = remember(unansweredMs, delayMs) { LanternNative.neglectFlame(unansweredMs, delayMs) }
    val cobwebs = remember(cobwebsEnabled, unansweredMs, delayMs) {
        if (cobwebsEnabled) LanternNative.neglectCobwebs(unansweredMs, delayMs) else 0
    }

    val orbSize = if (isSelected) 54.dp else if (isAllowListed) 48.dp else 44.dp
    val initial = conv.displayName.trim().firstOrNull()?.uppercase() ?: "?"

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .semantics {
                selected = isSelected
                contentDescription = "${conv.displayName}${if (conv.unreadCount > 0) ", ${conv.unreadCount} unread" else ""}${if (isAllowListed) ", allow-listed" else ""}"
            }
    ) {
        Box(
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center
        ) {
            Spacer(
                modifier = Modifier
                    .size(orbSize)
                    .drawWithCache {
                        val radius = size.minDimension * 0.5f
                        val intensity = when {
                            isSelected -> 1.0f
                            isAllowListed -> 0.80f * flame
                            else -> 0.48f * flame
                        }.coerceIn(0.22f, 1.0f)
                        val haloRadius = radius * 1.18f
                        val orbRadius = radius * 0.82f
                        val haloBrush = Brush.radialGradient(
                            0f to lampColor.copy(alpha = 0.45f * intensity),
                            1f to Color.Transparent
                        )
                        val orbBrush = Brush.radialGradient(
                            0f to palette.lampCore.copy(alpha = 0.85f * intensity),
                            0.55f to lampColor.copy(alpha = 0.90f * intensity),
                            1f to Color(0xFF15141A).copy(alpha = if (palette.isLight) 0.25f else 0.7f),
                            center = Offset(center.x - 2f, center.y - 2f),
                            radius = orbRadius
                        )
                        val fireflyColor = if (recentAiFlicker) palette.aiGlassEdge else palette.lampCore
                        val fireflyCount = conv.unreadCount.coerceAtMost(3)
                        onDrawBehind {
                            if (!palette.highContrast) {
                                drawCircle(brush = haloBrush, radius = haloRadius)
                            }
                            drawCircle(brush = orbBrush, radius = orbRadius)
                            for (i in 0 until fireflyCount) {
                                val angle = -0.7f + i * 0.55f
                                drawCircle(
                                    color = fireflyColor,
                                    radius = 3.2f,
                                    center = Offset(
                                        center.x + kotlin.math.cos(angle) * (radius * 0.95f),
                                        center.y + kotlin.math.sin(angle) * (radius * 0.95f)
                                    )
                                )
                            }
                        }
                    }
            )

            if (cobwebs > 0 && !palette.highContrast) {
                CobwebOverlay(
                    strandCount = cobwebs,
                    swayPhase = (conv.threadId % 10) * 0.5f,
                    modifier = Modifier.size(orbSize)
                )
            }

            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (palette.isLight) Color(0xFF21160B) else Color(0xFF181006)
            )
        }

        Text(
            text = conv.displayName.substringBefore(' '),
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun VerticalLampRail(
    conversations: List<ConversationEntity>,
    allowListedSet: Set<Long>,
    selectedThreadId: Long?,
    delayMinutes: Int,
    cobwebsEnabled: Boolean,
    masterAutoReplyOn: Boolean,
    onSelectConversation: (Long) -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val shelf = conversations.filter { it.threadId in allowListedSet }
    val others = conversations.filter { it.threadId !in allowListedSet }

    Column(
        modifier = modifier
            .width(80.dp)
            .fillMaxHeight()
            .background(palette.surfaceDim.copy(alpha = if (palette.highContrast) 1f else 0.72f))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        GlassIconButton(
            icon = TablerIcons.Stars,
            contentDescription = "Open personal assistant",
            tint = palette.aiGlassEdge,
            accentTint = palette.aiGlassEdge,
            size = 46.dp,
            iconSize = 21.dp,
            onClick = onOpenAssistant
        )

        if (masterAutoReplyOn) {
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(palette.lampAmber)
                    .semantics { contentDescription = "AI auto-reply is active" }
            )
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (shelf.isNotEmpty()) {
                item {
                    Text(
                        text = "Shelf",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.lampAmber.copy(alpha = 0.8f)
                    )
                }
                items(shelf, key = { "shelf_${it.threadId}" }) { conv ->
                    LampOrbButton(
                        conv = conv,
                        isSelected = conv.threadId == selectedThreadId,
                        isAllowListed = true,
                        delayMinutes = delayMinutes,
                        cobwebsEnabled = cobwebsEnabled,
                        onClick = { onSelectConversation(conv.threadId) }
                    )
                }
            }
            if (others.isNotEmpty()) {
                items(others, key = { "other_${it.threadId}" }) { conv ->
                    LampOrbButton(
                        conv = conv,
                        isSelected = conv.threadId == selectedThreadId,
                        isAllowListed = false,
                        delayMinutes = delayMinutes,
                        cobwebsEnabled = cobwebsEnabled,
                        onClick = { onSelectConversation(conv.threadId) }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        GlassIconButton(
            icon = TablerIcons.ChartBar,
            contentDescription = "Open messaging analytics",
            tint = palette.textSecondary,
            size = 42.dp,
            iconSize = 19.dp,
            onClick = onOpenAnalytics
        )
        Spacer(Modifier.height(8.dp))
        GlassIconButton(
            icon = TablerIcons.Settings,
            contentDescription = "Open settings",
            tint = palette.textSecondary,
            size = 42.dp,
            iconSize = 19.dp,
            onClick = onOpenSettings
        )
    }
}

@Composable
fun HorizontalLampStrip(
    conversations: List<ConversationEntity>,
    allowListedSet: Set<Long>,
    selectedThreadId: Long?,
    delayMinutes: Int,
    cobwebsEnabled: Boolean,
    onSelectConversation: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val ordered = conversations.sortedByDescending { it.threadId in allowListedSet }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ordered, key = { it.threadId }) { conv ->
            LampOrbButton(
                conv = conv,
                isSelected = conv.threadId == selectedThreadId,
                isAllowListed = conv.threadId in allowListedSet,
                delayMinutes = delayMinutes,
                cobwebsEnabled = cobwebsEnabled,
                onClick = { onSelectConversation(conv.threadId) }
            )
        }
    }
}
