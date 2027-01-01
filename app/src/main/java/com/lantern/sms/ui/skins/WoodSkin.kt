package com.lantern.sms.ui.skins

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import com.lantern.sms.ui.lantern.Cobwebs
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lantern.sms.ui.lantern.WoodTexture
import com.lantern.sms.ui.theme.LanternPalette
import com.lantern.sms.ui.theme.LocalLanternPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Wood mode: its colours and the surfaces every screen is built from. */
object WoodSkin {
    fun palette(base: LanternPalette): LanternPalette = base.copy(
        isLight = false,
        woodGrain = true,
        sceneBackground = Color(0xFF221509),
        vignetteEdge = Color(0xFF0C0602),
        ambientTint = Color.Transparent,
        surfaceElevated = Color(0xFF3D2616),
        surfaceDim = Color(0xFF1B1008),
        lampAmber = Color(0xFFD99A55),
        lampCore = Color(0xFFFFEBC6),
        textPrimary = Color(0xFFF4E3C6),
        textSecondary = Color(0xFFC4A985),
        hairline = Color(0x3DE8C795)
    )

    private val textures = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    // textures are soft, so half resolution is indistinguishable and four times cheaper
    private const val SCALE = 2

    fun cached(kind: String, width: Int, height: Int, seed: Int): ImageBitmap? =
        textures.get("$kind|$width|$height|$seed")

    fun render(kind: String, width: Int, height: Int, unit: Float, seed: Int): ImageBitmap {
        cached(kind, width, height, seed)?.let { return it }
        val w = (width / SCALE).coerceAtLeast(1)
        val h = (height / SCALE).coerceAtLeast(1)
        val pixels = if (kind == "wall") WoodTexture.wall(w, h, unit / SCALE, seed)
        else WoodTexture.beam(w, h, unit / SCALE, seed)
        val image = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        textures.put("$kind|$width|$height|$seed", image)
        return image
    }
}

@Composable
private fun Modifier.woodTexture(kind: String, seed: Int, fallback: Color): Modifier {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val unit = LocalDensity.current.density
    val image by produceState<ImageBitmap?>(null, size, seed) {
        value = null
        if (size.width > 0 && size.height > 0) {
            value = WoodSkin.cached(kind, size.width, size.height, seed)
                ?: withContext(Dispatchers.Default) { WoodSkin.render(kind, size.width, size.height, unit, seed) }
        }
    }
    return this
        .onSizeChanged { size = it }
        .drawBehind {
            val texture = image
            if (texture == null) drawRect(fallback)
            else drawImage(texture, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()))
        }
}

/** The background of a whole screen in the current mode. */
@Composable
fun Modifier.screenBackground(): Modifier {
    val palette = LocalLanternPalette.current
    return if (palette.woodGrain) woodTexture("wall", 5, palette.sceneBackground)
    else background(palette.sceneBackground)
}

/** A raised panel; only modes with their own surfaces draw one. */
@Composable
fun Modifier.woodBeam(seed: Int = 61): Modifier {
    val palette = LocalLanternPalette.current
    return if (palette.woodGrain) woodTexture("beam", seed, palette.surfaceElevated) else this
}

private val webs = object : LruCache<String, ImageBitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/** Rots this one surface according to how long it has been left. Touches pass through. */
@Composable
fun Modifier.neglected(stage: Int, seed: Int): Modifier {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val unit = LocalDensity.current.density
    val key = "${size.width}|${size.height}|$stage|$seed"
    val sheet by produceState<ImageBitmap?>(null, key) {
        value = null
        if (stage <= 0 || size.width <= 0 || size.height <= 0) return@produceState
        value = webs.get(key) ?: withContext(Dispatchers.Default) {
            val pixels = Cobwebs.render(size.width, size.height, unit, stage, seed)
            Bitmap.createBitmap(pixels, size.width, size.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.also { webs.put(key, it) }
    }
    return this
        .onSizeChanged { size = it }
        .drawWithContent {
            drawContent()
            sheet?.let { drawImage(it) }
        }
}
