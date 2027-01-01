# AxioTune Android

Native Android music player (~3.6 MB) built with **Kotlin**, **Jetpack Compose**, **Media3 ExoPlayer**, and direct YouTube Music **InnerTube** extraction.

> **Latest Release:** [`v2.3.0`](https://github.com/Axion-cooks/AxioTune/releases/tag/v2.3.0) (`versionCode 81`) · Android 7.0+ (`minSdk = 24`, `targetSdk = 35`) · ABI-split APKs (`arm64-v8a`, `armeabi-v7a`, `universal`)

## Highlights

### Playback & Streaming
- **Direct InnerTube extraction**: Opus-preferred audio streaming straight from device IP (`InnerTubeClient.kt`) with background `MediaSessionService` and lock-screen / notification controls (Prev, Play/Pause, Next, Like, Repeat).
- **Zero-wait transitions**: Background next-track preloading & `SimpleCache` audio caching (`200 MB` limit).
- **Network & offline controls**: Batch **Download All** on albums & playlists, separate **Wi-Fi** & **Mobile data** quality selectors, **Wi-Fi only downloads**, and **Offline mode**.
- **Audio tuning**: Playback speed (`0.75×` – `1.5×`), **Skip silence**, **Loudness normalization** (`LoudnessEnhancer`), system EQ shortcut, sleep timer, and a toggleable `OPUS / AAC / speed` format tag on the player.
- **Deep links**: Opens `music.youtube.com`, `youtube.com`, `m.youtube.com`, and `youtu.be` track, playlist, album, and artist links directly.

### Visual Design & Players
- **3 focused player themes**: **AxioTune** (3D cover flow + docked glass controls), **Ambient Player** (ambient sleeve + inline synced lyrics), and **Dots** (interactive 3D dot-matrix cover).
- **Shared-poster docking & Liquid Glass dock**: Continuous drag-down docking from Full Player into the frosted Mini Player (with live `1.5dp` progress hairline & artwork-extracted ambient tint) above the split Liquid Glass navigation dock.
- **Editorial browsing**: Rebuilt **Explore** tab (featured banner, muted mineral-palette genre tiles, ranked Trending), **Library** with 2×2 mosaic playlist covers, **Home** with `Listen again` + promoted **Mixed for you** shelves, **Artist/Album/Playlist** collapsing parallax heroes, and a rich quick-action track sheet.
- **Depth-driven transitions**: Subtle Z-depth scale/dim under overlays, direction-aware detail push/pop, left-edge swipe back, and tactile haptics.

### Synced Lyrics
- **Multi-provider word-by-word lyrics**: Smooth horizontal sweep, held-word soft glow, timing offset controls, native Devanagari shaping, optional **Bold font** (Inter Display), center/left alignment, and offline phonetic **Hindi romanization**.
- **Shareable Lyric Cards & Copy**: Long-press any lyric line (or tap `…`) to copy lines or render a 1080×1350 PNG card with live preview and 3 finishes (**Atelier**, **Warm Paper**, **Obsidian**).

### Settings, Stats & Widget
- **Categorized Settings hub**: Dedicated sub-pages for **Account**, **Playback & Audio**, **Lyrics**, **Appearance & Glass** (with live glass preview + collapsible Advanced tuning), **Listening Stats** (local plays, top artists, most played), **Storage & Data** (JSON Backup & Restore — never exports auth cookies), **Playback Diagnostics** (with HTTP/timeout status code guide), and **Updates & About**.
- **Home screen widget**: Rounded album artwork, **Like**, **Prev**, **Play/Pause**, and **Next** controls.

## Building & CI
```bash
gradle :app:assembleRelease :app:lintRelease --no-daemon
```
- **CI**: `.github/workflows/android-ci.yml` builds and lints on push/PR and supports optional env-driven release signing secrets (`AXIOTUNE_KEYSTORE_BASE64`, `AXIOTUNE_KEYSTORE_PASSWORD`, `AXIOTUNE_KEY_ALIAS`, `AXIOTUNE_KEY_PASSWORD`).
- **Auto-updater**: In-app updates pull from `https://api.github.com/repos/Axion-cooks/AxioTune/releases/latest` and install via `FileProvider`.

### Release Checklist
1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Run `:app:assembleRelease :app:lintRelease --no-daemon` and verify 0 lint errors and matching signing certificate SHA-256.
3. Mirror source to `AxioTune/android/`, copy `app-universal-release.apk` to `AxioTune/apk/AxioTune-universal.apk`, push, and publish a GitHub Release tagged `v<versionName>` with all 3 APKs.
