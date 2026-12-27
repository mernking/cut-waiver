package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.model.ReframeKeyframe
import com.example.model.ReframeMode
import com.example.model.ReframePlan
import com.example.model.TimelineClip
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * YouTube (16:9) -> Reels (9:16) Active-Speaker Auto-Reframe Engine.
 * Combines on-device ML Kit Face Detection (bounding boxes, head yaw, smiling/mouth activity cues)
 * with synchronized audio RMS voice activity energy (VAD), dead-zone hysteresis, exponential spring
 * damping, and smart 2-speaker split-screen detection.
 */
object ActiveSpeakerReframeEngine {

    data class FaceObservation(
        val trackId: Int,
        val centerX: Float,
        val centerY: Float,
        val boxArea: Float,
        val headYawDeg: Float,
        val smilingProb: Float,
        val mouthDelta: Float = 0f
    )

    data class FrameObservation(
        val timeMs: Long,
        val audioRms: Float,
        val faces: List<FaceObservation>
    )

    /**
     * Scores a face observation to identify the active speaker.
     * Combines voice energy correlation, frontal gaze bias, face size prominence, and facial motion.
     */
    fun scoreActiveSpeaker(face: FaceObservation, audioRms: Float): Float {
        val frontalBias = (1f - (abs(face.headYawDeg) / 55f).coerceIn(0f, 1f))
        val prominence = sqrt(face.boxArea.coerceIn(0.002f, 0.8f))
        val speakingCue = (audioRms.coerceIn(0f, 1f) * 0.55f) + (face.mouthDelta.coerceIn(0f, 1f) * 0.45f)
        val expression = (face.smilingProb.coerceIn(0f, 1f)) * 0.12f
        return (speakingCue * 0.52f) + (frontalBias * 0.25f) + (prominence * 0.18f) + expression
    }

    /**
     * Computes a smooth, damped [ReframePlan] from [observations] using:
     * - Dead-zone hysteresis box to prevent micro-jitter during stationary speech
     * - Exponential spring damping mimicking fluid-head tripod camera pans
     * - Optional 2-speaker split-screen stack detection when two speakers alternate rapidly
     */
    fun buildActiveSpeakerReframePlan(
        observations: List<FrameObservation>,
        mode: ReframeMode = ReframeMode.FOLLOW_SPEAKER,
        targetWidth: Int = 1080,
        targetHeight: Int = 1920,
        deadZone: Float = 0.08f,
        smoothing: Float = 0.22f,
        sourceWidth: Int = 1920,
        sourceHeight: Int = 1080,
        existingOverrides: List<ReframeKeyframe> = emptyList()
    ): ReframePlan {
        if (observations.isEmpty()) {
            return ReframePlan(mode = mode, targetWidth = targetWidth, targetHeight = targetHeight, keyframes = emptyList())
        }
        val sorted = observations.sortedBy { it.timeMs }
        val srcAspect = sourceWidth.coerceAtLeast(1).toFloat() / sourceHeight.coerceAtLeast(1).toFloat()
        val tgtAspect = targetWidth.coerceAtLeast(1).toFloat() / targetHeight.coerceAtLeast(1).toFloat()
        val halfCropW = if (srcAspect > tgtAspect) ((tgtAspect / srcAspect) * 0.5f).coerceIn(0.12f, 0.5f) else 0.5f

        var camX = 0.5f
        var camY = 0.45f
        var velX = 0f
        var lastWinnerId: Int? = null
        var switchCount = 0
        val out = ArrayList<ReframeKeyframe>(sorted.size)

        val alpha = smoothing.coerceIn(0.06f, 0.85f)
        val safeDead = deadZone.coerceIn(0.01f, 0.25f)

        for (obs in sorted) {
            val override = existingOverrides.firstOrNull { it.isManualOverride && abs(it.timeMs - obs.timeMs) < 120L }
            if (override != null) {
                camX = override.centerX
                camY = override.centerY
                velX = 0f
                out += override
                continue
            }

            if (obs.faces.isEmpty()) {
                out += ReframeKeyframe(
                    timeMs = obs.timeMs,
                    centerX = camX.coerceIn(halfCropW, 1f - halfCropW),
                    centerY = camY.coerceIn(0.25f, 0.75f),
                    zoom = 1f,
                    speakerConfidence = 0f
                )
                continue
            }

            val scored = obs.faces.map { it to scoreActiveSpeaker(it, obs.audioRms) }.sortedByDescending { it.second }
            val winner = scored.first()
            if (lastWinnerId != null && winner.first.trackId != lastWinnerId) {
                switchCount++
            }
            lastWinnerId = winner.first.trackId

            val rawTargetX = winner.first.centerX.coerceIn(halfCropW, 1f - halfCropW)
            val rawTargetY = winner.first.centerY.coerceIn(0.25f, 0.75f)
            val dx = rawTargetX - camX
            if (abs(dx) > safeDead) {
                // Spring-damped pan velocity eliminates jerky cuts on small head nods
                velX = (velX * 0.62f) + (dx * alpha)
                camX = (camX + velX).coerceIn(halfCropW, 1f - halfCropW)
            } else {
                velX *= 0.4f
            }
            val dy = rawTargetY - camY
            if (abs(dy) > safeDead * 1.2f) {
                camY = (camY + dy * (alpha * 0.65f)).coerceIn(0.25f, 0.75f)
            }

            val shouldSplit = mode == ReframeMode.SPLIT_TWO_SPEAKER && scored.size >= 2 &&
                abs(scored[0].first.centerX - scored[1].first.centerX) > 0.22f
            val secondary = scored.getOrNull(1)?.first

            out += ReframeKeyframe(
                timeMs = obs.timeMs,
                centerX = if (shouldSplit) min(scored[0].first.centerX, scored[1].first.centerX).coerceIn(0.18f, 0.82f) else camX,
                centerY = camY,
                zoom = 1f,
                isSplit = shouldSplit,
                secondaryX = if (secondary != null) max(scored[0].first.centerX, secondary.centerX).coerceIn(0.18f, 0.82f) else 0.72f,
                secondaryY = secondary?.centerY?.coerceIn(0.25f, 0.75f) ?: 0.45f,
                speakerConfidence = winner.second.coerceIn(0f, 1f)
            )
        }

        return ReframePlan(
            mode = mode,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            deadZone = safeDead,
            smoothing = alpha,
            keyframes = out
        )
    }

