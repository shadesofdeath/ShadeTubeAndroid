package com.app.shadetube.localfiles.tags

import android.content.Context
import android.media.MediaScannerConnection
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.Log
import com.app.shadetube.library.UserLibrary
import com.app.shadetube.localfiles.ChannelSource
import com.app.shadetube.localfiles.ContentOpenedFileSource
import com.app.shadetube.localfiles.LocalEntry
import com.app.shadetube.localfiles.LocalFile
import com.app.shadetube.localfiles.LocalFileResolver
import com.app.shadetube.localfiles.LocalFormats
import com.app.shadetube.localfiles.LocalLibrary
import com.app.shadetube.localfiles.LocalTags
import com.app.shadetube.localfiles.OpenedFiles
import com.app.shadetube.localfiles.TagReader
import com.app.shadetube.playback.Player
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/** A local file as the tag editor shows it. */
class EditableSong(
    val entry: LocalEntry,
    /** What is really in the file, the picture included. */
    val tags: LocalTags,
    /** URI or path to write to. */
    val key: String,
    /** Why it can't be edited; null = it can. */
    val problem: SaveResult?,
)

/** One of many songs being edited: [tags] come without the picture, [coverHash] tells whether pictures are the same. */
class LightSong(
    val trackId: String,
    val entry: LocalEntry,
    val tags: LocalTags,
    val coverHash: Int?,
    val key: String,
    val problem: SaveResult?,
)

/** [target] null = the user didn't allow it. */
class SaveJob(val song: LightSong, val target: EditableFile?, val edit: TagEdit)

