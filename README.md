# Atlas Music

**A local-first Android music player with a studio-grade audio engine, custom Theme Maker, and zero telemetry.**

No accounts, no ads, no subscriptions, and no listening history uploaded anywhere. Atlas Music plays what lives on your device—indexed from Android's `MediaStore` and any SAF folder tree you choose—backed by a custom 64-bit float DSP pipeline, real/procedural cover art, parallel authorized downloads, and full UI theming.

```text
┌────────────────────────────────────────────────────────────────────┐
│  YOUR DEVICE (Offline-First)                                       │
│                                                                    │
│  MediaStore ──┐                                                    │
│  SAF Tree    ──┼─► Room (v5) ──► Jetpack Compose UI (Custom/Presets)│
│  Local Files ─┘        ▲                     │                     │
│                        │                     ▼                     │
│  Parallel yt-dlp ──────┘           Media3 PlaybackService          │
│  (1×–4× workers, HTTPS + CC gate)    └─► ExoPlayer + Atlas DSP ──► DAC / BT / Notification / Widgets
└────────────────────────────────────────────────────────────────────┘
```

---

## Quick Start

**Requirements:** JDK 17 · Android SDK (API 35) · Android 13+ device (`minSdk 33`)

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME

# Run offline JVM unit tests (85 tests)
./gradlew :app:testDebugUnitTest

# Build Debug & R8-minified Release APKs
./gradlew :app:assembleDebug :app:assembleRelease
```

```bash
# Install debug APK on a connected device/emulator
adb install app/build/outputs/apk/debug/app-debug.apk
```

Custom library roots can be scoped anytime via **Settings → Library → Music folder → Change** (persisted SAF permissions).

---

## Highlights & Capabilities

### 1. Sound Studio (Studio DSP Pipeline)
Atlas runs a dedicated PCM audio processor (`AtlasDspAudioProcessor` + session effects) built for headphones, IEMs, and USB DACs:
- **Full Parametric EQ:** Add, toggle, and remove bands (`Peak`, `Low Shelf`, `High Shelf`, `Low Pass`, `High Pass`, `Band Pass`, `Notch`) with interactive drag nodes on the frequency-response graph and independent **Freq / Gain / Q** sliders.
- **Live FFT Spectrum Analyzer & EQ Suggestions:** Real-time frequency spectrum overlay on the EQ canvas with **Analyze & Suggest EQ** recommendations.
- **Per-Output Device Profiles & A/B Slots:** Separate stored profiles that switch automatically between phone speaker, wired headset, USB DAC, and Bluetooth outputs, plus instant **Slot A / Slot B / Bypass** comparison.
- **AutoEQ & Harman Targets:** 33 curated headphone targets plus custom AutoEQ `.txt` curve imports and EqualizerAPO / Wavelet **Import / Export**.
- **10 Parametric Presets & 2D Tone Pad:** Flat, Harman Warm, V-Shape Clarity, Vocal Focus, Bass Boost, Acoustic, Rock, Jazz, Electronic, and Night—plus the interactive **Find Your Sound** X/Y pad.
- **Mastering & Spatial Controls:** 4× inter-sample **True-Peak Limiter**, gated **LUFS loudness normalization**, **Auto anti-clipping headroom**, **Headphone Crossfeed**, **M/S Soundstage Width**, **L/R Pan Balance**, and a **reorderable 5-stage DSP chain**.

### 2. Custom Theme Maker & Curated Palettes
Open **Settings → Appearance → Theme Maker** to design your own interface theme:
- **Live App Preview & WCAG 2.1 Contrast Audit:** Real miniature UI preview plus continuous contrast ratios (`Text/Bg`, `Text/Card`, `Accent/Bg`, `Btn label` with `AAA`/`AA`/`Low` indicators) and one-tap **Auto-fix contrast**.
- **HSL Spectrum & Precision Inputs:** Dark/Light polarity toggle, **Surprise me** harmonious generator, **Remix preset** starter loader (across System/Dark/Light and 10 curated palettes: Mocha, Latte, Gruvbox, Tokyo Night, Nord, Dracula, Kanagawa, Rosé Pine, Everforest, Oxocarbon), gradient **Hue / Saturation / Lightness** bars, `#RRGGBB` input with clipboard copy/paste, and quick swatches.
- **Saved Themes & Share Codes:** Save up to 24 custom palettes on-device and share/import them via compact `atlastheme1|...` codes.

### 3. Playback Controls, Visualizer & Queue
- **Now Playing:** Horizontal **swipe-to-skip** artwork frame, `-10s` / `+10s` step seek, playback speed picker (`0.5×–2.0×`), live countdown **Sleep Timer** (`10–60 min` + **Pause after current track**), `Add to playlist`, live output device chip, per-track **Real vs. Generated** cover toggle, and 14 animated canvas visualizers (split-pane UI in landscape).
- **MiniPlayerBar:** Persistent Previous, Play/Pause, Next controls, swipe-to-skip gesture, and buffering progress bar.
- **Redesigned Queue:** Split **Previous / Now Playing / Up Next** sections with remaining duration summary, quick chips (**Current**, **Shuffle next**, **Clear next**), vertical **drag-to-reorder** handles, `Play next`, overflow actions, duplicate-safe item tracking, and **Save as playlist**.
- **System Integration:** Media3 foreground service, lockscreen artwork & notification controls, Quick Settings tile, and **7 home-screen widgets** (Now Playing, Small, Large, Sleep, Focus, Tools, Stats).

