package com.app.shadetube.library

import com.app.shadetube.catalog.*
import org.junit.Assert.*
import org.junit.Test

class SearchMixTest {
    private fun song(id: String, who: String = "Weeknd") =
        Track(id = id, name = id, artists = listOf(ArtistRef(name = who)))

    @Test fun mixBalancesArtistsAndRejectsNonMusic() {
        val a = song("Lights")
        val b = song("Forever", "Bro")
        val mix = listeningMix(listOf(a, a, b, song("radio:FM"), song("podcast:1")),
            listOf(song("Blinding"), a, song("More"), song("Extra"), song("No").copy(playable = false)))
        assertEquals(4, mix.size)
        assertEquals("Blinding", mix.first().id)
        assertEquals(b, mix[1])
        assertEquals(mix.size, mix.distinct().size)
    }

    @Test fun discoveriesKeepLeadingTilesAndRemoveDuplicates() {
        val a = song("A")
        val b = song("B")
        val c = song("C")
        assertEquals(listOf(a, b, c), withDiscoveries(listOf(a, b), listOf(b, c, c, song("radio:1"))))
    }

    @Test fun noInventedPicks() {
        assertTrue(listeningMix(emptyList(), emptyList()).isEmpty())
    }

    @Test fun completionsPreferPrefixAndIgnoreCase() {
        val result = SearchResults(tracks = listOf(song("Lights"), song("Light Me Up")))
        assertEquals(listOf("Lights", "Light Me Up", "Blinding Lights"),
            completions("lig", listOf("Blinding Lights"), listOf(song("LIGHTS")), result))
        assertEquals(listOf("Weeknd"), completions("wee", emptyList(), emptyList(), result))
        assertTrue(completions(" ", listOf("Song"), emptyList(), result).isEmpty())
    }
}
