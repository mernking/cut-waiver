package com.example

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.ExportFormat
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.GLTransitionType
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.render.LayerDraw
import com.example.render.RenderMath
import com.example.render.RenderProject
import com.example.render.SourceRef
import com.example.render.TransitionDraw
import com.example.render.TransitionRole
import com.example.render.export.BackgroundRenderCoordinator
import com.example.render.gl.ShaderLib
import com.example.ui.components.extractTrackTransitions
import com.example.ui.screens.EditorAiAndAgentActions
import com.example.ui.screens.EditorInspectorAndFxActions
import com.example.ui.screens.EditorMediaAndPlaybackActions
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.EditorTimelineEditActions
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MasteringScreen
import com.example.ui.screens.computeSoundScrubPositionMs
import com.example.ui.theme.GradenTheme
import com.example.viewmodel.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransitionAndBackgroundRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `every GLTransitionType shader exposes required ratio and progress uniforms without shadowing`() {
        val types = GLTransitionType.entries.filter { it != GLTransitionType.NONE }
        assertTrue("Expected built-in GL transitions", types.isNotEmpty())
        val entryRegex = Regex("""vec4\s+transition\s*\(""")
        val shadowRegex = Regex("""\bfloat\s+ratio\s*=""")
        types.forEach { type ->
            val frag = ShaderLib.transitionFragment(type)
            assertTrue("${type.name} missing uniform float ratio;", frag.contains("uniform float ratio;"))
            assertTrue("${type.name} missing uniform float progress;", frag.contains("uniform float progress;"))
            assertTrue("${type.name} missing vec4 transition(", entryRegex.containsMatchIn(frag))
            assertFalse(
                "${type.name} must not declare local 'float ratio =' shadowing uniform float ratio",
                shadowRegex.containsMatchIn(frag)
            )
        }
    }

    @Test
    fun `RenderMath emits paired FROM and TO layers for adjacent and slightly overlapping clips and solo transitions`() {
        val track = TimelineTrack(id = "V1", label = "V1", category = TrackCategory.VIDEO, isAudio = false)
        val clipA = TimelineClip(
            id = "clip_a",
            assetId = "asset_a",
            name = "A",
            uriString = "file:///tmp/a.png",
            type = MediaType.IMAGE,
            trackId = "V1",
            startTimeMs = 0L,
            durationMs = 2000L,
            sourceDurationMs = 2000L
        )
        val clipB = TimelineClip(
            id = "clip_b",
            assetId = "asset_b",
            name = "B",
            uriString = "file:///tmp/b.png",
            type = MediaType.IMAGE,
            trackId = "V1",
            startTimeMs = 2000L,
            durationMs = 2000L,
            sourceDurationMs = 2000L,
            transitionIn = ClipTransition(type = GLTransitionType.FADE, durationMs = 600L)
        )
        val projectAdjacent = GradenProject(tracks = listOf(track), clips = listOf(clipA, clipB))
        val layersAdjacent = RenderMath.layers(RenderProject.freeze(projectAdjacent), 2150L)
        val transitionPair = extractTrackTransitions(layersAdjacent)["V1"]
        assertNotNull("Expected track V1 transition pair", transitionPair)
        assertEquals("clip_a", transitionPair!!.fromLayer?.clipId)
        assertEquals("clip_b", transitionPair.toLayer?.clipId)
        assertEquals(TransitionRole.FROM, transitionPair.fromLayer?.transition?.role)
        assertEquals(TransitionRole.TO, transitionPair.toLayer?.transition?.role)

        // Slight overlap (100ms) on same track should also pair prev + next cleanly
        val clipBOverlap = clipB.copy(startTimeMs = 1900L)
        val projectOverlap = GradenProject(tracks = listOf(track), clips = listOf(clipA, clipBOverlap))
        val layersOverlap = RenderMath.layers(RenderProject.freeze(projectOverlap), 2050L)
        val overlapPair = extractTrackTransitions(layersOverlap)["V1"]
        assertNotNull("Expected transition pair with 100ms overlap", overlapPair?.fromLayer)
        assertNotNull("Expected TO layer with 100ms overlap", overlapPair?.toLayer)

        // Solo clip with transitionIn / transitionOut should still emit transition layers
        val soloClip = clipA.copy(
            transitionIn = ClipTransition(type = GLTransitionType.FADE, durationMs = 500L),
            transitionOut = ClipTransition(type = GLTransitionType.DIRECTIONAL_WIPE, durationMs = 500L)
        )
        val projectSolo = GradenProject(tracks = listOf(track), clips = listOf(soloClip))
        val soloInLayers = RenderMath.layers(RenderProject.freeze(projectSolo), 200L)
        val soloInPair = extractTrackTransitions(soloInLayers)["V1"]
        assertEquals("clip_a", soloInPair?.toLayer?.clipId)
        assertNull(soloInPair?.fromLayer)

        val soloOutLayers = RenderMath.layers(RenderProject.freeze(projectSolo), 1750L)
        val soloOutPair = extractTrackTransitions(soloOutLayers)["V1"]
        assertEquals("clip_a", soloOutPair?.fromLayer?.clipId)
        assertNull(soloOutPair?.toLayer)
    }

    @Test
    fun `extractTrackTransitions keeps both FROM and TO layers instead of overwriting`() {
        val refA = SourceRef("a1", "file:///tmp/a.png", MediaType.IMAGE, 1920, 1080, 1000L, 0L, 1f)
        val refB = SourceRef("a2", "file:///tmp/b.png", MediaType.IMAGE, 1920, 1080, 1000L, 0L, 1f)
        val from = LayerDraw(
            clipId = "c1",
            trackId = "V1",
            media = refA,
            sourceTimeMs = 950L,
            localMs = 950L,
            order = 0,
            transform = ClipTransform(),
            opacity = 1f,
            grade = ColorGrade(),
            fx = emptyList(),
            chromaKeyHex = 0L,
            masks = emptyList(),
            transition = TransitionDraw("c2:in", GLTransitionType.CROSS_ZOOM, 0.4f, TransitionRole.FROM, 0.5f, 0f),
            overlay = null
        )
        val to = LayerDraw(
            clipId = "c2",
            trackId = "V1",
            media = refB,
            sourceTimeMs = 200L,
            localMs = 200L,
            order = 1,
            transform = ClipTransform(),
            opacity = 1f,
            grade = ColorGrade(),
            fx = emptyList(),
            chromaKeyHex = 0L,
            masks = emptyList(),
            transition = TransitionDraw("c2:in", GLTransitionType.CROSS_ZOOM, 0.4f, TransitionRole.TO, 0.5f, 0f),
            overlay = null
        )
        val map = extractTrackTransitions(listOf(from, to))
        val pair = map["V1"]
        assertNotNull(pair)
        assertEquals("c1", pair!!.fromLayer?.clipId)
        assertEquals("c2", pair.toLayer?.clipId)
    }

    @Test
    fun `computeSoundScrubPositionMs maps coordinates and clamps safely`() {
        assertEquals(0L, computeSoundScrubPositionMs(-20f, 1000f, 10_000L))
        assertEquals(5000L, computeSoundScrubPositionMs(500f, 1000f, 10_000L))
        assertEquals(10_000L, computeSoundScrubPositionMs(1200f, 1000f, 10_000L))
        assertEquals(0L, computeSoundScrubPositionMs(100f, 0f, 10_000L))
    }

    @Test
    fun `BackgroundRenderCoordinator tracks status and triggers cancel callback`() {
        BackgroundRenderCoordinator.clearSession()
        var cancelled = false
        BackgroundRenderCoordinator.beginSession("Trailer", "MP4") {
            cancelled = true
        }
        assertTrue(BackgroundRenderCoordinator.snapshot.value.isActive)
        BackgroundRenderCoordinator.updateStatus(ExportStatus.Rendering(42, "Rendering frame 42/100"))
        assertEquals(42, (BackgroundRenderCoordinator.snapshot.value.status as ExportStatus.Rendering).progressPercent)

        BackgroundRenderCoordinator.requestCancel()
        assertTrue(cancelled)
        assertFalse(BackgroundRenderCoordinator.snapshot.value.isActive)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `ExportScreen shows Render in Background controls`() {
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var bgClicked = false
        val uiState = EditorUiState(
            project = GradenProject(
                name = "Demo",
                tracks = listOf(TimelineTrack("V1", "V1", TrackCategory.VIDEO, false)),
                clips = listOf(
                    TimelineClip(
                        id = "v1",
                        assetId = "a1",
                        name = "Intro",
                        uriString = "file:///tmp/intro.mp4",
                        type = MediaType.VIDEO,
                        trackId = "V1",
                        startTimeMs = 0L,
                        durationMs = 4000L,
                        sourceDurationMs = 4000L
                    )
                )
            ),
            exportSettings = ExportSettings(format = ExportFormat.MP4),
            exportStatus = ExportStatus.Idle,
            isInitializingApp = false
        )

        composeRule.setContent {
            GradenTheme {
                ExportScreen(
                    uiState = uiState,
                    onClose = {},
                    onSelectCodec = {},
                    onSelectResolution = {},
                    onUpdateCustomResolution = { _, _ -> },
                    onSelectFps = {},
                    onRenderClick = {},
                    onRenderInBackgroundClick = { bgClicked = true },
                    onCancelExport = {},
                    onDismissExportStatus = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_background_button").assertIsDisplayed().performClick()
        assertTrue("Expected Render in Background button to invoke callback", bgClicked)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `ExportScreen active render dialog exposes Render in Background button`() {
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var moveClicked = false
        val uiState = EditorUiState(
            project = GradenProject(name = "Demo"),
            exportSettings = ExportSettings(format = ExportFormat.MP4),
            exportStatus = ExportStatus.Rendering(25, "Encoding…"),
            isInitializingApp = false
        )
        composeRule.setContent {
            GradenTheme {
                ExportScreen(
                    uiState = uiState,
                    onClose = {},
                    onSelectCodec = {},
                    onSelectResolution = {},
                    onUpdateCustomResolution = { _, _ -> },
                    onSelectFps = {},
                    onRenderClick = {},
                    onMoveToBackground = { moveClicked = true },
                    onCancelExport = {},
                    onDismissExportStatus = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_dialog_background_button").assertIsDisplayed().performClick()
        assertTrue("Expected dialog Render in Background button to invoke callback", moveClicked)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `MasteringScreen renders Sound tab scrubbable timeline line`() {
        val uiState = EditorUiState(
            project = GradenProject(
                name = "AudioDemo",
                tracks = listOf(
                    TimelineTrack("V1", "V1", TrackCategory.VIDEO, false),
                    TimelineTrack("A1", "A1", TrackCategory.AUDIO, true)
                ),
                clips = listOf(
                    TimelineClip(
                        id = "a_clip",
                        assetId = "a1",
                        name = "Beat",
                        uriString = "file:///tmp/beat.m4a",
                        type = MediaType.AUDIO,
                        trackId = "A1",
                        startTimeMs = 0L,
                        durationMs = 6000L,
                        sourceDurationMs = 6000L
                    )
                )
            ),
            playheadMs = 1500L,
            isInitializingApp = false
        )
        composeRule.setContent {
            GradenTheme {
                MasteringScreen(
                    uiState = uiState,
                    previewBitmap = null,
                    meterSnapshot = com.example.engine.AudioPlaybackEngine.AudioMeterSnapshot(),
                    onDone = {},
                    onTogglePlay = {},
                    onStepFrames = {},
                    onJumpStart = {},
                    onJumpEnd = {},
                    onUndo = {},
                    onRedo = {},
                    onToggleProxy = {},
                    onToggleHdr = {},
                    onSelectPreviewRatio = {},
                    onSelectProxyRatio = {},
                    onOpenSettings = {},
                    onToggleFullscreen = {},
                    onHitTestTap = { _, _, _, _ -> },
                    onApplyGroupTransformDelta = { _, _, _, _ -> },
                    onSeek = { _, _ -> },
                    onUpdateTrackVolume = { _, _ -> },
                    onUpdateTrackPan = { _, _ -> },
                    onToggleTrackMute = {},
                    onToggleTrackSolo = {},
                    onUpdateMasterVolume = {},
                    onSelectPlatformTarget = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sound_timeline_scrubber").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `EditorScreen composes without ClassFormatError and shows Agent button on general toolbar`() {
        var agentToggled: Boolean? = null
        val project = GradenProject(
            id = "proj_edit",
            name = "Agent Check",
            tracks = listOf(
                TimelineTrack("V1", "V1", TrackCategory.VIDEO, false),
                TimelineTrack("A1", "A1", TrackCategory.AUDIO, true)
            )
        )
        val uiState = EditorUiState(
            project = project,
            isInitializingApp = false,
            isAgentMode = false
        )
        composeRule.setContent {
            GradenTheme {
                EditorScreen(
                    uiState = uiState,
                    previewBitmap = null,
                    isWideLayout = false,
                    laneActiveByTrack = emptyMap(),
                    renderProject = RenderProject.freeze(project),
                    bypassGradeForClipId = null,
                    previewBitmapPlayheadMs = 0L,
                    mediaActions = EditorMediaAndPlaybackActions(),
                    timelineActions = EditorTimelineEditActions(),
                    inspectorActions = EditorInspectorAndFxActions(),
                    aiActions = EditorAiAndAgentActions(
                        onToggleAgentMode = { agentToggled = it }
                    )
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbar_default_agent").assertIsDisplayed().performClick()
        assertEquals(true, agentToggled)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    fun `HomeScreen exposes dimensions pill on project cards and opens ProjectDimensionsDialog`() {
        val project = GradenProject(
            id = "proj_home_dim",
            name = "Vertical Edit",
            width = 1080,
            height = 1920,
            fps = 30
        )
        composeRule.setContent {
            GradenTheme {
                HomeScreen(
                    projects = listOf(project),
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
        composeRule.onNodeWithTag("home_project_dimensions_proj_home_dim").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("project_dim_save_button").assertIsDisplayed()
    }
}
