package com.example

import com.example.engine.ProjectArchiveManager
import com.example.engine.TransformMath
import com.example.model.AppAccentColor
import com.example.model.AppSettings
import com.example.model.AppThemeMode
import com.example.model.AudioKeyframe
import com.example.model.GradenProject
import com.example.model.KeyframeEase
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CutWeaverAuditTest {

    @Test
    fun `compositor quad vertices flip only texture V for video and keep bitmaps upright`() {
        val w = 1000
        val h = 1000
        val bitmapVerts = com.example.render.export.Compositor.computeQuadVertices(
            halfW = 250f,
            halfH = 250f,
            centerX = 500f,
            centerY = 500f,
            rotationDeg = 0f,
            canvasW = w,
            canvasH = h,
            flipV = false
        )
        // Corner 0 (top-left on screen: ndcY = +0.5) should have v = 0 for bitmaps
        assertEquals(0.5f, bitmapVerts[1], 1e-4f)
        assertEquals(0f, bitmapVerts[3], 1e-4f)
        // Corner 2 (bottom-left on screen: ndcY = -0.5) should have v = 1 for bitmaps
        assertEquals(-0.5f, bitmapVerts[9], 1e-4f)
        assertEquals(1f, bitmapVerts[11], 1e-4f)

        val videoVerts = com.example.render.export.Compositor.computeQuadVertices(
            halfW = 250f,
            halfH = 250f,
            centerX = 500f,
            centerY = 500f,
            rotationDeg = 0f,
            canvasW = w,
            canvasH = h,
            flipV = true
        )
        // Screen positions must be IDENTICAL when flipV = true
        assertEquals(bitmapVerts[0], videoVerts[0], 1e-4f)
        assertEquals(bitmapVerts[1], videoVerts[1], 1e-4f)
        assertEquals(bitmapVerts[8], videoVerts[8], 1e-4f)
        assertEquals(bitmapVerts[9], videoVerts[9], 1e-4f)
        // Only texture V should invert for OES / FBO video
        assertEquals(1f, videoVerts[3], 1e-4f)
        assertEquals(0f, videoVerts[11], 1e-4f)

        // Rotated 90° keeps corner screen coordinates identical across flipV values
        val rotBitmap = com.example.render.export.Compositor.computeQuadVertices(
            200f, 100f, 500f, 500f, 90f, w, h, flipV = false
        )
        val rotVideo = com.example.render.export.Compositor.computeQuadVertices(
            200f, 100f, 500f, 500f, 90f, w, h, flipV = true
        )
        for (i in 0 until 4) {
            assertEquals(rotBitmap[i * 4], rotVideo[i * 4], 1e-4f)
            assertEquals(rotBitmap[i * 4 + 1], rotVideo[i * 4 + 1], 1e-4f)
            assertEquals(1f - rotBitmap[i * 4 + 3], rotVideo[i * 4 + 3], 1e-4f)
        }
    }

    @Test
    fun `audio keyframes interpolate volume and pan and support toggle and navigation`() {
        val baseClip = TimelineClip(
            id = "aud_1",
            assetId = "asset_1",
            name = "Voice",
            uriString = "file:///tmp/voice.wav",
            type = MediaType.AUDIO,
            trackId = "A1",
            startTimeMs = 1000L,
            durationMs = 4000L,
            sourceDurationMs = 4000L,
            volume = 1.0f,
            pan = 0f,
            audioKeyframes = listOf(
                AudioKeyframe(timeOffsetMs = 0L, volume = 0.2f, pan = -1.0f, ease = KeyframeEase.LINEAR),
                AudioKeyframe(timeOffsetMs = 2000L, volume = 1.0f, pan = 1.0f, ease = KeyframeEase.LINEAR)
            )
        )

        val (midVol, midPan) = TransformMath.evaluateAudioAt(baseClip, 2000L)
        assertEquals(0.6f, midVol, 0.01f)
        assertEquals(0.0f, midPan, 0.01f)

        val (endVol, endPan) = TransformMath.evaluateAudioAt(baseClip, 4500L)
        assertEquals(1.0f, endVol, 0.01f)
        assertEquals(1.0f, endPan, 0.01f)

        assertTrue(TransformMath.hasAudioKeyframeNear(baseClip, 1020L))
        assertFalse(TransformMath.hasAudioKeyframeNear(baseClip, 2000L))
        assertEquals(1000L, TransformMath.prevAudioKeyframeMs(baseClip, 2000L))
        assertEquals(3000L, TransformMath.nextAudioKeyframeMs(baseClip, 2000L))

        val added = TransformMath.toggleAudioKeyframe(baseClip, 2000L)
        assertEquals(3, added.size)
        val removed = TransformMath.toggleAudioKeyframe(baseClip.copy(audioKeyframes = added), 2000L)
        assertEquals(2, removed.size)
    }

    @Test
    fun `app settings serialization preserves defaults for legacy json and round trips theme customization`() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<AppSettings>("""{"autoSaveEnabled":true}""")
        assertEquals(AppThemeMode.OBSIDIAN, legacy.themeMode)
        assertEquals(AppAccentColor.AMBER, legacy.accentColor)

        val custom = AppSettings(themeMode = AppThemeMode.LIGHT, accentColor = AppAccentColor.CYAN)
        val encoded = json.encodeToString(custom)
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(AppThemeMode.LIGHT, decoded.themeMode)
        assertEquals(AppAccentColor.CYAN, decoded.accentColor)
    }

    @Test
    fun `project archive exports relative media paths and restores absolute uris on import`() {
        val tempRoot = Files.createTempDirectory("cweaver_archive_test").toFile()
        try {
            val sampleMedia = File(tempRoot, "clip.bin").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
            val originalUri = sampleMedia.toURI().toString()
            val project = GradenProject(
                id = "proj_archive_1",
                name = "Archive Demo",
                assets = listOf(
                    MediaAsset(
                        id = "a1",
                        name = "clip.bin",
                        uriString = originalUri,
                        type = MediaType.IMAGE,
                        durationMs = 3000L,
                        proxyPath = "/stale/local/proxy.jpg"
                    )
                ),
                clips = listOf(
                    TimelineClip(
                        id = "c1",
                        assetId = "a1",
                        name = "clip.bin",
                        uriString = originalUri,
                        proxyUriString = "/stale/local/proxy.mp4",
                        type = MediaType.IMAGE,
                        trackId = "V1",
                        startTimeMs = 0L,
                        durationMs = 3000L,
                        sourceDurationMs = 3000L
                    )
                )
            )

            val baos = ByteArrayOutputStream()
            val (bundled, skipped) = ProjectArchiveManager.exportArchiveToStream(
                project = project,
                outputStream = baos,
                resolveSource = { sampleMedia.inputStream() }
            )
            assertEquals(1, bundled)
            assertEquals(0, skipped)

            val zipBytes = baos.toByteArray()
            val entryNames = mutableListOf<String>()
            var manifestText: String? = null
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryNames.add(entry.name)
                    if (entry.name == ProjectArchiveManager.ARCHIVE_MANIFEST_NAME) {
                        manifestText = zis.readBytes().toString(Charsets.UTF_8)
                    }
                    zis.closeEntry()
                }
            }
            assertTrue(entryNames.contains(ProjectArchiveManager.ARCHIVE_MANIFEST_NAME))
            assertTrue(entryNames.any { it.startsWith(ProjectArchiveManager.ARCHIVE_ASSETS_DIR) })
            assertNotNull(manifestText)
            assertTrue(manifestText!!.contains("assets/clip.bin"))

            val extractDir = File(tempRoot, "extracted")
            val imported = ProjectArchiveManager.importArchiveFromStream(
                inputStream = ByteArrayInputStream(zipBytes),
                destRootDir = extractDir
            )
            assertNotNull(imported)
            assertEquals("Archive Demo", imported!!.name)
            assertNull(imported.assets.first().proxyPath)
            assertNull(imported.clips.first().proxyUriString)
            assertTrue(imported.assets.first().uriString.startsWith("file:"))
            val restoredFile = File(android.net.Uri.parse(imported.assets.first().uriString).path!!)
            assertTrue(restoredFile.exists())
            assertEquals(5L, restoredFile.length())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `project archive import blocks zip slip path traversal entries`() {
        val tempRoot = Files.createTempDirectory("cweaver_zipslip_test").toFile()
        try {
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("../../evil.txt"))
                zos.write("pwned".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            val extractDir = File(tempRoot, "safe_dest")
            try {
                ProjectArchiveManager.importArchiveFromStream(
                    inputStream = ByteArrayInputStream(baos.toByteArray()),
                    destRootDir = extractDir
                )
                fail("Expected SecurityException for Zip Slip entry")
            } catch (expected: SecurityException) {
                assertTrue(expected.message.orEmpty().contains("Unsafe archive entry path"))
            }
            assertFalse(File(tempRoot.parentFile, "evil.txt").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `saveProject updates same project in place cleans up duplicates and separates distinct projects`() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.filesDir, "graden_projects").apply { deleteRecursively(); mkdirs() }
        try {
            val projV1 = GradenProject(id = "proj_same_1", name = "Project 1", updatedAtMs = 100L)
            val file1 = com.example.engine.MediaPipeline.saveProject(ctx, projV1)
            assertEquals("Project 1.cweaver", file1.name)

            // Simulate a legacy `(1)` duplicate file on disk for the same project ID
            File(dir, "cweaver_Project_1 (1).cweaver").writeText(
                com.example.engine.MediaPipeline.serializeProjectJson(projV1.copy(updatedAtMs = 50L))
            )

            // Re-saving the same project ID must update the canonical file and remove duplicates
            val projV2 = projV1.copy(fps = 60, updatedAtMs = 200L)
            val file2 = com.example.engine.MediaPipeline.saveProject(ctx, projV2)
            assertEquals(file1.absolutePath, file2.absolutePath)
            val remainingAfterResave = dir.listFiles { f -> f.extension == "cweaver" }.orEmpty()
            assertEquals(1, remainingAfterResave.size)
            assertEquals(60, com.example.engine.MediaPipeline.loadAllProjects(ctx).single { it.id == "proj_same_1" }.fps)

            // A DIFFERENT project with the exact same name must NOT overwrite Project 1
            val distinct = GradenProject(id = "abcdef12-3456-7890-abcd-ef1234567890", name = "Project 1", updatedAtMs = 300L)
            val distinctFile = com.example.engine.MediaPipeline.saveProject(ctx, distinct)
            assertTrue(distinctFile.absolutePath != file1.absolutePath)
            assertTrue(distinctFile.name.contains("abcdef"))

            val loaded = com.example.engine.MediaPipeline.loadAllProjects(ctx)
            assertEquals(2, loaded.size)
            assertEquals(60, loaded.first { it.id == "proj_same_1" }.fps)

            // Renaming removes old filename for the renamed project only
            val renamed = projV2.copy(name = "Renamed Hero", updatedAtMs = 400L)
            val renamedFile = com.example.engine.MediaPipeline.saveProject(ctx, renamed)
            assertEquals("Renamed Hero.cweaver", renamedFile.name)
            assertFalse(file1.exists())
            assertTrue(distinctFile.exists())

            // Unicode project names are preserved cleanly without generic prefixes
            val unicodeProj = GradenProject(id = "uni_1", name = "Café Edit 2026", updatedAtMs = 500L)
            assertEquals("Café Edit 2026.cweaver", com.example.engine.MediaPipeline.projectFileName(unicodeProj))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `export formats include cw archive audio and png with valid riff wave header`() {
        assertEquals("cwarchive", com.example.model.ExportFormat.CW_ARCHIVE.extension)
        assertEquals("cwarchive", ProjectArchiveManager.ARCHIVE_EXTENSION)
        assertEquals("m4a", com.example.model.ExportFormat.M4A.extension)
        assertEquals("wav", com.example.model.ExportFormat.WAV.extension)
        assertEquals("png", com.example.model.ExportFormat.PNG.extension)

        val header = com.example.render.export.ExportEngine.buildWavHeader(
            pcmDataBytes = 192000L,
            sampleRate = 48000,
            channels = 2,
            bitsPerSample = 16
        )
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(header, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(header, 36, 4, Charsets.US_ASCII))
        val bb = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + 192000, bb.getInt(4))
        assertEquals(2.toShort(), bb.getShort(22))
        assertEquals(48000, bb.getInt(24))
        assertEquals(192000, bb.getInt(28))
        assertEquals(192000, bb.getInt(40))
    }

    @Test
    fun `color grade exposure and selective HSL isolate target hue bands accurately`() {
        val neutral = com.example.model.ColorGrade()
        assertTrue(neutral.isNeutral)
        assertTrue(neutral.isHslNeutral)

        val exposed = neutral.copy(exposure = 25f)
        assertFalse(exposed.isNeutral)
        assertTrue(exposed.isHslNeutral)

        val redShifted = neutral.withHsl(
            com.example.model.HslChannel.RED,
            com.example.model.HslChannelAdjustment(hueShift = 80f, saturation = 20f, brightness = 0f)
        )
        assertFalse(redShifted.isHslNeutral)
        assertFalse(redShifted.isNeutral)
        assertTrue(redShifted.copy(hslEnabled = false).isHslNeutral)

        // Verify eyedropper nearest-channel mapping
        assertEquals(com.example.model.HslChannel.RED, com.example.engine.ColorMath.nearestHslChannel(android.graphics.Color.rgb(240, 20, 20)))
        assertEquals(com.example.model.HslChannel.GREEN, com.example.engine.ColorMath.nearestHslChannel(android.graphics.Color.rgb(20, 230, 30)))
        assertEquals(com.example.model.HslChannel.BLUE, com.example.engine.ColorMath.nearestHslChannel(android.graphics.Color.rgb(25, 110, 245)))

        // Verify selective CPU pixel grading shifts pure red without altering pure green or gray
        val bmp = android.graphics.Bitmap.createBitmap(3, 1, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, android.graphics.Color.rgb(220, 30, 30))   // Red
        bmp.setPixel(1, 0, android.graphics.Color.rgb(30, 220, 30))   // Green
        bmp.setPixel(2, 0, android.graphics.Color.rgb(128, 128, 128)) // Gray
        val graded = com.example.engine.ColorMath.applyPrecisionGrade(bmp, redShifted)
        val outRed = graded.getPixel(0, 0)
        val outGreen = graded.getPixel(1, 0)
        val outGray = graded.getPixel(2, 0)

        // Red pixel's green channel should jump strongly when shifting hue positive toward yellow/orange
        assertTrue("Expected red pixel to shift hue, got ${android.graphics.Color.green(outRed)}", android.graphics.Color.green(outRed) > 65)
        // Green pixel must stay virtually untouched
        assertTrue(kotlin.math.abs(android.graphics.Color.red(outGreen) - 30) <= 4)
        assertTrue(kotlin.math.abs(android.graphics.Color.green(outGreen) - 220) <= 4)
        // Gray pixel has zero saturation so HSL shift leaves it unchanged
        assertTrue(kotlin.math.abs(android.graphics.Color.red(outGray) - 128) <= 2)
        assertTrue(kotlin.math.abs(android.graphics.Color.green(outGray) - 128) <= 2)
    }

    @Test
    fun `app settings custom accent hex and caption words per clip round trip safely`() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<AppSettings>("""{"autoSaveEnabled":true}""")
        assertNull(legacy.customAccentHex)
        assertEquals(4, legacy.captionWordsPerClip)

        val custom = AppSettings(customAccentHex = 0xFF33AAFFL, captionWordsPerClip = 2)
        val decoded = json.decodeFromString<AppSettings>(json.encodeToString(custom))
        assertEquals(0xFF33AAFFL, decoded.customAccentHex)
        assertEquals(2, decoded.captionWordsPerClip)
    }

    @Test
    fun `timeline trim edge snapping snaps to playhead and cross-layer clip boundaries`() {
        val c1 = TimelineClip(
            id = "c1", assetId = "a1", name = "Main", uriString = "",
            type = MediaType.VIDEO, trackId = "V1",
            startTimeMs = 1000L, durationMs = 3000L, sourceDurationMs = 5000L
        )
        val otherTrack = TimelineClip(
            id = "c2", assetId = "a2", name = "Overlay", uriString = "",
            type = MediaType.IMAGE, trackId = "V2",
            startTimeMs = 500L, durationMs = 2000L, sourceDurationMs = 5000L // ends at 2500ms
        )
        val clips = listOf(c1, otherTrack)

        // Snap left edge toward playhead at 1120ms (within 180ms threshold)
        val (dStartPlayhead, _, guide1) = com.example.engine.TimelineEngine.snapTrimEdges(
            clips = clips,
            clipId = "c1",
            deltaStartMs = 80L, // target 1080ms -> snaps to 1120ms
            deltaEndMs = 0L,
            playheadMs = 1120L,
            snapEnabled = true
        )
        assertEquals(120L, dStartPlayhead)
        assertEquals(1120L, guide1)

        // Snap right edge toward otherTrack's end (2500ms) while far from playhead
        val (_, dEndCross, guide2) = com.example.engine.TimelineEngine.snapTrimEdges(
            clips = clips,
            clipId = "c1",
            deltaStartMs = 0L,
            deltaEndMs = -1420L, // end 4000 - 1420 = 2580 -> snaps to 2500ms
            playheadMs = 9000L,
            snapEnabled = true
        )
        assertEquals(-1500L, dEndCross)
        assertEquals(2500L, guide2)
    }

    @Test
    fun `splitTranscriptIntoCaptionClips honors words per clip with contiguous word timings`() {
        val clips = com.example.engine.SrtParserAndFontEngine.splitTranscriptIntoCaptionClips(
            text = "Build fast clean video edits every single day",
            baseStartMs = 1000L,
            segDurationMs = 4000L,
            targetTrackId = "T1",
            wordsPerClip = 3
        )
        assertEquals(3, clips.size)
        assertEquals("Build fast clean", clips[0].textContent)
        assertEquals("video edits every", clips[1].textContent)
        assertEquals("single day", clips[2].textContent)

        // Contiguous monotonic start/end timestamps spanning the segment
        assertEquals(1000L, clips.first().startTimeMs)
        for (i in 0 until clips.lastIndex) {
            assertEquals(clips[i].endTimeMs, clips[i + 1].startTimeMs)
        }
        assertEquals(5000L, clips.last().endTimeMs)

        // Every chunk carries word-level timing entries matching its words
        clips.forEach { clip ->
            assertEquals(clip.textContent.split(" ").size, clip.wordTimings.size)
            assertEquals(0L, clip.wordTimings.first().startMs)
            assertTrue(clip.wordTimings.last().endMs <= clip.durationMs)
        }
    }
}
