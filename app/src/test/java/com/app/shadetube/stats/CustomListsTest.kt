package com.app.shadetube.stats

import com.app.shadetube.catalog.AlbumRef
import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.catalog.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomListsTest {
    private val day = 86_400L
    private val now = 2_000_000_000L

    private fun lt(id: String, name: String, artist: String, album: String = "", ms: Long = 200_000) =
        ListenTrack(id = id, name = name, artists = listOf(ArtistRef("", artist)), albumName = album, durationMs = ms)

    private val tracks = listOf(
        lt("a", "Alpha", "Mira Tan", "First"), // 0
        lt("b", "Beta", "Mira Tan", "First"), // 1
        lt("c", "Gamma", "Other Band", ms = 420_000), // 2
        lt("d", "Delta", "Other Band"), // 3
        lt("p", "Episode", "Pod", ms = 3_000_000).copy(id = "podcast:x"), // 4: never listed
    )

    /** a: 6 streams, the last 2 days ago; b: 2 streams 200 days ago; c: 1 stream yesterday; d: a 10 s skip only. */
    private val plays = PlayList.of(
        buildList {
            for (k in 6 downTo 1) add(Play(0, now - (k + 1) * day, 180_000))
            add(Play(1, now - 201 * day, 180_000))
            add(Play(1, now - 200 * day, 180_000))
            add(Play(2, now - day, 400_000))
            add(Play(3, now - day, 10_000))
            add(Play(4, now - day, 3_000_000))
        }.sortedBy { it.startedAt },
    )

    private val likedOnly = Track(id = "e", name = "Epsilon", artists = listOf(ArtistRef("", "Mira Tan")), album = AlbumRef("al", "Liked LP"))
    private val likedB = Track(id = "b", name = "Beta", artists = listOf(ArtistRef("", "Mira Tan")), album = AlbumRef("al2", "First"))

    private fun eval(list: CustomList, blocked: (Track) -> Boolean = { false }) =
        CustomLists.evaluate(list, SmartLists.Input(tracks, plays, listOf(likedOnly, likedB), now), 100, blocked)

    private fun names(list: CustomList) = eval(list).tracks.map { it.name }

    @Test
    fun noRulesListsEverySongMostPlayedFirst() {
        // d has no counted stream (0 plays) but stays in the pool; the podcast never shows.
        assertEquals(listOf("Alpha", "Beta", "Gamma", "Delta", "Epsilon"), names(CustomList("x", "All")))
        val r = eval(CustomList("x", "All"))
        assertEquals("custom:x", r.id)
        assertEquals(SmartLists.Kind.Custom, r.kind)
        assertEquals("All", r.name)
        assertEquals(9, r.streams)
    }

    @Test
    fun playsRules() {
        assertEquals(listOf("Alpha", "Beta"), names(CustomList("x", "n", rules = listOf(ListRule.Plays(true, 2)))))
        assertEquals(listOf("Alpha"), names(CustomList("x", "n", rules = listOf(ListRule.Plays(true, 2, days = 30)))))
        assertEquals(listOf("Delta", "Epsilon", "Gamma"), names(CustomList("x", "n", rules = listOf(ListRule.Plays(false, 1)), sort = ListSort.Title)))
    }

    @Test
    fun likedButNotPlayedIn90Days() {
        val l = CustomList("x", "Forgotten", rules = listOf(ListRule.Liked(true), ListRule.LastPlayed(within = false, days = 90)), sort = ListSort.Title)
        assertEquals(listOf("Beta", "Epsilon"), names(l))
        // The liked copy (with its album) wins over the history's.
        assertEquals("al2", eval(l).tracks.first { it.name == "Beta" }.album.id)
    }

    @Test
    fun anyMatchAndTextAndLength() {
        val any = CustomList(
            "x", "n", matchAll = false, sort = ListSort.Title,
            rules = listOf(ListRule.Text(ListRule.TextField.Album, true, "liked"), ListRule.Length(true, 6)),
        )
        assertEquals(listOf("Epsilon", "Gamma"), names(any))
        val notArtist = CustomList("x", "n", sort = ListSort.Title, rules = listOf(ListRule.Text(ListRule.TextField.Artist, false, "MIRA")))
        assertEquals(listOf("Delta", "Gamma"), names(notArtist))
        // A blank text rule is ignored.
        assertEquals(5, eval(CustomList("x", "n", rules = listOf(ListRule.Text(value = "  ")))).tracks.size)
        val first = CustomList("x", "n", rules = listOf(ListRule.FirstPlayed(30)), sort = ListSort.Title)
        assertEquals(listOf("Alpha", "Gamma"), names(first))
    }

    @Test
    fun sortsLimitAndBlocklist() {
        assertEquals("Gamma", names(CustomList("x", "n", sort = ListSort.RecentlyPlayed)).first())
        // Never played comes first when sorting by longest ago.
        assertEquals(listOf("Delta", "Epsilon"), names(CustomList("x", "n", sort = ListSort.LongestAgo)).take(2).sorted())
        assertEquals(listOf("Alpha", "Beta"), names(CustomList("x", "n", limit = 2)))
        val r1 = names(CustomList("x", "n", sort = ListSort.Random))
        assertEquals(r1, names(CustomList("x", "n", sort = ListSort.Random))) // stable for the day
        assertEquals(5, r1.size)
        assertEquals(listOf("Beta", "Gamma"), eval(CustomList("x", "n", limit = 2)) { it.name == "Alpha" }.tracks.map { it.name })
    }

    @Test
    fun jsonRoundTrip() {
        val l = CustomList(
            "id1", "Mine", matchAll = false, sort = ListSort.LongestAgo, limit = 100, createdAt = 42,
            rules = listOf(
                ListRule.Plays(false, 3, 30), ListRule.LastPlayed(true, 7), ListRule.FirstPlayed(90), ListRule.Liked(false),
                ListRule.Text(ListRule.TextField.Title, false, "remix"), ListRule.Length(false, 3),
            ),
        )
        val back = CustomLists.fromFile(CustomLists.fileJson(listOf(l)))
        assertEquals(listOf(l), back)
        val junk = CustomLists.listFrom(kotlinx.serialization.json.JsonObject(emptyMap()))
        assertTrue(junk == null)
        assertNotNull(CustomLists.ruleFrom(CustomLists.ruleJson(ListRule.Liked())))
    }
}
