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

    /**
     * Writes [edit] to [target], the file of [trackId]. Runs on when the caller goes away. If the song is playing, it
     * pauses for the moment of the write.
     */
    suspend fun save(trackId: String, target: EditableFile, edit: TagEdit, seen: LocalTags): SaveResult = scope.async {
        mutex.withLock {
            withContext(AppDispatchers.main) { player().holdFile(trackId) }
            val result = try {
                withContext(AppDispatchers.io) { writer.save(target, edit, seen).also { _pending.value = writer.pendingKeys() } }
            } finally {
                withContext(AppDispatchers.main) { player().resumeFile() }
            }
            if (result is SaveResult.Saved) runCatching { refresh(trackId) }.onFailure { Log.w("tags", "refresh failed: ${it.message}", it) }
            result
        }
    }.await()

    private suspend fun refresh(trackId: String) = withContext(AppDispatchers.io) {
        val old = library.entryFor(trackId)
        val oldOpened = opened.entryFor(trackId)
        val any = old ?: oldOpened ?: return@withContext
        // Other apps read the device's library: let it look at the file first, its date and size are what a scan compares.
        if (any.path.startsWith("/")) scanMedia(any.path)
        val stat = ContentOpenedFileSource(context)
        fun again(e: LocalEntry, covers: File? = null): LocalEntry? {
            // Without the device library's values: they may still be the old ones.
            val found = stat.stat(e.uri.ifEmpty { e.path })?.copy(path = e.path, uri = e.uri, name = e.fileName, store = null) ?: return null
            val new = (if (covers == null) library.readAgain(found) else library.readAgain(found, covers)) ?: return null
            // A folder image stays the cover of a file without one of its own.
            val folderArt = if (!new.embeddedCover && !e.embeddedCover) e.cover else new.cover
            return new.copy(cover = folderArt, addedAt = if (e.addedAt > 0) e.addedAt else e.mtime)
        }
        val inLibrary = old?.let { again(it) }?.also { library.updateEntry(it) }
        val inOpened = oldOpened?.let { again(it, opened.coverDir) }?.also { opened.remember(listOf(it)) }
        val track = (inLibrary ?: inOpened)?.let(LocalFormats::toTrack) ?: return@withContext
        userLibrary.refreshTracks(listOf(track))
        withContext(AppDispatchers.main) { player().refreshTracks(listOf(track)) }
        // The cover was taken out: a scan finds the folder's image.
        if (old != null && old.embeddedCover && inLibrary?.cover.isNullOrEmpty()) library.requestRescan()
    }

    private suspend fun scanMedia(path: String) {
        withTimeoutOrNull(5000) {
            suspendCancellableCoroutine { c ->
                MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ -> if (c.isActive) c.resume(Unit) }
            }
        }
    }
}
