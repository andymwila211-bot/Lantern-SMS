package com.lantern.sms.ui.lantern

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import kotlin.math.tanh
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Photorealistic surface-integrated procedural material engine for Lantern SMS.
 *
 * Unlike flat UI overlays, BOTH the material surface AND the message typography
 * are synthesized together in a single physical lighting pass so letters genuinely
 * live IN/ON every object:
 *  - JELLY: Subsurface-glowing letters suspended inside volumetric glass beneath
 *           the curved specular reflection ribbon, rim Fresnel, and caustic spill.
 *  - STONE: Real 3D chiseled engraving — text mask is subtracted directly into the
 *           rock heightfield before finite-difference normal lighting, with AO grooves,
 *           granite grain peeking through, chiselled facets, sparse wandering fractures, optional SPLIT_ROCK
 *           (two broken slabs fitted together), and optional veined little leaf.
 *  - WOOD:  Pyrographed / wood-burned lettering with soft toasted fiber halo,
 *           recessed grain normal lighting, oval heartwood knots, and optional leaf.
 *  - STAMP: Letterpress ink multiplied straight onto crumpled Voronoi paper folds
 *           and fibrous cotton tooth alongside faded circular/wavy postmarks.
 */
object ProceduralBubbleEngine {

    /** Padding (in logical render pixels) around the bubble body for shadows, glows, and leaves. */
    const val OVERFLOW_PAD_PX = 24

    // 16 MB bitmap cache keeps scrolling smooth even on 2 GB RAM Android devices.
    private val cache = object : LruCache<String, Bitmap>(22 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    /** Text laid out once; the bubble is sized from this and painted from the same layouts. */
    class Lettering(
        val body: StaticLayout,
        val footer: StaticLayout,
        val width: Int,
        val height: Int,
        val textX: Float,
        val textY: Float,
        val key: String
    )

    fun layoutText(
        seed: Int,
        body: String,
        footer: String,
        density: Float,
        fontScale: Float,
        maxBubblePx: Int
    ): Lettering {
        val face = Typeface.SANS_SERIF
        val padX = 20f * density
        val limit = (maxBubblePx - padX * 2).toInt().coerceAtLeast(48)

        fun build(text: String, size: Float, weight: Int, alpha: Int): StaticLayout {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(face, weight)
                textSize = size * density * fontScale
                color = android.graphics.Color.argb(alpha, 255, 255, 255)
            }
            val natural = text.split('\n').maxOf { Layout.getDesiredWidth(it, paint) }
            val width = kotlin.math.ceil(natural).toInt().coerceIn(1, limit)
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setLineSpacing(0f, 1.06f)
                .build()
        }

        val main = build(body, 17.5f, Typeface.BOLD, 255)
        val meta = build(footer, 12f, Typeface.BOLD, 255)
        val gap = 3f * density
        val textW = max(main.width, meta.width)
        val textH = main.height + gap + meta.height
        val padY = 19f * density
        // room for a leaf so it never sits on the first line
        val variant = BubbleVariationPicker.variantFor(seed)
        val leafRoom = if (variant == BubbleShapeVariant.WITH_LEAF || variant == BubbleShapeVariant.BENT_WITH_LEAF) 14f * density else 0f
        val width = max((textW + padX * 2).roundToInt(), (88f * density).roundToInt())
        val height = (textH + padY * 2 + leafRoom).roundToInt()
        return Lettering(main, meta, width, height, (width - textW) / 2f, padY + leafRoom, "$body|$footer|$width|$height")
    }

    fun cached(isSent: Boolean, seed: Int, text: Lettering): Bitmap? =
        cache.get("$isSent|$seed|${text.key}")

    /** Call off the main thread. The bitmap extends OVERFLOW_PAD_PX beyond the bubble on every side. */
    fun getOrRender(isSent: Boolean, seed: Int, text: Lettering, urgent: Boolean = true): Bitmap {
        cached(isSent, seed, text)?.let { return it }
        if (urgent) waiting.incrementAndGet()
        try {
            // one render at a time, each using every core
            while (!urgent && waiting.get() > 0) Thread.sleep(4)
            synchronized(renderLock) {
                return cached(isSent, seed, text) ?: render(isSent, seed, text)
            }
        } finally {
            if (urgent) waiting.decrementAndGet()
        }
    }

