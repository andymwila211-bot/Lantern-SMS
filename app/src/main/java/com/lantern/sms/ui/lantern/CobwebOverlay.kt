package com.lantern.sms.ui.lantern

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CobwebOverlay(
    strandCount: Int,
    swayPhase: Float,
    color: Color = Color(0x55D8D3C8),
    modifier: Modifier = Modifier
) {
    if (strandCount <= 0) return

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val minDim = minOf(w, h)
            val maxDim = maxOf(w, h)
            val sway = sin(swayPhase) * 2.5f
            val count = strandCount.coerceIn(1, 18)
            val anchor = Offset(w * 0.08f, h * 0.06f)
            val rays = (count / 2).coerceIn(2, 6)
            val rings = (count / 3).coerceIn(1, 5)

            val rayPath = Path().apply {
                for (i in 0 until rays) {
                    val angle = 0.15f + (i.toFloat() / rays) * 1.15f
                    val reach = maxDim * (0.48f + (i % 3) * 0.14f)
                    moveTo(anchor.x, anchor.y)
                    lineTo(
                        anchor.x + cos(angle) * reach + sway * 0.5f,
                        anchor.y + sin(angle) * reach
                    )
                }
            }

            val arcPath = Path().apply {
                for (r in 1..rings) {
                    val dist = r * (minDim * 0.16f)
                    moveTo(anchor.x + dist * 0.92f, anchor.y + dist * 0.15f)
                    quadraticTo(
                        anchor.x + dist * 0.72f + sway * 0.4f,
                        anchor.y + dist * 0.78f,
                        anchor.x + dist * 0.14f,
                        anchor.y + dist * 0.95f
                    )
                }
            }

            val rayStroke = Stroke(width = 1f)
            val arcStroke = Stroke(width = 0.85f)
            val arcColor = color.copy(alpha = color.alpha * 0.8f)

            onDrawBehind {
                drawPath(path = rayPath, color = color, style = rayStroke)
                drawPath(path = arcPath, color = arcColor, style = arcStroke)
            }
        }
    )
}
