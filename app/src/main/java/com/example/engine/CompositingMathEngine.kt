package com.example.engine

import com.example.model.BlendMode
import com.example.model.ClipTransform
import com.example.model.CornerPinSpec
import com.example.model.LiquifyTool
import com.example.model.MaskPoint
import com.example.model.MatteMode
import com.example.model.MeshWarpSpec
import com.example.model.MotionTrackerSpec
import com.example.model.RotoRefinement
import com.example.model.RotoStroke
import com.example.model.StabilizationSample
import com.example.model.StabilizationSpec
import com.example.model.TrackKeyframe
import com.example.model.VirtualCamera3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin math and CPU reference implementations for all 10 Pro Compositing features.
 * Mirrors the GLSL shaders in [com.example.render.gl.ShaderLib] so preview, export, and unit
 * tests share exact mathematical semantics.
 */
object CompositingMathEngine {

    // -------------------------------------------------------------------------
    // 1. Blend Modes & Track Mattes
    // -------------------------------------------------------------------------

    fun blendChannel(base: Float, top: Float, mode: BlendMode): Float {
        val b = base.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        return when (mode) {
            BlendMode.NORMAL -> t
            BlendMode.SCREEN -> 1f - (1f - b) * (1f - t)
            BlendMode.MULTIPLY -> b * t
            BlendMode.ADD -> (b + t).coerceIn(0f, 1f)
            BlendMode.OVERLAY -> if (b < 0.5f) (2f * b * t) else (1f - 2f * (1f - b) * (1f - t))
            BlendMode.DIFFERENCE -> abs(b - t)
            BlendMode.SOFT_LIGHT -> {
                if (t <= 0.5f) b - (1f - 2f * t) * b * (1f - b)
                else {
                    val d = if (b <= 0.25f) ((16f * b - 12f) * b + 4f) * b else sqrt(b)
                    b + (2f * t - 1f) * (d - b)
                }
            }
        }.coerceIn(0f, 1f)
    }

    fun evaluateMatteAlpha(r: Float, g: Float, b: Float, a: Float, mode: MatteMode): Float {
        val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
        val alpha = a.coerceIn(0f, 1f)
        return when (mode) {
            MatteMode.ALPHA -> alpha
            MatteMode.INVERTED_ALPHA -> 1f - alpha
            MatteMode.LUMA -> luma
            MatteMode.INVERTED_LUMA -> 1f - luma
        }
    }

    // -------------------------------------------------------------------------
    // 2. Planar & Point Motion Tracking
    // -------------------------------------------------------------------------

    /**
     * Estimates normalized translation `(dx, dy)` between [prevGray] and [currGray] around
     * normalized anchor `(anchorX, anchorY)` using Sum-of-Absolute-Differences block matching.
     */
    fun trackPointStep(
        prevGray: FloatArray,
        currGray: FloatArray,
        width: Int,
        height: Int,
        anchorX: Float,
        anchorY: Float,
        patchRadius: Int = 6,
        searchRadius: Int = 10
    ): Triple<Float, Float, Float> {
        if (width < 4 || height < 4 || prevGray.size < width * height || currGray.size < width * height) {
            return Triple(anchorX, anchorY, 0f)
        }
        val cx = (anchorX * width).roundToInt().coerceIn(patchRadius, width - 1 - patchRadius)
        val cy = (anchorY * height).roundToInt().coerceIn(patchRadius, height - 1 - patchRadius)

        var bestSad = Float.MAX_VALUE
        var bestDx = 0
        var bestDy = 0
        var worstSad = 0f

        for (dy in -searchRadius..searchRadius) {
            val ny = cy + dy
            if (ny < patchRadius || ny >= height - patchRadius) continue
            for (dx in -searchRadius..searchRadius) {
                val nx = cx + dx
                if (nx < patchRadius || nx >= width - patchRadius) continue
                var sad = 0f
                for (py in -patchRadius..patchRadius) {
                    val pRow = (cy + py) * width
                    val cRow = (ny + py) * width
                    for (px in -patchRadius..patchRadius) {
                        sad += abs(prevGray[pRow + cx + px] - currGray[cRow + nx + px])
                    }
                }
                if (sad < bestSad) {
                    bestSad = sad
                    bestDx = dx
                    bestDy = dy
                }
                if (sad > worstSad) worstSad = sad
            }
        }
        val patchCount = ((patchRadius * 2 + 1) * (patchRadius * 2 + 1)).toFloat()
        val meanSad = (bestSad / patchCount).coerceIn(0f, 1f)
        val confidence = (1f - meanSad * 2.5f).coerceIn(0f, 1f)
        val nextX = ((cx + bestDx).toFloat() / width.toFloat()).coerceIn(0f, 1f)
        val nextY = ((cy + bestDy).toFloat() / height.toFloat()).coerceIn(0f, 1f)
        return Triple(nextX, nextY, confidence)
    }

