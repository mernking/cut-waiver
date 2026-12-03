package com.example.engine

import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import java.util.UUID
import kotlin.math.abs

object TimelineEngine {

    /**
     * Culls offscreen clips outside [windowStartMs, windowEndMs] while preserving pinned (selected/dragging) clips.
     */
    fun filterVisibleTrackClips(
        trackClips: List<TimelineClip>,
        windowStartMs: Long,
        windowEndMs: Long,
        pinnedClipIds: Set<String> = emptySet()
    ): List<TimelineClip> {
        if (trackClips.size <= 12) return trackClips
        return trackClips.filter { clip ->
            clip.id in pinnedClipIds ||
                (clip.endTimeMs >= windowStartMs && clip.startTimeMs <= windowEndMs)
        }
    }

    /**
     * Groups and sorts clips by trackId once per frame/pass so 1,000+ clip lookups run in O(clips) total.
     */
    fun indexClipsByTrackSorted(clips: List<TimelineClip>): Map<String, List<TimelineClip>> {
        if (clips.isEmpty()) return emptyMap()
        val map = HashMap<String, MutableList<TimelineClip>>(8)
        for (clip in clips) {
            map.getOrPut(clip.trackId) { ArrayList() }.add(clip)
        }
        for (list in map.values) {
            if (list.size > 1) list.sortBy { it.startTimeMs }
        }
        return map
    }

    /**
     * Finds the nearest non-overlapping startTimeMs on candidate.trackId at or after candidate.startTimeMs.
     */
    fun placeClipNonOverlapping(
        existingClips: List<TimelineClip>,
        candidate: TimelineClip
    ): TimelineClip {
        val trackClips = existingClips
            .filter { it.trackId == candidate.trackId && it.id != candidate.id }
            .sortedBy { it.startTimeMs }

        var proposedStart = candidate.startTimeMs.coerceAtLeast(0L)
        for (other in trackClips) {
            val proposedEnd = proposedStart + candidate.durationMs
            val overlaps = proposedStart < other.endTimeMs && proposedEnd > other.startTimeMs
            if (overlaps) {
                proposedStart = other.endTimeMs
            }
        }
        return candidate.copy(startTimeMs = proposedStart)
    }

    /**
     * Magnetic Timeline Snapping against playhead and all other clips' start/end boundaries.
     * Returns Pair(snappedStartMs, snapGuideTimeMs?).
     */
    fun snapStartTime(
        clips: List<TimelineClip>,
        movingClipId: String,
        desiredStartMs: Long,
        clipDurationMs: Long,
        playheadMs: Long,
        snapEnabled: Boolean,
        thresholdMs: Long = 160L
    ): Pair<Long, Long?> {
        val safeDesired = desiredStartMs.coerceAtLeast(0L)
        if (!snapEnabled) return safeDesired to null

        val snapTargets = buildList {
            add(0L)
            add(playheadMs)
            clips.forEach { c ->
                if (c.id != movingClipId) {
                    add(c.startTimeMs)
                    add(c.endTimeMs)
                }
            }
        }.distinct()

        var bestStart = safeDesired
        var bestDist = thresholdMs + 1L
        var bestGuide: Long? = null

        val desiredEnd = safeDesired + clipDurationMs
        for (target in snapTargets) {
            val distStart = abs(safeDesired - target)
            if (distStart <= thresholdMs && distStart < bestDist) {
                bestDist = distStart
                bestStart = target.coerceAtLeast(0L)
                bestGuide = target
            }
            val distEnd = abs(desiredEnd - target)
            if (distEnd <= thresholdMs && distEnd < bestDist) {
                val candidateStart = target - clipDurationMs
                if (candidateStart >= 0L) {
                    bestDist = distEnd
                    bestStart = candidateStart
                    bestGuide = target
                }
            }
        }
        return bestStart to bestGuide
    }

