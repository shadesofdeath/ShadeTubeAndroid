package com.app.shadetube.playback

import com.app.shadetube.catalog.Track
import com.app.shadetube.core.*
import java.io.File
import kotlin.math.*

/** Measured features only. Minor keys are mapped to their relative major on the circle of fifths. */
internal data class SongShape(val bpm: Int, val fifth: Int, val energy: Double)

internal object SmartOrder {
    private val known = LinkedHashMap<String, SongShape>()
    private var loaded = false
    private val file get() = File(Paths.cacheDir, "song-shapes.json")

    @Synchronized private fun load() {
        if (loaded || !Paths.isInitialized) return
        runCatching {
            for (v in Files.readJson(file).arr.takeLast(600)) {
                val energy = v["energy"].doubleOrNull ?: continue
                known[v.str("id")] = SongShape(v.int("bpm"), v.int("key"), energy)
            }
        }
        loaded = true
    }

    @Synchronized fun remember(id: String, shape: SongShape) {
        load()
        if (known.put(id, shape) == shape || !Paths.isInitialized) return
        if (known.size > 600) known.remove(known.keys.first())
        runCatching {
            Files.writeJson(file, toJsonElement(known.map { (key, v) ->
                jsonOf("id" to key, "bpm" to v.bpm, "key" to v.fifth, "energy" to v.energy)
            }), pretty = false)
        }
    }

    @Synchronized fun snapshot(): Map<String, SongShape> { load(); return known.toMap() }

    data class Plan(val order: List<Int>, val measured: Int)

    fun plan(queue: QueueSnapshot, shapes: Map<String, SongShape>): Plan {
        val rest = queue.order.drop(queue.currentOrderIndex + 1)
        fun shape(i: Int) = shapes[queue.items[i].id]
        val measured = rest.filter { shape(it) != null }.toMutableList()
        val count = measured.size
        val result = ArrayList<Int>(rest.size)
        var previous = queue.current?.let { shapes[it.id] }
        val levels = measured.map { shape(it)!!.energy }.sorted()
        val low = levels.getOrNull(count / 10) ?: 0.0
        val high = levels.getOrNull(count * 9 / 10) ?: 0.0
        while (measured.isNotEmpty()) {
            val x = result.size.toDouble() / max(1, count - 1)
            val goal = if (x < .7) x / .7 else 1.0 - (x - .7) / .6
            val chosen = measured.minBy { i ->
                val next = shape(i)!!
                val curve = if (high - low < .05) 0.0 else abs(goal - ((next.energy - low) / (high - low)).coerceIn(0.0, 1.0))
                (previous?.let { cost(it, next) } ?: 0.0) + .9 * curve
            }
            measured.remove(chosen)
            result.add(chosen)
            previous = shape(chosen)
        }
        // Unplayed songs have no signal yet. Space repeated artists without changing the queue membership.
        val unknown = rest.filter { shape(it) == null }
        val recent = ArrayDeque<String>()
        fun artist(track: Track) = track.artists.firstOrNull()?.name.orEmpty().lowercase()
        queue.current?.let { recent.add(artist(it)) }
        val pool = ArrayList<Int>()
        var cursor = 0
        while (cursor < unknown.size || pool.isNotEmpty()) {
            while (cursor < unknown.size && pool.size < 12) pool.add(unknown[cursor++])
            val pick = pool.indexOfFirst { artist(queue.items[it]) !in recent }.coerceAtLeast(0)
            val i = pool.removeAt(pick)
            result.add(i)
            recent.add(artist(queue.items[i]))
            if (recent.size > 2) recent.removeFirst()
        }
        return Plan(result, count)
    }

    private fun cost(a: SongShape, b: SongShape): Double {
        val distance = abs(a.fifth - b.fifth)
        val harmonic = if (a.fifth < 0 || b.fifth < 0) .35 else min(1.0, min(distance, 12 - distance) * .18)
        val tempo = if (a.bpm <= 0 || b.bpm <= 0) .35 else {
            val d = abs(log2(a.bpm.toDouble() / b.bpm))
            min(1.0, min(d / .17, abs(d - 1) / .17 + .08))
        }
        return .55 * harmonic + .45 * tempo
    }

    /** 4 kHz mono, analysed on a background dispatcher. */
    fun analyse(pcm: FloatArray): SongShape? {
        val rms = sqrt(pcm.sumOf { it.toDouble() * it } / pcm.size)
        if (!rms.isFinite() || rms < .001) return null
        val onset = DoubleArray(pcm.size / 40)
        var previous = 0.0
        for (i in onset.indices) {
            var power = 0.0
            for (j in 0..39) power += abs(pcm[i * 40 + j])
            onset[i] = max(0.0, power - previous)
            previous = power
        }
        var best = .12
        var bpm = 0
        val norm = onset.sumOf { it * it }.coerceAtLeast(1e-8)
        for (lag in 32..94) {
            var score = 0.0
            for (i in lag until onset.size) score += onset[i] * onset[i - lag]
            if (score / norm > best) {
                best = score / norm
                bpm = (6000.0 / lag).roundToInt()
            }
        }
        val pitch = DoubleArray(12)
        for (note in 0 until 36) {
            val coeff = 2 * cos(2 * PI * 130.8128 * 2.0.pow(note / 12.0) / 4000)
            for (offset in 0..pcm.size - 1024 step 1600) {
                var a = 0.0
                var b = 0.0
                for (k in offset until offset + 1024) {
                    val v = pcm[k] + coeff * a - b
                    b = a
                    a = v
                }
                pitch[note % 12] += sqrt(max(0.0, a*a + b*b - coeff*a*b))
            }
        }
        val scale = doubleArrayOf(6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88)
        val key = (0..11).maxBy { root -> scale.indices.sumOf { scale[it] * pitch[(it + root) % 12] } }
        val fifth = if (pitch.max() > pitch.average() * 1.25) key * 7 % 12 else -1
        if (fifth < 0 && bpm == 0) return null
        return SongShape(bpm, fifth, .7 * rms.coerceAtMost(.4) / .4 + .3 * bpm / 190)
    }
}
