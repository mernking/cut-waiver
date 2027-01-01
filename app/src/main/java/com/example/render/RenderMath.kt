package com.example.render

import com.example.engine.TransformMath
import com.example.model.ClipMask
import com.example.model.ClipTransition
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import kotlin.math.max

/**
 * The single source of truth for "what is on screen at time t".
 *
 * Preview and export both call [layers]; neither is allowed to re-derive clip selection,
 * speed mapping, keyframes, effect ranges or transition progress on its own.
 *
 * Semantics intentionally mirror the existing composite renderer (`MediaPipeline`):
 *  - drawing order is bottom-to-top (`tracks.asReversed()`),
 *  - an incoming clip's `transitionIn` begins at its own start and wins over the outgoing
 *    clip's `transitionOut` when both are present,
 *  - during a transition the counterpart frame is held (previous clip's last frame for
 *    `transitionIn`, next clip's first frame for `transitionOut`).
 */
object RenderMath {

    const val MIN_OPACITY = 0.01f
    private const val MIN_SCALE = 0.15f
    private const val MAX_SCALE = 4.5f
    private const val ZOOM_DRIFT_GAIN = 0.35f
    private const val TRANSITION_TAIL_MS = 33L

    /** Tracks that can contribute pixels, bottom-to-top. */
    fun visibleTracks(project: RenderProject): List<TimelineTrack> =
        project.tracks.asReversed().filter { !it.isAudio && it.isVisible }

    fun isPicture(clip: TimelineClip): Boolean =
        clip.type == MediaType.VIDEO || clip.type == MediaType.IMAGE

    fun isOverlay(clip: TimelineClip): Boolean =
        clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION || clip.type == MediaType.SHAPE || clip.type == MediaType.OBJECT_3D

    fun localMs(clip: TimelineClip, timelineMs: Long): Long =
        (timelineMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)

    /**
     * Timeline time -> source position, honouring constant speed, speed curves, and the clip's
     * trim window. Single source of truth shared with `TimelineEngine.computeSourceFrameMs`.
     */
    fun sourceTimeMs(clip: TimelineClip, timelineMs: Long): Long =
        TransformMath.computeSourceFrameMs(clip, timelineMs)

    /** Keyframed transform plus parented rigging, procedural motion, and zoom-drift effect. */
    fun transformAt(
        clip: TimelineClip,
        timelineMs: Long,
        allClips: List<TimelineClip> = listOf(clip)
    ): com.example.model.ClipTransform {
        val local = localMs(clip, timelineMs)
        var t = TransformMath.resolveParentedTransform(clip, allClips, timelineMs)
        var zoom = 0f
        for (e in clip.effects) {
            if (e.enabled && e.type == EffectType.ZOOM_DRIFT && local in e.rangeStartMs..e.rangeEndMs) {
                zoom = max(zoom, TransformMath.evaluateEffectIntensity(e, local))
            }
        }
        if (zoom > 0f) {
            t = t.copy(scale = (t.scale * (1f + zoom * ZOOM_DRIFT_GAIN)).coerceIn(MIN_SCALE, MAX_SCALE))
        }
        return t
    }

    /** Enabled visual effects inside their range, plus automatic velocity-driven motion blur. */
    fun fxAt(
        clip: TimelineClip,
        timelineMs: Long,
        allClips: List<TimelineClip> = listOf(clip)
    ): List<FxPass> {
        val local = localMs(clip, timelineMs)
        val out = ArrayList<FxPass>(clip.effects.size + 1)
        for (e in clip.effects) {
            if (!e.enabled || e.type.isAudioEffect || e.type == EffectType.ZOOM_DRIFT) continue
            if (local < e.rangeStartMs || local > e.rangeEndMs) continue
            val (p1, p2, p3) = TransformMath.evaluateEffectParams(e, local)
            out += FxPass(e.type, p1, p2, p3, local, colorHex = e.colorHex, angleDeg = e.angleDeg)
        }
        if (clip.motionBlurAmount > 0.01f) {
            val (velSpeed, velAngle01) = TransformMath.estimateVelocity(clip, allClips, timelineMs)
            if (velSpeed > 0.015f) {
                val shutter = (velSpeed * clip.motionBlurAmount.coerceIn(0f, 1.5f)).coerceIn(0.05f, 1f)
                out += FxPass(EffectType.MOTION_BLUR, shutter, velAngle01, 0.85f, local)
            }
        }
        return out
    }

