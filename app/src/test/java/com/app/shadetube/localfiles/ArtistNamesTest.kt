package com.app.shadetube.localfiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistNamesTest {
    private fun split(vararg values: String, kept: List<String> = emptyList()) = ArtistNames(kept).split(values.toList())

    @Test
    fun splitsAtTheThreeSeparators() {
        assertEquals(listOf("A One", "B Two", "C Three", "D Four"), split("A One, B Two/C Three;D Four"))
        assertEquals(listOf("Ana", "Beto"), split("Ana / Beto", "beto", "ANA")) // each once
        assertEquals(listOf("Ana & Beto"), split("Ana & Beto"))
        assertEquals(listOf("Ana"), split("Ana, "))
        assertEquals(listOf(",/"), split(",/")) // never nothing at all
        assertEquals(emptyList<String>(), split())
    }

    @Test
    fun everyKnownNameStaysWhole() {
        for (n in ArtistNames.KNOWN) {
            assertEquals(listOf(n), split(n))
            assertEquals(listOf("Guest", n.lowercase(), "Other"), split("Guest, ${n.lowercase()} / Other"))
        }
    }

    @Test
    fun knownNamesInOtherSpellings() {
        assertEquals(listOf("EARTH, WIND AND FIRE", "The Emotions"), split("EARTH, WIND AND FIRE, The Emotions"))
        assertEquals(listOf("Tyler,The Creator", "Kali Uchis"), split("Tyler,The Creator, Kali Uchis"))
        assertEquals(listOf("AC/DC feat. X", "Y"), split("AC/DC feat. X, Y"))
        assertEquals(listOf("Crosby, Stills, Nash & Young"), split("Crosby, Stills, Nash & Young"))
        // Only whole words: "Snow, Now" is not "Now, Now".
        assertEquals(listOf("Snow", "Now"), split("Snow, Now"))
    }

    @Test
    fun separatorsInsideNames() {
        assertEquals(listOf("10,000 Maniacs", "R.E.M."), split("10,000 Maniacs, R.E.M."))
        assertEquals(listOf("Sammy Davis, Jr. & Count Basie", "Dean Martin"), split("Sammy Davis, Jr. & Count Basie, Dean Martin"))
        assertEquals(listOf("Beatles, The", "Ana"), split("Beatles, The; Ana"))
        assertEquals(listOf("Ana", "The Band"), split("Ana, The Band"))
        assertEquals(listOf("M/A/R/R/S", "Ana"), split("M/A/R/R/S, Ana"))
        assertEquals(listOf("Ana w/ Beto"), split("Ana w/ Beto"))
    }

    @Test
    fun ownNames() {
        assertEquals(listOf("Simon", "Paul"), split("Simon, Paul"))
        assertEquals(listOf("Simon, Paul", "Ana"), split("Simon, Paul/Ana", kept = listOf(" simon, paul ")))
        // Signs in a name are not read as a pattern.
        assertEquals(listOf("(A+B), C*", "D"), split("(A+B), C*, D", kept = listOf("(A+B), C*")))
        assertTrue(ArtistNames.hasSeparator("A/B") && ArtistNames.hasSeparator("A, B"))
        assertFalse(ArtistNames.hasSeparator("Plain"))
    }

    // ---- the Albums and Artists tabs
    private val entries = listOf(
        LocalEntry(path = "/m/1", title = "1", artists = listOf("Zoe, Ana"), album = "Mix", albumArtist = "Various Artists"),
        LocalEntry(path = "/m/2", title = "2", artists = listOf("Zoe"), album = "Mix", albumArtist = "Various Artists"),
        LocalEntry(path = "/m/3", title = "3", artists = listOf("Ana"), album = "Mix", albumArtist = "Various Artists"),
        LocalEntry(path = "/m/4", title = "4", artists = listOf("Beto/Ana"), album = "Solo"),
        LocalEntry(path = "/m/5", title = "5", artists = listOf("Beto"), album = "Solo"),
        LocalEntry(path = "/m/6", title = "6", artists = listOf("Xavi"), album = "Zeta", albumArtist = "Xavi"),
    )
    private val tracks = entries.map { LocalFormats.toTrack(it, ArtistNames()) }

    @Test
    fun everyArtistHasAnEntry() {
        val g = LocalGroups.artists(tracks).associate { it.title to it.trackIndices }
        assertEquals(mapOf("Ana" to listOf(0, 2, 3), "Beto" to listOf(3, 4), "Xavi" to listOf(5), "Zoe" to listOf(0, 1)), g)
    }

    @Test
    fun albumsByAlbumArtistOrArtist() {
        val byAlbumArtist = LocalGroups.albums(entries, tracks)
        assertEquals(listOf("Solo" to "Beto", "Mix" to "Various Artists", "Zeta" to "Xavi"), byAlbumArtist.map { it.title to it.artist })
        assertEquals(listOf(3, 4), byAlbumArtist[0].trackIndices) // a guest doesn't start another album
        val byArtist = LocalGroups.albums(entries, tracks, AlbumOrder.Artist)
        assertEquals(listOf("Solo" to "Beto", "Zeta" to "Xavi", "Mix" to "Zoe"), byArtist.map { it.title to it.artist })
        assertEquals(byAlbumArtist.map { it.key }.toSet(), byArtist.map { it.key }.toSet())
        // Both names find the album either way.
        for (g in listOf(byAlbumArtist, byArtist)) for (q in listOf("various", "zoe")) assertEquals(listOf("Mix"), LocalGroups.filter(g, q).map { it.title })
        assertEquals(AlbumOrder.Artist, AlbumOrder.of("artist"))
        assertEquals(AlbumOrder.AlbumArtist, AlbumOrder.of("something else"))
    }
}
