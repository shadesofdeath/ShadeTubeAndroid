package com.app.shadetube.ui.theme

import kotlin.math.abs
import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Desktop-style dominant chromatic colour for player backgrounds.
 * Covers are decoded small (112 px, software bitmap) through Coil's singleton loader (so its memory/disk caches are
 * shared with the artwork on screen), off the main thread; results are memoized per URL in an LRU cache.
 */
object ArtworkAccent {
    private const val SAMPLE_PX = 112
    private const val NONE = 0 // cache marker for "cover has no usable swatch"

    private val cache = LruCache<String, Int>(128)

    /** Cached result without loading: null = not cached, Color.Unspecified = cached "no accent". */
    fun cached(url: String): Color? = cache.get(url)?.let { if (it == NONE) Color.Unspecified else Color(it) }

    /** Loads [url] and extracts its accent; null when the cover fails to load or has no qualifying swatch. Main-safe. */
    suspend fun extract(context: Context, url: String): Color? {
        cache.get(url)?.let { return if (it == NONE) null else Color(it) }
        val bitmap = try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(SAMPLE_PX)
                .precision(Precision.INEXACT)
                .allowHardware(false)
                .build()
            val result = SingletonImageLoader.get(context).execute(request)
            (result as? SuccessResult)?.image?.toBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null
        val argb = withContext(Dispatchers.Default) { pick(bitmap) }
        cache.put(url, argb ?: NONE)
        return argb?.let { Color(it) }
    }

    fun pick(bitmap: Bitmap): Int? {
        val bins = arrayOfNulls<IntArray>(4096)
        val w = minOf(bitmap.width, 48)
        val h = minOf(bitmap.height, 48)
        for (y in 0 until h) for (x in 0 until w) {
            val pixel = bitmap.getPixel(x * bitmap.width / w, y * bitmap.height / h)
            if ((pixel ushr 24) < 128) continue
            val r = pixel shr 16 and 255
            val g = pixel shr 8 and 255
            val b = pixel and 255
            val key = (r shr 4) * 256 + (g shr 4) * 16 + (b shr 4)
            val bin = bins[key] ?: IntArray(4).also { bins[key] = it }
            bin[0]++
            bin[1] += r
            bin[2] += g
            bin[3] += b
        }
        val hsl = FloatArray(3)
        var best = 0f
        var color: Int? = null
        for (bin in bins) {
            if (bin == null) continue
            val n = bin[0]
            ColorUtils.RGBToHSL(bin[1] / n, bin[2] / n, bin[3] / n, hsl)
            val score = n * hsl[1] * hsl[1]
            if (score <= best || hsl[2] !in .12f.. .92f || hsl[1] < .12f) continue
            best = score
            hsl[1] = maxOf(.55f, hsl[1])
            hsl[2] = hsl[2].coerceIn(.55f, .8f)
            color = ColorUtils.HSLToColor(hsl)
        }
        return color
    }

    fun clear() = cache.evictAll()
}

/**
 * The raw accent of the cover at [url] for [ShadeTubeTheme]'s `artworkAccent`. Keeps the previous color while a new
 * cover loads (so the accent glides from one track to the next instead of flashing the neutral fallback); null when
 * [url] is null/empty or the cover has no usable color.
 *
 * ```
 * val accent by rememberArtworkAccent(nowPlaying?.coverUrl)
 * ShadeTubeTheme(artworkAccent = accent) { AppRoot() }
 * ```
 */
@Composable
fun rememberArtworkAccent(url: String?): State<Color?> {
    val context = LocalContext.current.applicationContext
    val state: MutableState<Color?> = remember {
        mutableStateOf(url?.let { ArtworkAccent.cached(it) }?.takeIf { it != Color.Unspecified })
    }
    LaunchedEffect(url) {
        state.value = if (url.isNullOrEmpty()) null else ArtworkAccent.extract(context, url)
    }
    return state
}
