package com.app.shadetube

import androidx.test.platform.app.InstrumentationRegistry
import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.catalog.Track
import com.app.shadetube.core.AudioQuality
import com.app.shadetube.core.SettingsStore
import com.app.shadetube.playback.*
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Opt-in on a disposable debug install only. Never pass a bearer URL in instrumentation arguments. */
class AddonPlaybackTest {
    @Test fun rejectUnsafeSources() {
        for (url in listOf("http://example.org", "https://localhost", "https://127.0.0.1",
            "https://[::1]", "https://192.168.0.1", "https://user:pass@example.org",
            "https://example.org/#secret", "https://example.org/" + "a".repeat(4096))) {
            check(AudioAddon.manifestUrl(url) == null)
        }
        val base = "https://example.org/provider/"
        check(AudioAddon.manifestUrl(base).toString() == base + "manifest.json")
        check(AudioAddon.manifestUrl(base + "manifest.json").toString() == base + "manifest.json")
    }

    @Test fun livePlayback() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val input = File(context.cacheDir, "source-probe")
        assumeTrue(context.packageName == "com.realsujal.blank.debug" && input.isFile)
        val url = try { input.readText().trim() } finally { input.delete() }
        val secret = try { AudioAddon.validateAndSeal(url) } catch (_: Exception) { error("manifest failed") }
        check(AddonSecret.open(secret) == AudioAddon.manifestUrl(url).toString())
        val original = SettingsStore.current
        val track = Track(id = "probe-blank", name = "Blinding Lights",
            artists = listOf(ArtistRef(name = "The Weeknd")), durationMs = 202000)
        val player = withContext(Dispatchers.Main) { AppGraph.player }
        try {
            SettingsStore.update { it.copy(quality = AudioQuality.High, meteredQuality = AudioQuality.High,
                audioAddonSecret = secret) }
            check(!SettingsStore.current.toJson().toString().contains(url))
            check(AudioAddon.resolve(secret, track) != null) { "search or stream failed" }
            check(AudioAddon.resolve(secret, track.copy(durationMs = 12000)) == null)
            withContext(Dispatchers.Main) {
                var matchedVideo = ""
                for (label in listOf("addon", "invalid", "mismatch")) {
                    val fallback = label != "addon"
                    SettingsStore.update { it.copy(audioAddonSecret = if (label == "invalid") "invalid" else secret) }
                    val request = if (label == "mismatch") {
                        check(matchedVideo.isNotBlank())
                        track.copy(id = "probe-mismatch", durationMs = 12000, videoId = matchedVideo)
                    } else track.copy(id = "probe-$label")
                    player.playContext(listOf(request), 0, PlayContext.QUEUE)
                    var passed = false
                    for (i in 1..120) {
                        delay(250)
                        if (player.statusNow == Status.Error) break
                        if (player.statusNow == Status.Playing && player.position.value.positionMs >= 3500L) {
                            check((player.currentStream != null) == fallback) { "$label unexpected source" }
                            if (label == "invalid") matchedVideo = player.currentMatch?.videoId.orEmpty()
                            android.util.Log.i("BlankProbe", "$label positionMs=${player.position.value.positionMs} youtube=${player.currentStream != null}")
                            passed = true
                            break
                        }
                    }
                    check(passed) { "$label playback failed: ${player.statusNow}, resolvedYouTube=${player.currentStream != null}" }
                    player.stopAndClear()
                }
            }
        } finally {
            withContext(Dispatchers.Main) { player.stopAndClear() }
            SettingsStore.update { original }
            SettingsStore.flush()
        }
    }
}
