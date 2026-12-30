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

/** Lightweight, deterministic silk geometry: asymmetrical spokes and sagging capture spirals. */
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
        val scale = minOf(w, h)
        val sway = sin(swayPhase) * scale * 0.006f
        val count = strandCount.coerceIn(1, 18)
        val anchor = Offset(w * 0.045f, h * 0.07f)
        val rays = (count + 3).coerceIn(4, 11)
        val ends = ArrayList<Offset>(rays)

        // Spokes are deliberately nonuniform: real webs are not perfect radial stars.
        for (i in 0 until rays) {
            val t = i.toFloat() / (rays - 1).coerceAtLeast(1)
            val angle = -0.12f + t * 1.62f + sin(i * 2.17f) * 0.075f
            val reach = scale * (0.40f + ((i * 37) % 9) * 0.035f)
            val end = Offset(
                (anchor.x + cos(angle) * reach + sway * (0.35f + i % 3)).coerceIn(0f, w),
                (anchor.y + sin(angle) * reach * (0.72f + (i % 4) * 0.08f)).coerceIn(0f, h)
            )
            ends += end
            val path = Path().apply {
                moveTo(anchor.x, anchor.y)
                quadraticTo(
                    anchor.x + (end.x - anchor.x) * 0.48f + sway,
                    anchor.y + (end.y - anchor.y) * 0.52f + scale * 0.012f * sin(i * 1.7f),
                    end.x, end.y
                )
            }
            drawPath(path, color.copy(alpha = color.alpha * (0.62f + (i % 4) * 0.09f)),
                style = Stroke(width = if (i % 5 == 0) 1.05f else 0.55f))
        }

        // Uneven capture threads connect adjacent spokes. Some strands are omitted,
        // and each thread sags by a different amount under its own weight.
        val rings = (count / 2 + 1).coerceIn(2, 8)
        for (ring in 1..rings) {
            val fraction = ring.toFloat() / (rings + 1)
            for (i in 0 until ends.lastIndex) {
                if ((ring * 11 + i * 7) % 9 == 0) continue
                val a = ends[i]
                val b = ends[i + 1]
                val p0 = Offset(
                    anchor.x + (a.x - anchor.x) * fraction,
                    anchor.y + (a.y - anchor.y) * fraction
                )
                val p1 = Offset(
                    anchor.x + (b.x - anchor.x) * fraction,
                    anchor.y + (b.y - anchor.y) * fraction
                )
                val sag = scale * (0.012f + ((ring * 13 + i * 5) % 7) * 0.004f)
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    quadraticTo(
                        (p0.x + p1.x) * 0.5f + sway * 0.3f,
                        (p0.y + p1.y) * 0.5f + sag,
                        p1.x, p1.y
                    )
                }
                drawPath(path, color.copy(alpha = color.alpha * (0.45f + (i % 3) * 0.08f)),
                    style = Stroke(width = if (ring == 1) 0.75f else 0.48f))
            }
        }

        // Fine anchor silk and a tiny highlight at the attachment point.
        drawCircle(color.copy(alpha = color.alpha * 0.75f), radius = 1.4f, center = anchor)
    }
}
