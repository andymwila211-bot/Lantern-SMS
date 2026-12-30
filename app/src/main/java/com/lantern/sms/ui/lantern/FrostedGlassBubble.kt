package com.lantern.sms.ui.lantern

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lantern.sms.data.local.MessageEntity
import com.lantern.sms.data.local.MessageSource
import com.lantern.sms.data.local.MessageStatus
import com.lantern.sms.ui.theme.LocalLanternPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Physical message bubble supporting both the original frosted-glass pill and the
 * V2 surface-integrated procedural material engine (JELLY, STONE, WOOD, STAMP).
 *
 * When a procedural material is active and there is no inline MMS image blocking
 * the text origin, the message body and timestamp are baked directly into the
 * physical material lighting pass (carved 3D stone, wood-burned pyrography,
 * subsurface-glowing jelly under glass reflections, or letterpress multiply ink
 * over crumpled stamp paper). The Compose Text remains laid out at alpha 0 for
 * exact dynamic sizing and TalkBack accessibility.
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
    val density = LocalDensity.current
    val isSent = !message.isIncoming
    val isAi = message.source == MessageSource.AI_AUTO_REPLY
    val isAssistant = message.source == MessageSource.ASSISTANT_REQUEST
    val hasImageAttachment = !message.attachmentUri.isNullOrBlank() &&
        (message.attachmentMimeType?.startsWith("image/") != false)
    val useProcedural = bubbleStyle != BubbleStyle.FROSTED
    // Keep the selected material even in accessibility mode; only the typography
    // changes to the palette contrast colour instead of being baked into the bitmap.
    val bakeTextIntoSurface = useProcedural && !hasImageAttachment && !palette.highContrast

    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    var bubbleSizePx by remember { mutableStateOf(IntSize.Zero) }

    val (baseColor, edgeColor, defaultTextColor) = when {
        isAi -> Triple(palette.aiGlassBase, palette.aiGlassEdge, palette.textOnAi)
        isAssistant -> Triple(palette.assistantGlassBase, palette.aiGlassEdge, palette.textOnAi)
        isSent -> Triple(palette.sentGlassBase, palette.sentGlassEdge, palette.textOnSent)
        else -> Triple(palette.receivedGlassBase, palette.receivedGlassEdge, palette.textOnReceived)
    }

    val textColor = when {
        !useProcedural || palette.highContrast -> defaultTextColor
        bubbleStyle == BubbleStyle.JELLY -> if (!isSent) Color(0xFFE8F8FF) else Color(0xFFFFEECE)
        bubbleStyle == BubbleStyle.STONE -> if (!isSent) Color(0xFF141618) else Color(0xFF201810)
        bubbleStyle == BubbleStyle.WOOD -> if (!isSent) Color(0xFF2C180A) else Color(0xFF1C0E06)
        bubbleStyle == BubbleStyle.STAMP -> if (!isSent) Color(0xFF221E1A) else Color(0xFF2A1E12)
        else -> defaultTextColor
    }

    val textFontFamily = if (useProcedural && bubbleStyle.usesSerifTypography) {
        FontFamily.Serif
    } else {
        FontFamily.SansSerif
    }

    val hPad = when (bubbleStyle) {
        BubbleStyle.JELLY -> 20.dp
        BubbleStyle.STAMP -> 18.dp
        BubbleStyle.STONE, BubbleStyle.WOOD -> 17.dp
        BubbleStyle.FROSTED -> 15.dp
    }
    val vPad = when (bubbleStyle) {
        BubbleStyle.JELLY, BubbleStyle.STONE, BubbleStyle.WOOD -> 12.dp
        BubbleStyle.STAMP -> 11.dp
        BubbleStyle.FROSTED -> 10.dp
    }

    val timeLabel = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }
    val statusLabel = when {
        !isSent -> ""
        message.status == MessageStatus.DELIVERED -> "✓✓ Delivered"
        message.status == MessageStatus.SENT -> "✓ Sent"
        message.status == MessageStatus.SENDING && message.dispatchState == 4 -> "⚠ Status unknown · check before retry"
        message.status == MessageStatus.SENDING && message.dispatchState == 0 -> "◷ Queued · Undo available"
        message.status == MessageStatus.SENDING -> "◷ Sending…"
        message.status == MessageStatus.CANCELLED -> "Cancelled before dispatch"
        message.status == MessageStatus.DELIVERY_FAILED -> "Sent · delivery not confirmed"
        message.status == MessageStatus.FAILED -> {
            val detail = message.errorDetail?.take(72)?.takeIf { it.isNotBlank() }
            if (detail != null) "! Failed · $detail" else "! Failed · Tap to retry"
        }
        else -> ""
    }
    val metaCombined = remember(timeLabel, statusLabel) {
        if (statusLabel.isNotEmpty()) "$timeLabel  $statusLabel" else timeLabel
    }
    val roleLabel = when {
        isAi -> "AI reply"
        isAssistant -> "Sent by assistant"
        else -> null
    }

    val seed = remember(message.id, message.body) {
        BubbleVariationPicker.seedFor(message.id, message.body)
    }

    val bodyTextSizePx = with(density) { MaterialTheme.typography.bodyLarge.fontSize.toPx() }
    val metaTextSizePx = with(density) { MaterialTheme.typography.labelSmall.fontSize.toPx() }
    val padLeftPx = with(density) { hPad.toPx() }
    val padTopPx = with(density) { vPad.toPx() }

    var proceduralBitmap by remember(bubbleStyle, isSent, seed, metaCombined, roleLabel, bakeTextIntoSurface) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(
        useProcedural, bubbleStyle, isSent, seed,
        bubbleSizePx.width, bubbleSizePx.height,
        metaCombined, roleLabel, bakeTextIntoSurface
    ) {
        if (useProcedural && bubbleSizePx.width > 0 && bubbleSizePx.height > 0) {
            proceduralBitmap = withContext(Dispatchers.Default) {
                ProceduralBubbleEngine.getOrRender(
                    style = bubbleStyle,
                    isSent = isSent,
                    bodyWidthPx = bubbleSizePx.width,
                    bodyHeightPx = bubbleSizePx.height,
                    seed = seed,
                    bodyText = if (bakeTextIntoSurface) message.body else "",
                    metaText = if (bakeTextIntoSurface) metaCombined else "",
                    bodyTextSizePx = bodyTextSizePx,
                    metaTextSizePx = metaTextSizePx,
                    padLeftPx = padLeftPx,
                    padTopPx = padTopPx,
                    padRightPx = padLeftPx,
                    labelText = if (bakeTextIntoSurface) roleLabel else null
                )
            }
        }
    }

    // Keep the bubble hidden until its selected procedural material is ready.
    // This avoids briefly showing the previous/fallback material during style swaps.
    val materialReady = !useProcedural || proceduralBitmap?.let { !it.isRecycled } == true
    val animatedMaterialAlpha by animateFloatAsState(
        // Never reveal the placeholder surface while the selected material is rendering.
        targetValue = if (materialReady) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bubbleMaterialReady"
    )
    // Reduced motion removes the fade but still waits for the selected material.
    val scaleAlpha = if (reducedMotion) {
        if (materialReady) 1f else 0f
    } else animatedMaterialAlpha

    val surfaceTextReady = bakeTextIntoSurface && proceduralBitmap?.let { !it.isRecycled } == true
    val overlayTextAlpha = if (surfaceTextReady) 0f else 1f

    val grainOffset = remember(message.id) { ((message.id * 17) % 64).toFloat() }
    val edgeJitter = remember(message.id) { 0.88f + ((message.id % 5) * 0.05f) }

    val glassPaint = remember {
        android.graphics.Paint().apply {
            shader = NoiseTextures.frostedGlassShader()
            isAntiAlias = false
        }
    }
    val bitmapPaint = remember {
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    }

    val context = LocalContext.current
    val attachmentModel = remember(message.attachmentUri, message.attachmentMimeType) {
        val path = message.attachmentUri
        if (hasImageAttachment && !path.isNullOrBlank()) {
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (useProcedural) 3.dp else 0.dp)
            .alpha(scaleAlpha),
        horizontalAlignment = if (isSent) Alignment.End else Alignment.Start
    ) {
        val canRetry = isSent && message.status == MessageStatus.FAILED && onRetryFailed != null
        val canUndo = isSent && message.status == MessageStatus.SENDING && message.dispatchState == 0 && onUndoPending != null
        Box(
            modifier = Modifier
                .widthIn(min = 78.dp, max = 308.dp)
                .then(
                    if (canRetry) Modifier.clickable { onRetryFailed?.invoke(message) }
                    else Modifier
                )
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    bubbleSizePx = coords.size
                    centerInRoot = Offset(pos.x + coords.size.width / 2f, pos.y + coords.size.height / 2f)
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val radiusPx = 20.dp.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)

                if (useProcedural) {
                    val bmp = proceduralBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        val targetScale = when {
                            bubbleSizePx.width > 560 -> 0.82f
                            bubbleSizePx.width > 360 -> 0.90f
                            else -> 1.00f
                        }
                        val padInBmp = (ProceduralBubbleEngine.OVERFLOW_PAD_PX * targetScale).roundToInt().coerceAtLeast(16)
                        val bodyW = (bmp.width - padInBmp * 2).coerceAtLeast(1)
                        val bodyH = (bmp.height - padInBmp * 2).coerceAtLeast(1)
                        val padOutX = size.width * (padInBmp.toFloat() / bodyW.toFloat())
                        val padOutY = size.height * (padInBmp.toFloat() / bodyH.toFloat())

                        val srcRect = Rect(0, 0, bmp.width, bmp.height)
                        val dstRect = RectF(-padOutX, -padOutY, size.width + padOutX, size.height + padOutY)
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
                        }
                    } else {
                        drawRoundRect(
                            color = when (bubbleStyle) {
                                BubbleStyle.JELLY -> if (!isSent) Color(0xFF1D7FA0) else Color(0xFFC86414)
                                BubbleStyle.STONE -> if (!isSent) Color(0xFF70767E) else Color(0xFF947B5E)
                                BubbleStyle.WOOD -> if (!isSent) Color(0xFF9A6E44) else Color(0xFF6C4224)
                                BubbleStyle.STAMP -> if (!isSent) Color(0xFFE6E0D3) else Color(0xFFC8A67D)
                                BubbleStyle.FROSTED -> baseColor
                            }.copy(alpha = 0.85f),
                            cornerRadius = cr
                        )
                    }
                    return@Canvas
                }

                if (palette.highContrast) {
                    drawRoundRect(color = baseColor, cornerRadius = cr)
                    drawRoundRect(color = edgeColor, cornerRadius = cr, style = Stroke(width = 1.6f))
                    return@Canvas
                }

                val dx = lampPositionInRoot.x - centerInRoot.x
                val dy = lampPositionInRoot.y - centerInRoot.y
                val angle = atan2(dy, dx)
                val lx = cos(angle)
                val ly = sin(angle)

                val shadowOffset = Offset(-lx * 5.5f, -ly * 6.5f + 3f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (palette.isLight) 0.14f else 0.36f),
                    topLeft = shadowOffset,
                    size = size,
                    cornerRadius = cr
                )

                drawRoundRect(
                    color = edgeColor.copy(alpha = 0.08f * edgeJitter),
                    topLeft = Offset(-lx * 2.5f, -ly * 2.5f),
                    size = size,
                    cornerRadius = cr
                )

                val startPt = Offset(size.width * (0.5f + lx * 0.5f), size.height * (0.5f + ly * 0.5f))
                val endPt = Offset(size.width * (0.5f - lx * 0.5f), size.height * (0.5f - ly * 0.5f))
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            baseColor.copy(alpha = (baseColor.alpha + 0.12f).coerceAtMost(0.95f)),
                            baseColor,
                            baseColor.copy(alpha = (baseColor.alpha - 0.10f).coerceAtLeast(0.55f))
                        ),
                        start = startPt,
                        end = endPt
                    ),
                    cornerRadius = cr
                )

                drawIntoCanvas { canvas ->
                    canvas.save()
                    val path = android.graphics.Path().apply {
                        addRoundRect(0f, 0f, size.width, size.height, radiusPx, radiusPx, android.graphics.Path.Direction.CW)
                    }
                    canvas.nativeCanvas.clipPath(path)
                    canvas.nativeCanvas.translate(grainOffset, grainOffset * 0.5f)
                    glassPaint.alpha = if (palette.isLight) 20 else 28
                    canvas.nativeCanvas.drawRect(-grainOffset, -grainOffset * 0.5f, size.width + 64f, size.height + 64f, glassPaint)
                    canvas.restore()
                }

                drawRoundRect(
                    color = Color.Black.copy(alpha = if (palette.isLight) 0.07f else 0.18f),
                    topLeft = Offset(1.5f, 1.5f),
                    size = Size((size.width - 3f).coerceAtLeast(0f), (size.height - 3f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(radiusPx - 1.5f, radiusPx - 1.5f),
                    style = Stroke(width = 2.4f)
                )

                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            edgeColor.copy(alpha = (0.72f * edgeJitter).coerceAtMost(0.9f)),
                            edgeColor.copy(alpha = 0.14f)
                        ),
                        start = startPt,
                        end = endPt
                    ),
                    cornerRadius = cr,
                    style = Stroke(width = 1.25f)
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = hPad, vertical = vPad)
            ) {
                roleLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = textFontFamily),
                        color = if (useProcedural) textColor.copy(alpha = 0.8f) else palette.aiGlassEdge,
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .alpha(overlayTextAlpha)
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
                            fontFamily = textFontFamily,
                            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.06f
                        ),
                        color = textColor,
                        modifier = Modifier.alpha(overlayTextAlpha)
                    )
                }

                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.alpha(overlayTextAlpha)
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = textFontFamily),
                        color = textColor.copy(alpha = if (useProcedural) 0.82f else 0.70f)
                    )
                    if (statusLabel.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = textFontFamily),
                            color = if (message.status == MessageStatus.FAILED) palette.danger
                            else textColor.copy(alpha = if (useProcedural) 0.82f else 0.72f)
                        )
                    }
                }
            }
        }
        if (canUndo) {
            Text(
                text = "Undo send",
                style = MaterialTheme.typography.labelSmall,
                color = palette.aiGlassEdge,
                modifier = Modifier
                    .clickable { onUndoPending?.invoke(message) }
                    .padding(top = 3.dp, end = 8.dp)
            )
        }
    }
}
