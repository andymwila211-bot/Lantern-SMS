package com.lantern.sms.ui.screens

import com.lantern.sms.domain.ChatHealth
import androidx.compose.foundation.layout.navigationBarsPadding
import com.lantern.sms.ui.components.ChatHeader
import com.lantern.sms.ui.skins.woodBeam
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.statusBarsPadding
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.itemsIndexed
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.ui.components.specularGlassBorder
import com.lantern.sms.ui.lantern.FrostedGlassBubble
import com.lantern.sms.ui.lantern.PrefetchBubbles
import com.lantern.sms.ui.lantern.LanternComposer
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeState

@Composable
fun ConversationScreen(
    conversation: ConversationEntity,
    messages: List<MessageEntity>,
    initialDraft: String = "",
    onDraftChanged: (String) -> Unit = {},
    settings: AppSettingsState,
    isAllowListed: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSendSms: (String, (Boolean) -> Unit) -> Unit,
    onSendMms: (String?, Uri, (Boolean) -> Unit) -> Unit,
    onTogglePause: () -> Unit,
    onToggleAssistantTrusted: (Boolean) -> Unit,
    onRetryFailed: ((MessageEntity) -> Unit)? = null,
    onUndoPending: ((MessageEntity) -> Unit)? = null,
    onLoadOlderMessages: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var draft by rememberSaveable(conversation.threadId) { mutableStateOf(initialDraft) }
    var hasLocalDraftEdits by rememberSaveable(conversation.threadId) { mutableStateOf(false) }
    var sendLocked by rememberSaveable(conversation.threadId) { mutableStateOf(false) }
    LaunchedEffect(conversation.threadId, initialDraft) {
        if (!hasLocalDraftEdits && draft != initialDraft) draft = initialDraft
    }
    var showOptions by remember { mutableStateOf(false) }
    val hazeState = remember { HazeState() }

    val listState = rememberLazyListState()
    var initialPositioned by remember(conversation.threadId) { mutableStateOf(false) }
    LaunchedEffect(conversation.threadId, listState) {
        snapshotFlow { if (initialPositioned) listState.firstVisibleItemIndex else Int.MAX_VALUE }
            .distinctUntilChanged()
            .filter { it <= 1 }
            .collect { onLoadOlderMessages() }
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            if (!initialPositioned) {
                // Open at the newest message; history pagination is triggered only
                // after the owner intentionally scrolls back to the top.
                listState.scrollToItem(messages.lastIndex)
                initialPositioned = true
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                val nearBottom = lastVisible >= (messages.lastIndex - 3).coerceAtLeast(0)
                if (nearBottom) listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null && !sendLocked) {
            sendLocked = true
            val submittedDraft = draft
            onSendMms(submittedDraft.trim().takeIf { it.isNotEmpty() }, uri) { queued ->
                if (queued) {
                    draft = ""
                    hasLocalDraftEdits = false
                    onDraftChanged("")
                } else {
                    sendLocked = false
                    draft = submittedDraft
                    hasLocalDraftEdits = true
                    onDraftChanged(submittedDraft)
                }
            }
        }
    }

    val subtitle = buildString {
        append(conversation.address)
        if (isAllowListed) append(" • Allow-listed")
        if (conversation.autoReplyPaused) append(" • Auto-reply paused")
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            var overlayHeaderHeightPx by remember(conversation.threadId) { mutableIntStateOf(0) }
            val density = LocalDensity.current
            val headerTopPadding = with(density) { overlayHeaderHeightPx.toDp() }

            // The message viewport extends behind the fixed header. Its top padding
            // only establishes the initial resting position; scrolling carries older
            // bubbles underneath the translucent header instead of clipping them.
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                PrefetchBubbles(messages, listState)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp,
                        top = if (overlayHeaderHeightPx > 0) headerTopPadding + 12.dp else 96.dp,
                        bottom = 18.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                    val previous = messages.getOrNull(index - 1)
                    val day = dayLabel(msg.timestampMs)
                    Column {
                        if (previous == null || dayLabel(previous.timestampMs) != day) {
                            Text(
                                text = day,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                            )
                        } else if (previous.isIncoming != msg.isIncoming) {
                            Spacer(Modifier.height(12.dp))
                        }
                        FrostedGlassBubble(
                            message = msg,
                            reducedMotion = settings.reducedMotion,
                            onRetryFailed = onRetryFailed,
                            onUndoPending = onUndoPending
                        )
                    }
                }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .then(
                            if (palette.woodGrain) Modifier.woodBeam(61)
                            else Modifier.background(palette.sceneBackground)
                        )
                        .onGloballyPositioned { overlayHeaderHeightPx = it.size.height }
                ) {
                    ChatHeader(
                        title = conversation.displayName,
                        subtitle = subtitle,
                        showBackButton = showBackButton,
                        isPaused = conversation.autoReplyPaused,
                        onBack = onBack,
                        onTogglePause = onTogglePause,
                        onOptions = { showOptions = true }
                    )
                }
            }

            // The composer is a persistent action area, visually separated from history.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.textSecondary.copy(alpha = 0.12f))
            )
            if (ChatHealth.cannotReceive(conversation.address)) Text(
                text = "${conversation.displayName} is a service and can't receive replies.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().woodBeam(73).navigationBarsPadding().padding(16.dp)
            ) else LanternComposer(
                modifier = Modifier.woodBeam(73),
                text = draft,
                placeholder = "Write a message…",
                onTextChange = {
                    draft = it
                    if (it.isNotEmpty()) sendLocked = false
                    hasLocalDraftEdits = true
                    onDraftChanged(it)
                },
                onSend = {
                    val out = draft.trim()
                    if (out.isNotEmpty() && !sendLocked) {
                        sendLocked = true
                        onSendSms(out) { queued ->
                            if (queued) {
                                draft = ""
                                hasLocalDraftEdits = false
                                onDraftChanged("")
                            } else {
                                sendLocked = false
                                hasLocalDraftEdits = true
                                onDraftChanged(draft)
                            }
                        }
                    }
                },
                showAttachButton = true,
                onAttachClick = {
                    sendLocked = false
                    mediaPicker.launch("image/*")
                },
                hazeState = hazeState
            )
        }
    }

    if (showOptions) {
        AlertDialog(
            onDismissRequest = { showOptions = false },
            containerColor = palette.surfaceElevated,
            title = { Text(conversation.displayName, color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Assistant may send without asking",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary
                            )
                            Text(
                                text = "Off by default for safety",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = conversation.assistantCanSendWithoutAsking,
                            onCheckedChange = onToggleAssistantTrusted
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOptions = false }) {
                    Text("Done", color = palette.lampAmber)
                }
            }
        )
    }
}

private fun dayLabel(timestampMs: Long): String =
    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(timestampMs))
