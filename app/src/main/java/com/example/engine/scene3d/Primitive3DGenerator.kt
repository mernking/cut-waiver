package com.example.engine.scene3d

import com.example.model.Primitive3DType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural 3D primitive mesh generators using the app's **Z-up** world space:
 * X = Left/Right, Y = Front/Back depth, Z = Up/Down height.
 */
object Primitive3DGenerator {

    fun generate(spec: com.example.model.Object3DSpec): TriMesh {
        val sx = spec.sizeX.coerceIn(0.05f, 20f)
        val sy = spec.sizeY.coerceIn(0.05f, 20f)
        val sz = spec.sizeZ.coerceIn(0.05f, 20f)
        val rad = spec.radius.coerceIn(0.05f, 15f)
        val inner = spec.innerRadius.coerceIn(0.02f, rad.coerceAtLeast(0.05f) * 0.95f)
        val h = spec.height.coerceIn(0.05f, 20f)
        val rSeg = spec.radialSegments.coerceIn(6, 64)
        val hSeg = spec.heightSegments.coerceIn(4, 40)
        return when (spec.primitive) {
            Primitive3DType.CUBE -> box(sx, sy, sz, spec.colorHex)
            Primitive3DType.SPHERE -> sphere(rad, rSeg, hSeg, spec.colorHex)
            Primitive3DType.CYLINDER -> cylinder(rad, h, rSeg, spec.colorHex)
            Primitive3DType.CONE -> cone(rad, h, rSeg, spec.colorHex)
            Primitive3DType.TORUS -> torus(rad, inner, rSeg, hSeg, spec.colorHex)
            Primitive3DType.PLANE -> plane(sx, sy, spec.colorHex)
            Primitive3DType.PYRAMID -> pyramid(rad, h, spec.colorHex)
            Primitive3DType.CAPSULE -> capsule(rad, h, rSeg, (hSeg / 2).coerceIn(3, 14), spec.colorHex)
            Primitive3DType.IMPORTED -> box(sx, sy, sz, spec.colorHex)
        }
    }

    fun generate(type: Primitive3DType, colorHex: Long = 0xFF60A5FA): TriMesh = when (type) {
        Primitive3DType.CUBE -> cube(1.0f, colorHex)
        Primitive3DType.SPHERE -> sphere(0.62f, 20, 14, colorHex)
        Primitive3DType.CYLINDER -> cylinder(0.48f, 1.15f, 24, colorHex)
        Primitive3DType.CONE -> cone(0.55f, 1.2f, 24, colorHex)
        Primitive3DType.TORUS -> torus(0.52f, 0.2f, 28, 14, colorHex)
        Primitive3DType.PLANE -> plane(1.4f, 1.4f, colorHex)
        Primitive3DType.PYRAMID -> pyramid(0.65f, 1.1f, colorHex)
        Primitive3DType.CAPSULE -> capsule(0.36f, 0.65f, 18, 10, colorHex)
        Primitive3DType.IMPORTED -> cube(1.0f, colorHex)
    }

    fun cube(size: Float = 1f, colorHex: Long = 0xFF60A5FA): TriMesh = box(size, size, size, colorHex)

