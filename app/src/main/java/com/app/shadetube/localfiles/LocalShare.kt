package com.app.shadetube.localfiles

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.app.shadetube.AppGraph
import com.app.shadetube.MainActivity
import com.app.shadetube.catalog.Track
import com.app.shadetube.core.AppDispatchers
import com.app.shadetube.core.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/** How sharing went; everything but [Shared] is told to the user. */
enum class ShareResult { Shared, Gone, NoSpace, Failed }

/**
 * Copies of audio files another app may read (cache/shared/audio/<n>/<file name>, served by the FileProvider). Every
 * copy gets a folder of its own: it keeps its real name, and two files with the same name don't collide. Blocking.
 */
class SharedCopies(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {
    class NoSpace : IOException("not enough space for a copy")

    /** Removes the copies of earlier shares. Recent ones stay: the other app may still be reading them. */
    fun prune(maxAgeMs: Long = KEEP_MS) {
        for (d in dir.listFiles() ?: return) if (now() - d.lastModified() > maxAgeMs) d.deleteRecursively()
    }

    /** Copies [src] (closed by the caller) as [name]. Nothing is left behind when it fails. */
    fun copy(src: SeekableByteChannel, name: String): File {
        val size = src.size()
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $dir")
        if (dir.usableSpace < size + SPARE_BYTES) throw NoSpace()
        var n = now()
        var folder = File(dir, n.toString())
        while (!folder.mkdir()) {
            if (!folder.exists()) throw IOException("cannot create $folder")
            folder = File(dir, (++n).toString())
        }
        try {
            val out = File(folder, safeName(name))
            var copied = 0L
            out.outputStream().channel.use { to ->
                val buf = ByteBuffer.allocate(256 * 1024)
                src.position(0)
                while (src.read(buf) >= 0) {
                    buf.flip()
                    while (buf.hasRemaining()) copied += to.write(buf)
                    buf.clear()
                }
            }
            if (copied != size) throw IOException("copied $copied of $size bytes")
            return out
        } catch (e: Throwable) {
            folder.deleteRecursively()
            throw e
        }
    }

    companion object {
        const val KEEP_MS = 60 * 60 * 1000L
        private const val SPARE_BYTES = 10L shl 20

        /** Longest file name in UTF-8 bytes (the file systems' limit is 255). */
        private const val MAX_NAME_BYTES = 200

        /** [name] as one valid file name: a document provider may report anything. The extension survives a cut. */
        fun safeName(name: String): String {
            val clean = name.map { if (it < ' ' || it in "/\\:*?\"<>|") '_' else it }.joinToString("").trim().trimStart('.')
            if (clean.isEmpty()) return "audio"
            if (clean.toByteArray().size <= MAX_NAME_BYTES) return clean
            val dot = clean.lastIndexOf('.')
            val ext = if (dot > 0 && clean.length - dot <= 10) clean.substring(dot) else ""
            val stem = StringBuilder()
            var bytes = ext.toByteArray().size
            var i = 0
            while (i < clean.length - ext.length) {
                val cp = clean.codePointAt(i) // never half an emoji
                val s = String(Character.toChars(cp))
                bytes += s.toByteArray().size
                if (bytes > MAX_NAME_BYTES) break
                stem.append(s)
                i += s.length
            }
            return stem.toString().trimEnd() + ext
        }

        /** The type to announce for several files: their common one, else any audio. */
        fun commonType(types: List<String>): String = types.distinct().singleOrNull() ?: "audio/*"
    }
}

/** "Share file": the audio files of local tracks, through the system share sheet. */
object LocalShare {
    /** Copies bigger than this take a moment: the caller shows a message first. */
    private const val SLOW_COPY_BYTES = 30L shl 20

    private class Item(val file: LocalFile, val opener: LocalFileOpener)

    /** Call on the main thread; [onPreparing] = a large copy starts. */
    suspend fun share(context: Context, tracks: List<Track>, title: String, onPreparing: () -> Unit = {}): ShareResult = try {
        val items = withContext(AppDispatchers.io) {
            tracks.map { t ->
                val file = AppGraph.localFiles.fileFor(t.id)
                val opener = AppGraph.localFiles.openerFor(t.id)
                if (file == null || opener == null || !opener.exists(file)) null else Item(file, opener)
            }
        }.filterNotNull()
        when {
            items.isEmpty() || items.size < tracks.size -> ShareResult.Gone
            send(context, items, uris(context, items, copyAll = false, onPreparing), title) -> ShareResult.Shared
            // The media provider refused to pass its access on: hand out copies.
            send(context, items, uris(context, items, copyAll = true, onPreparing), title) -> ShareResult.Shared
            else -> ShareResult.Failed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: SharedCopies.NoSpace) {
        ShareResult.NoSpace
    } catch (e: Exception) {
        Log.w("local", "share failed: ${e.message}", e)
        ShareResult.Failed
    }

    /**
     * A song of the device's music library is shared by its MediaStore address, without a copy. The rest (documents of
     * a picked folder, plain paths, files another app opened with us) is only ours to read: it is copied.
     */
    private fun direct(context: Context, f: LocalFile): Boolean =
        f.uri.startsWith("content://media/") && "/audio/media/" in f.uri && LocalPlatform.hasAudioPermission(context)

    private suspend fun uris(context: Context, items: List<Item>, copyAll: Boolean, onPreparing: () -> Unit): List<Uri> {
        val copied = items.filter { copyAll || !direct(context, it.file) }.toSet()
        val bytes = withContext(AppDispatchers.io) { copied.sumOf { i -> i.opener.open(i.file)?.use { it.size() } ?: 0L } }
        if (bytes > SLOW_COPY_BYTES) onPreparing()
        return withContext(AppDispatchers.io) {
            val copies = SharedCopies(File(context.cacheDir, "shared/audio"))
            copies.prune()
            items.map { i ->
                if (i !in copied) return@map Uri.parse(i.file.uri)
                val channel = i.opener.open(i.file) ?: throw IOException("cannot open the file")
                val copy = channel.use { copies.copy(it, i.file.name) }
                FileProvider.getUriForFile(context, context.packageName + ".fileprovider", copy)
            }
        }
    }

    private fun send(context: Context, items: List<Item>, uris: List<Uri>, title: String): Boolean {
        val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = SharedCopies.commonType(items.map { it.file.mimeType })
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0])
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            // The read grant covers what the clip data names.
            clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, title)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(chooser) }
            .onFailure { Log.w("local", "share sheet refused: ${it.message}") }
            .isSuccess
    }
}
