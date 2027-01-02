package com.example.ui.components

import com.example.engine.AudioInputDeviceOption
import com.example.engine.ThumbnailBitmapCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.HorizontalSplit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.engine.AudioWaveformExtractor
import com.example.engine.TimelineEngine
import com.example.engine.formatDurationShort
import com.example.engine.formatRulerTime
import com.example.engine.formatTimecode
import com.example.model.ActiveInspectorTab
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.ShapeType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeSmallStyle
import kotlin.math.abs
import kotlin.math.roundToInt

data class TimelineDropMetrics(
    val lanesBoundsInRoot: Rect = Rect.Zero,
    val horizontalScrollPx: Int = 0,
    val verticalScrollPx: Int = 0,
    val laneViewportWidthPx: Int = 600,
    val laneHeightPx: Float = 120f,
    val zoomPxPerSec: Float = 86f
) {
    fun hitTestDropSlot(rootOffset: Offset, trackCount: Int): Pair<Int, Long>? {
        if (lanesBoundsInRoot == Rect.Zero) return null
        val expanded = lanesBoundsInRoot.inflate(36f)
        if (!expanded.contains(rootOffset)) return null
        val localY = rootOffset.y - lanesBoundsInRoot.top
        val slotIndex = if (localY < 0f) -1 else ((localY + verticalScrollPx) / laneHeightPx.coerceAtLeast(20f)).toInt()
            .coerceIn(0, trackCount)
        val halfViewport = laneViewportWidthPx / 2f
        val contentX = (rootOffset.x - lanesBoundsInRoot.left) + horizontalScrollPx - halfViewport
        val timeMs = ((contentX / zoomPxPerSec.coerceAtLeast(10f)) * 1000f).toLong().coerceAtLeast(0L)
        return slotIndex to timeMs
    }
}