/** Reads and saves the tags of local files, and brings the rest of the app up to date afterwards. */
class LocalTagEdits(
    private val context: Context,
    dir: File,
    private val library: LocalLibrary,
    private val opened: OpenedFiles,
    private val files: LocalFileResolver,
    private val userLibrary: UserLibrary,
    private val player: () -> Player,
    private val scope: CoroutineScope,
) {
    private val writer = SafeFileWriter(dir)
    private val mutex = Mutex()
    private val _pending = MutableStateFlow<List<String>>(emptyList())

    /** Files whose original still has to be put back after an interrupted save (URIs or paths). */
    val pending: StateFlow<List<String>> = _pending.asStateFlow()

    /** Finishes interrupted saves. At start, and again once access to a [pending] file was given. */
    suspend fun recover() = mutex.withLock {
        withContext(AppDispatchers.io) {
            writer.recover { AndroidEditableFile(context, it) }
            _pending.value = writer.pendingKeys()
        }
    }

    /** The library's file rather than the same one opened from another app, which often may only be read. */
    fun fileOf(trackId: String): LocalFile? = library.fileFor(trackId) ?: files.fileFor(trackId)

    /** null = the song's file can't be read. */
    suspend fun load(trackId: String): EditableSong? = withContext(AppDispatchers.io) {
        val file = fileOf(trackId) ?: return@withContext null
        val entry = library.entryFor(trackId) ?: opened.entryFor(trackId) ?: return@withContext null
        val ch = files.openerFor(trackId)?.open(file) ?: return@withContext null
        ch.use { c ->
            val src = ChannelSource(c)
            val tags = runCatching { TagReader.read(src) }.getOrNull() ?: return@withContext null
            val problem = runCatching { if (TagEditor.formatOf(src) == null) SaveResult.Unsupported else null }.getOrElse { SaveResult.Damaged }
            EditableSong(entry, tags, LocalWriteAccess.keyOf(file), problem)
        }
    }

    /** [load] for many songs: without the pictures, which would fill the memory. */
    suspend fun loadLight(trackId: String): LightSong? {
        val s = load(trackId) ?: return null
        return LightSong(trackId, s.entry, s.tags.copy(picture = null), s.tags.picture?.contentHashCode(), s.key, s.problem)
    }

    /**
     * Writes [edit] to [target], the file of [trackId]. Runs on when the caller goes away. If the song is playing, it
     * pauses for the moment of the write.
     */
    suspend fun save(trackId: String, target: EditableFile, edit: TagEdit, seen: LocalTags): SaveResult = scope.async {
        val result = write(trackId, target, edit, seen)
        if (result is SaveResult.Saved) refresh(listOf(trackId))
        result
    }.await()

    /**
     * [save] for many songs, one after the other. [onEach] reports on the main thread; [stop] is asked before each song.
     * The library and the playlists follow at the end, in one go.
     */
    suspend fun saveAll(jobs: List<SaveJob>, stop: () -> Boolean, onEach: (SaveJob, SaveResult) -> Unit) = scope.async {
        val saved = ArrayList<String>()
        try {
            for (j in jobs) {
                if (stop()) break
                val now = load(j.song.trackId)
                val result = when {
                    j.target == null -> SaveResult.NotWritable
                    now == null -> SaveResult.NotReadable
                    now.tags.copy(picture = null) != j.song.tags -> SaveResult.ChangedMeanwhile
                    else -> write(j.song.trackId, j.target, j.edit, now.tags)
                }
                if (result is SaveResult.Saved) saved += j.song.trackId
                withContext(AppDispatchers.main) { onEach(j, result) }
            }
        } finally {
            if (saved.isNotEmpty()) refresh(saved)
        }
    }.await()

    private suspend fun write(trackId: String, target: EditableFile, edit: TagEdit, seen: LocalTags): SaveResult = mutex.withLock {
        withContext(AppDispatchers.main) { player().holdFile(trackId) }
        try {
            withContext(AppDispatchers.io) { writer.save(target, edit, seen).also { _pending.value = writer.pendingKeys() } }
        } finally {
            withContext(AppDispatchers.main) { player().resumeFile() }
        }
    }

    private suspend fun refresh(ids: List<String>) {
        try {
            refreshCopies(ids)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("tags", "refresh failed: ${e.message}", e)
        }
    }

    private suspend fun refreshCopies(ids: List<String>) = withContext(AppDispatchers.io) {
        val inLibrary = ids.mapNotNull { library.entryFor(it) }
        val inOpened = ids.mapNotNull { opened.entryFor(it) }
        // Other apps read the device's library: let it look at the files first, their dates and sizes are what a scan compares.
        scanMedia((inLibrary + inOpened).map { it.path }.filter { it.startsWith("/") }.distinct())
        val stat = ContentOpenedFileSource(context)
        fun again(e: LocalEntry, covers: File? = null): LocalEntry? {
            // Without the device library's values: they may still be the old ones.
            val found = stat.stat(e.uri.ifEmpty { e.path })?.copy(path = e.path, uri = e.uri, name = e.fileName, store = null) ?: return null
            val new = (if (covers == null) library.readAgain(found) else library.readAgain(found, covers)) ?: return null
            // A folder image stays the cover of a file without one of its own.
            val folderArt = if (!new.embeddedCover && !e.embeddedCover) e.cover else new.cover
            return new.copy(cover = folderArt, addedAt = if (e.addedAt > 0) e.addedAt else e.mtime)
        }
        val newOpened = inOpened.mapNotNull { again(it, opened.coverDir) }
        val newLibrary = inLibrary.mapNotNull { again(it) }
        if (newLibrary.isNotEmpty()) library.updateEntries(newLibrary)
        if (newOpened.isNotEmpty()) opened.remember(newOpened)
        val tracks = (newOpened + newLibrary).map(LocalFormats::toTrack).associateBy { it.id }.values.toList()
        userLibrary.refreshTracks(tracks)
        withContext(AppDispatchers.main) { player().refreshTracks(tracks) }
        // Covers were taken out: a scan finds the folder's image.
        val hadCover = inLibrary.filter { it.embeddedCover }.map { it.path }.toSet()
        if (newLibrary.any { it.cover.isEmpty() && it.path in hadCover }) library.requestRescan()
    }

    private suspend fun scanMedia(paths: List<String>) {
        if (paths.isEmpty()) return
        withTimeoutOrNull(5000L + 100L * paths.size) {
            suspendCancellableCoroutine { c ->
                val left = AtomicInteger(paths.size)
                MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && c.isActive) c.resume(Unit)
                }
            }
        }
    }
}
