package com.app.shadetube.ui.nowplaying

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.view.TextureView
import android.view.Surface
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.R

internal fun Context.covers() = getSharedPreferences("player-art", Context.MODE_PRIVATE)

@Composable
internal fun MotionCover(uri: String, modifier: Modifier) {
    val context = LocalContext.current
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { resumed = true; onPauseOrDispose { resumed = false } }
    if (!resumed) return
    var ready by remember(uri) { mutableStateOf(false) }
    AndroidView(modifier = modifier.graphicsLayer { alpha = if (ready) 1f else 0f },
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    var decoder: MediaPlayer? = null
                    override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                        val player = MediaPlayer()
                        decoder = player
                        try {
                            val surface = Surface(st)
                            try { player.setSurface(surface) } finally { surface.release() }
                            player.setVolume(0f, 0f)
                            player.isLooping = true
                            player.setOnErrorListener { _, _, _ -> ready = false; true }
                            player.setOnInfoListener { _, what, _ ->
                                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) ready = true
                                false
                            }
                            player.setOnPreparedListener {
                                if (decoder === it && it.videoHeight > 0) {
                                    val ratio = it.videoWidth.toFloat() * h / it.videoHeight / w
                                    setTransform(android.graphics.Matrix().apply {
                                        setScale(maxOf(1f, ratio), maxOf(1f, 1f / ratio), w / 2f, h / 2f)
                                    })
                                    it.start()
                                }
                            }
                            player.setDataSource(context, android.net.Uri.parse(uri))
                            player.prepareAsync()
                        } catch (_: Exception) { player.release(); decoder = null }
                    }
                    override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                        decoder?.release()
                        decoder = null
                        ready = false
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) = Unit
                    override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) = Unit
                }
            }
        })
}

@Composable
internal fun MediaVolume() {
    val manager = LocalContext.current.getSystemService(AudioManager::class.java) ?: return
    val stream = AudioManager.STREAM_MUSIC
    val max = manager.getStreamMaxVolume(stream).coerceAtLeast(1)
    var level by remember { mutableFloatStateOf(manager.getStreamVolume(stream).toFloat()) }
    val resolver = LocalContext.current.contentResolver
    DisposableEffect(resolver) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { level = manager.getStreamVolume(stream).toFloat() }
        }
        resolver.registerContentObserver(android.provider.Settings.System.CONTENT_URI, true, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        ShadeIcon(R.drawable.ic_volume_low, null, tint = ink.copy(alpha = .55f), size = 18.dp)
        Slider(level, { value ->
        runCatching { manager.setStreamVolume(stream, value.toInt(), 0) }
        level = value
    }, Modifier.weight(1f).padding(horizontal = 8.dp).drawBehind {
        val r = 5.dp.toPx()
        val end = Offset(size.width - r, center.y)
        val start = Offset(r, center.y)
        val point = Offset(r + (size.width - 2*r) * level / max, center.y)
        drawLine(ink.copy(alpha = .2f), start, end, 4.dp.toPx(), StrokeCap.Round)
        drawLine(ink.copy(alpha = .62f), start, point, 4.dp.toPx(), StrokeCap.Round)
        drawCircle(ink.copy(alpha = .9f), r, point)
    }, enabled = !manager.isVolumeFixed,
        valueRange = 0f..max.toFloat(),
        colors = SliderDefaults.colors(thumbColor = Color.Transparent, activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent))
        ShadeIcon(R.drawable.ic_volume_high, null, tint = ink.copy(alpha = .55f), size = 18.dp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutputPanel(label: String, song: String, headphones: Boolean, dismiss: () -> Unit, switch: () -> Unit) {
    val context = LocalContext.current
    val green = Color(0xff1ed760)
    val facts by com.app.shadetube.AppGraph.player.facts.collectAsState()
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Color(0xff202020),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.63f).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Connect", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Surface(onClick = switch, color = Color(0xff2a2a2a), shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(label, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(listOfNotNull("This phone", facts?.badge).joinToString(" · "), color = Color.LightGray)
                        Text(song, color = green, maxLines = 2)
                    }
                    ShadeIcon(if (headphones) R.drawable.ic_headphones else R.drawable.ic_speaker, "Change device", tint = green, size = 44.dp)
                }
            }
            TextButton(onClick = switch) { Text("Choose audio output", color = Color.LightGray) }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = {
                runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    .onFailure { switch() }
            }, modifier = Modifier.fillMaxWidth().height(64.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xff292929))) { Text("Bluetooth", color = green) }
        }
    }
}
