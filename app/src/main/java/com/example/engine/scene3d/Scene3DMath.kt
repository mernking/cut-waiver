package com.example.engine.scene3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin 3D math library adhering strictly to the project's **Z-up** world convention:
 * - **X**: Left (-) / Right (+)
 * - **Y**: Back (-) / Front (+) depth
 * - **Z**: Down (-) / Up (+) vertical height
 */
data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun lengthSq(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSq())
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Zero
    }
    fun lerp(o: Vec3, t: Float): Vec3 = Vec3(
        x + (o.x - x) * t,
        y + (o.y - y) * t,
        z + (o.z - z) * t
    )

    companion object {
        val Zero = Vec3(0f, 0f, 0f)
        val UnitX = Vec3(1f, 0f, 0f) // Right
        val UnitY = Vec3(0f, 1f, 0f) // Front / Back depth
        val UnitZ = Vec3(0f, 0f, 1f) // Up
    }
}

data class Vec2(val x: Float = 0f, val y: Float = 0f)

/** Indexed triangle mesh with optional part ID for multi-part hierarchies. */
data class TriMesh(
    val vertices: FloatArray, // packed [x0, y0, z0, x1, y1, z1, ...]
    val normals: FloatArray,  // packed [nx0, ny0, nz0, ...]
    val indices: IntArray,    // packed triangles [i0, i1, i2, ...]
    val colorHex: Long = 0xFF60A5FA,
    val partId: String = "root"
) {
    val vertexCount: Int get() = vertices.size / 3
    val triangleCount: Int get() = indices.size / 3

    fun vertexAt(i: Int): Vec3 {
        val o = i * 3
        return Vec3(vertices[o], vertices[o + 1], vertices[o + 2])
    }

    fun normalAt(i: Int): Vec3 {
        val o = i * 3
        return Vec3(normals[o], normals[o + 1], normals[o + 2])
    }

    fun computeCenter(): Vec3 {
        val count = vertexCount
        if (count == 0) return Vec3.Zero
        var sx = 0f
        var sy = 0f
        var sz = 0f
        for (i in 0 until count) {
            val o = i * 3
            sx += vertices[o]
            sy += vertices[o + 1]
            sz += vertices[o + 2]
        }
        val inv = 1f / count
        return Vec3(sx * inv, sy * inv, sz * inv)
    }

    fun normalizedCopy(targetExtent: Float = 1.6f): TriMesh {
        val count = vertexCount
        if (count == 0) return this
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (i in 0 until count) {
            val o = i * 3
            val vx = vertices[o]
            val vy = vertices[o + 1]
            val vz = vertices[o + 2]
            if (vx < minX) minX = vx; if (vx > maxX) maxX = vx
            if (vy < minY) minY = vy; if (vy > maxY) maxY = vy
            if (vz < minZ) minZ = vz; if (vz > maxZ) maxZ = vz
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val span = maxOf(maxX - minX, maxY - minY, maxZ - minZ).coerceAtLeast(1e-5f)
        val scale = targetExtent / span
        val nv = FloatArray(vertices.size)
        for (i in 0 until count) {
            val o = i * 3
            nv[o] = (vertices[o] - cx) * scale
            nv[o + 1] = (vertices[o + 1] - cy) * scale
            nv[o + 2] = (vertices[o + 2] - cz) * scale
        }
        return copy(vertices = nv)
    }
}

/** Single 3D Gaussian splat primitive in Z-up world space. */
data class SplatPoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val scaleX: Float = 0.04f,
    val scaleY: Float = 0.04f,
    val scaleZ: Float = 0.04f,
    val colorArgb: Long = 0xFFFFFFFF,
    val opacity: Float = 0.85f
)

/** Column-major 4x4 transformation matrix. */
class Mat4(val m: FloatArray = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }) {

