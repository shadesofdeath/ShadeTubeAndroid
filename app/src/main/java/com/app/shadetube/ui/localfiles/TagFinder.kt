package com.app.shadetube.ui.localfiles

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.app.shadetube.AppGraph
import com.app.shadetube.catalog.coverArt
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.Http
import com.app.shadetube.core.Log
import com.app.shadetube.localfiles.tags.CoverImage
import com.app.shadetube.localfiles.tags.TagChange
import com.app.shadetube.localfiles.tags.TagDraft
import com.app.shadetube.localfiles.tags.TagField
import com.app.shadetube.localfiles.tags.TagLookup
import com.app.shadetube.localfiles.tags.TagMatch
import com.app.shadetube.localfiles.tags.TagQuery
import com.app.shadetube.musicbrainz.MbParse
import com.app.shadetube.musicbrainz.MusicBrainz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** "Find automatically": search, results, comparison. Changes nothing itself. Main thread. */
class TagFinder(
    private val scope: CoroutineScope,
    start: TagQuery,
    /** The form as it is now. */
    private val form: TagDraft,
    val currentCover: Bitmap?,
) {
    enum class Phase { Start, Searching, Results, Offline, Busy }

    class Cover(val bytes: ByteArray, val shown: Bitmap)

    private val cleaned = TagLookup.clean(start)
    var title by mutableStateOf(cleaned.title)
    var artist by mutableStateOf(cleaned.artist)
    private val album = cleaned.album
    private val durationMs = start.durationMs

    var phase by mutableStateOf(Phase.Start)
        private set
    var results by mutableStateOf<List<TagMatch>>(emptyList())
        private set

    // ---- the chosen result
    var chosen by mutableStateOf<TagMatch?>(null)
        private set
    /** null = its album is still being looked up. */
    var changes by mutableStateOf<List<TagChange>?>(null)
        private set
    var ticked by mutableStateOf<Set<TagField>>(emptySet())
        private set
    var coverLoading by mutableStateOf(false)
        private set
    /** null after [coverLoading] = there is none online. */
    var cover by mutableStateOf<Cover?>(null)
        private set
    var coverTicked by mutableStateOf(false)
        private set

    val tickedChanges: List<TagChange> get() = changes.orEmpty().filter { it.field in ticked }
    val tickedCover: Cover? get() = cover.takeIf { coverTicked }
    val canApply: Boolean get() = tickedChanges.isNotEmpty() || tickedCover != null

    private var job: Job? = null
    private var coverJob: Job? = null

    fun search() {
        if (title.isBlank()) return
        cancel()
        phase = Phase.Searching
        job = scope.launch {
            val query = TagQuery(title.trim(), artist.trim(), album, durationMs)
            phase = try {
                results = TagLookup.find(query) { MusicBrainz.recordingReleases(it) }
                Phase.Results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("tags", "search failed: ${e.message}")
                if (AppGraph.network.connected) Phase.Busy else Phase.Offline
            }
        }
    }

    fun choose(match: TagMatch) {
        cancel()
        chosen = match
        changes = null
        cover = null
        coverTicked = false
        val r = match.release
        job = scope.launch {
            val album = if (r.releaseGroupId.isEmpty()) null else quietly("album details") { MusicBrainz.albumDetails(r.releaseGroupId) }
            val full = r.copy(
                albumArtist = album?.artist?.ifEmpty { null } ?: r.albumArtist,
                // The year the album came out, not the one of a reissue.
                date = album?.firstDate?.ifEmpty { null } ?: r.date,
            )
            val found = TagLookup.changes(form, TagLookup.draftOf(full, album?.genre.orEmpty()), match.strong)
            ticked = found.filter { it.preselect }.map { it.field }.toSet()
            changes = found
        }
        coverLoading = r.releaseGroupId.isNotEmpty()
        if (coverLoading) coverJob = scope.launch {
            cover = quietly("cover") { loadCover(r) }
            coverTicked = cover != null && (currentCover == null || match.strong)
            coverLoading = false
        }
    }

    fun toggle(field: TagField) {
        ticked = if (field in ticked) ticked - field else ticked + field
    }

    fun toggleCover() {
        coverTicked = !coverTicked
    }

    /** From the comparison to the results; false = already there. */
    fun back(): Boolean {
        if (chosen == null) return false
        cancel()
        chosen = null
        changes = null
        return true
    }

    fun cancel() {
        job?.cancel()
        coverJob?.cancel()
        coverLoading = false
    }

    private suspend fun loadCover(r: MbParse.RecordingRelease): Cover? = withContext(AppDispatchers.io) {
        val urls = listOf(1200, 500).map { size -> coverArt(r.releaseGroupId).first { it.width == size }.url }
        for (url in urls) {
            val got = runInterruptible { Http.getLimited(url, MAX_DOWNLOAD, 30_000, accept = { it.startsWith("image/") }) }
            if (!got.isSuccess) continue // no picture in this size
            val bytes = CoverImage.prepare(got.bytes) ?: continue
            return@withContext CoverImage.preview(bytes)?.let { Cover(bytes, it) }
        }
        null
    }

    private suspend fun <T> quietly(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("tags", "$what failed: ${e.message}")
        null
    }

    private companion object {
        const val MAX_DOWNLOAD = 10L shl 20
    }
}
