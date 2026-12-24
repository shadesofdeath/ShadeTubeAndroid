I want you to design a completely original interface and an exhaustive developer handoff package from scratch for an Android music app called ShadeTube. The app will be written in Kotlin + Jetpack Compose, and the design must be directly convertible into code.

## What the app does
ShadeTube is a music player that displays a user's Spotify library (playlists, liked songs, saved albums, followed artists, and personalized home feed), but plays each track from the matching recording on YouTube. It has no ads and requires no Premium subscription. It can also be used without Spotify through an open music catalog (MusicBrainz). It also includes internet radio, podcasts, local music files, MP3 downloads, synchronized lyrics, and listening statistics. It has no servers and collects no data. Its audience consists of people who take music seriously, are tired of ads, and prefer an app that is lightweight and fast.

## Visual identity — you create it
- It must not resemble Spotify, YouTube Music, or a generic Material 3 clone. I want a memorable, distinctive identity of its own. Choose the logo, app icon, color palette, typography, icon set, shape language, and motion language.
- Dark theme is the priority; a complete light-theme counterpart must also be provided. Include a system theme option.
- The accent color must work in three modes: a color automatically extracted from the artwork of the currently playing track (default), a fixed color selected by the user, and Material You (wallpaper color). Do not make the design depend on one single color. Show the screens with at least two different accent colors and define the artwork extraction rules (saturation/lightness limits, contrast rules for text over accents, and derived tones).
- Typography: choose OFL-licensed fonts available on Google Fonts (for use via `res/font/` on Android). You may use a secondary tabular-number font for technical information such as durations, counters, and bitrate.
- Use Material 3 behaviors (bottom sheet, snackbar, navigation bar, predictive back, edge-to-edge, and pull-to-refresh), but make the appearance entirely ShadeTube-specific.
- The interface language is Turkish. The app supports 11 languages (TR, EN, DE, ES, FR, PT-BR, RU, UK, ID, JA, KO); demonstrate that critical components do not overflow with longer German or Russian text.

## Navigation
Bottom navigation bar, plus a mini player fixed above the navigation bar on every screen. Recommend the number of tabs and decide where each section belongs (Home, Search, Library, Radio/Podcast, Downloads, Statistics, Settings). Explain the rationale and draw a navigation map.

## Screens (412×915dp phone, dark theme; main screens also in light theme)
1. Splash (compatible with Android 12+ SplashScreen API).
2. Onboarding/sign-in: “Connect to Spotify” (Spotify’s own sign-in page opens in a WebView; the app never sees the password) or “Explore without Spotify.” Notification and music-file permission requests.
3. Home: greeting; Recently Played; Made for You (Daily Mix, Discover Weekly-like Spotify playlists); Made for You (smart playlists generated on-device: daily mixes, this month’s favorites, new discoveries, rediscover, forgotten likes, all-time favorites, 2025 favorites); New Releases; Popular Artists; Your Playlists; “X listeners also love these.”
4. Search: search field, recent searches, genre/category tiles, and result tabs (Songs, Albums, Artists, Playlists, Podcasts). When a Spotify/YouTube link is pasted, show a “Link detected — Open / Play” card.
5. Library: filter chips (Playlists, Albums, Artists, Downloads, Local, Podcasts), playlist folders, a pinned Liked Songs row at the top, grid/list view, sorting, and “+” for a new playlist or import.
6. Playlist detail: cover, title, owner, track count, and total duration; Play, Shuffle, Enhance, Make available offline, and More. When “Enhance” is enabled, recommended tracks are inserted into the list and marked “Recommended,” with “Add to playlist” and “Hide” actions. Include in-list search, sorting, offline-sync progress, and an empty-list state.
7. Liked Songs (including empty state).
8. Album detail. 9. Artist detail: popular songs, Albums/Singles, similar artists, Follow, and Start Radio.
10. Mini player: cover, title/artist, play/pause, thin progress line; swipe horizontally for next/previous, swipe upward for Now Playing.
11. Now Playing (full screen): large cover; title, artist, and like; progress bar including buffered portion and duration labels; shuffle (second tap opens “smart shuffle”: recommendation tracks are inserted into the queue), previous, play/pause, next, repeat/one-track repeat. Source information (“YouTube · 320 kbps · 94% match”) and “Wrong match?” link; speed (0.5×–3×), sleep timer, output device, and share. Bottom-draggable tabs: Up Next · Lyrics · Related.
12. Synced lyrics: within Now Playing (active line emphasized, tap a line to seek, show lyric source, timing adjustable in ±0.25 s steps) and fullscreen karaoke (lines fill as they are sung, controls hide automatically). “Lyrics not found” and “Instrumental” states.
13. Queue: drag-and-drop sorting, swipe-to-remove, “Recommended” tracks added by smart shuffle, Recently Played, Clear Queue / Export.
14. Change YouTube source (bottom sheet): candidate videos (thumbnail, channel, duration, match percentage), preview, select.
15. Song menu (bottom sheet): Play next, Add to queue, Add to playlist, Like, Download, Start radio, Go to artist, Go to album, Change source, Block (song/artist), Share, Copy link, Remove from offline, Delete download.
16. Internet radio: genres, countries, popular stations, search, favorites, and recently listened; live playback state (“Live” badge, currently playing track, “Connecting…”).
17. Podcasts: search, popular shows in your country, add by RSS URL, subscriptions (new episode count badge), show detail, and episode detail (description, continue-from-progress state, mark played, download).
18. Downloads: active downloads, offline-synchronized collections (progress, Sync now, Pause, Retry), excluded tracks, and storage usage.
19. Local files: add folder, Songs / Albums / Artists views.
20. Statistics: 7 days / 30 days / All time; total listening time, top songs/artists/albums, day × hour heatmap, Year in Review (shareable 9:16 story card), “Import Spotify history.”
21. Settings and subpages: Spotify account / log out; Connections (Last.fm, ListenBrainz); Playback (audio quality, preload next track, skip sponsors/intros, smart shuffle, continue with similar tracks when the queue ends, fallback audio source); Audio (crossfade 0–12 s, volume normalization, speed); Blocked; Appearance (theme, accent mode and color palette, reduce motion, language); Downloads (MP3 quality, write lyrics to file, folder, Wi-Fi only, storage limit); Local Music; Storage (clear cache); About (version, update, licenses).
22. Equalizer: 10 bands, finger-dragged curve, preamp, presets.
23. Import/export: choose file → preview (matched songs / unreadable lines) → create; import from a YouTube playlist link; export format selection (M3U8, CSV, XSPF, JSON).
24. General states: loading skeletons (shimmer), empty states, error, offline banner, snackbar, confirmation dialog, and permission denied.
25. System surfaces: media notification, lock screen, home-screen widgets (4×1 and 4×2, can be built with Jetpack Glance), and Android Auto browsing list.
26. Tablet/foldable (≥840dp): navigation rail + list-detail layout; in Now Playing, cover on one side and lyrics/queue on the other. At minimum, provide Home and Now Playing.

