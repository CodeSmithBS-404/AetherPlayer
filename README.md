# AetherPlayer

> A flagship, zero-bloat, true `#000000` OLED Android video & music player powered by **libmpv**, **Jetpack Compose**, a **Zero-Latency Video Engine**, optional **GPU AI Super-Resolution**, and a **rock-solid Studio Audio DSP Suite** — engineered for 120Hz butter-smooth scrolling, MX Player–style background play, permanent disk thumbnails, hardware-backed encrypted Private Vault, and ultra-low battery draw.

[![Build & Release APK](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml/badge.svg)](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/CodeSmithBS-404/AetherPlayer?label=latest%20release&color=22D3EE)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)
[![Android API](https://img.shields.io/badge/Android-API%2026%2B-10B981?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-6366F1?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.12-22D3EE?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![libmpv](https://img.shields.io/badge/Engine-libmpv%201.5.1-A855F7)](https://github.com/midasvo/libmpv-android)

---

## Direct APK Download (Always Serves Latest Versioned Release)

Download the latest automatically built, **R8 full-mode AOT release APK** (`arm64-v8a`, `armeabi-v7a`, `x86_64`, 16 KB page-size compliant):

**[⬇️ Download `AetherPlayer-release.apk` (Direct 1-Tap Latest)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest/download/AetherPlayer-release.apk)**

Secondary link: [Browse All Releases & Build Notes](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

**How to install / update:** Tap `AetherPlayer-release.apk` on your Android device (Android 8.0+) and allow **Install unknown apps** when prompted. Every build shares the single canonical package ID `com.codesmith.aetherplayer`, auto-incrementing `versionCode`, and consistent signing so newer builds always update directly in place — or check inside **Settings → Check for Updates**.

---

## What's New in v2.2

- **Zero-Reset Screen-Lock & Instant Auto-Resume:** Singleton `AetherPlaybackEngine` keeps `libmpv` alive across screen locks (`ACTION_PAUSE_DETACH` stops only the notification — never calls `releaseEngine()`), tracks `wasPlayingBeforeScreenOff`, re-attaches `SurfaceView` without ever reloading `activeMediaUri`, and auto-resumes playback instantly (toggle in **Settings → Auto-Resume After Screen Unlock**, default `ON`). Library resume sets `start` directly before `loadfile` for Frame-1 seeking, with periodic 5-second Room DB position saves.
- **Signature Thick-Bar Frosted Pill Player HUD:** Restored `#B80B101B` frosted capsules with `13dp` rounded progress track, glowing `4dp × 24dp` vertical cyan scrub indicator, clean chapter ticks only when embedded chapters exist, 3 separated top pills, dark circular center buttons, split bottom action pills, and automatic subtitle safe-zone lifting (`sub-margin-y = 150`).
- **Bottom-Up Vertical Volume & Brightness Capsules:** Right-edge Volume/Boost (`0–100%` cyan, `101–200%` amber) and left-edge Brightness bars fill upward from the bottom with clear label + percentage text (`Volume 85%`, `Boost 142%`) and hardware Volume key support.
- **Two-Tier Folder Header & Natural Episode Sorting:** Full readable folder names (`18sp` SemiBold, never crushed to `Sea...`) with a dedicated compact Sort/View/Refresh toolbar strip below, balanced `14.5sp`/`11.5sp` card typography, and allocation-free `NaturalSortComparator` (`S01E01`…`S01E09`…`S01E10`, `Episode 2` < `Episode 10`).
- **3-Tier Resilient Thumbnail Pipeline:** `MediaMetadataRetriever` mid-video `18%` frame (rejecting pure-black fade-ins with `35%` retry) → `ContentResolver.loadThumbnail` (API 29+) → keyframe-0 fallback, saved permanently in `filesDir/thumb_cache/` with instant `readyPaths` Compose updates and subtle folder item-count corner badges.
- **Full Subtitles Hub + Online Search & 1-Tap Download:** 2-tab sheet (**Tracks & Style** + **Download Online**) supporting OpenSubtitles REST API v1 (with 64-bit moviehash timing match), SubDL API, automatic `.zip`/`.gz` extraction into `filesDir/downloaded_subs/`, Room DB persistence (`external_sub_path`), API key testing in Settings, and Browser fallback.
- **Complete Adaptive Launcher Icon:** Deep midnight-indigo gradient + symmetrical **Cinema Play Triangle inside a broken orbital soundwave ring** (cyan → sky → violet) strictly within the `66×66 dp` adaptive safe zone with matching monochrome & supersampled `mdpi`–`xxxhdpi` legacy PNGs.

## Previous Highlights (v2.1 Stabilization)

### 1. Guaranteed Clean Sound (Zero Silent Videos)
- Removed uncompiled Android `libmpv` filters (`soxr`, `bs2b`) and forced sample-rate overrides that could silently mute audio.
- Clean startup audio defaults: `ao=audiotrack,opensles`, `aid=auto`, `mute=no`, `volume=100`, `volume-max=200`, `af=""` (**Pure Direct** default), `audio-channels=stereo`, `audio-pitch-correction=yes`.
- Proper Android `AudioFocusRequest` handling before unpausing, direct system `STREAM_MUSIC` volume (`0%–100%`) with optional soft-clipped `mpv` boost (`101%–200%` + trailing `alimiter`), and automatic `af=""` recovery on filter error.

### 2. Zero-Snapback Video & Audio Seekbars
- Decoupled local drag state (`isUserSeeking`, `dragPreviewSeconds`, `seekLockUntilMs` **450 ms settle lock**) so incoming `mpv` `time-pos` ticks never snap the slider thumb back during or after seeking.
- Strict seconds (`Double`) seeking with throttled 120 ms `absolute+keyframes` drag scrubbing and exact `absolute+exact` seek on release — applied identically to **both Video and Music players**.

### 3. Frosted-Pill HUD, Vertical Sliders & YouTube-Style UX
- Restored dark translucent frosted-pill top bar (`[← Home | Clean Title]`, `[• HW • 24fps]`, `[Headphones | PiP | Lock]`), crisp dark circular center controls (`56dp` Rew 10s, `72dp` Play/Pause with glowing cyan ring, `56dp` Fwd 10s), and frosted bottom seekbar + action dock.
- Floating **left vertical Brightness capsule** and **right vertical Volume / Boost capsule** (cyan `0–100%`, amber `101–200%`) triggered by swipe or hardware Volume Up/Down keys — never overlapping Play/Pause.
- Tappable current chapter title above the seekbar, chapter divider notches, **Chapters & Bookmarks sheet** with Prev/Next Chapter buttons, animated double-tap seek ripples (`« 10s` / `10s »`), hold-anywhere `2.0x` pill, slide-up fine scrubbing (`0.5x` / `0.25x`), pinch-to-fill zoom toast, 5s Up Next countdown, and optional **Ambient Mode** edge glow (off by default for True OLED `#000000`).

### 4. Instant Startup & Permanent Disk Thumbnail Cache
- **`PersistentThumbnailRepository`** permanently saves `360×202` JPEGs in `filesDir/thumb_cache/` and album art in `filesDir/album_art_cache/` (atomic `.tmp` → rename, max 2 concurrent IO workers, paused during rapid list flings) so thumbnails load in `<2 ms` on every app open without re-decoding `content://` URIs.
- Removed blocking `MPVLib.create()` from `Application.onCreate()`, added `MediaStore.getVersion()` diff-check before rescanning, and defaulted playback to `vo=gpu` + `hwdec=mediacodec,mediacodec-copy` + `glsl-shaders=""` for instant Frame 1 startup (optional **AI Upscale** shaders still available on demand with persistent `filesDir/mpv_shader_cache`).
- Single-line crisp `Aether` header wordmark (never wraps) and clean folder preview thumbnails without oversized center icons.

### 5. Complete Music / Audio Player & MX-Style Background Play
- Full Music library sub-tabs (**Songs**, **Folders**, **Albums**, **Artists**) sorted by the Global Sort setting, persistent album art cache, synced `.lrc` lyrics, queue reordering, Shuffle / Repeat, Sleep Timer with 5s fade-out, and clean Video ↔ Audio handoff (`vid=auto` reset + `AudioFocusRequest`).
- **Strict Background Play rules:** Music auto-plays in the background seamlessly; Videos only enter zero-video background play (`vid=no` + detached surface + foreground `MediaSessionService`) when explicitly armed via the **Headphones** button.

---

## Core Architecture & Features
- **Universal `libmpv` 1.5.1 Playback:** MKV, MP4, WebM, MOV, TS, AVI, FLV, 10-bit HEVC, AV1, VP9, AC3, EAC3, DTS, TrueHD, Opus, FLAC, and styled `.ass`/`.ssa` subtitles with auto-discovery in `Subs/` / `Subtitles/`.
- **Optional GPU AI/ML Super-Resolution (`assets/shaders/`):** `FSR.glsl`, `CAS.glsl`, `FSRCNNX_x2_8-0-4-1.glsl`, `KrigBilateral.glsl`, `Anime4K_Restore_CNN_S.glsl`, and `Anime4K_Upscale_CNN_x2_S.glsl` with **AI Auto Smart Governor** and live A/B compare.
- **Studio Audio DSP Presets:** Pure Direct (default), Cinema Spatial, Vocal Clarity Pro, Deep Bass & Crisp HD, Night Mode, 10-Band EQ, Dialogue Boost, and per-Bluetooth-device Auto Lip-Sync memory.
- **DSA Performance Core (`core/dsa/`):** Prefix Trie instant search, O(1) LRU Cache, Top-K Min-Heap Continue Watching, single-pass Folder/Series Graph Index, Sliding Window Ring Buffer, and memoized Global Sort.
- **Encrypted Private Vault:** Hardware-backed `AES-256-GCM` envelope + seekable `AES-256-CTR` `.vlt` storage, `127.0.0.1` token-gated HTTP Range streaming, `MediaStore.createDeleteRequest()`, `FLAG_SECURE`, and auto-lock.
- **Network Streaming:** SMB/LAN, WebDAV, FTP, and Direct HTTP/S with configurable RAM read-ahead cache.

---

## Build & Test From Source

```bash
git clone https://github.com/CodeSmithBS-404/AetherPlayer.git
cd AetherPlayer
./gradlew testDebugUnitTest assembleRelease
```

The R8-optimized release APK is written to:
```
app/build/outputs/apk/release/app-release.apk
```

---

## License Note

This project bundles [`io.github.midasvo:libmpv`](https://github.com/midasvo/libmpv-android), whose prebuilt native binaries (`libmpv.so`, FFmpeg, and linked GPL components) are effectively licensed under **GPL-3.0-or-later**.
