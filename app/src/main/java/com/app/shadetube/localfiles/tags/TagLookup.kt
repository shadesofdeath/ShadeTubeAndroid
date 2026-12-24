package com.app.shadetube.localfiles.tags

import com.app.shadetube.core.Text
import com.app.shadetube.links.Links
import com.app.shadetube.musicbrainz.MbParse
import com.app.shadetube.musicbrainz.MbParse.RecordingRelease
import kotlin.math.abs

/** What is known about a file, for finding it in MusicBrainz. [durationMs] 0 = unknown. */
data class TagQuery(val title: String, val artist: String = "", val album: String = "", val durationMs: Int = 0)

/** A song on one album, and how well it fits the file. */
data class TagMatch(
    val release: RecordingRelease,
    /** 0..1 */
    val score: Double,
    /** Title, artist, length and album (what is known of them) all agree. */
    val strong: Boolean,
    /** Its length minus the file's; null when either is unknown. */
    val lengthDiffMs: Int?,
)

enum class TagField { Title, Artists, Album, AlbumArtist, Track, Disc, Year, Genre }

/** One line of the comparison. [preselect] = ticked to begin with. */
data class TagChange(val field: TagField, val old: String, val new: String, val preselect: Boolean)

/** Finding a file's tags in MusicBrainz: the search text, the order of the results, the differences to the form. */
object TagLookup {
    const val MAX_RESULTS = 10
    /** From this difference on, two lengths are shown as different. */
    const val LENGTH_SHOWN_MS = 3000
    private const val LENGTH_STRONG_MS = 5000
    /** The same recording is on dozens of compilations; the list has room for other recordings too. */
    private const val PER_RECORDING = 3
    private const val GOOD_ENOUGH = 0.75

    // ---- search text ----------------------------------------------------------------------------------------------
    private val NUMBER = Regex("""^\d{1,3}(\.\s*|\s+-\s+|_+)(?=\D)""")
    private val FEATURING = Regex("""\s*[(\[](feat|ft|featuring)\b[^)\]]*[)\]]|\s+(feat|ft|featuring)\.?\s.*$""", RegexOption.IGNORE_CASE)

    /** "01 - Artist - Title (Official Video)" -> title "Title", artist "Artist". */
    fun clean(q: TagQuery): TagQuery {
        val raw = q.title.replace('_', ' ').trim()
        val numbered = raw.replace(NUMBER, "").ifBlank { raw }
        val artist = q.artist.replace('_', ' ').trim()
        val split = Links.videoSong(numbered, artist)
        // "Artist - Title" is taken apart only when that artist is the one we know, or none is known.
        val splitFits = artist.isEmpty() || similarity(split.artist, artist) >= 0.8
        val title = if (splitFits) split.title else Links.videoSong(numbered, "x - Topic").title
        return q.copy(
            title = title.replace(FEATURING, "").trim().ifEmpty { raw },
            artist = artist.ifEmpty { split.artist }.replace(FEATURING, "").trim(),
            album = q.album.trim(),
        )
    }

    /**
     * Finds [q] with [recordings] (a Lucene query -> MusicBrainz's answer). Official releases first: concert bootlegs
     * would crowd out the album version of a well-known song. Everything only when those don't fit.
     */
    suspend fun find(q: TagQuery, recordings: suspend (String) -> List<RecordingRelease>): List<TagMatch> {
        if (q.title.isBlank()) return emptyList()
        val official = recordings(lucene(q, officialOnly = true))
        val first = rank(q, official)
        if (first.any { it.score >= GOOD_ENOUGH }) return first
        return rank(q, (official + recordings(lucene(q, officialOnly = false))).distinctBy { it.recordingId + it.releaseGroupId })
    }

    /** Lucene: the title and the artist must fit, the album and the length only move a result up. */
    fun lucene(q: TagQuery, officialOnly: Boolean): String {
        fun words(s: String) = MbParse.luceneEscape(s.lowercase())
        if (q.title.isBlank()) return ""
        val sb = StringBuilder("+recording:(${words(q.title)}) -video:true")
        val artist = q.artist.split(';').first().trim()
        if (artist.isNotEmpty()) sb.append(" +artist:(${words(artist)})")
        if (officialOnly) sb.append(" +status:official")
        if (q.album.isNotBlank()) sb.append(" release:(${words(q.album)})")
        if (q.durationMs > 0) sb.append(" dur:[${maxOf(0, q.durationMs - LENGTH_STRONG_MS)} TO ${q.durationMs + LENGTH_STRONG_MS}]")
        return sb.toString()
    }

    // ---- ranking --------------------------------------------------------------------------------------------------
    private val VERSIONS = listOf(
        "live", "remix", "acoustic", "instrumental", "karaoke", "demo", "edit", "cover", "extended", "remaster", "remastered", "mix", "dub", "unplugged",
    )

    private fun words(s: String): List<String> =
        Text.normalizeForMatch(s.replace("'", "").replace("’", "")).split(' ').filter { it.isNotEmpty() }

    /** 0..1: the share of words both have. */
    fun similarity(a: String, b: String): Double {
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val left = y.toMutableList()
        val common = x.count { left.remove(it) }
        return 2.0 * common / (x.size + y.size)
    }

