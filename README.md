# AetherPlayer

> An ultra-fast, zero-bloat, true `#000000` OLED Android video & music player powered by **libmpv**, **Jetpack Compose**, and a custom **DSA performance layer** — engineered for 120Hz butter-smooth scrolling, universal format compatibility, adaptive auto-orientation, rock-solid A/V sync, and ultra-low battery draw.

[![Build & Release APK](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml/badge.svg)](https://github.com/CodeSmithBS-404/AetherPlayer/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/CodeSmithBS-404/AetherPlayer?label=latest%20release&color=00E5FF)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)
[![Android API](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.12-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![libmpv](https://img.shields.io/badge/Engine-libmpv%201.5.1-00E5FF)](https://github.com/midasvo/libmpv-android)

---

## Direct APK Download (R8 Release-Optimized)

Download the latest automatically built, **R8 full-mode AOT release APK** (`arm64-v8a`, `armeabi-v7a`, `x86_64`, 16 KB page-size compliant — far faster and smoother than debug JIT builds):

**[⬇️ Download `AetherPlayer-release.apk` (Direct 1-Tap)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/download/latest-release/AetherPlayer-release.apk)**

Secondary link: [Browse Latest Release & Build Notes](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

**How to install:** Tap the downloaded `AetherPlayer-release.apk` on your Android device (Android 8.0+) and allow **Install unknown apps** when prompted. *(Signed with a reproducible debug keystore for effortless sideloading.)*

---

## Key Capabilities & Upgrades (v1.1)

### 1. Strict Background Play Rules (Manual Video, Auto Music)
- **`BackgroundPlayController` State Machine:** Every item is classified as `isAudioOnly` (`.mp3`, `.flac`, `.m4a`, `.aac`, `.wav`, `.ogg`, `.opus`, or any container where `mpv` reports no video track).
- **Video (`isAudioOnly == false`):** Strictly manual (`isManualBgPlayArmed = false` on every session). Pressing Home, switching apps, or locking the screen **immediately pauses video** and never starts the foreground service. Background audio ONLY starts when you tap the **Background Play** button in the HUD (`vid=no` + surface detach zero-video shutdown), and resets automatically on return.
- **Music / Audio (`isAudioOnly == true`):** Dedicated **Music** tab with automatic background continuation on app switch or screen lock, complete with `MediaSessionService` lock-screen & Bluetooth AVRCP controls, `PARTIAL_WAKE_LOCK` discipline, idle auto-stop, `AudioFocus` ducking, and `ACTION_AUDIO_BECOMING_NOISY` pause.

### 2. Adaptive Frame-Ratio & Orientation Engine (`AdaptiveOrientationEngine.kt`)
- **Stage 1 (<1 ms on `file-loaded`):** Computes effective aspect ratio from `mpv` `video-params/w`, `h`, `aspect`, and `rotate` metadata for instant Portrait vs Landscape selection.
- **Stage 2 (Async Active-Frame Black-Bar Probe):** Brief, zero-overhead `cropdetect` window buffered in a fixed-size **Ring Buffer** (`FrameAspectRingBuffer`) detects pillarboxed/letterboxed Reels or cinema bars (skipping black fade-ins).
- **On-Device Adaptive Perceptron:** Scores `[effectiveAspect, activeContentAspect, blackBarRatio, duration, folderHint]` using weights persisted in DataStore. Tapping Rotate within the first 10 seconds triggers online weight adaptation to learn your viewing preferences.

### 3. 120Hz Butter-Smooth Scrolling & R8 AOT Performance
- Strictly `@Immutable` row models with precomputed display strings (zero formatting/regex inside Composables), stable `key` + `contentType` on every lazy list, and remembered click lambdas.
- Ultra-light Coil 3 thumbnail pipeline: **20% RAM / 150 MB disk** cache, `size(320, 180)` downsampling, **`Bitmap.Config.RGB_565`** (half RAM/bandwidth), and `crossfade(false)`.
- CI publishes the **R8 full-mode shrunk release APK** (`AetherPlayer-release.apk`) instead of a debug JIT build.

### 4. Purpose-Built DSA Layer (`core/dsa/`)
| Structure | Class | Complexity & Purpose |
| :--- | :--- | :--- |
| Prefix Trie | `MediaSearchTrie` | $O(L)$ instant multi-token prefix search across titles, filenames, artists, and folders |
| Custom LRU Cache | `MediaLruCache` | Thread-safe Doubly-Linked List + `HashMap` $O(1)$ cache for orientation & metadata results |
| Min-Heap | `TopKMediaHeap` | $O(N \log K)$ Top-K extraction for Continue Watching without sorting the whole library |
| Graph Index | `LibraryGraphIndex` | Single-pass $O(N)$ `HashMap` bucketing for Folders and TV Series/Seasons |
| Ring Buffer | `FrameAspectRingBuffer` | Zero-allocation circular buffer with median outlier rejection for frame-aspect probing |
| Multi-Key TimSort | `GlobalMediaSorter` | Memoized precomputed keys sorting thousands of items instantaneously on `Dispatchers.Default` |

### 5. Global Sorting Control
- Prominent **Global Sort** chip right in the main top app bar (`Date ↓`, `Name ↑`, `Size ↓`, `Length ↓`, `Type ↓`).
- Sleek Material 3 **Global Sort Bottom Sheet** (5 Sort By fields + Ascending/Descending toggle), persisted in DataStore and reactively applied across **Folders**, **Folder contents**, **All Videos**, **Music**, and **Search**.

### 6. Full Media Suite (Zero Stubs)
- **Universal `libmpv` Engine:** `io.github.midasvo:libmpv:1.5.1` (`mpv 0.42.0`, `FFmpeg 9.1`, `libass 0.17.5`, `libplacebo 7.387.0`, `dav1d 1.5.5`), zero-copy `SurfaceView`, `hwdec=mediacodec,mediacodec-copy`, `ao=audiotrack` matched to `PROPERTY_OUTPUT_SAMPLE_RATE`.
- **Pro Audio & Dual Subtitles:** Per-Bluetooth-Device Auto Lip-Sync (`AudioDeviceCallback`), Night Mode (`dynaudnorm`), Mono Downmix, 10-Band EQ, 200% soft-clipped volume boost (`alimiter`), dual subtitles (`sid` + `secondary-sid`), external sub picker, styling & charset repair.
- **Gestures & Cinema Pipeline:** 24dp edge rejection, ultra-dim OLED night veil, scrubbing with delta readout, stackable double-tap seek, hold-for-2x, pinch-to-zoom (`50%–400%`), Quality (`vo=gpu-next` HDR tone-mapping/debanding) vs Battery-Saver (`vo=gpu`), Video EQ, Intro/Outro skip chip, frame stepping, screenshots, A-B loop, sleep timer, Screen/Kids Lock, and PiP.
- **Network, Vault, Shaders & Settings:** Direct URL, SMB2/3 browsing & random-access `smb://` streaming (`smbj`), WebDAV `PROPFIND` browser, `BiometricPrompt` `.nomedia` Private Vault, custom `.glsl`/`.hook` shader loader, and live OLED Accent switcher.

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
