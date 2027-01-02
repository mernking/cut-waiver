package com.example.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NoiseControlOff
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Vignette
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.DspAudioEngine
import com.example.engine.TransformMath
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.AudioInspectorSubTab
import com.example.model.AudioTransitionType
import com.example.model.CaptionStylePreset
import com.example.model.ClipEffect
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.CustomFontEntry
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private data class EffectPreset(
    val name: String,
    val p1: Float,
    val p2: Float,
    val p3: Float
)

@Composable
fun InspectorWorkspacePanel(
    clip: TimelineClip,
    playheadMs: Long,
    isPlaying: Boolean,
    activeTab: ActiveInspectorTab,
    audioSubTab: AudioInspectorSubTab,
    isGridMode: Boolean,
    selectedEffectId: String?,
    selectedMaskId: String? = null,
    uploadedFonts: List<CustomFontEntry> = emptyList(),
    isProcessingAiTask: Boolean = false,
    autoKeyframeEnabled: Boolean,
    isSoloAudition: Boolean,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleAutoKeyframe: () -> Unit,
    onSelectTab: (ActiveInspectorTab) -> Unit,
    onSelectAudioSubTab: (AudioInspectorSubTab) -> Unit,
    onToggleGridMode: () -> Unit,
    onHearClip: () -> Unit,
    onSetSoloAudition: (Boolean) -> Unit,
    onToggleEffectSwitch: (EffectType) -> Unit,
    onOpenEffectDetail: (EffectType) -> Unit,
    onBackFromEffectDetail: () -> Unit,
    onResetEffect: (String) -> Unit,
    onRemoveEffect: (String) -> Unit,
    onApplyVisualEffectPreset: (com.example.engine.VisualEffectPreset) -> Unit = {},
    onUpdateEffectIntensity: (String, Float) -> Unit,
    onUpdateEffectParams: (String, Float?, Float?, Float?, String?) -> Unit,
    onUpdateEffectStyle: (String, Long?, Float?) -> Unit = { _, _, _ -> },
    onUpdateEffectRange: (String, Long, Long) -> Unit,
    onToggleEffectKeyframe: (String) -> Unit,
    onPrevEffectKeyframe: (String) -> Unit,
    onNextEffectKeyframe: (String) -> Unit,
    onUpdateChromaKeyColor: (Long) -> Unit = {},
    isPickingChromaColor: Boolean = false,
    onToggleChromaPicker: () -> Unit = {},
    onSelectMask: (String?) -> Unit = {},
    onAddMask: (MaskType) -> Unit = {},
    onUpdateMask: (ClipMask) -> Unit = {},
    onRemoveMask: (String) -> Unit = {},
    onToggleMaskKeyframe: (String) -> Unit = {},
    onPrevMaskKeyframe: (String) -> Unit = {},
    onNextMaskKeyframe: (String) -> Unit = {},
    onMotionTrackMask: (String) -> Unit = {},
    onCreateMaskLayer: (String) -> Unit = {},
    onUpdateShape: (ClipShapeSpec) -> Unit = {},
    onToggleShapeKeyframe: () -> Unit = {},
    onPrevShapeKeyframe: () -> Unit = {},
    onNextShapeKeyframe: () -> Unit = {},
    onEditTextCopy: () -> Unit = {},
    onImportSrtClick: () -> Unit = {},
    onAutoCaptionClick: () -> Unit = {},
    onUploadCustomFontClick: () -> Unit = {},
    onUpdateTextStyle: (
        CaptionStylePreset?, Float?, TextAlignMode?, Boolean?, Boolean?,
        Long?, Long?, Long?, String?, String?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateWordTiming: (wordIndex: Int, newWord: String, startMs: Long?, endMs: Long?) -> Unit = { _, _, _, _ -> },
    onRegroupCaptionWords: (wordsPerClip: Int) -> Unit = {},
    onUpdateTransform: (ClipTransform) -> Unit,
    onResetTransform: () -> Unit,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdatePan: (Float) -> Unit = {},
    onToggleAudioKeyframe: () -> Unit = {},
    onPrevAudioKeyframe: () -> Unit = {},
    onNextAudioKeyframe: () -> Unit = {},
    onToggleClipMute: () -> Unit,
    onUpdateFade: (Long, Long) -> Unit,
    onUpdateEq: (Float, Float, Float) -> Unit,
    onUpdatePitch: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onUpdateSpeedCurve: (Boolean, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _, _ -> },
    onSetKeyframeEase: (com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _ -> },
    selectedInterpTargetId: String = "__GENERAL__",
    onSelectInterpTarget: (String) -> Unit = {},
    onSetEffectKeyframeEase: (
        effectId: String,
        ease: com.example.model.KeyframeEase,
        curvePoints: List<com.example.model.KeyCurvePoint>?,
        bezier: com.example.model.CubicBezier?,
        explicitStartOffsetMs: Long?
    ) -> Unit = { _, _, _, _, _ -> },
    onUpdateOutlineColor: (Long) -> Unit = {},
    onSyncStyleToTrack: () -> Unit = {},
    onOpenBatchCaptionEditor: () -> Unit = {},
    onSetTransition: (ClipTransition?, Boolean) -> Unit,
    isCropMode: Boolean = false,
    onToggleCropMode: () -> Unit = {},
    allClips: List<TimelineClip> = emptyList(),
    availableAssets: List<com.example.model.MediaAsset> = emptyList(),
    transcripts: List<com.example.model.TranscriptDocument> = emptyList(),
    multicamGroups: List<com.example.model.MulticamGroup> = emptyList(),
    virtualCamera3D: com.example.model.VirtualCamera3D = com.example.model.VirtualCamera3D(),
    onTranscribeClipToScript: (String) -> Unit = {},
    onCutTranscriptWords: (String, Set<String>) -> Unit = { _, _ -> },
    onRestoreTranscriptWords: (String, Set<String>) -> Unit = { _, _ -> },
    onBatchCutTranscriptFillers: (String) -> Unit = {},
    onBatchCutTranscriptPauses: (String, Long) -> Unit = { _, _ -> },
    onExportTranscriptSrt: (String) -> Unit = {},
    onCreateMulticamGroup: () -> Unit = {},
    onSyncMulticamByWaveform: (String) -> Unit = {},
    onPunchMulticamAngleCut: (String, Int) -> Unit = { _, _ -> },
    onSwapClipMulticamAngle: (String, Int) -> Unit = { _, _ -> },
    onToggleMulticamAudioFollowsVideo: (String, Boolean) -> Unit = { _, _ -> },
    onUpdateBlendMode: (com.example.model.BlendMode) -> Unit = {},
    onUpdateMatteMode: (com.example.model.MatteMode) -> Unit = {},
    onUpdateFrameInterp: (com.example.model.FrameInterpolationMode) -> Unit = {},
    onUpdateRoto: (com.example.model.RotoRefinement) -> Unit = {},
    onUpdateTracker: (com.example.model.MotionTrackerSpec) -> Unit = {},
    onRunMotionTrack: () -> Unit = {},
    onAttachClipToTracker: (String) -> Unit = {},
    onUpdateStabilization: (com.example.model.StabilizationSpec) -> Unit = {},
    onRunStabilize: () -> Unit = {},
    onUpdateVirtualCamera3D: (com.example.model.VirtualCamera3D) -> Unit = {},
    onAddAdjustmentLayerTrack: () -> Unit = {},
    onAnalyzeReelsReframe: (com.example.model.ReframeMode) -> Unit = {},
    onUpdateCornerPin: (com.example.model.CornerPinSpec) -> Unit = {},
    onUpdateMeshWarp: (com.example.model.MeshWarpSpec) -> Unit = {},
    onUpdateParentClipId: (String?) -> Unit = {},
    onToggleNullController: (Boolean) -> Unit = {},
    onUpdateProceduralMotion: (com.example.model.ProceduralMotionSpec) -> Unit = {},
    onUpdateMotionBlur: (Float) -> Unit = {},
    viewportMode: com.example.model.ViewportMode = com.example.model.ViewportMode.MODE_2D,
    onApplyInterpToAll: (String, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?, Boolean) -> Unit = { _, _, _, _, _ -> },
    onUpdateObject3D: (com.example.model.Object3DSpec) -> Unit = {},
    onUpdateExtrude3D: (com.example.model.Extrude3DSpec) -> Unit = {},
    onExpand3DParts: () -> Unit = {},
    onImport3DModel: () -> Unit = {},
    onUpdateCamera3D: (com.example.model.Camera3DSpec) -> Unit = {},
    onToggleCameraKeyframe: () -> Unit = {},
    onDeleteCameraKeyframe: (Long) -> Unit = {},
    onPrevCameraKeyframe: () -> Unit = {},
    onNextCameraKeyframe: () -> Unit = {},
    markers: List<com.example.model.TimelineMarker> = emptyList(),
    activeCameraKeyframes: List<com.example.model.ActiveCameraKeyframe> = emptyList(),
    onToggleActiveCameraKeyframe: (Long) -> Unit = {},
    onDeleteActiveCameraKeyframe: (String) -> Unit = {},
    onPrevActiveCameraSwitch: () -> Unit = {},
    onNextActiveCameraSwitch: () -> Unit = {},
    onJumpToCameraSwitchMs: (Long) -> Unit = {},
    onUpdateMotionPath: (com.example.model.MotionPathSpec) -> Unit = {},
    onAddMotionPathPoint: () -> Unit = {},
    onRemoveMotionPathPoint: (String) -> Unit = {},
    onClearMotionPath: () -> Unit = {},
    onApplyMotionPathTemplate: (com.example.model.MotionPathTemplateConfig) -> Unit = {},
    onRunSplatTrack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val isAudio = clip.type == MediaType.AUDIO
    val showAudioWorkspace = isAudio || activeTab == ActiveInspectorTab.AUDIO_MIX
    val selectedEffect = clip.effects.firstOrNull { it.id == selectedEffectId }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Top Inspector Header Bar (Done / Timeline + Clip badge + Hear clip if audio)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.accent)
                        .clickable(onClick = onClose)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("inspector_done_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Timeline",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Timeline",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }

                Text(
                    text = clip.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val showAutoInHeader = !showAudioWorkspace && (
                    activeTab == ActiveInspectorTab.EFFECTS ||
                        activeTab == ActiveInspectorTab.TRANSFORM ||
                        activeTab == ActiveInspectorTab.KEYFRAMES
                    ) || (showAudioWorkspace && audioSubTab == AudioInspectorSubTab.EFFECTS)
                if (showAutoInHeader) {
                    AutoKeyframeToggleButton(
                        enabled = autoKeyframeEnabled,
                        accentColor = if (isAudio) colors.audioGreen else colors.accent,
                        onClick = onToggleAutoKeyframe,
                        testTag = "inspector_header_auto_keyframe"
                    )
                }
                if (isAudio) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.panel)
                            .border(0.8.dp, colors.audioGreen, RoundedCornerShape(16.dp))
                            .clickable(onClick = onHearClip)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("inspector_hear_clip_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Hear clip",
                            tint = colors.audioGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isPlaying) "Pause" else "Hear clip",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.audioGreen
                        )
                    }
                }
            }
        }

        // Sub-mode switcher row
        if (showAudioWorkspace) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SegmentedPill(
                    label = "This sound alone",
                    selected = isSoloAudition,
                    accentColor = colors.audioGreen,
                    onClick = { onSetSoloAudition(true) },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_solo_on"
                )
                SegmentedPill(
                    label = "With background sounds",
                    selected = !isSoloAudition,
                    accentColor = colors.audioGreen,
                    onClick = { onSetSoloAudition(false) },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_solo_off"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                AudioInspectorSubTab.entries.forEach { tab ->
                    val label = when (tab) {
                        AudioInspectorSubTab.MIX -> "Mix"
                        AudioInspectorSubTab.EQUALISER -> "EQ"
                        AudioInspectorSubTab.PITCH -> "Pitch"
                        AudioInspectorSubTab.EFFECTS -> "FX"
                    }
                    SegmentedPill(
                        label = label,
                        selected = activeTab != ActiveInspectorTab.TRANSITION && activeTab != ActiveInspectorTab.INTERPOLATION && audioSubTab == tab,
                        accentColor = colors.audioGreen,
                        onClick = {
                            if (activeTab == ActiveInspectorTab.TRANSITION || activeTab == ActiveInspectorTab.INTERPOLATION) {
                                onSelectTab(ActiveInspectorTab.AUDIO_MIX)
                            }
                            onSelectAudioSubTab(tab)
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "audio_subtab_${tab.name.lowercase()}"
                    )
                }
                SegmentedPill(
                    label = "Interp",
                    selected = activeTab == ActiveInspectorTab.INTERPOLATION,
                    accentColor = colors.accent,
                    onClick = {
                        if (activeTab != ActiveInspectorTab.INTERPOLATION) {
                            onSelectTab(ActiveInspectorTab.INTERPOLATION)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_subtab_interp"
                )
                SegmentedPill(
                    label = "Trans",
                    selected = activeTab == ActiveInspectorTab.TRANSITION,
                    accentColor = colors.accent,
                    onClick = {
                        if (activeTab != ActiveInspectorTab.TRANSITION) {
                            onSelectTab(ActiveInspectorTab.TRANSITION)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "audio_subtab_transition"
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val visualTabs = buildList {
                    if (clip.type == MediaType.OBJECT_3D) add(ActiveInspectorTab.OBJECT_3D to "3D")
                    if (clip.type == MediaType.CAMERA_3D) add(ActiveInspectorTab.CAMERA to "Camera")
                    if (clip.shapeSpec != null) add(ActiveInspectorTab.SHAPE to "Shape")
                    if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION) add(ActiveInspectorTab.TEXT_STYLE to "Style")
                    add(ActiveInspectorTab.EFFECTS to "FX")
                    add(ActiveInspectorTab.MASKS to "Masks")
                    add(ActiveInspectorTab.TRACKING to "Track")
                    add(ActiveInspectorTab.WARP to "Warp")
                    add(ActiveInspectorTab.PATH to "Path")
                    add(ActiveInspectorTab.SCRIPT to "Script")
                    add(ActiveInspectorTab.MULTICAM to "Multi")
                    add(ActiveInspectorTab.TRANSFORM to "Xform")
                    add(ActiveInspectorTab.INTERPOLATION to "Interp")
                    add(ActiveInspectorTab.TRANSITION to "Trans")
                }
                visualTabs.forEach { (tab, label) ->
                    SegmentedPill(
                        label = label,
                        selected = activeTab == tab,
                        accentColor = colors.accent,
                        onClick = { onSelectTab(tab) },
                        testTag = "visual_tab_${tab.name.lowercase()}"
                    )
                }
            }
        }

        // Always-available Clip Playhead Scrubber & Range Bar (since timeline is hidden while editing)
        val rangeTargetEffect = selectedEffect
            ?: if ((!showAudioWorkspace && activeTab == ActiveInspectorTab.EFFECTS) ||
                (showAudioWorkspace && audioSubTab == AudioInspectorSubTab.EFFECTS)
            ) {
                clip.effects.firstOrNull { it.enabled } ?: clip.effects.firstOrNull()
            } else null

        ClipPreviewRangeScrubberBar(
            clip = clip,
            playheadMs = playheadMs,
            isPlaying = isPlaying,
            accentColor = if (showAudioWorkspace) colors.audioGreen else colors.accent,
            activeRangeEffect = rangeTargetEffect,
            onTogglePlay = if (isAudio) onHearClip else onTogglePlay,
            onSeek = onSeek,
            onUpdateEffectRange = { effId, s, e -> onUpdateEffectRange(effId, s, e) }
        )

        // Main Settings Workspace Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (showAudioWorkspace) {
                if (activeTab == ActiveInspectorTab.INTERPOLATION) {
                    InterpolationInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        selectedTargetId = selectedInterpTargetId,
                        selectedEffectId = selectedEffectId,
                        accentColor = colors.audioGreen,
                        onSelectTarget = onSelectInterpTarget,
                        onSeek = onSeek,
                        onSetGeneralEase = onSetKeyframeEase,
                        onSetEffectEase = onSetEffectKeyframeEase,
                        onApplyToAll = onApplyInterpToAll
                    )
                } else if (activeTab == ActiveInspectorTab.TRANSITION) {
                    GLTransitionInspectorPane(
                        clip = clip,
                        isGridMode = isGridMode,
                        onToggleGridMode = onToggleGridMode,
                        onSetTransition = onSetTransition
                    )
                } else when (audioSubTab) {
                    AudioInspectorSubTab.MIX -> AudioMixPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        onUpdateVolume = onUpdateVolume,
                        onUpdatePan = onUpdatePan,
                        onToggleAudioKeyframe = onToggleAudioKeyframe,
                        onPrevAudioKeyframe = onPrevAudioKeyframe,
                        onNextAudioKeyframe = onNextAudioKeyframe,
                        onToggleMute = onToggleClipMute,
                        onUpdateFade = onUpdateFade,
                        onCycleSpeed = onCycleSpeed,
                        onUpdateSpeedCurve = onUpdateSpeedCurve
                    )
                    AudioInspectorSubTab.EQUALISER -> AudioEqualiserPane(
                        clip = clip,
                        onUpdateEq = onUpdateEq
                    )
                    AudioInspectorSubTab.PITCH -> AudioPitchPane(
                        clip = clip,
                        onUpdatePitch = onUpdatePitch,
                        onCycleSpeed = onCycleSpeed,
                        onUpdateSpeedCurve = onUpdateSpeedCurve
                    )
                    AudioInspectorSubTab.EFFECTS -> {
                        if (selectedEffect != null) {
                            EffectDetailPane(
                                clip = clip,
                                effect = selectedEffect,
                                playheadMs = playheadMs,
                                autoKeyframeEnabled = autoKeyframeEnabled,
                                accentColor = colors.audioGreen,
                                onToggleAutoKeyframe = onToggleAutoKeyframe,
                                onBack = onBackFromEffectDetail,
                                onReset = { onResetEffect(selectedEffect.id) },
                                onToggleEnabled = { onToggleEffectSwitch(selectedEffect.type) },
                                onRemove = { onRemoveEffect(selectedEffect.id) },
                                onUpdateIntensity = { onUpdateEffectIntensity(selectedEffect.id, it) },
                                onUpdateParams = { p1, p2, p3, preset ->
                                    onUpdateEffectParams(selectedEffect.id, p1, p2, p3, preset)
                                },
                                onUpdateRange = { s, e -> onUpdateEffectRange(selectedEffect.id, s, e) },
                                onToggleKeyframe = { onToggleEffectKeyframe(selectedEffect.id) },
                                onPrevKeyframe = { onPrevEffectKeyframe(selectedEffect.id) },
                                onNextKeyframe = { onNextEffectKeyframe(selectedEffect.id) }
                            )
                        } else {
                            EffectsCatalogPane(
                                clip = clip,
                                isAudio = true,
                                isGridMode = isGridMode,
                                accentColor = colors.audioGreen,
                                onToggleViewMode = onToggleGridMode,
                                onToggleSwitch = onToggleEffectSwitch,
                                onOpenDetail = onOpenEffectDetail
                            )
                        }
                    }
                }
            } else {
                when (activeTab) {
                    ActiveInspectorTab.MASKS -> MaskInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        selectedMaskId = selectedMaskId,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        isProcessingAiTask = isProcessingAiTask,
                        onSelectMask = onSelectMask,
                        onAddMask = onAddMask,
                        onUpdateMask = onUpdateMask,
                        onRemoveMask = onRemoveMask,
                        onToggleMaskKeyframe = onToggleMaskKeyframe,
                        onPrevMaskKeyframe = onPrevMaskKeyframe,
                        onNextMaskKeyframe = onNextMaskKeyframe,
                        onMotionTrackMask = onMotionTrackMask,
                        onCreateMaskLayer = onCreateMaskLayer
                    )
                    ActiveInspectorTab.SHAPE -> ShapeInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        onUpdateShape = onUpdateShape,
                        onToggleShapeKeyframe = onToggleShapeKeyframe,
                        onPrevShapeKeyframe = onPrevShapeKeyframe,
                        onNextShapeKeyframe = onNextShapeKeyframe
                    )
                    ActiveInspectorTab.TEXT_STYLE -> TextStyleInspectorPane(
                        clip = clip,
                        uploadedFonts = uploadedFonts,
                        isProcessingAiTask = isProcessingAiTask,
                        onEditTextClick = onEditTextCopy,
                        onImportSrtClick = onImportSrtClick,
                        onRunAutoCaptionsClick = onAutoCaptionClick,
                        onUploadCustomFontClick = onUploadCustomFontClick,
                        onUpdateTextStyle = onUpdateTextStyle,
                        onUpdateWordTiming = onUpdateWordTiming,
                        onRegroupCaptionWords = onRegroupCaptionWords,
                        onUpdateOutlineColor = onUpdateOutlineColor,
                        onSyncStyleToTrack = onSyncStyleToTrack,
                        onOpenBatchCaptionEditor = onOpenBatchCaptionEditor
                    )
                    ActiveInspectorTab.TRANSFORM -> TransformInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        isCropMode = isCropMode,
                        onToggleCropMode = onToggleCropMode,
                        onToggleAutoKeyframe = onToggleAutoKeyframe,
                        onUpdateTransform = onUpdateTransform,
                        onToggleKeyframe = onToggleKeyframeAtPlayhead,
                        onPrevKeyframe = onPrevKeyframe,
                        onNextKeyframe = onNextKeyframe,
                        onResetTransform = onResetTransform,
                        onCycleSpeed = onCycleSpeed,
                        onUpdateSpeedCurve = onUpdateSpeedCurve,
                        viewportMode = viewportMode,
                        onUpdateExtrude3D = onUpdateExtrude3D
                    )
                    ActiveInspectorTab.KEYFRAMES -> KeyframeInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        autoKeyframeEnabled = autoKeyframeEnabled,
                        onToggleAutoKeyframe = onToggleAutoKeyframe,
                        onToggleKeyframe = onToggleKeyframeAtPlayhead,
                        onPrevKeyframe = onPrevKeyframe,
                        onNextKeyframe = onNextKeyframe,
                        onUpdateTransform = onUpdateTransform,
                        onResetTransform = onResetTransform,
                        onSetKeyframeEase = onSetKeyframeEase,
                        onCycleSpeed = onCycleSpeed,
                        onUpdateSpeedCurve = onUpdateSpeedCurve
                    )
                    ActiveInspectorTab.OBJECT_3D -> Object3DInspectorPane(
                        clip = clip,
                        onUpdateSpec = onUpdateObject3D,
                        onExpandParts = onExpand3DParts,
                        onImportModel = onImport3DModel
                    )
                    ActiveInspectorTab.CAMERA -> Camera3DInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        allClips = allClips,
                        markers = markers,
                        activeCameraKeyframes = activeCameraKeyframes,
                        onUpdateCamera = onUpdateCamera3D,
                        onToggleKeyframe = onToggleCameraKeyframe,
                        onDeleteKeyframe = onDeleteCameraKeyframe,
                        onPrevKeyframe = onPrevCameraKeyframe,
                        onNextKeyframe = onNextCameraKeyframe,
                        onToggleActiveCameraKeyframe = onToggleActiveCameraKeyframe,
                        onDeleteActiveCameraKeyframe = onDeleteActiveCameraKeyframe,
                        onPrevActiveCameraSwitch = onPrevActiveCameraSwitch,
                        onNextActiveCameraSwitch = onNextActiveCameraSwitch,
                        onJumpToCameraSwitchMs = onJumpToCameraSwitchMs
                    )
                    ActiveInspectorTab.PATH -> MotionPathInspectorPane(
                        clip = clip,
                        viewportMode = viewportMode,
                        onUpdatePath = onUpdateMotionPath,
                        onAddPoint = onAddMotionPathPoint,
                        onRemovePoint = onRemoveMotionPathPoint,
                        onClearPath = onClearMotionPath,
                        onApplyTemplate = onApplyMotionPathTemplate
                    )
                    ActiveInspectorTab.INTERPOLATION -> InterpolationInspectorPane(
                        clip = clip,
                        playheadMs = playheadMs,
                        selectedTargetId = selectedInterpTargetId,
                        selectedEffectId = selectedEffectId,
                        accentColor = colors.accent,
                        onSelectTarget = onSelectInterpTarget,
                        onSeek = onSeek,
                        onSetGeneralEase = onSetKeyframeEase,
                        onSetEffectEase = onSetEffectKeyframeEase,
                        onApplyToAll = onApplyInterpToAll
                    )
                    ActiveInspectorTab.TRANSITION -> GLTransitionInspectorPane(
                        clip = clip,
                        isGridMode = isGridMode,
                        onToggleGridMode = onToggleGridMode,
                        onSetTransition = onSetTransition
                    )
                    ActiveInspectorTab.SCRIPT -> TextBasedEditingPanel(
                        clip = clip,
                        document = transcripts.firstOrNull { it.sourceClipId == clip.id },
                        playheadMs = playheadMs,
                        isProcessingAiTask = isProcessingAiTask,
                        onTranscribeOffline = { onTranscribeClipToScript(clip.id) },
                        onSeek = onSeek,
                        onCutWords = { ids -> onCutTranscriptWords(clip.id, ids) },
                        onRestoreWords = { ids -> onRestoreTranscriptWords(clip.id, ids) },
                        onBatchCutFillers = { onBatchCutTranscriptFillers(clip.id) },
                        onBatchCutPauses = { ms -> onBatchCutTranscriptPauses(clip.id, ms) },
                        onExportSrt = { onExportTranscriptSrt(clip.id) }
                    )
                    ActiveInspectorTab.MULTICAM -> MulticamPodcastPanel(
                        selectedClip = clip,
                        multicamGroups = multicamGroups,
                        availableAssets = availableAssets,
                        isPlaying = isPlaying,
                        onCreateGroupFromVideoAssets = onCreateMulticamGroup,
                        onSyncByWaveform = onSyncMulticamByWaveform,
                        onPunchAngleCut = onPunchMulticamAngleCut,
                        onSwapClipAngle = onSwapClipMulticamAngle,
                        onToggleAudioFollowsVideo = onToggleMulticamAudioFollowsVideo
                    )
                    ActiveInspectorTab.TRACKING -> ProTrackingAndCompositingPanel(
                        clip = clip,
                        allClips = allClips,
                        virtualCamera3D = virtualCamera3D,
                        isProcessingAiTask = isProcessingAiTask,
                        onUpdateBlendMode = onUpdateBlendMode,
                        onUpdateMatteMode = onUpdateMatteMode,
                        onUpdateFrameInterp = onUpdateFrameInterp,
                        onUpdateRoto = onUpdateRoto,
                        onUpdateTracker = onUpdateTracker,
                        onRunMotionTrack = onRunMotionTrack,
                        onAttachClipToTracker = onAttachClipToTracker,
                        onUpdateStabilization = onUpdateStabilization,
                        onRunStabilize = onRunStabilize,
                        onUpdateTransform3D = onUpdateTransform,
                        onUpdateVirtualCamera3D = onUpdateVirtualCamera3D,
                        onAddAdjustmentLayerTrack = onAddAdjustmentLayerTrack,
                        onAnalyzeReelsReframe = onAnalyzeReelsReframe,
                        onUpdateParentClipId = onUpdateParentClipId,
                        onToggleNullController = onToggleNullController,
                        onUpdateProceduralMotion = onUpdateProceduralMotion,
                        onUpdateMotionBlur = onUpdateMotionBlur,
                        viewportMode = viewportMode,
                        onRunSplatTrack = onRunSplatTrack
                    )
                    ActiveInspectorTab.WARP -> WarpAndCornerPinPanel(
                        clip = clip,
                        onUpdateCornerPin = onUpdateCornerPin,
                        onUpdateMeshWarp = onUpdateMeshWarp
                    )
                    else -> {
                        if (selectedEffect != null) {
                            EffectDetailPane(
                                clip = clip,
                                effect = selectedEffect,
                                playheadMs = playheadMs,
                                autoKeyframeEnabled = autoKeyframeEnabled,
                                accentColor = colors.accent,
                                onToggleAutoKeyframe = onToggleAutoKeyframe,
                                onBack = onBackFromEffectDetail,
                                onReset = { onResetEffect(selectedEffect.id) },
                                onToggleEnabled = { onToggleEffectSwitch(selectedEffect.type) },
                                onRemove = { onRemoveEffect(selectedEffect.id) },
                                onUpdateIntensity = { onUpdateEffectIntensity(selectedEffect.id, it) },
                                onUpdateParams = { p1, p2, p3, preset ->
                                    onUpdateEffectParams(selectedEffect.id, p1, p2, p3, preset)
                                },
                                onUpdateStyle = { colorHex, angleDeg ->
                                    onUpdateEffectStyle(selectedEffect.id, colorHex, angleDeg)
                                },
                                onUpdateRange = { s, e -> onUpdateEffectRange(selectedEffect.id, s, e) },
                                onToggleKeyframe = { onToggleEffectKeyframe(selectedEffect.id) },
                                onPrevKeyframe = { onPrevEffectKeyframe(selectedEffect.id) },
                                onNextKeyframe = { onNextEffectKeyframe(selectedEffect.id) },
                                onUpdateChromaKeyColor = onUpdateChromaKeyColor,
                                isPickingChromaColor = isPickingChromaColor,
                                onToggleChromaPicker = onToggleChromaPicker
                            )
                        } else {
                            EffectsCatalogPane(
                                clip = clip,
                                isAudio = false,
                                isGridMode = isGridMode,
                                accentColor = colors.accent,
                                onToggleViewMode = onToggleGridMode,
                                onToggleSwitch = onToggleEffectSwitch,
                                onOpenDetail = onOpenEffectDetail,
                                onApplyPreset = onApplyVisualEffectPreset
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InterpolationInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    selectedTargetId: String,
    selectedEffectId: String?,
    accentColor: Color,
    onSelectTarget: (String) -> Unit,
    onSeek: (Long) -> Unit,
    onSetGeneralEase: (
        com.example.model.KeyframeEase,
        List<com.example.model.KeyCurvePoint>?,
        com.example.model.CubicBezier?
    ) -> Unit,
    onSetEffectEase: (
        effectId: String,
        ease: com.example.model.KeyframeEase,
        curvePoints: List<com.example.model.KeyCurvePoint>?,
        bezier: com.example.model.CubicBezier?,
        explicitStartOffsetMs: Long?
    ) -> Unit,
    onApplyToAll: (
        targetId: String,
        ease: com.example.model.KeyframeEase,
        curvePoints: List<com.example.model.KeyCurvePoint>?,
        bezier: com.example.model.CubicBezier?,
        applyWholeClip: Boolean
    ) -> Unit = { _, _, _, _, _ -> }
) {
    val colors = LocalGradenColors.current
    val keyframedEffects = remember(clip.effects) {
        clip.effects.filter { it.keyframes.isNotEmpty() }
    }

    val effectiveTargetId = remember(selectedTargetId, selectedEffectId, keyframedEffects) {
        when {
            selectedTargetId == "__GENERAL__" -> "__GENERAL__"
            keyframedEffects.any { it.id == selectedTargetId } -> selectedTargetId
            selectedEffectId != null && keyframedEffects.any { it.id == selectedEffectId } -> selectedEffectId
            else -> "__GENERAL__"
        }
    }
    val activeEffect = remember(effectiveTargetId, keyframedEffects) {
        if (effectiveTargetId == "__GENERAL__") null
        else keyframedEffects.firstOrNull { it.id == effectiveTargetId }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.panel)
                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Keyframe Interpolation Target",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary
            )
            Text(
                text = "Effect curves stay strictly isolated from general transform easing.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SegmentedPill(
                    label = "General (${clip.keyframes.size})",
                    selected = effectiveTargetId == "__GENERAL__",
                    accentColor = accentColor,
                    onClick = { onSelectTarget("__GENERAL__") },
                    testTag = "interp_target_general"
                )
                keyframedEffects.forEach { eff ->
                    SegmentedPill(
                        label = "${eff.type.displayName} (${eff.keyframes.size})",
                        selected = effectiveTargetId == eff.id,
                        accentColor = effectBadgeColor(eff.type),
                        onClick = { onSelectTarget(eff.id) },
                        testTag = "interp_target_${eff.id}"
                    )
                }
            }

            if (keyframedEffects.isEmpty()) {
                Text(
                    text = "Tip: Add keyframes inside any visual or audio effect to customize its own interpolation curve independently.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            }
        }

        if (activeEffect != null) {
            val effAccent = effectBadgeColor(activeEffect.type)
            val sortedKfs = remember(activeEffect.keyframes) {
                activeEffect.keyframes.sortedBy { it.timeOffsetMs }
            }
            if (sortedKfs.size < 2) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${activeEffect.type.displayName} needs at least 2 keyframes",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Currently ${sortedKfs.size} keyframe. Scrub to another time and add a second keyframe in ${activeEffect.type.displayName} to shape the curve between them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            } else {
                val playheadSeg = TransformMath.effectSegmentAt(clip, activeEffect, playheadMs)
                var chosenStartMs by remember(activeEffect.id, sortedKfs.map { it.timeOffsetMs }, playheadSeg?.first?.timeOffsetMs) {
                    mutableStateOf(playheadSeg?.first?.timeOffsetMs ?: sortedKfs.first().timeOffsetMs)
                }
                val segIndex = sortedKfs.indexOfFirst { it.timeOffsetMs == chosenStartMs }
                    .let { if (it in 0 until sortedKfs.lastIndex) it else 0 }
                val segStart = sortedKfs[segIndex]
                val segEnd = sortedKfs[segIndex + 1]

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel)
                        .border(0.8.dp, effAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${activeEffect.type.displayName} Curve (Isolated)",
                                style = MaterialTheme.typography.labelLarge,
                                color = effAccent
                            )
                            Text(
                                text = "Segment ${segIndex + 1}/${sortedKfs.lastIndex} · ${formatDurationShort(segStart.timeOffsetMs)} → ${formatDurationShort(segEnd.timeOffsetMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    val prevIdx = (segIndex - 1).coerceAtLeast(0)
                                    val targetKf = sortedKfs[prevIdx]
                                    chosenStartMs = targetKf.timeOffsetMs
                                    onSeek(clip.startTimeMs + targetKf.timeOffsetMs)
                                },
                                enabled = segIndex > 0,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("interp_eff_prev_seg")
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous segment", tint = if (segIndex > 0) colors.textPrimary else colors.textMuted)
                            }
                            IconButton(
                                onClick = {
                                    val nextIdx = (segIndex + 1).coerceAtMost(sortedKfs.lastIndex - 1)
                                    val targetKf = sortedKfs[nextIdx]
                                    chosenStartMs = targetKf.timeOffsetMs
                                    onSeek(clip.startTimeMs + targetKf.timeOffsetMs)
                                },
                                enabled = segIndex < sortedKfs.lastIndex - 1,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("interp_eff_next_seg")
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next segment", tint = if (segIndex < sortedKfs.lastIndex - 1) colors.textPrimary else colors.textMuted)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (i in 0 until sortedKfs.lastIndex) {
                            val a = sortedKfs[i]
                            val b = sortedKfs[i + 1]
                            SegmentedPill(
                                label = "${formatDurationShort(a.timeOffsetMs)}–${formatDurationShort(b.timeOffsetMs)}",
                                selected = i == segIndex,
                                accentColor = effAccent,
                                onClick = {
                                    chosenStartMs = a.timeOffsetMs
                                    onSeek(clip.startTimeMs + a.timeOffsetMs)
                                },
                                testTag = "interp_eff_seg_$i"
                            )
                        }
                    }

                    CurveCatalogAndBezierEditor(
                        ease = segStart.ease,
                        curvePoints = segStart.curvePoints,
                        bezier = segStart.bezier,
                        accentColor = effAccent,
                        enabled = true,
                        onApply = { ease, pts, bez ->
                            onSetEffectEase(activeEffect.id, ease, pts, bez, segStart.timeOffsetMs)
                        },
                        onApplyToAllKeyframes = { ease, pts, bez, wholeClip ->
                            onApplyToAll(activeEffect.id, ease, pts, bez, wholeClip)
                        },
                        testTagPrefix = "interp_effect_curve"
                    )
                }
            }
        } else {
            val sortedKfs = remember(clip.keyframes) {
                clip.keyframes.sortedBy { it.timeOffsetMs }
            }
            if (sortedKfs.size < 2) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "General (Transform) needs at least 2 keyframes",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Add two or more transform keyframes on this clip (in Xform), or pick a keyframed effect above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            } else {
                val seg = TransformMath.segmentAt(clip, playheadMs) ?: (sortedKfs[0] to sortedKfs[1])
                val segIndex = sortedKfs.indexOfFirst { it.timeOffsetMs == seg.first.timeOffsetMs }.coerceAtLeast(0)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel)
                        .border(0.8.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "General Transform Curve",
                                style = MaterialTheme.typography.labelLarge,
                                color = accentColor
                            )
                            Text(
                                text = "Segment ${segIndex + 1}/${sortedKfs.lastIndex} · ${formatDurationShort(seg.first.timeOffsetMs)} → ${formatDurationShort(seg.second.timeOffsetMs)} · Does not change effect curves",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = {
                                    val prevIdx = (segIndex - 1).coerceAtLeast(0)
                                    onSeek(clip.startTimeMs + sortedKfs[prevIdx].timeOffsetMs + 1L)
                                },
                                enabled = segIndex > 0,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("interp_gen_prev_seg")
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous segment", tint = if (segIndex > 0) colors.textPrimary else colors.textMuted)
                            }
                            IconButton(
                                onClick = {
                                    val nextIdx = (segIndex + 1).coerceAtMost(sortedKfs.lastIndex - 1)
                                    onSeek(clip.startTimeMs + sortedKfs[nextIdx].timeOffsetMs + 1L)
                                },
                                enabled = segIndex < sortedKfs.lastIndex - 1,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("interp_gen_next_seg")
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next segment", tint = if (segIndex < sortedKfs.lastIndex - 1) colors.textPrimary else colors.textMuted)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (i in 0 until sortedKfs.lastIndex) {
                            val a = sortedKfs[i]
                            val b = sortedKfs[i + 1]
                            SegmentedPill(
                                label = "${formatDurationShort(a.timeOffsetMs)}–${formatDurationShort(b.timeOffsetMs)}",
                                selected = i == segIndex,
                                accentColor = accentColor,
                                onClick = {
                                    val mid = a.timeOffsetMs + ((b.timeOffsetMs - a.timeOffsetMs) / 2L).coerceAtLeast(1L)
                                    onSeek(clip.startTimeMs + mid)
                                },
                                testTag = "interp_gen_seg_$i"
                            )
                        }
                    }

                    CurveCatalogAndBezierEditor(
                        ease = seg.first.ease,
                        curvePoints = seg.first.curvePoints,
                        bezier = seg.first.bezier,
                        accentColor = accentColor,
                        enabled = true,
                        onApply = { ease, pts, bez ->
                            if (TransformMath.segmentAt(clip, playheadMs) == null) {
                                onSeek(clip.startTimeMs + seg.first.timeOffsetMs)
                            }
                            onSetGeneralEase(ease, pts, bez)
                        },
                        onApplyToAllKeyframes = { ease, pts, bez, wholeClip ->
                            onApplyToAll("__GENERAL__", ease, pts, bez, wholeClip)
                        },
                        testTagPrefix = "interp_general_curve"
                    )
                }
            }
        }
    }
}

