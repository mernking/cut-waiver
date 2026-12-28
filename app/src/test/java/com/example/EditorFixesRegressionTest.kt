package com.example

import com.example.engine.AudioWaveformExtractor
import com.example.engine.LayerPlaybackEngine
import com.example.engine.TimelineEngine
import com.example.model.ColorGrade
import com.example.model.HslChannel
import com.example.model.HslChannelAdjustment
import com.example.model.MediaType
import com.example.model.TimelineClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorFixesRegressionTest {

    @Test
    fun colorGradeHsl_preservesMultipleChannelEditsIndependently() {
        val redEdit = HslChannelAdjustment(hueShift = 24f, saturation = 30f, brightness = -10f)
        val blueEdit = HslChannelAdjustment(hueShift = -40f, saturation = 15f, brightness = 20f)
        val yellowEdit = HslChannelAdjustment(hueShift = 12f, saturation = -25f, brightness = 5f)

        val updated = ColorGrade()
            .withHsl(HslChannel.RED, redEdit)
            .withHsl(HslChannel.BLUE, blueEdit)
            .withHsl(HslChannel.YELLOW, yellowEdit)

        assertEquals(redEdit, updated.hslFor(HslChannel.RED))
        assertEquals(blueEdit, updated.hslFor(HslChannel.BLUE))
        assertEquals(yellowEdit, updated.hslFor(HslChannel.YELLOW))
        assertEquals(HslChannelAdjustment(), updated.hslFor(HslChannel.GREEN))
        assertFalse(updated.isHslNeutral)
    }

    @Test
    fun shortAudioWaveformSlice_preservesExactShortDurationWithoutInflation() {
        // Synthetic 24-bucket waveform where energy only lives in the first half (0..125ms of 250ms clip).
        val peaks = List(24) { idx -> if (idx < 12) 0.9f else 0.05f }

        val fullSlice = AudioWaveformExtractor.sliceWaveformForClip(
            sourcePeaks = peaks,
            trimStartMs = 0L,
            clipDurationMs = 250L,
            speed = 1f,
            sourceDurationMs = 250L,
            targetBars = 24
        )
        assertEquals(24, fullSlice.size)
        assertTrue(fullSlice.first() > 0.8f)
        assertTrue(fullSlice.last() < 0.1f)

        val halfSlice = AudioWaveformExtractor.sliceWaveformForClip(
            sourcePeaks = peaks,
            trimStartMs = 0L,
            clipDurationMs = 115L,
            speed = 1f,
            sourceDurationMs = 250L,
            targetBars = 12
        )
        assertTrue(halfSlice.all { it > 0.8f })
    }

    @Test
    fun timelineTrim_allowsSub500MsAudioSfxAndKeepsImageThumbnails() {
        val audioClip = TimelineClip(
            assetId = "a1",
            name = "Click",
            uriString = "file:///tmp/click.wav",
            type = MediaType.AUDIO,
            trackId = "A1",
            startTimeMs = 1000L,
            durationMs = 300L,
            sourceDurationMs = 300L
        )
        val trimmedAudio = TimelineEngine.trimClipNonOverlapping(
            clips = listOf(audioClip),
            clipId = audioClip.id,
            deltaStartMs = 0L,
            deltaEndMs = -180L
        )
        assertEquals(120L, trimmedAudio.first().durationMs)

        val imageClip = TimelineClip(
            assetId = "img1",
            name = "Photo",
            uriString = "file:///tmp/photo.jpg",
            type = MediaType.IMAGE,
            trackId = "V1",
            startTimeMs = 0L,
            durationMs = 3000L,
            sourceDurationMs = 3000L,
            thumbnailPaths = listOf("/tmp/photo_thumb.jpg")
        )
        val trimmedImage = TimelineEngine.trimClipNonOverlapping(
            clips = listOf(imageClip),
            clipId = imageClip.id,
            deltaStartMs = 0L,
            deltaEndMs = -1000L
        )
        assertEquals(listOf("/tmp/photo_thumb.jpg"), trimmedImage.first().thumbnailPaths)
    }

    @Test
    fun layerPlayback_sfxBufferingAndPrerollGatingConfiguredForInstantHits() {
        val audioCfg = LayerPlaybackEngine.bufferConfigFor(audioOnly = true)
        val videoCfg = LayerPlaybackEngine.bufferConfigFor(audioOnly = false)

        assertTrue(audioCfg.bufferForPlaybackMs <= 50)
        assertTrue(audioCfg.bufferForPlaybackAfterRebufferMs <= 100)
        assertTrue(videoCfg.bufferForPlaybackMs < 150)
        assertTrue(LayerPlaybackEngine.LANE_LOOKAHEAD_MS >= 3000L)
        assertTrue(LayerPlaybackEngine.AUDIO_START_LEAD_MS > LayerPlaybackEngine.VIDEO_START_LEAD_MS)

        // Pre-rolled SFX stays muted while > 25ms away and unmutes cleanly inside 25ms window.
        assertFalse(LayerPlaybackEngine.shouldUnmutePrerolledNext(startTimeMs = 1200L, playheadMs = 1100L))
        assertTrue(LayerPlaybackEngine.shouldUnmutePrerolledNext(startTimeMs = 1200L, playheadMs = 1175L))
        assertTrue(LayerPlaybackEngine.shouldUnmutePrerolledNext(startTimeMs = 1200L, playheadMs = 1205L))
    }

    @Test
    fun waveformResolution_scalesHigherForCrisperBars() {
        assertTrue(AudioWaveformExtractor.DEFAULT_BUCKETS_PER_SEC >= 120)
        assertTrue(AudioWaveformExtractor.MAX_WAVEFORM_BUCKETS >= 4096)
        assertTrue(AudioWaveformExtractor.MAX_SEEK_WINDOWS >= 480)
        assertEquals(32, AudioWaveformExtractor.computeTargetBuckets(100L))
        assertEquals(1200, AudioWaveformExtractor.computeTargetBuckets(10_000L))
        assertEquals(4096, AudioWaveformExtractor.computeTargetBuckets(120_000L))
    }
}
