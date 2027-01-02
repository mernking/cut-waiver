package com.example.engine.scene3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.model.ClipTransform
import com.example.model.Object3DSpec
import com.example.model.Primitive3DType
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.pow

/**
 * Android bitmap bridge for the unified **Z-up** 3D world engine ([Scene3DRasterizer]):
 * - X = Left / Right
 * - Y = Front / Back depth
 * - Z = Up / Down vertical
 */
object Scene3DRenderer {

    private val modelCache = ConcurrentHashMap<String, ParsedModel3D>()

    fun cacheModel(uri: String, parsed: ParsedModel3D) {
        modelCache[uri] = parsed
    }

    fun getCachedModel(uri: String): ParsedModel3D? = modelCache[uri]

    fun clearCache() {
        modelCache.clear()
    }

    /**
     * Renders the entire 3D world scene (all 3D objects, walls, shadow catchers, textured 2D clips,
     * and Gaussian splats) through the exact same Z-buffer and camera matrix into an ARGB_8888 Bitmap.
     */
    fun renderWorldSceneBitmap(
        width: Int,
        height: Int,
        cameraState: ResolvedCameraState,
        meshes: List<SceneMeshItem>,
        quads: List<SceneTexturedQuadItem>,
        splats: List<SceneSplatItem> = emptyList(),
        backgroundArgb: Int = Color.rgb(12, 12, 14)
    ): Bitmap {
        val raster = Scene3DRasterizer.renderScene(
            width = width,
            height = height,
            camera = cameraState,
            meshes = meshes,
            quads = quads,
            splats = splats,
            backgroundArgb = backgroundArgb
        )
        return Bitmap.createBitmap(raster.colorArgb, raster.width, raster.height, Bitmap.Config.ARGB_8888)
    }

    /** Converts an Android Bitmap into a compact pure-Kotlin pixel buffer for 3D quad texturing. */
    fun bitmapToTexturedQuad(
        clipId: String,
        src: Bitmap,
        transform: ClipTransform,
        canvasW: Int,
        canvasH: Int,
        maxTexDim: Int = 360,
        yOffset: Float = 0f
    ): SceneTexturedQuadItem {
        val longEdge = maxOf(src.width, src.height).coerceAtLeast(1)
        val texBmp = if (longEdge > maxTexDim) {
            val scale = maxTexDim.toFloat() / longEdge.toFloat()
            Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(8),
                (src.height * scale).toInt().coerceAtLeast(8),
                true
            )
        } else {
            src
        }
        val tw = texBmp.width
        val th = texBmp.height
        val pixels = IntArray(tw * th)
        texBmp.getPixels(pixels, 0, tw, 0, 0, tw, th)
        if (texBmp !== src) texBmp.recycle()

        // Match standard default 16:9 / project aspect nicely at Y=0 viewed from (0, -5, 0) at ~38° vertical FOV
        val fitScale = minOf(canvasW.toFloat() / src.width.coerceAtLeast(1), canvasH.toFloat() / src.height.coerceAtLeast(1))
        val dispW = (src.width * fitScale) / canvasH.coerceAtLeast(1).toFloat()
        val dispH = (src.height * fitScale) / canvasH.coerceAtLeast(1).toFloat()
        val worldHeightSpan = 3.44f // 2 * 5.0 * tan(38° / 2)
        val halfW = dispW * worldHeightSpan * 0.5f
        val halfH = dispH * worldHeightSpan * 0.5f

