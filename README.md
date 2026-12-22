# AxioTune Android

Lightweight native Android music player (~2.2 MB) built with Kotlin, Jetpack Compose, Media3 ExoPlayer, and direct YouTube Music InnerTube extraction.

## Features
- **Ultra-lean native APK**: R8-minified, resource-shrunk, ABI-split (`arm64-v8a`, `armeabi-v7a`, `universal`)
- **Direct YouTube Music playback**: Extracts streams directly from device IP (`InnerTubeClient.kt`) with background `MediaSessionService`
- **Offline downloads**: Save tracks & synced lyrics locally
- **Synced word-by-word lyrics**: Multi-provider lookup with timing offset & held-word subtle highlight
- **Shared-element FLIP animations**: Exact poster glides from any card/row/mini-player into the Full Player (`14dp`), up into the Lyrics header (`2dp`), and straight back
- **BitChord-inspired transport motion**: Morphing play/pause glyph with spring dip, conveyor skip buttons, animated like burst
- **Player styles**: Classic & Poster views
- **In-app auto-updater**: Checks GitHub Releases (`Axion-cooks/AxioTune-Android`) and installs APK updates directly via `FileProvider`
- **Android 7.0+ (`minSdk = 24`)** support

## Updates
In-app updates pull from `https://api.github.com/repos/Axion-cooks/AxioTune-Android/releases/latest`.
For each new version:
1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build signed release APKs (`assembleRelease`).
3. Create a GitHub Release tagged `v<versionName>` and attach the `.apk` files.