    fun box(sizeX: Float = 1f, sizeY: Float = 1f, sizeZ: Float = 1f, colorHex: Long = 0xFF60A5FA): TriMesh {
        val hx = sizeX * 0.5f
        val hy = sizeY * 0.5f
        val hz = sizeZ * 0.5f
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        fun face(a: Vec3, b: Vec3, c: Vec3, d: Vec3, n: Vec3) {
            val base = verts.size / 3
            for (v in listOf(a, b, c, d)) {
                verts.add(v.x); verts.add(v.y); verts.add(v.z)
                norms.add(n.x); norms.add(n.y); norms.add(n.z)
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }
        // +Z top, -Z bottom, +Y front, -Y back, +X right, -X left
        face(Vec3(-hx, -hy, hz), Vec3(hx, -hy, hz), Vec3(hx, hy, hz), Vec3(-hx, hy, hz), Vec3(0f, 0f, 1f))
        face(Vec3(-hx, hy, -hz), Vec3(hx, hy, -hz), Vec3(hx, -hy, -hz), Vec3(-hx, -hy, -hz), Vec3(0f, 0f, -1f))
        face(Vec3(hx, hy, -hz), Vec3(-hx, hy, -hz), Vec3(-hx, hy, hz), Vec3(hx, hy, hz), Vec3(0f, 1f, 0f))
        face(Vec3(-hx, -hy, -hz), Vec3(hx, -hy, -hz), Vec3(hx, -hy, hz), Vec3(-hx, -hy, hz), Vec3(0f, -1f, 0f))
        face(Vec3(hx, -hy, -hz), Vec3(hx, hy, -hz), Vec3(hx, hy, hz), Vec3(hx, -hy, hz), Vec3(1f, 0f, 0f))
        face(Vec3(-hx, hy, -hz), Vec3(-hx, -hy, -hz), Vec3(-hx, -hy, hz), Vec3(-hx, hy, hz), Vec3(-1f, 0f, 0f))
        return TriMesh(verts.toFloatArray(), norms.toFloatArray(), idx.toIntArray(), colorHex)
    }

    fun sphere(radius: Float = 0.62f, slices: Int = 20, stacks: Int = 14, colorHex: Long = 0xFF60A5FA): TriMesh {
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (st in 0..stacks) {
            val phi = -PI * 0.5 + PI * st / stacks
            val cz = sin(phi).toFloat()
            val cr = cos(phi).toFloat()
            for (sl in 0..slices) {
                val theta = 2.0 * PI * sl / slices
                val nx = cr * cos(theta).toFloat()
                val ny = cr * sin(theta).toFloat()
                val nz = cz
                verts.add(nx * radius); verts.add(ny * radius); verts.add(nz * radius)
                norms.add(nx); norms.add(ny); norms.add(nz)
            }
        }
        val row = slices + 1
        for (st in 0 until stacks) {
            for (sl in 0 until slices) {
                val a = st * row + sl
                val b = a + 1
                val c = (st + 1) * row + sl
                val d = c + 1
                idx.add(a); idx.add(b); idx.add(d)
                idx.add(a); idx.add(d); idx.add(c)
            }
        }
        return TriMesh(verts.toFloatArray(), norms.toFloatArray(), idx.toIntArray(), colorHex)
    }

    fun cylinder(radius: Float = 0.48f, height: Float = 1.15f, segments: Int = 24, colorHex: Long = 0xFF60A5FA): TriMesh {
        val hh = height * 0.5f
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        // Side wall
        val sideStart = 0
        for (i in 0..segments) {
            val theta = 2.0 * PI * i / segments
            val nx = cos(theta).toFloat()
            val ny = sin(theta).toFloat()
            verts.add(nx * radius); verts.add(ny * radius); verts.add(-hh)
            norms.add(nx); norms.add(ny); norms.add(0f)
            verts.add(nx * radius); verts.add(ny * radius); verts.add(hh)
            norms.add(nx); norms.add(ny); norms.add(0f)
        }
        for (i in 0 until segments) {
            val a = sideStart + i * 2
            val b = a + 1
            val c = a + 2
            val d = a + 3
            idx.add(a); idx.add(c); idx.add(d)
            idx.add(a); idx.add(d); idx.add(b)
        }
        // Top cap (+Z)
        val topCenter = verts.size / 3
        verts.add(0f); verts.add(0f); verts.add(hh); norms.add(0f); norms.add(0f); norms.add(1f)
        for (i in 0..segments) {
            val theta = 2.0 * PI * i / segments
            verts.add(cos(theta).toFloat() * radius); verts.add(sin(theta).toFloat() * radius); verts.add(hh)
            norms.add(0f); norms.add(0f); norms.add(1f)
        }
        for (i in 0 until segments) {
            idx.add(topCenter); idx.add(topCenter + 1 + i); idx.add(topCenter + 2 + i)
        }
        // Bottom cap (-Z)
        val botCenter = verts.size / 3
        verts.add(0f); verts.add(0f); verts.add(-hh); norms.add(0f); norms.add(0f); norms.add(-1f)
        for (i in 0..segments) {
            val theta = 2.0 * PI * i / segments
            verts.add(cos(theta).toFloat() * radius); verts.add(sin(theta).toFloat() * radius); verts.add(-hh)
            norms.add(0f); norms.add(0f); norms.add(-1f)
        }
        for (i in 0 until segments) {
            idx.add(botCenter); idx.add(botCenter + 2 + i); idx.add(botCenter + 1 + i)
        }
        return TriMesh(verts.toFloatArray(), norms.toFloatArray(), idx.toIntArray(), colorHex)
    }

    fun cone(radius: Float = 0.55f, height: Float = 1.2f, segments: Int = 24, colorHex: Long = 0xFF60A5FA): TriMesh {
        val hh = height * 0.5f
        val verts = ArrayList<Float>()
        val idx = ArrayList<Int>()
        verts.add(0f); verts.add(0f); verts.add(hh) // apex = 0
        for (i in 0 until segments) {
            val theta = 2.0 * PI * i / segments
            verts.add(cos(theta).toFloat() * radius); verts.add(sin(theta).toFloat() * radius); verts.add(-hh)
        }
        val baseCenter = 1 + segments
        verts.add(0f); verts.add(0f); verts.add(-hh)
        for (i in 0 until segments) {
            val cur = 1 + i
            val nxt = 1 + ((i + 1) % segments)
            idx.add(0); idx.add(cur); idx.add(nxt)
            idx.add(baseCenter); idx.add(nxt); idx.add(cur)
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        return TriMesh(vArr, computeSmoothNormals(vArr, iArr), iArr, colorHex)
    }

    fun torus(majorR: Float = 0.52f, minorR: Float = 0.2f, majorSeg: Int = 28, minorSeg: Int = 14, colorHex: Long = 0xFF60A5FA): TriMesh {
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0..majorSeg) {
            val u = 2.0 * PI * i / majorSeg
            val cu = cos(u).toFloat()
            val su = sin(u).toFloat()
            for (j in 0..minorSeg) {
                val v = 2.0 * PI * j / minorSeg
                val cv = cos(v).toFloat()
                val sv = sin(v).toFloat()
                val r = majorR + minorR * cv
                verts.add(r * cu); verts.add(r * su); verts.add(minorR * sv)
                norms.add(cv * cu); norms.add(cv * su); norms.add(sv)
            }
        }
        val row = minorSeg + 1
        for (i in 0 until majorSeg) {
            for (j in 0 until minorSeg) {
                val a = i * row + j
                val b = a + 1
                val c = (i + 1) * row + j
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(d)
                idx.add(a); idx.add(d); idx.add(b)
            }
        }
        return TriMesh(verts.toFloatArray(), norms.toFloatArray(), idx.toIntArray(), colorHex)
    }

    fun plane(width: Float = 1.4f, depth: Float = 1.4f, colorHex: Long = 0xFF60A5FA): TriMesh {
        val hw = width * 0.5f
        val hd = depth * 0.5f
        val v = floatArrayOf(
            -hw, -hd, 0f,
            hw, -hd, 0f,
            hw, hd, 0f,
            -hw, hd, 0f
        )
        val n = floatArrayOf(
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f,
            0f, 0f, 1f
        )
        val i = intArrayOf(0, 1, 2, 0, 2, 3)
        return TriMesh(v, n, i, colorHex)
    }

    fun pyramid(halfBase: Float = 0.65f, height: Float = 1.1f, colorHex: Long = 0xFF60A5FA): TriMesh {
        val hh = height * 0.5f
        val v = floatArrayOf(
            0f, 0f, hh,             // 0 apex
            -halfBase, -halfBase, -hh, // 1
            halfBase, -halfBase, -hh,  // 2
            halfBase, halfBase, -hh,   // 3
            -halfBase, halfBase, -hh   // 4
        )
        val i = intArrayOf(
            0, 1, 2,
            0, 2, 3,
            0, 3, 4,
            0, 4, 1,
            1, 4, 3,
            1, 3, 2
        )
        return TriMesh(v, computeSmoothNormals(v, i), i, colorHex)
    }

    fun capsule(radius: Float = 0.36f, cylinderHeight: Float = 0.65f, slices: Int = 18, ringsPerCap: Int = 6, colorHex: Long = 0xFF60A5FA): TriMesh {
        val hh = cylinderHeight * 0.5f
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val totalRings = ringsPerCap * 2 + 1
        for (r in 0..totalRings) {
            val isTop = r > ringsPerCap
            val phi = if (!isTop) {
                -PI * 0.5 + (PI * 0.5) * r / ringsPerCap
            } else {
                (PI * 0.5) * (r - ringsPerCap - 1) / ringsPerCap
            }
            val zOff = if (isTop) hh else -hh
            val nz = sin(phi).toFloat()
            val cr = cos(phi).toFloat()
            for (s in 0..slices) {
                val theta = 2.0 * PI * s / slices
                val nx = cr * cos(theta).toFloat()
                val ny = cr * sin(theta).toFloat()
                verts.add(nx * radius); verts.add(ny * radius); verts.add(nz * radius + zOff)
                norms.add(nx); norms.add(ny); norms.add(nz)
            }
        }
        val row = slices + 1
        for (r in 0 until totalRings) {
            for (s in 0 until slices) {
                val a = r * row + s
                val b = a + 1
                val c = (r + 1) * row + s
                val d = c + 1
                idx.add(a); idx.add(c); idx.add(d)
                idx.add(a); idx.add(d); idx.add(b)
            }
        }
        return TriMesh(verts.toFloatArray(), norms.toFloatArray(), idx.toIntArray(), colorHex)
    }
}
