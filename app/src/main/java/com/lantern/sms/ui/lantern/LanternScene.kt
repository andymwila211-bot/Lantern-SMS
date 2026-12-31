package com.lantern.sms.ui.lantern

import com.lantern.sms.ui.skins.screenBackground
import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import com.lantern.sms.nativebridge.LanternNative
import com.lantern.sms.ui.theme.LocalLanternPalette
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class DustMote(
    val xSeed: Float,
    val ySeed: Float,
    val radius: Float,
    val speed: Float,
    val phase: Float
)

/**
 * Physical dark scene lit by a single hanging lamp.
 * Draws:
 * - Fine cached paper grain over near-black / dawn base
 * - Subtle time-of-day atmospheric tint
 * - Non-linear downward light cone originating from the current lamp position
 * - Deep near-black vignette outside the cone
 * - Optional low-count (<28) drifting dust motes inside the cone (paused in background / battery saver)
 */
@Composable
fun LanternScene(
    lampPosition: Offset,
    lampColor: Color,
    flameIntensity: Float = 1f,
    dustMotesEnabled: Boolean = true,
    flickerEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    assistantPulse: Float = 0f, // 0 idle, >0 listening/thinking/speaking glow shift
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalLanternPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isBatterySaver = remember(context) {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    }

    val animateScene = !palette.highContrast && !reducedMotion && !isBatterySaver &&
        (dustMotesEnabled || flickerEnabled)

    var clockSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animateScene, lifecycleOwner) {
        if (!animateScene) return@LaunchedEffect
        var startNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    if (startNanos == 0L) startNanos = nanos
                    clockSec = ((nanos - startNanos) / 1_000_000_000.0).toFloat()
                }
            }
        }
    }

    val motes = remember {
        val rng = Random(2026)
        List(26) {
            DustMote(
                xSeed = rng.nextFloat(),
                ySeed = rng.nextFloat(),
                radius = 1.1f + rng.nextFloat() * 1.9f,
                speed = 0.015f + rng.nextFloat() * 0.025f,
                phase = rng.nextFloat() * 6.28f
            )
        }
    }

    val paperPaint = remember {
        android.graphics.Paint().apply {
            shader = NoiseTextures.paperShader()
            isAntiAlias = false
        }
    }

    Box(modifier = modifier.fillMaxSize().then(if (palette.woodGrain) Modifier.screenBackground() else Modifier)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Base wall / scene surface
            if (!palette.woodGrain) drawRect(color = palette.sceneBackground)

            if (!palette.highContrast) {
                // Fine time-of-day ambient wash
                drawRect(color = palette.ambientTint)

                // Irregular gentle filament flicker
                val flicker = if (flickerEnabled && !reducedMotion && !isBatterySaver) {
                    1f + sin(clockSec * 5.3f) * 0.03f + sin(clockSec * 11.7f) * 0.018f + cos(clockSec * 2.1f) * 0.025f
                } else 1f
                val effectiveFlame = (flameIntensity * flicker + assistantPulse * 0.25f).coerceIn(0.18f, 1.35f)

                val radius = maxOf(size.width, size.height) * 0.92f
                val coneCenter = Offset(lampPosition.x, lampPosition.y + radius * 0.14f)

                // Primary downward light cone (non-linear radial falloff)
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to lampColor.copy(alpha = (if (palette.isLight) 0.26f else 0.34f) * effectiveFlame),
                        0.22f to lampColor.copy(alpha = (if (palette.isLight) 0.16f else 0.19f) * effectiveFlame),
                        0.50f to lampColor.copy(alpha = (if (palette.isLight) 0.07f else 0.06f) * effectiveFlame),
                        1.0f to Color.Transparent,
                        center = coneCenter,
                        radius = radius
                    )
                )

                // Warm immediate halo around the lamp orb itself
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to palette.lampCore.copy(alpha = 0.28f * effectiveFlame),
                        0.45f to lampColor.copy(alpha = 0.12f * effectiveFlame),
                        1.0f to Color.Transparent,
                        center = lampPosition,
                        radius = minOf(size.width, size.height) * 0.34f
                    ),
                    center = lampPosition,
                    radius = minOf(size.width, size.height) * 0.34f
                )

                // Faint dust motes drifting inside the cone only
                if (dustMotesEnabled && !reducedMotion && !isBatterySaver) {
                    for (m in motes) {
                        val px = (m.xSeed * size.width + sin(clockSec * 0.45f + m.phase) * 28f)
                        val py = ((m.ySeed + clockSec * m.speed) % 1f) * size.height
                        val intensity = LanternNative.coneIntensity(
                            px, py, lampPosition.x, lampPosition.y, radius * 0.85f, 0.88f
                        )
                        if (intensity > 0.12f) {
                            drawCircle(
                                color = palette.lampCore.copy(alpha = (intensity * 0.32f * effectiveFlame).coerceIn(0f, 0.4f)),
                                radius = m.radius,
                                center = Offset(px, py)
                            )
                        }
                    }
                }

                // Deep shadow vignette outside the lamp's reach
                drawRect(
                    brush = Brush.radialGradient(
                        0.32f to Color.Transparent,
                        0.82f to palette.vignetteEdge.copy(alpha = if (palette.isLight) 0.24f else 0.56f),
                        1.0f to palette.vignetteEdge.copy(alpha = if (palette.isLight) 0.38f else 0.78f),
                        center = Offset(size.width * 0.5f, size.height * 0.36f),
                        radius = maxOf(size.width, size.height) * 0.86f
                    )
                )

                // Cached paper-like grain overlay
                if (!palette.woodGrain) drawIntoCanvas { canvas ->
                    paperPaint.alpha = if (palette.isLight) 16 else 22
                    canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paperPaint)
                }
            }
        }
        content()
    }
}
