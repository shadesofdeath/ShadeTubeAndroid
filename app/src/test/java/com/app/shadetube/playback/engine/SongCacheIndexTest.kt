package com.app.shadetube.playback.engine

import com.app.shadetube.youtube.Match
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SongCacheIndexTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(TestCoroutineScheduler()))

    @After
    fun tearDown() = scope.cancel()

    private fun entry(id: String, loudness: Double? = -3.5, match: Match? = Match("v$id", "Title $id", "Channel", 200, 87.5, manual = true)) =
        SongCacheIndex.Entry("yt:v$id:1000", match, "audio/webm", 1000, loudness)

    @Test
    fun savesAndLoadsEntries() {
        val file = tmp.root.resolve("song-cache.json")
        val a = SongCacheIndex(file, scope)
        a.put("t1", entry("1"))
        a.put("t2", entry("2", loudness = null, match = null))
        assertFalse(file.exists()) // saved later ...
        a.flush() // ... or now
        assertTrue(file.exists())

        val b = SongCacheIndex(file, scope)
        assertEquals(entry("1"), b.get("t1"))
        assertEquals(entry("2", loudness = null, match = null), b.get("t2"))
        assertEquals(2, b.size)
    }

    @Test
    fun removesRetainsAndClears() {
        val file = tmp.root.resolve("song-cache.json")
        val index = SongCacheIndex(file, scope)
        index.put("t1", entry("1"))
        index.put("t2", entry("2"))
        index.put("t3", entry("3"))
        index.remove("t1")
        assertNull(index.get("t1"))
        index.retainKeys { it != "yt:v2:1000" } // its song left the cache
        assertNull(index.get("t2"))
        assertEquals(entry("3"), index.get("t3"))
        index.clear()
        assertEquals(0, index.size)
        index.flush()
        assertEquals(0, SongCacheIndex(file, scope).size)
    }

    @Test
    fun keepsTheMostRecentlyUsed() {
        val index = SongCacheIndex(tmp.root.resolve("song-cache.json"), scope)
        for (i in 0..SongCacheIndex.MAX_ENTRIES) index.put("t$i", entry("$i"))
        assertEquals(SongCacheIndex.MAX_ENTRIES, index.size)
        assertNull(index.get("t0")) // the oldest went first
        assertEquals(entry("1"), index.get("t1"))
    }

    @Test
    fun ignoresBrokenRows() {
        val file = tmp.root.resolve("song-cache.json")
        file.writeText("""{"version":1,"tracks":[{"id":"","key":"k","length":5},{"id":"t","key":"k","length":0},{"id":"ok","key":"k","length":9,"mime":"audio/mp4"}]}""")
        val index = SongCacheIndex(file, scope)
        assertEquals(1, index.size)
        assertEquals(SongCacheIndex.Entry("k", null, "audio/mp4", 9, null), index.get("ok"))
    }
}
