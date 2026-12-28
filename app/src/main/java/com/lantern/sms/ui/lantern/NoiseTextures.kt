package com.lantern.sms.ui.lantern

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Shader
import kotlin.random.Random

/**
 * Generates and caches tiny tileable noise textures once at first use.
 * Used by both the background paper grain and frosted-glass message bubbles
 * so zero per-frame blur or texture generation happens during dragging.
 */
object NoiseTextures {
    @Volatile
    private var paperBitmap: Bitmap? = null

    @Volatile
    private var glassBitmap: Bitmap? = null

    fun paperShader(): BitmapShader {
        val bmp = paperBitmap ?: synchronized(this) {
            paperBitmap ?: createNoiseBitmap(size = 96, alphaMax = 14, seed = 4109).also {
                paperBitmap = it
            }
        }
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    fun frostedGlassShader(): BitmapShader {
        val bmp = glassBitmap ?: synchronized(this) {
            glassBitmap ?: createNoiseBitmap(size = 64, alphaMax = 24, seed = 8821).also {
                glassBitmap = it
            }
        }
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private fun createNoiseBitmap(size: Int, alphaMax: Int, seed: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val rng = Random(seed)
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            val lum = 180 + rng.nextInt(76)
            val a = rng.nextInt(alphaMax)
            pixels[i] = Color.argb(a, lum, lum, lum)
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }
}
