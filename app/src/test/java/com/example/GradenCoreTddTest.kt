package com.example

import com.example.engine.AudioWaveformExtractor
import com.example.engine.ExportLayoutCalculator
import com.example.engine.TimelineEngine
import com.example.engine.TransformMath
import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.EffectKeyframe
import com.example.model.EffectType
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.SocialAspectPreset
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TDD suite covering DaVinci Resolve-style non-overlapping tracks, dynamic track creation,
 * automatic empty-track pruning, linked video+audio clips, multi-selection transforms,
 * effect keyframing & range sliders, viewport hit-testing & gizmo geometry, and export scaling.
 */
class GradenCoreTddTest {

    private fun sampleClip(
        id: String,
        trackId: String = "V1",
        type: MediaType = MediaType.VIDEO,
        startMs: Long = 0L,
        durationMs: Long = 2000L,
        linkedGroupId: String? = null,
        transform: ClipTransform = ClipTransform(),
        keyframes: List<ClipKeyframe> = emptyList(),
        effects: List<ClipEffect> = emptyList()
    ) = TimelineClip(
        id = id,
        assetId = "asset_$id",
        name = "$id.mp4",
        uriString = "file:///tmp/$id.mp4",
        type = type,
        trackId = trackId,
        startTimeMs = startMs,
        durationMs = durationMs,
        sourceDurationMs = 10_000L,
        sourceWidth = 1920,
        sourceHeight = 1080,
        linkedGroupId = linkedGroupId,
        transform = transform,
        keyframes = keyframes,
        effects = effects
    )

    @Test
    fun `default project enables proxy by default`() {
        val project = GradenProject()
        assertTrue(project.proxyEnabled)
    }

    @Test
    fun `social aspect presets cover vertical, square, portrait, and widescreen`() {
        assertEquals(1080, SocialAspectPreset.VERTICAL_9_16.width)
        assertEquals(1920, SocialAspectPreset.VERTICAL_9_16.height)
        assertEquals(1080, SocialAspectPreset.SQUARE_1_1.width)
        assertEquals(1080, SocialAspectPreset.SQUARE_1_1.height)
        assertEquals(1350, SocialAspectPreset.PORTRAIT_4_5.height)
    }

    @Test
    fun `moving clip on same track prevents overlap by clamping against neighbor`() {
        val c1 = sampleClip("c1", "V1", startMs = 0L, durationMs = 2000L)
        val c2 = sampleClip("c2", "V1", startMs = 3000L, durationMs = 2000L)
        val moved = TimelineEngine.moveClipNonOverlapping(
            clips = listOf(c1, c2),
            clipId = "c2",
            desiredStartMs = 1000L,
            targetTrackId = "V1"
        )
        val updatedC2 = moved.first { it.id == "c2" }
        assertTrue("c2 must not overlap c1", updatedC2.startTimeMs >= c1.endTimeMs)
    }

    @Test
    fun `dragging clip above another clip creates new track matching clip type`() {
        val tracks = listOf(
            TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false)
        )
        val c1 = sampleClip("c1", "V1", MediaType.VIDEO, startMs = 0L, durationMs = 3000L)
        val c2 = sampleClip("c2", "V1", MediaType.TEXT, startMs = 3000L, durationMs = 2000L)

        // Drag text clip c2 above track V1 (targetSlotIndex = -1) at time 500ms
        val (newTracks, newClips) = TimelineEngine.moveClipWithAutoTrack(
            tracks = tracks,
            clips = listOf(c1, c2),
            clipId = "c2",
            desiredStartMs = 500L,
            targetTrackSlotIndex = -1
        )

