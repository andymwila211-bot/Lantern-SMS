package com.lantern.sms.ui.lantern

import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lantern.sms.ui.theme.LocalLanternPalette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val FRAME_INTERVAL_NANOS = 41_666_667L

private data class DustMote(
    val xSeed: Float,
    val ySeed: Float,
    val radius: Float,
    val speed: Float,
    val phase: Float
)

@Composable
fun LanternScene(
    lampPosition: Offset,
    lampColor: Color,
    flameIntensity: Float = 1f,
    dustMotesEnabled: Boolean = true,
    flickerEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    assistantPulse: Float = 0f,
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
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var startNanos = 0L
            var lastEmitNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (startNanos == 0L) {
                        startNanos = nanos
                        lastEmitNanos = nanos
                        return@withFrameNanos
                    }
                    if (nanos - lastEmitNanos >= FRAME_INTERVAL_NANOS) {
                        lastEmitNanos = nanos
                        clockSec = ((nanos - startNanos) * 1e-9).toFloat()
                    }
                }
            }
        }
    }

    val motes = remember {
        val rng = Random(2026)
        Array(22) {
            DustMote(
                xSeed = rng.nextFloat(),
                ySeed = rng.nextFloat(),
                radius = 1.1f + rng.nextFloat() * 1.8f,
                speed = 0.015f + rng.nextFloat() * 0.025f,
                phase = rng.nextFloat() * 6.283185f
            )
        }
    }

    val paperPaint = remember(palette.isLight) {
        android.graphics.Paint().apply {
            shader = NoiseTextures.paperShader()
            isAntiAlias = false
            alpha = if (palette.isLight) 16 else 22
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val maxDim = maxOf(w, h)
                    val minDim = minOf(w, h)
                    val coneRadius = maxDim * 0.92f
                    val haloRadius = minDim * 0.34f
                    val coneCenter = Offset(lampPosition.x, lampPosition.y + coneRadius * 0.14f)
                    val vignetteBrush = Brush.radialGradient(
                        0.32f to Color.Transparent,
                        0.82f to palette.vignetteEdge.copy(alpha = if (palette.isLight) 0.24f else 0.56f),
                        1.0f to palette.vignetteEdge.copy(alpha = if (palette.isLight) 0.38f else 0.78f),
                        center = Offset(w * 0.5f, h * 0.36f),
                        radius = maxDim * 0.86f
                    )
                    val baseConeBrush = Brush.radialGradient(
                        0.0f to lampColor.copy(alpha = if (palette.isLight) 0.26f else 0.34f),
                        0.22f to lampColor.copy(alpha = if (palette.isLight) 0.16f else 0.19f),
                        0.50f to lampColor.copy(alpha = if (palette.isLight) 0.07f else 0.06f),
                        1.0f to Color.Transparent,
                        center = coneCenter,
                        radius = coneRadius
                    )
                    val baseHaloBrush = Brush.radialGradient(
                        0.0f to palette.lampCore.copy(alpha = 0.28f),
                        0.45f to lampColor.copy(alpha = 0.12f),
                        1.0f to Color.Transparent,
                        center = lampPosition,
                        radius = haloRadius
                    )
                    val invConeR = 1f / (coneRadius * 0.85f * 0.55f).coerceAtLeast(1f)
                    val invUpR = 1f / (coneRadius * 0.85f * 0.45f).coerceAtLeast(1f)
                    val conePad = coneRadius * 0.85f * 0.28f

                    onDrawBehind {
                        drawRect(color = palette.sceneBackground)
                        if (palette.highContrast) return@onDrawBehind

                        drawRect(color = palette.ambientTint)

                        val t = clockSec
                        val flicker = if (flickerEnabled && !reducedMotion && !isBatterySaver) {
                            1f + sin(t * 5.3f) * 0.03f + sin(t * 11.7f) * 0.018f + cos(t * 2.1f) * 0.025f
                        } else 1f
                        val effectiveFlame = (flameIntensity * flicker + assistantPulse * 0.25f).coerceIn(0.18f, 1.35f)

                        drawRect(brush = baseConeBrush, alpha = effectiveFlame.coerceAtMost(1f))
                        drawCircle(
                            brush = baseHaloBrush,
                            center = lampPosition,
                            radius = haloRadius,
                            alpha = effectiveFlame.coerceAtMost(1f)
                        )

                        if (dustMotesEnabled && !reducedMotion && !isBatterySaver) {
                            for (m in motes) {
                                val px = m.xSeed * w + sin(t * 0.45f + m.phase) * 28f
                                val py = ((m.ySeed + t * m.speed) % 1f) * h
                                val dx = px - lampPosition.x
                                val dy = py - lampPosition.y
                                val dist = sqrt(dx * dx + dy * dy)
                                val downward = if (dy >= 0f) {
                                    val hp = (abs(dx) / (dy * 0.88f + conePad)).coerceIn(0f, 1.6f)
                                    1f / (1f + hp * hp * 0.65f)
                                } else {
                                    val up = (-dy * invUpR).coerceIn(0f, 2f)
                                    (1f - up * 0.55f).coerceAtLeast(0.08f)
                                }
                                val radial = 1f / (1f + (dist * invConeR).toDouble().pow(2.15).toFloat())
                                val intensity = (radial * downward).coerceIn(0f, 1f)
                                if (intensity > 0.12f) {
                                    drawCircle(
                                        color = palette.lampCore,
                                        alpha = (intensity * 0.32f * effectiveFlame).coerceIn(0f, 0.4f),
                                        radius = m.radius,
                                        center = Offset(px, py)
                                    )
                                }
                            }
                        }

                        drawRect(brush = vignetteBrush)

                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawRect(0f, 0f, w, h, paperPaint)
                        }
                    }
                }
        )
        content()
    }
}
