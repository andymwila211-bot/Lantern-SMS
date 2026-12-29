package com.lantern.sms

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.lantern.sms.data.local.BubbleMaterial
import com.lantern.sms.ui.lantern.MaterialRenderer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders every material to a PNG so the look can be reviewed without a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class MaterialPreviewTest {
    @Test
    fun renderPreviewSheet() {
        val density = 1.33f
        val sheet = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFF09090C.toInt())
        canvas.drawRect(0f, 0f, 800f, 1000f, Paint().apply {
            shader = RadialGradient(400f, 0f, 900f, 0x66E5A456, 0, Shader.TileMode.CLAMP)
        })
        val pad = MaterialRenderer.padding(density)
        var top = 20
        BubbleMaterial.values().forEachIndexed { index, material ->
            for (sent in listOf(false, true)) {
                val words = MaterialRenderer.letter(
                    if (sent) "How did it go, what did he say?" else "${material.name.lowercase()}: let me call you",
                    "20:28", density, 1f, 520, material == BubbleMaterial.STAMP
                )
                val left = if (sent) 800 - words.width - 24 else 24
                val dx = 400f - (left + words.width / 2f)
                val dy = -(top + words.height / 2f)
                val lit = (1f - kotlin.math.hypot(dx, dy) / 1300f).coerceIn(0.12f, 1f)
                val bitmap = MaterialRenderer.render(
                    MaterialRenderer.Spec(
                        material, words.width, words.height, density, index * 31 + if (sent) 5 else 9,
                        sent, dx, dy, lit, 0xFFFFC978.toInt(), words
                    )
                )
                canvas.drawBitmap(bitmap, (left - pad).toFloat(), (top - pad).toFloat(), null)
                top += words.height + 28
            }
        }
        val file = File("build/previews/materials.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }
}
