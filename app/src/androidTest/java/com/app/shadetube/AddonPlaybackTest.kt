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
        val provider = try { AudioAddon.add(url) } catch (_: Exception) { error("manifest failed") }
        val secret = provider.secret
        check(AddonSecret.open(secret) == AudioAddon.manifestUrl(url).toString())
        val sonora = AudioAddon.add("https://api.sonora.shehriyar.ink/lossless/manifest.json")
        val access = try { AudioAddon.test(sonora.secret); "search ok" }
            catch (_: AudioAddon.AccessRequired) { "pass required" }
            catch (_: java.io.IOException) { "unreachable" }
        val original = SettingsStore.current
        val track = Track(id = "probe-blank", name = "Blinding Lights",
            artists = listOf(ArtistRef(name = "The Weeknd")), durationMs = 202000)
        val player = withContext(Dispatchers.Main) { AppGraph.player }
        suspend fun report(stage: String): StreamFacts {
            val facts = withTimeout(6500L) {
                while (player.facts.value == null) delay(150)
                checkNotNull(player.facts.value)
            }
            InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply {
                putString("AudioCheck", "$stage codec=${facts.codec} depth=${facts.bits} rate=${facts.rate} channels=${facts.channels} badge=${facts.badge} Sonora=$access")
            })
            return facts
        }
        try {
            SettingsStore.update { it.copy(quality = AudioQuality.High, meteredQuality = AudioQuality.High,
                audioSources = listOf(provider), preloadNext = true) }
            check(!SettingsStore.current.toJson().toString().contains(url))
            check(AudioAddon.resolve(secret, track) != null) { "search or stream failed" }
            check(AudioAddon.resolve(secret, track.copy(durationMs = 12000)) == null)
            withContext(Dispatchers.Main) {
                var matchedVideo = ""
                for (label in listOf("addon", "invalid", "mismatch")) {
                    val fallback = label != "addon"
                    SettingsStore.update { it.copy(audioSources = if (label == "invalid") listOf(provider.copy(secret = "invalid")) else listOf(sonora, provider)) }
                    val request = if (label == "mismatch") {
                        check(matchedVideo.isNotBlank())
                        track.copy(id = "probe-mismatch", durationMs = 12000, videoId = matchedVideo)
                    } else track.copy(id = "probe-$label")
                    player.playContext(if (!fallback) listOf(request, Track(id = "next", name = "Saza-E-Maut", durationMs = 180000,
                        artists = listOf(ArtistRef(name = "KR\$NA"), ArtistRef(name = "Raftaar")))) else listOf(request), 0, PlayContext.QUEUE)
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
                    if (!fallback) {
                        check(player.source.value.addonName == provider.name)
                        val high = report("High")
                        check(high.codec == "AAC" && high.badge == null)
                        val at = player.positionMs()
                        player.switchSource(AudioQuality.Lossless, secret)
                        withTimeout(15000) {
                            while (player.statusNow != Status.Playing || player.positionMs() < at + 1000) delay(150)
                        }
                        check(player.source.value.requestedTier == "lossless")
                        val lossless = report("Lossless")
                        check(lossless.codec == "FLAC" && lossless.badge != null)
                        player.seek(182000)
                        withTimeout(14000) { while (player.preloadedAddonId != "next") delay(200) }
                        player.next()
                        withTimeout(12000) { while (player.statusNow != Status.Playing) delay(200) }
                        check(player.currentTrack?.id == "next" && player.source.value.addonName == provider.name)
                        val next = report("Next")
                        check(next.codec == "AAC" && next.badge == null)
                    } else {
                        check(report(label).badge == null)
                    }
                    player.stopAndClear()
                    check(player.facts.value == null)
                }
            }
        } finally {
            withContext(Dispatchers.Main) { player.stopAndClear() }
            SettingsStore.update { original }
            SettingsStore.flush()
        }
    }
}
