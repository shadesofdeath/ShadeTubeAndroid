package com.app.shadetube.localfiles.tags

import com.app.shadetube.musicbrainz.MbParse
import com.app.shadetube.musicbrainz.MbParse.RecordingRelease
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Finding tags, on shortened real MusicBrainz replies (tag_search_*.json) and made-up rows for the rest. */
class TagLookupTest {
    private fun fixture(name: String): JsonElement {
        val dir = "src/test/java/com/app/shadetube/musicbrainz/fixtures/$name"
        return Json.parseToJsonElement(listOf(File(dir), File("app/$dir")).first { it.exists() }.readText())
    }

    private val wall by lazy { MbParse.parseRecordingReleases(fixture("tag_search_live.json")) }

    private fun row(title: String = "Song", artist: String = "Band", album: String = "Album", ms: Int = 200_000, comment: String = "",
                    type: String = "Album", secondary: List<String> = emptyList(), date: String = "2000", id: String = title + comment) =
        RecordingRelease(id, title, comment, listOf(artist), artist, ms, "g-$album", "r-$album", album, artist, type, secondary, true, date, 1, 1, 1)

    @Test
    fun cleansTheSearchText() {
        fun c(t: String, a: String = "") = TagLookup.clean(TagQuery(t, a)).let { it.title to it.artist }
        assertEquals("Title" to "Artist", c("Artist - Title (Official Video)"))
        assertEquals("Title" to "Artist", c("01 - Artist - Title [HD]"))
        assertEquals("Title" to "Artist", c("Artist - Title", "Artist"))
        assertEquals("Title" to "Artist", c("Title (feat. Someone)", "Artist"))
        assertEquals("Title" to "Artist", c("03. Title", "Artist feat. Someone"))
        assertEquals("99 Problems" to "JAY-Z", c("99 Problems", "JAY-Z"))
        assertEquals("Title (Live)" to "Artist", c("Title (Live)", "Artist"))
        // The part before the dash isn't the artist we know: it belongs to the title.
        assertEquals("One - Two" to "Artist", c("One - Two", "Artist"))
    }

    @Test
    fun searchTextIsEscaped() {
        val q = TagQuery("What? (AND/OR)", "AC/DC; Guest", "", 200_000)
        assertEquals(
            "+recording:(what\\? \\(and\\/or\\)) -video:true +artist:(ac\\/dc) +status:official dur:[195000 TO 205000]",
            TagLookup.lucene(q, officialOnly = true),
        )
        assertEquals("", TagLookup.lucene(TagQuery(" "), true))
    }

    @Test
    fun studioVersionBeforeLiveOnesAndBootlegs() {
        val r = TagLookup.rank(TagQuery("Comfortably Numb", "Pink Floyd", "", 382_000), wall)
        val best = r.first()
        assertEquals("The Wall", best.release.album)
        assertEquals("1979", best.release.date.take(4))
        assertEquals(382_320, best.release.lengthMs)
        assertEquals(2, best.release.disc) // an album with two discs
        assertEquals(2, best.release.discs)
        assertEquals(6, best.release.track)
        assertTrue(best.strong)
        assertTrue(r.size <= TagLookup.MAX_RESULTS)
        assertTrue(r.none { it.strong && "live" in it.release.comment })
        assertEquals("2", TagLookup.draftOf(best.release).disc)
    }

    @Test
    fun liveVersionWhenThatIsWhatTheFileSays() {
        val r = TagLookup.rank(TagQuery("Comfortably Numb (Live)", "Pink Floyd", "", 446_000), wall)
        assertTrue(r.first().release.comment, "live" in r.first().release.comment)
    }

    @Test
    fun remixesAndMixesAreNotTheSong() {
        val r = TagLookup.rank(TagQuery("Blue Monday", "New Order", "", 448_000), MbParse.parseRecordingReleases(fixture("tag_search_remix.json")))
        assertFalse("mix" in r.first().release.title.lowercase() + r.first().release.comment.lowercase())
        assertTrue(r.none { it.strong && "mix" in it.release.comment.lowercase() })
        val rows = listOf(row("Song (Club Remix)"), row("Song"))
        assertEquals("Song", TagLookup.rank(TagQuery("Song", "Band"), rows).first().release.title)
        assertEquals("Song (Club Remix)", TagLookup.rank(TagQuery("Song (Club Remix)", "Band"), rows).first().release.title)
    }

    @Test
    fun compilationsComeAfterTheAlbum() {
        val rows = listOf(row(album = "Hits", secondary = listOf("Compilation"), date = "1990"), row(album = "First", id = "Song"))
        assertEquals(listOf("First", "Hits"), TagLookup.rank(TagQuery("Song", "Band"), rows).map { it.release.album })
        // Unless the file says it is the compilation.
        assertEquals("Hits", TagLookup.rank(TagQuery("Song", "Band", "Hits"), rows).first().release.album)
    }

    @Test
    fun strongNeedsTheLengthToo() {
        fun strong(q: TagQuery) = TagLookup.rank(q, listOf(row())).first().strong
        assertTrue(strong(TagQuery("song", "BAND", "", 202_000)))
        assertFalse(strong(TagQuery("song", "BAND", "", 240_000)))
        assertFalse(strong(TagQuery("song", "BAND")))
        assertFalse(strong(TagQuery("song", "", "", 200_000)))
        assertFalse(strong(TagQuery("song", "band", "Something else", 200_000)))
        assertTrue(TagLookup.rank(TagQuery("completely different", "nobody"), listOf(row())).isEmpty())
    }

    @Test
    fun everythingIsSearchedOnlyWhenOfficialReleasesDoNotFit() = runBlocking {
        val asked = ArrayList<String>()
        val q = TagQuery("Song", "Band", "", 200_000)
        assertEquals(1, TagLookup.find(q) { asked += it; listOf(row()) }.size)
        assertEquals(1, asked.size)
        asked.clear()
        assertEquals("Song", TagLookup.find(q) { asked += it; if ("official" in it) emptyList() else listOf(row()) }.single().release.title)
        assertEquals(2, asked.size)
    }

    @Test
    fun albumDetails() {
        assertEquals(MbParse.AlbumDetails("A feat. B", "1979-11-30", "Progressive Rock"), MbParse.parseAlbumDetails(fixture("tag_album_details.json")))
        assertEquals("", MbParse.parseAlbumDetails(null).genre)
    }

    @Test
    fun emptyFieldsAreTickedOwnValuesOnlyForAStrongMatch() {
        val form = TagDraft(title = "Song", artists = "A;B", album = "Mine", track = "03")
        val found = TagDraft(title = "Song", artists = "A; B", album = "Theirs", track = "3", year = "1999")
        val weak = TagLookup.changes(form, found, strong = false)
        assertEquals(listOf(TagField.Album, TagField.Year), weak.map { it.field })
        assertEquals(listOf(false, true), weak.map { it.preselect })
        assertTrue(TagLookup.changes(form, found, strong = true).all { it.preselect })
        // Only what was ticked reaches the form.
        assertEquals(form.copy(year = "1999"), TagLookup.apply(form, weak.filter { it.preselect }))
    }
}
