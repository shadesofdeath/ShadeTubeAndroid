package com.app.shadetube.ui.nowplaying

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.unit.Dp
import com.app.shadetube.ui.components.LocalWindowLayout
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.app.shadetube.ui.theme.CoverBackdrop
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.app.shadetube.AppGraph
import com.app.shadetube.R
import com.app.shadetube.catalog.Track
import com.app.shadetube.playback.Status
import com.app.shadetube.ui.components.Artwork
import com.app.shadetube.ui.components.ArtworkKind
import com.app.shadetube.ui.components.LikeButton
import com.app.shadetube.ui.components.LinearProgress
import com.app.shadetube.ui.components.LiveBadge
import com.app.shadetube.ui.components.PlayPauseButton
import com.app.shadetube.ui.components.SeekBar
import com.app.shadetube.ui.components.SegmentedPill
import com.app.shadetube.ui.components.ShadeIconButton
import com.app.shadetube.ui.components.SheetDragHandle
import com.app.shadetube.ui.components.urlFor
import com.app.shadetube.ui.nav.LocalNavigator
import com.app.shadetube.ui.nav.NowPlayingPanel
import com.app.shadetube.ui.nav.Screen
import com.app.shadetube.ui.nav.TrackMenuContext
import com.app.shadetube.ui.sheets.SheetMessages
import com.app.shadetube.ui.sheets.TrackLinks
import com.app.shadetube.ui.sheets.sheetScope
import com.app.shadetube.localfiles.LocalShare
import kotlinx.coroutines.launch
import com.app.shadetube.ui.theme.ShadeMotion
import com.app.shadetube.ui.theme.ShadeRadius
import com.app.shadetube.ui.theme.ShadeTextStyles
import com.app.shadetube.ui.theme.ShadeTheme
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/**
 * Şimdi Çalıyor (hi-fi part1/part2, REDLINES): full screen over the shell, the cover shared with the mini player
 * ([coverModifier]). Blurred-cover backdrop with the accent glow, context top bar, 348 cover (fits the height), title /
 * artist / like, seek bar with the buffered band (live: "Canlı" + the station's current song), transport, output /
 * a menu with source, speed, sleep, info / share (episodes: notes), and the Sıradaki · Şarkı sözleri · İlgili
 * pill that pulls up the panel sheet (the cover then moves into a compact header). Predictive back slides it down.
 */
