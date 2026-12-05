# Myop

A local-first music player for Android 12+, written in Kotlin with Jetpack Compose. Everything stays on the phone: no account, no server, no sync.

## Features

- **Library**: tracks, albums, artists and playlists with detail pages; custom covers and artist/playlist images.
- **Import** audio files from the phone: tags and embedded covers are read, duplicates are detected.
- **Online search** on YouTube and SoundCloud, or from a Spotify, Deezer or Apple Music link (track, album, playlist). Listen before adding, then add to the library in one tap.
- **Background playback** with Media3: notification, lock screen, Bluetooth headsets, shuffle and repeat.
- **Interface**: cover carousel, long-press fan menu, full-screen player with an animated blurred background, colors taken from the current cover (Material You).
- **Languages**: English and French, chosen on first launch and changeable in Settings.
- **Automatic updates** from GitHub releases (opt-in on first launch, changeable in Settings, with a manual "Check for updates" button). Android verifies that each update is signed with the same key.

## Install

Download the APK for your phone from the [latest release](https://github.com/ilyopp/Myop/releases/latest) (`arm64-v8a` for almost every recent phone) and allow installing from unknown sources when Android asks. From version 1.1 on, Myop can update itself.

## Tech

Kotlin, Jetpack Compose, Material 3, Media3 (ExoPlayer), Room, OkHttp. Online search and downloads use [youtubedl-android](https://github.com/yausername/youtubedl-android) (bundled yt-dlp and ffmpeg); yt-dlp updates itself automatically.

## Build

```sh
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

One APK is built per architecture: `arm64-v8a` (most phones), `armeabi-v7a` (older 32-bit phones), `x86_64` (emulator).

Tests and lint: `./gradlew testDebugUnitTest lintDebug`.

## Disclaimer

Myop downloads audio with yt-dlp. Only download content you have the right to download, and respect the terms of service of the sites you use.

## License

Myop is released under the [GNU GPL v3](LICENSE), as required by youtubedl-android, which it bundles.

Icons come from [Lucide](https://lucide.dev) (ISC license), converted to PNG. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
