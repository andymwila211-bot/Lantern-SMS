package com.lantern.sms.ui.lantern

import kotlin.math.ceil
import android.text.TextPaint
import android.text.StaticLayout
import android.text.Layout
import android.graphics.Typeface
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Bitmap
import com.lantern.sms.data.local.BubbleMaterial
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws a message slab as a lit height field: shape -> relief -> surface normal -> light.
 * Pure android.graphics so it can be rendered and inspected in a JVM test.
 */
object MaterialRenderer {

    class Spec(
        val material: BubbleMaterial,
        val width: Int,
        val height: Int,
        val density: Float,
        val seed: Int,
        val sent: Boolean,
        val lightX: Float,
        val lightY: Float,
        val lit: Float,
        val lampColor: Int,
        /** Alpha mask of the words, same size as the slab. They are cut into or cast inside it. */
        val lettering: Bitmap? = null
    )

    /** Lays out the words; the slab takes its size from them. */
    fun letter(body: String, footer: String, density: Float, fontScale: Float, maxWidth: Int, serif: Boolean): Bitmap {
        val face = if (serif) Typeface.SERIF else Typeface.SANS_SERIF
        val main = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 19f * density * fontScale
            typeface = Typeface.create(face, Typeface.BOLD)
            letterSpacing = 0.02f
        }
        val small = TextPaint(main).apply { textSize = 12.5f * density * fontScale }
        val padX = (20 * density).toInt()
        val padY = (15 * density).toInt()
        val room = maxWidth - padX * 2
        val wanted = max(Layout.getDesiredWidth(body, main), Layout.getDesiredWidth(footer, small))
        val textWidth = min(room, ceil(wanted).toInt() + 1)
        val top = StaticLayout.Builder.obtain(body, 0, body.length, main, textWidth).setLineSpacing(0f, 1.08f).build()
        val bottom = StaticLayout.Builder.obtain(footer, 0, footer.length, small, textWidth).build()
        val gap = (5 * density).toInt()
        val mask = Bitmap.createBitmap(
            textWidth + padX * 2, top.height + gap + bottom.height + padY * 2, Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(mask)
        canvas.translate(padX.toFloat(), padY.toFloat())
        top.draw(canvas)
        canvas.translate(0f, (top.height + gap).toFloat())
        bottom.draw(canvas)
        return mask
    }

    private fun soften(src: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(src.size)
        for (j in 0 until h) for (i in 0 until w) {
            var sum = 0f
            for (dj in -1..1) for (di in -1..1) {
                sum += src[min(h - 1, max(0, j + dj)) * w + min(w - 1, max(0, i + di))]
            }
            out[j * w + i] = sum / 9f
        }
        return out
    }

    fun padding(density: Float): Int = (14 * density).toInt()

    private fun hash(x: Int, y: Int, s: Int): Float {
        var h = x * 374761393 + y * 668265263 + s * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    private fun noise(x: Float, y: Float, s: Int): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        var fx = x - xi
        var fy = y - yi
        fx *= fx * (3 - 2 * fx)
        fy *= fy * (3 - 2 * fy)
        val a = hash(xi, yi, s)
        val b = hash(xi + 1, yi, s)
        val c = hash(xi, yi + 1, s)
        val d = hash(xi + 1, yi + 1, s)
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy
    }

    private fun fbm(x: Float, y: Float, s: Int): Float =
        noise(x, y, s) * 0.57f + noise(x * 2.1f, y * 2.1f, s + 1) * 0.29f + noise(x * 4.3f, y * 4.3f, s + 2) * 0.14f

    private fun clamp(v: Float) = min(1f, max(0f, v))

    /** Signed distance to the slab outline in dp; negative inside. */
    private fun distance(spec: Spec, x: Float, y: Float, w: Float, h: Float): Float {
        val radius = when (spec.material) {
            BubbleMaterial.JELLY -> min(26f, h / 2f)
            BubbleMaterial.STONE -> min(18f, h / 2f)
            BubbleMaterial.WOOD -> 9f
            BubbleMaterial.STAMP -> 2f
        }
        val qx = abs(x - w / 2f) - (w / 2f - radius)
        val qy = abs(y - h / 2f) - (h / 2f - radius)
        val ox = max(qx, 0f)
        val oy = max(qy, 0f)
        var d = sqrt(ox * ox + oy * oy) + min(max(qx, qy), 0f) - radius
        when (spec.material) {
            BubbleMaterial.STONE -> d += (fbm(x / 15f, y / 15f, spec.seed) - 0.35f) * 6f
            BubbleMaterial.WOOD -> d += (noise(x / 26f, y / 9f, spec.seed) - 0.4f) * 2f
            BubbleMaterial.STAMP -> {
                // perforations bitten out of all four edges
                val pitch = 11f
                val nx = abs(x - (floor(x / pitch) + 0.5f) * pitch)
                val ny = abs(y - (floor(y / pitch) + 0.5f) * pitch)
                val edgeY = min(abs(y), abs(y - h))
                val edgeX = min(abs(x), abs(x - w))
                val bite = min(sqrt(nx * nx + edgeY * edgeY), sqrt(ny * ny + edgeX * edgeX))
                d = max(d, 3.2f - bite)
            }
            BubbleMaterial.JELLY -> Unit
        }
        return d
    }

