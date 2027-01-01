package com.example

import com.example.engine.ShapeAndMaskEngine
import com.example.engine.TransformMath
import com.example.engine.scene3d.MarkerCameraMath
import com.example.engine.scene3d.Mat4
import com.example.engine.scene3d.Model3DParser
import com.example.engine.scene3d.MotionPathMath
import com.example.engine.scene3d.Primitive3DGenerator
import com.example.engine.scene3d.ResolvedCameraState
import com.example.engine.scene3d.Scene3DRasterizer
import com.example.engine.scene3d.SceneMeshItem
import com.example.engine.scene3d.SceneTexturedQuadItem
import com.example.engine.scene3d.Vec3
import com.example.model.ActiveCameraKeyframe
import com.example.model.Camera3DSpec
import com.example.model.CameraKeyframe
import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.EffectKeyframe
import com.example.model.EffectType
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
import com.example.model.Viewport3DCameraState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot

class Scene3DAndPathSuiteTest {

    @Test
    fun allEightProceduralPrimitivesHaveValidGeometryAndFiniteNormals() {
        val builtIn = Primitive3DType.entries.filter { it != Primitive3DType.IMPORTED }
        assertEquals(8, builtIn.size)
        for (prim in builtIn) {
            val mesh = Primitive3DGenerator.generate(prim)
            assertTrue("Expected vertices for $prim", mesh.vertexCount >= 4)
            assertTrue("Expected triangles for $prim", mesh.triangleCount >= 2)
            assertEquals("Normals must match vertices for $prim", mesh.vertices.size, mesh.normals.size)
            for (idx in mesh.indices) {
                assertTrue("Index out of range for $prim", idx in 0 until mesh.vertexCount)
            }
            for (n in mesh.normals) {
                assertTrue("Non-finite normal for $prim", n.isFinite())
            }
        }
    }

    @Test
    fun objMultiPartCarDetectsBodyParentAndPreservesWheelHierarchy() {
        val obj = """
            o car_body
            v -1 0 -2
            v 1 0 -2
            v 1 0 2
            v -1 0 2
            f 1 2 3 4
            o wheel_front_left
            v -1.2 -0.3 1.0
            v -1.0 -0.3 1.0
            v -1.0 0.3 1.0
            v -1.2 0.3 1.0
            f 5 6 7 8
            o wheel_front_right
            v 1.0 -0.3 1.0
            v 1.2 -0.3 1.0
            v 1.2 0.3 1.0
            v 1.0 0.3 1.0
            f 9 10 11 12
        """.trimIndent()
        val parsed = Model3DParser.parse("car.obj", obj.toByteArray())
        assertEquals("OBJ", parsed.format)
        assertEquals(3, parsed.parts.size)
        val body = parsed.parts.first { it.name == "car_body" }
        assertEquals(null, body.parentPartId)
        val fl = parsed.parts.first { it.name == "wheel_front_left" }
        val fr = parsed.parts.first { it.name == "wheel_front_right" }
        assertEquals("car_body", fl.parentPartId)
        assertEquals("car_body", fr.parentPartId)
        assertEquals(3, parsed.meshesByPartId.size)
    }

    @Test
    fun stlAsciiAndBinaryParsersProduceValidMeshes() {
        val asciiStl = """
            solid tri
              facet normal 0 0 1
                outer loop
                  vertex 0 0 0
                  vertex 1 0 0
                  vertex 0 1 0
                endloop
              endfacet
            endsolid tri
        """.trimIndent()
        val parsedAscii = Model3DParser.parse("tri.stl", asciiStl.toByteArray())
        assertEquals("STL", parsedAscii.format)
        assertEquals(1, parsedAscii.meshesByPartId.values.first().triangleCount)

        val buf = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(80, 1)
        buf.putFloat(84 + 12, 0f); buf.putFloat(84 + 16, 0f); buf.putFloat(84 + 20, 0f)
        buf.putFloat(84 + 24, 1f); buf.putFloat(84 + 28, 0f); buf.putFloat(84 + 32, 0f)
        buf.putFloat(84 + 36, 0f); buf.putFloat(84 + 40, 1f); buf.putFloat(84 + 44, 0f)
        val parsedBin = Model3DParser.parse("tri.stl", buf.array())
        assertEquals("STL", parsedBin.format)
        assertEquals(1, parsedBin.meshesByPartId.values.first().triangleCount)
    }

