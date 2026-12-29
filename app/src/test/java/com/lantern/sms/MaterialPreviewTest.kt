package com.lantern.sms

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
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
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f }
        val pad = MaterialRenderer.padding(density)
        var top = 24
        BubbleMaterial.values().forEachIndexed { index, material ->
            for (sent in listOf(false, true)) {
                val width = if (sent) 420 else 340
                val height = 92
                val left = if (sent) 800 - width - 24 else 24
                val dx = 400f - (left + width / 2f)
                val dy = -(top + height / 2f)
                val lit = (1f - kotlin.math.hypot(dx, dy) / 1300f).coerceIn(0.12f, 1f)
                val bitmap = MaterialRenderer.render(
                    MaterialRenderer.Spec(material, width, height, density, index * 31 + if (sent) 5 else 9, sent, dx, dy, lit, 0xFFFFC978.toInt())
                )
                canvas.drawBitmap(bitmap, (left - pad).toFloat(), (top - pad).toFloat(), null)
                text.color = if (material == BubbleMaterial.STAMP) 0xFF241A10.toInt() else 0xFFFFF4E6.toInt()
                text.typeface = if (material == BubbleMaterial.STAMP) Typeface.SERIF else Typeface.DEFAULT
                canvas.drawText(if (sent) "How did it go, what did he say?" else "${material.name.lowercase()}: let me call you", left + 22f, top + 42f, text)
                text.textSize = 17f
                canvas.drawText("20:28", left + 22f, top + 72f, text)
                text.textSize = 24f
                top += height + 28
            }
        }
        val file = File("build/previews/materials.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }
}
