package com.example.engine

import com.example.model.GradenProject
import com.example.model.TimelineClip
import com.example.model.TranscriptDocument
import com.example.model.TranscriptWord
import java.util.Locale
import java.util.UUID
import kotlin.math.max

/**
 * Descript / Premiere Pro / DaVinci Resolve–style Text-Based Editing engine.
 * Maps word tokens directly to source media timestamps and performs non-destructive,
 * sync-locked ripple cuts across linked timeline tracks.
 */
object TextBasedEditingEngine {

    val FILLER_WORDS: Set<String> = setOf(
        "um", "umm", "uh", "uhh", "er", "err", "ah", "ahh", "hmm", "hm", "like", "basically", "literally"
    )

    val FILLER_BIGRAMS: Set<String> = setOf("you know", "i mean", "sort of", "kind of")

    data class TimeRange(val startMs: Long, val endMs: Long) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    data class PauseSegment(
        val id: String,
        val afterWordId: String,
        val startMs: Long,
        val endMs: Long
    ) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    /** Returns true when a raw transcript token matches common spoken fillers. */
    fun isFillerToken(word: String): Boolean {
        val cleaned = word.lowercase(Locale.US).replace(Regex("[^a-z]"), "")
        return cleaned in FILLER_WORDS
    }

    /**
     * Converts caption clips belonging to a clip or sequence into an editable [TranscriptDocument].
     */
    fun buildDocumentFromCaptions(
        sourceClipId: String,
        sourceAssetId: String = "",
        captionClips: List<TimelineClip>,
        defaultSpeaker: String = "Speaker 1"
    ): TranscriptDocument {
        val sorted = captionClips.sortedBy { it.startTimeMs }
        val words = ArrayList<TranscriptWord>()
        for (clip in sorted) {
            if (clip.wordTimings.isNotEmpty()) {
                for (wt in clip.wordTimings) {
                    val text = wt.word.trim()
                    if (text.isEmpty()) continue
                    words += TranscriptWord(
                        id = UUID.randomUUID().toString(),
                        sourceClipId = sourceClipId,
                        text = text,
                        startMs = wt.startMs.coerceAtLeast(0L),
                        endMs = wt.endMs.coerceAtLeast(wt.startMs + 60L),
                        speakerLabel = defaultSpeaker,
                        isFiller = isFillerToken(text)
                    )
                }
            } else {
                val rawTokens = clip.textContent.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                if (rawTokens.isEmpty()) continue
                val step = (clip.durationMs / rawTokens.size).coerceAtLeast(60L)
                rawTokens.forEachIndexed { idx, tok ->
                    val s = clip.startTimeMs + idx * step
                    val e = if (idx == rawTokens.lastIndex) clip.endTimeMs.coerceAtLeast(s + 60L) else (s + step)
                    words += TranscriptWord(
                        id = UUID.randomUUID().toString(),
                        sourceClipId = sourceClipId,
                        text = tok,
                        startMs = s,
                        endMs = e,
                        speakerLabel = defaultSpeaker,
                        isFiller = isFillerToken(tok)
                    )
                }
            }
        }
        // Flag filler bigrams ("you know", "i mean", etc.)
        for (i in 0 until words.size - 1) {
            val a = words[i].text.lowercase(Locale.US).replace(Regex("[^a-z]"), "")
            val b = words[i + 1].text.lowercase(Locale.US).replace(Regex("[^a-z]"), "")
            if ("$a $b" in FILLER_BIGRAMS) {
                words[i] = words[i].copy(isFiller = true)
                words[i + 1] = words[i + 1].copy(isFiller = true)
            }
        }
        return TranscriptDocument(
            sourceClipId = sourceClipId,
            sourceAssetId = sourceAssetId,
            words = words,
            speakers = listOf(defaultSpeaker)
        )
    }

    /** Finds silent gaps between consecutive kept words >= [minPauseMs]. */
    fun detectPauses(doc: TranscriptDocument, minPauseMs: Long = doc.silenceThresholdMs): List<PauseSegment> {
        val threshold = minPauseMs.coerceAtLeast(150L)
        val kept = doc.words.filter { !it.isDeleted }.sortedBy { it.startMs }
        val pauses = ArrayList<PauseSegment>()
        for (i in 0 until kept.size - 1) {
            val cur = kept[i]
            val next = kept[i + 1]
            val gap = next.startMs - cur.endMs
            if (gap >= threshold) {
                pauses += PauseSegment(
                    id = "pause_${cur.id}_${next.id}",
                    afterWordId = cur.id,
                    startMs = cur.endMs,
                    endMs = next.startMs
                )
            }
        }
        return pauses
    }

