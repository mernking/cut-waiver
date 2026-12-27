package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Process
import com.example.model.EffectType
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Real-Time Stereo PCM Audio Mixer & Master Clock Engine.
 *
 * - Runs on a dedicated URGENT_AUDIO render loop isolated from UI & command execution.
 * - Parallel multi-thread decode pool (up to 3 concurrent tracks) caches 44.1kHz stereo PCM
 *   (WAV zero-codec fast path + MediaCodec resampler + content:// URI fallback).
 * - Mixes all unmuted active tracks simultaneously with per-clip & per-track Stereo Pan,
 *   19 DSP effects, 3-band EQ, Fades, Auto-Duck, Speed, Pitch, and Audio Transitions.
 */
class AudioPlaybackEngine {

    companion object {
        const val MIX_SAMPLE_RATE = 44100
        const val MIX_CHUNK_FRAMES = 882 // 20ms latency chunk
        const val WINDOW_SECONDS = 30
        const val WINDOW_MS = WINDOW_SECONDS * 1000L
        const val WINDOW_PREFETCH_LOOKAHEAD_MS = 8_000L
        const val MAX_WINDOW_CHUNKS = 32 // ~169 MB max across all tracks (30s stereo PCM16 * 32)

        internal fun windowIndexForMs(sourceMs: Long): Int =
            (sourceMs.coerceAtLeast(0L) / WINDOW_MS).toInt()

        internal fun windowStartMs(windowIndex: Int): Long =
            windowIndex.coerceAtLeast(0).toLong() * WINDOW_MS

        internal fun windowCacheKey(uri: String, windowIndex: Int): String =
            "$uri#w${windowIndex.coerceAtLeast(0)}"
    }

    data class AudioMeterSnapshot(
        val trackLevels: Map<String, Pair<Float, Float>> = emptyMap(),
        val masterL: Float = 0f,
        val masterR: Float = 0f,
        val masterLufs: Float = -60f
    )

    private data class DecodedPcmAudio(
        val cacheKey: String,
        val stereoShorts: ShortArray, // interleaved stereo PCM16 at MIX_SAMPLE_RATE
        val frameCount: Int,
        val startFrameOffset: Long = 0L
    )

    private class ActiveClipMixerState(
        val chain: DspAudioEngine.ClipDspChain = DspAudioEngine.ClipDspChain(MIX_SAMPLE_RATE),
        var srcFrameCursor: Double = 0.0,
        var lastSyncedTimelineMs: Long = -1L
    )

    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val audioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
            runnable.run()
        }, "CutWeaver-AudioCtrl")
    }

    private val decodeExecutor = Executors.newFixedThreadPool(3) { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
            runnable.run()
        }, "CutWeaver-AudioDecode")
    }

    val audioDispatcher: CoroutineDispatcher = audioExecutor.asCoroutineDispatcher()

    private val pcmCacheLock = Any()
    private val pcmCache = object : LinkedHashMap<String, DecodedPcmAudio>(MAX_WINDOW_CHUNKS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DecodedPcmAudio>?): Boolean {
            return size > MAX_WINDOW_CHUNKS
        }
    }
    private val decodingKeys = ConcurrentHashMap.newKeySet<String>()
    private val failCounts = ConcurrentHashMap<String, Int>()
    private val clipStates = ConcurrentHashMap<String, ActiveClipMixerState>()
    private val audioTrackLock = Any()

    @Volatile private var latestProject: GradenProject? = null
    @Volatile private var latestSoloClipId: String? = null
    @Volatile private var isPlayingFlag = false
    @Volatile private var currentMixTimelineMs: Double = 0.0
    @Volatile private var anchorTimelineMs: Long = 0L
    @Volatile private var anchorHeadFrames: Long = 0L
    @Volatile private var masterClockTimelineMs: Long = 0L
    @Volatile private var masterClockWallMs: Long = 0L

    private var audioTrack: AudioTrack? = null
    private val mixThreadActive = AtomicBoolean(false)
    private val clipBuf = FloatArray(MIX_CHUNK_FRAMES * 2)
    private val mixBuf = FloatArray(MIX_CHUNK_FRAMES * 2)
    private val outShortBuf = ShortArray(MIX_CHUNK_FRAMES * 2)
    private var meterEmitCounter = 0

    private val _meterSnapshot = MutableStateFlow(AudioMeterSnapshot())
    val meterSnapshot: StateFlow<AudioMeterSnapshot> = _meterSnapshot.asStateFlow()

    /**
     * Pre-warms initial 30s PCM window for imported/opened project audio clips before the user hits Play.
     */
    fun prefetchAudioUris(uris: List<String>) {
        uris.asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_WINDOW_CHUNKS)
            .forEach { enqueueDecodeIfNeeded(it, 0) }
    }

    /**
     * Enqueues initial 30s PCM windows for up to [MAX_WINDOW_CHUNKS] URIs and suspends until ready
     * (or fail-capped) so hitting Play outputs active tracks immediately with zero decode drop-in delay.
     */
    suspend fun awaitPrefetchAudioUris(uris: List<String>, timeoutMs: Long = 10_000L) {
        val clean = uris.asSequence().filter { it.isNotBlank() }.distinct().take(MAX_WINDOW_CHUNKS).toList()
        if (clean.isEmpty()) return
        val keys = clean.map { it to windowCacheKey(it, 0) }
        keys.forEach { (uri, _) -> enqueueDecodeIfNeeded(uri, 0) }
        val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val allDone = keys.all { (_, key) ->
                val cached = synchronized(pcmCacheLock) { pcmCache.containsKey(key) }
                val failed = (failCounts[key] ?: 0) >= 3
                val active = decodingKeys.contains(key)
                cached || failed || !active
            }
            if (allDone) break
            kotlinx.coroutines.delay(35L)
        }
    }

    /**
     * Non-blocking lock-free master clock reader so the ViewModel playback loop never stalls behind blocking AudioTrack.write().
     */
    fun sampleMasterClockNow(project: GradenProject? = null, soloClipId: String? = null): Long? {
        if (project != null) latestProject = project
        if (soloClipId != null) latestSoloClipId = soloClipId
        if (!isPlayingFlag) return null
        val baseHead = anchorHeadFrames
        val playedFrames = (readSafeHeadFrames() - baseHead).coerceAtLeast(0L)
        if (playedFrames > 0L) {
            return anchorTimelineMs + (playedFrames * 1000L / MIX_SAMPLE_RATE)
        }
        // AudioTrack can take a short moment to present its first buffer. Hold the timeline at
        // the playhead until the hardware confirms that samples have actually left the device.
        return anchorTimelineMs
    }

    suspend fun syncAndSampleMasterClock(
        project: GradenProject,
        expectedPlayheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String? = null,
        forceSeek: Boolean = false
    ): Long? {
        if (isPlaying && !forceSeek && isPlayingFlag) {
            return sampleMasterClockNow(project, soloClipId)
        }
        return withContext(audioDispatcher) {
            syncInternal(project, expectedPlayheadMs, isPlaying, soloClipId, forceSeek)
        }
    }

    fun syncPlayback(
        project: GradenProject,
        playheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String? = null,
        forceSeek: Boolean = false
    ) {
        audioExecutor.execute {
            syncInternal(project, playheadMs, isPlaying, soloClipId, forceSeek)
        }
    }

    private fun syncInternal(
        project: GradenProject,
        playheadMs: Long,
        isPlaying: Boolean,
        soloClipId: String?,
        forceSeek: Boolean
    ): Long? {
        latestProject = project
        latestSoloClipId = soloClipId

        // Trigger async lookahead decode for any clips within 8s of playhead
        prefetchNearbyAudio(project, playheadMs)

        if (!isPlaying) {
            if (isPlayingFlag) pauseAllInternal()
            currentMixTimelineMs = playheadMs.toDouble()
            masterClockTimelineMs = playheadMs
            masterClockWallMs = 0L
            return null
        }

        ensureAudioTrackStarted()
        val wasStopped = !isPlayingFlag
        isPlayingFlag = true

        if (wasStopped || forceSeek || abs(currentMixTimelineMs - playheadMs.toDouble()) > 450.0) {
            failCounts.clear()
            if (forceSeek) {
                synchronized(audioTrackLock) {
                    runCatching {
                        audioTrack?.let { t ->
                            t.pause()
                            t.flush()
                            t.play()
                        }
                    }
                }
            }
            currentMixTimelineMs = playheadMs.toDouble()
            anchorTimelineMs = playheadMs
            anchorHeadFrames = readSafeHeadFrames()
            masterClockTimelineMs = playheadMs
            masterClockWallMs = android.os.SystemClock.elapsedRealtime()
            clipStates.values.forEach { state ->
                state.chain.reset()
                state.lastSyncedTimelineMs = -1L
            }
        }

        // Start dedicated urgent-audio writer thread isolated from audioExecutor command queue
        startMixThreadIfNeeded()

        return sampleMasterClockNow() ?: currentMixTimelineMs.toLong()
    }

    private fun startMixThreadIfNeeded() {
        if (mixThreadActive.compareAndSet(false, true)) {
            Thread({
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
                try {
                    while (isPlayingFlag) {
                        val project = latestProject
                        if (project != null) {
                            renderOneChunk(project, latestSoloClipId)
                        } else {
                            runCatching { Thread.sleep(15L) }
                        }
                    }
                } finally {
                    mixThreadActive.set(false)
                    if (isPlayingFlag) {
                        startMixThreadIfNeeded()
                    }
                }
            }, "CutWeaver-AudioMaster").apply {
                priority = Thread.MAX_PRIORITY
                isDaemon = true
                start()
            }
        }
    }

    private fun renderOneChunk(project: GradenProject, soloClipId: String?) {
        val track = synchronized(audioTrackLock) { audioTrack } ?: run {
            runCatching { Thread.sleep(20L) }
            return
        }
        val chunkTimelineStartMs = currentMixTimelineMs
        val chunkDurationMs = (MIX_CHUNK_FRAMES * 1000.0) / MIX_SAMPLE_RATE
        val chunkTimelineEndMs = chunkTimelineStartMs + chunkDurationMs
        val chunkTimelineMidMs = (chunkTimelineStartMs + chunkDurationMs * 0.5).toLong()

        val trackMap = project.tracks.associateBy { it.id }
        val anyTrackSolo = project.tracks.any { it.isSolo }
        val linkedAudioGroupIds = project.clips
            .asSequence()
            .filter { it.type == MediaType.AUDIO && !it.linkedGroupId.isNullOrBlank() }
            .mapNotNull { it.linkedGroupId }
            .toHashSet()
        val linkedVideoClipByGroupId = project.clips
            .asSequence()
            .filter { it.type == MediaType.VIDEO && !it.linkedGroupId.isNullOrBlank() }
            .associateBy { it.linkedGroupId!! }

        val activeClips = project.clips.filter { clip ->
            val tr = trackMap[clip.trackId]
            val ownsAudio = clip.type == MediaType.AUDIO ||
                (clip.type == MediaType.VIDEO && (clip.linkedGroupId == null || clip.linkedGroupId !in linkedAudioGroupIds))
            val hasAudio = clip.uriString.isNotBlank() && ownsAudio
            val linkedVClip = clip.linkedGroupId?.let { linkedVideoClipByGroupId[it] }
            val linkedVTrack = linkedVClip?.let { trackMap[it.trackId] }
            val isMutedByTrack = tr?.isMuted == true || (clip.type == MediaType.AUDIO && linkedVTrack?.isMuted == true)
            val blockedByTrackSolo = anyTrackSolo && (tr?.isSolo != true) && (linkedVTrack?.isSolo != true)
            val blockedBySolo = soloClipId != null && clip.id != soloClipId
            val overlapsChunk = chunkTimelineEndMs > clip.startTimeMs.toDouble() && chunkTimelineStartMs < clip.endTimeMs.toDouble()
            hasAudio && overlapsChunk && !clip.muted && !isMutedByTrack && !blockedByTrackSolo && !blockedBySolo
        }

        val keepIds = activeClips.map { it.id }.toSet()
        clipStates.keys.filter { it !in keepIds }.forEach { clipStates.remove(it) }

        mixBuf.fill(0f)

        val anyDialogueActive = activeClips.any { c ->
            c.effects.any { it.enabled && it.type == EffectType.VOICE_ISOLATION }
        }
        val trackPeakMap = HashMap<String, Pair<Float, Float>>()
        val frameMsStep = 1000.0 / MIX_SAMPLE_RATE

        for (clip in activeClips) {
            val state = clipStates.getOrPut(clip.id) { ActiveClipMixerState() }
            val speed = clip.speed.coerceIn(0.25f, 2.5f)
            val normPos = ((chunkTimelineStartMs - clip.startTimeMs) / clip.durationMs.coerceAtLeast(1L).toDouble())
                .toFloat().coerceIn(0f, 1f)
            val effectiveSpeed = if (clip.speedCurveEnabled) {
                TransformMath.instantaneousSpeedMultiplier(clip, normPos).coerceIn(0.05f, 4.0f)
            } else speed
            val pitchMult = 2.0.pow((clip.pitchSemitones / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            val stepPerMixSample = effectiveSpeed * pitchMult

            val clipLocalMsAtStart = (chunkTimelineStartMs - clip.startTimeMs).coerceAtLeast(0.0)
            val expectedSrcMs = if (clip.speedCurveEnabled) {
                TransformMath.computeSourceFrameMs(clip, chunkTimelineStartMs.toLong()).toDouble()
            } else {
                clip.trimStartMs + (chunkTimelineStartMs - clip.startTimeMs) * speed
            }
            val expectedSrcFrame = (expectedSrcMs * MIX_SAMPLE_RATE) / 1000.0
            val winIdx = windowIndexForMs(expectedSrcMs.toLong())
            val cacheKey = windowCacheKey(clip.uriString, winIdx)
            val nextWinIdx = winIdx + 1
            val nextCacheKey = windowCacheKey(clip.uriString, nextWinIdx)

            val (decoded, nextDecoded) = synchronized(pcmCacheLock) {
                pcmCache[cacheKey] to pcmCache[nextCacheKey]
            }
            if (decoded == null) {
                enqueueDecodeIfNeeded(clip.uriString, winIdx)
                continue
            }
            // Proactively decode next 30s window before playhead crosses boundary.
            val msIntoWindow = expectedSrcMs - windowStartMs(winIdx).toDouble()
            if (nextDecoded == null && msIntoWindow >= (WINDOW_MS - WINDOW_PREFETCH_LOOKAHEAD_MS).toDouble()) {
                enqueueDecodeIfNeeded(clip.uriString, nextWinIdx)
            }
            if (decoded.frameCount <= 0) continue

            if (state.lastSyncedTimelineMs < 0L || abs(state.srcFrameCursor - expectedSrcFrame) > MIX_SAMPLE_RATE * 0.08) {
                state.srcFrameCursor = expectedSrcFrame
            }
            state.lastSyncedTimelineMs = chunkTimelineMidMs

            val maxSourceFrame = if (clip.speedCurveEnabled) {
                Double.MAX_VALUE
            } else {
                ((clip.trimStartMs + (clip.durationMs * speed).toDouble()) * MIX_SAMPLE_RATE / 1000.0)
                    .coerceAtLeast(0.0)
            }

            var cursor = state.srcFrameCursor
            val pcm = decoded.stereoShorts
            val baseOffset = decoded.startFrameOffset
            val maxIdx = (decoded.frameCount - 1).coerceAtLeast(0)
            val nextPcm = nextDecoded?.stereoShorts
            val nextOffset = nextDecoded?.startFrameOffset ?: 0L
            val nextMaxIdx = ((nextDecoded?.frameCount ?: 0) - 1).coerceAtLeast(0)

            for (f in 0 until MIX_CHUNK_FRAMES) {
                val frameTimelineMs = chunkTimelineStartMs + f * frameMsStep
                val insideClipSpan = frameTimelineMs >= clip.startTimeMs.toDouble() && frameTimelineMs < clip.endTimeMs.toDouble()
                if (!insideClipSpan || cursor < 0.0 || cursor >= maxSourceFrame) {
                    clipBuf[f * 2] = 0f
                    clipBuf[f * 2 + 1] = 0f
                } else {
                    val localCursor = cursor - baseOffset
                    if (localCursor >= 0.0 && localCursor < decoded.frameCount) {
                        val i0 = localCursor.toInt().coerceIn(0, maxIdx)
                        val i1 = (i0 + 1).coerceAtMost(maxIdx)
                        val frac = (localCursor - i0).toFloat()
                        val l0 = pcm[i0 * 2].toFloat() / 32768f
                        val r0 = pcm[i0 * 2 + 1].toFloat() / 32768f
                        val l1 = pcm[i1 * 2].toFloat() / 32768f
                        val r1 = pcm[i1 * 2 + 1].toFloat() / 32768f
                        clipBuf[f * 2] = l0 + (l1 - l0) * frac
                        clipBuf[f * 2 + 1] = r0 + (r1 - r0) * frac
                    } else if (nextPcm != null && nextDecoded != null && nextDecoded.frameCount > 0) {
                        val nCursor = cursor - nextOffset
                        if (nCursor >= 0.0 && nCursor < nextDecoded.frameCount) {
                            val i0 = nCursor.toInt().coerceIn(0, nextMaxIdx)
                            val i1 = (i0 + 1).coerceAtMost(nextMaxIdx)
                            val frac = (nCursor - i0).toFloat()
                            val l0 = nextPcm[i0 * 2].toFloat() / 32768f
                            val r0 = nextPcm[i0 * 2 + 1].toFloat() / 32768f
                            val l1 = nextPcm[i1 * 2].toFloat() / 32768f
                            val r1 = nextPcm[i1 * 2 + 1].toFloat() / 32768f
                            clipBuf[f * 2] = l0 + (l1 - l0) * frac
                            clipBuf[f * 2 + 1] = r0 + (r1 - r0) * frac
                        } else {
                            clipBuf[f * 2] = 0f
                            clipBuf[f * 2 + 1] = 0f
                        }
                    } else {
                        clipBuf[f * 2] = 0f
                        clipBuf[f * 2 + 1] = 0f
                    }
                }
                cursor += stepPerMixSample
            }
            state.srcFrameCursor = cursor

            state.chain.processInterleavedStereo(
                samples = clipBuf,
                frameCount = MIX_CHUNK_FRAMES,
                clip = clip,
                clipLocalStartMs = clipLocalMsAtStart.toLong(),
                anyDialogueActive = anyDialogueActive
            )

            // Apply per-clip Stereo Pan + Fairlight track fader & constant-power pan
            val tr = trackMap[clip.trackId]
            val linkedVTrack = if (clip.type == MediaType.AUDIO && !clip.linkedGroupId.isNullOrBlank()) {
                linkedVideoClipByGroupId[clip.linkedGroupId]?.let { trackMap[it.trackId] }
            } else null
            val linkedVol = linkedVTrack?.volume?.coerceIn(0f, 2.5f) ?: 1f
            val trVol = (tr?.volume ?: 1f).coerceIn(0f, 2.5f) * linkedVol
            val combinedPan = (clip.pan + (tr?.pan ?: 0f)).coerceIn(-1f, 1f)
            val panAngle = (combinedPan + 1f) * (PI * 0.25)
            val gainL = trVol * cos(panAngle).toFloat() * 1.4142135f
            val gainR = trVol * sin(panAngle).toFloat() * 1.4142135f

            var trPeakL = trackPeakMap[clip.trackId]?.first ?: 0f
            var trPeakR = trackPeakMap[clip.trackId]?.second ?: 0f
            for (f in 0 until MIX_CHUNK_FRAMES) {
                val sl = clipBuf[f * 2] * gainL
                val sr = clipBuf[f * 2 + 1] * gainR
                trPeakL = max(trPeakL, abs(sl))
                trPeakR = max(trPeakR, abs(sr))
                mixBuf[f * 2] += sl
                mixBuf[f * 2 + 1] += sr
            }
            trackPeakMap[clip.trackId] = trPeakL.coerceIn(0f, 1.2f) to trPeakR.coerceIn(0f, 1.2f)
        }

        val masterGain = project.masterVolume.coerceIn(0f, 2.5f)
        val ceiling = LoudnessNormalizer.ceilingLinear(project.masterPlatformTarget)
        var masterPeakL = 0f
        var masterPeakR = 0f
        for (f in 0 until MIX_CHUNK_FRAMES) {
            val l = LoudnessNormalizer.applyCeiling(mixBuf[f * 2] * masterGain, ceiling)
            val r = LoudnessNormalizer.applyCeiling(mixBuf[f * 2 + 1] * masterGain, ceiling)
            mixBuf[f * 2] = l
            mixBuf[f * 2 + 1] = r
            masterPeakL = max(masterPeakL, abs(l))
            masterPeakR = max(masterPeakR, abs(r))
            val limL = if (l > 0.92f || l < -0.92f) tanh(l.toDouble()).toFloat() else l
            val limR = if (r > 0.92f || r < -0.92f) tanh(r.toDouble()).toFloat() else r
            outShortBuf[f * 2] = (limL * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            outShortBuf[f * 2 + 1] = (limR * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }

        if (++meterEmitCounter % 3 == 0) {
            val lufs = LoudnessNormalizer.measureApproxLufs(mixBuf, MIX_CHUNK_FRAMES)
            _meterSnapshot.value = AudioMeterSnapshot(
                trackLevels = trackPeakMap,
                masterL = masterPeakL.coerceIn(0f, 1.2f),
                masterR = masterPeakR.coerceIn(0f, 1.2f),
                masterLufs = lufs
            )
        }

        val written = if (isPlayingFlag) {
            runCatching {
                track.write(outShortBuf, 0, outShortBuf.size, AudioTrack.WRITE_BLOCKING)
            }.getOrDefault(0)
        } else 0

        if (written <= 0) {
            runCatching { Thread.sleep(20L) }
        }
        currentMixTimelineMs += chunkDurationMs
        masterClockTimelineMs = currentMixTimelineMs.toLong()
        masterClockWallMs = android.os.SystemClock.elapsedRealtime()
        if (meterEmitCounter % 12 == 0) {
            prefetchNearbyAudio(project, masterClockTimelineMs)
        }
    }

    private fun prefetchNearbyAudio(project: GradenProject, playheadMs: Long) {
        val lookaheadEnd = playheadMs + WINDOW_PREFETCH_LOOKAHEAD_MS
        project.clips
            .filter {
                (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) &&
                    !it.muted &&
                    it.uriString.isNotBlank() &&
                    it.endTimeMs >= playheadMs &&
                    it.startTimeMs <= lookaheadEnd
            }
            .forEach { clip ->
                val sampleTimelineMs = maxOf(playheadMs, clip.startTimeMs)
                val speed = clip.speed.coerceIn(0.25f, 2.5f)
                val srcMs = if (clip.speedCurveEnabled) {
                    TransformMath.computeSourceFrameMs(clip, sampleTimelineMs)
                } else {
                    (clip.trimStartMs + ((sampleTimelineMs - clip.startTimeMs) * speed).toLong()).coerceAtLeast(0L)
                }
                val winIdx = windowIndexForMs(srcMs)
                enqueueDecodeIfNeeded(clip.uriString, winIdx)
                val msIntoWindow = srcMs - windowStartMs(winIdx)
                if (msIntoWindow >= WINDOW_MS - WINDOW_PREFETCH_LOOKAHEAD_MS) {
                    enqueueDecodeIfNeeded(clip.uriString, winIdx + 1)
                }
            }
    }

    private fun enqueueDecodeIfNeeded(uriString: String, windowIndex: Int) {
        val safeWin = windowIndex.coerceAtLeast(0)
        val cacheKey = windowCacheKey(uriString, safeWin)
        val alreadyCached = synchronized(pcmCacheLock) { pcmCache.containsKey(cacheKey) }
        val fails = failCounts[cacheKey] ?: 0
        if (alreadyCached || fails >= 3 || !decodingKeys.add(cacheKey)) return
        val winStartMs = windowStartMs(safeWin)
        decodeExecutor.execute {
            try {
                val parsed = Uri.parse(uriString)
                val file = parsed.path?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
                val decoded = when {
                    file != null && file.extension.equals("wav", ignoreCase = true) ->
                        decodeWavFileWindow(cacheKey, file, winStartMs)
                            ?: decodeWithMediaCodec(cacheKey, file, parsed, winStartMs)
                    file != null ->
                        decodeWithMediaCodec(cacheKey, file, parsed, winStartMs)
                    uriString.startsWith("content://") ->
                        decodeWithMediaCodec(cacheKey, null, parsed, winStartMs)
                    else -> null
                }
                if (decoded != null && decoded.frameCount > 0) {
                    synchronized(pcmCacheLock) { pcmCache[cacheKey] = decoded }
                    failCounts.remove(cacheKey)
                } else {
                    failCounts[cacheKey] = (failCounts[cacheKey] ?: 0) + 1
                }
            } catch (_: Throwable) {
                failCounts[cacheKey] = (failCounts[cacheKey] ?: 0) + 1
            } finally {
                decodingKeys.remove(cacheKey)
            }
        }
    }

    private fun decodeWavFileWindow(cacheKey: String, file: File, windowStartMs: Long): DecodedPcmAudio? {
        return runCatching {
            java.io.FileInputStream(file).use { fis ->
                val header = ByteArray(12)
                if (fis.read(header) < 12) return null
                if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WAVE") return null

                var audioFormatCode = 1
                var channels = 2
                var sampleRate = MIX_SAMPLE_RATE
                var bitsPerSample = 16
                var dataBytesRemaining = 0L
                val chunkHeader = ByteArray(8)
                while (fis.read(chunkHeader) == 8) {
                    val id = String(chunkHeader, 0, 4)
                    val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (id == "fmt ") {
                        val fmt = ByteArray(size.toInt().coerceIn(16, 256))
                        if (fis.read(fmt) < 16) return null
                        val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        audioFormatCode = bb.short.toInt() and 0xFFFF
                        channels = bb.short.toInt().coerceIn(1, 8)
                        sampleRate = bb.int.coerceAtLeast(8000)
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt().coerceIn(8, 32)
                        val extra = size - fmt.size
                        if (extra > 0) skipFully(fis, extra)
                    } else if (id == "data") {
                        dataBytesRemaining = size
                        break
                    } else if (size > 0) {
                        skipFully(fis, size + (size and 1L))
                    }
                }
                if (dataBytesRemaining <= 0L) return null
                val pcmEncoding = when {
                    audioFormatCode == 3 && bitsPerSample == 32 -> AudioFormat.ENCODING_PCM_FLOAT
                    bitsPerSample == 8 -> AudioFormat.ENCODING_PCM_8BIT
                    bitsPerSample == 16 -> AudioFormat.ENCODING_PCM_16BIT
                    bitsPerSample == 24 -> 21
                    bitsPerSample == 32 -> 22
                    else -> return null
                }
                val bytesPerSample = AudioDecoderSupport.bytesPerSampleForEncoding(pcmEncoding)
                val frameBytes = channels * bytesPerSample
                val skipFrames = (windowStartMs.coerceAtLeast(0L) * sampleRate) / 1000L
                val skipBytes = skipFrames * frameBytes
                if (skipBytes >= dataBytesRemaining) return null
                if (skipBytes > 0L) {
                    val skipped = skipFully(fis, skipBytes)
                    dataBytesRemaining = (dataBytesRemaining - skipped).coerceAtLeast(0L)
                }
                if (dataBytesRemaining <= 0L) return null

                val resampler = AudioDecoderSupport.SlabbedStereoResampler(MIX_SAMPLE_RATE, WINDOW_SECONDS)
                val ioBuf = ByteArray(((32 * 1024) / frameBytes).coerceAtLeast(1) * frameBytes)
                val bb = ByteBuffer.wrap(ioBuf).order(ByteOrder.LITTLE_ENDIAN)
                var leftover = 0
                var bytesLeft = dataBytesRemaining
                while (bytesLeft > 0L && !resampler.isFull) {
                    val toRead = minOf((ioBuf.size - leftover).toLong(), bytesLeft).toInt()
                    if (toRead <= 0) break
                    val read = fis.read(ioBuf, leftover, toRead)
                    if (read <= 0) break
                    bytesLeft -= read
                    val total = leftover + read
                    val usable = (total / frameBytes) * frameBytes
                    if (usable > 0) {
                        resampler.pushPcmBuffer(bb, 0, usable, channels, sampleRate, pcmEncoding)
                    }
                    leftover = total - usable
                    if (leftover > 0) {
                        System.arraycopy(ioBuf, usable, ioBuf, 0, leftover)
                    }
                }
                val stereo = resampler.buildInterleavedStereo()
                if (stereo.isEmpty()) null else DecodedPcmAudio(
                    cacheKey = cacheKey,
                    stereoShorts = stereo,
                    frameCount = stereo.size / 2,
                    startFrameOffset = (windowStartMs.coerceAtLeast(0L) * MIX_SAMPLE_RATE) / 1000L
                )
            }
        }.getOrNull()
    }

    private fun skipFully(fis: java.io.FileInputStream, bytesToSkip: Long): Long {
        var remaining = bytesToSkip
        var total = 0L
        while (remaining > 0L) {
            val s = fis.skip(remaining)
            if (s > 0L) {
                remaining -= s
                total += s
            } else {
                if (fis.read() < 0) break
                remaining--
                total++
            }
        }
        return total
    }

    private fun decodeWithMediaCodec(
        cacheKey: String,
        file: File?,
        uri: Uri,
        windowStartMs: Long
    ): DecodedPcmAudio? {
        val ctx = appContext
        val platformDecoded = decodeUsingExtractor(
            cacheKey = cacheKey,
            extractor = AudioDecoderSupport.openPlatformExtractor(file, uri, ctx),
            windowStartMs = windowStartMs
        )
        if (platformDecoded != null && platformDecoded.frameCount > 0) return platformDecoded
        return decodeUsingExtractor(
            cacheKey = cacheKey,
            extractor = AudioDecoderSupport.openMedia3Extractor(file, uri, ctx),
            windowStartMs = windowStartMs
        )
    }

    private fun decodeUsingExtractor(
        cacheKey: String,
        extractor: AudioContainerExtractor?,
        windowStartMs: Long
    ): DecodedPcmAudio? {
        if (extractor == null) return null
        var codec: MediaCodec? = null
        return try {
            val (_, format) = AudioDecoderSupport.selectFirstAudioTrack(extractor) ?: return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else MIX_SAMPLE_RATE
            var encoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else AudioFormat.ENCODING_PCM_16BIT

            val windowStartUs = windowStartMs.coerceAtLeast(0L) * 1000L
            if (windowStartUs > 0L) {
                extractor.seekTo(windowStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val resampler = AudioDecoderSupport.SlabbedStereoResampler(MIX_SAMPLE_RATE, WINDOW_SECONDS)
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var idle = 0

            while (!outDone && !resampler.isFull && idle < 180) {
                var progressed = false
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                            progressed = true
                        }
                    }
                }
                while (!resampler.isFull) {
                    val outIdx = codec.dequeueOutputBuffer(info, if (progressed) 1_000L else 8_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            encoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        progressed = true
                    } else if (outIdx >= 0) {
                        progressed = true
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val sampleBytes = AudioDecoderSupport.bytesPerSampleForEncoding(encoding)
                            val frameBytes = channels * sampleBytes
                            val bufFrames = info.size / frameBytes
                            val bufDurationUs = if (bufFrames > 0) (bufFrames * 1_000_000L) / sampleRate else 0L
                            val bufEndUs = info.presentationTimeUs + bufDurationUs
                            if (windowStartUs == 0L || bufEndUs > windowStartUs) {
                                var skipBytes = 0
                                if (windowStartUs > 0L && info.presentationTimeUs < windowStartUs && bufFrames > 0) {
                                    val skipUs = windowStartUs - info.presentationTimeUs
                                    val skipFrames = ((skipUs * sampleRate) / 1_000_000L).toInt().coerceIn(0, bufFrames)
                                    skipBytes = skipFrames * frameBytes
                                }
                                val usableSize = info.size - skipBytes
                                if (usableSize > 0) {
                                    resampler.pushPcmBuffer(
                                        buf = outBuf,
                                        byteOffset = info.offset + skipBytes,
                                        byteSize = usableSize,
                                        channels = channels,
                                        srcRate = sampleRate,
                                        pcmEncoding = encoding
                                    )
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outDone = true
                            break
                        }
                    } else {
                        break
                    }
                }
                if (progressed) idle = 0 else idle++
            }

            val stereo = resampler.buildInterleavedStereo()
            if (stereo.isEmpty()) null else DecodedPcmAudio(
                cacheKey = cacheKey,
                stereoShorts = stereo,
                frameCount = stereo.size / 2,
                startFrameOffset = (windowStartMs.coerceAtLeast(0L) * MIX_SAMPLE_RATE) / 1000L
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun resampleStereoShorts(
        src: ShortArray,
        srcFrames: Int,
        srcRate: Int,
        dstRate: Int,
        maxDstFrames: Int
    ): ShortArray {
        if (srcFrames <= 0) return ShortArray(0)
        if (srcRate == dstRate) return src.copyOf(srcFrames * 2)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstFrames = ((srcFrames.toDouble() / ratio).toInt()).coerceIn(1, maxDstFrames)
        val out = ShortArray(dstFrames * 2)
        val maxSrcIdx = (srcFrames - 1).coerceAtLeast(0)
        for (i in 0 until dstFrames) {
            val srcPos = i * ratio
            val i0 = srcPos.toInt().coerceIn(0, maxSrcIdx)
            val i1 = (i0 + 1).coerceAtMost(maxSrcIdx)
            val frac = (srcPos - i0).toFloat()
            val l = src[i0 * 2] + (src[i1 * 2] - src[i0 * 2]) * frac
            val r = src[i0 * 2 + 1] + (src[i1 * 2 + 1] - src[i0 * 2 + 1]) * frac
            out[i * 2] = l.toInt().coerceIn(-32768, 32767).toShort()
            out[i * 2 + 1] = r.toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    private fun ensureAudioTrackStarted() {
        synchronized(audioTrackLock) {
            val existing = audioTrack
            if (existing != null) {
                runCatching {
                    if (existing.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        existing.play()
                    }
                }
                return
            }
            runCatching {
                val minBuf = AudioTrack.getMinBufferSize(
                    MIX_SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(MIX_CHUNK_FRAMES * 4 * 2)

                val created = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(MIX_SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 4)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                created.play()
                audioTrack = created
            }
        }
    }

    private fun readSafeHeadFrames(): Long {
        val t = synchronized(audioTrackLock) { audioTrack } ?: return 0L
        return runCatching { t.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
    }

    fun pauseAll() {
        isPlayingFlag = false
        audioExecutor.execute { pauseAllInternal() }
    }

    private fun pauseAllInternal() {
        isPlayingFlag = false
        _meterSnapshot.value = AudioMeterSnapshot()
        synchronized(audioTrackLock) {
            runCatching {
                audioTrack?.let {
                    if (it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        it.pause()
                        it.flush()
                    }
                }
            }
        }
        clipStates.values.forEach { it.chain.reset() }
    }

    fun releaseAll() {
        isPlayingFlag = false
        masterClockWallMs = 0L
        audioExecutor.execute {
            synchronized(audioTrackLock) {
                runCatching {
                    audioTrack?.stop()
                    audioTrack?.release()
                }
                audioTrack = null
            }
            clipStates.clear()
        }
        synchronized(pcmCacheLock) { pcmCache.clear() }
        audioExecutor.shutdown()
        decodeExecutor.shutdown()
    }
}
