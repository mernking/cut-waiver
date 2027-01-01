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
            val updatedTracks = normalizeTrackOrder(tracks.toMutableList().apply { add(insertIdx, newTrack) })
            val movedClips = moveClipDirectlyWithLinkedDelta(clips, clipId, safeDesiredStart, newTrack.id)
            pruneEmptyTracks(updatedTracks, movedClips) to movedClips
        } else {
            val movedClips = moveClipGroupNonOverlapping(clips, clipId, safeDesiredStart, destTrack.id)
            pruneEmptyTracks(normalizeTrackOrder(tracks), movedClips) to movedClips
        }
    }

    /**
     * Places [candidate] strictly at `candidate.startTimeMs` (anchored at playhead).
     * Never pushes the clip forward to the end of a track — instead selects the first free track
     * of matching category at `[startTimeMs, endTimeMs)`, or spawns a new track cleanly.
     */
    fun placeAtTimeWithAutoTrack(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        candidate: TimelineClip,
        explicitTrackId: String? = null,
        preferLowestVisualForLink: Boolean = false
    ): Triple<List<TimelineTrack>, List<TimelineClip>, TimelineClip> {
        val desiredStart = candidate.startTimeMs.coerceAtLeast(0L)
        val desiredEnd = desiredStart + candidate.durationMs.coerceAtLeast(100L)
        val category = candidate.trackCategory()

        fun trackIsFree(track: TimelineTrack): Boolean {
            if (track.isLocked) return false
            return clips.none { other ->
                other.trackId == track.id && desiredStart < other.endTimeMs && desiredEnd > other.startTimeMs
            }
        }

        val matchingTracks = tracks.filter { it.category == category }
        val explicitTrack = explicitTrackId?.let { id -> tracks.firstOrNull { it.id == id } }

        val targetTrack: TimelineTrack
        val updatedTracks: List<TimelineTrack>

        if (explicitTrack != null && trackIsFree(explicitTrack)) {
            targetTrack = explicitTrack
            updatedTracks = normalizeTrackOrder(tracks)
        } else {
            val freeMatch = when {
                category == TrackCategory.AUDIO -> matchingTracks.firstOrNull(::trackIsFree)
                preferLowestVisualForLink -> matchingTracks.lastOrNull(::trackIsFree)
                else -> matchingTracks.firstOrNull(::trackIsFree)
            }
            if (freeMatch != null) {
                targetTrack = freeMatch
                updatedTracks = normalizeTrackOrder(tracks)
            } else {
                val created = createTrackForCategory(tracks, category)
                targetTrack = created
                val rawList = when (category) {
                    TrackCategory.AUDIO -> {
                        val firstAudio = tracks.indexOfFirst { it.isAudio }
                        if (preferLowestVisualForLink && firstAudio >= 0) {
                            tracks.toMutableList().apply { add(firstAudio, created) }
                        } else {
                            tracks + created
                        }
                    }
                    TrackCategory.VIDEO -> {
                        val firstAudio = tracks.indexOfFirst { it.isAudio }
                        if (firstAudio >= 0) tracks.toMutableList().apply { add(firstAudio, created) }
                        else tracks + created
                    }
                    TrackCategory.TEXT, TrackCategory.SHAPE, TrackCategory.OBJECT_3D, TrackCategory.CAMERA -> listOf(created) + tracks
                }
                updatedTracks = normalizeTrackOrder(rawList)
            }
        }

        val placed = candidate.copy(startTimeMs = desiredStart, trackId = targetTrack.id)
        return Triple(updatedTracks, clips + placed, placed)
    }

    /**
     * Enforces the timeline track ordering rule: all non-audio tracks stay strictly above all audio tracks.
     */
    fun normalizeTrackOrder(tracks: List<TimelineTrack>): List<TimelineTrack> {
        val visual = tracks.filter { !it.isAudio }
        val audio = tracks.filter { it.isAudio }
        return visual + audio
    }

    fun renameTrack(
        tracks: List<TimelineTrack>,
        trackId: String,
        newLabel: String
    ): List<TimelineTrack> {
        val clean = newLabel.trim().take(24)
        if (clean.isBlank()) return tracks
        return tracks.map { if (it.id == trackId) it.copy(label = clean) else it }
    }

    /**
     * Moves a track layer up (index - 1) or down (index + 1) within its domain while strictly
     * keeping all audio tracks at the bottom below all visual tracks.
     */
    fun moveTrackLayer(
        tracks: List<TimelineTrack>,
        trackId: String,
        moveUp: Boolean
    ): List<TimelineTrack> {
        val normalized = normalizeTrackOrder(tracks)
        val idx = normalized.indexOfFirst { it.id == trackId }
        if (idx < 0) return normalized
        val target = normalized[idx]
        val swapIdx = if (moveUp) idx - 1 else idx + 1
        if (swapIdx !in normalized.indices) return normalized
        val neighbor = normalized[swapIdx]
        // Never allow visual and audio tracks to cross the V/A boundary
        if (target.isAudio != neighbor.isAudio) return normalized
        return normalized.toMutableList().apply {
            set(idx, neighbor)
            set(swapIdx, target)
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
            if (keptCustom.isNotEmpty()) return normalizeTrackOrder(keptCustom)
            val baseV1 = tracks.firstOrNull { it.id == "V1" }
                ?: tracks.firstOrNull { !it.isAudio }
                ?: TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false)
            return listOf(baseV1)
        }
        val occupiedTrackIds = clips.map { it.trackId }.toSet()
        val pruned = tracks
            .filter { it.id in occupiedTrackIds || it.keepWhileEmpty }
            .map { track ->
                if (track.id in occupiedTrackIds && track.keepWhileEmpty) {
                    track.copy(keepWhileEmpty = false)
                } else {
                    track
                }
            }
        return normalizeTrackOrder(pruned)
    }

    /**
     * Snaps a clip's dragged trim edge (left when [deltaStartMs] != 0, right when [deltaEndMs] != 0)
     * to the playhead, timeline origin, or any other clip's start/end edge (including clips on other layers)
     * within [thresholdMs]. Returns `Triple(snappedDeltaStartMs, snappedDeltaEndMs, snapGuideMs)`.
     */
    fun snapTrimEdges(
        clips: List<TimelineClip>,
        clipId: String,
        deltaStartMs: Long,
        deltaEndMs: Long,
        playheadMs: Long,
        snapEnabled: Boolean,
        thresholdMs: Long = 180L
    ): Triple<Long, Long, Long?> {
        if (!snapEnabled) return Triple(deltaStartMs, deltaEndMs, null)
        val target = clips.firstOrNull { it.id == clipId } ?: return Triple(deltaStartMs, deltaEndMs, null)
        val candidates = ArrayList<Long>(clips.size * 2 + 2)
        candidates.add(0L)
        candidates.add(playheadMs)
        for (c in clips) {
            if (c.id == clipId) continue
            candidates.add(c.startTimeMs)
            candidates.add(c.endTimeMs)
        }
        val minDuration = 50L
        var bestStartDelta = deltaStartMs
        var bestEndDelta = deltaEndMs
        var guide: Long? = null

        if (deltaStartMs != 0L) {
            val proposedStart = (target.startTimeMs + deltaStartMs)
                .coerceAtLeast(0L)
                .coerceAtMost((target.endTimeMs - minDuration).coerceAtLeast(0L))
            val nearest = candidates.minByOrNull { abs(it - proposedStart) }
            if (nearest != null && abs(nearest - proposedStart) <= thresholdMs && nearest <= target.endTimeMs - minDuration && nearest >= 0L) {
                bestStartDelta = nearest - target.startTimeMs
                guide = nearest
            }
        } else if (deltaEndMs != 0L) {
            val proposedEnd = (target.endTimeMs + deltaEndMs)
                .coerceAtLeast(target.startTimeMs + minDuration)
            val nearest = candidates.minByOrNull { abs(it - proposedEnd) }
            if (nearest != null && abs(nearest - proposedEnd) <= thresholdMs && nearest >= target.startTimeMs + minDuration) {
                bestEndDelta = nearest - target.endTimeMs
                guide = nearest
            }
        }
        return Triple(bestStartDelta, bestEndDelta, guide)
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
        val minDuration = 50L

        return clips.map { clip ->
            if (clip.id != clipId) clip
            else {
                val isStaticExtendable = clip.type == MediaType.IMAGE ||
                    clip.type == MediaType.TEXT ||
                    clip.type == MediaType.CAPTION ||
                    clip.type == MediaType.SHAPE ||
                    clip.type == MediaType.OBJECT_3D ||
                    clip.type == MediaType.CAMERA_3D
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
                val oldDuration = clip.durationMs
                val updatedEffects = if (newDuration != oldDuration) {
                    clip.effects.map { eff ->
                        val stretchedEnd = if (eff.rangeEndMs >= oldDuration - 100L) newDuration else eff.rangeEndMs.coerceAtMost(newDuration)
                        val clampedStart = eff.rangeStartMs.coerceIn(0L, (stretchedEnd - 150L).coerceAtLeast(0L))
                        eff.copy(rangeStartMs = clampedStart, rangeEndMs = stretchedEnd.coerceAtLeast(clampedStart + 1L))
                    }
                } else clip.effects
                val updatedMasks = if (newDuration != oldDuration) {
                    clip.masks.map { m ->
                        val stretchedEnd = if (m.rangeEndMs >= oldDuration - 100L) newDuration else m.rangeEndMs.coerceAtMost(newDuration)
                        val clampedStart = m.rangeStartMs.coerceIn(0L, (stretchedEnd - 150L).coerceAtLeast(0L))
                        m.copy(rangeStartMs = clampedStart, rangeEndMs = stretchedEnd.coerceAtLeast(clampedStart + 1L))
                    }
                } else clip.masks
                clip.copy(
                    startTimeMs = newStart,
                    trimStartMs = newTrimStart,
                    durationMs = newDuration,
                    sourceDurationMs = newSourceDuration,
                    effects = updatedEffects,
                    masks = updatedMasks,
                    thumbnailPaths = if (trimmed && !isStaticExtendable) emptyList() else clip.thumbnailPaths
                )
            }
        }
    }

    /**
     * Maps timeline playheadMs to exact source media timestamp inside [clip.trimStartMs .. clip.sourceDurationMs],
     * strictly respecting cut/trim boundaries and clip speed curves.
     */
    fun computeSourceFrameMs(clip: TimelineClip, playheadMs: Long): Long =
        TransformMath.computeSourceFrameMs(clip, playheadMs)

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
            if (c.id !in idsToSplit) listOf(c)
            else splitSingleClip(c, playheadMs, newRightGroupId)
        }
    }

    /**
     * Splits every clip across all unlocked tracks that spans [playheadMs] (with a 150ms edge guard).
     * Linked video/audio pairs that are both cut at [playheadMs] keep matching right-half group IDs.
     * Returns Pair(updatedClips, numberOfClipsSplit).
     */
    fun splitAllAtPlayhead(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        playheadMs: Long
    ): Pair<List<TimelineClip>, Int> {
        val lockedTrackIds = tracks.filter { it.isLocked }.map { it.id }.toSet()
        val rightGroupByOldGroup = HashMap<String, String>()
        var splitCount = 0

        val updated = clips.flatMap { c ->
            if (c.trackId in lockedTrackIds ||
                playheadMs <= c.startTimeMs + 150L ||
                playheadMs >= c.endTimeMs - 150L
            ) {
                listOf(c)
            } else {
                splitCount++
                val rightGroupId = c.linkedGroupId?.let { oldGid ->
                    rightGroupByOldGroup.getOrPut(oldGid) { UUID.randomUUID().toString() }
                }
                splitSingleClip(c, playheadMs, rightGroupId)
            }
        }
        return updated to splitCount
    }

    data class CutCompositionResult(
        val clips: List<TimelineClip>,
        val deletedCount: Int,
        val trimmedCount: Int
    )

    /**
     * Removes everything before [playheadMs] on all unlocked tracks, trims spanning clips
     * cleanly from the left (advancing trimStartMs & shifting keyframes/effects/masks),
     * and shifts remaining unlocked clips left so [playheadMs] becomes 0:00.
     */
    fun deleteBackwardAtPlayhead(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        playheadMs: Long
    ): CutCompositionResult {
        val cutMs = playheadMs.coerceAtLeast(0L)
        if (cutMs <= 0L) return CutCompositionResult(clips, 0, 0)
        val lockedTrackIds = tracks.filter { it.isLocked }.map { it.id }.toSet()
        var deletedCount = 0
        var trimmedCount = 0

        val updated = clips.mapNotNull { c ->
            if (c.trackId in lockedTrackIds) return@mapNotNull c
            when {
                c.endTimeMs <= cutMs -> {
                    deletedCount++
                    null
                }
                c.startTimeMs < cutMs -> {
                    val removedLocal = cutMs - c.startTimeMs
                    val remaining = c.durationMs - removedLocal
                    if (remaining < 150L) {
                        deletedCount++
                        null
                    } else {
                        trimmedCount++
                        c.copy(
                            startTimeMs = 0L,
                            trimStartMs = c.trimStartMs + (removedLocal * c.speed).toLong(),
                            durationMs = remaining,
                            fadeInMs = 0L,
                            fadeOutMs = c.fadeOutMs.coerceAtMost(remaining / 2L),
                            keyframes = c.keyframes
                                .filter { it.timeOffsetMs >= removedLocal }
                                .map { it.copy(timeOffsetMs = (it.timeOffsetMs - removedLocal).coerceAtLeast(0L)) },
                            effects = c.effects.mapNotNull { eff ->
                                if (eff.rangeEndMs <= removedLocal) null
                                else eff.copy(
                                    rangeStartMs = (eff.rangeStartMs - removedLocal).coerceAtLeast(0L),
                                    rangeEndMs = (eff.rangeEndMs - removedLocal).coerceIn(0L, remaining),
                                    keyframes = eff.keyframes
                                        .filter { it.timeOffsetMs >= removedLocal }
                                        .map { it.copy(timeOffsetMs = (it.timeOffsetMs - removedLocal).coerceAtLeast(0L)) }
                                )
                            },
                            masks = c.masks.mapNotNull { m ->
                                if (m.rangeEndMs <= removedLocal) null
                                else m.copy(
                                    rangeStartMs = (m.rangeStartMs - removedLocal).coerceAtLeast(0L),
                                    rangeEndMs = (m.rangeEndMs - removedLocal).coerceIn(0L, remaining),
                                    keyframes = m.keyframes
                                        .filter { it.timeOffsetMs >= removedLocal }
                                        .map { it.copy(timeOffsetMs = (it.timeOffsetMs - removedLocal).coerceAtLeast(0L)) }
                                )
                            },
                            wordTimings = c.wordTimings
                                .filter { it.endMs > removedLocal }
                                .map { w ->
                                    w.copy(
                                        startMs = (w.startMs - removedLocal).coerceAtLeast(0L),
                                        endMs = (w.endMs - removedLocal).coerceIn(1L, remaining)
                                    )
                                },
                            transitionIn = null,
                            thumbnailPaths = emptyList()
                        )
                    }
                }
                else -> c.copy(startTimeMs = (c.startTimeMs - cutMs).coerceAtLeast(0L))
            }
        }
        return CutCompositionResult(updated, deletedCount, trimmedCount)
    }

    /**
     * Removes everything after [playheadMs] on all unlocked tracks and trims spanning clips
     * cleanly at [playheadMs] to give a crisp end to the composition.
     */
    fun deleteForwardAtPlayhead(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        playheadMs: Long
    ): CutCompositionResult {
        val cutMs = playheadMs.coerceAtLeast(0L)
        val lockedTrackIds = tracks.filter { it.isLocked }.map { it.id }.toSet()
        var deletedCount = 0
        var trimmedCount = 0

        val updated = clips.mapNotNull { c ->
            if (c.trackId in lockedTrackIds) return@mapNotNull c
            when {
                c.startTimeMs >= cutMs -> {
                    deletedCount++
                    null
                }
                c.endTimeMs > cutMs -> {
                    val keepDuration = cutMs - c.startTimeMs
                    if (keepDuration < 150L) {
                        deletedCount++
                        null
                    } else {
                        trimmedCount++
                        c.copy(
                            durationMs = keepDuration,
                            fadeInMs = c.fadeInMs.coerceAtMost(keepDuration / 2L),
                            fadeOutMs = 0L,
                            keyframes = c.keyframes.filter { it.timeOffsetMs <= keepDuration },
                            effects = c.effects.mapNotNull { eff ->
                                if (eff.rangeStartMs >= keepDuration) null
                                else eff.copy(
                                    rangeEndMs = eff.rangeEndMs.coerceAtMost(keepDuration),
                                    keyframes = eff.keyframes.filter { it.timeOffsetMs <= keepDuration }
                                )
                            },
                            masks = c.masks.mapNotNull { m ->
                                if (m.rangeStartMs >= keepDuration) null
                                else m.copy(
                                    rangeEndMs = m.rangeEndMs.coerceAtMost(keepDuration),
                                    keyframes = m.keyframes.filter { it.timeOffsetMs <= keepDuration }
                                )
                            },
                            wordTimings = c.wordTimings
                                .filter { it.startMs < keepDuration }
                                .map { w -> w.copy(endMs = w.endMs.coerceAtMost(keepDuration)) },
                            transitionOut = null,
                            thumbnailPaths = emptyList()
                        )
                    }
                }
                else -> c
            }
        }
        return CutCompositionResult(updated, deletedCount, trimmedCount)
    }

    /**
     * Deletes the time region [[startMs], [endMs]] across all unlocked tracks while leaving a gap.
     */
    fun deleteThroughRange(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        startMs: Long,
        endMs: Long
    ): CutCompositionResult = cutThroughRange(
        tracks = tracks,
        clips = clips,
        startMs = startMs,
        endMs = endMs,
        rippleCloseGap = false
    )

    /**
     * Deletes the time region [[startMs], [endMs]] across all unlocked tracks (upwards and downwards)
     * and shifts all subsequent unlocked clips left to close the gap.
     */
    fun rippleThroughRange(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        startMs: Long,
        endMs: Long
    ): CutCompositionResult = cutThroughRange(
        tracks = tracks,
        clips = clips,
        startMs = startMs,
        endMs = endMs,
        rippleCloseGap = true
    )

    private fun cutThroughRange(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        startMs: Long,
        endMs: Long,
        rippleCloseGap: Boolean
    ): CutCompositionResult {
        val cutStart = startMs.coerceAtLeast(0L)
        val cutEnd = endMs.coerceAtLeast(cutStart)
        val gapMs = cutEnd - cutStart
        if (gapMs <= 0L) return CutCompositionResult(clips, 0, 0)

        val lockedTrackIds = tracks.filter { it.isLocked }.map { it.id }.toSet()
        val rightLinkGroupMap = mutableMapOf<String, String>()
        var deletedCount = 0
        var trimmedCount = 0

        val updated = buildList<TimelineClip> {
            for (c in clips) {
                if (c.trackId in lockedTrackIds) {
                    add(c)
                    continue
                }
                when {
                    // Completely before cut region
                    c.endTimeMs <= cutStart -> add(c)

                    // Completely after cut region
                    c.startTimeMs >= cutEnd -> {
                        if (rippleCloseGap) {
                            add(c.copy(startTimeMs = (c.startTimeMs - gapMs).coerceAtLeast(0L)))
                        } else {
                            add(c)
                        }
                    }

                    // Completely inside cut region
                    c.startTimeMs >= cutStart && c.endTimeMs <= cutEnd -> {
                        deletedCount++
                    }

                    // Spanning across [cutStart, cutEnd] -> split into left & right parts
                    c.startTimeMs < cutStart && c.endTimeMs > cutEnd -> {
                        val leftDuration = cutStart - c.startTimeMs
                        val rightLocalOffset = cutEnd - c.startTimeMs
                        val rightDuration = c.endTimeMs - cutEnd

                        val keepLeft = leftDuration >= 150L
                        val keepRight = rightDuration >= 150L
                        if (!keepLeft && !keepRight) {
                            deletedCount++
                        } else {
                            trimmedCount++
                            if (keepLeft) {
                                add(trimClipRightHalf(c, leftDuration))
                            }
                            if (keepRight) {
                                val rightGroupId = c.linkedGroupId?.let { oldId ->
                                    rightLinkGroupMap.getOrPut(oldId) { UUID.randomUUID().toString() }
                                }
                                val rightStart = if (rippleCloseGap) cutStart else cutEnd
                                val baseRight = trimClipLeftHalf(c, rightLocalOffset, rightStart)
                                add(
                                    if (keepLeft) {
                                        baseRight.copy(
                                            id = UUID.randomUUID().toString(),
                                            linkedGroupId = rightGroupId
                                        )
                                    } else {
                                        baseRight
                                    }
                                )
                            }
                        }
                    }

                    // Partial overlap on left side (starts before cutStart, ends inside region)
                    c.startTimeMs < cutStart && c.endTimeMs > cutStart -> {
                        val keepDuration = cutStart - c.startTimeMs
                        if (keepDuration < 150L) {
                            deletedCount++
                        } else {
                            trimmedCount++
                            add(trimClipRightHalf(c, keepDuration))
                        }
                    }

                    // Partial overlap on right side (starts inside region, ends after cutEnd)
                    else -> {
                        val removedLocal = cutEnd - c.startTimeMs
                        val remaining = c.durationMs - removedLocal
                        if (remaining < 150L) {
                            deletedCount++
                        } else {
                            trimmedCount++
                            val newStart = if (rippleCloseGap) cutStart else cutEnd
                            add(trimClipLeftHalf(c, removedLocal, newStart))
                        }
                    }
                }
            }
        }
        return CutCompositionResult(updated, deletedCount, trimmedCount)
    }

    private fun trimClipRightHalf(c: TimelineClip, keepDuration: Long): TimelineClip = c.copy(
        durationMs = keepDuration,
        fadeInMs = c.fadeInMs.coerceAtMost(keepDuration / 2L),
        fadeOutMs = 0L,
        keyframes = c.keyframes.filter { it.timeOffsetMs <= keepDuration },
        effects = c.effects.mapNotNull { eff ->
            if (eff.rangeStartMs >= keepDuration) null
            else eff.copy(
                rangeEndMs = eff.rangeEndMs.coerceAtMost(keepDuration),
                keyframes = eff.keyframes.filter { it.timeOffsetMs <= keepDuration }
            )
        },
        masks = c.masks.mapNotNull { m ->
            if (m.rangeStartMs >= keepDuration) null
            else m.copy(
                rangeEndMs = m.rangeEndMs.coerceAtMost(keepDuration),
                keyframes = m.keyframes.filter { it.timeOffsetMs <= keepDuration }
            )
        },
        wordTimings = c.wordTimings
            .filter { it.startMs < keepDuration }
            .map { w -> w.copy(endMs = w.endMs.coerceAtMost(keepDuration)) },
        transitionOut = null,
        thumbnailPaths = emptyList()
    )

    private fun trimClipLeftHalf(
        c: TimelineClip,
        removedLocal: Long,
        newStartMs: Long
    ): TimelineClip {
        val remaining = c.durationMs - removedLocal
        return c.copy(
            startTimeMs = newStartMs.coerceAtLeast(0L),
            trimStartMs = c.trimStartMs + (removedLocal * c.speed).toLong(),
            durationMs = remaining,
            fadeInMs = 0L,
            fadeOutMs = c.fadeOutMs.coerceAtMost(remaining / 2L),
            keyframes = c.keyframes
                .filter { it.timeOffsetMs >= removedLocal }
                .map { it.copy(timeOffsetMs = (it.timeOffsetMs - removedLocal).coerceAtLeast(0L)) },
            effects = c.effects.mapNotNull { eff ->
                if (eff.rangeEndMs <= removedLocal) null
                else eff.copy(
                    id = UUID.randomUUID().toString(),
                    rangeStartMs = (eff.rangeStartMs - removedLocal).coerceAtLeast(0L),
                    rangeEndMs = (eff.rangeEndMs - removedLocal).coerceIn(0L, remaining),
                    keyframes = eff.keyframes
                        .filter { it.timeOffsetMs >= removedLocal }
                        .map { it.copy(timeOffsetMs = (it.timeOffsetMs - removedLocal).coerceAtLeast(0L)) }
                )
            },
            masks = c.masks.mapNotNull { m ->
                if (m.rangeEndMs <= removedLocal) null
                else m.copy(
                    id = UUID.randomUUID().toString(),
                    rangeStartMs = (m.rangeStartMs - removedLocal).coerceAtLeast(0L),
                    rangeEndMs = (m.rangeEndMs - removedLocal).coerceIn(0L, remaining),
                    keyframes = m.keyframes
                        .filter { it.timeOffsetMs >= removedLocal }
                        .map { it.copy(timeOffsetMs = (it.timeOffsetMs - removedLocal).coerceAtLeast(0L)) }
                )
            },
            wordTimings = c.wordTimings
                .filter { it.endMs > removedLocal }
                .map { w ->
                    w.copy(
                        startMs = (w.startMs - removedLocal).coerceAtLeast(0L),
                        endMs = (w.endMs - removedLocal).coerceIn(1L, remaining)
                    )
                },
            transitionIn = null,
            thumbnailPaths = emptyList()
        )
    }

    private fun splitSingleClip(
        c: TimelineClip,
        playheadMs: Long,
        newRightGroupId: String?
    ): List<TimelineClip> {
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

        val leftMasks = c.masks.mapNotNull { m ->
            if (m.rangeStartMs >= firstDuration) null
            else m.copy(
                rangeEndMs = m.rangeEndMs.coerceAtMost(firstDuration),
                keyframes = m.keyframes.filter { it.timeOffsetMs < firstDuration }
            )
        }
        val rightMasks = c.masks.mapNotNull { m ->
            if (m.rangeEndMs <= firstDuration) null
            else m.copy(
                id = UUID.randomUUID().toString(),
                rangeStartMs = (m.rangeStartMs - firstDuration).coerceAtLeast(0L),
                rangeEndMs = (m.rangeEndMs - firstDuration).coerceIn(0L, secondDuration),
                keyframes = m.keyframes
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
            masks = leftMasks,
            wordTimings = c.wordTimings
                .filter { it.startMs < firstDuration }
                .map { w -> w.copy(endMs = w.endMs.coerceAtMost(firstDuration)) },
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
            masks = rightMasks,
            wordTimings = c.wordTimings
                .filter { it.endMs > firstDuration }
                .map { w ->
                    w.copy(
                        startMs = (w.startMs - firstDuration).coerceAtLeast(0L),
                        endMs = (w.endMs - firstDuration).coerceIn(1L, secondDuration)
                    )
                },
            transitionIn = null,
            transitionOut = c.transitionOut,
            thumbnailPaths = emptyList()
        )
        return listOf(leftHalf, rightHalf)
    }

    data class TimelineClipBarLayout(
        val startPx: Float,
        val widthPx: Float,
        val showTrimHandles: Boolean,
        val trimHandleWidthPx: Float,
        val showDurationLabel: Boolean,
        val showTitleLabel: Boolean
    )

    /**
     * Computes non-overlapping pixel geometry for a clip bar at any zoom level [12f..360f].
     * Guarantees `startPx + widthPx <= nextClipStartPx` so zoomed-out short clips NEVER overlap neighbors.
     */
    fun computeClipBarLayout(
        clipStartMs: Long,
        clipDurationMs: Long,
        nextClipOnTrackStartMs: Long?,
        zoomPxPerSec: Float,
        minWidthPx: Float = 6f,
        trimHandleFullWidthPx: Float = 36f,
        trimHandleShowThresholdPx: Float = 90f,
        titleShowThresholdPx: Float = 48f,
        durationShowThresholdPx: Float = 140f
    ): TimelineClipBarLayout {
        val safeZoom = zoomPxPerSec.coerceAtLeast(1f)
        val startPx = (clipStartMs.coerceAtLeast(0L) / 1000f) * safeZoom
        val rawWidthPx = (clipDurationMs.coerceAtLeast(1L) / 1000f) * safeZoom
        val maxAllowedPx = nextClipOnTrackStartMs
            ?.takeIf { it > clipStartMs }
            ?.let { ((it - clipStartMs) / 1000f) * safeZoom }
            ?: Float.MAX_VALUE
        val boundedMax = maxAllowedPx.coerceAtLeast(1f)
        val widthPx = rawWidthPx.coerceIn(minOf(minWidthPx, boundedMax), boundedMax)

        val showTrim = widthPx >= trimHandleShowThresholdPx
        val handlePx = when {
            !showTrim -> 0f
            widthPx < trimHandleShowThresholdPx * 1.45f -> (trimHandleFullWidthPx * 0.55f).coerceAtMost(widthPx * 0.22f)
            else -> trimHandleFullWidthPx.coerceAtMost(widthPx * 0.25f)
        }
        return TimelineClipBarLayout(
            startPx = startPx,
            widthPx = widthPx,
            showTrimHandles = showTrim,
            trimHandleWidthPx = handlePx,
            showDurationLabel = widthPx >= durationShowThresholdPx,
            showTitleLabel = widthPx >= titleShowThresholdPx
        )
    }

    data class SilenceSpanMs(
        val startMs: Long,
        val endMs: Long
    ) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    data class CutSilenceAnalysis(
        val sourceDurationMs: Long,
        val silenceSpans: List<SilenceSpanMs>,
        val keptSegments: List<SilenceSpanMs>,
        val totalRemovedMs: Long
    )

    /**
     * Real RMS envelope silence analyzer on extracted mono PCM samples.
     */
    fun analyzeSilenceFromMono16kPcm(
        samples: FloatArray,
        sampleRate: Int = 16000,
        settings: com.example.model.CutSilenceSettings
    ): CutSilenceAnalysis {
        if (samples.isEmpty() || sampleRate <= 0) {
            return CutSilenceAnalysis(0L, emptyList(), emptyList(), 0L)
        }
        val totalMs = ((samples.size.toLong() * 1000L) / sampleRate).coerceAtLeast(100L)
        val winSamples = ((sampleRate * 20) / 1000).coerceAtLeast(16) // 20ms window
        val winCount = samples.size / winSamples
        if (winCount <= 0) {
            return CutSilenceAnalysis(totalMs, emptyList(), listOf(SilenceSpanMs(0L, totalMs)), 0L)
        }
        val rmsWindows = FloatArray(winCount)
        for (w in 0 until winCount) {
            var sumSq = 0.0
            val base = w * winSamples
            for (i in 0 until winSamples) {
                val s = samples[base + i].toDouble()
                sumSq += s * s
            }
            rmsWindows[w] = kotlin.math.sqrt(sumSq / winSamples).toFloat()
        }
        return analyzeSilenceFromRmsEnvelope(rmsWindows, winMs = 20L, totalMs = totalMs, settings = settings)
    }

    fun analyzeSilenceFromPeaks(
        peaks: List<Float>,
        clipDurationMs: Long,
        settings: com.example.model.CutSilenceSettings
    ): CutSilenceAnalysis {
        val safeDur = clipDurationMs.coerceAtLeast(200L)
        if (peaks.isEmpty()) {
            return CutSilenceAnalysis(safeDur, emptyList(), listOf(SilenceSpanMs(0L, safeDur)), 0L)
        }
        val winMs = (safeDur / peaks.size.coerceAtLeast(1)).coerceAtLeast(10L)
        return analyzeSilenceFromRmsEnvelope(peaks.toFloatArray(), winMs = winMs, totalMs = safeDur, settings = settings)
    }

    private fun analyzeSilenceFromRmsEnvelope(
        rmsWindows: FloatArray,
        winMs: Long,
        totalMs: Long,
        settings: com.example.model.CutSilenceSettings
    ): CutSilenceAnalysis {
        val threshLinear = java.lang.Math.pow(10.0, settings.thresholdDb.coerceIn(-65f, -5f) / 20.0).toFloat()
        val minSilenceMs = settings.minSilenceMs.coerceIn(150L, 4000L)
        val paddingMs = settings.paddingMs.coerceIn(0L, 500L)

        val rawSilences = ArrayList<SilenceSpanMs>()
        var silentStartIdx = -1
        for (i in rmsWindows.indices) {
            val isSilent = rmsWindows[i] < threshLinear
            if (isSilent) {
                if (silentStartIdx < 0) silentStartIdx = i
            } else if (silentStartIdx >= 0) {
                val sMs = (silentStartIdx * winMs).coerceIn(0L, totalMs)
                val eMs = (i * winMs).coerceIn(sMs, totalMs)
                if (eMs - sMs >= minSilenceMs) {
                    val adjStart = (sMs + paddingMs).coerceAtMost(eMs)
                    val adjEnd = (eMs - paddingMs).coerceAtLeast(adjStart)
                    if (adjEnd - adjStart >= 120L) {
                        rawSilences.add(SilenceSpanMs(adjStart, adjEnd))
                    }
                }
                silentStartIdx = -1
            }
        }
        if (silentStartIdx >= 0) {
            val sMs = (silentStartIdx * winMs).coerceIn(0L, totalMs)
            if (totalMs - sMs >= minSilenceMs) {
                val adjStart = (sMs + paddingMs).coerceAtMost(totalMs)
                if (totalMs - adjStart >= 120L) {
                    rawSilences.add(SilenceSpanMs(adjStart, totalMs))
                }
            }
        }

        val kept = ArrayList<SilenceSpanMs>()
        var cursor = 0L
        for (sil in rawSilences) {
            if (sil.startMs - cursor >= 120L) {
                kept.add(SilenceSpanMs(cursor, sil.startMs))
            }
            cursor = sil.endMs
        }
        if (totalMs - cursor >= 120L) {
            kept.add(SilenceSpanMs(cursor, totalMs))
        }
        if (kept.isEmpty()) {
            kept.add(SilenceSpanMs(0L, totalMs))
            return CutSilenceAnalysis(totalMs, emptyList(), kept, 0L)
        }
        val keptSum = kept.sumOf { it.durationMs }
        val removed = (totalMs - keptSum).coerceAtLeast(0L)
        return CutSilenceAnalysis(
            sourceDurationMs = totalMs,
            silenceSpans = rawSilences,
            keptSegments = kept,
            totalRemovedMs = removed
        )
    }

    /**
     * Splits [clipId] (and any linked sibling sharing `linkedGroupId`) into voiced segments according to [analysis].
     * Preserves source trims, effects/keyframes/masks, linked sync, and optionally closes gaps ([rippleClose]).
     */
    fun applySilenceCutToClip(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        clipId: String,
        analysis: CutSilenceAnalysis,
        rippleClose: Boolean
    ): List<TimelineClip> {
        val target = clips.firstOrNull { it.id == clipId } ?: return clips
        if (analysis.keptSegments.isEmpty() || analysis.silenceSpans.isEmpty()) return clips
        if (analysis.keptSegments.size == 1 && analysis.totalRemovedMs < 120L) return clips

        val lockedTrackIds = tracks.filter { it.isLocked }.map { it.id }.toSet()
        if (target.trackId in lockedTrackIds) return clips

        val groupId = target.linkedGroupId
        val syncedGroupClips = if (groupId != null) {
            clips.filter { c ->
                c.linkedGroupId == groupId &&
                    c.trackId !in lockedTrackIds &&
                    c.startTimeMs == target.startTimeMs &&
                    abs(c.durationMs - target.durationMs) <= 150L
            }
        } else {
            listOf(target)
        }
        val affectedIds = syncedGroupClips.map { it.id }.toSet()
        val segmentGroupIds = if (groupId != null) {
            List(analysis.keptSegments.size) { idx -> if (idx == 0) groupId else UUID.randomUUID().toString() }
        } else {
            List(analysis.keptSegments.size) { null }
        }

        val scaleFactor = if (analysis.sourceDurationMs > 0L) {
            target.durationMs.toDouble() / analysis.sourceDurationMs.toDouble()
        } else 1.0

        val normalizedSegments = analysis.keptSegments.mapNotNull { seg ->
            val segStart = (seg.startMs * scaleFactor).toLong().coerceIn(0L, target.durationMs)
            val segEnd = (seg.endMs * scaleFactor).toLong().coerceIn(segStart, target.durationMs)
            if (segEnd - segStart >= 120L) SilenceSpanMs(segStart, segEnd) else null
        }
        if (normalizedSegments.isEmpty()) return clips

        val originalTotalDur = target.durationMs
        val newTotalKeptDur = normalizedSegments.sumOf { it.durationMs }
        val deltaLaterShift = if (rippleClose) (originalTotalDur - newTotalKeptDur).coerceAtLeast(0L) else 0L
        val affectedTrackIds = syncedGroupClips.map { it.trackId }.toSet()

        return clips.flatMap { c ->
            if (c.id in affectedIds) {
                var packedStart = c.startTimeMs
                normalizedSegments.mapIndexed { idx, seg ->
                    val segDur = seg.durationMs.coerceAtLeast(120L)
                    val segStartOnTimeline = if (rippleClose) {
                        val pos = packedStart
                        packedStart += segDur
                        pos
                    } else {
                        c.startTimeMs + seg.startMs
                    }
                    val slicedKfs = c.keyframes
                        .filter { it.timeOffsetMs in seg.startMs until seg.endMs }
                        .map { it.copy(timeOffsetMs = (it.timeOffsetMs - seg.startMs).coerceIn(0L, segDur)) }
                    val slicedEffects = c.effects.mapNotNull { eff ->
                        if (eff.rangeEndMs <= seg.startMs || eff.rangeStartMs >= seg.endMs) null
                        else eff.copy(
                            id = if (idx == 0) eff.id else UUID.randomUUID().toString(),
                            rangeStartMs = (eff.rangeStartMs - seg.startMs).coerceIn(0L, segDur),
                            rangeEndMs = (eff.rangeEndMs - seg.startMs).coerceIn(0L, segDur),
                            keyframes = eff.keyframes
                                .filter { it.timeOffsetMs in seg.startMs until seg.endMs }
                                .map { it.copy(timeOffsetMs = (it.timeOffsetMs - seg.startMs).coerceIn(0L, segDur)) }
                        )
                    }
                    c.copy(
                        id = if (idx == 0) c.id else UUID.randomUUID().toString(),
                        startTimeMs = segStartOnTimeline,
                        trimStartMs = c.trimStartMs + (seg.startMs * c.speed).toLong(),
                        durationMs = segDur,
                        fadeInMs = if (idx == 0) c.fadeInMs.coerceAtMost(segDur / 2L) else 25L.coerceAtMost(segDur / 4L),
                        fadeOutMs = if (idx == normalizedSegments.lastIndex) c.fadeOutMs.coerceAtMost(segDur / 2L) else 25L.coerceAtMost(segDur / 4L),
                        linkedGroupId = segmentGroupIds[idx],
                        keyframes = slicedKfs,
                        effects = slicedEffects,
                        transitionIn = if (idx == 0) c.transitionIn else null,
                        transitionOut = if (idx == normalizedSegments.lastIndex) c.transitionOut else null,
                        thumbnailPaths = emptyList()
                    )
                }
            } else if (rippleClose && c.trackId in affectedTrackIds && c.startTimeMs >= target.endTimeMs - 10L) {
                listOf(c.copy(startTimeMs = (c.startTimeMs - deltaLaterShift).coerceAtLeast(target.startTimeMs)))
            } else {
                listOf(c)
            }
        }
    }
}
