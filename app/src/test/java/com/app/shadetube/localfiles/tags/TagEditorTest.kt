package com.app.shadetube.localfiles.tags

import com.app.shadetube.downloads.Id3Writer
import com.app.shadetube.downloads.Mp4Tags
import com.app.shadetube.localfiles.LocalTags
import com.app.shadetube.localfiles.TagReader
import com.app.shadetube.localfiles.TestAudio
import com.app.shadetube.localfiles.TestAudio.b
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class TagEditorTest {
    @get:Rule val tmp = TemporaryFolder()
    private var n = 0

    private fun file(bytes: ByteArray) = File(tmp.root, "f${n++}").apply { writeBytes(bytes) }

    /** Edits [bytes]; the original must stay as it was. */
    private fun edit(bytes: ByteArray, e: TagEdit): ByteArray {
        val src = file(bytes)
        val out = File(tmp.root, "f${n++}")
        TagEditor.write(src, out, e)
        assertArrayEquals(bytes, src.readBytes())
        return out.readBytes()
    }

    private fun read(b: ByteArray): LocalTags = TagReader.read(file(b))!!
    private fun ByteArray.has(part: ByteArray): Boolean = count(part) > 0
    private fun ByteArray.count(part: ByteArray): Int = (0..size - part.size).count { i -> part.indices.all { this[i + it] == part[it] } }

    private val full = TagEdit(
        title = "Canción ñ Şarkı Песня 🎵", artists = listOf("Björk", "Мумий Тролль"), albumArtist = "Çeşitli", album = "Älbum",
        genre = "Электроника; Rock", discNumber = 2, trackNumber = 7, year = 2021, cover = CoverEdit.Set(TestAudio.png(5000)),
    )
    private val clear = TagEdit("", emptyList(), "", "", "", 0, 0, 0, CoverEdit.Remove)

    /** Every field written, changed one by one, and removed, on a file of one format. */
    private fun roundTrip(original: ByteArray) {
        val length = read(original).durationMs
        val a = edit(original, full)
        assertEquals(full.applyTo(LocalTags(durationMs = length)), read(a))
        val steps = listOf(
            TagEdit(title = "x"), TagEdit(artists = listOf("One")), TagEdit(albumArtist = "Y".repeat(400)), TagEdit(album = "Z"),
            TagEdit(genre = "(Live)"), TagEdit(discNumber = 1), TagEdit(trackNumber = 123), TagEdit(year = 1999),
            TagEdit(cover = CoverEdit.Set(TestAudio.jpeg(size = 90_000))), TagEdit(cover = CoverEdit.Set(TestAudio.png(20))),
            TagEdit(cover = CoverEdit.Remove),
        )
        var cur = a
        for (s in steps) {
            val before = read(cur)
            cur = edit(cur, s)
            assertEquals(s.applyTo(before), read(cur))
        }
        val gone = edit(a, clear)
        assertEquals(LocalTags(durationMs = length), read(gone))
        // The same edit again changes nothing.
        assertArrayEquals(a, edit(a, full))
    }

    // ---- MP3 ------------------------------------------------------------------------------------------------------
    private val sound = TestAudio.mp3Frames(20, xingFrames = 20)

    @Test
    fun mp3RoundTripInEveryVersion() {
        roundTrip(sound)
        for (v in 2..4) roundTrip(TestAudio.id3(v, listOf((if (v == 2) "TT2" else "TIT2") to TestAudio.text(1, "Old"))) + sound)
        roundTrip(TestAudio.id3(3, listOf("TIT2" to TestAudio.text(0, "Old"))) + sound + TestAudio.id3v1("Old", "A", "B", "1990", 3))
        roundTrip(sound + TestAudio.id3v1("Old", "A", "B", "1990", 3))
    }

    @Test
    fun mp3KeepsWhatItDoesNotEdit() {
        val lyrics = Id3Writer.lyricsFrames("Una línea", listOf(1000L to "Una línea"))
        for (v in listOf(3, 4)) {
            val gain = TestAudio.txxx(0, "REPLAYGAIN_TRACK_GAIN", "-7.20 dB")
            val priv = ByteArray(300) { it.toByte() }
            val rating = "me@example.com".toByteArray() + byteArrayOf(0, 9)
            val back = TestAudio.apic(0, 4, TestAudio.jpeg(0x44))
            val tag = TestAudio.id3(
                v, listOf(
                    "TXXX" to gain, "TIT2" to TestAudio.text(1, "Old"), "PRIV" to priv, "USLT" to lyrics.copyOfRange(10, 60),
                    "APIC" to back, "APIC" to TestAudio.apic(0, 3, TestAudio.jpeg(0x33)), "POPM" to rating,
                    "TRCK" to TestAudio.text(0, "2/12"),
                ),
            )
            val out = edit(tag + sound, TagEdit(title = "New", trackNumber = 3, cover = CoverEdit.Set(TestAudio.png())))
            for (kept in listOf(gain, priv, lyrics.copyOfRange(10, 60), back, rating)) assertEquals(1, out.count(kept))
            assertFalse(out.has(TestAudio.jpeg(0x33)))
            assertTrue(out.has(if (v == 4) "3/12".toByteArray() else "3/12".toByteArray(Charsets.UTF_16LE)))
            assertEquals(v, out[3].toInt())
            assertArrayEquals(sound, out.copyOfRange(out.size - sound.size, out.size))
        }
    }

    @Test
    fun unsynchronisedTags() {
        fun unsync(b: ByteArray): ByteArray = b().apply { b.forEach { u8(it.toInt()); if (it == 0xFF.toByte()) u8(0) } }.get()
        val picture = TestAudio.apic(0, 3, TestAudio.jpeg())
        // 2.3: the whole tag.
        val plain = TestAudio.id3(3, listOf("TIT2" to TestAudio.text(1, "Old"), "APIC" to picture), padding = 0)
        val body = unsync(plain.copyOfRange(10, plain.size))
        val v3 = b().ascii("ID3").u8(3).u8(0).u8(0x80).syncsafe(body.size).bytes(body).get()
        // 2.4: every frame.
        val v4 = TestAudio.id3(4, listOf("TIT2" to unsync(TestAudio.text(1, "Old")), "APIC" to unsync(picture))).also { it[5] = 0x80.toByte() }
        for (tag in listOf(v3, v4)) {
            assertArrayEquals(TestAudio.jpeg(), read(tag + sound).picture)
            val t = read(edit(tag + sound, TagEdit(album = "New")))
            assertEquals("Old", t.title)
            assertEquals("New", t.album)
            assertArrayEquals(TestAudio.jpeg(), t.picture)
        }
    }

    @Test
    fun oldItunesSizesIn24TagsAreUnderstood() {
        val pic = TestAudio.apic(0, 3, TestAudio.jpeg(size = 1000))
        val body = b().ascii("APIC").be32(pic.size.toLong()).be16(0).bytes(pic)
            .ascii("TALB").be32(6).be16(0).bytes(TestAudio.text(3, "Album")).bytes(ByteArray(20)).get()
        val tag = b().ascii("ID3").u8(4).u8(0).u8(0).syncsafe(body.size).bytes(body).get()
        assertEquals("Album", read(tag + sound).album)
        val t = read(edit(tag + sound, TagEdit(title = "New")))
        assertEquals("Album", t.album)
        assertArrayEquals(TestAudio.jpeg(size = 1000), t.picture)
    }

    @Test
    fun yearsAndGenres() {
        val tag = TestAudio.id3(
            4, listOf("TDOR" to TestAudio.text(3, "1970"), "TDRC" to TestAudio.text(3, "1985-02-03"), "TCON" to TestAudio.text(3, "17", "Live")),
        )
        assertEquals(1985, read(tag + sound).year) // the release, not the original
        assertEquals("Rock; Live", read(tag + sound).genre)
        val out = edit(tag + sound, TagEdit(title = "New"))
        assertTrue(out.has("1985-02-03".toByteArray()))
        assertEquals("Rock", Genres.fromId3(listOf("(17)")))
        assertEquals("Hard stuff", Genres.fromId3(listOf("(17)Hard stuff")))
        assertEquals("Rock; Pop", Genres.fromId3(listOf("(17)(13)")))
        assertEquals("(Live)", Genres.fromId3(listOf("((Live)")))
        assertEquals(17, Genres.number("rock"))
        assertEquals("Dance Hall", Genres.name(125))
        assertEquals("", Genres.name(255))
    }

    // ---- M4A ------------------------------------------------------------------------------------------------------
    /** ftyp + moov (one track, chunk offsets into the media) + mdat, or the moov last. */
    private fun m4a(items: ByteArray?, moovFirst: Boolean, udtaExtra: ByteArray = ByteArray(0)): ByteArray {
        val box = TestAudio::box
        val media = ByteArray(4000) { (it / 100).toByte() }
        val ftyp = box("ftyp", ByteArray(8) { 'M'.code.toByte() })
        fun moov(first: Long): ByteArray {
            val stco = b().be32(0).be32(4)
            for (i in 0 until 4) stco.be32(first + i * 1000)
            val trak = box("trak", box("mdia", box("minf", box("stbl", box("stco", stco.get())))))
            val mvhd = box("mvhd", b().be32(0).be32(0).be32(0).be32(1000).be32(4000).bytes(ByteArray(80)).get())
            val udta = if (items == null) ByteArray(0) else box("udta", udtaExtra + box("meta", b().be32(0).bytes(box("hdlr", ByteArray(25))).bytes(box("ilst", items)).get()))
            return box("moov", mvhd + trak + udta)
        }
        val size = moov(0).size
        return if (moovFirst) ftyp + moov(ftyp.size + size + 8L) + box("mdat", media) else ftyp + box("mdat", media) + moov(ftyp.size + 8L)
    }

    private fun assertChunks(m4a: ByteArray) {
        val offsets = Mp4Tags.chunkOffsets(Mp4Tags.readBox(file(m4a), "moov")!!)
        assertEquals(4, offsets.size)
        offsets.forEachIndexed { i, o -> assertEquals(i * 10, m4a[o.toInt()].toInt()) }
    }

    @Test
    fun m4aRoundTripWithTheIndexBeforeAndAfterTheSound() {
        for (first in listOf(true, false)) {
            roundTrip(m4a(null, first))
            roundTrip(m4a(TestAudio.box("©nam", TestAudio.mp4Text("Old")), first))
            assertChunks(m4a(null, first))
            assertChunks(edit(m4a(null, first), full))
            assertChunks(edit(edit(m4a(null, first), full), clear))
        }
    }

    @Test
    fun m4aKeepsWhatItDoesNotEdit() {
        val gain = TestAudio.box(
            "----", TestAudio.box("mean", b().be32(0).ascii("com.apple.iTunes").get()) +
                TestAudio.box("name", b().be32(0).ascii("REPLAYGAIN_TRACK_GAIN").get()) + TestAudio.dataBox(1, "-7.20 dB".toByteArray()),
        )
        val lyrics = TestAudio.box("©lyr", TestAudio.mp4Text("Una línea"))
        val second = TestAudio.dataBox(13, TestAudio.jpeg(0x44))
        val items = gain + TestAudio.box("trkn", TestAudio.dataBox(0, byteArrayOf(0, 0, 0, 2, 0, 12, 0, 0))) + lyrics +
            TestAudio.box("covr", TestAudio.dataBox(13, TestAudio.jpeg(0x33)) + second) +
            TestAudio.box("gnre", TestAudio.dataBox(0, byteArrayOf(0, 18)))
        val other = TestAudio.box("name", "kept".toByteArray())
        val src = m4a(items, moovFirst = true, udtaExtra = other)
        assertEquals("Rock", read(src).genre)
        val out = edit(src, TagEdit(title = "New", trackNumber = 3, genre = "Pop", cover = CoverEdit.Set(TestAudio.png())))
        for (kept in listOf(gain, lyrics, second, other)) assertEquals(1, out.count(kept))
        assertFalse(out.has(TestAudio.jpeg(0x33)))
        assertFalse(out.has("gnre".toByteArray()))
        assertTrue(out.has(TestAudio.dataBox(0, byteArrayOf(0, 0, 0, 3, 0, 12, 0, 0))))
        assertChunks(out)
    }

    @Test
    fun m4aWithMovedSoundIsNoticed() {
        val src = m4a(null, moovFirst = true)
        val wrong = src.copyOf()
        val at = (0 until src.size).first { String(src, it, 4, Charsets.ISO_8859_1) == "stco" }
        wrong[at + 4 + 8 + 3] = (wrong[at + 4 + 8 + 3] + 1).toByte() // one chunk offset
        assertFalse(TagEditor.soundDigest(file(src)) == TagEditor.soundDigest(file(wrong)))
    }

    // ---- FLAC -----------------------------------------------------------------------------------------------------
    @Test
    fun flacRoundTrip() {
        roundTrip(TestAudio.flac(emptyList(), totalSamples = 441000))
        roundTrip(TestAudio.flac(listOf("TITLE=Old", "YEAR=1990", "ORIGINALDATE=1980", "Album Artist=x"), picture = TestAudio.png()))
        // An ID3 tag in front is what the app reads first.
        roundTrip(TestAudio.id3(3, listOf("TIT2" to TestAudio.text(1, "Old"))) + TestAudio.flac(listOf("TITLE=Older")))
    }

    @Test
    fun flacKeepsWhatItDoesNotEdit() {
        val src = TestAudio.flac(listOf("title=Old", "REPLAYGAIN_TRACK_GAIN=-7.20 dB", "LYRICS=Una línea", "TRACKNUMBER=2/12"), picture = TestAudio.jpeg(0x33))
        val out = edit(src, TagEdit(title = "New", trackNumber = 3, cover = CoverEdit.Set(TestAudio.png())))
        for (kept in listOf("vendor", "REPLAYGAIN_TRACK_GAIN=-7.20 dB", "LYRICS=Una línea", "TRACKNUMBER=3/12")) assertEquals(1, out.count(kept.toByteArray()))
        assertFalse(out.has(TestAudio.jpeg(0x33)))
        assertFalse(out.has("title=Old".toByteArray()))
        assertArrayEquals(src.copyOfRange(src.size - 2002, src.size), out.copyOfRange(out.size - 2002, out.size))
    }

    @Test
    fun imageSizes() {
        val png = b().u8(0x89).ascii("PNG").be32(0x0D0A1A0A).be32(13).ascii("IHDR").be32(640).be32(480).u8(8).u8(6).bytes(ByteArray(10)).get()
        ImageSize.of(png)!!.let { assertEquals(listOf(640, 480, 32), listOf(it.width, it.height, it.depth)) }
        val jpeg = b().be16(0xFFD8).be16(0xFFE0).be16(4).be16(0).be16(0xFFC2).be16(17).u8(8).be16(480).be16(640).u8(3).bytes(ByteArray(20)).get()
        ImageSize.of(jpeg)!!.let { assertEquals(listOf(640, 480, 24), listOf(it.width, it.height, it.depth)) }
        assertNull(ImageSize.of(TestAudio.jpeg()))
    }

    // ---- Ogg ------------------------------------------------------------------------------------------------------
    /** The checksum as the Ogg specification describes it, bit by bit (the editor uses a table). */
    private fun crc(page: ByteArray): Long {
        var r = 0L
        page.forEachIndexed { i, x ->
            r = r xor ((if (i in 22..25) 0L else x.toLong() and 0xFF) shl 24)
            repeat(8) { r = if (r and 0x80000000L != 0L) ((r shl 1) xor 0x104C11DB7L) and 0xFFFFFFFFL else r shl 1 }
        }
        return r
    }

    private fun page(body: ByteArray, table: List<Int>, seq: Int, granule: Long, flags: Int = 0, serial: Long = 77): ByteArray {
        fun make(crc: Long) = b().ascii("OggS").u8(0).u8(flags).le64(granule).le32(serial).le32(seq.toLong()).le32(crc).u8(table.size)
            .apply { table.forEach { u8(it) } }.bytes(body).get()
        return make(crc(make(0)))
    }

    private fun lacing(n: Int) = List(n / 255) { 255 } + n % 255

    private fun ogg(opus: Boolean, comments: List<String>): ByteArray {
        val id = if (opus) b().ascii("OpusHead").u8(1).u8(2).le16(312).le32(48000).le16(0).u8(0).get()
        else b().ascii("\u0001vorbis").le32(0).u8(2).le32(44100).le32(0).le32(128000).le32(0).u8(0xB8).u8(1).get()
        val tags = b().ascii(if (opus) "OpusTags" else "\u0003vorbis").bytes(TestAudio.vorbisBlock(comments)).apply { if (!opus) u8(1) }.get()
        val setup = if (opus) ByteArray(0) else b().ascii("\u0005vorbis").bytes(ByteArray(3000) { 9 }).get()
        val out = b().bytes(page(id, lacing(id.size), 0, 0, 2))
            .bytes(page(tags + setup, lacing(tags.size) + if (opus) emptyList() else lacing(setup.size), 1, 0))
        for (i in 0 until 5) {
            val body = ByteArray(700) { (it + i).toByte() }
            out.bytes(page(body, lacing(300) + lacing(400), 2 + i, 960L * (i + 1) * 50, if (i == 4) 4 else 0))
        }
        return out.get()
    }

    /** Every page: valid checksum, numbered in order. Returns their count. */
    private fun assertPages(ogg: ByteArray): Int {
        var pos = 0
        var seq = 0
        while (pos < ogg.size) {
            assertEquals("OggS", String(ogg, pos, 4))
            val segs = ogg[pos + 26].toInt() and 0xFF
            val size = 27 + segs + (0 until segs).sumOf { ogg[pos + 27 + it].toInt() and 0xFF }
            val p = ogg.copyOfRange(pos, pos + size)
            fun le32(at: Int) = (3 downTo 0).fold(0L) { v, i -> (v shl 8) or (p[at + i].toLong() and 0xFF) }
            assertEquals(crc(p), le32(22))
            assertEquals(seq++.toLong(), le32(18))
            pos += size
        }
        return seq
    }

    @Test
    fun oggAndOpusRoundTrip() {
        for (opus in listOf(false, true)) {
            roundTrip(ogg(opus, listOf("TITLE=Old")))
            val src = ogg(opus, listOf("TITLE=Old", "R128_TRACK_GAIN=-1200", "LYRICS=Una línea"))
            assertEquals(7, assertPages(src))
            // A big cover takes several pages: everything behind it is renumbered; without it the numbers go back.
            val big = edit(src, TagEdit(cover = CoverEdit.Set(TestAudio.jpeg(size = 200_000))))
            assertTrue(assertPages(big) > 8)
            assertTrue(big.has("R128_TRACK_GAIN=-1200".toByteArray()))
            assertArrayEquals(src, edit(big, TagEdit(cover = CoverEdit.Remove)))
        }
    }

    @Test
    fun oggPacketThatFillsItsLastSegment() {
        for (k in 0..260) {
            val out = edit(ogg(true, emptyList()), TagEdit(title = "x".repeat(400 + k)))
            assertPages(out)
            assertEquals(400 + k, read(out).title.length)
        }
    }

    @Test
    fun chainedOggKeepsTheNextStreamsNumbers() {
        val one = ogg(true, emptyList())
        val out = edit(one + one, TagEdit(cover = CoverEdit.Set(TestAudio.jpeg(size = 200_000))))
        assertArrayEquals(one, out.copyOfRange(out.size - one.size, out.size))
    }

    // ---- refusals -------------------------------------------------------------------------------------------------
    @Test
    fun unsupportedFilesAreRefused() {
        val adts = ByteArray(4000).also { for (i in 0 until 4000 step 100) { it[i] = 0xFF.toByte(); it[i + 1] = 0xF1.toByte() } }
        for (bytes in listOf(TestAudio.wavBytes(0.1), adts, ByteArray(0), ByteArray(5000) { 7 })) {
            assertThrows(UnsupportedTagsException::class.java) { edit(bytes, full) }
        }
        assertThrows(UnsupportedTagsException::class.java) { edit(sound, TagEdit(cover = CoverEdit.Set("GIF89a".toByteArray()))) }
        val mdta = TestAudio.box("hdlr", ByteArray(8) + "mdta".toByteArray() + ByteArray(13))
        val quickTime = TestAudio.box("ftyp", ByteArray(8)) + TestAudio.box("moov", TestAudio.box("udta", TestAudio.box("meta", mdta)))
        assertThrows(UnsupportedTagsException::class.java) { edit(quickTime, full) }
    }

    /** Files cut off or overwritten at any place: either a correct result or an exception, never something in between. */
    @Test
    fun damagedFilesNeverGiveAWrongResult() {
        val samples = listOf(
            TestAudio.id3(3, listOf("TIT2" to TestAudio.text(1, "Old"), "PRIV" to ByteArray(50))) + sound,
            TestAudio.id3(4, listOf("TIT2" to TestAudio.text(3, "Old"), "PRIV" to ByteArray(50))) + sound,
            m4a(TestAudio.box("©nam", TestAudio.mp4Text("Old")), true), TestAudio.flac(listOf("TITLE=Old")), ogg(false, listOf("TITLE=Old")),
        )
        val random = java.util.Random(1)
        var refused = 0
        for (s in samples) repeat(150) { i ->
            val bad = if (i % 3 == 0) s.copyOf(random.nextInt(s.size)) else s.copyOf().also { b -> repeat(3) { b[random.nextInt(minOf(400, b.size))] = random.nextInt().toByte() } }
            val src = file(bad)
            val out = File(tmp.root, "out")
            try {
                TagEditor.write(src, out, full)
                assertEquals(TagEditor.soundDigest(src), TagEditor.soundDigest(out))
            } catch (_: IOException) {
                refused++
                assertFalse(out.exists())
            }
            src.delete()
        }
        assertTrue(refused > 100)
    }

    @Test
    fun valuesAreCleaned() {
        val e = TagEdit(title = " a\nb\u0000 ", artists = listOf("A; B", "A"), genre = "17", year = 12, trackNumber = -4).normalized()
        assertEquals(TagEdit(title = "a b", artists = listOf("A", "B"), genre = "Rock", year = 0, trackNumber = 0), e)
        assertTrue(TagEdit().isEmpty)
        assertFalse(TagEdit(title = "").isEmpty)
    }
}
