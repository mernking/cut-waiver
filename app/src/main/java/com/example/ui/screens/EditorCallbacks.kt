package com.example.ui.screens

import androidx.compose.runtime.Immutable
import androidx.media3.exoplayer.ExoPlayer
import com.example.engine.OnnxModelBundle
import com.example.engine.ReframeApplyMode
import com.example.engine.ReframeAspectTarget
import com.example.engine.ReframeSmoothness
import com.example.engine.VisualEffectPreset
import com.example.model.ActiveInspectorTab
import com.example.model.AgentMentionRef
import com.example.model.AgentSkillId
import com.example.model.AudioInspectorSubTab
import com.example.model.BlendMode
import com.example.model.CaptionStylePreset
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransform
import com.example.model.ClipTransition
import com.example.model.CornerPinSpec
import com.example.model.CubicBezier
import com.example.model.CutSilenceSettings
import com.example.model.DeviceLibraryEntry
import com.example.model.EffectType
import com.example.model.FrameInterpolationMode
import com.example.model.KeyCurvePoint
import com.example.model.KeyframeEase
import com.example.model.LinkedAssetFolder
import com.example.model.MaskType
import com.example.model.MatteMode
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MeshWarpSpec
import com.example.model.MotionTrackerSpec
import com.example.model.PreviewQualityRatio
import com.example.model.ProceduralMotionSpec
import com.example.model.ReframeMode
import com.example.model.RotoRefinement
import com.example.model.ShapeType
import com.example.model.SocialAspectPreset
import com.example.model.StabilizationSpec
import com.example.model.TextAlignMode
import com.example.model.TrackCategory
import com.example.model.VirtualCamera3D

@Immutable
class EditorMediaAndPlaybackActions(
    val onDisplayFrame: (Long) -> Unit = {},
    val lanePlayer: ((String, Int) -> ExoPlayer?)? = null,
    val onOpenColorGrade: () -> Unit = {},
    val onOpenMastering: () -> Unit = {},
    val onOpenExport: () -> Unit = {},
    val onImportVisualMedia: () -> Unit = {},
    val onImportAudio: () -> Unit = {},
    val onTogglePlay: () -> Unit = {},
    val onExitToHome: () -> Unit = {},
    val onStepFrames: (Int) -> Unit = {},
    val onJumpStart: () -> Unit = {},
    val onJumpEnd: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onRedo: () -> Unit = {},
    val onToggleProxy: () -> Unit = {},
    val onToggleHdr: () -> Unit = {},
    val onToggleSnap: () -> Unit = {},
    val onToggleFullscreen: () -> Unit = {},
    val onToggleLayoutFlip: () -> Unit = {},
    val onSetShowMediaSheet: (Boolean) -> Unit = {},
    val onSetShowProjectsSheet: (Boolean) -> Unit = {},
    val onSetShowNewProjectDialog: (Boolean) -> Unit = {},
    val onSetShowInfoSheet: (Boolean) -> Unit = {},
    val onOpenTextDialog: (Boolean, String?) -> Unit = { _, _ -> },
    val onCloseTextDialog: () -> Unit = {},
    val onSaveProject: () -> Unit = {},
    val onCreateProject: (String, SocialAspectPreset, Int) -> Unit = { _, _, _ -> },
    val onCreateProjectDetailed: ((String, SocialAspectPreset, Int, Int, Int) -> Unit)? = null,
    val onOpenProject: (String) -> Unit = {},
    val onDeleteProject: (String) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onUpdateProxyRatio: (PreviewQualityRatio) -> Unit = {},
    val onUpdatePreviewRatio: (PreviewQualityRatio) -> Unit = {},
    val onClearToast: () -> Unit = {},
    val onFilterChange: (MediaFilter) -> Unit = {},
    val onAddAssetToTimeline: (MediaAsset) -> Unit = {},
    val onDropAssetOnTimeline: (MediaAsset, Int, Long) -> Unit = { _, _, _ -> },
    val onDeleteMediaAssets: (Set<String>) -> Unit = {},
    val onDeleteMediaSelection: ((Set<String>, Set<String>) -> Unit)? = null,
    val onCreateMediaFolder: (String) -> Unit = {},
    val onCreateMediaSubfolder: ((String, String?) -> Unit)? = null,
    val onDeleteMediaFolder: (String) -> Unit = {},
    val onMoveMediaAssetsToFolder: (Set<String>, String?) -> Unit = { _, _ -> },
    val onDismissPendingMediaDelete: () -> Unit = {},
    val onConfirmPendingMediaDelete: () -> Unit = {},
    val onBrowseLibraryFolder: (LinkedAssetFolder, String?, String) -> Unit = { _, _, _ -> },
    val onImportLibraryEntry: (DeviceLibraryEntry) -> Unit = {},
    val onAddLinkedAssetFolder: () -> Unit = {}
)

