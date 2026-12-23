package com.app.shadetube.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.core.AudioQuality
import com.app.shadetube.core.AudioSource
import com.app.shadetube.core.Settings
import com.app.shadetube.core.SettingsStore
import com.app.shadetube.playback.AudioAddon
import com.app.shadetube.playback.CurrentSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val green = Color(0xFF30C961)
private val card get() = Color(0xFF1C1C1E)
private val muted = Color(0xFFADADB4)
private val tiers = listOf("auto", "lossless", "high")
private val labels = listOf("Use network setting", "Lossless", "High")

@Composable
private fun Choices(title: String, values: List<String>, selected: Int, dismiss: () -> Unit, choose: (Int) -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        Column(Modifier.clip(RoundedCornerShape(22.dp)).background(card).verticalScroll(rememberScrollState())) {
            Text(title, Modifier.align(Alignment.CenterHorizontally).padding(22.dp), Color.White,
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            (values + "Cancel").forEachIndexed { i, label ->
                HorizontalDivider(color = Color.White.copy(alpha = .12f))
                Row(Modifier.fillMaxWidth().clickable {
                    dismiss()
                    if (i < values.size) choose(i)
                }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), Color.White, fontSize = 16.sp)
                    if (i == selected) Text("✓", color = green, fontSize = 19.sp)
                }
            }
        }
    }
}

@Composable
internal fun NetworkChoices(s: Settings) {
    var mobile by remember { mutableStateOf<Boolean?>(null) }
    SettingsRow("On Wi-Fi", icon = R.drawable.ic_wifi, value = qualityLabel(s.quality), onClick = { mobile = false })
    SettingsRow("On mobile data", icon = R.drawable.ic_speed, value = qualityLabel(s.meteredQuality), onClick = { mobile = true })
    mobile?.let { cell ->
        val options = listOf(AudioQuality.Lossless, AudioQuality.High, AudioQuality.Normal)
        Choices(if (cell) "Mobile data" else "Wi-Fi", listOf("Lossless", "High", "Normal · YouTube only"),
            options.indexOf(if (cell) s.meteredQuality else s.quality), { mobile = null }) { i ->
            SettingsStore.update { if (cell) it.copy(meteredQuality = options[i]) else it.copy(quality = options[i]) }
            AppGraph.player.sourcesChanged()
        }
    }
}

@Composable
internal fun PlaybackSourceButton(source: CurrentSource, badge: String?) {
    val settings by SettingsStore.flow.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    val providers = settings.audioSources.filter { it.enabled }.sortedByDescending { it.isMuzo }
    val active = source.addonName.ifBlank { if (source.match != null) "YouTube" else "Audio" }
    com.app.shadetube.ui.components.SheetMenuRow(com.app.shadetube.R.drawable.ic_equalizer, "Change quality", { menu = true })
    if (menu) {
        val options = providers.flatMap { p -> listOf("Lossless", "High").map { "${p.name} · $it" } } + if (settings.jioSaavn) listOf("JioSaavn · High") else emptyList()
        val title = when {
            source.addonName.isNotBlank() -> "$active · ${source.requestedTier} requested"
            providers.isEmpty() -> "Add a source in Settings → Sources"
            else -> badge ?: "Audio quality"
        }
        Choices(title, options + "YouTube · Normal", -1, { menu = false }) { i ->
            if (i == options.size) AppGraph.player.switchSource(AudioQuality.Normal)
            else if (i == providers.size * 2) AppGraph.player.switchSource(AudioQuality.High, com.app.shadetube.playback.AudioAddon.JIO)
            else AppGraph.player.switchSource(if (i % 2 == 0) AudioQuality.Lossless else AudioQuality.High, providers[i / 2].secret)
        }
    }
}

