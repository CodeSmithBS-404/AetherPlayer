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

**[Download `AetherPlayer-debug.apk` (Direct 1-Tap)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/download/latest-debug/AetherPlayer-debug.apk)**

Secondary link: [Browse Latest Release & Build Notes](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

**How to install:** Tap the downloaded `AetherPlayer-debug.apk` file on your Android phone (Android 8.0+) and allow **Install unknown apps** for your browser or file manager when prompted.

---

## Features

### Implemented (Phase 1)

- **True `#000000` OLED Material 3 UI:** Edge-to-edge dark theme preserving pure `#000000` backgrounds even with Material You Dynamic Color accent blending (`AetherTheme`).
- **Fast Local Library & Permissions:**
  - Android 13+/14+ scoped media permissions (`READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`) and legacy storage fallback (`READ_EXTERNAL_STORAGE`, `maxSdkVersion="32"`).
  - External `ACTION_VIEW` intent handling for `.mkv`, `.mp4`, `.webm`, `.mov`, `.ts`, `.m2ts`, `.avi`, `.flv`, and generic `video/*` files.
  - Off-main-thread `MediaStore` scanner (`Dispatchers.IO`) with foreground-only `ContentObserver` registration (`ON_START` → `ON_STOP`).
  - **Continue Watching** horizontal carousel with remaining-time and progress indicators plus resolution/container badges (`4K`, `1080p`, `MKV`, `MP4`).
  - **Folders** and **All Videos** tabs with persistent sort options (`Newest`, `Name`, `Longest`, `Largest`) stored in DataStore Preferences.
  - **Instant SQLite FTS4 Search:** Debounced full-text prefix search across titles, filenames, and folder names backed by Room's content-synced `videos_fts` virtual table.
  - Bounded Coil 3 video thumbnail cache (15% memory cap, 64 MB disk cap) using `VideoFrameDecoder`.
- **Universal Native Playback Engine (`libmpv`):**
  - Prebuilt `io.github.midasvo:libmpv:1.5.1` bundling **mpv 0.42.0**, **FFmpeg 9.1**, **libass 0.17.5**, **libplacebo 7.387.0**, and **dav1d 1.5.5** — zero external codec packs required.
  - **Zero-copy `SurfaceView`** rendering (never `TextureView`) with early `surfaceCreated` buffering to prevent cold-start attach races.
  - **Hardware-first decoding:** `hwdec=mediacodec,mediacodec-copy`, `hwdec-codecs=all` — keeps video on the low-power MediaCodec ASIC independently of software audio decoding (AC3/EAC3/DTS/TrueHD/Opus/FLAC).
  - **Zero-delay audio baseline:** `ao=audiotrack`, `video-sync=audio`, `audio-pitch-correction=yes`, matched to Android's hardware `PROPERTY_OUTPUT_SAMPLE_RATE`.
  - Direct POSIX file path playback when readable, with a custom seekable `local://` `ContentResolver` + `FileChannel` stream protocol fallback for scoped-storage `content://` URIs.
  - Native `.ass`/`.ssa` styling preservation (`sub-ass-override=no`, `sub-auto=fuzzy`).
- **Floating Frosted-Glass Player HUD:**
  - Safe-inset-aware translucent pill controls with auto-hide and immersive system bars.
  - Live mini **Decoder & FPS Pill** (e.g., `HW • 24fps` or `SW`).
  - Isolated leaf `ChapterAwareSeekBar` composable with overlaid MKV chapter tick marks (stops observing `time-pos` when the HUD hides to eliminate idle recomposition).
  - **Audio Track**, **Subtitle Track**, and **Chapters** modal bottom sheets.
  - **Aspect Ratio** cycling (`Fit`, `Fill`, `Crop`, `16:9`, `21:9`, `Stretch`) and **Orientation** toggle without tearing down the Activity or `SurfaceView`.
- **Per-Video Room DB Persistence:** Saves exact resume timestamp (auto-resets past 98%), audio track, subtitle track, audio/subtitle delays, aspect mode, and playback speed per video — persisted on an application-scoped IO coroutine so teardown never drops state.
- **Release Optimization & 16 KB Alignment:** R8 full shrinking/obfuscation enabled in release builds, `useLegacyPackaging = false` for uncompressed 16 KB-aligned `.so` packaging, and 32-bit `x86` excluded.

### Roadmap (Phases 2–4)

- [ ] **Phase 2:** True Zero-Video Background Play (`MediaSessionService` + `vid=no` decoder shutdown + surface detach/re-attach + lockscreen/Bluetooth controls + auto idle release)
- [ ] **Phase 2:** Precision Gesture Engine (24dp edge rejection, ultra-dim OLED night brightness, 200% soft-clipped volume boost with `alimiter`, horizontal scrubbing, stackable double-tap seek, hold-for-2x speed, pinch-to-zoom)
- [ ] **Phase 2:** Display Refresh-Rate Matching (`Surface.setFrameRate()` API 30+), Screen Lock / Kids Lock, and Picture-in-Picture (PiP)
- [ ] **Phase 3:** Per-Bluetooth-Device Auto Lip-Sync Profiles (`AudioDeviceCallback`)
- [ ] **Phase 3:** Pro Audio Suite — Night Mode (Dialogue Boost), Single-Earbud Mono Downmix, 10-Band EQ, and live audio/subtitle delay nudges
- [ ] **Phase 3:** Dual Subtitles (bottom + top) with styling controls, charset repair, and external subtitle picker
- [ ] **Phase 3:** Quality vs Battery-Saver Pipeline (`vo=gpu-next` `libplacebo` HDR10/HLG/Dolby Vision tone-mapping & debanding toggle)
- [ ] **Phase 3:** Smart TV Series/Season Auto-Grouping, Intro/Outro Chapter Skip chip, Frame-by-Frame Stepping, Screenshot Capture, A-B Loop, Fine Speed Control, and Sleep Timer
- [ ] **Phase 4:** Network Streaming (SMB/LAN, WebDAV, FTP, Direct URL with smart RAM read-ahead cache)
- [ ] **Phase 4:** Biometric Private Vault (`.nomedia` isolation), Custom GLSL Shader Loader (e.g., Anime4K), and full Settings Hub

---

## Architecture & Tech Stack

**Pattern:** Single-activity MVVM with Jetpack Compose Navigation, unidirectional `StateFlow`, and strictly off-main-thread I/O (`Dispatchers.IO` / `Dispatchers.Default`).

| Layer | Technology | Version / Configuration |
| :--- | :--- | :--- |
| Language & Build | Kotlin / AGP / Gradle | Kotlin `2.5.0`, AGP `9.5.3` (built-in Kotlin), Gradle `9.9.4`, KSP `2.3.16` |
| UI & Theme | Jetpack Compose + Material 3 | Compose BOM `2026.12.00`, Edge-to-Edge, True `#000000` OLED Dark |
| Playback Engine | `io.github.midasvo:libmpv` | `1.5.1` (`mpv 0.42.0`, `FFmpeg 9.1`, `libass 0.17.5`, `libplacebo 7.387.0`, `dav1d 1.5.5`) |
| Local Database | Room + SQLite FTS4 | `2.8.5` (`videos`, `videos_fts`, `video_playback_state`) |
| Preferences | DataStore Preferences | `1.2.1` |
| Thumbnails | Coil 3 (`coil-video`) | `3.7.0` (bounded 15% RAM / 64 MB disk cache) |
| Background Media | AndroidX Media3 Session | `1.11.2` (staged for Phase 2 `MediaSessionService`) |
| Target SDKs | Android | `minSdk 26` (Android 8.0), `compileSdk 37.2`, `targetSdk 37` |
| Native ABIs | Uncompressed, 16 KB aligned | `arm64-v8a`, `armeabi-v7a`, `x86_64` |

### Key Battery & A/V Sync Principles
- **Zero-copy rendering:** `SurfaceView` hands hardware decoder frames straight to SurfaceFlinger with no GPU texture-copy tax.
- **Independent decode paths:** Video decoding stays on MediaCodec hardware even when surround audio decodes in FFmpeg software.
- **Zero idle recomposition & drain:** Progress observation pauses completely when the HUD hides; `MediaStore` observers unregister on `ON_STOP`; zero ads, analytics, or background polling services.

---

## Build From Source

**Requirements:** JDK 21, Android SDK **37.2** (`platforms;android-37.2`), and Build-Tools **37.0.0** (or a recent Android Studio release).

```bash
git clone https://github.com/CodeSmithBS-404/AetherPlayer.git
cd AetherPlayer
./gradlew assembleDebug
```

The compiled debug APK is written to:
```
app/build/outputs/apk/debug/app-debug.apk
```

To build the R8-shrunk release APK (currently signed with the debug key for local testing):
```bash
./gradlew assembleRelease
```

---

## License Note

This project bundles [`io.github.midasvo:libmpv`](https://github.com/midasvo/libmpv-android), whose prebuilt native binaries (`libmpv.so`, FFmpeg, and linked GPL components) are effectively licensed under **GPL-3.0-or-later**. Corresponding source releases are published alongside each `libmpv` release.
