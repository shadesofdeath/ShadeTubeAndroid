# ShadeTube — Design Handoff

Design package for Kotlin + Jetpack Compose. Everything in this folder can be translated directly into code.

> **Scope note.** This package includes Phase 1: the complete visual identity, tokens, Theme.kt, 88 icons, brand/icon assets, animations, placeholders, Turkish text (for all screens), and hi-fi designs plus redlines for three main screens (Home, Now Playing, List Detail, Mini Player). The remaining screens (4–26) are specified at the component and behavior level in `SCREENS.md`; hi-fi visuals will be added in Phase 2.

## Folder structure

| Folder | Content |
|---|---|
| `tokens/tokens.json` | Colors (dark + light + accent rule), typography scale (sp), spacing (4dp), corner radii, elevation, motion |
| `compose/Theme.kt` | ColorScheme, Typography, Shapes, `ShadeAccent` CompositionLocal, accent constraints |
| `icons/` | 88 SVG, 24dp, `ic_` + snake_case; `_filled` pairs for navigation icons. Only path/rect/circle/g → Android Studio Vector Asset importer |
| `brand/` | Logo (mark, wordmark, full, mono), adaptive icon layers, notification icon, splash, 512 Play Store, 1024×500 feature graphic |
| `animations/` | AVD XML: play↔pause morph, playing bars, like heart; download progress Compose note |
| `placeholders/` | Album, artist, playlist, podcast, radio placeholders (200dp, neutral) |
| `strings/strings.xml` | English text for all screens, with suggested keys |
| `COMPONENTS.md` | Components, states, dp measurements |
| `REDLINES.md` | Measurements for Home, List Detail, Mini Player, and Now Playing |
| `SCREENS.md` | Specifications for all 26 screens |
| `screens/` | Phase 1 hi-fi screens (HTML, open in browser; accent mode can be changed with Tweaks) |

---

## 1. Identity rules

**Concept: Shadow.** The interface is a neutral, dark stage. The only color source is the currently playing song’s artwork; this color falls onto surfaces like a “shadow” (glow, thin borders, progress bars, selected states). The brand is not tied to any one color.

- **Covers remain sharp (6dp), surfaces soften (12/20dp), and sheets rise from the bottom (28dp top / 0 bottom).**
- **The accent color never fills a large area** — only: primary button, active icon, progress, selected nav indicator, badge, glow. All backgrounds are neutral.
- **Text is always fully opaque**: text1 / text2 / text3 tokens; no fading with alpha (contrast guarantee).
- **Source information is plain text in a badge**: `YouTube · 320 kbps · 94% match` — no brand logos.
- No emojis. No image icons; the set contains only 1.75dp outlines and filled playback controls.

