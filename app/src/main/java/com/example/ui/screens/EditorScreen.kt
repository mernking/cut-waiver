package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.AudioInspectorSubTab
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.EffectType
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.SocialAspectPreset
import com.example.model.TimelineClip
import com.example.model.TrackCategory
import com.example.ui.components.InspectorWorkspacePanel
import com.example.ui.components.MediaBinPanel
import com.example.ui.components.MultiTrackTimeline
import com.example.ui.components.NewProjectSetupDialog
import com.example.ui.components.PreviewViewport
import com.example.ui.components.TimelineDropMetrics
import com.example.ui.components.TransportBar
import com.example.ui.theme.LocalGradenColors
import com.example.viewmodel.EditorUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    uiState: EditorUiState,
    previewBitmap: Bitmap?,
    isWideLayout: Boolean,
    onOpenColorGrade: () -> Unit,
    onOpenExport: () -> Unit,
    onImportVisualMedia: () -> Unit,
    onImportAudio: () -> Unit,
    onTogglePlay: () -> Unit,
    onExitToHome: () -> Unit,
    onStepFrames: (Int) -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onSeek: (Long) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleProxy: () -> Unit,
    onToggleHdr: () -> Unit,
    onToggleSnap: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLayoutFlip: () -> Unit,
    onSetShowMediaSheet: (Boolean) -> Unit,
    onSetShowProjectsSheet: (Boolean) -> Unit,
    onSetShowNewProjectDialog: (Boolean) -> Unit,
    onSetShowInfoSheet: (Boolean) -> Unit,
    onOpenTextDialog: (Boolean, String?) -> Unit,
    onCloseTextDialog: () -> Unit,
    onSelectClip: (String?, Boolean) -> Unit,
    onToggleMultiSelectMode: () -> Unit,
    onToggleClipMultiSelect: (String) -> Unit,
    onHitTestTap: (Float, Float, Float, Float) -> Unit,
    onLongPressClip: (String) -> Unit,
    onDismissContextMenu: () -> Unit,
    onDragSnapPreview: (String, Long) -> Unit,
    onClearDragSnapPreview: () -> Unit,
    onMoveClipWithTrack: (String, Long, Int) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onMoveClipTrack: (String, Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onApplyGroupTransformDelta: (Float, Float, Float, Float) -> Unit,
    onOpenInspectorTab: (ActiveInspectorTab) -> Unit,
    onCloseInspectorTab: () -> Unit,
    onToggleAutoKeyframe: () -> Unit,
    onSelectAudioSubTab: (AudioInspectorSubTab) -> Unit,
    onToggleEffectsGridMode: () -> Unit,
    onHearClip: (String) -> Unit,
    onSetSoloAudition: (Boolean) -> Unit,
    onToggleEffectSwitch: (EffectType) -> Unit,
    onOpenEffectDetail: (EffectType) -> Unit,
    onBackFromEffectDetail: () -> Unit,
    onResetEffect: (String) -> Unit,
    onRemoveEffect: (String) -> Unit,
    onUpdateEffectIntensity: (String, Float) -> Unit,
    onUpdateEffectParams: (String, Float?, Float?, Float?, String?) -> Unit,
    onUpdateEffectRange: (String, Long, Long) -> Unit,
    onToggleEffectKeyframe: (String) -> Unit,
    onPrevEffectKeyframe: (String) -> Unit,
    onNextEffectKeyframe: (String) -> Unit,
    onUpdateTransform: (ClipTransform) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdateFade: (Long, Long) -> Unit,
    onUpdateEq: (Float, Float, Float) -> Unit,
    onUpdatePitch: (Float) -> Unit,
    onSetTransition: (ClipTransition?) -> Unit,
    onToggleKeyframeAtPlayhead: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onResetTransform: () -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onToggleTrackVisible: (String) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    onAddTrackOfCategory: (TrackCategory) -> Unit,
    onAddGraphicBadge: () -> Unit,
    onSplitClip: () -> Unit,
    onRippleDeleteClip: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleClipMute: () -> Unit,
    onUnlinkClip: (String) -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onFilterChange: (MediaFilter) -> Unit,
    onAddAssetToTimeline: (MediaAsset) -> Unit,
    onDropAssetOnTimeline: (MediaAsset, Int, Long) -> Unit,
    onAddOrUpdateTextOverlay: (String, Long) -> Unit,
    onSaveProject: () -> Unit,
    onCreateProject: (String, SocialAspectPreset, Int) -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onClearToast: () -> Unit
) {
    val colors = LocalGradenColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Screen-wide Drag-and-Drop state for Media Bin -> Timeline Tracks
    var rootOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var draggingAsset by remember { mutableStateOf<MediaAsset?>(null) }
    var dragRootOffset by remember { mutableStateOf(Offset.Zero) }
    var dropMetrics by remember { mutableStateOf(TimelineDropMetrics()) }

    val currentHoverDrop = remember(draggingAsset, dragRootOffset, dropMetrics, uiState.project.tracks.size) {
        draggingAsset?.let { dropMetrics.hitTestDropSlot(dragRootOffset, uiState.project.tracks.size) }
    }

    LaunchedEffect(uiState.statusToast) {
        val msg = uiState.statusToast
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOffsetInWindow = it.positionInRoot() }
    ) {
        Scaffold(
            containerColor = colors.canvas,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            var portraitSplitFraction by rememberSaveable { mutableFloatStateOf(0.39f) }
            var landscapeSplitFraction by rememberSaveable { mutableFloatStateOf(0.48f) }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas)
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                EditorTopBar(
                    projectName = uiState.project.name,
                    aspectLabel = uiState.project.aspectLabel,
                    fps = uiState.project.fps,
                    hasUnsavedChanges = uiState.hasUnsavedChanges,
                    isSnapEnabled = uiState.isSnapEnabled,
                    isMediaOpen = uiState.showMediaSheet,
                    isLayoutFlipped = uiState.isLayoutFlipped,
                    onExitClick = onExitToHome,
                    onProjectsClick = { onSetShowProjectsSheet(true) },
                    onSnapClick = onToggleSnap,
                    onMediaClick = { onSetShowMediaSheet(!uiState.showMediaSheet) },
                    onInfoClick = { onSetShowInfoSheet(true) },
                    onSaveClick = onSaveProject,
                    onExportClick = onOpenExport,
                    onLayoutFlipClick = onToggleLayoutFlip
                )

                if (uiState.isFullscreenPreview) {
                    PreviewViewport(
                        bitmap = previewBitmap,
                        projectWidth = uiState.project.width,
                        projectHeight = uiState.project.height,
                        playheadMs = uiState.playheadMs,
                        selectedClips = uiState.selectedClips,
                        hasAnyClips = uiState.project.clips.isNotEmpty(),
                        isFullscreen = true,
                        onToggleFullscreen = onToggleFullscreen,
                        onHitTestTap = onHitTestTap,
                        onApplyGroupTransformDelta = onApplyGroupTransformDelta,
                        onImportMediaClick = onImportVisualMedia,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    val activeVideoTracks = uiState.project.tracks.count { !it.isAudio && it.isVisible }
                    val totalVideoTracks = uiState.project.tracks.count { !it.isAudio }

                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val isLandscapeSplit = (maxWidth > maxHeight && maxWidth >= 560.dp) || isWideLayout && maxWidth > maxHeight

                        val timelinePane: @Composable (Modifier) -> Unit = { mod ->
                            val inspectorClip = uiState.selectedClip
                            if (uiState.activeInspectorTab != ActiveInspectorTab.NONE && inspectorClip != null) {
                                InspectorWorkspacePanel(
                                    clip = inspectorClip,
                                    playheadMs = uiState.playheadMs,
                                    isPlaying = uiState.isPlaying,
                                    activeTab = uiState.activeInspectorTab,
                                    audioSubTab = uiState.audioInspectorSubTab,
                                    isGridMode = uiState.isEffectsGridMode,
                                    selectedEffectId = uiState.selectedEffectId,
                                    autoKeyframeEnabled = uiState.autoKeyframeEnabled,
                                    isSoloAudition = uiState.soloAuditionClipId == inspectorClip.id,
                                    onClose = onCloseInspectorTab,
                                    onTogglePlay = onTogglePlay,
                                    onSeek = onSeek,
                                    onToggleAutoKeyframe = onToggleAutoKeyframe,
                                    onSelectTab = onOpenInspectorTab,
                                    onSelectAudioSubTab = onSelectAudioSubTab,
                                    onToggleGridMode = onToggleEffectsGridMode,
                                    onHearClip = { onHearClip(inspectorClip.id) },
                                    onSetSoloAudition = onSetSoloAudition,
                                    onToggleEffectSwitch = onToggleEffectSwitch,
                                    onOpenEffectDetail = onOpenEffectDetail,
                                    onBackFromEffectDetail = onBackFromEffectDetail,
                                    onResetEffect = onResetEffect,
                                    onRemoveEffect = onRemoveEffect,
                                    onUpdateEffectIntensity = onUpdateEffectIntensity,
                                    onUpdateEffectParams = onUpdateEffectParams,
                                    onUpdateEffectRange = onUpdateEffectRange,
                                    onToggleEffectKeyframe = onToggleEffectKeyframe,
                                    onPrevEffectKeyframe = onPrevEffectKeyframe,
                                    onNextEffectKeyframe = onNextEffectKeyframe,
                                    onUpdateTransform = onUpdateTransform,
                                    onResetTransform = onResetTransform,
                                    onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                                    onPrevKeyframe = onPrevKeyframe,
                                    onNextKeyframe = onNextKeyframe,
                                    onUpdateVolume = onUpdateVolume,
                                    onToggleClipMute = onToggleClipMute,
                                    onUpdateFade = onUpdateFade,
                                    onUpdateEq = onUpdateEq,
                                    onUpdatePitch = onUpdatePitch,
                                    onCycleSpeed = onCycleSpeed,
                                    onSetTransition = onSetTransition,
                                    modifier = mod
                                )
                            } else {
                                MultiTrackTimeline(
                                    tracks = uiState.project.tracks,
                                    clips = uiState.project.clips,
                                    playheadMs = uiState.playheadMs,
                                    totalDurationMs = uiState.project.totalDurationMs,
                                    fps = uiState.project.fps,
                                    selectedClipIds = uiState.selectedClipIds,
                                    isMultiSelectMode = uiState.isMultiSelectMode,
                                    contextMenuClipId = uiState.contextMenuClipId,
                                    activeInspectorTab = uiState.activeInspectorTab,
                                    zoomPxPerSec = uiState.timelineZoomPxPerSec,
                                    snapGuideMs = uiState.snapGuideMs,
                                    compactMode = false,
                                    externalDragAsset = draggingAsset,
                                    externalDropSlotIndex = currentHoverDrop?.first,
                                    onDropMetricsChanged = { dropMetrics = it },
                                    onSeek = { ms -> onSeek(ms) },
                                    onSelectClip = onSelectClip,
                                    onToggleMultiSelectMode = onToggleMultiSelectMode,
                                    onToggleClipMultiSelect = onToggleClipMultiSelect,
                                    onLongPressClip = onLongPressClip,
                                    onDismissContextMenu = onDismissContextMenu,
                                    onDragSnapPreview = onDragSnapPreview,
                                    onClearDragSnapPreview = onClearDragSnapPreview,
                                    onMoveClipWithTrack = onMoveClipWithTrack,
                                    onTrimClip = onTrimClip,
                                    onMoveClipTrack = onMoveClipTrack,
                                    onZoomChange = onZoomChange,
                                    onToggleTrackLock = onToggleTrackLock,
                                    onToggleTrackVisible = onToggleTrackVisible,
                                    onToggleTrackMute = onToggleTrackMute,
                                    onAddTrackOfCategory = onAddTrackOfCategory,
                                    onAddMediaClick = { onSetShowMediaSheet(!uiState.showMediaSheet) },
                                    onAddTextClick = { onOpenTextDialog(false, null) },
                                    onAddCaptionClick = { onOpenTextDialog(true, null) },
                                    onAddGraphicsClick = onAddGraphicBadge,
                                    onImportAudioClick = onImportAudio,
                                    onEditTextClick = { clip -> onOpenTextDialog(clip.type == com.example.model.MediaType.CAPTION, clip.id) },
                                    onSplitClick = onSplitClip,
                                    onRippleDeleteClick = onRippleDeleteClip,
                                    onOpenColorClick = onOpenColorGrade,
                                    onOpenExportClick = onOpenExport,
                                    onOpenInspectorTab = onOpenInspectorTab,
                                    onToggleKeyframeAtPlayhead = onToggleKeyframeAtPlayhead,
                                    onResetTransform = onResetTransform,
                                    onCycleSpeedClick = onCycleSpeed,
                                    onToggleClipMuteClick = onToggleClipMute,
                                    onUnlinkClick = onUnlinkClip,
                                    onDuplicateClick = onDuplicateClip,
                                    onDeleteClick = onDeleteClip,
                                    modifier = mod
                                )
                            }
                        }

                        val mediaBinDock: @Composable (Modifier) -> Unit = { mod ->
                            MediaBinPanel(
                                assets = uiState.project.assets,
                                filter = uiState.mediaFilter,
                                onFilterChange = onFilterChange,
                                onImportVisualMedia = onImportVisualMedia,
                                onImportAudio = onImportAudio,
                                onAddTextClick = { onOpenTextDialog(false, null) },
                                onAssetClick = onAddAssetToTimeline,
                                onAssetDragStart = { asset, rootPos ->
                                    draggingAsset = asset
                                    dragRootOffset = rootPos
                                },
                                onAssetDragMove = { rootPos ->
                                    dragRootOffset = rootPos
                                },
                                onAssetDragEnd = {
                                    val asset = draggingAsset
                                    val drop = currentHoverDrop
                                    draggingAsset = null
                                    if (asset != null && drop != null) {
                                        onDropAssetOnTimeline(asset, drop.first, drop.second)
                                    }
                                },
                                onClosePanel = { onSetShowMediaSheet(false) },
                                modifier = mod
                            )
                        }

                        val previewWithTransport: @Composable (Modifier) -> Unit = { mod ->
                            Column(modifier = mod) {
                                if (uiState.showMediaSheet) {
                                    // Clicking Folder replaces Preview Viewport and fills the full viewport space cleanly
                                    mediaBinDock(Modifier.weight(1f).fillMaxWidth())
                                } else {
                                    PreviewViewport(
                                        bitmap = previewBitmap,
                                        projectWidth = uiState.project.width,
                                        projectHeight = uiState.project.height,
                                        playheadMs = uiState.playheadMs,
                                        selectedClips = uiState.selectedClips,
                                        hasAnyClips = uiState.project.clips.isNotEmpty(),
                                        isFullscreen = false,
                                        onToggleFullscreen = onToggleFullscreen,
                                        onHitTestTap = onHitTestTap,
                                        onApplyGroupTransformDelta = onApplyGroupTransformDelta,
                                        onImportMediaClick = onImportVisualMedia,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                }
                                TransportBar(
                                    playheadMs = uiState.playheadMs,
                                    totalDurationMs = uiState.project.totalDurationMs,
                                    fps = uiState.project.fps,
                                    isPlaying = uiState.isPlaying,
                                    isHdr = uiState.project.isHdr,
                                    proxyEnabled = uiState.project.proxyEnabled,
                                    activeTracksCount = activeVideoTracks,
                                    totalTracksCount = totalVideoTracks,
                                    canUndo = uiState.canUndo,
                                    canRedo = uiState.canRedo,
                                    onTogglePlay = onTogglePlay,
                                    onStepFrames = onStepFrames,
                                    onJumpStart = onJumpStart,
                                    onJumpEnd = onJumpEnd,
                                    onUndo = onUndo,
                                    onRedo = onRedo,
                                    onToggleProxy = onToggleProxy,
                                    onToggleHdr = onToggleHdr
                                )
                            }
                        }

                        val density = LocalDensity.current
                        val handleThicknessDp = 14.dp
                        val handlePx = with(density) { handleThicknessDp.toPx() }
                        var isResizingSplit by remember { mutableStateOf(false) }

                        if (isLandscapeSplit) {
                            val usableWidthPx = (constraints.maxWidth.toFloat() - handlePx).coerceAtLeast(120f)
                            // Landscape Split: Resizable & supports Layout Flip (Left Timeline <-> Right Preview)
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (uiState.isLayoutFlipped) {
                                    previewWithTransport(Modifier.weight(landscapeSplitFraction).fillMaxHeight())
                                } else {
                                    timelinePane(Modifier.weight(landscapeSplitFraction).fillMaxHeight())
                                }

                                Box(
                                    modifier = Modifier
                                        .width(handleThicknessDp)
                                        .fillMaxHeight()
                                        .background(colors.canvas)
                                        .pointerInput(usableWidthPx) {
                                            detectHorizontalDragGestures(
                                                onDragStart = { isResizingSplit = true },
                                                onDragEnd = { isResizingSplit = false },
                                                onDragCancel = { isResizingSplit = false },
                                                onHorizontalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    landscapeSplitFraction =
                                                        (landscapeSplitFraction + dragAmount / usableWidthPx)
                                                            .coerceIn(0.22f, 0.78f)
                                                }
                                            )
                                        }
                                        .testTag("workspace_resize_handle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .fillMaxHeight()
                                            .background(colors.borderSubtle)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(3.5.dp)
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isResizingSplit) colors.accent else colors.border)
                                    )
                                }

                                if (uiState.isLayoutFlipped) {
                                    timelinePane(Modifier.weight(1f - landscapeSplitFraction).fillMaxHeight())
                                } else {
                                    previewWithTransport(Modifier.weight(1f - landscapeSplitFraction).fillMaxHeight())
                                }
                            }
                        } else {
                            val usableHeightPx = (constraints.maxHeight.toFloat() - handlePx).coerceAtLeast(120f)
                            // Portrait Split: Resizable & supports Layout Flip (Preview Top <-> Timeline Top)
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (uiState.isLayoutFlipped) {
                                    timelinePane(Modifier.weight(portraitSplitFraction).fillMaxWidth())
                                } else {
                                    previewWithTransport(Modifier.weight(portraitSplitFraction).fillMaxWidth())
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(handleThicknessDp)
                                        .background(colors.canvas)
                                        .pointerInput(usableHeightPx) {
                                            detectVerticalDragGestures(
                                                onDragStart = { isResizingSplit = true },
                                                onDragEnd = { isResizingSplit = false },
                                                onDragCancel = { isResizingSplit = false },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    portraitSplitFraction =
                                                        (portraitSplitFraction + dragAmount / usableHeightPx)
                                                            .coerceIn(0.22f, 0.78f)
                                                }
                                            )
                                        }
                                        .testTag("workspace_resize_handle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(colors.borderSubtle)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(42.dp)
                                            .height(3.5.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isResizingSplit) colors.accent else colors.border)
                                    )
                                }

                                if (uiState.isLayoutFlipped) {
                                    previewWithTransport(Modifier.weight(1f - portraitSplitFraction).fillMaxWidth())
                                } else {
                                    timelinePane(Modifier.weight(1f - portraitSplitFraction).fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Drag Ghost Chip during Media Bin -> Timeline Drag-and-Drop
        val activeDragAsset = draggingAsset
        if (activeDragAsset != null) {
            val localGhostOffset = dragRootOffset - rootOffsetInWindow
            Row(
                modifier = Modifier
                    .zIndex(50f)
                    .offset {
                        IntOffset(
                            (localGhostOffset.x - 44f).roundToInt(),
                            (localGhostOffset.y - 30f).roundToInt()
                        )
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (currentHoverDrop != null) colors.accent else colors.panel)
                    .border(1.4.dp, Color.White, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = activeDragAsset.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (currentHoverDrop != null) MaterialTheme.colorScheme.onPrimary else colors.textPrimary,
                    maxLines = 1
                )
                if (currentHoverDrop != null) {
                    Text(
                        text = "• Drop",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }

    // Projects Hub Sheet
    if (uiState.showProjectsSheet) {
        ProjectsSheet(
            currentProjectId = uiState.project.id,
            projects = uiState.savedProjects,
            onDismiss = { onSetShowProjectsSheet(false) },
            onRequestNewProject = {
                onSetShowProjectsSheet(false)
                onSetShowNewProjectDialog(true)
            },
            onOpenProject = onOpenProject,
            onDeleteProject = onDeleteProject
        )
    }

    // New Project Setup Dialog with Social Media Ratios & Frame Rates
    if (uiState.showNewProjectDialog) {
        NewProjectSetupDialog(
            defaultIndex = uiState.savedProjects.size + 1,
            onDismiss = { onSetShowNewProjectDialog(false) },
            onCreate = onCreateProject
        )
    }

    // Project Info Sheet
    if (uiState.showInfoSheet) {
        AlertDialog(
            onDismissRequest = { onSetShowInfoSheet(false) },
            containerColor = colors.panel,
            title = { Text(uiState.project.name, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoLine("Canvas Aspect", "${uiState.project.aspectLabel} (${uiState.project.width} × ${uiState.project.height})")
                    InfoLine("Frame Rate", "${uiState.project.fps} fps")
                    InfoLine("Total Duration", formatDurationShort(uiState.project.totalDurationMs))
                    InfoLine("Tracks / Clips", "${uiState.project.tracks.size} tracks · ${uiState.project.clips.size} clips")
                    InfoLine("Proxy Editing", if (uiState.project.proxyEnabled) "Enabled (Fast)" else "Native")
                    InfoLine("HW Encoder", "${if (uiState.hwEncoderSupported) "HW" else "SW"} · ${uiState.hwEncoderName}")
                }
            },
            confirmButton = {
                TextButton(onClick = { onSetShowInfoSheet(false) }) {
                    Text("Close", color = colors.accent)
                }
            }
        )
    }

    // Add / Edit Text or Caption Overlay Dialog
    if (uiState.showTextDialog) {
        val editingClip: TimelineClip? = uiState.project.clips.firstOrNull { it.id == uiState.editingTextClipId }
        AddTextOverlayDialog(
            initialText = editingClip?.textContent ?: "",
            initialColor = editingClip?.textColorHex ?: 0xFFFFFFFF,
            isCaption = uiState.textDialogAsCaption,
            isEditing = editingClip != null,
            onDismiss = onCloseTextDialog,
            onConfirm = onAddOrUpdateTextOverlay
        )
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    aspectLabel: String,
    fps: Int,
    hasUnsavedChanges: Boolean,
    isSnapEnabled: Boolean,
    isMediaOpen: Boolean,
    isLayoutFlipped: Boolean,
    onExitClick: () -> Unit,
    onProjectsClick: () -> Unit,
    onSnapClick: () -> Unit,
    onMediaClick: () -> Unit,
    onInfoClick: () -> Unit,
    onSaveClick: () -> Unit,
    onExportClick: () -> Unit,
    onLayoutFlipClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(colors.canvas)
            .padding(horizontal = 4.dp)
    ) {
        val isCompactWidth = maxWidth < 430.dp
        val actionWidth = if (isCompactWidth) 31.dp else 38.dp
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .clickable(onClick = onExitClick)
                        .testTag("topbar_projects_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Back to Home",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onProjectsClick)
                        .padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$aspectLabel · ${fps}p",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 1.dp else 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onSnapClick)
                        .testTag("topbar_snap_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = if (isSnapEnabled) "Magnetic Snap Enabled" else "Magnetic Snap Disabled",
                            tint = if (isSnapEnabled) colors.accent else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        if (isSnapEnabled) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onMediaClick)
                        .testTag("topbar_media_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = "Media Bin",
                        tint = if (isMediaOpen) colors.accent else colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onInfoClick)
                        .testTag("topbar_info_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Project Info",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onSaveClick)
                        .testTag("topbar_save_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Save Project",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (hasUnsavedChanges) colors.accent else colors.audioGreen)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(actionWidth)
                        .fillMaxHeight()
                        .clickable(onClick = onExportClick)
                        .testTag("topbar_export_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.IosShare,
                        contentDescription = "Export Video",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                // Always-available Layout Flip button (swaps Timeline <-> Preview sides)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isLayoutFlipped) colors.accentContainer else colors.card)
                        .border(
                            0.7.dp,
                            if (isLayoutFlipped) colors.accent else colors.border,
                            RoundedCornerShape(8.dp)
                        )
                        .clickable(onClick = onLayoutFlipClick)
                        .padding(horizontal = if (isCompactWidth) 6.dp else 8.dp, vertical = 6.dp)
                        .testTag("topbar_layout_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Flip Workspace Layout",
                        tint = if (isLayoutFlipped) colors.accent else colors.textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (isCompactWidth) "Flip" else "Layout",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLayoutFlipped) colors.accent else colors.textPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectsSheet(
    currentProjectId: String,
    projects: List<com.example.model.GradenProject>,
    onDismiss: () -> Unit,
    onRequestNewProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    val colors = LocalGradenColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.panel
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Cut Waiver Projects",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Button(
                    onClick = onRequestNewProject,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_new_project_dialog_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Project")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = colors.borderSubtle)
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(280.dp)
            ) {
                items(projects, key = { it.id }) { proj ->
                    val isCurrent = proj.id == currentProjectId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) colors.accentContainer else colors.card)
                            .border(
                                0.8.dp,
                                if (isCurrent) colors.accent else colors.borderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onOpenProject(proj.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = proj.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) colors.accent else colors.textPrimary
                            )
                            Text(
                                text = "${proj.aspectLabel} · ${proj.width}×${proj.height} · ${proj.fps}fps · ${proj.clips.size} clips",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                        if (!isCurrent && projects.size > 1) {
                            IconButton(
                                onClick = { onDeleteProject(proj.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete project",
                                    tint = colors.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        Text(value, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
    }
}

@Composable
private fun AddTextOverlayDialog(
    initialText: String,
    initialColor: Long,
    isCaption: Boolean,
    isEditing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Long) -> Unit
) {
    val colors = LocalGradenColors.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    var selectedColor by remember(initialColor) { mutableLongStateOf(initialColor) }
    val swatches = listOf(0xFFFFFFFF, 0xFFFF9100, 0xFF3B82F6, 0xFF22C55E, 0xFFEF4444)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Text(
                text = when {
                    isEditing -> "Edit Text"
                    isCaption -> "Add Caption"
                    else -> "Add Text Layer"
                },
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            if (isCaption) "Subtitle or caption..." else "Title or overlay text...",
                            color = colors.textMuted
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedColor == hex) 2.dp else 0.5.dp,
                                    color = if (selectedColor == hex) colors.accent else colors.border,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text, selectedColor) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("confirm_add_text_button")
            ) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
