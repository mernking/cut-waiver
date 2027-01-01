package com.example.engine.scene3d

import com.example.engine.TransformMath
import com.example.model.Camera3DSpec
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineMarker
import com.example.model.Viewport3DCameraState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

data class ResolvedCameraState(
    val activeClipId: String? = null,
    val eye: Vec3 = Vec3(0f, -5.0f, 0.0f),
    val target: Vec3 = Vec3.Zero,
    val fovDeg: Float = 38f,
    val focalLengthMm: Float = 35f,
    val sensorWidthMm: Float = 36f,
    val sensorHeightMm: Float = 24f,
    val focusDistance: Float = 5.0f,
    val apertureFStop: Float = 2.8f,
    val dofEnabled: Boolean = false,
    val exposureEv: Float = 0f,
    val vignetteStrength: Float = 0f,
    val lensShiftX: Float = 0f,
    val lensShiftY: Float = 0f,
    val rollDeg: Float = 0f,
    val nearClip: Float = 0.1f,
    val farClip: Float = 200f,
    val autoLookAt: Boolean = true,
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val sourceMarkerId: String? = null
) {
    fun forward(): Vec3 = (target - eye).normalized().let { if (it.lengthSq() < 1e-6f) Vec3.UnitY else it }

    fun right(): Vec3 {
        val f = forward()
        val safeUp = if (abs(f.dot(Vec3.UnitZ)) > 0.995f) Vec3.UnitY else Vec3.UnitZ
        var s = f.cross(safeUp).normalized()
        if (abs(rollDeg) > 0.01f) {
            val u = s.cross(f).normalized()
            val r = rollDeg * (PI / 180.0)
            s = s * cos(r).toFloat() + u * sin(r).toFloat()
        }
        return s
    }

    fun up(): Vec3 = right().cross(forward()).normalized()

    fun viewMatrix(): Mat4 = Mat4.lookAtZUp(eye, target, Vec3.UnitZ, rollDeg)

    fun projMatrix(aspect: Float): Mat4 =
        Mat4.perspectiveWithShift(fovDeg, aspect, nearClip, farClip, lensShiftX, lensShiftY)

    fun vpMatrix(aspect: Float): Mat4 = projMatrix(aspect) * viewMatrix()
}

/**
 * Physical camera math + marker-driven camera switching resolver operating strictly in Z-up space:
 * - X = Left (-) / Right (+)
 * - Y = Back (-) / Front (+) depth
 * - Z = Down (-) / Up (+) vertical height
 */
object MarkerCameraMath {

    /** Vertical FOV in degrees from physical focal length & sensor height. */
    fun focalLengthToFovYDeg(focalLengthMm: Float, sensorHeightMm: Float = 24f): Float {
        val f = focalLengthMm.coerceIn(8f, 300f)
        val h = sensorHeightMm.coerceIn(4f, 70f)
        return (2.0 * atan((h * 0.5) / f) * 180.0 / PI).toFloat().coerceIn(8f, 125f)
    }

    /** Physical focal length (mm) from vertical FOV & sensor height. */
    fun fovYDegToFocalLengthMm(fovYDeg: Float, sensorHeightMm: Float = 24f): Float {
        val fov = fovYDeg.coerceIn(8f, 125f)
        val h = sensorHeightMm.coerceIn(4f, 70f)
        return ((h * 0.5) / tan(fov * PI / 360.0)).toFloat().coerceIn(8f, 300f)
    }

    /**
     * Real thin-lens Circle of Confusion (CoC) blur radius in viewport pixels.
     * Returns `0f` when depth matches [focusDistanceM]; widens rapidly at low f-stop (`f/1.4`, `f/2.0`)
     * and stays deep/sharp at narrow aperture (`f/11`, `f/16`, `f/22`).
     */
    fun computeDofBlurRadiusPx(
        distanceM: Float,
        focusDistanceM: Float,
        focalLengthMm: Float,
        apertureFStop: Float,
        viewportHeightPx: Float
    ): Float {
        if (!distanceM.isFinite() || distanceM <= 0.05f || viewportHeightPx <= 1f) return 0f
        val fM = (focalLengthMm.coerceIn(8f, 300f)) * 0.001f
        val sM = focusDistanceM.coerceIn(0.2f, 200f)
        val n = apertureFStop.coerceIn(1.0f, 32f)
        val dM = distanceM.coerceIn(0.1f, 300f)
        // Thin-lens CoC diameter in meters on sensor plane
        val denom = (n * (sM - fM).coerceAtLeast(0.05f) * dM)
        val cocMeters = (fM * fM / denom) * abs(dM - sM)
        // Convert sensor CoC (relative to 24mm full-frame height) into pixels, gently boosted for visual clarity
        val cocFraction = (cocMeters / 0.024f)
        return (cocFraction * viewportHeightPx * 0.35f).coerceIn(0f, 22f)
    }

