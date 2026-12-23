package com.app.shadetube.localfiles.tags

import com.app.shadetube.core.Files
import com.app.shadetube.core.Log
import com.app.shadetube.localfiles.LocalTags
import com.app.shadetube.localfiles.TagReader
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest

/** A music file that can be changed in place: a path, or a document / media item behind a content URI. */
interface EditableFile {
    /** Finds the file again after a restart (its URI or path). */
    val key: String
    /** null = it is gone or can't be read. */
    fun openRead(): SeekableByteChannel?
    /** Opened for writing with its content untouched (never truncated); null = no permission. */
    fun openWrite(): SeekableByteChannel?
}

sealed interface SaveResult {
    class Saved(val tags: LocalTags) : SaveResult
    /** The file already says all that. */
    data object Unchanged : SaveResult
    /** Its tags are no longer the ones the user saw: read them again. */
    data object ChangedMeanwhile : SaveResult
    data object Unsupported : SaveResult
    data object Damaged : SaveResult
    data object NotReadable : SaveResult
    data object NotWritable : SaveResult
    data object NoSpace : SaveResult
    /** The original is as it was. */
    data object Failed : SaveResult
    /** The original could not be put back yet; its backup is kept and [SafeFileWriter.recover] tries again. */
    data object RestorePending : SaveResult
}

/**
 * Changes the tags of a user's music file without ever risking the file: the new version is built and checked in the
 * app's own storage, and a backup and a journal lie next to it before the first byte of the original is touched.
 * Whatever stops the write - an error, a full disk, the app being killed - the original comes back, at once or through
 * [recover] at the next start.
 *
 * [dir] must survive a restart (not the cache). Blocking; one save at a time.
 */
class SafeFileWriter(private val dir: File, private val freeSpace: (File) -> Long = { it.usableSpace }) {
    @Serializable
    internal data class Journal(val key: String, val originalSha: String, val editedSha: String)

    /** [seen] = the tags the user edited; null = don't compare. */
    @Synchronized
    fun save(file: EditableFile, edit: TagEdit, seen: LocalTags? = null): SaveResult {
        if (edit.isEmpty) return SaveResult.Unchanged
        // An unfinished job for this very file holds the only good copy of it.
        jobs().firstOrNull { journalOf(it)?.key == file.key }?.let { if (!finish(it, file)) return SaveResult.RestorePending }
        var job: File? = null
        var keepJob = false
        try {
            val size = file.openRead()?.use { it.size() } ?: return SaveResult.NotReadable
            if (!dir.isDirectory && !dir.mkdirs()) return SaveResult.Failed
            val cover = (edit.cover as? CoverEdit.Set)?.image?.size ?: 0
            if (freeSpace(dir) < 2 * size + 2L * cover + SPARE_BYTES) return SaveResult.NoSpace
            job = newJob()
            val original = File(job, ORIGINAL)
            val edited = File(job, EDITED)
            val originalSha = file.openRead()?.use { copyTo(it, original) } ?: return SaveResult.NotReadable
            if (original.length() != size) return SaveResult.ChangedMeanwhile
            if (seen != null && TagReader.read(original) != seen) return SaveResult.ChangedMeanwhile
            val tags = TagEditor.write(original, edited, edit)
            val editedSha = sha(edited)
            if (editedSha == originalSha) return SaveResult.Unchanged
            if (file.openRead()?.use(::sha) != originalSha) return SaveResult.ChangedMeanwhile

            val target = runCatching { file.openWrite() }.onFailure { Log.w(TAG, "not writable: ${it.message}") }.getOrNull()
                ?: return SaveResult.NotWritable
            val written = runCatching {
                target.use {
                    sync(edited)
                    val journal = Json.encodeToString(Journal(file.key, originalSha, editedSha))
                    if (!Files.writeAtomic(File(job, JOURNAL), journal)) return SaveResult.Failed
                    keepJob = true // from here on the backup may be needed
                    overwrite(edited, it)
                }
            }.onFailure { Log.w(TAG, "write failed: ${it.message}") }.isSuccess
            if (written && holds(file, editedSha)) {
                keepJob = false
                return SaveResult.Saved(tags)
            }
            keepJob = !restore(job, file, originalSha)
            return if (keepJob) SaveResult.RestorePending else SaveResult.Failed
        } catch (e: UnsupportedTagsException) {
            Log.w(TAG, "not editable: ${e.message}")
            return SaveResult.Unsupported
        } catch (e: DamagedFileException) {
            Log.w(TAG, "damaged: ${e.message}")
            return SaveResult.Damaged
        } catch (e: Exception) {
            Log.w(TAG, "save failed: ${e.message}", e)
            return if (keepJob) SaveResult.RestorePending else SaveResult.Failed
        } finally {
            if (!keepJob) job?.let(::discard)
        }
    }

    /**
     * Finishes what a crash interrupted: call at start, before anything else is saved. [open] finds a file by its key
     * (null = not reachable now). Returns how many files still wait for their backup.
     */
    @Synchronized
    fun recover(open: (String) -> EditableFile?): Int = jobs().count { job ->
        val journal = journalOf(job)
        if (!File(job, JOURNAL).exists()) {
            discard(job) // stopped before the original was touched
            false
        } else if (journal == null) {
            true // unreadable: we can't tell whose backup this is, so it isn't thrown away
        } else {
            val file = runCatching { open(journal.key) }.getOrNull()
            file == null || !runCatching { finish(job, file) }.getOrDefault(false)
        }
    }

