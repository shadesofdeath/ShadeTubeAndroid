<div align="center">

<img src="design/phase1/handoff/brand/playstore_icon_512.png" width="112" alt="ShadeTube logo" />

# ShadeTube for Android

**Your Spotify library, played from YouTube — no ads, no Premium.**

A native Kotlin / Jetpack Compose port of [ShadeTube for Windows](https://github.com/shadesofdeath/ShadeTube).

[Download](#download) · [Features](#features) · [FAQ](#faq) · [Privacy](#privacy) · [Build](#build-from-source) · [Türkçe](#türkçe)

![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Languages](https://img.shields.io/badge/UI-EN%20%C2%B7%20ES%20%C2%B7%20FR%20%C2%B7%20TR-DDFF47)
[![License](https://img.shields.io/badge/License-BSD--4--Clause-blue)](LICENSE)

<img src="design/phase1/handoff/brand/feature_graphic_1024x500.png" width="720" alt="ShadeTube feature graphic" />

</div>

## ShadeTube

Sign in with Spotify and ShadeTube brings in your library, playlists and home feed; every song plays from the matching
YouTube recording. You can also skip the sign-in ("Explore without Spotify") and use search, radio, podcasts and local
files. The interface is a neutral dark (or light) stage whose only color comes from the playing song's artwork.

## Features

**Spotify library**
- Library, playlists, albums, artists, liked songs and the home feed from your Spotify account
- Sign in on Spotify's own page; the session cookie is stored encrypted on the device
- "Made for you" mixes generated on the device, artist radio and smart shuffle that adds suggestions to the queue
- Your own smart playlists: rules on play count, last or first played, liked, title, artist, album and length, kept
  up to date from your listening history
- **Enhance** on playlists mixes suggested songs into the list

**Playback**
- Ad-free audio from YouTube, with a match score and a manual source switch when a match is wrong
- Optional backup sources (Piped / Invidious, including your own instance)
- SponsorBlock: skips sponsor, promo and non-music parts
- 10-band equalizer (31 Hz – 16 kHz) with a limiter, loudness normalization, crossfade (0 = gapless)
- Separate speed for music and podcasts, sleep timer (minutes or end of track) that fades out gently; shake the phone
  in the last minute for 5 more minutes
- Media notification, lock-screen controls, Android Auto, two home-screen widgets, a Quick Settings tile (play /
  pause) and app shortcuts (long press the icon: Search, Liked Songs, Downloads, Radio)

**Lyrics**
- Synced lyrics from LRCLIB and Spotify, or your own `.lrc` files, with per-song timing offsets
- Romanized lyrics for Cyrillic, Greek, Korean and Japanese kana, worked out on the device (kanji are left as they are)
- Share up to six lines as an image with the cover and the song's colours

**Downloads and offline**
- Download songs as MP3 or keep YouTube's original stream; make whole collections available offline
- Choose where downloads are saved: the app's own folder, `Download/ShadeTube` (visible to other music apps and kept
  after uninstalling) or any folder you pick
- Local audio files play offline and are never searched on YouTube
- Local folders sync by themselves: new, changed and deleted songs show up while the app is open
- Songs you stream are kept on the device (500 MB by default, up to 8 GB, in *Settings › Storage*) and play again
  without a connection
- **Offline mode** plays only downloads, local files and kept songs; without a connection this happens by itself

**More**
- Podcasts (search, subscribe, episodes) and internet radio by genre, country and popularity (Radio Browser)
- Listening stats with a shareable "Year in review" story card
- Scrobbling to Last.fm and ListenBrainz
- Import and export playlists and the queue as M3U, CSV, XSPF and JSON
- Back up settings, playlists, liked songs, listening history, podcasts, radio and blocked songs to a file, and
  restore them on another device (*Settings › Storage*)
- Accent color from the artwork, a fixed color (12 presets + custom) or Material You; dark and light themes
- Interface in **English, Español, Français and Türkçe** — follows the system language on first run, changeable in
  *Settings › Appearance* (and in Android 13+ per-app language settings)
- In-app updates from GitHub releases

## Download

1. Download **`ShadeTube-<version>-android.apk`** from the [latest release](https://github.com/feguino/ShadeTubeAndroid/releases/latest).
2. Open it and allow installing apps from that source when Android asks.
3. Sign in with Spotify, or tap **Explore without Spotify**.

**Requirements:** Android 9 or newer.

**Permissions:** internet; notifications (playback and downloads); audio files (local files, optional); installing
packages (only for in-app updates); vibration (a short buzz when a shake extends the sleep timer); storage (Android 9 and 10 only, when downloads are saved outside the app folder).

**Updates:** *Settings › About* checks GitHub releases and installs new versions in place. Every release must be signed
with the same key, or Android refuses the update.

## FAQ

**Do I need Spotify Premium?** No. Spotify supplies the library and metadata; the audio comes from YouTube.

**Is my Spotify password safe?** You sign in on Spotify's own page; ShadeTube never sees the password. Only the session
cookie is kept, encrypted on the device.

**A song plays the wrong version.** Open the source badge in Now Playing and pick another match; your choice is
remembered. *Settings* can also clear automatically found matches so they are searched again.

**Can I use it without a Spotify account?** Yes: search, radio, podcasts, downloads and local files work without
signing in.

**Where are downloaded songs saved?** By default in the app's own folder,
`Android/data/com.app.shadetube/files/Music/ShadeTube`, as `<Artist>/<Album>/<Title>`. Android deletes that folder
when you uninstall the app, and other apps can't see it. To keep your songs, choose another folder in
*Settings › Downloads › Download folder*: **Downloads folder** (`Download/ShadeTube`) or **Choose a folder…**.
ShadeTube tests a folder before using it; since Android 11 some shared folders (such as Music) may not allow it, and
then a folder inside Download is the safe choice. Only new downloads go to the new folder.

## Privacy

ShadeTube has no server of its own and collects no data. The app talks directly to the services it needs:

- **Spotify** — sign-in, library, metadata, artwork and lyrics
- **YouTube** — search and audio
- **LRCLIB** — lyrics · **SponsorBlock** — skip segments
- **MusicBrainz, Cover Art Archive, Wikidata / Wikimedia Commons** — metadata and artwork
- **Apple (iTunes Search, podcast charts)** and podcast feeds — podcasts
- **Radio Browser** — internet radio
- **GitHub** — update checks and downloads
- Only if you turn them on: **Piped / Invidious** instances, **Last.fm**, **ListenBrainz**

## GitHub Actions

[Checks](.github/workflows/checks.yml) runs debug unit tests on pull requests, pushes to
`main` and manual runs. Download the HTML report from the run's `unit-tests` artifact.
[Release](.github/workflows/release.yml) runs on version tag pushes and calls Checks
before building, signing and publishing the APK.

### One-time signing setup

In GitHub, create a `release` environment under **Settings → Environments**. Restrict it
to trusted release tags and configure required reviewers where available. Add these
environment secrets using the same signing key as previous releases.

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Signing key password |

To copy the encoded keystore in PowerShell, adjust the file path and run
`[Convert]::ToBase64String([IO.File]::ReadAllBytes('C:\keys\shadetube-release.jks')) | Set-Clipboard`.
Paste it into the secret and clear the clipboard. Keep the keystore and passwords out of Git.

### Publish a release

1. Increase `versionCode` and set `versionName` in `app/build.gradle.kts`. Commit and push the changes.
2. Tag that commit with the exact numeric version, without a leading `v`. For example,
   for `versionName = "0.7.1"`, run `git tag 0.7.1` followed by `git push origin 0.7.1`.
3. Approve the release environment if prompted. After tests pass and the APK version
   matches the tag, the workflow signs and verifies the APK, then publishes
   `ShadeTube-0.7.1-android.apk` and its SHA-256 checksum to GitHub Releases.

The workflow publishes to the repository receiving the tag. The in-app updater, the About link and the
User-Agent sent to other services use the `shadetube.githubRepo` Gradle property, which defaults to
`feguino/ShadeTubeAndroid` (see `app/build.gradle.kts`). To build for another fork, add
`shadetube.githubRepo=owner/name` to `gradle.properties` or pass `-Pshadetube.githubRepo=owner/name`.

## Build from source

Open the project folder in a current Android Studio (it bundles the JDK). From the command line:

```
./gradlew :app:assembleRelease
```

- Android Gradle Plugin 9.5, Gradle 9.6, Kotlin 2.2, compile/target SDK 37, min SDK 28, Java 17.
- Release signing reads `keystore.properties` at the project root (see `app/build.gradle.kts`); without it the APK is
  built unsigned.
- `versionName` must equal the GitHub release tag the APK is attached to; the in-app updater checks it.
- Architecture and porting notes: [`docs/`](docs). Design handoff (tokens, components, screens, brand):
  [`design/phase1/handoff`](design/phase1/handoff).
- See the [translation guide](docs/TRANSLATING.md) for supported languages and resource folders.
- **Baseline Profile:** the [`baselineprofile`](baselineprofile) module records the code that startup and the main
  screens use, so Android compiles it ahead of time. With a device or emulator connected (in English), run
  `.\dev.ps1 profile` and commit the files it writes to `app/src/main/generated/baselineProfiles/`. Run it again
  after big UI changes. `.\dev.ps1 benchmark` measures startup with and without the profile.


## Disclaimer

ShadeTube is an independent project and is not affiliated with, endorsed by or connected to Spotify, YouTube, Google or
any other service it uses. It relies on unofficial endpoints that can change at any time. Use it at your own risk.

## Acknowledgements

- [ShadeTube for Windows](https://github.com/shadesofdeath/ShadeTube) by shadesofdeath — the original app this port
  follows
- [YoutubeExplode](https://github.com/Tyrrrz/YoutubeExplode) — the YouTube client is a Kotlin port of
  shadesofdeath/YoutubeExplode, modelled on it
- Jetpack Compose, AndroidX, Media3, WorkManager, Kotlin coroutines and serialization, OkHttp, Coil
- LRCLIB, SponsorBlock, MusicBrainz, Cover Art Archive, ListenBrainz, Radio Browser
- Fonts: Bricolage Grotesque, Instrument Sans and JetBrains Mono (SIL Open Font License 1.1)

The full list with licenses is in the app under *Settings › About*.

## License

[BSD 4-Clause](LICENSE) © shadesofdeath — the same license as the original ShadeTube for Windows.

This product includes software developed by shadesofdeath.