@Composable
private fun EffectsCatalogPane(
    clip: TimelineClip,
    isAudio: Boolean,
    isGridMode: Boolean,
    accentColor: Color,
    onToggleViewMode: () -> Unit,
    onToggleSwitch: (EffectType) -> Unit,
    onOpenDetail: (EffectType) -> Unit,
    onApplyPreset: (com.example.engine.VisualEffectPreset) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    var searchQuery by remember(isAudio) { mutableStateOf("") }
    var activeOnly by remember(isAudio) { mutableStateOf(false) }
    var showPresetsTab by remember(isAudio) { mutableStateOf(false) }
    var selectedPresetCategory by remember { mutableStateOf(com.example.engine.EffectPresetCategory.ALL) }
    val allForTab = remember(isAudio) { EffectType.entries.filter { it.isAudioEffect == isAudio } }
    val itemsList = remember(allForTab, clip.effects, searchQuery, activeOnly) {
        allForTab.filter { effType ->
            val matchesActive = !activeOnly || clip.effects.any { it.type == effType && it.enabled }
            val q = searchQuery.trim().lowercase(Locale.US)
            val matchesQuery = q.isEmpty() ||
                effType.displayName.lowercase(Locale.US).contains(q) ||
                effType.description.lowercase(Locale.US).contains(q) ||
                effType.name.lowercase(Locale.US).contains(q)
            matchesActive && matchesQuery
        }
    }
    val presetsList = remember(selectedPresetCategory, searchQuery) {
        val base = com.example.engine.EffectPresetsCatalog.byCategory(selectedPresetCategory)
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) base
        else base.filter { p ->
            p.name.lowercase(Locale.US).contains(q) ||
                p.category.label.lowercase(Locale.US).contains(q) ||
                p.badge.lowercase(Locale.US).contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (!isAudio) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.panel)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Triple("Effects", !showPresetsTab && !activeOnly, "effects_tab_all"),
                        Triple("Presets", showPresetsTab, "effects_tab_presets"),
                        Triple("Active", !showPresetsTab && activeOnly, "effects_active_filter")
                    ).forEach { (label, selected, tag) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable {
                                    when (label) {
                                        "Effects" -> { showPresetsTab = false; activeOnly = false }
                                        "Presets" -> { showPresetsTab = true; activeOnly = false }
                                        "Active" -> { showPresetsTab = false; activeOnly = true }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                                .testTag(tag),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (label == "Active") "Active (${clip.effects.count { it.enabled && !it.type.isAudioEffect }})" else label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) accentColor else colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Audio Effects (${clip.effects.count { it.enabled && it.type.isAudioEffect }})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isAudio && !showPresetsTab) {
                    val sharpActive = clip.effects.any { it.type == EffectType.SHARPEN && it.enabled }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sharpActive) accentColor.copy(alpha = 0.22f) else colors.card)
                            .border(0.6.dp, if (sharpActive) accentColor else colors.border, RoundedCornerShape(10.dp))
                            .clickable { onOpenDetail(EffectType.SHARPEN) }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("effects_quick_sharpness"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Open Sharpness tool",
                            tint = accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Sharp",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sharpActive) accentColor else colors.textPrimary
                        )
                    }
                }
                if (isAudio) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (activeOnly) accentColor.copy(alpha = 0.22f) else colors.card)
                            .border(0.6.dp, if (activeOnly) accentColor else colors.border, RoundedCornerShape(10.dp))
                            .clickable { activeOnly = !activeOnly }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("effects_active_filter"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (activeOnly) accentColor else colors.textPrimary
                        )
                    }
                }
                if (!showPresetsTab) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.card)
                            .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
                            .clickable(onClick = onToggleViewMode)
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("effects_view_mode_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (isGridMode) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
                            contentDescription = "Switch Grid or List",
                            tint = accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isGridMode) "List" else "Grid",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }

        CompactSearchBar(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = when {
                isAudio -> "Search audio effects…"
                showPresetsTab -> "Search presets (VHS, Neon, Bloom…)"
                else -> "Search effects (Sharpness, Glow, Blur…)"
            },
            accentColor = accentColor,
            testTag = "effects_search_input"
        )

        if (!isAudio && showPresetsTab) {
            // Category filter pills across top of Presets grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.example.engine.EffectPresetCategory.entries.forEach { cat ->
                    val isCatSel = selectedPresetCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isCatSel) accentColor else colors.card)
                            .border(0.6.dp, if (isCatSel) accentColor else colors.borderSubtle, RoundedCornerShape(14.dp))
                            .clickable { selectedPresetCategory = cat }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("effect_preset_cat_${cat.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cat.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCatSel) MaterialTheme.colorScheme.onPrimary else colors.textSecondary
                        )
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxSize().testTag("effect_presets_grid")
            ) {
                items(presetsList, key = { it.id }) { preset ->
                    val isApplied = clip.effects.any { it.enabled && it.presetName == preset.name }
                    EffectPresetPreviewCard(
                        preset = preset,
                        isApplied = isApplied,
                        accentColor = accentColor,
                        onClick = { onApplyPreset(preset) }
                    )
                }
            }
            return@Column
        }

        if (isGridMode) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(itemsList, key = { it.name }) { effType ->
                    val attached = clip.effects.firstOrNull { it.type == effType }
                    val isEnabled = attached?.enabled == true
                    val badgeColor = effectBadgeColor(effType)

                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isEnabled) colors.cardHigh else colors.panel)
                            .border(
                                width = if (isEnabled) 1.2.dp else 0.6.dp,
                                color = if (isEnabled) accentColor else colors.borderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onOpenDetail(effType) }
                            .padding(10.dp)
                            .testTag("effect_grid_card_${effType.name.lowercase()}"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(badgeColor.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = effectIcon(effType),
                                    contentDescription = effType.displayName,
                                    tint = badgeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Switch(
                                checked = isEnabled,
                                onCheckedChange = { onToggleSwitch(effType) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = accentColor,
                                    uncheckedTrackColor = colors.cardHigh,
                                    uncheckedThumbColor = colors.textSecondary
                                ),
                                modifier = Modifier
                                    .height(24.dp)
                                    .testTag("effect_switch_${effType.name.lowercase()}")
                            )
                        }
                        Column {
                            Text(
                                text = effType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isEnabled) "${((attached?.intensity ?: 0.6f) * 100).toInt()}% · ${attached?.presetName ?: "On"}" else "Off",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEnabled) accentColor else colors.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(itemsList, key = { it.name }) { effType ->
                    val attached = clip.effects.firstOrNull { it.type == effType }
                    val isEnabled = attached?.enabled == true
                    val badgeColor = effectBadgeColor(effType)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isEnabled) colors.cardHigh else colors.panel)
                            .border(
                                width = if (isEnabled) 1.dp else 0.5.dp,
                                color = if (isEnabled) accentColor else colors.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onOpenDetail(effType) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("effect_list_row_${effType.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = effectIcon(effType),
                                contentDescription = effType.displayName,
                                tint = badgeColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = effType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary
                            )
                            Text(
                                text = effType.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { onToggleSwitch(effType) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = accentColor,
                                uncheckedTrackColor = colors.cardHigh,
                                uncheckedThumbColor = colors.textSecondary
                            ),
                            modifier = Modifier.height(24.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Edit ${effType.displayName}",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectDetailPane(
    clip: TimelineClip,
    effect: ClipEffect,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    accentColor: Color,
    onToggleAutoKeyframe: () -> Unit,
    onBack: () -> Unit,
    onReset: () -> Unit,
    onToggleEnabled: () -> Unit,
    onRemove: () -> Unit,
    onUpdateIntensity: (Float) -> Unit,
    onUpdateParams: (Float?, Float?, Float?, String?) -> Unit,
    onUpdateStyle: (Long?, Float?) -> Unit = { _, _ -> },
    onUpdateRange: (Long, Long) -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onUpdateChromaKeyColor: (Long) -> Unit = {},
    isPickingChromaColor: Boolean = false,
    onToggleChromaPicker: () -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val badgeColor = effectBadgeColor(effect.type)
    val clipLocalMs = TransformMath.clampClipLocalMs(clip, playheadMs)
    val hasKfHere = TransformMath.hasEffectKeyframeNear(effect, clipLocalMs)
    val (activeVal1, activeVal2, activeVal3) = TransformMath.evaluateEffectParamsRaw(effect, clipLocalMs)
    val presets = presetsForEffect(effect.type)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Detail Header: << Icon Title  [Auto◆] [Reset] [Switch] [Trash]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.card)
                        .clickable(onClick = onBack)
                        .testTag("effect_detail_back"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Effects",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeColor.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = effectIcon(effect.type),
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = effect.type.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoKeyframeToggleButton(
                    enabled = autoKeyframeEnabled,
                    accentColor = accentColor,
                    onClick = onToggleAutoKeyframe,
                    testTag = "effect_auto_keyframe_toggle"
                )
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset effect",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onReset)
                )
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove effect",
                    tint = colors.error,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onRemove)
                )
                Switch(
                    checked = effect.enabled,
                    onCheckedChange = { onToggleEnabled() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = accentColor
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }
        }

        Text(
            text = effect.type.description,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )

        // Response / Transfer Curve Graph
        EffectResponseCurveCanvas(
            effect = effect,
            evalIntensity = activeVal1,
            curveColor = badgeColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
        )

        // Presets Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Presets",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
            presets.forEach { preset ->
                val isActive = if (preset.name == "None") {
                    !effect.enabled || effect.presetName == "None"
                } else {
                    effect.enabled && effect.presetName == preset.name
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isActive) accentColor.copy(alpha = 0.22f) else colors.card)
                        .border(
                            0.8.dp,
                            if (isActive) accentColor else colors.borderSubtle,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            onUpdateParams(preset.p1, preset.p2, preset.p3, preset.name)
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("effect_preset_${preset.name.lowercase()}")
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) accentColor else colors.textPrimary
                    )
                }
            }
        }

        if (effect.type == EffectType.CHROMA_KEY) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Screen Key Color", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(clip.chromaKeyColorHex))
                                .border(1.4.dp, Color.White, CircleShape)
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isPickingChromaColor) colors.accent else colors.card)
                                .border(
                                    0.8.dp,
                                    if (isPickingChromaColor) colors.accent else colors.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(onClick = onToggleChromaPicker)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("chromakey_eyedropper_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Colorize,
                                contentDescription = "Pick color from preview",
                                tint = if (isPickingChromaColor) MaterialTheme.colorScheme.onPrimary else colors.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isPickingChromaColor) "Tap Preview" else "Pick Color",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPickingChromaColor) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        0xFF00D64BL,
                        0xFF0066FFL,
                        0xFF06B6D4L,
                        0xFFEC4899L,
                        0xFF101010L
                    ).forEach { hex ->
                        val isSel = clip.chromaKeyColorHex == hex
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(if (isSel) 2.dp else 0.7.dp, if (isSel) Color.White else colors.border, CircleShape)
                                .clickable { onUpdateChromaKeyColor(hex) }
                                .testTag("chromakey_color_${hex.toString(16)}")
                        )
                    }
                }
            }
        }

        if (effect.type == EffectType.DROP_SHADOW) {
            var showShadowColorDialog by remember { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Shadow Color", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    val sAlpha = ((effect.colorHex ushr 24) and 0xFF).toInt()
                    val badge = if (sAlpha == 0) "Transparent"
                    else String.format(java.util.Locale.US, "#%06X", (effect.colorHex.toInt() and 0xFFFFFF))
                    Text(badge, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        0xFF000000L, // Pure Black
                        0xFF1E293BL, // Slate
                        0xFFFFFFFFL, // White Glow
                        0xFF3B82F6L, // Blue Glow
                        0xFFEC4899L, // Neon Pink Glow
                        0xFFF59E0BL  // Warm Amber Glow
                    ).forEach { hex ->
                        val isSel = effect.colorHex == hex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(if (isSel) 2.2.dp else 0.8.dp, if (isSel) accentColor else colors.border, CircleShape)
                                .clickable { onUpdateStyle(hex, null) }
                                .testTag("shadow_color_${hex.toString(16)}")
                        )
                    }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.cardHigh)
                            .border(0.8.dp, accentColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .clickable { showShadowColorDialog = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("shadow_color_custom"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.ColorLens, contentDescription = "Custom shadow color", tint = accentColor, modifier = Modifier.size(14.dp))
                        Text("Custom", style = MaterialTheme.typography.labelSmall, color = accentColor)
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Shadow Angle", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        Text("${effect.angleDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                    }
                    Slider(
                        value = effect.angleDeg.coerceIn(0f, 360f),
                        onValueChange = { onUpdateStyle(null, it) },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = colors.border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shadow_angle_slider")
                    )
                }
            }

            if (showShadowColorDialog) {
                CustomColorPickerDialog(
                    title = "Custom Shadow Color",
                    initialHex = effect.colorHex,
                    onDismiss = { showShadowColorDialog = false },
                    onSelect = { chosen ->
                        onUpdateStyle(chosen, null)
                        showShadowColorDialog = false
                    }
                )
            }
        }

        // All Effect Parameters have inline [ < ◆ > ] Keyframe controls matching Opacity bar
        KeyframeableSliderRow(
            label = effect.type.param1Label,
            valueText = "${(activeVal1 * 100).toInt()}%",
            value = activeVal1,
            hasKeyframeHere = hasKfHere,
            keyframeCount = effect.keyframes.size,
            accentColor = accentColor,
            onValueChange = onUpdateIntensity,
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateIntensity(0.5f) },
            testTagPrefix = "effect_param1"
        )

        KeyframeableSliderRow(
            label = effect.type.param2Label,
            valueText = "${(activeVal2 * 100).toInt()}%",
            value = activeVal2,
            hasKeyframeHere = hasKfHere,
            keyframeCount = effect.keyframes.size,
            accentColor = accentColor,
            onValueChange = { onUpdateParams(null, it, null, "Custom") },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateParams(null, 0.45f, null, "Custom") },
            testTagPrefix = "effect_param2"
        )

        KeyframeableSliderRow(
            label = effect.type.param3Label,
            valueText = "${(activeVal3 * 100).toInt()}%",
            value = activeVal3,
            hasKeyframeHere = hasKfHere,
            keyframeCount = effect.keyframes.size,
            accentColor = accentColor,
            onValueChange = { onUpdateParams(null, null, it, "Custom") },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateParams(null, null, 0.35f, "Custom") },
            testTagPrefix = "effect_param3"
        )

        // Active Clip Range Slider
        val maxDurF = clip.durationMs.coerceAtLeast(400L).toFloat()
        Column {
            Text(
                text = "Active Clip Range · ${formatDurationShort(effect.rangeStartMs)} – ${formatDurationShort(effect.rangeEndMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            RangeSlider(
                value = effect.rangeStartMs.toFloat().coerceIn(0f, maxDurF)..
                    effect.rangeEndMs.toFloat().coerceIn(0f, maxDurF),
                onValueChange = { range -> onUpdateRange(range.start.toLong(), range.endInclusive.toLong()) },
                valueRange = 0f..maxDurF,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = colors.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .testTag("effect_clip_range_slider")
            )
        }
    }
}

