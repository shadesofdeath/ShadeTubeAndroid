package com.app.shadetube.ui.nowplaying

import com.app.shadetube.catalog.AlbumRef
import com.app.shadetube.catalog.ArtistRef
import com.app.shadetube.catalog.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSwipeTest {
    private fun target(offset: Float, velocity: Float = 0f, previous: Boolean = true, next: Boolean = true) =
        swipeTarget(offset, width = 1000f, velocity = velocity, flick = 800f, hasPrevious = previous, hasNext = next)

    @Test
    fun aQuarterOfTheWidthChangesTheSong() {
        assertEquals(0, target(-240f))
        assertEquals(1, target(-260f))
        assertEquals(0, target(240f))
        assertEquals(-1, target(260f))
        assertEquals(0, target(0f, velocity = -5000f))
    }

    @Test
    fun aFlickIsEnoughAndAFlickBackCancels() {
        assertEquals(1, target(-50f, velocity = -900f))
        assertEquals(-1, target(50f, velocity = 900f))
        assertEquals(0, target(-600f, velocity = 900f))
        assertEquals(0, target(600f, velocity = -900f))
    }

    @Test
    fun nothingHappensWithoutANeighbour() {
        assertEquals(0, target(-600f, velocity = -900f, next = false))
        assertEquals(0, target(600f, velocity = 900f, previous = false))
    }

    @Test
    fun longNamesShareTheLine() {
        assertEquals(100 to 50, splitLine(100, 50, 200))
        assertEquals(150 to 50, splitLine(400, 50, 200)) // a short album stays whole
        assertEquals(120 to 80, splitLine(400, 400, 200))
        assertEquals(60 to 140, splitLine(60, 400, 200)) // a short artist leaves the rest to the album
    }

    @Test
    fun onlyArtistsAndAlbumsWithAPageAreLinks() {
        val a = ArtistRef("mb-a", "A")
        val t = Track(id = "x", artists = listOf(a, ArtistRef("", "Plain"), a, ArtistRef("mb-b", "B")), album = AlbumRef("mb-al", "Album"))
        assertEquals(listOf("mb-a", "mb-b"), linkedArtists(t).map { it.id })
        assertTrue(hasAlbumPage(t))
        assertFalse(hasAlbumPage(t.copy(album = AlbumRef("", "Album"))))
        assertTrue(linkedArtists(t.copy(artists = listOf(ArtistRef("", "Local")))).isEmpty())
    }
}