@Composable
fun MultiTrackTimeline(
    tracks: List<TimelineTrack>,
    clips: List<TimelineClip>,
    playheadMs: Long,
    totalDurationMs: Long,
    fps: Int,
    selectedClipIds: Set<String>,
    isMultiSelectMode: Boolean,
    contextMenuClipId: String?,
    activeInspectorTab: ActiveInspectorTab,
    zoomPxPerSec: Float,
    snapGuideMs: Long? = null,
    compactMode: Boolean = false,
    externalDragAsset: MediaAsset? = null,
    externalDropSlotIndex: Int? = null,
    onDropMetricsChanged: ((TimelineDropMetrics) -> Unit)? = null,
    onSeek: (Long) -> Unit,
    onSelectClip: (String?, Boolean) -> Unit,
    onToggleMultiSelectMode: () -> Unit,
    onToggleClipMultiSelect: (String) -> Unit,
    onLongPressClip: (String) -> Unit,
    onDismissContextMenu: () -> Unit,
    onDragSnapPreview: (String, Long) -> Unit = { _, _ -> },
    onClearDragSnapPreview: () -> Unit = {},
    onMoveClipWithTrack: (String, Long, Int) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onMoveClipTrack: (String, Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onToggleTrackVisible: (String) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    availableAudioInputs: List<AudioInputDeviceOption> = emptyList(),
    isRecordingAudio: Boolean = false,
    onToggleTrackArmRecord: (String) -> Unit = {},
    onSetTrackInputDevice: (String, Int?) -> Unit = { _, _ -> },
    onRefreshAudioInputs: () -> Unit = {},
    onAddTrackOfCategory: (TrackCategory) -> Unit = {},
    onRenameTrack: (String, String) -> Unit = { _, _ -> },
    onMoveTrackLayerUp: (String) -> Unit = {},
    onMoveTrackLayerDown: (String) -> Unit = {},
    onLinkTrackToMatte: (String, String?) -> Unit = { _, _ -> },
    onAddMediaClick: () -> Unit,
    onAddTextClick: () -> Unit,
    onAddCaptionClick: () -> Unit,
    onAddShapeClick: (ShapeType) -> Unit = {},
    onImportAudioClick: () -> Unit,
    onEditTextClick: (TimelineClip) -> Unit,
    onSplitClick: () -> Unit,
    onRippleDeleteClick: () -> Unit,
    onRippleThroughClick: (String) -> Unit = {},
    onDeleteThroughClick: (String) -> Unit = {},
    onOpenColorClick: () -> Unit,
    onOpenMasteringClick: () -> Unit = {},
    onOpenExportClick: () -> Unit,
    onOpenInspectorTab: (ActiveInspectorTab) -> Unit = {},
    onToggleKeyframeAtPlayhead: () -> Unit,
    onOpenEasePanel: (String) -> Unit = {},
    onResetTransform: () -> Unit,
    onCycleSpeedClick: () -> Unit,
    onToggleClipMuteClick: () -> Unit,
    onUnlinkClick: (String) -> Unit,
    onExtractAudioClick: (String) -> Unit = {},
    onMatchAudioClipClick: (String) -> Unit = {},
    hasCopiedEffects: Boolean = false,
    copiedEffectsIsAudio: Boolean? = null,
    onCopyEffectsClick: (String) -> Unit = {},
    onPasteEffectsClick: (String) -> Unit = {},
    onTranscribeClipClick: (String) -> Unit = {},
    onOpenAiToolsClick: (String) -> Unit = {},
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    easePanelClipId: String? = null,
    onSetKeyframeEase: (String, com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit = { _, _, _, _ -> },
    onCloseEasePanel: () -> Unit = {},
    markers: List<com.example.model.TimelineMarker> = emptyList(),
    onOpenMarker: (String) -> Unit = {},
    onExpand3DParts: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    val horizontalScroll = rememberScrollState()
    val verticalListState = rememberLazyListState()

    val headerWidth = 54.dp
    val headerWidthPx = with(density) { headerWidth.toPx() }
    var customLaneHeightDp by remember { mutableFloatStateOf(if (compactMode) 40f else 52f) }
    val laneHeight = customLaneHeightDp.dp
    val laneHeightPx = with(density) { laneHeight.toPx() }
    val liveLaneHeightDp by rememberUpdatedState(customLaneHeightDp)
    val timelineTotalMs = (totalDurationMs + 6000L).coerceAtLeast(15_000L)

    var laneViewportWidthPx by remember { mutableIntStateOf(600) }
    var lanesBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var internalDragHoverSlot by remember { mutableStateOf<Pair<Int, TrackCategory>?>(null) }
    var draggingClipId by remember { mutableStateOf<String?>(null) }
    var showHeaderTrackMenu by remember { mutableStateOf(false) }

    val halfViewportDp = with(density) { (laneViewportWidthPx / 2f).toDp() }
    val contentWidthDp = with(density) { ((timelineTotalMs / 1000f) * zoomPxPerSec).toDp().coerceAtLeast(400.dp) }
    var lastUserScrollMs by remember { mutableLongStateOf(0L) }
    val liveTotalDurationMs by rememberUpdatedState(totalDurationMs)
    val liveOnSeek by rememberUpdatedState(onSeek)
    val liveZoomPxPerSec by rememberUpdatedState(zoomPxPerSec)
    val livePlayheadMs by rememberUpdatedState(playheadMs)
    val liveOnDropMetricsChanged by rememberUpdatedState(onDropMetricsChanged)

    // Only notify drop-metrics listeners on layout/zoom changes or while dragging from Media Bin —
    // never on every playback auto-scroll pixel (which caused double full-screen recomposition).
    val isExternalDragging = externalDragAsset != null
    LaunchedEffect(
        lanesBoundsInRoot,
        laneViewportWidthPx,
        laneHeightPx,
        zoomPxPerSec,
        isExternalDragging,
        verticalListState.firstVisibleItemIndex,
        verticalListState.firstVisibleItemScrollOffset
    ) {
        val verticalScrollPx = ((verticalListState.firstVisibleItemIndex * laneHeightPx) +
            verticalListState.firstVisibleItemScrollOffset).roundToInt().coerceAtLeast(0)
        liveOnDropMetricsChanged?.invoke(
            TimelineDropMetrics(
                lanesBoundsInRoot = lanesBoundsInRoot,
                horizontalScrollPx = horizontalScroll.value,
                verticalScrollPx = verticalScrollPx,
                laneViewportWidthPx = laneViewportWidthPx,
                laneHeightPx = laneHeightPx,
                zoomPxPerSec = zoomPxPerSec
            )
        )
    }

    // Continuous user-scroll -> playhead seek (tracks fling/drag settle so auto-follow never fights back)
    LaunchedEffect(horizontalScroll) {
        snapshotFlow { horizontalScroll.isScrollInProgress to horizontalScroll.value }
            .collect { (scrolling, scrollPx) ->
                if (scrolling) {
                    lastUserScrollMs = System.currentTimeMillis()
                    val targetMs = ((scrollPx / liveZoomPxPerSec) * 1000f).toLong()
                        .coerceIn(0L, liveTotalDurationMs.coerceAtLeast(1000L))
                    liveOnSeek(targetMs)
                }
            }
    }

    // Single long-lived collector instead of restarting LaunchedEffect(playheadMs) 60-120x/sec.
    LaunchedEffect(horizontalScroll) {
        snapshotFlow { livePlayheadMs to liveZoomPxPerSec }
            .collect { (ph, zoom) ->
                val elapsedSinceUserScroll = System.currentTimeMillis() - lastUserScrollMs
                if (!horizontalScroll.isScrollInProgress && elapsedSinceUserScroll > 140L) {
                    val targetScrollPx = ((ph / 1000f) * zoom).roundToInt()
                    if (abs(horizontalScroll.value - targetScrollPx) > 2) {
                        horizontalScroll.scrollTo(targetScrollPx)
                    }
                }
            }
    }

    val selectedClips = remember(clips, selectedClipIds) {
        clips.filter { it.id in selectedClipIds }
    }

    val activeHoverSlot = externalDropSlotIndex ?: internalDragHoverSlot?.first
    val activeHoverCategory = when {
        externalDragAsset != null -> when (externalDragAsset.type) {
            MediaType.AUDIO -> TrackCategory.AUDIO
            MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
            MediaType.SHAPE -> TrackCategory.SHAPE
            MediaType.OBJECT_3D -> TrackCategory.OBJECT_3D
            MediaType.CAMERA_3D -> TrackCategory.CAMERA
            MediaType.IMAGE, MediaType.VIDEO -> TrackCategory.VIDEO
        }
        internalDragHoverSlot != null -> internalDragHoverSlot?.second
        else -> null
    }

    val halfViewportPx = laneViewportWidthPx / 2f
    val safeZoom = zoomPxPerSec.coerceAtLeast(10f)
    val rawVisibleStartMs = (((horizontalScroll.value - halfViewportPx) / safeZoom) * 1000f)
        .toLong()
        .coerceAtLeast(0L)
    val rawVisibleEndMs = ((((horizontalScroll.value + laneViewportWidthPx - halfViewportPx) / safeZoom) * 1000f) + 1200L)
        .toLong()
        .coerceAtLeast(rawVisibleStartMs + 2000L)
    // Bucket visible culling windows to 2 s steps so smooth playback scrolling does not re-filter
    // every track or rebuild ruler labels on every single pixel/frame.
    val visibleStartMs = ((rawVisibleStartMs / 2000L) * 2000L - 2000L).coerceAtLeast(0L)
    val visibleEndMs = ((rawVisibleEndMs + 3999L) / 2000L) * 2000L
    val clipsByTrack = remember(clips) {
        clips.groupBy { it.trackId }
    }
    val pinnedIds = remember(selectedClipIds, draggingClipId) {
        if (draggingClipId != null) selectedClipIds + draggingClipId!! else selectedClipIds
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.canvas)
            .pointerInput(Unit) {
                detectTapGestures { onSelectClip(null, false) }
            }
    ) {
        // Timeline Ruler + Tracks Area with Fixed Center Playhead
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var prevDist = 0f
                        var prevDx = 0f
                        var prevDy = 0f
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val p0 = pressed[0].position
                                val p1 = pressed[1].position
                                val dx = abs(p1.x - p0.x)
                                val dy = abs(p1.y - p0.y)
                                val dist = (p0 - p1).getDistance().coerceAtLeast(8f)
                                if (prevDist > 0f) {
                                    val dXChange = abs(dx - prevDx)
                                    val dYChange = abs(dy - prevDy)
                                    if (prevDy > 14f && dYChange > 2.0f && dYChange >= dXChange * 0.85f) {
                                        val vFactor = (dy / prevDy).coerceIn(0.86f, 1.16f)
                                        customLaneHeightDp = (liveLaneHeightDp * vFactor).coerceIn(36f, 112f)
                                    }
                                    if (prevDx > 14f && dXChange > 2.0f && dXChange >= dYChange * 0.65f) {
                                        val hFactor = (dist / prevDist).coerceIn(0.84f, 1.18f)
                                        val nextZoom = (liveZoomPxPerSec * hFactor).coerceIn(12f, 360f)
                                        onZoomChange(nextZoom)
                                    } else if (prevDx <= 14f && prevDy <= 14f && abs(dist - prevDist) > 1.5f) {
                                        val factor = (dist / prevDist).coerceIn(0.84f, 1.18f)
                                        val nextZoom = (liveZoomPxPerSec * factor).coerceIn(12f, 360f)
                                        onZoomChange(nextZoom)
                                    }
                                }
                                prevDist = dist
                                prevDx = dx
                                prevDy = dy
                                event.changes.forEach { it.consume() }
                            } else {
                                prevDist = 0f
                                prevDx = 0f
                                prevDy = 0f
                            }
                        }
                    }
                }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Ruler Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(colors.canvas)
                ) {
                    Box(
                        modifier = Modifier
                            .width(headerWidth)
                            .fillMaxHeight()
                            .background(colors.canvas),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$fps fps",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onSizeChanged { laneViewportWidthPx = it.width }
                            .horizontalScroll(horizontalScroll)
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            Spacer(modifier = Modifier.width(halfViewportDp))
                            Box(
                                modifier = Modifier
                                    .width(contentWidthDp)
                                    .fillMaxHeight()
                                    .pointerInput(zoomPxPerSec, totalDurationMs) {
                                        detectTapGestures { offset ->
                                            val targetMs = ((offset.x / zoomPxPerSec) * 1000f).toLong()
                                                .coerceIn(0L, totalDurationMs.coerceAtLeast(1000L))
                                            onSeek(targetMs)
                                        }
                                    }
                            ) {
                                val stepSec = when {
                                    zoomPxPerSec < 22f -> 10
                                    zoomPxPerSec < 40f -> 5
                                    zoomPxPerSec < 64f -> 2
                                    else -> 1
                                }
                                val totalSec = (timelineTotalMs / 1000L).toInt()
                                val firstVisibleSec = ((visibleStartMs / 1000L).toInt() - stepSec).coerceIn(0, totalSec)
                                val lastVisibleSec = ((visibleEndMs / 1000L).toInt() + stepSec).coerceIn(firstVisibleSec, totalSec)
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    for (s in firstVisibleSec..lastVisibleSec) {
                                        val x = s * zoomPxPerSec
                                        val isMajor = s % stepSec == 0
                                        if (!isMajor && zoomPxPerSec < 28f) continue
                                        drawLine(
                                            color = if (isMajor) colors.textMuted else colors.border,
                                            start = Offset(x, size.height - if (isMajor) 8.dp.toPx() else 4.dp.toPx()),
                                            end = Offset(x, size.height),
                                            strokeWidth = 1.dp.toPx()
                                        )
                                    }
                                }
                                val labelStartSec = (firstVisibleSec / stepSec) * stepSec
                                for (s in labelStartSec..lastVisibleSec step stepSec) {
                                    val xDp = with(density) { (s * zoomPxPerSec).toDp() }
                                    Text(
                                        text = formatRulerTime(s * 1000L),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted,
                                        modifier = Modifier.offset(x = xDp + 2.dp, y = 2.dp)
                                    )
                                }
                                // Clickable Timeline Marker Pins (for notes & camera programming)
                                markers.forEach { marker ->
                                    val mxDp = with(density) { ((marker.timeMs / 1000f) * zoomPxPerSec).toDp() }
                                    Box(
                                        modifier = Modifier
                                            .offset(x = mxDp - 10.dp, y = 0.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(marker.colorHex))
                                            .clickable { onOpenMarker(marker.id) }
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                            .testTag("timeline_marker_${marker.id}")
                                    ) {
                                        Text(
                                            text = marker.label.take(6),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.Black,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(halfViewportDp))
                        }
                    }
                }

                // Hover Drop Banner when dragging clip or Media Bin item above all tracks
                if (activeHoverSlot != null && activeHoverSlot < 0 && activeHoverCategory != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = headerWidth, end = 8.dp, bottom = 3.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentContainer)
                            .border(1.dp, colors.accent, RoundedCornerShape(6.dp))
                            .padding(vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ Drop to create new ${activeHoverCategory.name.lowercase().replaceFirstChar { it.uppercase() }} track",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent
                        )
                    }
                }

                // Tracks Virtualized Scroll Area (LazyColumn keeps only visible track rows composed for 40+ track projects;
                // single horizontal scrollable gesture covers the entire lanes + empty space so scrubbing works from anywhere.)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .scrollable(
                            state = horizontalScroll,
                            orientation = Orientation.Horizontal,
                            reverseDirection = true
                        )
                        .onGloballyPositioned { coords ->
                            val rect = coords.boundsInRoot()
                            lanesBoundsInRoot = Rect(
                                left = rect.left + headerWidthPx,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom
                            )
                        }
                ) {
                    val snapXDp = snapGuideMs?.let { with(density) { ((it / 1000f) * zoomPxPerSec).toDp() } }
                    LazyColumn(
                        state = verticalListState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = tracks,
                            key = { _, track -> track.id }
                        ) { trackIdx, track ->
                            val allTrackClips = clipsByTrack[track.id].orEmpty()
                            val trackClips = remember(allTrackClips, visibleStartMs, visibleEndMs, pinnedIds) {
                                TimelineEngine.filterVisibleTrackClips(
                                    trackClips = allTrackClips,
                                    windowStartMs = visibleStartMs,
                                    windowEndMs = visibleEndMs,
                                    pinnedClipIds = pinnedIds
                                )
                            }
                            val trackHasDraggingClip = allTrackClips.any { it.id == draggingClipId }
                            val isHoverTarget = activeHoverSlot == trackIdx
                            val willSpawnNewTrack = isHoverTarget &&
                                activeHoverCategory != null &&
                                track.category != activeHoverCategory
                            val canMoveUp = trackIdx > 0 && tracks[trackIdx - 1].isAudio == track.isAudio
                            val canMoveDown = trackIdx < tracks.lastIndex && tracks[trackIdx + 1].isAudio == track.isAudio

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(if (trackHasDraggingClip) 40f else 0f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(headerWidth)
                                        .background(colors.canvas)
                                ) {
                                    TrackHeaderCell(
                                        track = track,
                                        height = laneHeight,
                                        canMoveUp = canMoveUp,
                                        canMoveDown = canMoveDown,
                                        onToggleLock = { onToggleTrackLock(track.id) },
                                        onToggleVisible = { onToggleTrackVisible(track.id) },
                                        onToggleMute = { onToggleTrackMute(track.id) },
                                        availableAudioInputs = availableAudioInputs,
                                        isRecordingAudio = isRecordingAudio,
                                        onToggleArmRecord = { onToggleTrackArmRecord(track.id) },
                                        onSetInputDevice = { devId -> onSetTrackInputDevice(track.id, devId) },
                                        onRefreshAudioInputs = onRefreshAudioInputs,
                                        onRenameTrack = { newName -> onRenameTrack(track.id, newName) },
                                        onMoveLayerUp = { onMoveTrackLayerUp(track.id) },
                                        onMoveLayerDown = { onMoveTrackLayerDown(track.id) },
                                        onAddTrackOfCategory = { onAddTrackOfCategory(track.category) },
                                        availableLinkTargets = tracks.filter { !it.isAudio && it.id != track.id },
                                        onLinkTrackToMatte = { targetId -> onLinkTrackToMatte(track.id, targetId) }
                                    )
                                }

                                // Track Lane synced via layout-phase offset to single ruler ScrollState (zero competing scrollables)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(laneHeight)
                                        .then(if (trackHasDraggingClip) Modifier else Modifier.clipToBounds())
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .wrapContentWidth(align = Alignment.Start, unbounded = true)
                                            .height(laneHeight)
                                            .offset { IntOffset(-horizontalScroll.value, 0) }
                                    ) {
                                        Spacer(modifier = Modifier.width(halfViewportDp))
                                        Box(
                                            modifier = Modifier
                                                .width(contentWidthDp)
                                                .height(laneHeight)
                                                .padding(vertical = 2.dp)
                                                .background(
                                                    color = if (isHoverTarget) colors.accentContainer.copy(alpha = 0.25f) else colors.panel,
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .border(
                                                    width = if (isHoverTarget) 1.4.dp else 0.5.dp,
                                                    color = if (isHoverTarget) colors.accent else colors.borderSubtle,
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .pointerInput(track.id) {
                                                    detectTapGestures { onSelectClip(null, false) }
                                                }
                                        ) {
                                            if (willSpawnNewTrack && activeHoverCategory != null) {
                                                Text(
                                                    text = "+ New ${activeHoverCategory.prefix} track",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.accent,
                                                    modifier = Modifier
                                                        .align(Alignment.CenterStart)
                                                        .padding(start = 10.dp)
                                                )
                                            }
                                            val nextClipStartById = remember(allTrackClips) {
                                                buildMap {
                                                    for (idx in 0 until allTrackClips.size - 1) {
                                                        put(allTrackClips[idx].id, allTrackClips[idx + 1].startTimeMs)
                                                    }
                                                }
                                            }
                                            trackClips.forEach { clip ->
                                                androidx.compose.runtime.key(clip.id) {
                                                    val menuOpen = clip.id == contextMenuClipId
                                                    TimelineClipBlock(
                                                        clip = clip,
                                                        nextClipStartMs = nextClipStartById[clip.id],
                                                        trackLabel = track.label,
                                                        trackIndex = trackIdx,
                                                        totalTracks = tracks.size,
                                                        isSelected = clip.id in selectedClipIds,
                                                        isMultiSelected = selectedClipIds.size > 1 && clip.id in selectedClipIds,
                                                        showContextMenu = menuOpen,
                                                        isLocked = track.isLocked,
                                                        isTrackMuted = track.isMuted,
                                                        zoomPxPerSec = zoomPxPerSec,
                                                        laneHeight = laneHeight - 4.dp,
                                                        laneHeightPx = laneHeightPx,
                                                        onSelect = { onSelectClip(clip.id, false) },
                                                        onLongPress = { onLongPressClip(clip.id) },
                                                        onDismissMenu = onDismissContextMenu,
                                                        onToggleMultiSelect = { onToggleClipMultiSelect(clip.id) },
                                                        onSplit = onSplitClick,
                                                        onRippleDelete = onRippleDeleteClick,
                                                        onRippleThrough = { onRippleThroughClick(clip.id) },
                                                        onDeleteThrough = { onDeleteThroughClick(clip.id) },
                                                        onDelete = onDeleteClick,
                                                        onDuplicate = onDuplicateClick,
                                                        onEffects = {
                                                            onDismissContextMenu()
                                                            onSelectClip(clip.id, false)
                                                            onOpenInspectorTab(
                                                                if (clip.type == MediaType.AUDIO) ActiveInspectorTab.AUDIO_MIX
                                                                else ActiveInspectorTab.EFFECTS
                                                            )
                                                        },
                                                        onOpenTransition = {
                                                            onSelectClip(clip.id, false)
                                                            onOpenInspectorTab(ActiveInspectorTab.TRANSITION)
                                                        },
                                                        onColor = onOpenColorClick,
                                                        onToggleKeyframe = onToggleKeyframeAtPlayhead,
                                                        onOpenEase = { onOpenEasePanel(clip.id) },
                                                        playheadMs = if (menuOpen) playheadMs else 0L,
                                                        onMoveTrackUp = { onMoveClipTrack(clip.id, -1) },
                                                        onMoveTrackDown = { onMoveClipTrack(clip.id, 1) },
                                                        onUnlink = { onUnlinkClick(clip.id) },
                                                        onExtractAudio = {
                                                            onDismissContextMenu()
                                                            onExtractAudioClick(clip.id)
                                                        },
                                                        onToggleMute = {
                                                            onDismissContextMenu()
                                                            onSelectClip(clip.id, false)
                                                            onToggleClipMuteClick()
                                                        },
                                                        onOpenAudioMix = {
                                                            onDismissContextMenu()
                                                            onSelectClip(clip.id, false)
                                                            onOpenInspectorTab(ActiveInspectorTab.AUDIO_MIX)
                                                        },
                                                        onMatchAudio = {
                                                            onDismissContextMenu()
                                                            onMatchAudioClipClick(clip.id)
                                                        },
                                                        hasCopiedEffects = hasCopiedEffects,
                                                        copiedEffectsIsAudio = copiedEffectsIsAudio,
                                                        onCopyEffects = {
                                                            onDismissContextMenu()
                                                            onCopyEffectsClick(clip.id)
                                                        },
                                                        onPasteEffects = {
                                                            onDismissContextMenu()
                                                            onPasteEffectsClick(clip.id)
                                                        },
                                                        onResetTransform = onResetTransform,
                                                        onDragStateChange = { active ->
                                                            draggingClipId = if (active) clip.id else null
                                                            if (!active) onClearDragSnapPreview()
                                                        },
                                                        onDragSnapPreview = onDragSnapPreview,
                                                        onDragHoverChange = { hover -> internalDragHoverSlot = hover },
                                                        onCommitMove = onMoveClipWithTrack,
                                                        onTrimDelta = { dStart, dEnd -> onTrimClip(clip.id, dStart, dEnd) },
                                                        onTrimEnd = onClearDragSnapPreview,
                                                        onExpand3DParts = { onExpand3DParts(clip.id) }
                                                    )
                                                }
                                            }
                                            if (snapXDp != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .zIndex(45f)
                                                        .offset(x = snapXDp)
                                                        .width(1.6.dp)
                                                        .fillMaxHeight()
                                                        .background(Color(0xFF22D3EE))
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(halfViewportDp))
                                    }
                                }
                            }
                        }

                        if (!compactMode) {
                            item(key = "add_track_footer") {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .width(headerWidth)
                                            .background(colors.canvas)
                                            .padding(horizontal = 4.dp, vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.card)
                                                .border(0.6.dp, colors.border, RoundedCornerShape(6.dp))
                                                .clickable { showHeaderTrackMenu = true }
                                                .padding(vertical = 5.dp)
                                                .testTag("timeline_header_add_track"),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Add Track",
                                                tint = colors.accent,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Track",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.accent
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showHeaderTrackMenu,
                                            onDismissRequest = { showHeaderTrackMenu = false },
                                            containerColor = colors.panel
                                        ) {
                                            TrackCategory.entries.forEach { cat ->
                                                DropdownMenuItem(
                                                    text = { Text("${cat.prefix} · ${cat.displayName}", color = colors.textPrimary) },
                                                    onClick = {
                                                        showHeaderTrackMenu = false
                                                        onAddTrackOfCategory(cat)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    Spacer(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                onSelectClip(null, false)
                                            }
                                    )
                                }
                            }
                        }

                        item(key = "empty_timeline_bottom_area") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        onSelectClip(null, false)
                                    }
                                    .testTag("timeline_empty_bottom_space")
                            )
                        }
                    }
                }
            }

            // FIXED CENTER PLAYHEAD LINE + TOP TIMECODE PILL
            val centerOffsetX = with(density) { headerWidth + (laneViewportWidthPx / 2f).toDp() }
            Column(
                modifier = Modifier
                    .offset(x = centerOffsetX - 32.dp)
                    .width(64.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accent)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatTimecode(playheadMs, fps),
                        style = TimecodeSmallStyle,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .background(colors.accent)
                )
            }
        }

        // Keyframe ease panel: shown when a clip's Ease was invoked from its context menu.
        // It lives in the timeline's bottom panel area, above the contextual toolbar.
        val easeClip = easePanelClipId?.let { id -> clips.firstOrNull { it.id == id } }
        if (easeClip != null) {
            KeyframeEasePanel(
                clip = easeClip,
                playheadMs = playheadMs,
                onApplyEase = { ease, curve, bezier ->
                    onSetKeyframeEase(easeClip.id, ease, curve, bezier)
                },
                onClose = onCloseEasePanel
            )
        }

        // Contextual toolbar now lives directly below EditorTopBar in EditorScreen (toggled by top bar button).
    }
}

