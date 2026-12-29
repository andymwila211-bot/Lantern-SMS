package com.lantern.sms.ui.lantern

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import kotlin.math.hypot
import kotlin.math.PI
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Animatable
import com.lantern.sms.data.local.BubbleMaterial
import android.util.LruCache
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Physical frosted-glass pill message bubble with real thickness:
 * - Body gradient
 * - Cached tileable frosted grain texture (with per-bubble offset imperfection)
 * - Thin bright bevel edge facing the lamp's current position
 * - Darker inner rim band conveying thickness
 * - Soft transmitted glow on far side + floor shadow cast away from the lamp
 * - Zero mirror reflections, zero live blur by default
 */
@Composable
fun FrostedGlassBubble(
    message: MessageEntity,
    lampPositionInRoot: Offset,
    reducedMotion: Boolean = false,
    material: BubbleMaterial = BubbleMaterial.JELLY,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val configuration = LocalConfiguration.current
    val isSent = !message.isIncoming
    val isAi = message.source == MessageSource.AI_AUTO_REPLY
    val isAssistant = message.source == MessageSource.ASSISTANT_REQUEST

    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    var appeared by remember { mutableStateOf(reducedMotion) }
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
    val ink = when {
        solid -> textColor
        material == BubbleMaterial.STAMP -> Color(0xFF241A10)
        else -> Color(0xFFFFF4E6)
    }
    val carved = when {
        solid || material == BubbleMaterial.STAMP -> null
        material == BubbleMaterial.STONE -> Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, -1.5f), 1.5f)
        material == BubbleMaterial.WOOD -> Shadow(Color.Black.copy(alpha = 0.65f), Offset(0f, 1.5f), 2f)
        else -> Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 6f)
    }
    val labelColor = if (material == BubbleMaterial.STAMP && !solid) ink else ink.copy(alpha = 0.82f)

    // how far the slab is pushed: springs overshoot, which is the wobble
    val push = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val softness = when (material) {
        BubbleMaterial.JELLY -> spring<Float>(dampingRatio = 0.28f, stiffness = 320f)
        BubbleMaterial.STONE -> spring<Float>(dampingRatio = 1f, stiffness = 1400f)
        BubbleMaterial.WOOD -> spring<Float>(dampingRatio = 0.55f, stiffness = 900f)
        BubbleMaterial.STAMP -> spring<Float>(dampingRatio = 0.7f, stiffness = 500f)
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

    val timeLabel = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }

    val statusLabel = when {
        !isSent -> ""
        message.status == MessageStatus.DELIVERED -> "Delivered"
        message.status == MessageStatus.SENT -> "Sent"
        message.status == MessageStatus.SENDING -> "Sending…"
        message.status == MessageStatus.FAILED -> "Failed"
        else -> ""
    }

    // Carved rendering for plain text; photos, colour emoji, very long texts and
    // high-contrast mode keep the ordinary text path so nothing becomes unreadable.
    val carveable = !palette.highContrast && attachmentModel == null && message.body.isNotBlank() &&
        message.body.length <= 500 && message.body.codePoints().noneMatch {
            Character.getType(it) == Character.OTHER_SYMBOL.toInt()
        }
    val screenDensity = LocalDensity.current
    val footer = listOf(
        when { isAi -> "AI reply"; isAssistant -> "Sent by assistant"; else -> "" },
        timeLabel,
        statusLabel
    ).filter { it.isNotEmpty() }.joinToString("  ·  ")
    val lettering = remember(message.body, footer, material, carveable, screenDensity, configuration.screenWidthDp) {
        if (!carveable) null else MaterialRenderer.letter(
            message.body, footer, screenDensity.density, screenDensity.fontScale,
            ((configuration.screenWidthDp * 0.76f).coerceAtMost(460f) * screenDensity.density).toInt(),
            material == BubbleMaterial.STAMP
        )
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
                    else with(screenDensity) { Modifier.size(lettering.width.toDp(), lettering.height.toDp()) }
                )
                .semantics(mergeDescendants = true) {
                    if (lettering != null) contentDescription = "${message.body}. $footer"
                }
                .graphicsLayer {
                    val p = if (reducedMotion) 0f else push.value
                    when (material) {
                        BubbleMaterial.JELLY -> { scaleX = 1f + p * 0.07f; scaleY = 1f - p * 0.12f }
                        BubbleMaterial.STONE -> { translationY = p * 3f * density }
                        BubbleMaterial.WOOD -> { rotationZ = p * if (isSent) -1.4f else 1.4f }
                        BubbleMaterial.STAMP -> { translationY = -p * 4f * density; rotationZ = p * -2f }
                    }
                }
                .pointerInput(material, reducedMotion) {
                    if (reducedMotion) return@pointerInput
                    detectTapGestures(onPress = {
                        scope.launch { push.animateTo(1f, softness) }
                        tryAwaitRelease()
                        scope.launch { push.animateTo(0f, softness) }
                    })
                }
                .onSizeChanged { sizePx = it }
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    centerInRoot = Offset(pos.x + coords.size.width / 2f, pos.y + coords.size.height / 2f)
                }
        ) {
            val density = LocalDensity.current.density
            val dx = lampPositionInRoot.x - centerInRoot.x
            val dy = lampPositionInRoot.y - centerInRoot.y
            val angleStep = (atan2(dy, dx) / (PI.toFloat() / 6f)).roundToInt()
            val reach = configuration.screenHeightDp * density * 0.85f
            val litStep = ((1f - hypot(dx, dy) / reach).coerceIn(0.15f, 1f) * 4f).roundToInt()
            val key = MaterialKey(material, sizePx.width, sizePx.height, (message.id % 97).toInt(), isSent, angleStep, litStep, message.body + footer)

            // the previous bitmap stays up while a new lighting step renders
            val slab by produceState<ImageBitmap?>(initialValue = MaterialCache[key], key, solid) {
                if (solid || key.width == 0) return@produceState
                value = MaterialCache[key] ?: withContext(Dispatchers.Default) {
                    val angle = key.angleStep * (PI.toFloat() / 6f)
                    MaterialRenderer.render(
                        MaterialRenderer.Spec(
                            key.material, key.width, key.height, density, key.seed, key.sent,
                            cos(angle), sin(angle), key.litStep / 4f, palette.lampCore.toArgb(), lettering
                        )
                    ).asImageBitmap().also { MaterialCache.put(key, it) }
                }
            }

            Canvas(modifier = Modifier.matchParentSize()) {
                val image = slab
                if (solid || image == null) {
                    val cr = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    drawRoundRect(color = if (solid) baseColor else baseColor.copy(alpha = 0.6f), cornerRadius = cr)
                    if (solid) drawRoundRect(color = edgeColor, cornerRadius = cr, style = Stroke(width = 1.6f))
                } else {
                    val pad = MaterialRenderer.padding(density).toFloat()
                    drawImage(
                        image = image,
                        dstOffset = IntOffset(-pad.toInt(), -pad.toInt()),
                        dstSize = IntSize(size.width.toInt() + pad.toInt() * 2, size.height.toInt() + pad.toInt() * 2)
                    )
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
                            shadow = carved,
                            fontFamily = if (material == BubbleMaterial.STAMP) FontFamily.Serif else FontFamily.SansSerif
                        ),
                        color = ink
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
    }
}

private data class MaterialKey(
    val material: BubbleMaterial,
    val width: Int,
    val height: Int,
    val seed: Int,
    val sent: Boolean,
    val angleStep: Int,
    val litStep: Int,
    val words: String
)

/** Rendered slabs, capped at 16 MB for a 2 GB device. */
private object MaterialCache {
    private val cache = object : LruCache<MaterialKey, ImageBitmap>(16 * 1024) {
        override fun sizeOf(key: MaterialKey, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }
    operator fun get(key: MaterialKey): ImageBitmap? = cache.get(key)
    fun put(key: MaterialKey, value: ImageBitmap) { cache.put(key, value) }
}
