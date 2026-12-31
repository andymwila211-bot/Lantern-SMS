package com.lantern.sms.ui.lantern

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.hypot
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.platform.LocalConfiguration
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.data.local.MessageStatus
import com.lantern.sms.ui.theme.LocalLanternPalette
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A message as a physical object. Material styles paint the surface and lettering together in
 * [ProceduralBubbleEngine]; photos, colour emoji, very long texts, FROSTED and high contrast use
 * the frosted panel with ordinary text so nothing becomes unreadable.
 */
@Composable
fun FrostedGlassBubble(
    message: MessageEntity,
    lampPositionInRoot: Offset,
    reducedMotion: Boolean = false,
    bubbleStyle: BubbleStyle = BubbleStyle.JELLY,
    onRetryFailed: ((MessageEntity) -> Unit)? = null,
    onUndoPending: ((MessageEntity) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val configuration = LocalConfiguration.current
    val isSent = !message.isIncoming
    val isAi = message.source == MessageSource.AI_AUTO_REPLY
    val isAssistant = message.source == MessageSource.ASSISTANT_REQUEST

    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    var appeared by remember {
        mutableStateOf(reducedMotion || System.currentTimeMillis() - message.timestampMs >= 5_000L)
    }
    LaunchedEffect(Unit) { appeared = true }
    val scaleAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(
            dampingRatio = if (reducedMotion) Spring.DampingRatioNoBouncy else 0.75f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bubbleAppear"
    )

    val (baseColor, edgeColor, textColor) = when {
        isAi -> Triple(palette.aiGlassBase, palette.aiGlassEdge, palette.textOnAi)
        isAssistant -> Triple(palette.assistantGlassBase, palette.aiGlassEdge, palette.textOnAi)
        isSent -> Triple(palette.sentGlassBase, palette.sentGlassEdge, palette.textOnSent)
        else -> Triple(palette.receivedGlassBase, palette.receivedGlassEdge, palette.textOnReceived)
    }

    val solid = palette.highContrast
    val labelColor = textColor.copy(alpha = 0.82f)

    // how far the slab is pushed: springs overshoot, which is the wobble
    val push = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val softness = when (bubbleStyle) {
        BubbleStyle.JELLY -> spring<Float>(dampingRatio = 0.28f, stiffness = 320f)
        BubbleStyle.STONE -> spring<Float>(dampingRatio = 1f, stiffness = 1400f)
        BubbleStyle.WOOD -> spring<Float>(dampingRatio = 0.55f, stiffness = 900f)
        BubbleStyle.STAMP, BubbleStyle.FROSTED -> spring<Float>(dampingRatio = 0.7f, stiffness = 500f)
    }
    LaunchedEffect(message.id) {
        val justArrived = System.currentTimeMillis() - message.timestampMs < 5_000L
        if (justArrived && !reducedMotion) {
            push.snapTo(1f)
            push.animateTo(0f, softness)
        }
    }

    val context = LocalContext.current
    val attachmentModel = remember(message.attachmentUri, message.attachmentMimeType) {
        val path = message.attachmentUri
        if (!path.isNullOrBlank() && (message.attachmentMimeType?.startsWith("image/") != false)) {
            val data: Any = if (path.startsWith("content://") || path.startsWith("file://")) {
                Uri.parse(path)
            } else {
                File(path)
            }
            ImageRequest.Builder(context)
                .data(data)
                .size(560)
                .crossfade(true)
                .build()
        } else null
    }

    val timeLabel = remember(message.timestampMs) { timeLabelFor(message) }
    val statusLabel = statusLabelFor(message)
    val canRetry = isSent && message.status == MessageStatus.FAILED && onRetryFailed != null
    val canUndo = isSent && message.status == MessageStatus.SENDING &&
        message.dispatchState == 0 && onUndoPending != null

    val screen = LocalDensity.current
    val footer = footerFor(message)
    val seed = remember(message.id, message.body) { BubbleVariationPicker.seedFor(message.id, message.body) }
    val lettering = remember(message, bubbleStyle, solid, screen, configuration.screenWidthDp) {
        letteringFor(message, bubbleStyle, solid, screen.density, screen.fontScale, configuration.screenWidthDp)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(scaleAlpha),
        horizontalAlignment = if (isSent) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .then(
                    if (lettering == null) Modifier.widthIn(min = 72.dp, max = (configuration.screenWidthDp * 0.72f).dp.coerceAtMost(440.dp))
                    else with(screen) { Modifier.size(lettering.width.toDp(), lettering.height.toDp()) }
                )
                .semantics(mergeDescendants = true) {
                    if (lettering != null) contentDescription = "${message.body}. $footer"
                }
                .graphicsLayer {
                    val p = if (reducedMotion) 0f else push.value
                    when (bubbleStyle) {
                        BubbleStyle.JELLY -> { scaleX = 1f + p * 0.07f; scaleY = 1f - p * 0.12f }
                        BubbleStyle.STONE -> { translationY = p * 3f * density }
                        BubbleStyle.WOOD -> { rotationZ = p * if (isSent) -1.4f else 1.4f }
                        BubbleStyle.STAMP -> { translationY = -p * 4f * density; rotationZ = p * -2f }
                        BubbleStyle.FROSTED -> { scaleX = 1f - p * 0.03f; scaleY = 1f - p * 0.03f }
                    }
                }
                // observes the press without consuming it, so retry still receives its click
                .pointerInput(bubbleStyle, reducedMotion) {
                    if (reducedMotion) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        scope.launch { push.animateTo(1f, softness) }
                        waitForUpOrCancellation()
                        scope.launch { push.animateTo(0f, softness) }
                    }
                }
                .then(if (canRetry) Modifier.clickable { onRetryFailed?.invoke(message) } else Modifier)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    centerInRoot = Offset(pos.x + coords.size.width / 2f, pos.y + coords.size.height / 2f)
                }
        ) {
            // the previous bitmap stays up while a new one renders
            val slab by produceState<ImageBitmap?>(
                initialValue = lettering?.let { ProceduralBubbleEngine.cached(bubbleStyle, isSent, seed, it)?.asImageBitmap() },
                bubbleStyle, isSent, seed, lettering
            ) {
                value = lettering?.let { ProceduralBubbleEngine.cached(bubbleStyle, isSent, seed, it)?.asImageBitmap() }
                value = lettering?.let {
                    withContext(Dispatchers.Default) {
                        ProceduralBubbleEngine.getOrRender(bubbleStyle, isSent, seed, it).asImageBitmap()
                    }
                }
            }

            Canvas(modifier = Modifier.matchParentSize()) {
                val image = slab
                if (lettering != null && image != null) {
                    // slabs far from the lamp sit a little dimmer
                    val distance = hypot(lampPositionInRoot.x - centerInRoot.x, lampPositionInRoot.y - centerInRoot.y)
                    val lit = (1f - distance / (configuration.screenHeightDp * density * 1.6f)).coerceIn(0.78f, 1f)
                    val pad = ProceduralBubbleEngine.OVERFLOW_PAD_PX
                    drawImage(
                        image = image,
                        dstOffset = IntOffset(-pad, -pad),
                        dstSize = IntSize(size.width.toInt() + pad * 2, size.height.toInt() + pad * 2),
                        colorFilter = ColorFilter.lighting(Color(lit, lit, lit), Color.Black)
                    )
                } else if (lettering == null) {
                    val cr = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                    drawRoundRect(color = if (solid) baseColor else baseColor.copy(alpha = 0.85f), cornerRadius = cr)
                    drawRoundRect(color = edgeColor.copy(alpha = if (solid) 1f else 0.45f), cornerRadius = cr, style = Stroke(width = 1.4f))
                }
            }

            if (lettering == null) Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                if (isAi) {
                    Text(
                        text = "AI reply",
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                } else if (isAssistant) {
                    Text(
                        text = "Sent by assistant",
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }

                attachmentModel?.let { req ->
                    AsyncImage(
                        model = req,
                        contentDescription = "MMS photo attachment",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .height(176.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(
                                width = 0.75.dp,
                                color = edgeColor.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(14.dp)
                            )
                    )
                    Spacer(Modifier.height(7.dp))
                }

                if (message.body.isNotBlank()) {
                    Text(
                        text = message.body,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.06f,
                            fontFamily = if (bubbleStyle.usesSerifTypography) FontFamily.Serif else FontFamily.SansSerif
                        ),
                        color = textColor
                    )
                }

                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor
                    )
                    if (statusLabel.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.status == MessageStatus.FAILED) palette.danger
                            else labelColor
                        )
                    }
                }
            }
        }
        val action = when {
            canUndo -> "Undo send"
            canRetry -> "Tap to retry"
            else -> null
        }
        action?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (canRetry) palette.danger else palette.aiGlassEdge,
                modifier = Modifier
                    .clickable { if (canUndo) onUndoPending?.invoke(message) else onRetryFailed?.invoke(message) }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }
    }
}

