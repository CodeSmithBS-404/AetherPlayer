# AetherPlayer — Project State

**Last Updated:** 2026-12-25  
**Current Version:** `2.8.8` (`versionCode = 116`)  
**Canonical Application ID:** `com.codesmith.aetherplayer` (must remain unchanged across all builds to preserve in-place updates, permissions, and watch history)  
**Namespace:** `com.aether.player`  
**SDK Targets:** `minSdk = 26`, `compileSdk = 37` (minor 2), `targetSdk = 37`

---

## 1. Player Engine (`libmpv`) & 2K/4K Hardware Pipeline
- **Wrapper:** `app/src/main/java/com/aether/player/player/MpvPlayerEngine.kt` (`io.github.midasvo:libmpv:1.5.1`).
- **Strict Surface-Ready Gate:** `loadFile` / `loadImmediate` defer loading with `pendingLoadRequireSurface = true` until `SurfaceHolder.surface.isValid == true` and `MPVLib.attachSurface(surface)` completes. `SurfaceView` stays mounted outside `AnimatedVisibility` to prevent recreation crashes.
- **2K/4K Hardware Pipeline:**
  - `hwdec=mediacodec-copy` as primary (avoids `h264_mediacodec` failing with `Both surface and native_window are NULL`), locked across chapter skips, and logged once per `file-loaded` under tag `AetherPlaybackEngine` (`hwdec-current=...`).
  - `vo=gpu`, `gpu-api=opengl`, `gpu-context=android`, `opengl-es=yes`, `opengl-pbo=yes`.
  - `vd-lavc-threads=4`, `vd-lavc-fast=yes`, `video-sync=audio`, `framedrop=vo`, `hr-seek=no`, `audio-buffer=0.25`.
  - `cache=yes`, `demuxer-max-bytes=128MiB` (default `networkCacheMb = 128`, clamped `128..512`), `demuxer-max-back-bytes=32MiB` minimum.
- **Stall Watchdog Stability:**
  - Ignores active seeks (`MpvPlayerEvent.Seek` / `isSeeking`), buffering, EOF, paused state, and a `3000 ms` grace window after any chapter skip.
  - Only steps down `hwdec` when `pause == false`, `eof-reached == false`, `seeking == false`, AND `time-pos` is genuinely frozen for `> 3000 ms`.
- **Guarded Property Writes & Debounced Resize:**
  - `lastAppliedProps` caches applied `libmpv` properties so unchanged values are never re-sent (eliminates `6x video-reconfig` bursts).
  - `android-surface-size` updates are debounced by `80 ms` via the main `Handler`, and initial size is applied before `vo=gpu`.
- **Zero Main-Thread Property Polling Errors & Reliable Chapter Seek Sync:**
  - `time-pos`, `duration`, `eof-reached`, `video-params/aspect`, `video-params/rotate`, `width`, `height`, `aid`, and `sid` are observed continuously and asynchronously via `MPVLib` property flows.
  - `time-pos` is explicitly refreshed off the main thread on `MpvPlayerEvent.Seek` and `MpvPlayerEvent.PlaybackRestart`.
  - Chapter skips (`skipToPreviousChapter` / `skipToNextChapter` / `skipChapterBy` / `jumpToChapter`) use strict non-looping bounds (never wrap last↔first; restarting Chapter 1 at `0.0` when `pos > 3.0s`), immediately update `currentPositionSec`, `currentChapterIndex`, and `seekJumpSeq`, and when paused run `seek <target> absolute+keyframes` + `frame-step` (`seekChapterTarget`) so `vo=gpu` paints the new frame immediately.
  - `getPositionSeconds()`, `getDurationSeconds()`, `getPaused()`, `getEofReached()`, and `getVideoParamsSnapshot()` serve `@Volatile` cached values on the main thread and before `file-loaded`, and `rampVolumeToFactor`, `startRenderWatchdog`, `startAiGovernorLoop`, `logHwdecCurrentOnFileLoaded`, and `openSheet(INFO)` all run `MPVLib.getProperty*` strictly off the main thread (`Dispatchers.IO`).

