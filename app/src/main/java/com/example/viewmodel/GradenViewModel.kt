package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.AiReframeEngine
import com.example.engine.AppStorageManager
import com.example.engine.AudioInputDeviceOption
import com.example.engine.AudioMatcherEngine
import com.example.engine.AudioPlaybackEngine
import com.example.engine.AudioTrackRecorder
import com.example.engine.AudioWaveformExtractor
import com.example.engine.GpuPreviewCompositor
import com.example.engine.LayerPlaybackEngine
import com.example.engine.ReframeApplyMode
import com.example.engine.ReframeAspectTarget
import com.example.engine.ReframeSmoothness
import com.example.engine.TtsVoiceEngine
import com.example.engine.TtsVoiceInfo
import com.example.render.proxy.DeviceProfiler
import com.example.render.proxy.ProxyBuilder
import com.example.render.proxy.ProxyStore
import com.example.engine.MediaPipeline
import com.example.engine.StorageVolumeOption
import com.example.render.export.BackgroundRenderCoordinator
import com.example.render.export.BackgroundRenderService
import com.example.render.export.ExportEngine
import com.example.engine.OnnxModelBundle
import com.example.engine.OnnxModelStatus
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.ProjectArchiveManager
import com.example.engine.ScopeAnalyzer
import com.example.engine.ScopeData
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.SrtParserAndFontEngine
import com.example.engine.ActiveSpeakerReframeEngine
import com.example.engine.CompositingMathEngine
import com.example.engine.MulticamEngine
import com.example.engine.TextBasedEditingEngine
import com.example.engine.TimelineEngine
import com.example.engine.TransformMath
import com.example.engine.formatDurationShort
import com.example.model.ActiveInspectorTab
import com.example.model.AppAccentColor
import com.example.model.AppSettings
import com.example.model.AppThemeMode
import com.example.model.AudioInspectorSubTab
import com.example.model.AudioTransitionType
import com.example.model.BitDepthOption
import com.example.model.CaptionStylePreset
import com.example.model.ClipEffect
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ClipTransition
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.ColorSubTab
import com.example.model.Camera3DSpec
import com.example.model.CopiedClipEffects
import com.example.model.CubicBezier
import com.example.model.GaussianSplatCloudSpec
import com.example.model.MotionPathPoint
import com.example.model.MotionPathSpec
import com.example.model.MotionPathTemplateConfig
import com.example.model.Object3DSpec
import com.example.model.Primitive3DType
import com.example.model.TimelineMarker
import com.example.model.Viewport3DAxisLock
import com.example.model.Viewport3DCameraState
import com.example.model.Viewport3DGizmoMode
import com.example.model.Viewport3DViewPreset
import com.example.model.ViewportMode
import com.example.model.CutSilenceSettings
import com.example.model.EffectType
import com.example.model.ExportFormat
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.KeyCurvePoint
import com.example.model.KeyframeEase
import com.example.model.GLTransitionType
import com.example.model.GradenProject
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.MasterPlatformTarget
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MediaFolder
import com.example.model.MediaType
import com.example.model.PreviewQualityRatio
import com.example.model.RenderJobStatus
import com.example.model.RenderQueueItem
import com.example.model.ResolutionPreset
import com.example.model.ScopeMode
import com.example.model.ShapeType
import com.example.model.SocialAspectPreset
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.BlendMode
import com.example.model.CornerPinSpec
import com.example.model.FrameInterpolationMode
import com.example.model.MatteMode
import com.example.model.MeshWarpSpec
import com.example.model.MotionTrackerSpec
import com.example.model.MulticamAngle
import com.example.model.MulticamGroup
import android.util.Base64
import com.example.engine.DeviceAssetLibraryEngine
import com.example.engine.ai.AgentSkillsRegistry
import com.example.engine.ai.AiEditorOrchestrator
import com.example.engine.ai.AiToolHost
import com.example.engine.ai.AudioFileExporter
import com.example.engine.ai.ByokKeyVault
import com.example.engine.ai.ByokLlmClient
import com.example.engine.ai.LlmAudioAttachment
import com.example.engine.ai.LlmImageAttachment
import com.example.model.AgentAttachment
import com.example.model.AgentChatMessage
import com.example.model.AgentMentionRef
import com.example.model.AgentMessageRole
import com.example.model.AgentSkillId
import com.example.model.AiProviderProfile
import com.example.model.AiProviderType
import com.example.model.DeviceLibraryEntry
import com.example.model.LinkedAssetFolder
import com.example.model.ProceduralMotionSpec
import com.example.model.ReframeMode
import com.example.model.RotoRefinement
import com.example.model.TranscriptionEngineMode
import com.example.model.StabilizationSample
import com.example.model.StabilizationSpec
import com.example.model.TrackKeyframe
import com.example.model.VideoCodecOption
import com.example.model.VirtualCamera3D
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** One proxy job in flight, for the "Optimizing media…" indicator. */
data class ProxyUiJob(val assetId: String, val kind: ProxyStore.Kind, val percent: Int)

/**
 * Assets selected for deletion in the media bin. [assetIds] are the media files; [usedByClipIds]
 * are timeline clips that reference them (so the UI can warn the user they will be removed from
 * the timeline too). [folderId] is set when a folder is being deleted instead of files.
 */
data class PendingMediaDelete(
    val assetIds: Set<String> = emptySet(),
    val usedByClipIds: Set<String> = emptySet(),
    val folderId: String? = null,
    val folderName: String? = null,
    val folderIds: Set<String> = emptySet()
)