### Accent color (3 modes)
`AccentMode.FromArtwork` (default) · `Fixed` (12 presets + custom) · `MaterialYou`.
Rules in `tokens.json → color.accentRule` and `Theme.kt → clampAccent`:
1. Use Palette: Vibrant → DarkVibrant → Muted; discard colors covering less than 8% of the artwork.
2. Convert to OKLCH. If chroma < 0.06, use neutral fallback.
3. Clamp L to 0.72–0.84 in dark theme and 0.45–0.58 in light theme.
4. on-accent: L > 0.60 → ink (#0E0F13), otherwise white. Both cases maintain ≥ 4.5:1.
5. Derived values: container 18%, glow 35%, progressTrack 24%, outline 50%.
6. When the track changes, `animateColorAsState` uses 600 ms standard easing.

### Typography
Bricolage Grotesque (headings, display) · Instrument Sans (body) · JetBrains Mono `tnum` (duration, bitrate, counters). All are OFL; static weights go in `res/font/`. Scale: `tokens.json → typography.scale`; `includeFontPadding = false`.
At 200% font scale: rows grow with `heightIn(min = 60.dp)`, headings use `maxLines = 2` + ellipsis, nav labels use `maxLines = 1`, and chips scroll horizontally.

### Motion
Standard 250 ms `cubic(0.2,0,0,1)`; emphasized 400 ms `cubic(0.05,0.7,0.1,1)`; springs use `ShadeMotion`. Mini Player → Now Playing shared cover transition (`SharedTransitionLayout`). When “Reduce motion” is enabled, glow, shared transitions, and springs are disabled → 150 ms fade.

---

## 2. Navigation

**4 tabs:** Home · Search · Library · Feed (Radio + Podcast). The Mini Player remains above the navigation bar on all four tabs.

- At 412dp, 5 tabs are clipped in German/Russian labels; with 4 tabs, there is ~103dp per label.
- **Downloads / Local** = Library filter chips. When an active download exists, the Library icon shows a 2dp progress ring.
- **Statistics / Settings** = avatar in the top-right → Profile screen (this is opened only a few times per month and is therefore not a tab).
- Predictive back: detail screens shrink toward the cover target with `PredictiveBackHandler`; Now Playing moves downward (into the Mini Player).

```
Home ─ Playlist / Album / Artist detail ─ View all
Search ─ Results (5 tabs) ─ Link card → Import
Library ─ Liked songs ─ Filters ─ Folders ─ + (New playlist / Import)
Feed ─ [Radio | Podcast] ─ Show → Episode ─ Add RSS
Avatar → Profile ─ Statistics ─ Settings ─ Equalizer ─ Blocked ─ About
Mini Player ↑ Now Playing ─ Up next · Lyrics · Related ─ Karaoke ─ Change source ─ Song menu
```

---

## 3. Compose implementation notes

### Edge-to-edge
`enableEdgeToEdge()`; `Scaffold(contentWindowInsets = WindowInsets(0))`; navigation bar 80dp + `navigationBarsPadding()`; Mini Player `bottom = 80 + 12dp`.

### Cover glow
```kotlin
Modifier.drawBehind {
    drawCircle(Brush.radialGradient(listOf(accent.glow, Color.Transparent), radius = size.minDimension * .9f),
        center = center + Offset(0f, size.height * .1f))
}
```
For covers: `Modifier.shadow(30.dp, RoundedCornerShape(8.dp), ambientColor = accent.glow, spotColor = accent.glow)` (API 28+ colored shadows; the drawBehind gradient adds the glow underneath).

### Blurred background (Now Playing)
API 31+: apply `Modifier.blur(60.dp)` to a 1.2× scaled cover `Image`, then overlay `surface0 @ 70%`.
API < 31 fallback: `drawBehind` radial gradient — center `accent.glow`, edges `surface0` (as shown in the design; both paths lead to the same visual result).

### Mini Player
Vertical `AnchoredDraggable` (collapsed / expanded) + horizontal `swipeable` (previous/next, 40% threshold). Move the cover (`key = "cover"`) and title with `SharedTransitionLayout`. Background: `surface3 @ 90%` + `blur(20.dp)`; use flat `surface3` for API < 31.

### Progress bar (including buffer)
`Canvas` 4dp: track `text1 @12%` → buffered `accent.progressTrack` → played `accent`; thumb 12dp, 16dp while dragging (spring heartPop). Custom drawing instead of `Slider`; a11y via `Modifier.progressSemantics`.

### Heatmap (Statistics)
7 × 24 `Canvas`; cell `(width-6*2dp)/24`, gap 2dp, corner radius 2dp. Color: `lerp(surface2, accent, value.pow(.7f))`. On touch, show `tooltip` with `Popup`.

### Equalizer curve
10 bands, `Canvas`: Catmull-Rom between points → cubicTo. Fill below the curve `accent @ 18%`, line 2dp accent, handles 20dp (48dp hit area). `detectDragGestures` captures the nearest band; `-12..+12 dB`.

### Karaoke fill effect
Draw the active line of `Text` twice: `text3` underneath, `accent` on top. Apply on top: `Modifier.drawWithContent { clipRect(right = size.width * progress) { this@drawWithContent.drawContent() } }`. `progress` = (now − lineStart)/(lineEnd − lineStart). Controls fade over 250 ms after 3 seconds of inactivity.

### Playing indicator
`rememberInfiniteTransition` 3 bars, scaleY .35↔1, 1000/800/1100 ms, `transformOrigin(0.5, 1)`. When paused, scaleY animates to .35 over 250 ms.

### Shimmer skeletons
On `surface2`, a `surface3` band, 1200 ms linear, 20° tilt; lists 6 rows, cards 3 items.

### Snackbar
`surface3`, 12dp corner radius, text1, accent action; above navigation bar + Mini Player (`bottom = 80 + 64 + 24dp`).

### Accessibility
All icon buttons have `contentDescription` (`strings.xml` `_cd` keys). Minimum 48dp hit area; 40dp visual icon buttons expand to 48 using `minimumInteractiveComponentSize()`. Selected nav items use `selected = true` semantics. Progress uses `progressSemantics`.

### Widget (Glance) and notification
4×1 widget: cover 48 + title/artist + prev/play/next. 4×2 widget: cover 96 + progress + 5 controls. Background `surface2`, accent Material You (`GlanceTheme`). Notification: `MediaStyle`, small icon `ic_notification`, actions prev/play-pause/next/like.

### Android Auto
`MediaBrowserService` root: Home (Recently played, Made for you, Made for you), Library (Liked songs, Playlists, Albums, Downloads), Radio (Favorites, Recently listened).

### Tablet / ≥ 840dp
`NavigationRail` (4 items + avatar at the top); list-detail `ListDetailPaneScaffold`. Now Playing: left 45% cover + controls, right 55% lyrics/queue tabs.
