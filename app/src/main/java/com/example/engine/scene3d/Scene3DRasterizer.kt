package com.example.engine.scene3d

import com.example.model.ClipTransform
import com.example.model.Object3DRole
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin scene item for a 3D mesh (solid object, wall occluder, or shadow catcher).
 */
data class SceneMeshItem(
    val clipId: String,
    val meshes: List<TriMesh>,
    val modelMat: Mat4,
    val role: Object3DRole = Object3DRole.NORMAL,
    val castShadows: Boolean = true,
    val receiveShadows: Boolean = true,
    val wallHoldout: Boolean = false,
    val shadowOpacity: Float = 0.58f,
    val metallic: Float = 0.25f,
    val roughness: Float = 0.45f,
    val wireframe: Boolean = false,
    val overrideColorHex: Long? = null,
    val opacity: Float = 1.0f
)

/**
 * Pure-Kotlin scene item for any 2D media clip (`VIDEO`, `IMAGE`, `TEXT`, `CAPTION`, `SHAPE`)
 * placed as a textured, depth-tested 3D card/plane in the shared Z-up world.
 */
data class SceneTexturedQuadItem(
    val clipId: String,
    val argbPixels: IntArray,
    val texWidth: Int,
    val texHeight: Int,
    val modelMat: Mat4,
    val halfWidth: Float,
    val halfHeight: Float,
    val opacity: Float = 1.0f,
    val doubleSided: Boolean = true,
    /** Local Y offset along depth axis so extruded text/shape/image front & back caps align flush with side walls. */
    val yOffset: Float = 0f
)

data class SceneSplatItem(
    val splat: SplatPoint,
    val scale: Float = 1.0f,
    val opacity: Float = 0.9f
)

data class RasterizedFrame3D(
    val width: Int,
    val height: Int,
    val colorArgb: IntArray,
    val depthBuf: FloatArray
)

/**
 * Pure-Kotlin software **Z-buffer** 3D world rasterizer with:
 * - True per-pixel depth occlusion across all 3D meshes, walls, shadow catchers, textured 2D clips, and Gaussian splats.
 * - Directional shadow map for real cast shadows across solid objects and `SHADOW_CATCHER` planes.
 * - `WALL` occluders (either shaded matte wall or invisible holdout depth matte) hiding everything behind them.
 * - Perspective-correct textured quad rasterization for 2D video/image/text/shape clips in 3D space.
 * - Real optical camera post-processing: thin-lens Depth of Field (DoF), EV Exposure, and Vignette.
 *
 * Uses strict project **Z-up** world coordinates: X = Left/Right, Y = Front/Back depth, Z = Up/Down.
 */
object Scene3DRasterizer {

    private const val SHADOW_MAP_SIZE = 256
    private const val DEPTH_EPS = 0.004f
    private const val SHADOW_BIAS = 0.035f
    private val DEFAULT_LIGHT_DIR = Vec3(0.45f, -0.52f, 0.72f).normalized()

    /**
     * Converts a clip's [ClipTransform] into its Z-up world matrix shared by ALL clip types.
     * - `offsetX` -> world X (Left/Right)
     * - `depthY` -> world Y (Front/Back depth)
     * - `posZ - offsetY * 0.6f` -> world Z (Up/Down)
     */
    fun clipTransformToModelMat(transform: ClipTransform): Mat4 = Mat4.modelZUp(
        posX = transform.offsetX * 2.4f,
        posY = transform.depthY * 2.4f,
        posZ = transform.posZ * 2.4f - transform.offsetY * 1.4f,
        pitchXDeg = transform.rotXDeg,
        rollYDeg = transform.rotYDeg,
        yawZDeg = transform.rotationDeg,
        scale = transform.scale.coerceIn(0.05f, 8.0f),
        scaleX = transform.scaleX.coerceIn(0.05f, 8.0f),
        scaleY = transform.scaleY.coerceIn(0.05f, 8.0f),
        scaleZ = transform.scaleZ.coerceIn(0.05f, 8.0f)
    )

