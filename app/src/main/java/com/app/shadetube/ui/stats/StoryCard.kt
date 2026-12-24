package com.app.shadetube.ui.stats

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.app.shadetube.R
import com.app.shadetube.ui.components.LOGO_DOT_RATIO
import com.app.shadetube.ui.components.LOGO_RING_RATIO
import com.app.shadetube.ui.components.LOGO_SHADE_ALPHA
import java.io.File

/** What the 9:16 "Yıl özeti" story shows (texts already localized). */
data class StoryData(
    val year: Int,
    val overline: String,
    val minutes: String,
    val minutesLabel: String,
    val countsLine: String,
    val topSongsTitle: String,
    val topSongs: List<Pair<String, String>>,
    val topArtistTitle: String,
    val topArtist: String,
    val footer: String,
)

/**
 * Renders the shareable story card (SCREENS 20: surface0 background, accent glow, brand mark, displayLarge
 * numbers, top 5 list) to a 1080×1920 bitmap with the app's fonts (variable TTFs, weight set per paint).
 */
object StoryCard {
    const val WIDTH = 1080
    const val HEIGHT = 1920

    internal const val SURFACE0 = 0xFF0B0C10.toInt()
    internal const val TEXT1 = 0xFFF3F1EA.toInt()
    internal const val TEXT2 = 0xFFA6AAB6.toInt()
    internal const val TEXT3 = 0xFF6E7382.toInt()

    internal fun font(context: Context, res: Int): Typeface = runCatching { ResourcesCompat.getFont(context, res) }.getOrNull() ?: Typeface.DEFAULT

    internal fun paint(tf: Typeface, sizePx: Float, color: Int, weight: Int, extra: String = ""): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = sizePx
            this.color = color
            setFontVariationSettings("'wght' $weight" + if (extra.isNotEmpty()) ", $extra" else "")
        }

    fun render(context: Context, d: StoryData, accent: Int): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val brico = font(context, R.font.bricolage_grotesque)
        val sans = font(context, R.font.instrument_sans)
        val mono = font(context, R.font.jetbrains_mono)
        c.drawColor(SURFACE0)
        // Accent glow (accent @35 % -> transparent).
        val glow = (accent and 0x00FFFFFF) or (0x59 shl 24)
        val g = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(WIDTH * 0.62f, 700f, 900f, glow, accent and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), g)

        val left = 96f
        val right = WIDTH - 96f
        drawBrand(c, brico, left, 120f, 96f, accent)

        // Overline + year.
        var y = 470f
        val over = paint(mono, 34f, accent, 600).apply { letterSpacing = 0.12f }
        c.drawText(d.overline.uppercase(), left, y, over)
        y += 210f
        c.drawText(d.year.toString(), left - 8f, y, paint(brico, 230f, TEXT1, 800, "'opsz' 96").apply { letterSpacing = -0.03f })

        // Minutes.
        y += 200f
        c.drawText(d.minutes, left, y, paint(mono, 150f, accent, 700).apply { letterSpacing = -0.04f })
        y += 70f
        c.drawText(d.minutesLabel, left, y, paint(sans, 46f, TEXT2, 500))
        y += 64f
        c.drawText(TextUtils.ellipsize(d.countsLine, paint(mono, 36f, TEXT2, 500), right - left, TextUtils.TruncateAt.END).toString(), left, y, paint(mono, 36f, TEXT2, 500))

        // Top 5 songs.
        y += 130f
        c.drawText(d.topSongsTitle, left, y, paint(brico, 56f, TEXT1, 700, "'opsz' 56"))
        y += 30f
        val num = paint(mono, 44f, accent, 600)
        val titleP = paint(sans, 46f, TEXT1, 600)
        val artistP = paint(sans, 34f, TEXT2, 400)
        val textLeft = left + 90f
        for ((i, s) in d.topSongs.take(5).withIndex()) {
            y += 100f
            c.drawText("%02d".format(i + 1), left, y, num)
            c.drawText(TextUtils.ellipsize(s.first, titleP, right - textLeft, TextUtils.TruncateAt.END).toString(), textLeft, y - 8f, titleP)
            c.drawText(TextUtils.ellipsize(s.second, artistP, right - textLeft, TextUtils.TruncateAt.END).toString(), textLeft, y + 38f, artistP)
        }

        // Artist of the year.
        if (d.topArtist.isNotEmpty()) {
            y += 150f
            c.drawText(d.topArtistTitle.uppercase(), left, y, over)
            y += 80f
            val ap = paint(brico, 72f, TEXT1, 800, "'opsz' 72")
            c.drawText(TextUtils.ellipsize(d.topArtist, ap, right - left, TextUtils.TruncateAt.END).toString(), left, y, ap)
        }

        // Footer.
        c.drawText(d.footer, left, HEIGHT - 96f, paint(mono, 30f, TEXT3, 500).apply { letterSpacing = 0.1f })
        return bmp
    }

    /**
     * Brand mark (ui/components drawLogoMark: disc − ring hole, center dot, right half shaded) in a [box] px square at
     * ([left], [top]), with the "ShadeTube" wordmark to its right.
     */
    internal fun drawBrand(c: Canvas, brico: Typeface, left: Float, top: Float, box: Float, accent: Int) {
        val k = box / 64f
        val mx = left + 32 * k
        val my = top + 32 * k
        val mr = 30 * k
        val mark = Path().apply { addCircle(mx, my, mr, Path.Direction.CW) }
        mark.op(Path().apply { addCircle(mx, my, mr * LOGO_RING_RATIO, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        val h = c.height.toFloat()
        c.save(); c.clipRect(0f, 0f, mx, h); c.drawPath(mark, markPaint); c.restore()
        c.save(); c.clipRect(mx, 0f, c.width.toFloat(), h)
        c.drawPath(mark, Paint(markPaint).apply { alpha = (255 * LOGO_SHADE_ALPHA).toInt() }); c.restore()
        c.drawCircle(mx, my, mr * LOGO_DOT_RATIO, markPaint)
        val size = box * 2f / 3f
        val shade = paint(brico, size, TEXT1, 800, "'opsz' 64")
        val tube = paint(brico, size, TEXT2, 400, "'opsz' 64")
        val wordY = top + 48 * k + 22f * box / 96f
        val wordX = left + box * 1.25f
        c.drawText("Shade", wordX, wordY, shade)
        c.drawText("Tube", wordX + shade.measureText("Shade"), wordY, tube)
    }

    /**
     * Writes [bmp] as a PNG named `ShadeTube-[name].png` into `cacheDir/shared` (older shared images there are removed)
     * and returns its FileProvider content Uri (`${applicationId}.fileprovider`, res/xml/file_paths.xml); null on
     * failure. Nothing is written to the gallery. Call off the main thread.
     */
    fun saveForSharing(context: Context, bmp: Bitmap, name: String): Uri? = runCatching {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("ShadeTube-") && f.name.endsWith(".png") }?.forEach { it.delete() }
        val file = File(dir, "ShadeTube-$name.png")
        file.outputStream().use { if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) error("compress failed") }
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    }.getOrNull()

    /** ACTION_SEND chooser for the saved image (main thread). */
    fun share(context: Context, uri: Uri, chooserTitle: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri) // grants the chooser preview read access too
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(send, chooserTitle))
            true
        }.getOrDefault(false)
    }
}
