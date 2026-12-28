package com.example.engine

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.mutableStateMapOf
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ScrubbingModeParameters
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Graden-style persistent lane playback.
 *
 * One [LanePlayer] exists per timeline track. Each lane owns two ExoPlayers: one is on screen,
 * the other parks/pre-rolls the next clip on the same lane. Media items are clipped to the
 * clip trim range, so ExoPlayer positions are source-relative to the clip start. Sound is
 * processed inside each player by [LaneSoundProcessor], which reuses the existing
 * [DspAudioEngine.ClipDspChain]. The timeline clock is advanced by the ViewModel from the
 * display frame; lanes correct drift with small speed changes and only seek when far away.
 */
@OptIn(UnstableApi::class)
class LayerPlaybackEngine(context: Context) {
    companion object {
        const val MAX_ACTIVE_VIDEO_LANES = 8
        const val MAX_ACTIVE_AUDIO_LANES = 16
        const val LANE_LOOKAHEAD_MS = 3500L
        const val SFX_PREROLL_UNMUTE_MS = 25L
        const val AUDIO_START_LEAD_MS = 140L
        const val VIDEO_START_LEAD_MS = 80L

        internal data class LaneBufferConfig(
            val minBufferMs: Int,
            val maxBufferMs: Int,
            val bufferForPlaybackMs: Int,
            val bufferForPlaybackAfterRebufferMs: Int
        )

        internal fun bufferConfigFor(audioOnly: Boolean): LaneBufferConfig =
            if (audioOnly) {
                LaneBufferConfig(
                    minBufferMs = 1000,
                    maxBufferMs = 4000,
                    bufferForPlaybackMs = 35,
                    bufferForPlaybackAfterRebufferMs = 80
                )
            } else {
                LaneBufferConfig(
                    minBufferMs = 2000,
                    maxBufferMs = 6000,
                    bufferForPlaybackMs = 60,
                    bufferForPlaybackAfterRebufferMs = 120
                )
            }

        internal fun shouldUnmutePrerolledNext(startTimeMs: Long, playheadMs: Long): Boolean =
            (startTimeMs - playheadMs) <= SFX_PREROLL_UNMUTE_MS

        internal fun selectLruEvictionKeys(
            lastUsedTick: Map<String, Long>,
            activeKeys: Set<String>,
            maxAllowed: Int
        ): List<String> {
            if (lastUsedTick.size <= maxAllowed) return emptyList()
            val overflow = lastUsedTick.size - maxAllowed
            return lastUsedTick.entries
                .asSequence()
                .filter { it.key !in activeKeys }
                .sortedBy { it.value }
                .take(overflow)
                .map { it.key }
                .toList()
        }
    }

    private val appContext = context.applicationContext
    private val lanes = HashMap<String, LanePlayer>()
    private val laneLastUsedTick = HashMap<String, Long>()
    private val laneIsAudio = HashMap<String, Boolean>()
    private var laneTick = 0L
    val activeByTrack = mutableStateMapOf<String, Int>()

    private val _meterSnapshot = MutableStateFlow(AudioPlaybackEngine.AudioMeterSnapshot())
    val meterSnapshot: StateFlow<AudioPlaybackEngine.AudioMeterSnapshot> = _meterSnapshot.asStateFlow()
    private val liveTrackPeaks = ConcurrentHashMap<String, Pair<Float, Float>>()
    private val liveTrackRmsSq = ConcurrentHashMap<String, Float>()
    @Volatile private var lastMeterEmitMs = 0L

    private fun recordTrackMeter(trackId: String, peakL: Float, peakR: Float, rmsSq: Float) {
        val prev = liveTrackPeaks[trackId]
        val nextL = max(peakL.coerceIn(0f, 1.2f), (prev?.first ?: 0f) * 0.72f)
        val nextR = max(peakR.coerceIn(0f, 1.2f), (prev?.second ?: 0f) * 0.72f)
        liveTrackPeaks[trackId] = nextL to nextR
        val prevRms = liveTrackRmsSq[trackId] ?: 0f
        liveTrackRmsSq[trackId] = max(rmsSq.coerceIn(0f, 1.44f), prevRms * 0.72f)
        emitMeterSnapshotThrottled(force = false)
    }

