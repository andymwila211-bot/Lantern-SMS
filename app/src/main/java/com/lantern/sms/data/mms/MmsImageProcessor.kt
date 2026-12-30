package com.lantern.sms.data.mms

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Memory-safe image downscaler tuned for 2 GB RAM devices (SM-T295).
 * Never decodes full-resolution camera images into heap memory.
 */
object MmsImageProcessor {
    private const val MAX_SEND_EDGE_PX = 960
    private const val MAX_SEND_BYTES = 260_000
    private const val MAX_DISPLAY_EDGE_PX = 720

    fun mediaDir(context: Context): File {
        return File(context.filesDir, "mms_media").apply { mkdirs() }
    }

    fun compressForMmsSend(context: Context, sourceUri: Uri): Pair<ByteArray, String>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        } ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_SEND_EDGE_PX)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        var scaled: Bitmap? = null
        return try {
            val s = scaleDownIfNeeded(decoded, MAX_SEND_EDGE_PX)
            scaled = s
            val baos = ByteArrayOutputStream()
            var quality = 80
            do {
                baos.reset()
                s.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                quality -= 10
            } while (baos.size() > MAX_SEND_BYTES && quality >= 30)
            baos.toByteArray() to "image/jpeg"
        } finally {
            if (scaled != null && scaled !== decoded && !scaled.isRecycled) scaled.recycle()
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun saveDownscaledAttachment(context: Context, bytes: ByteArray, mimeType: String): File {
        val dir = mediaDir(context)
        val ext = when {
            mimeType.contains("png") -> "png"
            mimeType.contains("gif") -> "gif"
            mimeType.contains("jpeg") || mimeType.contains("jpg") -> "jpg"
            else -> "bin"
        }
        val file = File(dir, "mms_${System.currentTimeMillis()}_${bytes.size}.$ext")

        if (mimeType.startsWith("image/") && !mimeType.contains("gif")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DISPLAY_EDGE_PX)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (bmp != null) {
                val jpgFile = if (ext == "jpg") file else File(dir, "mms_${System.currentTimeMillis()}_${bytes.size}.jpg")
                try {
                    FileOutputStream(jpgFile).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    return jpgFile
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }

        FileOutputStream(file).use { it.write(bytes) }
        return file
    }

    fun decodeThumbnail(filePathOrUri: String, maxEdgePx: Int = MAX_DISPLAY_EDGE_PX): Bitmap? {
        return runCatching {
            val file = if (filePathOrUri.startsWith("file://")) {
                File(Uri.parse(filePathOrUri).path.orEmpty())
            } else File(filePathOrUri)
            if (!file.exists()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun computeInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        val largest = maxOf(width, height)
        if (largest <= 0) return 1
        while (largest / sample > maxEdge * 2) {
            sample *= 2
        }
        return sample
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxEdge) return src
        val ratio = maxEdge.toFloat() / largest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}
