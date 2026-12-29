package com.lantern.sms.ui.lantern

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.lantern.sms.ui.theme.LocalLanternPalette
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The Hanging Lamp Header — replaces any flat top app bar.
 * Features:
 * - Thin tether from ceiling with visible mechanical latch
 * - Single tap on tether toggles lock/unlock (locked springs back; unlocked stays where dropped)
 * - Double tap on lamp detaches it; dragging anywhere relights every visible bubble live
 * - Critically damped spring physics inheriting pointer velocity
 * - Bright filament core with contact initial set into the glass orb
 * - Optional cobweb overlay when conversation is neglected
 */
@Composable
fun HangingLampHeader(
    title: String,
    subtitle: String,
    lampColor: Color,
    flameIntensity: Float = 1f,
    cobwebStrands: Int = 0,
    isLocked: Boolean,
    isFixed: Boolean,
    reducedMotion: Boolean,
    showBackButton: Boolean = false,
    isPaused: Boolean? = null,
    onToggleLock: () -> Unit,
    onBack: (() -> Unit)? = null,
    onTogglePause: (() -> Unit)? = null,
    onDragSpeedChanged: (Float, Boolean) -> Unit = { _, _ -> },
    onSnapBack: () -> Unit = {},
    onLampCenterChanged: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var detached by remember { mutableStateOf(false) }
    val lampOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val statusTop = WindowInsets.statusBars.getTop(density)
    val restingY = with(density) { 83.dp.toPx() } + statusTop
    val maxX = with(density) { 180.dp.toPx() }
    val maxY = with(density) { 360.dp.toPx() }

    LaunchedEffect(lampOffset.value, restingY, statusTop) {
        onLampCenterChanged(Offset(lampOffset.value.x, restingY + lampOffset.value.y))
    }

    val initial = title.trim().firstOrNull()?.uppercase() ?: "L"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        // Optional subtle back button on compact single-pane view
        if (showBackButton && onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 18.dp)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to conversations",
                    tint = palette.textPrimary
                )
            }
        }

        // Optional pause/resume auto-reply action for this thread
        if (isPaused != null && onTogglePause != null) {
            IconButton(
                onClick = onTogglePause,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = if (isPaused) Icons.Rounded.PlayCircle else Icons.Rounded.PauseCircle,
                    contentDescription = if (isPaused) "Resume auto-reply for this conversation" else "Pause auto-reply for this conversation",
                    tint = if (isPaused) palette.lampAmber else palette.textSecondary
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Tether + latch (tap to toggle lock)
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(26.dp)
                    .semantics {
                        contentDescription = if (isLocked) "Lamp tether locked. Tap to unlock."
                        else "Lamp tether unlocked. Tap to lock."
                    }
                    .clickable(enabled = !isFixed) { onToggleLock() },
                contentAlignment = Alignment.TopCenter
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    val cx = size.width / 2f
                    val endX = cx + lampOffset.value.x * 0.25f
                    // Thin brass tether line
                    drawLine(
                        color = palette.lampAmber.copy(alpha = if (isLocked) 0.72f else 0.35f),
                        start = Offset(cx, 0f),
                        end = Offset(endX, size.height),
                        strokeWidth = if (isLocked) 2.2f else 1.2f,
                        cap = StrokeCap.Round
                    )
                    // Visible small mechanical latch indicator
                    drawCircle(
                        color = if (isLocked) palette.lampAmber else palette.textSecondary.copy(alpha = 0.45f),
                        radius = if (isLocked) 4.5f else 3.2f,
                        center = Offset(cx, 10f)
                    )
                    if (!isLocked) {
                        drawLine(
                            color = palette.sceneBackground,
                            start = Offset(cx - 2f, 8f),
                            end = Offset(cx + 2f, 12f),
                            strokeWidth = 1.6f
                        )
                    }
                }
            }

            // Draggable Glowing Orb
            Box(
                modifier = Modifier
                    .offset { IntOffset(lampOffset.value.x.roundToInt(), lampOffset.value.y.roundToInt()) }
                    .size(width = 72.dp, height = 92.dp)
                    .semantics {
                        contentDescription = "Conversation lamp for $title. Double tap to detach and drag."
                    }
                    .pointerInput(isFixed, isLocked, reducedMotion) {
                        if (isFixed) return@pointerInput
                        detectTapGestures(
                            onDoubleTap = {
                                detached = !detached
                                if (!detached && isLocked) {
                                    scope.launch {
                                        lampOffset.animateTo(
                                            Offset.Zero,
                                            spring(
                                                dampingRatio = if (reducedMotion) Spring.DampingRatioNoBouncy else 0.85f,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                        onSnapBack()
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(isFixed, isLocked, reducedMotion) {
                        if (isFixed) return@pointerInput
                        detectDragGestures(
                            onDragStart = { detached = true },
                            onDragEnd = {
                                onDragSpeedChanged(0f, false)
                                if (isLocked) {
                                    scope.launch {
                                        lampOffset.animateTo(
                                            Offset.Zero,
                                            spring(
                                                dampingRatio = if (reducedMotion) Spring.DampingRatioNoBouncy else 0.78f,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                        detached = false
                                        onSnapBack()
                                    }
                                }
                            },
                            onDragCancel = {
                                onDragSpeedChanged(0f, false)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val target = Offset(
                                    (lampOffset.value.x + dragAmount.x).coerceIn(-maxX, maxX),
                                    (lampOffset.value.y + dragAmount.y).coerceIn(-12f, maxY)
                                )
                                val speed = hypot(dragAmount.x, dragAmount.y) * 60f
                                onDragSpeedChanged(speed, true)
                                scope.launch {
                                    lampOffset.snapTo(target)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(width = 72.dp, height = 92.dp)) {
                    drawLantern(
                        glow = lampColor,
                        core = palette.lampCore,
                        flame = flameIntensity.coerceIn(0.25f, 1.2f),
                        halo = !palette.highContrast
                    )
                }

                if (cobwebStrands > 0 && !palette.highContrast) {
                    CobwebOverlay(
                        strandCount = cobwebStrands,
                        swayPhase = 0.4f,
                        modifier = Modifier.size(56.dp)
                    )
                }

                Text(
                    modifier = Modifier.offset(y = 9.dp),
                    text = initial,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (palette.isLight) Color(0xFF231608) else Color(0xFF1D1307)
                )
            }

            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/** Brass lantern: ring, domed cap, tapered glass lit from inside, ribs and foot. */
private fun DrawScope.drawLantern(glow: Color, core: Color, flame: Float, halo: Boolean) {
    val w = size.width
    val h = size.height
    val brassLight = Color(0xFFB08A52)
    val brassDark = Color(0xFF2E2114)
    val brass = Brush.horizontalGradient(listOf(brassDark, brassLight, brassDark), 0f, w)
    val flameCenter = Offset(w * 0.5f, h * 0.6f)

    if (halo) {
        drawCircle(
            brush = Brush.radialGradient(
                listOf(glow.copy(alpha = 0.5f * flame.coerceAtMost(1f)), Color.Transparent),
                center = flameCenter, radius = w * 1.1f
            ),
            radius = w * 1.1f, center = flameCenter
        )
    }

    drawCircle(brass, radius = w * 0.09f, center = Offset(w * 0.5f, h * 0.08f), style = Stroke(w * 0.035f))

    val cap = Path().apply {
        moveTo(w * 0.18f, h * 0.30f)
        cubicTo(w * 0.24f, h * 0.18f, w * 0.40f, h * 0.20f, w * 0.44f, h * 0.13f)
        lineTo(w * 0.56f, h * 0.13f)
        cubicTo(w * 0.60f, h * 0.20f, w * 0.76f, h * 0.18f, w * 0.82f, h * 0.30f)
        close()
    }
    drawPath(cap, brass)

    val glass = Path().apply {
        moveTo(w * 0.25f, h * 0.31f)
        lineTo(w * 0.75f, h * 0.31f)
        cubicTo(w * 0.90f, h * 0.48f, w * 0.82f, h * 0.70f, w * 0.68f, h * 0.84f)
        lineTo(w * 0.32f, h * 0.84f)
        cubicTo(w * 0.18f, h * 0.70f, w * 0.10f, h * 0.48f, w * 0.25f, h * 0.31f)
        close()
    }
    drawPath(
        glass,
        Brush.radialGradient(
            0f to core,
            0.35f to glow.copy(alpha = 0.95f),
            1f to glow.copy(alpha = 0.28f),
            center = flameCenter, radius = w * 0.55f * flame.coerceAtLeast(0.6f)
        )
    )

    listOf(0.37f, 0.63f).forEach { x ->
        drawLine(brassDark.copy(alpha = 0.75f), Offset(w * x, h * 0.31f), Offset(w * x, h * 0.84f), w * 0.022f)
    }
    drawPath(glass, brass, style = Stroke(w * 0.035f))
    drawRoundRect(brass, Offset(w * 0.15f, h * 0.29f), Size(w * 0.70f, h * 0.035f), CornerRadius(4f, 4f))
    drawRoundRect(brass, Offset(w * 0.27f, h * 0.83f), Size(w * 0.46f, h * 0.07f), CornerRadius(5f, 5f))
    drawCircle(brass, radius = w * 0.045f, center = Offset(w * 0.5f, h * 0.93f))
}