@Composable
private fun EffectResponseCurveCanvas(
    effect: ClipEffect,
    evalIntensity: Float,
    curveColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val steps = 4
            for (i in 0..steps) {
                val y = (i / steps.toFloat()) * size.height
                drawLine(colors.borderSubtle, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
                val x = (i / steps.toFloat()) * size.width
                drawLine(colors.borderSubtle, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8.dp.toPx())
            }
            // Linear unity reference diagonal
            drawLine(
                color = colors.textMuted.copy(alpha = 0.35f),
                start = Offset(0f, size.height),
                end = Offset(size.width, 0f),
                strokeWidth = 1.dp.toPx()
            )
            val path = Path()
            val samples = 40
            for (i in 0..samples) {
                val nx = i / samples.toFloat()
                val ny = when (effect.type) {
                    EffectType.COMPRESSOR, EffectType.LIMITER -> {
                        val thresh = 1f - evalIntensity * 0.7f
                        val ratio = 1f + effect.secondaryParam * 7f
                        if (nx <= thresh) nx else thresh + (nx - thresh) / ratio
                    }
                    EffectType.NOISE_REDUCTION, EffectType.VOICE_ISOLATION, EffectType.DE_REVERB, EffectType.REMOVE_SILENCE -> {
                        val gate = evalIntensity * 0.45f
                        if (nx < gate) nx * 0.25f else (nx - gate * 0.75f) / (1f - gate * 0.75f).coerceAtLeast(0.2f)
                    }
                    else -> {
                        val gamma = 1.5f - evalIntensity * 0.9f
                        (nx.pow(gamma) * (0.55f + 0.45f * effect.secondaryParam) +
                            0.12f * effect.tertiaryParam * sin(nx * Math.PI.toFloat())).coerceIn(0f, 1f)
                    }
                }.coerceIn(0f, 1f)
                val px = nx * size.width
                val py = size.height - ny * size.height
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = if (effect.enabled) curveColor else colors.textMuted,
                style = Stroke(width = 2.4.dp.toPx())
            )
        }
    }
}