---

## 2. Smooth Entry, Resume & Transition Architecture
- **Native Resume Start:** `loadImmediate` and `PlayerViewModel.loadMedia` apply `start` natively (`setOptionString("start", "+<sec>")`) only when `startSec > 5.0`, eliminating `0:02 -> 0:00` snap-back on newly opened videos. Reset to `"none"` on `MpvPlayerEvent.FileLoaded`.
- **First-Frame Fade-In Curtain & Smooth Audio Ramp:**
  - Decoder badge (`HW`/`SW`) stays hidden while `isLoading == true` or `hwdecLabel` is blank (prevents startup `SW` flash) and fades in with `FastOutSlowInEasing` once `hwdec-current` settles.
  - Solid `#000000` curtain covers `SurfaceView` until the first frame is decoded on a valid surface (or `450 ms` fallback) when opening a video or switching episodes (`playVideoFromQueue` resets `firstFrameRendered = false`, `isLoading = true`, `hwdecLabel = ""`), fading out over `180 ms` (`FastOutSlowInEasing`).
  - Subtitles are temporarily hidden (`sub-visibility=no`) while the curtain is active / surface is detached during Background Play resume and rotation, then restored (`sub-visibility=yes`) once the first frame reveals.
  - On screen lock with Background Play armed, audio ramps smoothly (`rampVolumeToFactor`) with no click/pop while playback continues uninterrupted.
  - On unlock/return, the `#000000` curtain holds for at least `180 ms` until orientation settles and the re-attached `SurfaceView` renders its first frame, exiting with `fadeOut(tween(180, easing = FastOutSlowInEasing))`.
  - Entry volume starts at `0` for video loads and smoothly ramps to target volume over `150 ms` (`rampEntryVolumeToTarget(150L)`) once the first frame reveals.
- **Navigation / HUD / Overlay Transitions:** `PlayerScreen` enters with `fade` + `scale` (`0.96f -> 1f`, `tween(220, FastOutSlowInEasing)`) and exits with `tween(200, FastOutSlowInEasing)` on a `graphicsLayer` wrapper (keeping `SurfaceView` mounted). All `AnimatedVisibility` blocks across `PlayerHud`, `PlayerScreen`, and `LibraryScreen` (Background Video mini-player + Play FAB) use `FastOutSlowInEasing` (`180–220 ms`).

---

## 3. High-Bit-Depth Picture Quality & Adaptive AI Upscaling
- **Global Rendering Defaults:**
  - `scale=ewa_lanczossharp` (automatic `spline36` fallback on heavy 4K60), `cscale=spline36`, `dscale=mitchell`
  - `correct-downscaling=yes`, `sigmoid-upscaling=yes`
  - `deband=yes`, `deband-iterations=2`, `deband-threshold=48`
  - `dither-depth=auto`, `tone-mapping=hable` (natively supported by `vo=gpu` on OpenGL ES 3.0)
- **Adaptive Resolution Tiers & Strength Selector (`AiUpscaleGovernor`, `ShaderAssets`, `MpvPlayerEngine`):**
  - Strength selector in Video Hub (`UpscaleStrength`: `Balanced`, `Sharp`, `Ultra`) persists via `UserPreferences` and materializes strength-tuned `CAS_*.glsl` / `FSR_*.glsl` variants.
  - `<= 1080p` (720p & 1080p): `FSR.glsl` + `CAS.glsl` (`AI_CINEMA`) upscaling cleanly to display native resolution.
  - `1440p` (2K): `CAS.glsl` + `ewa_lanczossharp` (`AI_BALANCED_HD`).
  - `>= 2160p` (4K): native hardware decode + optional light `CAS` + `tone-mapping=hable` (no heavy `FSR.glsl`; `AI_AUTO` resolves to `OFF` for full framerate).

---

