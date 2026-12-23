# Redlines — Main Screens (412×915dp, dark)

All values are in dp. Status bar: 24 (edge-to-edge, content extends underneath). System gesture area: 24. Screen horizontal margin: 20. Section spacing: 24.

## Home
```
y=0    Status bar 24 (mono 13 text2)
y=46   Heading block: "Saturday" bodySmall 13 text2 · "Good evening, Deniz" headlineLarge 28/700 · avatar 40 (pill) on the right
y=104  "Recently played" titleMedium 15/600 · 10 bottom spacing
y=130  2×2 tile grid: 56 height tiles, 8 spacing; cover 44 (6 corner radius) + 10 + 13/600
y=250  "Made for you" + "View all" labelMedium 12 accent · 10
y=276  Cover strip: 132 cover + 8 + 2 lines of text (12.5/600, 11.5 text3) · 12 spacing · 20 left, overflows right
y=460  "Made for you" 15/600 + subtitle 12 text3 · 10
y=498  Card strip 168×104 · 12 spacing
y=626  "New releases" · 116 cover strip
y=759  Mini Player 64 (12 from the sides, 92 from the bottom)
y=827  Navigation bar 88 (80 + 8 inset shown) — on a real device: 80 + navigationBars inset
```
Touch targets: tiles 56 ✓, "View all" 48 hit (`minimumInteractiveComponentSize`), avatar 40 visual / 48 hit.

## Playlist Detail
```
y=46   Top bar 48: back 48 · search 48 + more 48 on the right (padding 8)
y=102  Heading block: cover 148 (6 corner radius, glow 24/50) · 16 · title headlineMedium 26/700 · 10 · owner avatar 20 + 13/600 + "Spotify" badge mono 10 · 8 · meta monoMedium 12 text2
y=270  Buttons 48: Play (accent pill) · 10 · Shuffle (surface3 pill) — 1:1
y=330  Chip strip 36: Enhanced (selected) · Offline · Sort · More — 8 spacing, horizontal scroll
y=380  Sync card 52: surface1, 10 corner radius, 10×12 padding; text 12 + mono counter; 3dp accent progress; "Pause" 12/600 accent
y=440  Song rows 60 (cover 44, duration mono 12 text3, more 40)
       Suggested row: SUGGESTED badge (overline 9.5, padding 2×6, 4 corner radius) · + (40) and hide (40) on the right
y=759  Mini Player · y=827 Navigation bar
```
Empty playlist: empty-state component replaces the list (cover block and buttons remain; Play/Shuffle are disabled).

## Mini Player (Detail)
```
Width 388 (412 − 2×12) · height 64 · corner radius 14
Inner padding: 8 left, 12 right · cover 48 · 12 gap
Text block: title 14/600 (18 line) + artist 12 (16 line), single-line ellipsis
Playing bars: 3×3dp, 2 gap, 16 height, 4 from the right
Play/pause: 48×48, icon 26
Progress: 2dp, 8 inset left/right, at the bottom edge
Border 1 accent @25% · shadow 0 12 40 −12 accent @45%
```

## Now Playing
```
y=46   Top bar 48: chevron-down 48 · middle: overline 11 "FROM PLAYLIST" + 13/600 playlist name · more 48
y=116  Cover 348×348 (8 corner radius), 32 left/right; shadow 0 30 70 −20 accent @55%
y=488  Title row: headlineSmall 22/700 + artist·album 14 text2 · like 48 on the right (icon 26)
y=550  Progress 4dp (32 left/right) · 8 · durations mono 12 text2 (2:23 / 5:12)
y=586  Controls (24 left/right, space-between): shuffle-smart 48 · prev 56 (icon 30) · play 76 (accent pill, icon 34 onAccent) · next 56 · repeat 48
y=678  Source row: badge mono 11 (5×10) + "Wrong match?" 12/600 accent — centered, 10 gap
y=714  Secondary tools (40 left/right, space-between): speed · sleep · output · share — 56 wide each, 22 icon + 10 label (mono/sans), active ones accent
y=827  Bottom pill 44 (20 left/right, 24 bottom): Up next · Lyrics · Related — 3 equal segments; drag handle 36×4 at 14 from the top
```
When the sheet opens (swipe upward): cover 348 → 56 (moves into the title row), controls compress to 56 height, the content tab takes the remaining area; 400 ms emphasized.

Long-text check (DE/RU, 200% scale): heading 2 lines + ellipsis; control row fixed height; secondary-tool labels `maxLines=1`, `autoSize` 10→8sp; nav labels single-line.
