package com.app.shadetube.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.catalog.Playlist
import com.app.shadetube.catalog.Track
import com.app.shadetube.library.AddToPlaylistResult
import com.app.shadetube.library.RemoveTracksResult
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.ArtworkKind
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.ui.nav.LocalNavigator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val LIKES = "blank:likes"

private suspend fun membership(id: String, t: Track): List<Track> {
    if (id == LIKES) return if (AppGraph.library.isLiked(t.id)) listOf(t) else emptyList()
    if (!id.startsWith("spotify:playlist:")) return AppGraph.library.playlistTracks(id).orEmpty().filter { it.id == t.id }
    var offset = 0
    while (true) {
        val page = AppGraph.session.api.playlistTracks(id, offset, 100).page
        val found = page.items.filter { it.id == t.id }
        if (found.isNotEmpty() || !page.hasMore) return found
        check(page.next > offset)
        offset = page.next
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavedInSheet(track: Track, dismiss: () -> Unit) {
    val nav = LocalNavigator.current
    val green = Color(0xff1ed760)
    val targets = remember(track.id) {
        listOf(Playlist(id = LIKES, name = "Liked Songs", countKnown = false)) + AppGraph.playlistActions.addTargets()
    }
    val known = remember(track.id) { mutableStateMapOf<String, List<Track>>() }
    val changes = remember(track.id) { mutableStateMapOf<String, Boolean>() }
    var query by remember { mutableStateOf("") }
    var sorted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(track.id) {
        for (p in targets) {
            try { known[p.id] = membership(p.id, track) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Some playlists could not be checked." }
        }
    }
    fun save() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                for ((id, add) in changes.toMap()) {
                    if (id == LIKES) {
                        AppGraph.library.setLiked(track, add)
                        check(AppGraph.library.isLiked(track.id) == add)
                    } else if (add) {
                        val result = AppGraph.playlistActions.addToPlaylist(id, listOf(track))
                        check(result is AddToPlaylistResult.Added || result is AddToPlaylistResult.AlreadyInList)
                    } else {
                        check(AppGraph.playlistActions.removeFromPlaylist(id, known.getValue(id).take(1)) == RemoveTracksResult.Removed)
                    }
                    changes.remove(id)
                    if (add) known.remove(id) else known[id] = emptyList()
                }
                dismiss()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Save incomplete. Reopen to check changes." }
            finally { busy = false }
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy) dismiss() }, containerColor = Color(0xff202020),
        contentColor = Color.White, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { !busy || it != SheetValue.Hidden })) {
        Column(Modifier.fillMaxHeight(.94f).padding(horizontal = 16.dp).imePadding()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = dismiss, enabled = !busy) { Text("Cancel", color = Color.White) }
                TextButton(onClick = ::save, enabled = !busy) { Text("Done", color = Color.White) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saved in", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                TextButton(enabled = !busy && changes.isEmpty(), onClick = { dismiss(); nav.showNewPlaylist(listOf(track)) }) {
                    Text("New playlist", color = green)
                }
            }
            if (error.isNotEmpty()) Text(error, color = Color.LightGray)
            @Composable fun target(p: Playlist) {
                val entries = known[p.id]
                val saved = !entries.isNullOrEmpty()
                val checked = changes[p.id] ?: saved
                Row(Modifier.fillMaxWidth().height(66.dp).clickable(enabled = !busy && entries != null) {
                    if (checked != saved) changes.remove(p.id) else changes[p.id] = !checked
                }, verticalAlignment = Alignment.CenterVertically) {
                    if (p.id == LIKES) Box(Modifier.size(48.dp).background(Color(0xff6441ef), RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                        ShadeIcon(R.drawable.ic_heart_filled, null, tint = Color.White)
                    } else Artwork(p.images, 48.dp, kind = ArtworkKind.Playlist)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
                        if (p.countKnown) Text("${p.totalTracks} songs", color = Color.LightGray, fontSize = 13.sp)
                    }
                    if (entries == null) Text("…") else Box(Modifier.size(24.dp).background(if (checked) green else Color.DarkGray, CircleShape), contentAlignment = Alignment.Center) {
                        ShadeIcon(if (checked) R.drawable.ic_check else R.drawable.ic_plus, if (checked) "Selected" else "Select",
                            tint = if (checked) Color.Black else Color.White, size = 18.dp)
                    }
                }
            }
            val results = targets.filter { it.name.contains(query, true) }.let { if (sorted) it.sortedBy { p -> p.name.lowercase() } else it }
            val (saved, other) = results.partition { !known[it.id].isNullOrEmpty() }
            LazyColumn(Modifier.weight(1f)) {
                items(saved, key = { it.id }) { target(it) }
                item("filter") {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(query, { query = it }, Modifier.weight(1f), placeholder = { Text("Find playlist") }, singleLine = true)
                        TextButton(onClick = { sorted = !sorted }) { Text(if (sorted) "A–Z" else "Sort") }
                    }
                }
                items(other, key = { it.id }) { target(it) }
            }
            Button(onClick = ::save, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally).padding(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = green, contentColor = Color.Black)) {
                Text(if (busy) "Saving…" else "Done", fontWeight = FontWeight.Bold)
            }
        }
    }
}