    private val renderLock = Any()
    private val waiting = java.util.concurrent.atomic.AtomicInteger()

    private fun render(isSent: Boolean, seed: Int, text: Lettering): Bitmap {
        val variant = BubbleVariationPicker.variantFor(seed)
        val bendAmp = when (variant) {
            BubbleShapeVariant.BENT_UP, BubbleShapeVariant.BENT_WITH_LEAF -> -3.2f - ProceduralNoise.hash1(2, seed) * 2.2f
            BubbleShapeVariant.BENT_DOWN -> 3.2f + ProceduralNoise.hash1(2, seed) * 2.2f
            else -> 0f
        }
        val withLeaf = variant == BubbleShapeVariant.WITH_LEAF || variant == BubbleShapeVariant.BENT_WITH_LEAF
        val w = text.width
        val h = text.height
        val pad = OVERFLOW_PAD_PX
        val mask = renderSurfaceTextMask(w + pad * 2, h + pad * 2, pad, bendAmp, text)

        val bmp = renderWood(w, h, pad, isSent, seed, bendAmp, withLeaf, mask, text.body.paint.textSize / 24f)
        cache.put("$isSent|$seed|${text.key}", bmp)
        return bmp
    }

    /** Text as a [0..1] alpha mask, following the slab's bend. */
    private fun renderSurfaceTextMask(tw: Int, th: Int, pad: Int, bendAmp: Float, text: Lettering): FloatArray {
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.translate(pad + text.textX, pad + text.textY + bendAmp * 0.6f)
        text.body.draw(canvas)
        canvas.translate(0f, text.body.height + 3f)
        text.footer.draw(canvas)

        val pixels = IntArray(tw * th)
        bmp.getPixels(pixels, 0, tw, 0, 0, tw, th)
        bmp.recycle()
        return FloatArray(tw * th) { ((pixels[it] ushr 24) and 0xFF) / 255f }
    }

    /** Fast separable box-blur approximation of Gaussian blur for halos and carved bevels. */
    private fun blurField(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        if (radius <= 0) return src
        val tmp = FloatArray(w * h)
        val dst = FloatArray(w * h)
        val inv = 1f / (radius * 2 + 1)

        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            for (k in -radius..radius) {
                acc += src[row + k.coerceIn(0, w - 1)]
            }
            for (x in 0 until w) {
                tmp[row + x] = acc * inv
                val addIdx = (x + radius + 1).coerceAtMost(w - 1)
                val subIdx = (x - radius).coerceAtLeast(0)
                acc += src[row + addIdx] - src[row + subIdx]
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var acc = 0f
            for (k in -radius..radius) {
                acc += tmp[k.coerceIn(0, h - 1) * w + x]
            }
            for (y in 0 until h) {
                dst[y * w + x] = acc * inv
                val addIdx = (y + radius + 1).coerceAtMost(h - 1)
                val subIdx = (y - radius).coerceAtLeast(0)
                acc += tmp[addIdx * w + x] - tmp[subIdx * w + x]
            }
        }
        return dst
    }

    // -----------------------------------------------------------------------
    // MATERIAL 3: WOOD (live-edge plank: bark rim, growth rings, knots, checks)
    // Geometry is in "units" tied to the lettering size, so the plank keeps its
    // proportions at any density or font scale.
    // -----------------------------------------------------------------------
    private class Knot(
        val x: Float, val y: Float, val rx: Float, val ry: Float,
        val cos: Float, val sin: Float, val heartSlope: Float, val heartDepth: Float
    )

