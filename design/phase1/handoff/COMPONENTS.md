# Components and States

All measurements are in dp. State layers (Material 3): pressed `onSurface @12%`, focused `@12%` + 2dp `accent.outline` ring, disabled content `@38%` (use `text3` for text, not alpha), no hover (touch).

## Navigation Bar
Height: 80 + system inset. 4 items, each `1fr`. Icon: 24. Indicator: 64×32 pill, `accent.container`; icon: filled `accent` variant. Label: `labelSmall` 11/16; selected 600 weight `text1`; inactive `text2` with outlined icon. Badge: 6dp dot `accent` (Library — new download), progress ring 2dp.
States: inactive · selected · pressed (indicator darkens 12%) · focused.

## Mini Player
64 height, 12 from each side, 12 above the navigation bar. Corner radius: 14. Background: `surface3 @90%` + 20 blur, 1px border `accent.outline @25%`, glow shadow. Content: 48 cover (6dp corner radius) · 12 gap · title `titleSmall` 14/600 + artist `bodySmall` 12 `text2` (single line with ellipsis) · 16 playing bars · 48 hit area for play/pause. 2dp progress on the bottom edge, 8 inset.
States: playing · paused (bars stop) · buffering (indeterminate progress slides) · horizontal swipe (cover and text drag to 40% threshold, then 250 ms slide) · upward swipe (Now Playing) · absent (content moves beneath the navigation bar).

## Primary Button (pill)
48 height, 24 horizontal padding, pill shape. Background `accent`, text `onAccent` `titleMedium` 15/700, optional 20 icon + 8 gap.
States: normal · pressed (scale .97, 100 ms) · disabled (`surface3` background, `text3`) · loading (20 circular indicator instead of text).

## Secondary Button (pill)
48 height, `surface3` background, `text1` text 15/600. Pressed `@12%`.

## Chip (filter)
36 height, 12 horizontal padding, 10 corner radius, `labelLarge` 14/500. Inactive: `surface2` background, 1px `outlineVariant`. Selected: `accent.container` background, 1px `accent.outline @50%`, text and icon `accent`, 600 weight. Optional leading 16 icon. Pressed 12%.

## List Row (song)
60 height (44 content). Cover 44 (6 corner radius) · 12 · title `titleSmall` 14/600 `text1` (currently playing: `accent`) + secondary line `bodySmall` 12 `text2` · right side: downloaded 16 `accent` icon · duration `monoMedium` `text3` · more 40 (48 hit area).
Variants: normal · playing (title `accent` + 16 bar indicator over the cover with `scrim @50%`) · suggested (“SUGGESTED” badge `overline` 9.5 `accent.container`/accent; plus and hide controls 40×40 on the right) · dragging (Queue: `surface3` background, 20dp corner radius, elevation 6, scale 1.02) · swiped (right-to-left `error` background + trash icon) · disabled (blocked: `text3`, cover 38%) · loading (shimmer: cover square + 2 text bands).

## Cover Tile (horizontal strip)
132 cover (6 corner radius) + 8 + title `titleSmall` 12.5/600 + subtitle 11.5 `text3`; strip padding 20, gap 12. Small variant: 116. “Recently played” tile: 56 height, `surface2`, 10 corner radius, 44 cover + text 13/600; 2 columns with 8 gap.

## “Made for You” Card
168×104, `surface2`, 1px `surface3` border, 12 corner radius, 12 padding. Top: `overline` 10 mono (card-specific accent color). Bottom: `headlineSmall` 17/700, 2 lines. Brand disc mark at top right (90 disc, clipped by the card) in the card color.

## Badges
Source badge: `monoSmall` 11, 5×10 padding, 6 corner radius, `surface2` background, 1px `surface3` border, `text2`. “Live”: pill, 20 height, `error` background, white text + 6 dot (1 s pulse). Number badge (new podcast episode): 18 minimum, pill, `accent`/`onAccent`, `labelSmall`.

## Search Field
52 height, pill, `surface2`, 1px `outlineVariant`; focused `accent.outline`. Leading icon 24 `text2`, hint `bodyLarge` `text3`, clear 40.

## Bottom Sheet
Top corners 28, bottom 0. `surface2`, drag handle 36×4 `outline`, 14 from top. Scrim `scrim`. Title `headlineSmall` 20, padding 20/24. Menu row 56, icon 24 `text2` + 16 + `bodyLarge`. Destructive rows `error`.

## Segment (Now Playing sub-tabs)
44 height, pill, `surface2`, 4 inner padding; selected segment `surface3` pill, 13/600; inactive 13 `text2`.

## Snackbar
Minimum 48, `surface3`, 12 corner radius, 16 padding, `bodyMedium` `text1`, action `labelLarge` `accent`. Above the navigation bar and mini player.

## Dialog
`surface2`, 28 corner radius, 24 padding, title `headlineSmall`, body `bodyMedium` `text2`, actions as text buttons (destructive `error`).

## Progress Bar
4 height; track `text1 @12%`, buffer `accent.progressTrack`, played `accent`; thumb 12 (16 while dragging). Durations `monoMedium` `text2`, 8 below.

## Loading Skeleton
On `surface2`, `surface3` shimmer band, 1200 ms. Covers square, text 12 height bands, 4 corner radius.

## Empty State
Centered: 64 icon `text3` (`surface2` 20 corner-radius container 96) · 16 · `headlineSmall` · 8 · `bodyMedium` `text2`, max width 280 · 24 · secondary button.

## Switch / Slider (Settings)
Material 3 default geometry; track `accent`, thumb `onAccent`; inactive `surface3` / `text3`. Slider active `accent`, inactive `surface3`, value label `mono`.
