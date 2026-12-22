# LinkDrop

A minimalist, ad-free, **100% zero-login** Android media downloader built with Kotlin, Jetpack Compose, Coroutines/Flow, and MVVM + Clean Architecture.

## Highlights

- **Strict Zero-Login & Privacy**: No login screens, no WebView sign-in flows, no cookie managers, no ads, and no telemetry.
- **Minimalist Monochrome UI**: True `#000000` OLED black default (plus Light, System, and Dynamic/Material You modes), hairline dividers, tabular stats, and calm typography.
- **3-Tier Hybrid Extraction Engine** (`domain/extractor/`):
  1. **Fast-Path** (YouTube / SoundCloud / Playlists): `NewPipeExtractor` (`v0.27.1`) with an OkHttp zero-cookie downloader + direct progressive MP4/M4A streaming.
  2. **Universal Path** (1,000+ sites): `youtubedl-android` (`0.18.1` with `yt-dlp` NIGHTLY auto-update, `FFmpeg`, `-N 8` concurrent fragments, and optional `aria2c`).
  3. **Silent Fallback**: Parallel Instagram `/embed/captioned/` parser, optional user-configured Cobalt-compatible API endpoint, Open Graph extractor, and a `3.5s` invisible WebView stream interceptor (aborts instantly on login redirects).
- **Floating Share Sheet**: Translucent bottom sheet (`ACTION_SEND` & `ACTION_PROCESS_TEXT`) with live step status, quick-start escape hatch, `Video | Audio` tabs, collapsible **Subtitles & Trim** drawer, and **Playlist track picker**.
- **Smart Folders & Background Service**: Foreground `dataSync` service supporting 1–4 parallel downloads, `Movies/LinkDrop` (video) & `Music/LinkDrop` (audio) smart folders (or `Downloads/LinkDrop`), Pause/Resume/Cancel notifications, `MediaScannerConnection`, expandable raw error logs, and Room persistence.
- **Quick Settings Tile & In-App Update Checker**: One-tap tile straight into clipboard-paste fetch + optional GitHub Releases update check.

## Download

Grab the latest R8-shrunk `arm64-v8a` APK from [**Releases**](https://github.com/buildwithatif/LinkDrop/releases/latest).

> Requires Android 10+ (`minSdk 29`, `targetSdk 35`, `arm64-v8a`).

## Building from Source

```bash
# Point local.properties to your Android SDK (API 35)
echo "sdk.dir=/path/to/Android/sdk" > local.properties

# Build R8-shrunk release APK
./gradlew assembleRelease
```

Optional release signing uses environment variables: `LINKDROP_KEYSTORE_PATH`, `LINKDROP_KEYSTORE_PASSWORD`, `LINKDROP_KEY_ALIAS`, `LINKDROP_KEY_PASSWORD`.

## License

Licensed under the [**GNU General Public License v3.0 (GPL-3.0)**](LICENSE). Uses `youtubedl-android` (GPL-3.0), `FFmpeg`, `aria2c`, and `NewPipeExtractor` (GPL-3.0).