@Composable
private fun AudioMixPane(
    clip: TimelineClip,
    playheadMs: Long,
    onUpdateVolume: (Float) -> Unit,
    onUpdatePan: (Float) -> Unit,
    onToggleAudioKeyframe: () -> Unit,
    onPrevAudioKeyframe: () -> Unit,
    onNextAudioKeyframe: () -> Unit,
    onToggleMute: () -> Unit,
    onUpdateFade: (Long, Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onUpdateSpeedCurve: (Boolean, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _, _ -> }
) {
    val colors = LocalGradenColors.current
    val (liveVolume, livePan) = TransformMath.evaluateAudioAt(clip, playheadMs)
    val hasAudioKfAtPlayhead = TransformMath.hasAudioKeyframeNear(clip, playheadMs)
    val hasPrevAudioKf = TransformMath.prevAudioKeyframeMs(clip, playheadMs) != null
    val hasNextAudioKf = TransformMath.nextAudioKeyframeMs(clip, playheadMs) != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (clip.muted) colors.error.copy(alpha = 0.2f) else colors.card)
                    .border(0.6.dp, if (clip.muted) colors.error else colors.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleMute)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (clip.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Mute clip",
                    tint = if (clip.muted) colors.error else colors.audioGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (clip.muted) "Muted" else "Audio On",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.card)
                    .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onCycleSpeed)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = "Clip speed",
                    tint = colors.audioGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Speed ${clip.speed}x",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary
                )
            }
        }

        // Audio Automation Keyframes (< ◆ | +Key | ◆ >)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel)
                .border(0.6.dp, if (clip.audioKeyframes.isNotEmpty()) colors.audioGreen.copy(alpha = 0.6f) else colors.borderSubtle, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Audio Automation",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = if (clip.audioKeyframes.isEmpty()) "No keyframes yet" else "${clip.audioKeyframes.size} keyframe${if (clip.audioKeyframes.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (clip.audioKeyframes.isNotEmpty()) colors.audioGreen else colors.textSecondary
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.card)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                        .clickable(enabled = hasPrevAudioKf, onClick = onPrevAudioKeyframe)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("audio_kf_prev"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "◀",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasPrevAudioKf) colors.textPrimary else colors.textMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (hasAudioKfAtPlayhead) colors.audioGreen else colors.audioGreenContainer)
                        .border(0.8.dp, colors.audioGreen, RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleAudioKeyframe)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("audio_kf_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hasAudioKfAtPlayhead) "◆ Remove" else "◇ +Key",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasAudioKfAtPlayhead) MaterialTheme.colorScheme.onPrimary else colors.audioGreen
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.card)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                        .clickable(enabled = hasNextAudioKf, onClick = onNextAudioKeyframe)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("audio_kf_next"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "▶",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasNextAudioKf) colors.textPrimary else colors.textMuted
                    )
                }
            }
        }

        LabeledSliderRow(
            label = "Clip Volume",
            valueText = "${(liveVolume * 100).toInt()}%",
            value = liveVolume,
            valueRange = 0f..2f,
            onValueChange = onUpdateVolume,
            accentColor = colors.audioGreen
        )

        val panPct = (livePan * 100).toInt()
        val panLabel = when {
            panPct < -3 -> "${-panPct}% L"
            panPct > 3 -> "${panPct}% R"
            else -> "Center"
        }
        LabeledSliderRow(
            label = "Stereo Pan",
            valueText = panLabel,
            value = livePan,
            valueRange = -1f..1f,
            onValueChange = onUpdatePan,
            accentColor = colors.audioGreen
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(-1f to "Hard L", -0.45f to "Left", 0f to "Center", 0.45f to "Right", 1f to "Hard R").forEach { (pVal, lbl) ->
                val active = kotlin.math.abs(clip.pan - pVal) < 0.08f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) colors.audioGreenContainer else colors.card)
                        .border(0.7.dp, if (active) colors.audioGreen else colors.borderSubtle, RoundedCornerShape(8.dp))
                        .clickable { onUpdatePan(pVal) }
                        .padding(vertical = 5.dp)
                        .testTag("clip_pan_preset_${lbl.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (active) colors.audioGreen else colors.textPrimary)
                }
            }
        }

        val maxFade = (clip.durationMs / 2L).coerceAtLeast(500L).toFloat()
        LabeledSliderRow(
            label = "Fade In",
            valueText = formatDurationShort(clip.fadeInMs),
            value = clip.fadeInMs.toFloat().coerceIn(0f, maxFade),
            valueRange = 0f..maxFade,
            onValueChange = { onUpdateFade(it.toLong(), clip.fadeOutMs) },
            accentColor = colors.audioGreen
        )
        LabeledSliderRow(
            label = "Fade Out",
            valueText = formatDurationShort(clip.fadeOutMs),
            value = clip.fadeOutMs.toFloat().coerceIn(0f, maxFade),
            valueRange = 0f..maxFade,
            onValueChange = { onUpdateFade(clip.fadeInMs, it.toLong()) },
            accentColor = colors.audioGreen
        )

        SpeedCurveCard(
            clip = clip,
            accentColor = colors.audioGreen,
            onUpdateSpeedCurve = onUpdateSpeedCurve,
            onCycleSpeed = onCycleSpeed
        )
    }
}

@Composable
private fun AudioEqualiserPane(
    clip: TimelineClip,
    onUpdateEq: (Float, Float, Float) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // EQ Frequency Curve Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel)
                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height / 2f
                drawLine(colors.border, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.dp.toPx())
                val path = Path()
                val samples = 36
                for (i in 0..samples) {
                    val nx = i / samples.toFloat()
                    val lowW = (1f - nx * 2f).coerceIn(0f, 1f)
                    val midW = 1f - kotlin.math.abs(nx - 0.5f) * 2f
                    val highW = ((nx - 0.5f) * 2f).coerceIn(0f, 1f)
                    val db = clip.eqLowDb * lowW + clip.eqMidDb * midW + clip.eqHighDb * highW
                    val py = (midY - (db / 12f) * (size.height * 0.44f)).coerceIn(2f, size.height - 2f)
                    val px = nx * size.width
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, color = colors.audioGreen, style = Stroke(width = 2.4.dp.toPx()))
            }
        }

        // EQ Presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val eqPresets = listOf(
                "None" to Triple(0f, 0f, 0f),
                "Voice" to Triple(-3f, 4.5f, 3f),
                "Bass+" to Triple(6f, 0f, 1f),
                "Bright" to Triple(-1f, 2f, 5.5f)
            )
            eqPresets.forEach { (name, vals) ->
                val active = kotlin.math.abs(clip.eqLowDb - vals.first) < 0.25f &&
                    kotlin.math.abs(clip.eqMidDb - vals.second) < 0.25f &&
                    kotlin.math.abs(clip.eqHighDb - vals.third) < 0.25f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.audioGreenContainer else colors.card)
                        .border(0.7.dp, if (active) colors.audioGreen else colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onUpdateEq(vals.first, vals.second, vals.third) }
                        .padding(vertical = 6.dp)
                        .testTag("eq_preset_${name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(name, style = MaterialTheme.typography.labelSmall, color = if (active) colors.audioGreen else colors.textPrimary)
                }
            }
        }

        LabeledSliderRow(
            label = "Low (100Hz)",
            valueText = String.format(Locale.US, "%+.1f dB", clip.eqLowDb),
            value = clip.eqLowDb,
            valueRange = -12f..12f,
            onValueChange = { onUpdateEq(it, clip.eqMidDb, clip.eqHighDb) },
            accentColor = colors.audioGreen
        )
        LabeledSliderRow(
            label = "Mid (1kHz)",
            valueText = String.format(Locale.US, "%+.1f dB", clip.eqMidDb),
            value = clip.eqMidDb,
            valueRange = -12f..12f,
            onValueChange = { onUpdateEq(clip.eqLowDb, it, clip.eqHighDb) },
            accentColor = colors.audioGreen
        )
        LabeledSliderRow(
            label = "High (8kHz)",
            valueText = String.format(Locale.US, "%+.1f dB", clip.eqHighDb),
            value = clip.eqHighDb,
            valueRange = -12f..12f,
            onValueChange = { onUpdateEq(clip.eqLowDb, clip.eqMidDb, it) },
            accentColor = colors.audioGreen
        )
    }
}

