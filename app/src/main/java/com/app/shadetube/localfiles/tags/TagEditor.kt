package com.app.shadetube.localfiles.tags

import com.app.shadetube.downloads.Mp4Tags
import com.app.shadetube.localfiles.ChannelSource
import com.app.shadetube.localfiles.LocalTags
import com.app.shadetube.localfiles.TagReader
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/** The new file doesn't hold what it should. It is thrown away. */
class TagCheckException(message: String) : IOException(message)

/**
 * Writes a copy of an audio file with other tags: MP3 (ID3v2, ID3v1), M4A, FLAC, Ogg Vorbis and Opus, told apart by
 * their content. Only the edited fields change; the copy is read back before it is returned, and its sound must be the
 * original's, byte for byte. [SafeFileWriter] then puts it in the original's place. Blocking.
 */
object TagEditor {
    enum class Format { Mp3, Mp4, Flac, Ogg }

    private class Layout(val format: Format, /** Length of the ID3v2 tag in front (0 = none). */ val id3: Long)

    /** null = tags of this file can't be edited (WAV, raw AAC, something else). */
    fun formatOf(file: File): Format? = RandomAccessFile(file, "r").use { formatOf(ChannelSource(it.channel)) }

    fun formatOf(src: ChannelSource): Format? = layout(src)?.format

    private fun layout(src: ChannelSource): Layout? {
        val id3 = TagReader.id3Size(src)
        if (id3 > src.size) throw DamagedFileException("ID3 tag longer than the file")
        val m = src.read(id3, 12)
        fun at(i: Int, s: String) = m.size >= i + s.length && String(m, i, s.length, Charsets.ISO_8859_1) == s
        return when {
            at(0, "fLaC") -> Layout(Format.Flac, id3)
            at(0, "OggS") -> Layout(Format.Ogg, id3)
            id3 == 0L && at(4, "ftyp") -> Layout(Format.Mp4, 0)
            at(0, "RIFF") -> null
            // ADTS (raw AAC) has the sync bits of an MPEG frame, with layer 0.
            m.size >= 2 && m[0] == 0xFF.toByte() && (m[1].toInt() and 0xF6) == 0xF0 -> null
            TagReader.mp3Duration(src, id3) != null -> Layout(Format.Mp3, id3)
            else -> null
        }
    }

    /**
     * Writes [source] with [edit] to [out] and returns the new tags. Throws [UnsupportedTagsException],
     * [DamagedFileException] or [TagCheckException]; [source] is only read.
     */
    fun write(source: File, out: File, edit: TagEdit): LocalTags {
        val e = edit.normalized()
        try {
            RandomAccessFile(source, "r").use { f ->
                val layout = layout(ChannelSource(f.channel)) ?: throw UnsupportedTagsException("no format with editable tags")
                if (layout.format == Format.Mp4) {
                    Mp4Tags.rewriteMoov(source, out, strict = true) { Mp4Editor.editMoov(it, e) }
                } else {
                    BufferedOutputStream(out.outputStream(), 256 * 1024).use { o -> writeStream(f, layout, o, e) }
                }
            }
            return check(source, out, e)
        } catch (t: Throwable) {
            out.delete()
            // A length read from a broken file can point anywhere.
            if (t is IndexOutOfBoundsException || t is NegativeArraySizeException) throw DamagedFileException("unreadable structure: $t")
            throw t
        }
    }

    private fun writeStream(f: RandomAccessFile, layout: Layout, o: OutputStream, e: TagEdit) {
        if (layout.id3 > MAX_ID3_BYTES) throw UnsupportedTagsException("ID3 tag too large")
        // An ID3 tag in front of a FLAC / Ogg stream is edited along: it is read first.
        val tag = bytes(f, 0, layout.id3.toInt())
        if (tag.isNotEmpty() || layout.format == Format.Mp3) o.write(Id3Editor.edit(tag, e))
        when (layout.format) {
            Format.Mp3 -> {
                val v1 = v1Start(f, layout.id3)
                copy(f, layout.id3, v1, o)
                if (v1 < f.length()) o.write(Id3Editor.editV1(bytes(f, v1, 128), e))
            }
            Format.Flac -> writeFlac(f, layout.id3, o, e)
            Format.Ogg -> OggFile.open(f, layout.id3).write(o, e)
            Format.Mp4 -> error("handled by rewriteMoov")
        }
    }

