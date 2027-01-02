package com.example

import com.example.engine.AudioTrackRecorder
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioTrackRecorderTest {

    @Test
    fun buildWavHeader_producesCanonicalPcm16Header() {
        val dataSize = 88_200L // 1 second @ 44100 Hz mono 16-bit
        val sampleRate = 44_100
        val header = AudioTrackRecorder.buildWavHeader(
            dataSizeBytes = dataSize,
            sampleRate = sampleRate,
            channels = 1,
            bitsPerSample = 16
        )

        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(header, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(header, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals((dataSize + 36L).toInt(), buf.getInt(4))
        assertEquals(16, buf.getInt(16)) // PCM fmt chunk size
        assertEquals(1.toShort(), buf.getShort(20)) // PCM tag
        assertEquals(1.toShort(), buf.getShort(22)) // mono
        assertEquals(sampleRate, buf.getInt(24))
        assertEquals(sampleRate * 2, buf.getInt(28)) // byte rate
        assertEquals(2.toShort(), buf.getShort(32)) // block align
        assertEquals(16.toShort(), buf.getShort(34)) // bits per sample
        assertEquals(dataSize.toInt(), buf.getInt(40))
    }

    @Test
    fun computeNormalizedMeterLevel_handlesSilenceMonotonicAndClamp() {
        val silence = AudioTrackRecorder.computeNormalizedMeterLevel(0f, 0f)
        val quiet = AudioTrackRecorder.computeNormalizedMeterLevel(0.02f, 0.03f)
        val loud = AudioTrackRecorder.computeNormalizedMeterLevel(0.5f, 0.7f)
        val clipped = AudioTrackRecorder.computeNormalizedMeterLevel(2.0f, 3.0f)

        assertEquals(0f, silence, 1e-5f)
        assertTrue(quiet > silence)
        assertTrue(loud > quiet)
        assertEquals(1f, clipped, 1e-5f)
    }

    @Test
    fun resamplePeaks_returnsExactNormalizedLength() {
        val raw = listOf(0.1f, 0.4f, 0.8f, 0.2f, 0.0f, 0.6f, 1.0f, 0.3f)
        val resampled = AudioTrackRecorder.resamplePeaks(raw, targetCount = 4)

        assertEquals(4, resampled.size)
        assertTrue(resampled.all { it in 0.05f..1f })
        assertEquals(1f, resampled.maxOrNull() ?: 0f, 1e-4f)
        assertTrue(AudioTrackRecorder.resamplePeaks(emptyList(), 10).isEmpty())
    }

    @Test
    fun timelineTrack_defaultsDisarmedWithSystemDefaultInput() {
        val track = TimelineTrack(
            id = "a1",
            label = "Audio 1",
            category = TrackCategory.AUDIO
        )
        assertFalse(track.isArmedForRecord)
        assertNull(track.inputDeviceId)
    }
}
