package com.app.shadetube.playback

import com.app.shadetube.catalog.Track
import com.app.shadetube.core.Http
import com.app.shadetube.core.arr
import com.app.shadetube.core.bool
import com.app.shadetube.core.get
import com.app.shadetube.core.long
import com.app.shadetube.core.obj
import com.app.shadetube.core.parseJsonOrNull
import com.app.shadetube.core.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.Proxy
import java.net.UnknownHostException
import java.text.Normalizer
import java.util.Locale

/** HTTP audio sources using a manifest, track search, and a direct stream URL. */
internal object AudioAddon {
    private val marks = Regex("\\p{M}+")
    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    internal val client by lazy {
        Http.client.newBuilder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .dns { host ->
                val addresses = Dns.SYSTEM.lookup(host)
                if (addresses.any { Http.isLocalHost(it.hostAddress.orEmpty(), resolve = false) }) {
                    throw UnknownHostException("The add-on must use a public host.")
                }
                addresses
            }
            .build()
    }

    fun manifestUrl(value: String): HttpUrl? {
        if (value.length > 4096) return null
        val url = publicHttps(value.trim()) ?: return null
        if (url.fragment != null) return null
        if (url.encodedPath.endsWith(".json", ignoreCase = true)) return url
        return url.newBuilder()
            .encodedPath(url.encodedPath.trimEnd('/') + "/manifest.json")
            .build()
    }

    suspend fun validateAndSeal(input: String): String = withContext(Dispatchers.IO) {
        val url = manifestUrl(input) ?: throw IOException()
        validate(url)
        AddonSecret.seal(url.toString())
    }

    private suspend fun validate(url: HttpUrl) {
        val manifest = read(url)
        val resources = manifest["resources"].arr.mapNotNull { (it as? JsonPrimitive)?.content }
        if (manifest.str("id").isBlank() || manifest.str("name").isBlank() ||
            manifest.str("version").isBlank() || "search" !in resources || "stream" !in resources
        ) throw IOException()
    }

    suspend fun test(secret: String) = withContext(Dispatchers.IO) {
        val url = manifestUrl(AddonSecret.open(secret)) ?: throw IOException()
        validate(url)
        url.host
    }

    suspend fun resolve(secret: String, track: Track): DirectStream? = withTimeoutOrNull(4500L) {
        try {
            withContext(Dispatchers.IO) { search(AddonSecret.open(secret), track) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Never include provider URLs or exception messages in diagnostics.
            null
        }
    }

    private suspend fun search(value: String, track: Track): DirectStream? {
        val manifest = manifestUrl(value) ?: return null
        val title = normalized(track.name)
        val artist = normalized(track.artistLine)
        if (title.isBlank() || artist.isBlank() || track.durationMs <= 0) return null
        val query = endpoint(manifest, "search")
            .addQueryParameter("q", "${track.name} ${track.artistLine}").build()
        val hit = read(query)["tracks"].arr.asSequence().take(100)
            .filter {
                val id = it.str("id")
                id.isNotBlank() && id.length <= 512 && id != "." && id != ".." &&
                    normalized(it.str("title")) == title && normalized(it.str("artist")) == artist &&
                    it.long("duration") in 1L..2147483L && kotlin.math.abs(it.long("duration") * 1000L - track.durationMs) <= 4000
            }.minByOrNull { kotlin.math.abs(it.long("duration") * 1000L - track.durationMs) } ?: return null
        val stream = endpoint(manifest, "stream").addPathSegment(hit.str("id"))
            .addQueryParameter("quality", "LOSSLESS").build()
        val result = read(stream)
        if (result.bool("encrypted")) return null
        val url = publicHttps(result.str("url", result.str("streamUrl"))) ?: return null
        return DirectStream(url.toString())
    }

    private fun endpoint(manifest: HttpUrl, path: String) = manifest.newBuilder()
        .encodedPath(manifest.encodedPath.substringBeforeLast('/') + "/" + path)

    private suspend fun read(url: HttpUrl) = runInterruptible(Dispatchers.IO) {
        val response = Http.getLimited(
            url.toString(), maxBytes = 256 * 1024, timeoutMs = 2500, client = client,
        ).requireSuccess("Add-on")
        parseJsonOrNull(response.body)?.takeIf { it.obj != null || it.arr.isNotEmpty() }
            ?: throw IOException("The add-on returned an invalid JSON response.")
    }

    private fun publicHttps(value: String): HttpUrl? = value.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() &&
            !Http.isLocalHost(it.host, resolve = false)
    }

    private fun normalized(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKD)
            .replace(marks, "")
            .lowercase(Locale.ROOT)
            .replace(punctuation, " ")
            .trim()
}
