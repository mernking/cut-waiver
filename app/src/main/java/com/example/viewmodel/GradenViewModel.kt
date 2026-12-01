package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.AudioPlaybackEngine
import com.example.engine.AudioWaveformExtractor
import com.example.engine.MediaPipeline
import com.example.engine.ScopeAnalyzer
import com.example.engine.ScopeData
import com.example.engine.TimelineEngine
import com.example.engine.TransformMath
import com.example.model.ActiveInspectorTab
import com.example.model.AudioInspectorSubTab
import com.example.model.BitDepthOption
import com.example.model.ClipEffect
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.ColorSubTab
import com.example.model.EffectType
import com.example.model.ExportFormat
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.GLTransitionType
import com.example.model.GradenProject
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MediaType
import com.example.model.ResolutionPreset
import com.example.model.ScopeMode
import com.example.model.SocialAspectPreset
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.VideoCodecOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class EditorUiState(
    val project: GradenProject = GradenProject(),
    val savedProjects: List<GradenProject> = emptyList(),
    val playheadMs: Long = 1250L,
    val isPlaying: Boolean = false,
    val selectedClipIds: Set<String> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val contextMenuClipId: String? = null,
    val activeInspectorTab: ActiveInspectorTab = ActiveInspectorTab.NONE,
    val audioInspectorSubTab: AudioInspectorSubTab = AudioInspectorSubTab.EFFECTS,
    val isEffectsGridMode: Boolean = true,
    val selectedEffectId: String? = null,
    val autoKeyframeEnabled: Boolean = false,
    val soloAuditionClipId: String? = null,
    val isSnapEnabled: Boolean = true,
    val snapGuideMs: Long? = null,
    val showTrackTypeChooser: Boolean = false,
    val showNewProjectDialog: Boolean = false,
    val isLayoutFlipped: Boolean = false,
    val timelineZoomPxPerSec: Float = 86f,
    val mediaFilter: MediaFilter = MediaFilter.ALL,
    val scopeMode: ScopeMode = ScopeMode.TIMELINE,
    val colorSubTab: ColorSubTab = ColorSubTab.LIFT_GAMMA,
    val bypassGrade: Boolean = false,
    val isFullscreenPreview: Boolean = false,
    val showMediaSheet: Boolean = false,
    val showSideMediaPanel: Boolean = false,
    val showProjectsSheet: Boolean = false,
    val showInfoSheet: Boolean = false,
    val showTextDialog: Boolean = false,
    val textDialogAsCaption: Boolean = false,
    val editingTextClipId: String? = null,
    val hasUnsavedChanges: Boolean = false,
    val statusToast: String? = null,
    val exportSettings: ExportSettings = ExportSettings(),
    val exportStatus: ExportStatus = ExportStatus.Idle,
    val hwEncoderSupported: Boolean = true,
    val hwEncoderName: String = "Qualcomm",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
) {
    val showKeyframePanel: Boolean
        get() = activeInspectorTab == ActiveInspectorTab.KEYFRAMES

    val showEffectsPanel: Boolean
        get() = activeInspectorTab == ActiveInspectorTab.EFFECTS || activeInspectorTab == ActiveInspectorTab.AUDIO_MIX

    val selectedClipId: String?
        get() = selectedClipIds.firstOrNull()

    val selectedClip: TimelineClip?
        get() = project.clips.firstOrNull { it.id in selectedClipIds }

    val selectedClips: List<TimelineClip>
        get() = project.clips.filter { it.id in selectedClipIds }

    val activeGradingClip: TimelineClip?
        get() = selectedClip
            ?: project.clips.firstOrNull { it.type != MediaType.AUDIO && playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs }
            ?: project.clips.firstOrNull { it.type != MediaType.AUDIO }
}

class GradenViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _scopeData = MutableStateFlow(ScopeData())
    val scopeData: StateFlow<ScopeData> = _scopeData.asStateFlow()

    private val undoStack = ArrayDeque<GradenProject>()
    private val redoStack = ArrayDeque<GradenProject>()
    private val audioEngine = AudioPlaybackEngine()

    private data class RenderRequest(
        val computeScopes: Boolean,
        val fastMode: Boolean
    )

    private var playbackJob: Job? = null
    private val renderChannel = Channel<RenderRequest>(Channel.CONFLATED)
    private var cancelExportFn: (() -> Unit)? = null

    init {
        startConflatedVideoRenderer()
        viewModelScope.launch {
            val starter = MediaPipeline.ensureStarterProject(appContext)
            val allProjects = MediaPipeline.loadAllProjects(appContext)
            val (hwSupported, hwName) = MediaPipeline.detectHardwareEncoderName(isHevc = true)
            _uiState.update {
                it.copy(
                    project = starter,
                    savedProjects = allProjects,
                    selectedClipIds = emptySet(),
                    hwEncoderSupported = hwSupported,
                    hwEncoderName = hwName
                )
            }
            requestRenderFrame(computeScopes = true, fastMode = false)
            refreshMissingWaveforms()
        }
    }

    /**
     * Single-flight conflated visual render loop running on low-priority videoRenderDispatcher.
     * Drops intermediate queued frames automatically under heavy load so Audio never stutters.
     */
    private fun startConflatedVideoRenderer() {
        viewModelScope.launch {
            for (req in renderChannel) {
                val state = _uiState.value
                val bypassId = if (state.bypassGrade) state.activeGradingClip?.id else null
                val bmp = MediaPipeline.renderCompositeFrame(
                    context = appContext,
                    project = state.project,
                    playheadMs = state.playheadMs,
                    bypassGradeForClipId = bypassId,
                    fastPlaybackMode = req.fastMode
                )
                _previewBitmap.value = bmp
                if (req.computeScopes) {
                    val analyzed = withContext(Dispatchers.Default) {
                        ScopeAnalyzer.analyze(bmp)
                    }
                    _scopeData.value = analyzed
                }
                if (state.isPlaying) {
                    MediaPipeline.prefetchUpcomingFrames(state.project, state.playheadMs)
                }
            }
        }
    }

    private fun commitProjectMutation(
        recordUndo: Boolean = true,
        fastMode: Boolean = false,
        pruneEmpty: Boolean = true,
        mutate: (GradenProject) -> GradenProject
    ) {
        val current = _uiState.value.project
        val mutated = mutate(current)
        val prunedTracks = if (pruneEmpty) {
            TimelineEngine.pruneEmptyTracks(mutated.tracks, mutated.clips)
        } else {
            mutated.tracks
        }
        val next = mutated.copy(tracks = prunedTracks, updatedAtMs = System.currentTimeMillis())
        if (next == current) return
        if (recordUndo) {
            undoStack.addLast(current)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        _uiState.update { state ->
            val validIds = state.selectedClipIds.filter { id -> next.clips.any { it.id == id } }.toSet()
            state.copy(
                project = next,
                selectedClipIds = validIds,
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val st = _uiState.value
        audioEngine.syncPlayback(st.project, st.playheadMs, st.isPlaying, st.soloAuditionClipId)
        requestRenderFrame(computeScopes = st.scopeMode != ScopeMode.TIMELINE, fastMode = fastMode)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = _uiState.value.project
        val previous = undoStack.removeLast()
        redoStack.addLast(current)
        _uiState.update {
            it.copy(
                project = previous,
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val st = _uiState.value
        audioEngine.syncPlayback(st.project, st.playheadMs, st.isPlaying, st.soloAuditionClipId)
        requestRenderFrame(computeScopes = true, fastMode = false)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = _uiState.value.project
        val restored = redoStack.removeLast()
        undoStack.addLast(current)
        _uiState.update {
            it.copy(
                project = restored,
                hasUnsavedChanges = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val st = _uiState.value
        audioEngine.syncPlayback(st.project, st.playheadMs, st.isPlaying, st.soloAuditionClipId)
        requestRenderFrame(computeScopes = true, fastMode = false)
    }

    fun togglePlayPause() {
        if (_uiState.value.isPlaying) pause() else play()
    }

    private fun play() {
        playbackJob?.cancel()
        val total = _uiState.value.project.totalDurationMs.coerceAtLeast(1000L)
        if (_uiState.value.playheadMs >= total) {
            _uiState.update { it.copy(playheadMs = 0L) }
        }
        _uiState.update { it.copy(isPlaying = true) }

        playbackJob = viewModelScope.launch {
            // Audio starts first on URGENT_AUDIO thread before visual cadence kicks in
            val initSt = _uiState.value
            var anchorPlayheadMs = initSt.playheadMs
            var anchorWallMs = SystemClock.elapsedRealtime()
            audioEngine.syncAndSampleMasterClock(
                project = initSt.project,
                expectedPlayheadMs = anchorPlayheadMs,
                isPlaying = true,
                soloClipId = initSt.soloAuditionClipId,
                forceSeek = true
            )

            val tickMs = 20L // ~50Hz clock check; visual renderer automatically drops excess ticks
            while (isActive) {
                delay(tickMs)
                val state = _uiState.value
                if (!state.isPlaying) break

                val nowWallMs = SystemClock.elapsedRealtime()
                val elapsedExpectedMs = anchorPlayheadMs + (nowWallMs - anchorWallMs)

                // Prioritize audio hardware clock: sample & sync on URGENT_AUDIO thread
                val audioClockMs = audioEngine.syncAndSampleMasterClock(
                    project = state.project,
                    expectedPlayheadMs = elapsedExpectedMs,
                    isPlaying = true,
                    soloClipId = state.soloAuditionClipId,
                    forceSeek = false
                )

                val authoritativeMs = if (audioClockMs != null) {
                    // Re-anchor wall clock smoothly to hardware audio output
                    anchorPlayheadMs = audioClockMs
                    anchorWallMs = nowWallMs
                    audioClockMs
                } else {
                    elapsedExpectedMs
                }

                val endMs = state.project.totalDurationMs.coerceAtLeast(1000L)
                if (authoritativeMs >= endMs) {
                    _uiState.update { it.copy(playheadMs = endMs, isPlaying = false) }
                    audioEngine.pauseAll()
                    requestRenderFrame(computeScopes = state.scopeMode != ScopeMode.TIMELINE, fastMode = false)
                    break
                } else {
                    _uiState.update { it.copy(playheadMs = authoritativeMs) }
                    requestRenderFrame(computeScopes = false, fastMode = true)
                }
            }
        }
    }

    fun pause() {
        playbackJob?.cancel()
        audioEngine.pauseAll()
        _uiState.update { it.copy(isPlaying = false) }
        requestRenderFrame(computeScopes = _uiState.value.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    fun hearClipAudition(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (_uiState.value.isPlaying) {
            pause()
            return
        }
        val curPlayhead = _uiState.value.playheadMs
        if (curPlayhead < clip.startTimeMs || curPlayhead >= clip.endTimeMs - 120L) {
            _uiState.update { it.copy(playheadMs = clip.startTimeMs) }
        }
        play()
    }

    fun setSoloAudition(solo: Boolean) {
        val clipId = _uiState.value.selectedClipId
        _uiState.update { state ->
            state.copy(soloAuditionClipId = if (solo && clipId != null) clipId else null)
        }
        val st = _uiState.value
        audioEngine.syncPlayback(st.project, st.playheadMs, st.isPlaying, st.soloAuditionClipId)
    }

    fun seekTo(ms: Long, fastMode: Boolean = true) {
        val maxMs = _uiState.value.project.totalDurationMs.coerceAtLeast(1000L)
        val clamped = ms.coerceIn(0L, maxMs)
        if (clamped == _uiState.value.playheadMs) return
        _uiState.update { it.copy(playheadMs = clamped) }
        val st = _uiState.value
        if (st.isPlaying) {
            audioEngine.syncPlayback(st.project, clamped, true, st.soloAuditionClipId)
        }
        requestRenderFrame(computeScopes = st.scopeMode != ScopeMode.TIMELINE, fastMode = fastMode)
    }

    fun stepFrames(deltaFrames: Int) {
        pause()
        val fps = _uiState.value.project.fps.coerceAtLeast(1)
        val frameMs = (1000L / fps).coerceAtLeast(16L)
        seekTo(_uiState.value.playheadMs + deltaFrames * frameMs, fastMode = false)
    }

    fun jumpToStart() {
        pause()
        seekTo(0L, fastMode = false)
    }

    fun jumpToEnd() {
        pause()
        seekTo(_uiState.value.project.totalDurationMs, fastMode = false)
    }

    fun selectClip(clipId: String?, additive: Boolean = false) {
        _uiState.update { state ->
            if (clipId == null) {
                state.copy(
                    selectedClipIds = emptySet(),
                    isMultiSelectMode = false,
                    activeInspectorTab = ActiveInspectorTab.NONE,
                    selectedEffectId = null,
                    soloAuditionClipId = null
                )
            } else if (additive || state.isMultiSelectMode) {
                val nextIds = if (clipId in state.selectedClipIds) {
                    state.selectedClipIds - clipId
                } else {
                    state.selectedClipIds + clipId
                }
                state.copy(
                    selectedClipIds = nextIds,
                    activeInspectorTab = if (nextIds.isEmpty()) ActiveInspectorTab.NONE else state.activeInspectorTab
                )
            } else {
                val clip = state.project.clips.firstOrNull { it.id == clipId }
                val adjustedTab = when {
                    clip == null -> ActiveInspectorTab.NONE
                    clip.type == MediaType.AUDIO && (
                        state.activeInspectorTab == ActiveInspectorTab.TRANSFORM ||
                            state.activeInspectorTab == ActiveInspectorTab.KEYFRAMES ||
                            state.activeInspectorTab == ActiveInspectorTab.TRANSITION
                        ) -> ActiveInspectorTab.AUDIO_MIX
                    clip.type != MediaType.AUDIO && state.activeInspectorTab == ActiveInspectorTab.AUDIO_MIX ->
                        ActiveInspectorTab.EFFECTS
                    else -> state.activeInspectorTab
                }
                state.copy(
                    selectedClipIds = setOf(clipId),
                    activeInspectorTab = adjustedTab,
                    selectedEffectId = null,
                    soloAuditionClipId = if (state.soloAuditionClipId != null) clipId else null
                )
            }
        }
    }

    fun toggleMultiSelectMode() {
        _uiState.update { state ->
            val next = !state.isMultiSelectMode
            state.copy(
                isMultiSelectMode = next,
                statusToast = if (next) "Multi-select enabled: tap clips to group transform" else null
            )
        }
    }

    fun toggleClipInMultiSelect(clipId: String) {
        _uiState.update { state ->
            val nextIds = if (clipId in state.selectedClipIds) {
                state.selectedClipIds - clipId
            } else {
                state.selectedClipIds + clipId
            }
            state.copy(
                selectedClipIds = nextIds,
                isMultiSelectMode = nextIds.size > 1,
                contextMenuClipId = null
            )
        }
    }

    fun hitTestAndSelectAt(tapX: Float, tapY: Float, canvasWidth: Float, canvasHeight: Float) {
        val state = _uiState.value
        val hit = TransformMath.hitTestClips(
            tracks = state.project.tracks,
            clips = state.project.clips,
            playheadMs = state.playheadMs,
            tapX = tapX,
            tapY = tapY,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight
        )
        if (hit != null) {
            selectClip(hit.id, additive = state.isMultiSelectMode)
        } else if (!state.isMultiSelectMode) {
            selectClip(null)
        }
    }

    fun openClipContextMenu(clipId: String) {
        _uiState.update { state ->
            val nextIds = if (clipId in state.selectedClipIds) state.selectedClipIds else setOf(clipId)
            state.copy(selectedClipIds = nextIds, contextMenuClipId = clipId)
        }
    }

    fun dismissClipContextMenu() {
        _uiState.update { it.copy(contextMenuClipId = null) }
    }

    fun setActiveInspectorTab(tab: ActiveInspectorTab) {
        _uiState.update { state ->
            val nextTab = if (state.activeInspectorTab == tab && tab != ActiveInspectorTab.NONE) {
                ActiveInspectorTab.NONE
            } else {
                tab
            }
            state.copy(
                activeInspectorTab = nextTab,
                selectedEffectId = null
            )
        }
    }

    fun closeInspectorTab() {
        _uiState.update { it.copy(activeInspectorTab = ActiveInspectorTab.NONE, selectedEffectId = null) }
    }

    fun setAudioInspectorSubTab(subTab: AudioInspectorSubTab) {
        _uiState.update { it.copy(audioInspectorSubTab = subTab, selectedEffectId = null) }
    }

    fun toggleEffectsGridMode() {
        _uiState.update { it.copy(isEffectsGridMode = !it.isEffectsGridMode) }
    }

    fun toggleSnap() {
        _uiState.update { state ->
            val next = !state.isSnapEnabled
            state.copy(
                isSnapEnabled = next,
                snapGuideMs = null,
                statusToast = if (next) "Magnetic snap ON" else "Magnetic snap OFF"
            )
        }
    }

    fun setShowTrackTypeChooser(show: Boolean) {
        _uiState.update { it.copy(showTrackTypeChooser = show) }
    }

    fun toggleKeyframePanel() {
        setActiveInspectorTab(ActiveInspectorTab.KEYFRAMES)
    }

    fun toggleEffectsPanel() {
        val clip = _uiState.value.selectedClip
        val tab = if (clip?.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX else ActiveInspectorTab.EFFECTS
        setActiveInspectorTab(tab)
    }

    fun selectEffect(effectId: String?) {
        _uiState.update { it.copy(selectedEffectId = effectId) }
    }

    fun toggleAutoKeyframe() {
        _uiState.update { state ->
            val next = !state.autoKeyframeEnabled
            state.copy(
                autoKeyframeEnabled = next,
                statusToast = if (next) "Auto Keyframe ON" else "Auto Keyframe OFF"
            )
        }
    }

    fun toggleLayoutFlip() {
        _uiState.update { it.copy(isLayoutFlipped = !it.isLayoutFlipped) }
    }

    fun setShowNewProjectDialog(show: Boolean) {
        _uiState.update { it.copy(showNewProjectDialog = show) }
    }

    fun setTimelineZoom(pxPerSec: Float) {
        _uiState.update { it.copy(timelineZoomPxPerSec = pxPerSec.coerceIn(36f, 220f)) }
    }

    fun setMediaFilter(filter: MediaFilter) {
        _uiState.update { it.copy(mediaFilter = filter) }
    }

    fun setScopeMode(mode: ScopeMode) {
        _uiState.update { it.copy(scopeMode = mode) }
        if (mode != ScopeMode.TIMELINE) {
            requestRenderFrame(computeScopes = true, fastMode = false)
        }
    }

    fun setColorSubTab(tab: ColorSubTab) {
        _uiState.update { it.copy(colorSubTab = tab) }
    }

    fun toggleBypassGrade() {
        _uiState.update { it.copy(bypassGrade = !it.bypassGrade) }
        requestRenderFrame(computeScopes = true, fastMode = false)
    }

    fun toggleFullscreenPreview() {
        _uiState.update { it.copy(isFullscreenPreview = !it.isFullscreenPreview) }
    }

    fun setShowMediaSheet(show: Boolean) {
        _uiState.update { it.copy(showMediaSheet = show) }
    }

    fun toggleSideMediaPanel() {
        _uiState.update { it.copy(showSideMediaPanel = !it.showSideMediaPanel) }
    }

    fun setShowProjectsSheet(show: Boolean) {
        _uiState.update { it.copy(showProjectsSheet = show) }
    }

    fun setShowInfoSheet(show: Boolean) {
        _uiState.update { it.copy(showInfoSheet = show) }
    }

    fun openTextDialog(asCaption: Boolean = false, editClipId: String? = null) {
        _uiState.update {
            it.copy(
                showTextDialog = true,
                textDialogAsCaption = asCaption,
                editingTextClipId = editClipId
            )
        }
    }

    fun setShowTextDialog(show: Boolean) {
        _uiState.update { it.copy(showTextDialog = show, editingTextClipId = null) }
    }

    fun clearToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun toggleProxyMode() {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(proxyEnabled = !proj.proxyEnabled)
        }
    }

    fun toggleHdrMode() {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(isHdr = !proj.isHdr)
        }
    }

    private fun ensureTrackForCategory(
        tracks: List<TimelineTrack>,
        category: TrackCategory,
        preferTop: Boolean = false
    ): Pair<List<TimelineTrack>, TimelineTrack> {
        val existing = if (preferTop) tracks.firstOrNull { it.category == category }
        else tracks.lastOrNull { it.category == category }
        if (existing != null) return tracks to existing

        val created = TimelineEngine.createTrackForCategory(tracks, category)
        val updated = when (category) {
            TrackCategory.AUDIO -> tracks + created
            TrackCategory.TEXT, TrackCategory.GRAPHICS -> listOf(created) + tracks
            TrackCategory.VIDEO -> {
                val firstAudio = tracks.indexOfFirst { it.isAudio }
                if (firstAudio >= 0) tracks.toMutableList().apply { add(firstAudio, created) }
                else tracks + created
            }
        }
        return updated to created
    }

    fun importMediaUris(uris: List<Uri>, forcedType: MediaType? = null, addToTimeline: Boolean = true) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = mutableListOf<MediaAsset>()
            for (uri in uris) {
                MediaPipeline.importMediaUri(appContext, uri, forcedType)?.let { imported.add(it) }
            }
            if (imported.isEmpty()) {
                _uiState.update { it.copy(statusToast = "Could not import selected media.") }
                return@launch
            }
            commitProjectMutation { proj ->
                val updatedAssets = imported + proj.assets
                if (!addToTimeline) {
                    proj.copy(assets = updatedAssets)
                } else {
                    var currentTracks = proj.tracks
                    var currentClips = proj.clips
                    var cursor = _uiState.value.playheadMs
                    for (asset in imported) {
                        val (nextTracks, nextClips, placed) = insertAssetAtTime(
                            tracks = currentTracks,
                            clips = currentClips,
                            asset = asset,
                            desiredStartMs = cursor,
                            explicitTrackId = null
                        )
                        currentTracks = nextTracks
                        currentClips = nextClips
                        cursor = placed.endTimeMs
                    }
                    proj.copy(assets = updatedAssets, tracks = currentTracks, clips = currentClips)
                }
            }
            refreshMissingThumbnails()
            _uiState.update {
                it.copy(
                    showMediaSheet = false,
                    statusToast = "Imported ${imported.size} clip${if (imported.size > 1) "s" else ""}"
                )
            }
        }
    }

    fun addAssetToTimeline(asset: MediaAsset, explicitTrackId: String? = null) {
        var addedId: String? = null
        commitProjectMutation { proj ->
            val (nextTracks, nextClips, placed) = insertAssetAtTime(
                tracks = proj.tracks,
                clips = proj.clips,
                asset = asset,
                desiredStartMs = _uiState.value.playheadMs,
                explicitTrackId = explicitTrackId
            )
            addedId = placed.id
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(addedId),
                showMediaSheet = false
            )
        }
        refreshMissingThumbnails()
    }

    /**
     * Drops an asset dragged from Media Bin directly onto a timeline slot index & time position.
     * Automatically spawns a matching category track when dropped above/between mismatched tracks
     * or over an existing clip, and creates linked Video+Audio clips when asset.hasAudio == true.
     */
    fun dropAssetOnTimeline(
        asset: MediaAsset,
        targetTrackSlotIndex: Int,
        dropTimeMs: Long
    ) {
        val safeStart = dropTimeMs.coerceAtLeast(0L)
        var droppedId: String? = null
        commitProjectMutation { proj ->
            val category = when (asset.type) {
                MediaType.AUDIO -> TrackCategory.AUDIO
                MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
                MediaType.IMAGE, MediaType.GRAPHICS -> TrackCategory.GRAPHICS
                MediaType.VIDEO -> TrackCategory.VIDEO
            }
            var tracks = proj.tracks
            val destTrack: TimelineTrack = if (targetTrackSlotIndex in tracks.indices) {
                val cand = tracks[targetTrackSlotIndex]
                val overlaps = proj.clips.any {
                    it.trackId == cand.id && safeStart < it.endTimeMs && (safeStart + asset.durationMs) > it.startTimeMs
                }
                if (cand.category == category && !cand.isLocked && !overlaps) {
                    cand
                } else {
                    val created = TimelineEngine.createTrackForCategory(tracks, category)
                    val insertIdx = if (category == TrackCategory.AUDIO) {
                        (targetTrackSlotIndex + 1).coerceIn(0, tracks.size)
                    } else {
                        targetTrackSlotIndex.coerceIn(0, tracks.size)
                    }
                    tracks = tracks.toMutableList().apply { add(insertIdx, created) }
                    created
                }
            } else {
                val created = TimelineEngine.createTrackForCategory(tracks, category)
                tracks = if (targetTrackSlotIndex < 0 && category != TrackCategory.AUDIO) {
                    listOf(created) + tracks
                } else {
                    tracks + created
                }
                created
            }

            val (nextTracks, nextClips, placed) = insertAssetAtTime(
                tracks = tracks,
                clips = proj.clips,
                asset = asset,
                desiredStartMs = safeStart,
                explicitTrackId = destTrack.id
            )
            droppedId = placed.id
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(droppedId),
                showMediaSheet = false,
                statusToast = "Dropped ${asset.name}"
            )
        }
        refreshMissingThumbnails()
    }

    private fun insertAssetAtTime(
        tracks: List<TimelineTrack>,
        clips: List<TimelineClip>,
        asset: MediaAsset,
        desiredStartMs: Long,
        explicitTrackId: String?
    ): Triple<List<TimelineTrack>, List<TimelineClip>, TimelineClip> {
        val category = when (asset.type) {
            MediaType.AUDIO -> TrackCategory.AUDIO
            MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
            MediaType.IMAGE, MediaType.GRAPHICS -> TrackCategory.GRAPHICS
            MediaType.VIDEO -> TrackCategory.VIDEO
        }
        val (tracksWithMain, mainTrack) = if (explicitTrackId != null) {
            tracks to (tracks.firstOrNull { it.id == explicitTrackId }
                ?: TimelineEngine.createTrackForCategory(tracks, category))
        } else {
            ensureTrackForCategory(tracks, category, preferTop = category != TrackCategory.VIDEO)
        }

        val linkId = if (asset.type == MediaType.VIDEO && asset.hasAudio) UUID.randomUUID().toString() else null
        val isOverlay = mainTrack.id != "V1" && asset.type != MediaType.AUDIO
        val dur = asset.durationMs.coerceAtLeast(1500L)

        val rawClip = TimelineClip(
            assetId = asset.id,
            name = asset.name,
            uriString = asset.uriString,
            proxyUriString = asset.proxyPath,
            type = asset.type,
            trackId = mainTrack.id,
            startTimeMs = desiredStartMs.coerceAtLeast(0L),
            durationMs = dur,
            sourceDurationMs = dur,
            sourceWidth = asset.width,
            sourceHeight = asset.height,
            linkedGroupId = linkId,
            transform = if (isOverlay && asset.type != MediaType.TEXT && asset.type != MediaType.CAPTION) {
                ClipTransform(scale = 0.55f, offsetX = 0f, offsetY = 0f)
            } else ClipTransform(),
            thumbnailPaths = listOfNotNull(asset.thumbnailPath),
            waveformPeaks = asset.waveformPeaks
        )
        val placedMain = TimelineEngine.placeClipNonOverlapping(clips, rawClip)
        var updatedTracks = tracksWithMain
        var updatedClips = clips + placedMain

        // Spawn linked Audio clip on an Audio track if video contains audio
        if (linkId != null) {
            val (tWithAudio, audioTrack) = ensureTrackForCategory(updatedTracks, TrackCategory.AUDIO)
            updatedTracks = tWithAudio
            val rawAudio = TimelineClip(
                assetId = asset.id,
                name = "${asset.name.substringBeforeLast('.')} (Audio)",
                uriString = asset.uriString,
                type = MediaType.AUDIO,
                trackId = audioTrack.id,
                startTimeMs = placedMain.startTimeMs,
                durationMs = placedMain.durationMs,
                sourceDurationMs = placedMain.sourceDurationMs,
                linkedGroupId = linkId,
                waveformPeaks = asset.waveformPeaks
            )
            val placedAudio = TimelineEngine.placeClipNonOverlapping(updatedClips, rawAudio)
            updatedClips = updatedClips + placedAudio
        }

        return Triple(updatedTracks, updatedClips, placedMain)
    }

    private fun refreshMissingThumbnails() {
        viewModelScope.launch {
            val currentClips = _uiState.value.project.clips
            val needsThumbs = currentClips.filter {
                it.thumbnailPaths.size <= 1 && it.type == MediaType.VIDEO && it.uriString.isNotBlank()
            }
            for (clip in needsThumbs) {
                val strip = MediaPipeline.extractClipFilmstrip(appContext, clip, 4)
                if (strip.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            project = state.project.copy(
                                clips = state.project.clips.map { c ->
                                    if (c.id == clip.id) c.copy(thumbnailPaths = strip) else c
                                }
                            )
                        )
                    }
                }
            }
        }
        refreshMissingWaveforms()
    }

    private fun refreshMissingWaveforms() {
        viewModelScope.launch {
            val proj = _uiState.value.project
            val needsPeaks = proj.clips.filter {
                it.type == MediaType.AUDIO && it.waveformPeaks.isEmpty() && it.uriString.isNotBlank()
            }
            for (clip in needsPeaks) {
                val peaks = AudioWaveformExtractor.extractPeaks(clip.uriString, clip.sourceDurationMs)
                if (peaks.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            project = state.project.copy(
                                clips = state.project.clips.map { c ->
                                    if (c.uriString == clip.uriString && c.waveformPeaks.isEmpty()) {
                                        c.copy(waveformPeaks = peaks)
                                    } else c
                                }
                            )
                        )
                    }
                }
            }
        }
    }

    fun addOrUpdateTextOverlay(text: String, colorHex: Long = 0xFFFFFFFF) {
        if (text.isBlank()) return
        val editId = _uiState.value.editingTextClipId
        if (editId != null) {
            commitProjectMutation { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == editId) c.copy(name = text.take(18), textContent = text, textColorHex = colorHex)
                    else c
                })
            }
            _uiState.update { it.copy(showTextDialog = false, editingTextClipId = null) }
            return
        }

        val asCaption = _uiState.value.textDialogAsCaption
        val mediaType = if (asCaption) MediaType.CAPTION else MediaType.TEXT
        var createdId: String? = null
        commitProjectMutation { proj ->
            val (nextTracks, textTrack) = ensureTrackForCategory(proj.tracks, TrackCategory.TEXT, preferTop = true)
            val asset = MediaAsset(
                name = text.take(18),
                uriString = "",
                type = mediaType,
                durationMs = 3500L
            )
            val rawClip = TimelineClip(
                assetId = asset.id,
                name = text.take(18),
                uriString = "",
                type = mediaType,
                trackId = textTrack.id,
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                textContent = text,
                textColorHex = colorHex
            )
            val placed = TimelineEngine.placeClipNonOverlapping(proj.clips, rawClip)
            createdId = placed.id
            proj.copy(
                assets = listOf(asset) + proj.assets,
                tracks = nextTracks,
                clips = proj.clips + placed
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(createdId),
                showTextDialog = false,
                editingTextClipId = null
            )
        }
    }

    fun addGraphicBadgeClip(label: String = "Lower 3rd") {
        var createdId: String? = null
        commitProjectMutation { proj ->
            val (nextTracks, gfxTrack) = ensureTrackForCategory(proj.tracks, TrackCategory.GRAPHICS, preferTop = true)
            val asset = MediaAsset(
                name = label,
                uriString = "",
                type = MediaType.GRAPHICS,
                durationMs = 3500L
            )
            val rawClip = TimelineClip(
                assetId = asset.id,
                name = label,
                uriString = "",
                type = MediaType.GRAPHICS,
                trackId = gfxTrack.id,
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height
            )
            val placed = TimelineEngine.placeClipNonOverlapping(proj.clips, rawClip)
            createdId = placed.id
            proj.copy(
                assets = listOf(asset) + proj.assets,
                tracks = nextTracks,
                clips = proj.clips + placed
            )
        }
        _uiState.update { it.copy(selectedClipIds = setOfNotNull(createdId)) }
    }

    fun splitSelectedClipAtPlayhead() {
        val clip = _uiState.value.selectedClip ?: return
        val playhead = _uiState.value.playheadMs
        if (playhead <= clip.startTimeMs + 150L || playhead >= clip.endTimeMs - 150L) {
            _uiState.update { it.copy(statusToast = "Move playhead inside the clip to split.") }
            return
        }
        val beforeIds = _uiState.value.project.clips.map { it.id }.toSet()
        commitProjectMutation { proj ->
            proj.copy(clips = TimelineEngine.splitClipAt(proj.clips, clip.id, playhead))
        }
        val rightId = _uiState.value.project.clips.firstOrNull { it.id !in beforeIds && it.trackId == clip.trackId }?.id
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(rightId ?: clip.id),
                contextMenuClipId = null,
                statusToast = "Split at playhead"
            )
        }
    }

    fun duplicateSelectedClip() {
        val clip = _uiState.value.selectedClip ?: return
        val copy = clip.copy(
            id = UUID.randomUUID().toString(),
            startTimeMs = clip.endTimeMs,
            linkedGroupId = null
        )
        val placed = TimelineEngine.placeClipNonOverlapping(_uiState.value.project.clips, copy)
        commitProjectMutation { proj -> proj.copy(clips = proj.clips + placed) }
        _uiState.update { it.copy(selectedClipIds = setOf(placed.id), contextMenuClipId = null) }
    }

    fun unlinkClip(clipId: String) {
        val target = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val gid = target.linkedGroupId ?: return
        commitProjectMutation { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.linkedGroupId == gid) c.copy(linkedGroupId = null) else c
            })
        }
        _uiState.update { it.copy(contextMenuClipId = null, statusToast = "Unlinked Video & Audio") }
    }

    fun deleteSelectedClip() {
        val ids = _uiState.value.selectedClipIds
        if (ids.isEmpty()) return
        commitProjectMutation { proj ->
            proj.copy(clips = proj.clips.filterNot { it.id in ids })
        }
        _uiState.update {
            it.copy(
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null
            )
        }
    }

    fun rippleDeleteSelectedClip() {
        val clip = _uiState.value.selectedClip ?: return
        commitProjectMutation { proj ->
            proj.copy(clips = TimelineEngine.rippleDelete(proj.tracks, proj.clips, clip.id))
        }
        _uiState.update {
            it.copy(
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                statusToast = "Ripple deleted ${clip.name}"
            )
        }
    }

    fun moveClipTrack(clipId: String, deltaTrack: Int) {
        val state = _uiState.value
        val curIdx = state.project.tracks.indexOfFirst { it.id == state.project.clips.firstOrNull { c -> c.id == clipId }?.trackId }
        if (curIdx < 0) return
        val clip = state.project.clips.first { it.id == clipId }
        moveClipWithVerticalTarget(clipId, clip.startTimeMs, curIdx + deltaTrack)
        _uiState.update { it.copy(contextMenuClipId = null) }
    }

    fun trimClipEdges(clipId: String, deltaStartMs: Long, deltaEndMs: Long) {
        commitProjectMutation(recordUndo = false, fastMode = true) { proj ->
            proj.copy(clips = TimelineEngine.trimClipNonOverlapping(proj.clips, clipId, deltaStartMs, deltaEndMs))
        }
    }

    fun moveClipStart(clipId: String, newStartMs: Long) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        commitProjectMutation(recordUndo = false, fastMode = true) { proj ->
            proj.copy(
                clips = TimelineEngine.moveClipGroupNonOverlapping(
                    clips = proj.clips,
                    clipId = clipId,
                    desiredStartMs = newStartMs,
                    targetTrackId = clip.trackId
                )
            )
        }
    }

    fun updateDragSnapPreview(clipId: String, candidateStartMs: Long) {
        val st = _uiState.value
        val clip = st.project.clips.firstOrNull { it.id == clipId } ?: return
        val (_, guide) = TimelineEngine.snapStartTime(
            clips = st.project.clips,
            movingClipId = clipId,
            desiredStartMs = candidateStartMs,
            clipDurationMs = clip.durationMs,
            playheadMs = st.playheadMs,
            snapEnabled = st.isSnapEnabled
        )
        if (st.snapGuideMs != guide) {
            _uiState.update { it.copy(snapGuideMs = guide) }
        }
    }

    fun clearDragSnapPreview() {
        if (_uiState.value.snapGuideMs != null) {
            _uiState.update { it.copy(snapGuideMs = null) }
        }
    }

    fun moveClipWithVerticalTarget(clipId: String, newStartMs: Long, targetTrackSlotIndex: Int) {
        val state = _uiState.value
        val moving = state.project.clips.firstOrNull { it.id == clipId } ?: return
        val (snappedStartMs, _) = TimelineEngine.snapStartTime(
            clips = state.project.clips,
            movingClipId = clipId,
            desiredStartMs = newStartMs,
            clipDurationMs = moving.durationMs,
            playheadMs = state.playheadMs,
            snapEnabled = state.isSnapEnabled
        )
        _uiState.update { it.copy(snapGuideMs = null) }
        commitProjectMutation(recordUndo = true, fastMode = true) { proj ->
            val (nextTracks, nextClips) = TimelineEngine.moveClipWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                clipId = clipId,
                desiredStartMs = snappedStartMs,
                targetTrackSlotIndex = targetTrackSlotIndex
            )
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
    }

    fun applyGroupTransformDelta(
        deltaX: Float = 0f,
        deltaY: Float = 0f,
        scaleMultiplier: Float = 1f,
        deltaRotationDeg: Float = 0f
    ) {
        val state = _uiState.value
        val ids = state.selectedClipIds
        if (ids.isEmpty()) return
        val playhead = state.playheadMs
        val autoKf = state.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(
                clips = TransformMath.applyGroupTransformDelta(
                    clips = proj.clips,
                    selectedIds = ids,
                    playheadMs = playhead,
                    deltaX = deltaX,
                    deltaY = deltaY,
                    scaleMultiplier = scaleMultiplier,
                    deltaRotationDeg = deltaRotationDeg,
                    autoKeyframe = autoKf
                )
            )
        }
    }

    fun updateClipTransform(clipId: String, transform: ClipTransform) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else if (clip.keyframes.isNotEmpty() || autoKf) {
                    TransformMath.upsertKeyframe(clip, playhead, transform)
                } else {
                    clip.copy(transform = transform)
                }
            })
        }
    }

    fun updateClipOpacity(clipId: String, opacity: Float) {
        val playhead = _uiState.value.playheadMs
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val eval = TransformMath.evaluateAt(clip, playhead).copy(opacity = opacity.coerceIn(0f, 1f))
        updateClipTransform(clipId, eval)
    }

    fun resetClipTransform(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else if (clip.keyframes.isNotEmpty()) {
                    TransformMath.upsertKeyframe(clip, playhead, ClipTransform())
                } else {
                    clip.copy(transform = ClipTransform())
                }
            })
        }
        _uiState.update { it.copy(contextMenuClipId = null) }
    }

    fun toggleKeyframeAtPlayhead(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id == clipId) TransformMath.toggleKeyframeAt(clip, playhead) else clip
            })
        }
    }

    fun jumpToPrevKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = clip.keyframes.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = clip.keyframes.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    // --- Effects CRUD, Clip-Range Slider & Keyframing ---

    fun addEffectToSelectedClip(type: EffectType) {
        val clip = _uiState.value.selectedClip ?: return
        val existing = clip.effects.firstOrNull { it.type == type }
        if (existing != null) {
            _uiState.update {
                it.copy(
                    selectedEffectId = existing.id,
                    activeInspectorTab = if (clip.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX else ActiveInspectorTab.EFFECTS
                )
            }
            return
        }
        val newEffect = ClipEffect(
            type = type,
            enabled = true,
            intensity = 0.65f,
            rangeStartMs = 0L,
            rangeEndMs = clip.durationMs.coerceAtLeast(400L)
        )
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clip.id) c.copy(effects = c.effects + newEffect) else c
            })
        }
        _uiState.update {
            it.copy(
                selectedEffectId = newEffect.id,
                activeInspectorTab = if (clip.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX else ActiveInspectorTab.EFFECTS
            )
        }
    }

    fun toggleEffectTypeSwitch(clipId: String, type: EffectType) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val existing = clip.effects.firstOrNull { it.type == type }
        if (existing != null) {
            toggleEffectEnabled(clipId, existing.id)
        } else {
            val newEffect = ClipEffect(
                type = type,
                enabled = true,
                intensity = 0.65f,
                rangeStartMs = 0L,
                rangeEndMs = clip.durationMs.coerceAtLeast(400L)
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == clipId) c.copy(effects = c.effects + newEffect) else c
                })
            }
        }
    }

    fun openEffectDetail(clipId: String, type: EffectType) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val existing = clip.effects.firstOrNull { it.type == type }
        if (existing != null) {
            _uiState.update { it.copy(selectedEffectId = existing.id) }
        } else {
            val newEffect = ClipEffect(
                type = type,
                enabled = true,
                intensity = 0.65f,
                rangeStartMs = 0L,
                rangeEndMs = clip.durationMs.coerceAtLeast(400L)
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == clipId) c.copy(effects = c.effects + newEffect) else c
                })
            }
            _uiState.update { it.copy(selectedEffectId = newEffect.id) }
        }
    }

    fun updateEffectParams(
        clipId: String,
        effectId: String,
        intensity: Float? = null,
        secondaryParam: Float? = null,
        tertiaryParam: Float? = null,
        presetName: String? = null
    ) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id != effectId) eff
                        else {
                            val next1 = intensity?.coerceIn(0f, 1f) ?: eff.intensity
                            val next2 = secondaryParam?.coerceIn(0f, 1f) ?: eff.secondaryParam
                            val next3 = tertiaryParam?.coerceIn(0f, 1f) ?: eff.tertiaryParam
                            val base = eff.copy(
                                intensity = next1,
                                secondaryParam = next2,
                                tertiaryParam = next3,
                                presetName = presetName ?: eff.presetName
                            )
                            if (eff.keyframes.isNotEmpty() || autoKf) {
                                TransformMath.upsertEffectKeyframe(
                                    effect = base,
                                    localMs = localMs,
                                    intensity = next1,
                                    secondaryParam = next2,
                                    tertiaryParam = next3
                                )
                            } else {
                                base
                            }
                        }
                    })
                }
            })
        }
    }

    fun resetEffect(clipId: String, effectId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { eff ->
                    if (eff.id == effectId) eff.copy(
                        intensity = 0.5f,
                        secondaryParam = 0.45f,
                        tertiaryParam = 0.35f,
                        presetName = "Default",
                        keyframes = emptyList()
                    ) else eff
                })
            })
        }
    }

    fun removeEffect(clipId: String, effectId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(effects = c.effects.filterNot { it.id == effectId }) else c
            })
        }
        _uiState.update { state ->
            state.copy(selectedEffectId = if (state.selectedEffectId == effectId) null else state.selectedEffectId)
        }
    }

    fun toggleEffectEnabled(clipId: String, effectId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { e -> if (e.id == effectId) e.copy(enabled = !e.enabled) else e })
            })
        }
    }

    fun updateEffectIntensity(clipId: String, effectId: String, intensity: Float) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id != effectId) eff
                        else if (eff.keyframes.isNotEmpty() || autoKf) {
                            val (_, cur2, cur3) = TransformMath.evaluateEffectParams(eff, localMs)
                            TransformMath.upsertEffectKeyframe(
                                effect = eff,
                                localMs = localMs,
                                intensity = intensity,
                                secondaryParam = cur2,
                                tertiaryParam = cur3
                            )
                        } else {
                            eff.copy(intensity = intensity.coerceIn(0f, 1f))
                        }
                    })
                }
            })
        }
    }

    fun updateEffectRange(clipId: String, effectId: String, rangeStartMs: Long, rangeEndMs: Long) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { eff ->
                    if (eff.id != effectId) eff
                    else {
                        val s = rangeStartMs.coerceIn(0L, (c.durationMs - 150L).coerceAtLeast(0L))
                        val e = rangeEndMs.coerceIn((s + 150L).coerceAtMost(c.durationMs), c.durationMs)
                        eff.copy(rangeStartMs = s, rangeEndMs = e)
                    }
                })
            })
        }
    }

    fun toggleEffectKeyframeAtPlayhead(clipId: String, effectId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id == effectId) TransformMath.toggleEffectKeyframeAt(eff, localMs) else eff
                    })
                }
            })
        }
    }

    fun jumpToPrevEffectKeyframe(clipId: String, effectId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val eff = clip.effects.firstOrNull { it.id == effectId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = eff.keyframes.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextEffectKeyframe(clipId: String, effectId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val eff = clip.effects.firstOrNull { it.id == effectId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = eff.keyframes.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    // --- Audio & Speed Tools ---

    fun toggleClipMute(clipId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id == clipId) clip.copy(muted = !clip.muted) else clip
            })
        }
    }

    fun updateClipVolume(clipId: String, volume: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(volume = volume.coerceIn(0f, 2f), muted = volume <= 0.01f) else c
            })
        }
    }

    fun updateClipFade(clipId: String, fadeInMs: Long, fadeOutMs: Long) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(
                    fadeInMs = fadeInMs.coerceIn(0L, c.durationMs / 2),
                    fadeOutMs = fadeOutMs.coerceIn(0L, c.durationMs / 2)
                ) else c
            })
        }
    }

    fun updateAudioEq(clipId: String, lowDb: Float, midDb: Float, highDb: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(
                    eqLowDb = lowDb.coerceIn(-12f, 12f),
                    eqMidDb = midDb.coerceIn(-12f, 12f),
                    eqHighDb = highDb.coerceIn(-12f, 12f)
                ) else c
            })
        }
    }

    fun updateAudioPitch(clipId: String, semitones: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(pitchSemitones = semitones.coerceIn(-12f, 12f)) else c
            })
        }
    }

    fun setClipTransition(clipId: String, transition: ClipTransition?) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val sanitized = transition?.takeIf { it.type != GLTransitionType.NONE }?.let {
                        it.copy(durationMs = it.durationMs.coerceIn(200L, (c.durationMs / 2).coerceAtLeast(300L)))
                    }
                    c.copy(transitionIn = sanitized)
                }
            })
        }
    }

    fun cycleClipSpeed(clipId: String) {
        val speeds = listOf(0.5f, 1.0f, 1.5f, 2.0f)
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id == clipId) {
                    val idx = speeds.indexOfFirst { kotlin.math.abs(it - clip.speed) < 0.05f }
                    val nextSpeed = speeds[(idx + 1) % speeds.size]
                    val newDur = ((clip.sourceDurationMs - clip.trimStartMs) / nextSpeed).toLong().coerceAtLeast(400L)
                    clip.copy(speed = nextSpeed, durationMs = newDur)
                } else clip
            })
        }
    }

    fun toggleTrackLock(trackId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isLocked = !t.isLocked) else t
            })
        }
    }

    fun toggleTrackVisible(trackId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isVisible = !t.isVisible) else t
            })
        }
    }

    fun toggleTrackMute(trackId: String) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isMuted = !t.isMuted) else t
            })
        }
    }

    fun addTrack(isAudio: Boolean) {
        addTrackOfCategory(if (isAudio) TrackCategory.AUDIO else TrackCategory.VIDEO)
    }

    fun addTrackOfCategory(category: TrackCategory) {
        var addedLabel = ""
        commitProjectMutation(pruneEmpty = false) { proj ->
            val newTrack = TimelineEngine.createTrackForCategory(proj.tracks, category, keepWhileEmpty = true)
            addedLabel = newTrack.label
            val updated = when (category) {
                TrackCategory.AUDIO -> proj.tracks + newTrack
                TrackCategory.TEXT, TrackCategory.GRAPHICS -> listOf(newTrack) + proj.tracks
                TrackCategory.VIDEO -> {
                    val firstAudio = proj.tracks.indexOfFirst { it.isAudio }
                    if (firstAudio >= 0) proj.tracks.toMutableList().apply { add(firstAudio, newTrack) }
                    else proj.tracks + newTrack
                }
            }
            proj.copy(tracks = updated)
        }
        _uiState.update {
            it.copy(
                showTrackTypeChooser = false,
                statusToast = "Added ${category.displayName} track $addedLabel"
            )
        }
    }

    fun updateColorGrade(clipId: String, grade: ColorGrade, recordUndo: Boolean = false) {
        commitProjectMutation(recordUndo = recordUndo, fastMode = !recordUndo, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(colorGrade = grade) else c
            })
        }
    }

    fun resetColorGrade(clipId: String) {
        updateColorGrade(clipId, ColorGrade(), recordUndo = true)
    }

    fun saveProjectNow() {
        viewModelScope.launch(Dispatchers.IO) {
            MediaPipeline.saveProject(appContext, _uiState.value.project)
            val all = MediaPipeline.loadAllProjects(appContext)
            _uiState.update {
                it.copy(
                    savedProjects = all,
                    hasUnsavedChanges = false,
                    statusToast = "Saved ${_uiState.value.project.name}.graden"
                )
            }
        }
    }

    fun createNewProject(
        name: String,
        aspectPreset: SocialAspectPreset = SocialAspectPreset.LANDSCAPE_16_9,
        fps: Int = 30
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { "Cut Waiver ${aspectPreset.ratioLabel}" }
            val fresh = GradenProject(
                name = cleanName,
                fps = fps,
                width = aspectPreset.width,
                height = aspectPreset.height,
                aspectLabel = aspectPreset.ratioLabel,
                proxyEnabled = true,
                tracks = listOf(
                    TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false)
                ),
                assets = _uiState.value.project.assets.map { it.copy(fromOtherProject = true) }
            )
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, fresh) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            undoStack.clear()
            redoStack.clear()
            _uiState.update {
                it.copy(
                    project = fresh,
                    savedProjects = all,
                    playheadMs = 0L,
                    selectedClipIds = emptySet(),
                    showProjectsSheet = false,
                    showNewProjectDialog = false,
                    exportSettings = it.exportSettings.copy(fps = fps, customWidth = aspectPreset.width, customHeight = aspectPreset.height),
                    hasUnsavedChanges = false,
                    canUndo = false,
                    canRedo = false
                )
            }
            requestRenderFrame(computeScopes = true, fastMode = false)
        }
    }

    fun openProject(projectId: String) {
        val target = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return
        pause()
        undoStack.clear()
        redoStack.clear()
        _uiState.update {
            it.copy(
                project = target,
                playheadMs = 0L,
                selectedClipIds = emptySet(),
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                showProjectsSheet = false,
                hasUnsavedChanges = false,
                canUndo = false,
                canRedo = false
            )
        }
        requestRenderFrame(computeScopes = true, fastMode = false)
        refreshMissingThumbnails()
    }

    fun importProjectUri(uri: Uri, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val imported = MediaPipeline.importProjectFromUri(appContext, uri)
            if (imported == null) {
                _uiState.update { it.copy(statusToast = "Could not import project file (.graden)") }
                onResult(false)
                return@launch
            }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            undoStack.clear()
            redoStack.clear()
            _uiState.update {
                it.copy(
                    project = imported,
                    savedProjects = all,
                    playheadMs = 0L,
                    selectedClipIds = emptySet(),
                    activeInspectorTab = ActiveInspectorTab.NONE,
                    statusToast = "Imported ${imported.name}"
                )
            }
            requestRenderFrame(computeScopes = true, fastMode = false)
            onResult(true)
        }
    }

    fun renameProject(projectId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val target = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return@launch
            val renamed = target.copy(name = trimmed, updatedAtMs = System.currentTimeMillis())
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, renamed) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            _uiState.update { state ->
                state.copy(
                    project = if (state.project.id == projectId) renamed else state.project,
                    savedProjects = all,
                    statusToast = "Renamed to $trimmed"
                )
            }
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            val target = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return@launch
            val copyProj = target.copy(
                id = UUID.randomUUID().toString(),
                name = "${target.name} Copy",
                updatedAtMs = System.currentTimeMillis()
            )
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, copyProj) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            _uiState.update {
                it.copy(savedProjects = all, statusToast = "Duplicated ${target.name}")
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            MediaPipeline.deleteProject(appContext, projectId)
            val remaining = MediaPipeline.loadAllProjects(appContext)
            _uiState.update { it.copy(savedProjects = remaining) }
        }
    }

    fun updateExportFormat(format: ExportFormat) {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(format = format)) }
    }

    fun updateExportCodec(codec: VideoCodecOption) {
        val (hwSupported, hwName) = MediaPipeline.detectHardwareEncoderName(isHevc = codec == VideoCodecOption.H265)
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(codec = codec),
                hwEncoderSupported = hwSupported,
                hwEncoderName = hwName
            )
        }
    }

    fun updateExportBitDepth(bitDepth: BitDepthOption) {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(bitDepth = bitDepth)) }
    }

    fun updateExportResolution(preset: ResolutionPreset) {
        val bitrate = when (preset) {
            ResolutionPreset.P720 -> 6
            ResolutionPreset.TIMELINE -> 11
            ResolutionPreset.P1440 -> 18
            ResolutionPreset.UHD_4K -> 35
            ResolutionPreset.UHD_8K -> 80
            ResolutionPreset.CUSTOM -> _uiState.value.exportSettings.bitrateMbps
        }
        val proj = _uiState.value.project
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(
                    resolutionPreset = preset,
                    bitrateMbps = bitrate,
                    customWidth = if (preset == ResolutionPreset.TIMELINE) proj.width else it.exportSettings.customWidth,
                    customHeight = if (preset == ResolutionPreset.TIMELINE) proj.height else it.exportSettings.customHeight
                )
            )
        }
    }

    fun updateCustomResolution(width: Int, height: Int) {
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(
                    resolutionPreset = ResolutionPreset.CUSTOM,
                    customWidth = width,
                    customHeight = height
                )
            )
        }
    }

    fun updateExportFps(fps: Int) {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(fps = fps)) }
    }

    fun startExport() {
        val state = _uiState.value
        cancelExportFn?.invoke()
        cancelExportFn = MediaPipeline.startRealExport(
            context = appContext,
            project = state.project,
            settings = state.exportSettings,
            onStatus = { status ->
                _uiState.update { it.copy(exportStatus = status) }
            }
        )
    }

    fun cancelExport() {
        cancelExportFn?.invoke()
        cancelExportFn = null
        _uiState.update { it.copy(exportStatus = ExportStatus.Idle) }
    }

    fun dismissExportStatus() {
        _uiState.update { it.copy(exportStatus = ExportStatus.Idle) }
    }

    private fun requestRenderFrame(computeScopes: Boolean, fastMode: Boolean) {
        renderChannel.trySend(RenderRequest(computeScopes = computeScopes, fastMode = fastMode))
    }

    override fun onCleared() {
        renderChannel.close()
        cancelExportFn?.invoke()
        audioEngine.releaseAll()
        super.onCleared()
    }
}
