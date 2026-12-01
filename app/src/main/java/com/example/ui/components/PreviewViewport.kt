package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.engine.GizmoHitZone
import com.example.engine.TransformMath
import com.example.model.ClipTransform
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

private enum class GizmoDragMode {
    NONE, MOVE, SCALE, ROTATE
}

@Composable
fun PreviewViewport(
    bitmap: Bitmap?,
    projectWidth: Int,
    projectHeight: Int,
    playheadMs: Long,
    selectedClips: List<TimelineClip>,
    hasAnyClips: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onHitTestTap: (tapX: Float, tapY: Float, canvasW: Float, canvasH: Float) -> Unit,
    onApplyGroupTransformDelta: (deltaX: Float, deltaY: Float, scaleMultiplier: Float, deltaRotationDeg: Float) -> Unit,
    onImportMediaClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var innerOrigin by remember { mutableStateOf(Offset.Zero) }
    val projectAspect = (projectWidth.coerceAtLeast(1).toFloat() / projectHeight.coerceAtLeast(1).toFloat())
        .coerceIn(0.4f, 2.6f)

    val activeSelectedClips = remember(selectedClips, playheadMs) {
        selectedClips.filter {
            it.type != MediaType.AUDIO &&
                playheadMs >= it.startTimeMs &&
                playheadMs < it.endTimeMs
        }
    }
    val primaryClip = activeSelectedClips.firstOrNull()
    val evaluatedPrimary = remember(primaryClip, playheadMs) {
        if (primaryClip != null) TransformMath.evaluateAt(primaryClip, playheadMs) else ClipTransform()
    }

    // Live references prevent pointerInput from restarting or capturing stale pre-drag transforms
    val liveActiveSelected by rememberUpdatedState(activeSelectedClips)
    val livePlayheadMs by rememberUpdatedState(playheadMs)
    val liveCanvasSize by rememberUpdatedState(canvasSize)
    val liveInnerOrigin by rememberUpdatedState(innerOrigin)
    val liveHasAnyClips by rememberUpdatedState(hasAnyClips)
    val liveOnHitTestTap by rememberUpdatedState(onHitTestTap)
    val liveOnApplyDelta by rememberUpdatedState(onApplyGroupTransformDelta)
    val handleRadiusPx = with(density) { 28.dp.toPx() }
    val rotHandleDistPx = with(density) { 28.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .clipToBounds()
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (!liveHasAnyClips) return@awaitEachGesture
                    val downPos = down.position
                    val originAtDown = liveInnerOrigin
                    var dragStarted = false
                    var dragMode = GizmoDragMode.NONE
                    var prevDistFromCenter = 1f
                    var prevAngleDeg = 0f
                    var centerPx = Offset.Zero

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }
                        val w = liveCanvasSize.width.coerceAtLeast(1).toFloat()
                        val h = liveCanvasSize.height.coerceAtLeast(1).toFloat()
                        val origin = liveInnerOrigin
                        val active = liveActiveSelected

                        if (pressedChanges.isEmpty()) {
                            if (!dragStarted) {
                                val canvasTap = downPos - originAtDown
                                val gizmoHit = TransformMath.hitTestGizmo(
                                    activeSelectedClips = active,
                                    playheadMs = livePlayheadMs,
                                    tapX = canvasTap.x,
                                    tapY = canvasTap.y,
                                    canvasWidth = w,
                                    canvasHeight = h,
                                    handleRadiusPx = handleRadiusPx,
                                    rotHandleDistancePx = rotHandleDistPx
                                )
                                // Tapping directly on an active gizmo corner/rotation handle preserves current selection
                                if (gizmoHit.zone != GizmoHitZone.SCALE_HANDLE &&
                                    gizmoHit.zone != GizmoHitZone.ROTATE_HANDLE
                                ) {
                                    liveOnHitTestTap(canvasTap.x, canvasTap.y, w, h)
                                }
                            }
                            break
                        }

                        if (pressedChanges.size >= 2 && active.isNotEmpty()) {
                            dragStarted = true
                            val zoom = event.calculateZoom()
                            val rot = event.calculateRotation()
                            val pan = event.calculatePan()
                            if (abs(zoom - 1f) > 0.002f || abs(rot) > 0.05f || pan != Offset.Zero) {
                                liveOnApplyDelta(
                                    pan.x / w,
                                    pan.y / h,
                                    zoom,
                                    rot
                                )
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressedChanges.size == 1) {
                            val change = pressedChanges.first()
                            val totalDx = change.position.x - downPos.x
                            val totalDy = change.position.y - downPos.y

                            if (!dragStarted && hypot(totalDx, totalDy) > touchSlop) {
                                dragStarted = true
                                if (active.isNotEmpty()) {
                                    val downCanvas = downPos - origin
                                    val curCanvas = change.position - origin
                                    val hitResult = TransformMath.hitTestGizmo(
                                        activeSelectedClips = active,
                                        playheadMs = livePlayheadMs,
                                        tapX = downCanvas.x,
                                        tapY = downCanvas.y,
                                        canvasWidth = w,
                                        canvasHeight = h,
                                        handleRadiusPx = handleRadiusPx,
                                        rotHandleDistancePx = rotHandleDistPx
                                    )
                                    val geom = hitResult.geom
                                    if (geom != null) {
                                        centerPx = Offset(geom.centerX, geom.centerY)
                                        dragMode = when (hitResult.zone) {
                                            GizmoHitZone.ROTATE_HANDLE -> {
                                                prevAngleDeg = Math.toDegrees(
                                                    atan2(
                                                        (curCanvas.y - centerPx.y).toDouble(),
                                                        (curCanvas.x - centerPx.x).toDouble()
                                                    )
                                                ).toFloat()
                                                GizmoDragMode.ROTATE
                                            }
                                            GizmoHitZone.SCALE_HANDLE -> {
                                                prevDistFromCenter = hypot(
                                                    curCanvas.x - centerPx.x,
                                                    curCanvas.y - centerPx.y
                                                ).coerceAtLeast(10f)
                                                GizmoDragMode.SCALE
                                            }
                                            GizmoHitZone.BODY, GizmoHitZone.NONE -> GizmoDragMode.MOVE
                                        }
                                    }
                                }
                            }

                            if (dragStarted && active.isNotEmpty()) {
                                change.consume()
                                val deltaPos = change.position - change.previousPosition
                                val curCanvas = change.position - origin
                                when (dragMode) {
                                    GizmoDragMode.MOVE -> {
                                        if (deltaPos != Offset.Zero) {
                                            liveOnApplyDelta(
                                                deltaPos.x / w,
                                                deltaPos.y / h,
                                                1f,
                                                0f
                                            )
                                        }
                                    }
                                    GizmoDragMode.SCALE -> {
                                        val curDist = hypot(
                                            curCanvas.x - centerPx.x,
                                            curCanvas.y - centerPx.y
                                        ).coerceAtLeast(10f)
                                        val mult = (curDist / prevDistFromCenter.coerceAtLeast(10f))
                                            .coerceIn(0.85f, 1.18f)
                                        prevDistFromCenter = curDist
                                        liveOnApplyDelta(0f, 0f, mult, 0f)
                                    }
                                    GizmoDragMode.ROTATE -> {
                                        val curAngle = Math.toDegrees(
                                            atan2(
                                                (curCanvas.y - centerPx.y).toDouble(),
                                                (curCanvas.x - centerPx.x).toDouble()
                                            )
                                        ).toFloat()
                                        var deltaDeg = curAngle - prevAngleDeg
                                        if (deltaDeg > 180f) deltaDeg -= 360f
                                        if (deltaDeg < -180f) deltaDeg += 360f
                                        prevAngleDeg = curAngle
                                        liveOnApplyDelta(0f, 0f, 1f, deltaDeg)
                                    }
                                    GizmoDragMode.NONE -> Unit
                                }
                            }
                        }
                    }
                }
            }
            .testTag("preview_viewport_container"),
        contentAlignment = Alignment.Center
    ) {
        if (!hasAnyClips) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = "Empty timeline",
                    tint = colors.textMuted,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Add videos or stills to begin editing",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onImportMediaClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("empty_import_media_button")
                ) {
                    Text("Import Media", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            // Inner project-aspect composition box (purely renders the cropped project canvas)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(projectAspect, matchHeightConstraintsFirst = true)
                    .background(colors.canvas)
                    .onSizeChanged { canvasSize = it }
                    .onGloballyPositioned { coords ->
                        innerOrigin = coords.boundsInParent().topLeft
                    }
            ) {
                if (bitmap != null) {
                    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Video composition preview",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Full-viewport Gizmo Overlay so handles & outlines extending into letterbox/pillarbox margins stay visible & clickable
            if (activeSelectedClips.isNotEmpty() && canvasSize.width > 1 && canvasSize.height > 1) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("preview_gizmo_canvas")
                ) {
                    val canvasW = canvasSize.width.toFloat()
                    val canvasH = canvasSize.height.toFloat()

                    withTransform({
                        translate(left = innerOrigin.x, top = innerOrigin.y)
                    }) {
                        // Individual outlines when multiple clips are selected
                        if (activeSelectedClips.size > 1) {
                            activeSelectedClips.forEach { clip ->
                                val tr = TransformMath.evaluateAt(clip, playheadMs)
                                val g = TransformMath.computeGizmoGeometry(
                                    clip = clip,
                                    transform = tr,
                                    canvasWidth = canvasW,
                                    canvasHeight = canvasH,
                                    rotHandleDistancePx = 24.dp.toPx()
                                )
                                val subPath = Path().apply {
                                    moveTo(g.topLeft.first, g.topLeft.second)
                                    lineTo(g.topRight.first, g.topRight.second)
                                    lineTo(g.bottomRight.first, g.bottomRight.second)
                                    lineTo(g.bottomLeft.first, g.bottomLeft.second)
                                    close()
                                }
                                drawPath(
                                    path = subPath,
                                    color = colors.clipBlue.copy(alpha = 0.85f),
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }

                        val geom = TransformMath.computeGroupGizmoGeometry(
                            activeSelectedClips = activeSelectedClips,
                            playheadMs = playheadMs,
                            canvasWidth = canvasW,
                            canvasHeight = canvasH,
                            rotHandleDistancePx = 28.dp.toPx()
                        ) ?: return@withTransform

                        if (activeSelectedClips.size == 1) {
                            if (abs(evaluatedPrimary.offsetX) < 0.01f) {
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.45f),
                                    start = Offset(canvasW / 2f, 0f),
                                    end = Offset(canvasW / 2f, canvasH),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                            if (abs(evaluatedPrimary.offsetY) < 0.01f) {
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.45f),
                                    start = Offset(0f, canvasH / 2f),
                                    end = Offset(canvasW, canvasH / 2f),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        val path = Path().apply {
                            moveTo(geom.topLeft.first, geom.topLeft.second)
                            lineTo(geom.topRight.first, geom.topRight.second)
                            lineTo(geom.bottomRight.first, geom.bottomRight.second)
                            lineTo(geom.bottomLeft.first, geom.bottomLeft.second)
                            close()
                        }
                        drawPath(
                            path = path,
                            color = colors.accent,
                            style = Stroke(width = 1.8.dp.toPx())
                        )

                        val topMidX = (geom.topLeft.first + geom.topRight.first) / 2f
                        val topMidY = (geom.topLeft.second + geom.topRight.second) / 2f
                        drawLine(
                            color = colors.accent,
                            start = Offset(topMidX, topMidY),
                            end = Offset(geom.rotationHandle.first, geom.rotationHandle.second),
                            strokeWidth = 1.4.dp.toPx()
                        )
                        drawCircle(
                            color = colors.accent,
                            radius = 6.5.dp.toPx(),
                            center = Offset(geom.rotationHandle.first, geom.rotationHandle.second)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 6.5.dp.toPx(),
                            center = Offset(geom.rotationHandle.first, geom.rotationHandle.second),
                            style = Stroke(width = 1.5.dp.toPx())
                        )

                        listOf(geom.topLeft, geom.topRight, geom.bottomRight, geom.bottomLeft).forEach { (cx, cy) ->
                            drawCircle(
                                color = Color.White,
                                radius = 6.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                            drawCircle(
                                color = colors.accent,
                                radius = 6.dp.toPx(),
                                center = Offset(cx, cy),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                }
            }
        }

        if (activeSelectedClips.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.panel.copy(alpha = 0.85f))
                    .border(0.5.dp, colors.border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeText = if (activeSelectedClips.size > 1) {
                    "${activeSelectedClips.size} clips grouped · Drag / Pinch"
                } else {
                    "${primaryClip!!.name} · ${(evaluatedPrimary.scale * 100).toInt()}% · ${evaluatedPrimary.rotationDeg.toInt()}°"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent
                )
            }
        }

        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .minimumInteractiveComponentSize()
                .testTag("preview_fullscreen_button")
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.panel.copy(alpha = 0.78f))
                    .border(0.5.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                    contentDescription = if (isFullscreen) "Exit fullscreen preview" else "Fullscreen preview",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
