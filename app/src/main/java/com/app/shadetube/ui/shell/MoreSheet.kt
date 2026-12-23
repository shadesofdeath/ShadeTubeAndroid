package com.app.shadetube.ui.shell

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.podcasts.Podcasts
import com.app.shadetube.ui.components.BadgeDot
import com.app.shadetube.ui.components.CountBadge
import com.app.shadetube.ui.components.ProgressRing
import com.app.shadetube.ui.components.ShadeBottomSheet
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.ui.components.SheetDivider
import com.app.shadetube.ui.nav.BroadcastTab
import com.app.shadetube.ui.nav.Screen
import com.app.shadetube.ui.settings.formatBytes
import com.app.shadetube.ui.theme.ShadeTheme
import com.app.shadetube.ui.theme.ShadeTubeThemeOf

/** The nav bar's More menu: local files, downloads, radio, podcasts and settings, each with its current state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoreSheet(newDownload: Boolean, onOpen: (Screen) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val local by AppGraph.localLibrary.flow.collectAsStateWithLifecycle()
    val downloads by AppGraph.downloads.state.collectAsStateWithLifecycle()
    val newEpisodes by Podcasts.store.newEpisodeCount.collectAsStateWithLifecycle()
    val songs = local.tracks.size
    ShadeBottomSheet(onDismissRequest = onDismiss) {
        MoreMenu(
            localSub = if (songs > 0) pluralStringResource(R.plurals.localfiles_songs, songs, songs)
            else stringResource(R.string.localfiles_empty_title),
            downloadsSub = when {
                downloads.activeCount > 0 -> pluralStringResource(R.plurals.profile_downloads_active, downloads.activeCount, downloads.activeCount)
                downloads.totalBytes > 0 -> formatBytes(context, downloads.totalBytes)
                else -> stringResource(R.string.downloads_empty_title)
            },
            downloadProgress = activeDownloadProgress(),
            newDownload = newDownload,
            newEpisodes = newEpisodes,
            onOpen = onOpen,
        )
    }
}

@Composable
private fun MoreMenu(
    localSub: String,
    downloadsSub: String,
    downloadProgress: Float?,
    newDownload: Boolean,
    newEpisodes: Int,
    onOpen: (Screen) -> Unit,
) {
    // Scrolls on short windows (landscape phones) and with large fonts.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        MoreRow(R.drawable.ic_folder, stringResource(R.string.local_title), localSub, { onOpen(Screen.LocalFiles) })
        MoreRow(R.drawable.ic_download, stringResource(R.string.downloads_title), downloadsSub, { onOpen(Screen.Downloads) }) {
            if (downloadProgress != null) ProgressRing(downloadProgress, size = 24.dp)
            else if (newDownload) {
                val newCd = stringResource(R.string.nav_new_badge_cd)
                BadgeDot(Modifier.semantics { contentDescription = newCd }, size = 8.dp)
            }
        }
        SheetDivider(Modifier.padding(horizontal = 20.dp))
        MoreRow(
            R.drawable.ic_radio, stringResource(R.string.radio_title), stringResource(R.string.more_radio_sub),
            { onOpen(Screen.Broadcast(BroadcastTab.Radio)) },
        )
        MoreRow(
            R.drawable.ic_podcast, stringResource(R.string.broadcast_tab_podcasts),
            stringResource(if (newEpisodes > 0) R.string.broadcast_podcast_new_episodes else R.string.more_podcasts_sub),
            { onOpen(Screen.Broadcast(BroadcastTab.Podcasts)) },
        ) {
            if (newEpisodes > 0) CountBadge(newEpisodes)
        }
        SheetDivider(Modifier.padding(horizontal = 20.dp))
        MoreRow(
            R.drawable.ic_settings, stringResource(R.string.settings_title), stringResource(R.string.more_settings_sub),
            { onOpen(Screen.Settings()) },
        )
    }
}

/** 64 high: icon 22 on a 40 surface3 tile, title + second line, optional state at the end. */
@Composable
private fun MoreRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val x = ShadeTheme.extras
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(x.surface3), contentAlignment = Alignment.Center) {
            ShadeIcon(icon, null, tint = x.text1, size = 22.dp)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = x.text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = x.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Preview(widthDp = 412)
@Composable
private fun MoreMenuPreview() {
    ShadeTubeThemeOf {
        Box(Modifier.background(ShadeTheme.extras.surface2)) {
            MoreMenu("887 songs", "3 downloading", 0.64f, newDownload = false, newEpisodes = 4, onOpen = {})
        }
    }
}