    /** The files whose backup still waits to be put back. */
    @Synchronized
    fun pendingKeys(): List<String> = jobs().mapNotNull { journalOf(it)?.key }

    /** true = the job is done and gone. */
    private fun finish(job: File, file: EditableFile): Boolean {
        val j = journalOf(job) ?: return false
        val now = file.openRead()?.use(::sha) ?: return false
        val done = when {
            now == j.editedSha || now == j.originalSha -> true
            // Replaced by something else since: that is the user's file now, not our half-written one.
            !isHalfWritten(job, file) -> { Log.w(TAG, "changed since the interrupted save: left alone"); true }
            else -> restore(job, file, j.originalSha)
        }
        if (done) discard(job)
        return done
    }

    private fun restore(job: File, file: EditableFile, originalSha: String): Boolean = runCatching {
        val backup = File(job, ORIGINAL)
        if (sha(backup) != originalSha) return false
        (file.openWrite() ?: return false).use { overwrite(backup, it) }
        holds(file, originalSha)
    }.onFailure { Log.w(TAG, "restore failed: ${it.message}") }.getOrDefault(false)

    private fun holds(file: EditableFile, sha: String): Boolean =
        runCatching { file.openRead()?.use(::sha) == sha }.getOrDefault(false)

    /**
     * Every byte of the file is the new version's or the original's at that place, or belongs to a block of zeros that
     * never reached the disk: what an interrupted [overwrite] leaves, also when the restoring one was interrupted too.
     */
    private fun isHalfWritten(job: File, file: EditableFile): Boolean {
        RandomAccessFile(File(job, ORIGINAL), "r").channel.use { original ->
            RandomAccessFile(File(job, EDITED), "r").channel.use { edited ->
                val ch = file.openRead() ?: return false
                ch.use {
                    if (it.size() > maxOf(original.size(), edited.size())) return false
                    val a = ByteArray(BLOCK); val b = ByteArray(BLOCK); val c = ByteArray(BLOCK)
                    var pos = 0L
                    while (true) {
                        val n = fill(it, pos, a)
                        if (n == 0) return true
                        val e = fill(edited, pos, b)
                        val o = fill(original, pos, c)
                        val ours = (0 until n).all { i -> (i < e && a[i] == b[i]) || (i < o && a[i] == c[i]) }
                        if (!ours && (0 until n).any { i -> a[i].toInt() != 0 }) return false
                        pos += n
                    }
                }
            }
        }
    }

    private fun fill(ch: SeekableByteChannel, pos: Long, into: ByteArray): Int {
        if (pos >= ch.size()) return 0
        val buf = ByteBuffer.wrap(into)
        ch.position(pos)
        while (buf.hasRemaining()) if (ch.read(buf) < 0) break
        return buf.position()
    }

    // ---- jobs: <dir>/<n>/{original, edited, journal.json} ---------------------------------------------------------
    private fun jobs(): List<File> = dir.listFiles { f -> f.isDirectory }?.sortedBy { it.name }.orEmpty()

    private fun newJob(): File {
        var n = System.currentTimeMillis()
        while (true) {
            val f = File(dir, n.toString())
            if (f.mkdir()) return f
            if (!f.exists()) throw IOException("cannot create $f")
            n++
        }
    }

    private fun journalOf(job: File): Journal? =
        runCatching { Json.decodeFromString<Journal>(File(job, JOURNAL).readText()) }.getOrNull()

    /** The journal goes first: a job without one is known to be over. */
    private fun discard(job: File) {
        File(job, JOURNAL).delete()
        job.deleteRecursively()
    }

    // ---- bytes ----------------------------------------------------------------------------------------------------
    private fun overwrite(from: File, to: SeekableByteChannel) {
        RandomAccessFile(from, "r").channel.use { src ->
            val size = src.size()
            to.position(0)
            pump(src) { while (it.hasRemaining()) to.write(it) }
            if (to.size() > size) to.truncate(size)
        }
        (to as? FileChannel)?.force(true)
    }

    /** Copies to a file and returns the content's digest. */
    private fun copyTo(src: SeekableByteChannel, to: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        to.outputStream().use { o ->
            src.position(0)
            pump(src) { md.update(it.duplicate()); o.write(it.array(), 0, it.limit()) }
            o.fd.sync()
        }
        return hex(md)
    }

    private fun sha(f: File): String = RandomAccessFile(f, "r").channel.use(::sha)

    private fun sha(ch: SeekableByteChannel): String {
        val md = MessageDigest.getInstance("SHA-256")
        ch.position(0)
        pump(ch) { md.update(it) }
        return hex(md)
    }

    private fun hex(md: MessageDigest) = md.digest().joinToString("") { "%02x".format(it) }

    private inline fun pump(src: SeekableByteChannel, use: (ByteBuffer) -> Unit) {
        val buf = ByteBuffer.allocate(256 * 1024)
        while (src.read(buf) >= 0) {
            buf.flip()
            use(buf)
            buf.clear()
        }
    }

    private fun sync(f: File) = RandomAccessFile(f, "rw").use { it.fd.sync() }

    companion object {
        private const val TAG = "tags"
        internal const val ORIGINAL = "original"
        internal const val EDITED = "edited"
        internal const val JOURNAL = "journal.json"
        private const val BLOCK = 4096
        private const val SPARE_BYTES = 10L shl 20
    }
}