    fun renderScene(
        width: Int,
        height: Int,
        camera: ResolvedCameraState,
        meshes: List<SceneMeshItem>,
        quads: List<SceneTexturedQuadItem> = emptyList(),
        splats: List<SceneSplatItem> = emptyList(),
        backgroundArgb: Int = 0x00000000,
        lightDir: Vec3 = DEFAULT_LIGHT_DIR
    ): RasterizedFrame3D {
        val w = width.coerceIn(16, 1080)
        val h = height.coerceIn(16, 1080)
        val count = w * h
        val colorBuf = IntArray(count) { backgroundArgb }
        val zBuf = FloatArray(count) { Float.POSITIVE_INFINITY }

        val aspect = w.toFloat() / h.toFloat()
        val view = camera.viewMatrix()
        val proj = camera.projMatrix(aspect)
        val vp = proj * view
        val normLight = lightDir.normalized()
        val camForward = camera.forward()

        // 1. Build directional shadow map from all shadow-casting meshes
        val shadowCasters = meshes.filter { it.castShadows && !it.wallHoldout && it.role != Object3DRole.SHADOW_CATCHER }
        val needsShadows = shadowCasters.isNotEmpty() && meshes.any {
            it.receiveShadows || it.role == Object3DRole.SHADOW_CATCHER
        }
        val lightView = Mat4.lookAtZUp(normLight * 10f, Vec3.Zero, Vec3.UnitZ)
        val lightProj = Mat4.ortho(-6f, 6f, -6f, 6f, 1f, 22f)
        val lightVp = lightProj * lightView
        val shadowMap: FloatArray? = if (needsShadows) {
            buildShadowMap(shadowCasters, lightVp)
        } else null

        // 2. Opaque & depth-writing pass: WALLs (holdout or shaded) and NORMAL solid meshes
        // Render solid/wall geometry first so depth buffer occludes everything behind them.
        val opaqueMeshes = meshes.filter { it.role != Object3DRole.SHADOW_CATCHER && it.opacity >= 0.99f }
        val translucentMeshes = meshes.filter { it.role != Object3DRole.SHADOW_CATCHER && it.opacity < 0.99f }
        val shadowCatchers = meshes.filter { it.role == Object3DRole.SHADOW_CATCHER }

        for (item in opaqueMeshes) {
            rasterizeMeshItem(
                item = item,
                vp = vp,
                w = w,
                h = h,
                colorBuf = colorBuf,
                zBuf = zBuf,
                camera = camera,
                lightDir = normLight,
                lightVp = lightVp,
                shadowMap = shadowMap,
                depthOnly = item.role == Object3DRole.WALL && item.wallHoldout,
                writeDepth = true,
                blendAlpha = false
            )
        }

        // 3. Opaque/cutout pass for flat 2D "Images as Planes" (videos, images, text, shapes):
        // Draw solid pixels (alpha >= 235) with depth-write first so transparent PNG regions never punch
        // opaque holes in objects behind them; blend translucent PNG pixels back-to-front afterward.
        for (quad in quads) {
            rasterizeTexturedQuad(
                quad = quad,
                vp = vp,
                w = w,
                h = h,
                colorBuf = colorBuf,
                zBuf = zBuf,
                camera = camera,
                opaqueOnly = true,
                translucentOnly = false
            )
        }

        // 4. Shadow Catchers: write depth (hide anything behind them) AND composite cast shadow only where lit surfaces fail shadow test
        for (catcher in shadowCatchers) {
            rasterizeShadowCatcher(
                item = catcher,
                vp = vp,
                w = w,
                h = h,
                colorBuf = colorBuf,
                zBuf = zBuf,
                camera = camera,
                lightVp = lightVp,
                shadowMap = shadowMap
            )
        }

        // 5a. Back-to-front translucent PNG / alpha-feathered 2D planes (zero clipping, true alpha blending)
        if (quads.isNotEmpty()) {
            val sortedQuads = quads.sortedByDescending { q ->
                val center = q.modelMat.transformPoint(Vec3.Zero)
                (center - camera.eye).lengthSq()
            }
            for (quad in sortedQuads) {
                rasterizeTexturedQuad(
                    quad = quad,
                    vp = vp,
                    w = w,
                    h = h,
                    colorBuf = colorBuf,
                    zBuf = zBuf,
                    camera = camera,
                    opaqueOnly = false,
                    translucentOnly = true
                )
            }
        }

        // 5. Semi-transparent 3D meshes
        for (item in translucentMeshes) {
            rasterizeMeshItem(
                item = item,
                vp = vp,
                w = w,
                h = h,
                colorBuf = colorBuf,
                zBuf = zBuf,
                camera = camera,
                lightDir = normLight,
                lightVp = lightVp,
                shadowMap = shadowMap,
                depthOnly = item.role == Object3DRole.WALL && item.wallHoldout,
                writeDepth = false,
                blendAlpha = true
            )
        }

        // 6. Depth-tested Gaussian Splats (occluded cleanly behind walls & meshes)
        if (splats.isNotEmpty()) {
            rasterizeSplats(
                splats = splats,
                vp = vp,
                camera = camera,
                camForward = camForward,
                w = w,
                h = h,
                colorBuf = colorBuf,
                zBuf = zBuf
            )
        }

        // 7. Optical Camera Post-Processing: Depth of Field, EV Exposure, Vignette
        if (camera.dofEnabled) {
            applyDepthAwareDof(colorBuf, zBuf, w, h, camera)
        }
        if (abs(camera.exposureEv) > 0.02f || camera.vignetteStrength > 0.01f) {
            applyExposureAndVignette(colorBuf, w, h, camera.exposureEv, camera.vignetteStrength)
        }

        return RasterizedFrame3D(w, h, colorBuf, zBuf)
    }

