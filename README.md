# AetherPlayer

> A flagship, zero-bloat, true `#000000` OLED Android video & music player powered by **libmpv**, **Jetpack Compose**, a **Zero-Latency GPU AI Super-Resolution Engine**, and an **Audiophile Studio DSP Sound Engine** — engineered for 120Hz butter-smooth scrolling, MX Player–style background play, hardware-backed encrypted Private Vault, and ultra-low battery draw.

[![Build & Release APK](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml/badge.svg)](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/CodeSmithBS-404/AetherPlayer?label=latest%20release&color=22D3EE)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)
[![Android API](https://img.shields.io/badge/Android-API%2026%2B-10B981?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-6366F1?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.12-22D3EE?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![libmpv](https://img.shields.io/badge/Engine-libmpv%201.5.1-A855F7)](https://github.com/midasvo/libmpv-android)

---

## Direct APK Download (R8 Release-Optimized, Updates In Place)

Download the latest automatically built, **R8 full-mode AOT release APK** (`arm64-v8a`, `armeabi-v7a`, `x86_64`, 16 KB page-size compliant):

**[⬇️ Download `AetherPlayer-release.apk` (Direct 1-Tap)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/download/latest-release/AetherPlayer-release.apk)**

Secondary link: [Browse Latest Release & Build Notes](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

**How to install / update:** Tap `AetherPlayer-release.apk` on your Android device (Android 8.0+) and allow **Install unknown apps** when prompted. All builds share the single canonical package ID `com.codesmith.aetherplayer`, auto-incrementing `versionCode`, and consistent signing so newer releases always update directly in place — or check inside **Settings → Check for Updates**.

---

## What's New in v3.0

### 1. True MX Player–Style Background Play
- **Service-Owned Singleton Engine (`AetherPlaybackEngine` + `AetherPlaybackService`):** Decouples `MPVLib` lifecycle from `PlayerActivity` (`launchMode="singleTask"`).
- **Zero-Stutter Foreground Promotion:** Tapping the **Headphones** button promotes `AetherPlaybackService` to a compliant `mediaPlayback` foreground notification FIRST, executes `vid=no` + surface detach, and returns smoothly to Library with the live **Docked Mini-Player** (zero pause or exit!).
- **Long-Press Headphones Bonus:** Toggles **Stay in Background on Home/Screen-Off** for the current video session (glowing indicator dot).
- **Full Media Notification Controls:** Previous, Rewind 10s, Play/Pause, Forward 10s, and Close (`X`). Tapping the notification restores `PlayerActivity` for background video or expands the full Audio UI for music.

### 2. Zero-Latency Video Pipeline & Real-Time GPU AI Super-Resolution
- **Persistent GPU Shader Disk Cache:** `cacheDir/mpv_shader_cache` compiles shaders once and loads in <5 ms on future launches.
- **Async Pre-Warm & Fast Rendering:** `AetherPlaybackEngine` pre-warms off the main thread at startup with `opengl-pbo=yes`, `framedrop=vo`, `video-sync=audio`, `initial-audio-sync=yes`, and fast local demuxer probing.
- **600 ms Render Watchdog:** Automatically falls back to `vo=gpu` + `hwdec=mediacodec-copy` if a GPU driver stalls on `gpu-next`/zero-copy `mediacodec`, persisting the proven profile in DataStore.
- **Instant Keyframe Scrubbing + Vertical Fine-Scrubbing:** Fast `absolute+keyframes` seek while dragging (exact on release); slide your finger upward on the seekbar to shift sensitivity (`Normal` → `Half 50%` → `Quarter 25%` → `Fine 10%`).
- **Bundled GPU AI/ML Shaders (`assets/shaders/`):**
  - **AI Auto (Smart Governor):** Picks shader tier by resolution (`≤720p` → Cinema, `1080p` → Balanced HD, `4K` → Light) and watches rolling 3s dropped frames to step down automatically for smooth 60fps.
  - **AI Balanced HD (Recommended):** `FSR.glsl` + `CAS.glsl` + `spline36` chroma scaling.
  - **AI Cinema Super-Res:** `FSRCNNX_x2_8-0-4-1.glsl` + `KrigBilateral.glsl` chroma restoration + `CAS.glsl` sharpening.
  - **AI Anime Super-Res:** `Anime4K_Restore_CNN_S.glsl` + `Anime4K_Upscale_CNN_x2_S.glsl`.
  - **Live A/B Compare:** Instant Before/After toggle inside the AI Upscale sheet.
- **Precision Scaling Defaults:** `scale=spline36` / `ewa_lanczossharp`, `dscale=mitchell`, `cscale=spline36`, `correct-downscaling=yes`, `linear-downscaling=yes`, `sigmoid-upscaling=yes`, `deband=yes`, HDR10/HLG/Dolby Vision `bt.2446a` tone-mapping, and perceptual gamut mapping.

### 3. Audiophile Studio DSP Sound Engine
- **Low-Latency Hardware Audio + SoX 20-bit Resampler:** Reads native `PROPERTY_OUTPUT_SAMPLE_RATE` / `PROPERTY_OUTPUT_FRAMES_PER_BUFFER`, sets `audio-buffer=0.1` and `resampler=soxr:precision=20`, and applies clean surround-to-stereo downmixing (`ad-lavc-downmix=yes`, `audio-normalize-downmix=no`).
- **5 One-Tap Studio DSP Presets** (validated `lavfi` filtergraphs with trailing brickwall `alimiter`):
  1. **Studio Pure** — Flat reference + SoX 20-bit resampling
  2. **Cinema Spatial** — `bs2b` headphone crossfeed + `extrastereo` wide stage + warm bass
  3. **Vocal Clarity Pro** — Speech presence EQ + gentle leveling + low-rumble high-pass
  4. **Deep Bass & Crisp HD** — Sub-bass shelf + crisp treble air + anti-clipping limiter
  5. **Night Mode** — Dynamic `dynaudnorm` leveler for late-night movies
- **Pro Controls:** Center **Dialogue Boost (`+3/+6 dB`)**, **Bass Boost**, **Soundstage Width**, interactive **10-Band Parametric EQ** with smooth curve preview & custom preset saving, **200% soft-clipped boost**, and per-Bluetooth-device Auto Lip-Sync memory.

### 4. Obsidian Cinema Material 3 UI, Adaptive Icon & Power Features
- **Pixel-Perfect Adaptive Launcher Icon:** Edge-to-edge obsidian radial gradient (`#12182B` → `#05070D`) + folded cyan→indigo→violet prism "A" centered strictly inside the `x=[24..84], y=[24..84]` safe zone, monochrome layer, and supersampled `mdpi`–`xxxhdpi` legacy PNG fallbacks.
- **Layered OLED Surfaces:** `#000000` canvas, `#0D1017` / `#151A26` / `#1E2536` tonal surfaces, whisper-thin `white @ 6%` hairlines, Floating Pill Bottom Navigation, **List / 2-Column Poster Grid** switcher, **3-dot Quick Action Menu** (Play, Play as Audio, Queue, File Info, Delete), and **Quick-Resume FAB**.
- **Power Tools:** **Scene Bookmarks** (Room DB v4), **Smart Local Auto-Subtitle Discovery** (same folder + `Subtitles/` + `Subs/`), **Binge-Watch & Music Queue** (reorder, remove, Shuffle, Loop One/All), **Sleep Timer with 5-second audio fade-out**, **Codec & Thermal Inspector** (dropped frames + battery temperature warning), `28dp` gesture edge dead-zone, marquee titles, and Screen Lock in top bar.
- **Encrypted Private Vault:** Hardware-backed `AES-256-GCM` envelope + seekable `AES-256-CTR` `.vlt` storage, `127.0.0.1` token-gated HTTP Range streaming (zero plaintext on disk), `MediaStore.createDeleteRequest()`, `FLAG_SECURE`, auto-lock, and Unhide/Export.

---

## Build & Test From Source

```bash
git clone https://github.com/CodeSmithBS-404/AetherPlayer.git
cd AetherPlayer
./gradlew testDebugUnitTest lintDebug assembleRelease
```

The R8-optimized release APK is written to:
```
app/build/outputs/apk/release/app-release.apk
```

---

## License Note

This project bundles [`io.github.midasvo:libmpv`](https://github.com/midasvo/libmpv-android), whose prebuilt native binaries (`libmpv.so`, FFmpeg, and linked GPL components) are effectively licensed under **GPL-3.0-or-later**.