    /**
     * Merges overlapping or nearly-adjacent time ranges and returns them sorted descending
     * so sequential ripple cuts never corrupt earlier timestamps.
     */
    fun mergeRangesDescending(ranges: List<TimeRange>, mergeGapMs: Long = 35L): List<TimeRange> {
        val valid = ranges.filter { it.endMs > it.startMs }.sortedBy { it.startMs }
        if (valid.isEmpty()) return emptyList()
        val merged = ArrayList<TimeRange>()
        var cur = valid.first()
        for (i in 1 until valid.size) {
            val nxt = valid[i]
            if (nxt.startMs <= cur.endMs + mergeGapMs) {
                cur = TimeRange(cur.startMs, max(cur.endMs, nxt.endMs))
            } else {
                merged += cur
                cur = nxt
            }
        }
        merged += cur
        return merged.asReversed()
    }

    /**
     * Applies non-destructive ripple cuts for [wordIds] on [project] and returns updated
     * `(project, document)`. All unlocked tracks overlapping the range are split and closed
     * together so audio & video remain tightly in sync.
     */
    fun applyRippleCut(
        project: GradenProject,
        doc: TranscriptDocument,
        wordIds: Set<String>
    ): Pair<GradenProject, TranscriptDocument> {
        val targets = doc.words.filter { it.id in wordIds && !it.isDeleted }
        if (targets.isEmpty()) return project to doc
        val cutId = UUID.randomUUID().toString()
        val rangesDesc = mergeRangesDescending(targets.map { TimeRange(it.startMs, it.endMs) })
        var nextClips = project.clips
        for (range in rangesDesc) {
            nextClips = rippleDeleteTimelineRange(nextClips, range.startMs, range.endMs)
        }
        val updatedWords = doc.words.map { w ->
            if (w.id in wordIds && !w.isDeleted) w.copy(isDeleted = true, timelineCutId = cutId) else w
        }
        val updatedDoc = doc.copy(words = updatedWords, updatedAtMs = System.currentTimeMillis())
        val nextTranscripts = upsertDocument(project.transcripts, updatedDoc)
        return project.copy(
            clips = nextClips,
            transcripts = nextTranscripts,
            updatedAtMs = System.currentTimeMillis()
        ) to updatedDoc
    }

    /** Removes all filler words in one batch ripple-delete transaction. */
    fun batchCutFillers(project: GradenProject, doc: TranscriptDocument): Pair<GradenProject, TranscriptDocument> {
        val fillerIds = doc.words.filter { it.isFiller && !it.isDeleted }.map { it.id }.toSet()
        return applyRippleCut(project, doc, fillerIds)
    }

    /** Tightens long pauses >= [minPauseMs], preserving natural [keepPaddingMs] breath padding. */
    fun batchCutPauses(
        project: GradenProject,
        doc: TranscriptDocument,
        minPauseMs: Long = doc.silenceThresholdMs,
        keepPaddingMs: Long = 110L
    ): Pair<GradenProject, TranscriptDocument> {
        val pauses = detectPauses(doc, minPauseMs)
        if (pauses.isEmpty()) return project to doc
        val trimmedRanges = pauses.mapNotNull { p ->
            val s = p.startMs + keepPaddingMs
            val e = p.endMs - keepPaddingMs
            if (e - s >= 60L) TimeRange(s, e) else null
        }
        val rangesDesc = mergeRangesDescending(trimmedRanges)
        var nextClips = project.clips
        for (r in rangesDesc) {
            nextClips = rippleDeleteTimelineRange(nextClips, r.startMs, r.endMs)
        }
        val updatedDoc = doc.copy(silenceThresholdMs = minPauseMs, updatedAtMs = System.currentTimeMillis())
        return project.copy(
            clips = nextClips,
            transcripts = upsertDocument(project.transcripts, updatedDoc),
            updatedAtMs = System.currentTimeMillis()
        ) to updatedDoc
    }

    /** Marks struck words active again (used alongside Undo or direct restore). */
    fun restoreWords(
        project: GradenProject,
        doc: TranscriptDocument,
        wordIds: Set<String>
    ): Pair<GradenProject, TranscriptDocument> {
        val updatedWords = doc.words.map { w ->
            if (w.id in wordIds) w.copy(isDeleted = false, timelineCutId = null) else w
        }
        val updatedDoc = doc.copy(words = updatedWords, updatedAtMs = System.currentTimeMillis())
        return project.copy(
            transcripts = upsertDocument(project.transcripts, updatedDoc),
            updatedAtMs = System.currentTimeMillis()
        ) to updatedDoc
    }

