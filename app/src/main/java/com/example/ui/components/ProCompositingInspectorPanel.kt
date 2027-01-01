package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.AutoAwesome
import com.example.engine.CompositingMathEngine
import com.example.model.BlendMode
import com.example.model.ClipTransform
import com.example.model.CornerPinSpec
import com.example.model.FrameInterpolationMode
import com.example.model.LiquifyTool
import com.example.model.MatteMode
import com.example.model.MediaType
import com.example.model.MeshWarpSpec
import com.example.model.MotionBehaviorType
import com.example.model.MotionTrackerSpec
import com.example.model.ProceduralMotionSpec
import com.example.model.ReframeMode
import com.example.model.RotoRefinement
import com.example.model.StabilizationSpec
import com.example.model.TimelineClip
import com.example.model.VirtualCamera3D
import com.example.ui.theme.LocalGradenColors
import java.util.Locale

@Composable
fun ProTrackingAndCompositingPanel(
    clip: TimelineClip,
    allClips: List<TimelineClip>,
    virtualCamera3D: VirtualCamera3D,
    isProcessingAiTask: Boolean,
    onUpdateBlendMode: (BlendMode) -> Unit,
    onUpdateMatteMode: (MatteMode) -> Unit,
    onUpdateFrameInterp: (FrameInterpolationMode) -> Unit,
    onUpdateRoto: (RotoRefinement) -> Unit,
    onUpdateTracker: (MotionTrackerSpec) -> Unit,
    onRunMotionTrack: () -> Unit,
    onAttachClipToTracker: (String) -> Unit,
    onUpdateStabilization: (StabilizationSpec) -> Unit,
    onRunStabilize: () -> Unit,
    onUpdateTransform3D: (ClipTransform) -> Unit,
    onUpdateVirtualCamera3D: (VirtualCamera3D) -> Unit,
    onAddAdjustmentLayerTrack: () -> Unit,
    onAnalyzeReelsReframe: (ReframeMode) -> Unit,
    onUpdateParentClipId: (String?) -> Unit = {},
    onToggleNullController: (Boolean) -> Unit = {},
    onUpdateProceduralMotion: (ProceduralMotionSpec) -> Unit = {},
    onUpdateMotionBlur: (Float) -> Unit = {},
    viewportMode: com.example.model.ViewportMode = com.example.model.ViewportMode.MODE_2D,
    onRunSplatTrack: () -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val roto = clip.roto ?: RotoRefinement()
    val tracker = clip.motionTracker ?: MotionTrackerSpec()
    val stab = clip.stabilization ?: StabilizationSpec()
    val attachCandidates = remember(allClips, clip.id) { allClips.filter { it.id != clip.id } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Blend Modes & Luma/Alpha Track Mattes
        SectionHeader(icon = Icons.Rounded.Layers, title = "Blend Mode & Track Matte")
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BlendMode.entries.forEach { mode ->
                SegmentedPill(
                    label = mode.displayName,
                    selected = clip.blendMode == mode,
                    accentColor = colors.accent,
                    onClick = { onUpdateBlendMode(mode) },
                    testTag = "blend_mode_${mode.name.lowercase()}"
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MatteMode.entries.forEach { mode ->
                SegmentedPill(
                    label = mode.displayName,
                    selected = clip.matteMode == mode,
                    accentColor = colors.accent,
                    onClick = { onUpdateMatteMode(mode) },
                    testTag = "matte_mode_${mode.name.lowercase()}"
                )
            }
        }
        OutlinedButton(
            onClick = onAddAdjustmentLayerTrack,
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("add_adjustment_layer_button")
        ) {
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add Adjustment Layer Track (Affects Below)", style = MaterialTheme.typography.labelMedium)
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 2. Optical Flow Slow Motion
        SectionHeader(icon = Icons.Rounded.SlowMotionVideo, title = "Frame Interpolation / Optical Flow")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FrameInterpolationMode.entries.forEach { mode ->
                SegmentedPill(
                    label = mode.displayName,
                    selected = clip.frameInterpolation == mode,
                    accentColor = colors.accent,
                    onClick = { onUpdateFrameInterp(mode) },
                    modifier = Modifier.weight(1f),
                    testTag = "interp_mode_${mode.name.lowercase()}"
                )
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 3. Motion Tracking (Planar / Point + Attach Layer)
        SectionHeader(icon = Icons.Rounded.CenterFocusStrong, title = "Planar & Point Motion Tracker")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SegmentedPill(
                label = "Point Track",
                selected = !tracker.isPlanar,
                accentColor = colors.accent,
                onClick = { onUpdateTracker(tracker.copy(enabled = true, isPlanar = false)) },
                testTag = "tracker_mode_point"
            )
            SegmentedPill(
                label = "Planar Box",
                selected = tracker.isPlanar,
                accentColor = colors.accent,
                onClick = { onUpdateTracker(tracker.copy(enabled = true, isPlanar = true)) },
                testTag = "tracker_mode_planar"
            )
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onRunMotionTrack,
                enabled = !isProcessingAiTask,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("tracker_run_button")
            ) {
                Text("Track (${tracker.keyframes.size})", color = colors.canvas, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (attachCandidates.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                attachCandidates.take(6).forEach { target ->
                    val attached = target.id in tracker.attachedClipIds
                    SegmentedPill(
                        label = target.name.take(12),
                        selected = attached,
                        accentColor = colors.audioGreen,
                        onClick = { onAttachClipToTracker(target.id) },
                        testTag = "tracker_attach_${target.id}"
                    )
                }
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 4. YouTube-to-Reels Active Speaker Reframe (ML Kit + Audio Energy)
        SectionHeader(icon = Icons.Rounded.CenterFocusStrong, title = "9:16 Reels Active-Speaker Reframe")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(ReframeMode.FOLLOW_SPEAKER to "Follow Speaker", ReframeMode.SPLIT_TWO_SPEAKER to "2-Speaker Split").forEach { (m, label) ->
                Button(
                    onClick = { onAnalyzeReelsReframe(m) },
                    enabled = !isProcessingAiTask,
                    colors = ButtonDefaults.buttonColors(containerColor = if (clip.reframePlan?.mode == m) colors.accent else colors.card),
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("reframe_${m.name.lowercase()}")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (clip.reframePlan?.mode == m) colors.canvas else colors.textPrimary
                    )
                }
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 5. Camera Stabilization
        SectionHeader(icon = Icons.Rounded.AutoFixHigh, title = "Camera Stabilization")
        CompactSliderRow(
            label = "Smoothness",
            value = stab.smoothness,
            valueLabel = "${(stab.smoothness * 100).toInt()}%",
            onValueChange = { onUpdateStabilization(stab.copy(smoothness = it)) }
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Auto-Zoom Border Crop", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                Switch(
                    checked = stab.autoZoomCrop,
                    onCheckedChange = { onUpdateStabilization(stab.copy(autoZoomCrop = it)) },
                    colors = SwitchDefaults.colors(checkedThumbColor = colors.accent)
                )
            }
            OutlinedButton(
                onClick = onRunStabilize,
                enabled = !isProcessingAiTask,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("stabilize_run_button")
            ) {
                Text(if (stab.enabled) "Re-Stabilize" else "Stabilize", style = MaterialTheme.typography.labelSmall)
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 6. Roto Brush Edge Refinement & Hair Softness
        SectionHeader(icon = Icons.Rounded.AutoFixHigh, title = "Roto Edge Feather & Hair Refine")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Roto Refinement", style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
            Switch(
                checked = roto.enabled,
                onCheckedChange = { onUpdateRoto(roto.copy(enabled = it)) },
                colors = SwitchDefaults.colors(checkedThumbColor = colors.accent),
                modifier = Modifier.testTag("roto_enable_switch")
            )
        }
        if (roto.enabled) {
            CompactSliderRow("Feather", roto.feather, "${(roto.feather * 100).toInt()}%") { onUpdateRoto(roto.copy(feather = it)) }
            CompactSliderRow("Edge Contrast", roto.edgeContrast, "${(roto.edgeContrast * 100).toInt()}%") { onUpdateRoto(roto.copy(edgeContrast = it)) }
            CompactSliderRow("Hair Softness", roto.hairSoftness, "${(roto.hairSoftness * 100).toInt()}%") { onUpdateRoto(roto.copy(hairSoftness = it)) }
            CompactSliderRow("Choke / Shift", (roto.choke + 0.45f) / 0.9f, String.format(Locale.US, "%+.0f%%", roto.choke * 100f)) {
                onUpdateRoto(roto.copy(choke = (it * 0.9f - 0.45f).coerceIn(-0.45f, 0.45f)))
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 7. 3D Camera / Z-Depth Parallax
        SectionHeader(icon = Icons.Rounded.ViewInAr, title = "3D Camera & Z-Depth Parallax")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Virtual 3D Camera", style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
            Switch(
                checked = virtualCamera3D.enabled,
                onCheckedChange = { onUpdateVirtualCamera3D(virtualCamera3D.copy(enabled = it)) },
                colors = SwitchDefaults.colors(checkedThumbColor = colors.accent),
                modifier = Modifier.testTag("camera3d_enable_switch")
            )
        }
        if (viewportMode == com.example.model.ViewportMode.MODE_3D) {
            CompactSliderRow(
                label = "Z (Up / Down)",
                value = ((clip.transform.posZ + 1.5f) / 3f).coerceIn(0f, 1f),
                valueLabel = String.format(Locale.US, "%+.2f", clip.transform.posZ)
            ) {
                onUpdateTransform3D(clip.transform.copy(posZ = (it * 3f - 1.5f)))
            }
            CompactSliderRow(
                label = "Y (Front / Back Depth)",
                value = ((clip.transform.depthY + 1.5f) / 3f).coerceIn(0f, 1f),
                valueLabel = String.format(Locale.US, "%+.2f", clip.transform.depthY)
            ) {
                val dy = it * 3f - 1.5f
                onUpdateTransform3D(clip.transform.copy(depthY = dy, zDepth = dy))
            }
        }
        if (virtualCamera3D.enabled && viewportMode == com.example.model.ViewportMode.MODE_3D) {
            CompactSliderRow("Camera Dolly Z (Up)", ((virtualCamera3D.posZ + 1.2f) / 2.4f).coerceIn(0f, 1f), String.format(Locale.US, "%+.2f", virtualCamera3D.posZ)) {
                onUpdateVirtualCamera3D(virtualCamera3D.copy(posZ = it * 2.4f - 1.2f))
            }
            CompactSliderRow("Camera Orbit X", ((virtualCamera3D.posX + 0.6f) / 1.2f).coerceIn(0f, 1f), String.format(Locale.US, "%+.2f", virtualCamera3D.posX)) {
                onUpdateVirtualCamera3D(virtualCamera3D.copy(posX = it * 1.2f - 0.6f))
            }
            CompactSliderRow("Camera Yaw", ((virtualCamera3D.rotYDeg + 35f) / 70f).coerceIn(0f, 1f), "${virtualCamera3D.rotYDeg.toInt()}°") {
                onUpdateVirtualCamera3D(virtualCamera3D.copy(rotYDeg = it * 70f - 35f))
            }
        }

        if (clip.type == MediaType.VIDEO) {
            HorizontalDivider(color = colors.borderSubtle)
            SectionHeader(icon = Icons.Rounded.AutoAwesome, title = "Gaussian Splat Video Tracking")
            val splat = clip.splatCloud
            Text(
                text = if (splat != null) {
                    "Tracked ${splat.pointCount} 3D splats · ${splat.keyframes.size} camera poses"
                } else {
                    "Reconstruct sparse 3D Gaussian Splats and camera trajectory from video frames."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            androidx.compose.material3.Button(
                onClick = onRunSplatTrack,
                enabled = !isProcessingAiTask,
                modifier = Modifier.fillMaxWidth().testTag("gaussian_splat_track_btn")
            ) {
                Text(if (splat != null) "Re-Track Gaussian Splats" else "Track Gaussian Splats")
            }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // 8. AbsentMotion Procedural Motion, Velocity Blur & Null Parenting
        val motionSpec = clip.proceduralMotion ?: ProceduralMotionSpec()
        SectionHeader(icon = Icons.Rounded.AutoFixHigh, title = "AbsentMotion & Null Parent Rig")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Invisible Null Controller Layer", style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
            Switch(
                checked = clip.isNullController,
                onCheckedChange = onToggleNullController,
                colors = SwitchDefaults.colors(checkedThumbColor = colors.accent),
                modifier = Modifier.testTag("null_controller_switch")
            )
        }
        if (attachCandidates.isNotEmpty()) {
            Text("Parent Layer (Inherits Motion)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SegmentedPill(
                    label = "None",
                    selected = clip.parentClipId == null,
                    accentColor = colors.accent,
                    onClick = { onUpdateParentClipId(null) },
                    testTag = "parent_clip_none"
                )
                attachCandidates.take(8).forEach { candidate ->
                    SegmentedPill(
                        label = if (candidate.isNullController) "Null: ${candidate.name.take(10)}" else candidate.name.take(12),
                        selected = clip.parentClipId == candidate.id,
                        accentColor = colors.audioGreen,
                        onClick = { onUpdateParentClipId(candidate.id) },
                        testTag = "parent_clip_${candidate.id}"
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MotionBehaviorType.entries.forEach { behavior ->
                SegmentedPill(
                    label = behavior.displayName,
                    selected = motionSpec.type == behavior,
                    accentColor = colors.accent,
                    onClick = { onUpdateProceduralMotion(motionSpec.copy(type = behavior)) },
                    testTag = "motion_behavior_${behavior.name.lowercase()}"
                )
            }
        }
        if (motionSpec.type != MotionBehaviorType.NONE) {
            CompactSliderRow(
                label = "Frequency",
                value = (motionSpec.frequencyHz / 6f).coerceIn(0f, 1f),
                valueLabel = String.format(Locale.US, "%.1f Hz", motionSpec.frequencyHz)
            ) {
                onUpdateProceduralMotion(motionSpec.copy(frequencyHz = (it * 6f).coerceIn(0.1f, 6f)))
            }
            CompactSliderRow(
                label = "Amplitude",
                value = (motionSpec.amplitude / 1.5f).coerceIn(0f, 1f),
                valueLabel = "${(motionSpec.amplitude * 100).toInt()}%"
            ) {
                onUpdateProceduralMotion(motionSpec.copy(amplitude = (it * 1.5f).coerceIn(0f, 1.5f)))
            }
        }
        CompactSliderRow(
            label = "Velocity Motion Blur",
            value = clip.motionBlurAmount.coerceIn(0f, 1f),
            valueLabel = "${(clip.motionBlurAmount * 100).toInt()}%"
        ) {
            onUpdateMotionBlur(it.coerceIn(0f, 1f))
        }
    }
}

@Composable
fun WarpAndCornerPinPanel(
    clip: TimelineClip,
    onUpdateCornerPin: (CornerPinSpec) -> Unit,
    onUpdateMeshWarp: (MeshWarpSpec) -> Unit
) {
    val colors = LocalGradenColors.current
    val pin = clip.cornerPin ?: CornerPinSpec()
    val mesh = clip.meshWarp ?: MeshWarpSpec()
    var activeLiquifyTool by remember { mutableStateOf(LiquifyTool.PUSH) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(icon = Icons.Rounded.ViewInAr, title = "Corner Pin & Perspective Warp")
            OutlinedButton(
                onClick = {
                    onUpdateCornerPin(CornerPinSpec(enabled = false))
                    onUpdateMeshWarp(MeshWarpSpec(enabled = false))
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("warp_reset_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Reset Warp", modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Corner Pin toggles & sliders
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable 4-Corner Pin", style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
            Switch(
                checked = pin.enabled,
                onCheckedChange = { onUpdateCornerPin(pin.copy(enabled = it)) },
                colors = SwitchDefaults.colors(checkedThumbColor = colors.accent),
                modifier = Modifier.testTag("corner_pin_toggle")
            )
        }
        if (pin.enabled) {
            CompactSliderRow("Top-Left X", pin.tlX.coerceIn(0f, 1f), "${(pin.tlX * 100).toInt()}%") { onUpdateCornerPin(pin.copy(tlX = it)) }
            CompactSliderRow("Top-Right X", pin.trX.coerceIn(0f, 1f), "${(pin.trX * 100).toInt()}%") { onUpdateCornerPin(pin.copy(trX = it)) }
            CompactSliderRow("Bottom-Left Y", pin.blY.coerceIn(0f, 1f), "${(pin.blY * 100).toInt()}%") { onUpdateCornerPin(pin.copy(blY = it)) }
            CompactSliderRow("Bottom-Right Y", pin.brY.coerceIn(0f, 1f), "${(pin.brY * 100).toInt()}%") { onUpdateCornerPin(pin.copy(brY = it)) }
        }

        HorizontalDivider(color = colors.borderSubtle)

        // Interactive Mesh Warp / Liquify Pad
        SectionHeader(icon = Icons.Rounded.AutoFixHigh, title = "Mesh Warp / Liquify Brush")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LiquifyTool.entries.forEach { tool ->
                SegmentedPill(
                    label = tool.displayName,
                    selected = activeLiquifyTool == tool,
                    accentColor = colors.accent,
                    onClick = { activeLiquifyTool = tool },
                    modifier = Modifier.weight(1f),
                    testTag = "liquify_tool_${tool.name.lowercase()}"
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.card)
                .border(1.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .pointerInput(activeLiquifyTool, mesh) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val dx = dragAmount.x / size.width.coerceAtLeast(1)
                        val dy = dragAmount.y / size.height.coerceAtLeast(1)
                        onUpdateMeshWarp(
                            CompositingMathEngine.applyLiquifyBrush(mesh, activeLiquifyTool, nx, ny, dx, dy)
                        )
                    }
                }
                .testTag("liquify_mesh_pad")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val n = mesh.gridSize.coerceIn(3, 9)
                for (gy in 0 until n) {
                    for (gx in 0 until n) {
                        val u = gx.toFloat() / (n - 1).toFloat()
                        val v = gy.toFloat() / (n - 1).toFloat()
                        val (dx, dy) = CompositingMathEngine.sampleMeshDisplacement(mesh, u, v)
                        val pt = Offset((u + dx) * size.width, (v + dy) * size.height)
                        if (gx < n - 1) {
                            val u2 = (gx + 1).toFloat() / (n - 1).toFloat()
                            val (dx2, dy2) = CompositingMathEngine.sampleMeshDisplacement(mesh, u2, v)
                            drawLine(colors.accent.copy(alpha = 0.55f), pt, Offset((u2 + dx2) * size.width, (v + dy2) * size.height), strokeWidth = 2f)
                        }
                        if (gy < n - 1) {
                            val v2 = (gy + 1).toFloat() / (n - 1).toFloat()
                            val (dx2, dy2) = CompositingMathEngine.sampleMeshDisplacement(mesh, u, v2)
                            drawLine(colors.accent.copy(alpha = 0.55f), pt, Offset((u + dx2) * size.width, (v2 + dy2) * size.height), strokeWidth = 2f)
                        }
                        drawCircle(Color.White, radius = 4f, center = pt)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    val colors = LocalGradenColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    value: Float,
    valueLabel: String,
    onValueChange: (Float) -> Unit
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.width(92.dp)
        )
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textPrimary,
            modifier = Modifier.width(42.dp)
        )
    }
}
