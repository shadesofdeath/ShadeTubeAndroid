package com.app.shadetube.ui.nowplaying

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.app.shadetube.playback.CurrentSource
import com.app.shadetube.playback.StreamFacts

@Composable
private fun WaveMark(ink: Color) {
    Canvas(Modifier.size(16.dp, 11.dp)) {
        val w = size.width / 6f
        val h = size.height
        val wave = androidx.compose.ui.graphics.Path()
        repeat(3) { index ->
            val start = index * w
            wave.moveTo(start, h * .52f)
            wave.cubicTo(start + w, -h * .75f, start + w * 3, h * 1.75f, start + w * 4, h * .48f)
        }
        drawPath(wave, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 1.15.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
internal fun AudioInfoButton(facts: StreamFacts?, source: CurrentSource, modifier: Modifier,
    track: com.app.shadetube.catalog.Track? = null, details: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val provider = when {
        source.addonName.isNotBlank() -> source.addonName
        source.local -> "Local file"
        source.live -> "Radio"
        source.direct -> "Podcast"
        source.match != null -> "YouTube"
        else -> "Audio"
    }
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = .68f)
    if (details) {
        com.app.shadetube.ui.components.SheetMenuRow(com.app.shadetube.R.drawable.ic_info,
            "View song details", { open = true })
    } else {
        val label = facts?.badge ?: return
        Box(modifier.clickable(role = Role.Button, onClickLabel = "Audio information") { open = true },
            contentAlignment = Alignment.Center) {
        val chip = Modifier
        androidx.compose.animation.AnimatedContent(targetState = label, label = "stream quality") { quality ->
        Row(chip
            .padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            WaveMark(ink)
            Spacer(Modifier.width(5.dp))
            Text(quality, color = ink, fontWeight = FontWeight.Medium,
                fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        }
    }
    }
    if (!open) return
    Dialog(onDismissRequest = { open = false }) {
        Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WaveMark(MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(if (details) "Song details" else facts?.badge ?: "Audio information", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider()
                track?.let { song ->
                    InfoLine("Song", song.name)
                    InfoLine("Artist", song.artistLine)
                    if (song.album.name.isNotBlank()) InfoLine("Album", song.album.name)
                    if (song.trackNumber > 0) InfoLine("Track", song.trackNumber.toString())
                    val seconds = song.durationMs / 1000
                    if (seconds > 0) InfoLine("Duration", "%d:%02d".format(seconds / 60, seconds % 60))
                    InfoLine("Explicit", if (song.explicitContent) "Yes" else "No")
                    if (song.id.startsWith("spotify:track:")) InfoLine("Spotify", song.id.substringAfterLast(':'))
                    HorizontalDivider()
                }
                InfoLine("Source", provider)
                if (provider == "YouTube" && source.fallback.isNotEmpty()) InfoLine("Fallback", source.fallback)
                if (source.requestedTier.isNotBlank()) InfoLine("Requested", source.requestedTier.replaceFirstChar { it.uppercase() })
                InfoLine("Codec", facts?.codec ?: "Unknown")
                InfoLine("Bit depth", facts?.bits?.let { "$it-bit" }
                    ?: if (facts?.codec in listOf("AAC", "MP3", "Opus", "Vorbis")) "Not applicable" else "Unknown")
                InfoLine("Sample rate", facts?.rate?.let { "${(it / 1000.0).toString().removeSuffix(".0")} kHz" } ?: "Unknown")
                facts?.channels?.let { InfoLine("Channels", when (it) { 1 -> "Mono"; 2 -> "Stereo"; else -> it.toString() }) }
                facts?.bitrate?.let { InfoLine("Average bitrate", "${it / 1000} kbps") }
                HorizontalDivider()
                Text("These details describe the source stream. Android or Bluetooth may change the audio before it reaches your headphones.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
                TextButton({ open = false }, Modifier.align(Alignment.End)) { Text("Done") }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Text(value, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}
