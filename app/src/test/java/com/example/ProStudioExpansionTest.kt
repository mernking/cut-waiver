package com.example

import com.example.engine.ActiveSpeakerReframeEngine
import com.example.engine.CompositingMathEngine
import com.example.engine.EffectPresetsCatalog
import com.example.engine.MulticamEngine
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.TextBasedEditingEngine
import com.example.model.BlendMode
import com.example.model.ClipTransform
import com.example.model.CornerPinSpec
import com.example.model.EffectType
import com.example.model.GradenProject
import com.example.model.LiquifyTool
import com.example.model.MatteMode
import com.example.model.MediaType
import com.example.model.MeshWarpSpec
import com.example.model.MotionTrackerSpec
import com.example.model.MulticamAngle
import com.example.model.MulticamGroup
import com.example.model.ReframeKeyframe
import com.example.model.ReframeMode
import com.example.model.RotoRefinement
import com.example.model.RotoStroke
import com.example.model.MaskPoint
import com.example.model.StabilizationSample
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.TrackKeyframe
import com.example.model.VirtualCamera3D
import com.example.model.CaptionWordTiming
import com.example.render.gl.ShaderLib
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class ProStudioExpansionTest {

    // -------------------------------------------------------------------------
    // 1. Compositing Math: Blend Modes & Mattes
    // -------------------------------------------------------------------------

    @Test
    fun blendModes_matchCompositingSemantics() {
        assertEquals(0.8f, CompositingMathEngine.blendChannel(0.2f, 0.8f, BlendMode.NORMAL), 1e-4f)
        assertEquals(0.25f, CompositingMathEngine.blendChannel(0.5f, 0.5f, BlendMode.MULTIPLY), 1e-4f)
        assertEquals(0.75f, CompositingMathEngine.blendChannel(0.5f, 0.5f, BlendMode.SCREEN), 1e-4f)
        assertEquals(1.0f, CompositingMathEngine.blendChannel(0.7f, 0.8f, BlendMode.ADD), 1e-4f)
        assertEquals(0.6f, CompositingMathEngine.blendChannel(0.2f, 0.8f, BlendMode.DIFFERENCE), 1e-4f)
        assertEquals(0.5f, CompositingMathEngine.blendChannel(0.5f, 0.5f, BlendMode.OVERLAY), 1e-4f)
        assertEquals(0.5f, CompositingMathEngine.blendChannel(0.5f, 0.5f, BlendMode.SOFT_LIGHT), 1e-4f)
    }

    @Test
    fun matteModes_computeAlphaAndLumaInversions() {
        assertEquals(0.3f, CompositingMathEngine.evaluateMatteAlpha(1f, 1f, 1f, 0.3f, MatteMode.ALPHA), 1e-4f)
        assertEquals(0.7f, CompositingMathEngine.evaluateMatteAlpha(1f, 1f, 1f, 0.3f, MatteMode.INVERTED_ALPHA), 1e-4f)
        assertEquals(1.0f, CompositingMathEngine.evaluateMatteAlpha(1f, 1f, 1f, 0.0f, MatteMode.LUMA), 1e-4f)
        assertEquals(0.0f, CompositingMathEngine.evaluateMatteAlpha(1f, 1f, 1f, 1.0f, MatteMode.INVERTED_LUMA), 1e-4f)
    }

    // -------------------------------------------------------------------------
    // 2. Point Motion Tracker & Child Offset Propagation
    // -------------------------------------------------------------------------

    @Test
    fun motionTracker_tracksShiftedPatchAndInterpolatesChildDelta() {
        val w = 48
        val h = 48
        val prev = FloatArray(w * h)
        val curr = FloatArray(w * h)
        // Put a bright 5x5 block at (20,20) in prev and shifted (+4, -3) to (24,17) in curr
        for (y in 18..22) for (x in 18..22) prev[y * w + x] = 1f
        for (y in 15..19) for (x in 22..26) curr[y * w + x] = 1f

        val (nx, ny, conf) = CompositingMathEngine.trackPointStep(prev, curr, w, h, 20f / w, 20f / h, patchRadius = 4, searchRadius = 6)
        assertEquals(24f / w, nx, 0.03f)
        assertEquals(17f / h, ny, 0.03f)
        assertTrue("Expected high tracking confidence, got $conf", conf > 0.7f)

        val tracker = MotionTrackerSpec(
            enabled = true,
            keyframes = listOf(
                TrackKeyframe(0L, 0.2f, 0.3f, 1f, 0f, 1f),
                TrackKeyframe(1000L, 0.6f, 0.5f, 1.5f, 20f, 0.9f)
            )
        )
        val mid = CompositingMathEngine.evaluateTrackerDelta(tracker, 500L)
        assertNotNull(mid)
        assertEquals(0.2f, mid!!.x, 1e-3f)
        assertEquals(0.1f, mid.y, 1e-3f)
        assertEquals(1.25f, mid.scale, 1e-3f)
        assertEquals(10f, mid.rotationDeg, 1e-3f)
    }

    // -------------------------------------------------------------------------
    // 3. Optical Flow Estimation & Bidirectional Frame Synthesis
    // -------------------------------------------------------------------------

    @Test
    fun opticalFlow_estimatesHorizontalShiftAndInterpolatesMidpoint() {
        val w = 32
        val h = 16
        val aGray = FloatArray(w * h)
        val bGray = FloatArray(w * h)
        val aArgb = IntArray(w * h) { 0xFF000000.toInt() }
        val bArgb = IntArray(w * h) { 0xFF000000.toInt() }

        for (y in 4..11) {
            for (x in 6..11) {
                aGray[y * w + x] = 1f
                aArgb[y * w + x] = 0xFFFFFFFF.toInt()
            }
            for (x in 8..13) {
                bGray[y * w + x] = 1f
                bArgb[y * w + x] = 0xFFFFFFFF.toInt()
            }
        }
        val flow = CompositingMathEngine.estimateOpticalFlow(aGray, bGray, w, h, blockSize = 8, searchRadius = 4)
        val mid = CompositingMathEngine.interpolateFrameOpticalFlow(aArgb, bArgb, flow, 0.5f)
        assertEquals(w * h, mid.size)
        // Center shifted by +1px -> white pixel around x=10, y=8
        val midLum = mid[8 * w + 10] and 0xFF
        assertTrue("Expected bright interpolated midpoint pixel, got $midLum", midLum > 120)
    }

    // -------------------------------------------------------------------------
    // 4. Corner Pin & Mesh Warp / Liquify
    // -------------------------------------------------------------------------

    @Test
    fun cornerPin_andMeshWarp_deformCoordinatesAccurately() {
        val pin = CornerPinSpec(enabled = true, tlX = 0.1f, tlY = 0.2f, trX = 0.9f, trY = 0.2f, blX = 0f, blY = 1f, brX = 1f, brY = 1f)
        val (tlx, tly) = CompositingMathEngine.mapCornerPin(pin, 0f, 0f)
        assertEquals(0.1f, tlx, 1e-4f)
        assertEquals(0.2f, tly, 1e-4f)
        val (topMidX, _) = CompositingMathEngine.mapCornerPin(pin, 0.5f, 0f)
        assertEquals(0.5f, topMidX, 1e-4f)

        val baseMesh = MeshWarpSpec(enabled = true, gridSize = 5)
        val pushed = CompositingMathEngine.applyLiquifyBrush(baseMesh, LiquifyTool.PUSH, cx = 0.5f, cy = 0.5f, dragX = 0.2f, dragY = -0.1f)
        val (dx, dy) = CompositingMathEngine.sampleMeshDisplacement(pushed, 0.5f, 0.5f)
        assertTrue("Expected non-zero mesh displacement after Liquify PUSH", abs(dx) > 0.001f || abs(dy) > 0.001f)
    }

    // -------------------------------------------------------------------------
    // 5. Roto Edge Refinement, Stabilization, Camera Shake, 3D Parallax
    // -------------------------------------------------------------------------

    @Test
    fun rotoRefinement_chokeAndEraseStrokeModifyMatte() {
        val w = 20
        val h = 20
        val base = FloatArray(w * h) { 0.55f }
        val stroke = RotoStroke(points = listOf(MaskPoint(0.5f, 0.5f)), radius = 0.2f, feather = 0.1f, isAdd = false)
        val refined = CompositingMathEngine.applyRotoRefinement(
            base,
            w,
            h,
            RotoRefinement(enabled = true, choke = 0f, edgeContrast = 0.5f, hairSoftness = 0.4f, strokes = listOf(stroke))
        )
        assertTrue("Center erased stroke should be near 0", refined[10 * w + 10] < 0.15f)
        assertTrue("Outer untouched matte should remain bright", refined[0] > 0.55f)
    }

    @Test
    fun stabilization_shake_and3DParallax_behaveDeterministically() {
        val raw = listOf(
            StabilizationSample(0L, 0.0f, 0.0f, 0f),
            StabilizationSample(100L, 0.08f, -0.05f, 3f),
            StabilizationSample(200L, -0.04f, 0.06f, -2f),
            StabilizationSample(300L, 0.02f, -0.02f, 1f)
        )
        val stab = CompositingMathEngine.buildStabilizationCurve(raw, smoothness = 0.85f, autoZoomCrop = true)
        assertTrue(stab.enabled)
        assertTrue("Auto-zoom should exceed 1.0 to crop border shifts", stab.computedZoom > 1.05f)

        val s1 = CompositingMathEngine.sampleCameraShake(1.25f, 0.7f, 0.5f, 0.6f)
        val s2 = CompositingMathEngine.sampleCameraShake(1.25f, 0.7f, 0.5f, 0.6f)
        assertEquals(s1, s2)

        val cam = VirtualCamera3D(enabled = true, fovDeg = 55f, posX = 0.2f, posZ = -0.3f, rotYDeg = 12f)
        val nearProj = CompositingMathEngine.project3DParallax(ClipTransform(zDepth = -0.2f), cam)
        val farProj = CompositingMathEngine.project3DParallax(ClipTransform(zDepth = 0.8f), cam)
        assertTrue("Nearer layer should scale larger than distant layer", nearProj.scale > farProj.scale)
        assertTrue("Parallax X should differ by Z-depth", abs(nearProj.offsetX - farProj.offsetX) > 0.05f)
    }

    // -------------------------------------------------------------------------
    // 6. Text-Based Editing Engine (Script Cuts, Fillers, Pauses, SRT)
    // -------------------------------------------------------------------------

    @Test
    fun textBasedEditing_detectsFillersPauses_rippleCutsAndExportsShiftedSrt() {
        val track = TimelineTrack(id = "V1", label = "V1", category = TrackCategory.VIDEO)
        val audioTrack = TimelineTrack(id = "A1", label = "A1", category = TrackCategory.AUDIO, isAudio = true)
        val videoClip = TimelineClip(id = "vid1", assetId = "a1", name = "Talk", uriString = "", type = MediaType.VIDEO, trackId = "V1", startTimeMs = 0L, durationMs = 5000L, sourceDurationMs = 5000L)
        val audioClip = TimelineClip(id = "aud1", assetId = "a1", name = "Mic", uriString = "", type = MediaType.AUDIO, trackId = "A1", startTimeMs = 0L, durationMs = 5000L, sourceDurationMs = 5000L)
        val captionClip = TimelineClip(
            id = "cap1",
            assetId = "cap",
            name = "Cap",
            uriString = "",
            type = MediaType.CAPTION,
            trackId = "T1",
            startTimeMs = 0L,
            durationMs = 4200L,
            sourceDurationMs = 4200L,
            textContent = "Hello um you know world",
            wordTimings = listOf(
                CaptionWordTiming("Hello", 0L, 400L),
                CaptionWordTiming("um", 450L, 850L),
                CaptionWordTiming("you", 900L, 1200L),
                CaptionWordTiming("know", 1220L, 1600L),
                CaptionWordTiming("world", 2600L, 3200L)
            )
        )
        val doc = TextBasedEditingEngine.buildDocumentFromCaptions("vid1", "a1", listOf(captionClip))
        assertEquals(5, doc.words.size)
        assertTrue("um should be filler", doc.words[1].isFiller)
        assertTrue("bigram 'you know' should be filler", doc.words[2].isFiller && doc.words[3].isFiller)

        val pauses = TextBasedEditingEngine.detectPauses(doc, minPauseMs = 600L)
        assertEquals(1, pauses.size)
        assertEquals(1000L, pauses.first().durationMs)

        val proj = GradenProject(name = "ScriptTest", tracks = listOf(track, audioTrack), clips = listOf(videoClip, audioClip), transcripts = listOf(doc))
        val (cutProj, cutDoc) = TextBasedEditingEngine.batchCutFillers(proj, doc)
        assertTrue("Video duration should shrink after ripple-cutting fillers", cutProj.clips.filter { it.type == MediaType.VIDEO }.sumOf { it.durationMs } < 5000L)
        assertTrue("Audio duration should shrink identically to video", cutProj.clips.filter { it.type == MediaType.AUDIO }.sumOf { it.durationMs } == cutProj.clips.filter { it.type == MediaType.VIDEO }.sumOf { it.durationMs })

        val srt = TextBasedEditingEngine.exportKeptSrt(cutDoc)
        assertTrue(srt.contains("Hello"))
        assertTrue(srt.contains("world"))
        assertFalse("Deleted fillers must not appear in kept SRT", srt.contains(" um "))
    }

    // -------------------------------------------------------------------------
    // 7. Multicam Podcast Sync, Punch-Cut & Audio Routing
    // -------------------------------------------------------------------------

    @Test
    fun multicamEngine_syncsPositiveAndNegativeOffsetsAndHandlesPunchCuts() {
        val pattern = FloatArray(120) { i ->
            when {
                i in 30..36 -> 0.95f
                i in 55..60 -> 0.72f
                i in 82..88 -> 0.85f
                else -> 0.05f
            }
        }
        // Shift target later by 12 samples -> +240ms
        val shiftedLater = FloatArray(120) { i -> if (i >= 12) pattern[i - 12] else 0.05f }
        val estLater = MulticamEngine.estimateWaveformOffsetMs(pattern, shiftedLater, peakIntervalMs = 20L, maxLagSamples = 40)
        assertEquals(-240L, estLater.offsetMs)
        assertTrue(estLater.confidence > 0.9f)

        val group = MulticamGroup(
            id = "mc1",
            name = "Pod",
            angles = listOf(
                MulticamAngle(assetId = "cam1", label = "Wide", uriString = "u1"),
                MulticamAngle(assetId = "cam2", label = "Host", uriString = "u2")
            ),
            audioFollowsVideo = false
        )
        val clip = TimelineClip(id = "c1", assetId = "cam1", name = "Wide", uriString = "u1", type = MediaType.VIDEO, trackId = "V1", startTimeMs = 0L, durationMs = 4000L, sourceDurationMs = 4000L, multicamGroupId = "mc1", activeAngleIndex = 0, muted = true)
        val proj = GradenProject(name = "Pod", clips = listOf(clip), multicamGroups = listOf(group))

        val punched = MulticamEngine.punchAngleCut(proj, "mc1", playheadMs = 1500L, newAngleIndex = 1)
        assertEquals(2, punched.clips.size)
        assertEquals(0, punched.clips[0].activeAngleIndex)
        assertEquals(1, punched.clips[1].activeAngleIndex)
        assertTrue("Locked master mic keeps camera clip muted", punched.clips[1].muted)

        val afv = MulticamEngine.toggleAudioFollowsVideo(punched, "mc1", true)
        assertFalse("Audio Follows Video unmutes camera clips", afv.clips[1].muted)
    }

    // -------------------------------------------------------------------------
    // 8. YouTube-to-Reels Active-Speaker Reframe Engine
    // -------------------------------------------------------------------------

    @Test
    fun activeSpeakerReframe_tracksLoudestFaceWithHysteresisAndOverrides() {
        val leftFace = ActiveSpeakerReframeEngine.FaceObservation(trackId = 1, centerX = 0.25f, centerY = 0.45f, boxArea = 0.12f, headYawDeg = 4f, smilingProb = 0.6f, mouthDelta = 0.8f)
        val rightFace = ActiveSpeakerReframeEngine.FaceObservation(trackId = 2, centerX = 0.78f, centerY = 0.45f, boxArea = 0.09f, headYawDeg = 32f, smilingProb = 0.1f, mouthDelta = 0.05f)

        val sLeft = ActiveSpeakerReframeEngine.scoreActiveSpeaker(leftFace, 0.8f)
        val sRight = ActiveSpeakerReframeEngine.scoreActiveSpeaker(rightFace, 0.8f)
        assertTrue("Active frontal moving speaker should outscore passive side face", sLeft > sRight)

        val obs = listOf(
            ActiveSpeakerReframeEngine.FrameObservation(0L, 0.7f, listOf(leftFace, rightFace)),
            ActiveSpeakerReframeEngine.FrameObservation(500L, 0.7f, listOf(leftFace, rightFace)),
            ActiveSpeakerReframeEngine.FrameObservation(1000L, 0.8f, listOf(rightFace.copy(headYawDeg = 2f, mouthDelta = 0.9f), leftFace.copy(mouthDelta = 0.02f)))
        )
        val manual = ReframeKeyframe(timeMs = 500L, centerX = 0.62f, centerY = 0.48f, zoom = 1.15f, isManualOverride = true)
        val plan = ActiveSpeakerReframeEngine.buildActiveSpeakerReframePlan(
            observations = obs,
            mode = ReframeMode.FOLLOW_SPEAKER,
            existingOverrides = listOf(manual)
        )
        assertEquals(3, plan.keyframes.size)
        assertEquals(0.62f, plan.keyframes[1].centerX, 1e-4f)
        assertTrue(plan.keyframes[1].isManualOverride)
        val eval = ActiveSpeakerReframeEngine.evaluateReframeAt(plan, 250L)
        assertTrue("Evaluated centerX should interpolate between keyframes within bounds", eval.centerX in 0.15f..0.85f)
    }

    // -------------------------------------------------------------------------
    // 9. Shader FX Coverage, Catalog Presets & Bundled Whisper Base EN Assets
    // -------------------------------------------------------------------------

    @Test
    fun shaderFx_coversAllNewEffectsAndCatalogPresets() {
        val newFx = listOf(
            EffectType.MOTION_BLUR,
            EffectType.ECHO_TRAIL,
            EffectType.LIGHT_RAYS,
            EffectType.LENS_FLARE,
            EffectType.DISPLACEMENT,
            EffectType.HALATION,
            EffectType.CAMERA_SHAKE,
            EffectType.LIGHT_WRAP,
            EffectType.EDGE_COLOR_MATCH
        )
        val codes = newFx.map { ShaderLib.fxCode(it) }
        assertTrue("Every new EffectType must map to a unique positive GLSL fxCode", codes.all { it >= 14 } && codes.toSet().size == newFx.size)

        val catalogTypes = EffectPresetsCatalog.allPresets.flatMap { it.effects }.map { it.type }.toSet()
        newFx.forEach { fx ->
            assertTrue("EffectPresetsCatalog should include preset showcasing $fx", fx in catalogTypes)
        }
    }

    @Test
    fun bundledWhisperBaseEnAssets_existAndAreNonEmpty() {
        val candidates = listOf(
            File("src/main/assets/onnx_models/whisper/whisper_base_en"),
            File("app/src/main/assets/onnx_models/whisper/whisper_base_en")
        )
        val dir = candidates.firstOrNull { it.exists() && it.isDirectory }
        assertNotNull("Bundled whisper_base_en asset directory must exist", dir)
        val voc = File(dir, "vocab.json")
        assertTrue("vocab.json must exist (>100KB)", voc.exists() && voc.length() > 100_000L)
        val spec = OnnxSpeechAndMaskEngine.WHISPER_MODELS.firstOrNull { it.id == "whisper_base_en" }
        assertNotNull("whisper_base_en model spec must be registered", spec)
        assertTrue("whisper_base_en must configure encoder download mirrors", spec!!.encoderUrls.isNotEmpty())
        assertTrue("whisper_base_en must configure decoder download mirrors", spec.decoderUrls.isNotEmpty())
        assertTrue("whisper_base_en must configure vocab download mirrors", spec.vocabUrls.isNotEmpty())
    }
}
