package com.example.ui.navigation

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.engine.VisualEffectPreset
import com.example.model.CaptionStylePreset
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransform
import com.example.model.ClipTransition
import com.example.model.EffectType
import com.example.model.MaskType
import com.example.model.MediaAsset
import com.example.model.ShapeType
import com.example.model.SocialAspectPreset
import com.example.model.TextAlignMode
import com.example.render.RenderProject
import com.example.ui.screens.EditorScreen
import com.example.viewmodel.EditorUiState
import com.example.viewmodel.GradenViewModel

private class EditorRouteActions(private val viewModel: GradenViewModel) {
    private val selectedClipId: String?
        get() = viewModel.uiState.value.selectedClip?.id

    val onDisplayFrame = viewModel::onDisplayFrame
    val lanePlayer = viewModel::lanePlayer
    val onTogglePlay = viewModel::togglePlayPause
    val onStepFrames = viewModel::stepFrames
    val onJumpStart = viewModel::jumpToStart
    val onJumpEnd = viewModel::jumpToEnd
    val onSeek: (Long) -> Unit = { ms -> viewModel.seekTo(ms) }
    val onUndo = viewModel::undo
    val onRedo = viewModel::redo
    val onToggleProxy = viewModel::toggleProxyMode
    val onToggleHdr = viewModel::toggleHdrMode
    val onToggleSnap = viewModel::toggleSnap
    val onToggleFullscreen = viewModel::toggleFullscreenPreview
    val onToggleLayoutFlip = viewModel::toggleLayoutFlip
    val onSetShowMediaSheet = viewModel::setShowMediaSheet
    val onSetShowProjectsSheet = viewModel::setShowProjectsSheet
    val onSetShowNewProjectDialog = viewModel::setShowNewProjectDialog
    val onSetShowInfoSheet = viewModel::setShowInfoSheet
    val onOpenTextDialog = viewModel::openTextDialog
    val onCloseTextDialog: () -> Unit = { viewModel.setShowTextDialog(false) }
    val onSelectClip = viewModel::selectClip
    val onToggleMultiSelectMode = viewModel::toggleMultiSelectMode
    val onToggleClipMultiSelect = viewModel::toggleClipInMultiSelect
    val onHitTestTap = viewModel::hitTestAndSelectAt
    val onLongPressClip = viewModel::openClipContextMenu
    val onDismissContextMenu = viewModel::dismissClipContextMenu
    val onDragSnapPreview = viewModel::updateDragSnapPreview
    val onClearDragSnapPreview = viewModel::clearDragSnapPreview
    val onMoveClipWithTrack = viewModel::moveClipWithVerticalTarget
    val onTrimClip = viewModel::trimClipEdges
    val onMoveClipTrack = viewModel::moveClipTrack
    val onZoomChange = viewModel::setTimelineZoom
    val onApplyGroupTransformDelta = viewModel::applyGroupTransformDelta
    val onOpenInspectorTab = viewModel::setActiveInspectorTab
    val onCloseInspectorTab = viewModel::closeInspectorTab
    val onToggleAutoKeyframe = viewModel::toggleAutoKeyframe
    val onSelectAudioSubTab = viewModel::setAudioInspectorSubTab
    val onToggleEffectsGridMode = viewModel::toggleEffectsGridMode
    val onHearClip = viewModel::hearClipAudition
    val onSetSoloAudition = viewModel::setSoloAudition
    val onToggleEffectSwitch: (EffectType) -> Unit = { type ->
        selectedClipId?.let { viewModel.toggleEffectTypeSwitch(it, type) }
    }
    val onOpenEffectDetail: (EffectType) -> Unit = { type ->
        selectedClipId?.let { viewModel.openEffectDetail(it, type) }
    }
    val onBackFromEffectDetail: () -> Unit = { viewModel.selectEffect(null) }
    val onResetEffect: (String) -> Unit = { effId ->
        selectedClipId?.let { viewModel.resetEffect(it, effId) }
    }
    val onRemoveEffect: (String) -> Unit = { effId ->
        selectedClipId?.let { viewModel.removeEffect(it, effId) }
    }
    val onApplyVisualEffectPreset: (VisualEffectPreset) -> Unit = { preset ->
        selectedClipId?.let { viewModel.applyVisualEffectPreset(it, preset) }
    }
    val onUpdateEffectIntensity: (String, Float) -> Unit = { effId, intensity ->
        selectedClipId?.let { viewModel.updateEffectIntensity(it, effId, intensity) }
    }
    val onUpdateEffectParams: (String, Float?, Float?, Float?, String?) -> Unit = { effId, p1, p2, p3, preset ->
        selectedClipId?.let { viewModel.updateEffectParams(it, effId, p1, p2, p3, preset) }
    }
    val onUpdateEffectStyle: (String, Long?, Float?) -> Unit = { effId, colorHex, angleDeg ->
        selectedClipId?.let { viewModel.updateEffectStyle(it, effId, colorHex, angleDeg) }
    }
    val onUpdateEffectRange: (String, Long, Long) -> Unit = { effId, startMs, endMs ->
        selectedClipId?.let { viewModel.updateEffectRange(it, effId, startMs, endMs) }
    }
    val onToggleEffectKeyframe: (String) -> Unit = { effId ->
        selectedClipId?.let { viewModel.toggleEffectKeyframeAtPlayhead(it, effId) }
    }
    val onPrevEffectKeyframe: (String) -> Unit = { effId ->
        selectedClipId?.let { viewModel.jumpToPrevEffectKeyframe(it, effId) }
    }
    val onNextEffectKeyframe: (String) -> Unit = { effId ->
        selectedClipId?.let { viewModel.jumpToNextEffectKeyframe(it, effId) }
    }
    val onUpdateChromaKeyColor: (Long) -> Unit = { hex ->
        selectedClipId?.let { viewModel.updateChromaKeyColor(it, hex) }
    }
    val onToggleChromaPicker = viewModel::toggleChromaColorPicker
    val onChromaColorPicked = viewModel::pickChromaColorFromPreview
    val onSelectMask = viewModel::selectMask
    val onAddMask: (MaskType) -> Unit = { type ->
        selectedClipId?.let { viewModel.addMaskToClip(it, type) }
    }
    val onUpdateMask = viewModel::updateClipMask
    val onRemoveMask: (String) -> Unit = { maskId ->
        selectedClipId?.let { viewModel.removeClipMask(it, maskId) }
    }
    val onToggleMaskKeyframe: (String) -> Unit = { maskId ->
        selectedClipId?.let { viewModel.toggleMaskKeyframeAtPlayhead(it, maskId) }
    }
    val onPrevMaskKeyframe: (String) -> Unit = { maskId ->
        selectedClipId?.let { viewModel.jumpToPrevMaskKeyframe(it, maskId) }
    }
    val onNextMaskKeyframe: (String) -> Unit = { maskId ->
        selectedClipId?.let { viewModel.jumpToNextMaskKeyframe(it, maskId) }
    }
    val onMotionTrackMask: (String) -> Unit = { maskId ->
        selectedClipId?.let { viewModel.runMotionTrackMask(it, maskId) }
    }
    val onCreateMaskLayer: (String) -> Unit = { maskId ->
        selectedClipId?.let { viewModel.createMaskLayerFromClip(it, maskId) }
    }
    val onTranscribeClipToScript = viewModel::transcribeClipToScript
    val onCutTranscriptWords = viewModel::cutTranscriptWords
    val onRestoreTranscriptWords = viewModel::restoreTranscriptWords
    val onBatchCutTranscriptFillers = viewModel::batchCutTranscriptFillers
    val onBatchCutTranscriptPauses = viewModel::batchCutTranscriptPauses
    val onExportTranscriptSrt = viewModel::exportTranscriptSrt
    val onCreateMulticamGroup = viewModel::createMulticamGroupFromAssets
    val onSyncMulticamByWaveform = viewModel::syncMulticamGroupByWaveform
    val onPunchMulticamAngleCut = viewModel::punchMulticamAngleCut
    val onSwapClipMulticamAngle = viewModel::swapClipMulticamAngle
    val onToggleMulticamAudioFollowsVideo = viewModel::toggleMulticamAudioFollowsVideo
    val onUpdateBlendMode = viewModel::updateClipBlendMode
    val onUpdateMatteMode = viewModel::updateClipMatteMode
    val onUpdateFrameInterp = viewModel::updateClipFrameInterpolation
    val onUpdateRoto = viewModel::updateClipRoto
    val onUpdateTracker = viewModel::updateClipTracker
    val onRunMotionTrack = viewModel::runClipMotionTrack
    val onAttachClipToTracker = viewModel::toggleAttachClipToTracker
    val onUpdateStabilization = viewModel::updateClipStabilization
    val onRunStabilize = viewModel::runClipStabilization
    val onUpdateVirtualCamera3D = viewModel::updateVirtualCamera3D
    val onAddAdjustmentLayerTrack = viewModel::addAdjustmentLayerTrack
    val onAnalyzeReelsReframe = viewModel::analyzeClipForReelsReframe
    val onUpdateCornerPin = viewModel::updateClipCornerPin
    val onUpdateMeshWarp = viewModel::updateClipMeshWarp
    val onAddShape = viewModel::addShapeClip
    val onUpdateShape: (ClipShapeSpec) -> Unit = { spec ->
        selectedClipId?.let { viewModel.updateClipShape(it, spec) }
    }
    val onToggleShapeKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.toggleShapeKeyframeAtPlayhead(it) }
    }
    val onPrevShapeKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.jumpToPrevShapeKeyframe(it) }
    }
    val onNextShapeKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.jumpToNextShapeKeyframe(it) }
    }
    val onRunAutoCaptionsClick: () -> Unit = { viewModel.runAutoCaptionsOnTimeline() }
    val onOpenTranscribeDialog = viewModel::openTranscribeDialog
    val onDismissTranscribeDialog = viewModel::dismissTranscribeDialog
    val onConfirmTranscribeClips: (Set<String>, String, Int) -> Unit = { clipIds, modelId, wordsPerClip ->
        viewModel.runAutoCaptionsOnTimeline(clipIds, modelId, wordsPerClip)
    }
    val onConfirmTranscribeClipsWithEngine: (Set<String>, String, Int, com.example.model.TranscriptionEngineMode, String?) -> Unit =
        { clipIds, modelId, wordsPerClip, engineMode, apiProfileId ->
            viewModel.runAutoCaptionsOnTimeline(
                selectedClipIds = clipIds,
                modelId = modelId,
                wordsPerClip = wordsPerClip,
                engineMode = engineMode,
                apiProfileId = apiProfileId
            )
        }
    val onDownloadTranscriptionModel = viewModel::downloadTranscriptionModel
    val onOpenAiTools = viewModel::openAiToolsDialog
    val onDismissAiTools = viewModel::dismissAiToolsDialog
    val onOpenCutSilence = viewModel::openCutSilenceDialog
    val onDismissCutSilence = viewModel::dismissCutSilenceDialog
    val onUpdateCutSilenceSettings = viewModel::updateCutSilenceSettings
    val onApplyCutSilence = viewModel::applyCutSilentSpace
    val onApplyAiBackgroundBlur = viewModel::applyAiBackgroundBlur
    val onPlaceholderAiTool = viewModel::triggerPlaceholderAiTool
    val onCopyEffectsClick = viewModel::copyClipEffects
    val onPasteEffectsClick = viewModel::pasteClipEffects
    val onDeleteMediaAssets = viewModel::requestDeleteMediaAssets
    val onDeleteMediaSelection = viewModel::requestDeleteMediaSelection
    val onDismissPendingMediaDelete = viewModel::dismissPendingMediaDelete
    val onConfirmPendingMediaDelete = viewModel::confirmDeletePendingMedia
    val onCreateMediaFolder: (String) -> Unit = { name -> viewModel.createMediaFolder(name, null) }
    val onCreateMediaSubfolder = viewModel::createMediaFolder
    val onDeleteMediaFolder = viewModel::deleteMediaFolder
    val onMoveMediaAssetsToFolder = viewModel::moveMediaAssetsToFolder
    val onUpdateTextStyle: (
        CaptionStylePreset?, Float?, TextAlignMode?, Boolean?, Boolean?,
        Long?, Long?, Long?, String?, String?
    ) -> Unit = { preset, textScale, align, bold, italic, textHex, bgHex, hiHex, fontName, fontPath ->
        selectedClipId?.let {
            viewModel.updateClipTextStyle(
                clipId = it,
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
    }
    val onUpdateWordTiming: (Int, String, Long?, Long?) -> Unit = { wordIdx, newWord, startMs, endMs ->
        selectedClipId?.let { viewModel.updateCaptionWordTiming(it, wordIdx, newWord, startMs, endMs) }
    }
    val onRegroupCaptionWords: (Int) -> Unit = { wordsPerClip ->
        selectedClipId?.let { viewModel.regroupCaptionClip(it, wordsPerClip) }
    }
    val onUpdateTransform: (ClipTransform) -> Unit = { transform ->
        selectedClipId?.let { viewModel.updateClipTransform(it, transform) }
    }
    val onUpdateClipTransform = viewModel::updateClipTransform
    val onToggleCropMode: () -> Unit = { viewModel.toggleCropMode() }
    val onUpdateVolume: (Float) -> Unit = { vol ->
        selectedClipId?.let { viewModel.updateClipVolume(it, vol) }
    }
    val onUpdatePan: (Float) -> Unit = { pan ->
        selectedClipId?.let { viewModel.updateClipPan(it, pan) }
    }
    val onToggleAudioKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.toggleAudioKeyframeAtPlayhead(it) }
    }
    val onPrevAudioKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.jumpToPrevAudioKeyframe(it) }
    }
    val onNextAudioKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.jumpToNextAudioKeyframe(it) }
    }
    val onUpdateFade: (Long, Long) -> Unit = { fadeIn, fadeOut ->
        selectedClipId?.let { viewModel.updateClipFade(it, fadeIn, fadeOut) }
    }
    val onUpdateEq: (Float, Float, Float) -> Unit = { low, mid, high ->
        selectedClipId?.let { viewModel.updateAudioEq(it, low, mid, high) }
    }
    val onUpdatePitch: (Float) -> Unit = { semitones ->
        selectedClipId?.let { viewModel.updateAudioPitch(it, semitones) }
    }
    val onSetTransition: (ClipTransition?, Boolean) -> Unit = { transition, isOut ->
        selectedClipId?.let { viewModel.setClipTransition(it, transition, isOut) }
    }
    val onToggleKeyframeAtPlayhead: () -> Unit = {
        selectedClipId?.let { viewModel.toggleKeyframeAtPlayhead(it) }
    }
    val onOpenEasePanel: (String) -> Unit = { clipId -> viewModel.openEasePanel(clipId) }
    val onSetKeyframeEase = viewModel::setKeyframeEaseAtPlayhead
    val onCloseEasePanel: () -> Unit = { viewModel.closeEasePanel() }
    val onPrevKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.jumpToPrevKeyframe(it) }
    }
    val onNextKeyframe: () -> Unit = {
        selectedClipId?.let { viewModel.jumpToNextKeyframe(it) }
    }
    val onResetTransform: () -> Unit = {
        viewModel.uiState.value.selectedClips.forEach { viewModel.resetClipTransform(it.id) }
    }
    val onToggleTrackLock = viewModel::toggleTrackLock
    val onToggleTrackVisible = viewModel::toggleTrackVisible
    val onToggleTrackMute = viewModel::toggleTrackMute
    val onToggleTrackArmRecord = viewModel::toggleTrackArmRecord
    val onSetTrackInputDevice = viewModel::setTrackInputDevice
    val onRefreshAudioInputs = viewModel::refreshAudioInputDevices
    val onStartAudioRecording = viewModel::startAudioRecording
    val onStopAudioRecording = viewModel::stopAudioRecording
    val onAddTrackOfCategory = viewModel::addTrackOfCategory
    val onRenameTrack = viewModel::renameTrack
    val onMoveTrackLayerUp = viewModel::moveTrackLayerUp
    val onMoveTrackLayerDown = viewModel::moveTrackLayerDown
    val onLinkTrackToMatte = viewModel::linkTrackToMatte
    val onOpenCaptionChooser: () -> Unit = { viewModel.setShowCaptionChooserDialog(true) }
    val onDismissCaptionChooser: () -> Unit = { viewModel.setShowCaptionChooserDialog(false) }
    val onMatchAudioClipClick = viewModel::requestMatchAudioClip
    val onConfirmMatchAudio = viewModel::matchAudioClipToReference
    val onDismissMatchAudio: () -> Unit = { viewModel.requestMatchAudioClip(null) }
    val onSplitClip = viewModel::splitSelectedClipAtPlayhead
    val onSplitAllClick = viewModel::splitAllTracksAtPlayhead
    val onDeleteBackwardClick = viewModel::deleteBackwardAtPlayhead
    val onDeleteForwardClick = viewModel::deleteForwardAtPlayhead
    val onRippleDeleteClip = viewModel::rippleDeleteSelectedClip
    val onRippleThroughClip = viewModel::rippleThroughClip
    val onDeleteThroughClip = viewModel::deleteThroughClip
    val onCycleSpeed: () -> Unit = {
        selectedClipId?.let { viewModel.cycleClipSpeed(it) }
    }
    val onUpdateSpeedCurve = viewModel::setClipSpeedCurve
    val onToggleClipMute: () -> Unit = {
        selectedClipId?.let { viewModel.toggleClipMute(it) }
    }
    val onUnlinkClip = viewModel::unlinkClip
    val onExtractAudioClip = viewModel::extractEmbeddedAudioForClip
    val onAudioSyncSelectedClips = viewModel::syncSelectedClipsAudio
    val onDuplicateClip = viewModel::duplicateSelectedClip
    val onDeleteClip = viewModel::deleteSelectedClip
    val onFilterChange = viewModel::setMediaFilter
    val onAddAssetToTimeline: (MediaAsset) -> Unit = { asset -> viewModel.addAssetToTimeline(asset) }
    val onDropAssetOnTimeline = viewModel::dropAssetOnTimeline
    val onAddOrUpdateTextOverlay = viewModel::addOrUpdateTextOverlay
    val onSaveProject = viewModel::saveProjectNow
    val onCreateProject: (String, SocialAspectPreset, Int) -> Unit = { name, aspect, fps ->
        viewModel.createNewProject(name, aspect, fps)
    }
    val onCreateProjectDetailed: (String, SocialAspectPreset, Int, Int, Int) -> Unit = { name, aspect, w, h, fps ->
        viewModel.createNewProject(name, aspect, fps, customWidth = w, customHeight = h)
    }
    val onOpenProject = viewModel::openProject
    val onDeleteProject = viewModel::deleteProject
    val onUpdateProxyRatio = viewModel::updateProxyRatio
    val onUpdatePreviewRatio = viewModel::updatePreviewQualityRatio
    val onClearToast = viewModel::clearToast
    val onOpenTtsDialog = viewModel::openTtsDialog
    val onDismissTtsDialog = viewModel::dismissTtsDialog
    val onRefreshTtsVoices = viewModel::refreshTtsVoices
    val onInstallTtsVoices = viewModel::openSystemTtsVoiceInstaller
    val onPreviewTtsVoice = viewModel::previewTtsVoice
    val onStopTtsPreview = viewModel::stopTtsPreview
    val onSynthesizeTts = viewModel::synthesizeTtsToTimeline
    val onOpenAutoReframe = viewModel::openAutoReframeDialog
    val onDismissAutoReframe = viewModel::dismissAutoReframeDialog
    val onApplyAutoReframe = viewModel::applyAutoReframe
    val onOpenVoiceIsolate = viewModel::openVoiceIsolateDialog
    val onDismissVoiceIsolate = viewModel::dismissVoiceIsolateDialog
    val onApplyVoiceIsolate = viewModel::applyVoiceIsolationAndDenoise
    val onDownloadOnnxBundle = viewModel::downloadOnnxBundle
    val onSelectInterpTarget = viewModel::selectInterpolationTarget
    val onSetEffectKeyframeEase = viewModel::setEffectKeyframeEaseAtPlayhead
    val onUpdateOutlineColor: (Long) -> Unit = { hex ->
        selectedClipId?.let { viewModel.updateClipTextStyle(clipId = it, outlineColorHex = hex) }
    }
    val onSyncCaptionStyleToTrack = viewModel::syncCaptionStyleToTrack
    val onOpenBatchCaptionEditor = viewModel::openBatchCaptionEditor
    val onDismissBatchCaptionEditor = viewModel::dismissBatchCaptionEditor
    val onUpdateCaptionsBatch = viewModel::updateCaptionsBatch
    val onSplitCaptionInHalf = viewModel::splitCaptionClipInHalf
    val onAddCaptionLineAfter: (String, String) -> Unit = { trackId, afterId ->
        viewModel.addCaptionLineOnTrack(trackId, afterId)
    }
    val onDeleteCaptionClip = viewModel::deleteCaptionClip
    val onUpdateParentClipId = viewModel::updateClipParentId
    val onToggleNullController = viewModel::toggleClipNullController
    val onUpdateProceduralMotion = viewModel::updateClipProceduralMotion
    val onUpdateMotionBlur = viewModel::updateClipMotionBlur
    val onBrowseLibraryFolder = viewModel::browseLinkedLibraryFolder
    val onImportLibraryEntry = viewModel::importLibraryEntryToTimeline
    val onToggleAgentMode = viewModel::setAgentMode
    val onSelectAgentSkill = viewModel::selectAgentSkill
    val onSelectAiProfile = viewModel::setActiveAiProfile
    val onAttachAgentFrame = viewModel::attachCurrentFrameScreenshot
    val onRemoveAgentAttachment = viewModel::removePendingAgentAttachment
    val onSendAgentPrompt = viewModel::sendAgentPrompt
    val onCancelAgentRun = viewModel::cancelAgentRun
    val onUndoAgentRun = viewModel::undoLastAgentRun
    val onClearAgentChat = viewModel::clearAgentChat
    val onToggleViewportMode = viewModel::toggleViewportMode
    val onAddPrimitive3D = viewModel::addPrimitive3DClip
    val onExpand3DParts = viewModel::expand3DModelParts
    val onAddCamera3D = viewModel::addCamera3DClip
    val onAddMarker: () -> Unit = { viewModel.addMarkerAtPlayhead() }
    val onOpenMarker: (String) -> Unit = { id -> viewModel.openMarkerEditor(id) }
    val onApplyInterpToAll = viewModel::applyInterpolationToAllKeyframes
    val onUpdateObject3D = viewModel::updateObject3DSpec
    val onUpdateExtrude3D = viewModel::updateExtrude3DSpec
    val onUpdateCamera3D = viewModel::updateCamera3DSpec
    val onToggleCameraKeyframe = viewModel::toggleCameraKeyframeAtPlayhead
    val onDeleteCameraKeyframe = viewModel::deleteCameraKeyframeAt
    val onPrevCameraKeyframe = viewModel::prevCameraKeyframe
    val onNextCameraKeyframe = viewModel::nextCameraKeyframe
    val onToggleActiveCameraKeyframe = viewModel::toggleActiveCameraKeyframeAtPlayhead
    val onDeleteActiveCameraKeyframe = viewModel::deleteActiveCameraKeyframe
    val onPrevActiveCameraSwitch = viewModel::prevActiveCameraSwitch
    val onNextActiveCameraSwitch = viewModel::nextActiveCameraSwitch
    val onJumpToCameraSwitchMs = viewModel::jumpToCameraSwitchMs
    val onOrbitViewport3D = viewModel::orbitViewport3D
    val onPanViewport3D = viewModel::panViewport3D
    val onDollyViewport3D = viewModel::dollyViewport3D
    val onSnapViewport3DView = viewModel::snapViewport3DView
    val onToggleViewport3DFreeLook = viewModel::toggleViewport3DFreeLook
    val onSetViewport3DGizmoMode = viewModel::setViewport3DGizmoMode
    val onSetViewport3DAxisLock = viewModel::setViewport3DAxisLock
    val onApplyViewport3DObjectDelta = viewModel::applyViewport3DObjectDelta
    val onSelectObjectIn3DViewport = viewModel::selectObjectIn3DViewport
    val onUpdateMotionPath = viewModel::updateMotionPath
    val onAddMotionPathPoint = viewModel::addMotionPathPoint
    val onRemoveMotionPathPoint = viewModel::removeMotionPathPoint
    val onClearMotionPath = viewModel::clearMotionPath
    val onApplyMotionPathTemplate = viewModel::applyMotionPathTemplate
    val onRunSplatTrack = viewModel::runGaussianSplatTracking
    val onUpdateMarker = viewModel::updateMarker
    val onDeleteMarker = viewModel::deleteMarker
    val onJumpToMarker = viewModel::jumpToMarker
    val onDismissMarkerEditor: () -> Unit = { viewModel.openMarkerEditor(null) }
}

