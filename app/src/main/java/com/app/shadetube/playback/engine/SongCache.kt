package com.app.shadetube.playback.engine

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.SimpleCache
import com.app.shadetube.core.Log
import com.app.shadetube.playback.CachedCopy
import com.app.shadetube.playback.SongCacheLookup
import com.app.shadetube.youtube.Resolved
import java.io.File
import java.util.TreeSet

/**
 * Songs streamed from YouTube stay on disk (a media3 [SimpleCache] in [dir]) up to [maxBytes]; the least recently
 * played go first. The engine reads and writes it through a CacheDataSource (see [ExoEngine]); a song kept whole plays
 * again from it alone, without the network or a new stream URL.
 *
 * A song is kept under "yt:<video id>:<length>": the stream URL changes with every resolve, the video and its format
 * don't. Which copy belongs to which track is in [index].
 */
@OptIn(UnstableApi::class)
class SongCache(
    context: Context,
    private val dir: File,
    indexFile: File,
    private val maxBytes: () -> Long,
) : SongCacheLookup {
    private val app = context.applicationContext
    private val evictor = SizeEvictor(maxBytes)
    val index = SongCacheIndex(indexFile)

    /** Null when the cache can't be opened (the app then streams as before). */
    val cache: Cache? by lazy {
        runCatching { SimpleCache(dir, evictor, StandaloneDatabaseProvider(app)) }
            .onFailure { Log.e(TAG, "song cache unavailable", it) }
            .getOrNull()
            .also { cacheOpened = true }
    }

    /** [cache] was opened (or failed to): until then [completeCopy] says no rather than read the disk on the main thread. */
    @Volatile private var cacheOpened = false

    val enabled: Boolean get() = maxBytes() > 0

    /** Bytes on disk. Off the main thread: opening the cache reads its index. */
    fun sizeBytes(): Long = cache?.cacheSpace ?: 0L

    /** Applies a smaller size at once (the evictor only runs when something is added). Off the main thread. */
    fun trim() {
        val c = cache ?: return
        synchronized(c) { evictor.trim(c) }
        dropMissing()
    }

    /** Removes every kept song. Off the main thread. */
    fun clear() {
        val c = cache
        if (c != null) for (key in c.keys.toList()) runCatching { c.removeResource(key) }
        index.clear()
    }

    override fun keyFor(trackId: String, resolved: Resolved): String {
        val s = resolved.stream
        if (!enabled || s.contentLength <= 0 || s.videoId.isEmpty()) return ""
        val key = "yt:${s.videoId}:${s.contentLength}"
        index.put(trackId, SongCacheIndex.Entry(key, resolved.match, s.mimeType, s.contentLength, s.loudnessDb))
        // The length lets a copy be checked (and played) without asking YouTube for it.
        cache?.let { c -> runCatching { c.applyContentMetadataMutations(key, ContentMetadataMutations().apply { ContentMetadataMutations.setContentLength(this, s.contentLength) }) } }
        return key
    }

    override fun completeCopy(trackId: String): CachedCopy? {
        val e = index.get(trackId) ?: return null
        // Not opened yet (opening reads the disk): nothing is known to be complete; streaming opens it soon enough.
        val c = if (cacheOpened) cache else null
        if (c == null || !c.isCached(e.key, 0, e.contentLength)) return null
        return CachedCopy(e.key, e.match, e.mimeType, e.contentLength, e.loudnessDb)
    }

    override fun forget(trackId: String) {
        index.remove(trackId)
    }

    /** Opens the cache off the main thread (at startup), so [completeCopy] can answer from memory. */
    fun warmUp() {
        cache
        dropMissing()
    }

    /** Index entries whose song is gone entirely (evicted, cleared) are dropped. */
    private fun dropMissing() {
        val c = cache ?: return
        val keys = c.keys
        index.retainKeys { it in keys }
    }

    /**
     * Least recently used first, like media3's LeastRecentlyUsedCacheEvictor, but with a size that can change while
     * the app runs. Called by [SimpleCache] under its lock; [trim] must hold it too.
     */
    private class SizeEvictor(private val maxBytes: () -> Long) : CacheEvictor {
        private val spans = TreeSet<CacheSpan> { a, b ->
            val t = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            if (t != 0) t else a.compareTo(b)
        }
        private var size = 0L

        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() {}

        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
        }

        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            spans.add(span)
            size += span.length
            evict(cache, 0)
        }

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            spans.remove(span)
            size -= span.length
        }

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan)
            onSpanAdded(cache, newSpan)
        }

        fun trim(cache: Cache) = evict(cache, 0)

        private fun evict(cache: Cache, required: Long) {
            val max = maxBytes()
            while (size + required > max && spans.isNotEmpty()) cache.removeSpan(spans.first())
        }
    }

    private companion object {
        const val TAG = "songcache"
    }
}
