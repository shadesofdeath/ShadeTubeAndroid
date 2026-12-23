package com.app.shadetube.ui.localfiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.app.shadetube.R
import com.app.shadetube.catalog.Track
import com.app.shadetube.catalog.pick
import com.app.shadetube.localfiles.LocalGroup
import com.app.shadetube.localfiles.LocalGroups
import com.app.shadetube.localfiles.LocalShare
import com.app.shadetube.ui.components.ArtworkKind
import com.app.shadetube.ui.components.ChipTabs
import com.app.shadetube.ui.components.EmptyState
import com.app.shadetube.ui.components.PageTitle
import com.app.shadetube.ui.components.PrimaryButton
import com.app.shadetube.ui.components.SearchField
import com.app.shadetube.ui.components.SecondaryButton
import com.app.shadetube.ui.components.ShadeBottomSheet
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.ui.components.ShadeIconButton
import com.app.shadetube.ui.components.SheetHeader
import com.app.shadetube.ui.components.SongListHeader
import com.app.shadetube.ui.components.SongSortSheet
import com.app.shadetube.ui.components.TrackListSkeleton
import com.app.shadetube.ui.components.TrackRow
import com.app.shadetube.ui.components.songSortLabel
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.nav.Screen
import com.app.shadetube.ui.nav.SettingsSection
import com.app.shadetube.ui.settings.SettingsNote
import com.app.shadetube.ui.settings.SettingsRow
import com.app.shadetube.ui.settings.SettingsScaffold
import com.app.shadetube.ui.sheets.SheetMessages
import com.app.shadetube.ui.theme.ShadeTheme
import kotlinx.coroutines.launch

