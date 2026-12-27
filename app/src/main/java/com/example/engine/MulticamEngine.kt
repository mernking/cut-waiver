package com.example.engine

import com.example.model.GradenProject
import com.example.model.MulticamAngle
import com.example.model.MulticamGroup
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * DaVinci Resolve Sync Bin / Premiere Pro Multicam–style podcast editing engine.
 * Supports audio waveform cross-correlation syncing, live angle punch cutting,
 * Audio-Follows-Video vs. Locked Master Mic routing, and post-cut angle reassignment.
 */
object MulticamEngine {

    data class SyncEstimate(val offsetMs: Long, val confidence: Float)

    /**
     * Computes the time offset (in ms) that aligns [targetPeaks] onto [referencePeaks] using
     * normalized cross-correlation. Positive offset means [targetPeaks] started later than reference.
     */
    fun estimateWaveformOffsetMs(
        referencePeaks: FloatArray,
        targetPeaks: FloatArray,
        peakIntervalMs: Long = 20L,
        maxLagSamples: Int = 250
    ): SyncEstimate {
        if (referencePeaks.size < 4 || targetPeaks.size < 4) return SyncEstimate(0L, 0f)
        val refMean = referencePeaks.average().toFloat()
        val tgtMean = targetPeaks.average().toFloat()
        val refNorm = FloatArray(referencePeaks.size) { referencePeaks[it] - refMean }
        val tgtNorm = FloatArray(targetPeaks.size) { targetPeaks[it] - tgtMean }

        val refEnergy = refNorm.fold(0.0) { acc, v -> acc + v * v }
        val tgtEnergy = tgtNorm.fold(0.0) { acc, v -> acc + v * v }
        if (refEnergy < 1e-6 || tgtEnergy < 1e-6) return SyncEstimate(0L, 0f)

        val lagLimit = min(maxLagSamples, max(referencePeaks.size, targetPeaks.size) - 2)
        var bestLag = 0
        var bestCorr = -1.0

        for (lag in -lagLimit..lagLimit) {
            val startR = max(0, lag)
            val endR = min(refNorm.size, tgtNorm.size + lag)
            val overlap = endR - startR
            if (overlap < 4) continue
            var dot = 0.0
            var eR = 0.0
            var eT = 0.0
            for (rIdx in startR until endR) {
                val rv = refNorm[rIdx].toDouble()
                val tv = tgtNorm[rIdx - lag].toDouble()
                dot += rv * tv
                eR += rv * rv
                eT += tv * tv
            }
            val denom = sqrt(eR * eT)
            if (denom > 1e-6) {
                val corr = dot / denom
                if (corr > bestCorr) {
                    bestCorr = corr
                    bestLag = lag
                }
            }
        }
        return SyncEstimate(
            offsetMs = bestLag.toLong() * peakIntervalMs.coerceAtLeast(1L),
            confidence = bestCorr.toFloat().coerceIn(0f, 1f)
        )
    }

    /** Aligns all camera angles inside [group] against angle 0 (or master mic peaks when provided). */
    fun syncAnglesByWaveform(
        group: MulticamGroup,
        peaksByAssetId: Map<String, FloatArray>,
        peakIntervalMs: Long = 20L
    ): MulticamGroup {
        if (group.angles.size < 2) return group
        val masterPeaks = group.masterAudioAssetId?.let { peaksByAssetId[it] }
            ?: peaksByAssetId[group.angles.first().assetId]
            ?: return group
        val synced = group.angles.mapIndexed { idx, angle ->
            if (idx == 0 && group.masterAudioAssetId == null) {
                angle.copy(offsetMs = 0L, confidence = 1f)
            } else {
                val tgtPeaks = peaksByAssetId[angle.assetId]
                if (tgtPeaks == null || tgtPeaks.isEmpty()) {
                    angle
                } else {
                    val est = estimateWaveformOffsetMs(masterPeaks, tgtPeaks, peakIntervalMs)
                    angle.copy(offsetMs = est.offsetMs, confidence = est.confidence)
                }
            }
        }
        return group.copy(angles = synced, updatedAtMs = System.currentTimeMillis())
    }