    /**
     * Resolves the active timeline camera at [timelineMs] honoring marker cuts, FOV overrides,
     * focus pulls, aperture pulls, exposure, vignette, and eased transitions.
     */
    fun resolveAt(
        timelineMs: Long,
        clips: List<TimelineClip>,
        markers: List<TimelineMarker>
    ): ResolvedCameraState {
        val cameraClips = clips.filter { it.type == MediaType.CAMERA_3D }
        val activeAtTime = cameraClips.lastOrNull { timelineMs in it.startTimeMs..it.endTimeMs }
        val sortedCamMarkers = markers
            .filter { it.cameraClipId != null || it.cameraFovDeg != null || it.focusDistance != null || it.apertureFStop != null }
            .sortedBy { it.timeMs }

        val activeMarker = sortedCamMarkers.lastOrNull { it.timeMs <= timelineMs }
        val prevMarker = activeMarker?.let { cur ->
            sortedCamMarkers.lastOrNull { it.timeMs < cur.timeMs }
        }

        val currentBase = stateFromMarkerOrClip(activeMarker, activeAtTime, cameraClips, timelineMs)
        if (activeMarker == null || activeMarker.cameraTransitionMs <= 0L || prevMarker == null) {
            return currentBase
        }
        val elapsed = (timelineMs - activeMarker.timeMs).coerceAtLeast(0L)
        if (elapsed >= activeMarker.cameraTransitionMs) return currentBase

        val rawP = elapsed.toFloat() / activeMarker.cameraTransitionMs.toFloat()
        val t = TransformMath.easedProgress(activeMarker.cameraEase, null, rawP, null).coerceIn(0f, 1f)
        val prevState = stateFromMarkerOrClip(prevMarker, activeAtTime, cameraClips, timelineMs)

        return ResolvedCameraState(
            activeClipId = currentBase.activeClipId,
            eye = prevState.eye.lerp(currentBase.eye, t),
            target = prevState.target.lerp(currentBase.target, t),
            fovDeg = prevState.fovDeg + (currentBase.fovDeg - prevState.fovDeg) * t,
            focalLengthMm = prevState.focalLengthMm + (currentBase.focalLengthMm - prevState.focalLengthMm) * t,
            sensorWidthMm = currentBase.sensorWidthMm,
            sensorHeightMm = currentBase.sensorHeightMm,
            focusDistance = prevState.focusDistance + (currentBase.focusDistance - prevState.focusDistance) * t,
            apertureFStop = prevState.apertureFStop + (currentBase.apertureFStop - prevState.apertureFStop) * t,
            dofEnabled = currentBase.dofEnabled || prevState.dofEnabled,
            exposureEv = prevState.exposureEv + (currentBase.exposureEv - prevState.exposureEv) * t,
            vignetteStrength = prevState.vignetteStrength + (currentBase.vignetteStrength - prevState.vignetteStrength) * t,
            lensShiftX = prevState.lensShiftX + (currentBase.lensShiftX - prevState.lensShiftX) * t,
            lensShiftY = prevState.lensShiftY + (currentBase.lensShiftY - prevState.lensShiftY) * t,
            rollDeg = prevState.rollDeg + (currentBase.rollDeg - prevState.rollDeg) * t,
            nearClip = currentBase.nearClip,
            farClip = currentBase.farClip,
            autoLookAt = currentBase.autoLookAt,
            yawDeg = prevState.yawDeg + (currentBase.yawDeg - prevState.yawDeg) * t,
            pitchDeg = prevState.pitchDeg + (currentBase.pitchDeg - prevState.pitchDeg) * t,
            sourceMarkerId = activeMarker.id
        )
    }

