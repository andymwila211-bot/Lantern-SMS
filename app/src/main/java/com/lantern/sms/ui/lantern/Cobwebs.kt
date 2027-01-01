package com.lantern.sms.ui.lantern

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The neglect laid over the inbox: grime at the edges, settled dust and real spider silk.
 * One transparent ARGB sheet for the whole panel, drawn once and cached.
 */
object Cobwebs {

    fun render(width: Int, height: Int, unit: Float, seed: Int = 7): IntArray {
        val silk = FloatArray(width * height)
        val dust = FloatArray(width * height)
        var draws = 0
        fun random(lo: Float, hi: Float) = lo + (hi - lo) * ProceduralNoise.hash1(500 + draws++, seed)

        // anti-aliased capsule, kept at the strongest coverage so crossings do not blob
        fun segment(target: FloatArray, ax: Float, ay: Float, bx: Float, by: Float, radius: Float, alpha: Float) {
            val reach = radius + 1f
            val x0 = max(0, (min(ax, bx) - reach).toInt())
            val x1 = min(width - 1, (max(ax, bx) + reach).toInt())
            val y0 = max(0, (min(ay, by) - reach).toInt())
            val y1 = min(height - 1, (max(ay, by) + reach).toInt())
            val dx = bx - ax
            val dy = by - ay
            val length = (dx * dx + dy * dy).coerceAtLeast(0.0001f)
            for (y in y0..y1) for (x in x0..x1) {
                val t = (((x - ax) * dx + (y - ay) * dy) / length).coerceIn(0f, 1f)
                val px = x - ax - dx * t
                val py = y - ay - dy * t
                val cover = (radius + 0.5f - sqrt(px * px + py * py)).coerceIn(0f, 1f) * alpha
                val i = y * width + x
                if (cover > target[i]) target[i] = cover
            }
        }

        /** A thread from a to b whose middle hangs by [sagX], [sagY]. */
        fun thread(ax: Float, ay: Float, bx: Float, by: Float, sagX: Float, sagY: Float, radius: Float, alpha: Float) {
            val cx = (ax + bx) / 2f + sagX * 2f
            val cy = (ay + by) / 2f + sagY * 2f
            val steps = (hypot(bx - ax, by - ay) / (7f * unit)).toInt().coerceIn(4, 60)
            var px = ax
            var py = ay
            for (s in 1..steps) {
                val t = s / steps.toFloat()
                val m = 1f - t
                val x = m * m * ax + 2f * m * t * cx + t * t * bx
                val y = m * m * ay + 2f * m * t * cy + t * t * by
                // silk catches the light unevenly along its length
                val glint = 0.55f + 0.9f * ProceduralNoise.valueNoise(x / (23f * unit), y / (23f * unit), seed + 3)
                segment(silk, px, py, x, y, radius, (alpha * glint).coerceAtMost(1f))
                px = x
                py = y
            }
        }

        /** Spokes fanning from an anchor with sagging, partly torn rungs between them. */
        fun web(ox: Float, oy: Float, from: Float, to: Float, size: Float, spokes: Int, alpha: Float) {
            val angle = FloatArray(spokes) {
                val even = from + (to - from) * it / (spokes - 1f)
                if (it == 0 || it == spokes - 1) even else even + random(-0.4f, 0.4f) * (to - from) / spokes
            }
            val reach = FloatArray(spokes) { size * random(0.72f, 1.25f) }
            for (k in 0 until spokes) {
                thread(
                    ox, oy, ox + cos(angle[k]) * reach[k], oy + sin(angle[k]) * reach[k],
                    random(-2f, 2f) * unit, random(0f, 5f) * unit, 0.65f * unit, alpha
                )
            }
            var radius = 13f * unit
            while (radius < size) {
                for (k in 0 until spokes - 1) {
                    if (random(0f, 1f) < 0.13f + 0.22f * radius / size) continue
                    val a = radius * random(0.9f, 1.1f)
                    val b = radius * random(0.9f, 1.1f)
                    val ax = ox + cos(angle[k]) * a
                    val ay = oy + sin(angle[k]) * a
                    val bx = ox + cos(angle[k + 1]) * b
                    val by = oy + sin(angle[k + 1]) * b
                    // rungs bow back towards the anchor and droop under their own weight
                    val pull = random(0.07f, 0.18f)
                    thread(
                        ax, ay, bx, by,
                        (ox - (ax + bx) / 2f) * pull, (oy - (ay + by) / 2f) * pull + radius * 0.04f,
                        0.45f * unit, alpha * 0.8f
                    )
                }
                radius += random(10f, 19f) * unit
            }
            // broken ends hanging loose
            repeat(5) {
                val k = random(0f, spokes - 0.01f).toInt()
                val r = random(0.3f, 0.95f) * size
                val x = ox + cos(angle[k]) * r
                val y = oy + sin(angle[k]) * r
                thread(x, y, x + random(-9f, 9f) * unit, y + random(20f, 70f) * unit, random(-6f, 6f) * unit, 0f, 0.4f * unit, alpha * 0.65f)
            }
        }

        val w = width.toFloat()
        val h = height.toFloat()
        val half = PI.toFloat() / 2f
        val span = min(w, h)
        web(0f, 0f, 0f, half, span * 0.52f, 8, 0.62f)
        web(w, 0f, half, half * 2f, span * 0.66f, 10, 0.66f)
        web(0f, h, -half, 0f, span * 0.56f, 8, 0.52f)
        web(w, h, half * 2f, half * 3f, span * 0.38f, 7, 0.55f)
        web(0f, h * 0.46f, -half * 0.85f, half * 0.85f, span * 0.24f, 6, 0.42f)
        web(w, h * 0.68f, half * 1.15f, half * 2.85f, span * 0.28f, 6, 0.42f)

        // long strays strung across the whole panel
        val strays = floatArrayOf(0.02f, 0.2f, 0.98f, 0.33f, 0.0f, 0.62f, 1f, 0.52f, 0.05f, 0.83f, 0.96f, 0.93f, 0.28f, 0.0f, 1f, 0.17f)
        for (i in strays.indices step 4) {
            val ax = strays[i] * w
            val ay = strays[i + 1] * h
            val bx = strays[i + 2] * w
            val by = strays[i + 3] * h
            val droop = random(18f, 46f) * unit
            thread(ax, ay, bx, by, 0f, droop, 0.5f * unit, 0.3f)
            thread(ax, ay + 5f * unit, bx, by + 3f * unit, random(-8f, 8f) * unit, droop * 1.35f, 0.35f * unit, 0.2f)
        }

        // settled specks and lint
        val specks = (w * h / (unit * unit) / 190f).toInt()
        repeat(specks) {
            val x = random(0f, w)
            var y = random(0f, h)
            if (it % 3 == 0) y = h - (h - y) * (h - y) / h * random(0f, 0.5f)
            val r = random(0.25f, 1f)
            segment(dust, x, y, x + random(-0.8f, 0.8f) * unit, y, r * r * 1.1f * unit, random(0.08f, 0.4f))
        }
        repeat(specks / 60) {
            val x = random(0f, w)
            val y = random(0f, h)
            val mx = x + random(-8f, 8f) * unit
            val my = y + random(-8f, 8f) * unit
            segment(dust, x, y, mx, my, 0.4f * unit, 0.3f)
            segment(dust, mx, my, mx + random(-8f, 8f) * unit, my + random(-8f, 8f) * unit, 0.35f * unit, 0.22f)
        }

        val out = IntArray(width * height)
        Parallel.rows(height) { y ->
            val v = y / unit
            for (x in 0 until width) {
                val u = x / unit
                val edge = min(min(x.toFloat(), w - x) / (w * 0.28f), min(y.toFloat(), h - y) / (h * 0.16f)).coerceIn(0f, 1f)
                val blotch = ProceduralNoise.fbm(u / 70f, v / 70f, seed + 11, 4)
                val stain = ProceduralNoise.smoothstep(0.52f, 0.8f, ProceduralNoise.fbm(u / 34f, v / 46f, seed + 12, 4))
                val grime = ((1f - edge) * (1f - edge) * 0.62f + stain * 0.3f) * (0.55f + blotch * 0.9f)
                // a pale film, thickest where nothing gets wiped
                val film = ProceduralNoise.smoothstep(0.42f, 0.85f, ProceduralNoise.fbm(u / 46f, v / 30f, seed + 13, 4)) *
                    (0.07f + 0.13f * (1f - edge) + 0.12f * (y / h) * (y / h))

                val i = y * width + x
                var r = 0.035f
                var g = 0.022f
                var b = 0.012f
                var a = grime.coerceIn(0f, 0.75f)
                fun over(sr: Float, sg: Float, sb: Float, sa: Float) {
                    val total = sa + a * (1f - sa)
                    if (total <= 0f) return
                    r = (sr * sa + r * a * (1f - sa)) / total
                    g = (sg * sa + g * a * (1f - sa)) / total
                    b = (sb * sa + b * a * (1f - sa)) / total
                    a = total
                }
                over(0.66f, 0.6f, 0.5f, film)
                over(0.7f, 0.62f, 0.5f, dust[i])
                // silk stays thinner over the middle, where the names are read
                over(0.86f, 0.85f, 0.82f, silk[i] * (0.62f + 0.38f * (1f - edge)))
                out[i] = ProceduralNoise.packArgb(r, g, b, a.coerceIn(0f, 1f))
            }
        }
        return out
    }
}
