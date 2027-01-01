package com.example.engine.scene3d

import com.example.engine.TransformMath
import com.example.model.MotionPathPlane
import com.example.model.MotionPathPoint
import com.example.model.MotionPathSpec
import com.example.model.MotionPathTemplateConfig
import com.example.model.MotionPathTemplateType
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class PathSample(
    val x: Float,
    val y: Float,
    val z: Float,
    val tangentX: Float,
    val tangentY: Float,
    val tangentZ: Float,
    /** Screen-space 2D heading in degrees for auto-orienting clips along the path. */
    val autoOrientDeg: Float
)

/**
 * Evaluates 2D/3D Catmull-Rom / cubic Bezier motion paths with arc-length progress mapping
 * and tangent-based auto-orientation.
 */
object MotionPathMath {

    fun evaluateAt(spec: MotionPathSpec?, rawProgress: Float): PathSample? {
        if (spec == null || !spec.enabled || spec.points.size < 2) return null
        val t = TransformMath.easedProgress(spec.ease, null, rawProgress.coerceIn(0f, 1f), null).coerceIn(0f, 1f)
        val pts = spec.points
        val segCount = if (spec.closed) pts.size else pts.size - 1
        if (segCount <= 0) return null

        val scaled = t * segCount
        val segIdx = scaled.toInt().coerceIn(0, segCount - 1)
        val localU = (scaled - segIdx).coerceIn(0f, 1f)

        val p1 = pts[segIdx]
        val p2 = pts[(segIdx + 1) % pts.size]
        val p0 = if (segIdx == 0) (if (spec.closed) pts.last() else p1) else pts[segIdx - 1]
        val p3 = if (segIdx + 2 < pts.size) pts[segIdx + 2] else (if (spec.closed) pts[(segIdx + 2) % pts.size] else p2)

        val hasHandles = hasExplicitHandle(p1, outHandle = true) || hasExplicitHandle(p2, outHandle = false)
        val pos: Vec3
        val tan: Vec3
        if (hasHandles) {
            val c0 = Vec3(p1.x, p1.y, p1.z)
            val c1 = Vec3(p1.x + p1.outX, p1.y + p1.outY, p1.z + p1.outZ)
            val c2 = Vec3(p2.x + p2.inX, p2.y + p2.inY, p2.z + p2.inZ)
            val c3 = Vec3(p2.x, p2.y, p2.z)
            pos = cubicBezier(c0, c1, c2, c3, localU)
            tan = cubicBezierDerivative(c0, c1, c2, c3, localU)
        } else {
            val v0 = Vec3(p0.x, p0.y, p0.z)
            val v1 = Vec3(p1.x, p1.y, p1.z)
            val v2 = Vec3(p2.x, p2.y, p2.z)
            val v3 = Vec3(p3.x, p3.y, p3.z)
            pos = catmullRom(v0, v1, v2, v3, localU)
            tan = catmullRomDerivative(v0, v1, v2, v3, localU)
        }

        val normTan = if (tan.lengthSq() > 1e-8f) tan.normalized() else Vec3.UnitX
        val headingDeg = (atan2(normTan.y.toDouble(), normTan.x.toDouble()) * 180.0 / PI).toFloat()
        return PathSample(
            x = pos.x,
            y = pos.y,
            z = pos.z,
            tangentX = normTan.x,
            tangentY = normTan.y,
            tangentZ = normTan.z,
            autoOrientDeg = headingDeg
        )
    }