    @Test
    fun plyAndSplatGaussianParsersDecodePoints() {
        val ply = """
            ply
            format ascii 1.0
            element vertex 2
            property float x
            property float y
            property float z
            property float f_dc_0
            property float f_dc_1
            property float f_dc_2
            end_header
            0.1 0.2 0.3 0.5 0.1 -0.2
            -0.5 0.4 0.1 0.0 0.8 0.2
        """.trimIndent()
        val parsedPly = Model3DParser.parse("cloud.ply", ply.toByteArray())
        assertEquals("PLY_SPLAT", parsedPly.format)
        assertEquals(2, parsedPly.splats.size)

        val splatBuf = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        splatBuf.putFloat(0, 1f); splatBuf.putFloat(4, 2f); splatBuf.putFloat(8, 3f)
        splatBuf.putFloat(12, 0.05f); splatBuf.putFloat(16, 0.05f); splatBuf.putFloat(20, 0.05f)
        splatBuf.put(24, 255.toByte()); splatBuf.put(25, 128.toByte()); splatBuf.put(26, 64.toByte()); splatBuf.put(27, 220.toByte())
        val parsedSplat = Model3DParser.parse("scene.splat", splatBuf.array())
        assertEquals("SPLAT", parsedSplat.format)
        assertEquals(2, parsedSplat.splats.size)
        assertEquals(1f, parsedSplat.splats[0].x, 1e-4f)
        assertEquals(2f, parsedSplat.splats[0].z, 1e-4f) // Y-up mapped to Z-up
    }

    @Test
    fun gltfNodeHierarchyPreservesParentChild() {
        val gltf = """
            {
              "nodes": [
                { "name": "Chassis", "children": [1, 2], "translation": [0, 0, 0] },
                { "name": "WheelL", "translation": [-1, 0, 1] },
                { "name": "WheelR", "translation": [1, 0, 1] }
              ]
            }
        """.trimIndent()
        val parsed = Model3DParser.parse("car.gltf", gltf.toByteArray())
        assertEquals("GLTF", parsed.format)
        assertEquals(3, parsed.parts.size)
        val chassis = parsed.parts[0]
        assertEquals(null, chassis.parentPartId)
        assertEquals(chassis.id, parsed.parts[1].parentPartId)
        assertEquals(chassis.id, parsed.parts[2].parentPartId)
    }

    @Test
    fun zUpProjectionMapsXRightYDepthZUp() {
        val view = Mat4.lookAtZUp(eye = Vec3(0f, -5f, 0f), target = Vec3.Zero, up = Vec3.UnitZ)
        val proj = Mat4.perspective(fovDeg = 50f, aspect = 16f / 9f, near = 0.1f, far = 100f)
        val vp = proj * view
        val center = vp.projectToScreen(Vec3.Zero, 1000f, 500f)
        val right = vp.projectToScreen(Vec3(1f, 0f, 0f), 1000f, 500f)
        val up = vp.projectToScreen(Vec3(0f, 0f, 1f), 1000f, 500f)
        val forward = vp.projectToScreen(Vec3(0f, 2f, 0f), 1000f, 500f)
        assertTrue(center.visible && right.visible && up.visible && forward.visible)
        assertTrue("+X must project right of center", right.sx > center.sx)
        assertTrue("+Z must project above center (smaller screen Y)", up.sy < center.sy)
        assertTrue("+Y must project further in depth", forward.w > center.w)
    }

    @Test
    fun motionPathEvaluatesSplineAndAutoOrient() {
        val spec = MotionPathSpec(
            enabled = true,
            autoOrient = true,
            ease = KeyframeEase.LINEAR,
            points = listOf(
                MotionPathPoint(x = -0.5f, y = 0f, z = 0f),
                MotionPathPoint(x = 0.5f, y = 0f, z = 0.4f)
            )
        )
        val mid = MotionPathMath.evaluateAt(spec, 0.5f)
        assertNotNull(mid)
        assertEquals(0f, mid!!.x, 0.02f)
        assertEquals(0.2f, mid.z, 0.02f)
        assertEquals(0f, mid.autoOrientDeg, 1f)
    }

