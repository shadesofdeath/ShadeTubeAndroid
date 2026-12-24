package com.app.shadetube.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a backup file says about itself. */
data class BackupInfo(val version: String, val createdAt: Long, val files: List<String>)

/** Why a file can't be restored. */
sealed class BackupError(message: String) : IOException(message) {
    class NotABackup(why: String) : BackupError("not a ShadeTube backup: $why")
    class NewerFormat(val format: Int) : BackupError("backup format $format is newer than ${Backup.FORMAT}")
    class TooLarge : BackupError("backup is too large")
}

/**
 * Back up and restore the user's own data: a zip of [MANIFEST] and the data files in [FILES], with the same names they
 * have in the app data folder.
 *
 * Not in a backup: sign-ins (they are encrypted with a key that never leaves this device), caches that are built again,
 * and what describes this device: downloads, the local music index and the folders in [DEVICE_SETTINGS].
 *
 * A restore never writes over the files while the app runs, because the stores keep their state in memory and would
 * save it again. [stage] puts the files in [PENDING_DIR], the app restarts, and [applyPending] moves them into place at
 * the next start, before anything reads them.
 */
object Backup {
    const val FORMAT = 1
    const val MANIFEST = "shadetube-backup.json"
    const val PENDING_DIR = "restore-pending"
    const val MIME_TYPE = "application/zip"
    private const val APP = "ShadeTube"
    private const val SETTINGS = "settings.json"
    private const val MAX_MANIFEST_BYTES = 1L shl 20
    private const val MAX_ENTRY_BYTES = 512L shl 20
    private const val MAX_TOTAL_BYTES = 1L shl 30

    /** Paths relative to the app data folder. */
    val FILES: List<String> = listOf(
        SETTINGS,
        "library.json", // local playlists, liked songs, saved albums, followed artists, recent plays
        "listening.json", // listening stats
        "listening-imported.json", // history imported from Spotify's data download
        "session.json", // the queue and the playing song
        "recent-searches.json",
        "blacklist.json",
        "lyrics-offsets.json",
        "podcasts.json",
        "radio.json",
        "custom-lists.json", // smart playlists made by the user
        "cache/matches.json", // the YouTube match of each song, including the ones picked by hand
    )

    /** Keys of settings.json that name folders of this device: a restore keeps the values this device has. */
    val DEVICE_SETTINGS: List<String> = listOf("downloadsDir", "localFolders", "expandedFolders")

    /** "ShadeTube-backup-2026-12-24.zip" (local date). */
    fun fileName(nowUnix: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "ShadeTube-backup-" + DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochSecond(nowUnix).atZone(zone)) + ".zip"

    /** Writes the backup of [appData] to [out] (and closes it). */
    fun write(appData: File, out: OutputStream, version: String, nowUnix: Long): BackupInfo {
        val present = FILES.filter { File(appData, it).isFile }
        val info = BackupInfo(version, nowUnix, present)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifestOf(info).dumpPretty().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (name in present) {
                zip.putNextEntry(ZipEntry(name))
                File(appData, name).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return info
    }

    /** A backup that was read, checked and unpacked in [dir]; [stage] it to restore it, or [discard] it. */
    class Contents internal constructor(val info: BackupInfo, internal val dir: File)

    /**
     * Reads and checks a backup and unpacks it in a work folder of [appData] (not in memory: the imported listening
     * history alone can be tens of MB). Only the names in [FILES] are taken from it, so an entry can't point outside
     * the app folder. Throws a [BackupError] when it isn't a backup this version can restore.
     */
    fun read(input: InputStream, appData: File): Contents {
        val dir = File(appData, "$PENDING_DIR.tmp")
        dir.deleteRecursively()
        try {
            val files = ArrayList<String>()
            var manifest: JsonElement? = null
            var total = 0L
            try {
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name
                        if (entry.isDirectory || (name != MANIFEST && name !in FILES) || name in files) continue
                        if (name == MANIFEST) {
                            manifest = parseJsonOrNull(copyCapped(zip, ByteArrayOutputStream(), MAX_MANIFEST_BYTES).toByteArray().toString(Charsets.UTF_8))
                                ?: throw BackupError.NotABackup("$MANIFEST is not JSON")
                            continue
                        }
                        val f = File(dir, name)
                        f.parentFile?.mkdirs()
                        val shape = f.outputStream().use { out -> ShapeCheck(out).also { copyCapped(zip, it, MAX_ENTRY_BYTES) } }
                        // Every data file is a JSON object or array. Only its ends are checked: a full parse of a big
                        // listening history costs hundreds of MB, and the app reads its files with care anyway.
                        if (!shape.objectOrArray) throw BackupError.NotABackup("$name is not JSON")
                        total += f.length()
                        if (total > MAX_TOTAL_BYTES) throw BackupError.TooLarge()
                        files += name
                    }
                }
            } catch (e: ZipException) {
                throw BackupError.NotABackup("not a zip file (${e.message})")
            }
            val m = manifest ?: throw BackupError.NotABackup("no $MANIFEST")
            if (m.str("app") != APP) throw BackupError.NotABackup("made by \"${m.str("app")}\"")
            val format = m.int("format")
            if (format < 1) throw BackupError.NotABackup("format $format")
            if (format > FORMAT) throw BackupError.NewerFormat(format)
            dir.mkdirs()
            return Contents(BackupInfo(m.str("version"), m.long("createdAt"), FILES.filter { it in files }), dir)
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
    }