@Composable
fun NowPlayingScreen(panel: NowPlayingPanel, panelRequest: Int, onClose: () -> Unit, coverModifier: Modifier = Modifier) {
    val player = AppGraph.player
    val track by player.current.collectAsStateWithLifecycle()
    val t = track ?: return
    val vm: NowPlayingViewModel = viewModel()
    val lyricsVm: LyricsViewModel = viewModel()
    val x = ShadeTheme.extras
    val reduce = ShadeTheme.reduceMotion
    val reduceNow by rememberUpdatedState(reduce)
    val scope = rememberCoroutineScope()
    val sheet = remember {
        PanelSheetState(scope) { if (reduceNow) tween(ShadeMotion.SHORT) else ShadeMotion.emphasizedTween(ShadeMotion.MEDIUM) }
    }
    // Tablets / unfolded foldables: two columns with the panel tabs always showing (SCREENS #26).
    val twoPane = LocalWindowLayout.current.twoPaneNowPlaying
    // Phones open the panel from the "next song" bar, so the queue comes first; the always open one starts with lyrics.
    var tab by rememberSaveable { mutableIntStateOf(if (twoPane) 1 else 0) }
    var karaoke by rememberSaveable { mutableStateOf(false) }
    val live by player.isLiveFlow.collectAsStateWithLifecycle()
    val kind = itemKindOf(t, live)
    val bigPx = with(LocalDensity.current) { (if (twoPane) 480.dp else 348.dp).roundToPx() }
    val bigUrl = remember(t.album.images, bigPx) { t.album.images.urlFor(bigPx) }

    LaunchedEffect(panelRequest) {
        when (panel) {
            NowPlayingPanel.None -> {}
            NowPlayingPanel.Queue -> { tab = 0; if (!twoPane) sheet.expand() }
            NowPlayingPanel.Lyrics -> { tab = 1; if (!twoPane) sheet.expand() }
            NowPlayingPanel.Related -> { tab = 2; if (!twoPane) sheet.expand() }
            NowPlayingPanel.Karaoke -> karaoke = true
        }
    }
    LaunchedEffect(twoPane) { if (twoPane && sheet.isExpanded) sheet.collapse() }

    // Back: karaoke (its own handler) > panel > Now Playing (predictive: it slides down towards the mini player).
    var backProgress by remember { mutableFloatStateOf(0f) }
    BackHandler(enabled = sheet.isExpanded && !karaoke) { sheet.collapse() }
    PredictiveBackHandler(enabled = !sheet.isExpanded && !karaoke) { events ->
        try {
            events.collect { backProgress = it.progress }
            onClose()
        } catch (e: CancellationException) {
            backProgress = 0f
            throw e
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = backProgress
                if (p > 0f) {
                    translationY = p * size.height * 0.12f
                    scaleX = 1f - 0.08f * p
                    scaleY = 1f - 0.08f * p
                    shape = RoundedCornerShape((28 * p).dp)
                    clip = true
                }
            }
            .background(x.surface0)
            .pointerInput(Unit) { detectTapGestures { } }, // the shell underneath must not get touches
    ) {
        val density = LocalDensity.current
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (twoPane) {
            TwoPaneNowPlaying(
                t, kind, vm, lyricsVm, bigUrl, bigPx, coverModifier, tab, onTab = { tab = it }, onClose = onClose,
                onKaraoke = { karaoke = true }, statusTop = statusTop, navBottom = navBottom,
            )
            AnimatedVisibility(karaoke, enter = fadeIn(tween(ShadeMotion.STANDARD)), exit = fadeOut(tween(ShadeMotion.STANDARD))) {
                KaraokeScreen(lyricsVm, t, bigUrl, onClose = { karaoke = false })
            }
            return@BoxWithConstraints
        }
        val barHeight = nextUpBarHeight()
        val collapsedVisible = PANEL_HANDLE + barHeight + 4.dp + navBottom
        val expandedTop = statusTop + 48.dp + 72.dp
        val height = maxHeight
        val collapsedTopPx = with(density) { (height - collapsedVisible).toPx() }
        val expandedTopPx = with(density) { expandedTop.toPx() }
        sheet.rangePx = (collapsedTopPx - expandedTopPx).coerceAtLeast(1f)
        val f = sheet.fraction

        NowPlayingBackdrop(bigUrl)

        if (f > 0.02f) {
            FullPlayer(
                t, kind, vm, bigPx, coverModifier, landscape = maxWidth > maxHeight,
                modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = statusTop + 48.dp, bottom = collapsedVisible)
                    .graphicsLayer { alpha = f; translationY = -(1f - f) * 48.dp.toPx() },
            )
        }
        if (f < 0.98f) {
            CompactHeader(
                t, kind, onClick = { sheet.collapse() },
                modifier = Modifier.padding(top = statusTop + 48.dp).graphicsLayer { alpha = 1f - f },
            )
        }

        val res = LocalContext.current.resources
        val ctx by player.queue.collectAsStateWithLifecycle()
        val (overline, ctxName) = remember(ctx.context, kind) { NowPlayingTexts.context(res, ctx.context, kind) }
        val nav = LocalNavigator.current
        NowPlayingTopBar(
            overline, ctxName,
            onCollapse = { if (sheet.isExpanded) sheet.collapse() else onClose() },
            onMore = { nav.showTrackMenu(listOf(t), TrackMenuContext(queueIndex = ctx.currentOrderIndex)) },
            modifier = Modifier.padding(top = statusTop),
        )

        // ---- the panel sheet
        val sheetTop = lerp(expandedTopPx, collapsedTopPx, f)
        Column(
            Modifier
                .fillMaxWidth()
                .height(height - expandedTop)
                .offset { IntOffset(0, sheetTop.roundToInt()) }
                .clip(ShadeRadius.sheet)
                .background(x.surface1),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { sheet.dragBy(it) },
                        onDragStopped = { v -> sheet.settle(v) },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SheetDragHandle()
                Spacer(Modifier.height(4.dp))
                // closed: what plays next + Lyrics; the tabs fade in while the panel opens
                Box(Modifier.fillMaxWidth().height(barHeight), contentAlignment = Alignment.Center) {
                    if (f > 0.5f) {
                        val lyrics by lyricsVm.state.collectAsStateWithLifecycle()
                        NextUpBar(
                            ctx, lyricsButton(kind, lyrics),
                            onQueue = { tab = 0; sheet.expand() },
                            onLyrics = { tab = 1; sheet.expand() },
                            modifier = Modifier.graphicsLayer { alpha = 2f * f - 1f },
                        )
                    } else {
                        SegmentedPill(
                            options = listOf(
                                stringResource(R.string.player_tab_queue),
                                stringResource(R.string.player_tab_lyrics),
                                stringResource(R.string.player_tab_related),
                            ),
                            selectedIndex = tab,
                            onSelect = { i ->
                                if (i == tab && sheet.isExpanded) sheet.collapse() else { tab = i; sheet.expand() }
                            },
                            modifier = Modifier.padding(horizontal = 20.dp).graphicsLayer { alpha = 1f - 2f * f },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (f < 0.995f) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val bottomPad = navBottom + 12.dp
                    when (tab) {
                        0 -> QueuePanel(sheet.nestedScroll, bottomPad)
                        1 -> LyricsPanel(lyricsVm, sheet.nestedScroll, bottomPad, onKaraoke = { karaoke = true })
                        else -> RelatedPanel(sheet.nestedScroll, bottomPad, onClose)
                    }
                }
            }
        }

        AnimatedVisibility(karaoke, enter = fadeIn(tween(ShadeMotion.STANDARD)), exit = fadeOut(tween(ShadeMotion.STANDARD))) {
            KaraokeScreen(lyricsVm, t, bigUrl, onClose = { karaoke = false })
        }
    }
}

