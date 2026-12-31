package com.lantern.sms.ui.lantern

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A hurricane lantern lit like a real object: every metal part is a turned (or tubular) surface
 * with a normal per pixel reflecting a dim room, the chimney is glass, and the flame lights the
 * brass around it. Model space is 100 units wide and [MODEL_HEIGHT] tall.
 */
object LampRenderer {
    const val MODEL_HEIGHT = 150f

    /** Flame centre as a fraction of the lamp's height, for halos drawn around it. */
    const val FLAME_Y = 86f / MODEL_HEIGHT

    private const val SAMPLES = 2

    // turned brass, top to bottom: pairs of (y, radius)
    private val brassProfiles = arrayOf(
        floatArrayOf(17f, 3f, 19f, 6f, 23f, 6.5f, 24f, 4f),
        floatArrayOf(24f, 9f, 27f, 14f, 31f, 15f, 33f, 11f),
        floatArrayOf(33f, 10f, 37f, 13f, 43f, 22f, 49f, 27f, 52f, 27.5f),
        floatArrayOf(52f, 30f, 54f, 31f, 57f, 30f, 58f, 22f),
        floatArrayOf(108f, 18f, 110f, 27f, 113f, 28f, 115f, 23f),
        floatArrayOf(115f, 17f, 119f, 16f, 122f, 24f, 127f, 36f, 133f, 39f, 137f, 37f, 139f, 31f),
        floatArrayOf(139f, 34f, 142f, 36f, 146f, 35f, 148f, 30f)
    )

    private fun radiusAt(profile: FloatArray, y: Float): Float {
        if (y < profile[0] || y > profile[profile.size - 2]) return -1f
        var i = 0
        while (i < profile.size - 4 && y > profile[i + 2]) i += 2
        val t = (y - profile[i]) / (profile[i + 2] - profile[i])
        return profile[i + 1] + (profile[i + 3] - profile[i + 1]) * t
    }

    private fun chimneyRadius(y: Float): Float {
        if (y < 57f || y > 108f) return -1f
        val t = (y - 57f) / 51f
        return 18f + 12.5f * sin(3.14159f * t.pow(1.08f)) - 1.5f * t
    }

    private fun slopeAt(profile: FloatArray, y: Float): Float {
        val a = radiusAt(profile, max(profile[0], y - .9f))
        val b = radiusAt(profile, min(profile[profile.size - 2], y + .9f))
        return (b - a) / 1.8f
    }

    /**
     * Renders the lamp [width] pixels wide. [flameRgb] colours the light; [flame] is its strength.
     * Returns unpremultiplied ARGB, [width] by width * 1.5, on transparency.
     */
    fun render(width: Int, flameRgb: Int = 0xFFA63D, flame: Float = 1f): IntArray {
        val height = (width * MODEL_HEIGHT / 100f).toInt()
        val out = IntArray(width * height)
        val fr = ((flameRgb shr 16) and 255) / 255f
        val fg = ((flameRgb shr 8) and 255) / 255f
        val fb = (flameRgb and 255) / 255f
        val unit = width / 100f
        Parallel.rows(height) { py ->
            val rgba = FloatArray(4)
            for (px in 0 until width) {
                var r = 0f
                var g = 0f
                var b = 0f
                var a = 0f
                for (sy in 0 until SAMPLES) for (sx in 0 until SAMPLES) {
                    val x = (px + (sx + .5f) / SAMPLES) / unit - 50f
                    val y = (py + (sy + .5f) / SAMPLES) / unit
                    shade(x, y, fr, fg, fb, flame, rgba)
                    r += rgba[0] * rgba[3]
                    g += rgba[1] * rgba[3]
                    b += rgba[2] * rgba[3]
                    a += rgba[3]
                }
                val inv = if (a > 0f) 1f / a else 0f
                out[py * width + px] = ProceduralNoise.packArgb(r * inv, g * inv, b * inv, a / (SAMPLES * SAMPLES))
            }
        }
        return out
    }

