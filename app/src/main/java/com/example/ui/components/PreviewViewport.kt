package com.example.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.engine.GizmoHitZone
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.TransformMath
import com.example.engine.TimelineEngine
import com.example.render.RenderMath
import com.example.render.RenderProject
import com.example.render.preview.GradedVideoView
import com.example.model.ActiveInspectorTab
import com.example.model.ClipMask
import com.example.model.ClipTransform
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.ui.theme.LocalGradenColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import com.example.engine.MediaPipeline
import com.example.engine.TransitionLook
import com.example.engine.TransitionPreview
import com.example.render.LayerDraw
import com.example.render.TransitionRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class TrackTransitionPair(
    val fromLayer: LayerDraw?,
    val toLayer: LayerDraw?
)

internal fun extractTrackTransitions(layers: List<LayerDraw>): Map<String, TrackTransitionPair> {
    val withTr = layers.filter { it.transition != null }
    if (withTr.isEmpty()) return emptyMap()
    return withTr.groupBy { it.trackId }.mapValues { (_, list) ->
        TrackTransitionPair(
            fromLayer = list.firstOrNull { it.transition?.role == TransitionRole.FROM },
            toLayer = list.firstOrNull { it.transition?.role == TransitionRole.TO }
        )
    }
}

private fun Modifier.applyTransitionClip(look: TransitionLook?, active: Boolean): Modifier {
    if (!active || look == null) return this
    if (look.circle >= 0f) {
        return clip(GenericShape { size, _ ->
            val radius = look.circle * hypot(size.width, size.height) * 0.5f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius))
        })
    }
    if (look.left > 0.001f || look.top > 0.001f || look.right < 0.999f || look.bottom < 0.999f) {
        return clip(GenericShape { size, _ ->
            addRect(
                Rect(
                    left = (look.left * size.width).coerceIn(0f, size.width),
                    top = (look.top * size.height).coerceIn(0f, size.height),
                    right = (look.right * size.width).coerceIn(0f, size.width),
                    bottom = (look.bottom * size.height).coerceIn(0f, size.height)
                )
            )
        })
    }
    return this
}

@Composable
private fun TransitionCounterpartFrame(
    layer: LayerDraw,
    counterpartClip: TimelineClip?,
    look: TransitionLook,
    canvasSize: IntSize
) {
    if (counterpartClip == null) return
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(
        initialValue = null,
        key1 = layer.clipId,
        key2 = layer.sourceTimeMs,
        key3 = canvasSize.width to canvasSize.height
    ) {
        value = withContext(Dispatchers.IO) {
            MediaPipeline.loadClipFrameCached(
                clip = counterpartClip,
                localMs = layer.sourceTimeMs,
                clipLocalTimelineMs = layer.localMs,
                reqW = canvasSize.width.coerceIn(160, 720),
                reqH = canvasSize.height.coerceIn(160, 720),
                proxyMode = true,
                ctx = context
            )
        }
    }
    val frame = bmp ?: return
    val tr = layer.transform.clampedCrop()
    val croppedFrame = remember(frame, tr.cropLeft, tr.cropTop, tr.cropRight, tr.cropBottom) {
        cropBitmapNormalized(frame, tr)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .applyTransitionClip(look, active = true)
    ) {
        Image(
            bitmap = croppedFrame.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (tr.opacity.coerceIn(0f, 1f) * look.alpha.coerceIn(0f, 1f))
                    scaleX = tr.scale * look.sx
                    scaleY = tr.scale * look.sy
                    translationX = tr.offsetX * size.width + look.tx * size.width
                    translationY = tr.offsetY * size.height + look.ty * size.height
                    rotationZ = tr.rotationDeg + look.rot
                }
        )
    }
}

private enum class GizmoDragMode {
    NONE, MOVE, SCALE, ROTATE, MASK_MOVE, MASK_RESIZE,
    CROP_LEFT, CROP_TOP, CROP_RIGHT, CROP_BOTTOM
}

/**
 * One track's preview surface.
 *
 * Each persistent slot gets its own [GradedVideoView]: the slot's ExoPlayer renders into the
 * view's OES surface and the view shades grade/FX/masks with the same GLSL the export
 * compositor uses, so playback looks like the export. Only the active slot is visible; the
 * parked slot stays hidden at a hairline alpha so its decoder keeps frames flowing.
 *
 * The look (grade, FX, masks, local time) comes from [RenderMath] so preview and export agree
 * on what is on screen; the transform still goes through `graphicsLayer`, as before.
 */
