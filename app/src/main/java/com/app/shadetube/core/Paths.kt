package com.app.shadetube.core

import android.content.Context
import android.os.Environment
import com.app.shadetube.localfiles.LocalPaths
import java.io.File

/**
 * Where user data lives (port of core/Paths). The desktop app's %LOCALAPPDATA%\ShadeTube maps to the app's private
 * files dir; file names inside it are kept identical to the C++ app (settings.json, library.json, session.json, ...).
 *
 *  - [appData]   persistent private data (settings, library, caches that must survive: matches.json, hashes)
 *  - [cacheDir]  persistent-ish caches the app manages and prunes itself (images, lyrics, mb, podcasts)
 *  - [tempDir]   system cache dir: the OS may delete it at any time (stream buffers, scratch files)
 *  - [downloadsDir] download root: app-specific external Music dir (no permission needed) unless Settings picks
 *    another folder ([sharedDownloadsDir] or one from the folder picker, checked with [canHoldDownloads])
 */
object Paths {
    private lateinit var ctx: Context

    fun init(context: Context) {
        ctx = context.applicationContext
        Log.attach(logDir)
    }

    val isInitialized: Boolean get() = ::ctx.isInitialized

    val appData: File get() = ctx.filesDir.ensure()
    val logDir: File get() = File(appData, "logs").ensure()
    val cacheDir: File get() = File(appData, "cache").ensure()
    val imageCacheDir: File get() = File(cacheDir, "images").ensure()
    val tempDir: File get() = ctx.cacheDir.ensure()
    val settingsFile: File get() = File(appData, "settings.json")

    /** Default download root: <external app files>/Music/ShadeTube, or a private folder when no external storage. */
    val defaultDownloadsDir: File
        get() = (ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.let { File(it, "ShadeTube") }
            ?: File(appData, "Music/ShadeTube")).ensure()

    /** The download root in effect ([Settings.downloadsDir] when set and usable). */
    val downloadsDir: File
        get() {
            val custom = SettingsStore.current.downloadsDir
            if (custom.isNotEmpty()) {
                val f = File(custom)
                if (f.ensure().isDirectory && f.canWrite()) return f
            }
            return defaultDownloadsDir
        }

    /** The shared download folder Settings offers: <phone storage>/Download/ShadeTube (other apps see it; kept on uninstall). */
    @Suppress("DEPRECATION")
    val sharedDownloadsDir: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ShadeTube")

    /**
     * True when downloads can be saved in [dir]. Since Android 11 an app may only write some file types in some shared
     * folders, so this runs the steps a download takes (partial file + its .json, rename, .lrc sidecar) on a hidden
     * probe and removes it again. Call off the main thread.
     */
    fun canHoldDownloads(dir: File): Boolean {
        if (!dir.isDirectory && !dir.mkdirs()) return false
        val base = ".shadetube-probe-${System.nanoTime()}"
        val part = File(dir, "$base.mp3.part")
        val partJson = File(dir, "$base.mp3.part.json")
        val done = File(dir, "$base.mp3")
        val lrc = File(dir, "$base.lrc")
        return try {
            part.writeBytes(byteArrayOf(0))
            partJson.writeText("{}")
            part.renameTo(done) && done.isFile && run { lrc.writeText(""); lrc.isFile }
        } catch (_: Exception) {
            false
        } finally {
            listOf(part, partJson, done, lrc).forEach { it.delete() }
        }
    }

    /**
     * The file path of a folder picked with the system folder picker (a SAF tree URI), or null when it is not a
     * folder on the device's storage (a cloud provider, a virtual root).
     */
    fun pathOfPickedFolder(treeUri: String): String? {
        val id = LocalPaths.treeIdOf(treeUri) ?: return null
        return when (LocalPaths.authorityOf(treeUri)) {
            LocalPaths.EXTERNAL_STORAGE_AUTHORITY -> LocalPaths.externalStoragePath(id)
            // The Downloads shortcut: real folders come as "raw:/storage/...", virtual ones as "msf:<n>".
            DOWNLOADS_AUTHORITY -> if (id.startsWith("raw:")) LocalPaths.externalStoragePath(id) else null
            else -> null
        }
    }

    private const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"

    fun file(name: String): File = File(appData, name)
    fun cache(name: String): File = File(cacheDir, name)

    private fun File.ensure(): File = also { if (!it.exists()) it.mkdirs() }
}
