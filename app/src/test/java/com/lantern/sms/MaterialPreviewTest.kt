package com.lantern.sms

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.lantern.sms.ui.lantern.BubbleShapeVariant
import com.lantern.sms.ui.lantern.BubbleStyle
import com.lantern.sms.ui.lantern.BubbleVariationPicker
import com.lantern.sms.ui.lantern.ProceduralBubbleEngine
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws every material and shape variant to app/build/previews/materials.png for review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MaterialPreviewTest {

    private val messages = listOf(
        "let me call you",
        "ok",
        "I'm at the shop now, do you want bread or should I get the rolls instead?",
        "Running a bit late. The bus broke down near the roundabout so I am walking the rest of the way, start without me."
    )

    @Test
    fun drawsEveryVariant() {
        val density = 1.3312f // Galaxy Tab A 8.0
        val styles = BubbleStyle.values().filter { it != BubbleStyle.FROSTED }
        val sheet = Bitmap.createBitmap(1100, 2600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(26, 18, 12))
        val pad = ProceduralBubbleEngine.OVERFLOW_PAD_PX.toFloat()
        var y = 20f
        var id = 1L
        styles.forEach { style ->
            val wanted: List<BubbleShapeVariant> =
                (0 until 400).map { BubbleVariationPicker.variantFor(style, it) }.distinct()
            wanted.chunked(2).forEachIndexed { row, pair ->
                var x = 20f
                var rowHeight = 0
                pair.forEachIndexed { column, variant ->
                    val body = messages[(row * 2 + column) % messages.size]
                    var seed = BubbleVariationPicker.seedFor(id++, body)
                    while (BubbleVariationPicker.variantFor(style, seed) != variant) {
                        seed = BubbleVariationPicker.seedFor(id++, body)
                    }
                    val text = ProceduralBubbleEngine.layoutText(style, seed, body, "20:28", density, 1f, 480)
                    val bubble = ProceduralBubbleEngine.getOrRender(style, column == 1, seed, text)
                    canvas.drawBitmap(bubble, x - pad + 16f, y - pad + 16f, null)
                    x = 560f
                    rowHeight = maxOf(rowHeight, text.height)
                }
                y += rowHeight + 44f
            }
        }
        val used = Bitmap.createBitmap(sheet, 0, 0, 1100, minOf(2600, y.toInt() + 20))
        val file = File("build/previews/materials.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { used.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