    /** Where the ID3v1 tag starts; the end of the file when there is none. */
    private fun v1Start(f: RandomAccessFile, audio: Long): Long {
        val at = f.length() - 128
        return if (at >= audio && String(bytes(f, at, 3), Charsets.ISO_8859_1) == "TAG") at else f.length()
    }

    // ---- FLAC -----------------------------------------------------------------------------------------------------
    private class FlacBlock(val type: Int, val offset: Long, val size: Int)

    /** The metadata blocks and where the sound starts. */
    private fun flacBlocks(f: RandomAccessFile, start: Long): Pair<List<FlacBlock>, Long> {
        val out = ArrayList<FlacBlock>()
        var pos = start + 4
        while (true) {
            val h = bytes(f, pos, 4)
            val size = ((h[1].toInt() and 0xFF) shl 16) or ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
            if (pos + 4 + size > f.length()) throw DamagedFileException("FLAC block longer than the file")
            out += FlacBlock(h[0].toInt() and 0x7F, pos + 4, size)
            pos += 4 + size
            if (h[0] < 0) break
        }
        if (out[0].type != 0 || out.count { it.type == 4 } > 1) throw DamagedFileException("FLAC metadata")
        val sync = bytes(f, pos, 2)
        if (sync[0] != 0xFF.toByte() || (sync[1].toInt() and 0xFC) != 0xF8) throw DamagedFileException("no FLAC frame after the metadata")
        return out to pos
    }

    private fun writeFlac(f: RandomAccessFile, start: Long, o: OutputStream, e: TagEdit) {
        val (old, audio) = flacBlocks(f, start)
        val blocks = old.mapTo(ArrayList()) { it.type to bytes(f, it.offset, it.size) }
        val at = blocks.indexOfFirst { it.first == 4 }
        val comments = if (at < 0) VorbisComments.empty() else VorbisComments.parse(blocks[at].second, 0)
        comments.edit(e, ownPictures = false)
        val block = 4 to comments.toBytes() + comments.tail
        if (at < 0) blocks.add(1, block) else blocks[at] = block
        when (val cover = e.cover) {
            CoverEdit.Keep -> {}
            CoverEdit.Remove -> blocks.removeAll { it.first == 6 }
            is CoverEdit.Set -> {
                val types = blocks.filter { it.first == 6 }.associateWith { TagReader.flacPicture(it.second)?.first ?: -1 }
                val replaced = frontCoverType(types.values)
                val place = blocks.indexOfFirst { types[it] == replaced }
                blocks.removeAll { types[it] == replaced }
                blocks.add(if (place < 0) blocks.size else place, 6 to VorbisComments.pictureBlock(cover.image))
            }
        }
        o.write("fLaC".toByteArray())
        blocks.forEachIndexed { i, (type, data) ->
            if (data.size >= 1 shl 24) throw UnsupportedTagsException("FLAC block too large")
            o.write(type or if (i == blocks.lastIndex) 0x80 else 0)
            for (s in intArrayOf(16, 8, 0)) o.write(data.size ushr s)
            o.write(data)
        }
        copy(f, audio, f.length(), o)
    }