@Immutable
class EditorTimelineEditActions(
    val onSelectClip: (String?, Boolean) -> Unit = { _, _ -> },
    val onToggleMultiSelectMode: () -> Unit = {},
    val onToggleClipMultiSelect: (String) -> Unit = {},
    val onHitTestTap: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    val onLongPressClip: (String) -> Unit = {},
    val onDismissContextMenu: () -> Unit = {},
    val onDragSnapPreview: (String, Long) -> Unit = { _, _ -> },
    val onClearDragSnapPreview: () -> Unit = {},
    val onMoveClipWithTrack: (String, Long, Int) -> Unit = { _, _, _ -> },
    val onTrimClip: (String, Long, Long) -> Unit = { _, _, _ -> },
    val onMoveClipTrack: (String, Int) -> Unit = { _, _ -> },
    val onZoomChange: (Float) -> Unit = {},
    val onApplyGroupTransformDelta: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    val onToggleTrackLock: (String) -> Unit = {},
    val onToggleTrackVisible: (String) -> Unit = {},
    val onToggleTrackMute: (String) -> Unit = {},
    val onToggleTrackArmRecord: (String) -> Unit = {},
    val onSetTrackInputDevice: (String, Int?) -> Unit = { _, _ -> },
    val onRefreshAudioInputs: () -> Unit = {},
    val onStartAudioRecording: () -> Unit = {},
    val onStopAudioRecording: () -> Unit = {},
    val onAddTrackOfCategory: (TrackCategory) -> Unit = {},
    val onRenameTrack: (String, String) -> Unit = { _, _ -> },
    val onMoveTrackLayerUp: (String) -> Unit = {},
    val onMoveTrackLayerDown: (String) -> Unit = {},
    val onLinkTrackToMatte: (String, String?) -> Unit = { _, _ -> },
    val onSplitClip: () -> Unit = {},
    val onSplitAllClick: () -> Unit = {},
    val onDeleteBackwardClick: () -> Unit = {},
    val onDeleteForwardClick: () -> Unit = {},
    val onRippleDeleteClip: () -> Unit = {},
    val onRippleThroughClip: (String) -> Unit = {},
    val onDeleteThroughClip: (String) -> Unit = {},
    val onDuplicateClip: () -> Unit = {},
    val onDeleteClip: () -> Unit = {},
    val onUnlinkClip: (String) -> Unit = {},
    val onExtractAudioClip: (String) -> Unit = {},
    val onAudioSyncSelectedClips: () -> Unit = {},
    val onAddShape: (ShapeType) -> Unit = {},
    val onAddOrUpdateTextOverlay: (String, Long) -> Unit = { _, _ -> },
    val onOpenCaptionChooser: () -> Unit = {},
    val onDismissCaptionChooser: () -> Unit = {},
    val onMatchAudioClipClick: (String) -> Unit = {},
    val onConfirmMatchAudio: (String, String) -> Unit = { _, _ -> },
    val onDismissMatchAudio: () -> Unit = {},
    val onCopyEffectsClick: (String) -> Unit = {},
    val onPasteEffectsClick: (String) -> Unit = {},
    val onImportSrtClick: () -> Unit = {},
    val onUploadCustomFontClick: () -> Unit = {},
    val onToggleViewportMode: () -> Unit = {},
    val onAddPrimitive3D: (com.example.model.Primitive3DType) -> Unit = {},
    val onImport3DModel: () -> Unit = {},
    val onExpand3DParts: (String) -> Unit = {},
    val onAddCamera3D: () -> Unit = {},
    val onAddMarker: () -> Unit = {},
    val onOpenMarker: (String) -> Unit = {}
)