@Composable
internal fun EditorRouteContent(
    viewModel: GradenViewModel,
    uiState: EditorUiState,
    previewBitmap: Bitmap?,
    previewBitmapPlayheadMs: Long?,
    isWideLayout: Boolean,
    renderProject: RenderProject,
    bypassGradeForClipId: String?,
    onOpenColorGrade: () -> Unit,
    onOpenMastering: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitToHome: () -> Unit,
    onImportVisualMedia: () -> Unit,
    onImportAudio: () -> Unit,
    onImportSrtClick: () -> Unit,
    onUploadCustomFontClick: () -> Unit,
    onAddLinkedAssetFolder: () -> Unit,
    onAttachAgentFile: () -> Unit,
    onImport3DModel: () -> Unit = {}
) {
    val actions = remember(viewModel) { EditorRouteActions(viewModel) }
    val mediaActions = remember(
        actions,
        onOpenColorGrade,
        onOpenMastering,
        onOpenExport,
        onOpenSettings,
        onExitToHome,
        onImportVisualMedia,
        onImportAudio,
        onAddLinkedAssetFolder
    ) {
        com.example.ui.screens.EditorMediaAndPlaybackActions(
            onDisplayFrame = actions.onDisplayFrame,
            lanePlayer = actions.lanePlayer,
            onOpenColorGrade = onOpenColorGrade,
            onOpenMastering = onOpenMastering,
            onOpenExport = onOpenExport,
            onImportVisualMedia = onImportVisualMedia,
            onImportAudio = onImportAudio,
            onTogglePlay = actions.onTogglePlay,
            onExitToHome = onExitToHome,
            onStepFrames = actions.onStepFrames,
            onJumpStart = actions.onJumpStart,
            onJumpEnd = actions.onJumpEnd,
            onSeek = actions.onSeek,
            onUndo = actions.onUndo,
            onRedo = actions.onRedo,
            onToggleProxy = actions.onToggleProxy,
            onToggleHdr = actions.onToggleHdr,
            onToggleSnap = actions.onToggleSnap,
            onToggleFullscreen = actions.onToggleFullscreen,
            onToggleLayoutFlip = actions.onToggleLayoutFlip,
            onSetShowMediaSheet = actions.onSetShowMediaSheet,
            onSetShowProjectsSheet = actions.onSetShowProjectsSheet,
            onSetShowNewProjectDialog = actions.onSetShowNewProjectDialog,
            onSetShowInfoSheet = actions.onSetShowInfoSheet,
            onOpenTextDialog = actions.onOpenTextDialog,
            onCloseTextDialog = actions.onCloseTextDialog,
            onSaveProject = actions.onSaveProject,
            onCreateProject = actions.onCreateProject,
            onCreateProjectDetailed = actions.onCreateProjectDetailed,
            onOpenProject = actions.onOpenProject,
            onDeleteProject = actions.onDeleteProject,
            onOpenSettings = onOpenSettings,
            onUpdateProxyRatio = actions.onUpdateProxyRatio,
            onUpdatePreviewRatio = actions.onUpdatePreviewRatio,
            onClearToast = actions.onClearToast,
            onFilterChange = actions.onFilterChange,
            onAddAssetToTimeline = actions.onAddAssetToTimeline,
            onDropAssetOnTimeline = actions.onDropAssetOnTimeline,
            onDeleteMediaAssets = actions.onDeleteMediaAssets,
            onDeleteMediaSelection = actions.onDeleteMediaSelection,
            onCreateMediaFolder = actions.onCreateMediaFolder,
            onCreateMediaSubfolder = actions.onCreateMediaSubfolder,
            onDeleteMediaFolder = actions.onDeleteMediaFolder,
            onMoveMediaAssetsToFolder = actions.onMoveMediaAssetsToFolder,
            onDismissPendingMediaDelete = actions.onDismissPendingMediaDelete,
            onConfirmPendingMediaDelete = actions.onConfirmPendingMediaDelete,
            onBrowseLibraryFolder = actions.onBrowseLibraryFolder,
            onImportLibraryEntry = actions.onImportLibraryEntry,
            onAddLinkedAssetFolder = onAddLinkedAssetFolder
        )
    }
    val timelineActions = remember(actions, onImportSrtClick, onUploadCustomFontClick, onImport3DModel) {
        com.example.ui.screens.EditorTimelineEditActions(
            onSelectClip = actions.onSelectClip,
            onToggleMultiSelectMode = actions.onToggleMultiSelectMode,
            onToggleClipMultiSelect = actions.onToggleClipMultiSelect,
            onHitTestTap = actions.onHitTestTap,
            onLongPressClip = actions.onLongPressClip,
            onDismissContextMenu = actions.onDismissContextMenu,
            onDragSnapPreview = actions.onDragSnapPreview,
            onClearDragSnapPreview = actions.onClearDragSnapPreview,
            onMoveClipWithTrack = actions.onMoveClipWithTrack,
            onTrimClip = actions.onTrimClip,
            onMoveClipTrack = actions.onMoveClipTrack,
            onZoomChange = actions.onZoomChange,
            onApplyGroupTransformDelta = actions.onApplyGroupTransformDelta,
            onToggleTrackLock = actions.onToggleTrackLock,
            onToggleTrackVisible = actions.onToggleTrackVisible,
            onToggleTrackMute = actions.onToggleTrackMute,
            onToggleTrackArmRecord = actions.onToggleTrackArmRecord,
            onSetTrackInputDevice = actions.onSetTrackInputDevice,
            onRefreshAudioInputs = actions.onRefreshAudioInputs,
            onStartAudioRecording = actions.onStartAudioRecording,
            onStopAudioRecording = actions.onStopAudioRecording,
            onAddTrackOfCategory = actions.onAddTrackOfCategory,
            onRenameTrack = actions.onRenameTrack,
            onMoveTrackLayerUp = actions.onMoveTrackLayerUp,
            onMoveTrackLayerDown = actions.onMoveTrackLayerDown,
            onLinkTrackToMatte = actions.onLinkTrackToMatte,
            onSplitClip = actions.onSplitClip,
            onSplitAllClick = actions.onSplitAllClick,
            onDeleteBackwardClick = actions.onDeleteBackwardClick,
            onDeleteForwardClick = actions.onDeleteForwardClick,
            onRippleDeleteClip = actions.onRippleDeleteClip,
            onRippleThroughClip = actions.onRippleThroughClip,
            onDeleteThroughClip = actions.onDeleteThroughClip,
            onDuplicateClip = actions.onDuplicateClip,
            onDeleteClip = actions.onDeleteClip,
            onUnlinkClip = actions.onUnlinkClip,
            onExtractAudioClip = actions.onExtractAudioClip,
            onAudioSyncSelectedClips = actions.onAudioSyncSelectedClips,
            onAddShape = actions.onAddShape,
            onAddOrUpdateTextOverlay = actions.onAddOrUpdateTextOverlay,
            onOpenCaptionChooser = actions.onOpenCaptionChooser,
            onDismissCaptionChooser = actions.onDismissCaptionChooser,
            onMatchAudioClipClick = actions.onMatchAudioClipClick,
            onConfirmMatchAudio = actions.onConfirmMatchAudio,
            onDismissMatchAudio = actions.onDismissMatchAudio,
            onCopyEffectsClick = actions.onCopyEffectsClick,
            onPasteEffectsClick = actions.onPasteEffectsClick,
            onImportSrtClick = onImportSrtClick,
            onUploadCustomFontClick = onUploadCustomFontClick,
            onToggleViewportMode = actions.onToggleViewportMode,
            onAddPrimitive3D = actions.onAddPrimitive3D,
            onImport3DModel = onImport3DModel,
            onExpand3DParts = actions.onExpand3DParts,
            onAddCamera3D = actions.onAddCamera3D,
            onAddMarker = actions.onAddMarker,
            onOpenMarker = actions.onOpenMarker
        )
    }
    val inspectorActions = remember(actions) {
        com.example.ui.screens.EditorInspectorAndFxActions(
            onOpenInspectorTab = actions.onOpenInspectorTab,
            onCloseInspectorTab = actions.onCloseInspectorTab,
            onToggleAutoKeyframe = actions.onToggleAutoKeyframe,
            onSelectAudioSubTab = actions.onSelectAudioSubTab,
            onToggleEffectsGridMode = actions.onToggleEffectsGridMode,
            onHearClip = actions.onHearClip,
            onSetSoloAudition = actions.onSetSoloAudition,
            onToggleEffectSwitch = actions.onToggleEffectSwitch,
            onOpenEffectDetail = actions.onOpenEffectDetail,
            onBackFromEffectDetail = actions.onBackFromEffectDetail,
            onResetEffect = actions.onResetEffect,
            onRemoveEffect = actions.onRemoveEffect,
            onApplyVisualEffectPreset = actions.onApplyVisualEffectPreset,
            onUpdateEffectIntensity = actions.onUpdateEffectIntensity,
            onUpdateEffectParams = actions.onUpdateEffectParams,
            onUpdateEffectStyle = actions.onUpdateEffectStyle,
            onUpdateEffectRange = actions.onUpdateEffectRange,
            onToggleEffectKeyframe = actions.onToggleEffectKeyframe,
            onPrevEffectKeyframe = actions.onPrevEffectKeyframe,
            onNextEffectKeyframe = actions.onNextEffectKeyframe,
            onUpdateChromaKeyColor = actions.onUpdateChromaKeyColor,
            onToggleChromaPicker = actions.onToggleChromaPicker,
            onChromaColorPicked = actions.onChromaColorPicked,
            onSelectMask = actions.onSelectMask,
            onAddMask = actions.onAddMask,
            onUpdateMask = actions.onUpdateMask,
            onRemoveMask = actions.onRemoveMask,
            onToggleMaskKeyframe = actions.onToggleMaskKeyframe,
            onPrevMaskKeyframe = actions.onPrevMaskKeyframe,
            onNextMaskKeyframe = actions.onNextMaskKeyframe,
            onMotionTrackMask = actions.onMotionTrackMask,
            onCreateMaskLayer = actions.onCreateMaskLayer,
            onTranscribeClipToScript = actions.onTranscribeClipToScript,
            onCutTranscriptWords = actions.onCutTranscriptWords,
            onRestoreTranscriptWords = actions.onRestoreTranscriptWords,
            onBatchCutTranscriptFillers = actions.onBatchCutTranscriptFillers,
            onBatchCutTranscriptPauses = actions.onBatchCutTranscriptPauses,
            onExportTranscriptSrt = actions.onExportTranscriptSrt,
            onCreateMulticamGroup = actions.onCreateMulticamGroup,
            onSyncMulticamByWaveform = actions.onSyncMulticamByWaveform,
            onPunchMulticamAngleCut = actions.onPunchMulticamAngleCut,
            onSwapClipMulticamAngle = actions.onSwapClipMulticamAngle,
            onToggleMulticamAudioFollowsVideo = actions.onToggleMulticamAudioFollowsVideo,
            onUpdateBlendMode = actions.onUpdateBlendMode,
            onUpdateMatteMode = actions.onUpdateMatteMode,
            onUpdateFrameInterp = actions.onUpdateFrameInterp,
            onUpdateRoto = actions.onUpdateRoto,
            onUpdateTracker = actions.onUpdateTracker,
            onRunMotionTrack = actions.onRunMotionTrack,
            onAttachClipToTracker = actions.onAttachClipToTracker,
            onUpdateStabilization = actions.onUpdateStabilization,
            onRunStabilize = actions.onRunStabilize,
            onUpdateVirtualCamera3D = actions.onUpdateVirtualCamera3D,
            onAddAdjustmentLayerTrack = actions.onAddAdjustmentLayerTrack,
            onAnalyzeReelsReframe = actions.onAnalyzeReelsReframe,
            onUpdateCornerPin = actions.onUpdateCornerPin,
            onUpdateMeshWarp = actions.onUpdateMeshWarp,
            onUpdateShape = actions.onUpdateShape,
            onToggleShapeKeyframe = actions.onToggleShapeKeyframe,
            onPrevShapeKeyframe = actions.onPrevShapeKeyframe,
            onNextShapeKeyframe = actions.onNextShapeKeyframe,
            onUpdateTextStyle = actions.onUpdateTextStyle,
            onUpdateWordTiming = actions.onUpdateWordTiming,
            onRegroupCaptionWords = actions.onRegroupCaptionWords,
            onUpdateTransform = actions.onUpdateTransform,
            onUpdateClipTransform = actions.onUpdateClipTransform,
            onToggleCropMode = actions.onToggleCropMode,
            onUpdateVolume = actions.onUpdateVolume,
            onUpdatePan = actions.onUpdatePan,
            onToggleAudioKeyframe = actions.onToggleAudioKeyframe,
            onPrevAudioKeyframe = actions.onPrevAudioKeyframe,
            onNextAudioKeyframe = actions.onNextAudioKeyframe,
            onUpdateFade = actions.onUpdateFade,
            onUpdateEq = actions.onUpdateEq,
            onUpdatePitch = actions.onUpdatePitch,
            onSetTransition = actions.onSetTransition,
            onToggleKeyframeAtPlayhead = actions.onToggleKeyframeAtPlayhead,
            onOpenEasePanel = actions.onOpenEasePanel,
            onSetKeyframeEase = actions.onSetKeyframeEase,
            onCloseEasePanel = actions.onCloseEasePanel,
            onPrevKeyframe = actions.onPrevKeyframe,
            onNextKeyframe = actions.onNextKeyframe,
            onResetTransform = actions.onResetTransform,
            onCycleSpeed = actions.onCycleSpeed,
            onUpdateSpeedCurve = actions.onUpdateSpeedCurve,
            onToggleClipMute = actions.onToggleClipMute,
            onSelectInterpTarget = actions.onSelectInterpTarget,
            onSetEffectKeyframeEase = actions.onSetEffectKeyframeEase,
            onUpdateOutlineColor = actions.onUpdateOutlineColor,
            onSyncCaptionStyleToTrack = actions.onSyncCaptionStyleToTrack,
            onOpenBatchCaptionEditor = actions.onOpenBatchCaptionEditor,
            onDismissBatchCaptionEditor = actions.onDismissBatchCaptionEditor,
            onUpdateCaptionsBatch = actions.onUpdateCaptionsBatch,
            onSplitCaptionInHalf = actions.onSplitCaptionInHalf,
            onAddCaptionLineAfter = actions.onAddCaptionLineAfter,
            onDeleteCaptionClip = actions.onDeleteCaptionClip,
            onUpdateParentClipId = actions.onUpdateParentClipId,
            onToggleNullController = actions.onToggleNullController,
            onUpdateProceduralMotion = actions.onUpdateProceduralMotion,
            onUpdateMotionBlur = actions.onUpdateMotionBlur,
            onApplyInterpToAll = actions.onApplyInterpToAll,
            onUpdateObject3D = actions.onUpdateObject3D,
            onUpdateExtrude3D = actions.onUpdateExtrude3D,
            onUpdateCamera3D = actions.onUpdateCamera3D,
            onToggleCameraKeyframe = actions.onToggleCameraKeyframe,
            onDeleteCameraKeyframe = actions.onDeleteCameraKeyframe,
            onPrevCameraKeyframe = actions.onPrevCameraKeyframe,
            onNextCameraKeyframe = actions.onNextCameraKeyframe,
            onToggleActiveCameraKeyframe = actions.onToggleActiveCameraKeyframe,
            onDeleteActiveCameraKeyframe = actions.onDeleteActiveCameraKeyframe,
            onPrevActiveCameraSwitch = actions.onPrevActiveCameraSwitch,
            onNextActiveCameraSwitch = actions.onNextActiveCameraSwitch,
            onJumpToCameraSwitchMs = actions.onJumpToCameraSwitchMs,
            onOrbitViewport3D = actions.onOrbitViewport3D,
            onPanViewport3D = actions.onPanViewport3D,
            onDollyViewport3D = actions.onDollyViewport3D,
            onSnapViewport3DView = actions.onSnapViewport3DView,
            onToggleViewport3DFreeLook = actions.onToggleViewport3DFreeLook,
            onSetViewport3DGizmoMode = actions.onSetViewport3DGizmoMode,
            onSetViewport3DAxisLock = actions.onSetViewport3DAxisLock,
            onApplyViewport3DObjectDelta = actions.onApplyViewport3DObjectDelta,
            onSelectObjectIn3DViewport = actions.onSelectObjectIn3DViewport,
            onUpdateMotionPath = actions.onUpdateMotionPath,
            onAddMotionPathPoint = actions.onAddMotionPathPoint,
            onRemoveMotionPathPoint = actions.onRemoveMotionPathPoint,
            onClearMotionPath = actions.onClearMotionPath,
            onApplyMotionPathTemplate = actions.onApplyMotionPathTemplate,
            onRunSplatTrack = actions.onRunSplatTrack,
            onUpdateMarker = actions.onUpdateMarker,
            onDeleteMarker = actions.onDeleteMarker,
            onJumpToMarker = actions.onJumpToMarker,
            onDismissMarkerEditor = actions.onDismissMarkerEditor
        )
    }
    val aiActions = remember(actions, onAttachAgentFile) {
        com.example.ui.screens.EditorAiAndAgentActions(
            onRunAutoCaptionsClick = actions.onRunAutoCaptionsClick,
            onOpenTranscribeDialog = actions.onOpenTranscribeDialog,
            onDismissTranscribeDialog = actions.onDismissTranscribeDialog,
            onConfirmTranscribeClips = actions.onConfirmTranscribeClips,
            onConfirmTranscribeClipsWithEngine = actions.onConfirmTranscribeClipsWithEngine,
            onDownloadTranscriptionModel = actions.onDownloadTranscriptionModel,
            onDownloadOnnxBundle = actions.onDownloadOnnxBundle,
            onOpenAiTools = actions.onOpenAiTools,
            onDismissAiTools = actions.onDismissAiTools,
            onOpenCutSilence = actions.onOpenCutSilence,
            onDismissCutSilence = actions.onDismissCutSilence,
            onUpdateCutSilenceSettings = actions.onUpdateCutSilenceSettings,
            onApplyCutSilence = actions.onApplyCutSilence,
            onApplyAiBackgroundBlur = actions.onApplyAiBackgroundBlur,
            onPlaceholderAiTool = actions.onPlaceholderAiTool,
            onOpenTtsDialog = actions.onOpenTtsDialog,
            onDismissTtsDialog = actions.onDismissTtsDialog,
            onRefreshTtsVoices = actions.onRefreshTtsVoices,
            onInstallTtsVoices = actions.onInstallTtsVoices,
            onPreviewTtsVoice = actions.onPreviewTtsVoice,
            onStopTtsPreview = actions.onStopTtsPreview,
            onSynthesizeTts = actions.onSynthesizeTts,
            onOpenAutoReframe = actions.onOpenAutoReframe,
            onDismissAutoReframe = actions.onDismissAutoReframe,
            onApplyAutoReframe = actions.onApplyAutoReframe,
            onOpenVoiceIsolate = actions.onOpenVoiceIsolate,
            onDismissVoiceIsolate = actions.onDismissVoiceIsolate,
            onApplyVoiceIsolate = actions.onApplyVoiceIsolate,
            onToggleAgentMode = actions.onToggleAgentMode,
            onSelectAgentSkill = actions.onSelectAgentSkill,
            onSelectAiProfile = actions.onSelectAiProfile,
            onAttachAgentFrame = actions.onAttachAgentFrame,
            onAttachAgentFile = onAttachAgentFile,
            onRemoveAgentAttachment = actions.onRemoveAgentAttachment,
            onSendAgentPrompt = actions.onSendAgentPrompt,
            onCancelAgentRun = actions.onCancelAgentRun,
            onUndoAgentRun = actions.onUndoAgentRun,
            onClearAgentChat = actions.onClearAgentChat
        )
    }
    EditorScreen(
        uiState = uiState,
        previewBitmap = previewBitmap,
        previewBitmapPlayheadMs = previewBitmapPlayheadMs,
        isWideLayout = isWideLayout,
        laneActiveByTrack = viewModel.laneActiveByTrack,
        renderProject = renderProject,
        bypassGradeForClipId = bypassGradeForClipId,
        mediaActions = mediaActions,
        timelineActions = timelineActions,
        inspectorActions = inspectorActions,
        aiActions = aiActions
    )
}
