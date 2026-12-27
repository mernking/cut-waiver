package com.example

import com.example.engine.AppStorageManager
import com.example.engine.BundledFontCatalog
import com.example.engine.BundledFontCategory
import com.example.engine.ExportLayoutCalculator
import com.example.engine.MediaPipeline
import com.example.engine.TransformMath
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.CustomFontEntry
import com.example.model.EffectType
import com.example.model.ExportFormat
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.render.export.AviMuxer
import com.example.render.export.Compositor
import com.example.render.export.ExportEngine
import com.example.render.gl.ShaderLib
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class NewFeaturesAndFixesTest {

    @Test
    fun `portrait video and exif rotated photos swap display dimensions`() {
        // 1920x1080 sensor rotated 90° or 270° -> 1080x1920 portrait
        assertEquals(1080 to 1920, MediaPipeline.resolveDisplayVideoDimensions(1920, 1080, 90))
        assertEquals(1080 to 1920, MediaPipeline.resolveDisplayVideoDimensions(1920, 1080, 270))
        assertEquals(1080 to 1920, MediaPipeline.resolveDisplayVideoDimensions(1920, 1080, -90))
        assertEquals(1920 to 1080, MediaPipeline.resolveDisplayVideoDimensions(1920, 1080, 0))
        assertEquals(1920 to 1080, MediaPipeline.resolveDisplayVideoDimensions(1920, 1080, 180))

        // Exif orientations: 6=ROTATE_90, 8=ROTATE_270, 5=TRANSPOSE, 7=TRANSVERSE swap W & H
        assertEquals(1080 to 1920, MediaPipeline.resolveExifDisplayDimensions(1920, 1080, 6))
        assertEquals(1080 to 1920, MediaPipeline.resolveExifDisplayDimensions(1920, 1080, 8))
        assertEquals(1080 to 1920, MediaPipeline.resolveExifDisplayDimensions(1920, 1080, 5))
        assertEquals(1080 to 1920, MediaPipeline.resolveExifDisplayDimensions(1920, 1080, 7))
        assertEquals(1920 to 1080, MediaPipeline.resolveExifDisplayDimensions(1920, 1080, 1))
    }

    @Test
    fun `crop transform clamps overlapping edges and calculates effective pixel size`() {
        val raw = ClipTransform(cropLeft = 0.7f, cropRight = 0.7f, cropTop = 0.25f, cropBottom = 0.25f)
        assertTrue(raw.hasCrop)
        val clamped = raw.clampedCrop()
        // Total horizontal crop cannot leave < 0.04 fraction
        assertTrue(1f - clamped.cropLeft - clamped.cropRight >= 0.039f)
        assertEquals(0.25f, clamped.cropTop, 1e-4f)
        assertEquals(0.25f, clamped.cropBottom, 1e-4f)

        val halfCrop = ClipTransform(cropLeft = 0.25f, cropRight = 0.25f, cropTop = 0.1f, cropBottom = 0.4f)
        val (effW, effH) = halfCrop.effectiveSize(1920, 1080)
        assertEquals(960f, effW, 1e-3f)
        assertEquals(540f, effH, 1e-3f)
    }

    @Test
    fun `crop keyframes interpolate smoothly and update gizmo, export layout, and quad UVs`() {
        val clip = TimelineClip(
            id = "v1",
            assetId = "a1",
            name = "Portrait Clip",
            uriString = "file:///tmp/p.mp4",
            type = MediaType.VIDEO,
            trackId = "V1",
            startTimeMs = 0L,
            durationMs = 2000L,
            sourceDurationMs = 2000L,
            sourceWidth = 1000,
            sourceHeight = 2000,
            keyframes = listOf(
                ClipKeyframe(
                    timeOffsetMs = 0L,
                    cropLeft = 0f,
                    cropTop = 0f,
                    cropRight = 0f,
                    cropBottom = 0f,
                    ease = KeyframeEase.LINEAR
                ),
                ClipKeyframe(
                    timeOffsetMs = 1000L,
                    cropLeft = 0.2f,
                    cropTop = 0.25f,
                    cropRight = 0.2f,
                    cropBottom = 0.25f,
                    ease = KeyframeEase.LINEAR
                )
            )
        )
        val mid = TransformMath.evaluateAt(clip, 500L)
        assertEquals(0.1f, mid.cropLeft, 1e-3f)
        assertEquals(0.125f, mid.cropTop, 1e-3f)
        assertEquals(0.1f, mid.cropRight, 1e-3f)
        assertEquals(0.125f, mid.cropBottom, 1e-3f)

        val end = TransformMath.evaluateAt(clip, 1000L)
        // True crop (no zooming): uncropped 1000x2000 fits into 1000x1000 as 500x1000.
        // Cropping 20% left/right (keep 60% W) and 25% top/bottom (keep 50% H) yields 300x500.
        val gizmo = TransformMath.computeGizmoGeometry(clip, end, 1000f, 1000f)
        assertEquals(150f, gizmo.halfWidth, 1e-2f)
        assertEquals(250f, gizmo.halfHeight, 1e-2f)

        val exportLayout = ExportLayoutCalculator.computeClipExportLayout(
            clip = clip,
            transform = end,
            projectWidth = 1000,
            projectHeight = 1000,
            exportWidth = 2000,
            exportHeight = 2000
        )
        assertEquals(600f, exportLayout.targetPixelWidth, 1e-2f)
        assertEquals(1000f, exportLayout.targetPixelHeight, 1e-2f)

        // Cropped UV quad maps inner crop window for both bitmap (flipV=false) and video (flipV=true)
        val bmpVerts = Compositor.computeQuadVertices(
            halfW = 300f, halfH = 500f, centerX = 500f, centerY = 500f,
            rotationDeg = 0f, canvasW = 1000, canvasH = 1000,
            flipV = false, uMin = 0.2f, vMin = 0.25f, uMax = 0.8f, vMax = 0.75f
        )
        assertEquals(0.2f, bmpVerts[2], 1e-4f)
        assertEquals(0.25f, bmpVerts[3], 1e-4f)
        assertEquals(0.8f, bmpVerts[14], 1e-4f)
        assertEquals(0.75f, bmpVerts[15], 1e-4f)

        val vidVerts = Compositor.computeQuadVertices(
            halfW = 300f, halfH = 500f, centerX = 500f, centerY = 500f,
            rotationDeg = 0f, canvasW = 1000, canvasH = 1000,
            flipV = true, uMin = 0.2f, vMin = 0.25f, uMax = 0.8f, vMax = 0.75f
        )
        assertEquals(0.2f, vidVerts[2], 1e-4f)
        assertEquals(0.75f, vidVerts[3], 1e-4f)
        assertEquals(0.25f, vidVerts[15], 1e-4f)
    }

    @Test
    fun `sharpness effect is renamed and uses threshold parameter in shader`() {
        assertEquals("Sharpness", EffectType.SHARPEN.displayName)
        assertTrue(ShaderLib.VISUAL_FX_FRAGMENT.contains("uFxType == 8"))
        assertTrue(ShaderLib.VISUAL_FX_FRAGMENT.contains("float thr = p3 * 0.14"))
    }

    @Test
    fun `new export formats expose expected extensions and labels`() {
        assertEquals("mov", ExportFormat.MOV.extension)
        assertEquals("avi", ExportFormat.AVI.extension)
        assertEquals("webm", ExportFormat.WEBM.extension)
        assertEquals("3gp", ExportFormat.THREE_GP.extension)

        assertEquals("MOV", ExportFormat.MOV.label)
        assertEquals("AVI", ExportFormat.AVI.label)
        assertEquals("WebM", ExportFormat.WEBM.label)
        assertEquals("3GP", ExportFormat.THREE_GP.label)
    }

    @Test
    fun `remuxMp4ToMov converts ftyp brand to qt and shifts stco chunk offsets`() {
        val dir = Files.createTempDirectory("mov_remux_test").toFile()
        try {
            val mp4 = File(dir, "in.mp4")
            val mov = File(dir, "out.mov")

            fun box(type: String, payload: ByteArray): ByteArray {
                val out = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
                out.putInt(8 + payload.size)
                out.put(type.toByteArray(Charsets.US_ASCII))
                out.put(payload)
                return out.array()
            }

            // Build 28-byte ftyp ('isom' + extra brand) so size differs from 20-byte qt ftyp (-8 delta)
            val ftypPayload = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
                put("isom".toByteArray(Charsets.US_ASCII))
                putInt(0x200)
                put("isom".toByteArray(Charsets.US_ASCII))
                put("iso2".toByteArray(Charsets.US_ASCII))
                put("mp41".toByteArray(Charsets.US_ASCII))
            }.array()
            val ftypBox = box("ftyp", ftypPayload)

            val mdatPayload = ByteArray(32) { 0x55 }
            val mdatBox = box("mdat", mdatPayload)

            // Offset of mdat payload starts after ftypBox (28 bytes) + mdat header (8 bytes) = 36
            val origChunkOffset = 28 + 8
            val stcoPayload = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(0) // version + flags
                putInt(1) // entry_count
                putInt(origChunkOffset)
            }.array()
            val stcoBox = box("stco", stcoPayload)
            val stblBox = box("stbl", stcoBox)
            val minfBox = box("minf", stblBox)
            val mdiaBox = box("mdia", minfBox)
            val trakBox = box("trak", mdiaBox)
            val moovBox = box("moov", trakBox)

            val fullMp4 = ByteArrayOutputStream().apply {
                write(ftypBox)
                write(mdatBox)
                write(moovBox)
            }.toByteArray()
            mp4.writeBytes(fullMp4)

            assertTrue(ExportEngine.remuxMp4ToMov(mp4, mov))
            assertTrue(mov.exists())

            val movBytes = mov.readBytes()
            // New ftyp must be 20 bytes with major brand 'qt  '
            val buf = ByteBuffer.wrap(movBytes).order(ByteOrder.BIG_ENDIAN)
            assertEquals(20, buf.getInt(0))
            assertEquals("ftyp", String(movBytes, 4, 4, Charsets.US_ASCII))
            assertEquals("qt  ", String(movBytes, 8, 4, Charsets.US_ASCII))

            // Locate stco inside moov and verify chunk offset shifted by -8 (from 36 to 28)
            val stcoPos = String(movBytes, Charsets.ISO_8859_1).indexOf("stco")
            assertTrue(stcoPos > 20)
            val patchedOffset = buf.getInt(stcoPos + 12)
            assertEquals(28, patchedOffset)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `AviMuxer writes valid RIFF AVI header, chunks, and idx1 index`() {
        val dir = Files.createTempDirectory("avi_mux_test").toFile()
        try {
            val outAvi = File(dir, "sample.avi")
            val muxer = AviMuxer(
                outFile = outAvi,
                width = 320,
                height = 240,
                fps = 24,
                hasAudio = true,
                audioSampleRate = 44100,
                audioChannels = 2
            )
            muxer.writeVideoFrame(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22, 0xFF.toByte(), 0xD9.toByte()))
            muxer.writeAudioPcmChunk(ByteArray(128))
            muxer.writeVideoFrame(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x33, 0x44, 0x55, 0xFF.toByte(), 0xD9.toByte()))
            muxer.finish()

            assertTrue(outAvi.exists())
            RandomAccessFile(outAvi, "r").use { raf ->
                val head = ByteArray(12)
                raf.readFully(head)
                assertEquals("RIFF", String(head, 0, 4, Charsets.US_ASCII))
                assertEquals("AVI ", String(head, 8, 4, Charsets.US_ASCII))
                val riffPayloadSize = ByteBuffer.wrap(head, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                assertEquals(outAvi.length().toInt() - 8, riffPayloadSize)
            }
            val text = String(outAvi.readBytes(), Charsets.ISO_8859_1)
            assertTrue(text.contains("MJPG"))
            assertTrue(text.contains("00dc"))
            assertTrue(text.contains("01wb"))
            assertTrue(text.contains("idx1"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `AppStorageManager rewrites phone and SD card paths cleanly`() {
        val oldRoot = "/data/user/0/com.example/files"
        val sdRoot = "/storage/ABCD-1234/Android/data/com.example/files"
        val sampleJson = """
            {"uriString":"file://$oldRoot/graden_media/clip1.mp4","fontPath":"$oldRoot/graden_fonts/Inter.ttf"}
        """.trimIndent()
        val rewritten = AppStorageManager.rewriteRootPathsInText(sampleJson, oldRoot, sdRoot)
        assertTrue(rewritten.contains("file://$sdRoot/graden_media/clip1.mp4"))
        assertTrue(rewritten.contains("$sdRoot/graden_fonts/Inter.ttf"))
        assertFalse(rewritten.contains(oldRoot))
    }

    @Test
    fun `compositor does not double rotate video when SurfaceTexture texMatrix already applies rotation`() {
        // Standard 0-deg V-flip SurfaceTexture matrix: m0=+1, m5=-1
        val vFlipOnly = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, -1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 1f, 0f, 1f
        )
        // 90-deg BufferQueue SurfaceTexture matrix: off-diagonals m1, m4 non-zero
        val rotated90Matrix = floatArrayOf(
            0f, 1f, 0f, 0f,
            1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        // 180-deg BufferQueue SurfaceTexture matrix: m0=-1, m5=+1
        val rotated180Matrix = floatArrayOf(
            -1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            1f, 0f, 0f, 1f
        )

        assertEquals(0f, Compositor.resolveResidualVideoRotation(0, vFlipOnly), 1e-4f)
        assertEquals(0f, Compositor.resolveResidualVideoRotation(90, rotated90Matrix), 1e-4f)
        assertEquals(0f, Compositor.resolveResidualVideoRotation(270, rotated90Matrix), 1e-4f)
        assertEquals(0f, Compositor.resolveResidualVideoRotation(180, rotated180Matrix), 1e-4f)

        // Software decoder leaving texMatrix unrotated still receives fallback rotation once
        assertEquals(90f, Compositor.resolveResidualVideoRotation(90, vFlipOnly), 1e-4f)
        assertEquals(270f, Compositor.resolveResidualVideoRotation(-90, vFlipOnly), 1e-4f)
        assertEquals(180f, Compositor.resolveResidualVideoRotation(180, vFlipOnly), 1e-4f)
        assertEquals(45f, Compositor.resolveResidualVideoRotation(45, vFlipOnly), 1e-4f)
        assertEquals(0f, Compositor.resolveResidualVideoRotation(45, rotated90Matrix), 1e-4f)
    }

    @Test
    fun `bundled commercial font catalog provides diverse font genres with unique resource keys`() {
        val fonts = BundledFontCatalog.fonts
        assertTrue(fonts.size >= 40)
        assertEquals(fonts.size, fonts.map { it.name.lowercase() }.distinct().size)
        assertEquals(fonts.size, fonts.map { it.resKey }.distinct().size)
        assertEquals(fonts.size, fonts.map { it.resId }.distinct().size)

        val categories = fonts.map { it.category }.toSet()
        assertTrue(BundledFontCategory.DISPLAY in categories)
        assertTrue(BundledFontCategory.SANS in categories)
        assertTrue(BundledFontCategory.SERIF in categories)
        assertTrue(BundledFontCategory.SCRIPT in categories)
        assertTrue(BundledFontCategory.MONO in categories)

        val bebas = BundledFontCatalog.findByName("Bebas Neue")
        assertEquals("res://font/bebas_neue", bebas?.uriPath)
        assertEquals(bebas, BundledFontCatalog.findByPath("res://font/bebas_neue"))
        assertEquals(BundledFontCategory.DISPLAY, BundledFontCatalog.categoryFor(bebas!!.toCustomFontEntry()))

        assertEquals(BundledFontCategory.SERIF, BundledFontCatalog.categoryFor(CustomFontEntry("System Serif", "")))
        assertEquals(BundledFontCategory.MONO, BundledFontCatalog.categoryFor(CustomFontEntry("System Mono", "")))
        assertEquals(BundledFontCategory.CUSTOM, BundledFontCatalog.categoryFor(CustomFontEntry("MyCustom.ttf", "/tmp/MyCustom.ttf")))
    }
}
