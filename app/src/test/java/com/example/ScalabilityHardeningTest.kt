package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.example.engine.AudioPlaybackEngine
import com.example.engine.LayerPlaybackEngine
import com.example.render.export.Compositor
import com.example.render.export.ExportEngine
import com.example.ui.components.TimelineDropMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ScalabilityHardeningTest {

    @Test
    fun lruEvictionKeepsActiveTracksAndDropsOldestIdleFirst() {
        val lastUsed = linkedMapOf(
            "v1" to 10L,
            "v2" to 2L,
            "v3" to 15L,
            "v4" to 5L,
            "v5" to 20L,
            "v6" to 1L,
            "v7" to 18L,
            "v8" to 3L,
            "v9" to 12L,
            "v10" to 19L
        )
        val active = setOf("v2", "v5", "v7", "v10")

        val evicted = LayerPlaybackEngine.selectLruEvictionKeys(
            lastUsedTick = lastUsed,
            activeKeys = active,
            maxAllowed = LayerPlaybackEngine.MAX_ACTIVE_VIDEO_LANES
        )

        // 10 lanes -> cap 8 -> 2 oldest non-active evicted: v6 (tick 1) and v8 (tick 3)
        // v2 (tick 2) is protected because it is active.
        assertEquals(listOf("v6", "v8"), evicted)
        assertFalse(evicted.any { it in active })
    }

    @Test
    fun lruEvictionHandlesFortyTrackBurst() {
        val lastUsed = (1..40).associate { "track_$it" to it.toLong() }
        val active = (35..40).map { "track_$it" }.toSet()

        val evicted = LayerPlaybackEngine.selectLruEvictionKeys(
            lastUsedTick = lastUsed,
            activeKeys = active,
            maxAllowed = LayerPlaybackEngine.MAX_ACTIVE_VIDEO_LANES
        )

        assertEquals(32, evicted.size)
        assertTrue(evicted.none { it in active })
        assertEquals("track_1", evicted.first())
    }

    @Test
    fun windowedAudioIndicesCoverTwoHourTimelineCleanly() {
        val twoHoursMs = 2L * 60L * 60L * 1000L // 7,200,000 ms
        assertEquals(0, AudioPlaybackEngine.windowIndexForMs(0L))
        assertEquals(0, AudioPlaybackEngine.windowIndexForMs(-500L))
        assertEquals(0, AudioPlaybackEngine.windowIndexForMs(29_999L))
        assertEquals(1, AudioPlaybackEngine.windowIndexForMs(30_000L))
        assertEquals(30, AudioPlaybackEngine.windowIndexForMs(900_000L)) // 15 min boundary
        assertEquals(239, AudioPlaybackEngine.windowIndexForMs(twoHoursMs - 1L))
        assertEquals(240, AudioPlaybackEngine.windowIndexForMs(twoHoursMs))

        assertEquals(900_000L, AudioPlaybackEngine.windowStartMs(30))
        assertEquals(twoHoursMs - 30_000L, AudioPlaybackEngine.windowStartMs(239))

        val k1 = AudioPlaybackEngine.windowCacheKey("file:///podcast_2hr.wav", 30)
        val k2 = AudioPlaybackEngine.windowCacheKey("file:///podcast_2hr.wav", 31)
        assertNotEquals(k1, k2)
        assertTrue(k1.endsWith("#w30"))
    }

    @Test
    fun streamingPcmResamplerPreservesRatioAndAmplitudeInSmallChunks() {
        val srcRate = 44_100
        val dstRate = 48_000
        val channels = 2
        val srcFrames = 441 // 10 ms chunk
        val input = ByteArray(srcFrames * channels * 2 + 1) // +1 trailing unaligned byte
        val bb = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until srcFrames) {
            bb.putShort(f * 4, 12_000)
            bb.putShort(f * 4 + 2, -12_000)
        }

        val out = ExportEngine.resamplePcm16Chunk(
            input = input,
            inputSize = input.size,
            srcRate = srcRate,
            dstRate = dstRate,
            channels = channels
        )

        val expectedFrames = ((srcFrames.toLong() * dstRate) / srcRate).toInt()
        assertEquals(expectedFrames * channels * 2, out.size)
        val outBb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(12_000.toShort(), outBb.getShort(0))
        assertEquals((-12_000).toShort(), outBb.getShort(2))
        assertEquals(12_000.toShort(), outBb.getShort((expectedFrames - 1) * 4))
    }

    @Test
    fun aviSizeGuardAcceptsShortClipAndRejectsTwoHourFourK() {
        assertTrue(ExportEngine.isAviSizeSafe(0L))
        assertTrue(ExportEngine.isAviSizeSafe(ExportEngine.AVI_SAFE_MAX_BYTES))
        assertFalse(ExportEngine.isAviSizeSafe(ExportEngine.AVI_SAFE_MAX_BYTES + 1L))

        val short1080p = ExportEngine.estimateAviBytes(
            frameCount = 30L * 30L, // 30s @ 30fps
            width = 1920,
            height = 1080,
            bitrateMbps = 8,
            hasAudio = true,
            fps = 30
        )
        assertTrue(ExportEngine.isAviSizeSafe(short1080p))

        val twoHour4k = ExportEngine.estimateAviBytes(
            frameCount = 7200L * 30L, // 2hr @ 30fps
            width = 3840,
            height = 2160,
            bitrateMbps = 24,
            hasAudio = true,
            fps = 30
        )
        assertFalse(ExportEngine.isAviSizeSafe(twoHour4k))
    }

    @Test
    fun compositorDecoderAndCacheBoundsAreConfigured() {
        assertEquals(8, Compositor.MAX_ACTIVE_VIDEO_SOURCES)
        assertEquals(8, Compositor.MAX_PROC_TARGETS)
        assertEquals(16, Compositor.MAX_IMAGE_TEXTURES)
        assertEquals(24, Compositor.MAX_OVERLAY_CACHE)
        assertEquals(16, Compositor.MAX_CACHED_IMAGES)
    }

    @Test
    fun timelineDropMetricsAccountsForVerticalScrollAcrossFortyTracks() {
        val metrics = TimelineDropMetrics(
            lanesBoundsInRoot = Rect(left = 100f, top = 200f, right = 900f, bottom = 700f),
            horizontalScrollPx = 0,
            verticalScrollPx = 35 * 100, // scrolled down 35 tracks (100px each)
            laneViewportWidthPx = 800,
            laneHeightPx = 100f,
            zoomPxPerSec = 100f
        )

        val result = metrics.hitTestDropSlot(Offset(x = 500f, y = 250f), trackCount = 40)
        assertNotNull(result)
        assertEquals(35, result!!.first)
        assertEquals(0L, result.second)
    }
}
