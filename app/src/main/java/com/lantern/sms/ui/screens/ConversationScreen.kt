package com.lantern.sms.ui.screens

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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import com.lantern.sms.ui.lantern.BubbleStyle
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.lantern.sms.data.local.AppSettingsState
import com.lantern.sms.data.local.ConversationEntity
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.ui.components.specularGlassBorder
import com.lantern.sms.ui.lantern.FrostedGlassBubble
import com.lantern.sms.ui.lantern.HangingLampHeader
import com.lantern.sms.ui.lantern.LanternComposer
import com.lantern.sms.ui.lantern.LanternScene
import com.lantern.sms.ui.theme.LocalLanternPalette
import compose.icons.TablerIcons
import compose.icons.tablericons.Palette
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.HazeState

private val LAMP_COLOR_CHOICES = listOf(
    0xFFE5A456.toInt(),
    0xFFD98A54.toInt(),
    0xFFE2BE6B.toInt(),
    0xFFA8B89A.toInt(),
    0xFF8AA8BE.toInt(),
    0xFF9CB6CC.toInt(),
    0xFFC9938C.toInt(),
    0xFFB5A3C4.toInt()
)

@Composable
fun ConversationScreen(
    conversation: ConversationEntity,
    messages: List<MessageEntity>,
    initialDraft: String = "",
    onDraftChanged: (String) -> Unit = {},
    settings: AppSettingsState,
    isAllowListed: Boolean,
    lampLocked: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSendSms: (String, (Boolean) -> Unit) -> Unit,
    onSendMms: (String?, Uri, (Boolean) -> Unit) -> Unit,
    onTogglePause: () -> Unit,
    onToggleLampLock: () -> Unit,
    onLampColorPicked: (Int) -> Unit,
    onToggleAssistantTrusted: (Boolean) -> Unit,
    onDragSpeedChanged: (Float, Boolean) -> Unit,
    onSnapBack: () -> Unit,
    onBubbleStylePicked: ((BubbleStyle) -> Unit)? = null,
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
    var showLampOptions by remember { mutableStateOf(false) }
    val hazeState = remember { HazeState() }

    var sceneOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var sceneWidth by remember { mutableStateOf(600f) }
    var lampOffsetFromCenter by remember { mutableStateOf(Offset(0f, 120f)) }

    val now = System.currentTimeMillis()
    val recentAiFlicker = (now - conversation.lastAiFlickerMs) in 0L..8_000L
    val baseArgb = conversation.customLampColor ?: LanternNative.hashLampColor(conversation.displayName)
    val lampColor = if (recentAiFlicker) palette.aiGlassEdge else Color(baseArgb)

    val unansweredMs = if (conversation.lastMessageIsIncoming && conversation.unansweredSinceMs != null) {
        (now - conversation.unansweredSinceMs).coerceAtLeast(0L)
    } else 0L
    val delayMs = settings.autoReplyDelayMinutes.coerceAtLeast(1) * 60_000L
    val flame = LanternNative.neglectFlame(unansweredMs, delayMs)
    val cobwebs = if (settings.cobwebsEnabled) LanternNative.neglectCobwebs(unansweredMs, delayMs) else 0

    val localLampCenter = Offset(sceneWidth * 0.5f + lampOffsetFromCenter.x, lampOffsetFromCenter.y)
    val rootLampCenter = Offset(
        sceneOriginInRoot.x + localLampCenter.x,
        sceneOriginInRoot.y + localLampCenter.y
    )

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

    LanternScene(
        lampPosition = localLampCenter,
        lampColor = lampColor,
        flameIntensity = flame,
        dustMotesEnabled = settings.dustMotesEnabled,
        flickerEnabled = settings.flickerEnabled,
        reducedMotion = settings.reducedMotion,
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                sceneOriginInRoot = coords.positionInRoot()
                sceneWidth = coords.size.width.toFloat()
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
<<<<<<< HEAD
            var overlayHeaderHeightPx by remember(conversation.threadId) { mutableIntStateOf(0) }
            val density = LocalDensity.current
            val headerTopPadding = with(density) { overlayHeaderHeightPx.toDp() }

            // The message viewport extends behind the fixed header. Its top padding
            // only establishes the initial resting position; scrolling carries older
            // bubbles underneath the translucent header instead of clipping them.
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp,
                        top = if (overlayHeaderHeightPx > 0) headerTopPadding + 12.dp else 240.dp,
                        bottom = 18.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        FrostedGlassBubble(
                            message = msg,
                            lampPositionInRoot = rootLampCenter,
                            reducedMotion = settings.reducedMotion,
                            bubbleStyle = settings.bubbleStyle,
                            onRetryFailed = onRetryFailed,
                            onUndoPending = onUndoPending
                        )
                    }
=======
            Box(modifier = Modifier.fillMaxWidth()) {
                HangingLampHeader(
                    title = conversation.displayName,
                    subtitle = subtitle,
                    lampColor = lampColor,
                    flameIntensity = flame,
                    cobwebStrands = cobwebs,
                    isLocked = lampLocked,
                    isFixed = settings.lampFixed,
                    reducedMotion = settings.reducedMotion,
                    showBackButton = showBackButton,
                    isPaused = conversation.autoReplyPaused,
                    onToggleLock = onToggleLampLock,
                    onBack = onBack,
                    onTogglePause = onTogglePause,
                    onDragSpeedChanged = onDragSpeedChanged,
                    onSnapBack = onSnapBack,
                    onLampCenterChanged = { lampOffsetFromCenter = it }
                )
                IconButton(
                    onClick = { showLampOptions = true },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 18.dp, end = 64.dp)
                        .size(48.dp)
                ) {
                    Icon(TablerIcons.Palette, "Lamp options", tint = palette.textSecondary, modifier = Modifier.size(20.dp))
>>>>>>> ui/layout-fixes
                }

<<<<<<< HEAD
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to palette.sceneBackground.copy(alpha = 0.96f),
                                0.68f to palette.sceneBackground.copy(alpha = 0.78f),
                                1f to palette.sceneBackground.copy(alpha = 0.04f)
                            )
                        )
                        .onGloballyPositioned { overlayHeaderHeightPx = it.size.height }
                ) {
                    HangingLampHeader(
                        title = conversation.displayName,
                        subtitle = subtitle,
                        lampColor = lampColor,
                        flameIntensity = flame,
                        cobwebStrands = cobwebs,
                        isLocked = lampLocked,
                        isFixed = settings.lampFixed,
                        reducedMotion = settings.reducedMotion,
                        showBackButton = showBackButton,
                        isPaused = conversation.autoReplyPaused,
                        onToggleLock = onToggleLampLock,
                        onBack = onBack,
                        onTogglePause = onTogglePause,
                        onDragSpeedChanged = onDragSpeedChanged,
                        onSnapBack = onSnapBack,
                        onLampCenterChanged = { lampOffsetFromCenter = it }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(palette.surfaceElevated.copy(alpha = 0.55f))
                                .border(0.75.dp, specularGlassBorder(accent = lampColor), RoundedCornerShape(50))
                                .clickable { showLampOptions = true }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(imageVector = TablerIcons.Palette, contentDescription = null,
                                tint = lampColor, modifier = Modifier.size(13.dp))
                            Text("Lamp options", style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary)
                        }
=======

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .hazeSource(state = hazeState),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                            lampPositionInRoot = rootLampCenter,
                            reducedMotion = settings.reducedMotion,
                            bubbleStyle = settings.bubbleStyle,
                            onRetryFailed = onRetryFailed,
                            onUndoPending = onUndoPending
                        )