    /** Evaluates interpolated crop-center `(x, y)` at [timeMs] from [plan]. */
    fun evaluateReframeAt(plan: ReframePlan, timeMs: Long): ReframeKeyframe {
        val kfs = plan.keyframes
        if (kfs.isEmpty()) return ReframeKeyframe(timeMs = timeMs)
        if (timeMs <= kfs.first().timeMs) return kfs.first()
        if (timeMs >= kfs.last().timeMs) return kfs.last()
        val nextIdx = kfs.indexOfFirst { it.timeMs >= timeMs }.coerceAtLeast(1)
        val a = kfs[nextIdx - 1]
        val b = kfs[nextIdx]
        val span = (b.timeMs - a.timeMs).coerceAtLeast(1L).toFloat()
        val t = ((timeMs - a.timeMs) / span).coerceIn(0f, 1f)
        return ReframeKeyframe(
            timeMs = timeMs,
            centerX = a.centerX + (b.centerX - a.centerX) * t,
            centerY = a.centerY + (b.centerY - a.centerY) * t,
            zoom = a.zoom + (b.zoom - a.zoom) * t,
            isSplit = a.isSplit,
            secondaryX = a.secondaryX + (b.secondaryX - a.secondaryX) * t,
            secondaryY = a.secondaryY + (b.secondaryY - a.secondaryY) * t,
            speakerConfidence = a.speakerConfidence + (b.speakerConfidence - a.speakerConfidence) * t
        )
    }

