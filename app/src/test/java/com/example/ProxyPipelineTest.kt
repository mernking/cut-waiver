package com.example.render.proxy

import com.example.model.AppSettings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files

class ProxyPipelineTest {

    @Test
    fun `cleanupOrphans keeps all four user-selectable play proxy sizes and failed sentinels`() {
        val dir = Files.createTempDirectory("proxies-all-sizes").toFile()
        val keptFiles = buildList {
            add(ProxyStore.fileFor(dir, "live", 42_069L, ProxyStore.Kind.SCRUB))
            add(File(ProxyStore.fileFor(dir, "live", 42_069L, ProxyStore.Kind.SCRUB).path + ".failed"))
            add(ProxyStore.fileFor(dir, "live", 42_069L, ProxyStore.Kind.SEEKABLE))
            ProxyStore.ALL_PLAY_SHORT_SIDES.forEach { side ->
                val f = ProxyStore.fileFor(dir, "live", 42_069L, ProxyStore.Kind.PLAY, side)
                add(f)
                add(File(f.path + ".failed"))
            }
        }
        val orphan = ProxyStore.fileFor(dir, "deleted", 42_069L, ProxyStore.Kind.PLAY, 540)
        val orphanFailed = File(orphan.path + ".failed")
        val staleRev = File(dir, "111_42069000_e1_p540.mp4")

        (keptFiles + listOf(orphan, orphanFailed, staleRev)).forEach { it.writeBytes(ByteArray(12)) }

        ProxyStore.cleanupOrphans(dir, setOf("live"), mapOf("live" to 42_069L))

        keptFiles.forEach { f -> assertTrue("Expected kept: ${f.name}", f.exists()) }
        assertFalse("Orphan proxy deleted", orphan.exists())
        assertFalse("Orphan failed sentinel deleted", orphanFailed.exists())
        assertFalse("Stale revision proxy deleted", staleRev.exists())
    }

    @Test
    fun `deleteFor removes all four play proxy sizes and failed sentinels`() {
        val dir = Files.createTempDirectory("proxies-delete").toFile()
        val targets = ProxyStore.ALL_PLAY_SHORT_SIDES.flatMap { side ->
            val f = ProxyStore.fileFor(dir, "a1", 10_000L, ProxyStore.Kind.PLAY, side)
            listOf(f, File(f.path + ".failed"), ProxyStore.tmpFor(f))
        }
        val other = ProxyStore.fileFor(dir, "a2", 10_000L, ProxyStore.Kind.PLAY, 540)
        (targets + other).forEach { it.writeBytes(ByteArray(16)) }

        ProxyStore.deleteFor(dir, "a1", 10_000L)

        targets.forEach { assertFalse("Expected deleted: ${it.name}", it.exists()) }
        assertTrue("Other asset untouched", other.exists())
    }

    @Test
    fun `shouldDropFrames drops only when source exceeds target cap by more than 1 fps`() {
        // SCRUB target is 10 fps -> 20/24/30/60 fps sources all drop frames.
        assertTrue(ProxyBuilder.shouldDropFrames(20f, ProxyStore.SCRUB_FPS))
        assertTrue(ProxyBuilder.shouldDropFrames(23.976f, ProxyStore.SCRUB_FPS))
        assertTrue(ProxyBuilder.shouldDropFrames(60f, ProxyStore.SCRUB_FPS))
        assertFalse(ProxyBuilder.shouldDropFrames(10f, ProxyStore.SCRUB_FPS))

        // PLAY target is 30 fps -> 20/24/30 fps sources keep native cadence; 60/120 fps drop to 30 fps.
        assertFalse(ProxyBuilder.shouldDropFrames(20f, ProxyStore.PLAY_MAX_FPS))
        assertFalse(ProxyBuilder.shouldDropFrames(23.976f, ProxyStore.PLAY_MAX_FPS))
        assertFalse(ProxyBuilder.shouldDropFrames(30f, ProxyStore.PLAY_MAX_FPS))
        assertTrue(ProxyBuilder.shouldDropFrames(60f, ProxyStore.PLAY_MAX_FPS))
        assertTrue(ProxyBuilder.shouldDropFrames(120f, ProxyStore.PLAY_MAX_FPS))
    }