    private fun buildShadowMap(casters: List<SceneMeshItem>, lightVp: Mat4): FloatArray {
        val size = SHADOW_MAP_SIZE
        val sBuf = FloatArray(size * size) { 1.0f }
        for (item in casters) {
            val lmvp = lightVp * item.modelMat
            for (mesh in item.meshes) {
                var i = 0
                while (i + 2 < mesh.indices.size) {
                    val v0 = mesh.vertexAt(mesh.indices[i])
                    val v1 = mesh.vertexAt(mesh.indices[i + 1])
                    val v2 = mesh.vertexAt(mesh.indices[i + 2])
                    val c0 = lmvp.transformClip(v0)
                    val c1 = lmvp.transformClip(v1)
                    val c2 = lmvp.transformClip(v2)
                    if (c0.cw > 0f && c1.cw > 0f && c2.cw > 0f) {
                        val x0 = (c0.cx * 0.5f + 0.5f) * size
                        val y0 = (0.5f - c0.cy * 0.5f) * size
                        val z0 = c0.cz * 0.5f + 0.5f
                        val x1 = (c1.cx * 0.5f + 0.5f) * size
                        val y1 = (0.5f - c1.cy * 0.5f) * size
                        val z1 = c1.cz * 0.5f + 0.5f
                        val x2 = (c2.cx * 0.5f + 0.5f) * size
                        val y2 = (0.5f - c2.cy * 0.5f) * size
                        val z2 = c2.cz * 0.5f + 0.5f
                        rasterShadowTri(sBuf, size, x0, y0, z0, x1, y1, z1, x2, y2, z2)
                    }
                    i += 3
                }
            }
        }
        return sBuf
    }

    private fun rasterShadowTri(
        buf: FloatArray,
        size: Int,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float
    ) {
        val area = edge(x0, y0, x1, y1, x2, y2)
        if (abs(area) < 1e-4f) return
        val invArea = 1f / area
        val minX = max(0, floor(min(x0, min(x1, x2))).toInt())
        val maxX = min(size - 1, ceil(max(x0, max(x1, x2))).toInt())
        val minY = max(0, floor(min(y0, min(y1, y2))).toInt())
        val maxY = min(size - 1, ceil(max(y0, max(y1, y2))).toInt())
        for (py in minY..maxY) {
            val fy = py + 0.5f
            val rowOff = py * size
            for (px in minX..maxX) {
                val fx = px + 0.5f
                val w0 = edge(x1, y1, x2, y2, fx, fy) * invArea
                val w1 = edge(x2, y2, x0, y0, fx, fy) * invArea
                val w2 = 1f - w0 - w1
                if (w0 >= 0f && w1 >= 0f && w2 >= 0f) {
                    val z = w0 * z0 + w1 * z1 + w2 * z2
                    if (z in 0f..1f && z < buf[rowOff + px]) {
                        buf[rowOff + px] = z
                    }
                }
            }
        }
    }

    private fun sampleShadowFactor(worldPos: Vec3, lightVp: Mat4, shadowMap: FloatArray?): Float {
        if (shadowMap == null) return 0f
        val c = lightVp.transformClip(worldPos)
        val u = c.cx * 0.5f + 0.5f
        val v = 0.5f - c.cy * 0.5f
        val z = c.cz * 0.5f + 0.5f
        if (u <= 0.01f || u >= 0.99f || v <= 0.01f || v >= 0.99f || z <= 0f || z >= 1f) return 0f
        val sx = (u * (SHADOW_MAP_SIZE - 1)).toInt()
        val sy = (v * (SHADOW_MAP_SIZE - 1)).toInt()
        // 3x3 PCF soft shadow filter
        var occluded = 0
        var total = 0
        for (dy in -1..1) {
            val ny = sy + dy
            if (ny !in 0 until SHADOW_MAP_SIZE) continue
            val row = ny * SHADOW_MAP_SIZE
            for (dx in -1..1) {
                val nx = sx + dx
                if (nx !in 0 until SHADOW_MAP_SIZE) continue
                total++
                if (z - SHADOW_BIAS > shadowMap[row + nx]) occluded++
            }
        }
        return if (total > 0) occluded.toFloat() / total.toFloat() else 0f
    }

