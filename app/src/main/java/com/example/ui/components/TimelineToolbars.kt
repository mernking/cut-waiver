package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.TransformMath
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.ClipEffect
import com.example.model.EffectType
import com.example.model.MediaType
import com.example.model.ShapeType
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors

@Composable
fun KeyframeInspectorStrip(
    clip: TimelineClip,
    playheadMs: Long,
    onToggleKeyframe: () -> Unit,
    onPrevKeyframe: () -> Unit,
    onNextKeyframe: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onResetTransform: () -> Unit
) {
    val colors = LocalGradenColors.current
    val hasKfHere = TransformMath.hasKeyframeNear(clip, playheadMs)
    val eval = TransformMath.evaluateAt(clip, playheadMs)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card)
            .border(0.5.dp, colors.border)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.ChevronLeft,
            contentDescription = "Previous keyframe",
            tint = colors.textSecondary,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onPrevKeyframe)
                .testTag("keyframe_prev_button")
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (hasKfHere) colors.accentContainer else colors.panel)
                .border(0.8.dp, if (hasKfHere) colors.accent else colors.border, RoundedCornerShape(14.dp))
                .clickable(onClick = onToggleKeyframe)
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .testTag("keyframe_toggle_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Diamond,
                contentDescription = "Toggle keyframe",
                tint = if (hasKfHere) colors.accent else colors.textSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (hasKfHere) "Keyed" else "+ Key",
                style = MaterialTheme.typography.labelSmall,
                color = if (hasKfHere) colors.accent else colors.textPrimary
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "Next keyframe",
            tint = colors.textSecondary,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onNextKeyframe)
                .testTag("keyframe_next_button")
        )

        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "Opacity ${(eval.opacity * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary
        )
        Slider(
            value = eval.opacity,
            onValueChange = onOpacityChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.border
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .testTag("keyframe_opacity_slider")
        )
        Icon(
            imageVector = Icons.Rounded.RestartAlt,
            contentDescription = "Reset transform",
            tint = colors.textSecondary,
            modifier = Modifier
                .size(20.dp)
                .clickable(onClick = onResetTransform)
        )
    }
}

/**
 * Effects inspector for the Effects tab:
 * - Filtered by clip type (Video/Text/Graphics vs Audio)
 * - Quick "+ Add Effect" strip
 * - Every added effect includes Intensity slider, Clip RangeSlider (Drift/Cut-Wire style),
 *   Keyframe toggle button, and Prev/Next Keyframe navigation buttons.
 */
