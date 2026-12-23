package com.app.shadetube.localfiles.tags

import com.app.shadetube.catalog.Album
import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.musicbrainz.MbParse
import com.app.shadetube.musicbrainz.MbParse.AlbumTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BatchTagsTest {
    private val one = TagDraft(title = "One", artists = "Band", album = "Album", track = "1", year = "2000", genre = "Rock")
    private val two = TagDraft(title = "Two", artists = "Band; Guest", album = "Album", track = "2", year = "2000")
    private val common = BatchTags.common(listOf(one, two))

    @Test
    fun differingFieldsHaveNoCommonValue() {
        assertEquals("Album", common[TagField.Album])
        assertEquals("2000", common[TagField.Year])
        assertEquals("", common[TagField.AlbumArtist])
        assertNull(common[TagField.Artists])
        assertNull(common[TagField.Genre])
        assertFalse(TagField.Title in common || TagField.Track in common || TagField.Disc in common)
    }

    @Test
    fun onlyEditedFieldsChange() {
        assertEquals(two, BatchTags.edited(two, emptyMap(), common))
        // Typed and deleted again: the songs keep what each of them has.
        assertEquals(two, BatchTags.edited(two, mapOf(TagField.Artists to "", TagField.Album to "Album"), common))
        assertEquals(two.copy(genre = "Pop", artists = "Other"), BatchTags.edited(two, mapOf(TagField.Genre to " Pop ", TagField.Artists to "Other"), common))
        // A common value that was emptied is removed.
        assertEquals("", BatchTags.edited(one, mapOf(TagField.Year to ""), common).year)
    }

    private val tracks = listOf(
        AlbumTrack("Intro", lengthMs = 60_000, disc = 1, track = 1),
        AlbumTrack("Another Brick in the Wall, Part 1", lengthMs = 190_000, disc = 1, track = 2),
        AlbumTrack("Another Brick in the Wall, Part 2", lengthMs = 240_000, disc = 1, track = 3),
        AlbumTrack("Hey You", lengthMs = 280_000, disc = 2, track = 1),
        AlbumTrack("Intro", lengthMs = 95_000, disc = 2, track = 2),
    )

    private fun places(vararg files: AlbumFile) =
        AlbumMatcher.assign(files.toList(), tracks).map { f -> f?.let { it.track.disc to it.track.track } }

    @Test
    fun filesFindTheirTracks() {
        assertEquals(
            listOf(2 to 1, 1 to 3, 1 to 2),
            places(AlbumFile("Hey You", 280_500), AlbumFile("Another Brick in the Wall Part 2", 239_000), AlbumFile("Another Brick in the Wall Part 1", 191_000)),
        )
        // The same title twice: the length decides, whatever the order.
        assertEquals(listOf(2 to 2, 1 to 1), places(AlbumFile("Intro", 95_000), AlbumFile("Intro", 60_000)))
        // ... or the disc.
        assertEquals(listOf(2 to 2), places(AlbumFile("Intro", track = 2, disc = 2)))
    }

    @Test
    fun aTrackIsGivenOnceAndStrangersGetNone() {
        val fits = AlbumMatcher.assign(listOf(AlbumFile("Hey You", 280_000), AlbumFile("Hey You", 281_000)), tracks)
        assertEquals(1, fits.count { it != null })
        assertEquals(listOf(null), places(AlbumFile("Something Else", 280_000)))
        assertEquals(emptyList<TrackFit?>(), AlbumMatcher.assign(emptyList(), tracks))
        assertEquals(listOf(null), AlbumMatcher.assign(listOf(AlbumFile("Hey You")), emptyList()))
    }

    @Test
    fun onlySureMatchesArePreselected() {
        fun strong(f: AlbumFile) = AlbumMatcher.assign(listOf(f), tracks).single()?.strong
        assertEquals(true, strong(AlbumFile("Hey You", 281_000)))
        assertEquals(false, strong(AlbumFile("Hey You", 330_000))) // a live version
        assertEquals(false, strong(AlbumFile("Hey You"))) // length unknown
        assertEquals(false, strong(AlbumFile("Track 01", 60_000, track = 1)))
    }

    private fun album(name: String, artist: String, type: String = "Album", vararg secondary: String) =
        Album(id = "$name/$artist", name = name, artists = listOf(ArtistRef(name = artist)), primaryType = type, secondaryTypes = secondary.toList())

    @Test
    fun albumSearch() {
        assertEquals("The Wall", AlbumMatcher.cleanAlbum("The Wall (Deluxe Edition)"))
        assertEquals("(Version)", AlbumMatcher.cleanAlbum("(Version)"))
        assertEquals("+releasegroup:(back in black) +artist:(ac\\/dc)", AlbumMatcher.lucene("Back in Black [2003 Remaster]", "AC/DC; X"))
        assertEquals("", AlbumMatcher.lucene(" ", "AC/DC"))
        val found = listOf(
            album("The Wall Live", "Pink Floyd", "Album", "Live"), album("The Wall", "Tribute Band"),
            album("Zebra", "Nobody"), album("The Wall", "Pink Floyd"),
        )
        val ranked = AlbumMatcher.rank("The Wall (Remastered Version)", "Pink Floyd", found)
        assertEquals("The Wall/Pink Floyd", ranked.first().id)
        assertTrue(ranked.none { it.name == "Zebra" })
    }

    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    @Test
    fun albumTracksWithDiscs() {
        val file = "src/test/java/com/app/shadetube/musicbrainz/fixtures/release_lookup.json"
        val real = MbParse.parseAlbumTracks(json(listOf(File(file), File("app/$file")).first { it.exists() }.readText()))
        assertEquals(listOf(1, 2, 3), real.map { it.track })
        assertEquals(AlbumTrack("Aşk", listOf("Tarkan"), 262_160, 1, 1), real.first())

        val two = MbParse.parseAlbumTracks(json("""{"artist-credit":[{"name":"Band","artist":{"id":"b","name":"Band"}}],"media":[
            {"position":1,"tracks":[{"position":1,"title":"A","length":1000}]},
            {"position":2,"tracks":[{"position":1,"length":null,"recording":{"title":"B","length":2000}}]}]}"""))
        assertEquals(listOf(AlbumTrack("A", listOf("Band"), 1000, 1, 1), AlbumTrack("B", listOf("Band"), 2000, 2, 1)), two)
        assertEquals(emptyList<AlbumTrack>(), MbParse.parseAlbumTracks(json("{}")))
    }

    @Test
    fun editionWithEnoughTracks() {
        fun release(id: String, n: Int, status: String = "Official") = """{"id":"$id","status":"$status","media":[{"track-count":$n}]}"""
        val rg = json("""{"releases":[${release("usual", 10)},${release("box", 60)},${release("deluxe", 18)},${release("copy", 16, "Bootleg")}]}""")
        val usual = MbParse.pickRepresentativeRelease(rg)
        assertEquals(usual, MbParse.pickReleaseFor(rg, 5))
        assertEquals("deluxe", MbParse.pickReleaseFor(rg, 15))
        assertEquals("box", MbParse.pickReleaseFor(rg, 100))
        assertEquals("", MbParse.pickReleaseFor(json("{}"), 3))
    }
}