    private fun rasterizeMeshItem(
        item: SceneMeshItem,
        vp: Mat4,
        w: Int,
        h: Int,
        colorBuf: IntArray,
        zBuf: FloatArray,
        camera: ResolvedCameraState,
        lightDir: Vec3,
        lightVp: Mat4,
        shadowMap: FloatArray?,
        depthOnly: Boolean,
        writeDepth: Boolean,
        blendAlpha: Boolean
    ) {
        val mvp = vp * item.modelMat
        val shininess = 4f + (1f - item.roughness.coerceIn(0.05f, 1f)) * 48f
        val alphaScale = item.opacity.coerceIn(0f, 1f)

        for (mesh in item.meshes) {
            val baseHex = item.overrideColorHex ?: mesh.colorHex
            val br = ((baseHex shr 16) and 0xFF).toInt()
            val bg = ((baseHex shr 8) and 0xFF).toInt()
            val bb = (baseHex and 0xFF).toInt()
            val ba = (((baseHex shr 24) and 0xFF).toInt().let { if (it == 0) 255 else it } * alphaScale).toInt().coerceIn(0, 255)
            if (!depthOnly && ba <= 0) continue

            var i = 0
            while (i + 2 < mesh.indices.size) {
                val i0 = mesh.indices[i]
                val i1 = mesh.indices[i + 1]
                val i2 = mesh.indices[i + 2]
                val lv0 = mesh.vertexAt(i0)
                val lv1 = mesh.vertexAt(i1)
                val lv2 = mesh.vertexAt(i2)
                val c0 = mvp.transformClip(lv0)
                val c1 = mvp.transformClip(lv1)
                val c2 = mvp.transformClip(lv2)
                if (c0.cw > camera.farClip && c1.cw > camera.farClip && c2.cw > camera.farClip) {
                    i += 3; continue
                }
                val nearW = camera.nearClip.coerceAtLeast(0.05f)
                val poly = if (c0.cw < nearW || c1.cw < nearW || c2.cw < nearW) {
                    clipTriNearPlane(
                        ClipVertUv(c0.cx, c0.cy, c0.cz, c0.cw, 0f, 0f),
                        ClipVertUv(c1.cx, c1.cy, c1.cz, c1.cw, 0f, 0f),
                        ClipVertUv(c2.cx, c2.cy, c2.cz, c2.cw, 0f, 0f),
                        nearW
                    )
                } else {
                    listOf(
                        ClipVertUv(c0.cx, c0.cy, c0.cz, c0.cw, 0f, 0f),
                        ClipVertUv(c1.cx, c1.cy, c1.cz, c1.cw, 0f, 0f),
                        ClipVertUv(c2.cx, c2.cy, c2.cz, c2.cw, 0f, 0f)
                    )
                }
                if (poly.size < 3) {
                    i += 3; continue
                }

                val wv0 = item.modelMat.transformPoint(lv0)
                val wv1 = item.modelMat.transformPoint(lv1)
                val wv2 = item.modelMat.transformPoint(lv2)

                val avgN = (mesh.normalAt(i0) + mesh.normalAt(i1) + mesh.normalAt(i2)).normalized()
                var worldN = item.modelMat.transformVector(avgN).normalized()
                if (worldN.lengthSq() < 1e-4f) {
                    worldN = (wv1 - wv0).cross(wv2 - wv0).normalized()
                }
                val faceCenter = (wv0 + wv1 + wv2) * (1f / 3f)
                val viewVec = (camera.eye - faceCenter).normalized()
                if (worldN.dot(viewVec) < 0f) {
                    // Double-sided shading flip so thin planes & imported meshes always light cleanly
                    worldN = worldN * -1f
                }

                val ndl = max(0f, worldN.dot(lightDir))
                val hemi = (worldN.z * 0.5f + 0.5f) * 0.25f
                val halfVec = (lightDir + viewVec).normalized()
                val specAmt = if (item.role == Object3DRole.WALL) 0f else {
                    max(0f, worldN.dot(halfVec)).pow(shininess) * (0.16f + item.metallic * 0.55f)
                }
                val shadowFactor = if (!depthOnly && item.receiveShadows && shadowMap != null) {
                    sampleShadowFactor(faceCenter, lightVp, shadowMap)
                } else 0f
                val directScale = 1f - shadowFactor * item.shadowOpacity.coerceIn(0f, 0.92f)
                val ambient = 0.24f + hemi
                val lit = ambient + ndl * (0.82f - item.metallic * 0.18f) * directScale
                val litR = (br * lit + 255f * specAmt * directScale).toInt().coerceIn(0, 255)
                val litG = (bg * lit + 255f * specAmt * directScale).toInt().coerceIn(0, 255)
                val litB = (bb * lit + 255f * specAmt * directScale).toInt().coerceIn(0, 255)
                val packedColor = (ba shl 24) or (litR shl 16) or (litG shl 8) or litB

                for (fan in 1 until poly.size - 1) {
                    val p0 = poly[0]
                    val p1 = poly[fan]
                    val p2 = poly[fan + 1]
                    val x0 = (p0.cx / p0.cw * 0.5f + 0.5f) * w
                    val y0 = (0.5f - p0.cy / p0.cw * 0.5f) * h
                    val x1 = (p1.cx / p1.cw * 0.5f + 0.5f) * w
                    val y1 = (0.5f - p1.cy / p1.cw * 0.5f) * h
                    val x2 = (p2.cx / p2.cw * 0.5f + 0.5f) * w
                    val y2 = (0.5f - p2.cy / p2.cw * 0.5f) * h

                    val area = edge(x0, y0, x1, y1, x2, y2)
                    if (abs(area) < 0.05f) continue
                    val invArea = 1f / area
                    val invW0 = 1f / p0.cw
                    val invW1 = 1f / p1.cw
                    val invW2 = 1f / p2.cw

                    val minX = max(0, floor(min(x0, min(x1, x2))).toInt())
                    val maxX = min(w - 1, ceil(max(x0, max(x1, x2))).toInt())
                    val minY = max(0, floor(min(y0, min(y1, y2))).toInt())
                    val maxY = min(h - 1, ceil(max(y0, max(y1, y2))).toInt())

                    for (py in minY..maxY) {
                        val fy = py + 0.5f
                        val rowOff = py * w
                        for (px in minX..maxX) {
                            val fx = px + 0.5f
                            val b0 = edge(x1, y1, x2, y2, fx, fy) * invArea
                            val b1 = edge(x2, y2, x0, y0, fx, fy) * invArea
                            val b2 = 1f - b0 - b1
                            if (b0 >= -1e-4f && b1 >= -1e-4f && b2 >= -1e-4f) {
                                val interpInvW = b0 * invW0 + b1 * invW1 + b2 * invW2
                                if (interpInvW <= 1e-6f) continue
                                val linZ = 1f / interpInvW
                                val idx = rowOff + px
                                if (linZ <= zBuf[idx] + DEPTH_EPS) {
                                    if (writeDepth && !blendAlpha) {
                                        zBuf[idx] = linZ
                                    }
                                    if (!depthOnly) {
                                        val isEdge = item.wireframe && (b0 < 0.045f || b1 < 0.045f || b2 < 0.045f)
                                        val drawCol = if (item.wireframe && !isEdge) continue else packedColor
                                        colorBuf[idx] = if (blendAlpha || ba < 255) {
                                            alphaBlendOver(colorBuf[idx], drawCol)
                                        } else {
                                            drawCol
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                i += 3
            }
        }
    }

    private fun rasterizeShadowCatcher(
        item: SceneMeshItem,
        vp: Mat4,
        w: Int,
        h: Int,
        colorBuf: IntArray,
        zBuf: FloatArray,
        camera: ResolvedCameraState,
        lightVp: Mat4,
        shadowMap: FloatArray?
    ) {
        val mvp = vp * item.modelMat
        val maxAlpha = (item.shadowOpacity.coerceIn(0.05f, 0.95f) * item.opacity.coerceIn(0f, 1f))
        for (mesh in item.meshes) {
            var i = 0
            while (i + 2 < mesh.indices.size) {
                val lv0 = mesh.vertexAt(mesh.indices[i])
                val lv1 = mesh.vertexAt(mesh.indices[i + 1])
                val lv2 = mesh.vertexAt(mesh.indices[i + 2])
                val c0 = mvp.transformClip(lv0)
                val c1 = mvp.transformClip(lv1)
                val c2 = mvp.transformClip(lv2)
                if (c0.cw < camera.nearClip || c1.cw < camera.nearClip || c2.cw < camera.nearClip) {
                    i += 3; continue
                }
                val x0 = (c0.cx / c0.cw * 0.5f + 0.5f) * w
                val y0 = (0.5f - c0.cy / c0.cw * 0.5f) * h
                val x1 = (c1.cx / c1.cw * 0.5f + 0.5f) * w
                val y1 = (0.5f - c1.cy / c1.cw * 0.5f) * h
                val x2 = (c2.cx / c2.cw * 0.5f + 0.5f) * w
                val y2 = (0.5f - c2.cy / c2.cw * 0.5f) * h
                val area = edge(x0, y0, x1, y1, x2, y2)
                if (abs(area) < 0.05f) {
                    i += 3; continue
                }
                val invArea = 1f / area
                val invW0 = 1f / c0.cw
                val invW1 = 1f / c1.cw
                val invW2 = 1f / c2.cw

                val wv0 = item.modelMat.transformPoint(lv0)
                val wv1 = item.modelMat.transformPoint(lv1)
                val wv2 = item.modelMat.transformPoint(lv2)

                val minX = max(0, floor(min(x0, min(x1, x2))).toInt())
                val maxX = min(w - 1, ceil(max(x0, max(x1, x2))).toInt())
                val minY = max(0, floor(min(y0, min(y1, y2))).toInt())
                val maxY = min(h - 1, ceil(max(y0, max(y1, y2))).toInt())

                for (py in minY..maxY) {
                    val fy = py + 0.5f
                    val rowOff = py * w
                    for (px in minX..maxX) {
                        val fx = px + 0.5f
                        val b0 = edge(x1, y1, x2, y2, fx, fy) * invArea
                        val b1 = edge(x2, y2, x0, y0, fx, fy) * invArea
                        val b2 = 1f - b0 - b1
                        if (b0 >= -1e-4f && b1 >= -1e-4f && b2 >= -1e-4f) {
                            val interpInvW = b0 * invW0 + b1 * invW1 + b2 * invW2
                            if (interpInvW <= 1e-6f) continue
                            val linZ = 1f / interpInvW
                            val idx = rowOff + px
                            if (linZ <= zBuf[idx] + DEPTH_EPS) {
                                // Write depth so objects behind/beneath shadow catcher are occluded!
                                zBuf[idx] = linZ
                                if (shadowMap != null) {
                                    // Perspective-correct world position for crisp shadow projection
                                    val pw0 = b0 * invW0 * linZ
                                    val pw1 = b1 * invW1 * linZ
                                    val pw2 = b2 * invW2 * linZ
                                    val wp = Vec3(
                                        x = wv0.x * pw0 + wv1.x * pw1 + wv2.x * pw2,
                                        y = wv0.y * pw0 + wv1.y * pw1 + wv2.y * pw2,
                                        z = wv0.z * pw0 + wv1.z * pw1 + wv2.z * pw2
                                    )
                                    val sh = sampleShadowFactor(wp, lightVp, shadowMap)
                                    if (sh > 0.01f) {
                                        val sa = (sh * maxAlpha * 255f).toInt().coerceIn(0, 240)
                                        val shadowPx = sa shl 24
                                        colorBuf[idx] = alphaBlendOver(colorBuf[idx], shadowPx)
                                    }
                                }
                            }
                        }
                    }
                }
                i += 3
            }
        }
    }

    private data class ClipVertUv(val cx: Float, val cy: Float, val cz: Float, val cw: Float, val u: Float, val v: Float)

    private fun clipTriNearPlane(
        v0: ClipVertUv,
        v1: ClipVertUv,
        v2: ClipVertUv,
        nearW: Float
    ): List<ClipVertUv> {
        val input = listOf(v0, v1, v2)
        if (input.all { it.cw < nearW }) return emptyList()
        val out = ArrayList<ClipVertUv>(4)
        for (i in input.indices) {
            val cur = input[i]
            val prev = input[(i + input.size - 1) % input.size]
            val curIn = cur.cw >= nearW
            val prevIn = prev.cw >= nearW
            if (curIn != prevIn) {
                val denom = cur.cw - prev.cw
                val t = if (abs(denom) > 1e-6f) ((nearW - prev.cw) / denom).coerceIn(0f, 1f) else 0f
                out.add(
                    ClipVertUv(
                        cx = prev.cx + (cur.cx - prev.cx) * t,
                        cy = prev.cy + (cur.cy - prev.cy) * t,
                        cz = prev.cz + (cur.cz - prev.cz) * t,
                        cw = nearW,
                        u = prev.u + (cur.u - prev.u) * t,
                        v = prev.v + (cur.v - prev.v) * t
                    )
                )
            }
            if (curIn) out.add(cur)
        }
        return out
    }

    private fun rasterizeTexturedQuad(
        quad: SceneTexturedQuadItem,
        vp: Mat4,
        w: Int,
        h: Int,
        colorBuf: IntArray,
        zBuf: FloatArray,
        camera: ResolvedCameraState,
        opaqueOnly: Boolean = false,
        translucentOnly: Boolean = false
    ) {
        if (quad.texWidth <= 0 || quad.texHeight <= 0 || quad.argbPixels.isEmpty()) return
        val hw = quad.halfWidth
        val hh = quad.halfHeight
        val yOff = quad.yOffset
        // Upright flat plane (Blender "Images as Planes") in local XZ plane facing -Y toward default camera
        val corners = arrayOf(
            Vec3(-hw, yOff, hh),  // TL -> u=0, v=0
            Vec3(hw, yOff, hh),   // TR -> u=1, v=0
            Vec3(hw, yOff, -hh),  // BR -> u=1, v=1
            Vec3(-hw, yOff, -hh)  // BL -> u=0, v=1
        )
        val uvs = arrayOf(
            0f to 0f,
            1f to 0f,
            1f to 1f,
            0f to 1f
        )
        val mvp = vp * quad.modelMat
        val tris = arrayOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 3))
        val tw = quad.texWidth
        val th = quad.texHeight
        val qAlpha = quad.opacity.coerceIn(0f, 1f)
        val nearClip = camera.nearClip.coerceAtLeast(0.05f)

        for (tri in tris) {
            val raw0 = mvp.transformClip(corners[tri[0]])
            val raw1 = mvp.transformClip(corners[tri[1]])
            val raw2 = mvp.transformClip(corners[tri[2]])
            val poly = clipTriNearPlane(
                ClipVertUv(raw0.cx, raw0.cy, raw0.cz, raw0.cw, uvs[tri[0]].first, uvs[tri[0]].second),
                ClipVertUv(raw1.cx, raw1.cy, raw1.cz, raw1.cw, uvs[tri[1]].first, uvs[tri[1]].second),
                ClipVertUv(raw2.cx, raw2.cy, raw2.cz, raw2.cw, uvs[tri[2]].first, uvs[tri[2]].second),
                nearClip
            )
            if (poly.size < 3) continue
            for (fan in 1 until poly.size - 1) {
                val c0 = poly[0]
                val c1 = poly[fan]
                val c2 = poly[fan + 1]

                val x0 = (c0.cx / c0.cw * 0.5f + 0.5f) * w
                val y0 = (0.5f - c0.cy / c0.cw * 0.5f) * h
                val x1 = (c1.cx / c1.cw * 0.5f + 0.5f) * w
                val y1 = (0.5f - c1.cy / c1.cw * 0.5f) * h
                val x2 = (c2.cx / c2.cw * 0.5f + 0.5f) * w
                val y2 = (0.5f - c2.cy / c2.cw * 0.5f) * h

                val area = edge(x0, y0, x1, y1, x2, y2)
                if (abs(area) < 0.05f) continue
                val invArea = 1f / area

                val invW0 = 1f / c0.cw
                val invW1 = 1f / c1.cw
                val invW2 = 1f / c2.cw

                val u0w = c0.u * invW0
                val v0w = c0.v * invW0
                val u1w = c1.u * invW1
                val v1w = c1.v * invW1
                val u2w = c2.u * invW2
                val v2w = c2.v * invW2

                val minX = max(0, floor(min(x0, min(x1, x2))).toInt())
                val maxX = min(w - 1, ceil(max(x0, max(x1, x2))).toInt())
                val minY = max(0, floor(min(y0, min(y1, y2))).toInt())
                val maxY = min(h - 1, ceil(max(y0, max(y1, y2))).toInt())

                for (py in minY..maxY) {
                    val fy = py + 0.5f
                    val rowOff = py * w
                    for (px in minX..maxX) {
                        val fx = px + 0.5f
                        val b0 = edge(x1, y1, x2, y2, fx, fy) * invArea
                        val b1 = edge(x2, y2, x0, y0, fx, fy) * invArea
                        val b2 = 1f - b0 - b1
                        if (b0 >= -1e-4f && b1 >= -1e-4f && b2 >= -1e-4f) {
                            val interpInvW = b0 * invW0 + b1 * invW1 + b2 * invW2
                            if (interpInvW <= 1e-6f) continue
                            val linZ = 1f / interpInvW
                            val idx = rowOff + px
                            if (linZ <= zBuf[idx] + DEPTH_EPS) {
                                val u = ((b0 * u0w + b1 * u1w + b2 * u2w) * linZ).coerceIn(0f, 1f)
                                val v = ((b0 * v0w + b1 * v1w + b2 * v2w) * linZ).coerceIn(0f, 1f)
                                val tx = (u * (tw - 1)).toInt().coerceIn(0, tw - 1)
                                val ty = (v * (th - 1)).toInt().coerceIn(0, th - 1)
                                val rawPx = quad.argbPixels[ty * tw + tx]
                                val srcA = (((rawPx ushr 24) and 0xFF) * qAlpha).toInt().coerceIn(0, 255)
                                if (srcA <= 2) continue
                                if (opaqueOnly && srcA < 235) continue
                                if (translucentOnly && srcA >= 235) continue
                                val finalPx = (srcA shl 24) or (rawPx and 0x00FFFFFF)
                                colorBuf[idx] = if (srcA >= 255) finalPx else alphaBlendOver(colorBuf[idx], finalPx)
                                if (srcA >= 235) {
                                    zBuf[idx] = linZ
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun rasterizeSplats(
        splats: List<SceneSplatItem>,
        vp: Mat4,
        camera: ResolvedCameraState,
        camForward: Vec3,
        w: Int,
        h: Int,
        colorBuf: IntArray,
        zBuf: FloatArray
    ) {
        for (item in splats) {
            val sp = item.splat
            val p = vp.projectToScreen(Vec3(sp.x, sp.y, sp.z), w.toFloat(), h.toFloat())
            if (!p.visible || p.w < camera.nearClip || p.w > camera.farClip) continue
            val rad = ((sp.scaleX * item.scale * w) / p.w.coerceAtLeast(0.4f)).coerceIn(1.5f, 18f)
            val a = ((sp.opacity * item.opacity) * 255f).toInt().coerceIn(10, 255)
            val rgb = (sp.colorArgb and 0x00FFFFFFL).toInt()
            val cx = p.sx.toInt()
            val cy = p.sy.toInt()
            val rInt = ceil(rad).toInt()
            val rSq = rad * rad
            for (py in max(0, cy - rInt)..min(h - 1, cy + rInt)) {
                val dy = py - p.sy
                val rowOff = py * w
                for (px in max(0, cx - rInt)..min(w - 1, cx + rInt)) {
                    val dx = px - p.sx
                    val dSq = dx * dx + dy * dy
                    if (dSq > rSq) continue
                    val idx = rowOff + px
                    if (p.w <= zBuf[idx] + DEPTH_EPS) {
                        val falloff = 1f - (dSq / rSq)
                        val effA = (a * falloff).toInt().coerceIn(0, 255)
                        if (effA > 2) {
                            colorBuf[idx] = alphaBlendOver(colorBuf[idx], (effA shl 24) or rgb)
                        }
                    }
                }
            }
        }
    }

    private fun applyDepthAwareDof(
        colorBuf: IntArray,
        zBuf: FloatArray,
        w: Int,
        h: Int,
        camera: ResolvedCameraState
    ) {
        val copy = colorBuf.copyOf()
        val fh = h.toFloat()
        val totalPix = w * h

        val cocBuf = FloatArray(totalPix)
        var maxCoc = 0f
        for (idx in 0 until totalPix) {
            val d = zBuf[idx]
            val effectiveDist = if (d.isFinite() && d > 0.05f) d else camera.farClip
            val r = MarkerCameraMath.computeDofBlurRadiusPx(
                distanceM = effectiveDist,
                focusDistanceM = camera.focusDistance,
                focalLengthMm = camera.focalLengthMm,
                apertureFStop = camera.apertureFStop,
                viewportHeightPx = fh,
                sensorHeightMm = camera.sensorHeightMm
            )
            cocBuf[idx] = r
            if (r > maxCoc) maxCoc = r
        }

        if (maxCoc < 0.6f) return

        val diskPattern = arrayOf(
            0.0f to 0.0f,
            0.38f to 0.0f, -0.38f to 0.0f, 0.0f to 0.38f, 0.0f to -0.38f,
            0.27f to 0.27f, -0.27f to 0.27f, 0.27f to -0.27f, -0.27f to -0.27f,
            0.75f to 0.0f, -0.75f to 0.0f, 0.0f to 0.75f, 0.0f to -0.75f,
            0.53f to 0.53f, -0.53f to 0.53f, 0.53f to -0.53f, -0.53f to -0.53f,
            0.98f to 0.2f, -0.98f to 0.2f, 0.2f to 0.98f, -0.2f to -0.98f
        )

        for (py in 0 until h) {
            val rowOff = py * w
            for (px in 0 until w) {
                val idx = rowOff + px
                val orig = copy[idx]
                val origA = (orig ushr 24) and 0xFF
                val centerCoc = cocBuf[idx]
                val centerDepth = zBuf[idx]

                if (origA == 0 && centerCoc < 0.6f) continue

                val radius = centerCoc.coerceIn(0.5f, 24f)
                if (radius < 0.7f) continue

                var accR = 0f
                var accG = 0f
                var accB = 0f
                var accA = 0f
                var totalW = 0f

                for (sp in diskPattern) {
                    val sx = (px + (sp.first * radius).roundToInt()).coerceIn(0, w - 1)
                    val sy = (py + (sp.second * radius).roundToInt()).coerceIn(0, h - 1)
                    val sIdx = sy * w + sx
                    val sPix = copy[sIdx]
                    val sa = (sPix ushr 24) and 0xFF
                    if (sa == 0) continue

                    val sDepth = zBuf[sIdx]
                    val sCoc = cocBuf[sIdx]
                    val distFraction = sqrt(sp.first * sp.first + sp.second * sp.second)

                    val depthWeight = when {
                        sDepth < centerDepth - 0.15f -> {
                            (sCoc / (distFraction * radius + 0.5f)).coerceIn(0.2f, 2.0f)
                        }
                        sDepth > centerDepth + 0.15f -> {
                            (centerCoc / (distFraction * radius + 0.5f)).coerceIn(0.05f, 1.0f)
                        }
                        else -> 1.0f
                    } * (sa / 255f)

                    val sr = (sPix ushr 16) and 0xFF
                    val sg = (sPix ushr 8) and 0xFF
                    val sb = sPix and 0xFF

                    accR += sr * depthWeight
                    accG += sg * depthWeight
                    accB += sb * depthWeight
                    accA += sa * depthWeight
                    totalW += depthWeight
                }

                if (totalW > 0.05f) {
                    val blend = ((radius - 0.7f) / 2.2f).coerceIn(0f, 1f)
                    val avgR = accR / totalW
                    val avgG = accG / totalW
                    val avgB = accB / totalW
                    val avgA = accA / totalW

                    val or = (orig ushr 16) and 0xFF
                    val og = (orig ushr 8) and 0xFF
                    val ob = orig and 0xFF
                    val oa = origA.toFloat()

                    val finalR = (or + (avgR - or) * blend).roundToInt().coerceIn(0, 255)
                    val finalG = (og + (avgG - og) * blend).roundToInt().coerceIn(0, 255)
                    val finalB = (ob + (avgB - ob) * blend).roundToInt().coerceIn(0, 255)
                    val finalA = (oa + (avgA - oa) * blend).roundToInt().coerceIn(0, 255)

                    colorBuf[idx] = (finalA shl 24) or (finalR shl 16) or (finalG shl 8) or finalB
                }
            }
        }
    }

    private fun applyExposureAndVignette(
        colorBuf: IntArray,
        w: Int,
        h: Int,
        exposureEv: Float,
        vignetteStrength: Float
    ) {
        val gain = 2.0.pow(exposureEv.coerceIn(-4f, 4f).toDouble()).toFloat()
        val hasVig = vignetteStrength > 0.01f
        val vig = vignetteStrength.coerceIn(0f, 1f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        for (py in 0 until h) {
            val dy = py - cy
            val rowOff = py * w
            for (px in 0 until w) {
                val idx = rowOff + px
                val c = colorBuf[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue
                var mult = gain
                if (hasVig) {
                    val dx = px - cx
                    val rn = (sqrt(dx * dx + dy * dy) / maxR).coerceIn(0f, 1f)
                    mult *= (1f - vig * rn * rn * 0.85f).coerceIn(0.1f, 1f)
                }
                val r = (((c ushr 16) and 0xFF) * mult).toInt().coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) * mult).toInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * mult).toInt().coerceIn(0, 255)
                colorBuf[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun edge(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Float =
        (px - ax) * (by - ay) - (py - ay) * (bx - ax)

    private fun alphaBlendOver(dst: Int, src: Int): Int {
        val sa = (src ushr 24) and 0xFF
        if (sa >= 255) return src
        if (sa <= 0) return dst
        val da = (dst ushr 24) and 0xFF
        val invSa = 255 - sa
        val outA = sa + ((da * invSa + 127) / 255)
        if (outA <= 0) return 0
        val sr = (src ushr 16) and 0xFF
        val sg = (src ushr 8) and 0xFF
        val sb = src and 0xFF
        val dr = (dst ushr 16) and 0xFF
        val dg = (dst ushr 8) and 0xFF
        val db = dst and 0xFF
        val r = (sr * sa + ((dr * da * invSa) / 255)) / outA
        val g = (sg * sa + ((dg * da * invSa) / 255)) / outA
        val b = (sb * sa + ((db * da * invSa) / 255)) / outA
        return (outA.coerceIn(0, 255) shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)
    }
}
