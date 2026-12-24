package com.app.shadetube.localfiles.tags

import com.app.shadetube.catalog.Album
import com.app.shadetube.links.Links
import com.app.shadetube.musicbrainz.MbParse
import com.app.shadetube.musicbrainz.MbParse.AlbumTrack
import kotlin.math.abs

/** Editing the tags of several songs at once: the fields that can be the same for all of them. */
object BatchTags {
    val FIELDS = listOf(TagField.Artists, TagField.Album, TagField.AlbumArtist, TagField.Year, TagField.Genre)

    /** What each field says in every song; null = they differ. */
    fun common(songs: List<TagDraft>): Map<TagField, String?> =
        FIELDS.associateWith { f -> songs.map { TagLookup.get(it, f) }.distinct().singleOrNull() }

    /**
     * [song] with the [values] typed into the form. Emptying a field removes it from every song - unless they differ,
     * where the empty field is how the form shows that and changes nothing.
     */
    fun edited(song: TagDraft, values: Map<TagField, String>, common: Map<TagField, String?>): TagDraft =
        values.entries.fold(song) { d, (f, v) ->
            if (v.trim() == common[f]?.trim() || (common[f] == null && v.isBlank())) d else TagLookup.set(d, f, v.trim())
        }
}

/** What is known of a file that should be one of an album's tracks. 0 / "" = unknown. */
data class AlbumFile(val title: String, val durationMs: Int = 0, val track: Int = 0, val disc: Int = 0)

/** The album track a file was taken for. [strong] = title and length agree. */
data class TrackFit(val track: AlbumTrack, val strong: Boolean)

/** Matching several files with one MusicBrainz album. */
object AlbumMatcher {
    const val MAX_RESULTS = 10
    private const val LENGTH_CLOSE_MS = 5000
    private const val ENOUGH = 0.5
    private val EDITION = Regex("""\s*[(\[][^)\]]*(deluxe|edition|remaster|version|bonus|expanded|explicit)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    fun cleanAlbum(name: String): String = name.replace(EDITION, "").trim().ifEmpty { name.trim() }

    fun lucene(album: String, artist: String): String {
        if (album.isBlank()) return ""
        fun words(s: String) = MbParse.luceneEscape(s.trim().lowercase())
        return "+releasegroup:(${words(cleanAlbum(album))})" + if (artist.isBlank()) "" else " +artist:(${words(artist.split(';').first())})"
    }

    fun rank(album: String, artist: String, found: List<Album>): List<Album> {
        val name = cleanAlbum(album)
        return found.map { a ->
            val names = TagLookup.similarity(name, a.name)
            val by = if (artist.isBlank()) names else TagLookup.similarity(artist, a.artists.joinToString(" ") { it.name })
            var score = names * 0.6 + by * 0.4
            if (a.secondaryTypes.isNotEmpty()) score -= 0.05
            if (!a.primaryType.equals("album", true)) score -= 0.02
            a to score
        }.filter { it.second >= 0.4 }.sortedByDescending { it.second }.map { it.first }.take(MAX_RESULTS)
    }

    /** For each file its track, or null. No track is given to two files; the best pairs come first. */
    fun assign(files: List<AlbumFile>, tracks: List<AlbumTrack>): List<TrackFit?> {
        class Pair(val file: Int, val track: Int, val score: Double, val strong: Boolean)
        val pairs = ArrayList<Pair>()
        for ((i, f) in files.withIndex()) {
            val title = Links.videoSong(f.title, "x - Topic").title // without "(Official Video)"
            for ((k, t) in tracks.withIndex()) {
                val name = TagLookup.similarity(title, t.title)
                val diff = if (f.durationMs > 0 && t.lengthMs > 0) abs(f.durationMs - t.lengthMs) else null
                val length = diff?.let { (1.0 - (it - 3000).coerceAtLeast(0) / 27_000.0).coerceAtLeast(0.0) }
                // Without a disc number the track number alone decides.
                val number = if (f.track > 0) (if (f.track == t.track && (f.disc == 0 || f.disc == t.disc)) 1.0 else 0.0) else null
                var sum = name * 4
                var weight = 4.0
                if (length != null) { sum += length * 3; weight += 3 }
                if (number != null) { sum += number * 2; weight += 2 }
                // A length alone fits many songs: the title or the number must say something too.
                if (sum / weight < ENOUGH || (name < 0.3 && number != 1.0)) continue
                val close = diff != null && diff <= LENGTH_CLOSE_MS
                pairs += Pair(i, k, sum / weight, close && (name >= 0.99 || (name >= 0.75 && number == 1.0)))
            }
        }
        val out = arrayOfNulls<TrackFit>(files.size)
        val used = HashSet<Int>()
        for (p in pairs.sortedByDescending { it.score }) {
            if (out[p.file] != null || p.track in used) continue
            used += p.track
            out[p.file] = TrackFit(tracks[p.track], p.strong)
        }
        return out.toList()
    }
}