    private fun relief(spec: Spec, x: Float, y: Float, d: Float): Float {
        if (d >= 0f) return 0f
        val s = spec.seed
        return when (spec.material) {
            BubbleMaterial.JELLY -> {
                val t = clamp(-d / 20f)
                sqrt(1f - (1f - t) * (1f - t)) * 11f
            }
            BubbleMaterial.STONE ->
                sqrt(clamp(-d / 9f)) * 6f + fbm(x / 20f, y / 20f, s + 7) * 5f + noise(x / 2.5f, y / 2.5f, s + 9) * 0.7f
            BubbleMaterial.WOOD -> {
                val t = clamp(-d / 6f)
                t * (2f - t) * 4f + grain(spec, x, y) * 0.5f
            }
            BubbleMaterial.STAMP -> clamp(-d / 2f) * 1.2f + noise(x / 1.6f, y / 1.6f, s + 3) * 0.3f
        }
    }

    private fun grain(spec: Spec, x: Float, y: Float): Float {
        val cx = -40f - (spec.seed % 60)
        val cy = 90f + (spec.seed % 37)
        val dx = (x - cx) * 0.34f
        val dy = y - cy
        val radius = sqrt(dx * dx + dy * dy) + fbm(x / 46f, y / 17f, spec.seed + 11) * 9f
        val ring = sin(radius * 1.15f) * 0.5f + 0.5f
        return ring * ring * ring
    }

