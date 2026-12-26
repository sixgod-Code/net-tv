# SixGod TV

> Lightweight, zero-ad, native Android IPTV player powered by **Media3 ExoPlayer** — engineered for instant GitHub M3U/TXT playlist aggregation, automatic multi-line failover, full-screen cinema gestures, and Android Picture-in-Picture (PiP).

---

## Highlights

- **Parallel GitHub M3U & TXT Aggregation**: Fetches multiple public/custom M3U (`#EXTM3U`) and Diyp/TVBox TXT (`Group,#genre#`) playlists concurrently, deduplicates channels, and merges all backup stream URLs under each channel.
- **6.5s Watchdog & Auto-Failover**: Automatically skips broken, timed-out, or stalled stream URLs to the next backup line, and remembers the last working stream URL per channel for instant startup next time.
- **IPv4-First Network Hygiene**: Optional 1-tap IPv6 literal URL filter (`http://[...]`) for IPv4-only LANs, plus offline-first local JSON playlist caching for sub-second cold starts.
- **Phone-First Cinema UX + TV D-Pad Ready**:
  - **Portrait**: 16:9 video canvas + pinned `PiP` & `Fullscreen` buttons + instant channel search + scrollable group tabs + `★ Favorites`.
  - **Landscape Fullscreen**: Edge-to-edge immersive view, left-side brightness gesture, right-side volume gesture, double-tap play/pause, aspect ratio cycling (`Fit` / `Zoom` / `Fill`), and non-blocking slide-over channel drawer.
  - **Native Picture-in-Picture (PiP)**: Shrinks seamlessly into a floating 16:9 window when pressing Home on Android 8+.
- **Multi-Subscription Custom Manager**: Paste any number of custom M3U / TXT URLs (one per line) and either replace or merge them alongside built-in presets.
- **Broad Android Compatibility**: Built with pure XML Views + Media3 `1.5.1` (`minSdk = 23` / Android 6.0+, `targetSdk = 35`), tiny ~7.5 MB APK with zero ad SDKs or telemetry.

---

## Built-in Playlist Presets

| Preset | Sources Included |
| :--- | :--- |
| **All-in-One (Default)** | Guovin IPv4 dual-source + `iptv-org` HK / TW / JP / KR / Movies / Sports / Documentary / News |
| **Domestic IPv4 Only** | Guovin GitHub Pages IPv4 + Guovin Raw IPv4 |
| **Global Countries** | `iptv-org` US / UK / JP / KR / HK / TW / Global Chinese |
| **Custom Multi-URL** | Any user-supplied M3U / M3U8 / TXT URLs (supports multi-line merge) |

> **Disclaimer**: This project is an open-source media player client only. It does not host, redistribute, or control any video streams. All built-in presets point solely to publicly available third-party open-source index repositories (`iptv-org/iptv`, `Guovin/iptv-api`).

---

## Build from Source

Requirements: **JDK 17**, **Android SDK (API 35)**, **Gradle 8.10+**.

```bash
# 1. Configure Android SDK path
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# 2. Build Release APK
gradle assembleRelease --no-daemon

# Output APK:
# app/build/outputs/apk/release/app-release.apk
```

Prebuilt APKs are available on the [Releases](https://github.com/sixgod-Code/sixgod-tv/releases) page.

---

## Tech Stack

- **Language**: Kotlin 2.0.21
- **Media Engine**: AndroidX Media3 ExoPlayer (`1.5.1` — HLS, RTSP, HTTP/HTTPS progressive with cross-protocol redirects)
- **Concurrency**: Kotlin Coroutines (`Dispatchers.IO` parallel playlist fetching)
- **UI**: Pure AndroidX Views, RecyclerView, Material Components (zero Compose overhead for low-RAM devices)

---

## License

[MIT](LICENSE)
