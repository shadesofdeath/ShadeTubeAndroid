package com.app.shadetube.ui.localfiles

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.app.shadetube.R
import com.app.shadetube.localfiles.LocalFormats
import com.app.shadetube.localfiles.tags.CoverEdit
import com.app.shadetube.localfiles.tags.SaveResult
import com.app.shadetube.localfiles.tags.TagDraft
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.EmptyState
import com.app.shadetube.ui.components.SecondaryButton
import com.app.shadetube.ui.components.ShadeDialog
import com.app.shadetube.ui.components.ShadeTextButton
import com.app.shadetube.ui.components.ShadeTextField
import com.app.shadetube.ui.components.TrackListSkeleton
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.settings.SettingsNote
import com.app.shadetube.ui.settings.SettingsScaffold
import com.app.shadetube.ui.settings.formatBytes
import com.app.shadetube.ui.theme.ShadeRadius
import com.app.shadetube.ui.theme.ShadeTheme

/** Edit tags: the texts and the cover inside one local music file. */
@Composable
fun TagEditorScreen(contentPadding: PaddingValues, trackId: String) {
    val vm: TagEditorViewModel = viewModel(key = "tags:$trackId") { TagEditorViewModel(trackId) }
    val nav = LocalNavigator.current
    val res = LocalContext.current.resources
    val focus = LocalFocusManager.current
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::pickCover) }
    val leave = { if (vm.changed && !vm.saving) askDiscard = true else nav.back() }

    BackHandler(vm.changed && !vm.saving && vm.finder == null) { askDiscard = true }
    WriteAccessPrompts(vm.access)
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                TagEditorViewModel.Event.NotAllowed -> nav.message(res.getString(R.string.tags_not_allowed))
                TagEditorViewModel.Event.BadImage -> nav.message(res.getString(R.string.tags_cover_failed))
                is TagEditorViewModel.Event.Done -> {
                    nav.message(res.getString(messageOf(e.result)))
                    if (e.result is SaveResult.Saved || e.result == SaveResult.Unchanged) nav.back()
                }
            }
        }
    }
    if (askDiscard) ShadeDialog(
        onDismissRequest = { askDiscard = false },
        title = stringResource(R.string.tags_discard_title),
        text = stringResource(R.string.tags_discard_body),
        confirmLabel = stringResource(R.string.tags_discard_confirm),
        onConfirm = { askDiscard = false; nav.back() },
        destructive = true,
    )

    vm.finder?.let { finder ->
        TagFinderScreen(
            finder, contentPadding, onClose = vm::closeFinder,
            onApply = {
                vm.applyFound()
                nav.message(res.getString(R.string.tags_find_applied))
            },
        )
        return
    }

    SettingsScaffold(
        stringResource(R.string.menu_edit_tags), contentPadding,
        modifier = Modifier.imePadding(),
        actions = {
            ShadeTextButton(
                stringResource(if (vm.saving) R.string.tags_saving else R.string.tags_save),
                { focus.clearFocus(); vm.save() }, enabled = vm.canSave,
            )
        },
        onBack = leave,
    ) {
        val song = vm.song
        if (vm.loading) {
            item(key = "loading") { TrackListSkeleton() }
            return@SettingsScaffold
        }
        if (song == null) {
            item(key = "gone") {
                EmptyState(R.drawable.ic_error, stringResource(R.string.share_file_gone), stringResource(R.string.tags_unreadable))
            }
            return@SettingsScaffold
        }
        song.problem?.let { p -> item(key = "problem") { SettingsNote(stringResource(messageOf(p)), icon = R.drawable.ic_warning) } }
        item(key = "cover") {
            val folderImage = song.entry.cover.takeIf { it.isNotEmpty() && !song.entry.embeddedCover }
            CoverRow(
                vm.picture, folderImage, if (folderImage != null) R.string.tags_cover_folder else R.string.tags_cover_none,
                enabled = vm.editable, canRemove = vm.picture != null,
                onPick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onRemove = vm::removeCover,
            )
        }
        item(key = "find") {
            SecondaryButton(
                stringResource(R.string.tags_find), { focus.clearFocus(); vm.openFinder() },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), icon = R.drawable.ic_sparkle, enabled = vm.editable,
            )
        }
        item(key = "title") { Field(vm, R.string.tags_title, { it.title }) { d, v -> d.copy(title = v) } }
        item(key = "artists") {
            Field(vm, R.string.tags_artists, { it.artists }, note = stringResource(R.string.tags_artists_note)) { d, v -> d.copy(artists = v) }
        }
        item(key = "album") { Field(vm, R.string.tags_album, { it.album }) { d, v -> d.copy(album = v) } }
        item(key = "albumArtist") { Field(vm, R.string.tags_album_artist, { it.albumArtist }) { d, v -> d.copy(albumArtist = v) } }
        item(key = "numbers") {
            val fields = listOf<@Composable (Modifier) -> Unit>(
                { m -> Field(vm, R.string.tags_track, { it.track }, m, digits = 4) { d, v -> d.copy(track = v) } },
                { m -> Field(vm, R.string.tags_disc, { it.disc }, m, digits = 3) { d, v -> d.copy(disc = v) } },
                { m -> Field(vm, R.string.tags_year, { it.year }, m, digits = 4) { d, v -> d.copy(year = v) } },
            )
            // Three narrow fields don't fit next to each other with large text.
            if (LocalDensity.current.fontScale > 1.3f) Column { fields.forEach { it(Modifier) } }
            else Row(Modifier.padding(horizontal = 14.dp)) { fields.forEach { f -> f(Modifier.weight(1f)) } }
        }
        if (!vm.draft.yearValid) item(key = "year") {
            Text(
                stringResource(R.string.tags_year_invalid), Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall, color = ShadeTheme.extras.error,
            )
        }
        item(key = "genre") { Field(vm, R.string.tags_genre, { it.genre }) { d, v -> d.copy(genre = v) } }
        item(key = "file") {
            val e = song.entry
            val format = e.fileName.substringAfterLast('.', "").uppercase()
            val where = if (e.path.startsWith("/")) e.path else e.fileName
            Text(
                listOf(where, format, formatBytes(LocalContext.current, e.size)).filter { it.isNotEmpty() }.joinToString(" · "),
                Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                style = MaterialTheme.typography.bodySmall, color = ShadeTheme.extras.text3,
            )
        }
    }
}

