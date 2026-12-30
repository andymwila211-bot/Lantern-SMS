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
 *           granite grain peeking through, sparse Worley fractures, optional SPLIT_ROCK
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

    /**
     * Fetches a cached procedural bubble (with surface-integrated typography) or renders it.
     * Always prefer invoking on Dispatchers.Default for first-time generation.
     */
    fun getOrRender(
        style: BubbleStyle,
        isSent: Boolean,
        bodyWidthPx: Int,
        bodyHeightPx: Int,
        seed: Int,
        bodyText: String,
        metaText: String,
        bodyTextSizePx: Float,
        metaTextSizePx: Float,
        padLeftPx: Float,
        padTopPx: Float,
        padRightPx: Float,
        labelText: String? = null
    ): Bitmap {
        val qw = ((bodyWidthPx.coerceIn(72, 920) + 3) / 4) * 4
        val qh = ((bodyHeightPx.coerceIn(48, 680) + 3) / 4) * 4
        val variant = BubbleVariationPicker.variantFor(style, seed)
        val key = "${style.name}_${if (isSent) 1 else 0}_${qw}x${qh}_${seed}_${variant.name}_${bodyText.hashCode()}_${metaText.hashCode()}_${labelText.orEmpty().hashCode()}_${bodyTextSizePx.toBits()}_${metaTextSizePx.toBits()}_${padLeftPx.toBits()}_${padTopPx.toBits()}_${padRightPx.toBits()}"

        cache.get(key)?.let { return it }

        val bendAmp = when (variant) {
            BubbleShapeVariant.BENT_UP, BubbleShapeVariant.BENT_WITH_LEAF -> -3.2f - ProceduralNoise.hash1(2, seed) * 2.2f
            BubbleShapeVariant.BENT_DOWN -> 3.2f + ProceduralNoise.hash1(2, seed) * 2.2f
            else -> 0f
        }
        val splitRock = (style == BubbleStyle.STONE && variant == BubbleShapeVariant.SPLIT_ROCK)
        val withLeaf = (variant == BubbleShapeVariant.WITH_LEAF || variant == BubbleShapeVariant.BENT_WITH_LEAF)

        val targetScale = when {
            qw > 560 -> 0.82f
            qw > 360 -> 0.90f
            else -> 1.00f
        }
        val w = (qw * targetScale).roundToInt().coerceAtLeast(56)
        val h = (qh * targetScale).roundToInt().coerceAtLeast(40)
        val pad = (OVERFLOW_PAD_PX * targetScale).roundToInt().coerceAtLeast(16)
        val tw = w + pad * 2
        val th = h + pad * 2

        val textMask = renderSurfaceTextMask(
            tw = tw,
            th = th,
            bodyText = bodyText,
            metaText = metaText,
            labelText = labelText,
            useSerif = style.usesSerifTypography,
            bodyTextSize = bodyTextSizePx * targetScale,
            metaTextSize = metaTextSizePx * targetScale,
            contentX = pad + (padLeftPx * targetScale),
            contentY = pad + (padTopPx * targetScale),
            maxWidth = (w - (padLeftPx + padRightPx) * targetScale).roundToInt().coerceAtLeast(24)
        )

        val bmp = when (style) {
            BubbleStyle.JELLY -> renderJelly(w, h, pad, isSent, seed, bendAmp * targetScale, textMask)
            BubbleStyle.STONE -> renderStone(w, h, pad, isSent, seed, bendAmp * targetScale, splitRock, withLeaf, textMask)
            BubbleStyle.WOOD -> renderWood(w, h, pad, isSent, seed, bendAmp * targetScale, withLeaf, textMask)
            BubbleStyle.STAMP -> renderStamp(w, h, pad, isSent, seed, textMask)
            BubbleStyle.FROSTED -> Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }

        cache.put(key, bmp)
        return bmp
    }

    // -----------------------------------------------------------------------
    // Renders the exact message layout into a [0..1] alpha mask for surface shading
    // -----------------------------------------------------------------------
    private fun renderSurfaceTextMask(
        tw: Int,
        th: Int,
        bodyText: String,
        metaText: String,
        labelText: String?,
        useSerif: Boolean,
        bodyTextSize: Float,
        metaTextSize: Float,
        contentX: Float,
        contentY: Float,
        maxWidth: Int
    ): FloatArray {
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val tf = if (useSerif) Typeface.SERIF else Typeface.SANS_SERIF

        var cursorY = contentY
        if (!labelText.isNullOrBlank()) {
            val lp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                textSize = metaTextSize
                color = android.graphics.Color.argb(215, 255, 255, 255)
            }
            val lLayout = StaticLayout.Builder.obtain(labelText, 0, labelText.length, lp, maxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            canvas.save()
            canvas.translate(contentX, cursorY)
            lLayout.draw(canvas)
            canvas.restore()
            cursorY += lLayout.height + 2f
        }

        if (bodyText.isNotBlank()) {
            val bp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                textSize = bodyTextSize
                color = android.graphics.Color.WHITE
            }
            val bLayout = StaticLayout.Builder.obtain(bodyText, 0, bodyText.length, bp, maxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.06f)
                .build()
            canvas.save()
            canvas.translate(contentX, cursorY)
            bLayout.draw(canvas)
            canvas.restore()
            cursorY += bLayout.height + 3f
        }

        if (metaText.isNotBlank()) {
            val mp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf
                textSize = metaTextSize
                color = android.graphics.Color.argb(220, 255, 255, 255)
            }
            val mLayout = StaticLayout.Builder.obtain(metaText, 0, metaText.length, mp, maxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            canvas.save()
            canvas.translate(contentX, cursorY)
            mLayout.draw(canvas)
            canvas.restore()
        }

        val pixels = IntArray(tw * th)
        bmp.getPixels(pixels, 0, tw, 0, 0, tw, th)
        bmp.recycle()

        val out = FloatArray(tw * th)
        for (i in pixels.indices) {
            out[i] = ((pixels[i] ushr 24) and 0xFF) / 255f
        }
        return out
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

        val cx = tw * 0.5f
        val cy = th * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f
        val pinch = 0.155f + 0.022f * ProceduralNoise.hash1(3, seed)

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

        for (y in 0 until th) {
            val yf = y.toFloat()
            val row = y * tw
            for (x in 0 until tw) {
                val xf = x.toFloat()
                val idx = row + x
                val nx = (xf - cx) / hw
                val bendY = bendAmp * (1f - nx * nx)
                val dyLocal = yf - cy - bendY

                val waist = 1f - pinch * exp(-(nx * nx) / 0.34f)
                val halfH = hh * waist
                val rCap = min(halfH, hw * 0.48f)

                val qx = abs(xf - cx) - (hw - rCap)
                val qy = abs(dyLocal) - (halfH - rCap)
                val sdf = sqrt(max(qx, 0f) * max(qx, 0f) + max(qy, 0f) * max(qy, 0f)) + min(max(qx, qy), 0f) - rCap
                val alpha = 1f - ProceduralNoise.smoothstep(-1.0f, 1.0f, sdf)

                val qyS = abs(yf - (cy + 6.5f) - bendY) - (halfH - rCap)
                val sdfSh = sqrt(max(qx, 0f) * max(qx, 0f) + max(qyS, 0f) * max(qyS, 0f)) + min(max(qx, qyS), 0f) - rCap
                val causticOuter = exp(-max(sdfSh, 0f) / 8.5f) * 0.40f
                val shadowOuter = exp(-max(sdfSh, 0f) / 6.2f) * 0.48f
                val outGlowA = (causticOuter * 0.72f + shadowOuter * 0.28f).coerceIn(0f, 1f)

                if (alpha <= 0.004f) {
                    pixels[idx] = ProceduralNoise.packArgb(glowRgbR, glowRgbG, glowRgbB, outGlowA * 0.98f)
                    continue
                }

                val v = (dyLocal / (halfH + 1e-4f)).coerceIn(-1f, 1f)
                val innerDist = (-sdf / hh).coerceIn(0f, 1f)
                val domeZ = sqrt((1f - (1f - innerDist) * (1f - innerDist)).coerceIn(0f, 1f))
                val fresnel = (1f - domeZ).pow(2.8f)

                val thickRim = exp(-((innerDist - 0.14f) / 0.10f).pow(2)) * 0.42f
                val causticBand = exp(-((v - 0.79f) / 0.24f).pow(2)) * (0.42f + 0.58f * exp(-((nx / 0.90f).pow(2))))
                val gelN = (ProceduralNoise.fbm(xf * 0.042f, yf * 0.042f, seed + 17, 2) - 0.5f) * 0.045f

                var cR = (dR * (1f - innerDist * 0.62f) + mR * (innerDist * 0.74f)) * (1f - thickRim * 0.55f) + eR * (thickRim * 0.35f) + gR * (causticBand * 0.66f) + gelN
                var cG = (dG * (1f - innerDist * 0.62f) + mG * (innerDist * 0.74f)) * (1f - thickRim * 0.55f) + eG * (thickRim * 0.35f) + gG * (causticBand * 0.66f) + gelN
                var cB = (dB * (1f - innerDist * 0.62f) + mB * (innerDist * 0.74f)) * (1f - thickRim * 0.55f) + eB * (thickRim * 0.35f) + gB * (causticBand * 0.66f) + gelN

                if (alpha > 0.25f) {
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
                val spec = topBand * 0.40f + topSharp * 0.54f + sheenOver + capGlint + fresnel * 0.50f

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
        textMask: FloatArray
    ): Bitmap {
        val tw = w + pad * 2
        val th = h + pad * 2
        val size = tw * th
        val heightBuf = FloatArray(size)
        val alphaBuf = FloatArray(size)
        val shadowBuf = FloatArray(size)
        val bevelBuf = FloatArray(size)
        val strataBuf = FloatArray(size)
        val detailBuf = FloatArray(size)
        val poresBuf = FloatArray(size)
        val crackMainBuf = FloatArray(size)
        val crackMaskBuf = FloatArray(size)
        val edgeWeightBuf = FloatArray(size)

        val textCarve = blurField(textMask, tw, th, radius = 1)

        val cx = tw * 0.5f
        val cy = th * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f

        val splitXBase = cx + (ProceduralNoise.hash1(13, seed) - 0.5f) * (w * 0.16f)
        val splitTilt = (ProceduralNoise.hash1(17, seed) - 0.5f) * 0.24f
        val gapW = 2.0f + ProceduralNoise.hash1(19, seed) * 1.1f

        val hiR: Float; val hiG: Float; val hiB: Float
        val baseR: Float; val baseG: Float; val baseB: Float
        val dkR: Float; val dkG: Float; val dkB: Float
        val enR: Float; val enG: Float; val enB: Float
        if (!isSent) {
            hiR = 178f / 255f; hiG = 184f / 255f; hiB = 192f / 255f
            baseR = 116f / 255f; baseG = 122f / 255f; baseB = 130f / 255f
            dkR = 28f / 255f; dkG = 32f / 255f; dkB = 36f / 255f
            enR = 20f / 255f; enG = 22f / 255f; enB = 26f / 255f
        } else {
            hiR = 212f / 255f; hiG = 184f / 255f; hiB = 148f / 255f
            baseR = 152f / 255f; baseG = 126f / 255f; baseB = 94f / 255f
            dkR = 42f / 255f; dkG = 32f / 255f; dkB = 22f / 255f
            enR = 34f / 255f; enG = 24f / 255f; enB = 14f / 255f
        }

        for (y in 0 until th) {
            val yf = y.toFloat()
            val row = y * tw
            for (x in 0 until tw) {
                val xf = x.toFloat()
                val idx = row + x
                val nx = (xf - cx) / hw
                val bendY = bendAmp * (1f - nx * nx)

                val edgeWarpX = (ProceduralNoise.fbm(xf * 0.036f, yf * 0.036f, seed + 5, 3) - 0.5f) * 10.0f
                val edgeWarpY = (ProceduralNoise.fbm(xf * 0.040f, yf * 0.040f, seed + 91, 3) - 0.5f) * 8.0f
                val chipNoise = (ProceduralNoise.ridgedFbm(xf * 0.08f, yf * 0.08f, seed + 303, 2) - 0.5f) * 6.5f

                val rx = abs(xf - cx) + edgeWarpX * 0.6f + chipNoise * 0.45f
                val ry = abs(yf - cy - bendY) + edgeWarpY * 0.65f + chipNoise * 0.5f
                val chamfer = ((rx - (hw - 11f)) + (ry - (hh - 10f)) - 7f).coerceIn(-40f, 40f)
                var sdf = max(max(rx - hw, ry - hh), chamfer * 0.72f)

                var splitSide = 0f
                var splitGap = 0f
                if (splitRock) {
                    val splitJag = (ProceduralNoise.fbm(yf * 0.085f, xf * 0.02f, seed + 777, 3) - 0.5f) * 15f
                    val seamDist = (xf - splitXBase) + (yf - cy) * splitTilt + splitJag
                    val gapSdf = gapW - abs(seamDist)
                    sdf = max(sdf, gapSdf)
                    splitSide = if (seamDist > 0f) 1f else 0f
                    splitGap = ProceduralNoise.smoothstep(6.0f, 0f, abs(seamDist))
                }

                val alpha = 1f - ProceduralNoise.smoothstep(-0.9f, 1.1f, sdf)
                alphaBuf[idx] = alpha

                val shRx = abs(xf - (cx + 1.5f)) + edgeWarpX * 0.6f + chipNoise * 0.45f
                val shRy = abs(yf - (cy + 6.8f) - bendY) + edgeWarpY * 0.65f + chipNoise * 0.5f
                val shSdf = max(shRx - hw, shRy - hh)
                shadowBuf[idx] = exp(-max(shSdf, 0f) / 6.5f) * 0.64f

                if (alpha <= 0.004f) continue

                val bevel = ProceduralNoise.smoothstep(0f, 13.0f, -sdf)
                val bevelFacet = bevel + (ProceduralNoise.ridgedFbm(xf * 0.06f, yf * 0.06f, seed + 55, 2) - 0.5f) * 0.22f * (1f - bevel)
                val strata = ProceduralNoise.fbm(xf * 0.028f + splitSide * 1.9f, yf * 0.048f + splitSide * 0.8f, seed + 111, 3)
                val detail = ProceduralNoise.ridgedFbm(xf * 0.09f + splitSide * 3.1f, yf * 0.09f, seed + 222, 3)
                val pores = ProceduralNoise.fbm(xf * 0.42f, yf * 0.42f, seed + 444, 3)

                val wx = xf * 0.013f + (ProceduralNoise.fbm(xf * 0.036f, yf * 0.036f, seed + 511, 2) - 0.5f) * 0.78f
                val wy = yf * 0.017f + (ProceduralNoise.fbm(xf * 0.036f, yf * 0.036f, seed + 613, 2) - 0.5f) * 0.78f
                val crackMain = 1f - ProceduralNoise.smoothstep(0f, 0.030f, ProceduralNoise.worleyEdge(wx + splitSide * 1.7f, wy, seed + 701))

                val wx2 = xf * 0.031f + (ProceduralNoise.fbm(xf * 0.06f, yf * 0.06f, seed + 911, 2) - 0.5f) * 0.58f
                val wy2 = yf * 0.039f + (ProceduralNoise.fbm(xf * 0.06f, yf * 0.06f, seed + 929, 2) - 0.5f) * 0.58f
                val crackFine = (1f - ProceduralNoise.smoothstep(0f, 0.024f, ProceduralNoise.worleyEdge(wx2, wy2, seed + 997))) * 0.32f

                val edgeWeight = 0.14f + 0.86f * (1f - bevel * 0.84f)
                val crackMask = max(((crackMain * 0.88f + crackFine * 0.45f) * edgeWeight).coerceIn(0f, 1f), splitGap * 0.82f)

                bevelBuf[idx] = bevel
                strataBuf[idx] = strata
                detailBuf[idx] = detail
                poresBuf[idx] = pores
                crackMainBuf[idx] = crackMain
                crackMaskBuf[idx] = crackMask
                edgeWeightBuf[idx] = edgeWeight

                val halfShiftH = if (splitRock) splitSide * 0.09f else 0f
                // Subtract carved text directly into the rock heightfield!
                heightBuf[idx] = bevelFacet * 0.78f + strata * 0.28f + detail * 0.24f + pores * 0.11f - crackMask * 0.58f - textCarve[idx] * 0.44f + halfShiftH
            }
        }

        val pixels = IntArray(size)
        val lx = -0.24f; val ly = -0.74f; val lz = 0.63f
        val strength = 6.2f
        for (y in 0 until th) {
            val row = y * tw
            val ym = (y - 1).coerceAtLeast(0) * tw
            val yp = (y + 1).coerceAtMost(th - 1) * tw
            val yf = y.toFloat()
            for (x in 0 until tw) {
                val idx = row + x
                val alpha = alphaBuf[idx]
                val shA = shadowBuf[idx]
                if (alpha <= 0.004f) {
                    pixels[idx] = ProceduralNoise.packArgb(0.04f, 0.03f, 0.02f, shA)
                    continue
                }
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(tw - 1)
                val gx = (heightBuf[row + xp] - heightBuf[row + xm]) * 0.5f
                val gy = (heightBuf[yp + x] - heightBuf[ym + x]) * 0.5f
                val nxN = -gx * strength
                val nyN = -gy * strength
                val invLen = 1f / sqrt(nxN * nxN + nyN * nyN + 1f)
                val nnx = nxN * invLen
                val nny = nyN * invLen
                val nnz = invLen

                val ndotl = (nnx * lx + nny * ly + nnz * lz).coerceIn(0f, 1f)
                val bevel = bevelBuf[idx]
                val crackMask = crackMaskBuf[idx]
                val crackMain = crackMainBuf[idx]
                val ew = edgeWeightBuf[idx]
                val tm = textMask[idx]
                val pores = poresBuf[idx]

                val fleck = if (ProceduralNoise.hash2(x, y, seed + 1234) > 0.91f) 0.18f else 0f
                val pit = if (ProceduralNoise.hash2(x, y, seed + 5678) < 0.09f) 0.15f else 0f
                val tone = (0.36f + strataBuf[idx] * 0.44f + detailBuf[idx] * 0.24f + fleck - pit).coerceIn(0f, 1f)

                val aR = baseR * (1f - tone) + hiR * tone
                val aG = baseG * (1f - tone) + hiG * tone
                val aB = baseB * (1f - tone) + hiB * tone

                val ao = (1f - crackMask * 0.88f - tm * 0.42f - (1f - bevel) * 0.36f * (nny + 0.3f).coerceIn(0f, 1f)).coerceIn(0.12f, 1f)
                val diff = (0.48f + 0.78f * ndotl) * ao

                var cR = aR * diff * (1f - crackMain * ew * 0.65f) + dkR * (crackMain * ew * 0.25f)
                var cG = aG * diff * (1f - crackMain * ew * 0.65f) + dkG * (crackMain * ew * 0.25f)
                var cB = aB * diff * (1f - crackMain * ew * 0.65f) + dkB * (crackMain * ew * 0.25f)

                // Grain peeks through carved letter grooves!
                val gMod = 0.78f + 0.28f * pores
                cR = cR * (1f - tm * 0.90f) + (enR * gMod) * (tm * 0.90f)
                cG = cG * (1f - tm * 0.90f) + (enG * gMod) * (tm * 0.90f)
                cB = cB * (1f - tm * 0.90f) + (enB * gMod) * (tm * 0.90f)

                val under = (((yf - (cy + hh * 0.52f)) / (hh * 0.55f)).coerceIn(0f, 1f)) * (1f - bevel) * 0.54f
                val uMul = 1f - under
                cR *= uMul; cG *= uMul; cB *= uMul

                val finalA = alpha + shA * (1f - alpha)
                val invA = 1f / (finalA + 1e-6f)
                pixels[idx] = ProceduralNoise.packArgb(
                    (cR * alpha + 0.04f * shA * (1f - alpha)) * invA,
                    (cG * alpha + 0.03f * shA * (1f - alpha)) * invA,
                    (cB * alpha + 0.02f * shA * (1f - alpha)) * invA,
                    finalA
                )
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
    // MATERIAL 3: WOOD (Bark Plank + Knots + Pyrographed Wood-Burned Text)
    // -----------------------------------------------------------------------
    private fun renderWood(
        w: Int,
        h: Int,
        pad: Int,
        isSent: Boolean,
        seed: Int,
        bendAmp: Float,
        withLeaf: Boolean,
        textMask: FloatArray
    ): Bitmap {
        val tw = w + pad * 2
        val th = h + pad * 2
        val size = tw * th
        val heightBuf = FloatArray(size)
        val alphaBuf = FloatArray(size)
        val shadowBuf = FloatArray(size)
        val bevelBuf = FloatArray(size)
        val ringsBuf = FloatArray(size)
        val fibersBuf = FloatArray(size)
        val knotBuf = FloatArray(size)
        val splitBuf = FloatArray(size)

        val textBurnHalo = blurField(textMask, tw, th, radius = 2)
        val textCarve = blurField(textMask, tw, th, radius = 1)

        val cx = tw * 0.5f
        val cy = th * 0.5f
        val hw = w * 0.5f
        val hh = h * 0.5f

        val nKnots = 2 + (seed % 2)
        val kxArr = FloatArray(nKnots)
        val kyArr = FloatArray(nKnots)
        val krArr = FloatArray(nKnots)
        for (k in 0 until nKnots) {
            kxArr[k] = cx + ((k + 0.5f) / nKnots - 0.5f) * w * 0.78f + (ProceduralNoise.hash1(k * 5 + 1, seed) - 0.5f) * 20f
            kyArr[k] = cy + (ProceduralNoise.hash1(k * 5 + 2, seed) * 2f - 1f) * (h * 0.34f)
            krArr[k] = 5.5f + ProceduralNoise.hash1(k * 5 + 3, seed) * 6.5f
        }

        val sy0 = cy - (h * 0.28f) + (ProceduralNoise.hash1(1, seed) - 0.5f) * 4f
        val sLen0 = w * (0.08f + ProceduralNoise.hash1(2, seed) * 0.07f)
        val sy1 = cy + (h * 0.28f) + (ProceduralNoise.hash1(8, seed) - 0.5f) * 4f
        val sLen1 = w * (0.08f + ProceduralNoise.hash1(9, seed) * 0.07f)
        val notchX = cx + (ProceduralNoise.hash1(41, seed) - 0.5f) * w * 0.55f

        val hiR: Float; val hiG: Float; val hiB: Float
        val mR: Float; val mG: Float; val mB: Float
        val dkR: Float; val dkG: Float; val dkB: Float
        val bnR: Float; val bnG: Float; val bnB: Float
        if (!isSent) {
            hiR = 214f / 255f; hiG = 174f / 255f; hiB = 128f / 255f
            mR = 158f / 255f; mG = 114f / 255f; mB = 72f / 255f
            dkR = 62f / 255f; dkG = 36f / 255f; dkB = 18f / 255f
            bnR = 42f / 255f; bnG = 20f / 255f; bnB = 8f / 255f
        } else {
            hiR = 170f / 255f; hiG = 118f / 255f; hiB = 72f / 255f
            mR = 112f / 255f; mG = 68f / 255f; mB = 38f / 255f
            dkR = 36f / 255f; dkG = 20f / 255f; dkB = 10f / 255f
            bnR = 24f / 255f; bnG = 11f / 255f; bnB = 4f / 255f
        }

        for (y in 0 until th) {
            val yf = y.toFloat()
            val row = y * tw
            for (x in 0 until tw) {
                val xf = x.toFloat()
                val idx = row + x
                val nx = (xf - cx) / hw
                val bendY = bendAmp * (1f - nx * nx)

                val topWave = (ProceduralNoise.fbm(xf * 0.025f, 0f, seed + 31, 3) - 0.5f) * 8.2f
                val botWave = (ProceduralNoise.fbm(xf * 0.025f, 5f, seed + 67, 3) - 0.5f) * 8.8f
                var edgeBulge = 0f
                for (k in 0 until nKnots) {
                    if (abs(kyArr[k] - cy) > h * 0.16f) {
                        val t = (xf - kxArr[k]) / (krArr[k] * 2.2f)
                        edgeBulge += exp(-t * t) * (if (kyArr[k] < cy) 4.0f else -4.0f)
                    }
                }
                val yTop = cy - hh + bendY + topWave + min(edgeBulge, 0f)
                val yBot = cy + hh + bendY + botWave + max(edgeBulge, 0f)
                val endJit = (ProceduralNoise.fbm(2f, yf * 0.08f, seed + 149, 2) - 0.5f) * 4.5f
                val sdf = max(abs(xf - cx) + endJit * 0.55f - hw, max(yTop - yf, yf - yBot))
                val alpha = 1f - ProceduralNoise.smoothstep(-0.85f, 1.05f, sdf)
                alphaBuf[idx] = alpha

                val shSdf = max(abs(xf - (cx + 1.2f)) - hw, max((yTop + 6.5f) - yf, yf - (yBot + 6.5f)))
                shadowBuf[idx] = exp(-max(shSdf, 0f) / 6.2f) * 0.60f

                if (alpha <= 0.004f) continue

                var grainY = yf - bendY + (ProceduralNoise.fbm(xf * 0.017f, yf * 0.042f, seed + 211, 2) - 0.5f) * 12f
                var knotDark = 0f
                for (k in 0 until nKnots) {
                    val dx = (xf - kxArr[k]) * 0.58f
                    val dy = yf - (kyArr[k] + bendY)
                    val dist = sqrt(dx * dx + dy * dy) + 1e-4f
                    val t = dist / (krArr[k] * 2.3f)
                    grainY += (if (dy >= 0f) 1f else -1f) * exp(-t * t) * krArr[k] * 1.45f
                    val kRing = sin(dist * 1.1f) * 0.5f + 0.5f
                    val tk = dist / (krArr[k] * 0.92f)
                    knotDark = max(knotDark, exp(-tk * tk) * (0.55f + 0.45f * (1f - kRing)))
                }

                val rings = (sin(grainY * 0.46f + ProceduralNoise.fbm(xf * 0.028f, yf * 0.11f, seed + 307, 2) * 4.2f) * 0.5f + 0.5f).pow(0.72f)
                val fibers = ProceduralNoise.fbm(xf * 0.044f, yf * 0.78f, seed + 401, 3)

                val in0 = (1f - (xf - (cx - hw)) / sLen0).coerceIn(0f, 1f)
                val w0 = abs(yf - (sy0 + bendY) + (ProceduralNoise.fbm(xf * 0.1f, yf * 0.1f, seed + 601, 2) - 0.5f) * 4.2f)
                val c0 = (1f - ProceduralNoise.smoothstep(0.3f, 1.6f * in0 + 0.6f, w0)) * ProceduralNoise.smoothstep(0f, 0.18f, in0)

                val in1 = (1f - ((cx + hw) - xf) / sLen1).coerceIn(0f, 1f)
                val w1 = abs(yf - (sy1 + bendY) + (ProceduralNoise.fbm(xf * 0.1f, yf * 0.1f, seed + 634, 2) - 0.5f) * 4.2f)
                val c1 = (1f - ProceduralNoise.smoothstep(0.3f, 1.6f * in1 + 0.6f, w1)) * ProceduralNoise.smoothstep(0f, 0.18f, in1)

                val notchW = abs(xf - notchX + (ProceduralNoise.fbm(xf * 0.12f, yf * 0.12f, seed + 733, 2) - 0.5f) * 3f)
                val notchIn = ((yf - (yBot - 10f)) / 10f).coerceIn(0f, 1f)
                val notch = (1f - ProceduralNoise.smoothstep(0.25f, 1.5f * notchIn + 0.5f, notchW)) * ProceduralNoise.smoothstep(0f, 0.25f, notchIn)

                val splitMask = max(max(c0, c1), notch * 0.9f)
                val bevel = ProceduralNoise.smoothstep(0f, 8.8f, -sdf)

                bevelBuf[idx] = bevel
                ringsBuf[idx] = rings
                fibersBuf[idx] = fibers
                knotBuf[idx] = knotDark
                splitBuf[idx] = splitMask
                heightBuf[idx] = bevel * 0.72f + rings * 0.18f + fibers * 0.14f - knotDark * 0.24f - splitMask * 0.65f - textCarve[idx] * 0.30f
            }
        }

        val pixels = IntArray(size)
        val strength = 4.6f
        for (y in 0 until th) {
            val row = y * tw
            val ym = (y - 1).coerceAtLeast(0) * tw
            val yp = (y + 1).coerceAtMost(th - 1) * tw
            for (x in 0 until tw) {
                val idx = row + x
                val alpha = alphaBuf[idx]
                val shA = shadowBuf[idx]
                if (alpha <= 0.004f) {
                    pixels[idx] = ProceduralNoise.packArgb(0.04f, 0.02f, 0.01f, shA)
                    continue
                }
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(tw - 1)
                val gx = (heightBuf[row + xp] - heightBuf[row + xm]) * 0.5f
                val gy = (heightBuf[yp + x] - heightBuf[ym + x]) * 0.5f
                val invLen = 1f / sqrt(gx * gx * strength * strength + gy * gy * strength * strength + 1f)
                val ndotl = ((-gx * strength) * -0.15f + (-gy * strength) * -0.78f + 0.61f) * invLen
                val light = (0.42f + 0.78f * ndotl.coerceIn(0f, 1f)) * (1f - (1f - bevelBuf[idx]) * 0.42f)

                val rMix = ringsBuf[idx] * 0.85f
                val fib = 0.86f + 0.26f * fibersBuf[idx]
                val kn = knotBuf[idx]
                val sp = splitBuf[idx]
                val tm = textMask[idx]
                val halo = textBurnHalo[idx]

                var cR = (mR * (1f - rMix) + hiR * rMix) * fib
                var cG = (mG * (1f - rMix) + hiG * rMix) * fib
                var cB = (mB * (1f - rMix) + hiB * rMix) * fib

                cR = (cR * (1f - kn * 0.56f) + dkR * (kn * 0.34f)) * light
                cG = (cG * (1f - kn * 0.56f) + dkG * (kn * 0.34f)) * light
                cB = (cB * (1f - kn * 0.56f) + dkB * (kn * 0.34f)) * light

                cR = cR * (1f - sp * 0.86f) + dkR * (sp * 0.14f)
                cG = cG * (1f - sp * 0.86f) + dkG * (sp * 0.14f)
                cB = cB * (1f - sp * 0.86f) + dkB * (sp * 0.14f)

                // Pyrographed toasted halo + wood grain peeking through burned letters
                val hMul = 1f - halo * 0.22f
                val fMod = 0.82f + 0.28f * ringsBuf[idx] * fibersBuf[idx]
                cR = (cR * hMul) * (1f - tm * 0.93f) + (bnR * fMod) * (tm * 0.93f)
                cG = (cG * hMul) * (1f - tm * 0.93f) + (bnG * fMod) * (tm * 0.93f)
                cB = (cB * hMul) * (1f - tm * 0.93f) + (bnB * fMod) * (tm * 0.93f)

                val finalA = alpha + shA * (1f - alpha)
                val invA = 1f / (finalA + 1e-6f)
                pixels[idx] = ProceduralNoise.packArgb(
                    (cR * alpha + 0.04f * shA * (1f - alpha)) * invA,
                    (cG * alpha + 0.02f * shA * (1f - alpha)) * invA,
                    (cB * alpha + 0.01f * shA * (1f - alpha)) * invA,
                    finalA
                )
            }
        }

        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, tw, 0, 0, tw, th)
        if (withLeaf) {
            val lxPos = pad + w * (if (!isSent) 0.83f else 0.17f)
            val lyPos = pad + 6f
            drawPhotorealLeaf(bmp, lxPos, lyPos, if (!isSent) -32f else -148f, scale = 0.90f, seed = seed)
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

        for (y in 0 until th) {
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

                val cA = ProceduralNoise.worleyEdge(xf * 0.023f + 0.5f, yf * 0.029f + 0.2f, seed + 1301)
                val cB = ProceduralNoise.worleyEdge(xf * 0.038f, yf * 0.048f, seed + 1607)
                val crumple = ProceduralNoise.smoothstep(0f, 0.26f, cA) * 0.65f + ProceduralNoise.smoothstep(0f, 0.22f, cB) * 0.35f
                val grain = ProceduralNoise.fbm(xf * 0.23f, yf * 0.23f, seed + 1901, 2)
                grainBuf[idx] = grain
                perfEdgeBuf[idx] = ProceduralNoise.smoothstep(3.5f, 0f, -sdf) * 0.12f
                heightBuf[idx] = crumple * 0.62f + grain * 0.14f
            }
        }

        val pixels = IntArray(size)
        val scx = cx + hw * 0.78f
        val scy = cy - hh * 0.38f
        val waveX0 = cx + hw * 0.18f

        for (y in 0 until th) {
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
