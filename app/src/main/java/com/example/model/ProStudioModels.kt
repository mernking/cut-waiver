package com.example.model

import kotlinx.serialization.Serializable
import java.util.UUID

/** Compositing blend modes shared identically by preview and final export. */
@Serializable
enum class BlendMode(val displayName: String, val shaderCode: Int) {
    NORMAL("Normal", 0),
    SCREEN("Screen", 1),
    MULTIPLY("Multiply", 2),
    ADD("Add", 3),
    OVERLAY("Overlay", 4),
    DIFFERENCE("Difference", 5),
    SOFT_LIGHT("Soft Light", 6)
}

/** Track matte evaluation mode for linked matte layers. */
@Serializable
enum class MatteMode(val displayName: String, val shaderCode: Int) {
    ALPHA("Alpha Matte", 0),
    INVERTED_ALPHA("Inv Alpha", 1),
    LUMA("Luma Matte", 2),
    INVERTED_LUMA("Inv Luma", 3)
}

/** Slow-motion / speed-ramp frame synthesis strategy. */
@Serializable
enum class FrameInterpolationMode(val displayName: String, val subtitle: String) {
    NEAREST("Nearest", "Standard frame hold / drop"),
    FRAME_BLEND("Frame Blend", "Soft temporal cross-dissolve"),
    OPTICAL_FLOW("Optical Flow", "Motion-vector bidirectional synthesis")
}

/** Active-speaker auto-reframing modes for 16:9 -> 9:16 Reels export. */
@Serializable
enum class ReframeMode(val displayName: String, val subtitle: String) {
    OFF("Off", "Keep project canvas framing"),
    FOLLOW_SPEAKER("Follow Speaker", "Smoothly pans to active speaker"),
    SPLIT_TWO_SPEAKER("2-Speaker Split", "Stacks both speakers on rapid dialogue"),
    MANUAL("Manual", "Follow user-adjusted override keyframes")
}

/** Interactive Liquify / Mesh Warp brush modes. */
@Serializable
enum class LiquifyTool(val displayName: String) {
    PUSH("Push"),
    PINCH("Pinch"),
    BLOAT("Bloat"),
    TWIRL("Twirl")
}

// -----------------------------------------------------------------------------
// Text-Based Editing (Descript / Premiere Pro / DaVinci Resolve style)
// -----------------------------------------------------------------------------

@Serializable
data class TranscriptWord(
    val id: String = UUID.randomUUID().toString(),
    val sourceClipId: String,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val speakerLabel: String = "Speaker 1",
    val isFiller: Boolean = false,
    val isDeleted: Boolean = false,
    val isHighlighted: Boolean = false,
    val timelineCutId: String? = null
)

@Serializable
data class TranscriptDocument(
    val id: String = UUID.randomUUID().toString(),
    val sourceClipId: String,
    val sourceAssetId: String = "",
    val words: List<TranscriptWord> = emptyList(),
    val speakers: List<String> = listOf("Speaker 1"),
    val silenceThresholdMs: Long = 600L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

// -----------------------------------------------------------------------------
// Multi-Camera Podcast Editing (DaVinci Sync Bin / Premiere Multicam)
// -----------------------------------------------------------------------------

@Serializable
data class MulticamAngle(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val assetId: String,
    val uriString: String,
    val offsetMs: Long = 0L,
    val confidence: Float = 1.0f,
    val durationMs: Long = 0L,
    val sourceWidth: Int = 1920,
    val sourceHeight: Int = 1080,
    val hasAudio: Boolean = true
)

@Serializable
data class MulticamGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val angles: List<MulticamAngle> = emptyList(),
    val masterAudioTrackId: String? = null,
    val masterAudioAssetId: String? = null,
    val audioFollowsVideo: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

// -----------------------------------------------------------------------------
// YouTube-to-Reels Active Speaker Reframing
// -----------------------------------------------------------------------------

@Serializable
data class ReframeKeyframe(
    val timeMs: Long,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.45f,
    val zoom: Float = 1.0f,
    val isSplit: Boolean = false,
    val secondaryX: Float = 0.72f,
    val secondaryY: Float = 0.45f,
    val speakerConfidence: Float = 1.0f,
    val isManualOverride: Boolean = false
)

@Serializable
data class ReframePlan(
    val mode: ReframeMode = ReframeMode.FOLLOW_SPEAKER,
    val targetWidth: Int = 1080,
    val targetHeight: Int = 1920,
    val deadZone: Float = 0.08f,
    val smoothing: Float = 0.22f,
    val keyframes: List<ReframeKeyframe> = emptyList(),
    val analyzedAtMs: Long = System.currentTimeMillis()
)

// -----------------------------------------------------------------------------
// Compositing Geometry, Motion Tracking, Roto Brush, Stabilization & 3D Camera
// -----------------------------------------------------------------------------

@Serializable
data class CornerPinSpec(
    val enabled: Boolean = false,
    val tlX: Float = 0f,
    val tlY: Float = 0f,
    val trX: Float = 1f,
    val trY: Float = 0f,
    val blX: Float = 0f,
    val blY: Float = 1f,
    val brX: Float = 1f,
    val brY: Float = 1f
) {
    val isIdentity: Boolean
        get() = !enabled || (
            tlX == 0f && tlY == 0f && trX == 1f && trY == 0f &&
                blX == 0f && blY == 1f && brX == 1f && brY == 1f
            )
}

@Serializable
data class MeshWarpSpec(
    val enabled: Boolean = false,
    val gridSize: Int = 5,
    val dxOffsets: List<Float> = List(25) { 0f },
    val dyOffsets: List<Float> = List(25) { 0f }
) {
    val hasDisplacement: Boolean
        get() = enabled && (dxOffsets.any { kotlin.math.abs(it) > 0.0005f } || dyOffsets.any { kotlin.math.abs(it) > 0.0005f })
}

@Serializable
data class RotoStroke(
    val id: String = UUID.randomUUID().toString(),
    val isAdd: Boolean = true,
    val radius: Float = 0.06f,
    val feather: Float = 0.35f,
    val points: List<MaskPoint> = emptyList()
)

@Serializable
data class RotoRefinement(
    val enabled: Boolean = false,
    val feather: Float = 0.18f,
    val edgeContrast: Float = 0.35f,
    val choke: Float = 0f,
    val hairSoftness: Float = 0.45f,
    val strokes: List<RotoStroke> = emptyList()
)

@Serializable
data class TrackKeyframe(
    val timeOffsetMs: Long,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val confidence: Float = 1f
)

@Serializable
data class MotionTrackerSpec(
    val enabled: Boolean = false,
    val isPlanar: Boolean = false,
    val anchorX: Float = 0.5f,
    val anchorY: Float = 0.5f,
    val boxWidth: Float = 0.18f,
    val boxHeight: Float = 0.18f,
    val attachedClipIds: List<String> = emptyList(),
    val keyframes: List<TrackKeyframe> = emptyList()
)

@Serializable
data class StabilizationSample(
    val timeOffsetMs: Long,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val rotDeg: Float = 0f
)

@Serializable
data class StabilizationSpec(
    val enabled: Boolean = false,
    val smoothness: Float = 0.65f,
    val autoZoomCrop: Boolean = true,
    val computedZoom: Float = 1.0f,
    val samples: List<StabilizationSample> = emptyList()
)

@Serializable
data class VirtualCamera3D(
    val enabled: Boolean = false,
    val fovDeg: Float = 50f,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posZ: Float = 0f,
    val rotXDeg: Float = 0f,
    val rotYDeg: Float = 0f,
    val rotZDeg: Float = 0f
)
