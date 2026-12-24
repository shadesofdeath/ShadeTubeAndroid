package com.app.shadetube.stats

import com.app.shadetube.catalog.Track
import com.app.shadetube.core.arr
import com.app.shadetube.core.bool
import com.app.shadetube.core.get
import com.app.shadetube.core.int
import com.app.shadetube.core.jsonOf
import com.app.shadetube.core.long
import com.app.shadetube.core.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random

/** One condition of a [CustomList]. */
sealed interface ListRule {
    /** Streamed at least / at most [count] times, all time ([days] = 0) or in the last [days] days. */
    data class Plays(val atLeast: Boolean = true, val count: Int = 5, val days: Int = 0) : ListRule

    /** Last streamed in the last [days] days ([within]), or not in them (never streamed counts too). */
    data class LastPlayed(val within: Boolean = false, val days: Int = 90) : ListRule

    /** First streamed in the last [days] days. */
    data class FirstPlayed(val days: Int = 30) : ListRule

    /** Is (or is not) one of the liked songs. */
    data class Liked(val liked: Boolean = true) : ListRule

    /** The title, an artist or the album contains (or does not contain) [value]; ignored while [value] is blank. */
    data class Text(val field: TextField = TextField.Artist, val contains: Boolean = true, val value: String = "") : ListRule

    /** At least / under [minutes] long (songs of unknown length never match). */
    data class Length(val longer: Boolean = true, val minutes: Int = 5) : ListRule

    enum class TextField { Title, Artist, Album }
}

enum class ListSort { MostPlayed, LeastPlayed, RecentlyPlayed, LongestAgo, Random, Title, Artist }

/**
 * A smart playlist the user defined: songs from the listening history and the liked songs that match its [rules]
 * (all of them, or any with [matchAll] false), in [sort] order, at most [limit]. Built on the device by [CustomLists].
 */
data class CustomList(
    val id: String,
    val name: String,
    val matchAll: Boolean = true,
    val rules: List<ListRule> = emptyList(),
    val sort: ListSort = ListSort.MostPlayed,
    val limit: Int = 50,
    /** Unix seconds. */
    val createdAt: Long = 0,
)

/**
 * Custom smart playlists: the pure part ([evaluate], JSON). Same song rules as [SmartLists]: only streams count
 * (>= 30 s, or half of a short track), songs are merged by name + first artist, podcasts, radio and unnamed rows never
 * appear. The liked songs join the pool even when never streamed (0 plays, never played).
 */
object CustomLists {
    const val ID_PREFIX = "custom:"
    const val MAX_RULES = 12
    val LIMITS = listOf(25, 50, 100, 200, 500)
    val DAY_OPTIONS = listOf(7, 30, 90, 180, 365)
    private const val DAY = 86_400L

    fun smartId(id: String) = ID_PREFIX + id
    fun isCustom(smartId: String) = smartId.startsWith(ID_PREFIX)
    fun rawId(smartId: String) = smartId.removePrefix(ID_PREFIX)

    private fun excludedId(id: String) = id.startsWith("podcast:") || id.startsWith("radio:")

    private class Song(val track: Track, val key: String) {
        var liked = false
        /** Stream start times, oldest first (unix seconds). */
        var streams = LongArray(0)
        var count = 0
        fun add(t: Long) {
            if (count == streams.size) streams = streams.copyOf(maxOf(4, count * 2))
            streams[count++] = t
        }
        val first get() = if (count == 0) 0L else streams[0]
        val last get() = if (count == 0) 0L else streams[count - 1]
        fun since(t: Long): Int {
            var n = 0
            for (i in count - 1 downTo 0) if (streams[i] >= t) n++ else break
            return n
        }
    }