@Composable
private fun AudioPitchPane(
    clip: TimelineClip,
    onUpdatePitch: (Float) -> Unit,
    onCycleSpeed: () -> Unit,
    onUpdateSpeedCurve: (Boolean, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _, _ -> }
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LabeledSliderRow(
            label = "Pitch Shift",
            valueText = String.format(Locale.US, "%+.1f st", clip.pitchSemitones),
            value = clip.pitchSemitones,
            valueRange = -12f..12f,
            onValueChange = onUpdatePitch,
            accentColor = colors.audioGreen
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0f to "None", -4f to "Deep -4", 4f to "Bright +4", 7f to "Chip +7").forEach { (st, lbl) ->
                val active = kotlin.math.abs(clip.pitchSemitones - st) < 0.3f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.audioGreenContainer else colors.card)
                        .border(0.8.dp, if (active) colors.audioGreen else colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onUpdatePitch(st) }
                        .padding(vertical = 7.dp)
                        .testTag("pitch_preset_${lbl.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (active) colors.audioGreen else colors.textPrimary)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
                .clickable(onClick = onCycleSpeed)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Playback Speed", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Text("${clip.speed}x (Tap to cycle)", style = MaterialTheme.typography.labelMedium, color = colors.audioGreen)
        }
        SpeedCurveCard(
            clip = clip,
            accentColor = colors.audioGreen,
            onUpdateSpeedCurve = onUpdateSpeedCurve,
            onCycleSpeed = onCycleSpeed
        )
    }
}

@Composable
private fun TransformInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    isCropMode: Boolean,
    onToggleCropMode: () -> Unit,
    onToggleAutoKeyframe: () -> Unit,
    onUpdateTransform: (ClipTransform) -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onResetTransform: () -> Unit,
    onCycleSpeed: () -> Unit = {},
    onUpdateSpeedCurve: (Boolean, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _, _ -> },
    viewportMode: com.example.model.ViewportMode = com.example.model.ViewportMode.MODE_2D,
    onUpdateExtrude3D: (com.example.model.Extrude3DSpec) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val eval = TransformMath.evaluateAt(clip, playheadMs).clampedCrop()
    val hasKfHere = TransformMath.hasKeyframeNear(clip, playheadMs)
    val is3D = viewportMode == com.example.model.ViewportMode.MODE_3D
    var show2DOffsetAndCropIn3D by remember(clip.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Keyframe bar with Auto-Keyframe toggle + Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (is3D) "3D Transform (X / Y / Z)" else "Transform, Crop & Opacity",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )
                if (is3D) {
                    Text(
                        text = "Z-Up",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF3B82F6),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF3B82F6).copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AutoKeyframeToggleButton(
                    enabled = autoKeyframeEnabled,
                    accentColor = colors.accent,
                    onClick = onToggleAutoKeyframe,
                    testTag = "transform_auto_keyframe_toggle"
                )
                IconButton(
                    onClick = onResetTransform,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("transform_reset_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset transform",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (is3D) {
            // --- 3D POSITION (Blender Z-Up meters) ---
            Text("Position", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            KeyframeableSliderRow(
                label = "Position X (Left/Right)",
                valueText = String.format(Locale.US, "%+.2f m", eval.offsetX * 2.4f),
                value = eval.offsetX,
                valueRange = -2.0f..2.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFFEF4444),
                onValueChange = { onUpdateTransform(eval.copy(offsetX = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(offsetX = 0f)) },
                testTagPrefix = "transform_pos_x"
            )
            KeyframeableSliderRow(
                label = "Position Y (Front/Back)",
                valueText = String.format(Locale.US, "%+.2f m", eval.depthY * 2.4f),
                value = eval.depthY,
                valueRange = -2.0f..2.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFF22C55E),
                onValueChange = { onUpdateTransform(eval.copy(depthY = it, zDepth = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(depthY = 0f, zDepth = 0f)) },
                testTagPrefix = "transform_depth_y"
            )
            KeyframeableSliderRow(
                label = "Position Z (Up/Down)",
                valueText = String.format(Locale.US, "%+.2f m", eval.posZ * 2.4f),
                value = eval.posZ,
                valueRange = -2.0f..2.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFF3B82F6),
                onValueChange = { onUpdateTransform(eval.copy(posZ = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(posZ = 0f)) },
                testTagPrefix = "transform_pos_z"
            )

            // --- 3D ROTATION (Euler X Pitch / Y Roll / Z Yaw) ---
            Text("Rotation (Euler)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            KeyframeableSliderRow(
                label = "Pitch X (Tilt)",
                valueText = String.format(Locale.US, "%.1f°", eval.rotXDeg),
                value = eval.rotXDeg,
                valueRange = -180f..180f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFFEF4444),
                onValueChange = { onUpdateTransform(eval.copy(rotXDeg = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(rotXDeg = 0f)) },
                testTagPrefix = "transform_rot_x"
            )
            KeyframeableSliderRow(
                label = "Roll Y (Bank)",
                valueText = String.format(Locale.US, "%.1f°", eval.rotYDeg),
                value = eval.rotYDeg,
                valueRange = -180f..180f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFF22C55E),
                onValueChange = { onUpdateTransform(eval.copy(rotYDeg = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(rotYDeg = 0f)) },
                testTagPrefix = "transform_rot_y"
            )
            KeyframeableSliderRow(
                label = "Yaw Z (Heading)",
                valueText = String.format(Locale.US, "%.1f°", eval.rotationDeg),
                value = eval.rotationDeg,
                valueRange = -180f..180f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFF3B82F6),
                onValueChange = { onUpdateTransform(eval.copy(rotationDeg = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(rotationDeg = 0f)) },
                testTagPrefix = "transform_rotation"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0f, 90f, 180f, -90f).forEach { deg ->
                    val selected = kotlin.math.abs(eval.rotationDeg - deg) < 1f
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.textPrimary else colors.card)
                            .border(0.6.dp, colors.border, RoundedCornerShape(8.dp))
                            .clickable { onUpdateTransform(eval.copy(rotationDeg = deg)) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("rotate_pill_${deg.toInt()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${deg.toInt()}°",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.canvas else colors.textPrimary
                        )
                    }
                }
            }

            // --- 3D SCALE (Uniform + Independent X / Y / Z) ---
            Text("Scale", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            KeyframeableSliderRow(
                label = "Uniform Scale",
                valueText = "${(eval.scale * 100).toInt()}%",
                value = eval.scale,
                valueRange = 0.1f..4.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(scale = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(scale = 1f)) },
                testTagPrefix = "transform_scale"
            )
            KeyframeableSliderRow(
                label = "Scale X",
                valueText = String.format(Locale.US, "%.2fx", eval.scaleX),
                value = eval.scaleX,
                valueRange = 0.1f..4.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFFEF4444),
                onValueChange = { onUpdateTransform(eval.copy(scaleX = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(scaleX = 1f)) },
                testTagPrefix = "transform_scale_x"
            )
            KeyframeableSliderRow(
                label = "Scale Y",
                valueText = String.format(Locale.US, "%.2fx", eval.scaleY),
                value = eval.scaleY,
                valueRange = 0.1f..4.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFF22C55E),
                onValueChange = { onUpdateTransform(eval.copy(scaleY = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(scaleY = 1f)) },
                testTagPrefix = "transform_scale_y"
            )
            KeyframeableSliderRow(
                label = "Scale Z",
                valueText = String.format(Locale.US, "%.2fx", eval.scaleZ),
                value = eval.scaleZ,
                valueRange = 0.1f..4.0f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = Color(0xFF3B82F6),
                onValueChange = { onUpdateTransform(eval.copy(scaleZ = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(scaleZ = 1f)) },
                testTagPrefix = "transform_scale_z"
            )

            KeyframeableSliderRow(
                label = "Opacity",
                valueText = "${(eval.opacity * 100).toInt()}%",
                value = eval.opacity,
                valueRange = 0f..1f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(opacity = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(opacity = 1f)) },
                testTagPrefix = "transform_opacity"
            )

            // --- 3D EXTRUSION CARD (Text, Captions, Shapes, Images, Video) ---
            val canExtrude = clip.type == MediaType.TEXT ||
                clip.type == MediaType.CAPTION ||
                clip.type == MediaType.SHAPE ||
                clip.type == MediaType.IMAGE ||
                clip.type == MediaType.VIDEO
            if (canExtrude) {
                val extrude = clip.extrude3D ?: com.example.model.Extrude3DSpec()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.panel)
                        .border(0.8.dp, if (extrude.enabled) Color(0xFF3B82F6) else colors.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ViewInAr,
                                contentDescription = "3D Extrusion",
                                tint = if (extrude.enabled) Color(0xFF3B82F6) else colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Extrude to 3D Object",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary
                            )
                        }
                        Switch(
                            checked = extrude.enabled,
                            onCheckedChange = { onUpdateExtrude3D(extrude.copy(enabled = it)) },
                            modifier = Modifier.testTag("extrude3d_enable_switch")
                        )
                    }
                    if (extrude.enabled) {
                        Text("Extrude Depth: ${String.format(Locale.US, "%.2f m", extrude.depth)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        Slider(
                            value = extrude.depth,
                            onValueChange = { onUpdateExtrude3D(extrude.copy(depth = it)) },
                            valueRange = 0.05f..2.0f,
                            modifier = Modifier.testTag("extrude3d_depth_slider")
                        )
                        Text("Bevel: ${String.format(Locale.US, "%.2f m", extrude.bevel)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        Slider(
                            value = extrude.bevel,
                            onValueChange = { onUpdateExtrude3D(extrude.copy(bevel = it)) },
                            valueRange = 0f..0.20f,
                            modifier = Modifier.testTag("extrude3d_bevel_slider")
                        )
                        Text("Metallic: ${(extrude.metallic * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        Slider(
                            value = extrude.metallic,
                            onValueChange = { onUpdateExtrude3D(extrude.copy(metallic = it)) },
                            valueRange = 0f..1f,
                            modifier = Modifier.testTag("extrude3d_metallic_slider")
                        )
                        Text("Roughness: ${(extrude.roughness * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        Slider(
                            value = extrude.roughness,
                            onValueChange = { onUpdateExtrude3D(extrude.copy(roughness = it)) },
                            valueRange = 0.05f..1f,
                            modifier = Modifier.testTag("extrude3d_roughness_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Match Front Color", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                            Switch(
                                checked = extrude.matchFrontColor,
                                onCheckedChange = { onUpdateExtrude3D(extrude.copy(matchFrontColor = it)) },
                                modifier = Modifier.testTag("extrude3d_match_color_switch")
                            )
                        }
                        if (!extrude.matchFrontColor) {
                            val sideSwatches = listOf(
                                0xFF94A3B8L, 0xFF1E293BL, 0xFFFBBF24L,
                                0xFFEF4444L, 0xFF22C55EL, 0xFF3B82F6L, 0xFFA855F7L, 0xFFFFFFFFL
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                sideSwatches.forEach { hex ->
                                    val selected = extrude.sideColorHex == hex
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex.toInt()))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) colors.accent else colors.borderSubtle,
                                                shape = CircleShape
                                            )
                                            .clickable { onUpdateExtrude3D(extrude.copy(sideColorHex = hex)) }
                                            .testTag("extrude3d_color_${hex.toString(16)}")
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Shade Smooth", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                                Switch(
                                    checked = extrude.shadeSmooth,
                                    onCheckedChange = { onUpdateExtrude3D(extrude.copy(shadeSmooth = it)) },
                                    modifier = Modifier.testTag("extrude3d_shade_smooth_switch")
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Wireframe", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                                Switch(
                                    checked = extrude.wireframe,
                                    onCheckedChange = { onUpdateExtrude3D(extrude.copy(wireframe = it)) },
                                    modifier = Modifier.testTag("extrude3d_wireframe_switch")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Cast Shadows", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                                Switch(
                                    checked = extrude.castShadows,
                                    onCheckedChange = { onUpdateExtrude3D(extrude.copy(castShadows = it)) },
                                    modifier = Modifier.testTag("extrude3d_shadows_switch")
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible toggle for flat 2D Position Y & Video Crop in 3D mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.panel)
                    .clickable { show2DOffsetAndCropIn3D = !show2DOffsetAndCropIn3D }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("transform_toggle_2d_section"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (show2DOffsetAndCropIn3D) "Hide 2D Offset & Crop" else "Show 2D Offset & Crop",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
                Icon(
                    imageVector = if (show2DOffsetAndCropIn3D) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle 2D Offset and Crop",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (show2DOffsetAndCropIn3D) {
                KeyframeableSliderRow(
                    label = "Position Y (2D Offset)",
                    valueText = "${(eval.offsetY * 1080).toInt()} px",
                    value = eval.offsetY,
                    valueRange = -0.8f..0.8f,
                    hasKeyframeHere = hasKfHere,
                    keyframeCount = clip.keyframes.size,
                    accentColor = colors.accent,
                    onValueChange = { onUpdateTransform(eval.copy(offsetY = it)) },
                    onToggleKeyframe = onToggleKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onResetValue = { onUpdateTransform(eval.copy(offsetY = 0f)) },
                    testTagPrefix = "transform_pos_y"
                )
            }
        } else {
            KeyframeableSliderRow(
                label = "Position X",
                valueText = "${(eval.offsetX * 1920).toInt()} px",
                value = eval.offsetX,
                valueRange = -0.8f..0.8f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(offsetX = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(offsetX = 0f)) },
                testTagPrefix = "transform_pos_x"
            )
            KeyframeableSliderRow(
                label = "Position Y",
                valueText = "${(eval.offsetY * 1080).toInt()} px",
                value = eval.offsetY,
                valueRange = -0.8f..0.8f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(offsetY = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(offsetY = 0f)) },
                testTagPrefix = "transform_pos_y"
            )
            KeyframeableSliderRow(
                label = "Scale",
                valueText = "${(eval.scale * 100).toInt()}%",
                value = eval.scale,
                valueRange = 0.15f..3.5f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(scale = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(scale = 1f)) },
                testTagPrefix = "transform_scale"
            )
            KeyframeableSliderRow(
                label = "Opacity",
                valueText = "${(eval.opacity * 100).toInt()}%",
                value = eval.opacity,
                valueRange = 0f..1f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(opacity = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(opacity = 1f)) },
                testTagPrefix = "transform_opacity"
            )
            KeyframeableSliderRow(
                label = "Rotation",
                valueText = String.format(Locale.US, "%.1f°", eval.rotationDeg),
                value = eval.rotationDeg,
                valueRange = -180f..180f,
                hasKeyframeHere = hasKfHere,
                keyframeCount = clip.keyframes.size,
                accentColor = colors.accent,
                onValueChange = { onUpdateTransform(eval.copy(rotationDeg = it)) },
                onToggleKeyframe = onToggleKeyframe,
                onPrevKeyframe = onPrevKeyframe,
                onNextKeyframe = onNextKeyframe,
                onResetValue = { onUpdateTransform(eval.copy(rotationDeg = 0f)) },
                testTagPrefix = "transform_rotation"
            )

            // Rotate 90° pills
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Rotate 90°", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f, 90f, 180f, -90f).forEach { deg ->
                        val selected = kotlin.math.abs(eval.rotationDeg - deg) < 1f
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.textPrimary else colors.card)
                                .border(0.6.dp, colors.border, RoundedCornerShape(8.dp))
                                .clickable { onUpdateTransform(eval.copy(rotationDeg = deg)) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("rotate_pill_${deg.toInt()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${deg.toInt()}°",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.canvas else colors.textPrimary
                            )
                        }
                    }
                }
            }
        }

        // Video & Image Crop Section (shown always in 2D, or when expanded in 3D)
        if ((clip.type == MediaType.VIDEO || clip.type == MediaType.IMAGE) && (!is3D || show2DOffsetAndCropIn3D)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.panel)
                    .border(0.8.dp, if (isCropMode) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Crop,
                            contentDescription = "Crop",
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Video Crop",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (eval.hasCrop) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.card)
                                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                    .clickable {
                                        onUpdateTransform(
                                            eval.copy(
                                                cropLeft = 0f,
                                                cropTop = 0f,
                                                cropRight = 0f,
                                                cropBottom = 0f
                                            )
                                        )
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .testTag("transform_crop_reset"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Reset", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isCropMode) colors.accentContainer else colors.card)
                                .border(0.8.dp, if (isCropMode) colors.accent else colors.border, RoundedCornerShape(8.dp))
                                .clickable(onClick = onToggleCropMode)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("transform_crop_mode_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Crop,
                                contentDescription = "Toggle on-screen crop handles",
                                tint = if (isCropMode) colors.accent else colors.textPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isCropMode) "Done Crop" else "Drag Handles",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCropMode) colors.accent else colors.textPrimary
                            )
                        }
                    }
                }

                // Aspect crop preset pills
                val srcW = clip.sourceWidth.coerceAtLeast(1).toFloat()
                val srcH = clip.sourceHeight.coerceAtLeast(1).toFloat()
                val srcAspect = srcW / srcH
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val cropPresets = listOf<Pair<String, Float?>>(
                        "Original" to null,
                        "16:9" to (16f / 9f),
                        "9:16" to (9f / 16f),
                        "1:1" to 1f,
                        "4:5" to 0.8f,
                        "4:3" to (4f / 3f)
                    )
                    cropPresets.forEach { (label, targetRatio) ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.card)
                                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable {
                                    if (targetRatio == null) {
                                        onUpdateTransform(
                                            eval.copy(cropLeft = 0f, cropTop = 0f, cropRight = 0f, cropBottom = 0f)
                                        )
                                    } else if (targetRatio > srcAspect) {
                                        val keepH = (srcAspect / targetRatio).coerceIn(0.1f, 1f)
                                        val trim = ((1f - keepH) * 0.5f).coerceIn(0f, 0.45f)
                                        onUpdateTransform(
                                            eval.copy(cropLeft = 0f, cropRight = 0f, cropTop = trim, cropBottom = trim).clampedCrop()
                                        )
                                    } else {
                                        val keepW = (targetRatio / srcAspect).coerceIn(0.1f, 1f)
                                        val trim = ((1f - keepW) * 0.5f).coerceIn(0f, 0.45f)
                                        onUpdateTransform(
                                            eval.copy(cropLeft = trim, cropRight = trim, cropTop = 0f, cropBottom = 0f).clampedCrop()
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("crop_preset_${label.replace(":", "_")}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = label, style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                        }
                    }
                }

                KeyframeableSliderRow(
                    label = "Crop Left",
                    valueText = "${(eval.cropLeft * 100).toInt()}%",
                    value = eval.cropLeft,
                    valueRange = 0f..0.48f,
                    hasKeyframeHere = hasKfHere,
                    keyframeCount = clip.keyframes.size,
                    accentColor = colors.accent,
                    onValueChange = { onUpdateTransform(eval.copy(cropLeft = it).clampedCrop()) },
                    onToggleKeyframe = onToggleKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onResetValue = { onUpdateTransform(eval.copy(cropLeft = 0f)) },
                    testTagPrefix = "transform_crop_left"
                )
                KeyframeableSliderRow(
                    label = "Crop Right",
                    valueText = "${(eval.cropRight * 100).toInt()}%",
                    value = eval.cropRight,
                    valueRange = 0f..0.48f,
                    hasKeyframeHere = hasKfHere,
                    keyframeCount = clip.keyframes.size,
                    accentColor = colors.accent,
                    onValueChange = { onUpdateTransform(eval.copy(cropRight = it).clampedCrop()) },
                    onToggleKeyframe = onToggleKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onResetValue = { onUpdateTransform(eval.copy(cropRight = 0f)) },
                    testTagPrefix = "transform_crop_right"
                )
                KeyframeableSliderRow(
                    label = "Crop Top",
                    valueText = "${(eval.cropTop * 100).toInt()}%",
                    value = eval.cropTop,
                    valueRange = 0f..0.48f,
                    hasKeyframeHere = hasKfHere,
                    keyframeCount = clip.keyframes.size,
                    accentColor = colors.accent,
                    onValueChange = { onUpdateTransform(eval.copy(cropTop = it).clampedCrop()) },
                    onToggleKeyframe = onToggleKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onResetValue = { onUpdateTransform(eval.copy(cropTop = 0f)) },
                    testTagPrefix = "transform_crop_top"
                )
                KeyframeableSliderRow(
                    label = "Crop Bottom",
                    valueText = "${(eval.cropBottom * 100).toInt()}%",
                    value = eval.cropBottom,
                    valueRange = 0f..0.48f,
                    hasKeyframeHere = hasKfHere,
                    keyframeCount = clip.keyframes.size,
                    accentColor = colors.accent,
                    onValueChange = { onUpdateTransform(eval.copy(cropBottom = it).clampedCrop()) },
                    onToggleKeyframe = onToggleKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onResetValue = { onUpdateTransform(eval.copy(cropBottom = 0f)) },
                    testTagPrefix = "transform_crop_bottom"
                )
                KeyframeableSliderRow(
                    label = "Border Radius",
                    valueText = "${(eval.cropCornerRadius * 200).toInt()}%",
                    value = eval.cropCornerRadius,
                    valueRange = 0f..0.50f,
                    hasKeyframeHere = hasKfHere,
                    keyframeCount = clip.keyframes.size,
                    accentColor = colors.accent,
                    onValueChange = { onUpdateTransform(eval.copy(cropCornerRadius = it).clampedCrop()) },
                    onToggleKeyframe = onToggleKeyframe,
                    onPrevKeyframe = onPrevKeyframe,
                    onNextKeyframe = onNextKeyframe,
                    onResetValue = { onUpdateTransform(eval.copy(cropCornerRadius = 0f)) },
                    testTagPrefix = "transform_crop_corner_radius"
                )
            }
        }

        if (clip.type == MediaType.VIDEO || clip.isAnimatedGif) {
            SpeedCurveCard(
                clip = clip,
                accentColor = colors.accent,
                onUpdateSpeedCurve = onUpdateSpeedCurve,
                onCycleSpeed = onCycleSpeed
            )
        }
    }
}

