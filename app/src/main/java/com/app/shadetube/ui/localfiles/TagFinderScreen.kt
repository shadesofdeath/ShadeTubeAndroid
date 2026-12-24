package com.app.shadetube.ui.localfiles

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.app.shadetube.R
import com.app.shadetube.catalog.coverArt
import com.app.shadetube.localfiles.tags.TagField
import com.app.shadetube.localfiles.tags.TagLookup
import com.app.shadetube.localfiles.tags.TagMatch
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.EmptyState
import com.app.shadetube.ui.components.PrimaryButton
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.ui.components.ShadeTextButton
import com.app.shadetube.ui.components.ShadeTextField
import com.app.shadetube.ui.components.TrackListSkeleton
import com.app.shadetube.ui.components.formatDuration
import com.app.shadetube.ui.components.urlFor
import com.app.shadetube.ui.settings.SettingsNote
import com.app.shadetube.ui.settings.SettingsScaffold
import com.app.shadetube.ui.theme.ShadeMono
import com.app.shadetube.ui.theme.ShadeRadius
import com.app.shadetube.ui.theme.ShadeTheme
import kotlin.math.abs

/** "Find automatically" in front of the tag editor's form: the search with its results, then current → new. */
@Composable
fun TagFinderScreen(finder: TagFinder, contentPadding: PaddingValues, onClose: () -> Unit, onApply: () -> Unit) {
    val back = { if (!finder.back()) onClose() }
    BackHandler(onBack = back)
    val chosen = finder.chosen
    if (chosen == null) {
        SettingsScaffold(stringResource(R.string.tags_find), contentPadding, Modifier.imePadding(), onBack = back) { search(finder) }
    } else {
        SettingsScaffold(
            stringResource(R.string.tags_find_compare), contentPadding, onBack = back,
            actions = { ShadeTextButton(stringResource(R.string.tags_find_apply), onApply, enabled = finder.canApply) },
        ) { comparison(finder, chosen) }
    }
}

private fun LazyListScope.search(finder: TagFinder) {
    item(key = "form") {
        val focus = LocalFocusManager.current
        val go = { focus.clearFocus(); finder.search() }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label(R.string.tags_title)
            ShadeTextField(finder.title, { finder.title = it }, label = stringResource(R.string.tags_title), onDone = go)
            Label(R.string.tags_artists)
            ShadeTextField(finder.artist, { finder.artist = it }, label = stringResource(R.string.tags_artists), onDone = go)
            PrimaryButton(
                stringResource(R.string.tags_find_search), go, Modifier.fillMaxWidth().padding(top = 8.dp), icon = R.drawable.ic_search,
                enabled = finder.title.isNotBlank(), loading = finder.phase == TagFinder.Phase.Searching,
            )
        }
    }
    when (finder.phase) {
        TagFinder.Phase.Start -> item(key = "note") { SettingsNote(stringResource(R.string.tags_find_note)) }
        TagFinder.Phase.Searching -> item(key = "searching") { TrackListSkeleton() }
        TagFinder.Phase.Offline -> item(key = "offline") { SettingsNote(stringResource(R.string.tags_find_offline), icon = R.drawable.ic_warning) }
        TagFinder.Phase.Busy -> item(key = "busy") { SettingsNote(stringResource(R.string.tags_find_busy), icon = R.drawable.ic_warning) }
        TagFinder.Phase.Results -> {
            if (finder.results.isEmpty()) item(key = "none") {
                EmptyState(R.drawable.ic_search, stringResource(R.string.tags_find_empty_title), stringResource(R.string.tags_find_empty_body))
            }
            itemsIndexed(finder.results, key = { _, m -> m.release.recordingId + "|" + m.release.releaseGroupId }) { _, m ->
                ResultRow(m) { finder.choose(m) }
            }
        }
    }
}

