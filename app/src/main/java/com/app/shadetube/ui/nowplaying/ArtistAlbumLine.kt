@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.app.shadetube.ui.nowplaying

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.catalog.Track
import com.app.shadetube.catalog.isLocalId
import com.app.shadetube.library.Destination
import com.app.shadetube.ui.components.ShadeBottomSheet
import com.app.shadetube.ui.components.SheetHeader
import com.app.shadetube.ui.components.SheetMenuRow
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.nav.Screen
import com.app.shadetube.ui.theme.ShadeTheme

/** The artists of [t] that have a page (local files and plain-text credits have none). */
internal fun linkedArtists(t: Track): List<ArtistRef> =
    t.artists.filter { it.name.isNotEmpty() && it.id.isNotEmpty() && !isLocalId(it.id) }.distinctBy { it.id }

/** The album of [t] has a page. */
internal fun hasAlbumPage(t: Track): Boolean = t.album.name.isNotEmpty() && t.album.id.isNotEmpty() && !isLocalId(t.album.id)

/** Widths of the two parts of "artist · album" in [max] px: both whole if they fit, else the album keeps 40 % at most. */
internal fun splitLine(first: Int, second: Int, max: Int): Pair<Int, Int> {
    if (first + second <= max) return first to second
    val b = minOf(second, maxOf(max * 2 / 5, max - first))
    return minOf(first, max - b) to b
}

/**
 * "Artist · Album" under the title. Each part that has a page opens it (several artists: a list to choose from); an
 * episode's show opens the show. Parts without a page are plain grey text.
 */
@Composable
internal fun ArtistAlbumLine(t: Track, kind: ItemKind) {
    val nav = LocalNavigator.current
    var choose by remember(t.id) { mutableStateOf(false) }
    val artists = remember(t) { linkedArtists(t) }
    val feed = remember(t.id, kind) {
        if (kind == ItemKind.Episode) AppGraph.podcasts.episodeFor(t.id)?.feedUrl.orEmpty() else ""
    }
    val onArtist: (() -> Unit)? = when {
        feed.isNotEmpty() -> ({ nav.navigate(Screen.PodcastShow(feed)) })
        artists.size == 1 -> ({ nav.open(Destination.Artist(artists[0].id)) })
        artists.size > 1 -> ({ choose = true })
        else -> null
    }
    val onAlbum: (() -> Unit)? = if (kind != ItemKind.Episode && hasAlbumPage(t)) ({ nav.open(Destination.Album(t.album.id)) }) else null
    // An episode's "album" is its show again.
    val album = t.album.name.takeIf { it != t.artistLine }.orEmpty()
    val artist = t.artistLine
    Layout(
        content = {
            if (artist.isNotEmpty()) {
                LinePart(artist, strong = true, label = if (feed.isEmpty()) stringResource(R.string.menu_go_to_artist) else null, onClick = onArtist)
            }
            if (album.isNotEmpty()) {
                LinePart(
                    if (artist.isEmpty()) album else " · $album", strong = false,
                    label = stringResource(R.string.menu_go_to_album), onClick = onAlbum,
                )
            }
        },
    ) { parts, c ->
        // The parts are 48dp high to tap, but the line only takes the height of its text plus a little.
        val hidden = 8.dp.roundToPx()
        val want = parts.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val widths = if (want.size == 2) splitLine(want[0], want[1], c.maxWidth).toList() else want.map { minOf(it, c.maxWidth) }
        val placed = parts.mapIndexed { i, m -> m.measure(Constraints(maxWidth = widths[i])) }
        val height = placed.maxOfOrNull { it.height } ?: 0
        layout(c.maxWidth, (height - 2 * hidden).coerceAtLeast(0)) {
            var left = 0
            placed.forEach {
                it.place(left, -hidden)
                left += it.width
            }
        }
    }
    if (choose) {
        ShadeBottomSheet(onDismissRequest = { choose = false }) {
            SheetHeader(stringResource(R.string.menu_go_to_artist))
            artists.forEach { a ->
                SheetMenuRow(R.drawable.ic_artist, a.name, onClick = {
                    choose = false
                    nav.open(Destination.Artist(a.id))
                })
            }
        }
    }
}

@Composable
private fun LinePart(text: String, strong: Boolean, label: String?, onClick: (() -> Unit)?) {
    val x = ShadeTheme.extras
    val link = strong && onClick != null
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium.let { if (link) it.copy(fontWeight = FontWeight.SemiBold) else it },
            color = if (link) x.text1 else x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
