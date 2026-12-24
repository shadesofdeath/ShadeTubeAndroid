package com.app.shadetube.localfiles.tags

import com.app.shadetube.localfiles.TagReader
import com.app.shadetube.localfiles.TestAudio
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

class SafeFileWriterTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var song: File
    private lateinit var jobs: File
    private lateinit var original: ByteArray
    private val edit = TagEdit(title = "New", cover = CoverEdit.Set(TestAudio.jpeg(size = 9000)))

    /** Stands for the app being killed: not an Exception, so no clean-up code of the save runs on it. */
    private class Killed : Error()

    /** Fails after [bytes] written bytes, on the first [times] openings; [with] is what is thrown. */
    private inner class Disk(var bytes: Long = Long.MAX_VALUE, var times: Int = Int.MAX_VALUE, val with: () -> Throwable = { IOException("disk") }) : EditableFile {
        override val key get() = song.path
        var writable = true
        override fun openRead(): SeekableByteChannel? = if (song.isFile) RandomAccessFile(song, "r").channel else null
        override fun openWrite(): SeekableByteChannel? {
            if (!writable) return null
            val ch = RandomAccessFile(song, "rw").channel
            if (times-- <= 0) return ch
            return object : SeekableByteChannel by ch {
                var left = bytes
                override fun write(src: ByteBuffer): Int {
                    val n = minOf(left, src.remaining().toLong()).toInt()
                    val part = src.duplicate().apply { limit(position() + n) }
                    ch.write(part)
                    src.position(src.position() + n)
                    left -= n
                    if (src.hasRemaining()) throw with()
                    return n
                }
                override fun position(p: Long): SeekableByteChannel { ch.position(p); return this }
                override fun truncate(s: Long): SeekableByteChannel { ch.truncate(s); return this }
            }
        }
    }

    @Before
    fun setUp() {
        jobs = File(tmp.root, "jobs")
        song = File(tmp.root, "song.mp3")
        original = TestAudio.id3(3, listOf("TIT2" to TestAudio.text(1, "Old"))) + TestAudio.mp3Frames(100)
        song.writeBytes(original)
    }

    private fun writer(free: Long = Long.MAX_VALUE) = SafeFileWriter(jobs) { free }
    private fun title() = TagReader.read(song)!!.title
    private fun assertNoJobs() = assertEquals(0, jobs.listFiles()?.size ?: 0)

    @Test
    fun savesAndCleansUp() {
        val r = writer().save(Disk(), edit, seen = TagReader.read(song))
        assertEquals("New", (r as SaveResult.Saved).tags.title)
        assertEquals("New", title())
        assertNoJobs()
        assertEquals(SaveResult.Unchanged, writer().save(Disk(), edit))
        // A smaller file is cut to its new length.
        assertTrue(writer().save(Disk(), TagEdit(title = "", cover = CoverEdit.Remove)) is SaveResult.Saved)
        assertEquals(TestAudio.mp3Frames(100).size.toLong(), song.length())
        assertNoJobs()
    }

    @Test
    fun refusalsLeaveTheFileAlone() {
        assertEquals(SaveResult.Unchanged, writer().save(Disk(), TagEdit()))
        assertEquals(SaveResult.NoSpace, writer(free = 1000).save(Disk(), edit))
        assertEquals(SaveResult.NotWritable, writer().save(Disk().apply { writable = false }, edit))
        assertEquals(SaveResult.ChangedMeanwhile, writer().save(Disk(), edit, seen = TagReader.read(song)!!.copy(album = "Other")))
        assertArrayEquals(original, song.readBytes())
        song.writeBytes(TestAudio.wavBytes(0.1))
        assertEquals(SaveResult.Unsupported, writer().save(Disk(), edit))
        song.writeBytes(original.copyOf(20))
        assertEquals(SaveResult.Damaged, writer().save(Disk(), edit))
        song.delete()
        assertEquals(SaveResult.NotReadable, writer().save(Disk(), edit))
        assertNoJobs()
    }

    @Test
    fun aFailedWriteRestoresTheOriginal() {
        for (after in listOf(0L, 1L, 4096L, 10_000L, 40_000L)) {
            assertEquals(SaveResult.Failed, writer().save(Disk(after, times = 1), edit))
            assertArrayEquals(original, song.readBytes())
            assertNoJobs()
        }
    }

    @Test
    fun aBackupThatCantBePutBackIsKeptForLater() {
        // The save stops after 10,000 bytes, and putting the backup back after 100.
        val failing = Disk(10_000L)
        assertEquals(SaveResult.RestorePending, writer().save(object : EditableFile by failing {
            override fun openWrite() = failing.openWrite().also { failing.bytes = 100 }
        }, edit))
        assertEquals(1, writer().recover { null }) // e.g. the memory card is out
        assertEquals(1, writer().recover { Disk(5000L) }) // interrupted once more
        assertEquals(0, writer().recover { Disk() })
        assertArrayEquals(original, song.readBytes())
        assertNoJobs()
    }

    @Test
    fun aKilledAppRestoresAtTheNextStart() {
        val edited = File(tmp.root, "edited").also { TagEditor.write(song, it, edit) }
        for (after in listOf(0L, 1L, 4095L, 4096L, 10_000L, edited.length() - 1)) {
            song.writeBytes(original)
            runCatching { killedSave(after) }
            assertTrue(jobs.listFiles()!!.isNotEmpty())
            assertEquals(0, writer().recover { Disk() })
            assertArrayEquals(original, song.readBytes())
            assertNoJobs()
        }
    }

    /** Leaves the disk as a kill after [bytes] written bytes would: journal, backup and a half-written song. */
    private fun killedSave(bytes: Long) {
        val job = File(jobs, "1").apply { mkdirs() }
        val copy = File(tmp.root, "copy").apply { mkdirs() }
        // The writer itself makes the job; it is copied away at the moment of the kill.
        writer().save(Disk(bytes, times = 1, with = {
            jobs.listFiles()!!.first { it.name != "1" }.copyRecursively(copy, overwrite = true)
            File(tmp.root, "half").writeBytes(song.readBytes())
            Killed()
        }), edit)
        assertArrayEquals(original, song.readBytes())
        copy.copyRecursively(job, overwrite = true)
        song.writeBytes(File(tmp.root, "half").readBytes())
    }

    @Test
    fun recoverLeavesOtherChangesAlone() {
        // Finished, but the app died before it cleaned up.
        killedSave(5000)
        val edited = File(File(jobs, "1"), SafeFileWriter.EDITED).readBytes()
        song.writeBytes(edited)
        assertEquals(0, writer().recover { Disk() })
        assertArrayEquals(edited, song.readBytes())
        assertNoJobs()
        // Another app has written the file since.
        song.writeBytes(original)
        killedSave(5000)
        val other = original.reversedArray()
        song.writeBytes(other)
        assertEquals(0, writer().recover { Disk() })
        assertArrayEquals(other, song.readBytes())
        assertNoJobs()
        // Stopped before the original was touched: no journal.
        File(jobs, "2").mkdirs()
        File(jobs, "2/original").writeText("x")
        assertEquals(0, writer().recover { error("not asked for") })
        assertNoJobs()
    }

    @Test
    fun aNewSaveFirstFinishesTheOldOne() {
        killedSave(10_000)
        assertTrue(writer().save(Disk(), TagEdit(album = "Album")) is SaveResult.Saved)
        assertEquals("Old", title())
        assertEquals("Album", TagReader.read(song)!!.album)
        assertNoJobs()
    }
}
