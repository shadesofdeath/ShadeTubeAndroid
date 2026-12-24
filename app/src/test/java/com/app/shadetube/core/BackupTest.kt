package com.app.shadetube.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var phone: File
    private lateinit var tablet: File

    @Before
    fun setUp() {
        phone = tmp.newFolder("phone")
        tablet = tmp.newFolder("tablet")
    }

    private fun File.put(name: String, text: String) = File(this, name).apply { parentFile?.mkdirs(); writeText(text) }
    private fun File.text(name: String) = File(this, name).readText()

    private fun backupOf(dir: File, version: String = "0.7.1", now: Long = 1_766_534_400): ByteArray =
        ByteArrayOutputStream().also { Backup.write(dir, it, version, now) }.toByteArray()

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private inline fun <reified E : BackupError> assertRejected(bytes: ByteArray) {
        try {
            Backup.read(ByteArrayInputStream(bytes), tmp.newFolder())
            fail("accepted")
        } catch (e: BackupError) {
            assertTrue("got $e", e is E)
        }
    }

    @Test
    fun roundTripMovesTheDataToAnotherDevice() {
        phone.put("settings.json", """{"theme":"light","downloadsDir":"/phone/Music","localFolders":["content://phone"]}""")
        phone.put("library.json", """{"playlists":[{"name":"Road trip"}]}""")
        phone.put("cache/matches.json", """{"abc":"yt1"}""")
        phone.put("downloads.json", """{"files":["/phone/Music/a.mp3"]}""") // describes this device: not backed up
        phone.put("spotify.dat", "secret") // a sign-in: not backed up

        val contents = Backup.read(ByteArrayInputStream(backupOf(phone)), tablet)
        assertEquals("0.7.1", contents.info.version)
        assertEquals(1_766_534_400L, contents.info.createdAt)
        assertEquals(listOf("settings.json", "library.json", "cache/matches.json"), contents.info.files)

        tablet.put("settings.json", """{"theme":"dark","downloadsDir":"/tablet/Download","expandedFolders":["x"]}""")
        tablet.put("podcasts.json", """{"subscriptions":["feed"]}""") // not in the backup: removed by the restore
        tablet.put("podcasts.json.old", """{"subscriptions":["older"]}""")
        tablet.put("downloads.json", """{"files":["/tablet/b.mp3"]}""")

        Backup.stage(tablet, contents)
        // Nothing changes until the next start.
        assertTrue(tablet.text("settings.json").contains("dark"))
        assertTrue(Backup.applyPending(tablet))

        val settings = parseJsonOrNull(tablet.text("settings.json"))
        assertEquals("light", settings.str("theme"))
        assertEquals("/tablet/Download", settings.str("downloadsDir")) // this device's folders stay
        assertEquals(listOf("x"), settings.strings("expandedFolders"))
        assertFalse(settings.has("localFolders")) // the phone's folder means nothing here
        assertTrue(tablet.text("library.json").contains("Road trip"))
        assertEquals("""{"abc":"yt1"}""", tablet.text("cache/matches.json"))
        assertFalse(File(tablet, "podcasts.json").exists())
        assertFalse(File(tablet, "podcasts.json.old").exists())
        assertTrue(tablet.text("downloads.json").contains("/tablet/b.mp3"))
        assertFalse(File(tablet, "spotify.dat").exists())
        assertFalse(File(tablet, Backup.PENDING_DIR).exists())
        assertFalse(Backup.applyPending(tablet)) // done once
    }

    @Test
    fun applyingAgainAfterADeathHalfwayGivesTheSameResult() {
        phone.put("settings.json", """{"theme":"light"}""")
        phone.put("library.json", """{"liked":[1]}""")
        Backup.stage(tablet, Backup.read(ByteArrayInputStream(backupOf(phone)), tablet))
        val pending = File(tablet, Backup.PENDING_DIR)
        val copy = tmp.newFolder("copy")
        pending.copyRecursively(copy)
        assertTrue(Backup.applyPending(tablet))
        copy.copyRecursively(pending) // as if the first start had died before deleting it
        tablet.put("library.json", """{"liked":[2]}""")
        assertTrue(Backup.applyPending(tablet))
        assertEquals("""{"liked":[1]}""", tablet.text("library.json"))
    }

    @Test
    fun anUnfinishedStageIsDropped() {
        tablet.put("library.json", """{"liked":[2]}""")
        tablet.put("${Backup.PENDING_DIR}.tmp/library.json", """{"liked":[1]}""")
        tablet.put("${Backup.PENDING_DIR}/library.json", """{"liked":[1]}""") // no manifest
        assertFalse(Backup.applyPending(tablet))
        assertEquals("""{"liked":[2]}""", tablet.text("library.json"))
        assertFalse(File(tablet, Backup.PENDING_DIR).exists())
        assertFalse(File(tablet, "${Backup.PENDING_DIR}.tmp").exists())
    }

    @Test
    fun rejectsWhatIsNotARestorableBackup() {
        assertRejected<BackupError.NotABackup>("not a zip at all".toByteArray())
        assertRejected<BackupError.NotABackup>(zip("library.json" to "{}"))
        assertRejected<BackupError.NotABackup>(zip(Backup.MANIFEST to """{"app":"Other","format":1}"""))
        assertRejected<BackupError.NotABackup>(zip(Backup.MANIFEST to """{"app":"ShadeTube","format":1}""", "library.json" to "<html>"))
        assertRejected<BackupError.NewerFormat>(zip(Backup.MANIFEST to """{"app":"ShadeTube","format":${Backup.FORMAT + 1}}"""))
    }

    @Test
    fun takesOnlyKnownNames() {
        val bytes = zip(
            Backup.MANIFEST to """{"app":"ShadeTube","format":1,"version":"x","createdAt":5}""",
            "../outside.json" to "{}",
            "spotify.dat" to "{}",
            "radio.json" to """{"stations":[]}""",
        )
        val contents = Backup.read(ByteArrayInputStream(bytes), tablet)
        assertEquals(listOf("radio.json"), contents.info.files)
        Backup.stage(tablet, contents)
        Backup.applyPending(tablet)
        assertFalse(File(tmp.root, "outside.json").exists())
        assertFalse(File(tablet, "spotify.dat").exists())
        assertTrue(File(tablet, "radio.json").exists())
    }

    @Test
    fun discardLeavesNothingBehind() {
        phone.put("listening.json", "\n  {\"plays\":[1,2,3]}\r\n") // blank lines around the JSON are fine
        val contents = Backup.read(ByteArrayInputStream(backupOf(phone)), tablet)
        assertEquals(listOf("listening.json"), contents.info.files)
        Backup.discard(contents)
        assertEquals(emptyList<String>(), tablet.list()!!.toList())
        assertFalse(Backup.applyPending(tablet))
        try {
            Backup.stage(tablet, contents)
            fail("staged a discarded backup")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun fileNameUsesTheLocalDate() {
        assertEquals("ShadeTube-backup-2025-12-24.zip", Backup.fileName(1_766_534_400, ZoneOffset.UTC))
    }
}