        return SceneTexturedQuadItem(
            clipId = clipId,
            argbPixels = pixels,
            texWidth = tw,
            texHeight = th,
            modelMat = Scene3DRasterizer.clipTransformToModelMat(transform),
            halfWidth = halfW,
            halfHeight = halfH,
            opacity = transform.opacity.coerceIn(0f, 1f),
            yOffset = yOffset
        )
    }

    /**
     * Converts a rendered 2D clip bitmap + [com.example.model.Extrude3DSpec] into a lit 3D
     * side-wall [SceneMeshItem] plus matching front & back textured quads flush at `±depth/2`.
     */
    fun buildExtrudedClipGeometry(
        clipId: String,
        src: Bitmap,
        transform: ClipTransform,
        extrude: com.example.model.Extrude3DSpec,
        canvasW: Int,
        canvasH: Int,
        shapeSpec: com.example.model.ClipShapeSpec? = null,
        maxTexDim: Int = 360
    ): Pair<SceneMeshItem, List<SceneTexturedQuadItem>> {
        val front = bitmapToTexturedQuad(clipId, src, transform, canvasW, canvasH, maxTexDim, yOffset = -extrude.depth.coerceIn(0.02f, 3f) * 0.5f)
        val back = front.copy(yOffset = extrude.depth.coerceIn(0.02f, 3f) * 0.5f)
        val mesh = if (shapeSpec != null) {
            Extrude3DBuilder.buildShapeExtrusion(
                shapeType = shapeSpec.type,
                halfW = front.halfWidth * shapeSpec.widthFraction.coerceIn(0.05f, 1.0f),
                halfH = front.halfHeight * shapeSpec.heightFraction.coerceIn(0.05f, 1.0f),
                depth = extrude.depth,
                bevel = extrude.bevel,
                sides = shapeSpec.sides,
                cornerRadius = (shapeSpec.cornerRadiusDp / 120f).coerceIn(0.04f, 0.45f),
                sideColorHex = if (extrude.matchFrontColor) shapeSpec.fillColorHex else extrude.sideColorHex,
                shadeSmooth = extrude.shadeSmooth
            )
        } else {
            Extrude3DBuilder.buildExtrudedMeshFromAlphaMask(
                argbPixels = front.argbPixels,
                texWidth = front.texWidth,
                texHeight = front.texHeight,
                halfW = front.halfWidth,
                halfH = front.halfHeight,
                depth = extrude.depth,
                bevel = extrude.bevel,
                sideColorHex = extrude.sideColorHex,
                matchFrontColor = extrude.matchFrontColor,
                shadeSmooth = extrude.shadeSmooth
            )
        }
        val meshItem = SceneMeshItem(
            clipId = clipId,
            meshes = listOf(mesh),
            modelMat = front.modelMat,
            castShadows = extrude.castShadows,
            receiveShadows = true,
            metallic = extrude.metallic,
            roughness = extrude.roughness,
            wireframe = extrude.wireframe,
            opacity = transform.opacity.coerceIn(0f, 1f)
        )
        return meshItem to listOf(front, back)
    }

    /** Renders a standalone transparent ARGB_8888 bitmap for an `OBJECT_3D` timeline clip (used by export fallback). */
    fun renderObject3DBitmap(
        spec: Object3DSpec,
        transform: ClipTransform,
        width: Int,
        height: Int,
        cameraState: ResolvedCameraState = ResolvedCameraState()
    ): Bitmap {
        val w = width.coerceIn(64, 1080)
        val h = height.coerceIn(64, 1080)
        val meshes = resolveMeshesForSpec(spec)
        if (meshes.isEmpty()) return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val item = SceneMeshItem(
            clipId = spec.activePartFilterId ?: "single",
            meshes = meshes,
            modelMat = Scene3DRasterizer.clipTransformToModelMat(transform),
            role = spec.role,
            castShadows = spec.castShadows,
            receiveShadows = spec.receiveShadows,
            wallHoldout = spec.wallHoldout,
            shadowOpacity = spec.shadowOpacity,
            metallic = spec.metallic,
            roughness = spec.roughness,
            wireframe = spec.wireframe,
            overrideColorHex = if (spec.primitive != Primitive3DType.IMPORTED) spec.colorHex else null,
            opacity = transform.opacity
        )
        return renderWorldSceneBitmap(
            width = w,
            height = h,
            cameraState = cameraState,
            meshes = listOf(item),
            quads = emptyList(),
            splats = emptyList(),
            backgroundArgb = Color.TRANSPARENT
        )
    }

    fun resolveMeshesForSpec(spec: Object3DSpec): List<TriMesh> {
        if (spec.primitive != Primitive3DType.IMPORTED || spec.modelUri.isNullOrBlank()) {
            return listOf(Primitive3DGenerator.generate(spec))
        }
        val parsed = modelCache[spec.modelUri] ?: return listOf(Primitive3DGenerator.box(spec.sizeX, spec.sizeY, spec.sizeZ, spec.colorHex))
        val filterId = spec.activePartFilterId
        return if (filterId != null) {
            listOfNotNull(parsed.meshesByPartId[filterId])
        } else {
            parsed.allMeshes()
        }
    }

    /** Renders depth-sorted elliptical Gaussian Splats onto a Canvas in Z-up space. */
    fun drawGaussianSplats(
        canvas: Canvas,
        width: Float,
        height: Float,
        splats: List<SplatPoint>,
        vp: Mat4,
        splatScale: Float = 1.0f,
        opacity: Float = 0.9f
    ) {
        if (splats.isEmpty()) return
        data class ProjSplat(val x: Float, val y: Float, val r: Float, val depth: Float, val color: Int)
        val projected = ArrayList<ProjSplat>(splats.size)
        for (sp in splats) {
            val p = vp.projectToScreen(Vec3(sp.x, sp.y, sp.z), width, height)
            if (!p.visible) continue
            val rad = ((sp.scaleX * splatScale * width) / p.w.coerceAtLeast(0.4f)).coerceIn(2.0f, 32f)
            val a = ((sp.opacity * opacity) * 255f).toInt().coerceIn(8, 255)
            val r = ((sp.colorArgb shr 16) and 0xFF).toInt()
            val g = ((sp.colorArgb shr 8) and 0xFF).toInt()
            val b = (sp.colorArgb and 0xFF).toInt()
            projected.add(ProjSplat(p.sx, p.sy, rad, p.depth, Color.argb(a, r, g, b)))
        }
        projected.sortByDescending { it.depth }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (ps in projected) {
            paint.color = ps.color
            canvas.drawCircle(ps.x, ps.y, ps.r, paint)
        }
    }
}