    // what polished brass sees: a dim warm room with a tall window up and to the left
    private fun environment(nx: Float, ny: Float, nz: Float): Float {
        val rx = 2f * nz * nx
        val ry = 2f * nz * ny
        val sky = .2f + .34f * (-ry).coerceAtLeast(0f) + .1f * ry.coerceAtLeast(0f)
        val window = exp(-((rx + .55f) * (rx + .55f)) / .025f) * 1.05f * (1f - .5f * ry.coerceAtLeast(0f))
        val strip = exp(-((rx - .72f) * (rx - .72f)) / .012f) * .42f
        val above = exp(-((ry + .78f) * (ry + .78f)) / .03f) * .55f
        return sky + window + strip + above
    }

    private fun brass(
        x: Float, y: Float, nx: Float, ny: Float, nz: Float,
        fr: Float, fg: Float, fb: Float, flame: Float, out: FloatArray
    ) {
        val env = environment(nx, ny, nz)
        // tarnish and brushing keep it from looking like plastic
        val tarnish = ProceduralNoise.fbm(x / 9f, y / 7f, 911, 3)
        val brushed = ProceduralNoise.valueNoise(x / 9f, y / .55f, 317)
        val age = .72f + .42f * tarnish + (brushed - .5f) * .14f
        var r = .66f * env * age
        var g = .46f * env * age
        var b = .22f * env * age
        val verdigris = ProceduralNoise.smoothstep(.66f, .82f, ProceduralNoise.fbm(x / 5f, y / 5f, 47, 3))
        r += (.16f * env - r) * verdigris * .5f
        g += (.22f * env - g) * verdigris * .5f
        b += (.16f * env - b) * verdigris * .5f
        // flame light falls on the faces turned toward it
        val toward = if (y < 86f) ny.coerceAtLeast(0f) else (-ny).coerceAtLeast(0f)
        val near = exp(-((y - 86f) * (y - 86f)) / 900f) * toward * flame
        r += fr * near * .75f
        g += fg * near * .6f
        b += fb * near * .4f
        val glint = (nx * -.42f + ny * -.55f + nz * .72f).coerceAtLeast(0f).pow(40f) * .7f
        out[0] = r + glint
        out[1] = g + glint * .9f
        out[2] = b + glint * .66f
        out[3] = 1f
    }

    private fun over(out: FloatArray, r: Float, g: Float, b: Float, a: Float) {
        if (a <= 0f) return
        val below = out[3] * (1f - a)
        val total = a + below
        out[0] = (r * a + out[0] * below) / total
        out[1] = (g * a + out[1] * below) / total
        out[2] = (b * a + out[2] * below) / total
        out[3] = total
    }

