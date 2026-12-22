package com.app.shadetube.playback.engine

import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.appScope
import com.app.shadetube.playback.SmartOrder
import kotlinx.coroutines.launch

/** One bounded, downsampled excerpt per song. No I/O, FFTs or network calls on the playback thread. */
internal class SongSampler(private val id: String) {
    private var buffer: FloatArray? = FloatArray(4000 * 16)
    private var index = 0
    private var phase = 0
    private var sum = 0f
    private var n = 0

    fun accept(pcm: FloatArray, frames: Int, channels: Int, rate: Int) {
        val out = buffer ?: return
        if (rate < 4000) return
        for (frame in 0 until frames) {
            sum += pcm[frame * channels]
            n++
            phase += 4000
            if (phase < rate) continue
            phase -= rate
            out[index++] = sum / n
            sum = 0f
            n = 0
            if (index == out.size) {
                buffer = null
                appScope.launch(AppDispatchers.low) {
                    SmartOrder.analyse(out)?.let { SmartOrder.remember(id, it) }
                }
                return
            }
        }
    }
}
