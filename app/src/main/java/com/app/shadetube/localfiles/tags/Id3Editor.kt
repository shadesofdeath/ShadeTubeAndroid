package com.app.shadetube.localfiles.tags

import com.app.shadetube.downloads.Mp4Tags
import com.app.shadetube.localfiles.TagReader
import java.io.ByteArrayOutputStream

/**
 * Edits an ID3v2 tag frame by frame. The tag keeps its version (2.2, 2.3 or 2.4) and every frame that isn't edited is
 * written back byte for byte: lyrics, ReplayGain, ratings, comments, other apps' private data. A file without a tag
 * gets a 2.3 one, which every player reads.
 */
internal object Id3Editor {
    private class Frame(val id: String, val flags: Int, val body: ByteArray)

    /** [tag] = the whole old tag, header included (empty = none). Returns the new one, empty when nothing is left in it. */
    fun edit(tag: ByteArray, edit: TagEdit): ByteArray {
        val version = if (tag.isEmpty()) 3 else tag[3].toInt()
        val frames = if (tag.isEmpty()) ArrayList() else parse(tag)
        val v22 = version == 2
        fun id(long: String, short: String) = if (v22) short else long

        edit.title?.let { setText(frames, version, id("TIT2", "TT2"), listOf(it)) }
        edit.artists?.let { setText(frames, version, id("TPE1", "TP1"), it) }
        edit.album?.let { setText(frames, version, id("TALB", "TAL"), listOf(it)) }
        edit.albumArtist?.let { setText(frames, version, id("TPE2", "TP2"), listOf(it)) }
        edit.trackNumber?.let { setNumber(frames, version, id("TRCK", "TRK"), it) }
        edit.discNumber?.let { setNumber(frames, version, id("TPOS", "TPA"), it) }
        edit.year?.let { setYear(frames, version, it) }
        edit.genre?.let { g ->
            val values = if (g.isEmpty()) emptyList() else g.split("; ")
            setText(frames, version, id("TCON", "TCO"), if (version == 4) values else values.take(1).map(Genres::toId3) + values.drop(1))
        }
        editCover(frames, version, edit.cover)
        return build(version, frames)
    }

    // ---- reading --------------------------------------------------------------------------------------------------
    private fun parse(tag: ByteArray): MutableList<Frame> {
        val version = tag[3].toInt()
        val flags = tag[5].toInt() and 0xFF
        if (version !in 2..4) throw UnsupportedTagsException("ID3v2.$version")
        if (version == 2 && (flags and 0x40) != 0) throw UnsupportedTagsException("compressed ID3v2.2 tag")
        val end = 10 + TagReader.syncsafe(tag, 6).toInt()
        if (end > tag.size) throw DamagedFileException("ID3 tag longer than the file")
        var body = tag.copyOfRange(10, end)
        // Up to 2.3 the whole tag is unsynchronised; in 2.4 every frame on its own, and its size counts the extra bytes.
        val unsync = (flags and 0x80) != 0
        if (unsync && version < 4) body = TagReader.deunsync(body)
        var from = 0
        if ((flags and 0x40) != 0) { // the extended header (CRC, restrictions) no longer holds: dropped
            if (body.size < 4) throw DamagedFileException("ID3 extended header")
            val n = if (version == 4) TagReader.syncsafe(body, 0) else 4 + be(body, 0, 4)
            if (n > body.size) throw DamagedFileException("ID3 extended header")
            from = n.toInt()
        }
        val frames = walk(body, from, version, syncsafe = version == 4)
            // Some taggers (old iTunes) wrote plain sizes into 2.4 tags.
            ?: (if (version == 4) walk(body, from, version, syncsafe = false) else null)
            ?: throw DamagedFileException("ID3 frames")
        if (unsync && version == 4) for (i in frames.indices) frames[i] = Frame(frames[i].id, frames[i].flags or 0x02, frames[i].body)
        return frames
    }

