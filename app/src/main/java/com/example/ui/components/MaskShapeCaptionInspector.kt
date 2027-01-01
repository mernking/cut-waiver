package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.BundledFontCatalog
import com.example.engine.BundledFontCategory
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.SrtParserAndFontEngine
import com.example.engine.TransformMath
import com.example.engine.formatDurationShort
import com.example.model.CaptionStylePreset
import com.example.model.CaptionWordTiming
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.CustomFontEntry
import com.example.model.MaskCombineMode
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.model.ShapeFillMode
import com.example.model.ShapeType
import com.example.model.TextAlignMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MaskInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    selectedMaskId: String?,
    autoKeyframeEnabled: Boolean,
    isProcessingAiTask: Boolean,
    onSelectMask: (String?) -> Unit,
    onAddMask: (MaskType) -> Unit,
    onUpdateMask: (ClipMask) -> Unit,
    onRemoveMask: (String) -> Unit,
    onToggleMaskKeyframe: (String) -> Unit,
    onPrevMaskKeyframe: (String) -> Unit,
    onNextMaskKeyframe: (String) -> Unit,
    onMotionTrackMask: (String) -> Unit,
    onCreateMaskLayer: (String) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val activeMask = clip.masks.firstOrNull { it.id == selectedMaskId } ?: clip.masks.firstOrNull()
    val localMs = TransformMath.clampClipLocalMs(clip, playheadMs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Add Mask Picker Row (all 9 MaskTypes)
        Text("Add Mask Layer", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val noMask = clip.masks.isEmpty() || clip.masks.none { it.enabled }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (noMask) colors.accentContainer else colors.card)
                    .border(0.7.dp, if (noMask) colors.accent else colors.border, RoundedCornerShape(10.dp))
                    .clickable {
                        clip.masks.forEach { onRemoveMask(it.id) }
                    }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
                    .testTag("mask_none_clear"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("None", style = MaterialTheme.typography.labelSmall, color = if (noMask) colors.accent else colors.textPrimary)
            }
            MaskType.entries.forEach { mType ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.card)
                        .border(0.7.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable { onAddMask(mType) }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .testTag("add_mask_${mType.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(13.dp))
                    Text(mType.displayName, style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                }
            }
        }

        // Attached Masks Pills
        if (clip.masks.isEmpty()) {
            Text(
                text = "Tap a mask type above to isolate parts of this clip or apply FX inside a region.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            clip.masks.forEachIndexed { idx, mask ->
                val isSel = mask.id == activeMask?.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) colors.accentContainer else colors.panel)
                        .border(0.8.dp, if (isSel) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onSelectMask(mask.id) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("mask_pill_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "${idx + 1}. ${mask.type.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) colors.accent else colors.textPrimary
                    )
                    Icon(
                        imageVector = if (mask.enabled) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = "Toggle mask",
                        tint = if (mask.enabled) colors.textSecondary else colors.error,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { onUpdateMask(mask.copy(enabled = !mask.enabled)) }
                    )
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove mask",
                        tint = colors.error,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { onRemoveMask(mask.id) }
                    )
                }
            }
        }

        if (activeMask != null) {
            val eval = ShapeAndMaskEngine.evaluateMaskAt(activeMask, localMs)
            val hasKf = activeMask.keyframes.any { abs(it.timeOffsetMs - localMs) <= 60L }

            // Combine Mode + Scope + Invert Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaskCombineMode.entries.forEach { mode ->
                    val sel = activeMask.combineMode == mode
                    ChipPill(
                        label = mode.displayName,
                        selected = sel,
                        accent = colors.clipBlue,
                        onClick = { onUpdateMask(activeMask.copy(combineMode = mode)) },
                        testTag = "mask_combine_${mode.name.lowercase()}"
                    )
                }
                MaskScope.entries.forEach { scope ->
                    val sel = activeMask.scope == scope
                    ChipPill(
                        label = scope.displayName,
                        selected = sel,
                        accent = colors.accent,
                        onClick = { onUpdateMask(activeMask.copy(scope = scope)) },
                        testTag = "mask_scope_${scope.name.lowercase()}"
                    )
                }
                ChipPill(
                    label = if (activeMask.inverted) "Inverted" else "Invert",
                    selected = activeMask.inverted,
                    accent = colors.error,
                    onClick = { onUpdateMask(activeMask.copy(inverted = !activeMask.inverted)) },
                    testTag = "mask_invert_toggle"
                )
            }

            if (activeMask.type == MaskType.TRACKING) {
                Button(
                    onClick = { onMotionTrackMask(activeMask.id) },
                    enabled = !isProcessingAiTask,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentContainer,
                        contentColor = colors.accent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mask_run_motion_track")
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (isProcessingAiTask) "Tracking frames..." else "Auto Motion Track Across Clip")
                }
            }

            if (clip.type == MediaType.VIDEO || clip.type == MediaType.IMAGE) {
                OutlinedButton(
                    onClick = { onCreateMaskLayer(activeMask.id) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mask_create_layer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "Create Linked Mask Layer",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent
                    )
                }
            }

            // Keyframe Header Bar
            KeyframeControlsBar(
                label = "${activeMask.type.displayName} Keyframes (${activeMask.keyframes.size})",
                hasKfHere = hasKf,
                autoOn = autoKeyframeEnabled,
                accent = colors.accent,
                onPrev = { onPrevMaskKeyframe(activeMask.id) },
                onToggle = { onToggleMaskKeyframe(activeMask.id) },
                onNext = { onNextMaskKeyframe(activeMask.id) }
            )

            // Mask Geometry Sliders (Drag directly on preview too!)
            val updateGeo: (ClipMask.() -> ClipMask) -> Unit = { transform ->
                onUpdateMask(
                    activeMask.copy(
                        centerX = eval.centerX,
                        centerY = eval.centerY,
                        width = eval.width,
                        height = eval.height,
                        rotationDeg = eval.rotationDeg,
                        cornerRadius = eval.cornerRadius,
                        feather = eval.feather,
                        expansion = eval.expansion,
                        opacity = eval.opacity
                    ).transform()
                )
            }

            if (activeMask.type != MaskType.LUMA && activeMask.type != MaskType.CHROMA && activeMask.type != MaskType.MAGIC_AI) {
                CompactSlider("Center X", "${(eval.centerX * 100).toInt()}%", eval.centerX, 0f..1f, colors.accent) {
                    updateGeo { copy(centerX = it) }
                }
                CompactSlider("Center Y", "${(eval.centerY * 100).toInt()}%", eval.centerY, 0f..1f, colors.accent) {
                    updateGeo { copy(centerY = it) }
                }
                CompactSlider("Width", "${(eval.width * 100).toInt()}%", eval.width, 0.05f..1.4f, colors.accent) {
                    updateGeo { copy(width = it) }
                }
                CompactSlider("Height", "${(eval.height * 100).toInt()}%", eval.height, 0.05f..1.4f, colors.accent) {
                    updateGeo { copy(height = it) }
                }
                CompactSlider("Rotation", String.format(Locale.US, "%.0f°", eval.rotationDeg), eval.rotationDeg, -180f..180f, colors.accent) {
                    updateGeo { copy(rotationDeg = it) }
                }
            }

            if (activeMask.type == MaskType.RECTANGLE) {
                CompactSlider("Corner Radius", "${(eval.cornerRadius * 100).toInt()}%", eval.cornerRadius, 0f..0.5f, colors.accent) {
                    updateGeo { copy(cornerRadius = it) }
                }
            }
            if (activeMask.type == MaskType.LUMA) {
                CompactSlider("Luma Min", "${(activeMask.thresholdMin * 100).toInt()}%", activeMask.thresholdMin, 0f..1f, colors.accent) {
                    onUpdateMask(activeMask.copy(thresholdMin = it.coerceAtMost(activeMask.thresholdMax)))
                }
                CompactSlider("Luma Max", "${(activeMask.thresholdMax * 100).toInt()}%", activeMask.thresholdMax, 0f..1f, colors.accent) {
                    onUpdateMask(activeMask.copy(thresholdMax = it.coerceAtLeast(activeMask.thresholdMin)))
                }
            }
            if (activeMask.type == MaskType.CHROMA) {
                CompactSlider("Target Hue", "${activeMask.chromaHueDeg.toInt()}°", activeMask.chromaHueDeg, 0f..360f, colors.audioGreen) {
                    onUpdateMask(activeMask.copy(chromaHueDeg = it))
                }
            }

            CompactSlider("Feather", "${(eval.feather * 100).toInt()}%", eval.feather, 0f..0.8f, colors.accent) {
                updateGeo { copy(feather = it) }
            }
            CompactSlider("Expansion", String.format(Locale.US, "%+.0f%%", eval.expansion * 100f), eval.expansion, -0.35f..0.35f, colors.accent) {
                updateGeo { copy(expansion = it) }
            }
            CompactSlider("Mask Opacity", "${(eval.opacity * 100).toInt()}%", eval.opacity, 0f..1f, colors.accent) {
                updateGeo { copy(opacity = it) }
            }

            // Clip Active Range Slider
            val maxDurF = clip.durationMs.coerceAtLeast(400L).toFloat()
            Text(
                text = "Mask Range · ${formatDurationShort(activeMask.rangeStartMs)} – ${formatDurationShort(activeMask.rangeEndMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            RangeSlider(
                value = activeMask.rangeStartMs.toFloat().coerceIn(0f, maxDurF)..activeMask.rangeEndMs.toFloat().coerceIn(0f, maxDurF),
                onValueChange = { r ->
                    onUpdateMask(activeMask.copy(rangeStartMs = r.start.toLong(), rangeEndMs = r.endInclusive.toLong()))
                },
                valueRange = 0f..maxDurF,
                colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.border),
                modifier = Modifier.fillMaxWidth().height(24.dp)
            )
        }
    }
}

