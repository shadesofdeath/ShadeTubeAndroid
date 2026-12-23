package com.app.shadetube.ui.localfiles

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.app.shadetube.R
import com.app.shadetube.catalog.Album
import com.app.shadetube.localfiles.tags.BatchTags
import com.app.shadetube.localfiles.tags.CoverEdit
import com.app.shadetube.localfiles.tags.TagField
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.EmptyState
import com.app.shadetube.ui.components.LinearProgress
import com.app.shadetube.ui.components.PrimaryButton
import com.app.shadetube.ui.components.SecondaryButton
import com.app.shadetube.ui.components.ShadeDialog
import com.app.shadetube.ui.components.ShadeTextButton
import com.app.shadetube.ui.components.ShadeTextField
import com.app.shadetube.ui.components.TrackListSkeleton
import com.app.shadetube.ui.components.urlFor
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.settings.SettingsNote
import com.app.shadetube.ui.settings.SettingsRow
import com.app.shadetube.ui.settings.SettingsScaffold
import com.app.shadetube.ui.theme.ShadeTheme

/** Edit tags of several local songs: the fields they can share, the album search, progress and the summary. */
@Composable
fun BatchTagScreen(contentPadding: PaddingValues, trackIds: List<String>) {
    val vm: BatchTagViewModel = viewModel(key = "batch:" + trackIds.hashCode()) { BatchTagViewModel(trackIds) }
    val nav = LocalNavigator.current
    val res = LocalContext.current.resources
    val focus = LocalFocusManager.current
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::pickCover) }
    val saving = vm.phase == BatchTagViewModel.Phase.Saving
    val unsaved = vm.phase == BatchTagViewModel.Phase.Form && vm.changed

    WriteAccessPrompts(vm.access)
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                BatchTagViewModel.Event.NotAllowed -> nav.message(res.getString(R.string.tags_batch_not_allowed))
                BatchTagViewModel.Event.BadImage -> nav.message(res.getString(R.string.tags_cover_failed))
                is BatchTagViewModel.Event.AllSaved -> {
                    nav.message(res.getString(R.string.tags_batch_saved, e.count))
                    nav.back()
                }
            }
        }
    }
    vm.finder?.let { finder ->
        AlbumFinderScreen(finder, contentPadding, onClose = vm::closeFinder, onSave = vm::saveFound)
        return
    }
    // While saving, Cancel is the way out.
    BackHandler(saving || unsaved) { if (unsaved) askDiscard = true }
    if (askDiscard) ShadeDialog(
        onDismissRequest = { askDiscard = false },
        title = stringResource(R.string.tags_discard_title),
        text = stringResource(R.string.tags_discard_body),
        confirmLabel = stringResource(R.string.tags_discard_confirm),
        onConfirm = { askDiscard = false; nav.back() },
        destructive = true,
    )
    SettingsScaffold(
        stringResource(R.string.menu_edit_tags), contentPadding, Modifier.imePadding(),
        onBack = { if (unsaved) askDiscard = true else if (!saving) nav.back() },
        actions = {
            if (vm.phase == BatchTagViewModel.Phase.Form)
                ShadeTextButton(stringResource(R.string.tags_save), { focus.clearFocus(); vm.save() }, enabled = vm.canSave)
        },
    ) {
        when (vm.phase) {
            BatchTagViewModel.Phase.Loading -> item(key = "loading") { TrackListSkeleton() }
            BatchTagViewModel.Phase.Form -> form(vm) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            BatchTagViewModel.Phase.Saving -> item(key = "saving") { Progress(vm) }
            BatchTagViewModel.Phase.Done -> summary(vm) { nav.back() }
        }
    }
}

