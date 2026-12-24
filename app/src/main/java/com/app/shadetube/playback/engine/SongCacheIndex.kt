package com.app.shadetube.playback.engine

import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.Files
import com.app.shadetube.core.Log
import com.app.shadetube.core.appScope
import com.app.shadetube.core.arr
import com.app.shadetube.core.double
import com.app.shadetube.core.get
import com.app.shadetube.core.has
import com.app.shadetube.core.int
import com.app.shadetube.core.bool
import com.app.shadetube.core.long
import com.app.shadetube.core.str
import com.app.shadetube.youtube.Match
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * Which song cache copy belongs to which track (song-cache.json): the track id, the cache key and what playing the copy
 * needs without YouTube (format, length, loudness, the match for Now Playing). Most recently used last, at most
 * [MAX_ENTRIES]. Changes are saved [SAVE_DELAY_MS] later on a worker, or by [flush].
 */
class SongCacheIndex(
    private val file: File,
    private val scope: CoroutineScope = appScope,
) {
    data class Entry(
        val key: String,
        val match: Match?,
        val mimeType: String,
        val contentLength: Long,
        val loudnessDb: Double?,
    )

    private val entries = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_ENTRIES
    }
    private var loaded = false
    private var dirty = false
    private var saveJob: Job? = null

    fun get(trackId: String): Entry? = synchronized(this) { ensureLoaded(); entries[trackId] }

    fun put(trackId: String, entry: Entry) = synchronized(this) {
        ensureLoaded()
        if (entries[trackId] == entry) return
        entries[trackId] = entry
        changed()
    }

    fun remove(trackId: String) = synchronized(this) {
        ensureLoaded()
        if (entries.remove(trackId) != null) changed()
    }

    fun clear() = synchronized(this) {
        ensureLoaded()
        if (entries.isEmpty()) return
        entries.clear()
        changed()
    }

    /** Keeps the entries whose cache key passes [keep]. */
    fun retainKeys(keep: (String) -> Boolean) = synchronized(this) {
        ensureLoaded()
        if (entries.values.removeAll { !keep(it.key) }) changed()
    }

    val size: Int get() = synchronized(this) { ensureLoaded(); entries.size }

    /** Writes pending changes now (the app going to the background). */
    fun flush() {
        val json = synchronized(this) {
            if (!dirty) return
            dirty = false
            saveJob?.cancel()
            saveJob = null
            toJson()
        }
        if (!Files.writeJson(file, json)) {
            Log.w(TAG, "could not write ${file.name}")
            synchronized(this) { dirty = true }
        }
    }

    private fun changed() {
        dirty = true
        if (saveJob?.isActive == true) return
        saveJob = scope.launch(AppDispatchers.io) {
            delay(SAVE_DELAY_MS)
            flush()
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val j = Files.readJson(file) ?: return
        for (row in j["tracks"].arr) {
            val id = row.str("id")
            val key = row.str("key")
            val length = row.long("length")
            if (id.isEmpty() || key.isEmpty() || length <= 0) continue
            val match = if (row.has("videoId")) {
                Match(
                    videoId = row.str("videoId"), title = row.str("title"), channel = row.str("channel"),
                    durationSec = row.int("durationSec"), score = row.double("score"), manual = row.bool("manual"),
                )
            } else null
            entries[id] = Entry(key, match, row.str("mime"), length, if (row.has("loudness")) row.double("loudness") else null)
        }
    }

    private fun toJson(): JsonElement = JsonObject(
        mapOf(
            "version" to JsonPrimitive(1),
            "tracks" to JsonArray(
                entries.map { (id, e) ->
                    val m = LinkedHashMap<String, JsonElement>()
                    m["id"] = JsonPrimitive(id)
                    m["key"] = JsonPrimitive(e.key)
                    m["mime"] = JsonPrimitive(e.mimeType)
                    m["length"] = JsonPrimitive(e.contentLength)
                    e.loudnessDb?.let { m["loudness"] = JsonPrimitive(it) }
                    e.match?.let { match ->
                        m["videoId"] = JsonPrimitive(match.videoId)
                        m["title"] = JsonPrimitive(match.title)
                        m["channel"] = JsonPrimitive(match.channel)
                        m["durationSec"] = JsonPrimitive(match.durationSec)
                        m["score"] = JsonPrimitive(match.score)
                        m["manual"] = JsonPrimitive(match.manual)
                    }
                    JsonObject(m)
                },
            ),
        ),
    )

    companion object {
        const val MAX_ENTRIES = 5000
        const val SAVE_DELAY_MS = 2_000L
        private const val TAG = "songcache"
    }
}