    /**
     * Generates parametric motion path control points for common camera & object motion templates.
     * Returns `Pair(points, shouldClose)`.
     */
    fun generateTemplate(config: MotionPathTemplateConfig): Pair<List<MotionPathPoint>, Boolean> {
        val count = config.pointCount.coerceIn(2, 64)
        val rx = config.radiusX.coerceIn(0.05f, 3.0f)
        val ry = if (config.type == MotionPathTemplateType.CIRCLE) rx else config.radiusY.coerceIn(0.05f, 3.0f)
        val hz = config.heightZ.coerceIn(-2.0f, 2.0f)
        val startRad = config.startAngleDeg * PI / 180.0
        val sweepRad = (config.sweepDeg.coerceIn(15f, 720f)) * PI / 180.0
        val turns = config.turns.coerceIn(0.25f, 6.0f)

        fun mapPlane(a: Float, b: Float, lift: Float): MotionPathPoint = when (config.plane) {
            MotionPathPlane.XY -> MotionPathPoint(
                x = config.centerX + a,
                y = config.centerY + b,
                z = config.centerZ + lift
            )
            MotionPathPlane.XZ -> MotionPathPoint(
                x = config.centerX + a,
                y = config.centerY + lift,
                z = config.centerZ + b
            )
            MotionPathPlane.YZ -> MotionPathPoint(
                x = config.centerX + lift,
                y = config.centerY + a,
                z = config.centerZ + b
            )
        }

        return when (config.type) {
            MotionPathTemplateType.CIRCLE, MotionPathTemplateType.ELLIPSE -> {
                val n = count.coerceAtLeast(4)
                val pts = (0 until n).map { i ->
                    val ang = startRad + 2.0 * PI * i / n
                    mapPlane(rx * cos(ang).toFloat(), ry * sin(ang).toFloat(), hz)
                }
                pts to true
            }
            MotionPathTemplateType.ARC -> {
                val n = count.coerceAtLeast(3)
                val pts = (0 until n).map { i ->
                    val u = i.toFloat() / (n - 1).toFloat()
                    val ang = startRad + sweepRad * u
                    mapPlane(rx * cos(ang).toFloat(), ry * sin(ang).toFloat(), hz * u)
                }
                pts to false
            }
            MotionPathTemplateType.LINE -> {
                val n = count.coerceAtLeast(2)
                val pts = (0 until n).map { i ->
                    val u = i.toFloat() / (n - 1).toFloat()
                    val s = -1f + 2f * u
                    mapPlane(s * rx, 0f, hz * u)
                }
                pts to false
            }
            MotionPathTemplateType.FIGURE_8 -> {
                val n = count.coerceAtLeast(8)
                val pts = (0 until n).map { i ->
                    val t = startRad + 2.0 * PI * i / n
                    mapPlane(rx * sin(t).toFloat(), ry * sin(t).toFloat() * cos(t).toFloat() * 1.6f, hz)
                }
                pts to true
            }
            MotionPathTemplateType.SPIRAL -> {
                val n = count.coerceAtLeast(8)
                val pts = (0 until n).map { i ->
                    val u = i.toFloat() / (n - 1).toFloat()
                    val ang = startRad + 2.0 * PI * turns * u
                    mapPlane(rx * cos(ang).toFloat(), ry * sin(ang).toFloat(), hz * (u - 0.5f))
                }
                pts to false
            }
            MotionPathTemplateType.SQUARE -> {
                val pts = listOf(
                    mapPlane(-rx, -ry, hz),
                    mapPlane(rx, -ry, hz),
                    mapPlane(rx, ry, hz),
                    mapPlane(-rx, ry, hz)
                )
                pts to true
            }
        }
    }

    fun samplePolyline(spec: MotionPathSpec?, samplesPerSegment: Int = 18): List<Vec3> {
        if (spec == null || spec.points.size < 2) return emptyList()
        val segCount = if (spec.closed) spec.points.size else spec.points.size - 1
        val total = (segCount * samplesPerSegment.coerceAtLeast(4)).coerceAtLeast(2)
        return (0..total).mapNotNull { i ->
            val u = i.toFloat() / total.toFloat()
            val sample = evaluateAt(spec.copy(enabled = true), u) ?: return@mapNotNull null
            Vec3(sample.x, sample.y, sample.z)
        }
    }

    fun approximateLength(spec: MotionPathSpec?): Float {
        val pts = samplePolyline(spec, 14)
        var sum = 0f
        for (i in 1 until pts.size) {
            val d = pts[i] - pts[i - 1]
            sum += sqrt(d.lengthSq())
        }
        return sum
    }

    private fun hasExplicitHandle(p: MotionPathPoint, outHandle: Boolean): Boolean =
        if (outHandle) (p.outX != 0f || p.outY != 0f || p.outZ != 0f)
        else (p.inX != 0f || p.inY != 0f || p.inZ != 0f)

    private fun cubicBezier(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val u = 1f - t
        return p0 * (u * u * u) + p1 * (3f * u * u * t) + p2 * (3f * u * t * t) + p3 * (t * t * t)
    }

    private fun cubicBezierDerivative(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val u = 1f - t
        return (p1 - p0) * (3f * u * u) + (p2 - p1) * (6f * u * t) + (p3 - p2) * (3f * t * t)
    }

    private fun catmullRom(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val t2 = t * t
        val t3 = t2 * t
        return Vec3(
            x = 0.5f * ((2f * p1.x) + (-p0.x + p2.x) * t + (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 + (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3),
            y = 0.5f * ((2f * p1.y) + (-p0.y + p2.y) * t + (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 + (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3),
            z = 0.5f * ((2f * p1.z) + (-p0.z + p2.z) * t + (2f * p0.z - 5f * p1.z + 4f * p2.z - p3.z) * t2 + (-p0.z + 3f * p1.z - 3f * p2.z + p3.z) * t3)
        )
    }

    private fun catmullRomDerivative(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val t2 = t * t
        return Vec3(
            x = 0.5f * ((-p0.x + p2.x) + 2f * (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t + 3f * (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t2),
            y = 0.5f * ((-p0.y + p2.y) + 2f * (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t + 3f * (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t2),
            z = 0.5f * ((-p0.z + p2.z) + 2f * (2f * p0.z - 5f * p1.z + 4f * p2.z - p3.z) * t + 3f * (-p0.z + 3f * p1.z - 3f * p2.z + p3.z) * t2)
        )
    }
}
