package com.lantern.sms.ui.screens

import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.LampRowMode
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.ui.lantern.CobwebOverlay
import com.lantern.sms.ui.lantern.HorizontalLampStrip
import com.lantern.sms.ui.theme.LocalLanternPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConversationListScreen(
    conversations: List<ConversationEntity>,
    allowListedIds: Set<Long>,
    selectedThreadId: Long?,
    settings: AppSettingsState,
    showCompactToolbar: Boolean,
    topBanner: @Composable () -> Unit = {},
    onSelectConversation: (Long) -> Unit,
    onStartNewMessage: (String, String) -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var showNewDialog by remember { mutableStateOf(false) }

    val shelf = conversations.filter { it.threadId in allowListedIds }
    val others = conversations.filter { it.threadId !in allowListedIds }

    Box(modifier = modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal scene header without heavy chrome
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lantern",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.textPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (settings.masterAutoReplyEnabled) palette.lampAmber
                                    else palette.textSecondary.copy(alpha = 0.4f)
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (settings.masterAutoReplyEnabled)
                                "Auto-reply on (${settings.autoReplyDelayMinutes}m)"
                            else "Auto-reply off",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (settings.masterAutoReplyEnabled) palette.lampAmber else palette.textSecondary
                        )
                    }
                }

                if (showCompactToolbar) {
                    IconButton(onClick = onOpenAssistant, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, "Open assistant", tint = palette.aiGlassEdge)
                    }
                    IconButton(onClick = onOpenAnalytics, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.BarChart, "Analytics", tint = palette.textSecondary)
                    }
                    IconButton(onClick = onOpenActivityLog, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.History, "AI activity log", tint = palette.textSecondary)
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Settings, "Settings", tint = palette.textSecondary)
                    }
                } else {
                    IconButton(onClick = onOpenActivityLog, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.History, "AI activity log", tint = palette.textSecondary)
                    }
                }
            }

            topBanner()

            if (showCompactToolbar && settings.lampRowMode == LampRowMode.ORBS && conversations.isNotEmpty()) {
                HorizontalLampStrip(
                    conversations = conversations,
                    allowListedSet = allowListedIds,
                    selectedThreadId = selectedThreadId,
                    delayMinutes = settings.autoReplyDelayMinutes,
                    cobwebsEnabled = settings.cobwebsEnabled,
                    onSelectConversation = onSelectConversation
                )
            }

            if (conversations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No conversations yet",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Set Lantern as your default SMS app to import existing messages, or tap + to send a message.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (shelf.isNotEmpty()) {
                        item {
                            Text(
                                text = "Lantern shelf (allow-listed)",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.lampAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        items(shelf, key = { "list_shelf_${it.threadId}" }) { conv ->
                            ConversationRowCard(
                                conv = conv,
                                isSelected = conv.threadId == selectedThreadId,
                                isAllowListed = true,
                                settings = settings,
                                onClick = { onSelectConversation(conv.threadId) }
                            )
                        }
                    }

                    if (others.isNotEmpty()) {
                        if (shelf.isNotEmpty()) {
                            item {
                                Text(
                                    text = "All conversations",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        items(others, key = { "list_other_${it.threadId}" }) { conv ->
                            ConversationRowCard(
                                conv = conv,
                                isSelected = conv.threadId == selectedThreadId,
                                isAllowListed = false,
                                settings = settings,
                                onClick = { onSelectConversation(conv.threadId) }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewDialog = true },
            containerColor = palette.lampAmber,
            contentColor = Color(0xFF1B1105),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "New SMS message")
        }
    }

    if (showNewDialog) {
        var recipient by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            containerColor = palette.surfaceElevated,
            title = { Text("New message", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = recipient,
                        onValueChange = { recipient = it },
                        label = { Text("Phone number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Message") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = recipient.isNotBlank() && body.isNotBlank(),
                    onClick = {
                        onStartNewMessage(recipient.trim(), body.trim())
                        showNewDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.lampAmber,
                        contentColor = Color(0xFF1B1105)
                    )
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ConversationRowCard(
    conv: ConversationEntity,
    isSelected: Boolean,
    isAllowListed: Boolean,
    settings: AppSettingsState,
    onClick: () -> Unit
) {
    val palette = LocalLanternPalette.current
    val now = System.currentTimeMillis()
    val recentAiFlicker = (now - conv.lastAiFlickerMs) in 0L..8_000L
    val baseColor = if (recentAiFlicker) palette.aiGlassEdge
    else Color(conv.customLampColor ?: LanternNative.hashLampColor(conv.displayName))

    val unansweredMs = if (conv.lastMessageIsIncoming && conv.unansweredSinceMs != null) {
        (now - conv.unansweredSinceMs).coerceAtLeast(0L)
    } else 0L
    val delayMs = settings.autoReplyDelayMinutes.coerceAtLeast(1) * 60_000L
    val flame = LanternNative.neglectFlame(unansweredMs, delayMs)
    val cobwebs = if (settings.cobwebsEnabled) LanternNative.neglectCobwebs(unansweredMs, delayMs) else 0

    val dateText = remember(conv.lastTimestampMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(conv.lastTimestampMs))
    }

    val bg = when {
        isSelected -> palette.surfaceElevated.copy(alpha = 0.96f)
        isAllowListed -> palette.surfaceElevated.copy(alpha = 0.72f)
        else -> palette.surfaceDim.copy(alpha = 0.65f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick)
    ) {
        if (cobwebs > 0 && !palette.highContrast) {
            CobwebOverlay(
                strandCount = cobwebs,
                swayPhase = (conv.threadId % 7) * 0.6f,
                modifier = Modifier.matchParentSize()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Small dim/lit contact orb
            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(44.dp)) {
                    val alpha = if (isAllowListed || isSelected) 0.95f * flame else 0.58f * flame
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to palette.lampCore.copy(alpha = 0.8f * alpha),
                            0.6f to baseColor.copy(alpha = 0.9f * alpha),
                            1f to baseColor.copy(alpha = 0.25f * alpha)
                        )
                    )
                }
                Text(
                    text = conv.displayName.trim().firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color(0xFF1A1106)
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = conv.displayName,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (conv.unreadCount > 0) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = conv.snippet.ifBlank { "No messages yet" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (conv.unreadCount > 0) palette.textPrimary else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (conv.autoReplyPaused) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    if (conv.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(palette.lampAmber),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = conv.unreadCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFF1A1106)
                            )
                        }
                    }
                }
            }
        }
    }
}
