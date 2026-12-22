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
    Canvas(Modifier.size(20.dp, 15.dp)) {
        val bars = floatArrayOf(.16f, .44f, .8f, .34f, .62f, .94f, .5f, .22f)
        bars.forEachIndexed { i, fraction ->
            val x = (i + .5f) * size.width / bars.size
            val half = fraction * (size.height - 2.dp.toPx()) / 2
            drawLine(ink, Offset(x, center.y - half), Offset(x, center.y + half),
                strokeWidth = 1.45.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun AudioInfoButton(facts: StreamFacts?, source: CurrentSource, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val provider = when {
        source.addonName.isNotBlank() -> source.addonName
        source.local -> "Local file"
        source.live -> "Radio"
        source.direct -> "Podcast"
        source.match != null -> "YouTube"
        else -> "Audio"
    }
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
    Box(modifier.height(48.dp).clickable(role = Role.Button, onClickLabel = "Audio information") { open = true },
        contentAlignment = Alignment.Center) {
        val label = when (facts?.codec) {
            "Opus", "AAC" -> "High"
            else -> facts?.badge ?: facts?.codec ?: "Info"
        }
        val chip = Modifier.clip(RoundedCornerShape(7.dp)).background(ink.copy(alpha = .13f))
        Row(verticalAlignment = Alignment.CenterVertically) {
        Row(chip
            .padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            WaveMark(ink)
            Spacer(Modifier.width(5.dp))
            Text(label, color = ink, fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (facts != null && label != facts.codec) {
            Spacer(Modifier.width(6.dp))
            Text(facts.codec, chip.padding(horizontal = 8.dp, vertical = 5.dp), color = ink,
                fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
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
                    Text(facts?.badge ?: "Audio information", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider()
                InfoLine("Source", provider)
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
