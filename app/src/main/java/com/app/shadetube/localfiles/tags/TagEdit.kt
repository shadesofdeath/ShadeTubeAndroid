package com.app.shadetube.localfiles.tags

import com.app.shadetube.downloads.Mp4Tags
import com.app.shadetube.localfiles.LocalTags
import com.app.shadetube.localfiles.TagReader
import java.io.IOException

/** The file can't be edited: its format has no tags we write, or it uses a variant we don't know. */
class UnsupportedTagsException(message: String) : IOException(message)

/** The file isn't built as its format demands. Nothing is written: guessing could lose what we failed to read. */
class DamagedFileException(message: String) : IOException(message)

sealed interface CoverEdit {
    data object Keep : CoverEdit
    /** Removes every embedded picture, so that none is left to be shown as the cover. */
    data object Remove : CoverEdit
    /** Replaces the front cover (JPEG or PNG); a back cover or booklet stays. */
    class Set(val image: ByteArray) : CoverEdit
}

/** What to change in a file's tags. null = leave it alone; empty / 0 = remove it. */
data class TagEdit(
    val title: String? = null,
    val artists: List<String>? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val discNumber: Int? = null,
    val trackNumber: Int? = null,
    val year: Int? = null,
    val cover: CoverEdit = CoverEdit.Keep,
) {
    val isEmpty: Boolean get() = this == TagEdit()

    /** The values as the formats can hold them and [TagReader] reads them back. Throws on a cover that is no image. */
    fun normalized(): TagEdit {
        (cover as? CoverEdit.Set)?.let {
            if (Mp4Tags.imageType(it.image) == 0) throw UnsupportedTagsException("the cover is neither JPEG nor PNG")
            if (it.image.size > MAX_COVER_BYTES) throw UnsupportedTagsException("the cover is too large")
        }
        return copy(
            title = title?.let(::line),
            artists = artists?.let { a -> TagReader.splitValues(a.map(::line)) },
            albumArtist = albumArtist?.let(::line),
            album = album?.let(::line),
            genre = genre?.let { g -> TagReader.splitValues(listOf(line(g))).map(Genres::plain).distinct().joinToString("; ") },
            discNumber = discNumber?.coerceIn(0, 999),
            trackNumber = trackNumber?.coerceIn(0, 9999),
            year = year?.let { if (it in 1000..9999) it else 0 },
        )
    }

    /** [before] with this edit: what the file must say afterwards. */
    fun applyTo(before: LocalTags): LocalTags = before.copy(
        title = title ?: before.title,
        artists = artists ?: before.artists,
        albumArtist = albumArtist ?: before.albumArtist,
        album = album ?: before.album,
        genre = genre ?: before.genre,
        discNumber = discNumber ?: before.discNumber,
        trackNumber = trackNumber ?: before.trackNumber,
        year = year ?: before.year,
        picture = when (cover) {
            CoverEdit.Keep -> before.picture
            CoverEdit.Remove -> null
            is CoverEdit.Set -> cover.image
        },
    )

    companion object {
        /** Fits every format, the base64 of an Ogg comment included. */
        const val MAX_COVER_BYTES = 8 shl 20

        /** One line without control characters. */
        private fun line(s: String): String = s.map { if (it < ' ' || it == '\u007F') ' ' else it }.joinToString("").trim()
    }
}

/** "3" in place of "2/12" -> "3/12": the total stays. */
internal fun numberKeepingTotal(old: String?, number: Int): String {
    val total = old?.substringAfter('/', "")?.trim().orEmpty()
    return if (total.isNotEmpty() && total.all { it in '0'..'9' }) "$number/$total" else number.toString()
}