    /** Evaluates tracked offset delta relative to the first track keyframe for attached child layers. */
    fun evaluateTrackerDelta(
        tracker: MotionTrackerSpec,
        localMs: Long
    ): TrackKeyframe? {
        val kfs = tracker.keyframes.sortedBy { it.timeOffsetMs }
        if (!tracker.enabled || kfs.isEmpty()) return null
        val ref = kfs.first()
        if (localMs <= ref.timeOffsetMs) return TrackKeyframe(localMs, 0f, 0f, 1f, 0f, ref.confidence)
        val last = kfs.last()
        if (localMs >= last.timeOffsetMs) {
            return TrackKeyframe(
                localMs,
                last.x - ref.x,
                last.y - ref.y,
                (last.scale / ref.scale.coerceAtLeast(0.05f)).coerceIn(0.2f, 4f),
                last.rotationDeg - ref.rotationDeg,
                last.confidence
            )
        }
        val nextIdx = kfs.indexOfFirst { it.timeOffsetMs >= localMs }.coerceAtLeast(1)
        val a = kfs[nextIdx - 1]
        val b = kfs[nextIdx]
        val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
        val t = ((localMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
        val x = a.x + (b.x - a.x) * t
        val y = a.y + (b.y - a.y) * t
        val sc = a.scale + (b.scale - a.scale) * t
        val rot = a.rotationDeg + (b.rotationDeg - a.rotationDeg) * t
        return TrackKeyframe(
            localMs,
            x - ref.x,
            y - ref.y,
            (sc / ref.scale.coerceAtLeast(0.05f)).coerceIn(0.2f, 4f),
            rot - ref.rotationDeg,
            a.confidence + (b.confidence - a.confidence) * t
        )
    }

    // -------------------------------------------------------------------------
    // 3. Optical Flow / Bidirectional Frame Interpolation
    // -------------------------------------------------------------------------

    data class FlowField(val width: Int, val height: Int, val vx: FloatArray, val vy: FloatArray)

    /**
     * Estimates a coarse block-matching optical flow field between two luma buffers [frameA] and [frameB].
     */
    fun estimateOpticalFlow(
        frameA: FloatArray,
        frameB: FloatArray,
        width: Int,
        height: Int,
        blockSize: Int = 8,
        searchRadius: Int = 4
    ): FlowField {
        val vx = FloatArray(width * height)
        val vy = FloatArray(width * height)
        if (width < blockSize || height < blockSize || frameA.size < width * height || frameB.size < width * height) {
            return FlowField(width, height, vx, vy)
        }
        for (by in 0 until height step blockSize) {
            for (bx in 0 until width step blockSize) {
                var bestSad = Float.MAX_VALUE
                var bestDx = 0
                var bestDy = 0
                for (dy in -searchRadius..searchRadius) {
                    for (dx in -searchRadius..searchRadius) {
                        var sad = 0f
                        var samples = 0
                        for (py in 0 until blockSize step 2) {
                            val ay = (by + py).coerceIn(0, height - 1)
                            val y2 = (ay + dy).coerceIn(0, height - 1)
                            val rowA = ay * width
                            val rowB = y2 * width
                            for (px in 0 until blockSize step 2) {
                                val ax = (bx + px).coerceIn(0, width - 1)
                                val x2 = (ax + dx).coerceIn(0, width - 1)
                                sad += abs(frameA[rowA + ax] - frameB[rowB + x2])
                                samples++
                            }
                        }
                        if (samples > 0 && sad < bestSad) {
                            bestSad = sad
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }
                val yEnd = min(height, by + blockSize)
                val xEnd = min(width, bx + blockSize)
                for (y in by until yEnd) {
                    val row = y * width
                    for (x in bx until xEnd) {
                        vx[row + x] = bestDx.toFloat()
                        vy[row + x] = bestDy.toFloat()
                    }
                }
            }
        }
        return FlowField(width, height, vx, vy)
    }

    /** Synthesizes an intermediate ARGB frame at [t] (0..1) using bidirectional motion compensation. */
    fun interpolateFrameOpticalFlow(
        frameA: IntArray,
        frameB: IntArray,
        flowAB: FlowField,
        t: Float
    ): IntArray {
        val w = flowAB.width
        val h = flowAB.height
        val out = IntArray(w * h)
        val alpha = t.coerceIn(0f, 1f)
        val invA = 1f - alpha
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val dx = flowAB.vx[idx]
                val dy = flowAB.vy[idx]
                val ax = (x - dx * alpha).roundToInt().coerceIn(0, w - 1)
                val ay = (y - dy * alpha).roundToInt().coerceIn(0, h - 1)
                val bx = (x + dx * invA).roundToInt().coerceIn(0, w - 1)
                val by = (y + dy * invA).roundToInt().coerceIn(0, h - 1)
                val pA = frameA[ay * w + ax]
                val pB = frameB[by * w + bx]
                val a = (((pA ushr 24) and 0xFF) * invA + ((pB ushr 24) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                val r = (((pA ushr 16) and 0xFF) * invA + ((pB ushr 16) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                val g = (((pA ushr 8) and 0xFF) * invA + ((pB ushr 8) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                val b = ((pA and 0xFF) * invA + (pB and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                out[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    // -------------------------------------------------------------------------
    // 4. Corner Pin (Bilinear/Projective) & Mesh Warp / Liquify
    // -------------------------------------------------------------------------

    /** Maps unit square UV `(u, v)` to warped destination coordinates under [pin]. */
    fun mapCornerPin(pin: CornerPinSpec, u: Float, v: Float): Pair<Float, Float> {
        if (!pin.enabled || pin.isIdentity) return u to v
        val cu = u.coerceIn(0f, 1f)
        val cv = v.coerceIn(0f, 1f)
        val topX = pin.tlX + (pin.trX - pin.tlX) * cu
        val topY = pin.tlY + (pin.trY - pin.tlY) * cu
        val botX = pin.blX + (pin.brX - pin.blX) * cu
        val botY = pin.blY + (pin.brY - pin.blY) * cu
        return (topX + (botX - topX) * cv) to (topY + (botY - topY) * cv)
    }

    /** Applies one Liquify brush dab to [mesh] at normalized `(cx, cy)` with drag vector `(dragX, dragY)`. */
    fun applyLiquifyBrush(
        mesh: MeshWarpSpec,
        tool: LiquifyTool,
        cx: Float,
        cy: Float,
        dragX: Float,
        dragY: Float,
        radius: Float = 0.28f,
        strength: Float = 0.45f
    ): MeshWarpSpec {
        val n = mesh.gridSize.coerceIn(3, 9)
        val count = n * n
        val dxList = MutableList(count) { mesh.dxOffsets.getOrElse(it) { 0f } }
        val dyList = MutableList(count) { mesh.dyOffsets.getOrElse(it) { 0f } }
        val r = radius.coerceIn(0.08f, 0.75f)
        val s = strength.coerceIn(0.05f, 1f)

        for (gy in 0 until n) {
            val vy = gy.toFloat() / (n - 1).toFloat()
            for (gx in 0 until n) {
                val vx = gx.toFloat() / (n - 1).toFloat()
                val idx = gy * n + gx
                val ox = vx - cx
                val oy = vy - cy
                val dist = hypot(ox, oy)
                if (dist >= r) continue
                val falloff = (1f - dist / r).let { it * it }
                when (tool) {
                    LiquifyTool.PUSH -> {
                        dxList[idx] = (dxList[idx] + dragX * falloff * s).coerceIn(-0.45f, 0.45f)
                        dyList[idx] = (dyList[idx] + dragY * falloff * s).coerceIn(-0.45f, 0.45f)
                    }
                    LiquifyTool.PINCH -> {
                        dxList[idx] = (dxList[idx] - ox * falloff * s * 0.6f).coerceIn(-0.45f, 0.45f)
                        dyList[idx] = (dyList[idx] - oy * falloff * s * 0.6f).coerceIn(-0.45f, 0.45f)
                    }
                    LiquifyTool.BLOAT -> {
                        dxList[idx] = (dxList[idx] + ox * falloff * s * 0.6f).coerceIn(-0.45f, 0.45f)
                        dyList[idx] = (dyList[idx] + oy * falloff * s * 0.6f).coerceIn(-0.45f, 0.45f)
                    }
                    LiquifyTool.TWIRL -> {
                        val angle = falloff * s * 0.85f
                        val c = cos(angle)
                        val sn = sin(angle)
                        val rx = ox * c - oy * sn - ox
                        val ry = ox * sn + oy * c - oy
                        dxList[idx] = (dxList[idx] + rx).coerceIn(-0.45f, 0.45f)
                        dyList[idx] = (dyList[idx] + ry).coerceIn(-0.45f, 0.45f)
                    }
                }
            }
        }
        return mesh.copy(enabled = true, gridSize = n, dxOffsets = dxList, dyOffsets = dyList)
    }

    /** Samples bilinearly interpolated displacement `(dx, dy)` at `(u, v)` from [mesh]. */
    fun sampleMeshDisplacement(mesh: MeshWarpSpec, u: Float, v: Float): Pair<Float, Float> {
        if (!mesh.enabled || !mesh.hasDisplacement) return 0f to 0f
        val n = mesh.gridSize.coerceIn(3, 9)
        val fx = u.coerceIn(0f, 1f) * (n - 1)
        val fy = v.coerceIn(0f, 1f) * (n - 1)
        val x0 = floor(fx).toInt().coerceIn(0, n - 2)
        val y0 = floor(fy).toInt().coerceIn(0, n - 2)
        val tx = fx - x0
        val ty = fy - y0
        fun get(list: List<Float>, x: Int, y: Int): Float = list.getOrElse(y * n + x) { 0f }
        val dx = lerp2D(get(mesh.dxOffsets, x0, y0), get(mesh.dxOffsets, x0 + 1, y0), get(mesh.dxOffsets, x0, y0 + 1), get(mesh.dxOffsets, x0 + 1, y0 + 1), tx, ty)
        val dy = lerp2D(get(mesh.dyOffsets, x0, y0), get(mesh.dyOffsets, x0 + 1, y0), get(mesh.dyOffsets, x0, y0 + 1), get(mesh.dyOffsets, x0 + 1, y0 + 1), tx, ty)
        return dx to dy
    }

    private fun lerp2D(a: Float, b: Float, c: Float, d: Float, tx: Float, ty: Float): Float {
        val top = a + (b - a) * tx
        val bot = c + (d - c) * tx
        return top + (bot - top) * ty
    }

    // -------------------------------------------------------------------------
    // 5. Rotoscoping Brush / Feather / Choke / Hair Refinement
    // -------------------------------------------------------------------------

    /**
     * Combines an optional base alpha matte with manual [RotoRefinement] add/erase strokes,
     * applying edge choke, contrast curve, and hair softness.
     */
    fun applyRotoRefinement(
        baseMatte: FloatArray?,
        width: Int,
        height: Int,
        roto: RotoRefinement
    ): FloatArray {
        val out = FloatArray(width * height) { i -> baseMatte?.getOrNull(i)?.coerceIn(0f, 1f) ?: 1f }
        if (!roto.enabled) return out

        for (stroke in roto.strokes) {
            paintRotoStroke(out, width, height, stroke)
        }

        val chokeShift = roto.choke.coerceIn(-0.45f, 0.45f)
        val contrastGain = 1f + roto.edgeContrast.coerceIn(0f, 1f) * 3.5f
        val hairSoft = roto.hairSoftness.coerceIn(0f, 1f)
        for (i in out.indices) {
            var m = out[i] + chokeShift
            m = ((m - 0.5f) * contrastGain + 0.5f).coerceIn(0f, 1f)
            if (hairSoft > 0.05f && m in 0.02f..0.98f) {
                // Smooth cubic S-curve preserves delicate wispy alpha transitions
                val s = m * m * (3f - 2f * m)
                m = m + (s - m) * hairSoft * 0.6f
            }
            out[i] = m.coerceIn(0f, 1f)
        }
        return out
    }

    private fun paintRotoStroke(matte: FloatArray, width: Int, height: Int, stroke: RotoStroke) {
        if (stroke.points.isEmpty()) return
        val minDim = min(width, height).toFloat().coerceAtLeast(1f)
        val radPx = (stroke.radius.coerceIn(0.01f, 0.35f) * minDim).coerceAtLeast(1f)
        val innerR = radPx * (1f - stroke.feather.coerceIn(0f, 0.95f))
        val target = if (stroke.isAdd) 1f else 0f

        for (pt in stroke.points) {
            val cx = pt.x * width
            val cy = pt.y * height
            val x0 = (cx - radPx).toInt().coerceIn(0, width - 1)
            val x1 = (cx + radPx).toInt().coerceIn(0, width - 1)
            val y0 = (cy - radPx).toInt().coerceIn(0, height - 1)
            val y1 = (cy + radPx).toInt().coerceIn(0, height - 1)
            for (y in y0..y1) {
                val dy = y - cy
                val row = y * width
                for (x in x0..x1) {
                    val d = hypot(x - cx, dy)
                    if (d > radPx) continue
                    val w = if (d <= innerR) 1f else (1f - (d - innerR) / (radPx - innerR).coerceAtLeast(0.5f))
                    val idx = row + x
                    matte[idx] = (matte[idx] + (target - matte[idx]) * w.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 6. Camera Stabilization & Procedural Perlin Camera Shake
    // -------------------------------------------------------------------------

    /**
     * Smooths raw inter-frame jitter samples into corrective inverse translation/rotation deltas
     * plus the minimum auto-zoom factor needed to suppress exposed black edges.
     */
    fun buildStabilizationCurve(
        rawMotion: List<StabilizationSample>,
        smoothness: Float,
        autoZoomCrop: Boolean
    ): StabilizationSpec {
        if (rawMotion.isEmpty()) return StabilizationSpec(enabled = false, smoothness = smoothness, autoZoomCrop = autoZoomCrop)
        val sorted = rawMotion.sortedBy { it.timeOffsetMs }
        val alpha = (1f - smoothness.coerceIn(0.05f, 0.96f)).coerceIn(0.04f, 0.95f)
        var sx = sorted.first().dx
        var sy = sorted.first().dy
        var sr = sorted.first().rotDeg
        var maxShift = 0f
        val corrections = sorted.map { sample ->
            sx += (sample.dx - sx) * alpha
            sy += (sample.dy - sy) * alpha
            sr += (sample.rotDeg - sr) * alpha
            val corrX = (sx - sample.dx).coerceIn(-0.18f, 0.18f)
            val corrY = (sy - sample.dy).coerceIn(-0.18f, 0.18f)
            val corrR = (sr - sample.rotDeg).coerceIn(-12f, 12f)
            maxShift = max(maxShift, max(abs(corrX), abs(corrY)))
            StabilizationSample(sample.timeOffsetMs, corrX, corrY, corrR)
        }
        val zoom = if (autoZoomCrop) (1f + maxShift * 2.15f).coerceIn(1f, 1.45f) else 1f
        return StabilizationSpec(
            enabled = true,
            smoothness = smoothness.coerceIn(0f, 1f),
            autoZoomCrop = autoZoomCrop,
            computedZoom = zoom,
            samples = corrections
        )
    }

    /** Evaluates deterministic smooth procedural handheld camera shake at [timeSec]. */
    fun sampleCameraShake(timeSec: Float, intensity: Float, frequency: Float, rollAmount: Float): Triple<Float, Float, Float> {
        val amp = intensity.coerceIn(0f, 1f) * 0.045f
        val freq = 0.8f + frequency.coerceIn(0f, 1f) * 14f
        val t = timeSec * freq
        val nx = (sin(t * 1.13 + 0.4) * 0.55 + sin(t * 2.71 + 1.9) * 0.30 + sin(t * 5.07 + 3.2) * 0.15).toFloat()
        val ny = (cos(t * 0.97 + 1.1) * 0.55 + sin(t * 2.33 + 0.7) * 0.30 + cos(t * 4.61 + 2.8) * 0.15).toFloat()
        val nr = (sin(t * 0.83 + 2.2) * 0.65 + cos(t * 2.11 + 0.3) * 0.35).toFloat()
        return Triple(nx * amp, ny * amp, nr * rollAmount.coerceIn(0f, 1f) * 4.5f)
    }

    // -------------------------------------------------------------------------
    // 9. 3D Camera / Z-Depth Parallax Projection
    // -------------------------------------------------------------------------

    data class Projected3D(val offsetX: Float, val offsetY: Float, val scale: Float, val rotDeg: Float, val visible: Boolean)

    /**
     * Projects a layer's [transform] (including `zDepth`) through a sequence [VirtualCamera3D]
     * using perspective foreshortening so stacked layers exhibit genuine parallax.
     */
    fun project3DParallax(transform: ClipTransform, camera: VirtualCamera3D): Projected3D {
        if (!camera.enabled) {
            return Projected3D(transform.offsetX, transform.offsetY, transform.scale, transform.rotationDeg, true)
        }
        val fovRad = (camera.fovDeg.coerceIn(20f, 110f) * PI / 180.0).toFloat()
        val focal = 1f / kotlin.math.tan(fovRad * 0.5f).coerceAtLeast(0.15f)
        val relZ = (transform.zDepth - camera.posZ).coerceAtLeast(-focal * 0.7f)
        val denom = (focal + relZ).coerceAtLeast(0.25f)
        val perspScale = (focal / denom).coerceIn(0.2f, 4.5f)

        val yawShift = sin(camera.rotYDeg * PI / 180.0).toFloat() * transform.zDepth * 0.45f
        val pitchShift = sin(camera.rotXDeg * PI / 180.0).toFloat() * transform.zDepth * 0.45f
        val px = (transform.offsetX - camera.posX + yawShift) * perspScale
        val py = (transform.offsetY - camera.posY + pitchShift) * perspScale
        val effScale = (transform.scale * perspScale).coerceIn(0.15f, 4.5f)
        val effRot = transform.rotationDeg - camera.rotZDeg
        return Projected3D(px, py, effScale, effRot, denom > 0.25f)
    }
}
