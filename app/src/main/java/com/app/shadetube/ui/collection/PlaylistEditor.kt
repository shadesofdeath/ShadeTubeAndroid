package com.app.shadetube.ui.collection

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.app.shadetube.AppGraph
import com.app.shadetube.catalog.Track
import com.app.shadetube.library.CollectionState
import com.app.shadetube.library.HeaderLabel
import com.app.shadetube.library.TrackSort
import com.app.shadetube.playback.QueueSnapshot
import com.app.shadetube.playback.SmartOrder
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.TrackRow
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistEditor(vm: CollectionViewModel, state: CollectionState, smart: Boolean, dismiss: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() }, containerColor = Color(0xff202020),
        contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { !busy || it != SheetValue.Hidden })) {
        if (state.loadingRows > 0) {
            LaunchedEffect(state.rows.size) { vm.loadMore() }
            TextButton(onClick = vm::loadMore) { Text("Loading playlist… Tap to retry") }
            return@ModalBottomSheet
        }
        val header = remember { state.header } ?: return@ModalBottomSheet
        val remote = header.label == HeaderLabel.SpotifyPlaylist
        val rows = remember { state.rows.filterNot { it.recommended } }
        var order by remember { mutableStateOf(rows.indices.toList()) }
        var selected by remember { mutableStateOf(emptySet<Int>()) }
        var name by remember { mutableStateOf(header.title) }
        var cover by remember { mutableStateOf<ByteArray?>(null) }
        var failure by remember { mutableStateOf(false) }
        var coverError by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val changed = remember(name, cover, order) {
            name.trim() != header.title || cover != null || order != rows.indices.toList()
        }
        LaunchedEffect(Unit) {
            if (smart) {
                busy = true
                try {
                    order = withContext(Dispatchers.Default) {
                        SmartOrder.plan(QueueSnapshot(rows, rows.indices.toList()), SmartOrder.snapshot()).order
                    }
                } finally { busy = false }
            }
        }
        fun move(from: Int, to: Int) {
            order = order.toMutableList().apply { add(to, removeAt(from)) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel", color = Color.White) }
            Text(if (smart) "Smart reorder" else "Edit playlist", style = MaterialTheme.typography.titleMedium)
            TextButton(enabled = !busy && !failure && changed && name.isNotBlank() && selected.isEmpty(),
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            check(state.editable)
                            val gone = rows.indices.toSet() - order.toSet()
                            val kept = rows.indices.filterNot { it in gone }
                            if (remote) {
                                val session = AppGraph.session
                                if (order != kept) {
                                    val target = order.iterator()
                                    val desired = rows.indices.map { if (it in gone) it else target.next() }
                                    session.api.reorderPlaylist(vm.id, rows.map { it.uid }, desired)
                                }
                                if (gone.isNotEmpty()) {
                                    val uids = gone.map { rows[it].uid }
                                    check(uids.none { it.isBlank() } && rows.count { it.uid in uids } == gone.size)
                                    check(session.removeFromPlaylist(vm.id, uids))
                                }
                                if (name.trim() != header.title) check(session.renamePlaylist(vm.id, name.trim()))
                                cover?.let {
                                    val status = session.api.uploadCover(vm.id, it)
                                    if (status !in 200..299) {
                                        coverError = "Cover upload failed (HTTP $status). "
                                        failure = true
                                        return@launch
                                    }
                                }
                            } else {
                                AppGraph.library.saveOrder(vm.id, rows, order)
                                if (name.trim() != header.title) AppGraph.library.renamePlaylist(vm.id, name.trim())
                            }
                            vm.setSort(TrackSort.Custom, false)
                            dismiss()
                            vm.retry()
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failure = true }
                        finally { busy = false }
                    }
                }) { Text("Save", color = if (changed && selected.isEmpty() && !failure && !busy) Color(0xff1ed760) else Color.Gray) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failure) TextButton(onClick = { dismiss(); vm.retry() }) {
            Text(coverError + "Save incomplete. Some changes may have applied. Reload playlist")
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (remote && state.owned) SpotifyCover(vm.id, draft = { cover = it }) {
                Artwork(header.images, 104.dp)
            }
            TextField(value = name, onValueChange = { name = it }, singleLine = true,
                enabled = !busy && !failure && (!remote || state.owned), label = { Text("Playlist name") })
        }
        TextButton(enabled = !busy && selected.isNotEmpty(), onClick = {
            order = order.filterNot { it in selected }
            selected = emptySet()
        }) { Text(if (selected.isEmpty()) "Select songs to remove" else "Remove selected (${selected.size})") }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            itemsIndexed(order, key = { _, key -> key }) { i, key ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(key in selected, { selected = if (it) selected + key else selected - key }, enabled = !busy)
                    Column(Modifier.weight(1f)) {
                        Text(rows[key].name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(rows[key].artistLine, maxLines = 1, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled = !busy && i > 0, onClick = { move(i, i - 1) }) { Text("↑") }
                    TextButton(enabled = !busy && i < order.lastIndex, onClick = { move(i, i + 1) }) { Text("↓") }
                }
            }
        }
    }
}

@Composable
internal fun SongSuggestions(id: String, state: CollectionState, actions: CollectionActions) {
    var round by remember(id) { mutableIntStateOf(0) }
    var tracks by remember(id) { mutableStateOf<List<Track>?>(null) }
    var refreshing by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id, state.rows, round) {
        val own = state.rows.filterNot { it.recommended }
        val exclude = state.rows.mapTo(hashSetOf()) { it.id }
        val previous = tracks.orEmpty().map { it.id }.toSet()
        refreshing = true
        tracks = try {
            withContext(Dispatchers.Default) {
                AppGraph.recommender.recommend(id, own).distinctBy { it.id }
                    .filterNot { it.id in exclude }.shuffled().sortedBy { it.id in previous }.take(6)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
        refreshing = false
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
        Text("Recommended Songs", Modifier.padding(horizontal = 16.dp), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Text("Based on the songs in this playlist", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Color.LightGray,
            style = MaterialTheme.typography.bodySmall)
        if (tracks == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (tracks?.isEmpty() == true) Text("No suggestions available", Modifier.padding(16.dp), color = Color.LightGray)
        tracks.orEmpty().forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackRow(t.copy(recommended = false), onClick = {
                        val list = tracks.orEmpty()
                        val index = list.indexOf(t)
                        if (index >= 0) AppGraph.playerControls.playContext(list, index, "", "Recommended Songs")
                    })
                }
                if (state.editable) TextButton(onClick = { actions.onAddRecommended(t) }) { Text("⊕", color = Color.LightGray, style = MaterialTheme.typography.headlineSmall) }
            }
        }
        Button(onClick = { round++ }, enabled = tracks != null && !refreshing, modifier = Modifier.align(Alignment.CenterHorizontally),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text(if (refreshing) "Refreshing…" else "Refresh") }
    }
}
