package com.app.shadetube.ui.localfiles

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.shadetube.AppGraph
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.localfiles.tags.BatchTags
import com.app.shadetube.localfiles.tags.CoverEdit
import com.app.shadetube.localfiles.tags.CoverImage
import com.app.shadetube.localfiles.tags.LightSong
import com.app.shadetube.localfiles.tags.SaveJob
import com.app.shadetube.localfiles.tags.SaveResult
import com.app.shadetube.localfiles.tags.TagDraft
import com.app.shadetube.localfiles.tags.TagEdit
import com.app.shadetube.localfiles.tags.TagField
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Editing the common tags of several local songs, with progress and a summary. */
class BatchTagViewModel(private val ids: List<String>) : ViewModel() {
    enum class Phase { Loading, Form, Saving, Done }
    enum class Covers { None, Same, Several }

    /** A song that was not changed, and why. */
    class Problem(val name: String, val reason: SaveResult)

    class Change(val song: LightSong, val edit: TagEdit)

    sealed interface Event {
        class AllSaved(val count: Int) : Event
        data object NotAllowed : Event
        data object BadImage : Event
    }

    val access = WriteAccessFlow()
    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    var phase by mutableStateOf(Phase.Loading)
        private set
    /** The songs that can be edited, in the order of the library. */
    var songs by mutableStateOf<List<LightSong>>(emptyList())
        private set
    /** Known from the start: other formats, damaged or missing files. */
    var blocked by mutableStateOf<List<Problem>>(emptyList())
        private set

    private var own: List<TagDraft> = emptyList()
    var common by mutableStateOf<Map<TagField, String?>>(emptyMap())
        private set
    /** What was typed, by field. */
    var values by mutableStateOf<Map<TagField, String>>(emptyMap())
        private set
    var covers by mutableStateOf(Covers.None)
        private set
    var cover by mutableStateOf<CoverEdit>(CoverEdit.Keep)
        private set
    var picture by mutableStateOf<Bitmap?>(null)
        private set

    // ---- saving
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var saved by mutableIntStateOf(0)
        private set
    var problems by mutableStateOf<List<Problem>>(emptyList())
        private set
    @Volatile var stopping = false
        private set

    var finder by mutableStateOf<AlbumFinder?>(null)
        private set

    val yearValid: Boolean get() = TagDraft(year = values[TagField.Year].orEmpty()).yearValid
    val changed: Boolean get() = cover != CoverEdit.Keep || drafts().zip(own).any { (now, was) -> now != was }
    val canSave: Boolean get() = phase == Phase.Form && yearValid && changed

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val limit = Semaphore(4)
        val loaded = ids.map { id -> viewModelScope.async { limit.withPermit { id to AppGraph.tagEdits.loadLight(id) } } }.awaitAll()
        blocked = loaded.mapNotNull { (id, s) ->
            when {
                s == null -> Problem(AppGraph.tagEdits.fileOf(id)?.name ?: "?", SaveResult.NotReadable)
                s.problem != null -> Problem(s.entry.fileName, s.problem)
                else -> null
            }
        }
        songs = loaded.mapNotNull { it.second?.takeIf { s -> s.problem == null } }
        own = songs.map { TagDraft.of(it.tags) }
        common = BatchTags.common(own)
        val hashes = songs.map { it.coverHash }.distinct()
        covers = when {
            hashes.all { it == null } -> Covers.None
            hashes.size == 1 -> Covers.Same
            else -> Covers.Several
        }
        if (covers == Covers.Same) picture = AppGraph.tagEdits.load(songs.first().trackId)?.tags?.picture
            ?.let { p -> withContext(AppDispatchers.io) { CoverImage.preview(p) } }
        phase = Phase.Form
    }

    fun valueOf(f: TagField): String = values[f] ?: common[f].orEmpty()

    fun type(f: TagField, text: String) {
        values = values + (f to text)
    }

    /** Every song with what the form says. */
    private fun drafts(): List<TagDraft> = own.map { BatchTags.edited(it, values, common) }

    fun pickCover(uri: Uri) {
        viewModelScope.launch {
            val image = withContext(AppDispatchers.io) { CoverImage.prepare(AppGraph.context, uri) }
            val shown = image?.let { withContext(AppDispatchers.io) { CoverImage.preview(it) } }
            if (image == null || shown == null) _events.send(Event.BadImage)
            else {
                cover = CoverEdit.Set(image)
                picture = shown
            }
        }
    }

    fun removeCover() {
        cover = if (covers == Covers.None) CoverEdit.Keep else CoverEdit.Remove
        picture = null
    }

    fun openFinder() {
        finder = AlbumFinder(
            viewModelScope,
            album = valueOf(TagField.Album),
            artist = valueOf(TagField.AlbumArtist).ifBlank { valueOf(TagField.Artists) },
            songs = songs, forms = drafts(),
        )
    }

    fun closeFinder() {
        finder?.cancel()
        finder = null
    }

    fun save() {
        if (canSave) save(drafts(), songs.map { cover })
    }

    /** The review list with what else was typed into the form. */
    fun saveFound() {
        val f = finder ?: return
        val found = f.result()
        closeFinder()
        save(found.map { it.draft }, found.map { r -> r.cover?.let { CoverEdit.Set(it) } ?: cover })
    }

    private fun save(drafts: List<TagDraft>, covers: List<CoverEdit>) {
        val changes = songs.indices.mapNotNull { i ->
            val c = covers[i].takeUnless { it == CoverEdit.Remove && songs[i].coverHash == null } ?: CoverEdit.Keep
            drafts[i].editFrom(own[i], c).takeUnless { it.isEmpty }?.let { Change(songs[i], it) }
        }
        done = 0
        saved = 0
        total = changes.size
        problems = blocked
        stopping = false
        phase = Phase.Saving
        viewModelScope.launch {
            val targets = access.obtainAll(changes.map { it.song.key })
            if (targets.isEmpty() && changes.isNotEmpty()) {
                phase = Phase.Form
                _events.send(Event.NotAllowed)
                return@launch
            }
            AppGraph.tagEdits.saveAll(changes.map { SaveJob(it.song, targets[it.song.key], it.edit) }, stop = { stopping }) { job, r ->
                done++
                if (r is SaveResult.Saved || r == SaveResult.Unchanged) saved++
                else problems = problems + Problem(job.song.entry.fileName, r)
            }
            if (problems.isEmpty() && done == total) _events.send(Event.AllSaved(saved))
            phase = Phase.Done
        }
    }

    /** After the song being written now. */
    fun stop() {
        stopping = true
    }

    override fun onCleared() {
        stopping = true
    }
}
