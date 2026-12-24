package com.app.shadetube.widget

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.app.shadetube.R
import com.app.shadetube.core.appScope
import com.app.shadetube.playback.PlaybackModule
import com.app.shadetube.playback.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The Quick Settings tile: play / pause without opening the app. It is "on" while music plays, and shows the song
 * (Android 10+). With nothing loaded a tap resumes the last session or starts Liked Songs, like the widget's button.
 * The tile follows the player only while the panel shows it.
 */
class PlayerTileService : TileService() {
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        scope?.cancel()
        val m = PlaybackModule.instance ?: return show(playing = false, song = "")
        scope = MainScope().apply {
            launch {
                combine(m.player.status, m.player.current) { status, track -> status to track }.collect { (status, track) ->
                    show(playing = status == Status.Playing || status == Status.Buffering, song = track?.name.orEmpty())
                }
            }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val m = PlaybackModule.instance ?: return
        // The process scope: the system may unbind the tile right after the tap, and the start must still happen.
        appScope.launch(Dispatchers.Main) { WidgetAction.playPause(m) }
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        super.onDestroy()
    }

    private fun show(playing: Boolean, song: String) {
        val tile = qsTile ?: return
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.contentDescription = getString(if (playing) R.string.player_pause_cd else R.string.player_play_cd)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = song.ifEmpty { getString(if (playing) R.string.player_pause_cd else R.string.player_play_cd) }
        tile.updateTile()
    }
}