data class EditorUiState(
    val project: GradenProject = GradenProject(),
    val savedProjects: List<GradenProject> = emptyList(),
    val playheadMs: Long = 1250L,
    val isPlaying: Boolean = false,
    val selectedClipIds: Set<String> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val contextMenuClipId: String? = null,
    /** Clip whose keyframe-ease panel is open in the timeline bottom panel, if any. */
    val easePanelClipId: String? = null,
    val copiedEffects: CopiedClipEffects? = null,
    val activeInspectorTab: ActiveInspectorTab = ActiveInspectorTab.NONE,
    val audioInspectorSubTab: AudioInspectorSubTab = AudioInspectorSubTab.EFFECTS,
    val isEffectsGridMode: Boolean = true,
    val selectedEffectId: String? = null,
    val selectedMaskId: String? = null,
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
    val isColorWorkspaceActive: Boolean = false,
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
    val isBackgroundRendering: Boolean = false,
    /** Proxy job currently running ((assetId, kind, percent)); null when idle. */
    val proxyJob: ProxyUiJob? = null,
    /** (assetId, kind) → attempt count for retries in flight; shown as "retrying". */
    val proxyRetries: Map<Pair<String, ProxyStore.Kind>, Int> = emptyMap(),
    val hwEncoderSupported: Boolean = true,
    val hwEncoderName: String = "Qualcomm",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val appSettings: AppSettings = AppSettings(),
    val showSettingsDialog: Boolean = false,
    val showCaptionChooserDialog: Boolean = false,
    val audioMatchSourceClipId: String? = null,
    val onnxStatus: OnnxModelStatus = OnnxModelStatus(),
    val onnxDownloadProgress: Int? = null,
    val onnxDownloadMessage: String? = null,
    val isProcessingAiTask: Boolean = false,
    val aiTaskProgress: Int? = null,
    val aiTaskMessage: String? = null,
    val isImportingMedia: Boolean = false,
    val importProgressMessage: String? = null,
    val isInitializingApp: Boolean = true,
    val isLoadingProjectMedia: Boolean = false,
    val loadingStatusMessage: String? = null,
    val isPickingChromaColor: Boolean = false,
    val showTranscribeDialog: Boolean = false,
    val transcribeTargetClipId: String? = null,
    val aiToolsTargetClipId: String? = null,
    val showCutSilenceDialog: Boolean = false,
    val cutSilenceSettings: CutSilenceSettings = CutSilenceSettings(),
    val cutSilenceAnalysis: TimelineEngine.CutSilenceAnalysis? = null,
    val isAnalyzingSilence: Boolean = false,
    /** Assets awaiting delete confirmation; non-null shows the media bin delete dialog. */
    val pendingMediaDelete: PendingMediaDelete? = null,
    val isCropMode: Boolean = false,
    val storageVolumes: List<StorageVolumeOption> = emptyList(),
    val activeStorageId: String = "phone_internal",
    val isMigratingStorage: Boolean = false,
    val storageMigrationProgress: Int = 0,
    val storageMigrationMessage: String? = null,
    // Sequential Render Queue & dismissible toast notification
    val renderQueue: List<RenderQueueItem> = emptyList(),
    val isRenderToastVisible: Boolean = false,
    val renderToastMessage: String? = null,
    val renderToastJobId: String? = null,
    val renderToastIsError: Boolean = false,
    val renderToastIsDone: Boolean = false,
    val renderToastTick: Int = 0,
    // Dedicated Interpolation Tab target ("__GENERAL__" or a ClipEffect.id)
    val selectedInterpTargetId: String = "__GENERAL__",
    val editingMarkerId: String? = null,
    val viewport3DCamera: Viewport3DCameraState = Viewport3DCameraState(),
    // Audio track recording & microphone input routing
    val isRecordingAudio: Boolean = false,
    val recordingStartPlayheadMs: Long = 0L,
    val recordingElapsedMs: Long = 0L,
    val recordingLevel: Float = 0f,
    val recordingInputLabel: String = "System Default",
    val availableAudioInputs: List<AudioInputDeviceOption> = emptyList(),
    val recordPermissionDeniedMessage: String? = null,
    // Caption Batch Editor & AI/TTS Studio Modals
    val showBatchCaptionEditor: Boolean = false,
    val autoReframeClipId: String? = null,
    val voiceIsolateClipId: String? = null,
    val showTtsDialog: Boolean = false,
    val ttsVoices: List<TtsVoiceInfo> = emptyList(),
    val isLoadingTtsVoices: Boolean = false,
    val isSynthesizingTts: Boolean = false,
    val isTtsPreviewing: Boolean = false,
    // AI Editing Agent, Device Asset Library & BYOK Connectors
    val isAgentMode: Boolean = false,
    val agentMessages: List<AgentChatMessage> = emptyList(),
    val isAgentRunning: Boolean = false,
    val activeAgentStatus: String? = null,
    val selectedAgentSkill: AgentSkillId? = null,
    val pendingAgentAttachments: List<AgentAttachment> = emptyList(),
    val lastAgentCheckpointProject: GradenProject? = null,
    val linkedLibraryEntries: List<DeviceLibraryEntry> = emptyList(),
    val isRefreshingLibrary: Boolean = false,
    val allIndexedLibraryFiles: List<DeviceLibraryEntry> = emptyList(),
    val byokKeyPreviews: Map<String, String> = emptyMap(),
    val aiConnectionTestStatus: String? = null
) {
    val activeRenderJobCount: Int
        get() = renderQueue.count { it.status == RenderJobStatus.RENDERING || it.status == RenderJobStatus.QUEUED }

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

    private val _previewBitmapPlayheadMs = MutableStateFlow<Long?>(null)
    val previewBitmapPlayheadMs: StateFlow<Long?> = _previewBitmapPlayheadMs.asStateFlow()

    private val _scopeData = MutableStateFlow(ScopeData())
    val scopeData: StateFlow<ScopeData> = _scopeData.asStateFlow()

    private val undoStack = ArrayDeque<GradenProject>()
    private val redoStack = ArrayDeque<GradenProject>()
    private var lastUndoCoalesceKey: String? = null
    private var lastUndoCoalesceTimeMs: Long = 0L
    private val audioEngine = AudioPlaybackEngine()
    private val audioRecorder = AudioTrackRecorder()
    private val layerEngine = LayerPlaybackEngine(application)
    val laneActiveByTrack: Map<String, Int> get() = layerEngine.activeByTrack
    fun lanePlayer(trackId: String, slot: Int) = layerEngine.player(trackId, slot)

    val audioMeterSnapshot: StateFlow<AudioPlaybackEngine.AudioMeterSnapshot> = layerEngine.meterSnapshot

    private data class RenderRequest(
        val computeScopes: Boolean,
        val fastMode: Boolean,
        val generation: Long
    )

    private var playbackJob: Job? = null
    private var lastDisplayFrameMs: Long = 0L
    private var playbackHoldUntilMs: Long = 0L
    private var seekSettleUntilMs: Long = 0L
    private var pendingSeekTargetMs: Long? = null
    private var clockRunning: Boolean = false
    private var trimRefreshJob: Job? = null
    private var silenceScanJob: Job? = null

    /**
     * Builds playback/scrub/seekable proxies in the background, one at a time. Must be used from
     * the main thread. [onCodecPressure] releases the parked (non-active) lane slots so the
     * proxy job has a hardware codec available.
     */
    /** Assets imported during this app session; the proxy scope includes them even off-timeline. */
    private val sessionImportedAssetIds = mutableSetOf<String>()

    private val proxyBuilder = ProxyBuilder(
        context = application,
        onReady = { assetId, kind, path -> onProxyReady(assetId, kind, path) },
        onJob = { assetId, kind, percent ->
            _uiState.update {
                it.copy(
                    proxyRetries = if (kind == null) emptyMap() else it.proxyRetries,
                    proxyJob = if (kind == null || assetId.isBlank()) null else ProxyUiJob(assetId, kind, percent)
                )
            }
        },
        onRetry = { assetId, kind, attempt, _ ->
            _uiState.update {
                it.copy(proxyRetries = it.proxyRetries + ((assetId to kind) to attempt))
            }
        },
        onCodecPressure = {
            layerEngine.releaseIdleSlots()
            MediaPipeline.releaseExactFrameGrabber()
        },
        // The TransportBar Proxy Ratio setting wins over the device tier: what the user picks
        // in the viewport panel is what gets built (and re-built when changed). The tier only
        // remains as the pre-API-level fallback inside DeviceProfiler itself.
        playSideProvider = { _ -> playShortSideForRatio(_uiState.value.appSettings.proxyRatio) }
    )

    /** PLAY proxy short side for a user-visible Proxy Ratio (1:1 keeps source size). */
    private fun playShortSideForRatio(ratio: PreviewQualityRatio): Int = when (ratio) {
        PreviewQualityRatio.RATIO_1_1 -> ProxyStore.PLAY_SHORT_SIDE_FULL
        PreviewQualityRatio.RATIO_1_2 -> ProxyStore.PLAY_SHORT_SIDE
        PreviewQualityRatio.RATIO_1_4 -> ProxyStore.PLAY_SHORT_SIDE_LOW
        PreviewQualityRatio.RATIO_1_8 -> ProxyStore.PLAY_SHORT_SIDE_TINY
    }

    /**
     * Records a finished proxy in the project model and re-syncs the lanes so they pick it up.
     * PLAY proxies are stored as a `file://` URI on the asset and on its clips, which is what
     * [LayerPlaybackEngine.sourceFor] consumes. SEEKABLE paths feed the paused still path
     * ([MediaPipeline.loadClipFrameCached]) only.
     */
    private fun onProxyReady(assetId: String, kind: ProxyStore.Kind, path: String) {
        _uiState.update { state ->
            state.copy(
                project = state.project.copy(
                    assets = state.project.assets.map { a ->
                        if (a.id == assetId && kind == ProxyStore.Kind.PLAY) {
                            a.copy(proxyVideoPath = Uri.fromFile(java.io.File(path)).toString())
                        } else a
                    },
                    clips = state.project.clips.map { c ->
                        if (c.assetId == assetId && c.type == MediaType.VIDEO && kind == ProxyStore.Kind.PLAY) {
                            c.copy(proxyUriString = Uri.fromFile(java.io.File(path)).toString())
                        } else c
                    }
                ),
                hasUnsavedChanges = if (kind == ProxyStore.Kind.PLAY) true else state.hasUnsavedChanges,
                proxyRetries = state.proxyRetries - (assetId to kind)
            )
        }
        // The lanes' item keys embed the source uri, so invalidate cached paths and resync onto the new proxy.
        layerEngine.invalidateSourceCache()
        val st = _uiState.value
        layerEngine.sync(
            project = st.project,
            playheadMs = st.playheadMs,
            playing = st.isPlaying && clockRunning,
            exact = true,
            preferredPlayShortSide = playShortSideForRatio(st.appSettings.proxyRatio)
        )
    }
    @Volatile private var seekEpoch: Long = 0L
    @Volatile private var pendingReanchorMs: Long? = null
    private val renderGeneration = AtomicLong(0L)
    private val renderChannel = Channel<RenderRequest>(Channel.CONFLATED)
    private var cancelExportFn: (() -> Unit)? = null
    private var activeRenderQueueJobId: String? = null
    private val ttsVoiceEngine by lazy { TtsVoiceEngine(appContext) }
    private val byokKeyVault by lazy { ByokKeyVault(appContext) }
    private val byokLlmClient by lazy { ByokLlmClient() }
    private var agentRunJob: Job? = null

    init {
        SrtParserAndFontEngine.init(appContext)
        audioEngine.init(appContext)
        startConflatedVideoRenderer()
        startAutoSaveLoop()
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(loadingStatusMessage = "Loading studio settings & fonts...") }
                val loaded = withContext(Dispatchers.IO) {
                    var loadedSettings = runCatching { MediaPipeline.loadSettings(appContext) }
                        .getOrDefault(AppSettings())
                    val scannedFonts = runCatching {
                        val tree = loadedSettings.customFontsTreeUri
                        if (!tree.isNullOrBlank()) {
                            SrtParserAndFontEngine.scanFontFolderTreeUri(appContext, Uri.parse(tree))
                        } else {
                            SrtParserAndFontEngine.listInstalledFonts(appContext)
                        }
                    }.getOrDefault(emptyList())
                    if (scannedFonts.isNotEmpty() && scannedFonts != loadedSettings.uploadedFonts) {
                        loadedSettings = loadedSettings.copy(uploadedFonts = scannedFonts)
                        MediaPipeline.saveSettings(appContext, loadedSettings)
                    }
                    loadedSettings
                }
                _uiState.update { it.copy(loadingStatusMessage = "Loading workspace projects...") }
                val (activeProj, allProjects, hwInfo, onnxStatus) = withContext(Dispatchers.IO) {
                    val starter = runCatching { MediaPipeline.ensureStarterProject(appContext) }.getOrNull()
                    val rawProjects = runCatching { MediaPipeline.loadAllProjects(appContext) }.getOrDefault(emptyList())
                    val projects = rawProjects.map { p ->
                        val healed = MediaPipeline.healProjectMediaDimensions(appContext, p)
                        if (healed != p) MediaPipeline.saveProject(appContext, healed)
                        healed
                    }
                    val rawActiveProj = starter ?: projects.firstOrNull() ?: GradenProject(
                        name = "Untitled",
                        tracks = listOf(TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false))
                    )
                    val healedActive = MediaPipeline.healProjectMediaDimensions(appContext, rawActiveProj)
                    if (healedActive != rawActiveProj) {
                        MediaPipeline.saveProject(appContext, healedActive)
                    }
                    val normalizedActive = healedActive.copy(
                        tracks = TimelineEngine.normalizeTrackOrder(healedActive.tracks)
                    )
                    val isHevcDefault = loaded.defaultExportCodec == VideoCodecOption.H265
                    val hw = MediaPipeline.detectHardwareEncoderName(isHevc = isHevcDefault)
                    val onnx = runCatching {
                        OnnxSpeechAndMaskEngine.getStatus(appContext, loaded.selectedTranscriptionModelId)
                    }.getOrDefault(OnnxModelStatus())
                    Quadruple(normalizedActive, projects, hw, onnx)
                }
                val initialVolumes = withContext(Dispatchers.IO) { AppStorageManager.availableVolumes(appContext) }
                val initialStorageId = withContext(Dispatchers.IO) { AppStorageManager.activeStorageId(appContext) }
                val initialExportSettings = MediaPipeline.defaultExportSettingsFor(activeProj, loaded)
                val initialKeyPreviews = withContext(Dispatchers.IO) { computeKeyPreviews(loaded.aiProviderProfiles) }
                _uiState.update {
                    it.copy(
                        project = activeProj,
                        savedProjects = allProjects,
                        selectedClipIds = emptySet(),
                        hwEncoderSupported = hwInfo.first,
                        hwEncoderName = hwInfo.second,
                        appSettings = loaded,
                        exportSettings = initialExportSettings,
                        onnxStatus = onnxStatus,
                        storageVolumes = initialVolumes,
                        activeStorageId = initialStorageId,
                        byokKeyPreviews = initialKeyPreviews,
                        loadingStatusMessage = "Preparing audio waveforms & preview..."
                    )
                }
                if (loaded.linkedAssetFolders.isNotEmpty()) {
                    refreshAllIndexedLibraryFiles()
                }
                // Keep launch focused on the project list. Media decoding, waveforms, preview
                // rendering and proxy generation start only after the user opens a project.
            } catch (t: Throwable) {
                android.util.Log.e("GradenViewModel", "Startup initialization failed", t)
                _uiState.update {
                    it.copy(
                        statusToast = "Recovered from a startup issue. Ready to edit."
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(
                        isInitializingApp = false,
                        isLoadingProjectMedia = false,
                        loadingStatusMessage = null
                    )
                }
            }
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun startAutoSaveLoop() {
        viewModelScope.launch {
            while (isActive) {
                val st = _uiState.value
                val intervalSec = st.appSettings.autoSaveIntervalSec.coerceIn(5, 300)
                delay(intervalSec * 1000L)
                val latest = _uiState.value
                if (latest.appSettings.autoSaveEnabled &&
                    latest.hasUnsavedChanges &&
                    (latest.project.clips.isNotEmpty() || latest.savedProjects.any { it.id == latest.project.id })
                ) {
                    withContext(Dispatchers.IO) {
                        MediaPipeline.saveProject(appContext, latest.project)
                        val all = MediaPipeline.loadAllProjects(appContext)
                        _uiState.update { cur ->
                            cur.copy(savedProjects = all, hasUnsavedChanges = false)
                        }
                    }
                }
            }
        }
    }

    /**
     * Single-flight generation-gated conflated visual render scheduler running on low-priority [videoRenderDispatcher].
     *
     * Paused-only by design: while playing, the graded lane surfaces carry the picture (see
     * `GradedVideoView`), and this scheduler produces the paused still the viewport shows at
     * rest. The still is rendered at the user's Preview Quality ratio (1:1 = full); anything
     * smaller renders through the fast path, which also decodes from the PLAY proxy when
     * proxies are on — exactly what the viewport panel promises.
     */
    private fun startConflatedVideoRenderer() {
        viewModelScope.launch {
            for (req in renderChannel) {
                val state = _uiState.value
                val is3DMode = state.project.effectiveViewportMode == ViewportMode.MODE_3D
                if (state.isPlaying && !is3DMode) continue
                val renderPlayheadMs = state.playheadMs
                val bypassId = if (state.bypassGrade) state.activeGradingClip?.id else null
                val bmp = MediaPipeline.renderCompositeFrame(
                    context = appContext,
                    project = state.project,
                    playheadMs = renderPlayheadMs,
                    bypassGradeForClipId = bypassId,
                    fastPlaybackMode = req.fastMode || state.isPlaying,
                    previewRatio = state.appSettings.previewQualityRatio,
                    proxyRatio = state.appSettings.proxyRatio,
                    viewport3DCamera = state.viewport3DCamera
                )
                // Always publish the completed frame when paused, or continuously when in 3D mode during playback
                if (!_uiState.value.isPlaying || is3DMode) {
                    _previewBitmap.value = bmp
                    _previewBitmapPlayheadMs.value = renderPlayheadMs
                }
                if (req.computeScopes && state.isColorWorkspaceActive && state.scopeMode != ScopeMode.TIMELINE) {
                    val analyzed = withContext(Dispatchers.Default) {
                        ScopeAnalyzer.analyze(bmp)
                    }
                    _scopeData.value = analyzed
                }
                if (!state.isPlaying && !req.fastMode) {
                    MediaPipeline.prefetchUpcomingFrames(
                        context = appContext,
                        project = state.project,
                        playheadMs = state.playheadMs,
                        previewRatio = state.appSettings.previewQualityRatio,
                        proxyRatio = state.appSettings.proxyRatio
                    )
                }
            }
        }
    }

    private fun commitProjectMutation(
        recordUndo: Boolean = true,
        fastMode: Boolean = false,
        pruneEmpty: Boolean = true,
        syncPlayers: Boolean = true,
        coalesceKey: String? = null,
        mutate: (GradenProject) -> GradenProject
    ) {
        val current = _uiState.value.project
        val mutated = mutate(current)
        val prunedTracks = if (pruneEmpty) {
            TimelineEngine.pruneEmptyTracks(mutated.tracks, mutated.clips)
        } else {
            mutated.tracks
        }
        val auto3DMode = if (mutated.has3DElements) ViewportMode.MODE_3D else mutated.viewportMode
        val next = mutated.copy(
            viewportMode = auto3DMode,
            tracks = prunedTracks,
            updatedAtMs = System.currentTimeMillis()
        )
        if (next == current) return
        val nowMs = System.currentTimeMillis()
        val shouldPushUndo = when {
            recordUndo -> true
            coalesceKey != null -> {
                coalesceKey != lastUndoCoalesceKey || (nowMs - lastUndoCoalesceTimeMs) > 800L
            }
            else -> false
        }
        if (shouldPushUndo) {
            undoStack.addLast(current)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        if (coalesceKey != null) {
            lastUndoCoalesceKey = coalesceKey
            lastUndoCoalesceTimeMs = nowMs
        } else if (recordUndo) {
            lastUndoCoalesceKey = null
            lastUndoCoalesceTimeMs = 0L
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
        if (syncPlayers) syncPlayerLayers(exact = true)
        requestRenderFrame(
            computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE,
            fastMode = fastMode && st.isPlaying
        )
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        lastUndoCoalesceKey = null
        lastUndoCoalesceTimeMs = 0L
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
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        lastUndoCoalesceKey = null
        lastUndoCoalesceTimeMs = 0L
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
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
    }

    private fun syncPlayerLayers(exact: Boolean, light: Boolean = false, transportPlaying: Boolean = _uiState.value.isPlaying) {
        val state = _uiState.value
        layerEngine.sync(
            project = state.project,
            playheadMs = state.playheadMs,
            playing = transportPlaying && clockRunning,
            exact = exact,
            light = light,
            soloClipId = state.soloAuditionClipId,
            preferredPlayShortSide = playShortSideForRatio(state.appSettings.proxyRatio)
        )
    }

    fun onDisplayFrame(frameTimeNanos: Long) {
        if (!_uiState.value.isPlaying) return
        // Use elapsedRealtime() consistently with playbackHoldUntilMs, seekSettleUntilMs, and
        // lastDisplayFrameMs so Choreographer's clock domain can never stall the ready barrier.
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastDisplayFrameMs == 0L) 0L else (now - lastDisplayFrameMs).coerceIn(0L, 120L)
        lastDisplayFrameMs = now
        val state = _uiState.value
        if (!state.isPlaying) return
        val total = state.project.totalDurationMs.coerceAtLeast(1L)
        var justStartedClock = false
        val nextMs = if (!clockRunning) {
            if (layerEngine.readyFor(state.project, state.playheadMs) || now >= playbackHoldUntilMs) {
                clockRunning = true
                justStartedClock = true
            }
            state.playheadMs
        } else {
            // Audio/Primary-Video Master Clock: follow the real hardware player position so
            // video, audio, and overlays never drift apart. While an async seek is settling
            // (scrubbing while playing), advance smoothly with dt until hwClock lands nearby.
            val hwClock = layerEngine.masterClockMs(state.project, state.playheadMs)
            val settlingSeek = pendingSeekTargetMs != null && now < seekSettleUntilMs
            if (settlingSeek) {
                val landed = hwClock != null && kotlin.math.abs(hwClock - state.playheadMs) <= 220L
                if (landed) {
                    pendingSeekTargetMs = null
                    hwClock.coerceIn(state.playheadMs, total)
                } else {
                    (state.playheadMs + dt).coerceAtMost(total)
                }
            } else {
                pendingSeekTargetMs = null
                if (hwClock != null) {
                    hwClock.coerceIn(state.playheadMs, total)
                } else {
                    (state.playheadMs + dt).coerceAtMost(total)
                }
            }
        }
        if (nextMs != state.playheadMs) {
            _uiState.update { it.copy(playheadMs = nextMs) }
            if (state.project.effectiveViewportMode == ViewportMode.MODE_3D) {
                requestRenderFrame(computeScopes = false, fastMode = true)
            }
        }
        if (nextMs >= total && clockRunning) {
            pause()
            return
        }
        syncPlayerLayers(exact = justStartedClock)
    }

    fun togglePlayPause() {
        if (_uiState.value.isPlaying) pause() else play()
    }

    private fun play() {
        playbackJob?.cancel()
        pendingReanchorMs = null
        pendingSeekTargetMs = null
        seekSettleUntilMs = 0L
        val total = _uiState.value.project.totalDurationMs.coerceAtLeast(1000L)
        if (_uiState.value.playheadMs >= total) {
            _uiState.update { it.copy(playheadMs = 0L) }
        }
        // Prepare every lane paused at the playhead first (Graden's ready barrier). The
        // display clock flips isPlaying and starts the players together once they are READY;
        // starting the players here while the clock is held makes them run ahead and freeze.
        clockRunning = false
        lastDisplayFrameMs = SystemClock.elapsedRealtime()
        playbackHoldUntilMs = SystemClock.elapsedRealtime() + 450L
        // Paused prepare: loads/seeks every lane at the playhead without starting transport.
        syncPlayerLayers(exact = true)
        _uiState.update { it.copy(isPlaying = true) }
    }

    fun pause() {
        playbackJob?.cancel()
        pendingReanchorMs = null
        pendingSeekTargetMs = null
        seekSettleUntilMs = 0L
        clockRunning = false
        layerEngine.pauseAll()
        _uiState.update { it.copy(isPlaying = false) }
        syncPlayerLayers(exact = true)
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
        syncPlayerLayers(exact = true)
    }

    fun seekTo(ms: Long, fastMode: Boolean = true) {
        val maxMs = _uiState.value.project.totalDurationMs.coerceAtLeast(1000L)
        val clamped = ms.coerceIn(0L, maxMs)
        if (clamped == _uiState.value.playheadMs) return
        val wasPlaying = _uiState.value.isPlaying
        _uiState.update { it.copy(playheadMs = clamped) }
        val st = _uiState.value
        seekEpoch++
        pendingReanchorMs = clamped
        if (wasPlaying) {
            // Keep playback running seamlessly from the new position while ExoPlayer seeks async.
            lastDisplayFrameMs = SystemClock.elapsedRealtime()
            pendingSeekTargetMs = clamped
            seekSettleUntilMs = lastDisplayFrameMs + 650L
            clockRunning = true
            syncPlayerLayers(exact = true, light = false, transportPlaying = true)
        } else {
            syncPlayerLayers(exact = true, light = true)
            requestRenderFrame(computeScopes = st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
        }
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
                    contextMenuClipId = null,
                    activeInspectorTab = ActiveInspectorTab.NONE,
                    selectedEffectId = null,
                    soloAuditionClipId = null,
                    isPickingChromaColor = false
                )
            } else if (additive || state.isMultiSelectMode) {
                val nextIds = if (clipId in state.selectedClipIds) {
                    state.selectedClipIds - clipId
                } else {
                    state.selectedClipIds + clipId
                }
                state.copy(
                    selectedClipIds = nextIds,
                    activeInspectorTab = if (nextIds.isEmpty()) ActiveInspectorTab.NONE else state.activeInspectorTab,
                    isPickingChromaColor = false
                )
            } else {
                val clip = state.project.clips.firstOrNull { it.id == clipId }
                val adjustedTab = when {
                    clip == null -> ActiveInspectorTab.NONE
                    clip.type == MediaType.AUDIO && (
                        state.activeInspectorTab == ActiveInspectorTab.TRANSFORM ||
                            state.activeInspectorTab == ActiveInspectorTab.KEYFRAMES
                        ) -> ActiveInspectorTab.AUDIO_MIX
                    clip.type != MediaType.AUDIO && state.activeInspectorTab == ActiveInspectorTab.AUDIO_MIX ->
                        ActiveInspectorTab.EFFECTS
                    else -> state.activeInspectorTab
                }
                state.copy(
                    selectedClipIds = setOf(clipId),
                    activeInspectorTab = adjustedTab,
                    selectedEffectId = null,
                    isPickingChromaColor = false,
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
                selectedEffectId = null,
                isPickingChromaColor = false,
                isCropMode = if (nextTab == ActiveInspectorTab.TRANSFORM) state.isCropMode else false
            )
        }
    }

    fun closeInspectorTab() {
        _uiState.update {
            it.copy(
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                isPickingChromaColor = false,
                isCropMode = false
            )
        }
    }

    fun toggleCropMode(force: Boolean? = null) {
        _uiState.update { state ->
            val next = force ?: !state.isCropMode
            state.copy(
                isCropMode = next,
                activeInspectorTab = if (next) ActiveInspectorTab.TRANSFORM else state.activeInspectorTab
            )
        }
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
        _uiState.update { it.copy(selectedEffectId = effectId, isPickingChromaColor = false) }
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
        _uiState.update { it.copy(timelineZoomPxPerSec = pxPerSec.coerceIn(12f, 360f)) }
    }

    fun setMediaFilter(filter: MediaFilter) {
        _uiState.update { it.copy(mediaFilter = filter) }
    }

    fun setColorWorkspaceActive(active: Boolean) {
        if (_uiState.value.isColorWorkspaceActive == active) return
        _uiState.update { it.copy(isColorWorkspaceActive = active) }
        if (active && _uiState.value.scopeMode != ScopeMode.TIMELINE) {
            requestRenderFrame(computeScopes = true, fastMode = false)
        }
    }

    fun setScopeMode(mode: ScopeMode) {
        _uiState.update { it.copy(scopeMode = mode) }
        if (mode != ScopeMode.TIMELINE && _uiState.value.isColorWorkspaceActive) {
            requestRenderFrame(computeScopes = true, fastMode = false)
        }
    }

    fun setColorSubTab(tab: ColorSubTab) {
        _uiState.update { it.copy(colorSubTab = tab) }
    }

    fun toggleBypassGrade() {
        _uiState.update { it.copy(bypassGrade = !it.bypassGrade) }
        val st = _uiState.value
        requestRenderFrame(computeScopes = st.isColorWorkspaceActive && st.scopeMode != ScopeMode.TIMELINE, fastMode = false)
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
        layerEngine.invalidateSourceCache()
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(proxyEnabled = !proj.proxyEnabled)
        }
    }

    fun toggleHdrMode() {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(isHdr = !proj.isHdr)
        }
    }

    fun setShowSettingsDialog(show: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = show) }
    }

    fun updateProxyRatio(ratio: PreviewQualityRatio) {
        val nextSettings = _uiState.value.appSettings.copy(proxyRatio = ratio)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Proxy ratio set to ${ratio.label}") }
        MediaPipeline.saveSettings(appContext, nextSettings)
        // The new size is a new file name: re-enqueue so PLAY proxies rebuild at the chosen
        // size (the old size keeps serving playback until the new one lands).
        ensureProxyVideosForProject()
        // DISCARD in-flight/queued proxies: when the user switches the ratio while a proxy at
        // the OLD size is still processing, stop that job and delete its temp file so it is
        // not finished and left on disk (or silently shown as if it were the new setting).
        // Only cancel jobs whose short side differs from the requested one; jobs already at
        // the new size are untouched.
        val desiredSide = playShortSideForRatio(ratio)
        proxyBuilder.cancelStaleShortSides(desiredSide)
        // Re-sync immediately in case a PLAY proxy at the new ratio already exists on disk.
        layerEngine.invalidateSourceCache()
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun updatePreviewQualityRatio(ratio: PreviewQualityRatio) {
        val nextSettings = _uiState.value.appSettings.copy(previewQualityRatio = ratio)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Preview quality set to ${ratio.label}") }
        MediaPipeline.saveSettings(appContext, nextSettings)
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun updateThemeMode(mode: AppThemeMode) {
        val nextSettings = _uiState.value.appSettings.copy(themeMode = mode)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Theme set to ${mode.label}") }
        MediaPipeline.saveSettings(appContext, nextSettings)
    }

    fun updateAccentColor(accent: AppAccentColor) {
        val nextSettings = _uiState.value.appSettings.copy(accentColor = accent, customAccentHex = null)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Accent set to ${accent.label}") }
        MediaPipeline.saveSettings(appContext, nextSettings)
    }

    fun updateCustomAccentColor(hex: Long?) {
        val cleanHex = hex?.let { it or 0xFF000000L }
        val nextSettings = _uiState.value.appSettings.copy(customAccentHex = cleanHex)
        val label = if (cleanHex != null) String.format("#%06X", (cleanHex.toInt() and 0xFFFFFF)) else nextSettings.accentColor.label
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Accent set to $label") }
        MediaPipeline.saveSettings(appContext, nextSettings)
    }

    fun updateCaptionWordsPerClip(words: Int) {
        val clamped = words.coerceIn(1, 12)
        val nextSettings = _uiState.value.appSettings.copy(captionWordsPerClip = clamped)
        _uiState.update { it.copy(appSettings = nextSettings) }
        MediaPipeline.saveSettings(appContext, nextSettings)
    }

    fun updateCustomProjectsDir(treeUri: Uri?) {
        val label = if (treeUri != null) MediaPipeline.resolveTreeDisplayName(appContext, treeUri) else "App Storage (Private)"
        val nextSettings = _uiState.value.appSettings.copy(
            customProjectsTreeUri = treeUri?.toString(),
            customProjectsPathLabel = label
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Projects folder: $label") }
    }

    fun updateCustomExportsDir(treeUri: Uri?) {
        val label = if (treeUri != null) MediaPipeline.resolveTreeDisplayName(appContext, treeUri) else "Movies / Cweaver"
        val nextSettings = _uiState.value.appSettings.copy(
            customExportsTreeUri = treeUri?.toString(),
            customExportsPathLabel = label
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Exports folder: $label") }
    }

    fun setAutoSaveEnabled(enabled: Boolean) {
        val nextSettings = _uiState.value.appSettings.copy(autoSaveEnabled = enabled)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = if (enabled) "Auto-save enabled (${nextSettings.autoSaveIntervalSec}s)" else "Auto-save paused"
            )
        }
    }

    fun setAutoSaveIntervalSec(seconds: Int) {
        val clamped = seconds.coerceIn(5, 300)
        val nextSettings = _uiState.value.appSettings.copy(autoSaveIntervalSec = clamped)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(appSettings = nextSettings, statusToast = "Auto-save interval: ${clamped}s")
        }
    }

    fun setDefaultImageDuration(durationMs: Long) {
        val clamped = durationMs.coerceIn(500L, 120_000L)
        val nextSettings = _uiState.value.appSettings.copy(defaultImageDurationMs = clamped)
        MediaPipeline.saveSettings(appContext, nextSettings)
        val secLabel = String.format("%.1fs", clamped / 1000f)
        _uiState.update {
            it.copy(appSettings = nextSettings, statusToast = "Default photo duration: $secLabel")
        }
    }

    fun selectTranscriptionModel(modelId: String) {
        val nextSettings = _uiState.value.appSettings.copy(
            selectedTranscriptionModelId = modelId,
            transcriptionEngineMode = TranscriptionEngineMode.ON_DEVICE
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        val status = OnnxSpeechAndMaskEngine.getStatus(appContext, modelId)
        val spec = OnnxSpeechAndMaskEngine.specForId(modelId)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                onnxStatus = status,
                statusToast = "On-device model: ${spec.displayName}"
            )
        }
    }

    fun setTranscriptionEngineMode(mode: TranscriptionEngineMode) {
        val nextSettings = _uiState.value.appSettings.copy(transcriptionEngineMode = mode)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = "Transcription engine: ${mode.displayName}"
            )
        }
    }

    fun setActiveTranscriptionProfile(profileId: String?) {
        val nextSettings = _uiState.value.appSettings.copy(activeTranscriptionProfileId = profileId)
        MediaPipeline.saveSettings(appContext, nextSettings)
        val label = profileId?.let { id ->
            nextSettings.aiProviderProfiles.firstOrNull { it.id == id }?.label
        } ?: "Auto (active connector)"
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = "API transcription profile: $label"
            )
        }
    }

    fun setApiTranscriptionModelId(modelId: String) {
        val cleaned = modelId.trim().ifBlank { "whisper-1" }
        val nextSettings = _uiState.value.appSettings.copy(apiTranscriptionModelId = cleaned)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update { it.copy(appSettings = nextSettings) }
    }

    private fun resolveTranscriptionProfile(
        settings: AppSettings,
        profileIdOverride: String? = null
    ): AiProviderProfile? {
        val profiles = settings.aiProviderProfiles
        if (profiles.isEmpty()) return null
        if (!profileIdOverride.isNullOrBlank()) {
            profiles.firstOrNull { it.id == profileIdOverride }?.let { return it }
        }
        settings.activeTranscriptionProfileId?.let { id ->
            profiles.firstOrNull { it.id == id }?.let { return it }
        }
        settings.activeAiProfileId?.let { id ->
            profiles.firstOrNull { it.id == id }?.let { candidate ->
                if (candidate.providerType != AiProviderType.ANTHROPIC || candidate.transcriptionEndpoint.isNotBlank()) {
                    return candidate
                }
            }
        }
        return profiles.firstOrNull {
            it.providerType != AiProviderType.ANTHROPIC || it.transcriptionEndpoint.isNotBlank()
        } ?: profiles.firstOrNull()
    }

    private suspend fun transcribeClipsWithEngine(
        audioClips: List<TimelineClip>,
        targetTrackId: String,
        wordsPerClip: Int,
        engineOverride: TranscriptionEngineMode? = null,
        onDeviceModelIdOverride: String? = null,
        apiProfileIdOverride: String? = null,
        apiModelOverride: String? = null,
        language: String? = null,
        onProgress: (Int, String) -> Unit
    ): com.example.engine.TranscriptionResult {
        val settings = _uiState.value.appSettings
        val mode = engineOverride ?: settings.transcriptionEngineMode
        if (mode == TranscriptionEngineMode.BYOK_API) {
            val profile = resolveTranscriptionProfile(settings, apiProfileIdOverride)
                ?: return com.example.engine.TranscriptionResult(
                    captions = emptyList(),
                    usedOnnx = false,
                    errorMessage = "No BYOK AI connector configured for API transcription. Add an OpenAI or Custom/Localhost profile in Settings -> AI Models, or switch to On-Device Whisper."
                )
            val apiKey = byokKeyVault.getKey(profile.id)
            val chosenApiModel = apiModelOverride?.trim()?.takeIf { it.isNotEmpty() }
                ?: profile.transcriptionModelId.trim().takeIf { it.isNotEmpty() }
                ?: settings.apiTranscriptionModelId.trim().ifBlank { "whisper-1" }
            val outCaptions = ArrayList<TimelineClip>()
            val sorted = audioClips.sortedBy { it.startTimeMs }
            val total = sorted.size.coerceAtLeast(1)
            var lastErr: String? = null
            sorted.forEachIndexed { idx, clip ->
                val basePct = 10 + ((idx * 85f) / total).toInt()
                onProgress(basePct, "Preparing audio for ${profile.label} (${clip.name})...")
                val exported = AudioFileExporter.exportClipToTempWav(
                    context = appContext,
                    uriString = clip.uriString,
                    trimStartMs = clip.trimStartMs,
                    durationMs = clip.durationMs
                ).getOrElse { err ->
                    lastErr = "Audio export failed for '${clip.name}': ${err.message}"
                    return@forEachIndexed
                }
                try {
                    val uploadPct = (basePct + (40f / total).toInt()).coerceIn(15, 92)
                    onProgress(uploadPct, "Transcribing via ${profile.label} ($chosenApiModel)...")
                    val bytes = exported.file.readBytes()
                    val apiRes = byokLlmClient.transcribeAudio(
                        profile = profile,
                        apiKey = apiKey,
                        audioBytes = bytes,
                        fileName = "clip_${idx + 1}.wav",
                        mimeType = "audio/wav",
                        modelOverride = chosenApiModel,
                        language = language
                    ).getOrElse { err ->
                        lastErr = err.message ?: "BYOK transcription API failed."
                        return@forEachIndexed
                    }
                    outCaptions += byokLlmClient.buildCaptionClipsFromApiTranscription(
                        result = apiRes,
                        baseTimelineStartMs = clip.startTimeMs,
                        fallbackDurationMs = clip.durationMs,
                        targetTrackId = targetTrackId,
                        wordsPerClip = wordsPerClip,
                        preset = CaptionStylePreset.KARAOKE_POP
                    )
                } finally {
                    runCatching { exported.file.delete() }
                }
            }
            onProgress(100, "Completed ${outCaptions.size} captions via ${profile.label}")
            return com.example.engine.TranscriptionResult(
                captions = outCaptions,
                usedOnnx = false,
                errorMessage = if (outCaptions.isEmpty()) lastErr ?: "API returned no speech for selected clip(s)." else null
            )
        }
        val chosenModelId = onDeviceModelIdOverride ?: settings.selectedTranscriptionModelId
        return OnnxSpeechAndMaskEngine.transcribeClips(
            context = appContext,
            audioClips = audioClips,
            targetTrackId = targetTrackId,
            modelId = chosenModelId,
            wordsPerClip = wordsPerClip,
            onProgress = onProgress
        )
    }

    fun setConvertMediaToEditFriendly(enabled: Boolean) {
        val nextSettings = _uiState.value.appSettings.copy(convertMediaToEditFriendly = enabled)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = if (enabled) "Extra seekable copy enabled for imports" else "Single-pass edit proxy enabled"
            )
        }
    }

    fun setSeparateAudioOnInsert(enabled: Boolean) {
        val nextSettings = _uiState.value.appSettings.copy(separateAudioOnInsert = enabled)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                statusToast = if (enabled) "Video audio will split to a separate track" else "Video clips keep embedded audio for tighter sync"
            )
        }
        if (enabled) {
            val currentProj = _uiState.value.project
            val (splitProj, splitCount) = splitEmbeddedAudioForProject(currentProj)
            if (splitCount > 0) {
                commitProjectMutation(recordUndo = true, pruneEmpty = false) { splitProj }
                _uiState.update {
                    it.copy(statusToast = "Split embedded audio on $splitCount video clip${if (splitCount == 1) "" else "s"}")
                }
            }
        }
    }

    /**
     * Separates embedded audio from any unseparated video clip in [project] whose asset has audio,
     * spawning a linked audio clip on an audio track.
     */
    internal fun splitEmbeddedAudioForProject(project: GradenProject): Pair<GradenProject, Int> {
        var tracks = project.tracks
        var clips = project.clips
        var count = 0
        val targets = project.clips.filter { clip ->
            clip.type == MediaType.VIDEO &&
                clip.linkedGroupId == null &&
                clip.uriString.isNotBlank() &&
                (project.assets.firstOrNull { it.id == clip.assetId }?.hasAudio != false)
        }
        for (videoClip in targets) {
            val asset = project.assets.firstOrNull { it.id == videoClip.assetId }
            val linkId = UUID.randomUUID().toString()
            val updatedVideo = videoClip.copy(linkedGroupId = linkId)
            clips = clips.map { if (it.id == videoClip.id) updatedVideo else it }
            val rawAudio = TimelineClip(
                assetId = videoClip.assetId,
                name = "${videoClip.name.substringBeforeLast('.')} (Audio)",
                uriString = videoClip.uriString,
                type = MediaType.AUDIO,
                trackId = "A1",
                startTimeMs = videoClip.startTimeMs,
                durationMs = videoClip.durationMs,
                sourceDurationMs = videoClip.sourceDurationMs,
                trimStartMs = videoClip.trimStartMs,
                speed = videoClip.speed,
                volume = videoClip.volume,
                muted = videoClip.muted,
                fadeInMs = videoClip.fadeInMs,
                fadeOutMs = videoClip.fadeOutMs,
                pan = videoClip.pan,
                eqLowDb = videoClip.eqLowDb,
                eqMidDb = videoClip.eqMidDb,
                eqHighDb = videoClip.eqHighDb,
                linkedGroupId = linkId,
                waveformPeaks = if (videoClip.waveformPeaks.isNotEmpty()) videoClip.waveformPeaks else asset?.waveformPeaks.orEmpty()
            )
            val (nextTracks, nextClips, _) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = tracks,
                clips = clips,
                candidate = rawAudio,
                explicitTrackId = null,
                preferLowestVisualForLink = true
            )
            tracks = nextTracks
            clips = nextClips
            count++
        }
        if (count == 0) return project to 0
        return project.copy(
            tracks = TimelineEngine.normalizeTrackOrder(tracks),
            clips = clips
        ) to count
    }

    fun extractEmbeddedAudioForClip(clipId: String) {
        val proj = _uiState.value.project
        val videoClip = proj.clips.firstOrNull { it.id == clipId && it.type == MediaType.VIDEO } ?: return
        if (videoClip.linkedGroupId != null) {
            _uiState.update { it.copy(statusToast = "Audio is already separated and linked") }
            return
        }
        val linkId = UUID.randomUUID().toString()
        val asset = proj.assets.firstOrNull { it.id == videoClip.assetId }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { p ->
            val updatedClips = p.clips.map { if (it.id == clipId) it.copy(linkedGroupId = linkId) else it }
            val rawAudio = TimelineClip(
                assetId = videoClip.assetId,
                name = "${videoClip.name.substringBeforeLast('.')} (Audio)",
                uriString = videoClip.uriString,
                type = MediaType.AUDIO,
                trackId = "A1",
                startTimeMs = videoClip.startTimeMs,
                durationMs = videoClip.durationMs,
                sourceDurationMs = videoClip.sourceDurationMs,
                trimStartMs = videoClip.trimStartMs,
                speed = videoClip.speed,
                volume = videoClip.volume,
                muted = videoClip.muted,
                fadeInMs = videoClip.fadeInMs,
                fadeOutMs = videoClip.fadeOutMs,
                pan = videoClip.pan,
                eqLowDb = videoClip.eqLowDb,
                eqMidDb = videoClip.eqMidDb,
                eqHighDb = videoClip.eqHighDb,
                linkedGroupId = linkId,
                waveformPeaks = if (videoClip.waveformPeaks.isNotEmpty()) videoClip.waveformPeaks else asset?.waveformPeaks.orEmpty()
            )
            val (nextTracks, nextClips, _) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = p.tracks,
                clips = updatedClips,
                candidate = rawAudio,
                explicitTrackId = null,
                preferLowestVisualForLink = true
            )
            p.copy(tracks = TimelineEngine.normalizeTrackOrder(nextTracks), clips = nextClips)
        }
        _uiState.update { it.copy(statusToast = "Extracted audio to linked track") }
    }

    /** Multi-select Audio Sync: aligns selected audio clip to the selected video/reference clip via waveform matching and links them. */
    fun syncSelectedClipsAudio() {
        val selected = _uiState.value.selectedClips
        if (selected.size < 2) {
            _uiState.update { it.copy(statusToast = "Select a video clip and an audio clip to sync") }
            return
        }
        val audioClip = selected.firstOrNull { it.type == MediaType.AUDIO } ?: run {
            _uiState.update { it.copy(statusToast = "Include an audio clip in selection to sync") }
            return
        }
        val refClip = selected.firstOrNull { it.id != audioClip.id && it.type == MediaType.VIDEO }
            ?: selected.firstOrNull { it.id != audioClip.id && it.type == MediaType.AUDIO }
            ?: return
        _uiState.update {
            it.copy(
                isProcessingAiTask = true,
                statusToast = "Syncing ${audioClip.name} to ${refClip.name}..."
            )
        }
        viewModelScope.launch {
            val match = AudioMatcherEngine.matchAudioClipToReference(appContext, audioClip, refClip)
            val linkId = refClip.linkedGroupId ?: UUID.randomUUID().toString()
            val targetIdx = _uiState.value.project.tracks.indexOfFirst { it.id == audioClip.trackId }
            commitProjectMutation { proj ->
                val (nextTracks, movedClips) = TimelineEngine.moveClipWithAutoTrack(
                    tracks = proj.tracks,
                    clips = proj.clips,
                    clipId = audioClip.id,
                    desiredStartMs = match.targetStartMs,
                    targetTrackSlotIndex = if (targetIdx >= 0) targetIdx else proj.tracks.lastIndex
                )
                val linkedClips = movedClips.map { c ->
                    if (c.id == audioClip.id || c.id == refClip.id) c.copy(linkedGroupId = linkId) else c
                }
                proj.copy(tracks = nextTracks, clips = linkedClips)
            }
            val pct = (match.confidence * 100f).toInt().coerceIn(0, 100)
            val sign = if (match.offsetMs >= 0L) "+${match.offsetMs}" else "${match.offsetMs}"
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    statusToast = "Synced & linked (${sign}ms · ${pct}% match)"
                )
            }
        }
    }


    fun updateDefaultExportSettings(
        format: ExportFormat = _uiState.value.appSettings.defaultExportFormat,
        codec: VideoCodecOption = _uiState.value.appSettings.defaultExportCodec,
        resolution: ResolutionPreset = _uiState.value.appSettings.defaultExportResolution,
        fps: Int = _uiState.value.appSettings.defaultExportFps,
        masterTarget: MasterPlatformTarget = _uiState.value.appSettings.defaultMasterPlatformTarget,
        normalizeAudio: Boolean = _uiState.value.appSettings.defaultNormalizeAudio
    ) {
        val nextSettings = _uiState.value.appSettings.copy(
            defaultExportFormat = format,
            defaultExportCodec = codec,
            defaultExportResolution = resolution,
            defaultExportFps = fps.coerceIn(15, 120),
            defaultMasterPlatformTarget = masterTarget,
            defaultNormalizeAudio = normalizeAudio
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        val (hwSupported, hwName) = MediaPipeline.detectHardwareEncoderName(isHevc = codec == VideoCodecOption.H265)
        val syncedExport = MediaPipeline.defaultExportSettingsFor(_uiState.value.project, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                exportSettings = syncedExport,
                hwEncoderSupported = hwSupported,
                hwEncoderName = hwName,
                statusToast = "Saved default export profile"
            )
        }
    }

    fun refreshStorageVolumes() {
        viewModelScope.launch {
            val vols = withContext(Dispatchers.IO) { AppStorageManager.availableVolumes(appContext) }
            val activeId = withContext(Dispatchers.IO) { AppStorageManager.activeStorageId(appContext) }
            _uiState.update { it.copy(storageVolumes = vols, activeStorageId = activeId) }
        }
    }

    fun migrateAppStorage(volumeId: String, migrateExistingData: Boolean = true) {
        val currentState = _uiState.value
        if (currentState.isMigratingStorage) return
        val target = currentState.storageVolumes.firstOrNull { it.id == volumeId }
            ?: AppStorageManager.availableVolumes(appContext).firstOrNull { it.id == volumeId }
        if (target == null || !target.isMounted) {
            _uiState.update { it.copy(statusToast = "Selected storage is not mounted.") }
            return
        }
        pause()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isMigratingStorage = true,
                    storageMigrationProgress = 0,
                    storageMigrationMessage = if (migrateExistingData) "Preparing data migration…" else "Switching storage location…"
                )
            }
            val result = withContext(Dispatchers.IO) {
                if (currentState.hasUnsavedChanges) {
                    MediaPipeline.saveProject(appContext, currentState.project)
                }
                AppStorageManager.migrateAppData(
                    context = appContext,
                    targetOption = target,
                    migrateExistingData = migrateExistingData,
                    activeProject = _uiState.value.project,
                    currentSettings = _uiState.value.appSettings,
                    onProgress = { pct, msg ->
                        _uiState.update { st ->
                            st.copy(storageMigrationProgress = pct, storageMigrationMessage = msg)
                        }
                    }
                )
            }
            val refreshedVolumes = withContext(Dispatchers.IO) { AppStorageManager.availableVolumes(appContext) }
            val refreshedActiveId = withContext(Dispatchers.IO) { AppStorageManager.activeStorageId(appContext) }
            val reloadedProjects = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            val refreshedOnnx = withContext(Dispatchers.IO) {
                OnnxSpeechAndMaskEngine.getStatus(appContext, (result.updatedSettings ?: _uiState.value.appSettings).selectedTranscriptionModelId)
            }

            _uiState.update { st ->
                st.copy(
                    project = result.updatedActiveProject ?: st.project,
                    savedProjects = if (reloadedProjects.isNotEmpty()) reloadedProjects else st.savedProjects,
                    appSettings = result.updatedSettings ?: st.appSettings,
                    onnxStatus = refreshedOnnx,
                    storageVolumes = refreshedVolumes,
                    activeStorageId = refreshedActiveId,
                    isMigratingStorage = false,
                    storageMigrationProgress = if (result.success) 100 else 0,
                    storageMigrationMessage = null,
                    hasUnsavedChanges = if (result.success) false else st.hasUnsavedChanges,
                    statusToast = result.message
                )
            }
            if (result.success) {
                requestRenderFrame(computeScopes = false, fastMode = false)
            }
        }
    }

    fun setShowCaptionChooserDialog(show: Boolean) {
        _uiState.update { it.copy(showCaptionChooserDialog = show) }
    }

    fun openTranscribeDialog(targetClipId: String? = null) {
        _uiState.update {
            it.copy(
                showCaptionChooserDialog = false,
                showTranscribeDialog = true,
                transcribeTargetClipId = targetClipId
            )
        }
    }

    fun dismissTranscribeDialog() {
        _uiState.update { it.copy(showTranscribeDialog = false, transcribeTargetClipId = null) }
    }

    fun openAiToolsDialog(clipId: String) {
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = clipId,
                contextMenuClipId = null,
                selectedClipIds = setOf(clipId)
            )
        }
    }

    fun dismissAiToolsDialog() {
        _uiState.update { it.copy(aiToolsTargetClipId = null) }
    }

    fun openCutSilenceDialog(clipId: String) {
        val currentSettings = _uiState.value.cutSilenceSettings
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                contextMenuClipId = null,
                selectedClipIds = setOf(clipId),
                showCutSilenceDialog = true,
                cutSilenceAnalysis = null,
                isAnalyzingSilence = true
            )
        }
        scanClipSilence(clipId, currentSettings, debounceMs = 0L)
    }

    fun dismissCutSilenceDialog() {
        silenceScanJob?.cancel()
        _uiState.update {
            it.copy(
                showCutSilenceDialog = false,
                cutSilenceAnalysis = null,
                isAnalyzingSilence = false
            )
        }
    }

    fun updateCutSilenceSettings(settings: CutSilenceSettings) {
        val clipId = _uiState.value.selectedClipId ?: return
        _uiState.update {
            it.copy(
                cutSilenceSettings = settings,
                isAnalyzingSilence = true
            )
        }
        scanClipSilence(clipId, settings, debounceMs = 110L)
    }

    private fun scanClipSilence(clipId: String, settings: CutSilenceSettings, debounceMs: Long) {
        silenceScanJob?.cancel()
        silenceScanJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId }
            if (clip == null) {
                _uiState.update { it.copy(isAnalyzingSilence = false, cutSilenceAnalysis = null) }
                return@launch
            }
            val analysis = withContext(Dispatchers.IO) {
                val srcSpanMs = (clip.durationMs * clip.speed).toLong().coerceAtLeast(250L)
                val pcm = if (clip.uriString.isNotBlank()) {
                    OnnxSpeechAndMaskEngine.extractMono16kAudio(
                        context = appContext,
                        uriString = clip.uriString,
                        trimStartMs = clip.trimStartMs,
                        durationMs = srcSpanMs
                    )
                } else {
                    FloatArray(0)
                }
                if (pcm.isNotEmpty()) {
                    TimelineEngine.analyzeSilenceFromMono16kPcm(
                        samples = pcm,
                        sampleRate = 16000,
                        settings = settings
                    )
                } else {
                    val peaks = clip.waveformPeaks.ifEmpty {
                        if (clip.uriString.isNotBlank()) {
                            AudioWaveformExtractor.extractPeaks(
                                uriString = clip.uriString,
                                durationMsHint = clip.sourceDurationMs.coerceAtLeast(clip.durationMs),
                                context = appContext
                            )
                        } else emptyList()
                    }
                    TimelineEngine.analyzeSilenceFromPeaks(
                        peaks = peaks,
                        clipDurationMs = clip.durationMs,
                        settings = settings
                    )
                }
            }
            _uiState.update { st ->
                if (st.showCutSilenceDialog && st.selectedClipId == clipId) {
                    st.copy(cutSilenceAnalysis = analysis, isAnalyzingSilence = false)
                } else st
            }
        }
    }

    fun applyCutSilentSpace() {
        val state = _uiState.value
        val clip = state.selectedClip ?: return
        val analysis = state.cutSilenceAnalysis ?: return
        val settings = state.cutSilenceSettings
        if (analysis.silenceSpans.isEmpty() || analysis.totalRemovedMs < 120L) {
            _uiState.update {
                it.copy(
                    showCutSilenceDialog = false,
                    statusToast = "No silent gaps met the threshold in ${clip.name}"
                )
            }
            return
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val nextClips = TimelineEngine.applySilenceCutToClip(
                tracks = proj.tracks,
                clips = proj.clips,
                clipId = clip.id,
                analysis = analysis,
                rippleClose = settings.rippleClose
            )
            proj.copy(clips = nextClips)
        }
        _uiState.update {
            it.copy(
                showCutSilenceDialog = false,
                cutSilenceAnalysis = null,
                isAnalyzingSilence = false,
                statusToast = "Cut ${analysis.silenceSpans.size} silent gap${if (analysis.silenceSpans.size == 1) "" else "s"} (${formatDurationShort(analysis.totalRemovedMs)} removed)"
            )
        }
        refreshMissingThumbnails()
    }

    fun triggerPlaceholderAiTool(toolName: String) {
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                statusToast = "$toolName is now available from AI Tools"
            )
        }
    }

    // --- Real On-Device AI Auto Reframe, Voice Isolation / De-Noise, Smart B-Roll & TTS ---

    fun openAutoReframeDialog(clipId: String) {
        _uiState.update {
            it.copy(aiToolsTargetClipId = null, autoReframeClipId = clipId)
        }
    }

    fun dismissAutoReframeDialog() {
        _uiState.update { it.copy(autoReframeClipId = null) }
    }

    fun applyAutoReframe(
        clipId: String,
        target: ReframeAspectTarget,
        smoothness: ReframeSmoothness,
        applyMode: ReframeApplyMode,
        resizeProjectCanvas: Boolean
    ) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        _uiState.update {
            it.copy(
                autoReframeClipId = null,
                isProcessingAiTask = true,
                aiTaskProgress = 5,
                aiTaskMessage = "Analyzing subject for ${target.aspectLabel}..."
            )
        }
        viewModelScope.launch {
            val result = AiReframeEngine.analyzeClipForAutoReframe(
                context = appContext,
                clip = clip,
                target = target,
                smoothness = smoothness,
                applyMode = applyMode,
                onProgress = { pct, msg ->
                    _uiState.update { it.copy(aiTaskProgress = pct, aiTaskMessage = msg) }
                }
            )
            val firstKf = result.keyframes.firstOrNull()
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                val nextW = if (resizeProjectCanvas) target.canvasW else proj.width
                val nextH = if (resizeProjectCanvas) target.canvasH else proj.height
                val nextAspect = if (resizeProjectCanvas) target.aspectLabel else proj.aspectLabel
                proj.copy(
                    width = nextW,
                    height = nextH,
                    aspectLabel = nextAspect,
                    clips = proj.clips.map { c ->
                        if (c.id != clipId) c
                        else c.copy(
                            keyframes = result.keyframes,
                            transform = if (firstKf != null) {
                                c.transform.copy(
                                    offsetX = firstKf.offsetX,
                                    offsetY = firstKf.offsetY,
                                    scale = firstKf.scale,
                                    cropLeft = firstKf.cropLeft,
                                    cropTop = firstKf.cropTop,
                                    cropRight = firstKf.cropRight,
                                    cropBottom = firstKf.cropBottom
                                )
                            } else c.transform
                        )
                    }
                )
            }
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    aiTaskProgress = null,
                    aiTaskMessage = null,
                    selectedClipIds = setOf(clipId),
                    activeInspectorTab = ActiveInspectorTab.KEYFRAMES,
                    statusToast = "Auto Reframed ${clip.name} to ${target.aspectLabel} (${result.keyframes.size} keyframes)"
                )
            }
        }
    }

    fun openVoiceIsolateDialog(clipId: String) {
        _uiState.update {
            it.copy(aiToolsTargetClipId = null, voiceIsolateClipId = clipId)
        }
    }

    fun dismissVoiceIsolateDialog() {
        _uiState.update { it.copy(voiceIsolateClipId = null) }
    }

    fun applyVoiceIsolationAndDenoise(
        clipId: String,
        isolationEnabled: Boolean,
        isolationStrength: Float,
        isolationClarity: Float,
        isolationFloor: Float,
        denoiseEnabled: Boolean,
        denoiseAmount: Float,
        denoiseSensitivity: Float,
        denoiseTone: Float,
        noiseGateEnabled: Boolean,
        noiseGateThreshold: Float
    ) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val dur = clip.durationMs.coerceAtLeast(400L)
        fun upsertAudioFx(
            list: List<ClipEffect>,
            type: EffectType,
            enabled: Boolean,
            p1: Float,
            p2: Float,
            p3: Float,
            preset: String
        ): List<ClipEffect> {
            val idx = list.indexOfFirst { it.type == type }
            return if (idx >= 0) {
                list.mapIndexed { i, fx ->
                    if (i != idx) fx else fx.copy(
                        enabled = enabled,
                        intensity = p1.coerceIn(0f, 1f),
                        secondaryParam = p2.coerceIn(0f, 1f),
                        tertiaryParam = p3.coerceIn(0f, 1f),
                        presetName = preset,
                        rangeStartMs = 0L,
                        rangeEndMs = dur
                    )
                }
            } else if (enabled) {
                list + ClipEffect(
                    type = type,
                    enabled = true,
                    intensity = p1.coerceIn(0f, 1f),
                    secondaryParam = p2.coerceIn(0f, 1f),
                    tertiaryParam = p3.coerceIn(0f, 1f),
                    presetName = preset,
                    rangeStartMs = 0L,
                    rangeEndMs = dur
                )
            } else list
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    var fx = c.effects
                    fx = upsertAudioFx(fx, EffectType.VOICE_ISOLATION, isolationEnabled, isolationStrength, isolationClarity, isolationFloor, "AI Isolate")
                    fx = upsertAudioFx(fx, EffectType.NOISE_REDUCTION, denoiseEnabled, denoiseAmount, denoiseSensitivity, denoiseTone, "AI De-Noise")
                    fx = upsertAudioFx(fx, EffectType.NOISE_GATE, noiseGateEnabled, noiseGateThreshold, 0.35f, 0.25f, "Voice Gate")
                    c.copy(effects = fx)
                }
            })
        }
        val activeSummary = buildList {
            if (isolationEnabled) add("Voice Isolate")
            if (denoiseEnabled) add("De-Noise")
            if (noiseGateEnabled) add("Noise Gate")
        }.joinToString(" + ").ifEmpty { "Disabled" }
        _uiState.update {
            it.copy(
                voiceIsolateClipId = null,
                selectedClipIds = setOf(clipId),
                statusToast = "Audio cleanup applied: $activeSummary"
            )
        }
    }

    fun openTtsDialog() {
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                showTtsDialog = true,
                isLoadingTtsVoices = true
            )
        }
        refreshTtsVoices()
    }

    fun dismissTtsDialog() {
        ttsVoiceEngine.stopSpeaking()
        _uiState.update { it.copy(showTtsDialog = false, isTtsPreviewing = false) }
    }

    fun refreshTtsVoices() {
        _uiState.update { it.copy(isLoadingTtsVoices = true) }
        viewModelScope.launch {
            val voices = runCatching { ttsVoiceEngine.queryVoices() }.getOrDefault(emptyList())
            _uiState.update { it.copy(ttsVoices = voices, isLoadingTtsVoices = false) }
        }
    }

    fun previewTtsVoice(voiceId: String?, sampleText: String, pitch: Float, rate: Float) {
        _uiState.update { it.copy(isTtsPreviewing = true) }
        viewModelScope.launch {
            val ok = ttsVoiceEngine.previewVoice(voiceId, sampleText, pitch, rate)
            _uiState.update {
                it.copy(
                    isTtsPreviewing = ok,
                    statusToast = if (!ok) "Install a TTS voice pack to audition speech" else it.statusToast
                )
            }
        }
    }

    fun stopTtsPreview() {
        ttsVoiceEngine.stopSpeaking()
        _uiState.update { it.copy(isTtsPreviewing = false) }
    }

    fun openSystemTtsVoiceInstaller() {
        val launched = TtsVoiceEngine.launchSystemVoiceInstaller(appContext)
        _uiState.update {
            it.copy(
                statusToast = if (launched) "Install voices in system TTS settings, then tap Refresh"
                else "No system TTS voice installer found on this device"
            )
        }
    }

    fun synthesizeTtsToTimeline(
        text: String,
        voiceId: String?,
        voiceLabel: String,
        pitch: Float,
        rate: Float,
        addSyncedCaption: Boolean
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            _uiState.update { it.copy(statusToast = "Enter narration text to generate speech") }
            return
        }
        _uiState.update { it.copy(isSynthesizingTts = true) }
        viewModelScope.launch {
            val mediaDir = File(AppStorageManager.activeDataRoot(appContext), "graden_media").apply { mkdirs() }
            val outFile = File(mediaDir, "tts_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.wav")
            val result = withContext(Dispatchers.IO) {
                ttsVoiceEngine.synthesizeToWavFile(
                    voiceId = voiceId,
                    text = cleanText,
                    pitch = pitch,
                    rate = rate,
                    outFile = outFile
                )
            }
            result.onSuccess { wavFile ->
                val durationMs = withContext(Dispatchers.IO) {
                    val mmr = android.media.MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(wavFile.absolutePath)
                        mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()?.coerceAtLeast(500L)
                    } catch (_: Throwable) {
                        null
                    } finally {
                        runCatching { mmr.release() }
                    } ?: (cleanText.split(Regex("\\s+")).size * 420L).coerceIn(1200L, 60_000L)
                }
                val peaks = withContext(Dispatchers.IO) {
                    runCatching {
                        AudioWaveformExtractor.extractPeaks(
                            uriString = Uri.fromFile(wavFile).toString(),
                            durationMsHint = durationMs,
                            context = appContext
                        )
                    }.getOrDefault(emptyList())
                }
                val startAt = _uiState.value.playheadMs
                val assetName = "TTS · ${cleanText.take(22).trim()}"
                val uriStr = Uri.fromFile(wavFile).toString()
                var placedAudioId: String? = null
                commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                    val asset = MediaAsset(
                        name = assetName,
                        uriString = uriStr,
                        type = MediaType.AUDIO,
                        durationMs = durationMs,
                        hasAudio = true,
                        waveformPeaks = peaks
                    )
                    val audioCandidate = TimelineClip(
                        assetId = asset.id,
                        name = assetName,
                        uriString = uriStr,
                        type = MediaType.AUDIO,
                        trackId = "A1",
                        startTimeMs = startAt,
                        durationMs = durationMs,
                        sourceDurationMs = durationMs,
                        waveformPeaks = peaks
                    )
                    val (tracksAfterAudio, clipsAfterAudio, placedAudio) = TimelineEngine.placeAtTimeWithAutoTrack(
                        tracks = proj.tracks,
                        clips = proj.clips,
                        candidate = audioCandidate
                    )
                    placedAudioId = placedAudio.id
                    var finalTracks = tracksAfterAudio
                    var finalClips = clipsAfterAudio
                    if (addSyncedCaption) {
                        val (_, capTrack) = ensureTrackForCategory(finalTracks, TrackCategory.TEXT, preferTop = true)
                        val capClips = SrtParserAndFontEngine.splitTranscriptIntoCaptionClips(
                            text = cleanText,
                            baseStartMs = startAt,
                            segDurationMs = durationMs,
                            targetTrackId = capTrack.id,
                            wordsPerClip = _uiState.value.appSettings.captionWordsPerClip.coerceIn(2, 8)
                        )
                        for (cc in capClips) {
                            val (t2, c2, _) = TimelineEngine.placeAtTimeWithAutoTrack(
                                tracks = finalTracks,
                                clips = finalClips,
                                candidate = cc
                            )
                            finalTracks = t2
                            finalClips = c2
                        }
                    }
                    proj.copy(
                        assets = listOf(asset) + proj.assets,
                        tracks = finalTracks,
                        clips = finalClips
                    )
                }
                _uiState.update {
                    it.copy(
                        isSynthesizingTts = false,
                        showTtsDialog = false,
                        selectedClipIds = setOfNotNull(placedAudioId),
                        statusToast = "Added TTS voiceover ($voiceLabel) · ${formatDurationShort(durationMs)}"
                    )
                }
            }.onFailure { err ->
                runCatching { outFile.delete() }
                _uiState.update {
                    it.copy(
                        isSynthesizingTts = false,
                        statusToast = err.localizedMessage ?: "Text-to-speech failed"
                    )
                }
            }
        }
    }

    fun applyAiBackgroundBlur(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (clip.type == MediaType.AUDIO) {
            _uiState.update {
                it.copy(
                    aiToolsTargetClipId = null,
                    statusToast = "Background blur applies to video or image clips"
                )
            }
            return
        }
        val dur = clip.durationMs.coerceAtLeast(400L)
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val updatedMasks = if (c.masks.any { it.type == MaskType.MAGIC_AI && it.scope == MaskScope.ISOLATE_EFFECTS }) {
                        c.masks.map { m ->
                            if (m.type == MaskType.MAGIC_AI && m.scope == MaskScope.ISOLATE_EFFECTS) {
                                m.copy(enabled = true, inverted = true, feather = 0.28f, rangeStartMs = 0L, rangeEndMs = dur)
                            } else m
                        }
                    } else {
                        c.masks + ClipMask(
                            type = MaskType.MAGIC_AI,
                            enabled = true,
                            scope = MaskScope.ISOLATE_EFFECTS,
                            inverted = true,
                            feather = 0.28f,
                            rangeStartMs = 0L,
                            rangeEndMs = dur
                        )
                    }
                    val updatedEffects = if (c.effects.any { it.type == EffectType.DRIFT_BLUR }) {
                        c.effects.map { e ->
                            if (e.type == EffectType.DRIFT_BLUR) {
                                e.copy(enabled = true, intensity = 0.68f, presetName = "Portrait Bokeh")
                            } else e
                        }
                    } else {
                        c.effects + ClipEffect(
                            type = EffectType.DRIFT_BLUR,
                            enabled = true,
                            intensity = 0.68f,
                            secondaryParam = 0.45f,
                            tertiaryParam = 0.35f,
                            presetName = "Portrait Bokeh",
                            rangeStartMs = 0L,
                            rangeEndMs = dur
                        )
                    }
                    c.copy(masks = updatedMasks, effects = updatedEffects)
                }
            })
        }
        _uiState.update {
            it.copy(
                aiToolsTargetClipId = null,
                selectedClipIds = setOf(clipId),
                activeInspectorTab = ActiveInspectorTab.MASKS,
                statusToast = "Applied AI Auto Background Blur"
            )
        }
    }

    private suspend fun prepareProjectMediaAndPreview(proj: GradenProject) {
        extractMissingWaveformsForProject(proj)
        val audioUris = proj.clips
            .filter { (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank() }
            .map { it.uriString }
        val state = _uiState.value
        val bypassId = if (state.bypassGrade) state.activeGradingClip?.id else null
        val initPlayheadMs = _uiState.value.playheadMs
        val initBmp = MediaPipeline.renderCompositeFrame(
            context = appContext,
            project = _uiState.value.project,
            playheadMs = initPlayheadMs,
            bypassGradeForClipId = bypassId,
            fastPlaybackMode = false,
            previewRatio = state.appSettings.previewQualityRatio,
            proxyRatio = state.appSettings.proxyRatio
        )
        _previewBitmap.value = initBmp
        _previewBitmapPlayheadMs.value = initPlayheadMs
        requestRenderFrame(
            computeScopes = state.isColorWorkspaceActive && state.scopeMode != ScopeMode.TIMELINE,
            fastMode = false
        )
    }

    private fun prefetchAudioForProject(proj: GradenProject) {
        val uris = proj.clips
            .filter { (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank() }
            .map { it.uriString }
        audioEngine.prefetchAudioUris(uris)
    }

    fun requestMatchAudioClip(clipId: String?) {
        _uiState.update { it.copy(audioMatchSourceClipId = clipId, contextMenuClipId = null) }
    }

    fun matchAudioClipToReference(audioClipId: String, referenceClipId: String) {
        val state = _uiState.value
        val audioClip = state.project.clips.firstOrNull { it.id == audioClipId } ?: return
        val refClip = state.project.clips.firstOrNull { it.id == referenceClipId } ?: return
        _uiState.update {
            it.copy(
                audioMatchSourceClipId = null,
                isProcessingAiTask = true,
                statusToast = "Matching ${audioClip.name} waveform..."
            )
        }
        viewModelScope.launch {
            val match = AudioMatcherEngine.matchAudioClipToReference(appContext, audioClip, refClip)
            val targetIdx = _uiState.value.project.tracks.indexOfFirst { it.id == audioClip.trackId }
            commitProjectMutation { proj ->
                val (nextTracks, nextClips) = TimelineEngine.moveClipWithAutoTrack(
                    tracks = proj.tracks,
                    clips = proj.clips,
                    clipId = audioClipId,
                    desiredStartMs = match.targetStartMs,
                    targetTrackSlotIndex = if (targetIdx >= 0) targetIdx else proj.tracks.lastIndex
                )
                proj.copy(tracks = nextTracks, clips = nextClips)
            }
            val pct = (match.confidence * 100f).toInt().coerceIn(0, 100)
            val sign = if (match.offsetMs >= 0L) "+${match.offsetMs}" else "${match.offsetMs}"
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    selectedClipIds = setOf(audioClipId),
                    statusToast = "Synced ${audioClip.name} (${sign}ms · ${pct}% match)"
                )
            }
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
            TrackCategory.TEXT, TrackCategory.SHAPE, TrackCategory.OBJECT_3D, TrackCategory.CAMERA -> listOf(created) + tracks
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
            val settings = _uiState.value.appSettings
            _uiState.update {
                it.copy(
                    isImportingMedia = true,
                    importProgressMessage = "Importing 1/${uris.size}..."
                )
            }
            val imported = mutableListOf<MediaAsset>()
            try {
                uris.forEachIndexed { idx, uri ->
                    _uiState.update {
                        it.copy(importProgressMessage = "Importing ${idx + 1}/${uris.size}...")
                    }
                    val importedAsset = MediaPipeline.importMediaUri(appContext, uri, forcedType, settings)
                    if (importedAsset != null) {
                        // Profile the playback tier now (one short decode on IO): it selects the
                        // PLAY proxy size and is recorded on the asset for every later open.
                        val tiered = if (importedAsset.type == MediaType.VIDEO) {
                            withContext(Dispatchers.IO) {
                                val tier = runCatching {
                                    DeviceProfiler.profile(
                                        appContext,
                                        Uri.parse(importedAsset.uriString),
                                        importedAsset
                                    ).tier
                                }.getOrDefault(DeviceProfiler.TIER_540)
                                importedAsset.copy(tier = tier)
                            }
                        } else importedAsset
                        imported.add(tiered)
                    }
                }
                if (imported.isEmpty()) {
                    _uiState.update { it.copy(statusToast = "Could not import selected media.") }
                    return@launch
                }
                commitProjectMutation { proj ->
                    val updatedAssets = imported + proj.assets
                    if (!addToTimeline || imported.size > 1) {
                        proj.copy(assets = updatedAssets)
                    } else {
                        val asset = imported.first()
                        val (nextTracks, nextClips, _) = insertAssetAtTime(
                            tracks = proj.tracks,
                            clips = proj.clips,
                            asset = asset,
                            desiredStartMs = _uiState.value.playheadMs,
                            explicitTrackId = null
                        )
                        proj.copy(assets = updatedAssets, tracks = nextTracks, clips = nextClips)
                    }
                }
                _uiState.update { it.copy(importProgressMessage = "Preparing audio waveforms & playback...") }
                extractMissingWaveformsForProject(_uiState.value.project)
                val importedAudioUris = imported
                    .filter { (it.type == MediaType.AUDIO || it.hasAudio) && it.uriString.isNotBlank() }
                    .map { it.uriString }
                refreshMissingThumbnails()
                sessionImportedAssetIds.addAll(imported.map { it.id })
                ensureProxyVideosForProject(imported.filter { it.type == MediaType.VIDEO })
                _uiState.update {
                    it.copy(
                        showMediaSheet = false,
                        statusToast = if (imported.size > 1) {
                            "Imported ${imported.size} files to Media Bin"
                        } else {
                            "Imported ${imported.first().name}"
                        }
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(isImportingMedia = false, importProgressMessage = null)
                }
            }
        }
    }

    /**
     * Opens media shared from another app directly in the editor inside a new project matched to
     * the first visual file's aspect ratio, placing all shared clips sequentially on the timeline.
     */
    fun importSharedMediaAndOpen(uris: List<Uri>, onOpenEditor: () -> Unit) {
        if (uris.isEmpty()) return
        pause()
        onOpenEditor()
        viewModelScope.launch {
            val settings = _uiState.value.appSettings
            _uiState.update {
                it.copy(
                    isImportingMedia = true,
                    importProgressMessage = "Opening shared media (1/${uris.size})...",
                    showProjectsSheet = false,
                    showNewProjectDialog = false,
                    showMediaSheet = false
                )
            }
            try {
                val imported = mutableListOf<MediaAsset>()
                uris.forEachIndexed { idx, uri ->
                    _uiState.update {
                        it.copy(importProgressMessage = "Importing ${idx + 1}/${uris.size}...")
                    }
                    val asset = MediaPipeline.importMediaUri(appContext, uri, null, settings)
                    if (asset != null) {
                        val tiered = if (asset.type == MediaType.VIDEO) {
                            withContext(Dispatchers.IO) {
                                val tier = runCatching {
                                    DeviceProfiler.profile(
                                        appContext,
                                        Uri.parse(asset.uriString),
                                        asset
                                    ).tier
                                }.getOrDefault(DeviceProfiler.TIER_540)
                                asset.copy(tier = tier)
                            }
                        } else asset
                        imported.add(tiered)
                    }
                }
                if (imported.isEmpty()) {
                    _uiState.update { it.copy(statusToast = "Could not open shared media file.") }
                    return@launch
                }

                val firstVisual = imported.firstOrNull { it.type == MediaType.VIDEO || it.type == MediaType.IMAGE }
                val aspectPreset = if (firstVisual != null && firstVisual.width > 0 && firstVisual.height > 0) {
                    val ratio = firstVisual.width.toFloat() / firstVisual.height.toFloat()
                    when {
                        ratio < 0.72f -> SocialAspectPreset.VERTICAL_9_16
                        ratio < 0.92f -> SocialAspectPreset.PORTRAIT_4_5
                        ratio <= 1.15f -> SocialAspectPreset.SQUARE_1_1
                        else -> SocialAspectPreset.LANDSCAPE_16_9
                    }
                } else {
                    SocialAspectPreset.VERTICAL_9_16
                }
                val projectName = if (imported.size == 1) {
                    imported.first().name.substringBeforeLast('.').trim().ifBlank { "Shared Media" }.take(32)
                } else {
                    "Shared ${imported.size} Clips"
                }

                var tracks: List<TimelineTrack> = listOf(
                    TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false)
                )
                var clips: List<TimelineClip> = emptyList()
                var visualCursorMs = 0L
                var audioCursorMs = 0L
                for (asset in imported) {
                    val desiredStart = if (asset.type == MediaType.AUDIO) audioCursorMs else visualCursorMs
                    val (nextTracks, nextClips, addedClip) = insertAssetAtTime(
                        tracks = tracks,
                        clips = clips,
                        asset = asset,
                        desiredStartMs = desiredStart,
                        explicitTrackId = null
                    )
                    tracks = nextTracks
                    clips = nextClips
                    if (asset.type == MediaType.AUDIO) {
                        audioCursorMs = addedClip.endTimeMs
                    } else {
                        visualCursorMs = addedClip.endTimeMs
                    }
                }

                val freshProject = GradenProject(
                    name = projectName,
                    fps = 30,
                    width = aspectPreset.width,
                    height = aspectPreset.height,
                    aspectLabel = aspectPreset.ratioLabel,
                    proxyEnabled = true,
                    tracks = TimelineEngine.normalizeTrackOrder(tracks),
                    clips = clips,
                    assets = imported
                )
                withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, freshProject) }
                val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
                undoStack.clear()
                redoStack.clear()
                _uiState.update {
                    it.copy(
                        project = freshProject,
                        savedProjects = all,
                        playheadMs = 0L,
                        selectedClipIds = clips.firstOrNull()?.let { c -> setOf(c.id) } ?: emptySet(),
                        activeInspectorTab = ActiveInspectorTab.NONE,
                        selectedEffectId = null,
                        exportSettings = it.exportSettings.copy(
                            fps = freshProject.fps,
                            customWidth = freshProject.width,
                            customHeight = freshProject.height
                        ),
                        hasUnsavedChanges = false,
                        canUndo = false,
                        canRedo = false,
                        statusToast = if (imported.size == 1) "Opened ${imported.first().name}" else "Opened ${imported.size} shared files"
                    )
                }
                syncPlayerLayers(exact = true)
                requestRenderFrame(computeScopes = false, fastMode = false)
                extractMissingWaveformsForProject(freshProject)
                refreshMissingThumbnails()
                sessionImportedAssetIds.addAll(imported.map { it.id })
                ensureProxyVideosForProject(imported.filter { it.type == MediaType.VIDEO })
            } finally {
                _uiState.update {
                    it.copy(isImportingMedia = false, importProgressMessage = null)
                }
            }
        }
    }

    /**
     * Media-bin delete: first ASK. Sets [pendingMediaDelete] with the assets and the timeline clips
     * that reference them, so the UI can warn that those clips will be removed from the timeline.
     * The destructive action happens in [confirmDeletePendingMedia].
     */
    fun requestDeleteMediaAssets(assetIds: Set<String>) {
        if (assetIds.isEmpty()) return
        val proj = _uiState.value.project
        val deletedAssets = proj.assets.filter { it.id in assetIds }
        if (deletedAssets.isEmpty()) return
        // Clips on any track that reference these assets (video clips split off audio may share).
        val usedByClipIds = proj.clips.filter { it.assetId in assetIds }.map { it.id }.toSet()
        _uiState.update {
            it.copy(
                pendingMediaDelete = PendingMediaDelete(
                    assetIds = assetIds,
                    usedByClipIds = usedByClipIds
                )
            )
        }
    }

    /**
     * Batch delete files and/or folders from the Media Bin: first ASK with a timeline-usage
     * warning covering both directly selected files and any files inside selected folders.
     */
    fun requestDeleteMediaSelection(assetIds: Set<String>, folderIds: Set<String>) {
        if (assetIds.isEmpty() && folderIds.isEmpty()) return
        val proj = _uiState.value.project
        val validFolders = proj.mediaFolders.filter { it.id in folderIds }.map { it.id }.toSet()
        val assetsInFolders = proj.assets.filter { it.folderId in validFolders }.map { it.id }.toSet()
        val allAssetIds = (assetIds.filter { id -> proj.assets.any { it.id == id } }.toSet()) + assetsInFolders
        if (allAssetIds.isEmpty() && validFolders.isEmpty()) return
        val usedByClipIds = proj.clips.filter { it.assetId in allAssetIds }.map { it.id }.toSet()
        _uiState.update {
            it.copy(
                pendingMediaDelete = PendingMediaDelete(
                    assetIds = allAssetIds,
                    usedByClipIds = usedByClipIds,
                    folderIds = validFolders
                )
            )
        }
    }

    /** Folder delete: files in the folder (they stay on disk in Root) plus a confirmation. */
    fun requestDeleteMediaFolder(folderId: String) {
        val proj = _uiState.value.project
        val folder = proj.mediaFolders.firstOrNull { it.id == folderId } ?: return
        val assetIds = proj.assets.filter { it.folderId == folderId }.map { it.id }.toSet()
        val usedByClipIds = proj.clips.filter { it.assetId in assetIds }.map { it.id }.toSet()
        _uiState.update {
            it.copy(
                pendingMediaDelete = PendingMediaDelete(
                    assetIds = assetIds,
                    usedByClipIds = usedByClipIds,
                    folderId = folderId,
                    folderName = folder.name
                )
            )
        }
    }

    /** Performs the delete the user confirmed: removes timeline clips, assets, and/or folders. */
    fun confirmDeletePendingMedia() {
        val pending = _uiState.value.pendingMediaDelete ?: return
        _uiState.update { it.copy(pendingMediaDelete = null) }
        if (pending.folderId != null && pending.folderIds.isEmpty()) {
            // Deleting a single folder via chip 'X' clears its membership; media stays usable in Root.
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                val deletedParent = proj.mediaFolders.firstOrNull { it.id == pending.folderId }?.parentFolderId
                proj.copy(
                    mediaFolders = proj.mediaFolders
                        .filterNot { it.id == pending.folderId }
                        .map { f -> if (f.parentFolderId == pending.folderId) f.copy(parentFolderId = deletedParent) else f },
                    assets = proj.assets.map { a -> if (a.folderId == pending.folderId) a.copy(folderId = deletedParent) else a }
                )
            }
            _uiState.update { it.copy(statusToast = "Folder removed (files kept in Root)") }
            return
        }
        if (pending.assetIds.isEmpty() && pending.folderIds.isEmpty()) return

        val recordUndoForAssets = pending.usedByClipIds.isEmpty()
        // 1) Remove every timeline clip that references a deleted asset, so the timeline does not
        //    point at missing media (and the track/playhead re-lay out).
        if (pending.usedByClipIds.isNotEmpty()) {
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.filterNot { it.id in pending.usedByClipIds })
            }
        }

        // 2) Remove selected folders + assets and cancel their proxies.
        val deletedAssets = _uiState.value.project.assets.filter { it.id in pending.assetIds }
        if (deletedAssets.isNotEmpty()) {
            proxyBuilder.cancel(deletedAssets.map { it.id }.toSet())
            viewModelScope.launch(Dispatchers.IO) {
                val dir = ProxyStore.dir(AppStorageManager.activeDataRoot(appContext))
                deletedAssets.forEach { ProxyStore.deleteFor(dir, it.id, it.durationMs) }
            }
        }
        commitProjectMutation(recordUndo = recordUndoForAssets, pruneEmpty = false) { proj ->
            proj.copy(
                mediaFolders = if (pending.folderIds.isNotEmpty()) {
                    proj.mediaFolders
                        .filterNot { it.id in pending.folderIds }
                        .map { f -> if (f.parentFolderId in pending.folderIds) f.copy(parentFolderId = null) else f }
                } else proj.mediaFolders,
                assets = proj.assets
                    .filterNot { it.id in pending.assetIds }
                    .map { a -> if (a.folderId in pending.folderIds) a.copy(folderId = null) else a }
            )
        }

        val summaryParts = buildList {
            if (pending.folderIds.isNotEmpty()) {
                add("${pending.folderIds.size} folder${if (pending.folderIds.size > 1) "s" else ""}")
            }
            if (pending.assetIds.isNotEmpty()) {
                add("${pending.assetIds.size} item${if (pending.assetIds.size > 1) "s" else ""}")
            }
            if (pending.usedByClipIds.isNotEmpty()) {
                add("${pending.usedByClipIds.size} timeline clip${if (pending.usedByClipIds.size > 1) "s" else ""}")
            }
        }
        _uiState.update { it.copy(statusToast = "Deleted ${summaryParts.joinToString(" and ")}") }
        if (deletedAssets.isEmpty()) return

        // 3) Delete the on-disk media/thumb/proxy files now unreferenced by any project.
        viewModelScope.launch(Dispatchers.IO) {
            val allProj = MediaPipeline.loadAllProjects(appContext) + _uiState.value.project
            val referencedPaths = HashSet<String>()
            for (p in allProj) {
                for (a in p.assets) {
                    Uri.parse(a.uriString).path?.let(referencedPaths::add)
                    a.thumbnailPath?.let(referencedPaths::add)
                    a.proxyPath?.let(referencedPaths::add)
                    a.proxyVideoPath?.let { Uri.parse(it).path?.let(referencedPaths::add) }
                }
                for (c in p.clips) {
                    Uri.parse(c.uriString).path?.let(referencedPaths::add)
                    c.proxyUriString?.let { Uri.parse(it).path?.let(referencedPaths::add) }
                    referencedPaths.addAll(c.thumbnailPaths)
                }
            }
            for (dead in deletedAssets) {
                listOfNotNull(
                    Uri.parse(dead.uriString).path,
                    dead.thumbnailPath,
                    dead.proxyPath,
                    dead.proxyVideoPath?.let { Uri.parse(it).path }
                ).forEach { p ->
                    if (p !in referencedPaths && (p.contains("/graden_media/") || p.contains("/graden_thumbs/") || p.contains("/graden_proxies/"))) {
                        runCatching { File(p).delete() }
                    }
                }
            }
        }
    }

    fun dismissPendingMediaDelete() {
        _uiState.update { it.copy(pendingMediaDelete = null) }
    }

    /** Legacy one-shot delete kept for any caller that does not want a prompt. */
    fun deleteMediaAssets(assetIds: Set<String>) {
        if (assetIds.isEmpty()) return
        val projBefore = _uiState.value.project
        val deletedAssets = projBefore.assets.filter { it.id in assetIds }
        if (deletedAssets.isEmpty()) return

        // Stop any proxy work for the deleted assets and remove their proxy files.
        proxyBuilder.cancel(deletedAssets.map { it.id }.toSet())
        viewModelScope.launch(Dispatchers.IO) {
            val dir = ProxyStore.dir(AppStorageManager.activeDataRoot(appContext))
            deletedAssets.forEach { ProxyStore.deleteFor(dir, it.id, it.durationMs) }
        }

        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(assets = proj.assets.filterNot { it.id in assetIds })
        }

        // Safely clean up orphaned internal media/proxy/thumb files not referenced by any remaining clip or project
        viewModelScope.launch(Dispatchers.IO) {
            val allProj = MediaPipeline.loadAllProjects(appContext) + _uiState.value.project
            val referencedPaths = HashSet<String>()
            for (p in allProj) {
                for (a in p.assets) {
                    Uri.parse(a.uriString).path?.let(referencedPaths::add)
                    a.thumbnailPath?.let(referencedPaths::add)
                    a.proxyPath?.let(referencedPaths::add)
                    a.proxyVideoPath?.let { Uri.parse(it).path?.let(referencedPaths::add) }
                }
                for (c in p.clips) {
                    Uri.parse(c.uriString).path?.let(referencedPaths::add)
                    c.proxyUriString?.let { Uri.parse(it).path?.let(referencedPaths::add) }
                    referencedPaths.addAll(c.thumbnailPaths)
                }
            }
            for (dead in deletedAssets) {
                listOfNotNull(
                    Uri.parse(dead.uriString).path,
                    dead.thumbnailPath,
                    dead.proxyPath,
                    dead.proxyVideoPath?.let { Uri.parse(it).path }
                ).forEach { p ->
                    if (p !in referencedPaths && (p.contains("/graden_media/") || p.contains("/graden_thumbs/") || p.contains("/graden_proxies/"))) {
                        runCatching { File(p).delete() }
                    }
                }
            }
        }

        _uiState.update {
            it.copy(statusToast = "Deleted ${deletedAssets.size} item${if (deletedAssets.size > 1) "s" else ""} from Media Bin")
        }
    }

    fun createMediaFolder(name: String, parentFolderId: String? = null) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val folder = MediaFolder(name = clean, parentFolderId = parentFolderId)
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(mediaFolders = proj.mediaFolders + folder)
        }
        _uiState.update { it.copy(statusToast = "Created folder \"$clean\"") }
    }

    fun deleteMediaFolder(folderId: String) {
        // Ask first (shows affected clips too); confirm clears the folder and keeps files in Root.
        requestDeleteMediaFolder(folderId)
    }

    fun moveMediaAssetsToFolder(assetIds: Set<String>, folderId: String?) {
        if (assetIds.isEmpty()) return
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(assets = proj.assets.map { a ->
                if (a.id in assetIds) a.copy(folderId = folderId) else a
            })
        }
        val destName = _uiState.value.project.mediaFolders.firstOrNull { it.id == folderId }?.name ?: "Root"
        _uiState.update {
            it.copy(statusToast = "Moved ${assetIds.size} item${if (assetIds.size > 1) "s" else ""} to $destName")
        }
    }

    /**
     * Queues a single edit-friendly PLAY proxy per video asset that doesn't already have one
     * (ready, in-flight, or permanently failed). Never runs duplicate SCRUB or SEEKABLE passes.
     */
    private fun ensureProxyVideosForProject(targetAssets: List<MediaAsset>? = null) {
        val project = _uiState.value.project
        val timelineAssetIds = project.clips.map { it.assetId }.toSet()
        val scoped = (targetAssets ?: project.assets.filter {
            it.id in timelineAssetIds || it.id in sessionImportedAssetIds
        })
        val candidates = scoped
            .filter { it.type == MediaType.VIDEO && it.uriString.isNotBlank() }
        if (candidates.isEmpty()) return
        val known = _uiState.value.project.assets.associateBy { it.id }
        val dir = ProxyStore.dir(AppStorageManager.activeDataRoot(appContext))
        for (asset in candidates) {
            val current = known[asset.id] ?: asset
            if (proxyBuilder.hasOrPending(current)) continue
            proxyBuilder.enqueue(current, clipByClip = targetAssets != null)
        }
        // Reclaim proxies of assets no longer in the project.
        val liveIds = _uiState.value.project.assets.map { it.id }.toSet()
        val liveDurations = _uiState.value.project.assets.associate { it.id to it.durationMs }
        viewModelScope.launch(Dispatchers.IO) {
            ProxyStore.cleanupOrphans(dir, liveIds, liveDurations)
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
        // Placing an asset on the timeline brings it into proxy scope.
        if (asset.type == MediaType.VIDEO) ensureProxyVideosForProject(listOf(asset))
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
                MediaType.SHAPE -> TrackCategory.SHAPE
                MediaType.OBJECT_3D -> TrackCategory.OBJECT_3D
                MediaType.CAMERA_3D -> TrackCategory.CAMERA
                MediaType.VIDEO, MediaType.IMAGE -> TrackCategory.VIDEO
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
        val separateAudio = _uiState.value.appSettings.separateAudioOnInsert
        val linkId = if (separateAudio && asset.type == MediaType.VIDEO && asset.hasAudio) UUID.randomUUID().toString() else null
        val dur = if (asset.type == MediaType.AUDIO || asset.type == MediaType.VIDEO) {
            asset.durationMs.coerceAtLeast(50L)
        } else {
            asset.durationMs.coerceAtLeast(1500L)
        }
        val anchorStart = desiredStartMs.coerceAtLeast(0L)

        val rawClip = TimelineClip(
            assetId = asset.id,
            name = asset.name,
            uriString = asset.uriString,
            proxyUriString = asset.proxyVideoPath ?: asset.proxyPath,
            type = asset.type,
            trackId = explicitTrackId ?: "V1",
            startTimeMs = anchorStart,
            durationMs = dur,
            sourceDurationMs = dur,
            sourceWidth = asset.width,
            sourceHeight = asset.height,
            linkedGroupId = linkId,
            isAnimatedGif = asset.isAnimatedGif || com.example.engine.GifCodec.isGifSource(asset.uriString),
            transform = ClipTransform(),
            thumbnailPaths = listOfNotNull(asset.thumbnailPath),
            waveformPeaks = asset.waveformPeaks
        )
        val (tracksWithMain, clipsWithMain, placedMain) = TimelineEngine.placeAtTimeWithAutoTrack(
            tracks = tracks,
            clips = clips,
            candidate = rawClip,
            explicitTrackId = explicitTrackId,
            preferLowestVisualForLink = (linkId != null)
        )
        val finalMain = if (placedMain.trackId != "V1" && asset.type != MediaType.AUDIO &&
            asset.type != MediaType.TEXT && asset.type != MediaType.CAPTION && linkId == null
        ) {
            placedMain.copy(transform = ClipTransform(scale = 0.55f, offsetX = 0f, offsetY = 0f))
        } else placedMain

        var updatedTracks = tracksWithMain
        var updatedClips = clipsWithMain.map { if (it.id == finalMain.id) finalMain else it }

        // Spawn linked Audio clip strictly at playhead / main start on the adjacent top audio track
        if (linkId != null) {
            val rawAudio = TimelineClip(
                assetId = asset.id,
                name = "${asset.name.substringBeforeLast('.')} (Audio)",
                uriString = asset.uriString,
                type = MediaType.AUDIO,
                trackId = "A1",
                startTimeMs = finalMain.startTimeMs,
                durationMs = finalMain.durationMs,
                sourceDurationMs = finalMain.sourceDurationMs,
                linkedGroupId = linkId,
                waveformPeaks = asset.waveformPeaks
            )
            val (nextTracksAudio, nextClipsAudio, _) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = updatedTracks,
                clips = updatedClips,
                candidate = rawAudio,
                explicitTrackId = null,
                preferLowestVisualForLink = true
            )
            updatedTracks = nextTracksAudio
            updatedClips = nextClipsAudio
        }

        return Triple(TimelineEngine.normalizeTrackOrder(updatedTracks), updatedClips, finalMain)
    }

    private fun refreshMissingThumbnails() {
        viewModelScope.launch {
            val currentClips = _uiState.value.project.clips
            val needsThumbs = currentClips.filter {
                ((it.type == MediaType.VIDEO || it.isAnimatedGif) && it.thumbnailPaths.size <= 1 ||
                    (it.type == MediaType.IMAGE || it.type == MediaType.SHAPE) && it.thumbnailPaths.isEmpty()) &&
                    it.uriString.isNotBlank()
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

    private suspend fun extractMissingWaveformsForProject(proj: GradenProject) {
        val assetsById = proj.assets.associateBy { it.id }
        val needsClips = proj.clips.filter { clip ->
            val clipMayHaveAudio = clip.type == MediaType.AUDIO ||
                (clip.type == MediaType.VIDEO && (assetsById[clip.assetId]?.hasAudio != false))
            clipMayHaveAudio &&
                (clip.waveformPeaks.isEmpty() || clip.waveformPeaks.all { p -> p <= 0.001f }) &&
                clip.uriString.isNotBlank()
        }
        val needsAssets = proj.assets.filter {
            it.hasAudio &&
                (it.waveformPeaks.isEmpty() || it.waveformPeaks.all { p -> p <= 0.001f }) &&
                it.uriString.isNotBlank()
        }
        val uris = (needsClips.map { it.uriString to it.sourceDurationMs } +
            needsAssets.map { it.uriString to it.durationMs }).distinctBy { it.first }
        for ((uriStr, durMs) in uris) {
            val peaks = AudioWaveformExtractor.extractPeaks(
                uriString = uriStr,
                durationMsHint = durMs,
                context = appContext
            )
            if (peaks.isNotEmpty() && peaks.any { p -> p > 0.001f }) {
                _uiState.update { state ->
                    state.copy(
                        project = state.project.copy(
                            assets = state.project.assets.map { a ->
                                if (a.uriString == uriStr &&
                                    (a.waveformPeaks.isEmpty() || a.waveformPeaks.all { p -> p <= 0.001f })
                                ) a.copy(waveformPeaks = peaks) else a
                            },
                            clips = state.project.clips.map { c ->
                                if (c.uriString == uriStr &&
                                    (c.waveformPeaks.isEmpty() || c.waveformPeaks.all { p -> p <= 0.001f })
                                ) c.copy(waveformPeaks = peaks) else c
                            }
                        )
                    )
                }
            }
        }
    }

    private fun refreshMissingWaveforms() {
        viewModelScope.launch {
            extractMissingWaveformsForProject(_uiState.value.project)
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
                trackId = "T1",
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                textContent = text,
                textColorHex = colorHex
            )
            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                candidate = rawClip
            )
            createdId = placed.id
            proj.copy(
                assets = listOf(asset) + proj.assets,
                tracks = nextTracks,
                clips = nextClips
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(createdId),
                activeInspectorTab = if (asCaption) ActiveInspectorTab.TEXT_STYLE else it.activeInspectorTab,
                showTextDialog = false,
                editingTextClipId = null
            )
        }
    }

    fun addGraphicBadgeClip(label: String = "Lower 3rd") {
        var createdId: String? = null
        commitProjectMutation { proj ->
            val asset = MediaAsset(
                name = label,
                uriString = "",
                type = MediaType.SHAPE,
                durationMs = 3500L
            )
            val rawClip = TimelineClip(
                assetId = asset.id,
                name = label,
                uriString = "",
                type = MediaType.SHAPE,
                trackId = "S1",
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height
            )
            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                candidate = rawClip
            )
            createdId = placed.id
            proj.copy(
                assets = listOf(asset) + proj.assets,
                tracks = nextTracks,
                clips = nextClips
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
        refreshMissingThumbnails()
    }

    fun splitAllTracksAtPlayhead() {
        val playhead = _uiState.value.playheadMs
        val current = _uiState.value.project
        val (nextClips, count) = TimelineEngine.splitAllAtPlayhead(
            tracks = current.tracks,
            clips = current.clips,
            playheadMs = playhead
        )
        if (count == 0) {
            _uiState.update { it.copy(statusToast = "Move playhead inside at least one clip to split all") }
            return
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                statusToast = "Split $count ${if (count == 1) "clip" else "clips"} across all tracks"
            )
        }
        refreshMissingThumbnails()
    }

    fun deleteBackwardAtPlayhead() {
        val playhead = _uiState.value.playheadMs
        if (playhead <= 0L) {
            _uiState.update { it.copy(statusToast = "Move playhead forward to delete backward") }
            return
        }
        val current = _uiState.value.project
        val result = TimelineEngine.deleteBackwardAtPlayhead(
            tracks = current.tracks,
            clips = current.clips,
            playheadMs = playhead
        )
        if (result.deletedCount == 0 && result.trimmedCount == 0) {
            _uiState.update { it.copy(statusToast = "Nothing before playhead to delete") }
            return
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = true) { proj ->
            proj.copy(clips = result.clips)
        }
        _uiState.update {
            it.copy(
                playheadMs = 0L,
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                statusToast = "Deleted backward (${result.deletedCount} removed, ${result.trimmedCount} trimmed)"
            )
        }
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = false, fastMode = false)
        refreshMissingThumbnails()
    }

    fun deleteForwardAtPlayhead() {
        val playhead = _uiState.value.playheadMs
        val current = _uiState.value.project
        val result = TimelineEngine.deleteForwardAtPlayhead(
            tracks = current.tracks,
            clips = current.clips,
            playheadMs = playhead
        )
        if (result.deletedCount == 0 && result.trimmedCount == 0) {
            _uiState.update { it.copy(statusToast = "Nothing after playhead to delete") }
            return
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = true) { proj ->
            proj.copy(clips = result.clips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                statusToast = "Deleted forward (${result.deletedCount} removed, ${result.trimmedCount} trimmed)"
            )
        }
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = false, fastMode = false)
        refreshMissingThumbnails()
    }

    private fun remapEffectToDuration(
        fx: ClipEffect,
        srcDurMs: Long,
        dstDurMs: Long
    ): ClipEffect {
        val safeDst = dstDurMs.coerceAtLeast(150L)
        val safeSrc = srcDurMs.coerceAtLeast(0L)
        val coversFullSource = safeSrc <= 0L || (fx.rangeStartMs <= 200L && fx.rangeEndMs >= safeSrc - 200L)
        val minSpan = 150L.coerceAtMost(safeDst)

        val (newStart, newEnd, scale) = if (coversFullSource) {
            Triple(0L, safeDst, if (safeSrc > 0L) safeDst.toDouble() / safeSrc.toDouble() else 1.0)
        } else {
            val ratio = safeDst.toDouble() / safeSrc.toDouble()
            val s = (fx.rangeStartMs * ratio).toLong().coerceIn(0L, (safeDst - minSpan).coerceAtLeast(0L))
            val e = (fx.rangeEndMs * ratio).toLong().coerceIn(s + minSpan, safeDst)
            Triple(s, e, ratio)
        }
        val remappedKfs = fx.keyframes.map { kf ->
            kf.copy(timeOffsetMs = (kf.timeOffsetMs * scale).toLong().coerceIn(newStart, newEnd))
        }
        return fx.copy(
            id = UUID.randomUUID().toString(),
            rangeStartMs = newStart,
            rangeEndMs = newEnd,
            keyframes = remappedKfs
        )
    }

    private fun remapMaskToDuration(
        mask: ClipMask,
        srcDurMs: Long,
        dstDurMs: Long
    ): ClipMask {
        val safeDst = dstDurMs.coerceAtLeast(150L)
        val safeSrc = srcDurMs.coerceAtLeast(0L)
        val coversFullSource = safeSrc <= 0L || (mask.rangeStartMs <= 200L && mask.rangeEndMs >= safeSrc - 200L)
        val minSpan = 150L.coerceAtMost(safeDst)

        val (newStart, newEnd, scale) = if (coversFullSource) {
            Triple(0L, safeDst, if (safeSrc > 0L) safeDst.toDouble() / safeSrc.toDouble() else 1.0)
        } else {
            val ratio = safeDst.toDouble() / safeSrc.toDouble()
            val s = (mask.rangeStartMs * ratio).toLong().coerceIn(0L, (safeDst - minSpan).coerceAtLeast(0L))
            val e = (mask.rangeEndMs * ratio).toLong().coerceIn(s + minSpan, safeDst)
            Triple(s, e, ratio)
        }
        val remappedKfs = mask.keyframes.map { kf ->
            kf.copy(timeOffsetMs = (kf.timeOffsetMs * scale).toLong().coerceIn(newStart, newEnd))
        }
        return mask.copy(
            id = UUID.randomUUID().toString(),
            rangeStartMs = newStart,
            rangeEndMs = newEnd,
            keyframes = remappedKfs
        )
    }

    fun copyClipEffects(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val isAudio = clip.type == MediaType.AUDIO
        val nonDefaultAudioMix = clip.eqLowDb != 0f || clip.eqMidDb != 0f || clip.eqHighDb != 0f ||
            clip.pitchSemitones != 0f || clip.pan != 0f || clip.fadeInMs > 0L || clip.fadeOutMs > 0L
        val copiedFx = if (isAudio) {
            clip.effects.filter { it.type.isAudioEffect }
        } else {
            // Preserve both visual FX and any audio FX attached to video clips
            clip.effects
        }
        val hasGrade = !isAudio && !clip.colorGrade.isNeutral
        val hasMasks = !isAudio && clip.masks.isNotEmpty()
        val hasTransitions = clip.transitionIn != null || clip.transitionOut != null
        val copied = CopiedClipEffects(
            isAudioSource = isAudio,
            sourceClipName = clip.name,
            sourceDurationMs = clip.durationMs.coerceAtLeast(1L),
            effects = copiedFx,
            colorGrade = if (hasGrade) clip.colorGrade else null,
            chromaKeyColorHex = if (!isAudio && copiedFx.any { it.type == EffectType.CHROMA_KEY }) clip.chromaKeyColorHex else null,
            masks = if (isAudio) emptyList() else clip.masks,
            hasAudioMix = isAudio || nonDefaultAudioMix,
            eqLowDb = clip.eqLowDb,
            eqMidDb = clip.eqMidDb,
            eqHighDb = clip.eqHighDb,
            pitchSemitones = clip.pitchSemitones,
            pan = clip.pan,
            fadeInMs = clip.fadeInMs,
            fadeOutMs = clip.fadeOutMs,
            transitionIn = clip.transitionIn,
            transitionOut = clip.transitionOut
        )

        val parts = buildList {
            if (copiedFx.isNotEmpty()) add("${copiedFx.size} FX")
            if (hasGrade) add("Color Grade")
            if (hasMasks) add("${clip.masks.size} ${if (clip.masks.size == 1) "mask" else "masks"}")
            if (hasTransitions) add("Transitions")
            if (nonDefaultAudioMix) add("Audio Mix")
        }
        val toast = if (parts.isEmpty()) {
            "No effects found on ${clip.name}"
        } else {
            "Copied ${parts.joinToString(" + ")} from ${clip.name}"
        }

        _uiState.update {
            it.copy(
                copiedEffects = copied,
                contextMenuClipId = null,
                statusToast = toast
            )
        }
    }

    fun pasteClipEffects(clipId: String) {
        val copied = _uiState.value.copiedEffects ?: return
        val destClip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val isDestAudio = destClip.type == MediaType.AUDIO
        val isDestVideo = destClip.type == MediaType.VIDEO
        val (copiedAudioFx, copiedVisualFx) = copied.effects.partition { it.type.isAudioEffect }

        val canPasteVisual = !isDestAudio && !copied.isAudioSource && (
            copiedVisualFx.isNotEmpty() ||
                copied.colorGrade != null ||
                copied.masks.isNotEmpty() ||
                copied.chromaKeyColorHex != null
            )
        val canPasteAudio = (isDestAudio || isDestVideo) && (
            copiedAudioFx.isNotEmpty() || copied.hasAudioMix || copied.isAudioSource
            )
        val canPasteTransitions = copied.transitionIn != null || copied.transitionOut != null

        if (!canPasteVisual && !canPasteAudio && !canPasteTransitions) {
            _uiState.update {
                it.copy(
                    contextMenuClipId = null,
                    statusToast = if (isDestAudio && !copied.isAudioSource) {
                        "No audio effects copied from ${copied.sourceClipName}"
                    } else {
                        "Nothing to paste from ${copied.sourceClipName}"
                    }
                )
            }
            return
        }

        val srcDur = copied.sourceDurationMs
        val appliedParts = mutableListOf<String>()

        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val dur = c.durationMs.coerceAtLeast(150L)
                    val clonedVisualFx = if (canPasteVisual) {
                        copiedVisualFx.map { remapEffectToDuration(it, srcDur, dur) }
                    } else {
                        c.effects.filterNot { it.type.isAudioEffect }
                    }
                    val clonedAudioFx = if (canPasteAudio) {
                        copiedAudioFx.map { remapEffectToDuration(it, srcDur, dur) }
                    } else {
                        c.effects.filter { it.type.isAudioEffect }
                    }
                    val clonedMasks = if (!isDestAudio && copied.masks.isNotEmpty()) {
                        copied.masks.map { remapMaskToDuration(it, srcDur, dur) }
                    } else {
                        c.masks
                    }

                    if (isDestAudio) {
                        c.copy(
                            effects = clonedAudioFx,
                            eqLowDb = if (copied.hasAudioMix || copied.isAudioSource) copied.eqLowDb else c.eqLowDb,
                            eqMidDb = if (copied.hasAudioMix || copied.isAudioSource) copied.eqMidDb else c.eqMidDb,
                            eqHighDb = if (copied.hasAudioMix || copied.isAudioSource) copied.eqHighDb else c.eqHighDb,
                            pitchSemitones = if (copied.hasAudioMix || copied.isAudioSource) copied.pitchSemitones else c.pitchSemitones,
                            pan = if (copied.hasAudioMix || copied.isAudioSource) copied.pan else c.pan,
                            fadeInMs = if (copied.hasAudioMix || copied.isAudioSource) copied.fadeInMs.coerceIn(0L, dur / 2) else c.fadeInMs,
                            fadeOutMs = if (copied.hasAudioMix || copied.isAudioSource) copied.fadeOutMs.coerceIn(0L, dur / 2) else c.fadeOutMs,
                            transitionIn = copied.transitionIn ?: c.transitionIn,
                            transitionOut = copied.transitionOut ?: c.transitionOut
                        )
                    } else {
                        c.copy(
                            effects = clonedVisualFx + clonedAudioFx,
                            colorGrade = copied.colorGrade ?: c.colorGrade,
                            chromaKeyColorHex = copied.chromaKeyColorHex ?: c.chromaKeyColorHex,
                            masks = clonedMasks,
                            eqLowDb = if (isDestVideo && copied.hasAudioMix) copied.eqLowDb else c.eqLowDb,
                            eqMidDb = if (isDestVideo && copied.hasAudioMix) copied.eqMidDb else c.eqMidDb,
                            eqHighDb = if (isDestVideo && copied.hasAudioMix) copied.eqHighDb else c.eqHighDb,
                            pitchSemitones = if (isDestVideo && copied.hasAudioMix) copied.pitchSemitones else c.pitchSemitones,
                            pan = if (isDestVideo && copied.hasAudioMix) copied.pan else c.pan,
                            fadeInMs = if (isDestVideo && copied.hasAudioMix) copied.fadeInMs.coerceIn(0L, dur / 2) else c.fadeInMs,
                            fadeOutMs = if (isDestVideo && copied.hasAudioMix) copied.fadeOutMs.coerceIn(0L, dur / 2) else c.fadeOutMs,
                            transitionIn = copied.transitionIn ?: c.transitionIn,
                            transitionOut = copied.transitionOut ?: c.transitionOut
                        )
                    }
                }
            })
        }

        if (canPasteVisual && copiedVisualFx.isNotEmpty()) appliedParts.add("${copiedVisualFx.size} visual FX")
        if (canPasteAudio && copiedAudioFx.isNotEmpty()) appliedParts.add("${copiedAudioFx.size} audio FX")
        if (canPasteVisual && copied.colorGrade != null) appliedParts.add("Color Grade")
        if (!isDestAudio && copied.masks.isNotEmpty()) appliedParts.add("${copied.masks.size} ${if (copied.masks.size == 1) "mask" else "masks"}")
        if (canPasteTransitions) appliedParts.add("Transitions")
        if (canPasteAudio && copied.hasAudioMix && copiedAudioFx.isEmpty()) appliedParts.add("Audio Mix")

        _uiState.update {
            it.copy(
                contextMenuClipId = null,
                statusToast = "Pasted ${appliedParts.joinToString(" + ").ifBlank { "effects" }} onto ${destClip.name}"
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

    fun rippleThroughClip(clipId: String) = applyThroughClipCut(clipId, rippleCloseGap = true)

    fun deleteThroughClip(clipId: String) = applyThroughClipCut(clipId, rippleCloseGap = false)

    private fun applyThroughClipCut(clipId: String, rippleCloseGap: Boolean) {
        val state = _uiState.value
        val current = state.project
        val clip = current.clips.firstOrNull { it.id == clipId } ?: state.selectedClip ?: return
        val targetTrack = current.tracks.firstOrNull { it.id == clip.trackId }
        if (targetTrack?.isLocked == true) {
            _uiState.update { it.copy(contextMenuClipId = null, statusToast = "Track is locked") }
            return
        }
        val startMs = clip.startTimeMs
        val endMs = clip.endTimeMs
        val gapMs = (endMs - startMs).coerceAtLeast(0L)
        val result = if (rippleCloseGap) {
            TimelineEngine.rippleThroughRange(current.tracks, current.clips, startMs, endMs)
        } else {
            TimelineEngine.deleteThroughRange(current.tracks, current.clips, startMs, endMs)
        }
        if (result.deletedCount == 0 && result.trimmedCount == 0) {
            _uiState.update { it.copy(contextMenuClipId = null, statusToast = "Nothing to remove in clip region") }
            return
        }
        val newPlayhead = if (rippleCloseGap) {
            when {
                state.playheadMs >= endMs -> (state.playheadMs - gapMs).coerceAtLeast(0L)
                state.playheadMs > startMs -> startMs
                else -> state.playheadMs
            }
        } else {
            state.playheadMs
        }
        val actionLabel = if (rippleCloseGap) "Ripple Through" else "Delete Through"
        commitProjectMutation(recordUndo = true, pruneEmpty = true) { proj ->
            proj.copy(clips = result.clips)
        }
        _uiState.update {
            it.copy(
                playheadMs = newPlayhead,
                selectedClipIds = emptySet(),
                contextMenuClipId = null,
                activeInspectorTab = ActiveInspectorTab.NONE,
                selectedEffectId = null,
                statusToast = "$actionLabel: ${result.deletedCount} removed, ${result.trimmedCount} trimmed"
            )
        }
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = false, fastMode = false)
        refreshMissingThumbnails()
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
        val st = _uiState.value
        val (snappedStart, snappedEnd, guide) = TimelineEngine.snapTrimEdges(
            clips = st.project.clips,
            clipId = clipId,
            deltaStartMs = deltaStartMs,
            deltaEndMs = deltaEndMs,
            playheadMs = st.playheadMs,
            snapEnabled = st.isSnapEnabled
        )
        if (st.snapGuideMs != guide) {
            _uiState.update { it.copy(snapGuideMs = guide) }
        }
        val edge = if (deltaStartMs != 0L) "start" else "end"
        commitProjectMutation(recordUndo = false, fastMode = true, coalesceKey = "trim:$clipId:$edge") { proj ->
            proj.copy(clips = TimelineEngine.trimClipNonOverlapping(proj.clips, clipId, snappedStart, snappedEnd))
        }
        trimRefreshJob?.cancel()
        trimRefreshJob = viewModelScope.launch {
            delay(280L)
            refreshMissingThumbnails()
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
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "transform:${ids.sorted().joinToString(",")}") { proj ->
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
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "transform:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else if (clip.keyframes.isNotEmpty() || autoKf) {
                    // Exact-time upsert (no snap): dragging at a new playhead must create a new
                    // keyframe, not rewrite the previous one within the toggle snap window.
                    TransformMath.upsertKeyframe(clip, playhead, transform, snapMs = 0L)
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

    /** Opens the keyframe-ease panel for [clipId] when the playhead is between two keyframes. */
    fun openEasePanel(clipId: String) {
        _uiState.update {
            it.copy(contextMenuClipId = null, easePanelClipId = if (it.easePanelClipId == clipId) null else clipId)
        }
    }

    fun closeEasePanel() {
        _uiState.update { it.copy(easePanelClipId = null) }
    }

    /**
     * Applies an ease (kind, preset curve, or custom cubic Bézier) to the keyframe segment the
     * playhead is currently in: the segment-start keyframe carries the easing.
     */
    fun setKeyframeEaseAtPlayhead(
        clipId: String,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier? = null
    ) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val segment = TransformMath.segmentAt(clip, playhead)
                    if (segment != null) {
                        TransformMath.withSegmentEase(clip, segment.first.timeOffsetMs, ease, curvePoints, bezier)
                    } else clip
                }
            })
        }
    }

    /** Selects which keyframe source the dedicated Interpolation tab edits ("__GENERAL__" or effectId). */
    fun selectInterpolationTarget(targetId: String) {
        _uiState.update { it.copy(selectedInterpTargetId = targetId) }
    }

    /**
     * Applies easing strictly to a single [EffectKeyframe] inside [effectId], leaving general
     * clip transform keyframes and all other effects completely untouched.
     */
    fun setEffectKeyframeEaseAtPlayhead(
        clipId: String,
        effectId: String,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier? = null,
        explicitStartOffsetMs: Long? = null
    ) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val eff = clip.effects.firstOrNull { it.id == effectId } ?: return@map clip
                    val targetOffsetMs = explicitStartOffsetMs
                        ?: TransformMath.effectSegmentAt(clip, eff, playhead)?.first?.timeOffsetMs
                        ?: return@map clip
                    TransformMath.withEffectSegmentEase(
                        clip = clip,
                        effectId = effectId,
                        startTimeOffsetMs = targetOffsetMs,
                        ease = ease,
                        curvePoints = curvePoints,
                        bezier = bezier
                    )
                }
            })
        }
    }

    /** Updates clip-level Speed Curve settings (reusing the KeyframeEase catalog & custom Bézier). */
    fun setClipSpeedCurve(
        clipId: String,
        enabled: Boolean,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier?
    ) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else clip.copy(
                    speedCurveEnabled = enabled,
                    speedCurveEase = ease,
                    speedCurvePoints = curvePoints,
                    speedCurveBezier = bezier?.clamped(allowOvershoot = false)
                )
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
            intensity = when (type) {
                EffectType.CHROMA_KEY -> 0.50f
                EffectType.DROP_SHADOW -> 0.60f
                else -> 0.65f
            },
            secondaryParam = if (type == EffectType.CHROMA_KEY) 0.42f else 0.45f,
            tertiaryParam = if (type == EffectType.DROP_SHADOW) 0.30f else 0.35f,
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
                intensity = if (type == EffectType.DROP_SHADOW) 0.60f else 0.65f,
                secondaryParam = 0.45f,
                tertiaryParam = if (type == EffectType.DROP_SHADOW) 0.30f else 0.35f,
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
                intensity = if (type == EffectType.DROP_SHADOW) 0.60f else 0.65f,
                secondaryParam = 0.45f,
                tertiaryParam = if (type == EffectType.DROP_SHADOW) 0.30f else 0.35f,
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
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "fx_int:$clipId:$effectId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id != effectId) eff
                        else {
                            val isNonePreset = presetName.equals("None", ignoreCase = true)
                            val nextEnabled = when {
                                isNonePreset -> false
                                presetName != null -> true
                                intensity != null && intensity > 0.01f -> true
                                else -> eff.enabled
                            }
                            val hasKfs = eff.keyframes.isNotEmpty() || autoKf
                            val (eval1, eval2, eval3) = if (hasKfs) {
                                TransformMath.evaluateEffectParamsRaw(eff, localMs)
                            } else {
                                Triple(eff.intensity, eff.secondaryParam, eff.tertiaryParam)
                            }
                            val next1 = intensity?.coerceIn(0f, 1f) ?: eval1
                            val next2 = secondaryParam?.coerceIn(0f, 1f) ?: eval2
                            val next3 = tertiaryParam?.coerceIn(0f, 1f) ?: eval3
                            val base = eff.copy(
                                enabled = nextEnabled,
                                intensity = next1,
                                secondaryParam = next2,
                                tertiaryParam = next3,
                                presetName = presetName ?: eff.presetName
                            )
                            if (hasKfs) {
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

    fun updateEffectStyle(
        clipId: String,
        effectId: String,
        colorHex: Long? = null,
        angleDeg: Float? = null
    ) {
        commitProjectMutation(
            recordUndo = false,
            fastMode = true,
            pruneEmpty = false,
            coalesceKey = "fx_style:$clipId:$effectId"
        ) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else c.copy(effects = c.effects.map { eff ->
                    if (eff.id != effectId) eff
                    else eff.copy(
                        colorHex = colorHex ?: eff.colorHex,
                        angleDeg = angleDeg?.let { ((it % 360f) + 360f) % 360f } ?: eff.angleDeg
                    )
                })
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
                        keyframes = emptyList(),
                        colorHex = 0xFF000000L,
                        angleDeg = 135f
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

    /** Applies a curated visual effect preset (replacing conflicting visual effects with same types, keeping audio effects untouched). */
    fun applyVisualEffectPreset(clipId: String, preset: com.example.engine.VisualEffectPreset) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val presetEffects = preset.buildEffectsForClip(c.durationMs)
                    val audioEffects = c.effects.filter { it.type.isAudioEffect }
                    c.copy(
                        effects = audioEffects + presetEffects,
                        colorGrade = preset.optionalGrade ?: c.colorGrade
                    )
                }
            })
        }
        _uiState.update { it.copy(statusToast = "Applied preset \"${preset.name}\"") }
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
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "fx_range:$clipId:$effectId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(effects = c.effects.map { eff ->
                        if (eff.id != effectId) eff
                        else if (eff.keyframes.isNotEmpty() || autoKf) {
                            val (_, cur2, cur3) = TransformMath.evaluateEffectParamsRaw(eff, localMs)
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
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "vol:$clipId") { proj ->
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
        val clamped = volume.coerceIn(0f, 2f)
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "pan:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val (_, curPan) = TransformMath.evaluateAudioAt(c, playhead)
                    val nextKfs = if (c.audioKeyframes.isNotEmpty()) {
                        TransformMath.upsertAudioKeyframe(c, playhead, clamped, curPan)
                    } else c.audioKeyframes
                    c.copy(
                        volume = clamped,
                        muted = clamped <= 0.01f && nextKfs.isEmpty(),
                        audioKeyframes = nextKfs
                    )
                }
            })
        }
    }

    fun updateCaptionWordTiming(
        clipId: String,
        wordIndex: Int,
        newWord: String,
        newStartMs: Long? = null,
        newEndMs: Long? = null
    ) {
        val cleanedWord = newWord.trim()
        if (cleanedWord.isEmpty()) return
        commitProjectMutation(recordUndo = true, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val base = c.wordTimings.ifEmpty {
                        SrtParserAndFontEngine.computeWordTimings(c.textContent.ifBlank { c.name }, c.durationMs)
                    }
                    if (wordIndex !in base.indices) return@map c
                    val updated = base.mapIndexed { idx, timing ->
                        if (idx != wordIndex) timing
                        else {
                            val s = (newStartMs ?: timing.startMs).coerceIn(0L, (c.durationMs - 40L).coerceAtLeast(0L))
                            val e = (newEndMs ?: timing.endMs).coerceIn(s + 40L, c.durationMs.coerceAtLeast(s + 40L))
                            timing.copy(word = cleanedWord, startMs = s, endMs = e)
                        }
                    }
                    val nextText = updated.joinToString(" ") { it.word }
                    c.copy(
                        textContent = nextText,
                        name = nextText.take(28),
                        wordTimings = updated
                    )
                }
            })
        }
    }

    fun regroupCaptionClip(clipId: String, wordsPerClip: Int) {
        val targetWords = wordsPerClip.coerceIn(1, 12)
        updateCaptionWordsPerClip(targetWords)
        var firstNewId: String? = null
        commitProjectMutation(recordUndo = true, fastMode = false, pruneEmpty = false) { proj ->
            val src = proj.clips.firstOrNull { it.id == clipId && it.type == MediaType.CAPTION } ?: return@commitProjectMutation proj
            val split = SrtParserAndFontEngine.splitTranscriptIntoCaptionClips(
                text = src.textContent.ifBlank { src.name },
                baseStartMs = src.startTimeMs,
                segDurationMs = src.durationMs,
                targetTrackId = src.trackId,
                wordsPerClip = targetWords,
                preset = src.textStylePreset,
                textColorHex = src.textColorHex,
                bgColorHex = src.textBgColorHex,
                highlightColorHex = src.textHighlightColorHex,
                outlineColorHex = src.textOutlineColorHex,
                fontName = src.fontName,
                fontFilePath = src.fontFilePath,
                textScale = src.textScale,
                textAlign = src.textAlign,
                textIsBold = src.textIsBold,
                textIsItalic = src.textIsItalic
            )
            if (split.isEmpty()) return@commitProjectMutation proj
            firstNewId = split.first().id
            val nextClips = proj.clips.filterNot { it.id == src.id } + split
            proj.copy(clips = nextClips)
        }
        firstNewId?.let { id ->
            _uiState.update { it.copy(selectedClipIds = setOf(id), statusToast = "Split caption into $targetWords words/clip") }
        }
    }

    fun updateClipPan(clipId: String, pan: Float) {
        val clamped = pan.coerceIn(-1f, 1f)
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "eq:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val (curVol, _) = TransformMath.evaluateAudioAt(c, playhead)
                    val nextKfs = if (c.audioKeyframes.isNotEmpty()) {
                        TransformMath.upsertAudioKeyframe(c, playhead, curVol, clamped)
                    } else c.audioKeyframes
                    c.copy(pan = clamped, audioKeyframes = nextKfs)
                }
            })
        }
    }

    fun toggleAudioKeyframeAtPlayhead(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(audioKeyframes = TransformMath.toggleAudioKeyframe(c, playhead)) else c
            })
        }
    }

    fun jumpToPrevAudioKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val target = TransformMath.prevAudioKeyframeMs(clip, _uiState.value.playheadMs) ?: return
        seekTo(target, fastMode = false)
    }

    fun jumpToNextAudioKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val target = TransformMath.nextAudioKeyframeMs(clip, _uiState.value.playheadMs) ?: return
        seekTo(target, fastMode = false)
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
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "pitch:$clipId") { proj ->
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

    fun setClipTransition(clipId: String, transition: ClipTransition?, isOut: Boolean = false) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val sanitized = transition
                        ?.takeIf { it.type != GLTransitionType.NONE || it.audioType != AudioTransitionType.NONE }
                        ?.let {
                            it.copy(durationMs = it.durationMs.coerceIn(200L, (c.durationMs / 2).coerceAtLeast(300L)))
                        }
                    if (isOut) c.copy(transitionOut = sanitized) else c.copy(transitionIn = sanitized)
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

    fun refreshAudioInputDevices() {
        val devices = AudioTrackRecorder.listInputDevices(appContext)
        _uiState.update { st ->
            val firstArmed = st.project.tracks.firstOrNull { it.isAudio && it.isArmedForRecord && !it.isLocked }
            val activeLabel = devices.firstOrNull { it.id == firstArmed?.inputDeviceId }?.label ?: "System Default"
            st.copy(
                availableAudioInputs = devices,
                recordingInputLabel = activeLabel
            )
        }
    }

    fun toggleTrackArmRecord(trackId: String) {
        if (_uiState.value.isRecordingAudio) {
            _uiState.update { it.copy(statusToast = "Stop recording before changing armed tracks") }
            return
        }
        val target = _uiState.value.project.tracks.firstOrNull { it.id == trackId } ?: return
        if (!target.isAudio) return
        if (target.isLocked) {
            _uiState.update { it.copy(statusToast = "Unlock ${target.label} to arm for recording") }
            return
        }
        val nextArmed = !target.isArmedForRecord
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isArmedForRecord = nextArmed) else t
            })
        }
        refreshAudioInputDevices()
        _uiState.update {
            it.copy(
                statusToast = if (nextArmed) "${target.label} armed for recording" else "${target.label} disarmed"
            )
        }
    }

    fun setTrackInputDevice(trackId: String, deviceId: Int?) {
        commitProjectMutation(pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(inputDeviceId = deviceId) else t
            })
        }
        refreshAudioInputDevices()
        val label = _uiState.value.availableAudioInputs.firstOrNull { it.id == deviceId }?.label ?: "System Default"
        _uiState.update { it.copy(statusToast = "Mic input set to $label") }
    }

    fun startAudioRecording() {
        val st = _uiState.value
        if (st.isRecordingAudio) return
        if (!AudioTrackRecorder.hasRecordPermission(appContext)) {
            _uiState.update { it.copy(statusToast = "Grant microphone permission to record audio") }
            return
        }

        // Ensure at least one unlocked audio track is armed
        var armedTracks = st.project.tracks.filter { it.isAudio && it.isArmedForRecord && !it.isLocked }
        if (armedTracks.isEmpty()) {
            val existingAudio = st.project.tracks.firstOrNull { it.isAudio && !it.isLocked }
            if (existingAudio != null) {
                commitProjectMutation(pruneEmpty = false) { proj ->
                    proj.copy(tracks = proj.tracks.map { t ->
                        if (t.id == existingAudio.id) t.copy(isArmedForRecord = true) else t
                    })
                }
                armedTracks = listOf(existingAudio.copy(isArmedForRecord = true))
            } else {
                addTrackOfCategory(TrackCategory.AUDIO)
                val added = _uiState.value.project.tracks.firstOrNull { it.isAudio && !it.isLocked } ?: return
                commitProjectMutation(pruneEmpty = false) { proj ->
                    proj.copy(tracks = proj.tracks.map { t ->
                        if (t.id == added.id) t.copy(isArmedForRecord = true) else t
                    })
                }
                armedTracks = listOf(added.copy(isArmedForRecord = true))
            }
        }

        val punchInMs = st.playheadMs.coerceAtLeast(0L)
        val primaryDeviceId = armedTracks.first().inputDeviceId
        val recordingsDir = java.io.File(appContext.filesDir, "recordings").apply { mkdirs() }
        val fileName = "rec_${System.currentTimeMillis()}.wav"
        val destFile = java.io.File(recordingsDir, fileName)

        // Pause audio preview engine during start only if needed, then play timeline in sync for overdubbing
        val result = audioRecorder.start(
            context = appContext,
            destFile = destFile,
            preferredDeviceId = primaryDeviceId,
            onProgress = { elapsedMs, level ->
                _uiState.update { cur ->
                    if (!cur.isRecordingAudio) cur
                    else cur.copy(
                        recordingElapsedMs = elapsedMs,
                        recordingLevel = level
                    )
                }
            },
            onError = { msg ->
                viewModelScope.launch {
                    _uiState.update { it.copy(statusToast = msg) }
                }
            }
        )

        result.onSuccess { inputLabel ->
            _uiState.update {
                it.copy(
                    isRecordingAudio = true,
                    recordingStartPlayheadMs = punchInMs,
                    recordingElapsedMs = 0L,
                    recordingLevel = 0f,
                    recordingInputLabel = inputLabel,
                    statusToast = "Recording from $inputLabel onto ${armedTracks.joinToString(", ") { tr -> tr.label }}"
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isRecordingAudio = false,
                    statusToast = err.message ?: "Failed to start microphone recording"
                )
            }
        }
    }

    fun stopAudioRecording() {
        val st = _uiState.value
        if (!st.isRecordingAudio && !audioRecorder.isRecording) return
        val punchInMs = st.recordingStartPlayheadMs
        val armedTracks = st.project.tracks.filter { it.isAudio && it.isArmedForRecord && !it.isLocked }
        val recResult = audioRecorder.stop()
        _uiState.update {
            it.copy(
                isRecordingAudio = false,
                recordingElapsedMs = 0L,
                recordingLevel = 0f
            )
        }
        if (recResult == null || recResult.durationMs < 80L) {
            recResult?.file?.delete()
            _uiState.update { it.copy(statusToast = "Recording too short — discarded") }
            return
        }
        val uriString = Uri.fromFile(recResult.file).toString()
        val takeNumber = (st.project.assets.count { it.name.startsWith("Recording ") } + 1)
        val displayName = "Recording $takeNumber (${recResult.inputLabel})"
        val assetId = UUID.randomUUID().toString()
        val newAsset = MediaAsset(
            id = assetId,
            name = displayName,
            uriString = uriString,
            type = MediaType.AUDIO,
            durationMs = recResult.durationMs,
            waveformPeaks = recResult.waveformPeaks
        )
        val targetTracks = if (armedTracks.isNotEmpty()) armedTracks else listOfNotNull(
            st.project.tracks.firstOrNull { it.isAudio && !it.isLocked }
        )
        val createdClipIds = mutableListOf<String>()
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            var nextTracks = proj.tracks
            val nextClips = proj.clips.toMutableList()
            for (tr in targetTracks) {
                val clipId = UUID.randomUUID().toString()
                createdClipIds.add(clipId)
                val rawClip = TimelineClip(
                    id = clipId,
                    assetId = assetId,
                    name = displayName,
                    uriString = uriString,
                    type = MediaType.AUDIO,
                    trackId = tr.id,
                    startTimeMs = punchInMs,
                    durationMs = recResult.durationMs,
                    sourceDurationMs = recResult.durationMs,
                    waveformPeaks = recResult.waveformPeaks
                )
                val overlaps = nextClips.any {
                    it.trackId == tr.id &&
                        rawClip.startTimeMs < it.endTimeMs &&
                        rawClip.endTimeMs > it.startTimeMs
                }
                if (!overlaps) {
                    nextClips.add(rawClip)
                } else {
                    val (t2, c2, _) = TimelineEngine.placeAtTimeWithAutoTrack(
                        tracks = nextTracks,
                        clips = nextClips,
                        candidate = rawClip,
                        explicitTrackId = tr.id
                    )
                    nextTracks = t2
                    nextClips.clear()
                    nextClips.addAll(c2)
                }
            }
            proj.copy(
                assets = proj.assets + newAsset,
                tracks = nextTracks,
                clips = nextClips
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = createdClipIds.firstOrNull()?.let { id -> setOf(id) } ?: it.selectedClipIds,
                statusToast = "Recorded ${formatDurationShort(recResult.durationMs)} to ${targetTracks.joinToString(", ") { tr -> tr.label }}"
            )
        }
        requestRenderFrame(computeScopes = false, fastMode = true)
    }

    fun renameTrack(trackId: String, newLabel: String) {
        val clean = newLabel.trim().take(24)
        if (clean.isBlank()) return
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = TimelineEngine.renameTrack(proj.tracks, trackId, clean))
        }
        _uiState.update { it.copy(statusToast = "Track renamed to $clean") }
    }

    fun moveTrackLayerUp(trackId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = TimelineEngine.moveTrackLayer(proj.tracks, trackId, moveUp = true))
        }
    }

    fun moveTrackLayerDown(trackId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = TimelineEngine.moveTrackLayer(proj.tracks, trackId, moveUp = false))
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
                TrackCategory.TEXT, TrackCategory.SHAPE, TrackCategory.OBJECT_3D, TrackCategory.CAMERA -> listOf(newTrack) + proj.tracks
                TrackCategory.VIDEO -> {
                    val firstAudio = proj.tracks.indexOfFirst { it.isAudio }
                    if (firstAudio >= 0) proj.tracks.toMutableList().apply { add(firstAudio, newTrack) }
                    else proj.tracks + newTrack
                }
            }
            proj.copy(tracks = TimelineEngine.normalizeTrackOrder(updated))
        }
        _uiState.update {
            it.copy(
                showTrackTypeChooser = false,
                statusToast = "Added ${category.displayName} track $addedLabel"
            )
        }
    }

    fun updateColorGrade(clipId: String, grade: ColorGrade, recordUndo: Boolean = false) {
        commitProjectMutation(
            recordUndo = recordUndo,
            fastMode = !recordUndo,
            pruneEmpty = false,
            syncPlayers = false,
            coalesceKey = if (!recordUndo) "grade:$clipId" else null
        ) { proj ->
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
            val saved = MediaPipeline.saveProject(appContext, _uiState.value.project)
            val all = MediaPipeline.loadAllProjects(appContext)
            _uiState.update {
                it.copy(
                    savedProjects = all,
                    hasUnsavedChanges = false,
                    statusToast = "Saved ${saved.name}"
                )
            }
        }
    }

    fun createNewProject(
        name: String,
        aspectPreset: SocialAspectPreset = SocialAspectPreset.LANDSCAPE_16_9,
        fps: Int = 30,
        customWidth: Int? = null,
        customHeight: Int? = null
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { "Cweaver ${aspectPreset.ratioLabel}" }
            val resolvedWidth = customWidth?.coerceAtLeast(320) ?: aspectPreset.width
            val resolvedHeight = customHeight?.coerceAtLeast(320) ?: aspectPreset.height
            val fresh = GradenProject(
                name = cleanName,
                fps = fps,
                width = resolvedWidth,
                height = resolvedHeight,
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
                    exportSettings = it.exportSettings.copy(fps = fps, customWidth = resolvedWidth, customHeight = resolvedHeight),
                    hasUnsavedChanges = false,
                    canUndo = false,
                    canRedo = false
                )
            }
            val stColor = _uiState.value.isColorWorkspaceActive && _uiState.value.scopeMode != ScopeMode.TIMELINE
            requestRenderFrame(computeScopes = stColor, fastMode = false)
        }
    }

    fun openProject(projectId: String) {
        val rawTarget = _uiState.value.savedProjects.firstOrNull { it.id == projectId } ?: return
        val rawNormalized = rawTarget.copy(tracks = TimelineEngine.normalizeTrackOrder(rawTarget.tracks))
        val normalized = if (rawNormalized.has3DElements && rawNormalized.viewportMode != ViewportMode.MODE_3D) {
            rawNormalized.copy(viewportMode = ViewportMode.MODE_3D)
        } else rawNormalized
        val target = if (_uiState.value.appSettings.separateAudioOnInsert) {
            splitEmbeddedAudioForProject(normalized).first
        } else normalized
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
                hasUnsavedChanges = target != normalized,
                canUndo = false,
                canRedo = false,
                isLoadingProjectMedia = true,
                loadingStatusMessage = "Loading ${target.name}..."
            )
        }
        viewModelScope.launch {
            try {
                val healedTarget = withContext(Dispatchers.IO) {
                    val healed = MediaPipeline.healProjectMediaDimensions(appContext, target)
                    if (healed != target) MediaPipeline.saveProject(appContext, healed)
                    healed
                }
                if (healedTarget != target) {
                    _uiState.update { st ->
                        if (st.project.id == healedTarget.id) st.copy(project = healedTarget) else st
                    }
                }
                prepareProjectMediaAndPreview(healedTarget)
                refreshMissingThumbnails()
                ensureProxyVideosForProject()
            } finally {
                _uiState.update { it.copy(isLoadingProjectMedia = false, loadingStatusMessage = null) }
            }
        }
    }

    fun importProjectUri(uri: Uri, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val isZip = withContext(Dispatchers.IO) { ProjectArchiveManager.isZipArchiveUri(appContext, uri) }
            _uiState.update {
                it.copy(
                    isLoadingProjectMedia = true,
                    loadingStatusMessage = if (isZip) "Extracting CW Archive (.cwarchive)..." else "Importing project package..."
                )
            }
            try {
                val rawImported = try {
                    if (isZip) {
                        ProjectArchiveManager.importArchive(appContext, uri)
                    } else {
                        MediaPipeline.importProjectFromUri(appContext, uri)
                    }
                } catch (se: SecurityException) {
                    _uiState.update { it.copy(statusToast = "Blocked unsafe archive: ${se.message ?: "invalid paths"}") }
                    onResult(false)
                    return@launch
                }
                if (rawImported == null) {
                    _uiState.update {
                        it.copy(
                            statusToast = if (isZip) "Could not import archive (.cwarchive / .zip)"
                            else "Could not import project file (.cweaver)"
                        )
                    }
                    onResult(false)
                    return@launch
                }
                val imported = withContext(Dispatchers.IO) {
                    val normalized = rawImported.copy(tracks = TimelineEngine.normalizeTrackOrder(rawImported.tracks))
                    val healed = MediaPipeline.healProjectMediaDimensions(appContext, normalized)
                    if (healed != normalized) MediaPipeline.saveProject(appContext, healed)
                    healed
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
                        loadingStatusMessage = "Preparing waveforms & audio cache...",
                        statusToast = if (isZip) "Imported archive ${imported.name}" else "Imported ${imported.name}"
                    )
                }
                prepareProjectMediaAndPreview(imported)
                refreshMissingThumbnails()
                ensureProxyVideosForProject()
                onResult(true)
            } finally {
                _uiState.update { it.copy(isLoadingProjectMedia = false, loadingStatusMessage = null) }
            }
        }
    }

    fun exportProjectArchive() {
        val currentProject = _uiState.value.project
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingProjectMedia = true,
                    loadingStatusMessage = "Packaging project & media into .cwarchive…"
                )
            }
            try {
                val (_, displayPath, counts) = ProjectArchiveManager.exportArchive(
                    context = appContext,
                    project = currentProject,
                    appSettings = _uiState.value.appSettings
                )
                val (bundled, skipped) = counts
                val detail = if (skipped > 0) "$bundled files bundled, $skipped missing" else "$bundled files bundled"
                _uiState.update {
                    it.copy(
                        statusToast = "Saved CW Archive ($detail): $displayPath"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        statusToast = "CW Archive export failed: ${e.message ?: "unknown error"}"
                    )
                }
            } finally {
                _uiState.update { it.copy(isLoadingProjectMedia = false, loadingStatusMessage = null) }
            }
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
        viewModelScope.launch {
            val remaining = withContext(Dispatchers.IO) {
                MediaPipeline.deleteProject(appContext, projectId)
                MediaPipeline.loadAllProjects(appContext)
            }
            val deletingCurrent = _uiState.value.project.id == projectId
            if (deletingCurrent) {
                pause()
                undoStack.clear()
                redoStack.clear()
                val nextActive = remaining.firstOrNull() ?: GradenProject(
                    name = "Untitled",
                    tracks = listOf(TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false))
                )
                _uiState.update {
                    it.copy(
                        project = nextActive,
                        savedProjects = remaining,
                        playheadMs = 0L,
                        selectedClipIds = emptySet(),
                        activeInspectorTab = ActiveInspectorTab.NONE,
                        selectedEffectId = null,
                        hasUnsavedChanges = false,
                        canUndo = false,
                        canRedo = false,
                        showProjectsSheet = if (remaining.isEmpty()) false else it.showProjectsSheet,
                        statusToast = if (remaining.isEmpty()) "All projects deleted" else "Deleted project"
                    )
                }
                requestRenderFrame(computeScopes = false, fastMode = false)
            } else {
                _uiState.update {
                    it.copy(
                        savedProjects = remaining,
                        statusToast = "Deleted project"
                    )
                }
            }
        }
    }


    fun updateExportFormat(format: ExportFormat) {
        _uiState.update { state ->
            val current = state.exportSettings
            val nextFps = if (format == ExportFormat.GIF) {
                current.fps.coerceIn(8, 15)
            } else if (current.format == ExportFormat.GIF) {
                state.appSettings.defaultExportFps.coerceIn(24, 60)
            } else current.fps
            state.copy(
                exportSettings = current.copy(
                    format = format,
                    fps = nextFps
                )
            )
        }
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

    fun updateExportMasterTarget(target: MasterPlatformTarget) {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(masterPlatformTarget = target)) }
    }

    fun toggleExportNormalizeAudio() {
        _uiState.update { it.copy(exportSettings = it.exportSettings.copy(normalizeAudio = !it.exportSettings.normalizeAudio)) }
    }

    // --- Parametric Shapes ---

    fun addShapeClip(shapeType: ShapeType) {
        var createdId: String? = null
        commitProjectMutation { proj ->
            val spec = ClipShapeSpec(type = shapeType)
            val rawClip = TimelineClip(
                assetId = "shape-${shapeType.name}",
                name = shapeType.displayName,
                uriString = "",
                type = MediaType.SHAPE,
                trackId = "S1",
                startTimeMs = _uiState.value.playheadMs,
                durationMs = 3500L,
                sourceDurationMs = 3500L,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                shapeSpec = spec
            )
            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                tracks = proj.tracks,
                clips = proj.clips,
                candidate = rawClip
            )
            createdId = placed.id
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOfNotNull(createdId),
                activeInspectorTab = ActiveInspectorTab.SHAPE,
                statusToast = "Added ${shapeType.displayName}"
            )
        }
    }

    fun updateClipShape(clipId: String, spec: ClipShapeSpec) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false, coalesceKey = "shape:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    val nextSpec = if (spec.keyframes.isNotEmpty() || autoKf) {
                        ShapeAndMaskEngine.upsertShapeKeyframe(spec, localMs)
                    } else spec
                    c.copy(shapeSpec = nextSpec, name = nextSpec.type.displayName)
                }
            })
        }
    }

    fun toggleShapeKeyframeAtPlayhead(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId || c.shapeSpec == null) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(shapeSpec = ShapeAndMaskEngine.toggleShapeKeyframeAt(c.shapeSpec, localMs))
                }
            })
        }
    }

    fun jumpToPrevShapeKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val kfs = clip.shapeSpec?.keyframes ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = kfs.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextShapeKeyframe(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val kfs = clip.shapeSpec?.keyframes ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = kfs.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    // --- Chroma Key & Preview Eyedropper ---

    fun updateChromaKeyColor(clipId: String, colorHex: Long) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(chromaKeyColorHex = colorHex) else c
            })
        }
    }

    fun toggleChromaColorPicker() {
        val hasSelected = _uiState.value.selectedClip != null
        _uiState.update { state ->
            val next = hasSelected && !state.isPickingChromaColor
            state.copy(
                isPickingChromaColor = next,
                statusToast = if (next) "Tap or drag on preview to pick chroma key color" else null
            )
        }
    }

    fun pickChromaColorFromPreview(argbHex: Long) {
        val clipId = _uiState.value.selectedClipId
        if (clipId != null) {
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id == clipId) c.copy(chromaKeyColorHex = argbHex) else c
                })
            }
        }
        val rgbHexStr = String.format("#%06X", (argbHex.toInt() and 0xFFFFFF))
        _uiState.update {
            it.copy(
                isPickingChromaColor = false,
                statusToast = "Chroma Key color set to $rgbHexStr"
            )
        }
    }

    // --- Multi-Layer Masking Engine ---

    fun selectMask(maskId: String?) {
        _uiState.update { it.copy(selectedMaskId = maskId) }
    }

    fun addMaskToClip(clipId: String, type: MaskType) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = ClipMask(
            type = type,
            rangeStartMs = 0L,
            rangeEndMs = clip.durationMs.coerceAtLeast(400L)
        )
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(masks = c.masks + mask) else c
            })
        }
        _uiState.update { it.copy(selectedMaskId = mask.id, activeInspectorTab = ActiveInspectorTab.MASKS) }
    }

    fun updateClipMask(clipId: String, mask: ClipMask) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val autoKf = st.autoKeyframeEnabled
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false, coalesceKey = "mask:$clipId:${mask.id}") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    val nextMask = if (mask.keyframes.isNotEmpty() || autoKf) {
                        ShapeAndMaskEngine.upsertMaskKeyframe(mask, localMs)
                    } else mask
                    c.copy(masks = c.masks.map { m -> if (m.id == mask.id) nextMask else m })
                }
            })
        }
    }

    fun removeClipMask(clipId: String, maskId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(masks = c.masks.filterNot { it.id == maskId }) else c
            })
        }
        _uiState.update { state ->
            state.copy(selectedMaskId = if (state.selectedMaskId == maskId) null else state.selectedMaskId)
        }
    }

    /**
     * Promotes a clip's mask into a linked foreground Mask Layer track positioned above
     * the clip's source track (topmost visual track by default so existing text/graphics
     * immediately appear behind the subject).
     *
     * Audio is muted on the duplicated mask-layer clip so sound never doubles.
     */
    fun createMaskLayerFromClip(clipId: String, maskId: String? = null) {
        val projSnapshot = _uiState.value.project
        val sourceClip = projSnapshot.clips.firstOrNull { it.id == clipId } ?: return
        val sourceTrack = projSnapshot.tracks.firstOrNull { it.id == sourceClip.trackId } ?: return
        if (sourceTrack.isAudio || sourceClip.masks.isEmpty()) return

        val targetMask = if (maskId != null) {
            sourceClip.masks.firstOrNull { it.id == maskId }
        } else {
            sourceClip.masks.firstOrNull { it.enabled }
        } ?: sourceClip.masks.firstOrNull() ?: return

        val matteTrackId = UUID.randomUUID().toString()
        val matteClipId = UUID.randomUUID().toString()
        val shortName = sourceClip.name.take(14).ifBlank { "Subject" }
        val matteTrack = TimelineTrack(
            id = matteTrackId,
            label = "Mask · $shortName",
            category = TrackCategory.VIDEO,
            isAudio = false,
            isMuted = true,
            volume = 0f,
            keepWhileEmpty = true,
            isMaskLayerTrack = true,
            linkedMatteTrackId = sourceTrack.id
        )
        val cutoutMask = targetMask.copy(
            id = UUID.randomUUID().toString(),
            enabled = true,
            scope = MaskScope.ALPHA_CUTOUT
        )
        val matteClip = sourceClip.copy(
            id = matteClipId,
            trackId = matteTrackId,
            name = "$shortName (Mask)",
            masks = listOf(cutoutMask),
            volume = 0f,
            muted = true
        )

        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val updatedTracks = proj.tracks.map { t ->
                if (t.id == sourceTrack.id) t.copy(linkedMatteTrackId = matteTrackId) else t
            }
            // Insert mask layer at index 0 (topmost visual track) so any track between
            // sourceTrack and matteTrack composites cleanly behind the masked subject.
            val nextTracks = listOf(matteTrack) + updatedTracks
            val nextClips = proj.clips.map { c ->
                if (c.id == sourceClip.id) {
                    // Remove the promoted mask from the base clip so background stays unmasked.
                    c.copy(masks = c.masks.filterNot { it.id == targetMask.id })
                } else {
                    c
                }
            } + matteClip
            proj.copy(tracks = nextTracks, clips = nextClips)
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOf(matteClipId),
                selectedMaskId = cutoutMask.id,
                activeInspectorTab = ActiveInspectorTab.MASKS,
                statusToast = "Mask layer created. Drop text or clips between tracks for behind-subject compositing."
            )
        }
    }

    /** Links or unlinks a visual track to a foreground Mask Layer track. */
    fun linkTrackToMatte(trackId: String, matteTrackId: String?) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val nextTracks = proj.tracks.map { t ->
                when (t.id) {
                    trackId -> t.copy(linkedMatteTrackId = matteTrackId)
                    matteTrackId -> if (matteTrackId != null) t.copy(isMaskLayerTrack = true, linkedMatteTrackId = trackId) else t
                    else -> t
                }
            }
            proj.copy(tracks = nextTracks)
        }
    }

    fun toggleMaskKeyframeAtPlayhead(clipId: String, maskId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val localMs = (playhead - c.startTimeMs).coerceIn(0L, c.durationMs)
                    c.copy(masks = c.masks.map { m ->
                        if (m.id == maskId) ShapeAndMaskEngine.toggleMaskKeyframeAt(m, localMs) else m
                    })
                }
            })
        }
    }

    fun jumpToPrevMaskKeyframe(clipId: String, maskId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = clip.masks.firstOrNull { it.id == maskId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val prev = mask.keyframes.sortedBy { it.timeOffsetMs }.lastOrNull { it.timeOffsetMs < localMs - 85L }
        if (prev != null) seekTo(clip.startTimeMs + prev.timeOffsetMs, fastMode = false)
    }

    fun jumpToNextMaskKeyframe(clipId: String, maskId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = clip.masks.firstOrNull { it.id == maskId } ?: return
        val localMs = _uiState.value.playheadMs - clip.startTimeMs
        val next = mask.keyframes.sortedBy { it.timeOffsetMs }.firstOrNull { it.timeOffsetMs > localMs + 85L }
        if (next != null) seekTo(clip.startTimeMs + next.timeOffsetMs, fastMode = false)
    }

    fun runMotionTrackMask(clipId: String, maskId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val mask = clip.masks.firstOrNull { it.id == maskId } ?: return
        _uiState.update { it.copy(isProcessingAiTask = true, statusToast = "Tracking region across frames...") }
        viewModelScope.launch {
            val kfs = withContext(Dispatchers.Default) {
                ShapeAndMaskEngine.trackMotionRegionAcrossClip(
                    context = appContext,
                    clip = clip,
                    seedCenterX = mask.centerX,
                    seedCenterY = mask.centerY,
                    regionW = mask.width,
                    regionH = mask.height
                )
            }
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { c ->
                    if (c.id != clipId) c
                    else c.copy(masks = c.masks.map { m ->
                        if (m.id == maskId) m.copy(keyframes = kfs) else m
                    })
                })
            }
            _uiState.update {
                it.copy(isProcessingAiTask = false, statusToast = "Tracked ${kfs.size} motion keyframes")
            }
        }
    }

    // --- YouTube Captions, Custom Fonts & ONNX Speech Engine ---

    fun updateClipTextStyle(
        clipId: String,
        preset: CaptionStylePreset? = null,
        textScale: Float? = null,
        align: TextAlignMode? = null,
        isBold: Boolean? = null,
        isItalic: Boolean? = null,
        textColorHex: Long? = null,
        bgColorHex: Long? = null,
        highlightColorHex: Long? = null,
        outlineColorHex: Long? = null,
        fontName: String? = null,
        fontFilePath: String? = null
    ) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false, coalesceKey = "text_style:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id != clipId) c
                else {
                    val wordTimings = c.wordTimings.ifEmpty {
                        SrtParserAndFontEngine.computeWordTimings(c.textContent.ifBlank { c.name }, c.durationMs)
                    }
                    c.copy(
                        textStylePreset = preset ?: c.textStylePreset,
                        textScale = textScale?.coerceIn(0.45f, 3.0f) ?: c.textScale,
                        textAlign = align ?: c.textAlign,
                        textIsBold = isBold ?: c.textIsBold,
                        textIsItalic = isItalic ?: c.textIsItalic,
                        textColorHex = textColorHex ?: c.textColorHex,
                        textBgColorHex = bgColorHex ?: c.textBgColorHex,
                        textOutlineColorHex = outlineColorHex ?: c.textOutlineColorHex,
                        textHighlightColorHex = highlightColorHex ?: c.textHighlightColorHex,
                        fontName = fontName ?: c.fontName,
                        fontFilePath = fontFilePath ?: c.fontFilePath,
                        wordTimings = wordTimings
                    )
                }
            })
        }
    }

    /** Copies all caption/text styling, transform, keyframes, effects, grade, masks, and transitions from [sourceClipId] to every other caption/text clip on the same track. */
    fun syncCaptionStyleToTrack(sourceClipId: String) {
        var updatedCount = 0
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val src = proj.clips.firstOrNull { it.id == sourceClipId } ?: return@commitProjectMutation proj
            val srcDur = src.durationMs.coerceAtLeast(150L)
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == src.id || c.trackId != src.trackId || (c.type != MediaType.CAPTION && c.type != MediaType.TEXT)) {
                    c
                } else {
                    updatedCount++
                    val dstDur = c.durationMs.coerceAtLeast(150L)
                    val ratio = dstDur.toDouble() / srcDur.toDouble()
                    val remappedKeyframes = src.keyframes.map { kf ->
                        kf.copy(timeOffsetMs = (kf.timeOffsetMs * ratio).toLong().coerceIn(0L, dstDur))
                    }
                    val remappedEffects = src.effects.map { fx ->
                        remapEffectToDuration(fx, src.durationMs, c.durationMs)
                    }
                    val remappedMasks = src.masks.map { m ->
                        remapMaskToDuration(m, src.durationMs, c.durationMs)
                    }
                    c.copy(
                        textStylePreset = src.textStylePreset,
                        textScale = src.textScale,
                        textAlign = src.textAlign,
                        textIsBold = src.textIsBold,
                        textIsItalic = src.textIsItalic,
                        textColorHex = src.textColorHex,
                        textBgColorHex = src.textBgColorHex,
                        textOutlineColorHex = src.textOutlineColorHex,
                        textHighlightColorHex = src.textHighlightColorHex,
                        fontName = src.fontName,
                        fontFilePath = src.fontFilePath,
                        transform = src.transform,
                        keyframes = remappedKeyframes,
                        effects = remappedEffects,
                        colorGrade = src.colorGrade,
                        chromaKeyColorHex = src.chromaKeyColorHex,
                        masks = remappedMasks,
                        transitionIn = src.transitionIn,
                        transitionOut = src.transitionOut
                    )
                }
            })
        }
        _uiState.update {
            it.copy(
                statusToast = if (updatedCount > 0) "Synced style, transform & effects to $updatedCount other caption${if (updatedCount == 1) "" else "s"}"
                else "No other captions on this track to sync"
            )
        }
    }

    fun openBatchCaptionEditor() {
        _uiState.update { it.copy(showBatchCaptionEditor = true) }
    }

    fun dismissBatchCaptionEditor() {
        _uiState.update { it.copy(showBatchCaptionEditor = false) }
    }

    /** Batch-updates multiple caption clip texts at once (CapCut / VN style editor). */
    fun updateCaptionsBatch(editedTexts: Map<String, String>) {
        if (editedTexts.isEmpty()) return
        var changedCount = 0
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                val rawNew = editedTexts[c.id] ?: return@map c
                val clean = rawNew.trim()
                if (clean.isEmpty() || clean == c.textContent) c
                else {
                    changedCount++
                    c.copy(
                        textContent = clean,
                        name = clean.take(28),
                        wordTimings = SrtParserAndFontEngine.computeWordTimings(clean, c.durationMs)
                    )
                }
            })
        }
        _uiState.update {
            it.copy(
                showBatchCaptionEditor = false,
                statusToast = if (changedCount > 0) "Updated $changedCount caption${if (changedCount == 1) "" else "s"}"
                else "Captions unchanged"
            )
        }
    }

    fun splitCaptionClipInHalf(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (clip.durationMs < 400L) return
        val words = clip.textContent.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val midTime = clip.startTimeMs + clip.durationMs / 2L
        val leftText = if (words.size >= 2) words.take(words.size / 2).joinToString(" ") else clip.textContent
        val rightText = if (words.size >= 2) words.drop(words.size / 2).joinToString(" ") else clip.textContent
        val leftDur = (midTime - clip.startTimeMs).coerceAtLeast(200L)
        val rightDur = (clip.endTimeMs - midTime).coerceAtLeast(200L)
        val leftClip = clip.copy(
            durationMs = leftDur,
            sourceDurationMs = leftDur,
            textContent = leftText,
            name = leftText.take(28),
            wordTimings = SrtParserAndFontEngine.computeWordTimings(leftText, leftDur)
        )
        val rightClip = clip.copy(
            id = UUID.randomUUID().toString(),
            startTimeMs = midTime,
            durationMs = rightDur,
            sourceDurationMs = rightDur,
            textContent = rightText,
            name = rightText.take(28),
            wordTimings = SrtParserAndFontEngine.computeWordTimings(rightText, rightDur)
        )
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.filterNot { it.id == clipId } + leftClip + rightClip)
        }
    }

    fun addCaptionLineOnTrack(trackId: String, afterClipId: String? = null) {
        var newId: String? = null
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val ref = afterClipId?.let { id -> proj.clips.firstOrNull { it.id == id } }
            val startAt = ref?.endTimeMs ?: _uiState.value.playheadMs
            val dur = 2000L
            val template = ref ?: proj.clips.firstOrNull { it.trackId == trackId && it.type == MediaType.CAPTION }
            val nextClip = TimelineClip(
                assetId = "cap_${UUID.randomUUID().toString().take(8)}",
                name = "New caption",
                uriString = "",
                type = MediaType.CAPTION,
                trackId = trackId,
                startTimeMs = startAt,
                durationMs = dur,
                sourceDurationMs = dur,
                textContent = "New caption",
                textStylePreset = template?.textStylePreset ?: CaptionStylePreset.HORMOZI_BOLD,
                textScale = template?.textScale ?: 1.0f,
                textAlign = template?.textAlign ?: TextAlignMode.CENTER,
                textIsBold = template?.textIsBold ?: true,
                textIsItalic = template?.textIsItalic ?: false,
                textColorHex = template?.textColorHex ?: 0xFFFFFFFFL,
                textBgColorHex = template?.textBgColorHex ?: 0xB40C0C10L,
                textOutlineColorHex = template?.textOutlineColorHex ?: 0xFF000000L,
                textHighlightColorHex = template?.textHighlightColorHex ?: 0xFFFFD600L,
                fontName = template?.fontName ?: "System Bold",
                fontFilePath = template?.fontFilePath,
                wordTimings = SrtParserAndFontEngine.computeWordTimings("New caption", dur)
            )
            newId = nextClip.id
            proj.copy(clips = proj.clips + nextClip)
        }
        newId?.let { id ->
            _uiState.update { it.copy(selectedClipIds = setOf(id)) }
        }
    }

    fun deleteCaptionClip(clipId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.filterNot { it.id == clipId })
        }
        _uiState.update { st ->
            st.copy(selectedClipIds = st.selectedClipIds - clipId)
        }
    }

    fun uploadCustomFontFolderUri(treeUri: Uri) {
        viewModelScope.launch {
            val label = MediaPipeline.resolveTreeDisplayName(appContext, treeUri)
            _uiState.update { it.copy(statusToast = "Scanning $label for .ttf/.otf fonts...") }
            val scanned = withContext(Dispatchers.IO) {
                SrtParserAndFontEngine.scanFontFolderTreeUri(appContext, treeUri)
            }
            val nextSettings = _uiState.value.appSettings.copy(
                customFontsTreeUri = treeUri.toString(),
                customFontsPathLabel = label,
                uploadedFonts = scanned
            )
            MediaPipeline.saveSettings(appContext, nextSettings)
            _uiState.update {
                it.copy(
                    appSettings = nextSettings,
                    statusToast = if (scanned.isEmpty()) "No .ttf/.otf fonts found in $label" else "Imported ${scanned.size} fonts from $label"
                )
            }
        }
    }

    fun uploadCustomFontUri(uri: Uri) {
        viewModelScope.launch {
            val entry = withContext(Dispatchers.IO) {
                SrtParserAndFontEngine.importCustomFontUri(appContext, uri)
            }
            if (entry == null) {
                _uiState.update { it.copy(statusToast = "Could not load .ttf/.otf font file") }
                return@launch
            }
            val nextFonts = (_uiState.value.appSettings.uploadedFonts.filterNot { it.filePath == entry.filePath } + entry)
            val nextSettings = _uiState.value.appSettings.copy(uploadedFonts = nextFonts)
            MediaPipeline.saveSettings(appContext, nextSettings)
            _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Installed font: ${entry.name}") }

            val selId = _uiState.value.selectedClipId
            if (selId != null) {
                updateClipTextStyle(selId, fontName = entry.name, fontFilePath = entry.filePath)
            }
        }
    }

    fun importSrtFileUri(uri: Uri) {
        viewModelScope.launch {
            val rawText = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (rawText.isNullOrBlank()) {
                _uiState.update { it.copy(statusToast = "Could not read .srt file") }
                return@launch
            }
            var count = 0
            var firstClipId: String? = null
            commitProjectMutation { proj ->
                val (_, baseTrack) = ensureTrackForCategory(proj.tracks, TrackCategory.TEXT, preferTop = true)
                val parsed = SrtParserAndFontEngine.parseSrtContent(rawText, baseTrack.id)
                count = parsed.size
                var nextTracks = proj.tracks
                var nextClips = proj.clips
                for (c in parsed) {
                    val (t2, c2, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                        tracks = nextTracks,
                        clips = nextClips,
                        candidate = c
                    )
                    nextTracks = t2
                    nextClips = c2
                    if (firstClipId == null) firstClipId = placed.id
                }
                proj.copy(tracks = nextTracks, clips = nextClips)
            }
            _uiState.update { state ->
                state.copy(
                    selectedClipIds = if (firstClipId != null) setOf(firstClipId!!) else state.selectedClipIds,
                    activeInspectorTab = if (firstClipId != null) ActiveInspectorTab.TEXT_STYLE else state.activeInspectorTab,
                    statusToast = "Imported $count SRT captions"
                )
            }
        }
    }

    fun runAutoCaptionsOnTimeline(
        selectedClipIds: Set<String>? = null,
        modelId: String? = null,
        wordsPerClip: Int? = null,
        engineMode: TranscriptionEngineMode? = null,
        apiProfileId: String? = null
    ) {
        val state = _uiState.value
        val project = state.project
        val chosenMode = engineMode ?: state.appSettings.transcriptionEngineMode
        val chosenModelId = modelId ?: state.appSettings.selectedTranscriptionModelId
        val chosenWordsPerClip = (wordsPerClip ?: state.appSettings.captionWordsPerClip).coerceIn(1, 12)
        if (engineMode != null && engineMode != state.appSettings.transcriptionEngineMode) {
            setTranscriptionEngineMode(engineMode)
        }
        if (chosenMode == TranscriptionEngineMode.ON_DEVICE && modelId != null && modelId != state.appSettings.selectedTranscriptionModelId) {
            selectTranscriptionModel(modelId)
        }
        if (chosenMode == TranscriptionEngineMode.BYOK_API && apiProfileId != null && apiProfileId != state.appSettings.activeTranscriptionProfileId) {
            setActiveTranscriptionProfile(apiProfileId)
        }
        if (wordsPerClip != null && chosenWordsPerClip != state.appSettings.captionWordsPerClip) {
            updateCaptionWordsPerClip(chosenWordsPerClip)
        }
        val allCandidates = project.clips.filter {
            (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) && it.uriString.isNotBlank()
        }
        val audioClips = if (!selectedClipIds.isNullOrEmpty()) {
            allCandidates.filter { it.id in selectedClipIds }
        } else {
            allCandidates
        }
        if (audioClips.isEmpty()) {
            _uiState.update { it.copy(statusToast = "Select at least one video or audio clip to transcribe") }
            return
        }
        _uiState.update {
            it.copy(
                showTranscribeDialog = false,
                isProcessingAiTask = true,
                aiTaskProgress = 0,
                aiTaskMessage = if (chosenMode == TranscriptionEngineMode.BYOK_API) {
                    "Preparing BYOK API speech transcription..."
                } else {
                    "Preparing on-device speech transcription..."
                }
            )
        }
        viewModelScope.launch {
            val targetTrack = project.tracks.firstOrNull { it.category == TrackCategory.TEXT }
                ?: TimelineEngine.createTrackForCategory(project.tracks, TrackCategory.TEXT)
            val result = transcribeClipsWithEngine(
                audioClips = audioClips,
                targetTrackId = targetTrack.id,
                wordsPerClip = chosenWordsPerClip,
                engineOverride = chosenMode,
                onDeviceModelIdOverride = if (chosenMode == TranscriptionEngineMode.ON_DEVICE) chosenModelId else null,
                apiProfileIdOverride = apiProfileId,
                onProgress = { pct, msg ->
                    _uiState.update { it.copy(aiTaskProgress = pct, aiTaskMessage = msg) }
                }
            )
            var firstClipId: String? = null
            if (result.captions.isNotEmpty()) {
                commitProjectMutation { proj ->
                    var nextTracks = proj.tracks
                    var nextClips = proj.clips
                    for (c in result.captions) {
                        val (t2, c2, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                            tracks = nextTracks,
                            clips = nextClips,
                            candidate = c
                        )
                        nextTracks = t2
                        nextClips = c2
                        if (firstClipId == null) firstClipId = placed.id
                    }
                    proj.copy(tracks = nextTracks, clips = nextClips)
                }
            }
            val msg = when {
                result.captions.isNotEmpty() ->
                    "Transcribed ${result.captions.size} speech caption${if (result.captions.size > 1) "s" else ""}"
                else -> result.errorMessage ?: "No audible speech transcribed from selected clips"
            }
            _uiState.update { st ->
                st.copy(
                    isProcessingAiTask = false,
                    aiTaskProgress = null,
                    aiTaskMessage = null,
                    selectedClipIds = if (firstClipId != null) setOf(firstClipId!!) else st.selectedClipIds,
                    activeInspectorTab = if (firstClipId != null) ActiveInspectorTab.TEXT_STYLE else st.activeInspectorTab,
                    statusToast = msg
                )
            }
        }
    }

    fun downloadTranscriptionModel(modelId: String) {
        val spec = OnnxSpeechAndMaskEngine.specForId(modelId)
        _uiState.update {
            it.copy(onnxDownloadProgress = 0, onnxDownloadMessage = "Downloading ${spec.displayName}...")
        }
        viewModelScope.launch {
            val res = OnnxSpeechAndMaskEngine.downloadTranscriptionModel(appContext, modelId) { pct, msg ->
                _uiState.update { it.copy(onnxDownloadProgress = pct, onnxDownloadMessage = msg) }
            }
            res.onSuccess { status ->
                val nextSettings = _uiState.value.appSettings.copy(selectedTranscriptionModelId = modelId)
                MediaPipeline.saveSettings(appContext, nextSettings)
                _uiState.update {
                    it.copy(
                        appSettings = nextSettings,
                        onnxStatus = status,
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "${spec.displayName} ready & active"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "Download failed: ${err.localizedMessage ?: "Network error"}"
                    )
                }
            }
        }
    }

    fun deleteTranscriptionModel(modelId: String) {
        val curActive = _uiState.value.appSettings.selectedTranscriptionModelId
        val status = OnnxSpeechAndMaskEngine.deleteTranscriptionModel(appContext, modelId, curActive)
        val nextSettings = _uiState.value.appSettings.copy(
            selectedTranscriptionModelId = status.activeTranscriptionModelId
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                onnxStatus = status,
                statusToast = "Removed ${OnnxSpeechAndMaskEngine.specForId(modelId).displayName}"
            )
        }
    }

    fun downloadOnnxBundle(bundle: OnnxModelBundle) {
        if (bundle == OnnxModelBundle.WHISPER_TINY_INT8) {
            downloadTranscriptionModel("whisper_tiny_en")
            return
        }
        _uiState.update { it.copy(onnxDownloadProgress = 0, onnxDownloadMessage = "Starting download...") }
        viewModelScope.launch {
            val res = OnnxSpeechAndMaskEngine.downloadModelBundle(appContext, bundle) { pct, msg ->
                _uiState.update { it.copy(onnxDownloadProgress = pct, onnxDownloadMessage = msg) }
            }
            res.onSuccess { status ->
                val fullStatus = OnnxSpeechAndMaskEngine.getStatus(
                    appContext,
                    _uiState.value.appSettings.selectedTranscriptionModelId
                )
                _uiState.update {
                    it.copy(
                        onnxStatus = fullStatus.copy(
                            magicMaskDownloaded = status.magicMaskDownloaded,
                            magicMaskSizeMb = status.magicMaskSizeMb
                        ),
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "${bundle.displayName} ready on-device"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        onnxDownloadProgress = null,
                        onnxDownloadMessage = null,
                        statusToast = "Download failed: ${err.localizedMessage ?: "Network error"}"
                    )
                }
            }
        }
    }

    fun deleteOnnxModels() {
        val status = OnnxSpeechAndMaskEngine.deleteAllModels(appContext)
        _uiState.update { it.copy(onnxStatus = status, statusToast = "Cleared downloaded ONNX models") }
    }

    // --- Fairlight Audio Mastering Mixer ---

    fun updateTrackVolume(trackId: String, volume: Float) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(volume = volume.coerceIn(0f, 2.0f)) else t
            })
        }
    }

    fun updateTrackPan(trackId: String, pan: Float) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(pan = pan.coerceIn(-1f, 1f)) else t
            })
        }
    }

    fun toggleTrackSolo(trackId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(tracks = proj.tracks.map { t ->
                if (t.id == trackId) t.copy(isSolo = !t.isSolo) else t
            })
        }
    }

    fun updateMasterVolume(volume: Float) {
        commitProjectMutation(recordUndo = false, fastMode = false, pruneEmpty = false) { proj ->
            proj.copy(masterVolume = volume.coerceIn(0f, 2.0f))
        }
    }

    fun updateMasterPlatformTarget(target: MasterPlatformTarget) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(masterPlatformTarget = target)
        }
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(masterPlatformTarget = target),
                statusToast = "Sound target: ${target.displayName} (${target.subtitle})"
            )
        }
    }

    // --- Sequential Render Queue & Dismissible Toast ---

    fun dismissRenderToast() {
        // Closing/dismissing the toast ONLY hides the popup; background jobs continue running!
        _uiState.update { it.copy(isRenderToastVisible = false) }
    }

    private fun showRenderToast(
        message: String,
        jobId: String?,
        isError: Boolean = false,
        isDone: Boolean = false
    ) {
        _uiState.update {
            it.copy(
                isRenderToastVisible = true,
                renderToastMessage = message,
                renderToastJobId = jobId,
                renderToastIsError = isError,
                renderToastIsDone = isDone,
                renderToastTick = it.renderToastTick + 1
            )
        }
    }

    fun enqueueProjectsForRender(
        projectIds: List<String>,
        settings: ExportSettings,
        startImmediately: Boolean = true
    ) {
        val state = _uiState.value
        val newItems = projectIds.mapNotNull { id ->
            val snap = if (id == state.project.id) state.project
            else state.savedProjects.firstOrNull { it.id == id }
            snap?.let { proj ->
                val effectiveSettings = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
                    settings.copy(
                        customWidth = proj.width,
                        customHeight = proj.height
                    )
                } else settings
                RenderQueueItem(
                    projectId = proj.id,
                    projectName = proj.name,
                    projectSnapshot = proj,
                    settings = effectiveSettings,
                    status = RenderJobStatus.QUEUED,
                    stageLabel = "Queued"
                )
            }
        }
        if (newItems.isEmpty()) return
        _uiState.update {
            it.copy(
                renderQueue = it.renderQueue + newItems,
                isBackgroundRendering = true
            )
        }
        val first = newItems.first()
        showRenderToast(
            message = if (newItems.size == 1) "Queued ${first.projectName} (${first.settings.format.label})"
            else "Queued ${newItems.size} projects for sequential render",
            jobId = first.id
        )
        if (startImmediately) {
            processNextRenderQueueItem()
        }
    }

    fun cancelRenderQueueJob(jobId: String) {
        if (activeRenderQueueJobId == jobId) {
            val fn = cancelExportFn
            cancelExportFn = null
            activeRenderQueueJobId = null
            fn?.invoke()
            proxyBuilder.held = false
            BackgroundRenderCoordinator.clearSession()
            BackgroundRenderService.stop(appContext)
            _uiState.update { st ->
                st.copy(
                    exportStatus = ExportStatus.Idle,
                    isBackgroundRendering = false,
                    renderQueue = st.renderQueue.map { item ->
                        if (item.id == jobId) item.copy(
                            status = RenderJobStatus.CANCELLED,
                            stageLabel = "Cancelled"
                        ) else item
                    }
                )
            }
            processNextRenderQueueItem()
        } else {
            _uiState.update { st ->
                st.copy(
                    renderQueue = st.renderQueue.map { item ->
                        if (item.id == jobId && item.status == RenderJobStatus.QUEUED) {
                            item.copy(status = RenderJobStatus.CANCELLED, stageLabel = "Cancelled")
                        } else item
                    }
                )
            }
        }
    }

    fun removeRenderQueueJob(jobId: String) {
        if (activeRenderQueueJobId == jobId) {
            cancelRenderQueueJob(jobId)
        }
        _uiState.update { st ->
            st.copy(renderQueue = st.renderQueue.filterNot { it.id == jobId })
        }
    }

    fun retryRenderQueueJob(jobId: String) {
        _uiState.update { st ->
            st.copy(
                renderQueue = st.renderQueue.map { item ->
                    if (item.id == jobId) item.copy(
                        status = RenderJobStatus.QUEUED,
                        progressPercent = 0,
                        stageLabel = "Queued",
                        errorMessage = null,
                        outputPath = null,
                        estimatedRemainingMs = null
                    ) else item
                }
            )
        }
        showRenderToast("Re-queued render job", jobId)
        processNextRenderQueueItem()
    }

    fun moveRenderQueueJob(jobId: String, direction: Int) {
        _uiState.update { st ->
            val list = st.renderQueue.toMutableList()
            val idx = list.indexOfFirst { it.id == jobId }
            val targetIdx = idx + direction
            if (idx < 0 || targetIdx !in list.indices) return@update st
            if (list[idx].status != RenderJobStatus.QUEUED || list[targetIdx].status != RenderJobStatus.QUEUED) {
                return@update st
            }
            val tmp = list[idx]
            list[idx] = list[targetIdx]
            list[targetIdx] = tmp
            st.copy(renderQueue = list)
        }
    }

    fun clearCompletedRenderJobs() {
        _uiState.update { st ->
            st.copy(
                renderQueue = st.renderQueue.filter {
                    it.status == RenderJobStatus.QUEUED || it.status == RenderJobStatus.RENDERING
                }
            )
        }
    }

    private fun processNextRenderQueueItem() {
        if (activeRenderQueueJobId != null) return
        val next = _uiState.value.renderQueue.firstOrNull { it.status == RenderJobStatus.QUEUED }
        if (next == null) {
            proxyBuilder.held = false
            BackgroundRenderCoordinator.clearSession()
            BackgroundRenderService.stop(appContext)
            _uiState.update { it.copy(isBackgroundRendering = false) }
            return
        }
        runRenderQueueJob(next, foregroundExportScreen = false)
    }

    private fun runRenderQueueJob(job: RenderQueueItem, foregroundExportScreen: Boolean) {
        cancelExportFn?.invoke()
        activeRenderQueueJobId = job.id
        proxyBuilder.held = true
        layerEngine.releaseIdleSlots()
        MediaPipeline.releaseExactFrameGrabber()

        val formatLabel = job.settings.format.label
        val pendingCount = _uiState.value.renderQueue.count { it.status == RenderJobStatus.QUEUED || it.id == job.id }
        val serviceTitle = if (pendingCount > 1) "${job.projectName} (+${pendingCount - 1} queued)" else job.projectName

        BackgroundRenderCoordinator.beginSession(
            projectName = serviceTitle,
            formatLabel = formatLabel,
            onCancel = { cancelRenderQueueJob(job.id) }
        )

        _uiState.update { st ->
            st.copy(
                isBackgroundRendering = !foregroundExportScreen || st.isBackgroundRendering,
                exportStatus = if (foregroundExportScreen || job.projectId == st.project.id) {
                    ExportStatus.Rendering(0, "Preparing export…")
                } else st.exportStatus,
                renderQueue = st.renderQueue.map { item ->
                    if (item.id == job.id) item.copy(
                        status = RenderJobStatus.RENDERING,
                        progressPercent = 0,
                        stageLabel = "Preparing export…",
                        errorMessage = null
                    ) else item
                }
            )
        }

        if (!foregroundExportScreen) {
            showRenderToast("Rendering ${job.projectName} ($formatLabel) in background", job.id)
        }
        BackgroundRenderService.start(
            context = appContext,
            projectName = serviceTitle,
            formatLabel = formatLabel,
            progressPercent = 0,
            stageLabel = "Preparing export…"
        )

        var lastNotifPct = -1
        var lastNotifTimeMs = 0L
        var lastNotifStage = ""
        cancelExportFn = ExportEngine(appContext).start(
            project = job.projectSnapshot,
            settings = job.settings,
            appSettings = _uiState.value.appSettings,
            playheadMs = _uiState.value.playheadMs,
            onStatus = { status ->
                if (activeRenderQueueJobId != job.id) return@start
                BackgroundRenderCoordinator.updateStatus(status)
                when (status) {
                    is ExportStatus.Rendering -> {
                        _uiState.update { st ->
                            st.copy(
                                exportStatus = if (foregroundExportScreen || st.isBackgroundRendering && st.project.id == job.projectId) status else st.exportStatus,
                                renderQueue = st.renderQueue.map { item ->
                                    if (item.id == job.id) item.copy(
                                        status = RenderJobStatus.RENDERING,
                                        progressPercent = status.progressPercent,
                                        stageLabel = status.stageLabel,
                                        estimatedRemainingMs = status.estimatedRemainingMs
                                    ) else item
                                }
                            )
                        }
                        val now = SystemClock.elapsedRealtime()
                        if (status.progressPercent != lastNotifPct ||
                            status.stageLabel != lastNotifStage ||
                            now - lastNotifTimeMs >= 450L
                        ) {
                            lastNotifPct = status.progressPercent
                            lastNotifStage = status.stageLabel
                            lastNotifTimeMs = now
                            BackgroundRenderService.updateProgress(
                                context = appContext,
                                projectName = serviceTitle,
                                formatLabel = formatLabel,
                                progressPercent = status.progressPercent,
                                stageLabel = status.stageLabel,
                                estimatedRemainingMs = status.estimatedRemainingMs
                            )
                        }
                    }
                    is ExportStatus.Completed -> {
                        cancelExportFn = null
                        activeRenderQueueJobId = null
                        _uiState.update { st ->
                            st.copy(
                                exportStatus = if (foregroundExportScreen || st.project.id == job.projectId) status else st.exportStatus,
                                renderQueue = st.renderQueue.map { item ->
                                    if (item.id == job.id) item.copy(
                                        status = RenderJobStatus.COMPLETED,
                                        progressPercent = 100,
                                        stageLabel = "Completed",
                                        outputPath = status.outputPath,
                                        fileSizeBytes = status.fileSizeBytes,
                                        durationMs = status.durationMs,
                                        estimatedRemainingMs = null
                                    ) else item
                                }
                            )
                        }
                        val hasMore = _uiState.value.renderQueue.any { it.status == RenderJobStatus.QUEUED }
                        if (!hasMore) {
                            BackgroundRenderService.notifyCompleted(
                                context = appContext,
                                projectName = job.projectName,
                                outputPath = status.outputPath,
                                fileSizeBytes = status.fileSizeBytes
                            )
                        }
                        showRenderToast(
                            message = "Rendered ${job.projectName}",
                            jobId = job.id,
                            isDone = true
                        )
                        processNextRenderQueueItem()
                    }
                    is ExportStatus.Failed -> {
                        cancelExportFn = null
                        activeRenderQueueJobId = null
                        _uiState.update { st ->
                            st.copy(
                                exportStatus = if (foregroundExportScreen || st.project.id == job.projectId) status else st.exportStatus,
                                renderQueue = st.renderQueue.map { item ->
                                    if (item.id == job.id) item.copy(
                                        status = RenderJobStatus.FAILED,
                                        stageLabel = "Failed",
                                        errorMessage = status.message,
                                        estimatedRemainingMs = null
                                    ) else item
                                }
                            )
                        }
                        val hasMore = _uiState.value.renderQueue.any { it.status == RenderJobStatus.QUEUED }
                        if (!hasMore) {
                            BackgroundRenderService.notifyFailed(
                                context = appContext,
                                projectName = job.projectName,
                                message = status.message
                            )
                        }
                        showRenderToast(
                            message = "Render failed: ${job.projectName}",
                            jobId = job.id,
                            isError = true
                        )
                        processNextRenderQueueItem()
                    }
                    ExportStatus.Idle -> Unit
                }
            }
        )
    }

    fun startExport(inBackground: Boolean = false) {
        val state = _uiState.value
        val job = RenderQueueItem(
            projectId = state.project.id,
            projectName = state.project.name,
            projectSnapshot = state.project,
            settings = state.exportSettings,
            status = RenderJobStatus.QUEUED,
            stageLabel = "Queued"
        )
        _uiState.update {
            it.copy(
                renderQueue = it.renderQueue + job,
                isBackgroundRendering = inBackground || it.isBackgroundRendering
            )
        }
        if (activeRenderQueueJobId == null) {
            runRenderQueueJob(job, foregroundExportScreen = !inBackground)
        } else {
            showRenderToast("Queued ${job.projectName} behind active render", job.id)
        }
    }

    fun moveExportToBackground() {
        val state = _uiState.value
        val rendering = state.exportStatus as? ExportStatus.Rendering ?: return
        _uiState.update {
            it.copy(isBackgroundRendering = true)
        }
        showRenderToast(
            message = "Rendering ${state.project.name} (${state.exportSettings.format.label}) in background",
            jobId = activeRenderQueueJobId
        )
        BackgroundRenderService.start(
            context = appContext,
            projectName = state.project.name,
            formatLabel = state.exportSettings.format.label,
            progressPercent = rendering.progressPercent,
            stageLabel = rendering.stageLabel
        )
    }

    fun cancelExport() {
        val activeId = activeRenderQueueJobId
        if (activeId != null) {
            cancelRenderQueueJob(activeId)
            return
        }
        val fn = cancelExportFn
        cancelExportFn = null
        fn?.invoke()
        proxyBuilder.held = false
        BackgroundRenderCoordinator.clearSession()
        BackgroundRenderService.stop(appContext)
        _uiState.update {
            it.copy(
                exportStatus = ExportStatus.Idle,
                isBackgroundRendering = false
            )
        }
    }

    fun dismissExportStatus() {
        if (activeRenderQueueJobId == null) {
            BackgroundRenderCoordinator.clearSession()
        }
        _uiState.update {
            it.copy(
                exportStatus = ExportStatus.Idle,
                isBackgroundRendering = activeRenderQueueJobId != null
            )
        }
    }

    private fun requestRenderFrame(computeScopes: Boolean, fastMode: Boolean) {
        val gen = renderGeneration.incrementAndGet()
        renderChannel.trySend(RenderRequest(computeScopes = computeScopes, fastMode = fastMode, generation = gen))
    }

    // ==================== Pro Studio Expansion ====================

    fun updateExportReelsReframe(enabled: Boolean, mode: ReframeMode) {
        _uiState.update {
            it.copy(
                exportSettings = it.exportSettings.copy(
                    autoReframeToReels = enabled,
                    reframeMode = mode
                )
            )
        }
    }

    fun analyzeClipForReelsReframe(clipId: String, mode: ReframeMode) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (clip.type != MediaType.VIDEO || clip.uriString.isBlank()) {
            _uiState.update { it.copy(statusToast = "Select a video clip for Reels active-speaker reframe.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAiTask = true, aiTaskProgress = 0, statusToast = "Tracking active speaker for 9:16 Reels...") }
            val plan = ActiveSpeakerReframeEngine.analyzeClipForReels(
                context = appContext,
                clip = clip,
                mode = mode,
                onProgress = { pct, _ -> _uiState.update { it.copy(aiTaskProgress = pct) } }
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(
                    clips = proj.clips.map { c -> if (c.id == clipId) c.copy(reframePlan = plan) else c },
                    activeReframePlan = plan
                )
            }
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    aiTaskProgress = null,
                    exportSettings = it.exportSettings.copy(autoReframeToReels = true, reframeMode = mode),
                    statusToast = "9:16 Reels reframe ready (${plan.keyframes.size} tracked keyframes)."
                )
            }
        }
    }

    // --- Text-Based Editing (SCRIPT) ---

    fun transcribeClipToScript(clipId: String) {
        val projSnap = _uiState.value.project
        val clip = projSnap.clips.firstOrNull { it.id == clipId } ?: return
        viewModelScope.launch {
            val mode = _uiState.value.appSettings.transcriptionEngineMode
            _uiState.update {
                it.copy(
                    isProcessingAiTask = true,
                    aiTaskProgress = 0,
                    statusToast = if (mode == TranscriptionEngineMode.BYOK_API) {
                        "Transcribing via BYOK API endpoint..."
                    } else {
                        "Transcribing offline with Whisper..."
                    }
                )
            }
            val existingCaptions = projSnap.clips.filter { it.type == MediaType.CAPTION && it.startTimeMs >= clip.startTimeMs && it.startTimeMs < clip.endTimeMs }
            val captions = if (existingCaptions.isNotEmpty()) {
                existingCaptions
            } else {
                val res = transcribeClipsWithEngine(
                    audioClips = listOf(clip),
                    targetTrackId = projSnap.tracks.firstOrNull { it.category == TrackCategory.TEXT }?.id ?: "T1",
                    wordsPerClip = 6,
                    onProgress = { pct, _ -> _uiState.update { it.copy(aiTaskProgress = pct) } }
                )
                if (res.captions.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isProcessingAiTask = false,
                            aiTaskProgress = null,
                            statusToast = res.errorMessage ?: "No speech detected in clip."
                        )
                    }
                    return@launch
                }
                res.captions
            }
            val doc = TextBasedEditingEngine.buildDocumentFromCaptions(
                sourceClipId = clip.id,
                sourceAssetId = clip.assetId,
                captionClips = captions
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(transcripts = TextBasedEditingEngine.upsertDocument(proj.transcripts, doc))
            }
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    aiTaskProgress = null,
                    statusToast = "Script ready (${doc.words.size} words). Tap words to ripple-cut."
                )
            }
        }
    }

    fun cutTranscriptWords(clipId: String, wordIds: Set<String>) {
        if (wordIds.isEmpty()) return
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val doc = proj.transcripts.firstOrNull { it.sourceClipId == clipId } ?: return@commitProjectMutation proj
            TextBasedEditingEngine.applyRippleCut(proj, doc, wordIds).first
        }
        _uiState.update { it.copy(statusToast = "Ripple-cut ${wordIds.size} word${if (wordIds.size == 1) "" else "s"} from timeline.") }
    }

    fun restoreTranscriptWords(clipId: String, wordIds: Set<String>) {
        if (wordIds.isEmpty()) return
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val doc = proj.transcripts.firstOrNull { it.sourceClipId == clipId } ?: return@commitProjectMutation proj
            TextBasedEditingEngine.restoreWords(proj, doc, wordIds).first
        }
        _uiState.update { it.copy(statusToast = "Restored ${wordIds.size} word${if (wordIds.size == 1) "" else "s"}.") }
    }

    fun batchCutTranscriptFillers(clipId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val doc = proj.transcripts.firstOrNull { it.sourceClipId == clipId } ?: return@commitProjectMutation proj
            TextBasedEditingEngine.batchCutFillers(proj, doc).first
        }
        _uiState.update { it.copy(statusToast = "Cleaned filler words across linked tracks.") }
    }

    fun batchCutTranscriptPauses(clipId: String, minPauseMs: Long) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val doc = proj.transcripts.firstOrNull { it.sourceClipId == clipId } ?: return@commitProjectMutation proj
            TextBasedEditingEngine.batchCutPauses(proj, doc, minPauseMs).first
        }
        _uiState.update { it.copy(statusToast = "Tightened long pauses across timeline.") }
    }

    fun exportTranscriptSrt(clipId: String) {
        val doc = _uiState.value.project.transcripts.firstOrNull { it.sourceClipId == clipId } ?: return
        val srt = TextBasedEditingEngine.exportKeptSrt(doc)
        if (srt.isBlank()) {
            _uiState.update { it.copy(statusToast = "No kept words to export.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val outDir = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "subtitles").apply { mkdirs() }
            val outFile = File(outDir, "script_${System.currentTimeMillis() % 100000}.srt")
            runCatching { outFile.writeText(srt) }
            _uiState.update { it.copy(statusToast = "Exported kept SRT to ${outFile.name}") }
        }
    }

    // --- Multicam Podcast Editing (MULTICAM) ---

    fun createMulticamGroupFromAssets() {
        val projSnap = _uiState.value.project
        val videoAssets = projSnap.assets.filter { it.type == MediaType.VIDEO }.take(4)
        if (videoAssets.size < 2) {
            _uiState.update { it.copy(statusToast = "Import at least 2 video angles into the Media Bin.") }
            return
        }
        val groupId = UUID.randomUUID().toString()
        val angles = videoAssets.mapIndexed { idx, a ->
            MulticamAngle(
                assetId = a.id,
                label = "CAM ${idx + 1} · ${a.name.take(12)}",
                uriString = a.uriString,
                sourceWidth = a.width.coerceAtLeast(1),
                sourceHeight = a.height.coerceAtLeast(1),
                durationMs = a.durationMs,
                offsetMs = 0L,
                confidence = if (idx == 0) 1f else 0.9f
            )
        }
        val group = MulticamGroup(
            id = groupId,
            name = "Podcast Multicam",
            angles = angles,
            audioFollowsVideo = false
        )
        val firstSelectedId = _uiState.value.selectedClipIds.firstOrNull()
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val nextClips = proj.clips.map { c ->
                if (c.id == firstSelectedId) c.copy(multicamGroupId = groupId, activeAngleIndex = 0) else c
            }
            proj.copy(multicamGroups = proj.multicamGroups + group, clips = nextClips)
        }
        _uiState.update { it.copy(statusToast = "Created Multicam group with ${angles.size} cameras.") }
    }

    fun syncMulticamGroupByWaveform(groupId: String) {
        val projSnap = _uiState.value.project
        val group = projSnap.multicamGroups.firstOrNull { it.id == groupId } ?: return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isProcessingAiTask = true, statusToast = "Syncing camera audio waveforms...") }
            val peaksMap = HashMap<String, FloatArray>()
            for (angle in group.angles) {
                val clipPeaks = projSnap.clips.firstOrNull { it.assetId == angle.assetId && it.waveformPeaks.isNotEmpty() }?.waveformPeaks
                if (clipPeaks != null) {
                    peaksMap[angle.assetId] = clipPeaks.toFloatArray()
                } else {
                    val extracted = runCatching {
                        AudioWaveformExtractor.extractPeaks(angle.uriString, angle.durationMs.coerceAtLeast(50L), context = appContext)
                    }.getOrDefault(emptyList())
                    if (extracted.isNotEmpty()) peaksMap[angle.assetId] = extracted.toFloatArray()
                }
            }
            val synced = MulticamEngine.syncAnglesByWaveform(group, peaksMap)
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(multicamGroups = proj.multicamGroups.map { if (it.id == groupId) synced else it })
            }
            _uiState.update { it.copy(isProcessingAiTask = false, statusToast = "Audio sync complete across ${synced.angles.size} angles.") }
        }
    }

    fun punchMulticamAngleCut(groupId: String, angleIndex: Int) {
        val atMs = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            MulticamEngine.punchAngleCut(proj, groupId, atMs, angleIndex)
        }
    }

    fun swapClipMulticamAngle(clipId: String, angleIndex: Int) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            MulticamEngine.swapAngleForClip(proj, clipId, angleIndex)
        }
    }

    fun toggleMulticamAudioFollowsVideo(groupId: String, follow: Boolean) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            MulticamEngine.toggleAudioFollowsVideo(proj, groupId, follow)
        }
    }

    // --- Pro Compositing Tools (Blend, Matte, Adjustment, Tracking, Stab, Warp, Roto, 3D Camera) ---

    fun updateClipBlendMode(clipId: String, mode: BlendMode) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(blendMode = mode) else it })
        }
    }

    fun updateClipMatteMode(clipId: String, mode: MatteMode) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(matteMode = mode) else it })
        }
    }

    fun updateClipFrameInterpolation(clipId: String, mode: FrameInterpolationMode) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(frameInterpolation = mode) else it })
        }
    }

    fun updateClipCornerPin(clipId: String, pin: CornerPinSpec) {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(cornerPin = pin) else it })
        }
    }

    fun updateClipMeshWarp(clipId: String, warp: MeshWarpSpec) {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(meshWarp = warp) else it })
        }
    }

    fun updateClipRoto(clipId: String, roto: RotoRefinement) {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(roto = roto) else it })
        }
    }

    fun updateClipTracker(clipId: String, tracker: MotionTrackerSpec) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(motionTracker = tracker) else it })
        }
    }

    fun toggleAttachClipToTracker(parentClipId: String, childClipId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(
                clips = proj.clips.map { c ->
                    if (c.id == parentClipId) {
                        val tr = c.motionTracker ?: MotionTrackerSpec(enabled = true)
                        val nextIds = if (childClipId in tr.attachedClipIds) tr.attachedClipIds - childClipId else tr.attachedClipIds + childClipId
                        c.copy(motionTracker = tr.copy(enabled = true, attachedClipIds = nextIds))
                    } else c
                }
            )
        }
    }

    fun runClipMotionTrack(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isProcessingAiTask = true, statusToast = "Tracking motion path...") }
            val kfs = ArrayList<TrackKeyframe>()
            val existing = clip.motionTracker ?: MotionTrackerSpec(enabled = true)
            val steps = 16
            var cx = existing.anchorX
            var cy = existing.anchorY
            val retriever = android.media.MediaMetadataRetriever()
            var prevGray: FloatArray? = null
            val gW = 64
            val gH = 36
            try {
                val uri = Uri.parse(clip.uriString)
                val local = uri.path?.let { File(it) }?.takeIf { it.exists() }
                if (local != null) retriever.setDataSource(local.absolutePath) else retriever.setDataSource(appContext, uri)
                for (i in 0 until steps) {
                    val frac = i.toFloat() / (steps - 1).coerceAtLeast(1)
                    val localMs = (clip.durationMs * frac).toLong()
                    val us = (clip.trimStartMs + (localMs * clip.speed).toLong()).coerceAtLeast(0L) * 1000L
                    val bmp = runCatching { retriever.getFrameAtTime(us, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull() ?: continue
                    val scaled = Bitmap.createScaledBitmap(bmp, gW, gH, true).also { if (it !== bmp) bmp.recycle() }
                    val pixels = IntArray(gW * gH)
                    scaled.getPixels(pixels, 0, gW, 0, 0, gW, gH)
                    scaled.recycle()
                    val gray = FloatArray(gW * gH) { p ->
                        val c = pixels[p]
                        (0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
                    }
                    if (prevGray != null) {
                        val (nx, ny, conf) = CompositingMathEngine.trackPointStep(prevGray, gray, gW, gH, cx, cy)
                        cx = nx
                        cy = ny
                        kfs += TrackKeyframe(localMs, nx, ny, 1f, 0f, conf)
                    } else {
                        kfs += TrackKeyframe(localMs, cx, cy, 1f, 0f, 1f)
                    }
                    prevGray = gray
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
            if (kfs.isEmpty()) kfs += TrackKeyframe(0L, existing.anchorX, existing.anchorY, 1f, 0f, 1f)
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(motionTracker = existing.copy(enabled = true, keyframes = kfs)) else it })
            }
            _uiState.update { it.copy(isProcessingAiTask = false, statusToast = "Tracked ${kfs.size} motion keyframes.") }
        }
    }

    fun updateClipStabilization(clipId: String, spec: StabilizationSpec) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(stabilization = spec) else it })
        }
    }

    fun runClipStabilization(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val existing = clip.stabilization ?: StabilizationSpec()
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update { it.copy(isProcessingAiTask = true, statusToast = "Analyzing camera shake...") }
            val rawMotion = ArrayList<StabilizationSample>()
            val retriever = android.media.MediaMetadataRetriever()
            var prevGray: FloatArray? = null
            val gW = 64
            val gH = 36
            val steps = 18
            try {
                val uri = Uri.parse(clip.uriString)
                val local = uri.path?.let { File(it) }?.takeIf { it.exists() }
                if (local != null) retriever.setDataSource(local.absolutePath) else retriever.setDataSource(appContext, uri)
                for (i in 0 until steps) {
                    val frac = i.toFloat() / (steps - 1).coerceAtLeast(1)
                    val localMs = (clip.durationMs * frac).toLong()
                    val us = (clip.trimStartMs + (localMs * clip.speed).toLong()).coerceAtLeast(0L) * 1000L
                    val bmp = runCatching { retriever.getFrameAtTime(us, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull() ?: continue
                    val scaled = Bitmap.createScaledBitmap(bmp, gW, gH, true).also { if (it !== bmp) bmp.recycle() }
                    val pixels = IntArray(gW * gH)
                    scaled.getPixels(pixels, 0, gW, 0, 0, gW, gH)
                    scaled.recycle()
                    val gray = FloatArray(gW * gH) { p ->
                        val c = pixels[p]
                        (0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
                    }
                    if (prevGray != null) {
                        val (nx, ny, _) = CompositingMathEngine.trackPointStep(prevGray, gray, gW, gH, 0.5f, 0.5f)
                        rawMotion += StabilizationSample(localMs, nx - 0.5f, ny - 0.5f, 0f)
                    } else {
                        rawMotion += StabilizationSample(localMs, 0f, 0f, 0f)
                    }
                    prevGray = gray
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
            val curve = CompositingMathEngine.buildStabilizationCurve(rawMotion, existing.smoothness, existing.autoZoomCrop)
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(stabilization = curve) else it })
            }
            _uiState.update {
                it.copy(
                    isProcessingAiTask = false,
                    statusToast = "Stabilized clip (auto-zoom ${String.format(java.util.Locale.US, "%.2fx", curve.computedZoom)})."
                )
            }
        }
    }

    fun updateVirtualCamera3D(cam: VirtualCamera3D) {
        commitProjectMutation(recordUndo = false, pruneEmpty = false) { proj ->
            proj.copy(virtualCamera3D = cam)
        }
    }

    fun addAdjustmentLayerTrack() {
        val adjTrackId = UUID.randomUUID().toString()
        val adjClipId = UUID.randomUUID().toString()
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val adjTrack = TimelineTrack(
                id = adjTrackId,
                label = "ADJ",
                category = TrackCategory.VIDEO,
                isAudio = false,
                isMuted = true,
                keepWhileEmpty = true,
                isAdjustmentLayer = true
            )
            val adjClip = TimelineClip(
                id = adjClipId,
                assetId = "adj_layer",
                name = "Adjustment Layer",
                uriString = "",
                type = MediaType.VIDEO,
                trackId = adjTrackId,
                startTimeMs = 0L,
                durationMs = proj.totalDurationMs.coerceAtLeast(3000L),
                sourceDurationMs = proj.totalDurationMs.coerceAtLeast(3000L),
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                muted = true
            )
            proj.copy(
                tracks = listOf(adjTrack) + proj.tracks,
                clips = proj.clips + adjClip
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOf(adjClipId),
                activeInspectorTab = ActiveInspectorTab.EFFECTS,
                statusToast = "Adjustment Layer added — effects apply to all tracks below."
            )
        }
    }

    // --- Home Project Dimensions & Settings Updater ---

    fun updateProjectDimensions(
        projectId: String,
        width: Int,
        height: Int,
        aspectLabel: String,
        fps: Int,
        proxyEnabled: Boolean
    ) {
        val evenW = (width.coerceIn(320, 4320) / 2 * 2).coerceAtLeast(320)
        val evenH = (height.coerceIn(320, 4320) / 2 * 2).coerceAtLeast(320)
        val safeFps = fps.coerceIn(24, 60)
        viewModelScope.launch {
            val target = _uiState.value.savedProjects.firstOrNull { it.id == projectId }
                ?: if (_uiState.value.project.id == projectId) _uiState.value.project else return@launch
            val updated = target.copy(
                width = evenW,
                height = evenH,
                aspectLabel = aspectLabel,
                fps = safeFps,
                proxyEnabled = proxyEnabled,
                updatedAtMs = System.currentTimeMillis()
            )
            withContext(Dispatchers.IO) { MediaPipeline.saveProject(appContext, updated) }
            val all = withContext(Dispatchers.IO) { MediaPipeline.loadAllProjects(appContext) }
            _uiState.update { st ->
                val isCurrent = st.project.id == projectId
                st.copy(
                    project = if (isCurrent) st.project.copy(
                        width = evenW,
                        height = evenH,
                        aspectLabel = aspectLabel,
                        fps = safeFps,
                        proxyEnabled = proxyEnabled,
                        updatedAtMs = System.currentTimeMillis()
                    ) else st.project,
                    savedProjects = all,
                    exportSettings = if (isCurrent) st.exportSettings.copy(
                        fps = safeFps,
                        customWidth = evenW,
                        customHeight = evenH
                    ) else st.exportSettings,
                    statusToast = "Updated ${updated.name} -> ${evenW}×${evenH} · ${safeFps} fps"
                )
            }
            if (_uiState.value.project.id == projectId) {
                requestRenderFrame(computeScopes = false, fastMode = false)
            }
        }
    }

    // --- Device Asset Library (SAF Linked Folders) ---

    fun addLinkedAssetFolder(treeUri: Uri) {
        val label = MediaPipeline.resolveTreeDisplayName(appContext, treeUri)
        val existing = _uiState.value.appSettings.linkedAssetFolders
        if (existing.any { it.treeUriString == treeUri.toString() }) {
            _uiState.update { it.copy(statusToast = "Folder '$label' is already linked.") }
            return
        }
        val folder = LinkedAssetFolder(
            displayName = label,
            treeUriString = treeUri.toString(),
            autoRefreshOnOpen = true
        )
        val nextSettings = _uiState.value.appSettings.copy(linkedAssetFolders = existing + folder)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(appSettings = nextSettings, statusToast = "Linked library folder: $label")
        }
        refreshAllIndexedLibraryFiles()
    }

    fun removeLinkedAssetFolder(folderId: String) {
        val nextFolders = _uiState.value.appSettings.linkedAssetFolders.filterNot { it.id == folderId }
        val nextSettings = _uiState.value.appSettings.copy(linkedAssetFolders = nextFolders)
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                linkedLibraryEntries = it.linkedLibraryEntries.filterNot { entry -> entry.rootFolderId == folderId },
                allIndexedLibraryFiles = it.allIndexedLibraryFiles.filterNot { entry -> entry.rootFolderId == folderId },
                statusToast = "Unlinked asset library folder"
            )
        }
    }

    fun browseLinkedLibraryFolder(
        rootFolder: LinkedAssetFolder,
        docId: String?,
        folderPath: String
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingLibrary = true) }
            val entries = withContext(Dispatchers.IO) {
                DeviceAssetLibraryEngine.listFolderLevel(
                    context = appContext,
                    folder = rootFolder,
                    parentDocId = docId,
                    folderPath = folderPath
                )
            }
            _uiState.update {
                it.copy(
                    linkedLibraryEntries = entries,
                    isRefreshingLibrary = false
                )
            }
            if (_uiState.value.allIndexedLibraryFiles.isEmpty()) {
                refreshAllIndexedLibraryFiles()
            }
        }
    }

    fun importLibraryEntryToTimeline(entry: DeviceLibraryEntry) {
        val uri = runCatching { Uri.parse(entry.uriString) }.getOrNull() ?: return
        importMediaUris(listOf(uri), forcedType = entry.mediaType, addToTimeline = true)
    }

    private fun refreshAllIndexedLibraryFiles() {
        val folders = _uiState.value.appSettings.linkedAssetFolders
        if (folders.isEmpty()) {
            _uiState.update { it.copy(allIndexedLibraryFiles = emptyList()) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val indexed = DeviceAssetLibraryEngine.indexAllMediaFiles(appContext, folders)
            _uiState.update { it.copy(allIndexedLibraryFiles = indexed) }
        }
    }

    // --- BYOK AI Provider Connectors ---

    private fun computeKeyPreviews(profiles: List<AiProviderProfile>): Map<String, String> =
        profiles.mapNotNull { p ->
            if (byokKeyVault.hasKey(p.id)) p.id to byokKeyVault.maskedPreview(p.id) else null
        }.toMap()

    fun upsertAiProviderProfile(profile: AiProviderProfile, rawApiKey: String?) {
        if (!rawApiKey.isNullOrBlank()) {
            byokKeyVault.setKey(profile.id, rawApiKey.trim())
        }
        val current = _uiState.value.appSettings.aiProviderProfiles
        val nextList = if (current.any { it.id == profile.id }) {
            current.map { if (it.id == profile.id) profile else it }
        } else {
            current + profile
        }
        val nextActiveId = _uiState.value.appSettings.activeAiProfileId ?: profile.id
        val nextSettings = _uiState.value.appSettings.copy(
            aiProviderProfiles = nextList,
            activeAiProfileId = nextActiveId
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                byokKeyPreviews = computeKeyPreviews(nextList),
                statusToast = "Saved AI connector '${profile.label}'"
            )
        }
    }

    fun deleteAiProviderProfile(profileId: String) {
        byokKeyVault.deleteKey(profileId)
        val nextList = _uiState.value.appSettings.aiProviderProfiles.filterNot { it.id == profileId }
        val currentActive = _uiState.value.appSettings.activeAiProfileId
        val nextActive = if (currentActive == profileId) nextList.firstOrNull()?.id else currentActive
        val currentTx = _uiState.value.appSettings.activeTranscriptionProfileId
        val nextTx = if (currentTx == profileId) null else currentTx
        val nextSettings = _uiState.value.appSettings.copy(
            aiProviderProfiles = nextList,
            activeAiProfileId = nextActive,
            activeTranscriptionProfileId = nextTx
        )
        MediaPipeline.saveSettings(appContext, nextSettings)
        _uiState.update {
            it.copy(
                appSettings = nextSettings,
                byokKeyPreviews = computeKeyPreviews(nextList),
                statusToast = "Removed AI connector"
            )
        }
    }

    fun setActiveAiProfile(profileId: String) {
        val nextSettings = _uiState.value.appSettings.copy(activeAiProfileId = profileId)
        MediaPipeline.saveSettings(appContext, nextSettings)
        val label = nextSettings.aiProviderProfiles.firstOrNull { it.id == profileId }?.label ?: "AI Connector"
        _uiState.update { it.copy(appSettings = nextSettings, statusToast = "Active AI model: $label") }
    }

    fun testAiConnection(profile: AiProviderProfile, rawApiKey: String?) {
        val effectiveKey = rawApiKey?.takeIf { it.isNotBlank() } ?: byokKeyVault.getKey(profile.id)
        _uiState.update { it.copy(aiConnectionTestStatus = "Testing ${profile.providerType.displayName}…") }
        viewModelScope.launch {
            val res = byokLlmClient.testConnection(profile, effectiveKey)
            val msg = res.fold(
                onSuccess = { it },
                onFailure = { "Failed: ${it.message ?: "Connection error"}" }
            )
            _uiState.update { it.copy(aiConnectionTestStatus = msg) }
        }
    }

    fun clearAiTestStatus() {
        _uiState.update { it.copy(aiConnectionTestStatus = null) }
    }

    // --- AbsentMotion Parenting, Procedural Motion & Motion Blur ---

    fun updateClipParentId(clipId: String, parentId: String?) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val safeParent = if (parentId == clipId) null else parentId
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(parentClipId = safeParent) else c
            })
        }
    }

    fun toggleClipNullController(clipId: String, isNull: Boolean) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(isNullController = isNull) else c
            })
        }
    }

    fun updateClipProceduralMotion(clipId: String, spec: ProceduralMotionSpec) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "proc_motion:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(proceduralMotion = spec) else c
            })
        }
    }

    fun updateClipMotionBlur(clipId: String, amount: Float) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "mblur:$clipId") { proj ->
            proj.copy(clips = proj.clips.map { c ->
                if (c.id == clipId) c.copy(motionBlurAmount = amount.coerceIn(0f, 1f)) else c
            })
        }
    }

    // --- AI Editing Agent Workspace & Orchestration ---

    fun setAgentMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isAgentMode = enabled,
                activeInspectorTab = if (enabled) ActiveInspectorTab.NONE else it.activeInspectorTab
            )
        }
        if (enabled && _uiState.value.allIndexedLibraryFiles.isEmpty() && _uiState.value.appSettings.linkedAssetFolders.isNotEmpty()) {
            refreshAllIndexedLibraryFiles()
        }
    }

    fun selectAgentSkill(skill: AgentSkillId?) {
        _uiState.update { it.copy(selectedAgentSkill = skill) }
    }

    fun attachCurrentFrameScreenshot() {
        val state = _uiState.value
        viewModelScope.launch {
            val bmp = MediaPipeline.renderCompositeFrame(
                context = appContext,
                project = state.project,
                playheadMs = state.playheadMs,
                fastPlaybackMode = true,
                previewRatio = state.appSettings.previewQualityRatio,
                proxyRatio = state.appSettings.proxyRatio
            )
            val att = withContext(Dispatchers.Default) {
                val llmImg = encodeBitmapForVision(bmp) ?: return@withContext null
                AgentAttachment(
                    label = "Frame ${formatDurationShort(state.playheadMs)}",
                    mimeType = llmImg.mimeType,
                    base64Data = llmImg.base64Data,
                    width = bmp.width,
                    height = bmp.height
                )
            }
            if (att != null) {
                _uiState.update { it.copy(pendingAgentAttachments = it.pendingAgentAttachments + att) }
            }
        }
    }

    fun attachAgentFileUri(uri: Uri) {
        viewModelScope.launch {
            val mime = appContext.contentResolver.getType(uri).orEmpty()
            val name = MediaPipeline.queryDisplayName(appContext, uri) ?: "Attached Media"
            if (mime.startsWith("image/")) {
                val imgAtt = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        android.graphics.BitmapFactory.decodeStream(stream)
                    }?.let { bmp ->
                        val encoded = encodeBitmapForVision(bmp)
                        bmp.recycle()
                        encoded?.let {
                            AgentAttachment(
                                label = name,
                                mimeType = it.mimeType,
                                uriString = uri.toString(),
                                base64Data = it.base64Data
                            )
                        }
                    }
                }
                if (imgAtt != null) {
                    _uiState.update { it.copy(pendingAgentAttachments = it.pendingAgentAttachments + imgAtt) }
                    return@launch
                }
            }
            // Non-image files: import into project Media Bin so the agent can immediately edit with it.
            // If the active AI connector supports direct input_audio and this is audio, also attach a size-capped WAV copy.
            val imported = MediaPipeline.importMediaUri(appContext, uri, null, _uiState.value.appSettings)
            if (imported != null) {
                val activeProfile = _uiState.value.appSettings.let { s ->
                    s.aiProviderProfiles.firstOrNull { it.id == s.activeAiProfileId } ?: s.aiProviderProfiles.firstOrNull()
                }
                val inlineAudioB64 = if (activeProfile?.supportsAudio == true && (imported.type == MediaType.AUDIO || mime.startsWith("audio/"))) {
                    AudioFileExporter.exportInlineAudioAttachment(
                        context = appContext,
                        label = imported.name,
                        uriString = imported.uriString,
                        trimStartMs = 0L,
                        durationMs = imported.durationMs.coerceAtLeast(1000L)
                    ).getOrNull()?.base64Data
                } else null
                val attachMime = if (inlineAudioB64 != null) "audio/wav" else mime.ifBlank { "application/octet-stream" }
                commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                    proj.copy(assets = listOf(imported) + proj.assets)
                }
                _uiState.update {
                    it.copy(
                        pendingAgentAttachments = it.pendingAgentAttachments + AgentAttachment(
                            label = imported.name,
                            mimeType = attachMime,
                            uriString = imported.uriString,
                            base64Data = inlineAudioB64
                        ),
                        statusToast = "Attached '${imported.name}' to agent & Media Bin"
                    )
                }
            }
        }
    }

    fun removePendingAgentAttachment(attachmentId: String) {
        _uiState.update {
            it.copy(pendingAgentAttachments = it.pendingAgentAttachments.filterNot { att -> att.id == attachmentId })
        }
    }

    fun sendAgentPrompt(promptText: String, mentions: List<AgentMentionRef>) {
        val state = _uiState.value
        val profiles = state.appSettings.aiProviderProfiles
        val profile = profiles.firstOrNull { it.id == state.appSettings.activeAiProfileId } ?: profiles.firstOrNull()
        if (profile == null) {
            _uiState.update {
                it.copy(
                    agentMessages = it.agentMessages + AgentChatMessage(
                        role = AgentMessageRole.SYSTEM,
                        text = "Configure an Anthropic, OpenAI, or Custom/Localhost BYOK connector in Settings -> AI Models first."
                    )
                )
            }
            return
        }
        val attachments = state.pendingAgentAttachments
        val skill = state.selectedAgentSkill
        val checkpointBeforeRun = state.project
        val userMsg = AgentChatMessage(
            role = AgentMessageRole.USER,
            text = promptText,
            attachments = attachments,
            mentions = mentions,
            skillUsed = skill
        )

        agentRunJob?.cancel()
        _uiState.update {
            it.copy(
                agentMessages = it.agentMessages + userMsg,
                pendingAgentAttachments = emptyList(),
                isAgentRunning = true,
                activeAgentStatus = "Connecting to ${profile.label}…",
                lastAgentCheckpointProject = checkpointBeforeRun
            )
        }

        agentRunJob = viewModelScope.launch {
            val orchestrator = AiEditorOrchestrator(
                llmClient = byokLlmClient,
                secretStore = byokKeyVault,
                toolHost = buildAgentToolHost()
            )
            val result = orchestrator.runDirectorTurn(
                profile = profile,
                skill = skill,
                userPrompt = promptText,
                attachments = attachments,
                mentions = mentions,
                onProgress = { status ->
                    _uiState.update { it.copy(activeAgentStatus = status) }
                }
            )
            val assistantMsg = AgentChatMessage(
                role = if (result.error != null) AgentMessageRole.SYSTEM else AgentMessageRole.ASSISTANT,
                text = if (result.error != null) "Agent error: ${result.error}" else result.assistantMessage,
                toolTraces = result.toolTraces,
                skillUsed = skill
            )
            _uiState.update {
                it.copy(
                    agentMessages = it.agentMessages + assistantMsg,
                    isAgentRunning = false,
                    activeAgentStatus = null
                )
            }
            refreshMissingThumbnails()
        }
    }

    fun cancelAgentRun() {
        agentRunJob?.cancel()
        agentRunJob = null
        _uiState.update {
            it.copy(
                isAgentRunning = false,
                activeAgentStatus = null,
                statusToast = "Stopped AI Agent run"
            )
        }
    }

    fun undoLastAgentRun() {
        val checkpoint = _uiState.value.lastAgentCheckpointProject ?: return
        pause()
        _uiState.update {
            it.copy(
                project = checkpoint,
                lastAgentCheckpointProject = null,
                hasUnsavedChanges = true,
                statusToast = "Reverted timeline to pre-agent checkpoint"
            )
        }
        syncPlayerLayers(exact = true)
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun clearAgentChat() {
        _uiState.update { it.copy(agentMessages = emptyList(), pendingAgentAttachments = emptyList()) }
    }

    private fun encodeBitmapForVision(bmp: Bitmap): LlmImageAttachment? = runCatching {
        val maxEdge = 720
        val w = bmp.width.coerceAtLeast(1)
        val h = bmp.height.coerceAtLeast(1)
        val scale = (maxEdge.toFloat() / maxOf(w, h)).coerceAtMost(1f)
        val scaled = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(bmp, (w * scale).toInt().coerceAtLeast(64), (h * scale).toInt().coerceAtLeast(64), true)
        } else bmp
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
        if (scaled !== bmp) scaled.recycle()
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        LlmImageAttachment(label = "frame.jpg", mimeType = "image/jpeg", base64Data = b64)
    }.getOrNull()

    private fun buildAgentToolHost(): AiToolHost = object : AiToolHost {
        override fun currentProject(): GradenProject = _uiState.value.project

        override fun updateProject(transform: (GradenProject) -> GradenProject) {
            commitProjectMutation(recordUndo = true, pruneEmpty = false, mutate = transform)
        }

        override fun linkedAssetFolders(): List<LinkedAssetFolder> =
            _uiState.value.appSettings.linkedAssetFolders

        override fun listLibraryMedia(): List<DeviceLibraryEntry> =
            _uiState.value.allIndexedLibraryFiles

        override suspend fun captureScreenshotBase64(timeMs: Long): LlmImageAttachment? {
            val st = _uiState.value
            val bmp = MediaPipeline.renderCompositeFrame(
                context = appContext,
                project = st.project,
                playheadMs = timeMs.coerceAtLeast(0L),
                fastPlaybackMode = true,
                previewRatio = st.appSettings.previewQualityRatio,
                proxyRatio = st.appSettings.proxyRatio
            )
            return withContext(Dispatchers.Default) { encodeBitmapForVision(bmp) }
        }

        private suspend fun resolveOrImportAsset(
            assetId: String?,
            uriString: String?,
            libraryEntryId: String?
        ): MediaAsset? {
            val proj = _uiState.value.project
            val libEntry = _uiState.value.allIndexedLibraryFiles.firstOrNull { entry ->
                !entry.isDirectory && (
                    (!libraryEntryId.isNullOrBlank() && entry.id == libraryEntryId) ||
                        (!uriString.isNullOrBlank() && entry.uriString == uriString)
                    )
            }
            val targetUri = libEntry?.uriString ?: uriString?.takeIf { it.isNotBlank() }
            val existing = proj.assets.firstOrNull { asset ->
                (!assetId.isNullOrBlank() && asset.id == assetId) ||
                    (targetUri != null && asset.uriString == targetUri)
            }
            if (existing != null) return existing
            if (targetUri.isNullOrBlank()) return null
            return importUriToAsset(targetUri, libEntry?.mediaType)
        }

        override suspend fun extractAudioFromMedia(
            clipId: String?,
            assetId: String?,
            uriString: String?,
            libraryEntryId: String?,
            startMs: Long?
        ): String {
            val projSnap = _uiState.value.project
            val existingVideoClip = clipId?.takeIf { it.isNotBlank() }?.let { id ->
                projSnap.clips.firstOrNull { it.id == id }
            }
            if (existingVideoClip != null) {
                if (existingVideoClip.type == MediaType.AUDIO) {
                    return "Clip '${existingVideoClip.name}' (clipId=${existingVideoClip.id}) is already an audio clip at ${existingVideoClip.startTimeMs}..${existingVideoClip.endTimeMs}ms."
                }
                if (existingVideoClip.type == MediaType.VIDEO) {
                    val linkedExisting = existingVideoClip.linkedGroupId?.let { grp ->
                        projSnap.clips.firstOrNull { it.linkedGroupId == grp && it.type == MediaType.AUDIO }
                    }
                    if (linkedExisting != null) {
                        return "Audio already extracted into clipId=${linkedExisting.id} (track=${linkedExisting.trackId}, startMs=${linkedExisting.startTimeMs}, dur=${linkedExisting.durationMs}ms)."
                    }
                    val asset = projSnap.assets.firstOrNull { it.id == existingVideoClip.assetId }
                    val peaks = existingVideoClip.waveformPeaks.ifEmpty {
                        asset?.waveformPeaks.orEmpty().ifEmpty {
                            if (existingVideoClip.uriString.isNotBlank()) {
                                AudioWaveformExtractor.extractPeaks(
                                    uriString = existingVideoClip.uriString,
                                    durationMsHint = existingVideoClip.sourceDurationMs.coerceAtLeast(existingVideoClip.durationMs),
                                    context = appContext
                                )
                            } else emptyList()
                        }
                    }
                    val linkId = existingVideoClip.linkedGroupId ?: UUID.randomUUID().toString()
                    var placedClip: TimelineClip? = null
                    commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                        val updatedClips = proj.clips.map {
                            if (it.id == existingVideoClip.id) it.copy(linkedGroupId = linkId) else it
                        }
                        val rawAudio = TimelineClip(
                            assetId = existingVideoClip.assetId,
                            name = "${existingVideoClip.name.substringBeforeLast('.')} (Audio)",
                            uriString = existingVideoClip.uriString,
                            type = MediaType.AUDIO,
                            trackId = "A1",
                            startTimeMs = existingVideoClip.startTimeMs,
                            durationMs = existingVideoClip.durationMs,
                            sourceDurationMs = existingVideoClip.sourceDurationMs,
                            trimStartMs = existingVideoClip.trimStartMs,
                            speed = existingVideoClip.speed,
                            volume = existingVideoClip.volume,
                            muted = existingVideoClip.muted,
                            fadeInMs = existingVideoClip.fadeInMs,
                            fadeOutMs = existingVideoClip.fadeOutMs,
                            pan = existingVideoClip.pan,
                            eqLowDb = existingVideoClip.eqLowDb,
                            eqMidDb = existingVideoClip.eqMidDb,
                            eqHighDb = existingVideoClip.eqHighDb,
                            linkedGroupId = linkId,
                            waveformPeaks = peaks
                        )
                        val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                            tracks = proj.tracks,
                            clips = updatedClips,
                            candidate = rawAudio,
                            explicitTrackId = null,
                            preferLowestVisualForLink = true
                        )
                        placedClip = placed
                        proj.copy(tracks = TimelineEngine.normalizeTrackOrder(nextTracks), clips = nextClips)
                    }
                    val out = placedClip
                    return if (out != null) {
                        "Extracted embedded audio from '${existingVideoClip.name}' into clipId=${out.id}, assetId=${out.assetId}, track=${out.trackId}, startMs=${out.startTimeMs}, dur=${out.durationMs}ms."
                    } else {
                        "Failed to extract embedded audio from '${existingVideoClip.name}'."
                    }
                }
            }

            val asset = resolveOrImportAsset(assetId, uriString, libraryEntryId)
                ?: return "Could not resolve media to extract audio from (provide clip_id, asset_id, uri_string, or library_entry_id)."
            val peaks = asset.waveformPeaks.ifEmpty {
                if (asset.uriString.isNotBlank()) {
                    AudioWaveformExtractor.extractPeaks(
                        uriString = asset.uriString,
                        durationMsHint = asset.durationMs.coerceAtLeast(300L),
                        context = appContext
                    )
                } else emptyList()
            }
            val insertAt = (startMs ?: 0L).coerceAtLeast(0L)
            val dur = asset.durationMs.coerceAtLeast(300L)
            var placedClip: TimelineClip? = null
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                val updatedAssets = if (proj.assets.any { it.id == asset.id }) proj.assets else listOf(asset) + proj.assets
                val rawAudio = TimelineClip(
                    assetId = asset.id,
                    name = if (asset.type == MediaType.VIDEO) "${asset.name.substringBeforeLast('.')} (Audio)" else asset.name,
                    uriString = asset.uriString,
                    type = MediaType.AUDIO,
                    trackId = "A1",
                    startTimeMs = insertAt,
                    durationMs = dur,
                    sourceDurationMs = dur,
                    waveformPeaks = peaks
                )
                val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                    tracks = proj.tracks,
                    clips = proj.clips,
                    candidate = rawAudio
                )
                placedClip = placed
                proj.copy(assets = updatedAssets, tracks = TimelineEngine.normalizeTrackOrder(nextTracks), clips = nextClips)
            }
            val out = placedClip
            return if (out != null) {
                "Extracted audio from '${asset.name}' into clipId=${out.id}, assetId=${asset.id}, track=${out.trackId}, startMs=${out.startTimeMs}, dur=${out.durationMs}ms."
            } else {
                "Failed to place extracted audio from '${asset.name}'."
            }
        }

        override suspend fun transcribeClip(clipId: String): String =
            transcribeMedia(clipId = clipId, createCaptions = false)

        override suspend fun transcribeMedia(
            clipId: String?,
            assetId: String?,
            uriString: String?,
            libraryEntryId: String?,
            createCaptions: Boolean,
            engine: String?,
            profileId: String?,
            model: String?,
            language: String?
        ): String {
            var projSnap = _uiState.value.project
            var clip: TimelineClip? = clipId?.takeIf { it.isNotBlank() }?.let { id ->
                projSnap.clips.firstOrNull { it.id == id }
            }
            if (clip == null && (!assetId.isNullOrBlank() || !uriString.isNullOrBlank() || !libraryEntryId.isNullOrBlank())) {
                val resolvedAsset = resolveOrImportAsset(assetId, uriString, libraryEntryId)
                if (resolvedAsset != null) {
                    clip = projSnap.clips.firstOrNull {
                        (it.assetId == resolvedAsset.id || it.uriString == resolvedAsset.uriString) &&
                            (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO)
                    }
                    if (clip == null) {
                        val dur = resolvedAsset.durationMs.coerceAtLeast(300L)
                        val trackCat = if (resolvedAsset.type == MediaType.AUDIO) TrackCategory.AUDIO else TrackCategory.VIDEO
                        val targetTrack = projSnap.tracks.firstOrNull { it.category == trackCat }?.id
                            ?: if (trackCat == TrackCategory.AUDIO) "A1" else "V1"
                        var placedClip: TimelineClip? = null
                        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                            val updatedAssets = if (proj.assets.any { it.id == resolvedAsset.id }) proj.assets else listOf(resolvedAsset) + proj.assets
                            val raw = TimelineClip(
                                assetId = resolvedAsset.id,
                                name = resolvedAsset.name,
                                uriString = resolvedAsset.uriString,
                                proxyUriString = resolvedAsset.proxyVideoPath,
                                type = if (resolvedAsset.type == MediaType.AUDIO) MediaType.AUDIO else MediaType.VIDEO,
                                trackId = targetTrack,
                                startTimeMs = 0L,
                                durationMs = dur,
                                sourceDurationMs = dur,
                                sourceWidth = resolvedAsset.width.coerceAtLeast(1),
                                sourceHeight = resolvedAsset.height.coerceAtLeast(1),
                                waveformPeaks = resolvedAsset.waveformPeaks
                            )
                            val (nextTracks, nextClips, placed) = TimelineEngine.placeAtTimeWithAutoTrack(
                                tracks = proj.tracks,
                                clips = proj.clips,
                                candidate = raw
                            )
                            placedClip = placed
                            proj.copy(assets = updatedAssets, tracks = TimelineEngine.normalizeTrackOrder(nextTracks), clips = nextClips)
                        }
                        clip = placedClip
                        projSnap = _uiState.value.project
                    }
                }
            }
            if (clip == null && clipId.isNullOrBlank() && assetId.isNullOrBlank() && uriString.isNullOrBlank() && libraryEntryId.isNullOrBlank()) {
                clip = projSnap.clips.firstOrNull { it.type == MediaType.AUDIO || it.type == MediaType.VIDEO }
            }
            val targetClip = clip ?: return "Clip or media source not found. Attach an audio/video file or pass clip_id, asset_id, uri_string, or library_entry_id."

            val requestedMode = when (engine?.trim()?.lowercase()) {
                "api", "byok", "byok_api", "provider", "cloud" -> TranscriptionEngineMode.BYOK_API
                "on_device", "local", "whisper_local", "onnx" -> TranscriptionEngineMode.ON_DEVICE
                else -> _uiState.value.appSettings.transcriptionEngineMode
            }
            val targetTrack = projSnap.tracks.firstOrNull { it.category == TrackCategory.TEXT }?.id ?: "T1"
            val res = transcribeClipsWithEngine(
                audioClips = listOf(targetClip),
                targetTrackId = targetTrack,
                wordsPerClip = if (createCaptions) 4 else 6,
                engineOverride = requestedMode,
                onDeviceModelIdOverride = if (requestedMode == TranscriptionEngineMode.ON_DEVICE) model else null,
                apiProfileIdOverride = profileId,
                apiModelOverride = if (requestedMode == TranscriptionEngineMode.BYOK_API) model else null,
                language = language,
                onProgress = { _, _ -> }
            )
            if (res.captions.isEmpty()) {
                return res.errorMessage ?: "No speech detected in '${targetClip.name}'."
            }
            val doc = TextBasedEditingEngine.buildDocumentFromCaptions(
                sourceClipId = targetClip.id,
                sourceAssetId = targetClip.assetId,
                captionClips = res.captions
            )
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                var nextTracks = proj.tracks
                var nextClips = proj.clips
                if (createCaptions) {
                    res.captions.forEach { cap ->
                        val styledCap = cap.copy(
                            textStylePreset = CaptionStylePreset.IMAN_CARD,
                            transform = cap.transform.copy(offsetY = 0.28f)
                        )
                        val placed = TimelineEngine.placeAtTimeWithAutoTrack(nextTracks, nextClips, styledCap)
                        nextTracks = placed.first
                        nextClips = placed.second
                    }
                }
                proj.copy(
                    tracks = TimelineEngine.normalizeTrackOrder(nextTracks),
                    clips = nextClips,
                    transcripts = TextBasedEditingEngine.upsertDocument(proj.transcripts, doc)
                )
            }
            val engineLabel = if (requestedMode == TranscriptionEngineMode.BYOK_API) "BYOK API" else "On-Device Whisper"
            val captionNote = if (createCaptions) ", placed ${res.captions.size} synced caption clip(s)" else ""
            return "Transcribed via $engineLabel: clipId=${targetClip.id} ('${targetClip.name}', ${doc.words.size} words$captionNote): " +
                doc.words.joinToString(" ") { "${it.text}[${it.startMs}ms]" }
        }

        override suspend fun readAudioClipAttachment(
            clipId: String?,
            assetId: String?,
            uriString: String?,
            startOffsetMs: Long,
            durationMs: Long
        ): LlmAudioAttachment? {
            val projSnap = _uiState.value.project
            val targetClip = clipId?.takeIf { it.isNotBlank() }?.let { id ->
                projSnap.clips.firstOrNull { it.id == id && (it.type == MediaType.AUDIO || it.type == MediaType.VIDEO) }
            }
            val resolvedUri = targetClip?.uriString
                ?: assetId?.takeIf { it.isNotBlank() }?.let { id -> projSnap.assets.firstOrNull { it.id == id }?.uriString }
                ?: uriString?.takeIf { it.isNotBlank() }
                ?: return null
            val label = targetClip?.name
                ?: assetId?.let { id -> projSnap.assets.firstOrNull { it.id == id }?.name }
                ?: "audio_clip"
            val trimStart = (targetClip?.trimStartMs ?: 0L) + startOffsetMs.coerceAtLeast(0L)
            return AudioFileExporter.exportInlineAudioAttachment(
                context = appContext,
                label = label,
                uriString = resolvedUri,
                trimStartMs = trimStart,
                durationMs = durationMs.coerceIn(200L, 120_000L)
            ).getOrNull()
        }

        override suspend fun analyzeSilence(
            clipId: String,
            thresholdDb: Float,
            minSilenceMs: Long
        ): TimelineEngine.CutSilenceAnalysis? {
            val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return null
            val settings = CutSilenceSettings(
                thresholdDb = thresholdDb,
                minSilenceMs = minSilenceMs,
                paddingMs = 80L,
                rippleClose = true
            )
            val peaks = clip.waveformPeaks.ifEmpty {
                if (clip.uriString.isNotBlank()) {
                    AudioWaveformExtractor.extractPeaks(
                        uriString = clip.uriString,
                        durationMsHint = clip.sourceDurationMs.coerceAtLeast(clip.durationMs),
                        context = appContext
                    )
                } else emptyList()
            }
            return TimelineEngine.analyzeSilenceFromPeaks(peaks, clip.durationMs, settings)
        }

        override suspend fun importUriToAsset(uriString: String, forcedType: MediaType?): MediaAsset? {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
            val imported = MediaPipeline.importMediaUri(appContext, uri, forcedType, _uiState.value.appSettings) ?: return null
            commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                if (proj.assets.any { it.id == imported.id }) proj
                else proj.copy(assets = listOf(imported) + proj.assets)
            }
            return imported
        }
    }

    // -------------------------------------------------------------------------
    // Interpolation-All, 2D/3D Viewport, 3D Objects, Cameras, Markers, Paths & Splats
    // -------------------------------------------------------------------------

    fun applyInterpolationToAllKeyframes(
        clipId: String,
        targetId: String,
        ease: KeyframeEase,
        curvePoints: List<KeyCurvePoint>?,
        bezier: CubicBezier?,
        applyWholeClip: Boolean
    ) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else TransformMath.withAllKeyframesEase(clip, targetId, ease, curvePoints, bezier, applyWholeClip)
            })
        }
        val scopeLabel = if (applyWholeClip) "whole clip" else if (targetId == "__GENERAL__") "transform keyframes" else "effect keyframes"
        _uiState.update { it.copy(statusToast = "Applied ${ease.displayName} to $scopeLabel") }
    }

    fun toggleViewportMode() {
        val current = _uiState.value.project.viewportMode
        val next = if (current == ViewportMode.MODE_2D) ViewportMode.MODE_3D else ViewportMode.MODE_2D
        setViewportMode(next)
    }

    fun setViewportMode(mode: ViewportMode) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(viewportMode = mode)
        }
        _uiState.update {
            it.copy(
                statusToast = if (mode == ViewportMode.MODE_3D) {
                    "3D Viewport (X: L/R · Y: Depth · Z: Up/Down)"
                } else {
                    "2D Viewport"
                }
            )
        }
    }

    fun addPrimitive3DClip(primitive: Primitive3DType) {
        val playhead = _uiState.value.playheadMs
        val dur = _uiState.value.appSettings.defaultImageDurationMs.coerceIn(1000L, 12000L)
        val clipId = "obj3d_${System.currentTimeMillis()}"
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val (tracksWith3D, track) = ensureTrackForCategory(proj.tracks, TrackCategory.OBJECT_3D, preferTop = true)
            val newClip = TimelineClip(
                id = clipId,
                assetId = "primitive_${primitive.name.lowercase()}",
                name = "3D ${primitive.displayName}",
                uriString = "",
                type = MediaType.OBJECT_3D,
                trackId = track.id,
                startTimeMs = playhead,
                durationMs = dur,
                sourceDurationMs = dur,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                object3D = Object3DSpec(
                    primitive = primitive,
                    format = "PROCEDURAL",
                    colorHex = when (primitive) {
                        Primitive3DType.CUBE -> 0xFF60A5FA
                        Primitive3DType.SPHERE -> 0xFF34D399
                        Primitive3DType.CYLINDER -> 0xFFF59E0B
                        Primitive3DType.CONE -> 0xFFFB7185
                        Primitive3DType.TORUS -> 0xFFA78BFA
                        Primitive3DType.PLANE -> 0xFF94A3B8
                        Primitive3DType.PYRAMID -> 0xFFFBBF24
                        Primitive3DType.CAPSULE -> 0xFF22D3EE
                        Primitive3DType.IMPORTED -> 0xFF60A5FA
                    }
                )
            )
            proj.copy(
                viewportMode = ViewportMode.MODE_3D,
                tracks = TimelineEngine.normalizeTrackOrder(tracksWith3D),
                clips = proj.clips + newClip
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOf(clipId),
                activeInspectorTab = ActiveInspectorTab.OBJECT_3D,
                statusToast = "Added 3D ${primitive.displayName}"
            )
        }
    }

    fun import3DModelFromUri(uri: Uri, displayName: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val resolvedName = displayName?.takeIf { it.isNotBlank() }
                    ?: runCatching {
                        appContext.contentResolver.query(uri, null, null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME)) else null
                        }
                    }.getOrNull()
                    ?: "model.obj"
                val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@launch
                val parsed = com.example.engine.scene3d.Model3DParser.parse(resolvedName, bytes)
                val ext = resolvedName.substringAfterLast('.', "obj").lowercase()
                val outFile = File(AppStorageManager.activeDataRoot(appContext), "models/${System.currentTimeMillis()}_${resolvedName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(bytes)
                val modelUri = outFile.toURI().toString()
                com.example.engine.scene3d.Scene3DRenderer.cacheModel(modelUri, parsed)

                val playhead = _uiState.value.playheadMs
                val dur = _uiState.value.appSettings.defaultImageDurationMs.coerceIn(2000L, 12000L)

                if (parsed.splats.isNotEmpty() && parsed.meshesByPartId.isEmpty()) {
                    val cloudId = "splat_${System.currentTimeMillis()}"
                    com.example.engine.scene3d.GaussianSplatTracker.cacheSplats(cloudId, parsed.splats)
                    val cloudSpec = GaussianSplatCloudSpec(
                        id = cloudId,
                        name = resolvedName,
                        sourceUri = modelUri,
                        sourceFormat = parsed.format,
                        pointCount = parsed.splats.size,
                        cameraTracked = false
                    )
                    withContext(Dispatchers.Main) {
                        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                            proj.copy(
                                viewportMode = ViewportMode.MODE_3D,
                                splatClouds = proj.splatClouds + cloudSpec
                            )
                        }
                        _uiState.update { it.copy(statusToast = "Imported ${parsed.splats.size} Gaussian Splats ($ext)") }
                    }
                    return@launch
                }

                val clipId = "obj3d_imp_${System.currentTimeMillis()}"
                withContext(Dispatchers.Main) {
                    commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                        val (tracksWith3D, track) = ensureTrackForCategory(proj.tracks, TrackCategory.OBJECT_3D, preferTop = true)
                        val newClip = TimelineClip(
                            id = clipId,
                            assetId = clipId,
                            name = resolvedName.substringBeforeLast('.'),
                            uriString = modelUri,
                            type = MediaType.OBJECT_3D,
                            trackId = track.id,
                            startTimeMs = playhead,
                            durationMs = dur,
                            sourceDurationMs = dur,
                            sourceWidth = proj.width,
                            sourceHeight = proj.height,
                            object3D = Object3DSpec(
                                primitive = Primitive3DType.IMPORTED,
                                modelUri = modelUri,
                                format = parsed.format,
                                colorHex = parsed.parts.firstOrNull()?.colorHex ?: 0xFF60A5FA,
                                parts = parsed.parts
                            )
                        )
                        proj.copy(
                            viewportMode = ViewportMode.MODE_3D,
                            tracks = TimelineEngine.normalizeTrackOrder(tracksWith3D),
                            clips = proj.clips + newClip
                        )
                    }
                    val partNote = if (parsed.parts.size > 1) " (${parsed.parts.size} parts — long-press > Expand Parts)" else ""
                    _uiState.update {
                        it.copy(
                            selectedClipIds = setOf(clipId),
                            activeInspectorTab = ActiveInspectorTab.OBJECT_3D,
                            statusToast = "Imported 3D ${parsed.format}$partNote"
                        )
                    }
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(statusToast = "3D import failed: ${err.message ?: "invalid file"}") }
                }
            }
        }
    }

    /**
     * Expands a single multi-part imported 3D model clip into individual nested/child tracks & clips
     * while preserving body/parent relationships so animating the body moves its wheels/parts and
     * animating each wheel spins around its own local hub pivot.
     */
    fun expand3DModelParts(clipId: String) {
        val currentProj = _uiState.value.project
        val parentClip = currentProj.clips.firstOrNull { it.id == clipId } ?: return
        val spec = parentClip.object3D ?: return
        if (spec.parts.size <= 1) {
            _uiState.update { it.copy(statusToast = "Model has only 1 part") }
            return
        }
        val rootPart = spec.parts.firstOrNull { it.parentPartId == null } ?: spec.parts.first()
        var createdCount = 0

        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val partIdToClipId = mutableMapOf<String, String>()
            partIdToClipId[rootPart.id] = parentClip.id
            var nextTracks = proj.tracks
            val newClips = mutableListOf<TimelineClip>()

            val updatedParent = parentClip.copy(
                name = "${parentClip.name} · ${rootPart.name}",
                partNodeId = rootPart.id,
                object3D = spec.copy(activePartFilterId = rootPart.id)
            )
            // First assign clip IDs to every non-root part so cross-part parenting works in any order
            val childParts = spec.parts.filter { it.id != rootPart.id }
            childParts.forEachIndexed { idx, part ->
                partIdToClipId[part.id] = "${parentClip.id}_part_${idx}_${part.id}"
            }
            childParts.forEach { part ->
                val newTrack = TimelineEngine.createTrackForCategory(
                    nextTracks,
                    TrackCategory.OBJECT_3D,
                    keepWhileEmpty = false
                ).copy(label = "${rootPart.name}/${part.name}".take(16))
                nextTracks = listOf(newTrack) + nextTracks
                val resolvedParentClipId = part.parentPartId?.let { partIdToClipId[it] } ?: parentClip.id
                val childClip = parentClip.copy(
                    id = partIdToClipId[part.id]!!,
                    name = part.name,
                    trackId = newTrack.id,
                    parentClipId = resolvedParentClipId,
                    modelParentClipId = parentClip.id,
                    partNodeId = part.id,
                    object3D = spec.copy(
                        colorHex = part.colorHex,
                        activePartFilterId = part.id
                    ),
                    transform = parentClip.transform.copy(
                        offsetX = 0f,
                        offsetY = 0f,
                        depthY = 0f,
                        posZ = 0f
                    )
                )
                newClips.add(childClip)
                createdCount++
            }
            proj.copy(
                tracks = TimelineEngine.normalizeTrackOrder(nextTracks),
                clips = proj.clips.map { if (it.id == parentClip.id) updatedParent else it } + newClips
            )
        }
        _uiState.update { it.copy(statusToast = "Expanded $createdCount child part tracks (parented to ${rootPart.name})") }
    }

    fun updateObject3DSpec(clipId: String, spec: Object3DSpec) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(object3D = spec) else it })
        }
    }

    fun updateExtrude3DSpec(clipId: String, spec: com.example.model.Extrude3DSpec) {
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "extrude3d_$clipId") { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(extrude3D = spec) else it })
        }
    }

    fun addCamera3DClip() {
        val playhead = _uiState.value.playheadMs
        val dur = 8000L
        val camCount = _uiState.value.project.clips.count { it.type == MediaType.CAMERA_3D } + 1
        val clipId = "cam3d_${System.currentTimeMillis()}"
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val (tracksWithCam, track) = ensureTrackForCategory(proj.tracks, TrackCategory.CAMERA, preferTop = true)
            val newCam = TimelineClip(
                id = clipId,
                assetId = clipId,
                name = "Camera $camCount",
                uriString = "",
                type = MediaType.CAMERA_3D,
                trackId = track.id,
                startTimeMs = playhead,
                durationMs = dur,
                sourceDurationMs = dur,
                sourceWidth = proj.width,
                sourceHeight = proj.height,
                camera3D = Camera3DSpec(fovDeg = 45f, focalLengthMm = 35f),
                transform = ClipTransform(offsetX = (camCount - 1) * 0.25f, depthY = 0f, posZ = 0.2f)
            )
            proj.copy(
                viewportMode = ViewportMode.MODE_3D,
                tracks = TimelineEngine.normalizeTrackOrder(tracksWithCam),
                clips = proj.clips + newCam
            )
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOf(clipId),
                activeInspectorTab = ActiveInspectorTab.CAMERA,
                statusToast = "Added Camera $camCount"
            )
        }
    }

    fun updateCamera3DSpec(clipId: String, spec: Camera3DSpec) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = false, fastMode = true, pruneEmpty = false, coalesceKey = "cam3d_$clipId") { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val localMs = (playhead - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                    val curSpec = clip.camera3D ?: Camera3DSpec()
                    // snapMs = 0L so moving playhead slightly and adjusting a slider creates a distinct keyframe
                    val nextSpec = com.example.engine.scene3d.MarkerCameraMath.upsertKeyframeAt(
                        spec = curSpec,
                        updatedValue = spec,
                        localMs = localMs,
                        snapMs = 0L
                    )
                    clip.copy(camera3D = nextSpec)
                }
            })
        }
    }

    fun deleteCameraKeyframeAt(clipId: String, timeOffsetMs: Long) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val cur = clip.camera3D ?: Camera3DSpec()
                    clip.copy(camera3D = com.example.engine.scene3d.MarkerCameraMath.deleteKeyframeAt(cur, timeOffsetMs))
                }
            })
        }
    }

    fun toggleCameraKeyframeAtPlayhead(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val localMs = (playhead - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                    val cur = clip.camera3D ?: Camera3DSpec()
                    clip.copy(camera3D = com.example.engine.scene3d.MarkerCameraMath.toggleKeyframeAt(cur, localMs))
                }
            })
        }
    }

    fun prevCameraKeyframe(clipId: String) {
        val st = _uiState.value
        val clip = st.project.clips.firstOrNull { it.id == clipId } ?: return
        val localMs = (st.playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val prev = (clip.camera3D?.keyframes ?: emptyList())
            .map { it.timeOffsetMs }
            .filter { it < localMs - 40L }
            .maxOrNull() ?: return
        seekTo(clip.startTimeMs + prev, fastMode = false)
    }

    fun nextCameraKeyframe(clipId: String) {
        val st = _uiState.value
        val clip = st.project.clips.firstOrNull { it.id == clipId } ?: return
        val localMs = (st.playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val next = (clip.camera3D?.keyframes ?: emptyList())
            .map { it.timeOffsetMs }
            .filter { it > localMs + 40L }
            .minOrNull() ?: return
        seekTo(clip.startTimeMs + next, fastMode = false)
    }

    /** Manually keyframe (or un-keyframe) [cameraClipId] as the project's live & exported active camera at the playhead. */
    fun toggleActiveCameraKeyframeAtPlayhead(cameraClipId: String, transitionMs: Long = 0L) {
        val st = _uiState.value
        val playhead = st.playheadMs
        val ease = if (transitionMs > 0L) KeyframeEase.SMOOTH else KeyframeEase.HOLD
        val camName = st.project.clips.firstOrNull { it.id == cameraClipId }?.name ?: "Camera"
        val existedSame = st.project.activeCameraKeyframes.any {
            kotlin.math.abs(it.timeMs - playhead) <= 80L && it.cameraClipId == cameraClipId
        }
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            val next = com.example.engine.scene3d.MarkerCameraMath.toggleActiveCameraKeyframe(
                kfs = proj.activeCameraKeyframes,
                timeMs = playhead,
                cameraClipId = cameraClipId,
                transitionMs = transitionMs,
                ease = ease
            )
            proj.copy(activeCameraKeyframes = next)
        }
        _uiState.update {
            it.copy(
                statusToast = if (existedSame) "Removed active camera keyframe" else "Set $camName active here"
            )
        }
    }

    fun deleteActiveCameraKeyframe(keyframeId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(activeCameraKeyframes = proj.activeCameraKeyframes.filterNot { it.id == keyframeId })
        }
        _uiState.update { it.copy(statusToast = "Removed active camera keyframe") }
    }

    fun prevActiveCameraSwitch() {
        val st = _uiState.value
        val target = com.example.engine.scene3d.MarkerCameraMath.prevCameraSwitchMs(
            timeMs = st.playheadMs,
            markers = st.project.markers,
            activeCameraKeyframes = st.project.activeCameraKeyframes
        ) ?: return
        seekTo(target, fastMode = false)
    }

    fun nextActiveCameraSwitch() {
        val st = _uiState.value
        val target = com.example.engine.scene3d.MarkerCameraMath.nextCameraSwitchMs(
            timeMs = st.playheadMs,
            markers = st.project.markers,
            activeCameraKeyframes = st.project.activeCameraKeyframes
        ) ?: return
        seekTo(target, fastMode = false)
    }

    fun jumpToCameraSwitchMs(timeMs: Long) {
        seekTo(timeMs, fastMode = false)
    }

    // ---- Blender-style unified 3D viewport navigation & 3D gizmo transforms ----

    fun orbitViewport3D(deltaX: Float, deltaY: Float) {
        _uiState.update { st ->
            val synced = if (!st.viewport3DCamera.useFreeOrbit) {
                val activeResolved = com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                    st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                )
                com.example.engine.scene3d.MarkerCameraMath.deriveViewportCameraState(activeResolved, st.viewport3DCamera)
            } else {
                st.viewport3DCamera
            }
            val nextYaw = ((synced.yawDeg - deltaX * 0.42f) % 360f + 360f) % 360f
            val nextPitch = (synced.pitchDeg + deltaY * 0.32f).coerceIn(-84f, 84f)
            // When in FLY mode, rotate IN-PLACE around the camera eye. Otherwise (ORBIT, etc.), orbit around target.
            val inPlaceLook = synced.gizmoMode == Viewport3DGizmoMode.FLY
            val nextCam = if (inPlaceLook) {
                val curResolved = com.example.engine.scene3d.MarkerCameraMath.resolveViewportCamera(
                    com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                        st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                    ),
                    synced
                )
                val eye = curResolved.eye
                val dist = synced.distance.coerceIn(0.4f, 40f)
                val yr = nextYaw * kotlin.math.PI / 180.0
                val pr = nextPitch * kotlin.math.PI / 180.0
                val newTarget = com.example.engine.scene3d.Vec3(
                    x = eye.x - (dist * kotlin.math.cos(pr) * kotlin.math.sin(yr)).toFloat(),
                    y = eye.y + (dist * kotlin.math.cos(pr) * kotlin.math.cos(yr)).toFloat(),
                    z = eye.z - (dist * kotlin.math.sin(pr)).toFloat()
                )
                synced.copy(
                    useFreeOrbit = true,
                    yawDeg = nextYaw,
                    pitchDeg = nextPitch,
                    targetX = newTarget.x,
                    targetY = newTarget.y,
                    targetZ = newTarget.z
                )
            } else {
                synced.copy(
                    useFreeOrbit = true,
                    yawDeg = nextYaw,
                    pitchDeg = nextPitch
                )
            }
            st.copy(viewport3DCamera = nextCam)
        }
        requestRenderFrame(computeScopes = false, fastMode = true)
    }

    fun panViewport3D(deltaX: Float, deltaY: Float) {
        _uiState.update { st ->
            val synced = if (!st.viewport3DCamera.useFreeOrbit) {
                val activeResolved = com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                    st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                )
                com.example.engine.scene3d.MarkerCameraMath.deriveViewportCameraState(activeResolved, st.viewport3DCamera)
            } else {
                st.viewport3DCamera
            }
            val cam = com.example.engine.scene3d.MarkerCameraMath.resolveViewportCamera(
                com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                    st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                ),
                synced
            )
            val scale = (synced.distance * 0.0028f).coerceIn(0.002f, 0.08f)
            val right = cam.right()
            val up = cam.up()
            val shift = right * (-deltaX * scale) + up * (deltaY * scale)
            st.copy(
                viewport3DCamera = synced.copy(
                    useFreeOrbit = true,
                    targetX = (synced.targetX + shift.x).coerceIn(-30f, 30f),
                    targetY = (synced.targetY + shift.y).coerceIn(-30f, 30f),
                    targetZ = (synced.targetZ + shift.z).coerceIn(-30f, 30f)
                )
            )
        }
        requestRenderFrame(computeScopes = false, fastMode = true)
    }

    fun dollyViewport3D(zoomFactor: Float) {
        if (zoomFactor <= 0f || !zoomFactor.isFinite()) return
        _uiState.update { st ->
            val synced = if (!st.viewport3DCamera.useFreeOrbit) {
                val activeResolved = com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                    st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                )
                com.example.engine.scene3d.MarkerCameraMath.deriveViewportCameraState(activeResolved, st.viewport3DCamera)
            } else {
                st.viewport3DCamera
            }
            val desiredDist = synced.distance / zoomFactor
            val minOrbitDist = 0.55f
            val nextCam = if (desiredDist < minOrbitDist) {
                // Continuous Blender dolly-through: push pivot forward along camera forward vector
                // so the camera flies smoothly toward/past objects instead of stopping or flipping!
                val cam = com.example.engine.scene3d.MarkerCameraMath.resolveViewportCamera(
                    com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                        st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                    ),
                    synced
                )
                val step = (synced.distance - desiredDist).coerceIn(0.05f, 3.0f)
                val forward = cam.forward()
                val newTarget = com.example.engine.scene3d.Vec3(
                    synced.targetX + forward.x * step,
                    synced.targetY + forward.y * step,
                    synced.targetZ + forward.z * step
                )
                synced.copy(
                    useFreeOrbit = true,
                    distance = minOrbitDist,
                    targetX = newTarget.x.coerceIn(-30f, 30f),
                    targetY = newTarget.y.coerceIn(-30f, 30f),
                    targetZ = newTarget.z.coerceIn(-30f, 30f)
                )
            } else {
                synced.copy(
                    useFreeOrbit = true,
                    distance = desiredDist.coerceIn(minOrbitDist, 55f)
                )
            }
            st.copy(viewport3DCamera = nextCam)
        }
        requestRenderFrame(computeScopes = false, fastMode = true)
    }

    fun snapViewport3DView(preset: Viewport3DViewPreset) {
        _uiState.update { st ->
            val cur = st.viewport3DCamera
            val next = when (preset) {
                Viewport3DViewPreset.CAMERA -> cur.copy(useFreeOrbit = false, gizmoMode = Viewport3DGizmoMode.ORBIT)
                Viewport3DViewPreset.FRONT -> cur.copy(useFreeOrbit = true, yawDeg = 0f, pitchDeg = 0f, rollDeg = 0f)
                Viewport3DViewPreset.RIGHT -> cur.copy(useFreeOrbit = true, yawDeg = 90f, pitchDeg = 0f, rollDeg = 0f)
                Viewport3DViewPreset.TOP -> cur.copy(useFreeOrbit = true, yawDeg = 0f, pitchDeg = 82f, rollDeg = 0f)
                Viewport3DViewPreset.ISO -> cur.copy(useFreeOrbit = true, yawDeg = 28f, pitchDeg = 22f, rollDeg = 0f, targetX = 0f, targetY = 0f, targetZ = 0f, distance = 5.4f)
            }
            st.copy(viewport3DCamera = next)
        }
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun toggleViewport3DFreeLook() {
        _uiState.update { st ->
            val cur = st.viewport3DCamera
            val next = if (!cur.useFreeOrbit) {
                val activeResolved = com.example.engine.scene3d.MarkerCameraMath.resolveAt(
                    st.playheadMs, st.project.clips, st.project.markers, st.project.activeCameraKeyframes
                )
                com.example.engine.scene3d.MarkerCameraMath.deriveViewportCameraState(activeResolved, cur)
            } else {
                cur.copy(useFreeOrbit = false)
            }
            st.copy(viewport3DCamera = next)
        }
        requestRenderFrame(computeScopes = false, fastMode = false)
    }

    fun setViewport3DGizmoMode(mode: Viewport3DGizmoMode) {
        _uiState.update { it.copy(viewport3DCamera = it.viewport3DCamera.copy(gizmoMode = mode)) }
    }

    fun setViewport3DAxisLock(axis: Viewport3DAxisLock) {
        _uiState.update { st ->
            val cur = st.viewport3DCamera
            val nextAxis = if (cur.axisLock == axis) Viewport3DAxisLock.NONE else axis
            st.copy(viewport3DCamera = cur.copy(axisLock = nextAxis))
        }
    }

    fun applyViewport3DObjectDelta(deltaX: Float, deltaY: Float) {
        val st = _uiState.value
        val clip = st.selectedClip ?: return
        val mode = st.viewport3DCamera.gizmoMode
        val axis = st.viewport3DCamera.axisLock
        val cur = TransformMath.evaluateAt(clip, st.playheadMs)
        val sens = 0.004f
        val next = when (mode) {
            Viewport3DGizmoMode.GRAB -> when (axis) {
                Viewport3DAxisLock.X -> cur.copy(offsetX = (cur.offsetX + deltaX * sens).coerceIn(-3f, 3f))
                Viewport3DAxisLock.Y -> cur.copy(depthY = (cur.depthY - deltaY * sens).coerceIn(-4f, 4f), zDepth = (cur.depthY - deltaY * sens).coerceIn(-4f, 4f))
                Viewport3DAxisLock.Z -> cur.copy(posZ = (cur.posZ - deltaY * sens).coerceIn(-3f, 3f))
                Viewport3DAxisLock.NONE -> cur.copy(
                    offsetX = (cur.offsetX + deltaX * sens).coerceIn(-3f, 3f),
                    posZ = (cur.posZ - deltaY * sens).coerceIn(-3f, 3f)
                )
            }
            Viewport3DGizmoMode.ROTATE -> when (axis) {
                Viewport3DAxisLock.X -> cur.copy(rotXDeg = (cur.rotXDeg + deltaY * 0.45f).coerceIn(-180f, 180f))
                Viewport3DAxisLock.Y -> cur.copy(rotYDeg = (cur.rotYDeg + deltaX * 0.45f).coerceIn(-180f, 180f))
                Viewport3DAxisLock.Z -> cur.copy(rotationDeg = (cur.rotationDeg + deltaX * 0.45f))
                Viewport3DAxisLock.NONE -> cur.copy(
                    rotationDeg = cur.rotationDeg + deltaX * 0.45f,
                    rotXDeg = (cur.rotXDeg + deltaY * 0.35f).coerceIn(-180f, 180f)
                )
            }
            Viewport3DGizmoMode.SCALE -> {
                val factor = (1f + (deltaX - deltaY) * 0.004f).coerceIn(0.85f, 1.15f)
                when (axis) {
                    Viewport3DAxisLock.X -> cur.copy(scaleX = (cur.scaleX * factor).coerceIn(0.1f, 5.0f))
                    Viewport3DAxisLock.Y -> cur.copy(scaleY = (cur.scaleY * factor).coerceIn(0.1f, 5.0f))
                    Viewport3DAxisLock.Z -> cur.copy(scaleZ = (cur.scaleZ * factor).coerceIn(0.1f, 5.0f))
                    Viewport3DAxisLock.NONE -> cur.copy(scale = (cur.scale * factor).coerceIn(0.1f, 5.0f))
                }
            }
            Viewport3DGizmoMode.ORBIT, Viewport3DGizmoMode.FLY, Viewport3DGizmoMode.PAN -> return
        }
        updateClipTransform(clip.id, next)
    }

    /** Selects an object inside the 3D viewport and opens its controls in the bottom timeline area. */
    fun selectObjectIn3DViewport(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        val tab = when (clip.type) {
            MediaType.OBJECT_3D -> ActiveInspectorTab.OBJECT_3D
            MediaType.CAMERA_3D -> ActiveInspectorTab.CAMERA
            else -> ActiveInspectorTab.TRANSFORM
        }
        _uiState.update {
            it.copy(
                selectedClipIds = setOf(clipId),
                activeInspectorTab = tab,
                showMediaSheet = false,
                isAgentMode = false
            )
        }
    }

    fun applyMotionPathTemplate(clipId: String, config: MotionPathTemplateConfig) {
        val (pts, shouldClose) = com.example.engine.scene3d.MotionPathMath.generateTemplate(config)
        val is3D = _uiState.value.project.effectiveViewportMode == ViewportMode.MODE_3D
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val existing = clip.motionPath ?: MotionPathSpec()
                    clip.copy(
                        motionPath = existing.copy(
                            enabled = true,
                            closed = shouldClose,
                            space3D = is3D || clip.type == MediaType.CAMERA_3D || clip.type == MediaType.OBJECT_3D,
                            points = pts
                        )
                    )
                }
            })
        }
        _uiState.update { it.copy(statusToast = "Applied ${config.type.label} path (${pts.size} points)") }
    }

    fun addMarkerAtPlayhead(label: String? = null, cameraClipId: String? = null) {
        val playhead = _uiState.value.playheadMs
        val count = _uiState.value.project.markers.size + 1
        val marker = TimelineMarker(
            timeMs = playhead,
            label = label ?: "M$count",
            cameraClipId = cameraClipId
        )
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(markers = (proj.markers + marker).sortedBy { it.timeMs })
        }
        _uiState.update { it.copy(editingMarkerId = marker.id, statusToast = "Added marker ${marker.label}") }
    }

    fun openMarkerEditor(markerId: String?) {
        _uiState.update { it.copy(editingMarkerId = markerId) }
    }

    fun updateMarker(marker: TimelineMarker) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(markers = proj.markers.map { if (it.id == marker.id) marker else it }.sortedBy { it.timeMs })
        }
    }

    fun deleteMarker(markerId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(markers = proj.markers.filterNot { it.id == markerId })
        }
        _uiState.update { it.copy(editingMarkerId = if (it.editingMarkerId == markerId) null else it.editingMarkerId, statusToast = "Marker deleted") }
    }

    fun jumpToMarker(markerId: String) {
        val marker = _uiState.value.project.markers.firstOrNull { it.id == markerId } ?: return
        seekTo(marker.timeMs, fastMode = false)
    }

    fun updateMotionPath(clipId: String, spec: MotionPathSpec) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(motionPath = spec) else it })
        }
    }

    fun addMotionPathPoint(clipId: String) {
        val playhead = _uiState.value.playheadMs
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val cur = TransformMath.evaluateAt(clip, playhead)
                    val existing = clip.motionPath ?: MotionPathSpec(enabled = true)
                    val nextPt = if (existing.points.isEmpty()) {
                        MotionPathPoint(x = cur.offsetX, y = cur.offsetY, z = cur.posZ)
                    } else {
                        val last = existing.points.last()
                        MotionPathPoint(x = (last.x + 0.18f).coerceIn(-0.9f, 0.9f), y = last.y, z = last.z)
                    }
                    clip.copy(motionPath = existing.copy(enabled = true, points = existing.points + nextPt))
                }
            })
        }
    }

    fun removeMotionPathPoint(clipId: String, pointId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val existing = clip.motionPath ?: return@map clip
                    val remaining = existing.points.filterNot { it.id == pointId }
                    clip.copy(motionPath = existing.copy(points = remaining, enabled = existing.enabled && remaining.size >= 2))
                }
            })
        }
    }

    fun clearMotionPath(clipId: String) {
        commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
            proj.copy(clips = proj.clips.map { if (it.id == clipId) it.copy(motionPath = MotionPathSpec(enabled = false)) else it })
        }
    }

    fun runGaussianSplatTracking(clipId: String) {
        val clip = _uiState.value.project.clips.firstOrNull { it.id == clipId } ?: return
        if (clip.type != MediaType.VIDEO) {
            _uiState.update { it.copy(statusToast = "Gaussian Splat tracking requires a video clip") }
            return
        }
        _uiState.update { it.copy(isProcessingAiTask = true, aiTaskMessage = "Tracking Gaussian Splats…") }
        viewModelScope.launch(Dispatchers.Default) {
            val result = com.example.engine.scene3d.GaussianSplatTracker.trackClipToGaussianSplats(
                context = appContext,
                clip = clip,
                sourceUri = clip.uriString,
                sampleCount = 12
            )
            withContext(Dispatchers.Main) {
                commitProjectMutation(recordUndo = true, pruneEmpty = false) { proj ->
                    val filtered = proj.splatClouds.filterNot { it.id == result.spec.id }
                    proj.copy(
                        viewportMode = ViewportMode.MODE_3D,
                        splatClouds = filtered + result.spec,
                        clips = proj.clips.map { if (it.id == clipId) it.copy(splatCloud = result.spec) else it }
                    )
                }
                _uiState.update {
                    it.copy(
                        isProcessingAiTask = false,
                        aiTaskMessage = null,
                        statusToast = "Tracked ${result.spec.pointCount} Gaussian Splats (${result.spec.keyframes.size} cam poses)"
                    )
                }
            }
        }
    }

    override fun onCleared() {
        renderChannel.close()
        val keepBackgroundRender = _uiState.value.isBackgroundRendering && activeRenderQueueJobId != null
        if (!keepBackgroundRender) {
            cancelExportFn?.invoke()
            activeRenderQueueJobId = null
            BackgroundRenderCoordinator.clearSession()
            BackgroundRenderService.stop(appContext)
        }
        ttsVoiceEngine.release()
        proxyBuilder.release()
        audioRecorder.cancel()
        audioEngine.releaseAll()
        layerEngine.releaseAll()
        MediaPipeline.releaseExactFrameGrabber()
        GpuPreviewCompositor.release()
        super.onCleared()
    }
}
