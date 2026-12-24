package com.app.shadetube.localfiles

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import com.app.shadetube.core.Log

/**
 * Change notifications for [LocalAutoSync]: MediaStore's audio table (when a MediaStore folder is listed) and the
 * children of each picked SAF folder (providers that support it, such as the device's own storage, report there; the
 * others are covered by the foreground / periodic rescans). [watch] replaces what is observed; main thread.
 */
class LocalAutoSyncWatcher(context: Context, private val sync: LocalAutoSync) {
    private val resolver = context.applicationContext.contentResolver
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = sync.onChange()
        override fun onChange(selfChange: Boolean, uri: Uri?) = sync.onChange()
    }
    private var watched: List<String>? = null

    /** Observes [folders] (Settings.localFolders); nothing when [enabled] is false. */
    fun watch(folders: List<String>, enabled: Boolean) {
        val target = if (enabled) folders else emptyList()
        if (target == watched) return
        watched = target
        runCatching { resolver.unregisterContentObserver(observer) }
        if (target.isEmpty()) return
        val uris = LinkedHashSet<Uri>()
        if (target.any { !LocalPaths.isTreeUri(it) }) uris += MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        for (f in target.filter { LocalPaths.isTreeUri(it) }) {
            runCatching {
                val tree = f.toUri()
                uris += DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            }
        }
        for (u in uris) {
            runCatching { resolver.registerContentObserver(u, true, observer) }
                .onFailure { Log.w(TAG, "can't watch $u: ${it.message}") }
        }
        Log.i(TAG, "watching ${uris.size} location(s)")
    }

    private companion object {
        const val TAG = "LocalAutoSync"
    }
}
