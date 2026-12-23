# AetherPlayer

> An ultra-fast, zero-bloat, true `#000000` OLED Android video player powered by **libmpv** and **Jetpack Compose** — engineered for universal format compatibility, hardware-first decoding, rock-solid A/V sync, and minimal battery drain.

[![Build Debug APK](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml/badge.svg)](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/CodeSmithBS-404/AetherPlayer?label=latest%20debug&color=00E5FF)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)
[![Android API](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.12-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![libmpv](https://img.shields.io/badge/Engine-libmpv%201.5.1-00E5FF)](https://github.com/midasvo/libmpv-android)

---

## Direct APK Download

Download the latest automatically built universal debug APK (`arm64-v8a`, `armeabi-v7a`, `x86_64`, 16 KB page-size compliant):

**[⬇️ Download `AetherPlayer-debug.apk` (Direct 1-Tap)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/download/latest-debug/AetherPlayer-debug.apk)**

Secondary link: [Browse Latest Release & Build Notes](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

**How to install:** Tap the downloaded `AetherPlayer-debug.apk` file on your Android device (Android 8.0+) and allow **Install unknown apps** when prompted.

---

## Features (Full v1.0 — Phases 1–4 Complete)

### Phase 1 — Universal Core Engine & Instant OLED Library
- **True `#000000` OLED Material 3 UI:** Edge-to-edge dark theme with selectable OLED accents (`Cyan`, `Emerald`, `Amber`, `Crimson`, `Violet`, `System Dynamic`).
- **Scoped Storage & Intents:** Android 13+/14+ (`READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`), legacy API 26–32 fallback, and `ACTION_VIEW` filters for MKV, MP4, WebM, MOV, TS, M2TS, AVI, FLV, and HTTP/HTTPS streams.
- **Fast Local Library:** Off-main-thread `MediaStore` scanner with foreground-only `ContentObserver` (`ON_START` → `ON_STOP`), **Continue Watching** carousel, **Folders** / **Series** / **All Videos** tabs, persistent sort chips, bounded Coil 3 thumbnail cache (15% RAM / 64 MB disk), and instant **Room SQLite FTS4** search.
- **`libmpv` Zero-Copy Engine:** Prebuilt `io.github.midasvo:libmpv:1.5.1` (`mpv 0.42.0`, `FFmpeg 9.1`, `libass 0.17.5`, `libplacebo 7.387.0`, `dav1d 1.5.5`) on `SurfaceView` with `hwdec=mediacodec,mediacodec-copy`, `ao=audiotrack` matched to `PROPERTY_OUTPUT_SAMPLE_RATE`, seekable `local://` ContentResolver fallback, and per-video Room DB playback persistence.

### Phase 2 — True Zero-Video Background Play & Precision Gestures
- **Zero-Video Background Play (`AetherPlaybackService`):** Compliant Foreground `MediaSessionService` (`foregroundServiceType="mediaPlayback"`): records active `vid`, sets `vid=no`, detaches `SurfaceView` on background / `ACTION_SCREEN_OFF`, acquires `PARTIAL_WAKE_LOCK` only while playing, auto-stops after configurable idle timeout (default 3 min), handles `AudioFocus` (duck / pause on calls) and `ACTION_AUDIO_BECOMING_NOISY` (headphone disconnect), exposes lock-screen/Bluetooth AVRCP controls, and re-syncs video to live audio on return.
- **Precision Gesture Engine (24dp Edge Rejection):**
  - Left vertical swipe: Hardware brightness down to an **ultra-dim OLED night veil** below minimum system brightness.
  - Right vertical swipe: System volume + seamless **200% soft-clipped boost** (`alimiter`).
  - Horizontal swipe: Precision scrubbing with live delta readout (`18:40 (+00:25)`).
  - Double-tap Left/Right: Stackable customizable seek intervals (`5s / 10s / 15s / 30s`).
  - Long-press: Hold for instant **2.0x speed** (configurable `1.5x–3.0x`) with floating badge.
  - Pinch-to-Zoom: Fluid `50%–400%` video zoom with live readout.
- **Display Refresh-Rate Matching** (`Surface.setFrameRate()` API 30+), **Smart Screen Lock** (Standard + Kids Lock), and **Picture-in-Picture (PiP)** with Play/Pause and ±10s `RemoteAction` controls.

### Phase 3 — Pro Audio, Dual Subtitles & Cinema Pipeline
- **Per-Bluetooth-Device Auto Lip-Sync Profiles:** `AudioDeviceCallback` detects active output switches (A2DP / BLE / SCO / Wired / Speaker) and automatically applies your saved millisecond `audio-delay` profile.
- **Pro Audio Suite:** **Night Mode (Dialogue Boost)** via `dynaudnorm`, **Single-Earbud Mono Downmix**, **10-Band Equalizer**, 200% soft-clipped volume boost, and live `+/- ms` lip-sync slider.
- **Ultimate Subtitle Engine (`libass`):** **Dual Subtitles** (primary + secondary simultaneously), `.ass`/`.ssa`/`.srt`/`.vtt` styling & charset repair (`auto`, `UTF-8`, `cp1252`, `UTF-16`, `Shift-JIS`, `ISO-8859-1`, `cp1251`, `cp1256`), live `+/- 50ms` delay nudge, and external subtitle file picker.
- **Cinema Visual Pipeline:** On-the-fly **Quality (`vo=gpu-next` + `libplacebo` HDR tone-mapping + Spline scaling + optional Debanding)** vs **Battery-Saver (`vo=gpu`)** toggle + real-time **Video Equalizer** (Brightness, Contrast, Saturation, Gamma, Hue).
- **Smart Playback Tools:** **Smart TV Series/Season Auto-Grouping** (`S01E02`, `1x02`, `Episode 04`), **MKV Intro/Outro Chapter Skip** floating 5s chip, **Frame-by-Frame Stepping**, **Clean Screenshot Capture** (with/without subtitles saved to `Pictures/AetherPlayer`), **A-B Loop**, **Fine Speed (`0.25x–4.0x`)**, and **Sleep Timer** (minutes or End of Video).

### Phase 4 — Network Streaming, Biometric Vault, Shaders & Settings
- **Network Streaming Tab:** Direct URL player (`http://`, `https://`, `rtsp://`, `ftp://`, `smb://`), saved servers with configurable RAM read-ahead cache (`32–256 MB`), live **SMB2/3 browsing & random-access `smb://` streaming** (`smbj`), and live **WebDAV PROPFIND** directory browsing.
- **Biometric Private Vault:** `BiometricPrompt` lock screen (`BIOMETRIC_STRONG | BIOMETRIC_WEAK | DEVICE_CREDENTIAL`), app-private `.nomedia`-isolated storage (`allowBackup="false"`), SAF video import, direct playback, delete, and automatic lock on app exit.
- **Custom GLSL Shader Loader:** Load persistent `.glsl` / `.hook` shaders (e.g., Anime4K / adaptive sharpening, off by default for battery life).
- **Full Settings Hub:** Controls OLED accent colors, decoder mode (`HW+` / `HW Copy` / `SW`), rendering pipeline, audio backend (`AudioTrack` / `OpenSL ES`), Bluetooth lip-sync profiles, background-play policy, gestures, subtitle styling/charset, GLSL shaders, and network cache.

---

## Architecture & Tech Stack

**Pattern:** Single-activity (`FragmentActivity`) MVVM with Jetpack Compose Navigation, unidirectional `StateFlow`, and strictly off-main-thread I/O (`Dispatchers.IO` / `Dispatchers.Default`).

| Layer | Technology | Version / Configuration |
| :--- | :--- | :--- |
| Language & Build | Kotlin / AGP / Gradle | Kotlin `2.5.0`, AGP `9.5.3` (built-in Kotlin), Gradle `9.9.4`, KSP `2.3.16` |
| UI & Theme | Jetpack Compose + Material 3 | Compose BOM `2026.12.00`, Edge-to-Edge, True `#000000` OLED Dark |
| Playback Engine | `io.github.midasvo:libmpv` | `1.5.1` (`mpv 0.42.0`, `FFmpeg 9.1`, `libass 0.17.5`, `libplacebo 7.387.0`, `dav1d 1.5.5`) |
| Local Database | Room + SQLite FTS4 | `2.8.5` (`videos`, `videos_fts`, `video_playback_state`) |
| Preferences | DataStore Preferences | `1.2.1` |
| Thumbnails | Coil 3 (`coil-video`) | `3.7.0` (bounded 15% RAM / 64 MB disk cache) |
| Background Media | AndroidX Media3 Session | `1.11.2` (`MediaSessionService` + `SimpleBasePlayer` bridge) |
| Network / SMB | `com.hierynomus:smbj` + WebDAV | `0.15.0` (custom `smb://` `MpvStream`) + `PROPFIND` XML browser |
| Security / Vault | AndroidX Biometric | `1.1.0` (`BiometricPrompt` + `.nomedia` isolation) |
| Target SDKs | Android | `minSdk 26` (Android 8.0), `compileSdk 37.2`, `targetSdk 37` |
| Native ABIs | Uncompressed, 16 KB aligned | `arm64-v8a`, `armeabi-v7a`, `x86_64` |

---

## Build From Source

**Requirements:** JDK 21, Android SDK **37.2** (`platforms;android-37.2`), and Build-Tools **37.0.0**.

```bash
git clone https://github.com/CodeSmithBS-404/AetherPlayer.git
cd AetherPlayer
./gradlew assembleDebug
```

Build the R8-shrunk release APK (debug-key signed for local testing):
```bash
./gradlew assembleRelease
```

---

## License Note

This project bundles [`io.github.midasvo:libmpv`](https://github.com/midasvo/libmpv-android), whose prebuilt native binaries (`libmpv.so`, FFmpeg, and linked GPL components) are effectively licensed under **GPL-3.0-or-later**. Corresponding source releases are published alongside each `libmpv` release.