    private fun renderWood(
        w: Int,
        h: Int,
        pad: Int,
        isSent: Boolean,
        seed: Int,
        bendAmp: Float,
        withLeaf: Boolean,
        textMask: FloatArray,
        unit: Float
    ): Bitmap {
        val tw = w + pad * 2
        val th = h + pad * 2
        val size = tw * th
        val wu = w / unit
        val hu = h / unit
        fun noise(x: Float, y: Float, salt: Int, octaves: Int = 3) =
            ProceduralNoise.fbm(x, y, seed + salt, octaves)
        fun step(a: Float, b: Float, x: Float) = ProceduralNoise.smoothstep(a, b, x)
        fun rand(i: Int, lo: Float, hi: Float) = lo + (hi - lo) * ProceduralNoise.hash1(i, seed)

        val textHalo = blurField(textMask, tw, th, radius = 6)

        val knotSpecs = mutableListOf(
            floatArrayOf(wu * rand(101, .72f, .86f), rand(102, 13f, 18f), rand(103, 12f, 15f), rand(104, 8f, 9.5f)),
            floatArrayOf(wu * rand(105, .34f, .55f), hu - rand(106, 15f, 19f), rand(107, 14f, 17f), rand(108, 8.5f, 10.5f))
        )
        if (wu > 270f) knotSpecs.add(floatArrayOf(wu - rand(109, 26f, 40f), hu * rand(110, .62f, .72f), 10f, 8f))
        val knots = knotSpecs.mapIndexed { n, k ->
            val angle = rand(120 + n, -.4f, .4f)
            val scale = rand(130 + n, .75f, 1.1f)
            Knot(k[0], k[1], k[2] * scale, k[3] * scale, cos(angle), sin(angle), rand(140 + n, -.7f, .7f), rand(150 + n, .2f, 1f))
        }

        // the live edge wanders and swells around each knot; computed once per column / row
        val top = FloatArray(tw)
        val bottom = FloatArray(tw)
        val barkTop = FloatArray(tw)
        val barkBottom = FloatArray(tw)
        for (x in 0 until tw) {
            val xu = (x - pad + .5f) / unit
            var t = 5f + (noise(xu / 70f, 0f, 1) - .5f) * 13f + (noise(xu / 11f, 0f, 2) - .5f) * 3.4f
            var b = hu - 5f + (noise(xu / 60f, 0f, 3) - .5f) * 14f + (noise(xu / 10f, 0f, 4) - .5f) * 3.4f
            for (k in knots) {
                val d = (xu - k.x) / (k.rx * 1.7f)
                val bump = exp(-d * d)
                if (k.y < hu * .3f) t -= 7.5f * bump
                if (k.y > hu * .7f) b += 6.5f * bump
            }
            top[x] = t
            bottom[x] = b
            barkTop[x] = 1.8f + step(.35f, .75f, noise(xu / 45f, 0f, 40)) * 3.6f
            barkBottom[x] = 2.6f + step(.35f, .75f, noise(xu / 38f, 0f, 41)) * 4.6f
        }
        val left = FloatArray(th)
        val right = FloatArray(th)
        Parallel.rows(th) { y ->
            val yu = (y - pad + .5f) / unit
            left[y] = 4f + (noise(0f, yu / 30f, 5) - .5f) * 7f + (noise(0f, yu / 6f, 6) - .5f) * 1.4f
            right[y] = wu - 4f + (noise(0f, yu / 27f, 7) - .5f) * 8f + (noise(0f, yu / 6f, 8) - .5f) * 1.4f
        }

        // unevenly spaced growth rings
        val spacing = floatArrayOf(4.5f, 6f, 8f, 11f, 15f)
        val ringEdge = ArrayList<Float>().apply { add(-60f) }
        while (ringEdge.last() < hu + 60f) {
            ringEdge.add(ringEdge.last() + spacing[(ProceduralNoise.hash1(200 + ringEdge.size, seed) * 4.99f).toInt()])
        }
        val ringStrength = FloatArray(ringEdge.size) { rand(400 + it, .3f, 1f) }

        val base = if (isSent) floatArrayOf(154f, 96f, 54f) else floatArrayOf(188f, 133f, 80f)
        val late = if (isSent) floatArrayOf(82f, 44f, 22f) else floatArrayOf(101f, 58f, 28f)
        val pale = if (isSent) floatArrayOf(190f, 128f, 76f) else floatArrayOf(219f, 171f, 113f)
        val ink = if (isSent) floatArrayOf(30f, 12f, 4f) else floatArrayOf(48f, 22f, 7f)

        val red = FloatArray(size)
        val green = FloatArray(size)
        val blue = FloatArray(size)
        val height = FloatArray(size)
        val alpha = FloatArray(size)
        val sdfBuf = FloatArray(size)
        val barkBuf = FloatArray(size)
        fun smoothMax(a: Float, b: Float) = max(a, b) + max(7f - abs(a - b), 0f).let { it * it / 28f }

        Parallel.rows(th) { y ->
            val color = FloatArray(3)
            fun blend(r: Float, g: Float, b: Float, amount: Float) {
                color[0] += (r - color[0]) * amount
                color[1] += (g - color[1]) * amount
                color[2] += (b - color[2]) * amount
            }
            fun shade(factor: Float) {
                color[0] *= factor
                color[1] *= factor
                color[2] *= factor
            }
            val row = y * tw
            val yPlain = (y - pad + .5f) / unit
            for (x in 0 until tw) {
                val idx = row + x
                val xu = (x - pad + .5f) / unit
                val nx = (x - tw * .5f) / (w * .5f)
                val yu = yPlain - bendAmp * (1f - nx * nx) / unit
                val sdf = smoothMax(smoothMax(top[x] - yu, yu - bottom[x]), smoothMax(left[y] - xu, xu - right[y]))
                sdfBuf[idx] = sdf
                alpha[idx] = 1f - step(-.5f, .7f, sdf)
                if (alpha[idx] <= .004f) continue
                val clear = (1f - textHalo[idx] * 7f).coerceIn(0f, 1f)

                // ring coordinate flows along the board and parts around knots
                var v = yu + (noise(xu / 130f, yu / 90f, 9) - .5f) * 34f + (noise(xu / 55f, yu / 34f, 10) - .5f) * 6f +
                    (yu - hu / 2f) * (noise(xu / 100f, 0f, 11) - .5f) * .5f
                for (k in knots) {
                    val dx = (xu - k.x) / (k.rx * 2.6f)
                    val dy = (yu - k.y) / (k.ry * 1.9f)
                    v -= tanh((yu - k.y) / (k.ry * .55f)) * k.ry * 1.5f * exp(-(dx * dx + dy * dy))
                }
                v += (noise(xu / 16f, yu / 6f, 12) - .5f) * .9f
                var lo = 0
                var hi = ringEdge.size - 2
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (ringEdge[mid] < v) lo = mid else hi = mid - 1
                }
                val f = (v - ringEdge[lo]) / (ringEdge[lo + 1] - ringEdge[lo])
                val ring = step(.55f, .9f, f) * (1f - step(.9f, 1f, f)) * ringStrength[lo]
                val band = noise(v / 14f, xu / 400f, 13)
                val fibre = noise(xu / 14f, v / .9f, 14)
                val fleck = step(.68f, .82f, ProceduralNoise.valueNoise(xu / 3.2f, yu / .8f, seed + 15))

                val light = step(.45f, .75f, band)
                val dark = step(.55f, .28f, band) * .45f
                for (c in 0..2) color[c] = base[c] + (pale[c] - base[c]) * light + (late[c] - base[c]) * dark
                blend(late[0], late[1], late[2], (ring * .72f).coerceIn(0f, 1f))
                shade((1f + (fibre - .5f) * .15f) * (1f - fleck * .09f))
                var z = -ring * .3f + (fibre - .5f) * .2f

                for ((n, k) in knots.withIndex()) {
                    val dx = xu - k.x
                    val dy = yu - k.y
                    if (abs(dx) > k.rx * 3f || abs(dy) > k.ry * 3f) continue
                    val ux = dx * k.cos + dy * k.sin
                    val uy = -dx * k.sin + dy * k.cos
                    val ex = ux / k.rx
                    val ey = uy / k.ry
                    val r = sqrt(ex * ex + ey * ey) + (noise(xu / 4f, yu / 4f, 20 + n) - .5f) * .5f
                    val halo = 1f - step(.9f, 1.75f, r)
                    blend(late[0] * 1.05f, late[1] * 1.05f, late[2] * 1.05f, halo * (.35f + .45f * (.5f + .5f * sin(r * 13f))) * (.4f + .6f * clear))
                    val core = (1f - step(.55f, .78f, r)) * clear
                    blend(46f, 22f, 10f, core)
                    blend(108f, 62f, 30f, core * step(.5f, .9f, sin(r * 19f)) * .45f)
                    val line = (uy - ux * k.heartSlope) / .55f
                    val heart = exp(-line * line) * (1f - step(.3f, .7f, r)) * k.heartDepth * clear
                    shade(1f - heart * .65f)
                    z += halo * .8f - core * .3f - heart
                }

                // splits run in from both ends; short checks come off the long edges
                var crack = 0f
                fun consider(t: Float, offset: Float, width: Float) {
                    if (t > 0f) crack = max(crack, 1f - step(width * .35f, width + .45f, offset))
                }
                val jag = (noise(xu / 13f, yu / 13f, 30) - .5f) * 6f + (noise(xu / 3f, yu / 3f, 31) - .5f) * 1.8f
                for (side in 0..1) {
                    val at = hu * if (side == 0) rand(300, .46f, .54f) else rand(301, .62f, .76f)
                    val length = wu * if (side == 0) rand(302, .15f, .24f) else rand(303, .08f, .14f)
                    val dist = if (side == 0) xu - left[y] else right[y] - xu
                    val t = 1f - dist / length
                    val width = t.coerceIn(0f, 1f).pow(1.25f) * if (side == 0) 3.1f else 2.1f
                    consider(t, abs(yu - at - jag - dist * rand(304 + side, -.04f, .04f)), width)
                }
                for (n in 0..2) {
                    val from = wu * rand(310 + n, .08f, .94f)
                    val dist = if (n % 2 == 0) yu - top[x] else bottom[x] - yu
                    val t = 1f - dist / rand(320 + n, 7f, 14f)
                    consider(t, abs(xu - from - dist * rand(330 + n, -.55f, .55f) - jag * .6f), t.coerceIn(0f, 1f) * 1.25f)
                }
                crack *= clear
                blend(28f, 13f, 5f, crack * .94f)
                z -= crack * 3.2f

                // bark rim along the two live edges
                val wobble = (noise(xu / 9f, yu / 5f, 42) - .5f) * 1.8f
                val fromTop = yu - top[x] + wobble
                val fromBottom = bottom[x] - yu + wobble
                val bark = max(
                    1f - step(barkTop[x] - .35f, barkTop[x] + .35f, fromTop),
                    1f - step(barkBottom[x] - .35f, barkBottom[x] + .35f, fromBottom)
                )
                val bn = noise(xu / 6f, yu / 1.7f, 43)
                val furrow = step(.35f, .75f, bn)
                blend(50f + 54f * furrow, 29f + 39f * furrow, 16f + 24f * furrow, bark)
                val c1 = (fromTop - barkTop[x] - 1.2f) / 1.1f
                val c2 = (fromBottom - barkBottom[x] - 1.2f) / 1.1f
                blend(late[0] * .8f, late[1] * .8f, late[2] * .8f, ((exp(-c1 * c1) + exp(-c2 * c2)) * .85f).coerceIn(0f, 1f))
                z += bark * ((bn - .5f) * 2f - .5f)

                shade(1f - (1f - step(1f, 6f, min(xu - left[y], right[y] - xu))) * .3f)

                val bevel = (-sdf / 11f).coerceIn(0f, 1f)
                height[idx] = sqrt(1f - (1f - bevel) * (1f - bevel)) * 9f + z * 1.1f + (noise(xu / 40f, yu / 30f, 45) - .5f) * 3f
                red[idx] = color[0]
                green[idx] = color[1]
                blue[idx] = color[2]
                barkBuf[idx] = bark
            }
        }