### 4. Library, Smart Cover Art & Offline Lyrics
- **MediaStore + SAF Indexing:** Recursive scanning, folder exclusions, substring search across tracks/albums/artists/genres/folders, duplicate fingerprint detection (`DuplicatesScreen`), and batch unknown-tag cleanup.
- **Flexible Cover Art:** Switch globally or per track between real embedded/cached artwork and 12 deterministic procedural sleeve variants seeded from file metadata/content (`Settings → Appearance → Cover art`).
- **Offline Metadata & Lyrics:** Embedded tag editing via `mutagen` (ID3, FLAC, Ogg/Opus, MP4/M4A) plus offline synced `.lrc` sidecar and embedded `USLT` lyrics viewer.

### 5. Parallel Downloader & Playlist Folders (User-Initiated)
Built around bundled Chaquopy + `yt-dlp` (with SHA-256-verified PyPI updates and one-tap rollback):
- **1×–4× Parallel Queue:** Configurable worker concurrency synced across Downloads and Settings, with multi-task foreground notification progress.
- **Playlists, Folders & Tracklist Rebuild:** Preview full YouTube/SoundCloud sets, paste bare `"Artist - Song"` lists or channel `@handles`, and toggle **Create Atlas playlist** + **Save into a new folder** (`Music/Atlas Music/<Folder>` or custom SAF directory).
- **License-First SoundCloud Gate:** Enforces Creative Commons licensing (`cc-*` / `cc0`) before bytes are saved (`SoundCloudGate`).

### 6. Tools & Easter Egg
- **Tools Hub:** Sound Studio, **Focus Pomodoro timer** (ambient ducking, session history, streaks), Sleep timer, Library care, Downloads, and Settings.
- **Classic iPod Mode:** Tap the version row in **Settings** 5 times to switch into an interactive click-wheel UI with matte shell finishes and haptic scroll feedback.

---

## Security & Privacy Architecture

- **Zero Telemetry / Local Storage:** Libraries, playlists, history, custom themes, and DSP presets remain local (`Room` v5 + `DataStore`). Cloud backups are disabled (`android:allowBackup="false"`).
- **SSRF & Network Hardening (`NetworkSecurity`):** Cover art lookups and `yt-dlp` updates enforce `https`-only requests, disable SSL-downgrade redirects, resolve through `safePublicDns` (blocking loopback, RFC 1918 private networks, CGNAT, link-local, and IPv6 ULA), and cap downloaded images (`<= 6 MB`, dimension-checked) to prevent decompression bombs. Both Kotlin and Python (`atlas_ytdlp.py`) validate redirect hops.
- **IPC, Intent & File Path Safety:** `AtlasPlaybackService` restricts output-routing and focus-volume commands to Atlas's own package UID; `MainActivity` restricts external `ACTION_VIEW` intents to safe content URIs; playlist subfolder names reject traversal segments (`..`, separators, hidden dot prefixes); AutoEQ/custom-theme imports enforce bounded lengths and finite numeric sanitization.

---

## Architecture

```text
app/src/main/java/com/atlas/music/
├─ data/          # Room v5 entities, DAOs, migrations (3→4→5), Music/Playlist/Artwork/Lyrics repos
├─ di/            # ServiceLocator (manual DI), AtlasSettings, Preferences DataStore repository
├─ downloads/     # DownloadManager (1×–4× coroutine pool), foreground service, Chaquopy Python bridge, YtdlpUpdater
├─ dsp/           # AtlasDspAudioProcessor (biquads, FFT spectrum, limiter, LUFS, crossfeed), AutoEqParser, presets
├─ playback/      # Media3 AtlasPlaybackService, PlaybackConnection, notification deck, QS tile
├─ ui/            # Jetpack Compose screens (Home, Library, Search, NowPlaying, Queue, Downloads, Settings, ThemeMaker, Tools, iPod)
├─ util/          # NetworkSecurity, QueueMath, AudioDspMath, CoverArt, UrlValidator, SoundCloudGate, TracklistParser
└─ widgets/       # 7 AppWidget receivers & remote layouts
```

---

## Honest Tradeoffs

| Area | Current Behavior |
|---|---|
| **Pre-v3 Upgrades** | Room uses explicit `MIGRATION_3_4` and `MIGRATION_4_5`; very old pre-v3 installs fall back destructively (`fallbackToDestructiveMigration`). |
| **DSP Pipeline Support** | Parametric biquads, crossfeed, and true-peak limiting run inside `AtlasDspAudioProcessor`; some OEM Bluetooth/HAL paths apply downstream processing beyond app control. |
| **Sleep Timer & Process Kill** | Sleep countdown runs in-process with the playback service rather than scheduling an independent `WorkManager` wake alarm. |
| **SAF File Rewriting** | Embedded tag writes succeed directly on writable local files via `mutagen`; read-only external SAF trees persist tag edits inside Atlas's database only. |
| **Release Signing Keys** | The repository intentionally contains no keystore; local `./gradlew :app:assembleRelease` emits `app-release-unsigned.apk` ready for `zipalign` + `apksigner` with your signing key. |

---

## Build Verification Status (`v1.1.0`)

| Check | Result |
|---|---|
| `./gradlew :app:testDebugUnitTest` | Verified offline JVM suite (`85` tests — updated per build) |
| `./gradlew :app:assembleDebug` | Debug APK with bundled Python 3.14 runtime |
| `./gradlew :app:assembleRelease` | R8 minified + shrunk release build & `lintVitalAnalyzeRelease` |
| Emulator (`atlas_test2`, Android 15) | Verified Debug Dark/Landscape/Custom + Signed R8 Release Light |

---

## License & Responsible Use

Open source for personal, non-commercial auditing and listening. Bundled dependencies (`yt-dlp`, `mutagen`, `Chaquopy`, `Media3`, `Coil`, `Room`, `OkHttp`) retain their respective licenses. Only download audio you own or are explicitly authorized to save; Creative Commons verification (`SoundCloudGate`) is enforced in software.
