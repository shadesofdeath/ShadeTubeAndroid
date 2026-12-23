package com.app.shadetube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.shadetube.R
import com.app.shadetube.library.SongSort
import com.app.shadetube.library.TrackSort
import com.app.shadetube.ui.theme.ShadeTheme
import com.app.shadetube.ui.theme.ShadeTubeThemeOf

// The parts Local files and Downloads share: large title, chips, list header with sort, sort sheet.

/** The large title of a list page (the top bar repeats it once it scrolled away). */
@Composable
fun PageTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    val x = ShadeTheme.extras
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(
            title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = x.text1,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) Text(subtitle, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = x.text2)
    }
}

/** One-of-many chips that scroll sideways when the labels are long. */
@Composable
fun ChipTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { i, label -> ShadeFilterChip(label, i == selected, { onSelect(i) }) }
    }
}

/** 60 high: [label] (a button when the list can be sorted) · Shuffle · round Play. */
@Composable
fun SongListHeader(
    label: String,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    onSort: (() -> Unit)? = null,
) {
    val x = ShadeTheme.extras
    val accent = ShadeTheme.accent
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .then(
                        if (onSort != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.library_sort), onClick = onSort)
                        else Modifier,
                    )
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onSort != null) {
                    ShadeIcon(R.drawable.ic_sort, null, tint = x.text2, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(label, style = MaterialTheme.typography.labelLarge, color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        ShadeIconButton(R.drawable.ic_shuffle, stringResource(R.string.action_shuffle), onShuffle, tint = x.text1)
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(accent.accent).clickable(role = Role.Button, onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            ShadeIcon(R.drawable.ic_play, stringResource(R.string.action_play), tint = accent.onAccent, size = 22.dp)
        }
    }
}

@Composable
fun songSortLabel(sort: TrackSort): String = stringResource(
    when (sort) {
        TrackSort.Title -> R.string.collection_sort_title
        TrackSort.Artist -> R.string.collection_sort_artist
        else -> R.string.sort_recently_added
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSortSheet(selected: TrackSort, onSelect: (TrackSort) -> Unit, onDismiss: () -> Unit) {
    ShadeBottomSheet(onDismissRequest = onDismiss) {
        SheetHeader(stringResource(R.string.library_sort))
        SongSort.options.forEach { s ->
            SheetMenuRow(
                when (s) {
                    TrackSort.Title -> R.drawable.ic_music_note
                    TrackSort.Artist -> R.drawable.ic_artist
                    else -> R.drawable.ic_calendar
                },
                songSortLabel(s),
                { onDismiss(); onSelect(s) },
                Modifier.semantics { this.selected = s == selected },
                trailing = { if (s == selected) ShadeIcon(R.drawable.ic_check, null, tint = ShadeTheme.accent.accent, size = 20.dp) },
            )
        }
    }
}

@Preview(widthDp = 412)
@Composable
private fun SongListPreview() {
    ShadeTubeThemeOf {
        Column(Modifier.background(ShadeTheme.extras.surface0)) {
            PageTitle("Local files", subtitle = "887 songs · 2 folders")
            ChipTabs(listOf("Songs", "Albums", "Artists", "Folders"), 0, {})
            SongListHeader("Title", {}, {}, onSort = {})
            TrackRow("Agnus Dei", "Example artist", null, duration = "4:19", tag = "MP3", onMore = {})
        }
    }
}
