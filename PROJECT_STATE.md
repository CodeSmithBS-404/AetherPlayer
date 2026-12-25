# AetherPlayer — Project State

**Last Updated:** 2026-12-26  
**Current Version:** `3.0.1` (`versionCode = 119`)  
**Canonical Application ID:** `com.codesmith.aetherplayer` (must remain unchanged across all builds to preserve in-place updates, permissions, and watch history)  
**Namespace:** `com.aether.player`  
**SDK Targets:** `minSdk = 26`, `compileSdk = 37` (minor 2), `targetSdk = 37`

---

## 1. Hybrid C++20 + Google Oboe + Vulkan-First Playback Core
- **Native C++20 + Oboe Prefab Layer (`app/src/main/cpp/`):**
  - `CMakeLists.txt` + `aether_native_core.cpp` (`-std=c++20 -O3`, Prefab `oboe::oboe` `1.11.2`, `android`, `log`), built via AGP `externalNativeBuild` (NDK `30.0.16248370`, CMake `4.4.5`).
  - Exposes `AetherNativeBridge` with safe JVM fallback for unit tests:
    - `isNativeSurfaceValid(Surface)` & `validateSurface(Surface)`: `ANativeWindow_fromSurface` dimension/validity gate before `libmpv` calls `attachSurface` (permanently prevents `Both surface and native_window are NULL`).
    - `probeHardwareAudioProfile()`: Uses Oboe (`AudioApi::AAudio`, `PerformanceMode::LowLatency`) to query native sample rate, frames-per-burst, and AAudio support for underrun-free `ao=aaudio,audiotrack` + burst-tuned `audio-buffer`.
    - `computeOptimalDisplayRefreshRate(videoFps, supportedRates)`: Locks cinema framerates (`23.976/24fps → 120Hz/96Hz`, `25fps → 100Hz`, `30fps → 120Hz`) on API 30+ via `Surface.setFrameRate`.
    - `monotonicNanos()`: `std::chrono::steady_clock` high-precision timing.
- **Vulkan-First GPU Pipeline (`MpvPlayerEngine.kt`, `io.github.midasvo:libmpv:1.5.1`):**
  - Prefers **`vo=gpu-next` + `gpu-api=vulkan` + `gpu-context=androidvk` + `tone-mapping=bt.2446a` + `hdr-compute-peak=yes`**, with automatic safe fallback to **`vo=gpu` + `gpu-api=opengl` + `gpu-context=android` + `tone-mapping=hable`**.
  - Persistent disk shader cache at `cacheDir/mpv_shaders`.
  - Pre-surface safe `hwdec=mediacodec-copy`, promoted to `hwdec=mediacodec,mediacodec-copy` only after `ANativeWindow` verification.
  - `ao=aaudio,audiotrack` (when supported), `audio-stream-silence=yes`, `hr-seek=no`, and Oboe-tuned `audio-buffer`.
- **Stall Watchdog & Reliable Chapter Seek Sync:**
  - Ignores active seeks, buffering, EOF, paused state, and a `3000 ms` grace window after any chapter skip.
  - Non-looping chapter skips use `O(log N)` `ChapterSegmentIndex` binary search; when paused, run `seek <target> absolute+keyframes` + `frame-step` so the new frame paints immediately.

---

## 2. Instant Scrubbing Thumbnail Previews (`ScrubThumbnailExtractor.kt`)
- Dedicated single-thread `Dispatchers.IO.limitedParallelism(1)` coroutine using `MediaMetadataRetriever.getScaledFrameAtTime(timeUs, OPTION_CLOSEST_SYNC, 240, 135)`.
- Quantizes timestamps to **2-second buckets** inside a `16 MB` `LruCache<Long, Bitmap>`, cancelling stale in-flight requests on continued drag and releasing the native retriever cleanly on close/switch.
- Shown strictly above the seek bar thumb ONLY while actively dragging (`fadeOut(tween(150))` on release). All other `PlayerScreen.kt` / `PlayerHud.kt` layout, transport controls, top-center toast, and docked `< Ch X >` bar remain unchanged.

---

