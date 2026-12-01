package com.example.engine

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Process
import com.example.model.EffectType
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.pow

/**
 * Audio-First Master Clock & Glitch-Free Playback Engine.
 *
 * Key architecture principles for mobile NLE performance:
 * 1. Dedicated URGENT_AUDIO thread (Process.THREAD_PRIORITY_URGENT_AUDIO) isolated from visual frame decoding.
 * 2. Audio acts as the Master Timebase: when an audio clip is actively playing, its hardware playback
 *    position drives the timeline playhead; visual frames drop or interpolate to stay locked to audio.
 * 3. Pre-warms upcoming audio clips (650ms lookahead) so clip boundaries trigger with zero prepare latency.
 * 4. Caches gain, speed, and pitch per clip so MediaPlayer's native Sonic resampler is never reset on ticks.
 */
class AudioPlaybackEngine {

    private data class PlayerEntry(
        val player: MediaPlayer,
        val path: String,
        var lastGain: Float = -1f,
        var lastSpeed: Float = 1f,
        var lastPitch: Float = 1f,
        var isPrewarmed: Boolean = false
    )

    private val audioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            runnable.run()
        }, "CutWaiver-AudioMaster").apply {
            priority = Thread.MAX_PRIORITY
        }
    }

    val audioDispatcher: CoroutineDispatcher = audioExecutor.asCoroutineDispatcher()

    private val entries = ConcurrentHashMap<String, PlayerEntry>()
    private val failedPaths = ConcurrentHashMap.newKeySet<String>()

    /**
     * Synchronizes active audio players on the dedicated URGENT_AUDIO thread and returns
     * the authoritative Audio Master Clock position in timeline milliseconds (or null if silent).
     */
    suspend fun syncAndSampleMasterClock(
        project: GradenProject,
        expectedPlayheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String? = null,
        forceSeek: Boolean = false
    ): Long? = withContext(audioDispatcher) {
        syncInternal(project, expectedPlayheadMs, isPlaying, soloClipId, forceSeek)
    }

    /**
     * Synchronous helper usable from non-suspending callers (dispatches cleanly to audioExecutor).
     */
    fun syncPlayback(
        project: GradenProject,
        playheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String? = null
    ) {
        audioExecutor.execute {
            syncInternal(project, playheadMs, isPlaying, soloClipId, forceSeek = false)
        }
    }

    private fun syncInternal(
        project: GradenProject,
        playheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String?,
        forceSeek: Boolean
    ): Long? {
        if (!isPlaying) {
            pauseAllInternal()
            return null
        }

        val trackMap = project.tracks.associateBy { it.id }
        val lookaheadMs = 650L

        val candidateClips = project.clips.filter { clip ->
            val track = trackMap[clip.trackId]
            val hasSource = clip.uriString.isNotBlank() &&
                (clip.type == MediaType.AUDIO || clip.type == MediaType.VIDEO)
            val isMutedByTrack = track?.isMuted == true
            val blockedBySolo = soloClipId != null && clip.id != soloClipId
            val inActiveOrWarmup = playheadMs >= (clip.startTimeMs - lookaheadMs) && playheadMs < clip.endTimeMs
            hasSource && inActiveOrWarmup && !clip.muted && !isMutedByTrack && !blockedBySolo
        }

        val keepIds = candidateClips.map { it.id }.toSet()
        entries.keys.filter { it !in keepIds }.forEach { oldId ->
            entries.remove(oldId)?.let { entry ->
                runCatching {
                    if (entry.player.isPlaying) entry.player.pause()
                    entry.player.release()
                }
            }
        }

        val activeClips = candidateClips.filter { playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
        val prewarmClips = candidateClips.filter { playheadMs < it.startTimeMs }

        // Pre-warm upcoming clips silently so clip transitions have zero codec startup delay
        for (clip in prewarmClips) {
            val path = Uri.parse(clip.uriString).path ?: continue
            if (path in failedPaths || !File(path).exists()) continue
            val entry = getOrCreateEntry(clip, path) ?: continue
            if (!entry.isPrewarmed) {
                runCatching {
                    if (entry.player.isPlaying) entry.player.pause()
                    entry.player.seekTo(clip.trimStartMs.toInt().coerceAtLeast(0))
                    entry.isPrewarmed = true
                }
            }
        }

        val anyDialogueActive = activeClips.any { c ->
            c.effects.any { it.enabled && it.type == EffectType.VOICE_ISOLATION }
        }

        var masterClockSampleMs: Long? = null
        // Prioritize dedicated AUDIO track clips as the primary master clock source
        val orderedActive = activeClips.sortedBy { if (it.type == MediaType.AUDIO) 0 else 1 }

        for (clip in orderedActive) {
            val path = Uri.parse(clip.uriString).path ?: continue
            if (path in failedPaths || !File(path).exists()) continue

            val entry = getOrCreateEntry(clip, path) ?: continue
            val mp = entry.player
            val speed = clip.speed.coerceIn(0.25f, 2.5f)
            val expectedLocalMs = (((playheadMs - clip.startTimeMs) * speed).toLong() + clip.trimStartMs)
                .toInt()
                .coerceAtLeast(0)

            val gain = computeEffectiveVolume(clip, playheadMs, anyDialogueActive)
            if (abs(gain - entry.lastGain) > 0.015f) {
                runCatching { mp.setVolume(gain, gain) }
                entry.lastGain = gain
            }

            val targetPitch = 2.0.pow((clip.pitchSemitones / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                (abs(speed - entry.lastSpeed) > 0.01f || abs(targetPitch - entry.lastPitch) > 0.01f)
            ) {
                runCatching {
                    mp.playbackParams = PlaybackParams()
                        .setSpeed(speed)
                        .setPitch(targetPitch)
                    entry.lastSpeed = speed
                    entry.lastPitch = targetPitch
                }
            }

            runCatching {
                val currentlyPlaying = mp.isPlaying
                if (!currentlyPlaying) {
                    if (forceSeek || abs(mp.currentPosition - expectedLocalMs) > 45) {
                        mp.seekTo(expectedLocalMs)
                    }
                    mp.start()
                    entry.isPrewarmed = false
                } else if (forceSeek) {
                    mp.seekTo(expectedLocalMs)
                } else {
                    val actualLocalMs = mp.currentPosition
                    val audioTimelineMs = clip.startTimeMs + ((actualLocalMs - clip.trimStartMs) / speed).toLong()
                    val drift = abs(audioTimelineMs - playheadMs)

                    // First active audio clip becomes the Audio Master Clock if within sane bounds
                    if (masterClockSampleMs == null &&
                        audioTimelineMs >= clip.startTimeMs &&
                        audioTimelineMs < clip.endTimeMs &&
                        drift < 450L
                    ) {
                        masterClockSampleMs = audioTimelineMs
                    } else if (drift > 480L) {
                        // Only re-seek secondary clips if they drift significantly from master clock
                        mp.seekTo(expectedLocalMs)
                    }
                }
            }
        }
        return masterClockSampleMs
    }

    private fun getOrCreateEntry(clip: TimelineClip, path: String): PlayerEntry? {
        val existing = entries[clip.id]
        if (existing != null && existing.path == path) return existing
        existing?.let { old ->
            runCatching {
                if (old.player.isPlaying) old.player.pause()
                old.player.release()
            }
        }
        val created = createPlayer(path) ?: run {
            failedPaths.add(path)
            return null
        }
        return PlayerEntry(player = created, path = path).also { entries[clip.id] = it }
    }

    private fun computeEffectiveVolume(
        clip: TimelineClip,
        playheadMs: Long,
        anyDialogueActive: Boolean
    ): Float {
        var vol = clip.volume.coerceIn(0f, 1.5f)
        val localMs = (playheadMs - clip.startTimeMs).coerceAtLeast(0L)
        val remainMs = (clip.endTimeMs - playheadMs).coerceAtLeast(0L)

        if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) {
            vol *= (localMs.toFloat() / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
        }
        if (clip.fadeOutMs > 0L && remainMs < clip.fadeOutMs) {
            vol *= (remainMs.toFloat() / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
        }

        val autoDuck = clip.effects.firstOrNull { it.enabled && it.type == EffectType.AUTO_DUCK }
        if (autoDuck != null && anyDialogueActive) {
            vol *= (1f - autoDuck.intensity * 0.7f).coerceIn(0.1f, 1f)
        }

        val eqFactor = (1f + (clip.eqLowDb + clip.eqMidDb + clip.eqHighDb) / 48f).coerceIn(0.5f, 1.5f)
        return (vol * eqFactor).coerceIn(0f, 1f)
    }

    private fun createPlayer(path: String): MediaPlayer? {
        return runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setOnErrorListener { _, _, _ ->
                    failedPaths.add(path)
                    true
                }
                setDataSource(path)
                prepare()
            }
        }.getOrNull()
    }

    fun pauseAll() {
        audioExecutor.execute { pauseAllInternal() }
    }

    private fun pauseAllInternal() {
        entries.values.forEach { entry ->
            runCatching {
                if (entry.player.isPlaying) entry.player.pause()
            }
        }
    }

    fun releaseAll() {
        audioExecutor.execute {
            entries.values.forEach { entry ->
                runCatching {
                    if (entry.player.isPlaying) entry.player.pause()
                    entry.player.release()
                }
            }
            entries.clear()
        }
        audioExecutor.shutdown()
    }
}
