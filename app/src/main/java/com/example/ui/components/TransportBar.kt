package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.formatTimecode
import com.example.model.PreviewQualityRatio
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeLargeStyle
import com.example.ui.theme.TimecodeSmallStyle

@Composable
fun TransportBar(
    playheadMs: Long,
    totalDurationMs: Long,
    fps: Int,
    isPlaying: Boolean,
    isHdr: Boolean,
    proxyEnabled: Boolean,
    activeTracksCount: Int,
    totalTracksCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    onTogglePlay: () -> Unit,
    onStepFrames: (Int) -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleProxy: () -> Unit,
    onToggleHdr: () -> Unit,
    previewRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_2,
    proxyRatio: PreviewQualityRatio = PreviewQualityRatio.RATIO_1_4,
    onSelectPreviewRatio: (PreviewQualityRatio) -> Unit = {},
    onSelectProxyRatio: (PreviewQualityRatio) -> Unit = {},
    onOpenSettings: (() -> Unit)? = null,
    hasArmedAudioTrack: Boolean = false,
    isRecordingAudio: Boolean = false,
    recordingElapsedMs: Long = 0L,
    recordingLevel: Float = 0f,
    recordingInputLabel: String = "System Default",
    onToggleRecord: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var showRatioMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.canvas)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        // Telemetry strip matching studio layout
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatTimecode(playheadMs, fps),
                    style = TimecodeLargeStyle,
                    color = colors.accent
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "/ ${formatTimecode(totalDurationMs, fps)}",
                    style = TimecodeSmallStyle,
                    color = colors.textMuted
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (isHdr) "HDR" else "SDR",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isHdr) colors.accent else colors.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleHdr)
                        .padding(horizontal = 5.dp, vertical = 3.dp)
                        .testTag("hdr_sdr_toggle")
                )

                val activeRatioLabel = if (proxyEnabled) proxyRatio.label else previewRatio.label
                Box {
                    Text(
                        text = activeRatioLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.card)
                            .border(0.5.dp, colors.border, RoundedCornerShape(6.dp))
                            .clickable { showRatioMenu = true }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                            .testTag("preview_quality_ratio_button")
                    )
                    DropdownMenu(
                        expanded = showRatioMenu,
                        onDismissRequest = { showRatioMenu = false },
                        containerColor = colors.panel
                    ) {
                        DropdownMenuItem(
                            text = { Text("Preview Quality", style = MaterialTheme.typography.labelSmall, color = colors.textMuted) },
                            onClick = {},
                            enabled = false
                        )
                        PreviewQualityRatio.entries.forEach { r ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${if (previewRatio == r) "● " else ""}${r.label} · ${r.subtitle}",
                                        color = if (previewRatio == r) colors.accent else colors.textPrimary
                                    )
                                },
                                onClick = {
                                    showRatioMenu = false
                                    onSelectPreviewRatio(r)
                                },
                                modifier = Modifier.testTag("ratio_menu_preview_${r.label}")
                            )
                        }
                        HorizontalDivider(color = colors.borderSubtle)
                        DropdownMenuItem(
                            text = { Text("Proxy Ratio", style = MaterialTheme.typography.labelSmall, color = colors.textMuted) },
                            onClick = {},
                            enabled = false
                        )
                        PreviewQualityRatio.entries.forEach { r ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${if (proxyRatio == r) "● " else ""}${r.label} Proxy",
                                        color = if (proxyRatio == r) colors.clipBlue else colors.textPrimary
                                    )
                                },
                                onClick = {
                                    showRatioMenu = false
                                    onSelectProxyRatio(r)
                                },
                                modifier = Modifier.testTag("ratio_menu_proxy_${r.label}")
                            )
                        }
                        if (onOpenSettings != null) {
                            HorizontalDivider(color = colors.borderSubtle)
                            DropdownMenuItem(
                                text = { Text("Studio Settings...", color = colors.textPrimary) },
                                leadingIcon = { Icon(Icons.Rounded.Tune, null, tint = colors.accent) },
                                onClick = {
                                    showRatioMenu = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.card)
                        .border(0.5.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (proxyEnabled) colors.clipBlue else colors.audioGreen)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (proxyEnabled) "Proxy" else "Native $activeTracksCount/$totalTracksCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }

                // Compact Proxy Pill Switch
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleProxy)
                        .padding(horizontal = 2.dp, vertical = 3.dp)
                        .testTag("proxy_toggle")
                ) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(13.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (proxyEnabled) colors.clipBlue else colors.cardHigh),
                        contentAlignment = if (proxyEnabled) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(2.dp)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(colors.textPrimary)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        if (isRecordingAudio) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.error.copy(alpha = 0.14f))
                    .border(0.5.dp, colors.error.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("transport_recording_strip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.error)
                )
                Text(
                    text = "REC ${formatTimecode(recordingElapsedMs, fps)}",
                    style = TimecodeSmallStyle,
                    color = colors.error
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.cardHigh)
                ) {
                    val levelColor = when {
                        recordingLevel > 0.88f -> colors.error
                        recordingLevel > 0.65f -> colors.accent
                        else -> colors.audioGreen
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(recordingLevel.coerceIn(0f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(levelColor)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Active microphone",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = recordingInputLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
        }

        // Non-overlapping Transport & Undo/Redo Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                TransportIconButton(
                    icon = Icons.Rounded.SkipPrevious,
                    description = "Jump to start",
                    onClick = onJumpStart,
                    testTag = "transport_jump_start"
                )
                TransportIconButton(
                    icon = Icons.Rounded.ChevronLeft,
                    description = "Step backward one frame",
                    onClick = { onStepFrames(-1) },
                    testTag = "transport_step_back"
                )

                // Studio Play Button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(onClick = onTogglePlay)
                        .testTag("transport_play_pause"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                if (onToggleRecord != null) {
                    val recBg = when {
                        isRecordingAudio -> colors.error
                        hasArmedAudioTrack -> colors.error.copy(alpha = 0.22f)
                        else -> colors.card
                    }
                    val recBorder = when {
                        isRecordingAudio -> colors.error
                        hasArmedAudioTrack -> colors.error.copy(alpha = 0.85f)
                        else -> colors.border
                    }
                    val recTint = when {
                        isRecordingAudio -> Color.White
                        hasArmedAudioTrack -> colors.error
                        else -> colors.textSecondary
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(recBg)
                            .border(1.dp, recBorder, CircleShape)
                            .clickable(onClick = onToggleRecord)
                            .testTag("transport_record_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isRecordingAudio) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                            contentDescription = if (isRecordingAudio) "Stop recording" else if (hasArmedAudioTrack) "Record armed audio tracks" else "Arm and record audio",
                            tint = recTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                TransportIconButton(
                    icon = Icons.Rounded.ChevronRight,
                    description = "Step forward one frame",
                    onClick = { onStepFrames(1) },
                    testTag = "transport_step_forward"
                )
                TransportIconButton(
                    icon = Icons.Rounded.SkipNext,
                    description = "Jump to end",
                    onClick = onJumpEnd,
                    testTag = "transport_jump_end"
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(34.dp)
                        .testTag("transport_undo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) colors.textPrimary else colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(34.dp)
                        .testTag("transport_redo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) colors.textPrimary else colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(colors.card),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = colors.textPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