@Composable
private fun TrackHeaderCell(
    track: TimelineTrack,
    height: androidx.compose.ui.unit.Dp,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onToggleLock: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleMute: () -> Unit,
    availableAudioInputs: List<AudioInputDeviceOption> = emptyList(),
    isRecordingAudio: Boolean = false,
    onToggleArmRecord: () -> Unit = {},
    onSetInputDevice: (Int?) -> Unit = {},
    onRefreshAudioInputs: () -> Unit = {},
    onRenameTrack: (String) -> Unit = {},
    onMoveLayerUp: () -> Unit = {},
    onMoveLayerDown: () -> Unit = {},
    onAddTrackOfCategory: () -> Unit = {},
    availableLinkTargets: List<TimelineTrack> = emptyList(),
    onLinkTrackToMatte: (String?) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    var showMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    val trackTint = when (track.category) {
        TrackCategory.AUDIO -> colors.audioGreen
        TrackCategory.TEXT -> colors.textPurple
        TrackCategory.SHAPE -> colors.accent
        TrackCategory.OBJECT_3D -> Color(0xFF60A5FA)
        TrackCategory.CAMERA -> Color(0xFFFBBF24)
        TrackCategory.VIDEO -> colors.clipBlue
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clickable {
                if (track.isAudio) onRefreshAudioInputs()
                showMenu = true
            }
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("track_header_${track.id}"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = track.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (track.isAudio && track.isArmedForRecord) colors.error else trackTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val isLinkedMatte = track.isMaskLayerTrack || track.linkedMatteTrackId != null
            val isArmed = track.isAudio && track.isArmedForRecord
            val hasAlertState = isArmed || track.isLocked || (!track.isAudio && !track.isVisible) || (track.isAudio && track.isMuted) || isLinkedMatte
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        when {
                            isArmed && isRecordingAudio -> colors.error.copy(alpha = 0.28f)
                            isArmed -> colors.error.copy(alpha = 0.16f)
                            hasAlertState -> colors.accent.copy(alpha = 0.14f)
                            else -> colors.card
                        }
                    )
                    .clickable {
                        if (track.isAudio) onRefreshAudioInputs()
                        showMenu = true
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("track_options_switch_${track.id}"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = when {
                            isArmed -> Icons.Rounded.FiberManualRecord
                            isLinkedMatte -> Icons.Rounded.Layers
                            else -> Icons.Rounded.Tune
                        },
                        contentDescription = if (isArmed) {
                            "Armed for recording: ${track.label}"
                        } else {
                            "Track options for ${track.label}"
                        },
                        tint = when {
                            isArmed -> colors.error
                            hasAlertState -> colors.accent
                            else -> colors.textSecondary
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    if (isArmed && track.inputDeviceId != null) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Custom microphone selected",
                            tint = colors.error,
                            modifier = Modifier.size(10.dp)
                        )
                    } else if (hasAlertState && !isArmed) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        track.isLocked -> colors.accent
                                        track.isMaskLayerTrack -> colors.clipBlue
                                        track.linkedMatteTrackId != null -> colors.accent
                                        else -> colors.error
                                    }
                                )
                        )
                    }
                }
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
            containerColor = colors.panel
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (track.isLocked) "Unlock Track" else "Lock Track",
                        color = if (track.isLocked) colors.accent else colors.textPrimary
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (track.isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (track.isLocked) colors.accent else colors.textSecondary
                    )
                },
                onClick = {
                    showMenu = false
                    onToggleLock()
                },
                modifier = Modifier.testTag("track_lock_${track.id}")
            )
            if (track.isAudio) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (track.isMuted) "Unmute Track" else "Mute Track",
                            color = if (track.isMuted) colors.error else colors.textPrimary
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (track.isMuted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = null,
                            tint = if (track.isMuted) colors.error else colors.textSecondary
                        )
                    },
                    onClick = {
                        showMenu = false
                        onToggleMute()
                    },
                    modifier = Modifier.testTag("track_mute_${track.id}")
                )
                HorizontalDivider(color = colors.borderSubtle)
                DropdownMenuItem(
                    text = {
                        Text(
                            if (track.isArmedForRecord) "Disarm Recording" else "Arm for Recording",
                            color = if (track.isArmedForRecord) colors.error else colors.textPrimary,
                            fontWeight = if (track.isArmedForRecord) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FiberManualRecord,
                            contentDescription = null,
                            tint = if (track.isArmedForRecord) colors.error else colors.textSecondary
                        )
                    },
                    onClick = {
                        showMenu = false
                        onRefreshAudioInputs()
                        onToggleArmRecord()
                    },
                    modifier = Modifier.testTag("track_arm_record_${track.id}")
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            "Input Mic",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    },
                    onClick = {},
                    enabled = false
                )
                val micOptions = availableAudioInputs.ifEmpty {
                    listOf(AudioInputDeviceOption(id = null, label = "System Default", typeLabel = "Default", isExternal = false))
                }
                micOptions.forEach { opt ->
                    val isSelected = track.inputDeviceId == opt.id
                    val scopeBadge = when {
                        opt.id == null -> "AUTO"
                        opt.isExternal -> "EXT"
                        else -> "INT"
                    }
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = opt.label,
                                    color = if (isSelected) colors.accent else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Text(
                                    text = scopeBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (opt.isExternal) colors.accent else colors.textMuted,
                                    fontSize = 9.sp
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.Check else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (isSelected) colors.accent else colors.textSecondary
                            )
                        },
                        onClick = {
                            showMenu = false
                            onSetInputDevice(opt.id)
                        },
                        modifier = Modifier.testTag("track_input_mic_${track.id}_${opt.id ?: "default"}")
                    )
                }
                DropdownMenuItem(
                    text = { Text("Refresh Mics", color = colors.textSecondary) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = colors.textSecondary
                        )
                    },
                    onClick = { onRefreshAudioInputs() },
                    modifier = Modifier.testTag("track_refresh_mics_${track.id}")
                )
            } else {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (track.isVisible) "Hide Track" else "Show Track",
                            color = if (!track.isVisible) colors.error else colors.textPrimary
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (track.isVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = if (!track.isVisible) colors.error else colors.textSecondary
                        )
                    },
                    onClick = {
                        showMenu = false
                        onToggleVisible()
                    },
                    modifier = Modifier.testTag("track_visible_${track.id}")
                )
            }
            HorizontalDivider(color = colors.borderSubtle)
            DropdownMenuItem(
                text = { Text("Rename Track", color = colors.textPrimary) },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.accent) },
                onClick = {
                    showMenu = false
                    showRenameDialog = true
                },
                modifier = Modifier.testTag("track_menu_rename_${track.id}")
            )
            if (canMoveUp) {
                DropdownMenuItem(
                    text = { Text("Move Layer Up", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = colors.textSecondary) },
                    onClick = {
                        showMenu = false
                        onMoveLayerUp()
                    },
                    modifier = Modifier.testTag("track_menu_move_up_${track.id}")
                )
            }
            if (canMoveDown) {
                DropdownMenuItem(
                    text = { Text("Move Layer Down", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = colors.textSecondary) },
                    onClick = {
                        showMenu = false
                        onMoveLayerDown()
                    },
                    modifier = Modifier.testTag("track_menu_move_down_${track.id}")
                )
            }
            if (!track.isAudio) {
                HorizontalDivider(color = colors.borderSubtle)
                if (track.linkedMatteTrackId != null) {
                    DropdownMenuItem(
                        text = { Text("Unlink Mask Layer", color = colors.textPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = colors.error) },
                        onClick = {
                            showMenu = false
                            onLinkTrackToMatte(null)
                        },
                        modifier = Modifier.testTag("track_menu_unlink_matte_${track.id}")
                    )
                } else {
                    availableLinkTargets.take(4).forEach { target ->
                        DropdownMenuItem(
                            text = { Text("Link to ${target.label}", color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = colors.clipBlue) },
                            onClick = {
                                showMenu = false
                                onLinkTrackToMatte(target.id)
                            },
                            modifier = Modifier.testTag("track_menu_link_matte_${track.id}_${target.id}")
                        )
                    }
                }
            }
            DropdownMenuItem(
                text = { Text("Add ${track.category.prefix} Track", color = trackTint) },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = trackTint) },
                onClick = {
                    showMenu = false
                    onAddTrackOfCategory()
                },
                modifier = Modifier.testTag("track_menu_add_${track.id}")
            )
        }
    }

    if (showRenameDialog) {
        var draftName by remember(track.id, showRenameDialog) { mutableStateOf(track.label) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = colors.panel,
            title = { Text("Rename Track", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("track_rename_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = draftName.trim()
                        if (trimmed.isNotEmpty()) onRenameTrack(trimmed)
                        showRenameDialog = false
                    },
                    enabled = draftName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("track_rename_confirm")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineClipBlock(
    clip: TimelineClip,
    nextClipStartMs: Long?,
    trackLabel: String = "",
    trackIndex: Int,
    totalTracks: Int,
    isSelected: Boolean,
    isMultiSelected: Boolean,
    showContextMenu: Boolean,
    isLocked: Boolean,
    isTrackMuted: Boolean,
    zoomPxPerSec: Float,
    laneHeight: androidx.compose.ui.unit.Dp,
    laneHeightPx: Float,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    onSplit: () -> Unit,
    onRippleDelete: () -> Unit,
    onRippleThrough: () -> Unit = {},
    onDeleteThrough: () -> Unit = {},
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onEffects: () -> Unit,
    onOpenTransition: () -> Unit,
    onColor: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onOpenEase: () -> Unit = {},
    playheadMs: Long = 0L,
    onMoveTrackUp: () -> Unit,
    onMoveTrackDown: () -> Unit,
    onUnlink: () -> Unit,
    onExtractAudio: () -> Unit = {},
    onToggleMute: () -> Unit = {},
    onOpenAudioMix: () -> Unit = {},
    onMatchAudio: () -> Unit,
    hasCopiedEffects: Boolean = false,
    copiedEffectsIsAudio: Boolean? = null,
    onCopyEffects: () -> Unit = {},
    onPasteEffects: () -> Unit = {},
    onResetTransform: () -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    onDragSnapPreview: (String, Long) -> Unit,
    onDragHoverChange: (Pair<Int, TrackCategory>?) -> Unit,
    onCommitMove: (String, Long, Int) -> Unit,
    onTrimDelta: (Long, Long) -> Unit,
    onTrimEnd: () -> Unit = {},
    onExpand3DParts: () -> Unit = {}
) {
    val colors = LocalGradenColors.current
    val density = LocalDensity.current
    val barLayout = remember(clip.startTimeMs, clip.durationMs, nextClipStartMs, zoomPxPerSec, density) {
        with(density) {
            TimelineEngine.computeClipBarLayout(
                clipStartMs = clip.startTimeMs,
                clipDurationMs = clip.durationMs,
                nextClipOnTrackStartMs = nextClipStartMs,
                zoomPxPerSec = zoomPxPerSec,
                minWidthPx = 6.dp.toPx(),
                trimHandleFullWidthPx = 14.dp.toPx(),
                trimHandleShowThresholdPx = 30.dp.toPx(),
                titleShowThresholdPx = 24.dp.toPx(),
                durationShowThresholdPx = 76.dp.toPx()
            )
        }
    }
    val startPx = barLayout.startPx
    val widthDp = with(density) { barLayout.widthPx.toDp() }
    val trimHandleDp = with(density) { barLayout.trimHandleWidthPx.toDp() }
    val trimEdgeGuardPx = if (barLayout.showTrimHandles) barLayout.trimHandleWidthPx else 0f

    // Live state wrappers so pointerInput never captures stale clip positions or callbacks!
    val liveClip by rememberUpdatedState(clip)
    val liveIsSelected by rememberUpdatedState(isSelected)
    val liveTrackIndex by rememberUpdatedState(trackIndex)
    val liveTotalTracks by rememberUpdatedState(totalTracks)
    val liveZoom by rememberUpdatedState(zoomPxPerSec)
    val liveIsLocked by rememberUpdatedState(isLocked)
    val liveLaneHeightPx by rememberUpdatedState(laneHeightPx)
    val liveOnCommitMove by rememberUpdatedState(onCommitMove)
    val liveOnTrimDelta by rememberUpdatedState(onTrimDelta)
    val liveOnTrimEnd by rememberUpdatedState(onTrimEnd)
    val liveOnSelect by rememberUpdatedState(onSelect)
    val liveOnLongPress by rememberUpdatedState(onLongPress)
    val liveOnDismissMenu by rememberUpdatedState(onDismissMenu)
    val liveShowContextMenu by rememberUpdatedState(showContextMenu)
    val liveOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val liveOnDragSnapPreview by rememberUpdatedState(onDragSnapPreview)
    val liveOnDragHover by rememberUpdatedState(onDragHoverChange)

    var isDragging by remember { mutableStateOf(false) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    val borderColor = when {
        isDragging -> Color.White
        isSelected -> colors.accent
        clip.type == MediaType.AUDIO -> colors.audioGreen
        clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION -> colors.textPurple
        clip.type == MediaType.SHAPE -> colors.accent.copy(alpha = 0.7f)
        clip.type == MediaType.OBJECT_3D -> Color(0xFF60A5FA)
        clip.type == MediaType.CAMERA_3D -> Color(0xFFFBBF24)
        else -> colors.clipBlue
    }

    val containerColor = when (clip.type) {
        MediaType.AUDIO -> colors.audioGreenContainer
        MediaType.TEXT, MediaType.CAPTION -> colors.cardHigh
        MediaType.SHAPE -> colors.accentContainer
        MediaType.OBJECT_3D -> Color(0xFF1E3A5F)
        MediaType.CAMERA_3D -> Color(0xFF423210)
        else -> colors.clipBlueContainer
    }

    Box(
        modifier = Modifier
            .zIndex(if (isDragging) 12f else if (isSelected) 2f else 0f)
            .offset { IntOffset(startPx.roundToInt(), 0) }
            .graphicsLayer {
                if (isDragging) {
                    translationX = dragAccumX
                    translationY = dragAccumY
                    scaleX = 1.03f
                    scaleY = 1.03f
                    alpha = 0.92f
                }
            }
            .width(widthDp)
            .height(laneHeight)
            .clip(RoundedCornerShape(7.dp))
            .background(containerColor)
            .border(if (isSelected || isDragging) 1.8.dp else 0.8.dp, borderColor, RoundedCornerShape(7.dp))
            .pointerInput(clip.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Never open context menu or clip drag when touching the left/right trim edge handles
                    if (liveIsSelected && !liveIsLocked) {
                        val edgePx = trimEdgeGuardPx.coerceAtMost(size.width * 0.28f)
                        if (down.position.x <= edgePx || down.position.x >= size.width - edgePx) {
                            return@awaitEachGesture
                        }
                    }
                    val wasSelectedAtDown = liveIsSelected
                    val menuOpenAtDown = liveShowContextMenu
                    var dragStarted = false
                    var totalMove = 0f
                    val slop = viewConfiguration.touchSlop

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                // Always consume release so parent track-lane tap never clears selection
                                change.consume()
                                break
                            }
                            val delta = change.positionChange()
                            if (!dragStarted) {
                                totalMove += delta.getDistance()
                                if (totalMove > slop) {
                                    if (liveIsLocked) {
                                        break
                                    }
                                    liveOnDismissMenu()
                                    dragStarted = true
                                    isDragging = true
                                    dragAccumX = 0f
                                    dragAccumY = 0f
                                    liveOnDragStateChange(true)
                                    liveOnSelect()
                                }
                            }
                            if (dragStarted) {
                                change.consume()
                                dragAccumX += delta.x
                                dragAccumY += delta.y
                                val deltaMs = ((dragAccumX / liveZoom) * 1000f).toLong()
                                val candidateStartMs = (liveClip.startTimeMs + deltaMs).coerceAtLeast(0L)
                                liveOnDragSnapPreview(liveClip.id, candidateStartMs)
                                val trackDelta = (dragAccumY / liveLaneHeightPx.coerceAtLeast(24f)).roundToInt()
                                val targetSlot = (liveTrackIndex + trackDelta).coerceIn(-1, liveTotalTracks)
                                liveOnDragHover(targetSlot to liveClip.trackCategory())
                            }
                        }
                    } finally {
                        if (dragStarted) {
                            val deltaMs = ((dragAccumX / liveZoom) * 1000f).toLong()
                            val targetStartMs = (liveClip.startTimeMs + deltaMs).coerceAtLeast(0L)
                            val trackDelta = (dragAccumY / liveLaneHeightPx.coerceAtLeast(24f)).roundToInt()
                            val targetSlot = (liveTrackIndex + trackDelta).coerceIn(-1, liveTotalTracks)
                            isDragging = false
                            dragAccumX = 0f
                            dragAccumY = 0f
                            liveOnDragStateChange(false)
                            liveOnDragHover(null)
                            liveOnCommitMove(liveClip.id, targetStartMs, targetSlot)
                        } else if (menuOpenAtDown) {
                            liveOnDismissMenu()
                        } else if (wasSelectedAtDown) {
                            liveOnLongPress()
                        } else {
                            liveOnDismissMenu()
                            liveOnSelect()
                        }
                    }
                }
            }
            .testTag("timeline_clip_${clip.id}")
    ) {
        val hasVideoWaveform = remember(clip.type, clip.waveformPeaks) {
            clip.type == MediaType.VIDEO && clip.waveformPeaks.any { it > 0.001f }
        }
        val effectiveThumbPaths = remember(clip.thumbnailPaths, clip.type, clip.uriString) {
            if (clip.thumbnailPaths.isNotEmpty()) {
                clip.thumbnailPaths
            } else if ((clip.type == MediaType.IMAGE || clip.type == MediaType.SHAPE) && clip.uriString.isNotBlank()) {
                val path = runCatching { android.net.Uri.parse(clip.uriString).path }.getOrNull()
                if (!path.isNullOrBlank()) listOf(path) else emptyList()
            } else {
                emptyList()
            }
        }
        if (effectiveThumbPaths.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                ) {
                    effectiveThumbPaths.forEach { path ->
                        val bmp by produceState<android.graphics.Bitmap?>(
                            initialValue = ThumbnailBitmapCache.getCached(path, 256),
                            key1 = path
                        ) {
                            if (value == null) {
                                value = withContext(Dispatchers.IO) {
                                    ThumbnailBitmapCache.getOrDecode(path, 256)
                                }
                            }
                        }
                        val decodedBmp = bmp
                        if (decodedBmp != null && !decodedBmp.isRecycled) {
                            Image(
                                bitmap = decodedBmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alpha = if (clip.type == MediaType.IMAGE) 0.90f else 0.72f,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
                if (hasVideoWaveform) {
                    val waveWidthPx = barLayout.widthPx
                    val barStepPx = with(density) { 1.3.dp.toPx() }.coerceAtLeast(2.0f)
                    val barCount = (waveWidthPx / barStepPx).toInt().coerceIn(12, 2048)
                    val slicedWave = remember(
                        clip.waveformPeaks,
                        clip.trimStartMs,
                        clip.durationMs,
                        clip.speed,
                        clip.sourceDurationMs,
                        barCount
                    ) {
                        AudioWaveformExtractor.sliceWaveformForClip(
                            sourcePeaks = clip.waveformPeaks,
                            trimStartMs = clip.trimStartMs,
                            clipDurationMs = clip.durationMs,
                            speed = clip.speed,
                            sourceDurationMs = clip.sourceDurationMs,
                            targetBars = barCount
                        )
                    }
                    val effectivelyMuted = clip.muted || isTrackMuted
                    val wavePrimary = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.35f) else colors.audioGreen.copy(alpha = 0.92f)
                    val wavePeak = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.92f)

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .fillMaxHeight(0.42f)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.62f)
                                    )
                                )
                            )
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 2.dp)
                                .testTag("video_waveform_${clip.id}")
                        ) {
                            val w = size.width
                            val h = size.height
                            if (w <= 2f || h <= 2f) return@Canvas

                            val count = if (slicedWave.isNotEmpty()) slicedWave.size else barCount
                            val step = w / count.toFloat()
                            val barW = 0.7.dp.toPx().coerceAtMost(step * 0.52f).coerceAtLeast(1.0f)
                            val halfCap = barW * 0.5f
                            val baseY = (h - halfCap).coerceAtLeast(halfCap)
                            val maxRise = (baseY - halfCap).coerceAtLeast(1f)
                            val volScale = clip.volume.coerceIn(0f, 1.5f)
                            val durMs = clip.durationMs.coerceAtLeast(1L).toFloat()

                            for (idx in 0 until count) {
                                val rawAmp = slicedWave.getOrElse(idx) { 0f }
                                val frac = if (count <= 1) 0f else idx.toFloat() / (count - 1).toFloat()
                                val localMs = frac * durMs
                                val remainMs = durMs - localMs
                                var env = volScale
                                if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) {
                                    env *= (localMs / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
                                }
                                if (clip.fadeOutMs > 0L && remainMs < clip.fadeOutMs) {
                                    env *= (remainMs / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
                                }
                                val amp = (rawAmp * env).coerceIn(0f, 1f)
                                val x = idx * step + step * 0.5f
                                if (amp > 0.025f) {
                                    val risePx = (amp * maxRise).coerceAtLeast(barW * 0.85f)
                                    val topY = (baseY - risePx).coerceAtLeast(halfCap)
                                    drawLine(
                                        color = if (amp > 0.68f) wavePeak else wavePrimary,
                                        start = Offset(x, baseY),
                                        end = Offset(x, topY),
                                        strokeWidth = barW,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                            if (clip.fadeInMs > 0L && clip.durationMs > 0L) {
                                val fadeW = ((clip.fadeInMs.toFloat() / clip.durationMs.toFloat()) * w).coerceIn(4f, w * 0.5f)
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.85f),
                                    start = Offset(0f, h),
                                    end = Offset(fadeW, 0f),
                                    strokeWidth = 1.2.dp.toPx()
                                )
                            }
                            if (clip.fadeOutMs > 0L && clip.durationMs > 0L) {
                                val fadeW = ((clip.fadeOutMs.toFloat() / clip.durationMs.toFloat()) * w).coerceIn(4f, w * 0.5f)
                                drawLine(
                                    color = colors.accent.copy(alpha = 0.85f),
                                    start = Offset(w - fadeW, 0f),
                                    end = Offset(w, h),
                                    strokeWidth = 1.2.dp.toPx()
                                )
                            }
                        }
                    }
                }
            }
        } else if (clip.type == MediaType.AUDIO || hasVideoWaveform) {
            val waveWidthPx = barLayout.widthPx
            val barStepPx = with(density) { 1.2.dp.toPx() }.coerceAtLeast(2.0f)
            val barCount = (waveWidthPx / barStepPx).toInt().coerceIn(12, 4096)
            val slicedWave = remember(
                clip.waveformPeaks,
                clip.trimStartMs,
                clip.durationMs,
                clip.speed,
                clip.sourceDurationMs,
                barCount
            ) {
                AudioWaveformExtractor.sliceWaveformForClip(
                    sourcePeaks = clip.waveformPeaks,
                    trimStartMs = clip.trimStartMs,
                    clipDurationMs = clip.durationMs,
                    speed = clip.speed,
                    sourceDurationMs = clip.sourceDurationMs,
                    targetBars = barCount
                )
            }
            val effectivelyMuted = clip.muted || isTrackMuted
            val barColor = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.90f)
            val barAccentColor = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.30f) else colors.audioGreen.copy(alpha = 0.85f)
            val quietDotColor = if (effectivelyMuted) colors.textMuted.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.34f)

            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 15.dp, bottom = 3.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 2f || h <= 2f) return@Canvas

                    val count = if (slicedWave.isNotEmpty()) slicedWave.size else barCount
                    val step = w / count.toFloat()
                    val barW = 0.65.dp.toPx().coerceAtMost(step * 0.52f).coerceAtLeast(1.0f)
                    val halfCap = barW * 0.5f
                    val baseY = (h - halfCap - 0.5.dp.toPx()).coerceAtLeast(halfCap)
                    val maxRise = (baseY - halfCap).coerceAtLeast(1f)
                    val volScale = clip.volume.coerceIn(0f, 1.5f)
                    val durMs = clip.durationMs.coerceAtLeast(1L).toFloat()

                    for (idx in 0 until count) {
                        val rawAmp = slicedWave.getOrElse(idx) { 0f }
                        val frac = if (count <= 1) 0f else idx.toFloat() / (count - 1).toFloat()
                        val localMs = frac * durMs
                        val remainMs = durMs - localMs
                        var env = volScale
                        if (clip.fadeInMs > 0L && localMs < clip.fadeInMs) {
                            env *= (localMs / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
                        }
                        if (clip.fadeOutMs > 0L && remainMs < clip.fadeOutMs) {
                            env *= (remainMs / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
                        }
                        val amp = (rawAmp * env).coerceIn(0f, 1f)
                        val x = idx * step + step * 0.5f
                        if (amp <= 0.025f) {
                            drawCircle(
                                color = quietDotColor,
                                radius = halfCap * 0.85f,
                                center = Offset(x, baseY)
                            )
                        } else {
                            val risePx = (amp * maxRise).coerceAtLeast(barW * 0.9f)
                            val topY = (baseY - risePx).coerceAtLeast(halfCap)
                            drawLine(
                                color = if (amp > 0.65f) barColor else barAccentColor,
                                start = Offset(x, baseY),
                                end = Offset(x, topY),
                                strokeWidth = barW,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // Fade-in & Fade-out diagonal envelope curves
                    if (clip.fadeInMs > 0L && clip.durationMs > 0L) {
                        val fadeW = ((clip.fadeInMs.toFloat() / clip.durationMs.toFloat()) * w).coerceIn(4f, w * 0.5f)
                        drawLine(
                            color = colors.accent.copy(alpha = 0.85f),
                            start = Offset(0f, h),
                            end = Offset(fadeW, 0f),
                            strokeWidth = 1.4.dp.toPx()
                        )
                    }
                    if (clip.fadeOutMs > 0L && clip.durationMs > 0L) {
                        val fadeW = ((clip.fadeOutMs.toFloat() / clip.durationMs.toFloat()) * w).coerceIn(4f, w * 0.5f)
                        drawLine(
                            color = colors.accent.copy(alpha = 0.85f),
                            start = Offset(w - fadeW, 0f),
                            end = Offset(w, h),
                            strokeWidth = 1.4.dp.toPx()
                        )
                    }
                }
            }
        } else if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION || clip.type == MediaType.SHAPE) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when (clip.type) {
                        MediaType.CAPTION -> Icons.Rounded.ClosedCaption
                        MediaType.SHAPE -> Icons.Rounded.Layers
                        else -> Icons.Rounded.Title
                    },
                    contentDescription = null,
                    tint = if (clip.type == MediaType.SHAPE) colors.accent else colors.textPurple,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Keyframe Diamonds along bottom edge (Transform + Effect keyframes)
        val hasAnyKeyframes = clip.keyframes.isNotEmpty() || clip.effects.any { it.keyframes.isNotEmpty() }
        if (hasAnyKeyframes) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = 4.dp.toPx()
                val cy = size.height - 6.dp.toPx()
                clip.keyframes.forEach { kf ->
                    val x = ((kf.timeOffsetMs / 1000f) * zoomPxPerSec).coerceIn(r, (size.width - r).coerceAtLeast(r))
                    val diamond = Path().apply {
                        moveTo(x, cy - r); lineTo(x + r, cy); lineTo(x, cy + r); lineTo(x - r, cy); close()
                    }
                    drawPath(diamond, color = colors.accent)
                }
                clip.effects.flatMap { it.keyframes }.forEach { kf ->
                    val x = ((kf.timeOffsetMs / 1000f) * zoomPxPerSec).coerceIn(r, (size.width - r).coerceAtLeast(r))
                    val diamond = Path().apply {
                        moveTo(x, cy - r); lineTo(x + r, cy); lineTo(x, cy + r); lineTo(x - r, cy); close()
                    }
                    drawPath(diamond, color = Color.Cyan)
                }
            }
        }

        // Clip Name, Link Badge, FX Badge & Duration overlay (hides gracefully when zoomed very tight)
        if (barLayout.showTitleLabel) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    if (clip.linkedGroupId != null) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = "Linked clip",
                            tint = if (clip.type == MediaType.AUDIO) colors.audioGreen else colors.clipBlue,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    if (clip.transitionIn != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.accent)
                                .clickable(onClick = onOpenTransition)
                                .padding(horizontal = 3.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                                contentDescription = "GL Transition",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                    if (clip.effects.any { it.enabled }) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Has effects",
                            tint = colors.accent,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Text(
                        text = clip.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (barLayout.showDurationLabel) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = formatDurationShort(clip.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        if (clip.transitionOut != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.accent)
                                    .clickable(onClick = onOpenTransition)
                                    .padding(horizontal = 3.dp, vertical = 1.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                                    contentDescription = "Out Transition",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isMultiSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Multi-selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(11.dp)
                )
            }
        }

        // Left & Right Trim Handles when selected & wide enough for ergonomic touch target
        if (isSelected && !isLocked && barLayout.showTrimHandles) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(trimHandleDp)
                    .fillMaxHeight()
                    .background(colors.accent)
                    .pointerInput(clip.id, "left_trim") {
                        detectTapGestures { liveOnDismissMenu() }
                    }
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = { liveOnDismissMenu() },
                            onDragEnd = { liveOnTrimEnd() },
                            onDragCancel = { liveOnTrimEnd() }
                        ) { change, dragAmount ->
                            change.consume()
                            val deltaMs = ((dragAmount.x / liveZoom) * 1000f).toLong()
                            liveOnTrimDelta(deltaMs, 0L)
                        }
                    }
                    .testTag("clip_trim_left_${clip.id}")
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(trimHandleDp)
                    .fillMaxHeight()
                    .background(colors.accent)
                    .pointerInput(clip.id, "right_trim") {
                        detectTapGestures { liveOnDismissMenu() }
                    }
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = { liveOnDismissMenu() },
                            onDragEnd = { liveOnTrimEnd() },
                            onDragCancel = { liveOnTrimEnd() }
                        ) { change, dragAmount ->
                            change.consume()
                            val deltaMs = ((dragAmount.x / liveZoom) * 1000f).toLong()
                            liveOnTrimDelta(0L, deltaMs)
                        }
                    }
                    .testTag("clip_trim_right_${clip.id}")
            )
        }

        // Studio Clip Context Menu on Long-Press
        DropdownMenu(
            expanded = showContextMenu,
            onDismissRequest = onDismissMenu,
            shape = RoundedCornerShape(16.dp),
            containerColor = colors.card,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.border),
            modifier = Modifier
                .widthIn(min = 256.dp, max = 286.dp)
                .testTag("clip_context_menu")
        ) {
            // ── Header Badge ───────────────────────────────────────────────
            val (typeIcon, typeColor) = when (clip.type) {
                MediaType.VIDEO -> Icons.Rounded.Videocam to colors.clipBlue
                MediaType.IMAGE -> Icons.Rounded.Image to colors.clipBlue
                MediaType.AUDIO -> Icons.Rounded.MusicNote to colors.audioGreen
                MediaType.CAPTION -> Icons.Rounded.ClosedCaption to colors.textPurple
                MediaType.TEXT -> Icons.Rounded.Title to colors.textPurple
                MediaType.SHAPE -> Icons.Rounded.Category to colors.accent
                MediaType.OBJECT_3D -> Icons.Rounded.ViewInAr to Color(0xFF60A5FA)
                MediaType.CAMERA_3D -> Icons.Rounded.Videocam to Color(0xFFFBBF24)
                else -> Icons.Rounded.Layers to colors.accent
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = typeColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = clip.type.name,
                            tint = typeColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.textContent.takeIf { it.isNotBlank() } ?: clip.name,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        if (trackLabel.isNotBlank()) add(trackLabel)
                        add(formatDurationShort(clip.durationMs))
                        add(formatRulerTime(clip.startTimeMs))
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = colors.borderSubtle)

            // ── Edit Section ───────────────────────────────────────────────
            ContextMenuSectionHeader("EDIT")
            ContextMenuActionItem(
                label = "Split at Playhead",
                icon = Icons.Rounded.ContentCut,
                iconTint = colors.textPrimary,
                labelColor = colors.textPrimary,
                testTag = "context_menu_split",
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onSplit()
                }
            )
            ContextMenuActionItem(
                label = "Duplicate Clip",
                icon = Icons.Rounded.ContentCopy,
                iconTint = colors.textPrimary,
                labelColor = colors.textPrimary,
                testTag = "context_menu_duplicate",
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onDuplicate()
                }
            )
            ContextMenuActionItem(
                label = if (isMultiSelected) "Remove from Selection" else "Add to Multi-Select",
                icon = Icons.Rounded.SelectAll,
                iconTint = colors.accent,
                labelColor = colors.textPrimary,
                testTag = "context_menu_multi_select",
                onClick = onToggleMultiSelect
            )

            HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(top = 4.dp))

            // ── Cut & Delete Section ───────────────────────────────────────
            ContextMenuSectionHeader("CUT & DELETE")
            ContextMenuActionItem(
                label = "Ripple Through",
                subtitle = "All tracks · close gap",
                icon = Icons.Rounded.HorizontalSplit,
                iconTint = colors.accent,
                labelColor = colors.accent,
                emphasize = true,
                testTag = "context_menu_ripple_through",
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onRippleThrough()
                }
            )
            ContextMenuActionItem(
                label = "Delete Through",
                subtitle = "All tracks · leave gap",
                icon = Icons.Rounded.Layers,
                iconTint = colors.error,
                labelColor = colors.error,
                testTag = "context_menu_delete_through",
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onDeleteThrough()
                }
            )
            ContextMenuActionItem(
                label = "Ripple Delete",
                subtitle = "This track · close gap",
                icon = Icons.Rounded.DeleteSweep,
                iconTint = colors.accent,
                labelColor = colors.textPrimary,
                testTag = "context_menu_ripple_delete",
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onRippleDelete()
                }
            )
            ContextMenuActionItem(
                label = "Delete Clip",
                subtitle = "This track · leave gap",
                icon = Icons.Rounded.DeleteOutline,
                iconTint = colors.error,
                labelColor = colors.error,
                testTag = "context_menu_delete",
                onClick = {
                    onSelect()
                    onDismissMenu()
                    onDelete()
                }
            )

            HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(top = 4.dp))

            // ── FX & Motion Section ────────────────────────────────────────
            ContextMenuSectionHeader("FX & MOTION")
            ContextMenuActionItem(
                label = "Effects & Keyframes",
                icon = Icons.Rounded.AutoFixHigh,
                iconTint = colors.accent,
                labelColor = colors.textPrimary,
                testTag = "context_menu_effects",
                onClick = onEffects
            )
            if (clip.object3D != null && clip.object3D.parts.size > 1 && clip.object3D.activePartFilterId == null) {
                ContextMenuActionItem(
                    label = "Expand Parts (${clip.object3D.parts.size})",
                    subtitle = "Create parented child tracks",
                    icon = Icons.Rounded.AccountTree,
                    iconTint = Color(0xFF60A5FA),
                    labelColor = Color(0xFF60A5FA),
                    testTag = "context_menu_expand_3d_parts",
                    onClick = {
                        onDismissMenu()
                        onExpand3DParts()
                    }
                )
            }
            ContextMenuActionItem(
                label = "Copy Effects",
                icon = Icons.Rounded.ContentCopy,
                iconTint = colors.accent,
                labelColor = colors.textPrimary,
                testTag = "context_menu_copy_effects",
                onClick = onCopyEffects
            )
            if (hasCopiedEffects) {
                ContextMenuActionItem(
                    label = "Paste Effects",
                    icon = Icons.Rounded.ContentPaste,
                    iconTint = colors.accent,
                    labelColor = colors.accent,
                    testTag = "context_menu_paste_effects",
                    onClick = onPasteEffects
                )
            }
            if (clip.type != MediaType.AUDIO) {
                ContextMenuActionItem(
                    label = "Color Grade",
                    icon = Icons.Rounded.Palette,
                    iconTint = colors.accent,
                    labelColor = colors.textPrimary,
                    testTag = "context_menu_color",
                    onClick = {
                        onSelect()
                        onDismissMenu()
                        onColor()
                    }
                )
                ContextMenuActionItem(
                    label = "Toggle Keyframe",
                    subtitle = "At playhead",
                    icon = Icons.Rounded.Diamond,
                    iconTint = colors.accent,
                    labelColor = colors.textPrimary,
                    testTag = "context_menu_keyframe",
                    onClick = {
                        onSelect()
                        onDismissMenu()
                        onToggleKeyframe()
                    }
                )
                val easeSegment = com.example.engine.TransformMath.segmentAt(clip, playheadMs)
                ContextMenuActionItem(
                    label = "Keyframe Ease",
                    subtitle = if (easeSegment != null) "Adjust curve" else "Move between keys",
                    icon = Icons.Rounded.Timeline,
                    iconTint = if (easeSegment != null) colors.accent else colors.textMuted,
                    labelColor = if (easeSegment != null) colors.textPrimary else colors.textMuted,
                    enabled = easeSegment != null,
                    testTag = "context_menu_ease",
                    onClick = {
                        onSelect()
                        onOpenEase()
                    }
                )
                ContextMenuActionItem(
                    label = "Reset Transform",
                    icon = Icons.Rounded.RestartAlt,
                    iconTint = colors.textSecondary,
                    labelColor = colors.textSecondary,
                    testTag = "context_menu_reset_transform",
                    onClick = {
                        onSelect()
                        onDismissMenu()
                        onResetTransform()
                    }
                )
            }

            // ── Audio & Track Section ──────────────────────────────────────
            HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(top = 4.dp))
            ContextMenuSectionHeader("AUDIO & TRACK")
            if (clip.type == MediaType.AUDIO) {
                ContextMenuActionItem(
                    label = "Match Audio to…",
                    icon = Icons.Rounded.GraphicEq,
                    iconTint = colors.audioGreen,
                    labelColor = colors.audioGreen,
                    testTag = "context_menu_match_audio",
                    onClick = onMatchAudio
                )
            } else if (clip.type == MediaType.VIDEO && clip.linkedGroupId == null) {
                ContextMenuActionItem(
                    label = if (clip.muted) "Unmute Audio" else "Mute Audio",
                    icon = if (clip.muted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                    iconTint = colors.audioGreen,
                    labelColor = colors.textPrimary,
                    testTag = "context_menu_toggle_mute",
                    onClick = onToggleMute
                )
                ContextMenuActionItem(
                    label = "Audio FX & Mix",
                    icon = Icons.Rounded.GraphicEq,
                    iconTint = colors.audioGreen,
                    labelColor = colors.textPrimary,
                    testTag = "context_menu_audio_mix",
                    onClick = onOpenAudioMix
                )
                ContextMenuActionItem(
                    label = "Extract Audio",
                    icon = Icons.Rounded.LinkOff,
                    iconTint = colors.audioGreen,
                    labelColor = colors.textPrimary,
                    testTag = "context_menu_extract_audio",
                    onClick = onExtractAudio
                )
                ContextMenuActionItem(
                    label = "Match Audio to…",
                    icon = Icons.Rounded.GraphicEq,
                    iconTint = colors.audioGreen,
                    labelColor = colors.audioGreen,
                    testTag = "context_menu_match_audio",
                    onClick = onMatchAudio
                )
            }
            if (clip.linkedGroupId != null) {
                ContextMenuActionItem(
                    label = "Unlink Video / Audio",
                    icon = Icons.Rounded.LinkOff,
                    iconTint = colors.textSecondary,
                    labelColor = colors.textPrimary,
                    testTag = "context_menu_unlink",
                    onClick = {
                        onDismissMenu()
                        onUnlink()
                    }
                )
            }
            if (clip.type != MediaType.AUDIO) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.cardHigh,
                        border = androidx.compose.foundation.BorderStroke(0.6.dp, colors.borderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable {
                                onDismissMenu()
                                onMoveTrackUp()
                            }
                            .testTag("context_menu_move_track_up")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Move Track Up",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Track Up",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.cardHigh,
                        border = androidx.compose.foundation.BorderStroke(0.6.dp, colors.borderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable {
                                onDismissMenu()
                                onMoveTrackDown()
                            }
                            .testTag("context_menu_move_track_down")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Move Track Down",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Track Down",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ContextMenuSectionHeader(title: String) {
    val colors = LocalGradenColors.current
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp
        ),
        color = colors.textMuted,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun ContextMenuActionItem(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    labelColor: Color,
    subtitle: String? = null,
    enabled: Boolean = true,
    emphasize: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    val bgColor = if (emphasize && enabled) colors.accent.copy(alpha = 0.10f) else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) iconTint else colors.textMuted.copy(alpha = 0.55f),
            modifier = Modifier.size(19.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (enabled) labelColor else colors.textMuted.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Bottom-panel keyframe ease picker: preset timing curves with mini previews, applied to the
 * segment the playhead is currently in (the segment-start keyframe carries the easing).
 * Mirrors the reference editor's curve panel (`Motion.kt` presets).
 */
@Composable
private fun KeyframeEasePanel(
    clip: TimelineClip,
    playheadMs: Long,
    onApplyEase: (com.example.model.KeyframeEase, List<com.example.model.KeyCurvePoint>?, com.example.model.CubicBezier?) -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalGradenColors.current
    val segment = com.example.engine.TransformMath.segmentAt(clip, playheadMs)
    val currentEase = segment?.first?.ease ?: com.example.model.KeyframeEase.LINEAR
    val currentCurve = segment?.first?.curvePoints
    val currentBezier = segment?.first?.bezier

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.panel)
            .border(0.5.dp, colors.border)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("keyframe_ease_panel"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (segment != null) "Ease · ${clip.name}" else "Ease · move the playhead between two keyframes",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textPrimary
            )
            androidx.compose.material3.IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("keyframe_ease_close")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close ease panel",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        CurveCatalogAndBezierEditor(
            ease = currentEase,
            curvePoints = currentCurve,
            bezier = currentBezier,
            accentColor = colors.accent,
            enabled = segment != null,
            allowOvershoot = true,
            showPresetStrip = true,
            onApply = onApplyEase,
            testTagPrefix = "ease"
        )
    }
}