    private fun shade(x: Float, y: Float, fr: Float, fg: Float, fb: Float, flame: Float, out: FloatArray) {
        out[0] = 0f
        out[1] = 0f
        out[2] = 0f
        out[3] = 0f
        val metal = FloatArray(4)

        // hanging ring: a torus seen face on
        val ringDist = sqrt(x * x + (y - 10f) * (y - 10f))
        val across = (ringDist - 7.5f) / 1.9f
        if (abs(across) < 1f && ringDist > 0f) {
            val nz = sqrt(1f - across * across)
            brass(x, y, across * x / ringDist, across * (y - 10f) / ringDist, nz, fr, fg, fb, flame, metal)
            over(out, metal[0], metal[1], metal[2], 1f)
        }

        // glass chimney, with the burner and flame inside it
        val glassR = chimneyRadius(y)
        if (glassR > 0f && abs(x) < glassR) {
            val nx = x / glassR
            val nz = sqrt(1f - nx * nx)
            val spread = exp(-((x * x) / 520f + (y - 86f) * (y - 86f) / 620f))
            // smoke-tinted glass, warmly filled by the light inside
            var r = .07f + fr * spread * .62f * flame
            var g = .08f + fg * spread * .52f * flame
            var b = .10f + fb * spread * .36f * flame
            var a = .3f + .55f * spread * flame + .4f * (1f - nz)

            // wick and burner collar
            val burner = if (y > 103f) 9f else 2f
            if (y > 99f && abs(x) < burner) {
                val t = abs(x) / burner
                r = .09f + .3f * fr * (1f - t)
                g = .06f + .2f * fg * (1f - t)
                b = .03f
                a = .95f
            }
            // flame: a teardrop that leans a little
            val ft = (100f - y) / 30f
            if (ft > 0f && ft < 1f) {
                val half = 6.6f * sin(3.14159f * ft.pow(.62f)) * (1f - ft * .28f)
                val lean = sin(ft * 2.6f) * 1.1f * ft
                val d = abs(x - lean) / max(half, .01f)
                val body = (1f - ProceduralNoise.smoothstep(.55f, 1.15f, d)) * ProceduralNoise.smoothstep(1f, .82f, ft)
                if (body > 0f) {
                    val core = (1f - ProceduralNoise.smoothstep(.1f, .75f, d)) * ProceduralNoise.smoothstep(.72f, .3f, ft)
                    val base = ProceduralNoise.smoothstep(.2f, 0f, ft)
                    val cr = fr + (1f - fr) * core - base * fr * .55f
                    val cg = fg * .92f + (.98f - fg * .92f) * core - base * fg * .2f
                    val cb = fb * .7f + (.86f - fb * .7f) * core + base * .45f
                    r += (cr - r) * body
                    g += (cg - g) * body
                    b += (cb - b) * body
                    a = max(a, body)
                }
            }
            // reflections sit on the outside of the glass, over everything inside
            val window = exp(-((nx + .62f) * (nx + .62f)) / .006f) * .55f
            val second = exp(-((nx + .45f) * (nx + .45f)) / .002f) * .2f
            val back = exp(-((nx - .74f) * (nx - .74f)) / .004f) * .24f
            val rim = (1f - nz).pow(3f) * .55f
            val soot = 1f - .5f * ProceduralNoise.smoothstep(72f, 58f, y)
            val shine = (window + second + back) * (.7f + .3f * ProceduralNoise.valueNoise(x / 3f, y / 14f, 5)) + rim
            r = r * soot + shine
            g = g * soot + shine * .96f
            b = b * soot + shine * .9f
            over(out, r, g, b, min(1f, a + shine))
        }

        // side frame tubes, from the hood down to the font
        if (y > 42f && y < 130f) {
            val t = (y - 42f) / 88f
            val centre = 18f + 12f * t + 17f * sin(3.14159f * t.pow(.85f))
            for (side in intArrayOf(-1, 1)) {
                val d = (x - side * centre) / 2.6f
                if (abs(d) < 1f) {
                    brass(x, y, d, 0f, sqrt(1f - d * d), fr, fg, fb, flame, metal)
                    over(out, metal[0], metal[1], metal[2], 1f)
                }
            }
        }
        for (profile in brassProfiles) {
            val radius = radiusAt(profile, y)
            if (radius <= 0f || abs(x) >= radius) continue
            val nx = x / radius
            val flat = sqrt(1f - nx * nx)
            val slope = slopeAt(profile, y).coerceIn(-2.2f, 2.2f)
            val length = sqrt(1f + slope * slope)
            brass(x, y, nx / length, -slope / length * flat, flat / length, fr, fg, fb, flame, metal)
            // grooves turned into the metal where one part seats on the next
            val seat = min(y - profile[0], profile[profile.size - 2] - y)
            val groove = .55f + .45f * ProceduralNoise.smoothstep(0f, 1.6f, seat)
            over(out, metal[0] * groove, metal[1] * groove, metal[2] * groove, 1f)
        }

        // two guard wires across the chimney
        for (wireY in floatArrayOf(73f, 93f)) {
            val bow = wireY + 3f * (1f - (x / 40f) * (x / 40f))
            val d = (y - bow) / .85f
            if (abs(d) < 1f && abs(x) < 42f) {
                brass(x, y, x / 60f, d, sqrt(max(0f, 1f - d * d - x * x / 3600f)), fr, fg, fb, flame, metal)
                over(out, metal[0], metal[1], metal[2], 1f)
            }
        }
    }
}