/** Yerel dosyalar (SCREENS 19): the songs of the local library. Folders and scanning are in Settings › Local files. */
@Composable
fun LocalFilesScreen(contentPadding: PaddingValues) {
    val vm: LocalFilesViewModel = viewModel { LocalFilesViewModel() }
    val nav = LocalNavigator.current
    val lib by vm.libraryState.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val content by vm.content.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val currentId by vm.currentTrackId.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(LocalTab.Songs) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortSheet by remember { mutableStateOf(false) }
    var openGroup by remember { mutableStateOf<Pair<LocalGroup, LocalTab>?>(null) }
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val x = ShadeTheme.extras
    val px44 = with(LocalDensity.current) { 44.dp.roundToPx() }
    val title = stringResource(R.string.local_title)
    val searchHint = stringResource(R.string.localfiles_search_hint)
    val addFolder = rememberAddFolder()
    val hasSongs = lib.loaded && lib.tracks.isNotEmpty()
    fun closeSearch() {
        searching = false
        vm.setQuery("")
    }
    BackHandler(searching) { closeSearch() }
    val selected by vm.selected.collectAsStateWithLifecycle()
    val selecting = selected.isNotEmpty()
    BackHandler(selecting) { vm.clearSelection() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val tooMany = stringResource(R.string.localfiles_selected_max, MAX_SELECTED)
    val shareTitle = stringResource(R.string.menu_share_file)
    val preparing = stringResource(R.string.share_file_preparing)
    fun withSelection(action: (List<Track>) -> Unit) {
        val tracks = vm.selectedTracks()
        if (tracks.size > MAX_SELECTED) nav.message(tooMany) else if (tracks.isNotEmpty()) action(tracks)
    }
    val pending by vm.pendingRestores.collectAsStateWithLifecycle()
    WriteAccessPrompts(vm.writeAccess)

    SettingsScaffold(
        when {
            selecting -> stringResource(R.string.localfiles_selected, selected.size)
            scrolled || searching -> title
            else -> ""
        }, contentPadding,
        listState = listState,
        onBack = if (selecting) vm::clearSelection else null,
        actions = {
            if (selecting) {
                ShadeIconButton(
                    R.drawable.ic_check, stringResource(R.string.localfiles_select_all),
                    { tab = LocalTab.Songs; vm.selectAll(content.songs) }, tint = x.text1, size = 48.dp,
                )
                ShadeIconButton(R.drawable.ic_share, shareTitle, {
                    withSelection { tracks ->
                        scope.launch {
                            val r = LocalShare.share(context, tracks, shareTitle) { nav.message(preparing) }
                            SheetMessages.shareFile(context.resources, r)?.let { nav.message(it) }
                        }
                    }
                }, tint = x.text1, size = 48.dp)
                ShadeIconButton(R.drawable.ic_edit, stringResource(R.string.menu_edit_tags), {
                    withSelection { tracks ->
                        nav.navigate(tracks.singleOrNull()?.let { Screen.TagEditor(it.id) } ?: Screen.TagBatch(tracks.map { it.id }))
                    }
                }, tint = x.text1, size = 48.dp)
                return@SettingsScaffold
            }
            if (searching) ShadeIconButton(R.drawable.ic_close, stringResource(R.string.common_close_cd), ::closeSearch, tint = x.text1, size = 48.dp)
            else if (hasSongs) ShadeIconButton(R.drawable.ic_search, searchHint, { searching = true }, tint = x.text1, size = 48.dp)
            ShadeIconButton(
                R.drawable.ic_settings, stringResource(R.string.settings_local_title),
                { nav.navigate(Screen.Settings(SettingsSection.LocalMusic)) }, tint = x.text1, size = 48.dp,
            )
        },
        header = {
            if (searching) SearchField(
                query, vm::setQuery, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                hint = searchHint, autoFocus = query.isEmpty(),
            )
        },
    ) {
        if (!searching) item(key = "title") {
            PageTitle(
                title, Modifier.padding(bottom = 10.dp),
                subtitle = if (hasSongs) pluralStringResource(R.plurals.localfiles_songs, lib.tracks.size, lib.tracks.size) + " · " +
                    pluralStringResource(R.plurals.localfiles_folder_count, folders.size, folders.size) else null,
            )
        }
        if (pending.isNotEmpty()) item(key = "restore") {
            SettingsRow(
                stringResource(R.string.tags_restore_title), icon = R.drawable.ic_warning,
                subtitle = stringResource(R.string.tags_restore_body), chevron = true, onClick = vm::restore,
            )
        }
        if (lib.scanning) item(key = "scanning") { ScanProgress(lib) }
        if (!lib.loaded) {
            item(key = "loading") { TrackListSkeleton() }
            return@SettingsScaffold
        }
        if (lib.tracks.isEmpty()) {
            if (folders.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        R.drawable.ic_folder, stringResource(R.string.localfiles_empty_title), stringResource(R.string.localfiles_empty_body),
                        actionLabel = stringResource(R.string.local_add_folder), onAction = addFolder, actionIcon = R.drawable.ic_plus,
                    )
                }
            } else {
                item(key = "none") {
                    if (lib.scanning) TrackListSkeleton()
                    else EmptyState(R.drawable.ic_music_note, stringResource(R.string.localfiles_no_songs_title), stringResource(R.string.localfiles_no_songs_body))
                }
            }
            item(key = "permission") { AudioPermissionRow() }
            return@SettingsScaffold
        }
        if (lib.capped) item(key = "capped") { SettingsNote(stringResource(R.string.localfiles_capped), icon = R.drawable.ic_warning) }
        item(key = "tabs") {
            ChipTabs(
                listOf(
                    stringResource(R.string.local_tab_songs), stringResource(R.string.local_tab_albums),
                    stringResource(R.string.local_tab_artists), stringResource(R.string.local_tab_folders),
                ),
                tab.ordinal, { tab = LocalTab.entries[it] },
            )
        }
        val groups = content.groups(tab)
        val empty = if (tab == LocalTab.Songs) content.songs.isEmpty() else groups.isEmpty()
        if (empty) {
            if (query.isNotBlank()) item(key = "noresult") {
                Text(
                    stringResource(R.string.search_no_results, query),
                    Modifier.fillMaxWidth().padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = x.text2,
                )
            }
            return@SettingsScaffold
        }
        item(key = "head") {
            val n = groups.size
            SongListHeader(
                when (tab) {
                    LocalTab.Songs -> songSortLabel(sort)
                    LocalTab.Albums -> pluralStringResource(R.plurals.localfiles_albums, n, n)
                    LocalTab.Artists -> pluralStringResource(R.plurals.localfiles_artists, n, n)
                    LocalTab.Folders -> pluralStringResource(R.plurals.localfiles_folder_count, n, n)
                },
                onShuffle = { vm.playAll(content, tab, true, title) },
                onPlay = { vm.playAll(content, tab, false, title) },
                onSort = if (tab == LocalTab.Songs) ({ sortSheet = true }) else null,
            )
        }
        if (tab == LocalTab.Songs) {
            itemsIndexed(content.songs, key = { _, s -> "s:" + s.track.id }) { i, s ->
                TrackRow(
                    track = s.track,
                    isCurrent = currentId == s.track.id,
                    isPlaying = playing,
                    tag = s.format.ifEmpty { null },
                    modifier = if (selecting) Modifier.semantics { this.selected = s.track.id in selected } else Modifier,
                    trailing = if (selecting) ({ SelectionMark(s.track.id in selected) }) else null,
                    onClick = { if (selecting) vm.toggleSelected(s.track.id) else vm.playSong(content.songs, i, title) },
                    onLongClick = { vm.toggleSelected(s.track.id) },
                    onMore = if (selecting) null else ({ nav.showTrackMenu(listOf(s.track)) }),
                )
            }
        } else {
            val shown = groups.take(LocalGroups.MAX_CARDS)
            items(shown, key = { tab.name + ":" + it.key }) { g ->
                val unavailable = tab == LocalTab.Folders && folders.any { it.folder == g.key && it.unavailable }
                TrackRow(
                    title = g.title,
                    subtitle = if (unavailable) stringResource(R.string.localfiles_folder_unavailable) else groupLine(g),
                    artworkUrl = g.images.pick(px44)?.url,
                    artworkKind = if (tab == LocalTab.Artists) ArtworkKind.Artist else ArtworkKind.Album,
                    leading = if (tab == LocalTab.Folders) ({ FolderTile(unavailable) }) else null,
                    trailing = { ShadeIcon(R.drawable.ic_chevron_right, null, Modifier.padding(end = 8.dp), tint = x.text3, size = 20.dp) },
                    onClick = { openGroup = g to tab },
                    onLongClick = { vm.selectTracks(vm.groupTracks(g)) },
                )
            }
            if (groups.size > shown.size) {
                item(key = "more") { SettingsNote(stringResource(R.string.localfiles_narrow_search, groups.size - shown.size)) }
            }
        }
    }

    if (sortSheet) SongSortSheet(sort, vm::setSort) { sortSheet = false }
    openGroup?.let { (g, kind) ->
        GroupSheet(
            group = g, numbered = kind == LocalTab.Albums,
            tracks = remember(g) { vm.groupTracks(g) },
            currentId = currentId, playing = playing,
            onPlay = { i, shuffle -> vm.playGroup(g, kind, i, shuffle) },
            onMore = { t -> nav.showTrackMenu(listOf(t)) },
            onDismiss = { openGroup = null },
        )
    }
}