private fun timeLabelFor(message: MessageEntity): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))

private fun statusLabelFor(message: MessageEntity): String {
    val isSent = !message.isIncoming
    return when {
        !isSent -> ""
        message.status == MessageStatus.DELIVERED -> "Delivered"
        message.status == MessageStatus.SENT -> "Sent"
        message.status == MessageStatus.SENDING && message.dispatchState == 4 -> "Status unknown, check before retry"
        message.status == MessageStatus.SENDING && message.dispatchState == 0 -> "Queued"
        message.status == MessageStatus.SENDING -> "Sending…"
        message.status == MessageStatus.CANCELLED -> "Cancelled before dispatch"
        message.status == MessageStatus.DELIVERY_FAILED -> "Sent, delivery not confirmed"
        message.status == MessageStatus.FAILED ->
            message.errorDetail?.take(72)?.takeIf { it.isNotBlank() }?.let { "Failed: $it" } ?: "Failed"
        else -> ""
    }
}

private fun footerFor(message: MessageEntity): String = listOf(
    when (message.source) {
        MessageSource.AI_AUTO_REPLY -> "AI reply"
        MessageSource.ASSISTANT_REQUEST -> "Sent by assistant"
        else -> ""
    },
    timeLabelFor(message),
    statusLabelFor(message)
).filter { it.isNotEmpty() }.joinToString("  ·  ")