    /**
     * Moves a clip while strictly enforcing non-overlapping intervals on targetTrackId.
     */
    fun moveClipNonOverlapping(
        clips: List<TimelineClip>,
        clipId: String,
        desiredStartMs: Long,
        targetTrackId: String
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        val others = clips
            .filter { it.trackId == targetTrackId && it.id != clipId }
            .sortedBy { it.startTimeMs }

        val duration = target.durationMs
        var clampedStart = desiredStartMs.coerceAtLeast(0L)

        for (other in others) {
            val proposedEnd = clampedStart + duration
            if (clampedStart < other.endTimeMs && proposedEnd > other.startTimeMs) {
                val snapBefore = (other.startTimeMs - duration).coerceAtLeast(0L)
                val snapAfter = other.endTimeMs
                val beforeClear = others.none { o ->
                    o.id != other.id && snapBefore < o.endTimeMs && (snapBefore + duration) > o.startTimeMs
                } && (snapBefore + duration <= other.startTimeMs)

                clampedStart = if (beforeClear && abs(snapBefore - desiredStartMs) < abs(snapAfter - desiredStartMs)) {
                    snapBefore
                } else {
                    snapAfter
                }
            }
        }

        for (other in others) {
            if (clampedStart < other.endTimeMs && (clampedStart + duration) > other.startTimeMs) {
                clampedStart = other.endTimeMs
            }
        }

        return clips.map { c ->
            if (c.id == clipId) c.copy(startTimeMs = clampedStart, trackId = targetTrackId) else c
        }
    }

    /**
     * Moves a clip and all clips sharing its linkedGroupId together while preventing overlaps.
     */
    fun moveClipGroupNonOverlapping(
        clips: List<TimelineClip>,
        clipId: String,
        desiredStartMs: Long,
        targetTrackId: String
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        val groupId = target.linkedGroupId
        var updated = moveClipNonOverlapping(clips, clipId, desiredStartMs, targetTrackId)
        if (groupId == null) return updated

        val movedTarget = updated.firstOrNull { it.id == clipId } ?: return updated
        val actualDelta = movedTarget.startTimeMs - target.startTimeMs
        if (actualDelta == 0L) return updated

        val siblings = updated.filter { it.linkedGroupId == groupId && it.id != clipId }
        for (sib in siblings) {
            val origSib = clips.firstOrNull { it.id == sib.id } ?: sib
            updated = moveClipNonOverlapping(
                clips = updated,
                clipId = sib.id,
                desiredStartMs = (origSib.startTimeMs + actualDelta).coerceAtLeast(0L),
                targetTrackId = sib.trackId
            )
        }
        return updated
    }