@Composable
private fun KeyframeInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    onToggleAutoKeyframe: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onUpdateTransform: (ClipTransform) -> Unit,
    onResetTransform: () -> Unit,
    onSetKeyframeEase: (com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _ -> },
    onCycleSpeed: () -> Unit = {},
    onUpdateSpeedCurve: (Boolean, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _, _ -> }
) {
    val colors = LocalGradenColors.current
    val eval = TransformMath.evaluateAt(clip, playheadMs)
    val hasKfHere = TransformMath.hasKeyframeNear(clip, playheadMs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KeyframeInspectorStrip(
            clip = clip,
            playheadMs = playheadMs,
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onOpacityChange = { onUpdateTransform(eval.copy(opacity = it)) },
            onResetTransform = onResetTransform
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (clip.keyframes.isEmpty()) "No keyframes yet"
                else "${clip.keyframes.size} keyframe(s)",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoKeyframeToggleButton(
                    enabled = autoKeyframeEnabled,
                    accentColor = colors.accent,
                    onClick = onToggleAutoKeyframe,
                    testTag = "keyframe_auto_keyframe_toggle"
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (hasKfHere) colors.accentContainer else colors.card)
                        .border(0.8.dp, if (hasKfHere) colors.accent else colors.border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleKeyframe)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (hasKfHere) "Remove ◆" else "Add ◆",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasKfHere) colors.accent else colors.textPrimary
                    )
                }
            }
        }

        KeyframeableSliderRow(
            label = "Position X",
            valueText = "${(eval.offsetX * 1920).toInt()} px",
            value = eval.offsetX,
            valueRange = -0.8f..0.8f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(offsetX = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(offsetX = 0f)) },
            testTagPrefix = "kf_pos_x"
        )
        KeyframeableSliderRow(
            label = "Position Y",
            valueText = "${(eval.offsetY * 1080).toInt()} px",
            value = eval.offsetY,
            valueRange = -0.8f..0.8f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(offsetY = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(offsetY = 0f)) },
            testTagPrefix = "kf_pos_y"
        )
        KeyframeableSliderRow(
            label = "Scale",
            valueText = "${(eval.scale * 100).toInt()}%",
            value = eval.scale,
            valueRange = 0.15f..3.5f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(scale = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(scale = 1f)) },
            testTagPrefix = "kf_scale"
        )
        KeyframeableSliderRow(
            label = "Rotation",
            valueText = "${eval.rotationDeg.toInt()}°",
            value = eval.rotationDeg,
            valueRange = -180f..180f,
            hasKeyframeHere = hasKfHere,
            keyframeCount = clip.keyframes.size,
            accentColor = colors.accent,
            onValueChange = { onUpdateTransform(eval.copy(rotationDeg = it)) },
            onToggleKeyframe = onToggleKeyframe,
            onPrevKeyframe = onPrevKeyframe,
            onNextKeyframe = onNextKeyframe,
            onResetValue = { onUpdateTransform(eval.copy(rotationDeg = 0f)) },
            testTagPrefix = "kf_rotation"
        )

        val seg = TransformMath.segmentAt(clip, playheadMs)
        if (clip.keyframes.size >= 2) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel)
                    .border(0.8.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (seg != null) "Keyframe Interpolation Curve" else "Move playhead between two keyframes to edit curve",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary
                )
                CurveCatalogAndBezierEditor(
                    ease = seg?.first?.ease ?: com.example.model.KeyframeEase.LINEAR,
                    curvePoints = seg?.first?.curvePoints,
                    bezier = seg?.first?.bezier,
                    accentColor = colors.accent,
                    enabled = seg != null,
                    allowOvershoot = true,
                    showPresetStrip = true,
                    onApply = onSetKeyframeEase,
                    testTagPrefix = "inspector_ease"
                )
            }
        }

        if (clip.type == MediaType.VIDEO || clip.isAnimatedGif) {
            SpeedCurveCard(
                clip = clip,
                accentColor = colors.accent,
                onUpdateSpeedCurve = onUpdateSpeedCurve,
                onCycleSpeed = onCycleSpeed
            )
        }
    }
}