/** Songs edited or shared at once: their files are named in one system call, which has a size limit. */
private const val MAX_SELECTED = 500

@Composable
private fun SelectionMark(on: Boolean) {
    val x = ShadeTheme.extras
    val accent = ShadeTheme.accent
    Box(
        Modifier.padding(start = 8.dp, end = 12.dp).size(24.dp).clip(CircleShape)
            .then(if (on) Modifier.background(accent.accent) else Modifier.border(2.dp, x.outline, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (on) ShadeIcon(R.drawable.ic_check, null, tint = accent.onAccent, size = 16.dp)
    }
}

/** "Artist (or folder location) · year · 12 songs". */
@Composable
private fun groupLine(g: LocalGroup): String = listOfNotNull(
    g.artist.takeIf { it.isNotEmpty() },
    g.year.takeIf { it > 0 }?.toString(),
    pluralStringResource(R.plurals.localfiles_songs, g.trackIndices.size, g.trackIndices.size),
).joinToString(" · ")

@Composable
private fun FolderTile(unavailable: Boolean) {
    val x = ShadeTheme.extras
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(x.surface2), contentAlignment = Alignment.Center) {
        ShadeIcon(if (unavailable) R.drawable.ic_warning else R.drawable.ic_folder, null, tint = x.text2)
    }
}

/** An album / artist / folder of the local library: Play / Shuffle and its songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupSheet(
    group: LocalGroup,
    numbered: Boolean,
    tracks: List<Track>,
    currentId: String?,
    playing: Boolean,
    onPlay: (Int, Boolean) -> Unit,
    onMore: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    ShadeBottomSheet(onDismissRequest = onDismiss) {
        SheetHeader(group.title, subtitle = groupLine(group))
        if (tracks.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(stringResource(R.string.action_play), { onPlay(0, false); onDismiss() }, Modifier.weight(1f), icon = R.drawable.ic_play)
            SecondaryButton(stringResource(R.string.action_shuffle), { onPlay(0, true); onDismiss() }, Modifier.weight(1f), icon = R.drawable.ic_shuffle)
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
                TrackRow(
                    track = t,
                    isCurrent = currentId == t.id, isPlaying = playing,
                    showArtwork = !numbered,
                    onClick = { onPlay(i, false); onDismiss() },
                    onMore = { onMore(t) },
                )
            }
        }
    }
}
