package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Rotate90DegreesCcw
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.sp
import com.example.engine.TransformMath
import com.example.engine.scene3d.GaussianSplatTracker
import com.example.engine.scene3d.MarkerCameraMath
import com.example.engine.scene3d.Mat4
import com.example.engine.scene3d.MotionPathMath
import com.example.engine.scene3d.Vec3
import com.example.model.ActiveCameraKeyframe
import com.example.model.Camera3DSpec
import com.example.model.GaussianSplatCloudSpec
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.MotionPathPlane
import com.example.model.MotionPathPoint
import com.example.model.MotionPathSpec
import com.example.model.MotionPathTemplateConfig
import com.example.model.MotionPathTemplateType
import com.example.model.Object3DRole
import com.example.model.Object3DSpec
import com.example.model.Primitive3DType
import com.example.model.TimelineClip
import com.example.model.TimelineMarker
import com.example.model.Viewport3DAxisLock
import com.example.model.Viewport3DCameraState
import com.example.model.Viewport3DGizmoMode
import com.example.model.Viewport3DViewPreset
import com.example.model.ViewportMode
import com.example.ui.theme.LocalGradenColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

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
            Text("Dimensions & Geometry", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            when (spec.primitive) {
                Primitive3DType.CUBE -> {
                    Text("Width (X): ${String.format(Locale.US, "%.2f", spec.sizeX)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444))
                    Slider(value = spec.sizeX, onValueChange = { onUpdateSpec(spec.copy(sizeX = it)) }, valueRange = 0.1f..6f, modifier = Modifier.testTag("obj3d_size_x"))
                    Text("Depth (Y): ${String.format(Locale.US, "%.2f", spec.sizeY)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E))
                    Slider(value = spec.sizeY, onValueChange = { onUpdateSpec(spec.copy(sizeY = it)) }, valueRange = 0.1f..6f, modifier = Modifier.testTag("obj3d_size_y"))
                    Text("Height (Z): ${String.format(Locale.US, "%.2f", spec.sizeZ)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6))
                    Slider(value = spec.sizeZ, onValueChange = { onUpdateSpec(spec.copy(sizeZ = it)) }, valueRange = 0.1f..6f, modifier = Modifier.testTag("obj3d_size_z"))
                }
                Primitive3DType.PLANE -> {
                    Text("Width (X): ${String.format(Locale.US, "%.2f", spec.sizeX)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444))
                    Slider(value = spec.sizeX, onValueChange = { onUpdateSpec(spec.copy(sizeX = it)) }, valueRange = 0.2f..12f, modifier = Modifier.testTag("obj3d_plane_w"))
                    Text("Depth (Y): ${String.format(Locale.US, "%.2f", spec.sizeY)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E))
                    Slider(value = spec.sizeY, onValueChange = { onUpdateSpec(spec.copy(sizeY = it)) }, valueRange = 0.2f..12f, modifier = Modifier.testTag("obj3d_plane_d"))
                }
                Primitive3DType.SPHERE -> {
                    Text("Radius: ${String.format(Locale.US, "%.2f", spec.radius)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radius, onValueChange = { onUpdateSpec(spec.copy(radius = it)) }, valueRange = 0.1f..4f, modifier = Modifier.testTag("obj3d_radius"))
                    Text("Radial Segments: ${spec.radialSegments}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radialSegments.toFloat(), onValueChange = { onUpdateSpec(spec.copy(radialSegments = it.toInt())) }, valueRange = 8f..48f)
                    Text("Rings: ${spec.heightSegments}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.heightSegments.toFloat(), onValueChange = { onUpdateSpec(spec.copy(heightSegments = it.toInt())) }, valueRange = 6f..32f)
                }
                Primitive3DType.CYLINDER, Primitive3DType.CONE, Primitive3DType.CAPSULE -> {
                    Text("Radius: ${String.format(Locale.US, "%.2f", spec.radius)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radius, onValueChange = { onUpdateSpec(spec.copy(radius = it)) }, valueRange = 0.1f..4f, modifier = Modifier.testTag("obj3d_radius"))
                    Text("Height (Z): ${String.format(Locale.US, "%.2f", spec.height)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6))
                    Slider(value = spec.height, onValueChange = { onUpdateSpec(spec.copy(height = it)) }, valueRange = 0.15f..6f, modifier = Modifier.testTag("obj3d_height"))
                    Text("Segments: ${spec.radialSegments}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radialSegments.toFloat(), onValueChange = { onUpdateSpec(spec.copy(radialSegments = it.toInt())) }, valueRange = 6f..48f)
                }
                Primitive3DType.TORUS -> {
                    Text("Major Radius: ${String.format(Locale.US, "%.2f", spec.radius)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radius, onValueChange = { onUpdateSpec(spec.copy(radius = it)) }, valueRange = 0.2f..4f, modifier = Modifier.testTag("obj3d_major_r"))
                    Text("Tube Radius: ${String.format(Locale.US, "%.2f", spec.innerRadius)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.innerRadius, onValueChange = { onUpdateSpec(spec.copy(innerRadius = it)) }, valueRange = 0.04f..1.5f, modifier = Modifier.testTag("obj3d_minor_r"))
                    Text("Ring Segments: ${spec.radialSegments} · Tube: ${spec.heightSegments}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radialSegments.toFloat(), onValueChange = { onUpdateSpec(spec.copy(radialSegments = it.toInt())) }, valueRange = 10f..48f)
                }
                Primitive3DType.PYRAMID -> {
                    Text("Base Size: ${String.format(Locale.US, "%.2f", spec.radius)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = spec.radius, onValueChange = { onUpdateSpec(spec.copy(radius = it)) }, valueRange = 0.15f..4f, modifier = Modifier.testTag("obj3d_base_size"))
                    Text("Height (Z): ${String.format(Locale.US, "%.2f", spec.height)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6))
                    Slider(value = spec.height, onValueChange = { onUpdateSpec(spec.copy(height = it)) }, valueRange = 0.2f..6f, modifier = Modifier.testTag("obj3d_height"))
                }
                Primitive3DType.IMPORTED -> Unit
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
            Text("Cast Shadows", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
            Switch(
                checked = spec.castShadows,
                onCheckedChange = { onUpdateSpec(spec.copy(castShadows = it)) }
            )
        }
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
            Object3DRole.entries.forEach { role ->
                FilterChip(
                    selected = spec.role == role,
                    onClick = { onUpdateSpec(spec.copy(role = role)) },
                    label = { Text(role.shortLabel) },
                    modifier = Modifier.testTag("obj3d_role_${role.name.lowercase()}")
                )
            }
        }
        if (spec.role == Object3DRole.WALL) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Invisible Holdout Wall (Hide behind)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                Switch(
                    checked = spec.wallHoldout,
                    onCheckedChange = { onUpdateSpec(spec.copy(wallHoldout = it)) },
                    modifier = Modifier.testTag("obj3d_wall_holdout_switch")
                )
            }
        }
        if (spec.role == Object3DRole.SHADOW_CATCHER) {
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
    playheadMs: Long = clip.startTimeMs,
    allClips: List<TimelineClip> = emptyList(),
    markers: List<TimelineMarker> = emptyList(),
    activeCameraKeyframes: List<ActiveCameraKeyframe> = emptyList(),
    onUpdateCamera: (Camera3DSpec) -> Unit,
    onToggleKeyframe: () -> Unit = {},
    onDeleteKeyframe: (Long) -> Unit = {},
    onPrevKeyframe: () -> Unit = {},
    onNextKeyframe: () -> Unit = {},
    onToggleActiveCameraKeyframe: (Long) -> Unit = {},
    onDeleteActiveCameraKeyframe: (String) -> Unit = {},
    onPrevActiveCameraSwitch: () -> Unit = {},
    onNextActiveCameraSwitch: () -> Unit = {},
    onJumpToCameraSwitchMs: (Long) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val rawSpec = clip.camera3D ?: Camera3DSpec()
    val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
    val spec = MarkerCameraMath.evaluateSpecAt(rawSpec, localMs)
    val hasKfHere = MarkerCameraMath.hasKeyframeNear(rawSpec, localMs)
    val kfCount = rawSpec.keyframes.size
    val resolvedLive = MarkerCameraMath.resolveAt(playheadMs, allClips.ifEmpty { listOf(clip) }, markers, activeCameraKeyframes)
    val isLiveNow = resolvedLive.activeClipId == clip.id
    val liveCamName = allClips.firstOrNull { it.id == resolvedLive.activeClipId }?.name ?: clip.name
    val switchSchedule = MarkerCameraMath.buildCameraSwitchSchedule(markers, activeCameraKeyframes)
    val hasActiveKfHere = activeCameraKeyframes.any {
        kotlin.math.abs(it.timeMs - playheadMs) <= 80L && it.cameraClipId == clip.id
    }
    var smoothSwitch by remember { mutableStateOf(false) }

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
                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = if (isLiveNow) Color(0xFFFBBF24) else colors.accent, modifier = Modifier.size(18.dp))
                Text("3D Camera · ${clip.name}", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            }
            // Camera optical & rotation keyframing bar
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrevKeyframe,
                    enabled = kfCount > 0,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("cam3d_prev_kf")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous camera keyframe", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                FilterChip(
                    selected = hasKfHere,
                    onClick = onToggleKeyframe,
                    label = { Text(if (kfCount > 0) "◆ $kfCount" else "◆ KF", fontSize = 11.sp) },
                    modifier = Modifier.testTag("cam3d_toggle_kf")
                )
                IconButton(
                    onClick = onNextKeyframe,
                    enabled = kfCount > 0,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("cam3d_next_kf")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next camera keyframe", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Scrollable Camera Keyframe Strip (tap to jump, × to delete)
        if (rawSpec.keyframes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                rawSpec.keyframes.forEach { kf ->
                    val isNear = kotlin.math.abs(kf.timeOffsetMs - localMs) <= 80L
                    val secText = String.format(Locale.US, "%.2fs", kf.timeOffsetMs / 1000f)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isNear) colors.accent.copy(alpha = 0.25f) else colors.panel)
                            .border(
                                width = 0.8.dp,
                                color = if (isNear) colors.accent else colors.borderSubtle,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .minimumInteractiveComponentSize()
                            .clickable { onJumpToCameraSwitchMs((clip.startTimeMs + kf.timeOffsetMs).coerceIn(clip.startTimeMs, clip.endTimeMs)) }
                            .padding(start = 8.dp, end = 2.dp)
                            .testTag("cam3d_kf_chip_${kf.timeOffsetMs}")
                    ) {
                        Text(
                            text = "◆ $secText",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isNear) FontWeight.Bold else FontWeight.Medium,
                            color = if (isNear) colors.accent else colors.textPrimary,
                            fontSize = 11.sp
                        )
                        IconButton(
                            onClick = { onDeleteKeyframe(kf.timeOffsetMs) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("cam3d_kf_delete_${kf.timeOffsetMs}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Delete camera keyframe at $secText",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // Active Camera Switching (Manual Keyframes + Marker Cuts) — determines what gets rendered & exported
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel)
                .border(0.6.dp, if (isLiveNow) Color(0xFFFBBF24).copy(alpha = 0.6f) else colors.borderSubtle, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isLiveNow) "EXPORT CAM: LIVE NOW" else "EXPORT CAM: $liveCamName",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isLiveNow) Color(0xFFFBBF24) else colors.textSecondary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPrevActiveCameraSwitch,
                        enabled = switchSchedule.isNotEmpty(),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("cam3d_prev_active_switch")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous camera switch", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onNextActiveCameraSwitch,
                        enabled = switchSchedule.isNotEmpty(),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("cam3d_next_active_switch")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next camera switch", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = hasActiveKfHere,
                    onClick = { onToggleActiveCameraKeyframe(if (smoothSwitch) 400L else 0L) },
                    label = { Text(if (hasActiveKfHere) "◆ Active Here" else "◆ Set Active Here", fontSize = 11.sp) },
                    modifier = Modifier.testTag("cam3d_set_active_kf")
                )
                FilterChip(
                    selected = smoothSwitch,
                    onClick = { smoothSwitch = !smoothSwitch },
                    label = { Text(if (smoothSwitch) "Smooth 400ms" else "Hard Cut", fontSize = 11.sp) },
                    modifier = Modifier.testTag("cam3d_switch_mode_chip")
                )
            }
            if (switchSchedule.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    switchSchedule.forEach { ev ->
                        val camLabel = allClips.firstOrNull { it.id == ev.cameraClipId }?.name ?: ev.label
                        val sec = String.format(Locale.US, "%.1fs", ev.timeMs / 1000f)
                        val prefix = if (ev.isManualKeyframe) "◆" else "⚑"
                        val isHere = kotlin.math.abs(ev.timeMs - playheadMs) <= 80L
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isHere) colors.accent.copy(alpha = 0.25f) else colors.card)
                                .clickable { onJumpToCameraSwitchMs(ev.timeMs) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$prefix $sec $camLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textPrimary,
                                fontSize = 10.sp
                            )
                            if (ev.isManualKeyframe && ev.sourceKeyframeId != null) {
                                IconButton(
                                    onClick = { onDeleteActiveCameraKeyframe(ev.sourceKeyframeId) }
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Delete active camera keyframe", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Aim mode switch: Auto Look-At vs Free Euler Rotation (Pitch / Yaw / Roll)
        val currentEye = MarkerCameraMath.cameraEyeForClip(clip, playheadMs)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (spec.autoLookAt) "Aim Mode: Auto Look-At Target" else "Aim Mode: Manual Rotation (Pitch/Yaw)",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textPrimary
            )
            Switch(
                checked = spec.autoLookAt,
                onCheckedChange = { enableAutoLookAt ->
                    if (!enableAutoLookAt) {
                        val (yaw, pitch) = MarkerCameraMath.aimToYawPitch(
                            currentEye,
                            com.example.engine.scene3d.Vec3(spec.targetX, spec.targetY, spec.targetZ)
                        )
                        onUpdateCamera(spec.copy(autoLookAt = false, yawDeg = yaw, pitchDeg = pitch))
                    } else {
                        val tgt = MarkerCameraMath.yawPitchToTarget(
                            currentEye,
                            spec.yawDeg,
                            spec.pitchDeg,
                            spec.focusDistance.coerceAtLeast(1.0f)
                        )
                        onUpdateCamera(
                            spec.copy(
                                autoLookAt = true,
                                targetX = tgt.x,
                                targetY = tgt.y,
                                targetZ = tgt.z
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("cam3d_auto_look_at_switch")
            )
        }

        if (!spec.autoLookAt) {
            Text("Camera Rotation (X/Y/Z)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text("Pitch (X Tilt): ${spec.pitchDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444))
            Slider(
                value = spec.pitchDeg,
                onValueChange = { onUpdateCamera(spec.copy(pitchDeg = it, autoLookAt = false)) },
                valueRange = -85f..85f,
                modifier = Modifier.testTag("cam3d_pitch_slider")
            )
            Text("Yaw (Z Pan): ${spec.yawDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6))
            Slider(
                value = spec.yawDeg,
                onValueChange = { onUpdateCamera(spec.copy(yawDeg = it, autoLookAt = false)) },
                valueRange = -180f..180f,
                modifier = Modifier.testTag("cam3d_yaw_slider")
            )
        } else {
            Text("Look-At Target (X: L/R · Y: Depth · Z: Up/Down)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text("Target X: ${String.format(Locale.US, "%+.2f", spec.targetX)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444))
            Slider(value = spec.targetX, onValueChange = { onUpdateCamera(spec.copy(targetX = it)) }, valueRange = -5f..5f)
            Text("Target Y (Depth): ${String.format(Locale.US, "%+.2f", spec.targetY)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E))
            Slider(value = spec.targetY, onValueChange = { onUpdateCamera(spec.copy(targetY = it)) }, valueRange = -5f..5f)
            Text("Target Z (Up): ${String.format(Locale.US, "%+.2f", spec.targetZ)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6))
            Slider(value = spec.targetZ, onValueChange = { onUpdateCamera(spec.copy(targetZ = it)) }, valueRange = -5f..5f)
            OutlinedButton(
                onClick = {
                    val (yaw, pitch) = MarkerCameraMath.aimToYawPitch(
                        currentEye,
                        com.example.engine.scene3d.Vec3(spec.targetX, spec.targetY, spec.targetZ)
                    )
                    onUpdateCamera(spec.copy(autoLookAt = false, yawDeg = yaw, pitchDeg = pitch))
                },
                modifier = Modifier.testTag("cam3d_switch_manual_rot_btn")
            ) {
                Text("Unlock Pitch / Yaw Rotation")
            }
        }
        Text("Roll (Y Dutch Angle): ${spec.rollDeg.toInt()}°", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E))
        Slider(value = spec.rollDeg, onValueChange = { onUpdateCamera(spec.copy(rollDeg = it)) }, valueRange = -60f..60f, modifier = Modifier.testTag("cam3d_roll_slider"))

        Text("FOV: ${spec.fovDeg.toInt()}° · Focal: ${spec.focalLengthMm.toInt()}mm", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(
            value = spec.fovDeg,
            onValueChange = { fov ->
                val focal = MarkerCameraMath.fovYDegToFocalLengthMm(fov, spec.sensorHeightMm)
                onUpdateCamera(spec.copy(fovDeg = fov, focalLengthMm = focal))
            },
            valueRange = 12f..115f,
            modifier = Modifier.testTag("cam3d_fov_slider")
        )
        Text("Focal Length: ${spec.focalLengthMm.toInt()} mm (zooms optics & DoF)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        Slider(
            value = spec.focalLengthMm.coerceIn(14f, 200f),
            onValueChange = { focal ->
                val nextFov = MarkerCameraMath.focalLengthToFovYDeg(focal, spec.sensorHeightMm)
                onUpdateCamera(spec.copy(focalLengthMm = focal, fovDeg = nextFov))
            },
            valueRange = 14f..200f,
            modifier = Modifier.testTag("cam3d_focal_slider")
        )
        // Sensor presets
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                Triple("Full Frame", 36f, 24f),
                Triple("Super 35", 24.9f, 18.7f),
                Triple("MFT", 17.3f, 13f),
                Triple("Phone", 7.6f, 5.7f)
            ).forEach { (label, sw, sh) ->
                val selected = kotlin.math.abs(spec.sensorWidthMm - sw) < 0.5f
                FilterChip(
                    selected = selected,
                    onClick = {
                        val nextFov = MarkerCameraMath.focalLengthToFovYDeg(spec.focalLengthMm, sh)
                        onUpdateCamera(spec.copy(sensorWidthMm = sw, sensorHeightMm = sh, fovDeg = nextFov))
                    },
                    label = { Text(label) }
                )
            }
        }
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
        if (!spec.dofEnabled) {
            Text(
                "Enable Depth of Field above to preview Aperture & Focus blur.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
        }
        Text("Aperture: f/${String.format(Locale.US, "%.1f", spec.apertureFStop)}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(
            value = spec.apertureFStop,
            onValueChange = { onUpdateCamera(spec.copy(apertureFStop = it, dofEnabled = if (it < 16f) true else spec.dofEnabled)) },
            valueRange = 1.2f..22f,
            modifier = Modifier.testTag("cam3d_aperture_slider")
        )
        Text("Focus Distance: ${String.format(Locale.US, "%.1fm", spec.focusDistance)}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(
            value = spec.focusDistance,
            onValueChange = { onUpdateCamera(spec.copy(focusDistance = it, dofEnabled = true)) },
            valueRange = 0.5f..30f,
            modifier = Modifier.testTag("cam3d_focus_slider")
        )
        Text("Exposure EV: ${String.format(Locale.US, "%+.1f", spec.exposureEv)} EV", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.exposureEv, onValueChange = { onUpdateCamera(spec.copy(exposureEv = it)) }, valueRange = -3f..3f)
        Text("Vignette: ${(spec.vignetteStrength * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Slider(value = spec.vignetteStrength, onValueChange = { onUpdateCamera(spec.copy(vignetteStrength = it)) }, valueRange = 0f..1f)
        Text("Lens Shift X: ${String.format(Locale.US, "%+.2f", spec.lensShiftX)} · Y: ${String.format(Locale.US, "%+.2f", spec.lensShiftY)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        Slider(value = spec.lensShiftX, onValueChange = { onUpdateCamera(spec.copy(lensShiftX = it)) }, valueRange = -0.4f..0.4f)
        Slider(value = spec.lensShiftY, onValueChange = { onUpdateCamera(spec.copy(lensShiftY = it)) }, valueRange = -0.4f..0.4f)
    }
}

@Composable
fun MotionPathInspectorPane(
    clip: TimelineClip,
    viewportMode: ViewportMode,
    onUpdatePath: (MotionPathSpec) -> Unit,
    onAddPoint: () -> Unit,
    onRemovePoint: (String) -> Unit,
    onClearPath: () -> Unit,
    onApplyTemplate: (MotionPathTemplateConfig) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val spec = clip.motionPath ?: MotionPathSpec(enabled = false)
    val is3D = viewportMode == ViewportMode.MODE_3D || clip.type == MediaType.CAMERA_3D || clip.type == MediaType.OBJECT_3D

    var tmplType by remember { mutableStateOf(MotionPathTemplateType.CIRCLE) }
    var tmplPlane by remember { mutableStateOf(MotionPathPlane.XY) }
    var tmplRadiusX by remember { mutableFloatStateOf(0.55f) }
    var tmplRadiusY by remember { mutableFloatStateOf(0.55f) }
    var tmplHeightZ by remember { mutableFloatStateOf(0.0f) }
    var tmplTurns by remember { mutableFloatStateOf(1.5f) }
    var tmplPoints by remember { mutableIntStateOf(8) }
    var tmplSweep by remember { mutableFloatStateOf(180f) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Route, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    Text("Path Animation (${spec.points.size} pts)", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                }
                Switch(
                    checked = spec.enabled,
                    onCheckedChange = { onUpdatePath(spec.copy(enabled = it)) },
                    modifier = Modifier.testTag("path_enabled_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                if (is3D) {
                    FilterChip(
                        selected = spec.space3D,
                        onClick = { onUpdatePath(spec.copy(space3D = !spec.space3D)) },
                        label = { Text("3D Z-Up") }
                    )
                }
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

            // Parametric Path Templates
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.panel)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Path Templates", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MotionPathTemplateType.entries.forEach { t ->
                        FilterChip(
                            selected = tmplType == t,
                            onClick = { tmplType = t },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("path_tmpl_${t.name.lowercase()}")
                        )
                    }
                }
                if (is3D) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MotionPathPlane.entries.forEach { pl ->
                            FilterChip(
                                selected = tmplPlane == pl,
                                onClick = { tmplPlane = pl },
                                label = { Text(pl.label) }
                            )
                        }
                    }
                }
                Text(
                    if (tmplType == MotionPathTemplateType.CIRCLE) "Radius: ${String.format(Locale.US, "%.2f", tmplRadiusX)}"
                    else "Radius X: ${String.format(Locale.US, "%.2f", tmplRadiusX)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Slider(value = tmplRadiusX, onValueChange = { tmplRadiusX = it; if (tmplType == MotionPathTemplateType.CIRCLE) tmplRadiusY = it }, valueRange = 0.1f..1.6f)
                if (tmplType != MotionPathTemplateType.CIRCLE && tmplType != MotionPathTemplateType.LINE) {
                    Text("Radius Y: ${String.format(Locale.US, "%.2f", tmplRadiusY)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = tmplRadiusY, onValueChange = { tmplRadiusY = it }, valueRange = 0.1f..1.6f)
                }
                if (tmplType == MotionPathTemplateType.SPIRAL) {
                    Text("Turns: ${String.format(Locale.US, "%.1f", tmplTurns)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = tmplTurns, onValueChange = { tmplTurns = it }, valueRange = 0.5f..4.0f)
                }
                if (tmplType == MotionPathTemplateType.ARC) {
                    Text("Sweep Angle: ${tmplSweep.toInt()}°", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(value = tmplSweep, onValueChange = { tmplSweep = it }, valueRange = 30f..340f)
                }
                if (is3D) {
                    Text("Z Elevation / Rise: ${String.format(Locale.US, "%+.2f", tmplHeightZ)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF60A5FA))
                    Slider(value = tmplHeightZ, onValueChange = { tmplHeightZ = it }, valueRange = -1.2f..1.2f)
                }
                Text("Points: $tmplPoints", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                Slider(value = tmplPoints.toFloat(), onValueChange = { tmplPoints = it.toInt() }, valueRange = 3f..24f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onApplyTemplate(
                                MotionPathTemplateConfig(
                                    type = tmplType,
                                    plane = tmplPlane,
                                    radiusX = tmplRadiusX,
                                    radiusY = tmplRadiusY,
                                    heightZ = tmplHeightZ,
                                    turns = tmplTurns,
                                    pointCount = tmplPoints,
                                    sweepDeg = tmplSweep,
                                    centerY = if (clip.type == MediaType.CAMERA_3D && tmplPlane == MotionPathPlane.XY) 1.0f else 0f
                                )
                            )
                        },
                        modifier = Modifier.testTag("path_apply_template_btn")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Apply ${tmplType.label}")
                    }
                    if (spec.points.isNotEmpty()) {
                        OutlinedButton(onClick = onClearPath, modifier = Modifier.testTag("path_clear_btn")) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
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
                    Slider(value = pt.x, onValueChange = { updatePt(pt.copy(x = it)) }, valueRange = -2.0f..2.0f)
                    Slider(value = pt.y, onValueChange = { updatePt(pt.copy(y = it)) }, valueRange = -2.0f..2.0f)
                    if (is3D) {
                        Text("Z (Up/Down): ${String.format(Locale.US, "%+.2f", pt.z)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF60A5FA))
                        Slider(value = pt.z, onValueChange = { updatePt(pt.copy(z = it)) }, valueRange = -2.0f..2.0f)
                    }
                }
            }
        }

        // Floating Add Point button anchored bottom-right so users never scroll up
        FloatingActionButton(
            onClick = onAddPoint,
            containerColor = colors.accent,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .testTag("path_add_point_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add path point")
        }
    }
}

/**
 * Interactive Blender-style Z-up 3D viewport overlay driven by the shared [Viewport3DCameraState]:
 * - Orbit / Pan / Zoom rotates the ENTIRE rendered 3D world (objects, walls, planes, splats).
 * - Replaces flat 2D gizmo with a projected 3D X/Y/Z Transform Gizmo (Grab / Rotate / Scale + X/Y/Z lock).
 * - Clickable top-right Blender orientation triad (Front / Right / Top / Cam / Iso).
 * - Tap hit-testing selects any object/clip in 3D space and switches timeline to its controls.
 */
@Composable
fun Viewport3DOverlay(
    viewportMode: ViewportMode,
    clips: List<TimelineClip>,
    selectedClip: TimelineClip?,
    markers: List<TimelineMarker>,
    activeCameraKeyframes: List<ActiveCameraKeyframe> = emptyList(),
    splatClouds: List<GaussianSplatCloudSpec>,
    playheadMs: Long,
    viewportCamera: Viewport3DCameraState = Viewport3DCameraState(),
    onOrbit: (Float, Float) -> Unit = { _, _ -> },
    onPan: (Float, Float) -> Unit = { _, _ -> },
    onDolly: (Float) -> Unit = {},
    onSnapView: (Viewport3DViewPreset) -> Unit = {},
    onToggleFreeLook: () -> Unit = {},
    onSetGizmoMode: (Viewport3DGizmoMode) -> Unit = {},
    onSetAxisLock: (Viewport3DAxisLock) -> Unit = {},
    onObjectDelta: (Float, Float) -> Unit = { _, _ -> },
    onSelectObject: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val is3D = viewportMode == ViewportMode.MODE_3D
    val hasPath = selectedClip?.motionPath?.let { it.enabled && it.points.size >= 2 } == true
    if (!is3D && !hasPath) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (is3D) {
                    Modifier
                        .pointerInput(viewportCamera.gizmoMode, viewportCamera.axisLock, selectedClip?.id) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                when (viewportCamera.gizmoMode) {
                                    Viewport3DGizmoMode.ORBIT,
                                    Viewport3DGizmoMode.FLY -> onOrbit(drag.x, drag.y)
                                    Viewport3DGizmoMode.PAN -> onPan(drag.x, drag.y)
                                    Viewport3DGizmoMode.GRAB,
                                    Viewport3DGizmoMode.ROTATE,
                                    Viewport3DGizmoMode.SCALE -> onObjectDelta(drag.x, drag.y)
                                }
                            }
                        }
                        .pointerInput(clips, playheadMs, viewportCamera) {
                            detectTapGestures { tap ->
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val baseCam = MarkerCameraMath.resolveAt(playheadMs, clips, markers, activeCameraKeyframes)
                                val cam = MarkerCameraMath.resolveViewportCamera(baseCam, viewportCamera)
                                val vp = cam.vpMatrix(w / h.coerceAtLeast(1f))
                                var bestId: String? = null
                                var bestDist = 72f
                                clips.filter {
                                    it.type != MediaType.AUDIO &&
                                        playheadMs >= it.startTimeMs &&
                                        playheadMs < it.endTimeMs
                                }.forEach { clip ->
                                    val tf = TransformMath.evaluateAt(clip, playheadMs)
                                    val worldPos = if (clip.type == MediaType.CAMERA_3D) {
                                        Vec3(tf.offsetX * 5f, tf.depthY * 5f - 5f, tf.posZ * 5f - tf.offsetY * 3f)
                                    } else {
                                        Vec3(tf.offsetX * 2.4f, tf.depthY * 2.4f, tf.posZ * 2.4f - tf.offsetY * 1.4f)
                                    }
                                    val p = vp.projectToScreen(worldPos, w, h)
                                    if (p.visible) {
                                        val d = hypot(p.sx - tap.x, p.sy - tap.y)
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestId = clip.id
                                        }
                                    }
                                }
                                if (bestId != null) onSelectObject(bestId!!)
                            }
                        }
                } else Modifier
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val baseCam = MarkerCameraMath.resolveAt(playheadMs, clips, markers, activeCameraKeyframes)
            val cam = MarkerCameraMath.resolveViewportCamera(baseCam, viewportCamera)
            val vp = cam.vpMatrix(w / h.coerceAtLeast(1f))

            if (is3D) {
                // X-Y ground grid at Z = 0
                val gridColor = Color.White.copy(alpha = 0.14f)
                for (g in -5..5) {
                    val f = g * 0.8f
                    val a = vp.projectToScreen(Vec3(f, -4.0f, 0f), w, h)
                    val b = vp.projectToScreen(Vec3(f, 4.0f, 0f), w, h)
                    if (a.visible && b.visible) drawLine(gridColor, Offset(a.sx, a.sy), Offset(b.sx, b.sy), strokeWidth = if (g == 0) 1.6f else 0.9f)
                    val c = vp.projectToScreen(Vec3(-4.0f, f, 0f), w, h)
                    val d = vp.projectToScreen(Vec3(4.0f, f, 0f), w, h)
                    if (c.visible && d.visible) drawLine(gridColor, Offset(c.sx, c.sy), Offset(d.sx, d.sy), strokeWidth = if (g == 0) 1.6f else 0.9f)
                }

                // World Z-up axis lines: X (Red L/R), Y (Green Depth), Z (Blue Up/Down)
                val o = vp.projectToScreen(Vec3.Zero, w, h)
                val ax = vp.projectToScreen(Vec3(1.8f, 0f, 0f), w, h)
                val ay = vp.projectToScreen(Vec3(0f, 1.8f, 0f), w, h)
                val az = vp.projectToScreen(Vec3(0f, 0f, 1.8f), w, h)
                if (o.visible && ax.visible) drawLine(Color(0xFFEF4444).copy(alpha = 0.7f), Offset(o.sx, o.sy), Offset(ax.sx, ax.sy), strokeWidth = 2.5f, cap = StrokeCap.Round)
                if (o.visible && ay.visible) drawLine(Color(0xFF22C55E).copy(alpha = 0.7f), Offset(o.sx, o.sy), Offset(ay.sx, ay.sy), strokeWidth = 2.5f, cap = StrokeCap.Round)
                if (o.visible && az.visible) drawLine(Color(0xFF3B82F6).copy(alpha = 0.7f), Offset(o.sx, o.sy), Offset(az.sx, az.sy), strokeWidth = 2.5f, cap = StrokeCap.Round)

                // Draw Blender-style 3D Transform Gizmo centered on the selected clip/object
                if (selectedClip != null && selectedClip.type != MediaType.AUDIO) {
                    val tf = TransformMath.evaluateAt(selectedClip, playheadMs)
                    val centerW = if (selectedClip.type == MediaType.CAMERA_3D) {
                        Vec3(tf.offsetX * 5f, tf.depthY * 5f - 5f, tf.posZ * 5f - tf.offsetY * 3f)
                    } else {
                        Vec3(tf.offsetX * 2.4f, tf.depthY * 2.4f, tf.posZ * 2.4f - tf.offsetY * 1.4f)
                    }
                    val gizmoLen = 0.95f
                    val gc = vp.projectToScreen(centerW, w, h)
                    val gx = vp.projectToScreen(centerW + Vec3(gizmoLen, 0f, 0f), w, h)
                    val gy = vp.projectToScreen(centerW + Vec3(0f, gizmoLen, 0f), w, h)
                    val gz = vp.projectToScreen(centerW + Vec3(0f, 0f, gizmoLen), w, h)
                    if (gc.visible) {
                        val lock = viewportCamera.axisLock
                        val isRot = viewportCamera.gizmoMode == Viewport3DGizmoMode.ROTATE
                        val isScale = viewportCamera.gizmoMode == Viewport3DGizmoMode.SCALE
                        fun drawAxisHandle(endP: Mat4.Projected, col: Color, axis: Viewport3DAxisLock) {
                            if (!endP.visible) return
                            val alpha = if (lock == Viewport3DAxisLock.NONE || lock == axis) 1f else 0.35f
                            val strokeW = if (lock == axis) 5.5f else 3.5f
                            drawLine(col.copy(alpha = alpha), Offset(gc.sx, gc.sy), Offset(endP.sx, endP.sy), strokeWidth = strokeW, cap = StrokeCap.Round)
                            if (isScale) {
                                drawRect(col.copy(alpha = alpha), topLeft = Offset(endP.sx - 6f, endP.sy - 6f), size = androidx.compose.ui.geometry.Size(12f, 12f))
                            } else {
                                drawCircle(col.copy(alpha = alpha), radius = if (lock == axis) 8f else 6f, center = Offset(endP.sx, endP.sy))
                            }
                        }
                        if (isRot) {
                            drawCircle(Color(0xFFFBBF24).copy(alpha = 0.55f), radius = 44f, center = Offset(gc.sx, gc.sy), style = Stroke(width = 2.5f))
                        }
                        drawAxisHandle(gx, Color(0xFFEF4444), Viewport3DAxisLock.X)
                        drawAxisHandle(gy, Color(0xFF22C55E), Viewport3DAxisLock.Y)
                        drawAxisHandle(gz, Color(0xFF3B82F6), Viewport3DAxisLock.Z)
                        drawCircle(Color.White, radius = 5f, center = Offset(gc.sx, gc.sy))
                    }
                }

                // Draw Blender-style wireframe camera frustums when orbiting freely in 3D world
                if (viewportCamera.useFreeOrbit) {
                    val activeId = MarkerCameraMath.resolveAt(playheadMs, clips, markers, activeCameraKeyframes).activeClipId
                    clips.filter { it.type == MediaType.CAMERA_3D }.forEach { camClip ->
                        val eye = MarkerCameraMath.cameraEyeForClip(camClip, playheadMs)
                        val spec = camClip.camera3D ?: Camera3DSpec()
                        val localMs = (playheadMs - camClip.startTimeMs).coerceIn(0L, camClip.durationMs)
                        val evalSpec = MarkerCameraMath.evaluateSpecAt(spec, localMs)
                        val tgt = if (evalSpec.autoLookAt) {
                            Vec3(evalSpec.targetX, evalSpec.targetY, evalSpec.targetZ)
                        } else {
                            MarkerCameraMath.yawPitchToTarget(eye, evalSpec.yawDeg, evalSpec.pitchDeg, evalSpec.focusDistance.coerceAtLeast(1.5f))
                        }
                        val fwd = (tgt - eye).normalized()
                        val safeFwd = if (fwd.lengthSq() < 1e-5f) Vec3(0f, 1f, 0f) else fwd
                        val worldUp = if (kotlin.math.abs(safeFwd.z) > 0.96f) Vec3(0f, 1f, 0f) else Vec3(0f, 0f, 1f)
                        val rightBase = safeFwd.cross(worldUp).normalized()
                        val upBase = rightBase.cross(safeFwd).normalized()
                        val rollRad = evalSpec.rollDeg * kotlin.math.PI.toFloat() / 180f
                        val cr = kotlin.math.cos(rollRad)
                        val sr = kotlin.math.sin(rollRad)
                        val right = rightBase * cr + upBase * sr
                        val up = upBase * cr - rightBase * sr

                        val frustumLen = 0.65f
                        val halfH = (frustumLen * kotlin.math.tan((evalSpec.fovDeg.coerceIn(12f, 115f) * 0.5f) * kotlin.math.PI.toFloat() / 180f)).coerceIn(0.14f, 0.72f)
                        val aspect = (evalSpec.sensorWidthMm / evalSpec.sensorHeightMm.coerceAtLeast(1f)).coerceIn(0.75f, 2.2f)
                        val halfW = halfH * aspect
                        val center = eye + safeFwd * frustumLen
                        val tl = center - right * halfW + up * halfH
                        val tr = center + right * halfW + up * halfH
                        val br = center + right * halfW - up * halfH
                        val bl = center - right * halfW - up * halfH
                        // Blender up-indicator triangle perched above the top lens edge
                        val triL = center - right * (halfW * 0.45f) + up * (halfH * 1.12f)
                        val triR = center + right * (halfW * 0.45f) + up * (halfH * 1.12f)
                        val triTop = center + up * (halfH * 1.55f)

                        val isSelectedCam = selectedClip?.id == camClip.id
                        val isActiveCam = camClip.id == activeId
                        val wireColor = when {
                            isSelectedCam -> Color(0xFFFF9100)
                            isActiveCam -> Color(0xFFFBBF24)
                            else -> Color(0xFF94A3B8).copy(alpha = 0.85f)
                        }
                        val wireW = if (isSelectedCam || isActiveCam) 2.6f else 1.8f
                        val cp = vp.projectToScreen(eye, w, h)
                        val pTl = vp.projectToScreen(tl, w, h)
                        val pTr = vp.projectToScreen(tr, w, h)
                        val pBr = vp.projectToScreen(br, w, h)
                        val pBl = vp.projectToScreen(bl, w, h)
                        val pTriL = vp.projectToScreen(triL, w, h)
                        val pTriR = vp.projectToScreen(triR, w, h)
                        val pTriTop = vp.projectToScreen(triTop, w, h)
                        val tp = vp.projectToScreen(tgt, w, h)

                        fun drawSeg(a: Mat4.Projected, b: Mat4.Projected, col: Color = wireColor, sw: Float = wireW) {
                            if (a.visible && b.visible) drawLine(col, Offset(a.sx, a.sy), Offset(b.sx, b.sy), strokeWidth = sw, cap = StrokeCap.Round)
                        }
                        // Pyramid rays
                        drawSeg(cp, pTl)
                        drawSeg(cp, pTr)
                        drawSeg(cp, pBr)
                        drawSeg(cp, pBl)
                        // Lens frame
                        drawSeg(pTl, pTr)
                        drawSeg(pTr, pBr)
                        drawSeg(pBr, pBl)
                        drawSeg(pBl, pTl)
                        // Top orientation triangle (solid fill when active)
                        if (pTriL.visible && pTriR.visible && pTriTop.visible) {
                            val tri = Path().apply {
                                moveTo(pTriL.sx, pTriL.sy)
                                lineTo(pTriR.sx, pTriR.sy)
                                lineTo(pTriTop.sx, pTriTop.sy)
                                close()
                            }
                            if (isActiveCam) {
                                drawPath(tri, color = wireColor.copy(alpha = 0.85f))
                            } else {
                                drawPath(tri, color = wireColor, style = Stroke(width = wireW))
                            }
                        }
                        // Subtle aim line to look-at target
                        if (evalSpec.autoLookAt && cp.visible && tp.visible) {
                            drawLine(wireColor.copy(alpha = 0.35f), Offset(cp.sx, cp.sy), Offset(tp.sx, tp.sy), strokeWidth = 1.4f)
                        }
                        if (cp.visible) {
                            drawCircle(wireColor, radius = 4.5f, center = Offset(cp.sx, cp.sy))
                        }
                    }
                }
            }

            // Motion path spline overlay (3D projected when in 3D mode / space3D, otherwise 2D screen space)
            if (hasPath && selectedClip != null) {
                val mp = selectedClip.motionPath!!
                val samples = MotionPathMath.samplePolyline(mp, 16)
                if (samples.size >= 2) {
                    val use3DProj = is3D && mp.space3D
                    val path = Path()
                    var started = false
                    samples.forEach { v ->
                        val ptScreen = if (use3DProj) {
                            val wp = if (selectedClip.type == MediaType.CAMERA_3D) {
                                Vec3(v.x * 5f, v.y * 5f - 5f, v.z * 5f)
                            } else {
                                Vec3(v.x * 2.4f, v.y * 2.4f, v.z * 2.4f)
                            }
                            val p = vp.projectToScreen(wp, w, h)
                            if (p.visible) Offset(p.sx, p.sy) else null
                        } else {
                            Offset((0.5f + v.x * 0.5f) * w, (0.5f + v.y * 0.5f) * h)
                        }
                        if (ptScreen != null) {
                            if (!started) { path.moveTo(ptScreen.x, ptScreen.y); started = true }
                            else path.lineTo(ptScreen.x, ptScreen.y)
                        }
                    }
                    if (started) {
                        drawPath(path, color = Color(0xFF22D3EE), style = Stroke(width = 3f, cap = StrokeCap.Round))
                    }
                    mp.points.forEach { pt ->
                        val pScreen = if (use3DProj) {
                            val wp = if (selectedClip.type == MediaType.CAMERA_3D) {
                                Vec3(pt.x * 5f, pt.y * 5f - 5f, pt.z * 5f)
                            } else {
                                Vec3(pt.x * 2.4f, pt.y * 2.4f, pt.z * 2.4f)
                            }
                            val p = vp.projectToScreen(wp, w, h)
                            if (p.visible) Offset(p.sx, p.sy) else null
                        } else {
                            Offset((0.5f + pt.x * 0.5f) * w, (0.5f + pt.y * 0.5f) * h)
                        }
                        if (pScreen != null) {
                            drawCircle(Color(0xFF22D3EE), radius = 7f, center = pScreen)
                            drawCircle(Color.White, radius = 3f, center = pScreen)
                        }
                    }
                }
            }
        }

        if (is3D) {
            // Top-left: CAM / FREE toggle + Axis legend
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeCamResolved = MarkerCameraMath.resolveAt(playheadMs, clips, markers, activeCameraKeyframes)
                val activeCamLabel = clips.firstOrNull { it.id == activeCamResolved.activeClipId }?.name ?: "Default"
                Text(
                    text = if (viewportCamera.useFreeOrbit) "FREE 3D · Exp: $activeCamLabel" else "CAM: $activeCamLabel",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (viewportCamera.useFreeOrbit) Color(0xFF22D3EE) else Color(0xFFFBBF24),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onToggleFreeLook() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("vp3d_toggle_freelook")
                )
                Text("X", style = MaterialTheme.typography.labelSmall, color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                Text("Y", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)
                Text("Z", style = MaterialTheme.typography.labelSmall, color = Color(0xFF3B82F6), fontWeight = FontWeight.Bold)
            }

            // Top-right: Clickable Blender-style View Snap Triad
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    Viewport3DViewPreset.FRONT to Color(0xFF22C55E),
                    Viewport3DViewPreset.RIGHT to Color(0xFFEF4444),
                    Viewport3DViewPreset.TOP to Color(0xFF3B82F6),
                    Viewport3DViewPreset.ISO to Color.White,
                    Viewport3DViewPreset.CAMERA to Color(0xFFFBBF24)
                ).forEach { (preset, tint) ->
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSnapView(preset) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("vp3d_snap_${preset.name.lowercase()}")
                    )
                }
            }

            // Left compact Blender tool rail (Orbit, Pan, G, R, S + Axis lock X/Y/Z)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Viewport3DGizmoMode.entries.forEach { mode ->
                    val selected = viewportCamera.gizmoMode == mode
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Color(0xFF3B82F6) else Color.Transparent)
                            .clickable { onSetGizmoMode(mode) }
                            .testTag("vp3d_mode_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        when (mode) {
                            Viewport3DGizmoMode.ORBIT -> Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Orbit 3D world", tint = Color.White, modifier = Modifier.size(16.dp))
                            Viewport3DGizmoMode.FLY -> Icon(Icons.Rounded.Explore, contentDescription = "Fly camera look in-place", tint = Color.White, modifier = Modifier.size(16.dp))
                            Viewport3DGizmoMode.PAN -> Icon(Icons.Rounded.PanTool, contentDescription = "Pan 3D view", tint = Color.White, modifier = Modifier.size(16.dp))
                            Viewport3DGizmoMode.GRAB -> Text("G", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Viewport3DGizmoMode.ROTATE -> Text("R", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Viewport3DGizmoMode.SCALE -> Text("S", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
                if (
                    viewportCamera.gizmoMode == Viewport3DGizmoMode.GRAB ||
                    viewportCamera.gizmoMode == Viewport3DGizmoMode.ROTATE ||
                    viewportCamera.gizmoMode == Viewport3DGizmoMode.SCALE
                ) {
                    Spacer(Modifier.height(2.dp))
                    listOf(
                        Viewport3DAxisLock.X to Color(0xFFEF4444),
                        Viewport3DAxisLock.Y to Color(0xFF22C55E),
                        Viewport3DAxisLock.Z to Color(0xFF3B82F6)
                    ).forEach { (axis, tint) ->
                        val locked = viewportCamera.axisLock == axis
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (locked) tint else Color.Black.copy(alpha = 0.5f))
                                .border(1.dp, tint, CircleShape)
                                .clickable { onSetAxisLock(axis) }
                                .testTag("vp3d_axis_${axis.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(axis.shortLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                    }
                }
            }

            // Bottom-right Zoom/Dolly buttons
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.62f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onDolly(1.22f) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("vp3d_zoom_in")
                ) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Dolly in", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { onDolly(0.82f) },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("vp3d_zoom_out")
                ) {
                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Dolly out", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
