package com.app.shadetube.ui.localfiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.app.shadetube.AppGraph
import com.app.shadetube.catalog.Album
import com.app.shadetube.core.Log
import com.app.shadetube.localfiles.tags.AlbumFile
import com.app.shadetube.localfiles.tags.AlbumMatcher
import com.app.shadetube.localfiles.tags.LightSong
import com.app.shadetube.localfiles.tags.TagChange
import com.app.shadetube.localfiles.tags.TagDraft
import com.app.shadetube.localfiles.tags.TagLookup
import com.app.shadetube.musicbrainz.MusicBrainz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** "Find automatically" for several songs: an album search, then one list with what changes in each song. Main thread. */
class AlbumFinder(
    private val scope: CoroutineScope,
    album: String,
    artist: String,
    private val songs: List<LightSong>,
    /** The songs with what the form says now. */
    private val forms: List<TagDraft>,
) {
    enum class Phase { Start, Searching, Results, Offline, Busy }

    /** [found] null = no track of the album fits. */
    class Row(val index: Int, val song: LightSong, val form: TagDraft, val found: TagDraft?, val strong: Boolean)

    class Result(val draft: TagDraft, val cover: ByteArray?)

    var album by mutableStateOf(AlbumMatcher.cleanAlbum(album))
    var artist by mutableStateOf(artist)
    var phase by mutableStateOf(Phase.Start)
        private set
    var results by mutableStateOf<List<Album>>(emptyList())
        private set

    // ---- the chosen album
    var chosen by mutableStateOf<Album?>(null)
        private set
    /** null = still being looked up. */
    var rows by mutableStateOf<List<Row>?>(null)
        private set
    /** Indices of the songs to change. */
    var ticked by mutableStateOf<Set<Int>>(emptySet())
        private set
    var onlyEmpty by mutableStateOf(false)
        private set
    var cover by mutableStateOf<OnlineCover?>(null)
        private set
    var coverLoading by mutableStateOf(false)
        private set
    var coverTicked by mutableStateOf(false)
        private set

    private var job: Job? = null
    private var coverJob: Job? = null

    fun changesOf(row: Row): List<TagChange> =
        row.found?.let { f -> TagLookup.changes(row.form, f, strong = true).filter { !onlyEmpty || it.old.isEmpty() } }.orEmpty()

    private fun coverFor(row: Row): ByteArray? =
        cover?.bytes.takeIf { coverTicked && row.index in ticked && (!onlyEmpty || row.song.coverHash == null) }

    val canSave: Boolean get() = rows.orEmpty().any { it.index in ticked && (changesOf(it).isNotEmpty() || coverFor(it) != null) }

    fun search() {
        if (album.isBlank()) return
        cancel()
        phase = Phase.Searching
        job = scope.launch {
            run {
                results = AlbumMatcher.rank(album, artist, MusicBrainz.searchAlbums(AlbumMatcher.lucene(album, artist), 25))
                phase = Phase.Results
            }
        }
    }

    fun choose(a: Album) {
        cancel()
        chosen = a
        rows = null
        cover = null
        coverTicked = false
        job = scope.launch {
            run {
                val online = MusicBrainz.albumForFiles(a.id, songs.size)
                val fits = AlbumMatcher.assign(files(), online.tracks)
                val discs = online.tracks.maxOfOrNull { it.disc } ?: 1
                val found = songs.mapIndexed { i, s ->
                    val t = fits[i]?.track
                    Row(
                        i, s, forms[i], strong = fits[i]?.strong == true,
                        found = t?.let {
                            TagDraft(
                                title = it.title, artists = it.artists.joinToString("; "), album = a.name,
                                albumArtist = online.details.artist, track = it.track.takeIf { n -> n > 0 }?.toString().orEmpty(),
                                disc = if (discs > 1) it.disc.toString() else "",
                                year = online.details.firstDate.take(4), genre = online.details.genre,
                            )
                        },
                    )
                }
                ticked = found.filter { it.strong }.map { it.index }.toSet()
                // In the order of the album; what fits nowhere comes last.
                rows = found.sortedWith(compareBy({ it.found == null }, { fits[it.index]?.track?.disc }, { fits[it.index]?.track?.track }))
                coverTicked = songs.all { it.coverHash == null } || ticked.size * 2 >= songs.size
            }
        }
        coverLoading = true
        coverJob = scope.launch {
            cover = OnlineCover.load(a.id)
            coverLoading = false
        }
    }

    private fun files(): List<AlbumFile> = songs.mapIndexed { i, s ->
        val guess = TagDraft.guess(s.entry)
        AlbumFile(
            title = forms[i].title.ifBlank { guess.title },
            durationMs = if (s.tags.durationMs > 0) s.tags.durationMs else s.entry.durationMs,
            track = forms[i].track.toIntOrNull() ?: guess.track.toIntOrNull() ?: 0,
            disc = forms[i].disc.toIntOrNull() ?: 0,
        )
    }

    /** What the songs should say, in their order. */
    fun result(): List<Result> {
        val byIndex = rows.orEmpty().associateBy { it.index }
        return songs.indices.map { i ->
            val row = byIndex[i]
            if (row == null || i !in ticked) Result(forms[i], null) else Result(TagLookup.apply(row.form, changesOf(row)), coverFor(row))
        }
    }

    fun toggle(index: Int) {
        ticked = if (index in ticked) ticked - index else ticked + index
    }

    fun toggleCover() {
        coverTicked = !coverTicked
    }

    fun toggleOnlyEmpty() {
        onlyEmpty = !onlyEmpty
    }

    /** From the review list to the albums; false = already there. */
    fun back(): Boolean {
        if (chosen == null) return false
        cancel()
        chosen = null
        return true
    }

    fun cancel() {
        job?.cancel()
        coverJob?.cancel()
        coverLoading = false
    }

    private suspend fun run(block: suspend () -> Unit) = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("tags", "album search failed: ${e.message}")
        coverJob?.cancel()
        chosen = null
        phase = if (AppGraph.network.connected) Phase.Busy else Phase.Offline
    }
}