    /** The frames up to the padding; null when they don't add up. Frames of size 0 say nothing and are dropped. */
    private fun walk(b: ByteArray, from: Int, version: Int, syncsafe: Boolean): MutableList<Frame>? {
        val idLen = if (version == 2) 3 else 4
        val head = if (version == 2) 6 else 10
        val out = ArrayList<Frame>()
        var pos = from
        while (pos + head <= b.size && b[pos].toInt() != 0) {
            for (k in 0 until idLen) {
                val c = (b[pos + k].toInt() and 0xFF).toChar()
                val short = version != 2 && k == 3 && (c == ' ' || c == '\u0000') // a 2.2 id in a later tag (iTunes)
                if (c !in 'A'..'Z' && c !in '0'..'9' && !short) return null
            }
            val size = when {
                version == 2 -> be(b, pos + 3, 3)
                syncsafe -> {
                    if ((4..7).any { b[pos + it] < 0 }) return null
                    TagReader.syncsafe(b, pos + 4)
                }
                else -> be(b, pos + 4, 4)
            }
            if (size > b.size - pos - head) return null
            val flags = if (version == 2) 0 else be(b, pos + 8, 2).toInt()
            val start = pos + head
            if (size > 0) out += Frame(String(b, pos, idLen, Charsets.ISO_8859_1), flags, b.copyOfRange(start, start + size.toInt()))
            pos = start + size.toInt()
        }
        return out
    }

    private fun be(b: ByteArray, at: Int, n: Int): Long {
        var v = 0L
        for (i in 0 until n) v = (v shl 8) or (b[at + i].toLong() and 0xFF)
        return v
    }

    /** A frame's content without what its flags add; null when it is compressed or encrypted. */
    private fun content(f: Frame, version: Int): ByteArray? {
        var d = f.body
        if (version == 3) {
            if ((f.flags and 0xC0) != 0) return null
            if ((f.flags and 0x20) != 0) d = d.drop(1).toByteArray()
        } else if (version == 4) {
            if ((f.flags and 0x0C) != 0) return null
            if ((f.flags and 0x40) != 0) d = d.drop(1).toByteArray()
            if ((f.flags and 0x02) != 0) d = TagReader.deunsync(d)
            if ((f.flags and 0x01) != 0) d = d.drop(4).toByteArray()
        }
        return d
    }

    // ---- changing -------------------------------------------------------------------------------------------------
    /** Puts [new] where the first frame that [matches] was (at the end when there is none) and removes the others. */
    private fun replace(frames: MutableList<Frame>, new: Frame?, matches: (Frame) -> Boolean) {
        val at = frames.indexOfFirst(matches)
        frames.removeAll(matches)
        if (new != null) frames.add(if (at < 0) frames.size else at, new)
    }

    private fun setText(frames: MutableList<Frame>, version: Int, id: String, values: List<String>) {
        val v = values.filter { it.isNotEmpty() }
        val new = if (v.isEmpty()) null else Frame(id, 0, textBody(version, v))
        replace(frames, new) { it.id == id }
    }

