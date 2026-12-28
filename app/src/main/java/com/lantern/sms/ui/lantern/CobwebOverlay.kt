package com.lantern.sms.ui.lantern

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws delicate cobweb strands across a neglected conversation lamp or row.
 * Strands grow over days past the auto-reply window (computed in Rust).
 */
@Composable
fun CobwebOverlay(
    strandCount: Int,
    swayPhase: Float,
    color: Color = Color(0x55D8D3C8),
    modifier: Modifier = Modifier
) {
    if (strandCount <= 0) return

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sway = sin(swayPhase) * 2.5f
        val count = strandCount.coerceIn(1, 18)

        // Radial anchor strands from top-left corner
        val anchor = Offset(w * 0.08f, h * 0.06f)
        val rays = (count / 2).coerceIn(2, 6)
        for (i in 0 until rays) {
            val angle = (0.15f + (i.toFloat() / rays.coerceAtLeast(1)) * 1.15f)
            val reach = maxOf(w, h) * (0.48f + (i % 3) * 0.14f)
            val end = Offset(
                anchor.x + cos(angle) * reach + sway * 0.5f,
                anchor.y + sin(angle) * reach
            )
            drawLine(
                color = color,
                start = anchor,
                end = end,
                strokeWidth = 1f
            )
        }

        // Delicate sagging concentric silk arcs
        val rings = (count / 3).coerceIn(1, 5)
        for (r in 1..rings) {
            val dist = r * (minOf(w, h) * 0.16f)
            val path = Path()
            val p0 = Offset(anchor.x + dist * 0.92f, anchor.y + dist * 0.15f)
            val pMid = Offset(anchor.x + dist * 0.72f + sway * 0.4f, anchor.y + dist * 0.78f)
            val pEnd = Offset(anchor.x + dist * 0.14f, anchor.y + dist * 0.95f)
            path.moveTo(p0.x, p0.y)
            path.quadraticTo(pMid.x, pMid.y, pEnd.x, pEnd.y)
            drawPath(path = path, color = color.copy(alpha = color.alpha * 0.8f), style = Stroke(width = 0.85f))
        }
    }
}