    fun render(spec: Spec): Bitmap {
        val pad = padding(spec.density)
        val bw = spec.width + pad * 2
        val bh = spec.height + pad * 2
        val px = 1f / spec.density
        val w = spec.width * px
        val h = spec.height * px

        val dist = FloatArray(bw * bh)
        val z = FloatArray(bw * bh)
        for (j in 0 until bh) for (i in 0 until bw) {
            val x = (i - pad) * px
            val y = (j - pad) * px
            val d = distance(spec, x, y, w, h)
            dist[j * bw + i] = d
            z[j * bw + i] = relief(spec, x, y, d)
        }

        val ink = FloatArray(bw * bh)
        spec.lettering?.let { mask ->
            val pixels = IntArray(mask.width * mask.height)
            mask.getPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
            for (j in 0 until min(mask.height, spec.height)) for (i in 0 until min(mask.width, spec.width)) {
                ink[(j + pad) * bw + i + pad] = (pixels[j * mask.width + i] ushr 24) / 255f
            }
        }
        val cut = soften(ink, bw, bh)
        val depth = when (spec.material) {
            BubbleMaterial.JELLY -> 1.8f
            BubbleMaterial.STONE -> -3.2f
            BubbleMaterial.WOOD -> -3f
            BubbleMaterial.STAMP -> -1f
        }
        for (k in z.indices) if (cut[k] > 0f) z[k] = z[k] * (1f - cut[k] * 0.6f) + cut[k] * (depth + z[k] * 0.6f)

        val thickness = when (spec.material) {
            BubbleMaterial.JELLY -> 7f
            BubbleMaterial.STONE -> 8f
            BubbleMaterial.WOOD -> 8f
            BubbleMaterial.STAMP -> 2f
        }
        val side = (thickness * spec.density).toInt()

        val len = sqrt(spec.lightX * spec.lightX + spec.lightY * spec.lightY).takeIf { it > 0.001f } ?: 1f
        var lx = spec.lightX / len * 0.62f
        var ly = spec.lightY / len * 0.62f
        var lz = 0.68f
        val ll = sqrt(lx * lx + ly * ly + lz * lz)
        lx /= ll; ly /= ll; lz /= ll
        val hl = sqrt(lx * lx + ly * ly + (lz + 1f) * (lz + 1f))
        val hx = lx / hl
        val hy = ly / hl
        val hz = (lz + 1f) / hl

        val lampR = ((spec.lampColor shr 16) and 0xFF) / 255f
        val lampG = ((spec.lampColor shr 8) and 0xFF) / 255f
        val lampB = (spec.lampColor and 0xFF) / 255f
        val reach = 0.35f * spec.lit
        val tintR = 1f - reach + lampR * reach
        val tintG = 1f - reach + lampG * reach
        val tintB = 1f - reach + lampB * reach
        val exposure = 0.78f + 0.22f * spec.lit

        val shadowX = (-lx * 6f * spec.density).toInt()
        val shadowY = ((-ly * 6f + 3f) * spec.density).toInt()
        val out = IntArray(bw * bh)

        for (j in 0 until bh) for (i in 0 until bw) {
            val at = j * bw + i
            val d = dist[at]
            val cover = clamp(0.5f - d * spec.density)

            var shadow = 0f
            val si = i - shadowX
            val sj = j - shadowY
            if (si in 0 until bw && sj in 0 until bh) shadow = clamp((5f - dist[sj * bw + si]) / 10f) * 0.55f

            // the visible front face of the slab, below its top surface
            var wall = 0
            if (cover < 1f) {
                var k = 1
                while (k <= side && !(j - k >= 0 && dist[(j - k) * bw + i] < 0f)) k++
                if (k <= side) wall = k
            }
            if (cover <= 0f) {
                out[at] = if (wall > 0) wallColour(spec, (i - pad) * px, wall / spec.density, thickness)
                else (shadow * 255).toInt() shl 24
                continue
            }

            val dzdx = (z[j * bw + min(i + 1, bw - 1)] - z[j * bw + max(i - 1, 0)]) / (2f * px)
            val dzdy = (z[min(j + 1, bh - 1) * bw + i] - z[max(j - 1, 0) * bw + i]) / (2f * px)
            val nl = sqrt(dzdx * dzdx + dzdy * dzdy + 1f)
            val nx = -dzdx / nl
            val ny = -dzdy / nl
            val nz = 1f / nl

            val diffuse = max(0f, nx * lx + ny * ly + nz * lz)
            var spec1 = max(0f, nx * hx + ny * hy + nz * hz)
            val x = (i - pad) * px
            val y = (j - pad) * px
            val s = spec.seed

            var r: Float
            var g: Float
            var b: Float
            var alpha = 1f
            var gloss = 0f
            val shade = 0.42f + 0.82f * diffuse

            when (spec.material) {
                BubbleMaterial.JELLY -> {
                    if (spec.sent) { r = 168f; g = 84f; b = 22f } else { r = 34f; g = 92f; b = 136f }
                    // light passes through and gathers on the far side
                    val through = max(0f, -(nx * spec.lightX + ny * spec.lightY) / len) * spec.lit
                    r += through * 130f; g += through * 100f; b += through * 70f
                    // trapped air
                    val cell = 17f
                    val cx = floor(x / cell)
                    val cy = floor(y / cell)
                    val pick = hash(cx.toInt(), cy.toInt(), s)
                    if (pick > 0.8f) {
                        val ex = x - (cx + 0.3f + hash(cx.toInt(), cy.toInt(), s + 1) * 0.4f) * cell
                        val ey = y - (cy + 0.3f + hash(cx.toInt(), cy.toInt(), s + 2) * 0.4f) * cell
                        val rad = 1f + pick
                        val ring = 1f - abs(sqrt(ex * ex + ey * ey) - rad)
                        if (ring > 0f) { r += ring * 45f; g += ring * 45f; b += ring * 45f }
                    }
                    repeat(5) { spec1 *= spec1 }
                    spec1 *= spec1
                    gloss = spec1 * 210f * spec.lit
                    alpha = 0.93f
                }
                BubbleMaterial.STONE -> {
                    if (spec.sent) { r = 112f; g = 86f; b = 62f } else { r = 70f; g = 78f; b = 90f }
                    val speck = (noise(x / 1.4f, y / 1.4f, s + 4) - 0.5f) * 34f
                    val cloud = (fbm(x / 34f, y / 34f, s + 5) - 0.5f) * 34f
                    val vein = clamp(1f - abs(fbm(x / 48f, y / 30f, s + 6) - 0.5f) * 55f) * 34f
                    r += speck + cloud + vein; g += speck + cloud + vein; b += speck + cloud + vein
                    repeat(3) { spec1 *= spec1 }
                    gloss = spec1 * 22f
                }
                BubbleMaterial.WOOD -> {
                    if (spec.sent) { r = 128f; g = 76f; b = 38f } else { r = 98f; g = 88f; b = 76f }
                    val line = 1f - grain(spec, x, y) * 0.34f
                    val pore = 1f - clamp(noise(x / 6f, y / 0.9f, s + 8) - 0.72f) * 0.9f
                    r *= line * pore; g *= line * pore; b *= line * pore
                    repeat(4) { spec1 *= spec1 }
                    gloss = spec1 * 55f * spec.lit
                }
                BubbleMaterial.STAMP -> {
                    if (spec.sent) { r = 230f; g = 204f; b = 160f } else { r = 212f; g = 216f; b = 214f }
                    val fibre = (noise(x / 1.2f, y / 4f, s + 2) - 0.5f) * 16f + (fbm(x / 40f, y / 40f, s) - 0.5f) * 20f
                    r += fibre; g += fibre; b += fibre
                    val inset = min(min(x, w - x), min(y, h - y))
                    if (inset > 6f && inset < 7.1f) {
                        if (spec.sent) { r = 150f; g = 78f; b = 40f } else { r = 62f; g = 88f; b = 120f }
                    }
                }
            }

            // inside the letters you see the material's own inner layer
            val word = ink[at]
            if (word > 0f) {
                var ir: Float
                var ig: Float
                var ib: Float
                when (spec.material) {
                    BubbleMaterial.JELLY -> { ir = 255f; ig = 240f; ib = 216f }
                    BubbleMaterial.STONE -> {
                        val grit = (noise(x / 1.3f, y / 1.3f, s + 12) - 0.5f) * 30f
                        ir = 236f + grit; ig = 228f + grit; ib = 212f + grit
                    }
                    BubbleMaterial.WOOD -> {
                        val ring = 1f - grain(spec, x, y) * 0.16f
                        ir = 250f * ring; ig = 214f * ring; ib = 160f * ring
                    }
                    BubbleMaterial.STAMP -> { ir = 34f; ig = 22f; ib = 14f }
                }
                r += (ir - r) * word; g += (ig - g) * word; b += (ib - b) * word
            }

            val light = if (word > 0.4f && spec.material != BubbleMaterial.STAMP) 0.86f + 0.2f * diffuse
                else if (spec.material == BubbleMaterial.STAMP) 0.62f + 0.51f * diffuse else shade
            r = min(255f, r * light * tintR * exposure + gloss)
            g = min(255f, g * light * tintG * exposure + gloss)
            b = min(255f, b * light * tintB * exposure + gloss)

            if (wall > 0) {
                val under = wallColour(spec, x, wall / spec.density, thickness)
                r = r * cover + ((under shr 16) and 0xFF) * (1f - cover)
                g = g * cover + ((under shr 8) and 0xFF) * (1f - cover)
                b = b * cover + (under and 0xFF) * (1f - cover)
            }
            val bodyA = if (wall > 0) 1f else cover * alpha
            val a = bodyA + shadow * (1f - bodyA)
            val mix = if (a > 0f) bodyA / a else 0f
            out[at] = ((a * 255).toInt() shl 24) or
                ((r * mix).toInt() shl 16) or
                ((g * mix).toInt() shl 8) or
                (b * mix).toInt()
        }
        return Bitmap.createBitmap(out, bw, bh, Bitmap.Config.ARGB_8888)
    }

