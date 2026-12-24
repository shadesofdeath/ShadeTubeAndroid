package com.app.shadetube.ui.nowplaying

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.app.shadetube.R
import com.app.shadetube.ui.stats.StoryCard
import kotlinx.coroutines.CancellationException

/** What a lyrics share card shows. [roman]: per line, its romanized reading or null (same size as [lines]). */
data class LyricsCardData(
    val lines: List<String>,
    val roman: List<String?>,
    val title: String,
    val artist: String,
)

/**
 * Renders picked lyric lines as a 1080×1350 (4:5) share image: the artwork accent fading into surface0, the cover and
 * track at the top, the lines in large Bricolage (shrunk until they fit) with an accent rule beside them, romanized
 * readings under their lines, the brand mark at the bottom.
 */
object LyricsCard {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    const val MAX_LINES = 6

    private const val MARGIN = 88f
    private const val COVER = 168f
    private const val COVER_PX = 336

    /** Loads the cover for the card (software bitmap); null when there is none or it fails. Main-safe. */
    suspend fun loadCover(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return try {
            val request = ImageRequest.Builder(context).data(url).size(COVER_PX).allowHardware(false).build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun render(context: Context, d: LyricsCardData, accent: Int, cover: Bitmap?): Bitmap {
        val bmp = createBitmap(WIDTH, HEIGHT)
        val c = Canvas(bmp)
        val brico = StoryCard.font(context, R.font.bricolage_grotesque)
        val sans = StoryCard.font(context, R.font.instrument_sans)
        val w = WIDTH.toFloat()
        val h = HEIGHT.toFloat()

        // Background: accent-tinted top fading to surface0, plus a soft accent glow.
        val top = ColorUtils.blendARGB(StoryCard.SURFACE0, accent or 0xFF000000.toInt(), 0.38f)
        c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, w * 0.35f, h, top, StoryCard.SURFACE0, Shader.TileMode.CLAMP) })
        val glow = (accent and 0x00FFFFFF) or (0x40 shl 24)
        c.drawRect(0f, 0f, w, h, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(w * 0.85f, h * 0.12f, 760f, glow, accent and 0x00FFFFFF, Shader.TileMode.CLAMP)
        })

        val left = MARGIN
        val right = w - MARGIN

        // Header: cover + title / artist.
        val headerTop = 96f
        var textLeft = left
        if (cover != null) {
            val dst = RectF(left, headerTop, left + COVER, headerTop + COVER)
            val side = minOf(cover.width, cover.height)
            val src = Rect((cover.width - side) / 2, (cover.height - side) / 2, (cover.width + side) / 2, (cover.height + side) / 2)
            c.withClip(Path().apply { addRoundRect(dst, 24f, 24f, Path.Direction.CW) }) {
                drawBitmap(cover, src, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
            textLeft = left + COVER + 36f
        }
        val titleP = StoryCard.paint(sans, 46f, StoryCard.TEXT1, 650)
        val artistP = StoryCard.paint(sans, 36f, StoryCard.TEXT2, 450)
        val mid = headerTop + COVER / 2
        c.drawText(TextUtils.ellipsize(d.title, titleP, right - textLeft, TextUtils.TruncateAt.END).toString(), textLeft, mid - 8f, titleP)
        c.drawText(TextUtils.ellipsize(d.artist, artistP, right - textLeft, TextUtils.TruncateAt.END).toString(), textLeft, mid + 44f, artistP)

        // Lyrics block, vertically centered between the header and the footer.
        val areaTop = headerTop + COVER + 96f
        val areaBottom = h - 200f
        val ruleW = 10f
        val textX = left + ruleW + 40f
        val width = (right - textX).toInt()
        val layout = fitLyrics(d, brico, width, (areaBottom - areaTop).toInt())
        val blockTop = areaTop + ((areaBottom - areaTop) - layout.height) / 2f
        c.drawRoundRect(RectF(left, blockTop + 8f, left + ruleW, blockTop + layout.height - 8f), ruleW / 2, ruleW / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent or 0xFF000000.toInt() })
        c.withTranslation(textX, blockTop) { layout.draw(this) }

        StoryCard.drawBrand(c, brico, left, h - 96f - 64f, 64f, accent or 0xFF000000.toInt())
        return bmp
    }

    /** The largest lyrics layout (84 px down to 36 px) that fits [maxHeight]; the smallest one otherwise. */
    private fun fitLyrics(d: LyricsCardData, brico: android.graphics.Typeface, width: Int, maxHeight: Int): StaticLayout {
        var size = 84f
        while (true) {
            val l = lyricsLayout(d, brico, size, width)
            if (l.height <= maxHeight || size <= 36f) return l
            size -= 4f
        }
    }

    private fun lyricsLayout(d: LyricsCardData, brico: android.graphics.Typeface, size: Float, width: Int): StaticLayout {
        val paint = StoryCard.paint(brico, size, StoryCard.TEXT1, 750, "'opsz' 72")
        val text = SpannableStringBuilder()
        for ((i, line) in d.lines.withIndex()) {
            if (i > 0) text.append('\n')
            text.append(line)
            val roman = d.roman.getOrNull(i)
            if (!roman.isNullOrBlank()) {
                text.append('\n')
                val start = text.length
                text.append(roman)
                text.setSpan(AbsoluteSizeSpan((size * 0.5f).toInt()), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(ForegroundColorSpan(StoryCard.TEXT2), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.1f)
            .setIncludePad(false)
            .build()
    }
}
