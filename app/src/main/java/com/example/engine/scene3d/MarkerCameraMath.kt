package com.example.engine.scene3d

import com.example.engine.TransformMath
import com.example.model.ActiveCameraKeyframe
import com.example.model.Camera3DSpec
import com.example.model.CameraKeyframe
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineMarker
import com.example.model.Viewport3DCameraState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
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
    val dofEnabled: Boolean = true,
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

    private const val KF_SNAP_MS = 80L

    /** Evaluates [spec] optical/rotation/target values at clip-local [localMs], interpolating [CameraKeyframe]s. */
    fun evaluateSpecAt(spec: Camera3DSpec, localMs: Long): Camera3DSpec {
        val kfs = spec.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) return spec
        if (kfs.size == 1 || localMs <= kfs.first().timeOffsetMs) {
            return applyKeyframe(spec, kfs.first())
        }
        if (localMs >= kfs.last().timeOffsetMs) {
            return applyKeyframe(spec, kfs.last())
        }
        for (i in 0 until kfs.size - 1) {
            val a = kfs[i]
            val b = kfs[i + 1]
            if (localMs in a.timeOffsetMs..b.timeOffsetMs) {
                val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                val raw = ((localMs - a.timeOffsetMs).toFloat() / span).coerceIn(0f, 1f)
                val t = TransformMath.easedProgress(a.ease, null, raw, null).coerceIn(0f, 1f)
                fun lerp(x: Float, y: Float) = x + (y - x) * t
                return spec.copy(
                    fovDeg = lerp(a.fovDeg, b.fovDeg),
                    focalLengthMm = lerp(a.focalLengthMm, b.focalLengthMm),
                    apertureFStop = lerp(a.apertureFStop, b.apertureFStop),
                    focusDistance = lerp(a.focusDistance, b.focusDistance),
                    exposureEv = lerp(a.exposureEv, b.exposureEv),
                    vignetteStrength = lerp(a.vignetteStrength, b.vignetteStrength),
                    lensShiftX = lerp(a.lensShiftX, b.lensShiftX),
                    lensShiftY = lerp(a.lensShiftY, b.lensShiftY),
                    targetX = lerp(a.targetX, b.targetX),
                    targetY = lerp(a.targetY, b.targetY),
                    targetZ = lerp(a.targetZ, b.targetZ),
                    yawDeg = lerp(a.yawDeg, b.yawDeg),
                    pitchDeg = lerp(a.pitchDeg, b.pitchDeg),
                    rollDeg = lerp(a.rollDeg, b.rollDeg),
                    autoLookAt = if (t < 0.5f) a.autoLookAt else b.autoLookAt
                )
            }
        }
        return spec
    }

    private fun applyKeyframe(spec: Camera3DSpec, kf: CameraKeyframe): Camera3DSpec = spec.copy(
        fovDeg = kf.fovDeg,
        focalLengthMm = kf.focalLengthMm,
        apertureFStop = kf.apertureFStop,
        focusDistance = kf.focusDistance,
        exposureEv = kf.exposureEv,
        vignetteStrength = kf.vignetteStrength,
        lensShiftX = kf.lensShiftX,
        lensShiftY = kf.lensShiftY,
        targetX = kf.targetX,
        targetY = kf.targetY,
        targetZ = kf.targetZ,
        yawDeg = kf.yawDeg,
        pitchDeg = kf.pitchDeg,
        rollDeg = kf.rollDeg,
        autoLookAt = kf.autoLookAt
    )

    fun toKeyframe(spec: Camera3DSpec, localMs: Long): CameraKeyframe = CameraKeyframe(
        timeOffsetMs = localMs.coerceAtLeast(0L),
        fovDeg = spec.fovDeg,
        focalLengthMm = spec.focalLengthMm,
        apertureFStop = spec.apertureFStop,
        focusDistance = spec.focusDistance,
        exposureEv = spec.exposureEv,
        vignetteStrength = spec.vignetteStrength,
        lensShiftX = spec.lensShiftX,
        lensShiftY = spec.lensShiftY,
        targetX = spec.targetX,
        targetY = spec.targetY,
        targetZ = spec.targetZ,
        yawDeg = spec.yawDeg,
        pitchDeg = spec.pitchDeg,
        rollDeg = spec.rollDeg,
        autoLookAt = spec.autoLookAt
    )

    fun hasKeyframeNear(spec: Camera3DSpec, localMs: Long, toleranceMs: Long = KF_SNAP_MS): Boolean =
        spec.keyframes.any { abs(it.timeOffsetMs - localMs) <= toleranceMs }

    fun toggleKeyframeAt(spec: Camera3DSpec, localMs: Long): Camera3DSpec {
        val clamped = localMs.coerceAtLeast(0L)
        val existing = spec.keyframes.firstOrNull { abs(it.timeOffsetMs - clamped) <= KF_SNAP_MS }
        return if (existing != null) {
            spec.copy(keyframes = spec.keyframes.filterNot { it.timeOffsetMs == existing.timeOffsetMs })
        } else {
            val evaluated = evaluateSpecAt(spec, clamped)
            val kf = toKeyframe(evaluated, clamped)
            spec.copy(keyframes = (spec.keyframes + kf).sortedBy { it.timeOffsetMs })
        }
    }

    fun upsertKeyframeAt(
        spec: Camera3DSpec,
        updatedValue: Camera3DSpec,
        localMs: Long,
        snapMs: Long = KF_SNAP_MS
    ): Camera3DSpec {
        if (spec.keyframes.isEmpty()) return updatedValue
        val clamped = localMs.coerceAtLeast(0L)
        val kf = toKeyframe(updatedValue, clamped)
        val remaining = spec.keyframes.filterNot { abs(it.timeOffsetMs - clamped) <= snapMs }
        return updatedValue.copy(keyframes = (remaining + kf).sortedBy { it.timeOffsetMs })
    }

    fun deleteKeyframeAt(spec: Camera3DSpec, timeOffsetMs: Long): Camera3DSpec =
        spec.copy(keyframes = spec.keyframes.filterNot { it.timeOffsetMs == timeOffsetMs })

    /** Converts a world-space aim direction `(target - eye)` into Z-up `(yawDeg, pitchDeg)`. */
    fun aimToYawPitch(eye: Vec3, target: Vec3): Pair<Float, Float> {
        val dir = (target - eye).normalized()
        if (dir.lengthSq() < 1e-6f) return 0f to 0f
        val yaw = (atan2(dir.x.toDouble(), dir.y.toDouble()) * 180.0 / PI).toFloat()
        val pitch = (asin(dir.z.coerceIn(-0.999f, 0.999f).toDouble()) * 180.0 / PI).toFloat().coerceIn(-85f, 85f)
        return yaw to pitch
    }

    /** Computes a look-at target point at [dist] meters along Z-up `(yawDeg, pitchDeg)` from [eye]. */
    fun yawPitchToTarget(eye: Vec3, yawDeg: Float, pitchDeg: Float, dist: Float = 5.0f): Vec3 {
        val yr = yawDeg * PI / 180.0
        val pr = pitchDeg.coerceIn(-85f, 85f) * PI / 180.0
        val forward = Vec3(
            x = (cos(pr) * sin(yr)).toFloat(),
            y = (cos(pr) * cos(yr)).toFloat(),
            z = sin(pr).toFloat()
        )
        return eye + forward * dist.coerceAtLeast(0.5f)
    }

    /**
     * Converts any [ResolvedCameraState] into an equivalent [Viewport3DCameraState] so entering
     * Free 3D / Fly / Orbit mode from Camera View NEVER teleports or jumps.
     */
    fun deriveViewportCameraState(
        resolved: ResolvedCameraState,
        base: Viewport3DCameraState
    ): Viewport3DCameraState {
        val offset = resolved.eye - resolved.target
        val dist = offset.length().coerceIn(0.25f, 40f)
        val dirToEye = offset / dist
        val yaw = (atan2(dirToEye.x.toDouble(), (-dirToEye.y).toDouble()) * 180.0 / PI).toFloat()
        val pitch = (asin(dirToEye.z.coerceIn(-0.999f, 0.999f).toDouble()) * 180.0 / PI).toFloat().coerceIn(-85f, 85f)
        return base.copy(
            useFreeOrbit = true,
            yawDeg = ((yaw % 360f) + 360f) % 360f,
            pitchDeg = pitch,
            rollDeg = resolved.rollDeg,
            distance = dist,
            targetX = resolved.target.x,
            targetY = resolved.target.y,
            targetZ = resolved.target.z
        )
    }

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
     * Scales accurately with [sensorHeightMm] so Full Frame, Super 35, MFT, and Phone behave differently.
     */
    fun computeDofBlurRadiusPx(
        distanceM: Float,
        focusDistanceM: Float,
        focalLengthMm: Float,
        apertureFStop: Float,
        viewportHeightPx: Float,
        sensorHeightMm: Float = 24f
    ): Float {
        if (!distanceM.isFinite() || distanceM <= 0.05f || viewportHeightPx <= 1f) return 0f
        val fM = (focalLengthMm.coerceIn(8f, 300f)) * 0.001f
        val sM = focusDistanceM.coerceIn(0.2f, 200f)
        val n = apertureFStop.coerceIn(1.0f, 32f)
        val dM = distanceM.coerceIn(0.1f, 300f)
        val shM = sensorHeightMm.coerceIn(4f, 70f) * 0.001f
        val denom = (n * (sM - fM).coerceAtLeast(0.05f) * dM)
        val cocMeters = (fM * fM / denom) * abs(dM - sM)
        val cocFraction = (cocMeters / shM)
        return (cocFraction * viewportHeightPx * 1.5f).coerceIn(0f, 32f)
    }

    /** Unified switch event produced by either a manual [ActiveCameraKeyframe] or a [TimelineMarker]. */
    data class ActiveCameraSwitchEvent(
        val timeMs: Long,
        val cameraClipId: String?,
        val cameraFovDeg: Float? = null,
        val focusDistance: Float? = null,
        val apertureFStop: Float? = null,
        val transitionMs: Long = 0L,
        val ease: KeyframeEase = KeyframeEase.HOLD,
        val sourceMarkerId: String? = null,
        val sourceKeyframeId: String? = null,
        val label: String = "Cam Cut",
        val isManualKeyframe: Boolean = false
    )

    fun hasActiveCameraKeyframeNear(
        kfs: List<ActiveCameraKeyframe>,
        timeMs: Long,
        toleranceMs: Long = KF_SNAP_MS
    ): Boolean = kfs.any { abs(it.timeMs - timeMs) <= toleranceMs }

    fun toggleActiveCameraKeyframe(
        kfs: List<ActiveCameraKeyframe>,
        timeMs: Long,
        cameraClipId: String?,
        transitionMs: Long = 0L,
        ease: KeyframeEase = KeyframeEase.HOLD
    ): List<ActiveCameraKeyframe> {
        val clamped = timeMs.coerceAtLeast(0L)
        val existing = kfs.firstOrNull { abs(it.timeMs - clamped) <= KF_SNAP_MS }
        return if (existing != null && existing.cameraClipId == cameraClipId) {
            kfs.filterNot { it.id == existing.id }
        } else {
            val remaining = kfs.filterNot { abs(it.timeMs - clamped) <= KF_SNAP_MS }
            val added = ActiveCameraKeyframe(
                timeMs = clamped,
                cameraClipId = cameraClipId,
                transitionMs = transitionMs.coerceIn(0L, 4000L),
                ease = ease
            )
            (remaining + added).sortedBy { it.timeMs }
        }
    }

    /**
     * Merges manual [activeCameraKeyframes] and programmed [markers] into a single chronological
     * switch schedule. When both land within 50ms of each other, the manual keyframe selects the
     * camera while preserving any marker FOV / focus / aperture overrides.
     */
    fun buildCameraSwitchSchedule(
        markers: List<TimelineMarker>,
        activeCameraKeyframes: List<ActiveCameraKeyframe> = emptyList()
    ): List<ActiveCameraSwitchEvent> {
        val markerEvents = markers
            .filter { it.cameraClipId != null || it.cameraFovDeg != null || it.focusDistance != null || it.apertureFStop != null }
            .map { m ->
                ActiveCameraSwitchEvent(
                    timeMs = m.timeMs,
                    cameraClipId = m.cameraClipId,
                    cameraFovDeg = m.cameraFovDeg,
                    focusDistance = m.focusDistance,
                    apertureFStop = m.apertureFStop,
                    transitionMs = m.cameraTransitionMs,
                    ease = m.cameraEase,
                    sourceMarkerId = m.id,
                    label = m.label,
                    isManualKeyframe = false
                )
            }
        if (activeCameraKeyframes.isEmpty()) return markerEvents.sortedBy { it.timeMs }

        val merged = markerEvents.toMutableList()
        for (kf in activeCameraKeyframes) {
            val matchIdx = merged.indexOfFirst { abs(it.timeMs - kf.timeMs) <= 50L }
            if (matchIdx >= 0) {
                val m = merged[matchIdx]
                merged[matchIdx] = m.copy(
                    timeMs = kf.timeMs,
                    cameraClipId = kf.cameraClipId ?: m.cameraClipId,
                    transitionMs = if (kf.transitionMs > 0L) kf.transitionMs else m.transitionMs,
                    ease = if (kf.ease != KeyframeEase.HOLD || kf.transitionMs == 0L) kf.ease else m.ease,
                    sourceKeyframeId = kf.id,
                    isManualKeyframe = true
                )
            } else {
                merged.add(
                    ActiveCameraSwitchEvent(
                        timeMs = kf.timeMs,
                        cameraClipId = kf.cameraClipId,
                        transitionMs = kf.transitionMs,
                        ease = kf.ease,
                        sourceKeyframeId = kf.id,
                        label = "Active KF",
                        isManualKeyframe = true
                    )
                )
            }
        }
        return merged.sortedBy { it.timeMs }
    }

    fun prevCameraSwitchMs(
        timeMs: Long,
        markers: List<TimelineMarker>,
        activeCameraKeyframes: List<ActiveCameraKeyframe> = emptyList()
    ): Long? = buildCameraSwitchSchedule(markers, activeCameraKeyframes)
        .map { it.timeMs }
        .filter { it < timeMs - 40L }
        .maxOrNull()

    fun nextCameraSwitchMs(
        timeMs: Long,
        markers: List<TimelineMarker>,
        activeCameraKeyframes: List<ActiveCameraKeyframe> = emptyList()
    ): Long? = buildCameraSwitchSchedule(markers, activeCameraKeyframes)
        .map { it.timeMs }
        .filter { it > timeMs + 40L }
        .minOrNull()

    /**
     * Resolves the active timeline camera at [timelineMs] honoring BOTH manual
     * [activeCameraKeyframes] AND [markers] (cuts, FOV overrides, focus pulls, aperture pulls,
     * exposure, vignette, per-camera keyframes, and eased transitions).
     */
    fun resolveAt(
        timelineMs: Long,
        clips: List<TimelineClip>,
        markers: List<TimelineMarker>,
        activeCameraKeyframes: List<ActiveCameraKeyframe> = emptyList()
    ): ResolvedCameraState {
        val cameraClips = clips.filter { it.type == MediaType.CAMERA_3D }
        val activeAtTime = cameraClips.lastOrNull { timelineMs in it.startTimeMs..it.endTimeMs }
        val schedule = buildCameraSwitchSchedule(markers, activeCameraKeyframes)

        val activeEvent = schedule.lastOrNull { it.timeMs <= timelineMs }
        val prevEvent = activeEvent?.let { cur ->
            schedule.lastOrNull { it.timeMs < cur.timeMs }
        }
        val activeMarker = activeEvent?.toSyntheticMarker()
        val prevMarker = prevEvent?.toSyntheticMarker()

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
            sourceMarkerId = activeEvent.sourceMarkerId
        )
    }

    private fun ActiveCameraSwitchEvent.toSyntheticMarker(): TimelineMarker = TimelineMarker(
        id = sourceMarkerId ?: sourceKeyframeId ?: "switch_$timeMs",
        timeMs = timeMs,
        label = label,
        cameraClipId = cameraClipId,
        cameraFovDeg = cameraFovDeg,
        cameraTransitionMs = transitionMs,
        cameraEase = ease,
        focusDistance = focusDistance,
        apertureFStop = apertureFStop
    )

    /**
     * Combines the active scene camera with Blender-style free viewport orbit state.
     * When [orbit.useFreeOrbit] is false, returns [baseCam] directly (Camera View / Numpad 0).
     */
    fun resolveViewportCamera(
        baseCam: ResolvedCameraState,
        orbit: Viewport3DCameraState?
    ): ResolvedCameraState {
        if (orbit == null || !orbit.useFreeOrbit) return baseCam
        val dist = orbit.distance.coerceIn(0.15f, 60f)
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
            rollDeg = orbit.rollDeg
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
        val rawSpec = chosenClip?.camera3D ?: Camera3DSpec()
        val localMs = chosenClip?.let { (timelineMs - it.startTimeMs).coerceIn(0L, it.durationMs) } ?: 0L
        val spec = evaluateSpecAt(rawSpec, localMs)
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