@Composable
fun EffectsInspectorPanel(
    clip: TimelineClip,
    playheadMs: Long,
    selectedEffectId: String?,
    onSelectEffect: (String) -> Unit,
    onAddEffect: (EffectType) -> Unit,
    onRemoveEffect: (String) -> Unit,
    onToggleEffectEnabled: (String) -> Unit,
    onUpdateEffectIntensity: (String, Float) -> Unit,
    onUpdateEffectRange: (String, Long, Long) -> Unit,
    onToggleEffectKeyframe: (String) -> Unit,
    onPrevEffectKeyframe: (String) -> Unit,
    onNextEffectKeyframe: (String) -> Unit,
    onVolumeChange: ((Float) -> Unit)? = null
) {
    val colors = LocalGradenColors.current
    val isAudio = clip.type == MediaType.AUDIO
    val availableEffects = EffectType.entries.filter { it.isAudioEffect == isAudio }
    val activeEffect: ClipEffect? = clip.effects.firstOrNull { it.id == selectedEffectId }
        ?: clip.effects.firstOrNull()
    val clipLocalMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card)
            .border(0.5.dp, colors.border)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Optional quick audio volume slider when editing an audio clip
        if (isAudio && onVolumeChange != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Vol ${(clip.volume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.audioGreen
                )
                Slider(
                    value = clip.volume,
                    onValueChange = onVolumeChange,
                    valueRange = 0f..2f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.audioGreen,
                        activeTrackColor = colors.audioGreen,
                        inactiveTrackColor = colors.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .testTag("audio_volume_slider")
                )
            }
        }

        // Effect Picker / Add Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isAudio) "Audio FX:" else "Effects:",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            availableEffects.forEach { effType ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel)
                        .border(0.6.dp, colors.border, RoundedCornerShape(12.dp))
                        .clickable { onAddEffect(effType) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("add_effect_${effType.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add ${effType.displayName}",
                        tint = colors.accent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = effType.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary
                    )
                }
            }
        }

        // Active Added Effects Pills
        if (clip.effects.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                clip.effects.forEach { eff ->
                    val isSel = eff.id == activeEffect?.id
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) colors.accentContainer else colors.panel)
                            .border(
                                0.8.dp,
                                if (isSel) colors.accent else colors.borderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectEffect(eff.id) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("added_effect_pill_${eff.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = eff.type.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) colors.accent else colors.textPrimary
                        )
                        Icon(
                            imageVector = if (eff.enabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = "Toggle effect",
                            tint = if (eff.enabled) colors.textSecondary else colors.error,
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { onToggleEffectEnabled(eff.id) }
                        )
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove effect",
                            tint = colors.error,
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { onRemoveEffect(eff.id) }
                        )
                    }
                }
            }
        }

        // Keyframe + Clip Range Slider Controls for Active Effect
        if (activeEffect != null) {
            val hasKfHere = TransformMath.hasEffectKeyframeNear(activeEffect, clipLocalMs)
            val evalIntensity = TransformMath.evaluateEffectParamsRaw(activeEffect, clipLocalMs).first
            val maxDurF = clip.durationMs.coerceAtLeast(400L).toFloat()

            // Row 1: Keyframe Navigation (< ◆  |  ◆ Key  |  ◆ >) + Intensity Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous effect keyframe",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onPrevEffectKeyframe(activeEffect.id) }
                        .testTag("effect_keyframe_prev")
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (hasKfHere) colors.accentContainer else colors.panel)
                        .border(0.8.dp, if (hasKfHere) colors.accent else colors.border, RoundedCornerShape(12.dp))
                        .clickable { onToggleEffectKeyframe(activeEffect.id) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("effect_keyframe_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Diamond,
                        contentDescription = "Effect keyframe",
                        tint = if (hasKfHere) colors.accent else colors.textSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (hasKfHere) "Keyed" else "+ Key (${activeEffect.keyframes.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasKfHere) colors.accent else colors.textPrimary
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Next effect keyframe",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onNextEffectKeyframe(activeEffect.id) }
                        .testTag("effect_keyframe_next")
                )

                Text(
                    text = "${(evalIntensity * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Slider(
                    value = evalIntensity,
                    onValueChange = { onUpdateEffectIntensity(activeEffect.id, it) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .testTag("effect_intensity_slider")
                )
            }

            // Row 2: Clip Range Slider (Drift / Cut-Wire style active span within clip)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Range ${formatDurationShort(activeEffect.rangeStartMs)}–${formatDurationShort(activeEffect.rangeEndMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                RangeSlider(
                    value = activeEffect.rangeStartMs.toFloat().coerceIn(0f, maxDurF)..
                        activeEffect.rangeEndMs.toFloat().coerceIn(0f, maxDurF),
                    onValueChange = { range ->
                        onUpdateEffectRange(
                            activeEffect.id,
                            range.start.toLong(),
                            range.endInclusive.toLong()
                        )
                    },
                    valueRange = 0f..maxDurF,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                        .testTag("effect_clip_range_slider")
                )
            }
        }
    }
}

