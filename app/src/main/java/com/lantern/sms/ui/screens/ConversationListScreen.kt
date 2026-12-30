package com.lantern.sms.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.LampRowMode
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.ui.components.EditorialEmptyState
import com.lantern.sms.ui.components.GlassIconButton
import com.lantern.sms.ui.components.GlassSectionHeader
import com.lantern.sms.ui.components.GlassSurface
import com.lantern.sms.ui.components.specularGlassBorder
import com.lantern.sms.ui.lantern.CobwebOverlay
import com.lantern.sms.ui.lantern.HorizontalLampStrip
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.ChartBar
import compose.icons.tablericons.History
import compose.icons.tablericons.Plus
import compose.icons.tablericons.Search
import compose.icons.tablericons.Send
import compose.icons.tablericons.Settings
import compose.icons.tablericons.Stars
import compose.icons.tablericons.X
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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
    var showNewSheet by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val hazeState = rememberHazeState()

    val filtered = remember(conversations, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) conversations
        else conversations.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.address.contains(q, ignoreCase = true) ||
                it.snippet.contains(q, ignoreCase = true)
        }
    }

    val shelf = filtered.filter { it.threadId in allowListedIds }
    val others = filtered.filter { it.threadId !in allowListedIds }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Editorial top header with circular glass controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lantern",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (settings.masterAutoReplyEnabled) palette.lampAmber
                                    else palette.textSecondary.copy(alpha = 0.4f)
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (settings.masterAutoReplyEnabled)
                                "Auto-reply active · ${settings.autoReplyDelayMinutes}m"
                            else "Auto-reply off",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (settings.masterAutoReplyEnabled) palette.lampAmber else palette.textSecondary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showCompactToolbar) {
                        GlassIconButton(
                            icon = TablerIcons.Stars,
                            contentDescription = "Open assistant",
                            tint = palette.aiGlassEdge,
                            accentTint = palette.aiGlassEdge,
                            size = 40.dp,
                            iconSize = 18.dp,
                            hazeState = hazeState,
                            onClick = onOpenAssistant
                        )
                        GlassIconButton(
                            icon = TablerIcons.ChartBar,
                            contentDescription = "Analytics",
                            tint = palette.textSecondary,
                            size = 40.dp,
                            iconSize = 18.dp,
                            hazeState = hazeState,
                            onClick = onOpenAnalytics
                        )
                        GlassIconButton(
                            icon = TablerIcons.History,
                            contentDescription = "AI activity log",
                            tint = palette.textSecondary,
                            size = 40.dp,
                            iconSize = 18.dp,
                            hazeState = hazeState,
                            onClick = onOpenActivityLog
                        )
                        GlassIconButton(
                            icon = TablerIcons.Settings,
                            contentDescription = "Settings",
                            tint = palette.textSecondary,
                            size = 40.dp,
                            iconSize = 18.dp,
                            hazeState = hazeState,
                            onClick = onOpenSettings
                        )
                    } else {
                        GlassIconButton(
                            icon = TablerIcons.History,
                            contentDescription = "AI activity log",
                            tint = palette.textSecondary,
                            size = 40.dp,
                            iconSize = 18.dp,
                            hazeState = hazeState,
                            onClick = onOpenActivityLog
                        )
                    }
                }
            }

            // Keep system/permission notices between identity and discovery controls.
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { topBanner() }

            // Search is the primary discovery control and stays directly above the list.

            if (conversations.isNotEmpty()) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp),
                    hazeState = hazeState
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp)
                            .height(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = TablerIcons.Search,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search contacts or messages…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary.copy(alpha = 0.72f)
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                                cursorBrush = SolidColor(palette.lampAmber),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = TablerIcons.X,
                                    contentDescription = "Clear search",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (showCompactToolbar && settings.lampRowMode == LampRowMode.ORBS && filtered.isNotEmpty()) {
                GlassSectionHeader(
                    title = "Quick lamp access",
                    accent = palette.lampAmber,
                    icon = TablerIcons.Stars,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp)
                )
                HorizontalLampStrip(
                    conversations = filtered,
                    allowListedSet = allowListedIds,
                    selectedThreadId = selectedThreadId,
                    delayMinutes = settings.autoReplyDelayMinutes,
                    cobwebsEnabled = settings.cobwebsEnabled,
                    onSelectConversation = onSelectConversation,
                    bubbleStyle = settings.bubbleStyle
                )
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EditorialEmptyState(
                        icon = if (searchQuery.isNotBlank()) TablerIcons.Search else TablerIcons.Stars,
                        title = if (searchQuery.isNotBlank()) "No matching threads" else "No conversations yet",
                        description = if (searchQuery.isNotBlank()) {
                            "Try another name, phone number, or keyword."
                        } else {
                            "Set Lantern as your default SMS app to import existing messages, or tap + to start a conversation."
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .hazeSource(state = hazeState),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (shelf.isNotEmpty()) {
                        item {
                            GlassSectionHeader(
                                title = "Lantern shelf · allow-listed",
                                accent = palette.lampAmber,
                                icon = TablerIcons.Stars,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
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
                        item {
                            GlassSectionHeader(
                                title = if (shelf.isNotEmpty()) "All conversations" else "Conversations",
                                accent = palette.textSecondary,
                                modifier = Modifier.padding(top = if (shelf.isNotEmpty()) 8.dp else 2.dp, bottom = 2.dp)
                            )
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

        ExtendedFloatingActionButton(
            onClick = { showNewSheet = true },
            shape = RoundedCornerShape(18.dp),
            containerColor = palette.lampAmber,
            contentColor = Color(0xFF1B1105),
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp)
                .border(1.dp, palette.lampCore.copy(alpha = 0.50f), RoundedCornerShape(18.dp)),
            icon = { Icon(TablerIcons.Plus, contentDescription = null, modifier = Modifier.size(20.dp)) },
            text = { Text("New message", style = MaterialTheme.typography.labelLarge) }
        )
    }

    if (showNewSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var recipient by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { showNewSheet = false },
            sheetState = sheetState,
            containerColor = palette.surfaceElevated,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "New message",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
                OutlinedTextField(
                    value = recipient,
                    onValueChange = { recipient = it },
                    label = { Text("Phone number") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Message") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showNewSheet = false }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = recipient.isNotBlank() && body.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            onStartNewMessage(recipient.trim(), body.trim())
                            showNewSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.lampAmber,
                            contentColor = Color(0xFF1B1105)
                        )
                    ) {
                        Icon(TablerIcons.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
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
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(conv.lastTimestampMs))
    }

    val cardShape = RoundedCornerShape(20.dp)
    val bgTint = when {
        isSelected -> palette.surfaceElevated.copy(alpha = 0.96f)
        isAllowListed -> palette.surfaceElevated.copy(alpha = 0.80f)
        else -> palette.surfaceDim.copy(alpha = 0.72f)
    }
    val accent = when {
        isSelected -> baseColor
        isAllowListed -> palette.lampAmber
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(bgTint)
            .border(
                width = if (isSelected) 1.2.dp else 0.9.dp,
                brush = specularGlassBorder(accent = accent, strong = isSelected),
                shape = cardShape
            )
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
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Contact medallion inherits the active bubble material's visual language.
            val materialPair = when (settings.bubbleStyle) {
                com.lantern.sms.ui.lantern.BubbleStyle.FROSTED -> Color(0xFF8BAFC5) to Color(0xFF263B4C)
                com.lantern.sms.ui.lantern.BubbleStyle.JELLY -> Color(0xFF8BE2E8) to Color(0xFF17677A)
                com.lantern.sms.ui.lantern.BubbleStyle.STONE -> Color(0xFFC2C8CE) to Color(0xFF555D66)
                com.lantern.sms.ui.lantern.BubbleStyle.WOOD -> Color(0xFFE0B17C) to Color(0xFF754321)
                com.lantern.sms.ui.lantern.BubbleStyle.STAMP -> Color(0xFFF0DFC0) to Color(0xFF92724D)
            }
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(48.dp)) {
                    val r = size.minDimension / 2f
                    val active = if (isSelected) 1f else 0.92f
                    val (highlight, shadow) = materialPair
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to highlight.copy(alpha = active),
                            0.56f to baseColor.copy(alpha = 0.88f),
                            1f to shadow.copy(alpha = 0.98f)
                        ),
                        radius = r * 0.94f
                    )
                    drawCircle(
                        color = highlight.copy(alpha = if (isSelected) 0.95f else 0.72f),
                        radius = r * 0.94f,
                        style = Stroke(width = if (isSelected) 2.4f else 1.6f)
                    )
                    // Material-specific inner sheen gives the mode a consistent identity.
                    if (settings.bubbleStyle == com.lantern.sms.ui.lantern.BubbleStyle.JELLY ||
                        settings.bubbleStyle == com.lantern.sms.ui.lantern.BubbleStyle.FROSTED) {
                        drawCircle(
                            brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent)),
                            radius = r * 0.72f,
                            center = androidx.compose.ui.geometry.Offset(r * 0.72f, r * 0.56f)
                        )
                    }
                }
                Text(
                    text = conv.displayName.trim().firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF17120D)
                )
            }

            Spacer(Modifier.width(13.dp))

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
                        color = if (conv.unreadCount > 0) palette.lampAmber else palette.textSecondary
                    )
                }
                Spacer(Modifier.height(3.dp))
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
                                .size(22.dp)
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
