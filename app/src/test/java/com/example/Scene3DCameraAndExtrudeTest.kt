package com.example

import com.example.engine.TransformMath
import com.example.engine.scene3d.Extrude3DBuilder
import com.example.engine.scene3d.MarkerCameraMath
import com.example.engine.scene3d.ResolvedCameraState
import com.example.engine.scene3d.Vec3
import com.example.engine.scene3d.Mat4
import com.example.engine.scene3d.Scene3DRasterizer
import com.example.engine.scene3d.SceneMeshItem
import com.example.model.Camera3DSpec
import com.example.model.ClipTransform
import com.example.model.Extrude3DSpec
import com.example.model.MediaType
import com.example.model.ShapeType
import com.example.model.TimelineClip
import com.example.model.Viewport3DCameraState
import com.example.model.Viewport3DGizmoMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class Scene3DCameraAndExtrudeTest {

    @Test
    fun transformMathPreservesAndInterpolatesAll3DChannels() {
        val baseClip = TimelineClip(
            id = "obj1",
            assetId = "asset_obj1",
            trackId = "t1",
            type = MediaType.OBJECT_3D,
            name = "Cube",
            uriString = "",
            startTimeMs = 0L,
            durationMs = 2000L,
            sourceDurationMs = 2000L
        )
        val t0 = ClipTransform(
            offsetX = 0.0f,
            depthY = 0.0f,
            zDepth = 0.0f,
            posZ = 0.0f,
            rotXDeg = 0f,
            rotYDeg = 0f,
            rotationDeg = 0f,
            scale = 1.0f,
            scaleX = 1.0f,
            scaleY = 1.0f,
            scaleZ = 1.0f
        )
        val t1 = ClipTransform(
            offsetX = 1.0f,
            depthY = -0.8f,
            zDepth = -0.8f,
            posZ = 0.6f,
            rotXDeg = 45f,
            rotYDeg = -30f,
            rotationDeg = 90f,
            scale = 1.5f,
            scaleX = 2.0f,
            scaleY = 0.5f,
            scaleZ = 1.2f
        )

        val withKf0 = TransformMath.upsertKeyframe(baseClip, 0L, t0)
        val withBoth = TransformMath.upsertKeyframe(withKf0, 2000L, t1)

        assertEquals(2, withBoth.keyframes.size)
        val kfEnd = withBoth.keyframes.last()
        assertEquals(0.6f, kfEnd.posZ, 1e-4f)
        assertEquals(-0.8f, kfEnd.depthY, 1e-4f)
        assertEquals(45f, kfEnd.rotXDeg, 1e-4f)
        assertEquals(-30f, kfEnd.rotYDeg, 1e-4f)
        assertEquals(2.0f, kfEnd.scaleX, 1e-4f)
        assertEquals(0.5f, kfEnd.scaleY, 1e-4f)
        assertEquals(1.2f, kfEnd.scaleZ, 1e-4f)

        val mid = TransformMath.evaluateAt(withBoth, 1000L)
        assertTrue("posZ should interpolate strictly between 0 and 0.6, got ${mid.posZ}", mid.posZ > 0.05f && mid.posZ < 0.55f)
        assertTrue("depthY should interpolate strictly between 0 and -0.8, got ${mid.depthY}", mid.depthY < -0.05f && mid.depthY > -0.75f)
        assertTrue("rotXDeg should interpolate strictly between 0 and 45, got ${mid.rotXDeg}", mid.rotXDeg > 5f && mid.rotXDeg < 40f)
        assertTrue("rotYDeg should interpolate strictly between 0 and -30, got ${mid.rotYDeg}", mid.rotYDeg < -3f && mid.rotYDeg > -27f)
        assertTrue("scaleX should interpolate strictly between 1 and 2, got ${mid.scaleX}", mid.scaleX > 1.05f && mid.scaleX < 1.95f)
        assertTrue("scaleY should interpolate strictly between 1 and 0.5, got ${mid.scaleY}", mid.scaleY < 0.95f && mid.scaleY > 0.55f)
        assertTrue("scaleZ should interpolate strictly between 1 and 1.2, got ${mid.scaleZ}", mid.scaleZ > 1.02f && mid.scaleZ < 1.18f)
    }

    @Test
    fun cameraKeyframesDoNotSnapOverwriteWhenSnapMsIsZeroAndDeleteWorks() {
        var spec = Camera3DSpec(fovDeg = 35f, yawDeg = 0f, pitchDeg = 0f)
        spec = MarkerCameraMath.toggleKeyframeAt(spec, 0L)
        spec = MarkerCameraMath.upsertKeyframeAt(spec, spec.copy(yawDeg = 15f), 30L, snapMs = 0L)
        spec = MarkerCameraMath.upsertKeyframeAt(spec, spec.copy(yawDeg = 45f), 500L, snapMs = 0L)

        assertEquals(3, spec.keyframes.size)
        assertEquals(0f, spec.keyframes[0].yawDeg, 1e-3f)
        assertEquals(15f, spec.keyframes[1].yawDeg, 1e-3f)
        assertEquals(45f, spec.keyframes[2].yawDeg, 1e-3f)

        val afterDelete = MarkerCameraMath.deleteKeyframeAt(spec, 30L)
        assertEquals(2, afterDelete.keyframes.size)
        assertFalse(afterDelete.keyframes.any { it.timeOffsetMs == 30L })
    }

    @Test
    fun deriveViewportCameraStateRoundTripsWithoutTeleport() {
        val eye = Vec3(3.2f, -4.6f, 2.1f)
        val target = Vec3(-0.4f, 0.8f, 0.5f)
        val resolved = ResolvedCameraState(
            eye = eye,
            target = target,
            fovDeg = 42f,
            focalLengthMm = 32f,
            nearClip = 0.1f,
            farClip = 200f,
            apertureFStop = 2.8f,
            focusDistance = 5.0f,
            dofEnabled = false,
            exposureEv = 0f,
            vignetteStrength = 0f,
            lensShiftX = 0f,
            lensShiftY = 0f,
            rollDeg = 12f,
            activeClipId = "cam1"
        )
        val base = Viewport3DCameraState(useFreeOrbit = false, gizmoMode = Viewport3DGizmoMode.ORBIT)
        val free = MarkerCameraMath.deriveViewportCameraState(resolved, base)

        assertTrue(free.useFreeOrbit)
        assertEquals(12f, free.rollDeg, 1e-3f)
        val back = MarkerCameraMath.resolveViewportCamera(resolved, free)
        assertEquals(eye.x, back.eye.x, 0.05f)
        assertEquals(eye.y, back.eye.y, 0.05f)
        assertEquals(eye.z, back.eye.z, 0.05f)
        assertEquals(target.x, back.target.x, 0.02f)
        assertEquals(target.y, back.target.y, 0.02f)
        assertEquals(target.z, back.target.z, 0.02f)
    }

    @Test
    fun aimToYawPitchAndBackPreservesDirection() {
        val eye = Vec3(0f, -5f, 1.5f)
        val target = Vec3(2.0f, 1.0f, 0.5f)
        val (yaw, pitch) = MarkerCameraMath.aimToYawPitch(eye, target)
        val expectedDir = (target - eye).normalized()
        val dist = (target - eye).length()
        val reconstructedTarget = MarkerCameraMath.yawPitchToTarget(eye, yaw, pitch, dist)
        val reconstructedDir = (reconstructedTarget - eye).normalized()

        assertEquals(expectedDir.x, reconstructedDir.x, 0.01f)
        assertEquals(expectedDir.y, reconstructedDir.y, 0.01f)
        assertEquals(expectedDir.z, reconstructedDir.z, 0.01f)
    }

    @Test
    fun extrude3DBuilderGeneratesValidNormalizedMeshes() {
        // Shape extrusion (star & rounded rect)
        listOf(ShapeType.RECTANGLE, ShapeType.ROUNDED_RECT, ShapeType.CIRCLE, ShapeType.STAR, ShapeType.HEART).forEach { st ->
            val mesh = Extrude3DBuilder.buildShapeExtrusion(
                shapeType = st,
                halfW = 0.6f,
                halfH = 0.5f,
                depth = 0.35f,
                bevel = 0.04f,
                sides = 6,
                cornerRadius = 0.12f,
                sideColorHex = 0xFF3B82F6L
            )
            assertTrue("Expected vertices for $st", mesh.vertices.isNotEmpty())
            assertTrue("Expected triangles for $st", mesh.indices.isNotEmpty())
            assertTrue("Indices must be multiple of 3 for $st", mesh.indices.size % 3 == 0)
            mesh.indices.forEach { idx ->
                assertTrue("Index out of bounds for $st", idx in 0 until mesh.vertexCount)
            }
            for (i in 0 until mesh.vertexCount) {
                val o = i * 3
                val nx = mesh.normals[o]
                val ny = mesh.normals[o + 1]
                val nz = mesh.normals[o + 2]
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                assertTrue("Normal should be unit length for $st, got $len", abs(len - 1f) < 0.05f)
            }
        }

        // Solid opaque slab
        val slab = Extrude3DBuilder.buildSolidSlab(0.8f, 0.45f, 0.25f, 0xFF94A3B8L)
        assertTrue(slab.vertices.isNotEmpty())
        assertTrue(slab.indices.size >= 12)

        // Transparent text/PNG alpha mask extrusion (centered hollow letter / bar)
        val tw = 16
        val th = 16
        val pixels = IntArray(tw * th) { idx ->
            val x = idx % tw
            val y = idx / tw
            if (x in 4..11 && y in 5..10) 0xFFFF5500.toInt() else 0x00000000
        }
        val textMesh = Extrude3DBuilder.buildExtrudedMeshFromAlphaMask(
            argbPixels = pixels,
            texWidth = tw,
            texHeight = th,
            halfW = 0.8f,
            halfH = 0.8f,
            depth = 0.3f,
            bevel = 0.02f,
            sideColorHex = 0xFF94A3B8L,
            matchFrontColor = true
        )
        assertTrue("Expected side-wall vertices for alpha mask", textMesh.vertices.isNotEmpty())
        assertTrue("Expected side-wall triangles for alpha mask", textMesh.indices.isNotEmpty())
        assertEquals(0, textMesh.indices.size % 3)
    }

    @Test
    fun shadeSmoothToggleComputesSmoothVsFlatNormals() {
        val smoothMesh = Extrude3DBuilder.buildShapeExtrusion(
            shapeType = ShapeType.CIRCLE,
            halfW = 0.5f,
            halfH = 0.5f,
            depth = 0.2f,
            bevel = 0f,
            shadeSmooth = true
        )
        val flatMesh = Extrude3DBuilder.buildShapeExtrusion(
            shapeType = ShapeType.CIRCLE,
            halfW = 0.5f,
            halfH = 0.5f,
            depth = 0.2f,
            bevel = 0f,
            shadeSmooth = false
        )

        assertEquals(smoothMesh.vertexCount, flatMesh.vertexCount)
        // With smooth shading, adjacent boundary vertices share averaged smooth normals
        var differCount = 0
        for (i in 0 until smoothMesh.normals.size) {
            if (abs(smoothMesh.normals[i] - flatMesh.normals[i]) > 0.01f) {
                differCount++
            }
        }
        assertTrue("Smooth normals must differ from flat faceted normals across contour edges", differCount > 0)
    }

    @Test
    fun cameraDepthOfFieldBlurAppliesBokehToOutOffFocusPixels() {
        val slab = Extrude3DBuilder.buildSolidSlab(0.5f, 0.5f, 0.2f, 0xFFFFFFFFL)
        val meshItem = SceneMeshItem("s", listOf(slab), Mat4.identity())

        // Camera focused at 2m, subject at 2m (in focus)
        val inFocusFrame = Scene3DRasterizer.renderScene(
            width = 32, height = 32,
            camera = ResolvedCameraState(
                eye = Vec3(0f, -2f, 0f),
                target = Vec3.Zero,
                focusDistance = 2.0f,
                apertureFStop = 1.4f,
                dofEnabled = true
            ),
            meshes = listOf(meshItem),
            backgroundArgb = 0xFF000000.toInt()
        )

        // Camera focused at 15m, subject at 2m (heavily out of focus bokeh blur)
        val outOfFocusFrame = Scene3DRasterizer.renderScene(
            width = 32, height = 32,
            camera = ResolvedCameraState(
                eye = Vec3(0f, -2f, 0f),
                target = Vec3.Zero,
                focusDistance = 15.0f,
                apertureFStop = 1.4f,
                dofEnabled = true
            ),
            meshes = listOf(meshItem),
            backgroundArgb = 0xFF000000.toInt()
        )

        // The out-of-focus frame must blur edges into neighboring pixels, changing pixel distribution
        var differenceCount = 0
        for (i in inFocusFrame.colorArgb.indices) {
            if (inFocusFrame.colorArgb[i] != outOfFocusFrame.colorArgb[i]) {
                differenceCount++
            }
        }
        assertTrue("Out-of-focus Depth of Field frame must visibly differ from in-focus frame", differenceCount > 0)
    }
}