    /**
     * Combines the active scene camera with Blender-style free viewport orbit state.
     * When [orbit.useFreeOrbit] is false, returns [baseCam] directly (Camera View / Numpad 0).
     */
    fun resolveViewportCamera(
        baseCam: ResolvedCameraState,
        orbit: Viewport3DCameraState?
    ): ResolvedCameraState {
        if (orbit == null || !orbit.useFreeOrbit) return baseCam
        val dist = orbit.distance.coerceIn(0.6f, 40f)
        val yr = orbit.yawDeg * PI / 180.0
        val pr = orbit.pitchDeg.coerceIn(-85f, 85f) * PI / 180.0
        val target = Vec3(orbit.targetX, orbit.targetY, orbit.targetZ)
        val eye = Vec3(
            x = target.x + (dist * cos(pr) * sin(yr)).toFloat(),
            y = target.y - (dist * cos(pr) * cos(yr)).toFloat(),
            z = target.z + (dist * sin(pr)).toFloat()
        )
        return baseCam.copy(
            eye = eye,
            target = target,
            rollDeg = 0f
        )
    }

    /** Computes world-space eye position for a camera clip at [timelineMs]. */
    fun cameraEyeForClip(camClip: TimelineClip, timelineMs: Long): Vec3 {
        val tf = TransformMath.evaluateAt(camClip, timelineMs)
        return Vec3(
            x = tf.offsetX * 5.0f,
            y = tf.depthY * 5.0f - 5.0f,
            z = tf.posZ * 5.0f - tf.offsetY * 3.0f
        )
    }

    private fun stateFromMarkerOrClip(
        marker: TimelineMarker?,
        fallbackClip: TimelineClip?,
        allCameras: List<TimelineClip>,
        timelineMs: Long
    ): ResolvedCameraState {
        val chosenClip = marker?.cameraClipId?.let { id -> allCameras.firstOrNull { it.id == id } } ?: fallbackClip
        val spec = chosenClip?.camera3D ?: Camera3DSpec()
        val tf = chosenClip?.let { TransformMath.evaluateAt(it, timelineMs) }
        val eye = if (chosenClip != null && tf != null) {
            Vec3(
                x = tf.offsetX * 5.0f,
                y = tf.depthY * 5.0f - 5.0f,
                z = tf.posZ * 5.0f - tf.offsetY * 3.0f
            )
        } else {
            Vec3(0f, -5.0f, 0.0f)
        }
        val yaw = spec.yawDeg + (tf?.rotationDeg ?: 0f)
        val pitch = (spec.pitchDeg + (tf?.rotXDeg ?: 0f)).coerceIn(-85f, 85f)
        val target = if (spec.autoLookAt) {
            Vec3(spec.targetX, spec.targetY, spec.targetZ)
        } else {
            val yr = yaw * PI / 180.0
            val pr = pitch * PI / 180.0
            val forward = Vec3(
                x = (cos(pr) * sin(yr)).toFloat(),
                y = (cos(pr) * cos(yr)).toFloat(),
                z = sin(pr).toFloat()
            )
            eye + forward * 5.0f
        }
        val fov = (marker?.cameraFovDeg ?: spec.fovDeg).coerceIn(10f, 120f)
        val focal = if (marker?.cameraFovDeg != null) {
            fovYDegToFocalLengthMm(fov, spec.sensorHeightMm)
        } else {
            spec.focalLengthMm.coerceIn(8f, 300f)
        }
        return ResolvedCameraState(
            activeClipId = chosenClip?.id,
            eye = eye,
            target = target,
            fovDeg = fov,
            focalLengthMm = focal,
            sensorWidthMm = spec.sensorWidthMm.coerceIn(6f, 70f),
            sensorHeightMm = spec.sensorHeightMm.coerceIn(4f, 70f),
            focusDistance = (marker?.focusDistance ?: spec.focusDistance).coerceIn(0.2f, 100f),
            apertureFStop = (marker?.apertureFStop ?: spec.apertureFStop).coerceIn(1.0f, 22f),
            dofEnabled = spec.dofEnabled || marker?.focusDistance != null || marker?.apertureFStop != null,
            exposureEv = spec.exposureEv.coerceIn(-4f, 4f),
            vignetteStrength = spec.vignetteStrength.coerceIn(0f, 1f),
            lensShiftX = spec.lensShiftX.coerceIn(-0.5f, 0.5f),
            lensShiftY = spec.lensShiftY.coerceIn(-0.5f, 0.5f),
            rollDeg = spec.rollDeg + (tf?.rotYDeg ?: 0f),
            nearClip = spec.nearClip.coerceIn(0.02f, 20f),
            farClip = spec.farClip.coerceIn(10f, 1000f),
            autoLookAt = spec.autoLookAt,
            yawDeg = yaw,
            pitchDeg = pitch,
            sourceMarkerId = marker?.id
        )
    }
}