@Composable
fun ShapeInspectorPane(
    clip: TimelineClip,
    playheadMs: Long,
    autoKeyframeEnabled: Boolean,
    onUpdateShape: (ClipShapeSpec) -> Unit,
    onToggleShapeKeyframe: () -> Unit,
    onPrevShapeKeyframe: () -> Unit,
    onNextShapeKeyframe: () -> Unit
) {
    val colors = LocalGradenColors.current
    val spec = clip.shapeSpec ?: ClipShapeSpec()
    val localMs = TransformMath.clampClipLocalMs(clip, playheadMs)
    val eval = ShapeAndMaskEngine.evaluateShapeAt(spec, localMs)
    val hasKf = spec.keyframes.any { abs(it.timeOffsetMs - localMs) <= 60L }

    val updateSpec: (ClipShapeSpec.() -> ClipShapeSpec) -> Unit = { fn ->
        onUpdateShape(
            spec.copy(
                cornerRadiusDp = eval.cornerRadiusDp,
                sides = eval.sides,
                innerRadiusRatio = eval.innerRadiusRatio,
                strokeWidthDp = eval.strokeWidthDp,
                fillColorHex = eval.fillColorHex,
                strokeColorHex = eval.strokeColorHex,
                widthFraction = eval.widthFraction,
                heightFraction = eval.heightFraction,
                fillMode = eval.fillMode,
                fillGradientEndHex = eval.fillGradientEndHex,
                fillGradientAngleDeg = eval.fillGradientAngleDeg
            ).fn()
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Shape Type", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShapeType.entries.forEach { sType ->
                ChipPill(
                    label = sType.displayName,
                    selected = spec.type == sType,
                    accent = colors.accent,
                    onClick = { updateSpec { copy(type = sType) } },
                    testTag = "shape_type_${sType.name.lowercase()}"
                )
            }
        }

        KeyframeControlsBar(
            label = "Shape Keyframes (${spec.keyframes.size})",
            hasKfHere = hasKf,
            autoOn = autoKeyframeEnabled,
            accent = colors.accent,
            onPrev = onPrevShapeKeyframe,
            onToggle = onToggleShapeKeyframe,
            onNext = onNextShapeKeyframe
        )

        CompactSlider("Width", "${(eval.widthFraction * 100).toInt()}%", eval.widthFraction, 0.08f..0.95f, colors.accent) {
            updateSpec { copy(widthFraction = it) }
        }
        CompactSlider("Height", "${(eval.heightFraction * 100).toInt()}%", eval.heightFraction, 0.08f..0.95f, colors.accent) {
            updateSpec { copy(heightFraction = it) }
        }
        if (spec.type.supportsRadius) {
            CompactSlider("Corner Radius", "${eval.cornerRadiusDp.toInt()} dp", eval.cornerRadiusDp, 0f..140f, colors.accent) {
                updateSpec { copy(cornerRadiusDp = it) }
            }
        }
        if (spec.type.supportsSides) {
            CompactSlider("Sides / Points", "${eval.sides}", eval.sides.toFloat(), 3f..14f, colors.accent) {
                updateSpec { copy(sides = it.roundToInt().coerceIn(3, 16)) }
            }
        }
        if (spec.type == ShapeType.STAR) {
            CompactSlider("Inner Ratio", "${(eval.innerRadiusRatio * 100).toInt()}%", eval.innerRadiusRatio, 0.2f..0.85f, colors.accent) {
                updateSpec { copy(innerRadiusRatio = it) }
            }
        }
        CompactSlider("Stroke Width", "${eval.strokeWidthDp.toInt()} dp", eval.strokeWidthDp, 0f..36f, colors.accent) {
            updateSpec { copy(strokeWidthDp = it) }
        }
        CompactSlider("Fill Opacity", "${(spec.fillAlpha * 100).toInt()}%", spec.fillAlpha, 0f..1f, colors.accent) {
            updateSpec { copy(fillAlpha = it) }
        }

        // Fill Mode: Solid / Linear / Radial / Sweep
        Text("Fill Style", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShapeFillMode.entries.forEach { mode ->
                ChipPill(
                    label = mode.displayName,
                    selected = eval.fillMode == mode,
                    accent = colors.accent,
                    onClick = { updateSpec { copy(fillMode = mode) } },
                    testTag = "shape_fill_mode_${mode.name.lowercase()}"
                )
            }
        }

        // Live Fill Preview Bar (with checkerboard underneath so transparency & gradients are clear)
        ShapeFillPreviewStrip(
            mode = eval.fillMode,
            startHex = eval.fillColorHex,
            endHex = eval.fillGradientEndHex,
            angleDeg = eval.fillGradientAngleDeg,
            fillAlpha = spec.fillAlpha,
            borderColor = colors.border
        )

        if (eval.fillMode != ShapeFillMode.SOLID) {
            Text("Gradient Presets", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            val gradPresets = listOf(
                Triple("Sunset", 0xFFFF7A18L, 0xFFAF002DL),
                Triple("Ocean", 0xFF06B6D4L, 0xFF3B82F6L),
                Triple("Neon", 0xFFA855F7L, 0xFFEC4899L),
                Triple("Emerald", 0xFF10B981L, 0xFF0EA5E9L),
                Triple("Fade Out", 0xFF111827L, 0x00111827L),
                Triple("Glass", 0xCCFFFFFFL, 0x1AFFFFFFL)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                gradPresets.forEach { (name, sHex, eHex) ->
                    val isSel = eval.fillColorHex == sHex && eval.fillGradientEndHex == eHex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable {
                                updateSpec {
                                    copy(
                                        fillColorHex = sHex,
                                        fillGradientEndHex = eHex
                                    )
                                }
                            }
                            .testTag("shape_grad_preset_${name.lowercase().replace(' ', '_')}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(if (isSel) 2.dp else 0.8.dp, if (isSel) colors.accent else colors.border, RoundedCornerShape(8.dp))
                        ) {
                            CheckerboardBackdrop(modifier = Modifier.fillMaxSize())
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brush.linearGradient(listOf(Color(sHex), Color(eHex))))
                            )
                        }
                        Text(name, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = colors.textSecondary)
                    }
                }
            }

            if (eval.fillMode == ShapeFillMode.LINEAR_GRADIENT || eval.fillMode == ShapeFillMode.SWEEP_GRADIENT) {
                CompactSlider(
                    label = "Gradient Angle",
                    valueText = "${eval.fillGradientAngleDeg.roundToInt()}°",
                    value = eval.fillGradientAngleDeg,
                    range = 0f..360f,
                    accent = colors.accent
                ) {
                    updateSpec { copy(fillGradientAngleDeg = it) }
                }
            }
        }

        // Fill (or Start), End (when gradient), & Stroke Color Swatches with Transparent + Custom ARGB
        val swatches = listOf(
            0x00000000L, // Transparent / None
            0xFFFF9100L,
            0xFFFFFFFFL,
            0xFF3B82F6L,
            0xFF22C55EL,
            0xFFEF4444L,
            0xFFA855F7L,
            0xFFEC4899L,
            0xFF06B6D4L,
            0xFF111827L
        )
        SwatchRow(
            label = if (eval.fillMode == ShapeFillMode.SOLID) "Fill Color" else "Gradient Start",
            swatches = swatches,
            selectedHex = eval.fillColorHex,
            accent = colors.accent,
            allowCustom = true,
            testTagPrefix = "shape_fill_swatch"
        ) { hex ->
            updateSpec { copy(fillColorHex = hex) }
        }
        if (eval.fillMode != ShapeFillMode.SOLID) {
            SwatchRow(
                label = "Gradient End",
                swatches = swatches,
                selectedHex = eval.fillGradientEndHex,
                accent = colors.accent,
                allowCustom = true,
                testTagPrefix = "shape_grad_end_swatch"
            ) { hex ->
                updateSpec { copy(fillGradientEndHex = hex) }
            }
        }
        SwatchRow(
            label = "Stroke Color",
            swatches = swatches,
            selectedHex = eval.strokeColorHex,
            accent = colors.accent,
            allowCustom = true,
            testTagPrefix = "shape_stroke_swatch"
        ) { hex ->
            updateSpec { copy(strokeColorHex = hex) }
        }
    }
}