    operator fun times(o: Mat4): Mat4 {
        val r = FloatArray(16)
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                r[col * 4 + row] =
                    m[0 * 4 + row] * o.m[col * 4 + 0] +
                    m[1 * 4 + row] * o.m[col * 4 + 1] +
                    m[2 * 4 + row] * o.m[col * 4 + 2] +
                    m[3 * 4 + row] * o.m[col * 4 + 3]
            }
        }
        return Mat4(r)
    }

    fun transformPoint(v: Vec3): Vec3 {
        val x = m[0] * v.x + m[4] * v.y + m[8] * v.z + m[12]
        val y = m[1] * v.x + m[5] * v.y + m[9] * v.z + m[13]
        val z = m[2] * v.x + m[6] * v.y + m[10] * v.z + m[14]
        val w = m[3] * v.x + m[7] * v.y + m[11] * v.z + m[15]
        return if (kotlin.math.abs(w) > 1e-6f && w != 1f) Vec3(x / w, y / w, z / w) else Vec3(x, y, z)
    }

    fun transformVector(v: Vec3): Vec3 = Vec3(
        m[0] * v.x + m[4] * v.y + m[8] * v.z,
        m[1] * v.x + m[5] * v.y + m[9] * v.z,
        m[2] * v.x + m[6] * v.y + m[10] * v.z
    )

    data class Projected(val sx: Float, val sy: Float, val depth: Float, val w: Float, val visible: Boolean)

    fun projectToScreen(v: Vec3, width: Float, height: Float): Projected {
        val cx = m[0] * v.x + m[4] * v.y + m[8] * v.z + m[12]
        val cy = m[1] * v.x + m[5] * v.y + m[9] * v.z + m[13]
        val cz = m[2] * v.x + m[6] * v.y + m[10] * v.z + m[14]
        val cw = m[3] * v.x + m[7] * v.y + m[11] * v.z + m[15]
        if (cw <= 0.05f) return Projected(0f, 0f, Float.POSITIVE_INFINITY, cw, false)
        val ndcX = cx / cw
        val ndcY = cy / cw
        val ndcZ = cz / cw
        val sx = (ndcX * 0.5f + 0.5f) * width
        val sy = (0.5f - ndcY * 0.5f) * height
        return Projected(sx, sy, ndcZ, cw, ndcZ >= -1.05f && ndcZ <= 1.05f)
    }

    data class ClipCoord(val cx: Float, val cy: Float, val cz: Float, val cw: Float)

    fun transformClip(v: Vec3): ClipCoord = ClipCoord(
        cx = m[0] * v.x + m[4] * v.y + m[8] * v.z + m[12],
        cy = m[1] * v.x + m[5] * v.y + m[9] * v.z + m[13],
        cz = m[2] * v.x + m[6] * v.y + m[10] * v.z + m[14],
        cw = m[3] * v.x + m[7] * v.y + m[11] * v.z + m[15]
    )

    companion object {
        fun identity(): Mat4 = Mat4()

        fun translation(x: Float, y: Float, z: Float): Mat4 = Mat4().apply {
            m[12] = x; m[13] = y; m[14] = z
        }

        fun scale(sx: Float, sy: Float, sz: Float): Mat4 = Mat4().apply {
            m[0] = sx; m[5] = sy; m[10] = sz
        }

        fun rotationX(deg: Float): Mat4 {
            val r = deg * (PI / 180.0)
            val c = cos(r).toFloat()
            val s = sin(r).toFloat()
            return Mat4().apply {
                m[5] = c; m[6] = s
                m[9] = -s; m[10] = c
            }
        }

        fun rotationY(deg: Float): Mat4 {
            val r = deg * (PI / 180.0)
            val c = cos(r).toFloat()
            val s = sin(r).toFloat()
            return Mat4().apply {
                m[0] = c; m[2] = -s
                m[8] = s; m[10] = c
            }
        }

        fun rotationZ(deg: Float): Mat4 {
            val r = deg * (PI / 180.0)
            val c = cos(r).toFloat()
            val s = sin(r).toFloat()
            return Mat4().apply {
                m[0] = c; m[1] = s
                m[4] = -s; m[5] = c
            }
        }

        /**
         * Builds a right-handed Z-up model matrix:
         * Translate(X left/right, Y front/back, Z up/down) * Yaw(Z) * Roll(Y) * Pitch(X) * Scale.
         */
        fun modelZUp(
            posX: Float, posY: Float, posZ: Float,
            pitchXDeg: Float, rollYDeg: Float, yawZDeg: Float,
            scale: Float = 1f,
            scaleX: Float = 1f,
            scaleY: Float = 1f,
            scaleZ: Float = 1f
        ): Mat4 = translation(posX, posY, posZ) *
            rotationZ(yawZDeg) *
            rotationY(rollYDeg) *
            rotationX(pitchXDeg) *
            scale(scale * scaleX, scale * scaleY, scale * scaleZ)

        /**
         * Right-handed LookAt view matrix using **Z-up** world axis by default.
         * Camera looking from (0, -5, 1.5) toward (0, 0, 0) puts +X to the right,
         * +Y away/front into the scene, and +Z straight up on screen.
         */
        fun lookAtZUp(eye: Vec3, target: Vec3, up: Vec3 = Vec3.UnitZ, rollDeg: Float = 0f): Mat4 {
            val f = (target - eye).normalized().let { if (it.lengthSq() < 1e-6f) Vec3.UnitY else it }
            val safeUp = if (kotlin.math.abs(f.dot(up.normalized())) > 0.995f) Vec3.UnitY else up
            var s = f.cross(safeUp).normalized()
            var u = s.cross(f).normalized()
            if (kotlin.math.abs(rollDeg) > 0.01f) {
                val r = rollDeg * (PI / 180.0)
                val c = cos(r).toFloat()
                val sn = sin(r).toFloat()
                val s2 = s * c + u * sn
                val u2 = u * c - s * sn
                s = s2
                u = u2
            }
            return Mat4(
                floatArrayOf(
                    s.x, u.x, -f.x, 0f,
                    s.y, u.y, -f.y, 0f,
                    s.z, u.z, -f.z, 0f,
                    -s.dot(eye), -u.dot(eye), f.dot(eye), 1f
                )
            )
        }

        fun perspective(fovDeg: Float, aspect: Float, near: Float, far: Float): Mat4 =
            perspectiveWithShift(fovDeg, aspect, near, far, 0f, 0f)

        fun perspectiveWithShift(
            fovDeg: Float,
            aspect: Float,
            near: Float,
            far: Float,
            shiftX: Float = 0f,
            shiftY: Float = 0f
        ): Mat4 {
            val f = 1f / tan((fovDeg.coerceIn(5f, 140f) * PI / 360.0)).toFloat()
            val safeAspect = aspect.coerceAtLeast(0.05f)
            val safeNear = near.coerceAtLeast(0.01f)
            val safeFar = far.coerceAtLeast(safeNear + 1f)
            val nf = 1f / (safeNear - safeFar)
            return Mat4(
                floatArrayOf(
                    f / safeAspect, 0f, 0f, 0f,
                    0f, f, 0f, 0f,
                    shiftX.coerceIn(-0.6f, 0.6f) * 2f, shiftY.coerceIn(-0.6f, 0.6f) * 2f, (safeFar + safeNear) * nf, -1f,
                    0f, 0f, (2f * safeFar * safeNear) * nf, 0f
                )
            )
        }

        fun ortho(left: Float, right: Float, bottom: Float, top: Float, near: Float, far: Float): Mat4 {
            val rl = (right - left).takeIf { kotlin.math.abs(it) > 1e-5f } ?: 1f
            val tb = (top - bottom).takeIf { kotlin.math.abs(it) > 1e-5f } ?: 1f
            val fn = (far - near).takeIf { kotlin.math.abs(it) > 1e-5f } ?: 1f
            return Mat4(
                floatArrayOf(
                    2f / rl, 0f, 0f, 0f,
                    0f, 2f / tb, 0f, 0f,
                    0f, 0f, -2f / fn, 0f,
                    -(right + left) / rl, -(top + bottom) / tb, -(far + near) / fn, 1f
                )
            )
        }
    }
}

