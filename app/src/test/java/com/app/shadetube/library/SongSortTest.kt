package com.app.shadetube.library

import com.app.shadetube.catalog.Track
import com.app.shadetube.core.Settings
import com.app.shadetube.localfiles.LocalEntry
import com.app.shadetube.localfiles.LocalGroups
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSortTest {
    private val tracks = listOf(
        track("1", "banana", "Zoe", album = "B").copy(addedAt = 10),
        track("2", "Apple", "adam", album = "B").copy(addedAt = 30),
        track("3", "\u00c1rbol", "Adam", album = "A").copy(addedAt = 20),
        track("4", "Cherry", "Adam", album = "A").copy(addedAt = 20),
    )

    private fun sorted(by: TrackSort): String = SongSort.sort(tracks, by, { it }, Track::addedAt).joinToString("") { it.id }

    @Test
    fun titleIgnoresCaseAndSortsAccentsWithTheirLetter() = assertEquals("2314", sorted(TrackSort.Title))

    @Test
    fun artistThenAlbumKeepsTheOrderInsideAnAlbum() = assertEquals("3421", sorted(TrackSort.Artist))

    @Test
    fun recentIsNewestFirst() = assertEquals("2341", sorted(TrackSort.Added))

    @Test
    fun storedChoiceSurvivesAndUnknownFallsBack() {
        val s = Settings.fromJson(Settings(localSort = "Artist", downloadsSort = "nonsense").toJson())
        assertEquals(TrackSort.Artist, SongSort.parse(s.localSort, TrackSort.Title))
        assertEquals(TrackSort.Added, SongSort.parse(s.downloadsSort, TrackSort.Added))
        assertEquals(TrackSort.Title, SongSort.parse("Duration", TrackSort.Title))
    }

    /** The search of Local files and Downloads. */
    @Test
    fun searchMatchesTitleArtistAndAlbumWithoutAccents() {
        val list = listOf(track("1", "Canci\u00f3n"), track("2", "Other", "Canciones SA"), track("3", "Third", album = "Mis CANCIONES"), track("4", "No"))
        assertEquals(listOf("1", "2", "3"), LocalGroups.filterTracks(list, " cancion ").map { it.id })
        assertEquals(4, LocalGroups.filterTracks(list, "  ").size)
        assertEquals(0, LocalGroups.filterTracks(list, "zzz").size)
    }

    @Test
    fun foldersListTheirOwnSongs() {
        val entries = listOf("/m/Music/a.mp3", "/m/Music 2/b.mp3", "/m/Music/sub/c.mp3").map { LocalEntry(path = it) }
        val groups = LocalGroups.folders(listOf("/m/Music", "/m/Music 2", "/m/Empty"), entries)
        assertEquals(listOf("Music", "Music 2", "Empty"), groups.map { it.title })
        assertEquals(listOf(listOf(0, 2), listOf(1), emptyList()), groups.map { it.trackIndices })
        assertEquals(listOf("Music 2"), LocalGroups.filter(groups, "music 2").map { it.title })
    }
}
