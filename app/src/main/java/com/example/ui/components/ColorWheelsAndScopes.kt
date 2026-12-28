package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ScopeData
import com.example.model.ScopeMode
import com.example.model.WheelGrade
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.PrimaryReadoutStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun ColorWheelControl(
    title: String,
    wheel: WheelGrade,
    onChange: (WheelGrade) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var wheelSize by remember { mutableStateOf(IntSize(1, 1)) }
    var lumaBarWidth by remember { mutableStateOf(1f) }

    Column(
        modifier = modifier
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Title + Reset row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.accent
            )
            IconButton(
                onClick = onReset,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .testTag("wheel_reset_${title.lowercase()}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reset $title",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Circular Color Wheel Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .aspectRatio(1f)
                .onSizeChanged { wheelSize = it }
                .pointerInput(title) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = wheelSize.width / 2f
                        val cy = wheelSize.height / 2f
                        val maxR = (minOf(wheelSize.width, wheelSize.height) / 2f - 8.dp.toPx()).coerceAtLeast(1f)
                        val dx = change.position.x - cx
                        val dy = change.position.y - cy
                        val dist = hypot(dx, dy)
                        val clampedDist = dist.coerceAtMost(maxR)
                        val angle = atan2(dy, dx)
                        val nx = (cos(angle) * clampedDist) / maxR
                        val ny = (sin(angle) * clampedDist) / maxR
                        onChange(wheel.copy(hueX = nx, hueY = ny))
                    }
                }
                .pointerInput(title) {
                    detectTapGestures(
                        onDoubleTap = { onChange(wheel.copy(hueX = 0f, hueY = 0f)) }
                    )
                }
                .testTag("color_wheel_${title.lowercase()}")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = (size.minDimension / 2f) - 4.dp.toPx()
                val center = Offset(size.width / 2f, size.height / 2f)

                // Dark interior
                drawCircle(color = colors.panel, radius = radius, center = center)

                // Subtle radial chromatic glow inside wheel
                val sweep = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFFEF4444),
                        Color(0xFFEAB308),
                        Color(0xFF22C55E),
                        Color(0xFF06B6D4),
                        Color(0xFF3B82F6),
                        Color(0xFFD946EF),
                        Color(0xFFEF4444)
                    ),
                    center = center
                )
                drawCircle(brush = sweep, radius = radius, center = center, alpha = 0.25f)

                // Inner radial fade to neutral center
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.panel, Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )

                // Crisp outer spectral ring matching Graden
                drawCircle(
                    brush = sweep,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 4.dp.toPx())
                )

                // Crosshair
                drawLine(
                    color = colors.border,
                    start = Offset(center.x - radius + 6.dp.toPx(), center.y),
                    end = Offset(center.x + radius - 6.dp.toPx(), center.y),
                    strokeWidth = 0.8.dp.toPx()
                )
                drawLine(
                    color = colors.border,
                    start = Offset(center.x, center.y - radius + 6.dp.toPx()),
                    end = Offset(center.x, center.y + radius - 6.dp.toPx()),
                    strokeWidth = 0.8.dp.toPx()
                )

                // Puck position
                val puckX = center.x + wheel.hueX * (radius - 6.dp.toPx())
                val puckY = center.y + wheel.hueY * (radius - 6.dp.toPx())
                drawLine(
                    color = colors.textSecondary.copy(alpha = 0.65f),
                    start = center,
                    end = Offset(puckX, puckY),
                    strokeWidth = 1.dp.toPx()
                )
                drawCircle(
                    color = colors.accent,
                    radius = 7.dp.toPx(),
                    center = Offset(puckX, puckY)
                )
                drawCircle(
                    color = Color.White,
                    radius = 7.dp.toPx(),
                    center = Offset(puckX, puckY),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Master Luminance Tick Slider underneath wheel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .onSizeChanged { lumaBarWidth = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(title) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val norm = ((change.position.x / lumaBarWidth) * 2f - 1f).coerceIn(-1f, 1f)
                        onChange(wheel.copy(luma = norm))
                    }
                }
                .pointerInput(title) {
                    detectTapGestures(
                        onDoubleTap = { onChange(wheel.copy(luma = 0f)) }
                    )
                }
                .testTag("wheel_luma_${title.lowercase()}")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height / 2f
                val ticks = 16
                for (i in 0..ticks) {
                    val x = (i.toFloat() / ticks) * size.width
                    val isCenter = i == ticks / 2
                    val tickH = if (isCenter) 14.dp.toPx() else 7.dp.toPx()
                    drawLine(
                        color = if (isCenter) colors.textSecondary else colors.border,
                        start = Offset(x, midY - tickH / 2f),
                        end = Offset(x, midY + tickH / 2f),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                val thumbX = ((wheel.luma + 1f) / 2f) * size.width
                drawLine(
                    color = colors.accent,
                    start = Offset(thumbX, 2.dp.toPx()),
                    end = Offset(thumbX, size.height - 2.dp.toPx()),
                    strokeWidth = 2.5.dp.toPx()
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Y / R / G / B numeric readout chips matching Graden
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ChannelReadoutChip("Y", wheel.y, colors.lumaBg, colors.lumaText, Modifier.weight(1f))
            ChannelReadoutChip("R", wheel.r, colors.redBg, colors.redText, Modifier.weight(1f))
            ChannelReadoutChip("G", wheel.g, colors.greenBg, colors.greenText, Modifier.weight(1f))
            ChannelReadoutChip("B", wheel.b, colors.blueBg, colors.blueText, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ChannelReadoutChip(
    label: String,
    value: Float,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
        Text(
            text = String.format(Locale.US, "%.2f", value),
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
    }
}

@Composable
fun PrimaryAdjustmentCard(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    decimals: Int = 1,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var trackWidth by remember { mutableStateOf(1f) }
    val span = (maxValue - minValue).coerceAtLeast(1e-4f)
    val normalized = ((value - minValue) / span).coerceIn(0f, 1f)
    val defaultNorm = ((defaultValue - minValue) / span).coerceIn(0f, 1f)
    val isModified = kotlin.math.abs(value - defaultValue) > span * 0.002f
    val valueText = if (decimals == 0) String.format(Locale.US, "%.0f", value)
    else String.format(Locale.US, "%.${decimals}f", value)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.card)
            .border(
                width = if (isModified) 0.9.dp else 0.6.dp,
                color = if (isModified) colors.accent.copy(alpha = 0.55f) else colors.borderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .pointerInput(label, minValue, maxValue, defaultValue) {
                detectTapGestures(
                    onDoubleTap = { onValueChange(defaultValue) }
                )
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("primary_card_${label.lowercase().replace("/", "_")}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isModified) colors.textPrimary else colors.textSecondary,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = valueText,
                    style = PrimaryReadoutStyle,
                    color = if (isModified) colors.accent else colors.textPrimary
                )
                if (isModified) {
                    IconButton(
                        onClick = { onValueChange(defaultValue) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("primary_reset_${label.lowercase().replace("/", "_")}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset $label",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { trackWidth = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(label, minValue, maxValue) {
                    detectTapGestures(
                        onTap = { offset ->
                            val frac = (offset.x / trackWidth).coerceIn(0f, 1f)
                            onValueChange(minValue + frac * span)
                        },
                        onDoubleTap = { onValueChange(defaultValue) }
                    )
                }
                .pointerInput(label, minValue, maxValue) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val frac = (change.position.x / trackWidth).coerceIn(0f, 1f)
                        onValueChange(minValue + frac * span)
                    }
                }
        ) {
            val cy = size.height / 2f
            val trackStroke = 4.dp.toPx()
            drawLine(
                color = colors.border,
                start = Offset(0f, cy),
                end = Offset(size.width, cy),
                strokeWidth = trackStroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            // Subtle default/zero marker tick
            val defX = defaultNorm * size.width
            drawLine(
                color = colors.textMuted,
                start = Offset(defX, cy - 6.dp.toPx()),
                end = Offset(defX, cy + 6.dp.toPx()),
                strokeWidth = 1.5.dp.toPx()
            )
            val startX = minOf(defaultNorm, normalized) * size.width
            val endX = maxOf(defaultNorm, normalized) * size.width
            drawLine(
                color = colors.accent,
                start = Offset(startX, cy),
                end = Offset(endX, cy),
                strokeWidth = trackStroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            val thumbX = normalized * size.width
            drawCircle(
                color = colors.canvas,
                radius = 9.dp.toPx(),
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = colors.accent,
                radius = 7.dp.toPx(),
                center = Offset(thumbX, cy)
            )
        }
    }
}

@Composable
fun ScopeCanvas(
    mode: ScopeMode,
    scopeData: ScopeData,
    traceGain: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF070709))
            .border(0.6.dp, colors.border, RoundedCornerShape(10.dp))
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val leftPad = 28.dp.toPx()
            val chartW = (size.width - leftPad).coerceAtLeast(1f)
            val chartH = size.height

            if (mode == ScopeMode.VECTORSCOPE) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = (minOf(size.width, size.height) / 2f) - 10.dp.toPx()

                // Graticule rings
                drawCircle(color = colors.borderSubtle, radius = radius, center = center, style = Stroke(1.dp.toPx()))
                drawCircle(color = colors.borderSubtle, radius = radius * 0.5f, center = center, style = Stroke(0.8.dp.toPx()))
                drawLine(color = colors.borderSubtle, start = Offset(center.x - radius, center.y), end = Offset(center.x + radius, center.y))
                drawLine(color = colors.borderSubtle, start = Offset(center.x, center.y - radius), end = Offset(center.x, center.y + radius))

                val n = scopeData.vectorSize
                for (gy in 0 until n) {
                    for (gx in 0 until n) {
                        val density = scopeData.vectorscopeGrid[gy * n + gx]
                        if (density > 0.03f) {
                            val nx = (gx.toFloat() / (n - 1)) * 2f - 1f
                            val ny = (gy.toFloat() / (n - 1)) * 2f - 1f
                            if (nx * nx + ny * ny <= 1f) {
                                drawCircle(
                                    color = Color(0xFF67E8F9).copy(alpha = (density * 0.85f * traceGain).coerceIn(0.15f, 0.98f)),
                                    radius = 2.dp.toPx(),
                                    center = Offset(center.x + nx * radius, center.y + ny * radius)
                                )
                            }
                        }
                    }
                }
            } else {
                // Horizontal IRE grid lines (0..1023)
                val steps = 8
                for (i in 0..steps) {
                    val y = (i.toFloat() / steps) * chartH
                    drawLine(
                        color = colors.borderSubtle,
                        start = Offset(leftPad, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.6.dp.toPx()
                    )
                }

                if (mode == ScopeMode.PARADE) {
                    val colGap = 4.dp.toPx()
                    val chWidth = ((chartW - colGap * 2) / 3f).coerceAtLeast(1f)
                    // Dividers
                    drawLine(color = colors.border, start = Offset(leftPad + chWidth + colGap / 2, 0f), end = Offset(leftPad + chWidth + colGap / 2, chartH))
                    drawLine(color = colors.border, start = Offset(leftPad + chWidth * 2 + colGap * 1.5f, 0f), end = Offset(leftPad + chWidth * 2 + colGap * 1.5f, chartH))

                    drawScopeTrace(scopeData.paradeR, scopeData.paradeCols, scopeData.paradeRows, leftPad, chWidth, chartH, Color(0xFFEF4444), traceGain)
                    drawScopeTrace(scopeData.paradeG, scopeData.paradeCols, scopeData.paradeRows, leftPad + chWidth + colGap, chWidth, chartH, Color(0xFF22C55E), traceGain)
                    drawScopeTrace(scopeData.paradeB, scopeData.paradeCols, scopeData.paradeRows, leftPad + (chWidth + colGap) * 2, chWidth, chartH, Color(0xFF3B82F6), traceGain)
                } else {
                    // Waveform
                    drawScopeTrace(scopeData.lumaWaveform, scopeData.waveformCols, scopeData.waveformRows, leftPad, chartW, chartH, Color(0xFFE5E7EB), traceGain)
                }
            }
        }

        // IRE or RGB Labels
        if (mode != ScopeMode.VECTORSCOPE) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("1023", "768", "512", "256", "0").forEach { ire ->
                    Text(
                        text = ire,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }
            }
            if (mode == ScopeMode.PARADE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Text("R", style = MaterialTheme.typography.labelSmall, color = colors.redText)
                    Text("G", style = MaterialTheme.typography.labelSmall, color = colors.greenText)
                    Text("B", style = MaterialTheme.typography.labelSmall, color = colors.blueText)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawScopeTrace(
    grid: FloatArray,
    cols: Int,
    rows: Int,
    startX: Float,
    width: Float,
    height: Float,
    color: Color,
    gain: Float
) {
    val cellW = width / cols.toFloat()
    val cellH = height / rows.toFloat()
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val intensity = grid[r * cols + c]
            if (intensity > 0.02f) {
                drawRect(
                    color = color.copy(alpha = (intensity * 0.9f * gain).coerceIn(0.1f, 0.98f)),
                    topLeft = Offset(startX + c * cellW, r * cellH),
                    size = Size(cellW.coerceAtLeast(1.5f), cellH.coerceAtLeast(1.5f))
                )
            }
        }
    }
}

/**
 * CapCut-inspired horizontal gradient slider row for Basic & HSL color grading.
 * Features a label above a thin gradient track with a white vertical rounded pill thumb,
 * a dark numeric readout box, accessible up/down stepper arrows, and a per-row reset button.
 */
@Composable
fun CapCutGradientSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    step: Float = 1f,
    decimals: Int = 0,
    trackBrush: Brush,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit = { onValueChange(defaultValue) },
    displayValueFormatter: ((Float) -> String)? = null,
    modifier: Modifier = Modifier,
    testTag: String = "cc_slider_${label.lowercase().replace("/", "_").replace(" ", "_")}"
) {
    val colors = LocalGradenColors.current
    var trackWidth by remember { mutableStateOf(1f) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnReset by rememberUpdatedState(onReset)
    val currentTrackWidth by rememberUpdatedState(trackWidth)
    val minVal = valueRange.start
    val maxVal = valueRange.endInclusive
    val span = (maxVal - minVal).coerceAtLeast(1e-4f)
    val normalized = ((value - minVal) / span).coerceIn(0f, 1f)
    val isModified = abs(value - defaultValue) > span * 0.002f

    val valueText = remember(value, decimals, displayValueFormatter) {
        displayValueFormatter?.invoke(value)
            ?: if (decimals <= 0) String.format(Locale.US, "%.0f", value)
            else String.format(Locale.US, "%.${decimals}f", value)
    }

    val contentAlpha = if (enabled) 1f else 0.42f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp
            ),
            color = (if (isModified && enabled) colors.textPrimary else colors.textSecondary).copy(alpha = contentAlpha),
            maxLines = 1
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Gradient bar + white vertical pill thumb
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .onSizeChanged { trackWidth = it.width.toFloat().coerceAtLeast(1f) }
                    .then(
                        if (enabled) {
                            Modifier
                                .pointerInput(label, minVal, maxVal, defaultValue) {
                                    detectTapGestures(
                                        onTap = { offset ->
                                            val frac = (offset.x / currentTrackWidth).coerceIn(0f, 1f)
                                            currentOnValueChange((minVal + frac * span).coerceIn(minVal, maxVal))
                                        },
                                        onDoubleTap = { currentOnReset() }
                                    )
                                }
                                .pointerInput(label, minVal, maxVal) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        val frac = (change.position.x / currentTrackWidth).coerceIn(0f, 1f)
                                        currentOnValueChange((minVal + frac * span).coerceIn(minVal, maxVal))
                                    }
                                }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                ) {
                    val hPad = 5.dp.toPx()
                    val barW = (size.width - hPad * 2f).coerceAtLeast(1f)
                    val cy = size.height / 2f
                    val trackH = 4.dp.toPx()

                    drawRoundRect(
                        brush = trackBrush,
                        topLeft = Offset(hPad, cy - trackH / 2f),
                        size = Size(barW, trackH),
                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                        alpha = contentAlpha
                    )

                    val thumbX = hPad + normalized * barW
                    val thumbW = 8.dp.toPx()
                    val thumbH = 18.dp.toPx()
                    // Subtle dark shadow rim for crisp visibility over bright yellow/cyan gradients
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.55f * contentAlpha),
                        topLeft = Offset(thumbX - thumbW / 2f - 1.dp.toPx(), cy - thumbH / 2f - 1.dp.toPx()),
                        size = Size(thumbW + 2.dp.toPx(), thumbH + 2.dp.toPx()),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = contentAlpha),
                        topLeft = Offset(thumbX - thumbW / 2f, cy - thumbH / 2f),
                        size = Size(thumbW, thumbH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }

            // Dark numeric value box (#111113 style)
            Box(
                modifier = Modifier
                    .width(50.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.canvas.copy(alpha = 0.92f))
                    .border(
                        width = if (isModified && enabled) 0.9.dp else 0.6.dp,
                        color = if (isModified && enabled) colors.accent.copy(alpha = 0.55f) else colors.borderSubtle,
                        shape = RoundedCornerShape(6.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueText,
                    style = PrimaryReadoutStyle.copy(fontSize = 11.5.sp),
                    color = (if (isModified && enabled) colors.textPrimary else colors.textSecondary).copy(alpha = contentAlpha),
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }

            // Compact vertical up/down stepper arrows with full accessible touch areas
            Column(
                modifier = Modifier.height(48.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 24.dp, height = 24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = enabled) {
                            onValueChange((value + step).coerceIn(minVal, maxVal))
                        }
                        .testTag("${testTag}_inc"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Increase $label",
                        tint = colors.textSecondary.copy(alpha = contentAlpha),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 24.dp, height = 24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = enabled) {
                            onValueChange((value - step).coerceIn(minVal, maxVal))
                        }
                        .testTag("${testTag}_dec"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Decrease $label",
                        tint = colors.textSecondary.copy(alpha = contentAlpha),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Per-row reset button (48dp touch target)
            IconButton(
                onClick = onReset,
                enabled = enabled && isModified,
                modifier = Modifier.testTag("${testTag}_reset")
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset $label",
                    tint = if (isModified && enabled) colors.accent else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

