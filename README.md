# LinkDrop

A lightweight, ad-free, **100% zero-login** personal Android media downloader built with Kotlin, Jetpack Compose, Material 3 (Material You dynamic color), MVVM + Clean Architecture, and Coroutines/Flow.

## Features

- **Strict Privacy & Zero-Login**: No login screens, no WebView sign-in flows, no cookie managers, no ads, and no telemetry.
- **3-Tier Zero-Login Extraction Engine** (`domain/extractor/`):
  1. **Fast-Path** (YouTube / SoundCloud): `NewPipeExtractor` (`v0.27.1`) with an OkHttp zero-cookie downloader.
  2. **Universal Path** (Instagram, X/Twitter, Facebook, Reddit, Vimeo, TikTok, 1,000+ sites): `youtubedl-android` (`yt-dlp` `0.18.1` + `FFmpeg` + `aria2c`).
  3. **Silent Fallback**: Optional user-configured Cobalt-compatible API endpoint, Open Graph / Twitter stream HTML parser, and a short-lived invisible WebView `.mp4`/`.m3u8` stream interceptor (6-second timeout, no login).
- **Floating Share Sheet (`ShareActivity`)**: Translucent Material 3 `ModalBottomSheet` supporting `ACTION_SEND` and `ACTION_PROCESS_TEXT`, shimmer loading skeleton, deduplicated audio (`MP3 320k`, `M4A Best`) & video (`360p`–`1440p/4K Best`) chips, Fast Download toggle, and instant enqueue.
- **Accelerated Background Downloads (`DownloadService`)**: `dataSync` foreground service supporting 1–4 parallel downloads, optional `aria2c` (`-x 8 -k 1M`) turbo speed, FFmpeg merging/thumbnail embedding, rich progress notifications with Pause/Resume/Cancel, `MediaScannerConnection` gallery indexing into `Downloads/LinkDrop`, and Room persistence.
- **Modern UI & Quick Settings Tile**:
  - **Home**: Focus-only clipboard detection card, URL input with Paste/Clear/Fetch, supported platforms, and recent downloads.
  - **Downloads**: Segmented `Active | Completed | Failed` filter with live progress, FileProvider open/share/delete, and 1-tap retry.
  - **Settings**: `yt-dlp` NIGHTLY updater, default video/audio quality, turbo speed (`aria2c`), auto-download mode, playlist toggle, concurrency slider, and optional Cobalt fallback API URL/key (blank by default).
  - **Quick Settings Tile**: Opens LinkDrop straight into clipboard-paste fetch mode.

## Download APK

Grab the latest prebuilt `arm64-v8a` APK from the [**Releases**](../../releases) page.

> **Target**: Android 10+ (`minSdk 29`, `targetSdk 35`), optimized for `arm64-v8a` devices (e.g., Samsung Galaxy S25 Ultra).

## Building from Source

1. Install **JDK 17+** and the **Android SDK** (API 35).
2. Point `local.properties` to your SDK path:
   ```properties
   sdk.dir=/path/to/Android/sdk
   ```
3. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
4. The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## License

Built for personal use. Uses open-source libraries including `youtubedl-android` (GPL-3.0), `FFmpeg`, `aria2c`, and `NewPipeExtractor` (GPL-3.0).