    /**
     * Moves a clip horizontally and vertically across tracks.
     * - Automatically creates a new track matching `clip.trackCategory()` when dragged above/outside
     *   or onto an incompatible/overlapping track slot.
     * - Prunes emptied tracks (except freshly pinned user-created empty tracks).
     */
    fun moveClipWithAutoTrack(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        clipId: String,
        desiredStartMs: Long,
        targetTrackSlotIndex: Int
    ): Pair<List<TimelineTrack>, List<TimelineClip>> {
        val target = clips.firstOrNull { it.id == clipId } ?: return tracks to clips
        val currentTrackIdx = tracks.indexOfFirst { it.id == target.trackId }
        val category = target.trackCategory()
        val safeDesiredStart = desiredStartMs.coerceAtLeast(0L)

        if (targetTrackSlotIndex == currentTrackIdx && targetTrackSlotIndex in tracks.indices) {
            val track = tracks[targetTrackSlotIndex]
            if (track.isLocked) return tracks to clips
            val movedClips = moveClipGroupNonOverlapping(clips, clipId, safeDesiredStart, track.id)
            return pruneEmptyTracks(tracks, movedClips) to movedClips
        }

        if (targetTrackSlotIndex < 0 || targetTrackSlotIndex >= tracks.size) {
            val newTrack = createTrackForCategory(tracks, category)
            val updatedTracks = if (targetTrackSlotIndex < 0 && category != TrackCategory.AUDIO) {
                listOf(newTrack) + tracks
            } else if (category == TrackCategory.AUDIO) {
                tracks + newTrack
            } else {
                val firstAudioIdx = tracks.indexOfFirst { it.isAudio }
                if (firstAudioIdx >= 0) {
                    tracks.toMutableList().apply { add(firstAudioIdx, newTrack) }
                } else {
                    tracks + newTrack
                }
            }
            val movedClips = moveClipDirectlyWithLinkedDelta(clips, clipId, safeDesiredStart, newTrack.id)
            return pruneEmptyTracks(updatedTracks, movedClips) to movedClips
        }

        val destTrack = tracks[targetTrackSlotIndex]
        if (destTrack.isLocked) return tracks to clips

        val hasOverlapOnDest = clips.any { other ->
            other.trackId == destTrack.id &&
                other.id != clipId &&
                safeDesiredStart < other.endTimeMs &&
                (safeDesiredStart + target.durationMs) > other.startTimeMs
        }

        val categoryMismatch = destTrack.category != category

        return if (hasOverlapOnDest || categoryMismatch) {
            val newTrack = createTrackForCategory(tracks, category)
            val insertIdx = if (category == TrackCategory.AUDIO) {
                (targetTrackSlotIndex + 1).coerceIn(0, tracks.size)
            } else {
                targetTrackSlotIndex.coerceIn(0, tracks.size)
            }
            val updatedTracks = tracks.toMutableList().apply { add(insertIdx, newTrack) }
            val movedClips = moveClipDirectlyWithLinkedDelta(clips, clipId, safeDesiredStart, newTrack.id)
            pruneEmptyTracks(updatedTracks, movedClips) to movedClips
        } else {
            val movedClips = moveClipGroupNonOverlapping(clips, clipId, safeDesiredStart, destTrack.id)
            pruneEmptyTracks(tracks, movedClips) to movedClips
        }
    }

    private fun moveClipDirectlyWithLinkedDelta(
        clips: List<TimelineClip>,
        clipId: String,
        newStartMs: Long,
        newTrackId: String
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        val delta = newStartMs - target.startTimeMs
        val groupId = target.linkedGroupId
        var updated = clips.map { c ->
            if (c.id == clipId) c.copy(startTimeMs = newStartMs, trackId = newTrackId) else c
        }
        if (groupId != null && delta != 0L) {
            val siblings = updated.filter { it.linkedGroupId == groupId && it.id != clipId }
            for (sib in siblings) {
                updated = moveClipNonOverlapping(
                    clips = updated,
                    clipId = sib.id,
                    desiredStartMs = (sib.startTimeMs + delta).coerceAtLeast(0L),
                    targetTrackId = sib.trackId
                )
            }
        }
        return updated
    }

    fun createTrackForCategory(
        existingTracks: List<TimelineTrack>,
        category: TrackCategory,
        keepWhileEmpty: Boolean = false
    ): TimelineTrack {
        val usedIds = existingTracks.map { it.id }.toSet()
        var idx = 1
        while ("${category.prefix}$idx" in usedIds) {
            idx++
        }
        val label = "${category.prefix}$idx"
        return TimelineTrack(
            id = label,
            label = label,
            category = category,
            isAudio = category == TrackCategory.AUDIO,
            keepWhileEmpty = keepWhileEmpty
        )
    }

