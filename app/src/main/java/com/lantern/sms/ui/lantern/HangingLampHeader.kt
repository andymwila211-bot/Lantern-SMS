package com.lantern.sms.ui.lantern

import compose.icons.tablericons.Palette
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.lantern.sms.ui.components.GlassIconButton
import compose.icons.TablerIcons
import compose.icons.tablericons.ArrowLeft
import compose.icons.tablericons.PlayerPause
import compose.icons.tablericons.PlayerPlay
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
 * The conversation's top bar: one slim row, so messages keep the screen.
 * The lamp still comes free: double tap or drag it anywhere to relight the bubbles,
 * long press to lock or unlock its tether.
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
    onOptions: (() -> Unit)? = null,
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
    var headerOrigin by remember { mutableStateOf(Offset.Zero) }
    var headerWidth by remember { mutableStateOf(0f) }
    var slotOrigin by remember { mutableStateOf(Offset.Zero) }
    val restX = slotOrigin.x - headerOrigin.x
    val maxY = with(density) { 360.dp.toPx() }
    val flameX = with(density) { 18.dp.toPx() }
    val flameY = with(density) { 54.dp.toPx() } * LampRenderer.FLAME_Y

    LaunchedEffect(lampOffset.value, slotOrigin, headerOrigin, headerWidth) {
        // x is measured from the header's centre, y from its top
        onLampCenterChanged(
            Offset(
                restX + flameX - headerWidth / 2f + lampOffset.value.x,
                slotOrigin.y - headerOrigin.y + flameY + lampOffset.value.y
            )
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                headerOrigin = it.positionInRoot()
                headerWidth = it.size.width.toFloat()
            }
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        if (showBackButton && onBack != null) {
            GlassIconButton(
                icon = TablerIcons.ArrowLeft,
                contentDescription = "Back to conversations",
                onClick = onBack,
                size = 44.dp,
                iconSize = 19.dp
            )
            Spacer(Modifier.width(6.dp))
        }

        // the outer box holds the lamp's place while the lamp itself travels
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 54.dp)
                .onGloballyPositioned { slotOrigin = it.positionInRoot() }
                .zIndex(1f)
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(lampOffset.value.x.roundToInt(), lampOffset.value.y.roundToInt()) }
                    .size(width = 36.dp, height = 54.dp)
                    .semantics {
                        contentDescription = "Conversation lamp for $title. Double tap to detach and drag. " +
                            if (isLocked) "Long press to unlock the tether." else "Long press to lock the tether."
                    }
                    .pointerInput(isFixed, isLocked, reducedMotion) {
                        if (isFixed) return@pointerInput
                        detectTapGestures(
                            onLongPress = { onToggleLock() },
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
                                    (lampOffset.value.x + dragAmount.x).coerceIn(-restX, (headerWidth - restX).coerceAtLeast(0f)),
                                    (lampOffset.value.y + dragAmount.y).coerceIn(-12f, maxY)
                                )
                                val speed = hypot(dragAmount.x, dragAmount.y) * 60f
                                onDragSpeedChanged(speed, true)
                                scope.launch {
                                    lampOffset.snapTo(target)
                                }
                            }
                        )
                    }
            ) {
                RealLamp(
                    flameColor = lampColor,
                    modifier = Modifier.size(width = 36.dp, height = 54.dp),
                    flame = flameIntensity,
                    halo = !palette.highContrast
                )
                if (cobwebStrands > 0 && !palette.highContrast) {
                    CobwebOverlay(strandCount = cobwebStrands, swayPhase = 0.4f, modifier = Modifier.size(36.dp))
                }
            }
        }

        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank() && subtitle != title) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onOptions != null) {
            GlassIconButton(
                icon = TablerIcons.Palette,
                contentDescription = "Lamp and bubble options",
                tint = lampColor,
                onClick = onOptions,
                size = 44.dp,
                iconSize = 18.dp
            )
        }
        if (isPaused != null && onTogglePause != null) {
            Spacer(Modifier.width(8.dp))
            GlassIconButton(
                icon = if (isPaused) TablerIcons.PlayerPlay else TablerIcons.PlayerPause,
                contentDescription = if (isPaused) "Resume auto-reply for this conversation" else "Pause auto-reply for this conversation",
                tint = if (isPaused) palette.lampAmber else palette.textSecondary,
                accentTint = if (isPaused) palette.lampAmber else null,
                onClick = onTogglePause,
                size = 44.dp,
                iconSize = 18.dp
            )
        }
    }
}