    fun masksAt(clip: TimelineClip, timelineMs: Long): List<ClipMask> {
        val local = localMs(clip, timelineMs)
        return clip.masks.filter { it.enabled && local in it.rangeStartMs..it.rangeEndMs }
    }

    fun gradeAt(clip: TimelineClip, bypassGradeForClipId: String?): ColorGrade =
        if (clip.id == bypassGradeForClipId) ColorGrade() else clip.colorGrade

    /**
     * Every layer to draw at [timelineMs], bottom-to-top.
     *
     * @param bypassGradeForClipId the clip the colour workspace is currently isolating
     */
    fun layers(
        project: RenderProject,
        timelineMs: Long,
        bypassGradeForClipId: String? = null
    ): List<LayerDraw> {
        val byTrack = project.clips.groupBy { it.trackId }
        val out = ArrayList<LayerDraw>()
        var order = 0

        for (track in visibleTracks(project)) {
            val clips = byTrack[track.id].orEmpty().sortedBy { it.startTimeMs }
            if (clips.isEmpty()) continue
            val clip = clips.firstOrNull { !it.isNullController && timelineMs >= it.startTimeMs && timelineMs < it.endTimeMs }
                ?: continue

            val pair = transitionFor(clips, clip, timelineMs)
            if (pair != null) {
                val from = layerOf(project, pair.from, track, pair.fromTimelineMs, pair.fromSourceMs, order, bypassGradeForClipId, pair.draw(TransitionRole.FROM))
                val to = layerOf(project, pair.to, track, pair.toTimelineMs, pair.toSourceMs, order + 1, bypassGradeForClipId, pair.draw(TransitionRole.TO))
                if (from != null) { out += from; order++ }
                if (to != null) { out += to; order++ }
            } else {
                val soloTr = soloTransitionFor(clip, timelineMs)
                val source = sourceTimeMs(clip, timelineMs)
                val layer = layerOf(project, clip, track, timelineMs, source, order, bypassGradeForClipId, soloTr)
                if (layer != null) { out += layer; order++ }
            }
        }
        return out
    }

    /** Layers for one track only. Used by the per-lane preview. */
    fun trackLayers(
        project: RenderProject,
        trackId: String,
        timelineMs: Long,
        bypassGradeForClipId: String? = null
    ): List<LayerDraw> = layers(project, timelineMs, bypassGradeForClipId).filter { it.trackId == trackId }

    /** The clip that owns this track at [timelineMs], if any. */
    fun clipAt(project: RenderProject, trackId: String, timelineMs: Long): TimelineClip? =
        project.clips
            .filter { it.trackId == trackId && timelineMs >= it.startTimeMs && timelineMs < it.endTimeMs }
            .minByOrNull { it.startTimeMs }

    // ---------------------------------------------------------------- transitions

    private data class Pair(
        val from: TimelineClip,
        val to: TimelineClip,
        val fromTimelineMs: Long,
        val toTimelineMs: Long,
        val fromSourceMs: Long,
        val toSourceMs: Long,
        val type: GLTransitionType,
        val progress: Float,
        val smoothness: Float,
        val angleDeg: Float,
        val pairId: String
    ) {
        fun draw(role: TransitionRole) = TransitionDraw(
            pairId = pairId,
            type = type,
            progress = progress,
            role = role,
            smoothness = smoothness,
            angleDeg = angleDeg
        )
    }

