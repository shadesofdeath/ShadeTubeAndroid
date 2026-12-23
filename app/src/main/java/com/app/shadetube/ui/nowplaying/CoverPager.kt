package com.app.shadetube.ui.nowplaying

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.ArtworkKind
import com.app.shadetube.ui.components.coverGlow
import com.app.shadetube.ui.components.coverShadow
import com.app.shadetube.ui.theme.ShadeMotion
import com.app.shadetube.ui.theme.ShadeRadius
import com.app.shadetube.ui.theme.ShadeTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** One cover of [CoverPager]; [slot] = its place in the play order, [smallUrl] = shown while [url] loads. */
internal data class CoverPage(val slot: Int, val url: String?, val smallUrl: String?, val kind: ArtworkKind)

internal data class CoverPages(val previous: CoverPage?, val current: CoverPage, val next: CoverPage?)

/** The mini player's cover. */
internal val MINI_COVER = 48.dp

/** Part of the width a cover must be dragged to change the song; a quicker flick does it too. */
private const val SWIPE_THRESHOLD = 0.25f

/**
 * Where a released cover goes: 1 = next, -1 = previous, 0 = back. [offset] < 0 = dragged to the left. A flick back
 * towards the middle ([flick] = velocity that counts as one) cancels.
 */
internal fun swipeTarget(offset: Float, width: Float, velocity: Float, flick: Float, hasPrevious: Boolean, hasNext: Boolean): Int {
    val dir = if (offset < 0f) 1 else if (offset > 0f) -1 else return 0
    if (if (dir == 1) !hasNext else !hasPrevious) return 0
    val outward = -velocity * dir
    return if (outward > flick || (outward > -flick && abs(offset) > width * SWIPE_THRESHOLD)) dir else 0
}

/**
 * The big cover. Drag it sideways for the next / previous song: it follows the finger with the neighbour beside it
 * (reduce motion: they fade into each other instead). [coverModifier] (the element shared with the mini player) is only
 * on the current cover. TalkBack users have the previous / next buttons.
 */
@Composable
internal fun CoverPager(
    pages: CoverPages,
    decodePx: Int,
    coverModifier: Modifier,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
    maxCover: Dp = Dp.Unspecified,
    clipNeighbours: Boolean = false,
) {
    val reduce = ShadeTheme.reduceMotion
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(pages)
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)
    // What is drawn. After a swipe it changes together with the offset, or the old cover would flash for a frame.
    var shown by remember { mutableStateOf(pages) }
    var offset by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf(false) }
    LaunchedEffect(pages) { if (!settling) shown = pages }

    val release = ShadeMotion.orReduced(ShadeMotion.dragRelease<Float>())
    val leave = ShadeMotion.orReduced(ShadeMotion.standardTween<Float>())
    val smallPx = with(LocalDensity.current) { MINI_COVER.roundToPx() }
    val flick = with(LocalDensity.current) { 800.dp.toPx() }
    BoxWithConstraints(modifier.then(if (clipNeighbours && offset != 0f) Modifier.clipToBounds() else Modifier), contentAlignment = Alignment.Center) {
        // At least the whole width, so that a small cover's neighbours start outside too.
        val distance = constraints.maxWidth + with(LocalDensity.current) { 24.dp.toPx() }
        Box(
            Modifier
                .sizeIn(maxWidth = maxCover, maxHeight = maxCover)
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .coverGlow(spread = 1.25f)
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = !settling && (pages.next != null || pages.previous != null),
                    state = rememberDraggableState { d ->
                        val min = if (shown.next != null) -distance else 0f
                        val max = if (shown.previous != null) distance else 0f
                        offset = (offset + d).coerceIn(min, max)
                    },
                    onDragStopped = { velocity ->
                        val target = swipeTarget(offset, distance, velocity, flick, shown.previous != null, shown.next != null)
                        settling = true
                        // Not in the gesture's own scope: `settling` switches the gesture off, which would cancel it.
                        scope.launch {
                            try {
                                if (target == 0) {
                                    animate(offset, 0f, animationSpec = release) { v, _ -> offset = v }
                                } else {
                                    // First of all: closing the player now must not lose the swipe.
                                    val before = latest.current.slot
                                    if (target == 1) next() else previous()
                                    animate(offset, -target * distance, animationSpec = leave) { v, _ -> offset = v }
                                    withTimeoutOrNull(600) { snapshotFlow { latest.current.slot }.first { it != before } }
                                }
                            } finally {
                                shown = latest
                                offset = 0f
                                settling = false
                            }
                        }
                    },
                ),
        ) {
            for ((side, page) in listOf(-1 to shown.previous, 0 to shown.current, 1 to shown.next)) {
                if (page == null) continue
                // Keyed by slot: a neighbour that becomes current keeps its loaded picture. The same slot can be on
                // both sides (two songs), so the side is part of a neighbour's key then.
                key(page.slot, side == 1 && page.slot == shown.previous?.slot) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val progress = (abs(offset) / distance).coerceIn(0f, 1f)
                                val incoming = side != 0 && offset * side < 0f
                                alpha = when {
                                    side != 0 -> if (!incoming) 0f else if (reduce) progress else 1f
                                    else -> if (reduce) 1f - progress else 1f
                                }
                                translationX = if (reduce) 0f else offset + side * distance
                            }
                            .coverShadow(30.dp, ShadeRadius.coverLarge),
                    ) {
                        Box((if (side == 0) coverModifier else Modifier).fillMaxSize()) {
                            val small = page.smallUrl.takeIf { it != page.url }
                            if (small != null) {
                                // The size of the mini player's cover, so it comes from memory.
                                Artwork(small, Modifier.fillMaxSize(), kind = page.kind, shape = ShadeRadius.coverLarge, decodePx = smallPx)
                            }
                            Artwork(
                                page.url,
                                Modifier.fillMaxSize(),
                                kind = page.kind,
                                shape = ShadeRadius.coverLarge,
                                decodePx = decodePx, // it grows from the mini player's 48dp cover
                                showPlaceholder = small == null,
                            )
                        }
                    }
                }
            }
        }
    }
}
