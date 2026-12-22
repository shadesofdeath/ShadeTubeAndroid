package com.app.shadetube

import androidx.test.platform.app.InstrumentationRegistry
import com.app.shadetube.playback.EngineSource
import com.app.shadetube.playback.engine.ExoEngine
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.*
import org.junit.Test

/** Silent 24-bit / 96 kHz stereo FLAC. Test data only, no network or media library access. */
class HiResPlaybackTest {
    private fun crc(bytes: ByteArray, width: Int, polynomial: Int): Int {
        val top = 1 shl (width - 1)
        var value = 0
        for (b in bytes) {
            value = value xor ((b.toInt() and 255) shl (width - 8))
            repeat(8) { value = (value shl 1) xor if (value and top != 0) polynomial else 0 }
        }
        return value and ((1 shl width) - 1)
    }

    private fun silence(file: File) {
        DataOutputStream(file.outputStream()).use { out ->
            out.writeBytes("fLaC")
            out.writeInt(0x80000022.toInt())
            out.writeInt(0x10001000) // 4096 samples per block
            out.write(ByteArray(6))
            out.writeLong((96000L shl 44) or (1L shl 41) or (23L shl 36) or (64L * 4096))
            out.write(ByteArray(16))
            repeat(64) { index ->
                val head = byteArrayOf(-1, -8, 0xc0.toByte(), 0x1c, index.toByte())
                // One constant zero sample for each independent channel.
                val frame = head + crc(head, 8, 7).toByte() + ByteArray(8)
                out.write(frame)
                out.writeShort(crc(frame, 16, 0x8005))
            }
        }
    }

    @Test fun hiResThroughDecoder() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "blank-silent-test.flac")
        try {
            silence(file)
            withContext(Dispatchers.Main) {
                val engine = ExoEngine(context)
                try {
                    engine.open(EngineSource(1L, EngineSource.Kind.Local, android.net.Uri.fromFile(file).toString()), 0, true)
                    withTimeout(10000) {
                        while (engine.positionMs() < 350 || engine.inputFormat() == null) delay(50)
                    }
                    val f = checkNotNull(engine.inputFormat())
                    instrumentation.sendStatus(2, android.os.Bundle().apply { putString("AudioCheck", "Fixture $f badge=${f.badge}") })
                    check(f.rate == 96000 && f.bits == 24 && f.badge == "Hi-Res Lossless")
                } finally {
                    engine.release()
                }
            }
        } finally {
            file.delete()
        }
    }
}
