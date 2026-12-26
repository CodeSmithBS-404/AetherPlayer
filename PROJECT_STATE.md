# AetherPlayer — Project State

**Last Updated:** 2026-12-26  
**Current Version:** `4.2.1` (`versionCode = 127`)  
**Architecture:** Media3 `1.11.2` + mpv `0.42` / `libplacebo` (`dev.jdtech.mpv.MPVLib`) + C++20 + Oboe `1.11.2` (`AetherEngineHost` persistent singleton)  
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
  - Prefers **`vo=gpu-next` + `gpu-api=vulkan` + `gpu-context=androidvk`**, reconciling actual `current-vo` via `reconcileHdrOptionsForActiveVo()`: enables **`hdr-compute-peak=yes` + `tone-mapping=bt.2446a`** only on Vulkan `gpu-next`, and **`hdr-compute-peak=no` + `tone-mapping=hable`** on OpenGL ES `vo=gpu` (zero warning spam).
  - Persistent disk shader cache at `cacheDir/mpv_shaders`.
  - Pre-surface safe `hwdec=mediacodec-copy`, promoted to zero-copy `hwdec=mediacodec,mediacodec-copy` only after `ANativeWindow` verification.
  - Removed `--audio-stream-silence=yes` (fixes `ao/aaudio` warning, pause/resume glitches, and idle battery drain); uses generation-tagged `AudioFocusRequest` so stale teardown callbacks never auto-pause videos opened from History.
  - `FileLoaded` forces `pause = false` unless the user manually paused, and removes synchronous `getPropertyString("hwdec-current")` (observes asynchronously via `hwdecCurrentFlow()`).
  - Cinema FPS rounds cleanly via `round()` (`23.976 → 24fps`, `29.97 → 30fps`, `59.94 → 60fps`) with `estimated-vf-fps` fallback.
- **5-Band Parametric Audio Equalizer (`AudioDspBuilder.kt`, `PlayerSheets.kt`, `UserPreferences.kt`):**
  - Bands: `60Hz`, `230Hz`, `910Hz`, `3.6k`, `14k` (`t=q:w=1.2`, `-12..+12 dB`) + Preamp + Night Mode (`dynaudnorm=f=150:g=15`) + built-in presets (`Flat`, `Cinema`, `Bass Boost`, `Vocal / Dialogue`, `Treble`, `Night Mode`, `Custom`), persisted across launches and auto-applied on `FileLoaded`.
- **Battery Efficiency:**
  - `time-pos` UI updates throttled to `~3 Hz` when HUD is visible and completely suspended when HUD is hidden (`isHudVisible == false`).
  - `AiUpscaleGovernor` skips heavy GPU shaders when `AI_AUTO` detects native/higher resolution, thermal throttling, or Battery Saver mode.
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
- **Canonical Versioning:** Single source of truth in `app/build.gradle.kts` (`versionCode = 127`, `versionName = "4.2.1"`).
- **Stability-First Bug-Fix Pass (`v4.2.1`):**
  - **Media3 `SimpleBasePlayer` & Binder Safety:** `AetherMedia3Player.refreshState()` posts every `invalidateState()` strictly onto `Handler(Looper.getMainLooper())`; enforces `STATE_IDLE`/empty playlist when inactive and non-empty 1-item playlist when active; caps compressed JPEG artwork strictly `< 200 KB` (`<= 512x512`).
  - **`libmpv` Audio-Only / FD URI / EQ Safety:** `MpvPlayerEngine.loadImmediate()` explicitly sets `vid=no` + `vo=null` for audio-only and restores `vid=auto` + `vo=activeVoName` for video; `content://` falls back cleanly from `fdclose://$fd` to raw URI on error; `applySafeAudioFilter()` resets `af=""` safely without muting or crashing.
  - **Offline Auto-Chapters & Safe Clicks:** `AutoChapterGenerator.kt` converts non-`ARGB_8888` bitmaps (including `HARDWARE` / `RGB_565`) before native `AndroidBitmap_lockPixels` (and C++ `nativeAnalyzeFrameBitmap` enforces `ANDROID_BITMAP_FORMAT_RGBA_8888`). Removed `add chapter` fallback so chapter skips always use clamped timestamp seeks (`clampChapterTarget` guards `NaN`/`Infinite`/out-of-bounds). Added `formatChapterTitle` (`Chapter 1 · Opening`, `Chapter 2 · Scene 2`, ..., `Chapter N · Finale`, deduplicating embedded `"Chapter N"` prefixes).
  - **Device Adaptive Brightness:** `PlayerScreen.kt` defaults strictly to `WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE` (`-1f`), never overrides brightness in Audio Player, separates extra-dim overlay (`extraDimFraction`), anchors the first left-side swipe to `Settings.System.SCREEN_BRIGHTNESS`, and restores `-1f` on exit.
  - **Swipe-Down & Single-Source Mini-Player:** Added smooth `detectVerticalDragGestures` (`120.dp` threshold + spring snap-back) to `AudioPlayerView.kt`; bound `AudioMiniPlayerBar` and `LibraryScreen.showMiniPlayer` directly to `AetherEngineHost.mediaSnapshot`.
  - Added `V421StabilityTest.kt` (title formatting, chapter clamping/bounds, adaptive brightness constant).
