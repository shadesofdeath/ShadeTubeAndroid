package com.app.shadetube.localfiles.tags

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import com.app.shadetube.core.Log
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Pictures for the tag editor. Blocking. [ImageDecoder] turns photos the right way up. */
object CoverImage {
    private const val MAX_SIDE = 1200
    private const val TARGET_BYTES = 500 * 1024

    /** A picked image as a cover: JPEG, at most 1200 px a side and about 500 KB. null = not a readable image. */
    fun prepare(context: Context, uri: Uri): ByteArray? = runCatching {
        jpeg(decode(ImageDecoder.createSource(context.contentResolver, uri), MAX_SIDE))
    }.onFailure { Log.w("tags", "image not usable: ${it.message}") }.getOrNull()

    /** An embedded picture for the screen. */
    fun preview(bytes: ByteArray, maxSide: Int = 600): Bitmap? =
        runCatching { decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), maxSide) }.getOrNull()

    private fun decode(source: ImageDecoder.Source, maxSide: Int): Bitmap = ImageDecoder.decodeBitmap(source) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = maxSide.toFloat() / maxOf(info.size.width, info.size.height)
        if (scale < 1) d.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
    }

    private fun jpeg(image: Bitmap): ByteArray {
        // JPEG has no transparency: white instead of black behind a logo.
        val opaque = if (!image.hasAlpha()) image else Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(image, 0f, 0f, null) }
        }
        var out = ByteArray(0)
        for (quality in intArrayOf(92, 85, 75, 65)) {
            out = ByteArrayOutputStream().also { check(opaque.compress(Bitmap.CompressFormat.JPEG, quality, it)) }.toByteArray()
            if (out.size <= TARGET_BYTES) break
        }
        return out
    }
}
