# Changelog

## Unreleased

## [v0.8.0](https://github.com/feguino/ShadeTubeAndroid/tree/v0.8.0)

Released December 24, 2026

### Navigation

- The bottom bar now ends with **More**, a menu with Local files, Downloads, Radio, Podcasts and Settings.
- Radio and Podcasts are separate screens. The download progress ring moved from Library to More.
- Removed the Downloads, Local and Podcasts shortcuts from Library; they are in More.

### Now playing

- A small menu button opens the audio source, speed, sleep timer and info icons in a row. The source icon replaces the
  **Wrong match?** button. The menu button turns amber when the match is doubtful.
- The bar at the bottom shows the next song, which opens the queue, and a **Lyrics** button.
- Swipe the cover to change song.
- Tap the artist or album to open its page, and use **+** to add the song to a playlist.
- Podcasts have buttons to go back 15 seconds and forward 30 seconds.
- Radio shows only previous, play and next, with the current song beside the live badge.
- New shuffle, repeat and share icons.
- Share sends a local song as a file, and works for podcasts and radio stations.
- Text stays readable on light and grey covers.
- The audio output shows its name, and speed and the sleep timer show their value when active.
- The large cover is always loaded at full size, and the small one shows while it loads.
- The clock and signal icons keep their colour after rotating the screen.

### Local files and Downloads

- New **Local files** screen: the songs come first, with a Folders tab, sorting, Shuffle and search.
- New **Downloads** screen: running and failed downloads share one card, and songs and collections have their own tabs.
- Downloads can be sorted, shuffled and searched.
- **Edit tags** in a local song's menu changes the title, artists, album, track, disc, year, genre and cover inside MP3,
  M4A, FLAC, OGG and Opus files. The original is backed up until the new version is checked.
- **Find automatically** in the tag editor looks the song up in MusicBrainz and shows each change, and the cover, for you
  to accept.
- **Share file** in a local song's menu sends the audio file to another app.
- Long press a song, album, artist or folder in Local files to select several songs, then share them or edit their
  tags together. **Find album automatically** fills in a whole album, with one list to review before saving.
- Several artists in a song's tag, separated by `;`, `,` or `/`, each get their own entry in the Artists tab. Names such
  as AC/DC stay whole, and you can add your own in Settings → Local files.
- Settings → Local files can sort the Albums tab by album artist or by artist.
- **Sync folders automatically** (Settings → Local files, on by default): the app now notices new, changed and deleted
  songs in your folders. It rescans a few seconds after files change, when you come back to the app, and every 15
  minutes while it's open. Before, new songs only appeared at the next app start or after **Rescan**.

### Quick access

- A **Quick Settings tile** plays and pauses without opening the app and shows the current song. With nothing
  loaded it resumes the last session or starts Liked Songs. Add it from the Quick Settings edit screen.
- Long press the app icon for shortcuts to **Search**, **Liked Songs**, **Downloads** and **Radio**.

### Smart playlists

- Make your own smart playlists in Library (**+** → **New smart playlist**, or the new row under the playlists).
  Combine rules such as play count (all time or in the last 7–365 days), last or first played, liked, title, artist,
  album and length. Pick whether all rules or any rule must match, the order (most or least played, recently played,
  longest since played, random each day, title, artist) and how many songs to keep.
- Three starting points: most played this month, liked but not played in 90 days, and liked but never played.
- The editor shows how many songs match while you change the rules. The lists stay up to date as you listen and when
  you like songs, leave out blocked songs, and are included in backups.

### Lyrics

- **Romanization**: the new button in the lyrics footer shows how Russian and other Cyrillic, Greek, Korean and
  Japanese kana lines read in Latin letters, under each line and in the karaoke view. It works offline. Kanji and
  Chinese characters are left as they are, since reading them needs a dictionary.
- **Share lyrics**: long press a line, or tap the share button in the lyrics footer, then pick up to six lines. They
  are shared as an image with the cover, the song and artist, and the cover's colour. Romanized lines are included
  when romanization is on.

### Sleep timer

- The volume fades out over 30 seconds before the timer stops playback; choose 5 seconds to 5 minutes in Settings →
  Playback → Sleep timer.
- Shake the phone in the timer's last minute for 5 more minutes. The phone buzzes so you know it worked. Turn it off
  in Settings → Playback → Sleep timer.

### Offline

- Songs you stream are kept on this device and play again without a connection or a new search. Set the space for
  them, from 250 MB to 8 GB (500 MB by default), or turn it off, in Settings → Storage → Songs kept for offline.
- **Offline mode** in Settings → Playback plays only downloads, local files and songs kept whole, and skips the rest.
  Without a connection the player does this by itself.

### Settings

- **Back up to a file** and **Restore from a file** in Settings → Storage save your settings, playlists, liked songs,
  listening history, podcasts, radio stations and blocked songs, and bring them to another device. Sign-ins and
  downloaded songs are not in a backup, and the device keeps its own download and music folders.
- **Downloads** and **Local files** in Settings now hold only options. Open the songs from More.
- Add, remove and rescan music folders, and allow access to music files, in Settings → Local files.

### Languages

- Added Italian, Brazilian Portuguese, German and Russian under Settings → Appearance → Language.
- Corrected mistranslated texts across the whole app in these four languages.

### Developer tools

- Added a [Baseline Profile module](baselineprofile) for faster startup and smoother first scrolls, with
  `dev.ps1 profile` to generate the profile and `dev.ps1 benchmark` to measure startup.
- In-app updates, the About link and the User-Agent now use this fork's repository (the `shadetube.githubRepo`
  Gradle property).
- Added [PowerShell commands](dev.ps1) for downloading dependencies, building APKs,
  running tests and deploying to connected Android devices.
- Added [automated unit tests](.github/workflows/checks.yml) for pull requests and
  pushes to `main`.
- Added a [release workflow](.github/workflows/release.yml) that tests tagged builds,
  checks the APK version, signs the APK and publishes it with a SHA-256 checksum.

## [v0.7.0.1](https://github.com/feguino/ShadeTubeAndroid/tree/v0.7.0.1)

### Added

- You can choose where ShadeTube saves downloads in Settings.

### Changed

- Updated the Android Gradle Plugin to 9.5.3 and Gradle to 9.6.