    /**
     * `transitionIn` wins over `transitionOut`, matching `MediaPipeline`'s else-if.
     * Prefers adjacent/preceding neighbor on the same track (with small overlap tolerance);
     * if none exists, [soloTransitionFor] still lets the clip transition cleanly in/out.
     */
    private fun transitionFor(clips: List<TimelineClip>, clip: TimelineClip, timelineMs: Long): Pair? {
        clip.transitionIn?.let { tr ->
            val p = inProgress(tr, clip.startTimeMs, clip.endTimeMs, timelineMs)
            if (p != null) {
                val prev = clips.lastOrNull { it.id != clip.id && it.endTimeMs <= clip.startTimeMs }
                    ?: clips.lastOrNull { it.id != clip.id && it.startTimeMs < clip.startTimeMs && it.endTimeMs <= clip.startTimeMs + 150L }
                    ?: return@let
                val tail = (prev.endTimeMs - TRANSITION_TAIL_MS).coerceAtLeast(prev.startTimeMs)
                return Pair(
                    from = prev, to = clip,
                    fromTimelineMs = tail, toTimelineMs = timelineMs,
                    fromSourceMs = sourceTimeMs(prev, tail), toSourceMs = sourceTimeMs(clip, timelineMs),
                    type = tr.type, progress = p,
                    smoothness = tr.smoothness, angleDeg = tr.angleDeg,
                    pairId = "${clip.id}:in"
                )
            }
        }
        clip.transitionOut?.let { tr ->
            val p = outProgress(tr, clip.startTimeMs, clip.endTimeMs, timelineMs)
            if (p != null) {
                val next = clips.firstOrNull { it.id != clip.id && it.startTimeMs >= clip.endTimeMs }
                    ?: clips.firstOrNull { it.id != clip.id && it.endTimeMs > clip.endTimeMs && it.startTimeMs >= clip.endTimeMs - 150L }
                    ?: return@let
                val head = next.startTimeMs
                return Pair(
                    from = clip, to = next,
                    fromTimelineMs = timelineMs, toTimelineMs = head,
                    fromSourceMs = sourceTimeMs(clip, timelineMs), toSourceMs = sourceTimeMs(next, head),
                    type = tr.type, progress = p,
                    smoothness = tr.smoothness, angleDeg = tr.angleDeg,
                    pairId = "${clip.id}:out"
                )
            }
        }
        return null
    }

    private fun soloTransitionFor(clip: TimelineClip, timelineMs: Long): TransitionDraw? {
        clip.transitionIn?.let { tr ->
            val p = inProgress(tr, clip.startTimeMs, clip.endTimeMs, timelineMs)
            if (p != null) {
                return TransitionDraw(
                    pairId = "${clip.id}:in",
                    type = tr.type,
                    progress = p,
                    role = TransitionRole.TO,
                    smoothness = tr.smoothness,
                    angleDeg = tr.angleDeg
                )
            }
        }
        clip.transitionOut?.let { tr ->
            val p = outProgress(tr, clip.startTimeMs, clip.endTimeMs, timelineMs)
            if (p != null) {
                return TransitionDraw(
                    pairId = "${clip.id}:out",
                    type = tr.type,
                    progress = p,
                    role = TransitionRole.FROM,
                    smoothness = tr.smoothness,
                    angleDeg = tr.angleDeg
                )
            }
        }
        return null
    }

    private fun inProgress(tr: ClipTransition, startMs: Long, endMs: Long, atMs: Long): Float? {
        if (tr.type == GLTransitionType.NONE || tr.durationMs <= 0L) return null
        val end = (startMs + tr.durationMs).coerceAtMost(endMs)
        if (atMs < startMs || atMs >= end) return null
        val span = (end - startMs).coerceAtLeast(1L).toFloat()
        return ((atMs - startMs) / span).coerceIn(0f, 1f)
    }

    private fun outProgress(tr: ClipTransition, startMs: Long, endMs: Long, atMs: Long): Float? {
        if (tr.type == GLTransitionType.NONE || tr.durationMs <= 0L) return null
        val start = (endMs - tr.durationMs).coerceAtLeast(startMs)
        if (atMs < start || atMs >= endMs) return null
        val span = (endMs - start).coerceAtLeast(1L).toFloat()
        return ((atMs - start) / span).coerceIn(0f, 1f)
    }

    // ---------------------------------------------------------------- layer construction

