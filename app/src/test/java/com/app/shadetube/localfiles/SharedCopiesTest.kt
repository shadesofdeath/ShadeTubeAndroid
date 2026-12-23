package com.app.shadetube.localfiles

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

class SharedCopiesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun open(f: File) = RandomAccessFile(f, "r").channel

    @Test
    fun namesKeepAccentsAndEmojiButNoPaths() {
        assertEquals("Canción ñ Şarkı Песня 🎵.mp3", SharedCopies.safeName("Canción ñ Şarkı Песня 🎵.mp3"))
        assertEquals("AC_DC_ live_.flac", SharedCopies.safeName("AC/DC: live?.flac"))
        assertEquals("_.._a.mp3", SharedCopies.safeName("../../a.mp3"))
        assertEquals("audio", SharedCopies.safeName(" .. "))
        assertEquals("audio", SharedCopies.safeName(""))
    }

    @Test
    fun longNamesAreCutBetweenCharactersAndKeepTheExtension() {
        val s = SharedCopies.safeName("🎵".repeat(100) + ".mp3")
        assertEquals("🎵".repeat(49) + ".mp3", s)
        assertTrue(s.toByteArray().size <= 200)
    }

    @Test
    fun typeIsTheCommonOne() {
        assertEquals("audio/flac", SharedCopies.commonType(listOf("audio/flac", "audio/flac")))
        assertEquals("audio/*", SharedCopies.commonType(listOf("audio/flac", "audio/mpeg")))
    }

    @Test
    fun copiesTheWholeFileAndSameNamesDontCollide() {
        val bytes = ByteArray(700_000) { (it * 31).toByte() }
        val src = tmp.newFile("a.mp3").apply { writeBytes(bytes) }
        val copies = SharedCopies(File(tmp.root, "shared/audio"), now = { 5000L })
        val a = open(src).use { copies.copy(it, "Canción.mp3") }
        val b = open(src).use { copies.copy(it, "Canción.mp3") }
        assertEquals("Canción.mp3", a.name)
        assertEquals(a.name, b.name)
        assertNotEquals(a.parentFile, b.parentFile)
        assertArrayEquals(bytes, a.readBytes())
        assertArrayEquals(bytes, b.readBytes())
    }

    @Test
    fun pruneRemovesOnlyOldCopies() {
        val dir = tmp.newFolder("audio")
        val now = System.currentTimeMillis()
        val old = File(dir, "1").apply { mkdir(); File(this, "a.mp3").writeText("x") }
        val recent = File(dir, "2").apply { mkdir(); File(this, "b.mp3").writeText("x") }
        old.setLastModified(now - 2 * SharedCopies.KEEP_MS)
        recent.setLastModified(now - SharedCopies.KEEP_MS / 2)
        SharedCopies(dir, now = { now }).prune()
        assertFalse(old.exists())
        assertTrue(File(recent, "b.mp3").exists())
    }

    @Test
    fun aFailedOrShortCopyLeavesNothingBehind() {
        class Broken(val sizeBytes: Long, val fail: Boolean) : SeekableByteChannel {
            override fun read(dst: ByteBuffer): Int = if (fail) throw IOException("gone") else -1
            override fun write(src: ByteBuffer) = 0
            override fun position() = 0L
            override fun position(p: Long): SeekableByteChannel = this
            override fun size() = sizeBytes
            override fun truncate(s: Long): SeekableByteChannel = this
            override fun isOpen() = true
            override fun close() {}
        }
        val dir = File(tmp.root, "audio")
        val copies = SharedCopies(dir)
        assertTrue(runCatching { copies.copy(Broken(10, fail = true), "a.mp3") }.exceptionOrNull() is IOException)
        assertTrue(runCatching { copies.copy(Broken(10, fail = false), "a.mp3") }.exceptionOrNull() is IOException)
        assertTrue(runCatching { copies.copy(Broken(Long.MAX_VALUE / 2, fail = false), "a.mp3") }.exceptionOrNull() is SharedCopies.NoSpace)
        assertEquals(0, dir.listFiles()!!.size)
    }
}
