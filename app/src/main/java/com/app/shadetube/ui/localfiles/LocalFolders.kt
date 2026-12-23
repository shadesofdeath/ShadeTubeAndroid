package com.app.shadetube.ui.localfiles

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.SettingsStore
import com.app.shadetube.localfiles.LocalGroups
import com.app.shadetube.localfiles.LocalLibraryState
import com.app.shadetube.localfiles.LocalPaths
import com.app.shadetube.localfiles.LocalPlatform
import com.app.shadetube.ui.components.LinearProgress
import com.app.shadetube.ui.components.ShadeDialog
import com.app.shadetube.ui.components.ShadeIconButton
import com.app.shadetube.ui.components.ShadeTextButton
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.settings.SettingsRow
import com.app.shadetube.ui.theme.ShadeMono
import com.app.shadetube.ui.theme.ShadeTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** A listed folder: the stored value (tree URI / path), a readable name and location, its song count. */
data class LocalFolderRow(val folder: String, val name: String, val location: String, val songs: Int, val unavailable: Boolean)

/** The local library's folders (SAF trees), managed in Settings › Local files. */
object LocalFolders {
    val rows: Flow<List<LocalFolderRow>>
        get() = combine(SettingsStore.flow.map { it.localFolders }, AppGraph.localLibrary.flow) { list, st ->
            list.map { f ->
                val location = LocalGroups.locationOf(f)
                LocalFolderRow(
                    folder = f,
                    name = LocalPaths.nameOf(location).ifEmpty { location },
                    location = location,
                    songs = st.entries.count { LocalPaths.isUnder(it.path, f) },
                    unavailable = AppGraph.localLibrary.folderUnavailable(f),
                )
            }
        }.flowOn(AppDispatchers.cpu)

    /** After ACTION_OPEN_DOCUMENT_TREE: keeps the grant and adds the folder (false = already covered / not stored). */
    fun add(uri: Uri): Boolean {
        LocalPlatform.takeTreePermission(AppGraph.context, uri)
        // Not added (a listed folder covers it): the grant is kept, the same tree may be listed already.
        return AppGraph.localLibrary.addFolder(uri.toString())
    }

    fun remove(folder: String) {
        AppGraph.localLibrary.removeFolder(folder)
        if (LocalPaths.isTreeUri(folder)) LocalPlatform.releaseTreePermission(AppGraph.context, folder)
    }
}

/** Opens the system folder picker and adds the picked folder. */
@Composable
internal fun rememberAddFolder(): () -> Unit {
    val nav = LocalNavigator.current
    val alreadyCovered = stringResource(R.string.localfiles_folder_covered)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && !LocalFolders.add(uri)) nav.message(alreadyCovered)
    }
    return { runCatching { picker.launch(null) } }
}

@Composable
internal fun LocalFolderItem(f: LocalFolderRow, onRemove: () -> Unit) {
    SettingsRow(
        f.name, icon = if (f.unavailable) R.drawable.ic_warning else R.drawable.ic_folder,
        subtitle = (if (f.unavailable) stringResource(R.string.localfiles_folder_unavailable) else f.location) + "\n" +
            pluralStringResource(R.plurals.localfiles_songs, f.songs, f.songs),
        trailing = {
            ShadeIconButton(R.drawable.ic_close, stringResource(R.string.localfiles_remove_folder_cd), onRemove, tint = ShadeTheme.extras.text2)
        },
    )
}

@Composable
internal fun RemoveFolderDialog(f: LocalFolderRow, onDismiss: () -> Unit) {
    ShadeDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.localfiles_remove_title),
        text = stringResource(R.string.localfiles_remove_body, f.name),
        confirmLabel = stringResource(R.string.localfiles_remove),
        onConfirm = { onDismiss(); LocalFolders.remove(f.folder) },
        destructive = true,
    )
}

/**
 * Access to the device's music files: a button to allow it, or to open the system settings once it was denied. Granted:
 * nothing, or an "Allowed" row with [showGranted].
 */
@Composable
internal fun AudioPermissionRow(showGranted: Boolean = false) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(LocalPlatform.hasAudioPermission(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        granted = LocalPlatform.hasAudioPermission(context)
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
        if (ok) AppGraph.localLibrary.requestRescan()
    }
    if (granted) {
        if (showGranted) {
            SettingsRow(stringResource(R.string.perm_audio_title), icon = R.drawable.ic_lock, value = stringResource(R.string.settings_perm_allowed))
        }
        return
    }
    SettingsRow(
        stringResource(R.string.perm_audio_title), icon = R.drawable.ic_lock,
        subtitle = stringResource(if (denied) R.string.perm_denied_body else R.string.localfiles_permission_sub),
        trailing = {
            if (denied) {
                ShadeTextButton(stringResource(R.string.perm_open_settings), {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                })
            } else {
                ShadeTextButton(stringResource(R.string.perm_allow), { launcher.launch(LocalPlatform.audioPermission) })
            }
        },
    )
}

/** "Scanning…", files read / files to read and a bar. */
@Composable
internal fun ScanProgress(lib: LocalLibraryState) {
    val x = ShadeTheme.extras
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.local_scanning), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = x.text1)
            if (lib.scanTotal > 0) Text("${lib.scanDone} / ${lib.scanTotal}", style = ShadeMono.small, color = x.text2)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgress(if (lib.scanTotal > 0) lib.scanDone.toFloat() / lib.scanTotal else null, height = 3.dp)
    }
}