/**
 * Expanded windows (SCREENS #26): the top bar across, then two columns — left 45 %: the cover (at most 480) with the
 * controls under it; right 55 %: the Sıradaki · Sözler · İlgili tabs, always open (no pull-up sheet).
 */
@Composable
private fun TwoPaneNowPlaying(
    t: Track,
    kind: ItemKind,
    vm: NowPlayingViewModel,
    lyricsVm: LyricsViewModel,
    bigUrl: String?,
    bigPx: Int,
    coverModifier: Modifier,
    tab: Int,
    onTab: (Int) -> Unit,
    onClose: () -> Unit,
    onKaraoke: () -> Unit,
    statusTop: Dp,
    navBottom: Dp,
) {
    val x = ShadeTheme.extras
    val player = AppGraph.player
    val nav = LocalNavigator.current
    val res = LocalContext.current.resources
    val ctx by player.queue.collectAsStateWithLifecycle()
    val (overline, ctxName) = remember(ctx.context, kind) { NowPlayingTexts.context(res, ctx.context, kind) }
    val noNested = remember { object : NestedScrollConnection {} }
    NowPlayingBackdrop(bigUrl)
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)),
    ) {
        NowPlayingTopBar(
            overline, ctxName,
            onCollapse = onClose,
            onMore = { nav.showTrackMenu(listOf(t), TrackMenuContext(queueIndex = ctx.currentOrderIndex)) },
            modifier = Modifier.padding(top = statusTop, start = 12.dp, end = 12.dp),
        )
        Row(Modifier.weight(1f).fillMaxWidth().padding(bottom = navBottom + 20.dp)) {
            FullPlayer(
                t, kind, vm, bigPx, coverModifier,
                modifier = Modifier.weight(0.45f).fillMaxHeight().padding(start = 8.dp),
                maxCover = 480.dp,
            )
            Column(
                Modifier
                    .weight(0.55f)
                    .fillMaxHeight()
                    .padding(start = 16.dp, end = 24.dp, top = 8.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(x.surface1.copy(alpha = 0.72f)),
            ) {
                Spacer(Modifier.height(16.dp))
                SegmentedPill(
                    options = listOf(
                        stringResource(R.string.player_tab_queue),
                        stringResource(R.string.player_tab_lyrics),
                        stringResource(R.string.player_tab_related),
                    ),
                    selectedIndex = tab,
                    onSelect = onTab,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        0 -> QueuePanel(noNested, 12.dp)
                        1 -> LyricsPanel(lyricsVm, noNested, 12.dp, onKaraoke = onKaraoke)
                        else -> RelatedPanel(noNested, 12.dp, onClose)
                    }
                }
            }
        }
    }
}