    /**
     * The songs of [list] now. [blocked] songs are left out before the limit. Random order is seeded with the list and
     * the local [day], so it holds for the day. Thread-agnostic.
     */
    fun evaluate(list: CustomList, input: SmartLists.Input, day: Long, blocked: (Track) -> Boolean = { false }): SmartList {
        val now = input.now
        val songs = ArrayList<Song>()
        val byKey = HashMap<String, Song>()
        val indexToSong = arrayOfNulls<Song>(input.tracks.size)
        for ((i, t) in input.tracks.withIndex()) {
            if (t.name.isEmpty() || excludedId(t.id)) continue
            val key = ListenKeys.of(t).track
            indexToSong[i] = byKey.getOrPut(key) { Song(ListenStats.toCatalog(t), key).also { songs += it } }
        }
        val plays = input.plays
        // Plays are oldest first, so each song's stream times stay sorted.
        for (p in 0 until plays.size) {
            val ti = plays.track(p)
            val s = indexToSong.getOrNull(ti) ?: continue
            if (!Listen.counts(plays.listenedMs(p), input.tracks[ti].durationMs)) continue
            s.add(plays.startedAt(p))
        }
        for (t in input.liked) {
            if (t.name.isEmpty() || excludedId(t.id)) continue
            val key = SmartLists.songKey(t)
            val s = byKey[key]
            if (s == null) {
                byKey[key] = Song(t, key).also { it.liked = true; songs += it }
            } else {
                s.liked = true
            }
        }
        // A liked song's catalog entry is richer (cover, album) than the history's copy.
        val likedByKey = input.liked.associateBy { SmartLists.songKey(it) }

        val rules = list.rules.filter { it !is ListRule.Text || it.value.isNotBlank() }
        fun matches(s: Song, r: ListRule): Boolean = when (r) {
            is ListRule.Plays -> {
                val n = if (r.days <= 0) s.count else s.since(now - r.days * DAY)
                if (r.atLeast) n >= r.count else n <= r.count
            }
            is ListRule.LastPlayed -> {
                val recent = s.count > 0 && now - s.last <= r.days * DAY
                if (r.within) recent else !recent
            }
            is ListRule.FirstPlayed -> s.count > 0 && now - s.first <= r.days * DAY
            is ListRule.Liked -> s.liked == r.liked
            is ListRule.Text -> {
                val needle = statsFold(r.value.trim())
                val hay = when (r.field) {
                    ListRule.TextField.Title -> listOf(s.track.name)
                    ListRule.TextField.Artist -> s.track.artists.map { it.name }
                    ListRule.TextField.Album -> listOf(s.track.album.name)
                }
                val hit = hay.any { statsFold(it).contains(needle) }
                if (r.contains) hit else !hit
            }
            is ListRule.Length -> {
                val ms = s.track.durationMs.toLong()
                ms > 0 && if (r.longer) ms >= r.minutes * 60_000L else ms < r.minutes * 60_000L
            }
        }
        val picked = songs.filter { s ->
            when {
                rules.isEmpty() -> true
                list.matchAll -> rules.all { matches(s, it) }
                else -> rules.any { matches(s, it) }
            }
        }.filter { !blocked(it.track) }

        val byTitle = compareBy<Song> { statsFold(it.track.name) }.thenBy { it.key }
        val sorted = when (list.sort) {
            ListSort.MostPlayed -> picked.sortedWith(compareByDescending<Song> { it.count }.thenByDescending { it.last }.then(byTitle))
            ListSort.LeastPlayed -> picked.sortedWith(compareBy<Song> { it.count }.thenBy { it.last }.then(byTitle))
            ListSort.RecentlyPlayed -> picked.sortedWith(compareByDescending<Song> { it.last }.then(byTitle))
            ListSort.LongestAgo -> picked.sortedWith(compareBy<Song> { it.last }.then(byTitle))
            ListSort.Title -> picked.sortedWith(byTitle)
            ListSort.Artist -> picked.sortedWith(
                compareBy<Song> { statsFold(it.track.artists.firstOrNull()?.name.orEmpty()) }.then(byTitle),
            )
            ListSort.Random -> picked.sortedBy { it.key }.shuffled(Random(SmartLists.seedFor(smartId(list.id), day)))
        }
        val chosen = sorted.take(list.limit.coerceAtLeast(1))
        return SmartList(
            id = smartId(list.id),
            kind = SmartLists.Kind.Custom,
            name = list.name,
            tracks = chosen.map { likedByKey[it.key] ?: it.track },
            streams = chosen.sumOf { it.count },
            day = day,
        )
    }

    // --- JSON (custom-lists.json: {"lists":[...]}) --------------------------------------------------------------

    fun ruleJson(r: ListRule): JsonObject = when (r) {
        is ListRule.Plays -> jsonOf("type" to "plays", "atLeast" to r.atLeast, "count" to r.count, "days" to r.days)
        is ListRule.LastPlayed -> jsonOf("type" to "lastPlayed", "within" to r.within, "days" to r.days)
        is ListRule.FirstPlayed -> jsonOf("type" to "firstPlayed", "days" to r.days)
        is ListRule.Liked -> jsonOf("type" to "liked", "liked" to r.liked)
        is ListRule.Text -> jsonOf("type" to "text", "field" to r.field.name, "contains" to r.contains, "value" to r.value)
        is ListRule.Length -> jsonOf("type" to "length", "longer" to r.longer, "minutes" to r.minutes)
    }

    fun ruleFrom(j: JsonElement?): ListRule? = when (j.str("type")) {
        "plays" -> ListRule.Plays(j.bool("atLeast", true), j.int("count", 5).coerceIn(0, 100_000), j.int("days").coerceIn(0, 3650))
        "lastPlayed" -> ListRule.LastPlayed(j.bool("within"), j.int("days", 90).coerceIn(1, 3650))
        "firstPlayed" -> ListRule.FirstPlayed(j.int("days", 30).coerceIn(1, 3650))
        "liked" -> ListRule.Liked(j.bool("liked", true))
        "text" -> ListRule.Text(
            runCatching { ListRule.TextField.valueOf(j.str("field")) }.getOrDefault(ListRule.TextField.Artist),
            j.bool("contains", true), j.str("value").take(200),
        )
        "length" -> ListRule.Length(j.bool("longer", true), j.int("minutes", 5).coerceIn(1, 600))
        else -> null
    }

    fun listJson(l: CustomList): JsonObject = jsonOf(
        "id" to l.id, "name" to l.name, "matchAll" to l.matchAll, "rules" to JsonArray(l.rules.map(::ruleJson)),
        "sort" to l.sort.name, "limit" to l.limit, "createdAt" to l.createdAt,
    )

    fun listFrom(j: JsonElement?): CustomList? {
        val id = j.str("id").ifEmpty { return null }
        return CustomList(
            id = id,
            name = j.str("name").take(100),
            matchAll = j.bool("matchAll", true),
            rules = j["rules"].arr.mapNotNull(::ruleFrom).take(MAX_RULES),
            sort = runCatching { ListSort.valueOf(j.str("sort")) }.getOrDefault(ListSort.MostPlayed),
            limit = j.int("limit", 50).coerceIn(1, LIMITS.last()),
            createdAt = j.long("createdAt"),
        )
    }

    fun fileJson(lists: List<CustomList>): JsonObject = jsonOf("lists" to JsonArray(lists.map(::listJson)))

    fun fromFile(j: JsonElement?): List<CustomList> = j["lists"].arr.mapNotNull(::listFrom).distinctBy { it.id }
}
