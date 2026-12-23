package com.app.shadetube.ui.localfiles

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.shadetube.AppGraph
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.localfiles.tags.CoverEdit
import com.app.shadetube.localfiles.tags.CoverImage
import com.app.shadetube.localfiles.tags.EditableSong
import com.app.shadetube.localfiles.tags.SaveResult
import com.app.shadetube.localfiles.tags.TagDraft
import com.app.shadetube.localfiles.tags.TagEdit
import com.app.shadetube.localfiles.tags.TagLookup
import com.app.shadetube.localfiles.tags.TagQuery
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The open form of the tag editor; the draft survives a rotation. */
class TagEditorViewModel(private val trackId: String) : ViewModel() {
    sealed interface Event {
        class Done(val result: SaveResult) : Event
        data object NotAllowed : Event
        data object BadImage : Event
    }

    val access = WriteAccessFlow()
    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    var loading by mutableStateOf(true)
        private set
    /** null after [loading] = the file can't be read. */
    var song by mutableStateOf<EditableSong?>(null)
        private set
    var draft by mutableStateOf(TagDraft())
    var guess by mutableStateOf(TagDraft())
        private set
    var cover by mutableStateOf<CoverEdit>(CoverEdit.Keep)
        private set
    /** The picture the file has, or the new one. */
    var picture by mutableStateOf<Bitmap?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    private var original by mutableStateOf(TagDraft())

    val edit: TagEdit get() = draft.editFrom(original, cover)
    val changed: Boolean get() = !edit.isEmpty
    val editable: Boolean get() = song?.let { it.problem == null } == true && !saving
    val canSave: Boolean get() = editable && changed && draft.yearValid

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val s = AppGraph.tagEdits.load(trackId)
        if (s != null) {
            val now = TagDraft.of(s.tags)
            draft = draft.rebase(original, now)
            original = now
            guess = TagDraft.guess(s.entry)
            if (cover == CoverEdit.Keep) picture = s.tags.picture?.let { p -> withContext(AppDispatchers.io) { CoverImage.preview(p) } }
        }
        song = s
        loading = false
    }

    /** "Find automatically", while it is open. */
    var finder by mutableStateOf<TagFinder?>(null)
        private set

    fun openFinder() {
        val s = song ?: return
        val start = TagQuery(
            title = draft.title.ifBlank { guess.title }, artist = draft.artists.ifBlank { guess.artists }, album = draft.album,
            durationMs = if (s.tags.durationMs > 0) s.tags.durationMs else s.entry.durationMs,
        )
        finder = TagFinder(viewModelScope, start, draft, picture)
    }

    fun closeFinder() {
        finder?.cancel()
        finder = null
    }

    /** Fills the form; the file is written by [save]. */
    fun applyFound() {
        val f = finder ?: return
        draft = TagLookup.apply(draft, f.tickedChanges)
        f.tickedCover?.let {
            cover = CoverEdit.Set(it.bytes)
            picture = it.shown
        }
        closeFinder()
    }

    fun pickCover(uri: Uri) {
        viewModelScope.launch {
            val image = withContext(AppDispatchers.io) { CoverImage.prepare(AppGraph.context, uri) }
            val shown = image?.let { withContext(AppDispatchers.io) { CoverImage.preview(it) } }
            if (image == null || shown == null) {
                _events.send(Event.BadImage)
            } else {
                cover = CoverEdit.Set(image)
                picture = shown
            }
        }
    }

    fun removeCover() {
        // Nothing of its own in the file: taking a just picked image back is no change.
        cover = if (song?.tags?.picture == null) CoverEdit.Keep else CoverEdit.Remove
        picture = null
    }

    fun save() {
        val s = song ?: return
        if (!canSave) return
        val change = edit
        saving = true
        viewModelScope.launch {
            try {
                val target = access.obtain(s.key)
                if (target == null) {
                    _events.send(Event.NotAllowed)
                    return@launch
                }
                val result = AppGraph.tagEdits.save(trackId, target, change, s.tags)
                if (result == SaveResult.ChangedMeanwhile) load()
                _events.send(Event.Done(result))
            } finally {
                saving = false
            }
        }
    }
}
