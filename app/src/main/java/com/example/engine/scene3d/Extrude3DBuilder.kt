package com.example.engine.scene3d

import com.example.model.ShapeType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 3D extrusion mesh generator for **Text, Captions, Shapes, and Images**.
 *
 * Uses the app's **Z-up** world space:
 * - Local X = Left (-) / Right (+)
 * - Local Y = Depth (-halfDepth = front facing default camera, +halfDepth = back)
 * - Local Z = Down (-) / Up (+)
 */
object Extrude3DBuilder {

    /**
     * Generates a closed 3D side-wall (+ optional front/back bevel lip) mesh for a vector [ShapeType].
     * Front & back caps remain textured quads placed at `-depth/2` and `+depth/2` so gradients,
     * borders, and sharp fills stay razor-crisp while edges are genuinely lit 3D geometry.
     */
    fun buildShapeExtrusion(
        shapeType: ShapeType,
        halfW: Float,
        halfH: Float,
        depth: Float,
        bevel: Float = 0.03f,
        sides: Int = 6,
        cornerRadius: Float = 0.16f,
        sideColorHex: Long = 0xFF94A3B8,
        shadeSmooth: Boolean = true
    ): TriMesh {
        val contour = buildShapeContour(shapeType, halfW, halfH, sides, cornerRadius)
        return buildPolygonExtrusion(
            contourXZ = contour,
            depth = depth,
            bevel = bevel,
            sideColorHex = sideColorHex,
            shadeSmooth = shadeSmooth
        )
    }

    /** Builds a 2D closed CCW contour in local XZ plane for any [ShapeType]. */
    fun buildShapeContour(
        shapeType: ShapeType,
        halfW: Float,
        halfH: Float,
        sides: Int = 6,
        cornerRadius: Float = 0.16f
    ): List<Vec2> {
        val hw = halfW.coerceAtLeast(0.05f)
        val hh = halfH.coerceAtLeast(0.05f)
        return when (shapeType) {
            ShapeType.RECTANGLE -> listOf(
                Vec2(-hw, -hh), Vec2(hw, -hh), Vec2(hw, hh), Vec2(-hw, hh)
            )
            ShapeType.ROUNDED_RECT, ShapeType.CALLOUT -> {
                val r = min(hw, hh) * cornerRadius.coerceIn(0.05f, 0.45f)
                roundedRectContour(hw, hh, r, segsPerCorner = 4)
            }
            ShapeType.CIRCLE -> {
                val r = min(hw, hh)
                ellipseContour(r, r, 32)
            }
            ShapeType.ELLIPSE -> ellipseContour(hw, hh, 32)
            ShapeType.TRIANGLE -> listOf(
                Vec2(0f, hh), Vec2(-hw, -hh), Vec2(hw, -hh)
            )
            ShapeType.POLYGON -> {
                val n = sides.coerceIn(3, 12)
                List(n) { i ->
                    val a = PI * 0.5 + 2.0 * PI * i / n
                    Vec2((cos(a) * hw).toFloat(), (sin(a) * hh).toFloat())
                }
            }
            ShapeType.STAR -> {
                val points = sides.coerceIn(4, 12)
                val total = points * 2
                List(total) { i ->
                    val rScale = if (i % 2 == 0) 1.0f else 0.44f
                    val a = PI * 0.5 + 2.0 * PI * i / total
                    Vec2((cos(a) * hw * rScale).toFloat(), (sin(a) * hh * rScale).toFloat())
                }
            }
            ShapeType.ARROW -> listOf(
                Vec2(-hw, -hh * 0.36f),
                Vec2(hw * 0.18f, -hh * 0.36f),
                Vec2(hw * 0.18f, -hh * 0.85f),
                Vec2(hw, 0f),
                Vec2(hw * 0.18f, hh * 0.85f),
                Vec2(hw * 0.18f, hh * 0.36f),
                Vec2(-hw, hh * 0.36f)
            )
            ShapeType.HEART -> List(28) { i ->
                val t = (2.0 * PI * i / 28.0)
                val x = 16.0 * sin(t) * sin(t) * sin(t)
                val y = 13.0 * cos(t) - 5.0 * cos(2.0 * t) - 2.0 * cos(3.0 * t) - cos(4.0 * t)
                Vec2((x / 16.0 * hw).toFloat(), ((y + 1.5) / 16.0 * hh).toFloat())
            }
            ShapeType.LINE -> {
                val thinH = max(hh * 0.14f, 0.03f)
                listOf(Vec2(-hw, -thinH), Vec2(hw, -thinH), Vec2(hw, thinH), Vec2(-hw, thinH))
            }
        }
    }

