package com.example.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.model.MediaType
import com.example.ui.screens.ColorScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.HomeScreen
import com.example.viewmodel.GradenViewModel
import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
object EditorRoute

@Serializable
object ColorRoute

@Serializable
object ExportRoute

@Composable
fun GradenNavHost(
    widthSizeClass: WindowWidthSizeClass,
    viewModel: GradenViewModel = viewModel()
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val previewBitmap by viewModel.previewBitmap.collectAsStateWithLifecycle()
    val scopeData by viewModel.scopeData.collectAsStateWithLifecycle()

    val isWideLayout = widthSizeClass != WindowWidthSizeClass.Compact

    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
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

    NavHost(
        navController = navController,
        startDestination = HomeRoute
    ) {
        composable<HomeRoute> {
            HomeScreen(
                projects = uiState.savedProjects,
                showNewProjectDialog = uiState.showNewProjectDialog,
                statusToast = uiState.statusToast,
                onSetShowNewProjectDialog = viewModel::setShowNewProjectDialog,
                onCreateProject = { name, aspect, fps ->
                    viewModel.createNewProject(name, aspect, fps)
                    navController.navigate(EditorRoute) { launchSingleTop = true }
                },
                onImportProjectClick = {
                    importProjectLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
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

        composable<EditorRoute> {
            EditorScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                isWideLayout = isWideLayout,
                onOpenColorGrade = { navController.navigate(ColorRoute) },
                onOpenExport = { navController.navigate(ExportRoute) },
                onImportVisualMedia = {
                    visualPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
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
                onUpdateTransform = { transform ->
                    uiState.selectedClip?.let { viewModel.updateClipTransform(it.id, transform) }
                },
                onUpdateVolume = { vol ->
                    uiState.selectedClip?.let { viewModel.updateClipVolume(it.id, vol) }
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
                onSetTransition = { transition ->
                    uiState.selectedClip?.let { viewModel.setClipTransition(it.id, transition) }
                },
                onToggleKeyframeAtPlayhead = {
                    uiState.selectedClip?.let { viewModel.toggleKeyframeAtPlayhead(it.id) }
                },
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
                onAddGraphicBadge = { viewModel.addGraphicBadgeClip("Lower 3rd") },
                onSplitClip = viewModel::splitSelectedClipAtPlayhead,
                onRippleDeleteClip = viewModel::rippleDeleteSelectedClip,
                onCycleSpeed = {
                    uiState.selectedClip?.let { viewModel.cycleClipSpeed(it.id) }
                },
                onToggleClipMute = {
                    uiState.selectedClip?.let { viewModel.toggleClipMute(it.id) }
                },
                onUnlinkClip = viewModel::unlinkClip,
                onDuplicateClip = viewModel::duplicateSelectedClip,
                onDeleteClip = viewModel::deleteSelectedClip,
                onFilterChange = viewModel::setMediaFilter,
                onAddAssetToTimeline = { asset -> viewModel.addAssetToTimeline(asset) },
                onDropAssetOnTimeline = viewModel::dropAssetOnTimeline,
                onAddOrUpdateTextOverlay = viewModel::addOrUpdateTextOverlay,
                onSaveProject = viewModel::saveProjectNow,
                onCreateProject = viewModel::createNewProject,
                onOpenProject = viewModel::openProject,
                onDeleteProject = viewModel::deleteProject,
                onClearToast = viewModel::clearToast
            )
        }

        composable<ColorRoute> {
            ColorScreen(
                uiState = uiState,
                previewBitmap = previewBitmap,
                scopeData = scopeData,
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
                onSelectBitDepth = viewModel::updateExportBitDepth,
                onSelectResolution = viewModel::updateExportResolution,
                onUpdateCustomResolution = viewModel::updateCustomResolution,
                onSelectFps = viewModel::updateExportFps,
                onRenderClick = viewModel::startExport,
                onCancelExport = viewModel::cancelExport,
                onDismissExportStatus = viewModel::dismissExportStatus
            )
        }
    }
}
