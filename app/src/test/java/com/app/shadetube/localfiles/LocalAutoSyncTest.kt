package com.app.shadetube.localfiles

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalAutoSyncTest {
    private val scope = TestScope()
    private var scans = 0
    private var on = true
    private val sync = LocalAutoSync(
        scope, rescan = { scans++ }, active = { on }, now = { scope.testScheduler.currentTime },
        quietMs = 5_000, resumeAfterMs = 120_000, periodMs = 900_000,
    )

    private fun advance(ms: Long) {
        scope.advanceTimeBy(ms)
        scope.runCurrent()
    }

    @Test
    fun burstOfChangesGivesOneScanAfterQuiet() {
        repeat(20) {
            sync.onChange()
            advance(1_000)
        }
        assertEquals(0, scans) // still busy
        advance(5_000)
        assertEquals(1, scans)
        advance(60_000)
        assertEquals(1, scans)
    }

    @Test
    fun foregroundScansOnlyWhenStale() {
        sync.onForeground()
        assertEquals(0, scans) // the startup scan just ran
        sync.onBackground()
        advance(60_000)
        sync.onForeground()
        assertEquals(0, scans)
        sync.onBackground()
        advance(120_000)
        sync.onForeground()
        assertEquals(1, scans)
        sync.onBackground()
    }

    @Test
    fun periodicOnlyInForeground() {
        sync.onForeground()
        advance(900_000)
        assertEquals(1, scans)
        advance(900_000)
        assertEquals(2, scans)
        sync.onBackground()
        advance(3_600_000)
        assertEquals(2, scans)
    }

    @Test
    fun nothingWhileInactive() {
        on = false
        sync.onChange()
        advance(10_000)
        sync.onForeground()
        advance(1_000_000)
        assertEquals(0, scans)
        sync.onBackground()
    }
}