@Composable
private fun ResultRow(m: TagMatch, onClick: () -> Unit) {
    val x = ShadeTheme.extras
    val r = m.release
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(remember(r) { coverArt(r.releaseGroupId).urlFor(200) }, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, style = MaterialTheme.typography.titleSmall, color = x.text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(r.artistLine, style = MaterialTheme.typography.bodySmall, color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val album = listOf(r.album, if (r.year > 0) r.year.toString() else "", r.comment).filter { it.isNotEmpty() }.joinToString(" · ")
            if (album.isNotEmpty()) Text(album, style = MaterialTheme.typography.bodySmall, color = x.text3, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val diff = m.lengthDiffMs
            if (diff != null && abs(diff) > TagLookup.LENGTH_SHOWN_MS) Text(
                stringResource(R.string.tags_find_length, (if (diff > 0) "+" else "−") + formatDuration(abs(diff).toLong())),
                style = MaterialTheme.typography.bodySmall, color = x.text2,
            )
            if (m.strong) Row(verticalAlignment = Alignment.CenterVertically) {
                ShadeIcon(R.drawable.ic_check, null, tint = ShadeTheme.accent.accent, size = 14.dp)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.tags_find_good), style = MaterialTheme.typography.labelMedium, color = ShadeTheme.accent.accent)
            }
        }
        if (r.lengthMs > 0) {
            Spacer(Modifier.width(12.dp))
            Text(formatDuration(r.lengthMs.toLong()), style = ShadeMono.small, color = x.text3)
        }
    }
}

private fun LazyListScope.comparison(finder: TagFinder, chosen: TagMatch) {
    val changes = finder.changes
    val cover = finder.cover
    if (chosen.release.releaseGroupId.isNotEmpty()) item(key = "cover") {
        val x = ShadeTheme.extras
        if (cover != null) TickRow(R.string.tags_cover, finder.coverTicked, finder::toggleCover) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (finder.currentCover != null) Picture(finder.currentCover) else Artwork(null, size = 72.dp)
                ShadeIcon(R.drawable.ic_chevron_right, null, Modifier.padding(horizontal = 8.dp), tint = x.text3)
                Picture(cover.shown)
            }
        } else Text(
            stringResource(if (finder.coverLoading) R.string.tags_find_cover_loading else R.string.tags_find_cover_none),
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp), style = MaterialTheme.typography.bodyMedium, color = x.text2,
        )
    }
    if (changes == null) {
        item(key = "loading") { TrackListSkeleton() }
        return
    }
    if (changes.isEmpty()) item(key = "same") { SettingsNote(stringResource(R.string.tags_find_same)) }
    itemsIndexed(changes, key = { _, c -> c.field.name }) { _, c ->
        val x = ShadeTheme.extras
        TickRow(labelOf(c.field), c.field in finder.ticked, { finder.toggle(c.field) }) {
            Text(c.old.ifEmpty { stringResource(R.string.tags_find_empty_value) }, style = MaterialTheme.typography.bodyMedium, color = x.text3)
            Text("→ " + c.new, style = MaterialTheme.typography.bodyLarge, color = x.text1)
        }
    }
}

@Composable
internal fun TickRow(@StringRes label: Int, checked: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) =
    TickRow(stringResource(label), checked, onToggle, content)

@Composable
internal fun TickRow(label: String, checked: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val x = ShadeTheme.extras
    val accent = ShadeTheme.accent
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked, onCheckedChange = null,
            colors = CheckboxDefaults.colors(checkedColor = accent.accent, checkmarkColor = accent.onAccent, uncheckedColor = x.text2),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = x.text2)
            content()
        }
    }
}

@Composable
internal fun Picture(b: Bitmap) {
    val image = remember(b) { b.asImageBitmap() }
    Image(image, null, Modifier.size(72.dp).clip(ShadeRadius.cover), contentScale = ContentScale.Crop)
}

@Composable
internal fun Label(@StringRes text: Int) =
    Text(stringResource(text), style = MaterialTheme.typography.labelMedium, color = ShadeTheme.extras.text2)

@StringRes
internal fun labelOf(f: TagField): Int = when (f) {
    TagField.Title -> R.string.tags_title
    TagField.Artists -> R.string.tags_artists
    TagField.Album -> R.string.tags_album
    TagField.AlbumArtist -> R.string.tags_album_artist
    TagField.Track -> R.string.tags_track
    TagField.Disc -> R.string.tags_disc
    TagField.Year -> R.string.tags_year
    TagField.Genre -> R.string.tags_genre
}
