package com.app.shadetube.lyrics

import com.app.shadetube.core.Http
import com.app.shadetube.core.parseJsonOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.util.concurrent.TimeUnit
import javax.xml.parsers.SAXParserFactory

internal object TimedFallback {
    const val NAME = "BetterLyrics"
    private val client by lazy {
        Http.client.newBuilder().followRedirects(false).callTimeout(3, TimeUnit.SECONDS).build()
    }

    suspend fun fetch(q: LyricsQuery): ProviderResult {
        val query = "s=" + Http.urlEncode(q.title) + "&a=" + Http.urlEncode(q.artist) +
            "&d=" + q.durationSec + if (q.album.isBlank()) "" else "&al=" + Http.urlEncode(q.album)
        for (host in listOf("api.betterlyrics.org", "lyrics-api.boidu.dev")) {
            currentCoroutineContext().ensureActive()
            try {
                val request = Request.Builder().url("https://$host/getLyrics?$query").header("Accept", "application/json").build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 401 || response.code == 404) return ProviderResult.notFound
                    if (response.code in 400..499) return ProviderResult.failed
                    if (response.isSuccessful) {
                        val raw = response.peekBody(524289).string()
                        if (raw.length > 524288) return ProviderResult.failed
                        val json = parseJsonOrNull(raw) as? JsonObject ?: return ProviderResult.failed
                        val xml = (json["ttml"] as? JsonPrimitive)?.content ?: return ProviderResult.notFound
                        return parse(xml, q.durationSec)?.let { ProviderResult.found(it) } ?: ProviderResult.notFound
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: java.io.IOException) {
                // Try the secondary host only for a transport or server error.
            }
        }
        return ProviderResult.failed
    }

    private fun millis(time: String?): Int? {
        val parts = time?.removeSuffix("s")?.split(':') ?: return null
        if (parts.size !in 1..3) return null
        var seconds = 0.0
        for (part in parts) seconds = seconds * 60 + (part.toDoubleOrNull() ?: return null)
        return if (seconds in 0.0..86400.0) (seconds * 1000).toInt() else null
    }

    internal fun parse(xml: String, duration: Int): Lyrics? {
        if (xml.length > 524288 || "<!" in xml) return null
        val lines = mutableListOf<LyricLine>()
        var start: Int? = null
        var length: Int? = null
        val text = StringBuilder()
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String, local: String, name: String, attrs: Attributes) {
                when (local) {
                    "body" -> length = millis(attrs.getValue("dur"))
                    "p" -> {
                        start = millis(attrs.getValue("begin"))
                        text.clear()
                    }
                }
            }
            override fun characters(chars: CharArray, offset: Int, count: Int) {
                if (start != null) text.append(chars, offset, count)
            }
            override fun endElement(uri: String, local: String, name: String) {
                if (local != "p") return
                val at = start ?: return
                start = null
                if (text.isNotBlank()) lines.add(LyricLine(at, text.toString().trim()))
            }
        }
        try {
            val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
            parser.parse(InputSource(xml.reader()), handler)
        } catch (_: Exception) { return null }
        if (lines.size < 2 || lines.zipWithNext().any { (a,b) -> a.timeMs > b.timeMs }) return null
        if (duration > 0 && (lines.last().timeMs > duration * 1000 ||
                length?.let { kotlin.math.abs(it - duration * 1000) > 5000 } == true)) return null
        return Lyrics(synced = true, lines = lines, source = NAME)
    }
}