    @Test
    fun markerCameraMathSwitchesAndBlendsFov() {
        val camA = TimelineClip(
            id = "camA", assetId = "a", name = "Cam A", uriString = "", type = MediaType.CAMERA_3D,
            trackId = "CAM1", startTimeMs = 0L, durationMs = 10000L, sourceDurationMs = 10000L,
            camera3D = Camera3DSpec(fovDeg = 35f), transform = ClipTransform(offsetX = -0.2f)
        )
        val camB = TimelineClip(
            id = "camB", assetId = "b", name = "Cam B", uriString = "", type = MediaType.CAMERA_3D,
            trackId = "CAM1", startTimeMs = 0L, durationMs = 10000L, sourceDurationMs = 10000L,
            camera3D = Camera3DSpec(fovDeg = 75f), transform = ClipTransform(offsetX = 0.4f)
        )
        val markers = listOf(
            TimelineMarker(id = "m1", timeMs = 0L, cameraClipId = "camA", cameraTransitionMs = 0L),
            TimelineMarker(id = "m2", timeMs = 2000L, cameraClipId = "camB", cameraFovDeg = 85f, cameraTransitionMs = 1000L, cameraEase = KeyframeEase.LINEAR)
        )
        val at1000 = MarkerCameraMath.resolveAt(1000L, listOf(camA, camB), markers)
        val at2500 = MarkerCameraMath.resolveAt(2500L, listOf(camA, camB), markers)
        val at3200 = MarkerCameraMath.resolveAt(3200L, listOf(camA, camB), markers)
        assertEquals("camA", at1000.activeClipId)
        assertEquals(35f, at1000.fovDeg, 0.5f)
        assertEquals("camB", at2500.activeClipId)
        assertEquals(60f, at2500.fovDeg, 1.0f) // midpoint blend 35 -> 85
        assertEquals(85f, at3200.fovDeg, 0.5f)
    }

    @Test
    fun applyAllKeyframesEaseRespectsTargetVsWholeClip() {
        val clip = TimelineClip(
            id = "c1", assetId = "a", name = "Clip", uriString = "", type = MediaType.VIDEO,
            trackId = "V1", startTimeMs = 0L, durationMs = 5000L, sourceDurationMs = 5000L,
            keyframes = listOf(
                ClipKeyframe(timeOffsetMs = 0L, ease = KeyframeEase.LINEAR),
                ClipKeyframe(timeOffsetMs = 2000L, ease = KeyframeEase.LINEAR)
            ),
            effects = listOf(
                ClipEffect(
                    id = "e1", type = EffectType.GLOW,
                    keyframes = listOf(EffectKeyframe(timeOffsetMs = 0L, intensity = 0.5f, ease = KeyframeEase.LINEAR))
                )
            )
        )
        val targetOnly = TransformMath.withAllKeyframesEase(clip, "__GENERAL__", KeyframeEase.BOUNCE, null, null, applyWholeClip = false)
        assertTrue(targetOnly.keyframes.all { it.ease == KeyframeEase.BOUNCE })
        assertTrue(targetOnly.effects.first().keyframes.all { it.ease == KeyframeEase.LINEAR })

        val wholeClip = TransformMath.withAllKeyframesEase(clip, "__GENERAL__", KeyframeEase.SMOOTH, null, null, applyWholeClip = true)
        assertTrue(wholeClip.keyframes.all { it.ease == KeyframeEase.SMOOTH })
        assertTrue(wholeClip.effects.first().keyframes.all { it.ease == KeyframeEase.SMOOTH })
    }

    @Test
    fun objectTrackerFollowsMovingPatchAccurately() {
        val w = 80
        val h = 60
        fun makeFrame(cx: Int, cy: Int): FloatArray {
            val luma = FloatArray(w * h) { 0.1f }
            for (y in (cy - 4)..(cy + 4)) {
                for (x in (cx - 4)..(cx + 4)) {
                    if (x in 0 until w && y in 0 until h) {
                        luma[y * w + x] = 0.9f
                    }
                }
            }
            return luma
        }
        val frame0 = makeFrame(25, 30)
        val frame1 = makeFrame(37, 34)
        val template = ShapeAndMaskEngine.extractPatch(frame0, w, h, 25, 30, 5, 5)
        val match = ShapeAndMaskEngine.trackTemplateLuma(
            currLuma = frame1, w = w, h = h,
            anchorPatch = template, adaptivePatch = template,
            patchW = 11, patchH = 11,
            predCenterX = 25f / w, predCenterY = 30f / h,
            coarseSearchR = 18
        )
        val matchPx = match.x * w
        val matchPy = match.y * h
        assertTrue("Expected displacement match near (37, 34), got ($matchPx, $matchPy)",
            abs(matchPx - 37f) <= 1.5f && abs(matchPy - 34f) <= 1.5f)
        assertTrue("Expected high confidence, got ${match.confidence}", match.confidence > 0.7f)
    }

    private fun axisSpan(vertices: FloatArray, axis: Int): Float {
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        var i = axis
        while (i < vertices.size) {
            val v = vertices[i]
            if (v < lo) lo = v
            if (v > hi) hi = v
            i += 3
        }
        return hi - lo
    }

    private fun axisMaxAbs(vertices: FloatArray, axis: Int): Float {
        var best = 0f
        var i = axis
        while (i < vertices.size) {
            val a = abs(vertices[i])
            if (a > best) best = a
            i += 3
        }
        return best
    }