- **mpv `0.42` + `libplacebo` Finalization (`v4.2.0`):**
  - Confirmed zero legacy `is.xyz.mpv.MPVLib` code, zero local `.aar` files, and zero duplicate prebuilt `libmpv.so` libraries; `io.github.midasvo:libmpv:1.5.1` (`minSdk = 26`) is the sole `libmpv` artifact with `pickFirsts += "**/libc++_shared.so"` guard in `app/build.gradle.kts`.
  - Fixed `MpvPlayerEngine.kt` initialization to match what is compiled into `libmpv-1.5.1.aar`: `gpu-context=android`, `gpu-api=opengl`, `opengl-es=yes`, `opengl-pbo=yes`, `vo=gpu-next` (`libplacebo`, automatic `vo=gpu` fallback), `tone-mapping=bt.2446a` (`hable` on `vo=gpu`), `hdr-compute-peak=no` (eliminates GLES compute-shader warnings), and `curl-enabled=no` (routes HTTP/HTTPS through FFmpeg without missing CA bundle errors).
  - Removed obsolete `is.xyz.mpv.**` rules from `proguard-rules.pro` (keeping all `dev.jdtech.mpv.**` and `io.github.midasvo.**` rules).
- **AndroidX Media3 `1.11.2` Migration & `libmpv`/Oboe Audit (`v4.1.0`):**
  - Removed legacy `androidx.media:media:1.7.0` completely (zero `MediaSessionCompat` / `android.support.v4.media` code remains).
  - Created `AetherMedia3Player.kt` (`SimpleBasePlayer`) backed directly by `AetherEngineHost`, overriding `handleSetPlayWhenReady`, `handleSeek`, `handleSetPlaybackParameters`, and `handleStop`; calls `invalidateState()` strictly on discrete `stateRevision` transitions.
  - Upgraded `AetherMediaPlaybackService.kt` to `androidx.media3.session.MediaSessionService` with `DefaultMediaNotificationProvider` (channel `aether_media_playback`, `NOTIFICATION_ID = 4201`, `VISIBILITY_PUBLIC`), single `MediaSession`, `EXTRA_OPEN_ACTIVE_PLAYER`, `ACTION_AUDIO_BECOMING_NOISY`, playing-only `PARTIAL_WAKE_LOCK`, and `androidx.media3.session.MediaButtonReceiver` in `AndroidManifest.xml`.
  - **`libmpv` Binary Audit (`io.github.midasvo:libmpv:1.5.1` — latest stable Maven release):**
    - Contains **`mpv v0.42.0-dirty`**, JNI package `dev.jdtech.mpv.MPVLib`, **16 KB aligned (`0x4000`)**.
    - Symbols present in `libmpv.so`: `gpu-next = true`, `libplacebo = true`, `vulkan = true`, `bt.2446a = true`, `lavfi = true`.
    - Symbols **absent** in `libmpv.so`: `androidvk = false`, `vkCreateAndroidSurfaceKHR = false` (Android Vulkan surface context is not compiled into this AAR, so `vo=gpu-next` falls back to OpenGL ES `vo=gpu`; `reconcileHdrOptionsForActiveVo()` guarantees `hdr-compute-peak=no` and `tone-mapping=hable` on `vo=gpu`). Note: `libavfilter.so` string scan also showed `dynaudnorm = false` and `equalizer = false` in that specific AAR build. Kept `1.5.1` to preserve ABI/JNI compatibility.
  - **Oboe `1.11.2` Low-Power / Offload Tuning:** Extended `nativeProbeHardwareAudioProfile()` in `aether_native_core.cpp` to return 5 metrics `[sampleRateHz, framesPerBurst, aaudioSupported, powerSavingSupported, powerSavingOffloadSupported]`. Video uses low-latency burst-tuned `audio-buffer` (`0.16–0.28s`), while audio-only playback dynamically switches to `0.35s` / `0.45s` (`PowerSaving`) / `0.55s` (`PowerSavingOffloaded`) via `MpvPlayerEngine.setAudioOnlyBufferTuning()`.
