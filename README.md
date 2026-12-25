# AetherPlayer

> A zero-bloat, true `#000000` OLED Android video & music player built with **libmpv**, **Jetpack Compose**, **Material 3**, optional **GPU AI/GLSL Upscaling**, MX Player–style background play, an encrypted Private Vault, and an ultra-fast persistent thumbnail cache.

[![Android API](https://img.shields.io/badge/Android-API%2026%2B-10B981?logo=android&logoColor=white)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-6366F1?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-22D3EE?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![libmpv](https://img.shields.io/badge/Engine-libmpv-A855F7)](https://github.com/midasvo/libmpv-android)
[![Latest Release](https://img.shields.io/github/v/release/CodeSmithBS-404/AetherPlayer?label=latest%20release&color=22D3EE)](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

---

## Direct APK Download

Download the latest release APK (`arm64-v8a`, `armeabi-v7a`, `x86_64`) directly:

<p align="left">
  <a href="https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest/download/AetherPlayer-release.apk">
    <img src="https://img.shields.io/badge/Download%20Latest%20APK-AetherPlayer--release.apk-22D3EE?style=for-the-badge&logo=android&logoColor=000000" alt="Download AetherPlayer-release.apk" />
  </a>
</p>

**[⬇️ Direct 1-Tap Download: `AetherPlayer-release.apk`](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest/download/AetherPlayer-release.apk)** · [All Releases](https://github.com/CodeSmithBS-404/AetherPlayer/releases/latest)

> **Install / Update:** Open `AetherPlayer-release.apk` on Android 8.0+ and allow **Install unknown apps** when prompted. Subsequent releases update in place using the same package ID and signing key, or via **Settings → Check for Updates**.

---

## Key Features

- **True `#000000` OLED Material 3 UI:** Pure black surfaces, frosted pill chrome, responsive typography, non-clipping `FlowRow` metadata badges (`1080p` · `MP4` · `883.2 MB`), and smooth 120Hz scrolling.
- **Thick-Bar `libmpv` Video Player:** Universal playback (MKV, MP4, WebM, MOV, TS, AVI, FLV, 10-bit HEVC, AV1, VP9, AC3, EAC3, DTS, TrueHD, Opus, FLAC, styled `.ass`/`.ssa` subtitles), `13dp` thick frosted capsule seekbar with glowing scrub indicator, decoupled zero-snapback scrubbing, dynamic subtitle safe-zone lifting above the seekbar (`sub-margin-y`), bottom-up vertical Brightness & Volume/Boost capsules (`0–200%`), pinch-to-zoom, hold-anywhere `2.0x`, double-tap seek ripples, and Picture-in-Picture.
- **Bulletproof Screen-Lock Hold & Frame-1 Resume:** Singleton `AetherPlaybackEngine` keeps `libmpv` alive across screen locks and backgrounding (pause only, never destroys or reloads), redraws the frame cleanly on unlock, auto-resumes right where you left off (configurable in Settings), and sets `libmpv`'s `start` offset (`+sec`) before `loadfile` for instant Frame-1 resume with zero `0:00` flash. Solid `#000000` pre-orientation launch prevents split portrait/landscape glitches.
- **Chapters & Bookmarks:** Embedded MKV chapter tick marks on the seekbar, tappable current chapter title, Skip Intro/Outro prompt, Prev/Next chapter navigation, and Room-persisted timestamp bookmarks.
- **AI / GLSL Upscaling (`assets/shaders/`):** Optional on-device GPU shaders including `FSR`, `CAS`, `FSRCNNX`, `KrigBilateral`, and `Anime4K` with an **AI Auto Smart Governor**, debanding, and live A/B comparison.
- **Online & Local Subtitles:** Auto-discovery in `Subs/` / `Subtitles/`, dual subtitles, style customization, and a 2-tab Online Subtitles hub supporting **OpenSubtitles REST API v1** (with 64-bit moviehash matching) and **SubDL API** with automatic `.zip`/`.gz` extraction.
- **MX-Style Background Play:**
  - **Video:** Strictly **manual** via the HUD **Headphones** button (switches to zero-video `vid=no` + foreground `MediaSessionService`, long-press toggles session auto-bg). Locking the screen or pressing Home pauses cleanly without losing your place.
  - **Music / Audio:** **Automatic** background playback with Songs, Folders, Albums, and Artists tabs, synced `.lrc` lyrics, queue management, Shuffle/Repeat, and Sleep Timer with fade-out.
- **AES-256-CTR Private Vault:** Hardware-backed `AES-256-GCM` key envelope + seekable `AES-256-CTR` encrypted `.vlt` storage streamed via a local token-gated `127.0.0.1` HTTP Range server with `FLAG_SECURE` and biometric lock.
- **Global Natural Sorting:** Memoized multi-key sorting using `NaturalSortComparator` (`S01E01 < S01E02 < S01E10`, `Episode 2 < Episode 10`). Folders containing Season/Series or `SxxExx` files automatically default to **Natural Name ↑** while still honoring manual Global Sort choices.
- **Instant Persistent Thumbnail Cache:** 4-worker priority IO pool that tries Android 10+ `ContentResolver.loadThumbnail` first (with `2500 ms` per-file timeout fallback to `MediaMetadataRetriever`), permanently caches `360×202` JPEGs in `filesDir/thumb_cache/`, pre-indexes disk entries into an O(1) memory map, and resolves folder previews immediately from any cached video inside the folder.

---

## Architecture & Tech Stack

| Layer | Technology / Component |
| :--- | :--- |
| **Language & Runtime** | Kotlin 2.5.0, Coroutines & `StateFlow`, Android API 26+ |
| **UI & Theme** | Jetpack Compose, Material 3, True OLED `#000000` theme, Coil 3 |
| **Media Engine** | `libmpv` (`io.github.midasvo:libmpv`) wrapped by singleton `AetherPlaybackEngine` / `MpvPlayerEngine` |
| **Background Service** | AndroidX Media3 `MediaSessionService` (`AetherPlaybackService`) with `FOREGROUND_SERVICE_MEDIA_PLAYBACK` |
| **Persistence** | Room Database (media catalog, playback state, bookmarks, external sub paths) + DataStore Preferences |
| **Thumbnails** | `PersistentThumbnailRepository` (4-worker priority queue, `loadThumbnail` → `MediaMetadataRetriever`, `filesDir/thumb_cache/`) |
| **Search & Sorting** | Prefix Trie (`MediaSearchTrie`), Top-K Min-Heap, O(N) `LibraryGraphIndex`, `GlobalMediaSorter` + `NaturalSortComparator` |
| **Upscaling & Audio DSP** | GLSL shaders (`FSR`, `CAS`, `FSRCNNX`, `KrigBilateral`, `Anime4K`), 10-band EQ, AudioFocus, Bluetooth lip-sync profiles |
| **Security & Vault** | Android Keystore `AES-256-GCM` envelope + seekable `AES-256-CTR` `.vlt` + `127.0.0.1` Range server + Biometric auth |
| **Network Streaming** | SMB/LAN, WebDAV, FTP, HTTP/HTTPS with configurable RAM demuxer cache |

---

## Build Locally in Android Studio

### Prerequisites
- **Android Studio** (latest stable, with bundled JDK 17+)
- **Android SDK** matching `compileSdk` in `app/build.gradle.kts`
- Physical Android device (recommended for `libmpv` hardware decoding) or Emulator (API 26+)

### Steps
1. **Clone the repository:**
   ```bash
   git clone https://github.com/CodeSmithBS-404/AetherPlayer.git
   cd AetherPlayer
   ```
2. **Open in Android Studio:** Choose **File → Open**, select the repo root folder, and wait for Gradle Sync to complete.
3. **Run unit tests and build the Debug APK** (from terminal or Android Studio Gradle panel):
   - **Windows (PowerShell):**
     ```powershell
     .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --stacktrace
     ```
   - **macOS / Linux:**
     ```bash
     ./gradlew :app:testDebugUnitTest :app:assembleDebug --stacktrace
     ```
4. **Install & run on your USB device:** Click **Run** in Android Studio, or install the APK from:
   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```

---

## License Note

This project bundles [`io.github.midasvo:libmpv`](https://github.com/midasvo/libmpv-android), whose prebuilt native binaries (`libmpv.so`, FFmpeg, and linked GPL components) are effectively licensed under **GPL-3.0-or-later**.
