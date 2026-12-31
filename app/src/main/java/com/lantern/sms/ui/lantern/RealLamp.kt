package com.lantern.sms.ui.lantern

import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val lamps = object : LruCache<String, ImageBitmap>(3 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

private fun lampImage(width: Int, rgb: Int): ImageBitmap =
    lamps.get("$width|$rgb") ?: Bitmap.createBitmap(
        LampRenderer.render(width, rgb), width, (width * 1.5f).toInt(), Bitmap.Config.ARGB_8888
    ).asImageBitmap().also { lamps.put("$width|$rgb", it) }

/** The lantern at a 2:3 size. [flame] only drives the light spilling around it, so flicker is free. */
@Composable
fun RealLamp(flameColor: Color, modifier: Modifier = Modifier, flame: Float = 1f, halo: Boolean = true) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val rgb = flameColor.toArgb() and 0xFFFFFF
    val image by produceState<ImageBitmap?>(null, size.width, rgb) {
        val width = size.width.coerceAtMost(480)
        if (width > 0) value = lamps.get("$width|$rgb") ?: withContext(Dispatchers.Default) { lampImage(width, rgb) }
    }
    Canvas(modifier = modifier.onSizeChanged { size = it }) {
        val centre = Offset(this.size.width / 2f, this.size.height * LampRenderer.FLAME_Y)
        if (halo) {
            val reach = this.size.width * 1.25f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(flameColor.copy(alpha = 0.32f * flame.coerceIn(0f, 1.2f)), Color.Transparent),
                    center = centre, radius = reach
                ),
                radius = reach, center = centre
            )
        }
        image?.let { drawImage(it, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt())) }
    }
}

/** The flame colour that marks everything belonging to the assistant. */
val AssistantFlame = Color(0xFF6FB8FF)

/** The assistant's logo and button: the lantern burning blue. */
@Composable
fun AssistantMark(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Open assistant", onClick = onClick)
            .semantics { contentDescription = "Open assistant" }
    ) {
        RealLamp(flameColor = AssistantFlame, modifier = Modifier.size(28.dp, 42.dp))
    }
}
