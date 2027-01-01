package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.TransformMath
import com.example.model.CubicBezier
import com.example.model.KeyCurvePoint
import com.example.model.KeyframeEase
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import java.util.Locale
import kotlin.math.hypot

/**
 * Shared curve catalog + interactive cubic Bézier editor reused across both:
 * - Keyframe interpolation (`KeyframeEasePanel` in the timeline), and
 * - Clip Speed Curves (`SpeedCurveCard` in clip settings inspector).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CurveCatalogAndBezierEditor(
    ease: KeyframeEase,
    curvePoints: List<KeyCurvePoint>?,
    bezier: CubicBezier?,
    accentColor: Color,
    enabled: Boolean = true,
    allowOvershoot: Boolean = true,
    showPresetStrip: Boolean = true,
    onApply: (KeyframeEase, List<KeyCurvePoint>?, CubicBezier?) -> Unit,
    testTagPrefix: String = "curve",
    modifier: Modifier = Modifier,
    onApplyToAllKeyframes: ((KeyframeEase, List<KeyCurvePoint>?, CubicBezier?, Boolean) -> Unit)? = null
) {
    val colors = LocalGradenColors.current
    val haptic = LocalHapticFeedback.current
    val activeBezier = remember(ease, bezier) {
        (bezier ?: TransformMath.bezierForEase(ease)).clamped(allowOvershoot)
    }
    val currentPresetName = remember(curvePoints) {
        TransformMath.KeyframeCurvePresets.nameOf(curvePoints)
    }

    var showCustomEditor by remember(ease, bezier) {
        mutableStateOf(ease == KeyframeEase.CUSTOM || bezier != null)
    }
    var pendingApplyAll by remember {
        mutableStateOf<Triple<KeyframeEase, List<KeyCurvePoint>?, CubicBezier?>?>(null)
    }
    var pendingApplyLabel by remember { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onApplyToAllKeyframes != null) {
            Text(
                text = "Hold any curve chip (~1s) to apply across all keyframes",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
        }
        // 1. KeyframeEase catalog chips (including Custom Bézier)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyframeEase.entries.forEach { kind ->
                val selected = curvePoints == null && ease == kind
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) accentColor.copy(alpha = 0.18f) else colors.card)
                        .border(
                            width = if (selected) 1.dp else 0.6.dp,
                            color = if (selected) accentColor else colors.border,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .combinedClickable(
                            enabled = enabled,
                            onClick = {
                                if (kind == KeyframeEase.CUSTOM) {
                                    showCustomEditor = true
                                    val seed = bezier ?: TransformMath.bezierForEase(ease).clamped(allowOvershoot)
                                    onApply(KeyframeEase.CUSTOM, null, seed)
                                } else {
                                    onApply(kind, null, null)
                                }
                            },
                            onLongClick = if (onApplyToAllKeyframes != null) {
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val bez = if (kind == KeyframeEase.CUSTOM) {
                                        bezier ?: TransformMath.bezierForEase(ease).clamped(allowOvershoot)
                                    } else null
                                    pendingApplyAll = Triple(kind, null, bez)
                                    pendingApplyLabel = kind.displayName
                                }
                            } else null
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("${testTagPrefix}_kind_${kind.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = kind.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) accentColor else if (enabled) colors.textPrimary else colors.textMuted,
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Existing named timing curve presets with live mini-previews
        if (showPresetStrip) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TransformMath.KeyframeCurvePresets.PRESETS.forEach { (label, pts) ->
                    val selected = label == currentPresetName
                    val kind = when (label) {
                        "Linear" -> KeyframeEase.LINEAR
                        "EaseIn" -> KeyframeEase.EASE_IN
                        "EaseOut" -> KeyframeEase.EASE_OUT
                        "Hold" -> KeyframeEase.HOLD
                        "Back", "BackIn", "BackOut" -> KeyframeEase.BOUNCE
                        else -> KeyframeEase.SMOOTH
                    }
                    Column(
                        modifier = Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) accentColor.copy(alpha = 0.18f) else colors.card)
                            .border(
                                width = if (selected) 1.dp else 0.6.dp,
                                color = if (selected) accentColor else colors.border,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .combinedClickable(
                                enabled = enabled,
                                onClick = { onApply(kind, pts, null) },
                                onLongClick = if (onApplyToAllKeyframes != null) {
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        pendingApplyAll = Triple(kind, pts, null)
                                        pendingApplyLabel = label
                                    }
                                } else null
                            )
                            .padding(4.dp)
                            .testTag("${testTagPrefix}_preset_$label"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        MiniCurvePreview(pts = pts, strokeColor = if (selected) accentColor else colors.textSecondary)
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) accentColor else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        val pending = pendingApplyAll
        if (pending != null && onApplyToAllKeyframes != null) {
            AlertDialog(
                onDismissRequest = { pendingApplyAll = null },
                containerColor = colors.panel,
                title = {
                    Text(
                        text = "Apply \"$pendingApplyLabel\" to all keyframes?",
                        color = colors.textPrimary
                    )
                },
                text = {
                    Text(
                        text = "Apply this exact interpolation curve to every keyframe in this target or across the whole clip (transform + effects).",
                        color = colors.textSecondary
                    )
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = {
                                onApplyToAllKeyframes(pending.first, pending.second, pending.third, false)
                                pendingApplyAll = null
                            },
                            modifier = Modifier.testTag("interp_apply_all_target_btn")
                        ) {
                            Text("This Target", color = accentColor)
                        }
                        Button(
                            onClick = {
                                onApplyToAllKeyframes(pending.first, pending.second, pending.third, true)
                                pendingApplyAll = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("interp_apply_all_clip_btn")
                        ) {
                            Text("Whole Clip")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingApplyAll = null }) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                }
            )
        }

        // 3. Interactive Cubic Bézier Curve Editor (toggleable or auto-shown for Custom Bézier)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (ease == KeyframeEase.CUSTOM || bezier != null) {
                    String.format(
                        Locale.US,
                        "Bézier (%.2f, %.2f, %.2f, %.2f)",
                        activeBezier.x1, activeBezier.y1, activeBezier.x2, activeBezier.y2
                    )
                } else {
                    "Custom Bézier Handles"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (showCustomEditor) accentColor else colors.textSecondary
            )
            Text(
                text = if (showCustomEditor) "Hide editor" else "Customize",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled) { showCustomEditor = !showCustomEditor }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("${testTagPrefix}_toggle_bezier_editor")
            )
        }

        if (showCustomEditor) {
            BezierCurveEditorSurface(
                ease = ease,
                curvePoints = curvePoints,
                bezier = activeBezier,
                accentColor = accentColor,
                enabled = enabled,
                allowOvershoot = allowOvershoot,
                onBezierChanged = { next ->
                    onApply(KeyframeEase.CUSTOM, null, next.clamped(allowOvershoot))
                },
                testTagPrefix = testTagPrefix
            )
        }
    }
}

@Composable
private fun BezierCurveEditorSurface(
    ease: KeyframeEase,
    curvePoints: List<KeyCurvePoint>?,
    bezier: CubicBezier,
    accentColor: Color,
    enabled: Boolean,
    allowOvershoot: Boolean,
    onBezierChanged: (CubicBezier) -> Unit,
    testTagPrefix: String
) {
    val colors = LocalGradenColors.current
    val yMin = if (allowOvershoot) -0.35f else 0f
    val yMax = if (allowOvershoot) 1.35f else 1f
    val yRange = yMax - yMin

    val latestBezier by rememberUpdatedState(bezier)
    val latestOnChange by rememberUpdatedState(onBezierChanged)
    var activeHandle by remember { mutableIntStateOf(0) } // 1 = P1, 2 = P2, 0 = none

    val transition = rememberInfiniteTransition(label = "bezier_preview")
    val animT by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bezier_t"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.card)
            .border(0.8.dp, colors.border, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick Bézier shape chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CubicBezier.PRESETS.forEach { (label, preset) ->
                if (!allowOvershoot && (preset.y1 < 0f || preset.y1 > 1f || preset.y2 < 0f || preset.y2 > 1f)) {
                    return@forEach
                }
                val isMatch = ease == KeyframeEase.CUSTOM &&
                    kotlin.math.abs(bezier.x1 - preset.x1) < 0.02f &&
                    kotlin.math.abs(bezier.y1 - preset.y1) < 0.02f &&
                    kotlin.math.abs(bezier.x2 - preset.x2) < 0.02f &&
                    kotlin.math.abs(bezier.y2 - preset.y2) < 0.02f
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isMatch) accentColor.copy(alpha = 0.2f) else colors.panel)
                        .border(0.6.dp, if (isMatch) accentColor else colors.borderSubtle, RoundedCornerShape(6.dp))
                        .clickable(enabled = enabled) { onBezierChanged(preset) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("${testTagPrefix}_bezier_preset_${label.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMatch) accentColor else colors.textSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.panel)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                    .clickable(enabled = enabled) { onBezierChanged(CubicBezier.Linear) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("${testTagPrefix}_bezier_reset"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset curve to linear",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Interactive Canvas with draggable P1 / P2 handles
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.canvas)
                .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                .testTag("${testTagPrefix}_bezier_canvas")
        ) {
            val pad = 18.dp
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .padding(pad)
                    .pointerInput(enabled, allowOvershoot) {
                        if (!enabled) return@pointerInput
                        detectDragGestures(
                            onDragStart = { start ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val b = latestBezier
                                val p1 = Offset(b.x1 * w, ((yMax - b.y1) / yRange) * h)
                                val p2 = Offset(b.x2 * w, ((yMax - b.y2) / yRange) * h)
                                val d1 = hypot(start.x - p1.x, start.y - p1.y)
                                val d2 = hypot(start.x - p2.x, start.y - p2.y)
                                activeHandle = if (d1 <= d2) 1 else 2
                            },
                            onDragEnd = { activeHandle = 0 },
                            onDragCancel = { activeHandle = 0 },
                            onDrag = { change, _ ->
                                if (activeHandle == 0) return@detectDragGestures
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val nx = (change.position.x / w).coerceIn(0f, 1f)
                                val ny = (yMax - (change.position.y / h) * yRange).coerceIn(yMin, yMax)
                                val b = latestBezier
                                val updated = if (activeHandle == 1) {
                                    b.copy(x1 = nx, y1 = ny)
                                } else {
                                    b.copy(x2 = nx, y2 = ny)
                                }
                                latestOnChange(updated)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                fun toScreen(nx: Float, ny: Float): Offset =
                    Offset(nx * w, ((yMax - ny) / yRange) * h)

                val unitTop = toScreen(0f, 1f).y
                val unitBottom = toScreen(0f, 0f).y
                val unitH = unitBottom - unitTop

                // Overshoot shading bands if allowed
                if (allowOvershoot) {
                    drawRect(
                        color = colors.accent.copy(alpha = 0.06f),
                        topLeft = Offset(0f, 0f),
                        size = androidx.compose.ui.geometry.Size(w, unitTop.coerceAtLeast(0f))
                    )
                    drawRect(
                        color = colors.accent.copy(alpha = 0.06f),
                        topLeft = Offset(0f, unitBottom),
                        size = androidx.compose.ui.geometry.Size(w, (h - unitBottom).coerceAtLeast(0f))
                    )
                }

                // 4x4 grid inside [0, 1] x [0, 1]
                for (i in 0..4) {
                    val f = i / 4f
                    drawLine(
                        color = colors.borderSubtle,
                        start = Offset(f * w, unitTop),
                        end = Offset(f * w, unitBottom),
                        strokeWidth = if (i == 0 || i == 4) 1.5f else 0.8f
                    )
                    drawLine(
                        color = colors.borderSubtle,
                        start = Offset(0f, unitTop + f * unitH),
                        end = Offset(w, unitTop + f * unitH),
                        strokeWidth = if (i == 0 || i == 4) 1.5f else 0.8f
                    )
                }

                // Linear reference diagonal
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                drawLine(
                    color = colors.textMuted.copy(alpha = 0.5f),
                    start = toScreen(0f, 0f),
                    end = toScreen(1f, 1f),
                    strokeWidth = 1.2f,
                    pathEffect = dash
                )

                val p0 = toScreen(0f, 0f)
                val p3 = toScreen(1f, 1f)
                val p1 = toScreen(bezier.x1, bezier.y1)
                val p2 = toScreen(bezier.x2, bezier.y2)

                // Tangent arms
                drawLine(colors.textSecondary.copy(alpha = 0.65f), p0, p1, strokeWidth = 1.6f)
                drawLine(colors.textSecondary.copy(alpha = 0.65f), p3, p2, strokeWidth = 1.6f)

                // Active evaluated curve
                val path = Path()
                val steps = 48
                for (s in 0..steps) {
                    val t = s.toFloat() / steps
                    val y = TransformMath.easedProgress(ease, curvePoints, t, bezier)
                    val pt = toScreen(t, y)
                    if (s == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                drawPath(
                    path = path,
                    color = accentColor,
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                )

                // Animated preview tracer dot
                val dotY = TransformMath.easedProgress(ease, curvePoints, animT, bezier)
                val dotPt = toScreen(animT, dotY)
                drawCircle(color = accentColor.copy(alpha = 0.25f), radius = 10f, center = dotPt)
                drawCircle(color = accentColor, radius = 4.5f, center = dotPt)

                // Anchor endpoints
                drawCircle(color = colors.textPrimary, radius = 4.5f, center = p0)
                drawCircle(color = colors.textPrimary, radius = 4.5f, center = p3)

                // Draggable handle P1 (accent)
                drawCircle(
                    color = if (activeHandle == 1) colors.textPrimary else colors.canvas,
                    radius = 9f,
                    center = p1
                )
                drawCircle(
                    color = accentColor,
                    radius = 9f,
                    center = p1,
                    style = Stroke(width = 2.6f)
                )
                drawCircle(color = accentColor, radius = 3.5f, center = p1)

                // Draggable handle P2 (secondary / teal-ish contrast)
                val p2Color = colors.audioGreen
                drawCircle(
                    color = if (activeHandle == 2) colors.textPrimary else colors.canvas,
                    radius = 9f,
                    center = p2
                )
                drawCircle(
                    color = p2Color,
                    radius = 9f,
                    center = p2,
                    style = Stroke(width = 2.6f)
                )
                drawCircle(color = p2Color, radius = 3.5f, center = p2)
            }
        }

        // Precision numeric entry row (X1, Y1, X2, Y2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BezierNumberField(
                label = "X1",
                value = bezier.x1,
                accent = accentColor,
                enabled = enabled,
                min = 0f,
                max = 1f,
                onCommit = { onBezierChanged(bezier.copy(x1 = it)) },
                testTag = "${testTagPrefix}_input_x1",
                modifier = Modifier.weight(1f)
            )
            BezierNumberField(
                label = "Y1",
                value = bezier.y1,
                accent = accentColor,
                enabled = enabled,
                min = yMin,
                max = yMax,
                onCommit = { onBezierChanged(bezier.copy(y1 = it)) },
                testTag = "${testTagPrefix}_input_y1",
                modifier = Modifier.weight(1f)
            )
            BezierNumberField(
                label = "X2",
                value = bezier.x2,
                accent = colors.audioGreen,
                enabled = enabled,
                min = 0f,
                max = 1f,
                onCommit = { onBezierChanged(bezier.copy(x2 = it)) },
                testTag = "${testTagPrefix}_input_x2",
                modifier = Modifier.weight(1f)
            )
            BezierNumberField(
                label = "Y2",
                value = bezier.y2,
                accent = colors.audioGreen,
                enabled = enabled,
                min = yMin,
                max = yMax,
                onCommit = { onBezierChanged(bezier.copy(y2 = it)) },
                testTag = "${testTagPrefix}_input_y2",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BezierNumberField(
    label: String,
    value: Float,
    accent: Color,
    enabled: Boolean,
    min: Float,
    max: Float,
    onCommit: (Float) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var text by remember(String.format(Locale.US, "%.2f", value)) {
        mutableStateOf(String.format(Locale.US, "%.2f", value))
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent
        )
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val filtered = raw.filter { it.isDigit() || it == '.' || it == '-' }.take(5)
                text = filtered
                filtered.toFloatOrNull()?.let { parsed ->
                    if (parsed.isFinite()) onCommit(parsed.coerceIn(min, max))
                }
            },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MaterialTheme.typography.labelSmall.copy(
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            ),
            cursorBrush = SolidColor(accent),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
fun MiniCurvePreview(
    pts: List<KeyCurvePoint>,
    strokeColor: Color,
    modifier: Modifier = Modifier.size(width = 52.dp, height = 30.dp)
) {
    val colors = LocalGradenColors.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(color = colors.border, style = Stroke(width = 1f))
        val path = Path()
        val steps = 24
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val y = TransformMath.curveAt(pts, t)
            val px = t * w
            val py = h - y * h
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, color = strokeColor, style = Stroke(width = 2f))
    }
}

/**
 * Reusable Clip Speed Curve card for clip settings inspector (both video & audio clips).
 * Reuses the exact same [KeyframeEase] catalog, named curve presets, and custom cubic Bézier editor.
 */