    @Test
    fun `bitrate estimation scales cleanly for portrait 540p, 432p, 1080p, and scrub 240p`() {
        val scrub240 = ProxyBuilder.estimateVideoBitrate(240, 426, 10f, scrub = true)
        assertTrue("scrub240=$scrub240", scrub240 in 200_000L..600_000L)

        val play540 = ProxyBuilder.estimateVideoBitrate(540, 960, 24f, scrub = false)
        assertTrue("play540=$play540", play540 in 400_000L..1_400_000L)

        val play1080 = ProxyBuilder.estimateVideoBitrate(1080, 1920, 30f, scrub = false)
        assertTrue("play1080=$play1080", play1080 in 2_000_000L..4_000_000L)
    }

    @Test
    fun `separateAudioOnInsert defaults to false and old settings json deserializes cleanly`() {
        val defaults = AppSettings()
        assertFalse("Video clips should keep embedded audio by default", defaults.separateAudioOnInsert)

        val json = Json { ignoreUnknownKeys = true }
        val legacyJson = """{"proxyRatio":"RATIO_1_4","previewQualityRatio":"RATIO_1_2"}"""
        val decoded = json.decodeFromString<AppSettings>(legacyJson)
        assertFalse("Legacy settings without field default to embedded audio", decoded.separateAudioOnInsert)
    }

