package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ColorMath
import com.example.engine.ScopeData
import com.example.engine.formatTimecode
import com.example.model.ActiveInspectorTab
import com.example.model.ColorGrade
import com.example.model.ColorSubTab
import com.example.model.HslChannel
import com.example.model.HslChannelAdjustment
import com.example.model.ScopeMode
import com.example.model.WheelGrade
import com.example.model.defaultHslAdjustments
import com.example.render.RenderProject
import com.example.ui.components.CapCutGradientSliderRow
import com.example.ui.components.ColorWheelControl
import com.example.ui.components.MultiTrackTimeline
import com.example.ui.components.PreviewViewport
import com.example.ui.components.ScopeCanvas
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeLargeStyle
import com.example.ui.theme.TimecodeSmallStyle
import com.example.viewmodel.EditorUiState

@Composable
fun ColorScreen(
    uiState: EditorUiState,
    previewBitmap: Bitmap?,
    scopeData: ScopeData,
    lanePlayer: ((String, Int) -> androidx.media3.exoplayer.ExoPlayer?)? = null,
    laneActiveByTrack: Map<String, Int> = emptyMap(),
    renderProject: RenderProject? = null,
    bypassGradeForClipId: String? = null,
    previewBitmapPlayheadMs: Long? = null,
    onDone: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleBypass: () -> Unit,
    onResetGrade: () -> Unit,
    onSetScopeMode: (ScopeMode) -> Unit,
    onSetColorSubTab: (ColorSubTab) -> Unit,
    onUpdateGrade: (String, ColorGrade, Boolean) -> Unit,
    onTogglePlay: () -> Unit,
    onStepFrames: (Int) -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelectClip: (String?, Boolean) -> Unit,
    onHitTestTap: (Float, Float, Float, Float) -> Unit,
    onMoveClipWithTrack: (String, Long, Int) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onApplyGroupTransformDelta: (Float, Float, Float, Float) -> Unit
) {
    val colors = LocalGradenColors.current
    val activeClip = uiState.activeGradingClip
    val grade = activeClip?.colorGrade ?: ColorGrade()
    var expandScopeArea by remember { mutableStateOf(false) }
    var showScopeTune by remember { mutableStateOf(false) }
    var scopeGain by remember { mutableFloatStateOf(1.0f) }
    var selectedHslChannel by remember { mutableStateOf(HslChannel.RED) }
    var isPickingHsl by remember { mutableStateOf(false) }
    var previewBoxSize by remember { mutableStateOf(IntSize(1, 1)) }

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Color Workspace Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    IconButton(
                        onClick = onDone,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("color_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Color",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Color",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Text(
                            text = activeClip?.name ?: "No clip selected",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onUndo,
                        enabled = uiState.canUndo,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "Undo grade",
                            tint = if (uiState.canUndo) colors.textPrimary else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = uiState.canRedo,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Redo,
                            contentDescription = "Redo grade",
                            tint = if (uiState.canRedo) colors.textPrimary else colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (uiState.bypassGrade) colors.accentContainer else colors.card)
                            .border(
                                width = if (uiState.bypassGrade) 1.dp else 0.7.dp,
                                color = if (uiState.bypassGrade) colors.accent else colors.borderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable(onClick = onToggleBypass)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("color_bypass_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.bypassGrade) Icons.Rounded.VisibilityOff else Icons.AutoMirrored.Rounded.CompareArrows,
                            contentDescription = "Compare Before and After",
                            tint = if (uiState.bypassGrade) colors.accent else colors.textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (uiState.bypassGrade) "Before" else "Compare",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (uiState.bypassGrade) colors.accent else colors.textPrimary
                        )
                    }
                    IconButton(
                        onClick = onResetGrade,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("color_reset_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset Grade",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.accent)
                            .clickable(onClick = onDone)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("color_done_button")
                    ) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (uiState.isFullscreenPreview) 1f else 0.27f)
                    .onSizeChanged { previewBoxSize = it }
            ) {
                PreviewViewport(
                    bitmap = previewBitmap,
                    previewBitmapPlayheadMs = previewBitmapPlayheadMs,
                    projectWidth = uiState.project.width,
                    projectHeight = uiState.project.height,
                    playheadMs = uiState.playheadMs,
                    selectedClips = listOfNotNull(activeClip),
                    hasAnyClips = uiState.project.clips.isNotEmpty(),
                    isFullscreen = uiState.isFullscreenPreview,
                    onToggleFullscreen = onToggleFullscreen,
                    onHitTestTap = onHitTestTap,
                    onApplyGroupTransformDelta = onApplyGroupTransformDelta,
                    onImportMediaClick = {},
                    modifier = Modifier.fillMaxSize(),
                    isPlaying = uiState.isPlaying,
                    timelineClips = uiState.project.clips,
                    timelineTracks = uiState.project.tracks,
                    lanePlayer = lanePlayer,
                    laneActiveByTrack = laneActiveByTrack,
                    renderProject = renderProject,
                    bypassGradeForClipId = bypassGradeForClipId
                )

                if (isPickingHsl) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(previewBitmap, previewBoxSize) {
                                detectTapGestures { offset ->
                                    val bmp = previewBitmap
                                    if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                                        val bw = bmp.width.toFloat()
                                        val bh = bmp.height.toFloat()
                                        val vw = previewBoxSize.width.toFloat().coerceAtLeast(1f)
                                        val vh = previewBoxSize.height.toFloat().coerceAtLeast(1f)
                                        val scale = minOf(vw / bw, vh / bh)
                                        val drawW = bw * scale
                                        val drawH = bh * scale
                                        val left = (vw - drawW) * 0.5f
                                        val top = (vh - drawH) * 0.5f
                                        val px = (((offset.x - left) / drawW) * bw).toInt().coerceIn(0, bmp.width - 1)
                                        val py = (((offset.y - top) / drawH) * bh).toInt().coerceIn(0, bmp.height - 1)
                                        val argb = runCatching { bmp.getPixel(px, py) }.getOrNull()
                                        if (argb != null) {
                                            selectedHslChannel = ColorMath.nearestHslChannel(argb)
                                        }
                                    }
                                    isPickingHsl = false
                                }
                            }
                            .testTag("hsl_eyedropper_overlay")
                    ) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.canvas.copy(alpha = 0.88f))
                                .border(0.9.dp, colors.accent, RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Colorize,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Tap frame to pick color",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }

            if (!uiState.isFullscreenPreview) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ScopeTabPill("Timeline", uiState.scopeMode == ScopeMode.TIMELINE) {
                            onSetScopeMode(ScopeMode.TIMELINE)
                        }
                        ScopeTabPill("Waveform", uiState.scopeMode == ScopeMode.WAVEFORM) {
                            onSetScopeMode(ScopeMode.WAVEFORM)
                        }
                        ScopeTabPill("Parade", uiState.scopeMode == ScopeMode.PARADE) {
                            onSetScopeMode(ScopeMode.PARADE)
                        }
                        ScopeTabPill("Vectorscope", uiState.scopeMode == ScopeMode.VECTORSCOPE) {
                            onSetScopeMode(ScopeMode.VECTORSCOPE)
                        }
                    }

                    if (uiState.scopeMode != ScopeMode.TIMELINE) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (showScopeTune) colors.accentContainer else colors.card)
                                .border(0.6.dp, if (showScopeTune) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { showScopeTune = !showScopeTune }
                                .testTag("color_scope_tune_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Scope Settings",
                                tint = if (showScopeTune) colors.accent else colors.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (expandScopeArea) colors.accentContainer else colors.card)
                            .border(0.6.dp, if (expandScopeArea) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { expandScopeArea = !expandScopeArea }
                            .testTag("color_scope_expand_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (expandScopeArea) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            contentDescription = "Expand Scope",
                            tint = if (expandScopeArea) colors.accent else colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (showScopeTune && uiState.scopeMode != ScopeMode.TIMELINE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Trace Gain",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        Slider(
                            value = scopeGain,
                            onValueChange = { scopeGain = it },
                            valueRange = 0.4f..1.8f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (expandScopeArea) 204.dp else 142.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    if (uiState.scopeMode == ScopeMode.TIMELINE) {
                        MultiTrackTimeline(
                            tracks = uiState.project.tracks.filter { !it.isAudio },
                            clips = uiState.project.clips,
                            playheadMs = uiState.playheadMs,
                            totalDurationMs = uiState.project.totalDurationMs,
                            fps = uiState.project.fps,
                            selectedClipIds = setOfNotNull(activeClip?.id),
                            isMultiSelectMode = false,
                            contextMenuClipId = null,
                            activeInspectorTab = ActiveInspectorTab.NONE,
                            zoomPxPerSec = uiState.timelineZoomPxPerSec,
                            snapGuideMs = uiState.snapGuideMs,
                            compactMode = true,
                            onSeek = onSeek,
                            onSelectClip = onSelectClip,
                            onToggleMultiSelectMode = {},
                            onToggleClipMultiSelect = {},
                            onLongPressClip = {},
                            onDismissContextMenu = {},
                            onMoveClipWithTrack = onMoveClipWithTrack,
                            onTrimClip = onTrimClip,
                            onMoveClipTrack = { _, _ -> },
                            onZoomChange = onZoomChange,
                            onToggleTrackLock = {},
                            onToggleTrackVisible = {},
                            onToggleTrackMute = {},
                            onAddTrackOfCategory = {},
                            onAddMediaClick = {},
                            onAddTextClick = {},
                            onAddCaptionClick = {},
                            onImportAudioClick = {},
                            onEditTextClick = {},
                            onSplitClick = {},
                            onRippleDeleteClick = {},
                            onOpenColorClick = {},
                            onOpenExportClick = {},
                            onOpenInspectorTab = {},
                            onToggleKeyframeAtPlayhead = {},
                            onResetTransform = {},
                            onCycleSpeedClick = {},
                            onToggleClipMuteClick = {},
                            onUnlinkClick = {},
                            onDuplicateClick = {},
                            onDeleteClick = {}
                        )
                    } else {
                        ScopeCanvas(
                            mode = uiState.scopeMode,
                            scopeData = scopeData,
                            traceGain = scopeGain,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                val fps = uiState.project.fps.coerceAtLeast(1)
                val currentFrame = ((uiState.playheadMs * fps) / 1000L).toInt()
                val totalFrames = ((uiState.project.totalDurationMs * fps) / 1000L).toInt().coerceAtLeast(1)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTimecode(uiState.playheadMs, fps),
                        style = TimecodeLargeStyle,
                        color = colors.accent
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Start",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable(onClick = onJumpStart)
                        )
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Step back",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable { onStepFrames(-1) }
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable(onClick = onTogglePlay)
                                .testTag("color_play_pause"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play or pause",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Step forward",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable { onStepFrames(1) }
                        )
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "End",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp).clickable(onClick = onJumpEnd)
                        )
                    }
                    Text(
                        text = "$currentFrame / $totalFrames",
                        style = TimecodeSmallStyle,
                        color = colors.textMuted
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.canvas.copy(alpha = 0.6f))
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    ColorSubTabPill(
                        label = "Basic",
                        selected = uiState.colorSubTab == ColorSubTab.PRIMARIES,
                        onClick = {
                            isPickingHsl = false
                            onSetColorSubTab(ColorSubTab.PRIMARIES)
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "color_tab_primaries"
                    )
                    ColorSubTabPill(
                        label = "HSL",
                        selected = uiState.colorSubTab == ColorSubTab.HSL,
                        onClick = { onSetColorSubTab(ColorSubTab.HSL) },
                        modifier = Modifier.weight(0.85f),
                        testTag = "color_tab_hsl"
                    )
                    ColorSubTabPill(
                        label = "Lift·Gamma",
                        selected = uiState.colorSubTab == ColorSubTab.LIFT_GAMMA,
                        onClick = {
                            isPickingHsl = false
                            onSetColorSubTab(ColorSubTab.LIFT_GAMMA)
                        },
                        modifier = Modifier.weight(1.1f),
                        testTag = "color_tab_lift_gamma"
                    )
                    ColorSubTabPill(
                        label = "Gain·Offset",
                        selected = uiState.colorSubTab == ColorSubTab.GAIN_OFFSET,
                        onClick = {
                            isPickingHsl = false
                            onSetColorSubTab(ColorSubTab.GAIN_OFFSET)
                        },
                        modifier = Modifier.weight(1.1f),
                        testTag = "color_tab_gain_offset"
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    when (uiState.colorSubTab) {
                        ColorSubTab.LIFT_GAMMA -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ColorWheelControl(
                                    title = "Lift",
                                    wheel = grade.lift,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(lift = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(lift = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                                ColorWheelControl(
                                    title = "Gamma",
                                    wheel = grade.gamma,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(gamma = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(gamma = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        ColorSubTab.GAIN_OFFSET -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ColorWheelControl(
                                    title = "Gain",
                                    wheel = grade.gain,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(gain = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(gain = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                                ColorWheelControl(
                                    title = "Offset",
                                    wheel = grade.offset,
                                    onChange = { w -> activeClip?.let { onUpdateGrade(it.id, grade.copy(offset = w), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(offset = WheelGrade()), true) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        ColorSubTab.PRIMARIES -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.panel)
                                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("color_primaries_list"),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Color",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textSecondary
                                )
                                HorizontalDivider(
                                    thickness = 0.6.dp,
                                    color = colors.borderSubtle,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                                CapCutGradientSliderRow(
                                    label = "Temp",
                                    value = grade.temp,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF1E2BFF), Color(0xFF5A5D66), Color(0xFFE6FF14))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(temp = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(temp = 0f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Tint",
                                    value = grade.tint,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF00D61E), Color(0xFF5A5D66), Color(0xFFFF00FF))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(tint = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(tint = 0f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Saturation",
                                    value = grade.saturation,
                                    valueRange = 0f..100f,
                                    defaultValue = 50f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF2B2C31), Color(0xFF8A2B36), Color(0xFFFF0E24))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(saturation = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(saturation = 50f), true) } },
                                    displayValueFormatter = { String.format(java.util.Locale.US, "%.0f", it - 50f) }
                                )

                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Lightness",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textSecondary
                                )
                                HorizontalDivider(
                                    thickness = 0.6.dp,
                                    color = colors.borderSubtle,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                                CapCutGradientSliderRow(
                                    label = "Exposure",
                                    value = grade.exposure,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF2C2D32), Color(0xFF5A5D66), Color(0xFF9CA3AF))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(exposure = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(exposure = 0f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Contrast",
                                    value = grade.contrast,
                                    valueRange = 0.2f..2.0f,
                                    defaultValue = 1.0f,
                                    step = 0.02f,
                                    decimals = 2,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF2C2D32), Color(0xFF6B7280), Color(0xFFD1D5DB))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(contrast = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(contrast = 1.0f), true) } },
                                    displayValueFormatter = { String.format(java.util.Locale.US, "%.0f", (it - 1.0f) * 50f) }
                                )
                                CapCutGradientSliderRow(
                                    label = "Highlights",
                                    value = grade.highlights,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF2C2D32), Color(0xFF646973), Color(0xFFE5E7EB))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(highlights = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(highlights = 0f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Shadows",
                                    value = grade.shadows,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF18191D), Color(0xFF525660), Color(0xFFB4B9C4))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(shadows = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(shadows = 0f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Pivot",
                                    value = grade.pivot,
                                    valueRange = 0.05f..0.95f,
                                    defaultValue = 0.435f,
                                    step = 0.01f,
                                    decimals = 2,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF2C2D32), Color(0xFF5A5D66), Color(0xFF8C92A0))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(pivot = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(pivot = 0.435f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Mid/Detail",
                                    value = grade.midDetail,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF2C2D32), Color(0xFF5A5D66), Color(0xFFA8B0BC))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(midDetail = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(midDetail = 0f), true) } }
                                )
                                CapCutGradientSliderRow(
                                    label = "Color Boost",
                                    value = grade.colorBoost,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    trackBrush = Brush.horizontalGradient(
                                        listOf(Color(0xFF3E4047), Color(0xFF7B4A6D), Color(0xFFE11D74))
                                    ),
                                    onValueChange = { v -> activeClip?.let { onUpdateGrade(it.id, grade.copy(colorBoost = v), false) } },
                                    onReset = { activeClip?.let { onUpdateGrade(it.id, grade.copy(colorBoost = 0f), true) } }
                                )
                            }
                        }

                        ColorSubTab.HSL -> {
                            val activeAdj = grade.hslFor(selectedHslChannel)
                            val centerHue = selectedHslChannel.centerHueDeg
                            val hueLeft = Color.hsv(((centerHue - 45f) + 360f) % 360f, 0.92f, 0.95f)
                            val hueMid = Color.hsv(centerHue, 0.95f, 0.98f)
                            val hueRight = Color.hsv((centerHue + 45f) % 360f, 0.92f, 0.95f)
                            val satLeft = Color(0xFF3A3B40)
                            val satMid = Color.hsv(centerHue, 0.45f, 0.65f)
                            val satRight = Color.hsv(centerHue, 1.0f, 0.98f)
                            val briLeft = Color.hsv(centerHue, 0.85f, 0.14f)
                            val briMid = Color.hsv(centerHue, 0.42f, 0.56f)
                            val briRight = Color.hsv(centerHue, 0.08f, 0.98f)

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.panel)
                                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("color_hsl_panel"),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Header row: checkbox + label + reset button (Screenshot 2)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Checkbox(
                                            checked = grade.hslEnabled,
                                            onCheckedChange = { enabled ->
                                                activeClip?.let {
                                                    onUpdateGrade(it.id, grade.copy(hslEnabled = enabled), true)
                                                }
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = colors.accent,
                                                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                                uncheckedColor = colors.textMuted
                                            ),
                                            modifier = Modifier.testTag("hsl_enable_checkbox")
                                        )
                                        Text(
                                            text = "HSL · ${selectedHslChannel.displayName}",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = if (grade.hslEnabled) colors.textPrimary else colors.textMuted
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            activeClip?.let {
                                                val next = if (!activeAdj.isNeutral) {
                                                    grade.withHsl(selectedHslChannel, HslChannelAdjustment())
                                                } else {
                                                    grade.copy(hslAdjustments = defaultHslAdjustments())
                                                }
                                                onUpdateGrade(it.id, next, true)
                                            }
                                        },
                                        modifier = Modifier.testTag("hsl_reset_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.RestartAlt,
                                            contentDescription = "Reset HSL",
                                            tint = if (!grade.isHslNeutral) colors.accent else colors.textSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }

                                // Eyedropper + 8 colored ring swatches (Screenshot 2)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    // Eyedropper picker button
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (isPickingHsl) colors.accent.copy(alpha = 0.22f) else colors.cardHigh)
                                            .border(
                                                width = if (isPickingHsl) 1.4.dp else 0.7.dp,
                                                color = if (isPickingHsl) colors.accent else colors.borderSubtle,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                if (!isPickingHsl) {
                                                    isPickingHsl = true
                                                } else {
                                                    // Second tap samples center pixel directly if user doesn't tap preview
                                                    val bmp = previewBitmap
                                                    if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                                                        val argb = runCatching {
                                                            bmp.getPixel(bmp.width / 2, bmp.height / 2)
                                                        }.getOrNull()
                                                        if (argb != null) {
                                                            selectedHslChannel = ColorMath.nearestHslChannel(argb)
                                                        }
                                                    }
                                                    isPickingHsl = false
                                                }
                                            }
                                            .testTag("hsl_eyedropper_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Colorize,
                                            contentDescription = "Pick color from frame",
                                            tint = if (isPickingHsl) colors.accent else colors.textPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(4.dp))

                                    HslChannel.entries.forEach { channel ->
                                        val isSelected = selectedHslChannel == channel
                                        val chColor = Color(channel.swatchHex)
                                        val chModified = !grade.hslFor(channel).isNeutral
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable {
                                                    selectedHslChannel = channel
                                                    isPickingHsl = false
                                                }
                                                .padding(horizontal = 2.dp, vertical = 4.dp)
                                                .testTag("hsl_swatch_${channel.name.lowercase()}")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .then(
                                                        if (isSelected) {
                                                            Modifier
                                                                .border(1.4.dp, Color.White, CircleShape)
                                                                .padding(3.dp)
                                                                .clip(CircleShape)
                                                                .background(chColor)
                                                        } else {
                                                            Modifier
                                                                .padding(3.dp)
                                                                .border(3.5.dp, chColor, CircleShape)
                                                        }
                                                    )
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (chModified) colors.accent else Color.Transparent
                                                    )
                                            )
                                        }
                                    }
                                }

                                // 3 HSL sliders: Hue, Saturation, Brightness
                                CapCutGradientSliderRow(
                                    label = "Hue",
                                    value = activeAdj.hueShift,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    enabled = grade.hslEnabled,
                                    trackBrush = Brush.horizontalGradient(listOf(hueLeft, hueMid, hueRight)),
                                    onValueChange = { v ->
                                        activeClip?.let {
                                            onUpdateGrade(
                                                it.id,
                                                grade.withHsl(selectedHslChannel, activeAdj.copy(hueShift = v)),
                                                false
                                            )
                                        }
                                    },
                                    onReset = {
                                        activeClip?.let {
                                            onUpdateGrade(
                                                it.id,
                                                grade.withHsl(selectedHslChannel, activeAdj.copy(hueShift = 0f)),
                                                true
                                            )
                                        }
                                    },
                                    testTag = "hsl_slider_hue"
                                )
                                CapCutGradientSliderRow(
                                    label = "Saturation",
                                    value = activeAdj.saturation,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    enabled = grade.hslEnabled,
                                    trackBrush = Brush.horizontalGradient(listOf(satLeft, satMid, satRight)),
                                    onValueChange = { v ->
                                        activeClip?.let {
                                            onUpdateGrade(
                                                it.id,
                                                grade.withHsl(selectedHslChannel, activeAdj.copy(saturation = v)),
                                                false
                                            )
                                        }
                                    },
                                    onReset = {
                                        activeClip?.let {
                                            onUpdateGrade(
                                                it.id,
                                                grade.withHsl(selectedHslChannel, activeAdj.copy(saturation = 0f)),
                                                true
                                            )
                                        }
                                    },
                                    testTag = "hsl_slider_saturation"
                                )
                                CapCutGradientSliderRow(
                                    label = "Brightness",
                                    value = activeAdj.brightness,
                                    valueRange = -100f..100f,
                                    defaultValue = 0f,
                                    step = 1f,
                                    decimals = 0,
                                    enabled = grade.hslEnabled,
                                    trackBrush = Brush.horizontalGradient(listOf(briLeft, briMid, briRight)),
                                    onValueChange = { v ->
                                        activeClip?.let {
                                            onUpdateGrade(
                                                it.id,
                                                grade.withHsl(selectedHslChannel, activeAdj.copy(brightness = v)),
                                                false
                                            )
                                        }
                                    },
                                    onReset = {
                                        activeClip?.let {
                                            onUpdateGrade(
                                                it.id,
                                                grade.withHsl(selectedHslChannel, activeAdj.copy(brightness = 0f)),
                                                true
                                            )
                                        }
                                    },
                                    testTag = "hsl_slider_brightness"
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
private fun ScopeTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentContainer else colors.card)
            .border(
                width = 0.9.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp)
            .testTag("scope_tab_${label.lowercase()}")
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accent else colors.textSecondary
        )
    }
}

@Composable
private fun ColorSubTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) colors.cardHigh else Color.Transparent)
            .border(
                width = if (selected) 0.9.dp else 0.dp,
                color = if (selected) colors.border else Color.Transparent,
                shape = RoundedCornerShape(7.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 11.5.sp
            ),
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
