# Cut Weaver v1.0.0 — Release Notes

> **Release Date:** December 2026  
> **Application ID:** `com.aistudio.graden.kxmpzq`  
> **Version Code / Name:** `1` / `1.0`  
> **Platform:** Android 7.0+ (`minSdk 24`, `targetSdk 36`, `compileSdk 36.1`)

---

## 🎉 Initial Public Release

**Cut Weaver v1.0.0** is the inaugural release of our multi-layer mobile video editor, color grading suite, and audio mastering studio built with Kotlin, Jetpack Compose (Material 3), OpenGL ES, AndroidX Media3, and ONNX Runtime.

This release unifies real-time previewing, live graded playback, and multi-track hardware-accelerated export around a single frame graph (`RenderProject` → `RenderMath` → `LayerDraw`).

---

## ✨ What's New

### 🎬 Multi-Track Non-Overlapping Timeline
- Dynamic non-overlapping track engine with automatic lane creation (`V`, `A`, `T`, `S`) and empty-track pruning.
- Linked video/audio editing so paired clips move, trim, and ripple-delete in sync.
- Playhead-anchored clip placement: single imports drop straight onto the timeline; multi-file imports stage neatly in the Media Bin.
- Zoom-invariant thin waveform bars inspired by desktop DAWs (Logic Pro / FL Studio).
- Track context menu for custom renaming and layer reordering while keeping audio tracks strictly beneath visual tracks.
- Double-tap / re-tap clip context menu (Copy/Paste Effects, Match Audio, Ripple Delete, Link/Unlink) eliminating accidental drag popups.
- Media Bin folders with long-press multi-select batch deletion.
- Auto-saving `.cwaiver` JSON project files (default `5s` interval) with support for deleting all projects.

### 🖥️ Unified OpenGL ES Render Pipeline & Smart Proxies
- Shared `RenderMath` + `ShaderLib` GLSL pipeline driving paused/scrubbed exact composites, live playback via per-lane `GradedVideoView`, and hardware OES export via `Compositor`.
- Exact aspect-ratio preview frame bordered by a crisp hairline gray guide; `glScissor` cropping and off-screen quad culling eliminate wasted fragment rendering.
- Adaptive `ProxyBuilder` / `ProxyStore` / `DeviceProfiler` system with `1:1`, `1:2`, `1:4`, and `1:8` preview quality ratios—exports always read original source media.
- Native `ImageFormat.YUV_420_888` `ImageReader` decoding with BT.601 stride, crop-rect, and rotation handling.

### 🎨 Color Grading & Live Broadcast Scopes
- Lift, Gamma, Gain, and Offset color wheels alongside Primaries adjustments.
- Real-time Luma Waveform, RGB Parade, and Vectorscope analyzers.
- Split-screen Color workspace with instant A/B grade bypass toggle.

### 🔀 71 GLSL Transitions & 14 Visual FX
- **71 GLSL Shader Transitions** (plus Cut / None) across 12 categories: Dissolve, Slide, Wipe, Iris, Zoom, 3D, Warp, Light, Motion, Slice, Style, and Stylized—with animated miniature previews and category filter chips.
- **14 Visual Effects**: Gaussian Blur, Cinema DOF, Warm Glow, Cinema Vignette, Film Grain, Chromatic Shift, Drift Zoom, Sharpen, Chroma Key (with live clip color picker), Glitch/VHS, Radial Blur, Pixelate, Mirror/Flip, and Posterize.
- Keyframeable parameters (`3` parameters + active range sliders) across clips and shapes.

### 🎚️ Sound Mixer, 19-Effect DSP Rack & Audio Matching
- **Sound** split-screen workspace featuring vertical track faders, pan controls, mute/solo switches, peak meters, and a dropdown mastering preset picker.
- **19 Real-Time Stereo Audio DSP Effects**: Parametric EQ, Compressor, Limiter, Noise Gate, De-Noise, Voice Isolation, Remove Silence, De-Esser, Auto-Duck, Reverb, Delay/Echo, Chorus, Flanger, Phaser, Saturation, Stereo Widener, Transient Shaper, Pitch FX, and Fade In/Out.
- **7 Audio Transitions**: Crossfade, Equal Power, Exponential Fade, Tape Stop, Filter Sweep, Echo Out, and None.
- **7 LUFS Mastering Targets**: Original/Raw, YouTube (`-14`), TikTok/Reels (`-14`), Spotify (`-14`), Podcast (`-16`), TV/EBU R128 (`-24`), and Cinema (`-12`).
- **Audio Matching**: Normalized cross-correlation envelope sync for aligning externally recorded audio clips to camera video/audio.