    /** Drops a backup that won't be restored. */
    fun discard(contents: Contents) {
        contents.dir.deleteRecursively()
    }

    /**
     * Moves [contents] to [PENDING_DIR] in [appData], for [applyPending] at the next start. Files of [FILES] that
     * aren't in the backup are removed then, so the data matches the backup.
     */
    fun stage(appData: File, contents: Contents) {
        val dir = contents.dir
        check(dir.isDirectory) { "the backup was discarded" }
        val pending = File(appData, PENDING_DIR)
        pending.deleteRecursively()
        val settings = File(dir, SETTINGS)
        if (settings.isFile) settings.writeBytes(keepDeviceSettings(settings.readBytes(), File(appData, SETTINGS)))
        // Written last: a pending folder without it is an unfinished stage and is dropped.
        File(dir, MANIFEST).writeText(manifestOf(contents.info).dump())
        if (!dir.renameTo(pending)) {
            dir.deleteRecursively()
            throw IOException("could not create $PENDING_DIR")
        }
    }

    /**
     * Moves a staged restore into place. Call at startup before anything reads the data files. Each file is copied
     * and the pending folder is deleted at the end, so a start that dies halfway does it again next time. True when a
     * restore was applied.
     */
    fun applyPending(appData: File): Boolean {
        File(appData, "$PENDING_DIR.tmp").deleteRecursively()
        val pending = File(appData, PENDING_DIR)
        if (!pending.isDirectory) return false
        val included = Files.readJson(File(pending, MANIFEST)).strings("files").toSet()
        if (included.isEmpty() && !File(pending, MANIFEST).isFile) {
            pending.deleteRecursively()
            return false
        }
        for (name in FILES) {
            val target = File(appData, name)
            val src = File(pending, name)
            // Files.readJson falls back to "<name>.old" when the file is missing or broken: that copy is not the backup's.
            File(target.path + ".old").delete()
            if (name in included && src.isFile) {
                copyInto(src, target)
            } else {
                target.delete()
            }
        }
        pending.deleteRecursively()
        return true
    }

    /** The backup's settings, with this device's values of [DEVICE_SETTINGS] (or none, when it has no settings file). */
    internal fun keepDeviceSettings(backup: ByteArray, current: File): ByteArray {
        val restored = parseJsonOrNull(backup.toString(Charsets.UTF_8)) as? JsonObject ?: return backup
        val here = (if (current.isFile) parseJsonOrNull(current.readText()) else null) as? JsonObject
        val merged = LinkedHashMap<String, JsonElement>(restored)
        for (key in DEVICE_SETTINGS) {
            val value = here?.get(key)
            if (value != null) merged[key] = value else merged.remove(key)
        }
        return JsonObject(merged).dump().toByteArray(Charsets.UTF_8)
    }

    private fun manifestOf(info: BackupInfo) = JsonObject(
        mapOf(
            "app" to JsonPrimitive(APP),
            "format" to JsonPrimitive(FORMAT),
            "version" to JsonPrimitive(info.version),
            "createdAt" to JsonPrimitive(info.createdAt),
            "files" to JsonArray(info.files.map { JsonPrimitive(it) }),
        ),
    )

    /** Copies [input] to [out] and returns [out]; a [BackupError.TooLarge] past [max] bytes. */
    private fun <T : OutputStream> copyCapped(input: InputStream, out: T, max: Long): T {
        val buf = ByteArray(64 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            n += r
            if (n > max) throw BackupError.TooLarge()
            out.write(buf, 0, r)
        }
        return out
    }

    /** Writes [src] over [target] through a temporary file, so [target] is never half written. */
    private fun copyInto(src: File, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".restore")
        src.copyTo(tmp, overwrite = true)
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "could not restore ${target.name}" }
        }
    }

    /** Passes bytes through and notes the first and last non-blank ones: `{...}` or `[...]`. */
    private class ShapeCheck(private val out: OutputStream) : OutputStream() {
        private var first = -1
        private var last = -1

        val objectOrArray: Boolean
            get() = (first == '{'.code && last == '}'.code) || (first == '['.code && last == ']'.code)

        private fun note(b: Int) {
            if (b == ' '.code || b == '\n'.code || b == '\r'.code || b == '\t'.code) return
            if (first < 0) first = b
            last = b
        }

        override fun write(b: Int) {
            note(b and 0xff)
            out.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            for (i in off until off + len) note(b[i].toInt() and 0xff)
            out.write(b, off, len)
        }
    }
}