@Composable
internal fun AddonsSection(vm: SettingsViewModel, contentPadding: PaddingValues) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sources = settings.audioSources
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf<Int?>(null) }
    var quality by remember { mutableStateOf<Int?>(null) }
    var remove by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val health = remember { mutableStateMapOf<String, String>() }

    fun save(list: List<AudioSource>) {
        SettingsStore.update { it.copy(audioSources = list) }
        AppGraph.player.sourcesChanged()
    }
    fun replace(i: Int, source: AudioSource) = save(sources.toMutableList().apply { set(i, source) })
    fun move(i: Int, to: Int) {
        if (to in sources.indices && i != to) save(sources.toMutableList().apply { add(to, removeAt(i)) })
    }
    fun test(source: AudioSource) {
        scope.launch {
            val start = android.os.SystemClock.elapsedRealtime()
            health[source.secret] = "Checking…"
            try {
                AudioAddon.test(source.secret)
                health[source.secret] = "Search OK · ${android.os.SystemClock.elapsedRealtime() - start} ms"
            } catch (e: CancellationException) { throw e }
            catch (_: AudioAddon.AccessRequired) { health[source.secret] = "Access pass required" }
            catch (e: AudioAddon.SourceFailure) { health[source.secret] = e.summary }
            catch (_: Exception) { health[source.secret] = "Check link or manifest" }
        }
    }

    SettingsScaffold("Sources", contentPadding) {
        item {
            SettingsGroupHeader("Sources, tried in this order")
            if (message.isNotEmpty()) Text(message, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Column(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(card)) {
                sources.forEachIndexed { i, source ->
                    Row(Modifier.fillMaxWidth().height(120.dp).clickable(enabled = !busy) { menu = i }
                        .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = muted, modifier = Modifier.width(22.dp))
                        Icon(painterResource(R.drawable.ic_link), null, Modifier.size(20.dp), tint = Color.White)
                        Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                            Text(source.name, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(labels.getOrNull(tiers.indexOf(source.tier)).orEmpty() + "  ›",
                                Modifier.clickable(enabled = !busy) { quality = i }.padding(vertical = 7.dp),
                                color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(health[source.secret] ?: if (source.version.isBlank()) "Manage source" else "v${source.version} · Manage",
                                color = muted, fontSize = 12.sp, maxLines = 1)
                        }
                        Switch(source.enabled, { replace(i, source.copy(enabled = it)) }, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = green, checkedThumbColor = Color.White))
                        var drag by remember(source.secret) { mutableFloatStateOf(0f) }
                        Text("≡", color = if (drag == 0f) muted else green, fontSize = 26.sp,
                            modifier = Modifier.pointerInput(sources, busy) {
                                if (!busy) detectVerticalDragGestures(
                                    onDragStart = { drag = 0f }, onDragCancel = { drag = 0f },
                                    onDragEnd = {
                                        move(i, (i + (drag / 120.dp.toPx()).roundToInt()).coerceIn(sources.indices))
                                        drag = 0f
                                    }
                                ) { change, delta -> change.consume(); drag += delta }
                            }.padding(horizontal = 12.dp, vertical = 18.dp))
                    }
                    HorizontalDivider(Modifier.padding(start = 54.dp), color = Color.White.copy(alpha = .1f))
                }
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${sources.size + 1}", color = muted, modifier = Modifier.width(24.dp))
                    Column(Modifier.weight(1f).padding(10.dp)) {
                        Text("JioSaavn · High", color = Color.White, fontSize = 17.sp)
                        Text("Spotify songs · searches via saavn.sumit.co", color = muted, fontSize = 12.sp)
                    }
                    Switch(settings.jioSaavn, { value ->
                        SettingsStore.update { it.copy(jioSaavn = value) }
                        AppGraph.player.sourcesChanged()
                    }, colors = SwitchDefaults.colors(checkedTrackColor = green, checkedThumbColor = Color.White))
                }
                HorizontalDivider(color = Color.White.copy(alpha = .1f))
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${sources.size + 2}", color = muted, modifier = Modifier.width(24.dp))
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp), tint = Color.White)
                    Column(Modifier.weight(1f).padding(10.dp)) {
                        Text("YouTube", color = Color.White, fontSize = 17.sp)
                        Text("Fallback", color = muted)
                    }
                    Text("Always on", color = muted, fontSize = 13.sp)
                }
                HorizontalDivider(color = Color.White.copy(alpha = .1f))
                Text("＋    Add an addon", Modifier.fillMaxWidth().clickable(enabled = !busy) { edit = -1 }.padding(20.dp),
                    color = Color.White, fontSize = 17.sp)
            }
            Text("Drag ≡ to reorder. Tap a name to test or edit. Normal uses YouTube only. Quality is a request and depends on availability.",
                Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            SettingsGroupHeader("Audio quality")
            NetworkChoices(settings)
        }
    }
    menu?.let { i ->
        val p = sources[i]
        Choices(p.name, listOf("Audio quality", "Test search", "Move up", "Move down", "Edit URL", "Remove"), -1, { menu = null }) {
            when (it) {
                0 -> quality = i
                1 -> test(p)
                2 -> move(i, i - 1)
                3 -> move(i, i + 1)
                4 -> edit = i
                5 -> remove = i
            }
        }
    }
    remove?.let { i ->
        Choices("Remove ${sources[i].name}?", listOf("Remove"), -1, { remove = null }) {
            save(sources.filterIndexed { index, _ -> index != i })
        }
    }
    quality?.let { i ->
        Choices("Audio quality", labels, tiers.indexOf(sources[i].tier), { quality = null }) {
            replace(i, sources[i].copy(tier = tiers[it]))
        }
    }
    edit?.let { index ->
        var input by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { edit = null }, title = { Text(if (index < 0) "Add an addon" else "Replace source URL") },
            text = {
                Column {
                    Text("Use a trusted HTTPS source. It receives song titles and artist names.")
                    OutlinedTextField(input, { if (it.length <= 4096) input = it }, singleLine = true,
                        label = { Text("Manifest URL") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation())
                }
            },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = input.isNotBlank(), onClick = {
                    val value = input.trim()
                    edit = null
                    busy = true
                    message = "Checking manifest…"
                    scope.launch {
                        try {
                            val source = AudioAddon.add(value)
                            if (index < 0) save(if (source.isMuzo) listOf(source) + sources else sources + source)
                            else replace(index, source.copy(enabled = sources[index].enabled, tier = sources[index].tier))
                            message = ""
                            test(source)
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { message = "Could not validate this source. Check the URL and try again." }
                        finally { busy = false }
                    }
                }) { Text("Save") }
            })
    }
}
