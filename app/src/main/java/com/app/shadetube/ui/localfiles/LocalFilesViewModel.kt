package com.app.shadetube.ui.localfiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.shadetube.AppGraph
import com.app.shadetube.catalog.Track
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.SettingsStore
import com.app.shadetube.library.SongSort
import com.app.shadetube.library.TrackSort
import com.app.shadetube.localfiles.AlbumOrder
import com.app.shadetube.localfiles.LocalFormats
import com.app.shadetube.localfiles.LocalGroup
import com.app.shadetube.localfiles.LocalGroups
import com.app.shadetube.localfiles.LocalLibraryState
import com.app.shadetube.playback.Status
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LocalTab { Songs, Albums, Artists, Folders }

/** A song row: the track, the file format tag ("FLAC") and the file's date (unix ms). */
data class LocalSong(val track: Track, val format: String, val modified: Long)

data class LocalContent(
    val generation: Long = -1,
    val songs: List<LocalSong> = emptyList(),
    val albums: List<LocalGroup> = emptyList(),
    val artists: List<LocalGroup> = emptyList(),
    val folders: List<LocalGroup> = emptyList(),
) {
    fun groups(tab: LocalTab): List<LocalGroup> = when (tab) {
        LocalTab.Songs -> emptyList()
        LocalTab.Albums -> albums
        LocalTab.Artists -> artists
        LocalTab.Folders -> folders
    }
}

/** Yerel dosyalar: the songs / albums / artists / folders of the local library with sorting and search. */
class LocalFilesViewModel : ViewModel() {
    val libraryState: StateFlow<LocalLibraryState> = AppGraph.localLibrary.flow

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    fun setQuery(q: String) {
        _query.value = q
    }

    val folders: StateFlow<List<LocalFolderRow>> =
        LocalFolders.rows.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sort: StateFlow<TrackSort> = SettingsStore.flow.map { SongSort.parse(it.localSort, TrackSort.Title) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SongSort.parse(SettingsStore.flow.value.localSort, TrackSort.Title))

    fun setSort(s: TrackSort) = SettingsStore.update { it.copy(localSort = s.name) }

    /** Grouping happens once per library generation (or folder change); sorting and searching work on its result. */
    private val grouped: Flow<LocalContent> = combine(
        AppGraph.localLibrary.flow.distinctUntilChangedBy { it.generation },
        SettingsStore.flow.map { it.localFolders }.distinctUntilChanged(),
        SettingsStore.flow.map { AlbumOrder.of(it.localAlbumSort) }.distinctUntilChanged(),
    ) { st, folders, albumOrder ->
        val songs = st.tracks.mapIndexed { i, t ->
            val e = st.entries.getOrNull(i)
            LocalSong(t, LocalFormats.extensionOf(e?.fileName.orEmpty()).removePrefix(".").uppercase(), e?.mtime ?: 0)
        }
        LocalContent(
            st.generation, songs, LocalGroups.albums(st.entries, st.tracks, albumOrder), LocalGroups.artists(st.tracks),
            LocalGroups.folders(folders, st.entries),
        )
    }

    private val sorted: Flow<LocalContent> = combine(grouped, sort) { g, s ->
        g.copy(songs = SongSort.sort(g.songs, s, { it.track }, { it.modified }))
    }

    val content: StateFlow<LocalContent> = combine(sorted, _query) { g, q ->
        if (q.isBlank()) g else {
            val tracks = LocalGroups.filterTracks(g.songs.map { it.track }, q).map { it.id }.toHashSet()
            g.copy(
                songs = g.songs.filter { it.track.id in tracks },
                albums = LocalGroups.filter(g.albums, q),
                artists = LocalGroups.filter(g.artists, q),
                folders = LocalGroups.filter(g.folders, q),
            )
        }
    }.flowOn(AppDispatchers.cpu).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LocalContent())

    val currentTrackId: StateFlow<String?> = AppGraph.player.current.map { it?.id }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val playing: StateFlow<Boolean> = AppGraph.player.status.map { it == Status.Playing }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // ---- playback -------------------------------------------------------------------------------------------------

    // ---- selection ------------------------------------------------------------------------------------------------
    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    /** Ids of the songs picked for editing or sharing together; they stay picked while the search text changes. */
    val selected: StateFlow<Set<String>> = combine(_selected, AppGraph.localLibrary.flow) { ids, st ->
        if (ids.isEmpty()) ids else st.tracks.mapNotNullTo(LinkedHashSet()) { t -> t.id.takeIf { it in ids } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun toggleSelected(id: String) = _selected.update { if (id in it) it - id else it + id }
    fun selectAll(songs: List<LocalSong>) = selectTracks(songs.map { it.track })
    fun selectTracks(tracks: List<Track>) = _selected.update { it + tracks.map { t -> t.id } }
    fun clearSelection() {
        _selected.value = emptySet()
    }

    fun selectedTracks(): List<Track> = libraryState.value.tracks.filter { it.id in selected.value }

    /** A tapped song: the shown list plays from it. */
    fun playSong(songs: List<LocalSong>, index: Int, name: String) =
        AppGraph.playerControls.playContext(songs.map { it.track }, index, LocalGroups.SONGS_CONTEXT, name)

    /** Songs whose tag edit was interrupted: their backup still has to be put back. */
    val pendingRestores: StateFlow<List<String>> = AppGraph.tagEdits.pending
    val writeAccess = WriteAccessFlow()
    private var restoring = false

    fun restore() {
        if (restoring) return
        restoring = true
        viewModelScope.launch {
            try {
                writeAccess.obtainAll(pendingRestores.value)
                AppGraph.tagEdits.recover()
            } finally {
                restoring = false
            }
        }
    }

    fun groupTracks(group: LocalGroup): List<Track> = LocalGroups.tracksOf(listOf(group), libraryState.value.tracks)

    fun playGroup(group: LocalGroup, tab: LocalTab, index: Int, shuffle: Boolean = false) {
        val context = when (tab) {
            LocalTab.Folders -> LocalGroups.folderContextUri(group.key)
            else -> LocalGroups.contextUri(tab == LocalTab.Albums, group.key)
        }
        play(groupTracks(group), index, shuffle, context, group.title)
    }

    /** Play / Shuffle of the list header: every song shown in [tab]. */
    fun playAll(content: LocalContent, tab: LocalTab, shuffle: Boolean, name: String) {
        val tracks = if (tab == LocalTab.Songs) content.songs.map { it.track }
        else LocalGroups.tracksOf(content.groups(tab).take(LocalGroups.MAX_CARDS), libraryState.value.tracks)
        val context = when (tab) {
            LocalTab.Songs -> LocalGroups.SONGS_CONTEXT
            LocalTab.Albums -> LocalGroups.ALBUMS_CONTEXT
            LocalTab.Artists -> LocalGroups.ARTISTS_CONTEXT
            LocalTab.Folders -> LocalGroups.FOLDERS_CONTEXT
        }
        play(tracks, 0, shuffle, context, name)
    }

    private fun play(tracks: List<Track>, index: Int, shuffle: Boolean, context: String, name: String) {
        if (tracks.isEmpty()) return
        AppGraph.playerControls.setShuffle(shuffle)
        AppGraph.playerControls.playContext(tracks, if (shuffle) -1 else index, context, name)
    }
}
