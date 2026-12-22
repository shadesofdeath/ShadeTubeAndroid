package com.app.shadetube.library

import com.app.shadetube.catalog.*
import com.app.shadetube.core.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** One songs-only request for guest typeahead. MB remains the fallback and entity catalog. */
internal object GuestSongs {
    private val video = Regex("[a-zA-Z0-9_-]{11}")
    private val time = Regex("(?:\\d+:)?\\d{1,2}:[0-5]\\d")
    suspend fun fetch(query: String): List<Track> = suspendCancellableCoroutine { cont ->
        val date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        val payload = jsonOf(
            "context" to jsonOf("client" to jsonOf("clientName" to "WEB_REMIX", "clientVersion" to "1.$date.01.00", "hl" to "en")),
            "query" to query, "params" to "EgWKAQIIAWoMEA4QChADEAQQCRAF"
        )
        val request = Request.Builder().url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        val call = Http.client.newCall(request)
        call.timeout().timeout(3000, TimeUnit.MILLISECONDS)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWith(Result.success(emptyList<Track>()))
            override fun onResponse(call: Call, response: Response) {
                val tracks = runCatching {
                    response.use {
                        val src = it.body.source()
                        if (!it.isSuccessful || src.request(2097153L)) emptyList()
                        else parse(parseJsonOrNull(src.readUtf8()))
                    }
                }.getOrDefault(emptyList())
                cont.resumeWith(Result.success(tracks))
            }
        })
    }

    fun parse(root: JsonElement?): List<Track> {
        val sections = root["contents"]["tabbedSearchResultsRenderer"]["tabs"][0]["tabRenderer"]["content"]["sectionListRenderer"]["contents"]
        return sections.arr.flatMap { it["musicShelfRenderer"]["contents"].arr }.mapNotNull { item ->
            val row = item["musicResponsiveListItemRenderer"]
            val id = row["playlistItemData"].str("videoId")
            if (!video.matches(id)) return@mapNotNull null
            fun runs(i: Int) = row["flexColumns"][i]["musicResponsiveListItemFlexColumnRenderer"]["text"]["runs"].arr
            val name = runs(0).firstOrNull().str("text")
            val meta = runs(1)
            fun category(run: JsonElement) = run["navigationEndpoint"]["browseEndpoint"]["browseEndpointContextSupportedConfigs"]["browseEndpointContextMusicConfig"].str("pageType")
            val artists = meta.filter { category(it) == "MUSIC_PAGE_TYPE_ARTIST" }.map { ArtistRef(name = it.str("text")) }
            val album = meta.firstOrNull { category(it) == "MUSIC_PAGE_TYPE_ALBUM" }.str("text")
            val length = meta.map { it.str("text") }.lastOrNull { time.matches(it) } ?: return@mapNotNull null
            val seconds = length.split(':').fold(0L) { total, part -> total * 60 + (part.toIntOrNull() ?: 0) }
            if (name.isBlank() || artists.isEmpty() || seconds !in 1L..86400L) return@mapNotNull null
            val art = row["thumbnail"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"].arr.mapNotNull {
                val url = it.str("url")
                if (url.startsWith("https://yt3.googleusercontent.com/") ||
                    url.startsWith("https://lh3.googleusercontent.com/") || url.startsWith("https://i.ytimg.com/"))
                    Image(url, it.int("width"), it.int("height")) else null
            }
            Track(id = "yt:$id", videoId = id, name = name, artists = artists,
                album = AlbumRef(name = album, images = art), durationMs = seconds.toInt() * 1000)
        }.distinctBy { it.id }.take(SearchRepository.RESULT_LIMIT)
    }
}