    private fun wallColour(spec: Spec, x: Float, depth: Float, thickness: Float): Int {
        var r: Float
        var g: Float
        var b: Float
        when (spec.material) {
            BubbleMaterial.JELLY -> if (spec.sent) { r = 112f; g = 48f; b = 8f } else { r = 16f; g = 52f; b = 84f }
            BubbleMaterial.STONE -> {
                if (spec.sent) { r = 66f; g = 48f; b = 34f } else { r = 38f; g = 43f; b = 52f }
                val rough = (noise(x / 3f, depth / 2f, spec.seed + 13) - 0.5f) * 30f
                r += rough; g += rough; b += rough
            }
            BubbleMaterial.WOOD -> {
                // cut edge: stacked growth layers
                val layer = sin(depth * 2.4f + noise(x / 14f, depth / 3f, spec.seed + 14) * 3f) * 0.5f + 0.5f
                if (spec.sent) { r = 86f; g = 48f; b = 22f } else { r = 62f; g = 54f; b = 45f }
                val tone = 0.7f + layer * 0.55f
                r *= tone; g *= tone; b *= tone
            }
            BubbleMaterial.STAMP -> { r = 120f; g = 106f; b = 84f }
        }
        val fall = 1f - depth / thickness * 0.45f
        val red = min(255f, max(0f, r * fall)).toInt()
        val green = min(255f, max(0f, g * fall)).toInt()
        val blue = min(255f, max(0f, b * fall)).toInt()
        return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
    }
}
