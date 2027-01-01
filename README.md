<div align="center">

<img src="docs/assets/hero-banner.jpg" alt="Cut Weaver — Mobile Video Editor & Color Grading Studio" width="100%" />

<br />

<img src="docs/assets/logo.png" alt="Cut Weaver Logo" width="108" height="108" />

# Cut Weaver

**Multi-layer mobile video editor, color grading suite, and audio mastering studio for Android.**

[![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024--36)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![OpenGL ES](https://img.shields.io/badge/Renderer-OpenGL%20ES%20%2F%20EGL14-5586A4?style=for-the-badge&logo=opengl&logoColor=white)](https://www.khronos.org/opengles/)
[![Media3](https://img.shields.io/badge/Media3-1.11.1-FF9100?style=for-the-badge&logo=youtube&logoColor=white)](https://developer.android.com/media/media3)
[![ONNX Runtime](https://img.shields.io/badge/On--Device%20AI-ONNX%201.20.0-005CED?style=for-the-badge&logo=onnx&logoColor=white)](https://onnxruntime.ai)

[![Release](https://img.shields.io/github/v/release/OWNER/REPO?style=flat-square&color=FF9100&label=latest%20release)](https://github.com/OWNER/REPO/releases)
[![Release Workflow](https://img.shields.io/github/actions/workflow/status/OWNER/REPO/release.yml?style=flat-square&label=release%20build)](https://github.com/OWNER/REPO/actions/workflows/release.yml)
[![Stars](https://img.shields.io/github/stars/OWNER/REPO?style=flat-square&color=F59E0B)](https://github.com/OWNER/REPO/stargazers)
[![Issues](https://img.shields.io/github/issues/OWNER/REPO?style=flat-square&color=3B82F6)](https://github.com/OWNER/REPO/issues)
[![Gradle](https://img.shields.io/badge/Gradle-9.3.1%20%7C%20AGP%209.1.1-02303A?style=flat-square&logo=gradle&logoColor=white)](https://gradle.org)

<p align="center">
  <a href="#-screenshots">Screenshots</a> •
  <a href="#-features">Features</a> •
  <a href="#-architecture">Architecture</a> •
  <a href="#-tech-stack">Tech Stack</a> •
  <a href="#-getting-started">Build &amp; Install</a> •
  <a href="#-releases">Releases</a> •
  <a href="#-star-history">Star History</a>
</p>

</div>

---

> **One Frame Model. Zero Guessing.** Cut Weaver pairs a DaVinci-inspired multi-track timeline with a unified OpenGL ES rendering pipeline, live RGB/Luma broadcast scopes, a 19-effect stereo DSP audio rack, and fully on-device Whisper &amp; U2Netp AI—no cloud uploads, no watermarks, no subscriptions.

---

## ✨ Highlights

<table>
  <tr>
    <td width="33%" valign="top">
      <h3>🎬 Multi-Layer NLE Timeline</h3>
      Non-overlapping tracks, auto track creation &amp; empty-track pruning, linked V/A sync, zoom-invariant waveforms, playhead-anchored placement, snapping, ripple delete, and track layer management.
    </td>
    <td width="33%" valign="top">
      <h3>🎨 Color Wheels &amp; Scopes</h3>
      Lift, Gamma, Gain, and Offset wheels with Primaries controls, A/B bypass toggle, and live Waveform, RGB Parade, and Vectorscope analyzers in split-screen studio layout.
    </td>
    <td width="33%" valign="top">
      <h3>⚡ Unified GPU Pipeline</h3>
      Shared <code>RenderProject</code> → <code>RenderMath</code> → <code>LayerDraw</code> frame model driving paused previews, live playback via <code>GradedVideoView</code>, and hardware OES export via <code>Compositor</code>.
    </td>
  </tr>
  <tr>
    <td width="33%" valign="top">
      <h3>🔀 71 GLSL Transitions</h3>
      Shader transitions spanning Dissolve, Slide, Wipe, Iris, Zoom, 3D, Warp, Light, Motion, Slice, and Stylized categories—with live animated preview tiles and direction/smoothness controls.
    </td>
    <td width="33%" valign="top">
      <h3>🎚️ Sound Mixer &amp; DSP Rack</h3>
      19 real-time stereo audio effects, 7 audio transitions, vertical track faders with peak meters, cross-correlation Audio Matching, and 7 LUFS mastering targets up to Cinema <code>-12 LUFS</code>.
    </td>
    <td width="33%" valign="top">
      <h3>🧠 On-Device ONNX AI</h3>
      Whisper Base EN bundled in-app + 3 downloadable ONNX models, U2Netp Magic Subject matte masks, Text-Based Script Editing, Cut Silence, and ML Kit active-speaker Reels reframing.
    </td>
  </tr>
  <tr>
    <td width="33%" valign="top">
      <h3>🤖 BYOK AI Editing Agent</h3>
      Bring your own Anthropic, OpenAI, or Localhost/Ollama keys. Clean Agent Chat replaces the timeline with Skills (OpenMotion, Iman Gadzhi, MrBeast), Sub-Agents, frame vision, and `@` citations.
    </td>
    <td width="33%" valign="top">
      <h3>✨ AbsentMotion &amp; EffectCraft</h3>
      Null Object parenting rigs, procedural motions (<code>Spring Pop</code>, <code>Swing</code>, <code>Wiggle</code>, <code>Pulse</code>, <code>3D Card Tilt</code>), cubic-Bézier keyframes, and velocity GLSL Motion Blur.
    </td>
    <td width="33%" valign="top">
      <h3>🗂️ Device Asset Library &amp; Resizer</h3>
      Link device B-roll/SFX/music folders via SAF with live subfolder browsing, and update any project's aspect ratio, dimensions, FPS, or proxy mode straight from the Home context menu.
    </td>
  </tr>
</table>

---

## 📸 Screenshots

| Timeline Editor | Color Grading & Scopes | Sound & Mastering | Hardware Export |
| :---: | :---: | :---: | :---: |
| <img src="docs/assets/screenshot-editor.jpg" alt="Cut Weaver Multi-Track Timeline Editor" width="210" /> | <img src="docs/assets/screenshot-color.jpg" alt="Cut Weaver Color Grading Wheels and Live Scopes" width="210" /> | <img src="docs/assets/screenshot-sound.jpg" alt="Cut Weaver Sound Mixer and Mastering Console" width="210" /> | <img src="docs/assets/screenshot-export.jpg" alt="Cut Weaver Export Settings" width="210" /> |
| Multi-track NLE with thin waveforms, aspect-locked viewport &amp; transform gizmo | Live RGB Parade &amp; Luma Waveform paired with Lift / Gamma / Gain wheels | Split-screen preview with vertical channel faders, pan, LED meters &amp; LUFS target | MP4/MOV, H.264/H.265, 720p–8K, FPS selector, loudness norm &amp; size estimate |

<sub><i>Note: Images above are studio UI showcase renders reflecting Cut Weaver's obsidian-and-amber interface palette (<code>#0C0C0E</code> / <code>#FF9100</code>). Drop real device captures into <code>docs/assets/</code> with the same filenames to swap them anytime.</i></sub>

---

## 🚀 Features

### 🎞️ Multi-Track Timeline & Media Management
- **Non-Overlapping Track Engine** — Moving or trimming clips automatically clamps against neighbors; dragging across or above tracks dynamically spawns typed lanes (`V` Video, `A` Audio, `T` Text/Caption, `S` Shapes) and prunes unused empty tracks.
- **Playhead-Anchored Linked V/A Import** — Single-file imports drop straight onto the playhead with linked video and audio grouped together; multi-file imports stage cleanly in the Media Bin without flooding the timeline.
- **Zoom-Invariant Professional Waveforms** — High-density thin vertical bars preserve crisp transient peaks and valleys at every zoom level.
- **Context Controls & Track Reordering** — Double-tap/re-tap a selected clip for quick actions (Copy/Paste Effects, Audio Match, Ripple Delete, Link/Unlink); long-press track headers to rename or reorder layers while keeping audio tracks strictly beneath visual tracks.
- **Full Keyframe Suite** — Keyframe transforms (position, scale, rotation, opacity), effect parameters (3 params + active clip ranges), masks, and parametric vector shapes with auto-keyframe recording.
- **Media Bin & Linked Device Asset Library** — Multi-select long-press deletion, custom folders, plus a **Device Library** tab browsing user-linked SAF folders with subfolder drill-down, auto-refresh on open, and search/filtering with zero broad storage permissions.
- **Home Project Dimensions & FPS Resizer** — Long-press any saved project card on Home and tap **Dimensions & FPS** to switch aspect presets (`16:9`, `9:16`, `1:1`, `4:5`, `21:9`, `4K`), custom even width×height, FPS (`24/25/30/50/60`), and proxy toggle without recreating projects.
- **Smart Auto-Save & Project Portability** — Serialized `.cweaver` JSON & `.cwarchive` packages with configurable auto-save (default: every `5s`) and Keystore-encrypted BYOK AI connectors.

### 🤖 BYOK AI Editing Director, Sub-Agents & Agent Chat Workspace
- **Multi-Profile BYOK Connectors** — Connect **Anthropic** (`/v1/messages`), **OpenAI** (`/v1/chat/completions`), or **Custom / Localhost** endpoints (Ollama, LM Studio, vLLM) in **Settings → AI Models**; keys are AES-256-GCM encrypted via Android Keystore (`ByokKeyVault`) and never written to plaintext settings JSON.
- **Clean Agent Chat Mode (`Agent` button in Top Bar)** — Replaces the timeline with an interactive AI workspace while keeping the live video viewport visible. Attach current preview screenshots (`+ Frame`), import files (`+ File`), pick creator Skills (`OpenMotion`, `Iman Essay`, `MrBeast Retention`, `Kinetic Captions`, `Cinema Grade`, `Podcast -> Reels`), or type `@` to cite timeline clips, Media Bin items, tracks, and linked Device Library files.
- **27 Live Timeline Tools & 3 Specialty Sub-Agents** — The Director delegates complex edits across `script_cutter` (Whisper transcription & dead-air cuts), `motion_designer` (Null rigs, AbsentMotion procedural physics, EffectCraft cards, and keyframes), and `sound_mixer` (SFX/music placement from your Device Library & audio FX). Every run applies live with a single-tap **Undo Run** checkpoint.

### ✨ AbsentMotion & EffectCraft Motion Graphics Engine
- **Null Object Parenting & Rigs** — Promote any clip to an invisible Null Controller (`isNullController`) and parent layers via `parentClipId` with cycle-safe hierarchical transform & opacity inheritance.
- **Procedural Motion Behaviors** — Real-time `Swing`, `Oscillate`, `Wiggle`, `Pulse`, `Spring Pop` (damped harmonic overshoot), and `3D Card Tilt` evaluated natively in `TransformMath` and `RenderMath`.
- **Velocity-Driven GLSL Motion Blur** — Per-clip `motionBlurAmount` computes frame-to-frame transform & rotational speed via `TransformMath.estimateVelocity` and drives directional `EffectType.MOTION_BLUR` on the GPU.
- **Creator Kinetic Caption & Motion Card Presets** — Built-in `IMAN_CARD` (frosted glass documentary card), `BEAST_BURST` (high-retention bold pop caption), and `OPENMOTION_CALLOUT` renderers.

### 🖥️ Unified OpenGL ES Render & Proxy Pipeline
- **Single Source of Truth** — `RenderMath.layerStack(project, timeMs)` resolves active clips, speed-mapped source times, evaluated keyframes, effect passes, masks, and active transitions once for all renderers.
- **Live Graded Playback** — Per-lane `GradedVideoView` surfaces apply GPU color grading, effects, masks, chroma key, transform, and opacity in real time during playback.
- **Viewport Scissoring (`glScissor`)** — Oversized and off-screen visual quads are clipped or culled outside the project aspect frame (highlighted by a subtle gray studio border).
- **Hardware OES Export Compositor** — Multi-track layers, PiP compositions, gaps, opacity, masks, transitions, and video speed changes render directly through OpenGL ES FBOs into `MediaCodec` surface input with explicit presentation timestamps honoring exact project FPS.
- **Adaptive Proxy System** — `DeviceProfiler`, `ProxyBuilder`, and `ProxyStore` generate deterministic playback/scrub proxies with preview quality ratios (`1:1`, `1:2`, `1:4`, `1:8`). Exports always read original source media—never proxies.
- **Hardware-Accelerated Sequential Decoding** — `ImageReader` configured with native `ImageFormat.YUV_420_888` plus BT.601 stride/crop/rotation-aware conversion eliminates frame buffer format mismatches.

<details>
<summary><b>🔀 View All 71 GLSL Transitions &amp; 14 Visual FX</b></summary>

#### GLSL Shader Transitions (`71` + Cut / None)
| Category | Count | Examples |
| :--- | :---: | :--- |
| **Dissolve** | 7 | Fade, Dip Color, Crosshatch, Color Distance, Fade Grayscale, Flash Fade, Overexposure |
| **Wipe** | 9 | Clock Wipe, Arrow Wipe, Diamond Wipe, Band Wipe, Billow Wipe, Brush Wipe, Rings Wipe, Bow Tie |
| **Stylized** | 9 | Glitch, Pixelize, Glitch Bands, Glitch Flicker, Glitch Displace, Kaleidoscope, Pixel Stretch, Doom Melt, Window Blinds |
| **Zoom** | 8 | Cross Zoom, Zoom Rings, Simple Zoom, Simple Zoom Out, Dreamy Zoom, Zoom In Out, Lens Push, Zoom Wipe |
| **Motion** | 8 | Whip Pan, Whip Spin, Whip Tilt, Bounce, Camera Shake, Pop In, Spin Top, Ring Spin |
| **3D** | 7 | Doorway, 3D Cube, Inside Cube, Puzzle Cube, Book Flip, Simple Flip, Cylinder Roll |
| **Light** | 7 | Dreamy Bloom, Luma Melt, Film Burn, Undulating Burn Out, Light Rays, Light Streaks, Spotlight Wipe |
| **Slide** | 6 | Wipe, Push Slide, Parallax Push, Slide Away, Stretch Slide, Split Slide In |
| **Iris** | 5 | Circle Open, Radial Sweep, Circle Iris, Rectangle Iris, Iris Fold |
| **Warp** | 2 | Swirl, Water Ripple |
| **Style** | 2 | Honeycomb, Hexagonalize |
| **Slice** | 1 | Window Slice |

<sub>Transitions include animated thumbnail previews and live category filtering. Ported entries from <a href="https://gl-transitions.com/">gl-transitions.com</a> retain upstream MIT attribution.</sub>

#### Visual Effects (`14`)
`Gaussian Blur` · `Cinema DOF` · `Warm Glow` · `Cinema Vignette` · `Film Grain` · `Chromatic Shift` · `Drift Zoom` · `Sharpen` · `Chroma Key (with live color picker)` · `Glitch / VHS` · `Radial Blur` · `Pixelate` · `Mirror / Flip` · `Posterize`

</details>

<details>
<summary><b>🎚️ View All 19 Audio DSP Effects, 7 Transitions &amp; 7 Mastering Targets</b></summary>

#### Stereo Audio DSP Rack (`19`)
| Group | Effects |
| :--- | :--- |
| **Tone &amp; Dynamics** | Parametric EQ (3-band Biquad), Compressor, Limiter, Transient Shaper, Saturation |
| **Cleanup &amp; Voice** | Noise Gate, De-Noise, Voice Isolation, Remove Silence, De-Esser, Auto-Duck |
| **Space &amp; Time** | Reverb (Schroeder comb/allpass), Delay / Echo, Fade In / Out |
| **Modulation &amp; Stereo** | Chorus, Flanger, Phaser (4-stage allpass), Stereo Widener (M/S), Pitch FX |

#### Audio Transitions (`7`)
`None` · `Crossfade` · `Equal Power` · `Exponential Fade` · `Tape Stop` · `Filter Sweep` · `Echo Out`

#### Mastering Loudness Targets (`7`)
| Target | Integrated Loudness | True Peak Ceiling |
| :--- | :---: | :---: |
| **Original / Raw** | Unscaled | `-1.0 dBTP` |
| **YouTube** | `-14.0 LUFS` | `-1.0 dBTP` |
| **TikTok / Reels** | `-14.0 LUFS` | `-1.0 dBTP` |
| **Spotify / Music** | `-14.0 LUFS` | `-1.0 dBTP` |
| **Podcast / Voice** | `-16.0 LUFS` | `-1.5 dBTP` |
| **TV / EBU R128** | `-24.0 LUFS` | `-2.0 dBTP` |
| **Cinema / Club** | `-12.0 LUFS` | `-1.0 dBTP` |

- **External Audio Matching** — Normalized cross-correlation envelope matcher automatically aligns separately recorded audio clips to reference camera video/audio tracks.
- **Individual Track &amp; Clip Controls** — Per-clip pan &amp; volume, synced track faders, mute/solo, and dropdown mastering preset selector.

</details>

<details>
<summary><b>🧠 View On-Device AI Models &amp; Caption Presets</b></summary>

#### Selectable ONNX Models (Downloaded On-Demand &amp; Cached Locally)
| Model | Language | Approx Size | Best For |
| :--- | :--- | :---: | :--- |
| **Whisper Tiny EN (FP16)** | English | ~48 MB | Fastest turnaround on mobile CPUs |
| **Whisper Base EN (FP16)** | English | ~92 MB | Higher accuracy English transcription |
| **Whisper Tiny Multi (FP16)** | 99 Languages | ~50 MB | Fast multilingual captions |
| **Whisper Base Multi (FP16)** | 99 Languages | ~95 MB | High-accuracy multilingual captions |
| **U2Netp (Magic Mask)** | Visual Matte | ~5 MB | Foreground person/subject segmentation |

- **Caption Workflows** — Import `.srt` files or run Whisper transcription directly from either the general Caption modal (multi-clip picker) or a selected clip's toolbar.
- **Caption Style Presets** — `None`, `YouTube Box`, `Clean Outline`, `Pill Pop`, `Word Highlight` (karaoke word timings), `Minimal Bold`, and `Lower 3rd Bar`.
- **Custom Fonts Folder Scanner** — Pick a folder once; Cut Weaver indexes and persists `.ttf`/`.otf` fonts across restarts and renders each font picker row in its actual typeface.
- **9 Mask Types** — Circle/Ellipse, Rectangle, Polygon, Freehand Bezier, Linear Split, Magic Subject AI, Motion Track, Luma Key, and Chroma Matte—supporting `Add`, `Subtract`, `Intersect` combine modes and `Cutout Frame` vs `Isolate FX Only` scopes.

</details>

### 📦 Export Formats & Presets
- **Aspect Presets**: `16:9 Wide (1920×1080)`, `9:16 Vertical (1080×1920)`, `1:1 Square (1080×1080)`, `4:5 Portrait (1080×1350)`, `21:9 Cinema (2560×1080)`, `4K 16:9 (3840×2160)`
- **Containers &amp; Codecs**: `MP4`, `MOV` · `H.264`, `H.265`
- **Resolutions**: `720p`, `Timeline`, `1440p`, `4K`, `8K`, or `Custom`
- **Audio**: Integrated multi-track mix, DSP chain, and loudness limiting muxed straight into the output file with real-time progress and estimated file size.

---

## 🏗️ Architecture

Cut Weaver uses a clean **MVVM + Unidirectional StateFlow** architecture backed by a single frozen frame graph (`RenderProject` → `RenderMath` → `LayerDraw`) shared across preview and export:

```mermaid
flowchart TB
    subgraph UI["Jetpack Compose UI (Material 3)"]
        Home["HomeScreen\nProjects &amp; Setup"]
        Editor["EditorScreen\nTimeline &amp; Inspector"]
        Color["ColorScreen\nWheels &amp; Scopes"]
        Sound["MasteringScreen\nFaders &amp; LUFS"]
        Export["ExportScreen\nCodec &amp; Output"]
    end

    VM["GradenViewModel\nSingle Source of Truth · StateFlow"]
    UI --> VM

    subgraph Model["Unified Frame Model"]
        Proj["GradenProject\n(.cwaiver JSON)"]
        RP["RenderProject\nFrozen Snapshot"]
        RM["RenderMath.layerStack()\nTiming · FX · Masks · Transitions"]
        LD["List&lt;LayerDraw&gt;"]
        Proj --> RP --> RM --> LD
    end

    VM --> Proj

    subgraph Render["OpenGL ES / EGL14 Pipeline"]
        Shader["ShaderLib\nShared GLSL Shaders"]
        Paused["GpuPreviewCompositor\nPaused / Scrub Exact Composite"]
        Live["GradedVideoView\nPer-Lane Live GL Playback"]
        Comp["Export Compositor\nOES Decoders → FBO → MediaCodec"]
        Shader --> Paused
        Shader --> Live
        Shader --> Comp
    end

    LD --> Paused
    LD --> Live
    LD --> Comp

    subgraph Subsystems["Audio, AI &amp; Proxy Engines"]
        Audio["AudioPlaybackEngine\nDspAudioEngine · LoudnessNormalizer\nAudioMatcherEngine"]
        AI["OnnxSpeechAndMaskEngine\nWhisper FP16 · U2Netp"]
        Proxy["ProxyBuilder · ProxyStore\nDeviceProfiler"]
    end

    VM --> Audio
    VM --> AI
    VM --> Proxy
    Audio --> Comp
```

### Project Structure

```text
.
├── .github/workflows/
│   └── release.yml                  # Automated CI test, APK/AAB build & GitHub Release workflow
├── docs/
│   ├── assets/                      # README banner, logo & UI showcase renders
│   └── superpowers/specs/           # Render pipeline & transition design specifications
├── app/
│   ├── build.gradle.kts             # App Gradle config (compileSdk 36, minSdk 24, signingConfigs)
│   └── src/
│       ├── main/java/com/example/
│       │   ├── MainActivity.kt
│       │   ├── model/               # EditorModels.kt (projects, tracks, clips, 71 transitions, FX)
│       │   ├── viewmodel/           # GradenViewModel.kt (playback, undo/redo, editing actions)
│       │   ├── render/              # Unified OpenGL ES pipeline
│       │   │   ├── RenderProject.kt / RenderMath.kt / LayerDraw.kt
│       │   │   ├── gl/              # EglCore.kt, GlUtil.kt, ShaderLib.kt
│       │   │   ├── preview/         # GradedVideoView.kt
│       │   │   ├── export/          # Compositor.kt, VideoSource.kt, VideoEncoder.kt, ExportAudio.kt, ExportEngine.kt
│       │   │   └── proxy/           # ProxyBuilder.kt, ProxyStore.kt, DeviceProfiler.kt
│       │   ├── engine/              # Audio DSP, matching, ONNX AI, shapes/masks, scopes, timeline math
│       │   └── ui/
│       │       ├── navigation/      # GradenNavHost.kt
│       │       ├── screens/         # Home, Editor, Color, Mastering, Export, Settings
│       │       ├── components/      # Timeline, Viewport, Scopes, Inspector, Media Bin, Toolbars
│       │       └── theme/           # Obsidian & Amber Material 3 studio design tokens
│       └── test/java/com/example/   # GradenCoreTddTest, ProxyStoreTest, ExampleRobolectricTest
├── CHANGELOG.md                     # Version history (Keep a Changelog format)
├── RELEASE_NOTES.md                 # Detailed release notes for v1.0.0
└── README.md
```

---

## 🛠️ Tech Stack

| Layer | Technology | Version |
| :--- | :--- | :--- |
| **Language** | Kotlin | `2.4.21` |
| **UI Toolkit** | Jetpack Compose + Material 3 + Window Size Class | BOM `2024.09.00` |
| **Navigation** | Navigation Compose (`kotlinx.serialization`) | `2.8.9` |
| **Media &amp; Playback** | AndroidX Media3 (ExoPlayer, Transformer, Effect, Extractor, Inspector) | `1.11.1` |
| **Graphics &amp; Shaders** | OpenGL ES / EGL14 + Custom GLSL Shader Library | Platform |
| **On-Device AI** | ONNX Runtime Android (Whisper FP16/FP32 &amp; U2Netp) | `1.20.0` |
| **Networking** | OkHttp (on-demand ONNX model downloads) | `4.10.0` |
| **Image Loading** | Coil Compose | `2.7.0` |
| **Async &amp; Serialization** | Kotlin Coroutines + `kotlinx.serialization-json` | `1.10.2` / `1.8.0` |
| **Build System** | Android Gradle Plugin / Gradle Wrapper | `9.1.1` / `9.3.1` |
| **Testing** | JUnit 4, Robolectric (`GraphicsMode.NATIVE`), Coroutines Test | `4.13.2` / `4.16.1` |
| **Target Platform** | Android `minSdk 24` · `targetSdk 36` · `compileSdk 36.1` | Java 11 bytecode |

---

## 🧑‍💻 Getting Started

### Prerequisites
- **Android Studio** (Meerkat / latest supporting AGP `9.1.1` and API `36`)
- **JDK 17+** (Gradle 9.3.1 runtime; app compiles to Java 11 bytecode)
- **Android SDK** with Platform `36` installed

### Clone & Build

```bash
# 1. Clone the repository
git clone https://github.com/OWNER/REPO.git
cd REPO

# 2. Run the unit test suites (including AI Agent, Motion Graphics & Studio Expansion)
./gradlew :app:testDebugUnitTest --tests "com.example.StudioExpansionSuiteTest" --tests "com.example.EditorFixesRegressionTest" --tests "com.example.GradenCoreTddTest" --tests "com.example.ProxyStoreTest"

# 3. Build a debug APK
./gradlew :app:assembleDebug
```

### Manual Verification Checklist
1. **Device Asset Library**: Open **Settings → General → Device Asset Library Folders → Link Device Folder**, pick a folder containing video/audio subfolders, then open the **Media Bin** in any project and switch to **Device Library** to drill into subfolders and tap an item to insert it.
2. **Home Project Dimensions**: On **Home**, long-press a project card → **Dimensions & FPS** → switch between `9:16` / `16:9` / custom `1080×1920` and `60 fps` → confirm the project card badge and Editor canvas update immediately.
3. **AbsentMotion & EffectCraft**: Select a text/image/shape clip → **Inspector → Track**, enable **Null Controller** on a parent clip or select a parent under **Parent Rig**, pick `SPRING_POP` or `CARD_TILT_3D`, raise **Velocity Motion Blur**, and scrub across the preview.
4. **BYOK AI Agent**: Add an OpenAI, Anthropic, or Localhost profile in **Settings → AI Models** (and tap **Test Connection**), open a timeline with talking audio, tap **Agent** in the top bar, choose a Skill (e.g., `Iman Essay` or `MrBeast Retention`), attach a frame or cite `@clip`, send a prompt, inspect collapsible tool traces, and verify **Undo Run** reverts the run cleanly.

The debug APK is generated at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Signed Release Build (Local)

The `release` signing configuration in `app/build.gradle.kts` reads environment variables (key alias is `upload`):

```bash
export KEYSTORE_PATH=/path/to/my-upload-key.jks
export STORE_PASSWORD="your-store-password"
export KEY_PASSWORD="your-key-password"

./gradlew :app:assembleRelease :app:bundleRelease
```

---

## 🚢 Releases

Cut Weaver ships with an automated GitHub Actions release pipeline at [`.github/workflows/release.yml`](.github/workflows/release.yml).

### How It Works
- **Tag Trigger**: Push a semantic version tag matching `v*` (for example, `git tag v1.0.0 && git push origin v1.0.0`).
- **Manual Trigger**: Run **Actions → Build &amp; Release APK/AAB → Run workflow** with a version tag (e.g., `v1.0.0`) and optional pre-release flag.
- **Pipeline Steps**:
  1. Sets up JDK 17, Android SDK, and Gradle caching.
  2. Runs unit tests (`GradenCoreTddTest` &amp; `ProxyStoreTest`).
  3. Builds a **signed Release APK + AAB** when signing secrets are present—or safely falls back to a **debug-signed preview APK** (from `debug.keystore.base64`) on unconfigured forks so your first release succeeds out of the box.
  4. Generates `SHA256SUMS.txt` checksums for every attached binary.
  5. Extracts matching version notes from [`RELEASE_NOTES.md`](RELEASE_NOTES.md) and publishes the GitHub Release with attached APK/AAB artifacts.

### Optional GitHub Repository Secrets (For Play-Ready Signed Releases)

Go to **Settings → Secrets and variables → Actions** and add:

| Secret Name | Description |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` keystore containing key alias **`upload`** |
| `RELEASE_STORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_PASSWORD` | Private key password for alias **`upload`** |

```bash
# Encode your keystore locally (macOS / Linux)
base64 -w 0 my-upload-key.jks   # Linux
base64 -i my-upload-key.jks | tr -d '\n'   # macOS
```

📄 Read full release highlights in **[`RELEASE_NOTES.md`](RELEASE_NOTES.md)** and version history in **[`CHANGELOG.md`](CHANGELOG.md)**.

---

## ⭐ Star History

If Cut Weaver helps your mobile video editing or Android graphics learning, consider starring the repository!

> <sub><i>Replace <code>OWNER/REPO</code> in the image links below with your GitHub username and repository name once pushed.</i></sub>

<a href="https://star-history.com/#OWNER/REPO&Date">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=OWNER/REPO&type=Date&theme=dark" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=OWNER/REPO&type=Date" />
   <img alt="GitHub Star History Chart" src="https://api.star-history.com/svg?repos=OWNER/REPO&type=Date" width="100%" />
 </picture>
</a>

---

## 🤝 Contributing

Contributions, shader transitions, DSP modules, and bug reports are welcome!

1. Fork the repository and create a feature branch (`git checkout -b feat/my-feature`).
2. Keep unit tests green (`./gradlew :app:testDebugUnitTest --tests "com.example.GradenCoreTddTest" --tests "com.example.ProxyStoreTest"`).
3. Follow Material 3 &amp; dark-studio theme tokens in `ui/theme/Color.kt` (no hardcoded hex strings in Composables).
4. Open a Pull Request describing the change and attaching screenshots for UI updates.

---

## 📜 Credits & Attributions

- **GLSL Transitions**: Community shaders ported from [gl-transitions.com](https://gl-transitions.com/) (MIT License; individual authors credited in `EditorModels.kt`).
- **On-Device Speech Models**: [OpenAI Whisper](https://github.com/openai/whisper) converted to ONNX (via Hugging Face `onnx-community` / `Xenova` mirrors).
- **Subject Segmentation**: [U-2-Net / U2Netp](https://github.com/xuebinqin/U-2-Net) lightweight foreground matte model.
- **Media Foundation**: [AndroidX Media3](https://developer.android.com/media/media3) &amp; [ONNX Runtime](https://onnxruntime.ai/).

---

<div align="center">

<sub>Built with Kotlin, Jetpack Compose, OpenGL ES, Media3, and ONNX Runtime.</sub>

</div>
