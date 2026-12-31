package com.lantern.sms.ui.lantern

import kotlin.math.exp
import kotlin.math.min

/** Smooth stained boards for everything that is not a message, so messages stay the loudest thing. */
object WoodTexture {

    /** Dark upright boards behind a screen. Values are packed ARGB. */
    fun wall(width: Int, height: Int, unit: Float, seed: Int = 5): IntArray {
        val out = IntArray(width * height)
        val boardWidth = 190f
        Parallel.rows(height) { y ->
            val v = y / unit
            for (x in 0 until width) {
                val u = x / unit
                val board = (u / boardWidth).toInt()
                // grain runs down the board
                val drift = (ProceduralNoise.fbm(v / 160f, u / 90f, seed + board * 31, 3) - .5f) * 46f +
                    (ProceduralNoise.fbm(v / 30f, u / 40f, seed + 1, 2) - .5f) * 7f
                val grain = ProceduralNoise.fbm((u + drift) / 6f, v / 320f, seed + 2 + board, 3)
                val fibre = ProceduralNoise.valueNoise((u + drift) / 1.4f, v / 22f, seed + 3)
                var tone = 1f + (grain - .5f) * .8f + (fibre - .5f) * .16f
                val seam = u % boardWidth
                if (seam < 1.6f) tone *= .42f else if (seam < 3.6f) tone *= 1.22f
                out[y * width + x] = ProceduralNoise.packArgb(.145f * tone, .088f * tone, .055f * tone, 1f)
            }
        }
        return out
    }

    /** A rounded beam with grain running across, for headers, the composer and list rows. */
    fun beam(width: Int, height: Int, unit: Float, seed: Int): IntArray {
        val out = IntArray(width * height)
        val h = height / unit
        Parallel.rows(height) { y ->
            val v = y / unit
            val edge = (min(v, h - v) / 5f).coerceIn(0f, 1f)
            val shoulder = exp(-((v - 2.2f) * (v - 2.2f)) / 3f) * .2f
            for (x in 0 until width) {
                val u = x / unit
                val drift = (ProceduralNoise.fbm(u / 150f, v / 90f, seed, 3) - .5f) * 40f +
                    (ProceduralNoise.fbm(u / 40f, v / 30f, seed + 1, 2) - .5f) * 6f
                val grain = ProceduralNoise.fbm((v + drift) / 5f, u / 300f, seed + 2, 3)
                val fibre = ProceduralNoise.valueNoise(u / 20f, (v + drift) / 1.3f, seed + 3)
                val tone = (1f + (grain - .5f) * .6f + (fibre - .5f) * .18f) * (.6f + .4f * edge) + shoulder
                out[y * width + x] = ProceduralNoise.packArgb(.25f * tone, .152f * tone, .088f * tone, 1f)
            }
        }
        return out
    }
}