@Composable
private fun GLTransitionInspectorPane(
    clip: TimelineClip,
    isGridMode: Boolean = true,
    onToggleGridMode: () -> Unit = {},
    onSetTransition: (ClipTransition?, Boolean) -> Unit
) {
    val colors = LocalGradenColors.current
    val isAudio = clip.type == MediaType.AUDIO
    var isOutMode by remember(clip.id) { mutableStateOf(false) }
    var transitionGroup by remember(clip.id) { mutableStateOf("All") }
    val activeSlot = if (isOutMode) clip.transitionOut else clip.transitionIn
    val defaultAudioType = if (isAudio) AudioTransitionType.NONE else AudioTransitionType.CROSSFADE
    val current = activeSlot ?: ClipTransition(type = GLTransitionType.NONE, audioType = defaultAudioType)
    val slotConfigured = if (isAudio) current.audioType != AudioTransitionType.NONE else current.type != GLTransitionType.NONE || current.audioType != AudioTransitionType.NONE

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header + In / Out Transition Slot Switcher + Grid/List Mode Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.width(124.dp)
            ) {
                SegmentedPill(
                    label = if (clip.transitionIn != null) "In •" else "In",
                    selected = !isOutMode,
                    accentColor = if (isAudio) colors.audioGreen else colors.accent,
                    onClick = { isOutMode = false },
                    modifier = Modifier.weight(1f),
                    testTag = "transition_mode_in"
                )
                SegmentedPill(
                    label = if (clip.transitionOut != null) "Out •" else "Out",
                    selected = isOutMode,
                    accentColor = if (isAudio) colors.audioGreen else colors.accent,
                    onClick = { isOutMode = true },
                    modifier = Modifier.weight(1f),
                    testTag = "transition_mode_out"
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isAudio) {
                        "Audio ${if (isOutMode) "Out" else "In"} · ${current.audioType.displayName}"
                    } else {
                        "${if (isOutMode) "Out" else "In"} · ${current.type.displayName}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isAudio) colors.audioGreen else colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.panel)
                        .border(0.6.dp, colors.border, RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleGridMode)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("transition_view_mode_toggle")
                ) {
                    Icon(
                        imageVector = if (isGridMode) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
                        contentDescription = if (isGridMode) "Switch to List view" else "Switch to Grid view",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        if (slotConfigured) {
            val maxTrMs = (clip.durationMs / 2L).coerceAtLeast(400L).toFloat()
            LabeledSliderRow(
                label = "Duration",
                valueText = formatDurationShort(current.durationMs),
                value = current.durationMs.toFloat().coerceIn(200f, maxTrMs),
                valueRange = 200f..maxTrMs,
                onValueChange = { ms -> onSetTransition(current.copy(durationMs = ms.toLong()), isOutMode) },
                accentColor = if (isAudio) colors.audioGreen else colors.accent
            )
            if (!isAudio && current.type == GLTransitionType.DIRECTIONAL_WIPE) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f to "Right", 90f to "Down", 180f to "Left", -90f to "Up").forEach { (ang, lbl) ->
                        val active = kotlin.math.abs(current.angleDeg - ang) < 1f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.accentContainer else colors.card)
                                .border(0.6.dp, if (active) colors.accent else colors.border, RoundedCornerShape(8.dp))
                                .clickable { onSetTransition(current.copy(angleDeg = ang), isOutMode) }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, style = MaterialTheme.typography.labelSmall, color = if (active) colors.accent else colors.textPrimary)
                        }
                    }
                }
            }
        }

        if (isAudio) {
            // Audio Transitions in full dark Studio Grid or List cards matching Visual Transitions
            if (isGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(AudioTransitionType.entries, key = { it.name }) { aType ->
                        val sel = current.audioType == aType
                        val cardTint = audioTransitionColor(aType)
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) colors.audioGreenContainer else colors.panel)
                                .border(
                                    width = if (sel) 1.3.dp else 0.6.dp,
                                    color = if (sel) colors.audioGreen else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (aType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                audioType = aType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(10.dp)
                                .testTag("audio_transition_${aType.name.lowercase()}"),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(cardTint.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = audioTransitionIcon(aType),
                                        contentDescription = aType.displayName,
                                        tint = if (sel) colors.audioGreen else cardTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = if (isOutMode) "OUT" else "IN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) colors.audioGreen else colors.textMuted
                                )
                            }
                            Text(
                                text = aType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) colors.audioGreen else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = aType.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(AudioTransitionType.entries, key = { it.name }) { aType ->
                        val sel = current.audioType == aType
                        val cardTint = audioTransitionColor(aType)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) colors.audioGreenContainer else colors.panel)
                                .border(
                                    width = if (sel) 1.3.dp else 0.6.dp,
                                    color = if (sel) colors.audioGreen else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (aType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                audioType = aType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("audio_transition_${aType.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(cardTint.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = audioTransitionIcon(aType),
                                    contentDescription = aType.displayName,
                                    tint = if (sel) colors.audioGreen else cardTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = aType.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (sel) colors.audioGreen else colors.textPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = aType.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (sel) "Active" else "Apply",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) colors.audioGreen else colors.textMuted
                            )
                        }
                    }
                }
            }
        } else {
            // Audio Curve quick chips on Video clips + GL Visual Transitions Grid/List
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AudioTransitionType.entries.forEach { aType ->
                    val sel = current.audioType == aType
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) colors.audioGreenContainer else colors.card)
                            .border(
                                width = if (sel) 1.2.dp else 0.6.dp,
                                color = if (sel) colors.audioGreen else colors.borderSubtle,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onSetTransition(
                                    current.copy(
                                        audioType = aType,
                                        durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                    ),
                                    isOutMode
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("audio_transition_${aType.name.lowercase()}")
                    ) {
                        Text(
                            text = aType.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sel) colors.audioGreen else colors.textPrimary
                        )
                    }
                }
            }

            // Category filter chips (graden-style): All + transition categories.
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("All") + GLTransitionType.entries.map { it.category }.distinct()).forEach { g ->
                    val sel = transitionGroup == g
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) colors.accent else colors.card)
                            .clickable { transitionGroup = g }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("transition_group_${g.lowercase()}")
                    ) {
                        Text(
                            g,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (sel) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
                        )
                    }
                }
            }

            if (isGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(GLTransitionType.entries.filter { transitionGroup == "All" || it.category == transitionGroup }, key = { it.name }) { trType ->
                        val selected = current.type == trType
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.accentContainer else colors.panel)
                                .border(
                                    width = if (selected) 1.3.dp else 0.6.dp,
                                    color = if (selected) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (trType == GLTransitionType.NONE && current.audioType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                type = trType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(10.dp)
                                .testTag("gl_transition_${trType.shaderName}"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (trType == GLTransitionType.NONE) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CompareArrows,
                                        contentDescription = trType.displayName,
                                        tint = if (selected) colors.accent else colors.clipBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                TransitionMiniature(
                                    type = trType,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .testTag("gl_transition_preview_${trType.shaderName}")
                                )
                            }
                            Text(
                                text = trType.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.accent else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(GLTransitionType.entries, key = { it.name }) { trType ->
                        val selected = current.type == trType
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.accentContainer else colors.panel)
                                .border(
                                    width = if (selected) 1.3.dp else 0.6.dp,
                                    color = if (selected) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (trType == GLTransitionType.NONE && current.audioType == AudioTransitionType.NONE) {
                                        onSetTransition(null, isOutMode)
                                    } else {
                                        onSetTransition(
                                            current.copy(
                                                type = trType,
                                                durationMs = current.durationMs.coerceIn(250L, (clip.durationMs / 2).coerceAtLeast(300L))
                                            ),
                                            isOutMode
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("gl_transition_${trType.shaderName}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CompareArrows,
                                    contentDescription = trType.displayName,
                                    tint = if (selected) colors.accent else colors.clipBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = trType.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.accent else colors.textPrimary
                                )
                            }
                            Text(
                                text = trType.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) colors.accent else colors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun audioTransitionIcon(type: AudioTransitionType): ImageVector = when (type) {
    AudioTransitionType.NONE -> Icons.AutoMirrored.Rounded.VolumeOff
    AudioTransitionType.CROSSFADE -> Icons.Rounded.CompareArrows
    AudioTransitionType.EQUAL_POWER -> Icons.Rounded.GraphicEq
    AudioTransitionType.EXP_FADE -> Icons.AutoMirrored.Rounded.VolumeUp
    AudioTransitionType.TAPE_STOP -> Icons.Rounded.Speed
    AudioTransitionType.FILTER_SWEEP -> Icons.Rounded.Waves
    AudioTransitionType.ECHO_OUT -> Icons.Rounded.AutoAwesome
}

private fun audioTransitionColor(type: AudioTransitionType): Color = when (type) {
    AudioTransitionType.NONE -> Color(0xFF94A3B8)
    AudioTransitionType.CROSSFADE -> Color(0xFF22C55E)
    AudioTransitionType.EQUAL_POWER -> Color(0xFF38BDF8)
    AudioTransitionType.EXP_FADE -> Color(0xFF10B981)
    AudioTransitionType.TAPE_STOP -> Color(0xFFF59E0B)
    AudioTransitionType.FILTER_SWEEP -> Color(0xFF8B5CF6)
    AudioTransitionType.ECHO_OUT -> Color(0xFFEC4899)
}

@Composable
internal fun SegmentedPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accentColor.copy(alpha = 0.22f) else colors.card)
            .border(
                width = if (selected) 1.dp else 0.5.dp,
                color = if (selected) accentColor else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accentColor else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AutoKeyframeToggleButton(
    enabled: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) accentColor.copy(alpha = 0.22f) else colors.panel)
            .border(
                width = if (enabled) 1.dp else 0.7.dp,
                color = if (enabled) accentColor else colors.border,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Diamond,
            contentDescription = "Auto Keyframe",
            tint = if (enabled) accentColor else colors.textSecondary,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = if (enabled) "Auto On" else "Auto",
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) accentColor else colors.textSecondary
        )
    }
}

@Composable
private fun ClipPreviewRangeScrubberBar(
    clip: TimelineClip,
    playheadMs: Long,
    isPlaying: Boolean,
    accentColor: Color,
    activeRangeEffect: ClipEffect?,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onUpdateEffectRange: (String, Long, Long) -> Unit
) {
    val colors = LocalGradenColors.current
    val maxDurF = clip.durationMs.coerceAtLeast(400L).toFloat()
    val localMs = TransformMath.clampClipLocalMs(clip, playheadMs)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(0.7.dp, colors.border, CircleShape)
                    .clickable(onClick = onTogglePlay)
                    .testTag("inspector_clip_play_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play clip preview",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = formatDurationShort(localMs),
                style = MaterialTheme.typography.labelSmall,
                color = accentColor
            )
            Slider(
                value = localMs.toFloat().coerceIn(0f, maxDurF),
                onValueChange = { posF ->
                    onSeek(TransformMath.clipScrubToTimelineMs(clip, posF.toLong()))
                },
                valueRange = 0f..maxDurF,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = colors.border
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
                    .testTag("inspector_clip_scrubber_slider")
            )
            Text(
                text = formatDurationShort(clip.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
        }

        if (activeRangeEffect != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Range",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                RangeSlider(
                    value = activeRangeEffect.rangeStartMs.toFloat().coerceIn(0f, maxDurF)..
                        activeRangeEffect.rangeEndMs.toFloat().coerceIn(0f, maxDurF),
                    onValueChange = { range ->
                        onUpdateEffectRange(
                            activeRangeEffect.id,
                            range.start.toLong(),
                            range.endInclusive.toLong()
                        )
                    },
                    valueRange = 0f..maxDurF,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor.copy(alpha = 0.75f),
                        inactiveTrackColor = colors.borderSubtle
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .testTag("inspector_active_effect_range_slider")
                )
                Text(
                    text = "${formatDurationShort(activeRangeEffect.rangeStartMs)}–${formatDurationShort(activeRangeEffect.rangeEndMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun KeyframeableSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    hasKeyframeHere: Boolean,
    keyframeCount: Int,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onResetValue: (() -> Unit)? = null,
    testTagPrefix: String
) {
    val colors = LocalGradenColors.current
    var showEditDialog by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf("") }

    if (showEditDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Set $label", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    singleLine = true,
                    label = { Text("Custom Value") },
                    modifier = Modifier.fillMaxWidth().testTag("${testTagPrefix}_custom_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEditDialog = false
                        textInput.toFloatOrNull()?.let { v ->
                            onValueChange(v)
                        }
                    }
                ) {
                    Text("Apply", color = accentColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            },
            containerColor = colors.panel
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: label + value readout
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            textInput = value.toString()
                            showEditDialog = true
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("${testTagPrefix}_value_text")
                )
            }
            // Right: [ < ] [ ◆ + Key ] [ > ] [ ↻ ] matching Opacity bar style
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous keyframe",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onPrevKeyframe)
                        .testTag("${testTagPrefix}_kf_prev")
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (hasKeyframeHere) colors.accentContainer else colors.panel)
                        .border(
                            0.7.dp,
                            if (hasKeyframeHere) accentColor else colors.border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(onClick = onToggleKeyframe)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                        .testTag("${testTagPrefix}_kf_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Diamond,
                        contentDescription = "Toggle keyframe",
                        tint = if (hasKeyframeHere) accentColor else colors.textSecondary,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = if (hasKeyframeHere) "Keyed" else if (keyframeCount > 0) "Key ($keyframeCount)" else "+ Key",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasKeyframeHere) accentColor else colors.textPrimary
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Next keyframe",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onNextKeyframe)
                        .testTag("${testTagPrefix}_kf_next")
                )
                if (onResetValue != null) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = "Reset $label",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onResetValue)
                    )
                }
            }
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .testTag("${testTagPrefix}_slider")
        )
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChange: (Float) -> Unit,
    accentColor: Color
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Text(text = valueText, style = MaterialTheme.typography.labelSmall, color = accentColor)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.border
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        )
    }
}

private fun effectIcon(type: EffectType): ImageVector = when (type) {
    EffectType.DRIFT_BLUR -> Icons.Rounded.BlurOn
    EffectType.CINEMA_DOF -> Icons.Rounded.CenterFocusStrong
    EffectType.GLOW -> Icons.Rounded.Flare
    EffectType.VIGNETTE -> Icons.Rounded.Vignette
    EffectType.FILM_GRAIN -> Icons.Rounded.Grain
    EffectType.CHROMATIC -> Icons.Rounded.Camera
    EffectType.ZOOM_DRIFT -> Icons.Rounded.ZoomIn
    EffectType.SHARPEN -> Icons.Rounded.AutoFixHigh
    EffectType.CHROMA_KEY -> Icons.Rounded.Colorize
    EffectType.GLITCH_VHS -> Icons.Rounded.Tv
    EffectType.RADIAL_BLUR -> Icons.Rounded.BlurCircular
    EffectType.PIXELATE -> Icons.Rounded.GridOn
    EffectType.MIRROR_FLIP -> Icons.Rounded.Flip
    EffectType.POSTERIZE -> Icons.Rounded.Contrast
    EffectType.MOTION_BLUR -> Icons.Rounded.BlurOn
    EffectType.ECHO_TRAIL -> Icons.Rounded.BlurCircular
    EffectType.LIGHT_RAYS -> Icons.Rounded.Flare
    EffectType.LENS_FLARE -> Icons.Rounded.Flare
    EffectType.DISPLACEMENT -> Icons.Rounded.Waves
    EffectType.HALATION -> Icons.Rounded.AutoAwesome
    EffectType.CAMERA_SHAKE -> Icons.Rounded.Tv
    EffectType.LIGHT_WRAP -> Icons.Rounded.AutoFixHigh
    EffectType.EDGE_COLOR_MATCH -> Icons.Rounded.Colorize
    EffectType.DROP_SHADOW -> Icons.Rounded.Layers
    EffectType.EQ_PARAMETRIC -> Icons.Rounded.Equalizer
    EffectType.NOISE_REDUCTION -> Icons.Rounded.NoiseControlOff
    EffectType.NOISE_GATE -> Icons.Rounded.NoiseControlOff
    EffectType.VOICE_ISOLATION -> Icons.Rounded.RecordVoiceOver
    EffectType.REMOVE_SILENCE -> Icons.Rounded.GraphicEq
    EffectType.COMPRESSOR -> Icons.Rounded.Compress
    EffectType.LIMITER -> Icons.Rounded.Tune
    EffectType.DE_ESS -> Icons.Rounded.Equalizer
    EffectType.AUTO_DUCK -> Icons.Rounded.SurroundSound
    EffectType.AUDIO_REVERB -> Icons.Rounded.AutoAwesome
    EffectType.AUDIO_ECHO -> Icons.Rounded.GraphicEq
    EffectType.DE_REVERB -> Icons.Rounded.NoiseControlOff
    EffectType.CHORUS -> Icons.Rounded.Waves
    EffectType.FLANGER -> Icons.Rounded.Waves
    EffectType.PHASER -> Icons.Rounded.Waves
    EffectType.SATURATION -> Icons.Rounded.Flare
    EffectType.STEREO_WIDENER -> Icons.Rounded.SurroundSound
    EffectType.TRANSIENT_SHAPER -> Icons.Rounded.Compress
    EffectType.PITCH_SHIFTER -> Icons.Rounded.Tune
    EffectType.AUDIO_FADE -> Icons.Rounded.OpenWith
}

private fun effectBadgeColor(type: EffectType): Color = when (type) {
    EffectType.NOISE_REDUCTION, EffectType.VOICE_ISOLATION, EffectType.NOISE_GATE, EffectType.DE_REVERB -> Color(0xFF06B6D4)
    EffectType.COMPRESSOR, EffectType.LIMITER, EffectType.TRANSIENT_SHAPER -> Color(0xFF8B5CF6)
    EffectType.AUDIO_REVERB, EffectType.AUDIO_ECHO, EffectType.CHORUS -> Color(0xFF3B82F6)
    EffectType.FLANGER, EffectType.PHASER, EffectType.STEREO_WIDENER -> Color(0xFF0EA5E9)
    EffectType.EQ_PARAMETRIC, EffectType.AUTO_DUCK, EffectType.DE_ESS -> Color(0xFF22C55E)
    EffectType.SATURATION, EffectType.PITCH_SHIFTER -> Color(0xFFF97316)
    EffectType.REMOVE_SILENCE, EffectType.AUDIO_FADE -> Color(0xFF10B981)
    EffectType.CINEMA_DOF, EffectType.DRIFT_BLUR, EffectType.RADIAL_BLUR -> Color(0xFFFF9100)
    EffectType.GLOW, EffectType.VIGNETTE -> Color(0xFFF59E0B)
    EffectType.CHROMATIC, EffectType.SHARPEN, EffectType.GLITCH_VHS -> Color(0xFFEC4899)
    EffectType.FILM_GRAIN, EffectType.ZOOM_DRIFT, EffectType.MIRROR_FLIP -> Color(0xFF6366F1)
    EffectType.CHROMA_KEY -> Color(0xFF22C55E)
    EffectType.PIXELATE, EffectType.POSTERIZE -> Color(0xFF14B8A6)
    EffectType.MOTION_BLUR, EffectType.ECHO_TRAIL -> Color(0xFF38BDF8)
    EffectType.LIGHT_RAYS, EffectType.LENS_FLARE, EffectType.HALATION -> Color(0xFFFBBF24)
    EffectType.DISPLACEMENT, EffectType.CAMERA_SHAKE -> Color(0xFFF472B6)
    EffectType.LIGHT_WRAP, EffectType.EDGE_COLOR_MATCH -> Color(0xFF34D399)
    EffectType.DROP_SHADOW -> Color(0xFF64748B)
}

private fun presetsForEffect(type: EffectType): List<EffectPreset> {
    val presets = when {
        type.isAudioEffect -> DspAudioEngine.presetsForEffect(type).map { (name, vals) ->
            EffectPreset(name, vals.first, vals.second, vals.third)
        }
        type == EffectType.SHARPEN -> listOf(
            EffectPreset("Subtle", 0.35f, 0.25f, 0.12f),
            EffectPreset("Crisp", 0.60f, 0.42f, 0.18f),
            EffectPreset("Detail Pop", 0.78f, 0.55f, 0.10f),
            EffectPreset("Ultra Sharp", 0.95f, 0.72f, 0.05f)
        )
        type == EffectType.DROP_SHADOW -> listOf(
            EffectPreset("Subtle", 0.35f, 0.28f, 0.14f),
            EffectPreset("Studio", 0.58f, 0.46f, 0.28f),
            EffectPreset("Floating", 0.68f, 0.72f, 0.48f),
            EffectPreset("Deep Drop", 0.88f, 0.58f, 0.66f),
            EffectPreset("Crisp Offset", 0.92f, 0.05f, 0.35f)
        )
        else -> listOf(
            EffectPreset("Subtle", 0.30f, 0.40f, 0.30f),
            EffectPreset("Cinema", 0.58f, 0.55f, 0.45f),
            EffectPreset("Studio", 0.75f, 0.65f, 0.50f),
            EffectPreset("Dramatic", 0.90f, 0.78f, 0.65f)
        )
    }
    return listOf(EffectPreset("None", 0f, 0f, 0f)) + presets
}

