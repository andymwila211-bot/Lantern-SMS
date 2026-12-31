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
        style: BubbleStyle,
        seed: Int,
        body: String,
        footer: String,
        density: Float,
        fontScale: Float,
        maxBubblePx: Int
    ): Lettering {
        val face = if (style.usesSerifTypography) Typeface.SERIF else Typeface.SANS_SERIF
        val bold = style == BubbleStyle.STONE || style == BubbleStyle.WOOD
        val padX = (if (style == BubbleStyle.JELLY) 22f else 20f) * density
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

        val main = build(body, 17.5f, if (bold) Typeface.BOLD else Typeface.NORMAL, 255)
        val meta = build(footer, 12f, Typeface.BOLD, 255)
        val gap = 3f * density
        val textW = max(main.width, meta.width)
        val textH = main.height + gap + meta.height
        // the jelly waist pinches the middle, so taller gels need more headroom
        val padY = when (style) {
            BubbleStyle.JELLY -> 13f * density + textH * 0.09f
            BubbleStyle.STAMP -> 17f * density
            BubbleStyle.WOOD -> 19f * density
            else -> 15f * density
        }
        // room for a leaf so it never sits on the first line
        val variant = BubbleVariationPicker.variantFor(style, seed)
        val leafRoom = if (variant == BubbleShapeVariant.WITH_LEAF || variant == BubbleShapeVariant.BENT_WITH_LEAF) 14f * density else 0f
        val organic = style == BubbleStyle.STONE || style == BubbleStyle.JELLY
        val extraW = if (organic) ProceduralNoise.hash1(31, seed) * 34f * density else 0f
        val extraH = if (organic) ProceduralNoise.hash1(37, seed) * 9f * density else 0f
        val width = max((textW + padX * 2 + extraW).roundToInt(), (88f * density).roundToInt())
        val height = (textH + padY * 2 + extraH + leafRoom).roundToInt()
        return Lettering(main, meta, width, height, (width - textW) / 2f, padY + extraH * ProceduralNoise.hash1(41, seed) + leafRoom, "$body|$footer|$width|$height")
    }

    fun cached(style: BubbleStyle, isSent: Boolean, seed: Int, text: Lettering): Bitmap? =
        cache.get("${style.name}|$isSent|$seed|${text.key}")

    /** Call off the main thread. The bitmap extends OVERFLOW_PAD_PX beyond the bubble on every side. */
    fun getOrRender(style: BubbleStyle, isSent: Boolean, seed: Int, text: Lettering, urgent: Boolean = true): Bitmap {
        cached(style, isSent, seed, text)?.let { return it }
        if (urgent) waiting.incrementAndGet()
        try {
            // one render at a time, each using every core
            while (!urgent && waiting.get() > 0) Thread.sleep(4)
            synchronized(renderLock) {
                return cached(style, isSent, seed, text) ?: render(style, isSent, seed, text)
            }
        } finally {
            if (urgent) waiting.decrementAndGet()
        }
    }

    private val renderLock = Any()
    private val waiting = java.util.concurrent.atomic.AtomicInteger()

    private fun render(style: BubbleStyle, isSent: Boolean, seed: Int, text: Lettering): Bitmap {
        val variant = BubbleVariationPicker.variantFor(style, seed)
        val bendAmp = when (variant) {
            BubbleShapeVariant.BENT_UP, BubbleShapeVariant.BENT_WITH_LEAF -> -3.2f - ProceduralNoise.hash1(2, seed) * 2.2f
            BubbleShapeVariant.BENT_DOWN -> 3.2f + ProceduralNoise.hash1(2, seed) * 2.2f
            else -> 0f
        }
        val splitRock = variant == BubbleShapeVariant.SPLIT_ROCK
        val withLeaf = variant == BubbleShapeVariant.WITH_LEAF || variant == BubbleShapeVariant.BENT_WITH_LEAF
        val w = text.width
        val h = text.height
        val pad = OVERFLOW_PAD_PX
        val mask = renderSurfaceTextMask(w + pad * 2, h + pad * 2, pad, bendAmp, text)

        val bmp = when (style) {
            BubbleStyle.JELLY -> renderJelly(w, h, pad, isSent, seed, bendAmp, mask)
            BubbleStyle.STONE -> renderStone(w, h, pad, isSent, seed, bendAmp, splitRock, withLeaf, mask, text.body.paint.textSize / 24f)
            BubbleStyle.WOOD -> renderWood(w, h, pad, isSent, seed, bendAmp, withLeaf, mask, text.body.paint.textSize / 24f)
            BubbleStyle.STAMP -> renderStamp(w, h, pad, isSent, seed, mask)
            BubbleStyle.FROSTED -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        cache.put("${style.name}|$isSent|$seed|${text.key}", bmp)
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
    // MATERIAL 1: JELLY (Optical Volumetric Gel + Refracted Subsurface Text)
    // -----------------------------------------------------------------------
    private fun renderJelly(
        w: Int,
        h: Int,
        pad: Int,
        isSent: Boolean,
        seed: Int,
        bendAmp: Float,
        textMask: FloatArray
    ): Bitmap {
        val tw = w + pad * 2
        val th = h + pad * 2
        val pixels = IntArray(tw * th)
        val textGlow = blurField(textMask, tw, th, radius = 2)
        val textClear = blurField(textMask, tw, th, radius = 6)

        val cx = tw * 0.5f
        val cy = th * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f
        fun rand(i: Int, lo: Float, hi: Float) = lo + (hi - lo) * ProceduralNoise.hash1(i, seed)
        // top and bottom sag and swell independently; the two ends differ
        val gelTop = FloatArray(tw)
        val gelBottom = FloatArray(tw)
        val phaseA = rand(51, 0f, 6.28f)
        val phaseB = rand(52, 0f, 6.28f)
        val waveA = rand(53, .5f, 1.4f)
        val waveB = rand(54, .5f, 1.6f)
        val ampTop = rand(55, 2f, 6f)
        val ampBottom = rand(56, 2f, 7f)
        val swellAt = rand(57, -.75f, .75f)
        val swell = rand(58, -4f, 7f)
        val lean = rand(59, -4f, 4f)
        for (x in 0 until tw) {
            val nx = (x - cx) / hw
            val bulge = swell * exp(-((nx - swellAt) * (nx - swellAt)) / .09f)
            gelTop[x] = cy - hh + 3f + ampTop * sin(nx * waveA * 2.6f + phaseA) + lean * nx
            gelBottom[x] = cy + hh - 3f + ampBottom * sin(nx * waveB * 3.1f + phaseB) + lean * nx + bulge
        }
        // top-left, top-right, bottom-left, bottom-right roundness
        val round = FloatArray(4) { rand(60 + it, .28f, .5f) }
        val drip = ProceduralNoise.hash1(65, seed) > .62f
        val dripX = cx + hw * rand(66, .45f, .85f) * (if (ProceduralNoise.hash1(67, seed) > .5f) 1f else -1f)
        val dripY = cy + hh - 2f
        val dripR = rand(68, 6f, 11f)

        val eR: Float; val eG: Float; val eB: Float
        val dR: Float; val dG: Float; val dB: Float
        val mR: Float; val mG: Float; val mB: Float
        val gR: Float; val gG: Float; val gB: Float
        val rR: Float; val rG: Float; val rB: Float
        val tR: Float; val tG: Float; val tB: Float
        val tgR: Float; val tgG: Float; val tgB: Float
        if (!isSent) {
            eR = 10f / 255f; eG = 62f / 255f; eB = 92f / 255f
            dR = 16f / 255f; dG = 102f / 255f; dB = 138f / 255f
            mR = 44f / 255f; mG = 152f / 255f; mB = 184f / 255f
            gR = 124f / 255f; gG = 238f / 255f; gB = 1.0f
            rR = 218f / 255f; rG = 250f / 255f; rB = 1.0f
            tR = 232f / 255f; tG = 250f / 255f; tB = 1.0f
            tgR = 86f / 255f; tgG = 224f / 255f; tgB = 1.0f
        } else {
            eR = 112f / 255f; eG = 38f / 255f; eB = 2f / 255f
            dR = 168f / 255f; dG = 68f / 255f; dB = 8f / 255f
            mR = 228f / 255f; mG = 122f / 255f; mB = 20f / 255f
            gR = 1.0f; gG = 202f / 255f; gB = 68f / 255f
            rR = 1.0f; rG = 240f / 255f; rB = 200f / 255f
            tR = 1.0f; tG = 242f / 255f; tB = 214f / 255f
            tgR = 1.0f; tgG = 178f / 255f; tgB = 42f / 255f
        }

        val nBubbles = 14 + (ProceduralNoise.hash1(9, seed) * 12f).toInt()
        val bubX = FloatArray(nBubbles)
        val bubY = FloatArray(nBubbles)
        val bubR = FloatArray(nBubbles)
        for (i in 0 until nBubbles) {
            val bxN = (ProceduralNoise.hash1(i * 3 + 1, seed) * 2f - 1f) * 0.92f
            val rawY = ProceduralNoise.hash1(i * 3 + 2, seed)
            val byN = if (i % 4 != 0) (0.28f + rawY * 0.55f) else (-0.72f + rawY * 0.34f)
            bubX[i] = cx + bxN * hw
            bubY[i] = cy + byN * (h * 0.44f) + bendAmp * (1f - bxN * bxN)
            bubR[i] = (0.8f + ProceduralNoise.hash1(i * 3 + 3, seed) * 1.8f)
        }

        val glowScale = if (isSent) 0.80f else 0.74f
        val glowRgbR = gR * glowScale
        val glowRgbG = gG * glowScale
        val glowRgbB = gB * glowScale

        Parallel.rows(th) { y ->
            val yf = y.toFloat()
            val row = y * tw
            for (x in 0 until tw) {
                val xf = x.toFloat()
                val idx = row + x
                val nx = (xf - cx) / hw
                val bendY = bendAmp * (1f - nx * nx)
                val dyLocal = yf - cy - bendY

                val topEdge = gelTop[x] + bendY
                val bottomEdge = gelBottom[x] + bendY
                val mid = (topEdge + bottomEdge) * .5f
                val halfH = (bottomEdge - topEdge) * .5f
                val corner = (if (yf > mid) 2 else 0) + (if (xf > cx) 1 else 0)
                val rCap = min(halfH * 2f * round[corner], hw * 0.48f)

                val qx = abs(xf - cx) - (hw - rCap) + sin(yf * .09f + phaseA) * 1.6f
                val qy = abs(yf - mid) - (halfH - rCap)
                var sdf = sqrt(max(qx, 0f) * max(qx, 0f) + max(qy, 0f) * max(qy, 0f)) + min(max(qx, qy), 0f) - rCap
                if (drip) {
                    val drop = sqrt((xf - dripX) * (xf - dripX) + (yf - dripY - bendY) * (yf - dripY - bendY)) - dripR
                    val join = max(9f - abs(sdf - drop), 0f) / 9f
                    sdf = min(sdf, drop) - join * join * 2.25f
                }
                val alpha = 1f - ProceduralNoise.smoothstep(-1.0f, 1.0f, sdf)

                val qyS = abs(yf - (mid + 6.5f)) - (halfH - rCap)
                val sdfSh = sqrt(max(qx, 0f) * max(qx, 0f) + max(qyS, 0f) * max(qyS, 0f)) + min(max(qx, qyS), 0f) - rCap
                val causticOuter = exp(-max(sdfSh, 0f) / 8.5f) * 0.40f
                val shadowOuter = exp(-max(sdfSh, 0f) / 6.2f) * 0.48f
                val fade = ProceduralNoise.smoothstep(0f, 12f, min(min(xf, tw - 1 - xf), min(yf, th - 1 - yf)))
                val outGlowA = (causticOuter * 0.72f + shadowOuter * 0.28f).coerceIn(0f, 1f) * fade

                if (alpha <= 0.004f) {
                    pixels[idx] = ProceduralNoise.packArgb(glowRgbR, glowRgbG, glowRgbB, outGlowA * 0.98f)
                    continue
                }

                val v = ((yf - mid) / (halfH + 1e-4f)).coerceIn(-1f, 1f)
                val innerDist = (-sdf / hh).coerceIn(0f, 1f)
                val domeZ = sqrt((1f - (1f - innerDist) * (1f - innerDist)).coerceIn(0f, 1f))
                val fresnel = (1f - domeZ).pow(2.8f)

                val thickRim = exp(-((innerDist - 0.14f) / 0.10f).pow(2)) * 0.42f
                val causticBand = exp(-((v - 0.79f) / 0.24f).pow(2)) * (0.42f + 0.58f * exp(-((nx / 0.90f).pow(2))))
                val gelN = (ProceduralNoise.fbm(xf * 0.042f, yf * 0.042f, seed + 17, 2) - 0.5f) * 0.045f

                var cR = (dR * (1f - innerDist * 0.62f) + mR * (innerDist * 0.74f)) * (1f - thickRim * 0.55f) + eR * (thickRim * 0.35f) + gR * (causticBand * 0.66f) + gelN
                var cG = (dG * (1f - innerDist * 0.62f) + mG * (innerDist * 0.74f)) * (1f - thickRim * 0.55f) + eG * (thickRim * 0.35f) + gG * (causticBand * 0.66f) + gelN
                var cB = (dB * (1f - innerDist * 0.62f) + mB * (innerDist * 0.74f)) * (1f - thickRim * 0.55f) + eB * (thickRim * 0.35f) + gB * (causticBand * 0.66f) + gelN

                if (alpha > 0.25f && textClear[idx] < .01f) {
                    for (bi in 0 until nBubbles) {
                        val bdx = xf - bubX[bi]
                        val bdy = yf - bubY[bi]
                        val br = bubR[bi]
                        val distSq = bdx * bdx + bdy * bdy
                        if (distSq < (br * 2.5f) * (br * 2.5f)) {
                            val dist = sqrt(distSq)
                            val ring = exp(-((dist - br * 0.85f) / 0.70f).pow(2)) * 0.25f
                            val gx = bdx + br * 0.30f
                            val gy = bdy + br * 0.30f
                            val denomG = (br * 0.34f + 0.3f)
                            val glint = exp(-(gx * gx + gy * gy) / (denomG * denomG)) * 0.48f
                            val add = ring + glint
                            cR += rR * add; cG += rG * add; cB += rB * add
                        }
                    }
                }

                // ---- Surface-integrated text suspended inside the glass ----
                val tm = textMask[idx]
                val tg = textGlow[idx]
                val depthIdx = ((y - 1).coerceAtLeast(0) * tw) + (x - 1).coerceAtLeast(0)
                val tDepth = textMask[depthIdx] * 0.38f

                cR = cR * (1f - tDepth * 0.42f) + tg * tgR * 0.28f
                cG = cG * (1f - tDepth * 0.42f) + tg * tgG * 0.28f
                cB = cB * (1f - tDepth * 0.42f) + tg * tgB * 0.28f

                cR = cR * (1f - tm * 0.95f) + tR * (tm * 0.95f)
                cG = cG * (1f - tm * 0.95f) + tG * (tm * 0.95f)
                cB = cB * (1f - tm * 0.95f) + tB * (tm * 0.95f)

                // ---- Specular glass reflection ribbon passes OVER the letters ----
                val absNx = abs(nx)
                val topBand = exp(-((v + 0.66f) / 0.14f).pow(2)) * ProceduralNoise.smoothstep(0.98f, 0.56f, absNx)
                val topSharp = exp(-((v + 0.78f) / 0.036f).pow(2)) * ProceduralNoise.smoothstep(0.94f, 0.30f, absNx)
                val sheenOver = exp(-((v + 0.38f) / 0.28f).pow(2)) * ProceduralNoise.smoothstep(0.95f, 0.20f, absNx) * 0.13f
                val capGlint = exp(-((absNx - 0.89f) / 0.052f).pow(2)) * exp(-((v + 0.14f) / 0.56f).pow(2)) * 0.34f
                val botRim = exp(-((v - 0.91f) / 0.060f).pow(2)) * ProceduralNoise.smoothstep(0.97f, 0.42f, absNx) * 0.58f
                val glaze = ProceduralNoise.valueNoise(xf * .022f, yf * .05f, seed + 71)
                val patch = ProceduralNoise.smoothstep(.22f, .7f, glaze)
                val spec = (topBand * 0.40f + topSharp * 0.54f) * (.25f + .95f * patch) + sheenOver + capGlint + fresnel * 0.50f

                cR += rR * spec + gR * botRim
                cG += rG * spec + gG * botRim
                cB += rB * spec + gB * botRim

                val finalA = alpha + outGlowA * (1f - alpha)
                val invA = 1f / (finalA + 1e-6f)
                pixels[idx] = ProceduralNoise.packArgb(
                    (cR * alpha + glowRgbR * outGlowA * (1f - alpha)) * invA,
                    (cG * alpha + glowRgbG * outGlowA * (1f - alpha)) * invA,
                    (cB * alpha + glowRgbB * outGlowA * (1f - alpha)) * invA,
                    finalA * 0.98f
                )
            }
        }

        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, tw, 0, 0, tw, th)
        return bmp
    }

    // -----------------------------------------------------------------------
    // MATERIAL 2: STONE (Real 3D Carved Engraving + Split Two-Rock + Leaf)
    // -----------------------------------------------------------------------
    private fun renderStone(
        w: Int,
        h: Int,
        pad: Int,
        isSent: Boolean,
        seed: Int,
        bendAmp: Float,
        splitRock: Boolean,
        withLeaf: Boolean,
        textMask: FloatArray,
        unit: Float
    ): Bitmap {
        val tw = w + pad * 2
        val th = h + pad * 2
        val size = tw * th
        val wu = w / unit
        val hu = h / unit
        fun value(x: Float, y: Float, salt: Int) = ProceduralNoise.valueNoise(x, y, seed + salt)
        fun noise(x: Float, y: Float, salt: Int, octaves: Int = 3) =
            ProceduralNoise.fbm(x, y, seed + salt, octaves)
        fun step(a: Float, b: Float, x: Float) = ProceduralNoise.smoothstep(a, b, x)

        // lettering keeps the face clear: no cracks or seam within this halo
        val textHalo = blurField(textMask, tw, th, radius = 9)

        var draw = 0
        fun random() = ProceduralNoise.hash1(1000 + draw++, seed)
        fun random(lo: Float, hi: Float) = lo + (hi - lo) * random()

        // straight breaks between irregular points give a chipped, not wavy, outline
        fun jag(samples: Int, step: Float, amp: Float): FloatArray {
            val out = FloatArray(samples)
            var from = -20f
            var fromValue = random(-amp, amp)
            var to = from + step * random(.5f, 1.5f)
            var toValue = random(-amp, amp)
            for (i in 0 until samples) {
                val t = (i - pad + .5f) / unit
                while (t > to) {
                    from = to
                    fromValue = toValue
                    to += step * random(.5f, 1.5f)
                    toValue = random(-amp, amp)
                }
                out[i] = fromValue + (toValue - fromValue) * (t - from) / (to - from)
            }
            return out
        }
        // each rock has its own taper, lean, broken corners and missing bites
        val topBig = jag(tw, random(18f, 34f), random(2.5f, 5f))
        val topSmall = jag(tw, 7f, 1.6f)
        val bottomBig = jag(tw, random(20f, 40f), random(2.5f, 5f))
        val bottomSmall = jag(tw, 7f, 1.6f)
        val leftJag = jag(th, random(14f, 26f), 4f)
        val rightJag = jag(th, random(14f, 26f), 4f)
        val corners = FloatArray(4) { random(5f, 30f) }
        val topStart = random(2f, 12f)
        val topEnd = random(2f, 12f)
        val bottomStart = random(2f, 10f)
        val bottomEnd = random(2f, 10f)
        val leftLean = random(-9f, 9f)
        val rightLean = random(-9f, 9f)
        val top = FloatArray(tw)
        val bottom = FloatArray(tw)
        for (x in 0 until tw) {
            val xu = (x - pad + .5f) / unit
            val t = (xu / wu).coerceIn(0f, 1f)
            top[x] = topStart + (topEnd - topStart) * t + topBig[x] + topSmall[x]
            bottom[x] = hu - (bottomStart + (bottomEnd - bottomStart) * t) + bottomBig[x] + bottomSmall[x]
        }
        repeat(1 + (random() * 2.6f).toInt()) {
            val at = random(.12f, .9f) * wu
            val half = random(8f, 24f)
            val depth = random(4f, 9f)
            val fromTop = random() > .5f
            for (x in 0 until tw) {
                val bite = 1f - abs((x - pad + .5f) / unit - at) / half
                if (bite > 0f) {
                    if (fromTop) top[x] += depth * bite else bottom[x] -= depth * bite
                }
            }
        }
        val thickness = random(5f, 10f)
        val facetSize = random(16f, 29f)
        val bandAmount = if (random() > .55f) random(.1f, .2f) else 0f
        val bandSlope = random(-.5f, .5f)
        val rockKind = (random() * 3f).toInt().coerceIn(0, 2)

        fun outline(x: Int, y: Int, px: Float, py: Float, bend: Float, lift: Float): Float {
            val row = (y - bend - lift * unit).roundToInt().coerceIn(0, th - 1)
            val v = py - lift
            val across = (v / hu).coerceIn(0f, 1f) - .5f
            val left = 8f + leftLean * across + leftJag[row]
            val right = wu - 8f + rightLean * across + rightJag[row]
            var d = max(max(top[x] - v, v - bottom[x]), max(left - px, px - right))
            d = max(d, (corners[0] - (px - left) - (v - top[x])) * .7f)
            d = max(d, (corners[1] - (right - px) - (v - top[x])) * .7f)
            d = max(d, (corners[2] - (px - left) - (bottom[x] - v)) * .7f)
            return max(d, (corners[3] - (right - px) - (bottom[x] - v)) * .7f)
        }

        // a few wandering fractures that start at the rim and fork once
        val crack = FloatArray(size)
        fun segment(ax: Float, ay: Float, bx: Float, by: Float, width: Float) {
            val vx = bx - ax
            val vy = by - ay
            val reach = width + 1f
            val x0 = (pad + (min(ax, bx) - reach) * unit).toInt().coerceIn(0, tw - 1)
            val x1 = (pad + (max(ax, bx) + reach) * unit).toInt().coerceIn(0, tw - 1)
            val y0 = (pad + (min(ay, by) - reach) * unit).toInt().coerceIn(0, th - 1)
            val y1 = (pad + (max(ay, by) + reach) * unit).toInt().coerceIn(0, th - 1)
            for (y in y0..y1) for (x in x0..x1) {
                val px = (x - pad + .5f) / unit
                val py = (y - pad + .5f) / unit
                val t = (((px - ax) * vx + (py - ay) * vy) / (vx * vx + vy * vy)).coerceIn(0f, 1f)
                val dx = px - ax - t * vx
                val dy = py - ay - t * vy
                val v = 1f - step(width * .3f, width + .5f, sqrt(dx * dx + dy * dy))
                val i = y * tw + x
                if (v > crack[i]) crack[i] = v
            }
        }
        fun fracture(startX: Float, startY: Float, heading: Float, length: Float, width: Float, forks: Boolean) {
            var x = startX
            var y = startY
            var angle = heading
            val count = (length / 3.5f).toInt()
            for (i in 0 until count) {
                angle += random(-.95f, .95f) + (heading - angle) * .55f
                val nextX = x + cos(angle) * 3.5f
                val nextY = y + sin(angle) * 3.5f
                val wide = width * (1f - i / (count + 1f)).pow(.6f)
                segment(x, y, nextX, nextY, wide)
                x = nextX
                y = nextY
                if (forks && i == count / 3) {
                    val turn = if (random() > .5f) 1f else -1f
                    fracture(x, y, heading + turn * random(.35f, .6f), length * .3f, width * .5f, false)
                }
            }
        }
        repeat(2 + (random() * 2f).toInt()) { n ->
            val fromTop = n % 2 == 0
            val x = wu * random(.08f, .92f)
            val slant = random(-.85f, .85f)
            fracture(
                x, if (fromTop) top[(pad + x * unit).toInt().coerceIn(0, tw - 1)] else bottom[(pad + x * unit).toInt().coerceIn(0, tw - 1)],
                (if (fromTop) 1.5708f else -1.5708f) + slant, random(28f, 75f), random(.7f, 1.15f), random() > .5f
            )
        }

        val splitX = tw * .5f + (ProceduralNoise.hash1(13, seed) - .5f) * (w * .16f)
        val splitTilt = (ProceduralNoise.hash1(17, seed) - .5f) * .24f
        val gapW = 3.5f + ProceduralNoise.hash1(19, seed) * 2f

        // flat chiselled triangles on a turned, warped lattice; continuous, so creases never read as cracks
        fun facet(x: Float, y: Float, cell: Float, c: Float, s: Float, salt: Int): Float {
            var u = (x * c - y * s) / cell + (value(x / 23f, y / 23f, salt) - .5f) * 1.3f
            val v = (x * s + y * c) / cell + (value(x / 23f, y / 23f, salt + 1) - .5f) * 1.3f
            u += v * .5f
            val iu = kotlin.math.floor(u).toInt()
            val iv = kotlin.math.floor(v).toInt()
            val fu = u - iu
            val fv = v - iv
            val h00 = ProceduralNoise.hash2(iu, iv, seed + salt)
            val h11 = ProceduralNoise.hash2(iu + 1, iv + 1, seed + salt)
            val plane = if (fu > fv) {
                val h10 = ProceduralNoise.hash2(iu + 1, iv, seed + salt)
                h00 + (h10 - h00) * fu + (h11 - h10) * fv
            } else {
                val h01 = ProceduralNoise.hash2(iu, iv + 1, seed + salt)
                h00 + (h11 - h01) * fu + (h01 - h00) * fv
            }
            return plane - .5f
        }

        val base = if (isSent) {
            arrayOf(floatArrayOf(188f, 154f, 116f), floatArrayOf(178f, 130f, 96f), floatArrayOf(196f, 176f, 142f))[rockKind]
        } else {
            arrayOf(floatArrayOf(156f, 158f, 160f), floatArrayOf(134f, 146f, 156f), floatArrayOf(172f, 168f, 156f))[rockKind]
        }
        val dark = if (isSent) floatArrayOf(58f, 40f, 30f) else floatArrayOf(52f, 54f, 58f)
        val light = if (isSent) floatArrayOf(240f, 218f, 184f) else floatArrayOf(222f, 224f, 226f)
        val ink = if (isSent) floatArrayOf(22f, 17f, 13f) else floatArrayOf(14f, 16f, 19f)

        val red = FloatArray(size)
        val green = FloatArray(size)
        val blue = FloatArray(size)
        val height = FloatArray(size)
        val alpha = FloatArray(size)
        val side = BooleanArray(size)

        Parallel.rows(th) { y ->
            for (x in 0 until tw) {
                val idx = y * tw + x
                val nx = (x - tw * .5f) / (w * .5f)
                val bend = bendAmp * (1f - nx * nx)
                val px = (x - pad + .5f) / unit
                val py = (y - pad + .5f - bend) / unit

                var sdf = outline(x, y, px, py, bend, 0f)
                val under = outline(x, y, px, py, bend, thickness)
                if (min(sdf, under) > 6f) continue
                val chip = (noise(px / 5f, py / 5f, 1, 2) - .5f) * 3.6f
                sdf += chip

                val clear = (1f - textHalo[idx] * 14f).coerceIn(0f, 1f)
                var halfTone = 1f
                if (splitRock) {
                    // both halves share one texture; only the open part of the break differs
                    val splitJag = (noise((y - pad) * .085f, x * .02f, 777) - .5f) * 15f
                    val seamDist = (x - splitX) + (y - th * .5f) * splitTilt + splitJag
                    val open = step(.45f, .95f, abs(y - th * .5f - bend) / (h * .5f)) * clear
                    sdf = max(sdf, (gapW * open - abs(seamDist) - (1f - open) * 40f) / unit)
                    halfTone = 1f + (step(-1f, 1f, seamDist) - .5f) * .16f * open
                }

                val cover = 1f - step(-.5f, .7f, sdf)
                // the broken side face that shows below the top surface
                val flank = (1f - step(-.5f, .7f, under + chip)) * (1f - cover)
                alpha[idx] = cover + flank
                if (cover <= .004f) {
                    if (flank > .004f) {
                        val streak = value(px / 3.2f, py / 11f, 51)
                        val shadeSide = .28f + .3f * streak + .12f * value(px / 13f, py / 13f, 52)
                        red[idx] = base[0] * shadeSide
                        green[idx] = base[1] * shadeSide
                        blue[idx] = base[2] * shadeSide
                        side[idx] = true
                    }
                    continue
                }

                val edge = 1f - step(3f, 17f, -sdf)
                val turnedX = px * .82f - py * .57f
                val turnedY = px * .57f + py * .82f
                val fine = value(turnedX / 1.6f, turnedY / 1.6f, 31)
                val coarse = value(turnedY / 2.6f, turnedX / 2.6f, 32)
                val mottle = noise(turnedX / 24f, turnedY / 18f, 30)
                val band = sin((py + px * bandSlope) * .32f + mottle * 5f) * bandAmount
                val tone = (1f + (mottle - .5f) * .5f + band) * halfTone
                val darkFleck = step(.72f, .9f, fine) * .45f
                val lightFleck = step(.76f, .93f, coarse) * .35f
                var r = base[0] * tone
                var g = base[1] * tone
                var b = base[2] * tone
                r += (dark[0] - r) * darkFleck
                g += (dark[1] - g) * darkFleck
                b += (dark[2] - b) * darkFleck
                r += (light[0] - r) * lightFleck
                g += (light[1] - g) * lightFleck
                b += (light[2] - b) * lightFleck

                val fracture = crack[idx] * clear
                val halo = (textHalo[idx] * 6f).coerceIn(0f, 1f) * .45f
                val rounded = 1f - (-sdf / 10f).coerceIn(0f, 1f)
                var z = sqrt(1f - rounded * rounded) * 10f
                z += facet(px, py, facetSize, .97f, .25f, 10) * facetSize * .62f * (.45f + .55f * edge)
                z += facet(px, py, facetSize * .48f, .75f, .66f, 20) * 4.8f * (.35f + .65f * edge)
                z += (noise(turnedX / 4.5f, turnedY / 4.5f, 33) - .5f) * 1.5f
                z = z * (1f - halo) + 9f * halo * (1f - edge)
                height[idx] = z - fracture * 2.6f

                val cut = fracture * .85f
                red[idx] = r + (18f - r) * cut
                green[idx] = g + (14f - g) * cut
                blue[idx] = b + (12f - b) * cut
            }
        }

        val shadow = blurField(blurField(alpha, tw, th, radius = 5), tw, th, radius = 4)
        val pixels = IntArray(size)
        val drop = (5f * unit).roundToInt()
        val lip = max(1, (1.2f * unit).roundToInt())
        Parallel.rows(th) { y ->
            val up = max(y - 1, 0)
            val down = min(y + 1, th - 1)
            for (x in 0 until tw) {
                val idx = y * tw + x
                val a = alpha[idx]
                val cast = shadow[max(y - drop, 0) * tw + max(x - 2, 0)] * .75f
                if (a <= .004f) {
                    pixels[idx] = ProceduralNoise.packArgb(0f, 0f, 0f, cast)
                    continue
                }
                val gx = (height[y * tw + min(x + 1, tw - 1)] - height[y * tw + max(x - 1, 0)]) * .5f * unit
                val gy = (height[down * tw + x] - height[up * tw + x]) * .5f * unit
                val diffuse = ((gx * .4f + gy * .7f + .6f) / (1.005f * sqrt(gx * gx + gy * gy + 1f))).coerceIn(0f, 1f)
                val lit = if (side[idx]) 1f else .3f + 1.12f * diffuse

                val letter = textMask[idx]
                val above = textMask[max(y - lip, 0) * tw + x]
                val catchLight = (above - letter).coerceAtLeast(0f) * 55f
                var r = red[idx] * lit + catchLight
                var g = green[idx] * lit + catchLight
                var b = blue[idx] * lit + catchLight
                r += (ink[0] - r) * letter * .97f
                g += (ink[1] - g) * letter * .97f
                b += (ink[2] - b) * letter * .97f

                val finalA = a + cast * (1f - a)
                val keep = a / (finalA * 255f + 1e-6f)
                pixels[idx] = ProceduralNoise.packArgb(r * keep, g * keep, b * keep, finalA)
            }
        }

        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, tw, 0, 0, tw, th)
        if (withLeaf) {
            val lxPos = pad + w * (if (!isSent) 0.87f else 0.13f)
            val lyPos = pad + 5f
            drawPhotorealLeaf(bmp, lxPos, lyPos, if (!isSent) -26f else -152f, scale = 0.88f, seed = seed)
        }
        return bmp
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
    // MATERIAL 4: STAMP (Crumpled Paper + Letterpress Multiply-Blended Ink)
    // -----------------------------------------------------------------------
    private fun renderStamp(
        w: Int,
        h: Int,
        pad: Int,
        isSent: Boolean,
        seed: Int,
        textMask: FloatArray
    ): Bitmap {
        // continuous flat triangles on a warped lattice: the planes of a once-folded sheet
        fun creases(x: Float, y: Float, cell: Float, salt: Int): Float {
            val warp = ProceduralNoise.valueNoise(x / 40f, y / 40f, seed + salt) - .5f
            var u = (x * .91f - y * .41f) / cell + warp
            val v = (x * .41f + y * .91f) / cell - warp * .8f
            u += v * .5f
            val iu = kotlin.math.floor(u).toInt()
            val iv = kotlin.math.floor(v).toInt()
            val fu = u - iu
            val fv = v - iv
            fun at(a: Int, b: Int) = ProceduralNoise.hash2(a, b, seed + salt)
            val h00 = at(iu, iv)
            val h11 = at(iu + 1, iv + 1)
            return if (fu > fv) {
                val h10 = at(iu + 1, iv)
                h00 + (h10 - h00) * fu + (h11 - h10) * fv
            } else {
                val h01 = at(iu, iv + 1)
                h00 + (h11 - h01) * fu + (h01 - h00) * fv
            }
        }
        val textClear = blurField(textMask, w + pad * 2, h + pad * 2, radius = 9)
        val tw = w + pad * 2
        val th = h + pad * 2
        val size = tw * th
        val heightBuf = FloatArray(size)
        val alphaBuf = FloatArray(size)
        val shadowBuf = FloatArray(size)
        val grainBuf = FloatArray(size)
        val perfEdgeBuf = FloatArray(size)

        val cx = tw * 0.5f
        val cy = th * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f

        val pitch = 9.0f
        val notchR = 2.7f
        val nxCount = max(4, (w / pitch).roundToInt())
        val pxStep = w.toFloat() / nxCount
        val nyCount = max(3, (h / pitch).roundToInt())
        val pyStep = h.toFloat() / nyCount

        val pR: Float; val pG: Float; val pB: Float
        val eR: Float; val eG: Float; val eB: Float
        val iR: Float; val iG: Float; val iB: Float
        if (!isSent) {
            pR = 236f / 255f; pG = 231f / 255f; pB = 218f / 255f
            eR = 186f / 255f; eG = 178f / 255f; eB = 162f / 255f
            iR = 50f / 255f; iG = 46f / 255f; iB = 40f / 255f
        } else {
            pR = 208f / 255f; pG = 176f / 255f; pB = 134f / 255f
            eR = 154f / 255f; eG = 120f / 255f; eB = 80f / 255f
            iR = 58f / 255f; iG = 40f / 255f; iB = 24f / 255f
        }

        Parallel.rows(th) { y ->
            val yf = y.toFloat()
            val row = y * tw
            val dyRect = abs(yf - cy) - hh
            val pyMod = (((yf - (cy - hh)) % pyStep) + pyStep) % pyStep - pyStep * 0.5f
            for (x in 0 until tw) {
                val xf = x.toFloat()
                val idx = row + x
                val dxRect = abs(xf - cx) - hw
                val pxMod = (((xf - (cx - hw)) % pxStep) + pxStep) % pxStep - pxStep * 0.5f

                val dTop = sqrt(pxMod * pxMod + (yf - (cy - hh)) * (yf - (cy - hh))) - notchR
                val dBot = sqrt(pxMod * pxMod + (yf - (cy + hh)) * (yf - (cy + hh))) - notchR
                val dLeft = sqrt((xf - (cx - hw)) * (xf - (cx - hw)) + pyMod * pyMod) - notchR
                val dRight = sqrt((xf - (cx + hw)) * (xf - (cx + hw)) + pyMod * pyMod) - notchR
                val notchMin = min(min(dTop, dBot), min(dLeft, dRight))

                val sdf = max(max(dxRect, dyRect), -notchMin)
                val alpha = 1f - ProceduralNoise.smoothstep(-0.6f, 0.75f, sdf)
                alphaBuf[idx] = alpha

                val shSdf = max(max(abs(xf - (cx + 1.2f)) - hw, abs(yf - (cy + 4.2f)) - hh), -notchMin)
                shadowBuf[idx] = exp(-max(shSdf, 0f) / 4.2f) * 0.54f

                if (alpha <= 0.004f) continue

                val crumple = creases(xf, yf, 74f, 1301) * .75f + creases(xf, yf, 31f, 1607) * .25f
                val grain = ProceduralNoise.fbm(xf * 0.23f, yf * 0.23f, seed + 1901, 2)
                grainBuf[idx] = grain
                perfEdgeBuf[idx] = ProceduralNoise.smoothstep(3.5f, 0f, -sdf) * 0.12f
                heightBuf[idx] = crumple * 4.2f + grain * 0.14f
            }
        }

        val pixels = IntArray(size)
        val scx = cx + hw * 0.78f
        val scy = cy - hh * 0.38f
        val waveX0 = cx + hw * 0.18f

        Parallel.rows(th) { y ->
            val row = y * tw
            val ym = (y - 1).coerceAtLeast(0) * tw
            val yp = (y + 1).coerceAtMost(th - 1) * tw
            val yf = y.toFloat()
            val innerDy = abs(abs(yf - cy) - (hh - 6.2f))
            val inY = abs(yf - cy) <= (hh - 6.0f)
            for (x in 0 until tw) {
                val idx = row + x
                val alpha = alphaBuf[idx]
                val shA = shadowBuf[idx]
                if (alpha <= 0.004f) {
                    pixels[idx] = ProceduralNoise.packArgb(0.03f, 0.02f, 0.01f, shA)
                    continue
                }
                val xf = x.toFloat()
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(tw - 1)
                val gx = (heightBuf[row + xp] - heightBuf[row + xm]) * 0.5f
                val gy = (heightBuf[yp + x] - heightBuf[ym + x]) * 0.5f
                val invLen = 1f / sqrt(gx * gx * 12.25f + gy * gy * 12.25f + 1f)
                val ndotl = ((-gx * 3.5f) * -0.45f + (-gy * 3.5f) * -0.58f + 0.68f) * invLen
                val ndl = ndotl.coerceIn(0f, 1f)
                val grain = grainBuf[idx]
                val light = (0.64f + 0.46f * ndl) * (0.94f + 0.12f * grain) * (1f - perfEdgeBuf[idx])

                val edgeAge = max(abs(xf - cx) / hw, abs(yf - cy) / hh).coerceIn(0f, 1f).pow(3.2f) * 0.45f
                var cR = (pR * (1f - edgeAge) + eR * edgeAge) * light
                var cG = (pG * (1f - edgeAge) + eG * edgeAge) * light
                var cB = (pB * (1f - edgeAge) + eB * edgeAge) * light

                val outerDx = abs(abs(xf - cx) - (hw - 6.0f))
                val outerDy = abs(abs(yf - cy) - (hh - 6.0f))
                val outX = abs(xf - cx) <= (hw - 5.8f)
                val outY = abs(yf - cy) <= (hh - 5.8f)
                if ((outerDx < 0.72f && outY) || (outerDy < 0.72f && outX)) {
                    cR = cR * 0.56f + iR * 0.44f
                    cG = cG * 0.56f + iG * 0.44f
                    cB = cB * 0.56f + iB * 0.44f
                }
                val innerDx = abs(abs(xf - cx) - (hw - 9.2f))
                val innerDy2 = abs(abs(yf - cy) - (hh - 9.2f))
                val inX = abs(xf - cx) <= (hw - 9.0f)
                val inY2 = abs(yf - cy) <= (hh - 9.0f)
                if ((innerDx < 0.48f && inY2) || (innerDy2 < 0.48f && inX)) {
                    cR = cR * 0.72f + iR * 0.28f
                    cG = cG * 0.72f + iG * 0.28f
                    cB = cB * 0.72f + iB * 0.28f
                }

                val inkWear = ProceduralNoise.smoothstep(0.28f, 0.72f, ProceduralNoise.fbm(xf * 0.16f, yf * 0.16f, seed + 2401, 2))
                var mark = 0f
                if (!isSent) {
                    val ddx = xf - scx
                    val ddy = yf - scy
                    val ds = sqrt(ddx * ddx + ddy * ddy)
                    val ring1 = abs(ds - 25f) < 1.1f
                    val ring2 = abs(ds - 18.5f) < 0.8f
                    val ticks = (ds > 19f && ds < 24.5f && abs(sin(atan2(ddy, ddx) * 14f)) > 0.88f)
                    if (ring1 || ring2 || ticks) mark = inkWear * 0.48f
                } else if (xf > waveX0) {
                    val fade = ProceduralNoise.smoothstep(waveX0, waveX0 + 18f, xf)
                    for (li in 0 until 5) {
                        val wy = cy + hh * 0.12f + li * 5.4f + sin((xf - waveX0) * 0.11f) * 3.1f
                        if (abs(yf - wy) < 0.78f) {
                            mark = max(mark, fade * inkWear * 0.45f)
                        }
                    }
                }
                mark *= (1f - textClear[idx] * 30f).coerceIn(0f, 1f)
                if (mark > 0f) {
                    cR = cR * (1f - mark) + iR * mark
                    cG = cG * (1f - mark) + iG * mark
                    cB = cB * (1f - mark) + iB * mark
                }

                // Letterpress ink multiplied over crumpled paper fold light & tooth!
                val tInk = (textMask[idx] * (0.80f + 0.24f * grain)).coerceIn(0f, 1f)
                if (tInk > 0.004f) {
                    val inkShade = 0.48f + 0.56f * ndl
                    cR = cR * (1f - tInk * 0.92f) + (iR * inkShade) * (tInk * 0.92f)
                    cG = cG * (1f - tInk * 0.92f) + (iG * inkShade) * (tInk * 0.92f)
                    cB = cB * (1f - tInk * 0.92f) + (iB * inkShade) * (tInk * 0.92f)
                }

                val finalA = alpha + shA * (1f - alpha)
                val invA = 1f / (finalA + 1e-6f)
                pixels[idx] = ProceduralNoise.packArgb(
                    (cR * alpha + 0.03f * shA * (1f - alpha)) * invA,
                    (cG * alpha + 0.02f * shA * (1f - alpha)) * invA,
                    (cB * alpha + 0.01f * shA * (1f - alpha)) * invA,
                    finalA
                )
            }
        }

        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, tw, 0, 0, tw, th)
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
