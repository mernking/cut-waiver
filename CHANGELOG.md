# Changelog

All notable changes to **Cut Weaver** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2026-12-19

### Added
- Multi-track non-overlapping NLE timeline with auto track creation, empty-track pruning, linked V/A sync, zoom-invariant thin waveforms, snapping, ripple delete, playhead-anchored placement, and track rename/layer reordering.
- Unified OpenGL ES render pipeline (`RenderProject`, `RenderMath`, `LayerDraw`, `ShaderLib`, `GradedVideoView`, `Compositor`, `ExportEngine`) sharing frame math and shaders across preview and export.
- Adaptive proxy system (`ProxyBuilder`, `ProxyStore`, `DeviceProfiler`) with `1:1`, `1:2`, `1:4`, and `1:8` preview quality ratios.
- Color grading workspace with Lift / Gamma / Gain / Offset wheels, Primaries controls, A/B bypass toggle, and live Waveform, RGB Parade, and Vectorscope scopes.
- 71 GLSL shader transitions (plus Cut / None) across 12 categories with animated miniature previews and category filters.
- 14 visual effects (including live Chroma Key color picker) and 19 stereo audio DSP effects plus 7 audio transitions.
- Split-screen Sound mixer with vertical channel faders, pan, mute/solo, peak meters, dropdown mastering presets, 7 LUFS loudness targets, and cross-correlation Audio Matching.
- On-device ONNX Runtime AI engine with 4 selectable Whisper FP16/FP32 transcription models, U2Netp Magic Subject matte mask, 9 mask types, SRT import, word-highlight caption presets, Cut Silence tool, and folder-scanning custom font importer.
- 11 keyframeable vector shapes with tight-fitting transform gizmos and Media Bin folders with batch deletion.
- Hardware-accelerated multi-track export (`MP4`/`MOV`, `H.264`/`H.265`, `720p`–`8K`/Custom, exact FPS cadence, loudness normalization).
- Automated GitHub Actions release workflow (`.github/workflows/release.yml`) with JVM unit tests, signed APK/AAB builds (or debug-preview fallback), SHA-256 checksums, and GitHub Releases publishing.

### Fixed
- Resolved `ImageReader_JNI` format mismatch (`0x23` vs `0x1`) by switching preview/transcoding `ImageReader` instances to `ImageFormat.YUV_420_888` with BT.601 stride/crop/rotation conversion.
- Fixed timeline zoom clip overlap, multi-track audio mixing, track volume attenuation, linked V/A volume sync, viewport aspect framing with `glScissor` culling, and long-audio waveform extraction.
- Fixed `MPEG4Writer` lifecycle double-stop errors, clip edge-drag context menu collisions, and project creation FPS labels.