        val shadow = blurField(blurField(alpha, tw, th, radius = 5), tw, th, radius = 5)
        val pixels = IntArray(size)
        val dropX = (2f * unit).roundToInt()
        val dropY = (8f * unit).roundToInt()
        Parallel.rows(th) { y ->
            val row = y * tw
            for (x in 0 until tw) {
                val idx = row + x
                val sx = x - dropX
                val sy = y - dropY
                val sh = if (sx >= 0 && sy >= 0) shadow[sy * tw + sx] * .72f else 0f
                val a = alpha[idx]
                if (a <= .004f) {
                    pixels[idx] = ProceduralNoise.packArgb(0f, 0f, 0f, sh)
                    continue
                }
                // one warm light from the upper left
                val gx = (height[row + min(x + 1, tw - 1)] - height[row + max(x - 1, 0)]) * .5f * unit
                val gy = (height[min(y + 1, th - 1) * tw + x] - height[max(y - 1, 0) * tw + x]) * .5f * unit
                val inv = 1f / sqrt(gx * gx + gy * gy + 1f)
                val diffuse = ((gx * .302f + gy * .724f + .623f) * inv).coerceIn(0f, 1f)
                val gloss = ((gx * .163f + gy * .407f + .9f) * inv).coerceIn(0f, 1f).pow(24) * 20f * (1f - barkBuf[idx])
                val lit = (.45f + .8f * diffuse) * (1f - .14f * (1f - step(0f, 4f, -sdfBuf[idx])))

                // burnt lettering with a lit lower lip
                val t = textMask[idx]
                val lip = (textMask[max(y - 1, 0) * tw + x] - t).coerceIn(0f, 1f) * if (isSent) .7f else 1f
                var r = red[idx] * lit + gloss + lip * 60f
                var g = green[idx] * lit + gloss * .86f + lip * 38f
                var b = blue[idx] * lit + gloss * .66f + lip * 18f
                r += (ink[0] - r) * t * .96f
                g += (ink[1] - g) * t * .96f
                b += (ink[2] - b) * t * .96f

                val outA = a + sh * (1f - a)
                val keep = a / (outA + 1e-6f)
                pixels[idx] = ProceduralNoise.packArgb(r / 255f * keep, g / 255f * keep, b / 255f * keep, outA)
            }
        }

        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, tw, 0, 0, tw, th)
        if (withLeaf) {
            val lxPos = pad + w * (if (!isSent) 0.93f else 0.07f)
            drawPhotorealLeaf(bmp, lxPos, pad + 4f, if (!isSent) -32f else -148f, scale = 0.80f, seed = seed)
        }
        return bmp
    }

    // -----------------------------------------------------------------------
    // Photorealistic 3D Normal-Mapped Botanical Leaf Renderer
    // (Serrated organic contour, V-fold midrib, pillowed lateral veins,
    // waxy cuticle specular, backlit translucency, weathered tip & petiole)
    // -----------------------------------------------------------------------
    private fun drawPhotorealLeaf(
        target: Bitmap,
        cx: Float,
        cy: Float,
        angleDeg: Float,
        scale: Float,
        seed: Int
    ) {
        val w = (78f * scale).roundToInt().coerceAtLeast(24)
        val h = (78f * scale).roundToInt().coerceAtLeast(24)
        val size = w * h
        val heightBuf = FloatArray(size)
        val alphaBuf = FloatArray(size)
        val isStemBuf = BooleanArray(size)
        val tBuf = FloatArray(size)
        val uBuf = FloatArray(size)
        val midribBuf = FloatArray(size)
        val veinBuf = FloatArray(size)
        val sdfBuf = FloatArray(size)
        val stemShadeBuf = FloatArray(size)
        val lxBuf = FloatArray(size)
        val lyBuf = FloatArray(size)

        val ox = w * 0.5f
        val oy = h * 0.5f
        val ang = Math.toRadians(angleDeg.toDouble())
        val ca = cos(ang).toFloat()
        val sa = sin(ang).toFloat()
        val len = 40f
        val asymSign = if (seed % 2 == 0) 1f else -1f

        for (j in 0 until h) {
            val row = j * w
            val dy = (j - oy) / scale
            for (i in 0 until w) {
                val idx = row + i
                val dx = (i - ox) / scale
                val lx = dx * ca + dy * sa
                val ly = -dx * sa + dy * ca
                lxBuf[idx] = lx
                lyBuf[idx] = ly

                val t = (lx + 18f) / len
                val tC = t.coerceIn(0f, 1f)
                val midCurve = sin(tC * PI.toFloat()) * 2.1f + (tC * tC) * 1.1f * asymSign
                val lyC = ly - midCurve
                val asym = if (lyC >= 0f) 1.06f else 0.94f

                val baseProfile = sin(PI.toFloat() * tC.pow(0.62f)) * (1f - 0.16f * tC.pow(2.2f))
                val serration = (sin(tC * 34f + seed * 0.7f) * 0.5f + 0.5f) * 0.72f * sin(tC * PI.toFloat())
                val edgeJit = (ProceduralNoise.valueNoise(tC * 9f, if (lyC >= 0f) 3f else -3f, seed + 19) - 0.5f) * 1.4f
                val tipPinch = ProceduralNoise.smoothstep(1f, 0.90f, tC)
                val halfW = max(0f, (11.6f * baseProfile * asym) + serration + edgeJit) * (0.12f + 0.88f * tipPinch)

                val dBlade = max(abs(lyC) - halfW, max(-t, t - 1f) * len)
                val stemY = midCurve + (lx + 18f) * -0.09f
                val stemHw = 0.85f + 0.55f * ProceduralNoise.smoothstep(-29f, -17f, lx)
                val dStem = max(abs(ly - stemY) - stemHw, max(-29f - lx, lx + 16.5f))

                val isStem = dStem < dBlade
                val sdf = min(dBlade, dStem)
                val alpha = 1f - ProceduralNoise.smoothstep(-0.65f, 0.65f, sdf)
                alphaBuf[idx] = alpha
                sdfBuf[idx] = sdf
                isStemBuf[idx] = isStem
                if (alpha <= 0.004f) continue

                val u = (lyC / (halfW + 1e-4f)).coerceIn(-1f, 1f)
                val au = abs(u)
                val veinPhase = (tC * 7.2f - au.pow(0.88f) * 1.95f) * PI.toFloat()
                val veinWave = abs(sin(veinPhase))
                val veinGroove = exp(-(veinWave / 0.14f).pow(2)) *
                    ProceduralNoise.smoothstep(0.04f, 0.18f, au) *
                    ProceduralNoise.smoothstep(0.98f, 0.72f, au) *
                    ProceduralNoise.smoothstep(0.02f, 0.12f, tC) *
                    ProceduralNoise.smoothstep(0.98f, 0.82f, tC)
                val pillow = (1f - abs(cos(veinPhase)) * 0.45f) * sin(au * PI.toFloat()) * 0.14f
                val midHw = 1.15f * (1f - tC * 0.76f) + 0.18f
                val midrib = exp(-(lyC / midHw).pow(2)) *
                    ProceduralNoise.smoothstep(-0.02f, 0.05f, t) *
                    ProceduralNoise.smoothstep(1f, 0.82f, t)

                val vFold = au.pow(1.25f) * 0.52f - au.pow(3.2f) * 0.24f
                val lenArch = sin(tC * PI.toFloat()) * 0.45f - tC.pow(2.6f) * 0.28f
                val micro = (ProceduralNoise.valueNoise(lx * 0.85f, ly * 0.85f, seed + 101) - 0.5f) * 0.06f

                tBuf[idx] = tC
                uBuf[idx] = au
                midribBuf[idx] = midrib
                veinBuf[idx] = veinGroove
                stemShadeBuf[idx] = 0.55f + 0.50f * ProceduralNoise.smoothstep(-1f, 1f, -(ly - stemY) / (stemHw + 1e-4f))
                heightBuf[idx] = vFold + lenArch + pillow - veinGroove * 0.18f + midrib * 0.22f + micro
            }
        }

        val px = IntArray(size)
        val lxD = -0.36f; val lyD = -0.68f; val lzD = 0.64f
        val hx = lxD; val hy = lyD; val hz = lzD + 1f
        val hl = sqrt(hx * hx + hy * hy + hz * hz)
        val str = 3.8f

        for (j in 0 until h) {
            val row = j * w
            val jm = (j - 1).coerceAtLeast(0) * w
            val jp = (j + 1).coerceAtMost(h - 1) * w
            for (i in 0 until w) {
                val idx = row + i
                val alpha = alphaBuf[idx]
                if (alpha <= 0.004f) continue

                if (isStemBuf[idx]) {
                    val sh = stemShadeBuf[idx]
                    val rimAo = 0.76f + 0.24f * ProceduralNoise.smoothstep(0f, 1.4f, -sdfBuf[idx])
                    px[idx] = ProceduralNoise.packArgb(
                        (66f / 255f) * sh * rimAo,
                        (58f / 255f) * sh * rimAo,
                        (30f / 255f) * sh * rimAo,
                        alpha
                    )
                    continue
                }

                val im = (i - 1).coerceAtLeast(0)
                val ip = (i + 1).coerceAtMost(w - 1)
                val gx = (heightBuf[row + ip] - heightBuf[row + im]) * 0.5f
                val gy = (heightBuf[jp + i] - heightBuf[jm + i]) * 0.5f
                val invL = 1f / sqrt(gx * gx * str * str + gy * gy * str * str + 1f)
                val nnx = -gx * str * invL
                val nny = -gy * str * invL
                val nnz = invL
                val ndotl = (nnx * lxD + nny * lyD + nnz * lzD).coerceIn(0f, 1f)
                val spec = ((nnx * hx + nny * hy + nnz * hz) / hl).coerceIn(0f, 1f).pow(16) * 0.28f

                val tC = tBuf[idx]
                val au = uBuf[idx]
                val mottle = ProceduralNoise.valueNoise(lxBuf[idx] * 0.18f, lyBuf[idx] * 0.18f, seed + 307)
                var aR = (46f * (1f - tC * 0.72f) + 78f * (tC * 0.72f)) / 255f
                var aG = (82f * (1f - tC * 0.72f) + 126f * (tC * 0.72f)) / 255f
                var aB = (30f * (1f - tC * 0.72f) + 42f * (tC * 0.72f)) / 255f

                aR = aR * (1f - mottle * 0.22f) + (124f / 255f) * (mottle * 0.22f)
                aG = aG * (1f - mottle * 0.22f) + (154f / 255f) * (mottle * 0.22f)
                aB = aB * (1f - mottle * 0.22f) + (52f / 255f) * (mottle * 0.22f)

                val vMix = (midribBuf[idx] * 0.78f + veinBuf[idx] * 0.34f).coerceIn(0f, 1f)
                aR = aR * (1f - vMix) + (148f / 255f) * vMix
                aG = aG * (1f - vMix) + (168f / 255f) * vMix
                aB = aB * (1f - vMix) + (78f / 255f) * vMix

                val weath = ProceduralNoise.smoothstep(0.76f, 1f, tC) * 0.42f + ProceduralNoise.smoothstep(0.84f, 1f, au) * 0.16f
                aR = aR * (1f - weath) + (138f / 255f) * weath
                aG = aG * (1f - weath) + (102f / 255f) * weath
                aB = aB * (1f - weath) + (42f / 255f) * weath

                if (ProceduralNoise.hash2(i, j, seed + 999) > 0.986f) {
                    aR *= 0.65f; aG *= 0.65f; aB *= 0.65f
                }

                val sss = au.pow(2.4f) * (0.35f + 0.65f * tC) * 0.32f
                val diff = 0.38f + 0.84f * ndotl
                val rimAo = 0.76f + 0.24f * ProceduralNoise.smoothstep(0f, 1.4f, -sdfBuf[idx])

                val cR = (aR * diff + (124f / 255f) * sss + 0.88f * spec) * rimAo
                val cG = (aG * diff + (154f / 255f) * sss + 0.96f * spec) * rimAo
                val cB = (aB * diff + (52f / 255f) * sss + 0.78f * spec) * rimAo
                px[idx] = ProceduralNoise.packArgb(cR, cG, cB, alpha)
            }
        }

        val leaf = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        leaf.setPixels(px, 0, w, 0, 0, w, h)

        val alphaBmp = leaf.extractAlpha()
        val canvas = Canvas(target)
        val softShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = BlurMaskFilter(3.8f * scale, BlurMaskFilter.Blur.NORMAL)
            color = android.graphics.Color.argb(115, 6, 4, 2)
        }
        val tightShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            maskFilter = BlurMaskFilter(1.4f * scale, BlurMaskFilter.Blur.NORMAL)
            color = android.graphics.Color.argb(130, 4, 3, 2)
        }
        val left = cx - ox
        val top = cy - oy
        canvas.drawBitmap(alphaBmp, left + 3.0f * scale, top + 4.6f * scale, softShadow)
        canvas.drawBitmap(alphaBmp, left + 1.2f * scale, top + 2.0f * scale, tightShadow)
        canvas.drawBitmap(leaf, left, top, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }
}
