package com.lantern.sms.ui.lantern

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
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val configuration = LocalConfiguration.current
    val isSent = !message.isIncoming
    val isAi = message.source == MessageSource.AI_AUTO_REPLY
    val isAssistant = message.source == MessageSource.ASSISTANT_REQUEST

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

    val grainOffset = remember(message.id) { ((message.id * 17) % 64).toFloat() }
    val edgeJitter = remember(message.id) { 0.88f + ((message.id % 5) * 0.05f) }

    val glassPaint = remember {
        android.graphics.Paint().apply {
            shader = NoiseTextures.frostedGlassShader()
            isAntiAlias = false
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(scaleAlpha),
        horizontalAlignment = if (isSent) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 72.dp, max = (LocalConfiguration.current.screenWidthDp * 0.72f).dp.coerceAtMost(440.dp))
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    centerInRoot = Offset(pos.x + coords.size.width / 2f, pos.y + coords.size.height / 2f)
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val radiusPx = 20.dp.toPx()
                val cr = CornerRadius(radiusPx, radiusPx)

                if (palette.highContrast) {
                    drawRoundRect(color = baseColor, cornerRadius = cr)
                    drawRoundRect(color = edgeColor, cornerRadius = cr, style = Stroke(width = 1.6f))
                    return@Canvas
                }

                // Compute angle from bubble center toward the lamp
                val dx = lampPositionInRoot.x - centerInRoot.x
                val dy = lampPositionInRoot.y - centerInRoot.y
                val angle = atan2(dy, dx)
                val reach = configuration.screenHeightDp.dp.toPx() * 0.85f
                val lit = (1f - kotlin.math.hypot(dx, dy) / reach).coerceIn(0.12f, 1f)
                val lx = cos(angle)
                val ly = sin(angle)

                // Soft shadow cast away from the lamp onto the scene floor
                val shadowOffset = Offset(-lx * 5.5f, -ly * 6.5f + 3f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (palette.isLight) 0.14f else 0.36f),
                    topLeft = shadowOffset,
                    size = size,
                    cornerRadius = cr
                )

                // Subtle far-side glow where light passes through the glass
                drawRoundRect(
                    color = edgeColor.copy(alpha = 0.08f * edgeJitter),
                    topLeft = Offset(-lx * 2.5f, -ly * 2.5f),
                    size = size,
                    cornerRadius = cr
                )

                // Frosted glass body gradient oriented toward the lamp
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

                // Cached frosted grain imperfection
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

                // Sheen falling across the face nearest the lamp
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.lampCore.copy(alpha = 0.16f * lit), Color.Transparent),
                        start = startPt,
                        end = Offset(size.width * 0.5f, size.height * 0.5f)
                    ),
                    cornerRadius = cr
                )

                // Thin bright bevel facing the lamp
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            edgeColor.copy(alpha = (0.85f * lit * edgeJitter).coerceAtMost(0.8f)),
                            Color.Transparent
                        ),
                        start = startPt,
                        end = endPt
                    ),
                    cornerRadius = cr,
                    style = Stroke(width = 1.25f)
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)
            ) {
                if (isAi) {
                    Text(
                        text = "AI reply",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.aiGlassEdge,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                } else if (isAssistant) {
                    Text(
                        text = "Sent by assistant",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.aiGlassEdge,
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
                            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.06f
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
                        color = textColor.copy(alpha = 0.70f)
                    )
                    if (statusLabel.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.status == MessageStatus.FAILED) palette.danger
                            else textColor.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }
    }
}
