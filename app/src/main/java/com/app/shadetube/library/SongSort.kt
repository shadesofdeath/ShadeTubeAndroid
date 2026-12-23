package com.app.shadetube.library

import com.app.shadetube.catalog.Track
import com.app.shadetube.localfiles.LocalScanner
import java.text.CollationKey

/** The sort choices of the Local files and Downloads song lists. */
object SongSort {
    val options = listOf(TrackSort.Added, TrackSort.Title, TrackSort.Artist)

    /** A stored choice (Settings.localSort / downloadsSort); anything unknown is [default]. */
    fun parse(name: String, default: TrackSort): TrackSort = options.firstOrNull { it.name == name } ?: default

    /**
     * Sorted copy: newest first, by title, or by artist and album, in the order of the device language. Stable, so the
     * songs of an album keep the order they came in.
     */
    fun <T> sort(items: List<T>, by: TrackSort, track: (T) -> Track, added: (T) -> Long): List<T> {
        if (by == TrackSort.Added) return items.sortedByDescending(added)
        class Keyed(val item: T, val first: CollationKey, val second: CollationKey)
        val col = LocalScanner.collator()
        return items.map {
            val t = track(it)
            if (by == TrackSort.Artist) Keyed(it, col.getCollationKey(t.artistLine), col.getCollationKey(t.album.name))
            else Keyed(it, col.getCollationKey(t.name), col.getCollationKey(t.artistLine))
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.item }
    }
}