- **Toolchain, Compose & 16 KB NDK Alignment (`v4.0.2`):**
  - Verified latest stable toolchain: AGP `9.5.3`, Gradle `9.9.4`, Kotlin + Compose Compiler `2.5.0`, KSP `2.3.16`, Room `2.8.5`, Compose BOM `2026.12.00` (Compose `1.13.1` + Material3 `1.5.0`).
  - SDK: `compileSdk = 37` (`minorApiLevel = 2`, with `android-37.0`, `android-37.1`, and `android-37.2` verified installed locally), `targetSdk = 37`.
  - NDK r30 LTS (`30.0.16248370`) & CMake `4.4.5` pinned; added explicit `target_link_options(aether_native PRIVATE "-Wl,-z,max-page-size=16384")` in `app/src/main/cpp/CMakeLists.txt` alongside `-std=c++20 -O3 -ffast-math` for 16 KB page-size compliance on Android 15–17.
  - Migrated deprecated Material3 `1.5.0` `Slider` calls in `AudioPlayerOverlay.kt` and `SettingsScreen.kt` to `SliderState`, and `Icons.Rounded.VolumeOff`/`VolumeUp` in `PlayerScreen.kt` to `Icons.AutoMirrored.Rounded.*` (zero UI/HUD layout changes).
- **Single-Service Media Consolidation (`v4.0.1`):**
  - Removed legacy duplicate `AetherPlaybackService` (`Media3` `MediaSessionService`, channel `aether_bg_playback_v2`, notification ID `4102`).
  - Strictly **ONE** foreground service (`AetherMediaPlaybackService`, `exported="false"`), **ONE** `MediaSessionCompat`, **ONE** silent `IMPORTANCE_LOW` channel (`aether_media_playback`, `VISIBILITY_PUBLIC`, no badge/vibration), and **ONE** `NOTIFICATION_ID` (`4201`). Cancels legacy ID `4102` and deletes channel `aether_bg_playback_v2` on startup.
  - Centralized `AudioFocusRequest` (`USAGE_MEDIA`) + `AetherMediaSnapshot` inside `AetherEngineHost.kt`: `AUDIOFOCUS_LOSS_TRANSIENT` pauses with auto-resume (`resumeOnFocusGain = true`), `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK` ducks to `30%` and restores `100%` on `GAIN`, `AUDIOFOCUS_LOSS` pauses with no auto-resume.
  - `AetherMediaPlaybackService.kt` observes `AetherEngineHost.mediaSnapshot` cleanly: pushes `MediaMetadataCompat` only on metadata/artwork changes (strictly downsampled `<= 512x512` on `Dispatchers.IO`), pushes `PlaybackStateCompat` only on discrete `stateRevision` changes (never on 250ms ticks) with `SystemClock.elapsedRealtime()`, sets `setSessionActivity` + `setContentIntent` to `MainActivity` (`EXTRA_OPEN_ACTIVE_PLAYER = true` to reopen active player without restarting), calls `startForeground` + acquires `PARTIAL_WAKE_LOCK` + registers dynamic `ACTION_AUDIO_BECOMING_NOISY` receiver while playing, updates with `setOngoing(false)` + `STOP_FOREGROUND_DETACH` when paused (swipe-dismissible), and fully cleans up on stop/`onTaskRemoved` when not playing.
  - Registered `androidx.media.session.MediaButtonReceiver` (`android.intent.action.MEDIA_BUTTON`) in `AndroidManifest.xml` and wired `MediaButtonReceiver.handleIntent(mediaSession, intent)` in `onStartCommand()`.