    /**
     * Extrudes an arbitrary closed 2D XZ polygon along local Y from `-depth/2` to `+depth/2`
     * with flat-shaded outward-normal side walls and optional chamfered bevel rings.
     */
    fun buildPolygonExtrusion(
        contourXZ: List<Vec2>,
        depth: Float,
        bevel: Float = 0.03f,
        sideColorHex: Long = 0xFF94A3B8,
        shadeSmooth: Boolean = true
    ): TriMesh {
        if (contourXZ.size < 3) return buildSolidSlab(0.5f, 0.5f, depth, sideColorHex, shadeSmooth)
        val halfD = depth.coerceIn(0.01f, 4f) * 0.5f
        val safeBevel = bevel.coerceIn(0f, halfD * 0.45f)
        val n = contourXZ.size

        // Compute signed area to orient outward normals consistently
        var area2 = 0f
        for (i in 0 until n) {
            val a = contourXZ[i]
            val b = contourXZ[(i + 1) % n]
            area2 += (a.x * b.y - b.x * a.y)
        }
        val windingSign = if (area2 >= 0f) 1f else -1f

        // Build centroid for subtle inward bevel shrinking
        var cx = 0f; var cz = 0f
        for (p in contourXZ) { cx += p.x; cz += p.y }
        cx /= n; cz /= n

        fun bevelRing(scaleShrink: Float): List<Vec2> = contourXZ.map { p ->
            Vec2(cx + (p.x - cx) * scaleShrink, cz + (p.y - cz) * scaleShrink)
        }

        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()

        fun addQuad(
            a: Vec3, b: Vec3, c: Vec3, d: Vec3,
            normal: Vec3
        ) {
            val base = verts.size / 3
            for (v in arrayOf(a, b, c, d)) {
                verts.add(v.x); verts.add(v.y); verts.add(v.z)
                norms.add(normal.x); norms.add(normal.y); norms.add(normal.z)
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }

        fun connectRings(ringA: List<Vec2>, yA: Float, ringB: List<Vec2>, yB: Float, tiltNormalY: Float) {
            for (i in 0 until n) {
                val j = (i + 1) % n
                val a0 = ringA[i]
                val a1 = ringA[j]
                val b0 = ringB[i]
                val b1 = ringB[j]
                val ex = a1.x - a0.x
                val ez = a1.y - a0.y
                var nx = ez * windingSign
                var nz = -ex * windingSign
                val len = sqrt(nx * nx + nz * nz).coerceAtLeast(1e-5f)
                nx /= len; nz /= len
                val norm = Vec3(nx, tiltNormalY, nz).normalized()
                addQuad(
                    Vec3(a0.x, yA, a0.y),
                    Vec3(a1.x, yA, a1.y),
                    Vec3(b1.x, yB, b1.y),
                    Vec3(b0.x, yB, b0.y),
                    norm
                )
            }
        }

        if (safeBevel > 0.004f) {
            val shrink = (1f - (safeBevel * 0.25f)).coerceIn(0.84f, 0.99f)
            val frontRim = bevelRing(shrink)
            val coreRing = contourXZ
            val backRim = frontRim
            connectRings(frontRim, -halfD, coreRing, -halfD + safeBevel, -0.55f)
            connectRings(coreRing, -halfD + safeBevel, coreRing, halfD - safeBevel, 0f)
            connectRings(coreRing, halfD - safeBevel, backRim, halfD, 0.55f)
        } else {
            connectRings(contourXZ, -halfD, contourXZ, halfD, 0f)
        }

        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        val normalArr = if (shadeSmooth) {
            computeSmoothNormals(vArr, iArr, weldByPosition = true)
        } else {
            norms.toFloatArray()
        }
        return TriMesh(
            vertices = vArr,
            normals = normalArr,
            indices = iArr,
            colorHex = sideColorHex,
            partId = "extrude_shape"
        )
    }

    /** Fast 4-wall + back/front solid 3D slab for opaque rectangular images or videos. */
    fun buildSolidSlab(
        halfW: Float,
        halfH: Float,
        depth: Float,
        sideColorHex: Long = 0xFF94A3B8,
        shadeSmooth: Boolean = true
    ): TriMesh {
        val hw = halfW.coerceAtLeast(0.05f)
        val hh = halfH.coerceAtLeast(0.05f)
        val hd = depth.coerceIn(0.01f, 4f) * 0.5f
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        fun addFace(a: Vec3, b: Vec3, c: Vec3, d: Vec3, n: Vec3) {
            val base = verts.size / 3
            for (v in arrayOf(a, b, c, d)) {
                verts.add(v.x); verts.add(v.y); verts.add(v.z)
                norms.add(n.x); norms.add(n.y); norms.add(n.z)
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }
        // Top (+Z), Bottom (-Z), Right (+X), Left (-X)
        addFace(Vec3(-hw, -hd, hh), Vec3(hw, -hd, hh), Vec3(hw, hd, hh), Vec3(-hw, hd, hh), Vec3(0f, 0f, 1f))
        addFace(Vec3(-hw, hd, -hh), Vec3(hw, hd, -hh), Vec3(hw, -hd, -hh), Vec3(-hw, -hd, -hh), Vec3(0f, 0f, -1f))
        addFace(Vec3(hw, -hd, -hh), Vec3(hw, hd, -hh), Vec3(hw, hd, hh), Vec3(hw, -hd, hh), Vec3(1f, 0f, 0f))
        addFace(Vec3(-hw, hd, -hh), Vec3(-hw, -hd, -hh), Vec3(-hw, -hd, hh), Vec3(-hw, hd, hh), Vec3(-1f, 0f, 0f))
        // Solid interior back & front cap fill for shadow casting / silhouette completeness
        addFace(Vec3(-hw, hd, -hh), Vec3(-hw, hd, hh), Vec3(hw, hd, hh), Vec3(hw, hd, -hh), Vec3(0f, 1f, 0f))
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        val normalArr = if (shadeSmooth) {
            computeSmoothNormals(vArr, iArr, weldByPosition = true)
        } else {
            norms.toFloatArray()
        }
        return TriMesh(
            vertices = vArr,
            normals = normalArr,
            indices = iArr,
            colorHex = sideColorHex,
            partId = "extrude_slab"
        )
    }

    /**
     * Generates a genuine lit 3D extruded mesh from any ARGB image/text/logo alpha mask!
     * - Opaque images (like photos or video frames) emit a super-fast 3D solid slab.
     * - Transparent textures (Text, Captions, PNG cutouts, Shapes) emit exact outward-normal
     *   3D side walls around every visible letter stroke / cutout contour cell.
     * - When [matchFrontColor] is true, computes a darkened accent shade from the visible front pixels
     *   so extruded edges harmonize naturally with the graphic.
     */
    fun buildExtrudedMeshFromAlphaMask(
        argbPixels: IntArray,
        texWidth: Int,
        texHeight: Int,
        halfW: Float,
        halfH: Float,
        depth: Float,
        bevel: Float = 0.03f,
        sideColorHex: Long = 0xFF94A3B8,
        matchFrontColor: Boolean = true,
        maxGrid: Int = 52,
        shadeSmooth: Boolean = true
    ): TriMesh {
        if (texWidth <= 0 || texHeight <= 0 || argbPixels.isEmpty()) {
            return buildSolidSlab(halfW, halfH, depth, sideColorHex, shadeSmooth)
        }
        val aspect = texWidth.toFloat() / texHeight.toFloat()
        val gw: Int
        val gh: Int
        if (aspect >= 1f) {
            gw = maxGrid.coerceIn(12, 72)
            gh = (gw / aspect).toInt().coerceIn(8, maxGrid)
        } else {
            gh = maxGrid.coerceIn(12, 72)
            gw = (gh * aspect).toInt().coerceIn(8, maxGrid)
        }

        val solid = BooleanArray(gw * gh)
        var solidCount = 0
        var sumR = 0L; var sumG = 0L; var sumB = 0L
        for (gy in 0 until gh) {
            val y0 = (gy * texHeight) / gh
            val y1 = max(y0 + 1, ((gy + 1) * texHeight) / gh).coerceAtMost(texHeight)
            for (gx in 0 until gw) {
                val x0 = (gx * texWidth) / gw
                val x1 = max(x0 + 1, ((gx + 1) * texWidth) / gw).coerceAtMost(texWidth)
                var maxA = 0
                var bestPx = 0
                for (sy in y0 until y1 step max(1, (y1 - y0) / 3)) {
                    val row = sy * texWidth
                    for (sx in x0 until x1 step max(1, (x1 - x0) / 3)) {
                        val px = argbPixels[row + sx]
                        val a = (px ushr 24) and 0xFF
                        if (a > maxA) {
                            maxA = a
                            bestPx = px
                        }
                    }
                }
                if (maxA >= 85) {
                    solid[gy * gw + gx] = true
                    solidCount++
                    sumR += (bestPx ushr 16) and 0xFF
                    sumG += (bestPx ushr 8) and 0xFF
                    sumB += bestPx and 0xFF
                }
            }
        }

        val resolvedSideHex = if (matchFrontColor && solidCount > 0) {
            val r = ((sumR / solidCount) * 0.72f).toInt().coerceIn(24, 235)
            val g = ((sumG / solidCount) * 0.72f).toInt().coerceIn(24, 235)
            val b = ((sumB / solidCount) * 0.72f).toInt().coerceIn(24, 235)
            (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        } else {
            sideColorHex
        }

        val coverage = solidCount.toFloat() / (gw * gh).toFloat()
        if (coverage > 0.96f || solidCount == 0) {
            return buildSolidSlab(halfW, halfH, depth, resolvedSideHex, shadeSmooth)
        }

        val hd = depth.coerceIn(0.01f, 4f) * 0.5f
        val cellW = (halfW * 2f) / gw
        val cellH = (halfH * 2f) / gh
        val frontY = -hd
        val backY = hd
        val verts = ArrayList<Float>()
        val norms = ArrayList<Float>()
        val idx = ArrayList<Int>()
        val bevelTilt = (bevel.coerceIn(0f, 0.25f) * 2.0f).coerceIn(0f, 0.35f)

        fun addQuad(a: Vec3, b: Vec3, c: Vec3, d: Vec3, n: Vec3) {
            val base = verts.size / 3
            for (v in arrayOf(a, b, c, d)) {
                verts.add(v.x); verts.add(v.y); verts.add(v.z)
                norms.add(n.x); norms.add(n.y); norms.add(n.z)
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }

        fun isSolid(x: Int, y: Int): Boolean =
            x in 0 until gw && y in 0 until gh && solid[y * gw + x]

        for (gy in 0 until gh) {
            val zTop = halfH - gy * cellH
            val zBot = zTop - cellH
            for (gx in 0 until gw) {
                if (!solid[gy * gw + gx]) continue
                val xL = -halfW + gx * cellW
                val xR = xL + cellW

                // Left boundary (-X)
                if (!isSolid(gx - 1, gy)) {
                    addQuad(
                        Vec3(xL, backY, zBot), Vec3(xL, frontY, zBot),
                        Vec3(xL, frontY, zTop), Vec3(xL, backY, zTop),
                        Vec3(-1f, -bevelTilt, 0f).normalized()
                    )
                }
                // Right boundary (+X)
                if (!isSolid(gx + 1, gy)) {
                    addQuad(
                        Vec3(xR, frontY, zBot), Vec3(xR, backY, zBot),
                        Vec3(xR, backY, zTop), Vec3(xR, frontY, zTop),
                        Vec3(1f, -bevelTilt, 0f).normalized()
                    )
                }
                // Top boundary (+Z) — remember texture gy=0 is TOP
                if (!isSolid(gx, gy - 1)) {
                    addQuad(
                        Vec3(xL, frontY, zTop), Vec3(xR, frontY, zTop),
                        Vec3(xR, backY, zTop), Vec3(xL, backY, zTop),
                        Vec3(0f, -bevelTilt, 1f).normalized()
                    )
                }
                // Bottom boundary (-Z)
                if (!isSolid(gx, gy + 1)) {
                    addQuad(
                        Vec3(xL, backY, zBot), Vec3(xR, backY, zBot),
                        Vec3(xR, frontY, zBot), Vec3(xL, frontY, zBot),
                        Vec3(0f, -bevelTilt, -1f).normalized()
                    )
                }
            }
        }

        if (idx.isEmpty()) {
            return buildSolidSlab(halfW, halfH, depth, resolvedSideHex, shadeSmooth)
        }
        val vArr = verts.toFloatArray()
        val iArr = idx.toIntArray()
        val normalArr = if (shadeSmooth) {
            computeSmoothNormals(vArr, iArr, weldByPosition = true)
        } else {
            norms.toFloatArray()
        }
        return TriMesh(
            vertices = vArr,
            normals = normalArr,
            indices = iArr,
            colorHex = resolvedSideHex,
            partId = "extrude_alpha"
        )
    }

    private fun ellipseContour(rx: Float, rz: Float, segs: Int): List<Vec2> =
        List(segs) { i ->
            val a = 2.0 * PI * i / segs
            Vec2((cos(a) * rx).toFloat(), (sin(a) * rz).toFloat())
        }

    private fun roundedRectContour(hw: Float, hh: Float, r: Float, segsPerCorner: Int): List<Vec2> {
        val out = ArrayList<Vec2>((segsPerCorner + 1) * 4)
        val corners = arrayOf(
            Triple(hw - r, hh - r, 0.0),
            Triple(-hw + r, hh - r, PI * 0.5),
            Triple(-hw + r, -hh + r, PI),
            Triple(hw - r, -hh + r, PI * 1.5)
        )
        for ((cx, cz, startA) in corners) {
            for (s in 0..segsPerCorner) {
                val a = startA + (PI * 0.5) * (s.toFloat() / segsPerCorner)
                out.add(Vec2(cx + (cos(a) * r).toFloat(), cz + (sin(a) * r).toFloat()))
            }
        }
        return out
    }
}