    /**
     * Immediately removes any empty track (except freshly user-added tracks waiting for their first clip).
     * Once a clip lands on a track, `keepWhileEmpty` clears so emptying it later removes it ASAP.
     */
    fun pruneEmptyTracks(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>
    ): List<TimelineTrack> {
        if (clips.isEmpty()) {
            val keptCustom = tracks.filter { it.keepWhileEmpty }
            if (keptCustom.isNotEmpty()) return keptCustom
            val baseV1 = tracks.firstOrNull { it.id == "V1" }
                ?: tracks.firstOrNull { !it.isAudio }
                ?: TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false)
            return listOf(baseV1)
        }
        val occupiedTrackIds = clips.map { it.trackId }.toSet()
        return tracks
            .filter { it.id in occupiedTrackIds || it.keepWhileEmpty }
            .map { track ->
                if (track.id in occupiedTrackIds && track.keepWhileEmpty) {
                    track.copy(keepWhileEmpty = false)
                } else {
                    track
                }
            }
    }

    fun trimClipNonOverlapping(
        clips: List<TimelineClip>,
        clipId: String,
        deltaStartMs: Long,
        deltaEndMs: Long
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        val others = clips
            .filter { it.trackId == target.trackId && it.id != clipId }
            .sortedBy { it.startTimeMs }

        val prevClipEnd = others.lastOrNull { it.endTimeMs <= target.startTimeMs }?.endTimeMs ?: 0L
        val nextClipStart = others.firstOrNull { it.startTimeMs >= target.endTimeMs }?.startTimeMs ?: Long.MAX_VALUE
        val minDuration = 400L

        return clips.map { clip ->
            if (clip.id != clipId) clip
            else {
                val isStaticExtendable = clip.type == MediaType.IMAGE ||
                    clip.type == MediaType.TEXT ||
                    clip.type == MediaType.CAPTION ||
                    clip.type == MediaType.SHAPE
                val safeSpeed = clip.speed.coerceAtLeast(0.25f)
                val maxEnd = if (isStaticExtendable) {
                    nextClipStart
                } else {
                    minOf(
                        nextClipStart,
                        clip.startTimeMs + ((clip.sourceDurationMs - clip.trimStartMs) / safeSpeed).toLong()
                    )
                }
                val minStartBySource = if (isStaticExtendable) {
                    prevClipEnd
                } else {
                    maxOf(prevClipEnd, clip.startTimeMs - (clip.trimStartMs / safeSpeed).toLong())
                }
                val newStart = (clip.startTimeMs + deltaStartMs)
                    .coerceIn(minStartBySource, (clip.endTimeMs - minDuration).coerceAtLeast(minStartBySource))
                val actualStartDelta = newStart - clip.startTimeMs
                val newTrimStart = if (isStaticExtendable) {
                    0L
                } else {
                    (clip.trimStartMs + (actualStartDelta * safeSpeed).toLong()).coerceAtLeast(0L)
                }
                val proposedEnd = (clip.endTimeMs + deltaEndMs)
                    .coerceIn(newStart + minDuration, maxEnd.coerceAtLeast(newStart + minDuration))
                val newDuration = (proposedEnd - newStart).coerceAtLeast(minDuration)
                val newSourceDuration = if (isStaticExtendable) {
                    maxOf(clip.sourceDurationMs, newDuration)
                } else {
                    clip.sourceDurationMs
                }
                val trimmed = actualStartDelta != 0L || newDuration != clip.durationMs
                clip.copy(
                    startTimeMs = newStart,
                    trimStartMs = newTrimStart,
                    durationMs = newDuration,
                    sourceDurationMs = newSourceDuration,
                    thumbnailPaths = if (trimmed) emptyList() else clip.thumbnailPaths
                )
            }
        }
    }

    /**
     * Maps timeline playheadMs to exact source media timestamp inside [clip.trimStartMs .. clip.sourceDurationMs],
     * strictly respecting cut/trim boundaries without repeating trimmed-away frames.
     */
    fun computeSourceFrameMs(clip: TimelineClip, playheadMs: Long): Long {
        val clipLocalMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val spanMaxSourceMs = (clip.trimStartMs + (clip.durationMs * clip.speed.coerceAtLeast(0.25f)).toLong())
            .coerceAtMost(clip.sourceDurationMs.coerceAtLeast(1L))
        return ((clipLocalMs * clip.speed.coerceAtLeast(0.25f)).toLong() + clip.trimStartMs)
            .coerceIn(clip.trimStartMs, spanMaxSourceMs.coerceAtLeast(clip.trimStartMs))
    }

    fun rippleDelete(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        clipId: String
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        val targetTrack = tracks.firstOrNull { it.id == target.trackId }
        if (targetTrack?.isLocked == true) return clips

        val groupId = target.linkedGroupId
        val removed = if (groupId != null) {
            clips.filter { c ->
                c.linkedGroupId == groupId && tracks.firstOrNull { it.id == c.trackId }?.isLocked != true
            }
        } else {
            listOf(target)
        }
        val removedIds = removed.map { it.id }.toSet()

        var updated = clips.filterNot { it.id in removedIds }
        for (del in removed) {
            val shiftMs = del.durationMs
            updated = updated.map { clip ->
                if (clip.trackId == del.trackId && clip.startTimeMs >= del.endTimeMs) {
                    clip.copy(startTimeMs = (clip.startTimeMs - shiftMs).coerceAtLeast(0L))
                } else {
                    clip
                }
            }
        }
        return updated
    }

    fun splitClipAt(
        clips: List<TimelineClip>,
        clipId: String,
        playheadMs: Long
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        if (playheadMs <= target.startTimeMs + 150L || playheadMs >= target.endTimeMs - 150L) {
            return clips
        }

        val groupId = target.linkedGroupId
        val newRightGroupId = if (groupId != null) UUID.randomUUID().toString() else null

        val idsToSplit = if (groupId != null) {
            clips.filter { c ->
                c.linkedGroupId == groupId &&
                    playheadMs > c.startTimeMs + 150L &&
                    playheadMs < c.endTimeMs - 150L
            }.map { it.id }.toSet()
        } else {
            setOf(clipId)
        }

        return clips.flatMap { c ->
            if (c.id !in idsToSplit) {
                listOf(c)
            } else {
                val firstDuration = playheadMs - c.startTimeMs
                val secondDuration = c.durationMs - firstDuration

                val leftKeyframes = c.keyframes.filter { it.timeOffsetMs < firstDuration }
                val rightKeyframes = c.keyframes
                    .filter { it.timeOffsetMs >= firstDuration }
                    .map { it.copy(timeOffsetMs = (it.timeOffsetMs - firstDuration).coerceAtLeast(0L)) }

                val leftEffects = c.effects.mapNotNull { eff ->
                    if (eff.rangeStartMs >= firstDuration) null
                    else eff.copy(
                        rangeEndMs = eff.rangeEndMs.coerceAtMost(firstDuration),
                        keyframes = eff.keyframes.filter { it.timeOffsetMs < firstDuration }
                    )
                }
                val rightEffects = c.effects.mapNotNull { eff ->
                    if (eff.rangeEndMs <= firstDuration) null
                    else eff.copy(
                        id = UUID.randomUUID().toString(),
                        rangeStartMs = (eff.rangeStartMs - firstDuration).coerceAtLeast(0L),
                        rangeEndMs = (eff.rangeEndMs - firstDuration).coerceIn(0L, secondDuration),
                        keyframes = eff.keyframes
                            .filter { it.timeOffsetMs >= firstDuration }
                            .map { it.copy(timeOffsetMs = (it.timeOffsetMs - firstDuration).coerceAtLeast(0L)) }
                    )
                }

                val leftHalf = c.copy(
                    durationMs = firstDuration,
                    fadeInMs = c.fadeInMs.coerceAtMost(firstDuration / 2L),
                    fadeOutMs = 0L,
                    keyframes = leftKeyframes,
                    effects = leftEffects,
                    transitionOut = null,
                    thumbnailPaths = emptyList()
                )
                val rightHalf = c.copy(
                    id = UUID.randomUUID().toString(),
                    startTimeMs = playheadMs,
                    trimStartMs = c.trimStartMs + (firstDuration * c.speed).toLong(),
                    durationMs = secondDuration,
                    fadeInMs = 0L,
                    fadeOutMs = c.fadeOutMs.coerceAtMost(secondDuration / 2L),
                    linkedGroupId = newRightGroupId,
                    keyframes = rightKeyframes,
                    effects = rightEffects,
                    transitionIn = null,
                    transitionOut = c.transitionOut,
                    thumbnailPaths = emptyList()
                )
                listOf(leftHalf, rightHalf)
            }
        }
    }
}
