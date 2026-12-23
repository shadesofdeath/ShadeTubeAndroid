package com.app.shadetube.playback

/** Extracted input format. Mixer PCM precision and addon descriptions are not evidence of source depth. */
data class StreamFacts(
    val codec: String,
    val rate: Int?,
    val bits: Int?,
    val channels: Int?,
    val bitrate: Int?,
) {
    val lossless get() = codec == "FLAC" || codec == "ALAC"
    val badge: String? get() = when {
        !lossless || bits == null || bits <= 0 || rate == null || rate <= 0 -> null
        bits >= 24 && rate > 48000 -> "Hi-Res Lossless"
        else -> "Lossless"
    }

    companion object {
        private fun ByteArray.u(i: Int) = this[i].toInt() and 255

        fun inspect(mime: String, sampleRate: Int, channelCount: Int, averageBitrate: Int, init: ByteArray?): StreamFacts {
            val codec = when (mime) {
                "audio/flac" -> "FLAC"
                "audio/alac" -> "ALAC"
                "audio/mp4a-latm", "audio/aac" -> "AAC"
                "audio/opus" -> "Opus"
                "audio/mpeg" -> "MP3"
                "audio/vorbis" -> "Vorbis"
                "audio/raw" -> "PCM"
                else -> mime.removePrefix("audio/").uppercase()
            }
            val rate = sampleRate.takeIf { it > 0 }
            val channels = channelCount.takeIf { it > 0 }
            var depth: Int? = null
            if (init != null) with(init) {
                // RFC 9639: marker, metadata header, then 34-byte STREAMINFO.
                if (codec == "FLAC" && size >= 42 && u(0) == 102 && u(1) == 76 && u(2) == 97 && u(3) == 67 &&
                    (u(4) and 127) == 0 && u(5) == 0 && u(6) == 0 && u(7) == 34) {
                    val hz = (u(18) shl 12) or (u(19) shl 4) or (u(20) shr 4)
                    val count = ((u(20) shr 1) and 7) + 1
                    val precision = (((u(20) and 1) shl 4) or (u(21) shr 4)) + 1
                    if (rate == hz && channels == count && precision in 4..32) depth = precision
                }
                // Media3 exposes the 24-byte ALACSpecificConfig without the container atom.
                if (codec == "ALAC" && size == 24 && u(4) == 0 && u(9) == channels) {
                    val hz = (u(20) shl 24) or (u(21) shl 16) or (u(22) shl 8) or u(23)
                    if (rate == hz && u(5) in listOf(16, 20, 24, 32)) depth = u(5)
                }
            }
            return StreamFacts(codec, rate, depth, channels, averageBitrate.takeIf { it > 0 })
        }
    }
}
