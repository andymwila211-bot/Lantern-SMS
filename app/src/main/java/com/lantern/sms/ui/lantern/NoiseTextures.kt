package com.lantern.sms.ui.lantern

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Shader
import kotlin.random.Random

object NoiseTextures {
    @Volatile
    private var cachedPaperShader: BitmapShader? = null

    @Volatile
    private var cachedGlassShader: BitmapShader? = null

    fun paperShader(): BitmapShader {
        return cachedPaperShader ?: synchronized(this) {
            cachedPaperShader ?: BitmapShader(
                createNoiseBitmap(size = 96, alphaMax = 14, seed = 4109),
                Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT
            ).also { cachedPaperShader = it }
        }
    }

    fun frostedGlassShader(): BitmapShader {
        return cachedGlassShader ?: synchronized(this) {
            cachedGlassShader ?: BitmapShader(
                createNoiseBitmap(size = 64, alphaMax = 24, seed = 8821),
                Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT
            ).also { cachedGlassShader = it }
        }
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