/** The cover (or what stands in for it) with its buttons. [note] says what is shown when there is no [picture]. */
@Composable
internal fun CoverRow(
    picture: Bitmap?, otherImage: String?, @StringRes note: Int, enabled: Boolean, canRemove: Boolean,
    onPick: () -> Unit, onRemove: () -> Unit,
) {
    val x = ShadeTheme.extras
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val label = stringResource(R.string.tags_cover)
        if (picture != null) {
            val image = remember(picture) { picture.asImageBitmap() }
            Image(image, label, Modifier.size(128.dp).clip(ShadeRadius.cover), contentScale = ContentScale.Crop)
        } else {
            Artwork(otherImage?.let(LocalFormats::fileUrl), size = 128.dp, contentDescription = label)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (picture == null) Text(stringResource(note), style = MaterialTheme.typography.bodySmall, color = x.text2)
            SecondaryButton(stringResource(R.string.tags_cover_pick), onPick, enabled = enabled, horizontalPadding = 16)
            if (canRemove) ShadeTextButton(stringResource(R.string.tags_cover_remove), onRemove, enabled = enabled, destructive = true)
        }
    }
}

@Composable
private fun Field(
    vm: TagEditorViewModel,
    @StringRes label: Int,
    get: (TagDraft) -> String,
    modifier: Modifier = Modifier,
    note: String? = null,
    digits: Int = 0,
    set: (TagDraft, String) -> TagDraft,
) = TagTextField(label, get(vm.draft), { vm.draft = set(vm.draft, it) }, get(vm.guess), vm.editable, modifier, note, digits, narrow = digits > 0)

@Composable
internal fun TagTextField(
    @StringRes label: Int,
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    note: String? = null,
    /** Numbers only, at most this many digits; 0 = text. */
    digits: Int = 0,
    /** One of several fields in a row. */
    narrow: Boolean = false,
) {
    val x = ShadeTheme.extras
    val name = stringResource(label)
    val tight = narrow && LocalDensity.current.fontScale <= 1.3f
    Column(modifier.fillMaxWidth().padding(horizontal = if (tight) 6.dp else 20.dp, vertical = 8.dp)) {
        Text(name, style = MaterialTheme.typography.labelMedium, color = x.text2, maxLines = 2)
        Spacer(Modifier.height(6.dp))
        ShadeTextField(
            value, { v -> onChange(if (digits > 0) v.filter { it in '0'..'9' }.take(digits) else v) },
            hint = hint, label = name, enabled = enabled, clearable = !tight,
            keyboardType = if (digits > 0) KeyboardType.Number else KeyboardType.Text,
        )
        if (note != null) Text(note, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = x.text3)
    }
}

@StringRes
internal fun messageOf(r: SaveResult): Int = when (r) {
    is SaveResult.Saved -> R.string.tags_saved
    SaveResult.Unchanged -> R.string.tags_unchanged
    SaveResult.ChangedMeanwhile -> R.string.tags_changed_meanwhile
    SaveResult.Unsupported -> R.string.tags_unsupported
    SaveResult.Damaged -> R.string.tags_damaged
    SaveResult.NotReadable -> R.string.share_file_gone
    SaveResult.NotWritable -> R.string.tags_not_allowed
    SaveResult.NoSpace -> R.string.tags_no_space
    SaveResult.Failed -> R.string.tags_failed
    SaveResult.RestorePending -> R.string.tags_restore_pending
}