- **Rocket Core (`v4.0.0`) Upgrades:**
  - `AetherEngineHost.kt`: Persistent Application-scoped singleton pre-warmed lazily in background (`AetherApplication.kt`) so media opens reuse the warm GPU/libmpv instance via `loadfile replace`. Pressing Back/Minimize from Audio Player or Background Video **never** stops, pauses, or destroys the engine.
  - C++20 `aether_native_core.cpp` (`-std=c++20 -O3 -ffast-math`, linked `oboe::oboe` + `jnigraphics`): lock-free `NativeSeekController` (`110 ms` drag throttle, `0 ms` release flush), `AndroidBitmap_lockPixels` letterbox-safe frame analyzer (`RGBA_8888`/`RGB_565`), and fast native prefix relevance scorer.
  - `MpvPlayerEngine.kt`: `hr-seek=no`, `hr-seek-framedrop=yes`, `demuxer-max-bytes=134217728` (128 MiB), `demuxer-max-back-bytes=67108864` (64 MiB), `demuxer-readahead-secs=20`.
  - Two-stage `AutoChapterGenerator.kt` (`MIN_DURATION_SEC = 180.0`): Stage 1 emits cached or instant evenly-spaced chapters (`< 10 ms`); Stage 2 refines via C++20 `AndroidBitmap_lockPixels` in background. Explicit **Chapters** controls (`Auto-Generate Smart Chapters`, `5m`, `10m`, `15m`, `8 Parts`) live inside `ToolsSheet` (`PlayerSheets.kt`).
- **Full-Screen Audio Player & Persistent `MediaSessionCompat` Service:**
  - `AudioArtworkExtractor.kt`: Extracts embedded cover art, title/artist/album (Scoped Storage `openFileDescriptor` → file path → URI fallback), folder art (`cover.jpg`/`folder.jpg`/`album.jpg`), and video poster frames for Control Center cards.
  - `AudioPlayerView.kt`: Dedicated Quantum Obsidian full-screen portrait Audio Player UI inside `PlayerScreen.kt` (leaving `PlayerHud.kt` completely untouched) with ambient radial glow, rounded-square album art / Æ emblem, seek bar, `Prev`/`-10s`/`Play-Pause`/`+10s`/`Next`, and quick-action pills for EQ, Speed, Repeat/Shuffle, and Sleep Timer.
  - `AetherMediaPlaybackService.kt`: Active `MediaSessionCompat` + `MediaStyle` foreground service (`androidx.media:media:1.7.0`, `aether_media_playback` `IMPORTANCE_LOW` silent channel) for **both video & audio**, pushing rich `MediaMetadataCompat` (with artwork/video poster), live `PlaybackStateCompat`, and Prev/Play-Pause/Next compact notification actions.
  - `MainActivity.kt` requests `POST_NOTIFICATIONS` on Android 13+ (API 33+).
- **Auto-Chapter Detection Engine (`AutoChapterGenerator.kt` + C++20 Scorer):**
  - Triggers ONLY when `0` embedded chapters exist (waits `500 ms` post-`FileLoaded` for `chapter-list` to settle), duration `>= 300s` (5 min), and `AppSettings.autoChaptersEnabled == true` (default ON, toggle + clear cache button in `SettingsScreen.kt`).
  - Opens `MediaMetadataRetriever` via Scoped Storage `contentResolver.openFileDescriptor(uri, "r")` first (falling back to file path / URI), logging failures under `AetherPlaybackEngine`, on `Dispatchers.IO` with `THREAD_PRIORITY_BACKGROUND`.
  - Scores inner 65% height (`17.5%` letterbox crop) via C++20 `AetherNativeBridge.scoreFrameLumaAndHist` (fade-to-black + histogram L1 spikes), ignoring first/last `45s`, NMS spacing (`180s`/`90s`), uniform `6–8` segment fallback, always starting `"Scene 1"` at `0.0`.
  - Cached deterministically in `filesDir/auto_chapters_cache/<sha256>.json` for `< 5 ms` repeat loads. Feeds straight into existing seek bar ticks and `< Ch X >` dock without changing `PlayerScreen.kt` / `PlayerHud.kt` layout.
- **Dependencies:** `com.google.oboe:oboe:1.11.2` (Prefab), `androidx.profileinstaller:profileinstaller:1.4.1`, `io.github.midasvo:libmpv:1.5.1`.
- **R8 Release Optimization:** `isMinifyEnabled = true`, `isShrinkResources = true`, ProGuard keeps `dev.jdtech.mpv.**`, `is.xyz.mpv.**`, `AetherNativeBridge`, and `core.model.**`.
- **CI Workflow (`.github/workflows/build-apk.yml`):** Triggers strictly on `v*` tag pushes (+ `workflow_dispatch`), fails fast on tag-vs-Gradle version mismatch, installs NDK `30.0.16248370` & CMake `4.4.5`, uploads `AetherPlayer-v${VERSION_NAME}-release.apk`.
- **In-App Updater (`AppUpdater.kt`):** Matches `AetherPlayer-v*-release.apk`, `AetherPlayer-release.apk`, or any `.apk` asset.
