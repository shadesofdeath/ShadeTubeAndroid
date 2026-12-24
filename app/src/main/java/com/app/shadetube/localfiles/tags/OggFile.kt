package com.app.shadetube.localfiles.tags

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * The comment header of an Ogg Vorbis / Opus stream. It sits between other packets, so a new size means new pages for
 * the headers; when their number changes, every later page of the stream gets a new number and checksum. The sound
 * itself (page bodies, granule positions) is only copied.
 */
internal class OggFile private constructor(private val f: RandomAccessFile, private val end: Long) {
    class Page(val offset: Long, val head: ByteArray, val body: ByteArray) {
        val flags: Int get() = head[5].toInt()
        val serial: Int get() = le32(head, 14)
        val sequence: Int get() = le32(head, 18)
        val segments: Int get() = head[26].toInt() and 0xFF
        fun segment(i: Int): Int = head[27 + i].toInt() and 0xFF
        val end: Long get() = offset + head.size + body.size
    }

    private lateinit var first: Page
    private var opus = false
    /** Comments (and for Vorbis the setup): the packets after the identification. */
    private val packets = ArrayList<ByteArray>()
    private var headerPages = 0
    /** Where the pages with sound start. */
    private var audioStart = 0L

    private fun page(pos: Long): Page {
        val h = ByteArray(27)
        if (pos + 27 > end) throw DamagedFileException("Ogg page cut off")
        f.seek(pos)
        f.readFully(h)
        if (String(h, 0, 4, Charsets.ISO_8859_1) != "OggS" || h[4].toInt() != 0) throw DamagedFileException("no Ogg page at $pos")
        val table = ByteArray(h[26].toInt() and 0xFF)
        if (pos + 27 + table.size > end) throw DamagedFileException("Ogg page cut off")
        f.readFully(table)
        val body = ByteArray(table.sumOf { it.toInt() and 0xFF })
        if (pos + 27 + table.size + body.size > end) throw DamagedFileException("Ogg page cut off")
        f.readFully(body)
        return Page(pos, h + table, body)
    }

    private fun readHeaders(start: Long) {
        first = page(start)
        fun ByteArray.startsWith(s: String) = size >= s.length && String(this, 0, s.length, Charsets.ISO_8859_1) == s
        opus = first.body.startsWith("OpusHead")
        if (!opus && !first.body.startsWith("\u0001vorbis")) throw UnsupportedTagsException("Ogg stream that is neither Vorbis nor Opus")
        val wanted = if (opus) 1 else 2
        val cur = ByteArrayOutputStream()
        var pos = first.end
        while (packets.size < wanted) {
            if (cur.size() > MAX_HEADER_BYTES) throw DamagedFileException("Ogg header without an end")
            val p = page(pos)
            if (p.serial != first.serial) throw UnsupportedTagsException("Ogg file with several streams")
            headerPages++
            var at = 0
            for (i in 0 until p.segments) {
                if (packets.size == wanted) throw UnsupportedTagsException("sound on an Ogg header page")
                cur.write(p.body, at, p.segment(i))
                at += p.segment(i)
                if (p.segment(i) < 255) { packets += cur.toByteArray(); cur.reset() }
            }
            pos = p.end
        }
        audioStart = pos
        if (!packets[0].startsWith(if (opus) "OpusTags" else "\u0003vorbis")) throw DamagedFileException("Ogg comment header")
        if (!opus && !packets[1].startsWith("\u0005vorbis")) throw DamagedFileException("Vorbis setup header")
    }

    fun write(out: OutputStream, edit: TagEdit) {
        val prefix = if (opus) 8 else 7
        val comments = VorbisComments.parse(packets[0], prefix)
        comments.edit(edit, ownPictures = true)
        val packet = packets[0].copyOf(prefix) + comments.toBytes() + comments.tail
        val pages = paginate(listOf(packet) + packets.drop(1), first.serial, first.sequence + 1)
        out.write(first.head)
        out.write(first.body)
        pages.forEach(out::write)
        val shift = pages.size - headerPages
        var renumber = shift != 0
        var pos = audioStart
        while (pos < end) {
            val p = page(pos)
            if ((p.flags and 0x02) != 0) renumber = false // another stream follows, with its own numbers
            if (renumber && p.serial == first.serial) {
                putLe32(p.head, 18, p.sequence + shift)
                seal(p.head, p.body)
            }
            out.write(p.head)
            out.write(p.body)
            pos = p.end
        }
    }

    /** Feeds [sink] everything that makes the sound: all but the comments, the page numbers and the checksums. */
    fun sound(sink: (ByteArray) -> Unit) {
        sink(first.body)
        packets.drop(1).forEach(sink)
        var pos = audioStart
        while (pos < end) {
            val p = page(pos)
            sink(p.head.copyOfRange(4, 18)) // flags, granule position, serial
            sink(p.head.copyOfRange(26, p.head.size))
            sink(p.body)
            pos = p.end
        }
    }

    companion object {
        private const val MAX_HEADER_BYTES = 64 shl 20

        fun open(f: RandomAccessFile, start: Long): OggFile = OggFile(f, f.length()).apply { readHeaders(start) }

        private fun paginate(packets: List<ByteArray>, serial: Int, firstSequence: Int): List<ByteArray> {
            // Segments of 255 bytes; the one that ends a packet is shorter (0 when it would be full).
            class Segment(val packet: ByteArray, val from: Int, val size: Int)
            val segments = packets.flatMap { p -> (0..p.size / 255).map { Segment(p, it * 255, minOf(255, p.size - it * 255)) } }
            return segments.chunked(255).mapIndexed { i, page ->
                val head = ByteArray(27 + page.size)
                "OggS".forEachIndexed { k, c -> head[k] = c.code.toByte() }
                if (page[0].from > 0) head[5] = 1 // continues a packet
                // Position 0 for headers; -1 on a page where no packet ends.
                if (page.none { it.size < 255 }) for (k in 6 until 14) head[k] = -1
                putLe32(head, 14, serial)
                putLe32(head, 18, firstSequence + i)
                head[26] = page.size.toByte()
                val body = ByteArrayOutputStream()
                page.forEachIndexed { k, s -> head[27 + k] = s.size.toByte(); body.write(s.packet, s.from, s.size) }
                seal(head, body.toByteArray())
                head + body.toByteArray()
            }
        }

        private fun le32(b: ByteArray, at: Int): Int = (3 downTo 0).fold(0) { v, i -> (v shl 8) or (b[at + i].toInt() and 0xFF) }
        private fun putLe32(b: ByteArray, at: Int, v: Int) { for (i in 0 until 4) b[at + i] = (v ushr (8 * i)).toByte() }

        private val CRC = IntArray(256) { i ->
            var r = i shl 24
            repeat(8) { r = if (r < 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
            r
        }

        /** Writes the page's checksum (computed with its own field at 0). */
        private fun seal(head: ByteArray, body: ByteArray) {
            putLe32(head, 22, 0)
            var c = 0
            for (x in head) c = (c shl 8) xor CRC[((c ushr 24) xor x.toInt()) and 0xFF]
            for (x in body) c = (c shl 8) xor CRC[((c ushr 24) xor x.toInt()) and 0xFF]
            putLe32(head, 22, c)
        }
    }
}
