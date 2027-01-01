package com.lantern.sms.ui.screens

import com.lantern.sms.domain.ChatHealth
import com.lantern.sms.ui.components.InboxHeader
import com.lantern.sms.ui.components.WoodAvatar
import com.lantern.sms.ui.skins.neglected
import com.lantern.sms.ui.skins.woodBeam
import compose.icons.tablericons.DotsVertical
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import java.util.Calendar
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.lantern.sms.ui.components.EditorialEmptyState
import com.lantern.sms.ui.components.GlassIconButton
import com.lantern.sms.ui.components.GlassSectionHeader
import com.lantern.sms.ui.components.GlassSurface
import com.lantern.sms.ui.components.specularGlassBorder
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
import dev.chrisbanes.haze.HazeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    conversations: List<ConversationEntity>,
    allowListedIds: Set<Long>,
    writtenThreadIds: Set<Long>,
    openedAt: Map<Long, Long>,
    selectedThreadId: Long?,
    settings: AppSettingsState,
    composingNew: Boolean,
    onComposingNewChange: (Boolean) -> Unit,
    onOpenAssistant: () -> Unit,
    topBanner: @Composable () -> Unit = {},
    onSelectConversation: (Long) -> Unit,
    onStartNewMessage: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var searchQuery by remember { mutableStateOf("") }
    val hazeState = remember { HazeState() }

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            InboxHeader(
                autoReplyOn = settings.masterAutoReplyEnabled,
                delayMinutes = settings.autoReplyDelayMinutes,
                onClick = onOpenAssistant
            )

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
                            "Set Lantern as your default SMS app to import existing messages, or tap + on the side to start a conversation."
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .hazeSource(state = hazeState),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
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
                                ownerHasWritten = conv.threadId in writtenThreadIds,
                                openedAtMs = openedAt[conv.threadId] ?: 0L,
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
                                ownerHasWritten = conv.threadId in writtenThreadIds,
                                openedAtMs = openedAt[conv.threadId] ?: 0L,
                                onClick = { onSelectConversation(conv.threadId) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (composingNew) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var recipient by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { onComposingNewChange(false) },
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
                    TextButton(onClick = { onComposingNewChange(false) }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = recipient.isNotBlank() && body.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            onStartNewMessage(recipient.trim(), body.trim())
                            onComposingNewChange(false)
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
    ownerHasWritten: Boolean,
    openedAtMs: Long,
    onClick: () -> Unit
) {
    val palette = LocalLanternPalette.current
    val now = System.currentTimeMillis()
    val service = ChatHealth.isService(conv, ownerHasWritten)
    val waiting = ChatHealth.waitingMs(conv, service, now)
    // services are not people you are neglecting, so they stay clean
    val decay = if (service || !settings.cobwebsEnabled || palette.highContrast) 0
    else ChatHealth.decayStage(ChatHealth.unopenedMs(conv, openedAtMs, now))
    val dateText = remember(conv.lastTimestampMs) { shortTime(conv.lastTimestampMs) }
    val unread = conv.unreadCount > 0

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                // in Wood each conversation is its own short beam
                if (palette.woodGrain) Modifier
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .woodBeam(100 + (conv.threadId % 5).toInt())
                else Modifier
            )
            .background(
                if (isSelected) palette.textPrimary.copy(alpha = 0.08f) else Color.Transparent
            )
            .neglected(stage = decay, seed = 7 + (conv.threadId % 4).toInt())
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 84.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.textPrimary.copy(alpha = 0.07f))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WoodAvatar(name = conv.displayName, size = 50.dp)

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
                            fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium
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
                    val tag = when {
                        service -> "Service · no reply"
                        waiting != null && waiting >= 86_400_000L -> "Waiting ${ChatHealth.age(waiting)}"
                        else -> null
                    }
                    if (tag != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (service) palette.textSecondary else palette.lampAmber
                        )
                    }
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

private fun shortTime(timestampMs: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val pattern = when {
        sameDay -> "HH:mm"
        now.timeInMillis - timestampMs < 6 * 86_400_000L -> "EEE"
        else -> "MMM d"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestampMs))
}