    private fun textBody(version: Int, values: List<String>): ByteArray {
        val d = ByteArrayOutputStream()
        if (version == 4) { // UTF-8, several values separated by NUL
            d.write(3)
            d.write(values.joinToString("\u0000").toByteArray(Charsets.UTF_8))
        } else { // UTF-16 with a byte order mark
            d.write(byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()))
            d.write(values.joinToString("; ").toByteArray(Charsets.UTF_16LE))
        }
        return d.toByteArray()
    }

    private fun setNumber(frames: MutableList<Frame>, version: Int, id: String, number: Int) {
        val old = frames.firstOrNull { it.id == id }?.let { content(it, version) }?.let { TagReader.textValues(it).firstOrNull() }
        setText(frames, version, id, if (number > 0) listOf(numberKeepingTotal(old, number)) else emptyList())
    }

    private fun setYear(frames: MutableList<Frame>, version: Int, year: Int) {
        val ids = if (version == 2) listOf("TYE") else listOf("TYER", "TDRC")
        val new = if (year > 0) Frame(if (version == 4) "TDRC" else ids[0], 0, textBody(version, listOf(year.toString()))) else null
        replace(frames, new) { it.id in ids }
        // Day and time belonged to the old date.
        frames.removeAll { it.id in setOf("TDAT", "TIME", "TDA", "TIM") }
        // Without a year the app shows the original release's.
        if (year == 0) frames.removeAll { it.id in setOf("TDOR", "TORY") }
    }

    private fun editCover(frames: MutableList<Frame>, version: Int, cover: CoverEdit) {
        val id = if (version == 2) "PIC" else "APIC"
        when (cover) {
            CoverEdit.Keep -> {}
            CoverEdit.Remove -> frames.removeAll { it.id == id }
            is CoverEdit.Set -> {
                val types = frames.filter { it.id == id }.associateWith { f ->
                    content(f, version)?.let { TagReader.pictureFrame(it, version == 2)?.first } ?: -1
                }
                val replaced = frontCoverType(types.values)
                replace(frames, Frame(id, 0, pictureBody(version, cover.image))) { types[it] == replaced }
            }
        }
    }

    private fun pictureBody(version: Int, image: ByteArray): ByteArray {
        val png = Mp4Tags.imageType(image) == 14
        val d = ByteArrayOutputStream(image.size + 32)
        d.write(0) // ISO-8859-1 (the description is empty)
        if (version == 2) d.write((if (png) "PNG" else "JPG").toByteArray())
        else { d.write(mimeOf(image).toByteArray()); d.write(0) }
        d.write(3) // front cover
        d.write(0) // no description
        d.write(image)
        return d.toByteArray()
    }

    // ---- writing --------------------------------------------------------------------------------------------------
    private fun build(version: Int, frames: List<Frame>): ByteArray {
        if (frames.isEmpty()) return ByteArray(0)
        val body = ByteArrayOutputStream()
        for (f in frames) {
            body.write(f.id.toByteArray(Charsets.ISO_8859_1))
            val n = f.body.size
            when (version) {
                2 -> { if (n >= 1 shl 24) throw UnsupportedTagsException("frame too large"); for (s in intArrayOf(16, 8, 0)) body.write(n ushr s) }
                4 -> for (s in intArrayOf(21, 14, 7, 0)) body.write((n ushr s) and 0x7F)
                else -> for (s in intArrayOf(24, 16, 8, 0)) body.write(n ushr s)
            }
            if (version != 2) { body.write(f.flags ushr 8); body.write(f.flags) }
            body.write(f.body)
        }
        val n = body.size()
        if (n >= 1 shl 28) throw UnsupportedTagsException("ID3 tag too large")
        val out = ByteArrayOutputStream(n + 10)
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), version.toByte(), 0, 0))
        for (s in intArrayOf(21, 14, 7, 0)) out.write((n ushr s) and 0x7F)
        body.writeTo(out)
        return out.toByteArray()
    }

    // ---- ID3v1 ----------------------------------------------------------------------------------------------------
    /** The 128 bytes at the end of old MP3s, kept in step with the real tag. What Latin letters can't write is left out. */
    fun editV1(old: ByteArray, edit: TagEdit): ByteArray {
        val b = old.copyOf()
        fun put(at: Int, len: Int, s: String) {
            val v = if (Charsets.ISO_8859_1.newEncoder().canEncode(s)) s.toByteArray(Charsets.ISO_8859_1) else ByteArray(0)
            for (i in 0 until len) b[at + i] = v.getOrElse(i) { 0 }
        }
        edit.title?.let { put(3, 30, it) }
        edit.artists?.let { put(33, 30, it.joinToString("; ")) }
        edit.album?.let { put(63, 30, it) }
        edit.year?.let { put(93, 4, if (it > 0) it.toString() else "") }
        // The last two bytes of the comment hold the track (v1.1) when the first of them is 0.
        val hasTrack = b[125].toInt() == 0 && b[126].toInt() != 0
        edit.trackNumber?.let { if (hasTrack || b[125].toInt() == 0) b[126] = (if (it in 1..255) it else 0).toByte() }
        edit.genre?.let { b[127] = Genres.number(it.substringBefore("; ")).toByte() }
        return b
    }
}

internal fun mimeOf(image: ByteArray): String = if (Mp4Tags.imageType(image) == 14) "image/png" else "image/jpeg"

/** The picture type a new front cover replaces: 3 (front), else 0 ("other": many taggers' only picture), else none. */
internal fun frontCoverType(types: Collection<Int>): Int = if (3 in types) 3 else if (0 in types) 0 else Int.MIN_VALUE
