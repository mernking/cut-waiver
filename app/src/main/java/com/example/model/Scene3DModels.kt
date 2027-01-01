package com.example.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Viewport composition mode for a project.
 *
 * Coordinate convention across the entire 3D engine and UI:
 * - **X** = Left / Right
 * - **Y** = Front / Back (depth)
 * - **Z** = Up / Down (vertical height)
 *
 * Z controls are ONLY surfaced when the project is in [MODE_3D].
 */
@Serializable
enum class ViewportMode(val label: String) {
    MODE_2D("2D"),
    MODE_3D("3D")
}

@Serializable
enum class Primitive3DType(
    val displayName: String,
    val shortLabel: String
) {
    CUBE("Cube", "Cube"),
    SPHERE("Sphere", "Sphere"),
    CYLINDER("Cylinder", "Cylinder"),
    CONE("Cone", "Cone"),
    TORUS("Torus", "Torus"),
    PLANE("Plane", "Plane"),
    PYRAMID("Pyramid", "Pyramid"),
    CAPSULE("Capsule", "Capsule"),
    IMPORTED("Imported Model", "Model")
}

/**
 * One node inside an imported multi-part 3D model hierarchy (for example a car's
 * body and each of its 4 wheels). Stored on the single parent clip until the user
 * triggers "Expand Parts" from the clip context menu.
 */
@Serializable
data class ModelPartNode(
    val id: String,
    val name: String,
    val parentPartId: String? = null,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f,
    val pivotZ: Float = 0f,
    val localPosX: Float = 0f,
    val localPosY: Float = 0f,
    val localPosZ: Float = 0f,
    val localRotXDeg: Float = 0f,
    val localRotYDeg: Float = 0f,
    val localRotZDeg: Float = 0f,
    val localScale: Float = 1f,
    val vertexCount: Int = 0,
    val triangleCount: Int = 0,
    val colorHex: Long = 0xFFB8C4D8
)

/**
 * Functional role of a 3D object inside the shared Z-up world scene.
 */
@Serializable
enum class Object3DRole(val displayName: String, val shortLabel: String) {
    NORMAL("Solid Object", "Solid"),
    WALL("Wall / Occluder", "Wall"),
    SHADOW_CATCHER("Shadow Catcher", "Shadow")
}

@Serializable
enum class Viewport3DGizmoMode(val shortLabel: String) {
    ORBIT("Orbit"),
    PAN("Pan"),
    GRAB("G"),
    ROTATE("R"),
    SCALE("S")
}

@Serializable
enum class Viewport3DAxisLock(val shortLabel: String) {
    NONE("Free"),
    X("X"),
    Y("Y"),
    Z("Z")
}

enum class Viewport3DViewPreset(val label: String) {
    FRONT("Front"),
    RIGHT("Right"),
    TOP("Top"),
    CAMERA("Cam"),
    ISO("Iso")
}

/**
 * Shared Blender-style 3D viewport navigation state shared between preview overlay
 * and the 3D world renderer so orbiting/panning/zooming moves the entire world in sync.
 */
data class Viewport3DCameraState(
    val useFreeOrbit: Boolean = false,
    val yawDeg: Float = 24f,
    val pitchDeg: Float = 18f,
    val distance: Float = 5.4f,
    val targetX: Float = 0f,
    val targetY: Float = 0f,
    val targetZ: Float = 0f,
    val gizmoMode: Viewport3DGizmoMode = Viewport3DGizmoMode.ORBIT,
    val axisLock: Viewport3DAxisLock = Viewport3DAxisLock.NONE
)

@Serializable
data class Object3DSpec(
    val primitive: Primitive3DType = Primitive3DType.CUBE,
    val modelUri: String? = null,
    val format: String = "PROCEDURAL",
    val colorHex: Long = 0xFF60A5FA,
    val metallic: Float = 0.25f,
    val roughness: Float = 0.45f,
    val wireframe: Boolean = false,
    val castShadows: Boolean = true,
    val receiveShadows: Boolean = true,
    val role: Object3DRole = Object3DRole.NORMAL,
    /** When [role] is [Object3DRole.WALL], true acts as an invisible holdout occluder hiding anything behind it. */
    val wallHoldout: Boolean = false,
    /** Darkness/alpha of shadows cast onto a [Object3DRole.SHADOW_CATCHER] or receiver surface. */
    val shadowOpacity: Float = 0.58f,
    val parts: List<ModelPartNode> = emptyList(),
    /** When non-null (on expanded child clips), renders only this named part from [modelUri]. */
    val activePartFilterId: String? = null
)

/**
 * Physical 3D camera clip settings. Coordinates use X=Left/Right, Y=Front/Back, Z=Up/Down.
 */
@Serializable
data class Camera3DSpec(
    val fovDeg: Float = 38f,
    val focalLengthMm: Float = 35f,
    val nearClip: Float = 0.1f,
    val farClip: Float = 200f,
    val apertureFStop: Float = 2.8f,
    val focusDistance: Float = 5.0f,
    val targetX: Float = 0f,
    val targetY: Float = 0f,
    val targetZ: Float = 0f,
    val autoLookAt: Boolean = true,
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val sensorWidthMm: Float = 36f,
    val sensorHeightMm: Float = 24f,
    val dofEnabled: Boolean = false,
    val exposureEv: Float = 0f,
    val vignetteStrength: Float = 0f,
    val lensShiftX: Float = 0f,
    val lensShiftY: Float = 0f
)

/**
 * Timeline marker supporting notes, visual pin color, and programmed camera switching.
 */
@Serializable
data class TimelineMarker(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long,
    val label: String = "Marker",
    val colorHex: Long = 0xFFFF9100,
    val note: String = "",
    /** Optional camera clip ID to switch to when playhead reaches this marker. */
    val cameraClipId: String? = null,
    val cameraFovDeg: Float? = null,
    val cameraTransitionMs: Long = 350L,
    val cameraEase: KeyframeEase = KeyframeEase.SMOOTH,
    val focusDistance: Float? = null,
    val apertureFStop: Float? = null
)

@Serializable
data class MotionPathPoint(
    val id: String = UUID.randomUUID().toString(),
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val inX: Float = 0f,
    val inY: Float = 0f,
    val inZ: Float = 0f,
    val outX: Float = 0f,
    val outY: Float = 0f,
    val outZ: Float = 0f
)

@Serializable
data class MotionPathSpec(
    val enabled: Boolean = false,
    val closed: Boolean = false,
    val autoOrient: Boolean = false,
    val ease: KeyframeEase = KeyframeEase.SMOOTH,
    val points: List<MotionPathPoint> = emptyList()
)

@Serializable
data class SplatTrackKeyframe(
    val timeOffsetMs: Long,
    val camX: Float = 0f,
    val camY: Float = 0f,
    val camZ: Float = 0f,
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val inlierCount: Int = 0
)

@Serializable
data class GaussianSplatCloudSpec(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Gaussian Splat",
    val sourceUri: String? = null,
    val sourceFormat: String = "TRACKED",
    val pointCount: Int = 0,
    val splatScale: Float = 1.0f,
    val opacity: Float = 0.9f,
    val shEnabled: Boolean = true,
    val cameraTracked: Boolean = false,
    val keyframes: List<SplatTrackKeyframe> = emptyList()
)