        assertEquals(2, newTracks.size)
        val createdTrack = newTracks.first()
        assertEquals(TrackCategory.TEXT, createdTrack.category)
        assertTrue(createdTrack.label.startsWith("T"))
        val movedC2 = newClips.first { it.id == "c2" }
        assertEquals(createdTrack.id, movedC2.trackId)
        assertEquals(500L, movedC2.startTimeMs)
    }

    @Test
    fun `empty tracks are automatically removed asap while keeping base track when project empty`() {
        val tracks = listOf(
            TimelineTrack("V3", "V3", TrackCategory.VIDEO),
            TimelineTrack("V2", "V2", TrackCategory.VIDEO),
            TimelineTrack("V1", "V1", TrackCategory.VIDEO),
            TimelineTrack("A1", "A1", TrackCategory.AUDIO, isAudio = true)
        )
        val clips = listOf(
            sampleClip("c1", "V1", startMs = 0L, durationMs = 2000L)
        )
        val pruned = TimelineEngine.pruneEmptyTracks(tracks, clips)
        assertEquals(1, pruned.size)
        assertEquals("V1", pruned[0].id)

        // When zero clips exist, keep a single V1 drop target
        val emptyPruned = TimelineEngine.pruneEmptyTracks(tracks, emptyList())
        assertEquals(1, emptyPruned.size)
        assertEquals("V1", emptyPruned[0].id)
    }

    @Test
    fun `linked video and audio clips move and ripple-delete together`() {
        val tracks = listOf(
            TimelineTrack("V1", "V1", TrackCategory.VIDEO),
            TimelineTrack("A1", "A1", TrackCategory.AUDIO, isAudio = true)
        )
        val vid = sampleClip("v1", "V1", MediaType.VIDEO, startMs = 0L, durationMs = 2000L, linkedGroupId = "grp1")
        val aud = sampleClip("a1", "A1", MediaType.AUDIO, startMs = 0L, durationMs = 2000L, linkedGroupId = "grp1")
        val nextVid = sampleClip("v2", "V1", MediaType.VIDEO, startMs = 2000L, durationMs = 1500L)
        val nextAud = sampleClip("a2", "A1", MediaType.AUDIO, startMs = 2000L, durationMs = 1500L)

        // Moving linked video moves linked audio too
        val moved = TimelineEngine.moveClipGroupNonOverlapping(
            clips = listOf(vid, aud, nextVid, nextAud),
            clipId = "v1",
            desiredStartMs = 4000L,
            targetTrackId = "V1"
        )
        assertEquals(4000L, moved.first { it.id == "v1" }.startTimeMs)
        assertEquals(4000L, moved.first { it.id == "a1" }.startTimeMs)

        // Ripple deleting v1 removes both v1 and a1 and pulls v2, a2 back
        val rippled = TimelineEngine.rippleDelete(tracks, listOf(vid, aud, nextVid, nextAud), "v1")
        assertNull(rippled.firstOrNull { it.id == "v1" })
        assertNull(rippled.firstOrNull { it.id == "a1" })
        assertEquals(0L, rippled.first { it.id == "v2" }.startTimeMs)
        assertEquals(0L, rippled.first { it.id == "a2" }.startTimeMs)
    }

    @Test
    fun `multi selection transforms apply delta across all selected clips`() {
        val c1 = sampleClip("c1", "V1", transform = ClipTransform(offsetX = 0f, offsetY = 0f, scale = 1.0f))
        val c2 = sampleClip("c2", "V2", transform = ClipTransform(offsetX = 0.2f, offsetY = 0.1f, scale = 0.5f))

        val updated = TransformMath.applyGroupTransformDelta(
            clips = listOf(c1, c2),
            selectedIds = setOf("c1", "c2"),
            playheadMs = 500L,
            deltaX = 0.1f,
            deltaY = -0.05f,
            scaleMultiplier = 1.2f,
            deltaRotationDeg = 15f
        )

        val u1 = updated.first { it.id == "c1" }.transform
        val u2 = updated.first { it.id == "c2" }.transform
        assertEquals(0.1f, u1.offsetX, 0.001f)
        assertEquals(-0.05f, u1.offsetY, 0.001f)
        assertEquals(1.2f, u1.scale, 0.001f)
        assertEquals(15f, u1.rotationDeg, 0.1f)

        assertEquals(0.3f, u2.offsetX, 0.001f)
        assertEquals(0.05f, u2.offsetY, 0.001f)
        assertEquals(0.6f, u2.scale, 0.001f)
        assertEquals(15f, u2.rotationDeg, 0.1f)
    }

    @Test
    fun `clip effect respects clip range and interpolates intensity keyframes`() {
        val effect = ClipEffect(
            type = EffectType.DRIFT_BLUR,
            enabled = true,
            intensity = 0.5f,
            rangeStartMs = 500L,
            rangeEndMs = 2500L,
            keyframes = listOf(
                EffectKeyframe(timeOffsetMs = 500L, intensity = 0.0f),
                EffectKeyframe(timeOffsetMs = 1500L, intensity = 1.0f)
            )
        )
        // Before range -> 0
        assertEquals(0f, TransformMath.evaluateEffectIntensity(effect, localMs = 200L), 0.01f)
        // Midpoint between 500ms and 1500ms -> 0.5
        assertEquals(0.5f, TransformMath.evaluateEffectIntensity(effect, localMs = 1000L), 0.01f)
        // After 1500ms inside range -> 1.0
        assertEquals(1.0f, TransformMath.evaluateEffectIntensity(effect, localMs = 2000L), 0.01f)
        // Outside rangeEndMs -> 0
        assertEquals(0f, TransformMath.evaluateEffectIntensity(effect, localMs = 2800L), 0.01f)
    }

    @Test
    fun `ripple delete removes clip and pulls subsequent unlocked clips back`() {
        val tracks = listOf(
            TimelineTrack("V2", "V2", isLocked = true),
            TimelineTrack("V1", "V1", isLocked = false)
        )
        val c1 = sampleClip("c1", "V1", startMs = 0L, durationMs = 2000L)
        val c2 = sampleClip("c2", "V1", startMs = 2000L, durationMs = 1500L)
        val c3 = sampleClip("c3", "V1", startMs = 3500L, durationMs = 2000L)
        val lockedClip = sampleClip("locked", "V2", startMs = 4000L, durationMs = 1000L)

        val result = TimelineEngine.rippleDelete(
            tracks = tracks,
            clips = listOf(c1, c2, c3, lockedClip),
            clipId = "c2"
        )
        assertNull(result.firstOrNull { it.id == "c2" })
        assertEquals(2000L, result.first { it.id == "c3" }.startTimeMs)
        assertEquals(4000L, result.first { it.id == "locked" }.startTimeMs)
    }

    @Test
    fun `splitting clip partitions keyframes cleanly between both halves`() {
        val clip = sampleClip(
            id = "c1",
            trackId = "V1",
            startMs = 0L,
            durationMs = 4000L,
            keyframes = listOf(
                ClipKeyframe(timeOffsetMs = 500L, scale = 1.0f, opacity = 1.0f),
                ClipKeyframe(timeOffsetMs = 3000L, scale = 1.8f, opacity = 0.5f)
            )
        )
        val split = TimelineEngine.splitClipAt(listOf(clip), "c1", 2000L)
        assertEquals(2, split.size)
        val left = split[0]
        val right = split[1]
        assertEquals(2000L, left.durationMs)
        assertEquals(2000L, right.startTimeMs)
        assertEquals(1, left.keyframes.size)
        assertEquals(500L, left.keyframes[0].timeOffsetMs)
        assertEquals(1, right.keyframes.size)
        assertEquals(1000L, right.keyframes[0].timeOffsetMs)
    }

    @Test
    fun `keyframe interpolation smoothly interpolates transform and opacity`() {
        val clip = sampleClip(
            id = "c1",
            startMs = 1000L,
            durationMs = 4000L,
            keyframes = listOf(
                ClipKeyframe(timeOffsetMs = 0L, offsetX = 0f, offsetY = 0f, scale = 1.0f, rotationDeg = 0f, opacity = 0.2f),
                ClipKeyframe(timeOffsetMs = 2000L, offsetX = 0.4f, offsetY = -0.2f, scale = 2.0f, rotationDeg = 90f, opacity = 1.0f)
            )
        )
        val evaluated = TransformMath.evaluateAt(clip, timelineMs = 2000L)
        assertEquals(0.2f, evaluated.offsetX, 0.01f)
        assertEquals(-0.1f, evaluated.offsetY, 0.01f)
        assertEquals(1.5f, evaluated.scale, 0.01f)
        assertEquals(45f, evaluated.rotationDeg, 0.5f)
        assertEquals(0.6f, evaluated.opacity, 0.01f)
    }

    @Test
    fun `viewport hit testing selects topmost visible PiP clip under tap`() {
        val tracks = listOf(
            TimelineTrack("V2", "V2", isVisible = true),
            TimelineTrack("V1", "V1", isVisible = true)
        )
        val bg = sampleClip("bg", "V1", startMs = 0L, durationMs = 5000L)
        val pip = sampleClip(
            "pip",
            "V2",
            startMs = 0L,
            durationMs = 5000L,
            transform = ClipTransform(offsetX = 0.25f, offsetY = 0.25f, scale = 0.4f)
        )
        val hit = TransformMath.hitTestClips(
            tracks = tracks,
            clips = listOf(bg, pip),
            playheadMs = 1000L,
            tapX = 750f,
            tapY = 750f,
            canvasWidth = 1000f,
            canvasHeight = 1000f
        )
        assertNotNull(hit)
        assertEquals("pip", hit?.id)

        val hitBg = TransformMath.hitTestClips(
            tracks = tracks,
            clips = listOf(bg, pip),
            playheadMs = 1000L,
            tapX = 100f,
            tapY = 500f,
            canvasWidth = 1000f,
            canvasHeight = 1000f
        )
        assertEquals("bg", hitBg?.id)
        assertFalse(hit?.id == hitBg?.id)
    }

    @Test
    fun `export layout calculator recalculates pixel coordinates and scaling for larger and smaller export resolutions`() {
        val clip = sampleClip(
            "pip",
            transform = ClipTransform(offsetX = 0.2f, offsetY = -0.15f, scale = 0.5f, rotationDeg = 15f)
        )
        val layout4K = ExportLayoutCalculator.computeClipExportLayout(
            clip = clip,
            transform = clip.transform,
            projectWidth = 1920,
            projectHeight = 1080,
            exportWidth = 3840,
            exportHeight = 2160
        )
        assertEquals(768f, layout4K.centerOffsetPxX, 1f)
        assertEquals(-324f, layout4K.centerOffsetPxY, 1f)
        assertEquals(1920f, layout4K.targetPixelWidth, 1f)
        assertEquals(1080f, layout4K.targetPixelHeight, 1f)
    }

    @Test
    fun `timeline snapping snaps clip start or end to playhead and neighbor edges when enabled`() {
        val anchor = sampleClip("anchor", "V1", startMs = 0L, durationMs = 2000L)
        val moving = sampleClip("moving", "V2", startMs = 5000L, durationMs = 1500L)

        // Snap start near anchor end (2000ms) within threshold (160ms)
        val (snappedStart, guideStart) = TimelineEngine.snapStartTime(
            clips = listOf(anchor, moving),
            movingClipId = "moving",
            desiredStartMs = 2090L,
            clipDurationMs = moving.durationMs,
            playheadMs = 4000L,
            snapEnabled = true
        )
        assertEquals(2000L, snappedStart)
        assertEquals(2000L, guideStart)

        // Snap end near playhead (4000ms)
        val (snappedToPlayhead, guidePh) = TimelineEngine.snapStartTime(
            clips = listOf(anchor, moving),
            movingClipId = "moving",
            desiredStartMs = 2420L, // end = 3920 -> snaps to 4000 => start = 2500
            clipDurationMs = 1500L,
            playheadMs = 4000L,
            snapEnabled = true
        )
        assertEquals(2500L, snappedToPlayhead)
        assertEquals(4000L, guidePh)

        // Disabled snapping passes through raw value
        val (unsnapped, guideOff) = TimelineEngine.snapStartTime(
            clips = listOf(anchor, moving),
            movingClipId = "moving",
            desiredStartMs = 2090L,
            clipDurationMs = 1500L,
            playheadMs = 4000L,
            snapEnabled = false
        )
        assertEquals(2090L, unsnapped)
        assertNull(guideOff)
    }

    @Test
    fun `user added empty track stays visible until occupied then prunes when emptied`() {
        val v1 = TimelineTrack("V1", "V1", TrackCategory.VIDEO)
        val newAudioTrack = TimelineEngine.createTrackForCategory(listOf(v1), TrackCategory.AUDIO).copy(keepWhileEmpty = true)
        val c1 = sampleClip("c1", "V1", MediaType.VIDEO, startMs = 0L, durationMs = 2000L)

        // Freshly added empty track is preserved
        val kept = TimelineEngine.pruneEmptyTracks(listOf(v1, newAudioTrack), listOf(c1))
        assertEquals(2, kept.size)

        // Once a clip occupies it, keepWhileEmpty clears; if clip later removed, track is pruned
        val occupied = kept.map { if (it.id == newAudioTrack.id) it.copy(keepWhileEmpty = false) else it }
        val prunedAfterRemove = TimelineEngine.pruneEmptyTracks(occupied, listOf(c1))
        assertEquals(1, prunedAfterRemove.size)
        assertEquals("V1", prunedAfterRemove[0].id)
    }

    @Test
    fun `gl transition evaluates normalized progress inside transition window`() {
        val clip = sampleClip("c2", "V1", startMs = 2000L, durationMs = 3000L).copy(
            transitionIn = com.example.model.ClipTransition(
                type = com.example.model.GLTransitionType.DIRECTIONAL_WIPE,
                durationMs = 1000L
            )
        )
        assertNull(com.example.engine.GLTransitionEngine.evaluateProgress(clip, 1900L))
        assertEquals(0.5f, com.example.engine.GLTransitionEngine.evaluateProgress(clip, 2500L) ?: -1f, 0.01f)
        assertNull(com.example.engine.GLTransitionEngine.evaluateProgress(clip, 3100L))
    }

    @Test
    fun `wav waveform extraction parses 16-bit PCM RIFF file into normalized peaks`() {
        val tmp = java.io.File.createTempFile("wave_test_", ".wav")
        try {
            val sampleRate = 8000
            val totalFrames = 8000 // 1 second
            val dataSize = totalFrames * 4
            java.io.FileOutputStream(tmp).use { fos ->
                fun writeIntLE(v: Int) {
                    fos.write(v and 0xFF); fos.write((v shr 8) and 0xFF)
                    fos.write((v shr 16) and 0xFF); fos.write((v shr 24) and 0xFF)
                }
                fun writeShortLE(v: Int) {
                    fos.write(v and 0xFF); fos.write((v shr 8) and 0xFF)
                }
                fos.write("RIFF".toByteArray()); writeIntLE(36 + dataSize); fos.write("WAVE".toByteArray())
                fos.write("fmt ".toByteArray()); writeIntLE(16); writeShortLE(1); writeShortLE(2)
                writeIntLE(sampleRate); writeIntLE(sampleRate * 4); writeShortLE(4); writeShortLE(16)
                fos.write("data".toByteArray()); writeIntLE(dataSize)
                for (i in 0 until totalFrames) {
                    val amp = if (i < totalFrames / 2) 20000.0 else 2000.0
                    val s = (amp * kotlin.math.sin(2.0 * Math.PI * 440.0 * i / sampleRate)).toInt()
                    writeShortLE(s); writeShortLE(s)
                }
            }

            val peaks = AudioWaveformExtractor.extractFromWavFile(tmp, targetBuckets = 24)
            assertEquals(24, peaks.size)
            assertTrue(peaks.all { it in 0.06f..1.0f })
            val firstHalfAvg = peaks.take(10).average()
            val secondHalfAvg = peaks.takeLast(10).average()
            assertTrue("Loud half ($firstHalfAvg) should exceed quiet half ($secondHalfAvg)", firstHalfAvg > secondHalfAvg * 1.8)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `waveform slicing maps trimmed audio clip range accurately`() {
        val source = listOf(0.1f, 0.2f, 0.4f, 0.8f, 1.0f, 0.3f)
        // Slice second half of a 6000ms source clip (trimStart=3000ms, duration=3000ms)
        val sliced = AudioWaveformExtractor.sliceWaveformForClip(
            sourcePeaks = source,
            trimStartMs = 3000L,
            clipDurationMs = 3000L,
            speed = 1f,
            sourceDurationMs = 6000L,
            targetBars = 4
        )
        assertEquals(4, sliced.size)
        assertTrue("First bar in second half should reflect higher mid amplitude", sliced[0] >= 0.5f)
        assertTrue("Peak bar should reach near 1.0", sliced.max() >= 0.85f)
    }

    @Test
    fun `gizmo hit testing detects corner and rotation handles outside inner preview bounds`() {
        // 9:16 inner canvas (e.g. 360x640), 16:9 clip scaled to 1.55x so corners extend negative & > canvasW
        val clip = sampleClip(
            "wide",
            transform = ClipTransform(offsetX = 0f, offsetY = 0f, scale = 1.55f, rotationDeg = 0f)
        )
        val geom = TransformMath.computeGizmoGeometry(
            clip = clip,
            transform = clip.transform,
            canvasWidth = 360f,
            canvasHeight = 640f,
            rotHandleDistancePx = 28f
        )
        assertTrue("Top-left X should extend left of inner 9:16 preview", geom.topLeft.first < 0f)
        assertTrue("Top-right X should extend right of inner 9:16 preview", geom.topRight.first > 360f)

        val cornerHit = TransformMath.hitTestGizmo(
            activeSelectedClips = listOf(clip),
            playheadMs = 500L,
            tapX = geom.topLeft.first,
            tapY = geom.topLeft.second,
            canvasWidth = 360f,
            canvasHeight = 640f,
            handleRadiusPx = 30f,
            rotHandleDistancePx = 28f
        )
        assertEquals(com.example.engine.GizmoHitZone.SCALE_HANDLE, cornerHit.zone)

        val bodyOutsideInnerHit = TransformMath.hitTestGizmo(
            activeSelectedClips = listOf(clip),
            playheadMs = 500L,
            tapX = -25f, // inside outer margin but inside clip's extended quad
            tapY = 320f,
            canvasWidth = 360f,
            canvasHeight = 640f,
            handleRadiusPx = 30f,
            rotHandleDistancePx = 28f
        )
        assertEquals(com.example.engine.GizmoHitZone.BODY, bodyOutsideInnerHit.zone)

        val rotHit = TransformMath.hitTestGizmo(
            activeSelectedClips = listOf(clip),
            playheadMs = 500L,
            tapX = geom.rotationHandle.first,
            tapY = geom.rotationHandle.second,
            canvasWidth = 360f,
            canvasHeight = 640f,
            handleRadiusPx = 30f,
            rotHandleDistancePx = 28f
        )
        assertEquals(com.example.engine.GizmoHitZone.ROTATE_HANDLE, rotHit.zone)
    }

    @Test
    fun `auto keyframe delta automatically records keyframes when enabled`() {
        val clip = sampleClip("kf_auto", startMs = 1000L, durationMs = 4000L)
        assertTrue(clip.keyframes.isEmpty())

        val step1 = TransformMath.applyGroupTransformDelta(
            clips = listOf(clip),
            selectedIds = setOf("kf_auto"),
            playheadMs = 1000L,
            deltaX = 0.1f,
            scaleMultiplier = 1.2f,
            autoKeyframe = true
        )
        val cAfter1 = step1.first()
        assertEquals(1, cAfter1.keyframes.size)
        assertEquals(0L, cAfter1.keyframes[0].timeOffsetMs)

        val step2 = TransformMath.applyGroupTransformDelta(
            clips = step1,
            selectedIds = setOf("kf_auto"),
            playheadMs = 3000L,
            deltaX = 0.2f,
            scaleMultiplier = 1.0f,
            autoKeyframe = true
        )
        val cAfter2 = step2.first()
        assertEquals(2, cAfter2.keyframes.size)
        assertEquals(2000L, cAfter2.keyframes[1].timeOffsetMs)
        val midEval = TransformMath.evaluateAt(cAfter2, timelineMs = 2000L)
        assertEquals(0.2f, midEval.offsetX, 0.01f)
    }

    @Test
    fun `multi param effect keyframes interpolate all three parameters within clip range`() {
        val base = ClipEffect(
            type = EffectType.GLOW,
            enabled = true,
            intensity = 0.2f,
            secondaryParam = 0.1f,
            tertiaryParam = 0.4f,
            rangeStartMs = 200L,
            rangeEndMs = 2000L
        )
        val withKf1 = TransformMath.upsertEffectKeyframe(base, localMs = 400L, intensity = 0.2f, secondaryParam = 0.2f, tertiaryParam = 0.8f)
        val withKf2 = TransformMath.upsertEffectKeyframe(withKf1, localMs = 1200L, intensity = 0.8f, secondaryParam = 0.6f, tertiaryParam = 0.4f)

        val (p1, p2, p3) = TransformMath.evaluateEffectParams(withKf2, localMs = 800L)
        assertEquals(0.5f, p1, 0.01f)
        assertEquals(0.4f, p2, 0.01f)
        assertEquals(0.6f, p3, 0.01f)

        // Outside clip range drops intensity to 0
        assertEquals(0f, TransformMath.evaluateEffectIntensity(withKf2, localMs = 100L), 0.001f)
    }

    @Test
    fun `clip scrubber helpers clamp local playhead and project serialization round trips cleanly`() {
        val clip = sampleClip("scrub", startMs = 2000L, durationMs = 5000L)
        assertEquals(0L, TransformMath.clampClipLocalMs(clip, 500L))
        assertEquals(5000L, TransformMath.clampClipLocalMs(clip, 9000L))
        assertEquals(4500L, TransformMath.clipScrubToTimelineMs(clip, 2500L))

        val project = GradenProject(
            name = "Home Test Cut",
            fps = 60,
            width = 1080,
            height = 1350,
            aspectLabel = "4:5",
            clips = listOf(clip)
        )
        val raw = com.example.engine.MediaPipeline.serializeProjectJson(project)
        val restored = com.example.engine.MediaPipeline.deserializeProjectJson(raw)
        assertNotNull(restored)
        assertEquals("Home Test Cut", restored?.name)
        assertEquals("4:5", restored?.aspectLabel)
        assertEquals(60, restored?.fps)
        assertEquals(1, restored?.clips?.size)
    }

    @Test
    fun `muxer lifecycle guard prevents unstarted double-stop and unsafe release after failure`() {
        val unstarted = com.example.engine.MediaPipeline.MuxerLifecycleState()
        assertFalse(unstarted.shouldStopExplicitly())
        assertTrue(unstarted.shouldRelease())

        val startedNoSamples = unstarted.copy(started = true, samplesWritten = 0)
        assertFalse(startedNoSamples.shouldStopExplicitly())
        assertFalse(startedNoSamples.shouldRelease())

        val startedWithSamples = startedNoSamples.copy(samplesWritten = 12)
        assertTrue(startedWithSamples.shouldStopExplicitly())
        assertFalse(startedWithSamples.shouldRelease())

        val stoppedCleanly = startedWithSamples.copy(stopped = true)
        assertFalse(stoppedCleanly.shouldStopExplicitly())
        assertTrue(stoppedCleanly.shouldRelease())

        val stopErrored = startedWithSamples.copy(stopFailed = true)
        assertFalse(stopErrored.shouldStopExplicitly())
        assertFalse(stopErrored.shouldRelease())
    }

    @Test
    fun `argbToYuv420 produces valid BT601 planar and semiplanar buffers`() {
        val w = 16
        val h = 16
        val whitePixels = IntArray(w * h) { android.graphics.Color.WHITE }
        val buf = java.nio.ByteBuffer.allocate(w * h * 3 / 2)

        val writtenPlanar = com.example.engine.MediaPipeline.argbToYuv420(
            argb = whitePixels,
            width = w,
            height = h,
            stride = w,
            sliceHeight = h,
            semiPlanar = false,
            outBuffer = buf
        )
        assertEquals(w * h * 3 / 2, writtenPlanar)
        // BT.601 studio white: Y = 235, U = 128, V = 128
        assertEquals(235, buf.get(0).toInt() and 0xFF)
        assertEquals(128, buf.get(w * h).toInt() and 0xFF)
        assertEquals(128, buf.get(w * h + (w * h / 4)).toInt() and 0xFF)

        val writtenSemi = com.example.engine.MediaPipeline.argbToYuv420(
            argb = whitePixels,
            width = w,
            height = h,
            stride = w,
            sliceHeight = h,
            semiPlanar = true,
            outBuffer = buf
        )
        assertEquals(w * h * 3 / 2, writtenSemi)
        assertEquals(235, buf.get(0).toInt() and 0xFF)
        assertEquals(128, buf.get(w * h).toInt() and 0xFF)
        assertEquals(128, buf.get(w * h + 1).toInt() and 0xFF)
    }
}


