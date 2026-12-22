package com.app.shadetube.library

import com.app.shadetube.catalog.Track
import com.app.shadetube.catalog.SearchResults

/** Rank saved deep cuts alongside repeats, with a cap on each artist. No remote history upload. */
internal fun listeningMix(plays: List<Track>, liked: List<Track>): List<Track> {
    fun Track.artist() = artists.firstOrNull()?.name.orEmpty().trim().lowercase()
    fun Track.song() = artist() + "|" + name.trim().lowercase()
    fun eligible(t: Track) = t.playable && t.id.isNotBlank() && t.name.isNotBlank() &&
        !t.isPodcastEpisode && !t.id.startsWith("radio:") && t.artist().isNotEmpty()
    val recent = plays.take(150).filter(::eligible)
    val saved = liked.take(400).filter(::eligible)
    val taste = mutableMapOf<String, Double>()
    recent.forEachIndexed { i, t ->
        taste[t.artist()] = (taste[t.artist()] ?: 0.0) + 1.0 / (1 + i / 15.0)
    }
    val repeats = recent.groupingBy { it.song() }.eachCount()
    val favorites = saved.map { it.song() }.toSet()
    val ranked = (saved + recent).distinctBy { it.song() }.sortedByDescending {
        val frequency = repeats[it.song()] ?: 0
        (taste[it.artist()] ?: 0.0) + minOf(frequency, 4) +
            (if (it.song() in favorites) 2 else 0) + (if (frequency == 0) 2 else 0)
    }
    val bins = ranked.groupBy { it.artist() }.values
    return (0..2).flatMap { pass -> bins.mapNotNull { it.getOrNull(pass) } }.take(12)
}

/** Keep the first two visible tiles stable when the radio pool arrives. */
internal fun withDiscoveries(base: List<Track>, discoveries: List<Track>): List<Track> {
    val seen = base.mapTo(hashSetOf()) { it.id }
    val extra = discoveries.filter {
        it.playable && it.id.isNotEmpty() && !it.isPodcastEpisode && !it.id.startsWith("radio:") && seen.add(it.id)
    }.take(6)
    val mix = base.toMutableList()
    extra.forEachIndexed { i, track -> mix.add(minOf(mix.size, 2 + 3 * i), track) }
    return mix.take(16)
}

internal fun completions(input: String, recent: List<String>, songs: List<Track>, result: SearchResults?): List<String> {
    val q = input.trim()
    if (q.isEmpty()) return emptyList()
    val names = buildList {
        addAll(recent.take(20))
        result?.artists?.take(4)?.forEach { add(it.name) }
        (result?.tracks.orEmpty().take(6) + songs.take(40)).forEach {
            add(it.name)
            it.artists.firstOrNull()?.let { a -> add(a.name) }
        }
        result?.albums?.take(4)?.forEach { add(it.name) }
    }
    return names.filter { it.length > q.length && it.contains(q, true) }
        .distinctBy { it.lowercase() }.sortedByDescending { it.startsWith(q, true) }.take(6)
}