    private fun emitMeterSnapshotThrottled(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastMeterEmitMs < 33L) return
        lastMeterEmitMs = now
        if (liveTrackPeaks.isEmpty()) {
            if (_meterSnapshot.value.trackLevels.isNotEmpty() ||
                _meterSnapshot.value.masterL > 0f ||
                _meterSnapshot.value.masterR > 0f
            ) {
                _meterSnapshot.value = AudioPlaybackEngine.AudioMeterSnapshot()
            }
            return
        }
        val levelsCopy = HashMap<String, Pair<Float, Float>>(liveTrackPeaks.size)
        var sumPeakL = 0f
        var sumPeakR = 0f
        var sumRmsSq = 0.0
        for ((id, pair) in liveTrackPeaks) {
            levelsCopy[id] = pair
            sumPeakL += pair.first
            sumPeakR += pair.second
        }
        for ((_, rmsSq) in liveTrackRmsSq) {
            sumRmsSq += rmsSq.toDouble()
        }
        val proj = currentProject
        val ceiling = if (proj != null) {
            LoudnessNormalizer.ceilingLinear(proj.masterPlatformTarget)
        } else 0.98f
        val masterL = LoudnessNormalizer.applyCeiling(sumPeakL, ceiling).coerceIn(0f, 1.2f)
        val masterR = LoudnessNormalizer.applyCeiling(sumPeakR, ceiling).coerceIn(0f, 1.2f)
        val rms = sqrt(sumRmsSq.coerceAtLeast(1e-12))
        val lufs = if (sumRmsSq <= 1e-10) -60f else (-0.691 + 20.0 * log10(rms)).toFloat().coerceIn(-60f, 0f)
        _meterSnapshot.value = AudioPlaybackEngine.AudioMeterSnapshot(
            trackLevels = levelsCopy,
            masterL = masterL,
            masterR = masterR,
            masterLufs = lufs
        )
    }

    private fun clearMeters() {
        liveTrackPeaks.clear()
        liveTrackRmsSq.clear()
        lastMeterEmitMs = 0L
        _meterSnapshot.value = AudioPlaybackEngine.AudioMeterSnapshot()
    }

    var currentProject: GradenProject? = null
        private set

    // Cached per-project index so 60/120 Hz sync ticks avoid re-sorting/allocating every frame.
    private var indexedProjectRef: GradenProject? = null
    private var cachedClipsByTrack: Map<String, List<TimelineClip>> = emptyMap()
    private var cachedTrackById: Map<String, TimelineTrack> = emptyMap()
    private var cachedLinkedAudioGroups: Set<String> = emptySet()
    private var cachedLinkedVideoByGroup: Map<String, TimelineClip> = emptyMap()
    private var cachedAssetById: Map<String, com.example.model.MediaAsset> = emptyMap()
    private var cachedAnyTrackSolo: Boolean = false
    private val sourceCache = HashMap<String, Pair<String, Boolean>>()
    private val missingSourceKeys = HashSet<String>()
    private val itemCache = HashMap<String, LanePlayer.Item>()
    private val itemByClipRef = java.util.IdentityHashMap<TimelineClip, Pair<Int, LanePlayer.Item>>()

    fun invalidateSourceCache() {
        sourceCache.clear()
        missingSourceKeys.clear()
        itemCache.clear()
        itemByClipRef.clear()
    }

    private fun ensureIndex(project: GradenProject) {
        if (indexedProjectRef === project) return
        indexedProjectRef = project
        cachedTrackById = project.tracks.associateBy { it.id }
        cachedAnyTrackSolo = project.tracks.any { it.isSolo }
        cachedAssetById = project.assets.associateBy { it.id }
        cachedLinkedAudioGroups = project.clips
            .asSequence()
            .filter { it.type == MediaType.AUDIO && !it.linkedGroupId.isNullOrBlank() }
            .mapNotNull { it.linkedGroupId }
            .toSet()
        cachedLinkedVideoByGroup = project.clips
            .asSequence()
            .filter { it.type == MediaType.VIDEO && !it.linkedGroupId.isNullOrBlank() }
            .associateBy { it.linkedGroupId!! }
        cachedClipsByTrack = project.clips
            .asSequence()
            .filter {
                when (it.type) {
                    MediaType.VIDEO, MediaType.IMAGE, MediaType.AUDIO -> true
                    else -> false
                }
            }
            .groupBy { it.trackId }
            .mapValues { (_, list) -> list.sortedBy { it.startTimeMs } }
    }

    private fun lane(track: TimelineTrack): LanePlayer {
        laneTick++
        laneLastUsedTick[track.id] = laneTick
        laneIsAudio[track.id] = track.isAudio
        return lanes.getOrPut(track.id) {
            LanePlayer(
                context = appContext,
                audioOnly = track.isAudio,
                onMeter = { pL, pR, rmsSq -> recordTrackMeter(track.id, pL, pR, rmsSq) },
                onActiveChanged = { active -> activeByTrack[track.id] = active }
            ).also { activeByTrack[track.id] = 0 }
        }
    }

    private fun evictIdleLanes(activeVideoIds: Set<String>, activeAudioIds: Set<String>) {
        val videoTicks = laneLastUsedTick.filterKeys { laneIsAudio[it] != true }
        val audioTicks = laneLastUsedTick.filterKeys { laneIsAudio[it] == true }
        val toEvict = selectLruEvictionKeys(videoTicks, activeVideoIds, MAX_ACTIVE_VIDEO_LANES) +
            selectLruEvictionKeys(audioTicks, activeAudioIds, MAX_ACTIVE_AUDIO_LANES)
        for (id in toEvict) {
            lanes.remove(id)?.release()
            laneLastUsedTick.remove(id)
            laneIsAudio.remove(id)
            activeByTrack.remove(id)
        }
    }

    fun laneFor(trackId: String): LanePlayer? = lanes[trackId]

    fun player(trackId: String, slot: Int): ExoPlayer? = lanes[trackId]?.players?.getOrNull(slot)

    /**
     * Reconciles persistent lanes with [project]. Existing players are kept across edits,
     * and players are now allocated lazily near the playhead inside [sync] so 40+ track
     * timelines stay safely within device hardware decoder limits.
     */
    fun setProject(project: GradenProject) {
        if (currentProject === project) return
        currentProject = project
        val ids = project.tracks.map { it.id }.toSet()
        (lanes.keys - ids).toList().forEach { id ->
            lanes.remove(id)?.release()
            laneLastUsedTick.remove(id)
            laneIsAudio.remove(id)
            activeByTrack.remove(id)
        }
    }

    fun releaseUnused(trackIds: Set<String>) {
        (lanes.keys - trackIds).toList().forEach { id ->
            lanes.remove(id)?.release()
            laneLastUsedTick.remove(id)
            laneIsAudio.remove(id)
            activeByTrack.remove(id)
        }
    }

    fun releaseAll() {
        lanes.values.forEach { it.release() }
        lanes.clear()
        laneLastUsedTick.clear()
        laneIsAudio.clear()
        activeByTrack.clear()
        currentProject = null
        indexedProjectRef = null
        clearMeters()
        invalidateSourceCache()
    }

    fun pauseAll() {
        lanes.values.forEach { it.pause() }
        clearMeters()
    }

    /**
     * Frees the parked (non-active) slot of every lane. Called before a proxy job (or an export)
     * so hardware codecs are available: the proxy builder should never lose a codec to a slot
     * that is not on screen.
     */
    fun releaseIdleSlots() {
        lanes.values.forEach { it.releaseIdle() }
    }

    fun readyFor(project: GradenProject, playheadMs: Long): Boolean {
        val prepared = preparedLanes(project, playheadMs)
        if (prepared.isEmpty()) return true
        return prepared.all { (lane, item) -> lane.ready(item) }
    }

    fun clockMs(project: GradenProject, playheadMs: Long): Long? = masterClockMs(project, playheadMs)

    /**
     * Picks the single hardware-timed master lane for [playheadMs]:
     * 1. Active visible video track carrying embedded, unmuted audio (0 ms native A/V sync!).
     * 2. Else active unmuted audio track (audio-first lip sync).
     * 3. Else any active visible video track.
     */
    private fun pickMasterTrackId(project: GradenProject, playheadMs: Long): String? {
        ensureIndex(project)
        val linkedAudioGroups = cachedLinkedAudioGroups
        var firstAudioTrack: String? = null
        var firstVideoTrack: String? = null

        for (track in project.tracks) {
            if (!track.isVisible && !track.isAudio) continue
            val clips = cachedClipsByTrack[track.id].orEmpty()
            val index = laneIndex(clips, playheadMs)
            val current = clips.getOrNull(index)?.takeIf { playheadMs >= it.startTimeMs } ?: continue

            if (!track.isAudio && current.type == MediaType.VIDEO) {
                if (firstVideoTrack == null) firstVideoTrack = track.id
                val detached = !current.linkedGroupId.isNullOrBlank() && current.linkedGroupId in linkedAudioGroups
                if (!detached && !track.isMuted && !current.muted) return track.id
            } else if (track.isAudio && current.type == MediaType.AUDIO && !track.isMuted && !current.muted) {
                if (firstAudioTrack == null) firstAudioTrack = track.id
            }
        }
        return firstAudioTrack ?: firstVideoTrack
    }

    /**
     * Returns the master ExoPlayer's real hardware playback position mapped to timeline ms,
     * or null when no master player is currently playing (e.g. inside a timeline gap).
     */
    fun masterClockMs(project: GradenProject, playheadMs: Long): Long? {
        val masterTrackId = pickMasterTrackId(project, playheadMs) ?: return null
        val lp = lanes[masterTrackId] ?: return null
        val clips = cachedClipsByTrack[masterTrackId].orEmpty()
        val index = laneIndex(clips, playheadMs)
        val current = clips.getOrNull(index)?.takeIf { playheadMs >= it.startTimeMs } ?: return null
        val item = item(current, project, cachedLinkedAudioGroups, null) ?: return null
        return lp.clockOf(item)
    }

    /**
     * Points every lane at [playheadMs]. When [playing] is false this parks/seeks the exact
     * frame; when true it follows the supplied timeline clock. [light] is used while scrubbing
     * so no next clip is parked and paused seeks are not stacked.
     */
    fun sync(
        project: GradenProject,
        playheadMs: Long,
        playing: Boolean,
        exact: Boolean,
        light: Boolean = false,
        soloClipId: String? = null,
        preferredPlayShortSide: Int? = null
    ) {
        setProject(project)
        ensureIndex(project)
        val anyTrackSolo = cachedAnyTrackSolo
        val trackById = cachedTrackById
        val linkedAudioGroups = cachedLinkedAudioGroups
        val linkedVideoByGroup = cachedLinkedVideoByGroup
        val masterTrackId = if (playing) pickMasterTrackId(project, playheadMs) else null
        val activeVideoIds = HashSet<String>()
        val activeAudioIds = HashSet<String>()

        for (track in project.tracks) {
            val clips = cachedClipsByTrack[track.id].orEmpty()
            val index = laneIndex(clips, playheadMs)
            val current = clips.getOrNull(index)?.takeIf { playheadMs >= it.startTimeMs }
            val next = clips.getOrNull(if (current != null) index + 1 else index)
                ?.takeIf { it.startTimeMs > playheadMs && it.startTimeMs - playheadMs <= if (playing) LANE_LOOKAHEAD_MS else 0L }

            val trackNeeded = current != null || next != null
            if (!trackNeeded) {
                lanes[track.id]?.pause()
                liveTrackPeaks.remove(track.id)
                liveTrackRmsSq.remove(track.id)
                continue
            }
            if (!track.isAudio && !track.isVisible && track.id != masterTrackId) {
                lanes[track.id]?.pause()
                liveTrackPeaks.remove(track.id)
                liveTrackRmsSq.remove(track.id)
                continue
            }
            if (track.isAudio) activeAudioIds += track.id else activeVideoIds += track.id

            // Respect hardware decoder ceiling: skip spawning extra inactive video decoders past cap
            val existing = lanes[track.id]
            if (existing == null && !track.isAudio && activeVideoIds.size > MAX_ACTIVE_VIDEO_LANES) {
                continue
            }
            if (existing == null && track.isAudio && activeAudioIds.size > MAX_ACTIVE_AUDIO_LANES) {
                continue
            }

            val lp = lane(track)
            lp.setTrackVolume(track.volume)
            lp.sync(
                current = current?.let { item(it, project, linkedAudioGroups, preferredPlayShortSide) },
                next = next?.let { item(it, project, linkedAudioGroups, preferredPlayShortSide) },
                clockMs = playheadMs,
                playing = playing,
                exact = exact,
                hold = null,
                light = light,
                isMaster = (track.id == masterTrackId)
            )
            val currentSound = current?.let { soundFor(it, track, project, trackById, linkedVideoByGroup, playheadMs, anyTrackSolo, soloClipId, linkedAudioGroups) }
            val nextSound = next?.let { nextClip ->
                if (shouldUnmutePrerolledNext(nextClip.startTimeMs, playheadMs)) {
                    soundFor(nextClip, track, project, trackById, linkedVideoByGroup, playheadMs, anyTrackSolo, soloClipId, linkedAudioGroups)
                } else {
                    LaneSoundNow(gain = 0f, pan = 0f, clip = nextClip, localMs = 0L)
                }
            }
            if (currentSound == null || currentSound.gain <= 0.0001f) {
                liveTrackPeaks.remove(track.id)
                liveTrackRmsSq.remove(track.id)
            }
            lp.setSound(currentSound, current?.pitchSemitones ?: 0f, nextSound, next?.pitchSemitones ?: 0f)
        }
        if (playing) {
            emitMeterSnapshotThrottled(force = false)
        } else {
            clearMeters()
        }
        evictIdleLanes(activeVideoIds, activeAudioIds)
    }

    private fun preparedLanes(project: GradenProject, playheadMs: Long): List<Pair<LanePlayer, LanePlayer.Item>> {
        ensureIndex(project)
        val linkedAudioGroups = cachedLinkedAudioGroups
        val out = ArrayList<Pair<LanePlayer, LanePlayer.Item>>()
        for (track in project.tracks) {
            val lp = lanes[track.id] ?: continue
            val clips = cachedClipsByTrack[track.id].orEmpty()
            val index = laneIndex(clips, playheadMs)
            val current = clips.getOrNull(index)?.takeIf { playheadMs >= it.startTimeMs } ?: continue
            val item = item(current, project, linkedAudioGroups, null) ?: continue
            out += lp to item
        }
        return out
    }

    private fun clipsForTrack(project: GradenProject, trackId: String): List<TimelineClip> {
        return project.clips.asSequence()
            .filter { it.trackId == trackId }
            .filter {
                when (it.type) {
                    MediaType.VIDEO, MediaType.IMAGE, MediaType.AUDIO -> true
                    else -> false
                }
            }
            .sortedBy { it.startTimeMs }
            .toList()
    }

    private fun laneIndex(clips: List<TimelineClip>, atMs: Long): Int {
        var lo = 0
        var hi = clips.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (clips[mid].endTimeMs <= atMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /**
     * The uri a lane player should decode for [clip]. Order:
     * 1. The PLAY proxy as recorded on the clip/asset (set by `ProxyBuilder` when it finishes).
     * 2. A PLAY proxy already on disk under its deterministic [ProxyStore] name, even if the
     *    project file predates it being recorded (e.g. a project from another device).
     * 3. The original — the paused still path and export always read this.
     *
     * `content://` uris pass through untouched; nothing parses `.path` or checks `File.exists()`
     * to decide whether a proxy exists.
     */
    private fun sourceFor(clip: TimelineClip, project: GradenProject, preferredPlayShortSide: Int?): Pair<String, Boolean>? {
        if (clip.type == MediaType.IMAGE) return clip.uriString.ifBlank { null }?.let { it to false }
        val cacheKey = "${clip.id}|${clip.assetId}|${clip.uriString}|${clip.proxyUriString.orEmpty()}|${project.proxyEnabled}|${preferredPlayShortSide ?: -1}"
        sourceCache[cacheKey]?.let { return it }
        if (cacheKey in missingSourceKeys) return null

        val resolved: Pair<String, Boolean>? = run {
            if (clip.type == MediaType.VIDEO && project.proxyEnabled) {
                val asset = cachedAssetById[clip.assetId] ?: project.assets.firstOrNull { it.id == clip.assetId }
                val onDiskPreferred = if (asset != null && preferredPlayShortSide != null) {
                    val dir = com.example.render.proxy.ProxyStore.dir(AppStorageManager.activeDataRoot(appContext))
                    com.example.render.proxy.ProxyStore.existing(
                        dir = dir,
                        assetId = asset.id,
                        durationMs = asset.durationMs,
                        kind = com.example.render.proxy.ProxyStore.Kind.PLAY,
                        playShortSide = preferredPlayShortSide
                    )
                } else null
                if (onDiskPreferred != null) return@run android.net.Uri.fromFile(onDiskPreferred).toString() to true

                val recorded = clip.proxyUriString?.takeIf { it.isNotBlank() && it != clip.uriString }
                    ?: asset?.proxyVideoPath?.takeIf { it.isNotBlank() && it != clip.uriString }
                if (recorded != null && proxyFileUsable(recorded)) return@run recorded to true

                val onDisk = asset?.let { a ->
                    val dir = com.example.render.proxy.ProxyStore.dir(AppStorageManager.activeDataRoot(appContext))
                    val sides = (listOfNotNull(preferredPlayShortSide, com.example.render.proxy.DeviceProfiler.proxyShortSide(a.tier)) +
                        com.example.render.proxy.ProxyStore.ALL_PLAY_SHORT_SIDES).distinct()
                    sides.firstNotNullOfOrNull { side ->
                        com.example.render.proxy.ProxyStore.existing(
                            dir = dir,
                            assetId = a.id,
                            durationMs = a.durationMs,
                            kind = com.example.render.proxy.ProxyStore.Kind.PLAY,
                            playShortSide = side
                        )
                    }
                }
                if (onDisk != null) return@run android.net.Uri.fromFile(onDisk).toString() to true
            }
            clip.uriString.ifBlank { null }?.let { it to false }
        }
        if (resolved != null) {
            if (sourceCache.size > 256) sourceCache.clear()
            sourceCache[cacheKey] = resolved
        } else {
            missingSourceKeys.add(cacheKey)
        }
        return resolved
    }

    /** True when [uri] names a readable file. `content://` cannot be checked this way and is trusted. */
    private fun proxyFileUsable(uri: String): Boolean {
        val parsed = android.net.Uri.parse(uri)
        return if (parsed.scheme == "content") true
        else parsed.path?.let { java.io.File(it).exists() } == true
    }

    private fun item(
        clip: TimelineClip,
        project: GradenProject,
        linkedAudioGroups: Set<String>,
        preferredPlayShortSide: Int?
    ): LanePlayer.Item? {
        val sideKey = (preferredPlayShortSide ?: -1) * 2 + if (project.proxyEnabled) 1 else 0
        itemByClipRef[clip]?.let { (cachedSide, cachedItem) ->
            if (cachedSide == sideKey) return cachedItem
        }
        val (source, isProxy) = sourceFor(clip, project, preferredPlayShortSide) ?: return null
        val itemCacheKey = "$source|${clip.id}|${clip.uriString}|${clip.trimStartMs}|${clip.sourceDurationMs}|${clip.durationMs}|${clip.speed}|${clip.type}"
        itemCache[itemCacheKey]?.let { cached ->
            if (cached.clip.startTimeMs == clip.startTimeMs &&
                cached.clip.durationMs == clip.durationMs &&
                cached.clip.speed == clip.speed &&
                cached.clip.trimStartMs == clip.trimStartMs &&
                cached.clip.sourceDurationMs == clip.sourceDurationMs
            ) {
                if (itemByClipRef.size > 256) itemByClipRef.clear()
                itemByClipRef[clip] = sideKey to cached
                return cached
            }
        }
        val mediaItem = if (clip.type == MediaType.IMAGE) {
            null
        } else {
            val start = clip.trimStartMs.coerceAtLeast(0L)
            val end = if (clip.sourceDurationMs > 0L) clip.sourceDurationMs else C.TIME_END_OF_SOURCE
            MediaItem.Builder()
                .setUri(source)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionUs(start * 1000L)
                        .setEndPositionUs(if (end == C.TIME_END_OF_SOURCE) C.TIME_END_OF_SOURCE else end * 1000L)
                        .build()
                )
                .build()
        }
        val built = LanePlayer.Item(
            clip = clip,
            source = source,
            mediaItem = mediaItem,
            imageMime = if (clip.type == MediaType.IMAGE) "image/*" else null,
            isProxy = isProxy
        )
        if (itemCache.size > 256) itemCache.clear()
        itemCache[itemCacheKey] = built
        if (itemByClipRef.size > 256) itemByClipRef.clear()
        itemByClipRef[clip] = sideKey to built
        return built
    }

    private fun soundFor(
        clip: TimelineClip,
        track: TimelineTrack,
        project: GradenProject,
        trackById: Map<String, TimelineTrack>,
        linkedVideoByGroup: Map<String, TimelineClip>,
        playheadMs: Long,
        anyTrackSolo: Boolean,
        soloClipId: String?,
        linkedAudioGroups: Set<String>
    ): LaneSoundNow? {
        val linkedAudio = clip.type == MediaType.AUDIO && !clip.linkedGroupId.isNullOrBlank()
        // A video whose sound is carried by a linked audio clip must stay silent in its own lane,
        // matching the PCM mixer convention; otherwise the same sound plays twice and drifts.
        val carriedByLinkedAudio = clip.type == MediaType.VIDEO &&
            !clip.linkedGroupId.isNullOrBlank() &&
            clip.linkedGroupId in linkedAudioGroups
        if (carriedByLinkedAudio) return LaneSoundNow(gain = 0f, pan = 0f, clip = null, localMs = 0L)
        val linkedVideo = if (linkedAudio) linkedVideoByGroup[clip.linkedGroupId] else null
        val linkedTrack = linkedVideo?.trackId?.let { trackById[it] }
        val muted = clip.muted || track.isMuted || linkedTrack?.isMuted == true
        val soloBlocked = soloClipId != null && clip.id != soloClipId
        val trackSoloBlocked = anyTrackSolo && !track.isSolo && linkedTrack?.isSolo != true
        if (muted || soloBlocked || trackSoloBlocked) return LaneSoundNow(gain = 0f, pan = 0f, clip = null, localMs = 0L)

        val localMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val (kfVol, kfPan) = TransformMath.evaluateAudioAt(clip, playheadMs)
        var gain = kfVol.coerceIn(0f, 2.5f) * track.volume.coerceIn(0f, 2.5f)
        if (linkedTrack != null) gain *= linkedTrack.volume.coerceIn(0f, 2.5f)
        gain *= project.masterVolume.coerceIn(0f, 2.5f)
        if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) gain *= localMs.toFloat() / clip.fadeInMs.toFloat()
        if (clip.fadeOutMs > 0L) {
            val remain = clip.durationMs - localMs
            if (remain < clip.fadeOutMs) gain *= (remain.toFloat() / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
        }
        val pan = (kfPan + track.pan + (linkedTrack?.pan ?: 0f)).coerceIn(-1f, 1f)
        return LaneSoundNow(gain = gain, pan = pan, clip = clip, localMs = localMs)
    }

    data class LaneSoundNow(
        val gain: Float = 1f,
        val pan: Float = 0f,
        val clip: TimelineClip? = null,
        val localMs: Long = 0L
    )

    @OptIn(UnstableApi::class)
    class LaneSoundProcessor(
        private val onMeter: (peakL: Float, peakR: Float, rmsSq: Float) -> Unit = { _, _, _ -> }
    ) : BaseAudioProcessor() {
        @Volatile var target: LaneSoundNow = LaneSoundNow()
        private var gainNow = 1f
        private var chain: DspAudioEngine.ClipDspChain? = null
        private var rateNow = 0
        private var inChannels = 2
        private var work = FloatArray(0)
        private var workClipId: String? = null

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            inChannels = inputAudioFormat.channelCount.coerceIn(1, 8)
            if (chain == null || inputAudioFormat.sampleRate != rateNow) {
                chain = DspAudioEngine.ClipDspChain(inputAudioFormat.sampleRate)
                rateNow = inputAudioFormat.sampleRate
                workClipId = null
            }
            return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
        }

        @Synchronized
        override fun queueInput(inputBuffer: ByteBuffer) {
            val remaining = inputBuffer.remaining()
            if (remaining == 0) return
            val channels = inChannels.coerceAtLeast(1)
            val frames = remaining / 2 / channels
            if (frames <= 0) return
            val t = target
            val clip = t.clip
            val hasAudioFx = clip != null && clip.effects.any { it.enabled && it.type.isAudioEffect }
            val unityGain = abs(t.gain - 1f) < 0.005f && abs(gainNow - 1f) < 0.005f
            val centerPan = abs(t.pan) < 0.005f
            // Fast bypass for clean stereo audio while still reporting live VU meter levels.
            if (!hasAudioFx && unityGain && centerPan && channels == 2) {
                gainNow = 1f
                val scanBuf = inputBuffer.order(ByteOrder.nativeOrder())
                val startPos = scanBuf.position()
                var peakL = 0f
                var peakR = 0f
                var sumSq = 0.0
                for (f in 0 until frames) {
                    val base = startPos + f * 4
                    val l = abs(scanBuf.getShort(base).toFloat() / 32768f)
                    val r = abs(scanBuf.getShort(base + 2).toFloat() / 32768f)
                    if (l > peakL) peakL = l
                    if (r > peakR) peakR = r
                    sumSq += (l * l + r * r).toDouble()
                }
                onMeter(peakL, peakR, (sumSq / (frames * 2).coerceAtLeast(1)).toFloat())
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
                return
            }
            val out = replaceOutputBuffer(frames * 4)
            if (clip != null && workClipId != clip.id) {
                chain?.reset()
                workClipId = clip.id
            }
            val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
            if (work.size < frames * 2) work = FloatArray(frames * 2)
            val x = work
            for (f in 0 until frames) {
                val base = inBuf.position()
                val l = inBuf.getShort(base).toFloat() / 32768f
                val r = if (channels > 1) inBuf.getShort(base + 2).toFloat() / 32768f else l
                inBuf.position(base + channels * 2)
                x[f * 2] = l
                x[f * 2 + 1] = r
            }
            if (clip != null && hasAudioFx) {
                chain?.processInterleavedStereo(
                    samples = x,
                    frameCount = frames,
                    clip = clip,
                    clipLocalStartMs = t.localMs,
                    anyDialogueActive = clip.effects.any { it.enabled && it.type == com.example.model.EffectType.VOICE_ISOLATION }
                )
            }
            val panAngle = (t.pan.coerceIn(-1f, 1f) + 1f) * (Math.PI * 0.25)
            val gainL = cos(panAngle).toFloat() * 1.4142135f
            val gainR = sin(panAngle).toFloat() * 1.4142135f
            val g0 = gainNow
            val g1 = t.gain
            var peakL = 0f
            var peakR = 0f
            var sumSq = 0.0
            for (f in 0 until frames) {
                val g = g0 + (g1 - g0) * (f + 1) / frames.toFloat()
                val outL = softClip(x[f * 2] * gainL * g).coerceIn(-1f, 0.99997f)
                val outR = softClip(x[f * 2 + 1] * gainR * g).coerceIn(-1f, 0.99997f)
                val aL = abs(outL)
                val aR = abs(outR)
                if (aL > peakL) peakL = aL
                if (aR > peakR) peakR = aR
                sumSq += (aL * aL + aR * aR).toDouble()
                out.putShort((outL * 32768f).toInt().toShort())
                out.putShort((outR * 32768f).toInt().toShort())
            }
            onMeter(peakL, peakR, (sumSq / (frames * 2).coerceAtLeast(1)).toFloat())
            gainNow = g1
            inputBuffer.position(inputBuffer.limit())
            out.flip()
        }

        @Synchronized
        override fun onFlush() {
            chain?.reset()
            workClipId = null
            gainNow = target.gain
            onMeter(0f, 0f, 0f)
        }

        private fun softClip(v: Float): Float {
            // Continuous soft knee (see DspChainAudioProcessor.softLimit): tanh(v) jumps down
            // at the threshold, which buzzes on every loud peak.
            val knee = 0.92f
            val a = abs(v)
            if (a <= knee) return v
            val excess = a - knee
            val limit = 1f - knee
            val sat = knee + limit * (excess / (excess + limit * 0.5f))
            return if (v < 0f) -sat else sat
        }
    }

    @OptIn(UnstableApi::class)
    class LanePlayer(
        context: Context,
        audioOnly: Boolean = false,
        private val onMeter: (peakL: Float, peakR: Float, rmsSq: Float) -> Unit = { _, _, _ -> },
        private val onActiveChanged: (Int) -> Unit
    ) {
        class Item(
            val clip: TimelineClip,
            val source: String,
            val mediaItem: MediaItem?,
            val imageMime: String?,
            val isProxy: Boolean = false
        ) {
            val key: String = "$source|${clip.uriString}|${clip.trimStartMs}|${clip.sourceDurationMs}|${clip.durationMs}|${clip.speed}|${clip.type}"
        }

        private val scrubbingParams: ScrubbingModeParameters = ScrubbingModeParameters.Builder()
            .setDisabledTrackTypes(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_METADATA))
            .setShouldIncreaseCodecOperatingRate(true)
            .setShouldEnableDynamicScheduling(true)
            .setAllowSkippingMediaCodecFlush(true)
            .setAllowSkippingKeyFrameReset(true)
            .setUseDecodeOnlyFlag(true)
            .build()

        private val pitch = floatArrayOf(0f, 0f)
        private val clipSpeed = floatArrayOf(1f, 1f)
        private val speed = floatArrayOf(1f, 1f)
        private val seekStartedAt = longArrayOf(0L, 0L)
        private val pausedSeekAt = longArrayOf(0L, 0L)
        private val lastSpeedAdjustAt = longArrayOf(0L, 0L)
        private val loaded = arrayOfNulls<String>(2)
        @Volatile private var active = 0
        private var light = false
        private var volume = 1f
        private var startLeadMs = if (audioOnly) AUDIO_START_LEAD_MS else VIDEO_START_LEAD_MS
        private var seekAheadMs = 240L
        private val measureLanding = booleanArrayOf(false, false)
        private val sound = List(2) { slot ->
            LaneSoundProcessor { pL, pR, rmsSq ->
                if (slot == active) onMeter(pL, pR, rmsSq)
            }
        }
        private val bufCfg = bufferConfigFor(audioOnly)

        val players: List<ExoPlayer> = List(2) { k ->
            val renderers = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(sound[k]))
                    .build()
            }.setEnableDecoderFallback(true)
            ExoPlayer.Builder(context, renderers)
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        .setBufferDurationsMs(
                            bufCfg.minBufferMs,
                            bufCfg.maxBufferMs,
                            bufCfg.bufferForPlaybackMs,
                            bufCfg.bufferForPlaybackAfterRebufferMs
                        )
                        .setTargetBufferBytes(if (audioOnly) 2 * 1024 * 1024 else 8 * 1024 * 1024)
                        .setPrioritizeTimeOverSizeThresholds(audioOnly)
                        .build()
                )
                .build()
                .apply {
                    videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
                    setSeekParameters(SeekParameters.EXACT)
                    setScrubbingModeParameters(scrubbingParams)
                    if (audioOnly) {
                        trackSelectionParameters = trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                            .build()
                    }
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            loaded[k] = null
                        }
                    })
                }
        }

        fun heldClipId(slot: Int): String? {
            val key = loaded[slot] ?: return null
            return key.substringBefore('|').substringAfterLast('/')
        }

        fun setTrackVolume(v: Float) {
            volume = v.coerceIn(0f, 2.5f)
        }

        fun setSound(current: LaneSoundNow?, currentPitch: Float, other: LaneSoundNow?, otherPitch: Float) {
            applySound(active, current, currentPitch)
            applySound(1 - active, other, otherPitch)
        }

        private fun applySound(slot: Int, now: LaneSoundNow?, pitchSemis: Float) {
            val base = now ?: LaneSoundNow(gain = 0f)
            // soundFor() already applies track.volume, linkedTrack.volume, and masterVolume once.
            val finalGain = base.gain
            val cur = sound[slot].target
            if (cur.clip !== base.clip ||
                abs(cur.gain - finalGain) > 0.001f ||
                abs(cur.pan - base.pan) > 0.001f ||
                (base.clip != null && abs(cur.localMs - base.localMs) >= 40L)
            ) {
                sound[slot].target = base
            }
            if (pitch[slot] != pitchSemis) {
                pitch[slot] = pitchSemis
                players[slot].playbackParameters = params(slot)
            }
        }

        private fun params(slot: Int): PlaybackParameters {
            val pitchFactor = 2.0.pow(pitch[slot] / 12.0).toFloat()
            return PlaybackParameters(speed[slot] * clipSpeed[slot], pitchFactor)
        }

        private fun setSpeed(slot: Int, v: Float) {
            if (speed[slot] == v) return
            speed[slot] = v
            players[slot].playbackParameters = params(slot)
        }

        private fun load(slot: Int, item: Item, localMs: Long): Boolean {
            val player = players[slot]
            if (loaded[slot] == item.key && player.playbackState == Player.STATE_IDLE) loaded[slot] = null
            if (loaded[slot] == item.key) return false
            loaded[slot] = item.key
            seekStartedAt[slot] = 0L
            pausedSeekAt[slot] = 0L
            clipSpeed[slot] = item.clip.speed.coerceIn(0.05f, 8f)
            player.playbackParameters = params(slot)
            val media = item.mediaItem ?: MediaItem.Builder()
                .setUri(item.source)
                .setMimeType(item.imageMime)
                .setImageDurationMs(item.clip.durationMs.coerceAtLeast(1L))
                .build()
            val localSourceMs = TimelineEngine.computeSourceFrameMs(item.clip, item.clip.startTimeMs + localMs)
            val relativeMs = (localSourceMs - item.clip.trimStartMs).coerceAtLeast(0L)
            player.setMediaItem(media, relativeMs)
            player.prepare()
            return true
        }

        fun sync(
            current: Item?,
            next: Item?,
            clockMs: Long,
            playing: Boolean,
            exact: Boolean,
            hold: Item? = null,
            light: Boolean = false,
            isMaster: Boolean = false
        ) {
            this.light = light
            if (current != null) {
                if (loaded[active] != current.key && loaded[1 - active] == current.key) {
                    active = 1 - active
                    onActiveChanged(active)
                    val p = players[active]
                    if (p.isPlaying) {
                        val err = timelinePosition(current, p.currentPosition) - (clockMs - current.clip.startTimeMs)
                        startLeadMs = (startLeadMs - err / 2).coerceIn(0L, 900L)
                    }
                }
                follow(active, current, clockMs - current.clip.startTimeMs, playing, exact, isMaster)
                if (hold != null) {
                    follow(1 - active, hold, clockMs - hold.clip.startTimeMs, playing, exact, isMaster = false)
                } else if (light) {
                    rest(1 - active)
                } else {
                    park(1 - active, next, clockMs, playing)
                }
            } else if (light) {
                rest(0)
                rest(1)
            } else if (next == null) {
                release(0)
                release(1)
            } else {
                val holder = if (loaded[active] == next.key) active else 1 - active
                park(holder, next, clockMs, playing)
                rest(1 - holder)
            }
        }

        private fun timelinePosition(item: Item, sourceRelativeMs: Long): Long {
            val speed = item.clip.speed.coerceAtLeast(0.05f)
            return (sourceRelativeMs / speed).toLong()
        }

        private fun follow(slot: Int, item: Item, localMs: Long, playing: Boolean, exact: Boolean, isMaster: Boolean) {
            val player = players[slot]
            // Enable Media3 1.11's native scrubbing pipeline during paused drags for non-flushing fast seeks.
            val wantScrubMode = !playing && light
            if (player.isScrubbingModeEnabled != wantScrubMode) {
                player.isScrubbingModeEnabled = wantScrubMode
            }
            val desiredSeekParams = if (playing || light) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT
            if (player.seekParameters != desiredSeekParams) {
                player.setSeekParameters(desiredSeekParams)
            }
            val fresh = load(slot, item, localMs)
            val targetRelativeMs = (TimelineEngine.computeSourceFrameMs(item.clip, item.clip.startTimeMs + localMs) - item.clip.trimStartMs)
                .coerceAtLeast(0L)
            if (!playing) {
                setSpeed(slot, 1f)
                if (player.playWhenReady) player.pause()
                val error = player.currentPosition - targetRelativeMs
                if (!fresh && exact && abs(error) > 15L) {
                    val now = SystemClock.uptimeMillis()
                    // Short-GOP/zero-B-frame PLAY proxies can scrub much faster than long-GOP originals.
                    val throttleMs = if (item.isProxy) 50L else 110L
                    if (light && pausedSeekAt[slot] != 0L && now - pausedSeekAt[slot] < throttleMs) return
                    pausedSeekAt[slot] = now
                    player.seekTo(targetRelativeMs)
                }
                return
            }
            if (isMaster) {
                // Master lane drives the timeline clock via its own hardware audio/video PTS:
                // keep speed locked at exact 1.0x so audio never wobbles or pitches.
                setSpeed(slot, 1f)
                if (!player.playWhenReady) player.play()
                return
            }
            if (!fresh) {
                val errorTimeline = timelinePosition(item, player.currentPosition) - localMs
                when {
                    seekInFlight(slot) -> Unit
                    abs(errorTimeline) > 400L -> {
                        // Direct seek to master clock target (no overshoot!).
                        setSpeed(slot, 1f)
                        seekStartedAt[slot] = SystemClock.elapsedRealtime()
                        player.seekTo(targetRelativeMs)
                    }
                    // Gentle slip correction only on secondary lanes with wide ±120 ms deadband
                    // and throttling so Sonic resampling never oscillates or crackles audio.
                    else -> {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastSpeedAdjustAt[slot] >= 400L) {
                            val targetSpeed = when {
                                errorTimeline < -250L -> 1.03f
                                errorTimeline < -120L -> 1.015f
                                errorTimeline > 250L -> 0.97f
                                errorTimeline > 120L -> 0.985f
                                else -> 1f
                            }
                            if (speed[slot] != targetSpeed) {
                                setSpeed(slot, targetSpeed)
                                lastSpeedAdjustAt[slot] = now
                            }
                        }
                    }
                }
            }
            if (!player.playWhenReady) player.play()
        }

        private fun seekInFlight(slot: Int): Boolean {
            if (seekStartedAt[slot] == 0L) return false
            val took = SystemClock.elapsedRealtime() - seekStartedAt[slot]
            if (players[slot].playbackState == Player.STATE_READY && took > 60L) seekStartedAt[slot] = 0L
            else if (took > 2500L) seekStartedAt[slot] = 0L
            return seekStartedAt[slot] != 0L
        }

        private fun park(slot: Int, next: Item?, clockMs: Long, playing: Boolean) {
            if (next == null) {
                release(slot)
                return
            }
            val player = players[slot]
            val fresh = load(slot, next, 0L)
            setSpeed(slot, 1f)
            if (playing && !fresh && next.clip.startTimeMs - clockMs <= startLeadMs) {
                if (!player.playWhenReady) player.play()
            } else {
                if (player.playWhenReady) player.pause()
                if (player.currentPosition > 20L) player.seekTo(0L)
            }
        }

        private fun rest(slot: Int) {
            setSpeed(slot, 1f)
            if (players[slot].playWhenReady) players[slot].pause()
        }

        fun ready(item: Item): Boolean {
            return loaded[active] == item.key && players[active].playbackState == Player.STATE_READY
        }

        fun clockOf(item: Item): Long? {
            val player = players[active]
            return if (loaded[active] == item.key && player.isPlaying) {
                item.clip.startTimeMs + timelinePosition(item, player.currentPosition)
            } else null
        }

        fun pause() {
            rest(0)
            rest(1)
        }

        fun releaseIdle() {
            release(1 - active)
        }

        fun releaseAll() {
            release(0)
            release(1)
        }

        private fun release(slot: Int) {
            if (players[slot].isScrubbingModeEnabled) players[slot].isScrubbingModeEnabled = false
            if (loaded[slot] == null) {
                rest(slot)
                return
            }
            players[slot].stop()
            players[slot].clearMediaItems()
            loaded[slot] = null
        }

        fun release() {
            players.forEach { it.release() }
        }
    }
}