@Composable
fun ContextualBottomToolbar(
    selectedClips: List<TimelineClip>,
    isMultiSelectMode: Boolean,
    activeInspectorTab: ActiveInspectorTab,
    isAgentMode: Boolean = false,
    onToggleAgentClick: () -> Unit = {},
    onToggleMultiSelect: () -> Unit,
    onAddMediaClick: () -> Unit,
    onAddTextClick: () -> Unit,
    onAddCaptionClick: () -> Unit,
    onAddShapeClick: (ShapeType) -> Unit = {},
    onImportAudioClick: () -> Unit,
    onOpenColorClick: () -> Unit,
    onOpenMasteringClick: () -> Unit = {},
    onOpenExportClick: () -> Unit,
    onEditTextClick: (TimelineClip) -> Unit,
    onSplitClick: () -> Unit,
    onSplitAllClick: () -> Unit = {},
    onDeleteBackwardClick: () -> Unit = {},
    onDeleteForwardClick: () -> Unit = {},
    onRippleDeleteClick: () -> Unit,
    onOpenInspectorTab: (ActiveInspectorTab) -> Unit,
    onResetTransform: () -> Unit,
    onCycleSpeedClick: () -> Unit,
    onToggleClipMuteClick: () -> Unit,
    onUnlinkClick: (String) -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onTranscribeClipClick: (String) -> Unit = {},
    onOpenAiToolsClick: (String) -> Unit = {},
    onOpenTtsClick: () -> Unit = {},
    onAudioSyncClick: () -> Unit = {},
    onDeselectClick: () -> Unit,
    viewportMode: com.example.model.ViewportMode = com.example.model.ViewportMode.MODE_2D,
    onToggleViewportMode: () -> Unit = {},
    onAddPrimitive3D: (com.example.model.Primitive3DType) -> Unit = {},
    onImport3DModel: () -> Unit = {},
    onAddCamera3D: () -> Unit = {},
    onAddMarker: () -> Unit = {},
    onExpand3DParts: (String) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val primary = selectedClips.firstOrNull()
    var showShapeMenu by remember { mutableStateOf(false) }
    var show3DMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.panel)
            .border(0.5.dp, colors.borderSubtle)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (primary == null) {
            // Default Studio Bottom Bar (no clip selected)
            ToolbarPill(
                icon = Icons.Rounded.Add,
                label = "Media",
                highlighted = true,
                onClick = onAddMediaClick,
                testTag = "toolbar_default_media"
            )
            ToolbarPill(
                icon = Icons.Rounded.AutoAwesome,
                label = "Agent",
                highlighted = isAgentMode,
                onClick = onToggleAgentClick,
                testTag = "toolbar_default_agent"
            )
            ToolbarPill(
                icon = Icons.Rounded.ContentCut,
                label = "Split All",
                onClick = onSplitAllClick,
                testTag = "toolbar_default_split_all"
            )
            ToolbarPill(
                icon = Icons.Rounded.KeyboardDoubleArrowLeft,
                label = "Del Back",
                isDanger = true,
                onClick = onDeleteBackwardClick,
                testTag = "toolbar_default_delete_backward"
            )
            ToolbarPill(
                icon = Icons.Rounded.KeyboardDoubleArrowRight,
                label = "Del Fwd",
                isDanger = true,
                onClick = onDeleteForwardClick,
                testTag = "toolbar_default_delete_forward"
            )
            Box {
                ToolbarPill(
                    icon = Icons.Rounded.Category,
                    label = "Shapes",
                    highlighted = showShapeMenu,
                    onClick = { showShapeMenu = true },
                    testTag = "toolbar_default_shape"
                )
                DropdownMenu(
                    expanded = showShapeMenu,
                    onDismissRequest = { showShapeMenu = false },
                    containerColor = colors.panel
                ) {
                    ShapeType.entries.forEach { shapeType ->
                        DropdownMenuItem(
                            text = { Text(shapeType.displayName, color = colors.textPrimary) },
                            onClick = {
                                showShapeMenu = false
                                onAddShapeClick(shapeType)
                            },
                            modifier = Modifier.testTag("chooser_shape_${shapeType.name.lowercase()}")
                        )
                    }
                }
            }
            Box {
                ToolbarPill(
                    icon = Icons.Rounded.ViewInAr,
                    label = "3D Obj",
                    highlighted = show3DMenu,
                    onClick = { show3DMenu = true },
                    testTag = "toolbar_default_3d_objects"
                )
                DropdownMenu(
                    expanded = show3DMenu,
                    onDismissRequest = { show3DMenu = false },
                    containerColor = colors.panel
                ) {
                    com.example.model.Primitive3DType.entries
                        .filter { it != com.example.model.Primitive3DType.IMPORTED }
                        .forEach { prim ->
                            DropdownMenuItem(
                                text = { Text(prim.displayName, color = colors.textPrimary) },
                                onClick = {
                                    show3DMenu = false
                                    onAddPrimitive3D(prim)
                                },
                                modifier = Modifier.testTag("chooser_3d_${prim.name.lowercase()}")
                            )
                        }
                    DropdownMenuItem(
                        text = { Text("Import 3D / Splat File…", color = colors.accent) },
                        onClick = {
                            show3DMenu = false
                            onImport3DModel()
                        },
                        modifier = Modifier.testTag("chooser_3d_import")
                    )
                }
            }
            ToolbarPill(
                icon = Icons.Rounded.Videocam,
                label = "Camera",
                onClick = onAddCamera3D,
                testTag = "toolbar_default_camera"
            )
            ToolbarPill(
                icon = Icons.Rounded.Flag,
                label = "Marker",
                onClick = onAddMarker,
                testTag = "toolbar_default_marker"
            )
            ToolbarPill(
                icon = Icons.Rounded.ViewInAr,
                label = viewportMode.label,
                highlighted = viewportMode == com.example.model.ViewportMode.MODE_3D,
                onClick = onToggleViewportMode,
                testTag = "toolbar_default_viewport_mode"
            )
            ToolbarPill(
                icon = Icons.Rounded.Title,
                label = "Text",
                onClick = onAddTextClick,
                testTag = "toolbar_default_text"
            )
            ToolbarPill(
                icon = Icons.Rounded.ClosedCaption,
                label = "Caption",
                onClick = onAddCaptionClick,
                testTag = "toolbar_default_caption"
            )
            ToolbarPill(
                icon = Icons.Rounded.AutoAwesome,
                label = "Voice TTS",
                onClick = onOpenTtsClick,
                testTag = "toolbar_default_tts"
            )
            ToolbarPill(
                icon = Icons.Rounded.SelectAll,
                label = if (isMultiSelectMode) "Multi On" else "Multi",
                highlighted = isMultiSelectMode,
                onClick = onToggleMultiSelect,
                testTag = "toolbar_default_multiselect"
            )
            ToolbarPill(
                icon = Icons.Rounded.Palette,
                label = "Color",
                onClick = onOpenColorClick,
                testTag = "toolbar_default_color"
            )
            ToolbarPill(
                icon = Icons.Rounded.GraphicEq,
                label = "Sound",
                onClick = onOpenMasteringClick,
                testTag = "toolbar_default_sound"
            )
            ToolbarPill(
                icon = Icons.Rounded.IosShare,
                label = "Export",
                onClick = onOpenExportClick,
                testTag = "toolbar_default_export"
            )
        } else if (selectedClips.size > 1) {
            // Multi-Selection Group Toolbar
            ToolbarPill(
                icon = Icons.Rounded.Check,
                label = "Done (${selectedClips.size})",
                highlighted = true,
                onClick = onDeselectClick,
                testTag = "toolbar_multi_done"
            )
            ToolbarPill(
                icon = Icons.Rounded.AutoAwesome,
                label = "Agent",
                highlighted = isAgentMode,
                onClick = onToggleAgentClick,
                testTag = "toolbar_multi_agent"
            )
            ToolbarPill(
                icon = Icons.Rounded.ContentCut,
                label = "Split",
                onClick = onSplitClick,
                testTag = "toolbar_multi_split"
            )
            ToolbarPill(
                icon = Icons.Rounded.DeleteSweep,
                label = "Ripple Del",
                isDanger = true,
                onClick = onRippleDeleteClick,
                testTag = "toolbar_multi_ripple_delete"
            )
            val canAudioSync = selectedClips.any { it.type == MediaType.AUDIO } &&
                selectedClips.any { it.type == MediaType.VIDEO || it.type == MediaType.AUDIO }
            if (canAudioSync) {
                ToolbarPill(
                    icon = Icons.Rounded.GraphicEq,
                    label = "Audio Sync",
                    highlighted = true,
                    onClick = onAudioSyncClick,
                    testTag = "toolbar_multi_audio_sync"
                )
            }
            ToolbarPill(
                icon = Icons.Rounded.SelectAll,
                label = "Multi",
                highlighted = true,
                onClick = onToggleMultiSelect,
                testTag = "toolbar_multi_toggle"
            )
            ToolbarPill(
                icon = Icons.Rounded.RestartAlt,
                label = "Reset Xform",
                onClick = onResetTransform,
                testTag = "toolbar_multi_reset"
            )
            ToolbarPill(
                icon = Icons.Rounded.DeleteOutline,
                label = "Delete (${selectedClips.size})",
                isDanger = true,
                onClick = onDeleteClick,
                testTag = "toolbar_multi_delete"
            )
        } else {
            // Single Clip Contextual Toolbar tailored by Clip Type!
            ToolbarPill(
                icon = Icons.Rounded.Check,
                label = "Done",
                highlighted = true,
                onClick = onDeselectClick,
                testTag = "toolbar_clip_done"
            )
            ToolbarPill(
                icon = Icons.Rounded.AutoAwesome,
                label = "Agent",
                highlighted = isAgentMode,
                onClick = onToggleAgentClick,
                testTag = "toolbar_clip_agent"
            )
            ToolbarPill(
                icon = Icons.Rounded.ContentCut,
                label = "Split",
                onClick = onSplitClick,
                testTag = "toolbar_clip_split"
            )
            ToolbarPill(
                icon = Icons.Rounded.DeleteSweep,
                label = "Ripple Del",
                isDanger = true,
                onClick = onRippleDeleteClick,
                testTag = "toolbar_clip_ripple_delete"
            )
            ToolbarPill(
                icon = Icons.Rounded.AutoAwesome,
                label = "AI Tools",
                onClick = { onOpenAiToolsClick(primary.id) },
                testTag = "toolbar_ai_tools"
            )

            when (primary.type) {
                MediaType.AUDIO -> {
                    ToolbarPill(
                        icon = Icons.Rounded.GraphicEq,
                        label = "Audio FX (${primary.effects.count { it.enabled }})",
                        highlighted = activeInspectorTab == ActiveInspectorTab.AUDIO_MIX,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.AUDIO_MIX) },
                        testTag = "toolbar_audio_fx"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Tune,
                        label = "Interp",
                        highlighted = activeInspectorTab == ActiveInspectorTab.INTERPOLATION,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.INTERPOLATION) },
                        testTag = "toolbar_audio_interp"
                    )
                    ToolbarPill(
                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                        label = if (primary.transitionIn != null || primary.transitionOut != null) {
                            "Tr: ${(primary.transitionIn ?: primary.transitionOut)?.audioType?.displayName ?: "Fade"}"
                        } else "Transition",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TRANSITION,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TRANSITION) },
                        testTag = "toolbar_audio_transition"
                    )
                    ToolbarPill(
                        icon = if (primary.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        label = if (primary.muted) "Muted" else "Vol ${(primary.volume * 100).toInt()}%",
                        onClick = onToggleClipMuteClick,
                        testTag = "toolbar_audio_mute"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Speed,
                        label = "${primary.speed}x",
                        onClick = onCycleSpeedClick,
                        testTag = "toolbar_audio_speed"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Tune,
                        label = "Sound",
                        onClick = onOpenMasteringClick,
                        testTag = "toolbar_audio_sound"
                    )
                }

                MediaType.TEXT, MediaType.CAPTION -> {
                    ToolbarPill(
                        icon = Icons.Rounded.Edit,
                        label = "Style / Fonts",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TEXT_STYLE,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TEXT_STYLE) },
                        testTag = "toolbar_text_style"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "Effects (${primary.effects.size})",
                        highlighted = activeInspectorTab == ActiveInspectorTab.EFFECTS,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.EFFECTS) },
                        testTag = "toolbar_text_effects"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.OpenWith,
                        label = "Transform",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TRANSFORM,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TRANSFORM) },
                        testTag = "toolbar_text_transform"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.CenterFocusStrong,
                        label = "Mask (${primary.masks.size})",
                        highlighted = activeInspectorTab == ActiveInspectorTab.MASKS,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.MASKS) },
                        testTag = "toolbar_text_masks"
                    )
                    ToolbarPill(
                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                        label = "Transition",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TRANSITION,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TRANSITION) },
                        testTag = "toolbar_text_transition"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Diamond,
                        label = "Keyframe",
                        highlighted = activeInspectorTab == ActiveInspectorTab.KEYFRAMES,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.KEYFRAMES) },
                        testTag = "toolbar_text_keyframe"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Tune,
                        label = "Interp",
                        highlighted = activeInspectorTab == ActiveInspectorTab.INTERPOLATION,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.INTERPOLATION) },
                        testTag = "toolbar_text_interp"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Palette,
                        label = "Color",
                        onClick = onOpenColorClick,
                        testTag = "toolbar_text_color"
                    )
                }

                MediaType.OBJECT_3D -> {
                    ToolbarPill(
                        icon = Icons.Rounded.ViewInAr,
                        label = "3D",
                        highlighted = activeInspectorTab == ActiveInspectorTab.OBJECT_3D,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.OBJECT_3D) },
                        testTag = "toolbar_clip_3d"
                    )
                    val spec = primary.object3D
                    if (spec != null && spec.parts.size > 1 && spec.activePartFilterId == null) {
                        ToolbarPill(
                            icon = Icons.Rounded.AccountTree,
                            label = "Expand (${spec.parts.size})",
                            highlighted = true,
                            onClick = { onExpand3DParts(primary.id) },
                            testTag = "toolbar_clip_expand_parts"
                        )
                    }
                    ToolbarPill(
                        icon = Icons.Rounded.Route,
                        label = "Path",
                        highlighted = activeInspectorTab == ActiveInspectorTab.PATH,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.PATH) },
                        testTag = "toolbar_clip_3d_path"
                    )
                }

                MediaType.CAMERA_3D -> {
                    ToolbarPill(
                        icon = Icons.Rounded.Videocam,
                        label = "Camera",
                        highlighted = activeInspectorTab == ActiveInspectorTab.CAMERA,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.CAMERA) },
                        testTag = "toolbar_clip_camera"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Route,
                        label = "Path",
                        highlighted = activeInspectorTab == ActiveInspectorTab.PATH,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.PATH) },
                        testTag = "toolbar_clip_cam_path"
                    )
                }

                MediaType.VIDEO, MediaType.IMAGE, MediaType.SHAPE -> {
                    if (primary.shapeSpec != null) {
                        ToolbarPill(
                            icon = Icons.Rounded.Category,
                            label = "Shape",
                            highlighted = activeInspectorTab == ActiveInspectorTab.SHAPE,
                            onClick = { onOpenInspectorTab(ActiveInspectorTab.SHAPE) },
                            testTag = "toolbar_clip_shape"
                        )
                    }
                    ToolbarPill(
                        icon = Icons.Rounded.Route,
                        label = "Path",
                        highlighted = activeInspectorTab == ActiveInspectorTab.PATH,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.PATH) },
                        testTag = "toolbar_clip_path"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "Effects (${primary.effects.count { it.enabled }})",
                        highlighted = activeInspectorTab == ActiveInspectorTab.EFFECTS,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.EFFECTS) },
                        testTag = "toolbar_clip_effects"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.CenterFocusStrong,
                        label = "Mask (${primary.masks.count { it.enabled }})",
                        highlighted = activeInspectorTab == ActiveInspectorTab.MASKS,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.MASKS) },
                        testTag = "toolbar_clip_masks"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.CenterFocusStrong,
                        label = "Track",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TRACKING,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TRACKING) },
                        testTag = "toolbar_clip_tracking"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.AutoFixHigh,
                        label = "Warp",
                        highlighted = activeInspectorTab == ActiveInspectorTab.WARP,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.WARP) },
                        testTag = "toolbar_clip_warp"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.GraphicEq,
                        label = "Script",
                        highlighted = activeInspectorTab == ActiveInspectorTab.SCRIPT,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.SCRIPT) },
                        testTag = "toolbar_clip_script"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Multicam",
                        highlighted = activeInspectorTab == ActiveInspectorTab.MULTICAM,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.MULTICAM) },
                        testTag = "toolbar_clip_multicam"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.OpenWith,
                        label = "Transform",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TRANSFORM,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TRANSFORM) },
                        testTag = "toolbar_clip_transform"
                    )
                    ToolbarPill(
                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                        label = if (primary.transitionIn != null || primary.transitionOut != null) {
                            "FX: ${(primary.transitionIn ?: primary.transitionOut)?.type?.displayName ?: "None"}"
                        } else "Transition",
                        highlighted = activeInspectorTab == ActiveInspectorTab.TRANSITION,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.TRANSITION) },
                        testTag = "toolbar_clip_transition"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Diamond,
                        label = "Keyframe",
                        highlighted = activeInspectorTab == ActiveInspectorTab.KEYFRAMES,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.KEYFRAMES) },
                        testTag = "toolbar_clip_keyframe"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Tune,
                        label = "Interp",
                        highlighted = activeInspectorTab == ActiveInspectorTab.INTERPOLATION,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.INTERPOLATION) },
                        testTag = "toolbar_clip_interp"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Palette,
                        label = "Color",
                        onClick = onOpenColorClick,
                        testTag = "toolbar_clip_color"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Speed,
                        label = if (primary.speedCurveEnabled) "Curve" else "${primary.speed}x",
                        highlighted = primary.speedCurveEnabled,
                        onClick = onCycleSpeedClick,
                        testTag = "toolbar_clip_speed"
                    )
                    ToolbarPill(
                        icon = Icons.Rounded.Tune,
                        label = "Speed Curve",
                        highlighted = activeInspectorTab == ActiveInspectorTab.KEYFRAMES && primary.speedCurveEnabled,
                        onClick = { onOpenInspectorTab(ActiveInspectorTab.KEYFRAMES) },
                        testTag = "toolbar_clip_speed_curve"
                    )
                    if (primary.type == MediaType.VIDEO) {
                        ToolbarPill(
                            icon = if (primary.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            label = if (primary.muted) "Muted" else "Audio",
                            onClick = onToggleClipMuteClick,
                            testTag = "toolbar_clip_mute"
                        )
                        if (primary.linkedGroupId == null) {
                            ToolbarPill(
                                icon = Icons.Rounded.GraphicEq,
                                label = "Audio FX",
                                highlighted = activeInspectorTab == ActiveInspectorTab.AUDIO_MIX,
                                onClick = { onOpenInspectorTab(ActiveInspectorTab.AUDIO_MIX) },
                                testTag = "toolbar_video_audio_fx"
                            )
                        }
                        if (primary.uriString.isNotBlank()) {
                            ToolbarPill(
                                icon = Icons.Rounded.AutoAwesome,
                                label = "Transcribe",
                                onClick = { onTranscribeClipClick(primary.id) },
                                testTag = "toolbar_transcribe_clip"
                            )
                        }
                    }
                }
            }

            if (primary.linkedGroupId != null) {
                ToolbarPill(
                    icon = Icons.Rounded.LinkOff,
                    label = "Unlink",
                    onClick = { onUnlinkClick(primary.id) },
                    testTag = "toolbar_clip_unlink"
                )
            }

            ToolbarPill(
                icon = Icons.Rounded.SelectAll,
                label = if (isMultiSelectMode) "Multi On" else "Multi",
                highlighted = isMultiSelectMode,
                onClick = onToggleMultiSelect,
                testTag = "toolbar_clip_multi"
            )
            ToolbarPill(
                icon = Icons.Rounded.ContentCopy,
                label = "Duplicate",
                onClick = onDuplicateClick,
                testTag = "toolbar_clip_duplicate"
            )
            ToolbarPill(
                icon = Icons.Rounded.DeleteOutline,
                label = "Delete",
                isDanger = true,
                onClick = onDeleteClick,
                testTag = "toolbar_clip_delete"
            )
        }
    }
}

@Composable
private fun ToolbarPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    isDanger: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    val bg = if (highlighted) colors.accentContainer else colors.card
    val tint = when {
        isDanger -> colors.error
        highlighted -> colors.accent
        else -> colors.textPrimary
    }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(0.6.dp, if (highlighted) colors.accent else colors.border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint
        )
    }
}
