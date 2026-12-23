package com.app.shadetube.ui.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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

/** Top bar 48: chevron-down 48 · centered overline 12 + 13/600 context name · more 48. */
@Composable
internal fun NowPlayingTopBar(overline: String, name: String, onCollapse: () -> Unit, onMore: (() -> Unit)?, modifier: Modifier = Modifier) {
    val x = ShadeTheme.extras
    Row(modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ShadeIconButton(R.drawable.ic_chevron_down, stringResource(R.string.player_collapse_cd), onCollapse, tint = x.text1, size = 48.dp)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                overline,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, letterSpacing = 0.sp),
                color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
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
    live: Boolean,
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
        ToggleIcon(shuffleIcon, shuffleCd, if (shuffle == SmartShuffle.Mode.Off) off else on, shuffle != SmartShuffle.Mode.Off, !live, onShuffle)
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
            repeatState, repeat != RepeatMode.Off, !live, onRepeat,
        )
    }
}

@Composable
private fun ToggleIcon(@DrawableRes icon: Int, cd: String, state: String, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val accent = ShadeTheme.accent
    val x = ShadeTheme.extras
    Box(contentAlignment = Alignment.Center) {
        ShadeIconButton(
            icon, cd, onClick,
            modifier = Modifier.semantics { stateDescription = state },
            tint = when { !enabled -> x.text3; active -> accent.accent; else -> x.text2 },
            size = 48.dp, enabled = enabled,
        )
        // Active dot under the icon: the colour alone does not tell on/off apart when the accent is the neutral
        // fallback (a grey cover) or for colour-blind users.
        if (active && enabled) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(4.dp).clip(CircleShape)
                    .background(accent.accent),
            )
        }
    }
}

/** Secondary tool: a 48dp icon; [value] ("1.5×", "20 min") beside it while active. A dot marks an active one without value. */
@Composable
internal fun ToolButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    active: Boolean = false,
    value: String? = null,
    state: String? = value,
    onClick: () -> Unit,
) {
    val accent = ShadeTheme.accent
    val x = ShadeTheme.extras
    val color = if (active) accent.accent else x.text2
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
            ShadeIcon(icon, null, tint = color, size = 22.dp)
            if (active && value == null) {
                Box(Modifier.align(Alignment.BottomCenter).offset(y = 8.dp).size(4.dp).clip(CircleShape).background(accent.accent))
            }
        }
        if (value != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                value, Modifier.widthIn(max = 64.dp).clearAndSetSemantics { },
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
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShadeIcon(if (headphones) R.drawable.ic_headphones else R.drawable.ic_speaker, null, tint = x.text2, size = 22.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            name, Modifier.clearAndSetSemantics { },
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The audio source between the seek bar's times: a 28dp pill in a 48dp touch target. Amber when the match is doubtful;
 * [onClick] null = information only (files, podcasts).
 */
@Composable
internal fun SourceChip(text: String, doubtful: Boolean, onClick: (() -> Unit)?) {
    val x = ShadeTheme.extras
    val color = if (doubtful) x.warning else x.text2
    val label = stringResource(R.string.source_title)
    Box(
        Modifier
            .padding(horizontal = 8.dp)
            .then(
                if (onClick == null) Modifier
                else Modifier
                    .wrapContentHeight(unbounded = true)
                    .height(48.dp)
                    .clip(PillShape)
                    .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .heightIn(min = 28.dp)
                .clip(PillShape)
                .background(x.surface2)
                .then(if (doubtful) Modifier.border(1.dp, x.warning.copy(alpha = 0.5f), PillShape) else Modifier)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (doubtful) {
                ShadeIcon(R.drawable.ic_swap_source, null, tint = color, size = 14.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text, Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (onClick != null && !doubtful) {
                Spacer(Modifier.width(4.dp))
                ShadeIcon(R.drawable.ic_chevron_right, null, tint = color, size = 14.dp)
            }
        }
    }
}
