package com.app.shadetube.playback

import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.catalog.Track
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class SmartOrderTest {
    private val queue = QueueSnapshot(items = listOf("A","A","B","C","B").mapIndexed { i, artist ->
        Track(id = i.toString(), artists = listOf(ArtistRef(name = artist)))
    }, order = listOf(0,1,2,3,4), currentOrderIndex = 0)

    @Test fun spacesUnheardTracksAndPreservesSlots() {
        val plan = SmartOrder.plan(queue, emptyMap())
        assertEquals(2, plan.order.first())
        assertEquals(listOf(1,2,3,4), plan.order.sorted())
        assertEquals(0, plan.measured)
    }
    @Test fun prefersRelatedKeysAndDoubleTime() {
        val plan = SmartOrder.plan(queue, mapOf(
            "0" to SongShape(80, 0, .5), "1" to SongShape(120, 6, .5), "3" to SongShape(160, 1, .5)))
        assertEquals(listOf(3,1), plan.order.take(2))
        assertEquals(2, plan.measured)
    }
    @Test fun detectsBeatAndRejectsSilence() {
        assertNull(SmartOrder.analyse(FloatArray(64000)))
        val notes = FloatArray(64000) { i ->
            if (i % 2000 < 500) sin(2 * PI * i * 440 / 4000).toFloat() else 0f
        }
        val shape = checkNotNull(SmartOrder.analyse(notes))
        assertEquals(120, shape.bpm)
        assertTrue(shape.fifth in 0..11)
    }
}
