package com.app.shadetube.playback

import org.junit.Assert.*
import org.junit.Test

class StreamFactsTest {
    @Test fun badgeRequiresVerifiedLosslessFormat() {
        for (codec in listOf("AAC", "Opus", "Unknown"))
            assertNull(StreamFacts(codec, 96000, 24, 2, null).badge)
        assertNull(StreamFacts("FLAC", 0, 24, 2, null).badge)
        assertNull(StreamFacts("ALAC", 96000, 0, 2, null).badge)
    }

    private fun flac(hz: Int, bits: Int): ByteArray {
        val header = ByteArray(42)
        "fLaC".toByteArray().copyInto(header)
        header[7] = 34
        val packed = (hz shl 12) or (1 shl 9) or ((bits - 1) shl 4)
        repeat(4) { header[18 + it] = (packed ushr (24 - it * 8)).toByte() }
        return header
    }

    @Test fun checksPrecisionAndRate() {
        for ((rate, depth) in listOf(44100 to 16, 48000 to 24, 96000 to 16, 88200 to 24, 192000 to 24)) {
            val f = StreamFacts.inspect("audio/flac", rate, 2, -1, flac(rate, depth))
            assertEquals(depth, f.bits)
            assertEquals(if (depth == 24 && rate > 48000) "Hi-Res Lossless" else "Lossless", f.badge)
        }
    }

    @Test fun rejectsLossyAndInconsistentInputs() {
        val data = flac(96000, 24)
        for (mime in listOf("audio/opus", "audio/mp4a-latm", "audio/raw", "audio/mpeg"))
            assertNull(StreamFacts.inspect(mime, 96000, 2, 1000000, data).badge)
        for (bytes in listOf(null, data.copyOf(23), data.copyOf().apply { this[7] = 0 }, flac(48000, 24)))
            assertNull(StreamFacts.inspect("audio/flac", 96000, 2, -1, bytes).badge)
        assertNull(StreamFacts.inspect("audio/flac", 96000, 1, -1, data).badge)
    }

    @Test fun appleLosslessConfig() {
        val config = ByteArray(24).apply { this[5] = 24; this[9] = 2; this[21] = 1; this[22] = 119 }
        assertEquals("Hi-Res Lossless", StreamFacts.inspect("audio/alac", 96000, 2, -1, config).badge)
    }
}
