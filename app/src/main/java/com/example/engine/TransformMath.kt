package com.example.engine

import com.example.model.AudioKeyframe
import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.CubicBezier
import com.example.model.EffectKeyframe
import com.example.model.KeyCurvePoint
import com.example.model.KeyframeEase
import com.example.model.MediaType
import com.example.model.MotionBehaviorType
import com.example.model.ProceduralMotionSpec
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.roundToInt

enum class GizmoHitZone {
    NONE, BODY, SCALE_HANDLE, ROTATE_HANDLE
}

data class GizmoHitResult(
    val zone: GizmoHitZone,
    val geom: GizmoGeometry?
)

data class GizmoGeometry(
    val centerX: Float,
    val centerY: Float,
    val halfWidth: Float,
    val halfHeight: Float,
    val rotationDeg: Float,
    val topLeft: Pair<Float, Float>,
    val topRight: Pair<Float, Float>,
    val bottomRight: Pair<Float, Float>,
    val bottomLeft: Pair<Float, Float>,
    val rotationHandle: Pair<Float, Float>
)

object TransformMath {

    private const val KEYFRAME_SNAP_MS = 85L

    /**
     * Evaluates animated Transform & Opacity at timelineMs. Interpolation between keyframes
     * uses the earlier keyframe's ease (kind or hand-shaped curve), exactly like the
     * reference editor (`Motion.kt`): `t = curve?.at(p) ?: ease.apply(p)`.
     */
    fun evaluateAt(clip: TimelineClip, timelineMs: Long): ClipTransform {
        val kfs = clip.keyframes.sortedBy { it.timeOffsetMs }
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val base = when {
            kfs.isEmpty() -> clip.transform
            kfs.size == 1 || localMs <= kfs.first().timeOffsetMs -> kfs.first().toTransform().clampedCrop()
            localMs >= kfs.last().timeOffsetMs -> kfs.last().toTransform().clampedCrop()
            else -> {
                var eval = clip.transform
                for (i in 0 until kfs.size - 1) {
                    val a = kfs[i]
                    val b = kfs[i + 1]
                    if (localMs in a.timeOffsetMs..b.timeOffsetMs) {
                        val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                        val p = ((localMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
                        val t = easedProgress(a.ease, a.curvePoints, p, a.bezier)
                        val interpDepthY = lerp(a.depthY, b.depthY, t)
                        eval = ClipTransform(
                            offsetX = lerp(a.offsetX, b.offsetX, t),
                            offsetY = lerp(a.offsetY, b.offsetY, t),
                            scale = lerp(a.scale, b.scale, t),
                            rotationDeg = lerp(a.rotationDeg, b.rotationDeg, t),
                            opacity = lerp(a.opacity, b.opacity, t).coerceIn(0f, 1f),
                            cropLeft = lerp(a.cropLeft, b.cropLeft, t).coerceIn(0f, 0.48f),
                            cropTop = lerp(a.cropTop, b.cropTop, t).coerceIn(0f, 0.48f),
                            cropRight = lerp(a.cropRight, b.cropRight, t).coerceIn(0f, 0.48f),
                            cropBottom = lerp(a.cropBottom, b.cropBottom, t).coerceIn(0f, 0.48f),
                            cropCornerRadius = lerp(a.cropCornerRadius, b.cropCornerRadius, t).coerceIn(0f, 0.5f),
                            zDepth = interpDepthY,
                            rotXDeg = lerp(a.rotXDeg, b.rotXDeg, t),
                            rotYDeg = lerp(a.rotYDeg, b.rotYDeg, t),
                            posZ = lerp(a.posZ, b.posZ, t),
                            depthY = interpDepthY,
                            scaleX = lerp(a.scaleX, b.scaleX, t).coerceIn(0.05f, 8f),
                            scaleY = lerp(a.scaleY, b.scaleY, t).coerceIn(0.05f, 8f),
                            scaleZ = lerp(a.scaleZ, b.scaleZ, t).coerceIn(0.05f, 8f),
                            colorHex = if (a.colorHex != null && b.colorHex != null) lerpArgb(a.colorHex, b.colorHex, t) else a.colorHex ?: b.colorHex
                        ).clampedCrop()
                        break
                    }
                }
                eval
            }
        }
        val path = clip.motionPath
        if (path != null && path.enabled && path.points.size >= 2) {
            val dur = clip.durationMs.coerceAtLeast(1L).toFloat()
            val rawProgress = (localMs.toFloat() / dur).coerceIn(0f, 1f)
            val sample = com.example.engine.scene3d.MotionPathMath.evaluateAt(path, rawProgress)
            if (sample != null) {
                return if (path.space3D) {
                    base.copy(
                        offsetX = sample.x,
                        depthY = sample.y,
                        zDepth = sample.y,
                        posZ = sample.z,
                        rotationDeg = if (path.autoOrient) base.rotationDeg + sample.autoOrientDeg else base.rotationDeg
                    )
                } else {
                    base.copy(
                        offsetX = sample.x,
                        offsetY = sample.y,
                        posZ = sample.z,
                        rotationDeg = if (path.autoOrient) base.rotationDeg + sample.autoOrientDeg else base.rotationDeg
                    )
                }
            }
        }
        return base
    }

    /**
     * Evaluates animated audio `(volume, pan)` at [timelineMs], honoring [AudioKeyframe] easing
     * and custom Bézier curves when present, or falling back to static `clip.volume` / `clip.pan`.
     */
    fun evaluateAudioAt(clip: TimelineClip, timelineMs: Long): Pair<Float, Float> {
        val kfs = clip.audioKeyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) return clip.volume to clip.pan
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        if (kfs.size == 1 || localMs <= kfs.first().timeOffsetMs) {
            return kfs.first().volume.coerceIn(0f, 2f) to kfs.first().pan.coerceIn(-1f, 1f)
        }
        if (localMs >= kfs.last().timeOffsetMs) {
            return kfs.last().volume.coerceIn(0f, 2f) to kfs.last().pan.coerceIn(-1f, 1f)
        }
        for (i in 0 until kfs.size - 1) {
            val a = kfs[i]
            val b = kfs[i + 1]
            if (localMs in a.timeOffsetMs..b.timeOffsetMs) {
                val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                val p = ((localMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
                val t = easedProgress(a.ease, null, p, a.bezier)
                return lerp(a.volume, b.volume, t).coerceIn(0f, 2f) to
                    lerp(a.pan, b.pan, t).coerceIn(-1f, 1f)
            }
        }
        return clip.volume to clip.pan
    }

    fun hasAudioKeyframeNear(clip: TimelineClip, timelineMs: Long): Boolean {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        return clip.audioKeyframes.any { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
    }

    fun toggleAudioKeyframe(clip: TimelineClip, timelineMs: Long): List<AudioKeyframe> {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existingIdx = clip.audioKeyframes.indexOfFirst { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
        if (existingIdx >= 0) {
            return clip.audioKeyframes.filterIndexed { idx, _ -> idx != existingIdx }
        }
        val (vol, pan) = evaluateAudioAt(clip, timelineMs)
        return (clip.audioKeyframes + AudioKeyframe(
            timeOffsetMs = localMs,
            volume = vol,
            pan = pan
        )).sortedBy { it.timeOffsetMs }
    }

    fun upsertAudioKeyframe(clip: TimelineClip, timelineMs: Long, volume: Float, pan: Float): List<AudioKeyframe> {
        if (clip.audioKeyframes.isEmpty()) return emptyList()
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existingIdx = clip.audioKeyframes.indexOfFirst { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
        val next = clip.audioKeyframes.toMutableList()
        if (existingIdx >= 0) {
            val prev = next[existingIdx]
            next[existingIdx] = prev.copy(volume = volume.coerceIn(0f, 2f), pan = pan.coerceIn(-1f, 1f))
        } else {
            next.add(AudioKeyframe(timeOffsetMs = localMs, volume = volume.coerceIn(0f, 2f), pan = pan.coerceIn(-1f, 1f)))
        }
        return next.sortedBy { it.timeOffsetMs }
    }

    fun prevAudioKeyframeMs(clip: TimelineClip, timelineMs: Long): Long? {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val target = clip.audioKeyframes.map { it.timeOffsetMs }.filter { it < localMs - KEYFRAME_SNAP_MS }.maxOrNull()
        return target?.let { clip.startTimeMs + it }
    }

    fun nextAudioKeyframeMs(clip: TimelineClip, timelineMs: Long): Long? {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val target = clip.audioKeyframes.map { it.timeOffsetMs }.filter { it > localMs + KEYFRAME_SNAP_MS }.minOrNull()
        return target?.let { clip.startTimeMs + it }
    }

    /**
     * Evaluates normalized progress at [p] (0..1) for an ease kind, monotone point curve, or
     * custom cubic Bézier curve. Overshoot curves may return values slightly outside [0, 1].
     */
    fun easedProgress(
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        p: Float,
        bezier: CubicBezier? = null
    ): Float {
        val t = p.coerceIn(0f, 1f)
        return when {
            ease == KeyframeEase.CUSTOM && bezier != null -> evalCubicBezier(t, bezier)
            curvePoints != null && curvePoints.size >= 2 -> curveAt(curvePoints, t)
            bezier != null -> evalCubicBezier(t, bezier)
            else -> easeApply(ease, t)
        }
    }

    /** Ease kinds, ported from the reference (`Ease.apply` in Motion.kt) plus Custom Bézier. */
    fun easeApply(kind: KeyframeEase, t0: Float): Float {
        val t = t0.coerceIn(0f, 1f)
        return when (kind) {
            KeyframeEase.LINEAR -> t
            KeyframeEase.EASE_IN -> t * t * t
            KeyframeEase.EASE_OUT -> 1f - (1f - t).pow(3)
            KeyframeEase.HOLD -> if (t < 1f) 0f else 1f
            KeyframeEase.BOUNCE -> {
                // Overshoots a little past the end and settles, as a spring would.
                val s = 1.70158f * 1.3f
                val u = t - 1f
                1f + u * u * ((s + 1f) * u + s)
            }
            KeyframeEase.SMOOTH -> (1f - cos(t * PI.toFloat())) / 2f
            KeyframeEase.CUSTOM -> evalCubicBezier(t, CubicBezier.Ease)
        }
    }

    /** Default cubic Bézier handles corresponding to a [KeyframeEase] kind. */
    fun bezierForEase(ease: KeyframeEase): CubicBezier = when (ease) {
        KeyframeEase.LINEAR -> CubicBezier.Linear
        KeyframeEase.SMOOTH -> CubicBezier.EaseInOut
        KeyframeEase.EASE_IN -> CubicBezier.EaseIn
        KeyframeEase.EASE_OUT -> CubicBezier.EaseOut
        KeyframeEase.HOLD -> CubicBezier(1f, 0f, 1f, 0f)
        KeyframeEase.BOUNCE -> CubicBezier.Overshoot
        KeyframeEase.CUSTOM -> CubicBezier.Ease
    }

    /**
     * Exact cubic Bézier timing function `B(x1, y1, x2, y2)` matching CSS/After Effects semantics:
     * solves `B_x(u) = t` via Newton-Raphson with safeguarded bisection fallback, then returns
     * `B_y(u)`. Endpoints `(0, 0)` and `(1, 1)` are exact.
     */
    fun evalCubicBezier(t0: Float, bezier: CubicBezier): Float =
        evalCubicBezier(t0, bezier.x1, bezier.y1, bezier.x2, bezier.y2)

    fun evalCubicBezier(t0: Float, x1Raw: Float, y1Raw: Float, x2Raw: Float, y2Raw: Float): Float {
        val x = t0.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val x1 = x1Raw.coerceIn(0f, 1f)
        val x2 = x2Raw.coerceIn(0f, 1f)
        val y1 = y1Raw.coerceIn(-0.6f, 1.6f)
        val y2 = y2Raw.coerceIn(-0.6f, 1.6f)

        // Fast exact diagonal for linear curves
        if (abs(x1 - y1) < 1e-4f && abs(x2 - y2) < 1e-4f) return x

        val cx = 3f * x1
        val bx = 3f * (x2 - x1) - cx
        val ax = 1f - cx - bx

        val cy = 3f * y1
        val by = 3f * (y2 - y1) - cy
        val ay = 1f - cy - by

        fun sampleX(u: Float): Float = ((ax * u + bx) * u + cx) * u
        fun sampleY(u: Float): Float = ((ay * u + by) * u + cy) * u
        fun sampleDX(u: Float): Float = (3f * ax * u + 2f * bx) * u + cx

        // Newton-Raphson with bisection safeguard guarantees convergence even at flat tangents.
        var lo = 0f
        var hi = 1f
        var u = x
        for (i in 0 until 8) {
            val err = sampleX(u) - x
            if (abs(err) < 1e-5f) return sampleY(u)
            if (err < 0f) lo = u else hi = u
            val d = sampleDX(u)
            if (abs(d) < 1e-6f) break
            val next = u - err / d
            if (next <= lo || next >= hi) break
            u = next
        }
        repeat(16) {
            val mid = (lo + hi) * 0.5f
            val err = sampleX(mid) - x
            if (abs(err) < 1e-5f) return sampleY(mid)
            if (err < 0f) lo = mid else hi = mid
            u = mid
        }
        return sampleY(u)
    }

    /**
     * Normalized source progress (0..1) inside [clip] at [timelineMs], honoring its speed curve
     * when enabled or linear progression otherwise. Clamped to [0, 1] for valid media seeking.
     */
    fun evaluateSpeedCurveProgress(clip: TimelineClip, timelineMs: Long): Float {
        val dur = clip.durationMs.coerceAtLeast(1L).toFloat()
        val u = ((timelineMs - clip.startTimeMs).toFloat() / dur).coerceIn(0f, 1f)
        if (!clip.speedCurveEnabled) return u
        return easedProgress(
            ease = clip.speedCurveEase,
            curvePoints = clip.speedCurvePoints,
            p = u,
            bezier = clip.speedCurveBezier
        ).coerceIn(0f, 1f)
    }

    /**
     * Instantaneous relative speed multiplier at normalized time [u] (0..1) for display/audio.
     * Computed by central finite difference around the clip's speed curve.
     */
    fun instantaneousSpeedMultiplier(clip: TimelineClip, u0: Float): Float {
        val baseSpeed = clip.speed.coerceAtLeast(0.25f)
        if (!clip.speedCurveEnabled) return baseSpeed
        val eps = 0.01f
        val u = u0.coerceIn(0f, 1f)
        val a = (u - eps).coerceIn(0f, 1f)
        val b = (u + eps).coerceIn(0f, 1f)
        val span = (b - a).coerceAtLeast(1e-4f)
        val ya = easedProgress(clip.speedCurveEase, clip.speedCurvePoints, a, clip.speedCurveBezier).coerceIn(0f, 1f)
        val yb = easedProgress(clip.speedCurveEase, clip.speedCurvePoints, b, clip.speedCurveBezier).coerceIn(0f, 1f)
        return (baseSpeed * ((yb - ya) / span)).coerceIn(0f, 8f)
    }

    /**
     * Single source of truth mapping timeline [timelineMs] to source media timestamp inside
     * `[clip.trimStartMs .. clip.sourceDurationMs]`, honoring both constant speed and speed curve.
     */
    fun computeSourceFrameMs(clip: TimelineClip, timelineMs: Long): Long {
        val speed = clip.speed.coerceAtLeast(0.25f)
        val maxSource = (clip.trimStartMs + (clip.durationMs * speed).toLong())
            .coerceAtMost(clip.sourceDurationMs.coerceAtLeast(1L))
            .coerceAtLeast(clip.trimStartMs)
        val spanMs = (maxSource - clip.trimStartMs).coerceAtLeast(0L)
        if (clip.speedCurveEnabled && spanMs > 0L) {
            val progress = evaluateSpeedCurveProgress(clip, timelineMs)
            return (clip.trimStartMs + (progress * spanMs).toLong()).coerceIn(clip.trimStartMs, maxSource)
        }
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        return ((localMs * speed).toLong() + clip.trimStartMs)
            .coerceIn(clip.trimStartMs, maxSource)
    }

    /**
     * A timing curve from points (time 0..1, progress 0..1), joined by a monotone cubic
     * (Fritsch–Carlson tangents) so it turns exactly at the points without overshooting
     * between them. Ported from the reference (`KCurve.at`).
     */
    fun curveAt(pts: List<KeyCurvePoint>, t0: Float): Float {
        val t = t0.coerceIn(0f, 1f)
        if (pts.size < 2) return t
        val n = pts.size
        val h = FloatArray(n - 1) { (pts[it + 1].x - pts[it].x).coerceAtLeast(1e-4f) }
        val d = FloatArray(n - 1) { (pts[it + 1].y - pts[it].y) / h[it] }
        val m = FloatArray(n)
        if (n == 2) {
            m[0] = d[0]; m[1] = d[0]
        } else {
            for (i in 1 until n - 1) {
                m[i] = if (d[i - 1] * d[i] <= 0f) 0f else {
                    val w1 = 2 * h[i] + h[i - 1]; val w2 = h[i] + 2 * h[i - 1]
                    (w1 + w2) / (w1 / d[i - 1] + w2 / d[i])
                }
            }
            fun end(h0: Float, h1: Float, d0: Float, d1: Float): Float {
                var tt = ((2 * h0 + h1) * d0 - h0 * d1) / (h0 + h1)
                if (tt * d0 <= 0f) tt = 0f else if (abs(tt) > abs(3 * d0)) tt = 3 * d0
                return tt
            }
            m[0] = end(h[0], h[1], d[0], d[1])
            m[n - 1] = end(h[n - 2], h[n - 3], d[n - 2], d[n - 3])
        }
        val i = pts.indices.lastOrNull { pts[it].x <= t }?.coerceIn(0, n - 2) ?: 0
        val idx = if (i == n - 1) n - 2 else i
        val (x0, y0) = pts[idx]; val (x1, y1) = pts[idx + 1]
        val hh = (x1 - x0).coerceAtLeast(1e-4f)
        val s = ((t - x0) / hh).coerceIn(0f, 1f)
        val s2 = s * s; val s3 = s2 * s
        return ((2 * s3 - 3 * s2 + 1) * y0 + (s3 - 2 * s2 + s) * hh * m[idx] +
            (-2 * s3 + 3 * s2) * y1 + (s3 - s2) * hh * m[idx + 1]).coerceIn(0f, 1f)
    }

    /** Named preset curves for the Ease panel, ported from the reference (`KeyCurves`). */
    object KeyframeCurvePresets {
        private val QUARTERS = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

        private fun fromFn(base: List<Float> = QUARTERS, f: (Float) -> Float): List<KeyCurvePoint> {
            val n = 600
            val turns = (1 until n).map { it.toFloat() / n }.filter { t ->
                val a = f(t - 1f / n); val b = f(t); val c = f(t + 1f / n); (b - a) * (c - b) < 0f
            }
            val xs = (listOf(0f, 1f) + turns).toMutableList()
            for (bb in base) if (xs.none { abs(it - bb) < 0.09f }) xs += bb
            return xs.sorted().map { t ->
                KeyCurvePoint(t, if (t == 0f) 0f else if (t == 1f) 1f else f(t).coerceIn(0f, 1f))
            }
        }

        private fun pw(t: Float, e: Float) = t.toDouble().pow(e.toDouble()).toFloat()
        private fun inOut(f: (Float) -> Float): (Float) -> Float =
            { t -> if (t < 0.5f) f(t * 2) / 2 else 1f - f((1 - t) * 2) / 2 }
        private fun out(f: (Float) -> Float): (Float) -> Float = { t -> 1f - f(1f - t) }
        private val sine: (Float) -> Float = { t -> 1f - cos(t * PI.toFloat() / 2) }
        private val quad: (Float) -> Float = { t -> t * t }
        private val cubic: (Float) -> Float = { t -> t * t * t }
        private val quart: (Float) -> Float = { t -> pw(t, 4f) }
        private val circ: (Float) -> Float = { t -> 1f - kotlin.math.sqrt((1f - t * t).coerceAtLeast(0f)) }
        private val back: (Float) -> Float = { t -> val c = 1.70158f; (c + 1) * t * t * t - c * t * t }

        private fun damp(k: Int): List<KeyCurvePoint> {
            val first = 0.5f / (k + 1.2f)
            val step = (1f - first) / (k + 0.5f)
            val r = 0.45f + 0.07f * k
            val pts = mutableListOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(first * 0.5f, 0.6f), KeyCurvePoint(first, 1f))
            for (j in 0 until k) {
                val hit = first + step * (j + 1)
                pts += KeyCurvePoint(hit - step / 2, 1f - 0.32f * r.toDouble().pow(j).toFloat())
                if (hit < 0.97f) pts += KeyCurvePoint(hit, 1f)
            }
            if (pts.last().x < 1f) pts += KeyCurvePoint(1f, 1f)
            return pts
        }

        /** (label, curve points) pairs shown in the Ease panel, in display order. */
        val PRESETS: List<Pair<String, List<KeyCurvePoint>>> = listOf(
            "Linear" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(1f, 1f)),
            "Ease" to fromFn(f = inOut(sine)),
            "EaseIn" to fromFn(f = quad),
            "EaseOut" to fromFn(f = out(quad)),
            "Cubic" to fromFn(f = inOut(cubic)),
            "CubicIn" to fromFn(f = cubic),
            "CubicOut" to fromFn(f = out(cubic)),
            "Quart" to fromFn(f = inOut(quart)),
            "QuartIn" to fromFn(f = quart),
            "QuartOut" to fromFn(f = out(quart)),
            "Circ" to fromFn(f = inOut(circ)),
            "CircIn" to fromFn(f = circ),
            "CircOut" to fromFn(f = out(circ)),
            "Back" to fromFn(f = inOut(back)),
            "BackIn" to fromFn(f = back),
            "BackOut" to fromFn(f = out(back)),
            "Hold" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.98f, 0f), KeyCurvePoint(1f, 1f)),
            "Stutter1" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.35f, 0.55f), KeyCurvePoint(0.58f, 0.42f), KeyCurvePoint(1f, 1f)),
            "Stutter2" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.3f, 0.5f), KeyCurvePoint(0.56f, 0.3f), KeyCurvePoint(1f, 1f)),
            "Stutter3" to listOf(KeyCurvePoint(0f, 0f), KeyCurvePoint(0.26f, 0.55f), KeyCurvePoint(0.6f, 0.18f), KeyCurvePoint(1f, 1f))
        ) + (1..6).map { "Damp$it" to damp(it) }

        /** The preset name for [pts], or null when hand-shaped. */
        fun nameOf(pts: List<KeyCurvePoint>?): String? {
            if (pts == null) return null
            return PRESETS.firstOrNull { (_, p) ->
                p.size == pts.size && p.indices.all {
                    abs(p[it].x - pts[it].x) < 0.003f && abs(p[it].y - pts[it].y) < 0.003f
                }
            }?.first
        }
    }

    /**
     * Evaluates an effect's intensity at [localMs] (time relative to clip start).
     * Returns 0f when disabled or outside [ClipEffect.rangeStartMs]..[ClipEffect.rangeEndMs].
     */
    fun evaluateEffectIntensity(effect: ClipEffect, localMs: Long): Float {
        return evaluateEffectParams(effect, localMs).first
    }

    /**
     * Evaluates all three effect parameters (intensity, secondaryParam, tertiaryParam) at [localMs].
     * Respects [ClipEffect.enabled] and [ClipEffect.rangeStartMs]..[ClipEffect.rangeEndMs].
     */
    fun evaluateEffectParams(effect: ClipEffect, localMs: Long): Triple<Float, Float, Float> {
        if (!effect.enabled) return Triple(0f, effect.secondaryParam, effect.tertiaryParam)
        if (localMs < effect.rangeStartMs || localMs > effect.rangeEndMs) {
            return Triple(0f, effect.secondaryParam, effect.tertiaryParam)
        }
        return evaluateEffectParamsRaw(effect, localMs)
    }

    /**
     * Evaluates interpolated effect parameters at [localMs] regardless of [ClipEffect.enabled] or range bounds,
     * so sliders and response curves remain responsive while inspecting or keyframing.
     */
    fun evaluateEffectParamsRaw(effect: ClipEffect, localMs: Long): Triple<Float, Float, Float> {
        val kfs = effect.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.isEmpty()) {
            return Triple(
                effect.intensity.coerceIn(0f, 1f),
                effect.secondaryParam.coerceIn(0f, 1f),
                effect.tertiaryParam.coerceIn(0f, 1f)
            )
        }
        if (kfs.size == 1 || localMs <= kfs.first().timeOffsetMs) {
            val f = kfs.first()
            return Triple(
                f.intensity.coerceIn(0f, 1f),
                (f.secondaryParam ?: effect.secondaryParam).coerceIn(0f, 1f),
                (f.tertiaryParam ?: effect.tertiaryParam).coerceIn(0f, 1f)
            )
        }
        if (localMs >= kfs.last().timeOffsetMs) {
            val l = kfs.last()
            return Triple(
                l.intensity.coerceIn(0f, 1f),
                (l.secondaryParam ?: effect.secondaryParam).coerceIn(0f, 1f),
                (l.tertiaryParam ?: effect.tertiaryParam).coerceIn(0f, 1f)
            )
        }
        for (i in 0 until kfs.size - 1) {
            val a = kfs[i]
            val b = kfs[i + 1]
            if (localMs in a.timeOffsetMs..b.timeOffsetMs) {
                val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                val p = ((localMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
                val t = easedProgress(a.ease, a.curvePoints, p, a.bezier)
                val p1 = lerp(a.intensity, b.intensity, t).coerceIn(0f, 1f)
                val p2 = lerp(a.secondaryParam ?: effect.secondaryParam, b.secondaryParam ?: effect.secondaryParam, t).coerceIn(0f, 1f)
                val p3 = lerp(a.tertiaryParam ?: effect.tertiaryParam, b.tertiaryParam ?: effect.tertiaryParam, t).coerceIn(0f, 1f)
                return Triple(p1, p2, p3)
            }
        }
        return Triple(
            effect.intensity.coerceIn(0f, 1f),
            effect.secondaryParam.coerceIn(0f, 1f),
            effect.tertiaryParam.coerceIn(0f, 1f)
        )
    }

    fun hasEffectKeyframeNear(effect: ClipEffect, localMs: Long): Boolean {
        return effect.keyframes.any { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
    }

    fun upsertEffectKeyframe(
        effect: ClipEffect,
        localMs: Long,
        intensity: Float = effect.intensity,
        secondaryParam: Float = effect.secondaryParam,
        tertiaryParam: Float = effect.tertiaryParam
    ): ClipEffect {
        val safeEnd = effect.rangeEndMs.coerceAtLeast(effect.rangeStartMs + 1L)
        val clampedMs = localMs.coerceIn(effect.rangeStartMs, safeEnd)
        val clamped1 = intensity.coerceIn(0f, 1f)
        val clamped2 = secondaryParam.coerceIn(0f, 1f)
        val clamped3 = tertiaryParam.coerceIn(0f, 1f)
        val existingIdx = effect.keyframes.indexOfFirst { abs(it.timeOffsetMs - clampedMs) <= KEYFRAME_SNAP_MS }
        val existing = if (existingIdx >= 0) effect.keyframes[existingIdx] else null
        val newKf = EffectKeyframe(
            timeOffsetMs = existing?.timeOffsetMs ?: clampedMs,
            intensity = clamped1,
            secondaryParam = clamped2,
            tertiaryParam = clamped3,
            ease = existing?.ease ?: KeyframeEase.LINEAR,
            curvePoints = existing?.curvePoints,
            bezier = existing?.bezier
        )
        val updated = if (existingIdx >= 0) {
            effect.keyframes.toMutableList().apply { set(existingIdx, newKf) }
        } else {
            (effect.keyframes + newKf).sortedBy { it.timeOffsetMs }
        }
        return effect.copy(
            intensity = clamped1,
            secondaryParam = clamped2,
            tertiaryParam = clamped3,
            keyframes = updated
        )
    }

    fun toggleEffectKeyframeAt(effect: ClipEffect, localMs: Long): ClipEffect {
        val safeEnd = effect.rangeEndMs.coerceAtLeast(effect.rangeStartMs + 1L)
        val clampedMs = localMs.coerceIn(effect.rangeStartMs, safeEnd)
        val existingIdx = effect.keyframes.indexOfFirst { abs(it.timeOffsetMs - clampedMs) <= KEYFRAME_SNAP_MS }
        return if (existingIdx >= 0) {
            val remaining = effect.keyframes.toMutableList().apply { removeAt(existingIdx) }
            effect.copy(keyframes = remaining)
        } else {
            val (p1, p2, p3) = evaluateEffectParamsRaw(effect, clampedMs)
            val newKf = EffectKeyframe(
                timeOffsetMs = clampedMs,
                intensity = p1,
                secondaryParam = p2,
                tertiaryParam = p3
            )
            effect.copy(keyframes = (effect.keyframes + newKf).sortedBy { it.timeOffsetMs })
        }
    }

    fun hasKeyframeNear(clip: TimelineClip, timelineMs: Long): Boolean {
        val localMs = timelineMs - clip.startTimeMs
        if (localMs < 0L || localMs > clip.durationMs) return false
        return clip.keyframes.any { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
    }

    /**
     * Inserts or updates a keyframe at [timelineMs] with [transform]'s values.
     *
     * The clip's base [TimelineClip.transform] is intentionally left untouched: it is the
     * no-keyframe value, and clobbering it made later slider reads (and keyframe deletion)
     * behave surprisingly. [snapMs] widens the "same keyframe" window; slider-driven upserts
     * pass 0 so moving the playhead a little and dragging creates a distinct keyframe (the
     * 85 ms toggle snap used to swallow those, which read as "no animation").
     * An existing keyframe keeps its ease/curve when its values are updated.
     */
    fun upsertKeyframe(
        clip: TimelineClip,
        timelineMs: Long,
        transform: ClipTransform,
        snapMs: Long = KEYFRAME_SNAP_MS
    ): TimelineClip {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existingIdx = clip.keyframes.indexOfFirst { abs(it.timeOffsetMs - localMs) <= snapMs }
        val existing = if (existingIdx >= 0) clip.keyframes[existingIdx] else null
        val clamped = transform.clampedCrop()
        val newKf = ClipKeyframe(
            timeOffsetMs = existing?.timeOffsetMs ?: localMs,
            offsetX = clamped.offsetX,
            offsetY = clamped.offsetY,
            scale = clamped.scale,
            rotationDeg = clamped.rotationDeg,
            opacity = clamped.opacity,
            cropLeft = clamped.cropLeft,
            cropTop = clamped.cropTop,
            cropRight = clamped.cropRight,
            cropBottom = clamped.cropBottom,
            cropCornerRadius = clamped.cropCornerRadius,
            ease = existing?.ease ?: KeyframeEase.LINEAR,
            curvePoints = existing?.curvePoints,
            bezier = existing?.bezier,
            posZ = clamped.posZ,
            depthY = clamped.depthY,
            rotXDeg = clamped.rotXDeg,
            rotYDeg = clamped.rotYDeg,
            scaleX = clamped.scaleX.coerceIn(0.05f, 8f),
            scaleY = clamped.scaleY.coerceIn(0.05f, 8f),
            scaleZ = clamped.scaleZ.coerceIn(0.05f, 8f),
            colorHex = clamped.colorHex
        )
        val updated = if (existingIdx >= 0) {
            clip.keyframes.toMutableList().apply { set(existingIdx, newKf) }
        } else {
            (clip.keyframes + newKf).sortedBy { it.timeOffsetMs }
        }
        return clip.copy(keyframes = updated)
    }

    fun toggleKeyframeAt(clip: TimelineClip, timelineMs: Long): TimelineClip {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val existingIdx = clip.keyframes.indexOfFirst { abs(it.timeOffsetMs - localMs) <= KEYFRAME_SNAP_MS }
        return if (existingIdx >= 0) {
            val remaining = clip.keyframes.toMutableList().apply { removeAt(existingIdx) }
            clip.copy(keyframes = remaining)
        } else {
            val current = evaluateAt(clip, timelineMs)
            upsertKeyframe(clip, timelineMs, current)
        }
    }

    /**
     * The keyframe segment containing [timelineMs]: (start keyframe index in the sorted list)
     * to the next. Null when the playhead is not strictly between two keyframes.
     */
    fun segmentAt(clip: TimelineClip, timelineMs: Long): Pair<ClipKeyframe, ClipKeyframe>? {
        val kfs = clip.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.size < 2) return null
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        for (i in 0 until kfs.size - 1) {
            if (localMs in kfs[i].timeOffsetMs until kfs[i + 1].timeOffsetMs) {
                return kfs[i] to kfs[i + 1]
            }
        }
        return null
    }

    /** The clip with the segment-start keyframe (at [startTimeOffsetMs]) re-eased. */
    fun withSegmentEase(
        clip: TimelineClip,
        startTimeOffsetMs: Long,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier? = null
    ): TimelineClip = clip.copy(
        keyframes = clip.keyframes.map { kf ->
            if (kf.timeOffsetMs == startTimeOffsetMs) {
                kf.copy(ease = ease, curvePoints = curvePoints, bezier = bezier)
            } else kf
        }
    )

    /**
     * The effect keyframe segment containing timeline time [timelineMs] for [clip] and [effect].
     * Strictly scoped to [ClipEffect.keyframes], never touching clip-level transform keyframes.
     */
    fun effectSegmentAt(
        clip: TimelineClip,
        effect: ClipEffect,
        timelineMs: Long
    ): Pair<EffectKeyframe, EffectKeyframe>? {
        val kfs = effect.keyframes.sortedBy { it.timeOffsetMs }
        if (kfs.size < 2) return null
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        for (i in 0 until kfs.size - 1) {
            if (localMs in kfs[i].timeOffsetMs until kfs[i + 1].timeOffsetMs) {
                return kfs[i] to kfs[i + 1]
            }
        }
        return null
    }

    /**
     * Re-eases a single [EffectKeyframe] inside the target [effectId] ONLY, leaving general
     * clip transform keyframes and all other effects untouched.
     */
    fun withEffectSegmentEase(
        clip: TimelineClip,
        effectId: String,
        startTimeOffsetMs: Long,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier? = null
    ): TimelineClip = clip.copy(
        effects = clip.effects.map { eff ->
            if (eff.id != effectId) eff
            else eff.copy(
                keyframes = eff.keyframes.map { kf ->
                    if (kf.timeOffsetMs == startTimeOffsetMs) {
                        kf.copy(ease = ease, curvePoints = curvePoints, bezier = bezier)
                    } else kf
                }
            )
        }
    )

    /**
     * Applies the same interpolation curve across all keyframes on a single target
     * (transform or one effect) or across the entire clip when [applyWholeClip] is true.
     */
    fun withAllKeyframesEase(
        clip: TimelineClip,
        targetId: String,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier?,
        applyWholeClip: Boolean
    ): TimelineClip {
        val applyToTransform = applyWholeClip || targetId == "__GENERAL__"
        val updatedTransformKfs = if (applyToTransform) {
            clip.keyframes.map { it.copy(ease = ease, curvePoints = curvePoints, bezier = bezier) }
        } else clip.keyframes

        val updatedEffects = clip.effects.map { eff ->
            if (applyWholeClip || eff.id == targetId) {
                eff.copy(
                    keyframes = eff.keyframes.map {
                        it.copy(ease = ease, curvePoints = curvePoints, bezier = bezier)
                    }
                )
            } else eff
        }
        return clip.copy(
            keyframes = updatedTransformKfs,
            effects = updatedEffects
        )
    }

    fun clampClipLocalMs(clip: TimelineClip, timelineMs: Long): Long =
        (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)

    fun clipScrubToTimelineMs(clip: TimelineClip, localMs: Long): Long =
        clip.startTimeMs + localMs.coerceIn(0L, clip.durationMs)

    /**
     * Applies relative transform deltas across all selected visual clips simultaneously.
     * Inserts/updates a keyframe automatically when [autoKeyframe] is true or keyframes already exist.
     */
    fun applyGroupTransformDelta(
        clips: List<TimelineClip>,
        selectedIds: Set<String>,
        playheadMs: Long,
        deltaX: Float = 0f,
        deltaY: Float = 0f,
        scaleMultiplier: Float = 1f,
        deltaRotationDeg: Float = 0f,
        autoKeyframe: Boolean = false
    ): List<TimelineClip> {
        if (selectedIds.isEmpty()) return clips
        return clips.map { clip ->
            if (clip.id !in selectedIds || clip.type == MediaType.AUDIO) {
                clip
            } else {
                val cur = evaluateAt(clip, playheadMs)
                val updatedTransform = cur.copy(
                    offsetX = (cur.offsetX + deltaX).coerceIn(-0.95f, 0.95f),
                    offsetY = (cur.offsetY + deltaY).coerceIn(-0.95f, 0.95f),
                    scale = (cur.scale * scaleMultiplier).coerceIn(0.15f, 4.0f),
                    rotationDeg = (cur.rotationDeg + deltaRotationDeg) % 360f
                )
                if (clip.keyframes.isNotEmpty() || autoKeyframe) {
                    upsertKeyframe(clip, playheadMs, updatedTransform)
                } else {
                    clip.copy(transform = updatedTransform)
                }
            }
        }
    }

    /**
     * Hit-tests gizmo handles and rotated bounding quad in inner canvas space,
     * intentionally allowing coordinates outside [0..canvasWidth, 0..canvasHeight] so
     * handles extending into black letterbox/pillarbox margins remain interactive.
     */
    fun hitTestGizmo(
        activeSelectedClips: List<TimelineClip>,
        playheadMs: Long,
        tapX: Float,
        tapY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        handleRadiusPx: Float,
        rotHandleDistancePx: Float = 28f
    ): GizmoHitResult {
        if (activeSelectedClips.isEmpty() || canvasWidth <= 0f || canvasHeight <= 0f) {
            return GizmoHitResult(GizmoHitZone.NONE, null)
        }
        val geom = computeGroupGizmoGeometry(
            activeSelectedClips = activeSelectedClips,
            playheadMs = playheadMs,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            rotHandleDistancePx = rotHandleDistancePx
        ) ?: return GizmoHitResult(GizmoHitZone.NONE, null)

        val distRot = kotlin.math.hypot(tapX - geom.rotationHandle.first, tapY - geom.rotationHandle.second)
        if (distRot <= handleRadiusPx) {
            return GizmoHitResult(GizmoHitZone.ROTATE_HANDLE, geom)
        }

        val corners = listOf(geom.topLeft, geom.topRight, geom.bottomRight, geom.bottomLeft)
        if (corners.any { (cx, cy) -> kotlin.math.hypot(tapX - cx, tapY - cy) <= handleRadiusPx }) {
            return GizmoHitResult(GizmoHitZone.SCALE_HANDLE, geom)
        }

        if (isPointInGizmoQuad(tapX, tapY, geom)) {
            return GizmoHitResult(GizmoHitZone.BODY, geom)
        }

        return GizmoHitResult(GizmoHitZone.NONE, geom)
    }

    fun isPointInGizmoQuad(x: Float, y: Float, geom: GizmoGeometry): Boolean {
        val dx = x - geom.centerX
        val dy = y - geom.centerY
        val rad = Math.toRadians(-geom.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val localX = dx * cosA - dy * sinA
        val localY = dx * sinA + dy * cosA
        return abs(localX) <= geom.halfWidth && abs(localY) <= geom.halfHeight
    }

    /**
     * Computes exact bounding box & gizmo handle coordinates in canvas space for a single clip.
     * Tightly fits SHAPE (`widthFraction`/`heightFraction` / square circle) and TEXT/CAPTION bounds.
     */
    fun computeGizmoGeometry(
        clip: TimelineClip,
        transform: ClipTransform,
        canvasWidth: Float,
        canvasHeight: Float,
        rotHandleDistancePx: Float = 44f,
        playheadMs: Long = clip.startTimeMs
    ): GizmoGeometry {
        val c = transform.clampedCrop()
        var cropOffsetLocalX = 0f
        var cropOffsetLocalY = 0f
        val (baseW, baseH) = when {
            clip.type == MediaType.SHAPE && clip.shapeSpec != null -> {
                val evalShape = ShapeAndMaskEngine.evaluateShapeAt(
                    clip.shapeSpec,
                    clampClipLocalMs(clip, playheadMs)
                )
                val rawW = (canvasWidth * evalShape.widthFraction.coerceIn(0.05f, 0.98f)).coerceAtLeast(18f)
                val rawH = (canvasHeight * evalShape.heightFraction.coerceIn(0.05f, 0.98f)).coerceAtLeast(18f)
                if (clip.shapeSpec.type == com.example.model.ShapeType.CIRCLE) {
                    val side = minOf(rawW, rawH)
                    side to side
                } else {
                    rawW to rawH
                }
            }
            clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION -> {
                val (normW, normH) = SrtParserAndFontEngine.measureNormalizedBounds(clip)
                (canvasWidth * normW).coerceAtLeast(36f) to (canvasHeight * normH).coerceAtLeast(24f)
            }
            else -> {
                val origW = clip.sourceWidth.coerceAtLeast(1).toFloat()
                val origH = clip.sourceHeight.coerceAtLeast(1).toFloat()
                val fitScale = minOf(canvasWidth / origW, canvasHeight / origH)
                val fullW = origW * fitScale
                val fullH = origH * fitScale
                val keepW = (1f - c.cropLeft - c.cropRight).coerceAtLeast(0.10f)
                val keepH = (1f - c.cropTop - c.cropBottom).coerceAtLeast(0.10f)
                cropOffsetLocalX = ((c.cropLeft - c.cropRight) * 0.5f) * fullW * transform.scale
                cropOffsetLocalY = ((c.cropTop - c.cropBottom) * 0.5f) * fullH * transform.scale
                (fullW * keepW) to (fullH * keepH)
            }
        }
        val halfW = (baseW * transform.scale) / 2f
        val halfHeight = (baseH * transform.scale) / 2f

        val rad = Math.toRadians(transform.rotationDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        val cx = canvasWidth * (0.5f + transform.offsetX) + (cropOffsetLocalX * cosA - cropOffsetLocalY * sinA)
        val cy = canvasHeight * (0.5f + transform.offsetY) + (cropOffsetLocalX * sinA + cropOffsetLocalY * cosA)

        fun rotatePoint(lx: Float, ly: Float): Pair<Float, Float> {
            return (cx + lx * cosA - ly * sinA) to (cy + lx * sinA + ly * cosA)
        }

        return GizmoGeometry(
            centerX = cx,
            centerY = cy,
            halfWidth = halfW,
            halfHeight = halfHeight,
            rotationDeg = transform.rotationDeg,
            topLeft = rotatePoint(-halfW, -halfHeight),
            topRight = rotatePoint(halfW, -halfHeight),
            bottomRight = rotatePoint(halfW, halfHeight),
            bottomLeft = rotatePoint(-halfW, halfHeight),
            rotationHandle = rotatePoint(0f, -halfHeight - rotHandleDistancePx)
        )
    }

    /**
     * Computes a unified gizmo bounding box for one or multiple active selected clips.
     */
    fun computeGroupGizmoGeometry(
        activeSelectedClips: List<TimelineClip>,
        playheadMs: Long,
        canvasWidth: Float,
        canvasHeight: Float,
        rotHandleDistancePx: Float = 28f
    ): GizmoGeometry? {
        if (activeSelectedClips.isEmpty()) return null
        if (activeSelectedClips.size == 1) {
            val single = activeSelectedClips.first()
            return computeGizmoGeometry(
                clip = single,
                transform = evaluateAt(single, playheadMs),
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                rotHandleDistancePx = rotHandleDistancePx,
                playheadMs = playheadMs
            )
        }
        val geoms = activeSelectedClips.map { clip ->
            computeGizmoGeometry(
                clip = clip,
                transform = evaluateAt(clip, playheadMs),
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                rotHandleDistancePx = rotHandleDistancePx,
                playheadMs = playheadMs
            )
        }
        val allCorners = geoms.flatMap { listOf(it.topLeft, it.topRight, it.bottomRight, it.bottomLeft) }
        val minX = allCorners.minOf { it.first }
        val maxX = allCorners.maxOf { it.first }
        val minY = allCorners.minOf { it.second }
        val maxY = allCorners.maxOf { it.second }
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val hw = ((maxX - minX) / 2f).coerceAtLeast(24f)
        val hh = ((maxY - minY) / 2f).coerceAtLeast(24f)
        return GizmoGeometry(
            centerX = cx,
            centerY = cy,
            halfWidth = hw,
            halfHeight = hh,
            rotationDeg = 0f,
            topLeft = minX to minY,
            topRight = maxX to minY,
            bottomRight = maxX to maxY,
            bottomLeft = minX to maxY,
            rotationHandle = cx to (minY - rotHandleDistancePx)
        )
    }

    /**
     * Hit-tests visible video/image/text/shape clips from top track down to bottom.
     */
    fun hitTestClips(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        playheadMs: Long,
        tapX: Float,
        tapY: Float,
        canvasWidth: Float,
        canvasHeight: Float
    ): TimelineClip? {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return null
        val visibleTracks = tracks.filter { !it.isAudio && it.isVisible }

        for (track in visibleTracks) {
            val active = clips.filter {
                it.trackId == track.id && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs
            }.reversed()

            for (clip in active) {
                val evaluated = evaluateAt(clip, playheadMs)
                if (evaluated.opacity <= 0.02f) continue

                val geom = computeGizmoGeometry(
                    clip = clip,
                    transform = evaluated,
                    canvasWidth = canvasWidth,
                    canvasHeight = canvasHeight,
                    playheadMs = playheadMs
                )
                val dx = tapX - geom.centerX
                val dy = tapY - geom.centerY
                val rad = Math.toRadians(-evaluated.rotationDeg.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val localX = dx * cosA - dy * sinA
                val localY = dx * sinA + dy * cosA

                if (abs(localX) <= geom.halfWidth && abs(localY) <= geom.halfHeight) {
                    return clip
                }
            }
        }
        return null
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * Evaluates AbsentMotion-inspired procedural motion deltas on top of a base [ClipTransform]:
     * SWING (pendulum rotation), OSCILLATE (axis wave float), WIGGLE (organic multi-octave noise),
     * PULSE (breathing scale), SPRING_POP (damped harmonic overshoot on entry), CARD_TILT_3D (floating card sway).
     */
    fun applyProceduralMotion(
        base: ClipTransform,
        spec: ProceduralMotionSpec?,
        localMs: Long
    ): ClipTransform {
        if (spec == null || spec.type == MotionBehaviorType.NONE || spec.amplitude <= 0.0001f) {
            return base
        }
        val tSec = (localMs.coerceAtLeast(0L) / 1000f)
        val freq = spec.frequencyHz.coerceIn(0.05f, 12f)
        val amp = spec.amplitude.coerceIn(0f, 2f)
        val phaseRad = Math.toRadians(spec.phaseDeg.toDouble()).toFloat()
        val omega = (2.0 * PI * freq).toFloat()

        return when (spec.type) {
            MotionBehaviorType.NONE -> base
            MotionBehaviorType.SWING -> {
                val swingDeg = sin(omega * tSec + phaseRad) * (18f * amp)
                val bobY = (1f - cos(omega * tSec + phaseRad)) * (0.015f * amp)
                base.copy(
                    rotationDeg = base.rotationDeg + swingDeg,
                    offsetY = (base.offsetY + bobY).coerceIn(-1.5f, 1.5f)
                )
            }
            MotionBehaviorType.OSCILLATE -> {
                val axisRad = Math.toRadians(spec.axisAngleDeg.toDouble()).toFloat()
                val wave = sin(omega * tSec + phaseRad) * (0.06f * amp)
                base.copy(
                    offsetX = (base.offsetX + cos(axisRad) * wave).coerceIn(-1.5f, 1.5f),
                    offsetY = (base.offsetY + sin(axisRad) * wave).coerceIn(-1.5f, 1.5f)
                )
            }
            MotionBehaviorType.WIGGLE -> {
                val wX = (sin(omega * tSec + phaseRad) * 0.6f + sin(omega * 2.17f * tSec + 1.3f) * 0.4f) * (0.032f * amp)
                val wY = (cos(omega * 0.91f * tSec + phaseRad + 0.7f) * 0.6f + cos(omega * 2.43f * tSec) * 0.4f) * (0.032f * amp)
                val wRot = sin(omega * 1.37f * tSec + 2.1f) * (4.5f * amp)
                base.copy(
                    offsetX = (base.offsetX + wX).coerceIn(-1.5f, 1.5f),
                    offsetY = (base.offsetY + wY).coerceIn(-1.5f, 1.5f),
                    rotationDeg = base.rotationDeg + wRot
                )
            }
            MotionBehaviorType.PULSE -> {
                val pulse = 1f + sin(omega * tSec + phaseRad) * (0.14f * amp)
                base.copy(scale = (base.scale * pulse).coerceIn(0.15f, 4.5f))
            }
            MotionBehaviorType.SPRING_POP -> {
                val decay = exp(-(2.5f + spec.damping.coerceIn(0.05f, 1f) * 6f) * tSec)
                val popCurve = 1f - decay * cos((omega * 1.6f + 6f) * tSec)
                val scaleMult = (0.65f + (popCurve - 0.65f).coerceAtLeast(-0.45f) * (0.35f + 0.35f * amp)).coerceIn(0.2f, 2.2f)
                val alphaMult = (tSec * (4.5f + freq * 2f)).coerceIn(0f, 1f)
                base.copy(
                    scale = (base.scale * scaleMult).coerceIn(0.15f, 4.5f),
                    opacity = (base.opacity * alphaMult).coerceIn(0f, 1f)
                )
            }
            MotionBehaviorType.CARD_TILT_3D -> {
                val tiltDeg = sin(omega * 0.8f * tSec + phaseRad) * (4.2f * amp)
                val floatY = sin(omega * tSec + phaseRad) * (0.022f * amp)
                val subtleScale = 1f + cos(omega * 0.8f * tSec + phaseRad) * (0.035f * amp)
                base.copy(
                    offsetY = (base.offsetY + floatY).coerceIn(-1.5f, 1.5f),
                    rotationDeg = base.rotationDeg + tiltDeg,
                    scale = (base.scale * subtleScale).coerceIn(0.15f, 4.5f)
                )
            }
        }
    }

    /**
     * Evaluates clip transform including keyframes, procedural motion, and cycle-safe Null/parent
     * inheritance across arbitrary parenting chains.
     */
    fun resolveParentedTransform(
        clip: TimelineClip,
        allClips: List<TimelineClip>,
        timelineMs: Long,
        visited: MutableSet<String> = HashSet()
    ): ClipTransform {
        val localMs = (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val selfAnimated = applyProceduralMotion(evaluateAt(clip, timelineMs), clip.proceduralMotion, localMs)
        val parentId = clip.parentClipId ?: return selfAnimated
        if (!visited.add(clip.id)) return selfAnimated
        val parent = allClips.firstOrNull { it.id == parentId } ?: return selfAnimated
        if (!visited.add(parent.id) && allClips.any { it.id == parent.parentClipId }) {
            // Cycle already detected on grandparent check when recursing below; guard parent self-loop
            if (parent.parentClipId == clip.id) return selfAnimated
        }
        visited.remove(parent.id)
        val parentEval = resolveParentedTransform(parent, allClips, timelineMs, visited)
        val parentAnchor = parent.transform
        val dX = parentEval.offsetX - parentAnchor.offsetX
        val dY = parentEval.offsetY - parentAnchor.offsetY
        val dRot = parentEval.rotationDeg - parentAnchor.rotationDeg
        val scaleFactor = if (parentAnchor.scale > 0.01f) (parentEval.scale / parentAnchor.scale) else parentEval.scale

        val rad = Math.toRadians(dRot.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val relX = (selfAnimated.offsetX - parentAnchor.offsetX) * scaleFactor
        val relY = (selfAnimated.offsetY - parentAnchor.offsetY) * scaleFactor
        val rotatedX = relX * cosA - relY * sinA
        val rotatedY = relX * sinA + relY * cosA

        return selfAnimated.copy(
            offsetX = (parentAnchor.offsetX + dX + rotatedX).coerceIn(-2f, 2f),
            offsetY = (parentAnchor.offsetY + dY + rotatedY).coerceIn(-2f, 2f),
            scale = (selfAnimated.scale * scaleFactor).coerceIn(0.15f, 4.5f),
            rotationDeg = selfAnimated.rotationDeg + dRot,
            opacity = (selfAnimated.opacity * parentEval.opacity).coerceIn(0f, 1f)
        ).clampedCrop()
    }

    /**
     * Estimates normalized shutter speed (0..1) and motion angle (0..1 representing 0..2pi) at
     * [timelineMs] for velocity-driven GLSL Motion Blur.
     */
    fun estimateVelocity(
        clip: TimelineClip,
        allClips: List<TimelineClip>,
        timelineMs: Long
    ): Pair<Float, Float> {
        val prev = resolveParentedTransform(clip, allClips, (timelineMs - 16L).coerceAtLeast(clip.startTimeMs))
        val next = resolveParentedTransform(clip, allClips, (timelineMs + 16L).coerceAtMost(clip.endTimeMs))
        val vx = next.offsetX - prev.offsetX
        val vy = next.offsetY - prev.offsetY
        val vScale = abs(next.scale - prev.scale) * 0.45f
        val vRot = abs(next.rotationDeg - prev.rotationDeg) / 90f
        val speed = (hypot(vx, vy) * 18f + vScale * 8f + vRot * 6f).coerceIn(0f, 1f)
        val angleRad = if (hypot(vx, vy) > 0.0002f) atan2(vy, vx) else 0f
        val normAngle = (((angleRad / (2f * PI.toFloat())) % 1f) + 1f) % 1f
        return speed to normAngle
    }

    private fun lerpArgb(c0: Long, c1: Long, t: Float): Long {
        val a = lerp(((c0 ushr 24) and 0xFF).toFloat(), ((c1 ushr 24) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        val r = lerp(((c0 ushr 16) and 0xFF).toFloat(), ((c1 ushr 16) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        val g = lerp(((c0 ushr 8) and 0xFF).toFloat(), ((c1 ushr 8) and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        val b = lerp((c0 and 0xFF).toFloat(), (c1 and 0xFF).toFloat(), t).roundToInt().coerceIn(0, 255)
        return ((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()) and 0xFFFFFFFFL
    }
}
