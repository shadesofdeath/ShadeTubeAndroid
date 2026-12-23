package com.app.shadetube.playback

import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.catalog.Track
import com.app.shadetube.core.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AudioAddonTest {
    @Test fun saavnOnlyAcceptsMatchingCdnStreams() {
        val song = Track(id = "spotify:track:one", name = "Demo", artists = listOf(ArtistRef(name = "Band")), durationMs = 180000)
        val raw = """{"data":{"results":[{"name":"Demo","duration":180,"artists":{"primary":[{"name":"Band"}]},"downloadUrl":[{"quality":"320kbps","url":"https://aac.saavncdn.com/test"}]}]}}"""
        fun match(value: String) = AudioAddon.saavnMatch(parseJsonOrNull(value)!!, song)
        assertNotNull(match(raw))
        assertNull(match(raw.replace("Demo", "Demo Live")))
        assertNull(match(raw.replace("aac.saavncdn.com", "example.org")))
        assertNull(match(raw.replace("https:", "http:")))
        val config = Settings(audioSources = listOf(AudioSource("test", "Muzo")))
        assertEquals(listOf("Muzo", "JioSaavn"), AudioAddon.sources(config, song).map { it.name })
        assertEquals(1, AudioAddon.sources(config.copy(jioSaavn = false), song).size)
    }

    @Test fun muzoStartsFirstButManualOrderingSurvivesReload() {
        val other = AudioSource("other", "Other")
        val muzo = AudioSource("example", "Muzo Data")
        val old = com.app.shadetube.core.jsonOf("audioSources" to listOf(other.json(), muzo.json()))
        val loaded = com.app.shadetube.core.Settings.fromJson(old)
        assertEquals(listOf(muzo, other), loaded.audioSources)
        val changed = loaded.copy(audioSources = listOf(other, muzo))
        assertEquals(changed.audioSources, com.app.shadetube.core.Settings.fromJson(changed.toJson()).audioSources)
    }

    private val track = Track(name = "Saza-E-Maut", artists = listOf(ArtistRef(name = "KR\$NA"), ArtistRef(name = "Raftaar")), durationMs = 180000)
    private fun row(title: String = track.name, artist: String = "KR\$NA & Raftaar", seconds: Int = 180, id: String = "ok") =
        jsonOf("title" to title, "artist" to artist, "duration" to seconds, "id" to id)

    @Test fun rejectsWrongEditAndArtist() {
        for (version in listOf("Live", "Remix", "Sped Up", "Acoustic", "Remastered", "Instrumental")) {
            assertNull(AudioAddon.bestId(listOf(row(title = "${track.name} ($version)")), track))
        }
        for (bad in listOf(row(artist = "KR\$NA"), row(artist = "Raftaar, KR\$NA"), row(seconds = 0),
            row(seconds = 185), row(seconds = 1000), row(id = ".."))) {
            assertNull(AudioAddon.bestId(listOf(bad), track))
        }
    }

    @Test fun ranksAccurateCreditsAndLength() {
        val candidates = listOf(row(seconds = 178, id = "far"), row(title = "SAZA E MAUT", artist = "KR\$NA feat. Raftaar"))
        assertEquals("ok", AudioAddon.bestId(candidates, track))
    }

    @Test fun migrationAndOrder() {
        val old = Settings.fromJson(jsonOf("audioAddonSecret" to "one"))
        assertEquals("one", old.audioSources.single().secret)
        val list = listOf(AudioSource("two", enabled = false, tier = "high"), old.audioSources.single())
        val saved = old.copy(audioSources = list).toJson()
        assertEquals(list, Settings.fromJson(saved).audioSources)
        assertNull(saved["audioAddonSecret"])
    }

    @Test fun timeoutAdvancesAndDisabledSourcesStaySilent() = runTest {
        val tried = mutableListOf<String>()
        val list = listOf(AudioSource("off", enabled = false), AudioSource("slow"), AudioSource("fast", tier = "high"))
        val hit = AudioAddon.first(list, track, AudioQuality.Lossless) { id, _, tier ->
            tried.add(id)
            if (id == "slow") delay(8000)
            DirectStream(tier)
        }
        assertEquals(listOf("slow", "fast"), tried)
        assertEquals("high", hit?.audio?.url)
        assertTrue(testScheduler.currentTime < 3600)
        assertNull(AudioAddon.first(list, track, AudioQuality.Normal) { _, _, _ -> error("network") })
    }

    @Test fun manualSelectionAndOverallDeadline() = runTest {
        val list = List(5) { AudioSource("s$it", tier = "high") }
        val hit = AudioAddon.first(list, track, AudioQuality.Lossless, "s2") { id, _, tier -> DirectStream("$id/$tier") }
        assertEquals("s2/lossless", hit?.audio?.url)
        assertNull(AudioAddon.first(list, track, AudioQuality.High) { _, _, _ -> delay(6000); null })
        assertTrue(testScheduler.currentTime <= 3600)
    }
    @Test fun failedProviderDoesNotBlockNextOrRepeatSecrets() = runTest {
        val tried = mutableListOf<String>()
        val sources = listOf("a", "a", "b", "c").map { AudioSource(it) }
        val hit = AudioAddon.first(sources, track, AudioQuality.High) { id, _, _ ->
            tried.add(id)
            if (id == "a") throw java.io.IOException()
            if (id == "b") delay(5000)
            DirectStream(id)
        }
        assertEquals(listOf("a", "b", "c"), tried)
        assertEquals("c", hit?.audio?.url)
    }
}
