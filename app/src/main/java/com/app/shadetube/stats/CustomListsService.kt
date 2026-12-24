package com.app.shadetube.stats

import com.app.shadetube.catalog.Track
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.Files
import com.app.shadetube.core.Log
import com.app.shadetube.core.Paths
import com.app.shadetube.core.appScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * The user's own smart playlists ([CustomList], kept in `custom-lists.json`) and their songs, rebuilt on a worker when
 * a list is saved or deleted (at once), and when the listening history, the liked songs or the blocklist change
 * (callers: [refresh]; the history is watched here), coalesced over [SETTLE_MS].
 */
@OptIn(FlowPreview::class)
class CustomListsService(
    private val stats: ListenStats,
    /** The liked songs ([SmartListsService.likedSongs]). */
    private val liked: () -> List<Track>,
    private val blocked: (Track) -> Boolean = { false },
    private val file: () -> File = { File(Paths.appData, "custom-lists.json") },
    private val scope: CoroutineScope = appScope,
    private val nowUnix: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val defsFlow = MutableStateFlow<List<CustomList>>(emptyList())
    private val listsFlow = MutableStateFlow<List<SmartList>>(emptyList())
    private val readyFlow = MutableStateFlow(false)
    private val loadedFlow = MutableStateFlow(false)
    /** < 0: rebuild at once; > 0: after [SETTLE_MS]. Every change is a new value. */
    private val trigger = MutableStateFlow(-1L)
    private val writeLock = Mutex()
    private var started = false

    /** The definitions, newest first. */
    val defs: StateFlow<List<CustomList>> = defsFlow.asStateFlow()

    /** Their songs, in [defs] order ([SmartList.id] = `custom:<id>`). */
    val lists: StateFlow<List<SmartList>> = listsFlow.asStateFlow()

    /** The definitions file has been read. */
    val loaded: StateFlow<Boolean> = loadedFlow.asStateFlow()

    /** The first build has landed. */
    val ready: StateFlow<Boolean> = readyFlow.asStateFlow()

    fun find(smartId: String): SmartList? = listsFlow.value.firstOrNull { it.id == smartId }
    fun def(id: String): CustomList? = defsFlow.value.firstOrNull { it.id == id }

    /** Loads the file and starts watching. Cheap to call often. */
    @Synchronized
    fun ensure() {
        if (started) return
        started = true
        scope.launch {
            val read = withContext(AppDispatchers.io) { CustomLists.fromFile(Files.readJson(file())) }
            // Lists saved before the file was read are kept.
            defsFlow.value = defsFlow.value + read.filter { r -> defsFlow.value.none { it.id == r.id } }
            loadedFlow.value = true
            scope.launch { stats.version.drop(1).collect { refresh() } }
            trigger.debounce { if (it < 0) 0 else SETTLE_MS }.collectLatest { rebuild() }
        }
    }

    /** Rebuild soon (history, liked songs or blocklist changed). */
    fun refresh() {
        trigger.value = (trigger.value and Long.MAX_VALUE) + 1
    }

    private fun rebuildNow() {
        trigger.value = -(System.nanoTime() and Long.MAX_VALUE) - 1
    }

    /** Adds or replaces [list] (a new one gets an id and its creation time); returns the saved one. */
    fun save(list: CustomList): CustomList {
        val saved = if (list.id.isEmpty()) list.copy(id = UUID.randomUUID().toString().take(8), createdAt = nowUnix()) else list
        defsFlow.value = listOf(saved) + defsFlow.value.filter { it.id != saved.id }
        persist()
        rebuildNow()
        return saved
    }

    fun delete(id: String) {
        defsFlow.value = defsFlow.value.filter { it.id != id }
        listsFlow.value = listsFlow.value.filter { it.id != CustomLists.smartId(id) }
        persist()
    }

    /** What [list] would hold now (editor preview). */
    suspend fun preview(list: CustomList): SmartList = withContext(AppDispatchers.low) {
        CustomLists.evaluate(list, input(), today(), blocked)
    }

    private fun today(): Long = Listen.dayNumber(systemLocalClock().toLocal(nowUnix()))

    private fun input(): SmartLists.Input {
        val (tracks, plays) = stats.historyCopy()
        return SmartLists.Input(tracks, plays, runCatching(liked).getOrDefault(emptyList()), nowUnix())
    }

    private suspend fun rebuild() {
        val defs = defsFlow.value
        val built = try {
            withContext(AppDispatchers.low) {
                if (defs.isEmpty()) return@withContext emptyList()
                val input = input()
                val day = today()
                defs.map { CustomLists.evaluate(it, input, day, blocked) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "building custom lists failed: ${e.message}")
            return
        }
        // A list deleted while building stays deleted.
        val ids = defsFlow.value.map { CustomLists.smartId(it.id) }.toSet()
        listsFlow.value = built.filter { it.id in ids }
        readyFlow.value = true
    }

    private fun persist() {
        scope.launch(AppDispatchers.io) {
            // Serialized, and always the newest definitions, so an older write never lands last.
            writeLock.withLock {
                if (!Files.writeJson(file(), CustomLists.fileJson(defsFlow.value))) Log.w(TAG, "saving custom lists failed")
            }
        }
    }

    companion object {
        private const val TAG = "CustomLists"
        const val SETTLE_MS = 3_000L
    }
}