private fun LazyListScope.form(vm: BatchTagViewModel, onPick: () -> Unit) {
    item(key = "count") {
        val n = vm.songs.size
        Text(
            pluralStringResource(R.plurals.localfiles_songs, n, n), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = ShadeTheme.extras.text2,
        )
    }
    if (vm.blocked.isNotEmpty()) item(key = "blocked") {
        SettingsNote(stringResource(R.string.tags_batch_blocked, vm.blocked.size), icon = R.drawable.ic_warning)
    }
    if (vm.songs.isEmpty()) return
    item(key = "cover") {
        val several = vm.covers == BatchTagViewModel.Covers.Several
        val removed = vm.cover == CoverEdit.Remove
        CoverRow(
            vm.picture, null, if (several && !removed) R.string.tags_batch_covers else R.string.tags_cover_none,
            enabled = true, canRemove = vm.picture != null || (several && !removed), onPick = onPick, onRemove = vm::removeCover,
        )
    }
    item(key = "find") {
        val focus = LocalFocusManager.current
        SecondaryButton(
            stringResource(R.string.tags_batch_find), { focus.clearFocus(); vm.openFinder() },
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), icon = R.drawable.ic_sparkle, enabled = vm.yearValid,
        )
    }
    items(BatchTags.FIELDS, key = { it.name }) { f ->
        val mixed = vm.common[f] == null
        TagTextField(
            labelOf(f), vm.valueOf(f), { vm.type(f, it) }, if (mixed) stringResource(R.string.tags_batch_mixed) else "", enabled = true,
            note = if (f == TagField.Artists) stringResource(R.string.tags_artists_note) else null,
            digits = if (f == TagField.Year) 4 else 0,
        )
    }
    if (!vm.yearValid) item(key = "year") {
        Text(
            stringResource(R.string.tags_year_invalid), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodySmall, color = ShadeTheme.extras.error,
        )
    }
    item(key = "note") { SettingsNote(stringResource(R.string.tags_batch_note)) }
}

@Composable
private fun Progress(vm: BatchTagViewModel) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.tags_batch_progress, vm.done, vm.total),
            style = MaterialTheme.typography.titleMedium, color = ShadeTheme.extras.text1,
        )
        LinearProgress(if (vm.total > 0) vm.done.toFloat() / vm.total else 0f, Modifier.fillMaxWidth())
        SecondaryButton(stringResource(R.string.action_cancel), vm::stop, enabled = !vm.stopping)
    }
}

private fun LazyListScope.summary(vm: BatchTagViewModel, onClose: () -> Unit) {
    item(key = "summary") {
        val left = vm.total - vm.done
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val style = MaterialTheme.typography.titleMedium
            Text(stringResource(R.string.tags_batch_saved, vm.saved), style = style, color = ShadeTheme.extras.text1)
            if (vm.problems.isNotEmpty())
                Text(stringResource(R.string.tags_batch_failed, vm.problems.size), style = style, color = ShadeTheme.extras.error)
            if (left > 0) Text(stringResource(R.string.tags_batch_left, left), style = style, color = ShadeTheme.extras.text2)
        }
    }
    itemsIndexed(vm.problems, key = { i, _ -> "p$i" }) { _, p -> SettingsRow(p.name, subtitle = stringResource(messageOf(p.reason))) }
    item(key = "close") {
        PrimaryButton(stringResource(R.string.action_ok), onClose, Modifier.fillMaxWidth().padding(20.dp))
    }
}

// ---- find automatically --------------------------------------------------------------------------------------------

@Composable
private fun AlbumFinderScreen(finder: AlbumFinder, contentPadding: PaddingValues, onClose: () -> Unit, onSave: () -> Unit) {
    val back = { if (!finder.back()) onClose() }
    BackHandler(onBack = back)
    if (finder.chosen == null) {
        SettingsScaffold(stringResource(R.string.tags_batch_find), contentPadding, Modifier.imePadding(), onBack = back) { search(finder) }
    } else {
        SettingsScaffold(
            stringResource(R.string.tags_find_compare), contentPadding, onBack = back,
            actions = { ShadeTextButton(stringResource(R.string.tags_save), onSave, enabled = finder.canSave) },
        ) { review(finder) }
    }
}

