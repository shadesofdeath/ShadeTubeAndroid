package com.app.shadetube.ui.shell

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.app.shadetube.MainActivity
import com.app.shadetube.R
import com.app.shadetube.core.Log

/**
 * The app shortcuts (long press on the launcher icon). Published from code rather than res/xml/shortcuts.xml: the
 * labels follow the in-app language, and the intent names this build's package (the r8test build has its own).
 * MainActivity hands the id to [ShellRequests.openShortcut]; the shell opens the page.
 */
object AppShortcuts {
    const val SEARCH = "search"
    const val LIKED = "liked"
    const val DOWNLOADS = "downloads"
    const val RADIO = "radio"
    val IDS = setOf(SEARCH, LIKED, DOWNLOADS, RADIO)

    private const val ACTION = "com.app.shadetube.action.SHORTCUT"

    /** Sets the shortcuts in [context]'s language. Cheap; called when MainActivity starts. */
    fun publish(context: Context) {
        val list = listOf(
            shortcut(context, SEARCH, R.string.nav_search, R.drawable.shortcut_search, rank = 0),
            shortcut(context, LIKED, R.string.library_liked_songs, R.drawable.shortcut_liked, rank = 1),
            shortcut(context, DOWNLOADS, R.string.downloads_title, R.drawable.shortcut_downloads, rank = 2),
            shortcut(context, RADIO, R.string.radio_title, R.drawable.shortcut_radio, rank = 3),
        )
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list) }
            .onFailure { Log.w("shortcuts", "could not publish: ${it.message}") }
    }

    /** Tells the launcher a shortcut was used (it may rank the shortcuts by use). */
    fun reportUsed(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ShellRequests.EXTRA_SHORTCUT)?.takeIf { it in IDS } ?: return
        runCatching { ShortcutManagerCompat.reportShortcutUsed(context, id) }
    }

    private fun shortcut(context: Context, id: String, @StringRes label: Int, @DrawableRes icon: Int, rank: Int): ShortcutInfoCompat {
        val text = context.getString(label)
        return ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(text)
            .setLongLabel(text)
            .setIcon(IconCompat.createWithResource(context, icon))
            .setRank(rank)
            .setIntent(
                Intent(context, MainActivity::class.java)
                    .setAction(ACTION)
                    .putExtra(ShellRequests.EXTRA_SHORTCUT, id)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
            .build()
    }
}