/** Recomputes smooth vertex normals from indexed triangles, welding vertices at identical spatial coordinates when [weldByPosition] is true. */
fun computeSmoothNormals(vertices: FloatArray, indices: IntArray, weldByPosition: Boolean = true): FloatArray {
    val normals = FloatArray(vertices.size)
    if (vertices.isEmpty() || indices.isEmpty()) return normals

    if (!weldByPosition) {
        var i = 0
        while (i + 2 < indices.size) {
            val i0 = indices[i] * 3
            val i1 = indices[i + 1] * 3
            val i2 = indices[i + 2] * 3
            if (i0 + 2 < vertices.size && i1 + 2 < vertices.size && i2 + 2 < vertices.size) {
                val v0 = Vec3(vertices[i0], vertices[i0 + 1], vertices[i0 + 2])
                val v1 = Vec3(vertices[i1], vertices[i1 + 1], vertices[i1 + 2])
                val v2 = Vec3(vertices[i2], vertices[i2 + 1], vertices[i2 + 2])
                val n = (v1 - v0).cross(v2 - v0)
                normals[i0] += n.x; normals[i0 + 1] += n.y; normals[i0 + 2] += n.z
                normals[i1] += n.x; normals[i1 + 1] += n.y; normals[i1 + 2] += n.z
                normals[i2] += n.x; normals[i2 + 1] += n.y; normals[i2 + 2] += n.z
            }
            i += 3
        }
        var v = 0
        while (v + 2 < normals.size) {
            val len = sqrt(normals[v] * normals[v] + normals[v + 1] * normals[v + 1] + normals[v + 2] * normals[v + 2])
            if (len > 1e-6f) {
                normals[v] /= len; normals[v + 1] /= len; normals[v + 2] /= len
            } else {
                normals[v + 2] = 1f
            }
            v += 3
        }
        return normals
    }

    data class PosKey(val x: Int, val y: Int, val z: Int)
    fun toKey(vx: Float, vy: Float, vz: Float): PosKey =
        PosKey((vx * 1000f).roundToInt(), (vy * 1000f).roundToInt(), (vz * 1000f).roundToInt())

    val posAccumulator = HashMap<PosKey, Vec3>()

    var i = 0
    while (i + 2 < indices.size) {
        val i0 = indices[i] * 3
        val i1 = indices[i + 1] * 3
        val i2 = indices[i + 2] * 3
        if (i0 + 2 < vertices.size && i1 + 2 < vertices.size && i2 + 2 < vertices.size) {
            val v0 = Vec3(vertices[i0], vertices[i0 + 1], vertices[i0 + 2])
            val v1 = Vec3(vertices[i1], vertices[i1 + 1], vertices[i1 + 2])
            val v2 = Vec3(vertices[i2], vertices[i2 + 1], vertices[i2 + 2])
            val n = (v1 - v0).cross(v2 - v0)
            if (n.lengthSq() > 1e-8f) {
                val k0 = toKey(v0.x, v0.y, v0.z)
                val k1 = toKey(v1.x, v1.y, v1.z)
                val k2 = toKey(v2.x, v2.y, v2.z)
                posAccumulator[k0] = (posAccumulator[k0] ?: Vec3.Zero) + n
                posAccumulator[k1] = (posAccumulator[k1] ?: Vec3.Zero) + n
                posAccumulator[k2] = (posAccumulator[k2] ?: Vec3.Zero) + n
            }
        }
        i += 3
    }

    var v = 0
    while (v + 2 < vertices.size) {
        val k = toKey(vertices[v], vertices[v + 1], vertices[v + 2])
        val accum = posAccumulator[k]
        if (accum != null && accum.lengthSq() > 1e-8f) {
            val un = accum.normalized()
            normals[v] = un.x
            normals[v + 1] = un.y
            normals[v + 2] = un.z
        } else {
            normals[v] = 0f
            normals[v + 1] = 0f
            normals[v + 2] = 1f
        }
        v += 3
    }
    return normals
}
