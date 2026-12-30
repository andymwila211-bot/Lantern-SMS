package com.lantern.sms.ui.lantern

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Allocation-free deterministic procedural noise primitives mirroring our verified
 * visual reference shader: value noise, fBM, ridged multifractal noise, and
 * Worley/Voronoi edge distance (F2 - F1) for realistic branching stone fractures
 * and crumpled paper creases.
 */
object ProceduralNoise {

    @Suppress("NOTHING_TO_INLINE")
    inline fun hash2(ix: Int, iy: Int, seed: Int): Float {
        var h = (ix * 374761393) + (iy * 668265263) + (seed * 1442695041)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toFloat() * (1.0f / 4294967295.0f)
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun hash1(i: Int, seed: Int): Float {
        var h = (i * 374761393) + (seed * 668265263)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toFloat() * (1.0f / 4294967295.0f)
    }

    fun valueNoise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val ux = fx * fx * (3.0f - 2.0f * fx)
        val uy = fy * fy * (3.0f - 2.0f * fy)
        val a = hash2(ix, iy, seed)
        val b = hash2(ix + 1, iy, seed)
        val c = hash2(ix, iy + 1, seed)
        val d = hash2(ix + 1, iy + 1, seed)
        return a + (b - a) * ux + (c - a) * uy + (a - b - c + d) * ux * uy
    }

    fun fbm(x: Float, y: Float, seed: Int, octaves: Int = 4, lacunarity: Float = 2.03f, gain: Float = 0.5f): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        for (o in 0 until octaves) {
            sum += amp * valueNoise(x * freq, y * freq, seed + o * 1013)
            norm += amp
            freq *= lacunarity
            amp *= gain
        }
        return if (norm > 0f) sum / norm else 0f
    }

    fun ridgedFbm(x: Float, y: Float, seed: Int, octaves: Int = 3): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        for (o in 0 until octaves) {
            val n = valueNoise(x * freq, y * freq, seed + o * 2027)
            val r = 1f - abs(n * 2f - 1f)
            sum += amp * (r * r)
            norm += amp
            freq *= 2.07f
            amp *= 0.5f
        }
        return if (norm > 0f) sum / norm else 0f
    }

    /**
     * Voronoi edge distance (F2 - F1). Values near 0 form sharp connected cracks / creases.
     */
    fun worleyEdge(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        var f1 = 99f
        var f2 = 99f
        for (dy in -1..1) {
            for (dx in -1..1) {
                val cx = ix + dx
                val cy = iy + dy
                val px = dx + hash2(cx, cy, seed) * 0.85f + 0.075f - fx
                val py = dy + hash2(cx, cy, seed + 7919) * 0.85f + 0.075f - fy
                val d = sqrt(px * px + py * py)
                if (d < f1) {
                    f2 = f1
                    f1 = d
                } else {
                    f2 = min(f2, d)
                }
            }
        }
        return f2 - f1
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0 + 1e-6f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun packArgb(r: Float, g: Float, b: Float, a: Float): Int {
        val ai = (a.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        val ri = (r.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        val gi = (g.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        val bi = (b.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }
}