/**
 * Backdrop: API 31+ the cover blurred 60dp at 1.2× under surface0 @70 % or more ([CoverBackdrop]: as much as the text
 * needs on this cover); always an accent glow from the top and a fade to surface0 at the bottom (below API 31 the glow
 * alone — the design's own fallback).
 */
@Composable
internal fun NowPlayingBackdrop(url: String?, strong: Boolean = false) {
    val x = ShadeTheme.extras
    val accent = ShadeTheme.accent
    val context = LocalContext.current.applicationContext
    val blurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && url != null
    // Keeps the last cover's tones while the next one loads, so the backdrop does not flash between songs.
    var tones by remember { mutableStateOf(url?.let { CoverBackdrop.cachedTones(it) } ?: CoverBackdrop.UNKNOWN) }
    LaunchedEffect(url) { if (url != null && blurred) tones = CoverBackdrop.tones(context, url) ?: CoverBackdrop.UNKNOWN }
    val levels = remember(tones, blurred, x.surface0, x.text2, accent.glow, strong) {
        CoverBackdrop.levels(if (blurred) tones else emptyList(), x.surface0, accent.glow, x.text2, if (strong) 0.78f else 0.70f)
    }
    val fade = tween<Float>(if (ShadeTheme.reduceMotion) ShadeMotion.SHORT else ShadeMotion.STANDARD)
    val scrim by animateFloatAsState(levels.scrim, fade, label = "scrim")
    val glow by animateFloatAsState(levels.glow, fade, label = "glow")
    Box(Modifier.fillMaxSize().background(x.surface0)) {
        if (blurred) {
            Artwork(
                url,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = 1.2f; scaleY = 1.2f }
                    .blur(60.dp),
                kind = ArtworkKind.Track,
                shape = RectangleShape,
            )
            Box(Modifier.fillMaxSize().drawBehind { drawRect(x.surface0.copy(alpha = scrim)) })
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.glow.copy(alpha = accent.glow.alpha * glow), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.28f),
                        radius = size.width * 1.1f,
                    ),
                )
                drawRect(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent, 1f to x.surface0,
                    ),
                )
            },
        )
    }
}