## 3. Aether Vulkan Neural Engine (VNE v3) & DSA Layer
- **VNE v3 (`player/VulkanNeuralEngine.kt`):** Live `StateFlow<NeuralEngineTelemetry>` Dashboard in `SettingsScreen.kt`; Smart Predictive Prefetch triggers on `Dispatchers.IO` once viewing reaches **`> 85%`**, with thermal-aware cache adaptation.
- **Multi-Tier Luma Upscaling (`AiUpscaleGovernor`, `ShaderAssets`, `assets/shaders/`):** `Off`, `CAS Sharp`, `FSR Super-Res` (`FSR + CAS` on 720p & 1080p), `Anime4K Restore`, and `FSRCNNX` with automatic 3-second drop-frame protection so 2K/4K stays locked on `HW`.
- **DSA Layer (`core/dsa/`):** `MediaSearchTrie`, `GlobalMediaSorter` (TimSort + `PriorityQueue` binary-heap sort), `MediaLruCache`, and `ChapterSegmentIndex` (`O(log N)` binary search).

---

## 4. Quantum Obsidian Branding, Adaptive Icon & Theme
- **Adaptive Launcher Icon (`res/drawable/ic_launcher_*.xml`):** Deep obsidian midnight gradient (`#05050A` → `#0B0A14`) with neural lattice lines (`#1F1633`), glowing 3D Play Prism (`#00F0FF` Aurora Cyan → `#8A2BE2` Nebula Violet), quantum nodes, monochrome variant, and matching `AetherLogoMark`.
- **Theme (`ui/theme/Color.kt`, `AetherTheme.kt`):** True OLED Black (`#000000`), Dark Surface (`#08080F`), Frosted Surface (`#12111C`), Aurora Cyan (`#00F0FF`), Nebula Violet (`#8A2BE2`), Luminous Emerald (`#00E676`), Muted Ice Blue (`#A0AEC0`), Glass Card (`#12111E`, border `#221C38`).

---

## 5. Build, ProfileInstaller, R8 & GitHub Releases
- **Canonical Versioning:** Single source of truth in `app/build.gradle.kts` (`versionCode = 119`, `versionName = "3.0.1"`).
- **Auto-Chapter Detection Engine (`AutoChapterGenerator.kt` + C++20 Scorer):**
  - Triggers ONLY when `0` embedded chapters exist, duration `>= 300s` (5 min), and `AppSettings.autoChaptersEnabled == true` (default ON, toggle + clear cache button in `SettingsScreen.kt`).
  - Samples scaled `96x54` keyframes on a cancellable `Dispatchers.IO` coroutine (`12s` for movies `> 45 min`, `5s` for shorter videos), releasing `MediaMetadataRetriever` in `finally`.
  - Scores inner 65% height (`17.5%` letterbox crop) via C++20 `AetherNativeBridge.scoreFrameLumaAndHist` (fade-to-black + histogram L1 spikes), ignoring first/last `45s`, NMS spacing (`180s`/`90s`), uniform `6–8` segment fallback, always starting `"Scene 1"` at `0.0`.
  - Cached deterministically in `filesDir/auto_chapters_cache/<sha256>.json` for `< 5 ms` repeat loads. Feeds straight into existing seek bar ticks and `< Ch X >` dock without changing `PlayerScreen.kt` / `PlayerHud.kt` layout.
- **Dependencies:** `com.google.oboe:oboe:1.11.2` (Prefab), `androidx.profileinstaller:profileinstaller:1.4.1`, `io.github.midasvo:libmpv:1.5.1`.
- **R8 Release Optimization:** `isMinifyEnabled = true`, `isShrinkResources = true`, ProGuard keeps `dev.jdtech.mpv.**`, `is.xyz.mpv.**`, `AetherNativeBridge`, and `core.model.**`.
- **CI Workflow (`.github/workflows/build-apk.yml`):** Triggers strictly on `v*` tag pushes (+ `workflow_dispatch`), fails fast on tag-vs-Gradle version mismatch, installs NDK `30.0.16248370` & CMake `4.4.5`, uploads `AetherPlayer-v${VERSION_NAME}-release.apk`.
- **In-App Updater (`AppUpdater.kt`):** Matches `AetherPlayer-v*-release.apk`, `AetherPlayer-release.apk`, or any `.apk` asset.