    // ---- checking -------------------------------------------------------------------------------------------------
    private fun check(source: File, out: File, e: TagEdit): LocalTags {
        if (soundDigest(source) != soundDigest(out)) throw TagCheckException("the sound changed")
        val before = TagReader.read(source) ?: throw TagCheckException("the original can't be read")
        val after = TagReader.read(out) ?: throw TagCheckException("the new file can't be read")
        val want = e.applyTo(before)
        fun <T> same(what: String, edited: Boolean, was: T, wanted: T, got: T, empty: T) {
            // Rewriting may bring to light a value the reader missed in a badly built tag.
            if (wanted != got && (edited || was != empty)) throw TagCheckException("$what is not what was written")
        }
        same("title", e.title != null, before.title, want.title, after.title, "")
        same("artist", e.artists != null, before.artists, want.artists, after.artists, emptyList())
        same("album", e.album != null, before.album, want.album, after.album, "")
        same("album artist", e.albumArtist != null, before.albumArtist, want.albumArtist, after.albumArtist, "")
        same("genre", e.genre != null, before.genre, want.genre, after.genre, "")
        same("disc", e.discNumber != null, before.discNumber, want.discNumber, after.discNumber, 0)
        same("track", e.trackNumber != null, before.trackNumber, want.trackNumber, after.trackNumber, 0)
        same("year", e.year != null, before.year, want.year, after.year, 0)
        same("length", false, before.durationMs, want.durationMs, after.durationMs, 0)
        same("cover", e.cover != CoverEdit.Keep, before.picture?.asList(), want.picture?.asList(), after.picture?.asList(), null)
        return after
    }

    /**
     * A digest of everything in [file] that makes its sound, whatever its tags: the audio data, and what a player needs
     * to find its way in it. Two files with the same digest sound the same.
     */
    fun soundDigest(file: File): String = RandomAccessFile(file, "r").use { f ->
        val md = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(b: Int) = md.update(b.toByte())
            override fun write(b: ByteArray, off: Int, len: Int) = md.update(b, off, len)
        }
        val layout = layout(ChannelSource(f.channel)) ?: throw UnsupportedTagsException("no format with editable tags")
        when (layout.format) {
            Format.Mp3 -> copy(f, layout.id3, v1Start(f, layout.id3), sink)
            Format.Flac -> {
                val (blocks, audio) = flacBlocks(f, layout.id3)
                for (b in blocks) if (b.type != 4 && b.type != 6) md.update(bytes(f, b.offset, b.size))
                copy(f, audio, f.length(), sink)
            }
            Format.Ogg -> OggFile.open(f, layout.id3).sound(md::update)
            Format.Mp4 -> mp4Sound(f, md, sink)
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun mp4Sound(f: RandomAccessFile, md: MessageDigest, sink: OutputStream) {
        val boxes = Mp4Tags.topLevel(f)
        /** An offset as "this far into that box": the same in both files although the boxes moved. */
        fun place(offset: Long) {
            val i = boxes.indexOfFirst { it.type != "moov" && offset >= it.offset && offset < it.end }
            md.update((if (i < 0) "outside" else "$i+${offset - boxes[i].offset}").toByteArray())
            md.update(0)
        }
        for (b in boxes) when (b.type) {
            "mdat" -> copy(f, b.offset, b.end, sink)
            "moov" -> Mp4Tags.chunkOffsets(bytes(f, b.offset, b.size.toInt())).forEach(::place)
            "moof" -> {
                val moof = bytes(f, b.offset, b.size.toInt())
                for (traf in Mp4Tags.children(moof, b.headerSize, moof.size).filter { it.type == "traf" }) {
                    for (c in Mp4Tags.children(moof, traf.dataStart, traf.end)) {
                        val based = c.type == "tfhd" && (moof[c.dataStart + 3].toInt() and 1) != 0
                        if (based) place((0 until 8).fold(0L) { v, k -> (v shl 8) or (moof[c.dataStart + 8 + k].toLong() and 0xFF) })
                        else md.update(moof, c.start, c.end - c.start)
                    }
                }
            }
        }
    }

    // ---- files ----------------------------------------------------------------------------------------------------
    private const val MAX_ID3_BYTES = 64L shl 20

    private fun bytes(f: RandomAccessFile, from: Long, n: Int): ByteArray {
        if (n < 0 || from + n > f.length()) throw DamagedFileException("the file ends too early")
        val b = ByteArray(n)
        f.seek(from)
        f.readFully(b)
        return b
    }

    private fun copy(f: RandomAccessFile, from: Long, to: Long, o: OutputStream) {
        val buf = ByteArray(256 * 1024)
        f.seek(from)
        var left = to - from
        while (left > 0) {
            val n = f.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw DamagedFileException("the file ends too early")
            o.write(buf, 0, n)
            left -= n
        }
    }
}