    /**
     * Live multicam punch-cut: splits the active multicam clip at [playheadMs] and switches the
     * outgoing segment to [newAngleIndex]. Preserves continuous master audio when `audioFollowsVideo` is false.
     */
    fun punchAngleCut(
        project: GradenProject,
        groupId: String,
        playheadMs: Long,
        newAngleIndex: Int
    ): GradenProject {
        val group = project.multicamGroups.firstOrNull { it.id == groupId } ?: return project
        val safeIdx = newAngleIndex.coerceIn(0, (group.angles.size - 1).coerceAtLeast(0))
        val targetAngle: MulticamAngle = group.angles.getOrNull(safeIdx) ?: return project
        val clip = project.clips.firstOrNull {
            it.multicamGroupId == groupId && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs
        } ?: return project

        // If near start of clip, swap directly instead of making a tiny sliver cut
        val splitPoint = playheadMs - clip.startTimeMs
        val updatedClips = if (splitPoint < 120L) {
            project.clips.map { c ->
                if (c.id == clip.id) applyAngleToClip(c, safeIdx, targetAngle, group.audioFollowsVideo) else c
            }
        } else {
            val left = clip.copy(durationMs = splitPoint)
            val rightSourceStart = (clip.trimStartMs + (splitPoint * clip.speed).toLong() + targetAngle.offsetMs).coerceAtLeast(0L)
            val right = applyAngleToClip(
                clip.copy(
                    id = UUID.randomUUID().toString(),
                    startTimeMs = playheadMs,
                    trimStartMs = rightSourceStart,
                    durationMs = (clip.durationMs - splitPoint).coerceAtLeast(33L)
                ),
                safeIdx,
                targetAngle,
                group.audioFollowsVideo
            )
            project.clips.flatMap { c -> if (c.id == clip.id) listOf(left, right) else listOf(c) }
        }
        return project.copy(clips = updatedClips, updatedAtMs = System.currentTimeMillis())
    }

    /** Post-cut angle reassignment without altering timeline duration or edit timing. */
    fun swapAngleForClip(
        project: GradenProject,
        clipId: String,
        newAngleIndex: Int
    ): GradenProject {
        val clip = project.clips.firstOrNull { it.id == clipId } ?: return project
        val groupId = clip.multicamGroupId ?: return project
        val group = project.multicamGroups.firstOrNull { it.id == groupId } ?: return project
        val safeIdx = newAngleIndex.coerceIn(0, (group.angles.size - 1).coerceAtLeast(0))
        val targetAngle = group.angles.getOrNull(safeIdx) ?: return project
        val updated = project.clips.map { c ->
            if (c.id == clipId) applyAngleToClip(c, safeIdx, targetAngle, group.audioFollowsVideo) else c
        }
        return project.copy(clips = updated, updatedAtMs = System.currentTimeMillis())
    }

    /** Toggles podcast audio routing between Locked Master Mic and Audio Follows Video. */
    fun toggleAudioFollowsVideo(project: GradenProject, groupId: String, follow: Boolean): GradenProject {
        val nextGroups = project.multicamGroups.map { g ->
            if (g.id == groupId) g.copy(audioFollowsVideo = follow, updatedAtMs = System.currentTimeMillis()) else g
        }
        val nextClips = project.clips.map { c ->
            if (c.multicamGroupId == groupId) c.copy(muted = !follow) else c
        }
        return project.copy(
            multicamGroups = nextGroups,
            clips = nextClips,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    private fun applyAngleToClip(
        clip: com.example.model.TimelineClip,
        angleIndex: Int,
        angle: MulticamAngle,
        audioFollowsVideo: Boolean
    ): com.example.model.TimelineClip {
        return clip.copy(
            assetId = angle.assetId,
            name = "${angle.label}",
            uriString = angle.uriString,
            sourceWidth = angle.sourceWidth,
            sourceHeight = angle.sourceHeight,
            activeAngleIndex = angleIndex,
            muted = !audioFollowsVideo
        )
    }
}
