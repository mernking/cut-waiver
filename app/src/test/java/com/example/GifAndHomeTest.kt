package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.engine.GifCodec
import com.example.engine.MediaPipeline
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.GradenTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GifAndHomeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `gif import probes animated metadata saves gif extension and previews distinct frames`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val sourceFile = File(ctx.cacheDir, "sample_anim.bin")
        val w = 24
        val h = 16
        val red = 0xFFE53935.toInt()
        val blue = 0xFF1E88E5.toInt()
        val frames = listOf(
            GifCodec.GifFrame(IntArray(w * h) { red }, w, h, 100L),
            GifCodec.GifFrame(IntArray(w * h) { blue }, w, h, 150L)
        )
        try {
            val encoded = FileOutputStream(sourceFile).use { fos ->
                GifCodec.encodeAnimatedGif(frames, fos, loopCount = 0, maxColors = 32)
            }
            assertTrue("Expected GIF encoding to succeed", encoded)

            // Import from a file URI whose extension is intentionally NOT .gif to exercise magic-byte detection
            val asset = MediaPipeline.importMediaUri(ctx, Uri.fromFile(sourceFile))
            assertNotNull("GIF import should return a MediaAsset", asset)
            assertEquals(MediaType.IMAGE, asset!!.type)
            assertTrue("Imported animated GIF must be flagged isAnimatedGif", asset.isAnimatedGif)
            assertTrue("Imported file should be persisted with .gif extension", asset.uriString.endsWith(".gif", ignoreCase = true))
            assertEquals(w, asset.width)
            assertEquals(h, asset.height)
            assertEquals(250L, asset.durationMs)

            // Previewing distinct timestamps should decode distinct frames (red at 0ms, blue at 150ms)
            val clip = TimelineClip(
                id = "gif_clip_1",
                assetId = asset.id,
                name = asset.name,
                uriString = asset.uriString,
                type = MediaType.IMAGE,
                isAnimatedGif = true,
                trackId = "V1",
                startTimeMs = 0L,
                durationMs = asset.durationMs,
                sourceDurationMs = asset.durationMs
            )
            val bmp0 = MediaPipeline.loadClipFrameCached(
                clip = clip,
                localMs = 0L,
                clipLocalTimelineMs = 0L,
                reqW = 64,
                reqH = 64,
                proxyMode = false,
                ctx = ctx
            )
            val bmp1 = MediaPipeline.loadClipFrameCached(
                clip = clip,
                localMs = 150L,
                clipLocalTimelineMs = 150L,
                reqW = 64,
                reqH = 64,
                proxyMode = false,
                ctx = ctx
            )
            assertNotNull(bmp0)
            assertNotNull(bmp1)
            assertNotEquals("Animated GIF preview should advance frames over time", bmp0!!.getPixel(0, 0), bmp1!!.getPixel(0, 0))
            assertEquals(red, bmp0.getPixel(0, 0))
            assertEquals(blue, bmp1.getPixel(0, 0))
        } finally {
            sourceFile.delete()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `home screen renders first project in 16x9 hero slot and remaining projects in responsive grid`() {
        val projects = listOf(
            GradenProject(id = "p_hero", name = "Hero Edit", width = 1920, height = 1080, aspectLabel = "16:9"),
            GradenProject(id = "p_two", name = "Reel Two", width = 1080, height = 1920, aspectLabel = "9:16"),
            GradenProject(id = "p_three", name = "Square Cut", width = 1080, height = 1080, aspectLabel = "1:1")
        )
        composeRule.setContent {
            GradenTheme {
                HomeScreen(
                    projects = projects,
                    showNewProjectDialog = false,
                    statusToast = null,
                    onSetShowNewProjectDialog = {},
                    onCreateProject = { _, _, _ -> },
                    onImportProjectClick = {},
                    onOpenProject = {},
                    onRenameProject = { _, _ -> },
                    onDuplicateProject = {},
                    onDeleteProject = {},
                    onClearToast = {}
                )
            }
        }
        composeRule.waitForIdle()
        val heroBounds = composeRule
            .onNodeWithTag("home_featured_project_card", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val heroRatio = heroBounds.width / heroBounds.height
        assertEquals("Phone hero card should be 16:9", 16f / 9f, heroRatio, 0.08f)
        composeRule.onNodeWithTag("home_project_card_p_hero").assertIsDisplayed()
        composeRule.onNodeWithTag("home_project_card_p_two").assertIsDisplayed()
        composeRule.onNodeWithTag("home_project_card_p_three").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w960dp-h640dp-xxhdpi")
    fun `home screen adapts featured hero layout cleanly on tablet width`() {
        val projects = listOf(
            GradenProject(id = "p_hero", name = "Wide Showcase", width = 1920, height = 1080, aspectLabel = "16:9"),
            GradenProject(id = "p_two", name = "B-Roll", width = 1080, height = 1350, aspectLabel = "4:5"),
            GradenProject(id = "p_three", name = "Teaser", width = 1920, height = 1080, aspectLabel = "16:9")
        )
        composeRule.setContent {
            GradenTheme {
                HomeScreen(
                    projects = projects,
                    showNewProjectDialog = false,
                    statusToast = null,
                    onSetShowNewProjectDialog = {},
                    onCreateProject = { _, _, _ -> },
                    onImportProjectClick = {},
                    onOpenProject = {},
                    onRenameProject = { _, _ -> },
                    onDuplicateProject = {},
                    onDeleteProject = {},
                    onClearToast = {}
                )
            }
        }
        composeRule.waitForIdle()
        val heroBounds = composeRule
            .onNodeWithTag("home_featured_project_card", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val heroRatio = heroBounds.width / heroBounds.height
        assertEquals("Tablet hero preview should stay 16:9", 16f / 9f, heroRatio, 0.08f)
        val fullCardBounds = composeRule
            .onNodeWithTag("home_project_card_p_hero")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Tablet hero card should use split horizontal layout wider than 16:9 media frame",
            fullCardBounds.width > heroBounds.width * 1.25f
        )
        composeRule.onNodeWithTag("home_project_card_p_hero").assertIsDisplayed()
        composeRule.onNodeWithTag("home_project_card_p_two").assertIsDisplayed()
        composeRule.onNodeWithTag("home_project_card_p_three").assertIsDisplayed()
    }
}
