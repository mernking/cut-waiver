package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.MulticamGroup
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import java.util.Locale

@Composable
fun MulticamPodcastPanel(
    selectedClip: TimelineClip,
    multicamGroups: List<MulticamGroup>,
    availableAssets: List<MediaAsset>,
    isPlaying: Boolean,
    onCreateGroupFromVideoAssets: () -> Unit,
    onSyncByWaveform: (String) -> Unit,
    onPunchAngleCut: (String, Int) -> Unit,
    onSwapClipAngle: (String, Int) -> Unit,
    onToggleAudioFollowsVideo: (String, Boolean) -> Unit
) {
    val colors = LocalGradenColors.current
    val activeGroup = multicamGroups.firstOrNull { it.id == selectedClip.multicamGroupId }
        ?: multicamGroups.firstOrNull()
    val videoAssetsCount = availableAssets.count { it.type == MediaType.VIDEO }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Videocam, contentDescription = "Multicam", tint = colors.accent, modifier = Modifier.size(16.dp))
                Text(
                    text = "Multicam Podcast",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (activeGroup != null) {
                OutlinedButton(
                    onClick = { onSyncByWaveform(activeGroup.id) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("multicam_sync_waveform")
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Sync Audio", modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sync Audio", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (activeGroup == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.card)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Sync multiple cameras for podcast editing",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                Text(
                    text = "Import 2–4 camera angles into the Media Bin (currently $videoAssetsCount video clip${if (videoAssetsCount == 1) "" else "s"}). Cweaver auto-syncs them by audio waveform and lets you switch angles live while keeping your master mic locked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Button(
                    onClick = onCreateGroupFromVideoAssets,
                    enabled = videoAssetsCount >= 2,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("multicam_create_group")
                ) {
                    Text(
                        text = if (videoAssetsCount >= 2) "Create Multicam Group ($videoAssetsCount cams)" else "Need 2+ Video Angles",
                        color = colors.canvas,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            return@Column
        }

        // Audio routing switch: Locked Master Mic (podcast default) vs Audio Follows Video
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = if (activeGroup.audioFollowsVideo) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = if (activeGroup.audioFollowsVideo) colors.accent else colors.audioGreen,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = if (activeGroup.audioFollowsVideo) "Audio Follows Video" else "Locked Master Mic",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (activeGroup.audioFollowsVideo) "Switches camera audio on cuts" else "Keeps podcast recorder unbroken",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }
            }
            Switch(
                checked = activeGroup.audioFollowsVideo,
                onCheckedChange = { onToggleAudioFollowsVideo(activeGroup.id, it) },
                colors = SwitchDefaults.colors(checkedThumbColor = colors.accent),
                modifier = Modifier.testTag("multicam_audio_follows_toggle")
            )
        }

        Text(
            text = if (isPlaying) "LIVE: Tap angle to punch cut at playhead" else "Tap angle to switch selected cut (or play to punch live)",
            style = MaterialTheme.typography.labelSmall,
            color = if (isPlaying) colors.accent else colors.textSecondary
        )

        // 2x2 Angle Switcher Grid
        val angles = activeGroup.angles
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            angles.chunked(2).forEachIndexed { rowIdx, pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEachIndexed { colIdx, angle ->
                        val angleIdx = rowIdx * 2 + colIdx
                        val isActive = selectedClip.activeAngleIndex == angleIdx && selectedClip.multicamGroupId == activeGroup.id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(86.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isActive) colors.accent.copy(alpha = 0.2f) else colors.card)
                                .border(
                                    width = if (isActive) 2.dp else 0.8.dp,
                                    color = if (isActive) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    if (isPlaying) {
                                        onPunchAngleCut(activeGroup.id, angleIdx)
                                    } else {
                                        onSwapClipAngle(selectedClip.id, angleIdx)
                                    }
                                }
                                .padding(10.dp)
                                .testTag("multicam_angle_${angleIdx + 1}")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (isActive) colors.accent else colors.canvas)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "CAM ${angleIdx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isActive) colors.canvas else colors.textPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "${(angle.confidence * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.audioGreen
                                    )
                                }
                                Column {
                                    Text(
                                        text = angle.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = String.format(Locale.US, "Offset %+d ms", angle.offsetMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted
                                    )
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        HorizontalDivider(color = colors.borderSubtle)
        OutlinedButton(
            onClick = onCreateGroupFromVideoAssets,
            enabled = videoAssetsCount >= 2,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
        ) {
            Text("Rebuild Multicam Group ($videoAssetsCount angles)", style = MaterialTheme.typography.labelMedium)
        }
    }
}