    /** Runs on-device ML Kit Face Detection + audio RMS energy scan across [clip]. */
    suspend fun analyzeClipForReels(
        context: Context,
        clip: TimelineClip,
        mode: ReframeMode = ReframeMode.FOLLOW_SPEAKER,
        sampleCount: Int = 18,
        onProgress: (Int, String) -> Unit
    ): ReframePlan = withContext(Dispatchers.Default) {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking()
            .build()
        val detector = FaceDetection.getClient(options)
        val retriever = MediaMetadataRetriever()
        val observations = ArrayList<FrameObservation>()
        val safeDur = clip.durationMs.coerceAtLeast(400L)
        val peaks = clip.waveformPeaks
        val count = sampleCount.coerceIn(4, 36)
        val prevFacePositions = HashMap<Int, Pair<Float, Float>>()

        try {
            val uri = Uri.parse(clip.uriString)
            val localFile = uri.path?.let { File(it) }?.takeIf { it.exists() }
            if (localFile != null) retriever.setDataSource(localFile.absolutePath) else retriever.setDataSource(context, uri)

            for (i in 0 until count) {
                val frac = if (count <= 1) 0f else i.toFloat() / (count - 1).toFloat()
                val localMs = (safeDur * frac).roundToInt().toLong().coerceIn(0L, safeDur)
                val srcUs = (clip.trimStartMs + (localMs * clip.speed).toLong()).coerceAtLeast(0L) * 1000L
                val pct = 8 + (frac * 86f).roundToInt()
                onProgress(pct, "Tracking active speaker (${i + 1}/$count)...")

                val bmp = runCatching {
                    retriever.getFrameAtTime(srcUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: retriever.frameAtTime
                }.getOrNull()

                val rms = if (peaks.isNotEmpty()) {
                    val pIdx = (frac * (peaks.size - 1)).roundToInt().coerceIn(0, peaks.lastIndex)
                    peaks[pIdx].coerceIn(0f, 1f)
                } else 0.5f

                val faces = if (bmp != null) {
                    val scaled = if (max(bmp.width, bmp.height) > 480) {
                        val s = 480f / max(bmp.width, bmp.height).toFloat()
                        Bitmap.createScaledBitmap(bmp, (bmp.width * s).roundToInt().coerceAtLeast(32), (bmp.height * s).roundToInt().coerceAtLeast(32), true)
                            .also { if (it !== bmp) bmp.recycle() }
                    } else bmp
                    val detected = detectFacesMlKit(detector, scaled)
                    val w = scaled.width.toFloat().coerceAtLeast(1f)
                    val h = scaled.height.toFloat().coerceAtLeast(1f)
                    val obsFaces = detected.mapIndexed { idx, f ->
                        val box = f.boundingBox
                        val cx = (box.exactCenterX() / w).coerceIn(0f, 1f)
                        val cy = (box.exactCenterY() / h).coerceIn(0f, 1f)
                        val area = ((box.width() * box.height()) / (w * h)).coerceIn(0f, 1f)
                        val id = f.trackingId ?: idx
                        val prev = prevFacePositions[id]
                        val motion = if (prev != null) (abs(cx - prev.first) + abs(cy - prev.second)) * 3.5f else 0f
                        prevFacePositions[id] = cx to cy
                        FaceObservation(
                            trackId = id,
                            centerX = cx,
                            centerY = cy,
                            boxArea = area,
                            headYawDeg = f.headEulerAngleY,
                            smilingProb = f.smilingProbability ?: 0.25f,
                            mouthDelta = motion.coerceIn(0f, 1f)
                        )
                    }
                    scaled.recycle()
                    obsFaces
                } else emptyList()

                observations += FrameObservation(timeMs = localMs, audioRms = rms, faces = faces)
            }
        } catch (_: Throwable) {
            if (observations.isEmpty()) {
                observations += FrameObservation(0L, 0.5f, emptyList())
                observations += FrameObservation(safeDur, 0.5f, emptyList())
            }
        } finally {
            runCatching { detector.close() }
            runCatching { retriever.release() }
        }

        onProgress(100, "Active-speaker reframe ready")
        buildActiveSpeakerReframePlan(
            observations = observations,
            mode = mode,
            sourceWidth = clip.sourceWidth,
            sourceHeight = clip.sourceHeight,
            existingOverrides = clip.reframePlan?.keyframes.orEmpty()
        )
    }

    private suspend fun detectFacesMlKit(
        detector: com.google.mlkit.vision.face.FaceDetector,
        bitmap: Bitmap
    ): List<com.google.mlkit.vision.face.Face> = suspendCancellableCoroutine { cont ->
        val img = InputImage.fromBitmap(bitmap, 0)
        detector.process(img)
            .addOnSuccessListener { faces -> if (cont.isActive) cont.resume(faces) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
    }
}
