package com.example

import com.example.engine.ShapeAndMaskEngine
import com.example.engine.TransformMath
import com.example.engine.scene3d.MarkerCameraMath
import com.example.engine.scene3d.Mat4
import com.example.engine.scene3d.Model3DParser
import com.example.engine.scene3d.MotionPathMath
import com.example.engine.scene3d.Primitive3DGenerator
import com.example.engine.scene3d.Vec3
import com.example.model.Camera3DSpec
import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.EffectKeyframe
import com.example.model.EffectType
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.MotionPathPoint
import com.example.model.MotionPathSpec
import com.example.model.Primitive3DType
import com.example.model.TimelineClip
import com.example.model.TimelineMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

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
}