### 🧠 On-Device AI, Captions, Shapes & Typography
- **4 Selectable Whisper FP16/FP32 ONNX Models** for offline transcription:
  - Whisper Tiny EN (~48 MB)
  - Whisper Base EN (~92 MB)
  - Whisper Tiny Multi — 99 languages (~50 MB)
  - Whisper Base Multi — 99 languages (~95 MB)
- **U2Netp Magic Subject AI Matte** (~5 MB) plus 8 geometric/keying mask types (9 total) with `Add` / `Subtract` / `Intersect` combine modes.
- Caption workflow supporting `.srt` import, multi-clip or per-clip auto-generation, word-by-word highlight timings, and `None` unstyled mode.
- Cut Silence waveform-bar tool and persistent folder-scanning custom font importer rendered with live font styling.
- **11 Keyframeable Vector Shapes** with tight-fitting transform gizmos.

### 📦 Export Engine
- Multi-track OpenGL ES compositor rendering directly into `MediaCodec` surface input with exact integer frame cadence honoring project FPS.
- `MP4` / `MOV` containers, `H.264` / `H.265` codecs, `720p` / `Timeline` / `1440p` / `4K` / `8K` / `Custom` resolutions, and aspect presets (`16:9`, `9:16`, `1:1`, `4:5`, `21:9`).
- Integrated audio mix, DSP chain, and loudness limiting with estimated file size and progress bar.

---

## 🛠️ Key Stability & Bug Fixes Included
- Fixed `E/ImageReader_JNI: Producer output buffer format: 0x23, ImageReader configured format: 0x1` by migrating preview and transcoding `ImageReader` surfaces to native `ImageFormat.YUV_420_888` with BT.601 conversion.
- Fixed overlapping clips during timeline zooming and stabilized multi-track simultaneous audio playback.
- Fixed `MPEG4Writer: Stop() called but track is not started or stopped` with guarded muxer lifecycle tracking.
- Fixed track volume sliders not attenuating active audio lanes and linked video/audio volume sync.
- Fixed aspect ratio distortion across portrait/landscape viewports and clipped oversized layers via `glScissor`.
- Fixed project creation FPS labels (replacing `20p`/`40p` with proper FPS formatting).
- Fixed clip edge-trim gestures accidentally opening the context menu.
- Fixed long-audio waveform generation gaps and empty renders.

---

## 📋 System Requirements
- **OS:** Android 7.0 (API 24) or higher (recommended: Android 12+ / API 31+ for optimal hardware video decoding and OpenGL ES throughput).
- **Storage:** ~100 MB for the app, plus ~50–100 MB per optional on-device Whisper ONNX model you choose to download.
- **Permissions:** Zero broad media storage permissions required—imports use the Android Storage Access Framework.

---

## 📲 Installation & Verification

1. Download the `.apk` asset from this release page (`Cut-Weaver-v1.0.0-release.apk` or `Cut-Weaver-v1.0.0-preview-debug.apk`).
2. *(Optional)* Verify the file integrity against `SHA256SUMS.txt`:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```
3. On your Android device, open the downloaded APK and allow **Install unknown apps** if prompted.

---

## ⚠️ Known Notes
- Pixel-exact shader transitions render during paused/scrub preview and in exported videos; live playback uses fast geometric `Look` approximations on per-lane surfaces to maintain smooth frame pacing.
- 10-bit / HDR export encoding is reserved for a future release; current exports render crisp 8-bit SDR.
- On-device Whisper and U2Netp models download on demand the first time you invoke transcription or Magic Subject AI.

---

*Built with Kotlin, Jetpack Compose, OpenGL ES, AndroidX Media3, and ONNX Runtime.*
