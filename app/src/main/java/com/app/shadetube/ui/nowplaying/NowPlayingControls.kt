package com.app.shadetube.ui.nowplaying

import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.Dp
import com.app.shadetube.ui.theme.ShadeMotion
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.app.shadetube.ui.theme.PillShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.shadetube.R
import com.app.shadetube.core.RepeatMode
import com.app.shadetube.playback.features.SmartShuffle
import com.app.shadetube.ui.components.PlayPauseButton
import com.app.shadetube.ui.components.ShadeIcon
import com.app.shadetube.ui.components.ShadeIconButton
import com.app.shadetube.ui.theme.ShadeMono
import com.app.shadetube.ui.theme.ShadeTheme

/**
 * Top bar 48: chevron-down 48 · centered overline 12 + 13/600 context name · more 48. Large text has no room for both
 * lines: the name stays.
 */
@Composable
internal fun NowPlayingTopBar(overline: String, name: String, onCollapse: () -> Unit, onMore: (() -> Unit)?, modifier: Modifier = Modifier) {
    val x = ShadeTheme.extras
    // Drawn over the player, so TalkBack would read it after the controls.
    val first = Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }
    Row(modifier.then(first).fillMaxWidth().height(48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ShadeIconButton(R.drawable.ic_chevron_down, stringResource(R.string.player_collapse_cd), onCollapse, tint = x.text1, size = 48.dp)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (name.isEmpty() || (overline != name && LocalDensity.current.fontScale <= 1.15f)) {
                Text(
                    overline,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, letterSpacing = 0.sp),
                    color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (name.isNotEmpty()) {
                Text(
                    name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp), color = x.text1,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
            }
        }
        if (onMore != null) {
            ShadeIconButton(R.drawable.ic_more_vertical, stringResource(R.string.common_more_cd), onMore, tint = x.text1, size = 48.dp)
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

/**
 * Transport (REDLINES y=586): shuffle(-smart) 48 · prev 56 (icon 30) · play 76 accent pill (icon 34) · next 56 · repeat
 * 48, space-between with 24 side padding.
 */
@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    shuffle: SmartShuffle.Mode,
    repeat: RepeatMode,
    onShuffle: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val x = ShadeTheme.extras
    val on = stringResource(R.string.np_state_on)
    val off = stringResource(R.string.np_state_off)
    Row(
        modifier.fillMaxWidth().height(76.dp).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shuffleIcon = if (shuffle == SmartShuffle.Mode.Smart) R.drawable.ic_shuffle_smart else R.drawable.ic_shuffle
        val shuffleCd = stringResource(if (shuffle == SmartShuffle.Mode.Smart) R.string.player_shuffle_smart_cd else R.string.player_shuffle_cd)
        ToggleIcon(shuffleIcon, shuffleCd, if (shuffle == SmartShuffle.Mode.Off) off else on, shuffle != SmartShuffle.Mode.Off, onShuffle)
        ShadeIconButton(R.drawable.ic_prev, stringResource(R.string.player_prev_cd), onPrev, tint = x.text1, size = 56.dp, iconSize = 30.dp)
        PlayPauseButton(isPlaying, onPlayPause, size = 76, iconSize = 34, filled = true)
        ShadeIconButton(R.drawable.ic_next, stringResource(R.string.player_next_cd), onNext, tint = x.text1, size = 56.dp, iconSize = 30.dp)
        val repeatIcon = if (repeat == RepeatMode.One) R.drawable.ic_repeat_one else R.drawable.ic_repeat
        val repeatState = when (repeat) {
            RepeatMode.Off -> off
            RepeatMode.All -> stringResource(R.string.np_repeat_all)
            RepeatMode.One -> stringResource(R.string.np_repeat_one)
        }
        ToggleIcon(
            repeatIcon, stringResource(if (repeat == RepeatMode.One) R.string.player_repeat_one_cd else R.string.player_repeat_cd),
            repeatState, repeat != RepeatMode.Off, onRepeat,
        )
    }
}

/** Podcast: previous 48 · back 15 s 56 · play · forward 30 s 56 · next 48. */
@Composable
internal fun EpisodeTransportRow(
    isPlaying: Boolean,
    onPrev: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val x = ShadeTheme.extras
    Row(
        modifier.fillMaxWidth().height(76.dp).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShadeIconButton(R.drawable.ic_prev, stringResource(R.string.player_prev_cd), onPrev, tint = x.text2, size = 48.dp)
        ShadeIconButton(R.drawable.ic_back_15, stringResource(R.string.np_back_15), { onSeekBy(-15_000) }, tint = x.text1, size = 56.dp, iconSize = 34.dp)
        PlayPauseButton(isPlaying, onPlayPause, size = 76, iconSize = 34, filled = true)
        ShadeIconButton(R.drawable.ic_forward_30, stringResource(R.string.np_forward_30), { onSeekBy(30_000) }, tint = x.text1, size = 56.dp, iconSize = 34.dp)
        ShadeIconButton(R.drawable.ic_next, stringResource(R.string.player_next_cd), onNext, tint = x.text2, size = 48.dp)
    }
}

/** Radio: previous · play · next station; a live stream has no order to shuffle and nothing to repeat. */
@Composable
internal fun StationTransportRow(isPlaying: Boolean, onPrev: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    val x = ShadeTheme.extras
    Row(
        modifier.fillMaxWidth().height(76.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShadeIconButton(R.drawable.ic_prev, stringResource(R.string.player_prev_cd), onPrev, tint = x.text1, size = 56.dp, iconSize = 30.dp)
        PlayPauseButton(isPlaying, onPlayPause, size = 76, iconSize = 34, filled = true)
        ShadeIconButton(R.drawable.ic_next, stringResource(R.string.player_next_cd), onNext, tint = x.text1, size = 56.dp, iconSize = 30.dp)
    }
}

@Composable
private fun ToggleIcon(@DrawableRes icon: Int, cd: String, state: String, active: Boolean, onClick: () -> Unit) {
    val accent = ShadeTheme.accent
    val x = ShadeTheme.extras
    Box(contentAlignment = Alignment.Center) {
        ShadeIconButton(
            icon, cd, onClick,
            modifier = Modifier.semantics { stateDescription = state },
            tint = if (active) accent.accent else x.text2,
            size = 48.dp,
        )
        // Active dot under the icon: the colour alone does not tell on/off apart when the accent is the neutral
        // fallback (a grey cover) or for colour-blind users.
        if (active) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(4.dp).clip(CircleShape)
                    .background(accent.accent),
            )
        }
    }
}

/** One rounded background (40dp, inside the 48dp touch height) behind the source / speed / sleep / info tools. */
@Composable
private fun ToolGroup(content: @Composable RowScope.() -> Unit) {
    val color = ShadeTheme.extras.surface2
    Row(
        Modifier
            .drawBehind {
                val inset = 4.dp.toPx()
                val h = size.height - 2 * inset
                drawRoundRect(color, Offset(0f, inset), Size(size.width, h), CornerRadius(h / 2))
            }
            .padding(horizontal = 4.dp)
            .horizontalScroll(rememberScrollState()), // small phones with both values showing, large text
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** The left part of the tools row: [closed] (the audio output), or the tools side by side while the menu is [open]. */
@Composable
internal fun ExpandingTools(
    open: Boolean,
    closed: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tools: @Composable RowScope.() -> Unit,
) {
    val reduce = ShadeTheme.reduceMotion
    AnimatedContent(
        open,
        modifier,
        transitionSpec = {
            val time = if (reduce) ShadeMotion.SHORT else ShadeMotion.STANDARD
            val enter = fadeIn(tween(time))
            // the tools come out of the menu button on the right
            (if (targetState && !reduce) enter + slideInHorizontally(ShadeMotion.standardTween()) { it / 4 } else enter) togetherWith
                fadeOut(tween(ShadeMotion.SHORT))
        },
        label = "tools",
    ) { isOpen ->
        Box(Modifier.fillMaxWidth(), contentAlignment = if (isOpen) Alignment.CenterEnd else Alignment.CenterStart) {
            if (isOpen) ToolGroup(tools) else closed()
        }
    }
}

/**
 * Secondary tool: a 48dp icon; [value] ("1.5×", "20 min") beside it while active. A dot marks an active one without
 * value. [warning]: amber with a dot at the top (doubtful source).
 */
@Composable
internal fun ToolButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    active: Boolean = false,
    value: String? = null,
    state: String? = value,
    warning: Boolean = false,
    tint: Color = ShadeTheme.extras.text2,
    iconSize: Dp = 20.dp,
    onClick: () -> Unit,
) {
    val accent = ShadeTheme.accent
    val color = when { warning -> ShadeTheme.extras.warning; active -> accent.accent; else -> tint }
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(PillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                if (state != null) stateDescription = state
            }
            .padding(horizontal = if (value != null) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ShadeIcon(icon, null, tint = color, size = iconSize)
            if (warning) {
                Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(7.dp).clip(CircleShape).background(color))
            }
            if (active && value == null) {
                Box(Modifier.align(Alignment.BottomCenter).offset(y = 8.dp).size(4.dp).clip(CircleShape).background(accent.accent))
            }
        }
        if (value != null) {
            Spacer(Modifier.width(5.dp))
            Text(
                value, Modifier.widthIn(max = with(LocalDensity.current) { 12.sp.toDp() } * 4.6f).clearAndSetSemantics { },
                style = ShadeMono.medium.copy(fontSize = 12.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Where the sound comes out, by name ("This phone", "Galaxy Buds"); opens the system's output switcher. */
@Composable
internal fun OutputButton(name: String, headphones: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val x = ShadeTheme.extras
    val cd = stringResource(R.string.player_output)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(PillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = cd
                stateDescription = name
            }
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShadeIcon(if (headphones) R.drawable.ic_headphones else R.drawable.ic_speaker, null, tint = x.text2, size = 18.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            name, Modifier.clearAndSetSemantics { },
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
