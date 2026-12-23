package com.app.shadetube.localfiles.tags

import com.app.shadetube.localfiles.LocalEntry
import com.app.shadetube.localfiles.LocalScanner
import com.app.shadetube.localfiles.LocalTags

/** The texts of the tag editor's fields. */
data class TagDraft(
    val title: String = "",
    /** Several are separated by ";". */
    val artists: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val track: String = "",
    val disc: String = "",
    val year: String = "",
    val genre: String = "",
) {
    /** Empty (no year) or four digits; anything else would be dropped on saving. */
    val yearValid: Boolean get() = year.isBlank() || year.trim().toIntOrNull() in 1000..9999

    /** What the user changed since the fields showed [from]. A field that says the same is left alone in the file. */
    fun editFrom(from: TagDraft, cover: CoverEdit = CoverEdit.Keep): TagEdit {
        fun text(now: String, before: String): String? = now.trim().takeIf { it != before.trim() }
        fun number(now: String, before: String): Int? = (now.trim().toIntOrNull() ?: 0).takeIf { it != (before.trim().toIntOrNull() ?: 0) }
        return TagEdit(
            title = text(title, from.title),
            artists = splitArtists(artists).takeIf { it != splitArtists(from.artists) },
            albumArtist = text(albumArtist, from.albumArtist),
            album = text(album, from.album),
            genre = text(genre, from.genre),
            discNumber = number(disc, from.disc),
            trackNumber = number(track, from.track),
            year = number(year, from.year),
            cover = cover,
        )
    }

    /** The file turned out to say [new] instead of [old]: untouched fields follow it, the user's changes stay. */
    fun rebase(old: TagDraft, new: TagDraft): TagDraft {
        fun pick(mine: String, before: String, now: String) = if (mine == before) now else mine
        return TagDraft(
            title = pick(title, old.title, new.title),
            artists = pick(artists, old.artists, new.artists),
            album = pick(album, old.album, new.album),
            albumArtist = pick(albumArtist, old.albumArtist, new.albumArtist),
            track = pick(track, old.track, new.track),
            disc = pick(disc, old.disc, new.disc),
            year = pick(year, old.year, new.year),
            genre = pick(genre, old.genre, new.genre),
        )
    }

    companion object {
        fun of(t: LocalTags) = TagDraft(
            title = t.title, artists = t.artists.joinToString("; "), album = t.album, albumArtist = t.albumArtist,
            track = number(t.trackNumber), disc = number(t.discNumber), year = number(t.year), genre = t.genre,
        )

        /** What the file name says, shown as a hint in empty fields and never saved. */
        fun guess(e: LocalEntry): TagDraft {
            val g = LocalScanner.fromFileName(LocalEntry(path = e.path, name = e.name))
            return TagDraft(title = g.title, artists = g.artists.joinToString("; "), track = number(g.trackNumber))
        }

        private fun number(n: Int) = if (n > 0) n.toString() else ""
        private fun splitArtists(s: String) = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    }
}
