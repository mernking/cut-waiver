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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.formatTimecode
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
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current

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
