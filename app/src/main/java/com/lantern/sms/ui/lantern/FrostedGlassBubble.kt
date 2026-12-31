package com.lantern.sms.ui.lantern

import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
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

private val timeFormatLocal = ThreadLocal.withInitial {
    SimpleDateFormat("HH:mm", Locale.getDefault())
}

@Composable
fun FrostedGlassBubble(
    message: MessageEntity,
    lampPositionInRoot: Offset,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val isSent = !message.isIncoming
    val isAi = message.source == MessageSource.AI_AUTO_REPLY
    val isAssistant = message.source == MessageSource.ASSISTANT_REQUEST

    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    var appeared by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { appeared = true }
    val scaleAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(
            dampingRatio = if (reducedMotion) Spring.DampingRatioNoBouncy else 0.78f,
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

    val glassPaint = remember(palette.isLight) {
        android.graphics.Paint().apply {
            shader = NoiseTextures.frostedGlassShader()
            isAntiAlias = false
            alpha = if (palette.isLight) 20 else 28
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
        timeFormatLocal.get()?.format(Date(message.timestampMs)).orEmpty()
    }

    val statusLabel = when {
        !isSent -> ""
        message.status == MessageStatus.DELIVERED -> "Delivered"
        message.status == MessageStatus.SENT -> "Sent"
        message.status == MessageStatus.SENDING -> "Sending…"
        message.status == MessageStatus.FAILED -> "Failed"
        else -> ""
    }

    val imageBorderShape = remember { RoundedCornerShape(14.dp) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = scaleAlpha },
        horizontalAlignment = if (isSent) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 72.dp, max = 300.dp)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    val next = Offset(pos.x + coords.size.width * 0.5f, pos.y + coords.size.height * 0.5f)
                    if (next != centerInRoot) centerInRoot = next
                }
                .drawWithCache {
                    val radiusPx = 20.dp.toPx()
                    val cr = CornerRadius(radiusPx, radiusPx)
                    val innerCr = CornerRadius(radiusPx - 1.5f, radiusPx - 1.5f)
                    val innerSize = Size((size.width - 3f).coerceAtLeast(0f), (size.height - 3f).coerceAtLeast(0f))
                    val clipPath = android.graphics.Path().apply {
                        addRoundRect(0f, 0f, size.width, size.height, radiusPx, radiusPx, android.graphics.Path.Direction.CW)
                    }
                    val shadowColor = Color.Black.copy(alpha = if (palette.isLight) 0.14f else 0.36f)
                    val innerRimColor = Color.Black.copy(alpha = if (palette.isLight) 0.07f else 0.18f)
                    val innerStroke = Stroke(width = 2.4f)
                    val bevelStroke = Stroke(width = 1.25f)
                    val hcStroke = Stroke(width = 1.6f)

                    onDrawBehind {
                        if (palette.highContrast) {
                            drawRoundRect(color = baseColor, cornerRadius = cr)
                            drawRoundRect(color = edgeColor, cornerRadius = cr, style = hcStroke)
                            return@onDrawBehind
                        }

                        val dx = lampPositionInRoot.x - centerInRoot.x
                        val dy = lampPositionInRoot.y - centerInRoot.y
                        val angle = atan2(dy, dx)
                        val lx = cos(angle)
                        val ly = sin(angle)

                        drawRoundRect(
                            color = shadowColor,
                            topLeft = Offset(-lx * 5.5f, -ly * 6.5f + 3f),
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
                            val nc = canvas.nativeCanvas
                            nc.save()
                            nc.clipPath(clipPath)
                            nc.translate(grainOffset, grainOffset * 0.5f)
                            nc.drawRect(-grainOffset, -grainOffset * 0.5f, size.width + 64f, size.height + 64f, glassPaint)
                            nc.restore()
                        }

                        drawRoundRect(
                            color = innerRimColor,
                            topLeft = Offset(1.5f, 1.5f),
                            size = innerSize,
                            cornerRadius = innerCr,
                            style = innerStroke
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
                            style = bevelStroke
                        )
                    }
                }
        ) {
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
                            .clip(imageBorderShape)
                            .border(
                                width = 0.75.dp,
                                color = edgeColor.copy(alpha = 0.28f),
                                shape = imageBorderShape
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
