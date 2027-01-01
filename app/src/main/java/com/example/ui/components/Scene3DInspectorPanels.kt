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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.scene3d.GaussianSplatTracker
import com.example.engine.scene3d.MarkerCameraMath
import com.example.engine.scene3d.Mat4
import com.example.engine.scene3d.MotionPathMath
import com.example.engine.scene3d.Vec3
import com.example.model.Camera3DSpec
import com.example.model.GaussianSplatCloudSpec
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.MotionPathPoint
import com.example.model.MotionPathSpec
import com.example.model.Object3DSpec
import com.example.model.Primitive3DType
import com.example.model.TimelineClip
import com.example.model.TimelineMarker
import com.example.model.ViewportMode
import com.example.ui.theme.LocalGradenColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val OBJECT_SWATCHES = listOf(
    0xFF60A5FAL, 0xFF34D399L, 0xFFF59E0BL, 0xFFFB7185L,
    0xFFA78BFAL, 0xFF22D3EEL, 0xFFE2E8F0L, 0xFF475569L
)

private val MARKER_COLORS = listOf(
    0xFFFF9100L, 0xFF22D3EEL, 0xFF34D399L, 0xFFFB7185L, 0xFFA78BFAL, 0xFFFBBF24L
)

@Composable
fun MarkerEditorDialog(
    marker: TimelineMarker,
    cameraClips: List<TimelineClip>,
    onUpdate: (TimelineMarker) -> Unit,
    onJump: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalGradenColors.current
    var label by remember(marker.id) { mutableStateOf(marker.label) }
    var note by remember(marker.id) { mutableStateOf(marker.note) }
    var colorHex by remember(marker.id) { mutableStateOf(marker.colorHex) }
    var cameraClipId by remember(marker.id) { mutableStateOf(marker.cameraClipId) }
    var fovOverride by remember(marker.id) { mutableStateOf(marker.cameraFovDeg ?: 45f) }
    var useFovOverride by remember(marker.id) { mutableStateOf(marker.cameraFovDeg != null) }
    var transitionMs by remember(marker.id) { mutableFloatStateOf(marker.cameraTransitionMs.toFloat()) }
    var ease by remember(marker.id) { mutableStateOf(marker.cameraEase) }
    var useFocusOverride by remember(marker.id) { mutableStateOf(marker.focusDistance != null) }
    var focusDist by remember(marker.id) { mutableFloatStateOf(marker.focusDistance ?: 5.0f) }
    var useApertureOverride by remember(marker.id) { mutableStateOf(marker.apertureFStop != null) }
    var aperture by remember(marker.id) { mutableFloatStateOf(marker.apertureFStop ?: 2.8f) }
    var showCamMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Flag, contentDescription = null, tint = Color(colorHex))
                Text("Marker Settings", style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("marker_label_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note") },
                    modifier = Modifier.fillMaxWidth().testTag("marker_note_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MARKER_COLORS.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (colorHex == hex) 2.5.dp else 1.dp,
                                    color = if (colorHex == hex) Color.White else colors.borderSubtle,
                                    shape = CircleShape
                                )
                                .clickable { colorHex = hex }
                                .testTag("marker_color_${hex.toString(16)}")
                        )
                    }
                }
                Text("Camera Programming", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                Box {
                    val activeName = cameraClips.firstOrNull { it.id == cameraClipId }?.name ?: "Keep Current Camera"
                    OutlinedButton(
                        onClick = { showCamMenu = true },
                        modifier = Modifier.fillMaxWidth().testTag("marker_camera_dropdown")
                    ) {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(activeName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = showCamMenu, onDismissRequest = { showCamMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Keep Current Camera") },
                            onClick = { cameraClipId = null; showCamMenu = false }
                        )
                        cameraClips.forEach { cam ->
                            DropdownMenuItem(
                                text = { Text(cam.name) },
                                onClick = { cameraClipId = cam.id; showCamMenu = false }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Override FOV (${fovOverride.toInt()}°)", style = MaterialTheme.typography.labelMedium)
                    Switch(checked = useFovOverride, onCheckedChange = { useFovOverride = it })
                }
                if (useFovOverride) {
                    Slider(value = fovOverride, onValueChange = { fovOverride = it }, valueRange = 15f..110f)
                }
                Text("Camera Transition: ${transitionMs.toInt()} ms", style = MaterialTheme.typography.labelMedium)
                Slider(value = transitionMs, onValueChange = { transitionMs = it }, valueRange = 0f..2000f)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(KeyframeEase.HOLD, KeyframeEase.LINEAR, KeyframeEase.SMOOTH, KeyframeEase.EASE_IN, KeyframeEase.EASE_OUT).forEach { e ->
                        FilterChip(selected = ease == e, onClick = { ease = e }, label = { Text(e.displayName) })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Focus Distance (${String.format(Locale.US, "%.1fm", focusDist)})", style = MaterialTheme.typography.labelMedium)
                    Switch(checked = useFocusOverride, onCheckedChange = { useFocusOverride = it })
                }
                if (useFocusOverride) {
                    Slider(value = focusDist, onValueChange = { focusDist = it }, valueRange = 0.5f..30f)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Aperture (f/${String.format(Locale.US, "%.1f", aperture)})", style = MaterialTheme.typography.labelMedium)
                    Switch(checked = useApertureOverride, onCheckedChange = { useApertureOverride = it })
                }
                if (useApertureOverride) {
                    Slider(value = aperture, onValueChange = { aperture = it }, valueRange = 1.2f..22f)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onJump, modifier = Modifier.testTag("marker_jump_btn")) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Jump")
                    }
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                        modifier = Modifier.testTag("marker_delete_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    onUpdate(
                        marker.copy(
                            label = label.ifBlank { "Marker" },
                            note = note,
                            colorHex = colorHex,
                            cameraClipId = cameraClipId,
                            cameraFovDeg = if (useFovOverride) fovOverride else null,
                            cameraTransitionMs = transitionMs.toLong(),
                            cameraEase = ease,
                            focusDistance = if (useFocusOverride) focusDist else null,
                            apertureFStop = if (useApertureOverride) aperture else null
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("marker_save_btn")
            ) {
                Text("Save")
            }
        }
    )
}

@Composable
fun Object3DInspectorPane(
    clip: TimelineClip,
    onUpdateSpec: (Object3DSpec) -> Unit,
    onExpandParts: () -> Unit,
    onImportModel: () -> Unit
) {
    val colors = LocalGradenColors.current
    val spec = clip.object3D ?: Object3DSpec()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                Text(
                    if (spec.primitive == Primitive3DType.IMPORTED) "3D Model (${spec.format})" else "3D Object · ${spec.primitive.displayName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
            }
            OutlinedButton(onClick = onImportModel, modifier = Modifier.testTag("obj3d_import_btn")) {
                Text("Import", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (spec.primitive != Primitive3DType.IMPORTED) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Primitive3DType.entries.filter { it != Primitive3DType.IMPORTED }.forEach { prim ->
                    FilterChip(
                        selected = spec.primitive == prim,
                        onClick = { onUpdateSpec(spec.copy(primitive = prim)) },
                        label = { Text(prim.shortLabel) },
                        modifier = Modifier.testTag("obj3d_prim_${prim.name.lowercase()}")
                    )
                }
            }
        }

        Text("Material Color", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OBJECT_SWATCHES.forEach { hex ->
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .border(
                            if (spec.colorHex == hex) 2.5.dp else 1.dp,
                            if (spec.colorHex == hex) Color.White else colors.borderSubtle,
                            CircleShape
                        )
                        .clickable { onUpdateSpec(spec.copy(colorHex = hex)) }
                )
            }
        }

        Text("Metallic: ${(spec.metallic * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.metallic, onValueChange = { onUpdateSpec(spec.copy(metallic = it)) }, valueRange = 0f..1f)

        Text("Roughness: ${(spec.roughness * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.roughness, onValueChange = { onUpdateSpec(spec.copy(roughness = it)) }, valueRange = 0.05f..1f)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Wireframe Overlay", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
            Switch(
                checked = spec.wireframe,
                onCheckedChange = { onUpdateSpec(spec.copy(wireframe = it)) },
                modifier = Modifier.testTag("obj3d_wireframe_switch")
            )
        }

        Text("Object Role in 3D World", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            com.example.model.Object3DRole.entries.forEach { role ->
                FilterChip(
                    selected = spec.role == role,
                    onClick = { onUpdateSpec(spec.copy(role = role)) },
                    label = { Text(role.shortLabel) },
                    modifier = Modifier.testTag("obj3d_role_${role.name.lowercase()}")
                )
            }
        }
        if (spec.role == com.example.model.Object3DRole.WALL) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Invisible Holdout Wall (Hide objects behind)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                Switch(
                    checked = spec.wallHoldout,
                    onCheckedChange = { onUpdateSpec(spec.copy(wallHoldout = it)) },
                    modifier = Modifier.testTag("obj3d_wall_holdout_switch")
                )
            }
        }
        if (spec.role == com.example.model.Object3DRole.SHADOW_CATCHER) {
            Text("Shadow Opacity: ${(spec.shadowOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Slider(value = spec.shadowOpacity, onValueChange = { onUpdateSpec(spec.copy(shadowOpacity = it)) }, valueRange = 0.1f..1f)
        }

        if (spec.parts.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.panel)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        Text("Hierarchy (${spec.parts.size} parts)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    }
                    if (spec.parts.size > 1 && spec.activePartFilterId == null) {
                        Button(onClick = onExpandParts, modifier = Modifier.testTag("obj3d_expand_parts_btn")) {
                            Text("Expand Parts")
                        }
                    }
                }
                spec.parts.forEach { part ->
                    val indent = if (part.parentPartId != null) 14.dp else 0.dp
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = indent),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(part.colorHex)))
                        Text(
                            text = if (part.parentPartId != null) "└ ${part.name}" else "${part.name} (Root)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${part.triangleCount} tris",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun Camera3DInspectorPane(
    clip: TimelineClip,
    onUpdateCamera: (Camera3DSpec) -> Unit
) {
    val colors = LocalGradenColors.current
    val spec = clip.camera3D ?: Camera3DSpec()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Videocam, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
            Text("3D Camera · ${clip.name}", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
        }
        Text("FOV: ${spec.fovDeg.toInt()}° · Focal: ${spec.focalLengthMm.toInt()}mm", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(
            value = spec.fovDeg,
            onValueChange = { fov ->
                val focal = (18f / kotlin.math.tan(fov * PI / 360.0).toFloat()).coerceIn(12f, 200f)
                onUpdateCamera(spec.copy(fovDeg = fov, focalLengthMm = focal))
            },
            valueRange = 15f..110f,
            modifier = Modifier.testTag("cam3d_fov_slider")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Depth of Field (DoF)", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
            Switch(
                checked = spec.dofEnabled,
                onCheckedChange = { onUpdateCamera(spec.copy(dofEnabled = it)) },
                modifier = Modifier.testTag("cam3d_dof_switch")
            )
        }
        Text("Aperture: f/${String.format(Locale.US, "%.1f", spec.apertureFStop)}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.apertureFStop, onValueChange = { onUpdateCamera(spec.copy(apertureFStop = it)) }, valueRange = 1.2f..22f)
        Text("Focus Distance: ${String.format(Locale.US, "%.1fm", spec.focusDistance)}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.focusDistance, onValueChange = { onUpdateCamera(spec.copy(focusDistance = it)) }, valueRange = 0.5f..30f)
        Text("Exposure EV: ${String.format(Locale.US, "%+.1f", spec.exposureEv)} EV", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.exposureEv, onValueChange = { onUpdateCamera(spec.copy(exposureEv = it)) }, valueRange = -3f..3f)
        Text("Vignette: ${(spec.vignetteStrength * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.vignetteStrength, onValueChange = { onUpdateCamera(spec.copy(vignetteStrength = it)) }, valueRange = 0f..1f)
        Text("Roll: ${spec.rollDeg.toInt()}°", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.rollDeg, onValueChange = { onUpdateCamera(spec.copy(rollDeg = it)) }, valueRange = -45f..45f)

        Text("Look-At Target (X: L/R · Y: Depth · Z: Up/Down)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
        Text("Target X: ${String.format(Locale.US, "%+.2f", spec.targetX)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        Slider(value = spec.targetX, onValueChange = { onUpdateCamera(spec.copy(targetX = it)) }, valueRange = -5f..5f)
        Text("Target Y (Depth): ${String.format(Locale.US, "%+.2f", spec.targetY)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        Slider(value = spec.targetY, onValueChange = { onUpdateCamera(spec.copy(targetY = it)) }, valueRange = -5f..5f)
        Text("Target Z (Up): ${String.format(Locale.US, "%+.2f", spec.targetZ)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        Slider(value = spec.targetZ, onValueChange = { onUpdateCamera(spec.copy(targetZ = it)) }, valueRange = -5f..5f)
    }
}

@Composable
fun MotionPathInspectorPane(
    clip: TimelineClip,
    viewportMode: ViewportMode,
    onUpdatePath: (MotionPathSpec) -> Unit,
    onAddPoint: () -> Unit,
    onRemovePoint: (String) -> Unit,
    onClearPath: () -> Unit
) {
    val colors = LocalGradenColors.current
    val spec = clip.motionPath ?: MotionPathSpec(enabled = false)
    val is3D = viewportMode == ViewportMode.MODE_3D

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Route, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                Text("Path Animation", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            }
            Switch(
                checked = spec.enabled,
                onCheckedChange = { onUpdatePath(spec.copy(enabled = it)) },
                modifier = Modifier.testTag("path_enabled_switch")
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = spec.closed,
                onClick = { onUpdatePath(spec.copy(closed = !spec.closed)) },
                label = { Text("Closed Loop") }
            )
            FilterChip(
                selected = spec.autoOrient,
                onClick = { onUpdatePath(spec.copy(autoOrient = !spec.autoOrient)) },
                label = { Text("Auto-Orient") }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(KeyframeEase.LINEAR, KeyframeEase.SMOOTH, KeyframeEase.EASE_IN, KeyframeEase.EASE_OUT, KeyframeEase.BOUNCE).forEach { e ->
                FilterChip(
                    selected = spec.ease == e,
                    onClick = { onUpdatePath(spec.copy(ease = e)) },
                    label = { Text(e.displayName) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddPoint, modifier = Modifier.testTag("path_add_point_btn")) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Point")
            }
            if (spec.points.isNotEmpty()) {
                OutlinedButton(onClick = onClearPath, modifier = Modifier.testTag("path_clear_btn")) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear")
                }
            }
        }
        spec.points.forEachIndexed { idx, pt ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.panel)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Point ${idx + 1} · X ${String.format(Locale.US, "%+.2f", pt.x)} · Y ${String.format(Locale.US, "%+.2f", pt.y)}" +
                            if (is3D) " · Z ${String.format(Locale.US, "%+.2f", pt.z)}" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textPrimary
                    )
                    IconButton(
                        onClick = { onRemovePoint(pt.id) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove point", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
                fun updatePt(next: MotionPathPoint) {
                    onUpdatePath(spec.copy(points = spec.points.map { if (it.id == pt.id) next else it }))
                }
                Slider(value = pt.x, onValueChange = { updatePt(pt.copy(x = it)) }, valueRange = -0.95f..0.95f)
                Slider(value = pt.y, onValueChange = { updatePt(pt.copy(y = it)) }, valueRange = -0.95f..0.95f)
                if (is3D) {
                    Text("Z (Up/Down): ${String.format(Locale.US, "%+.2f", pt.z)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF60A5FA))
                    Slider(value = pt.z, onValueChange = { updatePt(pt.copy(z = it)) }, valueRange = -0.95f..0.95f)
                }
            }
        }
    }
}

/**
 * Interactive Z-up 3D viewport overlay showing the X-Y ground grid, Z-up axis triad
 * (Red = X Left/Right, Green = Y Front/Back depth, Blue = Z Up/Down height),
 * camera frustum wireframes, Gaussian Splat cloud overlay, and motion path spline.
 */
@Composable
fun Viewport3DOverlay(
    viewportMode: ViewportMode,
    clips: List<TimelineClip>,
    selectedClip: TimelineClip?,
    markers: List<TimelineMarker>,
    splatClouds: List<GaussianSplatCloudSpec>,
    playheadMs: Long,
    modifier: Modifier = Modifier
) {
    val is3D = viewportMode == ViewportMode.MODE_3D
    val hasPath = selectedClip?.motionPath?.let { it.enabled && it.points.size >= 2 } == true
    if (!is3D && !hasPath) return

    var orbitYaw by remember { mutableFloatStateOf(0f) }
    var orbitPitch by remember { mutableFloatStateOf(16f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (is3D) {
                    Modifier.pointerInput(Unit) {
                        detectDragGestures { _, drag ->
                            orbitYaw = (orbitYaw - drag.x * 0.35f) % 360f
                            orbitPitch = (orbitPitch + drag.y * 0.25f).coerceIn(-55f, 75f)
                        }
                    }
                } else Modifier
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (is3D) {
                val baseCam = MarkerCameraMath.resolveAt(playheadMs, clips, markers)
                val dist = (baseCam.eye - baseCam.target).length().coerceIn(2.5f, 12f)
                val yr = orbitYaw * PI / 180.0
                val pr = orbitPitch * PI / 180.0
                val eye = Vec3(
                    x = baseCam.target.x + (dist * cos(pr) * sin(yr)).toFloat(),
                    y = baseCam.target.y - (dist * cos(pr) * cos(yr)).toFloat(),
                    z = baseCam.target.z + (dist * sin(pr)).toFloat()
                )
                val view = Mat4.lookAtZUp(eye, baseCam.target, Vec3.UnitZ, baseCam.rollDeg)
                val proj = Mat4.perspective(baseCam.fovDeg, w / h.coerceAtLeast(1f), 0.1f, 100f)
                val vp = proj * view

                // X-Y ground grid at Z = 0
                val gridColor = Color.White.copy(alpha = 0.14f)
                for (g in -4..4) {
                    val f = g * 0.8f
                    val a = vp.projectToScreen(Vec3(f, -3.2f, 0f), w, h)
                    val b = vp.projectToScreen(Vec3(f, 3.2f, 0f), w, h)
                    if (a.visible && b.visible) drawLine(gridColor, Offset(a.sx, a.sy), Offset(b.sx, b.sy), strokeWidth = 1f)
                    val c = vp.projectToScreen(Vec3(-3.2f, f, 0f), w, h)
                    val d = vp.projectToScreen(Vec3(3.2f, f, 0f), w, h)
                    if (c.visible && d.visible) drawLine(gridColor, Offset(c.sx, c.sy), Offset(d.sx, d.sy), strokeWidth = 1f)
                }

                // Z-up axis triad: X (Red=L/R), Y (Green=Front/Back), Z (Blue=Up/Down)
                val o = vp.projectToScreen(Vec3.Zero, w, h)
                val ax = vp.projectToScreen(Vec3(1.4f, 0f, 0f), w, h)
                val ay = vp.projectToScreen(Vec3(0f, 1.4f, 0f), w, h)
                val az = vp.projectToScreen(Vec3(0f, 0f, 1.4f), w, h)
                if (o.visible && ax.visible) drawLine(Color(0xFFEF4444), Offset(o.sx, o.sy), Offset(ax.sx, ax.sy), strokeWidth = 3f, cap = StrokeCap.Round)
                if (o.visible && ay.visible) drawLine(Color(0xFF22C55E), Offset(o.sx, o.sy), Offset(ay.sx, ay.sy), strokeWidth = 3f, cap = StrokeCap.Round)
                if (o.visible && az.visible) drawLine(Color(0xFF3B82F6), Offset(o.sx, o.sy), Offset(az.sx, az.sy), strokeWidth = 3f, cap = StrokeCap.Round)

                // Draw tracked / imported Gaussian Splats in 3D space
                splatClouds.forEach { cloud ->
                    val pts = GaussianSplatTracker.getCachedSplats(cloud.id)
                    pts.take(800).forEach { sp ->
                        val p = vp.projectToScreen(Vec3(sp.x, sp.y, sp.z), w, h)
                        if (p.visible) {
                            val r = ((sp.scaleX * cloud.splatScale * w) / p.w.coerceAtLeast(0.5f)).coerceIn(2f, 16f)
                            drawCircle(Color(sp.colorArgb).copy(alpha = (sp.opacity * cloud.opacity).coerceIn(0.1f, 1f)), radius = r, center = Offset(p.sx, p.sy))
                        }
                    }
                }

                // Draw camera frustums
                clips.filter { it.type == MediaType.CAMERA_3D }.forEach { camClip ->
                    val pos = Vec3(camClip.transform.offsetX * 5f, camClip.transform.depthY * 5f - 5f, camClip.transform.posZ * 5f + 1.4f)
                    val cp = vp.projectToScreen(pos, w, h)
                    val spec = camClip.camera3D
                    val tp = vp.projectToScreen(Vec3(spec?.targetX ?: 0f, spec?.targetY ?: 0f, spec?.targetZ ?: 0f), w, h)
                    if (cp.visible) {
                        drawCircle(Color(0xFFFBBF24), radius = 7f, center = Offset(cp.sx, cp.sy))
                        if (tp.visible) {
                            drawLine(Color(0xFFFBBF24).copy(alpha = 0.7f), Offset(cp.sx, cp.sy), Offset(tp.sx, tp.sy), strokeWidth = 2f)
                        }
                    }
                }
            }

            // Motion path spline overlay (works in both 2D and 3D modes)
            if (hasPath && selectedClip != null) {
                val samples = MotionPathMath.samplePolyline(selectedClip.motionPath, 16)
                if (samples.size >= 2) {
                    val path = Path()
                    samples.forEachIndexed { i, v ->
                        val sx = (0.5f + v.x * 0.5f) * w
                        val sy = (0.5f + v.y * 0.5f) * h
                        if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                    }
                    drawPath(path, color = Color(0xFF22D3EE), style = Stroke(width = 3f, cap = StrokeCap.Round))
                    selectedClip.motionPath?.points?.forEach { pt ->
                        val sx = (0.5f + pt.x * 0.5f) * w
                        val sy = (0.5f + pt.y * 0.5f) * h
                        drawCircle(Color(0xFF22D3EE), radius = 8f, center = Offset(sx, sy))
                        drawCircle(Color.White, radius = 3.5f, center = Offset(sx, sy))
                    }
                }
            }
        }
        if (is3D) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("3D Z-Up", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Text("X:L/R", style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444))
                Text("Y:Depth", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E))
                Text("Z:Up", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6))
            }
        }
    }
}
