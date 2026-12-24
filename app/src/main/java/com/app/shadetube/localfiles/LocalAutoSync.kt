package com.app.shadetube.localfiles

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the local library in step with the folders without the user asking: when to run [rescan] (the incremental
 * scan, cheap when nothing changed). Platform-free; the Android side ([LocalAutoSyncWatcher]) feeds it change
 * notifications and the app's foreground / background.
 *
 * - A change in a watched folder: a rescan once things have been quiet for [quietMs] (copying an album sends many
 *   notifications; one scan follows). Works in the background too, while the process lives (music playing).
 * - Back in the foreground: a rescan if the last one is older than [resumeAfterMs] (catches what notifications missed,
 *   e.g. SAF folders whose provider doesn't report changes).
 * - While in the foreground: a rescan every [periodMs].
 *
 * Nothing runs while [active] is false (setting off, or no folders). Call from one thread (main).
 */
class LocalAutoSync(
    private val scope: CoroutineScope,
    private val rescan: () -> Unit,
    private val active: () -> Boolean,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val quietMs: Long = 5_000,
    private val resumeAfterMs: Long = 2 * 60_000,
    private val periodMs: Long = 15 * 60_000,
) {
    private var pending: Job? = null
    private var periodic: Job? = null
    /** The library scans by itself at startup: count that as the first sync. */
    private var lastMs = now()

    /** A watched folder (or MediaStore's audio) changed. */
    fun onChange() {
        if (!active()) return
        pending?.cancel()
        pending = scope.launch {
            delay(quietMs)
            fire()
        }
    }

    fun onForeground() {
        if (active() && now() - lastMs >= resumeAfterMs) fire()
        periodic?.cancel()
        periodic = scope.launch {
            while (isActive) {
                delay(periodMs)
                if (active()) fire()
            }
        }
    }

    fun onBackground() {
        periodic?.cancel()
        periodic = null
    }

    private fun fire() {
        pending?.cancel()
        pending = null
        lastMs = now()
        rescan()
    }
}