@Composable
fun SpeedCurveCard(
    clip: TimelineClip,
    accentColor: Color,
    onUpdateSpeedCurve: (Boolean, KeyframeEase, List<KeyCurvePoint>?, CubicBezier?) -> Unit,
    onCycleSpeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.8.dp, if (clip.speedCurveEnabled) accentColor.copy(alpha = 0.6f) else colors.border, RoundedCornerShape(12.dp))
            .padding(10.dp)
            .testTag("speed_curve_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = "Speed curve",
                    tint = if (clip.speedCurveEnabled) accentColor else colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Speed Curve",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (clip.speedCurveEnabled) {
                            "${clip.speed}x base · ${clip.speedCurveEase.displayName}"
                        } else {
                            "Constant ${clip.speed}x"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.card)
                        .border(0.6.dp, colors.border, RoundedCornerShape(8.dp))
                        .clickable(onClick = onCycleSpeed)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("speed_curve_base_cycle"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${clip.speed}x",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor
                    )
                }
                Switch(
                    checked = clip.speedCurveEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSpeedCurve(
                            enabled,
                            clip.speedCurveEase,
                            clip.speedCurvePoints,
                            clip.speedCurveBezier
                        )
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = accentColor,
                        uncheckedTrackColor = colors.card
                    ),
                    modifier = Modifier.testTag("speed_curve_toggle")
                )
            }
        }

        if (clip.speedCurveEnabled) {
            CurveCatalogAndBezierEditor(
                ease = clip.speedCurveEase,
                curvePoints = clip.speedCurvePoints,
                bezier = clip.speedCurveBezier,
                accentColor = accentColor,
                enabled = true,
                allowOvershoot = false,
                showPresetStrip = true,
                onApply = { nextEase, nextPoints, nextBezier ->
                    onUpdateSpeedCurve(true, nextEase, nextPoints, nextBezier)
                },
                testTagPrefix = "speed_curve"
            )
        }
    }
}
