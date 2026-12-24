package com.app.shadetube.ui.localfiles

import android.graphics.Bitmap
import com.app.shadetube.catalog.coverArt
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.Http
import com.app.shadetube.core.Log
import com.app.shadetube.localfiles.tags.CoverImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** An album's cover from the Cover Art Archive, ready to be written into a file. */
class OnlineCover(val bytes: ByteArray, val shown: Bitmap) {
    companion object {
        private const val MAX_DOWNLOAD = 10L shl 20

        /** null = there is none, or it can't be loaded now. */
        suspend fun load(releaseGroupId: String): OnlineCover? = quietly("cover") {
            withContext(AppDispatchers.io) {
                val urls = listOf(1200, 500).map { size -> coverArt(releaseGroupId).first { it.width == size }.url }
                for (url in urls) {
                    val got = runInterruptible { Http.getLimited(url, MAX_DOWNLOAD, 30_000, accept = { it.startsWith("image/") }) }
                    if (!got.isSuccess) continue // no picture in this size
                    val bytes = CoverImage.prepare(got.bytes) ?: continue
                    return@withContext CoverImage.preview(bytes)?.let { OnlineCover(bytes, it) }
                }
                null
            }
        }
    }
}

/** [block], or null when it fails: for what is nice to have. */
internal suspend fun <T> quietly(what: String, block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("tags", "$what failed: ${e.message}")
    null
}
