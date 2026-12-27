package com.example.ui.navigation

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.QueuePlayNext
import com.example.engine.formatBytesHuman
import com.example.model.ExportStatus
import com.example.model.MediaType
import com.example.render.RenderProject
import com.example.ui.screens.ColorScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MasteringScreen
import com.example.ui.screens.RenderQueueScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.GradenTheme
import com.example.ui.theme.LocalGradenColors
import com.example.viewmodel.GradenViewModel
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
object EditorRoute

@Serializable
object ColorRoute

@Serializable
object ExportRoute

@Serializable
object SettingsRoute

@Serializable
object MasteringRoute

@Serializable
object RenderQueueRoute

@Composable
fun GradenNavHost(
    widthSizeClass: WindowWidthSizeClass,
    sharedMediaRequest: com.example.SharedMediaRequest? = null,
    onConsumeSharedMedia: () -> Unit = {},
    viewModel: GradenViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val previewBitmap by viewModel.previewBitmap.collectAsStateWithLifecycle()
    val previewBitmapPlayheadMs by viewModel.previewBitmapPlayheadMs.collectAsStateWithLifecycle()
    val scopeData by viewModel.scopeData.collectAsStateWithLifecycle()
    val meterSnapshot by viewModel.audioMeterSnapshot.collectAsStateWithLifecycle()

    LaunchedEffect(sharedMediaRequest?.id) {
        val req = sharedMediaRequest ?: return@LaunchedEffect
        onConsumeSharedMedia()
        viewModel.importSharedMediaAndOpen(req.uris) {
            navController.navigate(EditorRoute) { launchSingleTop = true }
        }
    }

    // One frozen snapshot + grade-bypass target shared by every preview surface, so preview and
    // export evaluate the same layer stack. Rebuilt only when the project or bypass toggle changes.
    val renderProject = remember(uiState.project) { RenderProject.freeze(uiState.project) }
    val bypassGradeForClipId = if (uiState.bypassGrade) uiState.activeGradingClip?.id else null

    LaunchedEffect(currentBackStackEntry) {
        val inColor = currentBackStackEntry?.destination?.hasRoute<ColorRoute>() == true
        viewModel.setColorWorkspaceActive(inColor)
    }

    // Drive playback across Editor, Color Grading, and Sound Mixer screens from one frame clock.
    LaunchedEffect(uiState.isPlaying) {
        if (!uiState.isPlaying) return@LaunchedEffect
        while (uiState.isPlaying) {
            withFrameNanos { frameNanos -> viewModel.onDisplayFrame(frameNanos) }
        }
    }

    val isWideLayout = widthSizeClass != WindowWidthSizeClass.Compact

    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            viewModel.importMediaUris(uris, forcedType = null, addToTimeline = true)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importMediaUris(uris, forcedType = MediaType.AUDIO, addToTimeline = true)
        }
    }

    val importProjectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProjectUri(uri) { success ->
                if (success) {
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                }
            }
        }
    }

    val fontFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.uploadCustomFontFolderUri(uri)
        }
    }

    val srtPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importSrtFileUri(uri)
        }
    }

    val projectsFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.updateCustomProjectsDir(uri)
        }
    }

    val exportsFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.updateCustomExportsDir(uri)
        }
    }

    GradenTheme(
        themeMode = uiState.appSettings.themeMode,
        accentColor = uiState.appSettings.accentColor,
        customAccentHex = uiState.appSettings.customAccentHex
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = HomeRoute
        ) {
        composable<HomeRoute> {
            HomeScreen(
                projects = uiState.savedProjects,
                showNewProjectDialog = uiState.showNewProjectDialog,
                appSettings = uiState.appSettings,
                statusToast = uiState.statusToast,
                activeRenderCount = uiState.activeRenderJobCount,
                onOpenRenderQueue = { navController.navigate(RenderQueueRoute) { launchSingleTop = true } },
                onSetShowNewProjectDialog = viewModel::setShowNewProjectDialog,
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onCreateProject = { name, aspect, fps ->
                    viewModel.createNewProject(name, aspect, fps)
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                },
                onCreateProjectDetailed = { name, aspect, w, h, fps ->
                    viewModel.createNewProject(name, aspect, fps, customWidth = w, customHeight = h)
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                },
                onImportProjectClick = {
                    importProjectLauncher.launch(
                        arrayOf(
                            "application/json",
                            "application/zip",
                            "application/x-zip-compressed",
                            "application/octet-stream",
                            "*/*"
                        )
                    )
                },
                onOpenProject = { projectId ->
                    viewModel.openProject(projectId)
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                },
                onRenameProject = viewModel::renameProject,
                onDuplicateProject = viewModel::duplicateProject,
                onDeleteProject = viewModel::deleteProject,
                onClearToast = viewModel::clearToast
            )
        }

        composable<RenderQueueRoute> {
            RenderQueueScreen(
                projects = uiState.savedProjects,
                renderQueue = uiState.renderQueue,
                defaultExportSettings = uiState.exportSettings,
                onBack = { navController.popBackStack() },
                onEnqueueProjects = viewModel::enqueueProjectsForRender,
                onCancelJob = viewModel::cancelRenderQueueJob,
                onRemoveJob = viewModel::removeRenderQueueJob,
                onRetryJob = viewModel::retryRenderQueueJob,
                onMoveJob = viewModel::moveRenderQueueJob,
                onClearCompleted = viewModel::clearCompletedRenderJobs
            )
        }

        composable<EditorRoute> {
            EditorScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                previewBitmapPlayheadMs = previewBitmapPlayheadMs,
                isWideLayout = isWideLayout,
                onDisplayFrame = viewModel::onDisplayFrame,
                lanePlayer = viewModel::lanePlayer,
                laneActiveByTrack = viewModel.laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId,
                onOpenColorGrade = { navController.navigate(ColorRoute) },
                onOpenMastering = { navController.navigate(MasteringRoute) },
                onOpenExport = { navController.navigate(ExportRoute) },
                onImportVisualMedia = {
                    visualPickerLauncher.launch(arrayOf("*/*"))
                },
                onImportAudio = {
                    audioPickerLauncher.launch("audio/*")
                },
                onTogglePlay = viewModel::togglePlayPause,
                onExitToHome = {
                    viewModel.pause()
                    viewModel.saveProjectNow()
                    if (!navController.popBackStack(HomeRoute, inclusive = false)) {
                        navController.navigate(HomeRoute) { launchSingleTop = true }
                    }
                },
                onStepFrames = viewModel::stepFrames,
                onJumpStart = viewModel::jumpToStart,
                onJumpEnd = viewModel::jumpToEnd,
                onSeek = { ms -> viewModel.seekTo(ms) },
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onToggleProxy = viewModel::toggleProxyMode,
                onToggleHdr = viewModel::toggleHdrMode,
                onToggleSnap = viewModel::toggleSnap,
                onToggleFullscreen = viewModel::toggleFullscreenPreview,
                onToggleLayoutFlip = viewModel::toggleLayoutFlip,
                onSetShowMediaSheet = viewModel::setShowMediaSheet,
                onSetShowProjectsSheet = viewModel::setShowProjectsSheet,
                onSetShowNewProjectDialog = viewModel::setShowNewProjectDialog,
                onSetShowInfoSheet = viewModel::setShowInfoSheet,
                onOpenTextDialog = viewModel::openTextDialog,
                onCloseTextDialog = { viewModel.setShowTextDialog(false) },
                onSelectClip = viewModel::selectClip,
                onToggleMultiSelectMode = viewModel::toggleMultiSelectMode,
                onToggleClipMultiSelect = viewModel::toggleClipInMultiSelect,
                onHitTestTap = viewModel::hitTestAndSelectAt,
                onLongPressClip = viewModel::openClipContextMenu,
                onDismissContextMenu = viewModel::dismissClipContextMenu,
                onDragSnapPreview = viewModel::updateDragSnapPreview,
                onClearDragSnapPreview = viewModel::clearDragSnapPreview,
                onMoveClipWithTrack = viewModel::moveClipWithVerticalTarget,
                onTrimClip = viewModel::trimClipEdges,
                onMoveClipTrack = viewModel::moveClipTrack,
                onZoomChange = viewModel::setTimelineZoom,
                onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta,
                onOpenInspectorTab = viewModel::setActiveInspectorTab,
                onCloseInspectorTab = viewModel::closeInspectorTab,
                onToggleAutoKeyframe = viewModel::toggleAutoKeyframe,
                onSelectAudioSubTab = viewModel::setAudioInspectorSubTab,
                onToggleEffectsGridMode = viewModel::toggleEffectsGridMode,
                onHearClip = viewModel::hearClipAudition,
                onSetSoloAudition = viewModel::setSoloAudition,
                onToggleEffectSwitch = { type ->
                    uiState.selectedClip?.let { viewModel.toggleEffectTypeSwitch(it.id, type) }
                },
                onOpenEffectDetail = { type ->
                    uiState.selectedClip?.let { viewModel.openEffectDetail(it.id, type) }
                },
                onBackFromEffectDetail = { viewModel.selectEffect(null) },
                onResetEffect = { effId ->
                    uiState.selectedClip?.let { viewModel.resetEffect(it.id, effId) }
                },
                onRemoveEffect = { effId ->
                    uiState.selectedClip?.let { viewModel.removeEffect(it.id, effId) }
                },
                onApplyVisualEffectPreset = { preset ->
                    uiState.selectedClip?.let { viewModel.applyVisualEffectPreset(it.id, preset) }
                },
                onUpdateEffectIntensity = { effId, intensity ->
                    uiState.selectedClip?.let { viewModel.updateEffectIntensity(it.id, effId, intensity) }
                },
                onUpdateEffectParams = { effId, p1, p2, p3, preset ->
                    uiState.selectedClip?.let { viewModel.updateEffectParams(it.id, effId, p1, p2, p3, preset) }
                },
                onUpdateEffectRange = { effId, startMs, endMs ->
                    uiState.selectedClip?.let { viewModel.updateEffectRange(it.id, effId, startMs, endMs) }
                },
                onToggleEffectKeyframe = { effId ->
                    uiState.selectedClip?.let { viewModel.toggleEffectKeyframeAtPlayhead(it.id, effId) }
                },
                onPrevEffectKeyframe = { effId ->
                    uiState.selectedClip?.let { viewModel.jumpToPrevEffectKeyframe(it.id, effId) }
                },
                onNextEffectKeyframe = { effId ->
                    uiState.selectedClip?.let { viewModel.jumpToNextEffectKeyframe(it.id, effId) }
                },
                onUpdateChromaKeyColor = { hex ->
                    uiState.selectedClip?.let { viewModel.updateChromaKeyColor(it.id, hex) }
                },
                onToggleChromaPicker = viewModel::toggleChromaColorPicker,
                onChromaColorPicked = viewModel::pickChromaColorFromPreview,
                onSelectMask = viewModel::selectMask,
                onAddMask = { type ->
                    uiState.selectedClip?.let { viewModel.addMaskToClip(it.id, type) }
                },
                onUpdateMask = viewModel::updateClipMask,
                onRemoveMask = { maskId ->
                    uiState.selectedClip?.let { viewModel.removeClipMask(it.id, maskId) }
                },
                onToggleMaskKeyframe = { maskId ->
                    uiState.selectedClip?.let { viewModel.toggleMaskKeyframeAtPlayhead(it.id, maskId) }
                },
                onPrevMaskKeyframe = { maskId ->
                    uiState.selectedClip?.let { viewModel.jumpToPrevMaskKeyframe(it.id, maskId) }
                },
                onNextMaskKeyframe = { maskId ->
                    uiState.selectedClip?.let { viewModel.jumpToNextMaskKeyframe(it.id, maskId) }
                },
                onMotionTrackMask = { maskId ->
                    uiState.selectedClip?.let { viewModel.runMotionTrackMask(it.id, maskId) }
                },
                onCreateMaskLayer = { maskId ->
                    uiState.selectedClip?.let { viewModel.createMaskLayerFromClip(it.id, maskId) }
                },
                onTranscribeClipToScript = viewModel::transcribeClipToScript,
                onCutTranscriptWords = viewModel::cutTranscriptWords,
                onRestoreTranscriptWords = viewModel::restoreTranscriptWords,
                onBatchCutTranscriptFillers = viewModel::batchCutTranscriptFillers,
                onBatchCutTranscriptPauses = viewModel::batchCutTranscriptPauses,
                onExportTranscriptSrt = viewModel::exportTranscriptSrt,
                onCreateMulticamGroup = viewModel::createMulticamGroupFromAssets,
                onSyncMulticamByWaveform = viewModel::syncMulticamGroupByWaveform,
                onPunchMulticamAngleCut = viewModel::punchMulticamAngleCut,
                onSwapClipMulticamAngle = viewModel::swapClipMulticamAngle,
                onToggleMulticamAudioFollowsVideo = viewModel::toggleMulticamAudioFollowsVideo,
                onUpdateBlendMode = viewModel::updateClipBlendMode,
                onUpdateMatteMode = viewModel::updateClipMatteMode,
                onUpdateFrameInterp = viewModel::updateClipFrameInterpolation,
                onUpdateRoto = viewModel::updateClipRoto,
                onUpdateTracker = viewModel::updateClipTracker,
                onRunMotionTrack = viewModel::runClipMotionTrack,
                onAttachClipToTracker = viewModel::toggleAttachClipToTracker,
                onUpdateStabilization = viewModel::updateClipStabilization,
                onRunStabilize = viewModel::runClipStabilization,
                onUpdateVirtualCamera3D = viewModel::updateVirtualCamera3D,
                onAddAdjustmentLayerTrack = viewModel::addAdjustmentLayerTrack,
                onAnalyzeReelsReframe = viewModel::analyzeClipForReelsReframe,
                onUpdateCornerPin = viewModel::updateClipCornerPin,
                onUpdateMeshWarp = viewModel::updateClipMeshWarp,
                onAddShape = viewModel::addShapeClip,
                onUpdateShape = { spec ->
                    uiState.selectedClip?.let { viewModel.updateClipShape(it.id, spec) }
                },
                onToggleShapeKeyframe = {
                    uiState.selectedClip?.let { viewModel.toggleShapeKeyframeAtPlayhead(it.id) }
                },
                onPrevShapeKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToPrevShapeKeyframe(it.id) }
                },
                onNextShapeKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToNextShapeKeyframe(it.id) }
                },
                onImportSrtClick = {
                    srtPickerLauncher.launch(arrayOf("application/x-subrip", "text/plain", "*/*"))
                },
                onRunAutoCaptionsClick = { viewModel.runAutoCaptionsOnTimeline() },
                onOpenTranscribeDialog = viewModel::openTranscribeDialog,
                onDismissTranscribeDialog = viewModel::dismissTranscribeDialog,
                onConfirmTranscribeClips = { clipIds, modelId, wordsPerClip ->
                    viewModel.runAutoCaptionsOnTimeline(clipIds, modelId, wordsPerClip)
                },
                onDownloadTranscriptionModel = viewModel::downloadTranscriptionModel,
                onOpenAiTools = viewModel::openAiToolsDialog,
                onDismissAiTools = viewModel::dismissAiToolsDialog,
                onOpenCutSilence = viewModel::openCutSilenceDialog,
                onDismissCutSilence = viewModel::dismissCutSilenceDialog,
                onUpdateCutSilenceSettings = viewModel::updateCutSilenceSettings,
                onApplyCutSilence = viewModel::applyCutSilentSpace,
                onApplyAiBackgroundBlur = viewModel::applyAiBackgroundBlur,
                onPlaceholderAiTool = viewModel::triggerPlaceholderAiTool,
                onCopyEffectsClick = viewModel::copyClipEffects,
                onPasteEffectsClick = viewModel::pasteClipEffects,
                onDeleteMediaAssets = viewModel::requestDeleteMediaAssets,
                onDeleteMediaSelection = viewModel::requestDeleteMediaSelection,
                onDismissPendingMediaDelete = viewModel::dismissPendingMediaDelete,
                onConfirmPendingMediaDelete = viewModel::confirmDeletePendingMedia,
                onCreateMediaFolder = { name -> viewModel.createMediaFolder(name, null) },
                onCreateMediaSubfolder = viewModel::createMediaFolder,
                onDeleteMediaFolder = viewModel::deleteMediaFolder,
                onMoveMediaAssetsToFolder = viewModel::moveMediaAssetsToFolder,
                onUploadCustomFontClick = {
                    fontFolderLauncher.launch(null)
                },
                onUpdateTextStyle = { preset, textScale, align, bold, italic, textHex, bgHex, hiHex, fontName, fontPath ->
                    uiState.selectedClip?.let {
                        viewModel.updateClipTextStyle(
                            clipId = it.id,
                            preset = preset,
                            textScale = textScale,
                            align = align,
                            isBold = bold,
                            isItalic = italic,
                            textColorHex = textHex,
                            bgColorHex = bgHex,
                            highlightColorHex = hiHex,
                            fontName = fontName,
                            fontFilePath = fontPath
                        )
                    }
                },
                onUpdateWordTiming = { wordIdx, newWord, startMs, endMs ->
                    uiState.selectedClip?.let {
                        viewModel.updateCaptionWordTiming(it.id, wordIdx, newWord, startMs, endMs)
                    }
                },
                onRegroupCaptionWords = { wordsPerClip ->
                    uiState.selectedClip?.let {
                        viewModel.regroupCaptionClip(it.id, wordsPerClip)
                    }
                },
                onUpdateTransform = { transform ->
                    uiState.selectedClip?.let { viewModel.updateClipTransform(it.id, transform) }
                },
                onUpdateClipTransform = viewModel::updateClipTransform,
                onToggleCropMode = { viewModel.toggleCropMode() },
                onUpdateVolume = { vol ->
                    uiState.selectedClip?.let { viewModel.updateClipVolume(it.id, vol) }
                },
                onUpdatePan = { pan ->
                    uiState.selectedClip?.let { viewModel.updateClipPan(it.id, pan) }
                },
                onToggleAudioKeyframe = {
                    uiState.selectedClip?.let { viewModel.toggleAudioKeyframeAtPlayhead(it.id) }
                },
                onPrevAudioKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToPrevAudioKeyframe(it.id) }
                },
                onNextAudioKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToNextAudioKeyframe(it.id) }
                },
                onUpdateFade = { fadeIn, fadeOut ->
                    uiState.selectedClip?.let { viewModel.updateClipFade(it.id, fadeIn, fadeOut) }
                },
                onUpdateEq = { low, mid, high ->
                    uiState.selectedClip?.let { viewModel.updateAudioEq(it.id, low, mid, high) }
                },
                onUpdatePitch = { semitones ->
                    uiState.selectedClip?.let { viewModel.updateAudioPitch(it.id, semitones) }
                },
                onSetTransition = { transition, isOut ->
                    uiState.selectedClip?.let { viewModel.setClipTransition(it.id, transition, isOut) }
                },
                onToggleKeyframeAtPlayhead = {
                    uiState.selectedClip?.let { viewModel.toggleKeyframeAtPlayhead(it.id) }
                },
                onOpenEasePanel = { clipId -> viewModel.openEasePanel(clipId) },
                onSetKeyframeEase = { clipId, ease, curve, bezier -> viewModel.setKeyframeEaseAtPlayhead(clipId, ease, curve, bezier) },
                onCloseEasePanel = { viewModel.closeEasePanel() },
                onPrevKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToPrevKeyframe(it.id) }
                },
                onNextKeyframe = {
                    uiState.selectedClip?.let { viewModel.jumpToNextKeyframe(it.id) }
                },
                onResetTransform = {
                    uiState.selectedClips.forEach { viewModel.resetClipTransform(it.id) }
                },
                onToggleTrackLock = viewModel::toggleTrackLock,
                onToggleTrackVisible = viewModel::toggleTrackVisible,
                onToggleTrackMute = viewModel::toggleTrackMute,
                onAddTrackOfCategory = viewModel::addTrackOfCategory,
                onRenameTrack = viewModel::renameTrack,
                onMoveTrackLayerUp = viewModel::moveTrackLayerUp,
                onMoveTrackLayerDown = viewModel::moveTrackLayerDown,
                onLinkTrackToMatte = viewModel::linkTrackToMatte,
                onOpenCaptionChooser = { viewModel.setShowCaptionChooserDialog(true) },
                onDismissCaptionChooser = { viewModel.setShowCaptionChooserDialog(false) },
                onMatchAudioClipClick = viewModel::requestMatchAudioClip,
                onConfirmMatchAudio = viewModel::matchAudioClipToReference,
                onDismissMatchAudio = { viewModel.requestMatchAudioClip(null) },
                onSplitClip = viewModel::splitSelectedClipAtPlayhead,
                onSplitAllClick = viewModel::splitAllTracksAtPlayhead,
                onDeleteBackwardClick = viewModel::deleteBackwardAtPlayhead,
                onDeleteForwardClick = viewModel::deleteForwardAtPlayhead,
                onRippleDeleteClip = viewModel::rippleDeleteSelectedClip,
                onRippleThroughClip = viewModel::rippleThroughClip,
                onDeleteThroughClip = viewModel::deleteThroughClip,
                onCycleSpeed = {
                    uiState.selectedClip?.let { viewModel.cycleClipSpeed(it.id) }
                },
                onUpdateSpeedCurve = viewModel::setClipSpeedCurve,
                onToggleClipMute = {
                    uiState.selectedClip?.let { viewModel.toggleClipMute(it.id) }
                },
                onUnlinkClip = viewModel::unlinkClip,
                onExtractAudioClip = viewModel::extractEmbeddedAudioForClip,
                onAudioSyncSelectedClips = viewModel::syncSelectedClipsAudio,
                onDuplicateClip = viewModel::duplicateSelectedClip,
                onDeleteClip = viewModel::deleteSelectedClip,
                onFilterChange = viewModel::setMediaFilter,
                onAddAssetToTimeline = { asset -> viewModel.addAssetToTimeline(asset) },
                onDropAssetOnTimeline = viewModel::dropAssetOnTimeline,
                onAddOrUpdateTextOverlay = viewModel::addOrUpdateTextOverlay,
                onSaveProject = viewModel::saveProjectNow,
                onCreateProject = { name, aspect, fps -> viewModel.createNewProject(name, aspect, fps) },
                onCreateProjectDetailed = { name, aspect, w, h, fps ->
                    viewModel.createNewProject(name, aspect, fps, customWidth = w, customHeight = h)
                },
                onOpenProject = viewModel::openProject,
                onDeleteProject = viewModel::deleteProject,
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onUpdateProxyRatio = viewModel::updateProxyRatio,
                onUpdatePreviewRatio = viewModel::updatePreviewQualityRatio,
                onClearToast = viewModel::clearToast,
                onOpenTtsDialog = viewModel::openTtsDialog,
                onDismissTtsDialog = viewModel::dismissTtsDialog,
                onRefreshTtsVoices = viewModel::refreshTtsVoices,
                onInstallTtsVoices = viewModel::openSystemTtsVoiceInstaller,
                onPreviewTtsVoice = viewModel::previewTtsVoice,
                onStopTtsPreview = viewModel::stopTtsPreview,
                onSynthesizeTts = viewModel::synthesizeTtsToTimeline,
                onOpenAutoReframe = viewModel::openAutoReframeDialog,
                onDismissAutoReframe = viewModel::dismissAutoReframeDialog,
                onApplyAutoReframe = viewModel::applyAutoReframe,
                onOpenVoiceIsolate = viewModel::openVoiceIsolateDialog,
                onDismissVoiceIsolate = viewModel::dismissVoiceIsolateDialog,
                onApplyVoiceIsolate = viewModel::applyVoiceIsolationAndDenoise,
                onDownloadOnnxBundle = viewModel::downloadOnnxBundle,
                onSelectInterpTarget = viewModel::selectInterpolationTarget,
                onSetEffectKeyframeEase = viewModel::setEffectKeyframeEaseAtPlayhead,
                onUpdateOutlineColor = { hex ->
                    uiState.selectedClip?.let {
                        viewModel.updateClipTextStyle(clipId = it.id, outlineColorHex = hex)
                    }
                },
                onSyncCaptionStyleToTrack = viewModel::syncCaptionStyleToTrack,
                onOpenBatchCaptionEditor = viewModel::openBatchCaptionEditor,
                onDismissBatchCaptionEditor = viewModel::dismissBatchCaptionEditor,
                onUpdateCaptionsBatch = viewModel::updateCaptionsBatch,
                onSplitCaptionInHalf = viewModel::splitCaptionClipInHalf,
                onAddCaptionLineAfter = { trackId, afterId ->
                    viewModel.addCaptionLineOnTrack(trackId, afterId)
                },
                onDeleteCaptionClip = viewModel::deleteCaptionClip
            )
        }

        composable<SettingsRoute> {
            LaunchedEffect(Unit) {
                viewModel.refreshStorageVolumes()
            }
            SettingsScreen(
                appSettings = uiState.appSettings,
                onnxStatus = uiState.onnxStatus,
                onnxDownloadProgress = uiState.onnxDownloadProgress,
                onnxDownloadMessage = uiState.onnxDownloadMessage,
                storageVolumes = uiState.storageVolumes,
                activeStorageId = uiState.activeStorageId,
                isMigratingStorage = uiState.isMigratingStorage,
                storageMigrationProgress = uiState.storageMigrationProgress,
                storageMigrationMessage = uiState.storageMigrationMessage,
                onBack = { navController.popBackStack() },
                onSelectProxyRatio = viewModel::updateProxyRatio,
                onSelectPreviewRatio = viewModel::updatePreviewQualityRatio,
                onPickProjectsFolder = { projectsFolderLauncher.launch(null) },
                onResetProjectsFolder = { viewModel.updateCustomProjectsDir(null) },
                onPickExportsFolder = { exportsFolderLauncher.launch(null) },
                onResetExportsFolder = { viewModel.updateCustomExportsDir(null) },
                onRefreshStorageVolumes = viewModel::refreshStorageVolumes,
                onMigrateStorage = viewModel::migrateAppStorage,
                onUploadCustomFont = {
                    fontFolderLauncher.launch(null)
                },
                onToggleAutoSave = viewModel::setAutoSaveEnabled,
                onSelectAutoSaveInterval = viewModel::setAutoSaveIntervalSec,
                onSetDefaultImageDuration = viewModel::setDefaultImageDuration,
                onSelectTranscriptionModel = viewModel::selectTranscriptionModel,
                onDownloadTranscriptionModel = viewModel::downloadTranscriptionModel,
                onDeleteTranscriptionModel = viewModel::deleteTranscriptionModel,
                onToggleEditFriendlyImport = viewModel::setConvertMediaToEditFriendly,
                onToggleSeparateAudioOnInsert = viewModel::setSeparateAudioOnInsert,
                onUpdateDefaultExport = { fmt, codec, res, fps, masterTarget, normalizeAudio ->
                    viewModel.updateDefaultExportSettings(
                        format = fmt,
                        codec = codec,
                        resolution = res,
                        fps = fps,
                        masterTarget = masterTarget,
                        normalizeAudio = normalizeAudio
                    )
                },
                onDownloadOnnxBundle = viewModel::downloadOnnxBundle,
                onDeleteOnnxModels = viewModel::deleteOnnxModels,
                onSelectThemeMode = viewModel::updateThemeMode,
                onSelectAccentColor = viewModel::updateAccentColor,
                onSelectCustomAccentColor = viewModel::updateCustomAccentColor
            )
        }

        composable<MasteringRoute> {
            MasteringScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                previewBitmapPlayheadMs = previewBitmapPlayheadMs,
                meterSnapshot = meterSnapshot,
                lanePlayer = viewModel::lanePlayer,
                laneActiveByTrack = viewModel.laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId,
                onDone = { navController.popBackStack() },
                onTogglePlay = viewModel::togglePlayPause,
                onStepFrames = viewModel::stepFrames,
                onJumpStart = viewModel::jumpToStart,
                onJumpEnd = viewModel::jumpToEnd,
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onToggleProxy = viewModel::toggleProxyMode,
                onToggleHdr = viewModel::toggleHdrMode,
                onSelectPreviewRatio = viewModel::updatePreviewQualityRatio,
                onSelectProxyRatio = viewModel::updateProxyRatio,
                onOpenSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } },
                onToggleFullscreen = viewModel::toggleFullscreenPreview,
                onHitTestTap = viewModel::hitTestAndSelectAt,
                onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta,
                onSeek = { ms, final -> viewModel.seekTo(ms, fastMode = !final) },
                onUpdateTrackVolume = viewModel::updateTrackVolume,
                onUpdateTrackPan = viewModel::updateTrackPan,
                onToggleTrackMute = viewModel::toggleTrackMute,
                onToggleTrackSolo = viewModel::toggleTrackSolo,
                onUpdateMasterVolume = viewModel::updateMasterVolume,
                onSelectPlatformTarget = viewModel::updateMasterPlatformTarget,
                onToggleSnap = viewModel::toggleSnap,
                onOpenMedia = {
                    viewModel.setShowMediaSheet(true)
                    navController.popBackStack()
                },
                onOpenInfo = {
                    viewModel.setShowInfoSheet(true)
                    navController.popBackStack()
                },
                onSaveProject = viewModel::saveProjectNow,
                onOpenExport = { navController.navigate(ExportRoute) { launchSingleTop = true } },
                onToggleLayoutFlip = viewModel::toggleLayoutFlip
            )
        }

        composable<ColorRoute> {
            ColorScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                previewBitmapPlayheadMs = previewBitmapPlayheadMs,
                scopeData = scopeData,
                lanePlayer = viewModel::lanePlayer,
                laneActiveByTrack = viewModel.laneActiveByTrack,
                renderProject = renderProject,
                bypassGradeForClipId = bypassGradeForClipId,
                onDone = { navController.popBackStack() },
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onToggleBypass = viewModel::toggleBypassGrade,
                onResetGrade = {
                    uiState.activeGradingClip?.let { viewModel.resetColorGrade(it.id) }
                },
                onSetScopeMode = viewModel::setScopeMode,
                onSetColorSubTab = viewModel::setColorSubTab,
                onUpdateGrade = viewModel::updateColorGrade,
                onTogglePlay = viewModel::togglePlayPause,
                onStepFrames = viewModel::stepFrames,
                onJumpStart = viewModel::jumpToStart,
                onJumpEnd = viewModel::jumpToEnd,
                onSeek = { ms -> viewModel.seekTo(ms, fastMode = false) },
                onSelectClip = viewModel::selectClip,
                onHitTestTap = viewModel::hitTestAndSelectAt,
                onMoveClipWithTrack = viewModel::moveClipWithVerticalTarget,
                onTrimClip = viewModel::trimClipEdges,
                onZoomChange = viewModel::setTimelineZoom,
                onToggleFullscreen = viewModel::toggleFullscreenPreview,
                onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta
            )
        }

        composable<ExportRoute> {
            ExportScreen(
                uiState = uiState,
                onClose = { navController.popBackStack() },
                onSelectFormat = viewModel::updateExportFormat,
                onSelectCodec = viewModel::updateExportCodec,
                onSelectResolution = viewModel::updateExportResolution,
                onUpdateCustomResolution = viewModel::updateCustomResolution,
                onSelectFps = viewModel::updateExportFps,
                onSelectMasterTarget = viewModel::updateExportMasterTarget,
                onToggleNormalizeAudio = viewModel::toggleExportNormalizeAudio,
                onUpdateReelsReframe = viewModel::updateExportReelsReframe,
                onPickExportsFolder = { exportsFolderLauncher.launch(null) },
                onResetExportsFolder = { viewModel.updateCustomExportsDir(null) },
                onRenderClick = { viewModel.startExport(inBackground = false) },
                onRenderInBackgroundClick = {
                    viewModel.startExport(inBackground = true)
                    navController.popBackStack()
                },
                onMoveToBackground = {
                    viewModel.moveExportToBackground()
                    navController.popBackStack()
                },
                onExportArchive = viewModel::exportProjectArchive,
                onCancelExport = viewModel::cancelExport,
                onDismissExportStatus = viewModel::dismissExportStatus
            )
        }
        }

        val inRenderQueueScreen = currentBackStackEntry?.destination?.hasRoute<RenderQueueRoute>() == true
        val toastMsg = uiState.renderToastMessage
        LaunchedEffect(uiState.renderToastTick, uiState.isRenderToastVisible) {
            if (uiState.isRenderToastVisible && !toastMsg.isNullOrBlank()) {
                delay(if (uiState.renderToastIsError) 5500L else 3800L)
                viewModel.dismissRenderToast()
            }
        }
        AnimatedVisibility(
            visible = uiState.isRenderToastVisible && !toastMsg.isNullOrBlank() && !inRenderQueueScreen,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            DismissibleRenderToast(
                message = toastMsg.orEmpty(),
                isError = uiState.renderToastIsError,
                isDone = uiState.renderToastIsDone,
                activeCount = uiState.activeRenderJobCount,
                onOpenQueue = {
                    viewModel.dismissRenderToast()
                    navController.navigate(RenderQueueRoute) { launchSingleTop = true }
                },
                onDismiss = viewModel::dismissRenderToast
            )
        }

        if (uiState.isInitializingApp || uiState.isLoadingProjectMedia) {
            val colors = LocalGradenColors.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas.copy(alpha = if (uiState.isInitializingApp) 1f else 0.90f))
                    .testTag("cut_waiver_loading_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.panel)
                        .border(0.9.dp, colors.border, RoundedCornerShape(22.dp))
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_cut_weaver_logo),
                        contentDescription = "Cweaver",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(15.dp))
                    )
                    Text(
                        text = "Cweaver",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = uiState.loadingStatusMessage ?: "Preparing studio...",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun DismissibleRenderToast(
    message: String,
    isError: Boolean,
    isDone: Boolean,
    activeCount: Int,
    onOpenQueue: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val borderColor = when {
        isError -> colors.error
        isDone -> colors.audioGreen
        else -> colors.accent
    }
    Row(
        modifier = modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel.copy(alpha = 0.97f))
            .border(width = 0.9.dp, color = borderColor, shape = RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenQueue)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
            .testTag("background_render_toast"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when {
            isError -> Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Render failed",
                tint = colors.error,
                modifier = Modifier.size(20.dp)
            )
            isDone -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Render finished",
                tint = colors.audioGreen,
                modifier = Modifier.size(20.dp)
            )
            else -> Icon(
                imageVector = Icons.Rounded.QueuePlayNext,
                contentDescription = "Background render running",
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 2
            )
            Text(
                text = if (activeCount > 0) "$activeCount active/queued · Tap to open Render Queue"
                else "Tap to open Render Queue",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1
            )
        }

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("background_render_toast_dismiss")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss notification (render continues in background)",
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
