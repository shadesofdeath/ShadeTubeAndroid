package com.app.shadetube.playback.features

import com.app.shadetube.playback.Player
import com.app.shadetube.playback.PlayerEvent
import com.app.shadetube.playback.PlayerNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Sleep timer (port of the AppContext sleep timer): pause at a deadline ([set] minutes; the menu offers 15 / 30 / 45 /
 * 60 / 90) or when the current track ends ([setAtTrackEnd]: "Parça bitince"; a live station never ends, so the UI
 * offers it only for songs and episodes unless it is already set). The volume fades out over the last [fadeMs] before
 * the pause (then it is restored for the next play).
 *
 * Near the end ([ending]: the last minute, or the whole fade when it is longer) a shake of the phone gives [extend]
 * minutes more; [ending] tells the shake detector when to listen.
 */
class SleepTimer(
    private val player: Player,
    private val scope: CoroutineScope,
    private val steadyMs: () -> Long = { System.nanoTime() / 1_000_000 },
    /** How long the fade-out before the pause lasts (Settings › Playback › Sleep timer). */
    private val fadeMs: () -> Long = { FADE_MS },
) {
    companion object {
        /** The desktop app checked every 2 s ("2 s resolution is plenty"). */
        const val CHECK_MS = 2000L
        const val FADE_MS = 5000L
        /** [ending] starts at least this long before the deadline. */
        const val ENDING_MS = 60_000L
        /** What a shake adds. */
        const val EXTEND_MINUTES = 5
        /** Volume steps of a fade: one every [FADE_STEP_MS] (at least 25). */
        const val FADE_STEP_MS = 200L
        val MENU_MINUTES = listOf(15, 30, 45, 60, 90)
    }

    data class State(
        /** Steady-clock deadline (0 = off). */
        val deadlineMs: Long = 0,
        val atTrackEnd: Boolean = false,
    ) {
        val active: Boolean get() = deadlineMs > 0 || atTrackEnd
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _ending = MutableStateFlow(false)

    /** The timer is about to pause playback: a shake now extends it. */
    val ending: StateFlow<Boolean> = _ending.asStateFlow()
    private var job: Job? = null
    private var started = false

    /** A fade-out is running (ended when the timer is changed meanwhile). */
    private var fading = false

    private fun stopJob() {
        job?.cancel()
        job = null
        _ending.value = false
        if (fading) player.setFade(1f)
        fading = false
    }

    /** Minutes left, rounded up ("23 dk kaldı"); 0 when off / at track end. */
    fun minutesLeft(): Long {
        val d = _state.value.deadlineMs
        if (d <= 0) return 0
        return (maxOf(0L, d - steadyMs()) + 59_999) / 60_000
    }

    /** Call once: follows track changes for "at track end". */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            player.events.collect { e ->
                // "Parça bitince": the previous track just finished -> pause the new one at its start.
                if (e is PlayerEvent.TrackStarted && _state.value.atTrackEnd) {
                    _state.value = State()
                    scope.launch {
                        player.pause()
                        player.emitNotice(PlayerNotice.SleepTimerStopped)
                    }
                }
            }
        }
    }

    /** 0 = off. */
    fun set(minutes: Int) {
        stopJob()
        _state.value = State(deadlineMs = if (minutes > 0) steadyMs() + minutes * 60_000L else 0)
        player.emitNotice(if (minutes > 0) PlayerNotice.SleepTimerSet(minutes) else PlayerNotice.SleepTimerOff)
        if (minutes > 0) job = scope.launch { run() }
    }

    fun setAtTrackEnd() {
        stopJob()
        _state.value = State(atTrackEnd = true)
        player.emitNotice(PlayerNotice.SleepAtTrackEndSet)
    }

    fun cancel() = set(0)

    /**
     * [minutes] more from now (a shake near the end); the fade stops and the volume comes back. False when no timer
     * with a deadline runs.
     */
    fun extend(minutes: Int = EXTEND_MINUTES): Boolean {
        if (_state.value.deadlineMs <= 0 || minutes <= 0) return false
        stopJob()
        _state.value = State(deadlineMs = steadyMs() + minutes * 60_000L)
        player.emitNotice(PlayerNotice.SleepTimerExtended(minutes))
        job = scope.launch { run() }
        return true
    }

    private suspend fun run() {
        val fade = fadeMs().coerceAtLeast(0)
        val endingAt = maxOf(fade, ENDING_MS)
        while (true) {
            val d = _state.value.deadlineMs
            if (d <= 0) return
            val left = d - steadyMs()
            if (left <= endingAt) _ending.value = true
            if (left <= fade) break
            // Wake for the start of [ending] and of the fade, else every CHECK_MS.
            val next = if (left > endingAt) left - endingAt else left - fade
            delay(minOf(CHECK_MS, next))
        }
        // Fade out (squared: it sounds even), then pause (only when something plays) and restore the volume.
        if (player.isPlaying && fade > 0) {
            fading = true
            val steps = (fade / FADE_STEP_MS).toInt().coerceAtLeast(25)
            for (i in 1..steps) {
                val rest = 1f - i.toFloat() / steps
                player.setFade(rest * rest)
                delay(fade / steps)
            }
        }
        if (player.isPlaying) player.pause()
        if (fading) player.setFade(1f)
        fading = false
        _ending.value = false
        _state.value = State()
        player.emitNotice(PlayerNotice.SleepTimerStopped)
    }
}
