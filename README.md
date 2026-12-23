# AetherPlayer

> A flagship, ultra-fast, zero-bloat, true `#000000` OLED Android video & music player powered by **libmpv**, **Jetpack Compose**, and a custom **DSA performance layer** — engineered for 120Hz butter-smooth scrolling, universal format compatibility, hardware-backed encrypted Private Vault, GPU upscaling, instant orientation, and ultra-low battery draw.

[![Build & Release APK](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml/badge.svg)](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/CodeSmithBS-404/AetherPlayer?label=latest%20release&color=00E5FF)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)
[![Android API](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.12-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![libmpv](https://img.shields.io/badge/Engine-libmpv%201.5.1-00E5FF)](https://github.com/midasvo/libmpv-android)

---

## Direct APK Download (R8 Release-Optimized, Updates In Place)

Download the latest automatically built, **R8 full-mode AOT release APK** (`arm64-v8a`, `armeabi-v7a`, `x86_64`, 16 KB page-size compliant — far faster and smoother than debug JIT builds):

**[⬇️ Download `AetherPlayer-release.apk` (Direct 1-Tap)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/download/latest-release/AetherPlayer-release.apk)**

Secondary link: [Browse Latest Release & Build Notes](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

**How to install / update:** Tap `AetherPlayer-release.apk` on your Android device (Android 8.0+) and allow **Install unknown apps** when prompted. All builds share the single canonical package ID `com.codesmith.aetherplayer`, auto-incrementing `versionCode`, and consistent signing so new releases always update in place — or update directly inside **Settings → Check for Updates**.

---

## What's New in v2.0

### 1. Crash-Proof Lifecycle & Zero-Recreate Playback
- Dedicated zero-recreate **`PlayerActivity`** (`android:configChanges` prevents `libmpv` teardown on rotation).
- Thread-safe **`MPVLib` lifecycle guard** (`AtomicBoolean` + `synchronized` lock) ensuring zero JNI calls execute before `create()` or after `destroy()`.
- Safe `SurfaceView` detach, zero-copy `ParcelFileDescriptor.detachFd()` (`fdclose://`) with `local://` fallback, and Android 12–15 `ForegroundServiceStartNotAllowedException` safety.
- Hardened R8/ProGuard keep rules for `dev.jdtech.mpv.**`, `io.github.midasvo.**`, Room, DataStore, Media3, Biometric, and SMBJ.
- Built-in **`CrashLogger`** (`filesDir/last_crash.txt`) with **Settings → View Crash Log** and 1-tap **Copy Report**.

### 2. Encrypted Private Vault (Zero Leaks, Zero Plaintext Playback)
- **Hardware-backed envelope encryption:** Android Keystore `AES-256-GCM` master key wraps a unique random per-file `AES-256-CTR` DEK inside `filesDir/vault/<uuid>.vlt`.
- Encrypted thumbnails (`filesDir/vault_thumbs/<uuid>.thm`) and encrypted metadata in Room (`vault_items` table).
- **Zero plaintext on disk during playback:** `VaultLoopbackServer` streams arbitrary HTTP `Range` (`206 Partial Content`) byte offsets strictly over `127.0.0.1` protected by a random 256-bit per-session token.
- Immediately requests original shared-storage deletion via `MediaStore.createDeleteRequest()` (Android 11+) / `ContentResolver.delete()`, applies **`FLAG_SECURE`** (blocking screenshots and Recents thumbnails), auto-locks on backgrounding, and supports **Unhide / Export** back to `Movies/AetherPlayer`.

### 3. Instant 0 ms Video Orientation & GPU Upscaling Engine
- **0 ms Pre-Launch Orientation:** Media dimensions and rotation are passed inside the `PlayerActivity` `Intent` and applied **before** `setContent {}` renders Frame 1, plus instant first-frame correction and **Settings → Default Orientation**.
- **GPU Resolution Upscaling (`libplacebo` + Bundled GLSL Shaders):** 4 instant presets inside the Video sheet & Settings with battery-impact badges:
  1. **Off (Battery Saver)** — `Low` (`vo=gpu`)
  2. **Crisp HD** — `Low` (`vo=gpu-next` + `spline36` + `CAS.glsl`)
  3. **Cinema Ultra (FSR)** — `Medium` (`vo=gpu-next` + `ewa_lanczossharp` + `FSR.glsl` + debanding)
  4. **Anime Super-Res** — `High` (`vo=gpu-next` + `Anime4K` Restore & x2 Upscale shaders)

### 4. Flagship UI Overhaul, Brand-New Icon & Smart Navigation
- **New Adaptive Launcher Icon & Wordmark:** Geometric cyan-to-violet prism play-wing "A" emblem on deep obsidian `#07090F` with Android monochrome themed-icon layer.
- **Overhauled Player HUD:** Sleek borderless top/bottom translucent gradient scrims, quick `1.0x` Speed pill and Lock button directly on the main HUD, scrollable portrait action strip with zero clipping, clean release filenames (`TitleCleaner`), chapter-accurate seekbar ticks with drag tooltip, dynamic `mpv` `sub-margin-y` subtitle safe-zone, **Video Properties & Codec Inspector**, and **5-second Auto-Play Next Episode** countdown card.
- **Persistent Music Mini-Player & Full Audio UI:** Mini-player bar docked above bottom navigation, expanding into a full-screen Audio player with synced **`.lrc` lyrics**, seekbar, and reorderable **Up Next** queue.
- **Smart Navigation:** Tapping **Library** from anywhere pops back to Video Home (re-tapping scrolls to top); tapping **Music** collapses the full-screen audio UI back to Music Home; dedicated top **Home** button on nested folder/series screens, Audio UI, and Video Player.

### 5. Core Architecture & Performance (Retained & Enhanced)
- **Strict Background Play Rules:** Video pauses immediately on Home/screen-lock unless you explicitly tap the **Background Play** button (`vid=no` + surface detach zero-video shutdown); Music auto-continues in the background via `MediaSessionService`.
- **120Hz Smooth Scrolling & Global Sort:** `@Immutable` UI models, RGB_565 downsampled Coil 3 thumbnails (20% RAM / 150 MB disk), R8 full-mode AOT release APK, and instant **Global Sort** across Folders, All Videos, Music, and Search.
- **Purpose-Built DSA Layer (`core/dsa/`):**

| Structure | Class | Complexity & Purpose |
| :--- | :--- | :--- |
| Prefix Trie | `MediaSearchTrie` | $O(L)$ instant multi-token prefix search across titles, filenames, artists, and folders |
| Custom LRU Cache | `MediaLruCache` | Thread-safe Doubly-Linked List + `HashMap` $O(1)$ cache for orientation & metadata results |
| Min-Heap | `TopKMediaHeap` | $O(N \log K)$ Top-K extraction for Continue Watching without sorting the whole library |
| Graph Index | `LibraryGraphIndex` | Single-pass $O(N)$ `HashMap` bucketing for Folders and TV Series/Seasons |
| Ring Buffer | `FrameAspectRingBuffer` | Zero-allocation circular buffer with median outlier rejection for frame-aspect probing |
| Multi-Key TimSort | `GlobalMediaSorter` | Memoized precomputed keys sorting thousands of items instantaneously on `Dispatchers.Default` |

- **Universal `libmpv` Suite:** `io.github.midasvo:libmpv:1.5.1` (`mpv 0.42.0`, `FFmpeg 9.1`, `libass 0.17.5`, `libplacebo 7.387.0`, `dav1d 1.5.5`), per-Bluetooth-device auto lip-sync, Night Mode (`dynaudnorm`), Mono Downmix, 10-Band EQ, 200% soft-clipped boost (`alimiter`), dual subtitles, external sub picker, charset repair, Video EQ, Intro/Outro skip chip, frame stepping, screenshots, A-B loop, sleep timer, Screen/Kids Lock, PiP, SMB2/3 (`smbj`), WebDAV, FTP, Direct URL, and custom `.glsl` shader loader.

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