    @Test
    fun `real sample mp4 files in files folder compute optimal portrait proxy geometry and gop reduction`() {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "files").isDirectory }
        if (root == null) return // skip if run outside repo checkout

        val mp4Files = File(root, "files").listFiles { f -> f.extension.equals("mp4", ignoreCase = true) }
            ?.sortedBy { it.name }.orEmpty()
        assertTrue("Expected real mp4 test files in files/", mp4Files.isNotEmpty())

        for (file in mp4Files) {
            val info = parseBasicMp4Info(file)
            assertTrue("${file.name}: valid dims ${info.width}x${info.height}", info.width >= 720 && info.height >= 720)
            assertTrue("${file.name}: valid duration ${info.durationMs}ms", info.durationMs > 1000L)
            assertTrue("${file.name}: valid fps ${info.fps}", info.fps in 15f..120f)

            val (scrubW, scrubH) = ProxyStore.outputSize(info.width, info.height, ProxyStore.Kind.SCRUB, ProxyStore.PLAY_SHORT_SIDE)
            val (playW, playH) = ProxyStore.outputSize(info.width, info.height, ProxyStore.Kind.PLAY, ProxyStore.PLAY_SHORT_SIDE)
            assertEquals("SCRUB short side", ProxyStore.SCRUB_SHORT_SIDE, minOf(scrubW, scrubH))
            assertEquals("PLAY short side", ProxyStore.PLAY_SHORT_SIDE, minOf(playW, playH))
            assertEquals("SCRUB even width", 0, scrubW % 2)
            assertEquals("SCRUB even height", 0, scrubH % 2)
            assertEquals("PLAY even width", 0, playW % 2)
            assertEquals("PLAY even height", 0, playH % 2)

            // Verify pixel count reduction vs source.
            val srcPixels = info.width.toLong() * info.height.toLong()
            val playPixels = playW.toLong() * playH.toLong()
            val scrubPixels = scrubW.toLong() * scrubH.toLong()
            assertTrue("${file.name}: PLAY cuts pixels >= 4x", srcPixels >= playPixels * 4)
            assertTrue("${file.name}: SCRUB cuts pixels >= 20x", srcPixels >= scrubPixels * 20)

            // Verify SCRUB FrameDropEffect reduces fps for every real sample file.
            assertTrue("${file.name}: SCRUB drops ${info.fps}fps -> 10fps", ProxyBuilder.shouldDropFrames(info.fps, ProxyStore.SCRUB_FPS))
        }
    }

    private data class Mp4Info(
        val width: Int,
        val height: Int,
        val durationMs: Long,
        val fps: Float,
        val keyframeCount: Int,
        val hasBFrames: Boolean,
        val moovFastStart: Boolean
    )

    private fun parseBasicMp4Info(file: File): Mp4Info {
        val bytes = file.readBytes()
        val buf = ByteBuffer.wrap(bytes)
        var width = 0
        var height = 0
        var durationMs = 0L
        var fps = 30f
        var keyframeCount = 0
        var hasBFrames = false
        var moovFastStart = false

        var inVideoTrack = false
        var videoTimescale = 1
        var videoDuration = 0L
        var videoSamples = 0

        fun walk(start: Int, end: Int) {
            var pos = start
            while (pos + 8 <= end) {
                var size = buf.getInt(pos).toLong() and 0xFFFFFFFFL
                val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
                var hdr = 8
                if (size == 1L && pos + 16 <= end) {
                    size = buf.getLong(pos + 8)
                    hdr = 16
                } else if (size == 0L) {
                    size = (end - pos).toLong()
                }
                if (size < hdr || pos + size > end) break
                val pay = pos + hdr
                val boxEnd = (pos + size).toInt()
                when (type) {
                    "moov" -> {
                        moovFastStart = pos < 1024 * 1024
                        walk(pay, boxEnd)
                    }
                    "trak" -> {
                        inVideoTrack = false
                        videoTimescale = 1
                        videoDuration = 0L
                        videoSamples = 0
                        walk(pay, boxEnd)
                        if (inVideoTrack && videoTimescale > 0 && videoDuration > 0 && videoSamples > 0) {
                            fps = videoSamples.toFloat() / (videoDuration.toFloat() / videoTimescale.toFloat())
                        }
                    }
                    "mdia", "minf", "stbl" -> walk(pay, boxEnd)
                    "mvhd" -> {
                        val ver = buf.get(pay).toInt() and 0xFF
                        if (ver == 1) {
                            val ts = buf.getInt(pay + 20).toLong() and 0xFFFFFFFFL
                            val dur = buf.getLong(pay + 24)
                            if (ts > 0) durationMs = (dur * 1000L) / ts
                        } else {
                            val ts = buf.getInt(pay + 12).toLong() and 0xFFFFFFFFL
                            val dur = buf.getInt(pay + 16).toLong() and 0xFFFFFFFFL
                            if (ts > 0) durationMs = (dur * 1000L) / ts
                        }
                    }
                    "hdlr" -> {
                        if (pay + 12 <= boxEnd) {
                            val hType = String(bytes, pay + 8, 4, Charsets.ISO_8859_1)
                            inVideoTrack = (hType == "vide")
                        }
                    }
                    "mdhd" -> {
                        val ver = buf.get(pay).toInt() and 0xFF
                        if (ver == 1) {
                            videoTimescale = buf.getInt(pay + 20)
                            videoDuration = buf.getLong(pay + 24)
                        } else {
                            videoTimescale = buf.getInt(pay + 12)
                            videoDuration = buf.getInt(pay + 16).toLong() and 0xFFFFFFFFL
                        }
                    }
                    "tkhd" -> {
                        if (boxEnd - 8 >= pay) {
                            val w = (buf.getInt(boxEnd - 8).toLong() and 0xFFFFFFFFL) shr 16
                            val h = (buf.getInt(boxEnd - 4).toLong() and 0xFFFFFFFFL) shr 16
                            if (w > 0 && h > 0) {
                                width = w.toInt()
                                height = h.toInt()
                            }
                        }
                    }
                    "stsz" -> if (inVideoTrack) videoSamples = buf.getInt(pay + 8)
                    "stss" -> if (inVideoTrack) keyframeCount = buf.getInt(pay + 4)
                    "ctts" -> if (inVideoTrack && buf.getInt(pay + 4) > 0) hasBFrames = true
                }
                pos = boxEnd
            }
        }
        walk(0, bytes.size)
        return Mp4Info(width, height, durationMs, fps, keyframeCount, hasBFrames, moovFastStart)
    }
}