    private fun layerOf(
        project: RenderProject,
        clip: TimelineClip,
        track: TimelineTrack,
        timelineMs: Long,
        sourceMs: Long,
        order: Int,
        bypassGradeForClipId: String?,
        transition: TransitionDraw?
    ): LayerDraw? {
        if (clip.isNullController) return null
        var transform = transformAt(clip, timelineMs, project.clips)
        val local = localMs(clip, timelineMs)

        // Apply stabilization corrective delta & auto-zoom border crop if analyzed
        clip.stabilization?.takeIf { it.enabled && it.samples.isNotEmpty() }?.let { stab ->
            val sample = stab.samples.minByOrNull { kotlin.math.abs(it.timeOffsetMs - local) }
            if (sample != null) {
                transform = transform.copy(
                    offsetX = (transform.offsetX + sample.dx).coerceIn(-2f, 2f),
                    offsetY = (transform.offsetY + sample.dy).coerceIn(-2f, 2f),
                    rotationDeg = transform.rotationDeg + sample.rotDeg,
                    scale = (transform.scale * stab.computedZoom).coerceIn(MIN_SCALE, MAX_SCALE)
                )
            }
        }

        // Apply motion tracker offset if any parent clip attached this clip id
        for (parent in project.clips) {
            val tracker = parent.motionTracker ?: continue
            if (tracker.enabled && clip.id in tracker.attachedClipIds && timelineMs in parent.startTimeMs..parent.endTimeMs) {
                val parentLocal = (timelineMs - parent.startTimeMs).coerceIn(0L, parent.durationMs)
                val delta = com.example.engine.CompositingMathEngine.evaluateTrackerDelta(tracker, parentLocal)
                if (delta != null) {
                    transform = transform.copy(
                        offsetX = (transform.offsetX + delta.x).coerceIn(-2f, 2f),
                        offsetY = (transform.offsetY + delta.y).coerceIn(-2f, 2f),
                        scale = (transform.scale * delta.scale).coerceIn(MIN_SCALE, MAX_SCALE),
                        rotationDeg = transform.rotationDeg + delta.rotationDeg
                    )
                }
                break
            }
        }

        // Apply 3D virtual camera Z-depth parallax projection
        if (project.virtualCamera3D.enabled) {
            val proj = com.example.engine.CompositingMathEngine.project3DParallax(transform, project.virtualCamera3D)
            if (!proj.visible) return null
            transform = transform.copy(
                offsetX = proj.offsetX,
                offsetY = proj.offsetY,
                scale = proj.scale,
                rotationDeg = proj.rotDeg
            )
        }

        // Apply active-speaker 9:16 Reels auto-reframe pan/zoom if present
        val activeReframe = clip.reframePlan ?: project.reframePlan
        if (activeReframe != null && activeReframe.keyframes.isNotEmpty() && clip.type == com.example.model.MediaType.VIDEO) {
            val kf = com.example.engine.ActiveSpeakerReframeEngine.evaluateReframeAt(activeReframe, local)
            val srcAspect = clip.sourceWidth.coerceAtLeast(1).toFloat() / clip.sourceHeight.coerceAtLeast(1).toFloat()
            val tgtAspect = activeReframe.targetWidth.coerceAtLeast(1).toFloat() / activeReframe.targetHeight.coerceAtLeast(1).toFloat()
            val coverScale = if (srcAspect > tgtAspect) (srcAspect / tgtAspect).coerceIn(1f, 3.5f) else 1f
            val panShiftX = ((0.5f - kf.centerX) * coverScale * 2f).coerceIn(-2f, 2f)
            val panShiftY = ((0.5f - kf.centerY) * 0.45f).coerceIn(-1f, 1f)
            transform = transform.copy(
                offsetX = (transform.offsetX + panShiftX).coerceIn(-2f, 2f),
                offsetY = (transform.offsetY + panShiftY).coerceIn(-2f, 2f),
                scale = (transform.scale * coverScale * kf.zoom.coerceIn(1f, 1.6f)).coerceIn(MIN_SCALE, MAX_SCALE)
            )
        }

        if (transform.opacity <= MIN_OPACITY) return null
        val effBlend = if (clip.blendMode != com.example.model.BlendMode.NORMAL) clip.blendMode else track.blendMode
        val effMatte = if (clip.matteMode != com.example.model.MatteMode.ALPHA) clip.matteMode else track.matteMode
        return LayerDraw(
            clipId = clip.id,
            trackId = track.id,
            media = SourceRef(
                assetId = clip.assetId,
                uri = clip.uriString,
                mediaType = clip.type,
                sourceWidth = clip.sourceWidth.coerceAtLeast(1),
                sourceHeight = clip.sourceHeight.coerceAtLeast(1),
                sourceDurationMs = clip.sourceDurationMs,
                trimStartMs = clip.trimStartMs,
                speed = clip.speed
            ),
            sourceTimeMs = sourceMs,
            localMs = local,
            order = order,
            transform = transform,
            opacity = transform.opacity.coerceIn(0f, 1f),
            grade = gradeAt(clip, bypassGradeForClipId),
            fx = fxAt(clip, timelineMs, project.clips),
            chromaKeyHex = clip.chromaKeyColorHex,
            masks = masksAt(clip, timelineMs),
            transition = transition,
            overlay = if (isOverlay(clip)) OverlayDraw(clip, clip.shapeSpec) else null,
            blendMode = effBlend,
            matteMode = effMatte,
            isAdjustmentLayer = track.isAdjustmentLayer,
            linkedMatteTrackId = track.linkedMatteTrackId,
            cornerPin = clip.cornerPin,
            meshWarp = clip.meshWarp,
            roto = clip.roto,
            frameInterpolation = clip.frameInterpolation
        )
    }
}