@Composable
internal fun CheckerboardBackdrop(
    modifier: Modifier = Modifier,
    cellDp: Float = 5f
) {
    Canvas(modifier = modifier) {
        val cellPx = (cellDp * density).coerceAtLeast(3f)
        val light = Color(0xFFCCCCCC)
        val dark = Color(0xFF8E8E8E)
        drawRect(color = light)
        val cols = (size.width / cellPx).toInt() + 1
        val rows = (size.height / cellPx).toInt() + 1
        for (r in 0..rows) {
            for (c in 0..cols) {
                if ((r + c) % 2 == 1) {
                    drawRect(
                        color = dark,
                        topLeft = Offset(c * cellPx, r * cellPx),
                        size = Size(cellPx, cellPx)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShapeFillPreviewStrip(
    mode: ShapeFillMode,
    startHex: Long,
    endHex: Long,
    angleDeg: Float,
    fillAlpha: Float,
    borderColor: Color
) {
    val startCol = Color(startHex).let { it.copy(alpha = (it.alpha * fillAlpha).coerceIn(0f, 1f)) }
    val endCol = Color(endHex).let { it.copy(alpha = (it.alpha * fillAlpha).coerceIn(0f, 1f)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(0.8.dp, borderColor, RoundedCornerShape(8.dp))
    ) {
        CheckerboardBackdrop(modifier = Modifier.fillMaxSize())
        Canvas(modifier = Modifier.fillMaxSize()) {
            val brush = when (mode) {
                ShapeFillMode.SOLID -> Brush.linearGradient(listOf(startCol, startCol))
                ShapeFillMode.LINEAR_GRADIENT -> {
                    val rad = angleDeg * PI / 180.0
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val dx = cos(rad).toFloat() * cx
                    val dy = sin(rad).toFloat() * cy
                    Brush.linearGradient(
                        colors = listOf(startCol, endCol),
                        start = Offset(cx - dx, cy - dy),
                        end = Offset(cx + dx, cy + dy)
                    )
                }
                ShapeFillMode.RADIAL_GRADIENT -> Brush.radialGradient(
                    colors = listOf(startCol, endCol),
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = (size.width * 0.55f).coerceAtLeast(1f)
                )
                ShapeFillMode.SWEEP_GRADIENT -> Brush.sweepGradient(
                    colors = listOf(startCol, endCol, startCol),
                    center = Offset(size.width * 0.5f, size.height * 0.5f)
                )
            }
            drawRect(brush = brush)
        }
    }
}

@Composable
fun TextStyleInspectorPane(
    clip: TimelineClip,
    uploadedFonts: List<CustomFontEntry>,
    isProcessingAiTask: Boolean,
    onEditTextClick: () -> Unit,
    onImportSrtClick: () -> Unit,
    onRunAutoCaptionsClick: () -> Unit,
    onUploadCustomFontClick: () -> Unit,
    onUpdateTextStyle: (
        preset: CaptionStylePreset?,
        textScale: Float?,
        align: TextAlignMode?,
        isBold: Boolean?,
        isItalic: Boolean?,
        textColorHex: Long?,
        bgColorHex: Long?,
        highlightColorHex: Long?,
        fontName: String?,
        fontFilePath: String?
    ) -> Unit,
    onUpdateWordTiming: (wordIndex: Int, newWord: String, startMs: Long?, endMs: Long?) -> Unit = { _, _, _, _ -> },
    onRegroupCaptionWords: (wordsPerClip: Int) -> Unit = {},
    onUpdateOutlineColor: (Long) -> Unit = {},
    onSyncStyleToTrack: () -> Unit = {},
    onOpenBatchCaptionEditor: () -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val context = LocalContext.current
    remember(context) {
        SrtParserAndFontEngine.init(context)
        true
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick Actions: Edit Copy / Batch Edit / Sync Track / Import .srt
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ActionMiniPill(
                icon = Icons.Rounded.Edit,
                label = "Edit Text",
                tint = colors.accent,
                onClick = onEditTextClick,
                modifier = Modifier.weight(1f),
                testTag = "text_style_edit_copy"
            )
            ActionMiniPill(
                icon = Icons.Rounded.FileUpload,
                label = "Import .srt",
                tint = colors.clipBlue,
                onClick = onImportSrtClick,
                modifier = Modifier.weight(1f),
                testTag = "text_style_import_srt"
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ActionMiniPill(
                icon = Icons.Rounded.ClosedCaption,
                label = "Batch Edit",
                tint = colors.textPurple,
                onClick = onOpenBatchCaptionEditor,
                modifier = Modifier.weight(1f),
                testTag = "text_style_batch_edit"
            )
            ActionMiniPill(
                icon = Icons.Rounded.Sync,
                label = "Sync Track",
                tint = colors.audioGreen,
                onClick = onSyncStyleToTrack,
                modifier = Modifier.weight(1f),
                testTag = "text_style_sync_track"
            )
        }

        // Animated Caption Style Preview Cards (4 shown inline; More opens full-screen modal like All Fonts)
        var showAllCaptionPresetsModal by remember { mutableStateOf(false) }
        val allCaptionPresets = remember { CaptionStylePreset.entries }
        val collapsedPresets = remember(clip.textStylePreset) {
            val base4 = allCaptionPresets.take(4)
            if (clip.textStylePreset in base4) base4 else (base4.take(3) + clip.textStylePreset)
        }
        val extraPresetCount = (allCaptionPresets.size - 4).coerceAtLeast(0)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Caption Styles (${allCaptionPresets.size}) · Live Preview",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (extraPresetCount > 0) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.cardHigh)
                        .border(0.7.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable { showAllCaptionPresetsModal = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("caption_presets_more_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = "Open all caption presets",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "More ($extraPresetCount)",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            collapsedPresets.forEach { preset ->
                CaptionStylePreviewCard(
                    preset = preset,
                    selected = clip.textStylePreset == preset,
                    onClick = { onUpdateTextStyle(preset, null, null, null, null, null, null, null, null, null) },
                    testTag = "caption_preset_${preset.name.lowercase()}"
                )
            }
        }

        if (showAllCaptionPresetsModal) {
            AllCaptionPresetsModal(
                selectedPreset = clip.textStylePreset,
                onSelectPreset = { preset ->
                    onUpdateTextStyle(preset, null, null, null, null, null, null, null, null, null)
                    showAllCaptionPresetsModal = false
                },
                onDismiss = { showAllCaptionPresetsModal = false }
            )
        }

        // Word-Level Timing Editor & Regroup Control for captions
        val words = remember(clip.id, clip.textContent, clip.durationMs, clip.wordTimings) {
            clip.wordTimings.ifEmpty {
                SrtParserAndFontEngine.computeWordTimings(clip.textContent.ifBlank { clip.name }, clip.durationMs)
            }
        }
        var editingWordIdx by remember { mutableIntStateOf(-1) }
        if (clip.type == MediaType.CAPTION && words.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Word Timing & Regroup (${words.size} words)",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                words.forEachIndexed { idx, wt ->
                    Column(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.cardHigh)
                            .border(0.7.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { editingWordIdx = idx }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                            .testTag("caption_word_chip_$idx"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = wt.word,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fs", wt.startMs / 1000f),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = colors.accent
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Split clip:",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                listOf(1, 2, 3, 4, 6, 8).forEach { count ->
                    ChipPill(
                        label = "$count w",
                        selected = false,
                        accent = colors.accent,
                        onClick = { onRegroupCaptionWords(count) },
                        testTag = "regroup_words_$count"
                    )
                }
            }

            if (editingWordIdx in words.indices) {
                val target = words[editingWordIdx]
                var draftWord by remember(editingWordIdx, target.word) { mutableStateOf(target.word) }
                var draftStartSec by remember(editingWordIdx, target.startMs) {
                    mutableStateOf(String.format(Locale.US, "%.2f", target.startMs / 1000f))
                }
                var draftEndSec by remember(editingWordIdx, target.endMs) {
                    mutableStateOf(String.format(Locale.US, "%.2f", target.endMs / 1000f))
                }
                AlertDialog(
                    onDismissRequest = { editingWordIdx = -1 },
                    containerColor = colors.panel,
                    title = { Text("Edit Word #${editingWordIdx + 1}", color = colors.textPrimary) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draftWord,
                                onValueChange = { draftWord = it },
                                label = { Text("Word") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("caption_word_edit_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = draftStartSec,
                                    onValueChange = { draftStartSec = it },
                                    label = { Text("Start (s)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = draftEndSec,
                                    onValueChange = { draftEndSec = it },
                                    label = { Text("End (s)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val sMs = draftStartSec.toFloatOrNull()?.let { (it * 1000f).roundToInt().toLong() }
                                val eMs = draftEndSec.toFloatOrNull()?.let { (it * 1000f).roundToInt().toLong() }
                                onUpdateWordTiming(editingWordIdx, draftWord, sMs, eMs)
                                editingWordIdx = -1
                            },
                            modifier = Modifier.testTag("caption_word_save_button")
                        ) {
                            Text("Save", color = colors.accent)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingWordIdx = -1 }) {
                            Text("Cancel", color = colors.textSecondary)
                        }
                    }
                )
            }
        }

        // Font Family Visual Aa Preview Strip + All Fonts Grid Dialog
        var showAllFontsModal by remember { mutableStateOf(false) }
        val builtinFonts = remember {
            listOf(
                CustomFontEntry("System Bold", ""),
                CustomFontEntry("System Sans", ""),
                CustomFontEntry("System Serif", ""),
                CustomFontEntry("System Mono", "")
            )
        }
        val bundledFonts = remember { BundledFontCatalog.customFontEntries }
        val allFonts = remember(uploadedFonts) {
            (builtinFonts + bundledFonts + uploadedFonts)
                .distinctBy { "${it.name.lowercase()}::${it.filePath}" }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Font · ${clip.fontName}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.cardHigh)
                        .border(0.7.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable { showAllFontsModal = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("text_style_all_fonts_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.GridView, contentDescription = "All Fonts", tint = colors.textPrimary, modifier = Modifier.size(13.dp))
                    Text("More (${allFonts.size})", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.cardHigh)
                        .border(0.7.dp, colors.accent, RoundedCornerShape(10.dp))
                        .clickable(onClick = onUploadCustomFontClick)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("text_style_upload_font"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Import Font Folder", tint = colors.accent, modifier = Modifier.size(13.dp))
                    Text("Font Folder", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            allFonts.forEach { font ->
                val isBuiltIn = font.filePath.isBlank()
                val isSelected = if (isBuiltIn) {
                    clip.fontName == font.name && clip.fontFilePath.isNullOrBlank()
                } else {
                    clip.fontFilePath == font.filePath || (clip.fontFilePath.isNullOrBlank() && clip.fontName.equals(font.name, ignoreCase = true))
                }
                FontSpecimenCard(
                    font = font,
                    selected = isSelected,
                    compact = true,
                    onClick = {
                        onUpdateTextStyle(null, null, null, null, null, null, null, null, font.name, font.filePath)
                    },
                    testTag = if (isBuiltIn) {
                        "font_sys_${font.name.lowercase().replace(' ', '_')}"
                    } else {
                        "font_custom_${font.name.lowercase().replace(' ', '_')}"
                    }
                )
            }
        }

        if (showAllFontsModal) {
            AllFontsPickerModal(
                fonts = allFonts,
                selectedFontName = clip.fontName,
                selectedFontPath = clip.fontFilePath,
                onSelectFont = { entry ->
                    onUpdateTextStyle(null, null, null, null, null, null, null, null, entry.name, entry.filePath)
                    showAllFontsModal = false
                },
                onImportFolder = onUploadCustomFontClick,
                onDismiss = { showAllFontsModal = false }
            )
        }

        // Alignment + Bold / Italic
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextAlignMode.entries.forEach { align ->
                ChipPill(
                    label = align.displayName,
                    selected = clip.textAlign == align,
                    accent = colors.textPurple,
                    onClick = { onUpdateTextStyle(null, null, align, null, null, null, null, null, null, null) },
                    testTag = "text_align_${align.name.lowercase()}"
                )
            }
            ChipPill(
                label = "B",
                selected = clip.textIsBold,
                accent = colors.accent,
                onClick = { onUpdateTextStyle(null, null, null, !clip.textIsBold, null, null, null, null, null, null) },
                testTag = "text_bold_toggle"
            )
            ChipPill(
                label = "I",
                selected = clip.textIsItalic,
                accent = colors.accent,
                onClick = { onUpdateTextStyle(null, null, null, null, !clip.textIsItalic, null, null, null, null, null) },
                testTag = "text_italic_toggle"
            )
        }

        CompactSlider("Text Size", "${(clip.textScale * 100).toInt()}%", clip.textScale, 0.5f..2.6f, colors.textPurple) {
            onUpdateTextStyle(null, it, null, null, null, null, null, null, null, null)
        }

        val textSwatches = listOf(0x00000000L, 0xFFFFFFFFL, 0xFFFFD600L, 0xFFFF9100L, 0xFF38BDF8L, 0xFF22C55EL, 0xFFEF4444L, 0xFF111111L)
        val bgSwatches = listOf(0x00000000L, 0xB40C0C10L, 0xEE000000L, 0xD91E293BL, 0xCCF97316L, 0xCCFFFFFFL)
        val outlineSwatches = listOf(0x00000000L, 0xFF000000L, 0xFFFFFFFFL, 0xFFFFD600L, 0xFFEF4444L, 0xFF38BDF8L)
        SwatchRow("Text Color", textSwatches, clip.textColorHex, colors.textPurple, allowCustom = true, testTagPrefix = "color_text") { hex ->
            onUpdateTextStyle(null, null, null, null, null, hex, null, null, null, null)
        }
        SwatchRow("Box / Backdrop", bgSwatches, clip.textBgColorHex, colors.textPurple, allowCustom = true, testTagPrefix = "color_bg") { hex ->
            onUpdateTextStyle(null, null, null, null, null, null, hex, null, null, null)
        }
        SwatchRow("Outline Color", outlineSwatches, clip.textOutlineColorHex, colors.accent, allowCustom = true, testTagPrefix = "color_outline") { hex ->
            onUpdateOutlineColor(hex)
        }
        SwatchRow("Word Highlight", textSwatches, clip.textHighlightColorHex, colors.accent, allowCustom = true, testTagPrefix = "color_highlight") { hex ->
            onUpdateTextStyle(null, null, null, null, null, null, null, hex, null, null)
        }
    }
}

@Composable
private fun CaptionStylePreviewCard(
    preset: CaptionStylePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(114.dp),
    testTag: String
) {
    val colors = LocalGradenColors.current
    val loop = rememberInfiniteTransition(label = "cap_preview_${preset.name}")
    val progress by loop.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "word_phase"
    )
    val activeIdx = progress.toInt().coerceIn(0, 2)

    val frames = remember(preset) {
        val sampleText = "MAKE IT POP"
        val sampleDur = 1800L
        val sampleTimings = listOf(
            CaptionWordTiming("MAKE", 0L, 600L),
            CaptionWordTiming("IT", 600L, 1200L),
            CaptionWordTiming("POP", 1200L, 1800L)
        )
        listOf(100L, 850L, 1450L).map { ms ->
            val sampleClip = TimelineClip(
                id = "preview_${preset.name}",
                assetId = "preview",
                name = sampleText,
                uriString = "",
                type = MediaType.CAPTION,
                trackId = "preview",
                startTimeMs = 0L,
                durationMs = sampleDur,
                sourceDurationMs = sampleDur,
                textContent = sampleText,
                textStylePreset = preset,
                textScale = 1.95f,
                textColorHex = 0xFFFFFFFFL,
                textBgColorHex = 0xD00E1015L,
                textHighlightColorHex = 0xFFFFD600L,
                wordTimings = sampleTimings
            )
            runCatching {
                SrtParserAndFontEngine.renderYouTubeCaptionBitmap(sampleClip, ms, 240, 128).asImageBitmap()
            }.getOrNull()
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentContainer.copy(alpha = 0.45f) else colors.card)
            .border(
                width = if (selected) 1.5.dp else 0.7.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1F2430), Color(0xFF13161E))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            val bmp = frames.getOrNull(activeIdx)
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "${preset.displayName} live preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = "Aa",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
            }
        }
        Text(
            text = preset.displayName,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 10.5.sp
            ),
            color = if (selected) colors.accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun KeyframeControlsBar(
    label: String,
    hasKfHere: Boolean,
    autoOn: Boolean,
    accent: Color,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (autoOn) {
                Text("AUTO", style = MaterialTheme.typography.labelSmall, color = accent)
            }
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Prev keyframe", tint = colors.textSecondary, modifier = Modifier.size(18.dp).clickable(onClick = onPrev))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hasKfHere) colors.accentContainer else colors.card)
                    .border(0.7.dp, if (hasKfHere) accent else colors.border, RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Rounded.Diamond, contentDescription = "Toggle keyframe", tint = if (hasKfHere) accent else colors.textSecondary, modifier = Modifier.size(11.dp))
                Text(if (hasKfHere) "Keyed" else "+ Key", style = MaterialTheme.typography.labelSmall, color = if (hasKfHere) accent else colors.textPrimary)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next keyframe", tint = colors.textSecondary, modifier = Modifier.size(18.dp).clickable(onClick = onNext))
        }
    }
}

@Composable
private fun CompactSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onChange: (Float) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = colors.border),
            modifier = Modifier.fillMaxWidth().height(22.dp)
        )
    }
}

@Composable
private fun ChipPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else colors.card)
            .border(0.8.dp, if (selected) accent else colors.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) accent else colors.textPrimary
        )
    }
}

@Composable
private fun ActionMiniPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(0.8.dp, tint.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SwatchRow(
    label: String,
    swatches: List<Long>,
    selectedHex: Long,
    accent: Color,
    allowCustom: Boolean = false,
    testTagPrefix: String = "swatch",
    onSelect: (Long) -> Unit
) {
    val colors = LocalGradenColors.current
    var showCustomPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            val selAlpha = ((selectedHex ushr 24) and 0xFF).toInt()
            val hexBadge = when {
                selAlpha == 0 -> "Transparent"
                selAlpha < 255 -> String.format(Locale.US, "#%08X (%d%%)", selectedHex.toInt(), selAlpha * 100 / 255)
                else -> String.format(Locale.US, "#%06X", (selectedHex.toInt() and 0xFFFFFF))
            }
            Text(hexBadge, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            swatches.forEach { hex ->
                val swAlpha = ((hex ushr 24) and 0xFF).toInt()
                val isNone = swAlpha == 0
                val isSel = selectedHex == hex
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(if (isSel) 2.2.dp else 0.8.dp, if (isSel) accent else colors.border, CircleShape)
                        .clickable { onSelect(hex) }
                        .testTag("${testTagPrefix}_${if (isNone) "none" else String.format(Locale.US, "%06x", hex.toInt() and 0xFFFFFF)}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (swAlpha < 255) {
                        CheckerboardBackdrop(modifier = Modifier.fillMaxSize(), cellDp = 4f)
                    }
                    if (!isNone) {
                        Box(modifier = Modifier.fillMaxSize().background(Color(hex)))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "None (Transparent)",
                            tint = if (isSel) accent else Color(0xFFDC2626),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            if (allowCustom) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.cardHigh)
                        .border(0.8.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .clickable { showCustomPicker = true }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("${testTagPrefix}_custom"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Rounded.ColorLens, contentDescription = "Custom color", tint = accent, modifier = Modifier.size(14.dp))
                    Text("Custom", style = MaterialTheme.typography.labelSmall, color = accent)
                }
            }
        }
    }

    if (showCustomPicker) {
        CustomColorPickerDialog(
            title = "Custom $label",
            initialHex = selectedHex,
            onDismiss = { showCustomPicker = false },
            onSelect = { chosen ->
                onSelect(chosen)
                showCustomPicker = false
            }
        )
    }
}

@Composable
internal fun CustomColorPickerDialog(
    title: String,
    initialHex: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    val colors = LocalGradenColors.current
    val init = initialHex.toInt()
    var r by remember { mutableIntStateOf(android.graphics.Color.red(init)) }
    var g by remember { mutableIntStateOf(android.graphics.Color.green(init)) }
    var b by remember { mutableIntStateOf(android.graphics.Color.blue(init)) }
    var a by remember { mutableIntStateOf(if (initialHex == 0L) 255 else android.graphics.Color.alpha(init)) }
    var hexText by remember {
        mutableStateOf(String.format(Locale.US, "%02X%02X%02X%02X", a, r, g, b))
    }
    val previewColor = Color(android.graphics.Color.argb(a, r, g, b))

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = { Text(title, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    ) {
                        CheckerboardBackdrop(modifier = Modifier.fillMaxSize(), cellDp = 6f)
                        Box(modifier = Modifier.fillMaxSize().background(previewColor))
                    }
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { raw ->
                            val clean = raw.uppercase(Locale.US).filter { it in '0'..'9' || it in 'A'..'F' }.take(8)
                            hexText = clean
                            if (clean.length == 6 || clean.length == 8) {
                                val parsed = clean.toLongOrNull(16)
                                if (parsed != null) {
                                    if (clean.length == 6) {
                                        a = 255
                                        r = ((parsed shr 16) and 0xFF).toInt()
                                        g = ((parsed shr 8) and 0xFF).toInt()
                                        b = (parsed and 0xFF).toInt()
                                    } else {
                                        a = ((parsed shr 24) and 0xFF).toInt()
                                        r = ((parsed shr 16) and 0xFF).toInt()
                                        g = ((parsed shr 8) and 0xFF).toInt()
                                        b = (parsed and 0xFF).toInt()
                                    }
                                }
                            }
                        },
                        label = { Text("Hex (RRGGBB or AARRGGBB)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("custom_color_hex_input")
                    )
                }
                val syncHex = {
                    hexText = String.format(Locale.US, "%02X%02X%02X%02X", a, r, g, b)
                }
                CompactSlider("Red", "$r", r.toFloat(), 0f..255f, Color(0xFFEF4444)) { r = it.roundToInt(); syncHex() }
                CompactSlider("Green", "$g", g.toFloat(), 0f..255f, Color(0xFF22C55E)) { g = it.roundToInt(); syncHex() }
                CompactSlider("Blue", "$b", b.toFloat(), 0f..255f, Color(0xFF3B82F6)) { b = it.roundToInt(); syncHex() }
                CompactSlider("Opacity", "${(a * 100 / 255)}%", a.toFloat(), 0f..255f, colors.accent) { a = it.roundToInt(); syncHex() }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { onSelect(0x00000000L) },
                    modifier = Modifier.testTag("custom_color_none_button")
                ) {
                    Text("None", color = colors.textSecondary)
                }
                Button(
                    onClick = {
                        val packed = android.graphics.Color.argb(a, r, g, b).toLong() and 0xFFFFFFFFL
                        onSelect(packed)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.testTag("custom_color_apply_button")
                ) {
                    Text("Apply")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun rememberComposeFontFamily(font: CustomFontEntry): FontFamily {
    val context = LocalContext.current
    return remember(font.filePath, font.name) {
        val bundled = BundledFontCatalog.findByPath(font.filePath) ?: BundledFontCatalog.findByName(font.name)
        when {
            bundled != null -> FontFamily(
                Font(bundled.resId, FontWeight.Normal),
                Font(bundled.resId, FontWeight.Medium),
                Font(bundled.resId, FontWeight.SemiBold),
                Font(bundled.resId, FontWeight.Bold)
            )
            font.filePath.isNotBlank() -> {
                val tf = SrtParserAndFontEngine.loadTypefaceForUi(font.filePath, font.name, context)
                if (tf != null) FontFamily(tf) else FontFamily.SansSerif
            }
            else -> when (font.name) {
                "System Serif" -> FontFamily.Serif
                "System Mono" -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            }
        }
    }
}

@Composable
private fun FontSpecimenCard(
    font: CustomFontEntry,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    val composeFont = rememberComposeFontFamily(font)
    val isBundled = BundledFontCatalog.findByPath(font.filePath) != null
    val fontWeight = when {
        isBundled -> FontWeight.Normal
        font.name.contains("Bold", ignoreCase = true) -> FontWeight.Bold
        else -> FontWeight.Medium
    }
    val category = remember(font) { BundledFontCatalog.categoryFor(font) }

    Column(
        modifier = Modifier
            .then(if (compact) Modifier.width(92.dp) else Modifier.fillMaxWidth())
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.cardHigh else colors.panel)
            .border(
                width = if (selected) 1.4.dp else 0.6.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 8.dp else 12.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)
    ) {
        Text(
            text = "Aa",
            fontFamily = composeFont,
            fontWeight = fontWeight,
            fontSize = if (compact) 26.sp else 36.sp,
            lineHeight = if (compact) 30.sp else 40.sp,
            color = if (selected) colors.accent else Color.White,
            textAlign = TextAlign.Center
        )
        Text(
            text = font.name.removePrefix("System "),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (!compact) {
            Text(
                text = category.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = colors.textMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AllFontsPickerModal(
    fonts: List<CustomFontEntry>,
    selectedFontName: String,
    selectedFontPath: String?,
    onSelectFont: (CustomFontEntry) -> Unit,
    onImportFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalGradenColors.current
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(BundledFontCategory.ALL) }

    val availableCategories = remember(fonts) {
        val hasCustom = fonts.any { BundledFontCatalog.categoryFor(it) == BundledFontCategory.CUSTOM }
        BundledFontCategory.entries.filter { it != BundledFontCategory.CUSTOM || hasCustom }
    }

    val filtered = remember(fonts, searchQuery, selectedCategory) {
        fonts.filter { font ->
            val matchesCat = selectedCategory == BundledFontCategory.ALL ||
                BundledFontCatalog.categoryFor(font) == selectedCategory
            val matchesQuery = searchQuery.isBlank() ||
                font.name.contains(searchQuery.trim(), ignoreCase = true)
            matchesCat && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colors.canvas,
            modifier = Modifier
                .fillMaxSize()
                .testTag("all_fonts_modal")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Dark Top Bar matching All Fonts modal reference
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.panel)
                        .border(0.5.dp, colors.borderSubtle)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { showSearch = !showSearch },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("all_fonts_search_toggle")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search Fonts", tint = colors.textPrimary)
                    }
                    Text(
                        text = "All Fonts (${filtered.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card)
                                .border(0.7.dp, colors.accent, RoundedCornerShape(10.dp))
                                .clickable(onClick = onImportFolder)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("all_fonts_import_folder"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Import Folder", tint = colors.accent, modifier = Modifier.size(15.dp))
                            Text("Font Folder", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("all_fonts_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close All Fonts", tint = colors.textPrimary)
                        }
                    }
                }

                // Category Filter Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.panel.copy(alpha = 0.7f))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    availableCategories.forEach { category ->
                        val isCatSel = selectedCategory == category
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCatSel) colors.accentContainer else colors.card)
                                .border(
                                    0.8.dp,
                                    if (isCatSel) colors.accent else colors.borderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedCategory = category }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("all_fonts_cat_${category.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = category.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isCatSel) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isCatSel) colors.accent else colors.textPrimary
                            )
                        }
                    }
                }

                if (showSearch) {
                    CompactSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search fonts...",
                        testTag = "all_fonts_search_input",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(filtered, key = { "${it.name}_${it.filePath}" }) { font ->
                        val isBuiltIn = font.filePath.isBlank()
                        val isSelected = if (isBuiltIn) {
                            selectedFontName == font.name && selectedFontPath.isNullOrBlank()
                        } else {
                            selectedFontPath == font.filePath || (selectedFontPath.isNullOrBlank() && selectedFontName.equals(font.name, ignoreCase = true))
                        }
                        FontSpecimenCard(
                            font = font,
                            selected = isSelected,
                            compact = false,
                            onClick = { onSelectFont(font) },
                            testTag = "all_fonts_card_${font.name.lowercase().replace(' ', '_')}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AllCaptionPresetsModal(
    selectedPreset: CaptionStylePreset,
    onSelectPreset: (CaptionStylePreset) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalGradenColors.current
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }

    val filtered = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) CaptionStylePreset.entries
        else CaptionStylePreset.entries.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colors.canvas,
            modifier = Modifier
                .fillMaxSize()
                .testTag("all_caption_presets_modal")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.panel)
                        .border(0.5.dp, colors.borderSubtle)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { showSearch = !showSearch },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("all_caption_presets_search_toggle")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search presets", tint = colors.textPrimary)
                    }
                    Text(
                        text = "Caption Presets (${filtered.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("all_caption_presets_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close presets", tint = colors.textPrimary)
                    }
                }

                if (showSearch) {
                    CompactSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search caption styles...",
                        testTag = "all_caption_presets_search_input",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(filtered, key = { it.name }) { preset ->
                        CaptionStylePreviewCard(
                            preset = preset,
                            selected = selectedPreset == preset,
                            onClick = { onSelectPreset(preset) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "all_caption_preset_card_${preset.name.lowercase()}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BatchCaptionEditorModal(
    captions: List<TimelineClip>,
    activeClipId: String?,
    onJumpToClip: (TimelineClip) -> Unit,
    onSplitClip: (String) -> Unit,
    onAddCaptionAfter: (String) -> Unit,
    onDeleteClip: (String) -> Unit,
    onSaveBatch: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalGradenColors.current
    val sorted = remember(captions) { captions.sortedBy { it.startTimeMs } }
    val draftMap = remember(sorted.map { it.id }) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            sorted.forEach { put(it.id, it.textContent.ifBlank { it.name }) }
        }
    }
    var searchQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var showSearchReplace by remember { mutableStateOf(false) }

    val totalWords = remember(draftMap.toMap()) {
        draftMap.values.sumOf { text -> text.trim().split(Regex("\\s+")).count { it.isNotBlank() } }
    }
    val totalDurationMs = remember(sorted) {
        if (sorted.isEmpty()) 0L else (sorted.maxOf { it.endTimeMs } - sorted.minOf { it.startTimeMs }).coerceAtLeast(0L)
    }
    val modifiedCount = remember(sorted, draftMap.toMap()) {
        sorted.count { cap ->
            val orig = cap.textContent.ifBlank { cap.name }
            (draftMap[cap.id] ?: orig) != orig
        }
    }
    val visibleCaptions = remember(sorted, searchQuery, draftMap.toMap()) {
        val q = searchQuery.trim()
        if (q.isEmpty()) sorted
        else sorted.filter { cap ->
            (draftMap[cap.id] ?: cap.textContent).contains(q, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colors.canvas,
            modifier = Modifier
                .fillMaxSize()
                .testTag("batch_caption_editor_modal")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Modern Studio Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.panel)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_caption_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close transcription editor", tint = colors.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Transcript Editor",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${sorted.size} lines",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent
                            )
                            Text("•", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                            Text(
                                text = "$totalWords words",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                            Text("•", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                            Text(
                                text = formatDurationShort(totalDurationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    IconButton(
                        onClick = { showSearchReplace = !showSearchReplace },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_caption_search_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Find and replace",
                            tint = if (showSearchReplace) colors.accent else colors.textSecondary
                        )
                    }
                }
                HorizontalDivider(color = colors.borderSubtle, thickness = 0.8.dp)

                // Compact Find & Replace drawer
                if (showSearchReplace) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.panel.copy(alpha = 0.92f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactSearchBar(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Find text across transcript…",
                            testTag = "batch_caption_find_input"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompactSearchBar(
                                value = replaceQuery,
                                onValueChange = { replaceQuery = it },
                                placeholder = "Replace with…",
                                testTag = "batch_caption_replace_input",
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val q = searchQuery
                                    if (q.isNotEmpty()) {
                                        sorted.forEach { cap ->
                                            val cur = draftMap[cap.id] ?: cap.textContent
                                            if (cur.contains(q, ignoreCase = true)) {
                                                draftMap[cap.id] = cur.replace(q, replaceQuery, ignoreCase = true)
                                            }
                                        }
                                    }
                                },
                                enabled = searchQuery.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.height(38.dp).testTag("batch_caption_replace_all")
                            ) {
                                Text("Replace All", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    HorizontalDivider(color = colors.borderSubtle, thickness = 0.6.dp)
                }

                // Transcript Stream
                if (visibleCaptions.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ClosedCaption,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (sorted.isEmpty()) "No captions on this track yet" else "No lines match \"$searchQuery\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        visibleCaptions.forEachIndexed { visibleIdx, cap ->
                            val idx = sorted.indexOfFirst { it.id == cap.id }.coerceAtLeast(visibleIdx)
                            val isCurrent = cap.id == activeClipId
                            val textVal = draftMap[cap.id] ?: cap.textContent
                            val origText = cap.textContent.ifBlank { cap.name }
                            val isDirty = textVal != origText
                            val lineWords = textVal.trim().split(Regex("\\s+")).count { it.isNotBlank() }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isCurrent) colors.accentContainer.copy(alpha = 0.22f) else colors.panel)
                                    .border(
                                        width = if (isCurrent || isDirty) 1.2.dp else 0.7.dp,
                                        color = when {
                                            isCurrent -> colors.accent
                                            isDirty -> colors.clipBlue.copy(alpha = 0.75f)
                                            else -> colors.borderSubtle
                                        },
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("batch_caption_row_$idx"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Card Header: clickable timecode pill + index + word count + compact action controls
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isCurrent) colors.accent else colors.cardHigh)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = String.format(Locale.US, "%02d", idx + 1),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else colors.textSecondary
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(colors.card)
                                                .border(0.6.dp, if (isCurrent) colors.accent else colors.borderSubtle, RoundedCornerShape(7.dp))
                                                .clickable { onJumpToClip(cap) }
                                                .padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Schedule,
                                                contentDescription = "Jump to ${formatDurationShort(cap.startTimeMs)}",
                                                tint = if (isCurrent) colors.accent else colors.clipBlue,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "${formatDurationShort(cap.startTimeMs)} – ${formatDurationShort(cap.endTimeMs)}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                color = if (isCurrent) colors.accent else colors.textPrimary
                                            )
                                        }
                                        Text(
                                            text = "${lineWords}w",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textMuted
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.card)
                                                .clickable { onSplitClip(cap.id) }
                                                .testTag("batch_caption_split_$idx"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.ContentCut, contentDescription = "Split caption", tint = colors.clipBlue, modifier = Modifier.size(15.dp))
                                        }
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.card)
                                                .clickable { onAddCaptionAfter(cap.id) }
                                                .testTag("batch_caption_add_$idx"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "Add caption line", tint = colors.audioGreen, modifier = Modifier.size(16.dp))
                                        }
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.card)
                                                .clickable { onDeleteClip(cap.id) }
                                                .testTag("batch_caption_delete_$idx"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete caption", tint = colors.error, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                                // Clean studio input surface
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.canvas.copy(alpha = 0.7f))
                                        .border(
                                            0.6.dp,
                                            if (isDirty) colors.clipBlue.copy(alpha = 0.55f) else colors.borderSubtle,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    androidx.compose.foundation.text.BasicTextField(
                                        value = textVal,
                                        onValueChange = { draftMap[cap.id] = it },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = colors.textPrimary
                                        ),
                                        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("batch_caption_input_$idx")
                                    )
                                }
                            }
                        }
                    }
                }

                // Sticky Bottom Action Bar
                HorizontalDivider(color = colors.borderSubtle, thickness = 0.8.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.panel)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (modifiedCount == 0) "All changes saved" else "$modifiedCount edited line${if (modifiedCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (modifiedCount == 0) colors.textSecondary else colors.accent
                        )
                        Text(
                            text = "Tap any timecode to scrub preview",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (modifiedCount > 0) {
                            TextButton(
                                onClick = {
                                    sorted.forEach { draftMap[it.id] = it.textContent.ifBlank { it.name } }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_caption_reset")
                            ) {
                                Text("Reset", color = colors.textSecondary)
                            }
                        }
                        Button(
                            onClick = { onSaveBatch(draftMap.toMap()) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_caption_save")
                        ) {
                            Text("Save All", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}



