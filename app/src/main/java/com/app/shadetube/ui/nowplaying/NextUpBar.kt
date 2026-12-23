package com.app.shadetube.ui.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.shadetube.R
import com.app.shadetube.catalog.Track
import com.app.shadetube.core.RepeatMode
import com.app.shadetube.playback.QueueSnapshot
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.ArtworkKind
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.ui.components.urlFor
import com.app.shadetube.ui.theme.PillShape
import com.app.shadetube.ui.theme.ShadeRadius
import com.app.shadetube.ui.theme.ShadeTheme

/** The Lyrics button of [NextUpBar]: [Missing] is dimmed but still opens the panel, which says why. */
internal enum class LyricsButton { Hidden, Available, Missing }

internal fun lyricsButton(kind: ItemKind, lyrics: LyricsUi): LyricsButton = when {
    kind != ItemKind.Song && kind != ItemKind.LocalFile -> LyricsButton.Hidden
    lyrics is LyricsUi.Loaded || lyrics is LyricsUi.Loading -> LyricsButton.Available
    else -> LyricsButton.Missing
}

/** Height of [NextUpBar]: 60dp, more when the text is large. */
@Composable
internal fun nextUpBarHeight(): Dp = with(LocalDensity.current) { maxOf(60.dp, 16.sp.toDp() + 20.sp.toDp() + 12.dp) }

/**
 * The closed panel of Now Playing: what plays next (opens the queue) and a Lyrics button. The next item is the player's
 * own choice ([QueueSnapshot.next]); without one the bar just says "Queue".
 */
@Composable
internal fun NextUpBar(
    queue: QueueSnapshot,
    lyrics: LyricsButton,
    onQueue: () -> Unit,
    onLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val x = ShadeTheme.extras
    val next = queue.next
    Row(
        modifier.fillMaxWidth().height(nextUpBarHeight()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .height(nextUpBarHeight())
                .clip(ShadeRadius.cover)
                .clickable(onClickLabel = stringResource(R.string.np_open_queue), role = Role.Button, onClick = onQueue)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (next == null) {
                Box(Modifier.size(44.dp).clip(ShadeRadius.cover).background(x.surface3), contentAlignment = Alignment.Center) {
                    ShadeIcon(R.drawable.ic_queue, null, tint = x.text2, size = 22.dp)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.queue_title), style = MaterialTheme.typography.titleSmall, color = x.text1,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            } else {
                NextItem(next, repeating = queue.repeat == RepeatMode.One)
            }
        }
        if (lyrics != LyricsButton.Hidden) {
            val missing = lyrics == LyricsButton.Missing
            val none = stringResource(R.string.lyrics_not_found_title)
            val color = if (missing) x.text2 else x.text1
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(max = 160.dp)
                    .clip(PillShape)
                    .background(if (missing) x.surface2 else x.surface3)
                    .clickable(role = Role.Button, onClick = onLyrics)
                    .semantics(mergeDescendants = true) { if (missing) stateDescription = none }
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShadeIcon(R.drawable.ic_lyrics, null, tint = color, size = 20.dp)
                Text(
                    stringResource(R.string.player_tab_lyrics), style = MaterialTheme.typography.labelLarge, color = color,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun NextItem(t: Track, repeating: Boolean) {
    val x = ShadeTheme.extras
    val px = with(LocalDensity.current) { 44.dp.roundToPx() }
    val url = remember(t.album.images, px) { t.album.images.urlFor(px) }
    Artwork(
        url, size = 44.dp,
        kind = when (itemKindOf(t)) {
            ItemKind.Station -> ArtworkKind.Radio
            ItemKind.Episode -> ArtworkKind.Podcast
            else -> ArtworkKind.Track
        },
    )
    Spacer(Modifier.width(12.dp))
    Column {
        Text(
            stringResource(if (repeating) R.string.np_repeat_one else R.string.player_tab_queue),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp), color = x.text2,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOf(t.name, t.artistLine).filter { it.isNotEmpty() }.joinToString(" · "),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp), color = x.text1,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
