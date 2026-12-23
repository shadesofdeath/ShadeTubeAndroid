package com.app.shadetube.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How a blurred cover is toned down: [scrim] = alpha of surface0 over it, [glow] = strength of the accent glow (0..1). */
data class BackdropLevels(val scrim: Float, val glow: Float)

/**
 * Keeps text readable on the blurred-cover backdrop of Now Playing. A fixed scrim leaves white covers light behind
 * light grey text, so the scrim gets stronger, and the glow weaker, until the text reaches 4.5:1 on every part of the
 * cover.
 */
object CoverBackdrop {
    const val MIN_CONTRAST = 4.5
    private const val MAX_SCRIM = 0.94f
    private const val MIN_GLOW = 0.2f
    private const val STEPS = 40

    /** Share of the radial glow that reaches the text nearest to its centre (the glow is centred behind the cover). */
    const val GLOW_AT_TEXT = 0.8f

    /** Stand-in for a cover that is not loaded: the worst case of both themes. */
    val UNKNOWN: List<Color> = listOf(Color.Black, Color.White)

    /**
     * The weakest change from [baseScrim] and full glow with [text] at 4.5:1 or better on each of [tones] (the cover's
     * blurred areas; empty = no cover drawn, only the glow counts).
     */
    fun levels(tones: List<Color>, surface: Color, glow: Color, text: Color, baseScrim: Float): BackdropLevels {
        var levels = BackdropLevels(baseScrim, 1f)
        for (i in 0..STEPS) {
            val k = i / STEPS.toFloat()
            levels = BackdropLevels(baseScrim + (MAX_SCRIM - baseScrim) * k, 1f - (1f - MIN_GLOW) * k)
            if (tones.ifEmpty { listOf(surface) }.all { contrastRatio(text, behindText(it, surface, glow, levels)) >= MIN_CONTRAST }) break
        }
        return levels
    }

    /** The colour behind the text for one cover [tone] at [levels]. */
    fun behindText(tone: Color, surface: Color, glow: Color, levels: BackdropLevels): Color {
        val dimmed = surface.copy(alpha = levels.scrim).compositeOver(tone)
        return glow.copy(alpha = glow.alpha * levels.glow * GLOW_AT_TEXT).compositeOver(dimmed)
    }

    // ---- cover sampling
    private const val SAMPLE_PX = 64
    private const val GRID = 8
    private val cache = LruCache<String, List<Color>>(32)

    fun cachedTones(url: String): List<Color>? = cache.get(url)

    /** Average colours of an 8×8 grid of the cover at [url] (about what the blur leaves of it); null when it fails to load. */
    suspend fun tones(context: Context, url: String): List<Color>? {
        cache.get(url)?.let { return it }
        val bitmap = try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(SAMPLE_PX)
                .precision(Precision.INEXACT)
                .allowHardware(false) // the pixels are read below
                .build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null
        val out = withContext(Dispatchers.Default) { grid(bitmap) }
        if (out.isNotEmpty()) cache.put(url, out)
        return out.ifEmpty { null }
    }

    private fun grid(bitmap: Bitmap): List<Color> {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return emptyList()
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        return average(px, w, h, GRID)
    }

    /** Averages [px] (ARGB, row by row) in a [grid]×[grid] raster; smaller images get fewer cells. */
    internal fun average(px: IntArray, w: Int, h: Int, grid: Int): List<Color> {
        val cols = minOf(grid, w)
        val rows = minOf(grid, h)
        val out = ArrayList<Color>(cols * rows)
        for (row in 0 until rows) for (col in 0 until cols) {
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0
            for (y in row * h / rows until (row + 1) * h / rows) for (x in col * w / cols until (col + 1) * w / cols) {
                val c = px[y * w + x]
                r += c shr 16 and 0xFF
                g += c shr 8 and 0xFF
                b += c and 0xFF
                n++
            }
            out += Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        }
        return out
    }
}