/**
 * Live miniature of a transition, looping: the two bundled photos (outgoing → incoming)
 * shaped by the geometric approximation of the transition (`TransitionPreview.looks`),
 * mirroring the reference picker's tiles. The real shader runs at rest and in export;
 * this shows the movement so the choice can be made visually.
 */
@Composable
private fun TransitionMiniature(
    type: GLTransitionType,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val fromImg = remember { decodeTransitionPhoto(context, com.example.R.drawable.transition_preview_a) }
    val toImg = remember { decodeTransitionPhoto(context, com.example.R.drawable.transition_preview_b) }
    val loop = androidx.compose.animation.core.rememberInfiniteTransition(label = type.shaderName)
    val progress by loop.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.keyframes {
                durationMillis = 1900
                0f at 350
                1f at 1450
            }
        ),
        label = "progress"
    )
    androidx.compose.foundation.Canvas(modifier = modifier.aspectRatio(16f / 10f)) {
        val (fromLook, toLook) = com.example.engine.TransitionPreview.looks(type, progress)
        drawRect(color = androidx.compose.ui.graphics.Color(if (toLook.backdrop != 0) toLook.backdrop else 0xFF0B0C10.toInt()))
        val order = if (toLook.onTop || fromLook.onTop) {
            listOf(toImg to toLook, fromImg to fromLook)
        } else {
            listOf(fromImg to fromLook, toImg to toLook)
        }
        for ((img, look) in order) {
            if (img == null) continue
            withTransform({
                translate(look.tx * size.width, look.ty * size.height)
                rotate(look.rot)
                scale(look.sx, look.sy)
            }) {
                val mask = androidx.compose.ui.graphics.Path().apply {
                    if (look.circle >= 0f) {
                        val r = look.circle * size.height / 2f
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                androidx.compose.ui.geometry.Offset(size.width / 2 - r, size.height / 2 - r),
                                androidx.compose.ui.geometry.Size(r * 2, r * 2)
                            )
                        )
                    } else {
                        addRect(
                            androidx.compose.ui.geometry.Rect(
                                look.left * size.width, look.top * size.height,
                                look.right * size.width, look.bottom * size.height
                            )
                        )
                    }
                }
                clipPath(mask) {
                    drawImage(
                        image = img,
                        dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        alpha = look.alpha.coerceIn(0f, 1f),
                        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                    )
                }
            }
        }
    }
}

private fun decodeTransitionPhoto(
    context: android.content.Context,
    resId: Int
): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
    val bmp = android.graphics.BitmapFactory.decodeResource(context.resources, resId, opts) ?: return null
    bmp.asImageBitmap()
}.getOrNull()

/**
 * Visual card previewing a curated effect preset directly on top of the bundled transition example
 * photo assets (`transition_preview_a` / `transition_preview_b`), styled with live tint, contrast,
 * saturation, glow, RGB split, scanlines, grain, pixel grid, edge ink, and vignette hints.
 */
@Composable
private fun EffectPresetPreviewCard(
    preset: com.example.engine.VisualEffectPreset,
    isApplied: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalGradenColors.current
    val resId = if (preset.preview.useAltPreviewImage) {
        com.example.R.drawable.transition_preview_b
    } else {
        com.example.R.drawable.transition_preview_a
    }
    val previewImg = remember(resId) { decodeTransitionPhoto(context, resId) }
    val style = preset.preview

    // Downsampled pixelated image copy for Arcade / 8-Bit presets
    val pixelatedImg = remember(previewImg, style.mode, style.pixelBlocks) {
        if (style.mode == com.example.engine.PreviewRenderMode.PIXELATE && previewImg != null) {
            runCatching {
                val srcBmp = android.graphics.Bitmap.createBitmap(
                    previewImg.width, previewImg.height, android.graphics.Bitmap.Config.ARGB_8888
                )
                val px = IntArray(previewImg.width * previewImg.height)
                previewImg.readPixels(px, 0, previewImg.width, previewImg.height, 0, 0)
                srcBmp.setPixels(px, 0, previewImg.width, 0, 0, previewImg.width, previewImg.height)
                val cols = style.pixelBlocks.coerceIn(8, 32)
                val rows = (cols * previewImg.height / previewImg.width.coerceAtLeast(1)).coerceIn(6, 24)
                val tiny = android.graphics.Bitmap.createScaledBitmap(srcBmp, cols, rows, true)
                val blocky = android.graphics.Bitmap.createScaledBitmap(tiny, previewImg.width, previewImg.height, false)
                tiny.recycle()
                srcBmp.recycle()
                blocky.asImageBitmap()
            }.getOrNull()
        } else null
    }

    // Soft-blurred image copy for Blur / DOF / Dream presets (works on all API levels 24+)
    val blurredImg = remember(previewImg, style.mode) {
        val wantsBlur = style.mode == com.example.engine.PreviewRenderMode.SOFT_BLUR ||
            style.mode == com.example.engine.PreviewRenderMode.DOF_SPOT ||
            style.mode == com.example.engine.PreviewRenderMode.RADIAL_ZOOM
        if (wantsBlur && previewImg != null) {
            runCatching {
                val srcBmp = android.graphics.Bitmap.createBitmap(
                    previewImg.width, previewImg.height, android.graphics.Bitmap.Config.ARGB_8888
                )
                val px = IntArray(previewImg.width * previewImg.height)
                previewImg.readPixels(px, 0, previewImg.width, previewImg.height, 0, 0)
                srcBmp.setPixels(px, 0, previewImg.width, 0, 0, previewImg.width, previewImg.height)
                val tiny = android.graphics.Bitmap.createScaledBitmap(srcBmp, 24, 15, true)
                val soft = android.graphics.Bitmap.createScaledBitmap(tiny, previewImg.width, previewImg.height, true)
                tiny.recycle()
                srcBmp.recycle()
                soft.asImageBitmap()
            }.getOrNull()
        } else null
    }

    val colorFilter = remember(
        style.saturation, style.contrast, style.brightness,
        style.rGain, style.gGain, style.bGain
    ) {
        val cm = androidx.compose.ui.graphics.ColorMatrix().apply {
            setToSaturation(style.saturation)
        }
        val c = style.contrast
        val t = (1f - c) * 127.5f + style.brightness * 255f
        val gradeArr = floatArrayOf(
            c * style.rGain, 0f, 0f, 0f, t,
            0f, c * style.gGain, 0f, 0f, t,
            0f, 0f, c * style.bGain, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
        cm.timesAssign(androidx.compose.ui.graphics.ColorMatrix(gradeArr))
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(cm)
    }

    val redChannelFilter = remember {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix(
                floatArrayOf(
                    1.2f, 0f, 0f, 0f, 0f,
                    0f, 0.1f, 0f, 0f, 0f,
                    0f, 0f, 0.1f, 0f, 0f,
                    0f, 0f, 0f, 0.65f, 0f
                )
            )
        )
    }
    val cyanChannelFilter = remember {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix(
                floatArrayOf(
                    0.1f, 0f, 0f, 0f, 0f,
                    0f, 1.15f, 0f, 0f, 0f,
                    0f, 0f, 1.25f, 0f, 0f,
                    0f, 0f, 0f, 0.65f, 0f
                )
            )
        )
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isApplied) colors.cardHigh else colors.panel)
            .border(
                width = if (isApplied) 1.5.dp else 0.7.dp,
                color = if (isApplied) accentColor else colors.borderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .testTag("effect_preset_card_${preset.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(Color(0xFF0C0D12))
        ) {
            val baseImg = when (style.mode) {
                com.example.engine.PreviewRenderMode.PIXELATE -> pixelatedImg ?: previewImg
                com.example.engine.PreviewRenderMode.SOFT_BLUR -> blurredImg ?: previewImg
                else -> previewImg
            }
            if (baseImg != null) {
                if (style.mode == com.example.engine.PreviewRenderMode.MIRROR_SPLIT) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        androidx.compose.foundation.Image(
                            bitmap = baseImg,
                            contentDescription = preset.name,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            colorFilter = colorFilter,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        androidx.compose.foundation.Image(
                            bitmap = baseImg,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            colorFilter = colorFilter,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer { scaleX = -1f }
                        )
                    }
                } else {
                    androidx.compose.foundation.Image(
                        bitmap = baseImg,
                        contentDescription = preset.name,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // True offset RGB ghost layers for Glitch / RGB Split cards
                if (style.mode == com.example.engine.PreviewRenderMode.RGB_SPLIT ||
                    style.mode == com.example.engine.PreviewRenderMode.VHS_GLITCH
                ) {
                    androidx.compose.foundation.Image(
                        bitmap = baseImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        colorFilter = redChannelFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = -8f
                                alpha = 0.52f
                            }
                    )
                    androidx.compose.foundation.Image(
                        bitmap = baseImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        colorFilter = cyanChannelFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = 8f
                                alpha = 0.52f
                            }
                    )
                }

                // Focused sharp center over blurred surround for DOF
                if (style.mode == com.example.engine.PreviewRenderMode.DOF_SPOT && blurredImg != null) {
                    androidx.compose.foundation.Image(
                        bitmap = blurredImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.85f }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(androidx.compose.foundation.shape.GenericShape { sz, _ ->
                                val r = minOf(sz.width, sz.height) * 0.38f
                                addOval(
                                    androidx.compose.ui.geometry.Rect(
                                        sz.width * 0.5f - r, sz.height * 0.5f - r,
                                        sz.width * 0.5f + r, sz.height * 0.5f + r
                                    )
                                )
                            })
                    ) {
                        androidx.compose.foundation.Image(
                            bitmap = baseImg,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Layered zoom-streak rings for Radial Speed Blur
                if (style.mode == com.example.engine.PreviewRenderMode.RADIAL_ZOOM && blurredImg != null) {
                    for (sc in listOf(1.12f, 1.24f)) {
                        androidx.compose.foundation.Image(
                            bitmap = blurredImg,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                scaleX = sc
                                scaleY = sc
                                alpha = 0.34f
                            }
                        )
                    }
                }
            }

            // Duotone / diagonal split tint for Neon & Teal/Orange looks
            if (style.mode == com.example.engine.PreviewRenderMode.DUOTONE_NEON && style.tintAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                colors = listOf(
                                    Color(style.tintHex).copy(alpha = style.tintAlpha),
                                    Color(style.secondaryTintHex).copy(alpha = style.secondaryTintAlpha)
                                )
                            )
                        )
                )
            } else if (style.tintAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(style.tintHex).copy(alpha = style.tintAlpha))
                )
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                // Light leak flare wedge for Super 8 & Film Halation
                if (style.mode == com.example.engine.PreviewRenderMode.LIGHT_LEAK && style.secondaryTintAlpha > 0f) {
                    drawRect(
                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                            colors = listOf(
                                Color(style.secondaryTintHex).copy(alpha = style.secondaryTintAlpha * 1.4f),
                                Color.Transparent,
                                Color(style.secondaryTintHex).copy(alpha = style.secondaryTintAlpha * 0.6f)
                            )
                        )
                    )
                }
                // Horizontal glitch tear bars for VHS/Data Glitch
                if (style.mode == com.example.engine.PreviewRenderMode.VHS_GLITCH) {
                    drawRect(
                        color = Color(0x6600E5FF),
                        topLeft = Offset(0f, size.height * 0.24f),
                        size = androidx.compose.ui.geometry.Size(size.width * 0.45f, 4f)
                    )
                    drawRect(
                        color = Color(0x66FF1744),
                        topLeft = Offset(size.width * 0.52f, size.height * 0.62f),
                        size = androidx.compose.ui.geometry.Size(size.width * 0.48f, 5f)
                    )
                    drawRect(
                        color = Color.White.copy(alpha = 0.28f),
                        topLeft = Offset(0f, size.height * 0.78f),
                        size = androidx.compose.ui.geometry.Size(size.width, 2.5f)
                    )
                }
                if (style.hasScanlines) {
                    var y = 3f
                    while (y < size.height) {
                        drawLine(
                            color = Color.Black.copy(alpha = 0.3f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.1f
                        )
                        y += 4f
                    }
                }
                // Halftone dot pattern for Comic & Manga cards
                if (style.mode == com.example.engine.PreviewRenderMode.COMIC_HALFTONE ||
                    style.mode == com.example.engine.PreviewRenderMode.MANGA_INK
                ) {
                    val step = 7f
                    var y = step * 0.5f
                    while (y < size.height) {
                        var x = step * 0.5f
                        while (x < size.width) {
                            drawCircle(
                                color = Color.Black.copy(
                                    alpha = if (style.mode == com.example.engine.PreviewRenderMode.MANGA_INK) 0.28f else 0.18f
                                ),
                                radius = 1.25f,
                                center = Offset(x, y)
                            )
                            x += step
                        }
                        y += step
                    }
                }
                if (style.hasPixelate) {
                    val step = size.width / style.pixelBlocks.coerceAtLeast(8)
                    var x = step
                    while (x < size.width) {
                        drawLine(Color.Black.copy(alpha = 0.22f), Offset(x, 0f), Offset(x, size.height), 0.7f)
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(Color.Black.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), 0.7f)
                        y += step
                    }
                }
                if (style.hasGrain) {
                    val rng = kotlin.random.Random(preset.id.hashCode())
                    repeat(85) {
                        val gx = rng.nextFloat() * size.width
                        val gy = rng.nextFloat() * size.height
                        drawCircle(
                            color = if (it % 2 == 0) Color.White.copy(alpha = 0.36f) else Color.Black.copy(alpha = 0.34f),
                            radius = 1.35f,
                            center = Offset(gx, gy)
                        )
                    }
                }
                if (style.glowAlpha > 0f) {
                    drawCircle(
                        brush = androidx.compose.ui.graphics.Brush.radialGradient(
                            colors = listOf(
                                Color(style.glowColorHex).copy(alpha = style.glowAlpha),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.45f),
                            radius = maxOf(size.width, size.height) * 0.6f
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        radius = maxOf(size.width, size.height) * 0.6f
                    )
                }
                if (style.vignetteAlpha > 0f) {
                    drawRect(
                        brush = androidx.compose.ui.graphics.Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = style.vignetteAlpha)
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            radius = maxOf(size.width, size.height) * 0.6f
                        )
                    )
                }
                if (style.hasEdgeLines) {
                    drawRect(
                        color = if (style.mode == com.example.engine.PreviewRenderMode.MANGA_INK) Color.Black else Color(0xCCFFFFFF),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
                if (style.hasLetterbox) {
                    val barH = size.height * 0.13f
                    drawRect(Color.Black, Offset(0f, 0f), androidx.compose.ui.geometry.Size(size.width, barH))
                    drawRect(Color.Black, Offset(0f, size.height - barH), androidx.compose.ui.geometry.Size(size.width, barH))
                }
                if (style.mode == com.example.engine.PreviewRenderMode.MIRROR_SPLIT) {
                    drawLine(
                        color = Color(0xCC00E5FF),
                        start = Offset(size.width * 0.5f, 0f),
                        end = Offset(size.width * 0.5f, size.height),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
            }
            // Badge pill in top-right corner
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = preset.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isApplied) accentColor else Color.White
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
            Text(
                text = preset.name,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = if (isApplied) accentColor else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${preset.effects.size} FX · ${preset.category.label}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1
            )
        }
    }
}