## Handoff package
A complete package that a developer could implement without asking questions:
- README: design-system rules, screen map, navigation map, Compose implementation notes (custom drawings: cover glow, blurred background and Android 12-and-earlier fallback, heatmap, equalizer curve, and karaoke fill effect).
- Design tokens (dark + light) in JSON: colors, typography scale (sp, weight, line height, letter spacing), spacing (dp, 4dp grid), corner radii, elevation, and motion (durations, easing curves, spring parameters). Also provide a sample Theme.kt implementing them (ColorScheme, Typography, Shapes, and custom CompositionLocals for tokens with no Material equivalent).
- App icon: separate SVGs for adaptive icon layers (foreground 108dp canvas / 66dp safe area, background, and monochrome Android 13 themed icon), 512×512 Play Store icon, 1024×500 feature graphic, monochrome notification icon (24dp), splash icon (SplashScreen dimensions), and logo: mark, wordmark, full logo, and monochrome black/white versions.
- Icon set: 24dp grid, consistent stroke weight, SVG convertible to Android VectorDrawable (path/rect/circle/g only; no filter, mask, text, style, use, or clipPath), kebab-case names, and inactive + filled (selected) pairs for bottom-navigation icons. Include at least: home, search, library, radio, podcast, stats, settings, user, play, pause, stop, next, prev, shuffle, shuffle-smart, repeat, repeat-one, queue, play-next, add-to-queue, lyrics, fullscreen, heart, heart-filled, download, downloaded, offline-sync, offline, wifi, playlist, album, artist, music-note, plus, minus, check, close, more-vertical, drag-handle, edit, trash, share, link, external-link, filter, sort, grid, list, folder, import, export, equalizer, speed, sleep-timer, speaker, headphones, bluetooth, volume-mute/low/mid/high, block, sparkle, swap-source, explicit, rss, live, history, calendar, clock, storage, info, warning, error, refresh, lock, logout, palette, chevron-up/down/left/right, arrow-back.
- Animations: play↔pause morph, “playing” equalizer indicator, like heart, and download progress — suitable for AnimatedVectorDrawable (morphing paths must use the same command structure) or Lottie JSON; include duration and easing for each animation.
- Placeholder images: album, artist, playlist, podcast, and radio station.
- Component pages: all states for every component (normal, pressed, focused, disabled, selected, loading) with dp measurements.
- Redline versions of all screens and main screens with measurement and spacing annotations: Home, Playlist, Mini Player, and Now Playing.
- A list of all Turkish text used across the screens, with suggested `strings.xml` keys.

## Constraints
- Touch targets at least 48dp; WCAG AA contrast, including with dynamic accent colors; layouts that do not break at 200% font scale; accessibility label recommendations for icon buttons.
- Covers and names should be fictional but realistic; do not use real artist photos or brand logos (Spotify/YouTube source information should be shown as a plain-text badge).

## Workflow
First present the visual identity proposal (logo + app icon, color palette, fonts, and several sample icons) and navigation proposal. Then design Home, Now Playing, and Playlist Detail in dark theme. After approval, proceed to the remaining screens and the complete handoff package.