    private fun posMat(x: Float, y: Float, z: Float): Mat4 =
        Mat4.modelZUp(posX = x, posY = y, posZ = z, pitchXDeg = 0f, rollYDeg = 0f, yawZDeg = 0f)

    @Test
    fun editablePrimitiveDimensionsChangeMeshExtentsAndTessellation() {
        val boxMesh = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 2.0f, sizeY = 0.5f, sizeZ = 3.0f)
        )
        assertEquals(2.0f, axisSpan(boxMesh.vertices, 0), 1e-3f)
        assertEquals(0.5f, axisSpan(boxMesh.vertices, 1), 1e-3f)
        assertEquals(3.0f, axisSpan(boxMesh.vertices, 2), 1e-3f)

        val cylLo = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CYLINDER, radius = 0.4f, height = 2.0f, radialSegments = 8)
        )
        val cylHi = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CYLINDER, radius = 0.8f, height = 3.0f, radialSegments = 32)
        )
        assertTrue("Higher radial segments must yield more triangles", cylHi.triangleCount > cylLo.triangleCount)
        assertEquals(2.0f, axisSpan(cylLo.vertices, 2), 1e-3f)
        assertEquals(3.0f, axisSpan(cylHi.vertices, 2), 1e-3f)

        val torus = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.TORUS, radius = 1.2f, innerRadius = 0.3f, radialSegments = 24, heightSegments = 12)
        )
        assertEquals(1.5f, axisMaxAbs(torus.vertices, 0), 0.05f)
    }

    @Test
    fun wallOccluderStrictlyHidesBehindMeshAndQuad() {
        val cam = ResolvedCameraState(eye = Vec3(0f, -5f, 0f), target = Vec3.Zero, fovDeg = 45f)
        val wallMesh = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 4.0f, sizeY = 0.2f, sizeZ = 4.0f, colorHex = 0xFF00FF00)
        )
        val behindMesh = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 2.0f, sizeY = 1.0f, sizeZ = 2.0f, colorHex = 0xFFFF0000)
        )
        val solidRedQuad = IntArray(4 * 4) { 0xFFFF0000.toInt() }
        val wallShaded = Scene3DRasterizer.renderScene(
            width = 64,
            height = 64,
            camera = cam,
            meshes = listOf(
                SceneMeshItem(
                    clipId = "wall",
                    meshes = listOf(wallMesh),
                    modelMat = posMat(0f, -1f, 0f),
                    role = Object3DRole.WALL,
                    wallHoldout = false
                ),
                SceneMeshItem(
                    clipId = "behind",
                    meshes = listOf(behindMesh),
                    modelMat = posMat(0f, 2f, 0f),
                    role = Object3DRole.NORMAL
                )
            ),
            quads = listOf(
                SceneTexturedQuadItem(
                    clipId = "quad_behind",
                    argbPixels = solidRedQuad,
                    texWidth = 4,
                    texHeight = 4,
                    modelMat = posMat(0f, 1.5f, 0f),
                    halfWidth = 1.5f,
                    halfHeight = 1.5f
                )
            ),
            backgroundArgb = 0x00000000
        )
        val centerShaded = wallShaded.colorArgb[32 * 64 + 32]
        val rShaded = (centerShaded ushr 16) and 0xFF
        val gShaded = (centerShaded ushr 8) and 0xFF
        assertTrue("Shaded green wall must occlude red objects behind it (r=$rShaded, g=$gShaded)", gShaded > rShaded + 40)

        val wallHoldout = Scene3DRasterizer.renderScene(
            width = 64,
            height = 64,
            camera = cam,
            meshes = listOf(
                SceneMeshItem(
                    clipId = "wall",
                    meshes = listOf(wallMesh),
                    modelMat = posMat(0f, -1f, 0f),
                    role = Object3DRole.WALL,
                    wallHoldout = true
                ),
                SceneMeshItem(
                    clipId = "behind",
                    meshes = listOf(behindMesh),
                    modelMat = posMat(0f, 2f, 0f),
                    role = Object3DRole.NORMAL
                )
            ),
            quads = listOf(
                SceneTexturedQuadItem(
                    clipId = "quad_behind",
                    argbPixels = solidRedQuad,
                    texWidth = 4,
                    texHeight = 4,
                    modelMat = posMat(0f, 1.5f, 0f),
                    halfWidth = 1.5f,
                    halfHeight = 1.5f
                )
            ),
            backgroundArgb = 0x00000000
        )
        val centerHoldout = wallHoldout.colorArgb[32 * 64 + 32]
        assertEquals("Holdout wall must leave background transparent while hiding behind geometry", 0x00000000, centerHoldout)
    }

    @Test
    fun shadowCatcherIsTransparentInLightAndDarkInShadow() {
        val cam = ResolvedCameraState(eye = Vec3(0f, -6f, 4.5f), target = Vec3.Zero, fovDeg = 45f)
        val groundMesh = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 8f, sizeY = 8f, sizeZ = 0.05f)
        )
        val casterMesh = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 1.4f, sizeY = 1.4f, sizeZ = 1.4f, colorHex = 0xFFFFFFFF)
        )
        val frame = Scene3DRasterizer.renderScene(
            width = 96,
            height = 96,
            camera = cam,
            meshes = listOf(
                SceneMeshItem(
                    clipId = "catcher",
                    meshes = listOf(groundMesh),
                    modelMat = posMat(0f, 0f, 0f),
                    role = Object3DRole.SHADOW_CATCHER,
                    castShadows = false,
                    receiveShadows = true,
                    shadowOpacity = 0.7f
                ),
                SceneMeshItem(
                    clipId = "caster",
                    meshes = listOf(casterMesh),
                    modelMat = posMat(0f, 0f, 1.6f),
                    role = Object3DRole.NORMAL,
                    castShadows = true
                )
            ),
            backgroundArgb = 0x00000000,
            lightDir = Vec3(0f, 0f, 1f)
        )
        // Lit corner pixel should stay transparent; center directly under cube should have non-zero dark shadow alpha
        val litAlpha = (frame.colorArgb[65 * 96 + 10] ushr 24) and 0xFF
        assertEquals("Lit region on shadow catcher must remain transparent", 0, litAlpha)
        var maxShadowAlpha = 0
        for (y in 40..72) {
            for (x in 30..66) {
                val px = frame.colorArgb[y * 96 + x]
                val a = (px ushr 24) and 0xFF
                val r = (px ushr 16) and 0xFF
                if (a > 0 && r < 40) {
                    if (a > maxShadowAlpha) maxShadowAlpha = a
                }
            }
        }
        assertTrue("Expected cast shadow pixels under cube (maxShadowAlpha=$maxShadowAlpha)", maxShadowAlpha >= 100)
    }

    @Test
    fun transparentPngQuadLetsBehindObjectShowAndClipsNearPlaneCleanly() {
        val cam = ResolvedCameraState(eye = Vec3(0f, -4f, 0f), target = Vec3.Zero, fovDeg = 50f, nearClip = 0.1f)
        val blueBehind = Primitive3DGenerator.generate(
            Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 2.0f, sizeY = 1.0f, sizeZ = 2.0f, colorHex = 0xFF0000FF)
        )
        // 8x8 PNG with opaque red border and fully transparent center hole
        val pngTex = IntArray(64) { idx ->
            val x = idx % 8
            val y = idx / 8
            if (x in 2..5 && y in 2..5) 0x00000000 else 0xFFFF0000.toInt()
        }
        val frame = Scene3DRasterizer.renderScene(
            width = 64,
            height = 64,
            camera = cam,
            meshes = listOf(
                SceneMeshItem(
                    clipId = "behind",
                    meshes = listOf(blueBehind),
                    modelMat = posMat(0f, 2f, 0f)
                )
            ),
            quads = listOf(
                SceneTexturedQuadItem(
                    clipId = "png_plane",
                    argbPixels = pngTex,
                    texWidth = 8,
                    texHeight = 8,
                    modelMat = posMat(0f, -1f, 0f),
                    halfWidth = 1.0f,
                    halfHeight = 1.0f
                )
            ),
            backgroundArgb = 0x00000000
        )
        val center = frame.colorArgb[32 * 64 + 32]
        val cR = (center ushr 16) and 0xFF
        val cB = center and 0xFF
        assertTrue("Transparent PNG center must reveal blue cube behind (r=$cR, b=$cB)", cB > cR + 50)

        // Now place a quad straddling behind nearClip — Sutherland-Hodgman clipping must still render visible part
        val straddleQuad = IntArray(4 * 4) { 0xFF00FF00.toInt() }
        val nearFrame = Scene3DRasterizer.renderScene(
            width = 64,
            height = 64,
            camera = cam,
            meshes = emptyList(),
            quads = listOf(
                SceneTexturedQuadItem(
                    clipId = "near_plane",
                    argbPixels = straddleQuad,
                    texWidth = 4,
                    texHeight = 4,
                    modelMat = Mat4.modelZUp(posX = 0f, posY = -3.8f, posZ = 0f, pitchXDeg = 0f, rollYDeg = 0f, yawZDeg = 60f),
                    halfWidth = 2.0f,
                    halfHeight = 1.5f
                )
            ),
            backgroundArgb = 0x00000000
        )
        val visibleGreenPixels = nearFrame.colorArgb.count { ((it ushr 24) and 0xFF) > 0 && ((it ushr 8) and 0xFF) > 100 }
        assertTrue("Near-plane-straddling plane must remain visible via triangle clipping (count=$visibleGreenPixels)", visibleGreenPixels > 50)
    }

    @Test
    fun cameraEulerRotationShiftsProjectionWhenAutoLookAtDisabled() {
        val baseCam = TimelineClip(
            id = "cam1", assetId = "a", name = "Cam", uriString = "", type = MediaType.CAMERA_3D,
            trackId = "CAM1", startTimeMs = 0L, durationMs = 5000L, sourceDurationMs = 5000L,
            camera3D = Camera3DSpec(autoLookAt = false, yawDeg = 0f, pitchDeg = 0f),
            transform = ClipTransform(depthY = -1.5f)
        )
        val yawedCam = baseCam.copy(
            camera3D = Camera3DSpec(autoLookAt = false, yawDeg = 20f, pitchDeg = -10f)
        )
        val r0 = MarkerCameraMath.resolveAt(0L, listOf(baseCam), emptyList())
        val r1 = MarkerCameraMath.resolveAt(0L, listOf(yawedCam), emptyList())
        val p0 = r0.vpMatrix(16f / 9f).projectToScreen(Vec3.Zero, 1000f, 560f)
        val p1 = r1.vpMatrix(16f / 9f).projectToScreen(Vec3.Zero, 1000f, 560f)
        assertTrue("Yaw/Pitch rotation must shift projected world origin",
            abs(p1.sx - p0.sx) > 50f && abs(p1.sy - p0.sy) > 30f)
    }

    @Test
    fun cameraKeyframeInterpolationBlendsOpticsAndRotation() {
        val spec = Camera3DSpec(
            keyframes = listOf(
                CameraKeyframe(timeOffsetMs = 0L, fovDeg = 30f, pitchDeg = 0f, yawDeg = 0f, focusDistance = 2f, exposureEv = -1f, ease = KeyframeEase.LINEAR),
                CameraKeyframe(timeOffsetMs = 1000L, fovDeg = 70f, pitchDeg = 20f, yawDeg = 40f, focusDistance = 10f, exposureEv = 1f, ease = KeyframeEase.LINEAR)
            )
        )
        val mid = MarkerCameraMath.evaluateSpecAt(spec, 500L)
        assertEquals(50f, mid.fovDeg, 0.5f)
        assertEquals(10f, mid.pitchDeg, 0.5f)
        assertEquals(20f, mid.yawDeg, 0.5f)
        assertEquals(6f, mid.focusDistance, 0.5f)
        assertEquals(0f, mid.exposureEv, 0.1f)
    }

    @Test
    fun cameraRiding3DCircularTemplateStaysAtConstantRadiusAroundOrigin() {
        val cfg = MotionPathTemplateConfig(
            type = MotionPathTemplateType.CIRCLE,
            plane = MotionPathPlane.XY,
            radiusX = 1.0f,
            radiusY = 1.0f,
            pointCount = 12,
            centerX = 0f,
            centerY = 1.0f,
            centerZ = 0.2f
        )
        val (pts, closed) = MotionPathMath.generateTemplate(cfg)
        assertTrue(closed)
        assertEquals(12, pts.size)
        val cam = TimelineClip(
            id = "camOrbit", assetId = "a", name = "Orbit Cam", uriString = "", type = MediaType.CAMERA_3D,
            trackId = "CAM1", startTimeMs = 0L, durationMs = 4000L, sourceDurationMs = 4000L,
            camera3D = Camera3DSpec(autoLookAt = true, targetX = 0f, targetY = 0f, targetZ = 0f),
            transform = ClipTransform(offsetX = 0f, depthY = -1.0f, posZ = 0f),
            motionPath = MotionPathSpec(enabled = true, closed = true, space3D = true, ease = KeyframeEase.LINEAR, points = pts)
        )
        val radii = listOf(0L, 1000L, 2000L, 3000L).map { ms ->
            val st = MarkerCameraMath.resolveAt(ms, listOf(cam), emptyList())
            hypot(st.eye.x.toDouble(), st.eye.y.toDouble()).toFloat()
        }
        val minR = radii.min()
        val maxR = radii.max()
        assertTrue("Expected camera orbit radius to stay near-constant around origin, got $radii", (maxR - minR) < 0.35f)
    }

    @Test
    fun motionPathTemplatesGenerateExpectedShapes() {
        val (spiralPts, spiralClosed) = MotionPathMath.generateTemplate(
            MotionPathTemplateConfig(type = MotionPathTemplateType.SPIRAL, turns = 2f, pointCount = 16, heightZ = 1.0f)
        )
        assertEquals(false, spiralClosed)
        assertEquals(16, spiralPts.size)
        assertTrue("Spiral height should climb monotonically", spiralPts.last().z > spiralPts.first().z + 0.5f)

        val (fig8Pts, fig8Closed) = MotionPathMath.generateTemplate(
            MotionPathTemplateConfig(type = MotionPathTemplateType.FIGURE_8, pointCount = 16)
        )
        assertTrue(fig8Closed)
        assertEquals(16, fig8Pts.size)

        val (linePts, lineClosed) = MotionPathMath.generateTemplate(
            MotionPathTemplateConfig(type = MotionPathTemplateType.LINE, pointCount = 4)
        )
        assertEquals(false, lineClosed)
        assertEquals(4, linePts.size)

        val (arcPts, arcClosed) = MotionPathMath.generateTemplate(
            MotionPathTemplateConfig(type = MotionPathTemplateType.ARC, sweepDeg = 180f, pointCount = 6)
        )
        assertEquals(false, arcClosed)
        assertEquals(6, arcPts.size)

        val (sqPts, sqClosed) = MotionPathMath.generateTemplate(
            MotionPathTemplateConfig(type = MotionPathTemplateType.SQUARE, radiusX = 0.8f, radiusY = 0.6f)
        )
        assertTrue(sqClosed)
        assertEquals(4, sqPts.size)
    }

    @Test
    fun manualActiveCameraKeyframesWorkWithMarkersAndLockExport() {
        val camA = TimelineClip(
            id = "camA", assetId = "a", name = "Cam A", uriString = "", type = MediaType.CAMERA_3D,
            trackId = "CAM1", startTimeMs = 0L, durationMs = 10000L, sourceDurationMs = 10000L,
            camera3D = Camera3DSpec(fovDeg = 35f), transform = ClipTransform(offsetX = -0.3f)
        )
        val camB = TimelineClip(
            id = "camB", assetId = "b", name = "Cam B", uriString = "", type = MediaType.CAMERA_3D,
            trackId = "CAM1", startTimeMs = 0L, durationMs = 10000L, sourceDurationMs = 10000L,
            camera3D = Camera3DSpec(fovDeg = 60f), transform = ClipTransform(offsetX = 0.4f)
        )
        val markers = listOf(
            TimelineMarker(
                id = "m1", timeMs = 2000L, label = "Marker Cut",
                cameraClipId = "camA", cameraFovDeg = 82f, focusDistance = 7.5f, apertureFStop = 2.0f,
                cameraTransitionMs = 0L
            )
        )
        val manualKfs = listOf(
            ActiveCameraKeyframe(id = "k0", timeMs = 0L, cameraClipId = "camA"),
            ActiveCameraKeyframe(id = "k1", timeMs = 2000L, cameraClipId = "camB"), // overrides camera while keeping marker FOV/focus/aperture
            ActiveCameraKeyframe(id = "k2", timeMs = 5000L, cameraClipId = "camA", transitionMs = 1000L, ease = KeyframeEase.LINEAR)
        )
        val at500 = MarkerCameraMath.resolveAt(500L, listOf(camA, camB), markers, manualKfs)
        assertEquals("camA", at500.activeClipId)

        val at2500 = MarkerCameraMath.resolveAt(2500L, listOf(camA, camB), markers, manualKfs)
        assertEquals("Manual keyframe must override camera clip at shared timestamp", "camB", at2500.activeClipId)
        assertEquals("Marker FOV override must be preserved", 82f, at2500.fovDeg, 0.2f)
        assertEquals("Marker focus override must be preserved", 7.5f, at2500.focusDistance, 0.2f)
        assertEquals("Marker aperture override must be preserved", 2.0f, at2500.apertureFStop, 0.1f)
        assertTrue("Marker aperture/focus override must enable DoF", at2500.dofEnabled)

        val at5500 = MarkerCameraMath.resolveAt(5500L, listOf(camA, camB), markers, manualKfs)
        assertEquals("camA", at5500.activeClipId)
        assertEquals("Smooth active-camera transition must blend FOV at midpoint", (82f + 35f) * 0.5f, at5500.fovDeg, 1.0f)

        // Export parity: passing null viewport3DCamera always returns the exact active camera state
        val freeOrbit = Viewport3DCameraState(useFreeOrbit = true, yawDeg = 120f, pitchDeg = 45f)
        val exportCam = MarkerCameraMath.resolveViewportCamera(at2500, null)
        val orbitCam = MarkerCameraMath.resolveViewportCamera(at2500, freeOrbit)
        assertEquals(at2500.eye.x, exportCam.eye.x, 1e-4f)
        assertEquals(at2500.eye.y, exportCam.eye.y, 1e-4f)
        assertTrue("Free orbit must differ from export camera", abs(orbitCam.eye.x - exportCam.eye.x) > 0.5f)
    }

    @Test
    fun cameraOpticsValidateApertureFocusSensorExposureVignetteAndShift() {
        // Exact focus plane must have zero blur
        val inFocus = MarkerCameraMath.computeDofBlurRadiusPx(
            distanceM = 5.0f, focusDistanceM = 5.0f, focalLengthMm = 35f, apertureFStop = 1.4f, viewportHeightPx = 540f, sensorHeightMm = 24f
        )
        assertEquals(0f, inFocus, 1e-4f)

        // Visible out-of-focus blur at typical 35mm f/2.8 focused at 5m, subject at 12m
        val f14 = MarkerCameraMath.computeDofBlurRadiusPx(12f, 5f, 35f, 1.4f, 540f, 24f)
        val f28 = MarkerCameraMath.computeDofBlurRadiusPx(12f, 5f, 35f, 2.8f, 540f, 24f)
        val f16 = MarkerCameraMath.computeDofBlurRadiusPx(12f, 5f, 35f, 16f, 540f, 24f)
        assertTrue("Expected f/2.8 out-of-focus blur above threshold (got $f28)", f28 > 0.8f)
        assertTrue("Wider aperture must blur more (f1.4=$f14, f2.8=$f28, f16=$f16)", f14 > f28 && f28 > f16)

        // Smaller sensor height scales DoF CoC fraction differently
        val phoneBlur = MarkerCameraMath.computeDofBlurRadiusPx(12f, 5f, 35f, 2.8f, 540f, 5.7f)
        assertTrue("Smaller sensor height must yield larger relative CoC (ff=$f28, phone=$phoneBlur)", phoneBlur > f28)

        // Exposure EV, Vignette, and Lens Shift in actual 3D rasterizer
        val cube = Primitive3DGenerator.generate(Object3DSpec(primitive = Primitive3DType.CUBE, sizeX = 2.2f, sizeY = 2.2f, sizeZ = 2.2f, colorHex = 0xFF808080))
        val neutral = Scene3DRasterizer.renderScene(
            width = 64, height = 64,
            camera = ResolvedCameraState(eye = Vec3(0f, -4f, 0f), target = Vec3.Zero, exposureEv = 0f, vignetteStrength = 0f),
            meshes = listOf(SceneMeshItem("c", listOf(cube), posMat(0f, 0f, 0f))),
            backgroundArgb = 0xFF202020.toInt()
        )
        val bright = Scene3DRasterizer.renderScene(
            width = 64, height = 64,
            camera = ResolvedCameraState(eye = Vec3(0f, -4f, 0f), target = Vec3.Zero, exposureEv = 1.5f, vignetteStrength = 0f),
            meshes = listOf(SceneMeshItem("c", listOf(cube), posMat(0f, 0f, 0f))),
            backgroundArgb = 0xFF202020.toInt()
        )
        val vig = Scene3DRasterizer.renderScene(
            width = 64, height = 64,
            camera = ResolvedCameraState(eye = Vec3(0f, -4f, 0f), target = Vec3.Zero, exposureEv = 0f, vignetteStrength = 0.9f),
            meshes = listOf(SceneMeshItem("c", listOf(cube), posMat(0f, 0f, 0f))),
            backgroundArgb = 0xFF404040.toInt()
        )
        val nLuma = (neutral.colorArgb[32 * 64 + 32] ushr 16) and 0xFF
        val bLuma = (bright.colorArgb[32 * 64 + 32] ushr 16) and 0xFF
        assertTrue("Positive EV exposure must brighten pixels (neutral=$nLuma, bright=$bLuma)", bLuma > nLuma + 20)

        val vigCenter = (vig.colorArgb[32 * 64 + 32] ushr 16) and 0xFF
        val vigCorner = (vig.colorArgb[1 * 64 + 1] ushr 16) and 0xFF
        assertTrue("Vignette must darken corners relative to center (center=$vigCenter, corner=$vigCorner)", vigCorner < vigCenter)

        // Lens shift moves projected origin horizontally
        val noShift = ResolvedCameraState(eye = Vec3(0f, -5f, 0f), target = Vec3.Zero, lensShiftX = 0f)
            .vpMatrix(16f / 9f).projectToScreen(Vec3.Zero, 1000f, 560f)
        val shifted = ResolvedCameraState(eye = Vec3(0f, -5f, 0f), target = Vec3.Zero, lensShiftX = 0.25f)
            .vpMatrix(16f / 9f).projectToScreen(Vec3.Zero, 1000f, 560f)
        assertTrue("Lens shift X must move projected origin horizontally", abs(shifted.sx - noShift.sx) > 40f)
    }
}
