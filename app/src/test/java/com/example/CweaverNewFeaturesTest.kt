package com.example

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.AiReframeEngine
import com.example.engine.DspAudioEngine
import com.example.engine.EffectPresetCategory
import com.example.engine.EffectPresetsCatalog
import com.example.engine.ReframeApplyMode
import com.example.engine.ReframeAspectTarget
import com.example.engine.ReframeSmoothness
import com.example.engine.SmartBrollEngine
import com.example.engine.SrtParserAndFontEngine
import com.example.engine.TimelineEngine
import com.example.engine.TransformMath
import com.example.engine.TransitionPreview
import com.example.render.gl.ShaderLib
import com.example.model.CaptionStylePreset
import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipMask
import com.example.model.ClipTransform
import com.example.model.ClipTransition
import com.example.model.ColorGrade
import com.example.model.CubicBezier
import com.example.model.EffectKeyframe
import com.example.model.EffectType
import com.example.model.ExportSettings
import com.example.model.GLTransitionType
import com.example.model.KeyframeEase
import com.example.model.MaskKeyframe
import com.example.model.MaskType
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.RenderJobStatus
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.WheelGrade
import com.example.viewmodel.GradenViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CweaverNewFeaturesTest {

    @Test
    fun `per-effect keyframe easing stays strictly isolated from general transform and other effects`() {
        val effA = ClipEffect(
            id = "eff_a",
            type = EffectType.GLOW,
            keyframes = listOf(
                EffectKeyframe(timeOffsetMs = 0L, intensity = 0.2f, ease = KeyframeEase.LINEAR),
                EffectKeyframe(timeOffsetMs = 2000L, intensity = 0.9f, ease = KeyframeEase.LINEAR)
            )
        )
        val effB = ClipEffect(
            id = "eff_b",
            type = EffectType.SHARPEN,
            keyframes = listOf(
                EffectKeyframe(timeOffsetMs = 0L, intensity = 0.1f, ease = KeyframeEase.LINEAR),
                EffectKeyframe(timeOffsetMs = 2000L, intensity = 0.8f, ease = KeyframeEase.LINEAR)
            )
        )
        val clip = TimelineClip(
            id = "clip_1",
            assetId = "asset_1",
            trackId = "v1",
            name = "Test",
            type = MediaType.VIDEO,
            uriString = "",
            startTimeMs = 0L,
            durationMs = 3000L,
            sourceDurationMs = 3000L,
            keyframes = listOf(
                ClipKeyframe(timeOffsetMs = 0L, ease = KeyframeEase.LINEAR),
                ClipKeyframe(timeOffsetMs = 2000L, scale = 1.4f, ease = KeyframeEase.LINEAR)
            ),
            effects = listOf(effA, effB)
        )

        val customBezier = CubicBezier(0.25f, 0.9f, 0.35f, 1.0f)
        val afterEffEase = TransformMath.withEffectSegmentEase(
            clip = clip,
            effectId = "eff_a",
            startTimeOffsetMs = 0L,
            ease = KeyframeEase.CUSTOM,
            curvePoints = null,
            bezier = customBezier
        )

        // Target effect A updated
        val updatedA = afterEffEase.effects.first { it.id == "eff_a" }
        assertEquals(KeyframeEase.CUSTOM, updatedA.keyframes[0].ease)
        assertEquals(customBezier, updatedA.keyframes[0].bezier)

        // Effect B untouched
        val untouchedB = afterEffEase.effects.first { it.id == "eff_b" }
        assertEquals(KeyframeEase.LINEAR, untouchedB.keyframes[0].ease)

        // General transform keyframes untouched
        assertEquals(KeyframeEase.LINEAR, afterEffEase.keyframes[0].ease)

        // Updating general transform easing leaves effect A & B untouched
        val afterGeneralEase = TransformMath.withSegmentEase(
            clip = afterEffEase,
            startTimeOffsetMs = 0L,
            ease = KeyframeEase.BOUNCE,
            curvePoints = null,
            bezier = null
        )
        assertEquals(KeyframeEase.BOUNCE, afterGeneralEase.keyframes[0].ease)
        assertEquals(KeyframeEase.CUSTOM, afterGeneralEase.effects.first { it.id == "eff_a" }.keyframes[0].ease)
        assertEquals(KeyframeEase.LINEAR, afterGeneralEase.effects.first { it.id == "eff_b" }.keyframes[0].ease)
    }

    @Test
    fun `effectSegmentAt finds the active segment inside an effect only`() {
        val eff = ClipEffect(
            id = "eff_blur",
            type = EffectType.DRIFT_BLUR,
            keyframes = listOf(
                EffectKeyframe(timeOffsetMs = 500L, intensity = 0.0f),
                EffectKeyframe(timeOffsetMs = 1500L, intensity = 1.0f),
                EffectKeyframe(timeOffsetMs = 2500L, intensity = 0.2f)
            )
        )
        val clip = TimelineClip(
            id = "c",
            assetId = "a",
            trackId = "v1",
            name = "Clip",
            type = MediaType.VIDEO,
            uriString = "",
            startTimeMs = 1000L,
            durationMs = 3000L,
            sourceDurationMs = 3000L,
            effects = listOf(eff)
        )

        val seg1 = TransformMath.effectSegmentAt(clip, eff, 1800L) // local 800ms
        assertNotNull(seg1)
        assertEquals(500L, seg1!!.first.timeOffsetMs)
        assertEquals(1500L, seg1.second.timeOffsetMs)

        val seg2 = TransformMath.effectSegmentAt(clip, eff, 2800L) // local 1800ms
        assertNotNull(seg2)
        assertEquals(1500L, seg2!!.first.timeOffsetMs)
        assertEquals(2500L, seg2.second.timeOffsetMs)
    }

    @Test
    fun `upsertEffectKeyframe preserves existing ease curve data when updating intensity`() {
        val eff = ClipEffect(
            id = "eff_x",
            type = EffectType.GLOW,
            rangeStartMs = 0L,
            rangeEndMs = 2000L,
            keyframes = listOf(
                EffectKeyframe(
                    timeOffsetMs = 1000L,
                    intensity = 0.3f,
                    ease = KeyframeEase.BOUNCE,
                    bezier = CubicBezier(0.2f, 0.8f, 0.3f, 1.2f)
                )
            )
        )
        val updated = TransformMath.upsertEffectKeyframe(
            effect = eff,
            localMs = 1000L,
            intensity = 0.75f,
            secondaryParam = 0.5f,
            tertiaryParam = 0.5f
        )
        assertEquals(1, updated.keyframes.size)
        assertEquals(0.75f, updated.keyframes[0].intensity, 1e-4f)
        assertEquals(KeyframeEase.BOUNCE, updated.keyframes[0].ease)
        assertNotNull(updated.keyframes[0].bezier)
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun `caption rendering handles None transparent colors and custom outline safely`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        SrtParserAndFontEngine.init(app)

        val clipNoneAll = TimelineClip(
            id = "cap_none",
            assetId = "",
            trackId = "t1",
            name = "None Test",
            type = MediaType.CAPTION,
            uriString = "",
            startTimeMs = 0L,
            durationMs = 2000L,
            sourceDurationMs = 2000L,
            textContent = "HELLO WORLD",
            textStylePreset = CaptionStylePreset.HORMOZI_BOX,
            textColorHex = 0x00000000L,
            textBgColorHex = 0x00000000L,
            textHighlightColorHex = 0x00000000L,
            textOutlineColorHex = 0x00000000L
        )
        val bmpEmpty = SrtParserAndFontEngine.renderYouTubeCaptionBitmap(clipNoneAll, 500L, 320, 120)
        assertEquals(320, bmpEmpty.width)
        assertEquals(120, bmpEmpty.height)
        // With fill, bg, highlight, and outline all set to None (alpha = 0), bitmap should be transparent
        var nonTransparentCount = 0
        for (y in 0 until bmpEmpty.height step 2) {
            for (x in 0 until bmpEmpty.width step 2) {
                if (Color.alpha(bmpEmpty.getPixel(x, y)) > 0) nonTransparentCount++
            }
        }
        assertEquals(0, nonTransparentCount)
        bmpEmpty.recycle()

        val clipCustomOutline = clipNoneAll.copy(
            textColorHex = 0xFFFFFFFFL,
            textOutlineColorHex = 0xFFFF0055L
        )
        val bmpStyled = SrtParserAndFontEngine.renderYouTubeCaptionBitmap(clipCustomOutline, 500L, 320, 120)
        var drawnPixels = 0
        for (y in 0 until bmpStyled.height step 2) {
            for (x in 0 until bmpStyled.width step 2) {
                if (Color.alpha(bmpStyled.getPixel(x, y)) > 0) drawnPixels++
            }
        }
        assertTrue("Expected styled caption with custom outline to draw pixels", drawnPixels > 0)
        bmpStyled.recycle()
    }

    @Test
    fun `AiReframeEngine computes weighted subject centroid and builds Pan and Crop keyframes`() {
        val w = 20
        val h = 20
        val matte = FloatArray(w * h)
        // Bright subject concentrated on the right side (x in 13..18, y in 6..12)
        for (y in 6..12) {
            for (x in 13..18) {
                matte[y * w + x] = 0.95f
            }
        }
        val (cx, cy) = AiReframeEngine.computeSubjectCentroid(matte, w, h)
        assertTrue("Expected centroid on right half, got $cx", cx > 0.65f)
        assertTrue("Expected centroid near middle vertically, got $cy", cy in 0.3f..0.6f)

        val rawSamples = listOf(
            0L to (0.72f to 0.45f),
            1000L to (0.76f to 0.46f),
            2000L to (0.80f to 0.45f)
        )

        val panResult = AiReframeEngine.buildReframeKeyframes(
            sourceWidth = 1920,
            sourceHeight = 1080,
            clipDurationMs = 2000L,
            rawSamples = rawSamples,
            target = ReframeAspectTarget.VERTICAL_9_16,
            smoothness = ReframeSmoothness.BALANCED,
            applyMode = ReframeApplyMode.PAN_AND_FILL
        )
        assertEquals(3, panResult.keyframes.size)
        assertTrue("Pan-and-fill should zoom in for 16:9 -> 9:16", panResult.keyframes.first().scale > 1.5f)
        assertTrue("Subject on right should produce negative offsetX to center", panResult.keyframes.first().offsetX < 0f)
        assertEquals(KeyframeEase.SMOOTH, panResult.keyframes.first().ease)

        val cropResult = AiReframeEngine.buildReframeKeyframes(
            sourceWidth = 1920,
            sourceHeight = 1080,
            clipDurationMs = 2000L,
            rawSamples = rawSamples,
            target = ReframeAspectTarget.VERTICAL_9_16,
            smoothness = ReframeSmoothness.CINEMATIC,
            applyMode = ReframeApplyMode.CROP_FRAME
        )
        assertEquals(3, cropResult.keyframes.size)
        val firstCrop = cropResult.keyframes.first()
        assertEquals(1f, firstCrop.scale, 1e-4f)
        assertTrue("Subject on right should trim more from left than right", firstCrop.cropLeft > firstCrop.cropRight)
    }

    @Test
    fun `SmartBrollEngine ranks caption-matching unused media highest`() {
        val assets = listOf(
            MediaAsset(id = "a_used", name = "generic_clip.mp4", uriString = "file:///1.mp4", type = MediaType.VIDEO, durationMs = 4000L),
            MediaAsset(id = "a_unused", name = "street_city.mp4", uriString = "file:///2.mp4", type = MediaType.VIDEO, durationMs = 4000L),
            MediaAsset(id = "a_match", name = "coffee_espresso.mp4", uriString = "file:///3.mp4", type = MediaType.VIDEO, durationMs = 3500L)
        )
        val clips = listOf(
            TimelineClip(id = "c1", assetId = "a_used", trackId = "v1", name = "Main", type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 5000L, sourceDurationMs = 5000L),
            TimelineClip(id = "cap1", assetId = "", trackId = "t1", name = "Cap", type = MediaType.CAPTION, uriString = "", startTimeMs = 0L, durationMs = 3000L, sourceDurationMs = 3000L, textContent = "Brewing fresh coffee every morning")
        )

        val suggestions = SmartBrollEngine.suggestCutaways(assets, clips, clips.first(), 1500L)
        assertEquals(3, suggestions.size)
        assertEquals("a_match", suggestions[0].asset.id)
        assertTrue(suggestions[0].reason.contains("coffee", ignoreCase = true))
        assertEquals("a_unused", suggestions[1].asset.id)
        assertEquals("a_used", suggestions[2].asset.id)
    }

    @Test
    fun `ViewModel syncs caption style to same track only and supports batch text editing`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Caption Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)

        vm.addOrUpdateTextOverlay("First line", 0xFFFFFFFFL)
        val cap1Id = vm.uiState.value.selectedClipId!!
        val trackId = vm.uiState.value.selectedClip!!.trackId
        vm.addCaptionLineOnTrack(trackId, cap1Id)
        val cap2 = vm.uiState.value.project.clips.first { it.id != cap1Id && it.trackId == trackId }

        vm.updateClipTextStyle(
            clipId = cap1Id,
            preset = CaptionStylePreset.NEON_GLOW,
            textScale = 1.65f,
            align = TextAlignMode.LEFT,
            isBold = false,
            isItalic = true,
            textColorHex = 0xFF00FFEE,
            bgColorHex = 0x00000000L,
            highlightColorHex = 0xFFFFAA00L,
            outlineColorHex = 0xFF220044L
        )
        vm.syncCaptionStyleToTrack(cap1Id)

        val updatedCap2 = vm.uiState.value.project.clips.first { it.id == cap2.id }
        assertEquals(CaptionStylePreset.NEON_GLOW, updatedCap2.textStylePreset)
        assertEquals(1.65f, updatedCap2.textScale, 1e-4f)
        assertEquals(TextAlignMode.LEFT, updatedCap2.textAlign)
        assertFalse(updatedCap2.textIsBold)
        assertTrue(updatedCap2.textIsItalic)
        assertEquals(0xFF00FFEE, updatedCap2.textColorHex)
        assertEquals(0x00000000L, updatedCap2.textBgColorHex)
        assertEquals(0xFFFFAA00L, updatedCap2.textHighlightColorHex)
        assertEquals(0xFF220044L, updatedCap2.textOutlineColorHex)

        // Batch edit both captions simultaneously
        vm.updateCaptionsBatch(mapOf(cap1Id to "Updated one", cap2.id to "Updated two"))
        assertEquals("Updated one", vm.uiState.value.project.clips.first { it.id == cap1Id }.textContent)
        assertEquals("Updated two", vm.uiState.value.project.clips.first { it.id == cap2.id }.textContent)
    }

    @Test
    fun `ViewModel voice isolation applies real DSP audio effects and dismissing render toast preserves queue`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Queue & AI Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)
        val projectId = vm.uiState.value.project.id

        // Add a caption clip to verify voice isolation can attach DSP effects to any target clip id
        vm.addOrUpdateTextOverlay("Dialogue sample", 0xFFFFFFFFL)
        val clipId = vm.uiState.value.selectedClipId!!
        vm.applyVoiceIsolationAndDenoise(
            clipId = clipId,
            isolationEnabled = true,
            isolationStrength = 0.8f,
            isolationClarity = 0.6f,
            isolationFloor = 0.25f,
            denoiseEnabled = true,
            denoiseAmount = 0.7f,
            denoiseSensitivity = 0.5f,
            denoiseTone = 0.4f,
            noiseGateEnabled = true,
            noiseGateThreshold = 0.3f
        )
        val fxTypes = vm.uiState.value.project.clips.first { it.id == clipId }.effects.map { it.type }.toSet()
        assertTrue(EffectType.VOICE_ISOLATION in fxTypes)
        assertTrue(EffectType.NOISE_REDUCTION in fxTypes)
        assertTrue(EffectType.NOISE_GATE in fxTypes)

        // Enqueue render job, verify toast shows, dismiss toast -> job stays in queue!
        vm.enqueueProjectsForRender(listOf(projectId), ExportSettings())
        val stateAfterEnqueue = vm.uiState.value
        assertTrue(stateAfterEnqueue.renderQueue.isNotEmpty())
        assertTrue(stateAfterEnqueue.isRenderToastVisible)
        val jobId = stateAfterEnqueue.renderQueue.first().id

        vm.dismissRenderToast()
        val stateAfterDismiss = vm.uiState.value
        assertFalse(stateAfterDismiss.isRenderToastVisible)
        assertTrue(
            "Dismissing toast must NOT remove queued/rendering job",
            stateAfterDismiss.renderQueue.any { it.id == jobId && it.status != RenderJobStatus.CANCELLED }
        )

        // Cancel & clean up job so background coroutines don't linger
        vm.cancelRenderQueueJob(jobId)
        vm.clearCompletedRenderJobs()
        assertNotEquals(jobId, vm.uiState.value.renderQueue.firstOrNull()?.id)
    }

    @Test
    fun `copy and paste effects remaps durations and keyframes, shares audio FX across video and audio, and preserves destination attributes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("CopyPasteFX Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)

        // Add source video (10s), dest video (4s), and dest audio (5s)
        val srcAsset = MediaAsset(id = "src_v", name = "Source.mp4", uriString = "file:///src.mp4", type = MediaType.VIDEO, durationMs = 10_000L)
        val dstVideoAsset = MediaAsset(id = "dst_v", name = "Dest.mp4", uriString = "file:///dst.mp4", type = MediaType.VIDEO, durationMs = 4_000L)
        val dstAudioAsset = MediaAsset(id = "dst_a", name = "Audio.wav", uriString = "file:///aud.wav", type = MediaType.AUDIO, durationMs = 5_000L)
        vm.addAssetToTimeline(srcAsset)
        val srcId = vm.uiState.value.selectedClipId!!
        vm.addAssetToTimeline(dstVideoAsset)
        val dstVideoId = vm.uiState.value.selectedClipId!!
        vm.addAssetToTimeline(dstAudioAsset)
        val dstAudioId = vm.uiState.value.selectedClipId!!

        // Attach audio FX (Voice Isolation), full-range visual FX with midpoint keyframe, and partial-range visual FX
        vm.applyVoiceIsolationAndDenoise(
            clipId = srcId,
            isolationEnabled = true,
            isolationStrength = 0.85f,
            isolationClarity = 0.6f,
            isolationFloor = 0.2f,
            denoiseEnabled = false,
            denoiseAmount = 0f,
            denoiseSensitivity = 0f,
            denoiseTone = 0f,
            noiseGateEnabled = false,
            noiseGateThreshold = 0f
        )
        vm.toggleEffectTypeSwitch(srcId, EffectType.GLOW)
        val srcGlowId = vm.uiState.value.project.clips.first { it.id == srcId }.effects.first { it.type == EffectType.GLOW }.id
        vm.updateEffectRange(srcId, srcGlowId, 0L, 10_000L)
        val srcStartMs = vm.uiState.value.project.clips.first { it.id == srcId }.startTimeMs
        vm.seekTo(srcStartMs + 5_000L)
        vm.toggleEffectKeyframeAtPlayhead(srcId, srcGlowId)
        vm.updateEffectIntensity(srcId, srcGlowId, 0.9f)

        vm.toggleEffectTypeSwitch(srcId, EffectType.DRIFT_BLUR)
        val srcBlurId = vm.uiState.value.project.clips.first { it.id == srcId }.effects.first { it.type == EffectType.DRIFT_BLUR }.id
        vm.updateEffectRange(srcId, srcBlurId, 2_000L, 6_000L)

        // Put a mask, non-neutral color grade, and transition on dest video (source has none)
        vm.addMaskToClip(dstVideoId, MaskType.CIRCLE)
        vm.setClipTransition(dstVideoId, ClipTransition(type = GLTransitionType.CROSS_ZOOM, durationMs = 600L), isOut = false)
        val customGrade = ColorGrade(exposure = 0.6f, gain = WheelGrade(hueX = 0.2f, hueY = 0.1f, luma = 0.1f))
        vm.updateColorGrade(dstVideoId, customGrade)

        // Verify source does not have grade/masks/transitions before copying
        val srcBefore = vm.uiState.value.project.clips.first { it.id == srcId }
        assertTrue(srcBefore.colorGrade.isNeutral)
        assertTrue(srcBefore.masks.isEmpty())

        // Copy from src (10s) and paste onto dstVideo (4s)
        vm.copyClipEffects(srcId)
        val toastCopy = vm.uiState.value.statusToast
        assertNotNull(toastCopy)
        assertTrue("Copy toast should summarize FX: $toastCopy", toastCopy!!.contains("FX"))

        vm.pasteClipEffects(dstVideoId)
        val dstAfter = vm.uiState.value.project.clips.first { it.id == dstVideoId }
        val pastedGlow = dstAfter.effects.firstOrNull { it.type == EffectType.GLOW }
        val pastedBlur = dstAfter.effects.firstOrNull { it.type == EffectType.DRIFT_BLUR }
        val pastedIso = dstAfter.effects.firstOrNull { it.type == EffectType.VOICE_ISOLATION }

        assertNotNull("GLOW should paste onto dest video", pastedGlow)
        assertNotNull("DRIFT_BLUR should paste onto dest video", pastedBlur)
        assertNotNull("VOICE_ISOLATION audio FX should paste from video to video", pastedIso)

        // Full-range GLOW remaps to full dest duration (0..4000) and midpoint keyframe scales proportionally (~2000ms)
        assertEquals(0L, pastedGlow!!.rangeStartMs)
        assertEquals(4_000L, pastedGlow.rangeEndMs)
        assertTrue("Expected remapped keyframe around 2000ms, got ${pastedGlow.keyframes}", pastedGlow.keyframes.any { it.timeOffsetMs in 1_850L..2_150L })

        // Partial-range DRIFT_BLUR (20%..60% of 10s = 2s..6s) remaps to 800..2400ms on 4s dest
        assertEquals(800L, pastedBlur!!.rangeStartMs)
        assertEquals(2_400L, pastedBlur.rangeEndMs)

        // Destination mask, transition, and color grade must be preserved when source lacks them
        assertEquals(1, dstAfter.masks.size)
        assertEquals(GLTransitionType.CROSS_ZOOM, dstAfter.transitionIn?.type)
        assertEquals(0.6f, dstAfter.colorGrade.exposure, 1e-4f)

        // Paste same copied video effects onto AUDIO clip -> audio FX applies and visual FX is ignored
        vm.pasteClipEffects(dstAudioId)
        val dstAudioAfter = vm.uiState.value.project.clips.first { it.id == dstAudioId }
        assertTrue("VOICE_ISOLATION should paste from video onto audio clip", dstAudioAfter.effects.any { it.type == EffectType.VOICE_ISOLATION })
        assertFalse("Visual FX must not paste onto audio clip", dstAudioAfter.effects.any { !it.type.isAudioEffect })
        assertEquals(5_000L, dstAudioAfter.effects.first { it.type == EffectType.VOICE_ISOLATION }.rangeEndMs)
    }

    @Test
    fun `TimelineEngine splitAllAtPlayhead cuts unlocked tracks preserves linked pairs and skips locked tracks`() {
        val tracks = listOf(
            TimelineTrack(id = "v1", label = "V1", category = TrackCategory.VIDEO, isLocked = false),
            TimelineTrack(id = "a1", label = "A1", category = TrackCategory.AUDIO, isAudio = true, isLocked = false),
            TimelineTrack(id = "v_lock", label = "V2", category = TrackCategory.VIDEO, isLocked = true)
        )
        val clips = listOf(
            TimelineClip(
                id = "c_v1", assetId = "av", trackId = "v1", name = "V1",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 4000L,
                sourceDurationMs = 4000L, linkedGroupId = "grp_1",
                masks = listOf(ClipMask(id = "m1", rangeStartMs = 0L, rangeEndMs = 4000L, keyframes = listOf(MaskKeyframe(timeOffsetMs = 1000L), MaskKeyframe(timeOffsetMs = 3000L))))
            ),
            TimelineClip(
                id = "c_a1", assetId = "aa", trackId = "a1", name = "A1",
                type = MediaType.AUDIO, uriString = "", startTimeMs = 0L, durationMs = 4000L,
                sourceDurationMs = 4000L, linkedGroupId = "grp_1"
            ),
            TimelineClip(
                id = "c_lock", assetId = "al", trackId = "v_lock", name = "Locked",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 4000L,
                sourceDurationMs = 4000L
            )
        )

        val (result, splitCount) = TimelineEngine.splitAllAtPlayhead(tracks, clips, 2000L)
        assertEquals(2, splitCount)
        assertEquals(5, result.size)

        val rightVideo = result.first { it.trackId == "v1" && it.startTimeMs == 2000L }
        val rightAudio = result.first { it.trackId == "a1" && it.startTimeMs == 2000L }
        assertNotNull(rightVideo.linkedGroupId)
        assertEquals("Linked right halves must share a new group ID", rightVideo.linkedGroupId, rightAudio.linkedGroupId)
        assertNotEquals("grp_1", rightVideo.linkedGroupId)

        // Mask keyframes sliced cleanly across split boundary
        val leftVideo = result.first { it.trackId == "v1" && it.startTimeMs == 0L }
        assertEquals(1000L, leftVideo.masks.first().keyframes.single().timeOffsetMs)
        assertEquals(1000L, rightVideo.masks.first().keyframes.single().timeOffsetMs)

        // Locked track clip untouched
        val lockedClips = result.filter { it.trackId == "v_lock" }
        assertEquals(1, lockedClips.size)
        assertEquals(4000L, lockedClips.first().durationMs)
    }

    @Test
    fun `TimelineEngine deleteBackwardAtPlayhead deletes trims shifts to zero and skips locked tracks`() {
        val tracks = listOf(
            TimelineTrack(id = "v1", label = "V1", category = TrackCategory.VIDEO, isLocked = false),
            TimelineTrack(id = "v_lock", label = "V2", category = TrackCategory.VIDEO, isLocked = true)
        )
        val clips = listOf(
            TimelineClip(
                id = "early", assetId = "a1", trackId = "v1", name = "Early",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 1500L,
                sourceDurationMs = 1500L
            ),
            TimelineClip(
                id = "span", assetId = "a2", trackId = "v1", name = "Span",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 1500L, durationMs = 4000L,
                sourceDurationMs = 4000L, trimStartMs = 200L, fadeInMs = 500L,
                transitionIn = ClipTransition(type = GLTransitionType.CROSS_ZOOM, durationMs = 400L),
                keyframes = listOf(ClipKeyframe(timeOffsetMs = 1000L), ClipKeyframe(timeOffsetMs = 2500L)),
                effects = listOf(ClipEffect(id = "fx1", type = EffectType.GLOW, rangeStartMs = 0L, rangeEndMs = 4000L)),
                masks = listOf(ClipMask(id = "m1", rangeStartMs = 0L, rangeEndMs = 4000L))
            ),
            TimelineClip(
                id = "late", assetId = "a3", trackId = "v1", name = "Late",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 6000L, durationMs = 2000L,
                sourceDurationMs = 2000L
            ),
            TimelineClip(
                id = "locked", assetId = "al", trackId = "v_lock", name = "Locked",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 500L, durationMs = 5000L,
                sourceDurationMs = 5000L
            )
        )

        val res = TimelineEngine.deleteBackwardAtPlayhead(tracks, clips, 3000L)
        assertEquals(1, res.deletedCount)
        assertEquals(1, res.trimmedCount)

        val span = res.clips.first { it.id == "span" }
        assertEquals(0L, span.startTimeMs)
        assertEquals(2500L, span.durationMs)
        assertEquals(1700L, span.trimStartMs)
        assertEquals(0L, span.fadeInMs)
        assertEquals(null, span.transitionIn)
        assertEquals(1000L, span.keyframes.single().timeOffsetMs)
        assertEquals(0L, span.effects.single().rangeStartMs)
        assertEquals(2500L, span.effects.single().rangeEndMs)
        assertEquals(2500L, span.masks.single().rangeEndMs)

        val late = res.clips.first { it.id == "late" }
        assertEquals(3000L, late.startTimeMs)

        val locked = res.clips.first { it.id == "locked" }
        assertEquals(500L, locked.startTimeMs)
        assertEquals(5000L, locked.durationMs)
    }

    @Test
    fun `TimelineEngine deleteForwardAtPlayhead deletes trims cleanly and skips locked tracks`() {
        val tracks = listOf(
            TimelineTrack(id = "v1", label = "V1", category = TrackCategory.VIDEO, isLocked = false),
            TimelineTrack(id = "v_lock", label = "V2", category = TrackCategory.VIDEO, isLocked = true)
        )
        val clips = listOf(
            TimelineClip(
                id = "span", assetId = "a1", trackId = "v1", name = "Span",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 1000L, durationMs = 4000L,
                sourceDurationMs = 4000L, fadeOutMs = 600L,
                transitionOut = ClipTransition(type = GLTransitionType.CROSS_ZOOM, durationMs = 400L),
                keyframes = listOf(ClipKeyframe(timeOffsetMs = 1000L), ClipKeyframe(timeOffsetMs = 3500L)),
                effects = listOf(ClipEffect(id = "fx1", type = EffectType.SHARPEN, rangeStartMs = 0L, rangeEndMs = 4000L)),
                masks = listOf(ClipMask(id = "m1", rangeStartMs = 0L, rangeEndMs = 4000L))
            ),
            TimelineClip(
                id = "after", assetId = "a2", trackId = "v1", name = "After",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 5000L, durationMs = 2000L,
                sourceDurationMs = 2000L
            ),
            TimelineClip(
                id = "locked", assetId = "al", trackId = "v_lock", name = "Locked",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 4500L, durationMs = 3000L,
                sourceDurationMs = 3000L
            )
        )

        val res = TimelineEngine.deleteForwardAtPlayhead(tracks, clips, 3000L)
        assertEquals(1, res.deletedCount)
        assertEquals(1, res.trimmedCount)
        assertFalse(res.clips.any { it.id == "after" })

        val span = res.clips.first { it.id == "span" }
        assertEquals(1000L, span.startTimeMs)
        assertEquals(2000L, span.durationMs)
        assertEquals(0L, span.fadeOutMs)
        assertEquals(null, span.transitionOut)
        assertEquals(1000L, span.keyframes.single().timeOffsetMs)
        assertEquals(2000L, span.effects.single().rangeEndMs)
        assertEquals(2000L, span.masks.single().rangeEndMs)

        val locked = res.clips.first { it.id == "locked" }
        assertEquals(4500L, locked.startTimeMs)
        assertEquals(3000L, locked.durationMs)
    }

    @Test
    fun `DE_REVERB exposes presets and attenuates reverberant room tail`() {
        val presets = DspAudioEngine.presetsForEffect(EffectType.DE_REVERB)
        assertEquals(4, presets.size)
        assertTrue(EffectType.DE_REVERB.isAudioEffect)
        assertFalse(EffectType.entries.any { it.name == "DE_ECHO" })

        val sr = 48000
        val frames = sr / 2
        val samples = FloatArray(frames * 2)
        // Brief vocal burst (mid + low-mid body) followed by a diffuse decaying room tail
        for (i in 0 until frames) {
            val env = if (i < 4800) 0.72f else 0.09f * kotlin.math.exp(-(i - 4800).toFloat() / 9000f)
            val s = (env * (0.7f * kotlin.math.sin(2.0 * Math.PI * 320.0 * i / sr) +
                0.3f * kotlin.math.sin(2.0 * Math.PI * 1400.0 * i / sr))).toFloat()
            samples[i * 2] = s
            samples[i * 2 + 1] = s
        }
        val burstBefore = samples.sliceArray(1000 * 2 until 4200 * 2).map { kotlin.math.abs(it) }.average()
        val tailBefore = samples.sliceArray(9600 * 2 until frames * 2).map { kotlin.math.abs(it) }.average()

        val clip = TimelineClip(
            id = "a1", assetId = "a", trackId = "au1", name = "Voice",
            type = MediaType.AUDIO, uriString = "", startTimeMs = 0L, durationMs = 2000L,
            sourceDurationMs = 2000L,
            effects = listOf(
                ClipEffect(
                    id = "fx_de_reverb",
                    type = EffectType.DE_REVERB,
                    intensity = 0.88f,
                    secondaryParam = 0.75f,
                    tertiaryParam = 0.68f,
                    rangeStartMs = 0L,
                    rangeEndMs = 2000L
                )
            )
        )
        val processor = DspAudioEngine.ClipDspChain(sr)
        processor.processInterleavedStereo(samples, frames, clip, 0L, false)
        val burstAfter = samples.sliceArray(1000 * 2 until 4200 * 2).map { kotlin.math.abs(it) }.average()
        val tailAfter = samples.sliceArray(9600 * 2 until frames * 2).map { kotlin.math.abs(it) }.average()

        assertTrue("DE_REVERB should significantly reduce room tail energy ($tailAfter < $tailBefore)", tailAfter < tailBefore * 0.78)
        assertTrue("DE_REVERB should preserve direct speech burst ($burstAfter vs $burstBefore)", burstAfter > burstBefore * 0.45)
        assertTrue(samples.all { it.isFinite() })
    }

    @Test
    fun `CUT_THROUGH transition exposes GLSL shader and valid preview looks`() {
        val shader = com.example.render.gl.ShaderLib.transitionFragment(GLTransitionType.CUT_THROUGH)
        assertTrue(shader.contains("progress"))
        assertTrue(shader.isNotBlank())

        val (fromMid, toMid) = TransitionPreview.looks(GLTransitionType.CUT_THROUGH, 0.5f)
        assertEquals(1f, fromMid.alpha, 1e-4f)
        assertTrue(toMid.right in 0.01f..0.99f)
    }

    @Test
    fun `cropCornerRadius interpolates and clamps safely in TransformMath`() {
        val clip = TimelineClip(
            id = "v1", assetId = "a1", trackId = "tr1", name = "Clip",
            type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 4000L,
            sourceDurationMs = 4000L,
            transform = ClipTransform(cropCornerRadius = 0.1f),
            keyframes = listOf(
                ClipKeyframe(timeOffsetMs = 0L, cropCornerRadius = 0.0f),
                ClipKeyframe(timeOffsetMs = 2000L, cropCornerRadius = 0.4f)
            )
        )
        val mid = TransformMath.evaluateAt(clip, 1000L)
        assertEquals(0.2f, mid.cropCornerRadius, 1e-3f)
        val highClip = clip.copy(keyframes = listOf(ClipKeyframe(timeOffsetMs = 0L, cropCornerRadius = 0.9f)))
        val lowClip = clip.copy(keyframes = listOf(ClipKeyframe(timeOffsetMs = 0L, cropCornerRadius = -0.2f)))
        assertEquals(0.5f, TransformMath.evaluateAt(highClip, 0L).cropCornerRadius, 1e-4f)
        assertEquals(0f, TransformMath.evaluateAt(lowClip, 0L).cropCornerRadius, 1e-4f)
    }

    @Test
    fun `syncCaptionStyleToTrack copies transform, keyframes, effects, colorGrade, masks, and transitions`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Sync All Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)

        vm.addOrUpdateTextOverlay("Cap 1", 0xFFFFFFFFL)
        val cap1Id = vm.uiState.value.selectedClipId!!
        val trackId = vm.uiState.value.selectedClip!!.trackId
        vm.addCaptionLineOnTrack(trackId, cap1Id)
        val cap2 = vm.uiState.value.project.clips.first { it.id != cap1Id && it.trackId == trackId }

        val customTransform = ClipTransform(scale = 1.35f, offsetY = 0.25f, rotationDeg = -4f, cropCornerRadius = 0.18f)
        val customGrade = ColorGrade(contrast = 1.22f, saturation = 68f)
        val customTrans = ClipTransition(type = GLTransitionType.CUT_THROUGH, durationMs = 350L)

        vm.selectClip(cap1Id)
        vm.updateClipTransform(cap1Id, customTransform)
        vm.toggleKeyframeAtPlayhead(cap1Id)
        vm.updateColorGrade(cap1Id, customGrade)
        vm.addEffectToSelectedClip(EffectType.GLOW)
        vm.addMaskToClip(cap1Id, MaskType.CIRCLE)
        vm.setClipTransition(cap1Id, transition = customTrans, isOut = false)

        vm.syncCaptionStyleToTrack(cap1Id)

        val synced = vm.uiState.value.project.clips.first { it.id == cap2.id }
        assertEquals(1.35f, synced.transform.scale, 1e-4f)
        assertEquals(0.25f, synced.transform.offsetY, 1e-4f)
        assertEquals(-4f, synced.transform.rotationDeg, 1e-4f)
        assertEquals(0.18f, synced.transform.cropCornerRadius, 1e-4f)
        assertEquals(1.22f, synced.colorGrade.contrast, 1e-4f)
        assertEquals(1, synced.keyframes.size)
        assertEquals(1, synced.effects.size)
        assertEquals(EffectType.GLOW, synced.effects.single().type)
        assertEquals(1, synced.masks.size)
        assertEquals(MaskType.CIRCLE, synced.masks.single().type)
        assertEquals(GLTransitionType.CUT_THROUGH, synced.transitionIn?.type)
    }

    @Test
    fun `EffectPresetsCatalog provides categorized presets and ViewModel applies them`() {
        val all = EffectPresetsCatalog.byCategory(EffectPresetCategory.ALL)
        assertTrue("Expected a rich catalog of effect presets", all.size >= 20)
        for (cat in EffectPresetCategory.entries) {
            if (cat != EffectPresetCategory.ALL) {
                assertTrue("Category $cat should have presets", EffectPresetsCatalog.byCategory(cat).isNotEmpty())
            }
        }
        val target = all.first()
        val built = target.buildEffectsForClip(3500L)
        assertEquals(target.effects.size, built.size)
        assertTrue(built.all { it.rangeEndMs == 3500L && it.enabled })

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Preset Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)
        vm.addOrUpdateTextOverlay("Preset Clip", 0xFFFFFFFFL)
        val clipId = vm.uiState.value.selectedClipId!!

        vm.applyVisualEffectPreset(clipId, target)
        val updated = vm.uiState.value.project.clips.first { it.id == clipId }
        assertTrue(target.effects.all { spec -> updated.effects.any { it.type == spec.type } })
    }

    @Test
    fun `MediaFolder supports nested subfolders and safely reparents children on delete`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Folder Tree Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)

        vm.createMediaFolder("Footage")
        val rootFolder = vm.uiState.value.project.mediaFolders.single { it.name == "Footage" }
        vm.createMediaFolder("B-Roll", parentFolderId = rootFolder.id)
        val childFolder = vm.uiState.value.project.mediaFolders.single { it.name == "B-Roll" }
        assertEquals(rootFolder.id, childFolder.parentFolderId)

        vm.deleteMediaFolder(rootFolder.id)
        vm.confirmDeletePendingMedia()
        val remaining = vm.uiState.value.project.mediaFolders
        assertFalse(remaining.any { it.id == rootFolder.id })
        val reparentedChild = remaining.single { it.id == childFolder.id }
        assertEquals(null, reparentedChild.parentFolderId)
    }

    @Test
    fun `every visual EffectType maps to a valid export shader code or geometric zoom`() {
        val visualTypes = EffectType.entries.filter { !it.isAudioEffect }
        val expectedCodes = mutableSetOf<Int>()
        for (type in visualTypes) {
            val code = ShaderLib.fxCode(type)
            if (type == EffectType.ZOOM_DRIFT) {
                assertEquals("ZOOM_DRIFT is handled geometrically in RenderMath", 0, code)
            } else {
                assertTrue("Visual effect $type must have fxCode in 1..22, got $code", code in 1..22)
                expectedCodes.add(code)
            }
        }
        assertEquals("Expected all 22 shader FX codes to be mapped", (1..22).toSet(), expectedCodes)
        for (code in 1..22) {
            assertTrue(
                "VISUAL_FX_FRAGMENT must handle uFxType == $code",
                ShaderLib.VISUAL_FX_FRAGMENT.contains("uFxType == $code")
            )
        }
        // Rounded-corner crop clipping must be present in all draw fragment shaders
        assertTrue(ShaderLib.DRAW_FRAGMENT.contains("uCornerRadius"))
        assertTrue(ShaderLib.PREMULTIPLIED_DRAW_FRAGMENT.contains("uCornerRadius"))
        assertTrue(ShaderLib.OES_DRAW_FRAGMENT.contains("uCornerRadius"))
        // Audio effects must return 0 for visual shader FX code
        for (type in EffectType.entries.filter { it.isAudioEffect }) {
            assertEquals("Audio effect $type must not map to a visual shader code", 0, ShaderLib.fxCode(type))
        }
    }

    @Test
    fun `EffectPresetsCatalog keeps constant categories and genuinely distinct preset styles`() {
        val expectedCategories = listOf(
            EffectPresetCategory.ALL,
            EffectPresetCategory.RETRO,
            EffectPresetCategory.GLITCH,
            EffectPresetCategory.GLOW,
            EffectPresetCategory.BLUR,
            EffectPresetCategory.NEON,
            EffectPresetCategory.COMIC,
            EffectPresetCategory.DREAM,
            EffectPresetCategory.FILM
        )
        assertEquals(expectedCategories, EffectPresetCategory.entries)

        val all = EffectPresetsCatalog.byCategory(EffectPresetCategory.ALL)
        assertTrue("Expected >= 25 distinct presets, got ${all.size}", all.size >= 25)
        assertEquals("Preset IDs must be unique", all.size, all.map { it.id }.toSet().size)

        val modesUsed = all.map { it.preview.mode }.toSet()
        assertTrue("Expected >= 8 distinct preview render modes, got ${modesUsed.size}", modesUsed.size >= 8)

        for (cat in expectedCategories.filter { it != EffectPresetCategory.ALL }) {
            val list = EffectPresetsCatalog.byCategory(cat)
            assertTrue("Category $cat should have >= 2 presets", list.size >= 2)
            // Verify presets inside each category are genuinely differentiated (tint, mode, or FX signature)
            val signatures = list.map { p ->
                "${p.preview.mode}|${p.preview.tintHex}|${p.preview.rGain}|${p.preview.gGain}|${p.preview.bGain}|${p.effects.joinToString(",") { it.type.name }}"
            }.toSet()
            assertEquals("All presets in $cat must have distinct visual signatures", list.size, signatures.size)
        }
    }

    @Test
    fun `TimelineEngine deleteThroughRange and rippleThroughRange handle spanning overlaps and locked tracks`() {
        val tracks = listOf(
            TimelineTrack(id = "v1", label = "V1", category = TrackCategory.VIDEO, isLocked = false),
            TimelineTrack(id = "v2", label = "V2", category = TrackCategory.VIDEO, isLocked = false),
            TimelineTrack(id = "a1", label = "A1", category = TrackCategory.AUDIO, isAudio = true, isLocked = false),
            TimelineTrack(id = "v_lock", label = "V3", category = TrackCategory.VIDEO, isLocked = true)
        )
        val clips = listOf(
            // Target clip on V1: [2000, 4000]
            TimelineClip(
                id = "target", assetId = "a0", trackId = "v1", name = "Target",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 2000L, durationMs = 2000L,
                sourceDurationMs = 2000L
            ),
            // After clip on V1: [4000, 6000]
            TimelineClip(
                id = "after_v1", assetId = "a1", trackId = "v1", name = "AfterV1",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 4000L, durationMs = 2000L,
                sourceDurationMs = 2000L
            ),
            // Spanning clip on V2: [0, 7000] linked with A1
            TimelineClip(
                id = "span_v2", assetId = "a2", trackId = "v2", name = "SpanV2",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 7000L,
                sourceDurationMs = 7000L, linkedGroupId = "grp_x",
                keyframes = listOf(ClipKeyframe(timeOffsetMs = 1000L), ClipKeyframe(timeOffsetMs = 5500L)),
                effects = listOf(ClipEffect(id = "fx_s", type = EffectType.GLOW, rangeStartMs = 0L, rangeEndMs = 7000L))
            ),
            // Spanning audio on A1: [0, 7000] linked with V2
            TimelineClip(
                id = "span_a1", assetId = "aa", trackId = "a1", name = "SpanA1",
                type = MediaType.AUDIO, uriString = "", startTimeMs = 0L, durationMs = 7000L,
                sourceDurationMs = 7000L, linkedGroupId = "grp_x"
            ),
            // Partial left overlap on V1: [1000, 2800] (Wait — put on another unlocked track to avoid track collision semantics)
            TimelineClip(
                id = "locked_c", assetId = "al", trackId = "v_lock", name = "Locked",
                type = MediaType.VIDEO, uriString = "", startTimeMs = 1000L, durationMs = 5000L,
                sourceDurationMs = 5000L
            )
        )

        // Delete Through (leave gap)
        val delRes = TimelineEngine.deleteThroughRange(tracks, clips, 2000L, 4000L)
        assertEquals(1, delRes.deletedCount)
        assertEquals(2, delRes.trimmedCount)
        assertFalse(delRes.clips.any { it.id == "target" })
        // After clip stays at 4000 (gap left)
        assertEquals(4000L, delRes.clips.first { it.id == "after_v1" }.startTimeMs)
        // Spanning V2 split into [0, 2000] and [4000, 7000]
        val v2Del = delRes.clips.filter { it.trackId == "v2" }.sortedBy { it.startTimeMs }
        assertEquals(2, v2Del.size)
        assertEquals(0L, v2Del[0].startTimeMs)
        assertEquals(2000L, v2Del[0].durationMs)
        assertEquals(4000L, v2Del[1].startTimeMs)
        assertEquals(3000L, v2Del[1].durationMs)
        assertEquals(4000L, v2Del[1].trimStartMs)
        assertEquals(1500L, v2Del[1].keyframes.single().timeOffsetMs)
        // Locked track untouched
        val lockedDel = delRes.clips.single { it.id == "locked_c" }
        assertEquals(1000L, lockedDel.startTimeMs)
        assertEquals(5000L, lockedDel.durationMs)

        // Ripple Through (close gap)
        val ripRes = TimelineEngine.rippleThroughRange(tracks, clips, 2000L, 4000L)
        assertEquals(1, ripRes.deletedCount)
        assertEquals(2, ripRes.trimmedCount)
        assertFalse(ripRes.clips.any { it.id == "target" })
        // After clip shifts left from 4000 -> 2000
        assertEquals(2000L, ripRes.clips.first { it.id == "after_v1" }.startTimeMs)
        // Spanning V2 split into [0, 2000] and [2000, 5000] (gap closed!)
        val v2Rip = ripRes.clips.filter { it.trackId == "v2" }.sortedBy { it.startTimeMs }
        assertEquals(2, v2Rip.size)
        assertEquals(0L, v2Rip[0].startTimeMs)
        assertEquals(2000L, v2Rip[0].durationMs)
        assertEquals(2000L, v2Rip[1].startTimeMs)
        assertEquals(3000L, v2Rip[1].durationMs)
        // Linked right halves share a new group ID distinct from grp_x
        val a1RipRight = ripRes.clips.filter { it.trackId == "a1" }.maxBy { it.startTimeMs }
        assertNotNull(v2Rip[1].linkedGroupId)
        assertEquals(v2Rip[1].linkedGroupId, a1RipRight.linkedGroupId)
        assertNotEquals("grp_x", v2Rip[1].linkedGroupId)
        // Locked track still untouched
        val lockedRip = ripRes.clips.single { it.id == "locked_c" }
        assertEquals(1000L, lockedRip.startTimeMs)
        assertEquals(5000L, lockedRip.durationMs)
    }

    @Test
    fun `GradenViewModel rippleThroughClip and deleteThroughClip mutate across tracks and support undo`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Through Cut Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)

        val v1a = MediaAsset(id = "v1a", name = "A.mp4", uriString = "file:///a.mp4", type = MediaType.VIDEO, durationMs = 2000L)
        val v1b = MediaAsset(id = "v1b", name = "B.mp4", uriString = "file:///b.mp4", type = MediaType.VIDEO, durationMs = 2000L)
        val v1c = MediaAsset(id = "v1c", name = "C.mp4", uriString = "file:///c.mp4", type = MediaType.VIDEO, durationMs = 2000L)
        vm.seekTo(0L)
        vm.addAssetToTimeline(v1a)
        vm.seekTo(2000L)
        vm.addAssetToTimeline(v1b)
        val middleId = vm.uiState.value.selectedClipId!!
        vm.seekTo(4000L)
        vm.addAssetToTimeline(v1c)
        // Place an overlay text spanning the entire 6s timeline
        vm.seekTo(0L)
        vm.addOrUpdateTextOverlay("Full Banner", 0xFFFFFFFFL)
        val textId = vm.uiState.value.selectedClipId!!
        val initialTextDur = vm.uiState.value.project.clips.first { it.id == textId }.durationMs
        vm.trimClipEdges(textId, 0L, 6000L - initialTextDur)

        // Delete Through middle clip (2000..4000) -> leaves gap at 2000..4000 and splits banner
        vm.deleteThroughClip(middleId)
        val afterDelete = vm.uiState.value.project.clips
        assertFalse(afterDelete.any { it.id == middleId })
        assertEquals(4000L, afterDelete.first { it.name == "C.mp4" }.startTimeMs)
        val bannerDel = afterDelete.filter { it.type == MediaType.TEXT }.sortedBy { it.startTimeMs }
        assertEquals(2, bannerDel.size)
        assertEquals(0L, bannerDel[0].startTimeMs)
        assertEquals(2000L, bannerDel[0].durationMs)
        assertEquals(4000L, bannerDel[1].startTimeMs)
        assertEquals(2000L, bannerDel[1].durationMs)
        assertTrue(vm.uiState.value.statusToast?.contains("Delete Through") == true)

        // Undo restores middle clip & original banner
        vm.undo()
        assertTrue(vm.uiState.value.project.clips.any { it.id == middleId })

        // Ripple Through middle clip (2000..4000) -> closes gap so C.mp4 moves to 2000ms and banner joins seamlessly
        vm.seekTo(5000L)
        vm.rippleThroughClip(middleId)
        val afterRipple = vm.uiState.value.project.clips
        assertFalse(afterRipple.any { it.id == middleId })
        assertEquals(2000L, afterRipple.first { it.name == "C.mp4" }.startTimeMs)
        val bannerRip = afterRipple.filter { it.type == MediaType.TEXT }.sortedBy { it.startTimeMs }
        assertEquals(2, bannerRip.size)
        assertEquals(0L, bannerRip[0].startTimeMs)
        assertEquals(2000L, bannerRip[0].durationMs)
        assertEquals(2000L, bannerRip[1].startTimeMs)
        assertEquals(2000L, bannerRip[1].durationMs)
        assertEquals(3000L, vm.uiState.value.playheadMs)
        assertTrue(vm.uiState.value.statusToast?.contains("Ripple Through") == true)
    }

    @Test
    fun `COLOR_GRADE_FRAGMENT guards pow against zero base to prevent GLSL ES NaN flicker`() {
        val frag = ShaderLib.COLOR_GRADE_FRAGMENT
        assertFalse(
            "COLOR_GRADE_FRAGMENT must not pass clamp(c, 0.0, 1.0) directly into pow()",
            frag.contains("pow(clamp(c, 0.0, 1.0)")
        )
        assertTrue(
            "COLOR_GRADE_FRAGMENT must clamp pow base strictly positive",
            frag.contains("pow(max(clamp(c, 0.0, 1.0), vec3(0.0001)), gammaExp)")
        )
    }

    @Test
    fun `AppStorageManager caches activeDataRoot and invalidateRootCache refreshes cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val first = com.example.engine.AppStorageManager.activeDataRoot(app)
        val second = com.example.engine.AppStorageManager.activeDataRoot(app)
        assertEquals(first.absolutePath, second.absolutePath)
        com.example.engine.AppStorageManager.invalidateRootCache()
        val third = com.example.engine.AppStorageManager.activeDataRoot(app)
        assertEquals(first.absolutePath, third.absolutePath)
    }

    @Test
    fun `GradenViewModel updateColorGrade applies grade without shifting playhead and coalesces undo`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GradenViewModel(app)
        vm.createNewProject("Grade Stability Test", com.example.model.SocialAspectPreset.LANDSCAPE_16_9, 30)
        vm.addOrUpdateTextOverlay("Grade Target", 0xFFFFFFFFL)
        val clipId = vm.uiState.value.selectedClipId!!
        vm.seekTo(1200L)
        val playheadBefore = vm.uiState.value.playheadMs

        vm.updateColorGrade(clipId, ColorGrade(exposure = 0.25f, contrast = 1.15f), recordUndo = false)
        vm.updateColorGrade(clipId, ColorGrade(exposure = 0.65f, contrast = 1.25f), recordUndo = false)

        assertEquals(playheadBefore, vm.uiState.value.playheadMs)
        val updated = vm.uiState.value.project.clips.single { it.id == clipId }
        assertEquals(0.65f, updated.colorGrade.exposure, 1e-4f)
        assertEquals(1.25f, updated.colorGrade.contrast, 1e-4f)

        vm.undo()
        val reverted = vm.uiState.value.project.clips.single { it.id == clipId }
        assertEquals(0f, reverted.colorGrade.exposure, 1e-4f)
    }

    @Test
    fun `publishExport removes staged file and routes to one destination directory`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("Movies/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("mp4"))
        assertEquals("Movies/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("mov"))
        assertEquals("Pictures/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("png"))
        assertEquals("Pictures/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("gif"))
        assertEquals("Music/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("m4a"))
        assertEquals("Music/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("wav"))
        assertEquals("Download/Cweaver", com.example.engine.MediaPipeline.defaultExportRelativeDir("cwarchive"))

        val stagingDir = java.io.File(app.cacheDir, "export_staging").apply { mkdirs() }
        val stagedFile = java.io.File(stagingDir, "single_dest_test_1234.mp4").apply {
            writeBytes(byteArrayOf(0, 0, 0, 16, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte()))
        }
        val resultPath = com.example.engine.MediaPipeline.publishExport(app, stagedFile, com.example.model.AppSettings())
        assertTrue(resultPath.contains("single_dest_test_1234.mp4"))
        assertFalse("Staged temp file must not remain after publishExport", stagedFile.exists())
    }

    @Test
    fun `MainActivity isSafeExternalMediaUri accepts external media and blocks private directories and unsafe schemes`() {
        val privateFiles = java.io.File("/data/user/0/com.example/files")
        val privateCache = java.io.File("/data/user/0/com.example/cache")
        val privateDirs = listOf(privateFiles, privateCache)

        assertTrue(
            com.example.MainActivity.isSafeExternalMediaUri(
                android.net.Uri.parse("content://media/external/images/media/42"),
                privateDirs
            )
        )
        assertTrue(
            com.example.MainActivity.isSafeExternalMediaUri(
                android.net.Uri.parse("file:///storage/emulated/0/DCIM/Camera/photo.jpg"),
                privateDirs
            )
        )
        assertFalse(
            com.example.MainActivity.isSafeExternalMediaUri(
                android.net.Uri.parse("file:///data/user/0/com.example/files/projects.json"),
                privateDirs
            )
        )
        assertFalse(
            com.example.MainActivity.isSafeExternalMediaUri(
                android.net.Uri.parse("file:///data/user/0/com.example/cache/../files/secret.jpg"),
                privateDirs
            )
        )
        assertFalse(
            com.example.MainActivity.isSafeExternalMediaUri(
                android.net.Uri.parse("https://example.com/image.jpg"),
                privateDirs
            )
        )
        assertFalse(
            com.example.MainActivity.isSafeExternalMediaUri(
                android.net.Uri.parse("android.resource://com.example/raw/clip"),
                privateDirs
            )
        )
    }

    @Test
    fun `true crop shrinks gizmo without zooming and shifts center accurately`() {
        val clip = TimelineClip(
            id = "c_crop", assetId = "a", trackId = "v1", name = "Clip",
            type = MediaType.VIDEO, uriString = "", startTimeMs = 0L, durationMs = 4000L,
            sourceDurationMs = 4000L, sourceWidth = 1000, sourceHeight = 1000
        )
        val full = TransformMath.computeGizmoGeometry(clip, ClipTransform(), 1000f, 1000f)
        // Crop 20% off left, 0% off right, 10% off top, 30% off bottom
        val croppedTr = ClipTransform(cropLeft = 0.20f, cropRight = 0.0f, cropTop = 0.10f, cropBottom = 0.30f)
        val cropped = TransformMath.computeGizmoGeometry(clip, croppedTr, 1000f, 1000f)

        // True crop must shrink width to 80% (halfWidth 400) and height to 60% (halfHeight 300), NOT zoom back to 500
        assertEquals(500f, full.halfWidth, 0.5f)
        assertEquals(500f, full.halfHeight, 0.5f)
        assertEquals(400f, cropped.halfWidth, 0.5f)
        assertEquals(300f, cropped.halfHeight, 0.5f)
        // Center shifts right by (0.20-0.0)/2 * 1000 = +100 and up by (0.10-0.30)/2 * 1000 = -100
        assertEquals(600f, cropped.centerX, 0.5f)
        assertEquals(400f, cropped.centerY, 0.5f)
    }

    @Test
    fun `optical bokeh CINEMA_DOF shader and presets expose aperture depth and tilt-shift`() {
        val presets = DspAudioEngine.presetsForEffect(EffectType.CINEMA_DOF)
        assertEquals(3, presets.size)
        assertEquals("Aperture", EffectType.CINEMA_DOF.param1Label)
        assertEquals("Focus Depth", EffectType.CINEMA_DOF.param2Label)
        assertEquals("Tilt-Shift", EffectType.CINEMA_DOF.param3Label)
        assertEquals(3, com.example.render.gl.ShaderLib.fxCode(EffectType.CINEMA_DOF))
        assertTrue(com.example.render.gl.ShaderLib.VISUAL_FX_FRAGMENT.contains("bokehW"))
        assertTrue(com.example.render.gl.ShaderLib.VISUAL_FX_FRAGMENT.contains("tiltD"))
    }

    @Test
    fun `linked mask layer track composites above middle text track in RenderMath`() {
        val baseTrack = TimelineTrack(id = "v1", label = "V1", linkedMatteTrackId = "m1")
        val textTrack = TimelineTrack(id = "t1", label = "T1", category = TrackCategory.TEXT)
        val matteTrack = TimelineTrack(
            id = "m1", label = "Mask · Subject",
            isMuted = true, volume = 0f,
            isMaskLayerTrack = true, linkedMatteTrackId = "v1"
        )
        val baseClip = TimelineClip(
            id = "c_base", assetId = "a1", trackId = "v1", name = "Base",
            type = MediaType.VIDEO, uriString = "file:///tmp/v.mp4",
            startTimeMs = 0L, durationMs = 4000L, sourceDurationMs = 4000L
        )
        val textClip = TimelineClip(
            id = "c_text", assetId = "at", trackId = "t1", name = "Title",
            type = MediaType.TEXT, uriString = "", textContent = "BEHIND",
            startTimeMs = 0L, durationMs = 4000L, sourceDurationMs = 4000L
        )
        val matteClip = baseClip.copy(
            id = "c_matte", trackId = "m1", muted = true, volume = 0f,
            masks = listOf(ClipMask(type = MaskType.MAGIC_AI, scope = com.example.model.MaskScope.ALPHA_CUTOUT))
        )
        val project = com.example.render.RenderProject(
            width = 1080, height = 1920, fps = 30,
            tracks = listOf(matteTrack, textTrack, baseTrack),
            clips = listOf(baseClip, textClip, matteClip),
            assets = emptyMap()
        )
        val layers = com.example.render.RenderMath.layers(project, 1000L)
        assertEquals(listOf("c_base", "c_text", "c_matte"), layers.map { it.clipId })
        assertTrue(matteTrack.isMaskLayerTrack)
        assertEquals(1, layers.last().masks.size)
        assertEquals(com.example.model.MaskScope.ALPHA_CUTOUT, layers.last().masks.first().scope)
    }

    @Test
    fun `expanded whisper transcription models have unique ids and valid standalone https urls`() {
        val models = com.example.engine.OnnxSpeechAndMaskEngine.WHISPER_MODELS
        assertEquals(models.size, models.map { it.id }.toSet().size)
        assertTrue(models.any { it.id == "whisper_distil_small_en" && !it.multilingual })
        assertTrue(models.any { it.id == "whisper_small_en" && !it.multilingual })
        assertTrue(models.any { it.id == "whisper_small_multi" && it.multilingual })
        models.forEach { spec ->
            assertTrue("${spec.id} encoder URLs must be HTTPS", spec.encoderUrls.all { it.startsWith("https://") })
            assertTrue("${spec.id} decoder URLs must be HTTPS", spec.decoderUrls.all { it.startsWith("https://") })
            assertFalse("${spec.id} first decoder must not be merged", spec.decoderUrls.first().contains("merged"))
        }
    }
}