    private fun versions(s: String): Set<String> = words(s).filter { it in VERSIONS }
        .map { if (it == "remastered") "remaster" else it }.toSet() - "remaster" // a remaster is the same song

    fun rank(query: TagQuery, hits: List<RecordingRelease>): List<TagMatch> {
        val q = clean(query)
        val wanted = versions(q.title) + versions(q.album)
        val all = hits.map { r ->
            // "(live)" may be in the title, in MusicBrainz's comment or only in the kind of album.
            val has = versions(r.title) + versions(r.comment) + r.secondaryTypes.map { it.lowercase() }.filter { it == "live" || it == "remix" || it == "demo" }
            val otherVersion = (has - wanted).isNotEmpty() || (versions(q.title) - has).isNotEmpty()
            val title = similarity(q.title, r.title.replace(FEATURING, ""))
            val artist = if (q.artist.isEmpty()) null
            else maxOf(similarity(q.artist, r.artistLine), r.artists.maxOfOrNull { similarity(q.artist.split(';').first(), it) } ?: 0.0)
            val diff = if (q.durationMs > 0 && r.lengthMs > 0) r.lengthMs - q.durationMs else null
            val length = diff?.let { d -> (1.0 - (abs(d) - LENGTH_SHOWN_MS).coerceAtLeast(0) / 27_000.0).coerceAtLeast(0.0) }
            val album = if (q.album.isEmpty()) null else similarity(q.album, r.album)

            var sum = title * 4
            var weight = 4.0
            fun add(value: Double?, w: Double) { if (value != null) { sum += value * w; weight += w } }
            add(artist, 3.0)
            add(length, 2.0)
            add(album, 2.0)
            var score = sum / weight
            if (otherVersion) score -= 0.25
            // Between equals: the original album rather than a single, a compilation or a bootleg.
            if (!r.official) score -= 0.05
            if (r.secondaryTypes.any { it.equals("compilation", true) }) score -= 0.04
            else if (!r.primaryType.equals("album", true)) score -= 0.02
            val strong = title >= 0.99 && (artist ?: 0.0) >= 0.99 && diff != null && abs(diff) <= LENGTH_STRONG_MS &&
                (album == null || album >= 0.8) && !otherVersion
            TagMatch(r, score.coerceIn(0.0, 1.0), strong, diff)
        }
        val perRecording = HashMap<String, Int>()
        return all.filter { it.score >= 0.35 }
            // The oldest release of equal ones is the original.
            .sortedWith(compareByDescending<TagMatch> { Math.round(it.score * 100) }.thenBy { it.release.date.ifEmpty { "9999" } })
            .distinctBy { m -> listOf(m.release.title, m.release.artistLine, m.release.album, m.release.year).joinToString("|") { it.toString().lowercase() } }
            .filter { m -> perRecording.merge(m.release.recordingId, 1, Int::plus)!! <= PER_RECORDING }
            .take(MAX_RESULTS)
    }

    // ---- comparison -----------------------------------------------------------------------------------------------
    /** What MusicBrainz says about the song, as the form would show it. */
    fun draftOf(r: RecordingRelease, genre: String = ""): TagDraft = TagDraft(
        title = r.title,
        artists = r.artists.joinToString("; "),
        album = r.album,
        albumArtist = r.albumArtist,
        track = if (r.track > 0) r.track.toString() else "",
        // The only disc needs no number.
        disc = if (r.discs > 1 && r.disc > 0) r.disc.toString() else "",
        year = if (r.year in 1000..9999) r.year.toString() else "",
        genre = genre,
    )

    /** The fields [found] would change. Empty ones are ticked; the user's own values only for a [strong] match. */
    fun changes(form: TagDraft, found: TagDraft, strong: Boolean): List<TagChange> = TagField.entries.mapNotNull { f ->
        val old = get(form, f).trim()
        val new = get(found, f).trim()
        val same = when (f) {
            TagField.Artists -> list(old) == list(new)
            TagField.Track, TagField.Disc, TagField.Year -> old.toIntOrNull() == new.toIntOrNull()
            else -> old == new
        }
        if (new.isEmpty() || same) null else TagChange(f, old, new, old.isEmpty() || strong)
    }

    fun apply(form: TagDraft, changes: List<TagChange>): TagDraft = changes.fold(form) { d, c -> set(d, c.field, c.new) }

    internal fun set(d: TagDraft, f: TagField, value: String): TagDraft = when (f) {
        TagField.Title -> d.copy(title = value)
        TagField.Artists -> d.copy(artists = value)
        TagField.Album -> d.copy(album = value)
        TagField.AlbumArtist -> d.copy(albumArtist = value)
        TagField.Track -> d.copy(track = value)
        TagField.Disc -> d.copy(disc = value)
        TagField.Year -> d.copy(year = value)
        TagField.Genre -> d.copy(genre = value)
    }

    private fun list(s: String) = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }

    internal fun get(d: TagDraft, f: TagField): String = when (f) {
        TagField.Title -> d.title
        TagField.Artists -> d.artists
        TagField.Album -> d.album
        TagField.AlbumArtist -> d.albumArtist
        TagField.Track -> d.track
        TagField.Disc -> d.disc
        TagField.Year -> d.year
        TagField.Genre -> d.genre
    }
}
