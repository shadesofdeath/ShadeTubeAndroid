package com.app.shadetube.localfiles.tags

import com.app.shadetube.localfiles.TagReader
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.Locale

/** A Vorbis comment block (FLAC, Ogg Vorbis, Opus). Comments that aren't edited keep their bytes and their order. */
internal class VorbisComments private constructor(
    private val vendor: ByteArray,
    private val comments: MutableList<ByteArray>,
    /** What follows the comments (Vorbis: the framing bit). */
    val tail: ByteArray,
) {
    private fun keyOf(c: ByteArray): String {
        val eq = c.indexOf('='.code.toByte())
        return if (eq <= 0) "" else String(c, 0, eq, Charsets.ISO_8859_1).uppercase(Locale.ROOT)
    }

    private fun valueOf(c: ByteArray): String = String(c, Charsets.UTF_8).substringAfter('=')

    /** The first of [keys] is the name written; the others are aliases that would contradict it. */
    private fun set(keys: List<String>, values: List<String>) {
        val at = comments.indexOfFirst { keyOf(it) in keys }
        comments.removeAll { keyOf(it) in keys }
        val new = values.filter { it.isNotEmpty() }.map { "${keys[0]}=$it".toByteArray(Charsets.UTF_8) }
        comments.addAll(if (at < 0) comments.size else at, new)
    }

    private fun setNumber(keys: List<String>, number: Int) {
        val old = comments.firstOrNull { keyOf(it) in keys }?.let(::valueOf)
        set(keys, if (number > 0) listOf(numberKeepingTotal(old, number)) else emptyList())
    }

    /** [ownPictures]: pictures live in the comments (Ogg); else (FLAC) they have blocks and only strays are removed. */
    fun edit(edit: TagEdit, ownPictures: Boolean) {
        edit.title?.let { set(listOf("TITLE"), listOf(it)) }
        edit.artists?.let { set(listOf("ARTIST"), it) }
        edit.album?.let { set(listOf("ALBUM"), listOf(it)) }
        edit.albumArtist?.let { set(listOf("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST"), listOf(it)) }
        edit.trackNumber?.let { setNumber(listOf("TRACKNUMBER", "TRACK"), it) }
        edit.discNumber?.let { setNumber(listOf("DISCNUMBER", "DISC"), it) }
        edit.genre?.let { set(listOf("GENRE"), it.split("; ")) }
        edit.year?.let {
            set(listOf("DATE", "YEAR"), listOf(if (it > 0) it.toString() else ""))
            if (it == 0) set(listOf("ORIGINALDATE"), emptyList()) // else the app would show this one
        }
        if (edit.cover == CoverEdit.Keep) return
        comments.removeAll { keyOf(it) == "COVERART" || keyOf(it) == "COVERARTMIME" } // the form before PICTURE blocks
        val types = comments.filter { keyOf(it) == PICTURE }.associateWith { c ->
            runCatching { TagReader.flacPicture(Base64.getDecoder().decode(valueOf(c).trim()))?.first }.getOrNull() ?: -1
        }
        when (val cover = edit.cover) {
            is CoverEdit.Set -> {
                val replaced = frontCoverType(types.values)
                val at = comments.indexOfFirst { types[it] == replaced }
                comments.removeAll { types[it] == replaced }
                if (ownPictures) {
                    val value = Base64.getEncoder().encodeToString(pictureBlock(cover.image))
                    comments.add(if (at < 0) comments.size else at, "$PICTURE=$value".toByteArray(Charsets.US_ASCII))
                }
            }
            else -> comments.removeAll { it in types }
        }
    }

    /** Without [tail]. */
    fun toBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        fun le32(v: Int) { for (s in intArrayOf(0, 8, 16, 24)) out.write(v ushr s) }
        le32(vendor.size)
        out.write(vendor)
        le32(comments.size)
        for (c in comments) { le32(c.size); out.write(c) }
        return out.toByteArray()
    }

    companion object {
        private const val PICTURE = "METADATA_BLOCK_PICTURE"

        fun empty() = VorbisComments(ByteArray(0), ArrayList(), ByteArray(0))

        fun parse(b: ByteArray, from: Int): VorbisComments {
            var i = from
            fun bytes(n: Long): ByteArray {
                if (n < 0 || n > b.size - i) throw DamagedFileException("Vorbis comments")
                return b.copyOfRange(i, i + n.toInt()).also { i += n.toInt() }
            }
            fun le32(): Long = bytes(4).foldRight(0L) { x, acc -> (acc shl 8) or (x.toLong() and 0xFF) }
            val vendor = bytes(le32())
            val count = le32()
            val list = ArrayList<ByteArray>()
            for (k in 0 until count) list += bytes(le32())
            return VorbisComments(vendor, list, b.copyOfRange(i, b.size))
        }

        /** A FLAC PICTURE block (without its header) for a front cover. */
        fun pictureBlock(image: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(image.size + 64)
            fun be32(v: Int) { for (s in intArrayOf(24, 16, 8, 0)) out.write(v ushr s) }
            val mime = mimeOf(image).toByteArray()
            val size = ImageSize.of(image)
            be32(3)
            be32(mime.size); out.write(mime)
            be32(0) // no description
            be32(size?.width ?: 0); be32(size?.height ?: 0); be32(size?.depth ?: 0); be32(0) // 0 = unknown / not indexed
            be32(image.size); out.write(image)
            return out.toByteArray()
        }
    }
}

/** Width, height and bits per pixel from a JPEG's or PNG's header. */
internal class ImageSize(val width: Int, val height: Int, val depth: Int) {
    companion object {
        fun of(b: ByteArray): ImageSize? {
            fun u8(i: Int) = b[i].toInt() and 0xFF
            fun be16(i: Int) = (u8(i) shl 8) or u8(i + 1)
            if (b.size >= 26 && u8(0) == 0x89 && String(b, 12, 4, Charsets.ISO_8859_1) == "IHDR") {
                val channels = when (u8(25)) { 2 -> 3; 4 -> 2; 6 -> 4; else -> 1 }
                return ImageSize((be16(16) shl 16) or be16(18), (be16(20) shl 16) or be16(22), u8(24) * channels)
            }
            if (b.size < 4 || u8(0) != 0xFF || u8(1) != 0xD8) return null
            var i = 2
            while (i + 10 <= b.size && u8(i) == 0xFF) {
                val marker = u8(i + 1)
                // SOF0..15 except DHT (C4), JPG (C8) and DAC (CC).
                if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                    return ImageSize(be16(i + 7), be16(i + 5), u8(i + 4) * u8(i + 9))
                }
                i += if (marker == 0xFF) 1 else 2 + be16(i + 2)
            }
            return null
        }
    }
}