    /** Splits clips intersecting `[cutStartMs, cutEndMs)` and closes the gap cleanly. */
    fun rippleDeleteTimelineRange(
        clips: List<TimelineClip>,
        cutStartMs: Long,
        cutEndMs: Long
    ): List<TimelineClip> {
        val cutDur = (cutEndMs - cutStartMs).coerceAtLeast(0L)
        if (cutDur <= 0L) return clips
        val out = ArrayList<TimelineClip>(clips.size)
        for (clip in clips) {
            when {
                clip.endTimeMs <= cutStartMs -> out += clip
                clip.startTimeMs >= cutEndMs -> out += clip.copy(startTimeMs = (clip.startTimeMs - cutDur).coerceAtLeast(0L))
                clip.startTimeMs >= cutStartMs && clip.endTimeMs <= cutEndMs -> {
                    // Fully inside cut range -> removed
                }
                clip.startTimeMs < cutStartMs && clip.endTimeMs > cutEndMs -> {
                    val leftDur = cutStartMs - clip.startTimeMs
                    val rightDur = clip.endTimeMs - cutEndMs
                    val rightTrimDelta = ((cutEndMs - clip.startTimeMs) * clip.speed).toLong()
                    out += clip.copy(durationMs = leftDur.coerceAtLeast(33L))
                    out += clip.copy(
                        id = UUID.randomUUID().toString(),
                        startTimeMs = cutStartMs,
                        trimStartMs = (clip.trimStartMs + rightTrimDelta).coerceAtLeast(0L),
                        durationMs = rightDur.coerceAtLeast(33L)
                    )
                }
                clip.startTimeMs < cutStartMs -> {
                    val keptDur = (cutStartMs - clip.startTimeMs).coerceAtLeast(33L)
                    out += clip.copy(durationMs = keptDur)
                }
                else -> {
                    val trimmedFrontMs = cutEndMs - clip.startTimeMs
                    val nextDur = (clip.endTimeMs - cutEndMs).coerceAtLeast(33L)
                    out += clip.copy(
                        startTimeMs = cutStartMs,
                        trimStartMs = (clip.trimStartMs + (trimmedFrontMs * clip.speed).toLong()).coerceAtLeast(0L),
                        durationMs = nextDur
                    )
                }
            }
        }
        return out
    }

    /** Generates frame-accurate SRT subtitle text containing ONLY kept (non-deleted) words. */
    fun exportKeptSrt(doc: TranscriptDocument, wordsPerCue: Int = 7): String {
        val kept = doc.words.filter { !it.isDeleted }.sortedBy { it.startMs }
        if (kept.isEmpty()) return ""
        val chunkSize = wordsPerCue.coerceIn(2, 14)
        val sb = StringBuilder()
        var idx = 1
        var cursor = 0
        var timeShiftMs = 0L
        val deletedByStart = doc.words.filter { it.isDeleted }.sortedBy { it.startMs }
        var delPtr = 0
        val remapped = kept.map { w ->
            while (delPtr < deletedByStart.size && deletedByStart[delPtr].endMs <= w.startMs) {
                val d = deletedByStart[delPtr]
                timeShiftMs += (d.endMs - d.startMs).coerceAtLeast(0L)
                delPtr++
            }
            val s = (w.startMs - timeShiftMs).coerceAtLeast(0L)
            val e = (w.endMs - timeShiftMs).coerceAtLeast(s + 60L)
            w.copy(startMs = s, endMs = e)
        }
        while (cursor < remapped.size) {
            val endIdx = (cursor + chunkSize).coerceAtMost(remapped.size)
            val chunk = remapped.subList(cursor, endIdx)
            val s = formatSrtTime(chunk.first().startMs)
            val e = formatSrtTime(chunk.last().endMs)
            sb.append(idx++).append('\n')
            sb.append(s).append(" --> ").append(e).append('\n')
            sb.append(chunk.joinToString(" ") { it.text }).append("\n\n")
            cursor = endIdx
        }
        return sb.toString().trim()
    }

    fun formatSrtTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val h = safe / 3_600_000L
        val m = (safe % 3_600_000L) / 60_000L
        val s = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
    }

    fun upsertDocument(list: List<TranscriptDocument>, doc: TranscriptDocument): List<TranscriptDocument> {
        val idx = list.indexOfFirst { it.id == doc.id || it.sourceClipId == doc.sourceClipId }
        return if (idx >= 0) list.toMutableList().also { it[idx] = doc } else list + doc
    }
}
