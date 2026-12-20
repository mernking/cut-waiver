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
}