private fun LazyListScope.search(finder: AlbumFinder) {
    item(key = "form") {
        val focus = LocalFocusManager.current
        val go = { focus.clearFocus(); finder.search() }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(R.string.tags_album)
            ShadeTextField(finder.album, { finder.album = it }, label = stringResource(R.string.tags_album), onDone = go)
            Label(R.string.tags_album_artist)
            ShadeTextField(finder.artist, { finder.artist = it }, label = stringResource(R.string.tags_album_artist), onDone = go)
            PrimaryButton(
                stringResource(R.string.tags_find_search), go, Modifier.fillMaxWidth().padding(top = 8.dp), icon = R.drawable.ic_search,
                enabled = finder.album.isNotBlank(), loading = finder.phase == AlbumFinder.Phase.Searching,
            )
        }
    }
    when (finder.phase) {
        AlbumFinder.Phase.Start -> item(key = "note") { SettingsNote(stringResource(R.string.tags_batch_find_note)) }
        AlbumFinder.Phase.Searching -> item(key = "searching") { TrackListSkeleton() }
        AlbumFinder.Phase.Offline -> item(key = "offline") { SettingsNote(stringResource(R.string.tags_find_offline), icon = R.drawable.ic_warning) }
        AlbumFinder.Phase.Busy -> item(key = "busy") { SettingsNote(stringResource(R.string.tags_find_busy), icon = R.drawable.ic_warning) }
        AlbumFinder.Phase.Results -> {
            if (finder.results.isEmpty()) item(key = "none") {
                EmptyState(R.drawable.ic_search, stringResource(R.string.tags_find_empty_title), stringResource(R.string.tags_batch_empty_body))
            }
            items(finder.results, key = { it.id }) { a -> AlbumRow(a) { finder.choose(a) } }
        }
    }
}

@Composable
private fun AlbumRow(a: Album, onClick: () -> Unit) {
    val x = ShadeTheme.extras
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(a.images.urlFor(200), size = 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, style = MaterialTheme.typography.titleSmall, color = x.text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(a.artists.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall, color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val more = (listOf(a.year, a.primaryType) + a.secondaryTypes).filter { it.isNotEmpty() }.joinToString(" · ")
            if (more.isNotEmpty()) Text(more, style = MaterialTheme.typography.bodySmall, color = x.text3)
        }
    }
}

private fun LazyListScope.review(finder: AlbumFinder) {
    val rows = finder.rows
    if (rows == null) {
        item(key = "loading") { TrackListSkeleton() }
        return
    }
    item(key = "album") {
        val a = finder.chosen
        Text(
            listOf(a?.name.orEmpty(), a?.artists.orEmpty().joinToString(", ") { it.name }).filter { it.isNotEmpty() }.joinToString(" · "),
            Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, color = ShadeTheme.extras.text1,
        )
    }
    item(key = "onlyEmpty") {
        TickRow(R.string.tags_batch_only_empty, finder.onlyEmpty, finder::toggleOnlyEmpty) {
            Text(stringResource(R.string.tags_batch_only_empty_sub), style = MaterialTheme.typography.bodyMedium, color = ShadeTheme.extras.text3)
        }
    }
    item(key = "cover") {
        val cover = finder.cover
        if (cover != null) TickRow(R.string.tags_cover, finder.coverTicked, finder::toggleCover) { Picture(cover.shown) }
        else Text(
            stringResource(if (finder.coverLoading) R.string.tags_find_cover_loading else R.string.tags_find_cover_none),
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp), style = MaterialTheme.typography.bodyMedium, color = ShadeTheme.extras.text2,
        )
    }
    items(rows, key = { it.song.trackId }) { row -> SongReview(finder, row) }
}

@Composable
private fun SongReview(finder: AlbumFinder, row: AlbumFinder.Row) {
    val x = ShadeTheme.extras
    val name = row.form.title.ifBlank { row.song.entry.fileName }
    if (row.found == null) {
        SettingsRow(name, subtitle = stringResource(R.string.tags_batch_no_track), enabled = false)
        return
    }
    val changes = finder.changesOf(row)
    TickRow(name, row.index in finder.ticked, { finder.toggle(row.index) }) {
        if (!row.strong) Text(stringResource(R.string.tags_batch_unsure), style = MaterialTheme.typography.labelMedium, color = x.error)
        if (changes.isEmpty()) Text(stringResource(R.string.tags_unchanged), style = MaterialTheme.typography.bodySmall, color = x.text3)
        val empty = stringResource(R.string.tags_find_empty_value)
        for (c in changes) Text(
            stringResource(labelOf(c.field)) + ": " + c.old.ifEmpty { empty } + " → " + c.new,
            style = MaterialTheme.typography.bodySmall, color = x.text2,
        )
    }
}
