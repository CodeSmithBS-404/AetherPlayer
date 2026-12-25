# AetherPlayer — Project State

**Last Updated:** 2026-12-26  
**Current Version:** `2.9.0` (`versionCode = 117`)  
**Canonical Application ID:** `com.codesmith.aetherplayer` (must remain unchanged across all builds to preserve in-place updates, permissions, and watch history)  
**Namespace:** `com.aether.player`  
**SDK Targets:** `minSdk = 26`, `compileSdk = 37` (minor 2), `targetSdk = 37`

---

## 1. Hybrid Kotlin + C++20 NDK & Vulkan-First Playback Engine
- **Native C++20 NDK Layer (`app/src/main/cpp/`):**
  - `CMakeLists.txt` + `aether_native_bridge.cpp` (`-std=c++20 -O3`, linked against `android` and `log`), built via AGP `externalNativeBuild` (local NDK `30.0.16248370`, CMake `4.4.5`).
  - Exposes `AetherNativeBridge` with safe JVM fallback for unit tests:
    - `validateSurface(Surface)`: `ANativeWindow_fromSurface` dimension/validity gate before `libmpv` attaches (prevents `h264_mediacodec: Both surface and native_window are NULL`).
    - `monotonicNanos()`: `std::chrono::steady_clock` high-precision timing with zero GC jitter.
    - `isChoreographerAvailable()`: native `AChoreographer` API availability check.
- **Vulkan-First GPU Pipeline (`MpvPlayerEngine.kt`, `io.github.midasvo:libmpv:1.5.1`):**
  - Probes `PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL` (API >= 24) to prefer **`vo=gpu-next` + `gpu-api=vulkan` + `gpu-context=androidvk` + `tone-mapping=bt.2446a`**, falling back automatically to **`vo=gpu` + `gpu-api=opengl` + `gpu-context=android` + `tone-mapping=hable`**.
  - Persistent disk shader cache at `cacheDir/mpv_shaders` so GLSL/Vulkan upscaling shaders compile once and load instantaneously.
  - Pre-surface safe `hwdec=mediacodec-copy`, promoted to `hwdec=mediacodec,mediacodec-copy` only **after** `AetherNativeBridge.validateSurface(surface).isValid` succeeds.
  - `hr-seek=no`, `audio-buffer=0.25`, `audio-stream-silence=yes` to eliminate seek audio underruns/pops.
- **Stall Watchdog & Reliable Chapter Seek Sync:**
  - Ignores active seeks, buffering, EOF, paused state, and a `3000 ms` grace window after any chapter skip.
  - Non-looping chapter skips (`skipToPreviousChapter` / `skipToNextChapter` / `jumpToChapter`) use `O(log N)` `ChapterSegmentIndex` binary search; when paused, issue `seek <target> absolute+keyframes` + `frame-step` so `vo=gpu`/`gpu-next` immediately renders the new chapter frame.
  - Zero main-thread `MPVLib.getProperty*` polling; cached `@Volatile` reads on main thread and `Dispatchers.IO` offloads for watchdog/governor/info snapshot.

---

## 2. Aether Vulkan Neural Engine (VNE v3) & DSA Architecture
- **VNE v3 (`player/VulkanNeuralEngine.kt`):**
  - Live `StateFlow<NeuralEngineTelemetry>` powering the **Vulkan Neural Engine (VNE v3) Dashboard** in `SettingsScreen.kt` (Compute API, Native Bridge, Upscale Multiplier, GPU Frame Render Time, Debanding Strength, HDR Tone-Mapping, Smart Prefetch status, Cache Headroom).
  - **AI Smart Predictive Prefetch:** Automatically activates background next-episode prefetching on `Dispatchers.IO` once viewing reaches **`> 85%`**, with thermal-aware cache scaling (`recommendedCacheMb`).
  - Upscaling presets (`AiUpscaleGovernor` + `ShaderAssets`): `FSR.glsl` + `CAS.glsl` on 720p & 1080p, `CAS.glsl` + `ewa_lanczossharp` on 1440p, native HW decode + optional light `CAS` on 4K. Strength selector (`Balanced` / `Sharp` / `Ultra`) persists via DataStore.
- **DSA Layer (`core/dsa/`):**
  - `MediaSearchTrie`: `O(sum(tokenLength))` prefix search across thousands of media items.
  - `GlobalMediaSorter`: Stable TimSort + explicit `PriorityQueue` binary-heap sort (`heapSortMedia`).
  - `MediaLruCache`: LRU caching for metadata/thumbnails with `@Immutable` models and stable `key`/`contentType`.
  - `ChapterSegmentIndex`: `O(log N)` binary search over sorted chapter intervals.

---

## 3. Quantum Obsidian Branding, Adaptive Icon & Theme
- **Adaptive Launcher Icon (`res/drawable/ic_launcher_*.xml`):** Deep obsidian midnight gradient (`#05050A` → `#0B0A14`) with neural lattice circuit lines (`#1F1633`), glowing 3D Play Prism (`#00F0FF` Aurora Cyan → `#8A2BE2` Nebula Violet) + quantum neural nodes + matching monochrome icon and `AetherLogoMark`.
- **Quantum Obsidian & Aurora Theme (`ui/theme/Color.kt`, `AetherTheme.kt`):** True OLED Black (`#000000`), Dark Surface (`#08080F`), Frosted Surface (`#12111C`), Aurora Cyan (`#00F0FF`), Nebula Violet (`#8A2BE2`), Luminous Emerald (`#00E676`), Muted Ice Blue (`#A0AEC0`), Glass Card (`#12111E`, border `#221C38`).
- **Internal Player UI Constraint Preserved:** `PlayerScreen.kt` and `PlayerHud.kt` layout, transport buttons, and bottom chapter dock remain untouched.

---

## 4. Smooth Transitions & Library Polish
- Resume `start` offset strictly gated at `> 5.0` seconds (no `0:02 -> 0:00` snap-back).
- Decoder badge stays hidden during startup until `hwdec-current` settles (no `SW` flash).
- `#000000` first-frame curtain (`180 ms`, `FastOutSlowInEasing`) hides subtitles (`sub-visibility=no`) during Background Play resume and rotation until surface attaches and renders.
- Play FAB animates cleanly out whenever the Background Video mini-player bar is visible (zero overlap).
- All `AnimatedVisibility` transitions use `FastOutSlowInEasing` (`180–220 ms`).
- Toast pill uses `.only(WindowInsetsSides.Top)` for exact horizontal centering in landscape even with asymmetric cutouts.

---

## 5. Build, ProfileInstaller, R8 & GitHub Releases
- **Canonical Versioning:** Single source of truth in `app/build.gradle.kts` (`versionCode = 117`, `versionName = "2.9.0"`).
- **120Hz Cold-Start & Release Optimization:** Added `androidx.profileinstaller:profileinstaller:1.4.1`; `release` enables `isMinifyEnabled = true` and `isShrinkResources = true` with ProGuard keep rules for `libmpv`, `AetherNativeBridge`, and `core.model.**`.
- **CI Workflow (`.github/workflows/build-apk.yml`):** Triggers strictly on `v*` tag pushes (+ `workflow_dispatch`), fails fast on tag-vs-Gradle version mismatch, uploads `AetherPlayer-v${VERSION_NAME}-release.apk`.
- **In-App Updater (`AppUpdater.kt`):** Matches `AetherPlayer-v*-release.apk`, `AetherPlayer-release.apk`, or any `.apk` asset.
