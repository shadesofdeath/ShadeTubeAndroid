package com.app.shadetube.playback.features

import org.junit.Assert.assertEquals
import org.junit.Test

class ShakeCounterTest {
    private val g = 9.80665f

    /** Feeds samples of [gs] g (along one axis) every [stepMs]; returns how many shakes were found. */
    private fun ShakeCounter.feed(gs: List<Float>, startMs: Long = 0, stepMs: Long = 150): Int =
        gs.withIndex().count { (i, v) -> onSample(v * g, 0f, 0f, startMs + i * stepMs) }

    @Test
    fun aRealShakeCountsOnce() {
        val c = ShakeCounter()
        assertEquals(1, c.feed(listOf(3f, 1f, 3f, 1f, 3f))) // three jolts within 1.2 s
        assertEquals(0, c.feed(listOf(3f, 1f, 3f, 1f, 3f), startMs = 800)) // still shaking: the cooldown
        assertEquals(1, c.feed(listOf(3f, 1f, 3f, 1f, 3f), startMs = 5_000)) // a new shake later
    }

    @Test
    fun ordinaryMovesDoNot() {
        val c = ShakeCounter()
        assertEquals(0, c.feed(List(40) { 1f })) // lying on the nightstand
        assertEquals(0, c.feed(List(40) { if (it % 2 == 0) 1.8f else 0.4f })) // turning over in bed
        assertEquals(0, c.feed(listOf(3f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 3f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 3f))) // bumps too far apart
    }

    @Test
    fun samplesOfOneJoltCountOnce() {
        val c = ShakeCounter()
        assertEquals(0, c.feed(listOf(3f, 3f, 3f, 3f, 3f), stepMs = 20)) // one long jolt, sampled fast
    }
}