@Composable
private fun TimelineVideoLane(
    renderProject: RenderProject,
    transitionLayer: com.example.render.LayerDraw?,
    playbackLook: TransitionLook?,
    track: TimelineTrack,
    clip: TimelineClip?,
    playheadMs: Long,
    isPlaying: Boolean,
    showLiveVideo: Boolean,
    projectWidth: Int,
    projectHeight: Int,
    lanePlayer: ((String, Int) -> ExoPlayer?)?,
    activeSlot: Int,
    bypassGradeForClipId: String?,
    onFirstFramePresented: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val transform = if (clip != null) TransformMath.evaluateAt(clip, playheadMs).clampedCrop() else ClipTransform()
    val activeSlotPlayer = if (clip != null) lanePlayer?.invoke(track.id, activeSlot) else null
    var playerVideoAspect by remember(activeSlotPlayer, clip?.id) { mutableStateOf<Float?>(null) }
    var playerVideoDims by remember(activeSlotPlayer) { mutableStateOf(0 to 0) }
    androidx.compose.runtime.DisposableEffect(activeSlotPlayer) {
        if (activeSlotPlayer == null) {
            playerVideoAspect = null
            playerVideoDims = 0 to 0
            onDispose { }
        } else {
            fun readVideoAspect(vs: androidx.media3.common.VideoSize): Float? {
                if (vs.width <= 0 || vs.height <= 0) return null
                return if (vs.unappliedRotationDegrees % 180 != 0) {
                    vs.height.toFloat() / vs.width.toFloat()
                } else {
                    vs.width.toFloat() / vs.height.toFloat()
                }
            }
            val curSize = activeSlotPlayer.videoSize
            playerVideoAspect = readVideoAspect(curSize)
            if (curSize.width > 0 && curSize.height > 0) {
                playerVideoDims = curSize.width to curSize.height
            }
            val listener = object : androidx.media3.common.Player.Listener {
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    playerVideoAspect = readVideoAspect(videoSize)
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        playerVideoDims = videoSize.width to videoSize.height
                    }
                }
            }
            activeSlotPlayer.addListener(listener)
            onDispose { activeSlotPlayer.removeListener(listener) }
        }
    }
    val clipRawAspect = if (clip != null) {
        clip.sourceWidth.coerceAtLeast(1).toFloat() / clip.sourceHeight.coerceAtLeast(1)
    } else 16f / 9f
    val detectedBaseAspect = playerVideoAspect?.let { pAsp ->
        if (abs(clipRawAspect - pAsp) > 0.08f) pAsp else clipRawAspect
    } ?: clipRawAspect
    val sourceAspect = detectedBaseAspect.coerceIn(0.05f, 20f)
    val projectAspect = projectWidth.coerceAtLeast(1).toFloat() / projectHeight.coerceAtLeast(1)
    val fitX = if (sourceAspect < projectAspect) sourceAspect / projectAspect else 1f
    val fitY = if (sourceAspect > projectAspect) projectAspect / sourceAspect else 1f

    for (slot in 0..1) {
        key(track.id, slot) {
            val player = lanePlayer?.invoke(track.id, slot)
            val isActiveSlot = clip != null && slot == activeSlot
            val viewHolder = remember(track.id, slot) { arrayOfNulls<GradedVideoView>(1) }

            val lookLayer = if (transitionLayer != null && transitionLayer.clipId == clip?.id) transitionLayer else null
            val activeLook = if (isActiveSlot && showLiveVideo) playbackLook else null

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .applyTransitionClip(activeLook, active = isActiveSlot && showLiveVideo)
            ) {
                AndroidView(
                    factory = { ctx ->
                        GradedVideoView(ctx).also { view ->
                            viewHolder[0] = view
                            view.setDrawEnabled(showLiveVideo && isActiveSlot)
                            view.onFirstFramePresented = {
                                if (viewHolder[0] === view) onFirstFramePresented()
                            }
                            if (player != null) {
                                view.tag = player
                                val mainHandler = Handler(Looper.getMainLooper())
                                view.onSurfaceReady = { surface ->
                                    mainHandler.post {
                                        if (viewHolder[0] === view && view.tag === player) {
                                            runCatching { player.setVideoSurface(surface) }
                                        }
                                    }
                                }
                                view.onSurfaceRelease = {
                                    val releasedSurface = view.videoSurface
                                    if (Looper.myLooper() == Looper.getMainLooper()) {
                                        if (viewHolder[0] === view && view.tag === player) {
                                            runCatching { player.clearVideoSurface(releasedSurface) }
                                        }
                                    } else {
                                        mainHandler.post {
                                            if (viewHolder[0] === view && view.tag === player) {
                                                runCatching { player.clearVideoSurface(releasedSurface) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    update = { view ->
                        view.onFirstFramePresented = if (isActiveSlot && isPlaying) {
                            { if (viewHolder[0] === view) onFirstFramePresented() }
                        } else null
                        view.setDrawEnabled(showLiveVideo && isActiveSlot)
                        // Keep each persistent slot's ExoPlayer permanently bound to its own
                        // GradedVideoView surface so MediaCodec never tears down / reconfigures
                        // at clip cuts. Parked slots continue draining into their SurfaceTexture.
                        if (player != null && view.tag !== player) {
                            val previous = view.tag as? ExoPlayer
                            if (previous != null && previous !== player) {
                                runCatching { previous.clearVideoSurface(view.videoSurface) }
                            }
                            view.tag = player
                            val mainHandler = Handler(Looper.getMainLooper())
                            view.onSurfaceReady = { surface ->
                                mainHandler.post {
                                    if (viewHolder[0] === view && view.tag === player) {
                                        runCatching { player.setVideoSurface(surface) }
                                    }
                                }
                            }
                            view.onSurfaceRelease = {
                                val releasedSurface = view.videoSurface
                                if (Looper.myLooper() == Looper.getMainLooper()) {
                                    if (viewHolder[0] === view && view.tag === player) {
                                        runCatching { player.clearVideoSurface(releasedSurface) }
                                    }
                                } else {
                                    mainHandler.post {
                                        if (viewHolder[0] === view && view.tag === player) {
                                            runCatching { player.clearVideoSurface(releasedSurface) }
                                        }
                                    }
                                }
                            }
                            view.videoSurface?.let { surface ->
                                runCatching { player.setVideoSurface(surface) }
                            }
                        }
                        if (isActiveSlot && playerVideoDims.first > 0 && playerVideoDims.second > 0) {
                            view.setSourceVideoSize(playerVideoDims.first, playerVideoDims.second)
                        } else if (isActiveSlot && player != null && player.videoSize.width > 0 && player.videoSize.height > 0) {
                            view.setSourceVideoSize(player.videoSize.width, player.videoSize.height)
                        }
                        if (isActiveSlot && clip != null) {
                            view.setLook(
                                grade = lookLayer?.grade ?: RenderMath.gradeAt(clip, bypassGradeForClipId),
                                fx = lookLayer?.fx ?: if (clip.effects.isEmpty()) emptyList() else RenderMath.fxAt(clip, playheadMs),
                                masks = lookLayer?.masks ?: if (clip.masks.isEmpty()) emptyList() else RenderMath.masksAt(clip, playheadMs),
                                localMs = TransformMath.clampClipLocalMs(clip, playheadMs),
                                chromaHex = clip.chromaKeyColorHex,
                                cropLeft = transform.cropLeft,
                                cropTop = transform.cropTop,
                                cropRight = transform.cropRight,
                                cropBottom = transform.cropBottom,
                                cropCornerRadius = transform.cropCornerRadius
                            )
                        }
                    },
                    onRelease = { view ->
                        viewHolder[0] = null
                        val attached = view.tag as? ExoPlayer
                        view.onSurfaceReady = null
                        view.onSurfaceRelease = null
                        view.onFirstFramePresented = null
                        runCatching { attached?.clearVideoSurface(view.videoSurface) }
                        view.tag = null
                    },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val visible = showLiveVideo && clip != null && slot == activeSlot
                        val lookAlpha = if (visible) activeLook?.alpha ?: 1f else 1f
                        val lookScaleX = if (visible) activeLook?.sx ?: 1f else 1f
                        val lookScaleY = if (visible) activeLook?.sy ?: 1f else 1f
                        val lookTx = if (visible) activeLook?.tx ?: 0f else 0f
                        val lookTy = if (visible) activeLook?.ty ?: 0f else 0f
                        val lookRot = if (visible) activeLook?.rot ?: 0f else 0f
                        alpha = if (visible) (transform.opacity.coerceIn(0f, 1f) * lookAlpha.coerceIn(0f, 1f)) else 0f
                        scaleX = if (visible) transform.scale * fitX * lookScaleX else fitX
                        scaleY = if (visible) transform.scale * fitY * lookScaleY else fitY
                        translationX = if (visible) transform.offsetX * size.width + lookTx * size.width else 0f
                        translationY = if (visible) transform.offsetY * size.height + lookTy * size.height else 0f
                        rotationZ = if (visible) transform.rotationDeg + lookRot else 0f
                        // Rounded corners are applied directly inside GradedVideoView's GLSL shader
                        // so the TextureView never pays HWUI GenericShape offscreen clipping cost.
                        this.clip = false
                    }
            )
            }
        }
    }
}

private fun sampleBitmapColorAt(
    bitmap: Bitmap?,
    canvasPos: Offset,
    canvasW: Float,
    canvasH: Float
): Long? {
    val bmp = bitmap ?: return null
    if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0 || canvasW <= 1f || canvasH <= 1f) return null
    val bx = ((canvasPos.x / canvasW) * bmp.width).toInt().coerceIn(0, bmp.width - 1)
    val by = ((canvasPos.y / canvasH) * bmp.height).toInt().coerceIn(0, bmp.height - 1)
    val px = bmp.getPixel(bx, by)
    return (px.toLong() or 0xFF000000L) and 0xFFFFFFFFL
}

/**
 * Decodes a still image for the playing-preview lane, sampled to roughly the canvas size.
 * Handles both `file://` paths and `content://` uris.
 */
private fun cropBitmapNormalized(bmp: Bitmap, tr: ClipTransform): Bitmap {
    val c = tr.clampedCrop()
    if (!c.hasCrop) return bmp
    // Preserve full uncropped dimensions so ContentScale.Fit never zooms the cropped sub-rect
    // back up to fill the frame; cut outside pixels cleanly to transparency instead.
    val left = (bmp.width * c.cropLeft).toInt().coerceIn(0, (bmp.width - 2).coerceAtLeast(0))
    val top = (bmp.height * c.cropTop).toInt().coerceIn(0, (bmp.height - 2).coerceAtLeast(0))
    val right = (bmp.width * (1f - c.cropRight)).toInt().coerceIn(left + 1, bmp.width.coerceAtLeast(1))
    val bottom = (bmp.height * (1f - c.cropBottom)).toInt().coerceIn(top + 1, bmp.height.coerceAtLeast(1))
    val w = (right - left).coerceAtLeast(1)
    val h = (bottom - top).coerceAtLeast(1)
    return runCatching {
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val r = if (c.cropCornerRadius > 0.001f) minOf(w, h) * c.cropCornerRadius.coerceIn(0f, 0.5f) else 0f
        val path = android.graphics.Path().apply {
            if (r > 0.5f) {
                addRoundRect(
                    left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(),
                    r, r, android.graphics.Path.Direction.CW
                )
            } else {
                addRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), android.graphics.Path.Direction.CW)
            }
        }
        cv.clipPath(path)
        cv.drawBitmap(bmp, 0f, 0f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG))
        out
    }.getOrDefault(bmp)
}

private fun decodeStillBitmap(context: android.content.Context, uriString: String, reqW: Int, reqH: Int): Bitmap? {
    val uri = android.net.Uri.parse(uriString)
    return runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (uri.scheme == "content") {
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
        } else {
            android.graphics.BitmapFactory.decodeFile(uri.path ?: uriString, bounds)
        }
        var sample = 1
        while (bounds.outWidth / sample > reqW * 2 && bounds.outHeight / sample > reqH * 2) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = if (uri.scheme == "content") {
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            }
        } else {
            android.graphics.BitmapFactory.decodeFile(uri.path ?: uriString, opts)
        } ?: return@runCatching null
        val ori = if (uri.scheme == "content") {
            context.contentResolver.openInputStream(uri)?.use { ins ->
                runCatching {
                    android.media.ExifInterface(ins).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
            } ?: android.media.ExifInterface.ORIENTATION_NORMAL
        } else {
            MediaPipeline.readExifOrientation(uri.path ?: uriString)
        }
        MediaPipeline.applyExifOrientation(decoded, ori)
    }.getOrNull()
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
    modifier: Modifier = Modifier,
    activeInspectorTab: ActiveInspectorTab = ActiveInspectorTab.NONE,
    selectedMaskId: String? = null,
    onUpdateClipMask: (String, ClipMask) -> Unit = { _, _ -> },
    isCropMode: Boolean = false,
    onUpdateClipTransform: (String, ClipTransform) -> Unit = { _, _ -> },
    isPickingChromaColor: Boolean = false,
    onChromaColorPicked: (Long) -> Unit = {},
    isPlaying: Boolean = false,
    timelineClips: List<TimelineClip> = selectedClips,
    videoTrackOrder: List<String> = emptyList(),
    timelineTracks: List<TimelineTrack> = emptyList(),
    lanePlayer: ((String, Int) -> ExoPlayer?)? = null,
    laneActiveByTrack: Map<String, Int> = emptyMap(),
    renderProject: RenderProject? = null,
    bypassGradeForClipId: String? = null,
    previewBitmapPlayheadMs: Long? = null,
    is3DMode: Boolean = false
) {
    val context = LocalContext.current
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var outerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var innerOrigin by remember { mutableStateOf(Offset.Zero) }
    val projectAspect = (projectWidth.coerceAtLeast(1).toFloat() / projectHeight.coerceAtLeast(1).toFloat())
        .coerceIn(0.25f, 4.0f)

    val activeSelectedClips = remember(selectedClips, playheadMs) {
        selectedClips.filter {
            it.type != MediaType.AUDIO &&
                playheadMs >= it.startTimeMs &&
                playheadMs < it.endTimeMs
        }
    }
    val primaryClip = activeSelectedClips.firstOrNull()
    val latestPlayheadMs by rememberUpdatedState(playheadMs)
    val evaluatedPrimary = remember(primaryClip, playheadMs) {
        if (primaryClip != null) TransformMath.evaluateAt(primaryClip, playheadMs) else ClipTransform()
    }
    val activeMask = remember(primaryClip, selectedMaskId, activeInspectorTab) {
        if (activeInspectorTab == ActiveInspectorTab.MASKS && primaryClip != null) {
            primaryClip.masks.firstOrNull { it.id == selectedMaskId } ?: primaryClip.masks.firstOrNull()
        } else null
    }

    // Live references prevent pointerInput from restarting or capturing stale pre-drag transforms
    val liveActiveSelected by rememberUpdatedState(activeSelectedClips)
    val livePlayheadMs by rememberUpdatedState(playheadMs)
    val liveCanvasSize by rememberUpdatedState(canvasSize)
    val liveInnerOrigin by rememberUpdatedState(innerOrigin)
    val liveHasAnyClips by rememberUpdatedState(hasAnyClips)
    val liveOnHitTestTap by rememberUpdatedState(onHitTestTap)
    val liveOnApplyDelta by rememberUpdatedState(onApplyGroupTransformDelta)
    val liveActiveMask by rememberUpdatedState(activeMask)
    val livePrimaryClip by rememberUpdatedState(primaryClip)
    val liveOnUpdateClipMask by rememberUpdatedState(onUpdateClipMask)
    val liveIsCropMode by rememberUpdatedState(isCropMode && activeInspectorTab == ActiveInspectorTab.TRANSFORM && activeSelectedClips.size == 1)
    val liveOnUpdateClipTransform by rememberUpdatedState(onUpdateClipTransform)
    val liveIsPickingChroma by rememberUpdatedState(isPickingChromaColor)
    val liveBitmap by rememberUpdatedState(bitmap)
    val liveOnChromaPicked by rememberUpdatedState(onChromaColorPicked)
    var hoveredPickHex by remember { mutableStateOf<Long?>(null) }
    var hoveredPickPos by remember { mutableStateOf<Offset?>(null) }
    val handleRadiusPx = with(density) { 28.dp.toPx() }
    val rotHandleDistPx = with(density) { 28.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .clipToBounds()
            .onGloballyPositioned { coords ->
                outerOriginInRoot = coords.positionInRoot()
            }
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (!liveHasAnyClips) return@awaitEachGesture
                    val downPos = down.position
                    val originAtDown = liveInnerOrigin
                    val pickingAtDown = liveIsPickingChroma
                    if (pickingAtDown) {
                        val w = liveCanvasSize.width.coerceAtLeast(1).toFloat()
                        val h = liveCanvasSize.height.coerceAtLeast(1).toFloat()
                        hoveredPickHex = sampleBitmapColorAt(liveBitmap, downPos - originAtDown, w, h)
                        hoveredPickPos = downPos
                        down.consume()
                    }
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

                        if (pickingAtDown) {
                            if (pressedChanges.isEmpty()) {
                                val chosen = hoveredPickHex ?: sampleBitmapColorAt(liveBitmap, downPos - originAtDown, w, h)
                                hoveredPickHex = null
                                hoveredPickPos = null
                                if (chosen != null) {
                                    liveOnChromaPicked(chosen)
                                }
                                break
                            }
                            val ch = pressedChanges.first()
                            ch.consume()
                            hoveredPickPos = ch.position
                            hoveredPickHex = sampleBitmapColorAt(liveBitmap, ch.position - origin, w, h) ?: hoveredPickHex
                            continue
                        }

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
                                val mask = liveActiveMask
                                val pClip = livePrimaryClip
                                if (mask != null && pClip != null &&
                                    mask.type != MaskType.LUMA && mask.type != MaskType.CHROMA && mask.type != MaskType.MAGIC_AI
                                ) {
                                    val downCanvas = downPos - origin
                                    val localMs = TransformMath.clampClipLocalMs(pClip, livePlayheadMs)
                                    val evalMask = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                                    val mRightPx = (evalMask.centerX + evalMask.width * 0.5f) * w
                                    val mCenterYPx = evalMask.centerY * h
                                    dragMode = if (hypot(downCanvas.x - mRightPx, downCanvas.y - mCenterYPx) <= handleRadiusPx) {
                                        GizmoDragMode.MASK_RESIZE
                                    } else {
                                        GizmoDragMode.MASK_MOVE
                                    }
                                } else if (active.isNotEmpty()) {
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
                                        val leftMid = Offset(
                                            (geom.topLeft.first + geom.bottomLeft.first) / 2f,
                                            (geom.topLeft.second + geom.bottomLeft.second) / 2f
                                        )
                                        val topMid = Offset(
                                            (geom.topLeft.first + geom.topRight.first) / 2f,
                                            (geom.topLeft.second + geom.topRight.second) / 2f
                                        )
                                        val rightMid = Offset(
                                            (geom.topRight.first + geom.bottomRight.first) / 2f,
                                            (geom.topRight.second + geom.bottomRight.second) / 2f
                                        )
                                        val bottomMid = Offset(
                                            (geom.bottomLeft.first + geom.bottomRight.first) / 2f,
                                            (geom.bottomLeft.second + geom.bottomRight.second) / 2f
                                        )
                                        dragMode = if (liveIsCropMode && hypot(downCanvas.x - leftMid.x, downCanvas.y - leftMid.y) <= handleRadiusPx) {
                                            GizmoDragMode.CROP_LEFT
                                        } else if (liveIsCropMode && hypot(downCanvas.x - topMid.x, downCanvas.y - topMid.y) <= handleRadiusPx) {
                                            GizmoDragMode.CROP_TOP
                                        } else if (liveIsCropMode && hypot(downCanvas.x - rightMid.x, downCanvas.y - rightMid.y) <= handleRadiusPx) {
                                            GizmoDragMode.CROP_RIGHT
                                        } else if (liveIsCropMode && hypot(downCanvas.x - bottomMid.x, downCanvas.y - bottomMid.y) <= handleRadiusPx) {
                                            GizmoDragMode.CROP_BOTTOM
                                        } else when (hitResult.zone) {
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
                                    GizmoDragMode.MASK_MOVE -> {
                                        val pClip = livePrimaryClip
                                        val mask = liveActiveMask
                                        if (pClip != null && mask != null) {
                                            val localMs = TransformMath.clampClipLocalMs(pClip, livePlayheadMs)
                                            val evalM = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                                            liveOnUpdateClipMask(
                                                pClip.id,
                                                mask.copy(
                                                    centerX = (evalM.centerX + deltaPos.x / w).coerceIn(0f, 1f),
                                                    centerY = (evalM.centerY + deltaPos.y / h).coerceIn(0f, 1f),
                                                    width = evalM.width,
                                                    height = evalM.height
                                                )
                                            )
                                        }
                                    }
                                    GizmoDragMode.MASK_RESIZE -> {
                                        val pClip = livePrimaryClip
                                        val mask = liveActiveMask
                                        if (pClip != null && mask != null) {
                                            val localMs = TransformMath.clampClipLocalMs(pClip, livePlayheadMs)
                                            val evalM = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                                            liveOnUpdateClipMask(
                                                pClip.id,
                                                mask.copy(
                                                    centerX = evalM.centerX,
                                                    centerY = evalM.centerY,
                                                    width = (evalM.width + (deltaPos.x * 2f) / w).coerceIn(0.05f, 1.4f),
                                                    height = (evalM.height + (deltaPos.y * 2f) / h).coerceIn(0.05f, 1.4f)
                                                )
                                            )
                                        }
                                    }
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
                                    GizmoDragMode.CROP_LEFT, GizmoDragMode.CROP_TOP,
                                    GizmoDragMode.CROP_RIGHT, GizmoDragMode.CROP_BOTTOM -> {
                                        val pClip = livePrimaryClip
                                        if (pClip != null && deltaPos != Offset.Zero) {
                                            val curTr = TransformMath.evaluateAt(pClip, livePlayheadMs).clampedCrop()
                                            val g = TransformMath.computeGizmoGeometry(pClip, curTr, w, h, playheadMs = livePlayheadMs)
                                            val rad = Math.toRadians((-curTr.rotationDeg).toDouble())
                                            val cosA = kotlin.math.cos(rad).toFloat()
                                            val sinA = kotlin.math.sin(rad).toFloat()
                                            val localDx = deltaPos.x * cosA - deltaPos.y * sinA
                                            val localDy = deltaPos.x * sinA + deltaPos.y * cosA
                                            val fullW = ((g.halfWidth * 2f) / (1f - curTr.cropLeft - curTr.cropRight).coerceAtLeast(0.10f)).coerceAtLeast(24f)
                                            val fullH = ((g.halfHeight * 2f) / (1f - curTr.cropTop - curTr.cropBottom).coerceAtLeast(0.10f)).coerceAtLeast(24f)
                                            val nextTr = when (dragMode) {
                                                GizmoDragMode.CROP_LEFT -> curTr.copy(cropLeft = (curTr.cropLeft + localDx / fullW).coerceIn(0f, (0.90f - curTr.cropRight).coerceAtMost(0.48f)))
                                                GizmoDragMode.CROP_RIGHT -> curTr.copy(cropRight = (curTr.cropRight - localDx / fullW).coerceIn(0f, (0.90f - curTr.cropLeft).coerceAtMost(0.48f)))
                                                GizmoDragMode.CROP_TOP -> curTr.copy(cropTop = (curTr.cropTop + localDy / fullH).coerceIn(0f, (0.90f - curTr.cropBottom).coerceAtMost(0.48f)))
                                                GizmoDragMode.CROP_BOTTOM -> curTr.copy(cropBottom = (curTr.cropBottom - localDy / fullH).coerceIn(0f, (0.90f - curTr.cropTop).coerceAtMost(0.48f)))
                                                else -> curTr
                                            }.clampedCrop()
                                            liveOnUpdateClipTransform(pClip.id, nextTr)
                                        }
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
            // Inner project-aspect composition box sized accurately inside available space with 1dp gray border
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                val availW = maxWidth
                val availH = maxHeight
                val byW = availW / projectAspect
                val (fitW, fitH) = if (byW <= availH) {
                    availW to byW
                } else {
                    (availH * projectAspect) to availH
                }
                Box(
                    modifier = Modifier
                        .size(fitW, fitH)
                        .clipToBounds()
                        .background(colors.canvas)
                        .border(1.dp, Color(0xFF71717A))
                        .onSizeChanged { canvasSize = it }
                        .onGloballyPositioned { coords ->
                            innerOrigin = coords.positionInRoot() - outerOriginInRoot
                        }
                        .testTag("preview_aspect_frame")
                ) {
                    // Seamless paused <-> playing handoff:
                    // - While paused, keep the last rendered composite visible on top so rapid
                    //   scrubs/edits never blink between the CPU composite and a seeking decoder.
                    // - On Play, let live GPU lanes render underneath immediately and lift the
                    //   paused composite as soon as the first fresh live frame is swapped (or
                    //   after 180 ms) so pressing Play never flashes black or stale buffers.
                    var liveFrameReady by remember { mutableStateOf(false) }
                    LaunchedEffect(isPlaying) {
                        if (!isPlaying) {
                            liveFrameReady = false
                        } else {
                            kotlinx.coroutines.delay(180L)
                            liveFrameReady = true
                        }
                    }
                    val showPausedComposite = bitmap != null && (is3DMode || !isPlaying || !liveFrameReady)
                    val laneTracks = remember(timelineTracks, videoTrackOrder) {
                        if (timelineTracks.isNotEmpty()) timelineTracks.filter { !it.isAudio && it.isVisible }
                        else videoTrackOrder.map { id -> TimelineTrack(id = id, label = id, isAudio = false) }
                    }
                    val visualClipsByTrack = remember(timelineClips) {
                        timelineClips.filter { it.type == MediaType.VIDEO || it.type == MediaType.IMAGE }.groupBy { it.trackId }
                    }
                    val overlayClipsByTrack = remember(timelineClips) {
                        timelineClips.filter { it.type == MediaType.TEXT || it.type == MediaType.CAPTION || it.type == MediaType.SHAPE }.groupBy { it.trackId }
                    }
                    // Snapshot for RenderMath. Callers pass a frozen RenderProject; this fallback
                    // covers call sites that only hand over clips/tracks (e.g. MasteringScreen).
                    val snapshot = renderProject ?: remember(projectWidth, projectHeight, timelineTracks, timelineClips) {
                        RenderProject(
                            width = projectWidth.coerceAtLeast(2),
                            height = projectHeight.coerceAtLeast(2),
                            fps = 30,
                            tracks = timelineTracks,
                            clips = timelineClips,
                            assets = emptyMap()
                        )
                    }
                    val hasAnyTransitions = remember(timelineClips) {
                        timelineClips.any {
                            val ti = it.transitionIn
                            val to = it.transitionOut
                            (ti != null && ti.type != com.example.model.GLTransitionType.NONE && ti.durationMs > 0L) ||
                                (to != null && to.type != com.example.model.GLTransitionType.NONE && to.durationMs > 0L)
                        }
                    }
                    // Only evaluate RenderMath.layers() during playback when the project actually has transitions.
                    val transitionPairsByTrack = remember(snapshot, playheadMs, bypassGradeForClipId, isPlaying, hasAnyTransitions) {
                        if (!isPlaying || !hasAnyTransitions) emptyMap()
                        else extractTrackTransitions(RenderMath.layers(snapshot, playheadMs, bypassGradeForClipId))
                    }
                    // Always render live video lanes while playing (even during the brief handoff
                    // underneath the paused composite) so the first live frame swaps immediately.
                    val showLiveVideo = !is3DMode && (isPlaying || bitmap == null)
                    // The compositor draws reversed tracks so the top UI track lands on top; match it here.
                    laneTracks.reversed().forEach { track ->
                        key(track.id) {
                        val clip = visualClipsByTrack[track.id]?.firstOrNull { playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
                        val trPair = transitionPairsByTrack[track.id]
                        val (activeLayer, counterpartLayer) = when {
                            clip == null || trPair == null -> null to null
                            trPair.toLayer?.clipId == clip.id -> trPair.toLayer to trPair.fromLayer
                            trPair.fromLayer?.clipId == clip.id -> trPair.fromLayer to trPair.toLayer
                            else -> null to null
                        }
                        val trDraw = activeLayer?.transition ?: counterpartLayer?.transition
                        val looksPair = trDraw?.let { TransitionPreview.looks(it.type, it.progress) }
                        val activeLook = when (activeLayer?.transition?.role) {
                            TransitionRole.FROM -> looksPair?.first
                            TransitionRole.TO -> looksPair?.second
                            null -> null
                        }
                        val counterpartLook = when (counterpartLayer?.transition?.role) {
                            TransitionRole.FROM -> looksPair?.first
                            TransitionRole.TO -> looksPair?.second
                            null -> null
                        }
                        val onTopFlag = activeLook?.onTop ?: counterpartLook?.onTop ?: false
                        val backdropColor = activeLook?.backdrop?.takeIf { it != 0 } ?: counterpartLook?.backdrop?.takeIf { it != 0 } ?: 0
                        val activeIsFrom = activeLayer?.transition?.role == TransitionRole.FROM
                        val drawCounterpartAfterActive = if (activeIsFrom) !onTopFlag else onTopFlag

                        if (showLiveVideo && backdropColor != 0 && (activeLayer != null || counterpartLayer != null)) {
                            Box(modifier = Modifier.fillMaxSize().background(Color(backdropColor)))
                        }

                        val renderCounterpart: @Composable () -> Unit = {
                            if (showLiveVideo && counterpartLayer != null && counterpartLook != null) {
                                val counterpartClip = timelineClips.firstOrNull { it.id == counterpartLayer.clipId }
                                TransitionCounterpartFrame(
                                    layer = counterpartLayer,
                                    counterpartClip = counterpartClip,
                                    look = counterpartLook,
                                    canvasSize = canvasSize
                                )
                            }
                        }

                        if (!drawCounterpartAfterActive) {
                            renderCounterpart()
                        }

                        if (clip?.type == MediaType.IMAGE) {
                            if (showLiveVideo) {
                                val stillBmp = remember(clip.id, clip.uriString, canvasSize.width, canvasSize.height) {
                                    decodeStillBitmap(context, clip.uriString, canvasSize.width.coerceAtLeast(2), canvasSize.height.coerceAtLeast(2))
                                }
                                if (stillBmp != null) {
                                    val tr = TransformMath.evaluateAt(clip, playheadMs).clampedCrop()
                                    val croppedStill = remember(stillBmp, tr.cropLeft, tr.cropTop, tr.cropRight, tr.cropBottom, tr.cropCornerRadius) {
                                        cropBitmapNormalized(stillBmp, tr)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .applyTransitionClip(activeLook, active = true)
                                    ) {
                                        Image(
                                            bitmap = croppedStill.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                                val lookAlpha = activeLook?.alpha ?: 1f
                                                val lookSx = activeLook?.sx ?: 1f
                                                val lookSy = activeLook?.sy ?: 1f
                                                val lookTx = activeLook?.tx ?: 0f
                                                val lookTy = activeLook?.ty ?: 0f
                                                val lookRot = activeLook?.rot ?: 0f
                                                alpha = (tr.opacity.coerceIn(0f, 1f) * lookAlpha.coerceIn(0f, 1f))
                                                scaleX = tr.scale * lookSx
                                                scaleY = tr.scale * lookSy
                                                translationX = tr.offsetX * size.width + lookTx * size.width
                                                translationY = tr.offsetY * size.height + lookTy * size.height
                                                rotationZ = tr.rotationDeg + lookRot
                                            }
                                        )
                                    }
                                }
                            }
                        } else if (lanePlayer != null && track.category == com.example.model.TrackCategory.VIDEO) {
                            TimelineVideoLane(
                                renderProject = snapshot,
                                transitionLayer = activeLayer,
                                playbackLook = activeLook,
                                track = track,
                                clip = clip,
                                playheadMs = playheadMs,
                                isPlaying = isPlaying,
                                showLiveVideo = showLiveVideo,
                                projectWidth = projectWidth,
                                projectHeight = projectHeight,
                                lanePlayer = lanePlayer,
                                activeSlot = laneActiveByTrack[track.id] ?: 0,
                                bypassGradeForClipId = bypassGradeForClipId,
                                onFirstFramePresented = { liveFrameReady = true },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (drawCounterpartAfterActive) {
                            renderCounterpart()
                        }
                        if (showLiveVideo) {
                            // Text/caption/shape overlays are not player surfaces: draw a cached bitmap for
                            // the active overlay clip at this lane's z position so it moves during playback.
                            // Sized to the canvas so text scale matches the paused composite.
                            val overlayW = canvasSize.width.coerceAtLeast(2)
                            val overlayH = canvasSize.height.coerceAtLeast(2)
                            overlayClipsByTrack[track.id]
                                ?.filter { playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
                                ?.forEach { overlay ->
                                    val overlayTimeBucket = if (overlay.wordTimings.isNotEmpty() || overlay.type == MediaType.SHAPE) playheadMs / 100L else 0L
                                    // Key on reference-identical overlay instance instead of overlay.hashCode() to avoid hashing lists every frame.
                                    val overlayBmp = remember(overlay.id, overlay, overlayTimeBucket, overlayW, overlayH) {
                                        val local = (playheadMs - overlay.startTimeMs).coerceIn(0L, overlay.durationMs)
                                        when {
                                            overlay.type == MediaType.SHAPE && overlay.shapeSpec != null ->
                                                com.example.engine.ShapeAndMaskEngine.renderShapeBitmap(overlay.shapeSpec, local, overlayW, overlayH)
                                            overlay.type == MediaType.SHAPE ->
                                                com.example.engine.ShapeAndMaskEngine.renderShapeBitmap(com.example.model.ClipShapeSpec(), local, overlayW, overlayH)
                                            else ->
                                                com.example.engine.SrtParserAndFontEngine.renderYouTubeCaptionBitmap(clip = overlay, localMs = local, w = overlayW, h = overlayH)
                                        }
                                    }
                                    val tr = TransformMath.evaluateAt(overlay, playheadMs)
                                    Image(
                                        bitmap = overlayBmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().graphicsLayer {
                                            alpha = tr.opacity.coerceIn(0f, 1f)
                                            scaleX = tr.scale; scaleY = tr.scale
                                            translationX = tr.offsetX * size.width
                                            translationY = tr.offsetY * size.height
                                            rotationZ = tr.rotationDeg
                                        }
                                    )
                                }
                        }
                        }
                    }
                    // Single-renderer rule: while paused, the exact composite (GLTransitions, AI masks,
                    // full grade/FX) owns the viewport on top while live lanes sit idle & warm at alpha=0.
                    if (showPausedComposite && bitmap != null) {
                        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Video composition preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Full-viewport 2D Gizmo Overlay shown only while paused and NOT in 3D mode
            // (in 3D mode, Viewport3DOverlay draws the projected Blender-style X/Y/Z 3D gizmo).
            if (!is3DMode && !isPlaying && activeSelectedClips.isNotEmpty() && canvasSize.width > 1 && canvasSize.height > 1) {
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
                                    rotHandleDistancePx = 24.dp.toPx(),
                                    playheadMs = playheadMs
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

                        if (isCropMode && activeInspectorTab == ActiveInspectorTab.TRANSFORM && activeSelectedClips.size == 1) {
                            val cropColor = Color(0xFF00E5FF)
                            val edgeMids = listOf(
                                Offset((geom.topLeft.first + geom.bottomLeft.first) / 2f, (geom.topLeft.second + geom.bottomLeft.second) / 2f),
                                Offset((geom.topLeft.first + geom.topRight.first) / 2f, (geom.topLeft.second + geom.topRight.second) / 2f),
                                Offset((geom.topRight.first + geom.bottomRight.first) / 2f, (geom.topRight.second + geom.bottomRight.second) / 2f),
                                Offset((geom.bottomLeft.first + geom.bottomRight.first) / 2f, (geom.bottomLeft.second + geom.bottomRight.second) / 2f)
                            )
                            edgeMids.forEach { mid ->
                                drawCircle(color = cropColor, radius = 7.dp.toPx(), center = mid)
                                drawCircle(color = Color.White, radius = 7.dp.toPx(), center = mid, style = Stroke(width = 2.dp.toPx()))
                            }
                        }

                        // Interactive Mask Overlay Guide when Masks Tab is active
                        val mask = activeMask
                        if (mask != null && primaryClip != null) {
                            val localMs = TransformMath.clampClipLocalMs(primaryClip, playheadMs)
                            val em = ShapeAndMaskEngine.evaluateMaskAt(mask, localMs)
                            val cx = em.centerX * canvasW
                            val cy = em.centerY * canvasH
                            val mw = em.width * canvasW
                            val mh = em.height * canvasH
                            val maskColor = Color(0xFF00E5FF)

                            withTransform({
                                rotate(degrees = em.rotationDeg, pivot = Offset(cx, cy))
                            }) {
                                when (em.type) {
                                    MaskType.CIRCLE, MaskType.TRACKING -> {
                                        drawOval(
                                            color = maskColor,
                                            topLeft = Offset(cx - mw / 2f, cy - mh / 2f),
                                            size = androidx.compose.ui.geometry.Size(mw, mh),
                                            style = Stroke(width = 1.8.dp.toPx())
                                        )
                                    }
                                    MaskType.RECTANGLE -> {
                                        drawRoundRect(
                                            color = maskColor,
                                            topLeft = Offset(cx - mw / 2f, cy - mh / 2f),
                                            size = androidx.compose.ui.geometry.Size(mw, mh),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(em.cornerRadius * minOf(mw, mh)),
                                            style = Stroke(width = 1.8.dp.toPx())
                                        )
                                    }
                                    MaskType.LINEAR_GRADIENT -> {
                                        drawLine(
                                            color = maskColor,
                                            start = Offset(cx - mw, cy),
                                            end = Offset(cx + mw, cy),
                                            strokeWidth = 2.dp.toPx()
                                        )
                                    }
                                    MaskType.POLYGON, MaskType.BEZIER -> {
                                        if (em.points.size >= 3) {
                                            val poly = Path().apply {
                                                em.points.forEachIndexed { i, pt ->
                                                    val px = pt.x * canvasW
                                                    val py = pt.y * canvasH
                                                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                                                }
                                                close()
                                            }
                                            drawPath(poly, color = maskColor, style = Stroke(width = 1.8.dp.toPx()))
                                        }
                                    }
                                    else -> Unit
                                }
                                drawCircle(color = maskColor, radius = 5.dp.toPx(), center = Offset(cx, cy))
                                drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = Offset(cx + mw / 2f, cy))
                                drawCircle(color = maskColor, radius = 5.5.dp.toPx(), center = Offset(cx + mw / 2f, cy), style = Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
            }
        }

        if (isPickingChromaColor) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.panel.copy(alpha = 0.92f))
                    .border(1.dp, colors.accent, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("chroma_eyedropper_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Colorize, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "Tap or drag on clip to remove color",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent
                )
            }
        } else if (!isPlaying && activeSelectedClips.isNotEmpty()) {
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

        val loupeHex = hoveredPickHex
        val loupePos = hoveredPickPos
        if (isPickingChromaColor && loupeHex != null && loupePos != null) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (loupePos.x - 20.dp.toPx()).roundToInt(),
                            (loupePos.y - 52.dp.toPx()).roundToInt()
                        )
                    }
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(loupeHex))
                    .border(2.5.dp, Color.White, CircleShape)
            )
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