@Composable
private fun FullPlayer(
    t: Track,
    kind: ItemKind,
    vm: NowPlayingViewModel,
    bigPx: Int,
    coverModifier: Modifier,
    modifier: Modifier,
    landscape: Boolean = false,
    maxCover: Dp = Dp.Unspecified,
) {
    val player = AppGraph.player
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val res = context.resources
    val x = ShadeTheme.extras
    val status by player.status.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val source by player.source.collectAsStateWithLifecycle()
    val speed by player.speed.collectAsStateWithLifecycle()
    val liveTitle by player.liveTitle.collectAsStateWithLifecycle()
    val liked by vm.liked.collectAsStateWithLifecycle()
    val canLike by vm.canLike.collectAsStateWithLifecycle()
    val shuffle by vm.shuffleMode.collectAsStateWithLifecycle()
    val sleep by vm.sleepMinutes.collectAsStateWithLifecycle()
    val downloaded by vm.downloaded.collectAsStateWithLifecycle()
    val isPlaying = status == Status.Playing || status == Status.Buffering || status == Status.Resolving
    val station = kind == ItemKind.Station
    var speedSheet by remember { mutableStateOf(false) }
    var sleepSheet by remember { mutableStateOf(false) }
    val output = rememberOutputLabel()

    // The cover: fits the space it gets (portrait: the height left above the controls; landscape: the left column).
    // Everything comes from one queue snapshot, so a swipe never pairs the new place with the old picture.
    val smallPx = with(LocalDensity.current) { MINI_COVER.roundToPx() }
    val pages = remember(queue, t, kind, bigPx, smallPx) {
        fun page(track: Track, slot: Int, k: ItemKind) =
            CoverPage(slot, track.album.images.urlFor(bigPx), track.album.images.urlFor(smallPx), artworkKindOf(k))
        fun side(slot: Int) = if (station) null else queue.trackAt(slot)?.let { page(it, slot, itemKindOf(it)) }
        CoverPages(side(queue.skipPreviousIndex), page(queue.current ?: t, queue.currentOrderIndex, kind), side(queue.skipNextIndex))
    }
    val cover: @Composable (Modifier) -> Unit = { m ->
        CoverPager(
            pages, bigPx, coverModifier, onNext = player::next, onPrevious = { player.previous(restart = false) },
            modifier = m, maxCover = maxCover, clipNeighbours = landscape,
        )
    }
    val controls: @Composable ColumnScope.() -> Unit = {
        // title / artist · album (links) / add to playlist / like
        Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.name, style = ShadeTextStyles.nowPlayingTitle.copy(fontSize = 24.sp, lineHeight = 29.sp), color = x.text1, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sub = NowPlayingTexts.artistAlbum(t) // a station's current song is in LiveRow
                if (!station && sub.isNotEmpty()) {
                    ArtistAlbumLine(t, kind)
                } else if (sub.isNotEmpty()) {
                    Text(
                        sub, style = MaterialTheme.typography.bodyMedium, color = x.text2,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (kind == ItemKind.Song || kind == ItemKind.LocalFile) {
                ShadeIconButton(
                    R.drawable.ic_plus, stringResource(R.string.menu_add_to_playlist), { nav.showAddToPlaylist(listOf(t)) },
                    tint = x.text1, size = 48.dp,
                )
            }
            if (canLike) {
                LikeButton(liked, onToggle = { SheetMessages.like(res, vm.toggleLike())?.let { nav.message(it) } })
            }
        }
        Spacer(Modifier.height(if (station) 14.dp else 8.dp))
        if (station) LiveRow(liveTitle, status) else SeekSection()
        Spacer(Modifier.height(16.dp))
        when (kind) {
            ItemKind.Station -> StationTransportRow(isPlaying, { player.previous() }, player::togglePause, player::next)
            ItemKind.Episode -> EpisodeTransportRow(isPlaying, { player.previous() }, player::seekBy, player::togglePause, player::next)
            else -> TransportRow(
                isPlaying = isPlaying,
                shuffle = shuffle,
                repeat = queue.repeat,
                onShuffle = { AppGraph.smartShuffle.cycleMode() },
                onPrev = { player.previous() },
                onPlayPause = player::togglePause,
                onNext = player::next,
                onRepeat = { player.cycleRepeat() },
            )
        }
        Spacer(Modifier.height(12.dp))
        // tools: the output by name · a menu with source, speed, sleep, info · share
        val sourceState = NowPlayingTexts.sourceState(source, status, kind)
        val doubtful = sourceState == SourceState.Doubtful
        val sourceText = sourceState?.let { NowPlayingTexts.sourceText(res, it, source, status, kind, downloaded) }
        val speedText = stringResource(R.string.player_speed_value, NowPlayingTexts.speed(speed))
        val sleepText = if (sleep > 0) stringResource(R.string.player_sleep_remaining, sleep.toInt()) else null
        val sleepState = if (sleep < 0) stringResource(R.string.player_sleep_end_of_track) else sleepText
        var toolsOpen by remember(kind) { mutableStateOf(false) }
        BackHandler(enabled = toolsOpen) { toolsOpen = false }
        val sleepTool = @Composable {
            ToolButton(R.drawable.ic_sleep_timer, stringResource(R.string.player_sleep_timer), active = sleep != 0L, value = sleepText, state = sleepState) {
                toolsOpen = false
                sleepSheet = true
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            ExpandingTools(
                open = toolsOpen,
                modifier = Modifier.weight(1f),
                closed = {
                    OutputButton(output.first, headphones = output.second, onClick = {
                        if (!OutputSwitcher.open(context)) nav.message(res.getString(R.string.np_output_failed))
                    })
                },
            ) {
                if (sourceState != null && sourceState != SourceState.Info) {
                    ToolButton(R.drawable.ic_swap_source, stringResource(R.string.source_title), state = sourceText, warning = doubtful) {
                        toolsOpen = false
                        nav.showSourcePicker(t)
                    }
                }
                ToolButton(
                    R.drawable.ic_speed, stringResource(R.string.player_speed), active = speed != 1f,
                    value = speedText.takeIf { speed != 1f }, state = speedText,
                ) {
                    toolsOpen = false
                    speedSheet = true
                }
                sleepTool()
                if (kind == ItemKind.Episode) {
                    ToolButton(R.drawable.ic_info, stringResource(R.string.np_notes)) { nav.navigate(Screen.PodcastEpisode(t.id)) }
                } else if (sourceState == SourceState.Info) {
                    ToolButton(R.drawable.ic_info, stringResource(R.string.np_source_info), state = sourceText) {
                        toolsOpen = false
                        nav.message(sourceText.orEmpty())
                    }
                }
            }
            if (station) {
                sleepTool() // the only tool of a station: no menu for one icon
            } else if (toolsOpen) {
                ToolButton(R.drawable.ic_close, stringResource(R.string.common_close_cd), tint = x.text1, iconSize = 18.dp) { toolsOpen = false }
            } else {
                // Closed, the button still tells what is on: amber = doubtful source, accent dot = speed / sleep timer.
                ToolButton(
                    R.drawable.ic_menu, stringResource(R.string.np_tools), tint = x.text1, iconSize = 18.dp,
                    active = speed != 1f || sleep != 0L, warning = doubtful,
                    state = listOfNotNull(sourceText.takeIf { doubtful }, speedText.takeIf { speed != 1f }, sleepState).joinToString().ifEmpty { null },
                ) { toolsOpen = true }
            }
            ToolButton(R.drawable.ic_share, stringResource(R.string.player_share), tint = x.text1, iconSize = 18.dp) {
                sharePlaying(context, t, kind, source.match?.videoId) { nav.message(it) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (landscape) {
        // Landscape phones: cover on the left, the controls (scrollable when they do not fit) on the right.
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            cover(Modifier.fillMaxHeight().padding(start = 24.dp, top = 8.dp, bottom = 8.dp).aspectRatio(1f, matchHeightConstraintsFirst = true))
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) { controls() }
        }
    } else {
        // The cover takes what the controls leave, down to MIN_COVER; then (large text, small windows) the page scrolls.
        BoxWithConstraints(modifier) {
            val viewport = constraints.maxHeight
            val scroll = rememberScrollState()
            var overflows by remember { mutableStateOf(false) }
            Layout(
                contents = listOf(
                    { cover(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 12.dp, bottom = 20.dp)) },
                    { Column(Modifier.fillMaxWidth()) { controls() } },
                ),
                // Only when needed: a scroll container cuts the cover's glow off under the top bar.
                modifier = Modifier.fillMaxWidth().then(if (overflows) Modifier.verticalScroll(scroll) else Modifier),
            ) { (coverBox, controlsBox), c ->
                val width = c.maxWidth
                val below = controlsBox.map { it.measure(Constraints.fixedWidth(width)) }
                val belowHeight = below.sumOf { it.height }
                val coverHeight = maxOf(viewport - belowHeight, (MIN_COVER + 32.dp).roundToPx())
                overflows = coverHeight + belowHeight > viewport
                val above = coverBox.map { it.measure(Constraints.fixed(width, coverHeight)) }
                layout(width, coverHeight + belowHeight) {
                    above.forEach { it.place(0, 0) }
                    below.forEach { it.place(0, coverHeight) }
                }
            }
        }
    }
    if (speedSheet) SpeedSheet { speedSheet = false }
    if (sleepSheet) SleepSheet(sleep) { sleepSheet = false }
}

private fun artworkKindOf(kind: ItemKind): ArtworkKind = when (kind) {
    ItemKind.Station -> ArtworkKind.Radio
    ItemKind.Episode -> ArtworkKind.Podcast
    else -> ArtworkKind.Track
}

private val MIN_COVER = 200.dp

/** The panel's drag handle with its paddings. */
private val PANEL_HANDLE = 28.dp

/**
 * Share of the playing item: a local file as a file, a station with its homepage, a song with its link. An episode is
 * shared by name only: the audio address of a private feed can hold the listener's own access key.
 */
private fun sharePlaying(context: Context, t: Track, kind: ItemKind, videoId: String?, message: (String) -> Unit) {
    val res = context.resources
    if (kind == ItemKind.LocalFile) {
        sheetScope.launch {
            val r = LocalShare.share(context, listOf(t), res.getString(R.string.menu_share_file)) {
                message(res.getString(R.string.share_file_preparing))
            }
            SheetMessages.shareFile(res, r)?.let(message)
        }
        return
    }
    val url = when (kind) {
        ItemKind.Station -> AppGraph.internetRadio.stationFor(t.id)?.homepage.orEmpty()
        ItemKind.Episode -> ""
        else -> TrackLinks.url(t, videoId)
    }
    val nameOnly = kind == ItemKind.Station || kind == ItemKind.Episode
    if (!TrackLinks.share(context, t, url, linkOptional = nameOnly)) message(res.getString(R.string.np_share_none))
}

/** Seek bar with the buffered band; position ticks recompose only this. */
@Composable
private fun SeekSection() {
    val player = AppGraph.player
    val pos by player.position.collectAsStateWithLifecycle()
    SeekBar(
        positionMs = pos.positionMs,
        durationMs = pos.durationMs,
        onSeek = player::seek,
        bufferedMs = (pos.bufferedFraction * pos.durationMs).toLong(),
        modifier = Modifier.padding(horizontal = 32.dp),
    )
}

/** Live station, in place of the seek bar: the live badge and the current song (or "Bağlanıyor…"). */
@Composable
private fun LiveRow(liveTitle: String, status: Status) {
    val x = ShadeTheme.extras
    val connecting = status == Status.Buffering || status == Status.Resolving
    Row(
        Modifier.padding(horizontal = 32.dp).fillMaxWidth().heightIn(min = 52.dp).clip(ShadeRadius.card).background(x.surface2).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiveBadge()
        Spacer(Modifier.width(10.dp))
        Text(
            when {
                connecting -> stringResource(R.string.radio_connecting)
                liveTitle.isNotEmpty() -> stringResource(R.string.np_on_air, liveTitle)
                else -> stringResource(R.string.radio_now_on_air)
            },
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), color = x.text1,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Expanded panel: cover 56 + title / artist + play / next (72 high) under the top bar. Tap = collapse. */
@Composable
private fun CompactHeader(t: Track, kind: ItemKind, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val player = AppGraph.player
    val x = ShadeTheme.extras
    val status by player.status.collectAsStateWithLifecycle()
    val pos by player.position.collectAsStateWithLifecycle()
    val px = with(LocalDensity.current) { 56.dp.roundToPx() }
    val url = remember(t.album.images, px) { t.album.images.urlFor(px) }
    Column(modifier.fillMaxWidth().height(72.dp)) {
        Row(
            Modifier.fillMaxWidth().weight(1f).clickable(onClick = onClick).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                url, size = 56.dp,
                kind = when (kind) {
                    ItemKind.Station -> ArtworkKind.Radio
                    ItemKind.Episode -> ArtworkKind.Podcast
                    else -> ArtworkKind.Track
                },
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium, color = x.text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artistLine, style = MaterialTheme.typography.bodySmall, color = x.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PlayPauseButton(status == Status.Playing || status == Status.Buffering || status == Status.Resolving, player::togglePause)
            if (kind != ItemKind.Station) {
                ShadeIconButton(R.drawable.ic_next, stringResource(R.string.player_next_cd), player::next, tint = x.text1, size = 48.dp)
            }
        }
        if (kind != ItemKind.Station && pos.durationMs > 0) {
            LinearProgress(
                (pos.positionMs.toFloat() / pos.durationMs).coerceIn(0f, 1f),
                Modifier.fillMaxWidth().padding(horizontal = 20.dp), height = 2.dp,
            )
        }
    }
}

/** Current output: (label, headphones / Bluetooth connected), refreshed when devices come and go. */
@Composable
private fun rememberOutputLabel(): Pair<String, Boolean> {
    val context = LocalContext.current
    val phone = stringResource(R.string.player_output_phone)
    val headphones = stringResource(R.string.player_output_headphones)
    var label by remember { mutableStateOf(OutputSwitcher.label(context, phone, headphones)) }
    DisposableEffect(context) {
        val am = context.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                label = OutputSwitcher.label(context, phone, headphones)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                label = OutputSwitcher.label(context, phone, headphones)
            }
        }
        am?.registerAudioDeviceCallback(cb, null)
        onDispose { am?.unregisterAudioDeviceCallback(cb) }
    }
    return label
}
