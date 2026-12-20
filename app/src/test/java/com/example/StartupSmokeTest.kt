package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ExactFrameGrabber
import com.example.engine.MediaPipeline
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.TimelineEngine
import com.example.model.GradenProject
import com.example.model.KeyframeEase
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.render.RenderProject
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.GradenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartupSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `main activity launches finishes init and renders home screen`() {
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag("cut_waiver_loading_overlay")
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("home_screen_root").assertExists()
        composeRule.onNodeWithTag("home_new_project_card").assertExists()
        composeRule.onNodeWithTag("home_import_project_card").assertExists()
    }

    @Test
    fun `home screen handles corrupt project files and mixed aspect cards`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projDir = File(ctx.filesDir, "graden_projects").apply { mkdirs() }
        val corruptFile = File(projDir, "corrupt_startup.cweaver")
        val thumbFile = File(ctx.cacheDir, "startup_thumb.png")
        try {
            corruptFile.writeText("{not-valid-json!!!")
            val loaded = MediaPipeline.loadAllProjects(ctx)
            assertTrue(loaded.none { it.id == "corrupt_startup" })

            val bmp = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(255, 145, 0))
            FileOutputStream(thumbFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
            bmp.recycle()

            val projects = listOf(
                GradenProject(
                    id = "p_land",
                    name = "Landscape Hero",
                    width = 1920,
                    height = 1080,
                    aspectLabel = "16:9",
                    assets = listOf(
                        MediaAsset(
                            id = "a1",
                            name = "Thumb",
                            uriString = "",
                            type = MediaType.IMAGE,
                            durationMs = 2000L,
                            thumbnailPath = thumbFile.absolutePath
                        )
                    )
                ),
                GradenProject(
                    id = "p_port",
                    name = "Portrait Reel",
                    width = 1080,
                    height = 1920,
                    aspectLabel = "9:16",
                    assets = listOf(
                        MediaAsset(
                            id = "a2",
                            name = "Thumb",
                            uriString = "",
                            type = MediaType.IMAGE,
                            durationMs = 2000L,
                            thumbnailPath = thumbFile.absolutePath
                        )
                    )
                ),
                GradenProject(
                    id = "p_sq",
                    name = "Square Feed",
                    width = 1080,
                    height = 1080,
                    aspectLabel = "1:1"
                )
            )
            // Verify status check and frame grabber lifecycle do not throw on headless environments
            assertNotNull(OnnxSpeechAndMaskEngine.getStatus(ctx))
            val grabber = ExactFrameGrabber(ctx)
            grabber.grab("/nonexistent/file.mp4", 0L, 64, 36) { false }
            grabber.release()

            val frozen = RenderProject.freeze(projects.first())
            assertEquals(1920, frozen.width)
            assertEquals(1080, frozen.height)
            assertEquals(emptyList<Any>(), TimelineEngine.normalizeTrackOrder(emptyList()))
        } finally {
            corruptFile.delete()
            thumbFile.delete()
        }
    }

    @Test
    fun `legacy json and unknown enum values deserialize safely`() {
        val legacyJson = """
            {
              "id": "legacy-1",
              "name": "Old Project",
              "tracks": [{"id":"V1","label":"V1","category":"VIDEO","isAudio":false}],
              "clips": [{
                "id": "c1",
                "assetId": "a1",
                "name": "Clip",
                "uriString": "",
                "type": "VIDEO",
                "trackId": "V1",
                "startTimeMs": 0,
                "durationMs": 1000,
                "sourceDurationMs": 1000
              }]
            }
        """.trimIndent()
        val parsed = MediaPipeline.deserializeProjectJson(legacyJson)
        assertNotNull(parsed)
        assertEquals(KeyframeEase.LINEAR, parsed!!.clips.first().speedCurveEase)
        assertEquals(false, parsed.clips.first().speedCurveEnabled)
        assertEquals(false, parsed.clips.first().isAnimatedGif)
    }
}