@Immutable
class EditorInspectorAndFxActions(
    val onOpenInspectorTab: (ActiveInspectorTab) -> Unit = {},
    val onCloseInspectorTab: () -> Unit = {},
    val onToggleAutoKeyframe: () -> Unit = {},
    val onSelectAudioSubTab: (AudioInspectorSubTab) -> Unit = {},
    val onToggleEffectsGridMode: () -> Unit = {},
    val onHearClip: (String) -> Unit = {},
    val onSetSoloAudition: (Boolean) -> Unit = {},
    val onToggleEffectSwitch: (EffectType) -> Unit = {},
    val onOpenEffectDetail: (EffectType) -> Unit = {},
    val onBackFromEffectDetail: () -> Unit = {},
    val onResetEffect: (String) -> Unit = {},
    val onRemoveEffect: (String) -> Unit = {},
    val onApplyVisualEffectPreset: (VisualEffectPreset) -> Unit = {},
    val onUpdateEffectIntensity: (String, Float) -> Unit = { _, _ -> },
    val onUpdateEffectParams: (String, Float?, Float?, Float?, String?) -> Unit = { _, _, _, _, _ -> },
    val onUpdateEffectStyle: (String, Long?, Float?) -> Unit = { _, _, _ -> },
    val onUpdateEffectRange: (String, Long, Long) -> Unit = { _, _, _ -> },
    val onToggleEffectKeyframe: (String) -> Unit = {},
    val onPrevEffectKeyframe: (String) -> Unit = {},
    val onNextEffectKeyframe: (String) -> Unit = {},
    val onUpdateChromaKeyColor: (Long) -> Unit = {},
    val onToggleChromaPicker: () -> Unit = {},
    val onChromaColorPicked: (Long) -> Unit = {},
    val onSelectMask: (String?) -> Unit = {},
    val onAddMask: (MaskType) -> Unit = {},
    val onUpdateMask: (String, ClipMask) -> Unit = { _, _ -> },
    val onRemoveMask: (String) -> Unit = {},
    val onToggleMaskKeyframe: (String) -> Unit = {},
    val onPrevMaskKeyframe: (String) -> Unit = {},
    val onNextMaskKeyframe: (String) -> Unit = {},
    val onMotionTrackMask: (String) -> Unit = {},
    val onCreateMaskLayer: (String) -> Unit = {},
    val onTranscribeClipToScript: (String) -> Unit = {},
    val onCutTranscriptWords: (String, Set<String>) -> Unit = { _, _ -> },
    val onRestoreTranscriptWords: (String, Set<String>) -> Unit = { _, _ -> },
    val onBatchCutTranscriptFillers: (String) -> Unit = {},
    val onBatchCutTranscriptPauses: (String, Long) -> Unit = { _, _ -> },
    val onExportTranscriptSrt: (String) -> Unit = {},
    val onCreateMulticamGroup: () -> Unit = {},
    val onSyncMulticamByWaveform: (String) -> Unit = {},
    val onPunchMulticamAngleCut: (String, Int) -> Unit = { _, _ -> },
    val onSwapClipMulticamAngle: (String, Int) -> Unit = { _, _ -> },
    val onToggleMulticamAudioFollowsVideo: (String, Boolean) -> Unit = { _, _ -> },
    val onUpdateBlendMode: (String, BlendMode) -> Unit = { _, _ -> },
    val onUpdateMatteMode: (String, MatteMode) -> Unit = { _, _ -> },
    val onUpdateFrameInterp: (String, FrameInterpolationMode) -> Unit = { _, _ -> },
    val onUpdateRoto: (String, RotoRefinement) -> Unit = { _, _ -> },
    val onUpdateTracker: (String, MotionTrackerSpec) -> Unit = { _, _ -> },
    val onRunMotionTrack: (String) -> Unit = {},
    val onAttachClipToTracker: (String, String) -> Unit = { _, _ -> },
    val onUpdateStabilization: (String, StabilizationSpec) -> Unit = { _, _ -> },
    val onRunStabilize: (String) -> Unit = {},
    val onUpdateVirtualCamera3D: (VirtualCamera3D) -> Unit = {},
    val onAddAdjustmentLayerTrack: () -> Unit = {},
    val onAnalyzeReelsReframe: (String, ReframeMode) -> Unit = { _, _ -> },
    val onUpdateCornerPin: (String, CornerPinSpec) -> Unit = { _, _ -> },
    val onUpdateMeshWarp: (String, MeshWarpSpec) -> Unit = { _, _ -> },
    val onUpdateShape: (ClipShapeSpec) -> Unit = {},
    val onToggleShapeKeyframe: () -> Unit = {},
    val onPrevShapeKeyframe: () -> Unit = {},
    val onNextShapeKeyframe: () -> Unit = {},
    val onUpdateTextStyle: (
        CaptionStylePreset?, Float?, TextAlignMode?, Boolean?, Boolean?,
        Long?, Long?, Long?, String?, String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    val onUpdateWordTiming: (wordIndex: Int, newWord: String, startMs: Long?, endMs: Long?) -> Unit = { _, _, _, _ -> },
    val onRegroupCaptionWords: (wordsPerClip: Int) -> Unit = {},
    val onUpdateTransform: (ClipTransform) -> Unit = {},
    val onUpdateClipTransform: (String, ClipTransform) -> Unit = { _, _ -> },
    val onToggleCropMode: () -> Unit = {},
    val onUpdateVolume: (Float) -> Unit = {},
    val onUpdatePan: (Float) -> Unit = {},
    val onToggleAudioKeyframe: () -> Unit = {},
    val onPrevAudioKeyframe: () -> Unit = {},
    val onNextAudioKeyframe: () -> Unit = {},
    val onUpdateFade: (Long, Long) -> Unit = { _, _ -> },
    val onUpdateEq: (Float, Float, Float) -> Unit = { _, _, _ -> },
    val onUpdatePitch: (Float) -> Unit = {},
    val onSetTransition: (ClipTransition?, Boolean) -> Unit = { _, _ -> },
    val onToggleKeyframeAtPlayhead: () -> Unit = {},
    val onOpenEasePanel: (String) -> Unit = {},
    val onSetKeyframeEase: (String, KeyframeEase, List<KeyCurvePoint>?, CubicBezier?) -> Unit = { _, _, _, _ -> },
    val onCloseEasePanel: () -> Unit = {},
    val onPrevKeyframe: () -> Unit = {},
    val onNextKeyframe: () -> Unit = {},
    val onResetTransform: () -> Unit = {},
    val onCycleSpeed: () -> Unit = {},
    val onUpdateSpeedCurve: (String, Boolean, KeyframeEase, List<KeyCurvePoint>?, CubicBezier?) -> Unit = { _, _, _, _, _ -> },
    val onToggleClipMute: () -> Unit = {},
    val onSelectInterpTarget: (String) -> Unit = {},
    val onSetEffectKeyframeEase: (String, String, KeyframeEase, List<KeyCurvePoint>?, CubicBezier?, Long?) -> Unit = { _, _, _, _, _, _ -> },
    val onUpdateOutlineColor: (Long) -> Unit = {},
    val onSyncCaptionStyleToTrack: (String) -> Unit = {},
    val onOpenBatchCaptionEditor: () -> Unit = {},
    val onDismissBatchCaptionEditor: () -> Unit = {},
    val onUpdateCaptionsBatch: (Map<String, String>) -> Unit = {},
    val onSplitCaptionInHalf: (String) -> Unit = {},
    val onAddCaptionLineAfter: (String, String) -> Unit = { _, _ -> },
    val onDeleteCaptionClip: (String) -> Unit = {},
    val onUpdateParentClipId: (String, String?) -> Unit = { _, _ -> },
    val onToggleNullController: (String, Boolean) -> Unit = { _, _ -> },
    val onUpdateProceduralMotion: (String, ProceduralMotionSpec) -> Unit = { _, _ -> },
    val onUpdateMotionBlur: (String, Float) -> Unit = { _, _ -> },
    val onApplyInterpToAll: (
        String, String, KeyframeEase, List<KeyCurvePoint>?, CubicBezier?, Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    val onUpdateObject3D: (String, com.example.model.Object3DSpec) -> Unit = { _, _ -> },
    val onUpdateExtrude3D: (String, com.example.model.Extrude3DSpec) -> Unit = { _, _ -> },
    val onUpdateCamera3D: (String, com.example.model.Camera3DSpec) -> Unit = { _, _ -> },
    val onToggleCameraKeyframe: (String) -> Unit = {},
    val onDeleteCameraKeyframe: (String, Long) -> Unit = { _, _ -> },
    val onPrevCameraKeyframe: (String) -> Unit = {},
    val onNextCameraKeyframe: (String) -> Unit = {},
    val onToggleActiveCameraKeyframe: (String, Long) -> Unit = { _, _ -> },
    val onDeleteActiveCameraKeyframe: (String) -> Unit = {},
    val onPrevActiveCameraSwitch: () -> Unit = {},
    val onNextActiveCameraSwitch: () -> Unit = {},
    val onJumpToCameraSwitchMs: (Long) -> Unit = {},
    val onOrbitViewport3D: (Float, Float) -> Unit = { _, _ -> },
    val onPanViewport3D: (Float, Float) -> Unit = { _, _ -> },
    val onDollyViewport3D: (Float) -> Unit = {},
    val onSnapViewport3DView: (com.example.model.Viewport3DViewPreset) -> Unit = {},
    val onToggleViewport3DFreeLook: () -> Unit = {},
    val onSetViewport3DGizmoMode: (com.example.model.Viewport3DGizmoMode) -> Unit = {},
    val onSetViewport3DAxisLock: (com.example.model.Viewport3DAxisLock) -> Unit = {},
    val onApplyViewport3DObjectDelta: (Float, Float) -> Unit = { _, _ -> },
    val onSelectObjectIn3DViewport: (String) -> Unit = {},
    val onUpdateMotionPath: (String, com.example.model.MotionPathSpec) -> Unit = { _, _ -> },
    val onAddMotionPathPoint: (String) -> Unit = {},
    val onRemoveMotionPathPoint: (String, String) -> Unit = { _, _ -> },
    val onClearMotionPath: (String) -> Unit = {},
    val onApplyMotionPathTemplate: (String, com.example.model.MotionPathTemplateConfig) -> Unit = { _, _ -> },
    val onRunSplatTrack: (String) -> Unit = {},
    val onUpdateMarker: (com.example.model.TimelineMarker) -> Unit = {},
    val onDeleteMarker: (String) -> Unit = {},
    val onJumpToMarker: (String) -> Unit = {},
    val onDismissMarkerEditor: () -> Unit = {}
)

@Immutable
class EditorAiAndAgentActions(
    val onRunAutoCaptionsClick: () -> Unit = {},
    val onOpenTranscribeDialog: (String?) -> Unit = {},
    val onDismissTranscribeDialog: () -> Unit = {},
    val onConfirmTranscribeClips: (Set<String>, String, Int) -> Unit = { _, _, _ -> },
    val onConfirmTranscribeClipsWithEngine: ((Set<String>, String, Int, com.example.model.TranscriptionEngineMode, String?) -> Unit)? = null,
    val onDownloadTranscriptionModel: (String) -> Unit = {},
    val onDownloadOnnxBundle: (OnnxModelBundle) -> Unit = {},
    val onOpenAiTools: (String) -> Unit = {},
    val onDismissAiTools: () -> Unit = {},
    val onOpenCutSilence: (String) -> Unit = {},
    val onDismissCutSilence: () -> Unit = {},
    val onUpdateCutSilenceSettings: (CutSilenceSettings) -> Unit = {},
    val onApplyCutSilence: () -> Unit = {},
    val onApplyAiBackgroundBlur: (String) -> Unit = {},
    val onPlaceholderAiTool: (String) -> Unit = {},
    val onOpenTtsDialog: () -> Unit = {},
    val onDismissTtsDialog: () -> Unit = {},
    val onRefreshTtsVoices: () -> Unit = {},
    val onInstallTtsVoices: () -> Unit = {},
    val onPreviewTtsVoice: (String?, String, Float, Float) -> Unit = { _, _, _, _ -> },
    val onStopTtsPreview: () -> Unit = {},
    val onSynthesizeTts: (String, String?, String, Float, Float, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    val onOpenAutoReframe: (String) -> Unit = {},
    val onDismissAutoReframe: () -> Unit = {},
    val onApplyAutoReframe: (String, ReframeAspectTarget, ReframeSmoothness, ReframeApplyMode, Boolean) -> Unit = { _, _, _, _, _ -> },
    val onOpenVoiceIsolate: (String) -> Unit = {},
    val onDismissVoiceIsolate: () -> Unit = {},
    val onApplyVoiceIsolate: (String, Boolean, Float, Float, Float, Boolean, Float, Float, Float, Boolean, Float) -> Unit = { _, _, _, _, _, _, _, _, _, _, _ -> },
    val onToggleAgentMode: (Boolean) -> Unit = {},
    val onSelectAgentSkill: (AgentSkillId?) -> Unit = {},
    val onSelectAiProfile: (String) -> Unit = {},
    val onAttachAgentFrame: () -> Unit = {},
    val onAttachAgentFile: () -> Unit = {},
    val onRemoveAgentAttachment: (String) -> Unit = {},
    val onSendAgentPrompt: (String, List<AgentMentionRef>) -> Unit = { _, _ -> },
    val onCancelAgentRun: () -> Unit = {},
    val onUndoAgentRun: () -> Unit = {},
    val onClearAgentChat: () -> Unit = {}
)
