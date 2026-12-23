package com.app.shadetube.localfiles.tags

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.app.shadetube.core.Log
import com.app.shadetube.localfiles.LocalFile
import com.app.shadetube.localfiles.LocalPaths
import com.app.shadetube.localfiles.LocalPlatform
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.SeekableByteChannel

/** A music file of the device: [key] is its content URI, or its path. */
class AndroidEditableFile(private val context: Context, override val key: String) : EditableFile {
    override fun openRead(): SeekableByteChannel? = LocalPlatform.openChannel(context.contentResolver, key, key)

    override fun openWrite(): SeekableByteChannel? {
        if (!key.startsWith("content://")) {
            val f = File(LocalPaths.canonical(key))
            return if (f.isFile && f.canWrite()) RandomAccessFile(f, "rw").channel else null
        }
        // "rw" leaves the content alone; "w" may empty the file.
        val pfd = context.contentResolver.openFileDescriptor(Uri.parse(key), "rw") ?: return null
        return ParcelFileDescriptor.AutoCloseOutputStream(pfd).channel
    }
}

/** What it takes to change one of the user's music files. */
sealed interface WriteAccess {
    class Ready(val file: EditableFile) : WriteAccess
    /** Android's own question "Allow ShadeTube to modify this audio file?" (11 and later). */
    class AskSystem(val request: IntentSender) : WriteAccess
    /** The storage permission (Android 9 and 10). */
    data object AskPermission : WriteAccess
    /** The folder was added when the app only asked to read it: it has to be picked again. */
    class AskFolder(val start: Uri) : WriteAccess
    data object Denied : WriteAccess
}

object LocalWriteAccess {
    /** The URI or path [LocalFile] is opened with. */
    fun keyOf(file: LocalFile): String = file.uri.ifEmpty { file.path }

    /** Whether to offer editing at all: a file another app opened with us is usually ours to read only. */
    fun mayAsk(context: Context, file: LocalFile): Boolean {
        val key = keyOf(file)
        if (!key.startsWith("content://")) return File(LocalPaths.canonical(key)).canWrite() || needsPermission(context)
        return isMedia(key) || LocalPaths.isTreeUri(key) || context.checkUriPermission(
            Uri.parse(key), Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Blocking: tries to open the file for writing (which changes nothing) and says what is missing. */
    fun check(context: Context, key: String): WriteAccess {
        val file = AndroidEditableFile(context, key)
        val opens = runCatching { file.openWrite()?.use { true } ?: false }
            .onFailure { Log.i("tags", "not writable yet: ${it.javaClass.simpleName}") }.getOrDefault(false)
        return when {
            opens -> WriteAccess.Ready(file)
            isMedia(key) || !key.startsWith("content://") -> when {
                needsPermission(context) -> WriteAccess.AskPermission
                Build.VERSION.SDK_INT >= 30 && isMedia(key) -> runCatching {
                    WriteAccess.AskSystem(MediaStore.createWriteRequest(context.contentResolver, listOf(Uri.parse(key))).intentSender)
                }.getOrElse { WriteAccess.Denied }
                else -> WriteAccess.Denied
            }
            LocalPaths.isTreeUri(key) -> {
                val media = mediaUriOf(context, Uri.parse(key))
                if (media != null) check(context, media) else WriteAccess.AskFolder(treeOf(Uri.parse(key)))
            }
            else -> WriteAccess.Denied
        }
    }

    /** The picked folder itself, where the folder picker should open. */
    private fun treeOf(document: Uri): Uri = runCatching {
        DocumentsContract.buildDocumentUriUsingTree(document, DocumentsContract.getTreeDocumentId(document))
    }.getOrDefault(document)

    private fun isMedia(uri: String) = uri.startsWith("content://media/")

    private fun needsPermission(context: Context) = Build.VERSION.SDK_INT <= 29 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    /** The device library's address of a document in a picked folder: Android can ask for that one with a single tap. */
    private fun mediaUriOf(context: Context, document: Uri): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        return runCatching {
            val uri = MediaStore.getMediaUri(context, document) ?: return null
            // A write request wants the item in its own collection, not in "files".
            val audio = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(MediaStore.getVolumeName(uri)), ContentUris.parseId(uri))
            // Not listed there (e.g. a folder with .nomedia): nothing to ask for.
            context.contentResolver.query(audio, arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { if (it.moveToFirst()) audio.toString() else null }
        }.getOrNull()
    }
}