## 4. Library, HUD & Thumbnail State
- **Grid/List View Switching:** Persisted via DataStore (`UserPreferences.toggleLibraryViewMode()`) across `Folders`, `Series`, and `All Videos` (`chunked(2)` rows with `12.dp` spacing in Grid mode).
- **Library Bottom Padding & FAB/Mini-Player Clearance:** Parent `Scaffold` applies `Modifier.padding(innerPadding)` (accounting for bottom nav bar + system nav bar); `LibraryContentPane` uses `PaddingValues(top = 8.dp, bottom = 16.dp)` and `MusicContentPane` uses `PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)` with zero duplicate bottom spacer. The floating cyan Play FAB animates out cleanly whenever the Background Video mini-player bar is visible so they never overlap.
- **120Hz Compose Smoothness:** `@Immutable` across UI models (`VideoItem`, `FolderGroup`, `SeriesGroup`, `MusicGroup`, `LibraryUiState`, `PlayerUiState`); stable `key` + `contentType` across Library, Music, Vault, Network, Queue, Chapters, Bookmarks, and Lyrics lists; zero heavy per-item `shadow()`/`blur()` in scrolling lists; pre-formatted strings on `Dispatchers.IO`.
- **Thumbnail Caching:** Coil 25% memory cache + 100 MiB disk cache, `crossfade(false)`, `Precision.INEXACT`, stable `memoryCacheKey`/`diskCacheKey`, and `readyVersion` merged into thumbnail loaders to prevent pop-in/flicker.
- **Player HUD:** Dedicated full-screen `Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center)` for mathematically centered translucent transport controls (`Color.Black.copy(alpha = 0.32f)` fill, `Color.White.copy(alpha = 0.14f)` border, `0.85f` icon alpha, `0.78f` cyan Play/Pause ring); transient chapter/status toast pill anchored at `Alignment.TopCenter` (`padding(top = 66.dp)`) below the top bar with `1500 ms` auto-fade (`tween(180, FastOutSlowInEasing)`); non-looping chapter navigation (`skipToPreviousChapter` / `skipToNextChapter`) with `0.35f` boundary dimming on `< Ch X >` arrows and `"First chapter"` / `"No more chapters"` feedback; chapter bar docked inside bottom `Column` above seek bar with `10.dp` spacing; dynamic subtitle lift (`sub-margin-y`) when HUD is visible.

---

## 5. Build, Persistent Signing & GitHub Releases
- **Canonical Versioning:** Single source of truth in `app/build.gradle.kts` (`versionCode = 116`, `versionName = "2.8.8"`). No `GITHUB_RUN_NUMBER` / `v2.2.x` overrides.
- **Signing (`signingConfigs.release`):** Reads `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` from environment variables (with backward-compatible fallback to `RELEASE_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`, and deterministic `app/aether-sideload.jks` fallback for local/unconfigured builds).
- **CI Workflow (`.github/workflows/build-apk.yml`):**
  - Triggers releases strictly on `v*` tag pushes (plus manual `workflow_dispatch`) so regular `main` commits do not create duplicate releases.
  - Fails fast right after checkout if a pushed tag (`GITHUB_REF_NAME`) does not match `v${VERSION_NAME}` parsed from `app/build.gradle.kts`.
  - Decodes persistent keystore from `secrets.KEYSTORE_BASE64` (fallback `secrets.SIGNING_KEYSTORE_BASE64`).
  - Runs `./gradlew testDebugUnitTest --stacktrace` and `./gradlew assembleRelease --stacktrace`.
  - Reads `versionCode`/`versionName` directly from `app/build.gradle.kts`.
  - Uploads release APK as `AetherPlayer-v${VERSION_NAME}-release.apk` with `--latest`.
- **In-App Updater (`AppUpdater.kt`):** Compares both `versionCode` and semantic `versionName` against GitHub `releases/latest` and matches `AetherPlayer-v*-release.apk`, `AetherPlayer-release.apk`, or any `.apk` asset.