/** Null when the message is shown as a plain panel instead of a material. */
private fun letteringFor(
    message: MessageEntity,
    style: BubbleStyle,
    highContrast: Boolean,
    density: Float,
    fontScale: Float,
    screenWidthDp: Int
): ProceduralBubbleEngine.Lettering? {
    val path = message.attachmentUri
    val hasPhoto = !path.isNullOrBlank() && message.attachmentMimeType?.startsWith("image/") != false
    val carveable = style != BubbleStyle.FROSTED && !highContrast && !hasPhoto &&
        message.body.isNotBlank() && message.body.length <= 500 && message.body.codePoints().noneMatch {
            Character.getType(it) == Character.OTHER_SYMBOL.toInt()
        }
    if (!carveable) return null
    return ProceduralBubbleEngine.layoutText(
        style, BubbleVariationPicker.seedFor(message.id, message.body), message.body, footerFor(message),
        density, fontScale, ((screenWidthDp * 0.76f).coerceAtMost(460f) * density).toInt()
    ).takeIf { it.height <= 640 }
}

/** Renders the slabs just outside the viewport so they are ready before they scroll into it. */
@Composable
fun PrefetchBubbles(messages: List<MessageEntity>, listState: LazyListState, style: BubbleStyle) {
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val highContrast = LocalLanternPalette.current.highContrast
    LaunchedEffect(messages, style, highContrast, density, screenWidthDp) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) messages.lastIndex to messages.lastIndex
            else visible.first().index to visible.last().index
        }.distinctUntilChanged().collectLatest { (first, last) ->
            withContext(Dispatchers.Default) {
                // nearest first, alternating above and below
                for (step in 0..PREFETCH_AHEAD) {
                    for (index in listOf(first - step, last + step)) {
                        ensureActive()
                        val message = messages.getOrNull(index) ?: continue
                        val text = letteringFor(
                            message, style, highContrast, density.density, density.fontScale, screenWidthDp
                        ) ?: continue
                        ProceduralBubbleEngine.getOrRender(
                            style, !message.isIncoming,
                            BubbleVariationPicker.seedFor(message.id, message.body), text, urgent = false
                        )
                    }
                }
            }
        }
    }
}

private const val PREFETCH_AHEAD = 14