>>>>>>> ui/layout-fixes
                    }
                }
            }

            // The composer is a persistent action area, visually separated from history.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.textSecondary.copy(alpha = 0.12f))
            )
            LanternComposer(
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

    if (showLampOptions) {
        AlertDialog(
            onDismissRequest = { showLampOptions = false },
            containerColor = palette.surfaceElevated,
            title = { Text("${conversation.displayName} lamp", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Choose lamp glass color",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LAMP_COLOR_CHOICES.take(4).forEach { argb ->
                            val selected = baseArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = if (selected) Color.White else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { onLampColorPicked(argb) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LAMP_COLOR_CHOICES.drop(4).forEach { argb ->
                            val selected = baseArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = if (selected) Color.White else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { onLampColorPicked(argb) }
                            )
                        }
                    }
                    if (onBubbleStylePicked != null) {
                        Text(
                            text = "Bubble material",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BubbleStyle.values().forEach { style ->
                                FilterChip(
                                    selected = settings.bubbleStyle == style,
                                    onClick = { onBubbleStylePicked(style) },
                                    label = { Text(style.label) }
                                )
                            }
                        }
                    }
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
                TextButton(onClick = { showLampOptions = false }) {
                    Text("Done", color = palette.lampAmber)
                }
            }
        )
    }
}

private fun dayLabel(timestampMs: Long): String =
    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(timestampMs))
